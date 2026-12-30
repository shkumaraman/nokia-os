package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BootCrashManager
import com.example.engine.DeviceUsbState
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.model.S40Key
import com.example.ui.S40UsbPromptOverlay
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
class UsbTransferPromptTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        S40SystemActions.testUsbOverride = DeviceUsbState(isConnected = false)
    }

    @After
    fun tearDown() {
        S40SystemActions.testUsbOverride = null
    }

    @Test
    fun usbDataCablePlugTriggersBottomSheetAndSoftkeysChooseMode() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        assertFalse(vm.usbPromptVisible.value)

        // Plug in PC data cable -> prompt sheet opens automatically
        S40SystemActions.testUsbOverride = DeviceUsbState(
            isConnected = true,
            isDataCableConnected = true,
            isChargingViaUsb = true
        )
        vm.refreshUsbState()
        assertTrue(vm.usbPromptVisible.value)
        assertTrue(vm.usbState.value.isDataCableConnected)

        // Left softkey chooses File storage
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertFalse(vm.usbPromptVisible.value)
        assertEquals("File storage", vm.usbSessionMode.value)

        // Unplug resets session mode and connected state
        S40SystemActions.testUsbOverride = DeviceUsbState(isConnected = false)
        vm.refreshUsbState()
        assertFalse(vm.usbState.value.isConnected)
        assertEquals("", vm.usbSessionMode.value)

        // Plug in again and choose Charge only via Right softkey
        S40SystemActions.testUsbOverride = DeviceUsbState(
            isConnected = true,
            isChargingViaUsb = true
        )
        vm.refreshUsbState()
        assertTrue(vm.usbPromptVisible.value)

        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertFalse(vm.usbPromptVisible.value)
        assertEquals("Charging only", vm.usbSessionMode.value)
    }

    @Test
    fun usbBottomSheetRendersExpectedLabels() {
        val settings = S40Settings()
        composeRule.setContent {
            S40UsbPromptOverlay(
                usbState = DeviceUsbState(
                    isConnected = true,
                    isDataCableConnected = true,
                    isChargingViaUsb = true
                ),
                theme = settings.theme,
                onSelectFileStorage = {},
                onSelectChargeOnly = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("usb_prompt_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("usb_bottom_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("USB cable connected").assertIsDisplayed()
        composeRule.onNodeWithText("Computer detected • Choose USB mode").assertIsDisplayed()
        composeRule.onNodeWithTag("usb_choice_file_storage").assertIsDisplayed()
        composeRule.onNodeWithText("File storage (Transfer)").assertIsDisplayed()
        composeRule.onNodeWithTag("usb_choice_charge_only").assertIsDisplayed()
        composeRule.onNodeWithText("Charge only").assertIsDisplayed()
    }
}
