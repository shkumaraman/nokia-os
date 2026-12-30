package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40SystemActions
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class CallLogAndDialerTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        S40SystemActions.testSimOverride = null
    }

    @After
    fun tearDown() {
        S40SystemActions.testSimOverride = null
    }

    @Test
    fun greenCallKeyOpensRecentCallsAndNeverStacksDuplicates() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        vm.onKeyPress(S40Key.CALL)
        val cur = vm.currentScreen.value
        assertTrue(cur is S40Screen.CallLogList)
        assertEquals("ALL", (cur as S40Screen.CallLogList).filter)
        assertEquals("Recent calls", cur.title)

        // Pressing CALL while already on CallLogList calls activeScreenPrimaryAction instead of pushing a duplicate screen
        var invokedLeftSoft: Boolean? = null
        vm.activeScreenPrimaryAction = { isLeft -> invokedLeftSoft = isLeft }
        vm.onKeyPress(S40Key.CALL)
        assertEquals(false, invokedLeftSoft)
        vm.navigateBack()
        assertTrue("Single Back from CallLogList should return to Standby (no duplicate stacked)", vm.currentScreen.value is S40Screen.Standby)
    }

    @Test
    fun placeCallEnforcesDeviceSimAndRunsInsideNokiaOsWithoutAndroidDialer() {
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM")
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Without SIM: regular call shows "No SIM card" inside Nokia OS and never starts Android dialer
        vm.placeCall("9876543210", "Aman")
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertNull("Must NOT dispatch external ACTION_DIAL intent", shadowOf(app).nextStartedActivity)
        assertNull("Call must not connect without SIM", vm.inCall.value)
        assertEquals("No SIM card", vm.dialog.value?.title)
        vm.dismissDialog()

        // Without SIM: emergency call 112 still runs inside Nokia OS
        vm.placeCall("112")
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertNull("Emergency call stays inside Nokia OS", shadowOf(app).nextStartedActivity)
        assertNotNull(vm.inCall.value)
        assertEquals("112", vm.inCall.value?.number)
        assertEquals("Emergency", vm.inCall.value?.simSlot)
        vm.endCall()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertNull(vm.inCall.value)

        // With SIM ready: regular call runs inside Nokia OS call overlay & logs on end
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.READY, "Nokia GSM")
        vm.placeCall("9876543210", "Aman")
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertNull("Must NOT dispatch external ACTION_DIAL intent when SIM ready", shadowOf(app).nextStartedActivity)
        val activeCall = vm.inCall.value
        assertNotNull("Expected Nokia in-OS call overlay", activeCall)
        assertEquals("Aman", activeCall?.contactName)
        assertEquals("Nokia GSM", activeCall?.simSlot)

        shadowOf(Looper.getMainLooper()).idleFor(1500, TimeUnit.MILLISECONDS)
        assertEquals(true, vm.inCall.value?.isConnected)
        vm.endCall()
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.callLogs.value.none { it.number == "9876543210" && it.type == "DIALLED" } && System.currentTimeMillis() < deadline) {
            Thread.sleep(25L)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertNull(vm.inCall.value)
        assertTrue(vm.callLogs.value.any { it.number == "9876543210" && it.type == "DIALLED" })
    }

    @Test
    fun callLogFilterTitlesAreCleanAndReadable() {
        assertEquals("Recent calls", S40Screen.CallLogList("ALL").title)
        assertEquals("Missed calls", S40Screen.CallLogList("MISSED").title)
        assertEquals("Received calls", S40Screen.CallLogList("RECEIVED").title)
        assertEquals("Dialled calls", S40Screen.CallLogList("DIALLED").title)
    }

    @Test
    fun sendSmsEnforcesDeviceSimAndStaysInsideNokiaOs() {
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM")
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        vm.navigateTo(S40Screen.MessageCompose("SMS", initialBody = "Hello from Nokia"))
        vm.sendMessageToRecipient(type = "SMS", recipient = "9876543210", popTwice = false)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertNull("SMS must NOT launch Android Messages app", shadowOf(app).nextStartedActivity)
        assertEquals("No SIM card", vm.dialog.value?.title)
        vm.dismissDialog()

        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.READY, "Nokia GSM")
        vm.sendMessageToRecipient(type = "SMS", recipient = "9876543210", popTwice = false)
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.messages.value.none { it.folder == "SENT" && it.body == "Hello from Nokia" } && System.currentTimeMillis() < deadline) {
            Thread.sleep(25L)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertNull("SMS must stay inside Nokia OS even when SIM ready", shadowOf(app).nextStartedActivity)
        assertTrue(vm.messages.value.any { it.folder == "SENT" && it.body == "Hello from Nokia" })
    }

    @Test
    fun dialedNumberRemainsInDialerAfterCallEnds() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Dial 112 (works even without SIM) from Standby -> Dialer
        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_2)
        shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
        assertTrue(vm.currentScreen.value is S40Screen.Dialer)
        assertEquals("112", vm.dialBuffer.value)

        // Place call via green CALL key
        vm.onKeyPress(S40Key.CALL)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertNotNull(vm.inCall.value)

        // Cut call via red END_POWER key -> returns to Dialer with dialed number preserved
        vm.onKeyPress(S40Key.END_POWER)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertNull(vm.inCall.value)
        assertTrue(vm.currentScreen.value is S40Screen.Dialer)
        assertEquals("112", vm.dialBuffer.value)

        // Pressing END_POWER again from Dialer goes Home (Standby) and clears the buffer
        vm.onKeyPress(S40Key.END_POWER)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        assertTrue(vm.currentScreen.value is S40Screen.Standby)
        assertEquals("", vm.dialBuffer.value)
    }

    @Test
    fun dialerSupportsInternationalPlusViaQuickStarDoubleTapAndLongPressStarOrZero() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // 1. From Standby, tap '*' once -> Dialer with "*", tap '*' again quickly -> "+", then 9 1 -> "+91"
        vm.onKeyPress(S40Key.STAR)
        assertTrue(vm.currentScreen.value is S40Screen.Dialer)
        assertEquals("*", vm.dialBuffer.value)

        vm.onKeyPress(S40Key.STAR)
        assertEquals("+", vm.dialBuffer.value)

        // Continuing rapid '*' taps cycles + -> p -> w -> *
        vm.onKeyPress(S40Key.STAR)
        assertEquals("p", vm.dialBuffer.value)
        vm.onKeyPress(S40Key.STAR)
        assertEquals("w", vm.dialBuffer.value)
        vm.onKeyPress(S40Key.STAR)
        assertEquals("*", vm.dialBuffer.value)
        vm.onKeyPress(S40Key.STAR)
        assertEquals("+", vm.dialBuffer.value)

        vm.onKeyPress(S40Key.NUM_9)
        vm.onKeyPress(S40Key.NUM_1)
        assertEquals("+91", vm.dialBuffer.value)

        // Clear back to empty/Standby then reopen Dialer
        vm.onKeyPress(S40Key.END_POWER)
        assertTrue(vm.currentScreen.value is S40Screen.Standby)
        assertEquals("", vm.dialBuffer.value)

        // 2. Inside Dialer, long-pressing '*' (touchscreen style: direct onKeyLongPress) appends '+'
        vm.navigateTo(S40Screen.Dialer)
        vm.onKeyLongPress(S40Key.STAR)
        vm.onKeyPress(S40Key.NUM_9)
        vm.onKeyPress(S40Key.NUM_1)
        assertEquals("+91", vm.dialBuffer.value)

        // 3. Long-pressing '0' (hardware keyboard style: press 0 then long-press 0) replaces trailing '0' with '+'
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        vm.navigateTo(S40Screen.Dialer)
        vm.onKeyPress(S40Key.NUM_0)
        assertEquals("0", vm.dialBuffer.value)
        vm.onKeyLongPress(S40Key.NUM_0)
        assertEquals("+", vm.dialBuffer.value)
        vm.onKeyPress(S40Key.NUM_9)
        vm.onKeyPress(S40Key.NUM_1)
        assertEquals("+91", vm.dialBuffer.value)
    }
}

