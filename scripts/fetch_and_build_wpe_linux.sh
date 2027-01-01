#!/usr/bin/env bash
set -euo pipefail

BUILD_DIR="${1:-build-linux-wpe}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEPS_DIR="${2:-${REPO_ROOT}/.wpe_prebuilt}"

mkdir -p "${DEPS_DIR}/debs"

if [[ "${FETCH_TARBALLS:-0}" == "1" ]]; then
  echo "Downloading upstream WPE source archives to ${DEPS_DIR}..."
  curl -fsSL -o "${DEPS_DIR}/libwpe-1.16.3.tar.xz" "https://wpewebkit.org/releases/libwpe-1.16.3.tar.xz"
  curl -fsSL -o "${DEPS_DIR}/wpebackend-fdo-1.16.1.tar.xz" "https://wpewebkit.org/releases/wpebackend-fdo-1.16.1.tar.xz"
  curl -fsSL -o "${DEPS_DIR}/wpewebkit-2.48.3.tar.xz" "https://wpewebkit.org/releases/wpewebkit-2.48.3.tar.xz"
fi

if command -v apt-get >/dev/null 2>&1 && [[ "$(id -u)" -eq 0 || -x "$(command -v sudo || true)" ]]; then
  SUDO=""
  [[ "$(id -u)" -ne 0 ]] && SUDO="sudo"
  ${SUDO} apt-get update
  ${SUDO} apt-get install -y --no-install-recommends \
    cmake ninja-build g++ pkg-config \
    libwpewebkit-2.0-dev libwpebackend-fdo-1.0-dev libwayland-dev libglib2.0-dev || \
  ${SUDO} apt-get install -y --no-install-recommends \
    cmake ninja-build g++ pkg-config \
    libwpewebkit-1.1-dev libwpebackend-fdo-1.0-dev libwayland-dev libglib2.0-dev
fi

cmake -S "${REPO_ROOT}/app/src/main/cpp" -B "${BUILD_DIR}" -G Ninja \
  -DCMAKE_BUILD_TYPE=Release \
  -DNOKIA_ENABLE_WPE=ON \
  -DBUILD_TESTING=ON

grep -q "NOKIA_HAS_WPE_WEBKIT" "${BUILD_DIR}/build.ninja"
cmake --build "${BUILD_DIR}" --parallel
ctest --test-dir "${BUILD_DIR}" --output-on-failure
