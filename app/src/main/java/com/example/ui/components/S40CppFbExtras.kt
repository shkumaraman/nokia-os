package com.example.ui.components

import android.graphics.Bitmap
import com.example.data.BookmarkEntity
import com.example.data.CalendarEventEntity
import com.example.data.ContactEntity
import com.example.data.FileItemEntity
import com.example.data.J2meAppEntity
import com.example.data.MessageEntity
import com.example.data.NoteEntity
import com.example.data.PermissionRecordEntity
import com.example.engine.DeviceStorageStats
import com.example.engine.DeviceStorageVolume
import com.example.engine.FileBrowserEntry
import com.example.engine.FileStorageEngine
import com.example.engine.J2meCanvasSnapshot
import com.example.engine.MidletState
import com.example.engine.PermissionManager
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.j2me.MidletUiSnapshot
import com.example.model.AlarmRingingState
import com.example.model.InCallState
import com.example.model.S40Screen
import com.example.ui.screens.FileManagerHomeRow
import com.example.viewmodel.ContactEditDraft
import com.example.viewmodel.MediaUiState
import com.example.viewmodel.OrganizerUiState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure C++20 framebuffer payloads for system overlays (ScreenSaver, Keyguard, AlarmRinging, ActiveCall).
 */
fun buildCppFbOverlayPayload(
    settings: S40Settings,
    nowMillis: Long,
    operatorName: String,
    isScreenSaverActive: Boolean,
    ringingAlarm: AlarmRingingState?,
    powerOffAlarmBootPrompt: Boolean = false,
    keyguardLocked: Boolean,
    lockedEmergencyBuf: String,
    inCall: InCallState?
): CppFbPayload? {
    val tz = runCatching { TimeZone.getTimeZone(settings.timeZone) }.getOrNull() ?: TimeZone.getDefault()
    val clockFmt = SimpleDateFormat(if (settings.time24h) "HH:mm" else "h:mm a", Locale.US).apply { timeZone = tz }
    val dateFmt = runCatching {
        SimpleDateFormat(settings.dateFormat, Locale.US).apply { timeZone = tz }
    }.getOrElse {
        SimpleDateFormat("dd.MM.yyyy", Locale.US).apply { timeZone = tz }
    }

    if (ringingAlarm != null) {
        val displayTime = if (ringingAlarm.timeHm.isNotBlank()) {
            com.example.viewmodel.S40ViewModel.formatTimeForDisplay(ringingAlarm.timeHm, settings.time24h)
        } else {
            clockFmt.format(Date(nowMillis))
        }
        val noteLine = if (ringingAlarm.isSnoozedRing) {
            "Snooze ${ringingAlarm.snoozeCount}/3"
        } else {
            "${dateFmt.format(Date(nowMillis))} (${settings.alarmSnoozeMinutes}m snooze)"
        }
        return CppFbPayload(
            mode = 3,
            headerTitle = "",
            softLeft = "Stop",
            softCenter = "",
            softRight = "Snooze",
            heroStatus = "ALARM_RINGING",
            heroValue = displayTime,
            heroSub = ringingAlarm.label.ifBlank { "Alarm" },
            bodyText = noteLine,
            heroDarkSurface = false
        )
    }

    if (powerOffAlarmBootPrompt) {
        return CppFbPayload(
            mode = 3,
            headerTitle = "Alarm",
            softLeft = "Yes",
            softCenter = "",
            softRight = "No",
            heroStatus = "",
            heroValue = "Switch on?",
            heroSub = "Alarm stopped",
            bodyText = "Switch on the phone now?",
            heroDarkSurface = false
        )
    }

    if (inCall != null) {
        val statusLabel = when {
            inCall.isConference -> if (inCall.conferenceHeld) "CONF HELD" else "CONFERENCE"
            inCall.isHeld -> "ON HOLD"
            inCall.isIncoming && !inCall.isConnected -> "INCOMING"
            !inCall.isConnected -> "DIALLING"
            else -> "CONNECTED"
        }
        val mm = inCall.durationSeconds / 60
        val ss = inCall.durationSeconds % 60
        val dur = String.format(Locale.US, "%02d:%02d", mm, ss)
        val mainTitle = if (inCall.isConference) {
            "Conference (${inCall.participants.size})"
        } else {
            inCall.contactName.ifBlank { inCall.number }.ifBlank { "Call" }
        }
        val rows = buildList {
            add("Time" to dur)
            if (inCall.dtmfBuffer.isNotEmpty()) {
                add("DTMF" to inCall.dtmfBuffer)
            }
            add("SIM" to inCall.simSlot)
            add("Audio" to if (inCall.isSpeaker) "Loudspeaker" else "Handset")
            add("Mic" to if (inCall.isMuted) "Muted" else "Active")
            if (inCall.statusNote.isNotBlank()) add("Note" to inCall.statusNote)
        }
        return CppFbPayload(
            mode = 3,
            headerTitle = "",
            headerBadge = inCall.simSlot,
            softLeft = if (inCall.isIncoming && !inCall.isConnected) "Answer" else "Options",
            softCenter = when {
                inCall.isIncoming && !inCall.isConnected -> ""
                inCall.participants.size > 1 && !inCall.isConference -> "Swap"
                inCall.isMuted -> "Unmute"
                else -> "Mute"
            },
            softRight = if (inCall.isIncoming && !inCall.isConnected) {
                "Silent"
            } else if (inCall.dtmfBuffer.isNotEmpty()) {
                "Clear"
            } else if (inCall.isSpeaker) {
                "Handset"
            } else {
                "Loudsp."
            },
            heroStatus = statusLabel,
            heroValue = mainTitle,
            heroSub = if (inCall.contactName != inCall.number && !inCall.callerIdHidden) inCall.number else "",
            heroBars = 0,
            heroDarkSurface = true,
            rowLabels = Array(rows.size) { rows[it].first },
            rowValues = Array(rows.size) { rows[it].second }
        )
    }

    if (isScreenSaverActive) {
        val showTime = settings.alwaysOnDisplay && !settings.sleepMode && settings.screenSaver != "None"
        val isAnalogue = showTime && settings.screenSaver == "Analogue clock"
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
        return CppFbPayload(
            mode = 6,
            headerTitle = "",
            softLeft = "",
            softCenter = "",
            softRight = "",
            heroStatus = when {
                !showTime -> "OFF"
                isAnalogue -> "ANALOGUE"
                else -> "DIGITAL"
            },
            heroValue = if (showTime) clockFmt.format(Date(nowMillis)) else "",
            heroSub = if (showTime) dateFmt.format(Date(nowMillis)) else "",
            heroDarkSurface = showTime,
            heroProgress = if (settings.powerSaver) 1 else 0,
            calSelectedDay = cal.get(Calendar.HOUR_OF_DAY),
            calTodayDay = cal.get(Calendar.MINUTE)
        )
    }

    if (keyguardLocked) {
        val isEmergency = lockedEmergencyBuf.isNotEmpty() && com.example.nativeos.NokiaNativeBridge.telIsEmergency(lockedEmergencyBuf)
        return CppFbPayload(
            mode = 3,
            headerTitle = "",
            softLeft = "Unlock",
            softCenter = if (isEmergency) "SOS $lockedEmergencyBuf" else "",
            softRight = if (lockedEmergencyBuf.isNotEmpty()) "Clear" else "",
            heroStatus = "",
            heroValue = lockedEmergencyBuf.ifBlank { clockFmt.format(Date(nowMillis)) },
            heroSub = if (lockedEmergencyBuf.isNotEmpty()) "Press Unlock or Call" else dateFmt.format(Date(nowMillis)),
            heroDarkSurface = true
        )
    }

    return null
}

/**
 * Pure C++20 framebuffer payloads for the remaining OS screens (Dialer, Media, Organiser,
 * Files, Gallery, Apps Installer/Permissions, J2ME VM/HAL runner, Editors, and Address Bar).
 * Returns null only for hardware/native Android views (Camera, Video, Chromium viewport, image viewer/editor/slideshow).
 */
fun buildCppFbExtraPayload(
    screen: S40Screen,
    settings: S40Settings,
    nowMillis: Long,
    contacts: List<ContactEntity>,
    messages: List<MessageEntity>,
    events: List<CalendarEventEntity>,
    notes: List<NoteEntity>,
    files: List<FileItemEntity>,
    bookmarks: List<BookmarkEntity>,
    j2meApps: List<J2meAppEntity>,
    permRecords: List<PermissionRecordEntity>,
    dialBuffer: String,
    media: MediaUiState,
    org: OrganizerUiState,
    ussdCode: String,
    textBuf: String,
    composeRec: String,
    composeSubj: String,
    composeAttachmentName: String,
    composeFocusRec: Boolean,
    inputModeBadge: String,
    contactEditDraft: ContactEditDraft,
    browserAddressText: String,
    fileSearchQuery: String,
    fileMgrHomeRows: List<FileManagerHomeRow>,
    fileMgrFolderEntries: List<FileBrowserEntry>,
    activeFileStorage: String,
    highlightedIsJavaPkg: Boolean = false,
    j2meSnap: J2meCanvasSnapshot = J2meCanvasSnapshot("", "", MidletState.IDLE, ""),
    j2meVmUi: MidletUiSnapshot = MidletUiSnapshot(),
    j2meVmFrame: Bitmap? = null,
    phoneStorageStats: DeviceStorageStats? = null,
    sdCard: DeviceStorageVolume? = null,
    folderItemCounts: Map<String, Int> = emptyMap(),
    radioCountrySearch: String = ""
): CppFbPayload? {
    fun list(
        title: String,
        rows: List<Pair<String, String>>,
        left: String = screen.leftSoftLabel,
        center: String = screen.centerSoftLabel,
        right: String = screen.rightSoftLabel,
        badge: String = ""
    ) = CppFbPayload(
        mode = 1,
        headerTitle = title,
        headerBadge = badge,
        softLeft = left,
        softCenter = center,
        softRight = right,
        rowLabels = Array(rows.size) { rows[it].first },
        rowValues = Array(rows.size) { rows[it].second }
    )

    fun fmtMmSs(ms: Int): String {
        val sec = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
    }

    return when (screen) {
        is S40Screen.Dialer -> {
            val matched = contacts.find {
                dialBuffer.isNotBlank() && it.phone.replace(" ", "") == dialBuffer.replace(" ", "")
            }?.name
            CppFbPayload(
                mode = 3,
                headerTitle = "",
                softLeft = screen.leftSoftLabel,
                softCenter = if (dialBuffer.isNotEmpty()) screen.centerSoftLabel else "",
                softRight = if (dialBuffer.isNotEmpty()) screen.rightSoftLabel else "Back",
                heroStatus = "DIALER",
                heroValue = dialBuffer,
                heroSub = matched ?: ""
            )
        }
        is S40Screen.MusicPlayer -> {
            val tracks = files.filter { FileStorageEngine.isAudioFile(it.name, it.mimeType, it.folder) }
            val trackName = media.currentTrackName.ifBlank {
                tracks.getOrNull(media.trackIdx.coerceIn(0, (tracks.size - 1).coerceAtLeast(0)))?.name ?: "No track"
            }
            val pct = if (media.musicDurationMs > 0) ((media.musicPositionMs * 100L) / media.musicDurationMs).toInt().coerceIn(0, 100) else 0
            CppFbPayload(
                mode = 3,
                headerTitle = "Music player",
                softLeft = screen.leftSoftLabel,
                softCenter = if (media.isPlaying) "Pause" else "Play",
                softRight = screen.rightSoftLabel,
                heroStatus = if (media.isPlaying) "PLAYING" else if (media.musicPaused) "PAUSED" else "STOPPED",
                heroValue = if (media.musicDurationMs > 0) "${fmtMmSs(media.musicPositionMs)}/${fmtMmSs(media.musicDurationMs)}" else "AUDIO",
                heroSub = trackName.take(26),
                heroProgress = pct,
                heroBars = if (media.isPlaying) 5 else 0,
                bodyText = "SHF=${if (media.shuffleOn) 1 else 0};RPT=${if (media.repeatOn) 1 else 0}"
            )
        }
        is S40Screen.FmRadio -> {
            if (media.radioOfflineMode) {
                val freqMhz = com.example.nativeos.NokiaNativeBridge.radioFormatFreqMhz(media.radioHwFreqKhz)
                val hwLabel = if (media.radioHwSupported) media.radioHwDriverName.ifBlank { "Ready" } else "No FM chip"
                val antLabel = if (media.radioHeadsetPlugged) "Headset OK" else "Plug headset"
                val rows = listOf(
                    "Mode" to "Offline (HW)",
                    "Output" to if (media.fmLoudspeaker) "Speaker" else "Headset",
                    "Hardware" to hwLabel,
                    "Antenna" to antLabel
                )
                CppFbPayload(
                    mode = 3,
                    headerTitle = "FM Radio",
                    headerBadge = "HW",
                    softLeft = screen.leftSoftLabel,
                    softCenter = if (media.radioHwPlaying) "Stop" else "Play",
                    softRight = screen.rightSoftLabel,
                    heroStatus = when {
                        media.radioHwPlaying -> "ON AIR"
                        !media.radioHwSupported -> "NO HW TUNER"
                        !media.radioHeadsetPlugged -> "NO ANTENNA"
                        media.radioError != null -> "ERROR"
                        else -> "FM HW"
                    },
                    heroValue = freqMhz.uppercase(Locale.US),
                    heroSub = when {
                        !media.radioHwSupported -> "Device has no FM chip"
                        !media.radioHeadsetPlugged -> "Connect wired headset"
                        media.radioHwPlaying -> "Hardware FM active"
                        media.radioError != null -> media.radioError.take(26)
                        else -> "Ready"
                    },
                    heroBars = if (media.radioHwPlaying) media.radioHwSignal.coerceIn(1, 5) else 1,
                    rowLabels = Array(rows.size) { rows[it].first },
                    rowValues = Array(rows.size) { rows[it].second }
                )
            } else {
                val station = media.radioStations.getOrNull(media.radioStationIndex.coerceIn(0, (media.radioStations.size - 1).coerceAtLeast(0)))
                val rows = listOf(
                    "Mode" to "Online",
                    "Output" to if (media.fmLoudspeaker) "Speaker" else "Headset",
                    "Stations" to if (media.radioLoadingStations) "Loading..." else "${media.radioStations.size} live"
                )
                CppFbPayload(
                    mode = 3,
                    headerTitle = "Live Radio",
                    softLeft = screen.leftSoftLabel,
                    softCenter = if (media.fmPlaying || media.fmBuffering) "Stop" else "Play",
                    softRight = screen.rightSoftLabel,
                    heroStatus = when {
                        media.radioLoadingStations -> "LOADING"
                        media.fmBuffering -> "BUFFERING"
                        media.fmPlaying -> "ON AIR"
                        media.radioError != null -> "ERROR"
                        else -> "READY"
                    },
                    heroValue = when {
                        media.radioLoadingStations -> "SYNC"
                        station != null -> (if (station.bitrateKbps > 0) "${station.bitrateKbps}KBPS" else station.codec.ifBlank { "LIVE" })
                        else -> "RADIO"
                    }.take(8).uppercase(Locale.US),
                    heroSub = when {
                        media.radioLoadingStations -> "Fetching live stations..."
                        station != null -> station.name.take(26)
                        media.radioError != null -> media.radioError.take(26)
                        else -> "Ready"
                    },
                    heroBars = if (media.fmPlaying) 5 else if (media.fmBuffering || media.radioLoadingStations) 3 else 2,
                    rowLabels = Array(rows.size) { rows[it].first },
                    rowValues = Array(rows.size) { rows[it].second }
                )
            }
        }
        is S40Screen.RadioCountryPicker -> {
            val countries = com.example.engine.RadioDirectoryClient.filterCountries(radioCountrySearch)
            val labels = Array(1 + countries.size) { idx ->
                if (idx == 0) {
                    "Search country..."
                } else {
                    val c = countries[idx - 1]
                    val active = media.radioRegion.equals(c.code, ignoreCase = true)
                    if (active) "${c.name} *" else c.name
                }
            }
            val values = Array(1 + countries.size) { idx ->
                if (idx == 0) {
                    radioCountrySearch.ifBlank { "Type / OK" }.take(14)
                } else {
                    countries[idx - 1].code.ifBlank { "ALL" }
                }
            }
            CppFbPayload(
                mode = 1,
                headerTitle = "Country",
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                rowLabels = labels,
                rowValues = values
            )
        }
        is S40Screen.VoiceRecorder -> {
            val mm = media.recordingSeconds / 60
            val ss = media.recordingSeconds % 60
            val recs = files.count { it.folder == "Recordings" }
            CppFbPayload(
                mode = 3,
                headerTitle = "Recorder",
                softLeft = screen.leftSoftLabel,
                softCenter = if (media.recordingVoice) "Stop" else "Record",
                softRight = screen.rightSoftLabel,
                heroStatus = if (media.recordingVoice) "RECORDING" else "READY",
                heroValue = String.format(Locale.US, "%02d:%02d", mm, ss),
                heroSub = if (media.recordingVoice) "Recording voice clip..." else "Saved clips: $recs",
                heroBars = if (media.recordingVoice) 4 else 1,
                bodyText = "Press Record/Stop to capture real audio into Files -> Recordings."
            )
        }
        is S40Screen.Stopwatch -> {
            val totalSec = org.swMillis / 1000L
            val cs = (org.swMillis % 1000L) / 10L
            val formatted = String.format(Locale.US, "%02d:%02d.%02d", totalSec / 60L, totalSec % 60L, cs)
            val lapRows = org.swLaps.mapIndexed { idx, ms ->
                val s = ms / 1000L
                val c = (ms % 1000L) / 10L
                "Lap ${idx + 1}" to String.format(Locale.US, "%02d:%02d.%02d", s / 60L, s % 60L, c)
            }
            CppFbPayload(
                mode = 3,
                headerTitle = "Stopwatch",
                softLeft = screen.leftSoftLabel,
                softCenter = if (org.swRunning) "Pause" else "Start",
                softRight = screen.rightSoftLabel,
                heroStatus = if (org.swRunning) "RUNNING" else "READY",
                heroValue = formatted,
                heroSub = if (lapRows.isEmpty()) "Options for Lap / Reset" else "${lapRows.size} lap(s)",
                rowLabels = Array(lapRows.size) { lapRows[it].first },
                rowValues = Array(lapRows.size) { lapRows[it].second }
            )
        }
        is S40Screen.CountdownTimer -> {
            val left = org.timerSecondsLeft.coerceAtLeast(0)
            val total = org.timerInitialSeconds.coerceAtLeast(1)
            val pct = ((left * 100L) / total).toInt().coerceIn(0, 100)
            CppFbPayload(
                mode = 3,
                headerTitle = "Timer",
                softLeft = screen.leftSoftLabel,
                softCenter = if (org.timerRunning) "Pause" else "Start",
                softRight = screen.rightSoftLabel,
                heroStatus = when {
                    org.timerRunning -> "RUNNING"
                    left == 0 -> "DONE"
                    else -> "READY"
                },
                heroValue = String.format(Locale.US, "%02d:%02d", left / 60, left % 60),
                heroSub = "Initial: ${String.format(Locale.US, "%02d:%02d", total / 60, total % 60)}",
                heroProgress = pct,
                bodyText = "Use Options to set duration or reset countdown."
            )
        }
        is S40Screen.Calculator -> {
            val opToken = when (org.calcOp) {
                "×" -> "x"
                "÷" -> "/"
                "-" -> "-"
                "+" -> "+"
                else -> ""
            }
            val expr = when {
                org.calcPrev != null && org.calcOp != null -> {
                    val a = if (org.calcPrev % 1.0 == 0.0) org.calcPrev.toLong().toString() else org.calcPrev.toString()
                    "$a ${org.calcOp}"
                }
                else -> org.calcLastExpr
            }
            CppFbPayload(
                mode = 4,
                headerTitle = "Calculator",
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = if (org.hasCalcContent) "Clear" else "Back",
                heroValue = org.calcDisplay,
                heroSub = expr,
                heroStatus = opToken
            )
        }
        is S40Screen.CalendarMonth -> {
            val monthNames = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
            val mName = monthNames.getOrElse(org.selectedCalMonth.coerceIn(0, 11)) { "Jan" }
            val todayCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val todayDay = if (todayCal.get(Calendar.YEAR) == org.selectedCalYear &&
                todayCal.get(Calendar.MONTH) == org.selectedCalMonth
            ) todayCal.get(Calendar.DAY_OF_MONTH) else 0
            val prefix = String.format(Locale.US, "%04d-%02d-", org.selectedCalYear, org.selectedCalMonth + 1)
            val calEvents = events.filter { it.type != "ToDo" }
            var mask = 0
            calEvents.forEach { ev ->
                if (ev.dateIso.startsWith(prefix)) {
                    val d = ev.dateIso.substringAfterLast("-").toIntOrNull()
                    if (d != null && d in 1..31) mask = mask or (1 shl (d - 1))
                }
            }
            val evRows = calEvents.map {
                "${com.example.viewmodel.S40ViewModel.formatTimeForDisplay(it.timeHm, settings.time24h)} ${it.title}" to it.dateIso.takeLast(5)
            }
            CppFbPayload(
                mode = 5,
                headerTitle = "$mName ${org.selectedCalYear}",
                softLeft = screen.leftSoftLabel,
                softCenter = if (calEvents.isNotEmpty()) "Open" else "Add",
                softRight = screen.rightSoftLabel,
                rowLabels = Array(evRows.size) { evRows[it].first },
                rowValues = Array(evRows.size) { evRows[it].second },
                calYear = org.selectedCalYear,
                calMonth = org.selectedCalMonth,
                calSelectedDay = org.selectedCalDay,
                calTodayDay = todayDay,
                calEventMask = mask
            )
        }
        is S40Screen.GalleryHome -> {
            val mediaItems = files.filter {
                it.folder == "Images" || it.folder == "Videos" || it.folder == "Graphics" ||
                    FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder) ||
                    it.mimeType.startsWith("image/")
            }
            CppFbPayload(
                mode = 1,
                headerTitle = "Gallery",
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                rowLabels = Array(mediaItems.size) { mediaItems[it].name },
                rowValues = Array(mediaItems.size) { FileStorageEngine.formatSize(mediaItems[it].sizeKb) },
                rowIcons = IntArray(mediaItems.size) {
                    val f = mediaItems[it]
                    rowIconForFile(f.name, f.mimeType, f.folder)
                },
                rowIconPaths = Array(mediaItems.size) {
                    val f = mediaItems[it]
                    if (f.name.endsWith(".jar", true) && FileStorageEngine.isRealFilePath(f.resourceKey)) f.resourceKey else ""
                }
            )
        }
        is S40Screen.MediaHome -> {
            val videoItems = files.filter {
                FileStorageEngine.isVideoFile(it.name, it.mimeType, it.folder)
            }
            CppFbPayload(
                mode = 1,
                headerTitle = "Media",
                softLeft = screen.leftSoftLabel,
                softCenter = if (videoItems.isNotEmpty()) screen.centerSoftLabel else "",
                softRight = screen.rightSoftLabel,
                rowLabels = Array(videoItems.size) { videoItems[it].name },
                rowValues = Array(videoItems.size) { FileStorageEngine.formatSize(videoItems[it].sizeKb) },
                rowIcons = IntArray(videoItems.size) {
                    val f = videoItems[it]
                    rowIconForFile(f.name, f.mimeType, f.folder)
                }
            )
        }
        is S40Screen.GalleryFolder -> {
            val items = files.filter {
                it.folder == screen.folder && (fileSearchQuery.isBlank() || it.name.contains(fileSearchQuery, ignoreCase = true))
            }
            CppFbPayload(
                mode = 1,
                headerTitle = screen.folder,
                softLeft = screen.leftSoftLabel,
                softCenter = if (highlightedIsJavaPkg) "Install" else screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                rowLabels = Array(items.size) { items[it].name },
                rowValues = Array(items.size) { FileStorageEngine.formatSize(items[it].sizeKb) },
                rowIcons = IntArray(items.size) {
                    val f = items[it]
                    rowIconForFile(f.name, f.mimeType, f.folder)
                },
                rowIconPaths = Array(items.size) {
                    val f = items[it]
                    if (f.name.endsWith(".jar", true) && FileStorageEngine.isRealFilePath(f.resourceKey)) f.resourceKey else ""
                }
            )
        }
        is S40Screen.FileManagerHome -> {
            val labels = Array(fileMgrHomeRows.size) { idx -> fileMgrHomeRows[idx].let { r ->
                when (r) {
                    is FileManagerHomeRow.StorageDrive -> r.label
                    is FileManagerHomeRow.FolderRow -> r.label
                }
            } }
            val values = Array(fileMgrHomeRows.size) { idx ->
                when (val r = fileMgrHomeRows[idx]) {
                    is FileManagerHomeRow.StorageDrive -> {
                        val total = if (r.isRemovable) (sdCard?.totalBytes ?: 0L) else (phoneStorageStats?.totalBytes ?: 0L)
                        val used = if (r.isRemovable) (sdCard?.usedBytes ?: 0L) else (phoneStorageStats?.usedBytes ?: 0L)
                        val free = if (r.isRemovable) (sdCard?.freeBytes ?: 0L) else (phoneStorageStats?.freeBytes ?: 0L)
                        if (total > 0L) {
                            "${S40SystemActions.formatBytes(used)} / ${S40SystemActions.formatBytes(total)} (${S40SystemActions.formatBytes(free)} free)"
                        } else {
                            "Storage unavailable"
                        }
                    }
                    is FileManagerHomeRow.FolderRow -> {
                        val cnt = folderItemCounts[r.folderKey]
                        if (cnt != null) formatItemCountLabel(cnt) else ""
                    }
                }
            }
            val icons = IntArray(fileMgrHomeRows.size) { idx ->
                when (val r = fileMgrHomeRows[idx]) {
                    is FileManagerHomeRow.StorageDrive ->
                        if (r.isRemovable) NokiaRowIconIds.DRIVE_SD else NokiaRowIconIds.DRIVE_PHONE
                    is FileManagerHomeRow.FolderRow -> rowIconForFolderKey(r.folderKey)
                }
            }
            val bars = IntArray(fileMgrHomeRows.size) { idx ->
                when (val r = fileMgrHomeRows[idx]) {
                    is FileManagerHomeRow.StorageDrive -> {
                        val total = if (r.isRemovable) (sdCard?.totalBytes ?: 0L) else (phoneStorageStats?.totalBytes ?: 0L)
                        val used = if (r.isRemovable) (sdCard?.usedBytes ?: 0L) else (phoneStorageStats?.usedBytes ?: 0L)
                        if (total > 0L) ((used * 100L) / total).toInt().coerceIn(0, 100) else -1
                    }
                    is FileManagerHomeRow.FolderRow -> -1
                }
            }
            val effSdTitle = activeFileStorage == "MemoryCard" && (sdCard != null || fileMgrHomeRows.any { it is FileManagerHomeRow.StorageDrive && it.isRemovable })
            CppFbPayload(
                mode = 1,
                headerTitle = if (effSdTitle) "Files (SD)" else "Files",
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                rowLabels = labels,
                rowValues = values,
                rowIcons = icons,
                rowBarPercents = bars
            )
        }
        is S40Screen.FileManagerFolder -> {
            val norm = FileStorageEngine.sanitizeFolderPath(screen.folder)
            val effSd = screen.storage == "MemoryCard" && sdCard != null
            val title = if (norm.isEmpty()) {
                if (effSd) (sdCard?.label ?: "SD card") else "Phone memory"
            } else {
                val base = FileStorageEngine.folderDisplayName(norm)
                if (effSd) "$base (SD)" else base
            }
            val labels = Array(fileMgrFolderEntries.size) { idx ->
                when (val entry = fileMgrFolderEntries[idx]) {
                    is FileBrowserEntry.Directory -> entry.name
                    is FileBrowserEntry.FileItem -> entry.name
                }
            }
            val values = Array(fileMgrFolderEntries.size) { idx ->
                when (val entry = fileMgrFolderEntries[idx]) {
                    is FileBrowserEntry.Directory -> formatItemCountLabel(entry.childCount)
                    is FileBrowserEntry.FileItem -> FileStorageEngine.formatSize(entry.entity.sizeKb)
                }
            }
            val icons = IntArray(fileMgrFolderEntries.size) { idx ->
                when (val entry = fileMgrFolderEntries[idx]) {
                    is FileBrowserEntry.Directory -> rowIconForFolderKey(entry.name)
                    is FileBrowserEntry.FileItem ->
                        rowIconForFile(entry.entity.name, entry.entity.mimeType, entry.entity.folder)
                }
            }
            val iconPaths = Array(fileMgrFolderEntries.size) { idx ->
                val entry = fileMgrFolderEntries[idx]
                if (entry is FileBrowserEntry.FileItem &&
                    entry.entity.name.endsWith(".jar", ignoreCase = true) &&
                    FileStorageEngine.isRealFilePath(entry.entity.resourceKey)
                ) entry.entity.resourceKey else ""
            }
            CppFbPayload(
                mode = 1,
                headerTitle = title,
                softLeft = screen.leftSoftLabel,
                softCenter = if (highlightedIsJavaPkg) "Install" else screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                rowLabels = labels,
                rowValues = values,
                rowIcons = icons,
                rowIconPaths = iconPaths
            )
        }
        is S40Screen.FileDetail -> {
            val f = files.find { it.id == screen.fileId }
            val isImage = f != null && (f.folder == "Images" || f.folder == "Graphics" || f.folder == "Themes" || f.mimeType.startsWith("image/"))
            if (isImage || f == null) null else {
                val realFile = if (FileStorageEngine.isRealFilePath(f.resourceKey)) File(f.resourceKey.removePrefix("file://")) else null
                val body = when {
                    f.name.endsWith(".jar", true) && realFile?.exists() == true -> {
                        val info = FileStorageEngine.parseJarFile(realFile)
                        "Name: ${info.name}\nVendor: ${info.vendor}\nVersion: ${info.version}\nProfile: ${info.profile}\nEntries: ${info.entryCount}\n\n${info.rawManifest}"
                    }
                    realFile?.exists() == true && (f.mimeType.startsWith("text/") || f.name.endsWith(".txt", true) || f.name.endsWith(".jad", true)) -> {
                        runCatching { realFile.readText().take(2000) }.getOrDefault(f.contentText)
                    }
                    else -> buildString {
                        append("Folder: ${f.folder}\n")
                        append("Size: ${FileStorageEngine.formatSize(f.sizeKb)}\n")
                        append("Type: ${f.mimeType}\n\n")
                        append(f.contentText)
                    }
                }
                CppFbPayload(
                    mode = 2,
                    headerTitle = f.name.take(18),
                    softLeft = screen.leftSoftLabel,
                    softCenter = if (f.name.endsWith(".jar", true) || f.name.endsWith(".jad", true)) "Install" else "",
                    softRight = screen.rightSoftLabel,
                    bodyText = body
                )
            }
        }
        is S40Screen.J2meInstaller -> {
            val pkgFiles = files.filter {
                it.name.endsWith(".jar", ignoreCase = true) || it.name.endsWith(".jad", ignoreCase = true)
            }
            if (pkgFiles.isNotEmpty()) {
                CppFbPayload(
                    mode = 1,
                    headerTitle = "Install app",
                    softLeft = screen.leftSoftLabel,
                    softCenter = "Install",
                    softRight = screen.rightSoftLabel,
                    rowLabels = Array(pkgFiles.size) { pkgFiles[it].name },
                    rowValues = Array(pkgFiles.size) { FileStorageEngine.formatSize(pkgFiles[it].sizeKb) },
                    rowIcons = IntArray(pkgFiles.size) { NokiaRowIconIds.FILE_JAVA_CUP },
                    rowIconPaths = Array(pkgFiles.size) {
                        val f = pkgFiles[it]
                        if (f.name.endsWith(".jar", true) && FileStorageEngine.isRealFilePath(f.resourceKey)) f.resourceKey else ""
                    }
                )
            } else {
                CppFbPayload(
                    mode = 1,
                    headerTitle = "Install app",
                    softLeft = screen.leftSoftLabel,
                    softCenter = screen.centerSoftLabel,
                    softRight = screen.rightSoftLabel,
                    rowLabels = arrayOf("Open Files -> Apps"),
                    rowValues = arrayOf("Browse"),
                    rowIcons = intArrayOf(NokiaRowIconIds.FOLDER_APPS)
                )
            }
        }
        is S40Screen.AppPermissionDetail -> {
            val app = j2meApps.find { it.id == screen.appId }
            val perms = PermissionManager.declaredPermissionsFromManifest(app?.jadMeta.orEmpty())
            val rows = perms.map { perm ->
                val decision = permRecords.find { it.appId == screen.appId && it.permission == perm.id }?.decision ?: "PROMPT"
                perm.label to decision
            }
            list(title = app?.name ?: "App info", rows = rows)
        }
        is S40Screen.ServiceCommands -> CppFbPayload(
            mode = 3,
            headerTitle = "Service cmd",
            softLeft = screen.leftSoftLabel,
            softCenter = screen.centerSoftLabel,
            softRight = if (ussdCode.isNotEmpty()) "Clear" else screen.rightSoftLabel,
            heroStatus = "USSD",
            heroValue = ussdCode.ifBlank { "*#06#" },
            heroSub = if (ussdCode.isBlank()) "Enter code & press Send" else "Press Send to run",
            bodyText = "Options: *#06# info, *#0000# SW version, *#21# divert status."
        )
        is S40Screen.InstantMessaging -> {
            val imRows = messages.filter { it.folder == "IM" }.takeLast(6).map { m ->
                m.senderOrRecipient.ifBlank { "Me" } to m.body.take(22)
            }
            CppFbPayload(
                mode = 3,
                headerTitle = "Chat / IM",
                headerBadge = inputModeBadge,
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = if (textBuf.isNotEmpty()) "Clear" else screen.rightSoftLabel,
                heroStatus = "DRAFT",
                heroValue = textBuf.ifBlank { "Type..." }.take(20),
                heroSub = if (imRows.isEmpty()) "No chat messages yet" else "${imRows.size} recent msg(s)",
                rowLabels = Array(imRows.size) { imRows[it].first },
                rowValues = Array(imRows.size) { imRows[it].second }
            )
        }
        is S40Screen.MessageCompose -> {
            val effectiveType = when {
                screen.type.equals("SMS", true) && (composeAttachmentName.isNotBlank() || composeSubj.isNotBlank()) -> "MMS"
                else -> screen.type.uppercase(Locale.US)
            }
            val bodyLimit = com.example.engine.SmsMmsUtils.maxBodyCharsForType(
                effectiveType,
                textBuf,
                settings.smsCharacterSupport
            )
            val lengthLabel = if (effectiveType in setOf("SMS", "FLASH")) {
                val seg = com.example.engine.SmsMmsUtils.calculateSmsSegments(textBuf, settings.smsCharacterSupport)
                if (seg.parts > 1) "${seg.totalChars}/$bodyLimit (${seg.parts}p)" else "${seg.totalChars} / $bodyLimit"
            } else {
                "${textBuf.length} / $bodyLimit"
            }
            val rows = buildList {
                add((if (composeFocusRec) "> To" else "To") to composeRec.ifBlank { "(Tap Options)" })
                if (composeSubj.isNotBlank() || screen.type.equals("MMS", true) || screen.type.equals("EMAIL", true)) {
                    val subjLimit = com.example.engine.SmsMmsUtils.maxSubjectCharsForType(effectiveType)
                    val subjDisp = if (composeSubj.isBlank()) "(empty)" else "${composeSubj.take(14)} (${composeSubj.length}/$subjLimit)"
                    add("Subject" to subjDisp)
                }
                if (composeAttachmentName.isNotBlank()) {
                    add("Attach" to composeAttachmentName.take(18))
                }
                add("Length" to lengthLabel)
            }
            CppFbPayload(
                mode = 3,
                headerTitle = screen.title,
                headerBadge = inputModeBadge,
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                heroStatus = screen.type.uppercase(Locale.US),
                heroValue = textBuf.ifBlank { "Empty" }.take(22),
                heroSub = if (composeFocusRec) "Editing recipient" else "Editing message (Options to type)",
                rowLabels = Array(rows.size) { rows[it].first },
                rowValues = Array(rows.size) { rows[it].second }
            )
        }
        is S40Screen.NoteEdit -> {
            val existing = notes.find { it.id == screen.noteId }
            val noteTitle = screen.initialTitle.ifBlank { existing?.title?.ifBlank { "Untitled" } ?: "Untitled" }
            CppFbPayload(
                mode = 3,
                headerTitle = noteTitle,
                headerBadge = inputModeBadge,
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = if (textBuf.isNotEmpty()) "Clear" else "Back",
                heroStatus = if (existing == null) "NEW NOTE" else "EDIT",
                heroValue = "${textBuf.length} / ${com.example.engine.SmsMmsUtils.MAX_NOTE_CHARS}",
                heroSub = "Use keypad or Options -> Write",
                bodyText = textBuf.ifBlank { "(Empty note - start typing)" }
            )
        }
        is S40Screen.ContactEdit -> {
            val fields = listOf(
                "Name" to contactEditDraft.name.ifBlank { "(required)" },
                "Phone" to contactEditDraft.phone.ifBlank { "(required)" },
                "Email" to contactEditDraft.email.ifBlank { "(optional)" },
                "Group" to contactEditDraft.group,
                "Storage" to contactEditDraft.storage
            )
            CppFbPayload(
                mode = 1,
                headerTitle = screen.title,
                headerBadge = inputModeBadge,
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                rowLabels = Array(fields.size) { i ->
                    if (i == contactEditDraft.focusedField) "> ${fields[i].first}" else fields[i].first
                },
                rowValues = Array(fields.size) { fields[it].second }
            )
        }
        is S40Screen.BrowserAddressBar -> {
            val q = browserAddressText.trim().lowercase(Locale.US)
            val sugg = bookmarks.filter {
                q.isEmpty() || it.title.lowercase(Locale.US).contains(q) || it.url.lowercase(Locale.US).contains(q)
            }.distinctBy { it.url }.take(6)
            CppFbPayload(
                mode = 3,
                headerTitle = "Go to address",
                softLeft = screen.leftSoftLabel,
                softCenter = screen.centerSoftLabel,
                softRight = screen.rightSoftLabel,
                heroStatus = "URL",
                heroValue = browserAddressText.ifBlank { "https://" }.take(22),
                heroSub = "Options to enter URL or pick below",
                rowLabels = Array(sugg.size) { sugg[it].title.ifBlank { sugg[it].url.take(18) } },
                rowValues = Array(sugg.size) { sugg[it].url.removePrefix("https://").take(14) }
            )
        }
        is S40Screen.J2meRunner -> {
            val appName = j2meSnap.appName.ifBlank { j2meVmUi.appName }.ifBlank {
                j2meApps.find { it.id == screen.appId }?.name ?: screen.title
            }
            val hasErr = j2meVmUi.errorText != null
            val isMissingJar = !hasErr && j2meSnap.infoLines.isNotEmpty() && j2meVmFrame == null && !j2meVmUi.running
            val isLcdui = !hasErr && !isMissingJar && j2meVmFrame == null && j2meVmUi.isLcduiScreen
            val isPaused = j2meSnap.state == MidletState.PAUSED || j2meVmUi.paused
            val isVmActiveUnpaused = !isPaused && j2meVmUi.running
            val leftLbl = if (isVmActiveUnpaused && j2meVmUi.leftCommandLabel.isNotBlank()) j2meVmUi.leftCommandLabel else "Options"
            val centerLbl = if (isPaused) "Resume" else ""
            val rightLbl = when {
                isPaused -> "Back"
                j2meVmUi.rightCommandLabel.isNotBlank() -> j2meVmUi.rightCommandLabel
                else -> "Exit"
            }
            when {
                hasErr -> {
                    val errDetails = buildString {
                        append(j2meVmUi.errorText.orEmpty())
                        if (j2meVmUi.totalStepsExecuted > 0L) {
                            append("\nSteps: ")
                            append(j2meVmUi.totalStepsExecuted)
                        }
                        if (j2meVmUi.unsupportedApis.isNotEmpty()) {
                            append("\nUnsupported APIs (${j2meVmUi.unsupportedApis.size}): ")
                            append(j2meVmUi.unsupportedApis.take(3).joinToString(", "))
                        }
                    }
                    CppFbPayload(
                        mode = 3,
                        headerTitle = appName,
                        softLeft = "Options",
                        softCenter = "",
                        softRight = "Back",
                        heroStatus = "VM ERROR",
                        heroValue = "VM Error",
                        heroSub = appName,
                        bodyText = errDetails,
                        heroDarkSurface = true
                    )
                }
                isMissingJar -> CppFbPayload(
                    mode = 3,
                    headerTitle = appName,
                    softLeft = "Options",
                    softCenter = "",
                    softRight = "Back",
                    heroStatus = "NO JAR",
                    heroValue = appName,
                    heroSub = j2meSnap.statusText.ifBlank { "No executable .jar" },
                    bodyText = j2meSnap.infoLines.joinToString("\n"),
                    heroDarkSurface = true
                )
                isLcdui && j2meVmUi.lcduiItems.isNotEmpty() -> CppFbPayload(
                    mode = 1,
                    headerTitle = j2meVmUi.lcduiTitle.ifBlank { appName },
                    softLeft = leftLbl,
                    softCenter = if (isPaused) "Resume" else if (j2meVmUi.leftCommandLabel.isNotBlank()) "Select" else "",
                    softRight = rightLbl,
                    rowLabels = j2meVmUi.lcduiItems.toTypedArray(),
                    rowValues = Array(j2meVmUi.lcduiItems.size) { "" }
                )
                isLcdui -> CppFbPayload(
                    mode = 2,
                    headerTitle = j2meVmUi.lcduiTitle.ifBlank { appName },
                    softLeft = leftLbl,
                    softCenter = centerLbl,
                    softRight = rightLbl,
                    bodyText = j2meVmUi.lcduiBody.ifBlank { j2meVmUi.statusText.ifBlank { appName } }
                )
                else -> CppFbPayload(
                    mode = 7,
                    headerTitle = appName,
                    softLeft = leftLbl,
                    softCenter = centerLbl,
                    softRight = rightLbl,
                    heroValue = appName,
                    heroSub = if (j2meVmUi.isLoading) "Loading..." else j2meVmUi.statusText.ifBlank { j2meSnap.statusText },
                    heroStatus = if (isPaused) "PAUSED" else "",
                    j2meScaleMode = j2meSnap.viewport.mode.nativeId,
                    j2meTargetW = j2meSnap.viewport.logicalW.coerceAtLeast(64),
                    j2meTargetH = j2meSnap.viewport.logicalH.coerceAtLeast(64),
                    j2meBitmap = j2meVmFrame
                )
            }
        }
        else -> null
    }
}
