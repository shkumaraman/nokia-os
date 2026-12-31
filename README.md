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
| **Pure C++20 OS Core & Framebuffer UI** | `app/src/main/cpp/core/` & `app/src/main/cpp/browser/` | `NokiaFramebufferRenderer` & `NokiaFbIcons` (480×600 RGBA pixel UI: Standby, Main Menu grid/list, Lists, Documents, Hero cards, Calculator, Calendar grid, Pure OLED Screen Saver / Always-on Display `mode=6`, J2ME & **GLES 3.0 Live Demo Canvas `mode=7`**, Frameless Keyguard Lock Screen, Alarm ringing, Active Call/DTMF, Context Menu / Power Options sheet, Info/Confirm Dialogs, Softkey Bar), **`NokiaFontEngine`** (`stb_truetype.h` + 12 bundled Noto Sans `.ttf` fonts + bounds-checked OpenType `GSUB` Single/Ligature shaper + Indic pre-base vowel reordering + 49-letter Arabic/Urdu/Kashmiri/Sindhi contextual joining & BiDi RTL ordering, zero Android Canvas dependency), `NokiaOsCore` (owning `NokiaAccessibility`, `NokiaDisplayEngine` & lazy `NokiaGpuDemo`), `NokiaSettingsService` (26 languages incl. 22 Indian, 12h/24h time, Screen timeout & Always-on Display), `NokiaEmergencyAlertService`, File Manager, Themes, Profiles, Input (`NokiaInputType`), Calculator, Connectivity, Radio, Telephony, Mail (SMTP), Camera, Media Player, Clipboard, Text Editor, Permissions, `NokiaJvmCore`, `NokiaJvmInterpreter`, **`NokiaGpuEngine` + `NokiaGpuDemo` + `NokiaJvmGlesBinding`** (direct C++20 `com/nokia/os/gl/GLES30` & built-in `NativeDisplayMidlet` shader preview with zero Kotlin fallback), and `NokiaBrowserController` |
| **Platform Backends (`android/` & `linux/`)** | `app/src/main/cpp/platform/` | Android JNI bridges (`nokia_jni_bridge.cpp` incl. `AAssetManager` font loader `nativeInitFonts`, `nokia_jvm_jni_bridge.cpp`, `browser_jni_bridge.cpp`, `nokia_gpu_android.cpp` linking NDK `EGL` + `GLESv3`) → `libnokia_os.so`; Linux kernel backend (`nokia_hal_linux.c`, `nokia_linux_runtime.cpp` incl. `nokia_os_load_fonts`, `nokia_gpu_linux.cpp` Mesa `EGL` + `GLESv3` when available, explicit `GPU ERROR` on GPU-less targets) |
| **Android Host Layer** | `app/src/main/java/com/example/` | Hardware keypad bezel (`PhoneShell`), `S40NativeFramebufferView` + `S40CppFbPayload`/`S40CppFbExtras`, toast-free `S40DisplayHost`, Compose hosts strictly for Boot/Recovery, IME text-input dialogs (`S40TextEditorField` zero-width caret), system sheets (`Permission`, `DualSim`, `Usb`, `Share`, `SymbolPicker`, `Install`, `EmergencyAlert`), hardware/media surfaces (CameraX, VideoView, Image Viewer/Editor/Slideshow, `NokiaWebViewportScreen`), OkHttp SMTP, Room DB, and JVM Robolectric test support |

See [docs/ARCHITECTURE_INTERACTION.md](docs/ARCHITECTURE_INTERACTION.md) for details.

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
- **File Manager**: C++20 `NokiaFileManagerService` with Phone memory / SD card root browser, custom folders (create, rename, copy, cut, paste, move, duplicate, delete, find, sort), live SD detection, and 32 MB `.jar` safety validation.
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
- **Browser Backend:** The Chromium Content API backend behind `IBrowserEngine` requires a separate prebuilt Chromium SDK (`app/src/main/cpp/browser/backends/chromium/BUILD_CHROMIUM.md`). On Android, browsing runs on WebView with controlled `evaluateJavascript` gated by `BrowserClipboardPolicy`.
- **Host/Device Verification Gaps:** Linux CTest binaries (`nokia_os_native_test`, `nokia_browser_native_test`), Wayland/X11/D-Bus embedded Linux hosts, and hardware-dependent features (live Dual SIM carrier calls, cellular WEA broadcasts CH 4370–4380, Bluetooth, physical TalkBack/TTS) are not exercised in Android-only CI/build containers.
- **Test-Only Scaffolding:** `JvmInterpreter.kt` and `S40TestScreenStubs.kt` remain strictly under `app/src/test/` for local Robolectric tests (never shipped on real devices), and `NokiaNativeBridge` retains host-side fallback logic only when `libnokia_os.so` is absent in JVM tests.

## Roadmap

- **J2ME Native Rendering & API Coverage** *(Finalized)*
  - ~~Move LCDUI `LOADING`, `Form`, `List`, and `Alert` rendering from Kotlin `Canvas` (`MidletVmEngine.kt`) into C++20 `NokiaFramebufferRenderer`.~~ *(Done)*
  - ~~Add clearer diagnostics for unsupported MIDlet APIs and per-app step telemetry.~~ *(Done — available in `Options → VM diagnostics` and `VM ERROR` cards)*
  - ~~Expand CLDC 1.1 / MIDP 2.0, `javax.microedition.lcdui.game`, and Nokia UI API coverage~~ *(Done — added `Layer`/`LayerManager`/`Sprite`/`TiledLayer` with exact alpha pixel-level collision incl. rotated transforms, `DirectGraphics` `fillPolygon`/`drawPolygon`/`drawPixels`/5-arg `drawImage`, `com/nokia/mid/sound/Sound`, `RecordEnumeration` live `keepUpdated` + RMS metadata, LCDUI widgets incl. `ImageItem`, stateful `Player`/`VolumeControl`, and CLDC 1.1 numeric/stream/collection APIs)*
  - ~~Optimize bytecode dispatch & class/member caching~~ *(Done — C++20 `NokiaJvmInterpreter` member-ref/method/field-template/arg-type caching + batched step counting, and thread-safe memoized `JarClassLoader`)*
  - ~~Add future-proof OpenGL ES 3.0 GPU stack inside Nokia OS~~ *(Done — pure C17 `nokia_gpu_hal.h`, C++20 `NokiaGpuEngine` + `NokiaGpuDemo` (powers built-in `NativeDisplayMidlet` / Native SDK preview with real `#version 300 es` shaders, VAO, VBO & neon grid) + `NokiaJvmGlesBinding` for `com/nokia/os/gl/GLES30`, Android NDK `EGL`+`GLESv3` & Linux Mesa `EGL`+`GLESv3` drivers, zero Kotlin fallback, explicit `GPU ERROR` card on GPU-less targets)*
- **Native Unicode, Indic & RTL Framebuffer Typography** *(Implemented — lightweight shaper)*
  - ~~Replace ASCII transliteration in `NokiaFramebufferRenderer` with a compact UTF-8 glyph atlas and shaping support for all 22 Indian languages and RTL scripts (`ks`, `sd`, `ur`).~~ *(Done — pure C++20 `NokiaFontEngine` with `stb_truetype.h`, 12 bundled Noto Sans `.ttf` fonts, bounds-checked `GSUB` Single/Ligature shaping, Indic pre-base vowel reordering, 49-letter Arabic/Urdu/Kashmiri/Sindhi Presentation Forms contextual joining, and RTL header/list/paragraph alignment; loaded via `AAssetManager` on Android and `nokia_os_load_fonts` on Linux)*
- **Native Linux & Chromium Content Backend**
  - Integrate prebuilt Chromium Content API builds for Android and embedded Linux (`arm64`, `arm32`, `riscv64`).
  - Add host Linux CMake/CTest execution to CI and complete framebuffer/DRM, keypad evdev, and D-Bus platform drivers in `app/src/main/cpp/platform/linux/`.
- **Hardware Validation & UI Consolidation**
  - Migrate remaining non-hardware system sheets toward `NokiaUiEngine` / `NokiaFramebufferRenderer` where IME is not required.
  - Verify live Dual SIM routing, carrier WEA emergency alerts, CameraX capture, Bluetooth sharing, and TalkBack/TTS on physical devices.

## Building & Testing

```bash
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```

CI builds debug APKs via `.github/workflows/build.yml`, and runs the portable Linux CMake/CTest suite (both headless GPU-less and Mesa EGL/GLES 3.0) via `.github/workflows/linux-test.yml`.
