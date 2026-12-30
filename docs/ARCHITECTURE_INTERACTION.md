# Nokia OS — Architecture & Universal Interaction

This document describes the architecture of **Nokia OS (Series 40)** across its portable **C++20 / C17 native OS core** (`app/src/main/cpp/`) and the **Android Jetpack Compose host shell** (`app/src/main/java/com/example/`).

## 1. Layer Separation & Portability

```text
┌────────────────────────────────────────────────────────────────────┐
│ Android Host Layer (Kotlin / Jetpack Compose)                      │
│  • PhoneShell, S40DisplayHost, S40DisplayPrimitives                │
│  • Zero-width Caret Fields (`S40TextEditorField` + `s40CaretOverlay`│
│    using `TextLayoutResult.getCursorRect` — zero glyph width shift)│
│  • `NokiaWebViewportScreen` (Android-style pointer canvas + WebView│
│  • Room SQLite DB (`S40Database` / `S40Repository`)                │
│  • Hardware/Network Drivers: CameraX, MediaPlayer/VideoView,       │
│    AudioTrack, OkHttp SMTP TLS sockets, Radio HTTP, TTS, Clipboard │
│  • `S40ViewModel` (UI navigation/dialog orchestration & JVM fallback)│
└─────────────────────────┬──────────────────────────────────────────┘
                          │ JNI (`NokiaNativeBridge`, `NokiaBrowserFacade`,
                          │      `NativeJvmEngine`) → `libnokia_os.so`
┌─────────────────────────▼──────────────────────────────────────────┐
│ C++20 OS Core (`app/src/main/cpp/core/` & `browser/`)              │
│  • `NokiaOsCore`: boot journal/recovery, key queue, display frame, │
│    owns `NokiaAccessibility` (config clamping, TTS/banner gating,  │
│    announcement history, telemetry) & `NokiaDisplayEngine`         │
│  • `NokiaBrowserController`: URL security, HTTPS upgrade, low-RAM  │
│    tab eviction, spatial D-pad focus, `BrowserPointerState` (mode, │
│    speed, edge movement/scroll, clamped DOM hover rects, cursors)  │
│  • `NokiaSettingsService`: 26 languages (incl. 22 Indian + RTL),   │
│    12h/24h time & date format, APN/proxy, Dual SIM slot resolution │
│  • `NokiaTextEditor` + `NokiaClipboard` + `NokiaInputService`      │
│  • `NokiaConnectivityService`, `NokiaTelephonyService` (Indian     │
│    emergency bypass & DTMF), `NokiaEmergencyAlertService` (WEA     │
│    CH 4370–4380 + Silent override policy),                         │
│    `NokiaMailService` (SMTP RFC 5322), `NokiaFileManagerService`,  │
│    `NokiaCameraService`, `NokiaMediaPlayerService`,                │
│    `NokiaRadioService`, `NokiaThemeService`, `NokiaProfileService`,│
│    `NokiaCalculatorService`, `NokiaPermissionService`,             │
│    `NokiaJvmCore` + `NokiaJvmInterpreter` (CLDC 1.1 / MIDP 2.0)    │
└─────────────────────────┬──────────────────────────────────────────┘
                          │ C17 HAL (`hal/nokia_hal.h`,
                          │          `hal/nokia_platform_services.h`)
┌─────────────────────────▼──────────────────────────────────────────┐
│ Platform Services & Embedded Targets                               │
│  • Android: `nokia_jni_bridge.cpp`, `browser_jni_bridge.cpp`,      │
│    `nokia_jvm_jni_bridge.cpp`, `nokia_jni_utf.hpp` + Android       │
│    ClipboardManager & Share                                        │
│  • Embedded Linux: `platform/linux/nokia_platform_services_linux.c`│
└────────────────────────────────────────────────────────────────────┘
```

## 2. Shifted to C++20 OS Core vs. Host Layer

- **Running in Pure C++20/C17 Core (`libnokia_os.so`)**:
  - OS lifecycle, crash watchdog & recovery (`NokiaOsCore`), Display scaling & RGBA compositor (`NokiaDisplayEngine`)
  - Accessibility config clamping, announcement/TTS gating & telemetry (`NokiaAccessibility` embedded in `NokiaOsCore`)
  - Settings, **22 Indian Eighth Schedule languages** (+ `EN`/`ES`/`FR`/`DE` = 26, RTL flags for `ks`/`sd`/`ur`), 12h/24h clock & date formatting, APN/proxy validation, Dual SIM routing (`NokiaSettingsService`)
  - Browser URL safety, tab memory policy, spatial focus & D-pad Pointer Engine (`NokiaBrowserController`)
  - Multi-tap / T9 input types with shared Devanagari multi-tap (`NokiaInputService`), Grapheme/Devanagari/ZWJ text editor & undo/redo (`NokiaTextEditor`), Clipboard (`NokiaClipboard`)
  - Connectivity/Airplane/Hotspot policy (`NokiaConnectivityService`), Telephony/USSD/MMI/DTMF digit buffering/SMS segmentation & **Indian emergency number bypass policy** (`NokiaTelephonyService`), Wireless Emergency Alerts / Cell Broadcast with locked-ON mandatory CH 4370 & **Silent-profile override policy** (`NokiaEmergencyAlertService`), SMTP RFC 5322 builder/parser (`NokiaMailService`)
  - File Manager CRUD & `.jar` checks (`NokiaFileManagerService`), Camera state & key routing (`NokiaCameraService`), Music/Video playlists & hold-seek (`NokiaMediaPlayerService`), Radio directory/HTTPS checks (`NokiaRadioService`), Calculator, Themes, Profiles, Permissions, and J2ME Bytecode VM (`NokiaJvmInterpreter`)
- **Remaining in Android Host (Hardware/UI/Storage Adapters)**:
  - Jetpack Compose virtual keypad/bezel (`PhoneShell`) and Series 40 screens
  - Room SQLite local storage for contacts, call logs, messages/emails, notes, calendar, alarms, bookmarks, and downloads
  - Platform I/O drivers: `CameraX`, `MediaPlayer`/`VideoView`, `AudioTrack`, `OkHttp` SMTP TCP/TLS sockets, Android `WebView` + DOM inspection JS, `TextToSpeech`/`AccessibilityManager`, `ClipboardManager`, and Kotlin fallbacks for JVM Robolectric tests when `.so` is not loaded

## 3. Softkey, Keypad & Caret Conventions

Classic Nokia Series 40 softkey mapping is preserved throughout:
- **Left Softkey**: `Options` / `Select` (context-sensitive editing & browser menus)
- **Center / Select**: Primary action (Save / Go / Send / Activate node or pointer target)
- **Right Softkey**: `Back` / `Cancel`

D-pad routing follows the active interaction context:
- **Text fields (`S40TextEditorField` in Messaging, Mail, Notes, Chat, USSD, Browser Address Bar, plus Dialog/Contact inputs)**:
  - `Left` / `Right`: move caret by one grapheme cluster (or extend/shrink/reverse selection when selection mode is active)
  - Caret rendering uses a **zero-width Compose `s40CaretOverlay`** (`TextLayoutResult.getCursorRect`) rather than inline block glyphs (`▏` / `|`), ensuring D-pad Left/Right never adds extra blank spacing to the right of the cursor.
  - `Long-press Left` / `Right`: word-wise navigation
  - `Up` / `Down`: move vertically across lines preserving preferred column (or move between recipient/body/suggestions)
  - `*` **2-Tab `[Emoji] [Symbol]` Grid Picker (`NokiaInputService::symbolPickerHandleKey` + `S40SymbolPickerOverlay`)**: in textareas and general `TEXT`/`PASSWORD` inputs/dialogs, `*` opens a 2-tab grid focused on the tab bar (`Left/Right` switches Emoji/Symbol tabs, `Down` enters cell 0, `Up` from the top row returns to the tab bar, `OK` inserts, `*` closes). Specialized fields keep Nokia shortcuts (`PHONE` → `+`, `EMAIL` → `@`/`.`, `URL` → `.`, 12h `TIME` → `AM`/`PM`).
  - **Dialer (`S40Screen.Dialer`)**: rapid `*` taps cycle `*` → `+` → `p` → `w` → `*`, and holding `*` or `0` inserts `+` directly for international numbers (e.g. `+91`).
  - **Locked-Keypad Indian Emergency Dialing (`S40ViewModel` + `NokiaTelephonyService`)**: while keyguard is locked, digits `0-9` buffer into `lockedEmergencyBuffer` (`SOS <num>` / `Clear` softkeys); pressing **Call** or **Select** on any supported Indian/international emergency number places the call immediately, bypassing **Keypad lock**, **Flight mode**, **No SIM**, **PIN/PUK**, **Call Barring**, **FDN**, and the Dual SIM picker.
  - **In-call DTMF (`S40ActiveCallOverlay` + `NokiaTelephonyService`)**: pressing `0-9`, `*`, or `#` during an active call buffers up to 32 DTMF digits and displays them with a zero-width caret (`in_call_dtmf_display`); **Right softkey** clears one digit and **long-press Right softkey** clears all, restoring the standard Calling / Active call view when empty.
  - All JNI string crossings use UTF-8 ↔ UTF-16 (`nokia_jni_utf.hpp`) so supplementary emojis and Devanagari/Indic scripts never trigger JNI `NewStringUTF` Modified UTF-8 aborts.
- **Browser viewport (`NokiaWebViewportScreen`)**:
  - `PAGE_SCROLL` mode (default): classic spatial focus + smooth scrolling
  - `POINTER` mode: `NokiaBrowserController`-driven visible Android-style cursor (`ARROW`, `HAND`, `TEXT`, `WAIT`) with edge auto-scroll, viewport-clamped hover bounds, and DOM re-hit on scroll
  - `TEXT_CARET` mode: editable web control focused
  - `TEXT_SELECTION` mode: webpage selection tracked independently so pointer toggling or scrolling never destroys active selection

## 4. Security & Privacy Model

- **No unrestricted `@JavascriptInterface` bridges** are injected into webpages.
- **Clipboard policy (`BrowserClipboardPolicy`)**:
  - Writes require secure context (`https://`, `http://localhost`, `http://127.0.0.1`, `http://[::1]`) and explicit user activation.
  - Reads additionally require explicit per-origin permission (`grantReadPermission` / `revokeReadPermission`).
- **URL validation**: `javascript:`, `data:`, `vbscript:`, `file:`, and `content:` schemes are rejected for both `copyUrl` and `shareUrl`.
- **Android 13+ sensitive content**: `AndroidClipboardBackend` marks sensitive copies with `ClipDescription.EXTRA_IS_SENSITIVE`.
- **Honest failure reporting**: denied, empty, oversized (`> 1 MiB` native / `> 256K` chars Kotlin), or unsupported operations return explicit non-OK status codes.

## 5. Contextual Options & Accessibility

`buildTextEditorOptions(...)` dynamically constructs menus for native text fields (Select / Stop selecting, Select All, Copy/Cut/Delete when selected, Paste when clipboard has text, Undo/Redo when history exists, Share when non-sensitive and non-blank).

Accessible via **Settings → Accessibility**:
- High-contrast focus ring & selection highlight
- Pointer speed (`0.7x` – `2.5x`, clamped `0.5` – `3.0` inside `NokiaOsCore`)
- Text size (`Small`, `Medium`, `Large`)
- Long-press delay (`300 ms` – `800 ms`, clamped `250` – `1000 ms`) & Key repeat delay (`80 ms` – `260 ms`, clamped `60` – `300 ms`)
- Screen-reader announcements (`AccessibilityManager`) and optional voice feedback (`TextToSpeech`, initialized lazily and gated by `NokiaOsCore`)

## 6. Verification Scope

- **Android Gradle / NDK & Lint**: Verified via `compile_applet` and `./gradlew :app:lintDebug` (`libnokia_os.so` C++20/C17 + Kotlin/Compose APK).
- **Robolectric JVM Unit & Compose UI Suites (`@Config(sdk = [36])`)**: Verified via `./gradlew :app:testDebugUnitTest` across all 24 project test suites (155 tests: `IndianEmergencyAndLanguagesAuditTest`, `DtmfAndEmergencyAlertAuditTest`, `UniversalInteractionTest`, `SettingsAndDualSimAuditTest`, `BootAndKeypadAuditTest`, `MidletVmEngineTest`, `PermissionFlowAuditTest`, `FileManagerAndSettingsAuditTest`, etc.).
- **Not verified in this container**:
  - Host glibc Linux CTest executable (`nokia_os_native_test`) cannot be executed locally because no host desktop `g++`/`cmake` toolchain is installed in this Android build container.
  - Physical Embedded Linux hardware, X11/Wayland/D-Bus clipboard daemons, and live TalkBack/TTS hardware devices were not tested.
  - Direct Chromium Content API `navigator.clipboard` / `navigator.share` JS runtime integration requires the standalone Chromium build (`app/src/main/cpp/browser/backends/chromium/BUILD_CHROMIUM.md`); the Android WebView path uses controlled `evaluateJavascript` actions gated by `BrowserClipboardPolicy`.
