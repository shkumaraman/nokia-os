package com.example.sdk

/**
 * Nokia Adaptive App & Game SDK Contract.
 * Defines scaling modes, density-independent display profiles, and viewport descriptors
 * shared between the C++ Nokia OS Core compositor and Kotlin/J2ME apps.
 */
enum class NokiaScaleMode(val nativeId: Int, val id: String, val label: String) {
    ADAPTIVE(0, "adaptive", "Adaptive (Auto)"),
    ASPECT_FIT(1, "aspect_fit", "Aspect Fit"),
    INTEGER(2, "integer", "Integer Pixel"),
    STRETCH(3, "stretch", "Stretch Fill");

    companion object {
        fun fromId(id: String): NokiaScaleMode =
            entries.firstOrNull { it.id == id } ?: ADAPTIVE

        fun next(cur: NokiaScaleMode): NokiaScaleMode =
            entries[(entries.indexOf(cur) + 1) % entries.size]
    }
}

enum class NokiaDisplayProfile(
    val id: String,
    val label: String,
    val baseW: Int,
    val baseH: Int
) {
    AUTO_NATIVE("auto", "Auto (Native)", 0, 0),
    CLASSIC_128("128x160", "128×160 Classic", 128, 160),
    QVGA_240("240x320", "240×320 QVGA", 240, 320),
    HD_512("512x640", "512×640 HD", 512, 640);

    companion object {
        fun fromId(id: String): NokiaDisplayProfile =
            entries.firstOrNull { it.id == id } ?: AUTO_NATIVE

        fun next(cur: NokiaDisplayProfile): NokiaDisplayProfile =
            entries[(entries.indexOf(cur) + 1) % entries.size]
    }
}

data class AdaptiveViewport(
    val physicalW: Int = 512,
    val physicalH: Int = 640,
    val logicalW: Int = 128,
    val logicalH: Int = 160,
    val vpX: Int = 0,
    val vpY: Int = 0,
    val vpW: Int = 512,
    val vpH: Int = 640,
    val scalePercent: Int = 400,
    val dpi: Int = 240,
    val mode: NokiaScaleMode = NokiaScaleMode.ADAPTIVE
) {
    val densityFactor: Float get() = (dpi / 160f).coerceAtLeast(1f)

    /**
     * Converts density-independent SDK dp units into physical viewport pixels.
     */
    fun dpToViewportPx(dp: Float): Float = dp * (vpW / logicalW.coerceAtLeast(1).toFloat())

    /**
     * Computes adaptive Snake grid dimensions from the OS-resolved viewport.
     * In legacy AspectFit/Integer modes, keeps classic 16x14; in Adaptive mode, scales gently with logical size.
     */
    fun snakeGridSize(): Pair<Int, Int> {
        if (mode != NokiaScaleMode.ADAPTIVE) return 16 to 14
        val cols = (logicalW / 12).coerceIn(14, 24)
        val rows = (logicalH / 12).coerceIn(12, 22)
        return cols to rows
    }

    /**
     * Computes adaptive Space Impact grid dimensions from the OS-resolved viewport.
     */
    fun spaceGridSize(): Pair<Int, Int> {
        if (mode != NokiaScaleMode.ADAPTIVE) return 17 to 9
        val cols = (logicalW / 11).coerceIn(15, 26)
        val rows = (logicalH / 18).coerceIn(8, 16)
        return cols to rows
    }
}

/**
 * SDK manifest every modern Nokia app or adapted J2ME game provides to the OS compositor.
 */
data class NokiaAppViewportManifest(
    val appId: String,
    val minLogicalW: Int = 128,
    val minLogicalH: Int = 160,
    val supportsAdaptiveLayout: Boolean = true
)

/**
 * Lifecycle callback interface for apps/games written against the Nokia App SDK.
 */
interface NokiaViewportObserver {
    fun onViewportChanged(viewport: AdaptiveViewport)
}
