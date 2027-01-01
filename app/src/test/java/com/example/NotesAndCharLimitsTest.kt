package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.data.NoteEntity
import com.example.engine.BootCrashManager
import com.example.engine.S40Settings
import com.example.engine.SmsMmsUtils
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40Screen
import com.example.model.stringsFor
import com.example.nativeos.NokiaNativeBridge
import com.example.texteditor.NokiaTextEditor
import com.example.ui.components.buildCppFbExtraPayload
import com.example.ui.components.buildCppFbPayload
import com.example.ui.screens.buildMainMenuItems
import com.example.viewmodel.ContactEditDraft
import com.example.viewmodel.MediaUiState
import com.example.viewmodel.OrganizerUiState
import com.example.viewmodel.S40ViewModel
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotesAndCharLimitsTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        NokiaNativeBridge.uiResetToStandby()
    }

    private fun newReadyViewModel(): S40ViewModel {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        return vm
    }

    @Test
    fun mainMenuContainsNotesAt18AndSimServicesAt19() {
        val itemsWithSim = buildMainMenuItems(stringsFor(S40Language.EN), showSimServices = true)
        assertEquals(20, itemsWithSim.size)
        assertEquals("notes", itemsWithSim[18].id)
        assertEquals("Notes", itemsWithSim[18].label)
        assertEquals(S40Screen.NotesList, itemsWithSim[18].screen)
        assertEquals("sim_services", itemsWithSim[19].id)

        val itemsWithoutSim = buildMainMenuItems(stringsFor(S40Language.EN), showSimServices = false)
        assertEquals(19, itemsWithoutSim.size)
        assertEquals("notes", itemsWithoutSim[18].id)

        assertEquals("notes_list", NokiaNativeBridge.uiMainMenuRouteForIndex(18))
        assertEquals("sim_services", NokiaNativeBridge.uiMainMenuRouteForIndex(19))
        assertEquals("sim_services", NokiaNativeBridge.uiMainMenuRouteForIndex(99))
    }

    @Test
    fun notesListHeaderIsUntitledWithNewNoteRowAndUntitledFallback() {
        assertEquals("Untitled", S40Screen.NotesList.title)
        assertEquals("Untitled", S40Screen.NoteEdit().title)
        assertEquals("Untitled", S40Screen.NoteEdit(noteId = 1L, initialTitle = "").title)

        val sampleNotes = listOf(
            NoteEntity(id = 1L, title = "", body = "Hello"),
            NoteEntity(id = 2L, title = "Shopping", body = "Milk, Tea")
        )
        val payload = buildCppFbPayload(
            screen = S40Screen.NotesList,
            settings = S40Settings(),
            isOsPowerSaveMode = false,
            showSimServices = false,
            contacts = emptyList(),
            messages = emptyList(),
            callLogs = emptyList(),
            events = emptyList(),
            notes = sampleNotes,
            alarms = emptyList(),
            bookmarks = emptyList(),
            downloads = emptyList(),
            tabs = emptyList(),
            j2meApps = emptyList(),
            permLogs = emptyList(),
            stkMenu = "" to emptyList(),
            emergencyHistoryLines = emptyList(),
            deviceInfoRows = emptyList(),
            memoryStatusRows = emptyList(),
            swUpdateRows = emptyList(),
            pageInfoText = "",
            eqPreset = "Normal",
            stereoWidening = false
        )
        val p = checkNotNull(payload)
        assertEquals("Untitled", p.headerTitle)
        assertEquals(2, p.rowLabels.size)
        assertEquals("Untitled", p.rowLabels[0])
        assertEquals("Hello", p.rowSubtitles[0])
        assertEquals("Shopping", p.rowLabels[1])
        assertEquals("Milk, Tea", p.rowSubtitles[1])
        assertTrue(p.showChevrons)
        assertEquals("Open", p.softCenter)
    }

    @Test
    fun noteEditPayloadShowsUntitledHeaderAndCharLimitCounter() {
        val payload = buildCppFbExtraPayload(
            screen = S40Screen.NoteEdit(),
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
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "Test",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertNotNull(payload)
        assertEquals("Notes", payload?.headerTitle)
        assertEquals("NOTE_EDIT_BODY", payload?.heroStatus)
        assertEquals("", payload?.heroValue)
        assertEquals("4/${SmsMmsUtils.MAX_NOTE_CHARS}", payload?.heroSub)
    }

    @Test
    fun directEndPowerInNotesShowsExitConfirmationMatchingJavaApps() {
        val vm = newReadyViewModel()
        vm.navigateTo(S40Screen.NotesList)
        assertEquals(S40Screen.NotesList, vm.currentScreen.value)

        // Pressing END_POWER on NotesList opens confirmation dialog (Cancel left, Exit right)
        vm.onKeyPress(S40Key.END_POWER)
        val listDialog = vm.dialog.value
        assertNotNull(listDialog)
        assertEquals("Exit Notes?", listDialog?.title)
        assertTrue(listDialog?.isConfirm == true)
        assertEquals("Cancel", listDialog?.leftSoftLabel)
        assertEquals("Exit", listDialog?.rightSoftLabel)
        assertTrue(listDialog?.confirmOnRight == true)

        // Cancel stays on NotesList
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertNull(vm.dialog.value)
        assertEquals(S40Screen.NotesList, vm.currentScreen.value)

        // Navigate into NoteEdit with unsaved text
        vm.navigateTo(S40Screen.NoteEdit())
        vm.setTextBuffer("My quick note")
        vm.onKeyPress(S40Key.END_POWER)
        val editDialog = vm.dialog.value
        assertNotNull(editDialog)
        assertEquals("Exit Notes?", editDialog?.title)
        assertTrue(editDialog?.message?.contains("Unsaved") == true)
        assertEquals("Cancel", editDialog?.leftSoftLabel)
        assertEquals("Exit", editDialog?.rightSoftLabel)
        assertTrue(editDialog?.confirmOnRight == true)

        // Cancel preserves text and stays on NoteEdit
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertNull(vm.dialog.value)
        assertTrue(vm.currentScreen.value is S40Screen.NoteEdit)
        assertEquals("My quick note", vm.textBuffer.value)

        // Confirm Exit clears unsaved editor text and returns to Standby
        vm.onKeyPress(S40Key.END_POWER)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertNull(vm.dialog.value)
        assertEquals(S40Screen.Standby, vm.currentScreen.value)
        assertEquals("", vm.textBuffer.value)
    }

    @Test
    fun textEditorAndViewModelEnforceCharacterLimits() {
        val editor = NokiaTextEditor()
        editor.setMaxLength(5)
        editor.setText("HelloWorld")
        assertEquals("Hello", editor.snapshot().text)
        assertTrue(editor.wasLastEditTruncated())

        editor.setText("Hi")
        assertFalse(editor.wasLastEditTruncated())
        editor.insertText("😀abc")
        assertTrue(editor.snapshot().text.length <= 5)
        assertTrue(editor.wasLastEditTruncated())

        // Verify canonical limits
        assertEquals(918, SmsMmsUtils.maxBodyCharsForType("SMS", "abc", "Reduced"))
        assertEquals(402, SmsMmsUtils.maxBodyCharsForType("SMS", "नमस्ते", "Full"))
        assertEquals(1000, SmsMmsUtils.maxBodyCharsForType("MMS", "abc", "Reduced"))
        assertEquals(4000, SmsMmsUtils.maxBodyCharsForType("EMAIL", "abc", "Reduced"))
        assertEquals(64, SmsMmsUtils.maxSubjectCharsForType("MMS"))
        assertEquals(100, SmsMmsUtils.maxSubjectCharsForType("EMAIL"))

        val vm = newReadyViewModel()

        // SMS limit
        vm.navigateTo(S40Screen.MessageCompose(type = "SMS"))
        vm.setTextBuffer("a".repeat(SmsMmsUtils.MAX_SMS_CHARS + 50))
        assertEquals(SmsMmsUtils.MAX_SMS_CHARS, vm.textBuffer.value.length)

        // Attaching media converts SMS -> MMS and raises limit to MAX_MMS_CHARS
        assertTrue(vm.attachMediaToCompose("/tmp/pic.jpg", "pic.jpg", "image/jpeg", 10))
        vm.setTextBuffer("b".repeat(SmsMmsUtils.MAX_MMS_CHARS + 40))
        assertEquals(SmsMmsUtils.MAX_MMS_CHARS, vm.textBuffer.value.length)

        // Removing attachment reverts MMS -> SMS and clamps back to MAX_SMS_CHARS
        vm.removeComposeAttachment()
        assertEquals(SmsMmsUtils.MAX_SMS_CHARS, vm.textBuffer.value.length)

        // MMS subject limit
        vm.navigateTo(S40Screen.MessageCompose(type = "MMS"))
        vm.setComposeSubject("s".repeat(SmsMmsUtils.MAX_MMS_SUBJECT_CHARS + 20))
        assertEquals(SmsMmsUtils.MAX_MMS_SUBJECT_CHARS, vm.composeSubject.value.length)

        // Email body & subject limits
        vm.navigateTo(S40Screen.MessageCompose(type = "EMAIL"))
        vm.setComposeSubject("e".repeat(SmsMmsUtils.MAX_EMAIL_SUBJECT_CHARS + 20))
        assertEquals(SmsMmsUtils.MAX_EMAIL_SUBJECT_CHARS, vm.composeSubject.value.length)
        vm.setTextBuffer("x".repeat(SmsMmsUtils.MAX_EMAIL_BODY_CHARS + 100))
        assertEquals(SmsMmsUtils.MAX_EMAIL_BODY_CHARS, vm.textBuffer.value.length)

        // Notes limit
        vm.navigateTo(S40Screen.NoteEdit())
        vm.setTextBuffer("n".repeat(SmsMmsUtils.MAX_NOTE_CHARS + 100))
        assertEquals(SmsMmsUtils.MAX_NOTE_CHARS, vm.textBuffer.value.length)
    }

    @Test
    fun messageComposePayloadShowsLiveCharacterCounters() {
        val smsPayload = buildCppFbExtraPayload(
            screen = S40Screen.MessageCompose(type = "SMS"),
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
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "Hello",
            composeRec = "12345",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertNotNull(smsPayload)
        assertTrue(smsPayload!!.stackedForm)
        assertEquals("New SMS", smsPayload.headerTitle)
        assertTrue(smsPayload.rowLabels.any { it.contains("5/160 (1 SMS)") })

        val emailPayload = buildCppFbExtraPayload(
            screen = S40Screen.MessageCompose(type = "EMAIL"),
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
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "Body text",
            composeRec = "a@b.com",
            composeSubj = "Hi",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertNotNull(emailPayload)
        assertTrue(emailPayload!!.stackedForm)
        assertEquals("Write mail", emailPayload.headerTitle)
        assertTrue(emailPayload.rowLabels.any { it.contains("9 / ${SmsMmsUtils.MAX_EMAIL_BODY_CHARS}") })
        assertTrue(emailPayload.rowValues.contains("Hi"))
    }

    @Test
    fun noteEditDynamicSoftRightAndUnsavedTitleWarningAndSaveClamping() {
        val emptyPayload = buildCppFbExtraPayload(
            screen = S40Screen.NoteEdit(),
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
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertEquals("Back", emptyPayload?.softRight)

        val nonEmptyPayload = buildCppFbExtraPayload(
            screen = S40Screen.NoteEdit(),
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
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "Hello",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = ContactEditDraft(),
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )
        assertEquals("Clear", nonEmptyPayload?.softRight)

        val vm = newReadyViewModel()
        vm.navigateTo(S40Screen.NoteEdit())
        assertEquals("Back", NokiaNativeBridge.uiCurrentSoftkeys().right)
        vm.setTextBuffer("Draft")
        assertEquals("Clear", NokiaNativeBridge.uiCurrentSoftkeys().right)
        vm.setTextBuffer("")
        assertEquals("Back", NokiaNativeBridge.uiCurrentSoftkeys().right)

        // Title-only change warns about unsaved changes on END_POWER
        vm.setComposeRecipient("My Title")
        vm.replaceCurrentScreen(S40Screen.NoteEdit(noteId = null, initialTitle = "My Title"))
        vm.onKeyPress(S40Key.END_POWER)
        assertTrue(vm.dialog.value?.message?.contains("Unsaved") == true)
        vm.onKeyPress(S40Key.SOFT_LEFT)

        // saveNote clamps blank title to "Untitled", title to 40 chars, and body to MAX_NOTE_CHARS
        vm.saveNote(
            NoteEntity(
                title = "   ",
                body = "z".repeat(SmsMmsUtils.MAX_NOTE_CHARS + 200)
            )
        )
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.notes.value.isEmpty() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        val saved = vm.notes.value.firstOrNull()
        assertNotNull(saved)
        assertEquals("Untitled", saved?.title)
        assertEquals(SmsMmsUtils.MAX_NOTE_CHARS, saved?.body?.length)
    }

    @Test
    fun notesListOptionsPutNewFirstAndSelectedOpenSecondWhenNotesExist() {
        val vm = newReadyViewModel()
        vm.navigateTo(S40Screen.NotesList)

        // Ensure notes list is empty first (clear any seeded notes)
        val clearDeadline = System.currentTimeMillis() + 3000L
        while (vm.notes.value.isNotEmpty() && System.currentTimeMillis() < clearDeadline) {
            vm.notes.value.toList().forEach { vm.deleteNote(it) }
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        assertTrue(vm.notes.value.isEmpty())

        // When no notes exist yet, only "New note" is shown
        val emptyOpts = vm.buildNotesListOptions(0)
        assertEquals(listOf("New note"), emptyOpts.map { it.label })

        // Save two notes so existing notes are present
        vm.saveNote(NoteEntity(title = "First Note", body = "Alpha"))
        vm.saveNote(NoteEntity(title = "Second Note", body = "Beta"))
        val deadline = System.currentTimeMillis() + 3000L
        while (vm.notes.value.size < 2 && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS)
        }
        assertTrue(vm.notes.value.size >= 2)

        val opts = vm.buildNotesListOptions(selectedIdx = 1)
        assertEquals(
            listOf("New note", "Open", "Copy", "Share", "Edit title", "Delete note"),
            opts.map { it.label }
        )

        // Clicking index 1 ("Open") opens the currently highlighted note (index 1)
        val expectedNote = vm.notes.value[1]
        opts[1].action()
        val opened = vm.currentScreen.value as? S40Screen.NoteEdit
        assertNotNull(opened)
        assertEquals(expectedNote.id, opened?.noteId)
    }

    @Test
    fun noteEditOptionsOnlyHasExitAndSupportsDirectFocusAndUnsavedGuard() {
        val vm = newReadyViewModel()
        vm.navigateTo(S40Screen.NotesList)
        vm.navigateTo(S40Screen.NoteEdit())
        val editScreen = vm.currentScreen.value as S40Screen.NoteEdit

        // Options inside NoteEdit contains ONLY "Exit"
        val opts = vm.buildNoteEditOptions(editScreen)
        assertEquals(listOf("Exit"), opts.map { it.label })

        // New note initializes recipientEditor cleanly to "" (so Right softkey is Back, placeholder is Untitled)
        assertEquals("", vm.composeRecipient.value)
        assertEquals("", vm.textBuffer.value)
        assertEquals("Back", NokiaNativeBridge.uiCurrentSoftkeys().right)

        // Direct focus switching between Title and Body
        assertFalse(vm.composeFocusRecipient.value)
        vm.setNoteEditFocusTitle(true)
        assertTrue(vm.composeFocusRecipient.value)
        vm.setNoteEditFocusTitle(false)
        assertFalse(vm.composeFocusRecipient.value)

        // Clean Exit returns directly to NotesList without confirmation dialog
        opts.single().action()
        assertNull(vm.dialog.value)
        assertEquals(S40Screen.NotesList, vm.currentScreen.value)

        // Unsaved Title change while Body is focused & empty: SOFT_RIGHT ("Back") still warns instead of losing title
        vm.navigateTo(S40Screen.NoteEdit())
        vm.setNoteEditFocusTitle(true)
        vm.setComposeRecipient("Grocery")
        vm.setNoteEditFocusTitle(false)
        assertEquals("Back", NokiaNativeBridge.uiCurrentSoftkeys().right)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        val confirmDlg = vm.dialog.value
        assertNotNull(confirmDlg)
        assertEquals("Exit without saving?", confirmDlg?.title)
        assertEquals("Cancel", confirmDlg?.leftSoftLabel)
        assertEquals("Exit", confirmDlg?.rightSoftLabel)

        // Confirming Exit clears buffers and returns to NotesList
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertNull(vm.dialog.value)
        assertEquals(S40Screen.NotesList, vm.currentScreen.value)
        assertEquals("", vm.composeRecipient.value)
        assertEquals("", vm.textBuffer.value)
    }

    @Test
    fun contactEditPayloadShowsDynamicRightSoftkey() {
        fun buildContactPayload(draft: ContactEditDraft) = buildCppFbExtraPayload(
            screen = S40Screen.ContactEdit(),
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
            media = MediaUiState(),
            org = OrganizerUiState(),
            ussdCode = "",
            textBuf = "",
            composeRec = "",
            composeSubj = "",
            composeAttachmentName = "",
            composeFocusRec = false,
            inputModeBadge = "Abc",
            contactEditDraft = draft,
            browserAddressText = "",
            fileSearchQuery = "",
            fileMgrHomeRows = emptyList(),
            fileMgrFolderEntries = emptyList(),
            activeFileStorage = "Phone"
        )!!

        assertEquals("Back", buildContactPayload(ContactEditDraft(name = "", focusedField = 0)).softRight)
        assertEquals("Clear", buildContactPayload(ContactEditDraft(name = "Amit", focusedField = 0)).softRight)
        assertEquals(
            "Remove",
            buildContactPayload(
                ContactEditDraft(
                    numbers = listOf(
                        com.example.data.ContactPhoneEntry("Mobile", "9800"),
                        com.example.data.ContactPhoneEntry("Work", "")
                    ),
                    focusedField = 2
                )
            ).softRight
        )
    }
}

