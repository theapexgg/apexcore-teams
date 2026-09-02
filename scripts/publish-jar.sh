#!/bin/bash
# Local loop: mvn package, then clobber the rolling GitHub Release.
# Restart the Pterodactyl server after this; startup pulls ApexCore.jar.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "${ROOT}"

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

NOTES="Rolling Teams core $(git rev-parse --short HEAD 2>/dev/null || echo local)"
if gh release view latest >/dev/null 2>&1; then
  gh release upload latest "${JAR}" --clobber
  gh release edit latest --notes "${NOTES}"
else
  gh release create latest "${JAR}" \
    --prerelease \
    --title "ApexCore (rolling)" \
    --notes "${NOTES}"
fi

echo "[publish-jar] uploaded $(wc -c < "${JAR}" | tr -d ' ') bytes to release latest"
echo "[publish-jar] restart the Teams server to pull it"
