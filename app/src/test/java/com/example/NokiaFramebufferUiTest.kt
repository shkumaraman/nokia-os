package com.example

import android.app.Application
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.engine.S40Settings
import com.example.model.AlarmRingingState
import com.example.model.InCallState
import com.example.model.S40Screen
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.components.buildCppFbExtraPayload
import com.example.ui.components.buildCppFbOverlayPayload
import com.example.viewmodel.ContactEditDraft
import com.example.viewmodel.MediaUiState
import com.example.viewmodel.OrganizerUiState
import com.example.viewmodel.S40ViewModel
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NokiaFramebufferUiTest {

    @Test
    fun settingsDefaultTo12HourClock() {
        val defaultSettings = S40Settings.fromMap(emptyMap())
        assertFalse(defaultSettings.time24h)

        val settings24 = S40Settings.fromMap(mapOf("time_24h" to "true"))
        assertTrue(settings24.time24h)
    }

    @Test
    fun viewModelDefaultsTo12HourClock() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = S40ViewModel(app)
        assertFalse(vm.settings.value.time24h)
    }

    @Test
    fun overlayPayloadsShowAmPmIn12HourModeAnd24HourWhenEnabled() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("GMT+05:30")).apply {
            set(2026, Calendar.DECEMBER, 30, 15, 45, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val st12 = S40Settings(time24h = false, timeZone = "GMT+05:30")
        val st24 = S40Settings(time24h = true, timeZone = "GMT+05:30")

        val ss12 = buildCppFbOverlayPayload(
            settings = st12,
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = true,
            ringingAlarm = null,
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertNotNull(ss12)
        assertEquals(6, ss12?.mode)
        assertEquals("DIGITAL", ss12?.heroStatus)
        assertEquals("3:45 PM", ss12?.heroValue)
        assertTrue(ss12?.heroDarkSurface == true)

        val ss24 = buildCppFbOverlayPayload(
            settings = st24,
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = true,
            ringingAlarm = null,
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertEquals(6, ss24?.mode)
        assertEquals("15:45", ss24?.heroValue)

        val ssAnalogue = buildCppFbOverlayPayload(
            settings = st12.copy(screenSaver = "Analogue clock"),
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = true,
            ringingAlarm = null,
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertEquals(6, ssAnalogue?.mode)
        assertEquals("ANALOGUE", ssAnalogue?.heroStatus)
        assertEquals(15, ssAnalogue?.calSelectedDay)
        assertEquals(45, ssAnalogue?.calTodayDay)
        assertTrue(ssAnalogue?.heroDarkSurface == true)

        val ssOff = buildCppFbOverlayPayload(
            settings = st12.copy(alwaysOnDisplay = false),
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = true,
            ringingAlarm = null,
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertEquals(6, ssOff?.mode)
        assertEquals("OFF", ssOff?.heroStatus)
        assertEquals("", ssOff?.heroValue)
        assertEquals("", ssOff?.heroSub)
        assertFalse(ssOff?.heroDarkSurface == true)

        val alarm12 = buildCppFbOverlayPayload(
            settings = st12,
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = false,
            ringingAlarm = AlarmRingingState(1L, "Wake up", "15:45"),
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertEquals("03:45 PM", alarm12?.heroValue)

        val callPayload = buildCppFbOverlayPayload(
            settings = st12,
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = false,
            ringingAlarm = null,
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = InCallState(number = "100", contactName = "Police", isConnected = true, durationSeconds = 65)
        )
        assertEquals("Police", callPayload?.heroValue)
        assertEquals("100", callPayload?.heroSub)
        assertEquals("CONNECTED", callPayload?.heroStatus)
        val timeIdx = callPayload?.rowLabels?.indexOf("Time") ?: -1
        assertTrue(timeIdx >= 0)
        assertEquals("01:05", callPayload?.rowValues?.get(timeIdx))

        val lockedPayload = buildCppFbOverlayPayload(
            settings = st12,
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = false,
            ringingAlarm = null,
            keyguardLocked = true,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertEquals("", lockedPayload?.heroStatus)
        assertEquals("", lockedPayload?.headerTitle)
        assertEquals("3:45 PM", lockedPayload?.heroValue)
        assertEquals("30.12.2026", lockedPayload?.heroSub)
        assertEquals("Unlock", lockedPayload?.softLeft)
        assertTrue(lockedPayload?.heroDarkSurface == true)
        assertEquals("DIGITAL", ss12?.heroStatus)
        assertEquals("", ss12?.softLeft)
        assertEquals("", ss12?.softCenter)
        assertEquals("", ss12?.softRight)

        val lockedAod = buildCppFbOverlayPayload(
            settings = st12,
            nowMillis = cal.timeInMillis,
            operatorName = "NOKIA",
            isScreenSaverActive = true,
            ringingAlarm = null,
            keyguardLocked = true,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertEquals(6, lockedAod?.mode)
        assertEquals("", lockedAod?.softLeft)
        assertEquals("", lockedAod?.softCenter)
        assertEquals("", lockedAod?.softRight)
    }

    @Test
    fun displaySettingsExposeScreenTimeoutAndAlwaysOnDisplay() {
        val defaultSettings = S40Settings.fromMap(emptyMap())
        assertTrue(defaultSettings.alwaysOnDisplay)
        assertEquals(30, defaultSettings.backlightTimeoutSec)
        assertEquals("15 sec", S40Settings.formatBacklightTimeout(15))
        assertEquals("30 sec", S40Settings.formatBacklightTimeout(30))
        assertEquals("1 min", S40Settings.formatBacklightTimeout(60))
        assertEquals("2 min", S40Settings.formatBacklightTimeout(120))
        assertEquals("5 min", S40Settings.formatBacklightTimeout(300))

        val legacySleepSettings = S40Settings.fromMap(mapOf("sleep_mode" to "true"))
        assertFalse(legacySleepSettings.alwaysOnDisplay)

        val payload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.DisplaySettings,
            settings = defaultSettings,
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
        )
        assertNotNull(payload)
        assertEquals(14, payload?.rowLabels?.size)
        assertEquals("Screen timeout", payload?.rowLabels?.get(8))
        assertEquals("30 sec", payload?.rowValues?.get(8))
        assertEquals("Always-on display", payload?.rowLabels?.get(9))
        assertEquals("On", payload?.rowValues?.get(9))
        assertEquals("Screen saver", payload?.rowLabels?.get(10))
        assertEquals("Power saver", payload?.rowLabels?.get(11))
    }

    @Test
    fun extraPayloadsCoverCalculatorCalendarAndLeaveHardwareViewsNull() {
        val st = S40Settings()
        fun buildFor(screen: S40Screen) = buildCppFbExtraPayload(
            screen = screen,
            settings = st,
            nowMillis = System.currentTimeMillis(),
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "121",
            media = MediaUiState(),
            org = OrganizerUiState(calcDisplay = "42", calcOp = "×"),
            ussdCode = "*#06#",
            textBuf = "Hello",
            composeRec = "999",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "https://nokia.com",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )

        val calc = buildFor(S40Screen.Calculator)
        assertEquals(4, calc?.mode)
        assertEquals("x", calc?.heroStatus)
        assertEquals("Clear", calc?.softRight)

        val emptyCalc = buildCppFbExtraPayload(
            screen = S40Screen.Calculator,
            settings = st,
            nowMillis = System.currentTimeMillis(),
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertEquals("Back", emptyCalc?.softRight)

        val cal = buildFor(S40Screen.CalendarMonth)
        assertEquals(5, cal?.mode)

        val dial = buildFor(S40Screen.Dialer)
        assertEquals(3, dial?.mode)
        assertEquals("", dial?.headerTitle)
        assertEquals("DIALER", dial?.heroStatus)
        assertEquals("121", dial?.heroValue)
        assertEquals("", dial?.bodyText)
        assertEquals("Clear", dial?.softRight)

        val vid = buildFor(S40Screen.VideoPlayer(1L))
        assertEquals(3, vid?.mode)
        assertEquals("VIDEO_PLAYER", vid?.heroStatus)
        assertNull(buildFor(S40Screen.CameraApp))
        assertNull(buildFor(S40Screen.WebBrowserView("https://example.com")))
    }

    @Test
    fun bridgeRenderFramebufferReturnsFalseSafelyWithoutNativeSo() {
        val bmp = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        try {
            val rendered = NokiaNativeBridge.uiRenderFramebuffer(
                bitmap = bmp,
                accentArgb = 0xFF1472D4.toInt(),
                headerArgb = 0xFF0C4899.toInt(),
                screenBgArgb = 0xFFF6F9FE.toInt(),
                textPrimaryArgb = 0xFF0D1D34.toInt(),
                textSecondaryArgb = 0xFF526885.toInt(),
                clockText = "12:30 PM",
                dateText = "30.12.2026",
                operatorName = "NOKIA",
                profileLabel = "General",
                signalBars = 4,
                batteryPercent = 85,
                charging = false,
                silent = false,
                torchOn = false,
                unreadCount = 2,
                mode = 1,
                headerTitle = "Settings",
                rowLabels = arrayOf("Profiles", "Display"),
                rowValues = arrayOf("General", "Nokia Blue")
            )
            // Host JVM unit tests do not load Android libnokia_os.so; must fail cleanly without fake fallback.
            assertFalse(rendered)
        } finally {
            bmp.recycle()
        }
    }

    @Test
    fun itemCountSyncPreservesDynamicMainMenuAndCallRegisterCounts() {
        NokiaNativeBridge.uiResetToStandby()
        NokiaNativeBridge.uiPushScreen("main_menu", title = "Menu", itemCount = 15, initialIndex = 0)
        assertEquals(15, NokiaNativeBridge.uiCurrentItemCount())
        NokiaNativeBridge.uiSetItemCount(16)
        assertEquals(16, NokiaNativeBridge.uiCurrentItemCount())

        NokiaNativeBridge.uiPushScreen("call_register_home", title = "Call log", itemCount = 6, initialIndex = 0)
        assertEquals(6, NokiaNativeBridge.uiCurrentItemCount())
        NokiaNativeBridge.uiSetItemCount(7)
        assertEquals(7, NokiaNativeBridge.uiCurrentItemCount())
        NokiaNativeBridge.uiResetToStandby()
    }

    @Test
    fun payloadFixes_honor12hAlarmsCustomStandbySoftkeysJavaInstallAndAsciiSanitization() {
        val st12 = S40Settings(time24h = false)
        val st24 = S40Settings(time24h = true)

        val emptyAlarmPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.AlarmClock,
            settings = st12,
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
        )
        assertEquals("Options", emptyAlarmPayload?.softLeft)
        assertEquals("New", emptyAlarmPayload?.softCenter)

        val populatedAlarm12 = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.AlarmClock,
            settings = st12,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = listOf(com.example.data.AlarmEntity(id = 1L, label = "Morning", timeHm = "14:05", isEnabled = true)),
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
        )
        assertEquals("Options", populatedAlarm12?.softLeft)
        assertEquals("Toggle", populatedAlarm12?.softCenter)
        assertTrue(populatedAlarm12?.rowLabels?.firstOrNull()?.contains("02:05 PM") == true)

        val populatedAlarm24 = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.AlarmClock,
            settings = st24,
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            alarms = listOf(com.example.data.AlarmEntity(id = 1L, label = "Morning", timeHm = "14:05", isEnabled = true)),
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
        )
        assertTrue(populatedAlarm24?.rowLabels?.firstOrNull()?.contains("14:05") == true)

        val standbyPayload = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.Standby,
            settings = st12,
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
            stereoWidening = false,
            standbySoftLeft = "Camera",
            standbySoftCenter = "Menu",
            standbySoftRight = "Bluetooth"
        )
        assertEquals("Camera", standbyPayload?.softLeft)
        assertEquals("Menu", standbyPayload?.softCenter)
        assertEquals("Bluetooth", standbyPayload?.softRight)

        val fileJarPayload = buildCppFbExtraPayload(
            screen = S40Screen.FileManagerFolder("Apps", "Phone"),
            settings = st12,
            nowMillis = System.currentTimeMillis(),
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone",
            highlightedIsJavaPkg = true
        )
        assertEquals("Install", fileJarPayload?.softCenter)

        val notePayload = buildCppFbExtraPayload(
            screen = S40Screen.NoteEdit(),
            settings = st12,
            nowMillis = System.currentTimeMillis(),
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertTrue(notePayload?.bodyText?.all { it.code in 32..126 || it == '\n' } == true)
        assertEquals("* Go -> x / - ...", com.example.ui.components.sanitizeNokiaAscii("✓ Go → × ÷ — …"))
    }

    @Test
    fun holdingEndPowerOpensBottomOptionsSheetWithConfirmationsAndForceSwitchOff() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = S40ViewModel(app)
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(600L, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals(com.example.model.S40BootState.STANDBY, vm.bootState.value)

        // 1. Holding END_POWER opens bottom options sheet with Switch off & Restart
        val t0 = 10_000L
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = false, nowMillis = t0)
        assertEquals(listOf("Switch off", "Restart"), vm.contextMenu.value.map { it.label })
        assertEquals(0, vm.contextMenuIdx.value)

        // 2. D-Pad Down/Up navigates between Switch off and Restart
        vm.onKeyPress(com.example.model.S40Key.DPAD_DOWN)
        assertEquals(1, vm.contextMenuIdx.value)
        vm.onKeyPress(com.example.model.S40Key.DPAD_UP)
        assertEquals(0, vm.contextMenuIdx.value)

        // 3. Right softkey cancels the sheet cleanly
        vm.onKeyPress(com.example.model.S40Key.SOFT_RIGHT)
        assertTrue(vm.contextMenu.value.isEmpty())
        assertEquals(com.example.model.S40BootState.STANDBY, vm.bootState.value)
        vm.onKeyRelease(com.example.model.S40Key.END_POWER)

        // 4. Re-open, move to Restart, select with Left softkey -> confirmation dialog
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = false, nowMillis = t0 + 5_000L)
        vm.onKeyPress(com.example.model.S40Key.DPAD_DOWN)
        vm.onKeyPress(com.example.model.S40Key.SOFT_LEFT)
        assertTrue(vm.contextMenu.value.isEmpty())
        assertEquals("Restart?", vm.dialog.value?.title)
        assertEquals("Yes", vm.dialog.value?.leftSoftLabel)
        assertEquals("Cancel", vm.dialog.value?.rightSoftLabel)

        // Cancel confirmation dialog via Right softkey
        vm.onKeyPress(com.example.model.S40Key.SOFT_RIGHT)
        assertNull(vm.dialog.value)
        assertEquals(com.example.model.S40BootState.STANDBY, vm.bootState.value)
        vm.onKeyRelease(com.example.model.S40Key.END_POWER)

        // 5. Re-open, select Switch off via Left softkey -> confirm Switch off -> SHUTTING_DOWN
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = false, nowMillis = t0 + 10_000L)
        vm.onKeyPress(com.example.model.S40Key.SOFT_LEFT)
        assertEquals("Switch off?", vm.dialog.value?.title)
        vm.onKeyPress(com.example.model.S40Key.SOFT_LEFT)
        assertEquals(com.example.model.S40BootState.SHUTTING_DOWN, vm.bootState.value)
        vm.onKeyRelease(com.example.model.S40Key.END_POWER)

        // 6. Boot again, then keep holding END_POWER continuously >= 2300ms -> instant Force Switch Off!
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(600L, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals(com.example.model.S40BootState.STANDBY, vm.bootState.value)

        val holdStart = 30_000L
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = false, nowMillis = holdStart)
        assertEquals(2, vm.contextMenu.value.size)
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = true, nowMillis = holdStart + 1_200L)
        assertEquals(com.example.model.S40BootState.STANDBY, vm.bootState.value)
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = true, nowMillis = holdStart + 2_400L)
        assertEquals(com.example.model.S40BootState.OFF, vm.bootState.value)
        assertTrue(vm.contextMenu.value.isEmpty())
        vm.onKeyRelease(com.example.model.S40Key.END_POWER)

        // 7. Holding END_POWER starting while OFF boots phone cleanly and does not force-off on repeat
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = false, nowMillis = holdStart + 5_000L)
        assertEquals(com.example.model.S40BootState.BOOTING, vm.bootState.value)
        vm.onKeyLongPress(com.example.model.S40Key.END_POWER, isRepeat = true, nowMillis = holdStart + 8_500L)
        assertEquals(com.example.model.S40BootState.BOOTING, vm.bootState.value)
        vm.onKeyRelease(com.example.model.S40Key.END_POWER)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(1_500L, java.util.concurrent.TimeUnit.MILLISECONDS)
        vm.skipBoot()
        assertEquals(com.example.model.S40BootState.STANDBY, vm.bootState.value)

        // 8. Lock screen overlay matches clean frameless Home Screen stack & allows Power Options sheet
        val lockPayload = com.example.ui.components.buildCppFbOverlayPayload(
            settings = com.example.engine.S40Settings(),
            nowMillis = 1_767_123_900_000L,
            operatorName = "Jio 4G",
            isScreenSaverActive = false,
            ringingAlarm = null,
            keyguardLocked = true,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertNotNull(lockPayload)
        assertTrue(lockPayload!!.heroDarkSurface)
        assertEquals("Unlock", lockPayload.softLeft)
        assertEquals("", lockPayload.heroStatus)

        vm.openPowerOptionsMenu()
        assertEquals(listOf("Switch off", "Restart"), vm.contextMenu.value.map { it.label })
        vm.onKeyPress(com.example.model.S40Key.SOFT_RIGHT)
        assertTrue(vm.contextMenu.value.isEmpty())
    }

    @Test
    fun j2meRunner_rendersDirectlyOnNokiaOsFramebufferWithoutComposeFallback() {
        val st = S40Settings()
        fun buildJ2me(
            appId: String = "snake",
            snap: com.example.engine.J2meCanvasSnapshot = com.example.engine.J2meCanvasSnapshot(
                appId = "snake",
                appName = "Snake EX2",
                state = com.example.engine.MidletState.ACTIVE,
                midletClass = "file:///Apps/Snake.jar",
                viewport = com.example.sdk.AdaptiveViewport(logicalW = 128, logicalH = 160)
            ),
            vmUi: com.example.j2me.MidletUiSnapshot = com.example.j2me.MidletUiSnapshot(running = true),
            frame: Bitmap? = null
        ) = buildCppFbExtraPayload(
            screen = S40Screen.J2meRunner(appId),
            settings = st,
            nowMillis = 1_767_123_900_000L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone",
            j2meSnap = snap,
            j2meVmUi = vmUi,
            j2meVmFrame = frame
        )

        // 1. Live JAR game renders directly via mode 7 C++20 framebuffer
        val fakeGameBmp = Bitmap.createBitmap(128, 160, Bitmap.Config.ARGB_8888)
        val livePayload = buildJ2me(
            vmUi = com.example.j2me.MidletUiSnapshot(
                running = true,
                appName = "Snake EX2",
                leftCommandLabel = "Menu",
                rightCommandLabel = "Exit"
            ),
            frame = fakeGameBmp
        )
        assertNotNull(livePayload)
        assertEquals(7, livePayload?.mode)
        assertEquals("Menu", livePayload?.softLeft)
        assertEquals("Exit", livePayload?.softRight)
        assertEquals(fakeGameBmp, livePayload?.j2meBitmap)
        assertEquals(12, livePayload?.extraInts()?.size)

        // 2. Paused game shows PAUSED banner, Resume center softkey, and Back right softkey
        val pausedPayload = buildJ2me(
            snap = com.example.engine.J2meCanvasSnapshot(
                appId = "snake",
                appName = "Snake EX2",
                state = com.example.engine.MidletState.PAUSED,
                midletClass = "file:///Apps/Snake.jar"
            ),
            vmUi = com.example.j2me.MidletUiSnapshot(running = true, paused = true),
            frame = fakeGameBmp
        )
        assertEquals(7, pausedPayload?.mode)
        assertEquals("PAUSED", pausedPayload?.heroStatus)
        assertEquals("Options", pausedPayload?.softLeft)
        assertEquals("Resume", pausedPayload?.softCenter)
        assertEquals("Back", pausedPayload?.softRight)

        // 3. VM Error surfaces directly on Nokia OS (mode 3 VM ERROR) with zero fake bitmap fallback
        val errPayload = buildJ2me(
            vmUi = com.example.j2me.MidletUiSnapshot(
                running = false,
                errorText = "Nokia C++20 J2ME VM unavailable"
            )
        )
        assertEquals(3, errPayload?.mode)
        assertEquals("VM ERROR", errPayload?.heroStatus)
        assertEquals("Back", errPayload?.softRight)
        assertTrue(errPayload?.bodyText?.contains("J2ME VM") == true)

        // 5. Missing JAR renders NO JAR card in Nokia OS
        val missingJarPayload = buildJ2me(
            snap = com.example.engine.J2meCanvasSnapshot(
                appId = "broken",
                appName = "Broken",
                state = com.example.engine.MidletState.ACTIVE,
                midletClass = "com.example.Missing",
                infoLines = listOf("MIDlet: Broken", "Package file missing or descriptor-only"),
                statusText = "No executable .jar attached"
            ),
            vmUi = com.example.j2me.MidletUiSnapshot(running = false)
        )
        assertEquals(3, missingJarPayload?.mode)
        assertEquals("NO JAR", missingJarPayload?.heroStatus)
        assertEquals("Back", missingJarPayload?.softRight)

        // 6. Loading state renders directly via C++20 mode 7 card (zero Kotlin Canvas fallback)
        val loadingPayload = buildJ2me(
            vmUi = com.example.j2me.MidletUiSnapshot(
                running = true,
                appName = "Snake EX2",
                isLoading = true
            ),
            frame = null
        )
        assertEquals(7, loadingPayload?.mode)
        assertEquals("Loading...", loadingPayload?.heroSub)

        // 7. Non-Canvas LCDUI List renders directly via C++20 mode 1 scrolling list
        val lcduiListPayload = buildJ2me(
            vmUi = com.example.j2me.MidletUiSnapshot(
                running = true,
                appName = "Settings App",
                lcduiTitle = "Main",
                lcduiItems = listOf("Start", "Options", "About"),
                lcduiSelectedIndex = 1,
                leftCommandLabel = "OK",
                rightCommandLabel = "Exit"
            ),
            frame = null
        )
        assertEquals(1, lcduiListPayload?.mode)
        assertEquals("Main", lcduiListPayload?.headerTitle)
        assertEquals(3, lcduiListPayload?.rowLabels?.size)
        assertEquals("Options", lcduiListPayload?.rowLabels?.get(1))
        assertEquals("Select", lcduiListPayload?.softCenter)
        assertEquals("OK", lcduiListPayload?.softLeft)
        assertEquals("Exit", lcduiListPayload?.softRight)

        val lcduiListNoCmd = buildJ2me(
            vmUi = com.example.j2me.MidletUiSnapshot(
                running = true,
                appName = "Info App",
                lcduiTitle = "Items",
                lcduiItems = listOf("One", "Two"),
                lcduiSelectedIndex = 0,
                leftCommandLabel = "",
                rightCommandLabel = "Back"
            ),
            frame = null
        )
        assertEquals(1, lcduiListNoCmd?.mode)
        assertEquals("", lcduiListNoCmd?.softCenter)
        assertEquals("Back", lcduiListNoCmd?.softRight)

        // 8. Non-Canvas LCDUI Alert/Form text renders directly via C++20 mode 2 document view
        val lcduiAlertPayload = buildJ2me(
            vmUi = com.example.j2me.MidletUiSnapshot(
                running = true,
                appName = "Alert App",
                lcduiTitle = "Notice",
                lcduiBody = "Saved successfully",
                rightCommandLabel = "Back"
            ),
            frame = null
        )
        assertEquals(2, lcduiAlertPayload?.mode)
        assertEquals("Notice", lcduiAlertPayload?.headerTitle)
        assertEquals("Saved successfully", lcduiAlertPayload?.bodyText)
        assertEquals("Back", lcduiAlertPayload?.softRight)

        // 9. VM ERROR includes step count & unsupported API diagnostics when present
        val errDiagPayload = buildJ2me(
            vmUi = com.example.j2me.MidletUiSnapshot(
                running = false,
                errorText = "NoSuchMethodError: foo",
                totalStepsExecuted = 4200L,
                unsupportedApis = listOf("javax/microedition/m3g/Graphics3D.getInstance()Ljavax/microedition/m3g/Graphics3D;")
            )
        )
        assertEquals(3, errDiagPayload?.mode)
        assertEquals("VM ERROR", errDiagPayload?.heroStatus)
        assertTrue(errDiagPayload?.bodyText?.contains("Steps: 4200") == true)
        assertTrue(errDiagPayload?.bodyText?.contains("Unsupported APIs (1):") == true)
    }

    @Test
    fun fileManagerAndAppsPayloads_showRealStorageNoBracketsAndAuthenticIcons() {
        val st = S40Settings()
        val phoneStats = com.example.engine.DeviceStorageStats(
            totalBytes = 64L * 1024 * 1024 * 1024,
            freeBytes = 48L * 1024 * 1024 * 1024,
            usedBytes = 16L * 1024 * 1024 * 1024
        )
        val homeRows = listOf(
            com.example.ui.screens.FileManagerHomeRow.StorageDrive("Phone", "Phone memory", isRemovable = false),
            com.example.ui.screens.FileManagerHomeRow.FolderRow("Images", "Images", isCustom = false),
            com.example.ui.screens.FileManagerHomeRow.FolderRow("Apps", "Apps & games", isCustom = false),
            com.example.ui.screens.FileManagerHomeRow.FolderRow("MyDocs", "MyDocs", isCustom = true)
        )
        val fmHome = buildCppFbExtraPayload(
            screen = S40Screen.FileManagerHome(),
            settings = st,
            nowMillis = 1_767_123_900_000L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = homeRows,
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone",
            phoneStorageStats = phoneStats,
            sdCard = null,
            folderItemCounts = mapOf("Images" to 0, "Apps" to 1, "MyDocs" to 5)
        )
        assertNotNull(fmHome)
        assertEquals("Phone memory", fmHome?.rowLabels?.get(0))
        assertFalse(fmHome?.rowValues?.get(0)?.equals("Phone") == true)
        assertTrue(fmHome?.rowValues?.get(0)?.contains("16.0 GB / 64.0 GB") == true)
        assertTrue(fmHome?.rowValues?.get(0)?.contains("48.0 GB free") == true)
        assertEquals(25, fmHome?.rowBarPercents?.get(0))
        assertEquals(-1, fmHome?.rowBarPercents?.get(1))
        assertEquals(com.example.ui.components.NokiaRowIconIds.DRIVE_PHONE, fmHome?.rowIcons?.get(0))
        assertEquals(com.example.ui.components.NokiaRowIconIds.FOLDER_IMAGES, fmHome?.rowIcons?.get(1))
        assertEquals(com.example.ui.components.NokiaRowIconIds.FOLDER_APPS, fmHome?.rowIcons?.get(2))
        assertEquals(com.example.ui.components.NokiaRowIconIds.FOLDER, fmHome?.rowIcons?.get(3))
        assertEquals("Empty", fmHome?.rowValues?.get(1))
        assertEquals("1 item", fmHome?.rowValues?.get(2))
        assertEquals("5 items", fmHome?.rowValues?.get(3))

        val jarEntity = com.example.data.FileItemEntity(
            id = 7L,
            name = "OperaMini.jar",
            folder = "Apps",
            mimeType = "application/java-archive",
            sizeKb = 250,
            resourceKey = "/data/user/0/com.example/files/s40_files/Apps/OperaMini.jar"
        )
        val jadEntity = com.example.data.FileItemEntity(
            id = 8L,
            name = "OperaMini.jad",
            folder = "Apps",
            mimeType = "text/vnd.sun.j2me.app-descriptor",
            sizeKb = 2,
            resourceKey = "/data/user/0/com.example/files/s40_files/Apps/OperaMini.jad"
        )
        val folderEntries = listOf(
            com.example.engine.FileBrowserEntry.Directory(
                name = "Music",
                relPath = "Music",
                storage = "Phone",
                childCount = 2,
                modifiedAt = 0L,
                isBuiltIn = true
            ),
            com.example.engine.FileBrowserEntry.FileItem(
                entity = jarEntity,
                relPath = "Apps/OperaMini.jar",
                existsOnDisk = true
            ),
            com.example.engine.FileBrowserEntry.FileItem(
                entity = jadEntity,
                relPath = "Apps/OperaMini.jad",
                existsOnDisk = true
            )
        )
        val fmFolder = buildCppFbExtraPayload(
            screen = S40Screen.FileManagerFolder(folder = "", storage = "MemoryCard"),
            settings = st,
            nowMillis = 1_767_123_900_000L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = listOf(jarEntity, jadEntity),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = folderEntries,
            activeFileStorage = "MemoryCard",
            sdCard = null
        )
        assertNotNull(fmFolder)
        // SD unmounted fallback header must show Phone memory, not SD card
        assertEquals("Phone memory", fmFolder?.headerTitle)
        // No square brackets around directory names
        assertEquals("Music", fmFolder?.rowLabels?.get(0))
        assertFalse(fmFolder?.rowLabels?.get(0)?.contains('[') == true)
        assertEquals("2 items", fmFolder?.rowValues?.get(0))
        assertEquals(com.example.ui.components.NokiaRowIconIds.FOLDER_MUSIC, fmFolder?.rowIcons?.get(0))
        assertEquals(com.example.ui.components.NokiaRowIconIds.FILE_JAVA_CUP, fmFolder?.rowIcons?.get(1))
        assertEquals(com.example.ui.components.NokiaRowIconIds.FILE_JAVA_CUP, fmFolder?.rowIcons?.get(2))
        assertEquals(jarEntity.resourceKey, fmFolder?.rowIconPaths?.get(1))
        assertEquals("", fmFolder?.rowIconPaths?.get(2))

        val installedApps = listOf(
            com.example.data.J2meAppEntity(
                id = "snake_classic",
                name = "Snake Classic",
                vendor = "Nokia",
                version = "1.0",
                jarName = "Snake.jar",
                jadMeta = "MIDlet-1: Snake",
                sizeKb = 48,
                description = "Classic arcade game",
                midletClass = "/data/user/0/com.example/files/s40_files/Apps/Snake.jar",
                category = "Games"
            ),
            com.example.data.J2meAppEntity(
                id = "opera_mini",
                name = "Opera Mini",
                vendor = "Opera",
                version = "4.2",
                jarName = "Opera.jar",
                jadMeta = "MIDlet-1: Opera",
                sizeKb = 180,
                description = "Mobile browser",
                midletClass = "/data/user/0/com.example/files/s40_files/Apps/Opera.jar",
                category = "Collection"
            )
        )
        val appsHome = com.example.ui.components.buildCppFbPayload(
            screen = S40Screen.ApplicationsHome,
            settings = st,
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
            j2meApps = installedApps,
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false
        )
        assertEquals("Apps & games", appsHome?.headerTitle)
        assertEquals(com.example.ui.components.NokiaRowIconIds.APP_GAME, appsHome?.rowIcons?.get(0))
        assertEquals(com.example.ui.components.NokiaRowIconIds.APP_JAVA, appsHome?.rowIcons?.get(1))
        assertEquals(installedApps[0].midletClass, appsHome?.rowIconPaths?.get(0))
        assertEquals(installedApps[1].midletClass, appsHome?.rowIconPaths?.get(1))
    }
}
