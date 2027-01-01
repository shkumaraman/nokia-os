package com.example

import android.app.Application
import android.os.Looper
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
import com.example.ui.screens.buildMainMenuItems
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainMenuAndOrganizerAuditTest {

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
                    it.label == "Mail" &&
                    it.screen == S40Screen.MailHome
            }
        )
    }

    @Test
    fun calculatorAndStopwatchAndTimerSoftkeyUiClean() {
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

        // Backspace while typing, then clear to 0, then Back when empty
        vm.clearAllCalc()
        vm.onKeyPress(S40Key.NUM_4)
        vm.onKeyPress(S40Key.NUM_5)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("4", vm.organizerState.value.calcDisplay)
        assertEquals(S40Screen.Calculator, vm.currentScreen.value)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("0", vm.organizerState.value.calcDisplay)
        assertEquals(S40Screen.Calculator, vm.currentScreen.value)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertTrue(vm.currentScreen.value !is S40Screen.Calculator)

        // Pending op / zero result / decimal clears first, then navigates back on next R press
        vm.navigateTo(S40Screen.Calculator)
        vm.onKeyPress(S40Key.NUM_5)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        vm.onKeyPress(S40Key.NUM_5)
        vm.onKeyPress(S40Key.SELECT) // 5 - 5 = 0, calcLastExpr non-empty
        assertEquals("0", vm.organizerState.value.calcDisplay)
        assertTrue(vm.organizerState.value.hasCalcContent)
        vm.onKeyPress(S40Key.SOFT_RIGHT) // Clear stale expression
        assertEquals(S40Screen.Calculator, vm.currentScreen.value)
        assertEquals("", vm.organizerState.value.calcLastExpr)
        assertTrue(!vm.organizerState.value.hasCalcContent)
        vm.onKeyPress(S40Key.SOFT_RIGHT) // Now empty -> Back
        assertTrue(vm.currentScreen.value !is S40Screen.Calculator)

        // Long press R clears all when content present, goes back when empty
        vm.navigateTo(S40Screen.Calculator)
        vm.onKeyPress(S40Key.NUM_7)
        vm.onKeyPress(S40Key.NUM_8)
        vm.onKeyLongPress(S40Key.SOFT_RIGHT, isRepeat = false)
        assertEquals(S40Screen.Calculator, vm.currentScreen.value)
        assertEquals("0", vm.organizerState.value.calcDisplay)
        vm.onKeyLongPress(S40Key.SOFT_RIGHT, isRepeat = false)
        assertTrue(vm.currentScreen.value !is S40Screen.Calculator)

        // Decimal "0." is content -> Clear back to "0"
        vm.navigateTo(S40Screen.Calculator)
        vm.onKeyPress(S40Key.STAR)
        assertEquals("0.", vm.organizerState.value.calcDisplay)
        assertTrue(vm.organizerState.value.hasCalcContent)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("0", vm.organizerState.value.calcDisplay)
        assertEquals(S40Screen.Calculator, vm.currentScreen.value)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertTrue(vm.currentScreen.value !is S40Screen.Calculator)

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
    }

    @Test
    fun mailAppHomeAndLocalEmailComposeAndSendWork() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        vm.navigateTo(S40Screen.MessageCompose("EMAIL"))
        vm.onKeyPress(S40Key.DPAD_UP) // focus Subject field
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
