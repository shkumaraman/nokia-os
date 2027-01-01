#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CEF_CACHE_DIR="${1:-${ROOT_DIR}/.cef_prebuilt}"
BUILD_DIR="${2:-${ROOT_DIR}/build-linux-cef}"

echo "[nokia-cef] Querying latest prebuilt Linux CEF minimal archive..."
INDEX_JSON="$(mktemp)"
trap 'rm -f "${INDEX_JSON}"' EXIT
curl -fsSL "https://cef-builds.spotifycdn.com/index.json" -o "${INDEX_JSON}"
CEF_META="$(python3 - "${INDEX_JSON}" <<'PYEOF'
import json, sys
with open(sys.argv[1], "r", encoding="utf-8") as fh:
    data = json.load(fh)
for v in data["linux64"]["versions"]:
    for f in v["files"]:
        if f["type"] == "minimal":
            print(v["cef_version"] + "|" + f["name"] + "|" + f["sha1"])
            sys.exit(0)
raise SystemExit("No minimal linux64 CEF build found")
PYEOF
)"

CEF_VERSION="${CEF_META%%|*}"
REST="${CEF_META#*|}"
CEF_FILE="${REST%%|*}"
CEF_SHA1="${REST#*|}"
CEF_URL="https://cef-builds.spotifycdn.com/${CEF_FILE}"

mkdir -p "${CEF_CACHE_DIR}"
ARCHIVE_PATH="${CEF_CACHE_DIR}/${CEF_FILE}"
CEF_SRC_DIR="${CEF_CACHE_DIR}/cef_linux64"

if [ ! -f "${CEF_SRC_DIR}/include/cef_app.h" ]; then
    echo "[nokia-cef] Downloading ${CEF_URL}"
    curl -fL "${CEF_URL}" -o "${ARCHIVE_PATH}"
    echo "${CEF_SHA1}  ${ARCHIVE_PATH}" | sha1sum -c -
    rm -rf "${CEF_SRC_DIR}"
    mkdir -p "${CEF_SRC_DIR}"
    tar -xf "${ARCHIVE_PATH}" -C "${CEF_SRC_DIR}" --strip-components=1
fi

echo "[nokia-cef] Building libcef_dll_wrapper..."
cmake -S "${CEF_SRC_DIR}" -B "${CEF_SRC_DIR}/build" -G Ninja \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_POSITION_INDEPENDENT_CODE=ON
cmake --build "${CEF_SRC_DIR}/build" --target libcef_dll_wrapper --parallel

echo "[nokia-cef] Building libnokia_os_linux.so + libnokia_chromium_content.so (${CEF_VERSION})..."
cmake -S "${ROOT_DIR}/app/src/main/cpp" -B "${BUILD_DIR}" -G Ninja \
    -DCMAKE_BUILD_TYPE=Release \
    -DBUILD_TESTING=ON \
    -DNOKIA_CEF_ROOT="${CEF_SRC_DIR}"
cmake --build "${BUILD_DIR}" --target nokia_os_linux nokia_chromium_content nokia_browser_native_test --parallel

nm -D "${BUILD_DIR}/libnokia_chromium_content.so" | grep -q "nokia_chromium_get_api_v1"
ctest --test-dir "${BUILD_DIR}" --output-on-failure

echo "[nokia-cef] Success: ${BUILD_DIR}/libnokia_chromium_content.so + ${CEF_SRC_DIR}/Release/libcef.so"
