# Nokia OS — Architecture & Universal Interaction

This document describes the architecture of **Nokia OS (Series 40)** across its portable **C++20 / C17 native OS core + 480×600 RGBA framebuffer renderer** (`app/src/main/cpp/`) and the thin **Android Jetpack Compose host shell** (`app/src/main/java/com/example/`).

## 1. Layer Separation & Portability

```text
┌────────────────────────────────────────────────────────────────────┐
│ Android Host Layer (Kotlin / Thin Jetpack Compose Shell)           │
│  • PhoneShell (bezel/keypad + fullscreen cinema collapse), S40DisplayHost │
│  • `S40NativeFramebufferView` + `S40CppFbPayload` / `Extras`       │
│    (480×600 RGBA_8888 bitmap surface + touch hit-testing)          │
│  • Boot/Recovery & Hardware/Media Composables: CameraX, `TextureView`│
│    + `MediaPlayer` Video Player (`FIT`/`FILL` ratio + fullscreen),  │
│    Image Viewer/Editor/Slideshow, `NokiaWebViewportScreen` (Chromium │
│    C ABI `CR` priority, Android `WebView` `WV` fallback)             │
│  • IME Text-Input Dialogs (`S40TextEditorField` + `s40CaretOverlay`│
│    zero-width caret) & System Sheets (Permission, DualSim, Usb,    │
│    Share, SymbolPicker, Install, EmergencyAlert)                   │
│  • Room SQLite DB (`S40Database` / `S40Repository`)                │
│  • Drivers: CameraX, MediaPlayer (`TextureView`), AudioTrack,      │
│    OkHttp SMTP TLS, Radio HTTP, TTS, ClipboardManager,             │
│    `NokiaBluetoothController` (`BluetoothAdapter` / OBEX share),   │
│    `NokiaWifiController` (`WifiManager` / `LocalOnlyHotspot`)      │
│  • `S40ViewModel` (UI navigation & dialog orchestration)           │
└─────────────────────────┬──────────────────────────────────────────┘
                          │ JNI (`NokiaNativeBridge`, `NokiaBrowserFacade`,
                          │      `NativeJvmEngine` in `JvmRuntimeEngine.kt`) → `libnokia_os.so`
┌─────────────────────────▼──────────────────────────────────────────┐
│ C++20 OS Core & UI Renderer (`app/src/main/cpp/core/` & `browser/`)│
│  • `NokiaFramebufferRenderer` + `NokiaFbIcons` + `NokiaUiEngine`:  │
│    renders Standby, Main Menu grid/list, Lists, Docs, Hero cards,  │
│    Calculator, Calendar grid, crisp drive/folder/file/Java/game    │
│    row icons & storage usage bars, Pure OLED Screen Saver /        │
│    Always-on Display (`mode=6`, zero softkey bar), J2ME Canvas     │
│    (`mode=7`), Frameless Keyguard Lock Screen, Alarm, Call/DTMF,   │
│    Bluetooth (Manager / Paired / Found), Wi-Fi (Manager / WLANs),  │
│    Hotspot & USB, Options / Power context menus, Dialogs & Softkeys│
│  • `NokiaOsCore`: boot journal/recovery, key queue, display frame, │
│    owns `NokiaAccessibility` (config clamping, TTS/banner gating,  │
│    announcement history, telemetry) & `NokiaDisplayEngine`         │
│  • `NokiaBrowserController` + `ChromiumContentEngine`              │
│    (`nokia_chromium_c_api.h` prebuilt C ABI v1): URL security,     │
│    low-RAM tab eviction, spatial D-pad focus & `BrowserPointerState`│
│  • `NokiaSettingsService`: 26 languages (incl. 22 Indian + RTL),   │
│    12h AM/PM default (`time_24h=false`) & 24h toggle, date format, │
│    screen timeout & Always-on Display, APN/proxy, Dual SIM routing │
│  • `NokiaTextEditor` + `NokiaClipboard` + `NokiaInputService`      │
│  • `NokiaConnectivityService` (Hotspot/USB, Bluetooth Scan/Pair/   │
│    Connect/OBEX, Wi-Fi WLAN registry/sorting & Flight Mode policy),│
│    `NokiaTelephonyService` (Indian emergency bypass & DTMF),       │
│    `NokiaEmergencyAlertService` (WEA/Cell Broadcast                │
│    CH 4370–4380 + Silent override policy),                         │
│    `NokiaMailService` (SMTP RFC 5322), `NokiaFileManagerService`,  │
│    `NokiaCameraService`, `NokiaMediaPlayerService`,                │
│    `NokiaRadioService`, `NokiaThemeService`, `NokiaProfileService`,│
│    `NokiaCalculatorService`, `NokiaPermissionService`,             │
│    `NokiaFontEngine` (`stb_truetype.h` + 12 Noto Sans TTFs +       │
│    GSUB/Indic/RTL shaper), `NokiaGpuEngine` +                      │
│    `NokiaJvmGlesBinding` (OpenGL ES 3.0 + `com/nokia/os/gl/GLES30`)│
│    `NokiaJvmCore` + `NokiaJvmInterpreter` (CLDC 1.1 / MIDP 2.0)    │
└─────────────────────────┬──────────────────────────────────────────┘
                          │ C17 HAL (`hal/nokia_hal.h`,
                          │          `hal/nokia_platform_services.h`,
                          │          `hal/nokia_gpu_hal.h`)
┌─────────────────────────▼──────────────────────────────────────────┐
│ Platform Services & Embedded Targets                               │
│  • Android: `nokia_jni_bridge.cpp` (`nativeInitFonts` asset        │
│    loader), `browser_jni_bridge.cpp`, `nokia_jvm_jni_bridge.cpp`,  │
│    `nokia_gpu_android.cpp` (NDK EGL + GLESv3), `nokia_jni_utf.hpp` │
│  • Embedded Linux: `nokia_hal_linux.c` (`/dev/fb0` 16/32-bpp w/   │
│    R/B swizzle detect, `evdev` `0..31`, sysfs/V4L2, BlueZ BT via   │
│    `bluetoothctl`/`bt-obex`/`hci0`, WLAN/AP via `nmcli`/`wpa_cli`/ │
│    `wireless` sysfs + `/proc/net/arp`, POSIX mkdir-p),             │
│    `nokia_linux_main.cpp` (`nokia_os_runner` UI action loop),        │
│    `nokia_linux_runtime.cpp` (`nokia_os_load_fonts`),                │
│    `nokia_gpu_linux.cpp` (Mesa EGL + GLESv3 / explicit GPU ERROR),   │
│    `platform/linux/nokia_platform_services_linux.c`                  │
└────────────────────────────────────────────────────────────────────┘
```

## 2. Shifted to C++20 OS Core vs. Host Layer

- **Running in Pure C++20/C17 Core (`libnokia_os.so`)**:
  - **All standard Nokia Series 40 UI & overlays (`NokiaFramebufferRenderer` + `NokiaFbIcons` + `NokiaUiEngine` + `NokiaFontEngine`)**: 480×600 RGBA_8888 rendering with crisp anti-aliased `NokiaFbIcons` (brightened Gallery icon, **`#333333` charcoal filmstrip reel on light-blue tile** + coral-red Play badge **Media** icon, top-level **Music**, **Radio**, **Recorder**, **Notes** icons, drive, folder, file-type, classic blue-cup Java icon, game controller row icons, glossy `StatFs` storage drive progress cards, and central Series 40 vector artwork for Live Radio, modern glossy CD Music Player, Voice Recorder, and Stopwatch), **`stb_truetype.h` + 12 bundled Noto Sans `.ttf` fonts** (covering Latin + all 22 Indian languages + RTL `ks`/`sd`/`ur`, with OpenType `GSUB` Single/Ligature shaping, Indic pre-base vowel reordering, 53-form Arabic/Urdu/Kashmiri/Sindhi Presentation Forms + OpenType `GSUB` `init`/`medi`/`fina` joining (`ٽ`/`ڊ`/`ڪ`), and basic BiDi RTL header/list/paragraph alignment; 5×7 ASCII bitmap fallback only when fonts aren't mounted), Status Bar (clock with `9×` inline 12h AM/PM default on Home/Lock screens, operator, signal, battery, silent/torch/unread indicators), headerless bottom `Options` popups (hit-testing synced in `S40NativeFramebufferView`), numeric header counter suppression, uniformly scaled softkey/menu typography, borderless center softkey label, Standby, Main Menu **3-column grid (`19` base items, optional `SIM svcs` = `20`)** & list, Contacts, Call Register, Messaging, Mail inbox/compose/read lists, Settings (incl. 14-item Display Settings), Profiles, Themes, File Manager (bracket-free folder names, dense 5-folder sizing, live item counts, real storage used/total/free with no right-side `"Phone"` label), Gallery & **video-only Media gallery**, modern **Music Player** (large centered glossy CD disc, song title, glowing knob seekbar, direct touch seekbar/icon hit-testing + transient volume pill overlay, 5-icon Shuffle/Prev/Play-Pause/Next/Repeat row driven by `SHF`/`RPT` state, Volume/Equalizer in **Options**, D-pad Up/Down volume), clean **Live Radio** (`Country - XX` in **Options**, D-pad Left/Right hold auto-tune), Voice Recorder (mic art & level bars), Alarm Clock, Calendar month grid, borderless Calculator, To-Do, Notes (`Untitled` list header, `+ New note`, dynamic `Clear`/`Back` right softkey, live char counter), Stopwatch, Countdown Timer circular ring, Browser Home/Tabs/Downloads/PageInfo (clean **Settings**, zero pre-saved bookmarks, no 512MB RAM cap clutter), **Java Apps & Games (`mode=7`, live C++20 `NokiaJvmInterpreter` bitmap blitting, `PAUSED` badge, and `mode=3` `VM ERROR`/`NO JAR` cards)**, **Pure OLED Always-on Display (`mode=6`, Digital/Analogue clock or pure black screen-off with zero softkey bar)**, **Frameless Keyguard Lock Screen** (identical `9×` clock → Date → SIM/operator layout without `"Locked"` banner/border clutter), borderless Dialer, Alarm Ringing, Active Call & DTMF overlay, Power Options Context Menu, Info/Confirm Dialogs, and Bottom Softkey Bar.
  - **OpenGL ES 3.0 GPU Stack (`nokia_gpu_hal.h`, `NokiaGpuEngine`, `NokiaJvmGlesBinding`)**: pure C++20/C17 GPU backend over Android NDK `EGL`+`GLESv3` and Linux Mesa `EGL`+`GLESv3` (zero Kotlin GL fallback). Powers `com/nokia/os/gl/GLES30` bytecode calls directly; GPU-less targets report explicit `GPU ERROR` while 2D OS UI continues on CPU `NokiaFramebufferRenderer`. (The optional `NokiaGpuDemo` / `NativeDisplayMidlet` preview has been removed.)
  - **Dual-Mode Browser — Prebuilt Chromium / CEF C ABI Bridge (`nokia_chromium_c_api.h`, `ChromiumContentEngine`, `ChromiumDynamicLoader.hpp`, `nokia_cef_wrapper.cpp`) + Android Host-Only WebView Fallback (`NokiaAndroidWebViewFallback.kt`)**: Zero Android `WebView` exists inside the C++20 OS core. The versioned C17 `NokiaChromiumApiTable` v1 contract provides lifecycle, unified mobile Chrome `user_agent` configuration, bidirectional host callbacks (`NokiaChromiumHostCallbacksV1` → `IBrowserHostObserver` → `browser_jni_bridge.cpp` → `NokiaBrowserFacade`), `attach_surface`/`detach_surface`, `copy_frame_rgba`, raw key/pointer/scroll/edge/activate events, multi-tab sync, `clear_browsing_data`, DOM focus scanning (`scan_focus_nodes`), pointer hover inspection (`inspect_at_pointer`), editable field hooks (`on_editable_activated`), caret text injection (`inject_text`), selection read (`read_selection`), and download directory/notifications (`set_download_dir`, `on_download_requested`), auto-loaded via POSIX `dlopen`/`dlsym("nokia_chromium_get_api_v1")`. On Linux/OS, `nokia_cef_wrapper.cpp` compiles into `libnokia_chromium_content.so` when `-DNOKIA_CEF_ROOT=/path/to/cef` is set (`CefSettings.user_agent`, `CefDownloadHandler`, `CefRequestHandler` TLS cert cancel + `.jar`/`.jad` interception, `CefLifeSpanHandler` single-tab popups). `NokiaWebViewportScreen` runs `CR` mode with `frameReadySeq`-driven double-buffered RGBA rendering and shared `NokiaBrowserViewportOverlay` focus rings/cursors; when `libnokia_chromium_content.so` is absent on Android APKs, `NokiaBrowserFacade.isChromiumContentApiActive` reports `false` and `NokiaWebViewportScreen` seamlessly runs hardened `NokiaAndroidWebViewFallback` (`WV` badge, `NoImeWebView`, shared overlay, Chrome mobile UA without `; wv`, DPI-scaled `28.dp` vector cursors, scheme guards, HTTPS upgrades, SSL cancel, `configTlsRequired`-aware downloads, direct `.jar`/`.jad` download interception, D-pad focus ring & scroll re-scan, debounced hover, caret paste, `<input>`/`<textarea>` selection read, `target="_blank"` handling, and unified `clearChromiumData()`). **All `.jar`/`.jad` downloads are strictly manual-install only** — saved as normal files under **Apps** & **Browser → Downloads** and never auto-installed.
  - OS lifecycle, crash watchdog, clean shutdown (`shutdownCleanly`) & recovery (`NokiaOsCore`), Display scaling & RGBA compositor (`NokiaDisplayEngine`)
  - Accessibility config clamping, announcement/TTS gating & telemetry (`NokiaAccessibility` embedded in `NokiaOsCore`)
  - Settings, **22 Indian Eighth Schedule languages** (+ `EN`/`ES`/`FR`/`DE` = 26, RTL flags for `ks`/`sd`/`ur`), **26-language localized UI string table (`NokiaLocaleStrings`)**, **12h AM/PM default** + 24h clock & date formatting, **Screen timeout** (`15 sec` – `5 min`) & **Always-on display** (`On`/`Off` + `Power saver` dimming), APN/proxy validation, Dual SIM routing (`NokiaSettingsService`)
  - Browser URL safety, spatial focus & D-pad Pointer Engine (`NokiaBrowserController`)
  - Multi-tap / T9 input types covering **all 26 languages** across Latin, Devanagari, Bengali/Assamese/Manipuri, Gurmukhi, Gujarati, Odia, Tamil, Telugu, Kannada, Malayalam, Ol Chiki, and Urdu/Kashmiri/Sindhi (`NokiaInputService`), Grapheme/Devanagari/ZWJ text editor & undo/redo (`NokiaTextEditor`), Clipboard (`NokiaClipboard`)
  - Connectivity/Airplane/Hotspot policy + Bluetooth MAC validation, device registry, scan/pair/connect/OBEX HAL delegation + Wi-Fi SSID normalization/WLAN registry/AP client telemetry (`NokiaConnectivityService`), Telephony/USSD/MMI/DTMF digit buffering/SMS segmentation & **Indian emergency number bypass policy** (`NokiaTelephonyService`), Wireless Emergency Alerts / Cell Broadcast with locked-ON mandatory CH 4370 & **Silent-profile override policy** (`NokiaEmergencyAlertService`), SMTP RFC 5322 builder/parser with IPv4/IPv6 validation, ASCII CTL sanitization & RFC 2047 UTF-8 Base64 header encoding (`NokiaMailService`)
  - File Manager CRUD & `.jar` checks (`NokiaFileManagerService`), Camera state & key routing (`NokiaCameraService`), Music/Video playlists & hold-seek (`NokiaMediaPlayerService`), Radio directory/HTTPS checks (`NokiaRadioService`), Calculator (`NokiaCalculatorService`), Themes, Profiles, Permissions (`NokiaPermissionService` with separated **Camera**, **Microphone**, **Files**, and **Media** token mapping), and J2ME Bytecode VM (`NokiaJvmInterpreter`)
- **Remaining in Android Host (Hardware/IME/Storage Adapters)**:
  - Jetpack Compose physical phone shell/keypad (`PhoneShell` with continuous hold tracking on `END_POWER` & D-pad), LCD brightness scrim, toast-free `S40DisplayHost` (zero popup toast banners), and `S40NativeFramebufferView` (which renders the C++20 framebuffer bitmap, composites real extracted `.jar` `MIDlet-Icon` PNGs onto aligned row slots keyed by list path and hidden during context menus/dialogs, and dispatches direct touch coordinates for grid tiles, list rows, context menus, calculator, calendar, and softkeys when `mode != 6`)
  - Dedicated Android platform & hardware surfaces where native Android views/engines are required: `S40BootOverlay` / `S40RecoveryScreen`, `CameraViewfinderScreen` (CameraX), `NokiaVideoPlayerScreen` (`TextureView` + `MediaPlayer` with natural aspect-ratio `FIT`/`FILL` scaling, interactive scrub HUD, and seamless bezelless Fullscreen cinema mode toggled via `0`, double-tap, HUD button, or Options), `FileDetailScreen` / `ImageEditorScreen` / `SlideshowScreen`, and `NokiaWebViewportScreen` (native Chromium C ABI `CR` when `.so` is bundled; Android `WebView` `WV` fallback otherwise)
  - IME text-input dialogs (`S40DialogOverlay` when `isInput == true`) and system sheets (`S40PermissionPromptOverlay`, `S40DualSimPickerOverlay`, `S40UsbPromptOverlay`, `S40ShareSheetOverlay`, `S40SymbolPickerOverlay`, `S40InstallOverlay`, `S40EmergencyAlertOverlay`, `S40ProgressOverlay`)
  - Mutually exclusive softkey gating (`showSoftkeyBar` requires `!isScreenSaverActive && !useCppFramebuffer`, and `S40NativeFramebufferView` hides its bottom softkey touch overlay when `payload.mode == 6`), ensuring no softkey bar appears on Always-on Display or alongside the C++20 framebuffer bar
  - J2ME host sandbox adapters (`MidpSandboxIo.kt`, `MidpRuntimeBridge.kt`): `MidpPermissionWaiter` wait-and-resume runtime prompt gating (incl. `MediaManager.createPlayer`), `MidpVirtualFileSystem` / `MidpFileConnectionSession` mounting private `C:/` and Nokia OS virtual `E:/` drives with separated `media` (Images/Videos/Music/Recordings & media extensions) vs `file_access` (`Files`) enforcement, `MidpSocketSession` / `MidpDatagramSession` SSRF-guarded TCP/TLS/UDP sockets, and `MidpConnectionRegistry` cleanup on MIDlet exit.
  - Room SQLite local storage (`S40Database` / `S40Repository`), platform I/O drivers (`OkHttp` SMTP, `AudioTrack`, `TextToSpeech`/`AccessibilityManager`, `ClipboardManager`), and no Compose/VM fallback on Android hardware (`S40ScreenSaverOverlay`, `S40AlarmRingingOverlay`, `J2meRunnerScreen`, `S40TestScreenStubs.kt`, and `renderFallbackError` removed; `JvmInterpreter.kt` lives strictly under `app/src/test/` for JVM bytecode unit tests). Any VM or `libnokia_os.so` failure surfaces directly as an explicit `VM ERROR`.

## 3. Softkey, Keypad & Caret Conventions

Classic Nokia Series 40 softkey mapping is preserved across both the C++20 framebuffer bar and host system overlays:
- **Left Softkey**: `Options` / `Select` (context-sensitive editing & browser menus)
- **Center / Select**: Primary action (Save / Go / Send / Activate node or pointer target)
- **Right Softkey**: `Back` / `Cancel`

D-pad routing follows the active interaction context:
- **Text fields (`S40TextEditorField` in IME input dialogs, plus Contact/Compose/Mail/Notes/Address inputs)**:
  - `Left` / `Right`: move caret by one grapheme cluster (or extend/shrink/reverse selection when selection mode is active)
  - Caret rendering uses a **zero-width Compose `s40CaretOverlay`** (`TextLayoutResult.getCursorRect`) rather than inline block glyphs (`▏` / `|`), ensuring D-pad Left/Right never adds extra blank spacing to the right of the cursor.
  - `Long-press Left` / `Right`: word-wise navigation
  - `Up` / `Down`: move vertically across lines preserving preferred column (or move between recipient/body/suggestions)
  - `*` **2-Tab `[Emoji] [Symbol]` Grid Picker (`NokiaInputService::symbolPickerHandleKey` + `S40SymbolPickerOverlay`)**: in textareas and general `TEXT`/`PASSWORD` inputs/dialogs, `*` opens a 2-tab grid focused on the tab bar (`Left/Right` switches Emoji/Symbol tabs, `Down` enters cell 0, `Up` from the top row returns to the tab bar, `OK` inserts, `*` closes). Specialized fields keep Nokia shortcuts (`PHONE` → `+`, `EMAIL` → `@`/`.`, `URL` → `.`, 12h `TIME` → `AM`/`PM`).
  - **Dialer (`S40Screen.Dialer` rendered via C++20 hero surface)**: rapid `*` taps cycle `*` → `+` → `p` → `w` → `*`, and holding `*` or `0` inserts `+` directly for international numbers (e.g. `+91`).
  - **Locked-Keypad Indian Emergency Dialing (`S40ViewModel` + `NokiaTelephonyService`)**: while keyguard is locked, digits `0-9` buffer into `lockedEmergencyBuffer` (`SOS <num>` / `Clear` softkeys rendered in C++20 keyguard overlay); pressing **Call** or **Select** on any supported Indian/international emergency number places the call immediately, bypassing **Keypad lock**, **Flight mode**, **No SIM**, **PIN/PUK**, **Call Barring**, **FDN**, and the Dual SIM picker.
  - **In-call DTMF (`NokiaTelephonyService` + C++20 Active Call overlay)**: pressing `0-9`, `*`, or `#` during an active call buffers up to 32 DTMF digits and displays them in the active-call screen; **Right softkey** clears one digit and **long-press Right softkey** clears all, restoring the standard Calling / Active call view when empty.
  - All JNI string crossings use UTF-8 ↔ UTF-16 (`nokia_jni_utf.hpp`) so supplementary emojis and Devanagari/Indic scripts never trigger JNI `NewStringUTF` Modified UTF-8 aborts.
  - **Red Key (`END_POWER`) Boot Guard, Power Options Sheet & Force Switch Off (`PhoneShell` / `MainActivity` → `S40ViewModel` → `NokiaUiEngine` & `NokiaOsCore`)**:
    - During `S40BootState.BOOTING`: `END_POWER` is **ignored** (never skips straight to Home, matching real Nokia S40 behavior).
    - Short press: ends active call / exits overlays toward Standby (or wakes Always-on Display; boots phone when `OFF`). Inside **Notes** (`NotesList` / `NoteEdit`), opens **`Exit Notes?`** confirmation (**L = Cancel**, **R = Exit**, warning on unsaved body or title changes), matching Java apps' **`Exit game?`** flow.
    - Medium hold (`~420 ms` long-press): stops any ringing alarm cleanly and opens the Nokia OS bottom `Options` sheet (`Switch off`, `Restart`) — **D-pad Up/Down** switches option, **Left softkey `Select`** opens the **`Switch off?` / `Restart?`** confirmation dialog (`Yes` / `Cancel`), **Right softkey `Cancel`** dismisses.
    - Continuous hold (`≥ 2.3 s` post-long-press, `~2.7 s` total): invokes `forceShutdownSequence()`, tearing down active sessions/flash/overlays, calling `NokiaOsCore::shutdownCleanly()`, marking clean shutdown (preventing false crash recovery on next boot), and powering straight to `S40BootState.OFF`.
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

- **Android Gradle / NDK Build**: Verified via `compile_applet` (`libnokia_os.so` C++20/C17 across 4 ABIs incl. `NokiaFontEngine`, `NokiaGpos`, `NokiaFbIcons`, `NokiaGpuEngine`, `EGL`/`GLESv3`, `AAssetManager`, `ChromiumContentEngine` + `nokia_chromium_c_api.h` + Kotlin/Compose APK).
- **C++20 / C17 Strict NDK Syntax Check**: `aarch64-linux-android24-clang++ -std=c++20 -fsyntax-only -Wall -Wextra -Wpedantic -Werror` verified clean (0 errors, 0 warnings) on `NokiaUiEngine.cpp`, `NokiaFramebufferRenderer.cpp`, `NokiaFbIcons.cpp`, `NokiaPermissionService.cpp`, `NokiaMailService.cpp`, `NokiaCalculatorService.cpp`, `NokiaGpos.cpp`, `NokiaFontEngine.cpp`, `NokiaBrowserController.cpp`, `ChromiumContentEngine.cpp`, `browser_jni_bridge.cpp`, `linux_browser_host.cpp`, `nokia_browser_native_test.cpp`, and `nokia_os_native_test.cpp`.
- **Robolectric JVM & Engine Unit Suites (`@Config(sdk = [36])`)**: Verified via `./gradlew :app:testDebugUnitTest --console=plain` across all project test suites (`NotesAndCharLimitsTest`, `MidpSandboxIoTest`, `NokiaFramebufferUiTest`, `MediaPlayerIntegrationTest`, `NativeSdkAndAdaptiveTest`, `NokiaUiEnginePhase1Test`–`Phase3Test`, `SymbianShareSheetTest`, `ConnectivityCameraFilesTest`, `IndianEmergencyAndLanguagesAuditTest`, `DtmfAndEmergencyAlertAuditTest`, `UniversalInteractionTest`, `SettingsAndDualSimAuditTest`, `BootAndKeypadAuditTest`, `MidletVmEngineTest`, `PermissionFlowAuditTest`, `FileManagerAndSettingsAuditTest`, `BrowserAndTorchFixesTest`, `BrowserIntegrationTest`, etc.).
- **Not verified in this container**:
  - Host glibc Linux CTest executables (`nokia_os_native_test`, `nokia_browser_native_test`) are run in GitHub Actions (`.github/workflows/linux-test.yml`), not inside this Android-only container.
  - Physical Embedded Linux hardware, X11/Wayland/D-Bus clipboard daemons, and live TalkBack/TTS hardware devices were not tested.
  - Live native Chromium rendering requires bundling/building `libnokia_chromium_content.so` (e.g. via `-DNOKIA_CEF_ROOT=/path/to/cef` on Linux/OS using `nokia_cef_wrapper.cpp`; see `app/src/main/cpp/browser/backends/chromium/BUILD_CHROMIUM.md`). On Android APKs without that `.so`, `NokiaWebViewportScreen` runs the `NokiaAndroidWebViewFallback` (`WV`) seamlessly instead.
