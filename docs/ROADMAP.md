# Nokia OS — Roadmap

This roadmap tracks completed milestones, active work, and planned next steps across the pure C++20 OS core, C17 HAL, Android host shell, and Linux/Chromium targets.

## Completed

### Core OS, Framebuffer UI & Localization
- Pure C++20 OS core (`NokiaOsCore`, `NokiaSettingsService`, `NokiaTelephonyService`, `NokiaEmergencyAlertService`, `NokiaConnectivityService`, `NokiaFileManagerService`, `NokiaMediaPlayerService`, `NokiaMailService`, `NokiaCalculatorService`, `NokiaThemeService`, `NokiaProfileService`, `NokiaInputService`, `NokiaPermissionService`).
- 480×600 RGBA C++20 pixel framebuffer renderer (`NokiaFramebufferRenderer`, `NokiaFbIcons`, `NokiaUiEngine`) covering Standby, Main Menu grid/list, Lists, Documents, Hero cards, Calculator, Calendar grid, Screen Saver / Always-on Display (`mode=6`), Keyguard Lock Screen, Alarm, Active Call / DTMF, Options / Power Options sheets, Dialogs, and Softkey bar.
- Pure C++20 typography engine (`NokiaFontEngine` + `stb_truetype.h` + 12 bundled Noto Sans `.ttf` fonts) supporting all **26 languages** (incl. 22 Indian Eighth Schedule languages + RTL `ks`/`sd`/`ur`), multi-tap keypad layouts, Indic pre-base vowel reordering, and Arabic/Urdu/Kashmiri/Sindhi presentation/GSUB joining.
- Clean **File Manager, Gallery, Installer & Apps/Games UI**: real device storage telemetry (`StatFs` used/total/free + color-coded progress bar, no right-side `"Phone"` label), bracket-free folder names with live item counts, crisp C++20 drive/folder/file/game icons, classic blue-cup + red-steam Java icon, real extracted `.jar` `MIDlet-Icon` PNG overlays both pre- and post-install (gated behind context menus/dialogs), and audited move/paste/rename clipboard consistency.

### J2ME Runtime & OpenGL ES 3.0 Stack
- Pure C++20 bytecode interpreter (`NokiaJvmInterpreter`) with cached lookups, batched step counting, `VM diagnostics`, and explicit `VM ERROR` (`mode=3`) reporting.
- Expanded CLDC 1.1 / MIDP 2.0, `javax.microedition.lcdui.game` (`Layer`, `Sprite`, `TiledLayer`), `DirectGraphics`, `com/nokia/mid/sound/Sound`, and RMS `RecordEnumeration` coverage.
- LCDUI `LOADING`, `Form`, `List`, and `Alert` rendered directly in C++20 `NokiaFramebufferRenderer` (`mode=1`/`mode=2`/`mode=7`).
- Pure C17/C++20 **OpenGL ES 3.0 stack** (`nokia_gpu_hal.h`, `NokiaGpuEngine`, `NokiaJvmGlesBinding` for `com/nokia/os/gl/GLES30`) on Android NDK `EGL`+`GLESv3` and Linux Mesa `EGL`+`GLESv3` (with the optional `NokiaGpuDemo` / `NativeDisplayMidlet` preview cleanly removed; Display Settings holds 14 real options).

### Chromium / Browser (WebView Removed — Pure OS Chromium ABI)
- Pure C++20 `NokiaBrowserController` (URL security policy, low-RAM tab eviction, D-pad spatial focus, pointer engine, and Android-style dynamic cursors).
- Complete **C17 Prebuilt Chromium/CEF ABI v1** (`nokia_chromium_c_api.h` — lifecycle, `set_callbacks`, `attach_surface`/`detach_surface`, `copy_frame_rgba`, `send_key_event`, `send_pointer_event`, `clear_browsing_data`) wired into `ChromiumContentEngine`, `NokiaBrowserController`, `browser_jni_bridge.cpp`, and `linux_browser_host.cpp`.
- Automatic POSIX runtime loader (`platform/common/ChromiumDynamicLoader.hpp` via `dlopen`/`dlsym("nokia_chromium_get_api_v1")`).
- Linux/OS **CEF C API offscreen wrapper** (`browser/backends/chromium/wrappers/nokia_cef_wrapper.cpp`) wired to CMake option `-DNOKIA_CEF_ROOT=/path/to/cef` to build `libnokia_chromium_content.so`.
- **Android WebView completely removed** (`NoImeWebView`, `CookieManager`, `WebStorage`, `WebSettings`, `WebChromeClient` dropped); browser viewport pulls live RGBA frames from `ChromiumContentEngine::copyFrameRgba` when `libnokia_chromium_content.so` is present and honestly displays loader diagnostics when unbound.
- Linux CI workflow (`.github/workflows/linux-test.yml`) running portable CMake/CTest builds (headless and Mesa EGL/GLES 3.0).

## In Progress

### Runtime Prebuilt Chromium / CEF Binary Packaging
- Package and verify a prebuilt Linux/OS CEF binary distribution (`-DNOKIA_CEF_ROOT=...`) producing `libnokia_chromium_content.so` on a Linux host with real browser UI verification (DOM focus extraction, navigation state callbacks, IME/text-input forwarding).
- Verify hardware-accelerated surface presentation (`attach_surface`) on target Linux DRM/Wayland hardware.

## Planned

### Embedded Linux Hardware Drivers
- Complete framebuffer/DRM display presentation, evdev keypad input, ALSA/PulseAudio audio, and D-Bus system services in `app/src/main/cpp/platform/linux/`.

### Advanced Shaping & Text Layout
- Evaluate optional HarfBuzz/FriBidi integration for complex OpenType `GPOS` mark-to-mark attachment and full Unicode BiDi (UAX #9) edge cases.

### UI Consolidation & Physical Device Validation
- Migrate remaining non-IME, non-hardware system sheets toward `NokiaUiEngine` / `NokiaFramebufferRenderer` where practical.
- Validate live Dual SIM routing, carrier WEA emergency alerts (CH 4370–4380), CameraX capture, Bluetooth sharing, and TalkBack/TTS on physical handsets.
