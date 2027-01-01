package com.example.nativeos

import android.content.res.AssetManager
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
    private external fun nativeInitFonts(assetManager: AssetManager): Int
    private external fun nativeSetPhysicalDisplay(physW: Int, physH: Int, dpi: Int): IntArray
    private external fun nativeResolveViewport(targetW: Int, targetH: Int, scaleMode: Int): IntArray
    private external fun nativePushKey(keyCode: Int, pressed: Boolean)
    private external fun nativePollKey(): IntArray?
    private external fun nativeRenderBitmap(bitmap: Bitmap, targetW: Int, targetH: Int, scaleMode: Int, tick: Int): Boolean
    private external fun nativeGetTelemetry(): String
    private external fun nativeGetOpenGlVersion(): String
    private external fun nativeBeginBoot(requestedMode: Int): Int
    private external fun nativeMarkBootHealthy()
    private external fun nativeRecordCrashMarker()
    private external fun nativeShutdownCleanly()
    private external fun nativeBootFailureCount(): Int
    private external fun nativeSetTorch(enabled: Boolean)
    private external fun nativeIsTorchOn(): Boolean
    private external fun nativeToggleTorch(): Boolean
    private external fun nativeHandleStandbyKey(keyCode: Int, isLongPress: Boolean): Boolean
    private external fun nativeMailSetSmtpConfig(
        senderEmail: String,
        senderName: String,
        smtpHost: String,
        smtpPort: Int,
        securityMode: Int,
        username: String,
        password: String
    )
    private external fun nativeMailIsSmtpConfigured(): Boolean
    private external fun nativeMailIsValidEmail(email: String): Boolean
    private external fun nativeMailIsValidSmtpHost(host: String): Boolean
    private external fun nativeMailIsValidSmtpConfig(
        senderEmail: String,
        senderName: String,
        smtpHost: String,
        smtpPort: Int,
        securityMode: Int,
        username: String
    ): Boolean
    private external fun nativeMailSanitizeHeader(raw: String): String
    private external fun nativeMailDotStuffBody(rawBody: String): String
    private external fun nativeMailBuildRfc5322(
        fromEmail: String,
        fromName: String,
        toEmail: String,
        subject: String,
        body: String,
        dateRfc2822: String
    ): String
    private external fun nativeMailParseReplyCode(line: String): Int
    private external fun nativeMailDefaultPort(securityMode: Int): Int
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
    private external fun nativeA11ySyncAndGetConfig(
        highContrastFocus: Boolean,
        highContrastSelection: Boolean,
        pointerSpeed: Float,
        textScale: Float,
        longPressMs: Int,
        keyRepeatMs: Int,
        announcements: Boolean,
        ttsEnabled: Boolean
    ): FloatArray
    private external fun nativeA11yShouldAnnounce(message: String): Boolean
    private external fun nativeA11yShouldSpeak(message: String): Boolean
    private external fun nativeA11yStatusSummary(): String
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
    private external fun nativeTelEmergencyServiceLabel(rawNumber: String): String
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
    private external fun nativeTelAppendDtmfDigit(currentBuffer: String, ch: Char): String
    private external fun nativeTelBackspaceDtmfDigit(currentBuffer: String): String

    private external fun nativeAlertSyncConfig(
        extremeEnabled: Boolean,
        severeEnabled: Boolean,
        amberEnabled: Boolean,
        testEnabled: Boolean,
        soundEnabled: Boolean,
        vibrateEnabled: Boolean
    )
    private external fun nativeAlertCanDisableCategory(categoryId: Int): Boolean
    private external fun nativeAlertIsCategoryEnabled(categoryId: Int): Boolean
    private external fun nativeAlertSetCategoryEnabled(categoryId: Int, enabled: Boolean): Boolean
    private external fun nativeAlertShouldDisplay(categoryId: Int): Boolean
    private external fun nativeAlertIsMandatoryCategory(categoryId: Int): Boolean
    private external fun nativeAlertShouldOverrideSilent(categoryId: Int): Boolean
    private external fun nativeAlertDispatch(
        categoryId: Int,
        titleUtf8: String,
        bodyUtf8: String,
        timestampMs: Long
    ): Boolean
    private external fun nativeAlertHasActive(): Boolean
    private external fun nativeAlertActiveFields(): Array<String>?
    private external fun nativeAlertDismissActive()
    private external fun nativeAlertHistoryFields(): Array<String>?
    private external fun nativeAlertClearHistory()

    // Pure C++20 UI Navigation & State Engine (Phase 1)
    private external fun nativeUiResetToStandby()
    private external fun nativeUiPushScreen(
        routeKey: String,
        title: String,
        leftSoft: String,
        centerSoft: String,
        rightSoft: String,
        itemCount: Int,
        initialIndex: Int
    )
    private external fun nativeUiReplaceTop(
        routeKey: String,
        title: String,
        leftSoft: String,
        centerSoft: String,
        rightSoft: String,
        itemCount: Int,
        initialIndex: Int
    )
    private external fun nativeUiPopBack(): Boolean
    private external fun nativeUiPopToStandby()
    private external fun nativeUiSetSelectedIndex(index: Int)
    private external fun nativeUiSetItemCount(count: Int)
    private external fun nativeUiSetMainMenuGridMode(isGrid: Boolean)
    private external fun nativeUiMoveSelection(delta: Int, itemCount: Int, wrap: Boolean): Int
    private external fun nativeUiMoveGrid3(currentIdx: Int, size: Int, keyCode: Int): Int
    private external fun nativeUiHandleKey(keyCode: Int, itemCount: Int): Array<String>?
    private external fun nativeUiCurrentRoute(): String
    private external fun nativeUiCurrentTitle(): String
    private external fun nativeUiCurrentSelectedIndex(): Int
    private external fun nativeUiCurrentItemCount(): Int
    private external fun nativeUiBackstackDepth(): Int
    private external fun nativeUiCurrentSoftkeys(): Array<String>?
    private external fun nativeUiBackstackRoutes(): Array<String>?
    private external fun nativeUiMainMenuRouteForIndex(index: Int): String
    private external fun nativeUiSettingsHomeRouteForIndex(index: Int): String
    private external fun nativeUiStatusSummary(): String
    // Phase 2: Overlays, Messages, Call Register, Profiles
    private external fun nativeUiOpenContextMenu(itemCount: Int, initialIndex: Int)
    private external fun nativeUiCloseContextMenu()
    private external fun nativeUiOpenDialog(isConfirm: Boolean, confirmOnRight: Boolean, title: String)
    private external fun nativeUiCloseDialog()
    private external fun nativeUiActiveOverlay(): Int
    private external fun nativeUiContextMenuIndex(): Int
    private external fun nativeUiContextMenuCount(): Int
    private external fun nativeUiHandleOverlayKey(keyCode: Int): Array<String>?
    private external fun nativeUiMessagingHomeRouteForIndex(index: Int): String
    private external fun nativeUiCallRegisterHomeRouteForIndex(index: Int): String
    private external fun nativeUiProfileIdForIndex(index: Int): String
    // Phase 3: Media, Organiser, Browser & Shortcuts hubs
    private external fun nativeUiMediaHomeRouteForIndex(index: Int): String
    private external fun nativeUiOrganiserHomeRouteForIndex(index: Int): String
    private external fun nativeUiWebHomeRouteForIndex(index: Int): String
    private external fun nativeUiShortcutIdForIndex(index: Int): String
    private external fun nativeUiRenderFramebuffer(
        bitmap: Bitmap,
        accentArgb: Int,
        headerArgb: Int,
        screenBgArgb: Int,
        textPrimaryArgb: Int,
        textSecondaryArgb: Int,
        clockText: String,
        dateText: String,
        operatorName: String,
        profileLabel: String,
        signalBars: Int,
        batteryPercent: Int,
        charging: Boolean,
        silent: Boolean,
        torchOn: Boolean,
        unreadCount: Int,
        mode: Int,
        headerTitle: String,
        headerBadge: String,
        softLeft: String,
        softCenter: String,
        softRight: String,
        selectedIndex: Int,
        activeRowIndex: Int,
        showRadioDots: Boolean,
        showMainMenuIcons: Boolean,
        rowLabels: Array<String>,
        rowValues: Array<String>,
        contextLabels: Array<String>,
        bodyText: String,
        dialogMessage: String,
        heroValue: String,
        heroSub: String,
        heroStatus: String,
        heroDarkSurface: Boolean,
        extraInts: IntArray,
        j2meBitmap: Bitmap?,
        rowIcons: IntArray?,
        rowBarPercents: IntArray?,
        wallpaperBitmap: Bitmap?,
        rowSubtitles: Array<String>?
    ): Boolean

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
    private external fun nativeRadioSetTunerMode(modeId: Int)
    private external fun nativeRadioTunerMode(): Int
    private external fun nativeRadioHwAvailable(): Boolean
    private external fun nativeRadioHwOpen(): Boolean
    private external fun nativeRadioHwClose()
    private external fun nativeRadioSetHwFreqKhz(freqKhz: Int): Int
    private external fun nativeRadioHwFreqKhz(): Int
    private external fun nativeRadioStepHwFreq(deltaSteps: Int): Int
    private external fun nativeRadioHwSeek(upward: Boolean): Int
    private external fun nativeRadioHwSignal(): Int
    private external fun nativeRadioFormatFreqMhz(freqKhz: Int): String

    private external fun nativeCalcEvaluateBinary(a: Double, b: Double, op: String): Double
    private external fun nativeCalcEvaluateUnary(value: Double, fn: String): Double
    private external fun nativeCalcEvaluatePercent(prev: Double, hasPrev: Boolean, prevOp: String, current: Double): Double
    private external fun nativeCalcFormatNumber(value: Double): String

    private external fun nativeThemeResolveId(rawId: String): String
    private external fun nativeThemeResolveWallpaperId(rawId: String): String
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
    private external fun nativeInputEmojiPalette(): Array<String>
    private external fun nativeInputSymbolPalette(): Array<String>
    private external fun nativeInputSymbolPickerHandleKey(
        activeTab: Int,
        inTabBar: Boolean,
        selectedIndex: Int,
        keyCode: Int
    ): IntArray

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
    private external fun nativeBtIsValidAddress(address: String): Boolean
    private external fun nativeBtNormalizeAddress(address: String): String
    private external fun nativeBtSetScanning(scanning: Boolean, errorText: String)
    private external fun nativeBtIsScanning(): Boolean
    private external fun nativeBtLastError(): String
    private external fun nativeBtUpsertDevice(
        address: String,
        name: String,
        rssi: Int,
        devClass: Int,
        paired: Boolean,
        connected: Boolean
    ): Boolean
    private external fun nativeBtRemoveDevice(address: String): Boolean
    private external fun nativeBtClearScanResults()
    private external fun nativeBtMarkPaired(address: String, paired: Boolean): Boolean
    private external fun nativeBtMarkConnected(address: String, connected: Boolean): Boolean
    private external fun nativeBtGetDevicesPacked(filterMode: Int): Array<String>
    private external fun nativeWifiIsValidSsid(ssid: String): Boolean
    private external fun nativeWifiNormalizeSsid(ssid: String): String
    private external fun nativeWifiSetScanning(scanning: Boolean, errorText: String)
    private external fun nativeWifiIsScanning(): Boolean
    private external fun nativeWifiLastError(): String
    private external fun nativeWifiUpsertNetwork(
        ssid: String,
        bssid: String,
        rssi: Int,
        freqMhz: Int,
        security: Int,
        saved: Boolean,
        connected: Boolean
    ): Boolean
    private external fun nativeWifiClearScanResults()
    private external fun nativeWifiMarkConnected(ssid: String, connected: Boolean): Boolean
    private external fun nativeWifiForgetNetwork(ssid: String): Boolean
    private external fun nativeWifiConnectedSsid(): String
    private external fun nativeWifiGetNetworksPacked(): Array<String>
    private external fun nativeHotspotSyncTelemetry(clientCount: Int, gatewayIp: String, errorText: String)
    private external fun nativeHotspotClientCount(): Int
    private external fun nativeHotspotGatewayIp(): String
    private external fun nativeHotspotLastError(): String

    // Pure C++20 Settings OS Service (Language, 12h/24h Time, APN, Dual SIM)
    private external fun nativeSettingsSyncState(
        languageCode: String,
        time24h: Boolean,
        dateFormat: String,
        autoTimeUpdate: Boolean,
        timeZone: String,
        dualSimMode: String,
        sim1Name: String,
        sim2Name: String,
        defaultCallSim: String,
        defaultSmsSim: String,
        defaultDataSim: String,
        configDefaultName: String,
        configApn: String,
        configProxy: String,
        configProxyPort: Int,
        configApnUser: String,
        configApnAuth: String,
        configPreferredBrowser: String,
        configTlsRequired: Boolean,
        configActive: Boolean
    )
    private external fun nativeSettingsStatusSummary(): String
    private external fun nativeSettingsNormalizeLanguageCode(rawCode: String): String
    private external fun nativeSettingsLanguageLabel(rawCode: String): String
    private external fun nativeSettingsIsRtlLanguage(rawCode: String): Boolean
    private external fun nativeGetLocaleStrings(langCode: String): Array<String>
    private external fun nativeSettingsFormatTimeHm(hour24: Int, minute: Int, time24h: Boolean): String
    private external fun nativeSettingsIsValidApn(rawApn: String): Boolean
    private external fun nativeSettingsIsValidProxyPort(port: Int): Boolean
    private external fun nativeSettingsResolveSimSlot(
        actionKind: Int,
        dualSimMode: String,
        defaultPref: String,
        sim1Ready: Boolean,
        sim2Ready: Boolean
    ): Int

    // Pure C++20 Music Player & Video Player OS Service
    private external fun nativeMediaIsAudioFile(name: String, mimeType: String, folder: String): Boolean
    private external fun nativeMediaIsVideoFile(name: String, mimeType: String, folder: String): Boolean
    private external fun nativeMediaHandleMusicKey(keyCode: Int, isLongPress: Boolean, isRepeat: Boolean): Int
    private external fun nativeMediaHandleVideoKey(keyCode: Int, isLongPress: Boolean, isRepeat: Boolean): Int
    private external fun nativeMediaSeekDeltaForKey(isForward: Boolean, isRepeat: Boolean): Int
    private external fun nativeMusicSetPlaylist(
        ids: LongArray,
        names: Array<String>,
        paths: Array<String>,
        mimeTypes: Array<String>,
        sizesKb: IntArray
    )
    private external fun nativeMusicOpen(fileId: Long, path: String, name: String, indexInList: Int): Boolean
    private external fun nativeMusicPlay(): Boolean
    private external fun nativeMusicPause(): Boolean
    private external fun nativeMusicStop()
    private external fun nativeMusicSeekBy(deltaMs: Long): Long
    private external fun nativeMusicStepTrack(delta: Int): Int
    private external fun nativeMusicNextIndexOnComplete(seed: Long): Int
    private external fun nativeMusicAdjustVolume(delta: Int): Int
    private external fun nativeMusicSetVolume(percent: Int): Int
    private external fun nativeMusicToggleRepeat(): Boolean
    private external fun nativeMusicSetRepeatMode(mode: Int)
    private external fun nativeMusicCycleRepeatMode(): Int
    private external fun nativeMusicRepeatMode(): Int
    private external fun nativeMusicToggleShuffle(): Boolean
    private external fun nativeMusicSyncState(stateId: Int, positionMs: Long, durationMs: Long, error: String)
    private external fun nativeVideoSetPlaylist(
        ids: LongArray,
        names: Array<String>,
        paths: Array<String>,
        mimeTypes: Array<String>,
        sizesKb: IntArray
    )
    private external fun nativeVideoOpen(fileId: Long, path: String, name: String, indexInList: Int): Boolean
    private external fun nativeVideoPlay(): Boolean
    private external fun nativeVideoPause(): Boolean
    private external fun nativeVideoStop()
    private external fun nativeVideoSeekBy(deltaMs: Long): Long
    private external fun nativeVideoStep(delta: Int): Int
    private external fun nativeVideoAdjustVolume(delta: Int): Int
    private external fun nativeVideoSetVolume(percent: Int): Int
    private external fun nativeVideoToggleMute(): Boolean
    private external fun nativeVideoSyncState(stateId: Int, positionMs: Long, durationMs: Long, error: String)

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
    private var jvmRadioTunerMode: Int = 0
    private var jvmRadioHwFreqKhz: Int = 98300
    private var jvmActiveThemeId: String = "nokia_blue"
    private var jvmActiveWallpaperId: String = "nokia_blue"
    private var jvmConnSummary: String = "OFF"
    private var jvmSettingsSummary: String = "en/24h/DS/apn:internet"
    private var jvmMusicTracks: List<MediaTrack> = emptyList()
    private var jvmMusicIndex: Int = 0
    private var jvmMusicActiveId: Long = 0L
    private var jvmMusicVolume: Int = 80
    private var jvmMusicRepeatMode: Int = 0
    private var jvmMusicShuffle: Boolean = false
    private var jvmVideoTracks: List<MediaTrack> = emptyList()
    private var jvmVideoIndex: Int = 0
    private var jvmVideoVolume: Int = 85
    private var jvmVideoMuted: Boolean = false
    private var jvmAlertExtreme: Boolean = true
    private var jvmAlertSevere: Boolean = true
    private var jvmAlertAmber: Boolean = true
    private var jvmAlertTest: Boolean = false
    private var jvmAlertSound: Boolean = true
    private var jvmAlertVibrate: Boolean = true
    private var jvmActiveAlert: EmergencyAlertRecord? = null
    private val jvmAlertHistory = mutableListOf<EmergencyAlertRecord>()
    private var jvmNextAlertId: Long = 1L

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

    const val SMTP_SEC_STARTTLS: Int = 0
    const val SMTP_SEC_SSL_TLS: Int = 1
    const val SMTP_SEC_NONE: Int = 2

    @Volatile
    private var jvmSmtpConfigured: Boolean = false

    fun smtpSecurityMode(label: String): Int = when (label.trim().uppercase()) {
        "SSL/TLS", "SSL", "TLS" -> SMTP_SEC_SSL_TLS
        "NONE", "PLAIN" -> SMTP_SEC_NONE
        else -> SMTP_SEC_STARTTLS
    }

    fun smtpSecurityLabel(mode: Int): String = when (mode) {
        SMTP_SEC_SSL_TLS -> "SSL/TLS"
        SMTP_SEC_NONE -> "None"
        else -> "STARTTLS"
    }

    fun mailDefaultPort(securityMode: Int): Int {
        if (nativeLoaded) return nativeMailDefaultPort(securityMode)
        return when (securityMode) {
            SMTP_SEC_SSL_TLS -> 465
            SMTP_SEC_NONE -> 25
            else -> 587
        }
    }

    fun mailSetSmtpConfig(
        senderEmail: String,
        senderName: String,
        smtpHost: String,
        smtpPort: Int,
        securityMode: Int,
        username: String,
        password: String
    ) {
        if (nativeLoaded) {
            nativeMailSetSmtpConfig(senderEmail, senderName, smtpHost, smtpPort, securityMode, username, password)
        }
        jvmSmtpConfigured = mailIsValidSmtpConfig(senderEmail, senderName, smtpHost, smtpPort, securityMode, username)
    }

    fun mailIsSmtpConfigured(): Boolean {
        if (nativeLoaded) return nativeMailIsSmtpConfigured()
        return jvmSmtpConfigured
    }

    fun mailIsValidEmail(email: String): Boolean {
        if (nativeLoaded) return nativeMailIsValidEmail(email)
        val s = email.trim()
        if (s.isEmpty() || s.length > 254 || s.any { it.code < 0x20 || it.code == 0x7F }) return false
        val at = s.indexOf('@')
        if (at <= 0 || at >= s.lastIndex || s.indexOf('@', at + 1) >= 0) return false
        val local = s.substring(0, at)
        val domain = s.substring(at + 1)
        if (local.length > 64 || local.startsWith('.') || local.endsWith('.') || local.contains("..")) return false
        if (local.any { it.isWhitespace() || it in "<>,;:\\\"()" }) return false
        return isValidDomainJvm(domain)
    }

    fun mailIsValidSmtpHost(host: String): Boolean {
        if (nativeLoaded) return nativeMailIsValidSmtpHost(host)
        val s = host.trim()
        if (s.isEmpty() || s.length > 253 || s.any { it.code < 0x20 || it.code == 0x7F }) return false
        if (s.contains("://") || s.any { it.isWhitespace() || it in "/?@#" }) return false
        if (s.startsWith('[') && s.endsWith(']') && s.length > 3) {
            val inner = s.substring(1, s.lastIndex)
            return inner.contains(':') && inner.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        }
        val ipv4 = s.split('.')
        if (ipv4.size == 4 && ipv4.all { it.isNotEmpty() && it.all(Char::isDigit) && (it.toIntOrNull() ?: 999) <= 255 }) {
            return true
        }
        return isValidDomainJvm(s)
    }

    fun mailIsValidSmtpConfig(
        senderEmail: String,
        senderName: String,
        smtpHost: String,
        smtpPort: Int,
        securityMode: Int = SMTP_SEC_STARTTLS,
        username: String = ""
    ): Boolean {
        if (nativeLoaded) {
            return nativeMailIsValidSmtpConfig(senderEmail, senderName, smtpHost, smtpPort, securityMode, username)
        }
        if (!mailIsValidEmail(senderEmail)) return false
        if (!mailIsValidSmtpHost(smtpHost)) return false
        if (smtpPort !in 1..65535) return false
        if (senderName.any { it.code < 0x20 || it.code == 0x7F }) return false
        if (username.any { it.code < 0x20 || it.code == 0x7F }) return false
        return true
    }

    fun mailSanitizeHeader(raw: String): String {
        if (nativeLoaded) return nativeMailSanitizeHeader(raw)
        return buildString(raw.length) {
            for (c in raw) {
                append(if (c == '\r' || c == '\n' || c == '\u0000') ' ' else c)
            }
        }
    }

    fun mailDotStuffBody(rawBody: String): String {
        if (nativeLoaded) return nativeMailDotStuffBody(rawBody)
        val normalized = rawBody.replace("\r\n", "\n").replace('\r', '\n')
        return normalized.split('\n').joinToString("\r\n") { line ->
            if (line.startsWith('.')) ".$line" else line
        }
    }

    fun mailBuildRfc5322(
        fromEmail: String,
        fromName: String,
        toEmail: String,
        subject: String,
        body: String,
        dateRfc2822: String
    ): String {
        if (nativeLoaded) {
            return nativeMailBuildRfc5322(fromEmail, fromName, toEmail, subject, body, dateRfc2822)
        }
        val safeFrom = mailSanitizeHeader(fromEmail.trim())
        val safeName = mailSanitizeHeader(fromName.trim()).replace("\\", "\\\\").replace("\"", "\\\"")
        val safeTo = mailSanitizeHeader(toEmail.trim())
        val safeSubject = mailSanitizeHeader(subject.trim())
        val safeDate = mailSanitizeHeader(dateRfc2822.trim())
        return buildString {
            if (safeName.isNotEmpty()) {
                append("From: \"").append(safeName).append("\" <").append(safeFrom).append(">\r\n")
            } else {
                append("From: <").append(safeFrom).append(">\r\n")
            }
            append("To: <").append(safeTo).append(">\r\n")
            append("Subject: ").append(safeSubject).append("\r\n")
            if (safeDate.isNotEmpty()) append("Date: ").append(safeDate).append("\r\n")
            append("MIME-Version: 1.0\r\n")
            append("Content-Type: text/plain; charset=UTF-8\r\n")
            append("Content-Transfer-Encoding: 8bit\r\n")
            append("\r\n")
            append(mailDotStuffBody(body))
        }
    }

    fun mailParseReplyCode(line: String): Int {
        if (nativeLoaded) return nativeMailParseReplyCode(line)
        if (line.length < 3) return -1
        if (!line[0].isDigit() || !line[1].isDigit() || !line[2].isDigit()) return -1
        if (line.length >= 4 && line[3] != ' ' && line[3] != '-') return -1
        return line.substring(0, 3).toIntOrNull() ?: -1
    }

    private fun isValidDomainJvm(domain: String): Boolean {
        if (domain.isEmpty() || domain.length > 253 || domain.startsWith('.') || domain.endsWith('.')) return false
        val labels = domain.split('.')
        if (labels.size < 2) return false
        for (label in labels) {
            if (label.isEmpty() || label.length > 63 || label.startsWith('-') || label.endsWith('-')) return false
            if (label.any { !it.isLetterOrDigit() && it != '-' }) return false
        }
        return labels.last().length >= 2 && labels.last().any { it.isLetter() }
    }

    private fun percentEncodeUtf8(raw: String): String {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%7E", "~")
    }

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

    @Volatile
    private var jvmA11yConfig = com.example.accessibility.AccessibilityConfig()

    fun syncAccessibilityConfig(
        cfg: com.example.accessibility.AccessibilityConfig
    ): com.example.accessibility.AccessibilityConfig {
        val jvmClamped = cfg.copy(
            pointerSpeed = cfg.pointerSpeed.coerceIn(0.5f, 3.0f),
            textScale = cfg.textScale.coerceIn(0.85f, 1.6f),
            longPressMs = cfg.longPressMs.coerceIn(250L, 1000L),
            keyRepeatMs = cfg.keyRepeatMs.coerceIn(60L, 300L)
        )
        jvmA11yConfig = jvmClamped
        if (!nativeLoaded) return jvmClamped
        val packed = nativeA11ySyncAndGetConfig(
            highContrastFocus = cfg.highContrastFocus,
            highContrastSelection = cfg.selectionHighlightHighContrast,
            pointerSpeed = cfg.pointerSpeed,
            textScale = cfg.textScale,
            longPressMs = cfg.longPressMs.toInt(),
            keyRepeatMs = cfg.keyRepeatMs.toInt(),
            announcements = cfg.announcementsEnabled,
            ttsEnabled = cfg.ttsEnabled
        )
        if (packed.size < 8) return jvmClamped
        return com.example.accessibility.AccessibilityConfig(
            highContrastFocus = packed[0] >= 0.5f,
            selectionHighlightHighContrast = packed[1] >= 0.5f,
            pointerSpeed = packed[2],
            textScale = packed[3],
            longPressMs = packed[4].roundToInt().toLong(),
            keyRepeatMs = packed[5].roundToInt().toLong(),
            announcementsEnabled = packed[6] >= 0.5f,
            ttsEnabled = packed[7] >= 0.5f
        ).also { jvmA11yConfig = it }
    }

    fun a11yShouldAnnounce(message: String): Boolean {
        if (message.isBlank()) return false
        return if (nativeLoaded) nativeA11yShouldAnnounce(message) else jvmA11yConfig.announcementsEnabled
    }

    fun a11yShouldSpeak(message: String): Boolean {
        if (message.isBlank()) return false
        return if (nativeLoaded) nativeA11yShouldSpeak(message) else jvmA11yConfig.ttsEnabled
    }

    fun a11yStatusSummary(): String {
        if (nativeLoaded) return nativeA11yStatusSummary()
        val c = jvmA11yConfig
        return String.format(
            java.util.Locale.US,
            "%s/%s/%s/%.1fx",
            if (c.highContrastFocus) "HC" else "STD",
            if (c.announcementsEnabled) "Ann" else "Mute",
            if (c.ttsEnabled) "TTS" else "NoTTS",
            c.pointerSpeed
        )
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
    private val EMERGENCY_NUMBERS = setOf(
        "112", "100", "101", "102", "108",
        "1098", "181", "1091", "1090", "1930",
        "1070", "1077", "1078", "1073", "1033",
        "104", "1097", "139", "1551", "14416", "14567",
        "911", "999", "08", "110", "118", "119"
    )

    fun telNormalizeNumber(raw: String): String {
        if (nativeLoaded) return nativeTelNormalizeNumber(raw)
        return raw.filterNot { it.isWhitespace() }
    }

    fun telIsEmergency(raw: String): Boolean {
        if (nativeLoaded) return nativeTelIsEmergency(raw)
        return telNormalizeNumber(raw) in EMERGENCY_NUMBERS
    }

    fun telEmergencyServiceLabel(raw: String): String {
        if (nativeLoaded) return nativeTelEmergencyServiceLabel(raw)
        val n = telNormalizeNumber(raw)
        return when (n) {
            "112" -> "National Emergency"
            "100" -> "Police"
            "101" -> "Fire"
            "102" -> "Ambulance"
            "108" -> "Emergency Ambulance"
            "1098" -> "Childline"
            "181", "1091" -> "Women Helpline"
            "1090" -> "Women Powerline"
            "1930" -> "Cyber Crime Helpline"
            "1070" -> "State Disaster"
            "1077" -> "District Disaster"
            "1078" -> "NDMA Disaster"
            "1073" -> "Road Accident"
            "1033" -> "Highway Emergency"
            "104" -> "Health Helpline"
            "1097" -> "AIDS Helpline"
            "139" -> "Railway Emergency"
            "1551" -> "Kisan Call Centre"
            "14416" -> "Tele-MANAS"
            "14567" -> "Senior Citizen Helpline"
            in EMERGENCY_NUMBERS -> "Emergency Call"
            else -> ""
        }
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
        val emergency = clean in EMERGENCY_NUMBERS
        if (emergency) return CallAuthResult.ALLOW_EMERGENCY
        if (flightMode) return CallAuthResult.ERR_FLIGHT_MODE
        if (pukBlocked || simState == SimStateId.PUK_LOCKED) {
            return CallAuthResult.ERR_PUK_LOCKED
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

    fun telIsValidDtmfChar(ch: Char): Boolean =
        ch in '0'..'9' || ch == '*' || ch == '#' || ch == '+' || ch == 'p' || ch == 'w'

    fun telAppendDtmfDigit(currentBuffer: String, ch: Char): String {
        if (nativeLoaded) return nativeTelAppendDtmfDigit(currentBuffer, ch)
        if (!telIsValidDtmfChar(ch) || currentBuffer.length >= 32) return currentBuffer
        return currentBuffer + ch
    }

    fun telBackspaceDtmfDigit(currentBuffer: String): String {
        if (nativeLoaded) return nativeTelBackspaceDtmfDigit(currentBuffer)
        return if (currentBuffer.isEmpty()) "" else currentBuffer.dropLast(1)
    }

    // ==================== Nokia S40 OS Emergency Alerts (WEA) ====================

    enum class AlertCategory(val id: Int, val label: String, val channelId: Int, val canDisable: Boolean) {
        NATIONAL_MANDATORY(0, "National alert (Mandatory)", 4370, false),
        EXTREME_THREAT(1, "Extreme threat", 4371, true),
        SEVERE_THREAT(2, "Severe threat", 4375, true),
        AMBER_ALERT(3, "AMBER alert", 4379, true),
        TEST_ALERT(4, "Test alert", 4380, true);

        companion object {
            fun fromId(id: Int): AlertCategory = entries.firstOrNull { it.id == id } ?: NATIONAL_MANDATORY
        }
    }

    data class EmergencyAlertRecord(
        val id: Long,
        val channelId: Int,
        val category: AlertCategory,
        val categoryLabel: String,
        val title: String,
        val body: String,
        val timestampMs: Long,
        val acknowledged: Boolean = false
    )

    fun alertSyncConfig(
        extremeEnabled: Boolean,
        severeEnabled: Boolean,
        amberEnabled: Boolean,
        testEnabled: Boolean,
        soundEnabled: Boolean,
        vibrateEnabled: Boolean
    ) {
        jvmAlertExtreme = extremeEnabled
        jvmAlertSevere = severeEnabled
        jvmAlertAmber = amberEnabled
        jvmAlertTest = testEnabled
        jvmAlertSound = soundEnabled
        jvmAlertVibrate = vibrateEnabled
        if (nativeLoaded) {
            nativeAlertSyncConfig(
                extremeEnabled = extremeEnabled,
                severeEnabled = severeEnabled,
                amberEnabled = amberEnabled,
                testEnabled = testEnabled,
                soundEnabled = soundEnabled,
                vibrateEnabled = vibrateEnabled
            )
        }
    }

    fun alertCanDisableCategory(category: AlertCategory): Boolean =
        if (nativeLoaded) nativeAlertCanDisableCategory(category.id) else category.canDisable

    fun alertIsCategoryEnabled(category: AlertCategory): Boolean {
        if (nativeLoaded) return nativeAlertIsCategoryEnabled(category.id)
        return when (category) {
            AlertCategory.NATIONAL_MANDATORY -> true
            AlertCategory.EXTREME_THREAT -> jvmAlertExtreme
            AlertCategory.SEVERE_THREAT -> jvmAlertSevere
            AlertCategory.AMBER_ALERT -> jvmAlertAmber
            AlertCategory.TEST_ALERT -> jvmAlertTest
        }
    }

    fun alertSetCategoryEnabled(category: AlertCategory, enabled: Boolean): Boolean {
        if (nativeLoaded) return nativeAlertSetCategoryEnabled(category.id, enabled)
        if (category == AlertCategory.NATIONAL_MANDATORY) return false
        when (category) {
            AlertCategory.EXTREME_THREAT -> jvmAlertExtreme = enabled
            AlertCategory.SEVERE_THREAT -> jvmAlertSevere = enabled
            AlertCategory.AMBER_ALERT -> jvmAlertAmber = enabled
            AlertCategory.TEST_ALERT -> jvmAlertTest = enabled
            AlertCategory.NATIONAL_MANDATORY -> return false
        }
        return true
    }

    fun alertShouldDisplay(category: AlertCategory): Boolean =
        if (nativeLoaded) nativeAlertShouldDisplay(category.id) else alertIsCategoryEnabled(category)

    fun alertIsMandatoryCategory(category: AlertCategory): Boolean =
        if (nativeLoaded) nativeAlertIsMandatoryCategory(category.id) else (category == AlertCategory.NATIONAL_MANDATORY)

    fun alertShouldOverrideSilent(category: AlertCategory): Boolean =
        if (nativeLoaded) {
            nativeAlertShouldOverrideSilent(category.id)
        } else {
            category == AlertCategory.NATIONAL_MANDATORY ||
                category == AlertCategory.EXTREME_THREAT ||
                category == AlertCategory.SEVERE_THREAT
        }

    fun alertDispatch(
        category: AlertCategory,
        title: String,
        body: String,
        timestampMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (nativeLoaded) {
            return nativeAlertDispatch(category.id, title, body, timestampMs)
        }
        if (!alertShouldDisplay(category)) return false
        val rec = EmergencyAlertRecord(
            id = jvmNextAlertId++,
            channelId = category.channelId,
            category = category,
            categoryLabel = category.label,
            title = title.ifBlank { category.label },
            body = body,
            timestampMs = timestampMs,
            acknowledged = false
        )
        jvmActiveAlert = rec
        jvmAlertHistory.add(0, rec)
        if (jvmAlertHistory.size > 30) {
            jvmAlertHistory.subList(30, jvmAlertHistory.size).clear()
        }
        return true
    }

    private fun unpackAlertRecord(fields: Array<String>, offset: Int = 0): EmergencyAlertRecord? {
        if (fields.size < offset + 8) return null
        val cat = AlertCategory.fromId(fields[offset + 2].toIntOrNull() ?: 0)
        return EmergencyAlertRecord(
            id = fields[offset].toLongOrNull() ?: 0L,
            channelId = fields[offset + 1].toIntOrNull() ?: cat.channelId,
            category = cat,
            categoryLabel = fields[offset + 3].ifBlank { cat.label },
            title = fields[offset + 4],
            body = fields[offset + 5],
            timestampMs = fields[offset + 6].toLongOrNull() ?: 0L,
            acknowledged = fields[offset + 7] == "1"
        )
    }

    fun alertActive(): EmergencyAlertRecord? {
        if (nativeLoaded) {
            val fields = nativeAlertActiveFields() ?: return null
            return unpackAlertRecord(fields, 0)
        }
        return jvmActiveAlert
    }

    fun alertDismissActive() {
        if (nativeLoaded) {
            nativeAlertDismissActive()
            return
        }
        val active = jvmActiveAlert ?: return
        val ack = active.copy(acknowledged = true)
        val idx = jvmAlertHistory.indexOfFirst { it.id == active.id }
        if (idx >= 0) {
            jvmAlertHistory[idx] = ack
        }
        jvmActiveAlert = null
    }

    fun alertHistory(): List<EmergencyAlertRecord> {
        if (nativeLoaded) {
            val fields = nativeAlertHistoryFields() ?: return emptyList()
            val out = mutableListOf<EmergencyAlertRecord>()
            var off = 0
            while (off + 8 <= fields.size) {
                unpackAlertRecord(fields, off)?.let { out.add(it) }
                off += 8
            }
            return out
        }
        return jvmAlertHistory.toList()
    }

    fun alertClearHistory() {
        if (nativeLoaded) {
            nativeAlertClearHistory()
            return
        }
        jvmAlertHistory.clear()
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
            t.contains("media") || t.contains("player") ||
                t.contains("image") || t.contains("photo") ||
                t.contains("video") || t.contains("audio") ||
                t.contains("gallery") || t.contains("music") ||
                t.contains("recording") -> 14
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

    /** Loads all bundled Noto Sans TTF script fonts into pure C++20 NokiaFontEngine. */
    fun initFonts(assetManager: AssetManager): Int {
        if (!nativeLoaded) return 0
        return nativeInitFonts(assetManager)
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

    fun getOpenGlVersion(): String {
        return if (nativeLoaded) {
            nativeGetOpenGlVersion().ifBlank { "Unavailable" }
        } else {
            "Unavailable (JVM)"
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

    const val RADIO_MODE_ONLINE = 0
    const val RADIO_MODE_OFFLINE_HW = 1

    fun radioSetTunerMode(modeId: Int) {
        val norm = if (modeId == RADIO_MODE_OFFLINE_HW) RADIO_MODE_OFFLINE_HW else RADIO_MODE_ONLINE
        jvmRadioTunerMode = norm
        if (nativeLoaded) nativeRadioSetTunerMode(norm)
    }

    fun radioTunerMode(): Int = if (nativeLoaded) nativeRadioTunerMode() else jvmRadioTunerMode

    fun radioHwAvailable(): Boolean = if (nativeLoaded) nativeRadioHwAvailable() else false

    fun radioHwOpen(): Boolean = if (nativeLoaded) nativeRadioHwOpen() else false

    fun radioHwClose() {
        if (nativeLoaded) nativeRadioHwClose()
    }

    fun radioSetHwFreqKhz(freqKhz: Int): Int {
        val clamped = freqKhz.coerceIn(87500, 108000)
        val steps = (clamped - 87500 + 50) / 100
        val snapped = (87500 + steps * 100).coerceIn(87500, 108000)
        jvmRadioHwFreqKhz = snapped
        return if (nativeLoaded) nativeRadioSetHwFreqKhz(freqKhz).also { jvmRadioHwFreqKhz = it } else snapped
    }

    fun radioHwFreqKhz(): Int = if (nativeLoaded) nativeRadioHwFreqKhz() else jvmRadioHwFreqKhz

    fun radioStepHwFreq(deltaSteps: Int): Int {
        val total = ((108000 - 87500) / 100) + 1
        val cur = (jvmRadioHwFreqKhz - 87500) / 100
        val next = (((cur + deltaSteps) % total) + total) % total
        jvmRadioHwFreqKhz = 87500 + next * 100
        return if (nativeLoaded) nativeRadioStepHwFreq(deltaSteps).also { jvmRadioHwFreqKhz = it } else jvmRadioHwFreqKhz
    }

    fun radioHwSeek(upward: Boolean): Int {
        return if (nativeLoaded) nativeRadioHwSeek(upward).also { jvmRadioHwFreqKhz = it } else radioStepHwFreq(if (upward) 1 else -1)
    }

    fun radioHwSignal(): Int = if (nativeLoaded) nativeRadioHwSignal() else 0

    fun radioFormatFreqMhz(freqKhz: Int): String {
        if (nativeLoaded) return nativeRadioFormatFreqMhz(freqKhz)
        val clamped = freqKhz.coerceIn(87500, 108000)
        return "${clamped / 1000}.${(clamped % 1000) / 100} MHz"
    }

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

    fun themeResolveWallpaper(rawId: String): String {
        if (nativeLoaded) return nativeThemeResolveWallpaperId(rawId)
        val norm = rawId.trim().lowercase(java.util.Locale.US)
        return when (norm) {
            "cozy_doll", "green_valley", "sakura_art", "ocean_aurora" -> norm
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
        jvmActiveWallpaperId = themeResolveWallpaper(rawWallpaperId)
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
            "vibration" -> NativeProfileDefaults("Nokia Tune", "Silent", 0, true, "Silent", 0, false)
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
            2 -> 4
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

    const val SYMBOL_PICKER_COLUMNS = 5
    const val SYMBOL_TAB_EMOJI = 0
    const val SYMBOL_TAB_SYMBOL = 1

    enum class SymbolPickerAction(val id: Int) {
        NONE(0),
        UPDATE(1),
        INSERT(2),
        CLOSE(3);

        companion object {
            fun fromId(id: Int): SymbolPickerAction = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class SymbolPickerNavResult(
        val action: SymbolPickerAction,
        val activeTab: Int,
        val inTabBar: Boolean,
        val selectedIndex: Int
    )

    private val fallbackEmojiPalette: List<String> = listOf(
        "😀", "😁", "😂", "😊", "😍",
        "😘", "😉", "😎", "😢", "😭",
        "😡", "😱", "👍", "👎", "🙏",
        "👌", "👏", "🙌", "❤️", "💔",
        "🔥", "✨", "⭐", "🎉", "☕",
        "🎂", "🌹", "🎵", "📱", "✅"
    )

    private val fallbackSymbolPalette: List<String> = listOf(
        ".", ",", "?", "!", "'",
        "\"", "-", "(", ")", "@",
        "/", ":", "_", ";", "+",
        "&", "%", "*", "=", "<",
        ">", "₹", "£", "$", "€",
        "#", "~", "^", "|", "\\"
    )

    fun inputEmojiPalette(): List<String> {
        if (nativeLoaded) {
            val arr = nativeInputEmojiPalette()
            if (arr.isNotEmpty()) return arr.toList()
        }
        return fallbackEmojiPalette
    }

    fun inputSymbolPalette(): List<String> {
        if (nativeLoaded) {
            val arr = nativeInputSymbolPalette()
            if (arr.isNotEmpty()) return arr.toList()
        }
        return fallbackSymbolPalette
    }

    fun inputSymbolPickerHandleKey(
        activeTab: Int,
        inTabBar: Boolean,
        selectedIndex: Int,
        key: com.example.model.S40Key
    ): SymbolPickerNavResult {
        if (nativeLoaded) {
            val arr = nativeInputSymbolPickerHandleKey(activeTab, inTabBar, selectedIndex, keyToNativeCode(key))
            if (arr.size >= 4) {
                return SymbolPickerNavResult(
                    action = SymbolPickerAction.fromId(arr[0]),
                    activeTab = arr[1],
                    inTabBar = arr[2] != 0,
                    selectedIndex = arr[3]
                )
            }
        }
        val safeTab = if (activeTab == SYMBOL_TAB_SYMBOL) SYMBOL_TAB_SYMBOL else SYMBOL_TAB_EMOJI
        val count = if (safeTab == SYMBOL_TAB_SYMBOL) fallbackSymbolPalette.size else fallbackEmojiPalette.size
        val safeIdx = if (count > 0) selectedIndex.coerceIn(0, count - 1) else 0
        val cols = SYMBOL_PICKER_COLUMNS

        if (key == com.example.model.S40Key.STAR ||
            key == com.example.model.S40Key.SOFT_RIGHT ||
            key == com.example.model.S40Key.END_POWER
        ) {
            return SymbolPickerNavResult(SymbolPickerAction.CLOSE, safeTab, inTabBar, safeIdx)
        }
        if (inTabBar) {
            return when (key) {
                com.example.model.S40Key.DPAD_LEFT, com.example.model.S40Key.DPAD_RIGHT -> {
                    val nextTab = if (safeTab == SYMBOL_TAB_EMOJI) SYMBOL_TAB_SYMBOL else SYMBOL_TAB_EMOJI
                    SymbolPickerNavResult(SymbolPickerAction.UPDATE, nextTab, true, 0)
                }
                com.example.model.S40Key.DPAD_DOWN,
                com.example.model.S40Key.SELECT,
                com.example.model.S40Key.SOFT_LEFT ->
                    SymbolPickerNavResult(SymbolPickerAction.UPDATE, safeTab, false, 0)
                com.example.model.S40Key.DPAD_UP ->
                    SymbolPickerNavResult(SymbolPickerAction.UPDATE, safeTab, true, 0)
                else -> SymbolPickerNavResult(SymbolPickerAction.NONE, safeTab, true, 0)
            }
        }
        if (count <= 0) {
            return SymbolPickerNavResult(SymbolPickerAction.NONE, safeTab, true, 0)
        }
        return when (key) {
            com.example.model.S40Key.DPAD_LEFT -> {
                val next = if (safeIdx > 0) safeIdx - 1 else count - 1
                SymbolPickerNavResult(SymbolPickerAction.UPDATE, safeTab, false, next)
            }
            com.example.model.S40Key.DPAD_RIGHT -> {
                val next = if (safeIdx + 1 < count) safeIdx + 1 else 0
                SymbolPickerNavResult(SymbolPickerAction.UPDATE, safeTab, false, next)
            }
            com.example.model.S40Key.DPAD_DOWN -> {
                val next = when {
                    safeIdx + cols < count -> safeIdx + cols
                    (safeIdx / cols) < ((count - 1) / cols) -> count - 1
                    else -> safeIdx
                }
                SymbolPickerNavResult(SymbolPickerAction.UPDATE, safeTab, false, next)
            }
            com.example.model.S40Key.DPAD_UP -> {
                if (safeIdx < cols) {
                    SymbolPickerNavResult(SymbolPickerAction.UPDATE, safeTab, true, 0)
                } else {
                    SymbolPickerNavResult(SymbolPickerAction.UPDATE, safeTab, false, safeIdx - cols)
                }
            }
            com.example.model.S40Key.SELECT, com.example.model.S40Key.SOFT_LEFT ->
                SymbolPickerNavResult(SymbolPickerAction.INSERT, safeTab, false, safeIdx)
            else -> SymbolPickerNavResult(SymbolPickerAction.NONE, safeTab, false, safeIdx)
        }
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

    enum class BtDeviceClass(val id: Int, val label: String) {
        UNKNOWN(0, "Device"),
        PHONE(1, "Phone"),
        AUDIO(2, "Audio"),
        COMPUTER(3, "PC"),
        PERIPHERAL(4, "Accessory");

        companion object {
            fun fromId(id: Int): BtDeviceClass = entries.firstOrNull { it.id == id } ?: UNKNOWN
        }
    }

    data class BtDeviceRecord(
        val address: String,
        val name: String,
        val rssi: Int = -70,
        val deviceClass: BtDeviceClass = BtDeviceClass.UNKNOWN,
        val paired: Boolean = false,
        val connected: Boolean = false
    )

    private var jvmBtScanning: Boolean = false
    private var jvmBtLastError: String = ""
    private val jvmBtDevices = mutableListOf<BtDeviceRecord>()

    fun btIsValidAddress(raw: String): Boolean {
        if (nativeLoaded) return nativeBtIsValidAddress(raw)
        return raw.matches(Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$"))
    }

    fun btNormalizeAddress(raw: String): String {
        if (nativeLoaded) return nativeBtNormalizeAddress(raw)
        val t = raw.trim()
        return if (btIsValidAddress(t)) t.uppercase(java.util.Locale.US) else ""
    }

    fun btSetScanning(scanning: Boolean, error: String = "") {
        if (nativeLoaded) {
            nativeBtSetScanning(scanning, error)
            return
        }
        jvmBtScanning = scanning
        jvmBtLastError = error.trim()
    }

    fun btIsScanning(): Boolean = if (nativeLoaded) nativeBtIsScanning() else jvmBtScanning

    fun btLastError(): String = if (nativeLoaded) nativeBtLastError() else jvmBtLastError

    fun btUpsertDevice(
        address: String,
        name: String,
        rssi: Int = -70,
        deviceClass: BtDeviceClass = BtDeviceClass.UNKNOWN,
        paired: Boolean = false,
        connected: Boolean = false
    ): Boolean {
        if (nativeLoaded) {
            return nativeBtUpsertDevice(address, name, rssi, deviceClass.id, paired, connected)
        }
        val norm = btNormalizeAddress(address)
        if (norm.isEmpty()) return false
        val cleanName = name.trim().ifEmpty { norm }.take(32)
        val cleanRssi = rssi.coerceIn(-127, 20)
        val effConnected = paired && connected
        val idx = jvmBtDevices.indexOfFirst { it.address == norm }
        if (idx >= 0) {
            val prev = jvmBtDevices[idx]
            jvmBtDevices[idx] = prev.copy(
                name = if (cleanName == norm && prev.name != norm) prev.name else cleanName,
                rssi = cleanRssi,
                deviceClass = if (deviceClass != BtDeviceClass.UNKNOWN) deviceClass else prev.deviceClass,
                paired = paired,
                connected = effConnected
            )
            return true
        }
        if (jvmBtDevices.size >= 64) {
            val evict = jvmBtDevices.indexOfFirst { !it.paired && !it.connected }
            if (evict >= 0) jvmBtDevices.removeAt(evict) else return false
        }
        jvmBtDevices.add(BtDeviceRecord(norm, cleanName, cleanRssi, deviceClass, paired, effConnected))
        return true
    }

    fun btRemoveDevice(address: String): Boolean {
        if (nativeLoaded) return nativeBtRemoveDevice(address)
        val norm = btNormalizeAddress(address)
        if (norm.isEmpty()) return false
        return jvmBtDevices.removeAll { it.address == norm }
    }

    fun btClearScanResults() {
        if (nativeLoaded) {
            nativeBtClearScanResults()
            return
        }
        jvmBtDevices.removeAll { !it.paired }
    }

    fun btMarkPaired(address: String, paired: Boolean): Boolean {
        if (nativeLoaded) return nativeBtMarkPaired(address, paired)
        val norm = btNormalizeAddress(address)
        val idx = jvmBtDevices.indexOfFirst { it.address == norm }
        if (idx < 0) return false
        val prev = jvmBtDevices[idx]
        jvmBtDevices[idx] = prev.copy(paired = paired, connected = if (!paired) false else prev.connected)
        return true
    }

    fun btMarkConnected(address: String, connected: Boolean): Boolean {
        if (nativeLoaded) return nativeBtMarkConnected(address, connected)
        val norm = btNormalizeAddress(address)
        val idx = jvmBtDevices.indexOfFirst { it.address == norm }
        if (idx < 0) return false
        val prev = jvmBtDevices[idx]
        jvmBtDevices[idx] = prev.copy(paired = prev.paired || connected, connected = connected)
        return true
    }

    private fun parsePackedBt(packed: String): BtDeviceRecord? {
        val parts = packed.split('\t')
        if (parts.size < 6) return null
        return BtDeviceRecord(
            address = parts[0],
            name = parts[1],
            rssi = parts[2].toIntOrNull() ?: -70,
            deviceClass = BtDeviceClass.fromId(parts[3].toIntOrNull() ?: 0),
            paired = parts[4] == "1",
            connected = parts[5] == "1"
        )
    }

    fun btPairedDevices(): List<BtDeviceRecord> {
        if (nativeLoaded) return nativeBtGetDevicesPacked(1).mapNotNull(::parsePackedBt)
        return jvmBtDevices.filter { it.paired }
            .sortedWith(compareByDescending<BtDeviceRecord> { it.connected }.thenBy { it.name })
    }

    fun btDiscoveredDevices(): List<BtDeviceRecord> {
        if (nativeLoaded) return nativeBtGetDevicesPacked(2).mapNotNull(::parsePackedBt)
        return jvmBtDevices.filter { !it.paired }
            .sortedWith(compareByDescending<BtDeviceRecord> { it.rssi }.thenBy { it.name })
    }

    fun btAllDevices(): List<BtDeviceRecord> {
        if (nativeLoaded) return nativeBtGetDevicesPacked(0).mapNotNull(::parsePackedBt)
        return jvmBtDevices.sortedWith(
            compareByDescending<BtDeviceRecord> { it.connected }
                .thenByDescending { it.paired }
                .thenByDescending { it.rssi }
                .thenBy { it.name }
        )
    }

    enum class WifiSecurity(val id: Int, val label: String) {
        OPEN(0, "Open"),
        WEP(1, "WEP"),
        WPA_PSK(2, "WPA"),
        WPA2_PSK(3, "WPA2"),
        WPA3_SAE(4, "WPA3"),
        EAP(5, "802.1X");

        val requiresPassword: Boolean
            get() = this != OPEN

        companion object {
            fun fromId(id: Int): WifiSecurity = entries.firstOrNull { it.id == id } ?: OPEN
        }
    }

    data class WifiNetworkRecord(
        val ssid: String,
        val bssid: String = "",
        val rssi: Int = -70,
        val freqMhz: Int = 2412,
        val security: WifiSecurity = WifiSecurity.OPEN,
        val saved: Boolean = false,
        val connected: Boolean = false
    ) {
        val bandLabel: String
            get() = if (freqMhz >= 4900) "5 GHz" else "2.4 GHz"
    }

    private var jvmWifiScanning: Boolean = false
    private var jvmWifiLastError: String = ""
    private var jvmWifiConnectedSsid: String = ""
    private val jvmWifiNetworks = mutableListOf<WifiNetworkRecord>()
    private var jvmHotspotClientCount: Int = 0
    private var jvmHotspotGatewayIp: String = ""
    private var jvmHotspotLastError: String = ""

    fun wifiIsValidSsid(raw: String): Boolean {
        if (nativeLoaded) return nativeWifiIsValidSsid(raw)
        return wifiNormalizeSsid(raw).isNotEmpty()
    }

    fun wifiNormalizeSsid(raw: String): String {
        if (nativeLoaded) return nativeWifiNormalizeSsid(raw)
        val t = raw.trim()
        if (t.isEmpty() || t.length > 32) return ""
        if (t.any { it.code < 0x20 || it.code == 0x7F }) return ""
        return t
    }

    fun wifiSetScanning(scanning: Boolean, error: String = "") {
        if (nativeLoaded) {
            nativeWifiSetScanning(scanning, error)
            return
        }
        jvmWifiScanning = scanning
        jvmWifiLastError = error.trim()
    }

    fun wifiIsScanning(): Boolean = if (nativeLoaded) nativeWifiIsScanning() else jvmWifiScanning

    fun wifiLastError(): String = if (nativeLoaded) nativeWifiLastError() else jvmWifiLastError

    fun wifiUpsertNetwork(
        ssid: String,
        bssid: String = "",
        rssi: Int = -70,
        freqMhz: Int = 2412,
        security: WifiSecurity = WifiSecurity.OPEN,
        saved: Boolean = false,
        connected: Boolean = false
    ): Boolean {
        if (nativeLoaded) {
            return nativeWifiUpsertNetwork(ssid, bssid, rssi, freqMhz, security.id, saved, connected)
        }
        val cleanSsid = wifiNormalizeSsid(ssid)
        if (cleanSsid.isEmpty()) return false
        val normBssid = btNormalizeAddress(bssid)
        val cleanRssi = rssi.coerceIn(-120, 0)
        val cleanFreq = if (freqMhz > 0) freqMhz else 2412
        val effSaved = saved || connected
        if (connected) {
            for (i in jvmWifiNetworks.indices) {
                jvmWifiNetworks[i] = jvmWifiNetworks[i].copy(connected = false)
            }
            jvmWifiConnectedSsid = cleanSsid
        }
        val idx = jvmWifiNetworks.indexOfFirst { it.ssid == cleanSsid }
        if (idx >= 0) {
            val prev = jvmWifiNetworks[idx]
            jvmWifiNetworks[idx] = prev.copy(
                bssid = normBssid.ifEmpty { prev.bssid },
                rssi = cleanRssi,
                freqMhz = cleanFreq,
                security = security,
                saved = prev.saved || effSaved,
                connected = connected
            )
            return true
        }
        if (jvmWifiNetworks.size >= 64) {
            val evict = jvmWifiNetworks.indexOfFirst { !it.saved && !it.connected }
            if (evict >= 0) jvmWifiNetworks.removeAt(evict) else return false
        }
        jvmWifiNetworks.add(WifiNetworkRecord(cleanSsid, normBssid, cleanRssi, cleanFreq, security, effSaved, connected))
        return true
    }

    fun wifiClearScanResults() {
        if (nativeLoaded) {
            nativeWifiClearScanResults()
            return
        }
        jvmWifiNetworks.removeAll { !it.saved && !it.connected }
    }

    fun wifiMarkConnected(ssid: String, connected: Boolean): Boolean {
        if (nativeLoaded) return nativeWifiMarkConnected(ssid, connected)
        val cleanSsid = wifiNormalizeSsid(ssid)
        if (cleanSsid.isEmpty()) return false
        var found = false
        for (i in jvmWifiNetworks.indices) {
            val cur = jvmWifiNetworks[i]
            if (cur.ssid == cleanSsid) {
                found = true
                jvmWifiNetworks[i] = cur.copy(connected = connected, saved = cur.saved || connected)
            } else if (connected) {
                jvmWifiNetworks[i] = cur.copy(connected = false)
            }
        }
        if (!found && connected) {
            return wifiUpsertNetwork(cleanSsid, rssi = -55, saved = true, connected = true)
        }
        if (connected) {
            jvmWifiConnectedSsid = cleanSsid
        } else if (jvmWifiConnectedSsid == cleanSsid) {
            jvmWifiConnectedSsid = ""
        }
        return found
    }

    fun wifiForgetNetwork(ssid: String): Boolean {
        if (nativeLoaded) return nativeWifiForgetNetwork(ssid)
        val cleanSsid = wifiNormalizeSsid(ssid)
        if (cleanSsid.isEmpty()) return false
        if (jvmWifiConnectedSsid == cleanSsid) jvmWifiConnectedSsid = ""
        return jvmWifiNetworks.removeAll { it.ssid == cleanSsid }
    }

    fun wifiConnectedSsid(): String =
        if (nativeLoaded) nativeWifiConnectedSsid() else jvmWifiConnectedSsid

    private fun parsePackedWifi(packed: String): WifiNetworkRecord? {
        val parts = packed.split('\t')
        if (parts.size < 7) return null
        return WifiNetworkRecord(
            ssid = parts[0],
            bssid = parts[1],
            rssi = parts[2].toIntOrNull() ?: -70,
            freqMhz = parts[3].toIntOrNull() ?: 2412,
            security = WifiSecurity.fromId(parts[4].toIntOrNull() ?: 0),
            saved = parts[5] == "1",
            connected = parts[6] == "1"
        )
    }

    fun wifiAllNetworks(): List<WifiNetworkRecord> {
        if (nativeLoaded) return nativeWifiGetNetworksPacked().mapNotNull(::parsePackedWifi)
        return jvmWifiNetworks.sortedWith(
            compareByDescending<WifiNetworkRecord> { it.connected }
                .thenByDescending { it.saved }
                .thenByDescending { it.rssi }
                .thenBy { it.ssid }
        )
    }

    fun hotspotSyncTelemetry(clientCount: Int, gatewayIp: String, error: String = "") {
        if (nativeLoaded) {
            nativeHotspotSyncTelemetry(clientCount, gatewayIp, error)
            return
        }
        jvmHotspotClientCount = clientCount.coerceAtLeast(0)
        jvmHotspotGatewayIp = gatewayIp.trim()
        jvmHotspotLastError = error.trim()
    }

    fun hotspotClientCount(): Int =
        if (nativeLoaded) nativeHotspotClientCount() else jvmHotspotClientCount

    fun hotspotGatewayIp(): String =
        if (nativeLoaded) nativeHotspotGatewayIp() else jvmHotspotGatewayIp

    fun hotspotLastError(): String =
        if (nativeLoaded) nativeHotspotLastError() else jvmHotspotLastError

    // =========================================================================
    // Pure C++20 Nokia S40 OS Settings Service wrappers
    // (Language, 12h/24h Time, APN/Config, Dual SIM Resolution)
    // =========================================================================
    enum class SimActionKind(val id: Int) {
        CALL(0),
        SMS(1),
        DATA(2)
    }

    enum class SimSlotResolution(val id: Int) {
        NONE(0),
        SIM_1(1),
        SIM_2(2),
        ASK(3);

        companion object {
            fun fromId(id: Int): SimSlotResolution = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    fun settingsSyncState(
        languageCode: String,
        time24h: Boolean,
        dateFormat: String,
        autoTimeUpdate: Boolean,
        timeZone: String,
        dualSimMode: String,
        sim1Name: String,
        sim2Name: String,
        defaultCallSim: String,
        defaultSmsSim: String,
        defaultDataSim: String,
        configDefaultName: String,
        configApn: String,
        configProxy: String,
        configProxyPort: Int,
        configApnUser: String,
        configApnAuth: String,
        configPreferredBrowser: String,
        configTlsRequired: Boolean,
        configActive: Boolean
    ) {
        val normLang = settingsNormalizeLanguageCode(languageCode)
        val normMode = settingsNormalizeDualSimMode(dualSimMode)
        val modeTag = when (normMode) {
            "SIM 1 only" -> "S1"
            "SIM 2 only" -> "S2"
            else -> "DS"
        }
        val cleanApn = configApn.trim().takeIf { settingsIsValidApn(it) } ?: "internet"
        jvmSettingsSummary = "$normLang/${if (time24h) "24h" else "12h"}/$modeTag/apn:$cleanApn"
        if (nativeLoaded) {
            nativeSettingsSyncState(
                languageCode, time24h, dateFormat, autoTimeUpdate, timeZone,
                dualSimMode, sim1Name, sim2Name, defaultCallSim, defaultSmsSim, defaultDataSim,
                configDefaultName, configApn, configProxy, configProxyPort, configApnUser,
                configApnAuth, configPreferredBrowser, configTlsRequired, configActive
            )
        }
    }

    fun settingsStatusSummary(): String =
        if (nativeLoaded) nativeSettingsStatusSummary() else jvmSettingsSummary

    private val SUPPORTED_LANGUAGE_LABELS = linkedMapOf(
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch",
        "as" to "অসমীয়া",
        "bn" to "বাংলা",
        "brx" to "बर'",
        "doi" to "डोगरी",
        "gu" to "ગુજરાતી",
        "hi" to "हिन्दी",
        "kn" to "ಕನ್ನಡ",
        "ks" to "कॉशुर / كأشُر",
        "kok" to "कोंकणी",
        "mai" to "मैथिली",
        "ml" to "മലയാളം",
        "mni" to "মৈতৈলোন্",
        "mr" to "मराठी",
        "ne" to "नेपाली",
        "or" to "ଓଡ଼ିଆ",
        "pa" to "ਪੰਜਾਬੀ",
        "sa" to "संस्कृतम्",
        "sat" to "ᱥᱟᱱᱛᱟᱲᱤ",
        "sd" to "सिन्धी / سنڌي",
        "ta" to "தமிழ்",
        "te" to "తెలుగు",
        "ur" to "اردو"
    )

    private val RTL_LANGUAGE_CODES = setOf("ks", "sd", "ur")

    fun settingsNormalizeLanguageCode(rawCode: String): String {
        if (nativeLoaded) return nativeSettingsNormalizeLanguageCode(rawCode)
        val low = rawCode.trim().lowercase(java.util.Locale.US)
        return if (low in SUPPORTED_LANGUAGE_LABELS) low else "en"
    }

    fun settingsLanguageLabel(rawCode: String): String {
        if (nativeLoaded) return nativeSettingsLanguageLabel(rawCode)
        return SUPPORTED_LANGUAGE_LABELS[settingsNormalizeLanguageCode(rawCode)] ?: "English"
    }

    fun settingsIsRtlLanguage(rawCode: String): Boolean {
        if (nativeLoaded) return nativeSettingsIsRtlLanguage(rawCode)
        return settingsNormalizeLanguageCode(rawCode) in RTL_LANGUAGE_CODES
    }

    fun localeStringsFor(langCode: String): List<String>? {
        if (!nativeLoaded) return null
        val arr = nativeGetLocaleStrings(langCode)
        return if (arr.size >= 24) arr.toList() else null
    }

    fun settingsFormatTimeHm(hour24: Int, minute: Int, time24h: Boolean): String {
        if (nativeLoaded) return nativeSettingsFormatTimeHm(hour24, minute, time24h)
        val safeHour = ((hour24 % 24) + 24) % 24
        val safeMin = ((minute % 60) + 60) % 60
        return if (time24h) {
            String.format(java.util.Locale.US, "%02d:%02d", safeHour, safeMin)
        } else {
            val isPm = safeHour >= 12
            val h12 = (safeHour % 12).let { if (it == 0) 12 else it }
            String.format(java.util.Locale.US, "%d:%02d %s", h12, safeMin, if (isPm) "PM" else "AM")
        }
    }

    fun settingsIsValidApn(rawApn: String): Boolean {
        if (nativeLoaded) return nativeSettingsIsValidApn(rawApn)
        if (rawApn.isEmpty() || rawApn.length > 63) return false
        var hasAlnum = false
        var prev = '\u0000'
        for (i in rawApn.indices) {
            val c = rawApn[i]
            val isAlnum = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9'
            val isDot = c == '.'
            val isHyphen = c == '-' || c == '_'
            if (!isAlnum && !isDot && !isHyphen) return false
            if (isAlnum) hasAlnum = true
            if ((i == 0 || i == rawApn.lastIndex) && (isDot || isHyphen)) return false
            if (isDot && prev == '.') return false
            prev = c
        }
        return hasAlnum
    }

    fun settingsIsValidProxyPort(port: Int): Boolean {
        if (nativeLoaded) return nativeSettingsIsValidProxyPort(port)
        return port in 0..65535
    }

    fun settingsNormalizeDualSimMode(rawMode: String): String {
        return when (rawMode.trim().lowercase(java.util.Locale.US)) {
            "sim 1 only", "sim1" -> "SIM 1 only"
            "sim 2 only", "sim2" -> "SIM 2 only"
            else -> "Dual SIM"
        }
    }

    fun settingsResolveSimSlot(
        kind: SimActionKind,
        dualSimMode: String,
        defaultPref: String,
        sim1Ready: Boolean,
        sim2Ready: Boolean
    ): SimSlotResolution {
        if (nativeLoaded) {
            return SimSlotResolution.fromId(
                nativeSettingsResolveSimSlot(kind.id, dualSimMode, defaultPref, sim1Ready, sim2Ready)
            )
        }
        val mode = settingsNormalizeDualSimMode(dualSimMode)
        val allowSim1 = sim1Ready && mode != "SIM 2 only"
        val allowSim2 = sim2Ready && mode != "SIM 1 only"
        if (!allowSim1 && !allowSim2) return SimSlotResolution.NONE
        if (allowSim1 && !allowSim2) return SimSlotResolution.SIM_1
        if (!allowSim1 && allowSim2) return SimSlotResolution.SIM_2
        val allowAsk = kind != SimActionKind.DATA
        return when (defaultPref.trim().lowercase(java.util.Locale.US)) {
            "sim 1", "sim1" -> SimSlotResolution.SIM_1
            "sim 2", "sim2" -> SimSlotResolution.SIM_2
            else -> if (allowAsk) SimSlotResolution.ASK else SimSlotResolution.SIM_1
        }
    }

    // =========================================================================
    // Pure C++20 Nokia S40 OS Music Player & Video Player Service wrappers
    // =========================================================================
    const val MEDIA_STATE_IDLE = 0
    const val MEDIA_STATE_PLAYING = 1
    const val MEDIA_STATE_PAUSED = 2
    const val MEDIA_STATE_STOPPED = 3
    const val MEDIA_STATE_ERROR = 4

    enum class MediaKeyAction(val id: Int) {
        NONE(0),
        TOGGLE_PLAY_PAUSE(1),
        STOP(2),
        NEXT_ITEM(3),
        PREV_ITEM(4),
        SEEK_BACK(5),
        SEEK_FORWARD(6),
        VOLUME_UP(7),
        VOLUME_DOWN(8),
        TOGGLE_MUTE(9),
        TOGGLE_REPEAT(10),
        TOGGLE_SHUFFLE(11),
        RESTART(12),
        OPEN_OPTIONS(13),
        BACK(14);

        companion object {
            fun fromId(id: Int): MediaKeyAction = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class MediaTrack(
        val id: Long,
        val name: String,
        val path: String,
        val mimeType: String,
        val sizeKb: Int
    )

    private fun keyToNativeCode(key: com.example.model.S40Key): Int = when (key) {
        com.example.model.S40Key.DPAD_UP -> 1
        com.example.model.S40Key.DPAD_DOWN -> 2
        com.example.model.S40Key.DPAD_LEFT -> 3
        com.example.model.S40Key.DPAD_RIGHT -> 4
        com.example.model.S40Key.SELECT -> 5
        com.example.model.S40Key.SOFT_LEFT -> 6
        com.example.model.S40Key.SOFT_RIGHT -> 7
        com.example.model.S40Key.CALL -> 8
        com.example.model.S40Key.END_POWER -> 9
        com.example.model.S40Key.NUM_0 -> 10
        com.example.model.S40Key.NUM_1 -> 11
        com.example.model.S40Key.NUM_2 -> 12
        com.example.model.S40Key.NUM_3 -> 13
        com.example.model.S40Key.NUM_4 -> 14
        com.example.model.S40Key.NUM_5 -> 15
        com.example.model.S40Key.NUM_6 -> 16
        com.example.model.S40Key.NUM_7 -> 17
        com.example.model.S40Key.NUM_8 -> 18
        com.example.model.S40Key.NUM_9 -> 19
        com.example.model.S40Key.STAR -> 20
        com.example.model.S40Key.HASH -> 21
    }

    fun mediaHandleMusicKey(
        key: com.example.model.S40Key,
        isLongPress: Boolean,
        isRepeat: Boolean = false
    ): MediaKeyAction {
        if (nativeLoaded) {
            return MediaKeyAction.fromId(nativeMediaHandleMusicKey(keyToNativeCode(key), isLongPress, isRepeat))
        }
        return if (isLongPress) {
            when (key) {
                com.example.model.S40Key.DPAD_LEFT -> MediaKeyAction.SEEK_BACK
                com.example.model.S40Key.DPAD_RIGHT -> MediaKeyAction.SEEK_FORWARD
                com.example.model.S40Key.DPAD_UP -> MediaKeyAction.VOLUME_UP
                com.example.model.S40Key.DPAD_DOWN -> MediaKeyAction.VOLUME_DOWN
                else -> MediaKeyAction.NONE
            }
        } else {
            when (key) {
                com.example.model.S40Key.SELECT -> MediaKeyAction.TOGGLE_PLAY_PAUSE
                com.example.model.S40Key.SOFT_LEFT -> MediaKeyAction.OPEN_OPTIONS
                com.example.model.S40Key.SOFT_RIGHT -> MediaKeyAction.BACK
                com.example.model.S40Key.DPAD_LEFT -> MediaKeyAction.PREV_ITEM
                com.example.model.S40Key.DPAD_RIGHT -> MediaKeyAction.NEXT_ITEM
                com.example.model.S40Key.DPAD_UP -> MediaKeyAction.VOLUME_UP
                com.example.model.S40Key.DPAD_DOWN -> MediaKeyAction.VOLUME_DOWN
                com.example.model.S40Key.NUM_4 -> MediaKeyAction.SEEK_BACK
                com.example.model.S40Key.NUM_6 -> MediaKeyAction.SEEK_FORWARD
                com.example.model.S40Key.STAR -> MediaKeyAction.TOGGLE_REPEAT
                com.example.model.S40Key.HASH -> MediaKeyAction.TOGGLE_SHUFFLE
                else -> MediaKeyAction.NONE
            }
        }
    }

    fun mediaHandleVideoKey(
        key: com.example.model.S40Key,
        isLongPress: Boolean,
        isRepeat: Boolean = false
    ): MediaKeyAction {
        if (nativeLoaded) {
            return MediaKeyAction.fromId(nativeMediaHandleVideoKey(keyToNativeCode(key), isLongPress, isRepeat))
        }
        return if (isLongPress) {
            when (key) {
                com.example.model.S40Key.DPAD_LEFT -> MediaKeyAction.SEEK_BACK
                com.example.model.S40Key.DPAD_RIGHT -> MediaKeyAction.SEEK_FORWARD
                com.example.model.S40Key.DPAD_UP -> MediaKeyAction.VOLUME_UP
                com.example.model.S40Key.DPAD_DOWN -> MediaKeyAction.VOLUME_DOWN
                else -> MediaKeyAction.NONE
            }
        } else {
            when (key) {
                com.example.model.S40Key.SELECT -> MediaKeyAction.TOGGLE_PLAY_PAUSE
                com.example.model.S40Key.SOFT_LEFT -> MediaKeyAction.OPEN_OPTIONS
                com.example.model.S40Key.SOFT_RIGHT -> MediaKeyAction.BACK
                com.example.model.S40Key.DPAD_LEFT -> MediaKeyAction.PREV_ITEM
                com.example.model.S40Key.DPAD_RIGHT -> MediaKeyAction.NEXT_ITEM
                com.example.model.S40Key.NUM_4 -> MediaKeyAction.SEEK_BACK
                com.example.model.S40Key.NUM_6 -> MediaKeyAction.SEEK_FORWARD
                com.example.model.S40Key.DPAD_UP -> MediaKeyAction.VOLUME_UP
                com.example.model.S40Key.DPAD_DOWN -> MediaKeyAction.VOLUME_DOWN
                com.example.model.S40Key.STAR -> MediaKeyAction.TOGGLE_MUTE
                com.example.model.S40Key.HASH -> MediaKeyAction.RESTART
                else -> MediaKeyAction.NONE
            }
        }
    }

    fun mediaSeekDeltaForKey(isForward: Boolean, isRepeat: Boolean): Int {
        if (nativeLoaded) return nativeMediaSeekDeltaForKey(isForward, isRepeat)
        val step = if (isRepeat) 3000 else 5000
        return if (isForward) step else -step
    }

    fun musicSetPlaylist(tracks: List<MediaTrack>) {
        jvmMusicTracks = tracks
        val matched = tracks.indexOfFirst { it.id == jvmMusicActiveId }
        jvmMusicIndex = when {
            tracks.isEmpty() -> 0
            matched >= 0 -> matched
            else -> jvmMusicIndex.coerceIn(0, tracks.lastIndex)
        }
        if (nativeLoaded) {
            nativeMusicSetPlaylist(
                LongArray(tracks.size) { tracks[it].id },
                Array(tracks.size) { tracks[it].name },
                Array(tracks.size) { tracks[it].path },
                Array(tracks.size) { tracks[it].mimeType },
                IntArray(tracks.size) { tracks[it].sizeKb }
            )
        }
    }

    fun musicOpen(fileId: Long, path: String, name: String, indexInList: Int): Boolean {
        jvmMusicActiveId = fileId
        jvmMusicIndex = indexInList.coerceAtLeast(0)
        return if (nativeLoaded) nativeMusicOpen(fileId, path, name, indexInList) else path.isNotEmpty()
    }

    fun musicPlay(): Boolean = if (nativeLoaded) nativeMusicPlay() else true
    fun musicPause(): Boolean = if (nativeLoaded) nativeMusicPause() else true
    fun musicStop() { if (nativeLoaded) nativeMusicStop() }
    fun musicSeekBy(deltaMs: Long): Long = if (nativeLoaded) nativeMusicSeekBy(deltaMs) else 0L

    fun musicStepTrack(delta: Int): Int {
        val count = jvmMusicTracks.size
        jvmMusicIndex = if (count == 0) 0 else (((jvmMusicIndex + delta) % count) + count) % count
        jvmMusicTracks.getOrNull(jvmMusicIndex)?.let { jvmMusicActiveId = it.id }
        return if (nativeLoaded) nativeMusicStepTrack(delta).also { if (it >= 0) jvmMusicIndex = it } else if (count == 0) -1 else jvmMusicIndex
    }

    fun musicNextIndexOnComplete(seed: Long): Int {
        if (nativeLoaded) return nativeMusicNextIndexOnComplete(seed)
        val count = jvmMusicTracks.size
        if (count == 0) return -1
        val cur = jvmMusicIndex.coerceIn(0, count - 1)
        val next = when {
            jvmMusicRepeatMode == 2 -> cur
            jvmMusicShuffle && count > 1 -> (cur + 1 + ((seed and 0x7FFF_FFFFL) % (count - 1)).toInt()) % count
            cur + 1 < count -> cur + 1
            jvmMusicRepeatMode == 1 -> 0
            else -> -1
        }
        if (next >= 0) {
            jvmMusicIndex = next
            jvmMusicTracks.getOrNull(next)?.let { jvmMusicActiveId = it.id }
        }
        return next
    }

    fun musicAdjustVolume(delta: Int): Int {
        jvmMusicVolume = (jvmMusicVolume + delta).coerceIn(0, 100)
        return if (nativeLoaded) nativeMusicAdjustVolume(delta).also { jvmMusicVolume = it } else jvmMusicVolume
    }

    fun musicSetVolume(percent: Int): Int {
        jvmMusicVolume = percent.coerceIn(0, 100)
        return if (nativeLoaded) nativeMusicSetVolume(percent).also { jvmMusicVolume = it } else jvmMusicVolume
    }

    fun musicToggleRepeat(): Boolean {
        jvmMusicRepeatMode = if (jvmMusicRepeatMode == 0) 1 else 0
        return if (nativeLoaded) {
            val enabled = nativeMusicToggleRepeat()
            jvmMusicRepeatMode = nativeMusicRepeatMode()
            enabled
        } else jvmMusicRepeatMode != 0
    }

    fun musicSetRepeatMode(mode: Int) {
        val norm = mode.coerceIn(0, 2)
        jvmMusicRepeatMode = norm
        if (nativeLoaded) nativeMusicSetRepeatMode(norm)
    }

    fun musicCycleRepeatMode(): Int {
        jvmMusicRepeatMode = (jvmMusicRepeatMode + 1) % 3
        return if (nativeLoaded) {
            nativeMusicCycleRepeatMode().also { jvmMusicRepeatMode = it }
        } else jvmMusicRepeatMode
    }

    fun musicRepeatMode(): Int =
        if (nativeLoaded) nativeMusicRepeatMode().also { jvmMusicRepeatMode = it } else jvmMusicRepeatMode

    fun musicToggleShuffle(): Boolean {
        jvmMusicShuffle = !jvmMusicShuffle
        return if (nativeLoaded) nativeMusicToggleShuffle().also { jvmMusicShuffle = it } else jvmMusicShuffle
    }

    fun musicSyncState(stateId: Int, positionMs: Long, durationMs: Long, error: String = "") {
        if (nativeLoaded) nativeMusicSyncState(stateId, positionMs, durationMs, error)
    }

    fun videoSetPlaylist(tracks: List<MediaTrack>) {
        jvmVideoTracks = tracks
        jvmVideoIndex = if (tracks.isEmpty()) 0 else jvmVideoIndex.coerceIn(0, tracks.lastIndex)
        if (nativeLoaded) {
            nativeVideoSetPlaylist(
                LongArray(tracks.size) { tracks[it].id },
                Array(tracks.size) { tracks[it].name },
                Array(tracks.size) { tracks[it].path },
                Array(tracks.size) { tracks[it].mimeType },
                IntArray(tracks.size) { tracks[it].sizeKb }
            )
        }
    }

    fun videoOpen(fileId: Long, path: String, name: String, indexInList: Int): Boolean {
        jvmVideoIndex = indexInList.coerceAtLeast(0)
        return if (nativeLoaded) nativeVideoOpen(fileId, path, name, indexInList) else path.isNotEmpty()
    }

    fun videoPlay(): Boolean = if (nativeLoaded) nativeVideoPlay() else true
    fun videoPause(): Boolean = if (nativeLoaded) nativeVideoPause() else true
    fun videoStop() { if (nativeLoaded) nativeVideoStop() }
    fun videoSeekBy(deltaMs: Long): Long = if (nativeLoaded) nativeVideoSeekBy(deltaMs) else 0L

    fun videoStep(delta: Int): Int {
        val count = jvmVideoTracks.size
        jvmVideoIndex = if (count == 0) 0 else (((jvmVideoIndex + delta) % count) + count) % count
        return if (nativeLoaded) nativeVideoStep(delta).also { if (it >= 0) jvmVideoIndex = it } else if (count == 0) -1 else jvmVideoIndex
    }

    fun videoAdjustVolume(delta: Int): Int {
        jvmVideoVolume = (jvmVideoVolume + delta).coerceIn(0, 100)
        if (jvmVideoVolume > 0) jvmVideoMuted = false
        return if (nativeLoaded) nativeVideoAdjustVolume(delta).also {
            jvmVideoVolume = it
            if (it > 0) jvmVideoMuted = false
        } else jvmVideoVolume
    }

    fun videoSetVolume(percent: Int): Int {
        jvmVideoVolume = percent.coerceIn(0, 100)
        if (jvmVideoVolume > 0) jvmVideoMuted = false
        return if (nativeLoaded) nativeVideoSetVolume(percent).also { jvmVideoVolume = it } else jvmVideoVolume
    }

    fun videoToggleMute(): Boolean {
        jvmVideoMuted = !jvmVideoMuted
        return if (nativeLoaded) nativeVideoToggleMute().also { jvmVideoMuted = it } else jvmVideoMuted
    }

    fun musicResetSessionDefaults() {
        jvmMusicRepeatMode = 0
        jvmMusicShuffle = false
        jvmMusicVolume = 80
        jvmVideoVolume = 85
        jvmVideoMuted = false
        if (nativeLoaded) {
            nativeMusicStop()
            nativeVideoStop()
            nativeMusicSetRepeatMode(0)
            nativeMusicSetVolume(80)
            nativeVideoSetVolume(85)
        }
    }

    fun videoSyncState(stateId: Int, positionMs: Long, durationMs: Long, error: String = "") {
        if (nativeLoaded) nativeVideoSyncState(stateId, positionMs, durationMs, error)
    }

    // ==================== Pure C++20 UI Navigation & State Engine (Phase 1) ====================

    enum class UiKey(val id: Int) {
        NONE(0),
        UP(1),
        DOWN(2),
        LEFT(3),
        RIGHT(4),
        SELECT(5),
        SOFT_LEFT(6),
        SOFT_RIGHT(7),
        CALL(8),
        END_POWER(9)
    }

    enum class UiActionType(val id: Int) {
        NONE(0),
        SELECTION_CHANGED(1),
        OPEN_MAIN_MENU(2),
        NAVIGATE_SETTINGS_ITEM(3),
        ACTIVATE(4),
        POP_BACK(5),
        GO_STANDBY(6),
        DISMISS_OVERLAY(7),
        CONFIRM_DIALOG(8),
        SELECT_CONTEXT_OPTION(9),
        NAVIGATE_MESSAGING_ITEM(10),
        NAVIGATE_CALL_REGISTER_ITEM(11),
        ACTIVATE_PROFILE(12),
        NAVIGATE_MEDIA_ITEM(13),
        NAVIGATE_ORGANISER_ITEM(14),
        NAVIGATE_WEB_ITEM(15),
        ACTIVATE_SHORTCUT(16);

        companion object {
            fun fromId(id: Int): UiActionType = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    enum class UiOverlayType(val id: Int) {
        NONE(0),
        CONTEXT_MENU(1),
        DIALOG(2);

        companion object {
            fun fromId(id: Int): UiOverlayType = entries.firstOrNull { it.id == id } ?: NONE
        }
    }

    data class UiSoftkeys(
        val left: String,
        val center: String,
        val right: String
    )

    data class UiActionResult(
        val type: UiActionType,
        val selectedIndex: Int,
        val targetRoute: String = ""
    )

    private data class JvmUiFrame(
        val routeKey: String,
        val title: String,
        val leftSoft: String,
        val centerSoft: String,
        val rightSoft: String,
        var selectedIndex: Int = 0,
        var itemCount: Int = 0
    )

    private val defaultMainMenuVisibleCount = 19
    private val jvmMainMenuRoutes = listOf(
        "messaging_home",
        "mail_home",
        "contacts_list",
        "call_register_home",
        "gallery_home",
        "file_manager",
        "media_home",
        "organiser_home",
        "calendar_month",
        "calculator",
        "applications_home",
        "alarm_clock",
        "camera_app",
        "web_home",
        "settings_home",
        "music_player",
        "fm_radio",
        "voice_recorder",
        "notes_list",
        "sim_services"
    )

    private val jvmSettingsHomeRoutes = listOf(
        "profiles_list",
        "tones_settings",
        "display_settings",
        "date_time_settings",
        "shortcuts_settings",
        "connectivity_settings",
        "location_settings",
        "call_settings",
        "dual_sim_settings",
        "phone_settings",
        "enhancements_settings",
        "config_settings",
        "security_settings",
        "accessibility_settings",
        "emergency_alerts_settings",
        "permission_manager",
        "memory_status",
        "device_info",
        "restore_factory"
    )

    private val jvmUiBackstack = mutableListOf(
        JvmUiFrame(
            routeKey = "standby",
            title = "Standby",
            leftSoft = "Go to",
            centerSoft = "Menu",
            rightSoft = "Names",
            selectedIndex = 0,
            itemCount = 0
        )
    )
    private var jvmUiMainMenuIsGrid = true

    private val jvmMessagingHomeRoutes = listOf(
        "message_compose_sms",
        "message_folder_inbox",
        "message_folder_sent",
        "message_folder_drafts",
        "message_folder_outbox",
        "message_folder_saved",
        "message_compose_mms",
        "message_compose_audio",
        "mail_home",
        "message_compose_flash",
        "instant_messaging",
        "voice_mailbox",
        "message_templates",
        "service_commands",
        "message_settings"
    )

    private val jvmCallRegisterHomeRoutes = listOf(
        "call_log_missed",
        "call_log_received",
        "call_log_dialled",
        "call_timers",
        "data_counters",
        "message_log",
        "positioning_log"
    )

    private val jvmProfileIds = listOf(
        "general",
        "silent",
        "meeting",
        "outdoor",
        "pager"
    )

    private val jvmMediaHomeRoutes = listOf(
        "camera_app",
        "video_recorder",
        "music_player",
        "equalizer_settings",
        "fm_radio",
        "voice_recorder"
    )

    private val jvmOrganiserHomeRoutes = listOf(
        "to_do_list",
        "notes_list",
        "countdown_timer",
        "stopwatch",
        "toggle_flashlight"
    )

    private val jvmWebHomeRoutes = listOf(
        "browser_address_bar",
        "web_browser_view",
        "bookmarks_list",
        "browser_history",
        "browser_downloads",
        "browser_tabs",
        "browser_settings",
        "clear_browsing_data"
    )

    private val jvmShortcutIds = listOf(
        "create_sms",
        "contacts",
        "alarms",
        "calculator",
        "camera",
        "music",
        "radio",
        "notes",
        "bluetooth",
        "profiles",
        "browser",
        "flashlight"
    )

    private var jvmUiOverlayType = UiOverlayType.NONE
    private var jvmUiContextMenuIndex = 0
    private var jvmUiContextMenuCount = 0
    private var jvmUiDialogIsConfirm = false
    private var jvmUiDialogConfirmOnRight = false
    private var jvmUiDialogTitle = ""

    private fun jvmUiDefaultSoftkeys(routeKey: String): UiSoftkeys = when (routeKey) {
        "standby" -> UiSoftkeys("Go to", "Menu", "Names")
        "main_menu" -> UiSoftkeys("Options", "Select", "Back")
        "settings_home" -> UiSoftkeys("Select", "Open", "Back")
        "profiles_list" -> UiSoftkeys("Options", "Activate", "Back")
        "profile_edit" -> UiSoftkeys("Save", "Change", "Back")
        "emergency_alerts_settings", "accessibility_settings", "enhancements_settings" ->
            UiSoftkeys("Select", "Toggle", "Back")
        "theme_picker", "wallpaper_picker" -> UiSoftkeys("Options", "Apply", "Back")
        "device_info", "contact_memory", "positioning_log" -> UiSoftkeys("", "", "Back")
        "contacts_list", "contact_groups" -> UiSoftkeys("Options", "View", "Back")
        "contact_detail", "voice_mailbox" -> UiSoftkeys("Options", "Call", "Back")
        "speed_dial" -> UiSoftkeys("Assign", "Assign", "Back")
        "business_card", "message_send_to", "service_commands", "instant_messaging" ->
            UiSoftkeys("Options", "Send", "Back")
        "messaging_home", "call_register_home", "message_settings" ->
            UiSoftkeys("Options", "Select", "Back")
        "mail_home" -> UiSoftkeys("Options", "Open", "Back")
        "email_settings" -> UiSoftkeys("Options", "Edit", "Back")
        "message_read" -> UiSoftkeys("Options", "Reply", "Back")
        "message_templates" -> UiSoftkeys("Options", "Use", "Back")
        "call_timers", "data_counters" -> UiSoftkeys("Reset", "Reset", "Back")
        "message_log", "permission_history" -> UiSoftkeys("Clear", "", "Back")
        // Phase 3 softkeys matching S40Screen.kt
        "go_to_shortcuts", "sim_services" -> UiSoftkeys("Options", "Select", "Back")
        "dialer" -> UiSoftkeys("Options", "Call", "Clear")
        "active_call" -> UiSoftkeys("Options", "Mute", "Loudsp.")
        "emergency_alerts_history" -> UiSoftkeys("Clear", "OK", "Back")
        "gallery_home", "gallery_folder", "file_manager", "file_manager_folder",
        "calendar_month", "notes_list", "applications_home", "app_category",
        "web_browser_view", "bookmarks_list", "browser_downloads", "browser_tabs" ->
            UiSoftkeys("Options", "Open", "Back")
        "file_detail" -> UiSoftkeys("Options", "Zoom+", "Back")
        "image_editor" -> UiSoftkeys("Options", "Apply", "Back")
        "slideshow", "video_player" -> UiSoftkeys("Options", "Pause", "Back")
        "media_home", "organiser_home", "web_home" -> UiSoftkeys("Select", "Open", "Back")
        "camera_app" -> UiSoftkeys("Options", "Capture", "Back")
        "video_recorder", "voice_recorder" -> UiSoftkeys("Options", "Record", "Back")
        "music_player", "fm_radio" -> UiSoftkeys("Options", "Play", "Back")
        "equalizer_settings" -> UiSoftkeys("Select", "Apply", "Back")
        "alarm_clock", "to_do_list" -> UiSoftkeys("Options", "Toggle", "Back")
        "note_edit" -> UiSoftkeys("Options", "Save", "Back")
        "calculator" -> UiSoftkeys("Options", "=", "Back")
        "countdown_timer", "stopwatch" -> UiSoftkeys("Options", "Start", "Back")
        "j2me_runner" -> UiSoftkeys("Options", "Action", "Pause")
        "j2me_installer" -> UiSoftkeys("Options", "Install", "Back")
        "j2me_compat_report", "browser_page_info" -> UiSoftkeys("", "", "Back")
        "app_permission_detail" -> UiSoftkeys("Options", "Change", "Back")
        "browser_address_bar" -> UiSoftkeys("Options", "Go", "Back")
        "browser_settings" -> UiSoftkeys("Select", "Toggle", "Back")
        "call_divert_settings", "call_barring_settings", "access_codes_settings", "boot_settings" ->
            UiSoftkeys("Select", "Change", "Back")
        "wifi_hotspot" -> UiSoftkeys("Options", "Open", "Back")
        "wifi_manager" -> UiSoftkeys("Options", "Select", "Back")
        "wifi_networks" -> UiSoftkeys("Options", "Connect", "Back")
        else -> UiSoftkeys("Select", "Select", "Back")
    }

    private fun jvmEnsureUiStandby() {
        if (jvmUiBackstack.isEmpty()) {
            jvmUiBackstack.add(JvmUiFrame("standby", "Standby", "Go to", "Menu", "Names", 0, 0))
        }
    }

    fun uiResetToStandby() {
        jvmUiBackstack.clear()
        jvmUiBackstack.add(JvmUiFrame("standby", "Standby", "Go to", "Menu", "Names", 0, 0))
        jvmUiOverlayType = UiOverlayType.NONE
        jvmUiContextMenuIndex = 0
        jvmUiContextMenuCount = 0
        jvmUiDialogIsConfirm = false
        jvmUiDialogConfirmOnRight = false
        jvmUiDialogTitle = ""
        if (nativeLoaded) nativeUiResetToStandby()
    }

    fun uiPushScreen(
        routeKey: String,
        title: String = "",
        leftSoft: String = "",
        centerSoft: String = "",
        rightSoft: String = "Back",
        itemCount: Int = 0,
        initialIndex: Int = 0
    ) {
        if (jvmUiOverlayType == UiOverlayType.CONTEXT_MENU) {
            jvmUiOverlayType = UiOverlayType.NONE
            jvmUiContextMenuIndex = 0
            jvmUiContextMenuCount = 0
        }
        val safeRoute = routeKey.ifBlank { "unknown" }
        val defaults = jvmUiDefaultSoftkeys(safeRoute)
        val safeCount = itemCount.coerceAtLeast(0)
        val safeIdx = if (safeCount > 0) initialIndex.coerceIn(0, safeCount - 1) else initialIndex.coerceAtLeast(0)
        jvmUiBackstack.add(
            JvmUiFrame(
                routeKey = safeRoute,
                title = title,
                leftSoft = leftSoft.ifEmpty { defaults.left },
                centerSoft = centerSoft.ifEmpty { defaults.center },
                rightSoft = rightSoft.ifEmpty { defaults.right },
                selectedIndex = safeIdx,
                itemCount = safeCount
            )
        )
        if (nativeLoaded) {
            nativeUiPushScreen(safeRoute, title, leftSoft, centerSoft, rightSoft, safeCount, safeIdx)
        }
    }

    fun uiReplaceTop(
        routeKey: String,
        title: String = "",
        leftSoft: String = "",
        centerSoft: String = "",
        rightSoft: String = "Back",
        itemCount: Int = 0,
        initialIndex: Int = 0
    ) {
        if (jvmUiOverlayType == UiOverlayType.CONTEXT_MENU) {
            jvmUiOverlayType = UiOverlayType.NONE
            jvmUiContextMenuIndex = 0
            jvmUiContextMenuCount = 0
        }
        val safeRoute = routeKey.ifBlank { "unknown" }
        val defaults = jvmUiDefaultSoftkeys(safeRoute)
        val safeCount = itemCount.coerceAtLeast(0)
        val safeIdx = if (safeCount > 0) initialIndex.coerceIn(0, safeCount - 1) else initialIndex.coerceAtLeast(0)
        if (jvmUiBackstack.isNotEmpty()) {
            jvmUiBackstack.removeAt(jvmUiBackstack.lastIndex)
        }
        jvmUiBackstack.add(
            JvmUiFrame(
                routeKey = safeRoute,
                title = title,
                leftSoft = leftSoft.ifEmpty { defaults.left },
                centerSoft = centerSoft.ifEmpty { defaults.center },
                rightSoft = rightSoft.ifEmpty { defaults.right },
                selectedIndex = safeIdx,
                itemCount = safeCount
            )
        )
        if (nativeLoaded) {
            nativeUiReplaceTop(safeRoute, title, leftSoft, centerSoft, rightSoft, safeCount, safeIdx)
        }
    }

    fun uiPopBack(): Boolean {
        if (nativeLoaded) {
            val popped = nativeUiPopBack()
            if (popped) {
                if (jvmUiOverlayType == UiOverlayType.CONTEXT_MENU) {
                    jvmUiOverlayType = UiOverlayType.NONE
                    jvmUiContextMenuIndex = 0
                    jvmUiContextMenuCount = 0
                }
                if (jvmUiBackstack.size > 1) jvmUiBackstack.removeAt(jvmUiBackstack.lastIndex)
            }
            return popped
        }
        if (jvmUiBackstack.size <= 1) return false
        if (jvmUiOverlayType == UiOverlayType.CONTEXT_MENU) {
            jvmUiOverlayType = UiOverlayType.NONE
            jvmUiContextMenuIndex = 0
            jvmUiContextMenuCount = 0
        }
        jvmUiBackstack.removeAt(jvmUiBackstack.lastIndex)
        return true
    }

    fun uiPopToStandby() {
        uiResetToStandby()
    }

    fun uiSetSelectedIndex(index: Int) {
        jvmEnsureUiStandby()
        val top = jvmUiBackstack.last()
        top.selectedIndex = if (top.itemCount > 0) index.coerceIn(0, top.itemCount - 1) else index.coerceAtLeast(0)
        if (nativeLoaded) nativeUiSetSelectedIndex(index)
    }

    fun uiSetItemCount(count: Int) {
        jvmEnsureUiStandby()
        val top = jvmUiBackstack.last()
        top.itemCount = count.coerceAtLeast(0)
        if (top.itemCount > 0 && top.selectedIndex >= top.itemCount) {
            top.selectedIndex = top.itemCount - 1
        }
        if (nativeLoaded) nativeUiSetItemCount(count)
    }

    fun uiSetMainMenuGridMode(isGrid: Boolean) {
        jvmUiMainMenuIsGrid = isGrid
        if (nativeLoaded) nativeUiSetMainMenuGridMode(isGrid)
    }

    fun uiMoveSelection(delta: Int, itemCount: Int = 0, wrap: Boolean = true): Int {
        if (nativeLoaded) return nativeUiMoveSelection(delta, itemCount, wrap)
        jvmEnsureUiStandby()
        val top = jvmUiBackstack.last()
        val count = if (itemCount > 0) itemCount else top.itemCount
        if (count <= 0) {
            top.selectedIndex = 0
            return 0
        }
        top.itemCount = count
        val cur = top.selectedIndex.coerceIn(0, count - 1)
        val raw = cur + delta
        val next = if (wrap) ((raw % count) + count) % count else raw.coerceIn(0, count - 1)
        top.selectedIndex = next
        return next
    }

    fun uiMoveGrid3(currentIdx: Int, size: Int, key: UiKey): Int {
        if (nativeLoaded) return nativeUiMoveGrid3(currentIdx, size, key.id)
        if (size <= 0) return 0
        val cur = currentIdx.coerceIn(0, size - 1)
        val cols = 3
        val lastRowStart = ((size - 1) / cols) * cols
        return when (key) {
            UiKey.LEFT -> if (cur > 0) cur - 1 else size - 1
            UiKey.RIGHT -> if (cur < size - 1) cur + 1 else 0
            UiKey.UP -> {
                if (cur - cols >= 0) cur - cols
                else {
                    val col = cur % cols
                    val target = lastRowStart + col
                    if (target < size) target else (lastRowStart - cols + col).coerceAtLeast(0)
                }
            }
            UiKey.DOWN -> {
                if (cur + cols < size) cur + cols
                else if (cur / cols < lastRowStart / cols) size - 1
                else cur % cols
            }
            else -> cur
        }
    }

    fun uiHandleKey(key: UiKey, itemCount: Int = 0): UiActionResult {
        if (nativeLoaded) {
            val arr = nativeUiHandleKey(key.id, itemCount)
            if (arr != null && arr.size >= 3) {
                return UiActionResult(
                    type = UiActionType.fromId(arr[0].toIntOrNull() ?: 0),
                    selectedIndex = arr[1].toIntOrNull() ?: 0,
                    targetRoute = arr[2]
                )
            }
        }
        if (jvmUiOverlayType != UiOverlayType.NONE) {
            return uiHandleOverlayKey(key)
        }
        jvmEnsureUiStandby()
        val top = jvmUiBackstack.last()
        if (itemCount > 0) top.itemCount = itemCount
        if (key == UiKey.END_POWER && top.routeKey != "standby") {
            uiResetToStandby()
            return UiActionResult(UiActionType.GO_STANDBY, 0, "standby")
        }
        return when (top.routeKey) {
            "standby" -> when (key) {
                UiKey.SELECT -> UiActionResult(UiActionType.OPEN_MAIN_MENU, top.selectedIndex, "main_menu")
                UiKey.SOFT_LEFT, UiKey.SOFT_RIGHT -> UiActionResult(UiActionType.ACTIVATE, top.selectedIndex)
                else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
            }
            "main_menu" -> {
                val count = if (top.itemCount > 0) top.itemCount else defaultMainMenuVisibleCount
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP, UiKey.DOWN, UiKey.LEFT, UiKey.RIGHT -> {
                        val nextIdx = if (jvmUiMainMenuIsGrid) {
                            uiMoveGrid3(top.selectedIndex, count, key).also { top.selectedIndex = it }
                        } else if (key == UiKey.UP || key == UiKey.LEFT) {
                            uiMoveSelection(-1, count, true)
                        } else {
                            uiMoveSelection(1, count, true)
                        }
                        UiActionResult(UiActionType.SELECTION_CHANGED, nextIdx)
                    }
                    UiKey.SELECT, UiKey.SOFT_LEFT ->
                        UiActionResult(UiActionType.ACTIVATE, top.selectedIndex, uiMainMenuRouteForIndex(top.selectedIndex))
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "settings_home" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmSettingsHomeRoutes.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmSettingsHomeRoutes.lastIndex)
                        UiActionResult(UiActionType.NAVIGATE_SETTINGS_ITEM, safe, uiSettingsHomeRouteForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "messaging_home" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmMessagingHomeRoutes.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmMessagingHomeRoutes.lastIndex)
                        UiActionResult(UiActionType.NAVIGATE_MESSAGING_ITEM, safe, uiMessagingHomeRouteForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "call_register_home" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmCallRegisterHomeRoutes.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmCallRegisterHomeRoutes.lastIndex)
                        UiActionResult(UiActionType.NAVIGATE_CALL_REGISTER_ITEM, safe, uiCallRegisterHomeRouteForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "profiles_list" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmProfileIds.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmProfileIds.lastIndex)
                        UiActionResult(UiActionType.ACTIVATE_PROFILE, safe, uiProfileIdForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "media_home" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmMediaHomeRoutes.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmMediaHomeRoutes.lastIndex)
                        UiActionResult(UiActionType.NAVIGATE_MEDIA_ITEM, safe, uiMediaHomeRouteForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "organiser_home" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmOrganiserHomeRoutes.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmOrganiserHomeRoutes.lastIndex)
                        UiActionResult(UiActionType.NAVIGATE_ORGANISER_ITEM, safe, uiOrganiserHomeRouteForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "web_home" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmWebHomeRoutes.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmWebHomeRoutes.lastIndex)
                        UiActionResult(UiActionType.NAVIGATE_WEB_ITEM, safe, uiWebHomeRouteForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            "go_to_shortcuts" -> {
                val count = if (top.itemCount > 0) top.itemCount else jvmShortcutIds.size
                when (key) {
                    UiKey.SOFT_RIGHT -> {
                        uiPopBack()
                        UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    }
                    UiKey.UP -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, count, true))
                    UiKey.DOWN -> UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, count, true))
                    UiKey.SELECT, UiKey.SOFT_LEFT -> {
                        val safe = top.selectedIndex.coerceIn(0, jvmShortcutIds.lastIndex)
                        UiActionResult(UiActionType.ACTIVATE_SHORTCUT, safe, uiShortcutIdForIndex(safe))
                    }
                    else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
            }
            else -> when {
                key == UiKey.SOFT_RIGHT -> {
                    if (uiPopBack()) UiActionResult(UiActionType.POP_BACK, uiCurrentSelectedIndex(), uiCurrentRoute())
                    else UiActionResult(UiActionType.NONE, top.selectedIndex)
                }
                key == UiKey.UP && top.itemCount > 0 ->
                    UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(-1, top.itemCount, true))
                key == UiKey.DOWN && top.itemCount > 0 ->
                    UiActionResult(UiActionType.SELECTION_CHANGED, uiMoveSelection(1, top.itemCount, true))
                key == UiKey.SELECT || key == UiKey.SOFT_LEFT ->
                    UiActionResult(UiActionType.ACTIVATE, top.selectedIndex)
                else -> UiActionResult(UiActionType.NONE, top.selectedIndex)
            }
        }
    }

    fun uiCurrentRoute(): String {
        if (nativeLoaded) return nativeUiCurrentRoute()
        jvmEnsureUiStandby()
        return jvmUiBackstack.last().routeKey
    }

    fun uiCurrentTitle(): String {
        if (nativeLoaded) return nativeUiCurrentTitle()
        jvmEnsureUiStandby()
        return jvmUiBackstack.last().title
    }

    fun uiCurrentSelectedIndex(): Int {
        if (nativeLoaded) return nativeUiCurrentSelectedIndex()
        jvmEnsureUiStandby()
        return jvmUiBackstack.last().selectedIndex
    }

    fun uiCurrentItemCount(): Int {
        if (nativeLoaded) return nativeUiCurrentItemCount()
        jvmEnsureUiStandby()
        return jvmUiBackstack.last().itemCount
    }

    fun uiBackstackDepth(): Int {
        if (nativeLoaded) return nativeUiBackstackDepth()
        jvmEnsureUiStandby()
        return jvmUiBackstack.size
    }

    fun uiCurrentSoftkeys(): UiSoftkeys {
        if (nativeLoaded) {
            val arr = nativeUiCurrentSoftkeys()
            if (arr != null && arr.size >= 3) return UiSoftkeys(arr[0], arr[1], arr[2])
        }
        if (jvmUiOverlayType == UiOverlayType.DIALOG) {
            return if (jvmUiDialogConfirmOnRight) {
                UiSoftkeys("Cancel", if (jvmUiDialogIsConfirm) "OK" else "", "OK")
            } else {
                val okLabel = if (jvmUiDialogIsConfirm) "Yes" else "OK"
                UiSoftkeys(okLabel, okLabel, "Cancel")
            }
        }
        if (jvmUiOverlayType == UiOverlayType.CONTEXT_MENU) {
            return UiSoftkeys("Select", "Select", "Back")
        }
        jvmEnsureUiStandby()
        val top = jvmUiBackstack.last()
        return UiSoftkeys(top.leftSoft, top.centerSoft, top.rightSoft)
    }

    fun uiBackstackRoutes(): List<String> {
        if (nativeLoaded) {
            nativeUiBackstackRoutes()?.let { return it.toList() }
        }
        jvmEnsureUiStandby()
        return jvmUiBackstack.map { it.routeKey }
    }

    fun uiMainMenuRouteForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiMainMenuRouteForIndex(index)
        return jvmMainMenuRoutes[index.coerceIn(0, jvmMainMenuRoutes.lastIndex)]
    }

    fun uiSettingsHomeRouteForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiSettingsHomeRouteForIndex(index)
        return jvmSettingsHomeRoutes[index.coerceIn(0, jvmSettingsHomeRoutes.lastIndex)]
    }

    fun uiOpenContextMenu(itemCount: Int, initialIndex: Int = 0) {
        if (itemCount <= 0) {
            uiCloseContextMenu()
            return
        }
        jvmUiOverlayType = UiOverlayType.CONTEXT_MENU
        jvmUiContextMenuCount = itemCount
        jvmUiContextMenuIndex = initialIndex.coerceIn(0, itemCount - 1)
        if (nativeLoaded) nativeUiOpenContextMenu(itemCount, jvmUiContextMenuIndex)
    }

    fun uiCloseContextMenu() {
        if (jvmUiOverlayType == UiOverlayType.CONTEXT_MENU) jvmUiOverlayType = UiOverlayType.NONE
        jvmUiContextMenuIndex = 0
        jvmUiContextMenuCount = 0
        if (nativeLoaded) nativeUiCloseContextMenu()
    }

    fun uiOpenDialog(isConfirm: Boolean, confirmOnRight: Boolean = false, title: String = "") {
        jvmUiOverlayType = UiOverlayType.DIALOG
        jvmUiContextMenuIndex = 0
        jvmUiContextMenuCount = 0
        jvmUiDialogIsConfirm = isConfirm
        jvmUiDialogConfirmOnRight = confirmOnRight
        jvmUiDialogTitle = title
        if (nativeLoaded) nativeUiOpenDialog(isConfirm, confirmOnRight, title)
    }

    fun uiCloseDialog() {
        if (jvmUiOverlayType == UiOverlayType.DIALOG) jvmUiOverlayType = UiOverlayType.NONE
        jvmUiDialogIsConfirm = false
        jvmUiDialogConfirmOnRight = false
        jvmUiDialogTitle = ""
        if (nativeLoaded) nativeUiCloseDialog()
    }

    fun uiActiveOverlay(): UiOverlayType {
        if (nativeLoaded) return UiOverlayType.fromId(nativeUiActiveOverlay())
        return jvmUiOverlayType
    }

    fun uiContextMenuIndex(): Int {
        if (nativeLoaded) return nativeUiContextMenuIndex()
        return jvmUiContextMenuIndex
    }

    fun uiContextMenuCount(): Int {
        if (nativeLoaded) return nativeUiContextMenuCount()
        return jvmUiContextMenuCount
    }

    fun uiHandleOverlayKey(key: UiKey): UiActionResult {
        if (nativeLoaded) {
            val arr = nativeUiHandleOverlayKey(key.id)
            if (arr != null && arr.size >= 3) {
                return UiActionResult(
                    type = UiActionType.fromId(arr[0].toIntOrNull() ?: 0),
                    selectedIndex = arr[1].toIntOrNull() ?: 0,
                    targetRoute = arr[2]
                )
            }
        }
        if (jvmUiOverlayType == UiOverlayType.DIALOG) {
            if (key == UiKey.END_POWER) {
                uiCloseDialog()
                return UiActionResult(UiActionType.DISMISS_OVERLAY, 0, "dialog")
            }
            return if (jvmUiDialogConfirmOnRight) {
                when (key) {
                    UiKey.SOFT_LEFT -> {
                        uiCloseDialog()
                        UiActionResult(UiActionType.DISMISS_OVERLAY, 0, "dialog")
                    }
                    UiKey.SOFT_RIGHT, UiKey.SELECT -> {
                        uiCloseDialog()
                        UiActionResult(UiActionType.CONFIRM_DIALOG, 0, "dialog")
                    }
                    else -> UiActionResult(UiActionType.NONE, 0, "dialog")
                }
            } else {
                when (key) {
                    UiKey.SOFT_LEFT, UiKey.SELECT -> {
                        uiCloseDialog()
                        UiActionResult(UiActionType.CONFIRM_DIALOG, 0, "dialog")
                    }
                    UiKey.SOFT_RIGHT -> {
                        uiCloseDialog()
                        UiActionResult(UiActionType.DISMISS_OVERLAY, 0, "dialog")
                    }
                    else -> UiActionResult(UiActionType.NONE, 0, "dialog")
                }
            }
        }
        if (jvmUiOverlayType == UiOverlayType.CONTEXT_MENU) {
            if (jvmUiContextMenuCount <= 0) {
                uiCloseContextMenu()
                return UiActionResult(UiActionType.DISMISS_OVERLAY, 0, "context_menu")
            }
            return when (key) {
                UiKey.UP -> {
                    jvmUiContextMenuIndex = (jvmUiContextMenuIndex - 1 + jvmUiContextMenuCount) % jvmUiContextMenuCount
                    UiActionResult(UiActionType.SELECTION_CHANGED, jvmUiContextMenuIndex, "context_menu")
                }
                UiKey.DOWN -> {
                    jvmUiContextMenuIndex = (jvmUiContextMenuIndex + 1) % jvmUiContextMenuCount
                    UiActionResult(UiActionType.SELECTION_CHANGED, jvmUiContextMenuIndex, "context_menu")
                }
                UiKey.SELECT, UiKey.SOFT_LEFT -> {
                    val chosen = jvmUiContextMenuIndex.coerceIn(0, jvmUiContextMenuCount - 1)
                    uiCloseContextMenu()
                    UiActionResult(UiActionType.SELECT_CONTEXT_OPTION, chosen, "context_menu")
                }
                UiKey.SOFT_RIGHT -> {
                    uiCloseContextMenu()
                    UiActionResult(UiActionType.DISMISS_OVERLAY, 0, "context_menu")
                }
                UiKey.END_POWER -> {
                    uiResetToStandby()
                    UiActionResult(UiActionType.GO_STANDBY, 0, "standby")
                }
                else -> UiActionResult(UiActionType.NONE, jvmUiContextMenuIndex, "context_menu")
            }
        }
        return UiActionResult(UiActionType.NONE, 0, "")
    }

    fun uiMessagingHomeRouteForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiMessagingHomeRouteForIndex(index)
        return jvmMessagingHomeRoutes[index.coerceIn(0, jvmMessagingHomeRoutes.lastIndex)]
    }

    fun uiCallRegisterHomeRouteForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiCallRegisterHomeRouteForIndex(index)
        return jvmCallRegisterHomeRoutes[index.coerceIn(0, jvmCallRegisterHomeRoutes.lastIndex)]
    }

    fun uiProfileIdForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiProfileIdForIndex(index)
        return jvmProfileIds[index.coerceIn(0, jvmProfileIds.lastIndex)]
    }

    fun uiMediaHomeRouteForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiMediaHomeRouteForIndex(index)
        return jvmMediaHomeRoutes[index.coerceIn(0, jvmMediaHomeRoutes.lastIndex)]
    }

    fun uiOrganiserHomeRouteForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiOrganiserHomeRouteForIndex(index)
        return jvmOrganiserHomeRoutes[index.coerceIn(0, jvmOrganiserHomeRoutes.lastIndex)]
    }

    fun uiWebHomeRouteForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiWebHomeRouteForIndex(index)
        return jvmWebHomeRoutes[index.coerceIn(0, jvmWebHomeRoutes.lastIndex)]
    }

    fun uiShortcutIdForIndex(index: Int): String {
        if (nativeLoaded) return nativeUiShortcutIdForIndex(index)
        return jvmShortcutIds[index.coerceIn(0, jvmShortcutIds.lastIndex)]
    }

    fun uiStatusSummary(): String {
        if (nativeLoaded) return nativeUiStatusSummary()
        val base = "${uiCurrentRoute()}[idx=${uiCurrentSelectedIndex()}/${uiCurrentItemCount()},depth=${uiBackstackDepth()}]"
        return when (jvmUiOverlayType) {
            UiOverlayType.CONTEXT_MENU -> "$base|ov=menu[$jvmUiContextMenuIndex/$jvmUiContextMenuCount]"
            UiOverlayType.DIALOG -> "$base|ov=dlg"
            UiOverlayType.NONE -> base
        }
    }

    /**
     * Renders the canonical Nokia Series 40 UI screen directly into an ARGB_8888 Bitmap
     * using the pure C++20 pixel framebuffer renderer (libnokia_os.so).
     * Returns false cleanly when the native library is not loaded (e.g., JVM unit tests).
     */
    fun uiRenderFramebuffer(
        bitmap: Bitmap,
        accentArgb: Int,
        headerArgb: Int,
        screenBgArgb: Int,
        textPrimaryArgb: Int,
        textSecondaryArgb: Int,
        clockText: String,
        dateText: String,
        operatorName: String,
        profileLabel: String,
        signalBars: Int,
        batteryPercent: Int,
        charging: Boolean,
        silent: Boolean,
        torchOn: Boolean,
        unreadCount: Int,
        mode: Int = 0,
        headerTitle: String = "",
        headerBadge: String = "",
        softLeft: String = "",
        softCenter: String = "",
        softRight: String = "",
        selectedIndex: Int = -1,
        activeRowIndex: Int = -1,
        showRadioDots: Boolean = false,
        showMainMenuIcons: Boolean = false,
        rowLabels: Array<String> = emptyArray(),
        rowValues: Array<String> = emptyArray(),
        contextLabels: Array<String> = emptyArray(),
        bodyText: String = "",
        dialogMessage: String = "",
        heroValue: String = "",
        heroSub: String = "",
        heroStatus: String = "",
        heroDarkSurface: Boolean = false,
        extraInts: IntArray = IntArray(12) { if (it == 0) -1 else 0 },
        j2meBitmap: Bitmap? = null,
        rowIcons: IntArray? = null,
        rowBarPercents: IntArray? = null,
        wallpaperBitmap: Bitmap? = null,
        rowSubtitles: Array<String>? = null
    ): Boolean {
        if (!nativeLoaded) return false
        return nativeUiRenderFramebuffer(
            bitmap,
            accentArgb,
            headerArgb,
            screenBgArgb,
            textPrimaryArgb,
            textSecondaryArgb,
            clockText,
            dateText,
            operatorName,
            profileLabel,
            signalBars,
            batteryPercent,
            charging,
            silent,
            torchOn,
            unreadCount,
            mode,
            headerTitle,
            headerBadge,
            softLeft,
            softCenter,
            softRight,
            selectedIndex,
            activeRowIndex,
            showRadioDots,
            showMainMenuIcons,
            rowLabels,
            rowValues,
            contextLabels,
            bodyText,
            dialogMessage,
            heroValue,
            heroSub,
            heroStatus,
            heroDarkSurface,
            extraInts,
            j2meBitmap,
            rowIcons,
            rowBarPercents,
            wallpaperBitmap,
            rowSubtitles
        )
    }
}
