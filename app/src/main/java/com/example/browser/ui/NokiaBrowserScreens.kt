package com.example.browser.ui

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.BrowserAddressEditorState
import com.example.browser.BrowserFocusCandidate
import com.example.browser.BrowserFocusHighlight
import com.example.browser.BrowserPageInfoState
import com.example.browser.BrowserPointerState
import com.example.browser.BrowserSelectionState
import com.example.browser.BrowserTabState
import com.example.browser.NokiaBrowserFacade
import com.example.data.BookmarkEntity
import com.example.engine.S40Settings
import com.example.texteditor.TextEditorState
import com.example.ui.S40ListRow
import com.example.ui.S40TextEditorField
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import kotlinx.coroutines.delay
import org.json.JSONArray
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
 * Pure OS Chromium viewport — zero Android WebView dependency.
 *
 * When a native Chromium/CEF wrapper (`libnokia_chromium_content.so`) exporting
 * `nokia_chromium_get_api_v1` is attached via `ChromiumDynamicLoader`, this screen
 * pulls live RGBA frames from `ChromiumContentEngine::copyFrameRgba` and forwards
 * navigation & pointer events directly into C++20 `NokiaBrowserController`.
 *
 * When no native Chromium binary is bundled, it honestly displays the exact loader
 * diagnostic status and configured memory policy instead of faking a webpage.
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
    // Keep unused callback parameters referenced cleanly for binary compatibility with S40DisplayHost.
    @Suppress("UNUSED_EXPRESSION")
    listOf(
        focusHighlight, tabs, scrollDelta, scrollEdgeEvent, activateEvent, injectTextEvent,
        pointerState, selectionState, readSelectionEvent, pasteIntoPageEvent, inspectPointerEvent,
        focusInputEvent, onScrollYChanged, onSelectionAndCaretUpdate, onPointerHoverResult,
        onSelectionReadResult, onFocusNodesScanned, onDownloadRequested, onEditableActivated
    )

    val density = LocalDensity.current
    val addr = remember(url, settings.configTlsRequired) {
        NokiaBrowserFacade.normalizeInput(url, settings)
    }
    var chromiumReady by remember { mutableStateOf(NokiaBrowserFacade.isChromiumContentApiActive) }
    var loadStatus by remember { mutableStateOf(NokiaBrowserFacade.chromiumLoadStatus()) }
    val memoryPolicy = remember { NokiaBrowserFacade.memoryPolicySummary() }

    var lastLoadSeq by remember { mutableIntStateOf(loadUrlEvent.first) }
    var lastBackSeq by remember { mutableIntStateOf(backEvent) }
    var lastFwdSeq by remember { mutableIntStateOf(forwardEvent) }
    var lastReloadSeq by remember { mutableIntStateOf(reloadEvent) }
    var lastStopSeq by remember { mutableIntStateOf(stopEvent) }
    var frameBitmap by remember { mutableStateOf<Bitmap?>(null) }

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
            loadStatus = NokiaBrowserFacade.chromiumLoadStatus()
            if (chromiumReady) {
                NokiaBrowserFacade.reloadNative()
            } else {
                onNavigationMeta(addr, "Chromium Unbound", 0, false, null, loadStatus, false, false)
            }
        }
    }
    LaunchedEffect(stopEvent) {
        if (stopEvent != lastStopSeq) {
            lastStopSeq = stopEvent
            if (chromiumReady) NokiaBrowserFacade.stopNative()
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
                    text = if (chromiumReady) "CR" else "OFF",
                    fontFamily = S40Mono,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (chromiumReady) Color(0xFF16A34A) else Color(0xFFDC2626)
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
                    return@LaunchedEffect
                }
                val rgba = ByteArray(vpW * vpH * 4)
                val bmp = Bitmap.createBitmap(vpW, vpH, Bitmap.Config.ARGB_8888)
                while (chromiumReady) {
                    if (NokiaBrowserFacade.copyFrameRgba(rgba, vpW, vpH)) {
                        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
                        frameBitmap = bmp.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    delay(33L)
                }
            }

            if (chromiumReady) {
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
            } else {
                // Honest unbound OS Chromium screen (zero Android WebView fallback)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                        .testTag("chromium_unbound_panel"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudOff,
                        contentDescription = null,
                        tint = settings.theme.accent,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Chromium Engine Not Installed",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = settings.theme.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Android WebView has been removed. Nokia OS requires the native Chromium C ABI wrapper (libnokia_chromium_content.so).",
                        fontSize = 10.5.sp,
                        color = settings.theme.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(settings.theme.softkeyBgTop)
                            .border(0.8.dp, settings.theme.dividerColor, RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Memory,
                                contentDescription = null,
                                tint = settings.theme.accent,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Loader Status",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = settings.theme.textPrimary
                            )
                        }
                        Text(
                            text = loadStatus,
                            fontFamily = S40Mono,
                            fontSize = 9.5.sp,
                            color = settings.theme.textSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = memoryPolicy,
                            fontFamily = S40Mono,
                            fontSize = 9.sp,
                            color = settings.theme.textSecondary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(settings.theme.accent)
                                .clickable {
                                    chromiumReady = NokiaBrowserFacade.isChromiumContentApiActive
                                    loadStatus = NokiaBrowserFacade.chromiumLoadStatus()
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("chromium_retry_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Retry",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Check Again", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(settings.theme.dividerColor)
                                .clickable { onOpenConnectivity() }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("chromium_network_button")
                        ) {
                            Text("Network", fontSize = 11.sp, color = settings.theme.textPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

internal fun parseFocusCandidatesJson(rawJson: String?): List<BrowserFocusCandidate> {
    val clean = decodeJsJsonString(rawJson) ?: return emptyList()
    return try {
        val arr = JSONArray(clean)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    BrowserFocusCandidate(
                        nodeId = obj.optInt("id", i + 1),
                        tagName = obj.optString("tag", "A"),
                        label = obj.optString("label", ""),
                        href = obj.optString("href", ""),
                        normX = obj.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f),
                        normY = obj.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f),
                        normW = obj.optDouble("w", 0.0).toFloat().coerceIn(0f, 1f),
                        normH = obj.optDouble("h", 0.0).toFloat().coerceIn(0f, 1f),
                        isEditable = obj.optBoolean("edit", false)
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun decodeJsJsonString(raw: String?): String? {
    if (raw.isNullOrBlank() || raw == "null") return null
    return if (raw.startsWith("\"") && raw.endsWith("\"")) {
        runCatching { JSONArray("[$raw]").getString(0) }.getOrNull()
    } else {
        raw
    }
}
