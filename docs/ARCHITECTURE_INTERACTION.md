# Nokia S40 OS — Architecture & Universal Interaction

This document describes the architecture of **Nokia S40** (`OS_NAME = "Nokia S40"`) across its portable **C++20 / C17 / SQLite3 native OS core + 480×600 RGBA framebuffer renderer** (`app/src/main/cpp/`) and its strict HAL boundary separating **`hal/linux`** from **`hal/android`** and the **zero-logic Android hardware host** (`app/src/main/java/com/example/`).

## 1. Layer Separation & Portability

```text
┌────────────────────────────────────────────────────────────────────┐
│ Thin Android Hardware Host (Zero Screens, Zero App Logic, Zero DB) │
│  • MainActivity: edge-to-edge host, IME suppression, Broadcast     │
│    telemetry receivers (battery/USB/headset/BT/Wi-Fi/PHONE_STATE/  │
│    SMS_RECEIVED/SMS_CB_RECEIVED), BackHandler                      │
│  • PhoneShell: physical Nokia 112 keypad bezel & torch LED         │
│  • NokiaScreenHost: 480×600 ARGB_8888 Bitmap canvas layered over   │
│    transparent HAL surface cutouts driven by NokiaHostSurfaceMode: │
│      - CameraX PreviewView (SURFACE_CAMERA_STILL / _VIDEO)         │
│      - TextureView + MediaPlayer (SURFACE_VIDEO_PLAYER)            │
│      - Hardened NoImeWebView (SURFACE_BROWSER_WEBVIEW)             │
│  • NokiaHalHostAdapter: torch, tone bursts, ringtones, AudioRecord │
│    WAV recorder, Equalizer, vibrator, MediaPlayer audio, Radio     │
│    Browser API, sync/async TLS/STARTTLS SMTP & IMAP (ioExecutor),  │
│    BluetoothAdapter (incl. A2DP/HEADSET disconnect), Wi-Fi/Hotspot,│
│    TelecomManager/SmsManager/sendUssdRequest (HandlerThread),      │
│    LocationManager GPS, USB settings intent, TTS, Clipboard        │
│  • S40FilePicker (Photo Picker / SAF) & NokiaKey enum (codes 1..21)│
└─────────────────────────┬──────────────────────────────────────────┘
                          │ JNI (NokiaNativeBridge,
                          │      nokia_host_jni.cpp) → libnokia_os.so
┌─────────────────────────▼──────────────────────────────────────────┐
│ C++20 OS Core, UI Renderer & SQLite3 (app/src/main/cpp/core/)     │
│ (Zero <jni.h>, zero <android/...>, zero #ifdef __ANDROID__)        │
│  • NokiaOsRuntime: master screen router, key dispatcher, timers,   │
│    action queue, hardware cutout mode selection, DB error dialog   │
│  • NokiaDatabase + bundled sqlite3.c: portable SQLite3 persistence │
│    (PRAGMA user_version = 1 baseline, transactional migrations)    │
│  • NokiaInputController: pure C++ multi-tap, T9 & symbol picker    │
│  • NokiaFramebufferRenderer + NokiaFbOverlays + NokiaFbIcons:      │
│    480×600 RGBA pixel UI + transparent HUD cutouts across:         │
│    NokiaAppContactsMsg, NokiaAppSettingsConn, NokiaAppMediaFiles,  │
│    NokiaAppOrganiserAppsWeb                                        │
│  • NokiaPhotoEditorService + NokiaImageCodec (stb_image): mode-    │
│    locked D-pad editor, Apply/Discard, undo, atomic JPEG export    │
│  • NokiaFontEngine + NokiaGpos (stb_truetype + 12 Noto Sans TTFs)  │
│  • NokiaStrings (OS_NAME + 26 locales), NokiaSettingsService,      │
│    Telephony, EmergencyAlert, Mail, FileManager, Camera,           │
│    MediaPlayer, Radio, Connectivity, Calculator, Themes, Profiles, │
│    Permissions, NokiaJvmCore + NokiaJvmInterpreter + NokiaGpuEngine│
│    (GLES3), NokiaBrowserController + WpeWebKitEngine (C ABI)       │
└─────────────────────────┬──────────────────────────────────────────┘
                          │ C17 HAL (hal/nokia_hal.h,
                          │          hal/nokia_platform_services.h,
                          │          hal/nokia_gpu_hal.h)
┌─────────────────────────▼──────────────────────────────────────────┐
│ Platform HAL Implementations (hal/linux/ vs. hal/android/)           │
│  • Linux HAL (hal/linux/): nokia_hal_linux.c (/dev/fb0, evdev,     │
│    sysfs/ConfigFS USB, V4L2 /dev/video0, mmcli SIM/call/SMS/USSD/  │
│    IMEI, ffplay/mpv/ffmpeg media/rec, openssl SMTP/IMAP, curl      │
│    radio dir, gpsd TCP, BlueZ, nmcli/wpa_cli, POSIX fs),           │
│    nokia_platform_services_linux.c (xdg-open, espeak-ng),          │
│    nokia_gpu_linux.cpp + platform/linux/ (nokia_linux_main.cpp,    │
│    nokia_linux_runtime.cpp, linux_browser_host.hpp/.cpp)           │
│  • Android HAL (hal/android/): nokia_hal_android.c,                │
│    nokia_platform_services_android.c, nokia_gpu_android.cpp        │
│    + platform/android/ (nokia_host_jni.cpp, nokia_jni_bridge.cpp,  │
│      nokia_jni_utf.hpp)                                            │
└────────────────────────────────────────────────────────────────────┘
```

## 2. Core C++20 vs. Android Host Responsibilities

- **Pure C++20/C17/SQLite3 Core (`core/`, `third_party/`, `browser/`)**:
  - **Routing & State (`NokiaOsRuntime`)**: Owns every OS screen (Standby, Boot/Recovery, Main Menu, Dialer, In-Call/DTMF, Contacts, Call Register, SMS/MMS/Chat, Mail, Settings, Profiles, Themes, File Manager, Gallery, Slideshow, Photo Editor, Music Player, FM Radio & Stations, Voice Recorder, Video Player HUD, Camera HUD, Alarm, Calendar, Calculator, To-Do, Notes, Stopwatch, Timer, Browser UI, Java Apps & Games, AoD, Keyguard, System Sheets).
  - **OS Branding (`NokiaStrings::OS_NAME`)**: Defined in one constant (`"Nokia S40"`) and shared by `*#06#`, `Device info`, `Device update`, and default UI route headers—keeping internal technical terms (`C++`, `HAL`, `SQLite`) out of user-facing screens.
  - **Persistence & Safe Schema Evolution (`NokiaDatabase` + `sqlite3.c`)**:
    - Persists all user records and settings inside `nokia_os.sqlite` using standard SQLite3 without Room or `SharedPreferences`.
    - Sets `PRAGMA user_version = 1` as baseline (`kSchemaVersion = 1`).
    - Upgrades older schemas (`curVersion < kSchemaVersion`) inside an explicit `BEGIN IMMEDIATE` / `COMMIT` transaction (with `ROLLBACK` on error), never dropping tables or deleting existing records.
    - On version mismatch (`curVersion < 0 || curVersion > kSchemaVersion`), preserves 100% of existing tables/data, refuses to fall back to a second database file in `NokiaOsCore::initialize()`, and surfaces a `"Database error"` confirmation dialog on startup.
  - **Read-Only Modem IMEI (`NokiaHalTelephonyOps::get_imei`)**: Queries the active HAL strictly read-only (`mmcli -m 0 -K` on Linux; `TelephonyManager` on Android). Validates 14–17 ASCII digits and renders `"Unavailable"` whenever the hardware modem or host OS cannot supply an IMEI—never generating fake numbers.
  - **Text Input (`NokiaInputController` + `NokiaFbOverlays`)**: Pure C++ multi-tap/T9 keypad input and full-screen `*` `[Emoji] [Symbol]` picker with grapheme-safe deletion (`dropLastGrapheme` / `truncateGraphemes`) and zero Android IME dialogs.
  - **Photo Editor & Image Codec (`NokiaPhotoEditorService` + `NokiaImageCodec`)**: Pure C++ `JPEG`/`PNG`/`BMP`/`GIF` decoding (`stb_image.h`), area-box downsampling, keypad-only mode-locked editing, and atomic JPEG export (`stb_image_write.h`).
  - **Font Shaping & BiDi**: `NokiaFontEngine` + `NokiaGpos` (`stb_truetype.h` + 12 bundled Noto Sans `.ttf` fonts covering Latin + 22 Indian languages + RTL `ks`/`sd`/`ur`).
  - **OpenGL ES 3.0 & J2ME**: `JarMidletSession` (ZIP Central Directory + `inflateRawDeflate` + `MANIFEST.MF` parser) driving `NokiaJvmInterpreter` (`mode=7`), `NokiaGpuEngine` + `NokiaJvmGlesBinding` (`com/nokia/os/gl/GLES30`), with explicit C++ error dialogs on invalid/unsupported `.jar` packages.
  - **Browser Controller**: `NokiaBrowserController` + `WpeWebKitEngine` behind versioned C17 `nokia_wpe_c_api.h`.
- **Android Hardware Host (`app/src/main/java/com/example/`)**:
  - Renders the `480×600` C++ framebuffer bitmap in `NokiaScreenHost` inside `PhoneShell`.
  - Activates native hardware surfaces (`CameraX`, `MediaPlayer` + `TextureView`, `NoImeWebView`) strictly underneath C++ transparent framebuffer cutouts (`clearTransparentRect`).
  - Executes hardware actions requested by `NokiaOsRuntime` via `NokiaHalHostAdapter` (audio, `AudioRecord` WAV capture, `Equalizer`, torch, vibrator, SMTP/IMAP sockets & Radio Browser API on `ioExecutor`, Bluetooth incl. `A2DP`/`HEADSET` disconnect, Wi-Fi/Hotspot, `TelecomManager`/`SmsManager`/`sendUssdRequest` on dedicated `HandlerThread`, `LocationManager` GPS, USB settings intent, read-only IMEI/SIM telemetry, TTS, Clipboard, `ACTION_SEND`, Photo Picker/SAF).

## 3. Softkey, Keypad & Editor Conventions

- **Left Softkey**: `Options` / `Select` (context-sensitive menus; `Style` inside Photo Editor Move text mode; dynamically switches to `Pause` / `Resume` while recording in Voice Recorder or Video Recorder; blank `""` on confirmation/info dialogs)
- **Center / Select**: Primary action (`Apply` inside Photo Editor sub-modes; `"Yes"` on confirmation dialogs, `"OK"` on info-only dialogs)
- **Right Softkey**: `Back` / `Cancel` (`Discard` current step inside Photo Editor sub-modes and active/paused Voice Recorder)
- **Text Input**: Pure C++ multi-tap & T9 (`NokiaInputController`) with full-screen active-theme `*` 2-tab `[Emoji] [Symbol]` picker (`NokiaFbOverlays`), zero Android IME popups, and grapheme-safe deletion/truncation (`NokiaTextEditor`) preventing lone surrogate `?` artifacts.
- **Dialer & Lock Screen**: Double-tap/hold `*` or `0` for `+`; locked-keypad Indian emergency dialing bypasses keyguard/Flight/No-SIM/PIN/PUK/FDN/Call Barring; `*#06#` opens the read-only `Serial No.` dialog (`IMEI` + `OS_NAME`); mid-call DTMF buffering up to 32 digits.
- **Power Key (`END_POWER`)**: Ignored during boot; medium hold opens `Switch off / Restart`; continuous hold forces clean shutdown (`shutdownCleanly()`).

## 4. Security & Privacy Model

- Zero unrestricted `@JavascriptInterface` bridges in webpages; strict URL scheme rejection (`javascript:`, `data:`, `vbscript:`, `file:`, `content:`).
- Read-only hardware IMEI lookup without fallback spoofing or `ANDROID_ID` substitution; no `WRITE_EXTERNAL_STORAGE` or `READ_MEDIA_*` permissions (uses Android Photo Picker / SAF `S40FilePicker`).
- `NokiaHalHostAdapter` runs blocking network calls (`SMTP`, `IMAP`, Radio Browser API) off the main thread via `ioExecutor` and executes `sendUssdRequest` callbacks on a dedicated `HandlerThread("nokia-ussd")` to prevent ANRs/deadlocks; SMTP/IMAP headers strip CRLF characters, and Linux subprocess calls use `execvp` argument arrays without shell invocation.
- `NokiaImageCodec` validates file size (`<= 32 MiB`), image header dimensions (`1..8192`), and total pixel count (`<= 4096×4096`) before decoding, writing JPEGs atomically via temporary files.
- J2ME `.jar`/`.jad` downloads are strictly manual-install and sandboxed to `C:/` and virtual `E:/` with SSRF-guarded sockets.

## 5. Verification Scope

- **Android Gradle / NDK Build**: `compile_applet` / `./gradlew assembleDebug` builds `libnokia_os.so` across `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `x86` and compiles the thin Kotlin host.
- **Native Linux Tests (`nokia_os_native_test`, `nokia_browser_native_test`)**: Executed in `.github/workflows/linux-test.yml` (requires host glibc compiler/sysroot)—covers SQLite3 persistence, `user_version = 0 -> 1` data preservation, `user_version = 99` mismatch error dialog & data safety, `OS_NAME` & C++/HAL-free UI copy, `*#06#` read-only HAL IMEI (`Unavailable` fallback + real modem pass-through), keyguard emergency dial, dialog softkeys, camera cutout flush geometry, video/voice recorder pause/resume & cleanup, music-radio coordination, and full 4-domain framebuffer rendering.
- **JVM / Robolectric Unit Tests**: `./gradlew :app:testDebugUnitTest` (`ThinHostContractTest`, `S40FilePickerTest` — 5/5 passing, verifying all 79 reflective JNI callback signatures and keypad test tags).
