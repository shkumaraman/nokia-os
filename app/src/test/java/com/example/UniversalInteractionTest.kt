package com.example

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.accessibility.AccessibilityConfig
import com.example.accessibility.AnnouncementPriority
import com.example.accessibility.NoOpAccessibilityProvider
import com.example.accessibility.NokiaAccessibility
import com.example.browser.BrowserClipboardPolicy
import com.example.browser.BrowserCommandType
import com.example.browser.BrowserFocusCandidate
import com.example.browser.BrowserInteractionMode
import com.example.browser.NokiaBrowserFacade
import com.example.engine.S40Settings
import com.example.model.S40Key
import com.example.model.S40ThemePreset
import com.example.platform.AndroidClipboardBackend
import com.example.platform.ClipboardStatus
import com.example.platform.InMemoryClipboardBackend
import com.example.platform.NokiaClipboard
import com.example.platform.NokiaShare
import com.example.platform.NokiaShareProvider
import com.example.platform.ShareRequest
import com.example.platform.ShareResult
import com.example.platform.ShareStatus
import com.example.platform.UnsupportedShareProvider
import com.example.texteditor.NokiaTextEditor
import com.example.texteditor.TextEditorOptionId
import com.example.texteditor.TextEditorState
import com.example.texteditor.buildTextEditorOptions
import com.example.ui.S40TextEditorField
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UniversalInteractionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var memoryBackend: InMemoryClipboardBackend

    @Before
    fun setUp() {
        memoryBackend = InMemoryClipboardBackend()
        NokiaClipboard.setBackend(memoryBackend)
        NokiaClipboard.onClipboardEvent = null
        BrowserClipboardPolicy.clearAllPermissions()
        NokiaShare.setProvider(UnsupportedShareProvider())
        NokiaAccessibility.setProvider(NoOpAccessibilityProvider())
        NokiaAccessibility.updateConfig(AccessibilityConfig())
        NokiaBrowserFacade.clearFocus()
        NokiaBrowserFacade.setPointerMode(false)
        NokiaBrowserFacade.updateSelectionAndCaretState(false, "", false, "")
    }

    @After
    fun tearDown() {
        BrowserClipboardPolicy.clearAllPermissions()
        NokiaClipboard.setBackend(InMemoryClipboardBackend())
        NokiaShare.setProvider(UnsupportedShareProvider())
        NokiaAccessibility.setProvider(NoOpAccessibilityProvider())
    }

    // Scenario 1: Copy URL from browser and paste into Notes
    @Test
    fun scenario01_copyUrlFromBrowserAndPasteIntoNotes() {
        val url = "https://www.wikipedia.org/wiki/Nokia_Series_40"
        val copyRes = NokiaClipboard.copyUrl(url)
        assertTrue(copyRes.isSuccess)

        val noteEditor = NokiaTextEditor("Saved link: ")
        val pasteRes = noteEditor.paste(NokiaClipboard)
        assertTrue(pasteRes.isSuccess)
        assertEquals("Saved link: $url", noteEditor.snapshot().text)
    }

    // Scenario 2: Copy URL and paste into browser search / address bar
    @Test
    fun scenario02_copyUrlAndPasteIntoBrowserSearch() {
        val url = "https://duckduckgo.com/?q=nokia+s40"
        assertTrue(NokiaClipboard.copyUrl(url).isSuccess)

        val addressEditor = NokiaTextEditor("", singleLine = true)
        assertTrue(addressEditor.paste(NokiaClipboard).isSuccess)
        assertEquals(url, addressEditor.snapshot().text)

        // Single-line field strips newlines safely on paste
        assertTrue(NokiaClipboard.copyText("https://example.com\nsearch").isSuccess)
        addressEditor.selectAll()
        assertTrue(addressEditor.paste(NokiaClipboard).isSuccess)
        assertFalse(addressEditor.snapshot().text.contains('\n'))
    }

    // Scenario 3: Copy webpage text and paste into native textarea
    @Test
    fun scenario03_copyWebpageTextAndPasteIntoNativeTextarea() {
        val writeRes = BrowserClipboardPolicy.writeTextFromPage(
            pageUrl = "https://developer.example.com/docs",
            text = "Quoted paragraph\nfrom webpage.",
            hasUserActivation = true
        )
        assertTrue(writeRes.isSuccess)

        val messageBody = NokiaTextEditor("Ref:\n")
        assertTrue(messageBody.paste(NokiaClipboard).isSuccess)
        assertEquals("Ref:\nQuoted paragraph\nfrom webpage.", messageBody.snapshot().text)
    }

    // Scenario 4: Cut and paste text
    @Test
    fun scenario04_cutAndPasteText() {
        val editor = NokiaTextEditor("Alpha Beta Gamma")
        editor.moveWordLeft(false) // before Gamma
        editor.moveWordRight(true) // selects Gamma
        assertEquals("Gamma", editor.selectedText())

        assertTrue(editor.cut(NokiaClipboard).isSuccess)
        assertEquals("Alpha Beta ", editor.snapshot().text)

        editor.moveHome(false)
        assertTrue(editor.paste(NokiaClipboard).isSuccess)
        assertEquals("GammaAlpha Beta ", editor.snapshot().text)
    }

    // Scenario 5: Select All in multiline note
    @Test
    fun scenario05_selectAllInMultilineNote() {
        val multiline = "Line 1\nLine 2\nLine 3"
        val editor = NokiaTextEditor(multiline)
        editor.selectAll()
        val snap = editor.snapshot()
        assertTrue(snap.hasSelection)
        assertEquals(multiline, snap.selectedText)
        assertEquals(0, snap.selectionStart)
        assertEquals(multiline.length, snap.selectionEnd)
    }

    // Scenario 6: Extending selection with D-pad Left/Right (including shrink & reverse)
    @Test
    fun scenario06_extendShrinkReverseSelectionLeftRight() {
        val editor = NokiaTextEditor("Nokia")
        editor.moveLeft(false) // before 'a'
        editor.moveLeft(false) // before 'i'
        editor.setSelectionMode(true)
        editor.moveLeft(true)
        editor.moveLeft(true)
        assertEquals("ok", editor.selectedText())

        // Shrink back toward anchor
        editor.moveRight(true)
        assertEquals("k", editor.selectedText())

        // Cross anchor to reverse selection
        editor.moveRight(true)
        editor.moveRight(true)
        editor.moveRight(true)
        assertEquals("ia", editor.selectedText())
    }

    // Scenario 7: Extending selection across multiple lines
    @Test
    fun scenario07_extendSelectionAcrossMultipleLines() {
        val editor = NokiaTextEditor("Hello\nWorld\nNokia")
        // Caret starts at end of line 3 (col 5); moving up preserves column 5 at end of previous line
        editor.setSelectionMode(true)
        assertTrue(editor.moveUp(true))
        assertEquals("\nNokia", editor.selectedText())
        assertTrue(editor.moveUp(true))
        assertEquals("\nWorld\nNokia", editor.selectedText())
        assertTrue(editor.moveDown(true))
        assertEquals("\nNokia", editor.selectedText())
    }

    // Scenario 8: Mixed Hindi + English text (Devanagari matras & conjuncts)
    @Test
    fun scenario08_mixedHindiAndEnglishGraphemes() {
        val mixed = "नमस्ते Nokia दुनिया"
        val editor = NokiaTextEditor(mixed)
        val graphemes = NokiaTextEditor.splitGraphemes(mixed)
        // Devanagari clusters should not be split into orphaned matras/virama
        assertTrue(graphemes.any { it.contains("स्") || it.contains("स्ते") || it == "ते" || it == "म" })

        // Round-trip clipboard copy/paste preserves exact UTF-16 sequence
        editor.selectAll()
        assertTrue(editor.copy(NokiaClipboard).isSuccess)
        val dest = NokiaTextEditor()
        assertTrue(dest.paste(NokiaClipboard).isSuccess)
        assertEquals(mixed, dest.snapshot().text)

        // Stepping left and back right never corrupts UTF-16 or Devanagari marks
        val initialLen = mixed.length
        editor.clearSelection()
        editor.moveEnd(false)
        editor.moveLeft(true)
        val lastCluster = editor.selectedText()
        assertEquals("या", lastCluster)
        assertEquals(initialLen, editor.snapshot().text.length)
    }

    // Scenario 9: Emoji and Unicode grapheme clusters (ZWJ, skin tones, combining accents)
    @Test
    fun scenario09_emojiAndUnicodeGraphemeClusters() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66" // 👨‍👩‍👧‍👦
        val waved = "\uD83D\uDC4B\uD83C\uDFFD" // 👋🏽
        val accented = "e\u0301" // é composed from e + combining acute

        val editor = NokiaTextEditor("A${family}B${waved}C${accented}D")
        editor.moveLeft(false) // before D
        editor.moveLeft(true)  // selects combining cluster é
        assertEquals(accented, editor.selectedText())

        editor.clearSelection()
        editor.moveLeft(false) // before C
        editor.moveLeft(true)  // selects 👋🏽 intact
        assertEquals(waved, editor.selectedText())

        editor.clearSelection()
        editor.moveLeft(false) // before B
        editor.moveLeft(true)  // selects 👨‍👩‍👧‍👦 intact
        assertEquals(family, editor.selectedText())

        // Backspace deletes whole family emoji in a single press
        assertTrue(editor.backspace())
        assertEquals("AB${waved}C${accented}D", editor.snapshot().text)
    }

    // Scenario 10: Long-press word-wise navigation Left/Right
    @Test
    fun scenario10_wordWiseNavigation() {
        val editor = NokiaTextEditor("one two three four")
        editor.moveWordLeft(false)
        assertEquals(14, editor.snapshot().caret) // start of "four"
        editor.moveWordLeft(false)
        assertEquals(8, editor.snapshot().caret) // start of "three"
        editor.moveWordRight(true)
        assertEquals("three ", editor.selectedText())
    }

    // Scenario 11: Empty clipboard paste behavior
    @Test
    fun scenario11_emptyClipboardPasteBehavior() {
        assertFalse(NokiaClipboard.hasText())
        val editor = NokiaTextEditor("Keep me")
        editor.selectAll()
        val res = editor.paste(NokiaClipboard)
        assertEquals(ClipboardStatus.EMPTY, res.status)
        assertEquals("Keep me", editor.snapshot().text)
        assertEquals("Keep me", editor.selectedText())
    }

    // Scenario 12: Undo and Redo behavior
    @Test
    fun scenario12_undoAndRedoBehavior() {
        val editor = NokiaTextEditor("Hello")
        editor.insertText(" Nokia")
        editor.insertText(" S40")
        assertEquals("Hello Nokia S40", editor.snapshot().text)
        assertTrue(editor.snapshot().canUndo)
        assertFalse(editor.snapshot().canRedo)

        assertTrue(editor.undo())
        assertEquals("Hello Nokia", editor.snapshot().text)
        assertTrue(editor.snapshot().canRedo)

        assertTrue(editor.undo())
        assertEquals("Hello", editor.snapshot().text)

        assertTrue(editor.redo())
        assertEquals("Hello Nokia", editor.snapshot().text)

        // New edit invalidates redo stack
        editor.insertText("!")
        assertFalse(editor.snapshot().canRedo)
        assertEquals("Hello Nokia!", editor.snapshot().text)
    }

    // Scenario 13: Pointer accuracy after scrolling
    @Test
    fun scenario13_pointerAccuracyAfterScrolling() {
        val candTop = BrowserFocusCandidate(1, "A", "Top Link", "https://example.com/top", 0.3f, 0.2f, 0.4f, 0.12f)
        val candMid = BrowserFocusCandidate(2, "A", "Mid Link", "https://example.com/mid", 0.3f, 0.45f, 0.4f, 0.12f)
        NokiaBrowserFacade.updateDomFocusCandidates(listOf(candTop, candMid))

        NokiaBrowserFacade.setPointerMode(true)
        val before = NokiaBrowserFacade.pointerState.value
        assertTrue(before.isVisible)

        // Move pointer onto mid link
        repeat(3) { NokiaBrowserFacade.movePointer(S40Key.DPAD_DOWN) }
        val px = NokiaBrowserFacade.pointerState.value.normX
        val py = NokiaBrowserFacade.pointerState.value.normY

        // Simulate DOM candidates shifted by viewport scroll
        val scrolledMid = candMid.copy(normY = 0.05f)
        val newUnderPointer = BrowserFocusCandidate(3, "A", "Footer Link", "https://example.com/footer", 0.2f, py - 0.04f, 0.6f, 0.12f)
        NokiaBrowserFacade.updateDomFocusCandidates(listOf(scrolledMid, newUnderPointer))
        NokiaBrowserFacade.onViewportScrolled()

        val after = NokiaBrowserFacade.pointerState.value
        // Normalized pointer coords remain predictable (not reset) while hovered node updates
        assertEquals(px, after.normX, 0.001f)
        assertEquals(py, after.normY, 0.001f)
        assertEquals(3, after.hoveredNodeId)
        assertEquals("https://example.com/footer", after.hoveredHref)
    }

    // Scenario 14: Browser navigation while selection is active (strictly separated states)
    @Test
    fun scenario14_browserNavigationWhileSelectionActive() {
        NokiaBrowserFacade.updateSelectionAndCaretState(
            hasSelection = true,
            selectedText = "Important article excerpt",
            isEditableFocused = false,
            focusedLinkHref = "https://example.com/article"
        )
        assertEquals(BrowserInteractionMode.TEXT_SELECTION, NokiaBrowserFacade.interactionMode.value)

        // Enabling pointer mode does not erase active selection text
        NokiaBrowserFacade.setPointerMode(true)
        assertEquals(BrowserInteractionMode.POINTER, NokiaBrowserFacade.interactionMode.value)
        assertTrue(NokiaBrowserFacade.selectionState.value.hasSelection)
        assertEquals("Important article excerpt", NokiaBrowserFacade.selectionState.value.selectedText)

        // Disabling pointer mode restores TEXT_SELECTION mode cleanly
        NokiaBrowserFacade.setPointerMode(false)
        assertEquals(BrowserInteractionMode.TEXT_SELECTION, NokiaBrowserFacade.interactionMode.value)

        // Moving page scroll key stays distinct from selection state
        val scrollCmd = NokiaBrowserFacade.dispatchPageKey(S40Key.DPAD_DOWN, false, 0)
        assertNotEquals(BrowserCommandType.NONE, scrollCmd.type)
        assertEquals("Important article excerpt", NokiaBrowserFacade.selectionState.value.selectedText)
    }

    // Scenario 15: Keyboard-only operation & contextual Options visibility rules
    @Test
    fun scenario15_contextualOptionsMenuVisibilityRules() {
        val editor = NokiaTextEditor("Hello world")
        // No selection + empty clipboard: Copy, Cut, Delete, Paste must all be hidden
        val optsEmpty = buildTextEditorOptions(
            state = editor.snapshot(),
            clipboardHasText = false,
            allowShare = true
        ).map { it.id }
        assertTrue(TextEditorOptionId.SELECT in optsEmpty)
        assertTrue(TextEditorOptionId.SELECT_ALL in optsEmpty)
        assertFalse(TextEditorOptionId.COPY in optsEmpty)
        assertFalse(TextEditorOptionId.CUT in optsEmpty)
        assertFalse(TextEditorOptionId.DELETE in optsEmpty)
        assertFalse(TextEditorOptionId.PASTE in optsEmpty)
        assertTrue(TextEditorOptionId.SHARE in optsEmpty)

        // Select word + populate clipboard: Copy, Cut, Delete, Paste appear
        editor.moveLeft(false)
        editor.selectWordAtCaret()
        NokiaClipboard.copyText("paste-me")
        val optsSelected = buildTextEditorOptions(
            state = editor.snapshot(),
            clipboardHasText = NokiaClipboard.hasText(),
            allowShare = true
        ).map { it.id }
        assertTrue(TextEditorOptionId.COPY in optsSelected)
        assertTrue(TextEditorOptionId.CUT in optsSelected)
        assertTrue(TextEditorOptionId.DELETE in optsSelected)
        assertTrue(TextEditorOptionId.PASTE in optsSelected)

        // Sensitive field hides Share
        val optsSensitive = buildTextEditorOptions(
            state = editor.snapshot(),
            clipboardHasText = false,
            allowShare = true,
            isSensitive = true
        ).map { it.id }
        assertFalse(TextEditorOptionId.SHARE in optsSensitive)
    }

    // Scenario 16: Android clipboard interoperability via ClipboardManager
    @Test
    fun scenario16_androidClipboardInteroperability() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sysMgr = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val androidBackend = AndroidClipboardBackend(context)
        NokiaClipboard.setBackend(androidBackend)

        // Write from NokiaClipboard -> readable from system ClipboardManager
        assertTrue(NokiaClipboard.copyText("Hello Android नमस्ते", isSensitive = true).isSuccess)
        assertTrue(sysMgr.hasPrimaryClip())
        val clip = sysMgr.primaryClip!!
        assertEquals("Hello Android नमस्ते", clip.getItemAt(0).text.toString())
        assertTrue(clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true)

        // Write from another app into ClipboardManager -> readable from NokiaClipboard
        val externalClip = ClipData.newPlainText("External", "FromOtherApp").apply {
            description.extras = PersistableBundle()
        }
        sysMgr.setPrimaryClip(externalClip)
        val readRes = NokiaClipboard.readText()
        assertTrue(readRes.isSuccess)
        assertEquals("FromOtherApp", readRes.text)

        // Clear propagates cleanly
        assertTrue(NokiaClipboard.clear().isSuccess)
        assertFalse(NokiaClipboard.hasText())
    }

    // Scenario 17: Portable in-memory / Linux-parity backend avoids redundant writes
    @Test
    fun scenario17_redundantWriteSuppressionAndClear() {
        assertTrue(NokiaClipboard.copyText("Same text").isSuccess)
        assertEquals(1, memoryBackend.writeCount)

        // Duplicate identical write suppressed
        assertTrue(NokiaClipboard.copyText("Same text").isSuccess)
        assertEquals(1, memoryBackend.writeCount)

        // Changing sensitivity triggers a real write
        assertTrue(NokiaClipboard.copyText("Same text", isSensitive = true).isSuccess)
        assertEquals(2, memoryBackend.writeCount)

        assertTrue(NokiaClipboard.clear().isSuccess)
        assertEquals(ClipboardStatus.EMPTY, NokiaClipboard.readText().status)
    }

    // Scenario 18: Invalid or denied clipboard operations
    @Test
    fun scenario18_invalidOrDeniedClipboardOperations() {
        // Unsafe URL schemes rejected
        assertEquals(ClipboardStatus.INVALID_ARGUMENT, NokiaClipboard.copyUrl("javascript:alert(1)").status)
        assertEquals(ClipboardStatus.INVALID_ARGUMENT, NokiaClipboard.copyUrl("data:text/html,hi").status)
        assertEquals(ClipboardStatus.INVALID_ARGUMENT, NokiaClipboard.copyUrl("file:///etc/passwd").status)

        // Backend denial is surfaced honestly (never faked as OK)
        memoryBackend.failNextWith = ClipboardStatus.DENIED
        assertEquals(ClipboardStatus.DENIED, NokiaClipboard.copyText("secret").status)

        // Browser policy rejects insecure context, missing activation, and missing read permission
        assertEquals(
            ClipboardStatus.DENIED,
            BrowserClipboardPolicy.writeTextFromPage("http://insecure.example.com", "hi", hasUserActivation = true).status
        )
        assertEquals(
            ClipboardStatus.DENIED,
            BrowserClipboardPolicy.writeTextFromPage("https://secure.example.com", "hi", hasUserActivation = false).status
        )
        NokiaClipboard.copyText("private-note")
        assertEquals(
            ClipboardStatus.DENIED,
            BrowserClipboardPolicy.readTextForPage("https://secure.example.com", hasUserActivation = true).status
        )
        BrowserClipboardPolicy.grantReadPermission("https://secure.example.com/page")
        assertTrue(
            BrowserClipboardPolicy.readTextForPage("https://secure.example.com/other", hasUserActivation = true).isSuccess
        )
        BrowserClipboardPolicy.revokeReadPermission("https://secure.example.com")
        assertEquals(
            ClipboardStatus.DENIED,
            BrowserClipboardPolicy.readTextForPage("https://secure.example.com/other", hasUserActivation = true).status
        )
    }

    // Scenario 19: Browser Web Share policy enforcement & provider delegation
    @Test
    fun scenario19_browserSharePolicyAndProvider() {
        val captured = mutableListOf<ShareRequest>()
        NokiaShare.setProvider(object : NokiaShareProvider {
            override fun isSupported(): Boolean = true
            override fun share(request: ShareRequest): ShareResult {
                captured.add(request)
                return ShareResult(ShareStatus.OK, "Shared")
            }
        })

        // Blocked without user activation or on HTTP
        assertEquals(
            ShareStatus.ERROR,
            BrowserClipboardPolicy.shareFromPage("https://example.com", "T", "", "https://example.com", false).status
        )
        assertEquals(
            ShareStatus.ERROR,
            BrowserClipboardPolicy.shareFromPage("http://example.com", "T", "", "https://example.com", true).status
        )
        assertEquals(
            ShareStatus.INVALID_URL,
            BrowserClipboardPolicy.shareFromPage("https://example.com", "T", "", "javascript:void(0)", true).status
        )
        assertTrue(captured.isEmpty())

        val ok = BrowserClipboardPolicy.shareFromPage("https://example.com", "Nokia", "", "https://example.com/s40", true)
        assertTrue(ok.isSuccess)
        assertEquals(1, captured.size)
        assertEquals("https://example.com/s40", captured[0].url)
    }

    // Scenario 20: Accessibility config clamping, announcements & non-blocking fallback
    @Test
    fun scenario20_accessibilityConfigAndNonBlockingAnnouncements() {
        val provider = NoOpAccessibilityProvider()
        NokiaAccessibility.setProvider(provider)

        val settings = S40Settings(
            a11yHighContrastFocus = true,
            a11ySelectionHighlight = true,
            a11yPointerSpeed = 9.0f,
            a11yLongPressMs = 50L,
            a11yKeyRepeatMs = 999L,
            a11yAnnouncements = true,
            a11yTtsEnabled = false
        )
        val cfg = AccessibilityConfig.fromSettings(settings)
        NokiaAccessibility.updateConfig(cfg)

        assertEquals(3.0f, NokiaAccessibility.config.value.pointerSpeed, 0.001f)
        assertEquals(250L, NokiaAccessibility.config.value.longPressMs)
        assertEquals(300L, NokiaAccessibility.config.value.keyRepeatMs)

        NokiaAccessibility.announce("Selection mode on", AnnouncementPriority.ASSERTIVE)
        assertEquals("Selection mode on", NokiaAccessibility.lastAnnouncement.value)
        assertEquals(listOf("Selection mode on"), provider.recordedAnnouncements)

        // When announcements are disabled, provider is not spammed
        NokiaAccessibility.updateConfig(cfg.copy(announcementsEnabled = false))
        NokiaAccessibility.announce("Muted message")
        assertEquals(1, provider.recordedAnnouncements.size)
    }

    // Scenario 21: S40TextEditorField uses zero-width caret overlay (never inserts '▏' glyph gap)
    @Test
    fun scenario21_textEditorFieldZeroGapOverlayCaret() {
        composeRule.setContent {
            S40TextEditorField(
                state = TextEditorState(
                    text = "HelloWorld",
                    caret = 5,
                    anchor = 5
                ),
                label = "Message",
                placeholder = "Type message...",
                theme = S40ThemePreset.GRAPHITE_SILVER,
                focused = true
            )
        }
        composeRule.onNodeWithText("HelloWorld").assertIsDisplayed()
        composeRule.onNodeWithText("Hello\u258FWorld").assertDoesNotExist()
        composeRule.onNodeWithText("Hello|World").assertDoesNotExist()
    }
}
