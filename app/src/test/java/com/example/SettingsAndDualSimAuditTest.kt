package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40Screen
import com.example.model.S40ThemePreset
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.S40DualSimPickerOverlay
import com.example.ui.screens.SettingsHomeScreen
import com.example.viewmodel.S40ViewModel
import com.example.viewmodel.SimPickerOption
import com.example.viewmodel.SimPickerState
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
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsAndDualSimAuditTest {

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
    }

    @After
    fun tearDown() {
        S40SystemActions.testSimOverride = null
        kotlinx.coroutines.runBlocking<Unit> {
            val dao = com.example.data.S40Database.getInstance(app).dao()
            dao.upsertSetting(com.example.data.SettingsEntity("sim1_name", "SIM 1"))
            dao.upsertSetting(com.example.data.SettingsEntity("sim2_name", "SIM 2"))
            dao.upsertSetting(com.example.data.SettingsEntity("dual_sim_mode", "Dual SIM"))
            dao.upsertSetting(com.example.data.SettingsEntity("default_call_sim", "Ask always"))
            dao.upsertSetting(com.example.data.SettingsEntity("default_sms_sim", "Ask always"))
        }
    }

    private fun awaitCondition(timeoutMs: Long = 3500L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate() && System.currentTimeMillis() < deadline) {
            Thread.sleep(25L)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun nativeSettingsBridgeHandlesLanguages12h24hApnAndDualSimRules() {
        assertEquals("hi", NokiaNativeBridge.settingsNormalizeLanguageCode("HI"))
        assertEquals("en", NokiaNativeBridge.settingsNormalizeLanguageCode("unknown"))
        assertEquals("हिन्दी", NokiaNativeBridge.settingsLanguageLabel("hi"))
        assertEquals("Español", NokiaNativeBridge.settingsLanguageLabel("es"))

        assertEquals("00:05", NokiaNativeBridge.settingsFormatTimeHm(0, 5, true))
        assertEquals("12:05 AM", NokiaNativeBridge.settingsFormatTimeHm(0, 5, false))
        assertEquals("12:00 PM", NokiaNativeBridge.settingsFormatTimeHm(12, 0, false))
        assertEquals("1:07 PM", NokiaNativeBridge.settingsFormatTimeHm(13, 7, false))

        assertTrue(NokiaNativeBridge.settingsIsValidApn("internet"))
        assertTrue(NokiaNativeBridge.settingsIsValidApn("airtelgprs.com"))
        assertFalse(NokiaNativeBridge.settingsIsValidApn(""))
        assertFalse(NokiaNativeBridge.settingsIsValidApn(".bad"))
        assertFalse(NokiaNativeBridge.settingsIsValidApn("bad apn"))
        assertTrue(NokiaNativeBridge.settingsIsValidProxyPort(8080))
        assertFalse(NokiaNativeBridge.settingsIsValidProxyPort(70000))

        assertEquals(
            NokiaNativeBridge.SimSlotResolution.ASK,
            NokiaNativeBridge.settingsResolveSimSlot(
                NokiaNativeBridge.SimActionKind.CALL,
                "Dual SIM",
                "Ask always",
                sim1Ready = true,
                sim2Ready = true
            )
        )
        assertEquals(
            NokiaNativeBridge.SimSlotResolution.SIM_2,
            NokiaNativeBridge.settingsResolveSimSlot(
                NokiaNativeBridge.SimActionKind.SMS,
                "Dual SIM",
                "SIM 2",
                sim1Ready = true,
                sim2Ready = true
            )
        )
        assertEquals(
            NokiaNativeBridge.SimSlotResolution.SIM_1,
            NokiaNativeBridge.settingsResolveSimSlot(
                NokiaNativeBridge.SimActionKind.CALL,
                "SIM 1 only",
                "SIM 2",
                sim1Ready = true,
                sim2Ready = true
            )
        )
        assertEquals(
            NokiaNativeBridge.SimSlotResolution.NONE,
            NokiaNativeBridge.settingsResolveSimSlot(
                NokiaNativeBridge.SimActionKind.SMS,
                "SIM 2 only",
                "Ask always",
                sim1Ready = true,
                sim2Ready = false
            )
        )
    }

    @Test
    fun settingsFormatDateTimeHonors12HourAnd24HourPreference() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("GMT+05:30")).apply {
            set(2026, Calendar.DECEMBER, 30, 14, 7, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val st24 = S40Settings(time24h = true, timeZone = "GMT+05:30", dateFormat = "dd.MM.yyyy")
        val st12 = S40Settings(time24h = false, timeZone = "GMT+05:30", dateFormat = "dd.MM.yyyy")

        assertTrue(st24.formatDateTime(cal.timeInMillis, includeYear = false).contains("14:07"))
        assertTrue(st12.formatDateTime(cal.timeInMillis, includeYear = false).contains("2:07 PM"))
        assertTrue(st24.formatShortDateTime(cal.timeInMillis, withYear = true).contains("30.12.2026 14:07"))
        assertTrue(st12.formatShortDateTime(cal.timeInMillis, withYear = true).contains("30.12.2026 2:07 PM"))
    }

    @Test
    fun dualSimCallAskAlwaysOpensStackedPickerAndDpadSelectDialsChosenSim() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        vm.setSetting("sim1_name", "Personal")
        vm.setSetting("sim2_name", "Work")
        vm.setSetting("dual_sim_mode", "Dual SIM")
        vm.setSetting("default_call_sim", "Ask always")
        awaitCondition { vm.settings.value.sim2Name == "Work" && vm.settings.value.defaultCallSim == "Ask always" }

        // Dialing shows stacked Dual SIM picker (Personal on top, Work below)
        vm.placeCall("9876543210", "Aman")
        val picker = vm.simPickerPrompt.value
        assertNotNull(picker)
        assertEquals(2, picker?.options?.size)
        assertEquals("Personal", picker?.options?.get(0)?.label)
        assertEquals("Work", picker?.options?.get(1)?.label)
        assertNull(vm.inCall.value)

        // Down -> Select picks SIM 2 ("Work") and places call
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(1, vm.simPickerPrompt.value?.selectedIndex)
        vm.onKeyPress(S40Key.SELECT)

        assertNull(vm.simPickerPrompt.value)
        assertEquals("Work", vm.inCall.value?.simSlot)
        vm.endCall()
        awaitCondition { vm.inCall.value == null }

        // Setting defaultCallSim = SIM 1 bypasses picker
        vm.setSetting("default_call_sim", "SIM 1")
        awaitCondition { vm.settings.value.defaultCallSim == "SIM 1" }
        vm.placeCall("9876543210", "Aman")
        assertNull(vm.simPickerPrompt.value)
        assertEquals("Personal", vm.inCall.value?.simSlot)
        vm.endCall()
    }

    @Test
    fun dualSimSmsAskAlwaysOpensPickerAndSendsWithSelectedSim() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        vm.setSetting("sim1_name", "SIM 1")
        vm.setSetting("sim2_name", "SIM 2")
        vm.setSetting("dual_sim_mode", "Dual SIM")
        vm.setSetting("default_sms_sim", "Ask always")
        awaitCondition { vm.settings.value.defaultSmsSim == "Ask always" }

        vm.setTextBuffer("Namaste from Nokia")
        vm.sendMessageToRecipient("SMS", "9876500001", popTwice = false)
        assertNotNull(vm.simPickerPrompt.value)

        // Press key 2 to pick SIM 2 ("Jio 4G") directly and send
        vm.onKeyPress(S40Key.NUM_2)
        awaitCondition {
            vm.messages.value.any { it.body == "Namaste from Nokia" && it.simSlot == "Jio 4G" }
        }
        assertNull(vm.simPickerPrompt.value)
    }

    @Test
    fun settingsHomeAndDualSimOverlayRenderExpectedItems() {
        composeRule.setContent {
            val st = S40Settings(
                language = S40Language.HI,
                time24h = false,
                dualSimMode = "Dual SIM",
                configApn = "jionet"
            )
            Box(modifier = Modifier.height(960.dp)) {
                SettingsHomeScreen(
                    settings = st,
                    selectedIndex = 8,
                    onSelect = {},
                    onNavigate = {},
                    onRestoreFactory = {}
                )
            }
        }
        composeRule.onNodeWithText("12-hour").assertIsDisplayed()
        composeRule.onNodeWithText("Dual SIM").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("हिन्दी"))
        composeRule.onNodeWithText("हिन्दी").assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("jionet"))
        composeRule.onNodeWithText("jionet").assertIsDisplayed()
    }

    @Test
    fun dualSimStackedOverlayShowsBothSims() {
        composeRule.setContent {
            S40DualSimPickerOverlay(
                picker = SimPickerState(
                    title = "Select SIM to call",
                    subtitle = "9876543210",
                    options = listOf(
                        SimPickerOption(1, "Airtel", "Slot 1"),
                        SimPickerOption(2, "Jio 4G", "Slot 2")
                    ),
                    selectedIndex = 0,
                    onConfirm = {}
                ),
                theme = S40ThemePreset.NOKIA_BLUE,
                onSelect = {},
                onDismiss = {}
            )
        }
        composeRule.onNodeWithTag("dual_sim_picker").assertIsDisplayed()
        composeRule.onNodeWithTag("dual_sim_option_1").assertIsDisplayed()
        composeRule.onNodeWithTag("dual_sim_option_2").assertIsDisplayed()
        composeRule.onNodeWithText("Airtel").assertIsDisplayed()
        composeRule.onNodeWithText("Jio 4G").assertIsDisplayed()
    }

    @Test
    fun navigateBackDismissesDualSimPickerAndHandlesMalformedDateFormatSafely() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        vm.setSetting("dual_sim_mode", "Dual SIM")
        vm.setSetting("default_call_sim", "Ask always")
        awaitCondition { vm.settings.value.dualSimMode == "Dual SIM" && vm.settings.value.defaultCallSim == "Ask always" }

        vm.placeCall("9876543210", "Aman")
        assertNotNull(vm.simPickerPrompt.value)
        vm.navigateBack()
        assertNull(vm.simPickerPrompt.value)
        assertNull(vm.inCall.value)

        // Malformed custom dateFormat falls back safely instead of throwing IllegalArgumentException
        val malformed = S40Settings(time24h = false, dateFormat = "invalid'pattern")
        assertTrue(malformed.formatShortDateTime(1767103620000L, withYear = true).isNotBlank())
    }
}
