package com.example.j2me

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface

/**
 * MIDP 2.0 Font backed by Android Paint metrics.
 */
data class MidpFont(
    val face: Int = 0,
    val style: Int = 0,
    val size: Int = 0 // 0=MEDIUM, 8=SMALL, 16=LARGE
) {
    val textSizePx: Float
        get() = when (size) {
            8 -> 11f
            16 -> 16f
            else -> 13f
        }

    fun applyTo(paint: Paint) {
        val bold = (style and 1) != 0
        val italic = (style and 2) != 0
        val tfStyle = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val baseTf = if (face == 32) Typeface.MONOSPACE else Typeface.SANS_SERIF
        paint.typeface = Typeface.create(baseTf, tfStyle)
        paint.textSize = textSizePx
        paint.isUnderlineText = (style and 4) != 0
        paint.isAntiAlias = false
    }

    fun height(): Int {
        val p = Paint().also { applyTo(it) }
        val fm = p.fontMetricsInt
        return (fm.descent - fm.ascent).coerceAtLeast(10)
    }

    fun baseline(): Int {
        val p = Paint().also { applyTo(it) }
        return (-p.fontMetricsInt.ascent).coerceAtLeast(8)
    }

    fun stringWidth(s: String): Int {
        val p = Paint().also { applyTo(it) }
        return p.measureText(s).toInt()
    }
}

/**
 * MIDP 2.0 Image backed by an Android ARGB_8888 Bitmap.
 */
class MidpImage(
    val bitmap: Bitmap,
    val mutable: Boolean
) {
    val width: Int get() = bitmap.width
    val height: Int get() = bitmap.height

    fun createGraphics(): MidpGraphics = MidpGraphics(bitmap)

    companion object {
        fun fromBytes(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): MidpImage? {
            val bmp = BitmapFactory.decodeByteArray(bytes, offset, length) ?: return null
            val argb = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
            return MidpImage(argb, mutable = false)
        }

        fun createMutable(w: Int, h: Int): MidpImage {
            val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            bmp.eraseColor(0xFFFFFFFF.toInt())
            return MidpImage(bmp, mutable = true)
        }

        fun createFromRgb(rgb: IntArray, width: Int, height: Int, processAlpha: Boolean): MidpImage {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val pixels = IntArray(w * h)
            val copyLen = minOf(rgb.size, pixels.size)
            for (i in 0 until copyLen) {
                pixels[i] = if (processAlpha) rgb[i] else (rgb[i] or 0xFF000000.toInt())
            }
            val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            return MidpImage(bmp, mutable = false)
        }

        fun transformBitmap(src: Bitmap, x: Int, y: Int, w: Int, h: Int, transform: Int): Bitmap {
            val sx = x.coerceIn(0, (src.width - 1).coerceAtLeast(0))
            val sy = y.coerceIn(0, (src.height - 1).coerceAtLeast(0))
            val sw = w.coerceIn(1, (src.width - sx).coerceAtLeast(1))
            val sh = h.coerceIn(1, (src.height - sy).coerceAtLeast(1))
            val region = Bitmap.createBitmap(src, sx, sy, sw, sh)
            if (transform == 0) return region
            val matrix = Matrix()
            // MIDP Sprite transforms: 0=NONE, 1=MIRROR_ROT180, 2=MIRROR, 3=ROT180, 4=MIRROR_ROT270, 5=ROT90, 6=ROT270, 7=MIRROR_ROT90
            when (transform) {
                1 -> { matrix.postScale(-1f, 1f); matrix.postRotate(180f) }
                2 -> matrix.postScale(-1f, 1f)
                3 -> matrix.postRotate(180f)
                4 -> { matrix.postScale(-1f, 1f); matrix.postRotate(270f) }
                5 -> matrix.postRotate(90f)
                6 -> matrix.postRotate(270f)
                7 -> { matrix.postScale(-1f, 1f); matrix.postRotate(90f) }
            }
            return Bitmap.createBitmap(region, 0, 0, region.width, region.height, matrix, false)
        }
    }
}

/**
 * MIDP 2.0 Graphics + Nokia DirectGraphics implementation backed by Android Canvas.
 */
class MidpGraphics(private val target: Bitmap) {
    private val canvas = Canvas(target)
    private val paint = Paint().apply { isAntiAlias = false; strokeWidth = 1f }
    var colorArgb: Int = 0xFF000000.toInt()
        private set
    var font: MidpFont = MidpFont()
    var strokeStyle: Int = 0 // 0=SOLID, 1=DOTTED
    var translateX: Int = 0
        private set
    var translateY: Int = 0
        private set
    private var clipX: Int = 0
    private var clipY: Int = 0
    private var clipW: Int = target.width
    private var clipH: Int = target.height

    init {
        font.applyTo(paint)
    }

    fun setColor(rgb: Int) {
        colorArgb = rgb or 0xFF000000.toInt()
        paint.color = colorArgb
    }

    fun setColor(r: Int, g: Int, b: Int) {
        setColor(((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF))
    }

    fun setArgbColor(argb: Int) {
        colorArgb = argb
        paint.color = argb
    }

    fun translate(x: Int, y: Int) {
        translateX += x
        translateY += y
        clipX -= x
        clipY -= y
    }

    fun setClip(x: Int, y: Int, w: Int, h: Int) {
        clipX = x
        clipY = y
        clipW = w.coerceAtLeast(0)
        clipH = h.coerceAtLeast(0)
        applyCanvasState()
    }

    fun clipRect(x: Int, y: Int, w: Int, h: Int) {
        val nx1 = maxOf(clipX, x)
        val ny1 = maxOf(clipY, y)
        val nx2 = minOf(clipX + clipW, x + w)
        val ny2 = minOf(clipY + clipH, y + h)
        clipX = nx1
        clipY = ny1
        clipW = (nx2 - nx1).coerceAtLeast(0)
        clipH = (ny2 - ny1).coerceAtLeast(0)
        applyCanvasState()
    }

    fun getClipX() = clipX
    fun getClipY() = clipY
    fun getClipWidth() = clipW
    fun getClipHeight() = clipH

    private fun applyCanvasState() {
        canvas.restoreToCount(1)
        canvas.save()
        canvas.translate(translateX.toFloat(), translateY.toFloat())
        canvas.clipRect(clipX, clipY, clipX + clipW, clipY + clipH)
    }

    private inline fun withState(block: () -> Unit) {
        canvas.save()
        canvas.translate(translateX.toFloat(), translateY.toFloat())
        canvas.clipRect(clipX, clipY, clipX + clipW, clipY + clipH)
        paint.color = colorArgb
        font.applyTo(paint)
        block()
        canvas.restore()
    }

    fun fillRect(x: Int, y: Int, w: Int, h: Int) = withState {
        if (w <= 0 || h <= 0) return@withState
        paint.style = Paint.Style.FILL
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), paint)
    }

    fun drawRect(x: Int, y: Int, w: Int, h: Int) = withState {
        if (w < 0 || h < 0) return@withState
        paint.style = Paint.Style.STROKE
        canvas.drawRect(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), paint)
    }

    fun fillRoundRect(x: Int, y: Int, w: Int, h: Int, arcW: Int, arcH: Int) = withState {
        paint.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), arcW / 2f, arcH / 2f, paint)
    }

    fun drawRoundRect(x: Int, y: Int, w: Int, h: Int, arcW: Int, arcH: Int) = withState {
        paint.style = Paint.Style.STROKE
        canvas.drawRoundRect(RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), arcW / 2f, arcH / 2f, paint)
    }

    fun drawLine(x1: Int, y1: Int, x2: Int, y2: Int) = withState {
        paint.style = Paint.Style.STROKE
        canvas.drawLine(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), paint)
    }

    fun fillArc(x: Int, y: Int, w: Int, h: Int, startAngle: Int, arcAngle: Int) = withState {
        paint.style = Paint.Style.FILL
        canvas.drawArc(RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), -startAngle.toFloat(), -arcAngle.toFloat(), true, paint)
    }

    fun drawArc(x: Int, y: Int, w: Int, h: Int, startAngle: Int, arcAngle: Int) = withState {
        paint.style = Paint.Style.STROKE
        canvas.drawArc(RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat()), -startAngle.toFloat(), -arcAngle.toFloat(), false, paint)
    }

    fun fillTriangle(x1: Int, y1: Int, x2: Int, y2: Int, x3: Int, y3: Int) = withState {
        paint.style = Paint.Style.FILL
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
            lineTo(x3.toFloat(), y3.toFloat())
            close()
        }
        canvas.drawPath(path, paint)
    }

    fun fillPolygon(xPoints: IntArray, xOffset: Int, yPoints: IntArray, yOffset: Int, nPoints: Int, argbColor: Int) = withState {
        if (nPoints < 3) return@withState
        val saved = paint.color
        paint.color = argbColor
        paint.style = Paint.Style.FILL
        val path = Path()
        for (i in 0 until nPoints) {
            val xi = xPoints.getOrNull(xOffset + i)?.toFloat() ?: break
            val yi = yPoints.getOrNull(yOffset + i)?.toFloat() ?: break
            if (i == 0) path.moveTo(xi, yi) else path.lineTo(xi, yi)
        }
        path.close()
        canvas.drawPath(path, paint)
        paint.color = saved
    }

    fun drawPolygon(xPoints: IntArray, xOffset: Int, yPoints: IntArray, yOffset: Int, nPoints: Int, argbColor: Int) = withState {
        if (nPoints < 2) return@withState
        val saved = paint.color
        paint.color = argbColor
        paint.style = Paint.Style.STROKE
        val path = Path()
        for (i in 0 until nPoints) {
            val xi = xPoints.getOrNull(xOffset + i)?.toFloat() ?: break
            val yi = yPoints.getOrNull(yOffset + i)?.toFloat() ?: break
            if (i == 0) path.moveTo(xi, yi) else path.lineTo(xi, yi)
        }
        path.close()
        canvas.drawPath(path, paint)
        paint.color = saved
    }

    fun drawString(str: String, x: Int, y: Int, anchor: Int) = withState {
        paint.style = Paint.Style.FILL
        val w = paint.measureText(str)
        val fm = paint.fontMetrics
        val drawX = when {
            (anchor and 1) != 0 -> x - w / 2f // HCENTER
            (anchor and 8) != 0 -> x - w      // RIGHT
            else -> x.toFloat()               // LEFT
        }
        val drawY = when {
            (anchor and 32) != 0 -> y - fm.descent                  // BOTTOM
            (anchor and 64) != 0 -> y.toFloat()                     // BASELINE
            (anchor and 2) != 0 -> y - (fm.ascent + fm.descent) / 2 // VCENTER
            else -> y - fm.ascent                                   // TOP
        }
        canvas.drawText(str, drawX, drawY, paint)
    }

    fun drawImage(img: MidpImage, x: Int, y: Int, anchor: Int) = withState {
        val ax = anchorX(x, img.width, anchor)
        val ay = anchorY(y, img.height, anchor)
        canvas.drawBitmap(img.bitmap, ax.toFloat(), ay.toFloat(), null)
    }

    fun drawRegion(src: MidpImage, sx: Int, sy: Int, w: Int, h: Int, transform: Int, x: Int, y: Int, anchor: Int) = withState {
        if (w <= 0 || h <= 0) return@withState
        val bmp = MidpImage.transformBitmap(src.bitmap, sx, sy, w, h, transform)
        val ax = anchorX(x, bmp.width, anchor)
        val ay = anchorY(y, bmp.height, anchor)
        canvas.drawBitmap(bmp, ax.toFloat(), ay.toFloat(), null)
    }

    fun drawRgb(rgb: IntArray, offset: Int, scanlength: Int, x: Int, y: Int, w: Int, h: Int, processAlpha: Boolean) = withState {
        if (w <= 0 || h <= 0) return@withState
        val rowPixels = IntArray(w * h)
        for (row in 0 until h) {
            val srcStart = offset + row * scanlength
            for (col in 0 until w) {
                val srcIdx = srcStart + col
                if (srcIdx in rgb.indices) {
                    rowPixels[row * w + col] = if (processAlpha) rgb[srcIdx] else (rgb[srcIdx] or 0xFF000000.toInt())
                }
            }
        }
        val bmp = Bitmap.createBitmap(rowPixels, w, h, Bitmap.Config.ARGB_8888)
        bmp.setHasAlpha(processAlpha)
        canvas.drawBitmap(bmp, x.toFloat(), y.toFloat(), null)
        bmp.recycle()
    }

    fun copyArea(sx: Int, sy: Int, w: Int, h: Int, dx: Int, dy: Int, anchor: Int) = withState {
        val rx = sx.coerceIn(0, (target.width - 1).coerceAtLeast(0))
        val ry = sy.coerceIn(0, (target.height - 1).coerceAtLeast(0))
        val rw = w.coerceIn(1, (target.width - rx).coerceAtLeast(1))
        val rh = h.coerceIn(1, (target.height - ry).coerceAtLeast(1))
        val copy = Bitmap.createBitmap(target, rx, ry, rw, rh)
        canvas.drawBitmap(copy, anchorX(dx, rw, anchor).toFloat(), anchorY(dy, rh, anchor).toFloat(), null)
    }

    private fun anchorX(x: Int, w: Int, anchor: Int): Int = when {
        (anchor and 1) != 0 -> x - w / 2 // HCENTER
        (anchor and 8) != 0 -> x - w     // RIGHT
        else -> x                        // LEFT
    }

    private fun anchorY(y: Int, h: Int, anchor: Int): Int = when {
        (anchor and 2) != 0 -> y - h / 2 // VCENTER
        (anchor and 32) != 0 -> y - h    // BOTTOM
        else -> y                        // TOP
    }

    @Suppress("unused")
    private fun rectOf(x: Int, y: Int, w: Int, h: Int) = Rect(x, y, x + w, y + h)
}
