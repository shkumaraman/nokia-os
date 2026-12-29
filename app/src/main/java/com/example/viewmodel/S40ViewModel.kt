package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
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
import com.example.data.S40Database
import com.example.data.S40Repository
import com.example.engine.BootCrashManager
import com.example.engine.FileStorageEngine
import com.example.engine.InputEngine
import com.example.engine.J2meCanvasSnapshot
import com.example.engine.J2meHostBridge
import com.example.engine.J2meRuntime
import com.example.engine.MidletState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.engine.PendingPermissionRequest
import com.example.engine.PermissionDecision
import com.example.engine.PermissionManager
import com.example.engine.S40Settings
import com.example.engine.SandboxPermission
import com.example.engine.SoundEngine
import com.example.engine.TextInputMode
import com.example.model.AlarmRingingState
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

data class BtDevice(val name: String, val type: String, val paired: Boolean)

data class MediaUiState(
    val isPlaying: Boolean = false,
    val trackIdx: Int = 0,
    val repeatOn: Boolean = false,
    val shuffleOn: Boolean = false,
    val equalizerPreset: String = "Normal",
    val stereoWidening: Boolean = true,
    val fmPlaying: Boolean = false,
    val fmFrequency: Float = 98.3f,
    val fmPresets: List<Float> = listOf(88.5f, 94.2f, 98.3f, 101.7f, 104.9f),
    val fmLoudspeaker: Boolean = false,
    val recordingVoice: Boolean = false,
    val recordingSeconds: Int = 0,
    val cameraFlash: Boolean = false,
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
    val videoSeconds: Int = 0
)

data class ContactEditDraft(
    val id: Long? = null,
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val group: String = "Friends",
    val storage: String = "Phone",
    val focusedField: Int = 0
)

data class ProgressOverlayState(
    val title: String,
    val subtitle: String,
    val progress: Float
)

data class OrganizerUiState(
    val calcDisplay: String = "0",
    val calcPrev: Double? = null,
    val calcOp: String? = null,
    val calcFresh: Boolean = true,
    val swRunning: Boolean = false,
    val swMillis: Long = 0L,
    val swLaps: List<Long> = emptyList(),
    val timerRunning: Boolean = false,
    val timerSecondsLeft: Int = 60,
    val timerInitialSeconds: Int = 60,
    val selectedCalDay: Int = 15
)

class S40ViewModel(application: Application) : AndroidViewModel(application), J2meHostBridge {
    private val db = S40Database.getInstance(application)
    private val repository = S40Repository(db.dao())
    val soundEngine = SoundEngine(application)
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
    val j2meSnapshot: StateFlow<J2meCanvasSnapshot> = j2meRuntime.snapshot
    val browserTabs: StateFlow<List<BrowserTabState>> = NokiaBrowserFacade.tabs
    val browserPageInfo: StateFlow<BrowserPageInfoState> = NokiaBrowserFacade.pageInfo
    val browserFocusHighlight: StateFlow<BrowserFocusHighlight> = NokiaBrowserFacade.focusHighlight

    // Runtime Phone State
    private val _bootState = MutableStateFlow(S40BootState.BOOTING)
    val bootState: StateFlow<S40BootState> = _bootState.asStateFlow()
    private val _bootIsFast = MutableStateFlow(false)
    val bootIsFast: StateFlow<Boolean> = _bootIsFast.asStateFlow()
    private val _bootStatusText = MutableStateFlow("Starting Nokia OS...")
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
    private var menuPressedAt = 0L

    private val _lastPressedKey = MutableStateFlow<S40Key?>(null)
    val lastPressedKey: StateFlow<S40Key?> = _lastPressedKey.asStateFlow()

    private val _contextMenu = MutableStateFlow<List<ContextOption>>(emptyList())
    val contextMenu: StateFlow<List<ContextOption>> = _contextMenu.asStateFlow()
    private val _contextMenuIdx = MutableStateFlow(0)
    val contextMenuIdx: StateFlow<Int> = _contextMenuIdx.asStateFlow()

    private val _dialog = MutableStateFlow<S40Dialog?>(null)
    val dialog: StateFlow<S40Dialog?> = _dialog.asStateFlow()
    private val _dialogInput = MutableStateFlow("")
    val dialogInput: StateFlow<String> = _dialogInput.asStateFlow()

    private val _pendingPermission = MutableStateFlow<PendingPermissionRequest?>(null)
    val pendingPermission: StateFlow<PendingPermissionRequest?> = _pendingPermission.asStateFlow()
    private val _selectedPermissionIdx = MutableStateFlow(0)
    val selectedPermissionIdx: StateFlow<Int> = _selectedPermissionIdx.asStateFlow()

    private val _progressOverlay = MutableStateFlow<ProgressOverlayState?>(null)
    val progressOverlay: StateFlow<ProgressOverlayState?> = _progressOverlay.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _dialBuffer = MutableStateFlow("")
    val dialBuffer: StateFlow<String> = _dialBuffer.asStateFlow()

    private val _inCall = MutableStateFlow<InCallState?>(null)
    val inCall: StateFlow<InCallState?> = _inCall.asStateFlow()

    private val _ringingAlarm = MutableStateFlow<AlarmRingingState?>(null)
    val ringingAlarm: StateFlow<AlarmRingingState?> = _ringingAlarm.asStateFlow()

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

    private val _textBuffer = MutableStateFlow("")
    val textBuffer: StateFlow<String> = _textBuffer.asStateFlow()
    private val _composeRecipient = MutableStateFlow("")
    val composeRecipient: StateFlow<String> = _composeRecipient.asStateFlow()
    private val _composeFocusRecipient = MutableStateFlow(false)
    val composeFocusRecipient: StateFlow<Boolean> = _composeFocusRecipient.asStateFlow()
    private val _inputMode = MutableStateFlow(TextInputMode.ABC_TITLE)
    val inputMode: StateFlow<TextInputMode> = _inputMode.asStateFlow()
    private val _t9Digits = MutableStateFlow("")
    val t9Digits: StateFlow<String> = _t9Digits.asStateFlow()
    private val _t9Candidates = MutableStateFlow<List<String>>(emptyList())
    val t9Candidates: StateFlow<List<String>> = _t9Candidates.asStateFlow()
    private val _t9CandidateIdx = MutableStateFlow(0)
    val t9CandidateIdx: StateFlow<Int> = _t9CandidateIdx.asStateFlow()

    // Bluetooth simulated device list
    private val _btDevices = MutableStateFlow(
        listOf(
            BtDevice("Nokia BH-214 Headset", "Audio", true),
            BtDevice("ThinkPad T61", "Computer", false),
            BtDevice("Sony Ericsson K750i", "Phone", false),
            BtDevice("Pioneer Car Audio", "Audio", true)
        )
    )
    val btDevices: StateFlow<List<BtDevice>> = _btDevices.asStateFlow()

    // Media & Organizer
    private val _mediaState = MutableStateFlow(MediaUiState())
    val mediaState: StateFlow<MediaUiState> = _mediaState.asStateFlow()

    private val _organizerState = MutableStateFlow(OrganizerUiState())
    val organizerState: StateFlow<OrganizerUiState> = _organizerState.asStateFlow()

    // Native Chromium-backed Nokia Browser state, S40 keypad editor & viewport scroll
    private val browserInputAdapter = BrowserInputAdapter()
    private val _browserAddressEditor = MutableStateFlow(BrowserAddressEditorState())
    val browserAddressEditor: StateFlow<BrowserAddressEditorState> = _browserAddressEditor.asStateFlow()
    private val _browserUrl = MutableStateFlow("https://www.google.com")
    val browserUrl: StateFlow<String> = _browserUrl.asStateFlow()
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
    private var pendingSelectionAction: ((String) -> Unit)? = null
    val browserPointerState: StateFlow<BrowserPointerState> = NokiaBrowserFacade.pointerState
    val browserSelectionState: StateFlow<BrowserSelectionState> = NokiaBrowserFacade.selectionState
    private var browserLongPressTicks = 0
    private var lastBrowserLongPressKey: S40Key? = null

    private val _contactSearch = MutableStateFlow("")
    val contactSearch: StateFlow<String> = _contactSearch.asStateFlow()

    private val _contactEditDraft = MutableStateFlow(ContactEditDraft())
    val contactEditDraft: StateFlow<ContactEditDraft> = _contactEditDraft.asStateFlow()

    private val _isScreenSaverActive = MutableStateFlow(false)
    val isScreenSaverActive: StateFlow<Boolean> = _isScreenSaverActive.asStateFlow()
    private var lastInteractionMillis = System.currentTimeMillis()
    private var pinVerifiedForSession = false

    private var lastTapKey: S40Key? = null
    private var lastTapTime = 0L
    private var lastTapCount = 0
    private var toastJob: Job? = null
    private var lastTriggeredAlarmMinute = ""

    private var bootJob: Job? = null
    private var j2meJob: Job? = null
    private var cameraTimerJob: Job? = null

    init {
        NokiaNativeBridge.initialize()
        NokiaClipboard.installAndroidBackend(application)
        NokiaShare.installAndroidProvider(application)
        NokiaAccessibility.installAndroidProvider(application)
        NokiaClipboard.onClipboardEvent = { msg ->
            NokiaAccessibility.announceClipboardAction(msg)
        }
        NokiaBrowserFacade.initialize(application, settings.value)
        viewModelScope.launch {
            settings.collect { updated ->
                NokiaBrowserFacade.syncSettings(updated)
                val a11yCfg = AccessibilityConfig.fromSettings(updated)
                NokiaAccessibility.updateConfig(a11yCfg)
                NokiaNativeBridge.syncAccessibilityConfig(a11yCfg)
                NokiaBrowserFacade.setPointerSpeed(updated.a11yPointerSpeed)
            }
        }
        viewModelScope.launch { repository.cleanupLegacyBuiltInApps() }
        startClockAndTimers()
        startBootSequence()
    }

    private fun startClockAndTimers() {
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                val st = settings.value
                val effectiveNow = System.currentTimeMillis() + if (st.autoTimeUpdate) 0L else st.clockOffsetMinutes * 60_000L
                _nowMillis.value = effectiveNow

                // In-call duration timer
                _inCall.value?.let { call ->
                    if (call.isConnected && !call.isHeld) {
                        _inCall.value = call.copy(durationSeconds = call.durationSeconds + 1)
                    }
                }

                // Voice/video recorder timer
                val media = _mediaState.value
                if (media.recordingVoice) {
                    _mediaState.value = media.copy(recordingSeconds = media.recordingSeconds + 1)
                }
                if (media.videoRecording) {
                    _mediaState.value = media.copy(videoSeconds = media.videoSeconds + 1)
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

                // Live Alarm trigger check
                if (_bootState.value == S40BootState.STANDBY && _ringingAlarm.value == null) {
                    val tz = runCatching { java.util.TimeZone.getTimeZone(st.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
                    val hm = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = tz }.format(Date(effectiveNow))
                    if (hm != lastTriggeredAlarmMinute) {
                        val hit = alarms.value.firstOrNull { it.isEnabled && it.timeHm == hm }
                        if (hit != null) {
                            lastTriggeredAlarmMinute = hm
                            _isScreenSaverActive.value = false
                            _ringingAlarm.value = AlarmRingingState(hit.id, hit.label, hit.timeHm)
                            soundEngine.playRingtone(
                                name = hit.ringtone,
                                volumeLevel = st.effectiveRingVolume.coerceAtLeast(3),
                                loop = true,
                                vibrateOn = st.effectiveVibrate && !st.batterySaver,
                                ringingType = st.effectiveRingingType
                            )
                        }
                    }
                }

                // Auto Keyguard & Screen Saver / Sleep Mode idle trigger
                val idleMs = System.currentTimeMillis() - lastInteractionMillis
                val timeoutMs = st.backlightTimeoutSec.coerceAtLeast(15) * 1000L
                val isIdleStandby = _bootState.value == S40BootState.STANDBY &&
                    currentScreen.value is S40Screen.Standby &&
                    _inCall.value == null &&
                    _ringingAlarm.value == null &&
                    _dialog.value == null &&
                    _pendingPermission.value == null &&
                    _contextMenu.value.isEmpty()
                if (isIdleStandby && idleMs >= timeoutMs) {
                    if (st.autoKeyguard && !_keyguardLocked.value) {
                        _keyguardLocked.value = true
                    }
                    if ((st.screenSaver != "None" || st.sleepMode) && !_isScreenSaverActive.value) {
                        _isScreenSaverActive.value = true
                    }
                } else if (!isIdleStandby && _isScreenSaverActive.value) {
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
        forceFastBoot: Boolean? = null
    ) {
        bootJob?.cancel()
        pinVerifiedForSession = false
        _isScreenSaverActive.value = false
        lastInteractionMillis = System.currentTimeMillis()
        _backstack.value = listOf(S40Screen.Standby)
        _selectionHistory.clear()
        _selectionHistory.add(0)
        _selectedIndex.value = 0
        _contextMenu.value = emptyList()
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
                _bootStatusText.value = "Fast Boot • Loading OS Core..."
                _bootState.value = S40BootState.BOOTING
                bootJob = viewModelScope.launch {
                    delay(420L)
                    finishBootFromVideo()
                }
            }
            else -> {
                _bootIsFast.value = false
                _bootStatusText.value = "Starting Nokia OS..."
                _bootState.value = S40BootState.BOOTING
                bootJob = viewModelScope.launch {
                    delay(180L)
                    soundEngine.playBootChime(settings.value.bootSoundEnabled)
                    delay(3180L)
                    finishBootFromVideo()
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
                    appendLine("Browser Low-RAM: ${if (settings.value.browserLowRamMode) "512MB Cap ON" else "Standard"}")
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
        if (st.pinRequest && !pinVerifiedForSession && !st.flightMode) {
            showDialog(
                S40Dialog(
                    title = "Enter PIN code",
                    message = "Enter SIM PIN (default 1234):",
                    isInput = true,
                    inputLabel = "PIN",
                    inputInitial = "",
                    onConfirmText = { entered ->
                        if (entered == settings.value.simPinCode) {
                            pinVerifiedForSession = true
                            showToast("PIN accepted")
                            val note = settings.value.welcomeNote
                            if (note.isNotBlank()) showToast(note, 2200L)
                        } else {
                            soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                            showToast("Wrong PIN")
                            checkSimPinOnBoot()
                        }
                    },
                    onDismiss = {
                        setSetting("flight_mode", "true")
                        showToast("PIN cancelled • Flight mode On")
                    }
                )
            )
        } else {
            val note = st.welcomeNote
            if (note.isNotBlank()) showToast(note, 2200L)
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
        soundEngine.stopMelody()
        setFlashlight(enabled = false, silent = true)
        BootCrashManager.markCleanShutdown(getApplication())
        _bootState.value = S40BootState.SHUTTING_DOWN
        _contextMenu.value = emptyList()
        _dialog.value = null
        bootJob = viewModelScope.launch {
            soundEngine.playShutdownChime(settings.value.bootSoundEnabled)
            delay(1600L)
            _bootState.value = S40BootState.OFF
        }
    }

    // Navigation helpers
    fun navigateTo(screen: S40Screen) {
        _contextMenu.value = emptyList()
        val curDepth = _backstack.value.lastIndex.coerceAtLeast(0)
        while (_selectionHistory.size <= curDepth) _selectionHistory.add(0)
        _selectionHistory[curDepth] = _selectedIndex.value
        _backstack.value = _backstack.value + screen
        _selectionHistory.add(0)
        _selectedIndex.value = 0
        _standbyFocusIdx.value = -1
        if (screen is S40Screen.MessageCompose) {
            recipientEditor.setText(screen.initialRecipient, recordUndo = false)
            bodyEditor.setText(screen.initialBody, recordUndo = false)
            syncEditorStates()
            _composeFocusRecipient.value = false
            _t9Digits.value = ""
            _t9Candidates.value = emptyList()
        } else if (screen is S40Screen.NoteEdit) {
            val existingBody = screen.noteId?.let { id -> notes.value.find { it.id == id }?.body }.orEmpty()
            bodyEditor.setText(existingBody, recordUndo = false)
            syncEditorStates()
            _t9Digits.value = ""
            _t9Candidates.value = emptyList()
        } else if (screen is S40Screen.WebBrowserView) {
            val normalized = NokiaBrowserFacade.normalizeInput(screen.initialUrl, settings.value)
            _browserUrl.value = normalized
            NokiaBrowserFacade.clearFocus()
            NokiaBrowserFacade.setPointerMode(false)
            NokiaBrowserFacade.updateSelectionAndCaretState(false, "", false)
            NokiaBrowserFacade.onNavigationUpdate(url = normalized, isLoading = true)
            logHistory(normalized)
        } else if (screen is S40Screen.BrowserAddressBar) {
            browserInputAdapter.resetTap()
            _browserAddressEditor.value = BrowserAddressEditorState(text = screen.initialUrl)
            addressEditor.setText(screen.initialUrl, recordUndo = false)
            syncEditorStates()
        } else if (screen is S40Screen.ContactsList) {
            _contactSearch.value = ""
        } else if (screen is S40Screen.ContactEdit) {
            val ex = screen.contactId?.let { id -> contacts.value.find { it.id == id } }
            _contactEditDraft.value = ContactEditDraft(
                id = ex?.id,
                name = ex?.name ?: "",
                phone = ex?.phone ?: "",
                email = ex?.email ?: "",
                group = ex?.groupName ?: "Friends",
                storage = ex?.storage ?: "Phone",
                focusedField = 0
            )
            lastTapKey = null
            lastTapTime = 0L
            lastTapCount = 0
        } else if (screen is S40Screen.FileDetail) {
            resetViewer()
        } else if (screen is S40Screen.ProfileEdit) {
            val prof = S40ProfileId.fromId(screen.profileId)
            _profileDraft.value = prof to settings.value.profileConfig(prof)
        } else if (screen is S40Screen.J2meRunner) {
            val st = settings.value
            val profile = NokiaDisplayProfile.fromId(st.displayResProfile)
            val mode = NokiaScaleMode.fromId(st.gameScaleMode)
            if (screen.appId == "native_sdk_preview") {
                j2meRuntime.startApp(
                    appId = "native_sdk_preview",
                    appName = "Native C++ SDK",
                    midletClass = "NativeDisplayMidlet",
                    initialRmsJson = "{}",
                    declaredPermissions = emptySet(),
                    displayProfile = profile,
                    scaleMode = mode
                )
                startJ2meLoop()
            } else {
                val app = j2meApps.value.find { it.id == screen.appId }
                if (app != null) {
                    val declared = PermissionManager.declaredPermissionsFromManifest(app.jadMeta).toSet()
                    j2meRuntime.startApp(
                        appId = app.id,
                        appName = app.name,
                        midletClass = app.midletClass,
                        initialRmsJson = app.rmsJson,
                        declaredPermissions = declared,
                        displayProfile = profile,
                        scaleMode = mode
                    )
                    startJ2meLoop()
                }
            }
        }
    }

    fun replaceTopScreen(screen: S40Screen) {
        val stack = _backstack.value
        _backstack.value = if (stack.isNotEmpty()) stack.dropLast(1) + screen else listOf(screen)
        if (screen is S40Screen.FileDetail) resetViewer()
    }

    fun navigateBack() {
        if (_contextMenu.value.isNotEmpty()) {
            _contextMenu.value = emptyList()
            return
        }
        val cur = currentScreen.value
        if (cur is S40Screen.ProfileEdit) {
            _profileDraft.value = null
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
            if (_selectionHistory.size >= stack.size) {
                _selectionHistory.removeAt(_selectionHistory.lastIndex)
            }
            _selectedIndex.value = _selectionHistory.lastOrNull() ?: 0
        }
    }

    fun goHomeStandby() {
        j2meJob?.cancel()
        val cur = currentScreen.value
        if (cur is S40Screen.J2meRunner) {
            permissionManager.clearSessionForApp(cur.appId)
            j2meRuntime.destroyApp()
        }
        _contextMenu.value = emptyList()
        _dialog.value = null
        _dialBuffer.value = ""
        _backstack.value = listOf(S40Screen.Standby)
        _selectionHistory.clear()
        _selectionHistory.add(0)
        _selectedIndex.value = 0
        _standbyFocusIdx.value = -1
    }

    fun setSelectedIndex(idx: Int) {
        wakeScreen()
        _selectedIndex.value = idx.coerceAtLeast(0)
    }

    fun setComposeRecipient(text: String) {
        recipientEditor.setText(text, recordUndo = true)
        syncEditorStates()
    }
    fun setTextBuffer(text: String) {
        bodyEditor.setText(text, recordUndo = true)
        syncEditorStates()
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
    }

    private fun activeTextEditor(): NokiaTextEditor {
        val screen = currentScreen.value
        return when {
            screen is S40Screen.BrowserAddressBar -> addressEditor
            screen is S40Screen.MessageCompose && _composeFocusRecipient.value -> recipientEditor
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
                val res = editor.paste(NokiaClipboard)
                syncEditorStates()
                if (currentScreen.value is S40Screen.BrowserAddressBar) {
                    _browserAddressEditor.value = _browserAddressEditor.value.copy(text = editor.snapshot().text)
                }
                showToast(if (res.isSuccess) "Pasted" else res.message, 900L)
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
                val res = NokiaShare.shareText(text, title = "Share")
                showToast(res.message, 1000L)
            }
            else -> Unit
        }
    }

    fun onBrowserSelectionAndCaretUpdate(hasSelection: Boolean, selectedText: String, isEditable: Boolean, linkHref: String) {
        NokiaBrowserFacade.updateSelectionAndCaretState(hasSelection, selectedText, isEditable, linkHref)
    }

    fun onBrowserPointerHoverResult(tag: String, label: String, href: String, isEditable: Boolean) {
        NokiaBrowserFacade.updatePointerHoverFromDom(tag, label, href, isEditable)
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
            showToast(NokiaShare.shareText(cached, title = "Selected text").message, 1000L)
            return
        }
        pendingSelectionAction = { live ->
            showToast(NokiaShare.shareText(live, title = "Selected text").message, 1000L)
        }
        _browserReadSelectionEvent.value += 1
    }

    fun requestBrowserCopyUrl(url: String = _browserUrl.value) {
        val res = NokiaClipboard.copyUrl(url)
        showToast(if (res.isSuccess) "Link copied" else res.message, 1000L)
    }

    fun requestBrowserShareUrl(url: String = _browserUrl.value, title: String = "Link") {
        val res = NokiaShare.shareUrl(url, title = title)
        showToast(res.message, 1000L)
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
        NokiaBrowserFacade.clearFocus()
        NokiaBrowserFacade.updateSelectionAndCaretState(false, "", false, "")
        NokiaBrowserFacade.onNavigationUpdate(url = normalized, isLoading = true)
        logHistory(normalized)
    }
    fun syncCurrentBrowserUrl(url: String) {
        if (url.startsWith("https://") || url.startsWith("http://")) {
            _browserUrl.value = url
        }
    }
    fun setDialogInput(text: String) {
        wakeScreen()
        _dialogInput.value = text
    }
    fun setContextMenu(options: List<ContextOption>) {
        _contextMenu.value = options
        _contextMenuIdx.value = 0
    }
    fun closeContextMenu() { _contextMenu.value = emptyList() }
    fun showDialog(dialog: S40Dialog) {
        _dialogInput.value = dialog.inputInitial
        _dialog.value = dialog
    }
    fun dismissDialog() {
        val d = _dialog.value
        _dialog.value = null
        d?.onDismiss?.invoke()
    }
    fun confirmDialog() {
        val d = _dialog.value ?: return
        val inputVal = _dialogInput.value
        _dialog.value = null
        if (d.isInput) d.onConfirmText?.invoke(inputVal) else d.onConfirm?.invoke()
    }

    override fun showToast(text: String) {
        showToast(text, 2000L)
    }

    fun showToast(text: String, durationMs: Long = 2000L) {
        _toast.value = text
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(durationMs)
            _toast.value = null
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

        // Boot/Off handling
        if (_bootState.value == S40BootState.OFF) {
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
            } else {
                skipBoot()
            }
            return
        }
        if (_bootState.value == S40BootState.SHUTTING_DOWN) return

        // Wake screen saver / sleep mode cleanly on first key press
        val wasSleeping = _isScreenSaverActive.value
        wakeScreen()
        if (wasSleeping && key != S40Key.END_POWER) {
            return
        }

        // Alarm ringing overlay
        if (_ringingAlarm.value != null) {
            stopRingingAlarm()
            return
        }

        // Permission dialog overlay (Android 16 style: 3 choices)
        if (_pendingPermission.value != null) {
            val decisions = listOf(
                PermissionDecision.WHILE_USING,
                PermissionDecision.ONLY_THIS_TIME,
                PermissionDecision.DONT_ALLOW
            )
            when (key) {
                S40Key.DPAD_UP -> _selectedPermissionIdx.value = (_selectedPermissionIdx.value - 1 + decisions.size) % decisions.size
                S40Key.DPAD_DOWN -> _selectedPermissionIdx.value = (_selectedPermissionIdx.value + 1) % decisions.size
                S40Key.SOFT_RIGHT, S40Key.END_POWER -> {
                    _selectedPermissionIdx.value = 0
                    respondPermission(PermissionDecision.DONT_ALLOW)
                }
                S40Key.SOFT_LEFT, S40Key.SELECT -> {
                    val chosen = decisions[_selectedPermissionIdx.value.coerceIn(0, decisions.lastIndex)]
                    _selectedPermissionIdx.value = 0
                    respondPermission(chosen)
                }
                else -> Unit
            }
            return
        }

        // Modal dialog overlay (with full physical keypad input support for isInput prompts)
        val activeDialog = _dialog.value
        if (activeDialog != null) {
            if (activeDialog.isInput) {
                val lbl = activeDialog.inputLabel.lowercase(Locale.US)
                val isNumericDialog = lbl.contains("number") || lbl.contains("phone") || lbl.contains("pin") || lbl.contains("code") || lbl.contains("pass") || lbl.contains("hh:mm")
                when (key) {
                    S40Key.SOFT_LEFT, S40Key.SELECT, S40Key.CALL -> confirmDialog()
                    S40Key.END_POWER -> dismissDialog()
                    S40Key.SOFT_RIGHT -> {
                        if (_dialogInput.value.isNotEmpty()) {
                            _dialogInput.value = _dialogInput.value.dropLast(1)
                        } else {
                            dismissDialog()
                        }
                    }
                    S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                    S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                        if (isNumericDialog) {
                            _dialogInput.value += key.label
                        } else {
                            val mode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                            _dialogInput.value = applyMultiTap(_dialogInput.value, key, mode)
                        }
                    }
                    S40Key.STAR -> {
                        _dialogInput.value += if (lbl.contains("hh:mm")) ":" else if (isNumericDialog) "+" else "."
                    }
                    S40Key.HASH -> {
                        if (isNumericDialog) {
                            _dialogInput.value += "#"
                        } else {
                            lastTapKey = null
                            _inputMode.value = when (_inputMode.value) {
                                TextInputMode.ABC_TITLE -> TextInputMode.ABC_LOWER
                                TextInputMode.ABC_LOWER -> TextInputMode.ABC_UPPER
                                TextInputMode.ABC_UPPER -> TextInputMode.NUMERIC
                                else -> TextInputMode.ABC_TITLE
                            }
                        }
                    }
                    else -> Unit
                }
            } else {
                when (key) {
                    S40Key.SOFT_LEFT, S40Key.SELECT -> confirmDialog()
                    S40Key.SOFT_RIGHT, S40Key.END_POWER -> dismissDialog()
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

        // Context options menu overlay
        if (_contextMenu.value.isNotEmpty()) {
            val opts = _contextMenu.value
            when (key) {
                S40Key.DPAD_UP -> _contextMenuIdx.value = (_contextMenuIdx.value - 1 + opts.size) % opts.size
                S40Key.DPAD_DOWN -> _contextMenuIdx.value = (_contextMenuIdx.value + 1) % opts.size
                S40Key.SELECT, S40Key.SOFT_LEFT -> {
                    val chosen = opts[_contextMenuIdx.value]
                    _contextMenu.value = emptyList()
                    chosen.action()
                }
                S40Key.SOFT_RIGHT -> _contextMenu.value = emptyList()
                S40Key.END_POWER -> goHomeStandby()
                else -> Unit
            }
            return
        }

        // Active Call overlay
        _inCall.value?.let { call ->
            when (key) {
                S40Key.END_POWER, S40Key.SELECT -> endCall()
                S40Key.SOFT_LEFT -> _inCall.value = call.copy(isMuted = !call.isMuted)
                S40Key.SOFT_RIGHT -> _inCall.value = call.copy(isSpeaker = !call.isSpeaker)
                else -> Unit
            }
            return
        }

        // Keyguard locked state
        if (_keyguardLocked.value) {
            if (key == S40Key.SOFT_LEFT) {
                menuPressedAt = System.currentTimeMillis()
                showToast("Now press * to unlock")
            } else if (key == S40Key.STAR && System.currentTimeMillis() - menuPressedAt < 2500L) {
                unlockKeypadWithSecurityCheck()
            } else {
                showToast("Keypad locked. Press Menu+*")
            }
            return
        }

        // J2ME Runner gets direct key routing
        val screen = currentScreen.value
        if (screen is S40Screen.J2meRunner) {
            when (key) {
                S40Key.END_POWER -> goHomeStandby()
                S40Key.SOFT_RIGHT -> navigateBack()
                S40Key.SOFT_LEFT -> openJ2meOptions(screen.appId)
                else -> j2meRuntime.handleKey(key)
            }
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
                        navigateTo(S40Screen.CallLogList("Dialled"))
                    }
                    S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                    S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                    S40Key.STAR, S40Key.HASH -> {
                        _standbyFocusIdx.value = -1
                        _dialBuffer.value = key.label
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
                S40Key.CALL -> navigateTo(S40Screen.CallLogList("Dialled"))
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                S40Key.STAR, S40Key.HASH -> {
                    _dialBuffer.value = key.label
                    navigateTo(S40Screen.Dialer)
                }
                else -> Unit
            }
            return
        }

        // Dialer screen
        if (screen is S40Screen.Dialer) {
            when (key) {
                S40Key.CALL, S40Key.SELECT -> {
                    if (_dialBuffer.value.isNotEmpty()) placeCall(_dialBuffer.value)
                }
                S40Key.SOFT_RIGHT -> {
                    val next = _dialBuffer.value.dropLast(1)
                    _dialBuffer.value = next
                    if (next.isEmpty()) navigateBack()
                }
                S40Key.SOFT_LEFT -> openDialerOptions()
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9,
                S40Key.STAR, S40Key.HASH -> _dialBuffer.value += key.label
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
                if (key == S40Key.DPAD_UP) {
                    if (_composeFocusRecipient.value) {
                        recipientEditor.moveHome(recipientEditor.snapshot().isSelectionMode)
                    } else if (!bodyEditor.moveUp(bodyEditor.snapshot().isSelectionMode)) {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        _composeFocusRecipient.value = true
                    }
                    syncEditorStates()
                    return
                }
                if (key == S40Key.DPAD_DOWN) {
                    if (_composeFocusRecipient.value) {
                        _composeFocusRecipient.value = false
                    } else {
                        bodyEditor.moveDown(bodyEditor.snapshot().isSelectionMode)
                    }
                    syncEditorStates()
                    return
                }
                if (key == S40Key.DPAD_LEFT) {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    val ed = if (_composeFocusRecipient.value) recipientEditor else bodyEditor
                    ed.moveLeft(ed.snapshot().isSelectionMode)
                    syncEditorStates()
                    return
                }
                if (key == S40Key.DPAD_RIGHT) {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    val ed = if (_composeFocusRecipient.value) recipientEditor else bodyEditor
                    ed.moveRight(ed.snapshot().isSelectionMode)
                    syncEditorStates()
                    return
                }
                if (key == S40Key.CALL || key == S40Key.SELECT) {
                    if (_t9Digits.value.isNotEmpty()) commitT9Word()
                    sendComposedMessage(screen)
                    return
                }
                if (_composeFocusRecipient.value) {
                    when (key) {
                        S40Key.SOFT_RIGHT -> {
                            if (recipientEditor.snapshot().text.isNotEmpty() || recipientEditor.hasSelection()) {
                                recipientEditor.backspace()
                                syncEditorStates()
                            } else {
                                _composeFocusRecipient.value = false
                            }
                            return
                        }
                        S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                        S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                            recipientEditor.insertText(key.label)
                            syncEditorStates()
                            return
                        }
                        S40Key.STAR -> {
                            recipientEditor.insertText("+")
                            syncEditorStates()
                            return
                        }
                        S40Key.HASH -> {
                            recipientEditor.insertText("#")
                            syncEditorStates()
                            return
                        }
                        else -> Unit
                    }
                }
            } else if (screen is S40Screen.NoteEdit) {
                when (key) {
                    S40Key.DPAD_LEFT -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        bodyEditor.moveLeft(bodyEditor.snapshot().isSelectionMode)
                        syncEditorStates()
                        return
                    }
                    S40Key.DPAD_RIGHT -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        bodyEditor.moveRight(bodyEditor.snapshot().isSelectionMode)
                        syncEditorStates()
                        return
                    }
                    S40Key.DPAD_UP -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        bodyEditor.moveUp(bodyEditor.snapshot().isSelectionMode)
                        syncEditorStates()
                        return
                    }
                    S40Key.DPAD_DOWN -> {
                        if (_t9Digits.value.isNotEmpty()) commitT9Word()
                        bodyEditor.moveDown(bodyEditor.snapshot().isSelectionMode)
                        syncEditorStates()
                        return
                    }
                    else -> Unit
                }
            }
            if (key == S40Key.SOFT_RIGHT) {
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
            if (key == S40Key.HASH) {
                commitT9Word()
                _inputMode.value = _inputMode.value.next()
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

        // Contacts List direct keypad search (all 0-9 keys, # cycles Abc/abc/ABC/123, hold # switches language)
        if (screen is S40Screen.ContactsList) {
            when (key) {
                S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
                S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                    val mode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                    _contactSearch.value = applyMultiTap(_contactSearch.value, key, mode)
                    _selectedIndex.value = 0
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
                    _contactSearch.value += if (_inputMode.value == TextInputMode.NUMERIC) "+" else " "
                    _selectedIndex.value = 0
                    return
                }
                S40Key.SOFT_RIGHT -> {
                    lastTapKey = null
                    if (_contactSearch.value.isNotEmpty()) {
                        _contactSearch.value = _contactSearch.value.dropLast(1)
                        _selectedIndex.value = 0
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

        // Keypad-only Contact Add / Edit form
        if (screen is S40Screen.ContactEdit) {
            handleContactEditKey(key)
            return
        }

        // Nokia 112 Camera viewfinder controls
        if (screen is S40Screen.CameraApp) {
            when (key) {
                S40Key.DPAD_UP -> adjustCameraZoom(0.5f)
                S40Key.DPAD_DOWN -> adjustCameraZoom(-0.5f)
                S40Key.SELECT -> triggerCameraCapture()
                S40Key.SOFT_LEFT -> activeScreenPrimaryAction?.invoke(true)
                S40Key.SOFT_RIGHT -> {
                    if (_mediaState.value.cameraCountdown > 0) {
                        cameraTimerJob?.cancel()
                        _mediaState.value = _mediaState.value.copy(cameraCountdown = 0)
                        showToast("Timer cancelled", 900L)
                    } else {
                        navigateBack()
                    }
                }
                else -> Unit
            }
            return
        }

        // Nokia 112 Photo Viewer zoom / pan / rotate / prev-next
        if (screen is S40Screen.FileDetail) {
            when (key) {
                S40Key.DPAD_UP, S40Key.STAR -> zoomViewerStep(true)
                S40Key.DPAD_DOWN, S40Key.HASH -> zoomViewerStep(false)
                S40Key.DPAD_LEFT -> {
                    if (_mediaState.value.viewerZoom > 1.0f) panViewer(60f, 0f)
                    else activeScreenDirectionAction?.invoke(key)
                }
                S40Key.DPAD_RIGHT -> {
                    if (_mediaState.value.viewerZoom > 1.0f) panViewer(-60f, 0f)
                    else activeScreenDirectionAction?.invoke(key)
                }
                S40Key.SELECT -> cycleViewerZoom()
                S40Key.SOFT_LEFT -> activeScreenPrimaryAction?.invoke(true)
                S40Key.SOFT_RIGHT -> {
                    if (_mediaState.value.viewerZoom > 1.0f) resetViewer()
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

        // Global navigation for grid/list/custom screens
        val isGridMenu = screen is S40Screen.MainMenu && settings.value.menuLayout == "grid"
        val itemCount = activeScreenItemCount?.invoke()?.coerceAtLeast(0) ?: 0
        when (key) {
            S40Key.DPAD_UP -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(12)
                    val cur = _selectedIndex.value.coerceIn(0, count - 1)
                    _selectedIndex.value = (cur - 3 + count) % count
                } else if (itemCount > 0) {
                    val cur = _selectedIndex.value.coerceIn(0, itemCount - 1)
                    _selectedIndex.value = (cur - 1 + itemCount) % itemCount
                } else {
                    _selectedIndex.value = (_selectedIndex.value - 1).coerceAtLeast(0)
                }
            }
            S40Key.DPAD_DOWN -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(12)
                    val cur = _selectedIndex.value.coerceIn(0, count - 1)
                    _selectedIndex.value = (cur + 3) % count
                } else if (itemCount > 0) {
                    val cur = _selectedIndex.value.coerceIn(0, itemCount - 1)
                    _selectedIndex.value = (cur + 1) % itemCount
                } else {
                    _selectedIndex.value = _selectedIndex.value + 1
                }
            }
            S40Key.DPAD_LEFT -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(12)
                    val cur = _selectedIndex.value.coerceIn(0, count - 1)
                    _selectedIndex.value = (cur - 1 + count) % count
                } else if (screen is S40Screen.FmRadio) {
                    tuneFm(-0.1f)
                }
                // Intentionally ignore Left on vertical lists so selection stays crisp and predictable.
            }
            S40Key.DPAD_RIGHT -> {
                if (activeScreenDirectionAction?.invoke(key) == true) return
                if (isGridMenu) {
                    val count = itemCount.coerceAtLeast(12)
                    val cur = _selectedIndex.value.coerceIn(0, count - 1)
                    _selectedIndex.value = (cur + 1) % count
                } else if (screen is S40Screen.FmRadio) {
                    tuneFm(+0.1f)
                }
                // Intentionally ignore Right on vertical lists so selection stays crisp and predictable.
            }
            S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4, S40Key.NUM_5 -> {
                if (screen is S40Screen.FmRadio) {
                    val idx = (key.label.toIntOrNull() ?: 1) - 1
                    selectFmPreset(idx)
                }
            }
            S40Key.SOFT_RIGHT -> navigateBack()
            S40Key.CALL -> navigateTo(S40Screen.CallLogList("Dialled"))
            S40Key.SOFT_LEFT, S40Key.SELECT -> activeScreenPrimaryAction?.invoke(key == S40Key.SOFT_LEFT)
            else -> Unit
        }
    }

    var activeScreenPrimaryAction: ((Boolean) -> Unit)? = null
    var activeScreenItemCount: (() -> Int)? = null
    var activeScreenDirectionAction: ((S40Key) -> Boolean)? = null

    fun onKeyRelease(key: S40Key) {
        if (key == S40Key.DPAD_UP) {
            torchHoldLocked = false
        }
        if (lastBrowserLongPressKey == key) {
            lastBrowserLongPressKey = null
            browserLongPressTicks = 0
        }
    }

    // Hardware Long-Press Shortcuts (authentic Nokia S40 behaviors!)
    fun onKeyLongPress(key: S40Key, isRepeat: Boolean = false) {
        val st = settings.value
        if (!isRepeat) {
            soundEngine.vibrate(45L, st.hapticFeedback && !st.batterySaver)
        }
        if (_bootState.value == S40BootState.OFF) {
            when (key) {
                S40Key.STAR -> startBootSequence(forceRecovery = true)
                S40Key.END_POWER -> startBootSequence()
                else -> Unit
            }
            return
        }
        if (_bootState.value == S40BootState.BOOTING && key == S40Key.STAR) {
            startBootSequence(forceRecovery = true)
            return
        }
        if (_bootState.value == S40BootState.RECOVERY || _bootState.value == S40BootState.CRASH_RECOVERY) {
            return
        }
        if (key == S40Key.END_POWER) {
            startShutdownSequence()
            return
        }
        if (_bootState.value != S40BootState.STANDBY) return

        val screen = currentScreen.value
        if (screen is S40Screen.Standby) {
            when (key) {
                S40Key.NUM_0 -> {
                    showToast("Launching Web...")
                    navigateTo(S40Screen.WebBrowserView(settings.value.browserHome))
                }
                S40Key.HASH -> {
                    val cur = settings.value.activeProfile
                    val next = if (cur == S40ProfileId.SILENT) S40ProfileId.GENERAL else S40ProfileId.SILENT
                    setSetting("active_profile", next.id)
                    showToast(if (next == S40ProfileId.SILENT) "Silent profile activated" else "General profile activated")
                }
                S40Key.STAR -> {
                    if (_keyguardLocked.value) {
                        unlockKeypadWithSecurityCheck()
                    } else {
                        _keyguardLocked.value = true
                        showToast("Keypad locked")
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
                S40Key.CALL -> navigateTo(S40Screen.CallLogList("Dialled"))
                S40Key.DPAD_UP -> {
                    if (!isRepeat && !torchHoldLocked) {
                        torchHoldLocked = true
                        lastTorchLongPressMs = System.currentTimeMillis()
                        toggleFlashlight()
                    }
                }
                else -> Unit
            }
        } else if (
            screen is S40Screen.MessageCompose ||
            screen is S40Screen.NoteEdit ||
            screen is S40Screen.ContactsList ||
            screen is S40Screen.ContactEdit
        ) {
            when (key) {
                S40Key.HASH -> {
                    lastTapKey = null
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
        } else if (screen is S40Screen.WebBrowserView) {
            val nextTick = if (lastBrowserLongPressKey == key) (browserLongPressTicks + 1).coerceAtMost(8) else 1
            lastBrowserLongPressKey = key
            browserLongPressTicks = nextTick
            handleBrowserPageKey(key = key, isLongPress = true, repeatTicks = nextTick)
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
        val mode = _inputMode.value
        if (mode == TextInputMode.T9_LOWER) {
            if (key == S40Key.NUM_0) {
                commitT9Word()
                bodyEditor.insertText(" ")
                syncEditorStates()
                return
            }
            if (key == S40Key.NUM_1) {
                commitT9Word()
                bodyEditor.insertText(".")
                syncEditorStates()
                return
            }
            val nextDigits = _t9Digits.value + key.label
            val cands = InputEngine.getT9Candidates(nextDigits)
            _t9Digits.value = nextDigits
            _t9Candidates.value = cands
            _t9CandidateIdx.value = 0
            return
        }

        val now = System.currentTimeMillis()
        val sameKey = (key == lastTapKey) && (now - lastTapTime < 900L) && mode != TextInputMode.NUMERIC
        val tapCount = if (sameKey) lastTapCount + 1 else 0
        val ch = InputEngine.charForMultiTap(key, tapCount, mode, effectiveWritingLanguage()) ?: return
        bodyEditor.applyComposingText(ch.toString(), replacePreviousComposing = sameKey)
        syncEditorStates()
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
        bodyEditor.insertText(word)
        syncEditorStates()
        _t9Digits.value = ""
        _t9Candidates.value = emptyList()
        _t9CandidateIdx.value = 0
    }

    fun insertSymbol(sym: String) {
        commitT9Word()
        bodyEditor.insertText(sym)
        syncEditorStates()
    }

    private fun openSymbolPicker() {
        setContextMenu(
            InputEngine.commonSymbols.take(12).map { sym ->
                ContextOption("sym_$sym", "Insert '$sym'") { insertSymbol(sym) }
            }
        )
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
            "files" -> navigateTo(S40Screen.FileManagerHome)
            "games" -> navigateTo(S40Screen.ApplicationsHome)
            "apps" -> navigateTo(S40Screen.ApplicationsHome)
            "calendar" -> navigateTo(S40Screen.CalendarMonth)
            "music" -> navigateTo(S40Screen.MusicPlayer)
            "radio" -> navigateTo(S40Screen.FmRadio)
            "browser" -> navigateTo(S40Screen.WebBrowserView(settings.value.browserHome))
            "alarms" -> navigateTo(S40Screen.AlarmClock)
            "calculator" -> navigateTo(S40Screen.Calculator)
            "notes" -> navigateTo(S40Screen.NotesList)
            "bluetooth" -> navigateTo(S40Screen.BluetoothManager)
            "profiles" -> navigateTo(S40Screen.ProfilesList)
            "dual_sim" -> navigateTo(S40Screen.DualSimSettings)
            "flashlight" -> toggleFlashlight()
            else -> navigateTo(S40Screen.GoToShortcuts)
        }
    }

    private fun unlockKeypadWithSecurityCheck() {
        val st = settings.value
        if (st.securityKeyguard) {
            showDialog(S40Dialog("Security keyguard", "Enter security code:", isInput = true, inputLabel = "Code", inputInitial = "", onConfirmText = { entered ->
                if (entered == settings.value.securityCode) {
                    _keyguardLocked.value = false
                    showToast("Keypad unlocked")
                } else {
                    soundEngine.playWarningTone(settings.value.isSilent, settings.value.effectiveWarningTones)
                    showToast("Wrong security code")
                }
            }))
        } else {
            _keyguardLocked.value = false
            showToast("Keypad unlocked")
        }
    }

    // Calls (enforces Flight Mode, Call Barring, Fixed Dialling, Dual SIM & Caller ID)
    fun placeCall(number: String, knownName: String? = null, explicitSim: String? = null) {
        val st = settings.value
        if (st.flightMode) {
            showDialog(S40Dialog("Flight mode", "Turn off Flight mode to place calls?", isConfirm = true, onConfirm = {
                setSetting("flight_mode", "false")
            }))
            return
        }
        if (st.callBarring) {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Outgoing calls barred")
            return
        }
        val cleanNum = number.replace(" ", "")
        if (st.fixedDialling) {
            val isEmergency = cleanNum in listOf("112", "911", "100", "121")
            val inContacts = contacts.value.any { it.phone.replace(" ", "") == cleanNum }
            if (!isEmergency && !inContacts) {
                soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
                showToast("Fixed dialling: number not allowed")
                return
            }
        }
        val chosenSim = when {
            explicitSim != null -> explicitSim
            st.dualSimMode == "SIM 1 only" -> st.sim1Name
            st.dualSimMode == "SIM 2 only" -> st.sim2Name
            st.defaultCallSim == "SIM 1" -> st.sim1Name
            st.defaultCallSim == "SIM 2" -> st.sim2Name
            else -> {
                setContextMenu(
                    listOf(
                        ContextOption("sim1", "Call via ${st.sim1Name}") { placeCall(number, knownName, st.sim1Name) },
                        ContextOption("sim2", "Call via ${st.sim2Name}") { placeCall(number, knownName, st.sim2Name) }
                    )
                )
                return
            }
        }
        val name = knownName ?: contacts.value.find {
            it.phone.replace(" ", "") == cleanNum
        }?.name ?: number
        val notes = listOfNotNull(
            if (st.voiceClarity) "HD Voice" else null,
            if (st.callDivert) "Divert" else null,
            if (st.autoRedial) "Auto redial" else null
        ).joinToString(" • ")
        _dialBuffer.value = ""
        _inCall.value = InCallState(
            number = number,
            contactName = name,
            isConnected = false,
            simSlot = chosenSim,
            callerIdHidden = st.callerId == "No",
            statusNote = notes
        )
        viewModelScope.launch {
            delay(1400L)
            val cur = _inCall.value
            if (cur != null && cur.number == number) {
                _inCall.value = cur.copy(isConnected = true)
            }
        }
    }

    fun endCall() {
        val call = _inCall.value ?: return
        _inCall.value = null
        viewModelScope.launch {
            repository.addCallLog(
                CallLogEntity(
                    name = call.contactName,
                    number = call.number,
                    type = "DIALLED",
                    durationSeconds = call.durationSeconds
                )
            )
            repository.setSetting("last_call_sec", call.durationSeconds.toString())
            repository.setSetting("total_dialled_sec", (settings.value.totalDialledSec + call.durationSeconds).toString())
        }
        if (settings.value.summaryAfterCall) {
            showToast("Call ended • ${formatDuration(call.durationSeconds)}")
        }
    }

    private fun openDialerOptions() {
        val num = _dialBuffer.value
        setContextMenu(
            listOf(
                ContextOption("call", "Call $num") { placeCall(num) },
                ContextOption("sms", "Send message") {
                    _dialBuffer.value = ""
                    navigateTo(S40Screen.MessageCompose("SMS", initialRecipient = num))
                },
                ContextOption("save", "Save to contacts") {
                    viewModelScope.launch {
                        repository.saveContact(ContactEntity(name = "New Contact", phone = num))
                        showToast("Saved $num")
                    }
                }
            )
        )
    }

    // Messaging actions (authentic Nokia S40 two-step flow + Dual SIM & Flight Mode check)
    fun sendComposedMessage(screen: S40Screen.MessageCompose) {
        val body = _textBuffer.value.trim()
        if (body.isEmpty()) {
            showToast("Empty message")
            return
        }
        val to = _composeRecipient.value.trim()
        if (to.isEmpty()) {
            // Classic Nokia behaviour: ask "Send to" (Enter number / Contacts) before sending
            navigateTo(S40Screen.MessageSendTo(screen.type))
            return
        }
        sendMessageToRecipient(screen.type, to, popTwice = false)
    }

    fun sendMessageToRecipient(type: String, recipient: String, popTwice: Boolean = true, explicitSim: String? = null) {
        val body = _textBuffer.value.trim()
        val to = recipient.trim()
        if (body.isEmpty()) {
            showToast("Empty message")
            return
        }
        if (to.isEmpty()) {
            showToast("Enter number or contact")
            return
        }
        val st = settings.value
        if (st.flightMode && type == "SMS") {
            soundEngine.playWarningTone(st.isSilent, st.effectiveWarningTones)
            showToast("Turn off Flight mode to send SMS")
            return
        }
        val chosenSim = when {
            type != "SMS" -> st.sim1Name
            explicitSim != null -> explicitSim
            st.dualSimMode == "SIM 1 only" -> st.sim1Name
            st.dualSimMode == "SIM 2 only" -> st.sim2Name
            st.defaultSmsSim == "SIM 1" -> st.sim1Name
            st.defaultSmsSim == "SIM 2" -> st.sim2Name
            else -> {
                setContextMenu(
                    listOf(
                        ContextOption("sms_sim1", "Send via ${st.sim1Name}") {
                            sendMessageToRecipient(type, recipient, popTwice, st.sim1Name)
                        },
                        ContextOption("sms_sim2", "Send via ${st.sim2Name}") {
                            sendMessageToRecipient(type, recipient, popTwice, st.sim2Name)
                        }
                    )
                )
                return
            }
        }
        viewModelScope.launch {
            val folder = when (type) {
                "EMAIL" -> "EMAIL"
                "IM" -> "IM"
                else -> "SENT"
            }
            repository.sendMessage(
                MessageEntity(
                    folder = folder,
                    senderOrRecipient = to,
                    subject = if (type == "EMAIL") "Re: S40 Mail" else chosenSim,
                    body = body,
                    isRead = true,
                    type = type
                )
            )
            if (st.smsDeliveryReports && type == "SMS") {
                soundEngine.playSmsAlert(st.isSilent, st.effectiveVibrate && !st.batterySaver, st.effectiveMessageTone)
                showToast("Sent ($chosenSim) • Report OK")
            } else {
                showToast("Message sent ($chosenSim)")
            }
            _textBuffer.value = ""
            _composeRecipient.value = ""
            _composeFocusRecipient.value = false
            if (popTwice && _backstack.value.size >= 3) {
                // Pop both SendTo and MessageCompose screens back to Messaging / Inbox
                _contextMenu.value = emptyList()
                _backstack.value = _backstack.value.dropLast(2)
                repeat(2) {
                    if (_selectionHistory.size > 1) _selectionHistory.removeAt(_selectionHistory.lastIndex)
                }
                _selectedIndex.value = _selectionHistory.lastOrNull() ?: 0
            } else {
                navigateBack()
            }
        }
    }

    fun saveMessageAsDraft(type: String = "SMS") {
        val body = _textBuffer.value.trim()
        if (body.isEmpty()) {
            showToast("Message is empty")
            return
        }
        viewModelScope.launch {
            repository.sendMessage(
                MessageEntity(
                    folder = "DRAFTS",
                    senderOrRecipient = _composeRecipient.value.trim(),
                    body = body,
                    isRead = true,
                    type = type
                )
            )
            _textBuffer.value = ""
            _composeRecipient.value = ""
            showToast("Saved to Drafts")
            navigateBack()
        }
    }

    fun saveMessageToSaved(type: String = "SMS") {
        val body = _textBuffer.value.trim()
        if (body.isEmpty()) {
            showToast("Message is empty")
            return
        }
        viewModelScope.launch {
            repository.sendMessage(
                MessageEntity(
                    folder = "SAVED",
                    senderOrRecipient = _composeRecipient.value.trim(),
                    body = body,
                    isRead = true,
                    type = type
                )
            )
            _textBuffer.value = ""
            _composeRecipient.value = ""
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

    private fun cycleGroup(cur: String): String = when (cur) {
        "Family" -> "Friends"
        "Friends" -> "Work"
        else -> "Family"
    }

    fun handleContactEditKey(key: S40Key) {
        val d = _contactEditDraft.value
        val field = d.focusedField
        when (key) {
            S40Key.DPAD_UP -> {
                lastTapKey = null
                _contactEditDraft.value = d.copy(focusedField = (field - 1 + 6) % 6)
            }
            S40Key.DPAD_DOWN -> {
                lastTapKey = null
                _contactEditDraft.value = d.copy(focusedField = (field + 1) % 6)
            }
            S40Key.DPAD_LEFT, S40Key.DPAD_RIGHT -> {
                if (field == 3) _contactEditDraft.value = d.copy(group = cycleGroup(d.group))
                else if (field == 4) _contactEditDraft.value = d.copy(storage = if (d.storage == "Phone") "SIM" else "Phone")
            }
            S40Key.HASH -> {
                lastTapKey = null
                _inputMode.value = _inputMode.value.next()
            }
            S40Key.STAR -> {
                when (field) {
                    1 -> _contactEditDraft.value = d.copy(phone = d.phone + "+")
                    2 -> {
                        val nextCh = if (d.email.endsWith("@")) "." else "@"
                        _contactEditDraft.value = d.copy(email = if (d.email.endsWith("@")) d.email.dropLast(1) + "." else d.email + nextCh)
                    }
                    0 -> {
                        val ch = if (_inputMode.value == TextInputMode.NUMERIC) "+" else " "
                        _contactEditDraft.value = d.copy(name = d.name + ch)
                    }
                }
            }
            S40Key.NUM_0, S40Key.NUM_1, S40Key.NUM_2, S40Key.NUM_3, S40Key.NUM_4,
            S40Key.NUM_5, S40Key.NUM_6, S40Key.NUM_7, S40Key.NUM_8, S40Key.NUM_9 -> {
                val effectiveMode = if (_inputMode.value == TextInputMode.T9_LOWER) TextInputMode.ABC_LOWER else _inputMode.value
                when (field) {
                    0 -> {
                        val nextName = applyMultiTap(d.name, key, if (d.name.isEmpty() && effectiveMode == TextInputMode.ABC_LOWER) TextInputMode.ABC_TITLE else effectiveMode)
                        _contactEditDraft.value = d.copy(name = nextName)
                    }
                    1 -> _contactEditDraft.value = d.copy(phone = d.phone + key.label)
                    2 -> {
                        val nextEmail = applyMultiTap(d.email, key, TextInputMode.ABC_LOWER)
                        _contactEditDraft.value = d.copy(email = nextEmail)
                    }
                }
            }
            S40Key.SOFT_RIGHT -> {
                lastTapKey = null
                when {
                    field == 0 && d.name.isNotEmpty() -> _contactEditDraft.value = d.copy(name = d.name.dropLast(1))
                    field == 1 && d.phone.isNotEmpty() -> _contactEditDraft.value = d.copy(phone = d.phone.dropLast(1))
                    field == 2 && d.email.isNotEmpty() -> _contactEditDraft.value = d.copy(email = d.email.dropLast(1))
                    else -> navigateBack()
                }
            }
            S40Key.SOFT_LEFT -> commitContactEdit()
            S40Key.SELECT -> {
                when (field) {
                    3 -> _contactEditDraft.value = d.copy(group = cycleGroup(d.group))
                    4 -> _contactEditDraft.value = d.copy(storage = if (d.storage == "Phone") "SIM" else "Phone")
                    5 -> commitContactEdit()
                    else -> _contactEditDraft.value = d.copy(focusedField = (field + 1) % 6)
                }
            }
            else -> Unit
        }
    }

    fun commitContactEdit() {
        val d = _contactEditDraft.value
        if (d.name.isBlank() || d.phone.isBlank()) {
            showToast("Enter name and number")
            return
        }
        val existing = d.id?.let { id -> contacts.value.find { it.id == id } }
        val entity = (existing ?: ContactEntity(name = d.name.trim(), phone = d.phone.trim())).copy(
            name = d.name.trim(),
            phone = d.phone.trim(),
            email = d.email.trim(),
            groupName = d.group,
            storage = d.storage
        )
        saveContact(entity)
    }

    fun saveContact(contact: ContactEntity) = viewModelScope.launch {
        repository.saveContact(contact)
        showToast("Contact saved")
        navigateBack()
    }
    fun copyContactToOtherStorage(contact: ContactEntity) = viewModelScope.launch {
        val target = if (contact.storage == "Phone") "SIM" else "Phone"
        repository.saveContact(contact.copy(id = 0, storage = target))
        showToast("Copied to $target")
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

    // Call Register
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


    fun toggleWifiHotspot() {
        val next = !settings.value.wifiHotspotOn
        if (next && settings.value.flightMode) {
            showToast("Turn off Flight mode first")
            return
        }
        setSetting("wifi_hotspot_on", next.toString())
        if (next) {
            setSetting("wifi_hotspot_clients", "1")
            showToast("Hotspot active (virtual)")
        } else {
            setSetting("wifi_hotspot_clients", "0")
            showToast("Hotspot stopped")
        }
    }

    fun cycleHotspotSecurity() {
        val modes = listOf("WPA2-PSK", "WPA-PSK", "Open")
        val next = modes[(modes.indexOf(settings.value.wifiHotspotSecurity) + 1) % modes.size]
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
        _browserCursorX.value = nx.coerceIn(0.04f, 0.96f)
        _browserCursorY.value = ny.coerceIn(0.06f, 0.94f)
    }
    fun triggerBrowserClick() { _browserClickEvent.value += 1 }

    fun handleBrowserPageKey(key: S40Key, isLongPress: Boolean, repeatTicks: Int) {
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
                        showDialog(
                            S40Dialog(
                                title = ptr.hoveredLabel.ifBlank { "Web field" },
                                message = "Enter text for selected input:",
                                isInput = true,
                                inputLabel = "Text",
                                inputInitial = "",
                                onConfirmText = { textVal ->
                                    _browserInjectTextEvent.value = (_browserInjectTextEvent.value.first + 1) to textVal
                                    showToast("Entered: ${textVal.take(18)}", 900L)
                                }
                            )
                        )
                    } else {
                        _browserClickEvent.value += 1
                    }
                    return
                }
                else -> Unit
            }
        }

        val cmd = NokiaBrowserFacade.dispatchPageKey(key, isLongPress, repeatTicks)
        when (cmd.type) {
            BrowserCommandType.OPEN_OPTIONS -> activeScreenPrimaryAction?.invoke(true)
            BrowserCommandType.GO_BACK -> {
                if (ptr.isVisible) {
                    NokiaBrowserFacade.setPointerMode(false)
                    showToast("Scroll mode", 800L)
                } else if (NokiaBrowserFacade.pageInfo.value.isLoading) {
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
                    showDialog(
                        S40Dialog(
                            title = focused.label.ifBlank { "Web field" },
                            message = "Enter text for selected input:",
                            isInput = true,
                            inputLabel = "Text",
                            inputInitial = "",
                            onConfirmText = { textVal ->
                                _browserInjectTextEvent.value = (_browserInjectTextEvent.value.first + 1) to textVal
                                showToast("Entered: ${textVal.take(18)}", 900L)
                            }
                        )
                    )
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
                    _browserCursorX.value = (hl.normX + hl.normW * 0.5f).coerceIn(0.04f, 0.96f)
                    _browserCursorY.value = (hl.normY + hl.normH * 0.5f).coerceIn(0.06f, 0.94f)
                }
            }
            BrowserCommandType.SCROLL_BY -> {
                _browserScrollDelta.value = Triple(_browserScrollDelta.value.first + 1, cmd.scrollDx, cmd.scrollDy)
            }
            BrowserCommandType.SCROLL_TOP -> triggerBrowserScrollEdge(false)
            BrowserCommandType.SCROLL_BOTTOM -> triggerBrowserScrollEdge(true)
            BrowserCommandType.OPEN_URL_BAR -> openBrowserAddressBar(_browserUrl.value)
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
                    _selectedIndex.value = if (key == S40Key.DPAD_UP) (cur - 1 + count) % count else (cur + 1) % count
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
        navigateTo(S40Screen.BrowserAddressBar(initialText))
    }

    fun clearBrowserAddressEditor() {
        browserInputAdapter.resetTap()
        _browserAddressEditor.value = BrowserAddressEditorState()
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

    fun recordBrowserDownload(fileName: String, url: String, mimeType: String, sizeBytes: Long) = viewModelScope.launch {
        val safeName = fileName.ifBlank { "download.bin" }
        val safeMime = mimeType.ifBlank { "application/octet-stream" }
        val lower = url.trim().lowercase(Locale.US)
        if (!lower.startsWith("https://")) {
            repository.insertBrowserDownload(
                BrowserDownloadEntity(
                    fileName = safeName,
                    url = url,
                    mimeType = safeMime,
                    sizeBytes = sizeBytes.coerceAtLeast(0L),
                    status = "Blocked (non-HTTPS)"
                )
            )
            showToast("Download blocked: HTTPS required")
            return@launch
        }
        val ctx = getApplication<Application>()
        showToast("Downloading $safeName...", 1200L)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val client = okhttp3.OkHttpClient.Builder()
                    .followRedirects(true)
                    .followSslRedirects(false)
                    .build()
                val req = okhttp3.Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body ?: return@use null
                    val resolvedMime = body.contentType()?.toString()?.substringBefore(';') ?: safeMime
                    val folder = FileStorageEngine.inferFolder(safeName, resolvedMime)
                    val dir = FileStorageEngine.folderDir(ctx, folder)
                    val dest = java.io.File(dir, safeName.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
                    val maxBytes = 25L * 1024L * 1024L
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
                                    return@use null
                                }
                                output.write(buf, 0, read)
                            }
                        }
                    }
                    Triple(dest, folder, resolvedMime)
                }
            }.getOrNull()
        }
        if (result == null) {
            repository.insertBrowserDownload(
                BrowserDownloadEntity(
                    fileName = safeName,
                    url = url,
                    mimeType = safeMime,
                    sizeBytes = sizeBytes.coerceAtLeast(0L),
                    status = "Failed"
                )
            )
            showToast("Download failed: $safeName")
            return@launch
        }
        val (savedFile, folder, finalMime) = result
        val actualBytes = savedFile.length().coerceAtLeast(0L)
        val kb = ((actualBytes + 1023L) / 1024L).toInt().coerceAtLeast(1)
        repository.addFile(
            FileItemEntity(
                name = savedFile.name,
                folder = folder,
                storage = "Phone",
                mimeType = finalMime,
                sizeKb = kb,
                resourceKey = savedFile.absolutePath,
                contentText = ""
            )
        )
        repository.insertBrowserDownload(
            BrowserDownloadEntity(
                fileName = savedFile.name,
                url = url,
                mimeType = finalMime,
                sizeBytes = actualBytes,
                status = "Completed"
            )
        )
        showToast("Downloaded ${savedFile.name}")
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
        val parts = hhmm.trim().split(':', '.')
        val h = parts.getOrNull(0)?.toIntOrNull()
        val m = parts.getOrNull(1)?.toIntOrNull()
        if (h == null || m == null || h !in 0..23 || m !in 0..59) {
            showToast("Use HH:mm format")
            return
        }
        val tz = runCatching { java.util.TimeZone.getTimeZone(settings.value.timeZone) }.getOrNull() ?: java.util.TimeZone.getDefault()
        val cal = java.util.Calendar.getInstance(tz)
        val sysMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val targetMin = h * 60 + m
        val diff = (targetMin - sysMin).toLong()
        setSetting("auto_time_update", "false")
        setSetting("clock_offset_min", diff.toString())
        showToast("Time updated to ${String.format(java.util.Locale.US, "%02d:%02d", h, m)}")
    }

    fun clearBrowserCache() {
        runCatching {
            android.webkit.WebStorage.getInstance().deleteAllData()
            android.webkit.CookieManager.getInstance().removeAllCookies(null)
            android.webkit.CookieManager.getInstance().flush()
        }
        setSetting("packet_data_kb", "0")
        showToast("Browser cache & cookies cleared")
    }

    fun restoreFactorySettings() = viewModelScope.launch {
        val ctx = getApplication<Application>()
        BootCrashManager.setFastBootPreferred(ctx, false)
        BootCrashManager.setCrashRecoveryPreferred(ctx, true)
        BootCrashManager.clearCrashState(ctx)
        repository.resetFactorySettings()
        _writingLanguage.value = null
        _standbyFocusIdx.value = -1
        _backstack.value = listOf(S40Screen.Standby)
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
        _writingLanguage.value = null
        _standbyFocusIdx.value = -1
        _contactSearch.value = ""
        _textBuffer.value = ""
        _dialBuffer.value = ""
        _backstack.value = listOf(S40Screen.Standby)
        showToast("All data erased")
        startBootSequence(ignoreCrashOnce = true, forceFastBoot = false)
    }

    fun toggleBluetoothDevicePair(name: String) {
        _btDevices.value = _btDevices.value.map {
            if (it.name == name) it.copy(paired = !it.paired) else it
        }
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
            showToast("Import failed")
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
            val jadText = withContext(Dispatchers.IO) { runCatching { imported.file.readText() }.getOrDefault("") }
            installCustomJad(imported.file.nameWithoutExtension, "Unknown", "1.0", jadText)
        } else if (onImported == null) {
            showToast("Imported ${imported.displayName}")
        }
    }

    fun createGalleryFolderFile(name: String, folder: String, storage: String = "Phone", content: String = "") =
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val safeName = if (name.contains('.')) name else "$name.txt"
            val diskFile = withContext(Dispatchers.IO) {
                FileStorageEngine.writeTextFile(ctx, folder, safeName, content)
            }
            val kb = ((diskFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
            repository.addFile(
                FileItemEntity(
                    name = diskFile.name,
                    folder = folder,
                    storage = storage,
                    mimeType = "text/plain",
                    sizeKb = kb,
                    resourceKey = diskFile.absolutePath,
                    contentText = content
                )
            )
            showToast("Saved ${diskFile.name}")
        }

    fun renameFile(file: FileItemEntity, newName: String) = viewModelScope.launch {
        val updatedPath = if (FileStorageEngine.isRealFilePath(file.resourceKey)) {
            withContext(Dispatchers.IO) { FileStorageEngine.renameFileOnDisk(file.resourceKey, newName)?.absolutePath }
        } else null
        repository.updateFile(
            file.copy(
                name = if (updatedPath != null) File(updatedPath).name else newName,
                resourceKey = updatedPath ?: file.resourceKey
            )
        )
        showToast("Renamed")
    }

    fun moveFile(file: FileItemEntity, targetStorage: String) = viewModelScope.launch {
        repository.updateFile(file.copy(storage = targetStorage))
        showToast("Moved to $targetStorage")
    }

    fun copyFile(file: FileItemEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val copied = if (FileStorageEngine.isRealFilePath(file.resourceKey)) {
            withContext(Dispatchers.IO) {
                FileStorageEngine.copyFileOnDisk(ctx, file.resourceKey, file.folder, "Copy_${file.name}")
            }
        } else null
        repository.addFile(
            file.copy(
                id = 0,
                name = copied?.name ?: "Copy_${file.name}",
                resourceKey = copied?.absolutePath ?: file.resourceKey,
                createdAt = System.currentTimeMillis()
            )
        )
        showToast("Copied")
    }

    fun deleteFile(file: FileItemEntity) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            FileStorageEngine.deleteFileOnDisk(file.resourceKey)
        }
        repository.deleteFile(file)
        showToast("Deleted")
    }

    // Media
    fun toggleMusicPlay() {
        val m = _mediaState.value
        val musicFiles = files.value.filter { it.folder == "Music" }
        if (m.isPlaying) {
            soundEngine.stopMelody()
            _mediaState.value = m.copy(isPlaying = false)
        } else {
            val key = musicFiles.getOrNull(m.trackIdx)?.resourceKey ?: "synth_beat"
            soundEngine.playMusicPreview(key)
            _mediaState.value = m.copy(isPlaying = true, fmPlaying = false)
        }
    }
    fun nextMusicTrack(delta: Int = 1) {
        val musicFiles = files.value.filter { it.folder == "Music" }
        if (musicFiles.isEmpty()) return
        val m = _mediaState.value
        val next = (m.trackIdx + delta + musicFiles.size) % musicFiles.size
        _mediaState.value = m.copy(trackIdx = next)
        if (m.isPlaying) soundEngine.playMusicPreview(musicFiles[next].resourceKey)
    }
    fun toggleRepeat() { _mediaState.value = _mediaState.value.copy(repeatOn = !_mediaState.value.repeatOn) }
    fun toggleShuffle() { _mediaState.value = _mediaState.value.copy(shuffleOn = !_mediaState.value.shuffleOn) }
    fun setEqualizer(preset: String) {
        _mediaState.value = _mediaState.value.copy(equalizerPreset = preset)
        showToast("EQ: $preset")
    }
    fun toggleStereoWidening() {
        val next = !_mediaState.value.stereoWidening
        _mediaState.value = _mediaState.value.copy(stereoWidening = next)
        showToast("Stereo widening ${if (next) "ON" else "OFF"}")
    }
    fun toggleFmRadio() {
        val m = _mediaState.value
        if (m.fmPlaying) {
            soundEngine.stopMelody()
            _mediaState.value = m.copy(fmPlaying = false)
        } else {
            soundEngine.playMusicPreview("synth_nordic")
            _mediaState.value = m.copy(fmPlaying = true, isPlaying = false)
        }
    }
    fun tuneFm(delta: Float) {
        val next = ((_mediaState.value.fmFrequency + delta).coerceIn(87.5f, 108.0f) * 10f).toInt() / 10f
        _mediaState.value = _mediaState.value.copy(fmFrequency = next)
    }
    fun saveFmPreset() {
        val freq = _mediaState.value.fmFrequency
        if (freq !in _mediaState.value.fmPresets) {
            _mediaState.value = _mediaState.value.copy(fmPresets = (_mediaState.value.fmPresets + freq).sorted())
            showToast("Saved $freq MHz")
        } else {
            showToast("$freq MHz already saved")
        }
    }
    fun selectFmPreset(index: Int) {
        val list = _mediaState.value.fmPresets
        val freq = list.getOrNull(index) ?: return
        _mediaState.value = _mediaState.value.copy(fmFrequency = freq)
        showToast("Station ${index + 1}: $freq MHz", 900L)
    }
    fun toggleFmLoudspeaker() {
        val next = !_mediaState.value.fmLoudspeaker
        _mediaState.value = _mediaState.value.copy(fmLoudspeaker = next)
        showToast(if (next) "Loudspeaker on" else "Headset audio")
    }
    fun toggleFlashlight() {
        setFlashlight(enabled = !_torchEnabled.value, silent = false)
    }
    fun setFlashlight(enabled: Boolean, silent: Boolean = false) {
        NokiaNativeBridge.setTorch(enabled)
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
    fun adjustCameraZoom(delta: Float) {
        val next = (_mediaState.value.cameraZoom + delta).coerceIn(1.0f, 4.0f)
        _mediaState.value = _mediaState.value.copy(cameraZoom = next)
    }

    fun cycleCameraQuality() {
        val opts = listOf("High", "Normal", "Basic")
        val cur = _mediaState.value.cameraQuality
        _mediaState.value = _mediaState.value.copy(cameraQuality = opts[(opts.indexOf(cur) + 1) % opts.size])
    }

    fun cycleCameraSize() {
        val opts = listOf("VGA 640×480", "QVGA 320×240", "QQVGA 160×120")
        val cur = _mediaState.value.cameraSize
        _mediaState.value = _mediaState.value.copy(cameraSize = opts[(opts.indexOf(cur) + 1) % opts.size])
    }

    fun cycleCameraFilter() {
        val opts = listOf("Normal", "Greyscale", "Sepia", "Negative")
        val cur = _mediaState.value.cameraFilter
        _mediaState.value = _mediaState.value.copy(cameraFilter = opts[(opts.indexOf(cur) + 1) % opts.size])
    }

    fun cycleCameraTimer() {
        val opts = listOf(0, 3, 5, 10)
        val cur = _mediaState.value.cameraTimerSec
        _mediaState.value = _mediaState.value.copy(cameraTimerSec = opts[(opts.indexOf(cur) + 1) % opts.size])
    }

    fun cycleCameraWhiteBalance() {
        val opts = listOf("Auto", "Daylight", "Tungsten", "Fluorescent")
        val cur = _mediaState.value.cameraWhiteBalance
        _mediaState.value = _mediaState.value.copy(cameraWhiteBalance = opts[(opts.indexOf(cur) + 1) % opts.size])
    }

    fun toggleCameraNightMode() {
        _mediaState.value = _mediaState.value.copy(cameraNightMode = !_mediaState.value.cameraNightMode)
    }

    fun toggleCameraSounds() {
        _mediaState.value = _mediaState.value.copy(cameraSounds = !_mediaState.value.cameraSounds)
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
        _mediaState.value = _mediaState.value.copy(
            viewerZoom = next,
            viewerPanX = if (next == 1.0f) 0f else _mediaState.value.viewerPanX,
            viewerPanY = if (next == 1.0f) 0f else _mediaState.value.viewerPanY
        )
    }

    fun cycleViewerZoom() {
        val cur = _mediaState.value.viewerZoom
        if (cur >= 3.9f) resetViewer() else zoomViewerStep(true)
    }

    fun panViewer(dx: Float, dy: Float) {
        val maxPan = (_mediaState.value.viewerZoom - 1.0f) * 140f
        _mediaState.value = _mediaState.value.copy(
            viewerPanX = (_mediaState.value.viewerPanX + dx).coerceIn(-maxPan, maxPan),
            viewerPanY = (_mediaState.value.viewerPanY + dy).coerceIn(-maxPan, maxPan)
        )
    }

    fun rotateViewer() {
        val next = (_mediaState.value.viewerRotation + 90f) % 360f
        _mediaState.value = _mediaState.value.copy(viewerRotation = next)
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
    fun toggleVoiceRecord() {
        val m = _mediaState.value
        if (m.recordingVoice) {
            val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
            _mediaState.value = m.copy(recordingVoice = false, recordingSeconds = 0)
            createGalleryFolderFile("Memo_$stamp.amr", "Recordings", "Phone", "Voice recording (${m.recordingSeconds}s)")
        } else {
            _mediaState.value = m.copy(recordingVoice = true, recordingSeconds = 0)
        }
    }

    // Organizer actions
    fun saveAlarm(alarm: AlarmEntity) = viewModelScope.launch { repository.saveAlarm(alarm) }
    fun deleteAlarm(alarm: AlarmEntity) = viewModelScope.launch { repository.deleteAlarm(alarm) }
    fun stopRingingAlarm() {
        soundEngine.stopMelody()
        _ringingAlarm.value = null
        showToast("Alarm dismissed")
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
        repository.saveNote(note)
        showToast("Note saved")
    }
    fun deleteNote(note: NoteEntity) = viewModelScope.launch {
        repository.deleteNote(note)
        showToast("Note deleted")
    }
    fun selectCalDay(day: Int) { _organizerState.value = _organizerState.value.copy(selectedCalDay = day) }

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
                val base = if (org.calcFresh || org.calcDisplay == "0") "" else org.calcDisplay
                if (digit == "." && "." in base) return
                _organizerState.value = org.copy(
                    calcDisplay = (if (base.isEmpty() && digit == ".") "0." else base + digit).take(12),
                    calcFresh = false
                )
            }
            key == S40Key.DPAD_UP -> setCalcOp("+")
            key == S40Key.DPAD_DOWN -> setCalcOp("-")
            key == S40Key.DPAD_RIGHT -> setCalcOp("×")
            S40Key.DPAD_LEFT == key -> setCalcOp("÷")
            key == S40Key.SELECT -> evalCalc()
            key == S40Key.SOFT_RIGHT -> _organizerState.value = org.copy(calcDisplay = "0", calcPrev = null, calcOp = null, calcFresh = true)
            key == S40Key.SOFT_LEFT -> setContextMenu(
                listOf("+", "-", "×", "÷").map { op ->
                    ContextOption("op_$op", "Operator ($op)") { setCalcOp(op) }
                } + ContextOption("clear", "Clear all") {
                    _organizerState.value = org.copy(calcDisplay = "0", calcPrev = null, calcOp = null, calcFresh = true)
                }
            )
            key == S40Key.HASH -> evalCalc()
        }
    }

    fun setCalcOp(op: String) {
        val org = _organizerState.value
        val curVal = org.calcDisplay.toDoubleOrNull() ?: 0.0
        _organizerState.value = org.copy(calcPrev = curVal, calcOp = op, calcFresh = true)
    }

    fun evalCalc() {
        val org = _organizerState.value
        val a = org.calcPrev ?: return
        val b = org.calcDisplay.toDoubleOrNull() ?: 0.0
        val res = when (org.calcOp) {
            "+" -> a + b
            "-" -> a - b
            "×" -> a * b
            "÷" -> if (b == 0.0) Double.NaN else a / b
            else -> b
        }
        val formatted = if (res.isNaN()) "Error" else if (res % 1.0 == 0.0) res.toLong().toString() else String.format(Locale.US, "%.4f", res).trimEnd('0').trimEnd('.')
        _organizerState.value = org.copy(calcDisplay = formatted, calcPrev = null, calcOp = null, calcFresh = true)
    }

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
                delay(240L)
                j2meRuntime.tick()
            }
        }
    }

    private fun openJ2meOptions(appId: String) {
        val curMode = NokiaScaleMode.fromId(settings.value.gameScaleMode)
        val curProfile = NokiaDisplayProfile.fromId(settings.value.displayResProfile)
        setContextMenu(
            buildList {
                add(ContextOption("scale", "Scale: ${curMode.label}") {
                    val next = NokiaScaleMode.next(curMode)
                    setSetting("game_scale_mode", next.id)
                    showToast("Scale: ${next.label}")
                })
                add(ContextOption("res", "Res: ${curProfile.label}") {
                    val next = NokiaDisplayProfile.next(curProfile)
                    setSetting("display_res_profile", next.id)
                    showToast("Resolution: ${next.label}")
                })
                add(ContextOption("pause", "Pause") { j2meRuntime.pauseApp() })
                add(ContextOption("resume", "Resume") { j2meRuntime.resumeApp() })
                if (appId != "native_sdk_preview") {
                    add(ContextOption("perms", "Permissions") { navigateTo(S40Screen.AppPermissionDetail(appId)) })
                }
                add(ContextOption("exit", "Exit") { navigateBack() })
            }
        )
    }

    fun installCustomJad(name: String, vendor: String, version: String, jadText: String) = viewModelScope.launch {
        val parsed = J2meRuntime.parseJadMetadata(jadText)
        val finalName = parsed["MIDlet-Name"] ?: name.ifBlank { "New App" }
        val finalVer = parsed["MIDlet-Version"] ?: version.ifBlank { "1.0.0" }
        val finalVendor = parsed["MIDlet-Vendor"] ?: vendor.ifBlank { "Nokia" }
        val category = "Apps"

        _progressOverlay.value = ProgressOverlayState("Installing", "Checking $finalName...", 0.18f)
        delay(520L)
        _progressOverlay.value = ProgressOverlayState("Installing", "Verifying package...", 0.52f)
        delay(580L)
        _progressOverlay.value = ProgressOverlayState("Installing", "Saving to Applications...", 0.84f)
        delay(520L)

        val id = "app_${System.currentTimeMillis()}"
        repository.installJ2meApp(
            J2meAppEntity(
                id = id,
                name = finalName,
                vendor = finalVendor,
                version = finalVer,
                jarName = "${finalName.replace(" ", "")}.jar",
                jadMeta = jadText.ifBlank { "MIDlet-Name: $finalName\nMIDlet-Version: $finalVer\nMicroEdition-Profile: MIDP-2.0" },
                sizeKb = (28..160).random(),
                description = "Installed Java application.",
                midletClass = "CustomMidlet",
                category = category,
                isBuiltIn = false
            )
        )
        _progressOverlay.value = ProgressOverlayState("Installed", "$finalName ready", 1f)
        delay(420L)
        _progressOverlay.value = null
        soundEngine.playSmsAlert(settings.value.isSilent, false)
        showToast("$finalName installed")
        navigateBack()
    }

    /**
     * Install a real `.jar` archive selected inside Files -> Apps & .jar.
     * Parses actual `META-INF/MANIFEST.MF` and installs into Games or Apps (Collection).
     */
    fun installJarFile(file: FileItemEntity) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val realPath = file.resourceKey.removePrefix("file://")
        val jarFile = File(realPath)
        if (!jarFile.exists()) {
            showToast("JAR file not found")
            return@launch
        }
        _progressOverlay.value = ProgressOverlayState("Installing", "Reading ${file.name}...", 0.2f)
        val info = withContext(Dispatchers.IO) { FileStorageEngine.parseJarFile(jarFile) }
        delay(350L)
        _progressOverlay.value = ProgressOverlayState("Installing", "Installing ${info.name}...", 0.65f)
        val storedJar = withContext(Dispatchers.IO) {
            if (jarFile.parentFile?.name != "Apps") {
                FileStorageEngine.copyFileOnDisk(ctx, jarFile.absolutePath, "Apps", jarFile.name) ?: jarFile
            } else jarFile
        }
        delay(350L)

        val id = "jar_${System.currentTimeMillis()}"
        repository.installJ2meApp(
            J2meAppEntity(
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
        )
        _progressOverlay.value = ProgressOverlayState("Installed", info.name, 1f)
        delay(380L)
        _progressOverlay.value = null
        soundEngine.playSmsAlert(settings.value.isSilent, false)
        showToast("${info.name} installed")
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
                _selectedPermissionIdx.value = 0
                _pendingPermission.value = PendingPermissionRequest(appId, appName, permission, reason, onResult)
            }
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

    override fun onCleared() {
        super.onCleared()
        soundEngine.stopMelody()
        if (_torchEnabled.value) {
            setFlashlight(enabled = false, silent = true)
        }
    }

    companion object {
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
    }
}
