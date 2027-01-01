package com.example.model

sealed class S40Screen(
    val title: String,
    val leftSoftLabel: String = "Select",
    val centerSoftLabel: String = "",
    val rightSoftLabel: String = "Back"
) {
    data object Standby : S40Screen("Standby", "Go to", "Menu", "Names")
    data object MainMenu : S40Screen("Menu", "Options", "Select", "Back")
    data object GoToShortcuts : S40Screen("Go to", "Options", "Select", "Back")
    data object Dialer : S40Screen("Dial", "Options", "Call", "Clear")
    data object ActiveCall : S40Screen("Active call", "Options", "Mute", "Loudsp.")

    // A. Messaging
    data object MessagingHome : S40Screen("Messaging", "Options", "Select", "Back")
    data object MailHome : S40Screen("Mail", "Options", "Open", "Back")
    data object EmailSettings : S40Screen("SMTP settings", "Options", "Edit", "Back")
    data class MessageCompose(
        val type: String = "SMS",
        val initialRecipient: String = "",
        val initialBody: String = "",
        val editDraftId: Long? = null,
        val initialSubject: String = "",
        val initialAttachmentPath: String = "",
        val initialAttachmentName: String = "",
        val initialAttachmentMime: String = "",
        val initialAttachmentSizeKb: Int = 0,
        val initialAttachmentsJson: String = ""
    ) : S40Screen(
        when (type.uppercase()) {
            "MMS" -> "New MMS"
            "AUDIO" -> "Audio msg."
            "FLASH" -> "Flash msg."
            "EMAIL" -> "Write mail"
            else -> "New SMS"
        },
        "Options",
        "",
        "Back"
    )
    data class MessageSendTo(val type: String = "SMS") : S40Screen("Send to", "Options", "Select", "Back")
    data class MessageFolder(
        val folder: String,
        val filterType: String? = null
    ) : S40Screen(
        if (filterType.equals("EMAIL", ignoreCase = true) && folder == "EMAIL") "Mailbox"
        else if (filterType.equals("EMAIL", ignoreCase = true) && folder == "DRAFTS") "Mail drafts"
        else folder,
        "Options",
        "Open",
        "Back"
    )
    data class MessageRead(val messageId: Long) : S40Screen("Message", "Options", "Reply", "Back")
    data object MessageTemplates : S40Screen("Templates", "Options", "Use", "Back")
    data object MessageSettings : S40Screen("Msg. settings", "Options", "Select", "Back")
    data object ServiceCommands : S40Screen("Service cmd", "Options", "Send", "Back")
    data object InstantMessaging : S40Screen("Chat / IM", "Options", "Send", "Back")
    data object VoiceMailbox : S40Screen("Voice msg.", "Call", "Call", "Back")

    // B. Contacts
    data object ContactsList : S40Screen("Contacts", "Options", "New", "Back")
    data class ContactDetail(val contactId: Long) : S40Screen("Contact", "Options", "Call", "Back")
    data class ContactEdit(
        val contactId: Long? = null,
        val startWithNewNumber: Boolean = false
    ) : S40Screen(
        if (contactId == null) "New contact" else "Edit contact",
        if (contactId == null) "Add" else "Save",
        "OK",
        "Back"
    )
    data object ContactGroups : S40Screen("Caller groups", "Options", "View", "Back")
    data object SpeedDial : S40Screen("Speed dials", "Assign", "Assign", "Back")
    data object BusinessCard : S40Screen("My card", "Options", "Send", "Back")
    data object ContactMemory : S40Screen("Memory status", "", "", "Back")

    // C. Call Register
    data object CallRegisterHome : S40Screen("Call register", "Options", "Select", "Back")
    data class CallLogList(val filter: String) : S40Screen(
        when (filter.uppercase()) {
            "ALL" -> "Recent calls"
            "MISSED" -> "Missed calls"
            "RECEIVED" -> "Received calls"
            "DIALLED" -> "Dialled calls"
            else -> filter
        },
        "Options",
        "Call",
        "Back"
    )
    data object CallTimers : S40Screen("Call timers", "Reset", "Reset", "Back")
    data object DataCounters : S40Screen("Packet data", "Reset", "Reset", "Back")
    data object MessageLog : S40Screen("Message log", "Clear", "", "Back")
    data object PositioningLog : S40Screen("Positioning", "", "", "Back")

    // D. Settings
    data object SettingsHome : S40Screen("Settings", "Select", "Open", "Back")
    data object ProfilesList : S40Screen("Profiles", "Options", "Activate", "Back")
    data class ProfileEdit(val profileId: String) : S40Screen("Personalise", "Save", "Change", "Back")
    data object TonesSettings : S40Screen("Tones", "Select", "Change", "Back")
    data class TonePicker(
        val kind: String,
        val targetId: String = ""
    ) : S40Screen(
        title = when (kind) {
            "message", "profile_message" -> "Message alert tone"
            "alarm" -> "Alarm tone"
            else -> "Ringing tone"
        },
        "Select",
        "Select",
        "Back"
    )
    data object DisplaySettings : S40Screen("Display", "Select", "Change", "Back")
    data object DateTimeSettings : S40Screen("Date & time", "Select", "Change", "Back")
    data object ShortcutsSettings : S40Screen("My shortcuts", "Select", "Change", "Back")
    data object ConnectivitySettings : S40Screen("Connectivity", "Select", "Open", "Back")
    data object DualSimSettings : S40Screen("Dual SIM", "Select", "Change", "Back")
    data object BluetoothManager : S40Screen("Bluetooth", "Options", "Select", "Back")
    data object BluetoothPaired : S40Screen("Paired devices", "Options", "Connect", "Back")
    data object BluetoothSearch : S40Screen("Found devices", "Options", "Pair", "Back")
    data object WifiManager : S40Screen("Wi-Fi", "Options", "Select", "Back")
    data object WifiNetworks : S40Screen("WLAN networks", "Options", "Connect", "Back")
    data object WifiHotspot : S40Screen("Hotspot & USB", "Options", "Open", "Back")
    data object CallSettings : S40Screen("Call settings", "Select", "Open", "Back")
    data object CallDivertSettings : S40Screen("Call divert", "Select", "Change", "Back")
    data object CallBarringSettings : S40Screen("Call barring", "Select", "Change", "Back")
    data object PhoneSettings : S40Screen("Phone settings", "Select", "Change", "Back")
    data object LanguagePicker : S40Screen("Language", "Select", "Select", "Back")
    data object EnhancementsSettings : S40Screen("Enhancements", "Select", "Toggle", "Back")
    data object ConfigSettings : S40Screen("APNs", "Options", "Edit", "Back")
    data class ApnEditor(val apnId: String? = null) : S40Screen(
        if (apnId == null) "New APN" else "Edit APN", "Options", "Edit", "Back"
    )
    data object SecuritySettings : S40Screen("Security", "Select", "Open", "Back")
    data object AccessCodesSettings : S40Screen("Access codes", "Select", "Change", "Back")
    data object AccessibilitySettings : S40Screen("Accessibility", "Select", "Toggle", "Back")
    data object LocationSettings : S40Screen("Location", "Select", "Change", "Back")
    data object BootSettings : S40Screen("Boot & Power", "Select", "Change", "Back")
    data object ThemePicker : S40Screen("Themes", "Options", "Apply", "Back")
    data object WallpaperPicker : S40Screen("Wallpaper", "Options", "Apply", "Back")
    data object DeviceInfo : S40Screen("Device info", "", "", "Back")
    data object SoftwareUpdate : S40Screen("SW update", "Check", "Check", "Back")
    data object MemoryStatus : S40Screen("Memory & storage", "Clean", "Select", "Back")
    data object SimServices : S40Screen("SIM services", "Options", "Select", "Back")
    data object EmergencyAlertsSettings : S40Screen("Emergency alerts", "Select", "Toggle", "Back")
    data object EmergencyAlertsHistory : S40Screen("Alert history", "Clear", "OK", "Back")
    data object RestoreFactory : S40Screen("Restore factory sett.", "Select", "Select", "Back")

    // E. Gallery & File Manager
    data object GalleryHome : S40Screen("Gallery", "Options", "Open", "Back")
    data class GalleryFolder(val folder: String, val storage: String = "All") :
        S40Screen(folder, "Options", "Open", "Back")
    data class FileManagerHome(val pickMode: Boolean = false) :
        S40Screen(if (pickMode) "Select file" else "Files", if (pickMode) "Select" else "Options", "Open", "Back")
    data class FileManagerFolder(
        val folder: String,
        val storage: String = "Phone",
        val pickMode: Boolean = false
    ) : S40Screen(
        if (pickMode) "Select file" else folder,
        if (pickMode) "Select" else "Options",
        if (pickMode) "Select" else "Open",
        "Back"
    )
    data class FileDetail(val fileId: Long) : S40Screen("Photo", "Options", "Zoom+", "Back")
    data class ImageEditor(val fileId: Long) : S40Screen("Image editor", "Options", "Apply", "Back")
    data class Slideshow(val startFileId: Long? = null) : S40Screen("Slideshow", "Options", "Pause", "Back")

    // F. Media
    data object MediaHome : S40Screen("Videos", "Options", "Play", "Back")
    data object MusicSongs : S40Screen("Music", "Options", "Play", "Back")
    data object Playlists : S40Screen("Playlists", "Options", "Open", "Back")
    data class PlaylistDetail(val playlistId: Long, val playlistName: String = "Playlist") :
        S40Screen(playlistName, "Options", "Play", "Back")
    data object CameraApp : S40Screen("Camera", "Options", "Capture", "Back")
    data object VideoRecorder : S40Screen("Video", "Options", "Record", "Back")
    data class VideoPlayer(val fileId: Long) : S40Screen("Video player", "Options", "Pause", "Back")
    data object MusicPlayer : S40Screen("Now playing", "Options", "Play", "Back")
    data object EqualizerSettings : S40Screen("Equalizer", "Select", "Apply", "Back")
    data object FmRadio : S40Screen("Live Radio", "Options", "Play", "Back")
    data object RadioCountryPicker : S40Screen("Country", "Cancel", "Select", "")
    data object VoiceRecorder : S40Screen("Recorder", "Options", "Record", "Back")

    // G. Organiser
    data object OrganiserHome : S40Screen("Organiser", "Select", "Open", "Back")
    data object AlarmClock : S40Screen("Alarm clock", "Options", "Toggle", "Back")
    data class AlarmRepeatDays(val alarmId: Long) : S40Screen("Repeat days", "Options", "Toggle", "Back")
    data object CalendarMonth : S40Screen("Calendar", "Options", "Open", "Back")
    data object ToDoList : S40Screen("To-do list", "Options", "Toggle", "Back")
    data object NotesList : S40Screen("Untitled", "Options", "Open", "Back")
    data class NoteEdit(val noteId: Long? = null, val initialTitle: String = "Untitled") : S40Screen(
        initialTitle.ifBlank { "Untitled" }, "Options", "Save", "Back"
    )
    data object Calculator : S40Screen("Calculator", "Options", "=", "Back")
    data object CountdownTimer : S40Screen("Timer", "Options", "Start", "Back")
    data object Stopwatch : S40Screen("Stopwatch", "Options", "Start", "Back")

    // H. Applications & J2ME
    data object ApplicationsHome : S40Screen("Apps", "Options", "Open", "Back")
    data class AppCategory(val category: String) :
        S40Screen("Apps", "Options", "Open", "Back")
    data class J2meRunner(val appId: String) : S40Screen("MIDlet", "Options", "Action", "Pause")
    data object J2meInstaller : S40Screen("Install app", "Options", "Install", "Back")
    data object J2meCompatReport : S40Screen("Java info", "", "", "Back")
    data object PermissionManagerScreen : S40Screen("Applications", "Options", "Manage", "Back")
    data class AppPermissionDetail(val appId: String) : S40Screen("App info", "Options", "Select", "Back")
    data object PermissionHistory : S40Screen("Access log", "Clear", "", "Back")

    // I. Browser (Classic Nokia S40 Softkeys: Left = Options/Select, Right = Back)
    data object WebHome : S40Screen("Internet", "Select", "Open", "Back")
    data class BrowserAddressBar(val initialUrl: String = "") :
        S40Screen("Go to address", "Options", "Go", "Back")
    data class WebBrowserView(
        val initialUrl: String = "https://www.google.com",
        val isMailApp: Boolean = false
    ) : S40Screen("", "Options", "Open", "Back")
    data class BookmarksList(val folder: String = "Bookmarks") : S40Screen(folder, "Options", "Open", "Back")
    data object BrowserDownloads : S40Screen("Downloads", "Options", "Open", "Back")
    data object BrowserTabs : S40Screen("Tabs", "Options", "Open", "Back")
    data object BrowserPageInfo : S40Screen("Page info", "", "", "Back")
    data object BrowserSettings : S40Screen("Settings", "Select", "Toggle", "Back")
}

data class ContextOption(
    val id: String,
    val label: String,
    val action: () -> Unit
)

data class S40Dialog(
    val title: String,
    val message: String,
    val isConfirm: Boolean = false,
    val isError: Boolean = false,
    val isInput: Boolean = false,
    val isPassword: Boolean = false,
    val isNumeric: Boolean = false,
    val isTimeInput: Boolean = false,
    val is24hTime: Boolean = true,
    val inputType: com.example.engine.NokiaInputType? = null,
    val inputLabel: String = "",
    val inputInitial: String = "",
    val maxLength: Int? = null,
    val leftSoftLabel: String = "OK",
    val rightSoftLabel: String = "",
    val confirmOnRight: Boolean = false,
    val onConfirmText: ((String) -> Unit)? = null,
    val onConfirm: (() -> Unit)? = null,
    val onDismiss: (() -> Unit)? = null
) {
    fun resolvedInputType(): com.example.engine.NokiaInputType {
        inputType?.let { return it }
        if (isTimeInput) return com.example.engine.NokiaInputType.TIME
        val lbl = inputLabel.lowercase(java.util.Locale.US)
        if (lbl.contains("dd/mm/yyyy") || lbl.contains("date")) return com.example.engine.NokiaInputType.DATE
        if (lbl.contains("hh:mm") || lbl == "time") return com.example.engine.NokiaInputType.TIME
        if (isPassword && isNumeric) return com.example.engine.NokiaInputType.PIN
        if (isPassword) return com.example.engine.NokiaInputType.PASSWORD
        if (lbl.contains("phone") || lbl.contains("smsc") || lbl.contains("dtmf")) return com.example.engine.NokiaInputType.PHONE
        if (isNumeric || lbl.contains("number") || lbl.contains("pin") || lbl.contains("puk") || lbl.contains("code")) {
            return com.example.engine.NokiaInputType.NUMBER
        }
        if (lbl.contains("email") || lbl.contains("e-mail")) return com.example.engine.NokiaInputType.EMAIL
        if (lbl.contains("url") || lbl.contains("web address")) return com.example.engine.NokiaInputType.URL
        return com.example.engine.NokiaInputType.TEXT
    }
}

data class CallParticipant(
    val id: Int,
    val number: String,
    val contactName: String,
    val isHeld: Boolean = false,
    val isInConference: Boolean = false,
    val isConnected: Boolean = false,
    val durationSeconds: Int = 0
)

data class InCallState(
    val number: String,
    val contactName: String,
    val isIncoming: Boolean = false,
    val isConnected: Boolean = false,
    val isMuted: Boolean = false,
    val isSpeaker: Boolean = false,
    val isHeld: Boolean = false,
    val durationSeconds: Int = 0,
    val simSlot: String = "SIM 1",
    val callerIdHidden: Boolean = false,
    val statusNote: String = "",
    val participants: List<CallParticipant> = emptyList(),
    val isConference: Boolean = false,
    val conferenceHeld: Boolean = false,
    val dtmfBuffer: String = ""
) {
    val activeParticipant: CallParticipant?
        get() = participants.firstOrNull { !it.isHeld } ?: participants.firstOrNull()
    val heldParticipant: CallParticipant?
        get() = participants.firstOrNull { it.isHeld && !it.isInConference }
}

data class AlarmRingingState(
    val alarmId: Long,
    val label: String,
    val timeHm: String,
    val snoozeCount: Int = 0,
    val isSnoozedRing: Boolean = false,
    val isPreview: Boolean = false,
    val wokenFromPowerOff: Boolean = false
)

data class SymbolPickerState(
    val activeTab: Int = 0, // 0 = Emoji, 1 = Symbol
    val inTabBar: Boolean = true,
    val selectedIndex: Int = 0,
    val onInsert: (String) -> Unit = {}
)
