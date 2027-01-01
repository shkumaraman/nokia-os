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

        // Ready SIM + Flight mode -> network rejection dialog & saved to DRAFTS for retry
        S40SystemActions.testSimOverride = DeviceSimInfo(DeviceSimStatus.READY, "Nokia GSM")
        vm.setSetting("flight_mode", "true")
        awaitCondition { vm.settings.value.flightMode }
        vm.sendComposedMessage(S40Screen.MessageCompose("SMS"))
        awaitCondition { vm.dialog.value?.title == "Send failed" }
        awaitCondition { vm.messages.value.any { it.folder == "DRAFTS" && it.body == "Hello Nokia" && it.deliveryStatus.contains("Flight mode on") } }
        assertTrue(vm.messages.value.none { it.folder == "SENT" && it.body == "Hello Nokia" })
        vm.dismissDialog()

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
    fun mmsAutoConvertsFromSmsSavesRejectedInDraftsAndRetriesSuccessfully() {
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

        // Reject oversized video/audio exceeding 300 KB
        assertFalse(vm.attachMediaToCompose("/tmp/BigClip.mp4", "BigClip.mp4", "video/mp4", 350))
        assertEquals("File is too large for MMS", vm.dialog.value?.title)
        vm.dismissDialog()

        // Turn Packet Data OFF -> network rejection saves MMS in DRAFTS with error dialog
        vm.setSetting("mobile_data_enabled", "false")
        awaitCondition { !vm.settings.value.mobileDataEnabled }

        vm.sendComposedMessage(smsScreen)
        awaitCondition { vm.dialog.value?.title == "Send failed" }
        vm.dismissDialog()
        awaitCondition { vm.messages.value.any { it.folder == "DRAFTS" && it.attachmentName == photoFile.name } }
        val rejected = vm.messages.value.first { it.folder == "DRAFTS" && it.attachmentName == photoFile.name }
        assertEquals("MMS", rejected.type)
        assertEquals("Trip photo", rejected.subject)
        assertTrue(rejected.deliveryStatus.contains("Packet data off"))
        assertEquals(1, rejected.failedRecipientStatuses().size)

        // Enable Packet Data ON & Retry failed -> moves to SENT and updates recipient status
        vm.setSetting("mobile_data_enabled", "true")
        awaitCondition { vm.settings.value.mobileDataEnabled }

        vm.retryFailedRecipients(rejected)
        awaitCondition { vm.messages.value.any { it.id == rejected.id && it.folder == "SENT" } }
        val retried = vm.messages.value.first { it.id == rejected.id }
        assertTrue(retried.failedRecipientStatuses().isEmpty())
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

    @Test
    fun multiRecipientDeduplicationCapChargeConfirmAndMmsLimitPresetsWork() {
        val contacts = listOf(
            ContactEntity(name = "Amit", phone = "9811111101"),
            ContactEntity(name = "Neha", phone = "+91 98111 11102")
        )
        // Duplicate 9811111101 twice + cap at 10 unique recipients
        val twelve = (1..12).joinToString(", ") { i ->
            if (i <= 2) "9811111101" else "98111111%02d".format(i)
        }
        val parsed = com.example.data.MessageMetaUtils.parseUniqueRecipients(twelve, contacts)
        assertEquals(10, parsed.size)
        assertEquals("Amit", parsed.first().displayName)
        assertEquals("10 recipients", com.example.data.MessageMetaUtils.formatRecipientCount(parsed.size))

        // SMS charge calculation: 3 contacts * 2 GSM-7 parts = 6 SMS; Hindi/Unicode 2 parts (>70 chars)
        assertEquals(
            "Send to 3 contacts? 6 SMS will be charged.",
            SmsMmsUtils.chargeConfirmMessage("SMS", 3, "a".repeat(165), "Full")
        )
        assertEquals(
            "Send to 2 contacts? 4 SMS will be charged.",
            SmsMmsUtils.chargeConfirmMessage("SMS", 2, "अ".repeat(75), "Full")
        )
        assertEquals(
            "Send to 3 contacts? 3 MMS will be charged.",
            SmsMmsUtils.chargeConfirmMessage("MMS", 3, "Photo")
        )

        // MMS limit preset cycle: 100 -> 300 -> 600 -> 1024 (1 MB) -> 100
        assertEquals(300, SmsMmsUtils.nextMmsLimitKb(100))
        assertEquals(600, SmsMmsUtils.nextMmsLimitKb(300))
        assertEquals(1024, SmsMmsUtils.nextMmsLimitKb(600))
        assertEquals(100, SmsMmsUtils.nextMmsLimitKb(1024))
        assertEquals("1 MB", SmsMmsUtils.formatMmsLimitLabel(1024))

        // Attachment & RecipientDeliveryStatus JSON round-trip
        val attList = listOf(
            com.example.data.MessageAttachmentEntry("/a.jpg", "a.jpg", "image/jpeg", 42, compressed = true),
            com.example.data.MessageAttachmentEntry("/b.amr", "b.amr", "audio/amr", 18, compressed = false)
        )
        val decodedAtts = com.example.data.MessageMetaUtils.decodeAttachments(
            com.example.data.MessageMetaUtils.encodeAttachments(attList)
        )
        assertEquals(2, decodedAtts.size)
        assertTrue(decodedAtts[0].compressed)
        assertEquals("b.amr", decodedAtts[1].name)

        val msg = MessageEntity(
            folder = "SENT",
            senderOrRecipient = "Amit, Neha",
            body = "Hi",
            recipientStatusesJson = com.example.data.MessageMetaUtils.encodeRecipientStatuses(
                listOf(
                    com.example.data.RecipientDeliveryStatus("9811111101", "Amit", "Delivered"),
                    com.example.data.RecipientDeliveryStatus("9811111102", "Neha", "Failed", "Network timeout")
                )
            )
        )
        assertEquals(1, msg.failedRecipientStatuses().size)
        assertEquals("Neha", msg.failedRecipientStatuses().first().label)
    }

    @Test
    fun composeSoftkeysConfirmMultiSendDraftAutoSavePickerAndImageCompressionWork() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        val compose = S40Screen.MessageCompose("SMS")
        vm.navigateTo(compose)

        // Empty body & empty recipient -> center OK hidden, right softkey is Back
        assertEquals(Triple("Options", "", "Back"), vm.composeSoftkeys(compose))

        // Focusing To row shows center OK = "Select"
        vm.setComposeFocusRow(compose, 0)
        assertEquals("Select", vm.composeSoftkeys(compose).second)

        // Filling To + body shows center OK = "Send" when focused on BODY, right = "Clear"
        vm.setComposeRecipient("9811111101, 9811111102")
        vm.setComposeFocusRow(compose, 1)
        vm.setTextBuffer("Hello friends")
        assertEquals(Triple("Options", "Send", "Clear"), vm.composeSoftkeys(compose))

        // Sending to 2 recipients shows charge confirmation dialog before sending
        vm.sendComposedMessage(compose)
        val confirm = vm.dialog.value
        assertNotNull(confirm)
        assertEquals("Confirm send", confirm?.title)
        assertEquals("Send to 2 contacts? 2 SMS will be charged.", confirm?.message)
        assertEquals("Cancel", confirm?.leftSoftLabel)
        assertEquals("Send", confirm?.rightSoftLabel)
        vm.dismissDialog()

        // Pressing Back / exiting compose with unsent text auto-saves to Drafts
        vm.exitComposeWithAutoDraft(compose)
        awaitCondition { vm.messages.value.any { it.folder == "DRAFTS" && it.body == "Hello friends" } }

        // Select file picker payload & folder navigation preserves pickMode and returns straight to compose
        vm.navigateTo(S40Screen.MessageCompose("MMS", initialRecipient = "9811111101"))
        vm.openComposeFilePicker()
        val pickerScreen = vm.currentScreen.value as? S40Screen.FileManagerHome
        assertNotNull(pickerScreen)
        assertTrue(pickerScreen!!.pickMode)
        val pickerPayload = com.example.ui.components.buildCppFbExtraPayload(
            screen = pickerScreen,
            settings = S40Settings(),
            nowMillis = 0L,
            contacts = emptyList(),
            messages = emptyList(),
            events = emptyList(),
            notes = emptyList(),
            files = emptyList(),
            bookmarks = emptyList(),
            j2meApps = emptyList(),
            permRecords = emptyList(),
            dialBuffer = "",
            media = com.example.viewmodel.MediaUiState(),
            org = com.example.viewmodel.OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = com.example.viewmodel.ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertEquals("Select file", pickerPayload?.headerTitle)
        assertEquals("Select", pickerPayload?.softLeft)

        // Attaching oversized real photo shrinks non-destructively into MMS limit & attaches multiple files
        val largeBmp = android.graphics.Bitmap.createBitmap(1200, 900, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(largeBmp)
        c.drawColor(android.graphics.Color.rgb(40, 120, 210))
        val rawPhoto = File(app.cacheDir, "big_photo_test.png")
        try {
            rawPhoto.outputStream().use { largeBmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            largeBmp.recycle()
            val fileEntity = com.example.data.FileItemEntity(
                name = "big_photo_test.png",
                folder = "Images",
                mimeType = "image/png",
                resourceKey = rawPhoto.absolutePath,
                sizeKb = 650 // simulate >300 KB original reporting size
            )
            // Navigate back onto Compose before testing attachFileItemToComposeFromPicker flow
            assertTrue(vm.attachFileItemToComposeFromPicker(fileEntity))
            assertTrue(vm.currentScreen.value is S40Screen.MessageCompose)
            assertEquals(1, vm.composeAttachments.value.size)

            // Attach second small file directly -> multiple attachments preserved
            assertTrue(vm.attachMediaToCompose("/tmp/voice.amr", "voice.amr", "audio/amr", 12))
            assertEquals(2, vm.composeAttachments.value.size)

            // Verify MessageCompose stacked payload structure
            val composePayload = com.example.ui.components.buildCppFbExtraPayload(
                screen = S40Screen.MessageCompose("MMS"),
                settings = S40Settings(),
                nowMillis = 0L,
                contacts = emptyList(),
                messages = emptyList(),
                events = emptyList(),
                notes = emptyList(),
                files = emptyList(),
                bookmarks = emptyList(),
                j2meApps = emptyList(),
                permRecords = emptyList(),
                dialBuffer = "",
                media = com.example.viewmodel.MediaUiState(),
                org = com.example.viewmodel.OrganizerUiState(),
                ussdCode = "",
                textBuf = "Check photos",
                composeRec = "9811111101, 9811111102",
                composeSubj = "Trip",
                composeAttachmentName = "big_photo_test.png",
                composeFocusRec = false,
                inputModeBadge = "Abc",
                contactEditDraft = com.example.viewmodel.ContactEditDraft(),
                browserAddressText = "",
                fileSearchQuery = "",
                fileMgrHomeRows = emptyList(),
                fileMgrFolderEntries = emptyList(),
                activeFileStorage = "Phone",
                composeAttachments = vm.composeAttachments.value,
                composeForcedMms = true
            )
            assertNotNull(composePayload)
            assertTrue(composePayload!!.stackedForm)
            assertEquals("New MMS", composePayload.headerTitle)
            assertTrue(composePayload.rowSubtitles.contains("SUB:2 recipients"))
            assertTrue(composePayload.rowSubtitles.contains("MULTILINE"))
            assertTrue(composePayload.rowSubtitles.contains("CAPTION"))
            assertEquals(2, composePayload.rowLabels.count { it == "Attachment" })
        } finally {
            rawPhoto.delete()
        }

        // MessageSendTo center softkey is Select and manual number entry appends deduplicated recipients cleanly
        assertEquals("Select", S40Screen.MessageSendTo("SMS").centerSoftLabel)
        val composeClean = S40Screen.MessageCompose("SMS", initialRecipient = "9811111101")
        vm.navigateTo(composeClean)
        assertFalse(vm.addComposeRecipientManual("   "))
        assertFalse(vm.addComposeRecipientManual("9811111101")) // duplicate rejected
        assertTrue(vm.addComposeRecipientManual("9822222202, 9833333303"))
        assertEquals("9811111101, 9822222202, 9833333303", vm.composeRecipient.value)
    }
}
