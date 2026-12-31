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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NokiaUiEnginePhase3Test {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        NokiaNativeBridge.uiResetToStandby()
    }

    @After
    fun tearDown() {
        NokiaNativeBridge.uiResetToStandby()
    }

    @Test
    fun phase3HubRouteTablesAndActionsMatchAppScreens() {
        // MediaHome: 6 canonical routes
        assertEquals("camera_app", NokiaNativeBridge.uiMediaHomeRouteForIndex(0))
        assertEquals("equalizer_settings", NokiaNativeBridge.uiMediaHomeRouteForIndex(3))
        assertEquals("voice_recorder", NokiaNativeBridge.uiMediaHomeRouteForIndex(5))
        assertEquals("voice_recorder", NokiaNativeBridge.uiMediaHomeRouteForIndex(99))

        NokiaNativeBridge.uiPushScreen("media_home", title = "Media", itemCount = 6, initialIndex = 2)
        val mediaRes = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 6)
        assertEquals(UiActionType.NAVIGATE_MEDIA_ITEM, mediaRes.type)
        assertEquals("music_player", mediaRes.targetRoute)
        assertEquals("Open", NokiaNativeBridge.uiCurrentSoftkeys().center)

        // OrganiserHome: 5 canonical routes (idx 4 = toggle_flashlight)
        assertEquals("to_do_list", NokiaNativeBridge.uiOrganiserHomeRouteForIndex(0))
        assertEquals("stopwatch", NokiaNativeBridge.uiOrganiserHomeRouteForIndex(3))
        assertEquals("toggle_flashlight", NokiaNativeBridge.uiOrganiserHomeRouteForIndex(4))
        assertEquals("toggle_flashlight", NokiaNativeBridge.uiOrganiserHomeRouteForIndex(12))

        NokiaNativeBridge.uiPushScreen("organiser_home", title = "Organiser", itemCount = 5, initialIndex = 4)
        val orgRes = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 5)
        assertEquals(UiActionType.NAVIGATE_ORGANISER_ITEM, orgRes.type)
        assertEquals("toggle_flashlight", orgRes.targetRoute)

        // WebHome: 8 canonical routes (idx 7 = clear_browsing_data)
        assertEquals("browser_address_bar", NokiaNativeBridge.uiWebHomeRouteForIndex(0))
        assertEquals("browser_history", NokiaNativeBridge.uiWebHomeRouteForIndex(3))
        assertEquals("clear_browsing_data", NokiaNativeBridge.uiWebHomeRouteForIndex(7))
        assertEquals("clear_browsing_data", NokiaNativeBridge.uiWebHomeRouteForIndex(50))

        NokiaNativeBridge.uiPushScreen("web_home", title = "Internet", itemCount = 8, initialIndex = 0)
        assertEquals(7, NokiaNativeBridge.uiHandleKey(UiKey.UP, 8).selectedIndex)
        val webRes = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 8)
        assertEquals(UiActionType.NAVIGATE_WEB_ITEM, webRes.type)
        assertEquals("clear_browsing_data", webRes.targetRoute)

        // GoToShortcuts: 12 canonical IDs
        assertEquals("create_sms", NokiaNativeBridge.uiShortcutIdForIndex(0))
        assertEquals("camera", NokiaNativeBridge.uiShortcutIdForIndex(4))
        assertEquals("flashlight", NokiaNativeBridge.uiShortcutIdForIndex(11))
        assertEquals("flashlight", NokiaNativeBridge.uiShortcutIdForIndex(99))

        NokiaNativeBridge.uiPushScreen("go_to_shortcuts", title = "Go to", itemCount = 12, initialIndex = 8)
        val scRes = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 12)
        assertEquals(UiActionType.ACTIVATE_SHORTCUT, scRes.type)
        assertEquals("bluetooth", scRes.targetRoute)
        assertEquals("Options", NokiaNativeBridge.uiCurrentSoftkeys().left)
    }

    @Test
    fun phase3ScreensSyncRoutesAndSoftkeysFromViewModel() {
        val vm = S40ViewModel(app)
        vm.skipBoot()

        vm.navigateTo(S40Screen.GalleryHome)
        vm.navigateTo(S40Screen.FileDetail(7L))
        assertEquals("Zoom+", NokiaNativeBridge.uiCurrentSoftkeys().center)

        vm.navigateTo(S40Screen.CameraApp)
        assertEquals("Capture", NokiaNativeBridge.uiCurrentSoftkeys().center)

        vm.navigateTo(S40Screen.NoteEdit(null))
        assertEquals("Save", NokiaNativeBridge.uiCurrentSoftkeys().center)

        vm.navigateTo(S40Screen.J2meRunner("snake"))
        assertEquals("Pause", NokiaNativeBridge.uiCurrentSoftkeys().right)

        vm.navigateTo(S40Screen.BrowserAddressBar("https://example.com"))
        assertEquals("Go", NokiaNativeBridge.uiCurrentSoftkeys().center)

        assertEquals(
            listOf(
                "standby",
                "gallery_home",
                "file_detail",
                "camera_app",
                "note_edit",
                "j2me_runner",
                "browser_address_bar"
            ),
            NokiaNativeBridge.uiBackstackRoutes()
        )
        assertTrue(vm.osUiStatusSummary().startsWith("browser_address_bar["))

        // Back pops cleanly to j2me_runner and restores its softkey
        vm.navigateBack()
        assertEquals("j2me_runner", NokiaNativeBridge.uiCurrentRoute())
        assertEquals("Action", NokiaNativeBridge.uiCurrentSoftkeys().center)
    }

    @Test
    fun phase3RemainingSettingsAndCallScreensMatchSoftkeys() {
        val vm = S40ViewModel(app)
        vm.skipBoot()

        vm.navigateTo(S40Screen.Dialer)
        assertEquals("dialer", NokiaNativeBridge.uiCurrentRoute())
        assertEquals("Call", NokiaNativeBridge.uiCurrentSoftkeys().center)
        assertEquals("Clear", NokiaNativeBridge.uiCurrentSoftkeys().right)

        vm.navigateTo(S40Screen.ActiveCall)
        assertEquals("Mute", NokiaNativeBridge.uiCurrentSoftkeys().center)
        assertEquals("Loudsp.", NokiaNativeBridge.uiCurrentSoftkeys().right)

        vm.navigateTo(S40Screen.WifiHotspot)
        assertEquals("wifi_hotspot", NokiaNativeBridge.uiCurrentRoute())
        assertEquals("Options", NokiaNativeBridge.uiCurrentSoftkeys().left)

        vm.navigateTo(S40Screen.PermissionHistory)
        assertEquals("permission_history", NokiaNativeBridge.uiCurrentRoute())
        assertEquals("Clear", NokiaNativeBridge.uiCurrentSoftkeys().left)

        vm.navigateTo(S40Screen.Calculator)
        assertEquals("=", NokiaNativeBridge.uiCurrentSoftkeys().center)
        assertEquals("Back", NokiaNativeBridge.uiCurrentSoftkeys().right)
        vm.onKeyPress(S40Key.NUM_5)
        assertEquals("Clear", NokiaNativeBridge.uiCurrentSoftkeys().right)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("Back", NokiaNativeBridge.uiCurrentSoftkeys().right)
    }
}
