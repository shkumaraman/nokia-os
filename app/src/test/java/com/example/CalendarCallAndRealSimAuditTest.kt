package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BootCrashManager
import com.example.engine.DeviceRadioState
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.model.InCallState
import com.example.model.S40ThemePreset
import com.example.ui.S40ActiveCallOverlay
import com.example.ui.S40StatusBar
import com.example.ui.screens.CalendarMonthScreen
import com.example.ui.screens.StandbyScreen
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class CalendarCallAndRealSimAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
    }

    @After
    fun tearDown() {
        S40SystemActions.testSimOverride = null
    }

    @Test
    fun calendarJumpToDateParsesValidDatesAndRejectsInvalidOnes() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        assertTrue(vm.parseAndJumpToDate("29/02/2024"))
        assertEquals("2024-02-29", vm.formatCalendarDateIso())

        assertFalse(vm.parseAndJumpToDate("29/02/2025"))
        assertFalse(vm.parseAndJumpToDate("32/01/2026"))
        assertFalse(vm.parseAndJumpToDate("15/13/2026"))

        assertTrue(vm.parseAndJumpToDate("15-08-2026"))
        assertEquals("2026-08-15", vm.formatCalendarDateIso())

        vm.shiftCalMonth(1)
        assertEquals("2026-09-15", vm.formatCalendarDateIso())
    }

    @Test
    fun calendarMonthScreenShowsCleanNoEntriesAndMarksSundays() {
        // August 2026: Aug 2, 9, 16, 23, 30 are Sundays
        composeRule.setContent {
            CalendarMonthScreen(
                events = emptyList(),
                year = 2026,
                monthZeroIndexed = 7, // August (0-indexed)
                selectedDay = 15,
                settings = S40Settings(),
                onSelectDay = {}
            )
        }
        composeRule.onNodeWithText("No entries").assertIsDisplayed()
        composeRule.onAllNodesWithText("No entries • OK to add").fetchSemanticsNodes().let {
            assertTrue("Redundant OK to add hint must be removed", it.isEmpty())
        }
        composeRule.onNodeWithTag("calendar_sunday_2").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_sunday_16").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_prev_month").assertIsDisplayed()
        composeRule.onNodeWithTag("calendar_next_month").assertIsDisplayed()
    }

    @Test
    fun activeCallOverlayShowsCallerTextWithoutTelephoneIcons() {
        composeRule.setContent {
            S40ActiveCallOverlay(
                call = InCallState(
                    number = "9876543210",
                    contactName = "Aman",
                    isConnected = true,
                    durationSeconds = 42,
                    simSlot = "Airtel"
                ),
                theme = S40ThemePreset.NOKIA_BLUE
            )
        }
        composeRule.onNodeWithText("Active call").assertIsDisplayed()
        composeRule.onNodeWithText("Aman").assertIsDisplayed()
        composeRule.onNodeWithText("9876543210").assertIsDisplayed()
        composeRule.onNodeWithText("00:42").assertIsDisplayed()
        composeRule.onNodeWithText("End call: Press red key").assertIsDisplayed()
    }

    @Test
    fun statusBarShowsNoSimAndNoFake3gWhenSimAbsentOrRadioUnknown() {
        composeRule.setContent {
            S40StatusBar(
                settings = S40Settings(),
                nowMillis = System.currentTimeMillis(),
                unreadCount = 0,
                hasActiveAlarm = false,
                keyguardLocked = false,
                transparentOnStandby = false,
                simStatus = DeviceSimStatus.NO_SIM,
                radioState = DeviceRadioState(
                    isAirplaneMode = false,
                    signalBars = 0,
                    networkLabel = "",
                    batteryBars = 2
                )
            )
        }
        composeRule.onNodeWithText("No SIM").assertIsDisplayed()
        composeRule.onAllNodesWithText("3G").fetchSemanticsNodes().let {
            assertTrue("Status bar must not show fake 3G without real OS signal", it.isEmpty())
        }
    }

    @Test
    fun standbyNeverShowsFakeNokiaOperatorWhenSimMissing() {
        composeRule.setContent {
            StandbyScreen(
                settings = S40Settings(operatorName = "NOKIA"),
                nowMillis = System.currentTimeMillis(),
                events = emptyList(),
                isMusicPlaying = false,
                isFmPlaying = false,
                fmStationName = "",
                unreadCount = 0,
                simInfo = DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM"),
                onOpenShortcut = {},
                onOpenMainMenu = {},
                onOpenInbox = {}
            )
        }
        composeRule.onNodeWithText("Insert SIM").assertIsDisplayed()
        composeRule.onAllNodesWithText("NOKIA").fetchSemanticsNodes().let {
            assertTrue("Standby must not show fake NOKIA carrier when no SIM is inserted", it.isEmpty())
        }
    }
}
