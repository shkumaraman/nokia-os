# S40 Revival (Nokia 112FE)

An Android (Kotlin + Jetpack Compose + Room) Nokia Series 40 phone simulator modelled on the Nokia 112, featuring a 128 × 160 (4:5) keypad-driven LCD, HTTPS/TLS Chromium WebView browser, authentic MP4 handshake boot, classic polyphonic ringtones, real on-device file storage, and a strict manifest-declared Java ME (`.jar` / `.jad`) permission sandbox.

---

## JAR / JAD Permission Guide

This app uses a **strict default-deny sandbox** (`PermissionManager.kt`):

- Apps that do **not** declare any permissions display **"No permissions requested"** and never trigger permission popups.
- Apps that try to use an **undeclared** capability are **silently blocked without prompting**.
- Apps that **declare** a permission trigger an Android 16-style runtime prompt the first time that capability is requested (unless the user already saved a decision).

### 1. Declaring Permissions in `META-INF/MANIFEST.MF` or `.jad`

Add `MIDlet-Permissions` (required) and/or `MIDlet-Permissions-Opt` (optional) as a comma-separated list. RFC-style folded continuation lines (`\r\n ` or `\n `) are unfolded automatically during parsing.

```manifest
Manifest-Version: 1.0
MIDlet-Name: Example App
MIDlet-Vendor: Example Studio
MIDlet-Version: 1.0.0
MIDlet-1: Example App, /icon.png, com.example.ExampleMidlet
MicroEdition-Configuration: CLDC-1.1
MicroEdition-Profile: MIDP-2.0
MIDlet-Permissions: javax.microedition.io.Connector.http, javax.microedition.io.Connector.file.read, rms
MIDlet-Permissions-Opt: vibration, javax.microedition.media.control.VideoControl.getSnapshot
```

Both header keys are matched case-insensitively (`MIDlet-Permissions`, `MIDlet-Permissions-Opt`).

### 2. Supported Permission Tokens & Keyword Mapping

When installing or launching a `.jar`, each comma-separated token is lowercased and matched against the table below in `PermissionManager.declaredPermissionsFromManifest(...)`:

| Sandbox Permission ID | UI Label | Description | Matched Manifest Keywords (substring) |
| --- | --- | --- | --- |
| `internet` | Network | Connect to the internet | `http`, `https`, `socket`, `ssl`, `internet`, `network` |
| `file_access` | Files & media | Read or write files on storage | `connector.file`, `file.read`, `file.write`, `file_access` |
| `camera` | Camera | Take photos or video | `videocontrol`, `getsnapshot`, `capture://video`, `camera` |
| `microphone` | Microphone | Record audio | `recordcontrol`, `capture://audio`, `microphone`, `audio_record` |
| `contacts` | Contacts | Read contacts | `pim.contact`, `contacts` |
| `location` | Location | Access device location | `location`, `lbs` |
| `bluetooth` | Nearby devices | Connect via Bluetooth | `bluetooth`, `btspp`, `btl2cap` |
| `vibration` | Vibration | Trigger handset vibration | `vibrat` |
| `notifications` | Notifications | Show alerts and notifications | `pushregistry`, `notification`, `sms` |
| `media` | Media playback | Play audio and media | `media`, `player` |
| `app_storage` | App storage | Save app data locally | `rms`, `app_storage`, `recordstore` |

> **Tip:** Standard J2ME permission names like `javax.microedition.io.Connector.https`, `javax.microedition.io.Connector.file.write`, `javax.microedition.pim.ContactList.read`, `javax.microedition.location.LocationProvider`, or `javax.microedition.io.Connector.btspp` all match automatically.

### 3. How Permissions Are Called at Runtime

Inside the Android host runtime (`J2meRuntime.kt` → `J2meHostBridge.requestPermission(...)` → `S40ViewModel.requestPermission(...)`):

1. On app launch (`J2meRuntime.startApp`), the host parses `MIDlet-Permissions` and `MIDlet-Permissions-Opt` from the installed app's manifest and stores them as `activeDeclaredPermissions`.
2. When an extended API is invoked, the runtime performs two strict checks:
   - First inside `J2meRuntime`: if `permission !in activeDeclaredPermissions`, the call is blocked immediately (`BLOCKED (undeclared)`).
   - Second inside `S40ViewModel.requestPermission`: the host re-verifies the app's manifest and looks up the saved decision in `PermissionManager`:
     - **`WHILE_USING` ("Allow")**: granted immediately (`onResult(true)`).
     - **`ONLY_THIS_TIME` ("Only this time")**: granted in memory for the current session only; cleared automatically when the user exits the app (`navigateBack`), uninstalls it, or resets permissions.
     - **`DONT_ALLOW` ("Don't allow")**: denied immediately (`onResult(false)`).
     - **`ASK_EVERY_TIME` ("Ask every time")**: shows the runtime permission prompt dialog and saves the user's choice.
3. For vibration (`triggerVibration`), apps must also explicitly declare a token matching `vibrat`; otherwise vibration is skipped silently.

> **Current runtime note:** Uploaded `.jar` archives are parsed natively via `ZipFile` (`META-INF/MANIFEST.MF`, class list, size, profile, and declared permissions) and inspected inside the J2ME viewer. Direct JVM `.class` bytecode execution is not yet implemented; the runtime permission bridge (`J2meHostBridge.requestPermission`) is exercised directly by the runtime's built-in `callExtendedApi(...)` hooks.

### 4. Managing Permissions After Install

Users can view or change any app's declared permissions at any time:
- **Apps → Select app → Options → Permissions**
- **Settings → App permissions**

Each declared permission cycles between **Ask every time → Allow → Don't allow** and logs every decision to the permission history database.

---

## Universal Clipboard, Text Selection, Pointer & Accessibility

Nokia OS includes a portable, physical-keypad-friendly interaction layer spanning C17/C++20 core engines and the Android Jetpack Compose shell:

- **Universal Clipboard & Share**: Android `ClipboardManager` (with Android 13+ sensitive flag) and `Intent.ACTION_SEND`, plus a desktop-agnostic Embedded Linux pluggable provider backend (`hal/nokia_platform_services.h`, `platform/linux/nokia_platform_services_linux.c`).
- **Browser Security Policy**: `BrowserClipboardPolicy` enforces HTTPS secure contexts, user activation, per-origin read permissions, and safe URL schemes without unrestricted `@JavascriptInterface` bridges.
- **Grapheme-Safe Text Editor**: Full caret navigation, multiline selection, word-wise long-press jumps, Hindi/Devanagari conjunct & ZWJ emoji safety, and Undo/Redo wired across `MessageCompose`, `NoteEdit`, and `BrowserAddressBar`.
- **Browser D-Pad Pointer**: Separated `PAGE_SCROLL`, `POINTER`, `TEXT_CARET`, and `TEXT_SELECTION` modes with adjustable speed and node-first activation.
- **Accessibility Settings**: High-contrast focus/selection, pointer speed, text size, long-press & key-repeat timing, announcements, and optional non-blocking TTS.

See [docs/ARCHITECTURE_INTERACTION.md](docs/ARCHITECTURE_INTERACTION.md) for architecture details, security rules, and portability status.

---

## Building & Testing

```bash
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```

A GitHub Actions workflow is configured in `.github/workflows/build.yml` to build and upload the debug APK artifact automatically.
