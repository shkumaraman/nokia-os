package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.nativeos.NokiaNativeBridge
import com.example.nativeos.NokiaNativeBridge.UiActionType
import com.example.nativeos.NokiaNativeBridge.UiKey
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NokiaUiEnginePhase1Test {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        NokiaNativeBridge.uiSetMainMenuGridMode(true)
        NokiaNativeBridge.uiResetToStandby()
    }

    @After
    fun tearDown() {
        NokiaNativeBridge.uiSetMainMenuGridMode(true)
        NokiaNativeBridge.uiResetToStandby()
    }

    @Test
    fun standbyToMainMenuToSettingsBackstackAndSelectionHistory() {
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
        assertEquals("Menu", NokiaNativeBridge.uiCurrentSoftkeys().center)

        val openMenu = NokiaNativeBridge.uiHandleKey(UiKey.SELECT)
        assertEquals(UiActionType.OPEN_MAIN_MENU, openMenu.type)
        assertEquals("main_menu", openMenu.targetRoute)

        // Real Main Menu has 15 items (16 with SIM services); Settings is at index 14 (row 4, col 2)
        NokiaNativeBridge.uiPushScreen("main_menu", title = "Menu", itemCount = 15, initialIndex = 0)
        assertEquals("main_menu", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(2, NokiaNativeBridge.uiBackstackDepth())

        // UP from 0 wraps to index 12 (Camera), then RIGHT x2 -> 14 (Settings)
        assertEquals(12, NokiaNativeBridge.uiHandleKey(UiKey.UP, 15).selectedIndex)
        assertEquals(13, NokiaNativeBridge.uiHandleKey(UiKey.RIGHT, 15).selectedIndex)
        assertEquals(14, NokiaNativeBridge.uiHandleKey(UiKey.RIGHT, 15).selectedIndex)

        val openSettings = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 15)
        assertEquals(UiActionType.ACTIVATE, openSettings.type)
        assertEquals("settings_home", openSettings.targetRoute)

        NokiaNativeBridge.uiPushScreen("settings_home", title = "Settings", itemCount = 19, initialIndex = 0)
        NokiaNativeBridge.uiSetSelectedIndex(14) // emergency_alerts_settings
        val openEmergency = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 19)
        assertEquals(UiActionType.NAVIGATE_SETTINGS_ITEM, openEmergency.type)
        assertEquals("emergency_alerts_settings", openEmergency.targetRoute)

        NokiaNativeBridge.uiPushScreen("emergency_alerts_settings", title = "Emergency alerts")
        assertEquals(4, NokiaNativeBridge.uiBackstackDepth())
        assertEquals("Toggle", NokiaNativeBridge.uiCurrentSoftkeys().center)

        // Pop back preserves SettingsHome index 14
        val popToSettings = NokiaNativeBridge.uiHandleKey(UiKey.SOFT_RIGHT)
        assertEquals(UiActionType.POP_BACK, popToSettings.type)
        assertEquals("settings_home", popToSettings.targetRoute)
        assertEquals(14, NokiaNativeBridge.uiCurrentSelectedIndex())

        // END_POWER jumps straight back to Standby from deep stack
        val endRes = NokiaNativeBridge.uiHandleKey(UiKey.END_POWER)
        assertEquals(UiActionType.GO_STANDBY, endRes.type)
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
        assertFalse(NokiaNativeBridge.uiPopBack())
    }

    @Test
    fun grid3WrapAndPartialLastRowMath() {
        // 15-item full 3x5 grid
        assertEquals(14, NokiaNativeBridge.uiMoveGrid3(0, 15, UiKey.LEFT))
        assertEquals(0, NokiaNativeBridge.uiMoveGrid3(14, 15, UiKey.RIGHT))
        assertEquals(12, NokiaNativeBridge.uiMoveGrid3(0, 15, UiKey.UP))
        assertEquals(14, NokiaNativeBridge.uiMoveGrid3(2, 15, UiKey.UP))
        assertEquals(2, NokiaNativeBridge.uiMoveGrid3(14, 15, UiKey.DOWN))
        assertEquals(4, NokiaNativeBridge.uiMoveGrid3(1, 15, UiKey.DOWN))

        // 16-item partial last row (when SIM services visible): row5=[15]
        assertEquals(15, NokiaNativeBridge.uiMoveGrid3(0, 16, UiKey.UP))
        assertEquals(13, NokiaNativeBridge.uiMoveGrid3(1, 16, UiKey.UP))
        assertEquals(15, NokiaNativeBridge.uiMoveGrid3(14, 16, UiKey.DOWN))
        assertEquals(0, NokiaNativeBridge.uiMoveGrid3(15, 16, UiKey.DOWN))
        assertEquals(0, NokiaNativeBridge.uiMoveGrid3(0, 0, UiKey.DOWN))
    }

    @Test
    fun canonicalMainMenuAndSettingsRouteTablesAndListMode() {
        assertEquals("messaging_home", NokiaNativeBridge.uiMainMenuRouteForIndex(0))
        assertEquals("mail_home", NokiaNativeBridge.uiMainMenuRouteForIndex(1))
        assertEquals("call_register_home", NokiaNativeBridge.uiMainMenuRouteForIndex(3))
        assertEquals("settings_home", NokiaNativeBridge.uiMainMenuRouteForIndex(14))
        assertEquals("music_player", NokiaNativeBridge.uiMainMenuRouteForIndex(15))
        assertEquals("fm_radio", NokiaNativeBridge.uiMainMenuRouteForIndex(16))
        assertEquals("voice_recorder", NokiaNativeBridge.uiMainMenuRouteForIndex(17))
        assertEquals("notes_list", NokiaNativeBridge.uiMainMenuRouteForIndex(18))
        assertEquals("sim_services", NokiaNativeBridge.uiMainMenuRouteForIndex(19))
        assertEquals("sim_services", NokiaNativeBridge.uiMainMenuRouteForIndex(99))
        assertEquals("messaging_home", NokiaNativeBridge.uiMainMenuRouteForIndex(-5))

        assertEquals("profiles_list", NokiaNativeBridge.uiSettingsHomeRouteForIndex(0))
        assertEquals("emergency_alerts_settings", NokiaNativeBridge.uiSettingsHomeRouteForIndex(14))
        assertEquals("memory_status", NokiaNativeBridge.uiSettingsHomeRouteForIndex(16))
        assertEquals("device_info", NokiaNativeBridge.uiSettingsHomeRouteForIndex(17))
        assertEquals("restore_factory", NokiaNativeBridge.uiSettingsHomeRouteForIndex(18))
        assertEquals("restore_factory", NokiaNativeBridge.uiSettingsHomeRouteForIndex(50))
        val allSettingsRoutes = (0..18).map { NokiaNativeBridge.uiSettingsHomeRouteForIndex(it) }
        assertFalse(allSettingsRoutes.contains("software_update"))

        // Main menu list mode moves sequentially by 1 instead of 3 (default 15 visible items)
        NokiaNativeBridge.uiPushScreen("main_menu", title = "Menu", itemCount = 15, initialIndex = 0)
        NokiaNativeBridge.uiSetMainMenuGridMode(false)
        assertEquals(1, NokiaNativeBridge.uiHandleKey(UiKey.DOWN, 15).selectedIndex)
        assertEquals(0, NokiaNativeBridge.uiHandleKey(UiKey.UP, 15).selectedIndex)
        assertEquals(14, NokiaNativeBridge.uiHandleKey(UiKey.UP, 15).selectedIndex)
    }

    @Test
    fun viewModelNavigationDpadAndReplaceTopStayInSync() {
        // Seed stale native backstack before constructing ViewModel -> init must reset to standby
        NokiaNativeBridge.uiPushScreen("main_menu", title = "Menu")
        NokiaNativeBridge.uiPushScreen("settings_home", title = "Settings")
        assertEquals(3, NokiaNativeBridge.uiBackstackDepth())

        val vm = S40ViewModel(app)
        vm.skipBoot()
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())

        // replaceTopScreen at depth=1 must keep depth=1 (no duplicate root!)
        vm.replaceTopScreen(S40Screen.Standby)
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())

        vm.navigateTo(S40Screen.MainMenu)
        vm.setSelectedIndex(0)
        // Simulate hardware D-pad right & down inside MainMenu grid
        vm.onKeyPress(S40Key.DPAD_RIGHT)
        assertEquals(1, vm.selectedIndex.value)
        assertEquals(1, NokiaNativeBridge.uiCurrentSelectedIndex())
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(4, vm.selectedIndex.value)
        assertEquals(4, NokiaNativeBridge.uiCurrentSelectedIndex())

        vm.navigateTo(S40Screen.SettingsHome)
        vm.setSelectedIndex(9)
        vm.navigateTo(S40Screen.PhoneSettings)
        vm.navigateTo(S40Screen.LanguagePicker)
        assertEquals(
            listOf("standby", "main_menu", "settings_home", "phone_settings", "language_picker"),
            NokiaNativeBridge.uiBackstackRoutes()
        )
        assertTrue(vm.osUiStatusSummary().contains("language_picker"))

        vm.replaceTopScreen(S40Screen.ThemePicker)
        assertEquals("theme_picker", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(5, NokiaNativeBridge.uiBackstackDepth())

        vm.navigateBack()
        assertEquals("phone_settings", NokiaNativeBridge.uiCurrentRoute())
        vm.navigateBack()
        assertEquals("settings_home", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(9, NokiaNativeBridge.uiCurrentSelectedIndex())

        vm.goHomeStandby()
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
    }

    @Test
    fun readOnlyScreensHaveOnlyBackSoftkeyAndIgnoreOk() {
        val readOnlyScreens = listOf(
            S40Screen.DeviceInfo,
            S40Screen.ContactMemory,
            S40Screen.PositioningLog,
            S40Screen.J2meCompatReport,
            S40Screen.BrowserPageInfo
        )
        readOnlyScreens.forEach { screen ->
            assertEquals("", screen.leftSoftLabel)
            assertEquals("", screen.centerSoftLabel)
            assertEquals("Back", screen.rightSoftLabel)
        }

        val vm = S40ViewModel(app)
        vm.skipBoot()
        vm.navigateTo(S40Screen.DeviceInfo)
        val keys = NokiaNativeBridge.uiCurrentSoftkeys()
        assertEquals("", keys.left)
        assertEquals("", keys.center)
        assertEquals("Back", keys.right)

        listOf(
            "contact_memory",
            "positioning_log",
            "j2me_compat_report",
            "browser_page_info"
        ).forEach { route ->
            NokiaNativeBridge.uiPushScreen(route, title = route)
            val sk = NokiaNativeBridge.uiCurrentSoftkeys()
            assertEquals("$route left", "", sk.left)
            assertEquals("$route center", "", sk.center)
            assertEquals("$route right", "Back", sk.right)
            NokiaNativeBridge.uiPopBack()
        }
    }

    @Test
    fun fmRadioCleanLayoutAndSeekPayloadAndSettingsSoftkeySync() {
        assertEquals("Select", S40Screen.SettingsHome.leftSoftLabel)
        assertEquals("Open", S40Screen.SettingsHome.centerSoftLabel)
        assertEquals("Back", S40Screen.SettingsHome.rightSoftLabel)
        NokiaNativeBridge.uiPushScreen("settings_home", title = "Settings", itemCount = 19)
        assertEquals("Open", NokiaNativeBridge.uiCurrentSoftkeys().center)
        NokiaNativeBridge.uiPopBack()

        val emptyOrg = com.example.viewmodel.OrganizerUiState()
        val settings = com.example.engine.S40Settings()
        val draft = com.example.viewmodel.ContactEditDraft()

        // Offline FM Radio: no Mode/Output/Hardware/Antenna rows, shows MHz & seeking state
        val offlinePayload = com.example.ui.components.buildCppFbExtraPayload(
            screen = S40Screen.FmRadio,
            settings = settings,
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(
                radioOfflineMode = true,
                radioHwSupported = true,
                radioHeadsetPlugged = true,
                radioHwFreqKhz = 98300,
                radioHwSeeking = true,
                radioHwSeekDir = 1,
                radioHwSeekProgress = 42
            ),
            org = emptyOrg,
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "",
            contactEditDraft = draft,
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertEquals("FM Radio", offlinePayload.headerTitle)
        assertTrue(offlinePayload.rowLabels.isEmpty())
        assertTrue(offlinePayload.rowValues.isEmpty())
        assertEquals("98.3 MHz", offlinePayload.heroValue)
        assertEquals("SEEKING >>", offlinePayload.heroStatus)
        assertEquals(42, offlinePayload.heroProgress)

        // Online Radio with FM frequency in station name vs stream without FM frequency
        val onlineWithFreq = com.example.ui.components.buildCppFbExtraPayload(
            screen = S40Screen.FmRadio,
            settings = settings,
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(
                radioOfflineMode = false,
                radioStations = listOf(
                    NokiaNativeBridge.RadioStation("1", "Radio Mirchi 98.3", "IN", "MP3", "https://example.com/a.mp3", 128),
                    NokiaNativeBridge.RadioStation("2", "All India Live", "IN", "AAC", "https://example.com/b.aac", 64)
                ),
                radioStationIndex = 0
            ),
            org = emptyOrg,
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "",
            contactEditDraft = draft,
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertEquals("Live Radio", onlineWithFreq.headerTitle)
        assertTrue(onlineWithFreq.rowLabels.isEmpty())
        assertEquals("98.3 MHz", onlineWithFreq.heroValue)

        val onlineNoFreq = com.example.ui.components.buildCppFbExtraPayload(
            screen = S40Screen.FmRadio,
            settings = settings,
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(
                radioOfflineMode = false,
                radioStations = listOf(
                    NokiaNativeBridge.RadioStation("2", "All India Live", "IN", "AAC", "https://example.com/b.aac", 64)
                ),
                radioStationIndex = 0
            ),
            org = emptyOrg,
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "",
            contactEditDraft = draft,
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertTrue(onlineNoFreq.rowLabels.isEmpty())
        assertEquals("64 kbps", onlineNoFreq.heroValue)
    }

    @Test
    fun applicationsSettingsAndAndroidApnManager() {
        val settings = com.example.engine.S40Settings()
        val sampleApn = com.example.engine.ApnProfile(
            id = "custom_1",
            name = "My Carrier",
            apn = "fast.carrier.net",
            proxy = "10.0.0.1",
            port = "8080",
            username = "user1",
            password = "secret",
            mmsc = "http://mms.carrier.net",
            mcc = "405",
            mnc = "854",
            authType = "PAP or CHAP",
            apnType = "default,supl,mms",
            apnProtocol = "IPv4/IPv6",
            apnRoamingProtocol = "IPv4",
            bearer = "LTE",
            mvnoType = "SPN",
            mvnoValue = "CARRIER",
            isDefault = false
        )

        val encoded = com.example.engine.ApnManager.encodeList(listOf(sampleApn))
        val decoded = com.example.engine.ApnManager.decodeList(encoded)
        assertEquals(1, decoded.size)
        assertEquals(sampleApn, decoded.first())

        assertTrue(com.example.engine.ApnManager.isValidApnValue("jionet"))
        assertTrue(com.example.engine.ApnManager.isValidApnValue("fast.t-mobile.com"))
        assertFalse(com.example.engine.ApnManager.isValidApnValue("bad apn"))
        assertTrue(com.example.engine.ApnManager.isValidPort("8080"))
        assertTrue(com.example.engine.ApnManager.isValidPort(""))
        assertFalse(com.example.engine.ApnManager.isValidPort("70000"))
        assertTrue(com.example.engine.ApnManager.isValidMcc("405"))
        assertFalse(com.example.engine.ApnManager.isValidMcc("40"))
        assertTrue(com.example.engine.ApnManager.isValidMnc("854"))
        assertTrue(com.example.engine.ApnManager.isValidMnc("45"))
        assertFalse(com.example.engine.ApnManager.isValidMnc("1"))

        val fakeApp = com.example.data.J2meAppEntity(
            id = "test_midlet",
            name = "Test App",
            vendor = "Nokia",
            version = "1.0",
            jarName = "test.jar",
            jadMeta = "MIDlet-Permissions: javax.microedition.io.Connector.http",
            sizeKb = 64,
            description = "Test MIDlet",
            midletClass = "TestMidlet",
            category = "Apps"
        )

        val settingsPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.SettingsHome,
            settings = settings,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = listOf(fakeApp),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false,
            apnProfiles = listOf(sampleApn),
            activeApnId = sampleApn.id
        )!!
        assertEquals("Applications", settingsPayload.rowLabels[15])
        assertEquals("1", settingsPayload.rowValues[15])
        assertEquals("My Carrier", settingsPayload.rowValues[11])
        assertEquals(19, settingsPayload.rowSubtitles.size)
        assertEquals("Theme, wallpaper, brightness", settingsPayload.rowSubtitles[2])
        assertTrue(settingsPayload.showChevrons)
        assertEquals(1, settingsPayload.extraInts()[7])

        val apnListPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.ConfigSettings,
            settings = settings,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = listOf(fakeApp),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false,
            apnProfiles = listOf(sampleApn),
            activeApnId = sampleApn.id
        )!!
        assertEquals("APNs", apnListPayload.headerTitle)
        assertEquals("* My Carrier", apnListPayload.rowLabels[0])
        assertEquals("Active", apnListPayload.rowValues[0])

        val apnEditorPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.ApnEditor(sampleApn.id),
            settings = settings,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = listOf(fakeApp),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false,
            apnDraft = sampleApn
        )!!
        assertEquals("Edit APN", apnEditorPayload.headerTitle)
        assertEquals(19, apnEditorPayload.rowLabels.size)
        assertEquals("Name", apnEditorPayload.rowLabels[0])
        assertEquals("APN", apnEditorPayload.rowLabels[1])
        assertEquals("MVNO value", apnEditorPayload.rowLabels[18])
        assertEquals("••••••", apnEditorPayload.rowValues[5])

        val appsPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.PermissionManagerScreen,
            settings = settings,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = listOf(fakeApp),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false
        )!!
        assertEquals("Applications", appsPayload.headerTitle)

        val detailPayload = com.example.ui.components.buildCppFbExtraPayload(
            screen = S40Screen.AppPermissionDetail(fakeApp.id),
            settings = settings,
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = listOf(fakeApp),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(),
            org = com.example.viewmodel.OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "",
            contactEditDraft = com.example.viewmodel.ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertTrue(detailPayload.rowLabels.contains("App details"))
        assertTrue(detailPayload.rowLabels.contains("Uninstall app"))
    }

    @Test
    fun notesAndInputModeCyclingCleanUx() {
        // '#' cycling must skip T9: Abc (0) -> abc (1) -> ABC (2) -> 123 (4) -> Abc (0)
        assertEquals(com.example.engine.TextInputMode.ABC_LOWER, com.example.engine.TextInputMode.ABC_TITLE.next())
        assertEquals(com.example.engine.TextInputMode.ABC_UPPER, com.example.engine.TextInputMode.ABC_LOWER.next())
        assertEquals(com.example.engine.TextInputMode.NUMERIC, com.example.engine.TextInputMode.ABC_UPPER.next())
        assertEquals(com.example.engine.TextInputMode.ABC_TITLE, com.example.engine.TextInputMode.NUMERIC.next())
        assertEquals(com.example.engine.TextInputMode.NUMERIC, com.example.engine.TextInputMode.T9_LOWER.next())
        assertEquals("123", com.example.engine.InputEngine.badgeFor(com.example.engine.TextInputMode.NUMERIC, com.example.model.S40Language.EN))

        val settings = com.example.engine.S40Settings()
        val emptyNotesPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.NotesList,
            settings = settings,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = emptyList(),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false
        )!!
        assertEquals("Untitled", emptyNotesPayload.headerTitle)
        assertEquals(0, emptyNotesPayload.rowLabels.size)
        assertEquals("New", emptyNotesPayload.softCenter)

        val savedNote = com.example.data.NoteEntity(id = 1L, title = "Shopping", body = "Milk and bread", updatedAt = 1L)
        val nonEmptyNotesPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.NotesList,
            settings = settings,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = listOf(savedNote),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = emptyList(),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false
        )!!
        assertEquals(1, nonEmptyNotesPayload.rowLabels.size)
        assertEquals("Shopping", nonEmptyNotesPayload.rowLabels[0])
        assertEquals("Open", nonEmptyNotesPayload.softCenter)

        val editBodyPayload = com.example.ui.components.buildCppFbExtraPayload(
            screen = S40Screen.NoteEdit(noteId = 1L, initialTitle = "Shopping"),
            settings = settings,
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = listOf(savedNote),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(),
            org = com.example.viewmodel.OrganizerUiState(),
            ussdCode = "",
            textBuf = "Hello world",
            composeRec = "Untitled",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "123",
            contactEditDraft = com.example.viewmodel.ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertEquals("NOTE_EDIT_BODY", editBodyPayload.heroStatus)
        assertEquals("Untitled", editBodyPayload.heroValue)
        assertEquals("11/${com.example.engine.SmsMmsUtils.MAX_NOTE_CHARS}", editBodyPayload.heroSub)
        assertEquals("123", editBodyPayload.headerBadge)
        assertEquals("Clear", editBodyPayload.softRight)

        val editTitleEmptyPayload = com.example.ui.components.buildCppFbExtraPayload(
            screen = S40Screen.NoteEdit(),
            settings = settings,
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(),
            org = com.example.viewmodel.OrganizerUiState(),
            ussdCode = "",
            textBuf = "abc",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = true,
            inputModeBadge = "Abc",
            contactEditDraft = com.example.viewmodel.ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertEquals("NOTE_EDIT_TITLE", editTitleEmptyPayload.heroStatus)
        assertEquals("", editTitleEmptyPayload.heroValue)
        assertEquals("Back", editTitleEmptyPayload.softRight)
        assertEquals("3/${com.example.engine.SmsMmsUtils.MAX_NOTE_CHARS}", editTitleEmptyPayload.heroSub)
    }

    @Test
    fun contactEditHasNoArrowPrefixAndSyncsFocusAcrossFiveFields() {
        val settings = com.example.engine.S40Settings()
        val payload = com.example.ui.components.buildCppFbExtraPayload(
            screen = S40Screen.ContactEdit(),
            settings = settings,
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(),
            org = com.example.viewmodel.OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = com.example.viewmodel.ContactEditDraft(focusedField = 2),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!
        assertEquals(listOf("Name", "Mobile", "+ Add number", "Email", "Group", "Storage"), payload.rowLabels.toList())
        assertEquals(listOf("PLACEHOLDER", "TYPE_CHEV", "ACTION", "", "PICKER_CHEV", "PICKER_CHEV"), payload.rowSubtitles.toList())
        assertTrue(payload.stackedForm)
        assertTrue(payload.rowLabels.none { it.startsWith(">") })

        val vm = S40ViewModel(app)
        vm.skipBoot()
        vm.navigateTo(S40Screen.ContactEdit())
        assertEquals(0, vm.contactEditDraft.value.focusedField)
        assertEquals(0, vm.selectedIndex.value)
        assertEquals(0, NokiaNativeBridge.uiCurrentSelectedIndex())

        listOf(1, 2, 3, 4, 5, 0).forEach { expected ->
            vm.onKeyPress(S40Key.DPAD_DOWN)
            assertEquals(expected, vm.contactEditDraft.value.focusedField)
            assertEquals(expected, vm.selectedIndex.value)
            assertEquals(expected, NokiaNativeBridge.uiCurrentSelectedIndex())
        }

        vm.onKeyPress(S40Key.DPAD_UP)
        assertEquals(5, vm.contactEditDraft.value.focusedField)
        assertEquals(5, vm.selectedIndex.value)
        assertEquals(5, NokiaNativeBridge.uiCurrentSelectedIndex())

        vm.setContactEditFocus(2)
        assertEquals(2, vm.contactEditDraft.value.focusedField)
        assertEquals(2, vm.selectedIndex.value)
        assertEquals(2, NokiaNativeBridge.uiCurrentSelectedIndex())
    }

    @Test
    fun multiNumberContactRulesDirtyDiscardAndStackedForms() {
        assertEquals("Options", S40Screen.ContactsList.leftSoftLabel)
        assertEquals("New", S40Screen.ContactsList.centerSoftLabel)
        assertEquals("Back", S40Screen.ContactsList.rightSoftLabel)

        val encoded = com.example.data.ContactPhoneUtils.encode(
            listOf(
                com.example.data.ContactPhoneEntry("Mobile", "9800000001"),
                com.example.data.ContactPhoneEntry("Work", "9800000002"),
                com.example.data.ContactPhoneEntry("Home", "9800000003"),
                com.example.data.ContactPhoneEntry("Mobile", "")
            )
        )
        val decoded = com.example.data.ContactPhoneUtils.decode(encoded, "", "")
        assertEquals(3, decoded.size)
        assertEquals("Work", decoded[1].type)
        assertEquals("9800000003", decoded[2].number)

        val entity = com.example.data.ContactEntity(
            name = "Amit",
            phone = "9800000001",
            phone2 = "9800000002",
            extraPhonesJson = encoded
        )
        assertEquals(3, entity.allNumbers().size)
        assertTrue(entity.matchesQuery("0003"))
        assertEquals("None", entity.groupName)

        val vm = S40ViewModel(app)
        vm.skipBoot()
        vm.navigateTo(S40Screen.ContactEdit())
        assertEquals("None", vm.contactEditDraft.value.group)
        assertEquals("Phone", vm.contactEditDraft.value.storage)
        assertFalse(vm.contactEditDraft.value.isDirty)

        // Pressing Back when clean closes immediately without Discard sheet
        vm.attemptCloseContactEdit()
        assertNull(vm.dialog.value)

        // Re-open, type a number, cycle its type via OK, add numbers up to 5
        vm.navigateTo(S40Screen.ContactEdit())
        vm.setContactEditFocus(1)
        vm.onKeyPress(S40Key.NUM_9)
        assertEquals("Mobile", vm.contactEditDraft.value.numbers[0].type)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("Work", vm.contactEditDraft.value.numbers[0].type)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("Home", vm.contactEditDraft.value.numbers[0].type)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("Mobile", vm.contactEditDraft.value.numbers[0].type)
        assertTrue(vm.contactEditDraft.value.isDirty)

        repeat(4) { vm.addContactEditNumberField() }
        assertEquals(5, vm.contactEditDraft.value.numbers.size)
        assertFalse(vm.contactEditDraft.value.canAddNumber)

        // Adding a 6th number is ignored at Phone limit (5)
        vm.addContactEditNumberField()
        assertEquals(5, vm.contactEditDraft.value.numbers.size)

        // Group cycles None -> Family -> Friends -> Work -> None
        vm.setContactEditFocus(vm.contactEditDraft.value.groupRowIndex)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("Family", vm.contactEditDraft.value.group)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("Friends", vm.contactEditDraft.value.group)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("Work", vm.contactEditDraft.value.group)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("None", vm.contactEditDraft.value.group)

        // Back with unsaved edits opens Discard confirmation sheet
        vm.attemptCloseContactEdit()
        assertEquals("Discard changes?", vm.dialog.value?.title)
        assertEquals("Cancel", vm.dialog.value?.leftSoftLabel)
        assertEquals("Discard", vm.dialog.value?.rightSoftLabel)

        // ApnEditor & ProfileEdit use stackedForm
        fun buildPayload(s: S40Screen) = com.example.ui.components.buildCppFbPayload(
            screen = s,
            settings = com.example.engine.S40Settings(),
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = listOf(entity),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = emptyList(),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false
        )!!
        assertTrue(buildPayload(S40Screen.ApnEditor(null)).stackedForm)
        assertTrue(buildPayload(S40Screen.ProfileEdit("general")).stackedForm)
        val detailBody = buildPayload(S40Screen.ContactDetail(entity.id)).bodyText
        assertTrue(detailBody.contains("Home: 9800000003"))
        assertFalse(detailBody.contains("Group: None"))
    }

    @Test
    fun vibrationProfileHashCyclingAndTwoLineMessageFolderPayloads() {
        assertEquals(
            listOf("general", "silent", "vibration", "meeting", "outdoor", "pager"),
            com.example.model.S40ProfileId.entries.map { it.id }
        )
        val vibDefaults = NokiaNativeBridge.profileDefaultsFor("vibration")
        assertEquals(0, vibDefaults.ringVolume)
        assertTrue(vibDefaults.vibratingAlert)
        assertEquals("Silent", vibDefaults.ringingType)
        assertFalse(vibDefaults.warningTones)

        val vm = S40ViewModel(app)
        vm.skipBoot()
        fun awaitProfile(expected: com.example.model.S40ProfileId) {
            val deadline = System.currentTimeMillis() + 3_000L
            while (vm.settings.value.activeProfile != expected && System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(15L)
            }
            assertEquals(expected, vm.settings.value.activeProfile)
        }
        vm.setSetting("active_profile", "general")
        awaitProfile(com.example.model.S40ProfileId.GENERAL)
        vm.onKeyLongPress(S40Key.HASH)
        awaitProfile(com.example.model.S40ProfileId.SILENT)
        vm.onKeyLongPress(S40Key.HASH)
        awaitProfile(com.example.model.S40ProfileId.VIBRATION)
        vm.onKeyLongPress(S40Key.HASH)
        awaitProfile(com.example.model.S40ProfileId.GENERAL)

        val sampleMsg = com.example.data.MessageEntity(
            id = 10L,
            folder = "INBOX",
            type = "SMS",
            senderOrRecipient = "Rahul",
            body = "Bhai sham ko milte hain market me",
            isRead = false
        )
        val msgPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.MessageFolder("INBOX"),
            settings = com.example.engine.S40Settings(),
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = listOf(sampleMsg),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = emptyList(),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false
        )!!
        assertEquals("* Rahul", msgPayload.rowLabels[0])
        assertEquals("New", msgPayload.rowValues[0])
        assertEquals("Bhai sham ko milte hain market me", msgPayload.rowSubtitles[0])
        assertTrue(msgPayload.showChevrons)
    }
}
