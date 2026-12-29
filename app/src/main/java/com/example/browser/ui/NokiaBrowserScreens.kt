package com.example.browser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.BrowserAddressEditorState
import com.example.browser.BrowserClipboardPolicy
import com.example.browser.BrowserFocusCandidate
import com.example.browser.BrowserFocusHighlight
import com.example.browser.BrowserPageInfoState
import com.example.browser.BrowserPointerState
import com.example.browser.BrowserSelectionState
import com.example.browser.BrowserTabState
import com.example.browser.NokiaBrowserFacade
import com.example.data.BookmarkEntity
import com.example.data.BrowserDownloadEntity
import com.example.engine.BrowserEnvironment
import com.example.engine.S40Settings
import com.example.texteditor.TextEditorState
import com.example.ui.S40ListRow
import com.example.ui.S40TextEditorField
import com.example.ui.ensureVisibleItem
import com.example.ui.theme.S40Mono
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NokiaBrowserHomeScreen(
    settings: S40Settings,
    tabs: List<BrowserTabState>,
    selectedIndex: Int
) {
    val activeCount = tabs.size.coerceAtLeast(1)
    val items = listOf(
        Triple("Go to address / Search", "Type URL via keypad (0)", Icons.Filled.Search),
        Triple("Home page", settings.browserHome.removePrefix("https://"), Icons.Filled.Language),
        Triple("Bookmarks", "Saved links (3)", Icons.Filled.Bookmark),
        Triple("History", "Visited sites", Icons.Filled.History),
        Triple("Downloads", "Saved files", Icons.Filled.Download),
        Triple("Open tabs", "$activeCount active • ${if (settings.browserLowRamMode) "512MB" else "Std"}", Icons.Filled.Tab),
        Triple("Browser settings", "${settings.browserZoomPercent}% zoom • ${settings.browserSearchEngine}", Icons.Filled.Settings),
        Triple("Clear privacy data", "Cookies & history", Icons.Filled.Security)
    )
    val safeIdx = selectedIndex.coerceIn(0, items.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx) { listState.ensureVisibleItem(safeIdx) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(settings.theme.accent.copy(alpha = 0.10f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Nokia Web",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = settings.theme.accent
            )
            Text(
                text = if (settings.browserLowRamMode) "512MB Safe" else "Standard",
                fontFamily = S40Mono,
                fontSize = 10.sp,
                color = settings.theme.textSecondary
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 3.dp)
        ) {
            itemsIndexed(items) { idx, meta ->
                val isSel = idx == safeIdx
                S40ListRow(
                    title = meta.first,
                    subtitle = meta.second,
                    selected = isSel,
                    theme = settings.theme,
                    fontScale = settings.fontScale,
                    leading = {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) Color.White.copy(alpha = 0.22f) else settings.theme.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                meta.third,
                                contentDescription = null,
                                tint = if (isSel) Color.White else settings.theme.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun NokiaBrowserAddressBarScreen(
    editorState: BrowserAddressEditorState,
    bookmarks: List<BookmarkEntity>,
    settings: S40Settings,
    selectedIndex: Int,
    textEditorState: TextEditorState? = null
) {
    val suggestions = remember(editorState.text, bookmarks) {
        val q = editorState.text.trim().lowercase(Locale.US)
        val filtered = bookmarks.filter {
            q.isEmpty() || it.title.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
        }.distinctBy { it.url }.take(6)
        filtered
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
                    text = "${editorState.inputMode.badge} • # mode",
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

        Text(
            text = "OK: Open • * dot/next • Clear via Options",
            fontSize = 10.sp,
            color = settings.theme.textSecondary
        )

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

@SuppressLint("SetJavaScriptEnabled")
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
    injectTextEvent: Pair<Int, String> = 0 to "",
    pointerState: BrowserPointerState = BrowserPointerState(),
    selectionState: BrowserSelectionState = BrowserSelectionState(),
    readSelectionEvent: Int = 0,
    pasteIntoPageEvent: Pair<Int, String> = 0 to "",
    inspectPointerEvent: Int = 0,
    focusInputEvent: Int = 0,
    isUrlBarFocused: Boolean = false,
    onUrlBarClick: () -> Unit = {},
    onScrollYChanged: (Int) -> Unit = {},
    onSelectionAndCaretUpdate: (hasSelection: Boolean, selectedText: String, isEditable: Boolean, linkHref: String) -> Unit = { _, _, _, _ -> },
    onPointerHoverResult: (tag: String, label: String, href: String, isEditable: Boolean) -> Unit = { _, _, _, _ -> },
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
    onDownloadRequested: (fileName: String, url: String, mime: String, sizeBytes: Long) -> Unit,
    onShowFileChooser: ((filePathCallback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams?) -> Boolean)? = null,
    onEditableActivated: (fieldLabel: String) -> Unit = {},
    onOpenConnectivity: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var addr by remember(url) { mutableStateOf(NokiaBrowserFacade.normalizeInput(url, settings)) }
    var lastLoadedUrl by remember { mutableStateOf("") }
    var lastZoomPercent by remember { mutableIntStateOf(settings.browserZoomPercent) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var sslWarning by remember { mutableStateOf<String?>(null) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val latestFileChooser by rememberUpdatedState(onShowFileChooser)

    DisposableEffect(Unit) {
        onDispose {
            try {
                CookieManager.getInstance().flush()
            } catch (_: Exception) {
            }
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    fun applyPageZoom(view: WebView?, zoomPercent: Int) {
        val clamped = zoomPercent.coerceIn(50, 250)
        view?.setInitialScale(clamped)
        if (settings.browserJs) {
            val scaleFactor = String.format(Locale.US, "%.2f", clamped / 100.0)
            view?.evaluateJavascript(
                "(function(){if(document.documentElement){document.documentElement.style.zoom='$scaleFactor';}})();",
                null
            )
        }
    }

    fun scanDomFocus(view: WebView?) {
        view?.evaluateJavascript(
            """
            (function() {
              var vw = Math.max(1, window.innerWidth);
              var vh = Math.max(1, window.innerHeight);
              var prev = document.querySelectorAll('[data-nokia-node-id]');
              for (var p = 0; p < prev.length; p++) { prev[p].removeAttribute('data-nokia-node-id'); }
              var sel = 'a[href],button,input,select,textarea,[role="button"],[tabindex]';
              var els = document.querySelectorAll(sel);
              var out = [];
              var id = 1;
              for (var i = 0; i < els.length && out.length < 48; i++) {
                var el = els[i];
                var r = el.getBoundingClientRect();
                if (r.width < 8 || r.height < 8) continue;
                if (r.bottom < -40 || r.top > vh + 40) continue;
                if (r.right < 0 || r.left > vw) continue;
                var nodeId = id++;
                el.setAttribute('data-nokia-node-id', String(nodeId));
                var label = (el.innerText || el.value || el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.tagName || '').trim().slice(0, 48);
                var resolvedHref = (el.tagName === 'A') ? (el.href || el.getAttribute('href') || '') : '';
                out.push({
                  id: nodeId,
                  tag: el.tagName || 'A',
                  label: label,
                  href: resolvedHref,
                  x: Math.max(0, r.left / vw),
                  y: Math.max(0, r.top / vh),
                  w: Math.min(1, r.width / vw),
                  h: Math.min(1, r.height / vh),
                  edit: (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA')
                });
              }
              return JSON.stringify(out);
            })();
            """.trimIndent()
        ) { rawJson ->
            val parsed = parseFocusCandidatesJson(rawJson)
            onFocusNodesScanned(parsed)
        }
    }

    fun queryInteractionState(view: WebView?) {
        view?.evaluateJavascript(BrowserClipboardPolicy.JS_QUERY_INTERACTION_STATE) { raw ->
            val clean = decodeJsJsonString(raw) ?: return@evaluateJavascript
            runCatching {
                val obj = JSONObject(clean)
                onSelectionAndCaretUpdate(
                    obj.optBoolean("hasSelection", false),
                    obj.optString("selection", ""),
                    obj.optBoolean("editable", false),
                    obj.optString("href", "")
                )
            }
        }
    }

    LaunchedEffect(activateEvent) {
        if (activateEvent > 0) {
            val target = focusHighlight
            val nx = when {
                pointerState.isVisible -> pointerState.normX
                target.isVisible -> target.normX + target.normW * 0.5f
                else -> 0.5f
            }
            val ny = when {
                pointerState.isVisible -> pointerState.normY
                target.isVisible -> target.normY + target.normH * 0.5f
                else -> 0.45f
            }
            val nodeId = if (pointerState.isVisible && pointerState.hoveredNodeId >= 0) pointerState.hoveredNodeId else target.nodeId
            val href = if (pointerState.isVisible && pointerState.hoveredHref.isNotEmpty()) pointerState.hoveredHref else target.href
            val view = webViewRef
            view?.evaluateJavascript(
                BrowserClipboardPolicy.jsActivateNodeFirst(nodeId, href, nx, ny)
            ) { raw ->
                val result = decodeJsJsonString(raw).orEmpty()
                if (result == "EDITABLE") {
                    val label = if (pointerState.isVisible) pointerState.hoveredLabel else target.label
                    onEditableActivated(label)
                }
                scanDomFocus(view)
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(focusInputEvent) {
        if (focusInputEvent > 0) {
            val view = webViewRef ?: return@LaunchedEffect
            val target = focusHighlight
            val nx = when {
                pointerState.isVisible -> pointerState.normX
                target.isVisible -> target.normX + target.normW * 0.5f
                else -> 0.5f
            }
            val ny = when {
                pointerState.isVisible -> pointerState.normY
                target.isVisible -> target.normY + target.normH * 0.5f
                else -> 0.45f
            }
            val nodeId = if (pointerState.isVisible && pointerState.hoveredNodeId >= 0) pointerState.hoveredNodeId else target.nodeId
            val label = if (pointerState.isVisible) pointerState.hoveredLabel else target.label
            view.evaluateJavascript(
                BrowserClipboardPolicy.jsFocusEditableDirect(nodeId, nx, ny)
            ) {
                onEditableActivated(label)
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(inspectPointerEvent) {
        if (inspectPointerEvent > 0 && pointerState.isVisible) {
            webViewRef?.evaluateJavascript(
                BrowserClipboardPolicy.jsInspectAtNormalized(pointerState.normX, pointerState.normY)
            ) { raw ->
                val clean = decodeJsJsonString(raw) ?: return@evaluateJavascript
                runCatching {
                    val obj = JSONObject(clean)
                    val tag = obj.optString("tag", "")
                    val label = obj.optString("label", "")
                    val href = obj.optString("href", "")
                    val editable = obj.optBoolean("editable", false)
                    val sel = obj.optString("selection", "")
                    onPointerHoverResult(tag, label, href, editable)
                    onSelectionAndCaretUpdate(sel.isNotEmpty(), sel, editable, href)
                }
            }
        }
    }

    LaunchedEffect(readSelectionEvent) {
        if (readSelectionEvent > 0) {
            webViewRef?.evaluateJavascript(BrowserClipboardPolicy.JS_READ_SELECTION) { raw ->
                val clean = decodeJsJsonString(raw).orEmpty()
                onSelectionReadResult(clean)
            }
        }
    }

    LaunchedEffect(pasteIntoPageEvent.first) {
        if (pasteIntoPageEvent.first > 0 && pasteIntoPageEvent.second.isNotEmpty()) {
            val view = webViewRef
            view?.evaluateJavascript(
                BrowserClipboardPolicy.jsPasteIntoFocusedEditable(pasteIntoPageEvent.second)
            ) {
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(injectTextEvent.first) {
        if (injectTextEvent.first > 0) {
            val view = webViewRef
            val escaped = BrowserClipboardPolicy.jsPasteIntoFocusedEditable(injectTextEvent.second)
            view?.evaluateJavascript(escaped) {
                scanDomFocus(view)
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(scrollDelta.first) {
        if (scrollDelta.first > 0) {
            webViewRef?.scrollBy(scrollDelta.second, scrollDelta.third)
            NokiaBrowserFacade.onViewportScrolled()
            scanDomFocus(webViewRef)
            queryInteractionState(webViewRef)
        }
    }

    LaunchedEffect(scrollEdgeEvent.first) {
        if (scrollEdgeEvent.first > 0) {
            if (scrollEdgeEvent.second) webViewRef?.pageDown(true) else webViewRef?.pageUp(true)
            scanDomFocus(webViewRef)
        }
    }

    LaunchedEffect(backEvent) {
        if (backEvent > 0 && webViewRef?.canGoBack() == true) {
            sslWarning = null
            pageError = null
            webViewRef?.goBack()
        }
    }

    LaunchedEffect(forwardEvent) {
        if (forwardEvent > 0 && webViewRef?.canGoForward() == true) {
            sslWarning = null
            pageError = null
            webViewRef?.goForward()
        }
    }

    LaunchedEffect(reloadEvent) {
        if (reloadEvent > 0) {
            sslWarning = null
            pageError = null
            isLoading = true
            webViewRef?.reload()
        }
    }

    LaunchedEffect(stopEvent) {
        if (stopEvent > 0) {
            webViewRef?.stopLoading()
            isLoading = false
        }
    }

    val isSecure = addr.lowercase(Locale.US).startsWith("https://") && sslWarning == null

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        // Slim feature-phone HTTPS bar with padlock, zoom%, and active tab count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .background(settings.theme.statusBarBg)
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val urlPillBorderColor = when {
                isUrlBarFocused && settings.a11yHighContrastFocus -> Color(0xFFFFD600)
                isUrlBarFocused -> Color(0xFF42A5F5)
                else -> Color.Transparent
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isUrlBarFocused) Color(0xFFEAF4FF) else Color.White.copy(alpha = 0.94f))
                    .border(
                        width = if (isUrlBarFocused) 1.8.dp else 0.dp,
                        color = urlPillBorderColor,
                        shape = RoundedCornerShape(11.dp)
                    )
                    .clickable(onClick = onUrlBarClick)
                    .testTag("browser_url_bar")
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isUrlBarFocused) Icons.Filled.Search else if (isSecure) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    contentDescription = if (isUrlBarFocused) "Search or enter URL" else if (isSecure) "HTTPS verified" else "Insecure",
                    tint = when {
                        isUrlBarFocused -> settings.theme.accent
                        sslWarning != null -> Color(0xFFD32F2F)
                        isSecure -> Color(0xFF1B8A3A)
                        else -> Color(0xFFEF6C00)
                    },
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = if (isUrlBarFocused) "OK: Search / URL" else addr.removePrefix("https://").removePrefix("http://"),
                    fontFamily = S40Mono,
                    fontSize = 9.5.sp,
                    fontWeight = if (isUrlBarFocused) FontWeight.Bold else FontWeight.Normal,
                    color = if (isUrlBarFocused) settings.theme.accent else Color(0xFF102030),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (settings.browserZoomPercent != 100) {
                Text(
                    text = "${settings.browserZoomPercent}%",
                    fontFamily = S40Mono,
                    fontSize = 9.sp,
                    color = Color(0xFF90CAF9)
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "${tabs.size}",
                    fontFamily = S40Mono,
                    fontSize = 9.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (isLoading && progress in 0..99) {
            LinearProgressIndicator(
                progress = { (progress.coerceIn(5, 99)) / 100f },
                color = Color(0xFF42A5F5),
                trackColor = Color(0xFFE3F2FD),
                modifier = Modifier.fillMaxWidth().height(2.5.dp)
            )
        }

        val hasErrorOverlay = sslWarning != null || pageError != null
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val viewW = with(density) { maxWidth.toPx() }
            val viewH = with(density) { maxHeight.toPx() }

            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (hasErrorOverlay) 0f else 1f),
                factory = { ctx ->
                        val realUa = BrowserEnvironment.realDeviceUserAgent(ctx)
                        object : WebView(ctx) {
                            override fun onCreateInputConnection(outAttrs: EditorInfo?): InputConnection? = null
                        }.apply {
                            isFocusable = true
                            isFocusableInTouchMode = true
                            setOnScrollChangeListener { _, _, scrollY, _, _ ->
                                onScrollYChanged(scrollY)
                            }
                            setOnTouchListener { v, event ->
                                if (event.action == android.view.MotionEvent.ACTION_UP) {
                                    NokiaBrowserFacade.setUrlBarFocused(false)
                                    v.postDelayed({
                                        queryInteractionState(this)
                                    }, 160L)
                                }
                                false
                            }
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(settings.browserCookiesEnabled)
                            cm.setAcceptThirdPartyCookies(this, settings.browserCookiesEnabled && !settings.configTlsRequired)

                            this.settings.javaScriptEnabled = settings.browserJs
                            this.settings.javaScriptCanOpenWindowsAutomatically = false
                            this.settings.loadsImagesAutomatically = settings.browserImages && settings.configPreferredBrowser != "Lite Data"
                            this.settings.domStorageEnabled = true
                            this.settings.useWideViewPort = true
                            this.settings.loadWithOverviewMode = true
                            this.settings.textZoom = settings.browserTextScalePercent
                            this.settings.setSupportZoom(true)
                            this.settings.builtInZoomControls = true
                            this.settings.displayZoomControls = false
                            this.settings.mixedContentMode = if (settings.configTlsRequired) {
                                WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            } else {
                                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            }
                            this.settings.allowFileAccess = false
                            this.settings.allowContentAccess = false
                            this.settings.cacheMode = if (settings.browserLowRamMode || settings.configPreferredBrowser == "Lite Data") {
                                WebSettings.LOAD_CACHE_ELSE_NETWORK
                            } else {
                                WebSettings.LOAD_DEFAULT
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                this.settings.safeBrowsingEnabled = true
                            }
                            this.settings.userAgentString = realUa
                            setInitialScale(settings.browserZoomPercent)

                            setDownloadListener { dlUrl, _, contentDisposition, mimeType, contentLength ->
                                val cleanUrl = NokiaBrowserFacade.normalizeInput(dlUrl.orEmpty(), settings)
                                val nameFromDisp = contentDisposition
                                    ?.substringAfter("filename=", "")
                                    ?.trim('"', ' ')
                                    ?.takeIf { it.isNotBlank() }
                                val name = nameFromDisp ?: cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "download.bin" }
                                onDownloadRequested(name, cleanUrl, mimeType ?: "application/octet-stream", contentLength.coerceAtLeast(0L))
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val reqUri = request?.url ?: return false
                                    val scheme = reqUri.scheme?.lowercase(Locale.US).orEmpty()
                                    val isMainFrame = request.isForMainFrame
                                    if (scheme == "https" || scheme == "http") {
                                        if (!isMainFrame) return false
                                        val target = BrowserEnvironment.normalizeHttpsUrl(reqUri.toString(), settings.configTlsRequired)
                                        addr = target
                                        lastLoadedUrl = target
                                        onUrlChanged(target)
                                        if (settings.configTlsRequired && scheme == "http" && target.startsWith("https://")) {
                                            view?.loadUrl(target)
                                            return true
                                        }
                                        sslWarning = null
                                        pageError = null
                                        return false
                                    }
                                    return isMainFrame
                                }

                                override fun onPageStarted(view: WebView?, startedUrl: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    sslWarning = null
                                    pageError = null
                                    val curUrl = startedUrl?.takeIf { it.isNotBlank() } ?: addr
                                    addr = curUrl
                                    lastLoadedUrl = curUrl
                                    onUrlChanged(curUrl)
                                    onNavigationMeta(
                                        curUrl,
                                        view?.title,
                                        10,
                                        true,
                                        null,
                                        null,
                                        view?.canGoBack() == true,
                                        view?.canGoForward() == true
                                    )
                                }

                                override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                    isLoading = false
                                    val curUrl = finishedUrl?.takeIf { it.isNotBlank() } ?: addr
                                    addr = curUrl
                                    lastLoadedUrl = curUrl
                                    onUrlChanged(curUrl)
                                    onNavigationMeta(
                                        curUrl,
                                        view?.title,
                                        100,
                                        false,
                                        sslWarning,
                                        pageError,
                                        view?.canGoBack() == true,
                                        view?.canGoForward() == true
                                    )
                                    applyPageZoom(view, settings.browserZoomPercent)
                                    scanDomFocus(view)
                                    try {
                                        CookieManager.getInstance().flush()
                                    } catch (_: Exception) {
                                    }
                                }

                                override fun onReceivedSslError(
                                    view: WebView?,
                                    handler: SslErrorHandler?,
                                    error: SslError?
                                ) {
                                    handler?.cancel()
                                    isLoading = false
                                    val reason = when (error?.primaryError) {
                                        SslError.SSL_EXPIRED -> "Certificate expired"
                                        SslError.SSL_IDMISMATCH -> "Hostname mismatch"
                                        SslError.SSL_UNTRUSTED -> "Untrusted certificate"
                                        SslError.SSL_NOTYETVALID -> "Certificate not yet valid"
                                        else -> "TLS verification failed"
                                    }
                                    sslWarning = "Blocked insecure connection: $reason"
                                    onNavigationMeta(addr, view?.title, 100, false, sslWarning, null, view?.canGoBack() == true, view?.canGoForward() == true)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        isLoading = false
                                        pageError = error?.description?.toString() ?: "Offline or network unreachable"
                                        onNavigationMeta(addr, view?.title, 100, false, null, pageError, view?.canGoBack() == true, view?.canGoForward() == true)
                                    }
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                    onNavigationMeta(addr, view?.title, newProgress, newProgress < 100, sslWarning, pageError, view?.canGoBack() == true, view?.canGoForward() == true)
                                }

                                override fun onPermissionRequest(request: PermissionRequest?) {
                                    request?.deny()
                                }

                                override fun onGeolocationPermissionsShowPrompt(
                                    origin: String?,
                                    callback: GeolocationPermissions.Callback?
                                ) {
                                    callback?.invoke(origin, false, false)
                                }

                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?
                                ): Boolean {
                                    if (filePathCallback == null) return false
                                    val handler = latestFileChooser ?: return false
                                    return try {
                                        handler(filePathCallback, fileChooserParams)
                                    } catch (_: Exception) {
                                        filePathCallback.onReceiveValue(null)
                                        true
                                    }
                                }
                            }

                            val safeInitial = NokiaBrowserFacade.normalizeInput(url, settings)
                            lastLoadedUrl = safeInitial
                            loadUrl(safeInitial)
                            webViewRef = this
                        }
                    },
                    update = { view ->
                        CookieManager.getInstance().setAcceptCookie(settings.browserCookiesEnabled)
                        view.settings.javaScriptEnabled = settings.browserJs
                        view.settings.loadsImagesAutomatically = settings.browserImages && settings.configPreferredBrowser != "Lite Data"
                        view.settings.textZoom = settings.browserTextScalePercent
                        view.settings.mixedContentMode = if (settings.configTlsRequired) {
                            WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        } else {
                            WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        if (settings.browserZoomPercent != lastZoomPercent) {
                            lastZoomPercent = settings.browserZoomPercent
                            applyPageZoom(view, settings.browserZoomPercent)
                        }
                        val safeUrl = NokiaBrowserFacade.normalizeInput(url, settings)
                        if (safeUrl != lastLoadedUrl) {
                            lastLoadedUrl = safeUrl
                            sslWarning = null
                            pageError = null
                            isLoading = true
                            view.loadUrl(safeUrl)
                        }
                    }
                )

                // Classic Nokia feature-phone spatial focus ring (high-contrast aware; hidden when URL bar is focused)
                val hc = settings.a11yHighContrastFocus
                if (!hasErrorOverlay && !isUrlBarFocused && focusHighlight.isVisible && viewW > 0f && viewH > 0f) {
                    val fx = (focusHighlight.normX * viewW).roundToInt()
                    val fy = (focusHighlight.normY * viewH).roundToInt()
                    val fw = with(density) { (focusHighlight.normW * viewW).coerceAtLeast(18f).toDp() }
                    val fh = with(density) { (focusHighlight.normH * viewH).coerceAtLeast(16f).toDp() }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(fx, fy) }
                            .size(width = fw, height = fh)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (hc) Color(0x44FFD600) else Color(0x331472D4))
                            .border(
                                width = if (hc) 3.dp else 2.dp,
                                color = if (hc) Color(0xFFFFD600) else Color(0xFF0D5DC4),
                                shape = RoundedCornerShape(4.dp)
                            )
                    )
                }

                // Independent visible D-pad browser pointer cursor
                if (!hasErrorOverlay && pointerState.isVisible && viewW > 0f && viewH > 0f) {
                    val px = (pointerState.normX * viewW).roundToInt()
                    val py = (pointerState.normY * viewH).roundToInt()
                    Canvas(
                        modifier = Modifier
                            .offset { IntOffset(px, py) }
                            .size(20.dp)
                    ) {
                        val arrow = androidx.compose.ui.graphics.Path().apply {
                            moveTo(0f, 0f)
                            lineTo(0f, size.height * 0.85f)
                            lineTo(size.width * 0.28f, size.height * 0.64f)
                            lineTo(size.width * 0.56f, size.height * 0.96f)
                            lineTo(size.width * 0.72f, size.height * 0.88f)
                            lineTo(size.width * 0.44f, size.height * 0.56f)
                            lineTo(size.width * 0.82f, size.height * 0.56f)
                            close()
                        }
                        drawPath(
                            path = arrow,
                            color = if (hc) Color(0xFFFFD600) else Color.White
                        )
                        drawPath(
                            path = arrow,
                            color = Color.Black,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx())
                        )
                    }
                }

                // Bottom link target / selection / pointer mode caption
                val captionText = when {
                    selectionState.hasSelection -> "Sel: ${selectionState.selectedText.take(26)}"
                    pointerState.isVisible && pointerState.hoveredLabel.isNotBlank() ->
                        "Ptr: ${pointerState.hoveredLabel}"
                    pointerState.isVisible -> "Pointer mode (OK: click)"
                    focusHighlight.isVisible && focusHighlight.label.isNotBlank() ->
                        if (focusHighlight.isEditable) "Edit: ${focusHighlight.label}" else focusHighlight.label
                    else -> ""
                }
                if (!hasErrorOverlay && captionText.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (hc) Color(0xEE000000) else Color(0xD80A192F))
                            .border(
                                width = if (hc) 1.dp else 0.dp,
                                color = if (hc) Color(0xFFFFD600) else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = captionText,
                            fontSize = 10.sp,
                            color = if (hc) Color(0xFFFFD600) else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Loading state chip so user knows loading progress & can stop via Options
                if (!hasErrorOverlay && isLoading && progress in 0..85) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xCC0A192F))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Loading ${pageInfo.origin.removePrefix("https://").take(18)} ($progress%)",
                            fontFamily = S40Mono,
                            fontSize = 10.sp,
                            color = Color.White
                        )
                    }
                }

                // Error / TLS overlay keeps WebView mounted underneath so Retry & history work
                if (hasErrorOverlay) {
                    val isTls = sslWarning != null
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(settings.theme.screenBg)
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isTls) Icons.Filled.ErrorOutline else Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = if (isTls) Color(0xFFD32F2F) else settings.theme.accent,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (isTls) "Security Warning (TLS)" else "Page Unavailable",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = settings.theme.textPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = sslWarning ?: pageError.orEmpty(),
                            fontSize = 11.5.sp,
                            color = settings.theme.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(settings.theme.accent)
                                    .clickable {
                                        sslWarning = null
                                        pageError = null
                                        isLoading = true
                                        webViewRef?.reload()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text("Retry", fontSize = 11.5.sp, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            if (!isTls) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(settings.theme.dividerColor)
                                        .clickable { onOpenConnectivity() }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text("Network", fontSize = 11.5.sp, color = settings.theme.textPrimary, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
        }
    }
}

@Composable
fun NokiaBrowserDownloadsScreen(
    downloads: List<BrowserDownloadEntity>,
    settings: S40Settings,
    selectedIndex: Int
) {
    val safeIdx = if (downloads.isEmpty()) 0 else selectedIndex.coerceIn(0, downloads.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, downloads.size) {
        if (downloads.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }
    Column(modifier = Modifier.fillMaxSize().background(settings.theme.screenBg)) {
        if (downloads.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Download, contentDescription = null, tint = settings.theme.textSecondary.copy(alpha = 0.45f), modifier = Modifier.size(34.dp))
                    Text("No downloads yet", fontSize = 13.sp, color = settings.theme.textSecondary)
                }
            }
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
                itemsIndexed(downloads) { idx, d ->
                    val kb = (d.sizeBytes / 1024L).coerceAtLeast(1L)
                    S40ListRow(
                        title = d.fileName,
                        subtitle = "${d.status} • ${kb} KB • ${d.url.removePrefix("https://").take(22)}",
                        selected = idx == safeIdx,
                        theme = settings.theme,
                        fontScale = settings.fontScale
                    )
                }
            }
        }
    }
}

@Composable
fun NokiaBrowserTabsScreen(
    tabs: List<BrowserTabState>,
    settings: S40Settings,
    selectedIndex: Int
) {
    val safeIdx = if (tabs.isEmpty()) 0 else selectedIndex.coerceIn(0, tabs.lastIndex)
    val listState = rememberLazyListState()
    LaunchedEffect(safeIdx, tabs.size) {
        if (tabs.isNotEmpty()) listState.ensureVisibleItem(safeIdx)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(vertical = 4.dp)
    ) {
        itemsIndexed(tabs) { idx, tab ->
            val badge = when {
                tab.isActive -> "Active"
                tab.hasLiveRenderer -> "Live"
                else -> "Suspended"
            }
            S40ListRow(
                title = "${tab.tabId}. ${tab.title.ifBlank { "Tab ${tab.tabId}" }}",
                subtitle = tab.url.removePrefix("https://"),
                trailing = badge,
                selected = idx == safeIdx,
                theme = settings.theme,
                fontScale = settings.fontScale
            )
        }
    }
}

@Composable
fun NokiaBrowserPageInfoScreen(
    pageInfo: BrowserPageInfoState,
    settings: S40Settings
) {
    val context = LocalContext.current
    val rows = listOf(
        "Title" to pageInfo.title.ifBlank { "Untitled" },
        "URL" to pageInfo.url,
        "Origin" to pageInfo.origin,
        "Transport" to if (pageInfo.isHttps && pageInfo.tlsVerified) "HTTPS Verified (TLS 1.2/1.3)" else pageInfo.sslWarning ?: "HTTP (Unencrypted)",
        "Engine" to NokiaBrowserFacade.engineDiagnosticSummary(context),
        "Memory Policy" to NokiaBrowserFacade.memoryPolicySummary(),
        "Zoom / Text" to "${settings.browserZoomPercent}% / ${settings.browserTextScalePercent}%"
    )
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(settings.theme.screenBg)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(rows) { _, (label, value) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(settings.theme.dividerColor.copy(alpha = 0.25f))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = settings.theme.accent)
                Spacer(Modifier.height(2.dp))
                Text(value, fontFamily = S40Mono, fontSize = 11.sp, color = settings.theme.textPrimary)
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
