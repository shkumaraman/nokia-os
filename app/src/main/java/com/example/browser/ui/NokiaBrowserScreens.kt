package com.example.browser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import com.example.browser.BrowserCursorKind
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
import com.example.nativeos.NokiaNativeBridge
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
        Triple("Go to address / Search", "Enter web address", Icons.Filled.Search),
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
    textEditorState: TextEditorState? = null,
    inputModeBadge: String? = null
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
 * Hardware-keypad-only WebView wrapper that blocks Android's phone soft keyboard (IME)
 * so text entry always stays inside Nokia's own keypad & input dialogs.
 */
internal class NoImeWebView(context: Context) : WebView(context) {
    init {
        isFocusable = true
        isFocusableInTouchMode = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
    }

    override fun onCheckIsTextEditor(): Boolean = false

    override fun onCreateInputConnection(outAttrs: EditorInfo?): InputConnection? = null

    override fun requestRectangleOnScreen(rectangle: Rect?, immediate: Boolean): Boolean = false

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        suppressSystemIme()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            suppressSystemIme()
        }
    }

    fun suppressSystemIme() {
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            if (windowToken != null) {
                imm?.hideSoftInputFromWindow(windowToken, 0)
            }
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
    onShowFileChooser: ((filePathCallback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams?) -> Boolean)? = null,
    onEditableActivated: (fieldLabel: String, initialValue: String, htmlInputType: String) -> Unit = { _, _, _ -> },
    onOpenConnectivity: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var addr by remember(url) { mutableStateOf(NokiaBrowserFacade.normalizeInput(url, settings)) }
    var lastHandledLoadSeq by remember { mutableIntStateOf(loadUrlEvent.first) }
    var lastHandledActivateSeq by remember { mutableIntStateOf(activateEvent) }
    var lastHandledFocusInputSeq by remember { mutableIntStateOf(focusInputEvent) }
    var lastHandledInspectSeq by remember { mutableIntStateOf(inspectPointerEvent) }
    var lastHandledReadSelSeq by remember { mutableIntStateOf(readSelectionEvent) }
    var lastHandledPasteSeq by remember { mutableIntStateOf(pasteIntoPageEvent.first) }
    var lastHandledInjectSeq by remember { mutableIntStateOf(injectTextEvent.first) }
    var lastHandledScrollDeltaSeq by remember { mutableIntStateOf(scrollDelta.first) }
    var lastHandledScrollEdgeSeq by remember { mutableIntStateOf(scrollEdgeEvent.first) }
    var lastHandledBackSeq by remember { mutableIntStateOf(backEvent) }
    var lastHandledForwardSeq by remember { mutableIntStateOf(forwardEvent) }
    var lastHandledReloadSeq by remember { mutableIntStateOf(reloadEvent) }
    var lastHandledStopSeq by remember { mutableIntStateOf(stopEvent) }
    var lastUpgradeUrl by remember { mutableStateOf("") }
    var lastUpgradeMs by remember { mutableStateOf(0L) }
    var lastZoomPercent by remember { mutableIntStateOf(settings.browserZoomPercent) }
    var webViewRef by remember { mutableStateOf<NoImeWebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var sslWarning by remember { mutableStateOf<String?>(null) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var suppressNextTouchUpInspect by remember { mutableStateOf(false) }
    var customVideoView by remember { mutableStateOf<android.view.View?>(null) }
    var customVideoCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var isWebViewDisposed by remember { mutableStateOf(false) }
    val latestFileChooser by rememberUpdatedState(onShowFileChooser)

    BackHandler(enabled = customVideoView != null) {
        val cb = customVideoCallback
        customVideoView = null
        customVideoCallback = null
        runCatching { cb?.onCustomViewHidden() }
    }

    DisposableEffect(Unit) {
        onDispose {
            isWebViewDisposed = true
            runCatching { customVideoCallback?.onCustomViewHidden() }
            customVideoView = null
            customVideoCallback = null
            try {
                CookieManager.getInstance().flush()
            } catch (_: Exception) {
            }
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    fun computeViewportScale(view: WebView?, zoomPercent: Int, fallbackWidthPx: Float = 0f): Pair<Int, Float> {
        val hostScale = view?.resources?.displayMetrics?.density?.coerceAtLeast(1f) ?: density.density.coerceAtLeast(1f)
        val rawWidthPx = when {
            view != null && view.width > 0 -> view.width.toFloat()
            fallbackWidthPx > 0f -> fallbackWidthPx
            else -> 280f * hostScale
        }
        val webViewWidthDp = (rawWidthPx / hostScale).coerceIn(180f, 1200f)
        val targetMobileCssWidth = maxOf(412f, webViewWidthDp)
        val baseFitScale = (webViewWidthDp / targetMobileCssWidth).coerceIn(0.45f, 1.0f)
        val userFactor = zoomPercent.coerceIn(70, 200) / 100f
        val effectiveScale = (baseFitScale * userFactor).coerceIn(0.35f, 2.20f)
        val cssWidth = (webViewWidthDp / effectiveScale).roundToInt().coerceIn(220, 1200)
        return cssWidth to effectiveScale
    }

    fun applyPageZoom(view: WebView?, zoomPercent: Int, fallbackWidthPx: Float = 0f) {
        if (view == null) return
        val (cssWidth, effectiveScale) = computeViewportScale(view, zoomPercent, fallbackWidthPx)
        if (settings.browserJs) {
            val scaleStr = String.format(Locale.US, "%.3f", effectiveScale)
            val content = "width=$cssWidth, initial-scale=$scaleStr, minimum-scale=0.30, maximum-scale=5.0, user-scalable=yes"
            view.evaluateJavascript(
                """
                (function(){
                  var target = '$content';
                  var m = document.querySelector('meta[name="viewport"]');
                  if (!m) {
                    m = document.createElement('meta');
                    m.name = 'viewport';
                    (document.head || document.documentElement).appendChild(m);
                  }
                  if (m.getAttribute('content') !== target) {
                    m.setAttribute('content', target);
                  }
                  if (document.documentElement && document.documentElement.style.zoom) {
                    document.documentElement.style.zoom = '';
                  }
                })();
                """.trimIndent(),
                null
            )
        } else {
            view.setInitialScale((effectiveScale * 100f).roundToInt().coerceIn(35, 220))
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
              var sel = 'a[href],button,input,textarea,select,[role="button"],[role="link"],[role="checkbox"],[role="textbox"],[role="searchbox"],[role="combobox"],[role="option"],[role="menuitem"],[role="tab"],[role="listbox"] li,[contenteditable="true"],[contenteditable=""],[contenteditable="plaintext-only"],li[data-ved],.sbct,[tabindex]';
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
                var rawLabel = (el.innerText || el.value || el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.tagName || '').trim();
                var inType = (el.tagName === 'INPUT' ? (el.type || 'text').toLowerCase() : '');
                var isNonTextInput = (el.tagName === 'INPUT' && (inType === 'button' || inType === 'submit' || inType === 'reset' || inType === 'checkbox' || inType === 'radio' || inType === 'file' || inType === 'image' || inType === 'range' || inType === 'color' || inType === 'hidden'));
                var isPwd = (el.tagName === 'INPUT' && inType === 'password');
                var label = (isPwd && !/pass/i.test(rawLabel) ? ('Password ' + rawLabel) : rawLabel).trim().slice(0, 48);
                var resolvedHref = (el.tagName === 'A') ? (el.href || el.getAttribute('href') || '') : '';
                var role = (el.getAttribute('role') || '').toLowerCase();
                var ceAttr = el.getAttribute('contenteditable');
                var isCe = (el.isContentEditable === true || ceAttr === '' || ceAttr === 'true' || ceAttr === 'plaintext-only');
                var isEdit = (!el.disabled && !el.readOnly) && ((el.tagName === 'INPUT' && !isNonTextInput) || el.tagName === 'TEXTAREA' || isCe || role === 'textbox' || role === 'searchbox' || role === 'combobox');
                out.push({
                  id: nodeId,
                  tag: el.tagName || 'A',
                  label: label,
                  href: resolvedHref,
                  x: Math.max(0, r.left / vw),
                  y: Math.max(0, r.top / vh),
                  w: Math.min(1, r.width / vw),
                  h: Math.min(1, r.height / vh),
                  edit: isEdit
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

    fun inspectPointerAt(
        view: WebView?,
        normX: Float,
        normY: Float,
        fallbackLabel: String = "",
        triggerEditableDialog: Boolean = false
    ) {
        view?.evaluateJavascript(BrowserClipboardPolicy.jsInspectAtNormalized(normX, normY)) { raw ->
            val clean = decodeJsJsonString(raw) ?: return@evaluateJavascript
            runCatching {
                val obj = JSONObject(clean)
                val tag = obj.optString("tag", "")
                val label = obj.optString("label", "")
                val href = obj.optString("href", "")
                val editable = obj.optBoolean("editable", false)
                val htmlInputType = obj.optString("inputType", "")
                val interactive = obj.optBoolean("interactive", editable || tag.isNotBlank() || href.isNotBlank())
                val curVal = obj.optString("value", "")
                val sel = obj.optString("selection", "")
                val rx = obj.optDouble("x", 0.0).toFloat()
                val ry = obj.optDouble("y", 0.0).toFloat()
                val rw = obj.optDouble("w", 0.0).toFloat()
                val rh = obj.optDouble("h", 0.0).toFloat()
                onPointerHoverResult(tag, label, href, editable, interactive, rx, ry, rw, rh)
                onSelectionAndCaretUpdate(sel.isNotEmpty(), sel, editable, href)
                if (triggerEditableDialog && editable) {
                    onEditableActivated(label.ifBlank { fallbackLabel }, curVal, htmlInputType)
                }
            }
        }
    }

    LaunchedEffect(isLoading, addr) {
        if (isLoading) {
            kotlinx.coroutines.delay(12_000L)
            isLoading = false
        }
    }

    LaunchedEffect(activateEvent) {
        if (activateEvent > lastHandledActivateSeq) {
            lastHandledActivateSeq = activateEvent
            val target = focusHighlight
            val view = webViewRef
            if (pointerState.isVisible && view != null && view.width > 0 && view.height > 0) {
                val tapX = (pointerState.normX * view.width).coerceIn(1f, (view.width - 1).toFloat())
                val tapY = (pointerState.normY * view.height).coerceIn(1f, (view.height - 1).toFloat())
                val now = SystemClock.uptimeMillis()
                val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, tapX, tapY, 0)
                val up = MotionEvent.obtain(now, now + 45L, MotionEvent.ACTION_UP, tapX, tapY, 0)
                suppressNextTouchUpInspect = true
                try {
                    view.dispatchTouchEvent(down)
                    view.dispatchTouchEvent(up)
                } finally {
                    suppressNextTouchUpInspect = false
                    down.recycle()
                    up.recycle()
                }
                view.suppressSystemIme()
                val nx = pointerState.normX
                val ny = pointerState.normY
                val labelHint = pointerState.hoveredLabel
                view.postDelayed({
                    if (isWebViewDisposed || webViewRef !== view) return@postDelayed
                    view.suppressSystemIme()
                    inspectPointerAt(view, nx, ny, labelHint, triggerEditableDialog = true)
                    scanDomFocus(view)
                }, 140L)
                return@LaunchedEffect
            }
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
            view?.evaluateJavascript(
                BrowserClipboardPolicy.jsActivateNodeFirst(nodeId, href, nx, ny)
            ) { raw ->
                view.suppressSystemIme()
                val result = decodeJsJsonString(raw).orEmpty()
                if (result == "EDITABLE") {
                    val label = if (pointerState.isVisible) pointerState.hoveredLabel else target.label
                    onEditableActivated(label, "", "")
                }
                scanDomFocus(view)
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(focusInputEvent) {
        if (focusInputEvent > lastHandledFocusInputSeq) {
            lastHandledFocusInputSeq = focusInputEvent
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
            val fallbackLabel = if (pointerState.isVisible) pointerState.hoveredLabel else target.label
            view.evaluateJavascript(
                BrowserClipboardPolicy.jsFocusEditableDirect(nodeId, nx, ny)
            ) { raw ->
                view.suppressSystemIme()
                val parsed = decodeJsJsonString(raw)?.let { runCatching { JSONObject(it) }.getOrNull() }
                val resolvedLabel = parsed?.optString("label", "")?.takeIf { it.isNotBlank() } ?: fallbackLabel
                val existingValue = parsed?.optString("value", "").orEmpty()
                val htmlInputType = parsed?.optString("inputType", "").orEmpty()
                onEditableActivated(resolvedLabel, existingValue, htmlInputType)
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(inspectPointerEvent) {
        if (inspectPointerEvent > lastHandledInspectSeq && pointerState.isVisible) {
            lastHandledInspectSeq = inspectPointerEvent
            inspectPointerAt(webViewRef, pointerState.normX, pointerState.normY)
        }
    }

    LaunchedEffect(readSelectionEvent) {
        if (readSelectionEvent > lastHandledReadSelSeq) {
            lastHandledReadSelSeq = readSelectionEvent
            webViewRef?.evaluateJavascript(BrowserClipboardPolicy.JS_READ_SELECTION) { raw ->
                val clean = decodeJsJsonString(raw).orEmpty()
                onSelectionReadResult(clean)
            }
        }
    }

    LaunchedEffect(pasteIntoPageEvent.first) {
        if (pasteIntoPageEvent.first > lastHandledPasteSeq && pasteIntoPageEvent.second.isNotEmpty()) {
            lastHandledPasteSeq = pasteIntoPageEvent.first
            val view = webViewRef
            view?.evaluateJavascript(
                BrowserClipboardPolicy.jsPasteIntoFocusedEditable(pasteIntoPageEvent.second)
            ) {
                view.suppressSystemIme()
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(injectTextEvent.first) {
        if (injectTextEvent.first > lastHandledInjectSeq) {
            lastHandledInjectSeq = injectTextEvent.first
            val view = webViewRef
            val escaped = BrowserClipboardPolicy.jsSetFocusedEditableValue(injectTextEvent.second)
            view?.evaluateJavascript(escaped) {
                view.suppressSystemIme()
                scanDomFocus(view)
                queryInteractionState(view)
            }
        }
    }

    LaunchedEffect(scrollDelta.first) {
        if (scrollDelta.first > lastHandledScrollDeltaSeq) {
            lastHandledScrollDeltaSeq = scrollDelta.first
            val view = webViewRef
            view?.scrollBy(scrollDelta.second, scrollDelta.third)
            NokiaBrowserFacade.onViewportScrolled()
            scanDomFocus(view)
            queryInteractionState(view)
            if (pointerState.isVisible && view != null) {
                view.postDelayed({
                    if (isWebViewDisposed || webViewRef !== view) return@postDelayed
                    inspectPointerAt(view, pointerState.normX, pointerState.normY)
                }, 80L)
            }
        }
    }

    LaunchedEffect(scrollEdgeEvent.first) {
        if (scrollEdgeEvent.first > lastHandledScrollEdgeSeq) {
            lastHandledScrollEdgeSeq = scrollEdgeEvent.first
            if (scrollEdgeEvent.second) webViewRef?.pageDown(true) else webViewRef?.pageUp(true)
            scanDomFocus(webViewRef)
        }
    }

    LaunchedEffect(backEvent) {
        if (backEvent > lastHandledBackSeq && webViewRef?.canGoBack() == true) {
            lastHandledBackSeq = backEvent
            sslWarning = null
            pageError = null
            webViewRef?.goBack()
        }
    }

    LaunchedEffect(forwardEvent) {
        if (forwardEvent > lastHandledForwardSeq && webViewRef?.canGoForward() == true) {
            lastHandledForwardSeq = forwardEvent
            sslWarning = null
            pageError = null
            webViewRef?.goForward()
        }
    }

    LaunchedEffect(reloadEvent) {
        if (reloadEvent > lastHandledReloadSeq) {
            lastHandledReloadSeq = reloadEvent
            sslWarning = null
            pageError = null
            isLoading = true
            webViewRef?.reload()
        }
    }

    LaunchedEffect(stopEvent) {
        if (stopEvent > lastHandledStopSeq) {
            lastHandledStopSeq = stopEvent
            webViewRef?.stopLoading()
            isLoading = false
        }
    }

    LaunchedEffect(loadUrlEvent.first, webViewRef) {
        val (seq, rawTarget) = loadUrlEvent
        val view = webViewRef ?: return@LaunchedEffect
        if (seq > lastHandledLoadSeq && rawTarget.isNotBlank()) {
            lastHandledLoadSeq = seq
            val safeUrl = NokiaBrowserFacade.normalizeInput(rawTarget, settings)
            addr = safeUrl
            sslWarning = null
            pageError = null
            isLoading = true
            view.loadUrl(safeUrl)
        }
    }

    val isSecure = addr.lowercase(Locale.US).startsWith("https://") && sslWarning == null

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        if (!isMailApp) {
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
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.White.copy(alpha = 0.94f))
                        .testTag("browser_url_bar")
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (isSecure) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        contentDescription = if (isSecure) "HTTPS verified" else "Insecure",
                        tint = when {
                            sslWarning != null -> Color(0xFFD32F2F)
                            isSecure -> Color(0xFF1B8A3A)
                            else -> Color(0xFFEF6C00)
                        },
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = addr.removePrefix("https://").removePrefix("http://"),
                        fontFamily = S40Mono,
                        fontSize = 9.5.sp,
                        color = Color(0xFF102030),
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
                        color = settings.theme.highlightTop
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
                    color = settings.theme.accent,
                    trackColor = settings.theme.dividerColor,
                    modifier = Modifier.fillMaxWidth().height(2.5.dp)
                )
            }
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
                        NoImeWebView(ctx).apply {
                            setOnScrollChangeListener { _, _, scrollY, _, _ ->
                                onScrollYChanged(scrollY)
                            }
                            setOnTouchListener { v, event ->
                                suppressSystemIme()
                                if (event.action == MotionEvent.ACTION_UP && !suppressNextTouchUpInspect && v.width > 0 && v.height > 0) {
                                    NokiaBrowserFacade.setUrlBarFocused(false)
                                    val nx = (event.x / v.width.toFloat()).coerceIn(0f, 1f)
                                    val ny = (event.y / v.height.toFloat()).coerceIn(0f, 1f)
                                    v.postDelayed({
                                        if (isWebViewDisposed || webViewRef !== this) return@postDelayed
                                        suppressSystemIme()
                                        inspectPointerAt(this, nx, ny, triggerEditableDialog = true)
                                        queryInteractionState(this)
                                    }, 130L)
                                }
                                false
                            }
                            val cm = CookieManager.getInstance()
                            cm.setAcceptCookie(settings.browserCookiesEnabled)
                            cm.setAcceptThirdPartyCookies(this, settings.browserCookiesEnabled)

                            this.settings.javaScriptEnabled = settings.browserJs
                            this.settings.javaScriptCanOpenWindowsAutomatically = false
                            this.settings.loadsImagesAutomatically = settings.browserImages && settings.configPreferredBrowser != "Lite Data"
                            this.settings.domStorageEnabled = true
                            this.settings.useWideViewPort = true
                            this.settings.loadWithOverviewMode = true
                            this.settings.mediaPlaybackRequiresUserGesture = false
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
                            setInitialScale(0)

                            setDownloadListener { dlUrl, userAgent, contentDisposition, mimeType, contentLength ->
                                val rawDl = dlUrl.orEmpty().trim()
                                val effectiveUa = userAgent.orEmpty().ifBlank { realUa }
                                val effectiveRef = this.url.orEmpty()
                                val guessedName = android.webkit.URLUtil.guessFileName(
                                    if (rawDl.startsWith("data:", ignoreCase = true) || rawDl.startsWith("blob:", ignoreCase = true)) "download" else rawDl,
                                    contentDisposition,
                                    mimeType
                                ).ifBlank { "download.bin" }

                                if (rawDl.startsWith("blob:", ignoreCase = true) && !settings.browserJs) {
                                    onDownloadRequested(guessedName, "blob_error:js_disabled|$rawDl", mimeType ?: "application/octet-stream", contentLength.coerceAtLeast(0L), effectiveRef, effectiveUa)
                                    return@setDownloadListener
                                }

                                if (rawDl.startsWith("blob:", ignoreCase = true) && settings.browserJs) {
                                    val safeBlob = BrowserClipboardPolicy.jsStringLiteral(rawDl)
                                    val safeMimeJs = BrowserClipboardPolicy.jsStringLiteral(mimeType.orEmpty())
                                    evaluateJavascript(
                                        """
                                        (function(){
                                          window.__nokiaBlobDl = { status: 'loading', data: '', mime: $safeMimeJs };
                                          fetch($safeBlob).then(function(r){ return r.blob(); }).then(function(b){
                                            if (!b || b.size > 12 * 1024 * 1024) {
                                              window.__nokiaBlobDl = { status: 'too_large', data: '', mime: '' };
                                              return;
                                            }
                                            var fr = new FileReader();
                                            fr.onloadend = function(){
                                              window.__nokiaBlobDl = {
                                                status: 'done',
                                                data: String(fr.result || ''),
                                                mime: b.type || $safeMimeJs || 'application/octet-stream'
                                              };
                                            };
                                            fr.onerror = function(){
                                              window.__nokiaBlobDl = { status: 'error', data: '', mime: '' };
                                            };
                                            fr.readAsDataURL(b);
                                          }).catch(function(){
                                            window.__nokiaBlobDl = { status: 'error', data: '', mime: '' };
                                          });
                                        })();
                                        """.trimIndent(),
                                        null
                                    )
                                    var polls = 0
                                    fun pollBlob() {
                                        if (isWebViewDisposed || webViewRef !== this) return
                                        polls++
                                        evaluateJavascript(
                                            "(function(){var d=window.__nokiaBlobDl;return d?JSON.stringify(d):'';})();"
                                        ) { rawJson ->
                                            if (isWebViewDisposed || webViewRef !== this) return@evaluateJavascript
                                            val obj = decodeJsJsonString(rawJson)?.let {
                                                runCatching { JSONObject(it) }.getOrNull()
                                            }
                                            val status = obj?.optString("status", "").orEmpty()
                                            when (status) {
                                                "done" -> {
                                                    evaluateJavascript("delete window.__nokiaBlobDl;", null)
                                                    val dataUrl = obj?.optString("data", "").orEmpty()
                                                    val resolvedMime = obj?.optString("mime", "").orEmpty()
                                                        .ifBlank { mimeType ?: "application/octet-stream" }
                                                    if (dataUrl.startsWith("data:", ignoreCase = true)) {
                                                        onDownloadRequested(guessedName, dataUrl, resolvedMime, 0L, effectiveRef, effectiveUa)
                                                    } else {
                                                        onDownloadRequested(guessedName, "blob_error:failed|$rawDl", resolvedMime, contentLength.coerceAtLeast(0L), effectiveRef, effectiveUa)
                                                    }
                                                }
                                                "too_large" -> {
                                                    evaluateJavascript("delete window.__nokiaBlobDl;", null)
                                                    onDownloadRequested(guessedName, "blob_error:too_large|$rawDl", mimeType ?: "application/octet-stream", contentLength.coerceAtLeast(0L), effectiveRef, effectiveUa)
                                                }
                                                "error" -> {
                                                    evaluateJavascript("delete window.__nokiaBlobDl;", null)
                                                    onDownloadRequested(guessedName, "blob_error:failed|$rawDl", mimeType ?: "application/octet-stream", contentLength.coerceAtLeast(0L), effectiveRef, effectiveUa)
                                                }
                                                else -> {
                                                    if (polls < 40) {
                                                        postDelayed({
                                                            if (isWebViewDisposed || webViewRef !== this) return@postDelayed
                                                            pollBlob()
                                                        }, 150L)
                                                    } else {
                                                        evaluateJavascript("delete window.__nokiaBlobDl;", null)
                                                        onDownloadRequested(guessedName, "blob_error:timeout|$rawDl", mimeType ?: "application/octet-stream", contentLength.coerceAtLeast(0L), effectiveRef, effectiveUa)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    postDelayed({
                                        if (isWebViewDisposed || webViewRef !== this) return@postDelayed
                                        pollBlob()
                                    }, 180L)
                                    return@setDownloadListener
                                }

                                val safeDl = when {
                                    rawDl.startsWith("https://", ignoreCase = true) ||
                                        rawDl.startsWith("http://", ignoreCase = true) ||
                                        rawDl.startsWith("data:", ignoreCase = true) ||
                                        rawDl.startsWith("blob:", ignoreCase = true) -> rawDl
                                    else -> NokiaBrowserFacade.normalizeInput(rawDl, settings)
                                }
                                onDownloadRequested(
                                    guessedName,
                                    safeDl,
                                    mimeType ?: "application/octet-stream",
                                    contentLength.coerceAtLeast(0L),
                                    effectiveRef,
                                    effectiveUa
                                )
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val reqUri = request?.url ?: return false
                                    val scheme = reqUri.scheme?.lowercase(Locale.US).orEmpty()
                                    val isMainFrame = request.isForMainFrame
                                    if (scheme == "https" || scheme == "http") {
                                        if (!isMainFrame) return false
                                        val target = BrowserEnvironment.normalizeHttpsUrl(reqUri.toString(), settings.configTlsRequired)
                                        if (settings.configTlsRequired && scheme == "http" && target.startsWith("https://")) {
                                            val now = android.os.SystemClock.elapsedRealtime()
                                            if (lastUpgradeUrl == target && now - lastUpgradeMs < 3000L) {
                                                return false
                                            }
                                            lastUpgradeUrl = target
                                            lastUpgradeMs = now
                                            if (addr != target) {
                                                addr = target
                                                onUrlChanged(target)
                                            }
                                            view?.loadUrl(target)
                                            return true
                                        }
                                        if (addr != target) {
                                            addr = target
                                            onUrlChanged(target)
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
                                    if (addr != curUrl) {
                                        addr = curUrl
                                        onUrlChanged(curUrl)
                                    }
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
                                    if (addr != curUrl) {
                                        addr = curUrl
                                        onUrlChanged(curUrl)
                                    }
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
                                    applyPageZoom(view, lastZoomPercent, viewW)
                                    scanDomFocus(view)
                                    inspectPointerAt(view, pointerState.normX, pointerState.normY)
                                    postDelayed({
                                        if (isWebViewDisposed || webViewRef !== view) return@postDelayed
                                        applyPageZoom(view, lastZoomPercent, viewW)
                                        inspectPointerAt(view, pointerState.normX, pointerState.normY)
                                    }, 360L)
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
                                    isLoading = newProgress < 100
                                    onNavigationMeta(addr, view?.title, newProgress, newProgress < 100, sslWarning, pageError, view?.canGoBack() == true, view?.canGoForward() == true)
                                }

                                override fun getDefaultVideoPoster(): Bitmap? {
                                    return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
                                        eraseColor(android.graphics.Color.BLACK)
                                    }
                                }

                                override fun onShowCustomView(
                                    view: android.view.View?,
                                    callback: CustomViewCallback?
                                ) {
                                    if (view == null) {
                                        callback?.onCustomViewHidden()
                                        return
                                    }
                                    if (customVideoView != null) {
                                        callback?.onCustomViewHidden()
                                        return
                                    }
                                    customVideoView = view
                                    customVideoCallback = callback
                                }

                                override fun onHideCustomView() {
                                    val cb = customVideoCallback
                                    customVideoView = null
                                    customVideoCallback = null
                                    cb?.onCustomViewHidden()
                                }

                                override fun onPermissionRequest(request: PermissionRequest?) {
                                    if (request == null) return
                                    val protectedMedia = request.resources.filter {
                                        it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                                    }.toTypedArray()
                                    if (protectedMedia.isNotEmpty()) {
                                        request.grant(protectedMedia)
                                    } else {
                                        request.deny()
                                    }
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
                            lastHandledLoadSeq = loadUrlEvent.first
                            loadUrl(safeInitial)
                            webViewRef = this
                        }
                    },
                    update = { view ->
                        val wantImages = settings.browserImages && settings.configPreferredBrowser != "Lite Data"
                        val wantMixed = if (settings.configTlsRequired) {
                            WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        } else {
                            WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        if (view.settings.javaScriptEnabled != settings.browserJs) {
                            view.settings.javaScriptEnabled = settings.browserJs
                        }
                        if (view.settings.loadsImagesAutomatically != wantImages) {
                            view.settings.loadsImagesAutomatically = wantImages
                        }
                        if (view.settings.textZoom != settings.browserTextScalePercent) {
                            view.settings.textZoom = settings.browserTextScalePercent
                        }
                        if (view.settings.mixedContentMode != wantMixed) {
                            view.settings.mixedContentMode = wantMixed
                        }
                        CookieManager.getInstance().setAcceptCookie(settings.browserCookiesEnabled)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(view, settings.browserCookiesEnabled)
                        if (settings.browserZoomPercent != lastZoomPercent) {
                            lastZoomPercent = settings.browserZoomPercent
                            applyPageZoom(view, settings.browserZoomPercent, viewW)
                        }
                    }
                )

                // Fullscreen HTML5 video container (YouTube / streaming players)
                val fsView = customVideoView
                if (fsView != null) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                        factory = { ctx ->
                            android.widget.FrameLayout(ctx).apply {
                                setBackgroundColor(android.graphics.Color.BLACK)
                            }
                        },
                        update = { container ->
                            if (fsView.parent !== container) {
                                (fsView.parent as? android.view.ViewGroup)?.removeView(fsView)
                                container.removeAllViews()
                                container.addView(
                                    fsView,
                                    android.widget.FrameLayout.LayoutParams(
                                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        }
                    )
                }

                // Focus ring for classic scroll mode, OR subtle hover outline around element under UC arrow
                val hc = settings.a11yHighContrastFocus
                if (!hasErrorOverlay && !isUrlBarFocused && !pointerState.isVisible && focusHighlight.isVisible && viewW > 0f && viewH > 0f) {
                    val fx = (focusHighlight.normX * viewW).roundToInt()
                    val fy = (focusHighlight.normY * viewH).roundToInt()
                    val fw = with(density) { (focusHighlight.normW * viewW).coerceAtLeast(18f).toDp() }
                    val fh = with(density) { (focusHighlight.normH * viewH).coerceAtLeast(16f).toDp() }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(fx, fy) }
                            .size(width = fw, height = fh)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (hc) Color(0x44FFD600) else settings.theme.accent.copy(alpha = 0.2f))
                            .border(
                                width = if (hc) 3.dp else 2.dp,
                                color = if (hc) Color(0xFFFFD600) else settings.theme.highlightBottom,
                                shape = RoundedCornerShape(4.dp)
                            )
                    )
                }

                val isPointerHoveringTarget = pointerState.isVisible && (
                    pointerState.hoveredIsInteractive ||
                        pointerState.hoveredTag.isNotBlank() ||
                        pointerState.hoveredLabel.isNotBlank() ||
                        pointerState.hoveredHref.isNotBlank() ||
                        pointerState.hoveredIsEditable
                    )
                if (!hasErrorOverlay && pointerState.isVisible && isPointerHoveringTarget && pointerState.hasHoveredRect && viewW > 0f && viewH > 0f) {
                    val hx = (pointerState.hoveredX * viewW).roundToInt()
                    val hy = (pointerState.hoveredY * viewH).roundToInt()
                    val hw = with(density) { (pointerState.hoveredW * viewW).coerceAtLeast(16f).toDp() }
                    val hh = with(density) { (pointerState.hoveredH * viewH).coerceAtLeast(14f).toDp() }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(hx, hy) }
                            .size(width = hw, height = hh)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (hc) Color(0x33FFD600) else settings.theme.accent.copy(alpha = 0.14f))
                            .border(
                                width = if (hc) 2.dp else 1.25.dp,
                                color = if (hc) Color(0xFFFFD600) else settings.theme.highlightBottom.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(4.dp)
                            )
                    )
                }

                // Android-style dynamic pointer (sleek black-fill + crisp white-outline arrow, hand, I-beam, spinner) with tight bounds and zero wasted right gutter
                if (!hasErrorOverlay && pointerState.isVisible && viewW > 0f && viewH > 0f) {
                    val px = (pointerState.normX * viewW).roundToInt()
                    val py = (pointerState.normY * viewH).roundToInt()
                    val cursorKind = NokiaBrowserFacade.resolveCursorKind(isLoading, pointerState)
                    val busyTransition = rememberInfiniteTransition(label = "browser_cursor_spin")
                    val busyAngle by busyTransition.animateFloat(
                        initialValue = 0f,
                        targetValue = 360f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 900, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart
                        ),
                        label = "browser_spin_angle"
                    )
                    val cursorWidthDp = when (cursorKind) {
                        BrowserCursorKind.ARROW -> 14.dp
                        BrowserCursorKind.HAND_POINTER -> 17.dp
                        BrowserCursorKind.TEXT_IBEAM -> 10.dp
                        BrowserCursorKind.LOADING_SPINNER -> 18.dp
                    }
                    val cursorHeightDp = when (cursorKind) {
                        BrowserCursorKind.ARROW -> 21.dp
                        BrowserCursorKind.HAND_POINTER -> 21.dp
                        BrowserCursorKind.TEXT_IBEAM -> 20.dp
                        BrowserCursorKind.LOADING_SPINNER -> 18.dp
                    }
                    val cursorWidthPx = with(density) { cursorWidthDp.toPx() }
                    val cursorHeightPx = with(density) { cursorHeightDp.toPx() }
                    val arrowInsetPx = with(density) { 1.0.dp.toPx() }
                    val cursorOffsetX = when (cursorKind) {
                        BrowserCursorKind.TEXT_IBEAM, BrowserCursorKind.LOADING_SPINNER -> (-cursorWidthPx * 0.5f).roundToInt()
                        BrowserCursorKind.HAND_POINTER -> (-cursorWidthPx * 0.30f).roundToInt()
                        BrowserCursorKind.ARROW -> (-arrowInsetPx).roundToInt()
                    }
                    val cursorOffsetY = when (cursorKind) {
                        BrowserCursorKind.TEXT_IBEAM, BrowserCursorKind.LOADING_SPINNER -> (-cursorHeightPx * 0.5f).roundToInt()
                        BrowserCursorKind.HAND_POINTER -> (-arrowInsetPx).roundToInt()
                        BrowserCursorKind.ARROW -> (-arrowInsetPx).roundToInt()
                    }
                    Canvas(
                        modifier = Modifier
                            .offset { IntOffset(px + cursorOffsetX, py + cursorOffsetY) }
                            .size(width = cursorWidthDp, height = cursorHeightDp)
                            .testTag("browser_uc_arrow_cursor")
                    ) {
                        val w = size.width
                        val h = size.height
                        val fillColor = if (hc) Color(0xFFFFD600) else Color(0xFF111318)
                        val outlineColor = if (hc) Color.Black else Color.White
                        when (cursorKind) {
                            BrowserCursorKind.LOADING_SPINNER -> {
                                val pad = 2.dp.toPx()
                                val arcSize = androidx.compose.ui.geometry.Size(w - pad * 2f, h - pad * 2f)
                                val topLeft = androidx.compose.ui.geometry.Offset(pad, pad)
                                drawArc(
                                    color = if (hc) Color.Black.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.90f),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.6.dp.toPx())
                                )
                                drawArc(
                                    color = if (hc) Color(0xFF424242) else Color(0xFFCFD8DC),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.0.dp.toPx())
                                )
                                drawArc(
                                    color = if (hc) Color(0xFFFFD600) else settings.theme.accent,
                                    startAngle = busyAngle - 90f,
                                    sweepAngle = 115f,
                                    useCenter = false,
                                    topLeft = topLeft,
                                    size = arcSize,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                                        width = 2.2.dp.toPx(),
                                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                                    )
                                )
                            }
                            BrowserCursorKind.TEXT_IBEAM -> {
                                val cx = w * 0.5f
                                val topY = 2.dp.toPx()
                                val botY = h - 2.dp.toPx()
                                val serifHalf = w * 0.36f
                                val haloColor = if (hc) Color.Black else Color.White.copy(alpha = 0.96f)
                                val beamColor = if (hc) Color(0xFFFFD600) else Color(0xFF111318)
                                val haloStroke = 2.8.dp.toPx()
                                val beamStroke = 1.4.dp.toPx()
                                val drawIBeam: (Color, Float) -> Unit = { color, strokeWidth ->
                                    drawLine(
                                        color = color,
                                        start = androidx.compose.ui.geometry.Offset(cx, topY),
                                        end = androidx.compose.ui.geometry.Offset(cx, botY),
                                        strokeWidth = strokeWidth,
                                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                                    )
                                    drawLine(
                                        color = color,
                                        start = androidx.compose.ui.geometry.Offset(cx - serifHalf, topY),
                                        end = androidx.compose.ui.geometry.Offset(cx + serifHalf, topY),
                                        strokeWidth = strokeWidth,
                                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                                    )
                                    drawLine(
                                        color = color,
                                        start = androidx.compose.ui.geometry.Offset(cx - serifHalf, botY),
                                        end = androidx.compose.ui.geometry.Offset(cx + serifHalf, botY),
                                        strokeWidth = strokeWidth,
                                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                                    )
                                }
                                drawIBeam(haloColor, haloStroke)
                                drawIBeam(beamColor, beamStroke)
                            }
                            BrowserCursorKind.HAND_POINTER -> {
                                // Android-style pointing hand spanning tight horizontal bounds (no empty right margin)
                                val inset = 1.dp.toPx()
                                val leftX = inset
                                val rightX = w - inset
                                val botY = h - inset
                                fun buildHandPath(ox: Float, oy: Float): androidx.compose.ui.graphics.Path =
                                    androidx.compose.ui.graphics.Path().apply {
                                        moveTo(w * 0.22f + ox, h * 0.44f + oy)
                                        lineTo(w * 0.22f + ox, h * 0.11f + oy)
                                        quadraticTo(w * 0.22f + ox, inset + oy, w * 0.30f + ox, inset + oy)
                                        quadraticTo(w * 0.39f + ox, inset + oy, w * 0.39f + ox, h * 0.11f + oy)
                                        lineTo(w * 0.39f + ox, h * 0.39f + oy)
                                        quadraticTo(w * 0.47f + ox, h * 0.33f + oy, w * 0.56f + ox, h * 0.37f + oy)
                                        lineTo(w * 0.56f + ox, h * 0.41f + oy)
                                        quadraticTo(w * 0.65f + ox, h * 0.36f + oy, w * 0.74f + ox, h * 0.41f + oy)
                                        lineTo(w * 0.74f + ox, h * 0.45f + oy)
                                        quadraticTo(w * 0.85f + ox, h * 0.42f + oy, rightX + ox, h * 0.48f + oy)
                                        lineTo(rightX + ox, h * 0.69f + oy)
                                        quadraticTo(rightX - 1.dp.toPx() + ox, h * 0.86f + oy, w * 0.72f + ox, botY + oy)
                                        lineTo(w * 0.30f + ox, botY + oy)
                                        quadraticTo(w * 0.16f + ox, h * 0.80f + oy, leftX + ox, h * 0.63f + oy)
                                        quadraticTo(leftX + ox, h * 0.51f + oy, w * 0.12f + ox, h * 0.48f + oy)
                                        quadraticTo(w * 0.17f + ox, h * 0.47f + oy, w * 0.22f + ox, h * 0.53f + oy)
                                        close()
                                    }
                                drawPath(
                                    path = buildHandPath(1.1.dp.toPx(), 1.3.dp.toPx()),
                                    color = Color.Black.copy(alpha = 0.28f)
                                )
                                val hand = buildHandPath(0f, 0f)
                                drawPath(
                                    path = hand,
                                    color = outlineColor,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                                        width = 2.4.dp.toPx(),
                                        join = androidx.compose.ui.graphics.StrokeJoin.Round
                                    )
                                )
                                drawPath(path = hand, color = fillColor)
                                val fingerSeam = 0.9.dp.toPx()
                                drawLine(
                                    color = outlineColor,
                                    start = androidx.compose.ui.geometry.Offset(w * 0.39f, h * 0.39f),
                                    end = androidx.compose.ui.geometry.Offset(w * 0.39f, h * 0.55f),
                                    strokeWidth = fingerSeam,
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                                drawLine(
                                    color = outlineColor,
                                    start = androidx.compose.ui.geometry.Offset(w * 0.56f, h * 0.41f),
                                    end = androidx.compose.ui.geometry.Offset(w * 0.56f, h * 0.57f),
                                    strokeWidth = fingerSeam,
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                                drawLine(
                                    color = outlineColor,
                                    start = androidx.compose.ui.geometry.Offset(w * 0.74f, h * 0.45f),
                                    end = androidx.compose.ui.geometry.Offset(w * 0.74f, h * 0.59f),
                                    strokeWidth = fingerSeam,
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            }
                            BrowserCursorKind.ARROW -> {
                                // Authentic Android pointer arrow: sleek vertical proportions, black fill + crisp white border, zero extra right space
                                val inset = 1.dp.toPx()
                                val rightX = w - inset
                                val botY = h - inset
                                fun buildAndroidArrow(ox: Float, oy: Float): androidx.compose.ui.graphics.Path =
                                    androidx.compose.ui.graphics.Path().apply {
                                        moveTo(inset + ox, inset + oy)
                                        lineTo(inset + ox, h * 0.79f + oy)
                                        lineTo(w * 0.34f + ox, h * 0.63f + oy)
                                        lineTo(w * 0.60f + ox, botY + oy)
                                        lineTo(w * 0.79f + ox, h * 0.91f + oy)
                                        lineTo(w * 0.53f + ox, h * 0.57f + oy)
                                        lineTo(rightX + ox, h * 0.57f + oy)
                                        close()
                                    }
                                drawPath(
                                    path = buildAndroidArrow(1.0.dp.toPx(), 1.3.dp.toPx()),
                                    color = Color.Black.copy(alpha = 0.28f)
                                )
                                val arrow = buildAndroidArrow(0f, 0f)
                                drawPath(
                                    path = arrow,
                                    color = outlineColor,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                                        width = 2.4.dp.toPx(),
                                        join = androidx.compose.ui.graphics.StrokeJoin.Round
                                    )
                                )
                                drawPath(path = arrow, color = fillColor)
                            }
                        }
                    }
                }

                // Bottom link target / suggestion / selection caption
                val captionText = when {
                    selectionState.hasSelection -> "Sel: ${selectionState.selectedText.take(28)}"
                    pointerState.isVisible && pointerState.hoveredIsEditable ->
                        "OK: Type (${pointerState.hoveredLabel.ifBlank { "Input" }})"
                    pointerState.isVisible && pointerState.hoveredLabel.isNotBlank() ->
                        pointerState.hoveredLabel
                    !pointerState.isVisible && focusHighlight.isVisible && focusHighlight.label.isNotBlank() ->
                        if (focusHighlight.isEditable) "OK: Type (${focusHighlight.label})" else focusHighlight.label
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

                // Loading state chip shown only in standard browser (hidden in fullscreen Gmail app)
                if (!hasErrorOverlay && !isMailApp && isLoading && progress in 0..85) {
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
                    val sizeLabel = when {
                        d.sizeBytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", d.sizeBytes / (1024.0 * 1024.0))
                        d.sizeBytes > 0L -> "${((d.sizeBytes + 1023L) / 1024L).coerceAtLeast(1L)} KB"
                        else -> "—"
                    }
                    S40ListRow(
                        title = d.fileName,
                        subtitle = "${d.status} • $sizeLabel • ${d.url.removePrefix("https://").removePrefix("http://").take(22)}",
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
