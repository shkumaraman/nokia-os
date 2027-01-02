package com.example.nativeos

import android.content.res.AssetManager
import android.graphics.Bitmap
import com.example.model.NokiaKey

/**
 * Pure thin-host JNI bridge to `libnokia_os.so`.
 * Contains zero UI screens, zero routing, zero SQLite/database logic, and zero OS state.
 */
object NokiaNativeBridge {

    const val SURFACE_NONE = 0
    const val SURFACE_CAMERA_STILL = 1
    const val SURFACE_CAMERA_VIDEO = 2
    const val SURFACE_VIDEO_PLAYER = 3
    const val SURFACE_BROWSER_WEBVIEW = 4
    const val SURFACE_BOOT_VIDEO = 5

    const val HOST_ACT_NONE = 0
    const val HOST_ACT_PICK_FILE = 1
    const val HOST_ACT_SEND_SMTP_MAIL = 2
    const val HOST_ACT_OPEN_BT_SETTINGS = 3
    const val HOST_ACT_OPEN_WIFI_SETTINGS = 4
    const val HOST_ACT_REQUEST_PERMISSION = 5
    const val HOST_ACT_PLAY_RINGTONE = 6
    const val HOST_ACT_STOP_RINGTONE = 7
    const val HOST_ACT_BROWSER_CMD = 8
    const val HOST_ACT_SEND_USSD = 9
    const val HOST_ACT_SEND_MMS = 10
    const val HOST_ACT_SYNC_IMAP = 11
    const val HOST_ACT_CHECK_UPDATE = 12
    const val HOST_ACT_FETCH_RADIO_DIR = 13
    const val HOST_ACT_PLAY_KEY_TONE = 14
    const val HOST_ACT_HAS_BOOT_VIDEO = 15

    const val USB_MODE_NONE = 0
    const val USB_MODE_CHARGE_ONLY = 1
    const val USB_MODE_MASS_STORAGE = 2
    const val USB_MODE_PTP = 3

    const val SIM_ABSENT = 0
    const val SIM_READY = 1
    const val SIM_PIN_LOCKED = 2
    const val SIM_PUK_LOCKED = 3

    const val MEDIA_IDLE = 0
    const val MEDIA_PLAYING = 1
    const val MEDIA_PAUSED = 2
    const val MEDIA_STOPPED = 3
    const val MEDIA_ERROR = 4

    const val MEDIA_KIND_AUDIO = 1
    const val MEDIA_KIND_VIDEO = 2

    const val CLIP_OK = 0
    const val CLIP_EMPTY = 1
    const val CLIP_DENIED = 2
    const val CLIP_TOO_LARGE = 3
    const val CLIP_UNSUPPORTED = 4

    const val SHARE_OK = 0
    const val SHARE_EMPTY = 1
    const val SHARE_INVALID_URL = 2
    const val SHARE_UNSUPPORTED = 3
    const val SHARE_ERROR = 4

    const val A11Y_OK = 0
    const val A11Y_UNSUPPORTED = 3
    const val A11Y_ERROR = 4

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("nokia_os")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    // --- Core Thin Host Entrypoints (nokia_host_jni.cpp + nokia_jni_bridge.cpp) ---
    external fun nativeInitFonts(assetManager: AssetManager): Int
    external fun nativeOsRegisterHostAdapter(adapter: Any?)
    external fun nativeOsSetDatabasePath(dbPath: String): Boolean
    external fun nativeOsSetStorageRoots(phoneRoot: String, sdRoot: String, sdMounted: Boolean)
    external fun nativeOsInitialize(physW: Int, physH: Int, dpi: Int)
    external fun nativeOsOnKey(
        keyCode: Int,
        isLongPress: Boolean,
        repeatCount: Int,
        isRelease: Boolean,
        nowMs: Long
    )
    external fun nativeOsTick(nowMs: Long)
    external fun nativeOsRenderFramebuffer(bitmap: Bitmap): Boolean
    external fun nativeOsSubmitPickedFile(path: String, name: String, mime: String, sizeKb: Int)
    external fun nativeOsUpdateHostSurfaceStatus(mediaState: Int, posMs: Long, durMs: Long, error: String)
    external fun nativeOsBrowserNavigationEvent(url: String, title: String, progressPct: Int)
    external fun nativeOsGetActiveSurfaceMode(): Int
    external fun nativeOsGetActiveSurfaceArg(): String
    external fun nativeOsIsKeypadLocked(): Boolean
    external fun nativeOsIsTorchOn(): Boolean
    external fun nativeOsGetSmtpConfig(): Array<String>

    // --- HAL Telemetry Pushers (nokia_jni_bridge.cpp + nokia_host_jni.cpp) ---
    external fun nativeHalSetDataDir(path: String)
    external fun nativeHalSetPowerState(batteryPercent: Int, charging: Boolean)
    external fun nativeHalSetUsbState(connected: Boolean, dataCable: Boolean, usbMode: Int)
    external fun nativeHalSetHeadsetPlugged(plugged: Boolean)
    external fun nativeHalUpdateSimInfo(
        slot: Int,
        status: Int,
        carrier: String,
        signalBars: Int,
        simCount: Int
    )
    external fun nativeHalSetMailSmtpConfigured(configured: Boolean)
    external fun nativeHalUpdateBtState(
        enabled: Boolean,
        scanning: Boolean,
        adapterName: String,
        addresses: Array<String>,
        names: Array<String>,
        rssis: IntArray,
        devClasses: IntArray,
        pairedFlags: BooleanArray,
        connectedFlags: BooleanArray
    )
    external fun nativeHalUpdateWifiState(
        enabled: Boolean,
        scanning: Boolean,
        connectedSsid: String,
        ssids: Array<String>,
        bssids: Array<String>,
        rssis: IntArray,
        freqMhzs: IntArray,
        securities: IntArray,
        savedFlags: BooleanArray,
        connectedFlags: BooleanArray
    )
    external fun nativeHalUpdateHotspotState(active: Boolean, clients: Int, ip: String, ssid: String)

    // --- Safe Kotlin Wrappers ---
    fun initFonts(assetManager: AssetManager): Int =
        if (isNativeLoaded) runCatching { nativeInitFonts(assetManager) }.getOrDefault(0) else 0

    fun registerHostAdapter(adapter: Any?) {
        if (isNativeLoaded) runCatching { nativeOsRegisterHostAdapter(adapter) }
    }

    fun setDatabasePath(dbPath: String): Boolean =
        isNativeLoaded && runCatching { nativeOsSetDatabasePath(dbPath) }.getOrDefault(false)

    fun setStorageRoots(phoneRoot: String, sdRoot: String, sdMounted: Boolean) {
        if (isNativeLoaded) runCatching { nativeOsSetStorageRoots(phoneRoot, sdRoot, sdMounted) }
    }

    fun initialize(physW: Int, physH: Int, dpi: Int) {
        if (isNativeLoaded) runCatching { nativeOsInitialize(physW, physH, dpi) }
    }

    fun onKey(
        key: NokiaKey,
        isLongPress: Boolean = false,
        repeatCount: Int = 0,
        isRelease: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ) {
        if (isNativeLoaded) {
            runCatching { nativeOsOnKey(key.nativeCode, isLongPress, repeatCount, isRelease, nowMs) }
        }
    }

    fun tick(nowMs: Long = System.currentTimeMillis()) {
        if (isNativeLoaded) runCatching { nativeOsTick(nowMs) }
    }

    fun renderFramebuffer(bitmap: Bitmap): Boolean =
        isNativeLoaded && runCatching { nativeOsRenderFramebuffer(bitmap) }.getOrDefault(false)

    fun submitPickedFile(path: String, name: String, mime: String, sizeKb: Int) {
        if (isNativeLoaded) runCatching { nativeOsSubmitPickedFile(path, name, mime, sizeKb) }
    }

    fun updateHostSurfaceStatus(mediaState: Int, posMs: Long, durMs: Long, error: String = "") {
        if (isNativeLoaded) runCatching { nativeOsUpdateHostSurfaceStatus(mediaState, posMs, durMs, error) }
    }

    fun browserNavigationEvent(url: String, title: String, progressPct: Int) {
        if (isNativeLoaded) runCatching { nativeOsBrowserNavigationEvent(url, title, progressPct) }
    }

    fun activeSurfaceMode(): Int =
        if (isNativeLoaded) runCatching { nativeOsGetActiveSurfaceMode() }.getOrDefault(SURFACE_NONE) else SURFACE_NONE

    fun activeSurfaceArg(): String =
        if (isNativeLoaded) runCatching { nativeOsGetActiveSurfaceArg() }.getOrDefault("") else ""

    fun isKeypadLocked(): Boolean =
        isNativeLoaded && runCatching { nativeOsIsKeypadLocked() }.getOrDefault(false)

    fun isTorchOn(): Boolean =
        isNativeLoaded && runCatching { nativeOsIsTorchOn() }.getOrDefault(false)
}
