#!/usr/bin/env bash
set -euo pipefail

# Uploads a built Clepo APK and generates version.json on the D330 Tailscale Funnel server.
#
# Usage:
#   ./scripts/publish_to_d330.sh <apk_path> <version_code> <version_name>
#
# Example:
#   ./scripts/publish_to_d330.sh clepo-v2.2.1.apk 7 2.2.1

if [[ $# -ne 3 ]]; then
    echo "Usage: $0 <apk_path> <version_code> <version_name>" >&2
    exit 1
fi

APK_PATH="$1"
VERSION_CODE="$2"
VERSION_NAME="$3"
D330_HOST="${D330_HOST:-kiritoodomoru@100.108.240.124}"
REMOTE_DIR="${D330_CLEPO_DIR:-/home/kiritoodomoru/clepo-updates}"

if [[ ! -f "${APK_PATH}" ]]; then
    echo "Error: APK not found at '${APK_PATH}'" >&2
    exit 1
fi

APK_NAME="clepo-v${VERSION_NAME}.apk"
APK_SHA256="$(shasum -a 256 "${APK_PATH}" | awk '{print $1}')"

STAGE_DIR="$(mktemp -d /tmp/clepo-d330-XXXXXX)"
trap 'rm -rf "${STAGE_DIR}"' EXIT

cp -f "${APK_PATH}" "${STAGE_DIR}/${APK_NAME}"

python3 - <<PYEOF
import json
manifest = {
    "appSlug": "clepo",
    "latestVersionCode": int("${VERSION_CODE}"),
    "latestVersionName": "${VERSION_NAME}",
    "fullApkUrl": "${APK_NAME}",
    "fullApkSha256": "${APK_SHA256}",
    "archivedSha256": {
        "${VERSION_CODE}": "${APK_SHA256}",
    },
    "patches": {},
    "chainPatches": {},
}
with open("${STAGE_DIR}/version.json", "w") as f:
    json.dump(manifest, f, indent=2)
    f.write("\n")
PYEOF

echo "==> Uploading ${APK_NAME} and version.json to ${D330_HOST}:${REMOTE_DIR}/"
ssh "${D330_HOST}" "mkdir -p '${REMOTE_DIR}'"
rsync -avz "${STAGE_DIR}/" "${D330_HOST}:${REMOTE_DIR}/"

echo ""
echo "Done! Public manifest URL: https://lil-mac.tail9795d9.ts.net/clepo/version.json"
echo "If /clepo Funnel path is not yet enabled on D330, run once:"
echo "  ssh -t ${D330_HOST} \"sudo tailscale funnel --bg --set-path=/clepo ${REMOTE_DIR}\""
