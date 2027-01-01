package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import com.example.data.FileItemEntity
import com.example.model.S40Wallpaper
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class EditorTextColor(val label: String, val argb: Int, val outlineArgb: Int) {
    WHITE("White", 0xFFFFFFFF.toInt(), 0xCC000000.toInt()),
    BLACK("Black", 0xFF101010.toInt(), 0xCCFFFFFF.toInt()),
    YELLOW("Yellow", 0xFFFFEB3B.toInt(), 0xCC000000.toInt()),
    CYAN("Cyan", 0xFF00E5FF.toInt(), 0xCC000000.toInt()),
    RED("Red", 0xFFFF3B30.toInt(), 0xCC000000.toInt()),
    GREEN("Green", 0xFF34C759.toInt(), 0xCC000000.toInt());

    fun next(): EditorTextColor = entries[(ordinal + 1) % entries.size]
}

enum class EditorTextPosition(val label: String) {
    TOP("Top"),
    CENTER("Center"),
    BOTTOM("Bottom");

    fun next(): EditorTextPosition = entries[(ordinal + 1) % entries.size]
}

enum class EditorFilter(val label: String) {
    NORMAL("Normal"),
    BW("B&W"),
    SEPIA("Sepia"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool");

    fun next(): EditorFilter = entries[(ordinal + 1) % entries.size]
}

enum class EditorTool(val shortLabel: String, val label: String) {
    ROTATE_LEFT("Rot L", "Rotate left 90°"),
    ROTATE_RIGHT("Rot R", "Rotate right 90°"),
    ROTATE_180("180°", "Rotate 180°"),
    FLIP_H("Flip H", "Flip horizontal"),
    FLIP_V("Flip V", "Flip vertical"),
    FILTER("Filter", "Photo filter"),
    BRIGHT("Bright", "Brightness"),
    TEXT("Text", "Add / edit text"),
    COLOR("Color", "Text color"),
    POS("Pos", "Text position"),
    SAVE("Save", "Save edited copy")
}

data class ImageEditSnapshot(
    val rotationDeg: Int,
    val flipH: Boolean,
    val flipV: Boolean,
    val filter: EditorFilter = EditorFilter.NORMAL,
    val brightness: Int = 0,
    val overlayText: String,
    val textColor: EditorTextColor,
    val textPosition: EditorTextPosition
)

data class ImageEditState(
    val fileId: Long = -1L,
    val rotationDeg: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val filter: EditorFilter = EditorFilter.NORMAL,
    val brightness: Int = 0,
    val overlayText: String = "",
    val textColor: EditorTextColor = EditorTextColor.WHITE,
    val textPosition: EditorTextPosition = EditorTextPosition.BOTTOM,
    val activeToolIndex: Int = 0,
    val isSaving: Boolean = false,
    val undoStack: List<ImageEditSnapshot> = emptyList()
) {
    val hasChanges: Boolean
        get() = rotationDeg != 0 || flipH || flipV || filter != EditorFilter.NORMAL || brightness != 0 || overlayText.isNotBlank()

    fun snapshot(): ImageEditSnapshot = ImageEditSnapshot(
        rotationDeg = rotationDeg,
        flipH = flipH,
        flipV = flipV,
        filter = filter,
        brightness = brightness,
        overlayText = overlayText,
        textColor = textColor,
        textPosition = textPosition
    )
}

object NokiaImageEditor {

    private const val MAX_UNDO_DEPTH = 15

    private fun pushUndo(state: ImageEditState): List<ImageEditSnapshot> {
        val next = state.undoStack + state.snapshot()
        return if (next.size > MAX_UNDO_DEPTH) next.takeLast(MAX_UNDO_DEPTH) else next
    }

    fun rotateBy(state: ImageEditState, deltaDeg: Int): ImageEditState {
        val normalized = (((state.rotationDeg + deltaDeg) % 360) + 360) % 360
        return state.copy(
            rotationDeg = normalized,
            undoStack = pushUndo(state)
        )
    }

    fun rotateLeft(state: ImageEditState): ImageEditState = rotateBy(state, -90)

    fun rotateRight(state: ImageEditState): ImageEditState = rotateBy(state, 90)

    fun rotate180(state: ImageEditState): ImageEditState = rotateBy(state, 180)

    fun resetRotation(state: ImageEditState): ImageEditState {
        if (state.rotationDeg == 0) return state
        return state.copy(
            rotationDeg = 0,
            undoStack = pushUndo(state)
        )
    }

    fun toggleFlipH(state: ImageEditState): ImageEditState = state.copy(
        flipH = !state.flipH,
        undoStack = pushUndo(state)
    )

    fun toggleFlipV(state: ImageEditState): ImageEditState = state.copy(
        flipV = !state.flipV,
        undoStack = pushUndo(state)
    )

    fun cycleFilter(state: ImageEditState): ImageEditState = state.copy(
        filter = state.filter.next(),
        undoStack = pushUndo(state)
    )

    fun setFilter(state: ImageEditState, filter: EditorFilter): ImageEditState {
        if (state.filter == filter) return state
        return state.copy(
            filter = filter,
            undoStack = pushUndo(state)
        )
    }

    fun cycleBrightness(state: ImageEditState): ImageEditState {
        val next = when (state.brightness) {
            0 -> 20
            20 -> 40
            40 -> -40
            -40 -> -20
            else -> 0
        }
        return state.copy(
            brightness = next,
            undoStack = pushUndo(state)
        )
    }

    fun adjustBrightness(state: ImageEditState, delta: Int): ImageEditState {
        val clamped = (state.brightness + delta).coerceIn(-40, 40)
        if (clamped == state.brightness) return state
        return state.copy(
            brightness = clamped,
            undoStack = pushUndo(state)
        )
    }

    fun setOverlayText(state: ImageEditState, text: String): ImageEditState {
        val cleaned = text.trim().take(80)
        if (cleaned == state.overlayText) return state
        return state.copy(
            overlayText = cleaned,
            undoStack = pushUndo(state)
        )
    }

    fun cycleTextColor(state: ImageEditState): ImageEditState = state.copy(
        textColor = state.textColor.next(),
        undoStack = pushUndo(state)
    )

    fun cycleTextPosition(state: ImageEditState): ImageEditState = state.copy(
        textPosition = state.textPosition.next(),
        undoStack = pushUndo(state)
    )

    fun clearText(state: ImageEditState): ImageEditState {
        if (state.overlayText.isEmpty()) return state
        return state.copy(
            overlayText = "",
            undoStack = pushUndo(state)
        )
    }

    fun resetAll(state: ImageEditState): ImageEditState {
        if (!state.hasChanges) return state
        return state.copy(
            rotationDeg = 0,
            flipH = false,
            flipV = false,
            filter = EditorFilter.NORMAL,
            brightness = 0,
            overlayText = "",
            textColor = EditorTextColor.WHITE,
            textPosition = EditorTextPosition.BOTTOM,
            undoStack = pushUndo(state)
        )
    }

    fun undo(state: ImageEditState): ImageEditState {
        val prev = state.undoStack.lastOrNull() ?: return state
        return state.copy(
            rotationDeg = prev.rotationDeg,
            flipH = prev.flipH,
            flipV = prev.flipV,
            filter = prev.filter,
            brightness = prev.brightness,
            overlayText = prev.overlayText,
            textColor = prev.textColor,
            textPosition = prev.textPosition,
            undoStack = state.undoStack.dropLast(1)
        )
    }

    fun colorMatrixArrayFor(filter: EditorFilter, brightness: Int): FloatArray? {
        val clampedBri = brightness.coerceIn(-40, 40)
        if (filter == EditorFilter.NORMAL && clampedBri == 0) return null
        val cm = ColorMatrix()
        when (filter) {
            EditorFilter.NORMAL -> Unit
            EditorFilter.BW -> cm.setSaturation(0f)
            EditorFilter.SEPIA -> cm.set(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            EditorFilter.VIVID -> {
                cm.setSaturation(1.45f)
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.08f, 0f, 0f, 0f, -10f,
                            0f, 1.08f, 0f, 0f, -10f,
                            0f, 0f, 1.08f, 0f, -10f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            EditorFilter.WARM -> cm.set(
                floatArrayOf(
                    1.08f, 0f, 0f, 0f, 14f,
                    0f, 1.02f, 0f, 0f, 4f,
                    0f, 0f, 0.88f, 0f, -14f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            EditorFilter.COOL -> cm.set(
                floatArrayOf(
                    0.90f, 0f, 0f, 0f, -14f,
                    0f, 1.01f, 0f, 0f, 2f,
                    0f, 0f, 1.10f, 0f, 16f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }
        if (clampedBri != 0) {
            val b = clampedBri * 1.5f
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, b,
                        0f, 1f, 0f, 0f, b,
                        0f, 0f, 1f, 0f, b,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        return cm.array.copyOf()
    }

    /**
     * Applies rotation FIRST, then screen-space horizontal/vertical flips,
     * then filter/brightness ColorMatrix, and finally renders crisp outlined overlay text if provided.
     */
    fun renderEditedBitmap(source: Bitmap, state: ImageEditState): Bitmap {
        val matrix = Matrix().apply {
            val rot = ((state.rotationDeg % 360) + 360) % 360
            if (rot != 0) postRotate(rot.toFloat())
            val sx = if (state.flipH) -1f else 1f
            val sy = if (state.flipV) -1f else 1f
            if (sx != 1f || sy != 1f) postScale(sx, sy)
        }
        val transformed = Bitmap.createBitmap(
            source, 0, 0, source.width, source.height, matrix, true
        )
        val cmArr = colorMatrixArrayFor(state.filter, state.brightness)
        val out = if (cmArr != null) {
            val filtered = Bitmap.createBitmap(
                transformed.width, transformed.height, Bitmap.Config.ARGB_8888
            )
            val canvas = Canvas(filtered)
            val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix(cmArr))
            }
            canvas.drawBitmap(transformed, 0f, 0f, filterPaint)
            if (transformed !== source && transformed !== filtered) transformed.recycle()
            filtered
        } else if (transformed.isMutable && transformed.config == Bitmap.Config.ARGB_8888) {
            transformed
        } else {
            val copy = transformed.copy(Bitmap.Config.ARGB_8888, true)
            if (transformed !== source && transformed !== copy) transformed.recycle()
            copy
        }

        val text = state.overlayText.trim()
        if (text.isNotEmpty()) {
            drawOverlayText(out, text, state.textColor, state.textPosition)
        }
        return out
    }

    private fun drawOverlayText(
        target: Bitmap,
        text: String,
        color: EditorTextColor,
        position: EditorTextPosition
    ) {
        val canvas = Canvas(target)
        val minDim = minOf(target.width, target.height).toFloat().coerceAtLeast(100f)
        val textSizePx = (minDim * 0.09f).coerceIn(22f, 96f)
        val maxLineWidth = (target.width * 0.88f).coerceAtLeast(60f)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.argb
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val strokePaint = Paint(fillPaint).apply {
            this.color = color.outlineArgb
            style = Paint.Style.STROKE
            strokeWidth = (textSizePx * 0.14f).coerceIn(3f, 12f)
            strokeJoin = Paint.Join.ROUND
        }

        val lines = wrapText(text, fillPaint, maxLineWidth)
        val fm = fillPaint.fontMetrics
        val lineHeight = (fm.descent - fm.ascent) * 1.12f
        val blockHeight = lineHeight * lines.size
        val paddingY = (target.height * 0.07f).coerceAtLeast(18f)
        val startTop = when (position) {
            EditorTextPosition.TOP -> paddingY
            EditorTextPosition.CENTER -> (target.height - blockHeight) * 0.5f
            EditorTextPosition.BOTTOM -> (target.height - blockHeight - paddingY).coerceAtLeast(paddingY)
        }
        val cx = target.width * 0.5f
        lines.forEachIndexed { idx, line ->
            val baseline = startTop + idx * lineHeight - fm.ascent
            canvas.drawText(line, cx, baseline, strokePaint)
            canvas.drawText(line, cx, baseline, fillPaint)
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        for (rawLine in text.split('\n')) {
            val words = rawLine.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            var current = words[0]
            for (i in 1 until words.size) {
                val candidate = "$current ${words[i]}"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    result.add(current)
                    current = words[i]
                }
            }
            result.add(current)
        }
        return if (result.isEmpty()) listOf(text) else result
    }

    fun loadSourceBitmap(context: Context, file: FileItemEntity, maxDim: Int = 1280): Bitmap? {
        return try {
            when {
                FileStorageEngine.isRealFilePath(file.resourceKey) -> {
                    FileStorageEngine.decodeSampledBitmap(file.resourceKey, maxDim, maxDim)
                }
                file.resourceKey.isNotEmpty() && file.resourceKey != "camera_vga_black" -> {
                    val wall = S40Wallpaper.fromId(file.resourceKey)
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeResource(context.resources, wall.drawableRes, opts)
                    var sample = 1
                    while (opts.outWidth / (sample * 2) >= maxDim && opts.outHeight / (sample * 2) >= maxDim) {
                        sample *= 2
                    }
                    BitmapFactory.decodeResource(
                        context.resources,
                        wall.drawableRes,
                        BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun saveEditedImage(context: Context, sourceFile: FileItemEntity, state: ImageEditState): File? {
        val src = loadSourceBitmap(context, sourceFile, maxDim = 1280) ?: return null
        val rendered = try {
            renderEditedBitmap(src, state)
        } finally {
            if (!src.isRecycled) src.recycle()
        }
        return try {
            val dir = FileStorageEngine.folderDir(context, "Images")
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val rawBase = sourceFile.name.substringBeforeLast('.').ifBlank { "photo" }
            val safeBase = rawBase.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
            val dest = FileStorageEngine.uniqueFile(dir, "${safeBase}_edit_${stamp}.jpg")
            FileOutputStream(dest).use { out ->
                if (!rendered.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                    dest.delete()
                    return null
                }
            }
            dest
        } catch (_: Exception) {
            null
        } finally {
            if (!rendered.isRecycled) rendered.recycle()
        }
    }
}
