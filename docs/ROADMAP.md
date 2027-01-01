# Nokia S40 OS — Roadmap

Concrete remaining milestones for the Linux HAL, external Chromium backends, and future schema upgrades.

## Remaining

1. **Embedded Linux Telephony, Audio, Video & Camera Drivers (`nokia_hal_linux.c`)**:
   - Expand `nokia_hal_linux.c` beyond ModemManager IMEI querying (`linux_tel_get_imei` via `mmcli`) to full oFono/ModemManager SIM status polling, carrier/signal telemetry, voice calling, and SMS transport.
   - Implement real ALSA/PipeWire PCM playback & beep synthesis (`linux_audio_beep` / `stop`), FFmpeg thumbnail & video decoding (`linux_media_thumb`, `linux_media_open/play/pause/seek`), V4L2 photo/video capture encoding, and optional DRM/KMS+GBM display presentation.
   - Exercise runtime `dbus`, BlueZ (`bluetoothd` / `bt-obex`), and `NetworkManager` (`nmcli`) / `wpa_supplicant` daemons on target Linux boards.
2. **Linux Runner Full Hardware Dispatch (`nokia_linux_main.cpp`)**:
   - Wire `NokiaOsRuntime` hardware callbacks (camera preview, video frame blitting, SMTP socket transport) on Linux kernel targets so interactive Linux parity matches Android HAL.
3. **External Prebuilt Chromium / CEF Binary (`libnokia_chromium_content.so`)**:
   - Compile `nokia_cef_wrapper.cpp` against an external prebuilt CEF distribution (`-DNOKIA_CEF_ROOT=/path/to/cef`) and verify live webpage rendering, manual `.jar`/`.jad` downloads, and DRM/Wayland surface presentation.
4. **Future Database Schema Evolutions (`NokiaDatabase::migrateSchemaUnlocked`)**:
   - Add ordered, additive `ALTER TABLE` steps for `v2+` schema bumps inside the existing `BEGIN IMMEDIATE` / `COMMIT` transaction block without ever dropping tables or losing user records.
5. **Physical Device Hardware QA**:
   - Validate live Dual SIM calling, cellular WEA alerts (CH 4370–4380), real modem `*#06#` IMEI reading on pre-Android-10 / privileged ROMs and Linux modems, physical Bluetooth RF pairing/OBEX, WLAN scanning & AP hotspot tethering, microphone recording quality, and TalkBack/TTS on real hardware.
