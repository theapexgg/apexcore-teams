#!/bin/bash
# Local loop: mvn package, then clobber rolling GitHub Release and the Pterodactyl host cache.
# Restart the Teams server after this; startup pulls ApexCore.jar.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "${ROOT}"
REPO="${APEXCORE_REPO:-theapexgg/apexcore-teams}"
PTERO_HOST="${PTERO_HOST:-116.202.224.33}"
PTERO_SSH_KEY="${PTERO_SSH_KEY:-${HOME}/.ssh/apex_ptero_deploy}"

if ! command -v gh >/dev/null 2>&1; then
  echo "gh is required (GitHub CLI)." >&2
  exit 1
fi

echo "[publish-jar] packaging..."
mvn -B -q package

JAR="${ROOT}/target/ApexCore.jar"
if [ ! -f "${JAR}" ]; then
  echo "missing ${JAR}" >&2
  exit 1
fi

SHA="$(git rev-parse --short HEAD 2>/dev/null || echo local)"
NOTES="Rolling Teams core ${SHA}"

if gh release view latest --repo "${REPO}" >/dev/null 2>&1; then
  gh release upload latest "${JAR}" --clobber --repo "${REPO}"
  gh release edit latest --notes "${NOTES}" --repo "${REPO}"
else
  gh release create latest "${JAR}" \
    --repo "${REPO}" \
    --prerelease \
    --title "ApexCore (rolling)" \
    --notes "${NOTES}"
fi

STAGE="$(mktemp -d)"
cleanup() { rm -rf "${STAGE}"; }
trap cleanup EXIT
cp "${JAR}" "${STAGE}/ApexCore.jar"
printf '%s\n' "${SHA}" > "${STAGE}/BUILD.txt"
git -C "${STAGE}" init -q -b dist
git -C "${STAGE}" add ApexCore.jar BUILD.txt
git -C "${STAGE}" -c user.name="ApexCore publish" -c user.email="noreply@theapex.gg" commit -q -m "ApexCore ${SHA}"
git -C "${STAGE}" push -f "https://x-access-token:$(gh auth token)@github.com/${REPO}.git" dist >/dev/null

if [ -f "${PTERO_SSH_KEY}" ]; then
  echo "[publish-jar] uploading host cache on ${PTERO_HOST}"
  scp -i "${PTERO_SSH_KEY}" -o IdentitiesOnly=yes -o StrictHostKeyChecking=accept-new \
    "${JAR}" "root@${PTERO_HOST}:/opt/apexcore/ApexCore.jar"
  printf '%s\n' "${SHA}" | ssh -i "${PTERO_SSH_KEY}" -o IdentitiesOnly=yes \
    "root@${PTERO_HOST}" 'cat > /opt/apexcore/BUILD.txt'
else
  echo "[publish-jar] no ${PTERO_SSH_KEY}; skip host cache (CI still deploys it)"
fi

echo "[publish-jar] uploaded $(wc -c < "${JAR}" | tr -d ' ') bytes"
echo "[publish-jar] restart the Teams server to pull it"
