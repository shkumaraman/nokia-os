package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.data.ContactEntity
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40Screen
import com.example.model.stringsFor
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.MailHomeScreen
import com.example.ui.screens.OrganiserHomeScreen
import com.example.ui.screens.ServiceCommandsScreen
import com.example.ui.screens.buildMainMenuItems
import com.example.viewmodel.OrganizerUiState
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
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
class MainMenuAndOrganizerAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.READY, "Nokia GSM")
    }

    @After
    fun tearDown() {
        S40SystemActions.testSimOverride = null
    }

    private fun awaitCondition(timeoutMs: Long = 3000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        assertTrue("Condition was not satisfied within ${timeoutMs}ms", predicate())
    }

    @Test
    fun mainMenuIncludesCalendarAndCalculatorAndOrganiserExcludesThem() {
        val items = buildMainMenuItems(stringsFor(S40Language.EN), showSimServices = true)
        assertTrue(items.any { it.id == "calendar" && it.screen == S40Screen.CalendarMonth })
        assertTrue(items.any { it.id == "calculator" && it.screen == S40Screen.Calculator })
        assertTrue(items.any { it.id == "alarms" && it.screen == S40Screen.AlarmClock })
        assertTrue(
            items.any {
                it.id == "email" &&
                    it.label == "Gmail" &&
                    it.screen == S40Screen.WebBrowserView(
                        com.example.nativeos.NokiaNativeBridge.GMAIL_INBOX_URL,
                        isMailApp = true
                    )
            }
        )

        composeRule.setContent {
            OrganiserHomeScreen(
                settings = S40Settings(),
                selectedIndex = 0,
                torchOn = false,
                onSelect = {},
                onNavigate = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("organiser_home_list").assertIsDisplayed()
        composeRule.onAllNodesWithText("Alarm clock").assertCountEquals(0)
        composeRule.onNodeWithText("Flashlight").assertIsDisplayed()
        composeRule.onAllNodesWithText("Calendar").assertCountEquals(0)
        composeRule.onAllNodesWithText("Calculator").assertCountEquals(0)
    }

    @Test
    fun calculatorAndStopwatchAndTimerSoftkeyUiClean() {
        composeRule.setContent {
            CalculatorScreen(
                org = OrganizerUiState(calcDisplay = "42", calcPrev = 6.0, calcOp = "×"),
                settings = S40Settings()
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("calculator_screen").assertIsDisplayed()
        composeRule.onNodeWithText("42").assertIsDisplayed()
        composeRule.onNodeWithTag("calc_btn_plus").assertIsDisplayed()
        composeRule.onNodeWithTag("calc_btn_minus").assertIsDisplayed()
        composeRule.onNodeWithTag("calc_btn_mul").assertIsDisplayed()
        composeRule.onNodeWithTag("calc_btn_div").assertIsDisplayed()
        composeRule.onNodeWithTag("calc_btn_equals").assertIsDisplayed()
        composeRule.onNodeWithText("▲  +").assertDoesNotExist()
        composeRule.onNodeWithText("0–9 Digits • * Decimal • # Equals").assertIsDisplayed()

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        vm.navigateTo(S40Screen.Calculator)

        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_2)
        vm.onKeyPress(S40Key.DPAD_UP) // +
        vm.onKeyPress(S40Key.NUM_8)
        vm.onKeyPress(S40Key.SELECT)  // =
        assertEquals("20", vm.organizerState.value.calcDisplay)

        vm.onKeyPress(S40Key.SOFT_RIGHT) // Clear
        assertEquals("0", vm.organizerState.value.calcDisplay)

        // Percentage: 200 + 10% = 220
        vm.onKeyPress(S40Key.NUM_2)
        vm.onKeyPress(S40Key.NUM_0)
        vm.onKeyPress(S40Key.NUM_0)
        vm.onKeyPress(S40Key.DPAD_UP)
        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_0)
        vm.applyCalcPercent()
        assertEquals("20", vm.organizerState.value.calcDisplay)
        vm.evalCalc()
        assertEquals("220", vm.organizerState.value.calcDisplay)

        // Chained operation & backspace: 2 + 3 + 4 = 9
        vm.clearAllCalc()
        vm.onKeyPress(S40Key.NUM_2)
        vm.onKeyPress(S40Key.DPAD_UP)
        vm.onKeyPress(S40Key.NUM_3)
        vm.onKeyPress(S40Key.DPAD_UP)
        assertEquals("5", vm.organizerState.value.calcDisplay)
        vm.onKeyPress(S40Key.NUM_4)
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("9", vm.organizerState.value.calcDisplay)

        // Square root & Memory
        vm.applyCalcUnary("√")
        assertEquals("3", vm.organizerState.value.calcDisplay)
        vm.applyCalcMemory("M+")
        vm.clearAllCalc()
        vm.applyCalcMemory("MR")
        assertEquals("3", vm.organizerState.value.calcDisplay)
        vm.applyCalcUnary("x²")
        assertEquals("9", vm.organizerState.value.calcDisplay)
        vm.applyCalcMemory("MC")
        assertEquals(null, vm.organizerState.value.calcMemory)

        // Division by zero in chained op clears stale calcLastExpr; operator after Error sets calcPrev = 0.0
        vm.onKeyPress(S40Key.DPAD_LEFT) // ÷
        vm.onKeyPress(S40Key.NUM_0)
        vm.onKeyPress(S40Key.DPAD_UP)   // + (intermediate 9 ÷ 0)
        assertEquals("Error", vm.organizerState.value.calcDisplay)
        assertEquals("", vm.organizerState.value.calcLastExpr)
        vm.applyCalcMemory("M+")
        assertEquals(null, vm.organizerState.value.calcMemory)
        vm.setCalcOp("+")
        assertEquals(0.0, vm.organizerState.value.calcPrev ?: -1.0, 0.001)
        assertEquals("+", vm.organizerState.value.calcOp)
        assertEquals("0.3", com.example.nativeos.NokiaNativeBridge.calcFormatNumber(0.1 + 0.2))
        assertEquals(9.0, com.example.nativeos.NokiaNativeBridge.calcEvaluateUnary(81.0, "√"), 0.001)

        // Backspace while typing
        vm.clearAllCalc()
        vm.onKeyPress(S40Key.NUM_4)
        vm.onKeyPress(S40Key.NUM_5)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("4", vm.organizerState.value.calcDisplay)

        vm.setTimerSeconds(45)
        assertEquals(45, vm.organizerState.value.timerSecondsLeft)
        vm.toggleStopwatch()
        assertTrue(vm.organizerState.value.swRunning)
        vm.lapStopwatch()
        assertEquals(1, vm.organizerState.value.swLaps.size)
        vm.resetStopwatch()
        assertTrue(vm.organizerState.value.swLaps.isEmpty())
    }

    @Test
    fun serviceCommandsAndInstantMessagingAndSpeedDialWorkCleanly() {
        assertEquals("Options", S40Screen.ServiceCommands.leftSoftLabel)
        assertEquals("Options", S40Screen.Stopwatch.leftSoftLabel)

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.ServiceCommands)
        vm.setUssdCode("")
        vm.onKeyPress(S40Key.STAR)
        vm.onKeyPress(S40Key.HASH)
        vm.onKeyPress(S40Key.NUM_0)
        vm.onKeyPress(S40Key.NUM_6)
        vm.onKeyPress(S40Key.HASH)
        assertEquals("*#06#", vm.ussdCode.value)

        vm.onKeyPress(S40Key.SELECT)
        assertEquals("Phone info", vm.dialog.value?.title)
        vm.dismissDialog()

        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("*#06", vm.ussdCode.value)

        vm.selectCalDay(40)
        assertEquals(31, vm.organizerState.value.selectedCalDay)
        assertTrue(vm.formatCalendarDateIso(9).endsWith("-09"))

        vm.navigateTo(S40Screen.InstantMessaging)
        vm.sendInstantMessage("Hello from S40 IM")
        awaitCondition { vm.messages.value.any { it.folder == "IM" && it.body == "Hello from S40 IM" } }
        assertEquals("", vm.textBuffer.value)

        val contact = ContactEntity(name = "Asha", phone = "9811002233")
        vm.saveContact(contact)
        awaitCondition { vm.contacts.value.any { it.phone == "9811002233" } }
        val saved = vm.contacts.value.first { it.phone == "9811002233" }
        vm.assignSpeedDial(3, saved)
        awaitCondition { vm.contacts.value.first { it.id == saved.id }.speedDialKey == 3 }
        vm.clearSpeedDial(3)
        awaitCondition { vm.contacts.value.first { it.id == saved.id }.speedDialKey == null }
        assertNull(vm.contacts.value.first { it.id == saved.id }.speedDialKey)

        composeRule.setContent {
            ServiceCommandsScreen(settings = S40Settings(), currentCode = "*#06#")
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("service_commands_screen").assertIsDisplayed()
        composeRule.onNodeWithText("*#06#", substring = true).assertIsDisplayed()
    }

    @Test
    fun mailAppHomeAndLocalEmailComposeAndSendWork() {
        composeRule.setContent {
            MailHomeScreen(
                settings = S40Settings(),
                messages = emptyList(),
                selectedIndex = 0,
                onSelect = {},
                onActivateItem = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("mail_home_list").assertIsDisplayed()
        composeRule.onNodeWithText("Gmail").assertIsDisplayed()
        composeRule.onNodeWithText("Compose Gmail").assertIsDisplayed()
        composeRule.onNodeWithText("Google Account").assertIsDisplayed()
        composeRule.onNodeWithText("Local Mailbox").assertIsDisplayed()
        composeRule.onNodeWithText("Account status").assertIsDisplayed()

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        vm.navigateTo(S40Screen.MessageCompose("EMAIL"))
        vm.onKeyPress(S40Key.DPAD_UP) // focus To field
        vm.onKeyPress(S40Key.NUM_2)   // 'a' in multi-tap on EMAIL recipient
        vm.onKeyPress(S40Key.STAR)    // '@'
        assertTrue(vm.composeRecipient.value.contains("@"))

        vm.setComposeRecipient("asha@nokia.local")
        vm.setComposeSubject("Test Mail")
        vm.setTextBuffer("Hello from Nokia Mail")
        vm.sendMessageToRecipient("EMAIL", "asha@nokia.local", popTwice = false)
        awaitCondition {
            vm.messages.value.any {
                it.folder == "EMAIL" &&
                    it.type == "EMAIL" &&
                    it.senderOrRecipient == "asha@nokia.local" &&
                    it.subject == "Test Mail" &&
                    it.body == "Hello from Nokia Mail"
            }
        }
    }
}
