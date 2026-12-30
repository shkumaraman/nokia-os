package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.model.InCallState
import com.example.model.S40Key
import com.example.model.S40ThemePreset
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.S40ActiveCallOverlay
import com.example.ui.S40EmergencyAlertOverlay
import com.example.ui.screens.EmergencyAlertsSettingsScreen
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
class DtmfAndEmergencyAlertAuditTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        S40SystemActions.testSimOverride = DeviceSimInfo(
            status = DeviceSimStatus.READY,
            operatorLabel = "Airtel",
            sim1Ready = true,
            sim2Ready = true,
            sim1Label = "Airtel",
            sim2Label = "Jio 4G"
        )
        NokiaNativeBridge.alertDismissActive()
        NokiaNativeBridge.alertClearHistory()
        NokiaNativeBridge.alertSyncConfig(
            extremeEnabled = true,
            severeEnabled = true,
            amberEnabled = true,
            testEnabled = false,
            soundEnabled = true,
            vibrateEnabled = true
        )
    }

    @After
    fun tearDown() {
        S40SystemActions.testSimOverride = null
        NokiaNativeBridge.alertDismissActive()
        NokiaNativeBridge.alertClearHistory()
    }

    private fun awaitCondition(timeoutMs: Long = 2500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(25, TimeUnit.MILLISECONDS)
            if (predicate()) return
            Thread.sleep(10)
        }
        assertTrue("Timed out waiting for condition", predicate())
    }

    @Test
    fun inCallDtmfBuffersDigitsBackspacesAndLongPressClears() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        vm.setSetting("dual_sim_mode", "Single SIM")
        awaitCondition { vm.settings.value.dualSimMode == "Single SIM" }

        vm.placeCall("1800123456", "Customer Care", explicitSim = "SIM 1")
        awaitCondition { vm.inCall.value != null }
        assertEquals("", vm.inCall.value?.dtmfBuffer)

        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_2)
        vm.onKeyPress(S40Key.STAR)
        vm.onKeyPress(S40Key.HASH)
        assertEquals("12*#", vm.inCall.value?.dtmfBuffer)

        // Right softkey removes 1 DTMF digit without toggling speaker
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("12*", vm.inCall.value?.dtmfBuffer)
        assertFalse(vm.inCall.value?.isSpeaker ?: true)

        // Hold Right softkey clears entire DTMF buffer
        vm.onKeyLongPress(S40Key.SOFT_RIGHT)
        assertEquals("", vm.inCall.value?.dtmfBuffer)

        // With empty buffer, Right softkey toggles speaker normally
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertTrue(vm.inCall.value?.isSpeaker ?: false)

        vm.endCall()
        awaitCondition { vm.inCall.value == null }
    }

    @Test
    fun activeCallOverlayShowsDtmfAndRestoresCallingViewWhenCleared() {
        val showDtmf = androidx.compose.runtime.mutableStateOf("14#")
        composeRule.setContent {
            Box(modifier = Modifier.height(320.dp)) {
                S40ActiveCallOverlay(
                    call = InCallState(
                        number = "198",
                        contactName = "Helpline",
                        isConnected = true,
                        durationSeconds = 12,
                        dtmfBuffer = showDtmf.value
                    ),
                    theme = S40ThemePreset.NOKIA_BLUE
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("in_call_dtmf_display").assertIsDisplayed()
        composeRule.onNodeWithText("14#").assertIsDisplayed()

        composeRule.runOnIdle { showDtmf.value = "" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("in_call_dtmf_display").assertDoesNotExist()
        composeRule.onNodeWithText("Helpline").assertIsDisplayed()
    }

    @Test
    fun emergencyAlertMandatoryLockedOnAndTestAlertGatedWithUtf8() {
        assertFalse(NokiaNativeBridge.alertCanDisableCategory(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY))
        assertFalse(NokiaNativeBridge.alertSetCategoryEnabled(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY, false))
        assertTrue(NokiaNativeBridge.alertIsCategoryEnabled(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY))
        assertFalse(NokiaNativeBridge.alertIsCategoryEnabled(NokiaNativeBridge.AlertCategory.TEST_ALERT))

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Attempting to toggle mandatory alert keeps it ON
        vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY)
        assertTrue(NokiaNativeBridge.alertIsCategoryEnabled(NokiaNativeBridge.AlertCategory.NATIONAL_MANDATORY))

        // Test alerts default OFF -> blocked until enabled
        vm.triggerTestEmergencyAlert()
        assertNull(vm.activeEmergencyAlert.value)

        // Toggle Test alerts ON -> immediately synced to OS and allows Hindi + emoji dispatch
        vm.toggleEmergencyAlertCategory(NokiaNativeBridge.AlertCategory.TEST_ALERT)
        assertTrue(NokiaNativeBridge.alertIsCategoryEnabled(NokiaNativeBridge.AlertCategory.TEST_ALERT))
        awaitCondition { vm.settings.value.emergencyTestAlerts }

        vm.triggerTestEmergencyAlert()
        val active = vm.activeEmergencyAlert.value
        assertNotNull(active)
        assertEquals(NokiaNativeBridge.AlertCategory.TEST_ALERT, active?.category)
        assertTrue(active?.title?.contains("⚠️") == true)
        assertTrue(active?.body?.contains("परीक्षण अलर्ट") == true)
        assertTrue(vm.emergencyAlertHistory.value.isNotEmpty())

        // Dismiss clears active overlay while retaining history
        vm.dismissEmergencyAlert()
        assertNull(vm.activeEmergencyAlert.value)
        assertTrue(vm.emergencyAlertHistory.value.isNotEmpty())
    }

    @Test
    fun emergencyAlertsSettingsScreenLocksMandatoryAndEnablesTestSwitch() {
        composeRule.setContent {
            Box(modifier = Modifier.height(640.dp)) {
                EmergencyAlertsSettingsScreen(
                    settings = S40Settings(emergencyTestAlerts = false),
                    historyCount = 2,
                    selectedIndex = 0,
                    onSelect = {},
                    onLockedMandatoryAttempt = {},
                    onToggleTestAlerts = {},
                    onToggleExtremeAlerts = {},
                    onToggleSevereAlerts = {},
                    onToggleAmberAlerts = {},
                    onToggleAlertSound = {},
                    onToggleAlertVibrate = {},
                    onTriggerTestAlert = {},
                    onPreviewNationalAlert = {},
                    onOpenHistory = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("emergency_mandatory_switch")
            .assertIsDisplayed()
            .assertIsOn()
            .assertIsNotEnabled()
        composeRule.onNodeWithTag("emergency_test_switch")
            .assertIsDisplayed()
            .assertIsOff()
            .assertIsEnabled()
    }

    @Test
    fun emergencyAlertOverlayShowsUtf8ContentAndDismisses() {
        var dismissed = false
        val record = NokiaNativeBridge.EmergencyAlertRecord(
            id = 1L,
            category = NokiaNativeBridge.AlertCategory.TEST_ALERT,
            categoryLabel = "Test alert",
            channelId = 4380,
            title = "Test emergency alert ⚠️",
            body = "परीक्षण अलर्ट • CH 4380",
            timestampMs = 1767103620000L
        )
        composeRule.setContent {
            Box(modifier = Modifier.height(480.dp)) {
                S40EmergencyAlertOverlay(
                    alert = record,
                    theme = S40ThemePreset.NOKIA_BLUE,
                    settings = S40Settings(),
                    onDismiss = { dismissed = true }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("emergency_alert_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Test emergency alert ⚠️").assertIsDisplayed()
        composeRule.onNodeWithText("परीक्षण अलर्ट • CH 4380").assertIsDisplayed()
        composeRule.onNodeWithTag("emergency_alert_ok_button").performClick()
        assertTrue(dismissed)
    }
}
