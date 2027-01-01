package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.engine.FileStorageEngine
import com.example.engine.JarIconExtractor
import com.example.engine.MediaMetadataCache
import com.example.engine.S40Settings
import com.example.model.S40Key
import com.example.nativeos.NokiaNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Live pure C++20 32-bit pixel framebuffer display surface (480x600 RGBA_8888, exact 4:5).
 * Renders the canonical Nokia Series 40 screen directly from libnokia_os.so
 * (NokiaUiEngine -> NokiaFramebufferRenderer) with smooth filtered scaling
 * and direct touch hit-testing for grid tiles, list rows, and bottom softkeys.
 */
private fun computeFbListMetrics(topY: Float, botY: Float): Triple<Int, Float, Float> {
    val padY = 4
    val baseRowH = 72
    val span = (botY - topY).toInt()
    val rawAvailH = kotlin.math.max(baseRowH, span - padY * 2)
    val maxVis = kotlin.math.max(1, rawAvailH / baseRowH)
    val rowH = kotlin.math.min(kotlin.math.max(baseRowH, rawAvailH / maxVis), 84)
    val visTotalH = maxVis * rowH
    val listStartY = topY + kotlin.math.max(padY, (span - visTotalH) / 2)
    return Triple(maxVis, rowH.toFloat(), listStartY)
}

private fun decodeStandbyWallpaperBitmap(
    context: Context,
    customPath: String,
    resId: Int,
    targetW: Int,
    targetH: Int
): Bitmap? {
    val raw: Bitmap? = runCatching {
        if (customPath.isNotBlank()) {
            FileStorageEngine.decodeSampledBitmap(customPath, targetW, targetH)
        } else null
    }.getOrNull() ?: runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeResource(context.resources, resId, opts)
    }.getOrNull()

    val src = raw ?: return null
    val srcW = src.width
    val srcH = src.height
    if (srcW <= 0 || srcH <= 0) return null
    val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val scale = kotlin.math.max(targetW.toFloat() / srcW.toFloat(), targetH.toFloat() / srcH.toFloat())
    val drawW = srcW * scale
    val drawH = srcH * scale
    val left = (targetW - drawW) * 0.5f
    val top = (targetH - drawH) * 0.5f
    val wpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    canvas.drawBitmap(src, null, RectF(left, top, left + drawW, top + drawH), wpPaint)
    if (src !== out && !src.isRecycled) {
        src.recycle()
    }
    return out
}

@Composable
fun S40NativeFramebufferView(
    settings: S40Settings,
    nowMillis: Long,
    operatorName: String,
    signalBars: Int,
    batteryPercent: Int,
    charging: Boolean,
    torchOn: Boolean,
    unreadCount: Int,
    selectedIndex: Int,
    itemCount: Int,
    payload: CppFbPayload,
    contextLabels: Array<String>,
    contextSelectedIdx: Int = 0,
    dialogOpen: Boolean,
    dialogMessage: String,
    stateKey: Int,
    onSelectIndex: (Int) -> Unit,
    onSelectContextOption: (Int) -> Unit = {},
    onKeyPress: (S40Key) -> Unit,
    onCalcOp: (String) -> Unit = {},
    onCalcEquals: () -> Unit = {},
    onSelectCalDay: (Int) -> Unit = {},
    onActivateMode3Row: ((Int) -> Unit)? = null,
    onMusicAction: ((String) -> Unit)? = null,
    onMusicSeekFraction: ((Float) -> Unit)? = null,
    onVideoAction: ((String) -> Unit)? = null,
    onVideoSeekFraction: ((Float) -> Unit)? = null,
    onSetNoteFocusTitle: ((Boolean) -> Unit)? = null,
    onTapScreen: (() -> Unit)? = null,
    onUserActivity: () -> Unit = {},
    fbWidth: Int = 480,
    fbHeight: Int = 600,
    modifier: Modifier = Modifier
) {
    val fbBitmap = remember(fbWidth, fbHeight) {
        Bitmap.createBitmap(fbWidth, fbHeight, Bitmap.Config.ARGB_8888)
    }
    val paint = remember {
        Paint().apply {
            isFilterBitmap = true
            isAntiAlias = true
            isDither = false
        }
    }
    val srcRect = remember(fbWidth, fbHeight) { Rect(0, 0, fbWidth, fbHeight) }
    val dstRect = remember { Rect() }
    val iconDstRect = remember { RectF() }
    val iconBgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
        }
    }
    val iconBorderPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(180, 184, 204, 228)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
    }
    val context = LocalContext.current
    val iconPathsKey = remember(payload.rowIconPaths) { payload.rowIconPaths.joinToString("\n") }
    val loadedRowIcons by produceState<Pair<String, Map<Int, Bitmap>>>(
        initialValue = "" to emptyMap(),
        iconPathsKey
    ) {
        val paths = payload.rowIconPaths
        val keySnapshot = iconPathsKey
        if (paths.none { it.isNotBlank() }) {
            value = keySnapshot to emptyMap()
        } else {
            val fastMap = buildMap {
                for (i in paths.indices) {
                    val p = paths[i]
                    if (p.startsWith("vid:") || p.startsWith("aud:") || p.startsWith("img:")) {
                        MediaMetadataCache.peekBitmap(p)?.let { bmp ->
                            if (!bmp.isRecycled) put(i, bmp)
                        }
                    }
                }
            }
            if (fastMap.isNotEmpty()) {
                value = keySnapshot to fastMap
            }
            val map = withContext(Dispatchers.IO) {
                buildMap {
                    for (i in paths.indices) {
                        val p = paths[i]
                        when {
                            p.startsWith("vid:") -> {
                                val raw = p.removePrefix("vid:")
                                MediaMetadataCache.getOrLoadVideoInfo(context, raw).second?.let { bmp ->
                                    if (!bmp.isRecycled) put(i, bmp)
                                }
                            }
                            p.startsWith("aud:") -> {
                                val raw = p.removePrefix("aud:")
                                MediaMetadataCache.getOrLoadAudioInfo(context, raw).second?.let { bmp ->
                                    if (!bmp.isRecycled) put(i, bmp)
                                }
                            }
                            p.startsWith("img:") -> {
                                val raw = p.removePrefix("img:")
                                MediaMetadataCache.getOrLoadImageThumbnail(context, raw)?.let { bmp ->
                                    if (!bmp.isRecycled) put(i, bmp)
                                }
                            }
                            p.isNotBlank() -> {
                                JarIconExtractor.getIcon(p)?.let { bmp ->
                                    if (!bmp.isRecycled) put(i, bmp)
                                }
                            }
                        }
                    }
                }
            }
            value = keySnapshot to map
        }
    }
    val extractedRowIcons = if (loadedRowIcons.first == iconPathsKey) loadedRowIcons.second else emptyMap()
    val videoPlayBadgeFill = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(150, 15, 23, 42)
            style = Paint.Style.FILL
        }
    }
    val videoPlayTrianglePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
        }
    }
    val wallpaperKey = remember(settings.wallpaper.id, settings.customWallpaperPath) {
        if (settings.customWallpaperPath.isNotBlank()) "file:${settings.customWallpaperPath}"
        else "res:${settings.wallpaper.id}"
    }
    val loadedWallpaper by produceState<Pair<String, Bitmap?>>(
        initialValue = "" to null,
        wallpaperKey
    ) {
        val snapKey = wallpaperKey
        val customPath = settings.customWallpaperPath
        val resId = settings.wallpaper.drawableRes
        val bmp = withContext(Dispatchers.IO) {
            decodeStandbyWallpaperBitmap(context, customPath, resId, fbWidth, fbHeight - 50 - 68)
        }
        value = snapKey to bmp
    }
    val activeWallpaperBitmap = loadedWallpaper.second?.takeIf { !it.isRecycled }

    DisposableEffect(fbBitmap) {
        onDispose {
            if (!fbBitmap.isRecycled) {
                fbBitmap.recycle()
            }
        }
    }

    val tz = remember(settings.timeZone) {
        runCatching { TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: TimeZone.getDefault()
    }
    val clockText = remember(nowMillis, settings.time24h, tz) {
        SimpleDateFormat(if (settings.time24h) "HH:mm" else "h:mm a", Locale.US).apply {
            timeZone = tz
        }.format(Date(nowMillis))
    }
    val dateText = remember(nowMillis, settings.dateFormat, tz) {
        runCatching {
            SimpleDateFormat(settings.dateFormat, Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
        }.getOrElse {
            SimpleDateFormat("dd.MM.yyyy", Locale.US).apply { timeZone = tz }.format(Date(nowMillis))
        }
    }

    val theme = settings.theme
    val safeBattery = if (batteryPercent in 0..100) batteryPercent else (settings.batteryBars.coerceIn(1, 4) * 25)
    val safeOperator = operatorName.ifBlank { settings.operatorName.ifBlank { "NOKIA" } }

    LaunchedEffect(settings.menuLayout) {
        NokiaNativeBridge.uiSetMainMenuGridMode(settings.menuLayout == "grid")
    }

    val latestSelected by rememberUpdatedState(selectedIndex)
    val latestItemCount by rememberUpdatedState(itemCount)
    val latestPayload by rememberUpdatedState(payload)
    val latestContextSize by rememberUpdatedState(contextLabels.size)
    val latestContextSelected by rememberUpdatedState(contextSelectedIdx)
    val latestDialogOpen by rememberUpdatedState(dialogOpen)
    val latestOnSelect by rememberUpdatedState(onSelectIndex)
    val latestOnSelectContext by rememberUpdatedState(onSelectContextOption)
    val latestOnKey by rememberUpdatedState(onKeyPress)
    val latestOnCalcOp by rememberUpdatedState(onCalcOp)
    val latestOnCalcEquals by rememberUpdatedState(onCalcEquals)
    val latestOnSelectCalDay by rememberUpdatedState(onSelectCalDay)
    val latestOnActivateMode3Row by rememberUpdatedState(onActivateMode3Row)
    val latestOnMusicAction by rememberUpdatedState(onMusicAction)
    val latestOnMusicSeekFraction by rememberUpdatedState(onMusicSeekFraction)
    val latestOnVideoAction by rememberUpdatedState(onVideoAction)
    val latestOnVideoSeekFraction by rememberUpdatedState(onVideoSeekFraction)
    val latestOnSetNoteFocusTitle by rememberUpdatedState(onSetNoteFocusTitle)
    val latestOnTapScreen by rememberUpdatedState(onTapScreen)
    val latestOnUserActivity by rememberUpdatedState(onUserActivity)

    val isVideoScreen = payload.mode == 3 && payload.heroStatus == "VIDEO_PLAYER"
    val isVideoLandscape = isVideoScreen && (payload.bodyText.contains("LAND=1") || fbWidth > fbHeight)
    val isVideoHudVisible = !isVideoScreen || !payload.bodyText.contains("HUD=0")

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("cpp_framebuffer_surface")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(fbWidth, fbHeight) {
                    detectTapGestures { offset ->
                        if (size.width <= 0 || size.height <= 0) return@detectTapGestures
                        if (latestOnTapScreen == null) {
                            latestOnUserActivity()
                        }
                        val fx = (offset.x / size.width.toFloat()) * fbWidth.toFloat()
                        val fy = (offset.y / size.height.toFloat()) * fbHeight.toFloat()
                        val pCur = latestPayload
                        val vidLand = pCur.mode == 3 && pCur.heroStatus == "VIDEO_PLAYER" && (pCur.bodyText.contains("LAND=1") || fbWidth > fbHeight)
                        val softH = if (vidLand) 56f else 68f
                        val botY = fbHeight.toFloat() - softH

                        if (latestContextSize > 0) {
                            if (fy >= botY) return@detectTapGestures
                            val count = latestContextSize
                            val sel = latestContextSelected.coerceIn(0, count - 1)
                            val maxVis = kotlin.math.min(5, count)
                            val rowH = 64f
                            val gripTop = 16f
                            val gripH = 8f
                            val gripGap = 16f
                            val rowsBottomGap = 10f
                            val divH = 2f
                            val keysBarH = 64f
                            val sheetH = gripTop + gripH + gripGap + maxVis * rowH + rowsBottomGap + divH + keysBarH
                            val sheetY = kotlin.math.max(54f, fbHeight.toFloat() - sheetH)
                            if (fy >= sheetY) {
                                val listStartY = sheetY + gripTop + gripH + gripGap
                                if (fy >= listStartY && fy < listStartY + maxVis * rowH) {
                                    var first = 0
                                    if (sel >= maxVis) first = sel - maxVis + 1
                                    val slot = ((fy - listStartY) / rowH).toInt()
                                    val idx = first + slot
                                    if (slot in 0 until maxVis && idx in 0 until count) {
                                        latestOnSelectContext(idx)
                                    }
                                }
                            } else {
                                latestOnKey(S40Key.SOFT_RIGHT)
                            }
                            return@detectTapGestures
                        }

                        if (latestDialogOpen) return@detectTapGestures
                        latestOnTapScreen?.let { wake ->
                            wake()
                            return@detectTapGestures
                        }
                        val p = latestPayload
                        if (p.mode == 3 && p.heroStatus == "VIDEO_PLAYER") {
                            val hudVisible = !p.bodyText.contains("HUD=0")
                            if (!hudVisible) {
                                latestOnVideoAction?.invoke("toggle_hud")
                                return@detectTapGestures
                            }
                            val headerTop = if (vidLand) 54f else (54f + 66f)
                            val ctrlH = if (vidLand) 114f else 148f
                            val ctrlTopY = kotlin.math.max(headerTop + 80f, botY - ctrlH)
                            if (fy < ctrlTopY) {
                                latestOnVideoAction?.invoke("toggle_hud")
                                return@detectTapGestures
                            }
                            if (fy >= botY) return@detectTapGestures
                            val sidePad = 20f
                            val pbW = fbWidth - sidePad * 2f
                            val pbY = ctrlTopY + if (vidLand) 14f else 20f
                            if (fy in ctrlTopY..(pbY + 34f) && fx in (sidePad - 8f)..(fbWidth - sidePad + 8f)) {
                                val frac = ((fx - sidePad) / pbW).coerceIn(0f, 1f)
                                latestOnVideoSeekFraction?.invoke(frac)
                                return@detectTapGestures
                            }
                            val ctrlCy = botY - if (vidLand) 34f else 42f
                            if (fy in (ctrlCy - 36f)..(ctrlCy + 36f)) {
                                val cx = fbWidth * 0.5f
                                val stepX = if (vidLand) 148f else 124f
                                val action = when {
                                    kotlin.math.abs(fx - (cx - stepX)) <= 44f -> "prev"
                                    kotlin.math.abs(fx - cx) <= 44f -> "play_pause"
                                    kotlin.math.abs(fx - (cx + stepX)) <= 44f -> "next"
                                    else -> null
                                }
                                if (action != null) {
                                    latestOnVideoAction?.invoke(action)
                                }
                            }
                            return@detectTapGestures
                        }

                        val topY = if (p.mode == 3 && p.headerTitle.isEmpty() && (p.heroDarkSurface || p.heroStatus == "DIALER" || p.heroStatus == "ALARM_RINGING")) 54f else (54f + 66f)
                        if (fy < topY || fy >= botY) return@detectTapGestures
                        if (p.mode == 4) {
                            val pad = 18f
                            val dispH = 140f
                            val dispW = fbWidth - pad * 2f
                            val padAreaTop = topY + pad + dispH + 22f
                            val padSize = kotlin.math.min(dispW - 90f, botY - padAreaTop - 58f)
                            val cell = kotlin.math.max(56f, padSize / 3f)
                            val gridW = cell * 3f
                            val gx = (fbWidth - gridW) * 0.5f
                            val gy = padAreaTop + kotlin.math.max(0f, (botY - padAreaTop - 48f - gridW) * 0.5f)
                            if (fx >= gx && fx < gx + gridW && fy >= gy && fy < gy + gridW) {
                                val col = ((fx - gx) / cell).toInt().coerceIn(0, 2)
                                val row = ((fy - gy) / cell).toInt().coerceIn(0, 2)
                                when {
                                    col == 1 && row == 0 -> latestOnCalcOp("+")
                                    col == 0 && row == 1 -> latestOnCalcOp("÷")
                                    col == 1 && row == 1 -> latestOnCalcEquals()
                                    col == 2 && row == 1 -> latestOnCalcOp("×")
                                    col == 1 && row == 2 -> latestOnCalcOp("-")
                                }
                            }
                            return@detectTapGestures
                        }

                        if (p.mode == 5) {
                            val padX = 12f
                            val cellW = ((fbWidth - padX * 2f) / 7f).toInt().toFloat()
                            val gridX0 = (fbWidth - cellW * 7f) / 2f
                            val gridTop = topY + 44f
                            val cal = java.util.Calendar.getInstance().apply {
                                set(java.util.Calendar.YEAR, p.calYear)
                                set(java.util.Calendar.MONTH, p.calMonth.coerceIn(0, 11))
                                set(java.util.Calendar.DAY_OF_MONTH, 1)
                            }
                            val dim = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
                            val sun0 = cal.get(java.util.Calendar.DAY_OF_WEEK) - 1 // 0=Sun..6=Sat
                            val firstDow = (sun0 + 6) % 7 // 0=Mon..6=Sun
                            val weeks = (firstDow + dim + 6) / 7
                            val cellH = when {
                                weeks >= 6 -> 48f
                                weeks == 5 -> 56f
                                else -> 62f
                            }
                            if (fy >= gridTop && fy < gridTop + weeks * cellH && fx >= gridX0 && fx < gridX0 + cellW * 7f) {
                                val col = ((fx - gridX0) / cellW).toInt().coerceIn(0, 6)
                                val row = ((fy - gridTop) / cellH).toInt().coerceIn(0, weeks - 1)
                                val day = row * 7 + col - firstDow + 1
                                if (day in 1..dim) latestOnSelectCalDay(day)
                            } else {
                                val listTop = gridTop + weeks * cellH + 8f
                                val count = latestItemCount
                                if (fy >= listTop && fy < botY && count > 0) {
                                    val sel = latestSelected.coerceIn(0, count - 1)
                                    val (maxVis, rowH, listStartY) = computeFbListMetrics(listTop, botY)
                                    var first = 0
                                    if (sel >= maxVis) first = sel - maxVis + 1
                                    if (first + maxVis > count) first = (count - maxVis).coerceAtLeast(0)
                                    val slot = ((fy - listStartY) / rowH).toInt()
                                    val idx = first + slot
                                    if (slot in 0 until maxVis && idx in 0 until count) {
                                        if (idx == sel) latestOnKey(S40Key.SELECT) else latestOnSelect(idx)
                                    }
                                }
                            }
                            return@detectTapGestures
                        }

                        // Modern Now Playing touch controls (shuffle/repeat labels, seekbar, 3 transport buttons)
                        if (p.mode == 3 && (p.headerTitle == "Music player" || p.headerTitle == "Now playing")) {
                            val sidePad = 20f
                            val pbW = fbWidth - sidePad * 2f
                            if (fy in (topY + 250f)..(topY + 284f)) {
                                if (fx < fbWidth * 0.45f) {
                                    latestOnMusicAction?.invoke("shuffle")
                                    return@detectTapGestures
                                } else if (fx > fbWidth * 0.55f) {
                                    latestOnMusicAction?.invoke("repeat")
                                    return@detectTapGestures
                                }
                            }
                            if (fy in (topY + 284f)..(topY + 324f) && fx in (sidePad - 8f)..(fbWidth - sidePad + 8f)) {
                                val frac = ((fx - sidePad) / pbW).coerceIn(0f, 1f)
                                latestOnMusicSeekFraction?.invoke(frac)
                                return@detectTapGestures
                            }
                            val ctrlCy = botY - 44f
                            if (fy in (ctrlCy - 42f)..(ctrlCy + 42f)) {
                                val cx = fbWidth * 0.5f
                                val stepX = 124f
                                val action = when {
                                    kotlin.math.abs(fx - (cx - stepX)) <= 44f -> "prev"
                                    kotlin.math.abs(fx - cx) <= 44f -> "play_pause"
                                    kotlin.math.abs(fx - (cx + stepX)) <= 44f -> "next"
                                    else -> null
                                }
                                if (action != null) {
                                    latestOnMusicAction?.invoke(action)
                                    return@detectTapGestures
                                }
                            }
                            return@detectTapGestures
                        }

                        if (p.mode == 3 && (p.heroStatus == "NOTE_EDIT_TITLE" || p.heroStatus == "NOTE_EDIT_BODY")) {
                            latestOnSetNoteFocusTitle?.invoke(fy < topY + 86f)
                            return@detectTapGestures
                        }

                        val count = latestItemCount
                        if (count <= 0) return@detectTapGestures
                        val sel = latestSelected.coerceIn(0, count - 1)

                        if (p.isGridScreen) {
                            val cols = 3
                            val rowsVis = 3
                            val totalRows = (count + cols - 1) / cols
                            val selRow = sel / cols
                            var firstRow = 0
                            if (selRow >= rowsVis) firstRow = selRow - rowsVis + 1
                            if (firstRow + rowsVis > totalRows) firstRow = (totalRows - rowsVis).coerceAtLeast(0)

                            val padX = 10f
                            val padY = 6f
                            val cellW = (fbWidth - padX * 2f - 8f) / cols
                            val cellH = ((botY - topY) - padY * 2f) / rowsVis
                            val col = ((fx - padX) / cellW).toInt().coerceIn(0, cols - 1)
                            val row = ((fy - (topY + padY)) / cellH).toInt().coerceIn(0, rowsVis - 1)
                            val idx = (firstRow + row) * cols + col
                            if (idx in 0 until count) {
                                if (idx == sel) {
                                    latestOnKey(S40Key.SELECT)
                                } else {
                                    latestOnSelect(idx)
                                }
                            }
                        } else if (p.mode == 1 && p.stackedForm) {
                            val padY = 6f
                            val baseRowH = 68f
                            val availH = kotlin.math.max(baseRowH, (botY - topY) - padY * 2f)
                            val rowHeights = FloatArray(count) { i ->
                                val h = p.rowSubtitles.getOrNull(i).orEmpty()
                                when {
                                    h == "MULTILINE" -> 176f
                                    h == "CAPTION" -> 30f
                                    h.startsWith("SUB:") -> 84f
                                    else -> baseRowH
                                }
                            }
                            val hasSpecial = p.rowSubtitles.any { it == "MULTILINE" || it == "CAPTION" || it.startsWith("SUB:") }
                            val startY = topY + padY
                            var first = 0
                            var lastExclusive = count
                            if (!hasSpecial) {
                                val maxVis = kotlin.math.max(1, (availH / baseRowH).toInt())
                                val fixedH = kotlin.math.min(kotlin.math.max(baseRowH, availH / maxVis.toFloat()), 78f)
                                for (i in 0 until count) rowHeights[i] = fixedH
                                if (sel >= maxVis) first = sel - maxVis + 1
                                if (first + maxVis > count) first = (count - maxVis).coerceAtLeast(0)
                                lastExclusive = (first + maxVis).coerceAtMost(count)
                            } else {
                                val totalH = rowHeights.sum()
                                if (totalH > availH) {
                                    val targetEnd = if (sel + 1 < count && p.rowSubtitles.getOrNull(sel + 1) == "CAPTION") sel + 1 else sel
                                    var used = rowHeights[targetEnd]
                                    first = targetEnd
                                    while (first > 0 && used + rowHeights[first - 1] <= availH) {
                                        used += rowHeights[first - 1]
                                        first--
                                    }
                                    if (first > sel) first = sel
                                    var sum = 0f
                                    lastExclusive = first
                                    while (lastExclusive < count && sum + rowHeights[lastExclusive] <= availH) {
                                        sum += rowHeights[lastExclusive]
                                        lastExclusive++
                                    }
                                    if (lastExclusive <= first) lastExclusive = (first + 1).coerceAtMost(count)
                                }
                            }
                            var curY = startY
                            for (idx in first until lastExclusive) {
                                val rh = rowHeights[idx]
                                if (fy in curY..(curY + rh)) {
                                    val hint = p.rowSubtitles.getOrNull(idx).orEmpty()
                                    if (hint != "CAPTION") {
                                        if (idx == sel) {
                                            latestOnKey(S40Key.SELECT)
                                        } else {
                                            latestOnSelect(idx)
                                        }
                                    }
                                    break
                                }
                                curY += rh
                            }
                        } else if (p.mode == 1 || (p.showMainMenuIcons && !p.isGridScreen)) {
                            val (maxVis, rowH, listStartY) = computeFbListMetrics(topY, botY)
                            var first = 0
                            if (sel >= maxVis) first = sel - maxVis + 1
                            if (first + maxVis > count) first = (count - maxVis).coerceAtLeast(0)
                            val slot = ((fy - listStartY) / rowH).toInt()
                            val idx = first + slot
                            if (slot in 0 until maxVis && idx in 0 until count) {
                                if (idx == sel) {
                                    latestOnKey(S40Key.SELECT)
                                } else {
                                    latestOnSelect(idx)
                                }
                            }
                        } else if (p.mode == 3 && p.rowLabels.isNotEmpty()) {
                            val totalH = botY - topY
                            val showcaseH = when (p.headerTitle) {
                                "Live Radio", "FM Radio", "Music player", "Stopwatch" -> kotlin.math.min(totalH - 148f, 260f)
                                else -> kotlin.math.min(totalH - 140f, 190f)
                            }
                            val listTop = topY + showcaseH
                            if (fy >= listTop && fy < botY) {
                                val (maxVis, rowH, listStartY) = computeFbListMetrics(listTop, botY)
                                var first = 0
                                if (sel >= maxVis) first = sel - maxVis + 1
                                if (first + maxVis > count) first = (count - maxVis).coerceAtLeast(0)
                                val slot = ((fy - listStartY) / rowH).toInt()
                                val idx = first + slot
                                if (slot in 0 until maxVis && idx in 0 until count) {
                                    val rowAct = latestOnActivateMode3Row
                                    if (rowAct != null) {
                                        latestOnSelect(idx)
                                        rowAct(idx)
                                    } else if (idx == sel) {
                                        latestOnKey(S40Key.SELECT)
                                    } else {
                                        latestOnSelect(idx)
                                    }
                                }
                            }
                        }
                    }
                }
                .semantics { contentDescription = "Nokia Series 40 C++ framebuffer display" }
        ) {
            @Suppress("UNUSED_EXPRESSION")
            stateKey
            @Suppress("UNUSED_EXPRESSION")
            loadedWallpaper.first

            val rendered = NokiaNativeBridge.uiRenderFramebuffer(
                bitmap = fbBitmap,
                accentArgb = theme.accent.toArgb(),
                headerArgb = theme.headerBgBottom.toArgb(),
                screenBgArgb = theme.screenBg.toArgb(),
                textPrimaryArgb = theme.textPrimary.toArgb(),
                textSecondaryArgb = theme.textSecondary.toArgb(),
                clockText = sanitizeNokiaAscii(clockText),
                dateText = sanitizeNokiaAscii(dateText),
                operatorName = sanitizeNokiaAscii(safeOperator),
                profileLabel = sanitizeNokiaAscii(settings.activeProfile.displayName),
                signalBars = signalBars.coerceIn(0, 4),
                batteryPercent = safeBattery,
                charging = charging,
                silent = settings.isSilent,
                torchOn = torchOn,
                unreadCount = unreadCount.coerceAtLeast(0),
                mode = payload.mode,
                headerTitle = sanitizeNokiaAscii(payload.headerTitle),
                headerBadge = sanitizeNokiaAscii(payload.headerBadge),
                softLeft = sanitizeNokiaAscii(payload.softLeft),
                softCenter = sanitizeNokiaAscii(payload.softCenter),
                softRight = sanitizeNokiaAscii(payload.softRight),
                selectedIndex = selectedIndex,
                activeRowIndex = payload.activeRowIndex,
                showRadioDots = payload.showRadioDots,
                showMainMenuIcons = payload.showMainMenuIcons,
                rowLabels = Array(payload.rowLabels.size) { sanitizeNokiaAscii(payload.rowLabels[it]) },
                rowValues = Array(payload.rowValues.size) { sanitizeNokiaAscii(payload.rowValues[it]) },
                contextLabels = Array(contextLabels.size) { sanitizeNokiaAscii(contextLabels[it]) },
                bodyText = sanitizeNokiaAscii(payload.bodyText),
                dialogMessage = sanitizeNokiaAscii(dialogMessage),
                heroValue = sanitizeNokiaAscii(payload.heroValue),
                heroSub = sanitizeNokiaAscii(payload.heroSub),
                heroStatus = sanitizeNokiaAscii(payload.heroStatus),
                heroDarkSurface = payload.heroDarkSurface,
                extraInts = payload.extraInts(),
                j2meBitmap = payload.j2meBitmap,
                rowIcons = payload.rowIcons.takeIf { it.isNotEmpty() },
                rowBarPercents = payload.rowBarPercents.takeIf { it.isNotEmpty() },
                wallpaperBitmap = activeWallpaperBitmap,
                rowSubtitles = payload.rowSubtitles.takeIf { it.isNotEmpty() }?.let { arr -> Array(arr.size) { sanitizeNokiaAscii(arr[it]) } }
            )
            if (rendered && !fbBitmap.isRecycled) {
                val cw = size.width
                val ch = size.height
                dstRect.set(0, 0, cw.toInt(), ch.toInt())
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    nc.drawBitmap(fbBitmap, srcRect, dstRect, paint)
                    if (payload.mode == 3 &&
                        payload.heroStatus != "VIDEO_PLAYER" &&
                        (payload.headerTitle == "Now playing" || payload.headerTitle == "Music player") &&
                        contextLabels.isEmpty() &&
                        !dialogOpen
                    ) {
                        val coverBmp = extractedRowIcons[0]
                        if (coverBmp != null && !coverBmp.isRecycled) {
                            val topY = 54f + 66f
                            val coverSz = 192f
                            val coverX = (fbWidth - coverSz) * 0.5f
                            val coverY = topY + 14f
                            val sx = cw / fbWidth.toFloat()
                            val sy = ch / fbHeight.toFloat()
                            val corner = 28f * kotlin.math.min(sx, sy)
                            iconDstRect.set(
                                coverX * sx,
                                coverY * sy,
                                (coverX + coverSz) * sx,
                                (coverY + coverSz) * sy
                            )
                            val save = nc.save()
                            val clipPath = android.graphics.Path().apply {
                                addRoundRect(iconDstRect, corner, corner, android.graphics.Path.Direction.CW)
                            }
                            nc.clipPath(clipPath)
                            val bw = coverBmp.width.toFloat().coerceAtLeast(1f)
                            val bh = coverBmp.height.toFloat().coerceAtLeast(1f)
                            val fit = kotlin.math.max(iconDstRect.width() / bw, iconDstRect.height() / bh)
                            val dw = bw * fit
                            val dh = bh * fit
                            val dl = iconDstRect.centerX() - dw * 0.5f
                            val dt = iconDstRect.centerY() - dh * 0.5f
                            nc.drawBitmap(coverBmp, null, RectF(dl, dt, dl + dw, dt + dh), paint)
                            nc.restoreToCount(save)
                            iconBorderPaint.strokeWidth = (2f * kotlin.math.min(sx, sy)).coerceAtLeast(1f)
                            nc.drawRoundRect(iconDstRect, corner, corner, iconBorderPaint)
                        }
                    } else if (payload.mode == 1 &&
                        contextLabels.isEmpty() &&
                        !dialogOpen &&
                        extractedRowIcons.isNotEmpty() &&
                        payload.rowLabels.isNotEmpty()
                    ) {
                        val count = payload.rowLabels.size
                        val sel = selectedIndex.coerceIn(0, count - 1)
                        val topY = 54f + 66f
                        val botY = fbHeight.toFloat() - 68f
                        val (maxVis, rowH, listStartY) = computeFbListMetrics(topY, botY)
                        var first = 0
                        if (sel >= maxVis) first = sel - maxVis + 1
                        if (first + maxVis > count) first = (count - maxVis).coerceAtLeast(0)
                        val hasScroll = count > maxVis
                        val rightPad = if (hasScroll) 22f else 12f
                        val isRtl = NokiaNativeBridge.settingsIsRtlLanguage(settings.language.code)
                        val sx = cw / fbWidth.toFloat()
                        val sy = ch / fbHeight.toFloat()
                        val minS = kotlin.math.min(sx, sy)
                        iconBorderPaint.strokeWidth = (1.6f * minS).coerceAtLeast(1f)
                        for (slot in 0 until maxVis) {
                            val idx = first + slot
                            if (idx >= count) break
                            val bmp = extractedRowIcons[idx] ?: continue
                            if (bmp.isRecycled) continue
                            val iconPath = payload.rowIconPaths.getOrNull(idx).orEmpty()
                            val rawIcon = payload.rowIcons.getOrNull(idx) ?: 0
                            val isVideoSlot = payload.headerTitle == "Videos" && rawIcon == NokiaRowIconIds.FILE_VIDEO
                            val isMediaArt = iconPath.startsWith("vid:") || iconPath.startsWith("aud:") || iconPath.startsWith("img:")
                            val slotW = if (isVideoSlot) 92f else 62f
                            val thumbW = if (isVideoSlot) 88f else 50f
                            val thumbH = if (isVideoSlot) 56f else 50f
                            val ry = listStartY + slot * rowH
                            val icx = if (isRtl) (fbWidth - rightPad - 16f - slotW * 0.5f) else (18f + slotW * 0.5f)
                            val icy = ry + rowH * 0.5f
                            val l = (icx - thumbW * 0.5f) * sx
                            val t = (icy - thumbH * 0.5f) * sy
                            val r = (icx + thumbW * 0.5f) * sx
                            val b = (icy + thumbH * 0.5f) * sy
                            val corner = (if (isVideoSlot) 11f else 9f) * minS
                            iconDstRect.set(l, t, r, b)
                            if (!isMediaArt) {
                                nc.drawRoundRect(iconDstRect, corner, corner, iconBgPaint)
                            }
                            val padPx = if (isMediaArt) 0f else (3f * minS)
                            val innerRect = RectF(l + padPx, t + padPx, r - padPx, b - padPx)
                            val save = nc.save()
                            val clipPath = android.graphics.Path().apply {
                                addRoundRect(innerRect, corner * if (isMediaArt) 1f else 0.7f, corner * if (isMediaArt) 1f else 0.7f, android.graphics.Path.Direction.CW)
                            }
                            nc.clipPath(clipPath)
                            val bw = bmp.width.toFloat().coerceAtLeast(1f)
                            val bh = bmp.height.toFloat().coerceAtLeast(1f)
                            val fit = if (isMediaArt) {
                                kotlin.math.max(innerRect.width() / bw, innerRect.height() / bh)
                            } else {
                                kotlin.math.min(innerRect.width() / bw, innerRect.height() / bh)
                            }
                            val dw = bw * fit
                            val dh = bh * fit
                            val dl = innerRect.centerX() - dw * 0.5f
                            val dt = innerRect.centerY() - dh * 0.5f
                            nc.drawBitmap(bmp, null, RectF(dl, dt, dl + dw, dt + dh), paint)
                            if (isVideoSlot || iconPath.startsWith("vid:")) {
                                val badgeR = 11f * minS
                                val cxPx = innerRect.centerX()
                                val cyPx = innerRect.centerY()
                                nc.drawCircle(cxPx, cyPx, badgeR, videoPlayBadgeFill)
                                val triPath = android.graphics.Path().apply {
                                    moveTo(cxPx - 3.6f * minS, cyPx - 5.5f * minS)
                                    lineTo(cxPx + 5.8f * minS, cyPx)
                                    lineTo(cxPx - 3.6f * minS, cyPx + 5.5f * minS)
                                    close()
                                }
                                nc.drawPath(triPath, videoPlayTrianglePaint)
                            }
                            nc.restoreToCount(save)
                            nc.drawRoundRect(iconDstRect, corner, corner, iconBorderPaint)
                        }
                    }
                }
            }
        }

        // Transparent touch targets mapped over the taller C++20 softkey bar (minimum 48.dp)
        if (payload.mode != 6 && (!isVideoScreen || isVideoHudVisible || contextLabels.isNotEmpty() || dialogOpen)) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(if (isVideoLandscape) 48.dp else 52.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("cpp_fb_soft_left")
                        .clickable(
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Left softkey"
                        ) { onKeyPress(S40Key.SOFT_LEFT) }
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("cpp_fb_soft_center")
                        .clickable(
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Select"
                        ) { onKeyPress(S40Key.SELECT) }
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("cpp_fb_soft_right")
                        .clickable(
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = "Right softkey"
                        ) { onKeyPress(S40Key.SOFT_RIGHT) }
                )
            }
        }
    }
}
