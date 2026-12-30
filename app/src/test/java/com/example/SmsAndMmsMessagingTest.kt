package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.ContactEntity
import com.example.data.MessageEntity
import com.example.engine.BootCrashManager
import com.example.engine.DeviceSimInfo
import com.example.engine.DeviceSimStatus
import com.example.engine.FileStorageEngine
import com.example.engine.InputEngine
import com.example.engine.S40Settings
import com.example.engine.S40SystemActions
import com.example.engine.SmsMmsUtils
import com.example.engine.TextInputMode
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.model.SymbolPickerState
import com.example.nativeos.NokiaNativeBridge
import com.example.ui.S40SymbolPickerOverlay
import com.example.ui.screens.MessageComposeScreen
import com.example.ui.screens.MessageReadScreen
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
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmsAndMmsMessagingTest {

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
    fun smsSegmentationHandlesGsm7BoundaryAndUnicodeCorrectly() {
        val empty = SmsMmsUtils.calculateSmsSegments("")
        assertEquals(1, empty.parts)
        assertEquals(160, empty.remainingInPart)
        assertFalse(empty.isUnicode)

        val exact160 = SmsMmsUtils.calculateSmsSegments("a".repeat(160))
        assertEquals(1, exact160.parts)
        assertEquals(0, exact160.remainingInPart)

        val part2 = SmsMmsUtils.calculateSmsSegments("a".repeat(161))
        assertEquals(2, part2.parts)
        assertEquals(145, part2.remainingInPart) // 153*2 - 161 = 145

        val unicode = SmsMmsUtils.calculateSmsSegments("नमस्ते")
        assertTrue(unicode.isUnicode)
        assertEquals(1, unicode.parts)
        assertEquals(64, unicode.remainingInPart)

        val reduced = SmsMmsUtils.applyCharacterSupport("Café — hello", "Reduced")
        assertEquals("Cafe - hello", reduced)
        assertTrue(SmsMmsUtils.isGsm7Text(reduced))
    }

    @Test
    fun smsRequiresReadySimAndNotFlightMode() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.MessageCompose("SMS", initialRecipient = "9876543210", initialBody = "Hello Nokia"))
        shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)

        // Block when NO_SIM
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.NO_SIM, "Insert SIM")
        vm.sendComposedMessage(S40Screen.MessageCompose("SMS"))
        assertEquals("No SIM card", vm.dialog.value?.title)
        assertTrue(vm.messages.value.none { it.folder == "SENT" && it.body == "Hello Nokia" })
        vm.dismissDialog()

        // Ready SIM + Flight mode -> blocked for SMS
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.READY, "Nokia GSM")
        vm.setSetting("flight_mode", "true")
        awaitCondition { vm.settings.value.flightMode }
        vm.sendComposedMessage(S40Screen.MessageCompose("SMS"))
        assertEquals("Turn off Flight mode to send SMS", vm.toast.value)
        assertTrue(vm.messages.value.none { it.folder == "SENT" && it.body == "Hello Nokia" })

        // Flight mode off -> SMS sent & delivery report toast shown
        vm.setSetting("flight_mode", "false")
        awaitCondition { !vm.settings.value.flightMode }
        vm.sendComposedMessage(S40Screen.MessageCompose("SMS"))
        awaitCondition { vm.messages.value.any { it.folder == "SENT" && it.body == "Hello Nokia" } }
        val sent = vm.messages.value.first { it.folder == "SENT" && it.body == "Hello Nokia" }
        assertEquals("SMS", sent.type)
        assertEquals("Delivered", sent.deliveryStatus)
    }

    @Test
    fun mmsAutoConvertsFromSmsQueuesInOutboxWhenPacketDataOffAndResendsSuccessfully() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        val photoFile = FileStorageEngine.saveCameraFrame(app, "MmsTest.jpg", "Normal", 160, 120)
        val photoKb = ((photoFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)

        // Start in SMS compose, attach photo -> auto converts to MMS!
        val smsScreen = S40Screen.MessageCompose("SMS", initialRecipient = "9911223344", initialBody = "")
        vm.navigateTo(smsScreen)
        assertTrue(vm.attachMediaToCompose(photoFile.absolutePath, photoFile.name, "image/jpeg", photoKb))
        vm.setComposeSubject("Trip photo")
        assertEquals("MMS", vm.effectiveComposeType("SMS"))

        // Reject attachments exceeding 300 KB
        assertFalse(vm.attachMediaToCompose(photoFile.absolutePath, "Huge.jpg", "image/jpeg", 350))
        assertEquals("Message too large", vm.dialog.value?.title)
        vm.dismissDialog()

        // Turn Packet Data OFF -> MMS queues in OUTBOX
        vm.setSetting("mobile_data_enabled", "false")
        awaitCondition { !vm.settings.value.mobileDataEnabled }

        vm.sendComposedMessage(smsScreen)
        awaitCondition { vm.messages.value.any { it.folder == "OUTBOX" && it.attachmentName == photoFile.name } }
        val queued = vm.messages.value.first { it.folder == "OUTBOX" && it.attachmentName == photoFile.name }
        assertEquals("MMS", queued.type)
        assertEquals("Trip photo", queued.subject)
        assertTrue(queued.deliveryStatus.contains("Packet data off"))

        // Enable Packet Data ON & Resend from Outbox -> moves to SENT and bumps packet data counter
        val kbBefore = vm.settings.value.packetDataKb
        vm.setSetting("mobile_data_enabled", "true")
        awaitCondition { vm.settings.value.mobileDataEnabled }

        vm.resendOutboxMessage(queued)
        awaitCondition { vm.messages.value.any { it.id == queued.id && it.folder == "SENT" } }
        awaitCondition { vm.settings.value.packetDataKb > kbBefore }
    }

    @Test
    fun draftsEditAndSendReplacesDraftAndSaveMediaCopiesToGallery() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        val clipFile = FileStorageEngine.writeTextFile(app, "Recordings", "NoteClip.amr", "audio-bytes")
        vm.navigateTo(S40Screen.MessageCompose("AUDIO", initialRecipient = "9000111222", initialBody = "Listen to this"))
        assertTrue(vm.attachMediaToCompose(clipFile.absolutePath, clipFile.name, "audio/amr", 4))
        vm.saveMessageAsDraft("AUDIO")

        awaitCondition { vm.messages.value.any { it.folder == "DRAFTS" && it.attachmentName == clipFile.name } }
        val draft = vm.messages.value.first { it.folder == "DRAFTS" && it.attachmentName == clipFile.name }

        // Open draft -> send -> draft deleted and sent copy exists
        vm.openMessageFromFolder(draft)
        val topCompose = vm.currentScreen.value as S40Screen.MessageCompose
        assertEquals(draft.id, topCompose.editDraftId)
        vm.sendComposedMessage(topCompose)

        awaitCondition {
            vm.messages.value.any { it.folder == "SENT" && it.attachmentName == clipFile.name } &&
                vm.messages.value.none { it.id == draft.id }
        }
        val sentAudio = vm.messages.value.first { it.folder == "SENT" && it.attachmentName == clipFile.name }

        // Save attachment to Gallery
        vm.saveMessageAttachmentToGallery(sentAudio)
        awaitCondition { vm.files.value.any { it.name.startsWith("NoteClip") && it.folder == "Recordings" } }
    }

    @Test
    fun composeAndReadScreensRenderCountersSubjectAndMmsAttachment() {
        val settings = S40Settings()
        val photo = FileStorageEngine.saveCameraFrame(app, "UiPhoto.jpg", "Sepia", 120, 90)
        val att = S40ViewModel.ComposeAttachment(photo.absolutePath, "UiPhoto.jpg", "image/jpeg", 12)
        composeRule.setContent {
            MessageComposeScreen(
                type = "SMS",
                recipient = "9876543210",
                body = "Hello",
                inputMode = TextInputMode.ABC_LOWER,
                t9Digits = "",
                t9Candidates = emptyList(),
                t9Idx = 0,
                settings = settings,
                onRecipientChange = {},
                onBodyChange = {},
                onPickT9 = {},
                onSend = {},
                onSaveDraft = {},
                subject = "Weekend",
                attachment = att
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("msg_compose_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("msg_compose_subject_row").assertIsDisplayed()
        composeRule.onNodeWithTag("msg_compose_attachment").assertIsDisplayed()
        composeRule.onNodeWithText("Subj: Weekend").assertIsDisplayed()
        composeRule.onNodeWithText("UiPhoto.jpg").assertIsDisplayed()
    }

    @Test
    fun messageReadScreenShowsMmsPreviewAndAudioControls() {
        val settings = S40Settings()
        val msg = MessageEntity(
            id = 77L,
            folder = "INBOX",
            senderOrRecipient = "9811223344",
            subject = "Voice Note",
            body = "Please listen",
            type = "AUDIO",
            attachmentPath = File(app.filesDir, "demo.amr").absolutePath,
            attachmentName = "AudioMsg.amr",
            attachmentMime = "audio/amr",
            attachmentSizeKb = 14,
            deliveryStatus = "Received",
            simSlot = "Nokia GSM"
        )
        composeRule.setContent {
            MessageReadScreen(
                message = msg,
                settings = settings,
                onReply = {},
                onDelete = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("msg_read_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("msg_read_attachment").assertIsDisplayed()
        composeRule.onNodeWithText("Options → Play audio / Save media").assertIsDisplayed()
        composeRule.onNodeWithText("Subj: Voice Note").assertIsDisplayed()
    }

    @Test
    fun contactBusinessCardAttachesAsVCardMms() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.MessageCompose("SMS", initialRecipient = "9811001100", initialBody = "Contact attached"))
        vm.attachContactCardToCompose(ContactEntity(name = "Rahul", phone = "+919876500001"))

        awaitCondition { vm.composeAttachment.value?.mimeType == "text/x-vcard" }
        assertEquals("MMS", vm.effectiveComposeType("SMS"))
        assertTrue(vm.composeAttachment.value!!.name.endsWith(".vcf"))
    }

    @Test
    fun starKeyOpens2TabEmojiSymbolPickerWithDpadNavigationAndTextInputSupport() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.MessageCompose("SMS", initialRecipient = "9811001100", initialBody = "Hi "))
        shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)

        // 1. Pressing '*' in MessageCompose body opens 2-tab [Emoji][Symbol] picker focused on tab bar
        vm.onKeyPress(S40Key.STAR)
        var picker = vm.symbolPicker.value
        assertNotNull(picker)
        assertEquals(NokiaNativeBridge.SYMBOL_TAB_EMOJI, picker!!.activeTab)
        assertTrue(picker.inTabBar)

        // 2. DPAD_RIGHT in tab bar switches to Symbol tab while staying in tab bar
        vm.onKeyPress(S40Key.DPAD_RIGHT)
        picker = vm.symbolPicker.value!!
        assertEquals(NokiaNativeBridge.SYMBOL_TAB_SYMBOL, picker.activeTab)
        assertTrue(picker.inTabBar)

        // 3. DPAD_DOWN enters 1st item of Symbol grid (index 0)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        picker = vm.symbolPicker.value!!
        assertFalse(picker.inTabBar)
        assertEquals(0, picker.selectedIndex)

        // 4. Grid navigation: DPAD_RIGHT -> index 1, DPAD_DOWN -> index 6, DPAD_UP -> index 1, DPAD_UP (from 1st row) -> back to tab bar
        vm.onKeyPress(S40Key.DPAD_RIGHT)
        assertEquals(1, vm.symbolPicker.value!!.selectedIndex)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertEquals(1 + InputEngine.SYMBOL_PICKER_COLUMNS, vm.symbolPicker.value!!.selectedIndex)
        vm.onKeyPress(S40Key.DPAD_UP)
        assertEquals(1, vm.symbolPicker.value!!.selectedIndex)
        assertFalse(vm.symbolPicker.value!!.inTabBar)
        vm.onKeyPress(S40Key.DPAD_UP)
        assertTrue(vm.symbolPicker.value!!.inTabBar)

        // 5. Switch back to Emoji tab, enter grid, select 1st emoji ('😀')
        vm.onKeyPress(S40Key.DPAD_LEFT)
        assertEquals(NokiaNativeBridge.SYMBOL_TAB_EMOJI, vm.symbolPicker.value!!.activeTab)
        vm.onKeyPress(S40Key.DPAD_DOWN)
        assertFalse(vm.symbolPicker.value!!.inTabBar)
        vm.onKeyPress(S40Key.SELECT)
        assertNull(vm.symbolPicker.value)
        assertEquals("Hi 😀", vm.bodyEditorState.value.text)

        // 6. Reopen with '*' and press '*' again -> closes picker cleanly without modifying text
        vm.onKeyPress(S40Key.STAR)
        assertNotNull(vm.symbolPicker.value)
        vm.onKeyPress(S40Key.STAR)
        assertNull(vm.symbolPicker.value)
        assertEquals("Hi 😀", vm.bodyEditorState.value.text)

        // 7. Pick Symbol '₹' via grid click helper
        vm.onKeyPress(S40Key.STAR)
        vm.selectSymbolPickerTab(NokiaNativeBridge.SYMBOL_TAB_SYMBOL)
        val rupeeIdx = InputEngine.commonSymbols.indexOf("₹")
        assertTrue(rupeeIdx >= 0)
        vm.pickSymbolPickerCell(rupeeIdx)
        assertNull(vm.symbolPicker.value)
        assertEquals("Hi 😀₹", vm.bodyEditorState.value.text)

        // 8. General text input dialog also supports '*' 2-tab picker while keeping dialog open
        vm.openBrowserEditableInputDialog(
            fieldLabel = "Search query",
            initialValue = "test",
            htmlInputType = "text"
        )
        assertNotNull(vm.dialog.value)
        vm.onKeyPress(S40Key.STAR)
        assertNotNull(vm.symbolPicker.value)
        vm.selectSymbolPickerTab(NokiaNativeBridge.SYMBOL_TAB_SYMBOL)
        val atIdx = InputEngine.commonSymbols.indexOf("@")
        assertTrue(atIdx >= 0)
        vm.pickSymbolPickerCell(atIdx)
        assertNull(vm.symbolPicker.value)
        assertNotNull(vm.dialog.value)
        assertEquals("test@", vm.dialogInput.value)
        vm.dismissDialog()

        // 9. ContactEdit Name field (0) also opens 2-tab picker on '*'
        vm.navigateTo(S40Screen.ContactEdit())
        assertEquals(0, vm.contactEditDraft.value.focusedField)
        vm.onKeyPress(S40Key.STAR)
        assertNotNull(vm.symbolPicker.value)
        vm.pickSymbolPickerCell(0) // '😀'
        assertNull(vm.symbolPicker.value)
        assertEquals("😀", vm.contactEditDraft.value.name)

        // 10. Verify UTF-8 Devanagari + supplementary 4-byte emoji segmentation
        val utfSeg = SmsMmsUtils.calculateSmsSegments("नमस्ते 😀")
        assertTrue(utfSeg.isUnicode)
        assertEquals(1, utfSeg.parts)
        assertEquals(9, utfSeg.septetOrUnitCount)
    }

    @Test
    fun symbolPickerOverlayRendersTabsAndGridCells() {
        var selectedTab = -1
        var pickedCell = -1
        composeRule.setContent {
            S40SymbolPickerOverlay(
                state = SymbolPickerState(activeTab = 0, inTabBar = true, selectedIndex = 0),
                emojis = InputEngine.emojiPalette,
                symbols = InputEngine.commonSymbols,
                theme = S40Settings().theme,
                columns = InputEngine.SYMBOL_PICKER_COLUMNS,
                onSelectTab = { selectedTab = it },
                onPickCell = { pickedCell = it },
                onDismiss = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("symbol_picker_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("symbol_picker_tab_emoji").assertIsDisplayed()
        composeRule.onNodeWithTag("symbol_picker_tab_symbol").assertIsDisplayed()
        composeRule.onNodeWithTag("symbol_picker_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("symbol_picker_cell_0").assertIsDisplayed()

        composeRule.onNodeWithTag("symbol_picker_tab_symbol").performClick()
        assertEquals(1, selectedTab)
        composeRule.onNodeWithTag("symbol_picker_cell_0").performClick()
        assertEquals(0, pickedCell)
    }
}
