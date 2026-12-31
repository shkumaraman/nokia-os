package com.example.browser.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.BrowserFocusCandidate
import com.example.browser.BrowserFocusHighlight
import com.example.browser.BrowserPageInfoState
import com.example.browser.BrowserPointerState
import com.example.browser.NokiaBrowserFacade
import com.example.engine.BrowserEnvironment
import com.example.engine.S40Settings
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Android WebView subclass that keeps software keyboard ownership inside the
 * Nokia OS keypad/IME dialog flow instead of popping the system keyboard on hover.
 */
private class NoImeWebView(context: Context) : WebView(context) {
    override fun onCheckIsTextEditor(): Boolean = false

    fun hideSoftKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }
}

private const val JS_SCAN_FOCUS_NODES = """
(function() {
  var vw = Math.max(window.innerWidth || 1, 1);
  var vh = Math.max(window.innerHeight || 1, 1);
  var els = document.querySelectorAll('a[href],button,input,textarea,select,[role=button],[role=link]');
  var out = [];
  var id = 1;
  for (var i = 0; i < els.length && out.length < 48; i++) {
    var el = els[i];
    var r = el.getBoundingClientRect();
    if (r.width < 4 || r.height < 4 || r.bottom < 0 || r.top > vh) continue;
    var tag = (el.tagName || '').toUpperCase();
    var type = (el.getAttribute('type') || '').toLowerCase();
    var isEdit = (tag === 'TEXTAREA' || (tag === 'INPUT' && type !== 'submit' && type !== 'button' && type !== 'checkbox' && type !== 'radio' && type !== 'hidden'));
    var label = (el.innerText || el.value || el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.getAttribute('title') || '').trim().slice(0, 48);
    var href = (el.href || el.getAttribute('href') || '').slice(0, 240);
    out.push({
      id: id++,
      tag: tag,
      label: label,
      href: href,
      x: Math.max(0, Math.min(1, r.left / vw)),
      y: Math.max(0, Math.min(1, r.top / vh)),
      w: Math.max(0, Math.min(1, r.width / vw)),
      h: Math.max(0, Math.min(1, r.height / vh)),
      edit: isEdit
    });
  }
  return JSON.stringify(out);
})();
"""

private fun isAllowedScheme(rawUrl: String): Boolean {
    val lower = rawUrl.trim().lowercase(Locale.US)
    return lower.startsWith("https://") || lower.startsWith("http://") || lower == "about:blank"
}

private fun isJ2mePackageUrl(rawUrl: String): Boolean {
    val path = rawUrl.substringBefore('?').substringBefore('#').lowercase(Locale.US)
    return path.endsWith(".jar") || path.endsWith(".jad")
}

private fun guessFileName(url: String, contentDisposition: String?, mime: String?): String {
    if (!contentDisposition.isNullOrBlank()) {
        val m = Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(contentDisposition)
        val raw = m?.groupValues?.getOrNull(1)?.trim()
        if (!raw.isNullOrBlank()) {
            return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        }
    }
    val tail = url.substringBefore('?').substringBefore('#').substringAfterLast('/').trim()
    if (tail.isNotBlank() && tail.contains('.')) return tail
    val ext = when (mime?.lowercase(Locale.US)) {
        "application/java-archive" -> ".jar"
        "text/vnd.sun.j2me.app-descriptor" -> ".jad"
        "image/png" -> ".png"
        "image/jpeg" -> ".jpg"
        "application/pdf" -> ".pdf"
        else -> ".bin"
    }
    return "download$ext"
}

/**
 * Android WebView fallback used ONLY when `libnokia_chromium_content.so` is not bundled.
 * Automatically bypassed whenever the native C++20 Chromium C ABI wrapper is attached.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun NokiaAndroidWebViewFallback(
    initialUrl: String,
    settings: S40Settings,
    focusHighlight: BrowserFocusHighlight,
    pageInfo: BrowserPageInfoState,
    scrollDelta: Triple<Int, Int, Int>,
    scrollEdgeEvent: Pair<Int, Boolean>,
    activateEvent: Int,
    backEvent: Int,
    forwardEvent: Int,
    reloadEvent: Int,
    stopEvent: Int,
    loadUrlEvent: Pair<Int, String>,
    injectTextEvent: Pair<Int, String>,
    pointerState: BrowserPointerState,
    readSelectionEvent: Int,
    pasteIntoPageEvent: Pair<Int, String>,
    inspectPointerEvent: Int,
    focusInputEvent: Int,
    isMailApp: Boolean,
    onScrollYChanged: (Int) -> Unit,
    onSelectionAndCaretUpdate: (hasSelection: Boolean, selectedText: String, isEditable: Boolean, linkHref: String) -> Unit,
    onPointerHoverResult: (tag: String, label: String, href: String, isEditable: Boolean, isInteractive: Boolean, rx: Float, ry: Float, rw: Float, rh: Float) -> Unit,
    onSelectionReadResult: (String) -> Unit,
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
    onEditableActivated: (fieldLabel: String, initialValue: String, htmlInputType: String) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var webViewRef by remember { mutableStateOf<NoImeWebView?>(null) }

    var lastLoadSeq by remember { mutableIntStateOf(loadUrlEvent.first) }
    var lastScrollSeq by remember { mutableIntStateOf(scrollDelta.first) }
    var lastEdgeSeq by remember { mutableIntStateOf(scrollEdgeEvent.first) }
    var lastActivateSeq by remember { mutableIntStateOf(activateEvent) }
    var lastBackSeq by remember { mutableIntStateOf(backEvent) }
    var lastFwdSeq by remember { mutableIntStateOf(forwardEvent) }
    var lastReloadSeq by remember { mutableIntStateOf(reloadEvent) }
    var lastStopSeq by remember { mutableIntStateOf(stopEvent) }
    var lastInjectSeq by remember { mutableIntStateOf(injectTextEvent.first) }
    var lastPasteSeq by remember { mutableIntStateOf(pasteIntoPageEvent.first) }
    var lastReadSelSeq by remember { mutableIntStateOf(readSelectionEvent) }
    var lastInspectSeq by remember { mutableIntStateOf(inspectPointerEvent) }
    var lastFocusInputSeq by remember { mutableIntStateOf(focusInputEvent) }

    fun applySettings(wv: NoImeWebView) {
        wv.settings.apply {
            javaScriptEnabled = settings.browserJs
            loadsImagesAutomatically = settings.browserImages
            blockNetworkImage = !settings.browserImages
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            setSupportMultipleWindows(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = settings.browserTextScalePercent.coerceIn(70, 200)
            mixedContentMode = if (settings.configTlsRequired) {
                WebSettings.MIXED_CONTENT_NEVER_ALLOW
            } else {
                WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            userAgentString = BrowserEnvironment.realDeviceUserAgent(context)
        }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(settings.browserCookiesEnabled)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                cm.setAcceptThirdPartyCookies(wv, isMailApp && settings.browserCookiesEnabled)
            }
        }
    }

    fun scanNodes(wv: NoImeWebView) {
        if (!settings.browserJs) return
        wv.evaluateJavascript(JS_SCAN_FOCUS_NODES) { raw ->
            onFocusNodesScanned(parseFocusCandidatesJson(raw))
        }
    }

    fun inspectAtPointer(wv: NoImeWebView) {
        if (!settings.browserJs) return
        val js = """
            (function() {
              var x = Math.round((window.innerWidth || 1) * ${pointerState.normX.coerceIn(0f, 1f)});
              var y = Math.round((window.innerHeight || 1) * ${pointerState.normY.coerceIn(0f, 1f)});
              var el = document.elementFromPoint(x, y);
              if (!el) return JSON.stringify({tag:'',label:'',href:'',edit:false,inter:false,x:0,y:0,w:0,h:0});
              var node = el.closest('a,button,input,textarea,select,[role=button],[role=link]') || el;
              var r = node.getBoundingClientRect();
              var vw = Math.max(window.innerWidth || 1, 1);
              var vh = Math.max(window.innerHeight || 1, 1);
              var tag = (node.tagName || '').toUpperCase();
              var type = (node.getAttribute('type') || '').toLowerCase();
              var isEdit = (tag === 'TEXTAREA' || node.isContentEditable || (tag === 'INPUT' && type !== 'submit' && type !== 'button' && type !== 'checkbox' && type !== 'radio' && type !== 'hidden'));
              var isInter = (isEdit || tag === 'A' || tag === 'BUTTON' || tag === 'SELECT' || node.getAttribute('role') === 'button' || node.getAttribute('role') === 'link' || typeof node.onclick === 'function');
              return JSON.stringify({
                tag: tag,
                label: (node.innerText || node.value || node.getAttribute('placeholder') || node.getAttribute('aria-label') || '').trim().slice(0, 48),
                href: (node.href || node.getAttribute('href') || '').slice(0, 240),
                edit: isEdit,
                inter: isInter,
                x: Math.max(0, Math.min(1, r.left / vw)),
                y: Math.max(0, Math.min(1, r.top / vh)),
                w: Math.max(0, Math.min(1, r.width / vw)),
                h: Math.max(0, Math.min(1, r.height / vh))
              });
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val decoded = decodeJsJsonString(raw) ?: return@evaluateJavascript
            runCatching {
                val o = JSONObject(decoded)
                onPointerHoverResult(
                    o.optString("tag"),
                    o.optString("label"),
                    o.optString("href"),
                    o.optBoolean("edit"),
                    o.optBoolean("inter"),
                    o.optDouble("x", 0.0).toFloat(),
                    o.optDouble("y", 0.0).toFloat(),
                    o.optDouble("w", 0.0).toFloat(),
                    o.optDouble("h", 0.0).toFloat()
                )
            }
        }
    }

    fun activateElementAtPointer(wv: NoImeWebView) {
        if (!settings.browserJs) return
        val xNorm = if (pointerState.isVisible) pointerState.normX else (focusHighlight.normX + focusHighlight.normW / 2f)
        val yNorm = if (pointerState.isVisible) pointerState.normY else (focusHighlight.normY + focusHighlight.normH / 2f)
        val js = """
            (function() {
              var x = Math.round((window.innerWidth || 1) * ${xNorm.coerceIn(0f, 1f)});
              var y = Math.round((window.innerHeight || 1) * ${yNorm.coerceIn(0f, 1f)});
              var el = document.elementFromPoint(x, y);
              if (!el) return JSON.stringify({edit:false});
              var node = el.closest('a,button,input,textarea,select,[role=button],[role=link]') || el;
              var tag = (node.tagName || '').toUpperCase();
              var type = (node.getAttribute('type') || 'text').toLowerCase();
              var isEdit = (tag === 'TEXTAREA' || node.isContentEditable || (tag === 'INPUT' && type !== 'submit' && type !== 'button' && type !== 'checkbox' && type !== 'radio' && type !== 'hidden'));
              if (isEdit) {
                node.focus();
                var lbl = (node.getAttribute('aria-label') || node.getAttribute('placeholder') || node.getAttribute('name') || 'Text').slice(0, 40);
                var val = (node.value != null ? String(node.value) : (node.innerText || '')).slice(0, 500);
                return JSON.stringify({edit:true, label:lbl, value:val, type:type});
              }
              node.click();
              return JSON.stringify({edit:false});
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val decoded = decodeJsJsonString(raw) ?: return@evaluateJavascript
            runCatching {
                val o = JSONObject(decoded)
                if (o.optBoolean("edit", false)) {
                    wv.hideSoftKeyboard()
                    onEditableActivated(o.optString("label", "Text"), o.optString("value", ""), o.optString("type", "text"))
                }
            }
        }
    }

    fun injectIntoFocused(wv: NoImeWebView, text: String, replaceAll: Boolean) {
        if (!settings.browserJs) return
        val quoted = JSONObject.quote(text)
        val replaceFlag = if (replaceAll) "true" else "false"
        val js = """
            (function() {
              var el = document.activeElement;
              if (!el) return;
              var tag = (el.tagName || '').toUpperCase();
              var txt = $quoted;
              if (tag === 'INPUT' || tag === 'TEXTAREA') {
                if ($replaceFlag || typeof el.selectionStart !== 'number' || typeof el.selectionEnd !== 'number') {
                  el.value = txt;
                } else {
                  var s = el.selectionStart;
                  var e = el.selectionEnd;
                  var v = el.value || '';
                  el.value = v.slice(0, s) + txt + v.slice(e);
                  var caret = s + txt.length;
                  try { el.setSelectionRange(caret, caret); } catch (_) {}
                }
                el.dispatchEvent(new Event('input', {bubbles:true}));
                el.dispatchEvent(new Event('change', {bubbles:true}));
              } else if (el.isContentEditable) {
                if ($replaceFlag) {
                  el.innerText = txt;
                } else if (document.execCommand) {
                  document.execCommand('insertText', false, txt);
                } else {
                  el.innerText = (el.innerText || '') + txt;
                }
                el.dispatchEvent(new Event('input', {bubbles:true}));
              }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js, null)
    }

    LaunchedEffect(
        settings.browserJs,
        settings.browserImages,
        settings.browserCookiesEnabled,
        settings.browserTextScalePercent,
        settings.configTlsRequired
    ) {
        webViewRef?.let { applySettings(it) }
    }
    LaunchedEffect(loadUrlEvent.first) {
        if (loadUrlEvent.first != lastLoadSeq) {
            lastLoadSeq = loadUrlEvent.first
            val target = NokiaBrowserFacade.normalizeInput(loadUrlEvent.second, settings)
            if (isAllowedScheme(target)) {
                webViewRef?.loadUrl(target)
                onUrlChanged(target)
            }
        }
    }
    LaunchedEffect(scrollDelta.first) {
        if (scrollDelta.first != lastScrollSeq) {
            lastScrollSeq = scrollDelta.first
            webViewRef?.let { wv ->
                wv.scrollBy(scrollDelta.second, scrollDelta.third)
                delay(180L)
                scanNodes(wv)
            }
        }
    }
    LaunchedEffect(scrollEdgeEvent.first) {
        if (scrollEdgeEvent.first != lastEdgeSeq) {
            lastEdgeSeq = scrollEdgeEvent.first
            webViewRef?.let { wv ->
                if (scrollEdgeEvent.second) wv.pageUp(true) else wv.pageDown(true)
                delay(180L)
                scanNodes(wv)
            }
        }
    }
    LaunchedEffect(activateEvent) {
        if (activateEvent != lastActivateSeq) {
            lastActivateSeq = activateEvent
            webViewRef?.let { activateElementAtPointer(it) }
        }
    }
    LaunchedEffect(backEvent) {
        if (backEvent != lastBackSeq) {
            lastBackSeq = backEvent
            webViewRef?.let { if (it.canGoBack()) it.goBack() }
        }
    }
    LaunchedEffect(forwardEvent) {
        if (forwardEvent != lastFwdSeq) {
            lastFwdSeq = forwardEvent
            webViewRef?.let { if (it.canGoForward()) it.goForward() }
        }
    }
    LaunchedEffect(reloadEvent) {
        if (reloadEvent != lastReloadSeq) {
            lastReloadSeq = reloadEvent
            webViewRef?.reload()
        }
    }
    LaunchedEffect(stopEvent) {
        if (stopEvent != lastStopSeq) {
            lastStopSeq = stopEvent
            webViewRef?.stopLoading()
        }
    }
    LaunchedEffect(injectTextEvent.first) {
        if (injectTextEvent.first != lastInjectSeq) {
            lastInjectSeq = injectTextEvent.first
            webViewRef?.let { injectIntoFocused(it, injectTextEvent.second, replaceAll = true) }
        }
    }
    LaunchedEffect(pasteIntoPageEvent.first) {
        if (pasteIntoPageEvent.first != lastPasteSeq) {
            lastPasteSeq = pasteIntoPageEvent.first
            webViewRef?.let { injectIntoFocused(it, pasteIntoPageEvent.second, replaceAll = false) }
        }
    }
    LaunchedEffect(readSelectionEvent) {
        if (readSelectionEvent != lastReadSelSeq) {
            lastReadSelSeq = readSelectionEvent
            val selJs = """
                (function() {
                  var el = document.activeElement;
                  if (el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') && typeof el.selectionStart === 'number' && typeof el.selectionEnd === 'number' && el.selectionEnd > el.selectionStart) {
                    return (el.value || '').slice(el.selectionStart, el.selectionEnd);
                  }
                  return window.getSelection() ? window.getSelection().toString() : '';
                })();
            """.trimIndent()
            webViewRef?.evaluateJavascript(selJs) { raw ->
                val sel = decodeJsJsonString(raw).orEmpty()
                onSelectionReadResult(sel)
                onSelectionAndCaretUpdate(sel.isNotEmpty(), sel, pointerState.hoveredIsEditable, pointerState.hoveredHref)
            }
        }
    }
    LaunchedEffect(inspectPointerEvent) {
        if (inspectPointerEvent != lastInspectSeq) {
            lastInspectSeq = inspectPointerEvent
            webViewRef?.let { inspectAtPointer(it) }
        }
    }
    LaunchedEffect(focusInputEvent) {
        if (focusInputEvent != lastFocusInputSeq) {
            lastFocusInputSeq = focusInputEvent
            webViewRef?.let { activateElementAtPointer(it) }
        }
    }
    LaunchedEffect(pointerState.normX, pointerState.normY, pointerState.isVisible) {
        if (pointerState.isVisible) {
            delay(50L)
            webViewRef?.let { inspectAtPointer(it) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                onPause()
                webChromeClient = null
                loadUrl("about:blank")
                removeAllViews()
                destroy()
            }
            webViewRef = null
        }
    }

    val fallbackW = with(density) { 240.dp.toPx() }
    val fallbackH = with(density) { 260.dp.toPx() }

    Box(modifier = Modifier.fillMaxSize().testTag("android_webview_fallback")) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                NoImeWebView(ctx).also { wv ->
                    wv.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    wv.setInitialScale(settings.browserZoomPercent.coerceIn(70, 200))
                    applySettings(wv)
                    wv.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                        onScrollYChanged(scrollY)
                    }
                    wv.setDownloadListener { dlUrl, userAgent, contentDisposition, mime, contentLength ->
                        val fname = guessFileName(dlUrl, contentDisposition, mime)
                        onDownloadRequested(
                            fname,
                            dlUrl,
                            mime.orEmpty(),
                            contentLength.coerceAtLeast(0L),
                            wv.url.orEmpty(),
                            userAgent.orEmpty()
                        )
                    }
                    wv.webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            onNavigationMeta(
                                view?.url.orEmpty().ifBlank { initialUrl },
                                view?.title,
                                newProgress,
                                newProgress < 100,
                                null,
                                null,
                                view?.canGoBack(),
                                view?.canGoForward()
                            )
                        }

                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            onNavigationMeta(
                                view?.url.orEmpty().ifBlank { initialUrl },
                                title,
                                null,
                                null,
                                null,
                                null,
                                view?.canGoBack(),
                                view?.canGoForward()
                            )
                        }
                    }
                    wv.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val next = request?.url?.toString().orEmpty()
                            if (!isAllowedScheme(next)) return true
                            val normalized = BrowserEnvironment.normalizeHttpsUrl(next, settings.configTlsRequired)
                            if (isJ2mePackageUrl(normalized)) {
                                val mime = if (normalized.substringBefore('?').substringBefore('#').lowercase(Locale.US).endsWith(".jad")) {
                                    "text/vnd.sun.j2me.app-descriptor"
                                } else {
                                    "application/java-archive"
                                }
                                val fname = guessFileName(normalized, null, mime)
                                // Always download as a normal file; user installs manually from Downloads or File Manager.
                                onDownloadRequested(
                                    fname,
                                    normalized,
                                    mime,
                                    0L,
                                    view?.url.orEmpty(),
                                    BrowserEnvironment.realDeviceUserAgent(context)
                                )
                                return true
                            }
                            if (normalized != next && view != null) {
                                view.loadUrl(normalized)
                                return true
                            }
                            return false
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            val u = url.orEmpty().ifBlank { initialUrl }
                            onUrlChanged(u)
                            onNavigationMeta(u, view?.title, 10, true, null, null, view?.canGoBack(), view?.canGoForward())
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            val u = url.orEmpty().ifBlank { initialUrl }
                            onUrlChanged(u)
                            onNavigationMeta(u, view?.title, 100, false, null, null, view?.canGoBack(), view?.canGoForward())
                            if (view is NoImeWebView) scanNodes(view)
                        }

                        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                            handler?.cancel()
                            val msg = "TLS certificate error (${error?.primaryError ?: -1})"
                            onNavigationMeta(
                                view?.url.orEmpty().ifBlank { initialUrl },
                                view?.title,
                                100,
                                false,
                                msg,
                                msg,
                                view?.canGoBack(),
                                view?.canGoForward()
                            )
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) {
                                val msg = error?.description?.toString() ?: "Page failed to load"
                                onNavigationMeta(
                                    request.url?.toString().orEmpty().ifBlank { initialUrl },
                                    view?.title,
                                    100,
                                    false,
                                    null,
                                    msg,
                                    view?.canGoBack(),
                                    view?.canGoForward()
                                )
                            }
                        }
                    }
                    if (isAllowedScheme(initialUrl)) {
                        wv.loadUrl(initialUrl)
                    }
                    webViewRef = wv
                }
            }
        )

        NokiaBrowserViewportOverlay(
            settings = settings,
            focusHighlight = focusHighlight,
            pageInfo = pageInfo,
            pointerState = pointerState,
            viewportWidthPx = (webViewRef?.width?.takeIf { it > 0 }?.toFloat()) ?: fallbackW,
            viewportHeightPx = (webViewRef?.height?.takeIf { it > 0 }?.toFloat()) ?: fallbackH
        )
    }
}
