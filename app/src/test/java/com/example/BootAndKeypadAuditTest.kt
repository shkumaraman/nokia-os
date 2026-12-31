package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.browser.BrowserCommandType
import com.example.browser.BrowserFocusCandidate
import com.example.browser.NokiaBrowserFacade
import com.example.engine.BootCrashManager
import com.example.model.S40BootState
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.model.S40ThemePreset
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.S40RecoveryScreen
import com.example.viewmodel.S40ViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BootAndKeypadAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        BootCrashManager.setFastBootPreferred(app, false)
        BootCrashManager.setCrashRecoveryPreferred(app, true)
    }

    @Test
    fun fastBootAndHealthyJournalLifecycle() {
        val mode = BootCrashManager.beginBoot(
            context = app,
            fastBootEnabled = true,
            crashRecoveryEnabled = true
        )
        assertEquals("FAST_BOOT", mode)
        val inFlight = BootCrashManager.readSnapshot(app)
        assertTrue(inFlight.bootInProgress)
        assertEquals("FAST_BOOT", inFlight.lastBootMode)

        BootCrashManager.markBootHealthy(app, "FAST_BOOT")
        val healthy = BootCrashManager.readSnapshot(app)
        assertFalse(healthy.bootInProgress)
        assertEquals(0, healthy.uncleanBootCount)
        assertNull(healthy.lastCrashSummary)
    }

    @Test
    fun crashWatchdogAndBootLoopTriggerCrashRecovery() {
        // Case 1: Explicit uncaught crash record overrides Fast Boot -> CRASH_RECOVERY
        BootCrashManager.recordCrash(app, "RuntimeException: Simulated OS fault")
        val modeAfterCrash = BootCrashManager.beginBoot(
            context = app,
            fastBootEnabled = true,
            crashRecoveryEnabled = true
        )
        assertEquals("CRASH_RECOVERY", modeAfterCrash)
        assertEquals("RuntimeException: Simulated OS fault", BootCrashManager.readSnapshot(app).lastCrashSummary)

        // Case 2: Safe recovery clears crash state -> normal/fast boot resumes
        BootCrashManager.clearCrashState(app)
        assertEquals(
            "FAST_BOOT",
            BootCrashManager.beginBoot(app, fastBootEnabled = true, crashRecoveryEnabled = true)
        )

        // Case 3: Consecutive incomplete boots (boot-loop watchdog) -> CRASH_RECOVERY
        assertEquals(
            "NORMAL",
            BootCrashManager.beginBoot(app, fastBootEnabled = false, crashRecoveryEnabled = true)
        )
        val loopMode = BootCrashManager.beginBoot(app, fastBootEnabled = false, crashRecoveryEnabled = true)
        assertEquals("CRASH_RECOVERY", loopMode)
        assertTrue(BootCrashManager.readSnapshot(app).uncleanBootCount >= 2)
    }

    @Test
    fun viewModelRecoveryNavigationDiagnosticsAndFastBootWork() {
        val vm = S40ViewModel(app)
        vm.startBootSequence(forceRecovery = true)
        assertEquals(S40BootState.RECOVERY, vm.bootState.value)

        // Navigate down to item 3 (OS & HAL diagnostics)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(3, vm.recoverySelectedIdx.value)
        vm.onKeyPress(S40Key.SELECT)
        val diag = vm.recoveryDiagnosticText.value
        assertNotNull(diag)
        assertTrue(diag!!.contains("OS Core:"))
        assertTrue(diag.contains("HAL Telemetry:"))

        // Soft-Right closes diagnostics back to recovery list
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertNull(vm.recoveryDiagnosticText.value)

        // Pressing key 2 executes "Fast boot now"
        vm.onKeyPress(S40Key.NUM_2)
        assertEquals(S40BootState.BOOTING, vm.bootState.value)
        assertTrue(vm.bootIsFast.value)

        // Allow 420ms fast boot coroutine on Dispatchers.Main to complete
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)
        assertEquals(S40BootState.STANDBY, vm.bootState.value)
        assertFalse(BootCrashManager.readSnapshot(app).bootInProgress)
    }

    @Test
    fun crashRecoveryUiDisplaysSummaryAndSafeBootAction() {
        var activatedIdx = -1
        var rebooted = false
        composeRule.setContent {
            S40RecoveryScreen(
                isCrashRecovery = true,
                crashSummary = "IllegalStateException: Kernel buffer fault",
                failureCount = 2,
                selectedIndex = 0,
                diagnosticText = null,
                theme = S40ThemePreset.NOKIA_BLUE,
                onSelectIndex = {},
                onActivateIndex = { activatedIdx = it },
                onCloseDiagnostics = {},
                onQuickReboot = { rebooted = true }
            )
        }
        composeRule.onNodeWithTag("recovery_screen").assertIsDisplayed()
        composeRule.onNodeWithText("NOKIA CRASH RECOVERY").assertIsDisplayed()
        composeRule.onNodeWithText("ERR:2").assertIsDisplayed()
        composeRule.onNodeWithText("Safe Boot (Clear cache & tabs)").assertIsDisplayed()
        composeRule.onNodeWithTag("recovery_option_0").performClick()
        assertEquals(0, activatedIdx)
        composeRule.onNodeWithText("Reboot").performClick()
        assertTrue(rebooted)
    }

    @Test
    fun keypadAuditNativeHalAndBrowserEditableInputWorkEndToEnd() {
        NokiaNativeBridge.initialize(physW = 240, physH = 320, dpi = 160)
        // Ensure all 21 physical S40 keys dispatch cleanly to HAL without exceptions
        S40Key.entries.forEach { key ->
            NokiaNativeBridge.pushKey(key, true)
            NokiaNativeBridge.pushKey(key, false)
        }

        // Spatial browser focus near bottom edge should return edge scroll hint
        NokiaBrowserFacade.clearFocus()
        NokiaBrowserFacade.updateDomFocusCandidates(
            listOf(
                BrowserFocusCandidate(1, "A", "Top Link", "https://example.com/1", 0.1f, 0.2f, 0.5f, 0.08f, false),
                BrowserFocusCandidate(2, "INPUT", "Search box", "", 0.1f, 0.88f, 0.6f, 0.08f, true)
            )
        )
        val jumpCmd = NokiaBrowserFacade.dispatchPageKey(S40Key.DPAD_DOWN, isLongPress = false, repeatTicks = 0)
        assertEquals(BrowserCommandType.FOCUS_NEXT, jumpCmd.type)
        assertEquals(2, jumpCmd.targetNodeId)
        assertTrue("Expected edge auto-scroll when focusing bottom node", jumpCmd.scrollDy > 0)

        // Editable focused node directly focuses the DOM input (no custom popup dialog)
        val vm = S40ViewModel(app)
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)
        vm.navigateTo(S40Screen.WebBrowserView("https://example.com"))
        NokiaBrowserFacade.setPointerMode(false)
        NokiaBrowserFacade.updateDomFocusCandidates(
            listOf(BrowserFocusCandidate(2, "INPUT", "Search box", "", 0.1f, 0.2f, 0.6f, 0.08f, true))
        )
        val beforeFocus = vm.browserFocusInputEvent.value
        vm.handleBrowserPageKey(S40Key.SELECT, isLongPress = false, repeatTicks = 0)
        assertNull(vm.dialog.value)
        assertEquals(beforeFocus + 1, vm.browserFocusInputEvent.value)
    }

    @Test
    fun cleanStandbyFlashlightHapticsAndFmRadioWork() {
        val defaultSettings = com.example.engine.S40Settings()
        assertFalse("Home screen shortcut bar should be off by default", defaultSettings.activeStandby)
        assertTrue("Key haptic feedback should default to On", defaultSettings.hapticFeedback)

        val vm = S40ViewModel(app)
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)

        // Standby long-press D-Pad Up toggles flashlight across ViewModel and Native Bridge
        assertFalse(vm.torchEnabled.value)
        assertFalse(NokiaNativeBridge.isTorchOn())
        vm.onKeyLongPress(S40Key.DPAD_UP)
        assertTrue(vm.torchEnabled.value)
        assertTrue(NokiaNativeBridge.isTorchOn())

        // Go-to shortcut "flashlight" toggles it off
        vm.openShortcut("flashlight")
        assertFalse(vm.torchEnabled.value)
        assertFalse(NokiaNativeBridge.isTorchOn())

        // Clean shutdown turns off torch
        vm.setFlashlight(true, silent = true)
        assertTrue(vm.torchEnabled.value)
        vm.startShutdownSequence()
        assertFalse(vm.torchEnabled.value)
        assertFalse(NokiaNativeBridge.isTorchOn())

        // Reboot and verify real Live Radio service validation + haptic toggle
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)
        assertTrue(NokiaNativeBridge.radioIsValidStreamUrl("https://stream.example.com/live.mp3", requireHttps = true))
        assertFalse(NokiaNativeBridge.radioIsValidStreamUrl("http://stream.example.com/live.mp3", requireHttps = true))
        assertFalse(NokiaNativeBridge.radioIsValidStreamUrl("javascript:alert(1)", requireHttps = false))
        assertTrue(NokiaNativeBridge.radioBuildApiSearchUrl(countryCode = "IN", query = "hindi").contains("is_https=true"))
        val testStations = listOf(
            NokiaNativeBridge.RadioStation("s1", "Station One", "IN", "MP3", "https://stream.example.com/one.mp3", 128),
            NokiaNativeBridge.RadioStation("s2", "Station Two", "IN", "AAC", "https://stream.example.com/two.aac", 64)
        )
        NokiaNativeBridge.radioSetStations(testStations)
        assertEquals(2, NokiaNativeBridge.radioStationCount())
        assertEquals(0, NokiaNativeBridge.radioCurrentIndex())
        assertEquals(1, NokiaNativeBridge.radioStepStation(+1))
        assertEquals(0, NokiaNativeBridge.radioStepStation(+1))
        NokiaNativeBridge.radioSetStations(emptyList())
        vm.navigateTo(S40Screen.FmRadio)
        shadowOf(Looper.getMainLooper()).idleFor(100L, TimeUnit.MILLISECONDS)

        vm.setSetting("haptic_feedback", "false")
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.settings.value.hapticFeedback && System.currentTimeMillis() < deadline) {
            Thread.sleep(30L)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertFalse(vm.settings.value.hapticFeedback)
    }

    @Test
    fun shutdownOverlay_displaysUppercaseWithoutDots() {
        composeRule.setContent {
            com.example.ui.S40BootOverlay(
                isShutdown = true,
                style = com.example.model.S40BootStyle.CLASSIC_HANDS,
                modelName = "Nokia 112FE",
                skipAllowed = false,
                onSkip = {}
            )
        }
        composeRule.onNodeWithText("SHUTTING DOWN").assertIsDisplayed()
    }

    @Test
    fun appLaunch_playsNokiaBootHandshakeThenEntersStandby() {
        val vm = S40ViewModel(app)
        assertEquals(S40BootState.BOOTING, vm.bootState.value)
        assertFalse(vm.bootIsFast.value)
        assertEquals(S40Screen.Standby, vm.currentScreen.value)
        shadowOf(Looper.getMainLooper()).idleFor(4200L, TimeUnit.MILLISECONDS)
        assertEquals(S40BootState.STANDBY, vm.bootState.value)
    }

    @Test
    fun radioDirectoryClient_filtersInsecureAndPrioritizesVerifiedStations() {
        val json = """
            [
              {"stationuuid":"1","name":"Unverified","url_resolved":"https://stream.example.com/unverified.mp3","codec":"MP3","bitrate":128,"countrycode":"IN","lastcheckok":0},
              {"stationuuid":"2","name":"Insecure","url_resolved":"http://stream.example.com/insecure.mp3","codec":"MP3","bitrate":128,"countrycode":"IN","lastcheckok":1},
              {"stationuuid":"3","name":"Playlist","url_resolved":"https://stream.example.com/list.m3u","codec":"MP3","bitrate":128,"countrycode":"IN","lastcheckok":1},
              {"stationuuid":"4","name":"Verified Live","url_resolved":"https://stream.example.com/live.aac","codec":"AAC","bitrate":64,"countrycode":"IN","lastcheckok":1}
            ]
        """.trimIndent()
        val parsed = com.example.engine.RadioDirectoryClient.parseStationsJson(json)
        assertEquals(2, parsed.size)
        assertEquals("4", parsed[0].id)
        assertEquals("Verified Live", parsed[0].name)
        assertEquals("1", parsed[1].id)
    }

    @Test
    fun radioCountryPicker_searchAndExactSoftkeysWork() {
        val all = com.example.engine.RadioDirectoryClient.allCountries()
        assertTrue(all.size > 150)
        assertEquals("", all.first().code)
        val indMatches = com.example.engine.RadioDirectoryClient.filterCountries("ind")
        assertTrue(indMatches.any { it.code == "IN" })
        val worldMatches = com.example.engine.RadioDirectoryClient.filterCountries("world")
        assertTrue(worldMatches.any { it.code == "" })

        assertEquals("Cancel", S40Screen.RadioCountryPicker.leftSoftLabel)
        assertEquals("Select", S40Screen.RadioCountryPicker.centerSoftLabel)
        assertEquals("", S40Screen.RadioCountryPicker.rightSoftLabel)

        val vm = S40ViewModel(app)
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)
        vm.navigateTo(S40Screen.FmRadio)
        vm.navigateTo(S40Screen.RadioCountryPicker)
        assertEquals(S40Screen.RadioCountryPicker, vm.currentScreen.value)

        // R softkey does nothing (press & long-press)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals(S40Screen.RadioCountryPicker, vm.currentScreen.value)
        vm.onKeyLongPress(S40Key.SOFT_RIGHT)
        assertEquals(S40Screen.RadioCountryPicker, vm.currentScreen.value)

        // Typing filters query and keeps search non-empty
        vm.setRadioCountrySearch("Jap")
        assertEquals("Jap", vm.radioCountrySearch.value)
        assertEquals(1, vm.selectedIndex.value)

        // L softkey cancels back to FmRadio and clears query
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertEquals(S40Screen.FmRadio, vm.currentScreen.value)
        assertEquals("", vm.radioCountrySearch.value)

        // Selecting a region updates radioRegion and returns to FmRadio
        vm.navigateTo(S40Screen.RadioCountryPicker)
        vm.selectRadioRegion("JP", "Japan")
        assertEquals(S40Screen.FmRadio, vm.currentScreen.value)
        assertEquals("JP", vm.mediaState.value.radioRegion)
    }

    @Test
    fun radioOfflineHwMode_switchesAndStepsFmBandCleanly() {
        val vm = S40ViewModel(app)
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)
        vm.navigateTo(S40Screen.FmRadio)

        assertFalse(vm.mediaState.value.radioOfflineMode)
        assertEquals(NokiaNativeBridge.RADIO_MODE_ONLINE, NokiaNativeBridge.radioTunerMode())

        vm.toggleRadioMode()
        assertTrue(vm.mediaState.value.radioOfflineMode)
        assertEquals(NokiaNativeBridge.RADIO_MODE_OFFLINE_HW, NokiaNativeBridge.radioTunerMode())

        NokiaNativeBridge.radioSetHwFreqKhz(108000)
        vm.refreshRadioHwStatus()
        assertEquals("108.0 MHz", NokiaNativeBridge.radioFormatFreqMhz(vm.mediaState.value.radioHwFreqKhz))
        vm.stepRadioStation(+1)
        assertEquals(87500, vm.mediaState.value.radioHwFreqKhz)
        vm.stepRadioStation(-1)
        assertEquals(108000, vm.mediaState.value.radioHwFreqKhz)

        // Switch back to Online
        vm.toggleRadioMode()
        assertFalse(vm.mediaState.value.radioOfflineMode)
        assertEquals(NokiaNativeBridge.RADIO_MODE_ONLINE, NokiaNativeBridge.radioTunerMode())
    }

    @Test
    fun alarmRinging_payloadAndSnoozeStopLifecycleWorkCorrectly() {
        val settings = com.example.engine.S40Settings(time24h = false)
        val payload = com.example.ui.components.buildCppFbOverlayPayload(
            settings = settings,
            nowMillis = 1_700_000_000_000L,
            operatorName = "Jio",
            isScreenSaverActive = false,
            ringingAlarm = com.example.model.AlarmRingingState(
                alarmId = 42L,
                label = "Morning",
                timeHm = "07:30",
                snoozeCount = 1,
                isSnoozedRing = true
            ),
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertNotNull(payload)
        assertEquals("", payload!!.headerTitle)
        assertEquals("Stop", payload.softLeft)
        assertEquals("", payload.softCenter)
        assertEquals("Snooze", payload.softRight)
        assertEquals("ALARM_RINGING", payload.heroStatus)
        assertFalse("Alarm screen should adapt to active theme", payload.heroDarkSurface)
        assertEquals("Morning", payload.heroSub)
        assertEquals("Snooze 1/3", payload.bodyText)

        val vm = S40ViewModel(app)
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)

        val sampleAlarm = com.example.data.AlarmEntity(
            id = 99L,
            timeHm = "06:45",
            label = "Wake up",
            isEnabled = true,
            repeatDaily = false
        )
        vm.triggerAlarmPreviewRinging(sampleAlarm)
        assertNotNull(vm.ringingAlarm.value)
        assertEquals("06:45", vm.ringingAlarm.value!!.timeHm)

        // Right softkey = Snooze (clears active ringing overlay cleanly)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertNull(vm.ringingAlarm.value)

        // Re-trigger and Left softkey = Stop (clears active ringing overlay cleanly)
        vm.triggerAlarmPreviewRinging(sampleAlarm)
        assertNotNull(vm.ringingAlarm.value)
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertNull(vm.ringingAlarm.value)

        // Configurable snooze time persists and appears in alarm overlay payload
        vm.setAlarmSnoozeMinutes(15)
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.settings.value.alarmSnoozeMinutes != 15 && System.currentTimeMillis() < deadline) {
            Thread.sleep(30L)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertEquals(15, vm.settings.value.alarmSnoozeMinutes)
        val customSnoozePayload = com.example.ui.components.buildCppFbOverlayPayload(
            settings = vm.settings.value,
            nowMillis = 1_700_000_000_000L,
            operatorName = "Jio",
            isScreenSaverActive = false,
            ringingAlarm = com.example.model.AlarmRingingState(
                alarmId = 99L,
                label = "Wake up",
                timeHm = "06:45"
            ),
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertTrue(customSnoozePayload?.bodyText?.contains("15m snooze") == true)
    }

    @Test
    fun alarmCustomRepeatDaysAndTimezoneWeekdayMatchingWork() {
        val onceAlarm = com.example.data.AlarmEntity(
            id = 1L, timeHm = "06:30", isEnabled = true, repeatDaily = false, repeatDaysMask = 0
        )
        assertTrue(onceAlarm.isOnce())
        assertEquals("Once", onceAlarm.repeatSummary())
        assertTrue(onceAlarm.matchesCalendarDay(java.util.Calendar.SUNDAY))

        val weekdays = onceAlarm.withRepeatMask(com.example.data.AlarmEntity.MASK_WEEKDAYS)
        assertFalse(weekdays.isOnce())
        assertEquals("Mon-Fri", weekdays.repeatSummary())
        assertTrue(weekdays.matchesCalendarDay(java.util.Calendar.MONDAY))
        assertTrue(weekdays.matchesCalendarDay(java.util.Calendar.FRIDAY))
        assertFalse(weekdays.matchesCalendarDay(java.util.Calendar.SATURDAY))

        val monWed = com.example.data.AlarmEntity(id = 2L, repeatDaily = false)
            .toggleRepeatDay(0) // Mon
            .toggleRepeatDay(2) // Wed
        assertEquals("Mon,Wed", monWed.repeatSummary())
        assertTrue(monWed.hasDay(0))
        assertFalse(monWed.hasDay(1))
        assertTrue(monWed.hasDay(2))
        assertTrue(monWed.matchesCalendarDay(java.util.Calendar.WEDNESDAY))
        assertFalse(monWed.matchesCalendarDay(java.util.Calendar.THURSDAY))
    }

    @Test
    fun powerOffRtcAlarm_wakesFromOffSnoozesAndPromptsSwitchOn() {
        val vm = S40ViewModel(app)
        vm.startBootSequence(ignoreCrashOnce = true, forceFastBoot = true)
        shadowOf(Looper.getMainLooper()).idleFor(600L, TimeUnit.MILLISECONDS)
        assertEquals(S40BootState.STANDBY, vm.bootState.value)

        // Force power off (phone switch off)
        vm.forceShutdownSequence()
        assertEquals(S40BootState.OFF, vm.bootState.value)

        // Simulate RTC trigger while powered off
        val alarm = com.example.data.AlarmEntity(
            id = 77L,
            label = "Wake Up",
            timeHm = "06:00",
            isEnabled = true,
            repeatDaily = true,
            repeatDaysMask = com.example.data.AlarmEntity.MASK_DAILY,
            vibrate = true
        )
        vm.triggerAlarmPreviewRinging(alarm)
        val ring1 = vm.ringingAlarm.value
        assertNotNull(ring1)
        assertTrue(ring1!!.wokenFromPowerOff)
        assertEquals(S40BootState.OFF, vm.bootState.value)

        // Snooze while OFF -> returns to dark OFF state cleanly without boot prompt
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertNull(vm.ringingAlarm.value)
        assertFalse(vm.powerOffAlarmBootPrompt.value)
        assertEquals(S40BootState.OFF, vm.bootState.value)

        // Fast-forward RTC clock past snooze interval -> wakes from OFF again
        val futureNow = System.currentTimeMillis() + (vm.settings.value.alarmSnoozeMinutes + 1) * 60_000L
        vm.evaluateRtcAlarmTick(futureNow)
        val ring2 = vm.ringingAlarm.value
        assertNotNull(ring2)
        assertTrue(ring2!!.wokenFromPowerOff)
        assertTrue(ring2.isSnoozedRing)
        assertEquals(1, ring2.snoozeCount)

        // Stop while OFF -> shows Nokia "Switch on the phone?" C++ overlay prompt
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertNull(vm.ringingAlarm.value)
        assertTrue(vm.powerOffAlarmBootPrompt.value)
        val promptPayload = com.example.ui.components.buildCppFbOverlayPayload(
            settings = vm.settings.value,
            nowMillis = futureNow,
            operatorName = "Jio",
            isScreenSaverActive = false,
            ringingAlarm = null,
            powerOffAlarmBootPrompt = true,
            keyguardLocked = false,
            lockedEmergencyBuf = "",
            inCall = null
        )
        assertEquals("Alarm", promptPayload?.headerTitle)
        assertEquals("Yes", promptPayload?.softLeft)
        assertEquals("No", promptPayload?.softRight)

        // Choose No -> stays cleanly switched OFF
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertFalse(vm.powerOffAlarmBootPrompt.value)
        assertEquals(S40BootState.OFF, vm.bootState.value)

        // Ring & Stop again, then choose Yes -> boots cleanly without crash recovery
        vm.triggerAlarmPreviewRinging(alarm)
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertTrue(vm.powerOffAlarmBootPrompt.value)
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertFalse(vm.powerOffAlarmBootPrompt.value)
        assertTrue(vm.bootState.value == S40BootState.BOOTING || vm.bootState.value == S40BootState.STANDBY)
    }
}
