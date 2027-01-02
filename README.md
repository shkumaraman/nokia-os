<p align="center">
  <img src="docs/nokia_os_banner.jpg" alt="Nokia OS — Series 40 • C++20 Core • J2ME" width="100%" />
</p>

<p align="center">
  <a href="https://github.com/shkumaraman/nokia-os/actions/workflows/build.yml"><img src="https://github.com/shkumaraman/nokia-os/actions/workflows/build.yml/badge.svg" alt="Build Status" /></a>
  <a href="https://github.com/shkumaraman/nokia-os/actions/workflows/linux-test.yml"><img src="https://github.com/shkumaraman/nokia-os/actions/workflows/linux-test.yml/badge.svg" alt="Linux Native Tests" /></a>
  <img src="https://img.shields.io/badge/Target-Linux%20Kernel-FCC624?style=flat&logo=linux&logoColor=black" alt="Target Linux Kernel" />
  <img src="https://img.shields.io/badge/Core-C%2B%2B20%20%7C%20C17%20HAL%20%7C%20SQLite3-00599C?style=flat&logo=cplusplus&logoColor=white" alt="C++20 | C17 HAL | SQLite3" />
  <img src="https://img.shields.io/badge/UI-C%2B%2B20%20Framebuffer-1565C0?style=flat" alt="UI C++20 Framebuffer" />
  <img src="https://img.shields.io/badge/Host-Android%20Thin%20Shell%20(API%2024%2B)-3DDC84?style=flat&logo=android&logoColor=white" alt="Android Thin Shell API 24+" />
  <img src="https://img.shields.io/badge/J2ME-CLDC%201.1%20%2F%20MIDP%202.0-0B57D0?style=flat" alt="J2ME CLDC 1.1 / MIDP 2.0" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache%202.0-blue?style=flat" alt="License Apache 2.0" /></a>
</p>

# Nokia S40 OS (Nokia 112FE)

A keypad-driven **Nokia Series 40 (`OS_NAME = "Nokia S40"`)** operating system where **all UI rendering, state management, screen routing, multi-tap/T9 input, and SQLite3 persistence live inside a portable C++20 OS core** (`app/src/main/cpp/`). The core depends strictly on the C17 HAL interface (`hal/`), backed by two separate HAL implementations: **`hal/linux`** for Linux kernel targets and **`hal/android`** for the zero-logic Android hardware host (`app/src/main/java/com/example/`).

## Architecture

| Layer | Location | Responsibility |
| --- | --- | --- |
| **Pure C17 HAL Contracts** | `app/src/main/cpp/hal/` | Display, Keypad, Power, Vibrator, Audio (`rec_*`, `set_eq_preset`), Storage, Camera (`pause_recording`), Media, Radio (`fetch_directory`), Mail (`send_smtp`, `sync_imap`), Read-Only Modem IMEI & Telephony (`get_imei`, `place_call`, `end_call`, `send_sms`, `send_ussd`, `send_mms`, `set_call_divert`, `set_call_barring`), Location/GPS (`NokiaHalLocationOps`), Bluetooth (`NokiaHalBluetoothOps`), Wi-Fi (`NokiaHalWifiOps`), Hotspot (`NokiaHalHotspotOps`), USB, Platform service contracts (`nokia_hal.h`, `nokia_platform_services.h`), and OpenGL ES 3.0 GPU HAL (`nokia_gpu_hal.h`) |
| **Pure C++20 OS Core, UI & SQLite3 DB** | `app/src/main/cpp/core/`, `third_party/`, `browser/` | `NokiaOsRuntime` (master screen router, key dispatcher, timers, action dispatch), `NokiaDatabase` + bundled SQLite3 C amalgamation (`third_party/sqlite3.c`, `PRAGMA user_version = 1` baseline, transactional migrations, non-destructive mismatch errors), `NokiaInputController` (pure C++ multi-tap, T9, inline symbol/emoji picker), `NokiaFramebufferRenderer` + `NokiaFbOverlays` + `NokiaFbIcons` (480×600 RGBA pixel UI + transparent surface cutouts across `NokiaAppContactsMsg`, `NokiaAppSettingsConn`, `NokiaAppMediaFiles`, `NokiaAppOrganiserAppsWeb`), `NokiaPhotoEditorService` + `NokiaImageCodec` (`stb_image` + `inflateRawDeflate`), `NokiaFontEngine` + `NokiaGpos` (12 bundled Noto Sans `.ttf` fonts + OpenType `GSUB`/`GPOS` shaping + RTL BiDi), `NokiaStrings` (`OS_NAME` + 26-language tables), `NokiaOsCore`, `NokiaSettingsService`, `NokiaTelephonyService`, `NokiaEmergencyAlertService`, `NokiaConnectivityService`, `NokiaRadioService`, `NokiaMediaPlayerService`, `NokiaFileManagerService`, `NokiaMailService`, `JarMidletSession` + `NokiaJvmCore` + `NokiaJvmInterpreter` + `NokiaGpuEngine`, and `NokiaBrowserController` + `WpeWebKitEngine` |
| **HAL Implementations (`hal/linux` & `hal/android`)** | `app/src/main/cpp/hal/linux/` & `app/src/main/cpp/hal/android/` | **Linux HAL**: `nokia_hal_linux.c`, `nokia_platform_services_linux.c`, `nokia_gpu_linux.cpp` (`/dev/fb0`, `evdev`, sysfs/ConfigFS USB, V4L2 `/dev/video0`, `mmcli` telephony/SIM/SMS/USSD/IMEI, `ffplay`/`mpv`/`ffmpeg` audio/video/rec/thumbnails, `openssl s_client` TLS/STARTTLS SMTP & IMAP, `curl` Radio Browser API, `gpsd` TCP GPS, BlueZ, `nmcli`/`wpa_cli`, `xdg-open`, `espeak-ng`, Mesa EGL+GLESv3). **Android HAL**: `nokia_hal_android.c`, `nokia_platform_services_android.c`, `nokia_gpu_android.cpp` bridging purely to Android hardware |
| **Platform Entry & Thin JNI** | `app/src/main/cpp/platform/` | Linux runner (`nokia_linux_main.cpp`, `nokia_linux_runtime.cpp`, `linux_browser_host.hpp`, `linux_browser_host.cpp`) and Android thin-host JNI (`nokia_host_jni.cpp`, `nokia_jni_bridge.cpp`, `nokia_jni_utf.hpp`) → `libnokia_os.so` |
| **Thin Android Hardware Host** | `app/src/main/java/com/example/` | Zero app screens or business logic: `MainActivity` (hardware & telemetry receivers incl. `PHONE_STATE`, `SMS_RECEIVED`, `SMS_CB_RECEIVED`, IME suppression, key dispatch), `PhoneShell` (physical Nokia 112 bezel + rear torch LED), `NokiaScreenHost` (480×600 `ARGB_8888` framebuffer canvas layered over transparent HAL surface cutouts for CameraX `PreviewView`, `TextureView`+`MediaPlayer` video decode, and `NoImeWebView` browser), `NokiaHalHostAdapter` (`AudioRecord` WAV recorder, `Equalizer`, torch, tone bursts, ringtones incl. `rt_message_1`, vibrator, sync SMTP & TLS 993 IMAP + Radio Browser API via `ioExecutor`, Bluetooth incl. A2DP/HEADSET disconnect, Wi-Fi/Hotspot, `TelecomManager`/`SmsManager`/`sendUssdRequest` on dedicated `HandlerThread`, `LocationManager` GPS, USB settings intent, read-only modem IMEI / SIM & battery telemetry), `NokiaNativeBridge` (JNI bridge), `NokiaKey`, `S40FilePicker`, and `ui/theme/` |

See [docs/ARCHITECTURE_INTERACTION.md](docs/ARCHITECTURE_INTERACTION.md) and [docs/ROADMAP.md](docs/ROADMAP.md) for architecture details and remaining Linux driver milestones.

## Key Features

- **Zero-Logic Android Host**: Kotlin owns no screens, ViewModels, Room databases, or business logic—it renders the C++ `480×600 RGBA` framebuffer, exposes hardware surfaces beneath C++ transparent cutouts (`clearTransparentRect`), forwards keypad presses (`NokiaKey`), and fulfills HAL hardware requests.
- **Clean Branding (`OS_NAME`) & Real Read-Only Modem IMEI**: Centralized `nokia::OS_NAME` (`"Nokia S40"`) drives `*#06#`, `Device info`, and `Device update` with zero internal C++/HAL jargon in user-facing UI. Modem IMEI is read strictly read-only via `NokiaHalTelephonyOps::get_imei` (`mmcli` on Linux, `TelephonyManager` on Android) and displays `"Unavailable"` whenever inaccessible—never fabricating a placeholder number.
- **Portable SQLite3 Core with Non-Destructive Migrations (`NokiaDatabase`)**: Bundled SQLite3 (`sqlite3.c`) stores contacts, call logs, SMS/MMS, email accounts/messages, notes, to-dos, calendar events, alarms, bookmarks, history, FM presets, playlists, photo edits, and settings cleanly on both Android and Linux. Uses `PRAGMA user_version = 1` as baseline, upgrades older versions inside an explicit `BEGIN IMMEDIATE` / `COMMIT` / `ROLLBACK` transaction without dropping tables, and surfaces a `"Database error"` dialog on version mismatches while preserving 100% of existing data.
- **Pure C++ Multi-Tap, T9 & Symbol/Emoji Picker (`NokiaInputController` + `NokiaFbOverlays`)**: Full-screen edge-to-edge active-theme `*` `[Emoji] [Symbol]` picker and grapheme-safe `NokiaTextEditor` (`dropLastGrapheme` / `truncateGraphemes`) run directly inside C++ with zero Android IME dialogs.
- **Complete C++20 Series 40 App Suite**: Standby, Main Menu (**19 base items, optional `SIM svcs` = 20**), Contacts, Call Register, Messaging, Mail (raw Socket/TLS SMTP), Settings, Profiles, Themes, File Manager, Gallery & Slideshow, Music Player, **FM Radio & Stations**, Voice Recorder, Alarm Clock, Calendar, Calculator, To-Do, Notes, Stopwatch, Countdown Timer, Browser, **Photo Editor (`IMAGE_EDITOR`)**, **Java Apps & Games (`mode=7` GLES3)**, **Always-on Display (`mode=6`)**, Keyguard, Active Call & DTMF, Boot/Power/Recovery flows, and System Sheets.
- **26 Languages (22 Indian Eighth Schedule) & 12h/24h Clock**: Driven by `NokiaSettingsService` + `NokiaLocaleStrings` + `NokiaFontEngine`/`NokiaGpos` (12 bundled Noto Sans `.ttf` fonts with Indic reordering and RTL shaping for `ks`, `sd`, `ur`).
- **Indian Emergency Dialing & WEA Alerts**: `NokiaTelephonyService` bypasses Keyguard, Flight mode, No SIM, PIN/PUK, Call Barring, and FDN for emergency/helpline numbers; `NokiaEmergencyAlertService` locks mandatory National alerts (CH 4370) ON with silent-profile override.
- **Hardware Cutout Surfaces (`NokiaHostSurfaceMode`)**: CameraX live viewfinder, `TextureView` + `MediaPlayer` hardware video playback, and hardened `NoImeWebView` render underneath the C++ framebuffer HUD so softkeys, focus rings, and overlays stay rendered by C++.

## Host Permissions (Least-Privilege)

Only `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `CHANGE_NETWORK_STATE`, `VIBRATE`, `READ_PHONE_STATE` (SIM telemetry & pre-Android-10 IMEI), `CALL_PHONE` / `ANSWER_PHONE_CALLS` (dial, end call, USSD/MMI), `SEND_SMS` / `RECEIVE_SMS` / `RECEIVE_WAP_PUSH` (SMS/alerts), `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` (GPS fix & legacy scanning), optional runtime `CAMERA` / `RECORD_AUDIO`, and least-privilege Bluetooth/Wi-Fi permissions (`BLUETOOTH` / `BLUETOOTH_ADMIN` capped at API 30, plus `BLUETOOTH_SCAN` & `NEARBY_WIFI_DEVICES` with `neverForLocation`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` on API 31+/33+; no broad storage/media permissions—file picking uses Photo Picker / SAF `S40FilePicker`).

## Current Limitations

- **Carrier MMS / MMSC Transport**: Both Android (`onTelSendMms`) and Linux (`linux_tel_send_mms`) return an explicit unsupported/`false` status when no privileged default-SMS role or carrier MMSC APN configuration is present.
- **Linux HAL Runtime Tools**: `nokia_hal_linux.c` delegates telephony, media, TLS mail, radio directory, GPS, share, and TTS to standard Linux utilities/daemons (`mmcli`, `ffmpeg`/`ffplay`/`mpv`, `openssl`, `curl`, `gpsd`, `bluetoothctl`, `nmcli`, `xdg-open`, `espeak-ng`); missing devices or daemons degrade cleanly to `"Unavailable"` / error states.
- **Android 10+ Non-Privileged IMEI Restriction**: Standard non-system Android apps cannot read hardware IMEI on Android 10+ (`SecurityException` on `TelephonyManager.getImei()`), in which case `*#06#` and `Device info` display `"Unavailable"` rather than inventing a synthetic ID.
- **Linux WPE WebKit Runtime**: `libnokia_wpe_webkit.so` requires `libwpewebkit-2.0-dev`, `libwpebackend-fdo-1.0-dev`, `libwayland-dev`, and `libglib2.0-dev` (packaged natively on Debian Trixie/Sid; CI uses a `debian:trixie` container); see `app/src/main/cpp/browser/backends/wpe/BUILD_WPE.md`.
- **CI & Hardware QA**: Host glibc Linux CTest (`nokia_os_native_test`, `nokia_browser_native_test`) runs in `.github/workflows/linux-test.yml`; physical SIM/calls/SMS/WEA, camera, BT RF, FM tuner, USB gadget, and GPS require real hardware.

## Production Deployment Layout

The 3 binaries produced by the WPE WebKit Linux workflow artifact (`nokia-wpe-webkit-linux64`) are **for Linux targets only** — Android APKs bundle `libnokia_os.so` automatically and use Android's built-in `WebView`.

### Linux Binaries & Shared Libraries

- **Self-contained layout (recommended)**:
  ```text
  /opt/nokia-os/
  ├── nokia_os_runner          # Main executable (chmod +x)
  ├── libnokia_os_linux.so     # Shared Linux OS library
  └── libnokia_wpe_webkit.so   # WPE WebKit plugin loaded via dlopen()
  ```
  Run with `LD_LIBRARY_PATH` (required because `nokia_os_runner` does not embed `$ORIGIN` RPATH and `WpeDynamicLoader` calls `dlopen("libnokia_wpe_webkit.so")`):
  ```bash
  NOKIA_DATA_DIR=/var/lib/nokia-os \
    LD_LIBRARY_PATH=/opt/nokia-os \
    /opt/nokia-os/nokia_os_runner
  ```
- **System FHS layout**: place `nokia_os_runner` in `/usr/local/bin/`, place `libnokia_os_linux.so` and `libnokia_wpe_webkit.so` in `/usr/local/lib/`, then run `sudo ldconfig`.

### Persistent OS Data Directory

`nokia_hal_linux.c` resolves the data directory in this order (and creates it if missing):
1. `$NOKIA_DATA_DIR` *(recommended for production, e.g., `/var/lib/nokia-os`)*
2. `$XDG_DATA_HOME/nokia-os`
3. `$HOME/.local/share/nokia-os`
4. `./nokia_fs` *(fallback)*

Inside this directory the OS stores `nokia_os.db` (SQLite3 database), `nokia_boot_journal.bin`, and user storage folders (`Images/`, `Videos/`, `Recordings/`, etc.).

## Building & Testing

```bash
# Android thin-host APK & NDK (4 ABIs)
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest

# Portable Linux core, runner & native CTest suite
cmake -S app/src/main/cpp -B build-linux -DBUILD_TESTING=ON
cmake --build build-linux
ctest --test-dir build-linux --output-on-failure
```

CI builds debug APKs via `.github/workflows/build.yml` and runs the Linux CMake/CTest suite (headless, Mesa EGL/GLES 3.0, and WPE WebKit) via `.github/workflows/linux-test.yml`.
