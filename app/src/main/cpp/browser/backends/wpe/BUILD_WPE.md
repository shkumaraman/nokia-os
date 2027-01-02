# WPE WebKit Backend (`libnokia_wpe_webkit.so`)

Linux browser engine for Nokia S40 OS (`nokia_os_runner` / `libnokia_os_linux.so`). Built for 512 MB–1 GB embedded Linux targets with low RAM/flash footprint, fast cold start, and native Wayland/FDO SHM offscreen compositing.

## Debian Trixie / Sid Build

> Note: `libwpewebkit-2.0-dev` and `libwpebackend-fdo-1.0-dev` ship natively on **Debian Trixie/Sid** (used by `.github/workflows/linux-test.yml`). Ubuntu dropped `wpewebkit` from default apt repositories.

```bash
bash scripts/fetch_and_build_wpe_linux.sh build-linux-wpe
```

Or manually (Debian Trixie/Sid):

```bash
sudo apt-get update
sudo apt-get install -y --no-install-recommends \
  cmake ninja-build g++ pkg-config \
  libwpewebkit-2.0-dev libwpebackend-fdo-1.0-dev libwayland-dev libglib2.0-dev \
  libegl-dev libgles-dev

cmake -S app/src/main/cpp -B build-linux-wpe -G Ninja \
  -DCMAKE_BUILD_TYPE=Release \
  -DNOKIA_ENABLE_WPE=ON \
  -DBUILD_TESTING=ON

cmake --build build-linux-wpe --parallel
ctest --test-dir build-linux-wpe --output-on-failure
```

This produces `build-linux-wpe/libnokia_wpe_webkit.so`, which `LinuxBrowserHost` loads automatically via `dlopen` (`WpeDynamicLoader`).

## Low-RAM Defaults

- `WEBKIT_CACHE_MODEL_DOCUMENT_VIEWER`
- Page cache (bfcache) disabled
- Single active web view on 512 MB profile (background tabs evicted)
- Strict TLS (`WEBKIT_TLS_ERRORS_POLICY_FAIL`)
- Downloads notify `onDownloadRequested` only (never auto-executed)
