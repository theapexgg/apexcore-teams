#!/bin/bash
# Pull ApexCore.jar into plugins/ before boot.
# 1) Host cache on the Pterodactyl docker gateway (updated by CI / publish-jar.sh)
# 2) GitHub Release if GITHUB_TOKEN is set
# 3) dist branch if a deploy key exists
# Fail-safe: any error keeps the existing jar and still lets the server start.

echo "[apex-pull] starting"

if [ "${APEXCORE_PULL:-1}" = "0" ]; then
  echo "[apex-pull] skipped (APEXCORE_PULL=0)"
  exit 0
fi

if [ -z "${GITHUB_TOKEN}" ] && [ -f /home/container/.apex-pull.env ]; then
  # shellcheck disable=SC1091
  . /home/container/.apex-pull.env
fi

REPO="${APEXCORE_REPO:-theapexgg/apexcore-teams}"
TAG="${APEXCORE_TAG:-latest}"
PLUGIN_DIR="${APEXCORE_PLUGIN_DIR:-/home/container/plugins}"
DEST="${PLUGIN_DIR}/ApexCore.jar"
TMP="${DEST}.tmp"
KEY="${APEXCORE_SSH_KEY:-/home/container/.ssh/apexcore_dist}"
# Docker gateway on this node (pterodactyl_nw). Bound host-only, not public.
PULL_URL="${APEXCORE_PULL_URL:-http://172.18.0.1:18765/ApexCore.jar}"

mkdir -p "${PLUGIN_DIR}"
rm -f "${TMP}"

install_jar() {
  src="$1"
  size="$(wc -c < "${src}" | tr -d ' ')"
  if [ "${size}" -lt 100000 ]; then
    echo "[apex-pull] file too small (${size} bytes); keeping existing jar"
    return 1
  fi
  magic="$(od -An -t x1 -N 2 "${src}" | tr -d ' \n')"
  if [ "${magic}" != "504b" ]; then
    echo "[apex-pull] file is not a zip/jar; keeping existing jar"
    return 1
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

  mv -f "${src}" "${DEST}"
  echo "[apex-pull] installed ${size} bytes -> ${DEST}"
  return 0
}

pull_url() {
  [ -n "${PULL_URL}" ] || return 1
  echo "[apex-pull] fetching ${PULL_URL}"
  curl -fsSL --retry 2 --retry-delay 1 -o "${TMP}" "${PULL_URL}" || return 1
  install_jar "${TMP}"
}

pull_release() {
  [ -n "${GITHUB_TOKEN}" ] || return 1
  echo "[apex-pull] fetching GitHub release ${TAG}"
  API="https://api.github.com/repos/${REPO}/releases/tags/${TAG}"
  JSON="$(curl -fsSL \
    -H "Authorization: Bearer ${GITHUB_TOKEN}" \
    -H "Accept: application/vnd.github+json" \
    -H "X-GitHub-Api-Version: 2022-11-28" \
    "${API}")" || return 1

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
  [ -n "${asset_url}" ] || return 1

  curl -fL --retry 3 --retry-delay 2 \
    -H "Authorization: Bearer ${GITHUB_TOKEN}" \
    -H "Accept: application/octet-stream" \
    -H "X-GitHub-Api-Version: 2022-11-28" \
    -o "${TMP}" \
    "${asset_url}" || return 1
  install_jar "${TMP}"
}

pull_dist() {
  [ -f "${KEY}" ] || return 1
  command -v git >/dev/null 2>&1 || return 1
  command -v ssh >/dev/null 2>&1 || return 1
  echo "[apex-pull] fetching dist branch via deploy key"
  mkdir -p /home/container/.ssh
  chmod 700 /home/container/.ssh
  chmod 600 "${KEY}"
  if [ ! -f /home/container/.ssh/known_hosts ] || ! grep -q github.com /home/container/.ssh/known_hosts 2>/dev/null; then
    ssh-keyscan -t ed25519,rsa github.com >> /home/container/.ssh/known_hosts 2>/dev/null || true
  fi

  work="$(mktemp -d /tmp/apex-dist.XXXXXX)"
  export GIT_SSH_COMMAND="ssh -i ${KEY} -o IdentitiesOnly=yes -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/home/container/.ssh/known_hosts"
  if ! git clone --depth 1 --branch dist --single-branch "git@github.com:${REPO}.git" "${work}" >/dev/null 2>&1; then
    rm -rf "${work}"
    return 1
  fi
  if [ ! -f "${work}/ApexCore.jar" ]; then
    rm -rf "${work}"
    return 1
  fi
  if [ -f "${work}/BUILD.txt" ]; then
    echo "[apex-pull] dist $(head -1 "${work}/BUILD.txt")"
  fi
  cp -f "${work}/ApexCore.jar" "${TMP}"
  rm -rf "${work}"
  install_jar "${TMP}"
}

if pull_url; then
  exit 0
fi
if pull_release; then
  exit 0
fi
if pull_dist; then
  exit 0
fi

echo "[apex-pull] download failed; keeping existing jar"
rm -f "${TMP}"
exit 0
