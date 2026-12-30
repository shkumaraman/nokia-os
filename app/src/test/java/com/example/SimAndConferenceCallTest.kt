package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40SystemActions
import com.example.model.CallParticipant
import com.example.model.InCallState
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40Screen
import com.example.model.S40ThemePreset
import com.example.model.stringsFor
import com.example.ui.S40ActiveCallOverlay
import com.example.ui.screens.buildMainMenuItems
import com.example.viewmodel.S40ViewModel
import org.junit.After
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
class SimAndConferenceCallTest {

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
            Thread.sleep(25L)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun activeCallOverlayHasNoOnScreenRedCutButtonAndShowsConferenceParticipants() {
        val call = InCallState(
            number = "9876543210",
            contactName = "Conference (2)",
            isConnected = true,
            simSlot = "Nokia GSM",
            isConference = true,
            participants = listOf(
                CallParticipant(1, "9876543210", "Aman", isInConference = true, isConnected = true, durationSeconds = 35),
                CallParticipant(2, "9988776655", "Rohan", isInConference = true, isConnected = true, durationSeconds = 18)
            )
        )
        composeRule.setContent {
            S40ActiveCallOverlay(call = call, theme = S40ThemePreset.NOKIA_BLUE)
        }
        composeRule.onNodeWithTag("nokia_active_call_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Conference call (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Aman").assertIsDisplayed()
        composeRule.onNodeWithText("Rohan").assertIsDisplayed()
        composeRule.onNodeWithText("End call: Press red key").assertIsDisplayed()
        // Classic Nokia S40: zero on-screen red hang-up button
        composeRule.onNodeWithTag("call_end_button").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("End call").assertDoesNotExist()
    }

    @Test
    fun pinRetryCountdownTriggersPukLockAndPukUnlockRestoresSim() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Enable PIN lock via verification
        vm.togglePinRequestWithCheck()
        assertEquals("Enter PIN code", vm.dialog.value?.title)

        // Wrong PIN 3 times -> locks SIM with PUK
        repeat(3) {
            vm.setDialogInput("0000")
            vm.confirmDialog()
            shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
        }

        awaitCondition { vm.settings.value.simPukBlocked }
        assertEquals("Enter PUK code", vm.dialog.value?.title)
        assertFalse("SIM Services hidden while PUK locked", vm.shouldShowSimServices())

        // Calls blocked while PUK locked
        vm.dismissDialog()
        vm.placeCall("9876543210")
        assertNull(vm.inCall.value)
        assertEquals("Enter PUK code", vm.dialog.value?.title)

        // Enter valid PUK -> set new PIN 4321 -> verify 4321
        vm.setDialogInput("12345678")
        vm.confirmDialog()
        assertEquals("Enter new PIN", vm.dialog.value?.title)
        vm.setDialogInput("4321")
        vm.confirmDialog()
        assertEquals("Verify new PIN", vm.dialog.value?.title)
        vm.setDialogInput("4321")
        vm.confirmDialog()

        awaitCondition { !vm.settings.value.simPukBlocked && vm.settings.value.simPinCode == "4321" }
        assertEquals(3, vm.settings.value.simPinRetriesLeft)
        assertTrue(vm.shouldShowSimServices())
    }

    @Test
    fun gsmMmiCodesAndCallBarringDivertWorkInsideNokiaOs() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // *#06# shows device info dialog directly on hash
        vm.navigateTo(S40Screen.Dialer)
        listOf(S40Key.STAR, S40Key.HASH, S40Key.NUM_0, S40Key.NUM_6, S40Key.HASH).forEach {
            vm.onKeyPress(it)
        }
        assertEquals("Phone info", vm.dialog.value?.title)
        vm.dismissDialog()

        // **21*9998887776# activates call divert all
        vm.placeCall("**21*9998887776#")
        awaitCondition { vm.settings.value.divertAllCalls && vm.settings.value.divertNumber == "9998887776" }
        assertTrue(vm.settings.value.hasAnyCallDivert)
        assertEquals("Call divert", vm.dialog.value?.title)
        vm.dismissDialog()

        // ##002# cancels all diverts
        vm.placeCall("##002#")
        awaitCondition { !vm.settings.value.hasAnyCallDivert }
        vm.dismissDialog()

        // Call barring blocks outgoing calls
        vm.toggleCallBarringOption("barring_outgoing", "Outgoing calls")
        awaitCondition { vm.settings.value.callBarringOutgoing }
        vm.placeCall("9876543210")
        assertNull("Outgoing calls must be barred", vm.inCall.value)
        vm.cancelAllBarrings()
        awaitCondition { !vm.settings.value.hasAnyCallBarring }
    }

    @Test
    fun conferenceCallAddSwapMergeSplitAndRedKeyEndWork() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // First call
        vm.placeCall("9876543210", "Aman")
        shadowOf(Looper.getMainLooper()).idleFor(1500, TimeUnit.MILLISECONDS)
        assertEquals(true, vm.inCall.value?.isConnected)

        // Add 2nd participant -> puts Aman on hold
        vm.addCallParticipant("9988776655", "Rohan")
        shadowOf(Looper.getMainLooper()).idleFor(1500, TimeUnit.MILLISECONDS)
        val multi = vm.inCall.value
        assertNotNull(multi)
        assertEquals(2, multi?.participants?.size)
        assertEquals(true, multi?.participants?.first { it.contactName == "Aman" }?.isHeld)
        assertEquals(false, multi?.participants?.first { it.contactName == "Rohan" }?.isHeld)

        // Swap puts Rohan on hold & activates Aman
        vm.swapCalls()
        val swapped = vm.inCall.value
        assertEquals(false, swapped?.participants?.first { it.contactName == "Aman" }?.isHeld)
        assertEquals(true, swapped?.participants?.first { it.contactName == "Rohan" }?.isHeld)

        // Merge into live Conference call
        vm.mergeConferenceCall()
        val conf = vm.inCall.value
        assertEquals(true, conf?.isConference)
        assertEquals("Conference (2)", conf?.contactName)
        assertTrue(conf?.participants?.all { it.isInConference && !it.isHeld } == true)

        // Split participant 2 into Private call -> Conference held
        vm.splitConferenceParticipant(2)
        val split = vm.inCall.value
        assertEquals(true, split?.conferenceHeld)
        assertEquals("Rohan", split?.contactName)

        // SELECT during non-held/single-private or END_POWER ends call
        vm.onKeyPress(S40Key.END_POWER)
        awaitCondition {
            vm.inCall.value == null &&
                vm.callLogs.value.any { it.number == "9876543210" } &&
                vm.callLogs.value.any { it.number == "9988776655" }
        }
    }

    @Test
    fun simServicesMenuAppearsOnlyWithReadySimAndNavigatesToolkit() {
        val strings = stringsFor(S40Language.EN)
        assertFalse(buildMainMenuItems(strings, showSimServices = false).any { it.id == "sim_services" })
        assertTrue(buildMainMenuItems(strings, showSimServices = true).any { it.id == "sim_services" })

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        assertTrue(vm.shouldShowSimServices())
        vm.navigateTo(S40Screen.SimServices)
        val (_, rootItems) = vm.currentStkMenu()
        assertTrue(rootItems.size >= 4)

        // Open "Service numbers" submenu (index 1), then dial Customer care (198)
        vm.activateStkItem(1)
        val (subTitle, subItems) = vm.currentStkMenu()
        assertEquals("Service numbers", subTitle)
        assertEquals("Customer care", subItems.first().title)

        // Back pops nested STK submenu before leaving SimServices screen
        vm.navigateBack()
        assertTrue(vm.currentScreen.value is S40Screen.SimServices)
        assertEquals("SIM services", vm.currentStkMenu().first)

        // Re-open submenu and dial 198 -> starts Nokia OS active call
        vm.activateStkItem(1)
        vm.activateStkItem(0)
        assertEquals("198", vm.inCall.value?.number)
        vm.endCall()

        // Removing SIM hides SIM services from main menu
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM")
        vm.refreshSimState()
        assertFalse(vm.shouldShowSimServices())
    }
}
