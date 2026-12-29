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

A keypad-driven **Nokia OS (Nokia Series 40 / S40)** operating system modelled on the Nokia 112FE — built with a portable **C++20 Core + C17 HAL** (`hal/nokia_hal.h`, Linux sysfs/evdev & Android host backends) and a Jetpack Compose / Room / WebView runtime environment. Designed so the OS UI stays self-contained inside Nokia OS and never bounces users out to Android Settings.

---

## Host Environment Permissions (Least-Privilege)

The host APK requests only the permissions strictly required for hardware access:

| Permission / Feature | Type | Purpose |
| --- | --- | --- |
| `INTERNET` | Normal (install-time) | HTTPS/TLS web browser loading |
| `ACCESS_NETWORK_STATE` | Normal (install-time) | Real network status detection |
| `VIBRATE` | Normal (install-time) | Keypad haptics and ringtone/alert vibration |
| `CAMERA` | Runtime (dangerous) | Real camera photo/video capture saved into Nokia Gallery/Files |
| `android.hardware.camera.any` (`required="false"`) | Optional hardware feature | Camera support when hardware is present |
| `android.hardware.camera.flash` (`required="false"`) | Optional hardware feature | Torch toggle when supported |

- **No broad storage permissions (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_*`)**: Media imports use zero-permission system pickers and removable SD cards are detected via app-scoped storage APIs (`getExternalFilesDirs`).
- **Self-contained Nokia S40 OS Settings**: **USB mode**, **Battery saver / Power saver**, **Location (Positioning status)**, and **File Manager memory details** operate strictly inside Nokia OS without redirecting into Android Settings.
- **Browser security**: HTTPS/TLS is enforced globally (`network_security_config.xml`), third-party cookie/session persistence is synced with `CookieManager.flush()` on pause, WebView camera/mic/geolocation requests are denied by default, and clipboard reads are origin-scoped behind `BrowserClipboardPolicy`.

---

## USB Data Cable & C17 HAL

When a USB data cable or USB power source connects (`android.hardware.usb.action.USB_STATE` / `BATTERY_PLUGGED_USB` on Android host, or `/sys/class/power_supply/usb/online` + `/sys/class/udc/state` on Linux keypad hardware):

- The status bar displays a USB indicator icon.
- If **Settings → Connectivity → USB mode** is set to **Ask on connection**, a slide-up bottom sheet opens automatically:
  - `Left Softkey` (**L**): **File storage (Transfer)**
  - `Right Softkey` (**R**): **Charge only**
- **Settings → Connectivity → USB mode** lets you switch between **Ask on connection**, **File storage**, **Charging only**, or open the live prompt anytime while plugged in.
- The pure C17 HAL defines `NokiaUsbMode` and `NokiaHalUsbOps` (`is_connected`, `is_data_cable`, `get_mode`, `set_mode`) in `app/src/main/cpp/hal/nokia_hal.h` for future keypad-phone Linux boot builds.

---

## Boot, Fast Boot & Recovery Architecture

On real phones, low-level boot services are split into two layers — Nokia OS follows the same clean separation:

1. **Hardware / Bootloader Layer (outside normal Settings)**:
   - Low-level bootloader, recovery partition, factory reset key combination, and crash watchdog (`BootCrashManager.kt` + native C++20 boot state).
   - If an uncaught crash or repeated unclean boot occurs, the watchdog automatically enters **`NOKIA CRASH RECOVERY`** instead of boot-looping.
2. **Safe User Controls (`Settings → Start-up` / `Boot & Power`)**:
   - **Startup style**, **Startup sound**, **Allow skip**
   - **Fast boot** (skips handshake video boot animation for faster startup)
   - **Crash recovery** (enable/disable automatic crash recovery routing)
   - **Recovery mode** (reboot directly into `NOKIA OS RECOVERY`: normal boot, fast boot, safe boot, diagnostics, cache wipe)
   - **Last boot status** (live snapshot of last boot mode, failure count, HAL backend, and last crash summary)
   - **Preview boot** & **Power off phone**

---

## J2ME (`.jar` / `.jad`) Runtime & Permission Sandbox

Nokia OS (S40) supports installing and running real J2ME **`.jar`** and **`.jad`** MIDlets directly from **File Manager**, the **system File Picker**, the **J2ME Installer**, and **Web Browser Downloads** (automatically resolving local sibling `.jar` files or downloading HTTPS `MIDlet-Jar-URL` packages for `.jad` descriptors).

Inside Nokia OS, installed Java ME apps run under a **strict default-deny sandbox** (C++20 `NokiaPermissionService` + `PermissionManager.kt`):

- Apps that do **not** declare any permissions display **"No permissions requested"** and never trigger permission popups.
- Apps that try to use an **undeclared** capability are **blocked silently without prompting**.
- Apps that **declare** a permission trigger a slide-up **bottom sheet** the first time that capability is requested (unless the user already saved a decision):
  - **Camera, Microphone, Location** (3 options): **While using the app** / **Only this time** / **Don't allow**
  - **Network, Files & media, Contacts, Call logs, Phone, SMS & messages, Calendar, Nearby devices, Sensors, Vibration, Notifications, Media playback, App storage** (2 options): **Allow** / **Don't allow**
- **Softkey controls on permission bottom sheet** (direct tap on any button also works):
  - `Left Softkey` (**Allow** / `L`): Allow (`WHILE_USING`)
  - `Center / OK` (**Once** / `OK`): Grant **Only this time** for Camera, Microphone, and Location (for other permissions, allows)
  - `Right Softkey / End` (**Deny** / `R`): Immediately **Don't allow**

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
MIDlet-Permissions: javax.microedition.io.Connector.http, javax.microedition.location.LocationProvider, javax.microedition.pim.ContactList.read
MIDlet-Permissions-Opt: vibration, javax.microedition.media.control.VideoControl.getSnapshot, javax.microedition.io.Connector.sms
```

Both header keys are matched case-insensitively (`MIDlet-Permissions`, `MIDlet-Permissions-Opt`).

### 2. Supported Permission Tokens & Keyword Mapping (16 Categories)

| Sandbox Permission ID | UI Label | Prompt Style | Matched Manifest Keywords |
| --- | --- | --- | --- |
| `internet` | Network | Allow / Don't allow | `http`, `https`, `socket`, `ssl`, `internet`, `network` |
| `file_access` | Files & media | Allow / Don't allow | `connector.file`, `file.read`, `file.write`, `file_access` |
| `camera` | Camera | While using / Only this time / Don't allow | `videocontrol`, `getsnapshot`, `capture://video`, `capture://image`, `camera` |
| `microphone` | Microphone | While using / Only this time / Don't allow | `recordcontrol`, `capture://audio`, `microphone`, `audio_record` |
| `location` | Location | While using / Only this time / Don't allow | `location`, `lbs` |
| `contacts` | Contacts | Allow / Don't allow | `pim.contact`, `contacts` |
| `call_logs` | Call logs | Allow / Don't allow | `calllog`, `call_log`, `call.history`, `callhistory` |
| `phone` | Phone | Allow / Don't allow | `telephony`, `phone`, `dial`, `call` (exact or `.call`) |
| `sms` | SMS & messages | Allow / Don't allow | `sms`, `mms`, `messaging` |
| `calendar` | Calendar | Allow / Don't allow | `pim.event`, `pim.todo`, `calendar` |
| `bluetooth` | Nearby devices | Allow / Don't allow | `bluetooth`, `btspp`, `btl2cap` |
| `sensors` | Sensors | Allow / Don't allow | `sensor`, `accelerometer`, `gyro` |
| `vibration` | Vibration | Allow / Don't allow | `vibrat` |
| `notifications` | Notifications | Allow / Don't allow | `pushregistry`, `notification` |
| `media` | Media playback | Allow / Don't allow | `media`, `player` |
| `app_storage` | App storage | Allow / Don't allow | `rms`, `app_storage`, `recordstore` |

> **Note:** Priority ordering ensures `call_log` / `call.history` map to `call_logs` (not `phone`), and `sms` / `mms` / `messaging` map to `sms` (not `notifications`).

### 3. Calling Permissions from Apps & Games (Strict — No Fallbacks)

This app includes a **portable pure C++20 CLDC-1.1 / MIDP-2.0 JVM Core & bytecode interpreter** (`NokiaJvmCore` + `NokiaJvmInterpreter` inside `libnokia_os.so`, handling `.class` parsing, anti-OOM bounds checks, descriptor math, `MidpKeyMap`, class hierarchy, and standalone bytecode execution) paired with an Android host runtime bridge (`com.example.j2me`) for live multi-threaded `Canvas`/`FullCanvas`/`GameCanvas`, `Graphics`/`DirectGraphics`, `Form`/`List`/`Alert`/`TextBox`, persistent `RecordStore` RMS, `Image.createImage`, `Timer`/`Thread`, and permission-gated `Connector`/`HttpConnection` with **zero fake fallbacks**: if a capability is not declared and granted, the call fails/returns denied rather than silently succeeding.

```java
// 1. Check status before calling a protected API:
//    1 = granted, 0 = denied or undeclared, -1 = ask user
int status = checkPermission("javax.microedition.location.LocationProvider");
if (status == 1) {
    // Allowed — proceed with feature
} else if (status == -1) {
    // Declared but awaiting user choice
} else {
    // Undeclared or denied — disable feature cleanly
}

// 2. Network / phone / SMS requests (platformRequest checks internet / phone / sms):
boolean launched = platformRequest("https://example.com"); // returns false if denied

// 3. Media & capture (createPlayer checks camera / microphone / internet / file_access / media):
Player p = Manager.createPlayer("capture://video"); // throws SecurityException if denied

// 4. Audio tone & vibration (gated on media / vibration permission):
Manager.playTone(69, 250, 80); // silent if media denied
Display.getDisplay(this).vibrate(150); // ignored if vibration denied
```

---

## Core OS Features & Settings

- **Apps & Permissions**: **Settings → Apps** lets you inspect each installed app's granted/denied permissions, reset decisions, or uninstall the app.
- **Location / Positioning**: **Settings → Location** toggles Positioning On/Off (disabled in Flight mode), switches Positioning mode (`High accuracy`, `Battery saving`, `Device only`, `GPS + A-GPS`), edits the SUPL server (`supl.nokia.com`), shows native **Positioning status**, and links to app location access.
- **Real SIM / Signal / Battery**: Zero fabricated signal bars, `"3G"` badges, battery levels, or carrier names — displays only live hardware/radio state (including Flight mode, No SIM, and real STK presence).
- **12h / 24h Clock & Alarms**: **Settings → Date and time → Time format** switches between `24-hour` and `12-hour`. Alarms use a clean numeric `HH:MM` / `hh:mm` picker with `AM`/`PM` toggle. Alarm clock lives in the Main Menu (not duplicated in Organiser).
- **Calendar**: Month grid with red Sundays, month navigation arrows, and **Options → Jump to date** (`DD/MM/YYYY`).
- **File Manager**: Powered by C++20 `NokiaFileManagerService` with selectable **Phone memory** / **SD card** root storage index, **Apps & games** view (no raw `.jar` jargon), real custom folder CRUD (create, rename, delete, copy, cut, paste, duplicate, move-to-folder, details, find, sort), live removable SD card detection, and OS-level 32 MB `.jar` validation.
- **Keypad & Device Details**: Full physical keypad mapping including `SOFT_LEFT`, `SOFT_RIGHT`, `OK`, `CALL`, `*`, `#`, and `0–9` across both the host bridge and Linux `evdev` HAL. **Settings → Device details** scrolls smoothly with D-pad Up/Down keys.
- **My Shortcuts**: Opens a full selectable list picker with `✓` next to the active shortcut.

---

## Native Nokia OS Share API

All sharing inside Nokia OS (S40) (browser links & selected text, files/photos/videos, contacts, call log numbers, messages, and text editors) routes through a single **native bottom-up Share Sheet** via `NokiaShare` (`com.example.platform.NokiaShare`) — without launching Android's share sheet.

### Native Share Destinations
- **Message** (`SMS` / `MMS` with real file attachment when sharing a file)
- **Send to contact** (opens an in-sheet contact picker and pre-fills that contact's number + payload in compose)
- **E-mail** (opens Mail compose with subject, body, and attachment)
- **Save to Notes** (writes directly into Nokia Notes)
- **Copy** (copies link/text via `NokiaClipboard`)
- **Bluetooth** (opens Bluetooth transfer manager)

### Calling the Share API from OS Screens / Apps

```kotlin
// 1. Share plain text (opens native Share Sheet)
NokiaShare.shareText("Hello from Nokia OS", title = "Share message")

// 2. Share a safe HTTP/HTTPS URL
NokiaShare.shareUrl("https://example.com", title = "Example")

// 3. Share a file, photo, video, or document
NokiaShare.shareFile(
    filePath = "/path/to/photo.jpg",
    fileName = "photo.jpg",
    mimeType = "image/jpeg",
    fileSizeKb = 128,
    title = "photo.jpg"
)

// 4. Custom ShareRequest payload
NokiaShare.share(
    ShareRequest(title = "Contact", text = "Asha: 9811002233")
)
```

For headless tests or future Linux/keypad builds, register a custom backend with `NokiaShare.setProvider(...)` or `NokiaShare.installNokiaOsProvider { request -> ... }`.

---

## Universal Clipboard, Text Selection, Pointer, Gmail & Accessibility

- **Universal Clipboard & Share**: Host `ClipboardManager` / share provider plus a desktop-agnostic Embedded Linux pluggable provider backend (`hal/nokia_platform_services.h`, `platform/linux/nokia_platform_services_linux.c`).
- **Grapheme-Safe Text Editor**: Full caret navigation, multiline selection, Hindi/Devanagari conjunct & ZWJ emoji safety, and Undo/Redo.
- **Browser D-Pad Pointer & Dynamic Cursors**: Separated `PAGE_SCROLL`, `POINTER`, `TEXT_CARET`, and `TEXT_SELECTION` modes with adjustable speed, dynamic contextual cursors (clean Arrow, Hand pointer on links/buttons, I-beam on `<input>`/`<textarea>` where **OK** opens keypad/T9 input cleanly, and loading spinner), plus direct **`.jar` / `.jad` package download & install**.
- **Fullscreen Gmail WebApp**: Integrated into the Nokia OS **Mail** app via C++20 `NokiaMailService` — launches headerless without browser chrome, shares live Google cookies/sessions with Web Browser, and supports `mail.google.com` / `accounts.google.com`.
- **Accessibility Settings**: High-contrast focus/selection, pointer speed, text size, long-press & key-repeat timing, announcements, and optional non-blocking TTS.

See [docs/ARCHITECTURE_INTERACTION.md](docs/ARCHITECTURE_INTERACTION.md) for architecture details and portability status.

---

## Media, Torch, Gallery & Camera HAL

- **APK Host Environment vs Pure OS Core**: All portable OS logic and hardware contracts live in pure **C17 / C++20** under `app/src/main/cpp/` (`hal/nokia_hal.h`, `core/NokiaOsCore.*`, `core/NokiaCameraService.*`, `core/NokiaFileManagerService.*`, `core/NokiaMailService.*`, `core/NokiaTelephonyService.*`, `core/NokiaPermissionService.*`, `core/NokiaJvmCore.*`, `core/NokiaJvmInterpreter.*`, `platform/linux/`). Android host playback & capture (`MediaPlayer`, `TextureView`, `CameraX`, `MediaMetadataRetriever`, `CameraManager` torch) live separately in the Kotlin APK layer.
- **C17 HAL Interfaces**:
  - `NokiaHalTorchOps` (`set_torch`, `is_torch_on`): Standby long-press **Up** (`DPAD_UP`) toggles flashlight cleanly through C++20 `NokiaOsCore::handleStandbyKey`.
  - `NokiaHalMediaOps` (Audio/Video Player: `open`, `play`, `pause`, `stop`, `seek_ms`, `set_volume`, `set_muted`, `get_state`, `get_position_ms`, `get_duration_ms`, `extract_thumbnail`).
  - `NokiaHalCameraOps` (`is_available`, `open`, `close`, `capture_photo`, `start_recording`, `stop_recording`, `set_zoom`, `switch_lens`, `set_mode`, `set_filter`, `set_white_balance`, `set_night_mode`, `set_flash`): Driven by C++20 `NokiaCameraService` with keypad shortcuts (**`OK`** Capture/Record, **`▲▼`** Zoom, **`0`** Lens, **`1`** Night mode, **`2`** Filter, **`3`** Timer, **`4`** Grid, **`*`** Photo/Video, **`#`** Flash). `platform/linux/` probes `/dev/video0` for V4L2 presence.
- **Gallery Zoom & Video Thumbnails**: Gallery displays extracted video frame thumbnails with direct click-to-play; photo viewer supports **`1`** / **`3`** Zoom Out / In and **`D-pad`** panning when zoomed.
- **Real Video Player**: Opens directly from Gallery grid, Gallery folders, or Files. Controls: **OK** Play/Pause, **◄►** ±5s seek, **▲▼** Volume, **`*`** Mute, **`#`** Restart, **Options** Next/Prev video, Share, Details, Delete.
- **Real Music Player**: Plays real `.mp3`/`.wav`/`.m4a`/`.ogg`/`.aac`/`.flac`/`.amr`/`.mid` files with live progress/duration, Repeat/Shuffle auto-advance, and real Standby track name. Controls: **OK** Play/Pause/Resume, **◄►** Prev/Next track, **▲▼** Volume, **4/6** ±5s seek, **`*`** Repeat, **`#`** Shuffle.

---

## Building & Testing

```bash
./gradlew assembleDebug
./gradlew :app:testDebugUnitTest
```

A GitHub Actions workflow is configured in `.github/workflows/build.yml` to build and upload the debug APK artifact automatically.
