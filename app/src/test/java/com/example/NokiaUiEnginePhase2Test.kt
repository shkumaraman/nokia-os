package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.nativeos.NokiaNativeBridge
import com.example.nativeos.NokiaNativeBridge.UiActionType
import com.example.nativeos.NokiaNativeBridge.UiKey
import com.example.nativeos.NokiaNativeBridge.UiOverlayType
import com.example.model.ContextOption
import com.example.model.S40Dialog
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NokiaUiEnginePhase2Test {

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
    fun contextMenuOverlayNavigationSelectAndDismiss() {
        val vm = S40ViewModel(app)
        vm.skipBoot()
        vm.navigateTo(S40Screen.ContactsList)

        var chosen = ""
        vm.setContextMenu(
            listOf(
                ContextOption("call", "Call") { chosen = "call" },
                ContextOption("sms", "Send message") { chosen = "sms" },
                ContextOption("edit", "Edit") { chosen = "edit" }
            )
        )
        assertEquals(UiOverlayType.CONTEXT_MENU, NokiaNativeBridge.uiActiveOverlay())
        assertEquals(3, NokiaNativeBridge.uiContextMenuCount())
        assertEquals(0, NokiaNativeBridge.uiContextMenuIndex())
        assertTrue(vm.osUiStatusSummary().contains("ov=menu[0/3]"))
        assertEquals("Select", NokiaNativeBridge.uiCurrentSoftkeys().left)

        // Wrap UP from 0 -> 2
        vm.onKeyPress(S40Key.DPAD_UP)
        assertEquals(2, vm.contextMenuIdx.value)
        assertEquals(2, NokiaNativeBridge.uiContextMenuIndex())

        // Wrap DOWN from 2 -> 0, then DOWN -> 1 ("Send message")
        vm.onKeyPress(S40Key.DPAD_DOWN)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(1, vm.contextMenuIdx.value)

        // Select executes option 1 and closes overlay
        vm.onKeyPress(S40Key.SELECT)
        assertEquals("sms", chosen)
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())
        assertTrue(vm.contextMenu.value.isEmpty())

        // Open again and dismiss via Soft Right / navigateBack
        vm.setContextMenu(listOf(ContextOption("view", "View") {}))
        assertEquals(UiOverlayType.CONTEXT_MENU, NokiaNativeBridge.uiActiveOverlay())
        vm.navigateBack()
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())
        assertTrue(vm.contextMenu.value.isEmpty())
    }

    @Test
    fun dialogOverlayStandardAndConfirmOnRightSemantics() {
        val vm = S40ViewModel(app)
        vm.skipBoot()

        var confirmed = false
        var dismissed = false
        vm.showDialog(
            S40Dialog(
                title = "Delete?",
                message = "Delete selected item?",
                isConfirm = true,
                confirmOnRight = false,
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        )
        assertEquals(UiOverlayType.DIALOG, NokiaNativeBridge.uiActiveOverlay())
        assertTrue(vm.osUiStatusSummary().contains("ov=dlg"))
        assertEquals("Yes", NokiaNativeBridge.uiCurrentSoftkeys().left)
        assertEquals("Cancel", NokiaNativeBridge.uiCurrentSoftkeys().right)

        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertTrue(confirmed)
        assertFalse(dismissed)
        assertNull(vm.dialog.value)
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())

        // Reversed Nokia dialog (confirmOnRight = true): SoftLeft cancels, SoftRight confirms
        confirmed = false
        dismissed = false
        vm.showDialog(
            S40Dialog(
                title = "Format?",
                message = "Erase all?",
                isConfirm = true,
                confirmOnRight = true,
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        )
        assertEquals("Cancel", NokiaNativeBridge.uiCurrentSoftkeys().left)
        assertEquals("OK", NokiaNativeBridge.uiCurrentSoftkeys().right)

        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertFalse(confirmed)
        assertTrue(dismissed)
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())

        confirmed = false
        dismissed = false
        vm.showDialog(
            S40Dialog(
                title = "Format?",
                message = "Erase all?",
                isConfirm = true,
                confirmOnRight = true,
                onConfirm = { confirmed = true },
                onDismiss = { dismissed = true }
            )
        )
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertTrue(confirmed)
        assertFalse(dismissed)
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())
    }

    @Test
    fun phase2RouteTablesAndActionsMatchAppScreens() {
        // MessagingHome: 15 canonical routes
        assertEquals("message_compose_sms", NokiaNativeBridge.uiMessagingHomeRouteForIndex(0))
        assertEquals("message_folder_inbox", NokiaNativeBridge.uiMessagingHomeRouteForIndex(1))
        assertEquals("mail_home", NokiaNativeBridge.uiMessagingHomeRouteForIndex(8))
        assertEquals("message_settings", NokiaNativeBridge.uiMessagingHomeRouteForIndex(14))
        assertEquals("message_settings", NokiaNativeBridge.uiMessagingHomeRouteForIndex(99))

        NokiaNativeBridge.uiPushScreen("messaging_home", title = "Messaging", itemCount = 15, initialIndex = 1)
        val msgAction = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 15)
        assertEquals(UiActionType.NAVIGATE_MESSAGING_ITEM, msgAction.type)
        assertEquals("message_folder_inbox", msgAction.targetRoute)
        assertEquals("Options", NokiaNativeBridge.uiCurrentSoftkeys().left)

        // CallRegisterHome: 7 canonical routes
        assertEquals("call_log_missed", NokiaNativeBridge.uiCallRegisterHomeRouteForIndex(0))
        assertEquals("call_timers", NokiaNativeBridge.uiCallRegisterHomeRouteForIndex(3))
        assertEquals("positioning_log", NokiaNativeBridge.uiCallRegisterHomeRouteForIndex(6))
        assertEquals("positioning_log", NokiaNativeBridge.uiCallRegisterHomeRouteForIndex(40))

        NokiaNativeBridge.uiPushScreen("call_register_home", title = "Call register", itemCount = 7, initialIndex = 3)
        val regAction = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 7)
        assertEquals(UiActionType.NAVIGATE_CALL_REGISTER_ITEM, regAction.type)
        assertEquals("call_timers", regAction.targetRoute)

        // Profiles: 5 canonical IDs
        assertEquals("general", NokiaNativeBridge.uiProfileIdForIndex(0))
        assertEquals("silent", NokiaNativeBridge.uiProfileIdForIndex(1))
        assertEquals("meeting", NokiaNativeBridge.uiProfileIdForIndex(2))
        assertEquals("outdoor", NokiaNativeBridge.uiProfileIdForIndex(3))
        assertEquals("pager", NokiaNativeBridge.uiProfileIdForIndex(4))

        NokiaNativeBridge.uiPushScreen("profiles_list", title = "Profiles", itemCount = 5, initialIndex = 1)
        val profAction = NokiaNativeBridge.uiHandleKey(UiKey.SELECT, 5)
        assertEquals(UiActionType.ACTIVATE_PROFILE, profAction.type)
        assertEquals("silent", profAction.targetRoute)
        assertEquals("Activate", NokiaNativeBridge.uiCurrentSoftkeys().center)

        // END_POWER with context menu open jumps straight to standby & clears overlay
        NokiaNativeBridge.uiOpenContextMenu(3, 1)
        val endRes = NokiaNativeBridge.uiHandleKey(UiKey.END_POWER)
        assertEquals(UiActionType.GO_STANDBY, endRes.type)
        assertEquals("standby", NokiaNativeBridge.uiCurrentRoute())
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())
    }

    @Test
    fun phase2ScreenRoutesSyncFromViewModel() {
        val vm = S40ViewModel(app)
        vm.skipBoot()

        vm.navigateTo(S40Screen.ContactsList)
        vm.navigateTo(S40Screen.ContactDetail(42L))
        vm.navigateTo(S40Screen.MessageCompose("SMS"))
        vm.navigateTo(S40Screen.CallLogList("MISSED"))
        vm.navigateTo(S40Screen.ProfileEdit("silent"))

        assertEquals(
            listOf("standby", "contacts_list", "contact_detail", "message_compose", "call_log_list", "profile_edit"),
            NokiaNativeBridge.uiBackstackRoutes()
        )
        assertEquals("Change", NokiaNativeBridge.uiCurrentSoftkeys().center)
    }

    @Test
    fun contextMenuClearedOnReplaceTopAndReplaceCurrent() {
        val vm = S40ViewModel(app)
        vm.skipBoot()
        vm.navigateTo(S40Screen.ContactsList)

        vm.setContextMenu(listOf(ContextOption("edit", "Edit") {}))
        assertEquals(UiOverlayType.CONTEXT_MENU, NokiaNativeBridge.uiActiveOverlay())
        vm.replaceTopScreen(S40Screen.CallRegisterHome)
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())
        assertTrue(vm.contextMenu.value.isEmpty())
        assertEquals(0, vm.contextMenuIdx.value)

        vm.setContextMenu(listOf(ContextOption("clear", "Clear") {}))
        assertEquals(UiOverlayType.CONTEXT_MENU, NokiaNativeBridge.uiActiveOverlay())
        vm.replaceCurrentScreen(S40Screen.ProfilesList)
        assertEquals(UiOverlayType.NONE, NokiaNativeBridge.uiActiveOverlay())
        assertTrue(vm.contextMenu.value.isEmpty())
        assertEquals(0, vm.contextMenuIdx.value)
    }
}
