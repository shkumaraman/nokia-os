package com.example.browser

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.view.Surface
import com.example.engine.BrowserEnvironment
import com.example.engine.S40Settings
import com.example.model.S40Key
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class BrowserFocusHighlight(
    val nodeId: Int = -1,
    val label: String = "",
    val href: String = "",
    val normX: Float = 0.0f,
    val normY: Float = 0.0f,
    val normW: Float = 0.0f,
    val normH: Float = 0.0f,
    val isEditable: Boolean = false
) {
    val isVisible: Boolean get() = nodeId >= 0 && normW > 0.002f && normH > 0.002f
}

/**
 * Strictly separated browser interaction contexts:
 * 1. PAGE_SCROLL: classic S40 spatial focus + page scrolling
 * 2. POINTER: independent visible D-pad cursor moving freely across the viewport
 * 3. TEXT_CARET: editable web input/textarea/contenteditable has focus
 * 4. TEXT_SELECTION: active webpage text selection (browser navigation does not destroy selection)
 */
enum class BrowserInteractionMode {
    PAGE_SCROLL,
    POINTER,
    TEXT_CARET,
    TEXT_SELECTION
}

enum class BrowserCursorKind(val nativeId: Int) {
    ARROW(0),
    HAND_POINTER(1),
    TEXT_IBEAM(2),
    LOADING_SPINNER(3);

    companion object {
        fun fromId(id: Int): BrowserCursorKind = entries.firstOrNull { it.nativeId == id } ?: ARROW
    }
}

data class BrowserPointerState(
    val normX: Float = 0.5f,
    val normY: Float = 0.35f,
    val speed: Float = 1.0f,
    val isVisible: Boolean = false,
    val hoveredNodeId: Int = -1,
    val hoveredTag: String = "",
    val hoveredLabel: String = "",
    val hoveredHref: String = "",
    val hoveredIsEditable: Boolean = false,
    val hoveredIsInteractive: Boolean = false,
    val hoveredX: Float = 0f,
    val hoveredY: Float = 0f,
    val hoveredW: Float = 0f,
    val hoveredH: Float = 0f
) {
    val hasHoveredRect: Boolean
        get() = hoveredW > 0.005f &&
            hoveredH > 0.005f &&
            hoveredW < 0.99f &&
            !(hoveredW > 0.90f && hoveredH > 0.42f)
}

data class BrowserSelectionState(
    val hasSelection: Boolean = false,
    val selectedText: String = "",
    val isEditableFocused: Boolean = false,
    val focusedLinkHref: String = ""
)

data class BrowserFocusCandidate(
    val nodeId: Int,
    val tagName: String,
    val label: String,
    val href: String,
    val normX: Float,
    val normY: Float,
    val normW: Float,
    val normH: Float,
    val isEditable: Boolean = false
)

data class BrowserTabState(
    val tabId: Int,
    val url: String,
    val title: String,
    val isActive: Boolean,
    val hasLiveRenderer: Boolean
)

data class BrowserPageInfoState(
    val url: String = "https://www.google.com",
    val title: String = "Google",
    val origin: String = "https://www.google.com",
    val isHttps: Boolean = true,
    val tlsVerified: Boolean = true,
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val sslWarning: String? = null,
    val errorText: String? = null,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false
)

enum class BrowserCommandType(val nativeId: Int) {
    NONE(0),
    SCROLL_BY(1),
    FOCUS_NEXT(2),
    ACTIVATE_FOCUSED(3),
    OPEN_URL_BAR(4),
    OPEN_HOME(5),
    OPEN_BOOKMARKS(6),
    ZOOM_IN(7),
    ZOOM_OUT(8),
    SCROLL_TOP(9),
    SCROLL_BOTTOM(10),
    GO_BACK(11),
    OPEN_OPTIONS(12),
    MOVE_POINTER(13),
    OPEN_CONTEXT_MENU(14);

    companion object {
        fun fromId(id: Int): BrowserCommandType = entries.firstOrNull { it.nativeId == id } ?: NONE
    }
}

data class BrowserCommandResult(
    val type: BrowserCommandType,
    val scrollDx: Int = 0,
    val scrollDy: Int = 0,
    val targetNodeId: Int = -1,
    val repeatMultiplier: Int = 1
)

/**
 * Kotlin <-> C++20 NokiaBrowserController JNI Facade.
 * Keeps browser abstractions & 512 MB low-memory policy isolated from NokiaOsCore.
 * Talks exclusively to the C++20 OS Chromium C ABI (`libnokia_chromium_content.so`) — zero Android WebView inside the OS core or facade.
 * Any Android WebView fallback is strictly isolated in the Android host UI layer (`NokiaAndroidWebViewFallback.kt`).
 */
object NokiaBrowserFacade {

    private var nativeLibLoaded: Boolean = false

    init {
        nativeLibLoaded = try {
            System.loadLibrary("nokia_os")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    private external fun nativeInitBrowser(
        systemRamMb: Int,
        jsEnabled: Boolean,
        imagesEnabled: Boolean,
        cookiesEnabled: Boolean,
        lowRamMode: Boolean,
        zoomPercent: Int,
        textScalePercent: Int,
        tlsRequired: Boolean,
        userAgent: String
    ): Boolean

    private external fun nativeIsChromiumContentReady(): Boolean
    private external fun nativeGetEngineSummary(): String
    private external fun nativeGetChromiumLoadStatus(): String
    private external fun nativeGetMemoryPolicySummary(): String
    private external fun nativeNormalizeUrl(rawInput: String): String
    private external fun nativeUpdateSettings(
        jsEnabled: Boolean,
        imagesEnabled: Boolean,
        cookiesEnabled: Boolean,
        lowRamMode: Boolean,
        zoomPercent: Int,
        textScalePercent: Int,
        homeUrl: String,
        searchTemplate: String,
        userAgent: String
    )
    private external fun nativeNotifyMemoryPressure(level: Int)
    private external fun nativeHandlePageKey(halKeyCode: Int, isLongPress: Boolean, repeatTicks: Int): IntArray
    private external fun nativeUpdateFocusNodes(
        nodeIds: IntArray,
        rects4f: FloatArray,
        interactives: BooleanArray,
        editables: BooleanArray,
        tags: Array<String>,
        labels: Array<String>,
        hrefs: Array<String>
    )
    private external fun nativeOpenMailApp(gmailUrl: String): Boolean
    private external fun nativeSetAppProfile(profileId: Int)
    private external fun nativeResolveCursorKind(isLoading: Boolean, isEditable: Boolean, isInteractive: Boolean): Int
    private external fun nativeSetPointerMode(enabled: Boolean)
    private external fun nativeSetPointerSpeed(speed: Float)
    private external fun nativeResetPointer()
    private external fun nativeOnPointerViewportScrolled()
    private external fun nativeMovePointer(halKeyCode: Int, isLongPress: Boolean, repeatTicks: Int): IntArray
    private external fun nativeUpdatePointerHoverFromDom(
        tag: String,
        label: String,
        href: String,
        isEditable: Boolean,
        isInteractive: Boolean,
        rectX: Float,
        rectY: Float,
        rectW: Float,
        rectH: Float
    )
    private external fun nativeGetPointerFloats(): FloatArray
    private external fun nativeGetPointerFlags(): IntArray
    private external fun nativeGetPointerStrings(): Array<String>?
    private external fun nativeSetBrowserViewport(widthPx: Int, heightPx: Int, deviceScaleFactor: Float)
    private external fun nativeNavigateUrl(rawUrlOrQuery: String): Boolean
    private external fun nativeBrowserBack(): Boolean
    private external fun nativeBrowserForward(): Boolean
    private external fun nativeBrowserReload()
    private external fun nativeBrowserStop()
    private external fun nativeCopyBrowserFrameRgba(dstRgba: ByteArray, widthPx: Int, heightPx: Int): Boolean
    private external fun nativeSendKeyEvent(halKeyCode: Int, pressed: Boolean, isLongPress: Boolean)
    private external fun nativeSendPointerEvent(normX: Float, normY: Float, eventKind: Int)
    private external fun nativeClearBrowserData()
    private external fun nativeScanFocusNodes()
    private external fun nativeInspectAtPointer(normX: Float, normY: Float)
    private external fun nativeInjectText(text: String, replaceAll: Boolean)
    private external fun nativeReadSelection()
    private external fun nativeSetDownloadDir(downloadDirPath: String)
    private external fun nativeScrollBy(dxPx: Int, dyPx: Int)
    private external fun nativeScrollToEdge(bottom: Boolean)
    private external fun nativeActivateNode(nodeId: Int, normX: Float, normY: Float)
    private external fun nativeOpenNewTab(urlOrEmpty: String): Int
    private external fun nativeSwitchToTab(tabId: Int): Boolean
    private external fun nativeCloseTab(tabId: Int): Boolean
    private external fun nativeAttachSurface(surface: Surface?, widthPx: Int, heightPx: Int): Boolean
    private external fun nativeDetachSurface()

    fun scanFocusNodesNative() {
        if (nativeLibLoaded) nativeScanFocusNodes()
    }

    fun inspectAtPointerNative(normX: Float, normY: Float) {
        if (nativeLibLoaded) nativeInspectAtPointer(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f))
    }

    fun injectTextNative(text: String, replaceAll: Boolean = false) {
        if (nativeLibLoaded) nativeInjectText(text, replaceAll)
    }

    fun readSelectionNative() {
        if (nativeLibLoaded) nativeReadSelection()
    }

    fun setDownloadDirNative(downloadDirPath: String) {
        if (nativeLibLoaded) nativeSetDownloadDir(downloadDirPath)
    }

    fun scrollByNative(dxPx: Int, dyPx: Int) {
        if (nativeLibLoaded) nativeScrollBy(dxPx, dyPx)
    }

    fun scrollToEdgeNative(bottom: Boolean) {
        if (nativeLibLoaded) nativeScrollToEdge(bottom)
    }

    fun activateNodeNative(nodeId: Int, normX: Float, normY: Float) {
        if (nativeLibLoaded) nativeActivateNode(nodeId, normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f))
    }

    fun attachSurfaceNative(surface: Surface?, widthPx: Int, heightPx: Int): Boolean =
        if (nativeLibLoaded) nativeAttachSurface(surface, widthPx, heightPx) else false

    fun detachSurfaceNative() {
        if (nativeLibLoaded) nativeDetachSurface()
    }

    private val _tabs = MutableStateFlow(
        listOf(
            BrowserTabState(
                tabId = 1,
                url = "https://www.google.com",
                title = "Google",
                isActive = true,
                hasLiveRenderer = true
            )
        )
    )
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _pageInfo = MutableStateFlow(BrowserPageInfoState())
    val pageInfo: StateFlow<BrowserPageInfoState> = _pageInfo.asStateFlow()

    private val _focusHighlight = MutableStateFlow(BrowserFocusHighlight())
    val focusHighlight: StateFlow<BrowserFocusHighlight> = _focusHighlight.asStateFlow()

    private val _interactionMode = MutableStateFlow(BrowserInteractionMode.PAGE_SCROLL)
    val interactionMode: StateFlow<BrowserInteractionMode> = _interactionMode.asStateFlow()

    private val _pointerState = MutableStateFlow(BrowserPointerState())
    val pointerState: StateFlow<BrowserPointerState> = _pointerState.asStateFlow()

    private val _selectionState = MutableStateFlow(BrowserSelectionState())
    val selectionState: StateFlow<BrowserSelectionState> = _selectionState.asStateFlow()

    private val _urlBarFocused = MutableStateFlow(false)
    val urlBarFocused: StateFlow<Boolean> = _urlBarFocused.asStateFlow()

    data class NativeEditableEvent(
        val seq: Int = 0,
        val tabId: Int = 1,
        val fieldLabel: String = "",
        val initialValue: String = "",
        val htmlInputType: String = "text"
    )

    data class NativeSelectionEvent(
        val seq: Int = 0,
        val tabId: Int = 1,
        val selectedText: String = ""
    )

    data class NativeDownloadEvent(
        val seq: Int = 0,
        val tabId: Int = 1,
        val fileName: String = "",
        val url: String = "",
        val mimeType: String = "",
        val sizeBytes: Long = 0L,
        val referer: String = "",
        val userAgent: String = ""
    )

    private val _frameReadySeq = MutableStateFlow(0)
    val frameReadySeq: StateFlow<Int> = _frameReadySeq.asStateFlow()

    private val _nativeEditableEvent = MutableStateFlow(NativeEditableEvent())
    val nativeEditableEvent: StateFlow<NativeEditableEvent> = _nativeEditableEvent.asStateFlow()

    private val _nativeSelectionEvent = MutableStateFlow(NativeSelectionEvent())
    val nativeSelectionEvent: StateFlow<NativeSelectionEvent> = _nativeSelectionEvent.asStateFlow()

    private val _nativeDownloadEvent = MutableStateFlow(NativeDownloadEvent())
    val nativeDownloadEvent: StateFlow<NativeDownloadEvent> = _nativeDownloadEvent.asStateFlow()

    private var focusCandidates: List<BrowserFocusCandidate> = emptyList()
    private var nextTabId: Int = 2
    private var detectedRamMb: Int = 512
    private var activeUserAgent: String = BrowserEnvironment.DEFAULT_MOBILE_USER_AGENT

    val isNativeControllerActive: Boolean get() = nativeLibLoaded
    val isChromiumContentApiActive: Boolean
        get() = nativeLibLoaded && runCatching { nativeIsChromiumContentReady() }.getOrDefault(false)

    fun currentUserAgent(context: Context? = null): String {
        if (context != null) {
            activeUserAgent = BrowserEnvironment.realDeviceUserAgent(context)
        }
        return activeUserAgent
    }

    fun chromiumLoadStatus(): String = if (nativeLibLoaded) {
        runCatching { nativeGetChromiumLoadStatus() }.getOrDefault("Prebuilt wrapper status unavailable")
    } else {
        "libnokia_os.so not loaded"
    }

    fun initialize(context: Context?, settings: S40Settings) {
        detectedRamMb = detectDeviceRamMb(context, settings.browserLowRamMode)
        activeUserAgent = if (context != null) {
            BrowserEnvironment.realDeviceUserAgent(context)
        } else {
            BrowserEnvironment.DEFAULT_MOBILE_USER_AGENT
        }
        if (nativeLibLoaded) {
            nativeInitBrowser(
                systemRamMb = detectedRamMb,
                jsEnabled = settings.browserJs,
                imagesEnabled = settings.browserImages,
                cookiesEnabled = settings.browserCookiesEnabled,
                lowRamMode = settings.browserLowRamMode,
                zoomPercent = settings.browserZoomPercent,
                textScalePercent = settings.browserTextScalePercent,
                tlsRequired = settings.configTlsRequired,
                userAgent = activeUserAgent
            )
        }
    }

    fun syncSettings(settings: S40Settings) {
        if (nativeLibLoaded) {
            nativeUpdateSettings(
                jsEnabled = settings.browserJs,
                imagesEnabled = settings.browserImages,
                cookiesEnabled = settings.browserCookiesEnabled,
                lowRamMode = settings.browserLowRamMode,
                zoomPercent = settings.browserZoomPercent,
                textScalePercent = settings.browserTextScalePercent,
                homeUrl = settings.browserHome,
                searchTemplate = searchTemplateFor(settings.browserSearchEngine),
                userAgent = activeUserAgent
            )
        }
    }

    @Suppress("unused")
    fun onNativeNavigationState(
        @Suppress("UNUSED_PARAMETER") tabId: Int,
        url: String,
        title: String,
        loadState: Int,
        progress: Int,
        tlsVerified: Boolean,
        canGoBack: Boolean,
        canGoForward: Boolean,
        errorText: String
    ) {
        val isLoading = loadState == 1
        val err = errorText.takeIf { it.isNotBlank() }
        val sslWarn = if (loadState == 3 && (err?.contains("TLS", ignoreCase = true) == true || err?.contains("cert", ignoreCase = true) == true)) err else null
        onNavigationUpdate(
            url = url,
            title = title.takeIf { it.isNotBlank() },
            progress = progress.coerceIn(0, 100),
            isLoading = isLoading,
            sslWarning = sslWarn,
            errorText = err,
            canGoBack = canGoBack,
            canGoForward = canGoForward
        )
        if (!tlsVerified && sslWarn == null && url.startsWith("https://", ignoreCase = true) && !isLoading && loadState == 2) {
            // Keep tlsVerified aligned with native check without fabricating errors
        }
    }

    @Suppress("unused")
    fun onNativeFrameReady(
        @Suppress("UNUSED_PARAMETER") tabId: Int,
        @Suppress("UNUSED_PARAMETER") widthPx: Int,
        @Suppress("UNUSED_PARAMETER") heightPx: Int
    ) {
        _frameReadySeq.value += 1
    }

    @Suppress("unused")
    fun onNativeFocusNodesJson(
        @Suppress("UNUSED_PARAMETER") tabId: Int,
        nodesJson: String
    ) {
        val parsed = parseFocusJsonArray(nodesJson)
        updateDomFocusCandidates(parsed)
    }

    @Suppress("unused")
    fun onNativePointerHoverJson(
        @Suppress("UNUSED_PARAMETER") tabId: Int,
        hoverJson: String
    ) {
        val clean = decodeJsonString(hoverJson) ?: return
        runCatching {
            val o = JSONObject(clean)
            updatePointerHoverFromDom(
                tag = o.optString("tag"),
                label = o.optString("label"),
                href = o.optString("href"),
                isEditable = o.optBoolean("edit", false),
                rectX = o.optDouble("x", 0.0).toFloat(),
                rectY = o.optDouble("y", 0.0).toFloat(),
                rectW = o.optDouble("w", 0.0).toFloat(),
                rectH = o.optDouble("h", 0.0).toFloat(),
                isInteractive = o.optBoolean("inter", false)
            )
        }
    }

    @Suppress("unused")
    fun onNativeEditableActivated(
        tabId: Int,
        fieldLabel: String,
        initialValue: String,
        htmlInputType: String
    ) {
        val nextSeq = _nativeEditableEvent.value.seq + 1
        _nativeEditableEvent.value = NativeEditableEvent(
            seq = nextSeq,
            tabId = tabId,
            fieldLabel = fieldLabel.ifBlank { "Text" },
            initialValue = initialValue,
            htmlInputType = htmlInputType.ifBlank { "text" }
        )
    }

    @Suppress("unused")
    fun onNativeSelectionRead(
        tabId: Int,
        selectedText: String
    ) {
        val ptr = _pointerState.value
        updateSelectionAndCaretState(
            hasSelection = selectedText.isNotEmpty(),
            selectedText = selectedText,
            isEditableFocused = ptr.hoveredIsEditable,
            focusedLinkHref = ptr.hoveredHref
        )
        val nextSeq = _nativeSelectionEvent.value.seq + 1
        _nativeSelectionEvent.value = NativeSelectionEvent(
            seq = nextSeq,
            tabId = tabId,
            selectedText = selectedText
        )
    }

    @Suppress("unused")
    fun onNativeDownloadRequested(
        tabId: Int,
        fileName: String,
        url: String,
        mimeType: String,
        totalBytes: Long,
        referer: String
    ) {
        val nextSeq = _nativeDownloadEvent.value.seq + 1
        _nativeDownloadEvent.value = NativeDownloadEvent(
            seq = nextSeq,
            tabId = tabId,
            fileName = fileName,
            url = url,
            mimeType = mimeType,
            sizeBytes = totalBytes.coerceAtLeast(0L),
            referer = referer,
            userAgent = activeUserAgent
        )
    }

    internal fun parseFocusJsonArray(rawJson: String?): List<BrowserFocusCandidate> {
        val clean = decodeJsonString(rawJson) ?: return emptyList()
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

    internal fun decodeJsonString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        return if (raw.startsWith("\"") && raw.endsWith("\"")) {
            runCatching { JSONArray("[$raw]").getString(0) }.getOrNull()
        } else {
            raw
        }
    }

    fun openMailApp(gmailUrl: String = "https://mail.google.com/"): Boolean {
        val target = gmailUrl.ifBlank { "https://mail.google.com/" }
        return if (nativeLibLoaded) {
            nativeOpenMailApp(target)
        } else {
            true
        }
    }

    fun setAppProfile(isMailApp: Boolean) {
        if (nativeLibLoaded) {
            nativeSetAppProfile(if (isMailApp) 1 else 0)
        }
    }

    fun resolveCursorKind(isLoading: Boolean, pointer: BrowserPointerState): BrowserCursorKind {
        val isInteractive = pointer.hoveredIsInteractive ||
            pointer.hoveredIsEditable ||
            pointer.hoveredTag.isNotBlank() ||
            pointer.hoveredLabel.isNotBlank() ||
            pointer.hoveredHref.isNotBlank()
        return if (nativeLibLoaded) {
            BrowserCursorKind.fromId(
                nativeResolveCursorKind(isLoading, pointer.hoveredIsEditable, isInteractive)
            )
        } else {
            when {
                isLoading -> BrowserCursorKind.LOADING_SPINNER
                pointer.hoveredIsEditable -> BrowserCursorKind.TEXT_IBEAM
                isInteractive -> BrowserCursorKind.HAND_POINTER
                else -> BrowserCursorKind.ARROW
            }
        }
    }

    fun searchTemplateFor(name: String): String = when (name) {
        "DuckDuckGo" -> "https://duckduckgo.com/?q="
        "Wikipedia" -> "https://en.wikipedia.org/w/index.php?search="
        else -> "https://www.google.com/search?q="
    }

    fun normalizeInput(rawInput: String, settings: S40Settings): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return settings.browserHome
        if (nativeLibLoaded) {
            return nativeNormalizeUrl(trimmed)
        }
        val lower = trimmed.lowercase(Locale.US)
        return when {
            lower.startsWith("https://") -> trimmed
            lower.startsWith("http://") -> BrowserEnvironment.normalizeHttpsUrl(trimmed, settings.configTlsRequired)
            lower.contains("://") || lower.startsWith("javascript:") ||
                lower.startsWith("file:") || lower.startsWith("data:") || lower.startsWith("content:") -> settings.browserHome
            trimmed.contains('.') && !trimmed.contains(' ') ->
                "${if (settings.configTlsRequired) "https" else "http"}://$trimmed"
            else -> "${searchTemplateFor(settings.browserSearchEngine)}${Uri.encode(trimmed)}"
        }
    }

    fun dispatchPageKey(key: S40Key, isLongPress: Boolean, repeatTicks: Int): BrowserCommandResult {
        val halCode = mapHalKey(key)
        val result = if (nativeLibLoaded && halCode != 0) {
            val arr = nativeHandlePageKey(halCode, isLongPress, repeatTicks)
            if (arr.size >= 5) {
                BrowserCommandResult(
                    type = BrowserCommandType.fromId(arr[0]),
                    scrollDx = arr[1],
                    scrollDy = arr[2],
                    targetNodeId = arr[3],
                    repeatMultiplier = arr[4]
                )
            } else {
                fallbackKeyCommand(key, isLongPress, repeatTicks)
            }
        } else {
            fallbackKeyCommand(key, isLongPress, repeatTicks)
        }

        if (result.type == BrowserCommandType.FOCUS_NEXT && result.targetNodeId >= 0) {
            focusCandidates.firstOrNull { it.nodeId == result.targetNodeId }?.let { node ->
                _focusHighlight.value = BrowserFocusHighlight(
                    nodeId = node.nodeId,
                    label = node.label,
                    href = node.href,
                    normX = node.normX,
                    normY = node.normY,
                    normW = node.normW,
                    normH = node.normH,
                    isEditable = node.isEditable
                )
            }
        }
        return result
    }

    fun updateDomFocusCandidates(candidates: List<BrowserFocusCandidate>) {
        focusCandidates = candidates
        if (candidates.isEmpty()) {
            _focusHighlight.value = BrowserFocusHighlight()
            return
        }
        if (nativeLibLoaded) {
            val ids = IntArray(candidates.size)
            val rects = FloatArray(candidates.size * 4)
            val inter = BooleanArray(candidates.size)
            val edits = BooleanArray(candidates.size)
            val tags = Array(candidates.size) { "" }
            val labels = Array(candidates.size) { "" }
            val hrefs = Array(candidates.size) { "" }
            candidates.forEachIndexed { idx, c ->
                ids[idx] = c.nodeId
                rects[idx * 4 + 0] = c.normX
                rects[idx * 4 + 1] = c.normY
                rects[idx * 4 + 2] = c.normW
                rects[idx * 4 + 3] = c.normH
                inter[idx] = true
                edits[idx] = c.isEditable
                tags[idx] = c.tagName
                labels[idx] = c.label
                hrefs[idx] = c.href
            }
            nativeUpdateFocusNodes(ids, rects, inter, edits, tags, labels, hrefs)
        }

        val current = _focusHighlight.value
        val preserved = candidates.firstOrNull { it.nodeId == current.nodeId }
            ?: candidates.firstOrNull { current.href.isNotEmpty() && it.href == current.href }
            ?: candidates.firstOrNull { current.label.isNotEmpty() && it.label == current.label }
            ?: candidates.first()

        _focusHighlight.value = BrowserFocusHighlight(
            nodeId = preserved.nodeId,
            label = preserved.label,
            href = preserved.href,
            normX = preserved.normX,
            normY = preserved.normY,
            normW = preserved.normW,
            normH = preserved.normH,
            isEditable = preserved.isEditable
        )
        if (_pointerState.value.isVisible) {
            if (nativeLibLoaded) {
                syncPointerFromNative()
            } else {
                updateHoveredCandidateAt(_pointerState.value.normX, _pointerState.value.normY)
            }
        }
    }

    fun clearFocus() {
        focusCandidates = emptyList()
        _urlBarFocused.value = false
        _focusHighlight.value = BrowserFocusHighlight()
        if (nativeLibLoaded) {
            nativeResetPointer()
            syncPointerFromNative()
        } else {
            _pointerState.value = _pointerState.value.copy(
                normX = 0.5f,
                normY = 0.35f,
                hoveredNodeId = -1,
                hoveredTag = "",
                hoveredLabel = "",
                hoveredHref = "",
                hoveredIsEditable = false,
                hoveredIsInteractive = false,
                hoveredX = 0f,
                hoveredY = 0f,
                hoveredW = 0f,
                hoveredH = 0f
            )
        }
    }

    fun setUrlBarFocused(focused: Boolean) {
        _urlBarFocused.value = focused
    }

    /**
     * Determines whether a D-pad UP action should move focus into the top browser URL bar
     * (when the page is scrolled at the top and there is no focusable DOM element above).
     */
    fun shouldFocusUrlBarOnUp(
        scrollY: Int,
        commandType: BrowserCommandType,
        scrollDy: Int,
        hasCandidateAbove: Boolean
    ): Boolean {
        if (scrollY > 16) return false
        return commandType == BrowserCommandType.SCROLL_BY && scrollDy < 0 && !hasCandidateAbove
    }

    /**
     * Checks if there is any scanned DOM focus candidate strictly above the currently highlighted node.
     */
    fun hasFocusCandidateAboveCurrent(): Boolean {
        val cur = _focusHighlight.value
        if (!cur.isVisible || focusCandidates.size <= 1) return false
        val cy = cur.normY + cur.normH * 0.5f
        return focusCandidates.any { cand ->
            cand.nodeId != cur.nodeId && (cand.normY + cand.normH * 0.5f) < (cy - 0.012f)
        }
    }

    private fun syncPointerFromNative() {
        if (!nativeLibLoaded) return
        val floats = nativeGetPointerFloats()
        val flags = nativeGetPointerFlags()
        val strs = nativeGetPointerStrings()
        if (floats.size < 7 || flags.size < 4) return
        val tag = strs?.getOrNull(0).orEmpty()
        val label = strs?.getOrNull(1).orEmpty()
        val href = strs?.getOrNull(2).orEmpty()
        val next = BrowserPointerState(
            normX = floats[0].coerceIn(0.005f, 0.995f),
            normY = floats[1].coerceIn(0.005f, 0.995f),
            speed = floats[2].coerceIn(0.5f, 3.0f),
            isVisible = flags[0] != 0,
            hoveredNodeId = flags[1],
            hoveredTag = tag,
            hoveredLabel = label,
            hoveredHref = href,
            hoveredIsEditable = flags[2] != 0,
            hoveredIsInteractive = flags[3] != 0,
            hoveredX = floats[3].coerceIn(0f, 1f),
            hoveredY = floats[4].coerceIn(0f, 1f),
            hoveredW = floats[5].coerceIn(0f, (1f - floats[3].coerceIn(0f, 1f)).coerceAtLeast(0f)),
            hoveredH = floats[6].coerceIn(0f, (1f - floats[4].coerceIn(0f, 1f)).coerceAtLeast(0f))
        )
        _pointerState.value = next
        if (next.hoveredNodeId >= 0 && next.hasHoveredRect) {
            _focusHighlight.value = BrowserFocusHighlight(
                nodeId = next.hoveredNodeId,
                label = next.hoveredLabel,
                href = next.hoveredHref,
                normX = next.hoveredX,
                normY = next.hoveredY,
                normW = next.hoveredW,
                normH = next.hoveredH,
                isEditable = next.hoveredIsEditable
            )
        }
    }

    fun setPointerMode(enabled: Boolean) {
        if (nativeLibLoaded) {
            nativeSetPointerMode(enabled)
            syncPointerFromNative()
        } else {
            val current = _pointerState.value
            _pointerState.value = current.copy(isVisible = enabled)
            if (enabled) {
                updateHoveredCandidateAt(current.normX, current.normY)
            }
        }
        _interactionMode.value = when {
            enabled -> BrowserInteractionMode.POINTER
            _selectionState.value.hasSelection -> BrowserInteractionMode.TEXT_SELECTION
            _selectionState.value.isEditableFocused -> BrowserInteractionMode.TEXT_CARET
            else -> BrowserInteractionMode.PAGE_SCROLL
        }
    }

    fun togglePointerMode(): Boolean {
        val next = !_pointerState.value.isVisible
        setPointerMode(next)
        return next
    }

    fun setPointerSpeed(speed: Float) {
        if (nativeLibLoaded) {
            nativeSetPointerSpeed(speed)
            syncPointerFromNative()
        } else {
            _pointerState.value = _pointerState.value.copy(speed = speed.coerceIn(0.5f, 3.0f))
        }
    }

    /**
     * Moves the independent D-pad browser pointer by a direction key via Nokia C++20 core.
     * Returns scroll hints when the pointer reaches viewport edges so the pointer
     * remains predictable across scrolling without clobbering active text selection.
     */
    fun movePointer(key: S40Key, isLongPress: Boolean = false, repeatTicks: Int = 0): BrowserCommandResult {
        if (nativeLibLoaded) {
            val halCode = mapHalKey(key)
            if (halCode == 0) return BrowserCommandResult(BrowserCommandType.NONE)
            val arr = nativeMovePointer(halCode, isLongPress, repeatTicks)
            syncPointerFromNative()
            return if (arr.size >= 5) {
                BrowserCommandResult(
                    type = BrowserCommandType.fromId(arr[0]),
                    scrollDx = arr[1],
                    scrollDy = arr[2],
                    targetNodeId = arr[3],
                    repeatMultiplier = arr[4]
                )
            } else {
                BrowserCommandResult(BrowserCommandType.NONE)
            }
        }

        val cur = _pointerState.value
        val clampedSpeed = cur.speed.coerceIn(0.5f, 3.0f)
        val baseStep = 0.045f * clampedSpeed
        val accel = if (isLongPress) (1.0f + repeatTicks.coerceIn(1, 5) * 0.30f) else 1.0f
        val step = (baseStep * accel).coerceAtMost(0.18f)

        var nx = cur.normX
        var ny = cur.normY
        var scrollDx = 0
        var scrollDy = 0
        val scrollStep = (84f * clampedSpeed * accel).toInt().coerceIn(48, 280)

        when (key) {
            S40Key.DPAD_UP, S40Key.NUM_2 -> {
                if (ny - step < 0.015f) {
                    ny = 0.015f
                    scrollDy = -scrollStep
                } else {
                    ny -= step
                }
            }
            S40Key.DPAD_DOWN, S40Key.NUM_8 -> {
                if (ny + step > 0.985f) {
                    ny = 0.985f
                    scrollDy = scrollStep
                } else {
                    ny += step
                }
            }
            S40Key.DPAD_LEFT, S40Key.NUM_4 -> {
                if (nx - step < 0.010f) {
                    nx = 0.010f
                    scrollDx = -scrollStep
                } else {
                    nx -= step
                }
            }
            S40Key.DPAD_RIGHT, S40Key.NUM_6 -> {
                if (nx + step > 0.990f) {
                    nx = 0.990f
                    scrollDx = scrollStep
                } else {
                    nx += step
                }
            }
            else -> return BrowserCommandResult(BrowserCommandType.NONE)
        }

        _pointerState.value = cur.copy(
            normX = nx.coerceIn(0.005f, 0.995f),
            normY = ny.coerceIn(0.005f, 0.995f),
            isVisible = true
        )
        updateHoveredCandidateAt(_pointerState.value.normX, _pointerState.value.normY)
        return BrowserCommandResult(
            type = BrowserCommandType.MOVE_POINTER,
            scrollDx = scrollDx,
            scrollDy = scrollDy,
            targetNodeId = _pointerState.value.hoveredNodeId,
            repeatMultiplier = if (isLongPress) (repeatTicks + 1).coerceIn(2, 6) else 1
        )
    }

    /**
     * Re-evaluates which DOM candidate lies beneath the pointer after a scroll or DOM refresh
     * without resetting the pointer coordinates.
     */
    fun onViewportScrolled() {
        if (nativeLibLoaded) {
            nativeOnPointerViewportScrolled()
            syncPointerFromNative()
        } else if (_pointerState.value.isVisible) {
            updateHoveredCandidateAt(_pointerState.value.normX, _pointerState.value.normY)
        }
    }

    fun updateSelectionAndCaretState(
        hasSelection: Boolean,
        selectedText: String,
        isEditableFocused: Boolean,
        focusedLinkHref: String = ""
    ) {
        _selectionState.value = BrowserSelectionState(
            hasSelection = hasSelection && selectedText.isNotEmpty(),
            selectedText = if (hasSelection) selectedText else "",
            isEditableFocused = isEditableFocused,
            focusedLinkHref = focusedLinkHref
        )
        if (!_pointerState.value.isVisible) {
            _interactionMode.value = when {
                hasSelection && selectedText.isNotEmpty() -> BrowserInteractionMode.TEXT_SELECTION
                isEditableFocused -> BrowserInteractionMode.TEXT_CARET
                else -> BrowserInteractionMode.PAGE_SCROLL
            }
        }
    }

    fun updatePointerHoverFromDom(
        tag: String,
        label: String,
        href: String,
        isEditable: Boolean,
        rectX: Float = 0f,
        rectY: Float = 0f,
        rectW: Float = 0f,
        rectH: Float = 0f,
        isInteractive: Boolean = false
    ) {
        if (nativeLibLoaded) {
            nativeUpdatePointerHoverFromDom(
                tag = tag,
                label = label,
                href = href,
                isEditable = isEditable,
                isInteractive = isInteractive,
                rectX = rectX,
                rectY = rectY,
                rectW = rectW,
                rectH = rectH
            )
            syncPointerFromNative()
            if (label.isNotBlank() || href.isNotBlank()) {
                _focusHighlight.value = _focusHighlight.value.copy(
                    label = label.ifBlank { tag },
                    href = href,
                    isEditable = isEditable
                )
            }
            return
        }
        val cur = _pointerState.value
        val effectiveInteractive = isInteractive || isEditable || tag.isNotBlank() || label.isNotBlank() || href.isNotBlank()
        val cx = rectX.coerceIn(0f, 1f)
        val cy = rectY.coerceIn(0f, 1f)
        val cw = rectW.coerceIn(0f, (1f - cx).coerceAtLeast(0f))
        val ch = rectH.coerceIn(0f, (1f - cy).coerceAtLeast(0f))
        _pointerState.value = cur.copy(
            hoveredTag = tag,
            hoveredLabel = label,
            hoveredHref = href,
            hoveredIsEditable = isEditable,
            hoveredIsInteractive = effectiveInteractive,
            hoveredX = cx,
            hoveredY = cy,
            hoveredW = cw,
            hoveredH = ch
        )
        if (label.isNotBlank() || href.isNotBlank()) {
            _focusHighlight.value = _focusHighlight.value.copy(
                label = label.ifBlank { tag },
                href = href,
                isEditable = isEditable
            )
        }
    }

    private fun updateHoveredCandidateAt(normX: Float, normY: Float) {
        val hit = focusCandidates.firstOrNull { c ->
            normX >= c.normX && normX <= c.normX + c.normW &&
                normY >= c.normY && normY <= c.normY + c.normH
        }
        val cx = hit?.normX?.coerceIn(0f, 1f) ?: 0f
        val cy = hit?.normY?.coerceIn(0f, 1f) ?: 0f
        val cw = hit?.normW?.coerceIn(0f, (1f - cx).coerceAtLeast(0f)) ?: 0f
        val ch = hit?.normH?.coerceIn(0f, (1f - cy).coerceAtLeast(0f)) ?: 0f
        _pointerState.value = _pointerState.value.copy(
            hoveredNodeId = hit?.nodeId ?: -1,
            hoveredTag = hit?.tagName.orEmpty(),
            hoveredLabel = hit?.label.orEmpty(),
            hoveredHref = hit?.href.orEmpty(),
            hoveredIsEditable = hit?.isEditable ?: false,
            hoveredIsInteractive = hit != null,
            hoveredX = cx,
            hoveredY = cy,
            hoveredW = cw,
            hoveredH = ch
        )
        if (hit != null) {
            _focusHighlight.value = BrowserFocusHighlight(
                nodeId = hit.nodeId,
                label = hit.label,
                href = hit.href,
                normX = cx,
                normY = cy,
                normW = cw,
                normH = ch,
                isEditable = hit.isEditable
            )
        }
    }

    fun onNavigationUpdate(
        url: String,
        title: String? = null,
        progress: Int? = null,
        isLoading: Boolean? = null,
        sslWarning: String? = null,
        errorText: String? = null,
        canGoBack: Boolean? = null,
        canGoForward: Boolean? = null
    ) {
        val cur = _pageInfo.value
        val resolvedUrl = url.ifBlank { cur.url }
        val isHttps = resolvedUrl.lowercase(Locale.US).startsWith("https://")
        val parsedOrigin = runCatching {
            val u = Uri.parse(resolvedUrl)
            if (!u.scheme.isNullOrBlank() && !u.host.isNullOrBlank()) "${u.scheme}://${u.host}" else resolvedUrl
        }.getOrDefault(resolvedUrl)

        _pageInfo.value = cur.copy(
            url = resolvedUrl,
            title = title?.takeIf { it.isNotBlank() } ?: cur.title,
            origin = parsedOrigin,
            isHttps = isHttps,
            tlsVerified = isHttps && sslWarning == null,
            progress = progress ?: cur.progress,
            isLoading = isLoading ?: cur.isLoading,
            sslWarning = sslWarning,
            errorText = errorText,
            canGoBack = canGoBack ?: cur.canGoBack,
            canGoForward = canGoForward ?: cur.canGoForward
        )

        _tabs.value = _tabs.value.map { tab ->
            if (tab.isActive) {
                tab.copy(
                    url = resolvedUrl,
                    title = title?.takeIf { it.isNotBlank() } ?: tab.title
                )
            } else tab
        }
    }

    fun openNewTab(url: String, lowRamMode: Boolean): BrowserTabState {
        val nativeTabId = if (nativeLibLoaded) runCatching { nativeOpenNewTab(url) }.getOrDefault(-1) else -1
        val current = _tabs.value.toMutableList()
        val maxTabs = if (lowRamMode) 2 else 3
        if (current.size >= maxTabs) {
            val dropIdx = current.indexOfFirst { !it.isActive }
            if (dropIdx >= 0) current.removeAt(dropIdx)
        }
        val assignedId = if (nativeTabId > 0) nativeTabId else nextTabId++
        if (nativeTabId >= nextTabId) nextTabId = nativeTabId + 1
        val newTab = BrowserTabState(
            tabId = assignedId,
            url = url,
            title = "New tab",
            isActive = true,
            hasLiveRenderer = true
        )
        val updated = current.map {
            it.copy(
                isActive = false,
                hasLiveRenderer = if (lowRamMode) false else it.hasLiveRenderer
            )
        } + newTab
        _tabs.value = updated
        if (lowRamMode) notifyMemoryPressure(2)
        return newTab
    }

    fun switchTab(tabId: Int, lowRamMode: Boolean): BrowserTabState? {
        val target = _tabs.value.firstOrNull { it.tabId == tabId } ?: return null
        if (nativeLibLoaded) {
            runCatching { nativeSwitchToTab(tabId) }
        }
        _tabs.value = _tabs.value.map { t ->
            t.copy(
                isActive = (t.tabId == tabId),
                hasLiveRenderer = if (t.tabId == tabId) true else !lowRamMode && t.hasLiveRenderer
            )
        }
        if (lowRamMode) notifyMemoryPressure(1)
        return target
    }

    fun closeTab(tabId: Int): BrowserTabState? {
        val cur = _tabs.value
        if (cur.size <= 1) return cur.firstOrNull()
        if (nativeLibLoaded) {
            runCatching { nativeCloseTab(tabId) }
        }
        val remaining = cur.filterNot { it.tabId == tabId }
        val active = remaining.firstOrNull { it.isActive } ?: remaining.last()
        _tabs.value = remaining.map { it.copy(isActive = it.tabId == active.tabId, hasLiveRenderer = it.tabId == active.tabId) }
        return active
    }

    fun resetSafeSession(homeUrl: String) {
        clearFocus()
        nextTabId = 2
        _tabs.value = listOf(
            BrowserTabState(
                tabId = 1,
                url = homeUrl,
                title = "Safe Session",
                isActive = true,
                hasLiveRenderer = true
            )
        )
        onNavigationUpdate(url = homeUrl, title = "Safe Session", progress = 0, isLoading = false, sslWarning = null, errorText = null, canGoBack = false, canGoForward = false)
    }

    fun notifyMemoryPressure(level: Int) {
        if (nativeLibLoaded) {
            nativeNotifyMemoryPressure(level.coerceIn(0, 2))
        }
    }

    fun setViewport(widthPx: Int, heightPx: Int, deviceScaleFactor: Float) {
        if (nativeLibLoaded) {
            nativeSetBrowserViewport(widthPx.coerceAtLeast(128), heightPx.coerceAtLeast(160), deviceScaleFactor.coerceAtLeast(1f))
        }
    }

    fun navigateNative(urlOrQuery: String): Boolean =
        if (nativeLibLoaded) nativeNavigateUrl(urlOrQuery) else false

    fun goBackNative(): Boolean =
        if (nativeLibLoaded) nativeBrowserBack() else false

    fun goForwardNative(): Boolean =
        if (nativeLibLoaded) nativeBrowserForward() else false

    fun reloadNative() {
        if (nativeLibLoaded) nativeBrowserReload()
    }

    fun stopNative() {
        if (nativeLibLoaded) nativeBrowserStop()
    }

    fun copyFrameRgba(dstRgba: ByteArray, widthPx: Int, heightPx: Int): Boolean =
        if (nativeLibLoaded && isChromiumContentApiActive) {
            nativeCopyBrowserFrameRgba(dstRgba, widthPx, heightPx)
        } else {
            false
        }

    fun sendRawKey(key: S40Key, pressed: Boolean, isLongPress: Boolean = false) {
        if (nativeLibLoaded && isChromiumContentApiActive) {
            val halCode = mapHalKey(key)
            if (halCode != 0) nativeSendKeyEvent(halCode, pressed, isLongPress)
        }
    }

    fun sendPointerEvent(normX: Float, normY: Float, eventKind: Int) {
        if (nativeLibLoaded && isChromiumContentApiActive) {
            nativeSendPointerEvent(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f), eventKind.coerceIn(0, 2))
        }
    }

    fun clearBrowsingData() {
        if (nativeLibLoaded) {
            runCatching { nativeClearBrowserData() }
        }
    }

    fun engineDiagnosticSummary(context: Context): String {
        val cEngine = if (nativeLibLoaded) nativeGetEngineSummary() else "C++ Browser Core (Unloaded)"
        val activeBackend = if (isChromiumContentApiActive) {
            "OS Chromium C ABI"
        } else {
            "Chromium Engine Unbound (${chromiumLoadStatus()})"
        }
        return "$activeBackend • $cEngine"
    }

    fun memoryPolicySummary(): String {
        return if (nativeLibLoaded) {
            nativeGetMemoryPolicySummary()
        } else {
            "Standard browser memory mode"
        }
    }

    fun currentAppMemoryMb(context: Context): Int {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalMb = (memInfo.totalMem / (1024L * 1024L)).toInt()
            if (totalMb > 0) totalMb else detectedRamMb
        } catch (_: Exception) {
            detectedRamMb
        }
    }

    private fun detectDeviceRamMb(context: Context?, lowRamMode: Boolean): Int {
        if (lowRamMode) return 512
        if (context == null) return 1024
        return currentAppMemoryMb(context).coerceAtLeast(512)
    }

    private fun stepSpatialFocusFallback(dirKey: S40Key, isLongPress: Boolean, repeatTicks: Int): BrowserCommandResult {
        val mult = if (isLongPress) (repeatTicks + 1).coerceIn(2, 6) else 1
        val step = if (isLongPress) 96 + repeatTicks.coerceIn(1, 8) * 44 else 96
        if (isLongPress && (dirKey == S40Key.DPAD_UP || dirKey == S40Key.NUM_2 || dirKey == S40Key.DPAD_DOWN || dirKey == S40Key.NUM_8)) {
            val dy = if (dirKey == S40Key.DPAD_UP || dirKey == S40Key.NUM_2) -step else step
            return BrowserCommandResult(BrowserCommandType.SCROLL_BY, scrollDy = dy, repeatMultiplier = mult)
        }

        val cur = _focusHighlight.value
        val curNode = focusCandidates.firstOrNull { it.nodeId == cur.nodeId } ?: focusCandidates.firstOrNull()
        if (curNode != null && focusCandidates.size > 1) {
            val cx = curNode.normX + curNode.normW * 0.5f
            val cy = curNode.normY + curNode.normH * 0.5f
            var best: BrowserFocusCandidate? = null
            var bestScore = Float.MAX_VALUE
            for (cand in focusCandidates) {
                if (cand.nodeId == curNode.nodeId) continue
                val tx = cand.normX + cand.normW * 0.5f
                val ty = cand.normY + cand.normH * 0.5f
                val dx = tx - cx
                val dy = ty - cy
                val (valid, primary, ortho) = when (dirKey) {
                    S40Key.DPAD_UP, S40Key.NUM_2 -> Triple(dy < -0.012f, -dy, kotlin.math.abs(dx))
                    S40Key.DPAD_DOWN, S40Key.NUM_8 -> Triple(dy > 0.012f, dy, kotlin.math.abs(dx))
                    S40Key.DPAD_LEFT, S40Key.NUM_4 -> Triple(dx < -0.012f || (kotlin.math.abs(dy) < 0.045f && dx < -0.004f), -dx, kotlin.math.abs(dy))
                    S40Key.DPAD_RIGHT, S40Key.NUM_6 -> Triple(dx > 0.012f || (kotlin.math.abs(dy) < 0.045f && dx > 0.004f), dx, kotlin.math.abs(dy))
                    else -> Triple(false, 0f, 0f)
                }
                if (valid) {
                    val score = primary + ortho * 2.2f
                    if (score < bestScore) {
                        bestScore = score
                        best = cand
                    }
                }
            }
            if (best != null) {
                val hintDy = when {
                    (dirKey == S40Key.DPAD_DOWN || dirKey == S40Key.NUM_8) && best.normY > 0.84f -> 72
                    (dirKey == S40Key.DPAD_UP || dirKey == S40Key.NUM_2) && best.normY < 0.14f -> -72
                    else -> 0
                }
                val hintDx = when {
                    (dirKey == S40Key.DPAD_RIGHT || dirKey == S40Key.NUM_6) && best.normX > 0.88f -> 64
                    (dirKey == S40Key.DPAD_LEFT || dirKey == S40Key.NUM_4) && best.normX < 0.12f -> -64
                    else -> 0
                }
                return BrowserCommandResult(
                    type = BrowserCommandType.FOCUS_NEXT,
                    scrollDx = hintDx,
                    scrollDy = hintDy,
                    targetNodeId = best.nodeId,
                    repeatMultiplier = mult
                )
            }
        }

        return when (dirKey) {
            S40Key.DPAD_UP, S40Key.NUM_2 -> BrowserCommandResult(BrowserCommandType.SCROLL_BY, scrollDy = -step, repeatMultiplier = mult)
            S40Key.DPAD_DOWN, S40Key.NUM_8 -> BrowserCommandResult(BrowserCommandType.SCROLL_BY, scrollDy = step, repeatMultiplier = mult)
            S40Key.DPAD_LEFT, S40Key.NUM_4 -> BrowserCommandResult(BrowserCommandType.SCROLL_BY, scrollDx = -step, repeatMultiplier = mult)
            else -> BrowserCommandResult(BrowserCommandType.SCROLL_BY, scrollDx = step, repeatMultiplier = mult)
        }
    }

    private fun fallbackKeyCommand(key: S40Key, isLongPress: Boolean, repeatTicks: Int): BrowserCommandResult {
        return when (key) {
            S40Key.SOFT_LEFT -> BrowserCommandResult(BrowserCommandType.OPEN_OPTIONS)
            S40Key.SOFT_RIGHT -> BrowserCommandResult(BrowserCommandType.GO_BACK)
            S40Key.SELECT, S40Key.NUM_5 -> BrowserCommandResult(
                BrowserCommandType.ACTIVATE_FOCUSED,
                targetNodeId = _focusHighlight.value.nodeId
            )
            S40Key.NUM_0 -> BrowserCommandResult(BrowserCommandType.OPEN_URL_BAR)
            S40Key.NUM_1 -> BrowserCommandResult(BrowserCommandType.OPEN_HOME)
            S40Key.NUM_3 -> BrowserCommandResult(BrowserCommandType.OPEN_BOOKMARKS)
            S40Key.NUM_7 -> BrowserCommandResult(BrowserCommandType.SCROLL_TOP)
            S40Key.NUM_9 -> BrowserCommandResult(BrowserCommandType.SCROLL_BOTTOM)
            S40Key.STAR -> BrowserCommandResult(BrowserCommandType.ZOOM_OUT)
            S40Key.HASH -> BrowserCommandResult(BrowserCommandType.ZOOM_IN)
            S40Key.DPAD_UP, S40Key.NUM_2,
            S40Key.DPAD_DOWN, S40Key.NUM_8,
            S40Key.DPAD_LEFT, S40Key.NUM_4,
            S40Key.DPAD_RIGHT, S40Key.NUM_6 -> stepSpatialFocusFallback(key, isLongPress, repeatTicks)
            else -> BrowserCommandResult(BrowserCommandType.NONE)
        }
    }

    private fun mapHalKey(key: S40Key): Int = when (key) {
        S40Key.DPAD_UP -> 1
        S40Key.DPAD_DOWN -> 2
        S40Key.DPAD_LEFT -> 3
        S40Key.DPAD_RIGHT -> 4
        S40Key.SELECT -> 5
        S40Key.SOFT_LEFT -> 6
        S40Key.SOFT_RIGHT -> 7
        S40Key.CALL -> 8
        S40Key.END_POWER -> 9
        S40Key.NUM_0 -> 10
        S40Key.NUM_1 -> 11
        S40Key.NUM_2 -> 12
        S40Key.NUM_3 -> 13
        S40Key.NUM_4 -> 14
        S40Key.NUM_5 -> 15
        S40Key.NUM_6 -> 16
        S40Key.NUM_7 -> 17
        S40Key.NUM_8 -> 18
        S40Key.NUM_9 -> 19
        S40Key.STAR -> 20
        S40Key.HASH -> 21
    }
}
