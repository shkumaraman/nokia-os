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
        if (src.isDirectory) src.deleteRecursively() else src.delete()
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
}
