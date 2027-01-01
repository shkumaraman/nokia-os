# Nokia S40 OS — Roadmap

Concrete remaining milestones for native in-process Linux drivers, carrier MMS, WPE WebKit Linux runtime verification, incoming SMS import, and physical hardware QA.

## Remaining

1. **In-Process Embedded Linux Drivers (`nokia_hal_linux.c`)**:
   - `nokia_hal_linux.c` and `nokia_linux_main.cpp` are wired end-to-end (`NokiaOsRuntime`, `LinuxBrowserHost`, `mmcli`, `ffmpeg`/`ffplay`/`mpv`, V4L2 `/dev/video0`, `openssl`, `curl`, `gpsd`, `xdg-open`, `espeak-ng`).
   - Replace CLI helper invocations with direct in-process `libasound`/PipeWire, `libavcodec`/`libavformat`, `libcurl`/`OpenSSL`, and `libmm-glib`/oFono D-Bus bindings where minimal rootfs or lower latency is required, plus DRM/KMS+GBM display presentation.
2. **Carrier MMS / MMSC Transport**:
   - Implement real MMS send/receive transport on Android (requires default-SMS-app role / carrier MMSC access) and Linux (requires carrier APN/MMSC configuration).
3. **Incoming SMS Body Import & WEA Metadata Forwarding**:
   - Extend `MainActivity` `SMS_RECEIVED` / `SMS_CB_RECEIVED` receivers (currently alert/vibrate + SIM telemetry refresh) with a JNI pusher to persist incoming SMS/WEA payloads inside `NokiaDatabase` when permitted.
4. **WPE WebKit Linux Runtime (`libnokia_wpe_webkit.so`)**:
   - Compile `nokia_wpe_wrapper.cpp` via `scripts/fetch_and_build_wpe_linux.sh` (or `.github/workflows/linux-test.yml` `wpe-webkit-linux` job) against `libwpewebkit-2.0-dev` and verify live webpage rendering, manual `.jar`/`.jad` downloads, and Wayland/DRM SHM surface presentation.
5. **Future Database Schema Evolutions (`NokiaDatabase::migrateSchemaUnlocked`)**:
   - Add ordered, additive `ALTER TABLE` steps for `v2+` schema bumps inside the existing `BEGIN IMMEDIATE` / `COMMIT` transaction block without ever dropping tables or losing user records.
6. **Physical Device & Linux CI QA**:
   - Run host glibc Linux CTest in `.github/workflows/linux-test.yml` (or a Linux build host) and validate live Dual SIM calling, SMS/USSD/MMI, WEA alerts, camera capture/recording, Bluetooth RF/A2DP/HFP/OBEX, Wi-Fi/hotspot, FM tuner, USB gadget mode, GPS fixes, and TalkBack/TTS on physical hardware.
