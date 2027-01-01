package com.example

import com.example.engine.J2meRuntime
import com.example.model.S40Dialog
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.viewmodel.S40ViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class J2meKeyMappingTest {

    @Test
    fun midpKeyMapping_matchesStandardNokiaConstants() {
        assertEquals(J2meRuntime.KEY_UP, J2meRuntime.mapToMidpKeyCode(S40Key.DPAD_UP))
        assertEquals(J2meRuntime.KEY_DOWN, J2meRuntime.mapToMidpKeyCode(S40Key.DPAD_DOWN))
        assertEquals(J2meRuntime.KEY_LEFT, J2meRuntime.mapToMidpKeyCode(S40Key.DPAD_LEFT))
        assertEquals(J2meRuntime.KEY_RIGHT, J2meRuntime.mapToMidpKeyCode(S40Key.DPAD_RIGHT))
        assertEquals(J2meRuntime.KEY_FIRE, J2meRuntime.mapToMidpKeyCode(S40Key.SELECT))
        assertEquals(J2meRuntime.KEY_SOFT_LEFT, J2meRuntime.mapToMidpKeyCode(S40Key.SOFT_LEFT))
        assertEquals(J2meRuntime.KEY_SOFT_RIGHT, J2meRuntime.mapToMidpKeyCode(S40Key.SOFT_RIGHT))
        assertEquals(48, J2meRuntime.mapToMidpKeyCode(S40Key.NUM_0))
        assertEquals(57, J2meRuntime.mapToMidpKeyCode(S40Key.NUM_9))
        assertEquals(J2meRuntime.KEY_STAR, J2meRuntime.mapToMidpKeyCode(S40Key.STAR))
        assertEquals(J2meRuntime.KEY_POUND, J2meRuntime.mapToMidpKeyCode(S40Key.HASH))

        assertEquals(J2meRuntime.GAME_ACTION_UP, J2meRuntime.mapToMidpGameAction(S40Key.NUM_2))
        assertEquals(J2meRuntime.GAME_ACTION_LEFT, J2meRuntime.mapToMidpGameAction(S40Key.NUM_4))
        assertEquals(J2meRuntime.GAME_ACTION_FIRE, J2meRuntime.mapToMidpGameAction(S40Key.NUM_5))
        assertEquals(J2meRuntime.GAME_ACTION_RIGHT, J2meRuntime.mapToMidpGameAction(S40Key.NUM_6))
        assertEquals(J2meRuntime.GAME_ACTION_DOWN, J2meRuntime.mapToMidpGameAction(S40Key.NUM_8))
    }

    @Test
    fun jadParser_unfoldsContinuationLines() {
        val folded = "MIDlet-Name: Bounce\r\n  Classic\r\nMIDlet-Vendor: Nokia"
        val map = J2meRuntime.parseJadMetadata(folded)
        assertEquals("Bounce Classic", map["MIDlet-Name"])
        assertEquals("Nokia", map["MIDlet-Vendor"])
    }

    @Test
    fun bottomSheetPasswordDialog_supportsKeypadClearCancelAndConfirm() {
        val app = RuntimeEnvironment.getApplication()
        val vm = S40ViewModel(app)
        vm.skipBoot()
        var confirmedCode: String? = null
        var dismissed = false

        vm.showDialog(
            S40Dialog(
                title = "Security code",
                message = "Enter security code:",
                isInput = true,
                isPassword = true,
                isNumeric = true,
                inputLabel = "Code",
                inputInitial = "",
                onConfirmText = { confirmedCode = it },
                onDismiss = { dismissed = true }
            )
        )
        assertNotNull(vm.dialog.value)

        vm.onKeyPress(S40Key.NUM_1)
        vm.onKeyPress(S40Key.NUM_2)
        vm.onKeyPress(S40Key.NUM_3)
        assertEquals("123", vm.dialogInput.value)

        // Right softkey deletes one char when input is non-empty ("Clear")
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals("12", vm.dialogInput.value)
        assertNotNull(vm.dialog.value)

        // Confirm with Left softkey
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertEquals("12", confirmedCode)
        assertNull(vm.dialog.value)

        // Empty input + Right softkey cancels dialog
        vm.showDialog(
            S40Dialog(
                title = "Password",
                message = "Min. 8 chars:",
                isInput = true,
                isPassword = true,
                isNumeric = false,
                inputLabel = "Password",
                inputInitial = "",
                onDismiss = { dismissed = true }
            )
        )
        vm.onKeyPress(S40Key.NUM_2)
        // Non-numeric password accepts ABC multi-tap letter rather than raw digit '2'
        assertTrue(vm.dialogInput.value.equals("a", ignoreCase = true))
        vm.onKeyPress(S40Key.SOFT_RIGHT) // clears 'A'/'a'
        assertEquals("", vm.dialogInput.value)
        vm.onKeyPress(S40Key.SOFT_RIGHT) // cancels when empty
        assertTrue(dismissed)
        assertNull(vm.dialog.value)
    }

    @Test
    fun backButton_blocksNavigationUnderInstallingOverlay() {
        val app = RuntimeEnvironment.getApplication()
        val vm = S40ViewModel(app)
        vm.navigateTo(S40Screen.FileManagerHome())
        vm.installCustomJad("Test Game", "Nokia", "1.0", "MIDlet-Name: Test Game")
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertNotNull(vm.installOverlay.value)

        vm.navigateBack()
        // Should remain on FileManagerHome while installing overlay is active
        assertTrue(vm.currentScreen.value is S40Screen.FileManagerHome)

        vm.dismissInstallOverlay()
        assertNull(vm.installOverlay.value)
    }
}
