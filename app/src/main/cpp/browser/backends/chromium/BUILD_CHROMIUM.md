# Building the External Chromium Content API SDK

Nokia OS keeps Chromium's build system independent (`gn` + `ninja` via `depot_tools`).
Do **not** attempt a full Chromium link inside a <=12 GB RAM container with zero swap.

## Recommended Build Host
- Linux x86_64 host, >=32 GB RAM (64 GB recommended) + 16 GB swap, >=130 GB free SSD.
- `depot_tools` installed on `PATH`.

## 1. Android Content API Artifacts
1. Checkout Chromium (`fetch --nohooks android` -> `gclient sync`).
2. Copy `gn_configs/android_arm64.gn` (or `android_arm32.gn`) into `out/nokia_android_arm64/args.gn`.
3. Build `content_shell_apk` / custom `nokia_chromium_content` shared library target:
   - `autoninja -C out/nokia_android_arm64 libnokia_chromium_content.so content_shell_pak icudtl.dat v8_context_snapshot.bin`
4. Copy `libnokia_chromium_content.so` into `app/src/main/jniLibs/<abi>/` and `.pak`/`.dat` assets into `app/src/main/assets/chromium/`.
5. Configure CMake with `-DNOKIA_CHROMIUM_ROOT=/path/to/chromium/out` to enable `NOKIA_HAS_CHROMIUM_CONTENT=1`.

## 2. Embedded Linux (ARM64 / ARM32 / Experimental RISC-V)
1. Checkout Chromium (`fetch --nohooks linux` -> `gclient sync`).
2. Install cross-sysroots (`./build/linux/sysroot_scripts/install-sysroot.py --arch=arm64` / `arm` / `riscv64`).
3. Use `gn_configs/linux_arm64.gn` (or `linux_arm32.gn` / `linux_riscv64.gn`).
4. Build `nokia_chromium_content` + `icudtl.dat` + `content_resources.pak` and pass `-DNOKIA_CHROMIUM_ROOT=...` to `cmake -S app/src/main/cpp -B build`.

## 3. Sandboxing & Licensing Notice
- On Android, keep Chromium's `android:isolatedProcess="true"` renderer services declared when bundling `libnokia_chromium_content.so`.
- Bundle generated `credits.html` from `tools/licenses/licenses.py` for BSD/MIT/Apache/LGPL attribution.
