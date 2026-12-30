<p align="center">
  <img src="docs/nokia_os_banner.jpg" alt="Nokia OS — Series 40 • C++20 Core • J2ME" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/shkumaraman/nokia-os/actions/workflows/build.yml"><img src="https://github.com/shkumaraman/nokia-os/actions/workflows/build.yml/badge.svg" alt="Build Status" /></a>
  <img src="https://img.shields.io/badge/Android-API%2024%2B-3DDC84?style=flat&logo=android&logoColor=white" alt="Android API 24+" />
  <img src="https://img.shields.io/badge/Core-C%2B%2B20%20%7C%20C17%20HAL-00599C?style=flat&logo=cplusplus&logoColor=white" alt="C++20 | C17 HAL" />
  <img src="https://img.shields.io/badge/UI-Kotlin%20%7C%20Compose-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin | Compose" />
  <img src="https://img.shields.io/badge/J2ME-CLDC%201.1%20%2F%20MIDP%202.0-0B57D0?style=flat" alt="J2ME CLDC 1.1 / MIDP 2.0" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-blue?style=flat" alt="License Apache 2.0" /></a>
</p>

# Nokia OS (Nokia 112FE — Series 40)

A keypad-driven **Nokia Series 40 (S40)** operating system built on a portable **C++20 OS Core + C17 HAL** (`app/src/main/cpp/`), hosted on Android with Jetpack Compose, Room, CameraX, and WebView. All OS settings, menus, dialogs, and sharing stay self-contained inside Nokia OS.

## Architecture

| Layer | Location | Responsibility |
| --- | --- | --- |
| **Pure C17 HAL** | `app/src/main/cpp/hal/` | Torch, Media, Camera, USB, and Platform service contracts (`nokia_hal.h`, `nokia_platform_services.h`) |
| **Pure C++20 OS Core** | `app/src/main/cpp/core/` & `app/src/main/cpp/browser/` | `NokiaOsCore` (owning `NokiaAccessibility` & `NokiaDisplayEngine`), `NokiaSettingsService`, File Manager, Themes, Profiles, Input (`NokiaInputType`), Calculator, Connectivity, Radio, Telephony, Mail (SMTP), Camera, Media Player, Clipboard, Text Editor, Permissions, `NokiaJvmCore`, `NokiaJvmInterpreter`, and `NokiaBrowserController` (D-pad pointer + spatial focus) |
| **JNI Bridges** | `app/src/main/cpp/platform/android/` | `nokia_jni_bridge.cpp`, `nokia_jvm_jni_bridge.cpp`, `browser_jni_bridge.cpp` → `libnokia_os.so` |
| **Android Host Layer** | `app/src/main/java/com/example/` | Compose UI shell (`S40TextEditorField` zero-width caret, screens, dialogs), CameraX, MediaPlayer/VideoView, OkHttp SMTP sockets, WebView, Room DB, and JVM test fallbacks |

See [docs/ARCHITECTURE_INTERACTION.md](docs/ARCHITECTURE_INTERACTION.md) for details.

## Key Features

- **Boot & Recovery**: Fast boot option, crash watchdog, and `NOKIA OS RECOVERY` (normal boot, fast boot, safe boot, diagnostics, cache wipe).
- **OS-Wide Settings & Dual SIM**: Driven by C++20 `NokiaSettingsService` — Language selection, 12h/24h time format, date formats, APN/proxy validation, and Dual SIM call routing (`SIM 1`, `SIM 2`, or `Ask always` stacked picker).
- **OS-Wide Themes**: Driven by C++20 `NokiaThemeService` (including neutral titanium **Graphite Silver**), applied across headers, accents, Calculator, Gallery/Editor, Music Player, Camera, Browser, Recovery, and J2ME screens.
- **File Manager**: C++20 `NokiaFileManagerService` with Phone memory / SD card root browser, custom folders (create, rename, copy, cut, paste, move, duplicate, delete, find, sort), live SD detection, and 32 MB `.jar` safety validation.
- **Keypad, Input Types & 2-Tab Picker**: `NokiaInputService` & `NokiaTextEditor` enforce `NokiaInputType` (`TEXT`, `NUMBER`, `PHONE`, `PASSWORD`, `PIN`, `DATE`, `TIME`, `EMAIL`, `URL`), the 2-tab `[Emoji] [Symbol]` `*` grid picker, Dialer `+` entry (double-tap `*` or hold `*`/`0`), zero-gap overlay caret fields (`S40TextEditorField`), and safe UTF-8/UTF-16 JNI marshaling across dialogs, Contacts, Calendar **Jump to date**, and browser inputs.
- **Web Browser & Mail**: Direct HTTPS launch to `https://www.google.com`, C++20 `NokiaBrowserController` D-pad pointer with Android-style dynamic cursors, `.jar`/`.jad` downloads, and native SMTP **Mail** via `NokiaMailService`.
- **Camera, Gallery & Media**: Real CameraX photo/video capture, Gallery with zoom/pan/edit and video thumbnails, C++20 `NokiaMediaPlayerService`-driven Music & Video players, and Torch (long-press **Up** on Standby).
- **Native Share & Clipboard**: Unified bottom-up Share Sheet (`NokiaShare`) for Message, Contact, E-mail, Notes, Copy, and Bluetooth.
- **USB & Real Telemetry**: C17 USB mode bottom sheet (`File storage` / `Charge only`), live SIM/signal/battery state with zero fake values, 12h/24h clock, and `NokiaOsCore`-owned Accessibility settings.

## J2ME (`.jar` / `.jad`) Runtime & Sandbox

Live `.jar` / `.jad` bytecode runs directly in **pure C++20 `NokiaJvmInterpreter`** (`libnokia_os.so` via `nokia_jvm_jni_bridge.cpp` + `NativeJvmEngine.kt`) with thread-safe class init, cooperative step-budget resets, `java/lang/Class` refs, `String`/object/array receiver marshaling, and array write-back. Pressing **End** inside a game opens an **`Exit game?`** sheet (**L = Cancel**, **R = Exit**).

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

## Building & Testing

```bash
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```

CI builds debug APKs via `.github/workflows/build.yml`.
