package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.nativeos.NokiaNativeBridge
import com.example.nativeos.NokiaNativeBridge.UiActionType
import com.example.nativeos.NokiaNativeBridge.UiKey
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NokiaUiEnginePhase1Test {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        NokiaNativeBridge.uiSetMainMenuGridMode(true)
        NokiaNativeBridge.uiResetToStandby()
    }

    @After
    fun tearDown() {
        NokiaNativeBridge.uiSetMainMenuGridMode(true)
        NokiaNativeBridge.uiResetToStandby()
    }

    @Test
    fun standbyToMainMenuToSettingsBackstackAndSelectionHistory() {
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
        assertEquals("Menu", NokiaNativeBridge.uiCurrentSoftkeys().center)

        val openMenu = NokiaNativeBridge.uiHandleKey(UiKey.SELECT)
        assertEquals(UiActionType.OPEN_MAIN_MENU, openMenu.type)
        assertEquals("main_menu", openMenu.targetRoute)

        // Real Main Menu has 15 items (16 with SIM services); Settings is at index 14 (row 4, col 2)
        NokiaNativeBridge.uiPushScreen("main_menu", title = "Menu", itemCount = 15, initialIndex = 0)
        assertEquals("main_menu", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(2, NokiaNativeBridge.uiBackstackDepth())

        // UP from 0 wraps to index 12 (Camera), then RIGHT x2 -> 14 (Settings)
        assertEquals(12, NokiaNativeBridge.uiHandleKey(UiKey.UP, 15).selectedIndex)
        assertEquals(13, NokiaNativeBridge.uiHandleKey(UiKey.RIGHT, 15).selectedIndex)
        assertEquals(14, NokiaNativeBridge.uiHandleKey(UiKey.RIGHT, 15).selectedIndex)

        val openSettings = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 15)
        assertEquals(UiActionType.ACTIVATE, openSettings.type)
        assertEquals("settings_home", openSettings.targetRoute)

        NokiaNativeBridge.uiPushScreen("settings_home", title = "Settings", itemCount = 20, initialIndex = 0)
        NokiaNativeBridge.uiSetSelectedIndex(14) // emergency_alerts_settings
        val openEmergency = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 20)
        assertEquals(UiActionType.NAVIGATE_SETTINGS_ITEM, openEmergency.type)
        assertEquals("emergency_alerts_settings", openEmergency.targetRoute)

        NokiaNativeBridge.uiPushScreen("emergency_alerts_settings", title = "Emergency alerts")
        assertEquals(4, NokiaNativeBridge.uiBackstackDepth())
        assertEquals("Toggle", NokiaNativeBridge.uiCurrentSoftkeys().center)

        // Pop back preserves SettingsHome index 14
        val popToSettings = NokiaNativeBridge.uiHandleKey(UiKey.SOFT_RIGHT)
        assertEquals(UiActionType.POP_BACK, popToSettings.type)
        assertEquals("settings_home", popToSettings.targetRoute)
        assertEquals(14, NokiaNativeBridge.uiCurrentSelectedIndex())

        // END_POWER jumps straight back to Standby from deep stack
        val endRes = NokiaNativeBridge.uiHandleKey(UiKey.END_POWER)
        assertEquals(UiActionType.GO_STANDBY, endRes.type)
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
        assertFalse(NokiaNativeBridge.uiPopBack())
    }

    @Test
    fun grid3WrapAndPartialLastRowMath() {
        // 15-item full 3x5 grid
        assertEquals(14, NokiaNativeBridge.uiMoveGrid3(0, 15, UiKey.LEFT))
        assertEquals(0, NokiaNativeBridge.uiMoveGrid3(14, 15, UiKey.RIGHT))
        assertEquals(12, NokiaNativeBridge.uiMoveGrid3(0, 15, UiKey.UP))
        assertEquals(14, NokiaNativeBridge.uiMoveGrid3(2, 15, UiKey.UP))
        assertEquals(2, NokiaNativeBridge.uiMoveGrid3(14, 15, UiKey.DOWN))
        assertEquals(4, NokiaNativeBridge.uiMoveGrid3(1, 15, UiKey.DOWN))

        // 16-item partial last row (when SIM services visible): row5=[15]
        assertEquals(15, NokiaNativeBridge.uiMoveGrid3(0, 16, UiKey.UP))
        assertEquals(13, NokiaNativeBridge.uiMoveGrid3(1, 16, UiKey.UP))
        assertEquals(15, NokiaNativeBridge.uiMoveGrid3(14, 16, UiKey.DOWN))
        assertEquals(0, NokiaNativeBridge.uiMoveGrid3(15, 16, UiKey.DOWN))
        assertEquals(0, NokiaNativeBridge.uiMoveGrid3(0, 0, UiKey.DOWN))
    }

    @Test
    fun canonicalMainMenuAndSettingsRouteTablesAndListMode() {
        assertEquals("messaging_home", NokiaNativeBridge.uiMainMenuRouteForIndex(0))
        assertEquals("mail_home", NokiaNativeBridge.uiMainMenuRouteForIndex(1))
        assertEquals("call_register_home", NokiaNativeBridge.uiMainMenuRouteForIndex(3))
        assertEquals("settings_home", NokiaNativeBridge.uiMainMenuRouteForIndex(14))
        assertEquals("music_player", NokiaNativeBridge.uiMainMenuRouteForIndex(15))
        assertEquals("fm_radio", NokiaNativeBridge.uiMainMenuRouteForIndex(16))
        assertEquals("voice_recorder", NokiaNativeBridge.uiMainMenuRouteForIndex(17))
        assertEquals("notes_list", NokiaNativeBridge.uiMainMenuRouteForIndex(18))
        assertEquals("sim_services", NokiaNativeBridge.uiMainMenuRouteForIndex(19))
        assertEquals("sim_services", NokiaNativeBridge.uiMainMenuRouteForIndex(99))
        assertEquals("messaging_home", NokiaNativeBridge.uiMainMenuRouteForIndex(-5))

        assertEquals("profiles_list", NokiaNativeBridge.uiSettingsHomeRouteForIndex(0))
        assertEquals("emergency_alerts_settings", NokiaNativeBridge.uiSettingsHomeRouteForIndex(14))
        assertEquals("restore_factory", NokiaNativeBridge.uiSettingsHomeRouteForIndex(19))
        assertEquals("restore_factory", NokiaNativeBridge.uiSettingsHomeRouteForIndex(50))

        // Main menu list mode moves sequentially by 1 instead of 3 (default 15 visible items)
        NokiaNativeBridge.uiPushScreen("main_menu", title = "Menu", itemCount = 15, initialIndex = 0)
        NokiaNativeBridge.uiSetMainMenuGridMode(false)
        assertEquals(1, NokiaNativeBridge.uiHandleKey(UiKey.DOWN, 15).selectedIndex)
        assertEquals(0, NokiaNativeBridge.uiHandleKey(UiKey.UP, 15).selectedIndex)
        assertEquals(14, NokiaNativeBridge.uiHandleKey(UiKey.UP, 15).selectedIndex)
    }

    @Test
    fun viewModelNavigationDpadAndReplaceTopStayInSync() {
        // Seed stale native backstack before constructing ViewModel -> init must reset to standby
        NokiaNativeBridge.uiPushScreen("main_menu", title = "Menu")
        NokiaNativeBridge.uiPushScreen("settings_home", title = "Settings")
        assertEquals(3, NokiaNativeBridge.uiBackstackDepth())

        val vm = S40ViewModel(app)
        vm.skipBoot()
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())

        // replaceTopScreen at depth=1 must keep depth=1 (no duplicate root!)
        vm.replaceTopScreen(S40Screen.Standby)
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())

        vm.navigateTo(S40Screen.MainMenu)
        vm.setSelectedIndex(0)
        // Simulate hardware D-pad right & down inside MainMenu grid
        vm.onKeyPress(S40Key.DPAD_RIGHT)
        assertEquals(1, vm.selectedIndex.value)
        assertEquals(1, NokiaNativeBridge.uiCurrentSelectedIndex())
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(4, vm.selectedIndex.value)
        assertEquals(4, NokiaNativeBridge.uiCurrentSelectedIndex())

        vm.navigateTo(S40Screen.SettingsHome)
        vm.setSelectedIndex(9)
        vm.navigateTo(S40Screen.PhoneSettings)
        vm.navigateTo(S40Screen.LanguagePicker)
        assertEquals(
            listOf("standby", "main_menu", "settings_home", "phone_settings", "language_picker"),
            NokiaNativeBridge.uiBackstackRoutes()
        )
        assertTrue(vm.osUiStatusSummary().contains("language_picker"))

        vm.replaceTopScreen(S40Screen.ThemePicker)
        assertEquals("theme_picker", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(5, NokiaNativeBridge.uiBackstackDepth())

        vm.navigateBack()
        assertEquals("phone_settings", NokiaNativeBridge.uiCurrentRoute())
        vm.navigateBack()
        assertEquals("settings_home", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(9, NokiaNativeBridge.uiCurrentSelectedIndex())

        vm.goHomeStandby()
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(1, NokiaNativeBridge.uiBackstackDepth())
    }
}
