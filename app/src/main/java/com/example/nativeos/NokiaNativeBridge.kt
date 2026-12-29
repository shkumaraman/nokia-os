package com.example.nativeos

import android.graphics.Bitmap
import com.example.model.S40Key
import com.example.sdk.AdaptiveViewport
import com.example.sdk.NokiaScaleMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Kotlin <-> C++ JNI Integration Layer.
 * Delegates OS viewport math, HAL key queue, torch/haptic HAL, and native framebuffer rendering to
 * libnokia_os.so (C++20 NokiaOsCore + C17 HAL), with identical JVM fallback for Robolectric unit tests.
 */
object NokiaNativeBridge {

    private var nativeLoaded: Boolean = false

    init {
        nativeLoaded = try {
            System.loadLibrary("nokia_os")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    private val _viewportState = MutableStateFlow(AdaptiveViewport())
    val viewportState: StateFlow<AdaptiveViewport> = _viewportState.asStateFlow()

    val isNativeActive: Boolean get() = nativeLoaded

    private external fun nativeInit(physW: Int, physH: Int, dpi: Int): IntArray
    private external fun nativeSetPhysicalDisplay(physW: Int, physH: Int, dpi: Int): IntArray
    private external fun nativeResolveViewport(targetW: Int, targetH: Int, scaleMode: Int): IntArray
    private external fun nativePushKey(keyCode: Int, pressed: Boolean)
    private external fun nativePollKey(): IntArray?
    private external fun nativeRenderBitmap(bitmap: Bitmap, targetW: Int, targetH: Int, scaleMode: Int, tick: Int): Boolean
    private external fun nativeGetTelemetry(): String
    private external fun nativeBeginBoot(requestedMode: Int): Int
    private external fun nativeMarkBootHealthy()
    private external fun nativeRecordCrashMarker()
    private external fun nativeShutdownCleanly()
    private external fun nativeBootFailureCount(): Int
    private external fun nativeSetTorch(enabled: Boolean)
    private external fun nativeIsTorchOn(): Boolean
    private external fun nativeVibrate(durationMs: Int)
    private external fun nativeClipboardCopy(text: String, isSensitive: Boolean): Int
    private external fun nativeClipboardRead(): String
    private external fun nativeClipboardClear()
    private external fun nativeCountGraphemes(text: String): Int
    private external fun nativeUpdateA11yConfig(
        highContrastFocus: Boolean,
        highContrastSelection: Boolean,
        pointerSpeed: Float,
        textScale: Float,
        longPressMs: Int,
        keyRepeatMs: Int,
        announcements: Boolean,
        ttsEnabled: Boolean
    )

    private var jvmPhysW: Int = 512
    private var jvmPhysH: Int = 640
    private var jvmDpi: Int = 240
    private var jvmBootFailureCount: Int = 0
    private var jvmTorchOn: Boolean = false

    fun beginBoot(requestedMode: Int): Int {
        return if (nativeLoaded) nativeBeginBoot(requestedMode) else requestedMode
    }

    fun markBootHealthy() {
        jvmBootFailureCount = 0
        if (nativeLoaded) nativeMarkBootHealthy()
    }

    fun recordCrashMarker() {
        jvmBootFailureCount += 1
        if (nativeLoaded) nativeRecordCrashMarker()
    }

    fun shutdownCleanly() {
        jvmBootFailureCount = 0
        if (nativeLoaded) nativeShutdownCleanly()
    }

    fun bootFailureCount(): Int {
        return if (nativeLoaded) nativeBootFailureCount() else jvmBootFailureCount
    }

    fun setTorch(enabled: Boolean) {
        jvmTorchOn = enabled
        if (nativeLoaded) nativeSetTorch(enabled)
    }

    fun isTorchOn(): Boolean {
        return if (nativeLoaded) nativeIsTorchOn() else jvmTorchOn
    }

    fun vibrate(durationMs: Int) {
        if (nativeLoaded && durationMs > 0) nativeVibrate(durationMs)
    }

    fun nativeCopyToCore(text: String, isSensitive: Boolean = false): Int {
        return if (nativeLoaded) nativeClipboardCopy(text, isSensitive) else 0
    }

    fun nativeReadFromCore(): String {
        return if (nativeLoaded) nativeClipboardRead() else ""
    }

    fun nativeClearCoreClipboard() {
        if (nativeLoaded) nativeClipboardClear()
    }

    fun nativeGraphemeCount(text: String): Int {
        return if (nativeLoaded) {
            nativeCountGraphemes(text)
        } else {
            com.example.texteditor.NokiaTextEditor.countGraphemes(text)
        }
    }

    fun syncAccessibilityConfig(cfg: com.example.accessibility.AccessibilityConfig) {
        if (nativeLoaded) {
            nativeUpdateA11yConfig(
                highContrastFocus = cfg.highContrastFocus,
                highContrastSelection = cfg.selectionHighlightHighContrast,
                pointerSpeed = cfg.pointerSpeed,
                textScale = cfg.textScale,
                longPressMs = cfg.longPressMs.toInt(),
                keyRepeatMs = cfg.keyRepeatMs.toInt(),
                announcements = cfg.announcementsEnabled,
                ttsEnabled = cfg.ttsEnabled
            )
        }
    }

    fun initialize(physW: Int = 512, physH: Int = 640, dpi: Int = 240): AdaptiveViewport {
        jvmPhysW = physW.coerceAtLeast(1)
        jvmPhysH = physH.coerceAtLeast(1)
        jvmDpi = dpi.coerceAtLeast(120)
        val vp = if (nativeLoaded) {
            unpackMetrics(nativeInit(jvmPhysW, jvmPhysH, jvmDpi))
        } else {
            computeJvmFallback(jvmPhysW, jvmPhysH, jvmDpi, 128, 160, NokiaScaleMode.ADAPTIVE)
        }
        _viewportState.value = vp
        return vp
    }

    fun updatePhysicalDisplay(physW: Int, physH: Int, dpi: Int): AdaptiveViewport {
        if (physW <= 0 || physH <= 0) return _viewportState.value
        jvmPhysW = physW
        jvmPhysH = physH
        jvmDpi = dpi.coerceAtLeast(120)
        val vp = if (nativeLoaded) {
            unpackMetrics(nativeSetPhysicalDisplay(physW, physH, jvmDpi))
        } else {
            val cur = _viewportState.value
            computeJvmFallback(physW, physH, jvmDpi, cur.logicalW, cur.logicalH, cur.mode)
        }
        _viewportState.value = vp
        return vp
    }

    fun resolveViewport(targetW: Int, targetH: Int, mode: NokiaScaleMode): AdaptiveViewport {
        val tw = targetW.coerceAtLeast(64)
        val th = targetH.coerceAtLeast(64)
        val vp = if (nativeLoaded) {
            unpackMetrics(nativeResolveViewport(tw, th, mode.nativeId))
        } else {
            computeJvmFallback(jvmPhysW, jvmPhysH, jvmDpi, tw, th, mode)
        }
        _viewportState.value = vp
        return vp
    }

    fun pushKey(key: S40Key, pressed: Boolean = true) {
        val code = mapKeyCode(key)
        if (nativeLoaded && code != 0) {
            nativePushKey(code, pressed)
        }
    }

    fun renderNativeFrame(
        bitmap: Bitmap,
        targetW: Int,
        targetH: Int,
        mode: NokiaScaleMode,
        tick: Int
    ): Boolean {
        if (!nativeLoaded) return false
        return nativeRenderBitmap(bitmap, targetW.coerceAtLeast(64), targetH.coerceAtLeast(64), mode.nativeId, tick)
    }

    fun getTelemetry(): String {
        return if (nativeLoaded) {
            nativeGetTelemetry()
        } else {
            val vp = _viewportState.value
            "NokiaOS Core JVM Fallback (C++/C ABI Ready) | Phys: ${vp.physicalW}x${vp.physicalH} @ ${vp.dpi}dpi | Logical: ${vp.logicalW}x${vp.logicalH} (${vp.scalePercent}%)"
        }
    }

    private fun mapKeyCode(key: S40Key): Int = when (key) {
        S40Key.DPAD_UP -> 1
        S40Key.DPAD_DOWN -> 2
        S40Key.DPAD_LEFT -> 3
        S40Key.DPAD_RIGHT -> 4
        S40Key.SELECT -> 5
        S40Key.SOFT_LEFT -> 6
        S40Key.SOFT_RIGHT -> 7
        S40Key.CALL -> 8
        S40Key.END_POWER -> 9
        S40Key.NUM_0 -> 10
        S40Key.NUM_1 -> 11
        S40Key.NUM_2 -> 12
        S40Key.NUM_3 -> 13
        S40Key.NUM_4 -> 14
        S40Key.NUM_5 -> 15
        S40Key.NUM_6 -> 16
        S40Key.NUM_7 -> 17
        S40Key.NUM_8 -> 18
        S40Key.NUM_9 -> 19
        S40Key.STAR -> 20
        S40Key.HASH -> 21
    }

    private fun unpackMetrics(arr: IntArray): AdaptiveViewport {
        if (arr.size < 11) return AdaptiveViewport()
        val mode = NokiaScaleMode.entries.firstOrNull { it.nativeId == arr[10] } ?: NokiaScaleMode.ADAPTIVE
        return AdaptiveViewport(
            physicalW = arr[0],
            physicalH = arr[1],
            logicalW = arr[2],
            logicalH = arr[3],
            vpX = arr[4],
            vpY = arr[5],
            vpW = arr[6],
            vpH = arr[7],
            scalePercent = arr[8],
            dpi = arr[9],
            mode = mode
        )
    }

    // Exact parity mirror of nokia_hal_compute_viewport() in nokia_hal_common.c for host JVM tests
    internal fun computeJvmFallback(
        physW: Int,
        physH: Int,
        dpi: Int,
        targetW: Int,
        targetH: Int,
        mode: NokiaScaleMode
    ): AdaptiveViewport {
        val pw = physW.coerceAtLeast(1)
        val ph = physH.coerceAtLeast(1)
        val tw = targetW.coerceAtLeast(1)
        val th = targetH.coerceAtLeast(1)
        val d = dpi.coerceAtLeast(120)

        if (mode == NokiaScaleMode.ADAPTIVE) {
            val density = (d / 160f).coerceAtLeast(1f)
            var lw = (pw / density).roundToInt()
            var lh = (ph / density).roundToInt()
            if (lw < tw) {
                val k = tw.toFloat() / max(1, lw).toFloat()
                lw = tw
                lh = (lh * k).roundToInt()
            }
            if (lh < th) {
                val k = th.toFloat() / max(1, lh).toFloat()
                lh = th
                lw = (lw * k).roundToInt()
            }
            return AdaptiveViewport(
                physicalW = pw,
                physicalH = ph,
                logicalW = lw,
                logicalH = lh,
                vpX = 0,
                vpY = 0,
                vpW = pw,
                vpH = ph,
                scalePercent = ((pw * 100f) / lw).roundToInt(),
                dpi = d,
                mode = mode
            )
        }

        if (mode == NokiaScaleMode.INTEGER) {
            val mult = min(pw / tw, ph / th)
            if (mult >= 1) {
                val vw = tw * mult
                val vh = th * mult
                return AdaptiveViewport(
                    physicalW = pw,
                    physicalH = ph,
                    logicalW = tw,
                    logicalH = th,
                    vpX = (pw - vw) / 2,
                    vpY = (ph - vh) / 2,
                    vpW = vw,
                    vpH = vh,
                    scalePercent = mult * 100,
                    dpi = d,
                    mode = mode
                )
            }
        }

        if (mode == NokiaScaleMode.STRETCH) {
            return AdaptiveViewport(
                physicalW = pw,
                physicalH = ph,
                logicalW = tw,
                logicalH = th,
                vpX = 0,
                vpY = 0,
                vpW = pw,
                vpH = ph,
                scalePercent = ((pw * 100f) / tw).roundToInt(),
                dpi = d,
                mode = mode
            )
        }

        val s = min(pw.toFloat() / tw.toFloat(), ph.toFloat() / th.toFloat())
        val vw = (tw * s).roundToInt().coerceIn(1, pw)
        val vh = (th * s).roundToInt().coerceIn(1, ph)
        return AdaptiveViewport(
            physicalW = pw,
            physicalH = ph,
            logicalW = tw,
            logicalH = th,
            vpX = (pw - vw) / 2,
            vpY = (ph - vh) / 2,
            vpW = vw,
            vpH = vh,
            scalePercent = (s * 100f).roundToInt(),
            dpi = d,
            mode = NokiaScaleMode.ASPECT_FIT
        )
    }
}
