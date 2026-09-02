#!/bin/bash
# Pull ApexCore.jar from the rolling GitHub Release into plugins/ before boot.
# Fail-safe: any error keeps the existing jar and still lets the server start.

echo "[apex-pull] starting"

if [ "${APEXCORE_PULL:-1}" = "0" ]; then
  echo "[apex-pull] skipped (APEXCORE_PULL=0)"
  exit 0
fi

if [ -z "${GITHUB_TOKEN}" ]; then
  echo "[apex-pull] no GITHUB_TOKEN; keeping existing jar"
  exit 0
fi

REPO="${APEXCORE_REPO:-theapexgg/apexcore-teams}"
TAG="${APEXCORE_TAG:-latest}"
PLUGIN_DIR="${APEXCORE_PLUGIN_DIR:-/home/container/plugins}"
DEST="${PLUGIN_DIR}/ApexCore.jar"
TMP="${DEST}.tmp"

mkdir -p "${PLUGIN_DIR}"

API="https://api.github.com/repos/${REPO}/releases/tags/${TAG}"
JSON="$(curl -fsSL \
  -H "Authorization: Bearer ${GITHUB_TOKEN}" \
  -H "Accept: application/vnd.github+json" \
  -H "X-GitHub-Api-Version: 2022-11-28" \
  "${API}")" || {
  echo "[apex-pull] failed to fetch release ${TAG}; keeping existing jar"
  exit 0
}

asset_url=""
if command -v python3 >/dev/null 2>&1; then
  asset_url="$(printf '%s' "${JSON}" | python3 -c '
import json, sys
release = json.load(sys.stdin)
for asset in release.get("assets") or []:
    if asset.get("name") == "ApexCore.jar":
        sys.stdout.write(asset.get("url") or "")
        break
')"
else
  asset_url="$(printf '%s' "${JSON}" | tr ',' '\n' | grep -B 40 '"name": "ApexCore.jar"' | grep '"url":' | head -1 | sed 's/.*"url": *"//;s/".*//')"
fi

if [ -z "${asset_url}" ]; then
  echo "[apex-pull] ApexCore.jar not on release ${TAG}; keeping existing jar"
  exit 0
fi

rm -f "${TMP}"
if ! curl -fL --retry 3 --retry-delay 2 \
  -H "Authorization: Bearer ${GITHUB_TOKEN}" \
  -H "Accept: application/octet-stream" \
  -H "X-GitHub-Api-Version: 2022-11-28" \
  -o "${TMP}" \
  "${asset_url}"; then
  echo "[apex-pull] download failed; keeping existing jar"
  rm -f "${TMP}"
  exit 0
fi

size="$(wc -c < "${TMP}" | tr -d ' ')"
if [ "${size}" -lt 100000 ]; then
  echo "[apex-pull] downloaded file too small (${size} bytes); keeping existing jar"
  rm -f "${TMP}"
  exit 0
fi

magic="$(od -An -t x1 -N 2 "${TMP}" | tr -d ' \n')"
if [ "${magic}" != "504b" ]; then
  echo "[apex-pull] downloaded file is not a zip/jar; keeping existing jar"
  rm -f "${TMP}"
  exit 0
fi

if [ -f "${DEST}" ]; then
  cp -f "${DEST}" "${DEST}.bak"
fi

for f in "${PLUGIN_DIR}"/ApexCore*.jar; do
  [ -e "${f}" ] || continue
  base="$(basename "${f}")"
  case "${base}" in
    ApexCore.jar) ;;
    *)
      echo "[apex-pull] removing leftover ${base}"
      rm -f "${f}"
      ;;
  esac
done

mv -f "${TMP}" "${DEST}"
echo "[apex-pull] installed ${size} bytes -> ${DEST}"
exit 0
