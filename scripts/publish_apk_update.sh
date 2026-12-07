#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# Clepo Differential APK Release & Persistent Patch Generator (Linux Server)
# ==============================================================================
# IMPORTANT — Signing & Universal APK Requirement:
#   All releases MUST be signed with the SAME release keystore and built as
#   universal APKs (not Play Store split APKs) so `applicationInfo.sourceDir` on
#   user devices stays byte-identical to `<output_dir>/archive/` across every
#   differential re-update.
#
# Usage:
#   ./scripts/publish_apk_update.sh <signed_apk_path> <version_code> <version_name> <output_dir> [app_slug]
#
# Environment variables:
#   MAX_DIRECT_PATCHES  Maximum number of recent archived versions to generate
#                       direct patches from (default: 10). Older versions remain
#                       upgradable via sequential chain patches in `chainPatches`.
#   HDIFFZ_BIN          Path to the `hdiffz` binary (default: hdiffz in PATH).
#   HDIFFZ_COMPRESS     Optional compression flag, e.g. "-c-zlib-9" (default: ""
#                       for uncompressed `hdiffz -f`).
# ==============================================================================

if [[ $# -lt 4 || $# -gt 5 ]]; then
    echo "Usage: $0 <signed_apk_path> <version_code> <version_name> <output_dir> [app_slug]" >&2
    exit 1
fi

SIGNED_APK_PATH="$1"
VERSION_CODE="$2"
VERSION_NAME="$3"
OUTPUT_DIR="$4"
APP_SLUG="${5:-clepo}"

MAX_DIRECT_PATCHES="${MAX_DIRECT_PATCHES:-10}"
HDIFFZ_BIN="${HDIFFZ_BIN:-hdiffz}"
HDIFFZ_COMPRESS="${HDIFFZ_COMPRESS:-}"

if [[ ! -f "${SIGNED_APK_PATH}" ]]; then
    echo "Error: Signed APK not found at '${SIGNED_APK_PATH}'" >&2
    exit 1
fi

if ! [[ "${VERSION_CODE}" =~ ^[0-9]+$ ]]; then
    echo "Error: version_code must be a positive integer (got '${VERSION_CODE}')" >&2
    exit 1
fi

if ! [[ "${APP_SLUG}" =~ ^[a-z0-9_-]+$ ]]; then
    echo "Error: app_slug must match [a-z0-9_-]+ (got '${APP_SLUG}')" >&2
    exit 1
fi

if ! command -v "${HDIFFZ_BIN}" >/dev/null 2>&1; then
    echo "Error: '${HDIFFZ_BIN}' not found in PATH. Install HDiffPatch (hdiffz) first." >&2
    exit 1
fi

if ! command -v python3 >/dev/null 2>&1; then
    echo "Error: python3 is required for atomic JSON manifest generation." >&2
    exit 1
fi

sha256_file() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" | awk '{print $1}'
    else
        shasum -a 256 "$1" | awk '{print $1}'
    fi
}

ARCHIVE_DIR="${OUTPUT_DIR}/archive"
PATCHES_DIR="${OUTPUT_DIR}/patches"

# Persistent archive: never wipe ${ARCHIVE_DIR} or existing step patches in ${PATCHES_DIR}
mkdir -p "${OUTPUT_DIR}" "${ARCHIVE_DIR}" "${PATCHES_DIR}"

APK_FILENAME="${APP_SLUG}-v${VERSION_CODE}.apk"
ARCHIVED_APK="${ARCHIVE_DIR}/${APK_FILENAME}"
PUBLISHED_APK="${OUTPUT_DIR}/${APK_FILENAME}"

echo "==> Archiving universal APK as ${ARCHIVED_APK}"
cp -f "${SIGNED_APK_PATH}" "${ARCHIVED_APK}"
cp -f "${SIGNED_APK_PATH}" "${PUBLISHED_APK}"

# Discover all archived version codes sorted numerically ascending
mapfile -t ALL_CODES < <(
    find "${ARCHIVE_DIR}" -maxdepth 1 -type f -name "${APP_SLUG}-v*.apk" -printf '%f\n' 2>/dev/null \
    | sed -nE "s/^${APP_SLUG}-v([0-9]+)\.apk$/\1/p" \
    | sort -n -u
)

# Collect strictly older version codes
OLDER_CODES=()
for code in "${ALL_CODES[@]}"; do
    if (( code < VERSION_CODE )); then
        OLDER_CODES+=("${code}")
    fi
done

# Select up to MAX_DIRECT_PATCHES most recent older versions for direct patches
DIRECT_CANDIDATES=()
total_older=${#OLDER_CODES[@]}
if (( total_older > 0 )); then
    start_idx=0
    if (( total_older > MAX_DIRECT_PATCHES )); then
        start_idx=$(( total_older - MAX_DIRECT_PATCHES ))
    fi
    for (( i = start_idx; i < total_older; i++ )); do
        DIRECT_CANDIDATES+=("${OLDER_CODES[$i]}")
    done
fi

echo "==> Generating direct HDiffPatch deltas (up to ${MAX_DIRECT_PATCHES} recent releases -> v${VERSION_CODE})"
for old_code in "${DIRECT_CANDIDATES[@]}"; do
    old_apk="${ARCHIVE_DIR}/${APP_SLUG}-v${old_code}.apk"
    patch_file="${PATCHES_DIR}/v${old_code}_to_v${VERSION_CODE}.patch"
    tmp_patch="${patch_file}.tmp"
    rm -f "${tmp_patch}"

    echo "    hdiffz: v${old_code} -> v${VERSION_CODE}"
    if [[ -n "${HDIFFZ_COMPRESS}" ]]; then
        "${HDIFFZ_BIN}" -f ${HDIFFZ_COMPRESS} "${old_apk}" "${ARCHIVED_APK}" "${tmp_patch}"
    else
        "${HDIFFZ_BIN}" -f "${old_apk}" "${ARCHIVED_APK}" "${tmp_patch}"
    fi
    mv -f "${tmp_patch}" "${patch_file}"
done

# Ensure sequential chain step patches exist between every adjacent archived pair (preserving existing ones)
if (( ${#ALL_CODES[@]} >= 2 )); then
    for (( i = 0; i < ${#ALL_CODES[@]} - 1; i++ )); do
        prev_code="${ALL_CODES[$i]}"
        next_code="${ALL_CODES[$(( i + 1 ))]}"
        step_patch="${PATCHES_DIR}/v${prev_code}_to_v${next_code}.patch"
        if [[ ! -f "${step_patch}" ]]; then
            prev_apk="${ARCHIVE_DIR}/${APP_SLUG}-v${prev_code}.apk"
            next_apk="${ARCHIVE_DIR}/${APP_SLUG}-v${next_code}.apk"
            tmp_step="${step_patch}.tmp"
            rm -f "${tmp_step}"
            echo "    hdiffz (missing chain step): v${prev_code} -> v${next_code}"
            if [[ -n "${HDIFFZ_COMPRESS}" ]]; then
                "${HDIFFZ_BIN}" -f ${HDIFFZ_COMPRESS} "${prev_apk}" "${next_apk}" "${tmp_step}"
            else
                "${HDIFFZ_BIN}" -f "${prev_apk}" "${next_apk}" "${tmp_step}"
            fi
            mv -f "${tmp_step}" "${step_patch}"
        fi
    done
fi

echo "==> Writing atomic ${OUTPUT_DIR}/version.json"
FULL_APK_SHA256="$(sha256_file "${PUBLISHED_APK}")"
MANIFEST_TMP="${OUTPUT_DIR}/version.json.tmp"

python3 - "${OUTPUT_DIR}" "${APP_SLUG}" "${VERSION_CODE}" "${VERSION_NAME}" "${APK_FILENAME}" "${FULL_APK_SHA256}" "${MAX_DIRECT_PATCHES}" "${MANIFEST_TMP}" <<'PY'
import hashlib
import json
import os
import re
import sys
from pathlib import Path

output_dir = Path(sys.argv[1])
app_slug = sys.argv[2]
latest_code = int(sys.argv[3])
latest_name = sys.argv[4]
apk_filename = sys.argv[5]
full_apk_sha256 = sys.argv[6]
max_direct = int(sys.argv[7])
manifest_tmp = Path(sys.argv[8])

archive_dir = output_dir / "archive"
patches_dir = output_dir / "patches"

def sha256_hex(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()

pattern = re.compile(rf"^{re.escape(app_slug)}-v(\d+)\.apk$")
archived_codes = []
for entry in archive_dir.iterdir():
    if entry.is_file():
        m = pattern.match(entry.name)
        if m:
            archived_codes.append(int(m.group(1)))
archived_codes = sorted(set(archived_codes))

archived_sha256 = {}
for code in archived_codes:
    apk_path = archive_dir / f"{app_slug}-v{code}.apk"
    archived_sha256[str(code)] = sha256_hex(apk_path)

older_codes = [c for c in archived_codes if c < latest_code]
direct_codes = older_codes[-max_direct:] if max_direct > 0 else []

direct_patches = {}
for old_code in direct_codes:
    patch_name = f"v{old_code}_to_v{latest_code}.patch"
    patch_path = patches_dir / patch_name
    if patch_path.is_file():
        direct_patches[str(old_code)] = {
            "patchUrl": f"patches/{patch_name}",
            "patchSha256": sha256_hex(patch_path),
        }

chain_patches = {}
for i in range(len(archived_codes) - 1):
    prev_code = archived_codes[i]
    next_code = archived_codes[i + 1]
    if next_code > latest_code:
        break
    patch_name = f"v{prev_code}_to_v{next_code}.patch"
    patch_path = patches_dir / patch_name
    if patch_path.is_file():
        chain_patches[str(prev_code)] = {
            "toVersionCode": next_code,
            "patchUrl": f"patches/{patch_name}",
            "patchSha256": sha256_hex(patch_path),
        }

manifest = {
    "appSlug": app_slug,
    "latestVersionCode": latest_code,
    "latestVersionName": latest_name,
    "fullApkUrl": apk_filename,
    "fullApkSha256": full_apk_sha256,
    "archivedSha256": archived_sha256,
    "patches": direct_patches,
    "chainPatches": chain_patches,
}

manifest_tmp.write_text(json.dumps(manifest, indent=2, sort_keys=False) + "\n", encoding="utf-8")
PY

mv -f "${MANIFEST_TMP}" "${OUTPUT_DIR}/version.json"
echo "==> Published ${APP_SLUG} v${VERSION_NAME} (code ${VERSION_CODE}) to ${OUTPUT_DIR}/version.json"
