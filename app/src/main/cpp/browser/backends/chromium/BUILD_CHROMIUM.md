# Integrating Chromium into Nokia OS

Nokia OS keeps Chromium outside this repository so normal builds stay fast and small. You have **two options** depending on your target and disk budget.

## Option A (Recommended): Prebuilt CEF / Chromium via C ABI (`~150–300 MB`, NO 100+ GB Checkout)

The portable **C++20 OS core** contains **zero Android `WebView`**. Native browser execution runs through the versioned C17 ABI contract in [`nokia_chromium_c_api.h`](nokia_chromium_c_api.h) (lifecycle, unified mobile Chrome `user_agent`, bidirectional `NokiaChromiumHostCallbacksV1` → `IBrowserHostObserver` → JNI callback dispatcher, `attach_surface`/`detach_surface`, offscreen `copy_frame_rgba`, keypad/pointer/scroll/edge/activate events, multi-tab sync, `clear_browsing_data`, DOM focus scan, pointer hover inspection, editable text-input hook, caret text injection, selection read, and manual-only download notifications). On Android APKs where `libnokia_chromium_content.so` is not bundled, only the thin Android host layer falls back to hardened `Android WebView` (`NokiaAndroidWebViewFallback.kt`), sharing `NokiaBrowserViewportOverlay` with `CR` mode.

1. **Ready-to-build Linux/OS CEF C++ OSR wrapper (verified against real CEF 150 headers)**: [`wrappers/nokia_cef_wrapper.cpp`](wrappers/nokia_cef_wrapper.cpp) implements `NokiaChromiumApiTable` v1 over the official prebuilt Linux CEF C++ Off-Screen Rendering API (`CefApp`, `CefClient`, `CefRenderHandler`, `CefLoadHandler`, `CefDisplayHandler`, `CefDownloadHandler`, `CefRequestHandler`, `CefLifeSpanHandler`) with `CefSettings.user_agent`, `can_go_back`/`can_go_forward` navigation telemetry, dirty-rect BGRA→RGBA swizzling, `nokia_gpu_hal` blit support, DOM focus/hover/selection/editable JS hooks, TLS certificate cancellation, single-tab popup routing (`CEF_VERSION_MAJOR >= 131` `popup_id` guard), and manual-only `.jar`/`.jad`/file downloads, and exports `nokia_chromium_get_api_v1`.
   - **Automated one-command fetch & build (also runs in GitHub Actions `chromium-cef-linux`)**:
     ```bash
     bash scripts/fetch_and_build_cef_linux.sh
     ```
   - Or manual CMake invocation:
     ```bash
     cmake -S app/src/main/cpp -B build-os -DNOKIA_CEF_ROOT=/path/to/cef_binary_linux64
     cmake --build build-os --target nokia_os_linux nokia_chromium_content
     ```
     > Note: `nokia_cef_wrapper.cpp` compiles when `-DNOKIA_CEF_ROOT` points to a real Linux CEF C++ binary distribution containing `include/cef_app.h` (linking `libcef` + `libcef_dll_wrapper` with `$ORIGIN` RPATH). Android APK packaging already configures `androidResources.noCompress` for `.pak`, `.dat`, and `.bin` in `app/build.gradle.kts`.
2. **Automatic dynamic loading is already wired**: Linux (`linux_browser_host.cpp`) and Android JNI (`browser_jni_bridge.cpp`) use `platform/common/ChromiumDynamicLoader.hpp` (`dlopen` + `dlsym("nokia_chromium_get_api_v1")`) to validate and attach `libnokia_chromium_content.so` automatically at startup.
3. Place `libnokia_chromium_content.so` (plus `libcef.so` and `.pak`/`.dat` resources) on `LD_LIBRARY_PATH` (Linux/OS) or in the host library path.
4. **Platform availability note**: Official **CEF** publishes prebuilt binaries for **Linux, Windows, and macOS** (not Android). For custom Chromium builds, implement the same `nokia_chromium_c_api.h` contract over your Chromium Content API `.so` (Option B below). On Android APKs without a bundled `.so`, `NokiaAndroidWebViewFallback` (`WV` badge) serves as the active runtime backend.

## Option B (Advanced): Full Source Chromium Content API Build

Do **not** attempt a full Chromium link inside a <=12 GB RAM container with zero swap.

### Recommended Build Host
- Linux `x86_64` host, >=32 GB RAM (64 GB recommended) + 16 GB swap, >=130 GB free SSD.
- `depot_tools` installed on `PATH`.

### Android Content API Artifacts
1. Checkout Chromium (`fetch --nohooks android` -> `gclient sync`).
2. Copy `gn_configs/android_arm64.gn` (or `android_arm32.gn`) into `out/nokia_android_arm64/args.gn`.
3. Build `content_shell_apk` / custom `nokia_chromium_content` shared library target:
   - `autoninja -C out/nokia_android_arm64 libnokia_chromium_content.so content_shell_pak icudtl.dat v8_context_snapshot.bin`
4. Copy `libnokia_chromium_content.so` into `app/src/main/jniLibs/<abi>/` and `.pak`/`.dat` assets into `app/src/main/assets/chromium/`.
5. Configure CMake with `-DNOKIA_CHROMIUM_ROOT=/path/to/chromium/out` to enable `NOKIA_HAS_CHROMIUM_CONTENT=1`.

### Embedded Linux (`arm64` / `arm32` / Experimental `riscv64`)
1. Checkout Chromium (`fetch --nohooks linux` -> `gclient sync`).
2. Install cross-sysroots (`./build/linux/sysroot_scripts/install-sysroot.py --arch=arm64` / `arm` / `riscv64`).
3. Use `gn_configs/linux_arm64.gn` (or `linux_arm32.gn` / `linux_riscv64.gn`).
4. Build `nokia_chromium_content` + `icudtl.dat` + `content_resources.pak` and pass `-DNOKIA_CHROMIUM_ROOT=...` to `cmake -S app/src/main/cpp -B build`.

## Sandboxing & Licensing Notice
- On Android, keep Chromium's `android:isolatedProcess="true"` renderer services declared when bundling `libnokia_chromium_content.so`.
- Bundle generated `credits.html` from `tools/licenses/licenses.py` for BSD/MIT/Apache/LGPL attribution.
