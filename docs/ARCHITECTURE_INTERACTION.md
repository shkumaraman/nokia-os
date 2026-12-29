# Nokia OS — Universal Interaction Architecture

This document covers the architecture of the physical-keypad-friendly Clipboard, Share, Text Selection, Browser Pointer, and Accessibility subsystems shared across the C17/C++20 core and the Android Jetpack Compose shell.

## 1. Layer Separation & Portability

```text
┌────────────────────────────────────────────────────────────────────┐
│ Android App Layer (Kotlin / Jetpack Compose)                       │
│  • S40DisplayHost, MessageCompose, NoteEdit, BrowserAddressBar     │
│  • NokiaWebViewportScreen (pointer overlay + node-first actions)   │
│  • AccessibilitySettings (8 persisted Room key-value settings)     │
│  • S40ViewModel (context-aware D-pad / softkey / Options routing)  │
└─────────────────────────┬──────────────────────────────────────────┘
                          │
┌─────────────────────────▼──────────────────────────────────────────┐
│ Portable Kotlin Interaction Services                               │
│  • NokiaClipboard (AndroidClipboardBackend / InMemoryClipboard)    │
│  • NokiaShare (Nokia OS native Share Sheet / UnsupportedProvider)  │
│  • BrowserClipboardPolicy (HTTPS, user activation, origin perms)   │
│  • NokiaTextEditor (BreakIterator grapheme-safe, undo/redo)        │
│  • NokiaAccessibility (AccessibilityManager + optional TTS)        │
└─────────────────────────┬──────────────────────────────────────────┘
                          │ JNI (NokiaNativeBridge / NokiaBrowserFacade)
┌─────────────────────────▼──────────────────────────────────────────┐
│ C++20 Core Engine (Platform-Independent)                           │
│  • NokiaClipboard.cpp / .hpp  (UTF-8, dedup writes, URL checks)    │
│  • NokiaTextEditor.cpp / .hpp (UTF-8 grapheme/Devanagari/ZWJ)      │
│  • NokiaAccessibility.cpp / .hpp (clamped config, non-blocking)    │
│  • NokiaBrowserTypes.hpp (BrowserInteractionMode, PointerState)    │
└─────────────────────────┬──────────────────────────────────────────┘
                          │ C17 Provider Interfaces
┌─────────────────────────▼──────────────────────────────────────────┐
│ HAL / Platform Services (`hal/nokia_platform_services.h`)          │
│  • Android: JNI bridge + ClipboardManager + native Share Sheet     │
│  • Embedded Linux: `platform/linux/nokia_platform_services_linux.c`│
│    (desktop-agnostic default in-memory backend with zeroing on     │
│     overwrite/clear + pluggable X11/Wayland/D-Bus provider hooks)  │
└────────────────────────────────────────────────────────────────────┘
```

## 2. Softkey & Keypad Conventions

Classic Nokia Series 40 softkey mapping is preserved throughout:
- **Left Softkey**: `Options` / `Select` (context-sensitive editing & browser menus)
- **Center / Select**: Primary action (Save / Go / Send / Activate node or pointer target)
- **Right Softkey**: `Back` / `Cancel`

D-pad routing follows the active interaction context:
- **Text fields (`MessageCompose`, `NoteEdit`, `BrowserAddressBar`)**:
  - `Left` / `Right`: move caret by one grapheme cluster (or extend/shrink/reverse selection when selection mode is active)
  - `Long-press Left` / `Right`: word-wise navigation
  - `Up` / `Down`: move vertically across lines preserving preferred column (or move between recipient/body or URL suggestions)
- **Browser viewport (`WebBrowserView`)**:
  - `PAGE_SCROLL` mode (default): classic spatial focus + smooth scrolling
  - `POINTER` mode: independent visible D-pad arrow cursor with edge auto-scroll and DOM re-hit on scroll
  - `TEXT_CARET` mode: editable web control focused
  - `TEXT_SELECTION` mode: webpage selection tracked independently so pointer toggling or scrolling never destroys active selection

## 3. Security & Privacy Model

- **No unrestricted `@JavascriptInterface` bridges** are injected into webpages.
- **Clipboard policy (`BrowserClipboardPolicy`)**:
  - Writes (`navigator.clipboard.writeText` model) require secure context (`https://`, `http://localhost`, `http://127.0.0.1`, `http://[::1]`) and explicit user activation.
  - Reads (`navigator.clipboard.readText` model) additionally require explicit per-origin permission (`grantReadPermission` / `revokeReadPermission`).
  - Native clipboard contents are never exposed to arbitrary websites without permission.
- **URL validation**: `javascript:`, `data:`, `vbscript:`, `file:`, and `content:` schemes are rejected for both `copyUrl` and `shareUrl`.
- **Android 13+ sensitive content**: `AndroidClipboardBackend` marks sensitive copies with `ClipDescription.EXTRA_IS_SENSITIVE`.
- **Honest failure reporting**: denied, empty, oversized (`> 1 MiB` native / `> 256K` chars Kotlin), or unsupported operations return explicit non-OK status codes and never fake success.

## 4. Contextual Options Visibility Rules

`buildTextEditorOptions(...)` dynamically constructs menus for native text fields:
- Shows **Select / Stop selecting** and **Select All** (when text is non-empty and not fully selected).
- Hides **Copy**, **Cut**, and **Delete** when no valid selection exists.
- Hides **Paste** when the clipboard is empty.
- Shows **Undo** / **Redo** only when history exists.
- Shows **Share** only when non-sensitive and text or selection is non-blank.

For browser links and viewport, Options exposes **Pointer mode**, **Copy Link**, **Share Link** (when a link is focused/hovered), **Copy Page URL**, **Share Page URL**, **Copy Selected Text**, **Share Selected Text**, and **Paste** (when clipboard has text).

## 5. Accessibility Framework

Accessible via **Settings → Accessibility** (`AccessibilitySettings`):
- High-contrast focus ring
- High-contrast selection highlight
- Pointer speed (`0.7x` – `2.5x`, clamped `0.5` – `3.0`)
- Text size (`Small`, `Medium`, `Large`)
- Long-press delay (`300 ms` – `800 ms`, clamped `250` – `1000 ms`)
- Key repeat delay (`80 ms` – `260 ms`, clamped `60` – `300 ms`)
- Screen-reader announcements (`AccessibilityManager`)
- Optional voice feedback (`TextToSpeech`, initialized lazily and non-blocking when unavailable)

## 6. Verification Scope & Current Status

- **Verified via Android Gradle/NDK build**: `libnokia_os.so` (C++20 / C17) and Kotlin/Compose APK compile cleanly.
- **Verified via Robolectric JVM unit tests (`@Config(sdk = [36])`)**: 21 test suites / 122 tests passing (`UniversalInteractionTest`, `MidletVmEngineTest`, `PermissionFlowAuditTest`, `FileManagerAndSettingsAuditTest`, and all other project suites).
- **Not verified in this container**:
  - Host glibc Linux CTest executable (`nokia_os_native_test`) was updated for the new C++20/C17 modules, but no host `g++`/`cmake` toolchain is installed in this container.
  - Physical Embedded Linux hardware, X11/Wayland/D-Bus clipboard daemons, and live TalkBack/TTS hardware devices were not tested.
  - Direct Chromium `navigator.clipboard` / `navigator.share` JS runtime polyfill injection across arbitrary third-party origins requires the separate Chromium Content API build (`app/src/main/cpp/browser/backends/chromium/BUILD_CHROMIUM.md`); the current Android WebView path uses controlled `evaluateJavascript` actions gated by `BrowserClipboardPolicy`.
