package com.example.nativeos

import android.graphics.Bitmap
import com.example.model.S40Key
import com.example.sdk.AdaptiveViewport
import com.example.sdk.NokiaScaleMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Kotlin <-> C++ JNI Integration Layer.
 * Delegates OS viewport math, HAL key queue, torch/haptic HAL, and native framebuffer rendering to
 * libnokia_os.so (C++20 NokiaOsCore + C17 HAL), with identical JVM fallback for Robolectric unit tests.
 */
object NokiaNativeBridge {

    private var nativeLoaded: Boolean = false

    init {
        nativeLoaded = try {
            System.loadLibrary("nokia_os")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    private val _viewportState = MutableStateFlow(AdaptiveViewport())
    val viewportState: StateFlow<AdaptiveViewport> = _viewportState.asStateFlow()

    val isNativeActive: Boolean get() = nativeLoaded

    private external fun nativeInit(physW: Int, physH: Int, dpi: Int): IntArray
    private external fun nativeSetPhysicalDisplay(physW: Int, physH: Int, dpi: Int): IntArray
    private external fun nativeResolveViewport(targetW: Int, targetH: Int, scaleMode: Int): IntArray
    private external fun nativePushKey(keyCode: Int, pressed: Boolean)
    private external fun nativePollKey(): IntArray?
    private external fun nativeRenderBitmap(bitmap: Bitmap, targetW: Int, targetH: Int, scaleMode: Int, tick: Int): Boolean
    private external fun nativeGetTelemetry(): String
    private external fun nativeBeginBoot(requestedMode: Int): Int
    private external fun nativeMarkBootHealthy()
    private external fun nativeRecordCrashMarker()
    private external fun nativeShutdownCleanly()
    private external fun nativeBootFailureCount(): Int
    private external fun nativeSetTorch(enabled: Boolean)
    private external fun nativeIsTorchOn(): Boolean
    private external fun nativeToggleTorch(): Boolean
    private external fun nativeHandleStandbyKey(keyCode: Int, isLongPress: Boolean): Boolean
    private external fun nativeMailComposeGmailUrl(to: String, subject: String, body: String): String
    private external fun nativeMailIsTrustedGmailUrl(url: String): Boolean
    private external fun nativeMailIsGoogleSignInUrl(url: String): Boolean
    private external fun nativeMailIsGmailComposeUrl(url: String): Boolean
    private external fun nativeMailHasGoogleCookie(rawCookieHeader: String): Boolean
    private external fun nativeVibrate(durationMs: Int)
    private external fun nativeClipboardCopy(text: String, isSensitive: Boolean): Int
    private external fun nativeClipboardRead(): String
    private external fun nativeClipboardClear()
    private external fun nativeCountGraphemes(text: String): Int
    private external fun nativeUpdateA11yConfig(
        highContrastFocus: Boolean,
        highContrastSelection: Boolean,
        pointerSpeed: Float,
        textScale: Float,
        longPressMs: Int,
        keyRepeatMs: Int,
        announcements: Boolean,
        ttsEnabled: Boolean
    )
    private external fun nativeCameraAvailable(): Boolean
    private external fun nativeCameraOpen(frontLens: Boolean, isVideo: Boolean): Boolean
    private external fun nativeCameraClose()
    private external fun nativeCameraSwitchLens(frontLens: Boolean): Boolean
    private external fun nativeCameraSetZoom(zoomRatio: Float): Float
    private external fun nativeCameraAdjustZoom(delta: Float): Float
    private external fun nativeCameraCapturePhoto(outPath: String): Boolean
    private external fun nativeCameraStartRecording(outPath: String): Boolean
    private external fun nativeCameraStopRecording(): Boolean
    private external fun nativeCameraCycleFilter(): Int
    private external fun nativeCameraCycleQuality(): Int
    private external fun nativeCameraCycleSize(): Int
    private external fun nativeCameraCycleWhiteBalance(): Int
    private external fun nativeCameraCycleTimer(): Int
    private external fun nativeCameraToggleNightMode(): Boolean
    private external fun nativeCameraSetGrid(enabled: Boolean)
    private external fun nativeCameraToggleGrid(): Boolean
    private external fun nativeCameraToggleSounds(): Boolean
    private external fun nativeCameraSetFlash(enabled: Boolean)
    private external fun nativeCameraHandleKey(keyCode: Int): Int
    private external fun nativeCameraGetState(): IntArray

    private external fun nativeFsSetRoot(storageId: Int, rootPath: String, mounted: Boolean)
    private external fun nativeFsSanitizeName(rawName: String): String
    private external fun nativeFsNormalizeRelPath(relPath: String): String
    private external fun nativeFsIsBuiltInFolder(relPath: String): Boolean
    private external fun nativeFsCreateFolder(storageId: Int, parentRelPath: String, folderName: String): String
    private external fun nativeFsRenameEntry(storageId: Int, relPath: String, newName: String): String
    private external fun nativeFsCopyEntry(
        srcStorageId: Int,
        srcRelPath: String,
        dstStorageId: Int,
        dstParentRelPath: String,
        preferredName: String
    ): String
    private external fun nativeFsMoveEntry(
        srcStorageId: Int,
        srcRelPath: String,
        dstStorageId: Int,
        dstParentRelPath: String
    ): String
    private external fun nativeFsDeleteEntry(storageId: Int, relPath: String): Boolean
    private external fun nativeFsWriteTextFile(storageId: Int, parentRelPath: String, fileName: String, content: String): String
    private external fun nativeFsSetClipboard(op: Int, storageId: Int, relPath: String, displayName: String, isDirectory: Boolean)
    private external fun nativeFsClearClipboard()
    private external fun nativeFsGetClipboard(): Array<String>
    private external fun nativeFsPasteClipboard(dstStorageId: Int, dstParentRelPath: String): String
    private external fun nativeFsValidateJarSize(sizeBytes: Long): Int
    private external fun nativeFsValidateJarFile(absPath: String): Int

    private external fun nativeTelNormalizeNumber(rawNumber: String): String
    private external fun nativeTelIsEmergency(rawNumber: String): Boolean
    private external fun nativeTelIsInternational(rawNumber: String): Boolean
    private external fun nativeTelEvaluateCall(
        rawNumber: String,
        flightMode: Boolean,
        simStateId: Int,
        pukBlocked: Boolean,
        barOutgoing: Boolean,
        barInternational: Boolean,
        fixedDialling: Boolean,
        inContacts: Boolean
    ): Int
    private external fun nativeTelParseMmi(rawCode: String): Array<String>
    private external fun nativeTelIsGsm7(text: String): Boolean
    private external fun nativeTelSmsSegments(text: String): IntArray
    private external fun nativeTelEstimateMmsKb(subject: String, body: String, attachmentKb: Int): Int
    private external fun nativeTelBuildVCard(name: String, phone: String, phone2: String, email: String): String

    private external fun nativePermSupportsOneTime(permId: Int): Boolean
    private external fun nativePermNextDecision(decisionId: Int): Int
    private external fun nativePermMapToken(rawToken: String): Int
    private external fun nativePermDeclaredFromManifest(rawManifest: String): IntArray
    private external fun nativePermSetSessionGrant(appId: String, permId: Int, granted: Boolean)
    private external fun nativePermHasSessionGrant(appId: String, permId: Int): Boolean
    private external fun nativePermClearSessionForApp(appId: String)
    private external fun nativePermClearAllSessions()

    private external fun nativeJvmParseClass(classBytes: ByteArray): ByteArray?
    private external fun nativeJvmCountArgs(descriptor: String): Int
    private external fun nativeJvmArgTypes(descriptor: String): Array<String>
    private external fun nativeJvmReturnType(descriptor: String): String
    private external fun nativeJvmKeyToGameAction(keyCode: Int): Int
    private external fun nativeJvmGameActionToKey(action: Int): Int
    private external fun nativeJvmKeyName(keyCode: Int): String
    private external fun nativeJvmHostSuperClass(internalName: String): String
    private external fun nativeJvmVmCreate(hostCallback: Any): Long
    private external fun nativeJvmVmDestroy(handle: Long)
    private external fun nativeJvmVmResetStepBudget(handle: Long)
    private external fun nativeJvmVmSetMaxSteps(handle: Long, maxSteps: Int)
    private external fun nativeJvmVmTotalSteps(handle: Long): Long
    private external fun nativeJvmVmNewInstance(handle: Long, className: String): Long
    private external fun nativeJvmVmInvokeVirtual(
        handle: Long,
        objId: Long,
        owner: String,
        name: String,
        desc: String,
        argsPacket: ByteArray?
    ): ByteArray?
    private external fun nativeJvmVmInvokeSpecial(
        handle: Long,
        objId: Long,
        owner: String,
        name: String,
        desc: String,
        argsPacket: ByteArray?
    ): ByteArray?
    private external fun nativeJvmVmInvokeStatic(
        handle: Long,
        owner: String,
        name: String,
        desc: String,
        argsPacket: ByteArray?
    ): ByteArray?

    private external fun nativeRadioIsValidStreamUrl(url: String, requireHttps: Boolean): Boolean
    private external fun nativeRadioBuildApiSearchUrl(host: String, countryCode: String, query: String, limit: Int): String
    private external fun nativeRadioSetStations(
        ids: Array<String>,
        names: Array<String>,
        countries: Array<String>,
        codecs: Array<String>,
        urls: Array<String>,
        bitrates: IntArray
    )
    private external fun nativeRadioStationCount(): Int
    private external fun nativeRadioCurrentIndex(): Int
    private external fun nativeRadioSelectStation(index: Int): Int
    private external fun nativeRadioStepStation(delta: Int): Int
    private external fun nativeRadioSetPlayState(stateId: Int)
    private external fun nativeRadioPlayState(): Int
    private external fun nativeRadioSetLastError(error: String)
    private external fun nativeRadioSetLoudspeaker(enabled: Boolean)
    private external fun nativeRadioIsLoudspeaker(): Boolean

    private external fun nativeCalcEvaluateBinary(a: Double, b: Double, op: String): Double
    private external fun nativeCalcEvaluateUnary(value: Double, fn: String): Double
    private external fun nativeCalcEvaluatePercent(prev: Double, hasPrev: Boolean, prevOp: String, current: Double): Double
    private external fun nativeCalcFormatNumber(value: Double): String

    private external fun nativeThemeResolveId(rawId: String): String
    private external fun nativeThemeMatchingWallpaper(rawThemeId: String): String
    private external fun nativeThemeIsStandbyScrimLight(rawFontColor: String): Boolean
    private external fun nativeThemePaletteColors(rawThemeId: String): LongArray
    private external fun nativeThemeSetActive(rawThemeId: String)
    private external fun nativeThemeActiveId(): String
    private external fun nativeThemeSetActiveWallpaper(rawWallpaperId: String)
    private external fun nativeThemeActiveWallpaperId(): String

    private external fun nativeProfileDefaults(rawId: String): Array<String>

    private external fun nativeInputNextMode(mode: Int): Int
    private external fun nativeInputDefaultModeForType(inputType: Int): Int
    private external fun nativeInputIsNumericOnlyType(inputType: Int): Boolean
    private external fun nativeInputIsPasswordType(inputType: Int): Boolean
    private external fun nativeInputAllowsModeSwitch(inputType: Int): Boolean
    private external fun nativeInputTypeFromHtmlType(htmlType: String): Int
    private external fun nativeInputFormatDateDigits(rawDigits: String): String
    private external fun nativeInputFormatTimeDigits(rawDigits: String): String
    private external fun nativeInputBadgeFor(mode: Int, langCode: String): String
    private external fun nativeInputT9Candidates(digits: String): Array<String>
    private external fun nativeInputCharForMultiTap(keyChar: Char, tapCount: Int, mode: Int, langCode: String): String

    private external fun nativeConnSyncState(
        bluetoothOn: Boolean,
        bluetoothVisible: Boolean,
        bluetoothName: String,
        wifiEnabled: Boolean,
        wifiConnected: Boolean,
        hotspotOn: Boolean,
        hotspotSsid: String,
        hotspotSecurity: String,
        mobileDataEnabled: Boolean,
        flightMode: Boolean,
        usbMode: String,
        locationEnabled: Boolean
    )
    private external fun nativeConnStatusSummary(): String
    private external fun nativeConnCanEnableRadio(radioKind: Int, flightMode: Boolean): Int
    private external fun nativeConnCanEnableHotspot(
        flightMode: Boolean,
        ssid: String,
        password: String,
        security: String
    ): Int
    private external fun nativeConnIsValidHotspotPassword(password: String, security: String): Boolean
    private external fun nativeConnCycleHotspotSecurity(current: String): String
    private external fun nativeConnNormalizeUsbMode(rawMode: String): String

    private var jvmPhysW: Int = 512
    private var jvmPhysH: Int = 640
    private var jvmDpi: Int = 240
    private var jvmBootFailureCount: Int = 0
    private var jvmTorchOn: Boolean = false
    private var jvmCameraState: NokiaCameraOsState = NokiaCameraOsState()
    private var jvmPhoneRootPath: String = ""
    private var jvmSdRootPath: String = ""
    private var jvmFileClipboard: FileClipboardState = FileClipboardState()
    private val jvmPermSessionAllowed = mutableSetOf<Pair<String, Int>>()
    private var jvmRadioStations: List<RadioStation> = emptyList()
    private var jvmRadioIndex: Int = 0
    private var jvmRadioPlayState: Int = 0
    private var jvmRadioError: String = ""
    private var jvmRadioLoudspeaker: Boolean = true
    private var jvmActiveThemeId: String = "nokia_blue"
    private var jvmActiveWallpaperId: String = "nokia_blue"
    private var jvmConnSummary: String = "OFF"

    fun beginBoot(requestedMode: Int): Int {
        return if (nativeLoaded) nativeBeginBoot(requestedMode) else requestedMode
    }

    fun markBootHealthy() {
        jvmBootFailureCount = 0
        if (nativeLoaded) nativeMarkBootHealthy()
    }

    fun recordCrashMarker() {
        jvmBootFailureCount += 1
        if (nativeLoaded) nativeRecordCrashMarker()
    }

    fun shutdownCleanly() {
        jvmBootFailureCount = 0
        if (nativeLoaded) nativeShutdownCleanly()
    }

    fun bootFailureCount(): Int {
        return if (nativeLoaded) nativeBootFailureCount() else jvmBootFailureCount
    }

    fun setTorch(enabled: Boolean) {
        jvmTorchOn = enabled
        if (nativeLoaded) nativeSetTorch(enabled)
    }

    fun isTorchOn(): Boolean {
        return if (nativeLoaded) nativeIsTorchOn() else jvmTorchOn
    }

    fun toggleTorch(): Boolean {
        val next = if (nativeLoaded) {
            nativeToggleTorch().also { jvmTorchOn = it }
        } else {
            jvmTorchOn = !jvmTorchOn
            jvmTorchOn
        }
        return next
    }

    fun handleStandbyKey(key: S40Key, isLongPress: Boolean): Boolean {
        val code = mapKeyCode(key)
        return if (nativeLoaded) {
            val handled = if (code != 0) nativeHandleStandbyKey(code, isLongPress) else false
            if (handled) {
                jvmTorchOn = nativeIsTorchOn()
            }
            handled
        } else {
            if (key == S40Key.DPAD_UP && isLongPress) {
                jvmTorchOn = !jvmTorchOn
                true
            } else {
                false
            }
        }
    }

    const val GMAIL_INBOX_URL: String = "https://mail.google.com/"
    const val GOOGLE_ACCOUNT_URL: String = "https://accounts.google.com/"
    private const val GMAIL_COMPOSE_BASE_URL: String = "https://mail.google.com/mail/?view=cm&fs=1"

    fun composeGmailUrl(
        to: String = "",
        subject: String = "",
        body: String = ""
    ): String {
        if (nativeLoaded) {
            return nativeMailComposeGmailUrl(to, subject, body)
        }
        val sb = StringBuilder(GMAIL_COMPOSE_BASE_URL)
        if (to.isNotBlank()) {
            sb.append("&to=").append(percentEncodeUtf8(to.trim()))
        }
        if (subject.isNotBlank()) {
            sb.append("&su=").append(percentEncodeUtf8(subject.trim()))
        }
        if (body.isNotBlank()) {
            sb.append("&body=").append(percentEncodeUtf8(body))
        }
        return sb.toString()
    }

    fun isTrustedGmailUrl(url: String): Boolean {
        if (nativeLoaded) {
            return nativeMailIsTrustedGmailUrl(url)
        }
        val host = extractHttpsHost(url) ?: return false
        return TRUSTED_GMAIL_DOMAINS.any { domain -> hostMatchesDomain(host, domain) }
    }

    fun isGoogleSignInUrl(url: String): Boolean {
        if (nativeLoaded) {
            return nativeMailIsGoogleSignInUrl(url)
        }
        val host = extractHttpsHost(url) ?: return false
        return hostMatchesDomain(host, "accounts.google.com") ||
            hostMatchesDomain(host, "accounts.youtube.com") ||
            hostMatchesDomain(host, "gds.google.com")
    }

    fun isGmailComposeUrl(url: String): Boolean {
        if (nativeLoaded) {
            return nativeMailIsGmailComposeUrl(url)
        }
        val host = extractHttpsHost(url) ?: return false
        val lower = url.lowercase()
        return hostMatchesDomain(host, "mail.google.com") &&
            (lower.contains("view=cm") || lower.contains("#compose") || lower.contains("compose="))
    }

    fun hasGoogleSessionCookie(rawCookieHeader: String?): Boolean {
        val raw = rawCookieHeader?.trim().orEmpty()
        if (raw.isEmpty()) return false
        if (nativeLoaded) {
            return nativeMailHasGoogleCookie(raw)
        }
        val parts = raw.split(';')
        return parts.any { segment ->
            val token = segment.trim()
            GOOGLE_SESSION_COOKIE_KEYS.any { key ->
                token.startsWith(key) && token.length > key.length
            }
        }
    }

    private fun percentEncodeUtf8(raw: String): String {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%7E", "~")
    }

    private fun extractHttpsHost(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        return runCatching { URI(trimmed).host?.lowercase()?.takeIf { it.isNotBlank() } }.getOrNull()
    }

    private fun hostMatchesDomain(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    private val TRUSTED_GMAIL_DOMAINS = listOf(
        "mail.google.com",
        "accounts.google.com",
        "accounts.youtube.com",
        "myaccount.google.com",
        "gds.google.com",
        "ssl.gstatic.com",
        "www.google.com",
        "workspace.google.com",
        "support.google.com"
    )

    private val GOOGLE_SESSION_COOKIE_KEYS = listOf(
        "SID=",
        "HSID=",
        "SSID=",
        "APISID=",
        "SAPISID=",
        "__Secure-1PSID=",
        "__Secure-3PSID="
    )

    fun vibrate(durationMs: Int) {
        if (nativeLoaded && durationMs > 0) nativeVibrate(durationMs)
    }

    fun nativeCopyToCore(text: String, isSensitive: Boolean = false): Int {
        return if (nativeLoaded) nativeClipboardCopy(text, isSensitive) else 0
    }

    fun nativeReadFromCore(): String {
        return if (nativeLoaded) nativeClipboardRead() else ""
    }

    fun nativeClearCoreClipboard() {
        if (nativeLoaded) nativeClipboardClear()
    }

    fun nativeGraphemeCount(text: String): Int {
        return if (nativeLoaded) {
            nativeCountGraphemes(text)
        } else {
            com.example.texteditor.NokiaTextEditor.countGraphemes(text)
        }
    }

    fun syncAccessibilityConfig(cfg: com.example.accessibility.AccessibilityConfig) {
        if (nativeLoaded) {
            nativeUpdateA11yConfig(
                highContrastFocus = cfg.highContrastFocus,
                highContrastSelection = cfg.selectionHighlightHighContrast,
                pointerSpeed = cfg.pointerSpeed,
                textScale = cfg.textScale,
                longPressMs = cfg.longPressMs.toInt(),
                keyRepeatMs = cfg.keyRepeatMs.toInt(),
                announcements = cfg.announcementsEnabled,
                ttsEnabled = cfg.ttsEnabled
            )
        }
    }

    enum class CameraKeyAction(val id: Int) {
        NONE(0),
        ZOOM_CHANGED(1),
        LENS_SWITCHED(2),
        NIGHT_MODE_TOGGLED(3),
        FILTER_CHANGED(4),
        GRID_TOGGLED(5),
        TRIGGER_SHUTTER(6),
        TRIGGER_VIDEO_TOGGLE(7);

        companion object {
            fun fromId(id: Int): CameraKeyAction = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class NokiaCameraOsState(
        val isOpen: Boolean = false,
        val isVideo: Boolean = false,
        val frontLens: Boolean = false,
        val recording: Boolean = false,
        val zoomRatio: Float = 1.0f,
        val filterIndex: Int = 0,
        val qualityIndex: Int = 0,
        val sizeIndex: Int = 0,
        val whiteBalanceIndex: Int = 0,
        val timerSec: Int = 0,
        val nightMode: Boolean = false,
        val gridEnabled: Boolean = false,
        val soundsEnabled: Boolean = true,
        val flashEnabled: Boolean = false,
        val photosCaptured: Int = 0,
        val videosRecorded: Int = 0
    ) {
        val filterName: String
            get() = CAMERA_FILTERS.getOrElse(filterIndex) { "Normal" }
        val qualityName: String
            get() = CAMERA_QUALITIES.getOrElse(qualityIndex) { "High" }
        val sizeName: String
            get() = CAMERA_SIZES.getOrElse(sizeIndex) { "VGA 640×480" }
        val whiteBalanceName: String
            get() = CAMERA_WHITE_BALANCES.getOrElse(whiteBalanceIndex) { "Auto" }
    }

    private val CAMERA_FILTERS = listOf("Normal", "Greyscale", "Sepia", "Negative")
    private val CAMERA_QUALITIES = listOf("High", "Normal", "Basic")
    private val CAMERA_SIZES = listOf("VGA 640×480", "QVGA 320×240", "QQVGA 160×120")
    private val CAMERA_WHITE_BALANCES = listOf("Auto", "Daylight", "Tungsten", "Fluorescent")

    fun cameraAvailable(): Boolean = if (nativeLoaded) nativeCameraAvailable() else true

    fun cameraOpen(frontLens: Boolean, isVideo: Boolean): Boolean {
        return if (nativeLoaded) {
            nativeCameraOpen(frontLens, isVideo)
        } else {
            jvmCameraState = jvmCameraState.copy(
                isOpen = true,
                frontLens = frontLens,
                isVideo = isVideo,
                recording = false
            )
            true
        }
    }

    fun cameraClose() {
        if (nativeLoaded) {
            nativeCameraClose()
        } else {
            jvmCameraState = jvmCameraState.copy(isOpen = false, recording = false)
        }
    }

    fun cameraSwitchLens(frontLens: Boolean): Boolean {
        return if (nativeLoaded) {
            nativeCameraSwitchLens(frontLens)
        } else {
            jvmCameraState = jvmCameraState.copy(frontLens = frontLens)
            true
        }
    }

    fun cameraSetZoom(zoomRatio: Float): Float {
        return if (nativeLoaded) {
            nativeCameraSetZoom(zoomRatio)
        } else {
            val z = ((zoomRatio.coerceIn(1.0f, 4.0f) * 10f).roundToInt() / 10f)
            jvmCameraState = jvmCameraState.copy(zoomRatio = z)
            z
        }
    }

    fun cameraAdjustZoom(delta: Float): Float {
        return if (nativeLoaded) {
            nativeCameraAdjustZoom(delta)
        } else {
            cameraSetZoom(jvmCameraState.zoomRatio + delta)
        }
    }

    fun cameraCapturePhoto(outPath: String): Boolean {
        return if (nativeLoaded) {
            nativeCameraCapturePhoto(outPath)
        } else {
            if (!jvmCameraState.isOpen || outPath.isBlank()) return false
            jvmCameraState = jvmCameraState.copy(photosCaptured = jvmCameraState.photosCaptured + 1)
            true
        }
    }

    fun cameraStartRecording(outPath: String): Boolean {
        return if (nativeLoaded) {
            nativeCameraStartRecording(outPath)
        } else {
            if (!jvmCameraState.isOpen || outPath.isBlank()) return false
            jvmCameraState = jvmCameraState.copy(isVideo = true, recording = true)
            true
        }
    }

    fun cameraStopRecording(): Boolean {
        return if (nativeLoaded) {
            nativeCameraStopRecording()
        } else {
            val wasRec = jvmCameraState.recording
            jvmCameraState = jvmCameraState.copy(
                recording = false,
                videosRecorded = if (wasRec) jvmCameraState.videosRecorded + 1 else jvmCameraState.videosRecorded
            )
            true
        }
    }

    fun cameraCycleFilter(): String {
        val idx = if (nativeLoaded) {
            nativeCameraCycleFilter()
        } else {
            val next = (jvmCameraState.filterIndex + 1) % CAMERA_FILTERS.size
            jvmCameraState = jvmCameraState.copy(filterIndex = next)
            next
        }
        return CAMERA_FILTERS.getOrElse(idx) { "Normal" }
    }

    fun cameraCycleQuality(): String {
        val idx = if (nativeLoaded) {
            nativeCameraCycleQuality()
        } else {
            val next = (jvmCameraState.qualityIndex + 1) % CAMERA_QUALITIES.size
            jvmCameraState = jvmCameraState.copy(qualityIndex = next)
            next
        }
        return CAMERA_QUALITIES.getOrElse(idx) { "High" }
    }

    fun cameraCycleSize(): String {
        val idx = if (nativeLoaded) {
            nativeCameraCycleSize()
        } else {
            val next = (jvmCameraState.sizeIndex + 1) % CAMERA_SIZES.size
            jvmCameraState = jvmCameraState.copy(sizeIndex = next)
            next
        }
        return CAMERA_SIZES.getOrElse(idx) { "VGA 640×480" }
    }

    fun cameraCycleWhiteBalance(): String {
        val idx = if (nativeLoaded) {
            nativeCameraCycleWhiteBalance()
        } else {
            val next = (jvmCameraState.whiteBalanceIndex + 1) % CAMERA_WHITE_BALANCES.size
            jvmCameraState = jvmCameraState.copy(whiteBalanceIndex = next)
            next
        }
        return CAMERA_WHITE_BALANCES.getOrElse(idx) { "Auto" }
    }

    fun cameraCycleTimer(): Int {
        return if (nativeLoaded) {
            nativeCameraCycleTimer()
        } else {
            val next = when (jvmCameraState.timerSec) {
                0 -> 3
                3 -> 5
                5 -> 10
                else -> 0
            }
            jvmCameraState = jvmCameraState.copy(timerSec = next)
            next
        }
    }

    fun cameraToggleNightMode(): Boolean {
        return if (nativeLoaded) {
            nativeCameraToggleNightMode()
        } else {
            val next = !jvmCameraState.nightMode
            jvmCameraState = jvmCameraState.copy(nightMode = next)
            next
        }
    }

    fun cameraSetGrid(enabled: Boolean) {
        if (nativeLoaded) {
            nativeCameraSetGrid(enabled)
        } else {
            jvmCameraState = jvmCameraState.copy(gridEnabled = enabled)
        }
    }

    fun cameraToggleGrid(): Boolean {
        return if (nativeLoaded) {
            nativeCameraToggleGrid()
        } else {
            val next = !jvmCameraState.gridEnabled
            jvmCameraState = jvmCameraState.copy(gridEnabled = next)
            next
        }
    }

    fun cameraToggleSounds(): Boolean {
        return if (nativeLoaded) {
            nativeCameraToggleSounds()
        } else {
            val next = !jvmCameraState.soundsEnabled
            jvmCameraState = jvmCameraState.copy(soundsEnabled = next)
            next
        }
    }

    fun cameraSetFlash(enabled: Boolean) {
        if (nativeLoaded) {
            nativeCameraSetFlash(enabled)
        } else {
            jvmCameraState = jvmCameraState.copy(flashEnabled = enabled)
        }
    }

    fun cameraHandleKey(key: S40Key): CameraKeyAction {
        val code = mapKeyCode(key)
        if (code == 0) return CameraKeyAction.NONE
        if (nativeLoaded) {
            return CameraKeyAction.fromId(nativeCameraHandleKey(code))
        }
        return when (key) {
            S40Key.DPAD_UP, S40Key.HASH -> {
                cameraAdjustZoom(+0.5f)
                CameraKeyAction.ZOOM_CHANGED
            }
            S40Key.DPAD_DOWN, S40Key.STAR -> {
                cameraAdjustZoom(-0.5f)
                CameraKeyAction.ZOOM_CHANGED
            }
            S40Key.NUM_0 -> {
                cameraSwitchLens(!jvmCameraState.frontLens)
                CameraKeyAction.LENS_SWITCHED
            }
            S40Key.NUM_1 -> {
                cameraToggleNightMode()
                CameraKeyAction.NIGHT_MODE_TOGGLED
            }
            S40Key.NUM_2 -> {
                cameraCycleFilter()
                CameraKeyAction.FILTER_CHANGED
            }
            S40Key.NUM_3 -> {
                if (!jvmCameraState.isVideo) {
                    cameraToggleGrid()
                    CameraKeyAction.GRID_TOGGLED
                } else {
                    CameraKeyAction.NONE
                }
            }
            S40Key.SELECT -> {
                if (jvmCameraState.isVideo) CameraKeyAction.TRIGGER_VIDEO_TOGGLE
                else CameraKeyAction.TRIGGER_SHUTTER
            }
            else -> CameraKeyAction.NONE
        }
    }

    fun cameraState(): NokiaCameraOsState {
        if (!nativeLoaded) return jvmCameraState
        val arr = nativeCameraGetState()
        if (arr.size < 16) return NokiaCameraOsState()
        return NokiaCameraOsState(
            isOpen = arr[0] != 0,
            isVideo = arr[1] != 0,
            frontLens = arr[2] != 0,
            recording = arr[3] != 0,
            zoomRatio = arr[4] / 1000.0f,
            filterIndex = arr[5].coerceIn(0, CAMERA_FILTERS.lastIndex),
            qualityIndex = arr[6].coerceIn(0, CAMERA_QUALITIES.lastIndex),
            sizeIndex = arr[7].coerceIn(0, CAMERA_SIZES.lastIndex),
            whiteBalanceIndex = arr[8].coerceIn(0, CAMERA_WHITE_BALANCES.lastIndex),
            timerSec = arr[9].coerceAtLeast(0),
            nightMode = arr[10] != 0,
            gridEnabled = arr[11] != 0,
            soundsEnabled = arr[12] != 0,
            flashEnabled = arr[13] != 0,
            photosCaptured = arr[14].coerceAtLeast(0),
            videosRecorded = arr[15].coerceAtLeast(0)
        )
    }

    // ==================== Nokia S40 OS File Manager Service ====================

    enum class FileClipboardOp(val id: Int) {
        NONE(0),
        COPY(1),
        MOVE(2);

        companion object {
            fun fromId(id: Int): FileClipboardOp = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class FileClipboardState(
        val op: FileClipboardOp = FileClipboardOp.NONE,
        val storage: String = "Phone",
        val relPath: String = "",
        val displayName: String = "",
        val isDirectory: Boolean = false
    ) {
        val hasItem: Boolean get() = op != FileClipboardOp.NONE && relPath.isNotBlank()
    }

    private val BUILT_IN_ROOT_FOLDERS = setOf("Images", "Videos", "Music", "Recordings", "Apps", "Others")

    private fun storageToId(storage: String): Int = if (storage == "MemoryCard") 1 else 0

    fun fsSetStorageRoot(storage: String, rootPath: String, mounted: Boolean) {
        if (storage == "MemoryCard") {
            jvmSdRootPath = if (mounted) rootPath else ""
        } else {
            jvmPhoneRootPath = if (mounted) rootPath else ""
        }
        if (nativeLoaded) {
            nativeFsSetRoot(storageToId(storage), rootPath, mounted)
        } else if (mounted && rootPath.isNotBlank()) {
            val root = File(rootPath)
            if (!root.exists()) root.mkdirs()
            BUILT_IN_ROOT_FOLDERS.forEach { name ->
                val sub = File(root, name)
                if (!sub.exists()) sub.mkdirs()
            }
        }
    }

    fun fsSanitizeName(rawName: String): String {
        if (nativeLoaded) return nativeFsSanitizeName(rawName)
        return rawName
            .replace("..", "")
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "")
            .trim()
            .trim('.')
    }

    fun fsNormalizeRelPath(rawRelPath: String): String {
        if (nativeLoaded) return nativeFsNormalizeRelPath(rawRelPath)
        val segs = rawRelPath.replace('\\', '/').split('/')
        val clean = mutableListOf<String>()
        for (raw in segs) {
            val s = raw.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "").trim()
            if (s.isEmpty() || s == "." || s == "..") continue
            clean.add(s)
        }
        return clean.joinToString("/")
    }

    fun fsIsBuiltInFolder(relPath: String): Boolean {
        if (nativeLoaded) return nativeFsIsBuiltInFolder(relPath)
        val norm = fsNormalizeRelPath(relPath)
        return norm.isNotEmpty() && !norm.contains('/') && norm in BUILT_IN_ROOT_FOLDERS
    }

    fun fsCreateFolder(storage: String, parentRelPath: String, folderName: String): String? {
        if (nativeLoaded) {
            return nativeFsCreateFolder(storageToId(storage), parentRelPath, folderName).takeIf { it.isNotBlank() }
        }
        val root = jvmRootFor(storage) ?: return null
        val cleanName = fsSanitizeName(folderName)
        if (cleanName.isBlank()) return null
        val normParent = fsNormalizeRelPath(parentRelPath)
        val parentDir = if (normParent.isEmpty()) root else File(root, normParent)
        if (!parentDir.exists()) parentDir.mkdirs()
        val target = File(parentDir, cleanName)
        if (target.exists()) {
            return if (target.isDirectory) joinRel(normParent, cleanName) else null
        }
        return if (target.mkdirs()) joinRel(normParent, cleanName) else null
    }

    fun fsRenameEntry(storage: String, relPath: String, newName: String): String? {
        if (nativeLoaded) {
            return nativeFsRenameEntry(storageToId(storage), relPath, newName).takeIf { it.isNotBlank() }
        }
        val root = jvmRootFor(storage) ?: return null
        val normSrc = fsNormalizeRelPath(relPath)
        if (normSrc.isEmpty() || fsIsBuiltInFolder(normSrc)) return null
        val cleanNew = fsSanitizeName(newName)
        if (cleanNew.isBlank()) return null
        val parentRel = if (normSrc.contains('/')) normSrc.substringBeforeLast('/') else ""
        val candidateRel = joinRel(parentRel, cleanNew)
        if (parentRel.isEmpty() && fsIsBuiltInFolder(candidateRel)) return null
        val src = File(root, normSrc)
        val dst = File(root, candidateRel)
        if (!src.exists()) return null
        if (src.absolutePath == dst.absolutePath) return normSrc
        if (dst.exists()) return null
        return if (src.renameTo(dst)) candidateRel else null
    }

    fun fsCopyEntry(
        srcStorage: String,
        srcRelPath: String,
        dstStorage: String,
        dstParentRelPath: String,
        preferredName: String = ""
    ): String? {
        if (nativeLoaded) {
            return nativeFsCopyEntry(
                storageToId(srcStorage),
                srcRelPath,
                storageToId(dstStorage),
                dstParentRelPath,
                preferredName
            ).takeIf { it.isNotBlank() }
        }
        val srcRoot = jvmRootFor(srcStorage) ?: return null
        val dstRoot = jvmRootFor(dstStorage) ?: return null
        val normSrc = fsNormalizeRelPath(srcRelPath)
        val normDstParent = fsNormalizeRelPath(dstParentRelPath)
        if (normSrc.isEmpty()) return null
        val src = File(srcRoot, normSrc)
        if (!src.exists()) return null
        if (src.isDirectory && srcStorage == dstStorage && isSubPathOrEqual(normDstParent, normSrc)) return null
        val dstParent = if (normDstParent.isEmpty()) dstRoot else File(dstRoot, normDstParent)
        if (!dstParent.exists()) dstParent.mkdirs()
        val baseName = if (preferredName.isBlank()) src.name else fsSanitizeName(preferredName).ifBlank { src.name }
        val finalName = jvmUniqueDestName(dstParent, baseName)
        val dst = File(dstParent, finalName)
        val ok = runCatching {
            if (src.isDirectory) src.copyRecursively(dst, overwrite = false)
            else {
                src.copyTo(dst, overwrite = false)
                true
            }
        }.getOrDefault(false)
        return if (ok) joinRel(normDstParent, finalName) else null
    }

    fun fsMoveEntry(
        srcStorage: String,
        srcRelPath: String,
        dstStorage: String,
        dstParentRelPath: String
    ): String? {
        if (nativeLoaded) {
            return nativeFsMoveEntry(
                storageToId(srcStorage),
                srcRelPath,
                storageToId(dstStorage),
                dstParentRelPath
            ).takeIf { it.isNotBlank() }
        }
        val srcRoot = jvmRootFor(srcStorage) ?: return null
        val dstRoot = jvmRootFor(dstStorage) ?: return null
        val normSrc = fsNormalizeRelPath(srcRelPath)
        val normDstParent = fsNormalizeRelPath(dstParentRelPath)
        if (normSrc.isEmpty() || fsIsBuiltInFolder(normSrc)) return null
        if (srcStorage == dstStorage && isSubPathOrEqual(normDstParent, normSrc)) return null
        val curParent = if (normSrc.contains('/')) normSrc.substringBeforeLast('/') else ""
        if (srcStorage == dstStorage && curParent == normDstParent) return normSrc
        val src = File(srcRoot, normSrc)
        if (!src.exists()) return null
        val dstParent = if (normDstParent.isEmpty()) dstRoot else File(dstRoot, normDstParent)
        if (!dstParent.exists()) dstParent.mkdirs()
        val finalName = jvmUniqueDestName(dstParent, src.name)
        val dst = File(dstParent, finalName)
        val renamed = runCatching { src.renameTo(dst) }.getOrDefault(false)
        if (renamed) return joinRel(normDstParent, finalName)
        val copied = runCatching {
            if (src.isDirectory) src.copyRecursively(dst, overwrite = false)
            else {
                src.copyTo(dst, overwrite = false)
                true
            }
        }.getOrDefault(false)
        if (!copied) return null
        val removed = if (src.isDirectory) src.deleteRecursively() else src.delete()
        if (!removed) return null
        return joinRel(normDstParent, finalName)
    }

    fun fsDeleteEntry(storage: String, relPath: String): Boolean {
        if (nativeLoaded) return nativeFsDeleteEntry(storageToId(storage), relPath)
        val root = jvmRootFor(storage) ?: return false
        val norm = fsNormalizeRelPath(relPath)
        if (norm.isEmpty() || fsIsBuiltInFolder(norm)) return false
        val target = File(root, norm)
        if (!target.exists()) return true
        return if (target.isDirectory) target.deleteRecursively() else target.delete()
    }

    fun fsWriteTextFile(storage: String, parentRelPath: String, fileName: String, content: String): String? {
        if (nativeLoaded) {
            return nativeFsWriteTextFile(storageToId(storage), parentRelPath, fileName, content).takeIf { it.isNotBlank() }
        }
        val root = jvmRootFor(storage) ?: return null
        val normParent = fsNormalizeRelPath(parentRelPath)
        val parentDir = if (normParent.isEmpty()) root else File(root, normParent)
        if (!parentDir.exists()) parentDir.mkdirs()
        val finalName = jvmUniqueDestName(parentDir, fsSanitizeName(fileName).ifBlank { "note.txt" })
        val dst = File(parentDir, finalName)
        return runCatching {
            dst.writeText(content)
            joinRel(normParent, finalName)
        }.getOrNull()
    }

    fun fsSetClipboard(op: FileClipboardOp, storage: String, relPath: String, displayName: String, isDirectory: Boolean) {
        val norm = fsNormalizeRelPath(relPath)
        if (op == FileClipboardOp.NONE || norm.isEmpty() || (op == FileClipboardOp.MOVE && fsIsBuiltInFolder(norm))) {
            fsClearClipboard()
            return
        }
        jvmFileClipboard = FileClipboardState(
            op = op,
            storage = if (storage == "MemoryCard") "MemoryCard" else "Phone",
            relPath = norm,
            displayName = displayName.ifBlank { norm.substringAfterLast('/') },
            isDirectory = isDirectory
        )
        if (nativeLoaded) {
            nativeFsSetClipboard(op.id, storageToId(storage), norm, jvmFileClipboard.displayName, isDirectory)
        }
    }

    fun fsClearClipboard() {
        jvmFileClipboard = FileClipboardState()
        if (nativeLoaded) nativeFsClearClipboard()
    }

    fun fsClipboard(): FileClipboardState {
        if (!nativeLoaded) return jvmFileClipboard
        val arr = nativeFsGetClipboard()
        if (arr.size < 5) return FileClipboardState()
        val opId = arr[0].toIntOrNull() ?: 0
        return FileClipboardState(
            op = FileClipboardOp.fromId(opId),
            storage = arr[1].ifBlank { "Phone" },
            relPath = arr[2],
            displayName = arr[3],
            isDirectory = arr[4] == "1"
        )
    }

    fun fsPasteClipboard(dstStorage: String, dstParentRelPath: String): String? {
        if (nativeLoaded) {
            return nativeFsPasteClipboard(storageToId(dstStorage), dstParentRelPath).takeIf { it.isNotBlank() }
        }
        val clip = jvmFileClipboard
        if (!clip.hasItem) return null
        return if (clip.op == FileClipboardOp.MOVE) {
            fsMoveEntry(clip.storage, clip.relPath, dstStorage, dstParentRelPath)?.also {
                jvmFileClipboard = FileClipboardState()
            }
        } else {
            fsCopyEntry(clip.storage, clip.relPath, dstStorage, dstParentRelPath, "")
        }
    }

    const val MAX_JAR_FILE_BYTES = 32L * 1024L * 1024L

    enum class JarValidationStatus(val id: Int) {
        OK(0),
        MISSING_OR_EMPTY(1),
        TOO_LARGE(2),
        NOT_A_JAR(3);

        companion object {
            fun fromId(id: Int): JarValidationStatus = entries.firstOrNull { it.id == id } ?: MISSING_OR_EMPTY
        }
    }

    fun fsValidateJarSize(sizeBytes: Long): JarValidationStatus {
        if (nativeLoaded) return JarValidationStatus.fromId(nativeFsValidateJarSize(sizeBytes))
        return when {
            sizeBytes <= 0L -> JarValidationStatus.MISSING_OR_EMPTY
            sizeBytes > MAX_JAR_FILE_BYTES -> JarValidationStatus.TOO_LARGE
            else -> JarValidationStatus.OK
        }
    }

    fun fsValidateJarFile(absPath: String): JarValidationStatus {
        val clean = absPath.removePrefix("file://")
        if (nativeLoaded) return JarValidationStatus.fromId(nativeFsValidateJarFile(clean))
        if (clean.isBlank()) return JarValidationStatus.MISSING_OR_EMPTY
        val f = File(clean)
        if (!f.exists() || !f.isFile) return JarValidationStatus.MISSING_OR_EMPTY
        if (!f.name.endsWith(".jar", ignoreCase = true)) return JarValidationStatus.NOT_A_JAR
        return fsValidateJarSize(f.length())
    }

    // ==================== Nokia S40 OS Telephony, SIM, MMI/USSD & SMS/MMS ====================

    const val MMS_MAX_SIZE_KB = 300

    enum class SimStateId(val id: Int) {
        READY(0),
        ABSENT(1),
        PIN_LOCKED(2),
        PUK_LOCKED(3),
        UNKNOWN(4)
    }

    enum class CallAuthResult(val id: Int) {
        ALLOW(0),
        ALLOW_EMERGENCY(1),
        ERR_EMPTY(2),
        ERR_MMI_COMMAND(3),
        ERR_FLIGHT_MODE(4),
        ERR_PUK_LOCKED(5),
        ERR_PIN_LOCKED(6),
        ERR_NO_SIM(7),
        ERR_BARRED_OUTGOING(8),
        ERR_BARRED_INTERNATIONAL(9),
        ERR_FIXED_DIALLING(10);

        companion object {
            fun fromId(id: Int): CallAuthResult = entries.firstOrNull { it.id == id } ?: ERR_EMPTY
        }
    }

    enum class MmiCommandType(val id: Int) {
        NONE(0),
        SHOW_IMEI(1),
        QUERY_DIVERT_ALL(2),
        CANCEL_DIVERT_ALL(3),
        CANCEL_ALL_DIVERTS(4),
        QUERY_CALL_BARRING(5),
        UNBLOCK_PIN_PUK(6),
        CHANGE_PIN(7),
        ACTIVATE_DIVERT_ALL(8),
        USSD_CODE(9);

        companion object {
            fun fromId(id: Int): MmiCommandType = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class ParsedMmi(
        val type: MmiCommandType = MmiCommandType.NONE,
        val arg1: String = "",
        val arg2: String = "",
        val arg3: String = ""
    )

    data class SmsMetrics(
        val parts: Int,
        val remainingInPart: Int,
        val totalChars: Int,
        val unitCount: Int,
        val singlePartLimit: Int,
        val multiPartLimit: Int,
        val isUnicode: Boolean
    )

    private val GSM_BASIC_CHARS: Set<Char> = buildSet {
        for (c in ' '..'~') {
            if (c !in setOf('^', '{', '}', '\\', '[', '~', ']', '|', '`')) add(c)
        }
        add('\n')
        add('\r')
        addAll(
            listOf(
                '@', '£', '$', '¥', 'è', 'é', 'ù', 'ì', 'ò', 'Ç', 'Ø', 'ø',
                'Å', 'å', 'Δ', '_', 'Φ', 'Γ', 'Λ', 'Ω', 'Π', 'Ψ', 'Σ', 'Θ',
                'Ξ', 'Æ', 'æ', 'ß', 'É', 'Ä', 'Ö', 'Ñ', 'Ü', '§', '¿', 'ä',
                'ö', 'ñ', 'ü', 'à', '¡'
            )
        )
    }

    private val GSM_EXT_CHARS = setOf('^', '{', '}', '\\', '[', '~', ']', '|', '€')
    private val EMERGENCY_NUMBERS = setOf("112", "911", "100", "101", "102", "108", "999")

    fun telNormalizeNumber(raw: String): String {
        if (nativeLoaded) return nativeTelNormalizeNumber(raw)
        return raw.filterNot { it.isWhitespace() }
    }

    fun telIsEmergency(raw: String): Boolean {
        if (nativeLoaded) return nativeTelIsEmergency(raw)
        return telNormalizeNumber(raw) in EMERGENCY_NUMBERS
    }

    fun telIsInternational(raw: String): Boolean {
        if (nativeLoaded) return nativeTelIsInternational(raw)
        val n = telNormalizeNumber(raw)
        return n.startsWith("+") || n.startsWith("00")
    }

    fun telEvaluateCall(
        rawNumber: String,
        flightMode: Boolean,
        simState: SimStateId,
        pukBlocked: Boolean,
        barOutgoing: Boolean,
        barInternational: Boolean,
        fixedDialling: Boolean,
        inContacts: Boolean
    ): CallAuthResult {
        if (nativeLoaded) {
            return CallAuthResult.fromId(
                nativeTelEvaluateCall(
                    rawNumber,
                    flightMode,
                    simState.id,
                    pukBlocked,
                    barOutgoing,
                    barInternational,
                    fixedDialling,
                    inContacts
                )
            )
        }
        val clean = telNormalizeNumber(rawNumber)
        if (clean.isEmpty()) return CallAuthResult.ERR_EMPTY
        if ((clean.startsWith("*") || clean.startsWith("#")) && telParseMmi(clean).type != MmiCommandType.NONE) {
            return CallAuthResult.ERR_MMI_COMMAND
        }
        if (flightMode) return CallAuthResult.ERR_FLIGHT_MODE
        val emergency = clean in EMERGENCY_NUMBERS
        if (pukBlocked || simState == SimStateId.PUK_LOCKED) {
            return if (emergency) CallAuthResult.ALLOW_EMERGENCY else CallAuthResult.ERR_PUK_LOCKED
        }
        if (simState != SimStateId.READY) {
            if (emergency) return CallAuthResult.ALLOW_EMERGENCY
            return if (simState == SimStateId.PIN_LOCKED) CallAuthResult.ERR_PIN_LOCKED else CallAuthResult.ERR_NO_SIM
        }
        if (!emergency && barOutgoing) return CallAuthResult.ERR_BARRED_OUTGOING
        if (!emergency && barInternational && (clean.startsWith("+") || clean.startsWith("00"))) {
            return CallAuthResult.ERR_BARRED_INTERNATIONAL
        }
        if (!emergency && fixedDialling && !inContacts) return CallAuthResult.ERR_FIXED_DIALLING
        return if (emergency) CallAuthResult.ALLOW_EMERGENCY else CallAuthResult.ALLOW
    }

    fun telParseMmi(raw: String): ParsedMmi {
        if (nativeLoaded) {
            val arr = nativeTelParseMmi(raw)
            if (arr.size >= 4) {
                return ParsedMmi(
                    type = MmiCommandType.fromId(arr[0].toIntOrNull() ?: 0),
                    arg1 = arr[1],
                    arg2 = arr[2],
                    arg3 = arr[3]
                )
            }
            return ParsedMmi()
        }
        val code = raw.filterNot { it.isWhitespace() }
        return when {
            code == "*#06#" -> ParsedMmi(MmiCommandType.SHOW_IMEI)
            code == "*#21#" -> ParsedMmi(MmiCommandType.QUERY_DIVERT_ALL)
            code == "##21#" -> ParsedMmi(MmiCommandType.CANCEL_DIVERT_ALL)
            code == "##002#" -> ParsedMmi(MmiCommandType.CANCEL_ALL_DIVERTS)
            code == "*#33#" -> ParsedMmi(MmiCommandType.QUERY_CALL_BARRING)
            code.startsWith("**05*") && code.endsWith("#") -> {
                val parts = code.removePrefix("**05*").removeSuffix("#").split("*")
                if (parts.size == 3) ParsedMmi(MmiCommandType.UNBLOCK_PIN_PUK, parts[0], parts[1], parts[2])
                else ParsedMmi()
            }
            code.startsWith("**04*") && code.endsWith("#") -> {
                val parts = code.removePrefix("**04*").removeSuffix("#").split("*")
                if (parts.size == 3) ParsedMmi(MmiCommandType.CHANGE_PIN, parts[0], parts[1], parts[2])
                else ParsedMmi()
            }
            code.startsWith("**21*") && code.endsWith("#") -> {
                val target = code.removePrefix("**21*").removeSuffix("#").filterNot { it.isWhitespace() }
                if (target.isNotEmpty()) ParsedMmi(MmiCommandType.ACTIVATE_DIVERT_ALL, target) else ParsedMmi()
            }
            (code.startsWith("*") || code.startsWith("#")) && code.endsWith("#") && code.length in 3..24 ->
                ParsedMmi(MmiCommandType.USSD_CODE, code)
            else -> ParsedMmi()
        }
    }

    fun telIsGsm7(text: String): Boolean {
        if (nativeLoaded) return nativeTelIsGsm7(text)
        return text.all { it in GSM_BASIC_CHARS || it in GSM_EXT_CHARS }
    }

    fun telSmsSegments(text: String): SmsMetrics {
        if (nativeLoaded) {
            val arr = nativeTelSmsSegments(text)
            if (arr.size >= 7) {
                return SmsMetrics(
                    parts = arr[0],
                    remainingInPart = arr[1],
                    totalChars = arr[2],
                    unitCount = arr[3],
                    singlePartLimit = arr[4],
                    multiPartLimit = arr[5],
                    isUnicode = arr[6] != 0
                )
            }
        }
        val isGsm = text.all { it in GSM_BASIC_CHARS || it in GSM_EXT_CHARS }
        val singleLimit = if (isGsm) 160 else 70
        val multiLimit = if (isGsm) 153 else 67
        val unitCount = if (isGsm) {
            var count = 0
            for (c in text) count += if (c in GSM_EXT_CHARS) 2 else 1
            count
        } else {
            text.length
        }
        return when {
            unitCount == 0 -> SmsMetrics(1, singleLimit, 0, 0, singleLimit, multiLimit, !isGsm)
            unitCount <= singleLimit -> SmsMetrics(1, singleLimit - unitCount, text.length, unitCount, singleLimit, multiLimit, !isGsm)
            else -> {
                val parts = ((unitCount - 1) / multiLimit) + 1
                SmsMetrics(parts, (parts * multiLimit) - unitCount, text.length, unitCount, singleLimit, multiLimit, !isGsm)
            }
        }
    }

    fun telEstimateMmsKb(subject: String, body: String, attachmentKb: Int): Int {
        if (nativeLoaded) return nativeTelEstimateMmsKb(subject, body, attachmentKb)
        val textBytes = subject.toByteArray(Charsets.UTF_8).size + body.toByteArray(Charsets.UTF_8).size
        val textKb = if (textBytes == 0) 0 else ((textBytes + 512 + 1023) / 1024).coerceAtLeast(1)
        return textKb + attachmentKb.coerceAtLeast(0)
    }

    fun telBuildVCard(name: String, phone: String, phone2: String, email: String): String {
        if (nativeLoaded) return nativeTelBuildVCard(name, phone, phone2, email)
        return buildString {
            appendLine("BEGIN:VCARD")
            appendLine("VERSION:2.1")
            appendLine("FN:$name")
            appendLine("TEL;CELL:$phone")
            if (phone2.isNotEmpty()) appendLine("TEL;WORK:$phone2")
            if (email.isNotEmpty()) appendLine("EMAIL:$email")
            append("END:VCARD")
        }
    }

    // ==================== Nokia S40 OS Sandbox Permission Engine ====================

    fun permSupportsOneTime(permId: Int): Boolean {
        if (nativeLoaded) return nativePermSupportsOneTime(permId)
        return permId == 2 || permId == 3 || permId == 4 // CAMERA, MICROPHONE, LOCATION
    }

    fun permNextDecision(decisionId: Int): Int {
        if (nativeLoaded) return nativePermNextDecision(decisionId)
        return when (decisionId) {
            0 -> 2 // ASK_EVERY_TIME -> WHILE_USING
            2 -> 3 // WHILE_USING -> DONT_ALLOW
            else -> 0 // DONT_ALLOW / ONLY_THIS_TIME -> ASK_EVERY_TIME
        }
    }

    fun permMapToken(rawToken: String): Int {
        if (nativeLoaded) return nativePermMapToken(rawToken)
        val t = rawToken.trim().lowercase(java.util.Locale.US)
        if (t.isEmpty()) return -1
        return when {
            t.contains("http") || t.contains("https") || t.contains("socket") ||
                t.contains("ssl") || t.contains("datagram") ||
                t.contains("internet") || t.contains("network") -> 0
            t.contains("connector.file") || t.contains("file.read") ||
                t.contains("file.write") || t.contains("file_access") ||
                t.contains("fileconnection") || t.contains("filesystemregistry") -> 1
            t.contains("videocontrol") || t.contains("getsnapshot") ||
                t.contains("capture://video") || t.contains("capture://image") || t.contains("camera") -> 2
            t.contains("recordcontrol") || t.contains("capture://audio") ||
                t.contains("microphone") || t.contains("audio_record") -> 3
            t.contains("location") || t.contains("lbs") -> 4
            t.contains("calllog") || t.contains("call_log") ||
                t.contains("call.history") || t.contains("callhistory") -> 6
            t.contains("pim.event") || t.contains("pim.todo") || t.contains("calendar") -> 9
            t.contains("pim.contact") || t.contains("contacts") -> 5
            t.contains("sms") || t.contains("mms") || t.contains("messaging") -> 8
            t.contains("telephony") || t.contains("phone") || t.contains("dial") ||
                t == "call" || t.endsWith(".call") -> 7
            t.contains("bluetooth") || t.contains("btspp") || t.contains("btl2cap") -> 10
            t.contains("sensor") || t.contains("accelerometer") || t.contains("gyro") -> 11
            t.contains("vibrat") -> 12
            t.contains("pushregistry") || t.contains("notification") -> 13
            t.contains("media") || t.contains("player") -> 14
            t.contains("rms") || t.contains("app_storage") || t.contains("recordstore") -> 15
            else -> -1
        }
    }

    fun permDeclaredFromManifest(rawManifest: String): IntArray {
        if (nativeLoaded) return nativePermDeclaredFromManifest(rawManifest)
        if (rawManifest.isBlank()) return IntArray(0)
        val unfolded = rawManifest.replace("\r\n ", "").replace("\n ", "")
        val mapped = linkedSetOf<Int>()
        unfolded.lines().forEach { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) return@forEach
            val key = line.substring(0, idx).trim()
            if (
                key.equals("MIDlet-Permissions", ignoreCase = true) ||
                key.equals("MIDlet-Permissions-Opt", ignoreCase = true)
            ) {
                val value = line.substring(idx + 1).trim()
                if (value.isNotEmpty()) {
                    value.split(',').forEach { part ->
                        val id = permMapToken(part)
                        if (id >= 0) mapped.add(id)
                    }
                }
            }
        }
        return mapped.toIntArray()
    }

    fun permSetSessionGrant(appId: String, permId: Int, granted: Boolean) {
        if (appId.isBlank() || permId < 0) return
        if (nativeLoaded) {
            nativePermSetSessionGrant(appId, permId, granted)
        } else {
            val key = appId to permId
            synchronized(jvmPermSessionAllowed) {
                if (granted) jvmPermSessionAllowed.add(key) else jvmPermSessionAllowed.remove(key)
            }
        }
    }

    fun permHasSessionGrant(appId: String, permId: Int): Boolean {
        if (appId.isBlank() || permId < 0) return false
        return if (nativeLoaded) {
            nativePermHasSessionGrant(appId, permId)
        } else {
            synchronized(jvmPermSessionAllowed) { (appId to permId) in jvmPermSessionAllowed }
        }
    }

    fun permClearSessionForApp(appId: String) {
        if (nativeLoaded) {
            nativePermClearSessionForApp(appId)
        } else {
            synchronized(jvmPermSessionAllowed) { jvmPermSessionAllowed.removeAll { it.first == appId } }
        }
    }

    fun permClearAllSessions() {
        if (nativeLoaded) {
            nativePermClearAllSessions()
        } else {
            synchronized(jvmPermSessionAllowed) { jvmPermSessionAllowed.clear() }
        }
    }

    private fun jvmRootFor(storage: String): File? {
        val path = if (storage == "MemoryCard") jvmSdRootPath else jvmPhoneRootPath
        if (path.isBlank()) return null
        return File(path).also { if (!it.exists()) it.mkdirs() }
    }

    private fun joinRel(parent: String, child: String): String =
        when {
            parent.isEmpty() -> child
            child.isEmpty() -> parent
            else -> "$parent/$child"
        }

    private fun isSubPathOrEqual(candidate: String, base: String): Boolean =
        base.isEmpty() || candidate == base || candidate.startsWith("$base/")

    private fun jvmUniqueDestName(dir: File, baseName: String): String {
        val safe = fsSanitizeName(baseName).ifBlank { "item" }
        if (!File(dir, safe).exists()) return safe
        val dot = safe.lastIndexOf('.')
        val stem = if (dot > 0) safe.substring(0, dot) else safe
        val ext = if (dot > 0) safe.substring(dot) else ""
        var i = 1
        while (File(dir, "${stem}_$i$ext").exists()) i++
        return "${stem}_$i$ext"
    }

    // ==================== CLDC 1.1 / MIDP 2.0 JVM Core ====================

    private val JVM_HOST_SUPER_MAP = mapOf(
        "com/nokia/mid/ui/FullCanvas" to "javax/microedition/lcdui/Canvas",
        "javax/microedition/lcdui/game/GameCanvas" to "javax/microedition/lcdui/Canvas",
        "javax/microedition/lcdui/Canvas" to "javax/microedition/lcdui/Displayable",
        "javax/microedition/lcdui/Screen" to "javax/microedition/lcdui/Displayable",
        "javax/microedition/lcdui/Form" to "javax/microedition/lcdui/Screen",
        "javax/microedition/lcdui/List" to "javax/microedition/lcdui/Screen",
        "javax/microedition/lcdui/TextBox" to "javax/microedition/lcdui/Screen",
        "javax/microedition/lcdui/Alert" to "javax/microedition/lcdui/Screen",
        "javax/microedition/lcdui/StringItem" to "javax/microedition/lcdui/Item",
        "javax/microedition/lcdui/ImageItem" to "javax/microedition/lcdui/Item",
        "javax/microedition/lcdui/TextField" to "javax/microedition/lcdui/Item",
        "javax/microedition/lcdui/Gauge" to "javax/microedition/lcdui/Item",
        "java/lang/Exception" to "java/lang/Throwable",
        "java/lang/RuntimeException" to "java/lang/Exception",
        "java/lang/SecurityException" to "java/lang/RuntimeException",
        "java/lang/NullPointerException" to "java/lang/RuntimeException",
        "java/lang/ArrayIndexOutOfBoundsException" to "java/lang/RuntimeException",
        "java/lang/IllegalArgumentException" to "java/lang/RuntimeException",
        "java/lang/NumberFormatException" to "java/lang/IllegalArgumentException",
        "java/io/IOException" to "java/lang/Exception",
        "java/io/ByteArrayInputStream" to "java/io/InputStream",
        "java/io/DataInputStream" to "java/io/InputStream",
        "java/io/ByteArrayOutputStream" to "java/io/OutputStream",
        "java/io/DataOutputStream" to "java/io/OutputStream"
    )

    /**
     * Parses a `.class` file using pure C++20 NokiaJvmCore when libnokia_os.so is loaded.
     * Returns null when native library is unavailable (Robolectric host JVM fallback).
     * When native is active, byte[0] == 0 means success + 'NJCF' payload; byte[0] == 1 means UTF-8 error.
     */
    fun jvmParseClassNative(classBytes: ByteArray): ByteArray? {
        if (!nativeLoaded) return null
        return nativeJvmParseClass(classBytes)
    }

    fun jvmCountArgs(descriptor: String): Int {
        if (nativeLoaded) return nativeJvmCountArgs(descriptor)
        return jvmArgTypes(descriptor).size
    }

    fun jvmArgTypes(descriptor: String): List<String> {
        if (nativeLoaded) return nativeJvmArgTypes(descriptor).toList()
        if (descriptor.isEmpty() || descriptor[0] != '(') return emptyList()
        val result = mutableListOf<String>()
        var i = 1
        while (i < descriptor.length && descriptor[i] != ')') {
            val start = i
            when (descriptor[i]) {
                'L' -> {
                    val end = descriptor.indexOf(';', i)
                    if (end < 0) break
                    i = end + 1
                }
                '[' -> {
                    while (i < descriptor.length && descriptor[i] == '[') i++
                    if (i < descriptor.length && descriptor[i] == 'L') {
                        val end = descriptor.indexOf(';', i)
                        if (end < 0) break
                        i = end + 1
                    } else if (i < descriptor.length) {
                        i++
                    }
                }
                else -> i++
            }
            result.add(descriptor.substring(start, i))
        }
        return result
    }

    fun jvmReturnType(descriptor: String): String {
        if (nativeLoaded) return nativeJvmReturnType(descriptor)
        val idx = descriptor.indexOf(')')
        return if (idx >= 0 && idx + 1 < descriptor.length) descriptor.substring(idx + 1) else "V"
    }

    fun jvmKeyToGameAction(keyCode: Int): Int {
        if (nativeLoaded) return nativeJvmKeyToGameAction(keyCode)
        return when (keyCode) {
            -1, 50 -> 1
            -3, 52 -> 2
            -4, 54 -> 5
            -2, 56 -> 6
            -5, 53 -> 8
            49 -> 9
            51 -> 10
            55 -> 11
            57 -> 12
            else -> 0
        }
    }

    fun jvmGameActionToKey(action: Int): Int {
        if (nativeLoaded) return nativeJvmGameActionToKey(action)
        return when (action) {
            1 -> -1
            2 -> -3
            5 -> -4
            6 -> -2
            8 -> -5
            9 -> 49
            10 -> 51
            11 -> 55
            12 -> 57
            else -> 0
        }
    }

    fun jvmKeyName(keyCode: Int): String {
        if (nativeLoaded) return nativeJvmKeyName(keyCode)
        return when (keyCode) {
            -1 -> "UP"
            -2 -> "DOWN"
            -3 -> "LEFT"
            -4 -> "RIGHT"
            -5 -> "SELECT"
            -6 -> "SOFT1"
            -7 -> "SOFT2"
            42 -> "*"
            35 -> "#"
            in 48..57 -> (keyCode - 48).toString()
            else -> "KEY_$keyCode"
        }
    }

    fun jvmHostSuperClass(internalName: String): String {
        if (nativeLoaded) return nativeJvmHostSuperClass(internalName)
        return JVM_HOST_SUPER_MAP[internalName] ?: ""
    }

    fun jvmVmCreate(hostCallback: Any): Long =
        if (nativeLoaded) nativeJvmVmCreate(hostCallback) else 0L

    fun jvmVmDestroy(handle: Long) {
        if (nativeLoaded && handle != 0L) nativeJvmVmDestroy(handle)
    }

    fun jvmVmResetStepBudget(handle: Long) {
        if (nativeLoaded && handle != 0L) nativeJvmVmResetStepBudget(handle)
    }

    fun jvmVmSetMaxSteps(handle: Long, maxSteps: Int) {
        if (nativeLoaded && handle != 0L) nativeJvmVmSetMaxSteps(handle, maxSteps)
    }

    fun jvmVmTotalSteps(handle: Long): Long =
        if (nativeLoaded && handle != 0L) nativeJvmVmTotalSteps(handle) else 0L

    fun jvmVmNewInstance(handle: Long, className: String): Long =
        if (nativeLoaded && handle != 0L) nativeJvmVmNewInstance(handle, className) else 0L

    fun jvmVmInvokeVirtual(
        handle: Long,
        objId: Long,
        owner: String,
        name: String,
        desc: String,
        argsPacket: ByteArray?
    ): ByteArray? =
        if (nativeLoaded && handle != 0L) {
            nativeJvmVmInvokeVirtual(handle, objId, owner, name, desc, argsPacket)
        } else null

    fun jvmVmInvokeSpecial(
        handle: Long,
        objId: Long,
        owner: String,
        name: String,
        desc: String,
        argsPacket: ByteArray?
    ): ByteArray? =
        if (nativeLoaded && handle != 0L) {
            nativeJvmVmInvokeSpecial(handle, objId, owner, name, desc, argsPacket)
        } else null

    fun jvmVmInvokeStatic(
        handle: Long,
        owner: String,
        name: String,
        desc: String,
        argsPacket: ByteArray?
    ): ByteArray? =
        if (nativeLoaded && handle != 0L) {
            nativeJvmVmInvokeStatic(handle, owner, name, desc, argsPacket)
        } else null

    fun initialize(physW: Int = 512, physH: Int = 640, dpi: Int = 240): AdaptiveViewport {
        jvmPhysW = physW.coerceAtLeast(1)
        jvmPhysH = physH.coerceAtLeast(1)
        jvmDpi = dpi.coerceAtLeast(120)
        val vp = if (nativeLoaded) {
            unpackMetrics(nativeInit(jvmPhysW, jvmPhysH, jvmDpi))
        } else {
            computeJvmFallback(jvmPhysW, jvmPhysH, jvmDpi, 128, 160, NokiaScaleMode.ADAPTIVE)
        }
        _viewportState.value = vp
        return vp
    }

    fun updatePhysicalDisplay(physW: Int, physH: Int, dpi: Int): AdaptiveViewport {
        if (physW <= 0 || physH <= 0) return _viewportState.value
        jvmPhysW = physW
        jvmPhysH = physH
        jvmDpi = dpi.coerceAtLeast(120)
        val vp = if (nativeLoaded) {
            unpackMetrics(nativeSetPhysicalDisplay(physW, physH, jvmDpi))
        } else {
            val cur = _viewportState.value
            computeJvmFallback(physW, physH, jvmDpi, cur.logicalW, cur.logicalH, cur.mode)
        }
        _viewportState.value = vp
        return vp
    }

    fun resolveViewport(targetW: Int, targetH: Int, mode: NokiaScaleMode): AdaptiveViewport {
        val tw = targetW.coerceAtLeast(64)
        val th = targetH.coerceAtLeast(64)
        val vp = if (nativeLoaded) {
            unpackMetrics(nativeResolveViewport(tw, th, mode.nativeId))
        } else {
            computeJvmFallback(jvmPhysW, jvmPhysH, jvmDpi, tw, th, mode)
        }
        _viewportState.value = vp
        return vp
    }

    fun pushKey(key: S40Key, pressed: Boolean = true) {
        val code = mapKeyCode(key)
        if (nativeLoaded && code != 0) {
            nativePushKey(code, pressed)
        }
    }

    fun renderNativeFrame(
        bitmap: Bitmap,
        targetW: Int,
        targetH: Int,
        mode: NokiaScaleMode,
        tick: Int
    ): Boolean {
        if (!nativeLoaded) return false
        return nativeRenderBitmap(bitmap, targetW.coerceAtLeast(64), targetH.coerceAtLeast(64), mode.nativeId, tick)
    }

    fun getTelemetry(): String {
        return if (nativeLoaded) {
            nativeGetTelemetry()
        } else {
            val vp = _viewportState.value
            "NokiaOS Core JVM Fallback (C++/C ABI Ready) | Phys: ${vp.physicalW}x${vp.physicalH} @ ${vp.dpi}dpi | Logical: ${vp.logicalW}x${vp.logicalH} (${vp.scalePercent}%)"
        }
    }

    private fun mapKeyCode(key: S40Key): Int = when (key) {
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

    private fun unpackMetrics(arr: IntArray): AdaptiveViewport {
        if (arr.size < 11) return AdaptiveViewport()
        val mode = NokiaScaleMode.entries.firstOrNull { it.nativeId == arr[10] } ?: NokiaScaleMode.ADAPTIVE
        return AdaptiveViewport(
            physicalW = arr[0],
            physicalH = arr[1],
            logicalW = arr[2],
            logicalH = arr[3],
            vpX = arr[4],
            vpY = arr[5],
            vpW = arr[6],
            vpH = arr[7],
            scalePercent = arr[8],
            dpi = arr[9],
            mode = mode
        )
    }

    // Exact parity mirror of nokia_hal_compute_viewport() in nokia_hal_common.c for host JVM tests
    internal fun computeJvmFallback(
        physW: Int,
        physH: Int,
        dpi: Int,
        targetW: Int,
        targetH: Int,
        mode: NokiaScaleMode
    ): AdaptiveViewport {
        val pw = physW.coerceAtLeast(1)
        val ph = physH.coerceAtLeast(1)
        val tw = targetW.coerceAtLeast(1)
        val th = targetH.coerceAtLeast(1)
        val d = dpi.coerceAtLeast(120)

        if (mode == NokiaScaleMode.ADAPTIVE) {
            val density = (d / 160f).coerceAtLeast(1f)
            var lw = (pw / density).roundToInt()
            var lh = (ph / density).roundToInt()
            if (lw < tw) {
                val k = tw.toFloat() / max(1, lw).toFloat()
                lw = tw
                lh = (lh * k).roundToInt()
            }
            if (lh < th) {
                val k = th.toFloat() / max(1, lh).toFloat()
                lh = th
                lw = (lw * k).roundToInt()
            }
            return AdaptiveViewport(
                physicalW = pw,
                physicalH = ph,
                logicalW = lw,
                logicalH = lh,
                vpX = 0,
                vpY = 0,
                vpW = pw,
                vpH = ph,
                scalePercent = ((pw * 100f) / lw).roundToInt(),
                dpi = d,
                mode = mode
            )
        }

        if (mode == NokiaScaleMode.INTEGER) {
            val mult = min(pw / tw, ph / th)
            if (mult >= 1) {
                val vw = tw * mult
                val vh = th * mult
                return AdaptiveViewport(
                    physicalW = pw,
                    physicalH = ph,
                    logicalW = tw,
                    logicalH = th,
                    vpX = (pw - vw) / 2,
                    vpY = (ph - vh) / 2,
                    vpW = vw,
                    vpH = vh,
                    scalePercent = mult * 100,
                    dpi = d,
                    mode = mode
                )
            }
        }

        if (mode == NokiaScaleMode.STRETCH) {
            return AdaptiveViewport(
                physicalW = pw,
                physicalH = ph,
                logicalW = tw,
                logicalH = th,
                vpX = 0,
                vpY = 0,
                vpW = pw,
                vpH = ph,
                scalePercent = ((pw * 100f) / tw).roundToInt(),
                dpi = d,
                mode = mode
            )
        }

        val s = min(pw.toFloat() / tw.toFloat(), ph.toFloat() / th.toFloat())
        val vw = (tw * s).roundToInt().coerceIn(1, pw)
        val vh = (th * s).roundToInt().coerceIn(1, ph)
        return AdaptiveViewport(
            physicalW = pw,
            physicalH = ph,
            logicalW = tw,
            logicalH = th,
            vpX = (pw - vw) / 2,
            vpY = (ph - vh) / 2,
            vpW = vw,
            vpH = vh,
            scalePercent = (s * 100f).roundToInt(),
            dpi = d,
            mode = NokiaScaleMode.ASPECT_FIT
        )
    }

    data class RadioStation(
        val id: String,
        val name: String,
        val country: String,
        val codec: String,
        val streamUrl: String,
        val bitrateKbps: Int
    )

    const val RADIO_STATE_STOPPED = 0
    const val RADIO_STATE_BUFFERING = 1
    const val RADIO_STATE_PLAYING = 2
    const val RADIO_STATE_ERROR = 3

    fun radioIsValidStreamUrl(url: String, requireHttps: Boolean = true): Boolean {
        if (nativeLoaded) return nativeRadioIsValidStreamUrl(url, requireHttps)
        val trimmed = url.trim()
        if (trimmed.length < 10 || trimmed.length > 1024) return false
        if (trimmed.any { it.code <= 0x20 || it.code == 0x7F }) return false
        val isHttps = trimmed.startsWith("https://", ignoreCase = true)
        val isHttp = trimmed.startsWith("http://", ignoreCase = true)
        if (!isHttps && !(isHttp && !requireHttps)) return false
        val schemeEnd = if (isHttps) 8 else 7
        val pathPos = trimmed.indexOf('/', schemeEnd)
        val host = if (pathPos == -1) trimmed.substring(schemeEnd) else trimmed.substring(schemeEnd, pathPos)
        if (host.isEmpty() || host.startsWith(':') || host.startsWith('.')) return false
        return host.contains('.') || host == "localhost"
    }

    fun radioBuildApiSearchUrl(
        host: String = "https://de1.api.radio-browser.info",
        countryCode: String = "",
        query: String = "",
        limit: Int = 25
    ): String {
        if (nativeLoaded) return nativeRadioBuildApiSearchUrl(host, countryCode, query, limit)
        val base = host.trim().takeIf { it.startsWith("https://", ignoreCase = true) }
            ?.trimEnd('/') ?: "https://de1.api.radio-browser.info"
        val safeLimit = limit.coerceIn(5, 50)
        val sb = StringBuilder("$base/json/stations/search?hidebroken=true&is_https=true&order=clickcount&reverse=true&limit=$safeLimit")
        if (countryCode.isNotBlank()) sb.append("&countrycode=").append(percentEncodeUtf8(countryCode.trim()))
        if (query.isNotBlank()) sb.append("&name=").append(percentEncodeUtf8(query.trim()))
        return sb.toString()
    }

    fun radioSetStations(stations: List<RadioStation>) {
        val valid = stations.filter { radioIsValidStreamUrl(it.streamUrl, requireHttps = true) }
        val prevId = jvmRadioStations.getOrNull(jvmRadioIndex)?.id
        jvmRadioStations = valid
        jvmRadioIndex = when {
            valid.isEmpty() -> 0
            prevId != null && valid.indexOfFirst { it.id == prevId } >= 0 -> valid.indexOfFirst { it.id == prevId }
            else -> jvmRadioIndex.coerceIn(0, valid.lastIndex)
        }
        if (nativeLoaded) {
            nativeRadioSetStations(
                ids = valid.map { it.id }.toTypedArray(),
                names = valid.map { it.name }.toTypedArray(),
                countries = valid.map { it.country }.toTypedArray(),
                codecs = valid.map { it.codec }.toTypedArray(),
                urls = valid.map { it.streamUrl }.toTypedArray(),
                bitrates = valid.map { it.bitrateKbps }.toIntArray()
            )
        }
    }

    fun radioStationCount(): Int = if (nativeLoaded) nativeRadioStationCount() else jvmRadioStations.size

    fun radioCurrentIndex(): Int = if (nativeLoaded) nativeRadioCurrentIndex() else if (jvmRadioStations.isEmpty()) 0 else jvmRadioIndex

    fun radioSelectStation(index: Int): Int {
        jvmRadioIndex = if (jvmRadioStations.isEmpty()) 0 else index.coerceIn(0, jvmRadioStations.lastIndex)
        return if (nativeLoaded) nativeRadioSelectStation(index).also { jvmRadioIndex = it } else jvmRadioIndex
    }

    fun radioStepStation(delta: Int): Int {
        val count = jvmRadioStations.size
        jvmRadioIndex = if (count == 0) 0 else (((jvmRadioIndex + delta) % count) + count) % count
        return if (nativeLoaded) nativeRadioStepStation(delta).also { jvmRadioIndex = it } else jvmRadioIndex
    }

    fun radioSetPlayState(stateId: Int) {
        jvmRadioPlayState = stateId
        if (stateId != RADIO_STATE_ERROR) jvmRadioError = ""
        if (nativeLoaded) nativeRadioSetPlayState(stateId)
    }

    fun radioPlayState(): Int = if (nativeLoaded) nativeRadioPlayState() else jvmRadioPlayState

    fun radioSetLastError(error: String) {
        jvmRadioError = error.take(72)
        if (jvmRadioError.isNotEmpty()) jvmRadioPlayState = RADIO_STATE_ERROR
        if (nativeLoaded) nativeRadioSetLastError(error)
    }

    fun radioSetLoudspeaker(enabled: Boolean) {
        jvmRadioLoudspeaker = enabled
        if (nativeLoaded) nativeRadioSetLoudspeaker(enabled)
    }

    fun radioIsLoudspeaker(): Boolean = if (nativeLoaded) nativeRadioIsLoudspeaker() else jvmRadioLoudspeaker

    fun calcEvaluateBinary(a: Double, b: Double, op: String): Double {
        if (nativeLoaded) return nativeCalcEvaluateBinary(a, b, op)
        return when (op) {
            "+" -> a + b
            "-", "−" -> a - b
            "×", "*" -> a * b
            "÷", "/" -> if (b == 0.0) Double.NaN else a / b
            "^" -> Math.pow(a, b)
            else -> b
        }
    }

    fun calcEvaluateUnary(value: Double, fn: String): Double {
        if (nativeLoaded) return nativeCalcEvaluateUnary(value, fn)
        return when (fn) {
            "√" -> if (value < 0.0) Double.NaN else kotlin.math.sqrt(value)
            "x²" -> value * value
            "1/x" -> if (value == 0.0) Double.NaN else 1.0 / value
            "+/−", "+/-" -> if (value == 0.0) 0.0 else -value
            else -> value
        }
    }

    fun calcEvaluatePercent(prev: Double?, prevOp: String?, current: Double): Double {
        if (nativeLoaded) return nativeCalcEvaluatePercent(prev ?: 0.0, prev != null, prevOp.orEmpty(), current)
        return if (prev != null && (prevOp == "+" || prevOp == "-" || prevOp == "−")) {
            prev * (current / 100.0)
        } else {
            current / 100.0
        }
    }

    fun calcFormatNumber(value: Double): String {
        if (nativeLoaded) return nativeCalcFormatNumber(value)
        if (value.isNaN() || value.isInfinite()) return "Error"
        val clean = if (value == 0.0) 0.0 else value
        val abs = kotlin.math.abs(clean)
        if (abs != 0.0 && (abs >= 1e10 || abs < 1e-6)) {
            return String.format(java.util.Locale.US, "%.4e", clean)
        }
        if (clean % 1.0 == 0.0 && abs < 9.0e15) {
            return clean.toLong().toString()
        }
        val formatted = String.format(java.util.Locale.US, "%.8f", clean).trimEnd('0').trimEnd('.')
        return if (formatted == "-0") "0" else formatted
    }

    // ==================== Theme & Wallpaper OS Service ====================

    data class NativeThemePalette(
        val isDark: Boolean,
        val statusBarBg: Long,
        val headerBgTop: Long,
        val headerBgBottom: Long,
        val screenBg: Long,
        val textPrimary: Long,
        val textSecondary: Long,
        val highlightTop: Long,
        val highlightBottom: Long,
        val highlightText: Long,
        val dividerColor: Long,
        val softkeyBgTop: Long,
        val softkeyBgBottom: Long,
        val softkeyText: Long,
        val accent: Long,
        val standbyClockColor: Long
    )

    fun themeResolveId(rawId: String): String {
        if (nativeLoaded) return nativeThemeResolveId(rawId)
        val norm = rawId.trim().lowercase(java.util.Locale.US)
        return when (norm) {
            "xpress_red", "midnight_red", "midnight_slate" -> "xpress_red"
            "emerald_silk" -> "emerald_silk"
            "graphite_silver" -> "graphite_silver"
            "warm_amber", "sunset_amber" -> "warm_amber"
            else -> "nokia_blue"
        }
    }

    fun themeMatchingWallpaper(rawThemeId: String): String {
        if (nativeLoaded) return nativeThemeMatchingWallpaper(rawThemeId)
        return themeResolveId(rawThemeId)
    }

    fun themeIsStandbyScrimLight(rawFontColor: String): Boolean {
        if (nativeLoaded) return nativeThemeIsStandbyScrimLight(rawFontColor)
        return rawFontColor.trim().lowercase(java.util.Locale.US) == "black"
    }

    fun themePaletteForId(rawThemeId: String): NativeThemePalette {
        if (nativeLoaded) {
            val arr = nativeThemePaletteColors(rawThemeId)
            if (arr.size >= 16) {
                return NativeThemePalette(
                    isDark = arr[0] != 0L,
                    statusBarBg = arr[1],
                    headerBgTop = arr[2],
                    headerBgBottom = arr[3],
                    screenBg = arr[4],
                    textPrimary = arr[5],
                    textSecondary = arr[6],
                    highlightTop = arr[7],
                    highlightBottom = arr[8],
                    highlightText = arr[9],
                    dividerColor = arr[10],
                    softkeyBgTop = arr[11],
                    softkeyBgBottom = arr[12],
                    softkeyText = arr[13],
                    accent = arr[14],
                    standbyClockColor = arr[15]
                )
            }
        }
        return when (themeResolveId(rawThemeId)) {
            "xpress_red" -> NativeThemePalette(
                true, 0xFF140D11L, 0xFFD1263BL, 0xFF7D1121L, 0xFF121218L,
                0xFFF5F6F8L, 0xFFA7ABB5L, 0xFFEA3E52L, 0xFFA4192AL,
                0xFFFFFFFFL, 0xFF272733L, 0xFF2B161EL, 0xFF120B0EL,
                0xFFFFDCE0L, 0xFFE63946L, 0xFFFFFFFFL
            )
            "emerald_silk" -> NativeThemePalette(
                false, 0xFF073B33L, 0xFF189980L, 0xFF0B6052L, 0xFFF2FAF8L,
                0xFF0A2A24L, 0xFF426B62L, 0xFF21B097L, 0xFF0C7866L,
                0xFFFFFFFFL, 0xFFCDE5DFL, 0xFF127A67L, 0xFF084239L,
                0xFFFFFFFFL, 0xFF118872L, 0xFFFFFFFFL
            )
            "graphite_silver" -> NativeThemePalette(
                false, 0xFF181D24L, 0xFF4D5868L, 0xFF252D37L, 0xFFF2F4F7L,
                0xFF151C24L, 0xFF56606DL, 0xFF6B7889L, 0xFF3A4452L,
                0xFFFFFFFFL, 0xFFD3DAE3L, 0xFF39424FL, 0xFF1A2028L,
                0xFFFFFFFFL, 0xFF4B5665L, 0xFFFFFFFFL
            )
            "warm_amber" -> NativeThemePalette(
                false, 0xFF522D08L, 0xFFE68409L, 0xFF9C4E05L, 0xFFFFFBF4L,
                0xFF2B1805L, 0xFF75522FL, 0xFFF59E0BL, 0xFFB85609L,
                0xFFFFFFFFL, 0xFFEDE0CCL, 0xFFBD6708L, 0xFF693704L,
                0xFFFFFFFFL, 0xFFD97706L, 0xFFFFFFFFL
            )
            else -> NativeThemePalette(
                false, 0xFF082E66L, 0xFF1F7FE0L, 0xFF0C4899L, 0xFFF6F9FEL,
                0xFF0D1D34L, 0xFF526885L, 0xFF2F94FFL, 0xFF0D5DC4L,
                0xFFFFFFFFL, 0xFFDCE6F4L, 0xFF1668C4L, 0xFF093675L,
                0xFFFFFFFFL, 0xFF1472D4L, 0xFFFFFFFFL
            )
        }
    }

    fun themeSetActive(rawThemeId: String) {
        jvmActiveThemeId = themeResolveId(rawThemeId)
        if (nativeLoaded) nativeThemeSetActive(rawThemeId)
    }

    fun themeActiveId(): String = if (nativeLoaded) nativeThemeActiveId() else jvmActiveThemeId

    fun themeSetActiveWallpaper(rawWallpaperId: String) {
        jvmActiveWallpaperId = themeResolveId(rawWallpaperId)
        if (nativeLoaded) nativeThemeSetActiveWallpaper(rawWallpaperId)
    }

    fun themeActiveWallpaperId(): String = if (nativeLoaded) nativeThemeActiveWallpaperId() else jvmActiveWallpaperId

    // ==================== Sound Profile OS Service ====================

    data class NativeProfileDefaults(
        val ringtone: String,
        val ringingType: String,
        val ringVolume: Int,
        val vibratingAlert: Boolean,
        val messageTone: String,
        val keypadToneLevel: Int,
        val warningTones: Boolean
    )

    fun profileDefaultsFor(rawId: String): NativeProfileDefaults {
        if (nativeLoaded) {
            val arr = nativeProfileDefaults(rawId)
            if (arr.size >= 7) {
                return NativeProfileDefaults(
                    ringtone = arr[0],
                    ringingType = arr[1],
                    ringVolume = arr[2].toIntOrNull() ?: 3,
                    vibratingAlert = arr[3] == "1",
                    messageTone = arr[4],
                    keypadToneLevel = arr[5].toIntOrNull() ?: 1,
                    warningTones = arr[6] == "1"
                )
            }
        }
        return when (rawId.trim().lowercase(java.util.Locale.US)) {
            "silent" -> NativeProfileDefaults("Nokia Tune", "Silent", 0, false, "Silent", 0, false)
            "meeting" -> NativeProfileDefaults("Nokia Tune", "Beep once", 1, true, "Beep", 0, false)
            "outdoor" -> NativeProfileDefaults("Nokia Tune", "Ringing", 5, true, "Message 1", 3, true)
            "pager" -> NativeProfileDefaults("Nokia Tune", "Silent", 0, true, "Beep", 0, true)
            else -> NativeProfileDefaults("Nokia Tune", "Ringing", 3, true, "Message 1", 1, true)
        }
    }

    // ==================== Keypad Multi-Tap & T9 Input OS Service ====================

    fun inputNextMode(mode: Int): Int {
        if (nativeLoaded) return nativeInputNextMode(mode)
        return when (mode) {
            0 -> 1
            1 -> 2
            2 -> 3
            3 -> 4
            else -> 0
        }
    }

    fun inputDefaultModeForType(inputType: Int): Int {
        if (nativeLoaded) return nativeInputDefaultModeForType(inputType)
        return when (inputType) {
            1, 2, 4, 5, 6 -> 4 // NUMERIC
            3, 7, 8 -> 1       // ABC_LOWER
            else -> 0          // ABC_TITLE
        }
    }

    fun inputIsNumericOnlyType(inputType: Int): Boolean {
        if (nativeLoaded) return nativeInputIsNumericOnlyType(inputType)
        return inputType == 1 || inputType == 2 || inputType == 4 || inputType == 5 || inputType == 6
    }

    fun inputIsPasswordType(inputType: Int): Boolean {
        if (nativeLoaded) return nativeInputIsPasswordType(inputType)
        return inputType == 3 || inputType == 4
    }

    fun inputAllowsModeSwitch(inputType: Int): Boolean {
        if (nativeLoaded) return nativeInputAllowsModeSwitch(inputType)
        return !inputIsNumericOnlyType(inputType)
    }

    fun inputTypeFromHtmlType(htmlType: String): Int {
        if (nativeLoaded) return nativeInputTypeFromHtmlType(htmlType)
        return when (htmlType.trim().lowercase(java.util.Locale.US)) {
            "number", "numeric", "decimal" -> 1
            "tel", "phone" -> 2
            "password" -> 3
            "pin", "otp", "one-time-code" -> 4
            "date" -> 5
            "time" -> 6
            "email" -> 7
            "url" -> 8
            else -> 0
        }
    }

    fun inputFormatDateDigits(rawDigits: String): String {
        if (nativeLoaded) return nativeInputFormatDateDigits(rawDigits)
        val digits = rawDigits.filter { it.isDigit() }.take(8)
        return buildString(10) {
            digits.forEachIndexed { idx, ch ->
                if (idx == 2 || idx == 4) append('/')
                append(ch)
            }
        }
    }

    fun inputFormatTimeDigits(rawDigits: String): String {
        if (nativeLoaded) return nativeInputFormatTimeDigits(rawDigits)
        val digits = rawDigits.filter { it.isDigit() }.take(4)
        return if (digits.length > 2) "${digits.substring(0, 2)}:${digits.substring(2)}" else digits
    }

    fun inputBadgeFor(mode: Int, langCode: String): String {
        if (nativeLoaded) return nativeInputBadgeFor(mode, langCode)
        if (mode == 4) return "123"
        val badge = when (mode) {
            1 -> "abc"
            2 -> "ABC"
            3 -> "T9"
            else -> "Abc"
        }
        return when (langCode.trim().lowercase(java.util.Locale.US)) {
            "hi" -> "हि"
            "es" -> "$badge ES"
            "fr" -> "$badge FR"
            "de" -> "$badge DE"
            else -> badge
        }
    }

    fun inputT9CandidatesNative(digits: String): List<String>? {
        if (!nativeLoaded) return null
        return nativeInputT9Candidates(digits).toList()
    }

    fun inputCharForMultiTapNative(keyChar: Char, tapCount: Int, mode: Int, langCode: String): Char? {
        if (!nativeLoaded) return null
        return nativeInputCharForMultiTap(keyChar, tapCount, mode, langCode).firstOrNull()
    }

    // ==================== Connectivity OS Service ====================

    enum class ConnectivityPolicyResult(val id: Int) {
        ALLOW(0),
        ERR_FLIGHT_MODE(1),
        ERR_INVALID_PASSWORD(2),
        ERR_INVALID_SSID(3);

        companion object {
            fun fromId(id: Int): ConnectivityPolicyResult = entries.firstOrNull { it.id == id } ?: ALLOW
        }
    }

    enum class ConnectivityRadioKind(val id: Int) {
        BLUETOOTH(0),
        WIFI(1),
        MOBILE_DATA(2),
        LOCATION(3)
    }

    fun connSyncState(
        bluetoothOn: Boolean,
        bluetoothVisible: Boolean,
        bluetoothName: String,
        wifiEnabled: Boolean,
        wifiConnected: Boolean,
        hotspotOn: Boolean,
        hotspotSsid: String,
        hotspotSecurity: String,
        mobileDataEnabled: Boolean,
        flightMode: Boolean,
        usbMode: String,
        locationEnabled: Boolean
    ) {
        jvmConnSummary = if (flightMode) {
            "FLIGHT"
        } else {
            buildList {
                if (wifiConnected) add("WiFi")
                else if (wifiEnabled) add("WiFi*")
                if (hotspotOn) add("AP")
                if (bluetoothOn) add("BT")
                if (mobileDataEnabled) add("DATA")
            }.joinToString("+").ifEmpty { "OFF" }
        }
        if (nativeLoaded) {
            nativeConnSyncState(
                bluetoothOn,
                bluetoothVisible,
                bluetoothName,
                wifiEnabled,
                wifiConnected,
                hotspotOn,
                hotspotSsid,
                hotspotSecurity,
                mobileDataEnabled,
                flightMode,
                usbMode,
                locationEnabled
            )
        }
    }

    fun connStatusSummary(): String = if (nativeLoaded) nativeConnStatusSummary() else jvmConnSummary

    fun connCanEnableRadio(kind: ConnectivityRadioKind, flightMode: Boolean): ConnectivityPolicyResult {
        if (nativeLoaded) {
            return ConnectivityPolicyResult.fromId(nativeConnCanEnableRadio(kind.id, flightMode))
        }
        return if (flightMode) ConnectivityPolicyResult.ERR_FLIGHT_MODE else ConnectivityPolicyResult.ALLOW
    }

    fun connCanEnableHotspot(
        flightMode: Boolean,
        ssid: String,
        password: String,
        security: String
    ): ConnectivityPolicyResult {
        if (nativeLoaded) {
            return ConnectivityPolicyResult.fromId(
                nativeConnCanEnableHotspot(flightMode, ssid, password, security)
            )
        }
        if (flightMode) return ConnectivityPolicyResult.ERR_FLIGHT_MODE
        val cleanSsid = ssid.trim()
        if (cleanSsid.isEmpty() || cleanSsid.length > 32) return ConnectivityPolicyResult.ERR_INVALID_SSID
        return if (connIsValidHotspotPassword(password, security)) ConnectivityPolicyResult.ALLOW
        else ConnectivityPolicyResult.ERR_INVALID_PASSWORD
    }

    fun connIsValidHotspotPassword(password: String, security: String): Boolean {
        if (nativeLoaded) return nativeConnIsValidHotspotPassword(password, security)
        if (security.equals("Open", ignoreCase = true)) return true
        return password.length in 8..63
    }

    fun connCycleHotspotSecurity(current: String): String {
        if (nativeLoaded) return nativeConnCycleHotspotSecurity(current)
        return when (current.trim().lowercase(java.util.Locale.US)) {
            "wpa2-psk" -> "WPA-PSK"
            "wpa-psk" -> "Open"
            else -> "WPA2-PSK"
        }
    }

    fun connNormalizeUsbMode(rawMode: String): String {
        if (nativeLoaded) return nativeConnNormalizeUsbMode(rawMode)
        return when (rawMode.trim().lowercase(java.util.Locale.US)) {
            "file transfer", "file storage", "mtp" -> "File storage"
            "charging only", "charging" -> "Charging only"
            else -> "Ask on connection"
        }
    }
}
