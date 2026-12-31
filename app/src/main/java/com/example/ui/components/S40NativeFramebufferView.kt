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
    onTapScreen: (() -> Unit)? = null,
    onUserActivity: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val fbWidth = 480
    val fbHeight = 600
    val fbBitmap = remember {
        Bitmap.createBitmap(fbWidth, fbHeight, Bitmap.Config.ARGB_8888)
    }
    val paint = remember {
        Paint().apply {
            isFilterBitmap = true
            isAntiAlias = true
            isDither = false
        }
    }
    val srcRect = remember { Rect(0, 0, fbWidth, fbHeight) }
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
            val map = withContext(Dispatchers.IO) {
                buildMap {
                    for (i in paths.indices) {
                        val p = paths[i]
                        if (p.isNotBlank()) {
                            JarIconExtractor.getIcon(p)?.let { bmp ->
                                if (!bmp.isRecycled) put(i, bmp)
                            }
                        }
                    }
                }
            }
            value = keySnapshot to map
        }
    }
    val extractedRowIcons = if (loadedRowIcons.first == iconPathsKey) loadedRowIcons.second else emptyMap()

    val context = LocalContext.current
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
    val latestOnTapScreen by rememberUpdatedState(onTapScreen)
    val latestOnUserActivity by rememberUpdatedState(onUserActivity)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("cpp_framebuffer_surface")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (size.width <= 0 || size.height <= 0) return@detectTapGestures
                        if (latestOnTapScreen == null) {
                            latestOnUserActivity()
                        }
                        val fx = (offset.x / size.width.toFloat()) * fbWidth.toFloat()
                        val fy = (offset.y / size.height.toFloat()) * fbHeight.toFloat()
                        val botY = fbHeight.toFloat() - 68f // height - softH

                        if (latestContextSize > 0) {
                            if (fy >= botY) return@detectTapGestures
                            val count = latestContextSize
                            val sel = latestContextSelected.coerceIn(0, count - 1)
                            val maxVis = kotlin.math.min(5, count)
                            val rowH = 64f
                            val padY = 10f
                            val cardH = maxVis * rowH + padY * 2f
                            val cardW = 370f
                            val cardX = 14f
                            val cardY = kotlin.math.max(54f, botY - cardH - 10f)
                            if (fx in cardX..(cardX + cardW) && fy in cardY..(cardY + cardH)) {
                                val listStartY = cardY + padY
                                if (fy >= listStartY) {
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
                        val topY = if (p.mode == 3 && p.headerTitle.isEmpty() && (p.heroDarkSurface || p.heroStatus == "DIALER" || p.heroStatus == "ALARM_RINGING")) 50f else (50f + 66f)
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
                            val padX = 14f
                            val cellW = (fbWidth - padX * 2f) / 7f
                            val gridTop = topY + 42f
                            val cal = java.util.Calendar.getInstance().apply {
                                set(java.util.Calendar.YEAR, p.calYear)
                                set(java.util.Calendar.MONTH, p.calMonth.coerceIn(0, 11))
                                set(java.util.Calendar.DAY_OF_MONTH, 1)
                            }
                            val dim = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
                            val sun0 = cal.get(java.util.Calendar.DAY_OF_WEEK) - 1 // 0=Sun..6=Sat
                            val firstDow = (sun0 + 6) % 7 // 0=Mon..6=Sun
                            val weeks = (firstDow + dim + 6) / 7
                            val cellH = if (weeks >= 6) 40f else 46f
                            if (fy >= gridTop && fy < gridTop + weeks * cellH && fx >= padX && fx < fbWidth - padX) {
                                val col = ((fx - padX) / cellW).toInt().coerceIn(0, 6)
                                val row = ((fy - gridTop) / cellH).toInt().coerceIn(0, weeks - 1)
                                val day = row * 7 + col - firstDow + 1
                                if (day in 1..dim) latestOnSelectCalDay(day)
                            } else {
                                val listTop = gridTop + weeks * cellH + 10f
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

                        // Modern Music Player direct touch controls (seekbar + 5 transport icons)
                        if (p.mode == 3 && p.headerTitle == "Music player") {
                            val sidePad = 20f
                            val pbW = fbWidth - sidePad * 2f
                            if (fy in (topY + 260f)..(topY + 308f) && fx in (sidePad - 8f)..(fbWidth - sidePad + 8f)) {
                                val frac = ((fx - sidePad) / pbW).coerceIn(0f, 1f)
                                latestOnMusicSeekFraction?.invoke(frac)
                                return@detectTapGestures
                            }
                            val ctrlCy = botY - 52f
                            if (fy in (ctrlCy - 40f)..(ctrlCy + 40f)) {
                                val cx = fbWidth * 0.5f
                                val outerStep = 158f
                                val innerStep = 86f
                                val action = when {
                                    kotlin.math.abs(fx - (cx - outerStep)) <= 36f -> "shuffle"
                                    kotlin.math.abs(fx - (cx - innerStep)) <= 34f -> "prev"
                                    kotlin.math.abs(fx - cx) <= 42f -> "play_pause"
                                    kotlin.math.abs(fx - (cx + innerStep)) <= 34f -> "next"
                                    kotlin.math.abs(fx - (cx + outerStep)) <= 36f -> "repeat"
                                    else -> null
                                }
                                if (action != null) {
                                    latestOnMusicAction?.invoke(action)
                                    return@detectTapGestures
                                }
                            }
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
                                "Live Radio", "Music player", "Stopwatch" -> kotlin.math.min(totalH - 148f, 260f)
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
                wallpaperBitmap = activeWallpaperBitmap
            )
            if (rendered && !fbBitmap.isRecycled) {
                val cw = size.width
                val ch = size.height
                dstRect.set(0, 0, cw.toInt(), ch.toInt())
                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    nc.drawBitmap(fbBitmap, srcRect, dstRect, paint)
                    if (payload.mode == 1 &&
                        contextLabels.isEmpty() &&
                        !dialogOpen &&
                        extractedRowIcons.isNotEmpty() &&
                        payload.rowLabels.isNotEmpty()
                    ) {
                        val count = payload.rowLabels.size
                        val sel = selectedIndex.coerceIn(0, count - 1)
                        val topY = 50f + 66f
                        val botY = fbHeight.toFloat() - 68f
                        val (maxVis, rowH, listStartY) = computeFbListMetrics(topY, botY)
                        var first = 0
                        if (sel >= maxVis) first = sel - maxVis + 1
                        if (first + maxVis > count) first = (count - maxVis).coerceAtLeast(0)
                        val hasScroll = count > maxVis
                        val rightPad = if (hasScroll) 22f else 12f
                        val isRtl = NokiaNativeBridge.settingsIsRtlLanguage(settings.language.code)
                        val iconSz = 50f
                        val sx = cw / fbWidth.toFloat()
                        val sy = ch / fbHeight.toFloat()
                        val corner = 9f * kotlin.math.min(sx, sy)
                        iconBorderPaint.strokeWidth = (1.6f * kotlin.math.min(sx, sy)).coerceAtLeast(1f)
                        for (slot in 0 until maxVis) {
                            val idx = first + slot
                            if (idx >= count) break
                            val bmp = extractedRowIcons[idx] ?: continue
                            if (bmp.isRecycled) continue
                            val ry = listStartY + slot * rowH
                            val icx = if (isRtl) (fbWidth - rightPad - 16f - iconSz * 0.5f) else (18f + iconSz * 0.5f)
                            val icy = ry + rowH * 0.5f
                            val l = (icx - iconSz * 0.5f) * sx
                            val t = (icy - iconSz * 0.5f) * sy
                            val r = (icx + iconSz * 0.5f) * sx
                            val b = (icy + iconSz * 0.5f) * sy
                            iconDstRect.set(l, t, r, b)
                            nc.drawRoundRect(iconDstRect, corner, corner, iconBgPaint)
                            val padPx = 3f * kotlin.math.min(sx, sy)
                            val innerRect = RectF(l + padPx, t + padPx, r - padPx, b - padPx)
                            val save = nc.save()
                            val clipPath = android.graphics.Path().apply {
                                addRoundRect(innerRect, corner * 0.7f, corner * 0.7f, android.graphics.Path.Direction.CW)
                            }
                            nc.clipPath(clipPath)
                            val bw = bmp.width.toFloat().coerceAtLeast(1f)
                            val bh = bmp.height.toFloat().coerceAtLeast(1f)
                            val fit = kotlin.math.min(innerRect.width() / bw, innerRect.height() / bh)
                            val dw = bw * fit
                            val dh = bh * fit
                            val dl = innerRect.centerX() - dw * 0.5f
                            val dt = innerRect.centerY() - dh * 0.5f
                            nc.drawBitmap(bmp, null, RectF(dl, dt, dl + dw, dt + dh), paint)
                            nc.restoreToCount(save)
                            nc.drawRoundRect(iconDstRect, corner, corner, iconBorderPaint)
                        }
                    }
                }
            }
        }

        // Transparent touch targets mapped over the taller C++20 softkey bar (minimum 48.dp)
        if (payload.mode != 6) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(52.dp)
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
