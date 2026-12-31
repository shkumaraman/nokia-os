package com.example.browser.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.BrowserAddressEditorState
import com.example.browser.BrowserCursorKind
import com.example.browser.BrowserFocusCandidate
import com.example.browser.BrowserFocusHighlight
import com.example.browser.BrowserPageInfoState
import com.example.browser.BrowserPointerState
import com.example.browser.BrowserSelectionState
import com.example.browser.BrowserTabState
import com.example.browser.NokiaBrowserFacade
import com.example.data.BookmarkEntity
import com.example.engine.FileStorageEngine
import com.example.engine.S40Settings
import com.example.texteditor.TextEditorState
import com.example.ui.S40ListRow
import com.example.ui.S40TextEditorField
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import kotlinx.coroutines.delay
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NokiaBrowserAddressBarScreen(
    editorState: BrowserAddressEditorState,
    bookmarks: List<BookmarkEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    textEditorState: TextEditorState? = null,
    inputModeBadge: String? = null
) {
    val suggestions = remember(editorState.text, bookmarks) {
        val q = editorState.text.trim().lowercase(Locale.US)
        bookmarks.filter {
            q.isEmpty() || it.title.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
        }.distinctBy { it.url }.take(6)
    }
    val listState = rememberLazyListState()
    val safeIdx = if (suggestions.isEmpty()) 0 else selectedIndex.coerceIn(0, suggestions.lastIndex)
    LaunchedEffect(safeIdx, suggestions.size) {
        if (suggestions.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Address / Search",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = settings.theme.textPrimary
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(settings.theme.accent.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = inputModeBadge ?: editorState.inputMode.badge,
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = settings.theme.accent,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        val previewText = buildString {
            append(textEditorState?.text ?: editorState.text)
            if (editorState.t9Digits.isNotEmpty()) {
                append(editorState.t9Candidates.getOrNull(editorState.t9CandidateIndex) ?: editorState.t9Digits)
            }
        }
        val effectiveFieldState = if (textEditorState != null && editorState.t9Digits.isEmpty()) {
            textEditorState
        } else {
            TextEditorState(
                text = previewText,
                caret = previewText.length,
                anchor = previewText.length
            )
        }
        S40TextEditorField(
            state = effectiveFieldState,
            label = "",
            placeholder = "Type URL or search...",
            theme = settings.theme,
            focused = true,
            singleLine = false,
            mono = true,
            fontSize = 12.5.sp,
            highContrastFocus = settings.a11yHighContrastFocus,
            highContrastSelection = settings.a11ySelectionHighlight,
            modifier = Modifier.background(Color.White, RoundedCornerShape(8.dp))
        )

        if (editorState.t9Candidates.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(settings.theme.accent.copy(alpha = 0.10f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                editorState.t9Candidates.take(4).forEachIndexed { idx, word ->
                    val active = idx == editorState.t9CandidateIndex
                    Text(
                        text = word,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (active) settings.theme.accent else settings.theme.textSecondary
                    )
                }
            }
        }

        if (suggestions.isNotEmpty()) {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                itemsIndexed(suggestions) { idx, item ->
                    S40ListRow(
                        title = item.title,
                        subtitle = item.url.removePrefix("https://"),
                        selected = idx == safeIdx && editorState.text.isEmpty(),
                        theme = settings.theme,
                        fontScale = settings.fontScale
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
    }
}

/**
 * Dual-mode Nokia OS browser viewport.
 *
 * 1. Priority: Native C++20 Chromium/CEF wrapper (`libnokia_chromium_content.so`) exporting
 *    `nokia_chromium_get_api_v1` via `ChromiumDynamicLoader` (renders live RGBA frames).
 * 2. Fallback on Android APK: System `Android WebView` (`NokiaAndroidWebViewFallback`) when
 *    no native Chromium binary is bundled — auto-bypassed as soon as `.so` is present.
 */
@Composable
fun NokiaWebViewportScreen(
    url: String,
    settings: S40Settings,
    focusHighlight: BrowserFocusHighlight,
    pageInfo: BrowserPageInfoState,
    tabs: List<BrowserTabState>,
    scrollDelta: Triple<Int, Int, Int>,
    scrollEdgeEvent: Pair<Int, Boolean>,
    activateEvent: Int,
    backEvent: Int,
    forwardEvent: Int,
    reloadEvent: Int,
    stopEvent: Int,
    loadUrlEvent: Pair<Int, String> = 0 to "",
    injectTextEvent: Pair<Int, String> = 0 to "",
    pointerState: BrowserPointerState = BrowserPointerState(),
    selectionState: BrowserSelectionState = BrowserSelectionState(),
    readSelectionEvent: Int = 0,
    pasteIntoPageEvent: Pair<Int, String> = 0 to "",
    inspectPointerEvent: Int = 0,
    focusInputEvent: Int = 0,
    isUrlBarFocused: Boolean = false,
    isMailApp: Boolean = false,
    onUrlBarClick: () -> Unit = {},
    onScrollYChanged: (Int) -> Unit = {},
    onSelectionAndCaretUpdate: (hasSelection: Boolean, selectedText: String, isEditable: Boolean, linkHref: String) -> Unit = { _, _, _, _ -> },
    onPointerHoverResult: (tag: String, label: String, href: String, isEditable: Boolean, isInteractive: Boolean, rx: Float, ry: Float, rw: Float, rh: Float) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onSelectionReadResult: (String) -> Unit = {},
    onUrlChanged: (String) -> Unit,
    onNavigationMeta: (
        url: String,
        title: String?,
        progress: Int?,
        isLoading: Boolean?,
        sslWarning: String?,
        errorText: String?,
        canGoBack: Boolean?,
        canGoForward: Boolean?
    ) -> Unit,
    onFocusNodesScanned: (List<BrowserFocusCandidate>) -> Unit,
    onDownloadRequested: (fileName: String, url: String, mime: String, sizeBytes: Long, referer: String, userAgent: String) -> Unit,
    onEditableActivated: (fieldLabel: String, initialValue: String, htmlInputType: String) -> Unit = { _, _, _ -> },
    onOpenConnectivity: () -> Unit
) {
    // Keep binary compatibility with callers
    @Suppress("UNUSED_EXPRESSION")
    listOf(tabs, selectionState, onOpenConnectivity)

    val context = LocalContext.current
    val density = LocalDensity.current
    val addr = remember(url, settings.configTlsRequired) {
        NokiaBrowserFacade.normalizeInput(url, settings)
    }
    var chromiumReady by remember { mutableStateOf(NokiaBrowserFacade.isChromiumContentApiActive) }

    val frameReadySeq by NokiaBrowserFacade.frameReadySeq.collectAsState()
    val nativeEditableEvent by NokiaBrowserFacade.nativeEditableEvent.collectAsState()
    val nativeSelectionEvent by NokiaBrowserFacade.nativeSelectionEvent.collectAsState()
    val nativeDownloadEvent by NokiaBrowserFacade.nativeDownloadEvent.collectAsState()

    var lastLoadSeq by remember { mutableIntStateOf(loadUrlEvent.first) }
    var lastBackSeq by remember { mutableIntStateOf(backEvent) }
    var lastFwdSeq by remember { mutableIntStateOf(forwardEvent) }
    var lastReloadSeq by remember { mutableIntStateOf(reloadEvent) }
    var lastStopSeq by remember { mutableIntStateOf(stopEvent) }
    var lastScrollSeq by remember { mutableIntStateOf(scrollDelta.first) }
    var lastEdgeSeq by remember { mutableIntStateOf(scrollEdgeEvent.first) }
    var lastActivateSeq by remember { mutableIntStateOf(activateEvent) }
    var lastFocusInputSeq by remember { mutableIntStateOf(focusInputEvent) }
    var lastInjectSeq by remember { mutableIntStateOf(injectTextEvent.first) }
    var lastPasteSeq by remember { mutableIntStateOf(pasteIntoPageEvent.first) }
    var lastReadSelSeq by remember { mutableIntStateOf(readSelectionEvent) }
    var lastInspectSeq by remember { mutableIntStateOf(inspectPointerEvent) }
    var lastEditableSeq by remember { mutableIntStateOf(nativeEditableEvent.seq) }
    var lastNativeSelSeq by remember { mutableIntStateOf(nativeSelectionEvent.seq) }
    var lastNativeDlSeq by remember { mutableIntStateOf(nativeDownloadEvent.seq) }
    var frameBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(chromiumReady) {
        if (chromiumReady) {
            val dlDir = runCatching {
                FileStorageEngine.folderDir(context, "Downloads").absolutePath
            }.getOrNull()
            if (!dlDir.isNullOrBlank()) {
                NokiaBrowserFacade.setDownloadDirNative(dlDir)
            }
            if (NokiaBrowserFacade.navigateNative(addr)) {
                onUrlChanged(addr)
            }
        }
    }

    LaunchedEffect(loadUrlEvent.first) {
        if (loadUrlEvent.first != lastLoadSeq) {
            lastLoadSeq = loadUrlEvent.first
            val target = NokiaBrowserFacade.normalizeInput(loadUrlEvent.second, settings)
            if (chromiumReady) {
                NokiaBrowserFacade.navigateNative(target)
                onUrlChanged(target)
            }
        }
    }
    LaunchedEffect(backEvent) {
        if (backEvent != lastBackSeq) {
            lastBackSeq = backEvent
            if (chromiumReady) NokiaBrowserFacade.goBackNative()
        }
    }
    LaunchedEffect(forwardEvent) {
        if (forwardEvent != lastFwdSeq) {
            lastFwdSeq = forwardEvent
            if (chromiumReady) NokiaBrowserFacade.goForwardNative()
        }
    }
    LaunchedEffect(reloadEvent) {
        if (reloadEvent != lastReloadSeq) {
            lastReloadSeq = reloadEvent
            chromiumReady = NokiaBrowserFacade.isChromiumContentApiActive
            if (chromiumReady) {
                NokiaBrowserFacade.reloadNative()
            }
        }
    }
    LaunchedEffect(stopEvent) {
        if (stopEvent != lastStopSeq) {
            lastStopSeq = stopEvent
            if (chromiumReady) NokiaBrowserFacade.stopNative()
        }
    }
    LaunchedEffect(scrollDelta.first) {
        if (scrollDelta.first != lastScrollSeq) {
            lastScrollSeq = scrollDelta.first
            if (chromiumReady) {
                NokiaBrowserFacade.scrollByNative(scrollDelta.second, scrollDelta.third)
                delay(120L)
                NokiaBrowserFacade.scanFocusNodesNative()
            }
        }
    }
    LaunchedEffect(scrollEdgeEvent.first) {
        if (scrollEdgeEvent.first != lastEdgeSeq) {
            lastEdgeSeq = scrollEdgeEvent.first
            if (chromiumReady) {
                NokiaBrowserFacade.scrollToEdgeNative(scrollEdgeEvent.second)
                delay(120L)
                NokiaBrowserFacade.scanFocusNodesNative()
            }
        }
    }
    LaunchedEffect(activateEvent) {
        if (activateEvent != lastActivateSeq) {
            lastActivateSeq = activateEvent
            if (chromiumReady) {
                val xNorm = if (pointerState.isVisible) pointerState.normX else (focusHighlight.normX + focusHighlight.normW * 0.5f)
                val yNorm = if (pointerState.isVisible) pointerState.normY else (focusHighlight.normY + focusHighlight.normH * 0.5f)
                NokiaBrowserFacade.activateNodeNative(focusHighlight.nodeId, xNorm, yNorm)
            }
        }
    }
    LaunchedEffect(focusInputEvent) {
        if (focusInputEvent != lastFocusInputSeq) {
            lastFocusInputSeq = focusInputEvent
            if (chromiumReady) {
                val xNorm = if (pointerState.isVisible) pointerState.normX else (focusHighlight.normX + focusHighlight.normW * 0.5f)
                val yNorm = if (pointerState.isVisible) pointerState.normY else (focusHighlight.normY + focusHighlight.normH * 0.5f)
                NokiaBrowserFacade.activateNodeNative(focusHighlight.nodeId, xNorm, yNorm)
            }
        }
    }
    LaunchedEffect(injectTextEvent.first) {
        if (injectTextEvent.first != lastInjectSeq) {
            lastInjectSeq = injectTextEvent.first
            if (chromiumReady) {
                NokiaBrowserFacade.injectTextNative(injectTextEvent.second, replaceAll = true)
            }
        }
    }
    LaunchedEffect(pasteIntoPageEvent.first) {
        if (pasteIntoPageEvent.first != lastPasteSeq) {
            lastPasteSeq = pasteIntoPageEvent.first
            if (chromiumReady) {
                NokiaBrowserFacade.injectTextNative(pasteIntoPageEvent.second, replaceAll = false)
            }
        }
    }
    LaunchedEffect(readSelectionEvent) {
        if (readSelectionEvent != lastReadSelSeq) {
            lastReadSelSeq = readSelectionEvent
            if (chromiumReady) {
                NokiaBrowserFacade.readSelectionNative()
            }
        }
    }
    LaunchedEffect(inspectPointerEvent) {
        if (inspectPointerEvent != lastInspectSeq) {
            lastInspectSeq = inspectPointerEvent
            if (chromiumReady) {
                NokiaBrowserFacade.inspectAtPointerNative(pointerState.normX, pointerState.normY)
            }
        }
    }
    LaunchedEffect(chromiumReady, pointerState.normX, pointerState.normY, pointerState.isVisible) {
        if (chromiumReady && pointerState.isVisible) {
            delay(50L)
            NokiaBrowserFacade.inspectAtPointerNative(pointerState.normX, pointerState.normY)
        }
    }
    LaunchedEffect(nativeEditableEvent.seq) {
        if (nativeEditableEvent.seq != lastEditableSeq) {
            lastEditableSeq = nativeEditableEvent.seq
            if (chromiumReady) {
                onEditableActivated(
                    nativeEditableEvent.fieldLabel,
                    nativeEditableEvent.initialValue,
                    nativeEditableEvent.htmlInputType
                )
            }
        }
    }
    LaunchedEffect(nativeSelectionEvent.seq) {
        if (nativeSelectionEvent.seq != lastNativeSelSeq) {
            lastNativeSelSeq = nativeSelectionEvent.seq
            if (chromiumReady) {
                val sel = nativeSelectionEvent.selectedText
                onSelectionReadResult(sel)
                onSelectionAndCaretUpdate(sel.isNotEmpty(), sel, pointerState.hoveredIsEditable, pointerState.hoveredHref)
            }
        }
    }
    LaunchedEffect(nativeDownloadEvent.seq) {
        if (nativeDownloadEvent.seq != lastNativeDlSeq) {
            lastNativeDlSeq = nativeDownloadEvent.seq
            if (chromiumReady) {
                onDownloadRequested(
                    nativeDownloadEvent.fileName,
                    nativeDownloadEvent.url,
                    nativeDownloadEvent.mimeType,
                    nativeDownloadEvent.sizeBytes,
                    nativeDownloadEvent.referer,
                    nativeDownloadEvent.userAgent
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .testTag("chromium_viewport_root")
    ) {
        if (!isMailApp) {
            val isHttps = addr.lowercase(Locale.US).startsWith("https://")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(settings.theme.softkeyBgTop)
                    .border(
                        width = if (isUrlBarFocused) 1.5.dp else 0.5.dp,
                        color = if (isUrlBarFocused) settings.theme.accent else settings.theme.dividerColor
                    )
                    .clickable(onClick = onUrlBarClick)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("browser_url_bar"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isHttps) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    contentDescription = if (isHttps) "HTTPS" else "HTTP",
                    tint = if (isHttps) Color(0xFF16A34A) else Color(0xFFD97706),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = addr.removePrefix("https://").removePrefix("http://"),
                    fontFamily = S40Mono,
                    fontSize = 11.sp,
                    color = settings.theme.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (chromiumReady) "CR" else "WV",
                    fontFamily = S40Mono,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (chromiumReady) Color(0xFF16A34A) else settings.theme.accent
                )
            }
        }

        if (pageInfo.isLoading) {
            LinearProgressIndicator(
                progress = { (pageInfo.progress.coerceIn(0, 100)) / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = settings.theme.accent,
                trackColor = Color.Transparent
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val vpW = with(density) { maxWidth.toPx().roundToInt() }.coerceAtLeast(128)
            val vpH = with(density) { maxHeight.toPx().roundToInt() }.coerceAtLeast(160)

            LaunchedEffect(chromiumReady, vpW, vpH, density.density) {
                NokiaBrowserFacade.setViewport(vpW, vpH, density.density)
                if (!chromiumReady) {
                    frameBitmap = null
                }
            }

            if (chromiumReady) {
                val rgba = remember(vpW, vpH) { ByteArray(vpW * vpH * 4) }
                val bmpA = remember(vpW, vpH) { Bitmap.createBitmap(vpW, vpH, Bitmap.Config.ARGB_8888) }
                val bmpB = remember(vpW, vpH) { Bitmap.createBitmap(vpW, vpH, Bitmap.Config.ARGB_8888) }
                var useA by remember(vpW, vpH) { mutableStateOf(true) }

                LaunchedEffect(chromiumReady, vpW, vpH, frameReadySeq) {
                    if (!chromiumReady) return@LaunchedEffect
                    if (NokiaBrowserFacade.copyFrameRgba(rgba, vpW, vpH)) {
                        val target = if (useA) bmpA else bmpB
                        target.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
                        target.prepareToDraw()
                        frameBitmap = target
                        useA = !useA
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    val bmp = frameBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Chromium webpage",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(vpW, vpH) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val change = ev.changes.firstOrNull() ?: continue
                                            val nx = (change.position.x / vpW.toFloat()).coerceIn(0f, 1f)
                                            val ny = (change.position.y / vpH.toFloat()).coerceIn(0f, 1f)
                                            val kind = when (ev.type) {
                                                PointerEventType.Press -> 1
                                                PointerEventType.Release -> 2
                                                else -> 0
                                            }
                                            NokiaBrowserFacade.sendPointerEvent(nx, ny, kind)
                                        }
                                    }
                                }
                                .testTag("chromium_live_frame")
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = null,
                                tint = settings.theme.accent,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Chromium Ready",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = settings.theme.textPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Waiting for first RGBA frame from libnokia_chromium_content.so",
                                fontSize = 11.sp,
                                color = settings.theme.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    NokiaBrowserViewportOverlay(
                        settings = settings,
                        focusHighlight = focusHighlight,
                        pageInfo = pageInfo,
                        pointerState = pointerState,
                        viewportWidthPx = vpW.toFloat(),
                        viewportHeightPx = vpH.toFloat()
                    )
                }
            } else {
                NokiaAndroidWebViewFallback(
                    initialUrl = addr,
                    settings = settings,
                    focusHighlight = focusHighlight,
                    pageInfo = pageInfo,
                    scrollDelta = scrollDelta,
                    scrollEdgeEvent = scrollEdgeEvent,
                    activateEvent = activateEvent,
                    backEvent = backEvent,
                    forwardEvent = forwardEvent,
                    reloadEvent = reloadEvent,
                    stopEvent = stopEvent,
                    loadUrlEvent = loadUrlEvent,
                    injectTextEvent = injectTextEvent,
                    pointerState = pointerState,
                    readSelectionEvent = readSelectionEvent,
                    pasteIntoPageEvent = pasteIntoPageEvent,
                    inspectPointerEvent = inspectPointerEvent,
                    focusInputEvent = focusInputEvent,
                    isMailApp = isMailApp,
                    onScrollYChanged = onScrollYChanged,
                    onSelectionAndCaretUpdate = onSelectionAndCaretUpdate,
                    onPointerHoverResult = onPointerHoverResult,
                    onSelectionReadResult = onSelectionReadResult,
                    onUrlChanged = onUrlChanged,
                    onNavigationMeta = onNavigationMeta,
                    onFocusNodesScanned = onFocusNodesScanned,
                    onDownloadRequested = onDownloadRequested,
                    onEditableActivated = onEditableActivated
                )
            }
        }
    }
}

@Composable
internal fun NokiaBrowserViewportOverlay(
    settings: S40Settings,
    focusHighlight: BrowserFocusHighlight,
    pageInfo: BrowserPageInfoState,
    pointerState: BrowserPointerState,
    viewportWidthPx: Float,
    viewportHeightPx: Float
) {
    val density = LocalDensity.current
    val cursorKind = remember(pageInfo.isLoading, pointerState) {
        NokiaBrowserFacade.resolveCursorKind(pageInfo.isLoading, pointerState)
    }

    if (!pointerState.isVisible && focusHighlight.isVisible) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = focusHighlight.normX.coerceIn(0f, 1f) * size.width
            val top = focusHighlight.normY.coerceIn(0f, 1f) * size.height
            val w = (focusHighlight.normW.coerceIn(0f, 1f) * size.width).coerceAtLeast(8.dp.toPx())
            val h = (focusHighlight.normH.coerceIn(0f, 1f) * size.height).coerceAtLeast(8.dp.toPx())
            drawRect(
                color = settings.theme.accent,
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(w, h),
                style = Stroke(width = if (settings.a11yHighContrastFocus) 3.dp.toPx() else 2.dp.toPx())
            )
        }
    }

    if (pointerState.isVisible) {
        val cursorDp = 28.dp
        val tipPadPx = with(density) { 2.dp.toPx() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
        ) {
            Canvas(
                modifier = Modifier
                    .offset {
                        val halfPx = (cursorDp.toPx() * 0.5f)
                        val ox = if (cursorKind == BrowserCursorKind.ARROW) tipPadPx else halfPx
                        val oy = if (cursorKind == BrowserCursorKind.ARROW) tipPadPx else halfPx
                        IntOffset(
                            x = (viewportWidthPx * pointerState.normX.coerceIn(0f, 1f) - ox).roundToInt(),
                            y = (viewportHeightPx * pointerState.normY.coerceIn(0f, 1f) - oy).roundToInt()
                        )
                    }
                    .size(cursorDp)
            ) {
                val w = size.width
                val h = size.height
                when (cursorKind) {
                    BrowserCursorKind.TEXT_IBEAM -> {
                        val strokeW = (w * 0.095f).coerceAtLeast(2.2f)
                        val capW = w * 0.34f
                        val cx = w * 0.5f
                        val yTop = h * 0.14f
                        val yBot = h * 0.86f
                        drawLine(Color.White, Offset(cx, yTop), Offset(cx, yBot), strokeWidth = strokeW * 1.9f)
                        drawLine(Color.White, Offset(cx - capW * 0.5f, yTop), Offset(cx + capW * 0.5f, yTop), strokeWidth = strokeW * 1.7f)
                        drawLine(Color.White, Offset(cx - capW * 0.5f, yBot), Offset(cx + capW * 0.5f, yBot), strokeWidth = strokeW * 1.7f)
                        drawLine(Color(0xFF0F172A), Offset(cx, yTop), Offset(cx, yBot), strokeWidth = strokeW)
                        drawLine(Color(0xFF0F172A), Offset(cx - capW * 0.5f, yTop), Offset(cx + capW * 0.5f, yTop), strokeWidth = strokeW * 0.85f)
                        drawLine(Color(0xFF0F172A), Offset(cx - capW * 0.5f, yBot), Offset(cx + capW * 0.5f, yBot), strokeWidth = strokeW * 0.85f)
                    }
                    BrowserCursorKind.HAND_POINTER -> {
                        val c = Offset(w * 0.5f, h * 0.5f)
                        val r = w * 0.30f
                        drawCircle(Color.Black.copy(alpha = 0.28f), radius = r * 1.08f, center = Offset(c.x, c.y + h * 0.04f))
                        drawCircle(settings.theme.accent, radius = r, center = c)
                        drawCircle(Color.White, radius = r, center = c, style = Stroke(width = w * 0.10f))
                        drawCircle(Color.White, radius = r * 0.32f, center = c)
                    }
                    BrowserCursorKind.LOADING_SPINNER -> {
                        val c = Offset(w * 0.5f, h * 0.5f)
                        val r = w * 0.32f
                        drawCircle(Color.White.copy(alpha = 0.8f), radius = r, center = c, style = Stroke(width = w * 0.14f))
                        drawCircle(settings.theme.accent, radius = r, center = c, style = Stroke(width = w * 0.09f))
                    }
                    else -> {
                        val shadowShift = Offset(w * 0.05f, h * 0.06f)
                        fun arrowPath(shift: Offset = Offset.Zero) = Path().apply {
                            moveTo(w * 0.08f + shift.x, h * 0.06f + shift.y)
                            lineTo(w * 0.08f + shift.x, h * 0.82f + shift.y)
                            lineTo(w * 0.27f + shift.x, h * 0.63f + shift.y)
                            lineTo(w * 0.43f + shift.x, h * 0.93f + shift.y)
                            lineTo(w * 0.56f + shift.x, h * 0.87f + shift.y)
                            lineTo(w * 0.40f + shift.x, h * 0.57f + shift.y)
                            lineTo(w * 0.66f + shift.x, h * 0.57f + shift.y)
                            close()
                        }
                        drawPath(arrowPath(shadowShift), color = Color.Black.copy(alpha = 0.35f))
                        val p = arrowPath()
                        drawPath(p, color = Color.White)
                        drawPath(p, color = Color(0xFF0F172A), style = Stroke(width = (w * 0.075f).coerceAtLeast(2.0f)))
                    }
                }
            }
        }
    }
}

internal fun parseFocusCandidatesJson(rawJson: String?): List<BrowserFocusCandidate> =
    NokiaBrowserFacade.parseFocusJsonArray(rawJson)

internal fun decodeJsJsonString(raw: String?): String? =
    NokiaBrowserFacade.decodeJsonString(raw)
