# Nokia OS — Roadmap

This document tracks completed work and the remaining external/hardware milestones across the C++20 OS core, C17 HAL, Android host shell, and Embedded Linux/Chromium targets.

## Completed

### Core OS, Framebuffer UI & Localization
- Pure C++20 OS core (`NokiaOsCore`, `NokiaSettingsService`, `NokiaTelephonyService`, `NokiaEmergencyAlertService`, `NokiaConnectivityService`, `NokiaFileManagerService`, `NokiaMediaPlayerService`, `NokiaMailService`, `NokiaCalculatorService`, `NokiaThemeService`, `NokiaProfileService`, `NokiaInputService`, `NokiaPermissionService`).
- 480×600 RGBA C++20 pixel framebuffer renderer (`NokiaFramebufferRenderer`, `NokiaFbIcons`, `NokiaUiEngine`) covering Standby, Main Menu grid/list, Lists, Documents, Screen Saver / Always-on Display (`mode=6`), Keyguard Lock Screen, Alarm, borderless Dialer & Active Call / DTMF, Options / Power Options sheets, Dialogs, and Softkey bar.
- Authentic borderless Series 40 hero layouts with central anti-aliased vector art: **Live Radio** (FM antenna receiver, live dot & tuner band scale), **Music Player** (vinyl disc + XpressMusic badge, equalizer & seekbar), **Voice Recorder** (condenser microphone & level meter), **Countdown Timer** (circular progress ring), **Stopwatch** (chronograph icon), and borderless Calculator/Editor screens.
- Pure C++20 typography engine (`NokiaFontEngine` + `stb_truetype.h` + 12 bundled Noto Sans `.ttf` fonts) supporting all **26 languages** (incl. 22 Indian Eighth Schedule languages + RTL `ks`/`sd`/`ur`), multi-tap keypad layouts, Indic pre-base vowel reordering, and Arabic/Urdu/Kashmiri/Sindhi presentation/GSUB joining.
- Clean **File Manager, Gallery, Installer & Apps/Games UI**: real device storage telemetry (`StatFs` used/total/free + color-coded progress bar, no right-side `"Phone"` label), bracket-free folder names with live item counts, dense 5-folder viewport sizing, crisp C++20 drive/folder/file/game icons, classic blue-cup + red-steam Java icon, real extracted `.jar` `MIDlet-Icon` PNG overlays both pre- and post-install (gated behind context menus/dialogs), and full CRUD/clipboard consistency.

### Video Player, Camera & Media
- `NokiaVideoPlayerScreen` powered by `TextureView` + `MediaPlayer` with natural aspect-ratio `FIT` (default, zero stretch) and `FILL` scaling toggle, interactive scrub seekbar, auto-hiding playback HUD, and seamless bezelless **Fullscreen cinema mode** (`0` key, double-tap, HUD button, or Options menu; first Back exits fullscreen without restarting playback).
- Real CameraX photo/video capture, Gallery photo viewer/editor/slideshow, and background audio/radio services.

### J2ME Runtime & OpenGL ES 3.0 Stack
- Pure C++20 bytecode interpreter (`NokiaJvmInterpreter`) with cached lookups, batched step counting, `VM diagnostics`, and explicit `VM ERROR` (`mode=3`) reporting.
- Expanded CLDC 1.1 / MIDP 2.0, `javax.microedition.lcdui.game` (`Layer`, `Sprite`, `TiledLayer`), `DirectGraphics`, `com/nokia/mid/sound/Sound`, and RMS `RecordEnumeration` coverage.
- LCDUI `LOADING`, `Form`, `List`, and `Alert` rendered directly in C++20 `NokiaFramebufferRenderer` (`mode=1`/`mode=2`/`mode=7`).
- Pure C17/C++20 **OpenGL ES 3.0 stack** (`nokia_gpu_hal.h`, `NokiaGpuEngine`, `NokiaJvmGlesBinding` for `com/nokia/os/gl/GLES30`) on Android NDK `EGL`+`GLESv3` and Linux Mesa `EGL`+`GLESv3`.

### Chromium C ABI (WebView Removed) & Embedded Linux Baseline
- Complete **C17 Prebuilt Chromium/CEF ABI v1** (`nokia_chromium_c_api.h` — lifecycle, `set_callbacks`, `attach_surface`/`detach_surface`, `copy_frame_rgba`, `send_key_event`, `send_pointer_event`, `clear_browsing_data`) wired into `ChromiumContentEngine`, `NokiaBrowserController`, `browser_jni_bridge.cpp`, and `linux_browser_host.cpp`.
- Automatic POSIX runtime loader (`platform/common/ChromiumDynamicLoader.hpp`) and Linux/OS CEF offscreen wrapper (`browser/backends/chromium/wrappers/nokia_cef_wrapper.cpp` via `-DNOKIA_CEF_ROOT=...`).
- **Android WebView completely removed**; `NokiaWebViewportScreen` pulls live RGBA frames when `libnokia_chromium_content.so` is present and displays honest loader diagnostics otherwise.
- Embedded Linux HAL (`nokia_hal_linux.c` & `nokia_platform_services_linux.c`) supporting `/dev/fb0` (32-bpp ARGB & 16-bpp RGB565), multi-device `/dev/input/event*` `evdev` scanning, sysfs backlight/flashlight/vibrator/power_supply/UDC USB gadget, V4L2 `/dev/video0` probe, POSIX file storage, custom platform provider registration hooks, and Linux CI workflow (`.github/workflows/linux-test.yml`).

---

## Remaining (External SDKs & Physical Hardware Only)

1. **Prebuilt Chromium / CEF Distribution Packaging (`libnokia_chromium_content.so`)**:
   - Bundle/build an external prebuilt CEF or Chromium Content binary (`-DNOKIA_CEF_ROOT=/path/to/cef`) on a Linux/Android Chromium build host and verify live webpage frame capture, DOM focus extraction, IME text-input forwarding, and `attach_surface` DRM/Wayland presentation.
2. **Embedded Linux Full Audio, Camera Encoding & Desktop Services**:
   - Replace stub/probe hooks in `nokia_hal_linux.c` / `nokia_platform_services_linux.c` when targeting dedicated Linux boards: DRM/KMS+GBM display backend, ALSA/PipeWire PCM playback & beep synthesis, V4L2 frame/video capture encoder + FFmpeg thumbnail decoder, and optional D-Bus/desktop Share & Accessibility providers.
3. **Optional Advanced Text Shaping (`GPOS` / Full UAX #9 BiDi)**:
   - Evaluate optional HarfBuzz/FriBidi integration for rare OpenType `GPOS` mark-to-mark attachment and complex nested Unicode BiDi edge cases beyond `NokiaFontEngine`'s built-in `GSUB`/Indic/Arabic shaper.
4. **Physical Device Hardware QA**:
   - Validate live Dual SIM carrier calling, cellular WEA broadcasts (CH 4370–4380), Bluetooth hardware pairing, and physical TalkBack/TTS on real handsets.
