package com.example.viewmodel

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.browser.BrowserAddressEditorState
import com.example.browser.BrowserCommandType
import com.example.browser.BrowserFocusCandidate
import com.example.browser.BrowserFocusHighlight
import com.example.browser.BrowserInputAdapter
import com.example.browser.BrowserPageInfoState
import com.example.browser.BrowserPointerState
import com.example.browser.BrowserSelectionState
import com.example.browser.BrowserTabState
import com.example.browser.NokiaBrowserFacade
import com.example.accessibility.AccessibilityConfig
import com.example.accessibility.NokiaAccessibility
import com.example.platform.NokiaClipboard
import com.example.platform.NokiaShare
import com.example.texteditor.NokiaTextEditor
import com.example.texteditor.TextEditorOptionId
import com.example.texteditor.TextEditorState
import com.example.texteditor.buildTextEditorOptions
import com.example.data.AlarmEntity
import com.example.data.BookmarkEntity
import com.example.data.BrowserDownloadEntity
import com.example.data.CallLogEntity
import com.example.data.CalendarEventEntity
import com.example.data.ContactEntity
import com.example.data.FileItemEntity
import com.example.data.J2meAppEntity
import com.example.data.MessageEntity
import com.example.data.NoteEntity
import com.example.data.PermissionLogEntity
import com.example.data.PermissionRecordEntity
import com.example.data.PlaylistEntity
import com.example.data.PlaylistTrackEntity
import com.example.data.S40Database
import com.example.data.S40Repository
import com.example.engine.MediaMetadataCache
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimStatus
import com.example.engine.EditorTool
import com.example.engine.FileStorageEngine
import com.example.engine.GsmMmiCommand
import com.example.engine.ImageEditState
import com.example.engine.InputEngine
import com.example.engine.J2meCanvasSnapshot
import com.example.engine.J2meHostBridge
import com.example.engine.J2meRuntime
import com.example.engine.MidletState
import com.example.engine.NokiaImageEditor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.engine.PendingPermissionRequest
import com.example.engine.PermissionDecision
import com.example.engine.PermissionManager
import com.example.engine.S40Settings
import com.example.engine.SandboxPermission
import com.example.engine.SimToolkitAction
import com.example.engine.SimToolkitEngine
import com.example.engine.SimToolkitItem
import com.example.engine.SoundEngine
import com.example.engine.TextInputMode
import com.example.model.AlarmRingingState
import com.example.model.CallParticipant
import com.example.model.ContextOption
import com.example.model.InCallState
import com.example.model.S40BootState
import com.example.model.S40BootStyle
import com.example.model.S40Dialog
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40ModelProfile
import com.example.model.S40ProfileId
import com.example.nativeos.NokiaNativeBridge
import com.example.sdk.NokiaDisplayProfile
import com.example.sdk.NokiaScaleMode
import com.example.model.S40Screen
import com.example.model.S40ThemePreset
import com.example.model.S40Wallpaper
import com.example.model.SymbolPickerState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class FileSortMode(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size")
}

enum class MusicSortMode(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size"),
    ARTIST("Artist")
}

data class MediaUiState(
    val isPlaying: Boolean = false,
    val trackIdx: Int = 0,
    val repeatOn: Boolean = false,
    val repeatMode: Int = 0, // 0 = Off, 1 = All, 2 = One
    val shuffleOn: Boolean = false,
    val activePlaylistId: Long? = null,
    val equalizerPreset: String = "Normal",
    val stereoWidening: Boolean = true,
    val fmPlaying: Boolean = false,
    val fmBuffering: Boolean = false,
    val fmLoudspeaker: Boolean = true,
        val radioStations: List<NokiaNativeBridge.RadioStation> = emptyList(),
        val radioStationIndex: Int = 0,
        val radioPresets: List<NokiaNativeBridge.RadioStation> = emptyList(),
        val radioLoadingStations: Boolean = false,
        val radioRegion: String = "IN",
        val radioError: String? = null,
        val radioOfflineMode: Boolean = false,
        val radioHwSupported: Boolean = false,
        val radioHwDriverName: String = "",
        val radioHwFreqKhz: Int = 98300,
        val radioHwPlaying: Boolean = false,
        val radioHwSignal: Int = 0,
        val radioHwSeeking: Boolean = false,
        val radioHwSeekDir: Int = 0,
        val radioHwSeekProgress: Int = -1,
        val radioHeadsetPlugged: Boolean = false,
        val recordingVoice: Boolean = false,
    val recordingSeconds: Int = 0,
    val cameraFlash: Boolean = false,
    val cameraFrontLens: Boolean = false,
    val cameraFilter: String = "Normal",
    val cameraZoom: Float = 1.0f,
    val cameraQuality: String = "High",
    val cameraSize: String = "VGA 640×480",
    val cameraTimerSec: Int = 0,
    val cameraCountdown: Int = 0,
    val cameraNightMode: Boolean = false,
    val cameraWhiteBalance: String = "Auto",
    val cameraSounds: Boolean = true,
    val cameraFlashTick: Int = 0,
    val viewerZoom: Float = 1.0f,
    val viewerRotation: Float = 0f,
    val viewerPanX: Float = 0f,
    val viewerPanY: Float = 0f,
    val videoRecording: Boolean = false,
    val videoSeconds: Int = 0,
    val currentTrackName: String = "",
    val activeMusicFileId: Long? = null,
    val musicPaused: Boolean = false,
    val musicPositionMs: Int = 0,
    val musicDurationMs: Int = 0,
    val musicVolumePercent: Int = 80,
    val musicError: String? = null,
    val videoPlaying: Boolean = false,
    val videoPositionMs: Int = 0,
    val videoDurationMs: Int = 0,
    val videoVolumePercent: Int = 80,
    val videoMuted: Boolean = false,
    val videoLandscape: Boolean = false
)

data class SlideshowState(
    val isPlaying: Boolean = true,
    val currentIndex: Int = 0,
    val intervalSec: Int = 3,
    val shuffle: Boolean = false
)

data class ContactEditDraft(
    val id: Long? = null,
    val name: String = "",
    val numbers: List<com.example.data.ContactPhoneEntry> = listOf(com.example.data.ContactPhoneEntry("Mobile", "")),
    val email: String = "",
    val group: String = "None",
    val storage: String = "Phone",
    val focusedField: Int = 0,
    val initialSignature: String = ""
) {
    val canAddNumber: Boolean
        get() = numbers.size < com.example.data.ContactPhoneUtils.maxNumbersForStorage(storage)

    val addNumberRowIndex: Int get() = if (canAddNumber) 1 + numbers.size else -1
    val emailRowIndex: Int get() = 1 + numbers.size + (if (canAddNumber) 1 else 0)
    val groupRowIndex: Int get() = emailRowIndex + 1
    val storageRowIndex: Int get() = emailRowIndex + 2
    val totalRows: Int get() = storageRowIndex + 1

    fun numberIndexForRow(row: Int): Int? =
        if (row in 1..numbers.size) row - 1 else null

    fun signature(): String = listOf(
        name.trim(),
        numbers.filter { it.number.isNotBlank() }.joinToString(",") { "${it.type}:${it.number.trim()}" },
        email.trim(),
        group,
        storage
    ).joinToString("|")

    val isDirty: Boolean
        get() = signature() != initialSignature
}

data class ProgressOverlayState(
    val title: String,
    val subtitle: String,
    val progress: Float
)

data class SimPickerOption(
    val slotNumber: Int, // 1 or 2
    val label: String,
    val subtitle: String = ""
)

data class SimPickerState(
    val title: String,
    val subtitle: String,
    val options: List<SimPickerOption>,
    val selectedIndex: Int = 0,
    val onConfirm: (SimPickerOption) -> Unit
)

enum class InstallStage { INSTALLING, DONE, ERROR }

data class InstallOverlayState(
    val stage: InstallStage,
    val name: String,
    val vendor: String,
    val version: String,
    val category: String,
    val profile: String,
    val sizeKb: Int,
    val entryCount: Int = 0,
    val jarPath: String = "",
    val declaredPermissions: List<SandboxPermission> = emptyList(),
    val progress: Float = 0f,
    val statusText: String = "",
    val installedApp: J2meAppEntity? = null
)

data class OrganizerUiState(
    val calcDisplay: String = "0",
    val calcPrev: Double? = null,
    val calcOp: String? = null,
    val calcFresh: Boolean = true,
    val calcMemory: Double? = null,
    val calcLastExpr: String = "",
    val calcHistory: List<String> = emptyList(),
    val swRunning: Boolean = false,
    val swMillis: Long = 0L,
    val swLaps: List<Long> = emptyList(),
    val timerRunning: Boolean = false,
    val timerSecondsLeft: Int = 60,
    val timerInitialSeconds: Int = 60,
    val selectedCalYear: Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR),
    val selectedCalMonth: Int = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH),
    val selectedCalDay: Int = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_MONTH)
) {
    val hasCalcContent: Boolean
        get() = calcDisplay != "0" || calcPrev != null || calcOp != null || calcLastExpr.isNotEmpty()
}

class S40ViewModel(application: Application) : AndroidViewModel(application), J2meHostBridge {
    private val db = S40Database.getInstance(application)
    private val repository = S40Repository(db.dao())
    val soundEngine = SoundEngine(application)
    private val voiceRecorder = com.example.engine.VoiceRecorderEngine()
    private val permissionManager = PermissionManager(repository)
    val j2meRuntime = J2meRuntime(this)

    // Persisted Flows
    val settings: StateFlow<S40Settings> = repository.settingsMap
        .map { S40Settings.fromMap(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, S40Settings())

    val contacts: StateFlow<List<ContactEntity>> =
        repository.contacts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val messages: StateFlow<List<MessageEntity>> =
        repository.messages.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val callLogs: StateFlow<List<CallLogEntity>> =
        repository.callLogs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val files: StateFlow<List<FileItemEntity>> =
        repository.files.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val calendarEvents: StateFlow<List<CalendarEventEntity>> =
        repository.calendarEvents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val notes: StateFlow<List<NoteEntity>> =
        repository.notes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val alarms: StateFlow<List<AlarmEntity>> =
        repository.alarms.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val bookmarks: StateFlow<List<BookmarkEntity>> =
        repository.bookmarks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val browserDownloads: StateFlow<List<BrowserDownloadEntity>> =
        repository.browserDownloads.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val j2meApps: StateFlow<List<J2meAppEntity>> =
        repository.j2meApps.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val permissionRecords: StateFlow<List<PermissionRecordEntity>> =
        repository.permissionRecords.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val permissionLogs: StateFlow<List<PermissionLogEntity>> =
        repository.permissionLogs.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val playlists: StateFlow<List<PlaylistEntity>> =
        repository.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val playlistTracks: StateFlow<List<PlaylistTrackEntity>> =
        repository.playlistTracks.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val j2meSnapshot: StateFlow<J2meCanvasSnapshot> = j2meRuntime.snapshot
    val j2meVmFrameBitmap: StateFlow<android.graphics.Bitmap?> = j2meRuntime.vmFrameBitmap
    val j2meVmUiState: StateFlow<com.example.j2me.MidletUiSnapshot> = j2meRuntime.vmUiState
    val browserTabs: StateFlow<List<BrowserTabState>> = NokiaBrowserFacade.tabs
    val browserPageInfo: StateFlow<BrowserPageInfoState> = NokiaBrowserFacade.pageInfo
    val browserFocusHighlight: StateFlow<BrowserFocusHighlight> = NokiaBrowserFacade.focusHighlight

    // Runtime Phone State
    private val _bootState = MutableStateFlow(S40BootState.BOOTING)
    val bootState: StateFlow<S40BootState> = _bootState.asStateFlow()
    private val _bootIsFast = MutableStateFlow(false)
    val bootIsFast: StateFlow<Boolean> = _bootIsFast.asStateFlow()
    private val _bootStatusText = MutableStateFlow("STARTING NOKIA OS")
    val bootStatusText: StateFlow<String> = _bootStatusText.asStateFlow()
    private val _recoverySelectedIdx = MutableStateFlow(0)
    val recoverySelectedIdx: StateFlow<Int> = _recoverySelectedIdx.asStateFlow()
    private val _crashSummary = MutableStateFlow<String?>(null)
    val crashSummary: StateFlow<String?> = _crashSummary.asStateFlow()
    private val _bootFailureCount = MutableStateFlow(0)
    val bootFailureCount: StateFlow<Int> = _bootFailureCount.asStateFlow()
    private val _recoveryDiagnosticText = MutableStateFlow<String?>(null)
    val recoveryDiagnosticText: StateFlow<String?> = _recoveryDiagnosticText.asStateFlow()

    private val _backstack = MutableStateFlow<List<S40Screen>>(listOf(S40Screen.Standby))
    val currentScreen: StateFlow<S40Screen> = _backstack
        .map { it.lastOrNull() ?: S40Screen.Standby }
        .stateIn(viewModelScope, SharingStarted.Eagerly, S40Screen.Standby)

    private val _selectedIndex = MutableStateFlow(0)
    val selectedIndex: StateFlow<Int> = _selectedIndex.asStateFlow()
    private val _selectionHistory = mutableListOf(0)

    private val _standbyFocusIdx = MutableStateFlow(-1)
    val standbyFocusIdx: StateFlow<Int> = _standbyFocusIdx.asStateFlow()

    private val _writingLanguage = MutableStateFlow<S40Language?>(null)
    val writingLanguage: StateFlow<S40Language?> = _writingLanguage.asStateFlow()

    fun effectiveWritingLanguage(lang: S40Language = settings.value.language): S40Language =
        if (lang == S40Language.EN) S40Language.EN else (_writingLanguage.value ?: lang)

    private val _keyguardLocked = MutableStateFlow(false)
    val keyguardLocked: StateFlow<Boolean> = _keyguardLocked.asStateFlow()
    private val _lockedEmergencyBuffer = MutableStateFlow("")
    val lockedEmergencyBuffer: StateFlow<String> = _lockedEmergencyBuffer.asStateFlow()
    private var menuPressedAt = 0L

    private val _lastPressedKey = MutableStateFlow<S40Key?>(null)
    val lastPressedKey: StateFlow<S40Key?> = _lastPressedKey.asStateFlow()

    private val _contextMenu = MutableStateFlow<List<ContextOption>>(emptyList())
    val contextMenu: StateFlow<List<ContextOption>> = _contextMenu.asStateFlow()
    private val _contextMenuIdx = MutableStateFlow(0)
    val contextMenuIdx: StateFlow<Int> = _contextMenuIdx.asStateFlow()
    private val _contextMenuParent = MutableStateFlow<Pair<List<ContextOption>, Int>?>(null)
    val contextMenuHasParent: StateFlow<Boolean> = _contextMenuParent
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val _contextSoftkeys = MutableStateFlow<Triple<String, String, String>?>(null)
    val contextSoftkeys: StateFlow<Triple<String, String, String>?> = _contextSoftkeys.asStateFlow()
    private var pendingContextParent: Pair<List<ContextOption>, Int>? = null

    private val _dialog = MutableStateFlow<S40Dialog?>(null)
    val dialog: StateFlow<S40Dialog?> = _dialog.asStateFlow()
    private val _dialogInput = MutableStateFlow("")
    val dialogInput: StateFlow<String> = _dialogInput.asStateFlow()
    private val _dialogTimeAmPm = MutableStateFlow("AM")
    val dialogTimeAmPm: StateFlow<String> = _dialogTimeAmPm.asStateFlow()
    private val _symbolPicker = MutableStateFlow<SymbolPickerState?>(null)
    val symbolPicker: StateFlow<SymbolPickerState?> = _symbolPicker.asStateFlow()
    private val _storageRevision = MutableStateFlow(0)
    val storageRevision: StateFlow<Int> = _storageRevision.asStateFlow()

    private val _pendingPermission = MutableStateFlow<PendingPermissionRequest?>(null)
    val pendingPermission: StateFlow<PendingPermissionRequest?> = _pendingPermission.asStateFlow()
    private val _selectedPermissionIdx = MutableStateFlow(0)
    val selectedPermissionIdx: StateFlow<Int> = _selectedPermissionIdx.asStateFlow()

    private val _shareSheetRequest = MutableStateFlow<com.example.platform.ShareRequest?>(null)
    val shareSheetRequest: StateFlow<com.example.platform.ShareRequest?> = _shareSheetRequest.asStateFlow()
    private val _shareSheetPickingContact = MutableStateFlow(false)
    val shareSheetPickingContact: StateFlow<Boolean> = _shareSheetPickingContact.asStateFlow()
    private val _shareSheetIdx = MutableStateFlow(0)
    val shareSheetIdx: StateFlow<Int> = _shareSheetIdx.asStateFlow()

    private val _progressOverlay = MutableStateFlow<ProgressOverlayState?>(null)
    val progressOverlay: StateFlow<ProgressOverlayState?> = _progressOverlay.asStateFlow()

    private val _simPickerPrompt = MutableStateFlow<SimPickerState?>(null)
    val simPickerPrompt: StateFlow<SimPickerState?> = _simPickerPrompt.asStateFlow()

    private val _installOverlay = MutableStateFlow<InstallOverlayState?>(null)
    val installOverlay: StateFlow<InstallOverlayState?> = _installOverlay.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _dialBuffer = MutableStateFlow("")
    val dialBuffer: StateFlow<String> = _dialBuffer.asStateFlow()

    private val _inCall = MutableStateFlow<InCallState?>(null)
    val inCall: StateFlow<InCallState?> = _inCall.asStateFlow()

    private val _activeEmergencyAlert = MutableStateFlow<NokiaNativeBridge.EmergencyAlertRecord?>(null)
    val activeEmergencyAlert: StateFlow<NokiaNativeBridge.EmergencyAlertRecord?> = _activeEmergencyAlert.asStateFlow()

    private val _emergencyAlertHistory = MutableStateFlow<List<NokiaNativeBridge.EmergencyAlertRecord>>(emptyList())
    val emergencyAlertHistory: StateFlow<List<NokiaNativeBridge.EmergencyAlertRecord>> = _emergencyAlertHistory.asStateFlow()

    private val _simInfo = MutableStateFlow(com.example.engine.S40SystemActions.readDeviceSimInfo(application))
    val simInfo: StateFlow<com.example.engine.DeviceSimInfo> = _simInfo.asStateFlow()

    private val _usbState = MutableStateFlow(com.example.engine.S40SystemActions.readDeviceUsbState(application))
    val usbState: StateFlow<com.example.engine.DeviceUsbState> = _usbState.asStateFlow()

    private val _usbPromptVisible = MutableStateFlow(false)
    val usbPromptVisible: StateFlow<Boolean> = _usbPromptVisible.asStateFlow()

    private val _usbSessionMode = MutableStateFlow("")
    val usbSessionMode: StateFlow<String> = _usbSessionMode.asStateFlow()

    private var lastUsbConnected: Boolean = _usbState.value.isConnected
    private var usbReceiverRegistered: Boolean = false
    private val usbEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshSimState()
        }
    }

    private val _radioState = MutableStateFlow(
        com.example.engine.S40SystemActions.readDeviceRadioState(application, _simInfo.value)
    )
    val radioState: StateFlow<com.example.engine.DeviceRadioState> = _radioState.asStateFlow()

    enum class BtUiActionKind {
        REQUEST_PERMISSIONS,
        REQUEST_ENABLE,
        REQUEST_DISCOVERABLE,
        OPEN_SYSTEM_SETTINGS
    }

    data class BtUiAction(
        val id: Long,
        val kind: BtUiActionKind,
        val durationSec: Int = 120
    )

    private val _btDevices = MutableStateFlow<List<NokiaNativeBridge.BtDeviceRecord>>(emptyList())
    val btDevices: StateFlow<List<NokiaNativeBridge.BtDeviceRecord>> = _btDevices.asStateFlow()

    private val _btScanning = MutableStateFlow(false)
    val btScanning: StateFlow<Boolean> = _btScanning.asStateFlow()

    private val _pendingBluetoothShare = MutableStateFlow<com.example.platform.ShareRequest?>(null)
    val pendingBluetoothShare: StateFlow<com.example.platform.ShareRequest?> = _pendingBluetoothShare.asStateFlow()

    private val _btUiAction = MutableStateFlow<BtUiAction?>(null)
    val btUiAction: StateFlow<BtUiAction?> = _btUiAction.asStateFlow()

    private var pendingBtActionAfterPermission: String? = null
    private var btActionSeq: Long = 1L

    enum class WifiUiActionKind {
        REQUEST_PERMISSIONS,
        OPEN_SYSTEM_PANEL,
        OPEN_HOTSPOT_SETTINGS
    }

    data class WifiUiAction(
        val id: Long,
        val kind: WifiUiActionKind
    )

    private val _wifiNetworks = MutableStateFlow<List<NokiaNativeBridge.WifiNetworkRecord>>(emptyList())
    val wifiNetworks: StateFlow<List<NokiaNativeBridge.WifiNetworkRecord>> = _wifiNetworks.asStateFlow()

    private val _wifiScanning = MutableStateFlow(false)
    val wifiScanning: StateFlow<Boolean> = _wifiScanning.asStateFlow()

    private val _wifiUiAction = MutableStateFlow<WifiUiAction?>(null)
    val wifiUiAction: StateFlow<WifiUiAction?> = _wifiUiAction.asStateFlow()

    private val _hotspotLiveInfo = MutableStateFlow(com.example.platform.HotspotLiveInfo())
    val hotspotLiveInfo: StateFlow<com.example.platform.HotspotLiveInfo> = _hotspotLiveInfo.asStateFlow()

    private var pendingWifiActionAfterPermission: String? = null
    private var wifiActionSeq: Long = 1L
    private var hotspotOperationSeq: Long = 0L

    private val _stkPath = MutableStateFlow<List<String>>(emptyList())
    val stkPath: StateFlow<List<String>> = _stkPath.asStateFlow()

    private var nextCallParticipantId = 2
    private var localPukBlockedOverride: Boolean? = null

    fun shouldShowSimServices(
        st: S40Settings = settings.value,
        sim: com.example.engine.DeviceSimInfo = _simInfo.value
    ): Boolean {
        val pukBlocked = localPukBlockedOverride ?: st.simPukBlocked
        return sim.hasReadySim && !st.flightMode && !pukBlocked
    }

    private val _imageEditState = MutableStateFlow(ImageEditState())
    val imageEditState: StateFlow<ImageEditState> = _imageEditState.asStateFlow()

    private val _slideshowState = MutableStateFlow(SlideshowState())
    val slideshowState: StateFlow<SlideshowState> = _slideshowState.asStateFlow()

    private val _ringingAlarm = MutableStateFlow<AlarmRingingState?>(null)
    val ringingAlarm: StateFlow<AlarmRingingState?> = _ringingAlarm.asStateFlow()

    private val _powerOffAlarmBootPrompt = MutableStateFlow(false)
    val powerOffAlarmBootPrompt: StateFlow<Boolean> = _powerOffAlarmBootPrompt.asStateFlow()
    private var powerOffPromptShownAtMs: Long = 0L

    private data class PendingAlarmSnooze(
        val alarmId: Long,
        val label: String,
        val timeHm: String,
        val ringtone: String,
        val vibrate: Boolean = true,
        val triggerAtMs: Long,
        val snoozeCount: Int,
        val isPreview: Boolean = false,
        val wokenFromPowerOff: Boolean = false
    )
    private var pendingSnoozedAlarm: PendingAlarmSnooze? = null
    private var alarmRingStartedAtMs: Long = 0L

    private val _nowMillis = MutableStateFlow(System.currentTimeMillis())
    val nowMillis: StateFlow<Long> = _nowMillis.asStateFlow()

    private val _torchEnabled = MutableStateFlow(false)
    val torchEnabled: StateFlow<Boolean> = _torchEnabled.asStateFlow()
    private var lastTorchLongPressMs: Long = 0L
    private var torchHoldLocked: Boolean = false

    // Text input (multi-tap + T9 + universal caret/selection/undo-redo)
    private val bodyEditor = NokiaTextEditor(singleLine = false)
    private val recipientEditor = NokiaTextEditor(singleLine = true)
    private val addressEditor = NokiaTextEditor(singleLine = true)
    private val _bodyEditorState = MutableStateFlow(TextEditorState())
    val bodyEditorState: StateFlow<TextEditorState> = _bodyEditorState.asStateFlow()
    private val _recipientEditorState = MutableStateFlow(TextEditorState())
    val recipientEditorState: StateFlow<TextEditorState> = _recipientEditorState.asStateFlow()
    private val _addressEditorState = MutableStateFlow(TextEditorState())
    val addressEditorState: StateFlow<TextEditorState> = _addressEditorState.asStateFlow()

    data class ComposeAttachment(
        val path: String,
        val name: String,
        val mimeType: String,
        val sizeKb: Int,
        val compressed: Boolean = false
    )

    private val _textBuffer = MutableStateFlow("")
    val textBuffer: StateFlow<String> = _textBuffer.asStateFlow()
    private val _composeRecipient = MutableStateFlow("")
    val composeRecipient: StateFlow<String> = _composeRecipient.asStateFlow()
    private val _composeSubject = MutableStateFlow("")
    val composeSubject: StateFlow<String> = _composeSubject.asStateFlow()
    private val _composeAttachment = MutableStateFlow<ComposeAttachment?>(null)
    val composeAttachment: StateFlow<ComposeAttachment?> = _composeAttachment.asStateFlow()
    private val _composeAttachments = MutableStateFlow<List<ComposeAttachment>>(emptyList())
    val composeAttachments: StateFlow<List<ComposeAttachment>> = _composeAttachments.asStateFlow()
    private val _composeEditDraftId = MutableStateFlow<Long?>(null)
    val composeEditDraftId: StateFlow<Long?> = _composeEditDraftId.asStateFlow()
    private val _composeFocusRecipient = MutableStateFlow(false)
    val composeFocusRecipient: StateFlow<Boolean> = _composeFocusRecipient.asStateFlow()
    private val _composeFocusRow = MutableStateFlow(1)
    val composeFocusRow: StateFlow<Int> = _composeFocusRow.asStateFlow()
    private val _composeForcedMms = MutableStateFlow(false)
    val composeForcedMms: StateFlow<Boolean> = _composeForcedMms.asStateFlow()
    private val _composeFilePickerActive = MutableStateFlow(false)
    val composeFilePickerActive: StateFlow<Boolean> = _composeFilePickerActive.asStateFlow()
    private var isSendingMessage: Boolean = false
    private val _inputMode = MutableStateFlow(TextInputMode.ABC_TITLE)
    val inputMode: StateFlow<TextInputMode> = _inputMode.asStateFlow()
    private val _t9Digits = MutableStateFlow("")
    val t9Digits: StateFlow<String> = _t9Digits.asStateFlow()
    private val _t9Candidates = MutableStateFlow<List<String>>(emptyList())
    val t9Candidates: StateFlow<List<String>> = _t9Candidates.asStateFlow()
    private val _t9CandidateIdx = MutableStateFlow(0)
    val t9CandidateIdx: StateFlow<Int> = _t9CandidateIdx.asStateFlow()

    // File Manager & Music sort, filter & OS clipboard state
    private val _fileSortMode = MutableStateFlow(FileSortMode.DATE)
    val fileSortMode: StateFlow<FileSortMode> = _fileSortMode.asStateFlow()
    private val _musicSortMode = MutableStateFlow(MusicSortMode.NAME)
    val musicSortMode: StateFlow<MusicSortMode> = _musicSortMode.asStateFlow()
    private val _fileSearchQuery = MutableStateFlow("")
    val fileSearchQuery: StateFlow<String> = _fileSearchQuery.asStateFlow()
    private val _fileClipboard = MutableStateFlow(NokiaNativeBridge.FileClipboardState())
    val fileClipboard: StateFlow<NokiaNativeBridge.FileClipboardState> = _fileClipboard.asStateFlow()
    private var virtualClipboardEntity: FileItemEntity? = null

    // Media & Organizer
    private val _mediaState = MutableStateFlow(MediaUiState())
    val mediaState: StateFlow<MediaUiState> = _mediaState.asStateFlow()

    private val _organizerState = MutableStateFlow(OrganizerUiState())
    val organizerState: StateFlow<OrganizerUiState> = _organizerState.asStateFlow()

    private val _ussdCode = MutableStateFlow("*#06#")
    val ussdCode: StateFlow<String> = _ussdCode.asStateFlow()

    // Native Chromium-backed Nokia Browser state, S40 keypad editor & viewport scroll
    private val browserInputAdapter = BrowserInputAdapter()
    private val _browserAddressEditor = MutableStateFlow(BrowserAddressEditorState())
    val browserAddressEditor: StateFlow<BrowserAddressEditorState> = _browserAddressEditor.asStateFlow()
    private val _browserUrl = MutableStateFlow("https://www.google.com")
    val browserUrl: StateFlow<String> = _browserUrl.asStateFlow()
    private val _browserLoadUrlEvent = MutableStateFlow(0 to "")
    val browserLoadUrlEvent: StateFlow<Pair<Int, String>> = _browserLoadUrlEvent.asStateFlow()
    private val _browserCursorX = MutableStateFlow(0.50f)
    val browserCursorX: StateFlow<Float> = _browserCursorX.asStateFlow()
    private val _browserCursorY = MutableStateFlow(0.45f)
    val browserCursorY: StateFlow<Float> = _browserCursorY.asStateFlow()
    private val _browserClickEvent = MutableStateFlow(0)
    val browserClickEvent: StateFlow<Int> = _browserClickEvent.asStateFlow()
    private val _browserScrollDelta = MutableStateFlow(Triple(0, 0, 0))
    val browserScrollDelta: StateFlow<Triple<Int, Int, Int>> = _browserScrollDelta.asStateFlow()
    private val _browserScrollEdgeEvent = MutableStateFlow(0 to false)
    val browserScrollEdgeEvent: StateFlow<Pair<Int, Boolean>> = _browserScrollEdgeEvent.asStateFlow()
    private val _browserBackEvent = MutableStateFlow(0)
    val browserBackEvent: StateFlow<Int> = _browserBackEvent.asStateFlow()
    private val _browserForwardEvent = MutableStateFlow(0)
    val browserForwardEvent: StateFlow<Int> = _browserForwardEvent.asStateFlow()
    private val _browserReloadEvent = MutableStateFlow(0)
    val browserReloadEvent: StateFlow<Int> = _browserReloadEvent.asStateFlow()
    private val _browserStopEvent = MutableStateFlow(0)
    val browserStopEvent: StateFlow<Int> = _browserStopEvent.asStateFlow()
    private val _browserInjectTextEvent = MutableStateFlow(0 to "")
    val browserInjectTextEvent: StateFlow<Pair<Int, String>> = _browserInjectTextEvent.asStateFlow()
    private val _browserReadSelectionEvent = MutableStateFlow(0)
    val browserReadSelectionEvent: StateFlow<Int> = _browserReadSelectionEvent.asStateFlow()
    private val _browserPastePageEvent = MutableStateFlow(0 to "")
    val browserPastePageEvent: StateFlow<Pair<Int, String>> = _browserPastePageEvent.asStateFlow()
    private val _browserInspectPointerEvent = MutableStateFlow(0)
    val browserInspectPointerEvent: StateFlow<Int> = _browserInspectPointerEvent.asStateFlow()
    private val _browserFocusInputEvent = MutableStateFlow(0)
    val browserFocusInputEvent: StateFlow<Int> = _browserFocusInputEvent.asStateFlow()
    private var browserScrollY: Int = 0
    private var pendingSelectionAction: ((String) -> Unit)? = null
    val browserPointerState: StateFlow<BrowserPointerState> = NokiaBrowserFacade.pointerState
    val browserSelectionState: StateFlow<BrowserSelectionState> = NokiaBrowserFacade.selectionState
    val browserUrlBarFocused: StateFlow<Boolean> = NokiaBrowserFacade.urlBarFocused
    val browserInteractionMode: StateFlow<com.example.browser.BrowserInteractionMode> = NokiaBrowserFacade.interactionMode
    private var browserLongPressTicks = 0
    private var lastBrowserLongPressKey: S40Key? = null

    private val _contactSearch = MutableStateFlow("")
    val contactSearch: StateFlow<String> = _contactSearch.asStateFlow()

    private val _radioCountrySearch = MutableStateFlow("")
    val radioCountrySearch: StateFlow<String> = _radioCountrySearch.asStateFlow()

    private val _contactEditDraft = MutableStateFlow(ContactEditDraft())
    val contactEditDraft: StateFlow<ContactEditDraft> = _contactEditDraft.asStateFlow()

    private val _isScreenSaverActive = MutableStateFlow(false)
    val isScreenSaverActive: StateFlow<Boolean> = _isScreenSaverActive.asStateFlow()
    private var lastInteractionMillis = System.currentTimeMillis()
    private var pinVerifiedForSession = false

    private var lastTapKey: S40Key? = null
    private var lastTapTime = 0L
    private var lastTapCount = 0
    private var lastDialKey: S40Key? = null
    private var lastDialKeyTime = 0L
    private var toastJob: Job? = null
    private var lastTriggeredAlarmMinute = ""

    private var bootJob: Job? = null
    private var j2meJob: Job? = null
    private var cameraTimerJob: Job? = null
    private var callSessionJob: Job? = null

    init {
        NokiaNativeBridge.initialize()
        NokiaNativeBridge.initFonts(application.assets)
        NokiaNativeBridge.uiResetToStandby()
        NokiaNativeBridge.uiSetMainMenuGridMode(settings.value.menuLayout == "grid")
        NokiaNativeBridge.musicResetSessionDefaults()
        soundEngine.setMusicInterruptedListener {
            val cur = _mediaState.value
            if (cur.isPlaying || cur.musicPaused) {
                NokiaNativeBridge.musicStop()
                _mediaState.value = cur.copy(isPlaying = false, musicPaused = false)
            }
        }
        NokiaClipboard.installAndroidBackend(application)
        NokiaShare.installNokiaOsProvider { req -> openShareSheet(req) }
        NokiaAccessibility.installAndroidProvider(application)
        NokiaAccessibility.updateConfig(AccessibilityConfig.fromSettings(settings.value))
        NokiaClipboard.onClipboardEvent = { msg ->
            NokiaAccessibility.announceClipboardAction(msg)
        }
        NokiaBrowserFacade.initialize(application, settings.value)
        NokiaBrowserFacade.setPointerSpeed(settings.value.a11yPointerSpeed)
        viewModelScope.launch {
            settings.collect { updated ->
                NokiaBrowserFacade.syncSettings(updated)
                val a11yCfg = AccessibilityConfig.fromSettings(updated)
                NokiaAccessibility.updateConfig(a11yCfg)
                val smtp = com.example.engine.SmtpConfig.fromSettings(updated)
                NokiaNativeBridge.mailSetSmtpConfig(
                    senderEmail = smtp.senderEmail,
                    senderName = smtp.senderName,
                    smtpHost = smtp.host,
                    smtpPort = smtp.port,
                    securityMode = smtp.securityMode,
                    username = smtp.username,
                    password = smtp.password
                )
                NokiaNativeBridge.themeSetActive(updated.theme.id)
                NokiaNativeBridge.themeSetActiveWallpaper(updated.wallpaper.id)
                syncConnectivityToOs(updated)
                NokiaNativeBridge.settingsSyncState(
                    languageCode = updated.language.code,
                    time24h = updated.time24h,
                    dateFormat = updated.dateFormat,
                    autoTimeUpdate = updated.autoTimeUpdate,
                    timeZone = updated.timeZone,
                    dualSimMode = updated.dualSimMode,
                    sim1Name = updated.sim1Name,
                    sim2Name = updated.sim2Name,
                    defaultCallSim = updated.defaultCallSim,
                    defaultSmsSim = updated.defaultSmsSim,
                    defaultDataSim = updated.defaultDataSim,
                    configDefaultName = updated.configDefaultName,
                    configApn = updated.configApn,
                    configProxy = updated.configProxy,
                    configProxyPort = updated.configProxyPort,
                    configApnUser = updated.configApnUser,
                    configApnAuth = updated.configApnAuth,
                    configPreferredBrowser = updated.configPreferredBrowser,
                    configTlsRequired = updated.configTlsRequired,
                    configActive = updated.configActive
                )
                NokiaBrowserFacade.setPointerSpeed(updated.a11yPointerSpeed)
                NokiaNativeBridge.uiSetMainMenuGridMode(updated.menuLayout == "grid")
                syncEmergencyAlertsToOs(updated)
                soundEngine.setMusicVolume(_mediaState.value.musicVolumePercent, silent = updated.isSilent)
            }
        }
        viewModelScope.launch { repository.cleanupLegacyBuiltInApps() }
        registerUsbReceiver()
        registerBluetoothController()
        registerWifiController()
        startClockAndTimers()
        startBootSequence(directOpen = false)
    }

    private fun registerUsbReceiver() {
        if (usbReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(com.example.engine.S40SystemActions.ACTION_USB_STATE)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        runCatching {
            ContextCompat.registerReceiver(
                getApplication(),
                usbEventReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            usbReceiverRegistered = true
        }
    }

    private fun startClockAndTimers() {
        viewModelScope.launch {
            var tickCount = 0
            while (true) {
                delay(1000L)
                tickCount++
                val st = settings.value
                val effectiveNow = System.currentTimeMillis() + if (st.autoTimeUpdate) 0L else st.clockOffsetMinutes * 60_000L
                _nowMillis.value = effectiveNow

                if (tickCount % 5 == 0) {
                    refreshSimState()
                }

                // In-call & conference participant duration timers
                _inCall.value?.let { call ->
                    val hasAnyActiveLeg = if (call.participants.isNotEmpty()) {
                        call.participants.any { p ->
                            p.isConnected && !p.isHeld && !(call.isConference && p.isInConference && call.conferenceHeld)
                        }
                    } else {
                        call.isConnected && !call.isHeld
                    }
                    if (hasAnyActiveLeg) {
                        val updatedParticipants = call.participants.map { p ->
                            val legActive = p.isConnected && !p.isHeld && !(call.isConference && p.isInConference && call.conferenceHeld)
                            if (legActive) p.copy(durationSeconds = p.durationSeconds + 1) else p
                        }
                        val nextMasterSec = call.durationSeconds + 1
                        _inCall.value = call.copy(
                            durationSeconds = nextMasterSec,
                            participants = updatedParticipants
                        )
                    }
                }

                // Voice/video recorder timer
                if (_mediaState.value.recordingVoice) {
                    val m = _mediaState.value
                    _mediaState.value = m.copy(recordingSeconds = m.recordingSeconds + 1)
                }
                if (_mediaState.value.videoRecording) {
                    val m = _mediaState.value
                    _mediaState.value = m.copy(videoSeconds = m.videoSeconds + 1)
                }

                // Countdown timer
                val org = _organizerState.value
                if (org.timerRunning) {
                    if (org.timerSecondsLeft <= 1) {
                        _organizerState.value = org.copy(timerRunning = false, timerSecondsLeft = 0)
                        soundEngine.playRingtone(
                            name = "Desk Phone",
                            volumeLevel = st.effectiveRingVolume.coerceAtLeast(2),
                            loop = false,
                            vibrateOn = st.effectiveVibrate && !st.batterySaver,
                            ringingType = st.effectiveRingingType
                        )
                        showDialog(S40Dialog("Countdown timer", "Time is up!"))
                    } else {
                        _organizerState.value = org.copy(timerSecondsLeft = org.timerSecondsLeft - 1)
                    }
                }

                // Live Nokia OS RTC Alarm trigger, auto-snooze timeout (60s), and switch-off wake-up check
                evaluateRtcAlarmTick(effectiveNow)

                // Auto Keyguard & Screen timeout (Always-on display / Screen off) idle trigger
                val idleMs = System.currentTimeMillis() - lastInteractionMillis
                val timeoutMs = st.backlightTimeoutSec.coerceAtLeast(15) * 1000L
                val curScreen = currentScreen.value
                val isMediaActive = curScreen is S40Screen.CameraApp ||
                    curScreen is S40Screen.VideoRecorder ||
                    (curScreen is S40Screen.VideoPlayer && _mediaState.value.videoPlaying) ||
                    (curScreen is S40Screen.Slideshow && _slideshowState.value.isPlaying)
                val canSleepIdle = _bootState.value == S40BootState.STANDBY &&
                    !isMediaActive &&
                    _inCall.value == null &&
                    _ringingAlarm.value == null &&
                    _activeEmergencyAlert.value == null &&
                    _pendingPermission.value == null &&
                    !_usbPromptVisible.value &&
                    _shareSheetRequest.value == null &&
                    _installOverlay.value == null &&
                    _simPickerPrompt.value == null &&
                    _symbolPicker.value == null &&
                    (_dialog.value?.isInput != true)
                if (canSleepIdle && idleMs >= timeoutMs) {
                    if (st.autoKeyguard && !_keyguardLocked.value && curScreen !is S40Screen.J2meRunner) {
                        _keyguardLocked.value = true
                    }
                    if (!_isScreenSaverActive.value) {
                        _isScreenSaverActive.value = true
                    }
                } else if (!canSleepIdle && _isScreenSaverActive.value) {
                    _isScreenSaverActive.value = false
                }
            }
        }

        // High-precision stopwatch ticker
        viewModelScope.launch {
            while (true) {
                delay(100L)
                val org = _organizerState.value
                if (org.swRunning) {
                    _organizerState.value = org.copy(swMillis = org.swMillis + 100L)
                }
            }
        }
    }

    fun updateDisplayViewport(physW: Int, physH: Int, dpi: Int) {
        if (physW <= 0 || physH <= 0) return
        val st = settings.value
        NokiaNativeBridge.updatePhysicalDisplay(physW, physH, dpi)
        val profile = NokiaDisplayProfile.fromId(st.displayResProfile)
        val mode = NokiaScaleMode.fromId(st.gameScaleMode)
        val targetW = if (profile.baseW > 0) profile.baseW else 128
        val targetH = if (profile.baseH > 0) profile.baseH else 160
        val resolved = NokiaNativeBridge.resolveViewport(targetW, targetH, mode)
        j2meRuntime.onViewportChanged(resolved)
    }

    fun startBootSequence(
        forceRecovery: Boolean = false,
        ignoreCrashOnce: Boolean = false,
        forceFastBoot: Boolean? = null,
        directOpen: Boolean = false
    ) {
        bootJob?.cancel()
        callSessionJob?.cancel()
        pinVerifiedForSession = false
        _stkPath.value = emptyList()
        _powerOffAlarmBootPrompt.value = false
        powerOffPromptShownAtMs = 0L
        _ringingAlarm.value?.let { active ->
            if (active.wokenFromPowerOff) {
                _ringingAlarm.value = active.copy(wokenFromPowerOff = false)
            }
        }
        _isScreenSaverActive.value = false
        lastInteractionMillis = System.currentTimeMillis()
        _backstack.value = listOf(S40Screen.Standby)
        _selectionHistory.clear()
        _selectionHistory.add(0)
        _selectedIndex.value = 0
        NokiaNativeBridge.uiResetToStandby()
        _contextMenu.value = emptyList()
        _simPickerPrompt.value = null
        _dialog.value = null
        _inCall.value = null
        _keyguardLocked.value = false
        _recoveryDiagnosticText.value = null
        _recoverySelectedIdx.value = 0

        val app = getApplication<Application>()
        val fastBoot = forceFastBoot ?: BootCrashManager.isFastBootPreferred(app, settings.value.fastBootEnabled)
        val crashRecovery = BootCrashManager.isCrashRecoveryPreferred(app, settings.value.crashRecoveryEnabled)
        val mode = BootCrashManager.beginBoot(
            context = app,
            fastBootEnabled = fastBoot,
            crashRecoveryEnabled = crashRecovery,
            forceRecovery = forceRecovery,
            ignoreCrashOnce = ignoreCrashOnce
        )
        val snap = BootCrashManager.readSnapshot(app)
        _crashSummary.value = snap.lastCrashSummary
        _bootFailureCount.value = maxOf(snap.uncleanBootCount, NokiaNativeBridge.bootFailureCount())

        when (mode) {
            "RECOVERY" -> {
                _bootIsFast.value = false
                _bootStatusText.value = "Nokia OS Recovery"
                _bootState.value = S40BootState.RECOVERY
                return
            }
            "CRASH_RECOVERY" -> {
                _bootIsFast.value = false
                _bootStatusText.value = "Crash Recovery"
                _bootState.value = S40BootState.CRASH_RECOVERY
                return
            }
            "FAST_BOOT" -> {
                _bootIsFast.value = true
                if (directOpen) {
                    finishBootFromVideo()
                } else {
                    _bootStatusText.value = "FAST BOOT • LOADING OS CORE"
                    _bootState.value = S40BootState.BOOTING
                    bootJob = viewModelScope.launch {
                        delay(420L)
                        finishBootFromVideo()
                    }
                }
            }
            else -> {
                _bootIsFast.value = false
                if (directOpen) {
                    finishBootFromVideo()
                } else {
                    _bootStatusText.value = "STARTING NOKIA OS"
                    _bootState.value = S40BootState.BOOTING
                    bootJob = viewModelScope.launch {
                        if (settings.value.bootStyle != S40BootStyle.CLASSIC_HANDS) {
                            delay(180L)
                            soundEngine.playBootChime(settings.value.bootSoundEnabled)
                            delay(3180L)
                        } else {
                            // Safety timeout slightly above the 3.47s nokia_boot.mp4 duration
                            delay(4000L)
                        }
                        finishBootFromVideo()
                    }
                }
            }
        }
    }

    fun selectRecoveryIndex(idx: Int) {
        _recoverySelectedIdx.value = idx.coerceAtLeast(0)
    }

    fun closeRecoveryDiagnostics() {
        _recoveryDiagnosticText.value = null
    }

    fun executeRecoveryOption(idx: Int) {
        val app = getApplication<Application>()
        val isCrashMode = _bootState.value == S40BootState.CRASH_RECOVERY
        if (isCrashMode) {
            when (idx) {
                0 -> {
                    // Safe Boot (Clear browser cache & tabs)
                    clearBrowserCache()
                    NokiaBrowserFacade.resetSafeSession(settings.value.browserHome)
                    BootCrashManager.clearCrashState(app)
                    startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
                    showToast("Safe Boot active", 1800L)
                }
                1 -> {
                    // Continue Boot (Fast Boot)
                    BootCrashManager.clearCrashState(app)
                    startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
                }
                2 -> {
                    // Enter full Recovery Mode
                    _recoveryDiagnosticText.value = null
                    _recoverySelectedIdx.value = 0
                    _bootState.value = S40BootState.RECOVERY
                }
                3 -> {
                    showDialog(
                        S40Dialog(
                            title = "Restore settings?",
                            message = "Reset OS preferences to factory defaults?",
                            onConfirm = { restoreFactorySettings() }
                        )
                    )
                }
            }
            return
        }

        when (idx) {
            0 -> {
                BootCrashManager.clearCrashState(app)
                startBootSequence(ignoreCrashOnce = true, forceFastBoot = false)
            }
            1 -> {
                BootCrashManager.clearCrashState(app)
                startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
            }
            2 -> {
                clearBrowserCache()
                NokiaBrowserFacade.resetSafeSession(settings.value.browserHome)
                BootCrashManager.clearCrashState(app)
                startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
                showToast("Safe Boot active", 1800L)
            }
            3 -> {
                val snap = BootCrashManager.readSnapshot(app)
                val rt = Runtime.getRuntime()
                val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
                val maxMb = rt.maxMemory() / (1024 * 1024)
                _recoveryDiagnosticText.value = buildString {
                    appendLine("OS Core: C++20 (${if (NokiaNativeBridge.isNativeActive) "NDK Active" else "JVM"})")
                    appendLine("HAL Telemetry: ${NokiaNativeBridge.getTelemetry()}")
                    appendLine("Boot Failures: ${maxOf(snap.uncleanBootCount, NokiaNativeBridge.bootFailureCount())}")
                    appendLine("Last Boot Mode: ${snap.lastBootMode}")
                    appendLine("JVM Heap: ${usedMb}MB / ${maxMb}MB")
                    append("Crash Log: ${snap.lastCrashSummary ?: "None (Healthy)"}")
                }
            }
            4 -> {
                clearBrowserCache()
                showToast("Browser cache wiped")
            }
            5 -> {
                showDialog(
                    S40Dialog(
                        title = "Restore settings?",
                        message = "Reset preferences to factory defaults?",
                        onConfirm = { restoreFactorySettings() }
                    )
                )
            }
            6 -> {
                showDialog(
                    S40Dialog(
                        title = "Factory reset?",
                        message = "Erase all user data, apps & settings?",
                        onConfirm = { restoreFactoryAll() }
                    )
                )
            }
        }
    }

    fun playBootFallbackAudio() {
        if (_bootState.value == S40BootState.BOOTING) {
            soundEngine.playBootChime(settings.value.bootSoundEnabled)
        }
    }

    private fun checkSimPinOnBoot() {
        val st = settings.value
        val sim = _simInfo.value
        val pukBlocked = (localPukBlockedOverride ?: st.simPukBlocked) || sim.status == DeviceSimStatus.PUK_LOCKED
        when {
            st.flightMode -> {
                val note = st.welcomeNote
                if (note.isNotBlank()) showToast(note, 2200L)
            }
            pukBlocked -> {
                promptPukUnlock(isBootFlow = true)
            }
            st.pinRequest && !pinVerifiedForSession -> {
                promptSimPinEntry(retriesLeft = st.simPinRetriesLeft, isBootFlow = true)
            }
            else -> {
                val note = st.welcomeNote
                if (note.isNotBlank()) showToast(note, 2200L)
            }
        }
    }

    fun promptSimPinEntry(
        retriesLeft: Int = settings.value.simPinRetriesLeft,
        isBootFlow: Boolean = false,
        onSuccess: (() -> Unit)? = null
    ) {
        val st = settings.value
        if ((localPukBlockedOverride ?: st.simPukBlocked) || retriesLeft <= 0) {
            promptPukUnlock(pukRetriesLeft = st.simPukRetriesLeft, isBootFlow = isBootFlow, onSuccess = onSuccess)
            return
        }
        showDialog(
            S40Dialog(
                title = "Enter PIN code",
                message = "Enter SIM PIN ($retriesLeft tries left, default 1234):",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "PIN",
                inputInitial = "",
                onConfirmText = { entered ->
                    val clean = entered.trim()
                    if (clean == settings.value.simPinCode) {
                        pinVerifiedForSession = true
                        localPukBlockedOverride = false
                        setSetting("sim_pin_retries", "3")
                        setSetting("sim_puk_blocked", "false")
                        showToast("PIN accepted")
                        if (onSuccess != null) {
                            onSuccess()
                        } else if (isBootFlow) {
                            val note = settings.value.welcomeNote
                            if (note.isNotBlank()) showToast(note, 2200L)
                        }
                    } else {
                        soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                        val nextRetries = (retriesLeft - 1).coerceAtLeast(0)
                        setSetting("sim_pin_retries", nextRetries.toString())
                        if (nextRetries <= 0) {
                            localPukBlockedOverride = true
                            pinVerifiedForSession = false
                            setSetting("sim_puk_blocked", "true")
                            showToast("PIN blocked! Enter PUK code")
                            promptPukUnlock(
                                pukRetriesLeft = settings.value.simPukRetriesLeft,
                                isBootFlow = isBootFlow,
                                onSuccess = onSuccess
                            )
                        } else {
                            showToast("Wrong PIN ($nextRetries tries left)")
                            promptSimPinEntry(
                                retriesLeft = nextRetries,
                                isBootFlow = isBootFlow,
                                onSuccess = onSuccess
                            )
                        }
                    }
                },
                onDismiss = {
                    if (isBootFlow) {
                        setSetting("flight_mode", "true")
                        showToast("PIN cancelled • Flight mode On")
                    }
                }
            )
        )
    }

    fun promptPukUnlock(
        pukRetriesLeft: Int = settings.value.simPukRetriesLeft,
        isBootFlow: Boolean = false,
        onSuccess: (() -> Unit)? = null
    ) {
        if (pukRetriesLeft <= 0) {
            showDialog(S40Dialog("SIM rejected", "PUK retries exhausted. Insert a valid SIM card.", isError = true))
            return
        }
        showDialog(
            S40Dialog(
                title = "Enter PUK code",
                message = "SIM PIN blocked ($pukRetriesLeft tries left, default 12345678):",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "PUK",
                inputInitial = "",
                onConfirmText = { enteredPuk ->
                    val cleanPuk = enteredPuk.trim()
                    if (cleanPuk == settings.value.simPukCode) {
                        promptNewPinAfterPuk(isBootFlow = isBootFlow, onSuccess = onSuccess)
                    } else {
                        soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                        val nextPukRetries = (pukRetriesLeft - 1).coerceAtLeast(0)
                        setSetting("sim_puk_retries", nextPukRetries.toString())
                        if (nextPukRetries <= 0) {
                            showDialog(S40Dialog("SIM rejected", "PUK attempts exhausted.", isError = true))
                        } else {
                            showToast("Wrong PUK ($nextPukRetries tries left)")
                            promptPukUnlock(
                                pukRetriesLeft = nextPukRetries,
                                isBootFlow = isBootFlow,
                                onSuccess = onSuccess
                            )
                        }
                    }
                },
                onDismiss = {
                    if (isBootFlow) {
                        setSetting("flight_mode", "true")
                        showToast("SIM locked • Flight mode On")
                    }
                }
            )
        )
    }

    private fun promptNewPinAfterPuk(isBootFlow: Boolean = false, onSuccess: (() -> Unit)? = null) {
        showDialog(
            S40Dialog(
                title = "Enter new PIN",
                message = "Enter new 4-8 digit SIM PIN:",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "New PIN",
                inputInitial = "",
                onConfirmText = { newPin ->
                    val cleanPin = newPin.trim()
                    if (cleanPin.length !in 4..8 || !cleanPin.all { it.isDigit() }) {
                        showToast("PIN must be 4-8 digits")
                        promptNewPinAfterPuk(isBootFlow, onSuccess)
                        return@S40Dialog
                    }
                    showDialog(
                        S40Dialog(
                            title = "Verify new PIN",
                            message = "Re-enter new PIN code:",
                            isInput = true,
                            isPassword = true,
                            isNumeric = true,
                            inputLabel = "Verify PIN",
                            inputInitial = "",
                            onConfirmText = { confirmPin ->
                                if (confirmPin.trim() == cleanPin) {
                                    applyPukUnlockWithNewPin(cleanPin)
                                    showToast("PIN code changed & SIM unlocked")
                                    if (onSuccess != null) {
                                        onSuccess()
                                    } else if (isBootFlow) {
                                        val note = settings.value.welcomeNote
                                        if (note.isNotBlank()) showToast(note, 2200L)
                                    }
                                } else {
                                    soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                                    showToast("PIN codes do not match")
                                    promptNewPinAfterPuk(isBootFlow, onSuccess)
                                }
                            }
                        )
                    )
                }
            )
        )
    }

    private fun applyPukUnlockWithNewPin(newPin: String) {
        localPukBlockedOverride = false
        pinVerifiedForSession = true
        setSetting("sim_pin_code", newPin)
        setSetting("sim_pin_retries", "3")
        setSetting("sim_puk_retries", "10")
        setSetting("sim_puk_blocked", "false")
    }

    fun togglePinRequestWithCheck() {
        val st = settings.value
        val next = !st.pinRequest
        if (localPukBlockedOverride ?: st.simPukBlocked) {
            promptPukUnlock { setSetting("pin_request", next.toString()) }
            return
        }
        promptSimPinEntry(retriesLeft = st.simPinRetriesLeft) {
            setSetting("pin_request", next.toString())
            showToast(if (next) "PIN request On" else "PIN request Off")
        }
    }

    fun toggleFixedDiallingWithPin2() {
        val st = settings.value
        val next = !st.fixedDialling
        showDialog(
            S40Dialog(
                title = "Enter PIN2 code",
                message = "Enter PIN2 to ${if (next) "activate" else "cancel"} Fixed dialling (default 1234):",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "PIN2",
                inputInitial = "",
                onConfirmText = { entered ->
                    if (entered.trim() == settings.value.simPin2Code) {
                        setSetting("fixed_dialling", next.toString())
                        showToast(if (next) "Fixed dialling On" else "Fixed dialling Off")
                    } else {
                        soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                        showToast("Wrong PIN2 code")
                    }
                }
            )
        )
    }

    fun promptChangePinCode() {
        if (localPukBlockedOverride ?: settings.value.simPukBlocked) {
            promptPukUnlock()
            return
        }
        showDialog(
            S40Dialog(
                title = "Current PIN code",
                message = "Enter current SIM PIN:",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "PIN",
                inputInitial = "",
                onConfirmText = { current ->
                    if (current.trim() == settings.value.simPinCode) {
                        setSetting("sim_pin_retries", "3")
                        promptNewPinAfterPuk()
                    } else {
                        soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                        val nextRetries = (settings.value.simPinRetriesLeft - 1).coerceAtLeast(0)
                        setSetting("sim_pin_retries", nextRetries.toString())
                        if (nextRetries <= 0) {
                            localPukBlockedOverride = true
                            pinVerifiedForSession = false
                            setSetting("sim_puk_blocked", "true")
                            showToast("PIN blocked! Enter PUK code")
                            promptPukUnlock()
                        } else {
                            showToast("Wrong PIN ($nextRetries tries left)")
                        }
                    }
                }
            )
        )
    }

    fun promptChangePin2Code() {
        showDialog(
            S40Dialog(
                title = "Current PIN2 code",
                message = "Enter current PIN2 (default 1234):",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "PIN2",
                inputInitial = "",
                onConfirmText = { cur ->
                    if (cur.trim() != settings.value.simPin2Code) {
                        soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                        showToast("Wrong PIN2 code")
                        return@S40Dialog
                    }
                    showDialog(
                        S40Dialog(
                            title = "New PIN2 code",
                            message = "Enter new 4-8 digit PIN2:",
                            isInput = true,
                            isPassword = true,
                            isNumeric = true,
                            inputLabel = "New PIN2",
                            inputInitial = "",
                            onConfirmText = { np ->
                                val clean = np.trim()
                                if (clean.length in 4..8 && clean.all { it.isDigit() }) {
                                    setSetting("sim_pin2_code", clean)
                                    showToast("PIN2 code updated")
                                } else {
                                    showToast("PIN2 must be 4-8 digits")
                                }
                            }
                        )
                    )
                }
            )
        )
    }

    fun promptChangeSecurityCode() {
        showDialog(
            S40Dialog(
                title = "Security code",
                message = "Enter current code (default 12345):",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "Code",
                inputInitial = "",
                onConfirmText = { cur ->
                    if (cur.trim() != settings.value.securityCode) {
                        soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                        showToast("Wrong security code")
                        return@S40Dialog
                    }
                    showDialog(
                        S40Dialog(
                            title = "New security code",
                            message = "Enter new 5-10 digit security code:",
                            isInput = true,
                            isPassword = true,
                            isNumeric = true,
                            inputLabel = "New code",
                            inputInitial = "",
                            onConfirmText = { newCode ->
                                val clean = newCode.trim()
                                if (clean.length >= 4) {
                                    setSetting("security_code", clean)
                                    showToast("Security code updated")
                                } else {
                                    showToast("Code too short")
                                }
                            }
                        )
                    )
                }
            )
        )
    }

    fun promptDivertNumber(onSaved: (() -> Unit)? = null) {
        showDialog(
            S40Dialog(
                title = "Divert to number",
                message = "Enter forwarding phone number:",
                isInput = true,
                isNumeric = true,
                inputLabel = "Number",
                inputInitial = settings.value.divertNumber,
                onConfirmText = { entered ->
                    val clean = entered.trim()
                    if (clean.isNotEmpty()) {
                        setSetting("divert_number", clean)
                        showToast("Divert number set: $clean")
                        onSaved?.invoke()
                    } else {
                        showToast("Enter a valid number")
                    }
                }
            )
        )
    }

    fun toggleCallDivertOption(settingKey: String, label: String) {
        val st = settings.value
        val cur = when (settingKey) {
            "divert_all_calls" -> st.divertAllCalls
            "divert_if_busy" -> st.divertIfBusy
            "divert_if_not_answered" -> st.divertIfNotAnswered
            "divert_if_out_of_reach" -> st.divertIfOutOfReach
            else -> false
        }
        val next = !cur
        if (next && st.divertNumber.isBlank()) {
            promptDivertNumber {
                setSetting(settingKey, "true")
                setSetting("call_divert", "true")
                showToast("$label active")
            }
            return
        }
        setSetting(settingKey, next.toString())
        val updatedAny = when (settingKey) {
            "divert_all_calls" -> next || st.divertIfBusy || st.divertIfNotAnswered || st.divertIfOutOfReach
            "divert_if_busy" -> st.divertAllCalls || next || st.divertIfNotAnswered || st.divertIfOutOfReach
            "divert_if_not_answered" -> st.divertAllCalls || st.divertIfBusy || next || st.divertIfOutOfReach
            "divert_if_out_of_reach" -> st.divertAllCalls || st.divertIfBusy || st.divertIfNotAnswered || next
            else -> st.hasAnyCallDivert
        }
        setSetting("call_divert", updatedAny.toString())
        showToast(if (next) "$label active" else "$label cancelled")
    }

    fun cancelAllDiverts(showResultDialog: Boolean = false) {
        setSetting("divert_all_calls", "false")
        setSetting("divert_if_busy", "false")
        setSetting("divert_if_not_answered", "false")
        setSetting("divert_if_out_of_reach", "false")
        setSetting("call_divert", "false")
        if (showResultDialog) {
            showDialog(S40Dialog("Call divert", "All voice call diverts cancelled."))
        } else {
            showToast("All call diverts cancelled")
        }
    }

    fun toggleCallBarringOption(settingKey: String, label: String) {
        val st = settings.value
        val cur = when (settingKey) {
            "barring_outgoing" -> st.callBarring || st.callBarringOutgoing
            "barring_international" -> st.callBarringInternational
            "barring_incoming" -> st.callBarringIncoming
            else -> false
        }
        val next = !cur
        setSetting(settingKey, next.toString())
        if (settingKey == "barring_outgoing") {
            setSetting("call_barring", next.toString())
        }
        showToast(if (next) "$label barred" else "$label allowed")
    }

    fun cancelAllBarrings() {
        setSetting("call_barring", "false")
        setSetting("barring_outgoing", "false")
        setSetting("barring_international", "false")
        setSetting("barring_incoming", "false")
        showToast("All call barrings cancelled")
    }

    fun refreshSimState() {
        val info = com.example.engine.S40SystemActions.readDeviceSimInfo(getApplication())
        _simInfo.value = info
        _radioState.value = com.example.engine.S40SystemActions.readDeviceRadioState(getApplication(), info)
        syncConnectivityToOs()
        refreshUsbState()
    }

    fun refreshUsbState() {
        val state = com.example.engine.S40SystemActions.readDeviceUsbState(getApplication())
        val wasConnected = lastUsbConnected
        _usbState.value = state
        if (!state.isConnected) {
            lastUsbConnected = false
            _usbPromptVisible.value = false
            _usbSessionMode.value = ""
            return
        }
        if (!wasConnected && _bootState.value == S40BootState.STANDBY) {
            lastUsbConnected = true
            when (settings.value.usbMode) {
                "File storage", "File transfer" -> {
                    _usbSessionMode.value = "File storage"
                    showToast("USB: File storage active")
                }
                "Charging only" -> {
                    _usbSessionMode.value = "Charging only"
                    showToast("USB: Charge only")
                }
                else -> {
                    _usbPromptVisible.value = true
                }
            }
        } else if (wasConnected && state.isMtpActive) {
            _usbSessionMode.value = "File storage"
        }
    }

    fun openUsbModePrompt() {
        _usbPromptVisible.value = true
    }

    fun dismissUsbPrompt() {
        _usbPromptVisible.value = false
    }

    fun respondUsbPrompt(fileStorage: Boolean) {
        _usbPromptVisible.value = false
        if (fileStorage) {
            _usbSessionMode.value = "File storage"
            showToast("USB: File storage active")
        } else {
            _usbSessionMode.value = "Charging only"
            showToast("USB: Charge only")
        }
    }

    fun finishBootFromVideo() {
        if (_bootState.value == S40BootState.BOOTING) {
            bootJob?.cancel()
            BootCrashManager.markBootHealthy(
                getApplication(),
                if (_bootIsFast.value) "FAST_BOOT" else "NORMAL"
            )
            _bootState.value = S40BootState.STANDBY
            lastInteractionMillis = System.currentTimeMillis()
            refreshSimState()
            checkSimPinOnBoot()
        }
    }

    fun skipBoot() {
        if (_bootState.value == S40BootState.BOOTING && (settings.value.bootSkipAllowed || _bootIsFast.value)) {
            bootJob?.cancel()
            soundEngine.stopMelody()
            BootCrashManager.markBootHealthy(
                getApplication(),
                if (_bootIsFast.value) "FAST_BOOT" else "NORMAL"
            )
            _bootState.value = S40BootState.STANDBY
            lastInteractionMillis = System.currentTimeMillis()
            refreshSimState()
            checkSimPinOnBoot()
        }
    }

    fun wakeScreen() {
        lastInteractionMillis = System.currentTimeMillis()
        _isScreenSaverActive.value = false
    }

    fun startShutdownSequence() {
        if (_bootState.value == S40BootState.SHUTTING_DOWN || _bootState.value == S40BootState.OFF) return
        bootJob?.cancel()
        j2meJob?.cancel()
        callSessionJob?.cancel()
        _inCall.value = null
        _ringingAlarm.value = null
        _powerOffAlarmBootPrompt.value = false
        powerOffPromptShownAtMs = 0L
        pendingSnoozedAlarm = null
        alarmRingStartedAtMs = 0L
        _activeEmergencyAlert.value = null
        _isScreenSaverActive.value = false
        _keyguardLocked.value = false
        _lockedEmergencyBuffer.value = ""
        soundEngine.stopMelody()
        com.example.engine.HardwareFmTuner.close()
        closeCameraSession()
        setFlashlight(enabled = false, silent = true)
        BootCrashManager.markCleanShutdown(getApplication())
        _bootState.value = S40BootState.SHUTTING_DOWN
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _dialog.value = null
        NokiaNativeBridge.uiCloseContextMenu()
        NokiaNativeBridge.uiCloseDialog()
        bootJob = viewModelScope.launch {
            soundEngine.playShutdownChime(settings.value.bootSoundEnabled)
            delay(1600L)
            NokiaNativeBridge.shutdownCleanly()
            _bootState.value = S40BootState.OFF
        }
    }

    fun restartPhoneSequence() {
        if (_bootState.value == S40BootState.OFF || _bootState.value == S40BootState.SHUTTING_DOWN) return
        bootJob?.cancel()
        j2meJob?.cancel()
        callSessionJob?.cancel()
        val cur = currentScreen.value
        if (cur is S40Screen.J2meRunner) {
            permissionManager.clearSessionForApp(cur.appId)
            j2meRuntime.destroyApp()
        }
        _inCall.value = null
        _ringingAlarm.value = null
        _powerOffAlarmBootPrompt.value = false
        powerOffPromptShownAtMs = 0L
        pendingSnoozedAlarm = null
        alarmRingStartedAtMs = 0L
        _activeEmergencyAlert.value = null
        _isScreenSaverActive.value = false
        _keyguardLocked.value = false
        _lockedEmergencyBuffer.value = ""
        soundEngine.stopMelody()
        closeCameraSession()
        setFlashlight(enabled = false, silent = true)
        BootCrashManager.markCleanShutdown(getApplication())
        _bootState.value = S40BootState.SHUTTING_DOWN
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _dialog.value = null
        NokiaNativeBridge.uiCloseContextMenu()
        NokiaNativeBridge.uiCloseDialog()
        bootJob = viewModelScope.launch {
            soundEngine.playShutdownChime(settings.value.bootSoundEnabled)
            delay(1100L)
            startBootSequence(ignoreCrashOnce = true, forceFastBoot = false)
        }
    }

    fun forceShutdownSequence() {
        if (_bootState.value == S40BootState.OFF) return
        bootJob?.cancel()
        j2meJob?.cancel()
        callSessionJob?.cancel()
        val cur = currentScreen.value
        if (cur is S40Screen.J2meRunner) {
            permissionManager.clearSessionForApp(cur.appId)
            j2meRuntime.destroyApp()
        }
        _inCall.value = null
        cancelVoiceRecord()
        _ringingAlarm.value = null
        _powerOffAlarmBootPrompt.value = false
        powerOffPromptShownAtMs = 0L
        pendingSnoozedAlarm = null
        alarmRingStartedAtMs = 0L
        _activeEmergencyAlert.value = null
        _installOverlay.value = null
        _progressOverlay.value = null
        _pendingPermission.value = null
        _usbPromptVisible.value = false
        _shareSheetRequest.value = null
        _simPickerPrompt.value = null
        _symbolPicker.value = null
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _dialog.value = null
        _dialBuffer.value = ""
        _isScreenSaverActive.value = false
        _keyguardLocked.value = false
        _lockedEmergencyBuffer.value = ""
        soundEngine.stopMelody()
        com.example.engine.HardwareFmTuner.close()
        closeCameraSession()
        setFlashlight(enabled = false, silent = true)
        NokiaNativeBridge.uiCloseContextMenu()
        NokiaNativeBridge.uiCloseDialog()
        NokiaNativeBridge.uiResetToStandby()
        BootCrashManager.markCleanShutdown(getApplication())
        NokiaNativeBridge.shutdownCleanly()
        val st = settings.value
        soundEngine.vibrate(80L, st.hapticFeedback && !st.batterySaver)
        _bootState.value = S40BootState.OFF
    }

    fun openPowerOptionsMenu() {
        if (_bootState.value != S40BootState.STANDBY) return
        wakeScreen()
        _ringingAlarm.value = null
        pendingSnoozedAlarm = null
        alarmRingStartedAtMs = 0L
        soundEngine.stopMelody()
        _dialog.value = null
        _symbolPicker.value = null
        _simPickerPrompt.value = null
        _pendingPermission.value = null
        _usbPromptVisible.value = false
        _shareSheetRequest.value = null
        _installOverlay.value = null
        _activeEmergencyAlert.value = null
        NokiaNativeBridge.uiCloseDialog()
        setContextMenu(
            listOf(
                ContextOption("power_switch_off", "Switch off") {
                    showDialog(
                        S40Dialog(
                            title = "Switch off?",
                            message = "Switch off phone?",
                            isConfirm = true,
                            leftSoftLabel = "Yes",
                            rightSoftLabel = "Cancel",
                            onConfirm = { startShutdownSequence() }
                        )
                    )
                },
                ContextOption("power_restart", "Restart") {
                    showDialog(
                        S40Dialog(
                            title = "Restart?",
                            message = "Restart phone?",
                            isConfirm = true,
                            leftSoftLabel = "Yes",
                            rightSoftLabel = "Cancel",
                            onConfirm = { restartPhoneSequence() }
                        )
                    )
                }
            )
        )
    }

    // Navigation helpers
    fun navigateTo(screen: S40Screen) {
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _contextMenuParent.value = null
        _contextSoftkeys.value = null
        val curDepth = _backstack.value.lastIndex.coerceAtLeast(0)
        while (_selectionHistory.size <= curDepth) _selectionHistory.add(0)
        _selectionHistory[curDepth] = _selectedIndex.value
        _backstack.value = _backstack.value + screen
        _selectionHistory.add(0)
        _selectedIndex.value = 0
        _standbyFocusIdx.value = -1
        NokiaNativeBridge.uiPushScreen(
            routeKey = s40OsRouteKey(screen),
            title = screen.title,
            leftSoft = screen.leftSoftLabel,
            centerSoft = screen.centerSoftLabel,
            rightSoft = rightSoftLabelFor(screen),
            itemCount = 0,
            initialIndex = 0
        )
        if (screen is S40Screen.MessageCompose) {
            val initType = screen.type.uppercase(Locale.US)
            val decodedAtts = com.example.data.MessageMetaUtils.decodeAttachments(
                json = screen.initialAttachmentsJson,
                fallbackPath = screen.initialAttachmentPath,
                fallbackName = screen.initialAttachmentName,
                fallbackMime = screen.initialAttachmentMime,
                fallbackSizeKb = screen.initialAttachmentSizeKb
            ).map {
                ComposeAttachment(it.path, it.name, it.mimeType, it.sizeKb, it.compressed)
            }
            val effInitType = if (initType == "SMS" && (decodedAtts.isNotEmpty() || screen.initialSubject.isNotBlank())) "MMS" else initType
            val initMax = com.example.engine.SmsMmsUtils.maxBodyCharsForType(
                effInitType,
                screen.initialBody,
                settings.value.smsCharacterSupport
            )
            recipientEditor.setMaxLength(null)
            bodyEditor.setMaxLength(initMax)
            recipientEditor.setText(screen.initialRecipient, recordUndo = false)
            bodyEditor.setText(screen.initialBody, recordUndo = false)
            syncEditorStates()
            _composeSubject.value = screen.initialSubject.take(
                com.example.engine.SmsMmsUtils.maxSubjectCharsForType(effInitType)
            )
            _composeEditDraftId.value = screen.editDraftId
            _composeAttachments.value = decodedAtts
            _composeAttachment.value = decodedAtts.firstOrNull()
            _composeForcedMms.value = (initType == "MMS")
            val bodyIdx = if (effInitType == "MMS" || effInitType == "EMAIL") 2 else 1
            _composeFocusRow.value = bodyIdx
            _composeFocusRecipient.value = false
            _composeFilePickerActive.value = false
            _selectedIndex.value = bodyIdx
            NokiaNativeBridge.uiSetSelectedIndex(bodyIdx)
            _t9Digits.value = ""
            _t9Candidates.value = emptyList()
        } else if (screen is S40Screen.NoteEdit) {
            val existing = screen.noteId?.let { id -> notes.value.find { it.id == id } }
            val resolvedTitle = when {
                screen.noteId == null && (screen.initialTitle.isBlank() || screen.initialTitle == "Untitled") -> ""
                screen.initialTitle.isNotBlank() && screen.initialTitle != "Untitled" -> screen.initialTitle
                else -> existing?.title?.takeUnless { it.isBlank() || it == "Untitled" }.orEmpty()
            }.take(com.example.engine.SmsMmsUtils.MAX_NOTE_TITLE_CHARS)
            val existingBody = existing?.body.orEmpty()
            recipientEditor.setMaxLength(com.example.engine.SmsMmsUtils.MAX_NOTE_TITLE_CHARS)
            recipientEditor.setText(resolvedTitle, recordUndo = false)
            bodyEditor.setMaxLength(com.example.engine.SmsMmsUtils.MAX_NOTE_CHARS)
            bodyEditor.setText(existingBody, recordUndo = false)
            _composeFocusRecipient.value = false
            if (_inputMode.value == TextInputMode.T9_LOWER) {
                _inputMode.value = TextInputMode.ABC_TITLE
            }
            syncEditorStates()
            _t9Digits.value = ""
            _t9Candidates.value = emptyList()
        } else if (screen is S40Screen.InstantMessaging) {
            bodyEditor.setMaxLength(null)
            bodyEditor.setText("", recordUndo = false)
            syncEditorStates()
            _t9Digits.value = ""
            _t9Candidates.value = emptyList()
        } else if (screen is S40Screen.ServiceCommands) {
            if (_ussdCode.value.isBlank()) _ussdCode.value = "*#06#"
        } else if (screen is S40Screen.TonePicker) {
            val tones = when (screen.kind) {
                "message", "profile_message" -> com.example.engine.ProfileConfig.MESSAGE_TONES
                else -> com.example.engine.SoundEngine.RINGTONE_NAMES
            }
            val currentTone = when (screen.kind) {
                "message" -> settings.value.effectiveMessageTone
                "profile_message" -> {
                    val prof = S40ProfileId.fromId(screen.targetId)
                    (_profileDraft.value?.takeIf { it.first == prof }?.second ?: settings.value.profileConfig(prof)).messageTone
                }
                "profile_ringtone" -> {
                    val prof = S40ProfileId.fromId(screen.targetId)
                    (_profileDraft.value?.takeIf { it.first == prof }?.second ?: settings.value.profileConfig(prof)).ringtone
                }
                "alarm" -> {
                    val id = screen.targetId.toLongOrNull()
                    alarms.value.find { it.id == id }?.ringtone ?: "Nokia Tune"
                }
                else -> settings.value.effectiveRingtone
            }
            val idx = tones.indexOfFirst { it.equals(currentTone, ignoreCase = true) }.coerceAtLeast(0)
            _selectedIndex.value = idx
            NokiaNativeBridge.uiSetSelectedIndex(idx)
            if (_selectionHistory.isNotEmpty()) _selectionHistory[_selectionHistory.lastIndex] = idx
        } else if (screen is S40Screen.WebBrowserView) {
            val normalized = NokiaBrowserFacade.normalizeInput(screen.initialUrl, settings.value)
            _browserUrl.value = normalized
            _browserLoadUrlEvent.value = (_browserLoadUrlEvent.value.first + 1) to normalized
            NokiaBrowserFacade.clearFocus()
            if (screen.isMailApp) {
                NokiaBrowserFacade.openMailApp(normalized)
            } else {
                NokiaBrowserFacade.setAppProfile(false)
            }
            NokiaBrowserFacade.setPointerMode(true)
            NokiaBrowserFacade.updateSelectionAndCaretState(false, "", false)
            NokiaBrowserFacade.onNavigationUpdate(
                url = normalized,
                title = null,
                isLoading = true
            )
            if (!screen.isMailApp) {
                logHistory(normalized)
            }
        } else if (screen is S40Screen.BrowserAddressBar) {
            browserInputAdapter.resetTap()
            _browserAddressEditor.value = BrowserAddressEditorState(text = screen.initialUrl)
            addressEditor.setText(screen.initialUrl, recordUndo = false)
            syncEditorStates()
        } else if (screen is S40Screen.ContactsList) {
            _contactSearch.value = ""
        } else if (screen is S40Screen.ContactEdit) {
            val ex = screen.contactId?.let { id -> contacts.value.find { it.id == id } }
            val existingNumbers = ex?.allNumbers()?.ifEmpty { null }
                ?: listOf(com.example.data.ContactPhoneEntry("Mobile", ""))
            val storage = ex?.storage ?: "Phone"
            val maxAllowed = com.example.data.ContactPhoneUtils.maxNumbersForStorage(storage)
            val canAppendNew = screen.startWithNewNumber && existingNumbers.size < maxAllowed
            val initNumbers = if (canAppendNew) {
                existingNumbers + com.example.data.ContactPhoneEntry(
                    type = com.example.data.ContactPhoneUtils.nextUnusedType(existingNumbers),
                    number = ""
                )
            } else {
                existingNumbers.take(maxAllowed)
            }
            val baseDraft = ContactEditDraft(
                id = ex?.id,
                name = ex?.name ?: "",
                numbers = existingNumbers.take(maxAllowed),
                email = ex?.email ?: "",
                group = ex?.groupName?.ifBlank { "None" } ?: "None",
                storage = storage,
                focusedField = 0
            )
            val startFocus = if (canAppendNew) initNumbers.size else 0
            _contactEditDraft.value = baseDraft.copy(
                numbers = initNumbers,
                focusedField = startFocus,
                initialSignature = baseDraft.signature()
            )
            if (screen.startWithNewNumber && !canAppendNew) {
                showToast(
                    if (storage.equals("SIM", true)) "SIM supports only 1 number"
                    else "Max $maxAllowed numbers allowed"
                )
            }
            _selectedIndex.value = startFocus
            NokiaNativeBridge.uiSetSelectedIndex(startFocus)
            _inputMode.value = contactFieldInputType(startFocus).defaultMode()
            lastTapKey = null
            lastTapTime = 0L
            lastTapCount = 0
        } else if (screen is S40Screen.FileDetail) {
            resetViewer()
        } else if (screen is S40Screen.SimServices) {
            _stkPath.value = emptyList()
        } else if (screen is S40Screen.FmRadio) {
            refreshRadioHwStatus()
            if (!_mediaState.value.radioOfflineMode) {
                ensureRadioStationsLoaded()
            }
        } else if (screen is S40Screen.RadioCountryPicker) {
            _radioCountrySearch.value = ""
            val countries = com.example.engine.RadioDirectoryClient.allCountries()
            val curCode = _mediaState.value.radioRegion
            val matchIdx = countries.indexOfFirst { it.code.equals(curCode, ignoreCase = true) }
            val initIdx = if (matchIdx >= 0) matchIdx + 1 else 1.coerceAtMost(countries.size)
            _selectedIndex.value = initIdx
            NokiaNativeBridge.uiSetSelectedIndex(initIdx)
            if (_selectionHistory.isNotEmpty()) _selectionHistory[_selectionHistory.lastIndex] = initIdx
        } else if (screen is S40Screen.ProfileEdit) {
            val prof = S40ProfileId.fromId(screen.profileId)
            _profileDraft.value = prof to settings.value.profileConfig(prof)
        } else if (screen is S40Screen.J2meRunner) {
            val st = settings.value
            val profile = NokiaDisplayProfile.fromId(st.displayResProfile)
            val mode = NokiaScaleMode.fromId(st.gameScaleMode)
            val headerColorInt = (
                ((st.theme.headerBgTop.alpha * 255f).toInt() shl 24) or
                    ((st.theme.headerBgTop.red * 255f).toInt() shl 16) or
                    ((st.theme.headerBgTop.green * 255f).toInt() shl 8) or
                    (st.theme.headerBgTop.blue * 255f).toInt()
                )
            val accentColorInt = (
                ((st.theme.accent.alpha * 255f).toInt() shl 24) or
                    ((st.theme.accent.red * 255f).toInt() shl 16) or
                    ((st.theme.accent.green * 255f).toInt() shl 8) or
                    (st.theme.accent.blue * 255f).toInt()
                )
            val app = j2meApps.value.find { it.id == screen.appId }
            if (app != null) {
                val declared = PermissionManager.declaredPermissionsFromManifest(app.jadMeta).toSet()
                val ctx = getApplication<android.app.Application>()
                val safeAppKey = app.id.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }
                val appSandboxDir = java.io.File(ctx.filesDir, "s40_j2me_sandbox/$safeAppKey")
                val sharedOsDir = FileStorageEngine.rootDir(ctx)
                j2meRuntime.startApp(
                    appId = app.id,
                    appName = app.name,
                    midletClass = app.midletClass,
                    initialRmsJson = app.rmsJson,
                    declaredPermissions = declared,
                    displayProfile = profile,
                    scaleMode = mode,
                    themeHeaderColor = headerColorInt,
                    themeAccentColor = accentColorInt,
                    privateStorageDir = appSandboxDir,
                    sharedStorageDir = sharedOsDir
                )
                startJ2meLoop()
            } else {
                j2meRuntime.destroyApp()
            }
        }
        if (_mediaState.value.videoLandscape) {
            _mediaState.value = _mediaState.value.copy(videoLandscape = false)
        }
    }

    fun replaceTopScreen(screen: S40Screen) {
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _contextMenuParent.value = null
        _contextSoftkeys.value = null
        val stack = _backstack.value
        _backstack.value = if (stack.isNotEmpty()) stack.dropLast(1) + screen else listOf(screen)
        NokiaNativeBridge.uiReplaceTop(
            routeKey = s40OsRouteKey(screen),
            title = screen.title,
            leftSoft = screen.leftSoftLabel,
            centerSoft = screen.centerSoftLabel,
            rightSoft = rightSoftLabelFor(screen),
            itemCount = 0,
            initialIndex = _selectedIndex.value
        )
        if (screen is S40Screen.FileDetail) resetViewer()
        if (screen is S40Screen.WebBrowserView) {
            NokiaBrowserFacade.setAppProfile(screen.isMailApp)
            NokiaBrowserFacade.setPointerMode(true)
        }
    }

    fun replaceCurrentScreen(screen: S40Screen) {
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _contextMenuParent.value = null
        _contextSoftkeys.value = null
        val stack = _backstack.value
        if (stack.isNotEmpty()) {
            _backstack.value = stack.dropLast(1) + screen
            NokiaNativeBridge.uiReplaceTop(
                routeKey = s40OsRouteKey(screen),
                title = screen.title,
                leftSoft = screen.leftSoftLabel,
                centerSoft = screen.centerSoftLabel,
                rightSoft = rightSoftLabelFor(screen),
                itemCount = 0,
                initialIndex = _selectedIndex.value
            )
        }
    }

    private fun rightSoftLabelFor(screen: S40Screen): String = when {
        screen is S40Screen.Calculator && _organizerState.value.hasCalcContent -> "Clear"
        screen is S40Screen.MessageCompose -> composeSoftkeys(screen).third
        screen is S40Screen.NoteEdit && (
            (if (_composeFocusRecipient.value) recipientEditor else bodyEditor).snapshot().text.isNotEmpty() ||
                _t9Digits.value.isNotEmpty()
            ) -> "Clear"
        else -> screen.rightSoftLabel
    }

    private fun syncCalculatorSoftkeys() {
        val screen = currentScreen.value
        if (screen !is S40Screen.Calculator) return
        val expected = rightSoftLabelFor(screen)
        if (NokiaNativeBridge.uiCurrentSoftkeys().right != expected) {
            NokiaNativeBridge.uiReplaceTop(
                routeKey = s40OsRouteKey(screen),
                title = screen.title,
                leftSoft = screen.leftSoftLabel,
                centerSoft = screen.centerSoftLabel,
                rightSoft = expected,
                itemCount = 0,
                initialIndex = _selectedIndex.value
            )
        }
    }

    fun navigateBack() {
        val activeInstall = _installOverlay.value
        if (activeInstall != null) {
            if (activeInstall.stage != InstallStage.INSTALLING) {
                dismissInstallOverlay()
            }
            return
        }
        if (_pendingPermission.value != null) {
            respondPermission(com.example.engine.PermissionDecision.DONT_ALLOW)
            return
        }
        if (_usbPromptVisible.value) {
            respondUsbPrompt(fileStorage = false)
            return
        }
        if (_shareSheetRequest.value != null) {
            if (_shareSheetPickingContact.value) backShareSheetToTargets() else closeShareSheet()
            return
        }
        if (_symbolPicker.value != null) {
            closeSymbolPicker()
            return
        }
        if (_dialog.value != null) {
            dismissDialog()
            return
        }
        if (_simPickerPrompt.value != null) {
            dismissSimPicker()
            return
        }
        if (_contextMenu.value.isNotEmpty()) {
            _contextMenu.value = emptyList()
            _contextMenuIdx.value = 0
            _contextMenuParent.value = null
            _contextSoftkeys.value = null
            NokiaNativeBridge.uiCloseContextMenu()
            return
        }
        val cur = currentScreen.value
        if (cur is S40Screen.VideoPlayer && _mediaState.value.videoLandscape) {
            _mediaState.value = _mediaState.value.copy(videoLandscape = false)
            return
        }
        if (cur is S40Screen.Standby && _standbyFocusIdx.value >= 0) {
            _standbyFocusIdx.value = -1
            return
        }
        if (cur is S40Screen.SimServices && _stkPath.value.isNotEmpty()) {
            _stkPath.value = _stkPath.value.dropLast(1)
            _selectedIndex.value = 0
            NokiaNativeBridge.uiSetSelectedIndex(0)
            return
        }
        if (cur is S40Screen.BluetoothSearch) {
            stopBluetoothScan()
        }
        if (cur is S40Screen.BluetoothPaired) {
            _pendingBluetoothShare.value = null
        }
        if (cur is S40Screen.ProfileEdit) {
            _profileDraft.value = null
        }
        if (cur is S40Screen.ApnEditor) {
            _apnDraft.value = null
            _apnDraftDirty.value = false
            _apnEditingIsNew.value = false
        }
        if (cur is S40Screen.NoteEdit) {
            recipientEditor.setMaxLength(null)
            _composeFocusRecipient.value = false
        }
        if (cur is S40Screen.TonePicker) {
            soundEngine.stopMelody()
        }
        if (cur is S40Screen.J2meRunner) {
            j2meJob?.cancel()
            permissionManager.clearSessionForApp(cur.appId)
            j2meRuntime.destroyApp()
        }
        if (cur is S40Screen.MusicPlayer || cur is S40Screen.FmRadio) {
            // Keep music playing softly in background on S40 unless stopped
        }
        val stack = _backstack.value
        if (stack.size > 1) {
            _backstack.value = stack.dropLast(1)
            NokiaNativeBridge.uiPopBack()
            if (_selectionHistory.size >= stack.size) {
                _selectionHistory.removeAt(_selectionHistory.lastIndex)
            }
            _selectedIndex.value = _selectionHistory.lastOrNull() ?: 0
            NokiaNativeBridge.uiSetSelectedIndex(_selectedIndex.value)
            syncBodyEditorMaxLength(currentScreen.value)
        }
    }

    fun goHomeStandby() {
        j2meJob?.cancel()
        val cur = currentScreen.value
        if (cur is S40Screen.J2meRunner) {
            permissionManager.clearSessionForApp(cur.appId)
            j2meRuntime.destroyApp()
        }
        if (cur is S40Screen.TonePicker) {
            soundEngine.stopMelody()
        }
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _contextMenuParent.value = null
        _contextSoftkeys.value = null
        _symbolPicker.value = null
        _dialog.value = null
        _dialBuffer.value = ""
        lastDialKey = null
        lastDialKeyTime = 0L
        _backstack.value = listOf(S40Screen.Standby)
        _selectionHistory.clear()
        _selectionHistory.add(0)
        _selectedIndex.value = 0
        _standbyFocusIdx.value = -1
        bodyEditor.setMaxLength(null)
        if (_mediaState.value.videoLandscape) {
            _mediaState.value = _mediaState.value.copy(videoLandscape = false)
        }
        NokiaNativeBridge.uiPopToStandby()
    }

    fun setSelectedIndex(idx: Int) {
        wakeScreen()
        val clamped = idx.coerceAtLeast(0)
        _selectedIndex.value = clamped
        NokiaNativeBridge.uiSetSelectedIndex(clamped)
    }

    fun osUiStatusSummary(): String = NokiaNativeBridge.uiStatusSummary()

    private fun s40OsRouteKey(screen: S40Screen): String = when (screen) {
        S40Screen.Standby -> "standby"
        S40Screen.MainMenu -> "main_menu"
        S40Screen.MessagingHome -> "messaging_home"
        S40Screen.MailHome -> "mail_home"
        S40Screen.ContactsList -> "contacts_list"
        S40Screen.CallRegisterHome -> "call_register_home"
        S40Screen.GalleryHome -> "gallery_home"
        is S40Screen.FileManagerHome -> if (screen.pickMode) "file_picker" else "file_manager"
        S40Screen.MediaHome -> "media_home"
        S40Screen.OrganiserHome -> "organiser_home"
        S40Screen.CalendarMonth -> "calendar_month"
        S40Screen.Calculator -> "calculator"
        S40Screen.ApplicationsHome -> "applications_home"
        S40Screen.AlarmClock -> "alarm_clock"
        is S40Screen.AlarmRepeatDays -> "alarm_repeat_days"
        S40Screen.CameraApp -> "camera_app"
        S40Screen.WebHome -> "web_home"
        S40Screen.SimServices -> "sim_services"
        S40Screen.SettingsHome -> "settings_home"
        S40Screen.ProfilesList -> "profiles_list"
        is S40Screen.ProfileEdit -> "profile_edit"
        S40Screen.TonesSettings -> "tones_settings"
        S40Screen.DisplaySettings -> "display_settings"
        S40Screen.DateTimeSettings -> "date_time_settings"
        S40Screen.ShortcutsSettings -> "shortcuts_settings"
        S40Screen.ConnectivitySettings -> "connectivity_settings"
        S40Screen.LocationSettings -> "location_settings"
        S40Screen.CallSettings -> "call_settings"
        S40Screen.DualSimSettings -> "dual_sim_settings"
        S40Screen.PhoneSettings -> "phone_settings"
        S40Screen.LanguagePicker -> "language_picker"
        S40Screen.EnhancementsSettings -> "enhancements_settings"
        S40Screen.ConfigSettings -> "config_settings"
        is S40Screen.ApnEditor -> "apn_editor"
        S40Screen.SecuritySettings -> "security_settings"
        S40Screen.AccessibilitySettings -> "accessibility_settings"
        S40Screen.EmergencyAlertsSettings -> "emergency_alerts_settings"
        S40Screen.PermissionManagerScreen -> "permission_manager"
        S40Screen.SoftwareUpdate -> "software_update"
        S40Screen.MemoryStatus -> "memory_status"
        S40Screen.DeviceInfo -> "device_info"
        S40Screen.RestoreFactory -> "restore_factory"
        S40Screen.ThemePicker -> "theme_picker"
        S40Screen.WallpaperPicker -> "wallpaper_picker"
        // Phase 2: Contacts
        is S40Screen.ContactDetail -> "contact_detail"
        is S40Screen.ContactEdit -> "contact_edit"
        S40Screen.ContactGroups -> "contact_groups"
        S40Screen.SpeedDial -> "speed_dial"
        S40Screen.BusinessCard -> "business_card"
        S40Screen.ContactMemory -> "contact_memory"
        // Phase 2: Messages
        S40Screen.EmailSettings -> "email_settings"
        is S40Screen.MessageCompose -> "message_compose"
        is S40Screen.MessageSendTo -> "message_send_to"
        is S40Screen.MessageFolder -> "message_folder"
        is S40Screen.MessageRead -> "message_read"
        S40Screen.MessageTemplates -> "message_templates"
        S40Screen.MessageSettings -> "message_settings"
        S40Screen.ServiceCommands -> "service_commands"
        S40Screen.InstantMessaging -> "instant_messaging"
        S40Screen.VoiceMailbox -> "voice_mailbox"
        // Phase 2: Call Register
        is S40Screen.CallLogList -> "call_log_list"
        S40Screen.CallTimers -> "call_timers"
        S40Screen.DataCounters -> "data_counters"
        S40Screen.MessageLog -> "message_log"
        S40Screen.PositioningLog -> "positioning_log"
        // Phase 3: Top-level & remaining Settings
        S40Screen.GoToShortcuts -> "go_to_shortcuts"
        S40Screen.Dialer -> "dialer"
        S40Screen.ActiveCall -> "active_call"
        is S40Screen.TonePicker -> "tone_picker"
        S40Screen.BluetoothManager -> "bluetooth_manager"
        S40Screen.BluetoothPaired -> "bluetooth_paired"
        S40Screen.BluetoothSearch -> "bluetooth_search"
        S40Screen.WifiManager -> "wifi_manager"
        S40Screen.WifiNetworks -> "wifi_networks"
        S40Screen.WifiHotspot -> "wifi_hotspot"
        S40Screen.CallDivertSettings -> "call_divert_settings"
        S40Screen.CallBarringSettings -> "call_barring_settings"
        S40Screen.AccessCodesSettings -> "access_codes_settings"
        S40Screen.BootSettings -> "boot_settings"
        S40Screen.EmergencyAlertsHistory -> "emergency_alerts_history"
        // Phase 3: Gallery & File Manager
        is S40Screen.GalleryFolder -> "gallery_folder"
        is S40Screen.FileManagerFolder -> "file_manager_folder"
        is S40Screen.FileDetail -> "file_detail"
        is S40Screen.ImageEditor -> "image_editor"
        is S40Screen.Slideshow -> "slideshow"
        // Phase 3: Media
        S40Screen.MusicSongs -> "music_songs"
        S40Screen.Playlists -> "playlists"
        is S40Screen.PlaylistDetail -> "playlist_detail"
        S40Screen.VideoRecorder -> "video_recorder"
        is S40Screen.VideoPlayer -> "video_player"
        S40Screen.MusicPlayer -> "music_player"
        S40Screen.EqualizerSettings -> "equalizer_settings"
        S40Screen.FmRadio -> "fm_radio"
        S40Screen.RadioCountryPicker -> "radio_country_picker"
        S40Screen.VoiceRecorder -> "voice_recorder"
        // Phase 3: Organiser
        S40Screen.ToDoList -> "to_do_list"
        S40Screen.NotesList -> "notes_list"
        is S40Screen.NoteEdit -> "note_edit"
        S40Screen.CountdownTimer -> "countdown_timer"
        S40Screen.Stopwatch -> "stopwatch"
        // Phase 3: Applications & J2ME
        is S40Screen.AppCategory -> "app_category"
        is S40Screen.J2meRunner -> "j2me_runner"
        S40Screen.J2meInstaller -> "j2me_installer"
        S40Screen.J2meCompatReport -> "j2me_compat_report"
        is S40Screen.AppPermissionDetail -> "app_permission_detail"
        S40Screen.PermissionHistory -> "permission_history"
        // Phase 3: Browser
        is S40Screen.BrowserAddressBar -> "browser_address_bar"
        is S40Screen.WebBrowserView -> "web_browser_view"
        is S40Screen.BookmarksList -> "bookmarks_list"
        S40Screen.BrowserDownloads -> "browser_downloads"
        S40Screen.BrowserTabs -> "browser_tabs"
        S40Screen.BrowserPageInfo -> "browser_page_info"
        S40Screen.BrowserSettings -> "browser_settings"
    }

    fun setComposeRecipient(text: String) {
        recipientEditor.setText(text, recordUndo = true)
        syncEditorStates()
    }
    fun setTextBuffer(text: String) {
        syncBodyEditorMaxLength(currentScreen.value, candidateText = text)
        bodyEditor.setText(text, recordUndo = true)
        syncEditorStates()
        if (bodyEditor.wasLastEditTruncated()) {
            notifyCharLimitReached(bodyEditor.getMaxLength())
        }
    }

    fun activeBodyCharLimit(screen: S40Screen = currentScreen.value, candidateText: String = bodyEditor.snapshot().text): Int? =
        when (screen) {
            is S40Screen.NoteEdit -> com.example.engine.SmsMmsUtils.MAX_NOTE_CHARS
            is S40Screen.MessageCompose -> com.example.engine.SmsMmsUtils.maxBodyCharsForType(
                effectiveComposeType(screen.type),
                candidateText,
                settings.value.smsCharacterSupport
            )
            else -> null
        }

    private fun syncBodyEditorMaxLength(screen: S40Screen = currentScreen.value, candidateText: String = bodyEditor.snapshot().text) {
        bodyEditor.setMaxLength(activeBodyCharLimit(screen, candidateText))
        if (bodyEditor.wasLastEditTruncated()) {
            syncEditorStates()
        }
    }

    private fun notifyCharLimitReached(limit: Int?) {
        if (limit != null && limit > 0) {
            showToast("Character limit reached ($limit)", 1100L)
        }
    }

    fun setContactSearch(text: String) { _contactSearch.value = text }

    private fun syncEditorStates() {
        val bSnap = bodyEditor.snapshot()
        val rSnap = recipientEditor.snapshot()
        val aSnap = addressEditor.snapshot()
        _bodyEditorState.value = bSnap
        _recipientEditorState.value = rSnap
        _addressEditorState.value = aSnap
        _textBuffer.value = bSnap.text
        _composeRecipient.value = rSnap.text
        val scr = currentScreen.value
        if (scr is S40Screen.NoteEdit || scr is S40Screen.MessageCompose) {
            syncComposeOrNoteSoftkeys(scr)
        }
    }

    private fun syncComposeOrNoteSoftkeys(scr: S40Screen) {
        val (expectedLeft, expectedCenter, expectedRight) = when (scr) {
            is S40Screen.MessageCompose -> composeSoftkeys(scr)
            is S40Screen.NoteEdit -> Triple(scr.leftSoftLabel, scr.centerSoftLabel, rightSoftLabelFor(scr))
            else -> return
        }
        val curSk = NokiaNativeBridge.uiCurrentSoftkeys()
        if (curSk.left != expectedLeft || curSk.center != expectedCenter || curSk.right != expectedRight) {
            NokiaNativeBridge.uiReplaceTop(
                routeKey = s40OsRouteKey(scr),
                title = scr.title,
                leftSoft = expectedLeft,
                centerSoft = expectedCenter,
                rightSoft = expectedRight,
                itemCount = 0,
                initialIndex = _selectedIndex.value
            )
        }
    }

    private fun activeTextEditor(): NokiaTextEditor {
        val screen = currentScreen.value
        return when {
            screen is S40Screen.BrowserAddressBar -> addressEditor
            (screen is S40Screen.MessageCompose || screen is S40Screen.NoteEdit) && _composeFocusRecipient.value -> recipientEditor
            else -> bodyEditor
        }
    }

    fun buildTextEditorContextOptions(
        editor: NokiaTextEditor = activeTextEditor(),
        allowShare: Boolean = true,
        isSensitive: Boolean = false
    ): List<ContextOption> {
        val items = buildTextEditorOptions(
            state = editor.snapshot(),
            clipboardHasText = NokiaClipboard.hasText(),
            allowShare = allowShare,
            isSensitive = isSensitive
        )
        return items.map { opt ->
            ContextOption(opt.id.name.lowercase(Locale.US), opt.label) {
                executeTextEditorOption(opt.id, editor)
            }
        }
    }

    private fun executeTextEditorOption(id: TextEditorOptionId, editor: NokiaTextEditor) {
        when (id) {
            TextEditorOptionId.SELECT -> {
                editor.toggleSelectionMode()
                syncEditorStates()
                val msg = if (editor.snapshot().isSelectionMode) "Selection mode on" else "Selection cleared"
                showToast(msg, 900L)
                NokiaAccessibility.announce(msg)
            }
            TextEditorOptionId.SELECT_ALL -> {
                editor.selectAll()
                syncEditorStates()
                showToast("All selected", 800L)
                NokiaAccessibility.announce("All text selected")
            }
            TextEditorOptionId.COPY -> {
                val res = editor.copy(NokiaClipboard)
                showToast(if (res.isSuccess) "Copied" else res.message, 900L)
            }
            TextEditorOptionId.CUT -> {
                val res = editor.cut(NokiaClipboard)
                syncEditorStates()
                if (currentScreen.value is S40Screen.BrowserAddressBar) {
                    _browserAddressEditor.value = _browserAddressEditor.value.copy(text = editor.snapshot().text)
                }
                showToast(if (res.isSuccess) "Cut" else res.message, 900L)
            }
            TextEditorOptionId.PASTE -> {
                if (editor === bodyEditor) {
                    syncBodyEditorMaxLength(currentScreen.value, editor.snapshot().text + NokiaClipboard.readText().text)
                }
                val res = editor.paste(NokiaClipboard)
                syncEditorStates()
                if (currentScreen.value is S40Screen.BrowserAddressBar) {
                    _browserAddressEditor.value = _browserAddressEditor.value.copy(text = editor.snapshot().text)
                }
                if (res.isSuccess && editor.wasLastEditTruncated()) {
                    notifyCharLimitReached(editor.getMaxLength())
                } else {
                    showToast(if (res.isSuccess) "Pasted" else res.message, 900L)
                }
            }
            TextEditorOptionId.DELETE -> {
                if (editor.deleteSelection()) {
                    syncEditorStates()
                    if (currentScreen.value is S40Screen.BrowserAddressBar) {
                        _browserAddressEditor.value = _browserAddressEditor.value.copy(text = editor.snapshot().text)
                    }
                    showToast("Deleted", 800L)
                }
            }
            TextEditorOptionId.UNDO -> {
                if (editor.undo()) {
                    syncEditorStates()
                    if (currentScreen.value is S40Screen.BrowserAddressBar) {
                        _browserAddressEditor.value = _browserAddressEditor.value.copy(text = editor.snapshot().text)
                    }
                    showToast("Undone", 800L)
                }
            }
            TextEditorOptionId.REDO -> {
                if (editor.redo()) {
                    syncEditorStates()
                    if (currentScreen.value is S40Screen.BrowserAddressBar) {
                        _browserAddressEditor.value = _browserAddressEditor.value.copy(text = editor.snapshot().text)
                    }
                    showToast("Redone", 800L)
                }
            }
            TextEditorOptionId.SHARE -> {
                val snap = editor.snapshot()
                val text = if (snap.hasSelection) snap.selectedText else snap.text
                val scr = currentScreen.value
                val shareTitle = if (scr is S40Screen.NoteEdit) scr.initialTitle.ifBlank { "Untitled" } else "Share"
                val res = NokiaShare.shareText(text, title = shareTitle)
                if (!res.isSuccess) showToast(res.message, 1000L)
            }
            else -> Unit
        }
    }

    fun onBrowserSelectionAndCaretUpdate(hasSelection: Boolean, selectedText: String, isEditable: Boolean, linkHref: String) {
        NokiaBrowserFacade.updateSelectionAndCaretState(hasSelection, selectedText, isEditable, linkHref)
    }

    fun onBrowserPointerHoverResult(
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
        NokiaBrowserFacade.updatePointerHoverFromDom(
            tag = tag,
            label = label,
            href = href,
            isEditable = isEditable,
            rectX = rectX,
            rectY = rectY,
            rectW = rectW,
            rectH = rectH,
            isInteractive = isInteractive
        )
    }

    fun onBrowserSelectionReadResult(selectedText: String) {
        val action = pendingSelectionAction
        pendingSelectionAction = null
        action?.invoke(selectedText)
    }

    fun requestBrowserCopySelectedText() {
        val cached = NokiaBrowserFacade.selectionState.value.selectedText
        if (cached.isNotEmpty()) {
            val res = NokiaClipboard.copySelected(cached)
            showToast(if (res.isSuccess) "Selection copied" else res.message, 1000L)
            return
        }
        pendingSelectionAction = { live ->
            val res = NokiaClipboard.copySelected(live)
            showToast(if (res.isSuccess) "Selection copied" else res.message, 1000L)
        }
        _browserReadSelectionEvent.value += 1
    }

    fun requestBrowserShareSelectedText() {
        val cached = NokiaBrowserFacade.selectionState.value.selectedText
        if (cached.isNotEmpty()) {
            val res = NokiaShare.shareText(cached, title = "Selected text")
            if (!res.isSuccess) showToast(res.message, 1000L)
            return
        }
        pendingSelectionAction = { live ->
            val res = NokiaShare.shareText(live, title = "Selected text")
            if (!res.isSuccess) showToast(res.message, 1000L)
        }
        _browserReadSelectionEvent.value += 1
    }

    fun requestBrowserCopyUrl(url: String = _browserUrl.value) {
        val res = NokiaClipboard.copyUrl(url)
        showToast(if (res.isSuccess) "Link copied" else res.message, 1000L)
    }

    fun requestBrowserShareUrl(url: String = _browserUrl.value, title: String = "Link") {
        val res = NokiaShare.shareUrl(url, title = title)
        if (!res.isSuccess) showToast(res.message, 1000L)
    }

    fun openShareSheet(request: com.example.platform.ShareRequest) {
        wakeScreen()
        _shareSheetPickingContact.value = false
        _shareSheetIdx.value = 0
        _shareSheetRequest.value = request
    }

    fun closeShareSheet() {
        _shareSheetPickingContact.value = false
        _shareSheetIdx.value = 0
        _shareSheetRequest.value = null
    }

    fun backShareSheetToTargets() {
        _shareSheetPickingContact.value = false
        _shareSheetIdx.value = 0
    }

    fun setShareSheetIdx(idx: Int) {
        _shareSheetIdx.value = idx
    }

    fun executeShareTarget(target: com.example.platform.ShareTarget) {
        val req = _shareSheetRequest.value ?: return
        val payload = req.toPlainPayload().trim()
        when (target) {
            com.example.platform.ShareTarget.MESSAGE_SMS -> {
                closeShareSheet()
                if (req.filePath.isNotBlank() && FileStorageEngine.isRealFilePath(req.filePath)) {
                    navigateTo(
                        S40Screen.MessageCompose(
                            type = "MMS",
                            initialBody = payload.ifBlank { req.fileName },
                            initialSubject = req.title.ifBlank { req.fileName },
                            initialAttachmentPath = req.filePath,
                            initialAttachmentName = req.fileName,
                            initialAttachmentMime = req.mimeType,
                            initialAttachmentSizeKb = req.fileSizeKb
                        )
                    )
                } else {
                    navigateTo(S40Screen.MessageCompose(type = "SMS", initialBody = payload))
                }
            }
            com.example.platform.ShareTarget.CONTACT_SMS -> {
                if (contacts.value.isEmpty()) {
                    showToast("No contacts saved")
                    return
                }
                _shareSheetPickingContact.value = true
                _shareSheetIdx.value = 0
            }
            com.example.platform.ShareTarget.EMAIL -> {
                closeShareSheet()
                val hasAttachment = req.filePath.isNotBlank() && FileStorageEngine.isRealFilePath(req.filePath)
                navigateTo(
                    S40Screen.MessageCompose(
                        type = "EMAIL",
                        initialSubject = req.title.ifBlank { "Shared from Nokia" },
                        initialBody = payload,
                        initialAttachmentPath = if (hasAttachment) req.filePath else "",
                        initialAttachmentName = req.fileName,
                        initialAttachmentMime = req.mimeType,
                        initialAttachmentSizeKb = req.fileSizeKb
                    )
                )
            }
            com.example.platform.ShareTarget.NOTES -> {
                closeShareSheet()
                val noteBody = payload.ifBlank { req.title }
                saveNote(
                    NoteEntity(
                        title = req.title.ifBlank { "Shared note" }.take(40),
                        body = noteBody,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                showToast("Saved to Notes")
            }
            com.example.platform.ShareTarget.COPY -> {
                closeShareSheet()
                val toCopy = payload.ifBlank { req.filePath.ifBlank { req.fileName.ifBlank { req.title } } }
                val res = NokiaClipboard.copyText(toCopy, label = req.title.ifBlank { "Share" })
                showToast(if (res.isSuccess) "Copied" else res.message, 1000L)
            }
            com.example.platform.ShareTarget.BLUETOOTH -> {
                closeShareSheet()
                _pendingBluetoothShare.value = req
                refreshBluetoothDevices()
                val ctx = getApplication<Application>()
                val btAvailable = com.example.platform.NokiaBluetoothController.isAvailable(ctx)
                val btOnNow = if (btAvailable) {
                    com.example.platform.NokiaBluetoothController.isEnabled(ctx)
                } else {
                    settings.value.bluetoothOn
                }
                if (!btOnNow) {
                    showToast("Turn on Bluetooth to send")
                    navigateTo(S40Screen.BluetoothManager)
                } else {
                    val itemLabel = req.title.ifBlank { req.fileName.ifBlank { "Item" } }
                    showToast("Select device or Send: $itemLabel")
                    navigateTo(S40Screen.BluetoothPaired)
                }
            }
        }
    }

    fun shareToContact(contact: ContactEntity) {
        val req = _shareSheetRequest.value ?: return
        val payload = req.toPlainPayload().trim()
        closeShareSheet()
        if (req.filePath.isNotBlank() && FileStorageEngine.isRealFilePath(req.filePath)) {
            navigateTo(
                S40Screen.MessageCompose(
                    type = "MMS",
                    initialRecipient = contact.phone,
                    initialBody = payload.ifBlank { req.fileName },
                    initialSubject = req.title.ifBlank { req.fileName },
                    initialAttachmentPath = req.filePath,
                    initialAttachmentName = req.fileName,
                    initialAttachmentMime = req.mimeType,
                    initialAttachmentSizeKb = req.fileSizeKb
                )
            )
        } else {
            navigateTo(
                S40Screen.MessageCompose(
                    type = "SMS",
                    initialRecipient = contact.phone,
                    initialBody = payload
                )
            )
        }
    }

    fun requestBrowserPasteIntoPage() {
        val res = NokiaClipboard.pasteText()
        if (!res.isSuccess) {
            showToast(res.message, 1000L)
            return
        }
        _browserPastePageEvent.value = (_browserPastePageEvent.value.first + 1) to res.text
        showToast("Pasted into page", 900L)
    }

    fun toggleBrowserPointerMode() {
        val active = NokiaBrowserFacade.togglePointerMode()
        showToast(if (active) "Pointer mode ON" else "Pointer mode OFF", 900L)
        NokiaAccessibility.announce(if (active) "Browser pointer mode enabled" else "Browser scroll mode enabled")
        if (active) _browserInspectPointerEvent.value += 1
    }

    fun openBrowserLinkContextMenu(href: String, label: String) {
        if (href.isBlank()) return
        setContextMenu(
            listOf(
                ContextOption("open_lnk", "Open link") { setBrowserUrl(href) },
                ContextOption("copy_lnk", "Copy Link") { requestBrowserCopyUrl(href) },
                ContextOption("share_lnk", "Share Link") { requestBrowserShareUrl(href, label.ifBlank { "Link" }) }
            )
        )
    }
    fun setBrowserUrl(url: String) {
        val normalized = NokiaBrowserFacade.normalizeInput(url, settings.value)
        _browserUrl.value = normalized
        _browserLoadUrlEvent.value = (_browserLoadUrlEvent.value.first + 1) to normalized
        NokiaBrowserFacade.clearFocus()
        NokiaBrowserFacade.updateSelectionAndCaretState(false, "", false, "")
        NokiaBrowserFacade.onNavigationUpdate(url = normalized, isLoading = true)
        logHistory(normalized)
    }
    fun syncCurrentBrowserUrl(url: String) {
        if ((url.startsWith("https://") || url.startsWith("http://")) && url != _browserUrl.value) {
            _browserUrl.value = url
        }
    }
    fun setDialogInput(text: String) {
        wakeScreen()
        val cap = _dialog.value?.maxLength
        if (cap != null && cap > 0 && text.length > cap) {
            _dialogInput.value = text.take(cap)
            notifyCharLimitReached(cap)
        } else {
            _dialogInput.value = text
        }
    }
    fun setContextMenu(options: List<ContextOption>) {
        _contextMenuParent.value = null
        _contextSoftkeys.value = null
        _contextMenu.value = options
        _contextMenuIdx.value = 0
        NokiaNativeBridge.uiOpenContextMenu(options.size, 0)
    }
    fun setContextSubMenu(
        options: List<ContextOption>,
        initialIdx: Int = 0,
        softkeys: Triple<String, String, String> = Triple("Back", "Apply", "Cancel")
    ) {
        val parent = _contextMenu.value.takeIf { it.isNotEmpty() }?.let { it to _contextMenuIdx.value }
            ?: pendingContextParent
        if (parent != null) {
            _contextMenuParent.value = parent
        }
        val clamped = if (options.isEmpty()) 0 else initialIdx.coerceIn(0, options.lastIndex)
        _contextSoftkeys.value = softkeys
        _contextMenu.value = options
        _contextMenuIdx.value = clamped
        NokiaNativeBridge.uiOpenContextMenu(options.size, clamped)
    }
    fun popContextSubMenu(): Boolean {
        val parent = _contextMenuParent.value ?: return false
        _contextMenuParent.value = null
        _contextSoftkeys.value = null
        _contextMenu.value = parent.first
        val idx = if (parent.first.isEmpty()) 0 else parent.second.coerceIn(0, parent.first.lastIndex)
        _contextMenuIdx.value = idx
        NokiaNativeBridge.uiOpenContextMenu(parent.first.size, idx)
        return true
    }
    fun closeContextMenu() {
        _contextMenu.value = emptyList()
        _contextMenuIdx.value = 0
        _contextMenuParent.value = null
        _contextSoftkeys.value = null
        NokiaNativeBridge.uiCloseContextMenu()
    }
    fun executeContextOption(index: Int) {
        val opts = _contextMenu.value
        if (opts.isEmpty()) return
        val safeIdx = index.coerceIn(0, opts.lastIndex)
        val chosen = opts.getOrNull(safeIdx) ?: return
        pendingContextParent = opts to safeIdx
        closeContextMenu()
        try {
            chosen.action()
        } finally {
            pendingContextParent = null
        }
    }
    fun moveSimPicker(delta: Int) {
        val cur = _simPickerPrompt.value ?: return
        if (cur.options.isEmpty()) return
        val next = (cur.selectedIndex + delta + cur.options.size) % cur.options.size
        _simPickerPrompt.value = cur.copy(selectedIndex = next)
    }
    fun selectSimPickerOption(index: Int) {
        val cur = _simPickerPrompt.value ?: return
        val chosen = cur.options.getOrNull(index.coerceIn(0, cur.options.lastIndex)) ?: return
        _simPickerPrompt.value = null
        cur.onConfirm(chosen)
    }
    fun dismissSimPicker() { _simPickerPrompt.value = null }
    fun setDialogTimeAmPm(period: String) {
        wakeScreen()
        _dialogTimeAmPm.value = if (period.equals("PM", ignoreCase = true)) "PM" else "AM"
    }
    fun toggleDialogTimeAmPm() {
        wakeScreen()
        _dialogTimeAmPm.value = if (_dialogTimeAmPm.value.equals("AM", ignoreCase = true)) "PM" else "AM"
    }
    fun showDialog(dialog: S40Dialog) {
        if (dialog.isInput) {
            val type = dialog.resolvedInputType()
            _inputMode.value = type.defaultMode()
            lastTapKey = null
            lastTapTime = 0L
            lastTapCount = 0
            if (dialog.isTimeInput || type == com.example.engine.NokiaInputType.TIME) {
                val (formatted, period) = split24hToDialogTime(dialog.inputInitial, dialog.is24hTime)
                _dialogInput.value = formatted
                _dialogTimeAmPm.value = period
            } else if (type == com.example.engine.NokiaInputType.DATE) {
                _dialogInput.value = type.formatDigits(dialog.inputInitial)
            } else {
                val cap = dialog.maxLength
                _dialogInput.value = if (cap != null && cap > 0) dialog.inputInitial.take(cap) else dialog.inputInitial
            }
        } else {
            _dialogInput.value = dialog.inputInitial
        }
        _dialog.value = dialog
        NokiaNativeBridge.uiOpenDialog(dialog.isConfirm, dialog.confirmOnRight, dialog.title)
    }
    fun dismissDialog() {
        _symbolPicker.value = null
        val d = _dialog.value
        _dialog.value = null
        NokiaNativeBridge.uiCloseDialog()
        d?.onDismiss?.invoke()
    }
    fun confirmDialog() {
        _symbolPicker.value = null
        val d = _dialog.value ?: return
        val inputVal = _dialogInput.value
        if (d.isTimeInput) {
            val normalized = normalizeTimeInputTo24h(inputVal, d.is24hTime, _dialogTimeAmPm.value)
            if (normalized == null) {
                showToast(if (d.is24hTime) "Use HH:mm (00:00–23:59)" else "Use hh:mm (01:00–12:59)")
                return
            }
            _dialog.value = null
            NokiaNativeBridge.uiCloseDialog()
            d.onConfirmText?.invoke(normalized)
            return
        }
        _dialog.value = null
        NokiaNativeBridge.uiCloseDialog()
        if (d.isInput) d.onConfirmText?.invoke(inputVal) else d.onConfirm?.invoke()
    }

    override fun showToast(text: String) {
        showToast(text, 2000L)
    }

    fun showToast(text: String, durationMs: Long = 2000L) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            _toast.value = text
            toastJob?.cancel()
            toastJob = launch {
                delay(durationMs)
                _toast.value = null
            }
        }
    }

    // Main hardware key handler
    fun onKeyPress(key: S40Key) {
        if (key == S40Key.DPAD_UP) {
            torchHoldLocked = false
        }
        NokiaNativeBridge.pushKey(key, true)
        _lastPressedKey.value = key
        viewModelScope.launch {
            delay(140L)
            if (_lastPressedKey.value == key) _lastPressedKey.value = null
        }

        val st = settings.value
        soundEngine.playKeyTone(
            key = key,
            level = st.effectiveKeypadTone,
            vibrateHint = st.hapticFeedback && !st.batterySaver
        )

        // Boot/Off handling (supports background Nokia OS RTC alarm wake-up & Switch-on confirmation!)
        if (_bootState.value == S40BootState.OFF) {
            if (_powerOffAlarmBootPrompt.value) {
                when (key) {
                    S40Key.SOFT_LEFT, S40Key.SELECT -> respondPowerOffAlarmBootPrompt(switchOn = true)
                    S40Key.SOFT_RIGHT, S40Key.END_POWER -> respondPowerOffAlarmBootPrompt(switchOn = false)
                    else -> Unit
                }
                return
            }
            if (_ringingAlarm.value != null) {
                when (key) {
                    S40Key.SOFT_LEFT, S40Key.END_POWER -> stopRingingAlarm()
                    S40Key.SOFT_RIGHT, S40Key.SELECT -> snoozeRingingAlarm(settings.value.alarmSnoozeMinutes)
                    else -> Unit
                }
                return
            }
            when (key) {
                S40Key.STAR -> startBootSequence(forceRecovery = true)
                S40Key.END_POWER -> startBootSequence()
                else -> Unit
            }
            return
        }
        if (_bootState.value == S40BootState.BOOTING) {
            if (key == S40Key.STAR) {
                startBootSequence(forceRecovery = true)
            } else if (key != S40Key.END_POWER) {
                skipBoot()
            }
            return
        }
        if (_bootState.value == S40BootState.SHUTTING_DOWN) return

        // Wake screen off / Always-on display cleanly on first key press (including Power key)
        val wasSleeping = _isScreenSaverActive.value
        wakeScreen()
        if (wasSleeping) {
            return
        }

        // Alarm ringing overlay: Left softkey / End key = Stop, Right softkey / Center OK = Snooze
        if (_ringingAlarm.value != null) {
            when (key) {
                S40Key.SOFT_LEFT, S40Key.END_POWER -> stopRingingAlarm()
                S40Key.SOFT_RIGHT, S40Key.SELECT -> snoozeRingingAlarm(settings.value.alarmSnoozeMinutes)
                else -> Unit
            }
            return
        }

        // Emergency alert active overlay
        if (_activeEmergencyAlert.value != null) {
            dismissEmergencyAlert()
            return
        }

        // Nokia S40 Java package installer overlay (Installing -> Done with Open / Close)
        val activeInstall = _installOverlay.value
        if (activeInstall != null) {
            when (activeInstall.stage) {
                InstallStage.INSTALLING -> Unit
                InstallStage.DONE -> when (key) {
                    S40Key.SOFT_LEFT, S40Key.SELECT -> openInstalledAppFromOverlay()
                    S40Key.SOFT_RIGHT, S40Key.END_POWER -> dismissInstallOverlay()
                    else -> Unit
                }
                InstallStage.ERROR -> when (key) {
                    S40Key.SOFT_LEFT, S40Key.SELECT, S40Key.SOFT_RIGHT, S40Key.END_POWER -> dismissInstallOverlay()
                    else -> Unit
                }
            }
            return
        }

        // Permission bottom sheet (Left softkey = Allow, Center OK = Only this time for Camera/Mic/Location, Right softkey = Deny)
        val activePerm = _pendingPermission.value
        if (activePerm != null) {
            when (key) {
                S40Key.SOFT_LEFT -> {
                    _selectedPermissionIdx.value = 0
                    respondPermission(PermissionDecision.WHILE_USING)
                }
                S40Key.SELECT -> {
                    _selectedPermissionIdx.value = 0
                    val chosen = if (PermissionManager.supportsOneTime(activePerm.permission)) {
                        PermissionDecision.ONLY_THIS_TIME
                    } else {
                        PermissionDecision.WHILE_USING
                    }
                    respondPermission(chosen)
                }
                S40Key.SOFT_RIGHT, S40Key.END_POWER -> {
                    _selectedPermissionIdx.value = 0
                    respondPermission(PermissionDecision.DONT_ALLOW)
                }
                else -> Unit
            }
            return
        }

        // USB connection bottom sheet (Left softkey / OK = File storage, Right softkey = Charge only)
        if (_usbPromptVisible.value) {
            when (key) {
                S40Key.SOFT_LEFT, S40Key.SELECT -> respondUsbPrompt(fileStorage = true)
                S40Key.SOFT_RIGHT, S40Key.END_POWER -> respondUsbPrompt(fileStorage = false)
                else -> Unit
            }
            return
        }

        // Native Nokia S40 OS Share Sheet (targets & contact picker)
        if (_shareSheetRequest.value != null) {
            val picking = _shareSheetPickingContact.value
            val maxSize = if (picking) contacts.value.size else com.example.platform.ShareTarget.entries.size
            when (key) {
                S40Key.DPAD_UP -> if (maxSize > 0) {
                    _shareSheetIdx.value = (_shareSheetIdx.value - 1 + maxSize) % maxSize
                }
                S40Key.DPAD_DOWN -> if (maxSize > 0) {
                    _shareSheetIdx.value = (_shareSheetIdx.value + 1) % maxSize
                }
                S40Key.SOFT_LEFT, S40Key.SELECT -> {
                    if (picking) {
                        val c = contacts.value.getOrNull(_shareSheetIdx.value.coerceIn(0, (contacts.value.size - 1).coerceAtLeast(0)))
                        if (c != null) shareToContact(c)
                    } else {
                        val targets = com.example.platform.ShareTarget.entries
                        val t = targets.getOrNull(_shareSheetIdx.value.coerceIn(0, targets.lastIndex))
                        if (t != null) executeShareTarget(t)
                    }
                }
                S40Key.SOFT_RIGHT, S40Key.END_POWER -> {
                    if (picking) backShareSheetToTargets() else closeShareSheet()
                }
                else -> Unit
            }
            return
        }

        // Authentic Nokia S40 2-tab [Emoji] [Symbol] grid picker overlay (above dialogs & textareas)
        val activeSymbolPicker = _symbolPicker.value
        if (activeSymbolPicker != null) {
            val nav = NokiaNativeBridge.inputSymbolPickerHandleKey(
                activeTab = activeSymbolPicker.activeTab,
                inTabBar = activeSymbolPicker.inTabBar,
                selectedIndex = activeSymbolPicker.selectedIndex,
                key = key
            )
            when (nav.action) {
                NokiaNativeBridge.SymbolPickerAction.CLOSE -> {
                    _symbolPicker.value = null
                }
                NokiaNativeBridge.SymbolPickerAction.UPDATE -> {
                    _symbolPicker.value = activeSymbolPicker.copy(
                        activeTab = nav.activeTab,
                        inTabBar = nav.inTabBar,
                        selectedIndex = nav.selectedIndex
                    )
                }
                NokiaNativeBridge.SymbolPickerAction.INSERT -> {
                    val palette = if (nav.activeTab == NokiaNativeBridge.SYMBOL_TAB_SYMBOL) {
                        InputEngine.commonSymbols
                    } else {
                        InputEngine.emojiPalette
                    }
                    val chosen = palette.getOrNull(nav.selectedIndex)
                    _symbolPicker.value = null
                    if (!chosen.isNullOrEmpty()) {
                        activeSymbolPicker.onInsert(chosen)
                    }
                }
                NokiaNativeBridge.SymbolPickerAction.NONE -> Unit
            }
            return
        }

        // Modal dialog overlay (with full physical keypad input support for isInput / isTimeInput prompts)
        val activeDialog = _dialog.value
        if (activeDialog != null) {
            if (activeDialog.isTimeInput) {
                when (key) {
                    S40Key.SOFT_LEFT, S40Key.SELECT, S40Key.CALL -> confirmDialog()
                    S40Key.END_POWER -> dismissDialog()
                    S40Key.SOFT_RIGHT -> {
                        val cur = _dialogInput.value
                        if (cur.isEmpty()) {
                            dismissDialog()
                        } else if (cur.endsWith(":")) {
                            _dialogInput.value = cur.dropLast(2)
                        } else {
                            _dialogInput.value = cur.dropLast(1)
                        }
                    }
                    S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                    S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                        val digits = (_dialogInput.value.filter { it.isDigit() } + key.label).take(4)
                        _dialogInput.value = if (digits.length > 2) {
                            "${digits.substring(0, 2)}:${digits.substring(2)}"
                        } else {
                            digits
                        }
                    }
                    S40Key.DPAD_UP -> {
                        if (!activeDialog.is24hTime) setDialogTimeAmPm("AM")
                    }
                    S40Key.DPAD_DOWN -> {
                        if (!activeDialog.is24hTime) setDialogTimeAmPm("PM")
                    }
                    S40Key.DPAD_LEFT, S40Key.DPAD_RIGHT, S40Key.HASH, S40Key.STAR -> {
                        if (!activeDialog.is24hTime) toggleDialogTimeAmPm()
                    }
                }
            } else if (activeDialog.isInput) {
                val inputType = activeDialog.resolvedInputType()
                val isDateDialog = inputType == com.example.engine.NokiaInputType.DATE
                val isPhoneDialog = inputType == com.example.engine.NokiaInputType.PHONE
                val isNumericDialog = inputType.isNumericOnly
                val lbl = activeDialog.inputLabel.lowercase(Locale.US)
                when (key) {
                    S40Key.SOFT_LEFT, S40Key.SELECT, S40Key.CALL -> confirmDialog()
                    S40Key.END_POWER -> dismissDialog()
                    S40Key.SOFT_RIGHT -> {
                        val cur = _dialogInput.value
                        if (cur.isNotEmpty()) {
                            _dialogInput.value = if (isDateDialog && cur.endsWith("/") && cur.length >= 2) {
                                cur.dropLast(2)
                            } else {
                                cur.dropLast(1)
                            }
                        } else {
                            dismissDialog()
                        }
                    }
                    S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                    S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                        when {
                            isDateDialog -> {
                                val nextDigits = (_dialogInput.value.filter { it.isDigit() } + key.label).take(8)
                                _dialogInput.value = inputType.formatDigits(nextDigits)
                            }
                            isNumericDialog -> {
                                setDialogInput(_dialogInput.value + key.label)
                            }
                            else -> {
                                val mode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                                val next = applyMultiTap(_dialogInput.value, key, mode)
                                setDialogInput(next)
                            }
                        }
                    }
                    S40Key.STAR -> {
                        lastTapKey = null
                        when {
                            isDateDialog -> Unit // Auto-inserts '/' as digits are typed
                            lbl.contains("hh:mm") || lbl.contains("time") -> setDialogInput(_dialogInput.value + ":")
                            isPhoneDialog -> setDialogInput(_dialogInput.value + "+")
                            isNumericDialog -> Unit
                            inputType == com.example.engine.NokiaInputType.EMAIL -> {
                                val cur = _dialogInput.value
                                setDialogInput(if (cur.endsWith("@")) cur.dropLast(1) + "." else cur + "@")
                            }
                            inputType == com.example.engine.NokiaInputType.URL -> {
                                setDialogInput(_dialogInput.value + ".")
                            }
                            else -> {
                                openSymbolPicker { chosen -> setDialogInput(_dialogInput.value + chosen) }
                            }
                        }
                    }
                    S40Key.HASH -> {
                        when {
                            isPhoneDialog -> _dialogInput.value += "#"
                            !inputType.allowsModeSwitch -> Unit // Never switch numeric/date/PIN fields to Abc
                            else -> {
                                lastTapKey = null
                                _inputMode.value = when (_inputMode.value) {
                                    TextInputMode.ABC_TITLE -> TextInputMode.ABC_LOWER
                                    TextInputMode.ABC_LOWER -> TextInputMode.ABC_UPPER
                                    TextInputMode.ABC_UPPER -> TextInputMode.NUMERIC
                                    else -> TextInputMode.ABC_TITLE
                                }
                            }
                        }
                    }
                    else -> Unit
                }
            } else {
                val uiKey = when (key) {
                    S40Key.SOFT_LEFT -> NokiaNativeBridge.UiKey.SOFT_LEFT
                    S40Key.SOFT_RIGHT -> NokiaNativeBridge.UiKey.SOFT_RIGHT
                    S40Key.SELECT -> NokiaNativeBridge.UiKey.SELECT
                    S40Key.END_POWER -> NokiaNativeBridge.UiKey.END_POWER
                    else -> NokiaNativeBridge.UiKey.NONE
                }
                if (NokiaNativeBridge.uiActiveOverlay() != NokiaNativeBridge.UiOverlayType.DIALOG) {
                    NokiaNativeBridge.uiOpenDialog(activeDialog.isConfirm, activeDialog.confirmOnRight, activeDialog.title)
                }
                when (NokiaNativeBridge.uiHandleOverlayKey(uiKey).type) {
                    NokiaNativeBridge.UiActionType.CONFIRM_DIALOG -> confirmDialog()
                    NokiaNativeBridge.UiActionType.DISMISS_OVERLAY -> dismissDialog()
                    else -> Unit
                }
            }
            return
        }

        // Recovery / Crash Recovery Console key handling (classic S40 D-pad & softkeys)
        if (_bootState.value == S40BootState.RECOVERY || _bootState.value == S40BootState.CRASH_RECOVERY) {
            val isCrashMode = _bootState.value == S40BootState.CRASH_RECOVERY
            val count = if (isCrashMode) 4 else 7
            if (_recoveryDiagnosticText.value != null) {
                if (key == S40Key.SOFT_RIGHT || key == S40Key.SELECT || key == S40Key.SOFT_LEFT || key == S40Key.END_POWER) {
                    _recoveryDiagnosticText.value = null
                }
                return
            }
            when (key) {
                S40Key.DPAD_UP -> _recoverySelectedIdx.value = (_recoverySelectedIdx.value - 1 + count) % count
                S40Key.DPAD_DOWN -> _recoverySelectedIdx.value = (_recoverySelectedIdx.value + 1) % count
                S40Key.SELECT, S40Key.SOFT_LEFT -> executeRecoveryOption(_recoverySelectedIdx.value.coerceIn(0, count - 1))
                S40Key.SOFT_RIGHT, S40Key.END_POWER -> {
                    BootCrashManager.clearCrashState(getApplication())
                    startBootSequence(ignoreCrashOnce = true, forceFastBoot = isCrashMode)
                }
                S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7 -> {
                    val idx = (key.label.toIntOrNull() ?: 1) - 1
                    if (idx in 0 until count) {
                        _recoverySelectedIdx.value = idx
                        executeRecoveryOption(idx)
                    }
                }
                else -> Unit
            }
            return
        }

        // Nokia Dual SIM stacked picker overlay (Up/Down choose SIM 1 / SIM 2, OK dials/sends)
        val simPicker = _simPickerPrompt.value
        if (simPicker != null) {
            when (key) {
                S40Key.DPAD_UP -> moveSimPicker(-1)
                S40Key.DPAD_DOWN -> moveSimPicker(1)
                S40Key.NUM_1 -> selectSimPickerOption(0)
                S40Key.NUM_2 -> if (simPicker.options.size > 1) selectSimPickerOption(1)
                S40Key.SELECT, S40Key.SOFT_LEFT, S40Key.CALL -> selectSimPickerOption(simPicker.selectedIndex)
                S40Key.SOFT_RIGHT -> dismissSimPicker()
                S40Key.END_POWER -> {
                    dismissSimPicker()
                    goHomeStandby()
                }
                else -> Unit
            }
            return
        }

        // Context options menu overlay (backed by pure C++20 NokiaUiEngine)
        if (_contextMenu.value.isNotEmpty()) {
            if (key == S40Key.SOFT_LEFT && _contextMenuParent.value != null) {
                popContextSubMenu()
                return
            }
            val opts = _contextMenu.value
            val uiKey = when (key) {
                S40Key.DPAD_UP -> NokiaNativeBridge.UiKey.UP
                S40Key.DPAD_DOWN -> NokiaNativeBridge.UiKey.DOWN
                S40Key.SELECT -> NokiaNativeBridge.UiKey.SELECT
                S40Key.SOFT_LEFT -> NokiaNativeBridge.UiKey.SOFT_LEFT
                S40Key.SOFT_RIGHT -> NokiaNativeBridge.UiKey.SOFT_RIGHT
                S40Key.END_POWER -> NokiaNativeBridge.UiKey.END_POWER
                else -> NokiaNativeBridge.UiKey.NONE
            }
            if (NokiaNativeBridge.uiActiveOverlay() != NokiaNativeBridge.UiOverlayType.CONTEXT_MENU ||
                NokiaNativeBridge.uiContextMenuCount() != opts.size
            ) {
                NokiaNativeBridge.uiOpenContextMenu(opts.size, _contextMenuIdx.value.coerceIn(0, opts.lastIndex))
            }
            val res = NokiaNativeBridge.uiHandleOverlayKey(uiKey)
            when (res.type) {
                NokiaNativeBridge.UiActionType.SELECTION_CHANGED -> _contextMenuIdx.value = res.selectedIndex
                NokiaNativeBridge.UiActionType.SELECT_CONTEXT_OPTION -> {
                    val safeIdx = res.selectedIndex.coerceIn(0, opts.lastIndex)
                    val chosen = opts.getOrNull(safeIdx)
                    pendingContextParent = opts to safeIdx
                    _contextMenu.value = emptyList()
                    _contextMenuIdx.value = 0
                    _contextMenuParent.value = null
                    _contextSoftkeys.value = null
                    try {
                        chosen?.action?.invoke()
                    } finally {
                        pendingContextParent = null
                    }
                }
                NokiaNativeBridge.UiActionType.DISMISS_OVERLAY -> {
                    _contextMenu.value = emptyList()
                    _contextMenuIdx.value = 0
                    _contextMenuParent.value = null
                    _contextSoftkeys.value = null
                }
                NokiaNativeBridge.UiActionType.GO_STANDBY -> goHomeStandby()
                else -> Unit
            }
            return
        }

        // Active Call overlay (Classic Nokia S40: physical red END_POWER ends call, no on-screen red circle)
        _inCall.value?.let { call ->
            when (key) {
                S40Key.END_POWER -> endCall()
                S40Key.SOFT_LEFT -> openInCallOptionsMenu()
                S40Key.SELECT -> {
                    if (call.participants.size > 1 && !call.isConference) {
                        swapCalls()
                    } else {
                        _inCall.value = call.copy(isMuted = !call.isMuted)
                    }
                }
                S40Key.SOFT_RIGHT -> {
                    if (call.dtmfBuffer.isNotEmpty()) {
                        _inCall.value = call.copy(dtmfBuffer = NokiaNativeBridge.telBackspaceDtmfDigit(call.dtmfBuffer))
                    } else {
                        _inCall.value = call.copy(isSpeaker = !call.isSpeaker)
                    }
                }
                S40Key.CALL -> {
                    if (call.participants.size > 1 && !call.isConference) {
                        swapCalls()
                    }
                }
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                S40Key.STAR, S40Key.HASH -> {
                    val ch = when (key) {
                        S40Key.NUM_0 -> '0'
                        S40Key.NUM_1 -> '1'
                        S40Key.NUM_2 -> '2'
                        S40Key.NUM_3 -> '3'
                        S40Key.NUM_4 -> '4'
                        S40Key.NUM_5 -> '5'
                        S40Key.NUM_6 -> '6'
                        S40Key.NUM_7 -> '7'
                        S40Key.NUM_8 -> '8'
                        S40Key.NUM_9 -> '9'
                        S40Key.STAR -> '*'
                        S40Key.HASH -> '#'
                        else -> '0'
                    }
                    val nextBuf = NokiaNativeBridge.telAppendDtmfDigit(call.dtmfBuffer, ch)
                    _inCall.value = call.copy(dtmfBuffer = nextBuf)
                    soundEngine.playDtmfTone(ch)
                }
                else -> Unit
            }
            return
        }

        // Keyguard locked state (classic Nokia S40: emergency numbers like 112/100/101/102/108 can still be dialed!)
        if (_keyguardLocked.value) {
            val digit = when (key) {
                S40Key.NUM_0 -> '0'
                S40Key.NUM_1 -> '1'
                S40Key.NUM_2 -> '2'
                S40Key.NUM_3 -> '3'
                S40Key.NUM_4 -> '4'
                S40Key.NUM_5 -> '5'
                S40Key.NUM_6 -> '6'
                S40Key.NUM_7 -> '7'
                S40Key.NUM_8 -> '8'
                S40Key.NUM_9 -> '9'
                else -> null
            }
            when {
                key == S40Key.SOFT_LEFT -> {
                    menuPressedAt = System.currentTimeMillis()
                    _lockedEmergencyBuffer.value = ""
                }
                key == S40Key.STAR && System.currentTimeMillis() - menuPressedAt < 2500L -> {
                    _lockedEmergencyBuffer.value = ""
                    unlockKeypadWithSecurityCheck()
                }
                digit != null -> {
                    val next = (_lockedEmergencyBuffer.value + digit).takeLast(6)
                    _lockedEmergencyBuffer.value = next
                }
                key == S40Key.SOFT_RIGHT && _lockedEmergencyBuffer.value.isNotEmpty() -> {
                    _lockedEmergencyBuffer.value = _lockedEmergencyBuffer.value.dropLast(1)
                }
                (key == S40Key.CALL || key == S40Key.SELECT) && _lockedEmergencyBuffer.value.isNotEmpty() -> {
                    val candidate = _lockedEmergencyBuffer.value
                    _lockedEmergencyBuffer.value = ""
                    if (NokiaNativeBridge.telIsEmergency(candidate)) {
                        placeCall(candidate)
                    }
                }
                else -> Unit
            }
            return
        }

        // J2ME Runner gets direct key routing
        val screen = currentScreen.value
        if (screen is S40Screen.J2meRunner) {
            when (key) {
                S40Key.END_POWER -> requestGameExitConfirmation(screen.appId)
                S40Key.SOFT_RIGHT -> {
                    val vmUi = j2meRuntime.vmUiState.value
                    when {
                        j2meRuntime.isVmActiveAndUnpaused && vmUi.rightCommandLabel.isNotBlank() ->
                            j2meRuntime.handleKey(key)
                        j2meRuntime.isVmActiveAndUnpaused ->
                            requestGameExitConfirmation(screen.appId)
                        else -> navigateBack()
                    }
                }
                S40Key.SOFT_LEFT -> {
                    val vmUi = j2meRuntime.vmUiState.value
                    if (j2meRuntime.isVmActiveAndUnpaused && vmUi.leftCommandLabel.isNotBlank()) {
                        j2meRuntime.handleKey(key)
                    } else {
                        openJ2meOptions(screen.appId)
                    }
                }
                else -> j2meRuntime.handleKey(key)
            }
            return
        }

        // Notes app asks for exit confirmation on direct red button press (matching Java apps)
        if ((screen is S40Screen.NotesList || screen is S40Screen.NoteEdit) && key == S40Key.END_POWER) {
            requestNotesExitConfirmation(screen)
            return
        }

        // End/Power short press returns home (or opens profiles if already on Standby!)
        if (key == S40Key.END_POWER) {
            if (screen is S40Screen.Standby) {
                navigateTo(S40Screen.ProfilesList)
            } else {
                goHomeStandby()
            }
            return
        }

        // Standby screen keys (including D-pad focus access to Active Standby front icon dock)
        if (screen is S40Screen.Standby) {
            val standbyShortcuts = listOf("create_sms", "camera", "music", "radio", "browser")
            val focusIdx = _standbyFocusIdx.value
            if (focusIdx >= 0 && st.activeStandby) {
                when (key) {
                    S40Key.DPAD_LEFT -> _standbyFocusIdx.value = (focusIdx - 1 + standbyShortcuts.size) % standbyShortcuts.size
                    S40Key.DPAD_RIGHT -> _standbyFocusIdx.value = (focusIdx + 1) % standbyShortcuts.size
                    S40Key.SELECT -> {
                        val target = standbyShortcuts[focusIdx.coerceIn(0, standbyShortcuts.lastIndex)]
                        _standbyFocusIdx.value = -1
                        openShortcut(target)
                    }
                    S40Key.DPAD_UP, S40Key.SOFT_RIGHT -> _standbyFocusIdx.value = -1
                    S40Key.SOFT_LEFT -> {
                        _standbyFocusIdx.value = -1
                        openShortcut(st.leftSoftShortcut)
                    }
                    S40Key.CALL -> {
                        _standbyFocusIdx.value = -1
                        navigateTo(S40Screen.CallLogList("ALL"))
                    }
                    S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                    S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                    S40Key.STAR, S40Key.HASH -> {
                        _standbyFocusIdx.value = -1
                        _dialBuffer.value = key.label
                        lastDialKey = key
                        lastDialKeyTime = System.currentTimeMillis()
                        navigateTo(S40Screen.Dialer)
                    }
                    else -> Unit
                }
                return
            }
            when (key) {
                S40Key.SOFT_LEFT -> openShortcut(st.leftSoftShortcut)
                S40Key.SELECT -> navigateTo(S40Screen.MainMenu)
                S40Key.SOFT_RIGHT -> openShortcut(st.rightSoftShortcut)
                S40Key.DPAD_UP -> openShortcut(st.upShortcut)
                S40Key.DPAD_DOWN -> {
                    if (st.activeStandby) _standbyFocusIdx.value = 0
                    else openShortcut(st.downShortcut)
                }
                S40Key.DPAD_LEFT -> openShortcut(st.leftShortcut)
                S40Key.DPAD_RIGHT -> openShortcut(st.rightShortcut)
                S40Key.CALL -> navigateTo(S40Screen.CallLogList("ALL"))
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                S40Key.STAR, S40Key.HASH -> {
                    _dialBuffer.value = key.label
                    lastDialKey = key
                    lastDialKeyTime = System.currentTimeMillis()
                    navigateTo(S40Screen.Dialer)
                }
            }
            return
        }

        // Dialer screen
        if (screen is S40Screen.Dialer) {
            when (key) {
                S40Key.CALL, S40Key.SELECT -> {
                    lastDialKey = null
                    lastDialKeyTime = 0L
                    if (_dialBuffer.value.isNotEmpty()) placeCall(_dialBuffer.value)
                }
                S40Key.SOFT_RIGHT -> {
                    lastDialKey = null
                    lastDialKeyTime = 0L
                    val next = _dialBuffer.value.dropLast(1)
                    _dialBuffer.value = next
                    if (next.isEmpty()) navigateBack()
                }
                S40Key.SOFT_LEFT -> {
                    lastDialKey = null
                    lastDialKeyTime = 0L
                    openDialerOptions()
                }
                S40Key.STAR -> {
                    handleDialerStarPress()
                }
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                S40Key.HASH -> {
                    val now = System.currentTimeMillis()
                    val next = _dialBuffer.value + key.label
                    _dialBuffer.value = next
                    lastDialKey = key
                    lastDialKeyTime = now
                    if (key == S40Key.HASH && (next == "*#06#" || next == "*#0000#")) {
                        if (handleGsmMmiCommand(next)) {
                            _dialBuffer.value = ""
                            lastDialKey = null
                            lastDialKeyTime = 0L
                        }
                    }
                }
                else -> Unit
            }
            return
        }

        // Calculator direct keypad entry
        if (screen is S40Screen.Calculator) {
            handleCalculatorKey(key)
            return
        }

        // Compose SMS / NoteEdit numeric multi-tap + T9 typing + Nokia To/Message D-pad focus
        if (screen is S40Screen.MessageCompose || screen is S40Screen.NoteEdit) {
            if (screen is S40Screen.MessageCompose) {
                val keys = composeFormRowKeys(screen)
                val maxInteractive = (keys.size - 1).coerceAtLeast(0)
                val focusedIdx = _composeFocusRow.value.coerceIn(0, maxInteractive)
                val focusedKey = keys.getOrElse(focusedIdx) { "BODY" }
                if (key == S40Key.DPAD_UP) {
                    if (focusedKey == "BODY" && bodyEditor.moveUp(bodyEditor.snapshot().isSelectionMode)) {
                        syncEditorStates()
                        return
                    }
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    setComposeFocusRow(screen, (focusedIdx - 1 + keys.size) % keys.size)
                    syncEditorStates()
                    return
                }
                if (key == S40Key.DPAD_DOWN) {
                    if (focusedKey == "BODY" && bodyEditor.moveDown(bodyEditor.snapshot().isSelectionMode)) {
                        syncEditorStates()
                        return
                    }
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    setComposeFocusRow(screen, (focusedIdx + 1) % keys.size)
                    syncEditorStates()
                    return
                }
                if (key == S40Key.DPAD_LEFT) {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    if (focusedKey == "TO") recipientEditor.moveLeft(recipientEditor.snapshot().isSelectionMode)
                    else if (focusedKey == "BODY") bodyEditor.moveLeft(bodyEditor.snapshot().isSelectionMode)
                    syncEditorStates()
                    return
                }
                if (key == S40Key.DPAD_RIGHT) {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    if (focusedKey == "TO") recipientEditor.moveRight(recipientEditor.snapshot().isSelectionMode)
                    else if (focusedKey == "BODY") bodyEditor.moveRight(bodyEditor.snapshot().isSelectionMode)
                    syncEditorStates()
                    return
                }
                if (key == S40Key.CALL) {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    sendComposedMessage(screen)
                    return
                }
                if (key == S40Key.SELECT) {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    handleComposeCenterOk(screen)
                    return
                }
                if (focusedKey == "SUBJECT") {
                    val subjLimit = com.example.engine.SmsMmsUtils.maxSubjectCharsForType(effectiveComposeType(screen.type))
                    when (key) {
                        S40Key.SOFT_RIGHT -> {
                            lastTapKey = null
                            if (_composeSubject.value.isNotEmpty()) {
                                _composeSubject.value = _composeSubject.value.dropLast(1)
                            } else {
                                exitComposeWithAutoDraft(screen)
                            }
                            return
                        }
                        S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                        S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                            val mode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                            val updated = applyMultiTap(_composeSubject.value, key, mode).take(subjLimit)
                            _composeSubject.value = updated
                            return
                        }
                        S40Key.HASH -> {
                            lastTapKey = null
                            _inputMode.value = _inputMode.value.next()
                            return
                        }
                        S40Key.STAR -> {
                            lastTapKey = null
                            openSymbolPicker { chosen ->
                                _composeSubject.value = (_composeSubject.value + chosen).take(subjLimit)
                            }
                            return
                        }
                        else -> return
                    }
                }
                if (focusedKey.startsWith("ATT_")) {
                    if (key == S40Key.SOFT_RIGHT) {
                        exitComposeWithAutoDraft(screen)
                    }
                    return
                }
                if (_composeFocusRecipient.value) {
                    val isEmailCompose = screen.type.equals("EMAIL", ignoreCase = true)
                    when (key) {
                        S40Key.SOFT_RIGHT -> {
                            lastTapKey = null
                            if (recipientEditor.snapshot().text.isNotEmpty() || recipientEditor.hasSelection()) {
                                recipientEditor.backspace()
                                syncEditorStates()
                            } else {
                                exitComposeWithAutoDraft(screen)
                            }
                            return
                        }
                        S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                        S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                            if (isEmailCompose) {
                                val mode = when (_inputMode.value) {
                                    TextInputMode.NUMERIC -> TextInputMode.NUMERIC
                                    TextInputMode.ABC_UPPER -> TextInputMode.ABC_UPPER
                                    else -> TextInputMode.ABC_LOWER
                                }
                                val cur = recipientEditor.snapshot().text
                                val updated = applyMultiTap(cur, key, mode)
                                recipientEditor.setText(updated, recordUndo = true)
                            } else {
                                recipientEditor.insertText(key.label)
                            }
                            syncEditorStates()
                            return
                        }
                        S40Key.STAR -> {
                            lastTapKey = null
                            if (isEmailCompose) {
                                val cur = recipientEditor.snapshot().text
                                if (cur.endsWith("@")) {
                                    recipientEditor.setText(cur.dropLast(1) + ".", recordUndo = true)
                                } else {
                                    recipientEditor.insertText("@")
                                }
                            } else {
                                recipientEditor.insertText("+")
                            }
                            syncEditorStates()
                            return
                        }
                        S40Key.HASH -> {
                            lastTapKey = null
                            if (isEmailCompose) {
                                _inputMode.value = _inputMode.value.next()
                            } else {
                                recipientEditor.insertText("#")
                                syncEditorStates()
                            }
                            return
                        }
                        else -> Unit
                    }
                }
            } else if (screen is S40Screen.NoteEdit) {
                when (key) {
                    S40Key.DPAD_LEFT -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        val ed = if (_composeFocusRecipient.value) recipientEditor else bodyEditor
                        ed.moveLeft(ed.snapshot().isSelectionMode)
                        syncEditorStates()
                        return
                    }
                    S40Key.DPAD_RIGHT -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        val ed = if (_composeFocusRecipient.value) recipientEditor else bodyEditor
                        ed.moveRight(ed.snapshot().isSelectionMode)
                        syncEditorStates()
                        return
                    }
                    S40Key.DPAD_UP -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        if (_composeFocusRecipient.value) {
                            recipientEditor.moveHome(recipientEditor.snapshot().isSelectionMode)
                        } else if (!bodyEditor.moveUp(bodyEditor.snapshot().isSelectionMode)) {
                            _composeFocusRecipient.value = true
                        }
                        syncEditorStates()
                        return
                    }
                    S40Key.DPAD_DOWN -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        if (_composeFocusRecipient.value) {
                            _composeFocusRecipient.value = false
                        } else {
                            bodyEditor.moveDown(bodyEditor.snapshot().isSelectionMode)
                        }
                        syncEditorStates()
                        return
                    }
                    S40Key.SELECT, S40Key.SOFT_LEFT -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        activeScreenPrimaryAction?.invoke(key == S40Key.SOFT_LEFT)
                        return
                    }
                    else -> Unit
                }
            }
            if (key == S40Key.SOFT_RIGHT) {
                val ed = if (screen is S40Screen.NoteEdit && _composeFocusRecipient.value) recipientEditor else bodyEditor
                if (_t9Digits.value.isNotEmpty()) {
                    _t9Digits.value = _t9Digits.value.dropLast(1)
                    _t9Candidates.value = InputEngine.getT9Candidates(_t9Digits.value)
                } else if (ed.snapshot().text.isNotEmpty() || ed.hasSelection()) {
                    ed.backspace()
                    syncEditorStates()
                } else if (screen is S40Screen.MessageCompose) {
                    exitComposeWithAutoDraft(screen)
                } else if (screen is S40Screen.NoteEdit) {
                    exitNoteEdit(screen)
                } else {
                    navigateBack()
                }
                return
            }
            if (key == S40Key.HASH) {
                commitT9Word()
                val nextMode = _inputMode.value.next()
                _inputMode.value = if (nextMode == TextInputMode.T9_LOWER) TextInputMode.NUMERIC else nextMode
                return
            }
            if (key == S40Key.STAR) {
                if (_t9Digits.value.isNotEmpty() && _t9Candidates.value.isNotEmpty()) {
                    _t9CandidateIdx.value = (_t9CandidateIdx.value + 1) % _t9Candidates.value.size
                } else {
                    openSymbolPicker()
                }
                return
            }
            if (key in listOf(
                    S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                    S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9
                )
            ) {
                handleTextKey(key)
                return
            }
        }

        // Service commands (USSD) direct keypad entry
        if (screen is S40Screen.ServiceCommands) {
            when (key) {
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                S40Key.STAR, S40Key.HASH -> {
                    if (_ussdCode.value.length < 32) {
                        _ussdCode.value += key.label
                    }
                }
                S40Key.SOFT_RIGHT -> {
                    if (_ussdCode.value.isNotEmpty()) _ussdCode.value = _ussdCode.value.dropLast(1)
                    else navigateBack()
                }
                S40Key.CALL, S40Key.SELECT -> runUssdCommand()
                S40Key.SOFT_LEFT -> activeScreenPrimaryAction?.invoke(true)
                else -> Unit
            }
            return
        }

        // Instant Messaging keypad entry (T9/Abc + Options/Send)
        if (screen is S40Screen.InstantMessaging) {
            when (key) {
                S40Key.SOFT_RIGHT -> {
                    if (_t9Digits.value.isNotEmpty()) {
                        _t9Digits.value = _t9Digits.value.dropLast(1)
                        _t9Candidates.value = InputEngine.getT9Candidates(_t9Digits.value)
                    } else if (bodyEditor.snapshot().text.isNotEmpty() || bodyEditor.hasSelection()) {
                        bodyEditor.backspace()
                        syncEditorStates()
                    } else {
                        navigateBack()
                    }
                    return
                }
                S40Key.HASH -> {
                    commitT9Word()
                    _inputMode.value = _inputMode.value.next()
                    return
                }
                S40Key.STAR -> {
                    if (_t9Digits.value.isNotEmpty() && _t9Candidates.value.isNotEmpty()) {
                        _t9CandidateIdx.value = (_t9CandidateIdx.value + 1) % _t9Candidates.value.size
                    } else {
                        openSymbolPicker()
                    }
                    return
                }
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                    handleTextKey(key)
                    return
                }
                S40Key.CALL -> {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    activeScreenPrimaryAction?.invoke(false)
                    return
                }
                else -> Unit
            }
        }

        // Contacts List direct keypad search (all 0-9 keys, # cycles Abc/abc/ABC/123, hold # switches language)
        if (screen is S40Screen.ContactsList) {
            when (key) {
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                    val mode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                    _contactSearch.value = applyMultiTap(_contactSearch.value, key, mode)
                    _selectedIndex.value = 0
                    NokiaNativeBridge.uiSetSelectedIndex(0)
                    return
                }
                S40Key.HASH -> {
                    lastTapKey = null
                    val next = when (_inputMode.value) {
                        TextInputMode.ABC_TITLE -> TextInputMode.ABC_LOWER
                        TextInputMode.ABC_LOWER -> TextInputMode.ABC_UPPER
                        TextInputMode.ABC_UPPER -> TextInputMode.NUMERIC
                        else -> TextInputMode.ABC_TITLE
                    }
                    _inputMode.value = next
                    return
                }
                S40Key.STAR -> {
                    lastTapKey = null
                    if (_inputMode.value == TextInputMode.NUMERIC) {
                        _contactSearch.value += "+"
                        _selectedIndex.value = 0
                        NokiaNativeBridge.uiSetSelectedIndex(0)
                    } else {
                        openSymbolPicker { chosen ->
                            _contactSearch.value += chosen
                            _selectedIndex.value = 0
                            NokiaNativeBridge.uiSetSelectedIndex(0)
                        }
                    }
                    return
                }
                S40Key.SOFT_RIGHT -> {
                    lastTapKey = null
                    if (_contactSearch.value.isNotEmpty()) {
                        _contactSearch.value = _contactSearch.value.dropLast(1)
                        _selectedIndex.value = 0
                        NokiaNativeBridge.uiSetSelectedIndex(0)
                    } else {
                        navigateBack()
                    }
                    return
                }
                S40Key.CALL -> {
                    val q = _contactSearch.value
                    val filtered = if (q.isBlank()) contacts.value else contacts.value.filter {
                        it.name.contains(q, true) || it.phone.contains(q)
                    }
                    filtered.getOrNull(_selectedIndex.value.coerceIn(0, (filtered.size - 1).coerceAtLeast(0)))?.let {
                        placeCall(it.phone, it.name)
                    }
                    return
                }
                else -> Unit
            }
        }

        // Full-screen Radio Country / Region picker: keypad filter, L=Cancel, R=(no-op), OK=Select
        if (screen is S40Screen.RadioCountryPicker) {
            when (key) {
                S40Key.SOFT_RIGHT -> {
                    // Right softkey explicitly does nothing on RadioCountryPicker
                    return
                }
                S40Key.SOFT_LEFT -> {
                    lastTapKey = null
                    _radioCountrySearch.value = ""
                    navigateBack()
                    return
                }
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                    val mode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                    val nextQuery = applyMultiTap(_radioCountrySearch.value, key, mode)
                    _radioCountrySearch.value = nextQuery
                    val matches = com.example.engine.RadioDirectoryClient.filterCountries(nextQuery)
                    val targetIdx = if (matches.isNotEmpty()) 1 else 0
                    _selectedIndex.value = targetIdx
                    NokiaNativeBridge.uiSetSelectedIndex(targetIdx)
                    return
                }
                S40Key.HASH -> {
                    lastTapKey = null
                    val next = when (_inputMode.value) {
                        TextInputMode.ABC_TITLE -> TextInputMode.ABC_LOWER
                        TextInputMode.ABC_LOWER -> TextInputMode.ABC_UPPER
                        TextInputMode.ABC_UPPER -> TextInputMode.NUMERIC
                        else -> TextInputMode.ABC_TITLE
                    }
                    _inputMode.value = next
                    return
                }
                S40Key.STAR -> {
                    lastTapKey = null
                    if (_radioCountrySearch.value.isNotEmpty()) {
                        _radioCountrySearch.value = ""
                        _selectedIndex.value = 1
                        NokiaNativeBridge.uiSetSelectedIndex(1)
                    }
                    return
                }
                else -> Unit
            }
        }

        // Keypad-only Contact Add / Edit form
        if (screen is S40Screen.ContactEdit) {
            handleContactEditKey(key)
            return
        }

        // Nokia Camera / Video viewfinder controls — driven by Nokia S40 OS C++20 CameraService
        if (screen is S40Screen.CameraApp || screen is S40Screen.VideoRecorder) {
            when (key) {
                S40Key.SOFT_LEFT -> activeScreenPrimaryAction?.invoke(true)
                S40Key.SOFT_RIGHT -> {
                    if (_mediaState.value.cameraCountdown > 0) {
                        cameraTimerJob?.cancel()
                        _mediaState.value = _mediaState.value.copy(cameraCountdown = 0)
                        showToast("Timer cancelled", 900L)
                    } else {
                        closeCameraSession()
                        navigateBack()
                    }
                }
                else -> handleCameraKey(key)
            }
            return
        }

        // Real Video Player keypad controls (mapped by C++20 NokiaMediaPlayerService)
        if (screen is S40Screen.VideoPlayer) {
            if (key == S40Key.NUM_0) {
                toggleVideoLandscape()
                return
            }
            if (key == S40Key.NUM_5) {
                activeScreenPrimaryAction?.invoke(false)
                return
            }
            when (NokiaNativeBridge.mediaHandleVideoKey(key, isLongPress = false, isRepeat = false)) {
                NokiaNativeBridge.MediaKeyAction.TOGGLE_PLAY_PAUSE -> activeScreenPrimaryAction?.invoke(false)
                NokiaNativeBridge.MediaKeyAction.OPEN_OPTIONS -> activeScreenPrimaryAction?.invoke(true)
                NokiaNativeBridge.MediaKeyAction.BACK -> navigateBack()
                NokiaNativeBridge.MediaKeyAction.PREV_ITEM -> activeScreenDirectionAction?.invoke(S40Key.DPAD_LEFT)
                NokiaNativeBridge.MediaKeyAction.NEXT_ITEM -> activeScreenDirectionAction?.invoke(S40Key.DPAD_RIGHT)
                NokiaNativeBridge.MediaKeyAction.SEEK_BACK -> activeScreenLongPressAction?.invoke(S40Key.DPAD_LEFT, false)
                NokiaNativeBridge.MediaKeyAction.SEEK_FORWARD -> activeScreenLongPressAction?.invoke(S40Key.DPAD_RIGHT, false)
                NokiaNativeBridge.MediaKeyAction.VOLUME_UP -> adjustVideoVolume(+10)
                NokiaNativeBridge.MediaKeyAction.VOLUME_DOWN -> adjustVideoVolume(-10)
                NokiaNativeBridge.MediaKeyAction.TOGGLE_MUTE -> activeScreenDirectionAction?.invoke(S40Key.STAR)
                NokiaNativeBridge.MediaKeyAction.RESTART -> activeScreenDirectionAction?.invoke(S40Key.HASH)
                else -> Unit
            }
            return
        }

        // Real Music Player keypad controls (mapped by C++20 NokiaMediaPlayerService)
        if (screen is S40Screen.MusicPlayer) {
            when (NokiaNativeBridge.mediaHandleMusicKey(key, isLongPress = false, isRepeat = false)) {
                NokiaNativeBridge.MediaKeyAction.TOGGLE_PLAY_PAUSE -> toggleMusicPlay()
                NokiaNativeBridge.MediaKeyAction.OPEN_OPTIONS -> activeScreenPrimaryAction?.invoke(true)
                NokiaNativeBridge.MediaKeyAction.BACK -> navigateBack()
                NokiaNativeBridge.MediaKeyAction.PREV_ITEM -> nextMusicTrack(-1)
                NokiaNativeBridge.MediaKeyAction.NEXT_ITEM -> nextMusicTrack(+1)
                NokiaNativeBridge.MediaKeyAction.VOLUME_UP -> adjustMusicVolume(+10)
                NokiaNativeBridge.MediaKeyAction.VOLUME_DOWN -> adjustMusicVolume(-10)
                NokiaNativeBridge.MediaKeyAction.SEEK_BACK -> seekMusicBy(NokiaNativeBridge.mediaSeekDeltaForKey(false, false))
                NokiaNativeBridge.MediaKeyAction.SEEK_FORWARD -> seekMusicBy(NokiaNativeBridge.mediaSeekDeltaForKey(true, false))
                NokiaNativeBridge.MediaKeyAction.TOGGLE_REPEAT -> {
                    cycleRepeatMode()
                    showToast("Repeat: ${repeatModeLabel()}", 900L)
                }
                NokiaNativeBridge.MediaKeyAction.TOGGLE_SHUFFLE -> {
                    toggleShuffle()
                    showToast("Shuffle ${if (_mediaState.value.shuffleOn) "ON" else "OFF"}", 800L)
                }
                else -> Unit
            }
            return
        }

        // Nokia 112 Photo Viewer: 3/1 zoom in/out, 4-way D-pad pan when zoomed, Left/Right prev-next at 1x
        if (screen is S40Screen.FileDetail) {
            val isZoomed = _mediaState.value.viewerZoom > 1.0f
            when (key) {
                S40Key.NUM_3, S40Key.STAR -> zoomViewerStep(true)
                S40Key.NUM_1, S40Key.HASH -> zoomViewerStep(false)
                S40Key.DPAD_UP -> if (isZoomed) panViewer(0f, 100f)
                S40Key.DPAD_DOWN -> if (isZoomed) panViewer(0f, -100f)
                S40Key.DPAD_LEFT -> {
                    if (isZoomed) panViewer(100f, 0f)
                    else activeScreenDirectionAction?.invoke(key)
                }
                S40Key.DPAD_RIGHT -> {
                    if (isZoomed) panViewer(-100f, 0f)
                    else activeScreenDirectionAction?.invoke(key)
                }
                S40Key.SELECT -> cycleViewerZoom()
                S40Key.SOFT_LEFT -> activeScreenPrimaryAction?.invoke(true)
                S40Key.SOFT_RIGHT -> {
                    if (isZoomed) resetViewer()
                    else navigateBack()
                }
                else -> Unit
            }
            return
        }

        // Nokia Browser spatial D-pad + numeric keypad navigation (S40 Left = Options, Right = Back)
        if (screen is S40Screen.WebBrowserView) {
            browserLongPressTicks = 0
            lastBrowserLongPressKey = null
            handleBrowserPageKey(key = key, isLongPress = false, repeatTicks = 0)
            return
        }

        // Classic Nokia physical keypad Address / Search bar
        if (screen is S40Screen.BrowserAddressBar) {
            handleBrowserAddressKey(key)
            return
        }

        // Global navigation for grid/list/custom screens (backed by pure C++20 NokiaUiEngine)
        val isGridMenu = screen is S40Screen.MainMenu && settings.value.menuLayout == "grid"
        val itemCount = activeScreenItemCount?.invoke()?.coerceAtLeast(0) ?: 0
        when (key) {
            S40Key.DPAD_UP -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                val nextIdx = if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(19)
                    NokiaNativeBridge.uiMoveGrid3(_selectedIndex.value, count, NokiaNativeBridge.UiKey.UP)
                } else if (itemCount > 0) {
                    val cur = _selectedIndex.value.coerceIn(0, itemCount - 1)
                    (cur - 1 + itemCount) % itemCount
                } else {
                    (_selectedIndex.value - 1).coerceAtLeast(0)
                }
                _selectedIndex.value = nextIdx
                NokiaNativeBridge.uiSetSelectedIndex(nextIdx)
            }
            S40Key.DPAD_DOWN -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                val nextIdx = if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(19)
                    NokiaNativeBridge.uiMoveGrid3(_selectedIndex.value, count, NokiaNativeBridge.UiKey.DOWN)
                } else if (itemCount > 0) {
                    val cur = _selectedIndex.value.coerceIn(0, itemCount - 1)
                    (cur + 1) % itemCount
                } else {
                    _selectedIndex.value + 1
                }
                _selectedIndex.value = nextIdx
                NokiaNativeBridge.uiSetSelectedIndex(nextIdx)
            }
            S40Key.DPAD_LEFT -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(19)
                    val nextIdx = NokiaNativeBridge.uiMoveGrid3(_selectedIndex.value, count, NokiaNativeBridge.UiKey.LEFT)
                    _selectedIndex.value = nextIdx
                    NokiaNativeBridge.uiSetSelectedIndex(nextIdx)
                } else if (screen is S40Screen.FmRadio) {
                    stepRadioStation(-1)
                }
                // Intentionally ignore Left on vertical lists so selection stays crisp and predictable.
            }
            S40Key.DPAD_RIGHT -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(19)
                    val nextIdx = NokiaNativeBridge.uiMoveGrid3(_selectedIndex.value, count, NokiaNativeBridge.UiKey.RIGHT)
                    _selectedIndex.value = nextIdx
                    NokiaNativeBridge.uiSetSelectedIndex(nextIdx)
                } else if (screen is S40Screen.FmRadio) {
                    stepRadioStation(+1)
                }
                // Intentionally ignore Right on vertical lists so selection stays crisp and predictable.
            }
            S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4, S40Key.NUM_5 -> {
                if (screen is S40Screen.FmRadio) {
                    val idx = (key.label.toIntOrNull() ?: 1) - 1
                    selectRadioPreset(idx)
                }
            }
            S40Key.SOFT_RIGHT -> {
                if (screen is S40Screen.ApnEditor && _apnDraftDirty.value) {
                    showDialog(
                        S40Dialog(
                            title = "Save APN?",
                            message = "Save changes before leaving?",
                            isConfirm = true,
                            onConfirm = { saveApnDraft() }
                        )
                    )
                } else {
                    if (screen is S40Screen.ApnEditor) {
                        _apnDraft.value = null
                        _apnDraftDirty.value = false
                    }
                    navigateBack()
                }
            }
            S40Key.CALL -> {
                if (screen is S40Screen.CallLogList || screen is S40Screen.ContactsList || screen is S40Screen.ContactDetail || screen is S40Screen.VoiceMailbox) {
                    activeScreenPrimaryAction?.invoke(false)
                } else {
                    navigateTo(S40Screen.CallLogList("ALL"))
                }
            }
            S40Key.SOFT_LEFT, S40Key.SELECT -> activeScreenPrimaryAction?.invoke(key == S40Key.SOFT_LEFT)
            else -> Unit
        }
    }

    var activeScreenPrimaryAction: ((Boolean) -> Unit)? = null
    var activeScreenItemCount: (() -> Int)? = null
    var activeScreenDirectionAction: ((S40Key) -> Boolean)? = null
    var activeScreenLongPressAction: ((S40Key, Boolean) -> Boolean)? = null

    private var endPowerLongStartedAt: Long = 0L
    private var endPowerForceFired: Boolean = false
    private var endPowerStartedWhileOff: Boolean = false

    fun onKeyRelease(key: S40Key) {
        if (key == S40Key.DPAD_UP) {
            torchHoldLocked = false
        }
        if (key == S40Key.END_POWER) {
            endPowerLongStartedAt = 0L
            endPowerForceFired = false
            endPowerStartedWhileOff = false
        }
        if (currentScreen.value is S40Screen.J2meRunner) {
            j2meRuntime.handleKeyRelease(key)
        }
        if (lastBrowserLongPressKey == key) {
            lastBrowserLongPressKey = null
            browserLongPressTicks = 0
        }
    }

    // Hardware Long-Press Shortcuts (authentic Nokia S40 behaviors + Power Options & Force Switch Off!)
    fun onKeyLongPress(key: S40Key, isRepeat: Boolean = false, nowMillis: Long = System.currentTimeMillis()) {
        val st = settings.value
        lastInteractionMillis = nowMillis
        if (!isRepeat) {
            soundEngine.vibrate(45L, st.hapticFeedback && !st.batterySaver)
        }
        if (_bootState.value == S40BootState.OFF) {
            if (_powerOffAlarmBootPrompt.value) {
                if (!isRepeat) {
                    when (key) {
                        S40Key.SOFT_LEFT, S40Key.SELECT -> respondPowerOffAlarmBootPrompt(switchOn = true)
                        S40Key.SOFT_RIGHT, S40Key.END_POWER -> respondPowerOffAlarmBootPrompt(switchOn = false)
                        else -> Unit
                    }
                }
                return
            }
            if (_ringingAlarm.value != null) {
                if (!isRepeat) {
                    when (key) {
                        S40Key.SOFT_LEFT, S40Key.END_POWER -> stopRingingAlarm()
                        S40Key.SOFT_RIGHT, S40Key.SELECT -> snoozeRingingAlarm(settings.value.alarmSnoozeMinutes)
                        else -> Unit
                    }
                }
                return
            }
        }
        if (key == S40Key.END_POWER) {
            if (_bootState.value == S40BootState.OFF) {
                if (!isRepeat) {
                    endPowerStartedWhileOff = true
                    startBootSequence()
                }
                return
            }
            if (endPowerStartedWhileOff || endPowerForceFired) return
            if (!isRepeat || endPowerLongStartedAt <= 0L) {
                endPowerLongStartedAt = nowMillis
                wakeScreen()
                if (_bootState.value == S40BootState.STANDBY) {
                    openPowerOptionsMenu()
                }
            } else if ((nowMillis - endPowerLongStartedAt) >= 2300L) {
                endPowerForceFired = true
                forceShutdownSequence()
            }
            return
        }
        if (_bootState.value == S40BootState.OFF) {
            if (key == S40Key.STAR) startBootSequence(forceRecovery = true)
            return
        }
        if (_bootState.value == S40BootState.BOOTING && key == S40Key.STAR) {
            startBootSequence(forceRecovery = true)
            return
        }
        if (_bootState.value == S40BootState.RECOVERY || _bootState.value == S40BootState.CRASH_RECOVERY) {
            return
        }
        _inCall.value?.let { call ->
            if (key == S40Key.SOFT_RIGHT && call.dtmfBuffer.isNotEmpty()) {
                _inCall.value = call.copy(dtmfBuffer = "")
                return
            }
        }
        if (_bootState.value != S40BootState.STANDBY) return
        if (_ringingAlarm.value != null) {
            when (key) {
                S40Key.SOFT_LEFT -> stopRingingAlarm()
                S40Key.SOFT_RIGHT, S40Key.SELECT -> snoozeRingingAlarm(settings.value.alarmSnoozeMinutes)
                else -> Unit
            }
            return
        }

        val screen = currentScreen.value
        if (screen is S40Screen.RadioCountryPicker) {
            when (key) {
                S40Key.SOFT_RIGHT -> return
                S40Key.STAR -> {
                    _radioCountrySearch.value = ""
                    _selectedIndex.value = 1
                    NokiaNativeBridge.uiSetSelectedIndex(1)
                }
                else -> Unit
            }
            return
        }
        if (screen is S40Screen.FmRadio) {
            if (key == S40Key.DPAD_LEFT || key == S40Key.DPAD_RIGHT) {
                val upward = (key == S40Key.DPAD_RIGHT)
                val m = _mediaState.value
                if (m.radioOfflineMode) {
                    if (!isRepeat) {
                        seekHwRadio(upward)
                    }
                } else {
                    stepRadioStation(if (upward) +1 else -1)
                }
                return
            }
        }
        if (screen is S40Screen.Standby) {
            when (key) {
                S40Key.NUM_0 -> {
                    navigateTo(S40Screen.WebBrowserView(settings.value.browserHome))
                }
                S40Key.HASH -> {
                    val cur = settings.value.activeProfile
                    val next = when (cur) {
                        S40ProfileId.GENERAL -> S40ProfileId.SILENT
                        S40ProfileId.SILENT -> S40ProfileId.VIBRATION
                        else -> S40ProfileId.GENERAL
                    }
                    setSetting("active_profile", next.id)
                    showToast(next.displayName, 1100L)
                    if (next == S40ProfileId.VIBRATION) {
                        soundEngine.vibrate(75L, !settings.value.batterySaver)
                    }
                }
                S40Key.STAR -> {
                    if (_keyguardLocked.value) {
                        unlockKeypadWithSecurityCheck()
                    } else {
                        _keyguardLocked.value = true
                    }
                }
                S40Key.NUM_1 -> {
                    if (!settings.value.flightMode) placeCall("121", "Voicemail")
                    else showToast("Flight mode active")
                }
                S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4, S40Key.NUM_5,
                S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                    val num = key.label.toIntOrNull()
                    if (settings.value.speedDialing && num != null) {
                        val c = contacts.value.find { it.speedDialKey == num }
                        if (c != null) placeCall(c.phone, c.name)
                        else showToast("No speed dial on key $num")
                    }
                }
                S40Key.CALL -> navigateTo(S40Screen.CallLogList("ALL"))
                S40Key.DPAD_UP -> {
                    if (!torchHoldLocked) {
                        torchHoldLocked = true
                        lastTorchLongPressMs = System.currentTimeMillis()
                        if (!handleStandbyKeyInOsCore(S40Key.DPAD_UP, isLongPress = true)) {
                            toggleFlashlight()
                        }
                    }
                }
                else -> Unit
            }
        } else if (screen is S40Screen.Dialer) {
            if (!isRepeat && (key == S40Key.STAR || key == S40Key.NUM_0)) {
                val now = System.currentTimeMillis()
                val cur = _dialBuffer.value
                val next = if (
                    lastDialKey == key &&
                    (now - lastDialKeyTime) < 900L &&
                    cur.endsWith(key.label)
                ) {
                    cur.dropLast(1) + "+"
                } else {
                    "$cur+"
                }
                _dialBuffer.value = next
                lastDialKey = null
                lastDialKeyTime = 0L
            } else if (!isRepeat && key == S40Key.SOFT_RIGHT) {
                _dialBuffer.value = ""
                lastDialKey = null
                lastDialKeyTime = 0L
                navigateBack()
            }
        } else if (screen is S40Screen.Calculator) {
            if (!isRepeat && key == S40Key.SOFT_RIGHT) {
                if (_organizerState.value.hasCalcContent) {
                    clearAllCalc()
                } else {
                    navigateBack()
                }
            }
        } else if (
            screen is S40Screen.MessageCompose ||
            screen is S40Screen.NoteEdit ||
            screen is S40Screen.InstantMessaging ||
            screen is S40Screen.ContactsList ||
            screen is S40Screen.ContactEdit
        ) {
            when (key) {
                S40Key.HASH -> {
                    lastTapKey = null
                    if (screen is S40Screen.ContactEdit) {
                        val d = _contactEditDraft.value
                        val numIdx = d.numberIndexForRow(d.focusedField)
                        if (numIdx != null) {
                            val updated = d.numbers.toMutableList()
                            updated[numIdx] = updated[numIdx].copy(number = updated[numIdx].number + "#")
                            _contactEditDraft.value = d.copy(numbers = updated)
                            return
                        }
                    }
                    val deviceLang = settings.value.language
                    if (deviceLang == S40Language.EN) {
                        // Authentic Nokia default: holding # toggles 123 <-> abc (never forces another language)
                        val nextMode = if (_inputMode.value == TextInputMode.NUMERIC) TextInputMode.ABC_LOWER else TextInputMode.NUMERIC
                        _inputMode.value = nextMode
                        showToast(nextMode.badge, 800L)
                    } else {
                        // Only when user selected a non-English language in Settings, toggle that language <-> English
                        val cur = effectiveWritingLanguage(deviceLang)
                        val nextLang = if (cur == S40Language.EN) deviceLang else S40Language.EN
                        _writingLanguage.value = nextLang
                        showToast(nextLang.label, 800L)
                    }
                }
                S40Key.DPAD_LEFT -> {
                    val ed = activeTextEditor()
                    ed.moveWordLeft(ed.snapshot().isSelectionMode)
                    syncEditorStates()
                }
                S40Key.DPAD_RIGHT -> {
                    val ed = activeTextEditor()
                    ed.moveWordRight(ed.snapshot().isSelectionMode)
                    syncEditorStates()
                }
                S40Key.SOFT_RIGHT -> {
                    if (screen is S40Screen.ContactsList) {
                        _contactSearch.value = ""
                    } else {
                        bodyEditor.setText("", recordUndo = true)
                        syncEditorStates()
                        _t9Digits.value = ""
                        _t9Candidates.value = emptyList()
                    }
                }
                else -> Unit
            }
        } else if (screen is S40Screen.J2meRunner) {
            when (key) {
                S40Key.SOFT_LEFT -> if (!isRepeat && j2meRuntime.isRealJarVmActive) {
                    openJ2meOptions(screen.appId)
                }
                S40Key.DPAD_UP, S40Key.DPAD_DOWN, S40Key.DPAD_LEFT, S40Key.DPAD_RIGHT,
                S40Key.NUM_2, S40Key.NUM_4, S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_8 -> {
                    j2meRuntime.handleKeyRepeat(key)
                }
                else -> Unit
            }
        } else if (screen is S40Screen.WebBrowserView) {
            val nextTick = if (lastBrowserLongPressKey == key) (browserLongPressTicks + 1).coerceAtMost(8) else 1
            lastBrowserLongPressKey = key
            browserLongPressTicks = nextTick
            handleBrowserPageKey(key = key, isLongPress = true, repeatTicks = nextTick)
        } else if (screen is S40Screen.MusicPlayer) {
            when (NokiaNativeBridge.mediaHandleMusicKey(key, isLongPress = true, isRepeat = isRepeat)) {
                NokiaNativeBridge.MediaKeyAction.SEEK_BACK -> seekMusicBy(NokiaNativeBridge.mediaSeekDeltaForKey(false, isRepeat))
                NokiaNativeBridge.MediaKeyAction.SEEK_FORWARD -> seekMusicBy(NokiaNativeBridge.mediaSeekDeltaForKey(true, isRepeat))
                NokiaNativeBridge.MediaKeyAction.VOLUME_UP -> adjustMusicVolume(5)
                NokiaNativeBridge.MediaKeyAction.VOLUME_DOWN -> adjustMusicVolume(-5)
                else -> Unit
            }
        } else if (screen is S40Screen.VideoPlayer) {
            when (NokiaNativeBridge.mediaHandleVideoKey(key, isLongPress = true, isRepeat = isRepeat)) {
                NokiaNativeBridge.MediaKeyAction.SEEK_BACK -> activeScreenLongPressAction?.invoke(S40Key.DPAD_LEFT, isRepeat)
                NokiaNativeBridge.MediaKeyAction.SEEK_FORWARD -> activeScreenLongPressAction?.invoke(S40Key.DPAD_RIGHT, isRepeat)
                NokiaNativeBridge.MediaKeyAction.VOLUME_UP -> adjustVideoVolume(5)
                NokiaNativeBridge.MediaKeyAction.VOLUME_DOWN -> adjustVideoVolume(-5)
                else -> Unit
            }
        } else if (screen is S40Screen.BrowserAddressBar) {
            when (key) {
                S40Key.SOFT_RIGHT -> {
                    browserInputAdapter.resetTap()
                    _browserAddressEditor.value = _browserAddressEditor.value.copy(
                        text = "",
                        t9Digits = "",
                        t9Candidates = emptyList(),
                        t9CandidateIndex = 0
                    )
                }
                S40Key.HASH -> {
                    val cur = _browserAddressEditor.value
                    val nextMode = if (cur.inputMode == TextInputMode.NUMERIC) TextInputMode.ABC_LOWER else TextInputMode.NUMERIC
                    _browserAddressEditor.value = cur.copy(inputMode = nextMode)
                    showToast(nextMode.badge, 800L)
                }
                else -> Unit
            }
        }
    }

    // Text input helpers
    private fun handleTextKey(key: S40Key) {
        val rawMode = _inputMode.value
        val mode = if (rawMode == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else rawMode
        val isNoteTitle = currentScreen.value is S40Screen.NoteEdit && _composeFocusRecipient.value
        val ed = if (isNoteTitle) recipientEditor else bodyEditor

        val now = System.currentTimeMillis()
        val sameKey = (key == lastTapKey) && (now - lastTapTime < 900L) && mode != TextInputMode.NUMERIC
        val tapCount = if (sameKey) lastTapCount + 1 else 0
        val ch = InputEngine.charForMultiTap(key, tapCount, mode, effectiveWritingLanguage()) ?: return
        if (!isNoteTitle) {
            syncBodyEditorMaxLength(currentScreen.value, ed.snapshot().text + ch)
        }
        ed.applyComposingText(ch.toString(), replacePreviousComposing = sameKey)
        syncEditorStates()
        if (ed.wasLastEditTruncated()) {
            if (!isNoteTitle) {
                notifyCharLimitReached(ed.getMaxLength())
            }
            return
        }
        lastTapKey = key
        lastTapTime = now
        lastTapCount = tapCount
        if (mode == TextInputMode.ABC_TITLE && ch.isLetter() && !sameKey) {
            _inputMode.value = TextInputMode.ABC_LOWER
        }
    }

    fun commitT9Word() {
        val digits = _t9Digits.value
        if (digits.isEmpty()) return
        val cands = _t9Candidates.value
        val word = if (cands.isNotEmpty()) cands[_t9CandidateIdx.value.coerceIn(0, cands.lastIndex)] else digits
        val isNoteTitle = currentScreen.value is S40Screen.NoteEdit && _composeFocusRecipient.value
        val ed = if (isNoteTitle) recipientEditor else bodyEditor
        if (!isNoteTitle) {
            syncBodyEditorMaxLength(currentScreen.value, ed.snapshot().text + word)
        }
        ed.insertText(word)
        syncEditorStates()
        if (!isNoteTitle && ed.wasLastEditTruncated()) {
            notifyCharLimitReached(ed.getMaxLength())
        }
        _t9Digits.value = ""
        _t9Candidates.value = emptyList()
        _t9CandidateIdx.value = 0
    }

    private fun handleDialerStarPress() {
        val now = System.currentTimeMillis()
        val cur = _dialBuffer.value
        val withinCycle = lastDialKey == S40Key.STAR && (now - lastDialKeyTime) < 1100L
        val next = if (withinCycle && cur.isNotEmpty()) {
            when (cur.last()) {
                '*' -> cur.dropLast(1) + "+"
                '+' -> cur.dropLast(1) + "p"
                'p' -> cur.dropLast(1) + "w"
                'w' -> cur.dropLast(1) + "*"
                else -> "$cur*"
            }
        } else {
            "$cur*"
        }
        _dialBuffer.value = next
        lastDialKey = S40Key.STAR
        lastDialKeyTime = now
    }

    fun insertSymbol(sym: String) {
        commitT9Word()
        val isNoteTitle = currentScreen.value is S40Screen.NoteEdit && _composeFocusRecipient.value
        val ed = if (isNoteTitle) recipientEditor else bodyEditor
        if (!isNoteTitle) {
            syncBodyEditorMaxLength(currentScreen.value, ed.snapshot().text + sym)
        }
        ed.insertText(sym)
        syncEditorStates()
        if (!isNoteTitle && ed.wasLastEditTruncated()) {
            notifyCharLimitReached(ed.getMaxLength())
        }
    }

    private fun openSymbolPicker(
        initialTab: Int = NokiaNativeBridge.SYMBOL_TAB_EMOJI,
        onInsert: (String) -> Unit = { sym -> insertSymbol(sym) }
    ) {
        lastTapKey = null
        _symbolPicker.value = SymbolPickerState(
            activeTab = initialTab,
            inTabBar = true,
            selectedIndex = 0,
            onInsert = onInsert
        )
    }

    fun closeSymbolPicker() {
        _symbolPicker.value = null
    }

    fun selectSymbolPickerTab(tabIndex: Int) {
        val current = _symbolPicker.value ?: return
        val safeTab = if (tabIndex == NokiaNativeBridge.SYMBOL_TAB_SYMBOL) {
            NokiaNativeBridge.SYMBOL_TAB_SYMBOL
        } else {
            NokiaNativeBridge.SYMBOL_TAB_EMOJI
        }
        _symbolPicker.value = current.copy(activeTab = safeTab, inTabBar = true, selectedIndex = 0)
    }

    fun pickSymbolPickerCell(cellIndex: Int) {
        val current = _symbolPicker.value ?: return
        val palette = if (current.activeTab == NokiaNativeBridge.SYMBOL_TAB_SYMBOL) {
            InputEngine.commonSymbols
        } else {
            InputEngine.emojiPalette
        }
        val chosen = palette.getOrNull(cellIndex)
        _symbolPicker.value = null
        if (!chosen.isNullOrEmpty()) {
            current.onInsert(chosen)
        }
    }

    // Shortcuts router
    fun openShortcut(id: String) {
        when (id) {
            "go_to" -> navigateTo(S40Screen.GoToShortcuts)
            "menu" -> navigateTo(S40Screen.MainMenu)
            "contacts" -> navigateTo(S40Screen.ContactsList)
            "camera" -> navigateTo(S40Screen.CameraApp)
            "create_sms" -> navigateTo(S40Screen.MessageCompose("SMS"))
            "gallery" -> navigateTo(S40Screen.GalleryHome)
            "files" -> navigateTo(S40Screen.FileManagerHome())
            "games" -> navigateTo(S40Screen.ApplicationsHome)
            "apps" -> navigateTo(S40Screen.ApplicationsHome)
            "calendar" -> navigateTo(S40Screen.CalendarMonth)
            "music" -> navigateTo(S40Screen.MusicSongs)
            "radio" -> navigateTo(S40Screen.FmRadio)
            "browser" -> navigateTo(S40Screen.WebBrowserView(settings.value.browserHome))
            "alarms" -> navigateTo(S40Screen.AlarmClock)
            "calculator" -> navigateTo(S40Screen.Calculator)
            "notes" -> navigateTo(S40Screen.NotesList)
            "bluetooth" -> navigateTo(S40Screen.BluetoothManager)
            "profiles" -> navigateTo(S40Screen.ProfilesList)
            "dual_sim", "dialer" -> navigateTo(S40Screen.Dialer)
            "flashlight" -> toggleFlashlight()
            else -> navigateTo(S40Screen.GoToShortcuts)
        }
    }

    private fun unlockKeypadWithSecurityCheck() {
        val st = settings.value
        if (st.securityKeyguard) {
            showDialog(S40Dialog("Security keyguard", "Enter security code:", isInput = true, isPassword = true, isNumeric = true, inputLabel = "Code", inputInitial = "", onConfirmText = { entered ->
                if (entered == settings.value.securityCode) {
                    _keyguardLocked.value = false
                    _lockedEmergencyBuffer.value = ""
                } else {
                    soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                }
            }))
        } else {
            _keyguardLocked.value = false
            _lockedEmergencyBuffer.value = ""
        }
    }

    fun handleGsmMmiCommand(raw: String): Boolean {
        val cmd = SimToolkitEngine.parseGsmMmiCommand(raw) ?: return false
        val st = settings.value
        val sim = com.example.engine.S40SystemActions.readDeviceSimInfo(getApplication())
        _simInfo.value = sim
        when (cmd) {
            is GsmMmiCommand.ShowImei -> {
                showDialog(
                    S40Dialog(
                        title = "Phone info",
                        message = buildString {
                            appendLine("Model: ${st.modelProfile.displayName} (${st.modelProfile.rmCode})")
                            appendLine("Software: ${st.modelProfile.firmware}")
                            appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                            append("SIM: ${sim.operatorLabel.ifBlank { st.sim1Name }}")
                        }
                    )
                )
            }
            is GsmMmiCommand.UnblockPinWithPuk -> {
                when {
                    cmd.puk != st.simPukCode -> {
                        soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                        val nextPuk = (st.simPukRetriesLeft - 1).coerceAtLeast(0)
                        setSetting("sim_puk_retries", nextPuk.toString())
                        showDialog(S40Dialog("PUK error", "Wrong PUK code. $nextPuk attempts remaining.", isError = true))
                    }
                    cmd.newPin != cmd.confirmPin || cmd.newPin.length !in 4..8 || !cmd.newPin.all { it.isDigit() } -> {
                        soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                        showDialog(S40Dialog("PIN error", "New PIN codes must match and be 4-8 digits.", isError = true))
                    }
                    else -> {
                        applyPukUnlockWithNewPin(cmd.newPin)
                        showDialog(S40Dialog("SIM unblocked", "PIN code changed and SIM card unlocked."))
                    }
                }
            }
            is GsmMmiCommand.ChangePin -> {
                when {
                    localPukBlockedOverride ?: st.simPukBlocked -> {
                        showDialog(S40Dialog("SIM PUK locked", "Use **05*PUK*NEWPIN*NEWPIN# to unblock SIM.", isError = true))
                    }
                    cmd.oldPin != st.simPinCode -> {
                        soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                        val next = (st.simPinRetriesLeft - 1).coerceAtLeast(0)
                        setSetting("sim_pin_retries", next.toString())
                        if (next <= 0) {
                            localPukBlockedOverride = true
                            pinVerifiedForSession = false
                            setSetting("sim_puk_blocked", "true")
                            showDialog(S40Dialog("PIN blocked", "SIM PUK locked! Enter PUK code to unblock.", isError = true))
                        } else {
                            showDialog(S40Dialog("Wrong PIN", "Incorrect current PIN. $next attempts left.", isError = true))
                        }
                    }
                    cmd.newPin != cmd.confirmPin || cmd.newPin.length !in 4..8 || !cmd.newPin.all { it.isDigit() } -> {
                        showDialog(S40Dialog("PIN error", "New PIN codes must match and be 4-8 digits.", isError = true))
                    }
                    else -> {
                        setSetting("sim_pin_code", cmd.newPin)
                        setSetting("sim_pin_retries", "3")
                        showDialog(S40Dialog("PIN code", "PIN code changed successfully."))
                    }
                }
            }
            is GsmMmiCommand.ActivateDivertAll -> {
                setSetting("divert_number", cmd.targetNumber)
                setSetting("divert_all_calls", "true")
                setSetting("call_divert", "true")
                showDialog(S40Dialog("Call divert", "All voice calls diverted to:\n${cmd.targetNumber}"))
            }
            is GsmMmiCommand.QueryDivertAll -> {
                val activeList = buildList {
                    if (st.divertAllCalls) add("All voice calls")
                    if (st.divertIfBusy) add("If busy")
                    if (st.divertIfNotAnswered) add("If not answered")
                    if (st.divertIfOutOfReach) add("If out of reach")
                }
                val msg = if (activeList.isEmpty()) {
                    "All voice call diverts are inactive."
                } else {
                    "Active: ${activeList.joinToString(", ")}\nTo: ${st.divertNumber.ifBlank { "Not set" }}"
                }
                showDialog(S40Dialog("Call divert status", msg))
            }
            is GsmMmiCommand.CancelDivertAll -> {
                setSetting("divert_all_calls", "false")
                setSetting("call_divert", (st.divertIfBusy || st.divertIfNotAnswered || st.divertIfOutOfReach).toString())
                showDialog(S40Dialog("Call divert", "All voice calls divert cancelled."))
            }
            is GsmMmiCommand.CancelAllDiverts -> {
                cancelAllDiverts(showResultDialog = true)
            }
            is GsmMmiCommand.QueryCallBarring -> {
                val active = buildList {
                    if (st.callBarring || st.callBarringOutgoing) add("Outgoing calls")
                    if (st.callBarringInternational) add("International calls")
                    if (st.callBarringIncoming) add("Incoming calls")
                }
                showDialog(
                    S40Dialog(
                        "Call barring",
                        if (active.isEmpty()) "No active call barrings." else "Barred: ${active.joinToString(", ")}"
                    )
                )
            }
            is GsmMmiCommand.UssdServiceCode -> {
                if (cmd.code == "*#0000#") {
                    showDialog(
                        S40Dialog(
                            title = "Software version",
                            message = "${st.modelProfile.displayName}\n${st.modelProfile.firmware}\n${st.modelProfile.rmCode}\n${st.modelProfile.edition}"
                        )
                    )
                    return true
                }
                if (st.flightMode || !sim.hasReadySim) {
                    showDialog(
                        S40Dialog(
                            title = "Network error",
                            message = if (st.flightMode) "Turn off Flight mode for USSD requests." else "No ready SIM card for ${cmd.code}.",
                            isError = true
                        )
                    )
                    return true
                }
                val op = sim.operatorLabel.ifBlank { "No service" }
                val body = when (cmd.code) {
                    "*121#", "*123#", "*198#" -> "$op USSD (${cmd.code})\nSIM: ${st.sim1Name} active\nAPN: ${st.configApn}\nData used: ${st.packetDataKb} KB"
                    else -> "$op response for ${cmd.code}:\nRequest completed."
                }
                showDialog(S40Dialog("Service result", body))
            }
        }
        return true
    }

    // Calls: authentic Nokia S40 in-OS calling, Call Divert/Barring, & multi-party Conference Calls
    fun placeCall(number: String, knownName: String? = null, explicitSim: String? = null) {
        val st = settings.value
        val cleanNum = NokiaNativeBridge.telNormalizeNumber(number)
        if (cleanNum.isEmpty()) {
            showToast("Enter a phone number")
            return
        }
        val sim = com.example.engine.S40SystemActions.readDeviceSimInfo(getApplication())
        _simInfo.value = sim
        val simStateId = when (sim.status) {
            DeviceSimStatus.READY -> NokiaNativeBridge.SimStateId.READY
            DeviceSimStatus.PIN_LOCKED -> NokiaNativeBridge.SimStateId.PIN_LOCKED
            DeviceSimStatus.PUK_LOCKED -> NokiaNativeBridge.SimStateId.PUK_LOCKED
            DeviceSimStatus.NO_SIM -> NokiaNativeBridge.SimStateId.ABSENT
            DeviceSimStatus.NO_CELLULAR -> NokiaNativeBridge.SimStateId.UNKNOWN
        }
        val pukBlocked = (localPukBlockedOverride ?: st.simPukBlocked) || sim.status == DeviceSimStatus.PUK_LOCKED
        val inContacts = st.fixedDialling && contacts.value.any {
            NokiaNativeBridge.telNormalizeNumber(it.phone) == cleanNum
        }
        val auth = NokiaNativeBridge.telEvaluateCall(
            rawNumber = cleanNum,
            flightMode = st.flightMode,
            simState = simStateId,
            pukBlocked = pukBlocked,
            barOutgoing = st.callBarring || st.callBarringOutgoing,
            barInternational = st.callBarringInternational,
            fixedDialling = st.fixedDialling,
            inContacts = inContacts
        )
        when (auth) {
            NokiaNativeBridge.CallAuthResult.ERR_EMPTY -> {
                showToast("Enter a phone number")
                return
            }
            NokiaNativeBridge.CallAuthResult.ERR_MMI_COMMAND -> {
                if (handleGsmMmiCommand(cleanNum)) {
                    _dialBuffer.value = ""
                    return
                }
            }
            NokiaNativeBridge.CallAuthResult.ERR_FLIGHT_MODE -> {
                showDialog(S40Dialog("Flight mode", "Turn off Flight mode to place calls?", isConfirm = true, onConfirm = {
                    setSetting("flight_mode", "false")
                }))
                return
            }
            NokiaNativeBridge.CallAuthResult.ERR_PUK_LOCKED -> {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                promptPukUnlock()
                return
            }
            NokiaNativeBridge.CallAuthResult.ERR_PIN_LOCKED -> {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showDialog(S40Dialog(title = "SIM locked", message = "SIM card is locked. Only emergency calls (112) allowed.", isError = true))
                return
            }
            NokiaNativeBridge.CallAuthResult.ERR_NO_SIM -> {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showDialog(S40Dialog(title = "No SIM card", message = "Insert a SIM card to place calls. Emergency calls (112) are allowed.", isError = true))
                return
            }
            NokiaNativeBridge.CallAuthResult.ERR_BARRED_OUTGOING -> {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("Outgoing calls barred")
                return
            }
            NokiaNativeBridge.CallAuthResult.ERR_BARRED_INTERNATIONAL -> {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("International calls barred")
                return
            }
            NokiaNativeBridge.CallAuthResult.ERR_FIXED_DIALLING -> {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("Fixed dialling: number not allowed")
                return
            }
            NokiaNativeBridge.CallAuthResult.ALLOW,
            NokiaNativeBridge.CallAuthResult.ALLOW_EMERGENCY -> Unit
        }
        val isEmergency = auth == NokiaNativeBridge.CallAuthResult.ALLOW_EMERGENCY
        if (_inCall.value != null) {
            _dialBuffer.value = ""
            addCallParticipant(cleanNum, knownName)
            return
        }
        val emergencyLabel = if (isEmergency) NokiaNativeBridge.telEmergencyServiceLabel(cleanNum) else ""
        val name = when {
            emergencyLabel.isNotBlank() -> emergencyLabel
            !knownName.isNullOrBlank() -> knownName
            else -> contacts.value.find {
                it.phone.replace(" ", "") == cleanNum
            }?.name ?: cleanNum
        }
        val s1Display = displaySimLabel(1, st, sim)
        val s2Display = displaySimLabel(2, st, sim)
        val slotLabel = when {
            !explicitSim.isNullOrBlank() -> explicitSim
            isEmergency && (st.flightMode || !sim.hasReadySim) -> "Emergency"
            isEmergency -> if (sim.sim1Ready) s1Display else if (sim.sim2Ready) s2Display else "Emergency"
            else -> {
                when (
                    NokiaNativeBridge.settingsResolveSimSlot(
                        kind = NokiaNativeBridge.SimActionKind.CALL,
                        dualSimMode = st.dualSimMode,
                        defaultPref = st.defaultCallSim,
                        sim1Ready = sim.sim1Ready,
                        sim2Ready = sim.sim2Ready
                    )
                ) {
                    NokiaNativeBridge.SimSlotResolution.ASK -> {
                        val s1Sub = sim.sim1Label.takeIf { it.isNotBlank() && it != s1Display } ?: "Slot 1"
                        val s2Sub = sim.sim2Label.takeIf { it.isNotBlank() && it != s2Display } ?: "Slot 2"
                        _simPickerPrompt.value = SimPickerState(
                            title = "Select SIM to call",
                            subtitle = cleanNum,
                            options = listOf(
                                SimPickerOption(1, s1Display, s1Sub),
                                SimPickerOption(2, s2Display, s2Sub)
                            ),
                            selectedIndex = 0,
                            onConfirm = { chosen ->
                                placeCall(number = cleanNum, knownName = knownName, explicitSim = chosen.label)
                            }
                        )
                        return
                    }
                    NokiaNativeBridge.SimSlotResolution.SIM_1 -> s1Display
                    NokiaNativeBridge.SimSlotResolution.SIM_2 -> s2Display
                    NokiaNativeBridge.SimSlotResolution.NONE -> {
                        if (isEmergency) {
                            "Emergency"
                        } else {
                            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                            showDialog(
                                S40Dialog(
                                    title = "SIM not available",
                                    message = "Active SIM mode (${st.dualSimMode}) has no ready SIM. Change Dual SIM in Settings.",
                                    isError = true
                                )
                            )
                            return
                        }
                    }
                }
            }
        }
        val firstParticipant = CallParticipant(
            id = 1,
            number = cleanNum,
            contactName = name,
            isHeld = false,
            isInConference = false,
            isConnected = false,
            durationSeconds = 0
        )
        nextCallParticipantId = 2
        if (_mediaState.value.isPlaying || _mediaState.value.fmPlaying || _mediaState.value.fmBuffering) {
            stopMusic()
        }
        callSessionJob?.cancel()
        _inCall.value = InCallState(
            number = cleanNum,
            contactName = name,
            isConnected = false,
            simSlot = slotLabel,
            callerIdHidden = st.callerId == "No",
            statusNote = if (!sim.hasReadySim && isEmergency) "Emergency call" else "Calling...",
            participants = listOf(firstParticipant),
            isConference = false,
            conferenceHeld = false
        )
        callSessionJob = viewModelScope.launch {
            delay(1400L)
            val active = _inCall.value
            if (active != null && active.participants.any { it.id == 1 && !it.isConnected }) {
                val updatedList = active.participants.map { p ->
                    if (p.id == 1) p.copy(isConnected = true) else p
                }
                _inCall.value = active.copy(
                    isConnected = true,
                    statusNote = if (settings.value.hasAnyCallDivert) "Divert active" else "",
                    participants = updatedList
                )
            }
        }
    }

    fun addCallParticipant(number: String, knownName: String? = null) {
        val st = settings.value
        val cur = _inCall.value ?: run {
            placeCall(number, knownName)
            return
        }
        val cleanNum = number.trim().replace(" ", "")
        if (cleanNum.isEmpty()) {
            showToast("Enter a phone number")
            return
        }
        if (cur.participants.size >= 5) {
            showToast("Max 5 conference participants")
            return
        }
        if (st.callBarring || st.callBarringOutgoing) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Outgoing calls barred")
            return
        }
        val sim = com.example.engine.S40SystemActions.readDeviceSimInfo(getApplication())
        _simInfo.value = sim
        val isEmergency = cleanNum in setOf("112", "911", "100", "101", "102", "108", "999")
        if ((!sim.hasReadySim || st.flightMode || (localPukBlockedOverride ?: st.simPukBlocked)) && !isEmergency) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("SIM unavailable for second call")
            return
        }
        val name = knownName?.takeIf { it.isNotBlank() } ?: contacts.value.find {
            it.phone.replace(" ", "") == cleanNum
        }?.name ?: cleanNum
        val newId = nextCallParticipantId++
        val heldExisting = cur.participants.map { p ->
            if (cur.isConference && p.isInConference) p else p.copy(isHeld = true)
        }
        val newLeg = CallParticipant(
            id = newId,
            number = cleanNum,
            contactName = name,
            isHeld = false,
            isInConference = false,
            isConnected = false,
            durationSeconds = 0
        )
        _inCall.value = cur.copy(
            number = cleanNum,
            contactName = name,
            isConnected = false,
            isHeld = false,
            conferenceHeld = if (cur.isConference) true else cur.conferenceHeld,
            statusNote = "Calling $name...",
            participants = heldExisting + newLeg
        )
        callSessionJob?.cancel()
        callSessionJob = viewModelScope.launch {
            delay(1400L)
            val live = _inCall.value ?: return@launch
            if (live.participants.any { it.id == newId && !it.isConnected }) {
                val connectedList = live.participants.map { p ->
                    if (p.id == newId) p.copy(isConnected = true) else p
                }
                _inCall.value = live.copy(
                    isConnected = true,
                    statusNote = if (settings.value.hasAnyCallDivert) "Divert active" else "",
                    participants = connectedList
                )
            }
        }
    }

    fun swapCalls() {
        val cur = _inCall.value ?: return
        if (cur.participants.size < 2) {
            showToast("Only one active call")
            return
        }
        if (cur.isConference) {
            val privateLegs = cur.participants.filter { !it.isInConference }
            if (privateLegs.isEmpty()) {
                val nextConfHeld = !cur.conferenceHeld
                _inCall.value = cur.copy(conferenceHeld = nextConfHeld, isHeld = nextConfHeld)
                return
            }
            val nextConfHeld = !cur.conferenceHeld
            val updated = cur.participants.map { p ->
                if (!p.isInConference) p.copy(isHeld = !nextConfHeld) else p
            }
            val activeLeg = if (nextConfHeld) updated.firstOrNull { !it.isInConference && !it.isHeld } else updated.firstOrNull { it.isInConference }
            _inCall.value = cur.copy(
                conferenceHeld = nextConfHeld,
                isHeld = false,
                number = activeLeg?.number ?: cur.number,
                contactName = if (nextConfHeld) (activeLeg?.contactName ?: cur.contactName) else "Conference (${updated.count { it.isInConference }})",
                participants = updated
            )
            showToast(if (nextConfHeld) "Swapped to ${activeLeg?.contactName}" else "Swapped to Conference")
            return
        }
        val flipped = cur.participants.map { it.copy(isHeld = !it.isHeld) }
        val activeLeg = flipped.firstOrNull { !it.isHeld } ?: flipped.first()
        _inCall.value = cur.copy(
            number = activeLeg.number,
            contactName = activeLeg.contactName,
            isConnected = activeLeg.isConnected,
            isHeld = activeLeg.isHeld,
            durationSeconds = activeLeg.durationSeconds,
            participants = flipped
        )
        showToast("Swapped to ${activeLeg.contactName}")
    }

    fun mergeConferenceCall() {
        val cur = _inCall.value ?: return
        if (cur.participants.size < 2) {
            showToast("Add another call first")
            return
        }
        val updated = cur.participants.map { p ->
            if (p.isConnected) p.copy(isHeld = false, isInConference = true) else p
        }
        val confCount = updated.count { it.isInConference }
        if (confCount < 2) {
            showToast("Wait for second call to connect")
            return
        }
        _inCall.value = cur.copy(
            contactName = "Conference ($confCount)",
            isConference = true,
            conferenceHeld = false,
            isHeld = false,
            isConnected = true,
            statusNote = "Conference active",
            participants = updated
        )
        showToast("Conference call ($confCount) active")
    }

    fun splitConferenceParticipant(participantId: Int) {
        val cur = _inCall.value ?: return
        val target = cur.participants.find { it.id == participantId } ?: return
        val updated = cur.participants.map { p ->
            if (p.id == participantId) p.copy(isInConference = false, isHeld = false)
            else p.copy(isInConference = true, isHeld = true)
        }
        _inCall.value = cur.copy(
            number = target.number,
            contactName = target.contactName,
            isConference = true,
            conferenceHeld = true,
            isHeld = false,
            isConnected = target.isConnected,
            statusNote = "Private call",
            participants = updated
        )
        showToast("Private call: ${target.contactName}")
    }

    fun toggleHoldCall() {
        val cur = _inCall.value ?: return
        if (cur.isConference) {
            val next = !cur.conferenceHeld
            _inCall.value = cur.copy(conferenceHeld = next, isHeld = next)
            showToast(if (next) "Conference on hold" else "Conference resumed")
            return
        }
        if (cur.participants.size <= 1) {
            val next = !cur.isHeld
            _inCall.value = cur.copy(
                isHeld = next,
                participants = cur.participants.map { it.copy(isHeld = next) }
            )
            showToast(if (next) "Call on hold" else "Call resumed")
            return
        }
        swapCalls()
    }

    fun endActiveCallLeg() {
        val cur = _inCall.value ?: return
        if (cur.participants.size <= 1) {
            endCall()
            return
        }
        val toEnd = cur.activeParticipant ?: cur.participants.first()
        val remaining = cur.participants.filterNot { it.id == toEnd.id }
        viewModelScope.launch {
            repository.addCallLog(
                CallLogEntity(
                    name = toEnd.contactName,
                    number = toEnd.number,
                    type = "DIALLED",
                    durationSeconds = toEnd.durationSeconds
                )
            )
        }
        if (remaining.isEmpty()) {
            endCall()
            return
        }
        val resumed = if (remaining.size == 1) {
            val solo = remaining.first().copy(isHeld = false, isInConference = false)
            cur.copy(
                number = solo.number,
                contactName = solo.contactName,
                isConnected = solo.isConnected,
                isHeld = false,
                isConference = false,
                conferenceHeld = false,
                durationSeconds = solo.durationSeconds,
                statusNote = "",
                participants = listOf(solo)
            )
        } else {
            val norm = remaining.mapIndexed { idx, p ->
                if (idx == 0 && !cur.isConference) p.copy(isHeld = false) else p
            }
            val head = norm.firstOrNull { !it.isHeld } ?: norm.first()
            val stillConf = norm.count { it.isInConference } >= 2
            cur.copy(
                number = head.number,
                contactName = if (stillConf) "Conference (${norm.count { it.isInConference }})" else head.contactName,
                isConnected = head.isConnected,
                isHeld = false,
                isConference = stillConf,
                conferenceHeld = if (stillConf) false else cur.conferenceHeld,
                participants = norm
            )
        }
        _inCall.value = resumed
        showToast("Ended call with ${toEnd.contactName}")
    }

    fun promptAddCallParticipant() {
        showDialog(
            S40Dialog(
                title = "New call",
                message = "Enter number to add to call:",
                isInput = true,
                isNumeric = true,
                inputLabel = "Number",
                inputInitial = "",
                onConfirmText = { entered ->
                    val clean = entered.trim()
                    if (clean.isNotEmpty()) addCallParticipant(clean)
                }
            )
        )
    }

    fun openInCallOptionsMenu() {
        val cur = _inCall.value ?: return
        val hasMulti = cur.participants.size >= 2
        val confMembers = cur.participants.filter { it.isInConference && cur.isConference }
        val nonConfLegs = cur.participants.filter { !it.isInConference }
        setContextMenu(
            buildList {
                add(
                    ContextOption("hold", if (cur.isHeld || (cur.isConference && cur.conferenceHeld)) "Unhold" else "Hold") {
                        toggleHoldCall()
                    }
                )
                add(ContextOption("mute", if (cur.isMuted) "Unmute" else "Mute") {
                    _inCall.value?.let { _inCall.value = it.copy(isMuted = !it.isMuted) }
                })
                add(ContextOption("spkr", if (cur.isSpeaker) "Handset" else "Loudspeaker") {
                    _inCall.value?.let { _inCall.value = it.copy(isSpeaker = !it.isSpeaker) }
                })
                if (cur.participants.size < 5) {
                    add(ContextOption("add_call", "New call") { promptAddCallParticipant() })
                    val savedContacts = contacts.value.take(4)
                    if (savedContacts.isNotEmpty()) {
                        add(ContextOption("add_contact", "Add from Contacts") {
                            setContextMenu(
                                savedContacts.map { c ->
                                    ContextOption("call_c_${c.id}", "${c.name} (${c.phone})") {
                                        addCallParticipant(c.phone, c.name)
                                    }
                                }
                            )
                        })
                    }
                }
                if (hasMulti && (!cur.isConference || nonConfLegs.isNotEmpty())) {
                    add(ContextOption("swap", "Swap") { swapCalls() })
                    add(ContextOption("merge", "Conference") { mergeConferenceCall() })
                }
                if (cur.isConference && confMembers.size >= 2) {
                    confMembers.forEach { member ->
                        add(ContextOption("split_${member.id}", "Private: ${member.contactName}") {
                            splitConferenceParticipant(member.id)
                        })
                    }
                }
                if (hasMulti) {
                    add(ContextOption("end_active", "End active call") { endActiveCallLeg() })
                }
                add(ContextOption("end_all", if (hasMulti) "End all calls" else "End call") { endCall() })
            }
        )
    }

    fun endCall() {
        callSessionJob?.cancel()
        callSessionJob = null
        val call = _inCall.value ?: return
        _inCall.value = null
        val legs = if (call.participants.isNotEmpty()) {
            call.participants
        } else {
            listOf(
                CallParticipant(
                    id = 1,
                    number = call.number,
                    contactName = call.contactName,
                    isConnected = call.isConnected,
                    durationSeconds = call.durationSeconds
                )
            )
        }
        val loggedDuration = maxOf(call.durationSeconds, legs.maxOfOrNull { it.durationSeconds } ?: 0)
        viewModelScope.launch {
            legs.forEach { leg ->
                repository.addCallLog(
                    CallLogEntity(
                        name = leg.contactName,
                        number = leg.number,
                        type = "DIALLED",
                        durationSeconds = leg.durationSeconds
                    )
                )
            }
            repository.setSetting("last_call_sec", loggedDuration.toString())
            repository.setSetting("total_dialled_sec", (settings.value.totalDialledSec + loggedDuration).toString())
        }
        if (settings.value.summaryAfterCall) {
            showToast("Call ended • ${formatDuration(loggedDuration)}")
        }
    }

    // SIM Toolkit (STK) Services App helpers
    fun currentStkMenu(): Pair<String, List<SimToolkitItem>> {
        val root = SimToolkitEngine.buildStkRootMenu(settings.value, _simInfo.value, _radioState.value)
        return SimToolkitEngine.resolveStkPath(root, _stkPath.value)
    }

    fun activateStkItem(index: Int) {
        if (!shouldShowSimServices()) {
            showToast("SIM services unavailable")
            return
        }
        val (_, items) = currentStkMenu()
        val item = items.getOrNull(index.coerceIn(0, (items.size - 1).coerceAtLeast(0))) ?: return
        when (item.action) {
            SimToolkitAction.OPEN_SUBMENU -> {
                _stkPath.value = _stkPath.value + item.id
                _selectedIndex.value = 0
                NokiaNativeBridge.uiSetSelectedIndex(0)
            }
            SimToolkitAction.SHOW_INFO -> {
                showDialog(S40Dialog(item.title, item.payload))
            }
            SimToolkitAction.DIAL_NUMBER -> {
                placeCall(item.payload, item.title)
            }
            SimToolkitAction.OPEN_CALL_DIVERT -> {
                navigateTo(S40Screen.CallDivertSettings)
            }
            SimToolkitAction.OPEN_ACCESS_CODES -> {
                navigateTo(S40Screen.AccessCodesSettings)
            }
            SimToolkitAction.LAUNCH_REAL_STK -> {
                val ok = com.example.engine.S40SystemActions.openRealSimToolkit(getApplication())
                if (!ok) {
                    showToast("System SIM Toolkit unavailable")
                }
            }
            SimToolkitAction.TOGGLE_CELL_INFO -> {
                refreshSimState()
                val sim = _simInfo.value
                val radio = _radioState.value
                showDialog(
                    S40Dialog(
                        title = "Cell info",
                        message = "SIM: ${sim.status.name}\nOperator: ${sim.operatorLabel.ifBlank { "No service" }}\nNetwork: ${radio.networkLabel.ifBlank { "None" }}\nSignal: ${radio.signalBars}/4 bars\nBattery: ${if (radio.batteryPercent >= 0) "${radio.batteryPercent}%" else "Unknown"}"
                    )
                )
            }
        }
    }

    fun openStkOptionsMenu() {
        val (_, items) = currentStkMenu()
        val idx = _selectedIndex.value.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        setContextMenu(
            buildList {
                if (items.isNotEmpty()) {
                    add(ContextOption("stk_open", "Select") { activateStkItem(idx) })
                }
                if (_stkPath.value.isNotEmpty()) {
                    add(ContextOption("stk_up", "Back") { navigateBack() })
                }
                add(ContextOption("stk_refresh", "Refresh SIM") {
                    refreshSimState()
                    showToast("SIM toolkit refreshed")
                })
                add(ContextOption("stk_exit", "Exit") { goHomeStandby() })
            }
        )
    }

    private fun openDialerOptions() {
        val num = _dialBuffer.value
        setContextMenu(
            buildList {
                if (num.isNotBlank()) {
                    add(ContextOption("call", "Call $num") { placeCall(num) })
                    add(ContextOption("sms", "Send message") {
                        _dialBuffer.value = ""
                        navigateTo(S40Screen.MessageCompose("SMS", initialRecipient = num))
                    })
                    add(ContextOption("save", "Save to contacts") {
                        showDialog(
                            S40Dialog(
                                title = "Save contact",
                                message = "Enter name for $num:",
                                isInput = true,
                                inputLabel = "Name",
                                inputInitial = "",
                                onConfirmText = { nameVal ->
                                    val cleanName = nameVal.trim().ifBlank { num }
                                    saveQuickContact(cleanName, num)
                                }
                            )
                        )
                    })
                }
                add(ContextOption("recent", "Recent calls") { navigateTo(S40Screen.CallLogList("ALL")) })
                add(ContextOption("contacts", "Contacts") { navigateTo(S40Screen.ContactsList) })
            }
        )
    }

    // Messaging actions (authentic Nokia S40 SMS/MMS two-step flow + SIM/PUK/Flight/PacketData checks)
    fun effectiveComposeType(declaredType: String): String {
        val base = declaredType.uppercase(Locale.US)
        if (base == "SMS" && (_composeForcedMms.value || _composeAttachments.value.isNotEmpty() || _composeSubject.value.isNotBlank())) {
            return "MMS"
        }
        return base
    }

    fun composeFormRowKeys(screen: S40Screen.MessageCompose): List<String> {
        val effType = effectiveComposeType(screen.type)
        val isMmsOrEmail = effType == "MMS" || effType == "AUDIO" || effType == "EMAIL"
        return buildList {
            add("TO")
            if (isMmsOrEmail) add("SUBJECT")
            add("BODY")
            _composeAttachments.value.indices.forEach { idx -> add("ATT_$idx") }
        }
    }

    fun setComposeFocusRow(screen: S40Screen.MessageCompose, rowIdx: Int) {
        val keys = composeFormRowKeys(screen)
        val clamped = rowIdx.coerceIn(0, (keys.size - 1).coerceAtLeast(0))
        _composeFocusRow.value = clamped
        _composeFocusRecipient.value = (keys.getOrNull(clamped) == "TO")
        _selectedIndex.value = clamped
        NokiaNativeBridge.uiSetSelectedIndex(clamped)
        syncComposeOrNoteSoftkeys(screen)
    }

    fun canSendCompose(screen: S40Screen.MessageCompose): Boolean {
        val recipients = com.example.data.MessageMetaUtils.parseUniqueRecipients(
            _composeRecipient.value,
            contacts.value
        )
        if (recipients.isEmpty()) return false
        val hasContent = _textBuffer.value.trim().isNotEmpty() || _composeAttachments.value.isNotEmpty()
        return hasContent
    }

    fun composeSoftkeys(screen: S40Screen.MessageCompose): Triple<String, String, String> {
        val keys = composeFormRowKeys(screen)
        val focusedKey = keys.getOrElse(_composeFocusRow.value.coerceIn(0, (keys.size - 1).coerceAtLeast(0))) { "BODY" }
        val center = when {
            focusedKey == "TO" -> "Select"
            focusedKey.startsWith("ATT_") -> "Options"
            canSendCompose(screen) -> "Send"
            else -> ""
        }
        val right = when {
            focusedKey == "TO" && (recipientEditor.snapshot().text.isNotEmpty() || recipientEditor.hasSelection()) -> "Clear"
            focusedKey == "SUBJECT" && _composeSubject.value.isNotEmpty() -> "Clear"
            focusedKey == "BODY" && (bodyEditor.snapshot().text.isNotEmpty() || bodyEditor.hasSelection() || _t9Digits.value.isNotEmpty()) -> "Clear"
            else -> "Back"
        }
        return Triple("Options", center, right)
    }

    fun convertComposeToMms() {
        val cur = currentScreen.value
        if (cur !is S40Screen.MessageCompose) return
        if (effectiveComposeType(cur.type) == "MMS") {
            showToast("Already MMS")
            return
        }
        _composeForcedMms.value = true
        syncBodyEditorMaxLength(cur)
        val keys = composeFormRowKeys(cur)
        val bodyIdx = keys.indexOf("BODY").coerceAtLeast(0)
        setComposeFocusRow(cur, bodyIdx)
        showToast("Converted to MMS", 1100L)
    }

    fun openComposeFilePicker() {
        _composeFilePickerActive.value = true
        navigateTo(S40Screen.FileManagerHome(pickMode = true))
    }

    fun addComposeRecipientFromContact(contact: ContactEntity, specificNumber: String? = null) {
        val curRaw = _composeRecipient.value
        val existing = com.example.data.MessageMetaUtils.parseUniqueRecipients(curRaw, contacts.value)
        val num = specificNumber?.trim().orEmpty().ifBlank { contact.allNumbers().firstOrNull()?.number.orEmpty() }
        if (num.isBlank()) {
            showToast("No number saved")
            return
        }
        val norm = com.example.data.MessageMetaUtils.normalizeNumber(num)
        if (existing.any { com.example.data.MessageMetaUtils.normalizeNumber(it.number) == norm }) {
            showToast("Already added")
            return
        }
        if (existing.size >= com.example.data.MessageMetaUtils.MAX_RECIPIENTS) {
            showToast("Max ${com.example.data.MessageMetaUtils.MAX_RECIPIENTS} recipients")
            return
        }
        val nextText = if (curRaw.isBlank()) num else "${curRaw.trim().trimEnd(',')}, $num"
        recipientEditor.setText(nextText, recordUndo = true)
        syncEditorStates()
        showToast("Added ${contact.name} (${existing.size + 1}/${com.example.data.MessageMetaUtils.MAX_RECIPIENTS})", 900L)
    }

    fun addComposeRecipientManual(rawInput: String): Boolean {
        val entries = rawInput.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (entries.isEmpty()) {
            showToast("Enter a number", 900L)
            return false
        }
        var curRaw = _composeRecipient.value
        var existing = com.example.data.MessageMetaUtils.parseUniqueRecipients(curRaw, contacts.value)
        var addedCount = 0
        var lastAdded = ""
        for (entry in entries) {
            if (existing.size >= com.example.data.MessageMetaUtils.MAX_RECIPIENTS) {
                showToast("Max ${com.example.data.MessageMetaUtils.MAX_RECIPIENTS} recipients")
                break
            }
            val norm = com.example.data.MessageMetaUtils.normalizeNumber(entry)
            if (norm.isBlank()) continue
            if (existing.any { com.example.data.MessageMetaUtils.normalizeNumber(it.number) == norm }) continue
            curRaw = if (curRaw.isBlank()) entry else "${curRaw.trim().trimEnd(',')}, $entry"
            existing = com.example.data.MessageMetaUtils.parseUniqueRecipients(curRaw, contacts.value)
            addedCount++
            lastAdded = entry
        }
        if (addedCount == 0) {
            if (existing.size < com.example.data.MessageMetaUtils.MAX_RECIPIENTS) {
                showToast("Already added", 900L)
            }
            return false
        }
        recipientEditor.setText(curRaw, recordUndo = true)
        syncEditorStates()
        showToast(
            if (addedCount == 1) "Added $lastAdded (${existing.size}/${com.example.data.MessageMetaUtils.MAX_RECIPIENTS})"
            else "Added $addedCount recipients (${existing.size}/${com.example.data.MessageMetaUtils.MAX_RECIPIENTS})",
            900L
        )
        return true
    }

    fun handleComposeCenterOk(screen: S40Screen.MessageCompose) {
        val keys = composeFormRowKeys(screen)
        val focusedKey = keys.getOrElse(_composeFocusRow.value.coerceIn(0, (keys.size - 1).coerceAtLeast(0))) { "BODY" }
        when {
            focusedKey == "TO" -> navigateTo(S40Screen.MessageSendTo(effectiveComposeType(screen.type)))
            focusedKey.startsWith("ATT_") -> {
                val attIdx = focusedKey.removePrefix("ATT_").toIntOrNull() ?: return
                openComposeAttachmentOptions(attIdx)
            }
            canSendCompose(screen) -> sendComposedMessage(screen)
            else -> Unit
        }
    }

    fun openComposeAttachmentOptions(attIndex: Int) {
        val att = _composeAttachments.value.getOrNull(attIndex) ?: return
        setContextMenu(
            listOf(
                ContextOption("view_att", "View") {
                    val match = files.value.find { it.resourceKey == att.path && att.path.isNotBlank() }
                        ?: files.value.find { it.name == att.name }
                    if (match != null) {
                        navigateTo(S40Screen.FileDetail(match.id))
                    } else {
                        showDialog(
                            S40Dialog(
                                title = "Attachment",
                                message = "${att.name}\nSize: ${att.sizeKb} KB\nType: ${att.mimeType}" +
                                    (if (att.compressed) "\nResized to fit MMS" else "")
                            )
                        )
                    }
                },
                ContextOption("rm_att", "Remove") {
                    removeComposeAttachmentAt(attIndex)
                }
            )
        )
    }

    fun setComposeSubject(subject: String) {
        val curScreen = currentScreen.value
        val baseType = if (curScreen is S40Screen.MessageCompose) curScreen.type else "MMS"
        val limit = com.example.engine.SmsMmsUtils.maxSubjectCharsForType(baseType)
        val trimmed = subject.take(limit)
        if (subject.length > limit) {
            notifyCharLimitReached(limit)
        }
        val wasSms = curScreen is S40Screen.MessageCompose && curScreen.type.equals("SMS", true) &&
            !_composeForcedMms.value && _composeSubject.value.isBlank() && _composeAttachments.value.isEmpty()
        _composeSubject.value = trimmed
        syncBodyEditorMaxLength(curScreen)
        if (wasSms && trimmed.isNotBlank()) {
            showToast("Converted to MMS", 1100L)
        }
    }

    fun totalComposeAttachmentsKb(): Int = _composeAttachments.value.sumOf { it.sizeKb.coerceAtLeast(1) }

    fun attachMediaToCompose(path: String, name: String, mimeType: String, sizeKb: Int): Boolean {
        val st = settings.value
        val maxLimitKb = st.mmsMaxSizeKb
        val curBody = com.example.engine.SmsMmsUtils.applyCharacterSupport(_textBuffer.value, st.smsCharacterSupport)
        val existingAttsKb = totalComposeAttachmentsKb()
        val projectedKb = com.example.engine.SmsMmsUtils.estimateMmsSizeKb(_composeSubject.value, curBody, existingAttsKb + sizeKb.coerceAtLeast(1))

        var finalPath = path
        var finalName = name.ifBlank { "attachment" }
        var finalMime = mimeType.ifBlank { "application/octet-stream" }
        var finalSizeKb = sizeKb.coerceAtLeast(1)
        var wasCompressed = false

        if (projectedKb > maxLimitKb) {
            val baseOverheadKb = com.example.engine.SmsMmsUtils.estimateMmsSizeKb(_composeSubject.value, curBody, existingAttsKb)
            val remainingBudgetKb = (maxLimitKb - baseOverheadKb).coerceAtLeast(0)
            if (com.example.engine.SmsMmsUtils.isImageMimeOrName(finalMime, finalName) && remainingBudgetKb > 8 && FileStorageEngine.isRealFilePath(path)) {
                val compressed = com.example.engine.SmsMmsUtils.compressImageForMms(
                    context = getApplication(),
                    sourcePath = path,
                    displayName = finalName,
                    maxTargetKb = remainingBudgetKb
                )
                if (compressed != null) {
                    finalPath = compressed.first.absolutePath
                    finalSizeKb = compressed.second
                    finalMime = "image/jpeg"
                    wasCompressed = true
                } else {
                    soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                    showDialog(
                        S40Dialog(
                            title = "File is too large for MMS",
                            message = "File is too large for MMS (${com.example.engine.SmsMmsUtils.formatMmsLimitLabel(maxLimitKb)} limit).",
                            isError = true
                        )
                    )
                    return false
                }
            } else {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showDialog(
                    S40Dialog(
                        title = "File is too large for MMS",
                        message = "File is too large for MMS (${com.example.engine.SmsMmsUtils.formatMmsLimitLabel(maxLimitKb)} limit).",
                        isError = true
                    )
                )
                return false
            }
        }

        val wasPlainSms = currentScreen.value.let { it is S40Screen.MessageCompose && it.type.equals("SMS", true) } &&
            !_composeForcedMms.value && _composeAttachments.value.isEmpty() && _composeSubject.value.isBlank()
        val updated = _composeAttachments.value + ComposeAttachment(
            path = finalPath,
            name = finalName,
            mimeType = finalMime,
            sizeKb = finalSizeKb,
            compressed = wasCompressed
        )
        _composeAttachments.value = updated
        _composeAttachment.value = updated.firstOrNull()
        syncBodyEditorMaxLength(currentScreen.value)
        val msg = when {
            wasPlainSms && wasCompressed -> "Photo resized to $finalSizeKb KB • Converted to MMS"
            wasPlainSms -> "Attached $finalName • Converted to MMS"
            wasCompressed -> "Photo resized to $finalSizeKb KB to fit MMS"
            else -> "Attached $finalName ($finalSizeKb KB)"
        }
        showToast(msg, 1300L)
        return true
    }

    fun attachFileItemToComposeFromPicker(file: FileItemEntity): Boolean {
        val ok = attachFileItemToCompose(file)
        if (!ok) return false
        _composeFilePickerActive.value = false
        // Return straight back to the same MessageCompose screen
        val stack = _backstack.value
        val composeIdx = stack.indexOfLast { it is S40Screen.MessageCompose }
        if (composeIdx >= 0 && composeIdx < stack.lastIndex) {
            val pops = stack.lastIndex - composeIdx
            _contextMenu.value = emptyList()
            _contextMenuIdx.value = 0
            NokiaNativeBridge.uiCloseContextMenu()
            _backstack.value = stack.subList(0, composeIdx + 1)
            repeat(pops) {
                NokiaNativeBridge.uiPopBack()
                if (_selectionHistory.size > 1) _selectionHistory.removeAt(_selectionHistory.lastIndex)
            }
            val targetCompose = _backstack.value.lastOrNull() as? S40Screen.MessageCompose
            if (targetCompose != null) {
                val keys = composeFormRowKeys(targetCompose)
                val lastAttIdx = keys.indexOfLast { it.startsWith("ATT_") }.coerceAtLeast(0)
                setComposeFocusRow(targetCompose, lastAttIdx)
            }
        }
        return true
    }

    fun attachFileItemToCompose(file: FileItemEntity): Boolean {
        val resolvedMime = when {
            file.mimeType.isNotBlank() -> file.mimeType
            file.folder == "Images" || file.folder == "Graphics" -> "image/jpeg"
            file.folder == "Music" -> "audio/mpeg"
            file.folder == "Recordings" -> "audio/amr"
            file.folder == "Videos" -> "video/3gpp"
            else -> "application/octet-stream"
        }
        return attachMediaToCompose(
            path = file.resourceKey,
            name = file.name,
            mimeType = resolvedMime,
            sizeKb = file.sizeKb.coerceAtLeast(1)
        )
    }

    fun attachContactCardToCompose(contact: ContactEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val vcardBody = com.example.engine.SmsMmsUtils.buildVCardPayload(contact)
        val safeName = contact.name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "Contact" }
        val file = withContext(Dispatchers.IO) {
            FileStorageEngine.writeTextFile(ctx, "Others", "$safeName.vcf", vcardBody)
        }
        val kb = ((file.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
        attachMediaToCompose(
            path = file.absolutePath,
            name = file.name,
            mimeType = "text/x-vcard",
            sizeKb = kb
        )
    }

    fun createVoiceClipForCompose() = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val fileName = "AudioMsg_$stamp.amr"
        val note = "Nokia S40 voice audio clip ($stamp)"
        val diskFile = withContext(Dispatchers.IO) {
            FileStorageEngine.writeTextFile(ctx, "Recordings", fileName, note)
        }
        val kb = ((diskFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(2)
        val entity = FileItemEntity(
            name = diskFile.name,
            folder = "Recordings",
            storage = "Phone",
            mimeType = "audio/amr",
            sizeKb = kb,
            resourceKey = diskFile.absolutePath,
            contentText = note
        )
        repository.addFile(entity)
        attachMediaToCompose(
            path = diskFile.absolutePath,
            name = diskFile.name,
            mimeType = "audio/amr",
            sizeKb = kb
        )
    }

    fun removeComposeAttachmentAt(index: Int) {
        val cur = _composeAttachments.value
        if (index !in cur.indices) return
        val updated = cur.toMutableList().apply { removeAt(index) }
        _composeAttachments.value = updated
        _composeAttachment.value = updated.firstOrNull()
        val curScreen = currentScreen.value
        syncBodyEditorMaxLength(curScreen)
        if (curScreen is S40Screen.MessageCompose) {
            val keys = composeFormRowKeys(curScreen)
            setComposeFocusRow(curScreen, _composeFocusRow.value.coerceIn(0, (keys.size - 1).coerceAtLeast(0)))
        }
        showToast("Attachment removed", 1000L)
    }

    fun removeComposeAttachment() {
        if (_composeAttachments.value.isEmpty()) return
        _composeAttachments.value = emptyList()
        _composeAttachment.value = null
        syncBodyEditorMaxLength(currentScreen.value)
        val trimmed = bodyEditor.wasLastEditTruncated()
        val limit = bodyEditor.getMaxLength()
        showToast(
            if (trimmed && limit != null) "Attachment removed • Trimmed to $limit chars" else "Attachment removed",
            1100L
        )
    }

    fun useMessageTemplate(template: String) {
        val stack = _backstack.value
        val previous = stack.getOrNull(stack.lastIndex - 1)
        if (previous is S40Screen.MessageCompose) {
            val existing = bodyEditor.snapshot().text
            val combined = if (existing.isBlank()) template else "$existing $template"
            syncBodyEditorMaxLength(previous, combined)
            bodyEditor.setText(combined, recordUndo = true)
            syncEditorStates()
            navigateBack()
            if (bodyEditor.wasLastEditTruncated()) {
                notifyCharLimitReached(bodyEditor.getMaxLength())
            } else {
                showToast("Template inserted", 800L)
            }
        } else {
            navigateTo(S40Screen.MessageCompose("SMS", initialBody = template))
        }
    }

    fun openMessageFromFolder(msg: MessageEntity) {
        if (msg.folder == "DRAFTS") {
            navigateTo(
                S40Screen.MessageCompose(
                    type = msg.type,
                    initialRecipient = msg.senderOrRecipient,
                    initialBody = msg.body,
                    editDraftId = msg.id,
                    initialSubject = msg.subject,
                    initialAttachmentPath = msg.attachmentPath,
                    initialAttachmentName = msg.attachmentName,
                    initialAttachmentMime = msg.attachmentMime,
                    initialAttachmentSizeKb = msg.attachmentSizeKb,
                    initialAttachmentsJson = msg.attachmentsJson
                )
            )
        } else {
            markMessageRead(msg.id)
            navigateTo(S40Screen.MessageRead(msg.id))
        }
    }

    fun replyToMessage(msg: MessageEntity, asMms: Boolean = false) {
        val isEmail = msg.type.equals("EMAIL", ignoreCase = true) && !asMms
        val targetType = when {
            isEmail -> "EMAIL"
            asMms -> "MMS"
            else -> "SMS"
        }
        val replySubject = if ((asMms || isEmail) && msg.subject.isNotBlank()) {
            if (msg.subject.startsWith("Re:", ignoreCase = true)) msg.subject else "Re: ${msg.subject}"
        } else ""
        navigateTo(
            S40Screen.MessageCompose(
                type = targetType,
                initialRecipient = msg.senderOrRecipient,
                initialSubject = replySubject
            )
        )
    }

    fun forwardMessage(msg: MessageEntity) {
        val fwdSubj = if (msg.subject.isNotBlank()) {
            if (msg.subject.startsWith("Fwd:", ignoreCase = true)) msg.subject else "Fwd: ${msg.subject}"
        } else ""
        navigateTo(
            S40Screen.MessageCompose(
                type = msg.type,
                initialRecipient = "",
                initialBody = msg.body,
                initialSubject = fwdSubj,
                initialAttachmentPath = msg.attachmentPath,
                initialAttachmentName = msg.attachmentName,
                initialAttachmentMime = msg.attachmentMime,
                initialAttachmentSizeKb = msg.attachmentSizeKb,
                initialAttachmentsJson = msg.attachmentsJson
            )
        )
    }

    fun moveMessageToSaved(msg: MessageEntity) = viewModelScope.launch {
        repository.updateMessage(
            msg.copy(
                folder = "SAVED",
                deliveryStatus = "Saved",
                isRead = true
            )
        )
        showToast("Moved to Saved items")
    }

    fun saveMessageAttachmentToGallery(msg: MessageEntity) = viewModelScope.launch {
        if (msg.attachmentName.isBlank() && msg.attachmentPath.isBlank()) {
            showToast("No attachment to save")
            return@launch
        }
        val ctx = getApplication<Application>()
        val targetFolder = FileStorageEngine.inferFolder(msg.attachmentName, msg.attachmentMime)
        val savedPath = if (FileStorageEngine.isRealFilePath(msg.attachmentPath)) {
            withContext(Dispatchers.IO) {
                FileStorageEngine.copyFileOnDisk(ctx, msg.attachmentPath, targetFolder, msg.attachmentName)?.absolutePath
            }
        } else null
        val finalName = if (savedPath != null) File(savedPath).name else msg.attachmentName
        repository.addFile(
            FileItemEntity(
                name = finalName,
                folder = targetFolder,
                storage = "Phone",
                mimeType = msg.attachmentMime.ifBlank { "application/octet-stream" },
                sizeKb = msg.attachmentSizeKb.coerceAtLeast(1),
                resourceKey = savedPath ?: msg.attachmentPath,
                contentText = "Saved from ${msg.type} (${msg.senderOrRecipient})"
            )
        )
        showToast("Saved $finalName to $targetFolder")
    }

    fun playMessageAudioAttachment(msg: MessageEntity) {
        val st = settings.value
        soundEngine.playLocalAudioFile(msg.attachmentPath, silent = st.isSilent)
        showToast("Playing ${msg.attachmentName.ifBlank { "Audio message" }}", 1200L)
    }

    fun sendComposedMessage(screen: S40Screen.MessageCompose) {
        if (isSendingMessage) return
        val effectiveType = effectiveComposeType(screen.type)
        val rawBody = _textBuffer.value.trim()
        val atts = _composeAttachments.value
        val to = _composeRecipient.value.trim()
        if (to.isEmpty()) {
            showToast("Add a recipient")
            setComposeFocusRow(screen, 0)
            return
        }
        if (rawBody.isEmpty() && atts.isEmpty()) {
            showToast("Write a message or add attachment")
            return
        }
        sendMessageToRecipient(effectiveType, to, popTwice = false)
    }

    private fun checkCellularSimReady(st: S40Settings, actionLabel: String): com.example.engine.DeviceSimInfo? {
        val pukBlocked = localPukBlockedOverride ?: st.simPukBlocked
        if (pukBlocked) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            promptPukUnlock()
            return null
        }
        val sim = com.example.engine.S40SystemActions.readDeviceSimInfo(getApplication())
        _simInfo.value = sim
        if (!sim.hasReadySim) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            val (title, msg) = when (sim.status) {
                com.example.engine.DeviceSimStatus.PIN_LOCKED ->
                    "SIM locked" to "SIM card is locked. Insert an unlocked SIM to $actionLabel."
                com.example.engine.DeviceSimStatus.PUK_LOCKED ->
                    "PUK required" to "SIM card is PUK locked. Unlock SIM to $actionLabel."
                else ->
                    "No SIM card" to "Insert a SIM card to $actionLabel."
            }
            showDialog(S40Dialog(title = title, message = msg, isError = true))
            return null
        }
        return sim
    }

    fun displaySimLabel(slot: Int, st: S40Settings, sim: com.example.engine.DeviceSimInfo?): String {
        return if (slot == 2) {
            if (st.sim2Name.isNotBlank() && st.sim2Name != "SIM 2") {
                st.sim2Name
            } else {
                sim?.sim2Label?.ifBlank { st.sim2Name.ifBlank { "SIM 2" } } ?: st.sim2Name.ifBlank { "SIM 2" }
            }
        } else {
            if (st.sim1Name.isNotBlank() && st.sim1Name != "SIM 1") {
                st.sim1Name
            } else {
                sim?.sim1Label?.ifBlank { sim.operatorLabel }?.ifBlank { st.sim1Name.ifBlank { "SIM 1" } }
                    ?: st.sim1Name.ifBlank { "SIM 1" }
            }
        }
    }

    fun sendMessageToRecipient(
        type: String,
        recipient: String,
        popTwice: Boolean = true,
        explicitSim: String? = null,
        confirmedMultiSend: Boolean = false
    ) {
        if (isSendingMessage) return
        val st = settings.value
        val effectiveType = effectiveComposeType(type)
        val rawBody = _textBuffer.value.trim()
        val body = if (effectiveType in setOf("SMS", "FLASH")) {
            com.example.engine.SmsMmsUtils.applyCharacterSupport(rawBody, st.smsCharacterSupport)
        } else {
            rawBody
        }
        val atts = _composeAttachments.value
        val firstAtt = atts.firstOrNull()
        val subj = _composeSubject.value.trim()
        val uniqueRecipients = com.example.data.MessageMetaUtils.parseUniqueRecipients(
            recipient,
            contacts.value,
            maxCount = com.example.data.MessageMetaUtils.MAX_RECIPIENTS
        )
        if (body.isEmpty() && atts.isEmpty()) {
            showToast("Empty message")
            return
        }
        if (uniqueRecipients.isEmpty()) {
            showToast("Enter number or contact")
            return
        }
        val toDisplay = uniqueRecipients.joinToString(", ") { it.number }

        val isCellularMessage = effectiveType in setOf("SMS", "MMS", "FLASH", "AUDIO")
        val isMultimedia = effectiveType in setOf("MMS", "AUDIO")
        val totalAttsKb = atts.sumOf { it.sizeKb.coerceAtLeast(1) }
        val totalMmsKb = if (isMultimedia) {
            com.example.engine.SmsMmsUtils.estimateMmsSizeKb(subj, body, totalAttsKb)
        } else 0
        if (isMultimedia && totalMmsKb > st.mmsMaxSizeKb) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showDialog(
                S40Dialog(
                    title = "File is too large for MMS",
                    message = "Message size ($totalMmsKb KB) exceeds MMS limit (${com.example.engine.SmsMmsUtils.formatMmsLimitLabel(st.mmsMaxSizeKb)}).",
                    isError = true
                )
            )
            return
        }

        // Pre-send charge confirmation when sending to >1 recipient
        if (uniqueRecipients.size > 1 && !confirmedMultiSend) {
            val confirmMsg = com.example.engine.SmsMmsUtils.chargeConfirmMessage(
                type = effectiveType,
                recipientCount = uniqueRecipients.size,
                body = body,
                characterSupport = st.smsCharacterSupport
            )
            showDialog(
                S40Dialog(
                    title = "Confirm send",
                    message = confirmMsg,
                    isConfirm = true,
                    leftSoftLabel = "Cancel",
                    rightSoftLabel = "Send",
                    onConfirm = {
                        sendMessageToRecipient(
                            type = effectiveType,
                            recipient = recipient,
                            popTwice = popTwice,
                            explicitSim = explicitSim,
                            confirmedMultiSend = true
                        )
                    }
                )
            )
            return
        }

        var sim: com.example.engine.DeviceSimInfo? = null
        var networkRejectReason: String? = null
        if (isCellularMessage) {
            sim = checkCellularSimReady(st, "send $effectiveType") ?: return
            if (effectiveType in setOf("SMS", "FLASH") && st.smsCenter.isBlank()) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("Set Message centre number in Msg. settings")
                return
            }
            if (st.flightMode) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                networkRejectReason = "Flight mode on"
            } else if (isMultimedia && !st.mobileDataEnabled) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                networkRejectReason = "Packet data off"
            }
        }

        val draftIdToRemove = _composeEditDraftId.value
        val simSlotLabel = if (effectiveType == "EMAIL") {
            "SMTP"
        } else if (!explicitSim.isNullOrBlank()) {
            explicitSim
        } else {
            val s1Ready = sim?.sim1Ready ?: false
            val s2Ready = sim?.sim2Ready ?: false
            val s1Display = displaySimLabel(1, st, sim)
            val s2Display = displaySimLabel(2, st, sim)
            when (
                NokiaNativeBridge.settingsResolveSimSlot(
                    kind = NokiaNativeBridge.SimActionKind.SMS,
                    dualSimMode = st.dualSimMode,
                    defaultPref = st.defaultSmsSim,
                    sim1Ready = s1Ready,
                    sim2Ready = s2Ready
                )
            ) {
                NokiaNativeBridge.SimSlotResolution.ASK -> {
                    val s1Sub = sim?.sim1Label?.takeIf { it.isNotBlank() && it != s1Display } ?: "Slot 1"
                    val s2Sub = sim?.sim2Label?.takeIf { it.isNotBlank() && it != s2Display } ?: "Slot 2"
                    _simPickerPrompt.value = SimPickerState(
                        title = "Select SIM to send",
                        subtitle = toDisplay,
                        options = listOf(
                            SimPickerOption(1, s1Display, s1Sub),
                            SimPickerOption(2, s2Display, s2Sub)
                        ),
                        selectedIndex = 0,
                        onConfirm = { chosen ->
                            sendMessageToRecipient(
                                type = effectiveType,
                                recipient = recipient,
                                popTwice = popTwice,
                                explicitSim = chosen.label,
                                confirmedMultiSend = true
                            )
                        }
                    )
                    return
                }
                NokiaNativeBridge.SimSlotResolution.SIM_1 -> s1Display
                NokiaNativeBridge.SimSlotResolution.SIM_2 -> s2Display
                NokiaNativeBridge.SimSlotResolution.NONE -> {
                    soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                    showDialog(
                        S40Dialog(
                            title = "SIM not available",
                            message = "Active SIM mode (${st.dualSimMode}) has no ready SIM. Change Dual SIM in Settings.",
                            isError = true
                        )
                    )
                    return
                }
            }
        }
        val smtpConfig = if (effectiveType == "EMAIL") com.example.engine.SmtpConfig.fromSettings(st) else null
        val isSmtpReady = smtpConfig != null && smtpConfig.isValid()

        if (effectiveType == "EMAIL" && isSmtpReady && !NokiaNativeBridge.mailIsValidEmail(uniqueRecipients[0].number)) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Enter a valid email address")
            return
        }

        if (effectiveType == "EMAIL" && isSmtpReady) {
            if (st.flightMode) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                networkRejectReason = "Flight mode on"
            } else if (!st.mobileDataEnabled) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                networkRejectReason = "Packet data off"
            }
        }

        isSendingMessage = true
        viewModelScope.launch {
            try {
                var smtpToast: String? = null
                var emailSentViaSmtp = false
                if (effectiveType == "EMAIL" && isSmtpReady && networkRejectReason == null) {
                    showToast("Sending via SMTP...", 1800L)
                    val emailSubj = subj.ifBlank { "Mail" }
                    val attFile = firstAtt?.path?.takeIf { FileStorageEngine.isRealFilePath(it) }?.let { File(it) }
                    val smtpRes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.engine.SmtpEmailClient.send(
                            config = smtpConfig,
                            toEmail = uniqueRecipients[0].number,
                            subject = emailSubj,
                            body = body,
                            attachmentFile = attFile,
                            attachmentName = firstAtt?.name.orEmpty(),
                            attachmentMime = firstAtt?.mimeType.orEmpty()
                        )
                    }
                    when (smtpRes) {
                        is com.example.engine.SmtpResult.Success -> {
                            emailSentViaSmtp = true
                            smtpToast = "Email sent via SMTP"
                        }
                        is com.example.engine.SmtpResult.Error -> {
                            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                            networkRejectReason = smtpRes.message
                        }
                    }
                }

                val perRecipientStatuses = uniqueRecipients.map { rec ->
                    if (networkRejectReason != null) {
                        com.example.data.RecipientDeliveryStatus(
                            number = rec.number,
                            displayName = rec.displayName,
                            status = "Failed",
                            errorReason = networkRejectReason
                        )
                    } else {
                        val okStatus = when {
                            effectiveType == "EMAIL" && emailSentViaSmtp -> "Sent (SMTP)"
                            effectiveType == "EMAIL" -> "Saved locally"
                            effectiveType in setOf("SMS", "FLASH") -> if (st.smsDeliveryReports) "Delivered" else "Sent"
                            isMultimedia -> if (st.mmsDeliveryReports) "Delivered" else "Sent"
                            else -> "Sent"
                        }
                        com.example.data.RecipientDeliveryStatus(
                            number = rec.number,
                            displayName = rec.displayName,
                            status = okStatus
                        )
                    }
                }
                val encodedAtts = com.example.data.MessageMetaUtils.encodeAttachments(
                    atts.map { com.example.data.MessageAttachmentEntry(it.path, it.name, it.mimeType, it.sizeKb, it.compressed) }
                )
                val encodedStatuses = com.example.data.MessageMetaUtils.encodeRecipientStatuses(perRecipientStatuses)

                val folder = when {
                    networkRejectReason != null -> "DRAFTS"
                    effectiveType == "EMAIL" -> "EMAIL"
                    effectiveType == "IM" -> "IM"
                    else -> "SENT"
                }
                val finalStatus = if (networkRejectReason != null) {
                    "Failed: $networkRejectReason"
                } else {
                    perRecipientStatuses.firstOrNull()?.status ?: "Sent"
                }
                val msgEntity = MessageEntity(
                    id = if (networkRejectReason != null && draftIdToRemove != null) draftIdToRemove else 0L,
                    folder = folder,
                    senderOrRecipient = toDisplay,
                    subject = when {
                        subj.isNotBlank() -> subj
                        effectiveType == "EMAIL" -> "Mail"
                        else -> ""
                    },
                    body = body,
                    isRead = true,
                    type = effectiveType,
                    attachmentPath = firstAtt?.path.orEmpty(),
                    attachmentName = firstAtt?.name.orEmpty(),
                    attachmentMime = firstAtt?.mimeType.orEmpty(),
                    attachmentSizeKb = totalAttsKb,
                    deliveryStatus = finalStatus,
                    simSlot = if (effectiveType == "EMAIL" && !emailSentViaSmtp && networkRejectReason == null) "Local" else simSlotLabel,
                    attachmentsJson = encodedAtts,
                    recipientStatusesJson = encodedStatuses
                )
                if (msgEntity.id != 0L) {
                    repository.updateMessage(msgEntity)
                } else {
                    val insertedId = repository.sendMessage(msgEntity)
                    if (networkRejectReason != null && insertedId > 0L) {
                        _composeEditDraftId.value = insertedId
                    }
                }
                if (networkRejectReason == null && draftIdToRemove != null) {
                    messages.value.find { it.id == draftIdToRemove && it.folder == "DRAFTS" }?.let { oldDraft ->
                        repository.deleteMessage(oldDraft)
                    }
                }
                if (networkRejectReason == null && isMultimedia) {
                    val nextKb = st.packetDataKb + totalMmsKb.coerceAtLeast(2)
                    repository.setSetting("packet_data_kb", nextKb.toString())
                }
                when {
                    networkRejectReason != null -> {
                        showDialog(
                            S40Dialog(
                                title = "Send failed",
                                message = "Network rejected message ($networkRejectReason). Saved in Drafts for retry.",
                                isError = true
                            )
                        )
                    }
                    smtpToast != null -> showToast(smtpToast)
                    effectiveType == "EMAIL" -> showToast("Saved locally (set SMTP in Mail settings)")
                    effectiveType == "FLASH" -> showToast(if (st.smsDeliveryReports) "Flash message sent • Delivered" else "Flash message sent")
                    effectiveType == "MMS" || effectiveType == "AUDIO" ->
                        showToast(
                            if (uniqueRecipients.size > 1) "MMS sent to ${uniqueRecipients.size} contacts"
                            else if (st.mmsDeliveryReports) "MMS sent • Delivered" else "MMS sent"
                        )
                    effectiveType == "SMS" ->
                        showToast(
                            if (uniqueRecipients.size > 1) "SMS sent to ${uniqueRecipients.size} contacts"
                            else if (st.smsDeliveryReports) "Message sent • Delivered" else "Message sent"
                        )
                    else -> showToast("Message saved ($folder)")
                }
                if (networkRejectReason == null) {
                    clearComposeState()
                    if (popTwice && _backstack.value.size >= 3) {
                        _contextMenu.value = emptyList()
                        _contextMenuIdx.value = 0
                        NokiaNativeBridge.uiCloseContextMenu()
                        _backstack.value = _backstack.value.dropLast(2)
                        repeat(2) {
                            NokiaNativeBridge.uiPopBack()
                            if (_selectionHistory.size > 1) _selectionHistory.removeAt(_selectionHistory.lastIndex)
                        }
                        _selectedIndex.value = _selectionHistory.lastOrNull() ?: 0
                        NokiaNativeBridge.uiSetSelectedIndex(_selectedIndex.value)
                    } else {
                        navigateBack()
                    }
                }
            } finally {
                isSendingMessage = false
            }
        }
    }

    fun resendOutboxMessage(msg: MessageEntity, explicitSim: String? = null) {
        val st = settings.value
        if (msg.type.equals("EMAIL", ignoreCase = true)) {
            val smtpConfig = com.example.engine.SmtpConfig.fromSettings(st)
            if (!smtpConfig.isValid()) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("Configure SMTP in Mail settings")
                return
            }
            if (st.flightMode) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("Turn off Flight mode to send")
                return
            }
            if (!st.mobileDataEnabled) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("Enable Packet data in Connectivity")
                return
            }
            viewModelScope.launch {
                showToast("Sending via SMTP...", 1800L)
                val attFile = msg.attachmentPath.takeIf { FileStorageEngine.isRealFilePath(it) }?.let { File(it) }
                val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.example.engine.SmtpEmailClient.send(
                        config = smtpConfig,
                        toEmail = msg.senderOrRecipient,
                        subject = msg.subject.ifBlank { "Mail" },
                        body = msg.body,
                        attachmentFile = attFile,
                        attachmentName = msg.attachmentName,
                        attachmentMime = msg.attachmentMime
                    )
                }
                when (res) {
                    is com.example.engine.SmtpResult.Success -> {
                        repository.updateMessage(
                            msg.copy(
                                folder = "EMAIL",
                                timestamp = System.currentTimeMillis(),
                                isRead = true,
                                deliveryStatus = "Sent (SMTP)",
                                simSlot = "SMTP"
                            )
                        )
                        showToast("Email sent via SMTP")
                    }
                    is com.example.engine.SmtpResult.Error -> {
                        soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                        repository.updateMessage(
                            msg.copy(deliveryStatus = "Failed: ${res.message}")
                        )
                        showToast("SMTP failed: ${res.message}")
                    }
                }
            }
            return
        }
        val isMultimedia = msg.type.uppercase(Locale.US) in setOf("MMS", "AUDIO")
        val sim = checkCellularSimReady(st, "resend ${msg.type}") ?: return
        if (st.flightMode) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Turn off Flight mode to send")
            return
        }
        if (isMultimedia && !st.mobileDataEnabled) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Enable Packet data in Connectivity to send MMS")
            return
        }
        val resolvedSimSlot = when {
            !explicitSim.isNullOrBlank() -> explicitSim
            msg.simSlot.isNotBlank() -> msg.simSlot
            else -> {
                val s1Display = displaySimLabel(1, st, sim)
                val s2Display = displaySimLabel(2, st, sim)
                when (
                    NokiaNativeBridge.settingsResolveSimSlot(
                        kind = NokiaNativeBridge.SimActionKind.SMS,
                        dualSimMode = st.dualSimMode,
                        defaultPref = st.defaultSmsSim,
                        sim1Ready = sim.sim1Ready,
                        sim2Ready = sim.sim2Ready
                    )
                ) {
                    NokiaNativeBridge.SimSlotResolution.ASK -> {
                        val s1Sub = sim.sim1Label.takeIf { it.isNotBlank() && it != s1Display } ?: "Slot 1"
                        val s2Sub = sim.sim2Label.takeIf { it.isNotBlank() && it != s2Display } ?: "Slot 2"
                        _simPickerPrompt.value = SimPickerState(
                            title = "Select SIM to send",
                            subtitle = msg.senderOrRecipient,
                            options = listOf(
                                SimPickerOption(1, s1Display, s1Sub),
                                SimPickerOption(2, s2Display, s2Sub)
                            ),
                            selectedIndex = 0,
                            onConfirm = { chosen ->
                                resendOutboxMessage(msg, explicitSim = chosen.label)
                            }
                        )
                        return
                    }
                    NokiaNativeBridge.SimSlotResolution.SIM_1 -> s1Display
                    NokiaNativeBridge.SimSlotResolution.SIM_2 -> s2Display
                    NokiaNativeBridge.SimSlotResolution.NONE -> {
                        soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                        showDialog(
                            S40Dialog(
                                title = "SIM not available",
                                message = "Active SIM mode (${st.dualSimMode}) has no ready SIM. Change Dual SIM in Settings.",
                                isError = true
                            )
                        )
                        return
                    }
                }
            }
        }
        val mmsKb = if (isMultimedia) {
            com.example.engine.SmsMmsUtils.estimateMmsSizeKb(msg.subject, msg.body, msg.attachmentSizeKb)
        } else 0
        val reportOn = if (isMultimedia) st.mmsDeliveryReports else st.smsDeliveryReports
        viewModelScope.launch {
            repository.updateMessage(
                msg.copy(
                    folder = "SENT",
                    timestamp = System.currentTimeMillis(),
                    isRead = true,
                    deliveryStatus = if (reportOn) "Delivered" else "Sent",
                    simSlot = resolvedSimSlot
                )
            )
            if (isMultimedia) {
                repository.setSetting("packet_data_kb", (st.packetDataKb + mmsKb.coerceAtLeast(2)).toString())
            }
            showToast(if (reportOn) "${msg.type} sent • Delivered" else "${msg.type} sent")
        }
    }

    fun retryFailedRecipients(msg: MessageEntity) {
        if (isSendingMessage) return
        val failed = msg.failedRecipientStatuses()
        if (failed.isEmpty()) {
            resendOutboxMessage(msg)
            return
        }
        val st = settings.value
        val isMultimedia = msg.type.uppercase(Locale.US) in setOf("MMS", "AUDIO")
        if (st.flightMode) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Turn off Flight mode to retry")
            return
        }
        if (isMultimedia && !st.mobileDataEnabled) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Enable Packet data to retry MMS")
            return
        }
        val sim = checkCellularSimReady(st, "retry ${msg.type}") ?: return
        val simLabel = msg.simSlot.ifBlank { displaySimLabel(1, st, sim) }
        val reportOn = if (isMultimedia) st.mmsDeliveryReports else st.smsDeliveryReports
        val okStatus = if (reportOn) "Delivered" else "Sent"
        isSendingMessage = true
        viewModelScope.launch {
            try {
                val updatedStatuses = msg.allRecipientStatuses().map { rec ->
                    if (rec.status.startsWith("Failed", ignoreCase = true)) {
                        rec.copy(status = okStatus, errorReason = "")
                    } else rec
                }
                repository.updateMessage(
                    msg.copy(
                        folder = "SENT",
                        timestamp = System.currentTimeMillis(),
                        deliveryStatus = okStatus,
                        simSlot = simLabel,
                        recipientStatusesJson = com.example.data.MessageMetaUtils.encodeRecipientStatuses(updatedStatuses)
                    )
                )
                if (isMultimedia) {
                    val mmsKb = com.example.engine.SmsMmsUtils.estimateMmsSizeKb(msg.subject, msg.body, msg.attachmentSizeKb)
                    repository.setSetting("packet_data_kb", (st.packetDataKb + mmsKb.coerceAtLeast(2)).toString())
                }
                showToast("Retried ${failed.size} failed recipient(s)")
            } finally {
                isSendingMessage = false
            }
        }
    }

    private fun clearComposeState() {
        bodyEditor.setText("", recordUndo = false)
        recipientEditor.setText("", recordUndo = false)
        syncEditorStates()
        _composeSubject.value = ""
        _composeAttachment.value = null
        _composeAttachments.value = emptyList()
        _composeEditDraftId.value = null
        _composeFocusRecipient.value = false
        _composeFocusRow.value = 1
        _composeForcedMms.value = false
        _composeFilePickerActive.value = false
    }

    fun exitComposeWithAutoDraft(screen: S40Screen.MessageCompose) {
        val body = _textBuffer.value.trim()
        val atts = _composeAttachments.value
        val subj = _composeSubject.value.trim()
        val rec = _composeRecipient.value.trim()
        if (body.isEmpty() && atts.isEmpty() && subj.isEmpty() && rec.isEmpty()) {
            clearComposeState()
            navigateBack()
            return
        }
        saveMessageAsDraft(screen.type)
    }

    fun saveMessageAsDraft(type: String = "SMS") {
        val effectiveType = effectiveComposeType(type)
        val body = _textBuffer.value.trim()
        val atts = _composeAttachments.value
        val firstAtt = atts.firstOrNull()
        val subj = _composeSubject.value.trim()
        val rec = _composeRecipient.value.trim()
        if (body.isEmpty() && atts.isEmpty() && subj.isEmpty() && rec.isEmpty()) {
            showToast("Message is empty")
            return
        }
        val draftId = _composeEditDraftId.value
        val encodedAtts = com.example.data.MessageMetaUtils.encodeAttachments(
            atts.map { com.example.data.MessageAttachmentEntry(it.path, it.name, it.mimeType, it.sizeKb, it.compressed) }
        )
        viewModelScope.launch {
            val entity = MessageEntity(
                id = draftId ?: 0L,
                folder = "DRAFTS",
                senderOrRecipient = rec,
                subject = subj,
                body = body,
                timestamp = System.currentTimeMillis(),
                isRead = true,
                type = effectiveType,
                attachmentPath = firstAtt?.path.orEmpty(),
                attachmentName = firstAtt?.name.orEmpty(),
                attachmentMime = firstAtt?.mimeType.orEmpty(),
                attachmentSizeKb = atts.sumOf { it.sizeKb.coerceAtLeast(1) },
                deliveryStatus = "Draft",
                attachmentsJson = encodedAtts
            )
            if (draftId != null) {
                repository.updateMessage(entity)
            } else {
                repository.sendMessage(entity)
            }
            clearComposeState()
            showToast("Saved to Drafts")
            navigateBack()
        }
    }

    fun saveMessageToSaved(type: String = "SMS") {
        val effectiveType = effectiveComposeType(type)
        val body = _textBuffer.value.trim()
        val atts = _composeAttachments.value
        val firstAtt = atts.firstOrNull()
        val subj = _composeSubject.value.trim()
        if (body.isEmpty() && atts.isEmpty() && subj.isEmpty()) {
            showToast("Message is empty")
            return
        }
        val encodedAtts = com.example.data.MessageMetaUtils.encodeAttachments(
            atts.map { com.example.data.MessageAttachmentEntry(it.path, it.name, it.mimeType, it.sizeKb, it.compressed) }
        )
        viewModelScope.launch {
            repository.sendMessage(
                MessageEntity(
                    folder = "SAVED",
                    senderOrRecipient = _composeRecipient.value.trim(),
                    subject = subj,
                    body = body,
                    isRead = true,
                    type = effectiveType,
                    attachmentPath = firstAtt?.path.orEmpty(),
                    attachmentName = firstAtt?.name.orEmpty(),
                    attachmentMime = firstAtt?.mimeType.orEmpty(),
                    attachmentSizeKb = atts.sumOf { it.sizeKb.coerceAtLeast(1) },
                    deliveryStatus = "Saved",
                    attachmentsJson = encodedAtts
                )
            )
            clearComposeState()
            showToast("Message saved")
            navigateBack()
        }
    }

    fun deleteMessage(msg: MessageEntity) = viewModelScope.launch {
        repository.deleteMessage(msg)
        showToast("Message deleted")
    }
    fun clearMessageFolder(folder: String) = viewModelScope.launch {
        repository.clearMessageFolder(folder)
        showToast("$folder cleared")
    }

    fun clearEmailFolder(folder: String) = viewModelScope.launch {
        messages.value
            .filter { it.folder == folder && it.type.equals("EMAIL", ignoreCase = true) }
            .forEach { repository.deleteMessage(it) }
        showToast("Mail cleared")
    }
    fun clearMessageLog() = viewModelScope.launch {
        repository.clearMessageFolder("SENT")
        repository.clearMessageFolder("OUTBOX")
        repository.clearMessageFolder("DRAFTS")
        showToast("Message log cleared")
    }
    fun sendInstantMessage(text: String, peer: String = "Elena Lindqvist") {
        val clean = text.trim()
        if (clean.isEmpty()) {
            showToast("Enter message")
            return
        }
        viewModelScope.launch {
            repository.sendMessage(
                MessageEntity(
                    folder = "IM",
                    senderOrRecipient = peer,
                    body = clean,
                    isRead = true,
                    type = "IM",
                    deliveryStatus = "Sent"
                )
            )
            bodyEditor.setText("", recordUndo = false)
            syncEditorStates()
            _t9Digits.value = ""
            _t9Candidates.value = emptyList()
            showToast("IM sent")
        }
    }
    fun clearInstantMessages() = viewModelScope.launch {
        repository.clearMessageFolder("IM")
        showToast("IM history cleared")
    }
    fun markMessageRead(id: Long) = viewModelScope.launch { repository.markMessageRead(id) }

    // Contacts CRUD & Keypad editing
    private fun applyMultiTap(current: String, key: S40Key, mode: TextInputMode): String {
        val now = System.currentTimeMillis()
        val sameKey = (key == lastTapKey) && (now - lastTapTime < 900L) && mode != TextInputMode.NUMERIC
        val tapCount = if (sameKey) lastTapCount + 1 else 0
        val ch = InputEngine.charForMultiTap(key, tapCount, mode, effectiveWritingLanguage()) ?: return current
        lastTapKey = key
        lastTapTime = now
        lastTapCount = tapCount
        return if (sameKey && current.isNotEmpty()) current.dropLast(1) + ch else current + ch
    }

    private fun cycleGroup(cur: String): String {
        val opts = com.example.data.ContactPhoneUtils.GROUP_OPTIONS
        val idx = opts.indexOfFirst { it.equals(cur, ignoreCase = true) }
        return if (idx < 0) opts[0] else opts[(idx + 1) % opts.size]
    }

    fun contactFieldInputType(focusedField: Int): com.example.engine.NokiaInputType {
        val d = _contactEditDraft.value
        return when {
            d.numberIndexForRow(focusedField) != null -> com.example.engine.NokiaInputType.PHONE
            focusedField == d.emailRowIndex -> com.example.engine.NokiaInputType.EMAIL
            else -> com.example.engine.NokiaInputType.TEXT
        }
    }

    fun setContactEditFocus(index: Int) {
        val d = _contactEditDraft.value
        val maxIdx = (d.totalRows - 1).coerceAtLeast(0)
        val clamped = index.coerceIn(0, maxIdx)
        lastTapKey = null
        _contactEditDraft.value = d.copy(focusedField = clamped)
        _selectedIndex.value = clamped
        NokiaNativeBridge.uiSetSelectedIndex(clamped)
        if (clamped == 0 || d.numberIndexForRow(clamped) != null || clamped == d.emailRowIndex) {
            _inputMode.value = contactFieldInputType(clamped).defaultMode()
        }
    }

    fun addContactEditNumberField() {
        val d = _contactEditDraft.value
        val maxAllowed = com.example.data.ContactPhoneUtils.maxNumbersForStorage(d.storage)
        if (d.numbers.size >= maxAllowed) {
            showToast(if (d.storage.equals("SIM", true)) "SIM supports only 1 number" else "Max $maxAllowed numbers")
            return
        }
        val nextList = d.numbers + com.example.data.ContactPhoneEntry(
            type = com.example.data.ContactPhoneUtils.nextUnusedType(d.numbers),
            number = ""
        )
        val newFocus = nextList.size
        _contactEditDraft.value = d.copy(numbers = nextList, focusedField = newFocus)
        _selectedIndex.value = newFocus
        NokiaNativeBridge.uiSetSelectedIndex(newFocus)
        _inputMode.value = com.example.engine.NokiaInputType.PHONE.defaultMode()
        lastTapKey = null
    }

    private fun toggleContactEditStorage() {
        val d = _contactEditDraft.value
        if (d.storage.equals("Phone", ignoreCase = true)) {
            val nonEmpty = d.numbers.filter { it.number.isNotBlank() }
            if (nonEmpty.size > 1) {
                showDialog(
                    S40Dialog(
                        title = "Switch to SIM?",
                        message = "SIM saves only 1 number. Extra numbers will be removed.",
                        isConfirm = true,
                        leftSoftLabel = "Cancel",
                        rightSoftLabel = "Switch",
                        onConfirm = {
                            val cur = _contactEditDraft.value
                            val kept = listOf(cur.numbers.firstOrNull { it.number.isNotBlank() } ?: cur.numbers.first())
                            val nextDraft = cur.copy(storage = "SIM", numbers = kept)
                            val clampedFocus = cur.focusedField.coerceIn(0, nextDraft.totalRows - 1)
                            _contactEditDraft.value = nextDraft.copy(focusedField = clampedFocus)
                            _selectedIndex.value = clampedFocus
                            NokiaNativeBridge.uiSetSelectedIndex(clampedFocus)
                        }
                    )
                )
            } else {
                val kept = listOf(nonEmpty.firstOrNull() ?: com.example.data.ContactPhoneEntry("Mobile", ""))
                val nextDraft = d.copy(storage = "SIM", numbers = kept)
                val clampedFocus = nextDraft.storageRowIndex
                _contactEditDraft.value = nextDraft.copy(focusedField = clampedFocus)
                _selectedIndex.value = clampedFocus
                NokiaNativeBridge.uiSetSelectedIndex(clampedFocus)
            }
        } else {
            val nextDraft = d.copy(storage = "Phone")
            val nextFocus = nextDraft.storageRowIndex
            _contactEditDraft.value = nextDraft.copy(focusedField = nextFocus)
            _selectedIndex.value = nextFocus
            NokiaNativeBridge.uiSetSelectedIndex(nextFocus)
        }
    }

    fun attemptCloseContactEdit() {
        val d = _contactEditDraft.value
        if (d.isDirty) {
            showDialog(
                S40Dialog(
                    title = "Discard changes?",
                    message = "Unsaved contact changes will be lost.",
                    isConfirm = true,
                    leftSoftLabel = "Cancel",
                    rightSoftLabel = "Discard",
                    onConfirm = { navigateBack() }
                )
            )
        } else {
            navigateBack()
        }
    }

    fun handleContactEditKey(key: S40Key) {
        val d = _contactEditDraft.value
        val total = d.totalRows.coerceAtLeast(1)
        val field = d.focusedField.coerceIn(0, total - 1)
        val numIdx = d.numberIndexForRow(field)
        val fieldType = contactFieldInputType(field)
        when (key) {
            S40Key.DPAD_UP -> setContactEditFocus((field - 1 + total) % total)
            S40Key.DPAD_DOWN -> setContactEditFocus((field + 1) % total)
            S40Key.DPAD_LEFT, S40Key.DPAD_RIGHT -> {
                when {
                    numIdx != null -> {
                        val updated = d.numbers.toMutableList()
                        updated[numIdx] = updated[numIdx].copy(
                            type = com.example.data.ContactPhoneUtils.nextType(updated[numIdx].type)
                        )
                        _contactEditDraft.value = d.copy(numbers = updated)
                    }
                    field == d.groupRowIndex -> _contactEditDraft.value = d.copy(group = cycleGroup(d.group))
                    field == d.storageRowIndex -> toggleContactEditStorage()
                }
            }
            S40Key.HASH -> {
                lastTapKey = null
                if (!fieldType.allowsModeSwitch) {
                    if (numIdx != null) {
                        val updated = d.numbers.toMutableList()
                        updated[numIdx] = updated[numIdx].copy(number = updated[numIdx].number + "#")
                        _contactEditDraft.value = d.copy(numbers = updated)
                    }
                } else {
                    _inputMode.value = _inputMode.value.next()
                }
            }
            S40Key.STAR -> {
                lastTapKey = null
                when {
                    numIdx != null -> {
                        val updated = d.numbers.toMutableList()
                        updated[numIdx] = updated[numIdx].copy(number = updated[numIdx].number + "+")
                        _contactEditDraft.value = d.copy(numbers = updated)
                    }
                    field == d.emailRowIndex -> {
                        val nextCh = if (d.email.endsWith("@")) "." else "@"
                        _contactEditDraft.value = d.copy(email = if (d.email.endsWith("@")) d.email.dropLast(1) + "." else d.email + nextCh)
                    }
                    field == 0 -> {
                        if (_inputMode.value == TextInputMode.NUMERIC) {
                            _contactEditDraft.value = d.copy(name = d.name + "+")
                        } else {
                            openSymbolPicker { chosen ->
                                _contactEditDraft.value = _contactEditDraft.value.copy(name = _contactEditDraft.value.name + chosen)
                            }
                        }
                    }
                }
            }
            S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
            S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                val effectiveMode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                when {
                    field == 0 -> {
                        val nextName = applyMultiTap(d.name, key, if (d.name.isEmpty() && effectiveMode == TextInputMode.ABC_LOWER) TextInputMode.ABC_TITLE else effectiveMode)
                        _contactEditDraft.value = d.copy(name = nextName)
                    }
                    numIdx != null -> {
                        val updated = d.numbers.toMutableList()
                        updated[numIdx] = updated[numIdx].copy(number = updated[numIdx].number + key.label)
                        _contactEditDraft.value = d.copy(numbers = updated)
                    }
                    field == d.emailRowIndex -> {
                        val emailMode = if (effectiveMode == TextInputMode.NUMERIC) TextInputMode.NUMERIC else TextInputMode.ABC_LOWER
                        val nextEmail = applyMultiTap(d.email, key, emailMode)
                        _contactEditDraft.value = d.copy(email = nextEmail)
                    }
                }
            }
            S40Key.SOFT_RIGHT -> {
                lastTapKey = null
                when {
                    field == 0 && d.name.isNotEmpty() -> _contactEditDraft.value = d.copy(name = d.name.dropLast(1))
                    numIdx != null && d.numbers[numIdx].number.isNotEmpty() -> {
                        val updated = d.numbers.toMutableList()
                        updated[numIdx] = updated[numIdx].copy(number = updated[numIdx].number.dropLast(1))
                        _contactEditDraft.value = d.copy(numbers = updated)
                    }
                    numIdx != null && d.numbers.size > 1 -> {
                        val updated = d.numbers.toMutableList()
                        updated.removeAt(numIdx)
                        val nextFocus = numIdx.coerceIn(1, updated.size)
                        _contactEditDraft.value = d.copy(numbers = updated, focusedField = nextFocus)
                        _selectedIndex.value = nextFocus
                        NokiaNativeBridge.uiSetSelectedIndex(nextFocus)
                    }
                    field == d.emailRowIndex && d.email.isNotEmpty() -> _contactEditDraft.value = d.copy(email = d.email.dropLast(1))
                    else -> attemptCloseContactEdit()
                }
            }
            S40Key.SOFT_LEFT -> commitContactEdit()
            S40Key.SELECT -> {
                when {
                    numIdx != null -> {
                        val updated = d.numbers.toMutableList()
                        updated[numIdx] = updated[numIdx].copy(
                            type = com.example.data.ContactPhoneUtils.nextType(updated[numIdx].type)
                        )
                        _contactEditDraft.value = d.copy(numbers = updated)
                    }
                    field == d.addNumberRowIndex -> addContactEditNumberField()
                    field == d.groupRowIndex -> _contactEditDraft.value = d.copy(group = cycleGroup(d.group))
                    field == d.storageRowIndex -> toggleContactEditStorage()
                    else -> setContactEditFocus((field + 1) % total)
                }
            }
            else -> Unit
        }
    }

    fun commitContactEdit() {
        val d = _contactEditDraft.value
        val maxAllowed = com.example.data.ContactPhoneUtils.maxNumbersForStorage(d.storage)
        val nonEmpty = d.numbers.map {
            it.copy(number = it.number.trim())
        }.filter { it.number.isNotEmpty() }.take(maxAllowed)
        if (d.name.isBlank() || nonEmpty.isEmpty()) {
            showToast("Enter name and number")
            return
        }
        val primary = nonEmpty[0].number
        val secondary = nonEmpty.getOrNull(1)?.number.orEmpty()
        val encoded = com.example.data.ContactPhoneUtils.encode(nonEmpty)
        val existing = d.id?.let { id -> contacts.value.find { it.id == id } }
        val entity = (existing ?: ContactEntity(name = d.name.trim(), phone = primary)).copy(
            name = d.name.trim(),
            phone = primary,
            phone2 = secondary,
            email = d.email.trim(),
            groupName = d.group.ifBlank { "None" },
            storage = d.storage,
            extraPhonesJson = encoded
        )
        saveContact(entity)
    }

    fun saveContact(contact: ContactEntity) = viewModelScope.launch {
        repository.saveContact(contact)
        showToast("Contact saved")
        navigateBack()
    }
    fun deleteContact(contact: ContactEntity) = viewModelScope.launch {
        repository.deleteContact(contact)
        showToast("Contact deleted")
        navigateBack()
    }
    fun assignSpeedDial(key: Int, contact: ContactEntity) = viewModelScope.launch {
        contacts.value.filter { it.speedDialKey == key }.forEach {
            repository.saveContact(it.copy(speedDialKey = null))
        }
        repository.saveContact(contact.copy(speedDialKey = key))
        showToast("Key $key → ${contact.name}")
    }
    fun clearSpeedDial(key: Int) = viewModelScope.launch {
        contacts.value.filter { it.speedDialKey == key }.forEach {
            repository.saveContact(it.copy(speedDialKey = null))
        }
        showToast("Key $key cleared")
    }

    fun saveQuickContact(name: String, phone: String) = viewModelScope.launch {
        repository.saveContact(ContactEntity(name = name.trim().ifBlank { phone }, phone = phone.trim(), storage = "Phone"))
        showToast("Saved to contacts")
    }

    // Call Register
    fun deleteCallLog(entry: CallLogEntity) = viewModelScope.launch {
        repository.deleteCallLog(entry)
        showToast("Entry deleted")
    }
    fun clearCallLogs(type: String? = null) = viewModelScope.launch {
        repository.clearCallLogs(type)
        showToast("Call list cleared")
    }
    fun resetCallTimers() = viewModelScope.launch {
        repository.setSetting("last_call_sec", "0")
        repository.setSetting("total_dialled_sec", "0")
        repository.setSetting("total_received_sec", "0")
        showToast("Call timers reset")
    }
    fun resetPacketData() = viewModelScope.launch {
        repository.setSetting("packet_data_kb", "0")
        showToast("Packet data counter reset")
    }

    private val _profileDraft = MutableStateFlow<Pair<S40ProfileId, com.example.engine.ProfileConfig>?>(null)
    val profileDraft: StateFlow<Pair<S40ProfileId, com.example.engine.ProfileConfig>?> = _profileDraft.asStateFlow()

    // Android-style Access Point Names (APN) state & persistence
    private val _apnDraft = MutableStateFlow<com.example.engine.ApnProfile?>(null)
    val apnDraft: StateFlow<com.example.engine.ApnProfile?> = _apnDraft.asStateFlow()
    private val _apnDraftDirty = MutableStateFlow(false)
    private val _apnEditingIsNew = MutableStateFlow(false)

    fun apnProfiles(st: S40Settings = settings.value): List<com.example.engine.ApnProfile> {
        val decoded = com.example.engine.ApnManager.decodeList(st.configApnsJson)
        return decoded.ifEmpty { com.example.engine.ApnManager.detectDefaultApns(getApplication()) }
    }

    fun activeApnProfile(st: S40Settings = settings.value): com.example.engine.ApnProfile {
        val list = apnProfiles(st)
        return list.find { it.id == st.configActiveApnId } ?: list.first()
    }

    fun startNewApn() {
        _apnEditingIsNew.value = true
        _apnDraftDirty.value = false
        _apnDraft.value = com.example.engine.ApnManager.newBlankApn(getApplication())
        navigateTo(S40Screen.ApnEditor(null))
    }

    fun startEditApn(profile: com.example.engine.ApnProfile) {
        _apnEditingIsNew.value = false
        _apnDraftDirty.value = false
        _apnDraft.value = profile
        navigateTo(S40Screen.ApnEditor(profile.id))
    }

    fun updateApnDraft(transform: (com.example.engine.ApnProfile) -> com.example.engine.ApnProfile) {
        val cur = _apnDraft.value ?: return
        val next = transform(cur)
        if (next != cur) {
            _apnDraft.value = next
            _apnDraftDirty.value = true
        }
    }

    fun discardApnDraft() {
        _apnDraft.value = null
        _apnDraftDirty.value = false
        _apnEditingIsNew.value = false
        navigateBack()
    }

    fun saveApnDraft(): Boolean {
        val draft = _apnDraft.value ?: return false
        val cleanName = draft.name.trim()
        val cleanApn = draft.apn.trim()
        if (cleanName.isEmpty()) {
            showToast("Name cannot be empty")
            return false
        }
        if (!com.example.engine.ApnManager.isValidApnValue(cleanApn)) {
            showToast("Enter a valid APN name")
            return false
        }
        if (!com.example.engine.ApnManager.isValidPort(draft.port)) {
            showToast("Port must be 1-65535")
            return false
        }
        if (!com.example.engine.ApnManager.isValidPort(draft.mmsPort)) {
            showToast("MMS port must be 1-65535")
            return false
        }
        if (!com.example.engine.ApnManager.isValidMcc(draft.mcc)) {
            showToast("MCC must be 3 digits")
            return false
        }
        if (!com.example.engine.ApnManager.isValidMnc(draft.mnc)) {
            showToast("MNC must be 2-3 digits")
            return false
        }
        val finalized = draft.copy(
            name = cleanName,
            apn = cleanApn,
            proxy = draft.proxy.trim(),
            port = draft.port.trim(),
            username = draft.username.trim(),
            server = draft.server.trim(),
            mmsc = draft.mmsc.trim(),
            mmsProxy = draft.mmsProxy.trim(),
            mmsPort = draft.mmsPort.trim(),
            mcc = draft.mcc.trim(),
            mnc = draft.mnc.trim(),
            apnType = draft.apnType.trim(),
            mvnoValue = draft.mvnoValue.trim()
        )
        val curList = apnProfiles().toMutableList()
        val existingIdx = curList.indexOfFirst { it.id == finalized.id }
        if (existingIdx >= 0) {
            curList[existingIdx] = finalized
        } else {
            curList.add(finalized)
        }
        val shouldActivate = _apnEditingIsNew.value || settings.value.configActiveApnId == finalized.id || settings.value.configActiveApnId.isBlank()
        val activeProfile = if (shouldActivate) finalized else (curList.find { it.id == settings.value.configActiveApnId } ?: curList.first())
        persistApnState(curList, activeProfile)
        _apnDraft.value = null
        _apnDraftDirty.value = false
        _apnEditingIsNew.value = false
        showToast("APN saved")
        navigateBack()
        return true
    }

    fun setActiveApn(profile: com.example.engine.ApnProfile) {
        val list = apnProfiles()
        persistApnState(list, profile)
        showToast("Active: ${profile.name}")
    }

    fun deleteApn(profileId: String) {
        val curList = apnProfiles().toMutableList()
        val target = curList.find { it.id == profileId } ?: return
        if (target.isDefault) {
            showToast("Cannot delete default APN")
            return
        }
        curList.removeAll { it.id == profileId }
        val nextList = curList.ifEmpty { com.example.engine.ApnManager.detectDefaultApns(getApplication()) }
        val nextActive = nextList.find { it.id == settings.value.configActiveApnId } ?: nextList.first()
        persistApnState(nextList, nextActive)
        if (_apnDraft.value?.id == profileId) {
            _apnDraft.value = null
            _apnDraftDirty.value = false
            _apnEditingIsNew.value = false
            navigateBack()
        }
        showToast("APN deleted")
    }

    fun resetApnsToDefault() {
        val defaults = com.example.engine.ApnManager.detectDefaultApns(getApplication())
        persistApnState(defaults, defaults.first())
        _apnDraft.value = null
        _apnDraftDirty.value = false
        _apnEditingIsNew.value = false
        showToast("APNs reset to default")
    }

    private fun persistApnState(list: List<com.example.engine.ApnProfile>, active: com.example.engine.ApnProfile) {
        val encoded = com.example.engine.ApnManager.encodeList(list)
        val proxyPort = active.port.toIntOrNull()?.coerceIn(0, 65535) ?: 0
        val coreAuth = com.example.engine.ApnManager.authTypeForNativeCore(active.authType)
        viewModelScope.launch {
            repository.setSetting("config_apns_json", encoded)
            repository.setSetting("config_active_apn_id", active.id)
            repository.setSetting("config_default_name", active.name)
            repository.setSetting("config_apn", active.apn)
            repository.setSetting("config_proxy", active.proxy)
            repository.setSetting("config_proxy_port", proxyPort.toString())
            repository.setSetting("config_apn_user", active.username)
            repository.setSetting("config_apn_auth", coreAuth)
            repository.setSetting("config_active", "true")
        }
    }

    fun updateProfileDraft(profileId: S40ProfileId, transform: (com.example.engine.ProfileConfig) -> com.example.engine.ProfileConfig) {
        val current = _profileDraft.value?.takeIf { it.first == profileId }?.second
            ?: settings.value.profileConfig(profileId)
        _profileDraft.value = profileId to transform(current)
    }

    fun saveProfileDraft() = viewModelScope.launch {
        val (prof, cfg) = _profileDraft.value ?: return@launch
        val p = "prof_${prof.id}_"
        repository.setSetting("${p}ringtone", cfg.ringtone)
        repository.setSetting("${p}ringing_type", cfg.ringingType)
        repository.setSetting("${p}volume", cfg.ringVolume.coerceIn(0, 5).toString())
        repository.setSetting("${p}vibrate", cfg.vibratingAlert.toString())
        repository.setSetting("${p}msg_tone", cfg.messageTone)
        repository.setSetting("${p}keypad", cfg.keypadToneLevel.coerceIn(0, 3).toString())
        repository.setSetting("${p}warning", cfg.warningTones.toString())
        if (prof == S40ProfileId.GENERAL) {
            repository.setSetting("ringtone", cfg.ringtone)
            repository.setSetting("ringing_type", cfg.ringingType)
            repository.setSetting("ring_volume", cfg.ringVolume.coerceIn(0, 5).toString())
            repository.setSetting("vibrating_alert", cfg.vibratingAlert.toString())
            repository.setSetting("message_tone", cfg.messageTone)
            repository.setSetting("keypad_tone_level", cfg.keypadToneLevel.coerceIn(0, 3).toString())
            repository.setSetting("warning_tones", cfg.warningTones.toString())
        }
        soundEngine.stopMelody()
        _profileDraft.value = null
        showToast("${prof.displayName} saved")
        navigateBack()
    }

    fun resetProfileToDefaults(prof: S40ProfileId) = viewModelScope.launch {
        val def = com.example.engine.ProfileConfig.defaultFor(prof)
        val p = "prof_${prof.id}_"
        repository.setSetting("${p}ringtone", def.ringtone)
        repository.setSetting("${p}ringing_type", def.ringingType)
        repository.setSetting("${p}volume", def.ringVolume.toString())
        repository.setSetting("${p}vibrate", def.vibratingAlert.toString())
        repository.setSetting("${p}msg_tone", def.messageTone)
        repository.setSetting("${p}keypad", def.keypadToneLevel.toString())
        repository.setSetting("${p}warning", def.warningTones.toString())
        if (prof == S40ProfileId.GENERAL) {
            repository.setSetting("ringtone", def.ringtone)
            repository.setSetting("ringing_type", def.ringingType)
            repository.setSetting("ring_volume", def.ringVolume.toString())
            repository.setSetting("vibrating_alert", def.vibratingAlert.toString())
            repository.setSetting("message_tone", def.messageTone)
            repository.setSetting("keypad_tone_level", def.keypadToneLevel.toString())
            repository.setSetting("warning_tones", def.warningTones.toString())
        }
        showToast("${prof.displayName} reset")
    }

    // Settings
    fun setSetting(key: String, value: String) {
        lastInteractionMillis = System.currentTimeMillis()
        if (key == "fast_boot") {
            BootCrashManager.setFastBootPreferred(getApplication(), value.toBoolean())
        } else if (key == "crash_recovery") {
            BootCrashManager.setCrashRecoveryPreferred(getApplication(), value.toBoolean())
        }
        viewModelScope.launch {
            if (key == "language") _writingLanguage.value = null
            repository.setSetting(key, value)
            // Mirror Settings -> Tones changes onto the currently active profile (General/Meeting/Outdoor/Silent/Pager)
            val profPrefix = "prof_${settings.value.activeProfile.id}_"
            val profileMirror = when (key) {
                "ringtone" -> "${profPrefix}ringtone"
                "ringing_type" -> "${profPrefix}ringing_type"
                "ring_volume" -> "${profPrefix}volume"
                "vibrating_alert" -> "${profPrefix}vibrate"
                "message_tone" -> "${profPrefix}msg_tone"
                "keypad_tone_level" -> "${profPrefix}keypad"
                "warning_tones" -> "${profPrefix}warning"
                else -> null
            }
            if (profileMirror != null) repository.setSetting(profileMirror, value)
            if (key == "display_res_profile" || key == "game_scale_mode") {
                val resId = if (key == "display_res_profile") value else settings.value.displayResProfile
                val scaleId = if (key == "game_scale_mode") value else settings.value.gameScaleMode
                val profile = NokiaDisplayProfile.fromId(resId)
                val mode = NokiaScaleMode.fromId(scaleId)
                val vp = NokiaNativeBridge.resolveViewport(
                    targetW = if (profile.baseW > 0) profile.baseW else 128,
                    targetH = if (profile.baseH > 0) profile.baseH else 160,
                    mode = mode
                )
                j2meRuntime.onViewportChanged(vp)
            }
        }
    }


    private fun syncConnectivityToOs(st: S40Settings = settings.value) {
        val ctx = getApplication<Application>()
        val realBt = com.example.engine.S40SystemActions.isDeviceBluetoothOn(ctx)
        val wifiAvailable = com.example.platform.NokiaWifiController.isAvailable(ctx)
        val realWifi = if (wifiAvailable) {
            com.example.platform.NokiaWifiController.isEnabled(ctx)
        } else {
            com.example.engine.S40SystemActions.isDeviceWifiEnabled(ctx)
        }
        val radio = _radioState.value
        val connectedSsid = if (wifiAvailable) {
            com.example.platform.NokiaWifiController.currentConnectedSsid(ctx)
        } else {
            ""
        }
        NokiaNativeBridge.connSyncState(
            bluetoothOn = realBt ?: st.bluetoothOn,
            bluetoothVisible = st.bluetoothVisible,
            bluetoothName = st.bluetoothName,
            wifiEnabled = realWifi ?: radio.hasWifi,
            wifiConnected = connectedSsid.isNotEmpty() || radio.hasWifi,
            hotspotOn = st.wifiHotspotOn || _hotspotLiveInfo.value.active,
            hotspotSsid = st.wifiHotspotSsid,
            hotspotSecurity = st.wifiHotspotSecurity,
            mobileDataEnabled = st.mobileDataEnabled,
            flightMode = st.flightMode || radio.isAirplaneMode,
            usbMode = st.usbMode,
            locationEnabled = st.locationEnabled
        )
    }

    private fun registerBluetoothController() {
        val ctx = getApplication<Application>()
        com.example.platform.NokiaBluetoothController.registerReceiver(ctx) {
            refreshBluetoothDevices()
        }
        refreshBluetoothDevices()
    }

    private fun postBtUiAction(kind: BtUiActionKind, durationSec: Int = 120) {
        btActionSeq += 1L
        _btUiAction.value = BtUiAction(id = btActionSeq, kind = kind, durationSec = durationSec)
    }

    fun consumeBtUiAction(id: Long) {
        if (_btUiAction.value?.id == id) {
            _btUiAction.value = null
        }
    }

    fun refreshBluetoothDevices() {
        val ctx = getApplication<Application>()
        com.example.platform.NokiaBluetoothController.refreshDevices(ctx)
        val available = com.example.platform.NokiaBluetoothController.isAvailable(ctx)
        val realBt = com.example.platform.NokiaBluetoothController.isEnabled(ctx)
        if (available && settings.value.bluetoothOn != realBt) {
            setSetting("bluetooth_on", realBt.toString())
        }
        _btScanning.value = NokiaNativeBridge.btIsScanning()
        _btDevices.value = NokiaNativeBridge.btAllDevices()
    }

    fun onBluetoothPermissionsResult(allGranted: Boolean) {
        val action = pendingBtActionAfterPermission
        pendingBtActionAfterPermission = null
        refreshBluetoothDevices()
        if (!allGranted) {
            showToast("Bluetooth permission required")
            return
        }
        when (action) {
            "scan" -> startBluetoothScan()
            "toggle" -> toggleBluetooth()
            "visible" -> {
                if (settings.value.bluetoothVisible) {
                    postBtUiAction(BtUiActionKind.REQUEST_DISCOVERABLE, 120)
                }
            }
        }
    }

    fun onBluetoothEnableActivityResult(enabledNow: Boolean) {
        refreshBluetoothDevices()
        val pending = pendingBtActionAfterPermission
        pendingBtActionAfterPermission = null
        val ctx = getApplication<Application>()
        val isOn = if (com.example.platform.NokiaBluetoothController.isAvailable(ctx)) {
            com.example.platform.NokiaBluetoothController.isEnabled(ctx)
        } else {
            enabledNow
        }
        setSetting("bluetooth_on", isOn.toString())
        syncConnectivityToOs(settings.value.copy(bluetoothOn = isOn))
        if (isOn) {
            showToast("Bluetooth switched on")
            if (pending == "scan") startBluetoothScan()
        }
    }

    fun toggleBluetooth() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        val btAvailable = com.example.platform.NokiaBluetoothController.isAvailable(ctx)
        val curOn = if (btAvailable) {
            com.example.platform.NokiaBluetoothController.isEnabled(ctx)
        } else {
            st.bluetoothOn
        }
        val next = !curOn
        if (next && NokiaNativeBridge.connCanEnableRadio(NokiaNativeBridge.ConnectivityRadioKind.BLUETOOTH, flightOn) != NokiaNativeBridge.ConnectivityPolicyResult.ALLOW) {
            showToast("Turn off Flight mode first")
            return
        }
        if (!btAvailable) {
            setSetting("bluetooth_on", next.toString())
            syncConnectivityToOs(st.copy(bluetoothOn = next))
            if (!next) _btScanning.value = false
            _btDevices.value = NokiaNativeBridge.btAllDevices()
            showToast(if (next) "Bluetooth switched on" else "Bluetooth switched off")
            return
        }
        if (!com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)) {
            pendingBtActionAfterPermission = "toggle"
            postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        when (com.example.platform.NokiaBluetoothController.setEnabled(ctx, next)) {
            com.example.platform.BtEnableOutcome.ENABLED -> {
                setSetting("bluetooth_on", "true")
                syncConnectivityToOs(st.copy(bluetoothOn = true))
                refreshBluetoothDevices()
                showToast("Bluetooth switched on")
            }
            com.example.platform.BtEnableOutcome.DISABLED -> {
                setSetting("bluetooth_on", "false")
                syncConnectivityToOs(st.copy(bluetoothOn = false))
                refreshBluetoothDevices()
                showToast("Bluetooth switched off")
            }
            com.example.platform.BtEnableOutcome.NEEDS_ENABLE_INTENT -> {
                postBtUiAction(BtUiActionKind.REQUEST_ENABLE)
            }
            com.example.platform.BtEnableOutcome.NEEDS_SYSTEM_SETTINGS -> {
                postBtUiAction(BtUiActionKind.OPEN_SYSTEM_SETTINGS)
                showToast("Switch Bluetooth off in settings")
            }
            com.example.platform.BtEnableOutcome.PERMISSION_REQUIRED -> {
                pendingBtActionAfterPermission = "toggle"
                postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            }
            com.example.platform.BtEnableOutcome.UNAVAILABLE -> {
                setSetting("bluetooth_on", next.toString())
                syncConnectivityToOs(st.copy(bluetoothOn = next))
                showToast("Bluetooth unavailable")
            }
        }
    }

    fun startBluetoothScan() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        if (flightOn) {
            showToast("Turn off Flight mode first")
            return
        }
        if (!com.example.platform.NokiaBluetoothController.isAvailable(ctx)) {
            if (!st.bluetoothOn) {
                showToast("Turn on Bluetooth first")
                return
            }
            if (currentScreen.value !is S40Screen.BluetoothSearch) {
                navigateTo(S40Screen.BluetoothSearch)
            }
            showToast("No Bluetooth hardware on device")
            return
        }
        if (!com.example.platform.NokiaBluetoothController.isEnabled(ctx)) {
            pendingBtActionAfterPermission = "scan"
            if (!com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)) {
                postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            } else {
                postBtUiAction(BtUiActionKind.REQUEST_ENABLE)
                showToast("Turn on Bluetooth first")
            }
            return
        }
        if (!com.example.platform.NokiaBluetoothController.hasScanPermission(ctx) ||
            !com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)
        ) {
            pendingBtActionAfterPermission = "scan"
            postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        if (currentScreen.value !is S40Screen.BluetoothSearch) {
            navigateTo(S40Screen.BluetoothSearch)
        }
        when (com.example.platform.NokiaBluetoothController.startScan(ctx)) {
            com.example.platform.BtScanOutcome.STARTED -> {
                refreshBluetoothDevices()
                showToast("Searching for devices...")
            }
            com.example.platform.BtScanOutcome.PERMISSION_REQUIRED -> {
                pendingBtActionAfterPermission = "scan"
                postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            }
            com.example.platform.BtScanOutcome.DISABLED -> {
                pendingBtActionAfterPermission = "scan"
                postBtUiAction(BtUiActionKind.REQUEST_ENABLE)
            }
            com.example.platform.BtScanOutcome.UNAVAILABLE -> {
                showToast("Bluetooth unavailable")
            }
            com.example.platform.BtScanOutcome.FAILED -> {
                refreshBluetoothDevices()
                showToast("Could not start Bluetooth scan")
            }
        }
    }

    fun stopBluetoothScan() {
        com.example.platform.NokiaBluetoothController.stopScan(getApplication())
        refreshBluetoothDevices()
    }

    fun openBluetoothPairedDevices() {
        refreshBluetoothDevices()
        val ctx = getApplication<Application>()
        if (com.example.platform.NokiaBluetoothController.isAvailable(ctx) &&
            !com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)
        ) {
            postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
        }
        if (currentScreen.value !is S40Screen.BluetoothPaired) {
            navigateTo(S40Screen.BluetoothPaired)
        }
    }

    fun pairBluetoothDevice(address: String) {
        val ctx = getApplication<Application>()
        if (!com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)) {
            postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        val ok = com.example.platform.NokiaBluetoothController.pairDevice(ctx, address)
        refreshBluetoothDevices()
        if (ok) {
            showToast("Pairing requested...")
        } else {
            showToast("Unable to pair device")
        }
    }

    fun unpairBluetoothDevice(address: String) {
        val ctx = getApplication<Application>()
        if (!com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)) {
            postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        val ok = com.example.platform.NokiaBluetoothController.unpairDevice(ctx, address)
        refreshBluetoothDevices()
        if (ok) {
            showToast("Device unpaired")
        } else {
            postBtUiAction(BtUiActionKind.OPEN_SYSTEM_SETTINGS)
            showToast("Remove pairing in Bluetooth settings")
        }
    }

    fun connectBluetoothDevice(address: String) {
        val ctx = getApplication<Application>()
        if (!com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)) {
            postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        val ok = com.example.platform.NokiaBluetoothController.connectDevice(ctx, address)
        refreshBluetoothDevices()
        if (ok) {
            showToast("Connecting...")
        } else {
            postBtUiAction(BtUiActionKind.OPEN_SYSTEM_SETTINGS)
            showToast("Connect device in Bluetooth settings")
        }
    }

    fun disconnectBluetoothDevice(address: String) {
        val ctx = getApplication<Application>()
        if (!com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)) {
            postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        val ok = com.example.platform.NokiaBluetoothController.disconnectDevice(ctx, address)
        refreshBluetoothDevices()
        if (ok) {
            showToast("Disconnected")
        } else {
            postBtUiAction(BtUiActionKind.OPEN_SYSTEM_SETTINGS)
            showToast("Disconnect in Bluetooth settings")
        }
    }

    fun setBluetoothDeviceName(newName: String) {
        val clean = newName.trim().ifBlank { settings.value.modelProfile.displayName }.take(32)
        setSetting("bluetooth_name", clean)
        val ctx = getApplication<Application>()
        com.example.platform.NokiaBluetoothController.setAdapterName(ctx, clean)
        syncConnectivityToOs(settings.value.copy(bluetoothName = clean))
        showToast("Phone name: $clean")
    }

    fun sendShareViaBluetooth(targetName: String = "") {
        val req = _pendingBluetoothShare.value ?: return
        val ok = com.example.platform.NokiaBluetoothController.sendViaBluetooth(getApplication(), req, targetName)
        if (ok) {
            _pendingBluetoothShare.value = null
            showToast("Sending via Bluetooth...")
        } else {
            showToast("Bluetooth transfer unavailable")
        }
    }

    fun clearPendingBluetoothShare() {
        _pendingBluetoothShare.value = null
    }

    private fun registerWifiController() {
        val ctx = getApplication<Application>()
        com.example.platform.NokiaWifiController.registerReceiver(
            context = ctx,
            onStateChanged = { refreshWifiNetworks() },
            onHotspotChanged = { info ->
                _hotspotLiveInfo.value = info
                if (settings.value.wifiHotspotOn != info.active && !info.active) {
                    setSetting("wifi_hotspot_on", "false")
                }
                syncConnectivityToOs(settings.value.copy(wifiHotspotOn = info.active))
            }
        )
        refreshWifiNetworks()
    }

    private fun postWifiUiAction(kind: WifiUiActionKind) {
        wifiActionSeq += 1L
        _wifiUiAction.value = WifiUiAction(id = wifiActionSeq, kind = kind)
    }

    fun consumeWifiUiAction(id: Long) {
        if (_wifiUiAction.value?.id == id) {
            _wifiUiAction.value = null
        }
    }

    fun refreshWifiNetworks() {
        val ctx = getApplication<Application>()
        com.example.platform.NokiaWifiController.refreshNetworks(ctx)
        _wifiScanning.value = NokiaNativeBridge.wifiIsScanning()
        _wifiNetworks.value = NokiaNativeBridge.wifiAllNetworks()
        syncConnectivityToOs()
    }

    fun onWifiPermissionsResult(allGranted: Boolean) {
        val action = pendingWifiActionAfterPermission
        pendingWifiActionAfterPermission = null
        refreshWifiNetworks()
        if (!allGranted) {
            showToast("Wi-Fi permission required")
            return
        }
        when (action) {
            "scan" -> startWifiScan()
            "hotspot" -> toggleWifiHotspot()
            "networks" -> openWifiNetworks()
        }
    }

    fun onWifiSystemPanelResult() {
        refreshWifiNetworks()
    }

    fun openWifiManager() {
        refreshWifiNetworks()
        if (currentScreen.value !is S40Screen.WifiManager) {
            navigateTo(S40Screen.WifiManager)
        }
    }

    fun openWifiNetworks() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        if (flightOn && !com.example.platform.NokiaWifiController.isEnabled(ctx)) {
            showToast("Turn off Flight mode first")
            return
        }
        refreshWifiNetworks()
        if (currentScreen.value !is S40Screen.WifiNetworks) {
            navigateTo(S40Screen.WifiNetworks)
        }
        if (com.example.platform.NokiaWifiController.isEnabled(ctx) &&
            com.example.platform.NokiaWifiController.hasWifiPermission(ctx) &&
            _wifiNetworks.value.isEmpty()
        ) {
            startWifiScan()
        }
    }

    fun toggleWifi() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        val available = com.example.platform.NokiaWifiController.isAvailable(ctx)
        if (!available) {
            showToast("Wi-Fi hardware unavailable")
            return
        }
        val curOn = com.example.platform.NokiaWifiController.isEnabled(ctx)
        val next = !curOn
        if (next && NokiaNativeBridge.connCanEnableRadio(NokiaNativeBridge.ConnectivityRadioKind.WIFI, flightOn) != NokiaNativeBridge.ConnectivityPolicyResult.ALLOW) {
            showToast("Turn off Flight mode first")
            return
        }
        when (com.example.platform.NokiaWifiController.setEnabled(ctx, next)) {
            com.example.platform.WifiEnableOutcome.ENABLED -> {
                refreshWifiNetworks()
                showToast("Wi-Fi switched on")
            }
            com.example.platform.WifiEnableOutcome.DISABLED -> {
                refreshWifiNetworks()
                showToast("Wi-Fi switched off")
            }
            com.example.platform.WifiEnableOutcome.NEEDS_SYSTEM_PANEL -> {
                postWifiUiAction(WifiUiActionKind.OPEN_SYSTEM_PANEL)
                showToast("Switch Wi-Fi in panel")
            }
            com.example.platform.WifiEnableOutcome.UNAVAILABLE -> {
                showToast("Wi-Fi unavailable")
            }
        }
    }

    fun startWifiScan() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        if (flightOn && !com.example.platform.NokiaWifiController.isEnabled(ctx)) {
            showToast("Turn off Flight mode first")
            return
        }
        if (!com.example.platform.NokiaWifiController.isAvailable(ctx)) {
            showToast("Wi-Fi hardware unavailable")
            return
        }
        if (!com.example.platform.NokiaWifiController.isEnabled(ctx)) {
            postWifiUiAction(WifiUiActionKind.OPEN_SYSTEM_PANEL)
            showToast("Turn on Wi-Fi first")
            return
        }
        if (!com.example.platform.NokiaWifiController.hasWifiPermission(ctx)) {
            pendingWifiActionAfterPermission = "scan"
            postWifiUiAction(WifiUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        if (currentScreen.value !is S40Screen.WifiNetworks) {
            navigateTo(S40Screen.WifiNetworks)
        }
        when (com.example.platform.NokiaWifiController.startScan(ctx)) {
            com.example.platform.WifiScanOutcome.STARTED -> {
                refreshWifiNetworks()
                showToast("Scanning WLAN...")
            }
            com.example.platform.WifiScanOutcome.PERMISSION_REQUIRED -> {
                pendingWifiActionAfterPermission = "scan"
                postWifiUiAction(WifiUiActionKind.REQUEST_PERMISSIONS)
            }
            com.example.platform.WifiScanOutcome.DISABLED -> {
                postWifiUiAction(WifiUiActionKind.OPEN_SYSTEM_PANEL)
                showToast("Turn on Wi-Fi first")
            }
            com.example.platform.WifiScanOutcome.UNAVAILABLE -> {
                showToast("Wi-Fi unavailable")
            }
            com.example.platform.WifiScanOutcome.FAILED -> {
                refreshWifiNetworks()
                showToast("Showing cached networks")
            }
        }
    }

    fun connectWifiNetwork(
        ssid: String,
        password: String,
        security: NokiaNativeBridge.WifiSecurity
    ) {
        val ctx = getApplication<Application>()
        val st = settings.value
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        if (flightOn && !com.example.platform.NokiaWifiController.isEnabled(ctx)) {
            showToast("Turn off Flight mode first")
            return
        }
        if (!com.example.platform.NokiaWifiController.isEnabled(ctx)) {
            postWifiUiAction(WifiUiActionKind.OPEN_SYSTEM_PANEL)
            showToast("Turn on Wi-Fi first")
            return
        }
        when (com.example.platform.NokiaWifiController.connectToNetwork(ctx, ssid, password, security)) {
            com.example.platform.WifiConnectOutcome.CONNECTED_OR_REQUESTED -> {
                NokiaNativeBridge.wifiUpsertNetwork(
                    ssid = ssid,
                    security = security,
                    saved = true,
                    connected = false
                )
                refreshWifiNetworks()
                showToast("Connecting to $ssid...")
            }
            com.example.platform.WifiConnectOutcome.SUGGESTED -> {
                refreshWifiNetworks()
                showToast("Network suggested")
            }
            com.example.platform.WifiConnectOutcome.NEEDS_SYSTEM_PANEL -> {
                postWifiUiAction(WifiUiActionKind.OPEN_SYSTEM_PANEL)
                showToast("Connect in Wi-Fi panel")
            }
            com.example.platform.WifiConnectOutcome.INVALID_INPUT -> {
                showToast("Password min. 8 chars")
            }
            com.example.platform.WifiConnectOutcome.UNAVAILABLE -> {
                showToast("Wi-Fi unavailable")
            }
        }
    }

    fun disconnectWifi() {
        val ctx = getApplication<Application>()
        val ok = com.example.platform.NokiaWifiController.disconnect(ctx)
        refreshWifiNetworks()
        if (ok) {
            showToast("Wi-Fi disconnected")
        } else {
            postWifiUiAction(WifiUiActionKind.OPEN_SYSTEM_PANEL)
            showToast("Manage connection in Wi-Fi panel")
        }
    }

    fun forgetWifiNetwork(ssid: String) {
        val ctx = getApplication<Application>()
        val ok = com.example.platform.NokiaWifiController.forgetNetwork(ctx, ssid)
        refreshWifiNetworks()
        showToast(if (ok) "Network forgotten" else "Could not forget network")
    }

    fun openWifiControlPanel() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        if (NokiaNativeBridge.connCanEnableRadio(NokiaNativeBridge.ConnectivityRadioKind.WIFI, flightOn) != NokiaNativeBridge.ConnectivityPolicyResult.ALLOW) {
            showToast("Turn off Flight mode first")
            return
        }
        val opened = com.example.platform.NokiaWifiController.openSystemWifiPanel(ctx)
        showToast(if (opened) "Wi-Fi panel opened" else "Wi-Fi unavailable")
    }

    fun openFlightModeSettings() {
        val ctx = getApplication<Application>()
        val next = !settings.value.flightMode
        setSetting("flight_mode", next.toString())
        com.example.engine.S40SystemActions.openAirplaneModeSettings(ctx)
        showToast(if (next) "Flight mode on" else "Flight mode off")
    }

    fun openLocationControlPanel() {
        val ctx = getApplication<Application>()
        val opened = com.example.engine.S40SystemActions.openLocationSettings(ctx)
        if (!opened) showToast("Location settings unavailable")
    }

    fun toggleBluetoothVisibility() {
        val next = !settings.value.bluetoothVisible
        setSetting("bluetooth_visible", next.toString())
        val ctx = getApplication<Application>()
        if (next && com.example.platform.NokiaBluetoothController.isEnabled(ctx)) {
            if (!com.example.platform.NokiaBluetoothController.hasConnectPermission(ctx)) {
                pendingBtActionAfterPermission = "visible"
                postBtUiAction(BtUiActionKind.REQUEST_PERMISSIONS)
            } else {
                postBtUiAction(BtUiActionKind.REQUEST_DISCOVERABLE, 120)
            }
        }
        showToast(if (next) "Phone visible to all" else "Phone visibility hidden")
    }

    fun toggleWifiHotspot() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        val currentlyActive = _hotspotLiveInfo.value.active || st.wifiHotspotOn
        if (currentlyActive) {
            hotspotOperationSeq += 1L
            com.example.platform.NokiaWifiController.stopLocalHotspot()
            _hotspotLiveInfo.value = com.example.platform.HotspotLiveInfo(active = false)
            setSetting("wifi_hotspot_on", "false")
            syncConnectivityToOs(st.copy(wifiHotspotOn = false))
            showToast("Wi-Fi hotspot off")
            return
        }
        when (NokiaNativeBridge.connCanEnableHotspot(flightOn, st.wifiHotspotSsid, st.wifiHotspotPassword, st.wifiHotspotSecurity)) {
            NokiaNativeBridge.ConnectivityPolicyResult.ERR_FLIGHT_MODE -> {
                showToast("Turn off Flight mode first")
                return
            }
            NokiaNativeBridge.ConnectivityPolicyResult.ERR_INVALID_SSID -> {
                showToast("Enter valid hotspot name")
                return
            }
            NokiaNativeBridge.ConnectivityPolicyResult.ERR_INVALID_PASSWORD -> {
                showToast("Password min. 8 chars")
                return
            }
            else -> {}
        }
        if (com.example.platform.NokiaWifiController.isAvailable(ctx) &&
            !com.example.platform.NokiaWifiController.hasWifiPermission(ctx)
        ) {
            pendingWifiActionAfterPermission = "hotspot"
            postWifiUiAction(WifiUiActionKind.REQUEST_PERMISSIONS)
            return
        }
        if (com.example.platform.NokiaWifiController.isAvailable(ctx)) {
            val opSeq = ++hotspotOperationSeq
            showToast("Starting hotspot...")
            com.example.platform.NokiaWifiController.startLocalHotspot(ctx) { ok, info, errMsg ->
                if (opSeq != hotspotOperationSeq) return@startLocalHotspot
                if (ok) {
                    _hotspotLiveInfo.value = info
                    setSetting("wifi_hotspot_on", "true")
                    syncConnectivityToOs(settings.value.copy(wifiHotspotOn = true))
                    showToast("Hotspot active: ${info.liveSsid}")
                } else {
                    _hotspotLiveInfo.value = com.example.platform.HotspotLiveInfo(active = false)
                    postWifiUiAction(WifiUiActionKind.OPEN_HOTSPOT_SETTINGS)
                    showToast(errMsg.ifBlank { "Open Hotspot settings" })
                }
            }
        } else {
            val opened = com.example.engine.S40SystemActions.openTetherOrHotspotSettings(ctx)
            setSetting("wifi_hotspot_on", "true")
            syncConnectivityToOs(st.copy(wifiHotspotOn = true))
            showToast(if (opened) "Hotspot settings opened" else "Wi-Fi hotspot active")
        }
    }

    fun openSystemHotspotSettings() {
        val st = settings.value
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        if (flightOn) {
            showToast("Turn off Flight mode first")
            return
        }
        val opened = com.example.engine.S40SystemActions.openTetherOrHotspotSettings(getApplication())
        showToast(if (opened) "Hotspot settings opened" else "Hotspot settings unavailable")
    }

    fun toggleMobileData() {
        val st = settings.value
        val ctx = getApplication<Application>()
        val flightOn = st.flightMode || _radioState.value.isAirplaneMode
        if (NokiaNativeBridge.connCanEnableRadio(NokiaNativeBridge.ConnectivityRadioKind.MOBILE_DATA, flightOn) != NokiaNativeBridge.ConnectivityPolicyResult.ALLOW) {
            showToast("Turn off Flight mode first")
            return
        }
        val opened = com.example.engine.S40SystemActions.openMobileDataSettings(ctx)
        val next = !st.mobileDataEnabled
        setSetting("mobile_data_enabled", next.toString())
        syncConnectivityToOs(st.copy(mobileDataEnabled = next))
        showToast(if (opened) "Data panel opened" else if (next) "Mobile data enabled" else "Mobile data disabled")
    }

    fun showDeviceStorageInfo() {
        val ctx = getApplication<Application>()
        val stats = com.example.engine.S40SystemActions.readDeviceStorageStats()
        val sdCard = com.example.engine.S40SystemActions.readRemovableSdCard(ctx)
        val appUsed = com.example.engine.FileStorageEngine.totalUsedBytes(ctx)
        val appStr = com.example.engine.S40SystemActions.formatBytes(appUsed)
        val sdLine = if (sdCard != null) {
            "\n${sdCard.label}: ${com.example.engine.S40SystemActions.formatBytes(sdCard.freeBytes)} free / ${com.example.engine.S40SystemActions.formatBytes(sdCard.totalBytes)}"
        } else {
            "\nSD card: Not inserted"
        }
        val body = if (stats.totalBytes > 0L) {
            val freeStr = com.example.engine.S40SystemActions.formatBytes(stats.freeBytes)
            val totalStr = com.example.engine.S40SystemActions.formatBytes(stats.totalBytes)
            "Nokia data: $appStr\nPhone free: $freeStr\nPhone total: $totalStr$sdLine"
        } else {
            "Nokia data: $appStr$sdLine"
        }
        showDialog(S40Dialog(title = "Memory details", message = body))
    }

    fun cycleHotspotSecurity() {
        val next = NokiaNativeBridge.connCycleHotspotSecurity(settings.value.wifiHotspotSecurity)
        setSetting("wifi_hotspot_security", next)
    }

    fun triggerBrowserBack() {
        if (NokiaBrowserFacade.pageInfo.value.canGoBack) _browserBackEvent.value += 1
        else navigateBack()
    }
    fun triggerBrowserForward() {
        if (NokiaBrowserFacade.pageInfo.value.canGoForward) _browserForwardEvent.value += 1
        else showToast("No forward page", 900L)
    }
    fun triggerBrowserReload() { _browserReloadEvent.value += 1 }
    fun triggerBrowserStop() { _browserStopEvent.value += 1 }
    fun triggerBrowserScrollEdge(toBottom: Boolean) {
        _browserScrollEdgeEvent.value = (_browserScrollEdgeEvent.value.first + 1) to toBottom
    }
    fun moveBrowserCursorTo(nx: Float, ny: Float) {
        _browserCursorX.value = nx.coerceIn(0.005f, 0.995f)
        _browserCursorY.value = ny.coerceIn(0.005f, 0.995f)
    }
    fun triggerBrowserClick() { _browserClickEvent.value += 1 }

    fun updateBrowserScrollY(scrollY: Int) {
        browserScrollY = scrollY.coerceAtLeast(0)
    }

    fun requestBrowserFocusInput() {
        NokiaBrowserFacade.setUrlBarFocused(false)
        _browserFocusInputEvent.value += 1
    }

    fun handleBrowserPageKey(key: S40Key, isLongPress: Boolean, repeatTicks: Int) {
        // When D-pad UP has focused the top URL bar, OK opens full-screen Chrome search, DOWN returns to page
        if (NokiaBrowserFacade.urlBarFocused.value) {
            when (key) {
                S40Key.SELECT, S40Key.NUM_5 -> {
                    NokiaBrowserFacade.setUrlBarFocused(false)
                    openBrowserAddressBar(_browserUrl.value)
                }
                S40Key.DPAD_DOWN, S40Key.NUM_8 -> {
                    NokiaBrowserFacade.setUrlBarFocused(false)
                }
                S40Key.DPAD_UP, S40Key.NUM_2 -> Unit
                S40Key.SOFT_LEFT -> activeScreenPrimaryAction?.invoke(true)
                S40Key.SOFT_RIGHT -> NokiaBrowserFacade.setUrlBarFocused(false)
                S40Key.NUM_0 -> {
                    NokiaBrowserFacade.setUrlBarFocused(false)
                    openBrowserAddressBar("")
                }
                else -> Unit
            }
            return
        }

        val ptr = NokiaBrowserFacade.pointerState.value
        if (ptr.isVisible) {
            when (key) {
                S40Key.DPAD_UP, S40Key.DPAD_DOWN, S40Key.DPAD_LEFT, S40Key.DPAD_RIGHT,
                S40Key.NUM_2, S40Key.NUM_4, S40Key.NUM_6, S40Key.NUM_8 -> {
                    val move = NokiaBrowserFacade.movePointer(key, isLongPress, repeatTicks)
                    if (move.scrollDx != 0 || move.scrollDy != 0) {
                        _browserScrollDelta.value = Triple(_browserScrollDelta.value.first + 1, move.scrollDx, move.scrollDy)
                    }
                    _browserInspectPointerEvent.value += 1
                    return
                }
                S40Key.SELECT, S40Key.NUM_5 -> {
                    if (isLongPress) {
                        val href = ptr.hoveredHref.ifBlank { NokiaBrowserFacade.focusHighlight.value.href }
                        val label = ptr.hoveredLabel.ifBlank { NokiaBrowserFacade.focusHighlight.value.label }
                        if (href.isNotBlank()) {
                            openBrowserLinkContextMenu(href, label)
                        } else {
                            activeScreenPrimaryAction?.invoke(true)
                        }
                    } else if (ptr.hoveredIsEditable) {
                        requestBrowserFocusInput()
                    } else {
                        _browserClickEvent.value += 1
                    }
                    return
                }
                else -> Unit
            }
        }

        val hadCandidateAbove = if (key == S40Key.DPAD_UP || key == S40Key.NUM_2) {
            NokiaBrowserFacade.hasFocusCandidateAboveCurrent()
        } else true

        val cmd = NokiaBrowserFacade.dispatchPageKey(key, isLongPress, repeatTicks)
        when (cmd.type) {
            BrowserCommandType.OPEN_OPTIONS -> activeScreenPrimaryAction?.invoke(true)
            BrowserCommandType.GO_BACK -> {
                if (NokiaBrowserFacade.pageInfo.value.isLoading) {
                    triggerBrowserStop()
                    showToast("Stopped loading", 900L)
                } else if (NokiaBrowserFacade.pageInfo.value.canGoBack) {
                    _browserBackEvent.value += 1
                } else {
                    navigateBack()
                }
            }
            BrowserCommandType.ACTIVATE_FOCUSED -> {
                val focused = NokiaBrowserFacade.focusHighlight.value
                if (isLongPress && focused.href.isNotBlank()) {
                    openBrowserLinkContextMenu(focused.href, focused.label)
                } else if (focused.isVisible && focused.isEditable) {
                    requestBrowserFocusInput()
                } else {
                    _browserClickEvent.value += 1
                }
            }
            BrowserCommandType.FOCUS_NEXT -> {
                if (cmd.scrollDx != 0 || cmd.scrollDy != 0) {
                    _browserScrollDelta.value = Triple(_browserScrollDelta.value.first + 1, cmd.scrollDx, cmd.scrollDy)
                }
                val hl = NokiaBrowserFacade.focusHighlight.value
                if (hl.isVisible) {
                    _browserCursorX.value = (hl.normX + hl.normW * 0.5f).coerceIn(0.005f, 0.995f)
                    _browserCursorY.value = (hl.normY + hl.normH * 0.5f).coerceIn(0.005f, 0.995f)
                }
            }
            BrowserCommandType.SCROLL_BY -> {
                val inMailApp = (currentScreen.value as? S40Screen.WebBrowserView)?.isMailApp == true
                if (!inMailApp &&
                    (key == S40Key.DPAD_UP || key == S40Key.NUM_2) &&
                    !isLongPress &&
                    NokiaBrowserFacade.shouldFocusUrlBarOnUp(
                        scrollY = browserScrollY,
                        commandType = cmd.type,
                        scrollDy = cmd.scrollDy,
                        hasCandidateAbove = hadCandidateAbove
                    )
                ) {
                    NokiaBrowserFacade.setUrlBarFocused(true)
                } else {
                    _browserScrollDelta.value = Triple(_browserScrollDelta.value.first + 1, cmd.scrollDx, cmd.scrollDy)
                }
            }
            BrowserCommandType.SCROLL_TOP -> triggerBrowserScrollEdge(false)
            BrowserCommandType.SCROLL_BOTTOM -> triggerBrowserScrollEdge(true)
            BrowserCommandType.OPEN_URL_BAR -> {
                val inMailApp = (currentScreen.value as? S40Screen.WebBrowserView)?.isMailApp == true
                if (!inMailApp) {
                    openBrowserAddressBar(_browserUrl.value)
                }
            }
            BrowserCommandType.OPEN_HOME -> setBrowserUrl(settings.value.browserHome)
            BrowserCommandType.OPEN_BOOKMARKS -> navigateTo(S40Screen.BookmarksList("Bookmarks"))
            BrowserCommandType.ZOOM_IN -> adjustBrowserZoom(+15)
            BrowserCommandType.ZOOM_OUT -> adjustBrowserZoom(-15)
            BrowserCommandType.MOVE_POINTER -> {
                if (cmd.scrollDx != 0 || cmd.scrollDy != 0) {
                    _browserScrollDelta.value = Triple(_browserScrollDelta.value.first + 1, cmd.scrollDx, cmd.scrollDy)
                }
            }
            BrowserCommandType.OPEN_CONTEXT_MENU -> {
                val hl = NokiaBrowserFacade.focusHighlight.value
                if (hl.href.isNotBlank()) openBrowserLinkContextMenu(hl.href, hl.label)
                else activeScreenPrimaryAction?.invoke(true)
            }
            BrowserCommandType.NONE -> Unit
        }
    }

    fun handleBrowserAddressKey(key: S40Key) {
        val state = _browserAddressEditor.value
        val lang = effectiveWritingLanguage()
        when (key) {
            S40Key.SOFT_LEFT -> activeScreenPrimaryAction?.invoke(true)
            S40Key.SOFT_RIGHT -> {
                if (state.text.isNotEmpty() || state.t9Digits.isNotEmpty()) {
                    val next = browserInputAdapter.backspace(state)
                    _browserAddressEditor.value = next
                    addressEditor.setText(next.text, recordUndo = true)
                    syncEditorStates()
                } else {
                    navigateBack()
                }
            }
            S40Key.SELECT -> {
                val committed = browserInputAdapter.commitT9(state)
                val typed = committed.text.trim()
                if (typed.isNotEmpty()) {
                    submitBrowserAddress(typed)
                } else {
                    activeScreenPrimaryAction?.invoke(false)
                }
            }
            S40Key.DPAD_UP, S40Key.DPAD_DOWN -> {
                val count = activeScreenItemCount?.invoke()?.coerceAtLeast(0) ?: 0
                if (count > 0) {
                    val cur = _selectedIndex.value.coerceIn(0, count - 1)
                    val nextIdx = if (key == S40Key.DPAD_UP) (cur - 1 + count) % count else (cur + 1) % count
                    _selectedIndex.value = nextIdx
                    NokiaNativeBridge.uiSetSelectedIndex(nextIdx)
                }
            }
            S40Key.DPAD_LEFT -> {
                addressEditor.moveLeft(addressEditor.snapshot().isSelectionMode)
                syncEditorStates()
            }
            S40Key.DPAD_RIGHT -> {
                val committed = browserInputAdapter.commitT9(state)
                _browserAddressEditor.value = committed
                addressEditor.moveRight(addressEditor.snapshot().isSelectionMode)
                syncEditorStates()
            }
            else -> {
                val updated = browserInputAdapter.handleAddressKey(state, key, lang)
                _browserAddressEditor.value = updated
                addressEditor.setText(updated.text, recordUndo = true)
                syncEditorStates()
            }
        }
    }

    fun submitBrowserAddress(rawInput: String) {
        val normalized = NokiaBrowserFacade.normalizeInput(rawInput, settings.value)
        _browserAddressEditor.value = BrowserAddressEditorState()
        val stack = _backstack.value
        val hasViewport = stack.any { it is S40Screen.WebBrowserView }
        if (hasViewport) {
            setBrowserUrl(normalized)
            navigateBack()
        } else {
            replaceTopScreen(S40Screen.WebBrowserView(normalized))
        }
    }

    fun openBrowserAddressBar(initialText: String = _browserUrl.value) {
        val clean = initialText.trim()
        browserInputAdapter.resetTap()
        _browserAddressEditor.value = BrowserAddressEditorState(text = clean)
        addressEditor.setText(clean, recordUndo = false)
        syncEditorStates()
        navigateTo(S40Screen.BrowserAddressBar(clean))
    }

    fun injectBrowserText(text: String) {
        _browserInjectTextEvent.value = (_browserInjectTextEvent.value.first + 1) to text
    }

    fun openBrowserEditableInputDialog(
        fieldLabel: String = "",
        initialValue: String = "",
        htmlInputType: String = ""
    ) {
        if (_dialog.value?.isInput == true) return
        val fromHtml = com.example.engine.NokiaInputType.fromHtmlType(htmlInputType)
        val isPasswordField = fromHtml.isPassword ||
            fieldLabel.contains("password", ignoreCase = true) ||
            fieldLabel.contains("passcode", ignoreCase = true) ||
            fieldLabel.contains("pin", ignoreCase = true)
        val resolvedType = when {
            fromHtml != com.example.engine.NokiaInputType.TEXT -> fromHtml
            fieldLabel.contains("pin", ignoreCase = true) || fieldLabel.contains("otp", ignoreCase = true) ->
                com.example.engine.NokiaInputType.PIN
            isPasswordField -> com.example.engine.NokiaInputType.PASSWORD
            fieldLabel.contains("email", ignoreCase = true) -> com.example.engine.NokiaInputType.EMAIL
            fieldLabel.contains("phone", ignoreCase = true) || fieldLabel.contains("mobile", ignoreCase = true) ->
                com.example.engine.NokiaInputType.PHONE
            else -> com.example.engine.NokiaInputType.TEXT
        }
        val label = when (resolvedType) {
            com.example.engine.NokiaInputType.PASSWORD -> "Password"
            com.example.engine.NokiaInputType.PIN -> "PIN"
            com.example.engine.NokiaInputType.NUMBER -> "Number"
            com.example.engine.NokiaInputType.PHONE -> "Phone"
            com.example.engine.NokiaInputType.DATE -> "DD/MM/YYYY"
            com.example.engine.NokiaInputType.TIME -> "HH:mm"
            com.example.engine.NokiaInputType.EMAIL -> "Email"
            com.example.engine.NokiaInputType.URL -> "URL"
            else -> "Text"
        }
        showDialog(
            S40Dialog(
                title = fieldLabel.ifBlank { "Enter text" },
                message = "",
                isInput = true,
                isPassword = isPasswordField,
                isNumeric = resolvedType.isNumericOnly,
                isTimeInput = resolvedType == com.example.engine.NokiaInputType.TIME,
                inputType = resolvedType,
                inputLabel = label,
                inputInitial = if (isPasswordField) "" else initialValue,
                onConfirmText = { typed ->
                    injectBrowserText(typed)
                }
            )
        )
    }

    fun testSmtpConnection() {
        val st = settings.value
        val cfg = com.example.engine.SmtpConfig.fromSettings(st)
        if (!cfg.isValid()) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showDialog(
                S40Dialog(
                    title = "SMTP settings",
                    message = "Enter a valid sender email, SMTP host, and port first.",
                    isError = true
                )
            )
            return
        }
        if (st.flightMode) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Turn off Flight mode to test SMTP")
            return
        }
        if (!st.mobileDataEnabled) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Enable Packet data in Connectivity")
            return
        }
        showToast("Testing SMTP...", 1800L)
        viewModelScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.engine.SmtpEmailClient.testConnection(cfg)
            }
            when (res) {
                is com.example.engine.SmtpResult.Success ->
                    showDialog(S40Dialog("SMTP test", res.serverResponse))
                is com.example.engine.SmtpResult.Error -> {
                    soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                    showDialog(S40Dialog("SMTP error", res.message, isError = true))
                }
            }
        }
    }

    fun clearBrowserAddressEditor() {
        browserInputAdapter.resetTap()
        _browserAddressEditor.value = BrowserAddressEditorState()
        addressEditor.setText("", recordUndo = false)
        syncEditorStates()
    }

    fun setBrowserAddressInputMode(mode: TextInputMode) {
        _browserAddressEditor.value = browserInputAdapter.commitT9(_browserAddressEditor.value).copy(inputMode = mode)
    }

    fun adjustBrowserZoom(delta: Int) {
        val next = (settings.value.browserZoomPercent + delta).coerceIn(70, 200)
        setSetting("browser_zoom", next.toString())
        showToast("Zoom: $next%", 900L)
    }

    fun updateBrowserNavigationMeta(
        url: String,
        title: String?,
        progress: Int?,
        isLoading: Boolean?,
        sslWarning: String?,
        errorText: String?,
        canGoBack: Boolean?,
        canGoForward: Boolean?
    ) {
        NokiaBrowserFacade.onNavigationUpdate(
            url = url,
            title = title,
            progress = progress,
            isLoading = isLoading,
            sslWarning = sslWarning,
            errorText = errorText,
            canGoBack = canGoBack,
            canGoForward = canGoForward
        )
    }

    fun onBrowserFocusNodesScanned(candidates: List<BrowserFocusCandidate>) {
        NokiaBrowserFacade.updateDomFocusCandidates(candidates)
    }

    fun openNewBrowserTab(url: String = settings.value.browserHome) {
        val tab = NokiaBrowserFacade.openNewTab(url, settings.value.browserLowRamMode)
        setBrowserUrl(tab.url)
        showToast("Tab ${tab.tabId} opened", 900L)
    }

    fun switchBrowserTab(tabId: Int) {
        val tab = NokiaBrowserFacade.switchTab(tabId, settings.value.browserLowRamMode) ?: return
        setBrowserUrl(tab.url)
        if (currentScreen.value is S40Screen.BrowserTabs) navigateBack()
    }

    fun closeBrowserTab(tabId: Int) {
        val active = NokiaBrowserFacade.closeTab(tabId)
        if (active != null) setBrowserUrl(active.url)
        showToast("Tab closed", 900L)
    }

    fun recordBrowserDownload(
        fileName: String,
        url: String,
        mimeType: String,
        sizeBytes: Long,
        referer: String = "",
        userAgent: String = ""
    ) = viewModelScope.launch {
        val rawUrl = url.trim()
        val safeMime = mimeType.ifBlank { "application/octet-stream" }
        val safeName = fileName.ifBlank { "download.bin" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val lower = rawUrl.lowercase(Locale.US)
        val ctx = getApplication<Application>()

        if (lower.startsWith("blob_error:")) {
            val code = lower.removePrefix("blob_error:").substringBefore('|')
            val statusLabel = when (code) {
                "too_large" -> "Blob > 12 MB limit"
                "timeout" -> "Blob download timed out"
                "js_disabled" -> "Enable JS for blob download"
                else -> "Blob download failed"
            }
            repository.insertBrowserDownload(
                BrowserDownloadEntity(
                    fileName = safeName,
                    url = rawUrl.substringAfter('|', missingDelimiterValue = "blob:"),
                    mimeType = safeMime,
                    sizeBytes = sizeBytes.coerceAtLeast(0L),
                    status = statusLabel
                )
            )
            showToast(statusLabel)
            return@launch
        }

        if (lower.startsWith("blob:")) {
            repository.insertBrowserDownload(
                BrowserDownloadEntity(
                    fileName = safeName,
                    url = rawUrl,
                    mimeType = safeMime,
                    sizeBytes = sizeBytes.coerceAtLeast(0L),
                    status = "Blob download failed"
                )
            )
            showToast("Blob download failed")
            return@launch
        }

        if (lower.startsWith("data:")) {
            showToast("Saving $safeName...", 1200L)
            val savedData = withContext(Dispatchers.IO) {
                runCatching {
                    val comma = rawUrl.indexOf(',')
                    if (comma <= 5) return@runCatching null
                    val meta = rawUrl.substring(5, comma)
                    val payload = rawUrl.substring(comma + 1)
                    val resolvedMime = meta.substringBefore(';').ifBlank { safeMime }
                    val bytes = if (meta.contains(";base64", ignoreCase = true)) {
                        android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                    } else {
                        java.net.URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                    }
                    if (bytes.size > 16 * 1024 * 1024) return@runCatching null
                    val guessedName = if (safeName == "download" || safeName == "download.bin") {
                        FileStorageEngine.guessFileName("download", null, resolvedMime)
                    } else safeName
                    val folder = FileStorageEngine.inferFolder(guessedName, resolvedMime)
                    val dir = FileStorageEngine.folderDir(ctx, folder)
                    val dest = FileStorageEngine.uniqueFile(dir, guessedName.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
                    dest.writeBytes(bytes)
                    Triple(dest, folder, resolvedMime)
                }.getOrNull()
            }
            if (savedData == null) {
                showToast("Download failed: $safeName")
                return@launch
            }
            val (savedFile, folder, finalMime) = savedData
            val kb = ((savedFile.length().coerceAtLeast(0L) + 1023L) / 1024L).toInt().coerceAtLeast(1)
            val entity = FileItemEntity(
                name = savedFile.name,
                folder = folder,
                storage = "Phone",
                mimeType = finalMime,
                sizeKb = kb,
                resourceKey = savedFile.absolutePath,
                contentText = ""
            )
            repository.addFile(entity)
            repository.insertBrowserDownload(
                BrowserDownloadEntity(
                    fileName = savedFile.name,
                    url = "data:$finalMime",
                    mimeType = finalMime,
                    sizeBytes = savedFile.length().coerceAtLeast(0L),
                    status = "Completed"
                )
            )
            _storageRevision.value++
            val msg = if (savedFile.name.endsWith(".jar", ignoreCase = true) ||
                savedFile.name.endsWith(".jad", ignoreCase = true)
            ) {
                "Saved ${savedFile.name} to ${FileStorageEngine.folderDisplayName(folder)}"
            } else {
                "Downloaded ${savedFile.name}"
            }
            showToast(msg)
            return@launch
        }

        val requireTls = settings.value.configTlsRequired
        val isHttps = lower.startsWith("https://")
        val isHttp = lower.startsWith("http://")
        if (!isHttps && !(isHttp && !requireTls)) {
            repository.insertBrowserDownload(
                BrowserDownloadEntity(
                    fileName = safeName,
                    url = rawUrl,
                    mimeType = safeMime,
                    sizeBytes = sizeBytes.coerceAtLeast(0L),
                    status = "Blocked (HTTPS only)"
                )
            )
            showToast("Download blocked: app requires HTTPS")
            return@launch
        }

        showToast("Downloading $safeName...", 1200L)
        var failReason = "Failed"
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val effectiveUa = userAgent.ifBlank { com.example.engine.BrowserEnvironment.realDeviceUserAgent(ctx) }
                val client = okhttp3.OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                val reqBuilder = okhttp3.Request.Builder()
                    .url(rawUrl)
                    .header("User-Agent", effectiveUa)
                    .header("Accept", "*/*")
                if (referer.startsWith("https://", ignoreCase = true) || referer.startsWith("http://", ignoreCase = true)) {
                    reqBuilder.header("Referer", referer)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (requireTls && !resp.request.url.isHttps) {
                        failReason = "Blocked (HTTP redirect)"
                        return@use null
                    }
                    if (!resp.isSuccessful) {
                        failReason = "HTTP ${resp.code}"
                        return@use null
                    }
                    val body = resp.body ?: run {
                        failReason = "Empty response"
                        return@use null
                    }
                    val resolvedMime = body.contentType()?.toString()?.substringBefore(';')?.trim()
                        ?.takeIf { it.isNotBlank() } ?: safeMime
                    val cd = resp.header("Content-Disposition")
                    val finalName = if (!cd.isNullOrBlank() || safeName == "download.bin" || safeName == "download") {
                        FileStorageEngine.guessFileName(resp.request.url.toString(), cd, resolvedMime)
                            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                            .ifBlank { safeName }
                    } else safeName
                    val folder = FileStorageEngine.inferFolder(finalName, resolvedMime)
                    val dir = FileStorageEngine.folderDir(ctx, folder)
                    val dest = FileStorageEngine.uniqueFile(dir, finalName)
                    val maxBytes = 50L * 1024L * 1024L
                    var written = 0L
                    body.byteStream().use { input ->
                        java.io.FileOutputStream(dest).use { output ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                written += read
                                if (written > maxBytes) {
                                    output.flush()
                                    dest.delete()
                                    failReason = "File > 50 MB"
                                    return@use null
                                }
                                output.write(buf, 0, read)
                            }
                        }
                    }
                    Triple(dest, folder, resolvedMime)
                }
            }.getOrElse { ex ->
                failReason = ex.javaClass.simpleName.ifBlank { "Network error" }
                null
            }
        }
        if (result == null) {
            repository.insertBrowserDownload(
                BrowserDownloadEntity(
                    fileName = safeName,
                    url = rawUrl,
                    mimeType = safeMime,
                    sizeBytes = sizeBytes.coerceAtLeast(0L),
                    status = failReason
                )
            )
            showToast("Download failed ($failReason)")
            return@launch
        }
        val (savedFile, folder, finalMime) = result
        val actualBytes = savedFile.length().coerceAtLeast(0L)
        val kb = ((actualBytes + 1023L) / 1024L).toInt().coerceAtLeast(1)
        val entity = FileItemEntity(
            name = savedFile.name,
            folder = folder,
            storage = "Phone",
            mimeType = finalMime,
            sizeKb = kb,
            resourceKey = savedFile.absolutePath,
            contentText = ""
        )
        repository.addFile(entity)
        repository.insertBrowserDownload(
            BrowserDownloadEntity(
                fileName = savedFile.name,
                url = rawUrl,
                mimeType = finalMime,
                sizeBytes = actualBytes,
                status = "Completed"
            )
        )
        _storageRevision.value++
        val msg = if (savedFile.name.endsWith(".jar", ignoreCase = true) ||
            savedFile.name.endsWith(".jad", ignoreCase = true)
        ) {
            "Saved ${savedFile.name} to ${FileStorageEngine.folderDisplayName(folder)}"
        } else {
            "Downloaded ${savedFile.name}"
        }
        showToast(msg)
    }

    fun downloadBrowserUrl(rawUrl: String, label: String = "") {
        val clean = rawUrl.trim()
        if (clean.isBlank()) {
            showToast("No downloadable link")
            return
        }
        val guessed = FileStorageEngine.guessFileName(
            clean,
            null,
            null
        ).ifBlank { label.take(32).ifBlank { "download.bin" } }
        recordBrowserDownload(
            fileName = guessed,
            url = clean,
            mimeType = "application/octet-stream",
            sizeBytes = 0L,
            referer = _browserUrl.value
        )
    }

    fun retryBrowserDownload(item: BrowserDownloadEntity) {
        viewModelScope.launch {
            repository.deleteBrowserDownload(item)
            recordBrowserDownload(
                fileName = item.fileName,
                url = item.url,
                mimeType = item.mimeType,
                sizeBytes = item.sizeBytes,
                referer = _browserUrl.value
            )
        }
    }

    fun deleteBrowserDownload(item: BrowserDownloadEntity) = viewModelScope.launch {
        repository.deleteBrowserDownload(item)
        showToast("Removed ${item.fileName}")
    }

    fun clearBrowserDownloads() = viewModelScope.launch {
        repository.clearAllBrowserDownloads()
        showToast("Downloads cleared")
    }

    fun notifyBrowserMemoryPressure(level: Int) {
        NokiaBrowserFacade.notifyMemoryPressure(level)
    }

    fun openUrlFromJ2me(url: String) {
        val safe = NokiaBrowserFacade.normalizeInput(url, settings.value)
        navigateTo(S40Screen.WebBrowserView(safe))
    }

    fun setManualClockTime(hhmm: String) {
        val normalized = normalizeTimeInputTo24h(hhmm, is24h = true, amPm = "AM")
        if (normalized == null) {
            showToast("Use HH:mm format")
            return
        }
        val parts = normalized.split(':')
        val h = parts[0].toInt()
        val m = parts[1].toInt()
        val tz = runCatching { java.util.TimeZone.getTimeZone(settings.value.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
        val cal = java.util.Calendar.getInstance(tz)
        val sysMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val targetMin = h * 60 + m
        val diff = (targetMin - sysMin).toLong()
        setSetting("auto_time_update", "false")
        setSetting("clock_offset_min", diff.toString())
        showToast("Time updated to ${formatTimeForDisplay(normalized, settings.value.time24h)}")
    }

    fun clearBrowserCache() {
        com.example.browser.NokiaBrowserFacade.clearBrowsingData()
        setSetting("packet_data_kb", "0")
        showToast("Browser cache & cookies cleared")
    }

    fun restoreFactorySettings() = viewModelScope.launch {
        val ctx = getApplication<Application>()
        BootCrashManager.setFastBootPreferred(ctx, false)
        BootCrashManager.setCrashRecoveryPreferred(ctx, true)
        BootCrashManager.clearCrashState(ctx)
        repository.resetFactorySettings()
        localPukBlockedOverride = false
        _stkPath.value = emptyList()
        _writingLanguage.value = null
        _standbyFocusIdx.value = -1
        _backstack.value = listOf(S40Screen.Standby)
        NokiaNativeBridge.uiResetToStandby()
        showToast("Factory settings restored")
        startBootSequence(ignoreCrashOnce = true, forceFastBoot = false)
    }

    fun restoreFactoryAll() = viewModelScope.launch {
        val ctx = getApplication<Application>()
        BootCrashManager.setFastBootPreferred(ctx, false)
        BootCrashManager.setCrashRecoveryPreferred(ctx, true)
        BootCrashManager.clearCrashState(ctx)
        withContext(Dispatchers.IO) {
            runCatching { FileStorageEngine.rootDir(ctx).deleteRecursively() }
        }
        repository.resetFactoryAll()
        localPukBlockedOverride = false
        _stkPath.value = emptyList()
        _writingLanguage.value = null
        _standbyFocusIdx.value = -1
        _contactSearch.value = ""
        _textBuffer.value = ""
        _dialBuffer.value = ""
        _backstack.value = listOf(S40Screen.Standby)
        NokiaNativeBridge.uiResetToStandby()
        showToast("All data erased")
        startBootSequence(ignoreCrashOnce = true, forceFastBoot = false)
    }

    fun cycleFileSortMode() {
        val next = when (_fileSortMode.value) {
            FileSortMode.DATE -> FileSortMode.NAME
            FileSortMode.NAME -> FileSortMode.SIZE
            FileSortMode.SIZE -> FileSortMode.DATE
        }
        setFileSortMode(next)
    }

    fun setFileSortMode(mode: FileSortMode) {
        _fileSortMode.value = mode
        showToast("Sort: ${mode.label}")
    }

    fun setMusicSortMode(mode: MusicSortMode) {
        _musicSortMode.value = mode
        showToast("Sort: ${mode.label}")
    }

    fun sortedFiles(
        list: List<FileItemEntity>,
        mode: FileSortMode = _fileSortMode.value
    ): List<FileItemEntity> = when (mode) {
        FileSortMode.NAME -> list.sortedBy { it.name.lowercase(Locale.US) }
        FileSortMode.DATE -> list.sortedByDescending { it.createdAt }
        FileSortMode.SIZE -> list.sortedByDescending { it.sizeKb }
    }

    fun sortedMusicFiles(
        list: List<FileItemEntity> = audioLibraryFiles(),
        mode: MusicSortMode = _musicSortMode.value
    ): List<FileItemEntity> = when (mode) {
        MusicSortMode.NAME -> list.sortedBy { it.name.lowercase(Locale.US) }
        MusicSortMode.DATE -> list.sortedByDescending { it.createdAt }
        MusicSortMode.SIZE -> list.sortedByDescending { it.sizeKb }
        MusicSortMode.ARTIST -> list.sortedWith(
            compareBy<FileItemEntity> {
                val artist = MediaMetadataCache.peekMeta(it.resourceKey)?.artist.orEmpty()
                if (artist.isBlank() || artist.equals("Unknown", true)) "~"
                else artist.lowercase(Locale.US)
            }.thenBy { it.name.lowercase(Locale.US) }
        )
    }

    fun sortedVideoFiles(mode: FileSortMode = _fileSortMode.value): List<FileItemEntity> =
        sortedFiles(videoLibraryFiles(), mode)

    fun galleryMediaFiles(mode: FileSortMode = _fileSortMode.value): List<FileItemEntity> =
        sortedFiles(
            files.value.filter {
                it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" ||
                    FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) ||
                    it.mimeType.startsWith("image/")
            },
            mode
        )

    fun sortedImageFiles(mode: FileSortMode = _fileSortMode.value): List<FileItemEntity> =
        sortedFiles(
            files.value.filter {
                it.folder == "Images" || it.folder == "Graphics" || it.folder == "Themes" ||
                    it.mimeType.startsWith("image/")
            },
            mode
        )

    fun setFileSearchQuery(query: String) {
        _fileSearchQuery.value = query.trim()
    }

    fun clearFileSearch() {
        _fileSearchQuery.value = ""
    }

    // Real On-Device File Manager & Gallery operations
    fun importFileFromUri(
        uri: Uri,
        preferredFolder: String? = null,
        autoInstallJar: Boolean = false,
        onImported: ((FileItemEntity) -> Unit)? = null
    ) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val imported = withContext(Dispatchers.IO) {
            FileStorageEngine.importFromUri(ctx, uri, preferredFolder)
        }
        if (imported == null) {
            showToast("Import failed or file too large")
            return@launch
        }
        val entity = FileItemEntity(
            name = imported.displayName,
            folder = imported.folder,
            storage = "Phone",
            mimeType = imported.mimeType,
            sizeKb = imported.sizeKb,
            resourceKey = imported.file.absolutePath,
            contentText = ""
        )
        repository.addFile(entity)
        onImported?.invoke(entity)
        val isJar = imported.displayName.endsWith(".jar", ignoreCase = true)
        val isJad = imported.displayName.endsWith(".jad", ignoreCase = true)
        if (autoInstallJar && isJar) {
            installJarFile(entity)
        } else if (autoInstallJar && isJad) {
            installJadFile(entity)
        } else if (onImported == null) {
            showToast("Imported ${imported.displayName}")
        }
    }

    private fun storageMatches(itemStorage: String, targetStorage: String): Boolean {
        val effTarget = targetStorage.ifBlank { "Phone" }
        val effItem = itemStorage.ifBlank { "Phone" }
        return effItem == effTarget
    }

    fun syncDirectoryFiles(relPath: String, storage: String = "Phone") = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val effStorage = if (storage == "MemoryCard" && FileStorageEngine.sdCardRootDir(ctx) != null) "MemoryCard" else "Phone"
        val normDir = FileStorageEngine.sanitizeFolderPath(relPath)
        val missing = withContext(Dispatchers.IO) {
            FileStorageEngine.syncNativeStorageRoots(ctx)
            FileStorageEngine.findUntrackedDiskFiles(ctx, normDir, effStorage, files.value)
        }
        if (missing.isNotEmpty()) {
            missing.forEach { entity ->
                val alreadyInDb = files.value.any {
                    FileStorageEngine.isRealFilePath(it.resourceKey) &&
                        runCatching { File(it.resourceKey.removePrefix("file://")).canonicalPath }.getOrNull() ==
                        runCatching { File(entity.resourceKey.removePrefix("file://")).canonicalPath }.getOrNull()
                }
                if (!alreadyInDb) {
                    repository.addFile(entity)
                }
            }
            _storageRevision.value++
        }
    }

    fun createFolder(name: String, storage: String = "Phone", parentRelPath: String = "") = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val clean = FileStorageEngine.sanitizeFolderName(name)
        if (clean.isBlank()) {
            showToast("Enter a folder name")
            return@launch
        }
        val created = withContext(Dispatchers.IO) {
            FileStorageEngine.createFolderOnDisk(ctx, clean, storage, parentRelPath)
        }
        if (created == null) {
            showToast("Unable to create folder")
            return@launch
        }
        _storageRevision.value++
        showToast("Folder '${created.name}' created")
    }

    fun renameFolder(oldRelPath: String, newName: String, storage: String = "Phone", onRenamedRelPath: ((String) -> Unit)? = null) = viewModelScope.launch {
        val normOld = FileStorageEngine.sanitizeFolderPath(oldRelPath)
        if (normOld.isBlank() || FileStorageEngine.isBuiltInFolder(normOld)) {
            showToast("System folder cannot be renamed")
            return@launch
        }
        val ctx = getApplication<Application>()
        val oldRootDir = withContext(Dispatchers.IO) {
            FileStorageEngine.resolveRelDir(ctx, normOld, storage, createIfMissing = false)
        }
        val renamed = withContext(Dispatchers.IO) {
            FileStorageEngine.renameFolderOnDisk(ctx, normOld, newName, storage)
        }
        if (renamed == null) {
            showToast("Invalid or existing folder name")
            return@launch
        }
        val parentRel = if (normOld.contains('/')) normOld.substringBeforeLast('/') else ""
        val newRelPath = if (parentRel.isEmpty()) renamed.name else "$parentRel/${renamed.name}"
        val oldPrefix = oldRootDir.absolutePath
        val newPrefix = renamed.absolutePath

        val affected = files.value.filter { f ->
            val fFolder = FileStorageEngine.sanitizeFolderPath(f.folder)
            storageMatches(f.storage, storage) &&
                (fFolder == normOld || fFolder.startsWith("$normOld/"))
        }
        var currentWallpaper = settings.value.customWallpaperPath
        affected.forEach { f ->
            val fFolder = FileStorageEngine.sanitizeFolderPath(f.folder)
            val updatedFolder = if (fFolder == normOld) newRelPath else newRelPath + fFolder.removePrefix(normOld)
            val updatedPath = if (FileStorageEngine.isRealFilePath(f.resourceKey)) {
                val raw = f.resourceKey.removePrefix("file://")
                if (raw.startsWith(oldPrefix)) {
                    newPrefix + raw.removePrefix(oldPrefix)
                } else {
                    File(renamed, File(raw).name).absolutePath
                }
            } else f.resourceKey
            if (currentWallpaper.isNotBlank() && currentWallpaper == f.resourceKey) {
                currentWallpaper = updatedPath
                setSetting("custom_wallpaper_path", updatedPath)
            }
            repository.updateFile(f.copy(folder = updatedFolder, resourceKey = updatedPath))
        }
        val clip = _fileClipboard.value
        if (clip.hasItem && clip.storage == storage && (clip.relPath == normOld || clip.relPath.startsWith("$normOld/"))) {
            clearFileClipboard()
        }
        onRenamedRelPath?.invoke(newRelPath)
        _storageRevision.value++
        showToast("Renamed to '${renamed.name}'")
    }

    fun deleteFolder(
        folderRelPath: String,
        storage: String = "Phone",
        onDeleted: ((Boolean) -> Unit)? = null
    ) = viewModelScope.launch {
        val norm = FileStorageEngine.sanitizeFolderPath(folderRelPath)
        if (norm.isBlank() || FileStorageEngine.isBuiltInFolder(norm)) {
            showToast("System folder cannot be deleted")
            onDeleted?.invoke(false)
            return@launch
        }
        val ctx = getApplication<Application>()
        val affected = files.value.filter { f ->
            val fFolder = FileStorageEngine.sanitizeFolderPath(f.folder)
            storageMatches(f.storage, storage) &&
                (fFolder == norm || fFolder.startsWith("$norm/"))
        }
        if (affected.any { _mediaState.value.activeMusicFileId == it.id }) {
            stopMusic()
        }
        val ok = withContext(Dispatchers.IO) {
            FileStorageEngine.deleteFolderOnDisk(ctx, norm, storage)
        }
        if (ok) {
            affected.forEach { f ->
                if (settings.value.customWallpaperPath.isNotBlank() && settings.value.customWallpaperPath == f.resourceKey) {
                    setSetting("custom_wallpaper_path", "")
                }
                repository.deleteFile(f)
            }
            val clip = _fileClipboard.value
            if (clip.hasItem && clip.storage == storage && (clip.relPath == norm || clip.relPath.startsWith("$norm/"))) {
                clearFileClipboard()
            }
        }
        onDeleted?.invoke(ok)
        if (ok) {
            _storageRevision.value++
        }
        showToast(if (ok) "Folder deleted" else "Could not delete folder")
    }

    fun createGalleryFolderFile(name: String, folder: String, storage: String = "Phone", content: String = "") =
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val safeBase = FileStorageEngine.sanitizeFileName(name)
            val safeName = if (safeBase.contains('.')) safeBase else "$safeBase.txt"
            val normFolder = FileStorageEngine.sanitizeFolderPath(folder)
            val diskFile = withContext(Dispatchers.IO) {
                FileStorageEngine.writeTextFile(ctx, normFolder, safeName, content, storage)
            }
            val kb = ((diskFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
            repository.addFile(
                FileItemEntity(
                    name = diskFile.name,
                    folder = normFolder,
                    storage = storage,
                    mimeType = FileStorageEngine.guessMimeFromName(diskFile.name) ?: "text/plain",
                    sizeKb = kb,
                    resourceKey = diskFile.absolutePath,
                    contentText = content
                )
            )
            _storageRevision.value++
            showToast("Saved ${diskFile.name}")
        }

    fun renameFile(file: FileItemEntity, newName: String) = viewModelScope.launch {
        val cleanName = FileStorageEngine.sanitizeFileName(newName)
        if (cleanName.isBlank()) {
            showToast("Enter a valid name")
            return@launch
        }
        val ctx = getApplication<Application>()
        val isDiskFile = FileStorageEngine.isRealFilePath(file.resourceKey)
        val renamedFile = if (isDiskFile) {
            withContext(Dispatchers.IO) { FileStorageEngine.renameFileOnDisk(ctx, file.resourceKey, cleanName) }
        } else null
        if (isDiskFile && renamedFile == null) {
            showToast("Name already exists or invalid")
            return@launch
        }
        val finalName = renamedFile?.name ?: cleanName
        val finalPath = renamedFile?.absolutePath ?: file.resourceKey
        val finalMime = FileStorageEngine.guessMimeFromName(finalName) ?: file.mimeType
        if (settings.value.customWallpaperPath.isNotBlank() && settings.value.customWallpaperPath == file.resourceKey) {
            setSetting("custom_wallpaper_path", finalPath)
        }
        val updated = file.copy(
            name = finalName,
            mimeType = finalMime,
            resourceKey = finalPath
        )
        if (file.id > 0L) {
            repository.updateFile(updated)
        } else {
            repository.addFile(updated.copy(id = 0L))
        }
        val clip = _fileClipboard.value
        val normFolder = FileStorageEngine.sanitizeFolderPath(file.folder)
        val oldRel = FileStorageEngine.relPathForDiskFile(ctx, file.resourceKey, file.storage.ifBlank { "Phone" })
            ?: if (normFolder.isEmpty()) file.name else "$normFolder/${file.name}"
        if (clip.hasItem && !clip.isDirectory && storageMatches(clip.storage, file.storage) && clip.relPath == oldRel) {
            clearFileClipboard()
        }
        _storageRevision.value++
        showToast("Renamed to $finalName")
    }

    fun moveFileToFolder(
        file: FileItemEntity,
        targetFolder: String,
        targetStorage: String = file.storage.ifBlank { "Phone" }
    ) = viewModelScope.launch {
        val normFolder = FileStorageEngine.sanitizeFolderPath(targetFolder)
        val srcStorage = file.storage.ifBlank { "Phone" }
        val dstStorage = if (targetStorage == "MemoryCard") "MemoryCard" else "Phone"
        val curFolder = FileStorageEngine.sanitizeFolderPath(file.folder)
        if (curFolder == normFolder && storageMatches(srcStorage, dstStorage)) {
            showToast("Already in ${if (normFolder.isEmpty()) "root" else FileStorageEngine.folderDisplayName(normFolder)}")
            return@launch
        }
        val ctx = getApplication<Application>()
        val isDisk = FileStorageEngine.isRealFilePath(file.resourceKey)
        val movedFile = if (isDisk) {
            withContext(Dispatchers.IO) {
                FileStorageEngine.moveFileOnDisk(ctx, file.resourceKey, normFolder, file.name, dstStorage)
            }
        } else null
        if (isDisk && movedFile == null) {
            showToast("Could not move file")
            return@launch
        }
        val finalPath = movedFile?.absolutePath ?: file.resourceKey
        if (settings.value.customWallpaperPath.isNotBlank() && settings.value.customWallpaperPath == file.resourceKey) {
            setSetting("custom_wallpaper_path", finalPath)
        }
        val updated = file.copy(
            folder = normFolder,
            storage = dstStorage,
            name = movedFile?.name ?: file.name,
            resourceKey = finalPath
        )
        if (file.id > 0L) {
            repository.updateFile(updated)
        } else {
            repository.addFile(updated.copy(id = 0L))
        }
        val clip = _fileClipboard.value
        val oldRel = FileStorageEngine.relPathForDiskFile(ctx, file.resourceKey, srcStorage)
            ?: if (curFolder.isEmpty()) file.name else "$curFolder/${file.name}"
        if (clip.hasItem && !clip.isDirectory && storageMatches(clip.storage, srcStorage) && clip.relPath == oldRel) {
            clearFileClipboard()
        }
        _storageRevision.value++
        val destLabel = if (normFolder.isEmpty()) (if (dstStorage == "MemoryCard") "SD card" else "Phone memory") else FileStorageEngine.folderDisplayName(normFolder)
        showToast("Moved to $destLabel")
    }

    fun shareFile(file: FileItemEntity) {
        val diskPath = if (FileStorageEngine.isRealFilePath(file.resourceKey)) {
            file.resourceKey.removePrefix("file://")
        } else {
            ""
        }
        val textContent = file.contentText.trim().ifBlank {
            val isTextLike = file.mimeType.startsWith("text/", ignoreCase = true) ||
                file.name.endsWith(".txt", ignoreCase = true) ||
                file.name.endsWith(".vcf", ignoreCase = true) ||
                file.name.endsWith(".jad", ignoreCase = true) ||
                file.name.endsWith(".csv", ignoreCase = true) ||
                file.name.endsWith(".json", ignoreCase = true) ||
                file.name.endsWith(".xml", ignoreCase = true) ||
                file.name.endsWith(".log", ignoreCase = true) ||
                file.name.endsWith(".html", ignoreCase = true) ||
                file.name.endsWith(".htm", ignoreCase = true)
            if (isTextLike && diskPath.isNotBlank()) {
                runCatching {
                    val ioFile = java.io.File(diskPath)
                    if (ioFile.exists() && ioFile.isFile && ioFile.length() > 0L) {
                        val bytes = ByteArray(minOf(ioFile.length(), 4096L).toInt())
                        ioFile.inputStream().use { it.read(bytes) }
                        String(bytes, Charsets.UTF_8).trim()
                    } else ""
                }.getOrDefault("")
            } else ""
        }
        val res = NokiaShare.shareFile(
            filePath = diskPath,
            fileName = file.name,
            mimeType = file.mimeType,
            fileSizeKb = file.sizeKb,
            title = file.name,
            fallbackText = textContent
        )
        if (!res.isSuccess) showToast(res.message)
    }

    fun copyFile(
        file: FileItemEntity,
        targetFolder: String? = null,
        targetStorage: String? = null
    ) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val srcStorage = file.storage.ifBlank { "Phone" }
        val dstStorage = (targetStorage ?: srcStorage).ifBlank { "Phone" }
        val dstFolder = FileStorageEngine.sanitizeFolderPath(targetFolder ?: file.folder)
        val samePlace = targetFolder == null && targetStorage == null
        val requestedName = if (samePlace) "Copy_${file.name}" else file.name
        val isDisk = FileStorageEngine.isRealFilePath(file.resourceKey)
        val copied = if (isDisk) {
            withContext(Dispatchers.IO) {
                FileStorageEngine.copyFileOnDisk(ctx, file.resourceKey, dstFolder, requestedName, dstStorage)
            }
        } else null
        if (isDisk && copied == null) {
            showToast("Copy failed")
            return@launch
        }
        repository.addFile(
            file.copy(
                id = 0,
                name = copied?.name ?: requestedName,
                folder = dstFolder,
                storage = dstStorage,
                resourceKey = copied?.absolutePath ?: file.resourceKey,
                createdAt = System.currentTimeMillis()
            )
        )
        _storageRevision.value++
        val destLabel = if (dstFolder.isEmpty()) (if (dstStorage == "MemoryCard") "SD card" else "Phone memory") else FileStorageEngine.folderDisplayName(dstFolder)
        showToast(if (samePlace) "Copied" else "Copied to $destLabel")
    }

    fun copyFolderTo(
        srcRelPath: String,
        srcStorage: String,
        dstParentRelPath: String,
        dstStorage: String
    ) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val newRel = withContext(Dispatchers.IO) {
            FileStorageEngine.syncNativeStorageRoots(ctx)
            NokiaNativeBridge.fsCopyEntry(srcStorage, srcRelPath, dstStorage, dstParentRelPath, "")
        }
        if (newRel == null) {
            showToast("Cannot copy folder here")
            return@launch
        }
        syncDirectoryFiles(newRel, dstStorage)
        _storageRevision.value++
        showToast("Copied folder to ${newRel.substringAfterLast('/')}")
    }

    fun moveFolderTo(
        srcRelPath: String,
        srcStorage: String,
        dstParentRelPath: String,
        dstStorage: String,
        onResult: ((Boolean) -> Unit)? = null
    ) = viewModelScope.launch {
        val normSrc = FileStorageEngine.sanitizeFolderPath(srcRelPath)
        if (normSrc.isBlank() || FileStorageEngine.isBuiltInFolder(normSrc)) {
            showToast("System folder cannot be moved")
            onResult?.invoke(false)
            return@launch
        }
        val ctx = getApplication<Application>()
        val oldDir = withContext(Dispatchers.IO) {
            FileStorageEngine.resolveRelDir(ctx, normSrc, srcStorage, createIfMissing = false)
        }
        val newRel = withContext(Dispatchers.IO) {
            FileStorageEngine.syncNativeStorageRoots(ctx)
            NokiaNativeBridge.fsMoveEntry(srcStorage, normSrc, dstStorage, dstParentRelPath)
        }
        if (newRel == null) {
            showToast("Cannot move folder here")
            onResult?.invoke(false)
            return@launch
        }
        val newDir = withContext(Dispatchers.IO) {
            FileStorageEngine.resolveRelDir(ctx, newRel, dstStorage, createIfMissing = false)
        }
        val oldPrefix = oldDir.absolutePath
        val newPrefix = newDir.absolutePath
        val affected = files.value.filter { f ->
            val fFolder = FileStorageEngine.sanitizeFolderPath(f.folder)
            storageMatches(f.storage, srcStorage) &&
                (fFolder == normSrc || fFolder.startsWith("$normSrc/"))
        }
        affected.forEach { f ->
            val fFolder = FileStorageEngine.sanitizeFolderPath(f.folder)
            val updatedFolder = if (fFolder == normSrc) newRel else newRel + fFolder.removePrefix(normSrc)
            val updatedPath = if (FileStorageEngine.isRealFilePath(f.resourceKey)) {
                val raw = f.resourceKey.removePrefix("file://")
                if (raw.startsWith(oldPrefix)) newPrefix + raw.removePrefix(oldPrefix)
                else File(newDir, File(raw).name).absolutePath
            } else f.resourceKey
            if (settings.value.customWallpaperPath.isNotBlank() && settings.value.customWallpaperPath == f.resourceKey) {
                setSetting("custom_wallpaper_path", updatedPath)
            }
            repository.updateFile(f.copy(folder = updatedFolder, storage = dstStorage, resourceKey = updatedPath))
        }
        _storageRevision.value++
        onResult?.invoke(true)
        showToast("Moved folder to ${if (newRel.contains('/')) newRel.substringBeforeLast('/') else (if (dstStorage == "MemoryCard") "SD card" else "Phone")}")
    }

    fun setFileClipboardForFile(file: FileItemEntity, isCut: Boolean) {
        val ctx = getApplication<Application>()
        val effStorage = file.storage.ifBlank {
            FileStorageEngine.detectStorageForPath(ctx, file.resourceKey, "Phone")
        }
        val normFolder = FileStorageEngine.sanitizeFolderPath(file.folder)
        val diskRel = FileStorageEngine.relPathForDiskFile(ctx, file.resourceKey, effStorage)
        val relPath = diskRel ?: if (normFolder.isEmpty()) file.name else "$normFolder/${file.name}"
        FileStorageEngine.syncNativeStorageRoots(ctx)
        val op = if (isCut) NokiaNativeBridge.FileClipboardOp.MOVE else NokiaNativeBridge.FileClipboardOp.COPY
        virtualClipboardEntity = file
        NokiaNativeBridge.fsSetClipboard(op, effStorage, relPath, file.name, false)
        _fileClipboard.value = NokiaNativeBridge.fsClipboard()
        showToast(if (isCut) "Cut: ${file.name} (navigate & Paste)" else "Copied: ${file.name} (navigate & Paste)")
    }

    fun setFileClipboardForFolder(relPath: String, storage: String, isCut: Boolean) {
        val norm = FileStorageEngine.sanitizeFolderPath(relPath)
        if (norm.isBlank()) return
        if (isCut && FileStorageEngine.isBuiltInFolder(norm)) {
            showToast("System folder cannot be moved")
            return
        }
        val ctx = getApplication<Application>()
        FileStorageEngine.syncNativeStorageRoots(ctx)
        val effStorage = if (storage == "MemoryCard") "MemoryCard" else "Phone"
        val op = if (isCut) NokiaNativeBridge.FileClipboardOp.MOVE else NokiaNativeBridge.FileClipboardOp.COPY
        virtualClipboardEntity = null
        NokiaNativeBridge.fsSetClipboard(op, effStorage, norm, norm.substringAfterLast('/'), true)
        _fileClipboard.value = NokiaNativeBridge.fsClipboard()
        showToast(if (isCut) "Cut folder: ${norm.substringAfterLast('/')}" else "Copied folder: ${norm.substringAfterLast('/')}")
    }

    fun clearFileClipboard() {
        virtualClipboardEntity = null
        NokiaNativeBridge.fsClearClipboard()
        _fileClipboard.value = NokiaNativeBridge.FileClipboardState()
    }

    fun pasteClipboard(dstStorage: String, dstParentRelPath: String) = viewModelScope.launch {
        val clip = _fileClipboard.value
        if (!clip.hasItem) return@launch
        val normDst = FileStorageEngine.sanitizeFolderPath(dstParentRelPath)
        val effDstStorage = if (dstStorage == "MemoryCard") "MemoryCard" else "Phone"

        val vFile = virtualClipboardEntity
        if (vFile != null && !FileStorageEngine.isRealFilePath(vFile.resourceKey) && !clip.isDirectory) {
            if (clip.op == NokiaNativeBridge.FileClipboardOp.MOVE) {
                moveFileToFolder(vFile, normDst, effDstStorage)
                clearFileClipboard()
            } else {
                copyFile(vFile, normDst, effDstStorage)
            }
            return@launch
        }

        if (clip.isDirectory) {
            if (clip.op == NokiaNativeBridge.FileClipboardOp.MOVE) {
                moveFolderTo(clip.relPath, clip.storage, normDst, effDstStorage) { ok ->
                    if (ok) clearFileClipboard()
                }
            } else {
                copyFolderTo(clip.relPath, clip.storage, normDst, effDstStorage)
            }
            return@launch
        }

        val ctx = getApplication<Application>()
        val resultRel = withContext(Dispatchers.IO) {
            FileStorageEngine.syncNativeStorageRoots(ctx)
            NokiaNativeBridge.fsPasteClipboard(effDstStorage, normDst)
        }
        if (resultRel == null) {
            showToast("Cannot paste here")
            return@launch
        }
        val dstFile = withContext(Dispatchers.IO) {
            File(FileStorageEngine.rootDirForStorage(ctx, effDstStorage), resultRel)
        }
        val srcFile = files.value.find { f ->
            val fStorage = f.storage.ifBlank { "Phone" }
            val fNorm = FileStorageEngine.sanitizeFolderPath(f.folder)
            val fRel = FileStorageEngine.relPathForDiskFile(ctx, f.resourceKey, fStorage)
                ?: if (fNorm.isEmpty()) f.name else "$fNorm/${f.name}"
            storageMatches(fStorage, clip.storage) && fRel == clip.relPath
        }
        if (clip.op == NokiaNativeBridge.FileClipboardOp.MOVE) {
            if (srcFile != null) {
                if (settings.value.customWallpaperPath.isNotBlank() && settings.value.customWallpaperPath == srcFile.resourceKey) {
                    setSetting("custom_wallpaper_path", dstFile.absolutePath)
                }
                repository.updateFile(
                    srcFile.copy(
                        name = dstFile.name,
                        folder = normDst,
                        storage = effDstStorage,
                        resourceKey = dstFile.absolutePath
                    )
                )
            } else {
                syncDirectoryFiles(normDst, effDstStorage)
            }
            virtualClipboardEntity = null
            _fileClipboard.value = NokiaNativeBridge.fsClipboard()
        } else {
            val kb = ((dstFile.length() + 1023L) / 1024L).coerceAtLeast(1L).toInt()
            val mime = srcFile?.mimeType ?: FileStorageEngine.guessMimeFromName(dstFile.name) ?: "application/octet-stream"
            repository.addFile(
                FileItemEntity(
                    name = dstFile.name,
                    folder = normDst,
                    storage = effDstStorage,
                    mimeType = mime,
                    sizeKb = kb,
                    resourceKey = dstFile.absolutePath,
                    contentText = srcFile?.contentText.orEmpty(),
                    createdAt = System.currentTimeMillis()
                )
            )
        }
        _storageRevision.value++
        val destLabel = if (normDst.isEmpty()) (if (effDstStorage == "MemoryCard") "SD card" else "Phone") else FileStorageEngine.folderDisplayName(normDst)
        showToast("Pasted to $destLabel")
    }

    fun applyTheme(theme: S40ThemePreset, withMatchingWallpaper: Boolean = true) {
        setSetting("theme", theme.id)
        NokiaNativeBridge.themeSetActive(theme.id)
        if (withMatchingWallpaper) {
            val matchedId = NokiaNativeBridge.themeMatchingWallpaper(theme.id)
            setSetting("wallpaper", matchedId)
            setSetting("custom_wallpaper_path", "")
            NokiaNativeBridge.themeSetActiveWallpaper(matchedId)
        }
    }

    fun applyPresetWallpaper(wallpaper: S40Wallpaper) {
        setSetting("wallpaper", wallpaper.id)
        setSetting("custom_wallpaper_path", "")
        NokiaNativeBridge.themeSetActiveWallpaper(wallpaper.id)
        showToast("${wallpaper.displayName} applied")
    }

    fun applyCustomWallpaper(path: String, displayName: String? = null) {
        if (path.isBlank()) {
            showToast("Invalid wallpaper path")
            return
        }
        setSetting("custom_wallpaper_path", path)
        val label = displayName?.takeIf { it.isNotBlank() } ?: "Custom wallpaper"
        showToast("$label applied")
    }

    fun deleteFile(file: FileItemEntity) = viewModelScope.launch {
        if (settings.value.customWallpaperPath.isNotBlank() && settings.value.customWallpaperPath == file.resourceKey) {
            setSetting("custom_wallpaper_path", "")
        }
        if (_mediaState.value.activeMusicFileId == file.id) {
            stopMusic()
        }
        val ctx = getApplication<Application>()
        withContext(Dispatchers.IO) {
            FileStorageEngine.deleteFileOnDisk(ctx, file.resourceKey)
        }
        if (file.id > 0L) {
            repository.deleteFile(file)
        }
        _storageRevision.value++
        showToast("Deleted")
    }

    // Media helpers & Playlists
    fun audioLibraryFiles(): List<FileItemEntity> =
        files.value.filter { FileStorageEngine.isAudioFile(it.name, it.mimeType, it.folder) }

    fun videoLibraryFiles(): List<FileItemEntity> =
        files.value.filter { FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) }

    fun playlistTrackFiles(playlistId: Long): List<FileItemEntity> {
        val byId = files.value.associateBy { it.id }
        return playlistTracks.value
            .filter { it.playlistId == playlistId }
            .sortedWith(compareBy<PlaylistTrackEntity> { it.sortOrder }.thenBy { it.addedAt })
            .mapNotNull { byId[it.fileId] }
    }

    fun activeMusicQueue(): List<FileItemEntity> {
        val plId = _mediaState.value.activePlaylistId
        if (plId != null) {
            val plTracks = playlistTrackFiles(plId)
            if (plTracks.isNotEmpty()) return plTracks
        }
        return sortedMusicFiles()
    }

    fun createPlaylist(
        name: String,
        initialFileId: Long? = null,
        onCreated: ((Long) -> Unit)? = null
    ) = viewModelScope.launch {
        val clean = name.trim().take(40)
        if (clean.isBlank()) {
            showToast("Enter a playlist name")
            return@launch
        }
        val plId = repository.createPlaylist(clean)
        if (initialFileId != null) {
            repository.addTrackToPlaylist(plId, initialFileId, 0)
            showToast("Added to $clean")
        } else {
            showToast("Playlist '$clean' created")
        }
        onCreated?.invoke(plId)
    }

    fun renamePlaylist(playlist: PlaylistEntity, newName: String) = viewModelScope.launch {
        val clean = newName.trim().take(40)
        if (clean.isBlank()) {
            showToast("Enter a playlist name")
            return@launch
        }
        repository.renamePlaylist(playlist, clean)
        showToast("Renamed to '$clean'")
    }

    fun deletePlaylist(playlist: PlaylistEntity) = viewModelScope.launch {
        if (_mediaState.value.activePlaylistId == playlist.id) {
            _mediaState.value = _mediaState.value.copy(activePlaylistId = null)
        }
        repository.deletePlaylist(playlist.id)
        showToast("Playlist deleted")
    }

    fun addFileToPlaylist(playlistId: Long, fileId: Long, playlistName: String = "playlist") = viewModelScope.launch {
        val nextOrder = (playlistTracks.value.filter { it.playlistId == playlistId }.maxOfOrNull { it.sortOrder } ?: -1) + 1
        repository.addTrackToPlaylist(playlistId, fileId, nextOrder)
        showToast("Added to $playlistName")
    }

    fun removeFileFromPlaylist(playlistId: Long, fileId: Long) = viewModelScope.launch {
        repository.removeTrackFromPlaylist(playlistId, fileId)
        showToast("Removed from playlist")
    }

    fun stepVideoTrack(delta: Int, currentFileId: Long) {
        val vids = sortedVideoFiles()
        if (vids.isEmpty()) return
        NokiaNativeBridge.videoSetPlaylist(
            vids.map {
                NokiaNativeBridge.MediaTrack(
                    id = it.id,
                    name = it.name,
                    path = it.resourceKey.removePrefix("file://"),
                    mimeType = it.mimeType,
                    sizeKb = it.sizeKb
                )
            }
        )
        val curIdx = vids.indexOfFirst { it.id == currentFileId }.coerceAtLeast(0)
        val targetIdx = if (vids.size <= 1) {
            curIdx
        } else {
            val stepped = NokiaNativeBridge.videoStep(delta)
            if (stepped in vids.indices && stepped != curIdx) stepped
            else (curIdx + delta + vids.size) % vids.size
        }
        val next = vids[targetIdx]
        if (next.id == currentFileId && vids.size <= 1) return
        NokiaNativeBridge.videoOpen(next.id, next.resourceKey.removePrefix("file://"), next.name, targetIdx)
        _mediaState.value = _mediaState.value.copy(
            videoPlaying = true,
            videoPositionMs = 0,
            videoDurationMs = 0
        )
        replaceTopScreen(S40Screen.VideoPlayer(next.id))
    }

    fun openMediaFile(file: FileItemEntity) {
        if (file.id <= 0L) {
            viewModelScope.launch {
                val insertedId = repository.addFile(file.copy(id = 0L))
                openMediaFile(file.copy(id = insertedId))
            }
            return
        }
        when {
            file.name.endsWith(".jar", true) -> installJarFile(file)
            file.name.endsWith(".jad", true) -> installJadFile(file)
            FileStorageEngine.isVideoFile(file.name, file.mimeType, file.folder) -> {
                if (_mediaState.value.isPlaying || _mediaState.value.fmPlaying) {
                    stopMusic()
                }
                val vids = sortedVideoFiles()
                val vIdx = vids.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
                NokiaNativeBridge.videoSetPlaylist(
                    vids.map {
                        NokiaNativeBridge.MediaTrack(
                            id = it.id,
                            name = it.name,
                            path = it.resourceKey.removePrefix("file://"),
                            mimeType = it.mimeType,
                            sizeKb = it.sizeKb
                        )
                    }
                )
                NokiaNativeBridge.videoOpen(file.id, file.resourceKey.removePrefix("file://"), file.name, vIdx)
                _mediaState.value = _mediaState.value.copy(
                    videoPlaying = true,
                    videoPositionMs = 0,
                    videoDurationMs = 0
                )
                navigateTo(S40Screen.VideoPlayer(file.id))
            }
            FileStorageEngine.isAudioFile(file.name, file.mimeType, file.folder) -> {
                playSpecificAudioFile(file, playlistId = null)
                navigateTo(S40Screen.MusicPlayer)
            }
            else -> navigateTo(S40Screen.FileDetail(file.id))
        }
    }

    fun playAudioFromPlaylist(playlistId: Long, file: FileItemEntity) {
        playSpecificAudioFile(file, playlistId = playlistId)
        navigateTo(S40Screen.MusicPlayer)
    }

    private fun syncAudioPlaylistToOsCore(list: List<FileItemEntity>) {
        NokiaNativeBridge.musicSetPlaylist(
            list.map {
                NokiaNativeBridge.MediaTrack(
                    id = it.id,
                    name = it.name,
                    path = it.resourceKey.removePrefix("file://"),
                    mimeType = it.mimeType,
                    sizeKb = it.sizeKb
                )
            }
        )
    }

    private fun startAudioEntity(
        file: FileItemEntity,
        indexInList: Int,
        queue: List<FileItemEntity> = activeMusicQueue(),
        playlistId: Long? = _mediaState.value.activePlaylistId
    ) {
        syncAudioPlaylistToOsCore(queue)
        if (!FileStorageEngine.isRealFilePath(file.resourceKey)) {
            soundEngine.stopMelody()
            NokiaNativeBridge.musicOpen(file.id, "", file.name, indexInList)
            NokiaNativeBridge.musicSyncState(NokiaNativeBridge.MEDIA_STATE_ERROR, 0L, 0L, "File has no local audio data")
            _mediaState.value = _mediaState.value.copy(
                isPlaying = false,
                musicPaused = false,
                activePlaylistId = playlistId,
                activeMusicFileId = file.id,
                currentTrackName = file.name,
                trackIdx = indexInList.coerceAtLeast(0),
                musicPositionMs = 0,
                musicDurationMs = 0,
                musicError = "File has no local audio data"
            )
            return
        }
        val m = _mediaState.value
        NokiaNativeBridge.musicOpen(file.id, file.resourceKey.removePrefix("file://"), file.name, indexInList)
        _mediaState.value = m.copy(
            isPlaying = false,
            musicPaused = false,
            fmPlaying = false,
            activePlaylistId = playlistId,
            activeMusicFileId = file.id,
            currentTrackName = file.name,
            trackIdx = indexInList.coerceAtLeast(0),
            musicPositionMs = 0,
            musicDurationMs = 0,
            musicError = null
        )
        soundEngine.playMusicFile(
            path = file.resourceKey,
            volumePercent = m.musicVolumePercent,
            silent = settings.value.isSilent,
            onPrepared = { dur ->
                NokiaNativeBridge.musicPlay()
                NokiaNativeBridge.musicSyncState(NokiaNativeBridge.MEDIA_STATE_PLAYING, 0L, dur.toLong())
                _mediaState.value = _mediaState.value.copy(
                    isPlaying = true,
                    musicPaused = false,
                    musicDurationMs = dur,
                    musicPositionMs = 0,
                    musicError = null
                )
            },
            onProgress = { pos, dur ->
                NokiaNativeBridge.musicSyncState(NokiaNativeBridge.MEDIA_STATE_PLAYING, pos.toLong(), dur.toLong())
                _mediaState.value = _mediaState.value.copy(
                    musicPositionMs = pos,
                    musicDurationMs = if (dur > 0) dur else _mediaState.value.musicDurationMs
                )
            },
            onCompleted = {
                handleMusicTrackCompleted()
            },
            onError = { err ->
                NokiaNativeBridge.musicSyncState(NokiaNativeBridge.MEDIA_STATE_ERROR, 0L, 0L, err)
                _mediaState.value = _mediaState.value.copy(
                    isPlaying = false,
                    musicPaused = false,
                    musicPositionMs = 0,
                    musicError = err
                )
                showToast(err, 1800L)
            }
        )
    }

    private fun handleMusicTrackCompleted() {
        val list = activeMusicQueue()
        val m = _mediaState.value
        if (list.isEmpty()) {
            NokiaNativeBridge.musicStop()
            _mediaState.value = m.copy(isPlaying = false, musicPaused = false, musicPositionMs = 0)
            return
        }
        syncAudioPlaylistToOsCore(list)
        val nextIdx = NokiaNativeBridge.musicNextIndexOnComplete(System.nanoTime())
        if (nextIdx in list.indices) {
            startAudioEntity(list[nextIdx], nextIdx, list, m.activePlaylistId)
        } else {
            NokiaNativeBridge.musicStop()
            _mediaState.value = m.copy(isPlaying = false, musicPaused = false, musicPositionMs = 0)
        }
    }

    fun playSpecificAudioFile(file: FileItemEntity, playlistId: Long? = null) {
        val queue = if (playlistId != null) {
            playlistTrackFiles(playlistId).ifEmpty { sortedMusicFiles() }
        } else {
            sortedMusicFiles()
        }
        val idx = queue.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
        startAudioEntity(file, idx, queue, playlistId)
    }

    fun toggleMusicPlay() {
        val m = _mediaState.value
        val list = activeMusicQueue()
        if (m.isPlaying) {
            val pausedPos = soundEngine.pauseMusic() ?: m.musicPositionMs
            NokiaNativeBridge.musicPause()
            NokiaNativeBridge.musicSyncState(NokiaNativeBridge.MEDIA_STATE_PAUSED, pausedPos.toLong(), m.musicDurationMs.toLong())
            _mediaState.value = m.copy(isPlaying = false, musicPaused = true, musicPositionMs = pausedPos)
            return
        }
        if (m.musicPaused && soundEngine.isMusicSessionActive()) {
            val resumed = soundEngine.resumeMusic { pos, dur ->
                NokiaNativeBridge.musicSyncState(NokiaNativeBridge.MEDIA_STATE_PLAYING, pos.toLong(), dur.toLong())
                _mediaState.value = _mediaState.value.copy(
                    musicPositionMs = pos,
                    musicDurationMs = if (dur > 0) dur else _mediaState.value.musicDurationMs
                )
            }
            if (resumed) {
                NokiaNativeBridge.musicPlay()
                _mediaState.value = m.copy(isPlaying = true, musicPaused = false, fmPlaying = false, musicError = null)
                return
            }
        }
        if (list.isEmpty()) {
            _mediaState.value = m.copy(isPlaying = false, musicPaused = false, musicError = null)
            showToast("No audio files found", 1600L)
            return
        }
        val targetIdx = list.indexOfFirst { it.id == m.activeMusicFileId }.takeIf { it >= 0 }
            ?: m.trackIdx.coerceIn(0, list.lastIndex)
        startAudioEntity(list[targetIdx], targetIdx, list, m.activePlaylistId)
    }

    fun stopMusic() {
        radioAutoPlayPending = false
        radioPlayAttemptToken.incrementAndGet()
        soundEngine.stopMelody()
        NokiaNativeBridge.musicStop()
        NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_STOPPED)
        _mediaState.value = _mediaState.value.copy(
            isPlaying = false,
            musicPaused = false,
            fmPlaying = false,
            fmBuffering = false,
            musicPositionMs = 0,
            musicError = null
        )
    }

    fun nextMusicTrack(delta: Int = 1) {
        val list = activeMusicQueue()
        if (list.isEmpty()) {
            showToast("No audio files", 1000L)
            return
        }
        syncAudioPlaylistToOsCore(list)
        val m = _mediaState.value
        val curIdx = list.indexOfFirst { it.id == m.activeMusicFileId }.takeIf { it >= 0 }
            ?: m.trackIdx.coerceIn(0, list.lastIndex)
        val next = NokiaNativeBridge.musicStepTrack(delta).takeIf { it in list.indices }
            ?: ((curIdx + delta + list.size) % list.size)
        if (m.isPlaying || m.musicPaused) {
            startAudioEntity(list[next], next, list, m.activePlaylistId)
        } else {
            _mediaState.value = m.copy(
                trackIdx = next,
                activeMusicFileId = list[next].id,
                currentTrackName = list[next].name,
                musicPositionMs = 0,
                musicDurationMs = 0,
                musicError = null
            )
        }
    }

    fun seekMusicBy(deltaMs: Int) {
        val res = soundEngine.seekMusicBy(deltaMs) ?: return
        NokiaNativeBridge.musicSeekBy(deltaMs.toLong())
        val stateCode = if (_mediaState.value.isPlaying) {
            NokiaNativeBridge.MEDIA_STATE_PLAYING
        } else {
            NokiaNativeBridge.MEDIA_STATE_PAUSED
        }
        NokiaNativeBridge.musicSyncState(stateCode, res.first.toLong(), res.second.toLong())
        _mediaState.value = _mediaState.value.copy(
            musicPositionMs = res.first,
            musicDurationMs = res.second
        )
    }

    fun adjustMusicVolume(deltaPercent: Int) {
        val next = NokiaNativeBridge.musicSetVolume((_mediaState.value.musicVolumePercent + deltaPercent).coerceIn(0, 100))
        _mediaState.value = _mediaState.value.copy(musicVolumePercent = next)
        soundEngine.setMusicVolume(next, silent = settings.value.isSilent)
        showToast("Volume $next%", 600L)
    }

    fun adjustVideoVolume(deltaPercent: Int) {
        val next = NokiaNativeBridge.videoSetVolume((_mediaState.value.videoVolumePercent + deltaPercent).coerceIn(0, 100))
        _mediaState.value = _mediaState.value.copy(
            videoVolumePercent = next,
            videoMuted = if (next > 0) false else _mediaState.value.videoMuted
        )
        showToast("Volume $next%", 600L)
    }

    fun toggleVideoMute() {
        val next = NokiaNativeBridge.videoToggleMute()
        _mediaState.value = _mediaState.value.copy(videoMuted = next)
        showToast(if (next) "Muted" else "Unmuted", 700L)
    }

    fun setVideoLandscape(landscape: Boolean) {
        if (_mediaState.value.videoLandscape == landscape) return
        _mediaState.value = _mediaState.value.copy(videoLandscape = landscape)
    }

    fun toggleVideoLandscape() {
        val next = !_mediaState.value.videoLandscape
        _mediaState.value = _mediaState.value.copy(videoLandscape = next)
    }

    fun updateVideoPlaybackState(playing: Boolean, positionMs: Int, durationMs: Int) {
        val cur = _mediaState.value
        if (cur.videoPlaying == playing && cur.videoPositionMs == positionMs && cur.videoDurationMs == durationMs) return
        val nativeState = if (playing) NokiaNativeBridge.MEDIA_STATE_PLAYING else NokiaNativeBridge.MEDIA_STATE_PAUSED
        NokiaNativeBridge.videoSyncState(nativeState, positionMs.toLong(), durationMs.toLong())
        _mediaState.value = cur.copy(
            videoPlaying = playing,
            videoPositionMs = positionMs,
            videoDurationMs = durationMs
        )
    }

    fun repeatModeLabel(mode: Int = _mediaState.value.repeatMode): String = when (mode) {
        1 -> "All"
        2 -> "One"
        else -> "Off"
    }

    fun cycleRepeatMode() {
        val nextMode = NokiaNativeBridge.musicCycleRepeatMode()
        _mediaState.value = _mediaState.value.copy(
            repeatMode = nextMode,
            repeatOn = nextMode != 0
        )
    }

    fun toggleRepeat() {
        cycleRepeatMode()
    }

    fun toggleShuffle() {
        val next = NokiaNativeBridge.musicToggleShuffle()
        _mediaState.value = _mediaState.value.copy(shuffleOn = next)
    }
    fun setEqualizer(preset: String) {
        _mediaState.value = _mediaState.value.copy(equalizerPreset = preset)
        showToast("EQ: $preset")
    }
    fun toggleStereoWidening() {
        val next = !_mediaState.value.stereoWidening
        _mediaState.value = _mediaState.value.copy(stereoWidening = next)
        showToast("Stereo widening ${if (next) "ON" else "OFF"}")
    }
    private var radioAutoPlayPending: Boolean = false
    private val radioPlayAttemptToken = java.util.concurrent.atomic.AtomicLong(0L)
    private var radioSeekJob: Job? = null

    fun currentRadioStation(): NokiaNativeBridge.RadioStation? {
        val m = _mediaState.value
        return m.radioStations.getOrNull(m.radioStationIndex)
    }

    fun ensureRadioStationsLoaded() {
        val m = _mediaState.value
        if (m.radioPresets.isEmpty()) {
            val saved = com.example.engine.RadioDirectoryClient.loadPresets(getApplication())
            if (saved.isNotEmpty()) {
                _mediaState.value = _mediaState.value.copy(radioPresets = saved)
            }
        }
        if (!m.radioOfflineMode && m.radioStations.isEmpty() && !m.radioLoadingStations) {
            loadLiveRadioStations(countryCode = m.radioRegion, query = "")
        }
    }

    fun setRadioCountrySearch(query: String) {
        _radioCountrySearch.value = query
        val matches = com.example.engine.RadioDirectoryClient.filterCountries(query)
        val idx = if (matches.isNotEmpty()) 1 else 0
        _selectedIndex.value = idx
        NokiaNativeBridge.uiSetSelectedIndex(idx)
    }

    fun selectRadioRegion(code: String, name: String) {
        val norm = code.trim().uppercase(Locale.US)
        _radioCountrySearch.value = ""
        val cur = _mediaState.value
        if (cur.fmPlaying || cur.fmBuffering) {
            radioAutoPlayPending = false
            radioPlayAttemptToken.incrementAndGet()
            soundEngine.stopMelody()
            NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_STOPPED)
        }
        _mediaState.value = _mediaState.value.copy(
            radioRegion = norm,
            fmPlaying = false,
            fmBuffering = false,
            radioError = null
        )
        navigateBack()
        if (!_mediaState.value.radioOfflineMode) {
            loadLiveRadioStations(countryCode = norm, query = "")
        }
        showToast("Country: ${name.take(22)}", 1000L)
    }

    fun refreshRadioHwStatus() {
        val cap = com.example.engine.HardwareFmTuner.probe(getApplication())
        val headset = soundEngine.hasHeadsetConnected()
        _mediaState.value = _mediaState.value.copy(
            radioHwSupported = cap.available,
            radioHwDriverName = cap.driverLabel,
            radioHwFreqKhz = NokiaNativeBridge.radioHwFreqKhz(),
            radioHwSignal = NokiaNativeBridge.radioHwSignal(),
            radioHeadsetPlugged = headset
        )
    }

    fun setRadioMode(offlineHw: Boolean) {
        radioSeekJob?.cancel()
        radioSeekJob = null
        radioAutoPlayPending = false
        radioPlayAttemptToken.incrementAndGet()
        soundEngine.stopMelody()
        if (!offlineHw) {
            com.example.engine.HardwareFmTuner.close()
        }
        NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_STOPPED)
        NokiaNativeBridge.radioSetTunerMode(
            if (offlineHw) NokiaNativeBridge.RADIO_MODE_OFFLINE_HW else NokiaNativeBridge.RADIO_MODE_ONLINE
        )
        val cap = com.example.engine.HardwareFmTuner.probe(getApplication())
        val headset = soundEngine.hasHeadsetConnected()
        _mediaState.value = _mediaState.value.copy(
            radioOfflineMode = offlineHw,
            fmPlaying = false,
            fmBuffering = false,
            radioHwPlaying = false,
            radioHwSeeking = false,
            radioHwSeekDir = 0,
            radioHwSeekProgress = -1,
            radioError = null,
            radioHwSupported = cap.available,
            radioHwDriverName = cap.driverLabel,
            radioHwFreqKhz = NokiaNativeBridge.radioHwFreqKhz(),
            radioHwSignal = NokiaNativeBridge.radioHwSignal(),
            radioHeadsetPlugged = headset
        )
        if (!offlineHw) {
            ensureRadioStationsLoaded()
            showToast("Online Radio", 1000L)
        } else {
            showToast("Offline FM: ${cap.driverLabel}", 1200L)
        }
    }

    fun toggleRadioMode() {
        setRadioMode(!_mediaState.value.radioOfflineMode)
    }

    fun seekHwRadio(upward: Boolean) {
        radioSeekJob?.cancel()
        val startKhz = _mediaState.value.radioHwFreqKhz.coerceIn(87500, 108000)
        val startPct = (4 + ((startKhz - 87500) * 92) / (108000 - 87500)).coerceIn(4, 96)
        val dir = if (upward) 1 else -1
        _mediaState.value = _mediaState.value.copy(
            radioHwSeeking = true,
            radioHwSeekDir = dir,
            radioHwSeekProgress = startPct,
            radioError = null
        )
        radioSeekJob = viewModelScope.launch {
            var animPct = startPct
            val animJob = launch {
                while (true) {
                    delay(120L)
                    animPct += dir * 9
                    if (animPct > 96) animPct = 4
                    if (animPct < 4) animPct = 96
                    _mediaState.value = _mediaState.value.copy(
                        radioHwSeeking = true,
                        radioHwSeekDir = dir,
                        radioHwSeekProgress = animPct
                    )
                }
            }
            try {
                val cap = withContext(Dispatchers.IO) {
                    com.example.engine.HardwareFmTuner.probe(getApplication())
                }
                val headset = soundEngine.hasHeadsetConnected()
                if (!cap.available) {
                    delay(320L)
                    animJob.cancel()
                    _mediaState.value = _mediaState.value.copy(
                        radioHwSupported = false,
                        radioHwDriverName = cap.driverLabel,
                        radioHeadsetPlugged = headset,
                        radioHwSeeking = false,
                        radioHwSeekDir = 0,
                        radioHwSeekProgress = -1,
                        radioError = "No FM hardware chip"
                    )
                    showToast("No FM hardware chip", 1400L)
                    return@launch
                }
                val newFreq = withContext(Dispatchers.IO) {
                    com.example.engine.HardwareFmTuner.seek(upward)
                }
                val sig = withContext(Dispatchers.IO) {
                    NokiaNativeBridge.radioHwSignal()
                }
                animJob.cancel()
                _mediaState.value = _mediaState.value.copy(
                    radioHwSupported = true,
                    radioHwDriverName = cap.driverLabel,
                    radioHeadsetPlugged = headset,
                    radioHwFreqKhz = newFreq,
                    radioHwSignal = sig,
                    radioHwSeeking = false,
                    radioHwSeekDir = 0,
                    radioHwSeekProgress = -1,
                    radioError = null
                )
                showToast(NokiaNativeBridge.radioFormatFreqMhz(newFreq), 900L)
            } finally {
                animJob.cancel()
                radioSeekJob = null
            }
        }
    }

    fun refreshRadioStations() {
        if (_mediaState.value.radioOfflineMode) {
            refreshRadioHwStatus()
            showToast(_mediaState.value.radioHwDriverName.ifBlank { "No FM chip" }, 1000L)
        } else {
            loadLiveRadioStations(countryCode = _mediaState.value.radioRegion, query = "")
        }
    }

    fun loadLiveRadioStations(countryCode: String = "IN", query: String = "") {
        if (_mediaState.value.radioLoadingStations) return
        _mediaState.value = _mediaState.value.copy(
            radioLoadingStations = true,
            radioRegion = countryCode,
            radioError = null
        )
        viewModelScope.launch {
            val result = com.example.engine.RadioDirectoryClient.fetchLiveStations(
                countryCode = countryCode,
                query = query,
                limit = 25
            )
            if (result.stations.isNotEmpty()) {
                NokiaNativeBridge.radioSetStations(result.stations)
                val syncedIdx = NokiaNativeBridge.radioCurrentIndex().coerceIn(0, result.stations.lastIndex)
                val shouldAutoPlay = radioAutoPlayPending
                radioAutoPlayPending = false
                _mediaState.value = _mediaState.value.copy(
                    radioStations = result.stations,
                    radioStationIndex = syncedIdx,
                    radioLoadingStations = false,
                    fmBuffering = if (shouldAutoPlay) true else _mediaState.value.fmBuffering,
                    radioError = null
                )
                if (shouldAutoPlay) {
                    startCurrentRadioStation()
                }
            } else {
                radioAutoPlayPending = false
                val msg = result.error ?: "No live stations found"
                NokiaNativeBridge.radioSetLastError(msg)
                _mediaState.value = _mediaState.value.copy(
                    radioLoadingStations = false,
                    fmPlaying = false,
                    fmBuffering = false,
                    radioError = msg
                )
                showToast(msg, 1800L)
            }
        }
    }

    fun startCurrentRadioStation(autoFallbackRemaining: Int = 3) {
        val station = currentRadioStation()
        if (station == null) {
            radioAutoPlayPending = true
            _mediaState.value = _mediaState.value.copy(
                fmPlaying = false,
                fmBuffering = true,
                radioError = null
            )
            showToast("Loading live stations...", 1200L)
            ensureRadioStationsLoaded()
            return
        }
        if (!NokiaNativeBridge.radioIsValidStreamUrl(station.streamUrl, requireHttps = true)) {
            val msg = "Blocked non-HTTPS radio stream"
            NokiaNativeBridge.radioSetLastError(msg)
            _mediaState.value = _mediaState.value.copy(fmPlaying = false, fmBuffering = false, radioError = msg)
            showToast(msg)
            return
        }
        radioAutoPlayPending = false
        val attemptToken = radioPlayAttemptToken.incrementAndGet()
        val silent = settings.value.isSilent
        val volPct = _mediaState.value.musicVolumePercent.coerceIn(0, 100)
        NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_BUFFERING)
        _mediaState.value = _mediaState.value.copy(
            fmPlaying = true,
            fmBuffering = true,
            isPlaying = false,
            musicPaused = false,
            musicPositionMs = 0,
            radioError = null
        )
        soundEngine.playRadioStream(
            streamUrl = station.streamUrl,
            volumePercent = volPct,
            silent = silent,
            onBuffering = {
                if (radioPlayAttemptToken.get() != attemptToken) return@playRadioStream
                NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_BUFFERING)
                _mediaState.value = _mediaState.value.copy(fmPlaying = true, fmBuffering = true, radioError = null)
            },
            onPlaying = {
                if (radioPlayAttemptToken.get() != attemptToken) return@playRadioStream
                NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_PLAYING)
                _mediaState.value = _mediaState.value.copy(fmPlaying = true, fmBuffering = false, radioError = null)
            },
            onError = { reason ->
                viewModelScope.launch {
                    if (radioPlayAttemptToken.get() != attemptToken) return@launch
                    val curState = _mediaState.value
                    if (autoFallbackRemaining > 0 && curState.radioStations.size > 1) {
                        val nextIdx = NokiaNativeBridge.radioStepStation(+1).coerceIn(0, curState.radioStations.lastIndex)
                        if (nextIdx != curState.radioStationIndex) {
                            val nextStation = curState.radioStations[nextIdx]
                            _mediaState.value = curState.copy(
                                radioStationIndex = nextIdx,
                                fmPlaying = true,
                                fmBuffering = true,
                                radioError = null
                            )
                            showToast("Tuning ${nextStation.name}...", 1000L)
                            startCurrentRadioStation(autoFallbackRemaining - 1)
                            return@launch
                        }
                    }
                    NokiaNativeBridge.radioSetLastError(reason)
                    _mediaState.value = _mediaState.value.copy(
                        fmPlaying = false,
                        fmBuffering = false,
                        radioError = reason
                    )
                    showToast(reason, 2000L)
                }
            }
        )
    }

    fun selectRadioStationAt(index: Int, autoPlay: Boolean = true) {
        val m = _mediaState.value
        if (m.radioStations.isEmpty()) {
            radioAutoPlayPending = autoPlay
            ensureRadioStationsLoaded()
            return
        }
        val target = NokiaNativeBridge.radioSelectStation(index).coerceIn(0, m.radioStations.lastIndex)
        _mediaState.value = m.copy(radioStationIndex = target, radioError = null)
        if (autoPlay || m.fmPlaying || m.fmBuffering) {
            startCurrentRadioStation()
        } else {
            showToast(m.radioStations[target].name, 900L)
        }
    }

    fun toggleFmRadio() {
        val m = _mediaState.value
        if (m.radioOfflineMode) {
            if (m.radioHwPlaying) {
                radioSeekJob?.cancel()
                radioSeekJob = null
                com.example.engine.HardwareFmTuner.close()
                NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_STOPPED)
                _mediaState.value = m.copy(
                    radioHwPlaying = false,
                    fmPlaying = false,
                    fmBuffering = false,
                    radioHwSeeking = false,
                    radioHwSeekDir = 0,
                    radioHwSeekProgress = -1,
                    radioError = null
                )
                return
            }
            val cap = com.example.engine.HardwareFmTuner.probe(getApplication())
            val headset = soundEngine.hasHeadsetConnected()
            if (!cap.available) {
                _mediaState.value = m.copy(
                    radioHwSupported = false,
                    radioHwDriverName = cap.driverLabel,
                    radioHeadsetPlugged = headset,
                    radioHwPlaying = false,
                    fmPlaying = false,
                    radioError = "No FM hardware chip"
                )
                showToast("No FM hardware chip", 1500L)
                return
            }
            if (!headset) {
                _mediaState.value = m.copy(
                    radioHwSupported = true,
                    radioHwDriverName = cap.driverLabel,
                    radioHeadsetPlugged = false,
                    radioHwPlaying = false,
                    fmPlaying = false,
                    radioError = "Plug wired headset antenna"
                )
                showToast("Plug wired headset antenna", 1500L)
                return
            }
            val opened = com.example.engine.HardwareFmTuner.openAndTune(getApplication(), m.radioHwFreqKhz)
            if (opened) {
                NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_PLAYING)
                _mediaState.value = m.copy(
                    radioHwSupported = true,
                    radioHwDriverName = cap.driverLabel,
                    radioHeadsetPlugged = true,
                    radioHwPlaying = true,
                    fmPlaying = true,
                    fmBuffering = false,
                    radioHwSignal = NokiaNativeBridge.radioHwSignal().coerceAtLeast(3),
                    radioError = null
                )
            } else {
                NokiaNativeBridge.radioSetLastError("HW FM init failed")
                _mediaState.value = m.copy(
                    radioHwSupported = cap.available,
                    radioHwDriverName = cap.driverLabel,
                    radioHeadsetPlugged = headset,
                    radioHwPlaying = false,
                    fmPlaying = false,
                    radioError = "HW FM init failed"
                )
                showToast("HW FM init failed", 1500L)
            }
            return
        }
        if (m.fmPlaying || m.fmBuffering || radioAutoPlayPending) {
            radioAutoPlayPending = false
            radioPlayAttemptToken.incrementAndGet()
            soundEngine.stopMelody()
            NokiaNativeBridge.radioSetPlayState(NokiaNativeBridge.RADIO_STATE_STOPPED)
            _mediaState.value = m.copy(fmPlaying = false, fmBuffering = false, radioError = null)
        } else {
            startCurrentRadioStation()
        }
    }

    fun stepRadioStation(delta: Int) {
        val m = _mediaState.value
        if (m.radioOfflineMode) {
            val nextFreq = NokiaNativeBridge.radioStepHwFreq(delta)
            if (m.radioHwPlaying) {
                com.example.engine.HardwareFmTuner.tuneFrequency(nextFreq)
            }
            _mediaState.value = m.copy(
                radioHwFreqKhz = nextFreq,
                radioHwSignal = NokiaNativeBridge.radioHwSignal(),
                radioError = null
            )
            showToast(NokiaNativeBridge.radioFormatFreqMhz(nextFreq), 700L)
            return
        }
        if (m.radioStations.isEmpty()) {
            ensureRadioStationsLoaded()
            return
        }
        val next = NokiaNativeBridge.radioStepStation(delta).coerceIn(0, m.radioStations.lastIndex)
        _mediaState.value = m.copy(radioStationIndex = next, radioError = null)
        if (m.fmPlaying || m.fmBuffering) {
            startCurrentRadioStation(autoFallbackRemaining = 1)
        } else {
            showToast(m.radioStations[next].name, 900L)
        }
    }

    fun toggleRadioPreset() {
        val m = _mediaState.value
        val cur = currentRadioStation() ?: run {
            showToast("No station selected")
            return
        }
        val exists = m.radioPresets.any { it.streamUrl.equals(cur.streamUrl, ignoreCase = true) }
        val updated = if (exists) {
            m.radioPresets.filterNot { it.streamUrl.equals(cur.streamUrl, ignoreCase = true) }
        } else {
            (m.radioPresets + cur).take(12)
        }
        com.example.engine.RadioDirectoryClient.savePresets(getApplication(), updated)
        _mediaState.value = m.copy(radioPresets = updated)
        showToast(if (exists) "Preset removed" else "Saved ${cur.name}")
    }

    fun selectRadioPreset(index: Int, autoPlay: Boolean = false) {
        val m = _mediaState.value
        if (m.radioOfflineMode) {
            val hwPresets = intArrayOf(91100, 93500, 95000, 98300, 104000)
            val targetFreq = hwPresets.getOrElse(index) { return }
            val snapped = NokiaNativeBridge.radioSetHwFreqKhz(targetFreq)
            if (m.radioHwPlaying) com.example.engine.HardwareFmTuner.tuneFrequency(snapped)
            _mediaState.value = m.copy(radioHwFreqKhz = snapped, radioError = null)
            showToast(NokiaNativeBridge.radioFormatFreqMhz(snapped), 800L)
            return
        }
        val preset = m.radioPresets.getOrNull(index) ?: run {
            showToast("No station saved on key ${index + 1}", 900L)
            return
        }
        val existingIdx = m.radioStations.indexOfFirst { it.streamUrl.equals(preset.streamUrl, ignoreCase = true) }
        val updatedList = if (existingIdx >= 0) m.radioStations else listOf(preset) + m.radioStations
        val targetIdx = if (existingIdx >= 0) existingIdx else 0
        NokiaNativeBridge.radioSetStations(updatedList)
        NokiaNativeBridge.radioSelectStation(targetIdx)
        _mediaState.value = m.copy(
            radioStations = updatedList,
            radioStationIndex = targetIdx,
            radioError = null
        )
        if (autoPlay || m.fmPlaying || m.fmBuffering) {
            startCurrentRadioStation()
        } else {
            showToast("Preset ${index + 1}: ${preset.name}", 900L)
        }
    }

    fun toggleFmLoudspeaker() {
        val next = !_mediaState.value.fmLoudspeaker
        NokiaNativeBridge.radioSetLoudspeaker(next)
        _mediaState.value = _mediaState.value.copy(fmLoudspeaker = next)
        val headsetAttached = soundEngine.hasHeadsetConnected()
        val msg = when {
            next -> "Loudspeaker on"
            headsetAttached -> "Headset audio"
            else -> "Headset mode (no headset plugged)"
        }
        showToast(msg)
    }
    fun toggleFlashlight() {
        val enabled = NokiaNativeBridge.toggleTorch()
        applyTorchHardware(enabled, silent = false)
    }
    fun handleStandbyKeyInOsCore(key: S40Key, isLongPress: Boolean): Boolean {
        val handled = NokiaNativeBridge.handleStandbyKey(key, isLongPress)
        if (handled) {
            val enabled = NokiaNativeBridge.isTorchOn()
            applyTorchHardware(enabled, silent = false)
        }
        return handled
    }
    fun setFlashlight(enabled: Boolean, silent: Boolean = false) {
        NokiaNativeBridge.setTorch(enabled)
        applyTorchHardware(enabled, silent)
    }
    private fun applyTorchHardware(enabled: Boolean, silent: Boolean) {
        _torchEnabled.value = enabled
        val ctx = getApplication<Application>()
        runCatching {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return@runCatching
            val ids = cm.cameraIdList
            val targetId = ids.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (targetId != null) {
                cm.setTorchMode(targetId, enabled)
            }
        }
        if (!silent) {
            showToast(if (enabled) "Flashlight ON" else "Flashlight OFF", 1100L)
        }
    }
    private fun syncCameraFromNativeOs(): NokiaNativeBridge.NokiaCameraOsState {
        val os = NokiaNativeBridge.cameraState()
        _mediaState.value = _mediaState.value.copy(
            cameraFrontLens = os.frontLens,
            cameraZoom = os.zoomRatio,
            cameraFilter = os.filterName,
            cameraQuality = os.qualityName,
            cameraSize = os.sizeName,
            cameraWhiteBalance = os.whiteBalanceName,
            cameraTimerSec = os.timerSec,
            cameraNightMode = os.nightMode,
            cameraSounds = os.soundsEnabled,
            cameraFlash = os.flashEnabled,
            videoRecording = os.recording
        )
        return os
    }

    fun openCameraSession(isVideo: Boolean, frontLens: Boolean = _mediaState.value.cameraFrontLens) {
        NokiaNativeBridge.cameraSetGrid(settings.value.cameraGridEnabled)
        NokiaNativeBridge.cameraSetFlash(_torchEnabled.value)
        NokiaNativeBridge.cameraOpen(frontLens = frontLens, isVideo = isVideo)
        syncCameraFromNativeOs()
    }

    fun closeCameraSession() {
        cameraTimerJob?.cancel()
        NokiaNativeBridge.cameraClose()
        _mediaState.value = _mediaState.value.copy(
            cameraCountdown = 0,
            videoRecording = false
        )
    }

    fun toggleCameraLens() {
        if (_mediaState.value.videoRecording) {
            showToast("Stop recording first", 900L)
            return
        }
        val next = !_mediaState.value.cameraFrontLens
        if (NokiaNativeBridge.cameraSwitchLens(next)) {
            syncCameraFromNativeOs()
            showToast(if (next) "Camera: Front" else "Camera: Back", 900L)
        }
    }

    fun handleCameraKey(key: S40Key) {
        when (NokiaNativeBridge.cameraHandleKey(key)) {
            NokiaNativeBridge.CameraKeyAction.ZOOM_CHANGED -> {
                syncCameraFromNativeOs()
            }
            NokiaNativeBridge.CameraKeyAction.LENS_SWITCHED -> {
                val st = syncCameraFromNativeOs()
                showToast(if (st.frontLens) "Camera: Front" else "Camera: Back", 900L)
            }
            NokiaNativeBridge.CameraKeyAction.NIGHT_MODE_TOGGLED -> {
                val st = syncCameraFromNativeOs()
                showToast(if (st.nightMode) "Night mode: On" else "Night mode: Off", 900L)
            }
            NokiaNativeBridge.CameraKeyAction.FILTER_CHANGED -> {
                val st = syncCameraFromNativeOs()
                showToast("Effect: ${st.filterName}", 900L)
            }
            NokiaNativeBridge.CameraKeyAction.GRID_TOGGLED -> {
                val st = syncCameraFromNativeOs()
                setSetting("camera_grid_enabled", st.gridEnabled.toString())
                showToast(if (st.gridEnabled) "Camera grid: On" else "Camera grid: Off", 900L)
            }
            NokiaNativeBridge.CameraKeyAction.TRIGGER_SHUTTER,
            NokiaNativeBridge.CameraKeyAction.TRIGGER_VIDEO_TOGGLE -> {
                activeScreenPrimaryAction?.invoke(false)
            }
            NokiaNativeBridge.CameraKeyAction.NONE -> Unit
        }
    }

    fun adjustCameraZoom(delta: Float) {
        NokiaNativeBridge.cameraAdjustZoom(delta)
        syncCameraFromNativeOs()
    }

    fun cycleCameraQuality() {
        NokiaNativeBridge.cameraCycleQuality()
        syncCameraFromNativeOs()
    }

    fun cycleCameraSize() {
        NokiaNativeBridge.cameraCycleSize()
        syncCameraFromNativeOs()
    }

    fun cycleCameraFilter() {
        NokiaNativeBridge.cameraCycleFilter()
        syncCameraFromNativeOs()
    }

    fun cycleCameraTimer() {
        NokiaNativeBridge.cameraCycleTimer()
        syncCameraFromNativeOs()
    }

    fun cycleCameraWhiteBalance() {
        NokiaNativeBridge.cameraCycleWhiteBalance()
        syncCameraFromNativeOs()
    }

    fun toggleCameraNightMode() {
        NokiaNativeBridge.cameraToggleNightMode()
        syncCameraFromNativeOs()
    }

    fun toggleCameraSounds() {
        NokiaNativeBridge.cameraToggleSounds()
        syncCameraFromNativeOs()
    }

    fun toggleCameraGrid() {
        val next = !settings.value.cameraGridEnabled
        NokiaNativeBridge.cameraSetGrid(next)
        setSetting("camera_grid_enabled", next.toString())
        showToast(if (next) "Camera grid: On" else "Camera grid: Off")
    }

    fun triggerCameraShutterWithOptionalTimer(onShoot: () -> Unit) {
        val sec = _mediaState.value.cameraTimerSec
        if (sec <= 0) {
            notifyCameraShutterFeedback()
            onShoot()
            return
        }
        if (_mediaState.value.cameraCountdown > 0) return
        cameraTimerJob?.cancel()
        cameraTimerJob = viewModelScope.launch {
            for (i in sec downTo 1) {
                _mediaState.value = _mediaState.value.copy(cameraCountdown = i)
                if (_mediaState.value.cameraSounds) {
                    soundEngine.playGameBeep(880.0, 55, settings.value.isSilent)
                }
                delay(1000L)
            }
            _mediaState.value = _mediaState.value.copy(cameraCountdown = 0)
            notifyCameraShutterFeedback()
            onShoot()
        }
    }

    fun notifyCameraShutterFeedback() {
        val m = _mediaState.value
        if (m.cameraSounds) {
            soundEngine.playGameBeep(1350.0, 50, settings.value.isSilent)
        }
        _mediaState.value = m.copy(cameraFlashTick = m.cameraFlashTick + 1)
    }

    fun setCameraRecordingState(recording: Boolean, outPath: String = "nokia_vid.mp4") {
        if (recording) {
            NokiaNativeBridge.cameraStartRecording(outPath)
        } else {
            NokiaNativeBridge.cameraStopRecording()
        }
        val cur = _mediaState.value
        if (cur.videoRecording != recording) {
            _mediaState.value = cur.copy(
                videoRecording = recording,
                videoSeconds = if (recording) 0 else cur.videoSeconds
            )
        }
    }

    fun triggerCameraCapture() {
        val sec = _mediaState.value.cameraTimerSec
        if (sec <= 0) {
            capturePhoto()
            return
        }
        if (_mediaState.value.cameraCountdown > 0) return
        cameraTimerJob?.cancel()
        cameraTimerJob = viewModelScope.launch {
            for (i in sec downTo 1) {
                _mediaState.value = _mediaState.value.copy(cameraCountdown = i)
                if (_mediaState.value.cameraSounds) {
                    soundEngine.playGameBeep(880.0, 55, settings.value.isSilent)
                }
                delay(1000L)
            }
            _mediaState.value = _mediaState.value.copy(cameraCountdown = 0)
            capturePhoto()
        }
    }

    fun capturePhoto() {
        val m = _mediaState.value
        val ctx = getApplication<Application>()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        if (m.cameraSounds) {
            soundEngine.playGameBeep(1350.0, 50, settings.value.isSilent)
        }
        _mediaState.value = m.copy(cameraFlashTick = m.cameraFlashTick + 1)
        val dims = when {
            m.cameraSize.contains("320") -> 320 to 240
            m.cameraSize.contains("160") -> 160 to 120
            else -> 640 to 480
        }
        val meta = "${m.cameraSize} • ${m.cameraQuality} • ${m.cameraFilter} • ${String.format(Locale.US, "%.1f×", m.cameraZoom)}"
        viewModelScope.launch {
            val savedFile = withContext(Dispatchers.IO) {
                FileStorageEngine.saveCameraFrame(ctx, "Photo_$stamp.jpg", m.cameraFilter, dims.first, dims.second)
            }
            val kb = ((savedFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
            repository.addFile(
                FileItemEntity(
                    name = savedFile.name,
                    folder = "Images",
                    storage = "Phone",
                    mimeType = "image/jpeg",
                    sizeKb = kb,
                    resourceKey = savedFile.absolutePath,
                    contentText = meta
                )
            )
            showToast("Saved")
        }
    }

    fun registerCapturedMediaFile(
        file: java.io.File,
        folder: String,
        mimeType: String,
        contentText: String
    ) {
        if (!file.exists() || file.length() <= 0L) {
            showToast("Capture cancelled")
            return
        }
        if (folder == "Images") {
            NokiaNativeBridge.cameraCapturePhoto(file.absolutePath)
        } else if (folder == "Videos") {
            NokiaNativeBridge.cameraStopRecording()
        }
        val kb = ((file.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
        viewModelScope.launch {
            repository.addFile(
                FileItemEntity(
                    name = file.name,
                    folder = folder,
                    storage = "Phone",
                    mimeType = mimeType,
                    sizeKb = kb,
                    resourceKey = file.absolutePath,
                    contentText = contentText
                )
            )
            _storageRevision.value += 1
            showToast("Saved ${file.name}")
        }
    }

    // Photo viewer zoom / pan / rotate
    fun resetViewer() {
        _mediaState.value = _mediaState.value.copy(
            viewerZoom = 1.0f,
            viewerRotation = 0f,
            viewerPanX = 0f,
            viewerPanY = 0f
        )
    }

    fun zoomViewerStep(zoomIn: Boolean) {
        val steps = listOf(1.0f, 1.5f, 2.0f, 3.0f, 4.0f)
        val cur = _mediaState.value.viewerZoom
        val idx = steps.indexOfFirst { it >= cur - 0.01f }.coerceAtLeast(0)
        val nextIdx = (if (zoomIn) idx + 1 else idx - 1).coerceIn(0, steps.lastIndex)
        val next = steps[nextIdx]
        val nextMaxPan = (next - 1.0f) * 320f
        _mediaState.value = _mediaState.value.copy(
            viewerZoom = next,
            viewerPanX = if (next == 1.0f) 0f else _mediaState.value.viewerPanX.coerceIn(-nextMaxPan, nextMaxPan),
            viewerPanY = if (next == 1.0f) 0f else _mediaState.value.viewerPanY.coerceIn(-nextMaxPan, nextMaxPan)
        )
    }

    fun cycleViewerZoom() {
        val cur = _mediaState.value.viewerZoom
        if (cur >= 3.9f) resetViewer() else zoomViewerStep(true)
    }

    fun panViewer(dx: Float, dy: Float) {
        val maxPan = (_mediaState.value.viewerZoom - 1.0f) * 320f
        _mediaState.value = _mediaState.value.copy(
            viewerPanX = (_mediaState.value.viewerPanX + dx).coerceIn(-maxPan, maxPan),
            viewerPanY = (_mediaState.value.viewerPanY + dy).coerceIn(-maxPan, maxPan)
        )
    }

    fun rotateViewer() {
        val next = (_mediaState.value.viewerRotation + 90f) % 360f
        _mediaState.value = _mediaState.value.copy(viewerRotation = next)
    }

    // Gallery Slideshow
    fun openSlideshow(startFileId: Long? = null, imageFiles: List<FileItemEntity>): Boolean {
        if (imageFiles.isEmpty()) {
            showToast("No photos for slideshow", 1000L)
            return false
        }
        val initialIdx = if (startFileId != null) {
            imageFiles.indexOfFirst { it.id == startFileId }.coerceAtLeast(0)
        } else 0
        _slideshowState.value = _slideshowState.value.copy(
            isPlaying = true,
            currentIndex = initialIdx
        )
        navigateTo(S40Screen.Slideshow(startFileId))
        return true
    }

    fun toggleSlideshowPlay() {
        val next = !_slideshowState.value.isPlaying
        _slideshowState.value = _slideshowState.value.copy(isPlaying = next)
        showToast(if (next) "Playing" else "Paused", 700L)
    }

    fun stepSlideshow(delta: Int, totalCount: Int) {
        if (totalCount <= 0) return
        val cur = _slideshowState.value.currentIndex.coerceIn(0, totalCount - 1)
        val next = ((cur + delta) % totalCount + totalCount) % totalCount
        _slideshowState.value = _slideshowState.value.copy(currentIndex = next)
    }

    fun jumpSlideshowTo(index: Int, totalCount: Int) {
        if (totalCount <= 0) return
        _slideshowState.value = _slideshowState.value.copy(currentIndex = index.coerceIn(0, totalCount - 1))
    }

    fun cycleSlideshowSpeed() {
        val speeds = listOf(2, 3, 5)
        val cur = _slideshowState.value.intervalSec
        val next = speeds[(speeds.indexOf(cur).coerceAtLeast(0) + 1) % speeds.size]
        _slideshowState.value = _slideshowState.value.copy(intervalSec = next)
        showToast("Speed: ${next}s", 700L)
    }

    fun toggleSlideshowShuffle() {
        val next = !_slideshowState.value.shuffle
        _slideshowState.value = _slideshowState.value.copy(shuffle = next)
        showToast(if (next) "Shuffle On" else "Shuffle Off", 700L)
    }

    // Nokia Series 40 Image Editor
    fun openImageEditor(file: FileItemEntity) {
        _imageEditState.value = ImageEditState(fileId = file.id)
        navigateTo(S40Screen.ImageEditor(file.id))
    }

    fun selectEditTool(index: Int) {
        val safe = index.coerceIn(0, EditorTool.entries.lastIndex)
        _imageEditState.value = _imageEditState.value.copy(activeToolIndex = safe)
    }

    fun moveEditTool(delta: Int) {
        val size = EditorTool.entries.size
        val cur = _imageEditState.value.activeToolIndex
        val next = ((cur + delta) % size + size) % size
        _imageEditState.value = _imageEditState.value.copy(activeToolIndex = next)
    }

    fun rotateEditImage() {
        _imageEditState.value = NokiaImageEditor.rotateRight(_imageEditState.value)
        showToast("Rotated ${_imageEditState.value.rotationDeg}°", 700L)
    }

    fun rotateEditImageLeft() {
        _imageEditState.value = NokiaImageEditor.rotateLeft(_imageEditState.value)
        showToast("Rotated ${_imageEditState.value.rotationDeg}°", 700L)
    }

    fun rotateEditImage180() {
        _imageEditState.value = NokiaImageEditor.rotate180(_imageEditState.value)
        showToast("Rotated ${_imageEditState.value.rotationDeg}°", 700L)
    }

    fun rotateEditImageBy(deltaDeg: Int) {
        _imageEditState.value = NokiaImageEditor.rotateBy(_imageEditState.value, deltaDeg)
        showToast("Angle ${_imageEditState.value.rotationDeg}°", 700L)
    }

    fun resetEditRotation() {
        _imageEditState.value = NokiaImageEditor.resetRotation(_imageEditState.value)
        showToast("Rotation reset", 700L)
    }

    fun flipEditImageH() {
        _imageEditState.value = NokiaImageEditor.toggleFlipH(_imageEditState.value)
        showToast(if (_imageEditState.value.flipH) "Flipped horizontal" else "Flip H cleared", 700L)
    }

    fun flipEditImageV() {
        _imageEditState.value = NokiaImageEditor.toggleFlipV(_imageEditState.value)
        showToast(if (_imageEditState.value.flipV) "Flipped vertical" else "Flip V cleared", 700L)
    }

    fun cycleEditFilter() {
        _imageEditState.value = NokiaImageEditor.cycleFilter(_imageEditState.value)
        showToast("Filter: ${_imageEditState.value.filter.label}", 700L)
    }

    fun cycleEditBrightness() {
        _imageEditState.value = NokiaImageEditor.cycleBrightness(_imageEditState.value)
        val b = _imageEditState.value.brightness
        val lbl = if (b > 0) "+$b" else "$b"
        showToast("Brightness: $lbl", 700L)
    }

    fun setEditOverlayText(text: String) {
        _imageEditState.value = NokiaImageEditor.setOverlayText(_imageEditState.value, text)
    }

    fun cycleEditTextColor() {
        _imageEditState.value = NokiaImageEditor.cycleTextColor(_imageEditState.value)
        showToast("Text: ${_imageEditState.value.textColor.label}", 700L)
    }

    fun cycleEditTextPosition() {
        _imageEditState.value = NokiaImageEditor.cycleTextPosition(_imageEditState.value)
        showToast("Pos: ${_imageEditState.value.textPosition.label}", 700L)
    }

    fun clearEditOverlayText() {
        _imageEditState.value = NokiaImageEditor.clearText(_imageEditState.value)
        showToast("Text cleared", 700L)
    }

    fun undoEditImage() {
        val cur = _imageEditState.value
        if (cur.undoStack.isEmpty()) {
            showToast("Nothing to undo", 700L)
            return
        }
        _imageEditState.value = NokiaImageEditor.undo(cur)
        showToast("Undone", 700L)
    }

    fun resetEditImage() {
        _imageEditState.value = NokiaImageEditor.resetAll(_imageEditState.value)
        showToast("Edits reset", 700L)
    }

    fun saveEditedImageCopy(sourceFile: FileItemEntity, setAsWallpaper: Boolean = false) {
        val snapshot = _imageEditState.value
        if (snapshot.isSaving) return
        _imageEditState.value = snapshot.copy(isSaving = true)
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val savedFile = withContext(Dispatchers.IO) {
                NokiaImageEditor.saveEditedImage(ctx, sourceFile, snapshot)
            }
            if (savedFile == null) {
                _imageEditState.value = _imageEditState.value.copy(isSaving = false)
                showToast("Could not save edited photo")
                return@launch
            }
            val kb = ((savedFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
            val newEntity = FileItemEntity(
                name = savedFile.name,
                folder = "Images",
                storage = "Phone",
                mimeType = "image/jpeg",
                sizeKb = kb,
                resourceKey = savedFile.absolutePath,
                contentText = "Edited copy of ${sourceFile.name}"
            )
            repository.addFile(newEntity)
            if (setAsWallpaper) {
                applyCustomWallpaper(savedFile.absolutePath, savedFile.name)
            } else {
                showToast("Saved ${savedFile.name}")
            }
            _imageEditState.value = _imageEditState.value.copy(isSaving = false)
            navigateBack()
        }
    }

    fun toggleVideoRecord() {
        val m = _mediaState.value
        if (m.videoRecording) {
            val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
            _mediaState.value = m.copy(videoRecording = false, videoSeconds = 0)
            createGalleryFolderFile("Video_$stamp.3gp", "Videos", "MemoryCard", "Recorded ${m.videoSeconds}s QCIF clip")
        } else {
            _mediaState.value = m.copy(videoRecording = true, videoSeconds = 0)
        }
    }
    fun startRealVoiceRecord() {
        val m = _mediaState.value
        if (m.recordingVoice || voiceRecorder.isRecording) return
        val ctx = getApplication<Application>()
        val result = voiceRecorder.start(ctx)
        if (result.isSuccess) {
            _mediaState.value = m.copy(recordingVoice = true, recordingSeconds = 0)
        } else {
            _mediaState.value = m.copy(recordingVoice = false, recordingSeconds = 0)
            showToast(result.exceptionOrNull()?.message ?: "Microphone unavailable")
        }
    }

    fun stopRealVoiceRecord() {
        val m = _mediaState.value
        val secs = m.recordingSeconds
        _mediaState.value = m.copy(recordingVoice = false, recordingSeconds = 0)
        val saved = voiceRecorder.stop()
        if (saved != null) {
            registerCapturedMediaFile(saved, "Recordings", "audio/mp4", "Voice recording (${secs}s)")
        } else {
            showToast("Recording too short or failed")
        }
    }

    fun cancelVoiceRecord() {
        voiceRecorder.cancel()
        val m = _mediaState.value
        if (m.recordingVoice) {
            _mediaState.value = m.copy(recordingVoice = false, recordingSeconds = 0)
        }
    }

    fun toggleVoiceRecord() {
        if (_mediaState.value.recordingVoice || voiceRecorder.isRecording) {
            stopRealVoiceRecord()
        } else {
            startRealVoiceRecord()
        }
    }

    // Organizer actions
    fun saveAlarm(alarm: AlarmEntity) = viewModelScope.launch {
        if (!alarm.isEnabled && pendingSnoozedAlarm?.alarmId == alarm.id) {
            pendingSnoozedAlarm = null
        }
        val prev = alarms.value.find { it.id == alarm.id }
        if (prev == null || prev.timeHm != alarm.timeHm || (!prev.isEnabled && alarm.isEnabled)) {
            if (alarm.timeHm != lastTriggeredAlarmMinute) {
                // New or edited alarm time won't be blocked by previous minute trigger
            } else if (prev?.timeHm != alarm.timeHm) {
                lastTriggeredAlarmMinute = ""
            }
        }
        repository.saveAlarm(alarm)
    }

    fun deleteAlarm(alarm: AlarmEntity) = viewModelScope.launch {
        if (pendingSnoozedAlarm?.alarmId == alarm.id) pendingSnoozedAlarm = null
        if (_ringingAlarm.value?.alarmId == alarm.id) {
            soundEngine.stopMelody()
            _ringingAlarm.value = null
            alarmRingStartedAtMs = 0L
        }
        repository.deleteAlarm(alarm)
    }

    fun toggleAlarmRepeatDay(alarmId: Long, dayIndexMon0: Int) = viewModelScope.launch {
        val current = alarms.value.find { it.id == alarmId } ?: return@launch
        repository.saveAlarm(current.toggleRepeatDay(dayIndexMon0))
    }

    fun setAlarmRepeatMask(alarmId: Long, mask: Int) = viewModelScope.launch {
        val current = alarms.value.find { it.id == alarmId } ?: return@launch
        repository.saveAlarm(current.withRepeatMask(mask))
    }

    fun respondPowerOffAlarmBootPrompt(switchOn: Boolean) {
        _powerOffAlarmBootPrompt.value = false
        powerOffPromptShownAtMs = 0L
        if (switchOn) {
            startBootSequence(ignoreCrashOnce = true)
        }
    }

    internal fun evaluateRtcAlarmTick(effectiveNow: Long) {
        val boot = _bootState.value
        if (boot != S40BootState.STANDBY && boot != S40BootState.OFF) return
        val st = settings.value
        val activeRing = _ringingAlarm.value
        if (activeRing != null) {
            if (alarmRingStartedAtMs > 0L && (effectiveNow - alarmRingStartedAtMs) >= ALARM_RING_DURATION_MS) {
                if (activeRing.snoozeCount < ALARM_MAX_AUTO_SNOOZES) {
                    snoozeRingingAlarm(st.alarmSnoozeMinutes, effectiveNowOverride = effectiveNow)
                } else {
                    stopRingingAlarm(autoTimeout = true)
                }
            }
            return
        }

        if (_powerOffAlarmBootPrompt.value) {
            if (boot == S40BootState.STANDBY) {
                _powerOffAlarmBootPrompt.value = false
                powerOffPromptShownAtMs = 0L
            } else if (powerOffPromptShownAtMs > 0L && (effectiveNow - powerOffPromptShownAtMs) >= 45_000L) {
                _powerOffAlarmBootPrompt.value = false
                powerOffPromptShownAtMs = 0L
            }
            return
        }

        val snoozed = pendingSnoozedAlarm
        if (snoozed != null && effectiveNow >= snoozed.triggerAtMs) {
            pendingSnoozedAlarm = null
            val matchedAlarm = alarms.value.find { it.id == snoozed.alarmId }
            if (matchedAlarm == null || matchedAlarm.isEnabled) {
                startAlarmRinging(
                    alarmId = snoozed.alarmId,
                    label = matchedAlarm?.label ?: snoozed.label,
                    timeHm = matchedAlarm?.timeHm ?: snoozed.timeHm,
                    ringtone = matchedAlarm?.ringtone ?: snoozed.ringtone,
                    vibrate = matchedAlarm?.vibrate ?: snoozed.vibrate,
                    effectiveNow = effectiveNow,
                    snoozeCount = snoozed.snoozeCount,
                    isSnoozedRing = true,
                    isPreview = snoozed.isPreview,
                    wokenFromPowerOff = snoozed.wokenFromPowerOff || (boot == S40BootState.OFF)
                )
            }
            return
        }

        val tz = runCatching { java.util.TimeZone.getTimeZone(st.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
        val cal = java.util.Calendar.getInstance(tz).apply { timeInMillis = effectiveNow }
        val hm = String.format(
            Locale.US,
            "%02d:%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE)
        )
        val calDow = cal.get(java.util.Calendar.DAY_OF_WEEK)
        if (hm != lastTriggeredAlarmMinute) {
            val hit = alarms.value.firstOrNull {
                it.isEnabled && it.timeHm == hm && it.matchesCalendarDay(calDow)
            }
            if (hit != null) {
                lastTriggeredAlarmMinute = hm
                startAlarmRinging(
                    alarmId = hit.id,
                    label = hit.label,
                    timeHm = hit.timeHm,
                    ringtone = hit.ringtone,
                    vibrate = hit.vibrate,
                    effectiveNow = effectiveNow,
                    snoozeCount = 0,
                    isSnoozedRing = false,
                    wokenFromPowerOff = (boot == S40BootState.OFF)
                )
            }
        }
    }

    private fun startAlarmRinging(
        alarmId: Long,
        label: String,
        timeHm: String,
        ringtone: String,
        vibrate: Boolean = true,
        effectiveNow: Long,
        snoozeCount: Int,
        isSnoozedRing: Boolean,
        isPreview: Boolean = false,
        wokenFromPowerOff: Boolean = false
    ) {
        val st = settings.value
        _powerOffAlarmBootPrompt.value = false
        powerOffPromptShownAtMs = 0L
        _isScreenSaverActive.value = false
        alarmRingStartedAtMs = effectiveNow
        _ringingAlarm.value = AlarmRingingState(
            alarmId = alarmId,
            label = label,
            timeHm = timeHm,
            snoozeCount = snoozeCount,
            isSnoozedRing = isSnoozedRing,
            isPreview = isPreview,
            wokenFromPowerOff = wokenFromPowerOff
        )
        soundEngine.playRingtone(
            name = ringtone,
            volumeLevel = st.effectiveRingVolume.coerceAtLeast(3),
            loop = true,
            vibrateOn = vibrate && st.effectiveVibrate && !st.batterySaver,
            ringingType = if (st.effectiveRingingType == "Silent") "Ringing" else st.effectiveRingingType
        )
    }

    fun triggerAlarmPreviewRinging(alarm: AlarmEntity) {
        val st = settings.value
        val effectiveNow = System.currentTimeMillis() + if (st.autoTimeUpdate) 0L else st.clockOffsetMinutes * 60_000L
        startAlarmRinging(
            alarmId = alarm.id,
            label = alarm.label,
            timeHm = alarm.timeHm,
            ringtone = alarm.ringtone,
            vibrate = alarm.vibrate,
            effectiveNow = effectiveNow,
            snoozeCount = 0,
            isSnoozedRing = false,
            isPreview = true,
            wokenFromPowerOff = (_bootState.value == S40BootState.OFF)
        )
    }

    fun setAlarmSnoozeMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(1, 60)
        setSetting("alarm_snooze_min", clamped.toString())
        showToast("Snooze time: $clamped min", 1200L)
    }

    fun snoozeRingingAlarm(
        minutes: Int = settings.value.alarmSnoozeMinutes,
        effectiveNowOverride: Long? = null
    ) {
        soundEngine.stopMelody()
        val active = _ringingAlarm.value ?: return
        _ringingAlarm.value = null
        alarmRingStartedAtMs = 0L
        val st = settings.value
        val effectiveNow = effectiveNowOverride
            ?: (System.currentTimeMillis() + if (st.autoTimeUpdate) 0L else st.clockOffsetMinutes * 60_000L)
        val snoozeMin = minutes.coerceIn(1, 60)
        val alarm = alarms.value.find { it.id == active.alarmId }
        pendingSnoozedAlarm = PendingAlarmSnooze(
            alarmId = active.alarmId,
            label = active.label,
            timeHm = active.timeHm,
            ringtone = alarm?.ringtone ?: "Nokia Tune",
            vibrate = alarm?.vibrate ?: true,
            triggerAtMs = effectiveNow + snoozeMin * 60_000L,
            snoozeCount = active.snoozeCount + 1,
            isPreview = active.isPreview,
            wokenFromPowerOff = active.wokenFromPowerOff || (_bootState.value == S40BootState.OFF)
        )
        if (_bootState.value == S40BootState.STANDBY) {
            showToast("Snoozed $snoozeMin min", 1500L)
        }
    }

    fun stopRingingAlarm(autoTimeout: Boolean = false) {
        soundEngine.stopMelody()
        val active = _ringingAlarm.value
        _ringingAlarm.value = null
        alarmRingStartedAtMs = 0L
        if (active != null && pendingSnoozedAlarm?.alarmId == active.alarmId) {
            pendingSnoozedAlarm = null
        }
        if (active != null && !active.isPreview) {
            val matched = alarms.value.find { it.id == active.alarmId }
            if (matched != null && matched.isEnabled && matched.isOnce()) {
                viewModelScope.launch {
                    repository.saveAlarm(matched.copy(isEnabled = false))
                }
            }
        }
        if (_bootState.value == S40BootState.OFF) {
            if (!autoTimeout && active?.wokenFromPowerOff == true) {
                val st = settings.value
                powerOffPromptShownAtMs = System.currentTimeMillis() +
                    if (st.autoTimeUpdate) 0L else st.clockOffsetMinutes * 60_000L
                _powerOffAlarmBootPrompt.value = true
            }
        } else {
            showToast(if (autoTimeout) "Alarm stopped (timeout)" else "Alarm stopped", 1200L)
        }
    }
    fun saveCalendarEvent(event: CalendarEventEntity) = viewModelScope.launch {
        repository.saveCalendarEvent(event)
        showToast("Saved")
    }
    fun deleteCalendarEvent(event: CalendarEventEntity) = viewModelScope.launch {
        repository.deleteCalendarEvent(event)
        showToast("Deleted")
    }
    fun saveNote(note: NoteEntity) = viewModelScope.launch {
        val cleanTitle = note.title.trim().ifBlank { "Untitled" }.take(40)
        val cleanBody = note.body.take(com.example.engine.SmsMmsUtils.MAX_NOTE_CHARS)
        repository.saveNote(note.copy(title = cleanTitle, body = cleanBody))
        showToast("Note saved")
    }
    fun deleteNote(note: NoteEntity) = viewModelScope.launch {
        repository.deleteNote(note)
        showToast("Note deleted")
    }
    fun setNoteEditFocusTitle(focusTitle: Boolean) {
        if (currentScreen.value !is S40Screen.NoteEdit) return
        if (_t9Digits.value.isNotEmpty()) commitT9Word()
        _composeFocusRecipient.value = focusTitle
        syncEditorStates()
    }
    fun hasUnsavedNoteChanges(screen: S40Screen.NoteEdit): Boolean {
        val existing = screen.noteId?.let { id -> notes.value.find { it.id == id } }
        val existingBody = existing?.body.orEmpty()
        val existingTitle = existing?.title?.ifBlank { "Untitled" } ?: "Untitled"
        val currentTitle = recipientEditor.snapshot().text.trim().ifBlank { "Untitled" }
        return bodyEditor.snapshot().text != existingBody || currentTitle != existingTitle
    }
    fun exitNoteEdit(screen: S40Screen.NoteEdit) {
        val doExit = {
            recipientEditor.setText("", recordUndo = false)
            bodyEditor.setText("", recordUndo = false)
            _composeFocusRecipient.value = false
            syncEditorStates()
            navigateBack()
        }
        if (hasUnsavedNoteChanges(screen)) {
            showDialog(
                S40Dialog(
                    title = "Exit without saving?",
                    message = "Discard unsaved changes to this note?",
                    isConfirm = true,
                    leftSoftLabel = "Cancel",
                    rightSoftLabel = "Exit",
                    confirmOnRight = true,
                    onConfirm = doExit
                )
            )
        } else {
            doExit()
        }
    }
    fun buildNoteEditOptions(screen: S40Screen.NoteEdit): List<ContextOption> = listOf(
        ContextOption("exit", "Exit") { exitNoteEdit(screen) }
    )
    fun buildNotesListOptions(selectedIdx: Int): List<ContextOption> {
        val currentNotes = notes.value
        val selectedNote = currentNotes.getOrNull(selectedIdx.coerceIn(0, (currentNotes.size - 1).coerceAtLeast(0)))
        return buildList {
            add(ContextOption("new", "New note") { navigateTo(S40Screen.NoteEdit()) })
            if (selectedNote != null) {
                val noteTitle = selectedNote.title.ifBlank { "Untitled" }
                add(ContextOption("open", "Open") {
                    navigateTo(S40Screen.NoteEdit(selectedNote.id, noteTitle))
                })
                add(ContextOption("copy", "Copy") {
                    val content = selectedNote.body.ifBlank { noteTitle }
                    val res = com.example.platform.NokiaClipboard.copyText(content, label = noteTitle)
                    showToast(if (res.isSuccess) "Copied" else res.message, 900L)
                })
                add(ContextOption("share", "Share") {
                    val content = selectedNote.body.ifBlank { noteTitle }
                    val res = com.example.platform.NokiaShare.shareText(
                        content,
                        title = noteTitle
                    )
                    if (!res.isSuccess) showToast(res.message)
                })
                add(ContextOption("rename", "Edit title") {
                    showDialog(
                        S40Dialog(
                            title = "Note title",
                            message = "Enter title:",
                            isInput = true,
                            inputLabel = "Title",
                            inputInitial = noteTitle,
                            maxLength = com.example.engine.SmsMmsUtils.MAX_NOTE_TITLE_CHARS,
                            onConfirmText = { raw ->
                                val clean = raw.trim().ifBlank { "Untitled" }
                                    .take(com.example.engine.SmsMmsUtils.MAX_NOTE_TITLE_CHARS)
                                saveNote(selectedNote.copy(title = clean, updatedAt = System.currentTimeMillis()))
                            }
                        )
                    )
                })
                add(ContextOption("del", "Delete note") {
                    val nextMaxIdx = (currentNotes.size - 2).coerceAtLeast(0)
                    deleteNote(selectedNote)
                    if (selectedIdx > nextMaxIdx) setSelectedIndex(nextMaxIdx)
                })
            }
        }
    }
    fun daysInCalendarMonth(
        year: Int = _organizerState.value.selectedCalYear,
        monthZeroIndexed: Int = _organizerState.value.selectedCalMonth
    ): Int {
        val cal = java.util.Calendar.getInstance()
        cal.clear()
        cal.set(year.coerceIn(1970, 2099), monthZeroIndexed.coerceIn(0, 11), 1)
        return cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    }

    fun selectCalDay(day: Int) {
        wakeScreen()
        val maxDay = daysInCalendarMonth()
        _organizerState.value = _organizerState.value.copy(selectedCalDay = day.coerceIn(1, maxDay))
    }

    fun shiftCalMonth(delta: Int) {
        val cur = _organizerState.value
        val cal = java.util.Calendar.getInstance()
        cal.clear()
        cal.set(cur.selectedCalYear, cur.selectedCalMonth, 1)
        cal.add(java.util.Calendar.MONTH, delta)
        val newYear = cal.get(java.util.Calendar.YEAR).coerceIn(1970, 2099)
        val newMonth = cal.get(java.util.Calendar.MONTH)
        val maxDay = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
        _organizerState.value = cur.copy(
            selectedCalYear = newYear,
            selectedCalMonth = newMonth,
            selectedCalDay = cur.selectedCalDay.coerceIn(1, maxDay)
        )
    }

    fun jumpToCalDate(year: Int, monthZeroIndexed: Int, day: Int) {
        val safeYear = year.coerceIn(1970, 2099)
        val safeMonth = monthZeroIndexed.coerceIn(0, 11)
        val maxDay = daysInCalendarMonth(safeYear, safeMonth)
        _organizerState.value = _organizerState.value.copy(
            selectedCalYear = safeYear,
            selectedCalMonth = safeMonth,
            selectedCalDay = day.coerceIn(1, maxDay)
        )
    }

    fun jumpToToday() {
        val today = java.util.Calendar.getInstance()
        jumpToCalDate(
            today.get(java.util.Calendar.YEAR),
            today.get(java.util.Calendar.MONTH),
            today.get(java.util.Calendar.DAY_OF_MONTH)
        )
    }

    /**
     * Parses DD/MM/YYYY, DD-MM-YYYY, DD.MM.YYYY, DDMMYYYY, or YYYY-MM-DD and jumps Calendar there.
     */
    fun parseAndJumpToDate(raw: String): Boolean {
        val cleaned = raw.trim()
        val dmy = Regex("""^(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4})$""").matchEntire(cleaned)
        val ymd = Regex("""^(\d{4})[/.\-](\d{1,2})[/.\-](\d{1,2})$""").matchEntire(cleaned)
        val compact = Regex("""^(\d{2})(\d{2})(\d{4})$""").matchEntire(cleaned)
        val parsed = when {
            dmy != null -> Triple(dmy.groupValues[3].toInt(), dmy.groupValues[2].toInt(), dmy.groupValues[1].toInt())
            ymd != null -> Triple(ymd.groupValues[1].toInt(), ymd.groupValues[2].toInt(), ymd.groupValues[3].toInt())
            compact != null -> Triple(compact.groupValues[3].toInt(), compact.groupValues[2].toInt(), compact.groupValues[1].toInt())
            else -> return false
        }
        val (year, monthOneBased, day) = parsed
        if (year !in 1970..2099 || monthOneBased !in 1..12) return false
        val maxDay = daysInCalendarMonth(year, monthOneBased - 1)
        if (day !in 1..maxDay) return false
        jumpToCalDate(year, monthOneBased - 1, day)
        return true
    }

    fun formatCalendarDateIso(day: Int = _organizerState.value.selectedCalDay): String {
        val cur = _organizerState.value
        val maxDay = daysInCalendarMonth(cur.selectedCalYear, cur.selectedCalMonth)
        return String.format(
            Locale.US,
            "%04d-%02d-%02d",
            cur.selectedCalYear,
            cur.selectedCalMonth + 1,
            day.coerceIn(1, maxDay)
        )
    }
    fun setUssdCode(code: String) {
        _ussdCode.value = code.take(32)
    }
    fun runUssdCommand(code: String = _ussdCode.value) {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) {
            showToast("Enter service command")
            return
        }
        _ussdCode.value = trimmed
        if (!handleGsmMmiCommand(trimmed)) {
            showDialog(S40Dialog("Service result", "Service request '$trimmed' completed."))
        }
    }

    // Calculator
    fun handleCalculatorKey(key: S40Key) {
        val digit = when (key) {
            S40Key.NUM_0 -> "0"
            S40Key.NUM_1 -> "1"
            S40Key.NUM_2 -> "2"
            S40Key.NUM_3 -> "3"
            S40Key.NUM_4 -> "4"
            S40Key.NUM_5 -> "5"
            S40Key.NUM_6 -> "6"
            S40Key.NUM_7 -> "7"
            S40Key.NUM_8 -> "8"
            S40Key.NUM_9 -> "9"
            S40Key.STAR -> "."
            else -> null
        }
        val org = _organizerState.value
        when {
            digit != null -> {
                val base = if (org.calcFresh || org.calcDisplay == "0" || org.calcDisplay == "Error") "" else org.calcDisplay
                if (digit == "." && "." in base) return
                _organizerState.value = org.copy(
                    calcDisplay = (if (base.isEmpty() && digit == ".") "0." else base + digit).take(12),
                    calcFresh = false
                )
                syncCalculatorSoftkeys()
            }
            key == S40Key.DPAD_UP -> setCalcOp("+")
            key == S40Key.DPAD_DOWN -> setCalcOp("-")
            key == S40Key.DPAD_RIGHT -> setCalcOp("×")
            key == S40Key.DPAD_LEFT -> setCalcOp("÷")
            key == S40Key.SELECT || key == S40Key.HASH -> evalCalc()
            key == S40Key.SOFT_RIGHT -> clearOrBackspaceCalc()
            key == S40Key.SOFT_LEFT -> openCalculatorOptions()
        }
    }

    fun openCalculatorOptions() {
        val org = _organizerState.value
        setContextMenu(
            buildList {
                add(ContextOption("pct", "Percentage (%)") { applyCalcPercent() })
                add(ContextOption("sqrt", "Square root (√x)") { applyCalcUnary("√") })
                add(ContextOption("sq", "Square (x²)") { applyCalcUnary("x²") })
                add(ContextOption("pow", "Power (xʸ)") { setCalcOp("^") })
                add(ContextOption("inv", "Reciprocal (1/x)") { applyCalcUnary("1/x") })
                add(ContextOption("sign", "Change sign (+/−)") { applyCalcUnary("+/−") })
                add(ContextOption("mplus", "Memory add (M+)") { applyCalcMemory("M+") })
                add(ContextOption("mminus", "Memory subtract (M−)") { applyCalcMemory("M-") })
                if (org.calcMemory != null) {
                    add(ContextOption("mr", "Memory recall (${formatCalcNumber(org.calcMemory)})") { applyCalcMemory("MR") })
                    add(ContextOption("mc", "Memory clear (MC)") { applyCalcMemory("MC") })
                }
                add(ContextOption("pi", "Insert π (3.14159)") { insertCalcConstant(Math.PI) })
                add(ContextOption("history", "History (${org.calcHistory.size})") { showCalcHistory() })
                add(ContextOption("copy", "Copy result") {
                    val res = com.example.platform.NokiaClipboard.copyText(org.calcDisplay, label = "Calculator")
                    showToast(if (res.isSuccess) "Copied ${org.calcDisplay}" else res.message)
                })
                add(ContextOption("clear", "Clear all (AC)") { clearAllCalc() })
            }
        )
    }

    fun clearOrBackspaceCalc() {
        val org = _organizerState.value
        if (!org.hasCalcContent) {
            navigateBack()
            return
        }
        if (!org.calcFresh && org.calcDisplay != "Error" && org.calcDisplay != "0") {
            val next = org.calcDisplay.dropLast(1)
            _organizerState.value = org.copy(
                calcDisplay = if (next.isEmpty() || next == "-") "0" else next,
                calcFresh = next.isEmpty() || next == "-"
            )
            syncCalculatorSoftkeys()
        } else {
            clearAllCalc()
        }
    }

    fun clearAllCalc() {
        val org = _organizerState.value
        _organizerState.value = org.copy(
            calcDisplay = "0",
            calcPrev = null,
            calcOp = null,
            calcFresh = true,
            calcLastExpr = ""
        )
        syncCalculatorSoftkeys()
    }

    fun setCalcOp(op: String) {
        wakeScreen()
        val org = _organizerState.value
        if (org.calcDisplay == "Error") {
            _organizerState.value = org.copy(
                calcDisplay = "0",
                calcPrev = 0.0,
                calcOp = op,
                calcFresh = true,
                calcLastExpr = ""
            )
            return
        }
        val curVal = org.calcDisplay.toDoubleOrNull() ?: 0.0
        if (org.calcPrev != null && org.calcOp != null && !org.calcFresh) {
            val intermediate = computeCalcBinary(org.calcPrev, curVal, org.calcOp)
            if (intermediate.isNaN() || intermediate.isInfinite()) {
                _organizerState.value = org.copy(
                    calcDisplay = "Error",
                    calcPrev = null,
                    calcOp = null,
                    calcFresh = true,
                    calcLastExpr = ""
                )
                return
            }
            val fmt = formatCalcNumber(intermediate)
            val expr = "${formatCalcNumber(org.calcPrev)} ${calcOpLabel(org.calcOp)} ${formatCalcNumber(curVal)} = $fmt"
            _organizerState.value = org.copy(
                calcDisplay = fmt,
                calcPrev = intermediate,
                calcOp = op,
                calcFresh = true,
                calcLastExpr = expr,
                calcHistory = (listOf(expr) + org.calcHistory).take(10)
            )
        } else {
            _organizerState.value = org.copy(calcPrev = curVal, calcOp = op, calcFresh = true)
        }
        syncCalculatorSoftkeys()
    }

    fun evalCalc() {
        wakeScreen()
        val org = _organizerState.value
        val a = org.calcPrev ?: return
        val op = org.calcOp ?: return
        val b = org.calcDisplay.toDoubleOrNull() ?: 0.0
        val res = computeCalcBinary(a, b, op)
        val formatted = formatCalcNumber(res)
        val expr = if (formatted == "Error") {
            ""
        } else {
            "${formatCalcNumber(a)} ${calcOpLabel(op)} ${formatCalcNumber(b)} = $formatted"
        }
        _organizerState.value = org.copy(
            calcDisplay = formatted,
            calcPrev = null,
            calcOp = null,
            calcFresh = true,
            calcLastExpr = expr,
            calcHistory = if (expr.isNotEmpty()) (listOf(expr) + org.calcHistory).take(10) else org.calcHistory
        )
        syncCalculatorSoftkeys()
    }

    fun applyCalcPercent() {
        val org = _organizerState.value
        val cur = org.calcDisplay.toDoubleOrNull() ?: return
        val pctVal = NokiaNativeBridge.calcEvaluatePercent(org.calcPrev, org.calcOp, cur)
        val fmt = formatCalcNumber(pctVal)
        val expr = when {
            fmt == "Error" -> ""
            org.calcPrev == null -> "${formatCalcNumber(cur)}% = $fmt"
            else -> org.calcLastExpr
        }
        _organizerState.value = org.copy(
            calcDisplay = fmt,
            calcFresh = org.calcPrev == null || fmt == "Error",
            calcLastExpr = expr,
            calcHistory = if (org.calcPrev == null && fmt != "Error") (listOf(expr) + org.calcHistory).take(10) else org.calcHistory
        )
        syncCalculatorSoftkeys()
    }

    fun applyCalcUnary(fn: String) {
        val org = _organizerState.value
        val cur = org.calcDisplay.toDoubleOrNull() ?: return
        val res = NokiaNativeBridge.calcEvaluateUnary(cur, fn)
        val fmt = formatCalcNumber(res)
        val expr = when {
            fmt == "Error" -> ""
            fn == "+/−" -> org.calcLastExpr
            fn == "√" -> "√(${formatCalcNumber(cur)}) = $fmt"
            fn == "x²" -> "(${formatCalcNumber(cur)})² = $fmt"
            fn == "1/x" -> "1/(${formatCalcNumber(cur)}) = $fmt"
            else -> org.calcLastExpr
        }
        _organizerState.value = org.copy(
            calcDisplay = fmt,
            calcFresh = if (fn == "+/−" && fmt != "Error") org.calcFresh else true,
            calcLastExpr = expr,
            calcHistory = if (fmt != "Error" && fn != "+/−") (listOf(expr) + org.calcHistory).take(10) else org.calcHistory
        )
        syncCalculatorSoftkeys()
    }

    fun applyCalcMemory(action: String) {
        val org = _organizerState.value
        when (action) {
            "M+" -> {
                val cur = org.calcDisplay.toDoubleOrNull() ?: run {
                    showToast("Cannot store Error", 1000L)
                    return
                }
                val next = (org.calcMemory ?: 0.0) + cur
                if (next.isNaN() || next.isInfinite()) {
                    showToast("Memory overflow", 1000L)
                    return
                }
                _organizerState.value = org.copy(calcMemory = next, calcFresh = true)
                showToast("M = ${formatCalcNumber(next)}", 1100L)
            }
            "M-" -> {
                val cur = org.calcDisplay.toDoubleOrNull() ?: run {
                    showToast("Cannot store Error", 1000L)
                    return
                }
                val next = (org.calcMemory ?: 0.0) - cur
                if (next.isNaN() || next.isInfinite()) {
                    showToast("Memory overflow", 1000L)
                    return
                }
                _organizerState.value = org.copy(calcMemory = next, calcFresh = true)
                showToast("M = ${formatCalcNumber(next)}", 1100L)
            }
            "MR" -> {
                val mem = org.calcMemory ?: return
                _organizerState.value = org.copy(calcDisplay = formatCalcNumber(mem), calcFresh = false)
                syncCalculatorSoftkeys()
            }
            "MC" -> {
                _organizerState.value = org.copy(calcMemory = null)
                showToast("Memory cleared", 1000L)
            }
        }
    }

    private fun insertCalcConstant(value: Double) {
        val org = _organizerState.value
        _organizerState.value = org.copy(
            calcDisplay = formatCalcNumber(value),
            calcFresh = false
        )
        syncCalculatorSoftkeys()
    }

    private fun showCalcHistory() {
        val hist = _organizerState.value.calcHistory
        if (hist.isEmpty()) {
            showToast("No calculation history yet")
        } else {
            showDialog(
                S40Dialog(
                    title = "History",
                    message = hist.take(6).joinToString("\n"),
                    leftSoftLabel = "OK"
                )
            )
        }
    }

    private fun computeCalcBinary(a: Double, b: Double, op: String): Double =
        NokiaNativeBridge.calcEvaluateBinary(a, b, op)

    // Stopwatch & Timer
    fun toggleStopwatch() {
        _organizerState.value = _organizerState.value.copy(swRunning = !_organizerState.value.swRunning)
    }
    fun lapStopwatch() {
        val org = _organizerState.value
        _organizerState.value = org.copy(swLaps = listOf(org.swMillis) + org.swLaps.take(9))
    }
    fun resetStopwatch() {
        _organizerState.value = _organizerState.value.copy(swRunning = false, swMillis = 0L, swLaps = emptyList())
    }
    fun toggleTimer() {
        val org = _organizerState.value
        val next = if (!org.timerRunning && org.timerSecondsLeft == 0) org.timerInitialSeconds else org.timerSecondsLeft
        _organizerState.value = org.copy(timerRunning = !org.timerRunning, timerSecondsLeft = next)
    }
    fun setTimerSeconds(sec: Int) {
        val clamped = sec.coerceIn(10, 3600)
        _organizerState.value = _organizerState.value.copy(timerRunning = false, timerInitialSeconds = clamped, timerSecondsLeft = clamped)
    }

    // Bookmarks & History
    fun addBookmark(title: String, url: String) = viewModelScope.launch {
        repository.addBookmark(BookmarkEntity(title = title.ifBlank { url }, url = url, folder = "Bookmarks"))
        showToast("Bookmark saved")
    }
    fun savePageBookmark(url: String) = viewModelScope.launch {
        repository.addBookmark(BookmarkEntity(title = "Saved: ${url.take(24)}", url = url, folder = "SavedPages"))
        showToast("Page saved")
    }
    private fun logHistory(url: String) = viewModelScope.launch {
        repository.addBookmark(BookmarkEntity(title = url.removePrefix("https://").take(30), url = url, folder = "History"))
    }
    fun deleteBookmark(b: BookmarkEntity) = viewModelScope.launch { repository.deleteBookmark(b) }
    fun clearBrowsingData() = viewModelScope.launch {
        repository.clearBookmarksFolder("History")
        com.example.engine.BrowserEnvironment.clearChromiumData()
        showToast("History, cookies & site data cleared")
    }

    // J2ME & Permission Sandbox Bridge
    private fun startJ2meLoop() {
        j2meJob?.cancel()
        j2meJob = viewModelScope.launch {
            while (true) {
                delay(if (j2meRuntime.isRealJarVmActive) 33L else 240L)
                j2meRuntime.tick()
            }
        }
    }

    fun requestNotesExitConfirmation(screen: S40Screen = currentScreen.value) {
        val hasUnsaved = screen is S40Screen.NoteEdit && run {
            val existing = screen.noteId?.let { id -> notes.value.find { it.id == id } }
            val existingBody = existing?.body.orEmpty()
            val existingTitle = existing?.title?.ifBlank { "Untitled" } ?: "Untitled"
            val currentTitle = recipientEditor.snapshot().text.trim().ifBlank { "Untitled" }
            bodyEditor.snapshot().text != existingBody || currentTitle != existingTitle
        }
        showDialog(
            S40Dialog(
                title = "Exit Notes?",
                message = if (hasUnsaved) {
                    "Close Notes? Unsaved changes may be lost."
                } else {
                    "Close Notes?"
                },
                isConfirm = true,
                leftSoftLabel = "Cancel",
                rightSoftLabel = "Exit",
                confirmOnRight = true,
                onConfirm = {
                    if (screen is S40Screen.NoteEdit) {
                        recipientEditor.setText("", recordUndo = false)
                        bodyEditor.setText("", recordUndo = false)
                        _composeFocusRecipient.value = false
                        syncEditorStates()
                    }
                    goHomeStandby()
                }
            )
        )
    }

    fun requestGameExitConfirmation(appId: String) {
        val appLabel = j2meApps.value.find { it.id == appId }?.name
            ?: j2meRuntime.snapshot.value.appName.ifBlank { "this game" }
        j2meRuntime.pauseApp()
        showDialog(
            S40Dialog(
                title = "Exit game?",
                message = "Close $appLabel? Unsaved progress may be lost.",
                isConfirm = true,
                leftSoftLabel = "Cancel",
                rightSoftLabel = "Exit",
                confirmOnRight = true,
                onConfirm = {
                    j2meRuntime.destroyApp()
                    navigateBack()
                },
                onDismiss = {
                    j2meRuntime.resumeApp()
                }
            )
        )
    }

    fun selectJ2meLcduiItem(index: Int) {
        j2meRuntime.selectLcduiItem(index)
    }

    private fun openJ2meOptions(appId: String) {
        val curMode = NokiaScaleMode.fromId(settings.value.gameScaleMode)
        val curProfile = NokiaDisplayProfile.fromId(settings.value.displayResProfile)
        setContextMenu(
            buildList {
                add(ContextOption("scale", "Scale: ${curMode.label}") {
                    val next = NokiaScaleMode.next(curMode)
                    setSetting("game_scale_mode", next.id)
                    val targetW = if (curProfile.baseW > 0) curProfile.baseW else 128
                    val targetH = if (curProfile.baseH > 0) curProfile.baseH else 160
                    val vp = NokiaNativeBridge.resolveViewport(targetW, targetH, next)
                    j2meRuntime.onViewportChanged(vp)
                })
                add(ContextOption("res", "Res: ${curProfile.label}") {
                    val next = NokiaDisplayProfile.next(curProfile)
                    setSetting("display_res_profile", next.id)
                    val targetW = if (next.baseW > 0) next.baseW else 128
                    val targetH = if (next.baseH > 0) next.baseH else 160
                    val vp = NokiaNativeBridge.resolveViewport(targetW, targetH, curMode)
                    j2meRuntime.onViewportChanged(vp)
                })
                val snap = j2meRuntime.snapshot.value
                val vmUi = j2meRuntime.vmUiState.value
                if (j2meRuntime.isRealJarVmActive) {
                    val isPaused = snap.state == MidletState.PAUSED || vmUi.paused
                    if (isPaused) {
                        add(ContextOption("resume", "Resume") { j2meRuntime.resumeApp() })
                    } else {
                        add(ContextOption("pause", "Pause") { j2meRuntime.pauseApp() })
                    }
                }
                add(ContextOption("diag", "VM diagnostics") {
                    val curUi = j2meRuntime.vmUiState.value
                    val modeLabel = when {
                        curUi.errorText != null -> "Error"
                        curUi.isLoading -> "Loading"
                        curUi.isLcduiScreen && curUi.lcduiItems.isNotEmpty() -> "LCDUI List"
                        curUi.isLcduiScreen -> "LCDUI Screen"
                        curUi.running -> "Canvas (C++ Framebuffer)"
                        else -> "Idle / No JAR"
                    }
                    val apiSummary = if (curUi.unsupportedApis.isEmpty()) {
                        "Unsupported APIs: 0"
                    } else {
                        "Unsupported APIs (${curUi.unsupportedApis.size}):\n" +
                            curUi.unsupportedApis.take(5).joinToString("\n")
                    }
                    showDialog(
                        S40Dialog(
                            title = "VM diagnostics",
                            message = "Engine: C++20 NokiaJvmInterpreter\nMode: $modeLabel\nSteps: ${curUi.totalStepsExecuted}\n$apiSummary"
                        )
                    )
                })
                add(ContextOption("perms", "Permissions") { navigateTo(S40Screen.AppPermissionDetail(appId)) })
                add(ContextOption("exit", "Exit") { navigateBack() })
            }
        )
    }

    fun dismissInstallOverlay() {
        _installOverlay.value = null
    }

    fun openInstalledAppFromOverlay() {
        val app = _installOverlay.value?.installedApp
        _installOverlay.value = null
        if (app != null) {
            navigateTo(S40Screen.J2meRunner(app.id))
        }
    }

    fun installCustomJad(
        name: String,
        vendor: String,
        version: String,
        jadText: String,
        sourceDir: File? = null,
        sourceFileBaseName: String? = null
    ) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val parsed = J2meRuntime.parseJadMetadata(jadText)
        val finalName = parsed["MIDlet-Name"]?.takeIf { it.isNotBlank() } ?: name.ifBlank { "New App" }
        val finalVer = parsed["MIDlet-Version"]?.takeIf { it.isNotBlank() } ?: version.ifBlank { "1.0.0" }
        val finalVendor = parsed["MIDlet-Vendor"]?.takeIf { it.isNotBlank() } ?: vendor.ifBlank { "Nokia" }
        val profile = parsed["MicroEdition-Profile"] ?: "MIDP-2.0"
        val rawManifest = jadText.ifBlank {
            "MIDlet-Name: $finalName\nMIDlet-Vendor: $finalVendor\nMIDlet-Version: $finalVer\nMicroEdition-Profile: $profile"
        }
        val baseSizeKb = ((rawManifest.toByteArray().size + 1023) / 1024).coerceAtLeast(1)
        val lower = finalName.lowercase(Locale.US)
        val isGameHint = listOf("game", "bounce", "snake", "race", "bloxx", "impact", "chess", "run", "arcade", "rally", "puzzle")
            .any { lower.contains(it) }

        _installOverlay.value = InstallOverlayState(
            stage = InstallStage.INSTALLING,
            name = finalName,
            vendor = finalVendor,
            version = finalVer,
            category = if (isGameHint) "Games" else "Collection",
            profile = profile,
            sizeKb = baseSizeKb,
            declaredPermissions = PermissionManager.declaredPermissionsFromManifest(rawManifest),
            progress = 0.25f,
            statusText = "Checking JAD & JAR..."
        )

        val resolvedJar = withContext(Dispatchers.IO) {
            resolveOrFetchJadJar(ctx, parsed, sourceDir, sourceFileBaseName)
        }

        if (resolvedJar != null && resolvedJar.exists()) {
            _installOverlay.value = _installOverlay.value?.copy(
                progress = 0.62f,
                statusText = "Verifying MIDlet JAR..."
            )
            val jarInfo = withContext(Dispatchers.IO) { FileStorageEngine.parseJarFile(resolvedJar) }
            if (!jarInfo.isValid) {
                _installOverlay.value = _installOverlay.value?.copy(
                    stage = InstallStage.ERROR,
                    name = jarInfo.name,
                    sizeKb = jarInfo.sizeKb,
                    statusText = jarInfo.errorReason ?: "Corrupted or invalid JAR archive"
                )
                return@launch
            }
            val storedJar = withContext(Dispatchers.IO) {
                if (resolvedJar.parentFile?.name != "Apps") {
                    FileStorageEngine.copyFileOnDisk(ctx, resolvedJar.absolutePath, "Apps", resolvedJar.name) ?: resolvedJar
                } else resolvedJar
            }
            val combinedManifest = buildString {
                append(rawManifest.trim())
                if (jarInfo.rawManifest.isNotBlank()) {
                    append('\n')
                    append(jarInfo.rawManifest.trim())
                }
            }
            val combinedPerms = PermissionManager.declaredPermissionsFromManifest(combinedManifest)
            val category = if (jarInfo.category == "Games" || isGameHint) "Games" else "Collection"
            val appName = parsed["MIDlet-Name"]?.takeIf { it.isNotBlank() } ?: jarInfo.name
            val appVendor = parsed["MIDlet-Vendor"]?.takeIf { it.isNotBlank() } ?: jarInfo.vendor
            val appVersion = parsed["MIDlet-Version"]?.takeIf { it.isNotBlank() } ?: jarInfo.version
            delay(280L)
            val id = "jar_${System.currentTimeMillis()}"
            val entity = J2meAppEntity(
                id = id,
                name = appName,
                vendor = appVendor,
                version = appVersion,
                jarName = storedJar.name,
                jadMeta = combinedManifest,
                sizeKb = jarInfo.sizeKb,
                description = "${jarInfo.profile} / ${jarInfo.config} • ${jarInfo.entryCount} entries",
                midletClass = storedJar.absolutePath,
                category = category,
                isBuiltIn = false
            )
            repository.installJ2meApp(entity)
            _installOverlay.value = _installOverlay.value?.copy(
                stage = InstallStage.DONE,
                name = appName,
                vendor = appVendor,
                version = appVersion,
                category = category,
                profile = jarInfo.profile,
                sizeKb = jarInfo.sizeKb,
                entryCount = jarInfo.entryCount,
                jarPath = storedJar.absolutePath,
                declaredPermissions = combinedPerms,
                progress = 1f,
                statusText = "Ready in ${if (category == "Games") "Games" else "Apps"}",
                installedApp = entity
            )
            soundEngine.playSmsAlert(settings.value.isSilent, false, settings.value.effectiveMessageTone)
            return@launch
        }

        val category = if (isGameHint) "Games" else "Collection"
        val declaredPerms = PermissionManager.declaredPermissionsFromManifest(rawManifest)
        delay(320L)
        _installOverlay.value = _installOverlay.value?.copy(
            progress = 0.68f,
            statusText = "Saving descriptor..."
        )
        delay(280L)
        val id = "app_${System.currentTimeMillis()}"
        val entity = J2meAppEntity(
            id = id,
            name = finalName,
            vendor = finalVendor,
            version = finalVer,
            jarName = "${finalName.replace(" ", "")}.jad",
            jadMeta = rawManifest,
            sizeKb = baseSizeKb,
            description = "JAD descriptor (attach matching .jar to execute).",
            midletClass = "CustomMidlet",
            category = category,
            isBuiltIn = false
        )
        repository.installJ2meApp(entity)
        _installOverlay.value = _installOverlay.value?.copy(
            stage = InstallStage.DONE,
            progress = 1f,
            statusText = "Saved descriptor (attach .jar to run)",
            installedApp = entity
        )
        soundEngine.playSmsAlert(settings.value.isSilent, false, settings.value.effectiveMessageTone)
    }

    private fun resolveOrFetchJadJar(
        ctx: Application,
        jadMeta: Map<String, String>,
        sourceDir: File?,
        sourceFileBaseName: String?
    ): File? {
        val rawUrl = jadMeta["MIDlet-Jar-URL"]?.trim().orEmpty()
        val urlFileName = rawUrl
            .takeIf { it.isNotBlank() }
            ?.substringBefore('?')
            ?.substringAfterLast('/')
            ?.takeIf { it.endsWith(".jar", ignoreCase = true) }
        val fallbackName = sourceFileBaseName
            ?.takeIf { it.isNotBlank() }
            ?.let { "$it.jar" }
        val candidateNames = listOfNotNull(urlFileName, fallbackName).distinct()

        // 1. Check sibling folder, Phone/MemoryCard Apps & Others, and tracked Files list
        val candidateDirs = buildList {
            if (sourceDir != null && sourceDir.exists()) add(sourceDir)
            add(FileStorageEngine.folderDir(ctx, "Apps", "Phone"))
            add(FileStorageEngine.folderDir(ctx, "Others", "Phone"))
            FileStorageEngine.sdCardRootDir(ctx)?.let { sd ->
                add(File(sd, "Apps"))
                add(File(sd, "Others"))
            }
        }
        for (dir in candidateDirs) {
            for (name in candidateNames) {
                val f = File(dir, name)
                if (f.exists() && f.isFile && f.length() > 0L) return f
                dir.listFiles()?.firstOrNull { it.isFile && it.name.equals(name, ignoreCase = true) && it.length() > 0L }
                    ?.let { return it }
            }
        }
        for (name in candidateNames) {
            val tracked = files.value.firstOrNull {
                FileStorageEngine.isRealFilePath(it.resourceKey) &&
                    it.name.equals(name, ignoreCase = true)
            }
            if (tracked != null) {
                val f = File(tracked.resourceKey.removePrefix("file://"))
                if (f.exists() && f.isFile && f.length() > 0L) return f
            }
        }

        // 2. If MIDlet-Jar-URL is a web URL and internet is enabled, download the linked .jar
        val cleanRemoteUrl = when {
            rawUrl.startsWith("https://", ignoreCase = true) -> rawUrl
            rawUrl.startsWith("http://", ignoreCase = true) && !settings.value.configTlsRequired -> rawUrl
            rawUrl.startsWith("http://", ignoreCase = true) -> "https://" + rawUrl.removePrefix("http://")
            else -> ""
        }
        if (cleanRemoteUrl.isNotBlank() && !settings.value.flightMode && settings.value.mobileDataEnabled) {
            return runCatching {
                val client = okhttp3.OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(false)
                    .build()
                val req = okhttp3.Request.Builder().url(cleanRemoteUrl).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body ?: return@use null
                    val outName = (urlFileName ?: fallbackName ?: "midlet_${System.currentTimeMillis()}.jar")
                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    val appsDir = FileStorageEngine.folderDir(ctx, "Apps")
                    val dest = FileStorageEngine.uniqueFile(appsDir, outName)
                    val maxBytes = 25L * 1024L * 1024L
                    var written = 0L
                    body.byteStream().use { input ->
                        java.io.FileOutputStream(dest).use { output ->
                            val buf = ByteArray(8192)
                            while (true) {
                                val r = input.read(buf)
                                if (r <= 0) break
                                written += r
                                if (written > maxBytes) {
                                    output.flush()
                                    dest.delete()
                                    return@use null
                                }
                                output.write(buf, 0, r)
                            }
                        }
                    }
                    if (written > 0L) dest else null
                }
            }.getOrNull()
        }
        return null
    }

    /**
     * Install a real `.jar` archive directly from File Manager, matching classic Nokia S40:
     * pressing Install starts progress immediately and finishes with Open / Close.
     */
    fun installJarFile(file: FileItemEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val realPath = file.resourceKey.removePrefix("file://")
        val jarFile = File(realPath)
        if (!jarFile.exists()) {
            _installOverlay.value = InstallOverlayState(
                stage = InstallStage.ERROR,
                name = file.name,
                vendor = "Unknown",
                version = "-",
                category = "Collection",
                profile = "",
                sizeKb = file.sizeKb,
                statusText = "JAR file not found on storage."
            )
            return@launch
        }
        _installOverlay.value = InstallOverlayState(
            stage = InstallStage.INSTALLING,
            name = file.name.substringBeforeLast('.'),
            vendor = "",
            version = "",
            category = "Collection",
            profile = "",
            sizeKb = file.sizeKb,
            jarPath = jarFile.absolutePath,
            progress = 0.18f,
            statusText = "Installing..."
        )
        val info = withContext(Dispatchers.IO) { FileStorageEngine.parseJarFile(jarFile) }
        if (!info.isValid) {
            _installOverlay.value = InstallOverlayState(
                stage = InstallStage.ERROR,
                name = info.name,
                vendor = "Unknown",
                version = "-",
                category = "Collection",
                profile = "",
                sizeKb = info.sizeKb,
                statusText = info.errorReason ?: "Corrupted or invalid JAR archive"
            )
            return@launch
        }
        val declaredPerms = PermissionManager.declaredPermissionsFromManifest(info.rawManifest)

        _installOverlay.value = InstallOverlayState(
            stage = InstallStage.INSTALLING,
            name = info.name,
            vendor = info.vendor,
            version = info.version,
            category = info.category,
            profile = info.profile,
            sizeKb = info.sizeKb,
            entryCount = info.entryCount,
            jarPath = jarFile.absolutePath,
            declaredPermissions = declaredPerms,
            progress = 0.42f,
            statusText = "Verifying archive..."
        )
        delay(320L)
        _installOverlay.value = _installOverlay.value?.copy(
            progress = 0.72f,
            statusText = "Saving to ${if (info.category == "Games") "Games" else "Apps"}..."
        )
        val storedJar = withContext(Dispatchers.IO) {
            if (jarFile.parentFile?.name != "Apps") {
                FileStorageEngine.copyFileOnDisk(ctx, jarFile.absolutePath, "Apps", jarFile.name) ?: jarFile
            } else jarFile
        }
        delay(300L)
        _installOverlay.value = _installOverlay.value?.copy(
            progress = 0.90f,
            statusText = "Registering application..."
        )
        val id = "jar_${System.currentTimeMillis()}"
        val entity = J2meAppEntity(
            id = id,
            name = info.name,
            vendor = info.vendor,
            version = info.version,
            jarName = storedJar.name,
            jadMeta = info.rawManifest,
            sizeKb = info.sizeKb,
            description = "${info.profile} / ${info.config} • ${info.entryCount} entries",
            midletClass = storedJar.absolutePath,
            category = info.category,
            isBuiltIn = false
        )
        repository.installJ2meApp(entity)
        delay(200L)
        _installOverlay.value = _installOverlay.value?.copy(
            stage = InstallStage.DONE,
            jarPath = storedJar.absolutePath,
            progress = 1f,
            statusText = "Ready in ${if (info.category == "Games") "Games" else "Apps"}",
            installedApp = entity
        )
        soundEngine.playSmsAlert(settings.value.isSilent, false, settings.value.effectiveMessageTone)
    }

    /**
     * Install a `.jad` descriptor directly from File Manager, resolving or downloading its paired `.jar`.
     */
    fun installJadFile(file: FileItemEntity) = viewModelScope.launch {
        val realPath = file.resourceKey.removePrefix("file://")
        val jadFile = File(realPath)
        val jadText = when {
            jadFile.exists() -> withContext(Dispatchers.IO) { runCatching { jadFile.readText() }.getOrDefault("") }
            file.contentText.isNotBlank() -> file.contentText
            else -> ""
        }
        if (jadText.isBlank()) {
            _installOverlay.value = InstallOverlayState(
                stage = InstallStage.ERROR,
                name = file.name,
                vendor = "Unknown",
                version = "-",
                category = "Collection",
                profile = "",
                sizeKb = file.sizeKb,
                statusText = "JAD descriptor is empty or missing."
            )
            return@launch
        }
        installCustomJad(
            name = file.name.substringBeforeLast('.'),
            vendor = "Unknown",
            version = "1.0",
            jadText = jadText,
            sourceDir = jadFile.parentFile,
            sourceFileBaseName = file.name.substringBeforeLast('.')
        )
    }

    fun uninstallApp(app: J2meAppEntity) = viewModelScope.launch {
        _progressOverlay.value = ProgressOverlayState("Uninstalling", "Removing ${app.name}...", 0.4f)
        delay(350L)
        if (!app.isBuiltIn && FileStorageEngine.isRealFilePath(app.midletClass)) {
            val normalizedPath = app.midletClass.removePrefix("file://")
            val stillInFiles = files.value.any { it.resourceKey.removePrefix("file://") == normalizedPath }
            if (!stillInFiles) {
                withContext(Dispatchers.IO) { FileStorageEngine.deleteFileOnDisk(app.midletClass) }
            }
        }
        permissionManager.clearSessionForApp(app.id)
        repository.uninstallCustomJ2meApp(app.id)
        repository.resetPermissionsForApp(app.id)
        _progressOverlay.value = null
        showToast("${app.name} uninstalled")
    }

    override fun requestPermission(
        appId: String,
        appName: String,
        permission: SandboxPermission,
        reason: String,
        onResult: (Boolean) -> Unit
    ) {
        // Strict default-deny sandbox: undeclared permissions are silently blocked with NO popup
        val app = j2meApps.value.find { it.id == appId }
        val declared = PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty())
        if (permission !in declared) {
            onResult(false)
            return
        }
        val decision = permissionManager.checkCurrentDecision(appId, permission, permissionRecords.value)
        when (decision) {
            PermissionDecision.WHILE_USING, PermissionDecision.ONLY_THIS_TIME -> onResult(true)
            PermissionDecision.DONT_ALLOW -> onResult(false)
            PermissionDecision.ASK_EVERY_TIME -> {
                if (_pendingPermission.value != null) {
                    onResult(false)
                    return
                }
                _selectedPermissionIdx.value = 0
                _pendingPermission.value = PendingPermissionRequest(appId, appName, permission, reason, onResult)
            }
        }
    }

    override fun checkPermissionStatus(appId: String, permission: SandboxPermission): Int {
        val app = j2meApps.value.find { it.id == appId } ?: return 0
        val declared = PermissionManager.declaredPermissionsFromManifest(app.jadMeta)
        if (permission !in declared) return 0
        return when (permissionManager.checkCurrentDecision(appId, permission, permissionRecords.value)) {
            PermissionDecision.WHILE_USING, PermissionDecision.ONLY_THIS_TIME -> 1
            PermissionDecision.DONT_ALLOW -> 0
            PermissionDecision.ASK_EVERY_TIME -> -1
        }
    }

    fun respondPermission(decision: PermissionDecision) {
        val req = _pendingPermission.value ?: return
        _pendingPermission.value = null
        viewModelScope.launch {
            permissionManager.recordDecision(req.appId, req.appName, req.permission, decision)
        }
        val granted = decision != PermissionDecision.DONT_ALLOW
        req.onResult(granted)
    }

    fun cycleAppPermission(appId: String, appName: String, permission: SandboxPermission) = viewModelScope.launch {
        val cur = permissionManager.checkCurrentDecision(appId, permission, permissionRecords.value)
        val next = cur.nextCycle()
        permissionManager.recordDecision(appId, appName, permission, next)
        showToast("${permission.label}: ${next.label}", 1200L)
    }

    fun resetAppPermissions(appId: String) = viewModelScope.launch {
        permissionManager.clearSessionForApp(appId)
        repository.resetPermissionsForApp(appId)
        showToast("Permissions reset")
    }

    fun resetAllPermissions() = viewModelScope.launch {
        permissionManager.clearAllSessions()
        repository.resetAllPermissions()
        showToast("All permissions reset")
    }

    fun clearPermissionLogs() = viewModelScope.launch {
        repository.clearPermissionLogs()
        showToast("Permission history cleared")
    }

    override fun vibrate(ms: Long) {
        val st = settings.value
        soundEngine.vibrate(ms, st.hapticFeedback && !st.batterySaver)
    }

    override fun beep(freq: Double, ms: Int) {
        soundEngine.playGameBeep(freq, ms, settings.value.isSilent)
    }

    override fun saveRms(appId: String, rmsJson: String) {
        viewModelScope.launch { repository.updateJ2meRms(appId, rmsJson) }
    }

    fun toggleEmergencyAlertCategory(category: NokiaNativeBridge.AlertCategory) {
        if (!NokiaNativeBridge.alertCanDisableCategory(category)) {
            showToast("National mandatory alerts cannot be turned off", 1200L)
            return
        }
        val cur = when (category) {
            NokiaNativeBridge.AlertCategory.EXTREME_THREAT -> settings.value.emergencyExtremeAlerts
            NokiaNativeBridge.AlertCategory.SEVERE_THREAT -> settings.value.emergencySevereAlerts
            NokiaNativeBridge.AlertCategory.AMBER_ALERT -> settings.value.emergencyAmberAlerts
            NokiaNativeBridge.AlertCategory.TEST_ALERT -> settings.value.emergencyTestAlerts
            NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY -> true
        }
        val next = !cur
        val keyName = when (category) {
            NokiaNativeBridge.AlertCategory.EXTREME_THREAT -> "emergency_extreme_alerts"
            NokiaNativeBridge.AlertCategory.SEVERE_THREAT -> "emergency_severe_alerts"
            NokiaNativeBridge.AlertCategory.AMBER_ALERT -> "emergency_amber_alerts"
            NokiaNativeBridge.AlertCategory.TEST_ALERT -> "emergency_test_alerts"
            NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY -> return
        }
        val updated = when (category) {
            NokiaNativeBridge.AlertCategory.EXTREME_THREAT -> settings.value.copy(emergencyExtremeAlerts = next)
            NokiaNativeBridge.AlertCategory.SEVERE_THREAT -> settings.value.copy(emergencySevereAlerts = next)
            NokiaNativeBridge.AlertCategory.AMBER_ALERT -> settings.value.copy(emergencyAmberAlerts = next)
            NokiaNativeBridge.AlertCategory.TEST_ALERT -> settings.value.copy(emergencyTestAlerts = next)
            NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY -> return
        }
        setSetting(keyName, next.toString())
        syncEmergencyAlertsToOs(updated)
        showToast("${category.label}: ${if (next) "On" else "Off"}", 900L)
    }

    fun dispatchEmergencyAlert(category: NokiaNativeBridge.AlertCategory, title: String, body: String): Boolean {
        syncEmergencyAlertsToOs(settings.value)
        val success = NokiaNativeBridge.alertDispatch(category, title, body)
        if (!success) {
            showToast("${category.label} is turned off in Settings", 1200L)
            return false
        }
        refreshEmergencyAlertState()
        val st = settings.value
        val isMandatory = NokiaNativeBridge.alertIsMandatoryCategory(category)
        val overridesSilent = NokiaNativeBridge.alertShouldOverrideSilent(category)
        soundEngine.playEmergencyAlertTone(
            soundEnabled = st.emergencyAlertSound,
            vibrateEnabled = st.emergencyAlertVibrate,
            mandatory = isMandatory,
            overrideSilent = overridesSilent
        )
        NokiaAccessibility.announce("Emergency alert: ${category.label}. $title", com.example.accessibility.AnnouncementPriority.ASSERTIVE)
        return true
    }

    fun triggerTestEmergencyAlert() {
        if (!settings.value.emergencyTestAlerts) {
            showToast("Turn ON Test alerts in Settings first", 1200L)
            return
        }
        dispatchEmergencyAlert(
            NokiaNativeBridge.AlertCategory.TEST_ALERT,
            "Test emergency alert ⚠️",
            "This is a Nokia OS test broadcast (परीक्षण अलर्ट • परीक्षण संदेश). No action required."
        )
    }

    fun triggerNationalEmergencyAlertPreview() {
        dispatchEmergencyAlert(
            NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY,
            "Presidential / National Alert 🚨",
            "MANDATORY EMERGENCY BROADCAST (चैनल 4370). Seek immediate shelter or follow local authorities."
        )
    }

    fun inspectEmergencyAlert(record: NokiaNativeBridge.EmergencyAlertRecord) {
        showDialog(
            S40Dialog(
                title = record.categoryLabel,
                message = "${record.title}\n\n${record.body}\n\nCH ${record.channelId} • ${settings.value.formatShortDateTime(record.timestampMs, true)}",
                isConfirm = true,
                onConfirm = {}
            )
        )
    }

    fun dismissEmergencyAlert() {
        NokiaNativeBridge.alertDismissActive()
        refreshEmergencyAlertState()
    }

    fun clearEmergencyAlertHistory() {
        NokiaNativeBridge.alertClearHistory()
        refreshEmergencyAlertState()
        showToast("Emergency alert history cleared", 900L)
    }

    private fun refreshEmergencyAlertState() {
        _activeEmergencyAlert.value = NokiaNativeBridge.alertActive()
        _emergencyAlertHistory.value = NokiaNativeBridge.alertHistory()
    }

    private fun syncEmergencyAlertsToOs(st: S40Settings) {
        NokiaNativeBridge.alertSyncConfig(
            extremeEnabled = st.emergencyExtremeAlerts,
            severeEnabled = st.emergencySevereAlerts,
            amberEnabled = st.emergencyAmberAlerts,
            testEnabled = st.emergencyTestAlerts,
            soundEnabled = st.emergencyAlertSound,
            vibrateEnabled = st.emergencyAlertVibrate
        )
        refreshEmergencyAlertState()
    }

    override fun onCleared() {
        super.onCleared()
        com.example.platform.NokiaBluetoothController.stopScan(getApplication())
        com.example.platform.NokiaBluetoothController.unregisterReceiver(getApplication())
        com.example.platform.NokiaWifiController.unregisterReceiver(getApplication())
        if (usbReceiverRegistered) {
            runCatching { getApplication<Application>().unregisterReceiver(usbEventReceiver) }
            usbReceiverRegistered = false
        }
        radioSeekJob?.cancel()
        radioSeekJob = null
        soundEngine.stopMelody()
        voiceRecorder.cancel()
        com.example.engine.HardwareFmTuner.close()
        closeCameraSession()
        if (_torchEnabled.value) {
            setFlashlight(enabled = false, silent = true)
        }
    }

    companion object {
        private const val ALARM_RING_DURATION_MS = 60_000L
        private const val ALARM_MAX_AUTO_SNOOZES = 3

        fun formatDuration(totalSec: Int): String {
            val m = totalSec / 60
            val s = totalSec % 60
            return String.format(Locale.US, "%02d:%02d", m, s)
        }
        fun formatStopwatch(ms: Long): String {
            val totalSec = ms / 1000
            val mins = totalSec / 60
            val secs = totalSec % 60
            val tenths = (ms % 1000) / 100
            return String.format(Locale.US, "%02d:%02d.%d", mins, secs, tenths)
        }
        fun calcOpLabel(op: String): String = when (op) {
            "-" -> "−"
            else -> op
        }
        fun formatCalcNumber(value: Double): String = NokiaNativeBridge.calcFormatNumber(value)

        fun split24hToDialogTime(raw24h: String, is24h: Boolean): Pair<String, String> {
            val parts = raw24h.trim().split(':', '.')
            val h24 = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
            val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
            val period = if (h24 >= 12) "PM" else "AM"
            val displayHour = if (is24h) h24 else when {
                h24 == 0 -> 12
                h24 > 12 -> h24 - 12
                else -> h24
            }
            return String.format(Locale.US, "%02d:%02d", displayHour, m) to period
        }

        fun normalizeTimeInputTo24h(rawInput: String, is24h: Boolean, amPm: String): String? {
            val trimmed = rawInput.trim()
            val (h, m) = if (trimmed.contains(':') || trimmed.contains('.')) {
                val parts = trimmed.split(':', '.')
                if (parts.size != 2) return null
                val hh = parts[0].toIntOrNull() ?: return null
                val mm = parts[1].toIntOrNull() ?: return null
                hh to mm
            } else {
                val digits = trimmed.filter { it.isDigit() }
                when (digits.length) {
                    3 -> (digits.substring(0, 1).toIntOrNull() ?: return null) to (digits.substring(1, 3).toIntOrNull() ?: return null)
                    4 -> (digits.substring(0, 2).toIntOrNull() ?: return null) to (digits.substring(2, 4).toIntOrNull() ?: return null)
                    else -> return null
                }
            }
            if (m !in 0..59) return null
            val h24 = if (is24h) {
                if (h !in 0..23) return null
                h
            } else {
                if (h !in 1..12) return null
                val isPm = amPm.equals("PM", ignoreCase = true)
                when {
                    isPm && h < 12 -> h + 12
                    !isPm && h == 12 -> 0
                    else -> h
                }
            }
            return String.format(Locale.US, "%02d:%02d", h24, m)
        }

        fun formatTimeForDisplay(timeHm24: String, time24h: Boolean): String {
            val parts = timeHm24.trim().split(':', '.')
            val h24 = parts.getOrNull(0)?.toIntOrNull() ?: return timeHm24
            val m = parts.getOrNull(1)?.toIntOrNull() ?: return timeHm24
            if (h24 !in 0..23 || m !in 0..59) return timeHm24
            return if (time24h) {
                String.format(Locale.US, "%02d:%02d", h24, m)
            } else {
                val period = if (h24 >= 12) "PM" else "AM"
                val h12 = when {
                    h24 == 0 -> 12
                    h24 > 12 -> h24 - 12
                    else -> h24
                }
                String.format(Locale.US, "%02d:%02d %s", h12, m, period)
            }
        }
    }
}
