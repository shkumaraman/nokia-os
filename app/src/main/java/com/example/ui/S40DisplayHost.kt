package com.example.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.webkit.ValueCallback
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import com.example.data.FileItemEntity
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
import com.example.ui.screens.AccessCodesSettingsScreen
import com.example.ui.screens.AlarmClockScreen
import com.example.ui.screens.AppCategoryScreen
import com.example.ui.screens.AppPermissionDetailScreen
import com.example.ui.screens.ApplicationsHomeScreen
import com.example.ui.screens.BluetoothManagerScreen
import com.example.ui.screens.BookmarksListScreen
import com.example.ui.screens.BootSettingsScreen
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.CalendarMonthScreen
import com.example.ui.screens.CallBarringSettingsScreen
import com.example.ui.screens.CallDivertSettingsScreen
import com.example.ui.screens.CallLogListScreen
import com.example.ui.screens.CallRegisterHomeScreen
import com.example.ui.screens.CameraViewfinderScreen
import com.example.ui.screens.CompatReportScreen
import com.example.ui.screens.ContactDetailScreen
import com.example.ui.screens.ContactEditScreen
import com.example.ui.screens.ContactsListScreen
import com.example.ui.screens.CountdownTimerScreen
import com.example.ui.screens.DialerScreen
import com.example.ui.screens.FileDetailScreen
import com.example.ui.screens.FileManagerFolderScreen
import com.example.ui.screens.FileManagerHomeScreen
import com.example.ui.screens.FmRadioScreen
import com.example.ui.screens.GalleryFolderScreen
import com.example.ui.screens.GalleryHomeScreen
import com.example.ui.screens.GoToShortcutsScreen
import com.example.ui.screens.ImageEditorScreen
import com.example.ui.screens.SlideshowScreen
import com.example.ui.screens.InfoDocumentScreen
import com.example.ui.screens.InstantMessagingScreen
import com.example.ui.screens.J2meInstallerScreen
import com.example.ui.screens.J2meRunnerScreen
import com.example.ui.screens.MainMenuScreen
import com.example.ui.screens.MailHomeScreen
import com.example.ui.screens.MediaHomeScreen
import com.example.ui.screens.MessageComposeScreen
import com.example.ui.screens.MessageFolderScreen
import com.example.ui.screens.MessageReadScreen
import com.example.ui.screens.MessageSettingsScreen
import com.example.ui.screens.MessageTemplatesScreen
import com.example.ui.screens.MessagingHomeScreen
import com.example.ui.screens.MusicPlayerScreen
import com.example.ui.screens.NokiaVideoPlayerScreen
import com.example.ui.screens.NoteEditScreen
import com.example.ui.screens.NotesListScreen
import com.example.ui.screens.OrganiserHomeScreen
import com.example.ui.screens.PermissionHistoryScreen
import com.example.ui.screens.PermissionManagerScreen
import com.example.ui.screens.ProfilesListScreen
import com.example.ui.screens.ServiceCommandsScreen
import com.example.ui.screens.SettingsHomeScreen
import com.example.ui.screens.SimServicesAppScreen
import com.example.ui.screens.SimpleSettingsListScreen
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.screens.EmergencyAlertsSettingsScreen
import com.example.ui.screens.EmergencyAlertsHistoryScreen
import com.example.ui.screens.S40RenderSettingsScreen
import com.example.ui.screens.StandbyScreen
import com.example.ui.screens.StopwatchScreen
import com.example.ui.screens.ThemePickerScreen
import com.example.ui.screens.ToDoListScreen
import com.example.ui.screens.TonePickerScreen
import com.example.ui.screens.VoiceRecorderScreen
import com.example.ui.screens.WallpaperPickerScreen
import com.example.ui.screens.WifiHotspotManagerScreen
import com.example.ui.screens.buildMainMenuItems
import com.example.ui.screens.nextBootStyle
import com.example.ui.screens.nextLanguage
import com.example.browser.NokiaBrowserFacade
import com.example.browser.ui.NokiaBrowserAddressBarScreen
import com.example.browser.ui.NokiaBrowserDownloadsScreen
import com.example.browser.ui.NokiaBrowserHomeScreen
import com.example.browser.ui.NokiaBrowserPageInfoScreen
import com.example.browser.ui.NokiaBrowserTabsScreen
import com.example.browser.ui.NokiaWebViewportScreen
import com.example.engine.SandboxPermission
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
    val toast by vm.toast.collectAsStateWithLifecycle()
    val inCall by vm.inCall.collectAsStateWithLifecycle()
    val activeEmergencyAlert by vm.activeEmergencyAlert.collectAsStateWithLifecycle()
    val emergencyAlertHistory by vm.emergencyAlertHistory.collectAsStateWithLifecycle()
    val imageEditState by vm.imageEditState.collectAsStateWithLifecycle()
    val slideshowState by vm.slideshowState.collectAsStateWithLifecycle()
    val ringingAlarm by vm.ringingAlarm.collectAsStateWithLifecycle()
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
    val fileSearchQuery by vm.fileSearchQuery.collectAsStateWithLifecycle()
    val installOverlay by vm.installOverlay.collectAsStateWithLifecycle()
    val media by vm.mediaState.collectAsStateWithLifecycle()
    val org by vm.organizerState.collectAsStateWithLifecycle()
    val ussdCode by vm.ussdCode.collectAsStateWithLifecycle()
    val textBuf by vm.textBuffer.collectAsStateWithLifecycle()
    val composeRec by vm.composeRecipient.collectAsStateWithLifecycle()
    val composeSubj by vm.composeSubject.collectAsStateWithLifecycle()
    val composeAttachment by vm.composeAttachment.collectAsStateWithLifecycle()
    val composeFocusRec by vm.composeFocusRecipient.collectAsStateWithLifecycle()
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
    val contactEditDraft by vm.contactEditDraft.collectAsStateWithLifecycle()
    val profileDraft by vm.profileDraft.collectAsStateWithLifecycle()
    val standbyFocusIdx by vm.standbyFocusIdx.collectAsStateWithLifecycle()
    val writingLanguage by vm.writingLanguage.collectAsStateWithLifecycle()
    val isScreenSaverActive by vm.isScreenSaverActive.collectAsStateWithLifecycle()
    val simInfo by vm.simInfo.collectAsStateWithLifecycle()
    val radioState by vm.radioState.collectAsStateWithLifecycle()
    val stkPath by vm.stkPath.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val strings = stringsFor(settings.language)
    val showSimServices = vm.shouldShowSimServices(settings, simInfo)
    val activeWritingLang = if (settings.language == com.example.model.S40Language.EN) com.example.model.S40Language.EN else (writingLanguage ?: settings.language)
    val unreadCount = messages.count { it.folder == "INBOX" && !it.isRead }
    val hasAlarm = alarms.any { it.isEnabled }
    val isStandby = screen is S40Screen.Standby

    var pendingImport by remember { mutableStateOf<PendingImportRequest?>(null) }
    var pendingBrowserFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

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

    val browserChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = pendingBrowserFileCallback
        pendingBrowserFileCallback = null
        if (callback != null) {
            val uris = S40FilePicker.parseFileChooserResult(result.resultCode, result.data)
            callback.onReceiveValue(uris)
        }
    }

    val isInBrowser = screen is S40Screen.WebBrowserView
    DisposableEffect(isInBrowser) {
        onDispose {
            if (!isInBrowser) {
                pendingBrowserFileCallback?.onReceiveValue(null)
                pendingBrowserFileCallback = null
            }
        }
    }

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
    var videoRestartTrigger by remember { mutableIntStateOf(0) }
    var pendingCameraAction by remember { mutableStateOf<String?>(null) }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        val action = pendingCameraAction
        pendingCameraAction = null
        if (granted) {
            when (action) {
                "photo" -> {
                    vm.triggerCameraShutterWithOptionalTimer {
                        cameraCaptureTrigger += 1
                    }
                }
                "video" -> cameraVideoToggleTrigger += 1
            }
        } else {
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
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        } else if (isVideo) {
            cameraVideoToggleTrigger += 1
        } else {
            vm.triggerCameraShutterWithOptionalTimer {
                cameraCaptureTrigger += 1
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(screen) {
        if (screen is S40Screen.CameraApp || screen is S40Screen.VideoRecorder) {
            vm.openCameraSession(isVideo = screen is S40Screen.VideoRecorder)
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            hasCameraPermission = granted
            if (!granted && hasHardwareCamera) {
                pendingCameraAction = null
                cameraPermLauncher.launch(Manifest.permission.CAMERA)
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
            is S40Screen.CallRegisterHome -> 7
            is S40Screen.CallLogList -> callLogs.count { s.filter.equals("ALL", ignoreCase = true) || it.type.equals(s.filter, ignoreCase = true) }
            is S40Screen.CallTimers -> 4
            is S40Screen.DataCounters -> 2
            is S40Screen.SettingsHome -> 20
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
            is S40Screen.DisplaySettings -> 15
            is S40Screen.DateTimeSettings -> 5
            is S40Screen.ShortcutsSettings -> 6
            is S40Screen.DualSimSettings -> 6
            is S40Screen.RestoreFactory -> 2
            is S40Screen.ThemePicker -> com.example.model.S40ThemePreset.entries.size
            is S40Screen.WallpaperPicker -> com.example.model.S40Wallpaper.entries.size + 1
            is S40Screen.ConnectivitySettings -> 6
            is S40Screen.LocationSettings -> 5
            is S40Screen.BluetoothManager -> 3
            is S40Screen.WifiHotspot -> 4
            is S40Screen.CallSettings -> 9
            is S40Screen.CallDivertSettings -> 6
            is S40Screen.CallBarringSettings -> 4
            is S40Screen.PhoneSettings -> 6
            is S40Screen.EnhancementsSettings -> 3
            is S40Screen.ConfigSettings -> 9
            is S40Screen.SecuritySettings -> 6
            is S40Screen.AccessCodesSettings -> 4
            is S40Screen.SimServices -> vm.currentStkMenu().second.size
            is S40Screen.AccessibilitySettings -> 8
            is S40Screen.BootSettings -> 9
            is S40Screen.MemoryStatus -> 6
            is S40Screen.MessageTemplates -> 7
            is S40Screen.MessageSettings -> 6
            is S40Screen.MessageSendTo -> 1 + contacts.size
            is S40Screen.GalleryHome -> files.count {
                it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" ||
                    FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) ||
                    it.mimeType.startsWith("image/")
            }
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
            is S40Screen.MediaHome -> 6
            is S40Screen.EqualizerSettings -> 7
            is S40Screen.OrganiserHome -> 5
            is S40Screen.DeviceInfo -> 11
            is S40Screen.SoftwareUpdate -> 3
            is S40Screen.AlarmClock -> if (settings.modelProfile.supportsMultipleAlarms) alarms.size else alarms.size.coerceAtMost(1)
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
                com.example.engine.PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty()).size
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
            is S40Screen.BrowserSettings -> 9
            else -> 0
        }
    }

    // D-pad 3-column grid navigation for GalleryHome & Apps list, plus photo cycling inside FileDetail
    vm.activeScreenDirectionAction = { key ->
        val s = screen
        fun moveGrid3(curIdx: Int, size: Int, dir: S40Key): Int {
            if (size <= 0) return 0
            val cur = curIdx.coerceIn(0, size - 1)
            val cols = 3
            val lastRowStart = ((size - 1) / cols) * cols
            return when (dir) {
                S40Key.DPAD_LEFT -> if (cur > 0) cur - 1 else size - 1
                S40Key.DPAD_RIGHT -> if (cur < size - 1) cur + 1 else 0
                S40Key.DPAD_UP -> {
                    if (cur - cols >= 0) cur - cols
                    else {
                        val col = cur % cols
                        val target = lastRowStart + col
                        if (target < size) target else (lastRowStart - cols + col).coerceAtLeast(0)
                    }
                }
                S40Key.DPAD_DOWN -> {
                    if (cur + cols < size) cur + cols
                    else if (cur / cols < lastRowStart / cols) size - 1
                    else cur % cols
                }
                else -> cur
            }
        }
        when (s) {
            is S40Screen.GalleryHome -> {
                val mediaItems = files.filter {
                    it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" ||
                        FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) ||
                        it.mimeType.startsWith("image/")
                }
                if (mediaItems.isEmpty()) true
                else {
                    vm.setSelectedIndex(moveGrid3(selectedIndex, mediaItems.size, key))
                    true
                }
            }
            is S40Screen.ApplicationsHome, is S40Screen.AppCategory -> {
                if (j2meApps.isEmpty()) true
                else {
                    vm.setSelectedIndex(moveGrid3(selectedIndex, j2meApps.size, key))
                    true
                }
            }
            is S40Screen.FileDetail -> {
                val imgs = files.filter { it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/") }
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
                    S40Key.DPAD_LEFT -> {
                        val delta = com.example.nativeos.NokiaNativeBridge.mediaSeekDeltaForKey(false, false)
                        com.example.nativeos.NokiaNativeBridge.videoSeekBy(delta.toLong())
                        videoSeekDeltaMs = delta
                        videoSeekSeq += 1
                        true
                    }
                    S40Key.DPAD_RIGHT -> {
                        val delta = com.example.nativeos.NokiaNativeBridge.mediaSeekDeltaForKey(true, false)
                        com.example.nativeos.NokiaNativeBridge.videoSeekBy(delta.toLong())
                        videoSeekDeltaMs = delta
                        videoSeekSeq += 1
                        true
                    }
                    S40Key.STAR -> {
                        vm.toggleVideoMute()
                        true
                    }
                    S40Key.HASH -> {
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
                val imgs = files.filter {
                    (it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/")) &&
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
                val screens = listOf(
                    S40Screen.MessageCompose("SMS"), S40Screen.MessageFolder("INBOX"), S40Screen.MessageFolder("SENT"),
                    S40Screen.MessageFolder("DRAFTS"), S40Screen.MessageFolder("OUTBOX"), S40Screen.MessageFolder("SAVED"),
                    S40Screen.MessageCompose("MMS"), S40Screen.MessageCompose("AUDIO"), S40Screen.MailHome,
                    S40Screen.MessageCompose("FLASH"), S40Screen.InstantMessaging, S40Screen.VoiceMailbox,
                    S40Screen.MessageTemplates, S40Screen.ServiceCommands, S40Screen.MessageSettings
                )
                screens.getOrNull(selectedIndex.coerceIn(0, screens.lastIndex))?.let { vm.navigateTo(it) }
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
                    it.name.contains(contactSearch, true) || it.phone.contains(contactSearch)
                }
                val c = filtered.getOrNull(selectedIndex.coerceIn(0, (filtered.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (c != null) {
                                add(ContextOption("view", "View") { vm.navigateTo(S40Screen.ContactDetail(c.id)) })
                                add(ContextOption("call", "Call") { vm.placeCall(c.phone, c.name) })
                                add(ContextOption("sms", "Send message") { vm.navigateTo(S40Screen.MessageCompose("SMS", c.phone)) })
                            }
                            add(ContextOption("add", "Add new contact") { vm.navigateTo(S40Screen.ContactEdit()) })
                            if (c != null) {
                                add(ContextOption("edit", "Edit") { vm.navigateTo(S40Screen.ContactEdit(c.id)) })
                                add(ContextOption("copy_num", "Copy number") {
                                    com.example.platform.NokiaClipboard.copyText(c.phone, label = "Phone")
                                    vm.showToast("Number copied")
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
                    if (c != null) vm.navigateTo(S40Screen.ContactDetail(c.id))
                    else vm.navigateTo(S40Screen.ContactEdit())
                }
            }
            is S40Screen.ContactDetail -> {
                val c = contacts.find { it.id == s.contactId }
                if (c != null) {
                    if (isLeftSoft) {
                        vm.setContextMenu(
                            listOf(
                                ContextOption("call", "Call") { vm.placeCall(c.phone, c.name) },
                                ContextOption("sms", "Send message") { vm.navigateTo(S40Screen.MessageCompose("SMS", c.phone)) },
                                ContextOption("edit", "Edit") { vm.navigateTo(S40Screen.ContactEdit(c.id)) },
                                ContextOption("copy_num", "Copy number") {
                                    com.example.platform.NokiaClipboard.copyText(c.phone, label = "Phone")
                                    vm.showToast("Number copied")
                                },
                                ContextOption("share_contact", "Share contact") {
                                    val res = com.example.platform.NokiaShare.shareText("${c.name}: ${c.phone}", title = "Share contact")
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
                        vm.placeCall(c.phone, c.name)
                    }
                }
            }
            is S40Screen.CallRegisterHome -> {
                val targets = listOf(
                    S40Screen.CallLogList("MISSED"), S40Screen.CallLogList("RECEIVED"), S40Screen.CallLogList("DIALLED"),
                    S40Screen.CallTimers, S40Screen.DataCounters, S40Screen.MessageLog, S40Screen.PositioningLog
                )
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open") { targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.let { vm.navigateTo(it) } },
                            ContextOption("clear", "Clear log lists") { vm.clearCallLogs(null) }
                        )
                    )
                } else {
                    targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.let { vm.navigateTo(it) }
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
                val targets = listOf<() -> Unit>(
                    { vm.navigateTo(S40Screen.ProfilesList) },
                    { vm.navigateTo(S40Screen.TonesSettings) },
                    { vm.navigateTo(S40Screen.DisplaySettings) },
                    { vm.navigateTo(S40Screen.DateTimeSettings) },
                    { vm.navigateTo(S40Screen.ShortcutsSettings) },
                    { vm.navigateTo(S40Screen.ConnectivitySettings) },
                    { vm.navigateTo(S40Screen.LocationSettings) },
                    { vm.navigateTo(S40Screen.CallSettings) },
                    { vm.navigateTo(S40Screen.DualSimSettings) },
                    { vm.navigateTo(S40Screen.PhoneSettings) },
                    { vm.navigateTo(S40Screen.EnhancementsSettings) },
                    { vm.navigateTo(S40Screen.ConfigSettings) },
                    { vm.navigateTo(S40Screen.SecuritySettings) },
                    { vm.navigateTo(S40Screen.AccessibilitySettings) },
                    { vm.navigateTo(S40Screen.EmergencyAlertsSettings) },
                    { vm.navigateTo(S40Screen.PermissionManagerScreen) },
                    { vm.navigateTo(S40Screen.SoftwareUpdate) },
                    { vm.navigateTo(S40Screen.MemoryStatus) },
                    { vm.navigateTo(S40Screen.DeviceInfo) },
                    { vm.navigateTo(S40Screen.RestoreFactory) }
                )
                targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.invoke()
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
                    1 -> vm.openWifiControlPanel()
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
            is S40Screen.WifiHotspot -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("toggle", if (settings.wifiHotspotOn) "Turn hotspot off" else "Turn hotspot on") { vm.toggleWifiHotspot() },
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
                            }
                        )
                    )
                } else {
                    when (selectedIndex.coerceIn(0, 3)) {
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
                    }
                }
            }
            is S40Screen.CameraApp -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("cap", "Capture photo") { requestCameraAndCapture(false) })
                            if (!hasCameraPermission && hasHardwareCamera) {
                                add(ContextOption("perm", "Allow camera permission") {
                                    pendingCameraAction = null
                                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                })
                            }
                            add(ContextOption("lens", if (media.cameraFrontLens) "Camera: Front" else "Camera: Back") {
                                vm.toggleCameraLens()
                            })
                            add(ContextOption("flash", "Flash: ${if (torchOn) "On" else "Off"}") {
                                val next = !torchOn
                                vm.setFlashlight(next)
                                com.example.nativeos.NokiaNativeBridge.cameraSetFlash(next)
                            })
                            add(ContextOption("grid", "Grid: ${if (settings.cameraGridEnabled) "On" else "Off"}") { vm.toggleCameraGrid() })
                            add(ContextOption("video", "Switch to Video") { vm.replaceTopScreen(S40Screen.VideoRecorder) })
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
                            add(ContextOption("rec", if (media.videoRecording) "Stop recording" else "Record video") { requestCameraAndCapture(true) })
                            if (!hasCameraPermission && hasHardwareCamera) {
                                add(ContextOption("perm", "Allow camera permission") {
                                    pendingCameraAction = null
                                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                })
                            }
                            add(ContextOption("lens", if (media.cameraFrontLens) "Camera: Front" else "Camera: Back") {
                                vm.toggleCameraLens()
                            })
                            add(ContextOption("flash", "Flash: ${if (torchOn) "On" else "Off"}") {
                                val next = !torchOn
                                vm.setFlashlight(next)
                                com.example.nativeos.NokiaNativeBridge.cameraSetFlash(next)
                            })
                            add(ContextOption("cam", "Switch to Camera") { vm.replaceTopScreen(S40Screen.CameraApp) })
                            add(ContextOption("night", "Night mode: ${if (media.cameraNightMode) "On" else "Off"}") { vm.toggleCameraNightMode() })
                            add(ContextOption("gal", "Go to Videos") { vm.navigateTo(S40Screen.GalleryFolder("Videos")) })
                        }
                    )
                } else {
                    requestCameraAndCapture(true)
                }
            }
            is S40Screen.VideoPlayer -> {
                val curFile = files.find { it.id == s.fileId }
                val vidList = files.filter { FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) }
                val vidIdx = vidList.indexOfFirst { it.id == s.fileId }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("pp", if (media.videoPlaying) "Pause" else "Play") {
                                videoPlayPauseTrigger += 1
                            })
                            add(ContextOption("restart", "Restart") { videoRestartTrigger += 1 })
                            add(ContextOption("fwd", "Seek +10s") {
                                com.example.nativeos.NokiaNativeBridge.videoSeekBy(10_000L)
                                videoSeekDeltaMs = 10_000
                                videoSeekSeq += 1
                            })
                            add(ContextOption("back", "Seek -10s") {
                                com.example.nativeos.NokiaNativeBridge.videoSeekBy(-10_000L)
                                videoSeekDeltaMs = -10_000
                                videoSeekSeq += 1
                            })
                            add(ContextOption("mute", if (media.videoMuted) "Unmute" else "Mute") {
                                vm.toggleVideoMute()
                            })
                            if (vidIdx >= 0 && vidList.size > 1) {
                                add(ContextOption("next_v", "Next video") {
                                    val next = vidList[(vidIdx + 1) % vidList.size]
                                    vm.replaceTopScreen(S40Screen.VideoPlayer(next.id))
                                })
                                add(ContextOption("prev_v", "Previous video") {
                                    val prev = vidList[(vidIdx - 1 + vidList.size) % vidList.size]
                                    vm.replaceTopScreen(S40Screen.VideoPlayer(prev.id))
                                })
                            }
                            if (curFile != null) {
                                add(ContextOption("share", "Share") { vm.shareFile(curFile) })
                                add(ContextOption("det", "Details") {
                                    vm.showDialog(
                                        S40Dialog(
                                            curFile.name,
                                            "Folder: ${FileStorageEngine.folderDisplayName(curFile.folder)}\nSize: ${FileStorageEngine.formatSize(curFile.sizeKb)}\nDuration: ${S40ViewModel.formatDuration(media.videoDurationMs / 1000)}\nType: ${curFile.mimeType}"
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
                val audioList = files.filter { FileStorageEngine.isAudioFile(it.name, it.mimeType, it.folder) }
                val activeAudio = audioList.firstOrNull { it.id == media.activeMusicFileId }
                    ?: audioList.getOrNull(media.trackIdx.coerceIn(0, (audioList.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("play", if (media.isPlaying) "Pause" else "Play") { vm.toggleMusicPlay() })
                            if (media.isPlaying || media.musicPaused) {
                                add(ContextOption("stop", "Stop") { vm.stopMusic() })
                                add(ContextOption("sf", "Seek +10s") { vm.seekMusicBy(+10_000) })
                                add(ContextOption("sb", "Seek -10s") { vm.seekMusicBy(-10_000) })
                            }
                            add(ContextOption("next", "Next track") { vm.nextMusicTrack(+1) })
                            add(ContextOption("prev", "Previous track") { vm.nextMusicTrack(-1) })
                            add(ContextOption("rpt", "Repeat: ${if (media.repeatOn) "ON" else "OFF"}") { vm.toggleRepeat() })
                            add(ContextOption("shf", "Shuffle: ${if (media.shuffleOn) "ON" else "OFF"}") { vm.toggleShuffle() })
                            add(ContextOption("files", "Music folder") { vm.navigateTo(S40Screen.FileManagerFolder("Music")) })
                            if (activeAudio != null) {
                                add(ContextOption("share", "Share") { vm.shareFile(activeAudio) })
                                add(ContextOption("del", "Delete track") {
                                    vm.showDialog(
                                        S40Dialog("Delete audio", "Delete ${activeAudio.name}?", isConfirm = true, onConfirm = {
                                            vm.deleteFile(activeAudio)
                                        })
                                    )
                                })
                            }
                        }
                    )
                } else {
                    vm.toggleMusicPlay()
                }
            }
            is S40Screen.FmRadio -> {
                if (isLeftSoft) {
                    val curStation = vm.currentRadioStation()
                    val isPreset = curStation != null && media.radioPresets.any { it.streamUrl.equals(curStation.streamUrl, ignoreCase = true) }
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("play", if (media.fmPlaying || media.fmBuffering) "Stop" else "Play") { vm.toggleFmRadio() })
                            add(ContextOption("next", "Next station") { vm.stepRadioStation(+1) })
                            add(ContextOption("prev", "Prev station") { vm.stepRadioStation(-1) })
                            add(ContextOption("in", "India stations") { vm.loadLiveRadioStations("IN", "") })
                            add(ContextOption("world", "World top stations") { vm.loadLiveRadioStations("", "") })
                            add(ContextOption("refresh", "Refresh stations") { vm.refreshRadioStations() })
                            if (curStation != null) {
                                add(ContextOption("save", if (isPreset) "Remove preset" else "Save preset") { vm.toggleRadioPreset() })
                            }
                            add(ContextOption("spk", if (media.fmLoudspeaker) "Headset audio" else "Loudspeaker") { vm.toggleFmLoudspeaker() })
                        }
                    )
                } else {
                    vm.toggleFmRadio()
                }
            }
            is S40Screen.VoiceRecorder -> {
                if (isLeftSoft) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("rec", if (media.recordingVoice) "Stop & save" else "Record clip") { vm.toggleVoiceRecord() },
                            ContextOption("recs", "Recordings folder") { vm.navigateTo(S40Screen.FileManagerFolder("Recordings")) }
                        )
                    )
                } else {
                    vm.toggleVoiceRecord()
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
                        val hasAtt = msg.attachmentName.isNotBlank() || msg.attachmentPath.isNotBlank()
                        val isAudio = msg.type == "AUDIO" || msg.attachmentMime.startsWith("audio/")
                        vm.setContextMenu(
                            buildList {
                                add(ContextOption("reply", "Reply") { vm.replyToMessage(msg, asMms = false) })
                                add(ContextOption("reply_mms", "Reply via MMS") { vm.replyToMessage(msg, asMms = true) })
                                add(ContextOption("fwd", "Forward") { vm.forwardMessage(msg) })
                                if (msg.folder == "OUTBOX") {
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
                                    val attLine = if (hasAtt) "\nAttachment: ${msg.attachmentName} (${msg.attachmentSizeKb} KB)" else ""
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
                    val openSubjectDialog: () -> Unit = {
                        vm.showDialog(
                            S40Dialog(
                                title = if (effectiveType == "EMAIL") "Mail subject" else "MMS subject",
                                message = "Enter message subject:",
                                isInput = true,
                                inputLabel = "Subject",
                                inputInitial = composeSubj,
                                onConfirmText = { vm.setComposeSubject(it) }
                            )
                        )
                    }
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("send", "Send") { vm.sendComposedMessage(s) })
                            add(ContextOption("rcpt", "Add recipient") { vm.navigateTo(S40Screen.MessageSendTo(effectiveType)) })
                            add(ContextOption("subj", if (composeSubj.isBlank()) (if (effectiveType == "EMAIL") "Add subject" else "Add subject (MMS)") else "Edit subject", openSubjectDialog))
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
                            add(ContextOption("att", "Attach any file") {
                                launchPicker(S40PickKind.ALL) { imported ->
                                    vm.attachFileItemToCompose(imported)
                                }
                            })
                            if (composeAttachment != null) {
                                add(ContextOption("rm_att", "Remove attachment") {
                                    vm.removeComposeAttachment()
                                })
                            }
                            add(ContextOption("tpl", "Insert template") { vm.navigateTo(S40Screen.MessageTemplates) })
                            add(ContextOption("draft", "Save to Drafts") { vm.saveMessageAsDraft(s.type) })
                            add(ContextOption("save", "Save to Saved items") { vm.saveMessageToSaved(s.type) })
                            add(ContextOption("info", "Message info") {
                                val seg = com.example.engine.SmsMmsUtils.calculateSmsSegments(textBuf, settings.smsCharacterSupport)
                                val mmsKb = com.example.engine.SmsMmsUtils.estimateMmsSizeKb(composeSubj, textBuf, composeAttachment?.sizeKb ?: 0)
                                val infoText = if (effectiveType in setOf("MMS", "AUDIO")) {
                                    "Type: $effectiveType\nSize: $mmsKb / ${com.example.engine.SmsMmsUtils.MMS_MAX_SIZE_KB} KB\nPacket data: ${if (settings.mobileDataEnabled) "On" else "Off"}"
                                } else {
                                    "Type: $effectiveType\nEncoding: ${if (seg.isUnicode) "Unicode (UCS-2)" else "GSM 7-bit"}\nParts: ${seg.parts} (${seg.totalChars} chars)\nSMSC: ${settings.smsCenter}"
                                }
                                vm.showDialog(S40Dialog("Message info", infoText))
                            })
                            addAll(vm.buildTextEditorContextOptions(allowShare = true))
                        }
                    )
                } else vm.sendComposedMessage(s)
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
                            inputLabel = if (isEmail) "E-mail" else "Number",
                            inputInitial = composeRec,
                            onConfirmText = { entered ->
                                vm.sendMessageToRecipient(s.type, entered, popTwice = true)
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
                            vm.sendMessageToRecipient(s.type, targetAddr, popTwice = true)
                        }
                    }
                }
            }
            is S40Screen.NoteEdit -> {
                val ex = notes.find { it.id == s.noteId }
                val saveCurrentNote = {
                    val bodyText = bodyEditorState.text
                    vm.saveNote(
                        (ex ?: com.example.data.NoteEntity(title = "Note", body = bodyText))
                            .copy(body = bodyText, updatedAt = System.currentTimeMillis())
                    )
                    vm.navigateBack()
                }
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            add(ContextOption("save", "Save") { saveCurrentNote() })
                            addAll(vm.buildTextEditorContextOptions(allowShare = true))
                            if (ex != null) {
                                add(ContextOption("del_note", "Delete note") {
                                    vm.deleteNote(ex)
                                    vm.navigateBack()
                                })
                            }
                        }
                    )
                } else {
                    saveCurrentNote()
                }
            }
            is S40Screen.GalleryHome -> {
                val mediaItems = files.filter {
                    it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" ||
                        FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) ||
                        it.mimeType.startsWith("image/")
                }
                val f = mediaItems.getOrNull(selectedIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0)))
                if (isLeftSoft) {
                    vm.setContextMenu(
                        buildList {
                            if (f != null) {
                                add(ContextOption("open", if (FileStorageEngine.isVideoFile(f.name, f.mimeType, f.folder)) "Play video" else "Open") {
                                    vm.openMediaFile(f)
                                })
                            }
                            val galleryImages = mediaItems.filter {
                                (it.folder == "Images" || it.folder == "Graphics" || it.mimeType.startsWith("image/")) &&
                                    it.resourceKey.isNotEmpty() && it.resourceKey != "camera_vga_black"
                            }
                            if (galleryImages.isNotEmpty()) {
                                add(ContextOption("slideshow", "Slideshow") { vm.openSlideshow(f?.id, galleryImages) })
                            }
                            add(ContextOption("cam", "Camera") { vm.navigateTo(S40Screen.CameraApp) })
                            add(ContextOption("files", "Open Files") { vm.navigateTo(S40Screen.FileManagerHome) })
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
                                            "Folder: ${f.folder}\nSize: ${FileStorageEngine.formatSize(f.sizeKb)}\n${f.contentText}"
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
                if (isLeftSoft) {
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
                            add(ContextOption("sort", "Sort: ${fileSortMode.label}") { vm.cycleFileSortMode() })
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
                if (isLeftSoft) {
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
                            add(ContextOption("sort", "Sort: ${fileSortMode.label}") { vm.cycleFileSortMode() })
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
                                        val imgs = files.filter {
                                            (it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/")) &&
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
                            EditorTool.TEXT -> openTextDialog()
                            EditorTool.COLOR -> vm.cycleEditTextColor()
                            EditorTool.POS -> vm.cycleEditTextPosition()
                            EditorTool.SAVE -> vm.saveEditedImageCopy(f)
                        }
                    }
                    if (isLeftSoft) {
                        val curEdit = vm.imageEditState.value
                        vm.setContextMenu(
                            buildList {
                                add(ContextOption("save", "Save edited copy") { vm.saveEditedImageCopy(f) })
                                add(ContextOption("save_wp", "Save & set wallpaper") { vm.saveEditedImageCopy(f, setAsWallpaper = true) })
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
                val targets = listOf(S40Screen.CameraApp, S40Screen.VideoRecorder, S40Screen.MusicPlayer, S40Screen.EqualizerSettings, S40Screen.FmRadio, S40Screen.VoiceRecorder)
                vm.navigateTo(targets[selectedIndex.coerceIn(0, targets.lastIndex)])
            }
            is S40Screen.OrganiserHome -> {
                val idx = selectedIndex.coerceIn(0, 4)
                if (idx == 4) {
                    vm.toggleFlashlight()
                } else {
                    val targets = listOf(S40Screen.ToDoList, S40Screen.NotesList, S40Screen.CountdownTimer, S40Screen.Stopwatch)
                    vm.navigateTo(targets[idx])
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
                                add(ContextOption("manage", "Permissions & info") { vm.navigateTo(S40Screen.AppPermissionDetail(app.id)) })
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
                val targets = listOf<() -> Unit>(
                    { vm.openBrowserAddressBar("") },
                    { vm.navigateTo(S40Screen.WebBrowserView(settings.browserHome)) },
                    { vm.navigateTo(S40Screen.BookmarksList("Bookmarks")) },
                    { vm.navigateTo(S40Screen.BookmarksList("History")) },
                    { vm.navigateTo(S40Screen.BrowserDownloads) },
                    { vm.navigateTo(S40Screen.BrowserTabs) },
                    { vm.navigateTo(S40Screen.BrowserSettings) },
                    { vm.clearBrowsingData() }
                )
                targets.getOrNull(selectedIndex.coerceIn(0, targets.lastIndex))?.invoke()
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
                                add(ContextOption("bms", "Bookmarks (3)") { vm.navigateTo(S40Screen.BookmarksList("Bookmarks")) })
                                add(ContextOption("hist", "History") { vm.navigateTo(S40Screen.BookmarksList("History")) })
                                add(ContextOption("dl", "Downloads (${browserDownloads.size})") { vm.navigateTo(S40Screen.BrowserDownloads) })
                                add(ContextOption("info", "Page info & TLS") { vm.navigateTo(S40Screen.BrowserPageInfo) })
                                add(ContextOption("zin", "Zoom + (#)") { vm.adjustBrowserZoom(+15) })
                                add(ContextOption("zout", "Zoom - (*)") { vm.adjustBrowserZoom(-15) })
                                add(ContextOption("clr", "Clear history & cookies") { vm.clearBrowsingData() })
                                add(ContextOption("sett", "Browser settings") { vm.navigateTo(S40Screen.BrowserSettings) })
                            }
                        )
                    }
                }
            }
            is S40Screen.BookmarksList -> {
                val list = bookmarks.filter { it.folder == s.folder }
                val b = list.getOrNull(selectedIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
                if (isLeftSoft && b != null) {
                    vm.setContextMenu(
                        listOf(
                            ContextOption("open", "Open page") { vm.navigateTo(S40Screen.WebBrowserView(b.url)) },
                            ContextOption("del", "Delete") { vm.deleteBookmark(b) }
                        )
                    )
                } else {
                    b?.let { vm.navigateTo(S40Screen.WebBrowserView(it.url)) }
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
                            add(ContextOption("info", "Memory policy") { vm.showToast(NokiaBrowserFacade.memoryPolicySummary()) })
                        }
                    )
                } else {
                    tab?.let { vm.switchBrowserTab(it.tabId) }
                }
            }
            is S40Screen.GoToShortcuts -> {
                val ids = listOf("create_sms", "contacts", "alarms", "calculator", "camera", "music", "radio", "notes", "bluetooth", "profiles", "browser", "flashlight")
                ids.getOrNull(selectedIndex.coerceIn(0, ids.lastIndex))?.let { vm.openShortcut(it) }
            }
            is S40Screen.ProfilesList -> {
                val all = S40ProfileId.entries
                val prof = all.getOrNull(selectedIndex.coerceIn(0, all.lastIndex))
                if (prof != null) {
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
                when (selectedIndex.coerceIn(0, 8)) {
                    0 -> vm.setSetting("browser_js", (!settings.browserJs).toString())
                    1 -> vm.setSetting("browser_images", (!settings.browserImages).toString())
                    2 -> vm.setSetting("browser_cookies", (!settings.browserCookiesEnabled).toString())
                    3 -> vm.setSetting("browser_low_ram", (!settings.browserLowRamMode).toString())
                    4 -> {
                        val steps = listOf(85, 100, 115, 130, 150)
                        val next = steps[(steps.indexOf(settings.browserZoomPercent) + 1) % steps.size]
                        vm.setSetting("browser_zoom", next.toString())
                    }
                    5 -> {
                        val steps = listOf(85, 100, 115, 130)
                        val next = steps[(steps.indexOf(settings.browserTextScalePercent) + 1) % steps.size]
                        vm.setSetting("browser_text_scale", next.toString())
                    }
                    6 -> {
                        val engines = listOf("Google", "DuckDuckGo", "Wikipedia")
                        val next = engines[(engines.indexOf(settings.browserSearchEngine) + 1) % engines.size]
                        vm.setSetting("browser_search_engine", next)
                    }
                    7 -> vm.showDialog(S40Dialog("Home page", "Default HTTPS URL:", isInput = true, inputType = com.example.engine.NokiaInputType.URL, inputLabel = "URL", inputInitial = settings.browserHome, onConfirmText = {
                        vm.setSetting("browser_home", com.example.engine.BrowserEnvironment.normalizeHttpsUrl(it, settings.configTlsRequired))
                    }))
                    8 -> vm.showToast(NokiaBrowserFacade.engineDiagnosticSummary(context))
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
                val perm = if (perms.isNotEmpty()) perms.getOrNull(selectedIndex.coerceIn(0, perms.lastIndex)) else null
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
                                add(ContextOption("uninstall", "Uninstall") {
                                    vm.showDialog(S40Dialog("Uninstall", "Uninstall ${app.name}?", isConfirm = true, onConfirm = {
                                        vm.uninstallApp(app)
                                        vm.navigateBack()
                                    }))
                                })
                            }
                        }
                    )
                } else if (perm != null) {
                    vm.cycleAppPermission(s.appId, app?.name ?: s.appId, perm)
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
                        val secs = listOf(15, 30, 60, 120)
                        val next = secs[(secs.indexOf(settings.backlightTimeoutSec).coerceAtLeast(0) + 1) % secs.size]
                        vm.setSetting("backlight_timeout_sec", next.toString())
                    }
                    9 -> {
                        val savers = listOf("Digital clock", "Analogue clock", "None")
                        vm.setSetting("screen_saver", savers[(savers.indexOf(settings.screenSaver).coerceAtLeast(0) + 1) % savers.size])
                    }
                    10 -> vm.setSetting("power_saver", (!settings.powerSaver).toString())
                    11 -> vm.setSetting("sleep_mode", (!settings.sleepMode).toString())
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
                    14 -> vm.navigateTo(S40Screen.J2meRunner("native_sdk_preview"))
                }
            }
            is S40Screen.DateTimeSettings -> {
                when (selectedIndex.coerceIn(0, 4)) {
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
                }
            }
            is S40Screen.ShortcutsSettings -> {
                val openPicker: (String, String, List<String>) -> Unit = { settingKey, currentId, choices ->
                    vm.setContextMenu(
                        choices.map { id ->
                            val mark = if (id == currentId) "✓ " else ""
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
                when (selectedIndex.coerceIn(0, 2)) {
                    0 -> vm.toggleBluetooth()
                    1 -> vm.toggleBluetoothVisibility()
                    2 -> vm.showDialog(S40Dialog("Device label", "Local Bluetooth label:", isInput = true, inputLabel = "Name", inputInitial = settings.bluetoothName, onConfirmText = {
                        vm.setSetting("bluetooth_name", it.ifBlank { settings.modelProfile.displayName })
                    }))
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
                when (selectedIndex.coerceIn(0, 8)) {
                    0 -> {
                        val cfgs = listOf("Nokia Personal", "Carrier Default", "Custom Profile")
                        vm.setSetting("config_default_name", cfgs[(cfgs.indexOf(settings.configDefaultName).coerceAtLeast(0) + 1) % cfgs.size])
                    }
                    1 -> vm.showDialog(S40Dialog("Access point", "Packet data APN:", isInput = true, inputLabel = "APN", inputInitial = settings.configApn, onConfirmText = { raw ->
                        val cleaned = raw.trim()
                        if (com.example.nativeos.NokiaNativeBridge.settingsIsValidApn(cleaned)) {
                            vm.setSetting("config_apn", cleaned)
                        } else {
                            vm.showToast("Invalid APN name")
                        }
                    }))
                    2 -> vm.showDialog(S40Dialog("Proxy server", "Optional host or IP:", isInput = true, inputLabel = "Host", inputInitial = settings.configProxy, onConfirmText = { raw ->
                        vm.setSetting("config_proxy", raw.trim())
                    }))
                    3 -> vm.showDialog(S40Dialog("Proxy port", "0 to disable (1-65535):", isInput = true, isNumeric = true, inputLabel = "Port", inputInitial = settings.configProxyPort.toString(), onConfirmText = { raw ->
                        val parsed = raw.trim().toIntOrNull()
                        if (parsed != null && com.example.nativeos.NokiaNativeBridge.settingsIsValidProxyPort(parsed)) {
                            vm.setSetting("config_proxy_port", parsed.toString())
                        } else {
                            vm.showToast("Port must be 0–65535")
                        }
                    }))
                    4 -> vm.showDialog(S40Dialog("APN username", "Optional username:", isInput = true, inputLabel = "Username", inputInitial = settings.configApnUser, onConfirmText = { raw ->
                        vm.setSetting("config_apn_user", raw.trim())
                    }))
                    5 -> {
                        val auths = listOf("None", "PAP", "CHAP")
                        vm.setSetting("config_apn_auth", auths[(auths.indexOf(settings.configApnAuth).coerceAtLeast(0) + 1) % auths.size])
                    }
                    6 -> {
                        val engines = listOf("Chromium WebView", "Nokia Proxy", "Lite Data")
                        vm.setSetting("config_preferred_browser", engines[(engines.indexOf(settings.configPreferredBrowser).coerceAtLeast(0) + 1) % engines.size])
                    }
                    7 -> vm.setSetting("config_tls_required", (!settings.configTlsRequired).toString())
                    8 -> {
                        val nextActive = !settings.configActive
                        vm.setSetting("config_active", nextActive.toString())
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
                when (selectedIndex.coerceIn(0, 5)) {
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
                    0 -> vm.setSetting("boot_style", nextBootStyle(settings.bootStyle).id)
                    1 -> vm.setSetting("fast_boot", (!settings.fastBootEnabled).toString())
                    2 -> vm.setSetting("crash_recovery", (!settings.crashRecoveryEnabled).toString())
                    3 -> vm.setSetting("boot_sound", (!settings.bootSoundEnabled).toString())
                    4 -> vm.setSetting("boot_skip", (!settings.bootSkipAllowed).toString())
                    5 -> vm.startBootSequence(forceRecovery = true)
                    6 -> vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = false)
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
                    0 -> vm.navigateTo(S40Screen.FileManagerHome)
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
                                    vm.saveAlarm(AlarmEntity(label = "Alarm", timeHm = clean.padStart(5, '0'), isEnabled = true))
                                } else {
                                    vm.showToast("Use valid time")
                                }
                            }
                        )
                    )
                }
                if (isLeftSoft) {
                    if (visibleAlarms.isNotEmpty()) {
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
                                add(ContextOption("tone", "Tone: ${selectedAlarm.ringtone}") {
                                    vm.navigateTo(S40Screen.TonePicker("alarm", selectedAlarm.id.toString()))
                                })
                                add(ContextOption("test", "Test ring") {
                                    vm.soundEngine.playRingtone(selectedAlarm.ringtone, settings.effectiveRingVolume.coerceAtLeast(3), loop = false, vibrateOn = true)
                                    vm.showToast("Alarm preview (${com.example.viewmodel.S40ViewModel.formatTimeForDisplay(selectedAlarm.timeHm, settings.time24h)})")
                                })
                                add(ContextOption("del", "Delete alarm") { vm.deleteAlarm(selectedAlarm) })
                            }
                            if (settings.modelProfile.supportsMultipleAlarms || visibleAlarms.isEmpty()) {
                                add(ContextOption("new", "New alarm", openNewAlarm))
                            }
                        }
                    )
                    }
                } else if (selectedAlarm != null) {
                    vm.saveAlarm(selectedAlarm.copy(isEnabled = !selectedAlarm.isEnabled))
                } else {
                    openNewAlarm()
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
                    vm.setContextMenu(
                        buildList {
                            if (selectedNote != null) {
                                add(ContextOption("open", "Open") { vm.navigateTo(S40Screen.NoteEdit(selectedNote.id)) })
                            }
                            add(ContextOption("new", "New note") { vm.navigateTo(S40Screen.NoteEdit()) })
                            if (selectedNote != null) {
                                add(ContextOption("del", "Delete note") { vm.deleteNote(selectedNote) })
                            }
                        }
                    )
                } else if (selectedNote != null) {
                    vm.navigateTo(S40Screen.NoteEdit(selectedNote.id))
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
            is S40Screen.BrowserPageInfo -> {
                vm.navigateBack()
            }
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
        val isFullScreenGame = screen is S40Screen.J2meRunner && inCall == null
        val hasBottomSheetOverlay = symbolPicker != null || simPicker != null || contextMenu.isNotEmpty() || dialog != null || pendingPerm != null || usbPromptVisible || shareSheetRequest != null || installOverlay != null
        val showSoftkeyBar = (bootState == S40BootState.STANDBY && (!isFullScreenGame || hasBottomSheetOverlay)) ||
            ((bootState == S40BootState.RECOVERY || bootState == S40BootState.CRASH_RECOVERY) && hasBottomSheetOverlay)

        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (bootState) {
                    S40BootState.OFF -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF050608))
                                .clickable { vm.startBootSequence() }
                        )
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
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (!isFullScreenGame) {
                                S40StatusBar(
                            settings = settings,
                            nowMillis = nowMillis,
                            unreadCount = unreadCount,
                            hasActiveAlarm = hasAlarm,
                            keyguardLocked = keyguardLocked,
                            torchOn = torchOn,
                            transparentOnStandby = isStandby,
                            simStatus = simInfo.status,
                            radioState = radioState,
                            usbConnected = usbState.isConnected,
                            modifier = Modifier.zIndex(2f)
                        )
                    }

                    val hideHeader = inCall != null ||
                        isStandby ||
                        screen is S40Screen.MainMenu ||
                        screen is S40Screen.J2meRunner ||
                        screen is S40Screen.WebBrowserView ||
                        screen is S40Screen.CameraApp ||
                        screen is S40Screen.VideoRecorder ||
                        screen is S40Screen.GalleryHome ||
                        (screen is S40Screen.FileDetail && files.find { it.id == (screen as S40Screen.FileDetail).fileId }?.let {
                            it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/")
                        } == true)

                    if (!hideHeader) {
                        val headerTitle = when (val s = screen) {
                            is S40Screen.SimServices -> vm.currentStkMenu().first
                            is S40Screen.FileManagerFolder -> {
                                val norm = FileStorageEngine.sanitizeFolderPath(s.folder)
                                if (norm.isEmpty()) {
                                    if (s.storage == "MemoryCard") "SD card" else "Phone memory"
                                } else {
                                    val base = FileStorageEngine.folderDisplayName(norm)
                                    if (s.storage == "MemoryCard") "$base (SD)" else base
                                }
                            }
                            is S40Screen.AppPermissionDetail -> j2meApps.find { it.id == s.appId }?.name ?: s.title
                            else -> screen.title
                        }
                        S40HeaderBar(
                            title = headerTitle,
                            theme = settings.theme,
                            rightBadge = when {
                                screen is S40Screen.ContactEdit && contactEditDraft.focusedField == 1 -> "123"
                                screen is S40Screen.MessageCompose ||
                                    screen is S40Screen.NoteEdit ||
                                    screen is S40Screen.InstantMessaging ||
                                    screen is S40Screen.ContactsList ||
                                    screen is S40Screen.ContactEdit -> com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang)
                                else -> ""
                            },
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
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "s40_screen_transition"
                        ) { cur ->
                            when (cur) {
                                is S40Screen.Standby -> StandbyScreen(
                                    settings = settings,
                                    nowMillis = nowMillis,
                                    events = events,
                                    isMusicPlaying = media.isPlaying,
                                    playingTrackName = media.currentTrackName,
                                    isFmPlaying = media.fmPlaying,
                                    fmStationName = vm.currentRadioStation()?.name.orEmpty(),
                                    unreadCount = unreadCount,
                                    focusedShortcutIdx = standbyFocusIdx,
                                    simInfo = simInfo,
                                    onOpenShortcut = { vm.openShortcut(it) },
                                    onOpenMainMenu = { vm.navigateTo(S40Screen.MainMenu) },
                                    onOpenInbox = { vm.navigateTo(S40Screen.MessageFolder("INBOX")) }
                                )
                                is S40Screen.MainMenu -> MainMenuScreen(
                                    settings = settings,
                                    strings = strings,
                                    selectedIndex = selectedIndex,
                                    showSimServices = showSimServices,
                                    onSelectIndex = { vm.setSelectedIndex(it) },
                                    onOpenItem = { dest ->
                                        val resolved = if (dest is S40Screen.WebHome) S40Screen.WebBrowserView(settings.browserHome) else dest
                                        vm.navigateTo(resolved)
                                    }
                                )
                                is S40Screen.GoToShortcuts -> GoToShortcutsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenShortcut = { vm.openShortcut(it) }
                                )
                                is S40Screen.Dialer -> DialerScreen(
                                    dialBuffer = dialBuffer,
                                    settings = settings,
                                    matchedContactName = contacts.find {
                                        dialBuffer.isNotBlank() && it.phone.replace(" ", "") == dialBuffer.replace(" ", "")
                                    }?.name,
                                    onCall = { if (dialBuffer.isNotEmpty()) vm.placeCall(dialBuffer) },
                                    onClear = { vm.onKeyPress(S40Key.SOFT_RIGHT) }
                                )
                                is S40Screen.MessagingHome -> MessagingHomeScreen(
                                    settings = settings,
                                    messages = messages,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onNavigate = { vm.navigateTo(it) }
                                )
                                is S40Screen.MailHome -> MailHomeScreen(
                                    settings = settings,
                                    messages = messages,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onActivateItem = { activateMailItem(it) }
                                )
                                is S40Screen.EmailSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Sender email", settings.smtpSenderEmail.ifBlank { "Not set" }) { editSmtpField(0) },
                                        Triple("Sender name", settings.smtpSenderName.ifBlank { "Optional" }) { editSmtpField(1) },
                                        Triple("SMTP server", settings.smtpHost.ifBlank { "Not set" }) { editSmtpField(2) },
                                        Triple("Port", settings.smtpPort.toString()) { editSmtpField(3) },
                                        Triple("Security", settings.smtpSecurity) { editSmtpField(4) },
                                        Triple("Username", settings.smtpUsername.ifBlank { "Use sender email" }) { editSmtpField(5) },
                                        Triple("Password", if (settings.smtpPassword.isEmpty()) "Not set" else "••••••") { editSmtpField(6) },
                                        Triple("Test SMTP", if (com.example.engine.SmtpConfig.fromSettings(settings).isValid()) "Ready" else "Incomplete") { editSmtpField(7) }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.MessageFolder -> MessageFolderScreen(
                                    folder = cur.folder,
                                    messages = messages,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    filterType = cur.filterType,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpen = { vm.openMessageFromFolder(it) }
                                )
                                is S40Screen.MessageRead -> MessageReadScreen(
                                    message = messages.find { it.id == cur.messageId },
                                    settings = settings,
                                    onReply = { vm.replyToMessage(it, asMms = it.type == "MMS") },
                                    onDelete = { vm.deleteMessage(it); vm.navigateBack() }
                                )
                                is S40Screen.MessageCompose -> MessageComposeScreen(
                                    type = cur.type,
                                    recipient = composeRec,
                                    body = textBuf,
                                    inputMode = inputMode,
                                    t9Digits = t9Digits,
                                    t9Candidates = t9Cands,
                                    t9Idx = t9Idx,
                                    settings = settings,
                                    recipientFocused = composeFocusRec,
                                    onRecipientChange = { vm.setComposeRecipient(it) },
                                    onBodyChange = { vm.setTextBuffer(it) },
                                    onPickT9 = { chosen ->
                                        vm.setTextBuffer(textBuf + chosen + " ")
                                        vm.commitT9Word()
                                    },
                                    onSend = { vm.sendComposedMessage(cur) },
                                    onSaveDraft = { vm.saveMessageAsDraft(cur.type) },
                                    recipientEditorState = recipientEditorState,
                                    bodyEditorState = bodyEditorState,
                                    subject = composeSubj,
                                    attachment = composeAttachment,
                                    onEditSubject = {
                                        val isEmailType = vm.effectiveComposeType(cur.type) == "EMAIL"
                                        vm.showDialog(
                                            S40Dialog(
                                                title = if (isEmailType) "Mail subject" else "MMS subject",
                                                message = "Enter message subject:",
                                                isInput = true,
                                                inputLabel = "Subject",
                                                inputInitial = composeSubj,
                                                onConfirmText = { vm.setComposeSubject(it) }
                                            )
                                        )
                                    },
                                    onRemoveAttachment = { vm.removeComposeAttachment() }
                                )
                                is S40Screen.MessageSendTo -> com.example.ui.screens.MessageSendToScreen(
                                    contacts = contacts,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    type = cur.type
                                )
                                is S40Screen.MessageTemplates -> MessageTemplatesScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onUseTemplate = { tpl -> vm.useMessageTemplate(tpl) }
                                )
                                is S40Screen.ServiceCommands -> ServiceCommandsScreen(
                                    settings = settings,
                                    currentCode = ussdCode
                                )
                                is S40Screen.InstantMessaging -> InstantMessagingScreen(
                                    settings = settings,
                                    messages = messages,
                                    draftText = textBuf,
                                    inputModeBadge = com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang)
                                )
                                is S40Screen.VoiceMailbox -> InfoDocumentScreen(
                                    lines = listOf("Mailbox number" to "121", "Status" to "0 new voice messages", "Hint" to "Long-press 1 from Standby to dial"),
                                    settings = settings
                                )
                                is S40Screen.MessageSettings -> MessageSettingsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onToggleReports = { vm.setSetting("sms_delivery_reports", (!settings.smsDeliveryReports).toString()) },
                                    onTogglePredictive = { vm.setSetting("predictive_text", (!settings.predictiveText).toString()) },
                                    onEditCenter = {
                                        vm.showDialog(S40Dialog("SMS centre", "Enter service centre:", isInput = true, isNumeric = true, inputType = com.example.engine.NokiaInputType.PHONE, inputLabel = "SMSC", inputInitial = settings.smsCenter, onConfirmText = {
                                            vm.setSetting("sms_center", it)
                                        }))
                                    },
                                    onToggleCharSupport = {
                                        val next = if (settings.smsCharacterSupport == "Reduced") "Full" else "Reduced"
                                        vm.setSetting("sms_character_support", next)
                                    },
                                    onCycleMmsRetrieval = {
                                        val modes = listOf("Always automatic", "Home network only", "Manual")
                                        val next = modes[(modes.indexOf(settings.mmsRetrievalMode).coerceAtLeast(0) + 1) % modes.size]
                                        vm.setSetting("mms_retrieval_mode", next)
                                    },
                                    onToggleMmsReports = {
                                        vm.setSetting("mms_delivery_reports", (!settings.mmsDeliveryReports).toString())
                                    }
                                )
                                is S40Screen.ContactsList -> ContactsListScreen(
                                    contacts = contacts,
                                    searchQuery = contactSearch,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.ContactDetail -> ContactDetailScreen(
                                    contact = contacts.find { it.id == cur.contactId },
                                    settings = settings
                                )
                                is S40Screen.ContactEdit -> ContactEditScreen(
                                    draft = contactEditDraft,
                                    inputModeBadge = com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang),
                                    settings = settings
                                )
                                is S40Screen.ContactGroups -> SimpleSettingsListScreen(
                                    rows = listOf("Family", "Friends", "Work").map { grp ->
                                        Triple(grp, "${contacts.count { it.groupName == grp }} members") {
                                            vm.showToast("$grp alert: ${settings.ringtone}")
                                        }
                                    },
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.SpeedDial -> SimpleSettingsListScreen(
                                    rows = (1..9).map { key ->
                                        val assigned = contacts.find { it.speedDialKey == key }
                                        Triple("Key $key", assigned?.name ?: "(empty)") {
                                            val fallback = contacts.getOrNull(key % contacts.size.coerceAtLeast(1))
                                            if (fallback != null && key > 1) vm.assignSpeedDial(key, fallback)
                                            else vm.showToast("Key 1 is Voicemail")
                                        }
                                    },
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.BusinessCard -> InfoDocumentScreen(
                                    lines = listOf("Owner" to "Nokia User", "Handset" to settings.modelProfile.displayName, "Platform" to settings.modelProfile.edition, "Bluetooth" to settings.bluetoothName),
                                    settings = settings
                                )
                                is S40Screen.ContactMemory -> InfoDocumentScreen(
                                    lines = listOf("Phone contacts" to "${contacts.size} saved", "Storage" to "Local device database"),
                                    settings = settings
                                )
                                is S40Screen.CallRegisterHome -> CallRegisterHomeScreen(
                                    settings = settings,
                                    callLogs = callLogs,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.CallLogList -> CallLogListScreen(
                                    filter = cur.filter,
                                    callLogs = callLogs,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.CallTimers -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Last call", S40ViewModel.formatDuration(settings.lastCallDurationSec)) {},
                                        Triple("All dialled", S40ViewModel.formatDuration(settings.totalDialledSec)) {},
                                        Triple("All received", S40ViewModel.formatDuration(settings.totalReceivedSec)) {},
                                        Triple("Reset timers", "OK") { vm.resetCallTimers() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.DataCounters -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Packet data sent/recv", "${settings.packetDataKb} KB") {},
                                        Triple("Reset counter", "OK") { vm.resetPacketData() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.MessageLog -> InfoDocumentScreen(
                                    lines = listOf(
                                        "SMS sent" to "${messages.count { it.folder == "SENT" && it.type == "SMS" }}",
                                        "MMS / Audio sent" to "${messages.count { it.folder == "SENT" && (it.type == "MMS" || it.type == "AUDIO") }}",
                                        "Inbox" to "${messages.count { it.folder == "INBOX" }}",
                                        "Outbox queued" to "${messages.count { it.folder == "OUTBOX" }}",
                                        "Drafts" to "${messages.count { it.folder == "DRAFTS" }}",
                                        "Emails" to "${messages.count { it.folder == "EMAIL" }}"
                                    ),
                                    settings = settings
                                )
                                is S40Screen.PositioningLog -> InfoDocumentScreen(
                                    lines = listOf(
                                        "Positioning" to if (settings.flightMode) "Off (Flight mode)" else if (settings.locationEnabled) "On" else "Off",
                                        "Mode" to settings.locationMode,
                                        "Server" to settings.locationServer,
                                        "App access" to "Managed via App permissions"
                                    ),
                                    settings = settings
                                )
                                is S40Screen.SettingsHome -> SettingsHomeScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onNavigate = { vm.navigateTo(it) },
                                    onRestoreFactory = { vm.navigateTo(S40Screen.RestoreFactory) }
                                )
                                is S40Screen.ProfilesList -> ProfilesListScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onActivateProfile = {
                                        vm.setSetting("active_profile", it.id)
                                        vm.showToast("${it.displayName} activated")
                                    },
                                    onPreviewTone = {
                                        vm.soundEngine.playRingtone(settings.effectiveRingtone, settings.effectiveRingVolume.coerceAtLeast(2), loop = false, vibrateOn = settings.effectiveVibrate)
                                    }
                                )
                                is S40Screen.ProfileEdit -> {
                                    val prof = S40ProfileId.fromId(cur.profileId)
                                    val cfg = profileDraft?.takeIf { it.first == prof }?.second ?: settings.profileConfig(prof)
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Ringing tone", cfg.ringtone) {
                                                vm.navigateTo(S40Screen.TonePicker("profile_ringtone", prof.id))
                                            },
                                            Triple("Ringing type", cfg.ringingType) {
                                                val types = com.example.engine.ProfileConfig.RINGING_TYPES
                                                val next = types[(types.indexOf(cfg.ringingType).coerceAtLeast(0) + 1) % types.size]
                                                vm.updateProfileDraft(prof) { it.copy(ringingType = next) }
                                            },
                                            Triple("Ringing volume", if (cfg.ringVolume == 0) "Off" else "${cfg.ringVolume}/5") {
                                                val nextVol = (cfg.ringVolume + 1) % 6
                                                vm.updateProfileDraft(prof) { it.copy(ringVolume = nextVol) }
                                                if (nextVol > 0) vm.soundEngine.playRingtone(cfg.ringtone, nextVol)
                                                else vm.soundEngine.stopMelody()
                                            },
                                            Triple("Vibrating alert", if (cfg.vibratingAlert) "On" else "Off") {
                                                vm.updateProfileDraft(prof) { it.copy(vibratingAlert = !it.vibratingAlert) }
                                            },
                                            Triple("Message alert tone", cfg.messageTone) {
                                                vm.navigateTo(S40Screen.TonePicker("profile_message", prof.id))
                                            },
                                            Triple("Keypad tones", if (cfg.keypadToneLevel == 0) "Off" else "Level ${cfg.keypadToneLevel}") {
                                                vm.updateProfileDraft(prof) { it.copy(keypadToneLevel = (it.keypadToneLevel + 1) % 4) }
                                            },
                                            Triple("Warning tones", if (cfg.warningTones) "On" else "Off") {
                                                vm.updateProfileDraft(prof) { it.copy(warningTones = !it.warningTones) }
                                            }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.TonesSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Ringtone", settings.effectiveRingtone) {
                                            vm.navigateTo(S40Screen.TonePicker("ringtone"))
                                        },
                                        Triple("Ring volume", "${settings.effectiveRingVolume}/5") {
                                            vm.setSetting("ring_volume", ((settings.effectiveRingVolume + 1) % 6).toString())
                                        },
                                        Triple("Ringing type", settings.effectiveRingingType) {
                                            val types = com.example.engine.ProfileConfig.RINGING_TYPES
                                            vm.setSetting("ringing_type", types[(types.indexOf(settings.effectiveRingingType).coerceAtLeast(0) + 1) % types.size])
                                        },
                                        Triple("Vibrating alert", if (settings.effectiveVibrate) "On" else "Off") {
                                            vm.setSetting("vibrating_alert", (!settings.effectiveVibrate).toString())
                                        },
                                        Triple("Message alert tone", settings.effectiveMessageTone) {
                                            vm.navigateTo(S40Screen.TonePicker("message"))
                                        },
                                        Triple("Keypad tones", if (settings.effectiveKeypadTone == 0) "Off" else "Level ${settings.effectiveKeypadTone}") {
                                            vm.setSetting("keypad_tone_level", ((settings.effectiveKeypadTone + 1) % 4).toString())
                                        },
                                        Triple("Warning tones", if (settings.effectiveWarningTones) "On" else "Off") {
                                            vm.setSetting("warning_tones", (!settings.effectiveWarningTones).toString())
                                        },
                                        Triple("Key vibration", if (settings.hapticFeedback) "On" else "Off") {
                                            vm.setSetting("haptic_feedback", (!settings.hapticFeedback).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.TonePicker -> {
                                    val tones = when (cur.kind) {
                                        "message", "profile_message" -> com.example.engine.ProfileConfig.MESSAGE_TONES
                                        else -> com.example.engine.SoundEngine.RINGTONE_NAMES
                                    }
                                    val currentTone = when (cur.kind) {
                                        "message" -> settings.effectiveMessageTone
                                        "profile_message" -> {
                                            val prof = S40ProfileId.fromId(cur.targetId)
                                            (profileDraft?.takeIf { it.first == prof }?.second ?: settings.profileConfig(prof)).messageTone
                                        }
                                        "profile_ringtone" -> {
                                            val prof = S40ProfileId.fromId(cur.targetId)
                                            (profileDraft?.takeIf { it.first == prof }?.second ?: settings.profileConfig(prof)).ringtone
                                        }
                                        "alarm" -> {
                                            val alarmId = cur.targetId.toLongOrNull()
                                            alarms.find { it.id == alarmId }?.ringtone ?: "Nokia Tune"
                                        }
                                        else -> settings.effectiveRingtone
                                    }
                                    val previewVol = when (cur.kind) {
                                        "profile_ringtone" -> {
                                            val prof = S40ProfileId.fromId(cur.targetId)
                                            (profileDraft?.takeIf { it.first == prof }?.second ?: settings.profileConfig(prof)).ringVolume.coerceAtLeast(2)
                                        }
                                        "alarm" -> settings.effectiveRingVolume.coerceAtLeast(3)
                                        else -> settings.effectiveRingVolume.coerceAtLeast(2)
                                    }
                                    TonePickerScreen(
                                        tones = tones,
                                        currentTone = currentTone,
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) },
                                        onPreview = { tone ->
                                            when (cur.kind) {
                                                "message", "profile_message" -> {
                                                    if (tone == "Silent") vm.soundEngine.stopMelody()
                                                    else vm.soundEngine.playSmsAlert(false, false, tone)
                                                }
                                                else -> {
                                                    vm.soundEngine.playRingtone(
                                                        name = tone,
                                                        volumeLevel = previewVol,
                                                        loop = false,
                                                        vibrateOn = false,
                                                        ringingType = "Ringing"
                                                    )
                                                }
                                            }
                                        },
                                        onStopPreview = { vm.soundEngine.stopMelody() },
                                        onChoose = { chosen ->
                                            vm.soundEngine.stopMelody()
                                            when (cur.kind) {
                                                "message" -> vm.setSetting("message_tone", chosen)
                                                "profile_message" -> {
                                                    val prof = S40ProfileId.fromId(cur.targetId)
                                                    vm.updateProfileDraft(prof) { it.copy(messageTone = chosen) }
                                                }
                                                "profile_ringtone" -> {
                                                    val prof = S40ProfileId.fromId(cur.targetId)
                                                    vm.updateProfileDraft(prof) { it.copy(ringtone = chosen) }
                                                }
                                                "alarm" -> {
                                                    val alarmId = cur.targetId.toLongOrNull()
                                                    alarms.find { it.id == alarmId }?.let { vm.saveAlarm(it.copy(ringtone = chosen)) }
                                                }
                                                else -> vm.setSetting("ringtone", chosen)
                                            }
                                            vm.navigateBack()
                                        }
                                    )
                                }
                                is S40Screen.DisplaySettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Wallpaper", settings.wallpaperDisplayLabel) { vm.navigateTo(S40Screen.WallpaperPicker) },
                                        Triple("Theme", settings.theme.displayName) { vm.navigateTo(S40Screen.ThemePicker) },
                                        Triple("Menu view", settings.menuLayout.replaceFirstChar { it.uppercase() }) {
                                            vm.setSetting("menu_layout", if (settings.menuLayout == "grid") "list" else "grid")
                                        },
                                        Triple("Active standby", if (settings.activeStandby) "On" else "Off") {
                                            vm.setSetting("active_standby", (!settings.activeStandby).toString())
                                        },
                                        Triple("Font colour", settings.standbyFontColor.replaceFirstChar { it.uppercase() }) {
                                            val cols = listOf("white", "cyan", "black")
                                            vm.setSetting("standby_font_color", cols[(cols.indexOf(settings.standbyFontColor) + 1) % cols.size])
                                        },
                                        Triple("Font size", settings.fontSize) {
                                            val fs = listOf("Small", "Medium", "Large")
                                            vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize) + 1) % fs.size])
                                        },
                                        Triple("Nav key icons", if (settings.showNavKeyIcons) "Shown" else "Hidden") {
                                            vm.setSetting("show_nav_icons", (!settings.showNavKeyIcons).toString())
                                        },
                                        Triple("Brightness", "${settings.displayBrightness}/5") {
                                            val nextBri = (settings.displayBrightness % 5) + 1
                                            vm.setSetting("display_brightness", nextBri.toString())
                                        },
                                        Triple("Light timeout", "${settings.backlightTimeoutSec}s") {
                                            val secs = listOf(15, 30, 60, 120)
                                            val next = secs[(secs.indexOf(settings.backlightTimeoutSec).coerceAtLeast(0) + 1) % secs.size]
                                            vm.setSetting("backlight_timeout_sec", next.toString())
                                        },
                                        Triple("Screen saver", settings.screenSaver) {
                                            val savers = listOf("Digital clock", "Analogue clock", "None")
                                            vm.setSetting("screen_saver", savers[(savers.indexOf(settings.screenSaver).coerceAtLeast(0) + 1) % savers.size])
                                        },
                                        Triple(
                                            "Power saver",
                                            if (settings.powerSaver || radioState.isOsPowerSaveMode) "On" else "Off"
                                        ) {
                                            vm.setSetting("power_saver", (!settings.powerSaver).toString())
                                        },
                                        Triple("Sleep mode", if (settings.sleepMode) "On" else "Off") {
                                            vm.setSetting("sleep_mode", (!settings.sleepMode).toString())
                                        },
                                        Triple("App resolution", com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile).label) {
                                            val curProf = com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile)
                                            vm.setSetting("display_res_profile", com.example.sdk.NokiaDisplayProfile.next(curProf).id)
                                        },
                                        Triple("Game scaling", com.example.sdk.NokiaScaleMode.fromId(settings.gameScaleMode).label) {
                                            val curScale = com.example.sdk.NokiaScaleMode.fromId(settings.gameScaleMode)
                                            vm.setSetting("game_scale_mode", com.example.sdk.NokiaScaleMode.next(curScale).id)
                                        },
                                        Triple("Test Native SDK", "C++ Live") {
                                            vm.navigateTo(S40Screen.J2meRunner("native_sdk_preview"))
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.DateTimeSettings -> {
                                    val curClockText = java.text.SimpleDateFormat(if (settings.time24h) "HH:mm" else "h:mm a", java.util.Locale.US).apply {
                                        timeZone = runCatching { java.util.TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
                                    }.format(java.util.Date(nowMillis))
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Set time", curClockText) {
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
                                                        inputLabel = if (settings.time24h) "HH:mm" else "hh:mm",
                                                        inputInitial = curFmt,
                                                        onConfirmText = { vm.setManualClockTime(it) }
                                                    )
                                                )
                                            },
                                            Triple("Use 24-hour format", if (settings.time24h) "On (13:00)" else "Off (1:00 PM)") {
                                                vm.setSetting("time_24h", (!settings.time24h).toString())
                                            },
                                            Triple("Date format", settings.dateFormat) {
                                                val fmts = listOf("dd.MM.yyyy", "MM/dd/yyyy", "yyyy-MM-dd")
                                                vm.setSetting("date_format", fmts[(fmts.indexOf(settings.dateFormat).coerceAtLeast(0) + 1) % fmts.size])
                                            },
                                            Triple("Auto update", if (settings.autoTimeUpdate) "On" else "Off") {
                                                vm.setSetting("auto_time_update", (!settings.autoTimeUpdate).toString())
                                            },
                                            Triple("Time zone", settings.timeZone) {
                                                val next = timeZoneList[(timeZoneList.indexOf(settings.timeZone).coerceAtLeast(0) + 1) % timeZoneList.size]
                                                vm.setSetting("time_zone", next)
                                            }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.ShortcutsSettings -> {
                                    val openPicker: (String, String, List<String>) -> Unit = { settingKey, currentId, choices ->
                                        vm.setContextMenu(
                                            choices.map { id ->
                                                val mark = if (id == currentId) "✓ " else ""
                                                ContextOption("sc_${settingKey}_$id", "$mark${shortcutLabel(id)}") {
                                                    vm.setSetting(settingKey, id)
                                                    vm.showToast("Set to ${shortcutLabel(id)}")
                                                }
                                            }
                                        )
                                    }
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Left select key", shortcutLabel(settings.leftSoftShortcut)) { openPicker("left_soft_shortcut", settings.leftSoftShortcut, leftSoftCycleIds) },
                                            Triple("Right select key", shortcutLabel(settings.rightSoftShortcut)) { openPicker("right_soft_shortcut", settings.rightSoftShortcut, rightSoftCycleIds) },
                                            Triple("Up key", shortcutLabel(settings.upShortcut)) { openPicker("up_shortcut", settings.upShortcut, shortcutCycleIds) },
                                            Triple("Down key", shortcutLabel(settings.downShortcut)) { openPicker("down_shortcut", settings.downShortcut, shortcutCycleIds) },
                                            Triple("Left key", shortcutLabel(settings.leftShortcut)) { openPicker("left_shortcut", settings.leftShortcut, shortcutCycleIds) },
                                            Triple("Right key", shortcutLabel(settings.rightShortcut)) { openPicker("right_shortcut", settings.rightShortcut, shortcutCycleIds) }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.DualSimSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("SIM mode", settings.dualSimMode) {
                                            val modes = listOf("Dual SIM", "SIM 1 only", "SIM 2 only")
                                            vm.setSetting("dual_sim_mode", modes[(modes.indexOf(settings.dualSimMode).coerceAtLeast(0) + 1) % modes.size])
                                        },
                                        Triple("SIM 1 name", settings.sim1Name) {
                                            vm.showDialog(S40Dialog("SIM 1 name", "Label for SIM 1:", isInput = true, inputLabel = "SIM 1", inputInitial = settings.sim1Name, onConfirmText = {
                                                vm.setSetting("sim1_name", it.ifBlank { "SIM 1" })
                                            }))
                                        },
                                        Triple("SIM 2 name", settings.sim2Name) {
                                            vm.showDialog(S40Dialog("SIM 2 name", "Label for SIM 2:", isInput = true, inputLabel = "SIM 2", inputInitial = settings.sim2Name, onConfirmText = {
                                                vm.setSetting("sim2_name", it.ifBlank { "SIM 2" })
                                            }))
                                        },
                                        Triple("Voice calls", settings.defaultCallSim) {
                                            val opts = listOf("Ask always", "SIM 1", "SIM 2")
                                            vm.setSetting("default_call_sim", opts[(opts.indexOf(settings.defaultCallSim).coerceAtLeast(0) + 1) % opts.size])
                                        },
                                        Triple("Messages", settings.defaultSmsSim) {
                                            val opts = listOf("Ask always", "SIM 1", "SIM 2")
                                            vm.setSetting("default_sms_sim", opts[(opts.indexOf(settings.defaultSmsSim).coerceAtLeast(0) + 1) % opts.size])
                                        },
                                        Triple("Mobile data SIM", settings.defaultDataSim) {
                                            val opts = listOf("SIM 1", "SIM 2")
                                            vm.setSetting("default_data_sim", opts[(opts.indexOf(settings.defaultDataSim).coerceAtLeast(0) + 1) % opts.size])
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.RestoreFactory -> {
                                    fun promptReset(resetAll: Boolean) {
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
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Settings only", "") { promptReset(false) },
                                            Triple("All", "") { promptReset(true) }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.ConnectivitySettings -> {
                                    val realBt = com.example.engine.S40SystemActions.isDeviceBluetoothOn(context)
                                    val btOn = realBt ?: settings.bluetoothOn
                                    val wifiLabel = when {
                                        radioState.hasWifi -> "Connected"
                                        com.example.engine.S40SystemActions.isDeviceWifiEnabled(context) == true -> "On"
                                        else -> "Off"
                                    }
                                    val usbNorm = com.example.nativeos.NokiaNativeBridge.connNormalizeUsbMode(settings.usbMode)
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("Bluetooth", if (btOn) "On" else "Off") { vm.navigateTo(S40Screen.BluetoothManager) },
                                            Triple("Wi-Fi", wifiLabel) { vm.openWifiControlPanel() },
                                            Triple("Wi-Fi hotspot", if (settings.wifiHotspotOn) "On" else "Off") { vm.navigateTo(S40Screen.WifiHotspot) },
                                            Triple("Mobile data", if (settings.mobileDataEnabled && !settings.flightMode) "On" else "Off") { vm.toggleMobileData() },
                                            Triple("Flight mode", if (settings.flightMode || radioState.isAirplaneMode) "On" else "Off") { vm.openFlightModeSettings() },
                                            Triple(
                                                "USB mode",
                                                when {
                                                    usbState.isConnected && usbSessionMode.isNotBlank() -> "$usbSessionMode • Live"
                                                    usbState.isDataCableConnected -> "PC connected"
                                                    usbState.isChargingViaUsb -> "USB charging"
                                                    else -> usbNorm
                                                }
                                            ) {
                                                val modes = listOf("Ask on connection", "File storage", "Charging only")
                                                val options = buildList {
                                                    if (usbState.isConnected) {
                                                        add(ContextOption("usb_prompt", "Choose USB mode now") { vm.openUsbModePrompt() })
                                                    }
                                                    modes.forEach { mode ->
                                                        val mark = if (usbNorm == mode) " ✓" else ""
                                                        add(ContextOption("usb_$mode", "$mode$mark") {
                                                            vm.setSetting("usb_mode", mode)
                                                            vm.showToast("USB mode: $mode")
                                                        })
                                                    }
                                                }
                                                vm.setContextMenu(options)
                                            }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.LocationSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Positioning", if (settings.flightMode) "Off (Flight)" else if (settings.locationEnabled) "On" else "Off") {
                                            if (com.example.nativeos.NokiaNativeBridge.connCanEnableRadio(
                                                    com.example.nativeos.NokiaNativeBridge.ConnectivityRadioKind.LOCATION,
                                                    settings.flightMode
                                                ) != com.example.nativeos.NokiaNativeBridge.ConnectivityPolicyResult.ALLOW && !settings.locationEnabled
                                            ) {
                                                vm.showToast("Disabled in Flight mode")
                                            } else {
                                                val next = !settings.locationEnabled
                                                vm.setSetting("location_enabled", next.toString())
                                                vm.openLocationControlPanel()
                                            }
                                        },
                                        Triple("Positioning mode", settings.locationMode) {
                                            val modes = listOf("High accuracy", "Battery saving", "Device only", "GPS + A-GPS")
                                            val next = modes[(modes.indexOf(settings.locationMode).coerceAtLeast(0) + 1) % modes.size]
                                            vm.setSetting("location_mode", next)
                                            vm.showToast("Mode: $next")
                                        },
                                        Triple("Positioning server", settings.locationServer) {
                                            vm.showDialog(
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
                                        },
                                        Triple("Positioning status", if (settings.flightMode) "Flight" else if (settings.locationEnabled) "On" else "Off") {
                                            val posStatus = if (settings.flightMode) "Off (Flight mode)" else if (settings.locationEnabled) "On" else "Off"
                                            vm.showDialog(
                                                S40Dialog(
                                                    "Positioning status",
                                                    "Status: $posStatus\nMode: ${settings.locationMode}\nServer: ${settings.locationServer}"
                                                )
                                            )
                                        },
                                        Triple("App location access", "Manage") {
                                            vm.navigateTo(S40Screen.PermissionManagerScreen)
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.BluetoothManager -> BluetoothManagerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleBluetooth = { vm.toggleBluetooth() },
                                    onToggleVisibility = { vm.toggleBluetoothVisibility() },
                                    onEditName = {
                                        vm.showDialog(S40Dialog("Device label", "Local Bluetooth label:", isInput = true, inputLabel = "Name", inputInitial = settings.bluetoothName, onConfirmText = {
                                            vm.setSetting("bluetooth_name", it.ifBlank { settings.modelProfile.displayName })
                                        }))
                                    }
                                )
                                is S40Screen.WifiHotspot -> WifiHotspotManagerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleHotspot = { vm.toggleWifiHotspot() },
                                    onEditSsid = {
                                        vm.showDialog(S40Dialog("Network name", "Hotspot SSID:", isInput = true, inputLabel = "SSID", inputInitial = settings.wifiHotspotSsid, onConfirmText = {
                                            vm.setSetting("wifi_hotspot_ssid", it)
                                        }))
                                    },
                                    onEditPassword = {
                                        vm.showDialog(S40Dialog("Password", "Min. 8 chars:", isInput = true, isPassword = true, inputType = com.example.engine.NokiaInputType.PASSWORD, inputLabel = "Password", inputInitial = settings.wifiHotspotPassword, onConfirmText = {
                                            if (com.example.nativeos.NokiaNativeBridge.connIsValidHotspotPassword(it, settings.wifiHotspotSecurity)) {
                                                vm.setSetting("wifi_hotspot_password", it)
                                            } else {
                                                vm.showToast("Password min. 8 chars")
                                            }
                                        }))
                                    },
                                    onCycleSecurity = { vm.cycleHotspotSecurity() }
                                )
                                is S40Screen.CallSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Call divert", if (settings.hasAnyCallDivert) "Active" else "Off") { vm.navigateTo(S40Screen.CallDivertSettings) },
                                        Triple("Call barring", if (settings.hasAnyCallBarring) "Active" else "Off") { vm.navigateTo(S40Screen.CallBarringSettings) },
                                        Triple("Call waiting", if (settings.callWaiting) "On" else "Off") { vm.setSetting("call_waiting", (!settings.callWaiting).toString()) },
                                        Triple("Anykey answer", if (settings.anykeyAnswer) "On" else "Off") { vm.setSetting("anykey_answer", (!settings.anykeyAnswer).toString()) },
                                        Triple("Auto redial", if (settings.autoRedial) "On" else "Off") { vm.setSetting("auto_redial", (!settings.autoRedial).toString()) },
                                        Triple("Speed dialling", if (settings.speedDialing) "On" else "Off") { vm.setSetting("speed_dialing", (!settings.speedDialing).toString()) },
                                        Triple("Voice clarity", if (settings.voiceClarity) "On" else "Off") { vm.setSetting("voice_clarity", (!settings.voiceClarity).toString()) },
                                        Triple("Call summary", if (settings.summaryAfterCall) "On" else "Off") { vm.setSetting("summary_after_call", (!settings.summaryAfterCall).toString()) },
                                        Triple("Send caller ID", settings.callerId) {
                                            val opts = listOf("Network default", "Yes", "No")
                                            vm.setSetting("caller_id", opts[(opts.indexOf(settings.callerId).coerceAtLeast(0) + 1) % opts.size])
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.CallDivertSettings -> CallDivertSettingsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleAllCalls = { vm.toggleCallDivertOption("divert_all_calls", "Divert all calls") },
                                    onToggleIfBusy = { vm.toggleCallDivertOption("divert_if_busy", "Divert if busy") },
                                    onToggleIfNotAnswered = { vm.toggleCallDivertOption("divert_if_not_answered", "Divert if not answered") },
                                    onToggleIfOutOfReach = { vm.toggleCallDivertOption("divert_if_out_of_reach", "Divert if out of reach") },
                                    onEditDivertNumber = { vm.promptDivertNumber() },
                                    onCancelAllDiverts = { vm.cancelAllDiverts() }
                                )
                                is S40Screen.CallBarringSettings -> CallBarringSettingsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleOutgoing = { vm.toggleCallBarringOption("barring_outgoing", "Outgoing calls") },
                                    onToggleInternational = { vm.toggleCallBarringOption("barring_international", "International calls") },
                                    onToggleIncoming = { vm.toggleCallBarringOption("barring_incoming", "Incoming calls") },
                                    onCancelAllBarrings = { vm.cancelAllBarrings() }
                                )
                                is S40Screen.PhoneSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Language", settings.language.label) { vm.navigateTo(S40Screen.LanguagePicker) },
                                        Triple("Flight mode", if (settings.flightMode) "On" else "Off") { vm.setSetting("flight_mode", (!settings.flightMode).toString()) },
                                        Triple("Auto keyguard", if (settings.autoKeyguard) "On" else "Off") { vm.setSetting("auto_keyguard", (!settings.autoKeyguard).toString()) },
                                        Triple("Welcome note", settings.welcomeNote.ifBlank { "None" }.take(12)) {
                                            vm.showDialog(S40Dialog("Welcome note", "Shown after boot:", isInput = true, inputLabel = "Note", inputInitial = settings.welcomeNote, onConfirmText = {
                                                vm.setSetting("welcome_note", it)
                                            }))
                                        },
                                        Triple(
                                            "SIM & network",
                                            when {
                                                radioState.isAirplaneMode -> "Flight mode"
                                                !simInfo.hasReadySim -> "No SIM"
                                                else -> simInfo.operatorLabel.ifBlank { "No service" }
                                            }
                                        ) {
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
                                        },
                                        Triple(
                                            "Battery saver",
                                            if (settings.batterySaver || radioState.isOsPowerSaveMode) "On" else "Off"
                                        ) {
                                            val next = !settings.batterySaver
                                            vm.setSetting("battery_saver", next.toString())
                                            vm.showToast(if (next) "Battery saver On" else "Battery saver Off")
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.EnhancementsSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Headset auto-answer", if (settings.headsetAutoAnswer) "On" else "Off") {
                                            vm.setSetting("headset_auto_answer", (!settings.headsetAutoAnswer).toString())
                                        },
                                        Triple("Charger lights", if (settings.chargerLightsOn) "Always on" else "Normal") {
                                            vm.setSetting("charger_lights_on", (!settings.chargerLightsOn).toString())
                                        },
                                        Triple("Loopset", if (settings.loopsetConnected) "On" else "Off") {
                                            vm.setSetting("loopset_connected", (!settings.loopsetConnected).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.ConfigSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("Default config", settings.configDefaultName) {
                                            val cfgs = listOf("Nokia Personal", "Carrier Default", "Custom Profile")
                                            vm.setSetting("config_default_name", cfgs[(cfgs.indexOf(settings.configDefaultName).coerceAtLeast(0) + 1) % cfgs.size])
                                        },
                                        Triple("Access point", settings.configApn) {
                                            vm.showDialog(S40Dialog("Access point", "Packet data APN:", isInput = true, inputLabel = "APN", inputInitial = settings.configApn, onConfirmText = { raw ->
                                                val cleaned = raw.trim()
                                                if (com.example.nativeos.NokiaNativeBridge.settingsIsValidApn(cleaned)) {
                                                    vm.setSetting("config_apn", cleaned)
                                                } else {
                                                    vm.showToast("Invalid APN name")
                                                }
                                            }))
                                        },
                                        Triple("Proxy server", settings.configProxy.ifBlank { "None" }) {
                                            vm.showDialog(S40Dialog("Proxy server", "Optional host or IP:", isInput = true, inputLabel = "Host", inputInitial = settings.configProxy, onConfirmText = { raw ->
                                                vm.setSetting("config_proxy", raw.trim())
                                            }))
                                        },
                                        Triple("Proxy port", if (settings.configProxyPort > 0) settings.configProxyPort.toString() else "None") {
                                            vm.showDialog(S40Dialog("Proxy port", "0 to disable (1-65535):", isInput = true, isNumeric = true, inputLabel = "Port", inputInitial = settings.configProxyPort.toString(), onConfirmText = { raw ->
                                                val parsed = raw.trim().toIntOrNull()
                                                if (parsed != null && com.example.nativeos.NokiaNativeBridge.settingsIsValidProxyPort(parsed)) {
                                                    vm.setSetting("config_proxy_port", parsed.toString())
                                                } else {
                                                    vm.showToast("Port must be 0–65535")
                                                }
                                            }))
                                        },
                                        Triple("APN username", settings.configApnUser.ifBlank { "None" }) {
                                            vm.showDialog(S40Dialog("APN username", "Optional username:", isInput = true, inputLabel = "Username", inputInitial = settings.configApnUser, onConfirmText = { raw ->
                                                vm.setSetting("config_apn_user", raw.trim())
                                            }))
                                        },
                                        Triple("Auth type", settings.configApnAuth) {
                                            val auths = listOf("None", "PAP", "CHAP")
                                            vm.setSetting("config_apn_auth", auths[(auths.indexOf(settings.configApnAuth).coerceAtLeast(0) + 1) % auths.size])
                                        },
                                        Triple("Preferred browser", settings.configPreferredBrowser) {
                                            val engines = listOf("Chromium WebView", "Nokia Proxy", "Lite Data")
                                            vm.setSetting("config_preferred_browser", engines[(engines.indexOf(settings.configPreferredBrowser).coerceAtLeast(0) + 1) % engines.size])
                                        },
                                        Triple("HTTPS / TLS", if (settings.configTlsRequired) "Required" else "Optional") {
                                            vm.setSetting("config_tls_required", (!settings.configTlsRequired).toString())
                                        },
                                        Triple("Profile active", if (settings.configActive) "On" else "Off") {
                                            vm.setSetting("config_active", (!settings.configActive).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.SecuritySettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("PIN code request", if (settings.pinRequest) "On" else "Off") { vm.togglePinRequestWithCheck() },
                                        Triple("Call barring service", if (settings.hasAnyCallBarring) "Active" else "Off") { vm.navigateTo(S40Screen.CallBarringSettings) },
                                        Triple("Fixed dialling", if (settings.fixedDialling) "On" else "Off") { vm.toggleFixedDiallingWithPin2() },
                                        Triple("Security keyguard", if (settings.securityKeyguard) "On" else "Off") { vm.setSetting("security_keyguard", (!settings.securityKeyguard).toString()) },
                                        Triple("Access codes", if (settings.simPukBlocked) "PUK" else ">") { vm.navigateTo(S40Screen.AccessCodesSettings) },
                                        Triple("Security code", "•••••") { vm.promptChangeSecurityCode() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.AccessCodesSettings -> AccessCodesSettingsScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onChangePin = { vm.promptChangePinCode() },
                                    onChangePin2 = { vm.promptChangePin2Code() },
                                    onUnblockPinWithPuk = { vm.promptPukUnlock() },
                                    onChangeSecurityCode = { vm.promptChangeSecurityCode() }
                                )
                                is S40Screen.AccessibilitySettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("High-contrast focus", if (settings.a11yHighContrastFocus) "On" else "Off") {
                                            vm.setSetting("a11y_high_contrast_focus", (!settings.a11yHighContrastFocus).toString())
                                        },
                                        Triple("Selection highlight", if (settings.a11ySelectionHighlight) "High" else "Standard") {
                                            vm.setSetting("a11y_selection_highlight", (!settings.a11ySelectionHighlight).toString())
                                        },
                                        Triple("Pointer speed", String.format(Locale.US, "%.1fx", settings.a11yPointerSpeed)) {
                                            val speeds = listOf(0.7f, 1.0f, 1.5f, 2.0f, 2.5f)
                                            val curIdx = speeds.indexOfFirst { kotlin.math.abs(it - settings.a11yPointerSpeed) < 0.08f }.coerceAtLeast(0)
                                            vm.setSetting("a11y_pointer_speed", speeds[(curIdx + 1) % speeds.size].toString())
                                        },
                                        Triple("Text size", settings.fontSize) {
                                            val fs = listOf("Small", "Medium", "Large")
                                            vm.setSetting("font_size", fs[(fs.indexOf(settings.fontSize).coerceAtLeast(0) + 1) % fs.size])
                                        },
                                        Triple("Long-press delay", "${settings.a11yLongPressMs} ms") {
                                            val steps = listOf(300L, 420L, 600L, 800L)
                                            val curIdx = steps.indexOf(settings.a11yLongPressMs).coerceAtLeast(0)
                                            vm.setSetting("a11y_long_press_ms", steps[(curIdx + 1) % steps.size].toString())
                                        },
                                        Triple("Key repeat delay", "${settings.a11yKeyRepeatMs} ms") {
                                            val steps = listOf(80L, 140L, 200L, 260L)
                                            val curIdx = steps.indexOf(settings.a11yKeyRepeatMs).coerceAtLeast(0)
                                            vm.setSetting("a11y_key_repeat_ms", steps[(curIdx + 1) % steps.size].toString())
                                        },
                                        Triple("Announcements", if (settings.a11yAnnouncements) "On" else "Off") {
                                            vm.setSetting("a11y_announcements", (!settings.a11yAnnouncements).toString())
                                        },
                                        Triple("Voice feedback (TTS)", if (settings.a11yTtsEnabled) "On" else "Off") {
                                            vm.setSetting("a11y_tts_enabled", (!settings.a11yTtsEnabled).toString())
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.LanguagePicker, is S40Screen.EmergencyAlertsSettings, is S40Screen.EmergencyAlertsHistory -> S40RenderSettingsScreen(
                                    screen = screen,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    emergencyAlertHistory = emergencyAlertHistory,
                                    vm = vm
                                )
                                is S40Screen.BootSettings -> {
                                    val bootSnap = remember(screen, bootState) {
                                        com.example.engine.BootCrashManager.readSnapshot(context)
                                    }
                                    val bootFails = maxOf(bootSnap.uncleanBootCount, com.example.nativeos.NokiaNativeBridge.bootFailureCount())
                                    BootSettingsScreen(
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) },
                                        onCycleStyle = { vm.setSetting("boot_style", nextBootStyle(settings.bootStyle).id) },
                                        onToggleFastBoot = { vm.setSetting("fast_boot", (!settings.fastBootEnabled).toString()) },
                                        onToggleCrashRecovery = { vm.setSetting("crash_recovery", (!settings.crashRecoveryEnabled).toString()) },
                                        onToggleSound = { vm.setSetting("boot_sound", (!settings.bootSoundEnabled).toString()) },
                                        onToggleSkip = { vm.setSetting("boot_skip", (!settings.bootSkipAllowed).toString()) },
                                        onEnterRecovery = { vm.startBootSequence(forceRecovery = true) },
                                        onReplayBoot = { vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = false) },
                                        onShutdown = { vm.startShutdownSequence() },
                                        lastBootLabel = if (bootFails > 0) "ERR:$bootFails" else bootSnap.lastBootMode,
                                        onShowBootStatus = {
                                            vm.showDialog(
                                                S40Dialog(
                                                    title = "Last boot status",
                                                    message = "Mode: ${bootSnap.lastBootMode}\nBoot failures: $bootFails\nHAL: ${if (com.example.nativeos.NokiaNativeBridge.isNativeActive) "C++20/C17 NDK" else "JVM"}\nLast fault: ${bootSnap.lastCrashSummary ?: "None (Healthy)"}"
                                                )
                                            )
                                        }
                                    )
                                }
                                is S40Screen.ThemePicker -> ThemePickerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onApply = { vm.applyTheme(it, withMatchingWallpaper = true) }
                                )
                                is S40Screen.WallpaperPicker -> WallpaperPickerScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onApply = { vm.applyPresetWallpaper(it) },
                                    onPickCustom = {
                                        launchPicker(S40PickKind.IMAGE, folder = "Images") { imported ->
                                            vm.applyCustomWallpaper(imported.resourceKey, imported.name)
                                        }
                                    }
                                )
                                is S40Screen.DeviceInfo -> {
                                    val vp by com.example.nativeos.NokiaNativeBridge.viewportState.collectAsStateWithLifecycle()
                                    InfoDocumentScreen(
                                        lines = listOf(
                                            "Phone model" to settings.modelProfile.displayName,
                                            "Type" to settings.modelProfile.rmCode,
                                            "Software" to settings.modelProfile.firmware,
                                            "Platform" to settings.modelProfile.edition,
                                            "OS Core / HAL" to "C++20 Core + C17 HAL (${if (com.example.nativeos.NokiaNativeBridge.isNativeActive) "NDK Active" else "JVM"})",
                                            "Adaptive Display" to "${vp.physicalW}×${vp.physicalH} px → ${vp.logicalW}×${vp.logicalH} (${vp.mode.label})",
                                            "Resolution Profile" to com.example.sdk.NokiaDisplayProfile.fromId(settings.displayResProfile).label,
                                            "Native Telemetry" to com.example.nativeos.NokiaNativeBridge.getTelemetry(),
                                            "Language" to settings.language.label,
                                            "Network" to when {
                                                radioState.isAirplaneMode -> "Flight mode"
                                                !simInfo.hasReadySim -> "No SIM"
                                                else -> simInfo.operatorLabel.ifBlank { "No service" } +
                                                    (if (radioState.networkLabel.isNotBlank()) " (${radioState.networkLabel}, ${radioState.signalBars}/4)" else " (${radioState.signalBars}/4 bars)")
                                            },
                                            "Battery" to if (radioState.batteryPercent >= 0) {
                                                "${radioState.batteryPercent}%${if (radioState.isCharging) " (Charging)" else ""}" +
                                                    (if (settings.batterySaver || radioState.isOsPowerSaveMode) " • Power saver" else "")
                                            } else {
                                                "Unknown"
                                            }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex
                                    )
                                }
                                is S40Screen.SoftwareUpdate -> InfoDocumentScreen(
                                    lines = listOf(
                                        "Current software" to settings.modelProfile.firmware,
                                        "Phone model" to settings.modelProfile.displayName,
                                        "Status" to "No updates found"
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.MemoryStatus -> {
                                    val stats = remember(storageRevision) { com.example.engine.S40SystemActions.readDeviceStorageStats() }
                                    val sdCard = remember(storageRevision) { com.example.engine.S40SystemActions.readRemovableSdCard(context) }
                                    val appUsedBytes = remember(files, storageRevision) { FileStorageEngine.totalUsedBytes(context) }
                                    SimpleSettingsListScreen(
                                        rows = listOf(
                                            Triple("App files", com.example.engine.S40SystemActions.formatBytes(appUsedBytes)) { vm.navigateTo(S40Screen.FileManagerHome) },
                                            Triple(
                                                "Phone / SD storage",
                                                buildString {
                                                    if (stats.totalBytes > 0L) {
                                                        append("${com.example.engine.S40SystemActions.formatBytes(stats.freeBytes)} free")
                                                    } else {
                                                        append("Unavailable")
                                                    }
                                                    if (sdCard != null) {
                                                        append(" • SD: ${com.example.engine.S40SystemActions.formatBytes(sdCard.freeBytes)}")
                                                    }
                                                }
                                            ) { vm.showDeviceStorageInfo() },
                                            Triple("Contacts & SMS", "${contacts.size}c / ${messages.size}m") {},
                                            Triple("Java apps", "${j2meApps.size} installed") {},
                                            Triple("Clear browser cache", "Tap") { vm.clearBrowserCache() },
                                            Triple("Browser data usage", "${settings.packetDataKb} KB") { vm.resetPacketData() }
                                        ),
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) }
                                    )
                                }
                                is S40Screen.SimServices -> {
                                    val (stkTitle, stkItems) = remember(settings, simInfo, stkPath) { vm.currentStkMenu() }
                                    SimServicesAppScreen(
                                        settings = settings,
                                        simInfo = simInfo,
                                        stkTitle = stkTitle,
                                        items = stkItems,
                                        selectedIndex = selectedIndex,
                                        onSelect = { vm.setSelectedIndex(it) },
                                        onActivateItem = { vm.activateStkItem(it) }
                                    )
                                }
                                is S40Screen.GalleryHome -> GalleryHomeScreen(
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenFile = { vm.openMediaFile(it) }
                                )
                                is S40Screen.GalleryFolder -> GalleryFolderScreen(
                                    folder = cur.folder,
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    sortMode = fileSortMode,
                                    searchQuery = fileSearchQuery,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenFile = { f -> vm.openMediaFile(f) }
                                )
                                is S40Screen.FileManagerHome -> FileManagerHomeScreen(
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    activeStorage = activeFileStorage,
                                    storageRevision = storageRevision,
                                    fileClipboard = fileClipboard,
                                    onSelectStorage = { st ->
                                        activeFileStorage = st
                                        vm.setSelectedIndex(0)
                                    },
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenFolder = { folder, st ->
                                        vm.clearFileSearch()
                                        vm.navigateTo(S40Screen.FileManagerFolder(folder, st))
                                    }
                                )
                                is S40Screen.FileManagerFolder -> FileManagerFolderScreen(
                                    folder = cur.folder,
                                    files = files,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    sortMode = fileSortMode,
                                    searchQuery = fileSearchQuery,
                                    storage = cur.storage,
                                    storageRevision = storageRevision,
                                    includeDirectories = true,
                                    fileClipboard = fileClipboard,
                                    onSyncDirectory = { dir, st -> vm.syncDirectoryFiles(dir, st) },
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenDirectory = { dir, st ->
                                        vm.clearFileSearch()
                                        vm.navigateTo(S40Screen.FileManagerFolder(dir, st))
                                    },
                                    onOpenFile = { f -> vm.openMediaFile(f) }
                                )
                                is S40Screen.FileDetail -> {
                                    val imgs = files.filter { it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/") }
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
                                    val imgs = files.filter {
                                        (it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" || it.mimeType.startsWith("image/")) &&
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
                                is S40Screen.MediaHome -> MediaHomeScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onNavigate = { vm.navigateTo(it) }
                                )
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
                                    onRequestCameraPermission = {
                                        pendingCameraAction = null
                                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                    },
                                    onLaunchCapture = { requestCameraAndCapture(false) },
                                    onCameraClosed = {
                                        if (torchOn) vm.setFlashlight(true, silent = true)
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
                                    onRequestCameraPermission = {
                                        pendingCameraAction = null
                                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                                    },
                                    onLaunchCapture = { requestCameraAndCapture(true) },
                                    onCameraClosed = {
                                        if (torchOn) vm.setFlashlight(true, silent = true)
                                    }
                                )
                                is S40Screen.VideoPlayer -> {
                                    val vidList = files.filter { FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) }
                                    val vidIdx = vidList.indexOfFirst { it.id == cur.fileId }
                                    val idxLabel = if (vidIdx >= 0 && vidList.size > 1) "${vidIdx + 1}/${vidList.size}" else ""
                                    NokiaVideoPlayerScreen(
                                        file = files.find { it.id == cur.fileId },
                                        settings = settings,
                                        videoIndexLabel = idxLabel,
                                        volumePercent = media.videoVolumePercent,
                                        isMuted = media.videoMuted,
                                        playPauseTrigger = videoPlayPauseTrigger,
                                        seekRequestSeq = videoSeekSeq,
                                        seekDeltaMs = videoSeekDeltaMs,
                                        restartTrigger = videoRestartTrigger,
                                        onPlaybackStateChanged = { playing, pos, dur ->
                                            vm.updateVideoPlaybackState(playing, pos, dur)
                                        },
                                        onTogglePlayPause = { videoPlayPauseTrigger += 1 }
                                    )
                                }
                                is S40Screen.MusicPlayer -> MusicPlayerScreen(
                                    media = media,
                                    musicFiles = files.filter { FileStorageEngine.isAudioFile(it.name, it.mimeType, it.folder) },
                                    settings = settings,
                                    onPrev = { vm.nextMusicTrack(-1) },
                                    onTogglePlay = { vm.toggleMusicPlay() },
                                    onNext = { vm.nextMusicTrack(+1) }
                                )
                                is S40Screen.EqualizerSettings -> SimpleSettingsListScreen(
                                    rows = listOf("Normal", "Pop", "Rock", "Jazz", "Classical", "Bass Boost").map { p ->
                                        Triple(p, if (media.equalizerPreset == p) "Active" else "") { vm.setEqualizer(p) }
                                    } + listOf(
                                        Triple("Stereo widening", if (media.stereoWidening) "On" else "Off") { vm.toggleStereoWidening() }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.FmRadio -> FmRadioScreen(
                                    media = media,
                                    settings = settings,
                                    onEnsureLoaded = { vm.ensureRadioStationsLoaded() }
                                )
                                is S40Screen.VoiceRecorder -> VoiceRecorderScreen(media, settings)
                                is S40Screen.OrganiserHome -> OrganiserHomeScreen(
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    torchOn = torchOn,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onNavigate = { vm.navigateTo(it) },
                                    onToggleTorch = { vm.toggleFlashlight() }
                                )
                                is S40Screen.AlarmClock -> AlarmClockScreen(
                                    alarms = alarms,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleAlarm = { vm.saveAlarm(it.copy(isEnabled = !it.isEnabled)) }
                                )
                                is S40Screen.CalendarMonth -> CalendarMonthScreen(
                                    events = events,
                                    year = org.selectedCalYear,
                                    monthZeroIndexed = org.selectedCalMonth,
                                    selectedDay = org.selectedCalDay,
                                    selectedEventIndex = selectedIndex,
                                    settings = settings,
                                    onSelectDay = { vm.selectCalDay(it) },
                                    onShiftMonth = { vm.shiftCalMonth(it) },
                                    onSelectEvent = { idx, ev ->
                                        vm.setSelectedIndex(idx)
                                        vm.showDialog(S40Dialog(ev.title, "${ev.dateIso} • ${ev.timeHm}\nType: ${ev.type}\nStatus: ${if (ev.isDone) "Done" else "Scheduled"}"))
                                    }
                                )
                                is S40Screen.ToDoList -> ToDoListScreen(
                                    events = events,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onToggleDone = { vm.saveCalendarEvent(it.copy(isDone = !it.isDone)) }
                                )
                                is S40Screen.NotesList -> NotesListScreen(
                                    notes = notes,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenNote = { vm.navigateTo(S40Screen.NoteEdit(it.id)) }
                                )
                                is S40Screen.NoteEdit -> NoteEditScreen(
                                    existing = notes.find { it.id == cur.noteId },
                                    settings = settings,
                                    editorState = bodyEditorState,
                                    inputModeBadge = com.example.engine.InputEngine.badgeFor(inputMode, activeWritingLang)
                                )
                                is S40Screen.Calculator -> CalculatorScreen(
                                    org = org,
                                    settings = settings,
                                    onOperator = { vm.setCalcOp(it) },
                                    onEquals = { vm.evalCalc() }
                                )
                                is S40Screen.CountdownTimer -> CountdownTimerScreen(
                                    org = org,
                                    settings = settings
                                )
                                is S40Screen.Stopwatch -> StopwatchScreen(
                                    org = org,
                                    settings = settings
                                )
                                is S40Screen.ApplicationsHome -> ApplicationsHomeScreen(
                                    settings = settings,
                                    apps = j2meApps,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onLaunchApp = { vm.navigateTo(S40Screen.J2meRunner(it.id)) },
                                    onNavigate = { vm.navigateTo(it) }
                                )
                                is S40Screen.AppCategory -> AppCategoryScreen(
                                    category = cur.category,
                                    apps = j2meApps,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onLaunch = { vm.navigateTo(S40Screen.J2meRunner(it.id)) }
                                )
                                is S40Screen.J2meRunner -> J2meRunnerScreen(
                                    snapshot = j2meSnap,
                                    settings = settings,
                                    vmFrameBitmap = j2meVmFrame,
                                    vmUiState = j2meVmUi,
                                    onKey = { vm.j2meRuntime.handleKey(it) }
                                )
                                is S40Screen.J2meInstaller -> {
                                    val pkgFiles = remember(files) {
                                        files.filter {
                                            it.name.endsWith(".jar", ignoreCase = true) || it.name.endsWith(".jad", ignoreCase = true)
                                        }
                                    }
                                    J2meInstallerScreen(
                                        settings = settings,
                                        packageFiles = pkgFiles,
                                        selectedIndex = selectedIndex,
                                        onInstallFile = { f ->
                                            if (f.name.endsWith(".jar", true)) vm.installJarFile(f)
                                            else vm.installJadFile(f)
                                        },
                                        onOpenFilesApps = {
                                            vm.navigateTo(S40Screen.FileManagerFolder("Apps"))
                                        },
                                        onPickFile = {
                                            launchPicker(S40PickKind.JAVA_APP, folder = "Apps", autoInstallJar = true)
                                        }
                                    ) { name, vendor, ver, jad ->
                                        vm.installCustomJad(name, vendor, ver, jad)
                                    }
                                }
                                is S40Screen.J2meCompatReport -> CompatReportScreen(settings)
                                is S40Screen.PermissionManagerScreen -> PermissionManagerScreen(
                                    apps = j2meApps,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    records = permRecords,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenAppPerms = { vm.navigateTo(S40Screen.AppPermissionDetail(it)) },
                                    onOpenHistory = { vm.navigateTo(S40Screen.PermissionHistory) },
                                    onResetAll = { vm.resetAllPermissions() }
                                )
                                is S40Screen.AppPermissionDetail -> {
                                    val app = j2meApps.find { it.id == cur.appId }
                                    val declared = com.example.engine.PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty())
                                    val metaSub = if (app != null) "v${app.version} • ${app.vendor} • ${app.sizeKb} KB" else ""
                                    AppPermissionDetailScreen(
                                        appId = cur.appId,
                                        appName = app?.name ?: cur.appId,
                                        declaredPermissions = declared,
                                        records = permRecords,
                                        settings = settings,
                                        selectedIndex = selectedIndex,
                                        appMetaSubtitle = metaSub,
                                        onCycle = { perm -> vm.cycleAppPermission(cur.appId, app?.name ?: cur.appId, perm) },
                                        onResetApp = { vm.resetAppPermissions(cur.appId) },
                                        onUninstallApp = if (app != null) {
                                            {
                                                vm.showDialog(
                                                    S40Dialog("Uninstall", "Uninstall ${app.name}?", isConfirm = true, onConfirm = {
                                                        vm.uninstallApp(app)
                                                        vm.navigateBack()
                                                    })
                                                )
                                            }
                                        } else null
                                    )
                                }
                                is S40Screen.PermissionHistory -> PermissionHistoryScreen(permLogs, settings) { vm.clearPermissionLogs() }
                                is S40Screen.WebHome -> NokiaBrowserHomeScreen(
                                    settings = settings,
                                    tabs = browserTabs,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.BrowserAddressBar -> NokiaBrowserAddressBarScreen(
                                    editorState = browserAddressEditor,
                                    bookmarks = bookmarks,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    textEditorState = addressEditorState,
                                    inputModeBadge = com.example.engine.InputEngine.badgeFor(browserAddressEditor.inputMode, activeWritingLang)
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
                                            onShowFileChooser = { callback, params ->
                                                pendingBrowserFileCallback?.onReceiveValue(null)
                                                pendingBrowserFileCallback = callback
                                                val chooserIntent = S40FilePicker.buildBrowserChooserIntent(params)
                                                try {
                                                    browserChooserLauncher.launch(chooserIntent)
                                                    true
                                                } catch (_: Exception) {
                                                    pendingBrowserFileCallback = null
                                                    callback.onReceiveValue(null)
                                                    vm.showToast("No file picker available")
                                                    true
                                                }
                                            },
                                            onEditableActivated = { fieldLabel, initialValue, htmlInputType ->
                                                vm.openBrowserEditableInputDialog(fieldLabel, initialValue, htmlInputType)
                                            },
                                            onOpenConnectivity = { vm.navigateTo(S40Screen.ConnectivitySettings) }
                                        )
                                    }
                                }
                                is S40Screen.BookmarksList -> BookmarksListScreen(
                                    folder = cur.folder,
                                    bookmarks = bookmarks,
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) },
                                    onOpenUrl = { vm.navigateTo(S40Screen.WebBrowserView(it)) }
                                )
                                is S40Screen.BrowserDownloads -> NokiaBrowserDownloadsScreen(
                                    downloads = browserDownloads,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.BrowserTabs -> NokiaBrowserTabsScreen(
                                    tabs = browserTabs,
                                    settings = settings,
                                    selectedIndex = selectedIndex
                                )
                                is S40Screen.BrowserPageInfo -> NokiaBrowserPageInfoScreen(
                                    pageInfo = browserPageInfo,
                                    settings = settings
                                )
                                is S40Screen.BrowserSettings -> SimpleSettingsListScreen(
                                    rows = listOf(
                                        Triple("JavaScript", if (settings.browserJs) "Enabled" else "Off") { vm.setSetting("browser_js", (!settings.browserJs).toString()) },
                                        Triple("Load images", if (settings.browserImages) "Yes" else "No") { vm.setSetting("browser_images", (!settings.browserImages).toString()) },
                                        Triple("Cookies", if (settings.browserCookiesEnabled) "Allowed" else "Blocked") { vm.setSetting("browser_cookies", (!settings.browserCookiesEnabled).toString()) },
                                        Triple("512MB Low-RAM", if (settings.browserLowRamMode) "On" else "Off") { vm.setSetting("browser_low_ram", (!settings.browserLowRamMode).toString()) },
                                        Triple("Page zoom", "${settings.browserZoomPercent}%") {
                                            val steps = listOf(85, 100, 115, 130, 150)
                                            val next = steps[(steps.indexOf(settings.browserZoomPercent) + 1) % steps.size]
                                            vm.setSetting("browser_zoom", next.toString())
                                        },
                                        Triple("Text scale", "${settings.browserTextScalePercent}%") {
                                            val steps = listOf(85, 100, 115, 130)
                                            val next = steps[(steps.indexOf(settings.browserTextScalePercent) + 1) % steps.size]
                                            vm.setSetting("browser_text_scale", next.toString())
                                        },
                                        Triple("Search engine", settings.browserSearchEngine) {
                                            val engines = listOf("Google", "DuckDuckGo", "Wikipedia")
                                            val next = engines[(engines.indexOf(settings.browserSearchEngine) + 1) % engines.size]
                                            vm.setSetting("browser_search_engine", next)
                                        },
                                        Triple("Home page", settings.browserHome.removePrefix("https://").take(14)) {
                                            vm.showDialog(S40Dialog("Home page", "Default HTTPS URL:", isInput = true, inputType = com.example.engine.NokiaInputType.URL, inputLabel = "URL", inputInitial = settings.browserHome, onConfirmText = {
                                                vm.setSetting("browser_home", com.example.engine.BrowserEnvironment.normalizeHttpsUrl(it, settings.configTlsRequired))
                                            }))
                                        },
                                        Triple("Engine", NokiaBrowserFacade.engineDiagnosticSummary(context).take(16)) {
                                            vm.showToast(NokiaBrowserFacade.engineDiagnosticSummary(context))
                                        }
                                    ),
                                    settings = settings,
                                    selectedIndex = selectedIndex,
                                    onSelect = { vm.setSelectedIndex(it) }
                                )
                                is S40Screen.ActiveCall -> Unit
                            }
                        }
                        inCall?.let { call ->
                            S40ActiveCallOverlay(
                                call = call,
                                theme = settings.theme
                            )
                        }
                    }
                }
                    }
                }

                // Physical LCD Brightness / Battery Saver / Sleep Mode Dimming Scrim (non-blocking)
                val dimAlpha = ((5 - settings.displayBrightness).coerceIn(0, 4) * 0.11f +
                    (if (settings.batterySaver || radioState.isOsPowerSaveMode) 0.12f else 0f) +
                    (if (settings.sleepMode) 0.08f else 0f)).coerceIn(0f, 0.58f)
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
                if (contextMenu.isNotEmpty()) {
                    S40ContextMenuOverlay(
                        options = contextMenu,
                        selectedIdx = contextMenuIdx,
                        theme = settings.theme,
                        onSelect = {
                            vm.closeContextMenu()
                            it.action()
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

            // Shared Nokia Softkey Bar — always stays un-dimmed & clickable below bottom sheets
            if (showSoftkeyBar) {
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
                val activeInst = installOverlay
                val activePerm = pendingPerm
                val activeDialog = dialog
                val activeCall = inCall
                val activeAlert = activeEmergencyAlert
                val hasVisibleAlarms = if (settings.modelProfile.supportsMultipleAlarms) alarms.isNotEmpty() else alarms.take(1).isNotEmpty()
                val softLeftLabel = when {
                    activeAlert != null -> "OK"
                    activePerm != null -> "Allow"
                    simPicker != null -> "Select"
                    usbPromptVisible -> "Storage"
                    shareSheetRequest != null -> "Select"
                    symbolPicker != null -> if (symbolPicker?.inTabBar == true) "Select" else "Insert"
                    activeDialog != null -> activeDialog.leftSoftLabel
                    contextMenu.isNotEmpty() -> "Select"
                    activeInst != null -> when (activeInst.stage) {
                        com.example.viewmodel.InstallStage.INSTALLING -> ""
                        com.example.viewmodel.InstallStage.DONE -> if (activeInst.installedApp != null) "Open" else ""
                        com.example.viewmodel.InstallStage.ERROR -> "OK"
                    }
                    activeCall != null -> "Options"
                    keyguardLocked -> strings.unlock
                    isStandby -> standbyLeftLabel
                    screen is S40Screen.AlarmClock && !hasVisibleAlarms -> ""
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
                    contextMenu.isNotEmpty() -> ""
                    activeInst != null -> when (activeInst.stage) {
                        com.example.viewmodel.InstallStage.INSTALLING -> ""
                        com.example.viewmodel.InstallStage.DONE -> if (activeInst.installedApp != null) "Open" else ""
                        com.example.viewmodel.InstallStage.ERROR -> "OK"
                    }
                    activeCall != null -> when {
                        activeCall.participants.size > 1 && !activeCall.isConference -> "Swap"
                        activeCall.isMuted -> "Unmute"
                        else -> "Mute"
                    }
                    keyguardLocked -> if (lockedEmergencyBuf.isNotEmpty() && NokiaNativeBridge.telIsEmergency(lockedEmergencyBuf)) "SOS $lockedEmergencyBuf" else ""
                    isStandby -> if (standbyFocusIdx >= 0) "Open" else strings.menu
                    screen is S40Screen.AlarmClock -> if (hasVisibleAlarms) "Toggle" else "New"
                    screen is S40Screen.VideoPlayer -> if (media.videoPlaying) "Pause" else "Play"
                    screen is S40Screen.MusicPlayer -> if (media.isPlaying) "Pause" else "Play"
                    screen is S40Screen.Slideshow -> if (slideshowState.isPlaying) "Pause" else "Play"
                    screen is S40Screen.Stopwatch -> if (org.swRunning) "Pause" else "Start"
                    screen is S40Screen.CountdownTimer -> if (org.timerRunning) "Pause" else "Start"
                    screen is S40Screen.CalendarMonth -> if (events.any { it.type != "ToDo" }) "Open" else "Add"
                    screen is S40Screen.WebBrowserView && !(screen as S40Screen.WebBrowserView).isMailApp && browserUrlBarFocused -> "Search"
                    highlightedIsJavaPkg -> "Install"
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
                    contextMenu.isNotEmpty() -> "Cancel"
                    activeInst != null -> when (activeInst.stage) {
                        com.example.viewmodel.InstallStage.INSTALLING -> ""
                        com.example.viewmodel.InstallStage.DONE -> "Close"
                        com.example.viewmodel.InstallStage.ERROR -> "Close"
                    }
                    activeCall != null -> if (activeCall.dtmfBuffer.isNotEmpty()) "Clear" else if (activeCall.isSpeaker) "Handset" else "Loudsp."
                    keyguardLocked -> if (lockedEmergencyBuf.isNotEmpty()) "Clear" else ""
                    isStandby -> if (standbyFocusIdx >= 0) strings.back else standbyRightLabel
                    screen is S40Screen.ServiceCommands && ussdCode.isNotEmpty() -> "Clear"
                    screen is S40Screen.InstantMessaging && textBuf.isNotEmpty() -> "Clear"
                    screen.rightSoftLabel == "Back" -> strings.back
                    else -> screen.rightSoftLabel
                }
                S40SoftkeyBar(
                    leftLabel = softLeftLabel,
                    centerLabel = softCenterLabel,
                    rightLabel = softRightLabel,
                    theme = settings.theme,
                    transparentOnStandby = isStandby && activeCall == null && !hasBottomSheetOverlay,
                    onLeftClick = { vm.onKeyPress(S40Key.SOFT_LEFT) },
                    onCenterClick = { vm.onKeyPress(S40Key.SELECT) },
                    onRightClick = { vm.onKeyPress(S40Key.SOFT_RIGHT) }
                )
            }
        }

        if (bootState == S40BootState.STANDBY && isScreenSaverActive) {
            S40ScreenSaverOverlay(
                settings = settings,
                nowMillis = nowMillis,
                keyguardLocked = keyguardLocked,
                onWake = { vm.wakeScreen() }
            )
        }
        ringingAlarm?.let { al ->
            S40AlarmRingingOverlay(alarm = al, onStop = { vm.stopRingingAlarm() })
        }
        toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 54.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xEE101824))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(msg, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color.White)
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

