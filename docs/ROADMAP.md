# Nokia OS — Roadmap

Only remaining external SDK, board-driver, and physical-device milestones are listed here. For completed features and architecture details, see [README.md](../README.md) and [ARCHITECTURE_INTERACTION.md](ARCHITECTURE_INTERACTION.md).

## Remaining

1. **External Prebuilt Chromium / CEF Binary Compilation & Live Hardware Verification (`libnokia_chromium_content.so`)**:
   - All in-repo C17/C++20 `IBrowserHostObserver` callbacks (`NokiaChromiumHostCallbacksV1`), Android JNI dispatcher, `CR` viewport parity, scroll/activate/tab commands, and unified mobile Chrome User-Agent are implemented; remaining work requires compiling `nokia_cef_wrapper.cpp` against an external prebuilt CEF binary (`-DNOKIA_CEF_ROOT=/path/to/cef`) and verifying live webpage rendering, manual `.jar`/`.jad` downloads, and `attach_surface` DRM/Wayland presentation.
2. **Embedded Linux Full Audio, Camera Encoding & Desktop Services**:
   - Replace stub/probe hooks in `nokia_hal_linux.c` / `nokia_platform_services_linux.c` when targeting dedicated Linux boards: DRM/KMS+GBM display backend, ALSA/PipeWire PCM playback & beep synthesis, V4L2 frame/video capture encoder + FFmpeg thumbnail decoder, runtime `dbus`, BlueZ `bluetoothd` / `bt-obex`, and `NetworkManager` (`nmcli`) / `wpa_supplicant` daemons alongside `/sys/class/bluetooth/hci0` and `/sys/class/net/*/wireless`, and optional D-Bus/desktop Share & Accessibility providers.
3. **Physical Device Hardware QA**:
   - Validate live Dual SIM carrier calling, cellular WEA broadcasts (CH 4370–4380), physical Bluetooth RF pairing/A2DP/HFP/OBEX transfers, physical WLAN scanning & AP hotspot tethering, live microphone recording quality, and physical TalkBack/TTS on real handsets.
