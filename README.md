<p align="center">
  <img src="docs/nokia_os_banner.jpg" alt="Nokia OS — Series 40 • C++20 Core • J2ME" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/shkumaraman/nokia-os/actions/workflows/build.yml"><img src="https://github.com/shkumaraman/nokia-os/actions/workflows/build.yml/badge.svg" alt="Build Status" /></a>
  <a href="https://github.com/shkumaraman/nokia-os/actions/workflows/linux-test.yml"><img src="https://github.com/shkumaraman/nokia-os/actions/workflows/linux-test.yml/badge.svg" alt="Linux Native Tests" /></a>
  <img src="https://img.shields.io/badge/Android-API%2024%2B-3DDC84?style=flat&logo=android&logoColor=white" alt="Android API 24+" />
  <img src="https://img.shields.io/badge/Core-C%2B%2B20%20%7C%20C17%20HAL-00599C?style=flat&logo=cplusplus&logoColor=white" alt="C++20 | C17 HAL" />
  <img src="https://img.shields.io/badge/UI-Kotlin%20%7C%20Compose-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin | Compose" />
  <img src="https://img.shields.io/badge/J2ME-CLDC%201.1%20%2F%20MIDP%202.0-0B57D0?style=flat" alt="J2ME CLDC 1.1 / MIDP 2.0" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-blue?style=flat" alt="License Apache 2.0" /></a>
</p>

# Nokia OS (Nokia 112FE — Series 40)

A keypad-driven **Nokia Series 40 (S40)** operating system built on a portable **C++20 OS Core + C17 HAL + C++20 480×600 RGBA Framebuffer Renderer** (`app/src/main/cpp/`), hosted on Android with a thin Jetpack Compose hardware/IME shell, Room, CameraX, and WebView. All standard OS screens, softkeys, context menus, non-input dialogs, settings, and sharing stay self-contained inside Nokia OS.

## Architecture

| Layer | Location | Responsibility |
| --- | --- | --- |
| **Pure C17 HAL** | `app/src/main/cpp/hal/` | Torch, Media, Camera, USB, Platform service contracts (`nokia_hal.h`, `nokia_platform_services.h`), and **OpenGL ES 3.0 GPU HAL** (`nokia_gpu_hal.h`) |
| **Pure C++20 OS Core & Framebuffer UI** | `app/src/main/cpp/core/` & `app/src/main/cpp/browser/` | `NokiaFramebufferRenderer` & `NokiaFbIcons` (480×600 RGBA pixel UI: Standby, Main Menu grid/list, Lists, Documents, Hero cards, Calculator, Calendar grid, crisp drive/folder/file/Java-cup/game row icons & glossy storage bar cards, Pure OLED Screen Saver / Always-on Display `mode=6`, J2ME Canvas `mode=7`, Frameless Keyguard Lock Screen, Alarm ringing, Active Call/DTMF, Context Menu / Power Options sheet, Info/Confirm Dialogs, Softkey Bar), **`NokiaFontEngine`** (`stb_truetype.h` + 12 bundled Noto Sans `.ttf` fonts + bounds-checked OpenType `GSUB` Single/Ligature shaper + Indic pre-base vowel reordering + 53-form Arabic/Urdu/Kashmiri/Sindhi Presentation Forms + OpenType `GSUB` `init`/`medi`/`fina` joining (`ٽ`/`ڊ`/`ڪ`) & BiDi RTL ordering, zero Android Canvas dependency), `NokiaOsCore` (owning `NokiaAccessibility` & `NokiaDisplayEngine`), `NokiaSettingsService` (26 languages incl. 22 Indian, 12h/24h time, Screen timeout & Always-on Display), `NokiaEmergencyAlertService`, File Manager, Themes, Profiles, Input (`NokiaInputType`), Calculator, Connectivity, Radio, Telephony, Mail (SMTP), Camera, Media Player, Clipboard, Text Editor, Permissions, `NokiaJvmCore`, `NokiaJvmInterpreter`, **`NokiaGpuEngine` + `NokiaJvmGlesBinding`** (direct C++20 `com/nokia/os/gl/GLES30` with zero Kotlin fallback), and `NokiaBrowserController` + `ChromiumContentEngine` (with versioned **`nokia_chromium_c_api.h`** prebuilt C ABI hook) |
| **Platform Backends (`android/` & `linux/`)** | `app/src/main/cpp/platform/` | Android JNI bridges (`nokia_jni_bridge.cpp` incl. `AAssetManager` font loader `nativeInitFonts`, `nokia_jvm_jni_bridge.cpp`, `browser_jni_bridge.cpp`, `nokia_gpu_android.cpp` linking NDK `EGL` + `GLESv3`) → `libnokia_os.so`; Linux kernel backend (`nokia_hal_linux.c`, `nokia_linux_runtime.cpp` incl. `nokia_os_load_fonts`, `nokia_gpu_linux.cpp` Mesa `EGL` + `GLESv3` when available, explicit `GPU ERROR` on GPU-less targets) |
| **Android Host Layer** | `app/src/main/java/com/example/` | Hardware keypad bezel (`PhoneShell`), `S40NativeFramebufferView` (incl. `MIDlet-Icon` overlay aligned to row slots, gated behind menus/dialogs) + `S40CppFbPayload`/`S40CppFbExtras`, toast-free `S40DisplayHost`, Compose hosts strictly for Boot/Recovery, IME text-input dialogs (`S40TextEditorField` zero-width caret), system sheets (`Permission`, `DualSim`, `Usb`, `Share`, `SymbolPicker`, `Install`, `EmergencyAlert`), hardware/media surfaces (CameraX, VideoView, Image Viewer/Editor/Slideshow, `NokiaWebViewportScreen`), OkHttp SMTP, Room DB, and JVM Robolectric test support |

See [docs/ARCHITECTURE_INTERACTION.md](docs/ARCHITECTURE_INTERACTION.md) and [docs/ROADMAP.md](docs/ROADMAP.md) for details.

## Key Features

- **Native C++20 Framebuffer Display (`480×600 RGBA`) & Clean Toast-Free UX**: Standard Series 40 screens (Standby, Main Menu 3×3 grid & list, Contacts, Call Register, Messaging, Settings, Profiles, Themes, File Manager, Gallery & Media Home, Music Player, Live Radio, Voice Recorder, Alarm Clock, Calendar, Calculator, To-Do, Notes, Stopwatch, Countdown Timer, Browser Home/Tabs/Downloads/PageInfo, **Java Apps & Games (`mode=7`)**, Always-on Display (`mode=6`), Keyguard Lock Screen, Active Call, Options context menus, Info/Confirm dialogs, and Softkey bar) render crisply in C++20 via `NokiaFramebufferRenderer` + `NokiaFbIcons` into `S40NativeFramebufferView` with zero Compose fallbacks and zero popup toast banners.
- **Home & Lock Screen Parity, Screen Timeout & Always-On Display**: Both Standby and the frameless dark Keyguard Lock Screen share the exact centered `9×` inline **AM/PM clock → Date → SIM / Operator** layout cleanly without borders or `"Locked"` clutter. **Settings → Display** includes **Screen timeout** (`15 sec` – `5 min`), **Always-on display** (`On` renders a dark OLED Digital/Analogue clock with zero bottom softkey bar; `Off` turns the screen completely black), **Clock style**, and **Power saver** dimming.
- **Power Options Sheet, Confirmation & Force Switch Off**: Holding red **`END_POWER`** (`~420 ms`) wakes/opens the Nokia OS bottom **Options** sheet (**Switch off** / **Restart**; **D-pad Up/Down** navigates, **Left softkey `Select`** opens the **`Switch off?` / `Restart?`** confirmation dialog, **Right softkey `Cancel`** dismisses). Holding **`END_POWER`** continuously (`~2.7 s`) performs an immediate **Force switch off** (`S40BootState.OFF`); pressing/holding while off boots cleanly.
- **Boot & Recovery**: Fast boot option, crash watchdog, and `NOKIA OS RECOVERY` (normal boot, fast boot, safe boot, diagnostics, cache wipe).
- **OS-Wide Settings, 12h AM/PM Clock & 22 Indian Languages**: Driven by C++20 `NokiaSettingsService` — **12-hour AM/PM clock by default** (`h:mm a`, switchable to `24-hour` in **Settings → Time and date → Time format**), **22 Eighth Schedule official Indian languages** (plus English, Spanish, French, German = 26 total) with native scripts, Devanagari multi-tap, RTL flags (`ks`, `sd`, `ur`), date formats, APN/proxy validation, and Dual SIM call routing (`SIM 1`, `SIM 2`, or `Ask always`).
- **Indian Emergency Dialing (Locked / Flight / No-SIM Bypass)**: Driven by C++20 `NokiaTelephonyService` — supports Indian emergency & national helpline numbers (`112`, `100`, `101`, `102`, `108`, `1098`, `181`, `1091`, `1090`, `1930`, `1070`, `1077`, `1078`, `1073`, `1033`, `104`, `1097`, `139`, `1551`, `14416`, `14567`, plus `911`/`999`/`08`/`110`/`118`/`119`) with service labels, bypassing **Keypad lock**, **Flight mode**, **No SIM**, **PIN/PUK lock**, **Call Barring**, **FDN**, and the Dual SIM picker.
- **Emergency Alerts (WEA / Cell Broadcast) & Silent Override**: Driven by C++20 `NokiaEmergencyAlertService` — mandatory **National alerts (CH 4370)** are locked **ON** (greyed out and cannot be disabled), while **Test alerts (CH 4380)**, Extreme, Severe, and AMBER alerts are toggleable in **Settings → Emergency alerts** with history, UTF-8 Devanagari/emoji safety, and full-screen alert overlay. Critical alerts (**National Mandatory, Extreme, Severe**) override the Silent profile using Android **`USAGE_ALARM`** audio + waveform vibration (`VibrationAttributes.USAGE_ALARM` API 33+ / `AudioAttributes.USAGE_ALARM` API 26–32).
- **In-Call DTMF Digit Display**: Classic S40 mid-call keypad buffering (`NokiaTelephonyService`, up to 32 digits `0-9`, `*`, `#`) displays IVR digits in the C++ active-call surface; pressing **Right softkey** clears one digit (or **hold** to clear all), restoring the normal calling view when empty.
- **OS-Wide Themes**: Driven by C++20 `NokiaThemeService` (including neutral titanium **Graphite Silver**), applied across the C++ framebuffer chrome (status bar, headers, highlights, softkey bar, Calculator, Calendar, Hero cards) as well as Camera, Media/Editor, Browser, Recovery, and J2ME screens.
- **File Manager & Apps/Games UI**: C++20 `NokiaFileManagerService` + `NokiaFbIcons` with real `StatFs` Phone memory / SD card usage cards (actual used / total / free + color-coded progress bar & `%`, no right-side `"Phone"` label), bracket-free folder names with live item counts (`Empty`, `1 item`, `N items`), classic blue-cup + red-steam Java icon, game controller icon, real extracted `.jar` `MIDlet-Icon` PNG overlays both **before and after install** (hidden safely when context menus or dialogs open), full CRUD (create, rename, copy, cut, paste, move, duplicate, delete, find, sort), live SD detection, and 32 MB `.jar` safety validation.
- **Keypad, Input Types & 2-Tab Picker**: `NokiaInputService` & `NokiaTextEditor` enforce `NokiaInputType` (`TEXT`, `NUMBER`, `PHONE`, `PASSWORD`, `PIN`, `DATE`, `TIME`, `EMAIL`, `URL`), the 2-tab `[Emoji] [Symbol]` `*` grid picker, Dialer `+` entry (double-tap `*` or hold `*`/`0`), zero-gap overlay caret fields (`S40TextEditorField`) inside IME input dialogs, and safe UTF-8/UTF-16 JNI marshaling across dialogs, Contacts, Calendar **Jump to date**, and browser inputs.
- **Web Browser & Mail**: Direct HTTPS launch to `https://www.google.com`, C++20 `NokiaBrowserController` D-pad pointer with Android-style dynamic cursors, `.jar`/`.jad` downloads, and native SMTP **Mail** via `NokiaMailService`.
- **Camera, Gallery & Media**: Real CameraX photo/video capture, Gallery photo viewer/editor/slideshow and video playback (`VideoPlayer`), C++20 `NokiaMediaPlayerService`-driven Music, Radio & Recorder UI, and Torch (long-press **Up** on Standby).
- **Native Share & Clipboard**: Unified bottom-up Share Sheet (`NokiaShare`) for Message, Contact, E-mail, Notes, Copy, and Bluetooth.
- **USB & Real Telemetry**: C17 USB mode bottom sheet (`File storage` / `Charge only`), live SIM/signal/battery state with zero fake values, and `NokiaOsCore`-owned Accessibility settings.

## J2ME (`.jar` / `.jad`) Runtime & Sandbox

Live `.jar` / `.jad` bytecode runs in **pure C++20 `NokiaJvmInterpreter`** (`libnokia_os.so` via `nokia_jvm_jni_bridge.cpp` + `NativeJvmEngine` in `JvmRuntimeEngine.kt`) with no Kotlin/Compose fallback on Android hardware, composited directly by **`NokiaFramebufferRenderer` (`mode=7`)** with thread-safe class init, cooperative step-budget resets, `java/lang/Class` refs, `String`/object/array receiver marshaling, array write-back, and explicit Nokia OS `VM ERROR` (`mode=3`) reporting. Pressing **End** inside a game opens an **`Exit game?`** sheet (**L = Cancel**, **R = Exit**).

**Default-deny sandbox (`NokiaPermissionService`):**
- Undeclared capabilities are blocked silently without prompting.
- Declared permissions prompt once via bottom sheet (**L = Allow**, **OK = Once** for Camera/Mic/Location, **R = Deny**).
- Supported tokens (via `MIDlet-Permissions` / `MIDlet-Permissions-Opt` in `MANIFEST.MF` or `.jad`): `internet`, `file_access`, `camera`, `microphone`, `location`, `contacts`, `call_logs`, `phone`, `sms`, `calendar`, `bluetooth`, `sensors`, `vibration`, `notifications`, `media`, `app_storage`.

```manifest
MIDlet-1: Example App, /icon.png, com.example.ExampleMidlet
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MIDlet-Permissions: javax.microedition.io.Connector.http
```

## Host Permissions (Least-Privilege)

Only `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, and optional runtime `CAMERA` (no broad storage/media permissions).

## Current Limitations

- **Android Host Layer Required (Not a Bare-Metal OS):** Hardware/media surfaces (CameraX, `VideoView`/`MediaPlayer`, Image Viewer/Editor/Slideshow, WebView), Boot/Recovery overlays, IME text-input dialogs, system sheets (`Permission`, `DualSim`, `Usb`, `Share`, `SymbolPicker`, `Install`, `EmergencyAlert`), Room DB, `OkHttp` SMTP, and audio/vibration/storage bridges still run on the Android host layer.
- **J2ME Compatibility & Host Callbacks:** While bytecode runs in pure C++20 `NokiaJvmInterpreter` (`libnokia_os.so`, with cached member-ref/method/field lookup and batched step telemetry), **`com/nokia/os/gl/GLES30`** executes directly inside C++20 `NokiaGpuEngine` over NDK/Linux `EGL` + `GLESv3` (zero Kotlin GL fallback; GPU-less devices report explicit `GPU ERROR`, while 2D apps continue on CPU `NokiaFramebufferRenderer`), and `LOADING` / LCDUI `Form` / `List` / `Alert` screens render natively in C++20 `NokiaFramebufferRenderer` (`mode=1`/`mode=2`/`mode=7`), `.jar` archive parsing, MIDP host callbacks, and RMS storage remain on the Kotlin/Android host. Deprecated M3G 3D (`JSR-184`), Bluetooth OBEX, raw socket/SMS connectors, and mounted `FileConnection` read/write are intentionally out of scope.
- **C++ Framebuffer Text Rendering:** `NokiaFramebufferRenderer` now uses pure C++20 **`NokiaFontEngine`** (`stb_truetype.h` + 12 bundled Noto Sans `.ttf` fonts covering Latin, Devanagari, Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu, Kannada, Malayalam, Ol Chiki, and Arabic) with a lightweight OpenType `GSUB` (`SingleSubst`/`LigatureSubst`/`ExtensionSubst`) shaper, Indic pre-base vowel reordering, Arabic/Urdu/Kashmiri/Sindhi contextual joining, and basic BiDi visual ordering (falling back to 5×7 ASCII bitmap only if font assets are not mounted). Complex `GPOS` mark-to-mark attachment and full Unicode BiDi (UAX #9) edge cases would still require HarfBuzz/FriBidi.
- **Browser Backend (WebView Removed):** Android `WebView` (`NoImeWebView`, `CookieManager`, `WebStorage`, `WebSettings`) has been **completely removed**. `ChromiumContentEngine` behind `IBrowserEngine` communicates exclusively via the versioned C17 ABI in `nokia_chromium_c_api.h` (lifecycle, callbacks, `attach_surface`, `copy_frame_rgba`, input events, `clear_browsing_data`), auto-loaded at runtime via `platform/common/ChromiumDynamicLoader.hpp` (`dlopen`/`dlsym("nokia_chromium_get_api_v1")`). On Linux/OS, `browser/backends/chromium/wrappers/nokia_cef_wrapper.cpp` compiles into `libnokia_chromium_content.so` via `-DNOKIA_CEF_ROOT=/path/to/cef` (~150–300 MB prebuilt CEF, no 100+ GB source checkout). When `libnokia_chromium_content.so` is not bundled, the UI honestly reports loader diagnostics instead of falling back to Android WebView. See `app/src/main/cpp/browser/backends/chromium/BUILD_CHROMIUM.md`.
- **Host/Device Verification Gaps:** Embedded Linux Wayland/X11/D-Bus hosts and hardware-dependent features (live Dual SIM carrier calls, cellular WEA broadcasts CH 4370–4380, Bluetooth, physical TalkBack/TTS) are not exercised in automated CI containers.
- **Test-Only Scaffolding:** `JvmInterpreter.kt` and `S40TestScreenStubs.kt` remain strictly under `app/src/test/` for local Robolectric tests (never shipped on real devices), and `NokiaNativeBridge` retains host-side fallback logic only when `libnokia_os.so` is absent in JVM tests.

## Roadmap

See [docs/ROADMAP.md](docs/ROADMAP.md) for the complete milestone breakdown:

- **Completed:** Pure C++20 OS core & 480×600 framebuffer UI, 26-language `NokiaFontEngine` (12 bundled Noto Sans TTFs + Indic/RTL shaping), J2ME `NokiaJvmInterpreter` (native LCDUI `mode=1`/`2`/`7` + diagnostics), `NokiaGpuEngine` GLES 3.0 stack (optional preview demo removed; Display Settings has 14 real options), upgraded File Manager & `MIDlet-Icon` UI, and the versioned prebuilt Chromium/CEF C ABI (`nokia_chromium_c_api.h`).
- **Active:** Prebuilt Chromium / CEF wrapper library (`libnokia_chromium_content.so`) exporting `nokia_chromium_get_api_v1(...)` with frame, DOM focus, and navigation callbacks.
- **Planned:** Embedded Linux DRM/evdev/D-Bus platform drivers, optional HarfBuzz/FriBidi `GPOS`/UAX #9 shaping, and physical device verification.

## Building & Testing

```bash
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```

CI builds debug APKs via `.github/workflows/build.yml`, and runs the portable Linux CMake/CTest suite (both headless GPU-less and Mesa EGL/GLES 3.0) via `.github/workflows/linux-test.yml`.
