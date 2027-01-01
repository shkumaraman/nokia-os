package com.example.ui.components

import com.example.browser.BrowserTabState
import com.example.data.AlarmEntity
import com.example.data.BookmarkEntity
import com.example.data.BrowserDownloadEntity
import com.example.data.CallLogEntity
import com.example.data.CalendarEventEntity
import com.example.data.ContactEntity
import com.example.data.J2meAppEntity
import com.example.data.MessageEntity
import com.example.data.NoteEntity
import com.example.data.PermissionLogEntity
import com.example.engine.ProfileConfig
import com.example.engine.S40Settings
import com.example.engine.SoundEngine
import com.example.model.S40Language
import com.example.model.S40ProfileId
import com.example.model.S40Screen
import com.example.model.S40ThemePreset
import com.example.model.S40Wallpaper
import com.example.sdk.NokiaDisplayProfile
import com.example.sdk.NokiaScaleMode

/**
 * Pure data payload sent to libnokia_os.so's C++20 NokiaFramebufferRenderer.
 * mode: 0 = built-in C++ screen (Standby / MainMenu grid/list), 1 = dynamic scrolling list, 2 = dynamic document card.
 */
data class CppFbPayload(
    val mode: Int = 0,
    val headerTitle: String = "",
    val headerBadge: String = "",
    val softLeft: String = "",
    val softCenter: String = "",
    val softRight: String = "",
    val activeRowIndex: Int = -1,
    val showRadioDots: Boolean = false,
    val showMainMenuIcons: Boolean = false,
    val rowLabels: Array<String> = emptyArray(),
    val rowValues: Array<String> = emptyArray(),
    val bodyText: String = "",
    val isGridScreen: Boolean = false,
    val heroValue: String = "",
    val heroSub: String = "",
    val heroStatus: String = "",
    val heroDarkSurface: Boolean = false,
    val heroProgress: Int = -1,
    val heroBars: Int = 0,
    val calYear: Int = 2026,
    val calMonth: Int = 0,
    val calSelectedDay: Int = 1,
    val calTodayDay: Int = 0,
    val calEventMask: Int = 0,
    val j2meScaleMode: Int = 0,
    val j2meTargetW: Int = 128,
    val j2meTargetH: Int = 160,
    val j2meTick: Int = 0,
    val j2meBitmap: android.graphics.Bitmap? = null,
    val rowIcons: IntArray = IntArray(0),
    val rowBarPercents: IntArray = IntArray(0),
    val rowIconPaths: Array<String> = emptyArray(),
    val rowSubtitles: Array<String> = emptyArray(),
    val showChevrons: Boolean = false,
    val stackedForm: Boolean = false
) {
    fun extraInts(): IntArray = intArrayOf(
        heroProgress,
        heroBars,
        calYear,
        calMonth,
        calSelectedDay,
        calTodayDay,
        calEventMask,
        (if (showChevrons) 1 else 0) or (if (stackedForm) 2 else 0),
        j2meScaleMode,
        j2meTargetW,
        j2meTargetH,
        j2meTick
    )
}

/**
 * Row icon IDs synced 1:1 with pure C++20 `nokia::NokiaRowIcon` in `NokiaFbIcons.hpp`.
 */
object NokiaRowIconIds {
    const val NONE = 0
    const val DRIVE_PHONE = 1
    const val DRIVE_SD = 2
    const val FOLDER = 3
    const val FOLDER_IMAGES = 4
    const val FOLDER_VIDEOS = 5
    const val FOLDER_MUSIC = 6
    const val FOLDER_RECORDINGS = 7
    const val FOLDER_APPS = 8
    const val FOLDER_OTHERS = 9
    const val FILE_IMAGE = 10
    const val FILE_AUDIO = 11
    const val FILE_VIDEO = 12
    const val FILE_DOC = 13
    const val FILE_JAVA_CUP = 14
    const val FILE_ARCHIVE = 15
    const val FILE_OTHER = 16
    const val APP_JAVA = 17
    const val APP_GAME = 18
    const val SET_PROFILES = 19
    const val SET_TONES = 20
    const val SET_DISPLAY = 21
    const val SET_DATETIME = 22
    const val SET_SHORTCUTS = 23
    const val SET_CONNECTIVITY = 24
    const val SET_LOCATION = 25
    const val SET_CALL = 26
    const val SET_DUAL_SIM = 27
    const val SET_PHONE = 28
    const val SET_ENHANCEMENTS = 29
    const val SET_CONFIG = 30
    const val SET_SECURITY = 31
    const val SET_ACCESSIBILITY = 32
    const val SET_EMERGENCY = 33
    const val SET_PERMISSIONS = 34
    const val SET_MEMORY = 35
    const val SET_DEVICE_INFO = 36
    const val SET_RESTORE = 37
}

fun rowIconForFolderKey(folderKey: String): Int {
    val clean = folderKey.trim().trim('/').lowercase(java.util.Locale.US)
    return when (clean) {
        "images", "graphics", "photos" -> NokiaRowIconIds.FOLDER_IMAGES
        "videos" -> NokiaRowIconIds.FOLDER_VIDEOS
        "music", "tones" -> NokiaRowIconIds.FOLDER_MUSIC
        "recordings" -> NokiaRowIconIds.FOLDER_RECORDINGS
        "apps", "games", "java" -> NokiaRowIconIds.FOLDER_APPS
        "others", "themes" -> NokiaRowIconIds.FOLDER_OTHERS
        else -> NokiaRowIconIds.FOLDER
    }
}

fun rowIconForFile(name: String, mimeType: String, folder: String = ""): Int {
    val lower = name.lowercase(java.util.Locale.US)
    val mime = mimeType.lowercase(java.util.Locale.US)
    return when {
        lower.endsWith(".jar") || lower.endsWith(".jad") -> NokiaRowIconIds.FILE_JAVA_CUP
        mime.startsWith("image/") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".gif") || lower.endsWith(".webp") ||
            lower.endsWith(".bmp") -> NokiaRowIconIds.FILE_IMAGE
        com.example.engine.FileStorageEngine.isVideoFile(name, mimeType, folder) -> NokiaRowIconIds.FILE_VIDEO
        com.example.engine.FileStorageEngine.isAudioFile(name, mimeType, folder) -> NokiaRowIconIds.FILE_AUDIO
        lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z") ||
            lower.endsWith(".tar") || lower.endsWith(".gz") -> NokiaRowIconIds.FILE_ARCHIVE
        mime.startsWith("text/") || lower.endsWith(".txt") || lower.endsWith(".pdf") ||
            lower.endsWith(".doc") || lower.endsWith(".docx") || lower.endsWith(".csv") ||
            lower.endsWith(".xml") || lower.endsWith(".json") || lower.endsWith(".html") ||
            lower.endsWith(".md") || lower.endsWith(".vcf") -> NokiaRowIconIds.FILE_DOC
        else -> NokiaRowIconIds.FILE_OTHER
    }
}

fun rowIconForJ2meApp(app: J2meAppEntity): Int =
    if (app.category.equals("Games", ignoreCase = true)) NokiaRowIconIds.APP_GAME
    else NokiaRowIconIds.APP_JAVA

fun jarIconPathForJ2meApp(app: J2meAppEntity): String {
    val raw = app.midletClass
    return if (com.example.engine.FileStorageEngine.isRealFilePath(raw) &&
        raw.endsWith(".jar", ignoreCase = true)
    ) raw else ""
}

fun formatItemCountLabel(count: Int): String = when {
    count <= 0 -> "Empty"
    count == 1 -> "1 item"
    else -> "$count items"
}

/**
 * Transliterates common Unicode punctuation/symbols into clean 7-bit ASCII
 * for the C++20 5x7 bitmap renderer so multi-byte glyphs never appear as "???".
 */
fun sanitizeNokiaAscii(text: String): String {
    if (text.isEmpty()) return text
    var fastAscii = true
    for (i in text.indices) {
        val c = text[i].code
        if (c < 32 && c != 10 || c > 126) {
            fastAscii = false
            break
        }
    }
    if (fastAscii) return text
    val sb = StringBuilder(text.length + 4)
    for (ch in text) {
        when (ch) {
            '\n', '\r', '\t' -> sb.append(if (ch == '\t') ' ' else '\n')
            '\u2022', '\u2023', '\u25E6', '\u2713', '\u2714' -> sb.append('*')
            '\u2013', '\u2014', '\u2212' -> sb.append('-')
            '\u00D7' -> sb.append('x')
            '\u00F7' -> sb.append('/')
            '\u2026' -> sb.append("...")
            '\u2192' -> sb.append("->")
            '\u2190' -> sb.append("<-")
            '\u2018', '\u2019' -> sb.append('\'')
            '\u201C', '\u201D' -> sb.append('"')
            '\u00B0' -> sb.append(" deg")
            '\u00A0' -> sb.append(' ')
            else -> if (ch.code in 32..126) sb.append(ch)
        }
    }
    return sb.toString()
}

/**
 * Maps Nokia Series 40 screens onto pure C++20 framebuffer payloads using real live state.
 * Returns null only for screens that require Android native surfaces/IME/custom media views
 * (Camera preview, Video playback, Chromium viewport, Photo editor/viewer, Text input editors, J2ME canvas, etc.).
 */
fun buildCppFbPayload(
    screen: S40Screen,
    settings: S40Settings,
    isOsPowerSaveMode: Boolean,
    showSimServices: Boolean,
    contacts: List<ContactEntity>,
    messages: List<MessageEntity>,
    callLogs: List<CallLogEntity>,
    events: List<CalendarEventEntity>,
    notes: List<NoteEntity>,
    alarms: List<AlarmEntity>,
    bookmarks: List<BookmarkEntity>,
    downloads: List<BrowserDownloadEntity>,
    tabs: List<BrowserTabState>,
    j2meApps: List<J2meAppEntity>,
    permLogs: List<PermissionLogEntity>,
    stkMenu: Pair<String, List<String>>,
    emergencyHistoryLines: List<String>,
    deviceInfoRows: List<Pair<String, String>>,
    memoryStatusRows: List<Pair<String, String>>,
    swUpdateRows: List<Pair<String, String>>,
    pageInfoText: String,
    eqPreset: String,
    stereoWidening: Boolean,
    contactSearch: String = "",
    profileDraft: Pair<S40ProfileId, ProfileConfig>? = null,
    btOn: Boolean = settings.bluetoothOn,
    btDevices: List<com.example.nativeos.NokiaNativeBridge.BtDeviceRecord> = emptyList(),
    btScanning: Boolean = false,
    wifiOn: Boolean = false,
    wifiNetworks: List<com.example.nativeos.NokiaNativeBridge.WifiNetworkRecord> = emptyList(),
    wifiScanning: Boolean = false,
    wifiLabel: String = "Off",
    hotspotLiveInfo: com.example.platform.HotspotLiveInfo = com.example.platform.HotspotLiveInfo(),
    engineDiag: String = "Nokia Chromium",
    standbySoftLeft: String = "Go to",
    standbySoftCenter: String = "Menu",
    standbySoftRight: String = "Names",
    selectedIndex: Int = 0,
    apnProfiles: List<com.example.engine.ApnProfile> = emptyList(),
    activeApnId: String = "",
    apnDraft: com.example.engine.ApnProfile? = null
): CppFbPayload? {
    fun list(
        title: String,
        rows: List<Pair<String, String>>,
        left: String = screen.leftSoftLabel,
        center: String = screen.centerSoftLabel,
        right: String = screen.rightSoftLabel,
        badge: String = "",
        activeRow: Int = -1,
        radio: Boolean = false,
        menuIcons: Boolean = false,
        rowIcons: IntArray = IntArray(0),
        rowSubtitles: List<String> = emptyList(),
        showChevrons: Boolean = false,
        stackedForm: Boolean = false
    ) = CppFbPayload(
        mode = 1,
        headerTitle = title,
        headerBadge = badge,
        softLeft = left,
        softCenter = center,
        softRight = right,
        activeRowIndex = activeRow,
        showRadioDots = radio,
        showMainMenuIcons = menuIcons,
        rowLabels = Array(rows.size) { rows[it].first },
        rowValues = Array(rows.size) { rows[it].second },
        rowIcons = rowIcons,
        rowSubtitles = if (rowSubtitles.isEmpty()) emptyArray() else Array(rowSubtitles.size) { rowSubtitles[it] },
        showChevrons = showChevrons,
        stackedForm = stackedForm
    )

    fun doc(
        title: String,
        body: String,
        left: String = screen.leftSoftLabel,
        center: String = screen.centerSoftLabel,
        right: String = screen.rightSoftLabel
    ) = CppFbPayload(
        mode = 2,
        headerTitle = title,
        softLeft = left,
        softCenter = center,
        softRight = right,
        bodyText = body
    )

    fun onOff(v: Boolean) = if (v) "On" else "Off"

    return when (screen) {
        is S40Screen.Standby -> CppFbPayload(
            mode = 0,
            softLeft = standbySoftLeft,
            softCenter = standbySoftCenter,
            softRight = standbySoftRight
        )
        is S40Screen.MainMenu -> CppFbPayload(
            mode = 0,
            softLeft = "Options",
            softCenter = "Select",
            softRight = "Back",
            showMainMenuIcons = true,
            isGridScreen = settings.menuLayout == "grid"
        )
        is S40Screen.SettingsHome -> list(
            title = "Settings",
            rows = listOf(
                "Profiles" to settings.activeProfile.displayName,
                "Tones" to settings.effectiveRingtone,
                "Display" to settings.theme.displayName,
                "Date & time" to (if (settings.time24h) "24h" else "12h"),
                "My shortcuts" to "",
                "Connectivity" to (if (settings.flightMode) "Flight" else "Ready"),
                "Location" to onOff(settings.locationEnabled),
                "Call settings" to "",
                "Dual SIM" to settings.dualSimMode,
                "Phone" to settings.language.englishName,
                "Enhancements" to "",
                "Configuration" to (apnProfiles.find { it.id == activeApnId }?.name ?: settings.configApn),
                "Security" to (if (settings.pinRequest) "PIN On" else "Open"),
                "Accessibility" to "",
                "Emergency alerts" to onOff(settings.emergencyExtremeAlerts),
                "Applications" to "${j2meApps.size}",
                "Memory" to "",
                "Device info" to settings.modelProfile.displayName,
                "Restore factory" to ""
            ),
            rowSubtitles = listOf(
                "Sound & alert modes",
                "Ringtone, volume, vibrate",
                "Theme, wallpaper, brightness",
                "Clock format & time zone",
                "Softkeys & navi keys",
                "Wi-Fi, Bluetooth, hotspot",
                "Positioning & SUPL",
                "Divert, barring, waiting",
                "SIM names & defaults",
                "Language, flight, power",
                "Headset & charger",
                "Mobile APN profiles",
                "PIN, guard, access codes",
                "Contrast & focus cues",
                "Broadcast threat alerts",
                "Permissions & uninstall",
                "Storage & drive status",
                "Model, OS & SW update",
                "Reset settings or data"
            ),
            rowIcons = IntArray(19) { NokiaRowIconIds.SET_PROFILES + it },
            showChevrons = true
        )
        is S40Screen.DisplaySettings -> list(
            title = "Display",
            rows = listOf(
                "Wallpaper" to settings.wallpaperDisplayLabel,
                "Theme" to settings.theme.displayName,
                "Menu view" to settings.menuLayout.replaceFirstChar { it.uppercase() },
                "Active standby" to onOff(settings.activeStandby),
                "Font colour" to settings.standbyFontColor.replaceFirstChar { it.uppercase() },
                "Font size" to settings.fontSize,
                "Nav key icons" to (if (settings.showNavKeyIcons) "Shown" else "Hidden"),
                "Brightness" to "${settings.displayBrightness}/5",
                "Screen timeout" to settings.formatBacklightTimeout(),
                "Always-on display" to onOff(settings.alwaysOnDisplay),
                "Screen saver" to settings.screenSaver,
                "Power saver" to onOff(settings.powerSaver || isOsPowerSaveMode),
                "App resolution" to NokiaDisplayProfile.fromId(settings.displayResProfile).label,
                "Game scaling" to NokiaScaleMode.fromId(settings.gameScaleMode).label
            )
        )
        is S40Screen.DateTimeSettings -> list(
            title = "Date & time",
            rows = listOf(
                "Set time" to "",
                "Time format" to (if (settings.time24h) "24-hour" else "12-hour"),
                "Date format" to settings.dateFormat,
                "Auto update" to onOff(settings.autoTimeUpdate),
                "Time zone" to settings.timeZone,
                "Alarm snooze" to "${settings.alarmSnoozeMinutes} min"
            )
        )
        is S40Screen.ShortcutsSettings -> list(
            title = "My shortcuts",
            rows = listOf(
                "Left softkey" to settings.leftSoftShortcut,
                "Right softkey" to settings.rightSoftShortcut,
                "Navi up" to settings.upShortcut,
                "Navi down" to settings.downShortcut,
                "Navi left" to settings.leftShortcut,
                "Navi right" to settings.rightShortcut
            )
        )
        is S40Screen.DualSimSettings -> list(
            title = "Dual SIM",
            rows = listOf(
                "SIM mode" to settings.dualSimMode,
                "SIM 1 name" to settings.sim1Name,
                "SIM 2 name" to settings.sim2Name,
                "Default call" to settings.defaultCallSim,
                "Default SMS" to settings.defaultSmsSim,
                "Default data" to settings.defaultDataSim
            )
        )
        is S40Screen.ConnectivitySettings -> list(
            title = "Connectivity",
            rows = listOf(
                "Bluetooth" to onOff(btOn),
                "Wi-Fi" to wifiLabel,
                "Hotspot & USB" to onOff(settings.wifiHotspotOn),
                "Mobile data" to onOff(settings.mobileDataEnabled),
                "Flight mode" to onOff(settings.flightMode),
                "USB mode" to settings.usbMode
            ),
            rowSubtitles = listOf(
                "Pair & share nearby",
                "Wireless networks",
                "Tethering & gateway",
                "Cellular packet data",
                "Disable wireless radios",
                "Cable connection mode"
            ),
            showChevrons = true
        )
        is S40Screen.BluetoothManager -> {
            val pairedCount = btDevices.count { it.paired }
            list(
                title = "Bluetooth",
                badge = if (btScanning) "SCAN" else if (btOn) "ON" else "",
                rows = listOf(
                    "Bluetooth" to onOff(btOn),
                    "Search for devices" to (if (btScanning) "Scanning..." else ""),
                    "Paired devices" to (if (pairedCount > 0) "$pairedCount" else "None"),
                    "Visibility" to (if (settings.bluetoothVisible) "Shown" else "Hidden"),
                    "Device label" to sanitizeNokiaAscii(settings.bluetoothName)
                )
            )
        }
        is S40Screen.BluetoothPaired -> {
            val paired = btDevices.filter { it.paired }
            if (paired.isEmpty()) {
                doc(
                    title = "Paired devices",
                    body = "No paired Bluetooth devices.\n\nPress Search to find a nearby phone, headset, or speaker.",
                    left = "Options",
                    center = "Search",
                    right = "Back"
                )
            } else {
                val activeRow = selectedIndex.coerceIn(0, paired.lastIndex)
                val focused = paired.getOrNull(activeRow)
                list(
                    title = "Paired devices",
                    badge = "${paired.size}",
                    rows = paired.map { dev ->
                        val status = when {
                            dev.connected -> "Connected"
                            dev.deviceClass != com.example.nativeos.NokiaNativeBridge.BtDeviceClass.UNKNOWN -> dev.deviceClass.label
                            else -> "Paired"
                        }
                        sanitizeNokiaAscii(dev.name.ifBlank { dev.address }) to status
                    },
                    left = "Options",
                    center = if (focused?.connected == true) "Disc." else "Connect",
                    right = "Back"
                )
            }
        }
        is S40Screen.BluetoothSearch -> {
            val found = btDevices.filter { !it.paired }
            if (found.isEmpty()) {
                doc(
                    title = "Found devices",
                    body = if (btScanning) {
                        "Searching for nearby Bluetooth devices...\n\nMake sure the other device has Bluetooth on and visibility enabled."
                    } else {
                        "No new Bluetooth devices found.\n\nPress Search to scan for nearby devices."
                    },
                    left = "Options",
                    center = if (btScanning) "Stop" else "Search",
                    right = "Back"
                )
            } else {
                list(
                    title = "Found devices",
                    badge = if (btScanning) "SCAN" else "${found.size}",
                    rows = found.map { dev ->
                        val rssiTag = "${dev.rssi}dBm"
                        val tag = if (dev.deviceClass != com.example.nativeos.NokiaNativeBridge.BtDeviceClass.UNKNOWN) {
                            "${dev.deviceClass.label} $rssiTag"
                        } else {
                            rssiTag
                        }
                        sanitizeNokiaAscii(dev.name.ifBlank { dev.address }) to tag
                    },
                    left = "Options",
                    center = "Pair",
                    right = "Back"
                )
            }
        }
        is S40Screen.WifiManager -> {
            val connectedNet = wifiNetworks.firstOrNull { it.connected }
            val statusVal = when {
                connectedNet != null -> sanitizeNokiaAscii(connectedNet.ssid)
                wifiOn -> "Not connected"
                else -> "Off"
            }
            list(
                title = "Wi-Fi",
                badge = if (wifiScanning) "SCAN" else if (wifiOn) "ON" else "",
                rows = listOf(
                    "Wi-Fi" to onOff(wifiOn),
                    "Search WLAN" to (if (wifiScanning) "Scanning..." else "${wifiNetworks.size} found"),
                    "Connected" to statusVal,
                    "System panel" to "Open"
                )
            )
        }
        is S40Screen.WifiNetworks -> {
            if (wifiNetworks.isEmpty()) {
                doc(
                    title = "WLAN networks",
                    body = if (wifiScanning) {
                        "Scanning for nearby WLAN networks...\n\nMake sure Wi-Fi is switched on."
                    } else if (!wifiOn) {
                        "Wi-Fi is turned off.\n\nSwitch on Wi-Fi first to scan nearby networks."
                    } else {
                        "No WLAN networks found.\n\nPress Search to scan for nearby access points."
                    },
                    left = "Options",
                    center = if (wifiScanning) "Refresh" else "Search",
                    right = "Back"
                )
            } else {
                val activeRow = selectedIndex.coerceIn(0, wifiNetworks.lastIndex)
                val focused = wifiNetworks.getOrNull(activeRow)
                list(
                    title = "WLAN networks",
                    badge = if (wifiScanning) "SCAN" else "${wifiNetworks.size}",
                    rows = wifiNetworks.map { net ->
                        val secTag = if (net.security == com.example.nativeos.NokiaNativeBridge.WifiSecurity.OPEN) "Open" else net.security.label
                        val status = when {
                            net.connected -> "Connected"
                            net.saved -> "Saved $secTag"
                            else -> "$secTag ${net.rssi}dBm"
                        }
                        sanitizeNokiaAscii(net.ssid) to status
                    },
                    left = "Options",
                    center = if (focused?.connected == true) "Disc." else "Connect",
                    right = "Back"
                )
            }
        }
        is S40Screen.WifiHotspot -> {
            val activeHotspot = settings.wifiHotspotOn || hotspotLiveInfo.active
            val displaySsid = hotspotLiveInfo.liveSsid.ifBlank { settings.wifiHotspotSsid }
            val displayPw = hotspotLiveInfo.livePassword.ifBlank { settings.wifiHotspotPassword }
            val statusText = when {
                hotspotLiveInfo.active && hotspotLiveInfo.gatewayIp.isNotBlank() ->
                    "Live (${hotspotLiveInfo.clientCount} clients)"
                activeHotspot -> "On"
                else -> "Off"
            }
            val gatewayText = if (hotspotLiveInfo.active && hotspotLiveInfo.gatewayIp.isNotBlank()) {
                "${hotspotLiveInfo.gatewayIp} | ${hotspotLiveInfo.clientCount} clients"
            } else {
                "System tethering"
            }
            list(
                title = "Hotspot & USB",
                badge = if (activeHotspot) "AP" else "",
                rows = listOf(
                    "Wi-Fi hotspot" to statusText,
                    "Network name" to sanitizeNokiaAscii(displaySsid),
                    "Password" to if (displayPw.isBlank()) "Unset" else "********",
                    "Security" to settings.wifiHotspotSecurity,
                    "Gateway / USB" to sanitizeNokiaAscii(gatewayText)
                )
            )
        }
        is S40Screen.LocationSettings -> list(
            title = "Location",
            rows = listOf(
                "Positioning" to (if (settings.flightMode) "Flight" else onOff(settings.locationEnabled)),
                "Mode" to settings.locationMode,
                "SUPL server" to settings.locationServer,
                "Status" to "View",
                "App permissions" to ""
            )
        )
        is S40Screen.CallSettings -> list(
            title = "Call settings",
            rows = listOf(
                "Call divert" to onOff(settings.hasAnyCallDivert),
                "Call barring" to onOff(settings.hasAnyCallBarring),
                "Call waiting" to onOff(settings.callWaiting),
                "Anykey answer" to onOff(settings.anykeyAnswer),
                "Auto redial" to onOff(settings.autoRedial),
                "Speed dialling" to onOff(settings.speedDialing),
                "Voice clarity" to onOff(settings.voiceClarity),
                "Call summary" to onOff(settings.summaryAfterCall),
                "Send my ID" to settings.callerId
            )
        )
        is S40Screen.CallDivertSettings -> list(
            title = "Call divert",
            rows = listOf(
                "All voice calls" to onOff(settings.divertAllCalls),
                "If busy" to onOff(settings.divertIfBusy),
                "If not answered" to onOff(settings.divertIfNotAnswered),
                "Out of reach" to onOff(settings.divertIfOutOfReach),
                "Divert number" to settings.divertNumber.ifBlank { "Not set" },
                "Cancel all" to ""
            )
        )
        is S40Screen.CallBarringSettings -> list(
            title = "Call barring",
            rows = listOf(
                "All outgoing" to onOff(settings.callBarringOutgoing),
                "International" to onOff(settings.callBarringInternational),
                "All incoming" to onOff(settings.callBarringIncoming),
                "Cancel all" to ""
            )
        )
        is S40Screen.PhoneSettings -> list(
            title = "Phone settings",
            rows = listOf(
                "Language" to settings.language.englishName,
                "Flight mode" to onOff(settings.flightMode),
                "Auto keyguard" to onOff(settings.autoKeyguard),
                "Welcome note" to settings.welcomeNote.ifBlank { "None" },
                "SIM & network" to "View",
                "Battery saver" to onOff(settings.batterySaver)
            )
        )
        is S40Screen.EnhancementsSettings -> list(
            title = "Enhancements",
            rows = listOf(
                "Headset answer" to onOff(settings.headsetAutoAnswer),
                "Charger lights" to onOff(settings.chargerLightsOn),
                "Loopset" to onOff(settings.loopsetConnected)
            )
        )
        is S40Screen.ConfigSettings -> {
            val effectiveActiveId = activeApnId.ifBlank { apnProfiles.firstOrNull()?.id.orEmpty() }
            list(
                title = "APNs",
                rows = apnProfiles.map { p ->
                    val marker = if (p.id == effectiveActiveId) "Active" else ""
                    val label = if (p.id == effectiveActiveId) "* ${p.name}" else p.name
                    label to marker.ifBlank { p.apn }
                }
            )
        }
        is S40Screen.ApnEditor -> {
            val draft = apnDraft ?: com.example.engine.ApnProfile()
            val rows = com.example.engine.ApnManager.editorRows(draft)
            val pickerLabels = setOf("Auth type", "APN protocol", "Roaming proto", "Bearer", "MVNO type")
            val hints = rows.map { (lbl, value) ->
                when {
                    lbl in pickerLabels -> "PICKER_CHEV"
                    value == "Not set" -> "PLACEHOLDER"
                    else -> ""
                }
            }
            list(
                title = if (screen.apnId == null) "New APN" else "Edit APN",
                rows = rows,
                rowSubtitles = hints,
                stackedForm = true
            )
        }
        is S40Screen.SecuritySettings -> list(
            title = "Security",
            rows = listOf(
                "PIN request" to onOff(settings.pinRequest),
                "Call barring" to onOff(settings.hasAnyCallBarring),
                "Fixed dialling" to onOff(settings.fixedDialling),
                "Security guard" to onOff(settings.securityKeyguard),
                "Access codes" to "",
                "Change sec code" to ""
            )
        )
        is S40Screen.AccessCodesSettings -> list(
            title = "Access codes",
            rows = listOf(
                "Change PIN" to "Left: ${settings.simPinRetriesLeft}",
                "Change PIN2" to "",
                "PUK unlock" to "Left: ${settings.simPukRetriesLeft}",
                "Change sec code" to ""
            )
        )
        is S40Screen.AccessibilitySettings -> list(
            title = "Accessibility",
            rows = listOf(
                "High contrast" to onOff(settings.a11yHighContrastFocus),
                "Focus ring" to onOff(settings.a11ySelectionHighlight),
                "Pointer speed" to String.format(java.util.Locale.US, "%.1fx", settings.a11yPointerSpeed),
                "Font size" to settings.fontSize,
                "Long-press" to "${settings.a11yLongPressMs}ms",
                "Key repeat" to "${settings.a11yKeyRepeatMs}ms",
                "Announcements" to onOff(settings.a11yAnnouncements),
                "Voice readout" to onOff(settings.a11yTtsEnabled)
            )
        )
        is S40Screen.BootSettings -> list(
            title = "Boot & Power",
            rows = listOf(
                "Boot style" to settings.bootStyle.name,
                "Fast boot" to onOff(settings.fastBootEnabled),
                "Crash recovery" to onOff(settings.crashRecoveryEnabled),
                "Boot sound" to onOff(settings.bootSoundEnabled),
                "Allow skip" to onOff(settings.bootSkipAllowed),
                "Recovery boot" to "",
                "Restart phone" to "",
                "Power off" to "",
                "Last boot info" to ""
            )
        )
        is S40Screen.EmergencyAlertsSettings -> list(
            title = "Emergency alerts",
            rows = listOf(
                "Nat. mandatory" to "Locked",
                "Test alerts" to onOff(settings.emergencyTestAlerts),
                "Extreme threats" to onOff(settings.emergencyExtremeAlerts),
                "Severe threats" to onOff(settings.emergencySevereAlerts),
                "AMBER alerts" to onOff(settings.emergencyAmberAlerts),
                "Alert sound" to onOff(settings.emergencyAlertSound),
                "Alert vibrate" to onOff(settings.emergencyAlertVibrate),
                "Test alert now" to "",
                "Nat. preview" to "",
                "Alert history" to "${emergencyHistoryLines.size}"
            )
        )
        is S40Screen.EmergencyAlertsHistory -> list(
            title = "Alert history",
            rows = emergencyHistoryLines.mapIndexed { idx, line -> "${idx + 1}. ${line.take(22)}" to "" }
        )
        is S40Screen.ProfilesList -> {
            val activeIdx = S40ProfileId.entries.indexOf(settings.activeProfile)
            list(
                title = "Profiles",
                rows = S40ProfileId.entries.map { it.displayName to (if (it == settings.activeProfile) "Active" else "") },
                activeRow = activeIdx,
                radio = true
            )
        }
        is S40Screen.TonesSettings -> list(
            title = "Tones",
            rows = listOf(
                "Ringing tone" to settings.effectiveRingtone,
                "Ring volume" to "${settings.effectiveRingVolume}/5",
                "Ringing type" to settings.effectiveRingingType,
                "Vibrating alert" to onOff(settings.effectiveVibrate),
                "Message tone" to settings.effectiveMessageTone,
                "Keypad tones" to "Lv ${settings.effectiveKeypadTone}",
                "Warning tones" to onOff(settings.effectiveWarningTones),
                "Haptic feedback" to onOff(settings.hapticFeedback)
            )
        )
        is S40Screen.TonePicker -> {
            val names = if (screen.kind == "message" || screen.kind == "profile_message") {
                ProfileConfig.MESSAGE_TONES
            } else {
                SoundEngine.RINGTONE_NAMES
            }
            val current = if (screen.kind == "message" || screen.kind == "profile_message") {
                settings.effectiveMessageTone
            } else {
                settings.effectiveRingtone
            }
            list(
                title = screen.title,
                rows = names.map { it to (if (it == current) "ON" else "") },
                activeRow = names.indexOf(current),
                radio = true
            )
        }
        is S40Screen.LanguagePicker -> list(
            title = "Language",
            rows = S40Language.entries.map { it.englishName to it.code.uppercase() },
            activeRow = S40Language.entries.indexOf(settings.language),
            radio = true
        )
        is S40Screen.ThemePicker -> list(
            title = "Themes",
            rows = S40ThemePreset.entries.map { it.displayName to (if (it == settings.theme) "ON" else "") },
            activeRow = S40ThemePreset.entries.indexOf(settings.theme),
            radio = true
        )
        is S40Screen.WallpaperPicker -> {
            val rows = S40Wallpaper.entries.map { it.displayName to (if (it == settings.wallpaper && settings.customWallpaperPath.isBlank()) "ON" else "") } +
                listOf("Choose photo..." to (if (settings.customWallpaperPath.isNotBlank()) "Set" else ""))
            list(
                title = "Wallpaper",
                rows = rows,
                activeRow = if (settings.customWallpaperPath.isNotBlank()) rows.lastIndex else S40Wallpaper.entries.indexOf(settings.wallpaper),
                radio = true
            )
        }
        is S40Screen.ProfileEdit -> {
            val pid = S40ProfileId.entries.find { it.id == screen.profileId } ?: settings.activeProfile
            val cfg = profileDraft?.takeIf { it.first == pid }?.second ?: settings.profileConfig(pid)
            val rows = listOf(
                "Ringtone" to cfg.ringtone,
                "Ringing type" to cfg.ringingType,
                "Ring volume" to "${cfg.ringVolume}/5",
                "Vibrate" to onOff(cfg.vibratingAlert),
                "Message tone" to cfg.messageTone,
                "Keypad tones" to "Lv ${cfg.keypadToneLevel}",
                "Warning tones" to onOff(cfg.warningTones)
            )
            list(
                title = pid.displayName,
                rows = rows,
                rowSubtitles = List(rows.size) { "PICKER_CHEV" },
                stackedForm = true
            )
        }
        is S40Screen.DeviceInfo -> list(title = "Device info", rows = deviceInfoRows)
        is S40Screen.MemoryStatus -> list(title = "Memory", rows = memoryStatusRows)
        is S40Screen.SoftwareUpdate -> list(title = "SW update", rows = swUpdateRows)
        is S40Screen.RestoreFactory -> list(
            title = "Restore factory",
            rows = listOf(
                "Restore settings only" to "",
                "Restore all data" to "Erase"
            )
        )
        is S40Screen.MessagingHome -> list(
            title = "Messaging",
            rows = listOf(
                "Create message" to "",
                "Inbox" to "${messages.count { it.folder == "INBOX" && !it.isRead }}",
                "Sent items" to "${messages.count { it.folder == "SENT" }}",
                "Drafts" to "${messages.count { it.folder == "DRAFTS" }}",
                "Outbox" to "${messages.count { it.folder == "OUTBOX" }}",
                "Saved items" to "${messages.count { it.folder == "SAVED" }}",
                "Create MMS" to "",
                "Audio message" to "",
                "Mail" to "${messages.count { it.folder == "EMAIL" }}",
                "Flash message" to "",
                "Chat / IM" to "",
                "Voice mailbox" to "121",
                "Templates" to "7",
                "Service cmds" to "USSD",
                "Msg settings" to ""
            ),
            rowSubtitles = listOf(
                "Write a new SMS",
                "Received messages",
                "Messages you sent",
                "Saved unfinished drafts",
                "Queued to send",
                "Archived messages",
                "Photo & media message",
                "Record voice clip",
                "Email inbox & SMTP",
                "Instant screen alert",
                "Quick conversations",
                "Listen to voicemails",
                "Quick reply phrases",
                "Carrier short codes",
                "Delivery & SMS centre"
            ),
            showChevrons = true
        )
        is S40Screen.MailHome -> list(
            title = "Mail",
            rows = listOf(
                "Write mail" to "",
                "Mailbox" to "${messages.count { it.folder == "EMAIL" }}",
                "Mail drafts" to "${messages.count { it.folder == "DRAFTS" && it.type.equals("EMAIL", true) }}",
                "SMTP settings" to ""
            )
        )
        is S40Screen.EmailSettings -> list(
            title = "SMTP settings",
            rows = listOf(
                "Sender email" to settings.smtpSenderEmail.ifBlank { "Unset" },
                "Sender name" to settings.smtpSenderName.ifBlank { "Unset" },
                "SMTP host" to settings.smtpHost.ifBlank { "Unset" },
                "Port" to settings.smtpPort.toString(),
                "Security" to settings.smtpSecurity,
                "Username" to settings.smtpUsername.ifBlank { "Unset" },
                "Password" to if (settings.smtpPassword.isBlank()) "Unset" else "****",
                "Test connection" to ""
            )
        )
        is S40Screen.MessageFolder -> {
            val filtered = messages.filter {
                it.folder.equals(screen.folder, ignoreCase = true) &&
                    (screen.filterType == null || it.type.equals(screen.filterType, ignoreCase = true))
            }
            list(
                title = screen.title,
                rows = filtered.map { m ->
                    val prefix = if (!m.isRead && m.folder == "INBOX") "* " else ""
                    val rightTag = when {
                        !m.isRead && m.folder == "INBOX" -> "New"
                        m.type.equals("MMS", ignoreCase = true) -> "MMS"
                        else -> ""
                    }
                    "$prefix${m.senderOrRecipient.ifBlank { m.type }}" to rightTag
                },
                rowSubtitles = filtered.map { m ->
                    m.body.replace('\n', ' ').trim().ifBlank { m.subject.ifBlank { m.type } }
                },
                showChevrons = true
            )
        }
        is S40Screen.MessageRead -> {
            val msg = messages.find { it.id == screen.messageId }
            val text = if (msg == null) "Message not found." else buildString {
                val recs = msg.allRecipientStatuses()
                val atts = msg.allAttachments()
                append("${if (msg.folder == "INBOX") "From" else "To"}: ${msg.senderOrRecipient}\n")
                if (msg.subject.isNotBlank()) append("Subject: ${msg.subject}\n")
                append("Status: ${msg.deliveryStatus}\n")
                if (atts.isNotEmpty()) {
                    append("\nAttachments (${atts.size}):\n")
                    atts.forEach { att ->
                        append("- ${att.name}, ${att.sizeKb} KB")
                        if (att.compressed) append(" (resized)")
                        append("\n")
                    }
                }
                if (recs.size > 1) {
                    append("\nRecipients (${recs.size}):\n")
                    recs.forEach { r ->
                        append("- ${r.label}: ${r.status}")
                        if (r.errorReason.isNotBlank()) append(" (${r.errorReason})")
                        append("\n")
                    }
                }
                append("\n")
                append(msg.body)
            }
            doc(title = msg?.senderOrRecipient?.take(16) ?: "Message", body = text)
        }
        is S40Screen.MessageTemplates -> list(
            title = "Templates",
            rows = listOf(
                "Please call me back.",
                "Running 10 min late.",
                "In a meeting now.",
                "Thank you!",
                "On my way!",
                "Where are you?",
                "Call you tonight."
            ).map { it to "" }
        )
        is S40Screen.MessageSettings -> list(
            title = "Msg. settings",
            rows = listOf(
                "Delivery reports" to onOff(settings.smsDeliveryReports),
                "Predictive text" to onOff(settings.predictiveText),
                "SMS centre" to settings.smsCenter,
                "Char support" to settings.smsCharacterSupport,
                "MMS retrieval" to settings.mmsRetrievalMode,
                "MMS reports" to onOff(settings.mmsDeliveryReports),
                "MMS size limit" to com.example.engine.SmsMmsUtils.formatMmsLimitLabel(settings.mmsMaxSizeKb)
            ),
            showChevrons = true
        )
        is S40Screen.MessageSendTo -> list(
            title = "Send to",
            rows = listOf("Enter number..." to "") + contacts.map { it.name to it.phone }
        )
        is S40Screen.VoiceMailbox -> doc(
            title = "Voice msg.",
            body = "Mailbox: 121\nStatus: 0 new voice messages\n\nLong-press 1 from Standby to dial voicemail."
        )
        is S40Screen.ContactsList -> {
            val filtered = if (contactSearch.isBlank()) contacts else contacts.filter {
                it.matchesQuery(contactSearch)
            }
            list(
                title = if (contactSearch.isBlank()) "Contacts" else "Find: ${contactSearch.take(8)}",
                rows = filtered.map { it.name to "" },
                rowSubtitles = filtered.map { c ->
                    val primary = c.allNumbers().firstOrNull()?.number.orEmpty()
                    if (primary.isNotBlank()) primary else c.groupName.takeUnless { it.equals("None", true) }.orEmpty()
                },
                showChevrons = true
            )
        }
        is S40Screen.ContactDetail -> {
            val c = contacts.find { it.id == screen.contactId }
            val body = if (c == null) "Contact not found." else buildString {
                append("Name: ${c.name}\n")
                c.allNumbers().forEach { entry ->
                    append("${entry.type}: ${entry.number}\n")
                }
                if (c.email.isNotBlank()) append("Email: ${c.email}\n")
                if (c.groupName.isNotBlank() && !c.groupName.equals("None", ignoreCase = true)) {
                    append("Group: ${c.groupName}\n")
                }
                append("Storage: ${c.storage}\n")
                if (c.speedDialKey != null) append("Speed dial: Key ${c.speedDialKey}\n")
            }
            doc(title = c?.name?.take(16) ?: "Contact", body = body)
        }
        is S40Screen.ContactGroups -> list(
            title = "Caller groups",
            rows = listOf("Family", "Friends", "Work").map { grp ->
                grp to "${contacts.count { it.groupName.equals(grp, true) }}"
            }
        )
        is S40Screen.SpeedDial -> list(
            title = "Speed dials",
            rows = (1..9).map { key ->
                val assigned = contacts.find { it.speedDialKey == key }?.name ?: (if (key == 1) "Voicemail" else "Empty")
                "Key $key" to assigned
            }
        )
        is S40Screen.BusinessCard -> doc(
            title = "My card",
            body = "Nokia 112FE\nDual SIM Series 40\n${settings.operatorName}\n\nReady to share via SMS or Bluetooth."
        )
        is S40Screen.ContactMemory -> doc(
            title = "Memory status",
            body = "Phone contacts: ${contacts.count { it.storage != "SIM" }}\nSIM contacts: ${contacts.count { it.storage == "SIM" }}\nTotal saved: ${contacts.size}"
        )
        is S40Screen.CallRegisterHome -> {
            val base = mutableListOf(
                "Missed calls" to "${callLogs.count { it.type.equals("MISSED", true) }}",
                "Received calls" to "${callLogs.count { it.type.equals("RECEIVED", true) }}",
                "Dialled calls" to "${callLogs.count { it.type.equals("DIALLED", true) }}",
                "Call timers" to "",
                "Data counters" to "${settings.packetDataKb} KB",
                "Message log" to "${messages.size}"
            )
            val subs = mutableListOf(
                "Unanswered incoming",
                "Answered calls",
                "Outgoing history",
                "Duration totals",
                "Packet data usage",
                "SMS & MMS totals"
            )
            if (settings.modelProfile.hasGpsPositioningLog) {
                base.add("Positioning" to "")
                subs.add("Location requests")
            }
            list(title = "Call log", rows = base, rowSubtitles = subs, showChevrons = true)
        }
        is S40Screen.CallLogList -> {
            val filtered = callLogs.filter {
                screen.filter.equals("ALL", true) || it.type.equals(screen.filter, true)
            }
            list(
                title = screen.title,
                rows = filtered.map { it.name.ifBlank { it.number } to "" },
                rowSubtitles = filtered.map {
                    it.type.lowercase(java.util.Locale.US).replaceFirstChar { ch -> ch.uppercase() }
                },
                showChevrons = true
            )
        }
        is S40Screen.CallTimers -> list(
            title = "Call timers",
            rows = listOf(
                "Last call" to "${settings.lastCallDurationSec}s",
                "Dialled calls" to "${settings.totalDialledSec}s",
                "Received calls" to "${settings.totalReceivedSec}s",
                "All calls" to "${settings.totalDialledSec + settings.totalReceivedSec}s"
            )
        )
        is S40Screen.DataCounters -> list(
            title = "Packet data",
            rows = listOf(
                "Total sent/recv" to "${settings.packetDataKb} KB",
                "Session status" to (if (settings.mobileDataEnabled) "Enabled" else "Off")
            )
        )
        is S40Screen.MessageLog -> doc(
            title = "Message log",
            body = "Total messages: ${messages.size}\nSent: ${messages.count { it.folder == "SENT" }}\nReceived: ${messages.count { it.folder == "INBOX" }}\nDrafts: ${messages.count { it.folder == "DRAFTS" }}"
        )
        is S40Screen.PositioningLog -> doc(
            title = "Positioning",
            body = "Location service: ${if (settings.locationEnabled) "On" else "Off"}\nMode: ${settings.locationMode}\nSUPL: ${settings.locationServer}"
        )
        is S40Screen.EqualizerSettings -> {
            val presets = listOf("Normal", "Pop", "Rock", "Jazz", "Classical", "Bass Boost")
            list(
                title = "Equalizer",
                rows = presets.map { it to (if (it.equals(eqPreset, true)) "Active" else "") } +
                    listOf("Stereo widening" to onOff(stereoWidening)),
                activeRow = presets.indexOfFirst { it.equals(eqPreset, true) },
                radio = true
            )
        }
        is S40Screen.OrganiserHome -> list(
            title = "Organiser",
            rows = listOf(
                "To-do list" to "${events.count { it.type == "ToDo" }}",
                "Notes" to "${notes.size}",
                "Timer" to "",
                "Stopwatch" to "",
                "Flashlight" to ""
            ),
            rowSubtitles = listOf(
                "Tasks & checklists",
                "Quick text notes",
                "Countdown alert",
                "Lap time tracker",
                "Toggle torch LED"
            ),
            showChevrons = true
        )
        is S40Screen.AlarmClock -> {
            val shown = if (settings.modelProfile.supportsMultipleAlarms) alarms else alarms.take(1)
            val hasAlarms = shown.isNotEmpty()
            list(
                title = "Alarm clock",
                rows = shown.map {
                    val status = if (!it.isEnabled) "Off" else it.repeatSummary()
                    "${com.example.viewmodel.S40ViewModel.formatTimeForDisplay(it.timeHm, settings.time24h)} ${it.label}" to status
                },
                left = "Options",
                center = if (hasAlarms) "Toggle" else "New",
                right = "Back"
            )
        }
        is S40Screen.AlarmRepeatDays -> {
            val target = alarms.find { it.id == screen.alarmId }
            list(
                title = "Repeat days",
                rows = com.example.data.AlarmEntity.DAY_NAMES.mapIndexed { idx, name ->
                    name to if (target?.hasDay(idx) == true) "ON" else "Off"
                },
                left = "Options",
                center = "Toggle",
                right = "Back"
            )
        }
        is S40Screen.ToDoList -> list(
            title = "To-do list",
            rows = events.filter { it.type == "ToDo" }.map { it.title to (if (it.isDone) "Done" else "Open") }
        )
        is S40Screen.NotesList -> list(
            title = "Untitled",
            rows = notes.map { n -> n.title.ifBlank { "Untitled" } to "" },
            rowSubtitles = notes.map { n -> n.body.replace('\n', ' ').trim().ifBlank { "Empty note" } },
            center = if (notes.isEmpty()) "New" else "Open",
            showChevrons = true
        )
        is S40Screen.ApplicationsHome -> CppFbPayload(
            mode = 1,
            headerTitle = "Apps & games",
            softLeft = screen.leftSoftLabel,
            softCenter = screen.centerSoftLabel,
            softRight = screen.rightSoftLabel,
            rowLabels = Array(j2meApps.size) { j2meApps[it].name },
            rowValues = Array(j2meApps.size) { "${j2meApps[it].sizeKb}K" },
            rowIcons = IntArray(j2meApps.size) { rowIconForJ2meApp(j2meApps[it]) },
            rowIconPaths = Array(j2meApps.size) { jarIconPathForJ2meApp(j2meApps[it]) }
        )
        is S40Screen.AppCategory -> CppFbPayload(
            mode = 1,
            headerTitle = screen.category,
            softLeft = screen.leftSoftLabel,
            softCenter = screen.centerSoftLabel,
            softRight = screen.rightSoftLabel,
            rowLabels = Array(j2meApps.size) { j2meApps[it].name },
            rowValues = Array(j2meApps.size) { "${j2meApps[it].sizeKb}K" },
            rowIcons = IntArray(j2meApps.size) { rowIconForJ2meApp(j2meApps[it]) },
            rowIconPaths = Array(j2meApps.size) { jarIconPathForJ2meApp(j2meApps[it]) }
        )
        is S40Screen.PermissionManagerScreen -> CppFbPayload(
            mode = 1,
            headerTitle = "Applications",
            softLeft = screen.leftSoftLabel,
            softCenter = screen.centerSoftLabel,
            softRight = screen.rightSoftLabel,
            rowLabels = Array(j2meApps.size) { j2meApps[it].name },
            rowValues = Array(j2meApps.size) { "${j2meApps[it].sizeKb}K" },
            rowIcons = IntArray(j2meApps.size) { rowIconForJ2meApp(j2meApps[it]) },
            rowIconPaths = Array(j2meApps.size) { jarIconPathForJ2meApp(j2meApps[it]) }
        )
        is S40Screen.PermissionHistory -> list(
            title = "Access log",
            rows = permLogs.map { "${it.appName} ${it.permission}" to it.decision }
        )
        is S40Screen.SimServices -> list(
            title = stkMenu.first.ifBlank { "SIM services" },
            rows = stkMenu.second.map { it to "" }
        )
        is S40Screen.WebHome -> list(
            title = "Internet",
            rows = listOf(
                "Go to address" to "",
                "Open browser" to "",
                "Bookmarks" to "${bookmarks.count { it.folder == "Bookmarks" }}",
                "History" to "${bookmarks.count { it.folder == "History" }}",
                "Downloads" to "${downloads.size}",
                "Tabs" to "${tabs.size}",
                "Settings" to "",
                "Clear data" to ""
            ),
            rowSubtitles = listOf(
                "Enter web URL",
                "Resume browsing",
                "Saved web pages",
                "Recently visited",
                "Saved files & apps",
                "Open browser tabs",
                "Privacy & display",
                "Erase cache & history"
            ),
            showChevrons = true
        )
        is S40Screen.BookmarksList -> {
            val folderItems = bookmarks.filter { it.folder == screen.folder }
            list(
                title = screen.folder,
                rows = folderItems.map { it.title to it.url.take(16) },
                center = if (folderItems.isEmpty() && screen.folder == "Bookmarks") "Add" else screen.centerSoftLabel
            )
        }
        is S40Screen.BrowserDownloads -> {
            val curDl = downloads.getOrNull(selectedIndex.coerceIn(0, (downloads.size - 1).coerceAtLeast(0)))
            val isPkg = curDl != null && curDl.status == "Completed" &&
                (curDl.fileName.endsWith(".jar", true) || curDl.fileName.endsWith(".jad", true))
            list(
                title = "Downloads",
                rows = downloads.map { it.fileName to (if (it.status == "DOWNLOADING") "${it.progressPercent}%" else it.status) },
                center = if (isPkg) "Install" else screen.centerSoftLabel
            )
        }
        is S40Screen.BrowserTabs -> list(
            title = "Tabs",
            rows = tabs.map { it.title.ifBlank { it.url }.take(20) to (if (it.isActive) "Active" else "") }
        )
        is S40Screen.BrowserSettings -> list(
            title = "Settings",
            rows = listOf(
                "JavaScript" to (if (settings.browserJs) "Enabled" else "Off"),
                "Load images" to (if (settings.browserImages) "Yes" else "No"),
                "Cookies" to (if (settings.browserCookiesEnabled) "Allowed" else "Blocked"),
                "Page zoom" to "${settings.browserZoomPercent}%",
                "Text scale" to "${settings.browserTextScalePercent}%",
                "Search engine" to settings.browserSearchEngine,
                "Home page" to settings.browserHome.removePrefix("https://").take(14),
                "Engine" to engineDiag.take(16)
            )
        )
        is S40Screen.BrowserPageInfo -> doc(title = "Page info", body = pageInfoText)
        is S40Screen.GoToShortcuts -> list(
            title = "Go to",
            rows = listOf(
                "Create SMS", "Contacts", "Alarms", "Calculator",
                "Camera", "Music", "Radio", "Notes",
                "Bluetooth", "Profiles", "Browser", "Flashlight"
            ).map { it to "" }
        )
        is S40Screen.J2meCompatReport -> doc(
            title = "Java info",
            body = "MIDP 2.1 / CLDC 1.1\nC++20 OS Core: Active\nInstalled apps: ${j2meApps.size}\nNative framebuffer: 480x600"
        )
        else -> {
            // Keep Android-surface / live-input hardware views in their specialized views
            // (Camera, Video, Chromium viewport, Image viewer/editor/slideshow)
            null
        }
    }
}
