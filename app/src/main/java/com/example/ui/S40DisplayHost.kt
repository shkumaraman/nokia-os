package com.example.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import com.example.data.FileItemEntity
import com.example.ui.theme.S40Mono
import com.example.engine.EditorTool
import com.example.platform.S40FilePicker
import com.example.platform.S40PickKind
import com.example.engine.FileStorageEngine
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AlarmEntity
import com.example.data.CalendarEventEntity
import com.example.engine.S40Settings
import com.example.model.ContextOption
import com.example.model.S40BootState
import com.example.model.S40Dialog
import com.example.model.S40Key
import com.example.model.S40ProfileId
import com.example.model.S40Screen
import com.example.model.SymbolPickerState
import com.example.model.stringsFor
import androidx.compose.runtime.collectAsState
import com.example.engine.MediaMetadataCache
import com.example.ui.screens.CameraViewfinderScreen
import com.example.ui.screens.FileDetailScreen
import com.example.ui.screens.GalleryGridScreen
import com.example.ui.screens.ImageEditorScreen
import com.example.ui.screens.NokiaVideoSurfaceView
import com.example.ui.screens.SlideshowScreen
import com.example.ui.screens.buildMainMenuItems
import com.example.nativeos.NokiaNativeBridge
import com.example.browser.NokiaBrowserFacade
import com.example.browser.ui.NokiaWebViewportScreen
import com.example.engine.SandboxPermission
import com.example.viewmodel.FileSortMode
import com.example.viewmodel.MusicSortMode
import com.example.viewmodel.S40ViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun S40DisplayHost(vm: S40ViewModel) {
    val bootState by vm.bootState.collectAsStateWithLifecycle()
    val bootIsFast by vm.bootIsFast.collectAsStateWithLifecycle()
    val bootStatusText by vm.bootStatusText.collectAsStateWithLifecycle()
    val recoverySelectedIdx by vm.recoverySelectedIdx.collectAsStateWithLifecycle()
    val crashSummary by vm.crashSummary.collectAsStateWithLifecycle()
    val bootFailureCount by vm.bootFailureCount.collectAsStateWithLifecycle()
    val recoveryDiagnosticText by vm.recoveryDiagnosticText.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val screen by vm.currentScreen.collectAsStateWithLifecycle()
    val selectedIndex by vm.selectedIndex.collectAsStateWithLifecycle()
    val keyguardLocked by vm.keyguardLocked.collectAsStateWithLifecycle()
    val lockedEmergencyBuf by vm.lockedEmergencyBuffer.collectAsStateWithLifecycle()
    val torchOn by vm.torchEnabled.collectAsStateWithLifecycle()
    val nowMillis by vm.nowMillis.collectAsStateWithLifecycle()
    val contextMenu by vm.contextMenu.collectAsStateWithLifecycle()
    val contextMenuIdx by vm.contextMenuIdx.collectAsStateWithLifecycle()
    val dialog by vm.dialog.collectAsStateWithLifecycle()
    val dialogInput by vm.dialogInput.collectAsStateWithLifecycle()
    val dialogTimeAmPm by vm.dialogTimeAmPm.collectAsStateWithLifecycle()
    val storageRevision by vm.storageRevision.collectAsStateWithLifecycle()
    val fileClipboard by vm.fileClipboard.collectAsStateWithLifecycle()
    var activeFileStorage by remember { mutableStateOf("Phone") }
    val pendingPerm by vm.pendingPermission.collectAsStateWithLifecycle()
    val selectedPermIdx by vm.selectedPermissionIdx.collectAsStateWithLifecycle()
    val usbState by vm.usbState.collectAsStateWithLifecycle()
    val usbPromptVisible by vm.usbPromptVisible.collectAsStateWithLifecycle()
    val usbSessionMode by vm.usbSessionMode.collectAsStateWithLifecycle()
    val shareSheetRequest by vm.shareSheetRequest.collectAsStateWithLifecycle()
    val shareSheetPickingContact by vm.shareSheetPickingContact.collectAsStateWithLifecycle()
    val shareSheetIdx by vm.shareSheetIdx.collectAsStateWithLifecycle()
    val progressOverlay by vm.progressOverlay.collectAsStateWithLifecycle()
    val simPicker by vm.simPickerPrompt.collectAsStateWithLifecycle()
    val symbolPicker by vm.symbolPicker.collectAsStateWithLifecycle()
    val inCall by vm.inCall.collectAsStateWithLifecycle()
    val activeEmergencyAlert by vm.activeEmergencyAlert.collectAsStateWithLifecycle()
    val emergencyAlertHistory by vm.emergencyAlertHistory.collectAsStateWithLifecycle()
    val imageEditState by vm.imageEditState.collectAsStateWithLifecycle()
    val slideshowState by vm.slideshowState.collectAsStateWithLifecycle()
    val ringingAlarm by vm.ringingAlarm.collectAsStateWithLifecycle()
    val powerOffAlarmBootPrompt by vm.powerOffAlarmBootPrompt.collectAsStateWithLifecycle()
    val dialBuffer by vm.dialBuffer.collectAsStateWithLifecycle()

    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val callLogs by vm.callLogs.collectAsStateWithLifecycle()
    val files by vm.files.collectAsStateWithLifecycle()
    val events by vm.calendarEvents.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val browserDownloads by vm.browserDownloads.collectAsStateWithLifecycle()
    val j2meApps by vm.j2meApps.collectAsStateWithLifecycle()
    val permRecords by vm.permissionRecords.collectAsStateWithLifecycle()
    val permLogs by vm.permissionLogs.collectAsStateWithLifecycle()
    val j2meSnap by vm.j2meSnapshot.collectAsStateWithLifecycle()
    val j2meVmFrame by vm.j2meVmFrameBitmap.collectAsStateWithLifecycle()
    val j2meVmUi by vm.j2meVmUiState.collectAsStateWithLifecycle()
    val fileSortMode by vm.fileSortMode.collectAsStateWithLifecycle()
    val musicSortMode by vm.musicSortMode.collectAsStateWithLifecycle()
    val fileSearchQuery by vm.fileSearchQuery.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val playlistTracks by vm.playlistTracks.collectAsStateWithLifecycle()
    val contextSoftkeys by vm.contextSoftkeys.collectAsStateWithLifecycle()
    val metaCacheVersion by MediaMetadataCache.cacheVersion.collectAsState()
    val installOverlay by vm.installOverlay.collectAsStateWithLifecycle()
    val media by vm.mediaState.collectAsStateWithLifecycle()
    val org by vm.organizerState.collectAsStateWithLifecycle()
    val ussdCode by vm.ussdCode.collectAsStateWithLifecycle()
    val textBuf by vm.textBuffer.collectAsStateWithLifecycle()
    val composeRec by vm.composeRecipient.collectAsStateWithLifecycle()
    val composeSubj by vm.composeSubject.collectAsStateWithLifecycle()
    val composeAttachment by vm.composeAttachment.collectAsStateWithLifecycle()
    val composeAttachments by vm.composeAttachments.collectAsStateWithLifecycle()
    val composeFocusRec by vm.composeFocusRecipient.collectAsStateWithLifecycle()
    val composeFocusRow by vm.composeFocusRow.collectAsStateWithLifecycle()
    val composeForcedMms by vm.composeForcedMms.collectAsStateWithLifecycle()
    val inputMode by vm.inputMode.collectAsStateWithLifecycle()
    val t9Digits by vm.t9Digits.collectAsStateWithLifecycle()
    val t9Cands by vm.t9Candidates.collectAsStateWithLifecycle()
    val t9Idx by vm.t9CandidateIdx.collectAsStateWithLifecycle()
    val browserAddressEditor by vm.browserAddressEditor.collectAsStateWithLifecycle()
    val browserUrl by vm.browserUrl.collectAsStateWithLifecycle()
    val browserLoadUrlEvent by vm.browserLoadUrlEvent.collectAsStateWithLifecycle()
    val browserTabs by vm.browserTabs.collectAsStateWithLifecycle()
    val browserPageInfo by vm.browserPageInfo.collectAsStateWithLifecycle()
    val browserFocusHighlight by vm.browserFocusHighlight.collectAsStateWithLifecycle()
    val browserClickEvent by vm.browserClickEvent.collectAsStateWithLifecycle()
    val browserScrollDelta by vm.browserScrollDelta.collectAsStateWithLifecycle()
    val browserScrollEdgeEvent by vm.browserScrollEdgeEvent.collectAsStateWithLifecycle()
    val browserBackEvent by vm.browserBackEvent.collectAsStateWithLifecycle()
    val browserForwardEvent by vm.browserForwardEvent.collectAsStateWithLifecycle()
    val browserReloadEvent by vm.browserReloadEvent.collectAsStateWithLifecycle()
    val browserStopEvent by vm.browserStopEvent.collectAsStateWithLifecycle()
    val browserInjectTextEvent by vm.browserInjectTextEvent.collectAsStateWithLifecycle()
    val bodyEditorState by vm.bodyEditorState.collectAsStateWithLifecycle()
    val recipientEditorState by vm.recipientEditorState.collectAsStateWithLifecycle()
    val addressEditorState by vm.addressEditorState.collectAsStateWithLifecycle()
    val browserPointerState by vm.browserPointerState.collectAsStateWithLifecycle()
    val browserSelectionState by vm.browserSelectionState.collectAsStateWithLifecycle()
    val browserReadSelectionEvent by vm.browserReadSelectionEvent.collectAsStateWithLifecycle()
    val browserPastePageEvent by vm.browserPastePageEvent.collectAsStateWithLifecycle()
    val browserInspectPointerEvent by vm.browserInspectPointerEvent.collectAsStateWithLifecycle()
    val browserFocusInputEvent by vm.browserFocusInputEvent.collectAsStateWithLifecycle()
    val browserUrlBarFocused by vm.browserUrlBarFocused.collectAsStateWithLifecycle()
    val contactSearch by vm.contactSearch.collectAsStateWithLifecycle()
    val radioCountrySearch by vm.radioCountrySearch.collectAsStateWithLifecycle()
    val contactEditDraft by vm.contactEditDraft.collectAsStateWithLifecycle()
    val profileDraft by vm.profileDraft.collectAsStateWithLifecycle()
    val apnDraft by vm.apnDraft.collectAsStateWithLifecycle()
    val apnList = remember(settings.configApnsJson) { vm.apnProfiles(settings) }
    val activeApn = remember(apnList, settings.configActiveApnId) {
        apnList.find { it.id == settings.configActiveApnId } ?: apnList.first()
    }
    val standbyFocusIdx by vm.standbyFocusIdx.collectAsStateWithLifecycle()
    val writingLanguage by vm.writingLanguage.collectAsStateWithLifecycle()
    val isScreenSaverActive by vm.isScreenSaverActive.collectAsStateWithLifecycle()
    val simInfo by vm.simInfo.collectAsStateWithLifecycle()
    val radioState by vm.radioState.collectAsStateWithLifecycle()
    val stkPath by vm.stkPath.collectAsStateWithLifecycle()
    val btDevices by vm.btDevices.collectAsStateWithLifecycle()
    val btScanning by vm.btScanning.collectAsStateWithLifecycle()
    val pendingBluetoothShare by vm.pendingBluetoothShare.collectAsStateWithLifecycle()
    val btUiAction by vm.btUiAction.collectAsStateWithLifecycle()
    val wifiNetworks by vm.wifiNetworks.collectAsStateWithLifecycle()
    val wifiScanning by vm.wifiScanning.collectAsStateWithLifecycle()
    val wifiUiAction by vm.wifiUiAction.collectAsStateWithLifecycle()
    val hotspotLiveInfo by vm.hotspotLiveInfo.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val strings = stringsFor(settings.language)
    val showSimServices = vm.shouldShowSimServices(settings, simInfo)
    val activeWritingLang = if (settings.language == com.example.model.S40Language.EN) com.example.model.S40Language.EN else (writingLanguage ?: settings.language)
    val unreadCount = messages.count { it.folder == "INBOX" && !it.isRead }
    val hasAlarm = alarms.any { it.isEnabled }
    val isStandby = screen is S40Screen.Standby

    var pendingImport by remember { mutableStateOf<PendingImportRequest?>(null) }

    val handleImportedUri: (Uri?) -> Unit = { uri ->
        val req = pendingImport
        pendingImport = null
        if (uri != null) {
            vm.importFileFromUri(
                uri = uri,
                preferredFolder = req?.folder,
                autoInstallJar = req?.autoInstallJar == true,
                onImported = req?.onImported
            )
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = handleImportedUri
    )

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = handleImportedUri
    )

    // In-OS CameraX permission & live viewfinder triggers (zero external Android Camera app)
    val hasHardwareCamera = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    var hasCameraPermission by remember(context) {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraCaptureTrigger by remember { mutableIntStateOf(0) }
    var cameraVideoToggleTrigger by remember { mutableIntStateOf(0) }
    var videoPlayPauseTrigger by remember { mutableIntStateOf(0) }
    var videoSeekSeq by remember { mutableIntStateOf(0) }
    var videoSeekDeltaMs by remember { mutableIntStateOf(0) }
    var videoDirectSeekSeq by remember { mutableIntStateOf(0) }
    var videoDirectSeekFraction by remember { mutableFloatStateOf(0f) }
    var videoRestartTrigger by remember { mutableIntStateOf(0) }
    var videoHudVisible by remember { mutableStateOf(true) }
    var videoHudInteractTick by remember { mutableIntStateOf(0) }
    var videoPrepared by remember { mutableStateOf(false) }
    var videoErrorMsg by remember { mutableStateOf<String?>(null) }
    var musicVolBarVisible by remember { mutableStateOf(false) }
    var musicVolLastSeen by remember { mutableIntStateOf(media.musicVolumePercent) }
    var pendingCameraAction by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(screen) {
        if (screen !is S40Screen.MusicPlayer) {
            musicVolBarVisible = false
        }
        if (screen is S40Screen.VideoPlayer) {
            videoPrepared = false
            videoErrorMsg = null
            videoHudVisible = true
            videoHudInteractTick += 1
        }
    }

    LaunchedEffect(media.musicVolumePercent) {
        if (media.musicVolumePercent != musicVolLastSeen) {
            musicVolLastSeen = media.musicVolumePercent
            if (screen is S40Screen.MusicPlayer) {
                musicVolBarVisible = true
                kotlinx.coroutines.delay(1300L)
                musicVolBarVisible = false
            }
        }
    }

    LaunchedEffect(
        screen,
        media.videoLandscape,
        media.videoVolumePercent,
        media.videoMuted,
        videoSeekSeq,
        videoDirectSeekSeq,
        videoPlayPauseTrigger,
        videoRestartTrigger,
        contextMenu.size,
        dialog != null,
        videoErrorMsg
    ) {
        if (screen is S40Screen.VideoPlayer) {
            videoHudVisible = true
            videoHudInteractTick += 1
        }
    }

    LaunchedEffect(
        screen,
        videoHudVisible,
        videoHudInteractTick,
        media.videoPlaying,
        contextMenu.size,
        dialog != null,
        videoErrorMsg,
        videoPrepared
    ) {
        if (screen is S40Screen.VideoPlayer &&
            videoHudVisible &&
            contextMenu.isEmpty() &&
            dialog == null &&
            videoErrorMsg == null &&
            videoPrepared
        ) {
            kotlinx.coroutines.delay(3000L)
            videoHudVisible = false
        }
    }

    fun missingCameraAndMicPermissions(): Array<String> = buildList {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            add(Manifest.permission.RECORD_AUDIO)
        }
    }.toTypedArray()

    val cameraAndMicPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val camGranted = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasCameraPermission = camGranted
        val action = pendingCameraAction
        pendingCameraAction = null
        if (camGranted) {
            when (action) {
                "photo" -> {
                    vm.triggerCameraShutterWithOptionalTimer {
                        cameraCaptureTrigger += 1
                    }
                }
                "video" -> cameraVideoToggleTrigger += 1
            }
        } else if (action != null || results.containsKey(Manifest.permission.CAMERA)) {
            vm.showToast("Camera permission denied")
        }
    }

    fun requestCameraAndCapture(isVideo: Boolean) {
        if (!hasHardwareCamera) {
            vm.showToast("No camera hardware available")
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        hasCameraPermission = granted
        if (!granted) {
            pendingCameraAction = if (isVideo) "video" else "photo"
            val missing = missingCameraAndMicPermissions()
            cameraAndMicPermLauncher.launch(if (missing.isEmpty()) arrayOf(Manifest.permission.CAMERA) else missing)
        } else if (isVideo) {
            cameraVideoToggleTrigger += 1
        } else {
            vm.triggerCameraShutterWithOptionalTimer {
                cameraCaptureTrigger += 1
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.startRealVoiceRecord()
        } else {
            vm.showToast("Microphone permission denied")
        }
    }

    fun requestMicAndToggleVoiceRecord() {
        if (media.recordingVoice) {
            vm.stopRealVoiceRecord()
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            vm.startRealVoiceRecord()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        vm.onBluetoothPermissionsResult(allGranted)
    }

    val btEnableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        vm.onBluetoothEnableActivityResult(result.resultCode == android.app.Activity.RESULT_OK)
    }

    val btDiscoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        vm.refreshBluetoothDevices()
    }

    androidx.compose.runtime.LaunchedEffect(btUiAction) {
        val act = btUiAction ?: return@LaunchedEffect
        vm.consumeBtUiAction(act.id)
        when (act.kind) {
            S40ViewModel.BtUiActionKind.REQUEST_PERMISSIONS -> {
                val missing = com.example.platform.NokiaBluetoothController.missingRuntimePermissions(context)
                if (missing.isNotEmpty()) {
                    btPermLauncher.launch(missing)
                } else {
                    vm.onBluetoothPermissionsResult(true)
                }
            }
            S40ViewModel.BtUiActionKind.REQUEST_ENABLE -> {
                runCatching {
                    btEnableLauncher.launch(com.example.platform.NokiaBluetoothController.requestEnableIntent())
                }.onFailure {
                    com.example.engine.S40SystemActions.openBluetoothSettings(context)
                }
            }
            S40ViewModel.BtUiActionKind.REQUEST_DISCOVERABLE -> {
                runCatching {
                    btDiscoverableLauncher.launch(
                        com.example.platform.NokiaBluetoothController.requestDiscoverableIntent(act.durationSec)
                    )
                }.onFailure {
                    vm.showToast("Discoverable mode unavailable")
                }
            }
            S40ViewModel.BtUiActionKind.OPEN_SYSTEM_SETTINGS -> {
                com.example.engine.S40SystemActions.openBluetoothSettings(context)
            }
        }
    }

    val wifiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val allGranted = results.values.all { it }
        vm.onWifiPermissionsResult(allGranted)
    }

    val wifiPanelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        vm.onWifiSystemPanelResult()
    }

    androidx.compose.runtime.LaunchedEffect(wifiUiAction) {
        val act = wifiUiAction ?: return@LaunchedEffect
        vm.consumeWifiUiAction(act.id)
        when (act.kind) {
            S40ViewModel.WifiUiActionKind.REQUEST_PERMISSIONS -> {
                val missing = com.example.platform.NokiaWifiController.missingRuntimePermissions(context)
                if (missing.isNotEmpty()) {
                    wifiPermLauncher.launch(missing)
                } else {
                    vm.onWifiPermissionsResult(true)
                }
            }
            S40ViewModel.WifiUiActionKind.OPEN_SYSTEM_PANEL -> {
                val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    android.content.Intent(android.provider.Settings.Panel.ACTION_WIFI)
                } else {
                    android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
                }
                runCatching {
                    wifiPanelLauncher.launch(intent)
                }.onFailure {
                    com.example.platform.NokiaWifiController.openSystemWifiPanel(context)
                }
            }
            S40ViewModel.WifiUiActionKind.OPEN_HOTSPOT_SETTINGS -> {
                com.example.engine.S40SystemActions.openTetherOrHotspotSettings(context)
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(screen) {
        if (screen is S40Screen.BluetoothManager || screen is S40Screen.BluetoothPaired || screen is S40Screen.BluetoothSearch) {
            vm.refreshBluetoothDevices()
        } else if (btScanning) {
            vm.stopBluetoothScan()
        }
        if (screen is S40Screen.WifiManager || screen is S40Screen.WifiNetworks || screen is S40Screen.ConnectivitySettings) {
            vm.refreshWifiNetworks()
        }
        if (screen is S40Screen.CameraApp || screen is S40Screen.VideoRecorder) {
            vm.openCameraSession(isVideo = screen is S40Screen.VideoRecorder)
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            hasCameraPermission = granted
            val missingPerms = missingCameraAndMicPermissions()
            if (missingPerms.isNotEmpty() && hasHardwareCamera) {
                pendingCameraAction = null
                cameraAndMicPermLauncher.launch(missingPerms)
            }
        } else {
            vm.closeCameraSession()
        }
    }

    fun launchPicker(
        kind: S40PickKind,
        folder: String? = null,
        autoInstallJar: Boolean = false,
        onImported: ((FileItemEntity) -> Unit)? = null
    ) {
        pendingImport = PendingImportRequest(folder, autoInstallJar, onImported)
        try {
            when (kind) {
                S40PickKind.IMAGE -> photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
                S40PickKind.VIDEO -> photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
                S40PickKind.MEDIA -> photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
                S40PickKind.ALL, S40PickKind.AUDIO, S40PickKind.JAVA_APP, S40PickKind.DOCUMENT -> {
                    importFileLauncher.launch(S40FilePicker.mimeTypesFor(kind))
                }
            }
        } catch (_: ActivityNotFoundException) {
            try {
                importFileLauncher.launch(S40FilePicker.mimeTypesFor(kind))
            } catch (_: Exception) {
                pendingImport = null
                vm.showToast("No file picker available")
            }
        } catch (_: Exception) {
            pendingImport = null
            vm.showToast("Unable to open picker")
        }
    }

    // Exact item count per screen so D-pad Up/Down strictly stays in bounds and wraps cleanly
    vm.activeScreenItemCount = {
        when (val s = screen) {
            is S40Screen.MainMenu -> buildMainMenuItems(strings, showSimServices).size
            is S40Screen.GoToShortcuts -> 12
            is S40Screen.MessagingHome -> 15
            is S40Screen.MailHome -> 4
            is S40Screen.EmailSettings -> 8
            is S40Screen.MessageFolder -> messages.count {
                it.folder == s.folder && (s.filterType == null || it.type.equals(s.filterType, ignoreCase = true))
            }
            is S40Screen.ContactsList -> {
                if (contactSearch.isBlank()) contacts.size
                else contacts.count { it.name.contains(contactSearch, true) || it.phone.contains(contactSearch) }
            }
            is S40Screen.ContactGroups -> 3
            is S40Screen.SpeedDial -> 9
            is S40Screen.CallRegisterHome -> if (settings.modelProfile.hasGpsPositioningLog) 7 else 6
            is S40Screen.CallLogList -> callLogs.count { s.filter.equals("ALL", ignoreCase = true) || it.type.equals(s.filter, ignoreCase = true) }
            is S40Screen.CallTimers -> 4
            is S40Screen.DataCounters -> 2
            is S40Screen.SettingsHome -> 19
            is S40Screen.EmergencyAlertsSettings -> 10
            is S40Screen.EmergencyAlertsHistory -> emergencyAlertHistory.size
            is S40Screen.LanguagePicker -> com.example.model.S40Language.entries.size
            is S40Screen.ProfilesList -> S40ProfileId.entries.size
            is S40Screen.ProfileEdit -> 7
            is S40Screen.TonesSettings -> 8
            is S40Screen.TonePicker -> when (s.kind) {
                "message", "profile_message" -> com.example.engine.ProfileConfig.MESSAGE_TONES.size
                else -> com.example.engine.SoundEngine.RINGTONE_NAMES.size
            }
            is S40Screen.DisplaySettings -> 14
            is S40Screen.DateTimeSettings -> 6
            is S40Screen.ShortcutsSettings -> 6
            is S40Screen.DualSimSettings -> 6
            is S40Screen.RestoreFactory -> 2
            is S40Screen.ThemePicker -> com.example.model.S40ThemePreset.entries.size
            is S40Screen.WallpaperPicker -> com.example.model.S40Wallpaper.entries.size + 1
            is S40Screen.ConnectivitySettings -> 6
            is S40Screen.LocationSettings -> 5
            is S40Screen.BluetoothManager -> 5
            is S40Screen.BluetoothPaired -> btDevices.count { it.paired }
            is S40Screen.BluetoothSearch -> btDevices.count { !it.paired }
            is S40Screen.WifiManager -> 4
            is S40Screen.WifiNetworks -> wifiNetworks.size
            is S40Screen.WifiHotspot -> 5
            is S40Screen.CallSettings -> 9
            is S40Screen.CallDivertSettings -> 6
            is S40Screen.CallBarringSettings -> 4
            is S40Screen.PhoneSettings -> 6
            is S40Screen.EnhancementsSettings -> 3
            is S40Screen.ConfigSettings -> apnList.size
            is S40Screen.ApnEditor -> 19
            is S40Screen.SecuritySettings -> 6
            is S40Screen.AccessCodesSettings -> 4
            is S40Screen.SimServices -> vm.currentStkMenu().second.size
            is S40Screen.AccessibilitySettings -> 8
            is S40Screen.BootSettings -> 9
            is S40Screen.MemoryStatus -> 6
            is S40Screen.MessageTemplates -> 7
            is S40Screen.MessageSettings -> 7
            is S40Screen.MessageSendTo -> 1 + contacts.size
            is S40Screen.GalleryHome -> vm.galleryMediaFiles().size
            is S40Screen.GalleryFolder -> files.count {
                it.folder == s.folder && (fileSearchQuery.isBlank() || it.name.contains(fileSearchQuery, ignoreCase = true))
            }
            is S40Screen.FileManagerHome -> {
                val sdCard = com.example.engine.S40SystemActions.readRemovableSdCard(context)
                val effStorage = if (activeFileStorage == "MemoryCard" && sdCard != null) "MemoryCard" else "Phone"
                com.example.ui.screens.buildFileManagerHomeRows(context, effStorage, sdCard).size
            }
            is S40Screen.FileManagerFolder -> {
                FileStorageEngine.listDirectoryEntries(
                    context = context,
                    relPath = s.folder,
                    storage = s.storage,
                    dbFiles = files,
                    sortMode = fileSortMode,
                    searchQuery = fileSearchQuery,
                    includeDirectories = true
                ).size
            }
            is S40Screen.MediaHome -> vm.sortedVideoFiles().size
            is S40Screen.MusicSongs -> vm.sortedMusicFiles().size
            is S40Screen.Playlists -> playlists.size
            is S40Screen.PlaylistDetail -> vm.playlistTrackFiles(s.playlistId).size
            is S40Screen.EqualizerSettings -> 7
            is S40Screen.FmRadio -> 0
            is S40Screen.RadioCountryPicker -> 1 + com.example.engine.RadioDirectoryClient.filterCountries(radioCountrySearch).size
            is S40Screen.OrganiserHome -> 5
            is S40Screen.DeviceInfo -> 12
            is S40Screen.SoftwareUpdate -> 3
            is S40Screen.AlarmClock -> if (settings.modelProfile.supportsMultipleAlarms) alarms.size else alarms.size.coerceAtMost(1)
            is S40Screen.AlarmRepeatDays -> com.example.data.AlarmEntity.DAY_NAMES.size
            is S40Screen.CalendarMonth -> events.count { it.type != "ToDo" }
            is S40Screen.ToDoList -> events.count { it.type == "ToDo" }
            is S40Screen.NotesList -> notes.size
            is S40Screen.ApplicationsHome -> j2meApps.size
            is S40Screen.AppCategory -> j2meApps.size
            is S40Screen.J2meInstaller -> {
                val pkgFiles = files.filter {
                    it.name.endsWith(".jar", ignoreCase = true) || it.name.endsWith(".jad", ignoreCase = true)
                }
                pkgFiles.size.coerceAtLeast(1)
            }
            is S40Screen.PermissionManagerScreen -> j2meApps.size
            is S40Screen.AppPermissionDetail -> {
                val app = j2meApps.find { it.id == s.appId }
                val permsCount = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty()).size
                permsCount + (if (app != null) 2 else 0)
            }
            is S40Screen.WebHome -> 8
            is S40Screen.BrowserAddressBar -> {
                val q = browserAddressEditor.text.trim().lowercase(Locale.US)
                bookmarks.filter {
                    q.isEmpty() || it.title.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
                }.distinctBy { it.url }.take(6).size
            }
            is S40Screen.BookmarksList -> bookmarks.count { it.folder == s.folder }
            is S40Screen.BrowserDownloads -> browserDownloads.size
            is S40Screen.BrowserTabs -> browserTabs.size
            is S40Screen.BrowserSettings -> 8
            else -> 0
        }
    }

    // Photo cycling inside FileDetail, video seek, image editor, slideshow, and calendar D-pad handling
    vm.activeScreenDirectionAction = { key ->
        val s = screen
        when (s) {
            is S40Screen.GalleryHome -> {
                val count = vm.galleryMediaFiles().size
                if (count > 0) {
                    val uiKey = when (key) {
                        S40Key.DPAD_UP -> NokiaNativeBridge.UiKey.UP
                        S40Key.DPAD_DOWN -> NokiaNativeBridge.UiKey.DOWN
                        S40Key.DPAD_LEFT -> NokiaNativeBridge.UiKey.LEFT
                        S40Key.DPAD_RIGHT -> NokiaNativeBridge.UiKey.RIGHT
                        else -> null
                    }
                    if (uiKey != null) {
                        val nextIdx = NokiaNativeBridge.uiMoveGrid3(selectedIndex, count, uiKey)
                        vm.setSelectedIndex(nextIdx)
                        true
                    } else false
                } else false
            }
            is S40Screen.FileDetail -> {
                val imgs = vm.sortedImageFiles()
                val idx = imgs.indexOfFirst { it.id == s.fileId }
                if (idx >= 0 && imgs.size > 1) {
                    val nextIdx = when (key) {
                        S40Key.DPAD_LEFT -> (idx - 1 + imgs.size) % imgs.size
                        S40Key.DPAD_RIGHT -> (idx + 1) % imgs.size
                        else -> idx
                    }
                    if (nextIdx != idx) {
                        vm.resetViewer()
                        vm.replaceTopScreen(S40Screen.FileDetail(imgs[nextIdx].id))
                        true
                    } else false
                } else false
            }
            is S40Screen.VideoPlayer -> {
                when (key) {
                    S40Key.DPAD_UP, S40Key.DPAD_DOWN -> {
                        videoHudVisible = true
                        videoHudInteractTick += 1
                        false
                    }
                    S40Key.DPAD_LEFT -> {
                        videoHudVisible = true
                        videoHudInteractTick += 1
                        vm.stepVideoTrack(-1, s.fileId)
                        true
                    }
                    S40Key.DPAD_RIGHT -> {
                        videoHudVisible = true
                        videoHudInteractTick += 1
                        vm.stepVideoTrack(+1, s.fileId)
                        true
                    }
                    S40Key.STAR -> {
                        videoHudVisible = true
                        videoHudInteractTick += 1
                        vm.toggleVideoMute()
                        true
                    }
                    S40Key.HASH -> {
                        videoHudVisible = true
                        videoHudInteractTick += 1
                        videoRestartTrigger += 1
                        true
                    }
                    else -> false
                }
            }
            is S40Screen.ImageEditor -> {
                when (key) {
                    S40Key.DPAD_LEFT -> {
                        vm.moveEditTool(-1)
                        true
                    }
                    S40Key.DPAD_RIGHT -> {
                        vm.moveEditTool(+1)
                        true
                    }
                    S40Key.DPAD_UP, S40Key.DPAD_DOWN -> {
                        if (vm.imageEditState.value.overlayText.isNotBlank()) {
                            vm.cycleEditTextPosition()
                        }
                        true
                    }
                    S40Key.STAR -> {
                        vm.undoEditImage()
                        true
                    }
                    S40Key.HASH -> {
                        vm.resetEditRotation()
                        true
                    }
                    else -> false
                }
            }
            is S40Screen.Slideshow -> {
                val imgs = vm.sortedImageFiles().filter {
                    it.resourceKey.isNotEmpty() && it.resourceKey != "camera_vga_black"
                }
                when (key) {
                    S40Key.DPAD_LEFT -> {
                        vm.stepSlideshow(-1, imgs.size)
                        true
                    }
                    S40Key.DPAD_RIGHT -> {
                        vm.stepSlideshow(+1, imgs.size)
                        true
                    }
                    S40Key.DPAD_UP, S40Key.DPAD_DOWN -> {
                        vm.cycleSlideshowSpeed()
                        true
                    }
                    else -> false
                }
            }
            is S40Screen.CalendarMonth -> {
                val maxDay = vm.daysInCalendarMonth(org.selectedCalYear, org.selectedCalMonth)
                when (key) {
                    S40Key.DPAD_LEFT -> {
                        vm.selectCalDay(if (org.selectedCalDay <= 1) maxDay else org.selectedCalDay - 1)
                        true
                    }
                    S40Key.DPAD_RIGHT -> {
                        vm.selectCalDay(if (org.selectedCalDay >= maxDay) 1 else org.selectedCalDay + 1)
                        true
                    }
                    S40Key.DPAD_UP -> {
                        if (events.none { it.type != "ToDo" }) {
                            val next = org.selectedCalDay - 7
                            if (next >= 1) vm.selectCalDay(next) else vm.shiftCalMonth(-1)
                            true
                        } else false
                    }
                    S40Key.DPAD_DOWN -> {
                        if (events.none { it.type != "ToDo" }) {
                            val next = org.selectedCalDay + 7
                            if (next <= maxDay) vm.selectCalDay(next) else vm.shiftCalMonth(1)
                            true
                        } else false
                    }
                    else -> false
                }
            }
            else -> false
        }
    }

    vm.activeScreenLongPressAction = { key, isRepeat ->
        when (screen) {
            is S40Screen.VideoPlayer -> {
                when (key) {
                    S40Key.DPAD_LEFT -> {
                        val delta = com.example.nativeos.NokiaNativeBridge.mediaSeekDeltaForKey(false, isRepeat)
                        com.example.nativeos.NokiaNativeBridge.videoSeekBy(delta.toLong())
                        videoSeekDeltaMs = delta
                        videoSeekSeq += 1
                        true
                    }
                    S40Key.DPAD_RIGHT -> {
                        val delta = com.example.nativeos.NokiaNativeBridge.mediaSeekDeltaForKey(true, isRepeat)
                        com.example.nativeos.NokiaNativeBridge.videoSeekBy(delta.toLong())
                        videoSeekDeltaMs = delta
                        videoSeekSeq += 1
                        true
                    }
                    else -> false
                }
            }
            else -> false
        }
    }

    val editSmtpField: (Int) -> Unit = { idx ->
        when (idx.coerceIn(0, 7)) {
            0 -> vm.showDialog(
                S40Dialog(
                    title = "Sender email",
                    message = "Your email address:",
                    isInput = true,
                    inputType = com.example.engine.NokiaInputType.EMAIL,
                    inputLabel = "Email",
                    inputInitial = settings.smtpSenderEmail,
                    onConfirmText = {
                        val trimmed = it.trim()
                        if (trimmed.isNotEmpty() && !com.example.nativeos.NokiaNativeBridge.mailIsValidEmail(trimmed)) {
                            vm.showToast("Invalid email address")
                        } else {
                            vm.setSetting("smtp_sender_email", trimmed)
                        }
                    }
                )
            )
            1 -> vm.showDialog(
                S40Dialog(
                    title = "Sender name",
                    message = "Display name (optional):",
                    isInput = true,
                    inputLabel = "Name",
                    inputInitial = settings.smtpSenderName,
                    onConfirmText = { vm.setSetting("smtp_sender_name", com.example.nativeos.NokiaNativeBridge.mailSanitizeHeader(it.trim())) }
                )
            )
            2 -> vm.showDialog(
                S40Dialog(
                    title = "SMTP server",
                    message = "Hostname (e.g. smtp.example.com):",
                    isInput = true,
                    inputLabel = "Host",
                    inputInitial = settings.smtpHost,
                    onConfirmText = {
                        val trimmed = it.trim()
                        if (trimmed.isNotEmpty() && !com.example.nativeos.NokiaNativeBridge.mailIsValidSmtpHost(trimmed)) {
                            vm.showToast("Invalid SMTP host")
                        } else {
                            vm.setSetting("smtp_host", trimmed)
                        }
                    }
                )
            )
            3 -> vm.showDialog(
                S40Dialog(
                    title = "SMTP port",
                    message = "Port (587 / 465 / 25):",
                    isInput = true,
                    isNumeric = true,
                    inputLabel = "Port",
                    inputInitial = settings.smtpPort.toString(),
                    onConfirmText = {
                        val parsed = it.trim().toIntOrNull()
                        if (parsed == null || parsed !in 1..65535) {
                            vm.showToast("Port must be 1..65535")
                        } else {
                            vm.setSetting("smtp_port", parsed.toString())
                        }
                    }
                )
            )
            4 -> {
                val modes = listOf("STARTTLS", "SSL/TLS", "None")
                val next = modes[(modes.indexOf(settings.smtpSecurity).coerceAtLeast(0) + 1) % modes.size]
                val prevDefault = com.example.nativeos.NokiaNativeBridge.mailDefaultPort(
                    com.example.nativeos.NokiaNativeBridge.smtpSecurityMode(settings.smtpSecurity)
                )
                val nextDefault = com.example.nativeos.NokiaNativeBridge.mailDefaultPort(
                    com.example.nativeos.NokiaNativeBridge.smtpSecurityMode(next)
                )
                vm.setSetting("smtp_security", next)
                if (settings.smtpPort == prevDefault) {
                    vm.setSetting("smtp_port", nextDefault.toString())
                }
            }
            5 -> vm.showDialog(
                S40Dialog(
                    title = "SMTP username",
                    message = "Leave blank to use sender email:",
                    isInput = true,
                    inputType = com.example.engine.NokiaInputType.EMAIL,
                    inputLabel = "Username",
                    inputInitial = settings.smtpUsername,
                    onConfirmText = { vm.setSetting("smtp_username", com.example.nativeos.NokiaNativeBridge.mailSanitizeHeader(it.trim())) }
                )
            )
            6 -> vm.showDialog(
                S40Dialog(
                    title = "SMTP password",
                    message = "Password / App password:",
                    isInput = true,
                    isPassword = true,
                    inputType = com.example.engine.NokiaInputType.PASSWORD,
                    inputLabel = "Password",
                    inputInitial = settings.smtpPassword,
                    onConfirmText = { vm.setSetting("smtp_password", it) }
                )
            )
            else -> vm.testSmtpConnection()
        }
    }
    val activateMailItem: (Int) -> Unit = { idx ->
        when (idx.coerceIn(0, 3)) {
            0 -> vm.navigateTo(S40Screen.MessageCompose("EMAIL"))
            1 -> vm.navigateTo(S40Screen.MessageFolder("EMAIL", filterType = "EMAIL"))
            2 -> vm.navigateTo(S40Screen.MessageFolder("DRAFTS", filterType = "EMAIL"))
            else -> vm.navigateTo(S40Screen.EmailSettings)
        }
    }

    fun openFileSortSubMenu() {
        vm.setContextSubMenu(
            options = FileSortMode.entries.map { mode ->
                val prefix = if (fileSortMode == mode) "* " else ""
                ContextOption("sort_${mode.name}", "$prefix${mode.label}") {
                    vm.setFileSortMode(mode)
                }
            },
            initialIdx = FileSortMode.entries.indexOf(fileSortMode).coerceAtLeast(0),
            softkeys = Triple("Back", "Select", "Cancel")
        )
    }

    fun openMusicSortSubMenu() {
        vm.setContextSubMenu(
            options = MusicSortMode.entries.map { mode ->
                val prefix = if (musicSortMode == mode) "* " else ""
                ContextOption("msort_${mode.name}", "$prefix${mode.label}") {
                    vm.setMusicSortMode(mode)
                }
            },
            initialIdx = MusicSortMode.entries.indexOf(musicSortMode).coerceAtLeast(0),
            softkeys = Triple("Back", "Select", "Cancel")
        )
    }

    fun openAddToPlaylistSubMenu(song: FileItemEntity) {
        val opts = buildList {
            playlists.forEach { pl ->
                add(ContextOption("addpl_${pl.id}", pl.name) {
                    vm.addFileToPlaylist(pl.id, song.id, pl.name)
                })
            }
            add(ContextOption("new_pl_add", "+ New playlist") {
                vm.showDialog(
                    S40Dialog(
                        title = "New playlist",
                        message = "Playlist name:",
                        isInput = true,
                        inputLabel = "Name",
                        inputInitial = "",
                        onConfirmText = { name ->
                            vm.createPlaylist(name, initialFileId = song.id)
                        }
                    )
                )
            })
        }
        vm.setContextSubMenu(
            options = opts,
            initialIdx = 0,
            softkeys = Triple("Back", "Select", "Cancel")
        )
    }

    // Bind hardware Select / Left Softkey actions cleanly for EVERY screen
    vm.activeScreenPrimaryAction = { isLeftSoft ->
        when (val s = screen) {
            is S40Screen.MainMenu -> {
                val items = buildMainMenuItems(strings, showSimServices)
                val target = items.getOrNull(selectedIndex.coerceIn(0, items.lastIndex))
                val resolvedTarget = target?.let {
                    if (it.screen is S40Screen.WebHome) S40Screen.WebBrowserView(settings.browserHome) else it.screen
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open ${target?.label ?: ""}") { resolvedTarget?.let { vm.navigateTo(it) } },
                            ContextOption("layout", "View: ${if (settings.menuLayout == "grid") "List" else "Grid"}") {
                                vm.setSetting("menu_layout", if (settings.menuLayout == "grid") "list" else "grid")
                            },
                            ContextOption("theme", "Themes") { vm.navigateTo(S40Screen.ThemePicker) }
                        )
                    )
                } else {
                    resolvedTarget?.let { vm.navigateTo(it) }
                }
            }
            is S40Screen.MailHome -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open") { activateMailItem(selectedIndex) },
                            ContextOption("write", "Write mail") { vm.navigateTo(S40Screen.MessageCompose("EMAIL")) },
                            ContextOption("mailbox", "Mailbox") { vm.navigateTo(S40Screen.MessageFolder("EMAIL", filterType = "EMAIL")) },
                            ContextOption("drafts", "Drafts") { vm.navigateTo(S40Screen.MessageFolder("DRAFTS", filterType = "EMAIL")) },
                            ContextOption("smtp", "SMTP settings") { vm.navigateTo(S40Screen.EmailSettings) },
                            ContextOption("test", "Test SMTP") { vm.testSmtpConnection() }
                        )
                    )
                } else {
                    activateMailItem(selectedIndex)
                }
            }
            is S40Screen.EmailSettings -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("edit", if (selectedIndex == 7) "Test SMTP" else "Edit") { editSmtpField(selectedIndex) },
                            ContextOption("test", "Test connection") { vm.testSmtpConnection() },
                            ContextOption("clear_pw", "Clear password") { vm.setSetting("smtp_password", "") }
                        )
                    )
                } else {
                    editSmtpField(selectedIndex)
                }
            }
            is S40Screen.MessagingHome -> {
                val targetScreen = when (NokiaNativeBridge.uiMessagingHomeRouteForIndex(selectedIndex)) {
                    "message_compose_sms" -> S40Screen.MessageCompose("SMS")
                    "message_folder_inbox" -> S40Screen.MessageFolder("INBOX")
                    "message_folder_sent" -> S40Screen.MessageFolder("SENT")
                    "message_folder_drafts" -> S40Screen.MessageFolder("DRAFTS")
                    "message_folder_outbox" -> S40Screen.MessageFolder("OUTBOX")
                    "message_folder_saved" -> S40Screen.MessageFolder("SAVED")
                    "message_compose_mms" -> S40Screen.MessageCompose("MMS")
                    "message_compose_audio" -> S40Screen.MessageCompose("AUDIO")
                    "mail_home" -> S40Screen.MailHome
                    "message_compose_flash" -> S40Screen.MessageCompose("FLASH")
                    "instant_messaging" -> S40Screen.InstantMessaging
                    "voice_mailbox" -> S40Screen.VoiceMailbox
                    "message_templates" -> S40Screen.MessageTemplates
                    "service_commands" -> S40Screen.ServiceCommands
                    "message_settings" -> S40Screen.MessageSettings
                    else -> null
                }
                if (targetScreen != null) vm.navigateTo(targetScreen)
            }
            is S40Screen.MessageFolder -> {
                val isMailFiltered = s.filterType.equals("EMAIL", ignoreCase = true)
                val list = messages.filter {
                    it.folder == s.folder && (s.filterType == null || it.type.equals(s.filterType, ignoreCase = true))
                }
                val msg = list.getOrNull(selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (msg != null) {
                                add(ContextOption("open", if (s.folder == "DRAFTS") "Edit draft" else "Open") {
                                    vm.openMessageFromFolder(msg)
                                })
                                if (s.folder == "OUTBOX") {
                                    add(ContextOption("resend", "Resend") { vm.resendOutboxMessage(msg) })
                                }
                                if (msg.senderOrRecipient.isNotBlank()) {
                                    add(ContextOption("reply", "Reply") { vm.replyToMessage(msg) })
                                    if (!msg.type.equals("EMAIL", ignoreCase = true)) {
                                        add(ContextOption("call", "Call ${msg.senderOrRecipient}") { vm.placeCall(msg.senderOrRecipient) })
                                    }
                                }
                                add(ContextOption("fwd", "Forward") { vm.forwardMessage(msg) })
                                if (s.folder != "SAVED") {
                                    add(ContextOption("save_folder", "Move to Saved") { vm.moveMessageToSaved(msg) })
                                }
                                add(ContextOption("del", "Delete") { vm.deleteMessage(msg) })
                                add(ContextOption("clr", "Delete all") {
                                    if (isMailFiltered) vm.clearEmailFolder(s.folder) else vm.clearMessageFolder(s.folder)
                                })
                            } else if (isMailFiltered) {
                                add(ContextOption("new_mail", "Write mail") { vm.navigateTo(S40Screen.MessageCompose("EMAIL")) })
                            } else {
                                add(ContextOption("new_sms", "Create message") { vm.navigateTo(S40Screen.MessageCompose("SMS")) })
                                add(ContextOption("new_mms", "Create MMS") { vm.navigateTo(S40Screen.MessageCompose("MMS")) })
                            }
                        }
                    )
                } else if (msg != null) {
                    vm.openMessageFromFolder(msg)
                }
            }
            is S40Screen.ContactsList -> {
                val filtered = if (contactSearch.isBlank()) contacts else contacts.filter {
                    it.matchesQuery(contactSearch)
                }
                val c = filtered.getOrNull(selectedIndex.coerceIn(0, (filtered.size - 1).coerceAtLeast(0)))
                val withContactNumber: (com.example.data.ContactEntity, (String) -> Unit) -> Unit = { contact, onPicked ->
                    val nums = contact.allNumbers()
                    when {
                        nums.isEmpty() -> vm.showToast("No number saved")
                        nums.size == 1 -> onPicked(nums[0].number)
                        else -> vm.setContextMenu(
                            nums.mapIndexed { idx, entry ->
                                ContextOption("pick_num_$idx", "${entry.type}: ${entry.number}") {
                                    onPicked(entry.number)
                                }
                            }
                        )
                    }
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (c != null) {
                                add(ContextOption("view", "View") { vm.navigateTo(S40Screen.ContactDetail(c.id)) })
                                add(ContextOption("call", "Call") {
                                    withContactNumber(c) { num -> vm.placeCall(num, c.name) }
                                })
                                add(ContextOption("sms", "Send message") {
                                    withContactNumber(c) { num -> vm.navigateTo(S40Screen.MessageCompose("SMS", num)) }
                                })
                            }
                            add(ContextOption("add", "Add contact") { vm.navigateTo(S40Screen.ContactEdit()) })
                            if (c != null) {
                                add(ContextOption("add_num", "Add number") {
                                    vm.navigateTo(S40Screen.ContactEdit(c.id, startWithNewNumber = true))
                                })
                                add(ContextOption("edit", "Edit") { vm.navigateTo(S40Screen.ContactEdit(c.id)) })
                                add(ContextOption("copy_num", "Copy number") {
                                    withContactNumber(c) { num ->
                                        com.example.platform.NokiaClipboard.copyText(num, label = "Phone")
                                        vm.showToast("Number copied")
                                    }
                                })
                                add(ContextOption("del", "Delete") {
                                    vm.showDialog(S40Dialog("Delete contact", "Delete ${c.name}?", isConfirm = true, onConfirm = {
                                        vm.deleteContact(c)
                                    }))
                                })
                            }
                            if (contactSearch.isNotEmpty()) {
                                add(ContextOption("clr_search", "Clear search") { vm.setContactSearch("") })
                            }
                            add(ContextOption("groups", "Caller groups") { vm.navigateTo(S40Screen.ContactGroups) })
                            add(ContextOption("speed", "Speed dials") { vm.navigateTo(S40Screen.SpeedDial) })
                            add(ContextOption("mycard", "My business card") { vm.navigateTo(S40Screen.BusinessCard) })
                            add(ContextOption("mem", "Memory status") { vm.navigateTo(S40Screen.ContactMemory) })
                        }
                    )
                } else {
                    vm.navigateTo(S40Screen.ContactEdit())
                }
            }
            is S40Screen.ContactDetail -> {
                val c = contacts.find { it.id == s.contactId }
                if (c != null) {
                    val withContactNumber: ((String) -> Unit) -> Unit = { onPicked ->
                        val nums = c.allNumbers()
                        when {
                            nums.isEmpty() -> vm.showToast("No number saved")
                            nums.size == 1 -> onPicked(nums[0].number)
                            else -> vm.setContextMenu(
                                nums.mapIndexed { idx, entry ->
                                    ContextOption("pick_num_$idx", "${entry.type}: ${entry.number}") {
                                        onPicked(entry.number)
                                    }
                                }
                            )
                        }
                    }
                    if (isLeftSoft) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("call", "Call") {
                                    withContactNumber { num -> vm.placeCall(num, c.name) }
                                },
                                ContextOption("sms", "Send message") {
                                    withContactNumber { num -> vm.navigateTo(S40Screen.MessageCompose("SMS", num)) }
                                },
                                ContextOption("add_num", "Add number") {
                                    vm.navigateTo(S40Screen.ContactEdit(c.id, startWithNewNumber = true))
                                },
                                ContextOption("edit", "Edit") { vm.navigateTo(S40Screen.ContactEdit(c.id)) },
                                ContextOption("copy_num", "Copy number") {
                                    withContactNumber { num ->
                                        com.example.platform.NokiaClipboard.copyText(num, label = "Phone")
                                        vm.showToast("Number copied")
                                    }
                                },
                                ContextOption("share_contact", "Share contact") {
                                    val numbersSummary = c.allNumbers().joinToString(", ") { "${it.type}: ${it.number}" }
                                    val res = com.example.platform.NokiaShare.shareText("${c.name} - $numbersSummary", title = "Share contact")
                                    if (!res.isSuccess) vm.showToast(res.message)
                                },
                                ContextOption("del", "Delete") {
                                    vm.showDialog(S40Dialog("Delete contact", "Delete ${c.name}?", isConfirm = true, onConfirm = {
                                        vm.deleteContact(c)
                                    }))
                                }
                            )
                        )
                    } else {
                        withContactNumber { num -> vm.placeCall(num, c.name) }
                    }
                }
            }
            is S40Screen.CallRegisterHome -> {
                val resolveTarget: () -> S40Screen? = {
                    when (NokiaNativeBridge.uiCallRegisterHomeRouteForIndex(selectedIndex)) {
                        "call_log_missed" -> S40Screen.CallLogList("MISSED")
                        "call_log_received" -> S40Screen.CallLogList("RECEIVED")
                        "call_log_dialled" -> S40Screen.CallLogList("DIALLED")
                        "call_timers" -> S40Screen.CallTimers
                        "data_counters" -> S40Screen.DataCounters
                        "message_log" -> S40Screen.MessageLog
                        "positioning_log" -> if (settings.modelProfile.hasGpsPositioningLog) S40Screen.PositioningLog else null
                        else -> null
                    }
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open") { resolveTarget()?.let { vm.navigateTo(it) } },
                            ContextOption("clear", "Clear log lists") { vm.clearCallLogs(null) }
                        )
                    )
                } else {
                    resolveTarget()?.let { vm.navigateTo(it) }
                }
            }
            is S40Screen.CallLogList -> {
                val filtered = callLogs.filter { s.filter.equals("ALL", ignoreCase = true) || it.type.equals(s.filter, ignoreCase = true) }
                val entry = filtered.getOrNull(selectedIndex.coerceIn(0, (filtered.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (entry != null) {
                                add(ContextOption("call", "Call") { vm.placeCall(entry.number, entry.name) })
                                add(ContextOption("sms", "Send message") {
                                    vm.navigateTo(S40Screen.MessageCompose("SMS", initialRecipient = entry.number))
                                })
                                val existingContact = contacts.find {
                                    it.phone.replace(" ", "") == entry.number.replace(" ", "")
                                }
                                if (existingContact != null) {
                                    add(ContextOption("view_c", "View contact") {
                                        vm.navigateTo(S40Screen.ContactDetail(existingContact.id))
                                    })
                                } else {
                                    add(ContextOption("save_c", "Save to contacts") {
                                        vm.showDialog(
                                            S40Dialog(
                                                title = "Save contact",
                                                message = "Enter name for ${entry.number}:",
                                                isInput = true,
                                                inputLabel = "Name",
                                                inputInitial = if (entry.name != entry.number) entry.name else "",
                                                onConfirmText = { nameVal ->
                                                    vm.saveQuickContact(nameVal, entry.number)
                                                }
                                            )
                                        )
                                    })
                                }
                                add(ContextOption("details", "Details") {
                                    val durLine = if (entry.durationSeconds > 0) "\nDuration: ${S40ViewModel.formatDuration(entry.durationSeconds)}" else ""
                                    vm.showDialog(
                                        S40Dialog(
                                            title = "Call details",
                                            message = "Name: ${entry.name}\nNumber: ${entry.number}\nType: ${entry.type.lowercase().replaceFirstChar { it.uppercase() }}\nTime: ${settings.formatShortDateTime(entry.timestamp, withYear = true)}$durLine"
                                        )
                                    )
                                })
                                add(ContextOption("copy", "Copy number") {
                                    com.example.platform.NokiaClipboard.copyText(entry.number, label = "Phone")
                                    vm.showToast("Number copied")
                                })
                                add(ContextOption("share", "Share number") {
                                    val res = com.example.platform.NokiaShare.shareText("${entry.name}: ${entry.number}", title = "Share contact")
                                    if (!res.isSuccess) vm.showToast(res.message)
                                })
                                add(ContextOption("del", "Delete") {
                                    vm.deleteCallLog(entry)
                                })
                                add(ContextOption("clear", "Clear list") {
                                    vm.clearCallLogs(if (s.filter.equals("ALL", ignoreCase = true)) null else s.filter.uppercase(Locale.US))
                                })
                            } else {
                                add(ContextOption("dial", "Open dialer") { vm.navigateTo(S40Screen.Dialer) })
                                add(ContextOption("reg", "Call register") { vm.navigateTo(S40Screen.CallRegisterHome) })
                            }
                        }
                    )
                } else {
                    if (entry != null) {
                        vm.placeCall(entry.number, entry.name)
                    } else {
                        vm.navigateTo(S40Screen.Dialer)
                    }
                }
            }
            is S40Screen.SettingsHome -> {
                val targetScreen = when (NokiaNativeBridge.uiSettingsHomeRouteForIndex(selectedIndex)) {
                    "profiles_list" -> S40Screen.ProfilesList
                    "tones_settings" -> S40Screen.TonesSettings
                    "display_settings" -> S40Screen.DisplaySettings
                    "date_time_settings" -> S40Screen.DateTimeSettings
                    "shortcuts_settings" -> S40Screen.ShortcutsSettings
                    "connectivity_settings" -> S40Screen.ConnectivitySettings
                    "location_settings" -> S40Screen.LocationSettings
                    "call_settings" -> S40Screen.CallSettings
                    "dual_sim_settings" -> S40Screen.DualSimSettings
                    "phone_settings" -> S40Screen.PhoneSettings
                    "enhancements_settings" -> S40Screen.EnhancementsSettings
                    "config_settings" -> S40Screen.ConfigSettings
                    "security_settings" -> S40Screen.SecuritySettings
                    "accessibility_settings" -> S40Screen.AccessibilitySettings
                    "emergency_alerts_settings" -> S40Screen.EmergencyAlertsSettings
                    "permission_manager" -> S40Screen.PermissionManagerScreen
                    "memory_status" -> S40Screen.MemoryStatus
                    "device_info" -> S40Screen.DeviceInfo
                    "restore_factory" -> S40Screen.RestoreFactory
                    else -> null
                }
                if (targetScreen != null) vm.navigateTo(targetScreen)
            }
            is S40Screen.LocationSettings -> {
                when (selectedIndex.coerceIn(0, 4)) {
                    0 -> {
                        if (settings.flightMode && !settings.locationEnabled) {
                            vm.showToast("Disabled in Flight mode")
                        } else {
                            val next = !settings.locationEnabled
                            vm.setSetting("location_enabled", next.toString())
                            vm.showToast(if (next) "Positioning On" else "Positioning Off")
                        }
                    }
                    1 -> {
                        val modes = listOf("High accuracy", "Battery saving", "Device only", "GPS + A-GPS")
                        val next = modes[(modes.indexOf(settings.locationMode).coerceAtLeast(0) + 1) % modes.size]
                        vm.setSetting("location_mode", next)
                        vm.showToast("Mode: $next")
                    }
                    2 -> vm.showDialog(
                        S40Dialog(
                            "Positioning server",
                            "SUPL / A-GPS host:",
                            isInput = true,
                            inputLabel = "Server",
                            inputInitial = settings.locationServer,
                            onConfirmText = {
                                vm.setSetting("location_server", it.trim().ifBlank { "supl.nokia.com" })
                            }
                        )
                    )
                    3 -> {
                        val posStatus = if (settings.flightMode) "Off (Flight mode)" else if (settings.locationEnabled) "On" else "Off"
                        vm.showDialog(
                            S40Dialog(
                                "Positioning status",
                                "Status: $posStatus\nMode: ${settings.locationMode}\nServer: ${settings.locationServer}"
                            )
                        )
                    }
                    4 -> vm.navigateTo(S40Screen.PermissionManagerScreen)
                }
            }
            is S40Screen.ConnectivitySettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.navigateTo(S40Screen.BluetoothManager)
                    1 -> vm.openWifiManager()
                    2 -> vm.navigateTo(S40Screen.WifiHotspot)
                    3 -> vm.toggleMobileData()
                    4 -> vm.openFlightModeSettings()
                    5 -> {
                        val modes = listOf("Ask on connection", "File storage", "Charging only")
                        val curMode = com.example.nativeos.NokiaNativeBridge.connNormalizeUsbMode(settings.usbMode)
                        val options = buildList {
                            if (usbState.isConnected) {
                                add(ContextOption("usb_prompt", "Choose USB mode now") { vm.openUsbModePrompt() })
                            }
                            modes.forEach { mode ->
                                val mark = if (curMode == mode) " ✓" else ""
                                add(ContextOption("usb_$mode", "$mode$mark") {
                                    vm.setSetting("usb_mode", mode)
                                    vm.showToast("USB mode: $mode")
                                })
                            }
                        }
                        vm.setContextMenu(options)
                    }
                }
            }
            is S40Screen.WifiManager -> {
                val wifiOnNow = com.example.platform.NokiaWifiController.isEnabled(context)
                val connectedNet = wifiNetworks.firstOrNull { it.connected }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("wifi_pwr", if (wifiOnNow) "Turn Wi-Fi off" else "Turn Wi-Fi on") { vm.toggleWifi() })
                            add(ContextOption("wifi_scan", "Search for WLAN") { vm.startWifiScan() })
                            add(ContextOption("wifi_list", "Known & found WLANs") { vm.openWifiNetworks() })
                            if (connectedNet != null) {
                                add(ContextOption("wifi_disc", "Disconnect (${connectedNet.ssid})") { vm.disconnectWifi() })
                            }
                            add(ContextOption("wifi_panel", "Open system Wi-Fi panel") { vm.openWifiControlPanel() })
                        }
                    )
                } else {
                    when (selectedIndex.coerceIn(0, 3)) {
                        0 -> vm.toggleWifi()
                        1 -> vm.startWifiScan()
                        2 -> {
                            if (connectedNet != null) {
                                vm.showDialog(
                                    S40Dialog(
                                        title = connectedNet.ssid,
                                        message = "Security: ${connectedNet.security.label}\nBand: ${connectedNet.bandLabel}\nSignal: ${connectedNet.rssi} dBm\nStatus: Connected",
                                        isConfirm = true,
                                        leftSoftLabel = "Disconnect",
                                        rightSoftLabel = "Back",
                                        onConfirm = { vm.disconnectWifi() }
                                    )
                                )
                            } else {
                                vm.openWifiNetworks()
                            }
                        }
                        3 -> vm.openWifiControlPanel()
                    }
                }
            }
            is S40Screen.WifiNetworks -> {
                val net = wifiNetworks.getOrNull(selectedIndex.coerceIn(0, (wifiNetworks.size - 1).coerceAtLeast(0)))
                val openConnectFor: (com.example.nativeos.NokiaNativeBridge.WifiNetworkRecord) -> Unit = { target ->
                    if (!target.security.requiresPassword) {
                        vm.connectWifiNetwork(target.ssid, "", target.security)
                    } else {
                        vm.showDialog(
                            S40Dialog(
                                title = target.ssid,
                                message = "Enter ${target.security.label} password:",
                                isInput = true,
                                isPassword = true,
                                inputType = com.example.engine.NokiaInputType.PASSWORD,
                                inputLabel = "Password",
                                onConfirmText = { pw ->
                                    vm.connectWifiNetwork(target.ssid, pw, target.security)
                                }
                            )
                        )
                    }
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (net != null) {
                                if (net.connected) {
                                    add(ContextOption("wifi_disc", "Disconnect") { vm.disconnectWifi() })
                                } else {
                                    add(ContextOption("wifi_conn", "Connect") { openConnectFor(net) })
                                }
                                add(
                                    ContextOption("wifi_info", "Network details") {
                                        vm.showDialog(
                                            S40Dialog(
                                                title = net.ssid,
                                                message = "BSSID: ${net.bssid.ifBlank { "-" }}\nSecurity: ${net.security.label}\nBand: ${net.bandLabel} (${net.freqMhz} MHz)\nSignal: ${net.rssi} dBm\nStatus: ${if (net.connected) "Connected" else if (net.saved) "Saved" else "Available"}"
                                            )
                                        )
                                    }
                                )
                                if (net.saved || net.connected) {
                                    add(
                                        ContextOption("wifi_forget", "Forget network") {
                                            vm.forgetWifiNetwork(net.ssid)
                                        }
                                    )
                                }
                            }
                            add(ContextOption("wifi_rescan", "Search again") { vm.startWifiScan() })
                            add(ContextOption("wifi_panel", "Open system Wi-Fi panel") { vm.openWifiControlPanel() })
                        }
                    )
                } else if (net != null) {
                    if (net.connected) {
                        vm.disconnectWifi()
                    } else {
                        openConnectFor(net)
                    }
                } else {
                    vm.startWifiScan()
                }
            }
            is S40Screen.WifiHotspot -> {
                val hotspotActiveNow = settings.wifiHotspotOn || hotspotLiveInfo.active
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("toggle", if (hotspotActiveNow) "Turn hotspot off" else "Turn hotspot on") { vm.toggleWifiHotspot() },
                            ContextOption("sec", "Security: ${settings.wifiHotspotSecurity}") { vm.cycleHotspotSecurity() },
                            ContextOption("ssid", "Edit network name") {
                                vm.showDialog(S40Dialog("Network name", "Hotspot SSID:", isInput = true, inputLabel = "SSID", inputInitial = settings.wifiHotspotSsid, onConfirmText = {
                                    vm.setSetting("wifi_hotspot_ssid", it)
                                }))
                            },
                            ContextOption("pw", "Edit password") {
                                vm.showDialog(S40Dialog("Password", "Min. 8 chars:", isInput = true, isPassword = true, inputType = com.example.engine.NokiaInputType.PASSWORD, inputLabel = "Password", inputInitial = settings.wifiHotspotPassword, onConfirmText = {
                                    if (com.example.nativeos.NokiaNativeBridge.connIsValidHotspotPassword(it, settings.wifiHotspotSecurity)) {
                                        vm.setSetting("wifi_hotspot_password", it)
                                    } else {
                                        vm.showToast("Password min. 8 chars")
                                    }
                                }))
                            },
                            ContextOption("sys_ap", "System Hotspot & tethering") { vm.openSystemHotspotSettings() }
                        )
                    )
                } else {
                    when (selectedIndex.coerceIn(0, 4)) {
                        0 -> vm.toggleWifiHotspot()
                        1 -> vm.showDialog(S40Dialog("Network name", "Hotspot SSID:", isInput = true, inputLabel = "SSID", inputInitial = settings.wifiHotspotSsid, onConfirmText = {
                            vm.setSetting("wifi_hotspot_ssid", it)
                        }))
                        2 -> vm.showDialog(S40Dialog("Password", "Min. 8 chars:", isInput = true, isPassword = true, inputType = com.example.engine.NokiaInputType.PASSWORD, inputLabel = "Password", inputInitial = settings.wifiHotspotPassword, onConfirmText = {
                            if (com.example.nativeos.NokiaNativeBridge.connIsValidHotspotPassword(it, settings.wifiHotspotSecurity)) {
                                vm.setSetting("wifi_hotspot_password", it)
                            } else {
                                vm.showToast("Password min. 8 chars")
                            }
                        }))
                        3 -> vm.cycleHotspotSecurity()
                        4 -> {
                            if (hotspotLiveInfo.active) {
                                vm.showDialog(
                                    S40Dialog(
                                        title = "Active Hotspot",
                                        message = "SSID: ${hotspotLiveInfo.liveSsid}\nPassword: ${hotspotLiveInfo.livePassword.ifBlank { "-" }}\nGateway: ${hotspotLiveInfo.gatewayIp}\nClients: ${hotspotLiveInfo.clientCount}",
                                        isConfirm = true,
                                        leftSoftLabel = "System sett.",
                                        rightSoftLabel = "Close",
                                        onConfirm = { vm.openSystemHotspotSettings() }
                                    )
                                )
                            } else {
                                vm.openSystemHotspotSettings()
                            }
                        }
                    }
                }
            }
            is S40Screen.CameraApp -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("lens", if (media.cameraFrontLens) "Camera: Front" else "Camera: Back") {
                                vm.toggleCameraLens()
                            })
                            add(ContextOption("video", "Switch to Video") { vm.replaceTopScreen(S40Screen.VideoRecorder) })
                            add(ContextOption("flash", "Flash: ${if (torchOn) "On" else "Off"}") {
                                val next = !torchOn
                                vm.setFlashlight(next)
                                com.example.nativeos.NokiaNativeBridge.cameraSetFlash(next)
                            })
                            add(ContextOption("grid", "Grid: ${if (settings.cameraGridEnabled) "On" else "Off"}") { vm.toggleCameraGrid() })
                            add(ContextOption("timer", "Self-timer: ${if (media.cameraTimerSec == 0) "Off" else "${media.cameraTimerSec}s"}") { vm.cycleCameraTimer() })
                            add(ContextOption("qual", "Quality: ${media.cameraQuality}") { vm.cycleCameraQuality() })
                            add(ContextOption("size", "Image size: ${media.cameraSize.substringBefore(" ")}") { vm.cycleCameraSize() })
                            add(ContextOption("eff", "Effect: ${media.cameraFilter}") { vm.cycleCameraFilter() })
                            add(ContextOption("wb", "White balance: ${media.cameraWhiteBalance}") { vm.cycleCameraWhiteBalance() })
                            add(ContextOption("night", "Night mode: ${if (media.cameraNightMode) "On" else "Off"}") { vm.toggleCameraNightMode() })
                            add(ContextOption("snd", "Camera sounds: ${if (media.cameraSounds) "On" else "Off"}") { vm.toggleCameraSounds() })
                            add(ContextOption("gal", "Go to Gallery") { vm.navigateTo(S40Screen.GalleryFolder("Images")) })
                        }
                    )
                } else {
                    requestCameraAndCapture(false)
                }
            }
            is S40Screen.VideoRecorder -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("lens", if (media.cameraFrontLens) "Camera: Front" else "Camera: Back") {
                                if (media.videoRecording) {
                                    vm.showToast("Stop recording first", 900L)
                                } else {
                                    vm.toggleCameraLens()
                                }
                            })
                            add(ContextOption("cam", "Switch to Camera") {
                                if (media.videoRecording) {
                                    vm.showToast("Stop recording first", 900L)
                                } else {
                                    vm.replaceTopScreen(S40Screen.CameraApp)
                                }
                            })
                            add(ContextOption("flash", "Flash: ${if (torchOn) "On" else "Off"}") {
                                val next = !torchOn
                                vm.setFlashlight(next)
                                com.example.nativeos.NokiaNativeBridge.cameraSetFlash(next)
                            })
                            add(ContextOption("night", "Night mode: ${if (media.cameraNightMode) "On" else "Off"}") { vm.toggleCameraNightMode() })
                            add(ContextOption("gal", "Go to Videos") {
                                if (media.videoRecording) {
                                    vm.showToast("Stop recording first", 900L)
                                } else {
                                    vm.navigateTo(S40Screen.GalleryFolder("Videos"))
                                }
                            })
                        }
                    )
                } else {
                    requestCameraAndCapture(true)
                }
            }
            is S40Screen.VideoPlayer -> {
                val curFile = files.find { it.id == s.fileId }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("orient", if (media.videoLandscape) "Portrait" else "Landscape") {
                                vm.toggleVideoLandscape()
                            })
                            add(ContextOption("mute", if (media.videoMuted) "Unmute" else "Mute") {
                                vm.toggleVideoMute()
                            })
                            if (curFile != null) {
                                add(ContextOption("det", "Details") {
                                    vm.showDialog(
                                        S40Dialog(
                                            curFile.name,
                                            "Folder: ${FileStorageEngine.folderDisplayName(curFile.folder)}\nSize: ${MediaMetadataCache.formatSizeLabel(curFile.sizeKb)}\nDuration: ${S40ViewModel.formatDuration(media.videoDurationMs / 1000)}\nType: ${curFile.mimeType}"
                                        )
                                    )
                                })
                                add(ContextOption("del", "Delete") {
                                    vm.showDialog(
                                        S40Dialog("Delete video", "Delete ${curFile.name}?", isConfirm = true, onConfirm = {
                                            vm.deleteFile(curFile)
                                            vm.navigateBack()
                                        })
                                    )
                                })
                            }
                        }
                    )
                } else {
                    videoPlayPauseTrigger += 1
                }
            }
            is S40Screen.MusicPlayer -> {
                val audioList = vm.activeMusicQueue()
                val activeAudio = audioList.firstOrNull { it.id == media.activeMusicFileId }
                    ?: audioList.getOrNull(media.trackIdx.coerceIn(0, (audioList.size - 1).coerceAtLeast(0)))
                val repText = when (media.repeatMode) {
                    2 -> "One"
                    1 -> "All"
                    else -> "Off"
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("shf", "Shuffle: ${if (media.shuffleOn) "On" else "Off"}") {
                                vm.toggleShuffle()
                            })
                            add(ContextOption("rpt", "Repeat: $repText") {
                                vm.cycleRepeatMode()
                            })
                            if (activeAudio != null) {
                                add(ContextOption("add_pl", "Add to playlist") {
                                    openAddToPlaylistSubMenu(activeAudio)
                                })
                            }
                            add(ContextOption("songs", "Songs") { vm.navigateTo(S40Screen.MusicSongs) })
                            add(ContextOption("playlists", "Playlists") { vm.navigateTo(S40Screen.Playlists) })
                            if (activeAudio != null) {
                                add(ContextOption("det", "Details") {
                                    val meta = MediaMetadataCache.peekMeta(activeAudio.resourceKey)
                                    val artist = meta?.artist?.takeIf { it.isNotBlank() } ?: "Unknown"
                                    val durMs = if (media.musicDurationMs > 0) media.musicDurationMs.toLong() else (meta?.durationMs ?: 0L)
                                    vm.showDialog(
                                        S40Dialog(
                                            activeAudio.name,
                                            "Artist: $artist\nDuration: ${MediaMetadataCache.formatDuration(durMs)}\nSize: ${MediaMetadataCache.formatSizeLabel(activeAudio.sizeKb)}\nFolder: ${FileStorageEngine.folderDisplayName(activeAudio.folder)}"
                                        )
                                    )
                                })
                            }
                        }
                    )
                } else {
                    vm.toggleMusicPlay()
                }
            }
            is S40Screen.MusicSongs -> {
                val tracks = vm.sortedMusicFiles()
                val song = tracks.getOrNull(selectedIndex.coerceIn(0, (tracks.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (song != null) {
                                add(ContextOption("play", "Play") { vm.openMediaFile(song) })
                            }
                            add(ContextOption("now", "Now playing") { vm.navigateTo(S40Screen.MusicPlayer) })
                            add(ContextOption("playlists", "Playlists") { vm.navigateTo(S40Screen.Playlists) })
                            if (song != null) {
                                add(ContextOption("add_pl", "Add to playlist") {
                                    openAddToPlaylistSubMenu(song)
                                })
                            }
                            add(ContextOption("sort", "Sort") { openMusicSortSubMenu() })
                            if (song != null) {
                                add(ContextOption("share", "Share") { vm.shareFile(song) })
                                add(ContextOption("det", "Details") {
                                    val meta = MediaMetadataCache.peekMeta(song.resourceKey)
                                    val artist = meta?.artist?.takeIf { it.isNotBlank() } ?: "Unknown"
                                    val durStr = MediaMetadataCache.formatDuration(meta?.durationMs ?: 0L)
                                    vm.showDialog(
                                        S40Dialog(
                                            song.name,
                                            "Artist: $artist\nDuration: $durStr\nSize: ${MediaMetadataCache.formatSizeLabel(song.sizeKb)}\nFolder: ${FileStorageEngine.folderDisplayName(song.folder)}"
                                        )
                                    )
                                })
                                add(ContextOption("del", "Delete") {
                                    vm.showDialog(
                                        S40Dialog("Delete song", "Delete ${song.name}?", isConfirm = true, onConfirm = {
                                            vm.deleteFile(song)
                                        })
                                    )
                                })
                            }
                        }
                    )
                } else {
                    song?.let { vm.openMediaFile(it) }
                }
            }
            is S40Screen.Playlists -> {
                val pl = playlists.getOrNull(selectedIndex.coerceIn(0, (playlists.size - 1).coerceAtLeast(0)))
                val openNewPlaylistDialog: () -> Unit = {
                    vm.showDialog(
                        S40Dialog(
                            title = "New playlist",
                            message = "Playlist name:",
                            isInput = true,
                            inputLabel = "Name",
                            inputInitial = "",
                            onConfirmText = { name -> vm.createPlaylist(name) }
                        )
                    )
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (pl != null) {
                                add(ContextOption("open", "Open") {
                                    vm.navigateTo(S40Screen.PlaylistDetail(pl.id, pl.name))
                                })
                                val plTracks = vm.playlistTrackFiles(pl.id)
                                if (plTracks.isNotEmpty()) {
                                    add(ContextOption("play_pl", "Play playlist") {
                                        vm.playAudioFromPlaylist(pl.id, plTracks.first())
                                    })
                                }
                            }
                            add(ContextOption("new_pl", "New playlist") { openNewPlaylistDialog() })
                            if (pl != null) {
                                add(ContextOption("ren_pl", "Rename playlist") {
                                    vm.showDialog(
                                        S40Dialog(
                                            title = "Rename playlist",
                                            message = "",
                                            isInput = true,
                                            inputLabel = "Name",
                                            inputInitial = pl.name,
                                            onConfirmText = { newName -> vm.renamePlaylist(pl, newName) }
                                        )
                                    )
                                })
                                add(ContextOption("del_pl", "Delete playlist") {
                                    vm.showDialog(
                                        S40Dialog("Delete playlist", "Delete '${pl.name}'?", isConfirm = true, onConfirm = {
                                            vm.deletePlaylist(pl)
                                        })
                                    )
                                })
                            }
                        }
                    )
                } else {
                    if (pl != null) {
                        vm.navigateTo(S40Screen.PlaylistDetail(pl.id, pl.name))
                    } else {
                        openNewPlaylistDialog()
                    }
                }
            }
            is S40Screen.PlaylistDetail -> {
                val plTracks = vm.playlistTrackFiles(s.playlistId)
                val track = plTracks.getOrNull(selectedIndex.coerceIn(0, (plTracks.size - 1).coerceAtLeast(0)))
                val curPl = playlists.find { it.id == s.playlistId }
                val openAddSongSubMenu: () -> Unit = {
                    val existingIds = plTracks.map { it.id }.toSet()
                    val available = vm.sortedMusicFiles().filterNot { it.id in existingIds }
                    if (available.isEmpty()) {
                        vm.showToast("All songs already added")
                    } else {
                        vm.setContextSubMenu(
                            options = available.map { song ->
                                ContextOption("addsong_${song.id}", song.name) {
                                    vm.addFileToPlaylist(s.playlistId, song.id, s.playlistName)
                                }
                            },
                            initialIdx = 0,
                            softkeys = Triple("Back", "Add", "Cancel")
                        )
                    }
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (track != null) {
                                add(ContextOption("play", "Play") {
                                    vm.playAudioFromPlaylist(s.playlistId, track)
                                })
                            }
                            add(ContextOption("add_song", "Add song") { openAddSongSubMenu() })
                            if (track != null) {
                                add(ContextOption("rem_song", "Remove from playlist") {
                                    vm.removeFileFromPlaylist(s.playlistId, track.id)
                                })
                            }
                            if (curPl != null) {
                                add(ContextOption("ren_pl", "Rename playlist") {
                                    vm.showDialog(
                                        S40Dialog(
                                            title = "Rename playlist",
                                            message = "",
                                            isInput = true,
                                            inputLabel = "Name",
                                            inputInitial = curPl.name,
                                            onConfirmText = { newName ->
                                                vm.renamePlaylist(curPl, newName)
                                                vm.replaceTopScreen(S40Screen.PlaylistDetail(curPl.id, newName.trim().take(40).ifBlank { curPl.name }))
                                            }
                                        )
                                    )
                                })
                                add(ContextOption("del_pl", "Delete playlist") {
                                    vm.showDialog(
                                        S40Dialog("Delete playlist", "Delete '${curPl.name}'?", isConfirm = true, onConfirm = {
                                            vm.deletePlaylist(curPl)
                                            vm.navigateBack()
                                        })
                                    )
                                })
                            }
                            add(ContextOption("all_songs", "All songs") { vm.navigateTo(S40Screen.MusicSongs) })
                        }
                    )
                } else {
                    if (track != null) {
                        vm.playAudioFromPlaylist(s.playlistId, track)
                    } else {
                        openAddSongSubMenu()
                    }
                }
            }
            is S40Screen.FmRadio -> {
                val openRadioStationsMenu: () -> Unit = {
                    val list = media.radioStations
                    if (list.isEmpty()) {
                        vm.ensureRadioStationsLoaded()
                        vm.showToast("Loading live stations...", 1200L)
                    } else {
                        vm.setContextMenu(
                            list.mapIndexed { idx, st ->
                                val active = idx == media.radioStationIndex
                                val prefix = if (active) "▶ " else ""
                                val meta = if (st.bitrateKbps > 0) " (${st.bitrateKbps}k)" else ""
                                ContextOption("st_$idx", "$prefix${st.name}$meta") {
                                    vm.selectRadioStationAt(idx, autoPlay = true)
                                }
                            }
                        )
                    }
                }
                val openRadioPresetsMenu: () -> Unit = {
                    val presets = media.radioPresets
                    val curSt = vm.currentRadioStation()
                    if (presets.isEmpty()) {
                        if (curSt != null) {
                            vm.toggleRadioPreset()
                        } else {
                            vm.showToast("No saved presets yet")
                        }
                    } else {
                        vm.setContextMenu(
                            buildList {
                                presets.forEachIndexed { idx, st ->
                                    add(ContextOption("pre_$idx", "${idx + 1}. ${st.name}") {
                                        vm.selectRadioPreset(idx, autoPlay = true)
                                    })
                                }
                                if (curSt != null) {
                                    val saved = presets.any { it.streamUrl.equals(curSt.streamUrl, ignoreCase = true) }
                                    add(ContextOption("pre_toggle", if (saved) "Remove current preset" else "Save current station") {
                                        vm.toggleRadioPreset()
                                    })
                                }
                            }
                        )
                    }
                }
                if (isLeftSoft) {
                    if (media.radioOfflineMode) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("play", if (media.radioHwPlaying) "Stop" else "Play") { vm.toggleFmRadio() },
                                ContextOption("mode", "Switch to Online Radio") { vm.setRadioMode(false) },
                                ContextOption("seek_up", "Seek forward (+)") { vm.seekHwRadio(true) },
                                ContextOption("seek_dn", "Seek backward (-)") { vm.seekHwRadio(false) },
                                ContextOption("step_up", "Tune +0.1 MHz") { vm.stepRadioStation(+1) },
                                ContextOption("step_dn", "Tune -0.1 MHz") { vm.stepRadioStation(-1) },
                                ContextOption("spk", if (media.fmLoudspeaker) "Headset audio" else "Loudspeaker") { vm.toggleFmLoudspeaker() },
                                ContextOption("hw_info", "Hardware status") {
                                    vm.refreshRadioHwStatus()
                                    vm.showToast(media.radioHwDriverName.ifBlank { "No FM chip" }, 1400L)
                                }
                            )
                        )
                    } else {
                        val curStation = vm.currentRadioStation()
                        val isPreset = curStation != null && media.radioPresets.any { it.streamUrl.equals(curStation.streamUrl, ignoreCase = true) }
                        val countryCode = media.radioRegion.trim().uppercase(Locale.US).ifBlank { "ALL" }
                        vm.setContextMenu(
                            buildList {
                                add(ContextOption("play", if (media.fmPlaying || media.fmBuffering) "Stop" else "Play") { vm.toggleFmRadio() })
                                add(ContextOption("mode", "Switch to Offline FM (HW)") { vm.setRadioMode(true) })
                                add(ContextOption("country", "Country - $countryCode") { vm.navigateTo(S40Screen.RadioCountryPicker) })
                                add(ContextOption("stations", "Stations (${media.radioStations.size})") { openRadioStationsMenu() })
                                add(ContextOption("presets", "Presets (${media.radioPresets.size})") { openRadioPresetsMenu() })
                                if (curStation != null) {
                                    add(ContextOption("save", if (isPreset) "Remove preset" else "Save preset") { vm.toggleRadioPreset() })
                                }
                                add(ContextOption("next", "Next station") { vm.stepRadioStation(+1) })
                                add(ContextOption("prev", "Prev station") { vm.stepRadioStation(-1) })
                                add(ContextOption("refresh", "Refresh stations") { vm.refreshRadioStations() })
                                add(ContextOption("spk", if (media.fmLoudspeaker) "Headset audio" else "Loudspeaker") { vm.toggleFmLoudspeaker() })
                            }
                        )
                    }
                } else {
                    vm.toggleFmRadio()
                }
            }
            is S40Screen.RadioCountryPicker -> {
                if (isLeftSoft) {
                    vm.setRadioCountrySearch("")
                    vm.navigateBack()
                } else if (selectedIndex == 0) {
                    vm.showDialog(
                        S40Dialog(
                            title = "Search country",
                            message = "Enter country name or code:",
                            isInput = true,
                            inputType = com.example.engine.NokiaInputType.TEXT,
                            inputLabel = "Country",
                            inputInitial = radioCountrySearch,
                            onConfirmText = { q -> vm.setRadioCountrySearch(q) }
                        )
                    )
                } else {
                    val countries = com.example.engine.RadioDirectoryClient.filterCountries(radioCountrySearch)
                    val chosen = countries.getOrNull(selectedIndex - 1)
                    if (chosen != null) {
                        vm.selectRadioRegion(chosen.code, chosen.name)
                    }
                }
            }
            is S40Screen.VoiceRecorder -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("rec", if (media.recordingVoice) "Stop & save" else "Record clip") { requestMicAndToggleVoiceRecord() },
                            ContextOption("recs", "Recordings folder") { vm.navigateTo(S40Screen.FileManagerFolder("Recordings")) }
                        )
                    )
                } else {
                    requestMicAndToggleVoiceRecord()
                }
            }
            is S40Screen.Stopwatch -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("toggle", if (org.swRunning) "Pause" else "Start") { vm.toggleStopwatch() },
                            ContextOption("lap", "Lap") { vm.lapStopwatch() },
                            ContextOption("reset", "Reset") { vm.resetStopwatch() }
                        )
                    )
                } else {
                    vm.toggleStopwatch()
                }
            }
            is S40Screen.CountdownTimer -> {
                if (isLeftSoft) {
                    val customTimerDialog: () -> Unit = {
                        vm.showDialog(
                            S40Dialog(
                                title = "Set timer",
                                message = "Seconds (10-3600):",
                                isInput = true,
                                isNumeric = true,
                                inputLabel = "Seconds",
                                inputInitial = org.timerInitialSeconds.toString(),
                                onConfirmText = { raw ->
                                    val secs = raw.trim().toIntOrNull()
                                    if (secs != null) vm.setTimerSeconds(secs)
                                    else vm.showToast("Invalid seconds")
                                }
                            )
                        )
                    }
                    vm.setContextMenu(
                        listOf(
                            ContextOption("toggle", if (org.timerRunning) "Pause" else "Start") { vm.toggleTimer() },
                            ContextOption("p30", "30 seconds") { vm.setTimerSeconds(30) },
                            ContextOption("p60", "1 minute") { vm.setTimerSeconds(60) },
                            ContextOption("p300", "5 minutes") { vm.setTimerSeconds(300) },
                            ContextOption("custom", "Custom time...", customTimerDialog),
                            ContextOption("reset", "Reset timer") { vm.setTimerSeconds(org.timerInitialSeconds) }
                        )
                    )
                } else {
                    vm.toggleTimer()
                }
            }
            is S40Screen.MessageRead -> {
                val msg = messages.find { it.id == s.messageId }
                if (msg != null) {
                    if (isLeftSoft) {
                        val atts = msg.allAttachments()
                        val hasAtt = atts.isNotEmpty()
                        val hasFailedRecs = msg.failedRecipientStatuses().isNotEmpty()
                        val isAudio = msg.type == "AUDIO" || msg.attachmentMime.startsWith("audio/")
                        vm.setContextMenu(
                            buildList {
                                if (hasFailedRecs) {
                                    add(ContextOption("retry_failed", "Retry failed") { vm.retryFailedRecipients(msg) })
                                }
                                add(ContextOption("reply", "Reply") { vm.replyToMessage(msg, asMms = false) })
                                add(ContextOption("reply_mms", "Reply via MMS") { vm.replyToMessage(msg, asMms = true) })
                                add(ContextOption("fwd", "Forward") { vm.forwardMessage(msg) })
                                if (msg.folder == "OUTBOX" && !hasFailedRecs) {
                                    add(ContextOption("resend", "Resend now") { vm.resendOutboxMessage(msg) })
                                }
                                if (isAudio) {
                                    add(ContextOption("play_aud", "Play audio") { vm.playMessageAudioAttachment(msg) })
                                }
                                if (hasAtt) {
                                    add(ContextOption("save_att", "Save media") { vm.saveMessageAttachmentToGallery(msg) })
                                }
                                if (msg.folder != "SAVED") {
                                    add(ContextOption("move_saved", "Move to Saved") { vm.moveMessageToSaved(msg) })
                                }
                                if (msg.senderOrRecipient.isNotBlank()) {
                                    add(ContextOption("call_sender", "Call ${msg.senderOrRecipient}") { vm.placeCall(msg.senderOrRecipient) })
                                }
                                add(ContextOption("details", "Message details") {
                                    val attLine = if (hasAtt) {
                                        "\nAttachments: " + atts.joinToString(", ") { "${it.name} (${it.sizeKb} KB)" }
                                    } else ""
                                    val simLine = if (msg.simSlot.isNotBlank()) "\nSIM: ${msg.simSlot}" else ""
                                    vm.showDialog(
                                        S40Dialog(
                                            "Message details",
                                            "Type: ${msg.type}\nPartner: ${msg.senderOrRecipient}\nStatus: ${msg.deliveryStatus}\nTime: ${settings.formatDateTime(msg.timestamp, includeYear = true)}$simLine$attLine"
                                        )
                                    )
                                })
                                if (msg.body.isNotBlank()) {
                                    add(ContextOption("copy_msg", "Copy message") {
                                        val res = com.example.platform.NokiaClipboard.copyText(msg.body)
                                        vm.showToast(if (res.isSuccess) "Copied" else res.message, 900L)
                                    })
                                    add(ContextOption("share_msg", "Share message") {
                                        val res = com.example.platform.NokiaShare.shareText(msg.body, msg.senderOrRecipient)
                                        if (!res.isSuccess) vm.showToast(res.message, 1000L)
                                    })
                                }
                                add(ContextOption("del", "Delete") { vm.deleteMessage(msg); vm.navigateBack() })
                            }
                        )
                    } else {
                        vm.replyToMessage(msg, asMms = msg.type == "MMS")
                    }
                }
            }
            is S40Screen.MessageCompose -> {
                if (isLeftSoft) {
                    val effectiveType = vm.effectiveComposeType(s.type)
                    val subjLimit = com.example.engine.SmsMmsUtils.maxSubjectCharsForType(effectiveType)
                    val openSubjectDialog: () -> Unit = {
                        vm.showDialog(
                            S40Dialog(
                                title = if (effectiveType == "EMAIL") "Mail subject" else "MMS subject",
                                message = "Enter message subject (max $subjLimit chars):",
                                isInput = true,
                                inputLabel = "Subject",
                                inputInitial = composeSubj,
                                maxLength = subjLimit,
                                onConfirmText = { vm.setComposeSubject(it) }
                            )
                        )
                    }
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("rcpt", "Add contact") { vm.navigateTo(S40Screen.MessageSendTo(effectiveType)) })
                            add(ContextOption("pick_file", "Add attachment") { vm.openComposeFilePicker() })
                            if (effectiveType == "SMS") {
                                add(ContextOption("to_mms", "Change to MMS") { vm.convertComposeToMms() })
                            }
                            add(ContextOption("subj", if (composeSubj.isBlank()) (if (effectiveType == "EMAIL") "Add subject" else "Add subject (MMS)") else "Edit subject", openSubjectDialog))
                            add(ContextOption("send", "Send") { vm.sendComposedMessage(s) })
                            add(ContextOption("gal_img", "Insert picture (Gallery)") {
                                val galleryImgs = files.filter {
                                    it.folder in setOf("Images", "Graphics", "Videos") || it.mimeType.startsWith("image/") || it.mimeType.startsWith("video/")
                                }
                                vm.setContextMenu(
                                    buildList {
                                        galleryImgs.take(12).forEach { f ->
                                            add(ContextOption("gal_${f.id}", "${f.name} (${f.sizeKb} KB)") {
                                                vm.attachFileItemToCompose(f)
                                            })
                                        }
                                        add(ContextOption("pick_img", "Choose from device...") {
                                            launchPicker(S40PickKind.MEDIA, folder = "Images") { imported ->
                                                vm.attachFileItemToCompose(imported)
                                            }
                                        })
                                    }
                                )
                            })
                            add(ContextOption("ins_sound", "Insert sound / Audio") {
                                val audioFiles = files.filter {
                                    it.folder in setOf("Music", "Recordings", "Tones") || it.mimeType.startsWith("audio/")
                                }
                                vm.setContextMenu(
                                    buildList {
                                        add(ContextOption("rec_clip", "Record voice clip") {
                                            vm.createVoiceClipForCompose()
                                        })
                                        audioFiles.take(10).forEach { f ->
                                            add(ContextOption("aud_${f.id}", "${f.name} (${f.sizeKb} KB)") {
                                                vm.attachFileItemToCompose(f)
                                            })
                                        }
                                        add(ContextOption("pick_aud", "Choose audio file...") {
                                            launchPicker(S40PickKind.AUDIO, folder = "Music") { imported ->
                                                vm.attachFileItemToCompose(imported)
                                            }
                                        })
                                    }
                                )
                            })
                            add(ContextOption("att_vcard", "Insert contact card") {
                                if (contacts.isEmpty()) {
                                    vm.showToast("No contacts saved")
                                } else {
                                    vm.setContextMenu(
                                        contacts.take(15).map { c ->
                                            ContextOption("vc_${c.id}", "${c.name} (${c.phone})") {
                                                vm.attachContactCardToCompose(c)
                                            }
                                        }
                                    )
                                }
                            })
                            add(ContextOption("att", "Import from device...") {
                                launchPicker(S40PickKind.ALL) { imported ->
                                    vm.attachFileItemToCompose(imported)
                                }
                            })
                            if (composeAttachments.isNotEmpty()) {
                                add(ContextOption("rm_att", "Remove all attachments") {
                                    vm.removeComposeAttachment()
                                })
                            }
                            add(ContextOption("tpl", "Insert template") { vm.navigateTo(S40Screen.MessageTemplates) })
                            add(ContextOption("draft", "Save to Drafts") { vm.saveMessageAsDraft(s.type) })
                            add(ContextOption("save", "Save to Saved items") { vm.saveMessageToSaved(s.type) })
                            add(ContextOption("info", "Message info") {
                                val seg = com.example.engine.SmsMmsUtils.calculateSmsSegments(textBuf, settings.smsCharacterSupport)
                                val attsKb = composeAttachments.sumOf { it.sizeKb.coerceAtLeast(1) }
                                val mmsKb = com.example.engine.SmsMmsUtils.estimateMmsSizeKb(composeSubj, textBuf, attsKb)
                                val bodyLimit = com.example.engine.SmsMmsUtils.maxBodyCharsForType(effectiveType, textBuf, settings.smsCharacterSupport)
                                val infoText = if (effectiveType in setOf("MMS", "AUDIO")) {
                                    "Type: $effectiveType\nChars: ${textBuf.length} / $bodyLimit\nAttachments: ${composeAttachments.size}\nSize: $mmsKb / ${com.example.engine.SmsMmsUtils.formatMmsLimitLabel(settings.mmsMaxSizeKb)}\nPacket data: ${if (settings.mobileDataEnabled) "On" else "Off"}"
                                } else {
                                    "Type: $effectiveType\nChars: ${seg.totalChars} / $bodyLimit\nEncoding: ${if (seg.isUnicode) "Unicode (UCS-2)" else "GSM 7-bit"}\nParts: ${seg.parts}\nSMSC: ${settings.smsCenter}"
                                }
                                vm.showDialog(S40Dialog("Message info", infoText))
                            })
                            addAll(vm.buildTextEditorContextOptions(allowShare = true))
                            add(ContextOption("exit_draft", "Back") { vm.exitComposeWithAutoDraft(s) })
                        }
                    )
                } else vm.handleComposeCenterOk(s)
            }
            is S40Screen.MessageSendTo -> {
                val safeIdx = selectedIndex.coerceIn(0, contacts.size)
                val isEmail = s.type.equals("EMAIL", ignoreCase = true)
                val enterLabel = if (isEmail) "Enter email address" else "Enter number"
                val openNumberInput: () -> Unit = {
                    vm.showDialog(
                        S40Dialog(
                            title = if (isEmail) "Enter email" else "Enter number",
                            message = if (isEmail) "Recipient e-mail address:" else "Recipient phone number:",
                            isInput = true,
                            isNumeric = !isEmail,
                            inputLabel = if (isEmail) "E-mail" else "Number",
                            inputInitial = "",
                            onConfirmText = { entered ->
                                if (vm.addComposeRecipientManual(entered)) {
                                    vm.navigateBack()
                                }
                            }
                        )
                    )
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (safeIdx == 0) {
                                add(ContextOption("num", enterLabel, openNumberInput))
                            } else {
                                val c = contacts.getOrNull(safeIdx - 1)
                                if (c != null) {
                                    val targetAddr = if (isEmail) c.email.ifBlank { c.phone } else c.phone
                                    add(ContextOption("add_rec", "Add ${c.name}") {
                                        vm.addComposeRecipientFromContact(c, targetAddr)
                                        vm.navigateBack()
                                    })
                                    add(ContextOption("send", "Send to ${c.name}") {
                                        vm.sendMessageToRecipient(s.type, targetAddr, popTwice = true)
                                    })
                                    add(ContextOption("pick", if (isEmail) "Use address only" else "Use number only") {
                                        vm.setComposeRecipient(targetAddr)
                                        vm.navigateBack()
                                    })
                                }
                                add(ContextOption("num", enterLabel, openNumberInput))
                            }
                        }
                    )
                } else {
                    if (safeIdx == 0) {
                        openNumberInput()
                    } else {
                        contacts.getOrNull(safeIdx - 1)?.let { c ->
                            val targetAddr = if (isEmail) c.email.ifBlank { c.phone } else c.phone
                            vm.addComposeRecipientFromContact(c, targetAddr)
                            vm.navigateBack()
                        }
                    }
                }
            }
            is S40Screen.NoteEdit -> {
                val ex = notes.find { it.id == s.noteId }
                val saveCurrentNote = {
                    val liveTitle = vm.recipientEditorState.value.text.trim().ifBlank { "Untitled" }
                    val bodyText = vm.textBuffer.value
                    if (ex == null && bodyText.isBlank() && liveTitle == "Untitled") {
                        vm.showToast("Note is empty", 900L)
                    } else {
                        vm.saveNote(
                            (ex ?: com.example.data.NoteEntity(title = liveTitle, body = bodyText))
                                .copy(title = liveTitle, body = bodyText, updatedAt = System.currentTimeMillis())
                        )
                        vm.setTextBuffer("")
                        vm.setComposeRecipient("")
                        vm.navigateBack()
                    }
                }
                if (isLeftSoft) {
                    vm.setContextMenu(vm.buildNoteEditOptions(s))
                } else {
                    saveCurrentNote()
                }
            }
            is S40Screen.GalleryHome -> {
                val mediaItems = vm.galleryMediaFiles()
                val f = mediaItems.getOrNull(selectedIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (f != null) {
                                add(ContextOption("open", if (FileStorageEngine.isVideoFile(f.name, f.mimeType, f.folder)) "Play video" else "View") {
                                    vm.openMediaFile(f)
                                })
                                add(ContextOption("share", "Share") { vm.shareFile(f) })
                            }
                            add(ContextOption("sort", "Sort") { openFileSortSubMenu() })
                            val galleryImages = vm.sortedImageFiles().filter {
                                it.resourceKey.isNotEmpty() && it.resourceKey != "camera_vga_black"
                            }
                            if (galleryImages.isNotEmpty()) {
                                add(ContextOption("slideshow", "Slideshow") { vm.openSlideshow(f?.id, galleryImages) })
                            }
                            add(ContextOption("folders", "Folders") { vm.navigateTo(S40Screen.GalleryFolder("Images")) })
                            add(ContextOption("cam", "Camera") { vm.navigateTo(S40Screen.CameraApp) })
                            if (f != null && (f.folder == "Images" || f.folder == "Graphics" || f.mimeType.startsWith("image/")) && f.resourceKey.isNotEmpty() && f.resourceKey != "camera_vga_black") {
                                add(ContextOption("edit_img", "Edit photo") { vm.openImageEditor(f) })
                                add(ContextOption("wp", "Set as wallpaper") {
                                    if (FileStorageEngine.isRealFilePath(f.resourceKey)) {
                                        vm.applyCustomWallpaper(f.resourceKey, f.name)
                                    } else {
                                        vm.applyPresetWallpaper(com.example.model.S40Wallpaper.fromId(f.resourceKey))
                                    }
                                })
                            }
                            if (f != null) {
                                add(ContextOption("det", "Details") {
                                    vm.showDialog(
                                        S40Dialog(
                                            f.name,
                                            "Folder: ${f.folder}\nSize: ${MediaMetadataCache.formatSizeLabel(f.sizeKb)}\n${f.contentText}"
                                        )
                                    )
                                })
                                add(ContextOption("del", "Delete") { vm.deleteFile(f) })
                            }
                        }
                    )
                } else {
                    f?.let { vm.openMediaFile(it) }
                }
            }
            is S40Screen.FileManagerHome -> {
                val sdCard = com.example.engine.S40SystemActions.readRemovableSdCard(context)
                val effStorage = if (activeFileStorage == "MemoryCard" && sdCard != null) "MemoryCard" else "Phone"
                val rows = com.example.ui.screens.buildFileManagerHomeRows(context, effStorage, sdCard)
                val row = rows.getOrNull(selectedIndex.coerceIn(0, (rows.size - 1).coerceAtLeast(0)))
                if (s.pickMode) {
                    when (row) {
                        is com.example.ui.screens.FileManagerHomeRow.StorageDrive -> {
                            activeFileStorage = row.storageId
                            vm.clearFileSearch()
                            vm.navigateTo(S40Screen.FileManagerFolder("", row.storageId, pickMode = true))
                        }
                        is com.example.ui.screens.FileManagerHomeRow.FolderRow -> {
                            vm.clearFileSearch()
                            vm.navigateTo(S40Screen.FileManagerFolder(row.folderKey, effStorage, pickMode = true))
                        }
                        null -> Unit
                    }
                } else if (isLeftSoft) {
                    val targetStorage = when (row) {
                        is com.example.ui.screens.FileManagerHomeRow.StorageDrive -> row.storageId
                        else -> effStorage
                    }
                    val targetPastePath = when (row) {
                        is com.example.ui.screens.FileManagerHomeRow.FolderRow -> row.folderKey
                        else -> ""
                    }
                    vm.setContextMenu(
                        buildList {
                            when (row) {
                                is com.example.ui.screens.FileManagerHomeRow.StorageDrive -> {
                                    add(ContextOption("open_root", "Open ${row.label} /") {
                                        activeFileStorage = row.storageId
                                        vm.clearFileSearch()
                                        vm.navigateTo(S40Screen.FileManagerFolder("", row.storageId))
                                    })
                                }
                                is com.example.ui.screens.FileManagerHomeRow.FolderRow -> {
                                    add(ContextOption("open", "Open") {
                                        vm.clearFileSearch()
                                        vm.navigateTo(S40Screen.FileManagerFolder(row.folderKey, effStorage))
                                    })
                                }
                                null -> Unit
                            }
                            if (fileClipboard.hasItem) {
                                val pasteLbl = if (row is com.example.ui.screens.FileManagerHomeRow.FolderRow) {
                                    "Paste in ${row.label}"
                                } else {
                                    "Paste in root /"
                                }
                                add(ContextOption("paste", pasteLbl) {
                                    vm.pasteClipboard(targetStorage, targetPastePath)
                                })
                                add(ContextOption("clr_clip", "Clear clipboard") {
                                    vm.clearFileClipboard()
                                })
                            }
                            add(ContextOption("new_dir", "New folder") {
                                val stLabel = if (targetStorage == "MemoryCard" && sdCard != null) sdCard.label else "Phone memory"
                                vm.showDialog(
                                    S40Dialog("New folder", "Create folder on $stLabel:", isInput = true, inputLabel = "Folder name", inputInitial = "", onConfirmText = { name ->
                                        if (name.isNotBlank()) vm.createFolder(name, targetStorage, "")
                                    })
                                )
                            })
                            if (row is com.example.ui.screens.FileManagerHomeRow.FolderRow) {
                                add(ContextOption("copy_dir", "Copy folder") {
                                    vm.setFileClipboardForFolder(row.folderKey, effStorage, isCut = false)
                                })
                                if (row.isCustom) {
                                    add(ContextOption("cut_dir", "Cut folder (Move)") {
                                        vm.setFileClipboardForFolder(row.folderKey, effStorage, isCut = true)
                                    })
                                    add(ContextOption("ren_dir", "Rename folder") {
                                        vm.showDialog(
                                            S40Dialog("Rename folder", "", isInput = true, inputLabel = "Folder name", inputInitial = row.folderKey, onConfirmText = { newName ->
                                                if (newName.isNotBlank()) vm.renameFolder(row.folderKey, newName, effStorage)
                                            })
                                        )
                                    })
                                    add(ContextOption("del_dir", "Delete folder") {
                                        vm.showDialog(
                                            S40Dialog("Delete folder", "Delete '${row.folderKey}' and its contents?", isConfirm = true, onConfirm = {
                                                vm.deleteFolder(row.folderKey, effStorage)
                                            })
                                        )
                                    })
                                }
                            }
                            if (sdCard != null) {
                                val nextStorage = if (effStorage == "MemoryCard") "Phone" else "MemoryCard"
                                val nextLabel = if (nextStorage == "MemoryCard") sdCard.label else "Phone memory"
                                add(ContextOption("switch_st", "Switch to $nextLabel") {
                                    activeFileStorage = nextStorage
                                    vm.setSelectedIndex(0)
                                })
                            }
                            add(ContextOption("sort", "Sort") { openFileSortSubMenu() })
                            add(ContextOption("mem", "Memory details") {
                                val usedKb = (FileStorageEngine.totalUsedBytes(context, effStorage) / 1024L).toInt()
                                val stats = com.example.engine.S40SystemActions.readDeviceStorageStats()
                                val freeStr = if (stats.freeBytes > 0L) com.example.engine.S40SystemActions.formatBytes(stats.freeBytes) else "—"
                                val totalStr = if (stats.totalBytes > 0L) com.example.engine.S40SystemActions.formatBytes(stats.totalBytes) else "—"
                                val sdLine = if (sdCard != null) {
                                    "\n${sdCard.label}: ${com.example.engine.S40SystemActions.formatBytes(sdCard.freeBytes)} free / ${com.example.engine.S40SystemActions.formatBytes(sdCard.totalBytes)}"
                                } else {
                                    "\nSD card: Not inserted"
                                }
                                vm.showDialog(
                                    S40Dialog(
                                        "Memory details",
                                        "App files: ${FileStorageEngine.formatSize(usedKb)}\nPhone free: $freeStr\nPhone total: $totalStr$sdLine\nFiles: ${files.size} • Apps: ${j2meApps.size}"
                                    )
                                )
                            })
                        }
                    )
                } else {
                    when (row) {
                        is com.example.ui.screens.FileManagerHomeRow.StorageDrive -> {
                            activeFileStorage = row.storageId
                            vm.clearFileSearch()
                            vm.navigateTo(S40Screen.FileManagerFolder("", row.storageId))
                        }
                        is com.example.ui.screens.FileManagerHomeRow.FolderRow -> {
                            vm.clearFileSearch()
                            vm.navigateTo(S40Screen.FileManagerFolder(row.folderKey, effStorage))
                        }
                        null -> Unit
                    }
                }
            }
            is S40Screen.FileManagerFolder, is S40Screen.GalleryFolder -> {
                val folderName = when (s) {
                    is S40Screen.FileManagerFolder -> s.folder
                    is S40Screen.GalleryFolder -> s.folder
                }
                val storageName = when (s) {
                    is S40Screen.FileManagerFolder -> s.storage
                    is S40Screen.GalleryFolder -> s.storage
                }
                val isFileMgr = s is S40Screen.FileManagerFolder
                val entries = FileStorageEngine.listDirectoryEntries(
                    context = context,
                    relPath = folderName,
                    storage = storageName,
                    dbFiles = files,
                    sortMode = fileSortMode,
                    searchQuery = fileSearchQuery,
                    includeDirectories = isFileMgr
                )
                val entry = entries.getOrNull(selectedIndex.coerceIn(0, (entries.size - 1).coerceAtLeast(0)))
                val dirEntry = entry as? com.example.engine.FileBrowserEntry.Directory
                val f = (entry as? com.example.engine.FileBrowserEntry.FileItem)?.entity
                val list = entries.filterIsInstance<com.example.engine.FileBrowserEntry.FileItem>().map { it.entity }
                val isJar = f?.name?.endsWith(".jar", ignoreCase = true) == true
                val isJad = f?.name?.endsWith(".jad", ignoreCase = true) == true
                val isJavaPkg = isJar || isJad
                val sdCard = com.example.engine.S40SystemActions.readRemovableSdCard(context)
                val targetStorageForNew = if (storageName == "MemoryCard" && sdCard != null) "MemoryCard" else "Phone"
                val normCurrentFolder = FileStorageEngine.sanitizeFolderPath(folderName)
                val isCustomCurrentFolder = normCurrentFolder.isNotBlank() && !FileStorageEngine.isBuiltInFolder(normCurrentFolder)
                val isPickMode = s is S40Screen.FileManagerFolder && s.pickMode
                if (isPickMode) {
                    when (entry) {
                        is com.example.engine.FileBrowserEntry.Directory -> {
                            vm.clearFileSearch()
                            vm.navigateTo(S40Screen.FileManagerFolder(entry.relPath, entry.storage, pickMode = true))
                        }
                        is com.example.engine.FileBrowserEntry.FileItem -> {
                            vm.attachFileItemToComposeFromPicker(entry.entity)
                        }
                        null -> Unit
                    }
                } else if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (dirEntry != null) {
                                add(ContextOption("open_dir", "Open folder") {
                                    vm.clearFileSearch()
                                    vm.navigateTo(S40Screen.FileManagerFolder(dirEntry.relPath, dirEntry.storage))
                                })
                                if (fileClipboard.hasItem) {
                                    add(ContextOption("paste_in", "Paste inside ${dirEntry.name}") {
                                        vm.pasteClipboard(dirEntry.storage, dirEntry.relPath)
                                    })
                                    add(ContextOption("paste", "Paste here") {
                                        vm.pasteClipboard(targetStorageForNew, normCurrentFolder)
                                    })
                                    add(ContextOption("clr_clip", "Clear clipboard") {
                                        vm.clearFileClipboard()
                                    })
                                }
                                add(ContextOption("copy_dir", "Copy") {
                                    vm.setFileClipboardForFolder(dirEntry.relPath, dirEntry.storage, isCut = false)
                                })
                                if (!dirEntry.isBuiltIn) {
                                    add(ContextOption("cut_dir", "Cut (Move)") {
                                        vm.setFileClipboardForFolder(dirEntry.relPath, dirEntry.storage, isCut = true)
                                    })
                                    add(ContextOption("ren_dir", "Rename") {
                                        vm.showDialog(
                                            S40Dialog("Rename folder", "", isInput = true, inputLabel = "Folder name", inputInitial = dirEntry.name, onConfirmText = { newName ->
                                                if (newName.isNotBlank()) vm.renameFolder(dirEntry.relPath, newName, dirEntry.storage)
                                            })
                                        )
                                    })
                                    add(ContextOption("mv_dir", "Move to folder") {
                                        val phoneDirs = listOf("" to "Phone root /") +
                                            FileStorageEngine.listAllSubdirectories(context, "Phone")
                                                .map { it to "Phone / $it" }
                                        val sdDirs = if (sdCard != null) {
                                            listOf("" to "${sdCard.label} root /") +
                                                FileStorageEngine.listAllSubdirectories(context, "MemoryCard")
                                                    .map { it to "${sdCard.label} / $it" }
                                        } else emptyList()
                                        val allTargets = (phoneDirs.map { Triple("Phone", it.first, it.second) } +
                                            sdDirs.map { Triple("MemoryCard", it.first, it.second) })
                                            .filterNot { (st, rel, _) ->
                                                st == dirEntry.storage && (rel == dirEntry.relPath || rel.startsWith("${dirEntry.relPath}/"))
                                            }
                                        vm.setContextMenu(
                                            allTargets.map { (st, rel, lbl) ->
                                                ContextOption("mvdir_${st}_$rel", lbl) {
                                                    vm.moveFolderTo(dirEntry.relPath, dirEntry.storage, rel, st)
                                                }
                                            }
                                        )
                                    })
                                    add(ContextOption("del_dir", "Delete") {
                                        vm.showDialog(
                                            S40Dialog("Delete folder", "Delete '${dirEntry.name}' and its contents?", isConfirm = true, onConfirm = {
                                                vm.deleteFolder(dirEntry.relPath, dirEntry.storage)
                                            })
                                        )
                                    })
                                }
                                add(ContextOption("det_dir", "Details") {
                                    val stLabel = if (dirEntry.storage == "MemoryCard") (sdCard?.label ?: "Memory card") else "Phone memory"
                                    val dateText = settings.formatDateTime(dirEntry.modifiedAt, includeYear = true)
                                    vm.showDialog(
                                        S40Dialog(
                                            dirEntry.name,
                                            "Path: ${dirEntry.relPath}\nStorage: $stLabel\nItems: ${dirEntry.childCount}\nType: ${if (dirEntry.isBuiltIn) "System folder" else "User folder"}\nModified: $dateText"
                                        )
                                    )
                                })
                            }
                            if (f != null && isJavaPkg) {
                                add(ContextOption("inst", "Install app / game") {
                                    if (isJar) vm.installJarFile(f) else vm.installJadFile(f)
                                })
                            }
                            if (f != null) {
                                val openLbl = when {
                                    isJavaPkg -> "View details"
                                    FileStorageEngine.isVideoFile(f.name, f.mimeType, f.folder) -> "Play video"
                                    FileStorageEngine.isAudioFile(f.name, f.mimeType, f.folder) -> "Play audio"
                                    else -> "Open"
                                }
                                add(ContextOption("open", openLbl) {
                                    if (isJavaPkg) vm.navigateTo(S40Screen.FileDetail(f.id)) else vm.openMediaFile(f)
                                })
                                add(ContextOption("share", "Share") { vm.shareFile(f) })
                                val isImgFile = f.folder == "Images" || f.folder == "Graphics" || f.folder == "Themes" || f.mimeType.startsWith("image/")
                                if (isImgFile && f.resourceKey.isNotEmpty() && f.resourceKey != "camera_vga_black") {
                                    add(ContextOption("slideshow", "Slideshow") {
                                        val imgs = list.filter {
                                            (it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/")) &&
                                                it.resourceKey.isNotEmpty() && it.resourceKey != "camera_vga_black"
                                        }
                                        vm.openSlideshow(f.id, imgs)
                                    })
                                    add(ContextOption("edit_img", "Edit photo") { vm.openImageEditor(f) })
                                    add(ContextOption("wp", "Set as wallpaper") {
                                        if (FileStorageEngine.isRealFilePath(f.resourceKey)) {
                                            vm.applyCustomWallpaper(f.resourceKey, f.name)
                                        } else {
                                            vm.applyPresetWallpaper(com.example.model.S40Wallpaper.fromId(f.resourceKey))
                                        }
                                    })
                                }
                                if (isFileMgr && fileClipboard.hasItem) {
                                    add(ContextOption("paste", "Paste here") {
                                        vm.pasteClipboard(targetStorageForNew, normCurrentFolder)
                                    })
                                    add(ContextOption("clr_clip", "Clear clipboard") {
                                        vm.clearFileClipboard()
                                    })
                                }
                                add(ContextOption("copy_clip", "Copy") {
                                    vm.setFileClipboardForFile(f, isCut = false)
                                })
                                add(ContextOption("cut_clip", "Cut (Move)") {
                                    vm.setFileClipboardForFile(f, isCut = true)
                                })
                                add(ContextOption("dup", "Duplicate here") { vm.copyFile(f) })
                                add(ContextOption("ren", "Rename") {
                                    vm.showDialog(
                                        S40Dialog("Rename", "", isInput = true, inputLabel = "Name", inputInitial = f.name, onConfirmText = {
                                            if (it.isNotBlank()) vm.renameFile(f, it.trim())
                                        })
                                    )
                                })
                                add(ContextOption("move", "Move to folder") {
                                    val phoneTargets = (listOf("" to "Phone root /") +
                                        FileStorageEngine.listAllSubdirectories(context, "Phone")
                                            .map { it to "Phone / $it" })
                                        .map { Triple("Phone", it.first, it.second) }
                                    val sdTargets = if (sdCard != null) {
                                        (listOf("" to "${sdCard.label} root /") +
                                            FileStorageEngine.listAllSubdirectories(context, "MemoryCard")
                                                .map { it to "${sdCard.label} / $it" })
                                            .map { Triple("MemoryCard", it.first, it.second) }
                                    } else emptyList()
                                    val curSt = f.storage.ifBlank { "Phone" }
                                    val curDir = FileStorageEngine.sanitizeFolderPath(f.folder)
                                    val targets = (phoneTargets + sdTargets).filterNot { (st, rel, _) ->
                                        st == curSt && rel == curDir
                                    }
                                    vm.setContextMenu(
                                        targets.map { (st, rel, lbl) ->
                                            ContextOption("mv_${st}_$rel", lbl) {
                                                vm.moveFileToFolder(f, rel, st)
                                            }
                                        }
                                    )
                                })
                                add(ContextOption("det", "Details") {
                                    val dateText = settings.formatDateTime(f.createdAt, includeYear = true)
                                    val stLabel = if (f.storage == "MemoryCard") (sdCard?.label ?: "Memory card") else "Phone memory"
                                    val locLabel = if (FileStorageEngine.sanitizeFolderPath(f.folder).isEmpty()) "Root /" else FileStorageEngine.sanitizeFolderPath(f.folder)
                                    vm.showDialog(
                                        S40Dialog(
                                            f.name,
                                            "Path: $locLabel\nStorage: $stLabel\nSize: ${FileStorageEngine.formatSize(f.sizeKb)}\nType: ${f.mimeType}\nDate: $dateText"
                                        )
                                    )
                                })
                                add(ContextOption("del", "Delete") {
                                    vm.showDialog(
                                        S40Dialog("Delete file", "Delete ${f.name}?", isConfirm = true, onConfirm = {
                                            vm.deleteFile(f)
                                        })
                                    )
                                })
                            }
                            if (dirEntry == null && f == null && isFileMgr && fileClipboard.hasItem) {
                                add(ContextOption("paste", "Paste here") {
                                    vm.pasteClipboard(targetStorageForNew, normCurrentFolder)
                                })
                                add(ContextOption("clr_clip", "Clear clipboard") {
                                    vm.clearFileClipboard()
                                })
                            }
                            if (isFileMgr) {
                                add(ContextOption("new_dir", "New folder") {
                                    val parentLabel = if (normCurrentFolder.isEmpty()) "root /" else normCurrentFolder
                                    vm.showDialog(
                                        S40Dialog("New folder", "Create inside $parentLabel:", isInput = true, inputLabel = "Folder name", inputInitial = "", onConfirmText = { name ->
                                            if (name.isNotBlank()) vm.createFolder(name, targetStorageForNew, normCurrentFolder)
                                        })
                                    )
                                })
                            }
                            add(ContextOption("new_txt", "New text file") {
                                vm.showDialog(
                                    S40Dialog("New text file", "File name:", isInput = true, inputLabel = "note.txt", inputInitial = "note.txt", onConfirmText = { name ->
                                        if (name.isNotBlank()) vm.createGalleryFolderFile(name.trim(), normCurrentFolder, targetStorageForNew)
                                    })
                                )
                            })
                            add(ContextOption("sort", "Sort") { openFileSortSubMenu() })
                            add(ContextOption("search", if (fileSearchQuery.isNotBlank()) "Edit filter ($fileSearchQuery)" else "Find file") {
                                vm.showDialog(
                                    S40Dialog("Find file", "Filter by name (empty clears):", isInput = true, inputLabel = "Name", inputInitial = fileSearchQuery, onConfirmText = { q ->
                                        vm.setFileSearchQuery(q)
                                    })
                                )
                            })
                            if (fileSearchQuery.isNotBlank()) {
                                add(ContextOption("clr_search", "Clear filter") { vm.clearFileSearch() })
                            }
                            if (normCurrentFolder == "Images") {
                                add(ContextOption("cam", "Camera") { vm.navigateTo(S40Screen.CameraApp) })
                            }
                            if (isFileMgr && isCustomCurrentFolder) {
                                val currentBaseName = normCurrentFolder.substringAfterLast('/')
                                add(ContextOption("ren_cur_dir", "Rename current folder") {
                                    vm.showDialog(
                                        S40Dialog("Rename folder", "", isInput = true, inputLabel = "Folder name", inputInitial = currentBaseName, onConfirmText = { newName ->
                                            if (newName.isNotBlank()) {
                                                val clean = FileStorageEngine.sanitizeFolderName(newName)
                                                if (clean.isNotBlank()) {
                                                    vm.renameFolder(normCurrentFolder, clean, targetStorageForNew) { _ ->
                                                        vm.navigateBack()
                                                    }
                                                }
                                            }
                                        })
                                    )
                                })
                                add(ContextOption("del_cur_dir", "Delete current folder") {
                                    vm.showDialog(
                                        S40Dialog("Delete folder", "Delete '$currentBaseName' and its contents?", isConfirm = true, onConfirm = {
                                            vm.deleteFolder(normCurrentFolder, targetStorageForNew) { ok ->
                                                if (ok) vm.navigateBack()
                                            }
                                        })
                                    )
                                })
                            }
                        }
                    )
                } else {
                    when (entry) {
                        is com.example.engine.FileBrowserEntry.Directory -> {
                            vm.clearFileSearch()
                            vm.navigateTo(S40Screen.FileManagerFolder(entry.relPath, entry.storage))
                        }
                        is com.example.engine.FileBrowserEntry.FileItem -> {
                            vm.openMediaFile(entry.entity)
                        }
                        null -> Unit
                    }
                }
            }
            is S40Screen.FileDetail -> {
                val f = files.find { it.id == s.fileId }
                if (f != null && isLeftSoft) {
                    val isImage = f.folder == "Images" || f.folder == "Graphics" || f.folder == "Themes" || f.mimeType.startsWith("image/")
                    val isJar = f.name.endsWith(".jar", ignoreCase = true)
                    val isJad = f.name.endsWith(".jad", ignoreCase = true)
                    vm.setContextMenu(
                        buildList {
                            if (isJar || isJad) {
                                add(ContextOption("inst", "Install app / game") {
                                    if (isJar) vm.installJarFile(f) else vm.installJadFile(f)
                                })
                            }
                            if (isImage) {
                                if (f.resourceKey.isNotEmpty() && f.resourceKey != "camera_vga_black") {
                                    add(ContextOption("slideshow", "Slideshow") {
                                        val imgs = vm.sortedImageFiles().filter {
                                            it.resourceKey.isNotEmpty() && it.resourceKey != "camera_vga_black"
                                        }
                                        vm.openSlideshow(f.id, imgs)
                                    })
                                    add(ContextOption("edit_img", "Edit photo") { vm.openImageEditor(f) })
                                }
                                add(ContextOption("zi", "Zoom in") { vm.zoomViewerStep(true) })
                                add(ContextOption("zo", "Zoom out") { vm.zoomViewerStep(false) })
                                add(ContextOption("zr", "Reset zoom") { vm.resetViewer() })
                                if (f.resourceKey.isNotEmpty() && f.resourceKey != "camera_vga_black") {
                                    add(ContextOption("wp", "Set as wallpaper") {
                                        if (FileStorageEngine.isRealFilePath(f.resourceKey)) {
                                            vm.applyCustomWallpaper(f.resourceKey, f.name)
                                        } else {
                                            vm.applyPresetWallpaper(com.example.model.S40Wallpaper.fromId(f.resourceKey))
                                        }
                                    })
                                }
                            }
                            add(ContextOption("share", "Share") { vm.shareFile(f) })
                            add(ContextOption("copy", "Copy") { vm.copyFile(f) })
                            add(ContextOption("det", "Details") {
                                vm.showDialog(
                                    S40Dialog(
                                        f.name,
                                        "Folder: ${FileStorageEngine.folderDisplayName(f.folder)}\nSize: ${FileStorageEngine.formatSize(f.sizeKb)}\nType: ${f.mimeType}"
                                    )
                                )
                            })
                            add(ContextOption("del", "Delete") {
                                vm.showDialog(
                                    S40Dialog("Delete file", "Delete ${f.name}?", isConfirm = true, onConfirm = {
                                        vm.deleteFile(f)
                                        vm.navigateBack()
                                    })
                                )
                            })
                        }
                    )
                } else if (f != null) {
                    val isJar = f.name.endsWith(".jar", ignoreCase = true)
                    val isJad = f.name.endsWith(".jad", ignoreCase = true)
                    when {
                        isJar -> vm.installJarFile(f)
                        isJad -> vm.installJadFile(f)
                        else -> Unit
                    }
                }
            }
            is S40Screen.ImageEditor -> {
                val f = files.find { it.id == s.fileId }
                if (f != null) {
                    val openTextDialog: () -> Unit = {
                        vm.showDialog(
                            S40Dialog(
                                title = "Add text",
                                message = "Caption to overlay on photo:",
                                isInput = true,
                                inputLabel = "Text (max 80 chars)",
                                inputInitial = vm.imageEditState.value.overlayText,
                                onConfirmText = { txt -> vm.setEditOverlayText(txt) }
                            )
                        )
                    }
                    val runTool: (EditorTool) -> Unit = { tool ->
                        when (tool) {
                            EditorTool.ROTATE_LEFT -> vm.rotateEditImageLeft()
                            EditorTool.ROTATE_RIGHT -> vm.rotateEditImage()
                            EditorTool.ROTATE_180 -> vm.rotateEditImage180()
                            EditorTool.FLIP_H -> vm.flipEditImageH()
                            EditorTool.FLIP_V -> vm.flipEditImageV()
                            EditorTool.FILTER -> vm.cycleEditFilter()
                            EditorTool.BRIGHT -> vm.cycleEditBrightness()
                            EditorTool.TEXT -> openTextDialog()
                            EditorTool.COLOR -> vm.cycleEditTextColor()
                            EditorTool.POS -> vm.cycleEditTextPosition()
                            EditorTool.SAVE -> vm.saveEditedImageCopy(f)
                        }
                    }
                    if (isLeftSoft) {
                        val curEdit = vm.imageEditState.value
                        val curBriLabel = if (curEdit.brightness > 0) "+${curEdit.brightness}" else "${curEdit.brightness}"
                        vm.setContextMenu(
                            buildList {
                                add(ContextOption("save", "Save edited copy") { vm.saveEditedImageCopy(f) })
                                add(ContextOption("save_wp", "Save & set wallpaper") { vm.saveEditedImageCopy(f, setAsWallpaper = true) })
                                add(ContextOption("filter", "Filter: ${curEdit.filter.label}") { vm.cycleEditFilter() })
                                add(ContextOption("bright", "Brightness: $curBriLabel") { vm.cycleEditBrightness() })
                                add(ContextOption("rot_l", "Rotate left 90°") { vm.rotateEditImageLeft() })
                                add(ContextOption("rot_r", "Rotate right 90°") { vm.rotateEditImage() })
                                add(ContextOption("rot_180", "Rotate 180°") { vm.rotateEditImage180() })
                                add(ContextOption("tilt_l", "Tilt left -15°") { vm.rotateEditImageBy(-15) })
                                add(ContextOption("tilt_r", "Tilt right +15°") { vm.rotateEditImageBy(15) })
                                if (curEdit.rotationDeg != 0) {
                                    add(ContextOption("rot_rst", "Reset rotation (${curEdit.rotationDeg}°)") { vm.resetEditRotation() })
                                }
                                add(ContextOption("fh", if (curEdit.flipH) "Undo flip horizontal" else "Flip horizontal") { vm.flipEditImageH() })
                                add(ContextOption("fv", if (curEdit.flipV) "Undo flip vertical" else "Flip vertical") { vm.flipEditImageV() })
                                add(ContextOption("txt", if (curEdit.overlayText.isBlank()) "Add text" else "Edit text") { openTextDialog() })
                                add(ContextOption("col", "Text color: ${curEdit.textColor.label}") { vm.cycleEditTextColor() })
                                add(ContextOption("pos", "Text position: ${curEdit.textPosition.label}") { vm.cycleEditTextPosition() })
                                if (curEdit.overlayText.isNotBlank()) {
                                    add(ContextOption("clr_txt", "Clear text") { vm.clearEditOverlayText() })
                                }
                                if (curEdit.undoStack.isNotEmpty()) {
                                    add(ContextOption("undo", "Undo last edit") { vm.undoEditImage() })
                                }
                                if (curEdit.hasChanges) {
                                    add(ContextOption("reset", "Reset all edits") { vm.resetEditImage() })
                                }
                                add(ContextOption("discard", "Discard & back") { vm.navigateBack() })
                            }
                        )
                    } else {
                        val activeTool = EditorTool.entries[vm.imageEditState.value.activeToolIndex.coerceIn(0, EditorTool.entries.lastIndex)]
                        runTool(activeTool)
                    }
                }
            }
            is S40Screen.Slideshow -> {
                val imgs = files.filter {
                    (it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/")) &&
                        it.resourceKey.isNotEmpty() && it.resourceKey != "camera_vga_black"
                }
                val curFile = imgs.getOrNull(slideshowState.currentIndex.coerceIn(0, (imgs.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("play", if (slideshowState.isPlaying) "Pause" else "Play") { vm.toggleSlideshowPlay() })
                            if (imgs.size > 1) {
                                add(ContextOption("next", "Next photo") { vm.stepSlideshow(+1, imgs.size) })
                                add(ContextOption("prev", "Previous photo") { vm.stepSlideshow(-1, imgs.size) })
                            }
                            add(ContextOption("spd", "Speed: ${slideshowState.intervalSec}s") { vm.cycleSlideshowSpeed() })
                            add(ContextOption("shuf", "Shuffle: ${if (slideshowState.shuffle) "On" else "Off"}") { vm.toggleSlideshowShuffle() })
                            if (curFile != null) {
                                add(ContextOption("edit", "Edit this photo") { vm.openImageEditor(curFile) })
                                add(ContextOption("wp", "Set as wallpaper") {
                                    if (FileStorageEngine.isRealFilePath(curFile.resourceKey)) {
                                        vm.applyCustomWallpaper(curFile.resourceKey, curFile.name)
                                    } else {
                                        vm.applyPresetWallpaper(com.example.model.S40Wallpaper.fromId(curFile.resourceKey))
                                    }
                                })
                            }
                            add(ContextOption("exit", "Exit slideshow") { vm.navigateBack() })
                        }
                    )
                } else {
                    vm.toggleSlideshowPlay()
                }
            }
            is S40Screen.MediaHome -> {
                val videoItems = vm.sortedVideoFiles()
                val f = videoItems.getOrNull(selectedIndex.coerceIn(0, (videoItems.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (f != null) {
                                add(ContextOption("open", "Play video") { vm.openMediaFile(f) })
                                add(ContextOption("share", "Share") { vm.shareFile(f) })
                            }
                            add(ContextOption("sort", "Sort") { openFileSortSubMenu() })
                            add(ContextOption("rec", "Record video") { vm.navigateTo(S40Screen.VideoRecorder) })
                            add(ContextOption("files", "Open Files") { vm.navigateTo(S40Screen.FileManagerHome()) })
                            if (f != null) {
                                add(ContextOption("det", "Details") {
                                    val meta = MediaMetadataCache.peekMeta(f.resourceKey)
                                    val durStr = MediaMetadataCache.formatDuration(meta?.durationMs ?: 0L)
                                    vm.showDialog(
                                        S40Dialog(
                                            f.name,
                                            "Folder: ${f.folder}\nDuration: $durStr\nSize: ${MediaMetadataCache.formatSizeLabel(f.sizeKb)}\n${f.contentText}"
                                        )
                                    )
                                })
                                add(ContextOption("del", "Delete") { vm.deleteFile(f) })
                            }
                        }
                    )
                } else {
                    f?.let { vm.openMediaFile(it) }
                }
            }
            is S40Screen.OrganiserHome -> {
                when (NokiaNativeBridge.uiOrganiserHomeRouteForIndex(selectedIndex)) {
                    "to_do_list" -> vm.navigateTo(S40Screen.ToDoList)
                    "notes_list" -> vm.navigateTo(S40Screen.NotesList)
                    "countdown_timer" -> vm.navigateTo(S40Screen.CountdownTimer)
                    "stopwatch" -> vm.navigateTo(S40Screen.Stopwatch)
                    "toggle_flashlight" -> vm.toggleFlashlight()
                }
            }
            is S40Screen.ApplicationsHome, is S40Screen.AppCategory -> {
                val app = j2meApps.getOrNull(selectedIndex.coerceIn(0, (j2meApps.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (app != null) {
                                val permsCount = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app.jadMeta).size
                                add(ContextOption("open", "Open") { vm.navigateTo(S40Screen.J2meRunner(app.id)) })
                                add(ContextOption("perms", "Permissions") { vm.navigateTo(S40Screen.AppPermissionDetail(app.id)) })
                                add(ContextOption("details", "Details") {
                                    vm.showDialog(
                                        S40Dialog(
                                            app.name,
                                            "Version: ${app.version}\nVendor: ${app.vendor}\nSize: ${app.sizeKb} KB\nFile: ${app.jarName}\nPermissions: $permsCount"
                                        )
                                    )
                                })
                                add(ContextOption("uninstall", "Uninstall") {
                                    vm.showDialog(S40Dialog("Uninstall", "Uninstall ${app.name}?", isConfirm = true, onConfirm = {
                                        vm.uninstallApp(app)
                                    }))
                                })
                            }
                            add(ContextOption("files", "Files → Apps & games") { vm.navigateTo(S40Screen.FileManagerFolder("Apps")) })
                        }
                    )
                } else {
                    app?.let { vm.navigateTo(S40Screen.J2meRunner(it.id)) }
                }
            }
            is S40Screen.PermissionManagerScreen -> {
                val app = j2meApps.getOrNull(selectedIndex.coerceIn(0, (j2meApps.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (app != null) {
                                add(ContextOption("manage", "Permissions & uninstall") { vm.navigateTo(S40Screen.AppPermissionDetail(app.id)) })
                                add(ContextOption("open", "Open app") { vm.navigateTo(S40Screen.J2meRunner(app.id)) })
                                add(ContextOption("details", "Details") {
                                    val declared = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app.jadMeta)
                                    val denied = declared.count { p ->
                                        permRecords.find { it.appId == app.id && it.permission == p.id }?.decision == "DONT_ALLOW"
                                    }
                                    vm.showDialog(
                                        S40Dialog(
                                            app.name,
                                            "Version: ${app.version}\nVendor: ${app.vendor}\nSize: ${app.sizeKb} KB\nPermissions: ${declared.size} (${denied} denied)"
                                        )
                                    )
                                })
                                add(ContextOption("uninstall", "Uninstall") {
                                    vm.showDialog(S40Dialog("Uninstall", "Uninstall ${app.name}?", isConfirm = true, onConfirm = {
                                        vm.uninstallApp(app)
                                    }))
                                })
                            }
                            add(ContextOption("log", "Access log") { vm.navigateTo(S40Screen.PermissionHistory) })
                            add(ContextOption("reset", "Reset all permissions") {
                                vm.showDialog(S40Dialog("Reset permissions", "Reset all app permissions?", isConfirm = true, onConfirm = {
                                    vm.resetAllPermissions()
                                }))
                            })
                        }
                    )
                } else {
                    app?.let { vm.navigateTo(S40Screen.AppPermissionDetail(it.id)) }
                }
            }
            is S40Screen.WebHome -> {
                when (NokiaNativeBridge.uiWebHomeRouteForIndex(selectedIndex)) {
                    "browser_address_bar" -> vm.openBrowserAddressBar("")
                    "web_browser_view" -> vm.navigateTo(S40Screen.WebBrowserView(settings.browserHome))
                    "bookmarks_list" -> vm.navigateTo(S40Screen.BookmarksList("Bookmarks"))
                    "browser_history" -> vm.navigateTo(S40Screen.BookmarksList("History"))
                    "browser_downloads" -> vm.navigateTo(S40Screen.BrowserDownloads)
                    "browser_tabs" -> vm.navigateTo(S40Screen.BrowserTabs)
                    "browser_settings" -> vm.navigateTo(S40Screen.BrowserSettings)
                    "clear_browsing_data" -> vm.clearBrowsingData()
                }
            }
            is S40Screen.BrowserAddressBar -> {
                val q = browserAddressEditor.text.trim().lowercase(Locale.US)
                val suggestions = bookmarks.filter {
                    q.isEmpty() || it.title.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
                }.distinctBy { it.url }.take(6)
                val pickedUrl = suggestions.getOrNull(selectedIndex.coerceIn(0, (suggestions.size - 1).coerceAtLeast(0)))?.url
                if (isLeftSoft) {
                    val typed = browserAddressEditor.text.trim()
                    val target = if (typed.isNotEmpty()) typed else (pickedUrl ?: settings.browserHome)
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("go", "Go / Search") {
                                vm.submitBrowserAddress(target)
                            })
                            if (typed.isNotEmpty()) {
                                add(ContextOption("share", "Share") {
                                    vm.requestBrowserShareUrl(typed, "Link")
                                })
                                add(ContextOption("copy", "Copy") {
                                    vm.requestBrowserCopyUrl(typed)
                                })
                            }
                            add(ContextOption("back", "Cancel") { vm.navigateBack() })
                        }
                    )
                } else {
                    val typed = browserAddressEditor.text.trim()
                    val target = if (typed.isNotEmpty()) typed else (pickedUrl ?: settings.browserHome)
                    vm.submitBrowserAddress(target)
                }
            }
            is S40Screen.WebBrowserView -> {
                if (isLeftSoft) {
                    val activeLinkHref = browserPointerState.hoveredHref
                        .ifBlank { browserSelectionState.focusedLinkHref }
                        .ifBlank { browserFocusHighlight.href }
                    val activeLinkLabel = browserPointerState.hoveredLabel
                        .ifBlank { browserFocusHighlight.label }
                    run {
                        vm.setContextMenu(
                            buildList {
                                add(ContextOption("share_url", "Share Page URL") {
                                    vm.requestBrowserShareUrl(browserUrl, browserPageInfo.title.ifBlank { "Webpage" })
                                })
                                add(ContextOption("copy_url", "Copy Page URL") { vm.requestBrowserCopyUrl(browserUrl) })
                                if (activeLinkHref.isNotBlank()) {
                                    add(ContextOption("dl_link", "Download link") { vm.downloadBrowserUrl(activeLinkHref, activeLinkLabel) })
                                    add(ContextOption("share_link", "Share Link") { vm.requestBrowserShareUrl(activeLinkHref, activeLinkLabel.ifBlank { "Link" }) })
                                    add(ContextOption("copy_link", "Copy Link") { vm.requestBrowserCopyUrl(activeLinkHref) })
                                }
                                if (browserSelectionState.hasSelection) {
                                    add(ContextOption("share_sel", "Share Selected Text") { vm.requestBrowserShareSelectedText() })
                                    add(ContextOption("copy_sel", "Copy Selected Text") { vm.requestBrowserCopySelectedText() })
                                }
                                if (com.example.platform.NokiaClipboard.hasText() && browserPointerState.hoveredIsEditable) {
                                    add(ContextOption("paste_page", "Paste") { vm.requestBrowserPasteIntoPage() })
                                }
                                if (browserPageInfo.isLoading) {
                                    add(ContextOption("stop", "Stop loading") { vm.triggerBrowserStop() })
                                } else {
                                    add(ContextOption("reload", "Reload page") { vm.triggerBrowserReload() })
                                }
                                add(ContextOption("back", "Back page") { vm.triggerBrowserBack() })
                                add(ContextOption("fwd", "Forward page") { vm.triggerBrowserForward() })
                                add(ContextOption("home", "Home (1)") { vm.setBrowserUrl(settings.browserHome) })
                                add(
                                    ContextOption(
                                        "ptr_mode",
                                        if (browserPointerState.isVisible) "Arrow cursor: On" else "Arrow cursor: Off"
                                    ) { vm.toggleBrowserPointerMode() }
                                )
                                add(ContextOption("newtab", "New tab") { vm.openNewBrowserTab(settings.browserHome) })
                                add(ContextOption("tabs", "Tabs (${browserTabs.size})") { vm.navigateTo(S40Screen.BrowserTabs) })
                                add(ContextOption("bm", "Add bookmark") { vm.addBookmark(browserPageInfo.title.ifBlank { "Saved page" }, browserUrl) })
                                add(ContextOption("bms", "Bookmarks") { vm.navigateTo(S40Screen.BookmarksList("Bookmarks")) })
                                add(ContextOption("hist", "History") { vm.navigateTo(S40Screen.BookmarksList("History")) })
                                add(ContextOption("dl", "Downloads (${browserDownloads.size})") { vm.navigateTo(S40Screen.BrowserDownloads) })
                                add(ContextOption("info", "Page info & TLS") { vm.navigateTo(S40Screen.BrowserPageInfo) })
                                add(ContextOption("zin", "Zoom + (#)") { vm.adjustBrowserZoom(+15) })
                                add(ContextOption("zout", "Zoom - (*)") { vm.adjustBrowserZoom(-15) })
                                add(ContextOption("clr", "Clear history & cookies") { vm.clearBrowsingData() })
                                add(ContextOption("sett", "Settings") { vm.navigateTo(S40Screen.BrowserSettings) })
                            }
                        )
                    }
                }
            }
            is S40Screen.BookmarksList -> {
                val list = bookmarks.filter { it.folder == s.folder }
                val b = list.getOrNull(selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
                val openAddBookmarkDialog = {
                    vm.showDialog(
                        S40Dialog(
                            title = "Add bookmark",
                            message = "Enter website URL:",
                            isInput = true,
                            inputType = com.example.engine.NokiaInputType.URL,
                            inputLabel = "URL",
                            inputInitial = "https://",
                            onConfirmText = { raw ->
                                val clean = raw.trim()
                                if (clean.isNotEmpty() && clean != "https://") {
                                    val normalized = com.example.engine.BrowserEnvironment.normalizeHttpsUrl(clean, settings.configTlsRequired)
                                    val label = normalized.removePrefix("https://").removePrefix("http://").substringBefore('/').ifBlank { normalized }
                                    vm.addBookmark(label, normalized)
                                    vm.showToast("Bookmark saved")
                                }
                            }
                        )
                    )
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (b != null) {
                                add(ContextOption("open", "Open page") { vm.navigateTo(S40Screen.WebBrowserView(b.url)) })
                                add(ContextOption("share", "Share link") { vm.requestBrowserShareUrl(b.url, b.title.ifBlank { "Bookmark" }) })
                                add(ContextOption("copy", "Copy link") { vm.requestBrowserCopyUrl(b.url) })
                            }
                            if (s.folder == "Bookmarks") {
                                add(ContextOption("add", "Add bookmark") { openAddBookmarkDialog() })
                            }
                            if (b != null) {
                                add(ContextOption("del", "Delete") { vm.deleteBookmark(b) })
                            }
                        }
                    )
                } else if (b != null) {
                    vm.navigateTo(S40Screen.WebBrowserView(b.url))
                } else if (s.folder == "Bookmarks") {
                    openAddBookmarkDialog()
                }
            }
            is S40Screen.BrowserDownloads -> {
                val dl = browserDownloads.getOrNull(selectedIndex.coerceIn(0, (browserDownloads.size - 1).coerceAtLeast(0)))
                val matchingFile = dl?.let { d ->
                    files.find { it.name.equals(d.fileName, ignoreCase = true) }
                }
                val isJ2mePkg = dl != null && (dl.fileName.endsWith(".jar", true) || dl.fileName.endsWith(".jad", true)) && dl.status == "Completed"
                val isHttpSource = dl != null && (dl.url.startsWith("https://", true) || dl.url.startsWith("http://", true))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (dl != null && matchingFile != null && dl.status == "Completed") {
                                if (isJ2mePkg) {
                                    add(ContextOption("inst", "Install package") {
                                        if (matchingFile.name.endsWith(".jar", true)) vm.installJarFile(matchingFile)
                                        else vm.installJadFile(matchingFile)
                                    })
                                } else {
                                    add(ContextOption("open_file", "Open file") {
                                        vm.openMediaFile(matchingFile)
                                    })
                                }
                            }
                            if (dl != null && dl.status != "Completed" && isHttpSource) {
                                add(ContextOption("retry_dl", "Retry download") {
                                    vm.retryBrowserDownload(dl)
                                })
                            }
                            if (dl != null && isHttpSource) {
                                add(ContextOption("open", "Open source URL") { vm.navigateTo(S40Screen.WebBrowserView(dl.url)) })
                            }
                            if (dl != null) {
                                add(ContextOption("del", "Remove entry") { vm.deleteBrowserDownload(dl) })
                            }
                            if (browserDownloads.isNotEmpty()) {
                                add(ContextOption("clr", "Clear downloads") { vm.clearBrowserDownloads() })
                            }
                            add(ContextOption("addr", "Go to address") { vm.openBrowserAddressBar("") })
                        }
                    )
                } else {
                    when {
                        dl == null -> Unit
                        isJ2mePkg && matchingFile != null -> {
                            if (matchingFile.name.endsWith(".jar", true)) vm.installJarFile(matchingFile)
                            else vm.installJadFile(matchingFile)
                        }
                        matchingFile != null && dl.status == "Completed" -> vm.openMediaFile(matchingFile)
                        isHttpSource && dl.status != "Completed" -> vm.retryBrowserDownload(dl)
                        isHttpSource -> vm.navigateTo(S40Screen.WebBrowserView(dl.url))
                        else -> vm.showToast("File unavailable")
                    }
                }
            }
            is S40Screen.BrowserTabs -> {
                val tab = browserTabs.getOrNull(selectedIndex.coerceIn(0, (browserTabs.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (tab != null) {
                                add(ContextOption("sw", "Switch to tab") { vm.switchBrowserTab(tab.tabId) })
                            }
                            add(ContextOption("new", "New tab") { vm.openNewBrowserTab(settings.browserHome) })
                            if (tab != null && browserTabs.size > 1) {
                                add(ContextOption("close", "Close tab") { vm.closeBrowserTab(tab.tabId) })
                            }
                        }
                    )
                } else {
                    tab?.let { vm.switchBrowserTab(it.tabId) }
                }
            }
            is S40Screen.GoToShortcuts -> {
                vm.openShortcut(NokiaNativeBridge.uiShortcutIdForIndex(selectedIndex))
            }
            is S40Screen.ProfilesList -> {
                val prof = S40ProfileId.fromId(NokiaNativeBridge.uiProfileIdForIndex(selectedIndex))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("activate", "Activate") {
                                vm.setSetting("active_profile", prof.id)
                                vm.showToast("${prof.displayName} activated")
                            },
                            ContextOption("personalise", "Personalise") {
                                vm.navigateTo(S40Screen.ProfileEdit(prof.id))
                            },
                            ContextOption("reset", "Reset") {
                                vm.showDialog(
                                    S40Dialog(
                                        "Reset profile",
                                        "Reset ${prof.displayName} to defaults?",
                                        isConfirm = true,
                                        onConfirm = { vm.resetProfileToDefaults(prof) }
                                    )
                                )
                            }
                        )
                    )
                } else {
                    vm.setSetting("active_profile", prof.id)
                    vm.showToast("${prof.displayName} activated")
                }
            }
            is S40Screen.ThemePicker -> {
                val all = com.example.model.S40ThemePreset.entries
                val t = all.getOrNull(selectedIndex.coerceIn(0, all.lastIndex))
                if (t != null) {
                    if (isLeftSoft) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("apply_wp", "Apply with wallpaper") {
                                    vm.applyTheme(t, withMatchingWallpaper = true)
                                },
                                ContextOption("apply_colors", "Apply colors only") {
                                    vm.applyTheme(t, withMatchingWallpaper = false)
                                },
                                ContextOption("reset_theme", "Reset to Nokia Blue") {
                                    vm.applyTheme(com.example.model.S40ThemePreset.NOKIA_BLUE, withMatchingWallpaper = true)
                                }
                            )
                        )
                    } else {
                        vm.applyTheme(t, withMatchingWallpaper = true)
                    }
                }
            }
            is S40Screen.WallpaperPicker -> {
                val all = com.example.model.S40Wallpaper.entries
                val isCustomRow = selectedIndex >= all.size
                val w = if (!isCustomRow) all.getOrNull(selectedIndex.coerceIn(0, all.lastIndex)) else null
                val pickCustomWp: () -> Unit = {
                    launchPicker(S40PickKind.IMAGE, folder = "Images") { imported ->
                        vm.applyCustomWallpaper(imported.resourceKey, imported.name)
                    }
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (w != null) {
                                add(ContextOption("apply", "Apply ${w.displayName}") {
                                    vm.applyPresetWallpaper(w)
                                })
                            }
                            add(ContextOption("pick_custom", "Pick custom photo...") {
                                pickCustomWp()
                            })
                            if (settings.customWallpaperPath.isNotBlank()) {
                                add(ContextOption("reset_wp", "Reset to preset") {
                                    vm.applyPresetWallpaper(settings.wallpaper)
                                })
                            }
                        }
                    )
                } else if (isCustomRow) {
                    pickCustomWp()
                } else if (w != null) {
                    vm.applyPresetWallpaper(w)
                }
            }
            is S40Screen.BrowserSettings -> {
                when (selectedIndex.coerceIn(0, 7)) {
                    0 -> vm.setSetting("browser_js", (!settings.browserJs).toString())
                    1 -> vm.setSetting("browser_images", (!settings.browserImages).toString())
                    2 -> vm.setSetting("browser_cookies", (!settings.browserCookiesEnabled).toString())
                    3 -> {
                        val steps = listOf(85, 100, 115, 130, 150)
                        val next = steps[(steps.indexOf(settings.browserZoomPercent) + 1) % steps.size]
                        vm.setSetting("browser_zoom", next.toString())
                    }
                    4 -> {
                        val steps = listOf(85, 100, 115, 130)
                        val next = steps[(steps.indexOf(settings.browserTextScalePercent) + 1) % steps.size]
                        vm.setSetting("browser_text_scale", next.toString())
                    }
                    5 -> {
                        val engines = listOf("Google", "DuckDuckGo", "Wikipedia")
                        val next = engines[(engines.indexOf(settings.browserSearchEngine) + 1) % engines.size]
                        vm.setSetting("browser_search_engine", next)
                    }
                    6 -> vm.showDialog(S40Dialog("Home page", "Default HTTPS URL:", isInput = true, inputType = com.example.engine.NokiaInputType.URL, inputLabel = "URL", inputInitial = settings.browserHome, onConfirmText = {
                        vm.setSetting("browser_home", com.example.engine.BrowserEnvironment.normalizeHttpsUrl(it, settings.configTlsRequired))
                    }))
                    7 -> vm.showToast(NokiaBrowserFacade.engineDiagnosticSummary(context))
                }
            }
            is S40Screen.J2meInstaller -> {
                val pkgFiles = files.filter {
                    it.name.endsWith(".jar", ignoreCase = true) || it.name.endsWith(".jad", ignoreCase = true)
                }
                val selectedFile = if (pkgFiles.isNotEmpty()) {
                    pkgFiles.getOrNull(selectedIndex.coerceIn(0, pkgFiles.lastIndex))
                } else null
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (selectedFile != null) {
                                add(ContextOption("inst_f", "Install ${selectedFile.name}") {
                                    if (selectedFile.name.endsWith(".jar", true)) vm.installJarFile(selectedFile)
                                    else vm.installJadFile(selectedFile)
                                })
                                add(ContextOption("det_f", "View manifest") {
                                    vm.navigateTo(S40Screen.FileDetail(selectedFile.id))
                                })
                            }
                            add(ContextOption("files_apps", "Open Files → Apps") {
                                vm.navigateTo(S40Screen.FileManagerFolder("Apps"))
                            })
                        }
                    )
                } else if (selectedFile != null) {
                    if (selectedFile.name.endsWith(".jar", true)) vm.installJarFile(selectedFile)
                    else vm.installJadFile(selectedFile)
                } else {
                    vm.navigateTo(S40Screen.FileManagerFolder("Apps"))
                }
            }
            is S40Screen.AppPermissionDetail -> {
                val app = j2meApps.find { it.id == s.appId }
                val perms = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty())
                val detailsIdx = perms.size
                val uninstallIdx = perms.size + 1
                val totalRows = perms.size + (if (app != null) 2 else 0)
                val safeIdx = if (totalRows > 0) selectedIndex.coerceIn(0, totalRows - 1) else -1
                val perm = if (safeIdx in perms.indices) perms[safeIdx] else null
                val openDetails: () -> Unit = {
                    if (app != null) {
                        val denied = perms.count { p ->
                            permRecords.find { it.appId == app.id && it.permission == p.id }?.decision == "DONT_ALLOW"
                        }
                        vm.showDialog(
                            S40Dialog(
                                app.name,
                                "Version: ${app.version}\nVendor: ${app.vendor}\nSize: ${app.sizeKb} KB\nFile: ${app.jarName}\nPermissions: ${perms.size} ($denied denied)"
                            )
                        )
                    }
                }
                val confirmUninstall: () -> Unit = {
                    if (app != null) {
                        vm.showDialog(S40Dialog("Uninstall", "Uninstall ${app.name}?", isConfirm = true, onConfirm = {
                            vm.uninstallApp(app)
                            vm.navigateBack()
                        }))
                    }
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (perm != null) {
                                add(ContextOption("chg", "Change ${perm.label}") {
                                    vm.cycleAppPermission(s.appId, app?.name ?: s.appId, perm)
                                })
                            }
                            if (perms.isNotEmpty()) {
                                add(ContextOption("reset", "Reset permissions") {
                                    vm.resetAppPermissions(s.appId)
                                })
                            }
                            if (app != null) {
                                add(ContextOption("open", "Open app") { vm.navigateTo(S40Screen.J2meRunner(app.id)) })
                                add(ContextOption("details", "App details") { openDetails() })
                                add(ContextOption("uninstall", "Uninstall") { confirmUninstall() })
                            }
                        }
                    )
                } else {
                    when {
                        perm != null -> vm.cycleAppPermission(s.appId, app?.name ?: s.appId, perm)
                        app != null && safeIdx == detailsIdx -> openDetails()
                        app != null && safeIdx == uninstallIdx -> confirmUninstall()
                    }
                }
            }
            is S40Screen.TonesSettings -> {
                when (selectedIndex.coerceIn(0, 7)) {
                    0 -> vm.navigateTo(S40Screen.TonePicker("ringtone"))
                    1 -> vm.setSetting("ring_volume", ((settings.effectiveRingVolume + 1) % 6).toString())
                    2 -> {
                        val types = com.example.engine.ProfileConfig.RINGING_TYPES
                        vm.setSetting("ringing_type", types[(types.indexOf(settings.effectiveRingingType).coerceAtLeast(0) + 1) % types.size])
                    }
                    3 -> vm.setSetting("vibrating_alert", (!settings.effectiveVibrate).toString())
                    4 -> vm.navigateTo(S40Screen.TonePicker("message"))
                    5 -> vm.setSetting("keypad_tone_level", ((settings.effectiveKeypadTone + 1) % 4).toString())
                    6 -> vm.setSetting("warning_tones", (!settings.effectiveWarningTones).toString())
                    7 -> vm.setSetting("haptic_feedback", (!settings.hapticFeedback).toString())
                }
            }
            is S40Screen.TonePicker -> {
                val tones = when (s.kind) {
                    "message", "profile_message" -> com.example.engine.ProfileConfig.MESSAGE_TONES
                    else -> com.example.engine.SoundEngine.RINGTONE_NAMES
                }
                val chosen = tones.getOrNull(selectedIndex.coerceIn(0, (tones.size - 1).coerceAtLeast(0)))
                if (chosen != null) {
                    vm.soundEngine.stopMelody()
                    when (s.kind) {
                        "message" -> vm.setSetting("message_tone", chosen)
                        "profile_message" -> {
                            val prof = S40ProfileId.fromId(s.targetId)
                            vm.updateProfileDraft(prof) { it.copy(messageTone = chosen) }
                        }
                        "profile_ringtone" -> {
                            val prof = S40ProfileId.fromId(s.targetId)
                            vm.updateProfileDraft(prof) { it.copy(ringtone = chosen) }
                        }
                        "alarm" -> {
                            val alarmId = s.targetId.toLongOrNull()
                            alarms.find { it.id == alarmId }?.let { vm.saveAlarm(it.copy(ringtone = chosen)) }
                        }
                        else -> vm.setSetting("ringtone", chosen)
                    }
                    vm.navigateBack()
                }
            }
            is S40Screen.DisplaySettings -> {
                when (selectedIndex.coerceIn(0, 14)) {
                    0 -> vm.navigateTo(S40Screen.WallpaperPicker)
                    1 -> vm.navigateTo(S40Screen.ThemePicker)
                    2 -> vm.setSetting("menu_layout", if (settings.menuLayout == "grid") "list" else "grid")
                    3 -> vm.setSetting("active_standby", (!settings.activeStandby).toString())
                    4 -> {
                        val cols = listOf("white", "cyan", "black")
                        vm.setSetting("standby_font_color", cols[(cols.indexOf(settings.standbyFontColor) + 1) % cols.size])
                    }
                    5 -> {
                        val fs = listOf("Small", "Medium", "Large")
                        vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize) + 1) % fs.size])
                    }
                    6 -> vm.setSetting("show_nav_icons", (!settings.showNavKeyIcons).toString())
                    7 -> {
                        val nextBri = (settings.displayBrightness % 5) + 1
                        vm.setSetting("display_brightness", nextBri.toString())
                    }
                    8 -> {
                        val secs = listOf(15, 30, 60, 120, 300)
                        if (isLeftSoft) {
                            vm.setContextMenu(
                                secs.map { sec ->
                                    val lbl = S40Settings.formatBacklightTimeout(sec)
                                    val mark = if (sec == settings.backlightTimeoutSec) "* " else ""
                                    ContextOption("to_$sec", "$mark$lbl") {
                                        vm.setSetting("backlight_timeout_sec", sec.toString())
                                    }
                                }
                            )
                        } else {
                            val next = secs[(secs.indexOf(settings.backlightTimeoutSec).coerceAtLeast(0) + 1) % secs.size]
                            vm.setSetting("backlight_timeout_sec", next.toString())
                        }
                    }
                    9 -> {
                        val nextAod = !settings.alwaysOnDisplay
                        vm.setSetting("always_on_display", nextAod.toString())
                        vm.setSetting("sleep_mode", (!nextAod).toString())
                        if (nextAod && settings.screenSaver == "None") {
                            vm.setSetting("screen_saver", "Digital clock")
                        }
                    }
                    10 -> {
                        val savers = listOf("Digital clock", "Analogue clock")
                        val nextSaver = savers[(savers.indexOf(settings.screenSaver).coerceAtLeast(0) + 1) % savers.size]
                        vm.setSetting("screen_saver", nextSaver)
                    }
                    11 -> vm.setSetting("power_saver", (!settings.powerSaver).toString())
                    12 -> {
                        val curProf = com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile)
                        val nextProf = com.example.sdk.NokiaDisplayProfile.next(curProf)
                        vm.setSetting("display_res_profile", nextProf.id)
                    }
                    13 -> {
                        val curScale = com.example.sdk.NokiaScaleMode.fromId(settings.gameScaleMode)
                        val nextScale = com.example.sdk.NokiaScaleMode.next(curScale)
                        vm.setSetting("game_scale_mode", nextScale.id)
                    }
                }
            }
            is S40Screen.DateTimeSettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> {
                        val curFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).apply {
                            timeZone = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
                        }.format(java.util.Date(nowMillis))
                        vm.showDialog(
                            S40Dialog(
                                title = "Set time",
                                message = "Enter time:",
                                isInput = true,
                                isNumeric = true,
                                isTimeInput = true,
                                is24hTime = settings.time24h,
                                inputType = com.example.engine.NokiaInputType.TIME,
                                inputLabel = if (settings.time24h) "HH:mm" else "hh:mm",
                                inputInitial = curFmt,
                                onConfirmText = {
                                    vm.setManualClockTime(it)
                                }
                            )
                        )
                    }
                    1 -> vm.setSetting("time_24h", (!settings.time24h).toString())
                    2 -> {
                        val fmts = listOf("dd.MM.yyyy", "MM/dd/yyyy", "yyyy-MM-dd")
                        vm.setSetting("date_format", fmts[(fmts.indexOf(settings.dateFormat).coerceAtLeast(0) + 1) % fmts.size])
                    }
                    3 -> vm.setSetting("auto_time_update", (!settings.autoTimeUpdate).toString())
                    4 -> {
                        val next = timeZoneList[(timeZoneList.indexOf(settings.timeZone).coerceAtLeast(0) + 1) % timeZoneList.size]
                        vm.setSetting("time_zone", next)
                    }
                    5 -> {
                        val choices = com.example.engine.S40Settings.ALARM_SNOOZE_CHOICES
                        val idx = choices.indexOf(settings.alarmSnoozeMinutes)
                        val next = choices[(idx + 1) % choices.size]
                        vm.setAlarmSnoozeMinutes(next)
                    }
                }
            }
            is S40Screen.ShortcutsSettings -> {
                val openPicker: (String, String, List<String>) -> Unit = { settingKey, currentId, choices ->
                    vm.setContextMenu(
                        choices.map { id ->
                            val mark = if (id == currentId) "* " else ""
                            ContextOption("sc_${settingKey}_$id", "$mark${shortcutLabel(id)}") {
                                vm.setSetting(settingKey, id)
                                vm.showToast("Set to ${shortcutLabel(id)}")
                            }
                        }
                    )
                }
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> openPicker("left_soft_shortcut", settings.leftSoftShortcut, leftSoftCycleIds)
                    1 -> openPicker("right_soft_shortcut", settings.rightSoftShortcut, rightSoftCycleIds)
                    2 -> openPicker("up_shortcut", settings.upShortcut, shortcutCycleIds)
                    3 -> openPicker("down_shortcut", settings.downShortcut, shortcutCycleIds)
                    4 -> openPicker("left_shortcut", settings.leftShortcut, shortcutCycleIds)
                    5 -> openPicker("right_shortcut", settings.rightShortcut, shortcutCycleIds)
                }
            }
            is S40Screen.DualSimSettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> {
                        val modes = listOf("Dual SIM", "SIM 1 only", "SIM 2 only")
                        vm.setSetting("dual_sim_mode", modes[(modes.indexOf(settings.dualSimMode).coerceAtLeast(0) + 1) % modes.size])
                    }
                    1 -> vm.showDialog(S40Dialog("SIM 1 name", "Label for SIM 1:", isInput = true, inputLabel = "SIM 1", inputInitial = settings.sim1Name, onConfirmText = {
                        vm.setSetting("sim1_name", it.ifBlank { "SIM 1" })
                    }))
                    2 -> vm.showDialog(S40Dialog("SIM 2 name", "Label for SIM 2:", isInput = true, inputLabel = "SIM 2", inputInitial = settings.sim2Name, onConfirmText = {
                        vm.setSetting("sim2_name", it.ifBlank { "SIM 2" })
                    }))
                    3 -> {
                        val opts = listOf("Ask always", "SIM 1", "SIM 2")
                        vm.setSetting("default_call_sim", opts[(opts.indexOf(settings.defaultCallSim).coerceAtLeast(0) + 1) % opts.size])
                    }
                    4 -> {
                        val opts = listOf("Ask always", "SIM 1", "SIM 2")
                        vm.setSetting("default_sms_sim", opts[(opts.indexOf(settings.defaultSmsSim).coerceAtLeast(0) + 1) % opts.size])
                    }
                    5 -> {
                        val opts = listOf("SIM 1", "SIM 2")
                        vm.setSetting("default_data_sim", opts[(opts.indexOf(settings.defaultDataSim).coerceAtLeast(0) + 1) % opts.size])
                    }
                }
            }
            is S40Screen.RestoreFactory -> {
                val resetAll = selectedIndex == 1
                vm.showDialog(
                    S40Dialog(
                        title = "Security code",
                        message = "Enter security code:",
                        isInput = true,
                        isPassword = true,
                        isNumeric = true,
                        inputLabel = "Code (default 12345)",
                        inputInitial = "",
                        onConfirmText = { entered ->
                            if (entered == settings.securityCode) {
                                val msg = if (resetAll) "Erase all data and restore?" else "Restore settings only?"
                                vm.showDialog(
                                    S40Dialog(
                                        title = "Restore factory sett.",
                                        message = msg,
                                        isConfirm = true,
                                        leftSoftLabel = "Restore",
                                        onConfirm = {
                                            if (resetAll) vm.restoreFactoryAll() else vm.restoreFactorySettings()
                                        }
                                    )
                                )
                            } else {
                                vm.showToast("Wrong security code")
                                vm.soundEngine.playWarningTone(settings.isSilent, settings.effectiveWarningTones)
                            }
                        }
                    )
                )
            }
            is S40Screen.BluetoothManager -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("bt_pwr", if (settings.bluetoothOn) "Turn Bluetooth off" else "Turn Bluetooth on") { vm.toggleBluetooth() },
                            ContextOption("bt_scan", if (btScanning) "View found devices" else "Search for devices") {
                                if (btScanning) vm.navigateTo(S40Screen.BluetoothSearch) else vm.startBluetoothScan()
                            },
                            ContextOption("bt_paired", "Paired devices") { vm.openBluetoothPairedDevices() },
                            ContextOption("bt_vis", if (settings.bluetoothVisible) "Hide visibility" else "Show to all") { vm.toggleBluetoothVisibility() },
                            ContextOption("bt_name", "Device label") {
                                vm.showDialog(
                                    S40Dialog(
                                        "Device label",
                                        "Local Bluetooth label:",
                                        isInput = true,
                                        inputLabel = "Name",
                                        inputInitial = settings.bluetoothName,
                                        onConfirmText = { vm.setBluetoothDeviceName(it) }
                                    )
                                )
                            }
                        )
                    )
                } else {
                    when (selectedIndex.coerceIn(0, 4)) {
                        0 -> vm.toggleBluetooth()
                        1 -> if (btScanning) vm.navigateTo(S40Screen.BluetoothSearch) else vm.startBluetoothScan()
                        2 -> vm.openBluetoothPairedDevices()
                        3 -> vm.toggleBluetoothVisibility()
                        4 -> vm.showDialog(
                            S40Dialog(
                                "Device label",
                                "Local Bluetooth label:",
                                isInput = true,
                                inputLabel = "Name",
                                inputInitial = settings.bluetoothName,
                                onConfirmText = { vm.setBluetoothDeviceName(it) }
                            )
                        )
                    }
                }
            }
            is S40Screen.BluetoothPaired -> {
                val pairedList = btDevices.filter { it.paired }
                val dev = pairedList.getOrNull(selectedIndex.coerceIn(0, (pairedList.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (dev != null) {
                                if (pendingBluetoothShare != null) {
                                    add(ContextOption("bt_send", "Send item") { vm.sendShareViaBluetooth(dev.name) })
                                }
                                add(
                                    ContextOption("bt_conn", if (dev.connected) "Disconnect" else "Connect") {
                                        if (dev.connected) vm.disconnectBluetoothDevice(dev.address)
                                        else vm.connectBluetoothDevice(dev.address)
                                    }
                                )
                                add(
                                    ContextOption("bt_info", "Device info") {
                                        vm.showDialog(
                                            S40Dialog(
                                                title = dev.name.ifBlank { "Bluetooth device" },
                                                message = "Address: ${dev.address}\nType: ${dev.deviceClass.label}\nPaired: Yes\nStatus: ${if (dev.connected) "Connected" else "Disconnected"}"
                                            )
                                        )
                                    }
                                )
                                add(
                                    ContextOption("bt_unpair", "Unpair device") {
                                        vm.showDialog(
                                            S40Dialog(
                                                title = "Unpair device",
                                                message = "Remove pairing with ${dev.name.ifBlank { dev.address }}?",
                                                isConfirm = true,
                                                onConfirm = { vm.unpairBluetoothDevice(dev.address) }
                                            )
                                        )
                                    }
                                )
                            }
                            add(ContextOption("bt_search", "Search for devices") { vm.startBluetoothScan() })
                            add(ContextOption("bt_refresh", "Refresh list") { vm.refreshBluetoothDevices() })
                        }
                    )
                } else if (dev != null) {
                    if (pendingBluetoothShare != null) {
                        vm.sendShareViaBluetooth(dev.name)
                    } else if (dev.connected) {
                        vm.disconnectBluetoothDevice(dev.address)
                    } else {
                        vm.connectBluetoothDevice(dev.address)
                    }
                } else {
                    vm.startBluetoothScan()
                }
            }
            is S40Screen.BluetoothSearch -> {
                val foundList = btDevices.filter { !it.paired }
                val dev = foundList.getOrNull(selectedIndex.coerceIn(0, (foundList.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (dev != null) {
                                add(ContextOption("bt_pair", "Pair") { vm.pairBluetoothDevice(dev.address) })
                                add(
                                    ContextOption("bt_info", "Device info") {
                                        vm.showDialog(
                                            S40Dialog(
                                                title = dev.name.ifBlank { "Bluetooth device" },
                                                message = "Address: ${dev.address}\nType: ${dev.deviceClass.label}\nSignal: ${dev.rssi} dBm\nPaired: No"
                                            )
                                        )
                                    }
                                )
                            }
                            add(
                                ContextOption("bt_scan_toggle", if (btScanning) "Stop searching" else "Search again") {
                                    if (btScanning) vm.stopBluetoothScan() else vm.startBluetoothScan()
                                }
                            )
                            add(ContextOption("bt_paired", "Paired devices") { vm.openBluetoothPairedDevices() })
                        }
                    )
                } else if (dev != null) {
                    vm.pairBluetoothDevice(dev.address)
                } else {
                    if (btScanning) vm.stopBluetoothScan() else vm.startBluetoothScan()
                }
            }
            is S40Screen.CallSettings -> {
                when (selectedIndex.coerceIn(0, 8)) {
                    0 -> vm.navigateTo(S40Screen.CallDivertSettings)
                    1 -> vm.navigateTo(S40Screen.CallBarringSettings)
                    2 -> vm.setSetting("call_waiting", (!settings.callWaiting).toString())
                    3 -> vm.setSetting("anykey_answer", (!settings.anykeyAnswer).toString())
                    4 -> vm.setSetting("auto_redial", (!settings.autoRedial).toString())
                    5 -> vm.setSetting("speed_dialing", (!settings.speedDialing).toString())
                    6 -> vm.setSetting("voice_clarity", (!settings.voiceClarity).toString())
                    7 -> vm.setSetting("summary_after_call", (!settings.summaryAfterCall).toString())
                    8 -> {
                        val opts = listOf("Network default", "Yes", "No")
                        vm.setSetting("caller_id", opts[(opts.indexOf(settings.callerId).coerceAtLeast(0) + 1) % opts.size])
                    }
                }
            }
            is S40Screen.CallDivertSettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.toggleCallDivertOption("divert_all_calls", "Divert all calls")
                    1 -> vm.toggleCallDivertOption("divert_if_busy", "Divert if busy")
                    2 -> vm.toggleCallDivertOption("divert_if_not_answered", "Divert if not answered")
                    3 -> vm.toggleCallDivertOption("divert_if_out_of_reach", "Divert if out of reach")
                    4 -> vm.promptDivertNumber()
                    5 -> vm.cancelAllDiverts()
                }
            }
            is S40Screen.CallBarringSettings -> {
                when (selectedIndex.coerceIn(0, 3)) {
                    0 -> vm.toggleCallBarringOption("barring_outgoing", "Outgoing calls")
                    1 -> vm.toggleCallBarringOption("barring_international", "International calls")
                    2 -> vm.toggleCallBarringOption("barring_incoming", "Incoming calls")
                    3 -> vm.cancelAllBarrings()
                }
            }
            is S40Screen.PhoneSettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.navigateTo(S40Screen.LanguagePicker)
                    1 -> vm.setSetting("flight_mode", (!settings.flightMode).toString())
                    2 -> vm.setSetting("auto_keyguard", (!settings.autoKeyguard).toString())
                    3 -> vm.showDialog(S40Dialog("Welcome note", "Shown after boot:", isInput = true, inputLabel = "Note", inputInitial = settings.welcomeNote, onConfirmText = {
                        vm.setSetting("welcome_note", it)
                    }))
                    4 -> {
                        vm.refreshSimState()
                        val simLabel = when {
                            radioState.isAirplaneMode -> "Flight mode"
                            !simInfo.hasReadySim -> simInfo.operatorLabel.ifBlank { "No SIM" }
                            else -> simInfo.operatorLabel.ifBlank { "No service" }
                        }
                        val dualLine = buildString {
                            append("Mode: ${settings.dualSimMode}")
                            if (simInfo.sim1Ready || simInfo.sim2Ready) {
                                append("\nSIM 1: ${vm.displaySimLabel(1, settings, simInfo)}")
                                if (simInfo.sim2Ready || settings.dualSimMode != "SIM 1 only") {
                                    append("\nSIM 2: ${if (simInfo.sim2Ready) vm.displaySimLabel(2, settings, simInfo) else "Empty"}")
                                }
                            }
                        }
                        vm.showDialog(
                            S40Dialog(
                                title = "SIM & network",
                                message = "Status: $simLabel\n$dualLine\nSignal: ${radioState.signalBars}/4 bars\nNetwork: ${radioState.networkLabel.ifBlank { "None" }}\nBattery: ${if (radioState.batteryPercent >= 0) "${radioState.batteryPercent}%" else "Unknown"}"
                            )
                        )
                    }
                    5 -> {
                        val next = !settings.batterySaver
                        vm.setSetting("battery_saver", next.toString())
                        vm.showToast(if (next) "Battery saver On" else "Battery saver Off")
                    }
                }
            }
            is S40Screen.EnhancementsSettings -> {
                when (selectedIndex.coerceIn(0, 2)) {
                    0 -> vm.setSetting("headset_auto_answer", (!settings.headsetAutoAnswer).toString())
                    1 -> vm.setSetting("charger_lights_on", (!settings.chargerLightsOn).toString())
                    2 -> vm.setSetting("loopset_connected", (!settings.loopsetConnected).toString())
                }
            }
            is S40Screen.ConfigSettings -> {
                val selectedApn = apnList.getOrNull(selectedIndex.coerceIn(0, (apnList.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("new_apn", "New APN") { vm.startNewApn() })
                            if (selectedApn != null) {
                                if (selectedApn.id != activeApn.id) {
                                    add(ContextOption("set_active", "Set as active") { vm.setActiveApn(selectedApn) })
                                }
                                add(ContextOption("edit_apn", "Edit APN") { vm.startEditApn(selectedApn) })
                                if (!selectedApn.isDefault) {
                                    add(ContextOption("del_apn", "Delete APN") {
                                        vm.showDialog(
                                            S40Dialog(
                                                "Delete APN",
                                                "Delete ${selectedApn.name}?",
                                                isConfirm = true,
                                                onConfirm = { vm.deleteApn(selectedApn.id) }
                                            )
                                        )
                                    })
                                }
                            }
                            add(ContextOption("reset_apn", "Reset to default") {
                                vm.showDialog(
                                    S40Dialog(
                                        "Reset to default",
                                        "Restore default carrier APNs and remove custom APNs?",
                                        isConfirm = true,
                                        onConfirm = { vm.resetApnsToDefault() }
                                    )
                                )
                            })
                        }
                    )
                } else if (selectedApn != null) {
                    vm.startEditApn(selectedApn)
                }
            }
            is S40Screen.ApnEditor -> {
                val draft = apnDraft ?: com.example.engine.ApnManager.newBlankApn(context)
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("save_apn", "Save") { vm.saveApnDraft() })
                            add(ContextOption("discard_apn", "Discard") { vm.discardApnDraft() })
                            if (s.apnId != null && !draft.isDefault) {
                                add(ContextOption("del_apn", "Delete APN") {
                                    vm.showDialog(
                                        S40Dialog(
                                            "Delete APN",
                                            "Delete ${draft.name.ifBlank { "this APN" }}?",
                                            isConfirm = true,
                                            onConfirm = { vm.deleteApn(draft.id) }
                                        )
                                    )
                                })
                            }
                        }
                    )
                } else {
                    when (selectedIndex.coerceIn(0, 18)) {
                        0 -> vm.showDialog(S40Dialog("Name", "APN profile name:", isInput = true, inputLabel = "Name", inputInitial = draft.name, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(name = v.trim()) }
                        }))
                        1 -> vm.showDialog(S40Dialog("APN", "Carrier access point:", isInput = true, inputLabel = "APN", inputInitial = draft.apn, onConfirmText = { v ->
                            val clean = v.trim()
                            if (com.example.engine.ApnManager.isValidApnValue(clean)) {
                                vm.updateApnDraft { it.copy(apn = clean) }
                            } else {
                                vm.showToast("Invalid APN name")
                            }
                        }))
                        2 -> vm.showDialog(S40Dialog("Proxy", "Leave empty if not set:", isInput = true, inputLabel = "Proxy", inputInitial = draft.proxy, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(proxy = v.trim()) }
                        }))
                        3 -> vm.showDialog(S40Dialog("Port", "1-65535 or empty:", isInput = true, isNumeric = true, inputLabel = "Port", inputInitial = draft.port, onConfirmText = { v ->
                            val clean = v.trim()
                            if (com.example.engine.ApnManager.isValidPort(clean)) {
                                vm.updateApnDraft { it.copy(port = clean) }
                            } else {
                                vm.showToast("Port must be 1-65535")
                            }
                        }))
                        4 -> vm.showDialog(S40Dialog("Username", "Leave empty if not set:", isInput = true, inputLabel = "Username", inputInitial = draft.username, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(username = v.trim()) }
                        }))
                        5 -> vm.showDialog(S40Dialog("Password", "Leave empty if not set:", isInput = true, inputLabel = "Password", inputInitial = draft.password, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(password = v) }
                        }))
                        6 -> vm.showDialog(S40Dialog("Server", "Leave empty if not set:", isInput = true, inputLabel = "Server", inputInitial = draft.server, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(server = v.trim()) }
                        }))
                        7 -> vm.showDialog(S40Dialog("MMSC", "Multimedia message URL:", isInput = true, inputLabel = "MMSC URL", inputInitial = draft.mmsc, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(mmsc = v.trim()) }
                        }))
                        8 -> vm.showDialog(S40Dialog("MMS proxy", "Leave empty if not set:", isInput = true, inputLabel = "MMS proxy", inputInitial = draft.mmsProxy, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(mmsProxy = v.trim()) }
                        }))
                        9 -> vm.showDialog(S40Dialog("MMS port", "1-65535 or empty:", isInput = true, isNumeric = true, inputLabel = "MMS port", inputInitial = draft.mmsPort, onConfirmText = { v ->
                            val clean = v.trim()
                            if (com.example.engine.ApnManager.isValidPort(clean)) {
                                vm.updateApnDraft { it.copy(mmsPort = clean) }
                            } else {
                                vm.showToast("MMS port must be 1-65535")
                            }
                        }))
                        10 -> vm.showDialog(S40Dialog("MCC", "Mobile Country Code (3 digits):", isInput = true, isNumeric = true, inputLabel = "MCC", inputInitial = draft.mcc, onConfirmText = { v ->
                            val clean = v.trim()
                            if (com.example.engine.ApnManager.isValidMcc(clean)) {
                                vm.updateApnDraft { it.copy(mcc = clean) }
                            } else {
                                vm.showToast("MCC must be 3 digits")
                            }
                        }))
                        11 -> vm.showDialog(S40Dialog("MNC", "Mobile Network Code (2-3 digits):", isInput = true, isNumeric = true, inputLabel = "MNC", inputInitial = draft.mnc, onConfirmText = { v ->
                            val clean = v.trim()
                            if (com.example.engine.ApnManager.isValidMnc(clean)) {
                                vm.updateApnDraft { it.copy(mnc = clean) }
                            } else {
                                vm.showToast("MNC must be 2-3 digits")
                            }
                        }))
                        12 -> {
                            val opts = com.example.engine.ApnManager.AUTH_TYPES
                            val next = opts[(opts.indexOf(draft.authType).coerceAtLeast(0) + 1) % opts.size]
                            vm.updateApnDraft { it.copy(authType = next) }
                        }
                        13 -> vm.showDialog(S40Dialog("APN type", "e.g. default,supl,mms:", isInput = true, inputLabel = "APN type", inputInitial = draft.apnType, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(apnType = v.trim()) }
                        }))
                        14 -> {
                            val opts = com.example.engine.ApnManager.PROTOCOLS
                            val next = opts[(opts.indexOf(draft.apnProtocol).coerceAtLeast(0) + 1) % opts.size]
                            vm.updateApnDraft { it.copy(apnProtocol = next) }
                        }
                        15 -> {
                            val opts = com.example.engine.ApnManager.PROTOCOLS
                            val next = opts[(opts.indexOf(draft.apnRoamingProtocol).coerceAtLeast(0) + 1) % opts.size]
                            vm.updateApnDraft { it.copy(apnRoamingProtocol = next) }
                        }
                        16 -> {
                            val opts = com.example.engine.ApnManager.BEARERS
                            val next = opts[(opts.indexOf(draft.bearer).coerceAtLeast(0) + 1) % opts.size]
                            vm.updateApnDraft { it.copy(bearer = next) }
                        }
                        17 -> {
                            val opts = com.example.engine.ApnManager.MVNO_TYPES
                            val next = opts[(opts.indexOf(draft.mvnoType).coerceAtLeast(0) + 1) % opts.size]
                            vm.updateApnDraft { it.copy(mvnoType = next) }
                        }
                        18 -> vm.showDialog(S40Dialog("MVNO value", "Leave empty if not set:", isInput = true, inputLabel = "MVNO value", inputInitial = draft.mvnoValue, onConfirmText = { v ->
                            vm.updateApnDraft { it.copy(mvnoValue = v.trim()) }
                        }))
                    }
                }
            }
            is S40Screen.SecuritySettings -> {
                when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.togglePinRequestWithCheck()
                    1 -> vm.navigateTo(S40Screen.CallBarringSettings)
                    2 -> vm.toggleFixedDiallingWithPin2()
                    3 -> vm.setSetting("security_keyguard", (!settings.securityKeyguard).toString())
                    4 -> vm.navigateTo(S40Screen.AccessCodesSettings)
                    5 -> vm.promptChangeSecurityCode()
                }
            }
            is S40Screen.AccessCodesSettings -> {
                when (selectedIndex.coerceIn(0, 3)) {
                    0 -> vm.promptChangePinCode()
                    1 -> vm.promptChangePin2Code()
                    2 -> vm.promptPukUnlock()
                    3 -> vm.promptChangeSecurityCode()
                }
            }
            is S40Screen.SimServices -> {
                if (isLeftSoft) vm.openStkOptionsMenu()
                else vm.activateStkItem(selectedIndex)
            }
            is S40Screen.AccessibilitySettings -> {
                when (selectedIndex.coerceIn(0, 7)) {
                    0 -> vm.setSetting("a11y_high_contrast_focus", (!settings.a11yHighContrastFocus).toString())
                    1 -> vm.setSetting("a11y_selection_highlight", (!settings.a11ySelectionHighlight).toString())
                    2 -> {
                        val speeds = listOf(0.7f, 1.0f, 1.5f, 2.0f, 2.5f)
                        val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - settings.a11yPointerSpeed) < 0.08f }.coerceAtLeast(0)
                        vm.setSetting("a11y_pointer_speed", speeds[(curIdx + 1) % speeds.size].toString())
                    }
                    3 -> {
                        val fs = listOf("Small", "Medium", "Large")
                        vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize).coerceAtLeast(0) + 1) % fs.size])
                    }
                    4 -> {
                        val steps = listOf(300L, 420L, 600L, 800L)
                        val curIdx = steps.indexOf(settings.a11yLongPressMs).coerceAtLeast(0)
                        vm.setSetting("a11y_long_press_ms", steps[(curIdx + 1) % steps.size].toString())
                    }
                    5 -> {
                        val steps = listOf(80L, 140L, 200L, 260L)
                        val curIdx = steps.indexOf(settings.a11yKeyRepeatMs).coerceAtLeast(0)
                        vm.setSetting("a11y_key_repeat_ms", steps[(curIdx + 1) % steps.size].toString())
                    }
                    6 -> vm.setSetting("a11y_announcements", (!settings.a11yAnnouncements).toString())
                    7 -> vm.setSetting("a11y_tts_enabled", (!settings.a11yTtsEnabled).toString())
                }
            }
            is S40Screen.LanguagePicker -> {
                val allLangs = com.example.model.S40Language.entries
                val chosen = allLangs[selectedIndex.coerceIn(0, allLangs.lastIndex)]
                vm.setSetting("language", chosen.code)
                vm.showToast("${chosen.englishName}: ${chosen.label}", 1000L)
                vm.navigateBack()
            }
            is S40Screen.EmergencyAlertsSettings -> {
                when (selectedIndex.coerceIn(0, 9)) {
                    0 -> vm.showToast("National mandatory alerts cannot be turned off", 1200L)
                    1 -> vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.TEST_ALERT)
                    2 -> vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.EXTREME_THREAT)
                    3 -> vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.SEVERE_THREAT)
                    4 -> vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.AMBER_ALERT)
                    5 -> vm.setSetting("emergency_alert_sound", (!settings.emergencyAlertSound).toString())
                    6 -> vm.setSetting("emergency_alert_vibrate", (!settings.emergencyAlertVibrate).toString())
                    7 -> vm.triggerTestEmergencyAlert()
                    8 -> vm.triggerNationalEmergencyAlertPreview()
                    9 -> vm.navigateTo(S40Screen.EmergencyAlertsHistory)
                }
            }
            is S40Screen.EmergencyAlertsHistory -> {
                if (isLeftSoft) {
                    vm.clearEmergencyAlertHistory()
                } else {
                    val item = emergencyAlertHistory.getOrNull(selectedIndex.coerceIn(0, (emergencyAlertHistory.size - 1).coerceAtLeast(0)))
                    if (item != null) vm.inspectEmergencyAlert(item)
                }
            }
            is S40Screen.MessageSettings -> {
                when (selectedIndex.coerceIn(0, 6)) {
                    0 -> vm.setSetting("sms_delivery_reports", (!settings.smsDeliveryReports).toString())
                    1 -> vm.setSetting("predictive_text", (!settings.predictiveText).toString())
                    2 -> vm.showDialog(S40Dialog("SMS centre", "Enter service centre:", isInput = true, isNumeric = true, inputType = com.example.engine.NokiaInputType.PHONE, inputLabel = "SMSC", inputInitial = settings.smsCenter, onConfirmText = {
                        vm.setSetting("sms_center", it)
                    }))
                    3 -> {
                        val next = if (settings.smsCharacterSupport == "Reduced") "Full" else "Reduced"
                        vm.setSetting("sms_character_support", next)
                        vm.showToast("Character support: $next", 900L)
                    }
                    4 -> {
                        val modes = listOf("Always automatic", "Home network only", "Manual")
                        val next = modes[(modes.indexOf(settings.mmsRetrievalMode).coerceAtLeast(0) + 1) % modes.size]
                        vm.setSetting("mms_retrieval_mode", next)
                    }
                    5 -> vm.setSetting("mms_delivery_reports", (!settings.mmsDeliveryReports).toString())
                    6 -> {
                        val nextKb = com.example.engine.SmsMmsUtils.nextMmsLimitKb(settings.mmsMaxSizeKb)
                        vm.setSetting("mms_max_size_kb", nextKb.toString())
                        vm.showToast("MMS limit: ${com.example.engine.SmsMmsUtils.formatMmsLimitLabel(nextKb)}", 900L)
                    }
                }
            }
            is S40Screen.MessageTemplates -> {
                val templates = listOf(
                    "Please call me back.",
                    "I am running 10 minutes late.",
                    "I am in a meeting, will call later.",
                    "Thank you!",
                    "On my way!",
                    "Where are you?",
                    "Call you tonight."
                )
                templates.getOrNull(selectedIndex.coerceIn(0, templates.lastIndex))?.let {
                    vm.useMessageTemplate(it)
                }
            }
            is S40Screen.BootSettings -> {
                when (selectedIndex.coerceIn(0, 8)) {
                    0 -> {
                        val allStyles = com.example.model.S40BootStyle.entries
                        val nextStyle = allStyles[(allStyles.indexOf(settings.bootStyle) + 1) % allStyles.size]
                        vm.setSetting("boot_style", nextStyle.id)
                    }
                    1 -> vm.setSetting("fast_boot", (!settings.fastBootEnabled).toString())
                    2 -> vm.setSetting("crash_recovery", (!settings.crashRecoveryEnabled).toString())
                    3 -> vm.setSetting("boot_sound", (!settings.bootSoundEnabled).toString())
                    4 -> vm.setSetting("boot_skip", (!settings.bootSkipAllowed).toString())
                    5 -> vm.startBootSequence(forceRecovery = true)
                    6 -> vm.restartPhoneSequence()
                    7 -> vm.startShutdownSequence()
                    8 -> {
                        val snap = com.example.engine.BootCrashManager.readSnapshot(context)
                        val fails = maxOf(snap.uncleanBootCount, com.example.nativeos.NokiaNativeBridge.bootFailureCount())
                        vm.showDialog(
                            S40Dialog(
                                title = "Last boot status",
                                message = "Mode: ${snap.lastBootMode}\nBoot failures: $fails\nHAL: ${if (com.example.nativeos.NokiaNativeBridge.isNativeActive) "C++20/C17 NDK" else "JVM"}\nLast fault: ${snap.lastCrashSummary ?: "None (Healthy)"}"
                            )
                        )
                    }
                }
            }
            is S40Screen.CallTimers -> {
                if (selectedIndex == 3) vm.resetCallTimers()
            }
            is S40Screen.DataCounters -> {
                if (selectedIndex == 1) vm.resetPacketData()
            }
            is S40Screen.EqualizerSettings -> {
                val presets = listOf("Normal", "Pop", "Rock", "Jazz", "Classical", "Bass Boost")
                if (selectedIndex in presets.indices) vm.setEqualizer(presets[selectedIndex])
                else if (selectedIndex == presets.size) vm.toggleStereoWidening()
            }
            is S40Screen.ProfileEdit -> {
                if (isLeftSoft) {
                    vm.saveProfileDraft()
                } else {
                    val prof = S40ProfileId.fromId(s.profileId)
                    val curCfg = profileDraft?.takeIf { it.first == prof }?.second ?: settings.profileConfig(prof)
                    when (selectedIndex.coerceIn(0, 6)) {
                        0 -> vm.navigateTo(S40Screen.TonePicker("profile_ringtone", prof.id))
                        1 -> {
                            val types = com.example.engine.ProfileConfig.RINGING_TYPES
                            val next = types[(types.indexOf(curCfg.ringingType).coerceAtLeast(0) + 1) % types.size]
                            vm.updateProfileDraft(prof) { it.copy(ringingType = next) }
                        }
                        2 -> {
                            val nextVol = (curCfg.ringVolume + 1) % 6
                            vm.updateProfileDraft(prof) { it.copy(ringVolume = nextVol) }
                            if (nextVol > 0) vm.soundEngine.playRingtone(curCfg.ringtone, nextVol)
                            else vm.soundEngine.stopMelody()
                        }
                        3 -> vm.updateProfileDraft(prof) { it.copy(vibratingAlert = !it.vibratingAlert) }
                        4 -> vm.navigateTo(S40Screen.TonePicker("profile_message", prof.id))
                        5 -> vm.updateProfileDraft(prof) { it.copy(keypadToneLevel = (it.keypadToneLevel + 1) % 4) }
                        6 -> vm.updateProfileDraft(prof) { it.copy(warningTones = !it.warningTones) }
                    }
                }
            }
            is S40Screen.MemoryStatus -> {
                if (isLeftSoft) {
                    vm.clearBrowserCache()
                } else when (selectedIndex.coerceIn(0, 5)) {
                    0 -> vm.navigateTo(S40Screen.FileManagerHome())
                    1 -> vm.showDeviceStorageInfo()
                    4 -> vm.clearBrowserCache()
                    5 -> vm.resetPacketData()
                }
            }
            is S40Screen.AlarmClock -> {
                val visibleAlarms = if (settings.modelProfile.supportsMultipleAlarms) alarms else alarms.take(1)
                val selectedAlarm = visibleAlarms.getOrNull(selectedIndex.coerceIn(0, (visibleAlarms.size - 1).coerceAtLeast(0)))
                val openNewAlarm: () -> Unit = {
                    val nowHm = SimpleDateFormat("HH:mm", Locale.US).apply {
                        timeZone = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
                    }.format(Date(nowMillis + 60_000L))
                    vm.showDialog(
                        S40Dialog(
                            title = "New alarm",
                            message = "Set alarm time:",
                            isInput = true,
                            isNumeric = true,
                            isTimeInput = true,
                            is24hTime = settings.time24h,
                            inputLabel = if (settings.time24h) "HH:mm" else "hh:mm",
                            inputInitial = nowHm,
                            onConfirmText = { hm ->
                                val clean = hm.trim()
                                if (clean.matches(Regex("^([01]?\\d|2[0-3]):[0-5]\\d$"))) {
                                    vm.saveAlarm(
                                        AlarmEntity(
                                            label = "Alarm",
                                            timeHm = clean.padStart(5, '0'),
                                            isEnabled = true,
                                            repeatDaily = false,
                                            repeatDaysMask = AlarmEntity.MASK_NONE,
                                            vibrate = true
                                        )
                                    )
                                } else {
                                    vm.showToast("Use valid time")
                                }
                            }
                        )
                    )
                }
                if (isLeftSoft) {
                    val openSnoozePicker: () -> Unit = {
                        vm.setContextMenu(
                            com.example.engine.S40Settings.ALARM_SNOOZE_CHOICES.map { mins ->
                                val mark = if (mins == settings.alarmSnoozeMinutes) "* " else ""
                                ContextOption("snooze_$mins", "$mark$mins min") {
                                    vm.setAlarmSnoozeMinutes(mins)
                                }
                            }
                        )
                    }
                    vm.setContextMenu(
                        buildList {
                            if (selectedAlarm != null) {
                                add(ContextOption("tog", if (selectedAlarm.isEnabled) "Turn alarm off" else "Turn alarm on") {
                                    vm.saveAlarm(selectedAlarm.copy(isEnabled = !selectedAlarm.isEnabled))
                                })
                                add(ContextOption("edit_time", "Change time") {
                                    vm.showDialog(
                                        S40Dialog(
                                            title = "Alarm time",
                                            message = "Set alarm time:",
                                            isInput = true,
                                            isNumeric = true,
                                            isTimeInput = true,
                                            is24hTime = settings.time24h,
                                            inputLabel = if (settings.time24h) "HH:mm" else "hh:mm",
                                            inputInitial = selectedAlarm.timeHm,
                                            onConfirmText = { hm ->
                                                val clean = hm.trim()
                                                if (clean.matches(Regex("^([01]?\\d|2[0-3]):[0-5]\\d$"))) {
                                                    vm.saveAlarm(selectedAlarm.copy(timeHm = clean.padStart(5, '0'), isEnabled = true))
                                                } else {
                                                    vm.showToast("Use valid time")
                                                }
                                            }
                                        )
                                    )
                                })
                                add(ContextOption("edit_label", "Edit label") {
                                    vm.showDialog(
                                        S40Dialog(
                                            title = "Alarm label",
                                            message = "Enter alarm title:",
                                            isInput = true,
                                            inputLabel = "Label",
                                            inputInitial = selectedAlarm.label,
                                            onConfirmText = { raw ->
                                                val nextLabel = raw.trim().ifBlank { "Alarm" }.take(24)
                                                vm.saveAlarm(selectedAlarm.copy(label = nextLabel))
                                            }
                                        )
                                    )
                                })
                                add(ContextOption("repeat", "Repeat: ${selectedAlarm.repeatSummary()}") {
                                    val curMask = selectedAlarm.effectiveRepeatMask()
                                    val mark: (Int) -> String = { m -> if (curMask == m) "* " else "" }
                                    vm.setContextMenu(
                                        listOf(
                                            ContextOption("rep_once", "${mark(AlarmEntity.MASK_NONE)}Once") {
                                                vm.setAlarmRepeatMask(selectedAlarm.id, AlarmEntity.MASK_NONE)
                                            },
                                            ContextOption("rep_daily", "${mark(AlarmEntity.MASK_DAILY)}Daily") {
                                                vm.setAlarmRepeatMask(selectedAlarm.id, AlarmEntity.MASK_DAILY)
                                            },
                                            ContextOption("rep_wkdays", "${mark(AlarmEntity.MASK_WEEKDAYS)}Weekdays (Mon-Fri)") {
                                                vm.setAlarmRepeatMask(selectedAlarm.id, AlarmEntity.MASK_WEEKDAYS)
                                            },
                                            ContextOption("rep_wkends", "${mark(AlarmEntity.MASK_WEEKENDS)}Weekends (Sat-Sun)") {
                                                vm.setAlarmRepeatMask(selectedAlarm.id, AlarmEntity.MASK_WEEKENDS)
                                            },
                                            ContextOption("rep_custom", "Custom days...") {
                                                vm.navigateTo(S40Screen.AlarmRepeatDays(selectedAlarm.id))
                                            }
                                        )
                                    )
                                })
                                add(ContextOption("vibe", if (selectedAlarm.vibrate) "Vibrate: On" else "Vibrate: Off") {
                                    vm.saveAlarm(selectedAlarm.copy(vibrate = !selectedAlarm.vibrate))
                                })
                                add(ContextOption("tone", "Tone: ${selectedAlarm.ringtone}") {
                                    vm.navigateTo(S40Screen.TonePicker("alarm", selectedAlarm.id.toString()))
                                })
                                add(ContextOption("test", "Test alarm") {
                                    vm.triggerAlarmPreviewRinging(selectedAlarm)
                                })
                                add(ContextOption("del", "Delete alarm") { vm.deleteAlarm(selectedAlarm) })
                            }
                            add(ContextOption("snooze_dur", "Snooze time: ${settings.alarmSnoozeMinutes} min", openSnoozePicker))
                            if (settings.modelProfile.supportsMultipleAlarms || visibleAlarms.isEmpty()) {
                                add(ContextOption("new", "New alarm", openNewAlarm))
                            }
                        }
                    )
                } else if (selectedAlarm != null) {
                    vm.saveAlarm(selectedAlarm.copy(isEnabled = !selectedAlarm.isEnabled))
                } else {
                    openNewAlarm()
                }
            }
            is S40Screen.AlarmRepeatDays -> {
                val alarmId = s.alarmId
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("days_wkdays", "Weekdays (Mon-Fri)") {
                                vm.setAlarmRepeatMask(alarmId, AlarmEntity.MASK_WEEKDAYS)
                            },
                            ContextOption("days_wkends", "Weekends (Sat-Sun)") {
                                vm.setAlarmRepeatMask(alarmId, AlarmEntity.MASK_WEEKENDS)
                            },
                            ContextOption("days_daily", "Daily (All days)") {
                                vm.setAlarmRepeatMask(alarmId, AlarmEntity.MASK_DAILY)
                            },
                            ContextOption("days_once", "Clear (Once)") {
                                vm.setAlarmRepeatMask(alarmId, AlarmEntity.MASK_NONE)
                            },
                            ContextOption("days_done", "Done") {
                                vm.navigateBack()
                            }
                        )
                    )
                } else {
                    vm.toggleAlarmRepeatDay(alarmId, selectedIndex.coerceIn(0, 6))
                }
            }
            is S40Screen.CalendarMonth -> {
                val calEvents = events.filter { it.type != "ToDo" }
                val selectedEv = calEvents.getOrNull(selectedIndex.coerceIn(0, (calEvents.size - 1).coerceAtLeast(0)))
                val openAddEntry: () -> Unit = {
                    val dateIso = vm.formatCalendarDateIso(org.selectedCalDay)
                    vm.showDialog(
                        S40Dialog("New entry", "Day ${org.selectedCalDay} ($dateIso):", isInput = true, inputLabel = "Title", inputInitial = "", onConfirmText = { title ->
                            val clean = title.trim()
                            if (clean.isNotEmpty()) {
                                vm.saveCalendarEvent(CalendarEventEntity(title = clean, dateIso = dateIso, timeHm = "09:00", type = "Meeting"))
                            } else {
                                vm.showToast("Title required")
                            }
                        })
                    )
                }
                if (isLeftSoft) {
                    val openJumpToDate: () -> Unit = {
                        val initial = String.format(
                            Locale.US,
                            "%02d/%02d/%04d",
                            org.selectedCalDay,
                            org.selectedCalMonth + 1,
                            org.selectedCalYear
                        )
                        vm.showDialog(
                            S40Dialog(
                                title = "Jump to date",
                                message = "Enter date (DD/MM/YYYY):",
                                isInput = true,
                                isNumeric = true,
                                inputType = com.example.engine.NokiaInputType.DATE,
                                inputLabel = "DD/MM/YYYY",
                                inputInitial = initial,
                                onConfirmText = { raw ->
                                    if (vm.parseAndJumpToDate(raw)) {
                                        vm.showToast("Jumped to ${vm.formatCalendarDateIso()}")
                                    } else {
                                        vm.showToast("Invalid date (use DD/MM/YYYY)")
                                    }
                                }
                            )
                        )
                    }
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("add", "Add entry (Day ${org.selectedCalDay})", openAddEntry))
                            add(ContextOption("jump_date", "Jump to date", openJumpToDate))
                            add(ContextOption("today", "Jump to today") { vm.jumpToToday() })
                            add(ContextOption("prev_mo", "Previous month") { vm.shiftCalMonth(-1) })
                            add(ContextOption("next_mo", "Next month") { vm.shiftCalMonth(1) })
                            if (selectedEv != null) {
                                add(ContextOption("view", "View details") {
                                    vm.showDialog(S40Dialog(selectedEv.title, "${selectedEv.dateIso} • ${selectedEv.timeHm}\nType: ${selectedEv.type}\nStatus: ${if (selectedEv.isDone) "Done" else "Scheduled"}"))
                                })
                                add(ContextOption("done", if (selectedEv.isDone) "Mark pending" else "Mark done") {
                                    vm.saveCalendarEvent(selectedEv.copy(isDone = !selectedEv.isDone))
                                })
                                add(ContextOption("del", "Delete entry") { vm.deleteCalendarEvent(selectedEv) })
                            }
                        }
                    )
                } else if (selectedEv != null) {
                    vm.showDialog(S40Dialog(selectedEv.title, "${selectedEv.dateIso} • ${selectedEv.timeHm}\nType: ${selectedEv.type}\nStatus: ${if (selectedEv.isDone) "Done" else "Scheduled"}"))
                } else {
                    openAddEntry()
                }
            }
            is S40Screen.ToDoList -> {
                val todos = events.filter { it.type == "ToDo" }
                val selectedTodo = todos.getOrNull(selectedIndex.coerceIn(0, (todos.size - 1).coerceAtLeast(0)))
                val openAddTask: () -> Unit = {
                    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                    vm.showDialog(
                        S40Dialog("New task", "Task title:", isInput = true, inputLabel = "Task", inputInitial = "", onConfirmText = { title ->
                            val clean = title.trim()
                            if (clean.isNotEmpty()) {
                                vm.saveCalendarEvent(CalendarEventEntity(title = clean, dateIso = today, type = "ToDo"))
                            } else {
                                vm.showToast("Task cannot be empty")
                            }
                        })
                    )
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (selectedTodo != null) {
                                add(ContextOption("tog", if (selectedTodo.isDone) "Mark not done" else "Mark done") {
                                    vm.saveCalendarEvent(selectedTodo.copy(isDone = !selectedTodo.isDone))
                                })
                                add(ContextOption("edit", "Edit task") {
                                    vm.showDialog(S40Dialog("Edit task", "Update task:", isInput = true, inputLabel = "Task", inputInitial = selectedTodo.title, onConfirmText = { title ->
                                        if (title.isNotBlank()) vm.saveCalendarEvent(selectedTodo.copy(title = title.trim()))
                                    }))
                                })
                                add(ContextOption("del", "Delete task") { vm.deleteCalendarEvent(selectedTodo) })
                            }
                            add(ContextOption("add", "Add task", openAddTask))
                            if (todos.any { it.isDone }) {
                                add(ContextOption("clr_done", "Delete done tasks") {
                                    todos.filter { it.isDone }.forEach { vm.deleteCalendarEvent(it) }
                                })
                            }
                        }
                    )
                } else if (selectedTodo != null) {
                    vm.saveCalendarEvent(selectedTodo.copy(isDone = !selectedTodo.isDone))
                } else {
                    openAddTask()
                }
            }
            is S40Screen.NotesList -> {
                val selectedNote = notes.getOrNull(selectedIndex.coerceIn(0, (notes.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(vm.buildNotesListOptions(selectedIndex))
                } else if (selectedNote != null) {
                    vm.navigateTo(S40Screen.NoteEdit(selectedNote.id, selectedNote.title.ifBlank { "Untitled" }))
                } else {
                    vm.navigateTo(S40Screen.NoteEdit())
                }
            }
            is S40Screen.ServiceCommands -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("send", "Send command") { vm.runUssdCommand() },
                            ContextOption("clr", "Clear") { vm.setUssdCode("") },
                            ContextOption("imei", "*#06# (Phone info)") { vm.runUssdCommand("*#06#") },
                            ContextOption("ver", "*#0000# (SW version)") { vm.runUssdCommand("*#0000#") },
                            ContextOption("div", "*#21# (Divert status)") { vm.runUssdCommand("*#21#") }
                        )
                    )
                } else {
                    vm.runUssdCommand()
                }
            }
            is S40Screen.InstantMessaging -> {
                val openWriteDialog: () -> Unit = {
                    vm.showDialog(
                        S40Dialog("Chat message", "Write message:", isInput = true, inputLabel = "Message", inputInitial = textBuf, onConfirmText = { txt ->
                            if (txt.isNotBlank()) vm.sendInstantMessage(txt)
                        })
                    )
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (textBuf.isNotBlank()) {
                                add(ContextOption("send", "Send message") { vm.sendInstantMessage(textBuf) })
                            }
                            add(ContextOption("write", "Write message...", openWriteDialog))
                            addAll(vm.buildTextEditorContextOptions(allowShare = false))
                            if (messages.any { it.folder == "IM" }) {
                                add(ContextOption("clr_chat", "Clear chat") { vm.clearInstantMessages() })
                            }
                        }
                    )
                } else if (textBuf.isNotBlank()) {
                    vm.sendInstantMessage(textBuf)
                } else {
                    openWriteDialog()
                }
            }
            is S40Screen.VoiceMailbox -> {
                vm.placeCall("121", "Voicemail")
            }
            is S40Screen.ContactGroups -> {
                val groupNames = listOf("Family", "Friends", "Work")
                val grp = groupNames[selectedIndex.coerceIn(0, groupNames.lastIndex)]
                val members = contacts.filter { it.groupName == grp }
                val showGroupMembers: () -> Unit = {
                    val summary = if (members.isEmpty()) "No members in $grp."
                    else members.joinToString("\n") { "${it.name} (${it.phone})" }
                    vm.showDialog(S40Dialog("$grp (${members.size})", summary))
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("view", "View members", showGroupMembers))
                            add(ContextOption("tone", "Alert tone: ${settings.ringtone}") {
                                vm.soundEngine.playRingtone(settings.effectiveRingtone, settings.effectiveRingVolume.coerceAtLeast(2), loop = false)
                                vm.showToast("$grp tone: ${settings.effectiveRingtone}")
                            })
                            members.firstOrNull()?.let { first ->
                                add(ContextOption("msg", "Message ${first.name}") {
                                    vm.navigateTo(S40Screen.MessageCompose("SMS", first.phone))
                                })
                            }
                        }
                    )
                } else {
                    showGroupMembers()
                }
            }
            is S40Screen.SpeedDial -> {
                val keyNum = selectedIndex.coerceIn(0, 8) + 1
                if (keyNum == 1) {
                    vm.showDialog(S40Dialog("Key 1", "Key 1 is reserved for Voicemail (121).\nPress Call to dial voicemail."))
                } else if (contacts.isEmpty()) {
                    vm.showToast("Add contacts first")
                } else {
                    val assigned = contacts.find { it.speedDialKey == keyNum }
                    vm.setContextMenu(
                        buildList {
                            if (assigned != null) {
                                add(ContextOption("clear_sd", "Clear Key $keyNum (${assigned.name})") {
                                    vm.clearSpeedDial(keyNum)
                                })
                            }
                            contacts.take(15).forEach { c ->
                                add(ContextOption("sd_${c.id}", "Assign: ${c.name} (${c.phone})") {
                                    vm.assignSpeedDial(keyNum, c)
                                })
                            }
                        }
                    )
                }
            }
            is S40Screen.BusinessCard -> {
                val cardText = "My card: Nokia User • ${settings.modelProfile.displayName} (${settings.bluetoothName})"
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("sms", "Send via message") {
                                vm.navigateTo(S40Screen.MessageCompose("SMS", initialBody = cardText))
                            },
                            ContextOption("copy", "Copy business card") {
                                com.example.platform.NokiaClipboard.copyText(cardText, label = "Business card")
                                vm.showToast("Business card copied")
                            }
                        )
                    )
                } else {
                    vm.navigateTo(S40Screen.MessageCompose("SMS", initialBody = cardText))
                }
            }
            is S40Screen.MessageLog -> {
                if (isLeftSoft) {
                    vm.showDialog(
                        S40Dialog("Clear message log", "Clear Sent, Outbox and Drafts?", isConfirm = true, onConfirm = {
                            vm.clearMessageLog()
                        })
                    )
                }
            }
            is S40Screen.PermissionHistory -> {
                if (isLeftSoft) {
                    vm.clearPermissionLogs()
                    vm.showToast("Access log cleared")
                }
            }
            is S40Screen.SoftwareUpdate -> {
                vm.showDialog(
                    S40Dialog(
                        "Software update",
                        "Phone software is up to date.\nCurrent: ${settings.modelProfile.firmware}\nModel: ${settings.modelProfile.displayName}"
                    )
                )
            }
            is S40Screen.DeviceInfo,
            is S40Screen.J2meCompatReport,
            is S40Screen.ContactMemory,
            is S40Screen.PositioningLog,
            is S40Screen.BrowserPageInfo -> Unit
            else -> Unit
        }
    }

    val densityDpi = context.resources.displayMetrics.densityDpi
    @Suppress("DEPRECATION")
    CompositionLocalProvider(androidx.compose.ui.platform.LocalTextInputService provides null) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.height > 0) {
                    vm.updateDisplayViewport(sz.width, sz.height, densityDpi)
                }
            }
    ) {
        val standbyLeftLabel = if (settings.leftSoftShortcut == "go_to") strings.goTo else shortcutLabel(settings.leftSoftShortcut)
        val standbyRightLabel = if (settings.rightSoftShortcut == "contacts") strings.names else shortcutLabel(settings.rightSoftShortcut)
        val highlightedIsJavaPkg = when (val curScreen = screen) {
            is S40Screen.FileManagerFolder, is S40Screen.GalleryFolder -> {
                val folderName = when (curScreen) {
                    is S40Screen.FileManagerFolder -> curScreen.folder
                    is S40Screen.GalleryFolder -> curScreen.folder
                }
                val storageName = when (curScreen) {
                    is S40Screen.FileManagerFolder -> curScreen.storage
                    is S40Screen.GalleryFolder -> curScreen.storage
                }
                val entries = FileStorageEngine.listDirectoryEntries(
                    context = context,
                    relPath = folderName,
                    storage = storageName,
                    dbFiles = files,
                    sortMode = fileSortMode,
                    searchQuery = fileSearchQuery,
                    includeDirectories = curScreen is S40Screen.FileManagerFolder
                )
                val curEntry = entries.getOrNull(selectedIndex.coerceIn(0, (entries.size - 1).coerceAtLeast(0)))
                val curFile = (curEntry as? com.example.engine.FileBrowserEntry.FileItem)?.entity
                curFile?.name?.let { it.endsWith(".jar", true) || it.endsWith(".jad", true) } == true
            }
            is S40Screen.FileDetail -> {
                val curFile = files.find { it.id == curScreen.fileId }
                curFile?.name?.let { it.endsWith(".jar", true) || it.endsWith(".jad", true) } == true
            }
            else -> false
        }

        val opLabel = simInfo.operatorLabel.ifBlank { settings.operatorName }
        fun asciiOrFallback(v: String, fallback: String): String =
            if (v.isNotBlank() && v.all { it.code in 32..126 }) v else fallback

        val cppStorageStats = remember(bootState, screen, storageRevision) {
            if (bootState == S40BootState.STANDBY &&
                (screen is S40Screen.MemoryStatus || screen is S40Screen.FileManagerHome)
            ) com.example.engine.S40SystemActions.readDeviceStorageStats() else null
        }
        val cppSdCard = remember(bootState, screen, activeFileStorage, storageRevision) {
            if (bootState == S40BootState.STANDBY &&
                (screen is S40Screen.FileManagerHome || screen is S40Screen.FileManagerFolder)
            ) com.example.engine.S40SystemActions.readRemovableSdCard(context) else null
        }
        val cppAppUsedBytes = remember(bootState, screen, files, storageRevision) {
            if (bootState == S40BootState.STANDBY && screen is S40Screen.MemoryStatus) FileStorageEngine.totalUsedBytes(context) else 0L
        }
        val cppBtOn = remember(bootState, screen, settings.bluetoothOn, btDevices) {
            if (bootState == S40BootState.STANDBY &&
                (screen is S40Screen.ConnectivitySettings ||
                    screen is S40Screen.BluetoothManager ||
                    screen is S40Screen.BluetoothPaired ||
                    screen is S40Screen.BluetoothSearch)
            ) {
                com.example.engine.S40SystemActions.isDeviceBluetoothOn(context) ?: settings.bluetoothOn
            } else {
                settings.bluetoothOn
            }
        }
        val cppWifiOn = remember(bootState, screen, radioState.hasWifi, wifiNetworks) {
            if (bootState == S40BootState.STANDBY &&
                (screen is S40Screen.ConnectivitySettings ||
                    screen is S40Screen.WifiManager ||
                    screen is S40Screen.WifiNetworks)
            ) {
                com.example.platform.NokiaWifiController.isEnabled(context) ||
                    (com.example.engine.S40SystemActions.isDeviceWifiEnabled(context) == true) ||
                    radioState.hasWifi
            } else {
                false
            }
        }
        val cppWifiLabel = remember(bootState, screen, radioState.hasWifi, wifiNetworks, cppWifiOn) {
            if (bootState == S40BootState.STANDBY && screen is S40Screen.ConnectivitySettings) {
                val activeSsid = wifiNetworks.firstOrNull { it.connected }?.ssid
                    ?: com.example.platform.NokiaWifiController.currentConnectedSsid(context)
                when {
                    activeSsid.isNotBlank() -> com.example.ui.components.sanitizeNokiaAscii(activeSsid.take(14))
                    radioState.hasWifi -> "Connected"
                    cppWifiOn -> "On"
                    else -> "Off"
                }
            } else {
                "Off"
            }
        }
        val cppEngineDiag = remember(bootState, screen) {
            if (bootState == S40BootState.STANDBY && screen is S40Screen.BrowserSettings) {
                NokiaBrowserFacade.engineDiagnosticSummary(context)
            } else {
                "Nokia Chromium"
            }
        }
        val cppFileMgrHomeRows = remember(bootState, screen, activeFileStorage, cppSdCard, storageRevision) {
            if (bootState == S40BootState.STANDBY && screen is S40Screen.FileManagerHome) {
                val effStorage = if (activeFileStorage == "MemoryCard" && cppSdCard != null) "MemoryCard" else "Phone"
                com.example.ui.screens.buildFileManagerHomeRows(context, effStorage, cppSdCard)
            } else {
                emptyList()
            }
        }
        val cppFolderItemCounts = remember(bootState, screen, cppFileMgrHomeRows, activeFileStorage, cppSdCard, files, storageRevision) {
            if (bootState == S40BootState.STANDBY && screen is S40Screen.FileManagerHome) {
                val effStorage = if (activeFileStorage == "MemoryCard" && cppSdCard != null) "MemoryCard" else "Phone"
                buildMap {
                    cppFileMgrHomeRows.forEach { row ->
                        if (row is com.example.ui.screens.FileManagerHomeRow.FolderRow) {
                            put(
                                row.folderKey,
                                FileStorageEngine.countItemsInFolder(context, row.folderKey, effStorage, files)
                            )
                        }
                    }
                }
            } else {
                emptyMap()
            }
        }
        val cppFileMgrFolderEntries = remember(bootState, screen, files, fileSortMode, fileSearchQuery, cppSdCard, storageRevision) {
            val folderScreen = screen as? S40Screen.FileManagerFolder
            if (bootState == S40BootState.STANDBY && folderScreen != null) {
                FileStorageEngine.listDirectoryEntries(
                    context = context,
                    relPath = folderScreen.folder,
                    storage = folderScreen.storage,
                    dbFiles = files,
                    sortMode = fileSortMode,
                    searchQuery = fileSearchQuery,
                    includeDirectories = true
                )
            } else {
                emptyList()
            }
        }
        val isOffRtcAlarmActive = bootState == S40BootState.OFF && (ringingAlarm != null || powerOffAlarmBootPrompt)
        val cppOverlayPayload = if ((bootState == S40BootState.STANDBY || isOffRtcAlarmActive) && NokiaNativeBridge.isNativeActive) {
            com.example.ui.components.buildCppFbOverlayPayload(
                settings = settings,
                nowMillis = nowMillis,
                operatorName = opLabel,
                isScreenSaverActive = isScreenSaverActive,
                ringingAlarm = ringingAlarm,
                powerOffAlarmBootPrompt = powerOffAlarmBootPrompt && bootState == S40BootState.OFF,
                keyguardLocked = keyguardLocked,
                lockedEmergencyBuf = lockedEmergencyBuf,
                inCall = inCall
            )
        } else null
        val cppRawScreenPayload = if ((bootState == S40BootState.STANDBY || isOffRtcAlarmActive) && NokiaNativeBridge.isNativeActive) {
            cppOverlayPayload ?: com.example.ui.components.buildCppFbPayload(
                screen = screen,
                settings = settings,
                isOsPowerSaveMode = radioState.isOsPowerSaveMode,
                showSimServices = showSimServices,
                contacts = contacts,
                messages = messages,
                callLogs = callLogs,
                events = events,
                notes = notes,
                alarms = alarms,
                bookmarks = bookmarks,
                downloads = browserDownloads,
                tabs = browserTabs,
                j2meApps = j2meApps,
                permLogs = permLogs,
                stkMenu = vm.currentStkMenu().let { it.first to it.second.map { item -> item.title } },
                emergencyHistoryLines = emergencyAlertHistory.map { "${it.categoryLabel}: ${it.title}" },
                deviceInfoRows = listOf(
                    "Phone model" to settings.modelProfile.displayName,
                    "Type" to settings.modelProfile.rmCode,
                    "Software" to "${settings.modelProfile.firmware} (Up to date)",
                    "Language" to settings.language.englishName,
                    "Display" to "480x600 C++ FB",
                    "Operator" to opLabel,
                    "SIM status" to simInfo.status.name,
                    "Battery" to "${radioState.batteryPercent}%",
                    "Signal" to "${radioState.signalBars}/4",
                    "Core" to "C++20 OS",
                    "Renderer" to "Pure Framebuf",
                    "OpenGL" to remember { NokiaNativeBridge.getOpenGlVersion() }
                ),
                memoryStatusRows = listOf(
                    "App files" to com.example.engine.S40SystemActions.formatBytes(cppAppUsedBytes),
                    "Free storage" to (cppStorageStats?.let { com.example.engine.S40SystemActions.formatBytes(it.freeBytes) } ?: "Check"),
                    "Total storage" to (cppStorageStats?.let { com.example.engine.S40SystemActions.formatBytes(it.totalBytes) } ?: "Check"),
                    "Contacts / SMS" to "${contacts.size} / ${messages.size}",
                    "Clear cache" to "Tap",
                    "Reset data" to "${settings.packetDataKb} KB"
                ),
                swUpdateRows = listOf(
                    "Current software" to settings.modelProfile.firmware,
                    "Phone model" to settings.modelProfile.displayName,
                    "Status" to "No updates found"
                ),
                pageInfoText = buildString {
                    append("Title: ${browserPageInfo.title}\n")
                    append("URL: ${browserPageInfo.url}\n")
                    append("Engine: ${com.example.engine.BrowserEnvironment.engineSummary(context)}\n")
                    append("User-Agent: ${com.example.engine.BrowserEnvironment.realDeviceUserAgent(context)}\n")
                    append("HTTPS: ${if (browserPageInfo.isHttps) "Yes" else "No"}\n")
                    append("TLS verified: ${if (browserPageInfo.tlsVerified) "Yes" else "No"}")
                },
                eqPreset = media.equalizerPreset,
                stereoWidening = media.stereoWidening,
                contactSearch = contactSearch,
                profileDraft = profileDraft,
                btOn = cppBtOn,
                btDevices = btDevices,
                btScanning = btScanning,
                wifiOn = cppWifiOn,
                wifiNetworks = wifiNetworks,
                wifiScanning = wifiScanning,
                wifiLabel = cppWifiLabel,
                hotspotLiveInfo = hotspotLiveInfo,
                engineDiag = cppEngineDiag,
                standbySoftLeft = asciiOrFallback(standbyLeftLabel, "Go to"),
                standbySoftCenter = if (standbyFocusIdx >= 0) "Open" else asciiOrFallback(strings.menu, "Menu"),
                standbySoftRight = if (standbyFocusIdx >= 0) asciiOrFallback(strings.back, "Back") else asciiOrFallback(standbyRightLabel, "Names"),
                selectedIndex = selectedIndex,
                apnProfiles = apnList,
                activeApnId = activeApn.id,
                apnDraft = apnDraft
            ) ?: com.example.ui.components.buildCppFbExtraPayload(
                screen = screen,
                settings = settings,
                nowMillis = nowMillis,
                contacts = contacts,
                messages = messages,
                events = events,
                notes = notes,
                files = files,
                bookmarks = bookmarks,
                j2meApps = j2meApps,
                permRecords = permRecords,
                dialBuffer = dialBuffer,
                media = media,
                org = org,
                ussdCode = ussdCode,
                textBuf = textBuf,
                composeRec = composeRec,
                composeSubj = composeSubj,
                composeAttachmentName = composeAttachment?.name.orEmpty(),
                composeFocusRec = composeFocusRec,
                inputModeBadge = com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang),
                contactEditDraft = contactEditDraft,
                browserAddressText = browserAddressEditor.text,
                fileSearchQuery = fileSearchQuery,
                fileMgrHomeRows = cppFileMgrHomeRows,
                fileMgrFolderEntries = cppFileMgrFolderEntries,
                activeFileStorage = activeFileStorage,
                highlightedIsJavaPkg = highlightedIsJavaPkg,
                j2meSnap = j2meSnap,
                j2meVmUi = j2meVmUi,
                j2meVmFrame = j2meVmFrame,
                phoneStorageStats = cppStorageStats,
                sdCard = cppSdCard,
                folderItemCounts = cppFolderItemCounts,
                radioCountrySearch = radioCountrySearch,
                composeAttachments = composeAttachments,
                composeForcedMms = composeForcedMms,
                composeSoftkeys = (screen as? S40Screen.MessageCompose)?.let { vm.composeSoftkeys(it) },
                fileSortMode = fileSortMode,
                musicSortMode = musicSortMode,
                playlists = playlists,
                playlistTracks = playlistTracks,
                sortedVideoItems = if (screen is S40Screen.MediaHome) vm.sortedVideoFiles() else null,
                sortedMusicItems = if (screen is S40Screen.MusicSongs) vm.sortedMusicFiles() else null,
                activeMusicQueue = if (screen is S40Screen.MusicPlayer) vm.activeMusicQueue() else null,
                videoHudVisible = videoHudVisible,
                videoPrepared = videoPrepared,
                videoErrorMsg = videoErrorMsg,
                musicVolBarVisible = musicVolBarVisible
            )
        } else null

        val activeDialogObj = dialog
        val cppScreenPayload = when {
            cppRawScreenPayload == null -> null
            isOffRtcAlarmActive -> cppRawScreenPayload
            !isScreenSaverActive && activeDialogObj != null && !activeDialogObj.isInput -> cppRawScreenPayload.copy(
                softLeft = activeDialogObj.leftSoftLabel,
                softCenter = "",
                softRight = activeDialogObj.rightSoftLabel.ifBlank { if (activeDialogObj.isConfirm) "Cancel" else "Close" }
            )
            !isScreenSaverActive && contextMenu.isNotEmpty() -> cppRawScreenPayload.copy(
                softLeft = contextSoftkeys?.first ?: "Select",
                softCenter = contextSoftkeys?.second ?: "",
                softRight = contextSoftkeys?.third ?: "Cancel"
            )
            else -> cppRawScreenPayload
        }
        val activeCppItemCount = when {
            cppOverlayPayload != null -> cppOverlayPayload.rowLabels.size
            screen is S40Screen.MainMenu -> buildMainMenuItems(strings, showSimServices).size
            screen is S40Screen.CallRegisterHome -> if (settings.modelProfile.hasGpsPositioningLog) 7 else 6
            cppScreenPayload != null && (cppScreenPayload.mode == 1 || cppScreenPayload.mode == 5 || (cppScreenPayload.mode == 3 && cppScreenPayload.rowLabels.isNotEmpty())) ->
                cppScreenPayload.rowLabels.size
            else -> 0
        }
        val useCppFramebuffer = (
            (bootState == S40BootState.STANDBY &&
                pendingPerm == null &&
                activeEmergencyAlert == null &&
                simPicker == null &&
                !usbPromptVisible &&
                shareSheetRequest == null &&
                symbolPicker == null &&
                installOverlay == null &&
                (isScreenSaverActive || activeDialogObj == null || !activeDialogObj.isInput)) ||
                isOffRtcAlarmActive
            ) &&
            NokiaNativeBridge.isNativeActive &&
            cppScreenPayload != null

        LaunchedEffect(bootState, screen, activeCppItemCount) {
            if (bootState == S40BootState.STANDBY && activeCppItemCount > 0) {
                NokiaNativeBridge.uiSetItemCount(activeCppItemCount)
            }
        }

        val hasBottomSheetOverlay = symbolPicker != null || simPicker != null || contextMenu.isNotEmpty() || dialog != null || pendingPerm != null || usbPromptVisible || shareSheetRequest != null || installOverlay != null
        val showSoftkeyBar = (!isScreenSaverActive && bootState == S40BootState.STANDBY && !useCppFramebuffer) ||
            ((bootState == S40BootState.RECOVERY || bootState == S40BootState.CRASH_RECOVERY) && hasBottomSheetOverlay)

        @Composable
        fun RenderCppFramebufferSurface(
            payload: com.example.ui.components.CppFbPayload,
            fbWidth: Int = 480,
            fbHeight: Int = 600
        ) {
            val ctxLabels = remember(contextMenu, isOffRtcAlarmActive) {
                if (isOffRtcAlarmActive) emptyArray() else Array(contextMenu.size) { contextMenu[it].label }
            }
            val effDialogOpen = if (isOffRtcAlarmActive) false else activeDialogObj != null
            val effDialogMsg = if (isOffRtcAlarmActive) "" else activeDialogObj?.message.orEmpty()
            val fbStateKey = (
                bootState.ordinal * 137 +
                    (ringingAlarm?.hashCode() ?: 0) +
                    (if (powerOffAlarmBootPrompt) 149 else 0) +
                    screen.hashCode() * 31 +
                    selectedIndex * 17 +
                    activeCppItemCount * 23 +
                    ctxLabels.size * 13 +
                    contextMenuIdx * 7 +
                    ctxLabels.contentHashCode() +
                    (if (effDialogOpen) (activeDialogObj?.title?.hashCode() ?: 0) + (activeDialogObj?.message?.hashCode() ?: 0) + (if (activeDialogObj?.isConfirm == true) 83 else 0) else 0) +
                    (if (settings.menuLayout == "grid") 1 else 2) +
                    (if (settings.time24h) 47 else 0) +
                    settings.dateFormat.hashCode() +
                    settings.timeZone.hashCode() +
                    settings.theme.ordinal * 3 +
                    settings.wallpaper.id.hashCode() +
                    settings.customWallpaperPath.hashCode() +
                    settings.activeProfile.ordinal * 5 +
                    (if (settings.isSilent) 29 else 0) +
                    (if (torchOn) 11 else 0) +
                    (if (isScreenSaverActive) 103 else 0) +
                    (if (keyguardLocked) 107 else 0) +
                    (if (settings.alwaysOnDisplay) 109 else 0) +
                    (if (settings.powerSaver) 113 else 0) +
                    (if (settings.sleepMode) 127 else 0) +
                    settings.screenSaver.hashCode() +
                    settings.backlightTimeoutSec * 131 +
                    unreadCount * 19 +
                    radioState.signalBars * 37 +
                    radioState.batteryPercent * 41 +
                    (if (radioState.isCharging) 43 else 0) +
                    opLabel.hashCode() +
                    contactSearch.hashCode() +
                    contactEditDraft.hashCode() +
                    (profileDraft?.hashCode() ?: 0) +
                    (apnDraft?.hashCode() ?: 0) +
                    settings.configApnsJson.hashCode() +
                    settings.configActiveApnId.hashCode() +
                    payload.mode * 53 +
                    payload.headerTitle.hashCode() +
                    payload.headerBadge.hashCode() +
                    payload.activeRowIndex * 101 +
                    (if (payload.showRadioDots) 89 else 0) +
                    (if (payload.showMainMenuIcons) 97 else 0) +
                    payload.softLeft.hashCode() +
                    payload.softCenter.hashCode() +
                    payload.softRight.hashCode() +
                    payload.heroValue.hashCode() +
                    payload.heroSub.hashCode() +
                    payload.heroStatus.hashCode() +
                    (if (payload.heroDarkSurface) 59 else 0) +
                    payload.heroProgress * 61 +
                    payload.heroBars * 67 +
                    payload.calYear * 71 +
                    payload.calMonth * 73 +
                    payload.calSelectedDay * 79 +
                    payload.calEventMask +
                    payload.rowLabels.contentHashCode() +
                    payload.rowValues.contentHashCode() +
                    payload.rowIcons.contentHashCode() +
                    payload.rowBarPercents.contentHashCode() +
                    payload.rowIconPaths.contentHashCode() +
                    payload.rowSubtitles.contentHashCode() +
                    (if (payload.showChevrons) 157 else 0) +
                    (if (payload.stackedForm) 163 else 0) +
                    composeAttachments.hashCode() +
                    (if (composeForcedMms) 167 else 0) +
                    composeFocusRow * 173 +
                    settings.mmsMaxSizeKb * 179 +
                    payload.bodyText.hashCode() +
                    (inCall?.durationSeconds ?: 0) +
                    (if (screen is S40Screen.Stopwatch) (org.swMillis / 100L).toInt() else 0) +
                    (if (screen is S40Screen.CountdownTimer) org.timerSecondsLeft else 0) +
                    (if (screen is S40Screen.VoiceRecorder) media.recordingSeconds else 0) +
                    (if (screen is S40Screen.MusicPlayer) {
                        (media.musicPositionMs / 1000) +
                            media.musicVolumePercent * 223 +
                            (if (musicVolBarVisible) 227 else 0)
                    } else 0) +
                    (if (screen is S40Screen.VideoPlayer) {
                        (media.videoPositionMs / 1000) +
                            (if (media.videoPlaying) 229 else 0) +
                            (if (media.videoLandscape) 233 else 0) +
                            (if (videoHudVisible) 239 else 0) +
                            (if (videoPrepared) 241 else 0) +
                            (if (media.videoMuted) 251 else 0) +
                            media.videoVolumePercent * 257 +
                            (videoErrorMsg?.hashCode() ?: 0)
                    } else 0) +
                    metaCacheVersion * 191 +
                    media.repeatMode * 193 +
                    (if (media.shuffleOn) 197 else 0) +
                    (media.activePlaylistId?.toInt() ?: 0) +
                    playlists.hashCode() +
                    playlistTracks.hashCode() +
                    fileSortMode.ordinal * 199 +
                    musicSortMode.ordinal * 211 +
                    (if (screen is S40Screen.J2meRunner) {
                        j2meSnap.state.ordinal * 11 +
                            j2meSnap.viewport.hashCode() +
                            j2meSnap.statusText.hashCode() +
                            j2meVmUi.frameSeq.toInt() * 13 +
                            (if (j2meVmUi.paused) 17 else 0) +
                            (if (j2meVmUi.isLoading) 19 else 0) +
                            (j2meVmUi.errorText?.hashCode() ?: 0) +
                            j2meVmUi.leftCommandLabel.hashCode() +
                            j2meVmUi.rightCommandLabel.hashCode() +
                            j2meVmUi.lcduiTitle.hashCode() +
                            j2meVmUi.lcduiBody.hashCode() +
                            j2meVmUi.lcduiItems.hashCode() +
                            j2meVmUi.lcduiSelectedIndex * 29 +
                            j2meVmUi.unsupportedApis.size * 31 +
                            (j2meVmUi.totalStepsExecuted and 0xFFFF).toInt() +
                            (j2meVmFrame?.hashCode() ?: 0)
                    } else 0) +
                    ((nowMillis / 60_000L).toInt())
                )
            val isJ2meLcduiList = screen is S40Screen.J2meRunner &&
                payload.mode == 1 &&
                j2meVmUi.isLcduiScreen &&
                j2meVmUi.lcduiItems.isNotEmpty()
            com.example.ui.components.S40NativeFramebufferView(
                settings = settings,
                nowMillis = nowMillis,
                operatorName = opLabel,
                signalBars = radioState.signalBars,
                batteryPercent = radioState.batteryPercent,
                charging = radioState.isCharging,
                torchOn = torchOn,
                unreadCount = unreadCount,
                selectedIndex = if (isJ2meLcduiList) {
                    j2meVmUi.lcduiSelectedIndex
                } else when (val cur = screen) {
                    is S40Screen.ContactEdit -> contactEditDraft.focusedField.coerceIn(0, (contactEditDraft.totalRows - 1).coerceAtLeast(0))
                    is S40Screen.MessageCompose -> composeFocusRow.coerceIn(0, (vm.composeFormRowKeys(cur).size - 1).coerceAtLeast(0))
                    else -> selectedIndex
                },
                itemCount = activeCppItemCount,
                payload = payload,
                contextLabels = ctxLabels,
                contextSelectedIdx = contextMenuIdx,
                dialogOpen = effDialogOpen,
                dialogMessage = effDialogMsg,
                stateKey = fbStateKey,
                onSelectIndex = { idx ->
                    if (isJ2meLcduiList) {
                        vm.selectJ2meLcduiItem(idx)
                    } else when (val cur = screen) {
                        is S40Screen.ContactEdit -> vm.setContactEditFocus(idx)
                        is S40Screen.MessageCompose -> vm.setComposeFocusRow(cur, idx)
                        else -> vm.setSelectedIndex(idx)
                    }
                },
                onSelectContextOption = { vm.executeContextOption(it) },
                onKeyPress = { vm.onKeyPress(it) },
                onCalcOp = { vm.setCalcOp(it) },
                onCalcEquals = { vm.evalCalc() },
                onSelectCalDay = { vm.selectCalDay(it) },
                onActivateMode3Row = null,
                onMusicAction = if (screen is S40Screen.MusicPlayer && !isOffRtcAlarmActive) {
                    { action ->
                        when (action) {
                            "shuffle" -> vm.toggleShuffle()
                            "prev" -> vm.nextMusicTrack(-1)
                            "play_pause" -> vm.toggleMusicPlay()
                            "next" -> vm.nextMusicTrack(+1)
                            "repeat" -> vm.cycleRepeatMode()
                        }
                    }
                } else null,
                onMusicSeekFraction = if (screen is S40Screen.MusicPlayer && !isOffRtcAlarmActive) {
                    { frac ->
                        if (media.musicDurationMs > 0) {
                            val targetMs = (frac.coerceIn(0f, 1f) * media.musicDurationMs).toInt()
                            vm.seekMusicBy(targetMs - media.musicPositionMs)
                        }
                    }
                } else null,
                onVideoAction = if (screen is S40Screen.VideoPlayer && !isOffRtcAlarmActive) {
                    { action ->
                        when (action) {
                            "toggle_hud" -> {
                                val next = !videoHudVisible
                                videoHudVisible = next
                                if (next) videoHudInteractTick += 1
                            }
                            "prev" -> {
                                videoHudVisible = true
                                videoHudInteractTick += 1
                                val curVid = (screen as? S40Screen.VideoPlayer)?.fileId
                                if (curVid != null) vm.stepVideoTrack(-1, curVid)
                            }
                            "play_pause" -> {
                                videoHudVisible = true
                                videoHudInteractTick += 1
                                videoPlayPauseTrigger += 1
                            }
                            "next" -> {
                                videoHudVisible = true
                                videoHudInteractTick += 1
                                val curVid = (screen as? S40Screen.VideoPlayer)?.fileId
                                if (curVid != null) vm.stepVideoTrack(+1, curVid)
                            }
                        }
                    }
                } else null,
                onVideoSeekFraction = if (screen is S40Screen.VideoPlayer && !isOffRtcAlarmActive) {
                    { frac ->
                        videoHudVisible = true
                        videoHudInteractTick += 1
                        videoDirectSeekFraction = frac.coerceIn(0f, 1f)
                        videoDirectSeekSeq += 1
                    }
                } else null,
                onSetNoteFocusTitle = if (screen is S40Screen.NoteEdit && !isOffRtcAlarmActive) {
                    { focusTitle -> vm.setNoteEditFocusTitle(focusTitle) }
                } else null,
                onTapScreen = if (isScreenSaverActive && cppOverlayPayload != null && !isOffRtcAlarmActive) {
                    { vm.wakeScreen() }
                } else null,
                onUserActivity = { vm.wakeScreen() },
                fbWidth = fbWidth,
                fbHeight = fbHeight
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (bootState) {
                    S40BootState.OFF -> {
                        if (isOffRtcAlarmActive) {
                            if (useCppFramebuffer && cppScreenPayload != null) {
                                RenderCppFramebufferSurface(cppScreenPayload)
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(settings.theme.screenBg)
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val curRing = ringingAlarm
                                    Text(
                                        text = if (curRing != null) curRing.label.ifBlank { "Alarm" } else "Switch on phone?",
                                        fontSize = 18.sp,
                                        color = settings.theme.textPrimary
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = if (curRing != null) {
                                            com.example.viewmodel.S40ViewModel.formatTimeForDisplay(curRing.timeHm, settings.time24h)
                                        } else {
                                            "Alarm stopped. Switch on the phone now?"
                                        },
                                        fontSize = 14.sp,
                                        color = settings.theme.textSecondary
                                    )
                                    Spacer(Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(
                                            text = if (curRing != null) "Stop" else "Yes",
                                            color = settings.theme.accent,
                                            fontSize = 14.sp,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clickable {
                                                    if (curRing != null) vm.stopRingingAlarm() else vm.respondPowerOffAlarmBootPrompt(true)
                                                }
                                                .padding(8.dp)
                                        )
                                        Text(
                                            text = if (curRing != null) "Snooze" else "No",
                                            color = settings.theme.textPrimary,
                                            fontSize = 14.sp,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clickable {
                                                    if (curRing != null) vm.snoozeRingingAlarm(settings.alarmSnoozeMinutes) else vm.respondPowerOffAlarmBootPrompt(false)
                                                }
                                                .padding(8.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF050608))
                                    .clickable { vm.startBootSequence() }
                            )
                        }
                    }
                    S40BootState.BOOTING -> {
                        S40BootOverlay(
                            isShutdown = false,
                            style = settings.bootStyle,
                            modelName = settings.modelProfile.displayName,
                            skipAllowed = settings.bootSkipAllowed,
                            soundEnabled = settings.bootSoundEnabled,
                            isFastBoot = bootIsFast,
                            statusText = bootStatusText,
                            onVideoFinished = { vm.finishBootFromVideo() },
                            onVideoFallback = { vm.playBootFallbackAudio() },
                            onSkip = { vm.skipBoot() }
                        )
                    }
                    S40BootState.RECOVERY, S40BootState.CRASH_RECOVERY -> {
                        val isCrashMode = bootState == S40BootState.CRASH_RECOVERY
                        S40RecoveryScreen(
                            isCrashRecovery = isCrashMode,
                            crashSummary = crashSummary,
                            failureCount = bootFailureCount,
                            selectedIndex = recoverySelectedIdx,
                            diagnosticText = recoveryDiagnosticText,
                            theme = settings.theme,
                            onSelectIndex = { vm.selectRecoveryIndex(it) },
                            onActivateIndex = { vm.executeRecoveryOption(it) },
                            onCloseDiagnostics = { vm.closeRecoveryDiagnostics() },
                            onQuickReboot = {
                                com.example.engine.BootCrashManager.clearCrashState(context)
                                vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = isCrashMode)
                            }
                        )
                    }
                    S40BootState.SHUTTING_DOWN -> {
                        S40BootOverlay(
                            isShutdown = true,
                            style = settings.bootStyle,
                            modelName = settings.modelProfile.displayName,
                            skipAllowed = false,
                            onSkip = {}
                        )
                    }
                    S40BootState.STANDBY -> {
                        val videoScreen = if (cppOverlayPayload == null) screen as? S40Screen.VideoPlayer else null
                        if (useCppFramebuffer && cppScreenPayload != null && videoScreen != null) {
                            val vidFile = files.find { it.id == videoScreen.fileId }
                            val useLandscape = media.videoLandscape
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                val stageModifier = if (useLandscape) {
                                    Modifier
                                        .requiredSize(width = maxHeight, height = maxWidth)
                                        .graphicsLayer { rotationZ = 90f }
                                } else {
                                    Modifier.fillMaxSize()
                                }
                                Box(modifier = stageModifier) {
                                    NokiaVideoSurfaceView(
                                        file = vidFile,
                                        settings = settings,
                                        volumePercent = media.videoVolumePercent,
                                        isMuted = media.videoMuted,
                                        isLandscape = useLandscape,
                                        playPauseTrigger = videoPlayPauseTrigger,
                                        seekRequestSeq = videoSeekSeq,
                                        seekDeltaMs = videoSeekDeltaMs,
                                        seekDirectRequestSeq = videoDirectSeekSeq,
                                        seekDirectFraction = videoDirectSeekFraction,
                                        restartTrigger = videoRestartTrigger,
                                        onPlaybackStateChanged = { playing, pos, dur, prep, err ->
                                            vm.updateVideoPlaybackState(playing, pos, dur)
                                            videoPrepared = prep
                                            videoErrorMsg = err
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    RenderCppFramebufferSurface(
                                        payload = cppScreenPayload,
                                        fbWidth = if (useLandscape) 600 else 480,
                                        fbHeight = if (useLandscape) 480 else 600
                                    )
                                }
                            }
                        } else if (useCppFramebuffer && cppScreenPayload != null) {
                            RenderCppFramebufferSurface(cppScreenPayload)
                        } else Column(modifier = Modifier.fillMaxSize()) {
                            S40StatusBar(
                                settings = settings,
                                nowMillis = nowMillis,
                                unreadCount = unreadCount,
                                hasActiveAlarm = hasAlarm,
                                keyguardLocked = keyguardLocked,
                                torchOn = torchOn,
                                transparentOnStandby = false,
                                simStatus = simInfo.status,
                                radioState = radioState,
                                usbConnected = usbState.isConnected,
                                modifier = Modifier.zIndex(2f)
                            )

                    val hideHeader = screen is S40Screen.WebBrowserView ||
                        screen is S40Screen.CameraApp ||
                        screen is S40Screen.VideoRecorder ||
                        screen is S40Screen.VideoPlayer ||
                        screen is S40Screen.FileDetail

                    if (!hideHeader) {
                        S40HeaderBar(
                            title = screen.title,
                            theme = settings.theme,
                            rightBadge = "",
                            fontScale = settings.fontScale
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clipToBounds()
                    ) {
                        AnimatedContent(
                            targetState = screen,
                            contentKey = { if (it is S40Screen.CameraApp || it is S40Screen.VideoRecorder) "camera_host" else it },
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "s40_screen_transition"
                        ) { cur ->
                            when (cur) {
                                is S40Screen.GalleryHome -> {
                                    val galleryItems = vm.galleryMediaFiles()
                                    GalleryGridScreen(
                                        items = galleryItems,
                                        selectedIndex = selectedIndex,
                                        settings = settings,
                                        onSelectIndex = { vm.setSelectedIndex(it) },
                                        onActivateIndex = { idx ->
                                            galleryItems.getOrNull(idx)?.let { vm.openMediaFile(it) }
                                        }
                                    )
                                }
                                is S40Screen.FileDetail -> {
                                    val imgs = vm.sortedImageFiles()
                                    val imgIdx = imgs.indexOfFirst { it.id == cur.fileId }
                                    val idxLabel = if (imgIdx >= 0) "${imgIdx + 1}/${imgs.size}" else ""
                                    FileDetailScreen(
                                        file = files.find { it.id == cur.fileId },
                                        settings = settings,
                                        viewerZoom = media.viewerZoom,
                                        viewerRotation = media.viewerRotation,
                                        viewerPanX = media.viewerPanX,
                                        viewerPanY = media.viewerPanY,
                                        photoIndexLabel = idxLabel
                                    )
                                }
                                is S40Screen.ImageEditor -> {
                                    val targetFile = files.find { it.id == cur.fileId }
                                    ImageEditorScreen(
                                        file = targetFile,
                                        editState = imageEditState,
                                        settings = settings,
                                        onSelectTool = { vm.selectEditTool(it) },
                                        onApplyTool = { idx ->
                                            val f = targetFile ?: return@ImageEditorScreen
                                            when (EditorTool.entries[idx.coerceIn(0, EditorTool.entries.lastIndex)]) {
                                                EditorTool.ROTATE_LEFT -> vm.rotateEditImageLeft()
                                                EditorTool.ROTATE_RIGHT -> vm.rotateEditImage()
                                                EditorTool.ROTATE_180 -> vm.rotateEditImage180()
                                                EditorTool.FLIP_H -> vm.flipEditImageH()
                                                EditorTool.FLIP_V -> vm.flipEditImageV()
                                                EditorTool.FILTER -> vm.cycleEditFilter()
                                                EditorTool.BRIGHT -> vm.cycleEditBrightness()
                                                EditorTool.TEXT -> vm.showDialog(
                                                    S40Dialog(
                                                        title = "Add text",
                                                        message = "Caption to overlay on photo:",
                                                        isInput = true,
                                                        inputLabel = "Text (max 80 chars)",
                                                        inputInitial = vm.imageEditState.value.overlayText,
                                                        onConfirmText = { txt -> vm.setEditOverlayText(txt) }
                                                    )
                                                )
                                                EditorTool.COLOR -> vm.cycleEditTextColor()
                                                EditorTool.POS -> vm.cycleEditTextPosition()
                                                EditorTool.SAVE -> vm.saveEditedImageCopy(f)
                                            }
                                        }
                                    )
                                }
                                is S40Screen.Slideshow -> {
                                    val imgs = vm.sortedImageFiles().filter {
                                        it.resourceKey.isNotEmpty() && it.resourceKey != "camera_vga_black"
                                    }
                                    SlideshowScreen(
                                        images = imgs,
                                        state = slideshowState,
                                        settings = settings,
                                        onAdvanceNext = {
                                            if (slideshowState.shuffle && imgs.size > 1) {
                                                val curIdx = slideshowState.currentIndex.coerceIn(0, imgs.lastIndex)
                                                var nextIdx = curIdx
                                                while (nextIdx == curIdx) {
                                                    nextIdx = kotlin.random.Random.nextInt(imgs.size)
                                                }
                                                vm.jumpSlideshowTo(nextIdx, imgs.size)
                                            } else {
                                                vm.stepSlideshow(+1, imgs.size)
                                            }
                                        },
                                        onTogglePlay = { vm.toggleSlideshowPlay() }
                                    )
                                }
                                is S40Screen.CameraApp -> CameraViewfinderScreen(
                                    isVideo = false,
                                    media = media,
                                    showGrid = settings.cameraGridEnabled,
                                    theme = settings.theme,
                                    hasCameraPermission = hasCameraPermission,
                                    hasHardwareCamera = hasHardwareCamera,
                                    useFrontCamera = media.cameraFrontLens,
                                    torchEnabled = torchOn,
                                    captureTrigger = cameraCaptureTrigger,
                                    onPhotoCaptured = { file ->
                                        val meta = "${media.cameraSize} • ${media.cameraQuality} • ${media.cameraFilter}"
                                        vm.registerCapturedMediaFile(file, "Images", "image/jpeg", meta)
                                    },
                                    onCameraError = { msg -> vm.showToast(msg) },
                                    onLaunchCapture = { requestCameraAndCapture(false) },
                                    onCameraClosed = {
                                        val latest = vm.currentScreen.value
                                        if (torchOn && latest !is S40Screen.CameraApp && latest !is S40Screen.VideoRecorder) {
                                            vm.setFlashlight(true, silent = true)
                                        }
                                    }
                                )
                                is S40Screen.VideoRecorder -> CameraViewfinderScreen(
                                    isVideo = true,
                                    media = media,
                                    showGrid = false,
                                    theme = settings.theme,
                                    hasCameraPermission = hasCameraPermission,
                                    hasHardwareCamera = hasHardwareCamera,
                                    useFrontCamera = media.cameraFrontLens,
                                    torchEnabled = torchOn,
                                    videoToggleTrigger = cameraVideoToggleTrigger,
                                    onRecordingStateChanged = { recording ->
                                        vm.setCameraRecordingState(recording)
                                    },
                                    onVideoSaved = { file ->
                                        vm.registerCapturedMediaFile(file, "Videos", "video/mp4", "Recorded with Camera")
                                    },
                                    onCameraError = { msg -> vm.showToast(msg) },
                                    onLaunchCapture = { requestCameraAndCapture(true) },
                                    onCameraClosed = {
                                        val latest = vm.currentScreen.value
                                        if (torchOn && latest !is S40Screen.CameraApp && latest !is S40Screen.VideoRecorder) {
                                            vm.setFlashlight(true, silent = true)
                                        }
                                    }
                                )
                                is S40Screen.WebBrowserView -> {
                                    if (!settings.mobileDataEnabled || settings.flightMode) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(settings.theme.screenBg)
                                                .padding(16.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = if (settings.flightMode) "Flight mode active" else "Mobile data is off",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = settings.theme.textPrimary
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = if (settings.flightMode) {
                                                    "Turn off Flight mode to browse the web."
                                                } else {
                                                    "Turn on Mobile data (APN: ${settings.configApn}) in Connectivity to load pages."
                                                },
                                                fontSize = 12.sp,
                                                color = settings.theme.textSecondary,
                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                            )
                                            Spacer(Modifier.height(14.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(settings.theme.accent)
                                                    .clickable {
                                                        if (settings.flightMode) vm.setSetting("flight_mode", "false")
                                                        else vm.setSetting("mobile_data_enabled", "true")
                                                    }
                                                    .padding(horizontal = 16.dp, vertical = 9.dp)
                                            ) {
                                                Text(
                                                    text = if (settings.flightMode) "Turn off Flight mode" else "Enable Mobile data",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    } else {
                                        NokiaWebViewportScreen(
                                            url = browserUrl,
                                            loadUrlEvent = browserLoadUrlEvent,
                                            settings = settings,
                                            focusHighlight = browserFocusHighlight,
                                            pageInfo = browserPageInfo,
                                            tabs = browserTabs,
                                            scrollDelta = browserScrollDelta,
                                            scrollEdgeEvent = browserScrollEdgeEvent,
                                            activateEvent = browserClickEvent,
                                            backEvent = browserBackEvent,
                                            forwardEvent = browserForwardEvent,
                                            reloadEvent = browserReloadEvent,
                                            stopEvent = browserStopEvent,
                                            injectTextEvent = browserInjectTextEvent,
                                            pointerState = browserPointerState,
                                            selectionState = browserSelectionState,
                                            readSelectionEvent = browserReadSelectionEvent,
                                            pasteIntoPageEvent = browserPastePageEvent,
                                            inspectPointerEvent = browserInspectPointerEvent,
                                            focusInputEvent = browserFocusInputEvent,
                                            isUrlBarFocused = browserUrlBarFocused && !cur.isMailApp,
                                            isMailApp = cur.isMailApp,
                                            onUrlBarClick = { if (!cur.isMailApp) vm.openBrowserAddressBar(browserUrl) },
                                            onScrollYChanged = { vm.updateBrowserScrollY(it) },
                                            onSelectionAndCaretUpdate = { hs, sel, ed, href ->
                                                vm.onBrowserSelectionAndCaretUpdate(hs, sel, ed, href)
                                            },
                                            onPointerHoverResult = { t, l, h, e, inter, rx, ry, rw, rh ->
                                                vm.onBrowserPointerHoverResult(t, l, h, e, rx, ry, rw, rh, inter)
                                            },
                                            onSelectionReadResult = { vm.onBrowserSelectionReadResult(it) },
                                            onUrlChanged = { vm.syncCurrentBrowserUrl(it) },
                                            onNavigationMeta = { u, title, prog, loading, sslWarn, errTxt, canBack, canFwd ->
                                                vm.updateBrowserNavigationMeta(u, title, prog, loading, sslWarn, errTxt, canBack, canFwd)
                                            },
                                            onFocusNodesScanned = { vm.onBrowserFocusNodesScanned(it) },
                                            onDownloadRequested = { fileName, dlUrl, mime, bytes, referer, ua ->
                                                vm.recordBrowserDownload(fileName, dlUrl, mime, bytes, referer, ua)
                                            },
                                            onEditableActivated = { fieldLabel, initialValue, htmlInputType ->
                                                vm.openBrowserEditableInputDialog(fieldLabel, initialValue, htmlInputType)
                                            },
                                            onOpenConnectivity = { vm.navigateTo(S40Screen.ConnectivitySettings) }
                                        )
                                    }
                                }
                                is S40Screen.J2meRunner -> {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color(0xFF060B10))
                                            .padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = "VM ERROR",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFEF4444)
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = j2meVmUi.errorText
                                                ?: "Nokia C++20 OS native library (libnokia_os.so) is unavailable.",
                                            fontSize = 12.sp,
                                            color = Color.White,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                }
                    }
                }

                // Physical LCD Brightness / Battery Saver Dimming Scrim (non-blocking, skipped while sleeping/off)
                val dimAlpha = if (isScreenSaverActive) 0f else ((5 - settings.displayBrightness).coerceIn(0, 4) * 0.11f +
                    (if (settings.batterySaver || radioState.isOsPowerSaveMode) 0.12f else 0f)).coerceIn(0f, 0.58f)
                if (bootState == S40BootState.STANDBY && dimAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = dimAlpha))
                    )
                }

                // Bottom-sheet & system overlays anchored cleanly right ABOVE S40SoftkeyBar
                activeEmergencyAlert?.let { alert ->
                    S40EmergencyAlertOverlay(
                        alert = alert,
                        theme = settings.theme,
                        settings = settings,
                        onDismiss = { vm.dismissEmergencyAlert() }
                    )
                }
                if (!useCppFramebuffer && contextMenu.isNotEmpty()) {
                    S40ContextMenuOverlay(
                        options = contextMenu,
                        selectedIdx = contextMenuIdx,
                        theme = settings.theme,
                        onSelect = { opt ->
                            val idx = contextMenu.indexOf(opt)
                            if (idx >= 0) vm.executeContextOption(idx) else {
                                vm.closeContextMenu()
                                opt.action()
                            }
                        },
                        onDismiss = { vm.closeContextMenu() }
                    )
                }
                simPicker?.let { picker ->
                    S40DualSimPickerOverlay(
                        picker = picker,
                        theme = settings.theme,
                        onSelect = { idx -> vm.selectSimPickerOption(idx) },
                        onDismiss = { vm.dismissSimPicker() }
                    )
                }
                if (!isScreenSaverActive && (!useCppFramebuffer || dialog?.isInput == true)) {
                    S40DialogOverlay(
                        dialog = dialog,
                        inputText = dialogInput,
                        onInputChange = { vm.setDialogInput(it) },
                        theme = settings.theme,
                        inputModeBadge = com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang),
                        timeAmPm = dialogTimeAmPm,
                        onToggleAmPm = { vm.toggleDialogTimeAmPm() },
                        onConfirm = { vm.confirmDialog() },
                        onDismiss = { vm.dismissDialog() }
                    )
                }
                symbolPicker?.let { picker ->
                    S40SymbolPickerOverlay(
                        state = picker,
                        emojis = com.example.engine.InputEngine.emojiPalette,
                        symbols = com.example.engine.InputEngine.commonSymbols,
                        theme = settings.theme,
                        columns = com.example.engine.InputEngine.SYMBOL_PICKER_COLUMNS,
                        onSelectTab = { vm.selectSymbolPickerTab(it) },
                        onPickCell = { vm.pickSymbolPickerCell(it) },
                        onDismiss = { vm.closeSymbolPicker() }
                    )
                }
                pendingPerm?.let { req ->
                    S40PermissionPromptOverlay(
                        request = req,
                        selectedIdx = selectedPermIdx,
                        theme = settings.theme,
                        onDecision = { vm.respondPermission(it) }
                    )
                }
                if (usbPromptVisible) {
                    S40UsbPromptOverlay(
                        usbState = usbState,
                        theme = settings.theme,
                        onSelectFileStorage = { vm.respondUsbPrompt(fileStorage = true) },
                        onSelectChargeOnly = { vm.respondUsbPrompt(fileStorage = false) }
                    )
                }
                shareSheetRequest?.let { req ->
                    S40ShareSheetOverlay(
                        request = req,
                        contacts = contacts,
                        pickingContact = shareSheetPickingContact,
                        selectedIdx = shareSheetIdx,
                        theme = settings.theme,
                        onSelectTarget = { vm.executeShareTarget(it) },
                        onPickContact = { vm.shareToContact(it) },
                        onBackToTargets = { vm.backShareSheetToTargets() },
                        onDismiss = { vm.closeShareSheet() }
                    )
                }
                installOverlay?.let { inst ->
                    S40InstallOverlay(
                        state = inst,
                        theme = settings.theme,
                        onOpenInstalled = { vm.openInstalledAppFromOverlay() },
                        onDismiss = { vm.dismissInstallOverlay() }
                    )
                }
                progressOverlay?.let { prog ->
                    S40ProgressOverlay(
                        title = prog.title,
                        subtitle = prog.subtitle,
                        progress = prog.progress,
                        theme = settings.theme
                    )
                }
            }

            // Shared Nokia Softkey Bar — shown only for non-C++ hardware/IME/system sheets
            if (showSoftkeyBar) {
                val activeInst = installOverlay
                val activePerm = pendingPerm
                val activeDialog = dialog
                val activeAlert = activeEmergencyAlert
                val softLeftLabel = when {
                    activeAlert != null -> "OK"
                    activePerm != null -> "Allow"
                    simPicker != null -> "Select"
                    usbPromptVisible -> "Storage"
                    shareSheetRequest != null -> "Select"
                    symbolPicker != null -> if (symbolPicker?.inTabBar == true) "Select" else "Insert"
                    activeDialog != null -> activeDialog.leftSoftLabel
                    contextMenu.isNotEmpty() -> (contextSoftkeys?.first ?: "Select")
                    activeInst != null -> when (activeInst.stage) {
                        com.example.viewmodel.InstallStage.INSTALLING -> ""
                        com.example.viewmodel.InstallStage.DONE -> if (activeInst.installedApp != null) "Open" else ""
                        com.example.viewmodel.InstallStage.ERROR -> "OK"
                    }
                    else -> screen.leftSoftLabel
                }
                val softCenterLabel = when {
                    activeAlert != null -> "OK"
                    activePerm != null -> if (com.example.engine.PermissionManager.supportsOneTime(activePerm.permission)) "Once" else ""
                    simPicker != null -> "OK"
                    usbPromptVisible -> ""
                    shareSheetRequest != null -> ""
                    symbolPicker != null -> if (symbolPicker?.inTabBar == true) "Select" else "Insert"
                    activeDialog != null -> ""
                    contextMenu.isNotEmpty() -> (contextSoftkeys?.second ?: "")
                    activeInst != null -> when (activeInst.stage) {
                        com.example.viewmodel.InstallStage.INSTALLING -> ""
                        com.example.viewmodel.InstallStage.DONE -> if (activeInst.installedApp != null) "Open" else ""
                        com.example.viewmodel.InstallStage.ERROR -> "OK"
                    }
                    screen is S40Screen.GalleryHome -> {
                        val gItems = vm.galleryMediaFiles()
                        val selItem = gItems.getOrNull(selectedIndex.coerceIn(0, (gItems.size - 1).coerceAtLeast(0)))
                        when {
                            selItem == null -> ""
                            FileStorageEngine.isVideoFile(selItem.name, selItem.mimeType, selItem.folder) -> "Play"
                            else -> "View"
                        }
                    }
                    screen is S40Screen.VideoRecorder -> if (media.videoRecording) "Stop" else "Record"
                    screen is S40Screen.VideoPlayer -> if (media.videoPlaying) "Pause" else "Play"
                    screen is S40Screen.Slideshow -> if (slideshowState.isPlaying) "Pause" else "Play"
                    screen is S40Screen.WebBrowserView && !(screen as S40Screen.WebBrowserView).isMailApp && browserUrlBarFocused -> "Search"
                    else -> screen.centerSoftLabel
                }
                val softRightLabel = when {
                    activeAlert != null -> "Close"
                    pendingPerm != null -> "Deny"
                    simPicker != null -> "Cancel"
                    usbPromptVisible -> "Charge"
                    shareSheetRequest != null -> if (shareSheetPickingContact) "Back" else "Close"
                    symbolPicker != null -> "Cancel"
                    activeDialog != null -> when {
                        activeDialog.isInput && dialogInput.isNotEmpty() -> "Clear"
                        activeDialog.rightSoftLabel.isNotBlank() -> activeDialog.rightSoftLabel
                        activeDialog.isConfirm || activeDialog.isInput -> "Cancel"
                        else -> "Close"
                    }
                    contextMenu.isNotEmpty() -> (contextSoftkeys?.third ?: "Cancel")
                    activeInst != null -> when (activeInst.stage) {
                        com.example.viewmodel.InstallStage.INSTALLING -> ""
                        com.example.viewmodel.InstallStage.DONE -> "Close"
                        com.example.viewmodel.InstallStage.ERROR -> "Close"
                    }
                    screen is S40Screen.Calculator && org.hasCalcContent -> "Clear"
                    screen is S40Screen.NoteEdit && (
                        (if (composeFocusRec) composeRec else textBuf).isNotEmpty() || t9Digits.isNotEmpty()
                        ) -> "Clear"
                    else -> screen.rightSoftLabel
                }
                S40SoftkeyBar(
                    leftLabel = softLeftLabel,
                    centerLabel = softCenterLabel,
                    rightLabel = softRightLabel,
                    theme = settings.theme,
                    transparentOnStandby = false,
                    onLeftClick = { vm.onKeyPress(S40Key.SOFT_LEFT) },
                    onCenterClick = { vm.onKeyPress(S40Key.SELECT) },
                    onRightClick = { vm.onKeyPress(S40Key.SOFT_RIGHT) }
                )
            }
        }
    }
    }
}

private val shortcutCycleIds = listOf(
    "camera", "contacts", "create_sms", "gallery", "files",
    "games", "apps", "music", "radio", "browser",
    "calendar", "alarms", "notes", "calculator", "bluetooth", "profiles", "dialer", "flashlight"
)

private val leftSoftCycleIds = listOf("go_to") + shortcutCycleIds
private val rightSoftCycleIds = listOf("contacts") + shortcutCycleIds.filter { it != "contacts" }

private val timeZoneList = listOf(
    "GMT+00:00", "GMT+01:00", "GMT+02:00", "GMT+03:00", "GMT+04:00",
    "GMT+05:30", "GMT+06:00", "GMT+08:00", "GMT+09:00", "GMT-05:00", "GMT-08:00"
)

private fun shortcutLabel(id: String): String = when (id) {
    "go_to" -> "Go to"
    "camera" -> "Camera"
    "contacts" -> "Contacts"
    "create_sms" -> "Create message"
    "gallery" -> "Gallery"
    "files" -> "Files"
    "games" -> "Games"
    "apps" -> "Apps"
    "music" -> "Music player"
    "radio" -> "Live Radio"
    "browser" -> "Internet"
    "calendar" -> "Calendar"
    "alarms" -> "Alarm clock"
    "notes" -> "Notes"
    "calculator" -> "Calculator"
    "bluetooth" -> "Bluetooth"
    "profiles" -> "Profiles"
    "dialer" -> "Dialer"
    "dual_sim" -> "Dialer"
    "flashlight" -> "Flashlight"
    else -> id
}

private data class PendingImportRequest(
    val folder: String? = null,
    val autoInstallJar: Boolean = false,
    val onImported: ((FileItemEntity) -> Unit)? = null
)

