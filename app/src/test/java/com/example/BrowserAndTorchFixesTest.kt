package com.example

import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.browser.ui.decodeJsJsonString
import com.example.browser.ui.parseFocusCandidatesJson
import com.example.engine.BootCrashManager
import com.example.model.S40Key
import com.example.platform.S40FilePicker
import com.example.platform.S40PickKind
import com.example.viewmodel.S40ViewModel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrowserAndTorchFixesTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
    }

    @Test
    fun dpadUpHoldTogglesTorchOncePerHoldAndRearmsOnRelease() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        assertFalse("Torch should start OFF", vm.torchEnabled.value)

        // First hold: toggles ON once and ignores repeat ticks & duplicate non-repeat calls
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = false)
        assertTrue("First hold should turn torch ON", vm.torchEnabled.value)

        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = true)
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = true)
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = false)
        assertTrue("Repeated hold ticks must NOT oscillate torch OFF", vm.torchEnabled.value)

        // Release re-arms torch hold latch
        vm.onKeyRelease(S40Key.DPAD_UP)
        assertTrue("Releasing key should not toggle torch", vm.torchEnabled.value)

        // Second hold: toggles OFF once and ignores repeat ticks
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = false)
        assertFalse("Second hold should turn torch OFF", vm.torchEnabled.value)

        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = true)
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = false)
        assertFalse("Repeated hold ticks must NOT oscillate torch ON", vm.torchEnabled.value)
    }

    @Test
    fun filePickerMimeTypesCoverAllCategories() {
        assertArrayEquals(arrayOf("*/*"), S40FilePicker.mimeTypesFor(S40PickKind.ALL))
        assertArrayEquals(arrayOf("image/*"), S40FilePicker.mimeTypesFor(S40PickKind.IMAGE))
        assertArrayEquals(arrayOf("video/*"), S40FilePicker.mimeTypesFor(S40PickKind.VIDEO))
        assertArrayEquals(arrayOf("image/*", "video/*"), S40FilePicker.mimeTypesFor(S40PickKind.MEDIA))
        assertArrayEquals(arrayOf("audio/*"), S40FilePicker.mimeTypesFor(S40PickKind.AUDIO))
        assertTrue(S40FilePicker.mimeTypesFor(S40PickKind.JAVA_APP).contains("application/java-archive"))
        assertTrue(S40FilePicker.mimeTypesFor(S40PickKind.DOCUMENT).contains("application/pdf"))
    }

    @Test
    fun browserAcceptTypesResolveExtensionsAndMixedLists() {
        assertArrayEquals(arrayOf("*/*"), S40FilePicker.resolveBrowserAcceptTypes(null))
        assertArrayEquals(arrayOf("*/*"), S40FilePicker.resolveBrowserAcceptTypes(emptyArray()))
        assertArrayEquals(arrayOf("*/*"), S40FilePicker.resolveBrowserAcceptTypes(arrayOf("   ")))

        val jarAndJad = S40FilePicker.resolveBrowserAcceptTypes(arrayOf(".jar, .jad"))
        assertArrayEquals(
            arrayOf("application/java-archive", "text/vnd.sun.j2me.app-descriptor"),
            jarAndJad
        )

        val mediaAndDoc = S40FilePicker.resolveBrowserAcceptTypes(arrayOf("image/*", "video/mp4", ".pdf"))
        assertArrayEquals(
            arrayOf("image/*", "video/mp4", "application/pdf"),
            mediaAndDoc
        )

        assertTrue(S40FilePicker.shouldUsePhotoPicker(arrayOf("image/*", "video/mp4")))
        assertFalse(S40FilePicker.shouldUsePhotoPicker(arrayOf("image/*", "application/pdf")))
        assertFalse(S40FilePicker.shouldUsePhotoPicker(arrayOf("*/*")))
    }

    @Test
    fun parseFileChooserResultHandlesCancelSingleAndMulti() {
        assertNull(S40FilePicker.parseFileChooserResult(Activity.RESULT_CANCELED, Intent()))
        assertNull(S40FilePicker.parseFileChooserResult(Activity.RESULT_OK, null))

        val singleUri = Uri.parse("content://example.provider/photo.jpg")
        val singleIntent = Intent().apply { data = singleUri }
        assertArrayEquals(
            arrayOf(singleUri),
            S40FilePicker.parseFileChooserResult(Activity.RESULT_OK, singleIntent)
        )

        val uri1 = Uri.parse("content://example.provider/doc1.pdf")
        val uri2 = Uri.parse("content://example.provider/doc2.pdf")
        val clip = ClipData.newUri(app.contentResolver, "files", uri1).apply {
            addItem(ClipData.Item(uri2))
        }
        val multiIntent = Intent().apply { clipData = clip }
        assertArrayEquals(
            arrayOf(uri1, uri2),
            S40FilePicker.parseFileChooserResult(Activity.RESULT_OK, multiIntent)
        )
    }

    @Test
    fun parseFocusCandidatesJsonDecodesEscapedStringsAndUnicode() {
        assertNull(decodeJsJsonString("null"))
        assertNull(decodeJsJsonString(null))

        val raw = "\"[{\\\"id\\\":7,\\\"tag\\\":\\\"A\\\",\\\"label\\\":\\\"Line1\\\\n\\\\\\\"Quoted\\\\\\\" \\\\u0928\\\\u092e\\\\u0938\\\\u094d\\\\u0924\\\\u0947\\\",\\\"href\\\":\\\"https://example.org/docs\\\",\\\"x\\\":0.1,\\\"y\\\":0.2,\\\"w\\\":0.5,\\\"h\\\":0.08,\\\"edit\\\":false}]\""
        val parsed = parseFocusCandidatesJson(raw)
        assertEquals(1, parsed.size)
        val first = parsed[0]
        assertEquals(7, first.nodeId)
        assertEquals("A", first.tagName)
        assertEquals("Line1\n\"Quoted\" नमस्ते", first.label)
        assertEquals("https://example.org/docs", first.href)
        assertFalse(first.isEditable)
    }

    @Test
    fun customWallpaperSettingsAndDisplayLabelWork() {
        val defaultSettings = com.example.engine.S40Settings.fromMap(emptyMap())
        assertEquals("", defaultSettings.customWallpaperPath)
        assertEquals(defaultSettings.wallpaper.displayName, defaultSettings.wallpaperDisplayLabel)

        val customPath = "/data/user/0/com.example/files/Images/sunset.jpg"
        val customSettings = com.example.engine.S40Settings.fromMap(
            mapOf("custom_wallpaper_path" to customPath)
        )
        assertEquals(customPath, customSettings.customWallpaperPath)
        assertEquals("sunset.jpg", customSettings.wallpaperDisplayLabel)
    }

    @Test
    fun googleSuggestionsParsingAndUrlDetectionWork() {
        assertTrue(com.example.browser.BrowserSearchSuggestions.isLikelyUrl("google.com"))
        assertTrue(com.example.browser.BrowserSearchSuggestions.isLikelyUrl("https://en.wikipedia.org/wiki/Nokia"))
        assertTrue(com.example.browser.BrowserSearchSuggestions.isLikelyUrl("localhost:8080"))
        assertFalse(com.example.browser.BrowserSearchSuggestions.isLikelyUrl("nokia 112 phone"))
        assertFalse(com.example.browser.BrowserSearchSuggestions.isLikelyUrl("weather today"))
        assertFalse(com.example.browser.BrowserSearchSuggestions.isLikelyUrl("hello."))

        val raw = """["nokia",["nokia 112","nokia phone","nokia india","nokia 112"]]"""
        val parsed = com.example.browser.BrowserSearchSuggestions.parseGoogleSuggestionsJson(raw)
        assertEquals(listOf("nokia 112", "nokia phone", "nokia india"), parsed)

        val bookmarks = listOf(
            com.example.data.BookmarkEntity(title = "Nokia Wiki", url = "https://en.wikipedia.org/wiki/Nokia", folder = "Bookmarks"),
            com.example.data.BookmarkEntity(title = "Nokia Search", url = "https://www.google.com/search?q=nokia", folder = "History")
        )
        val combined = com.example.browser.BrowserSearchSuggestions.buildCombinedSuggestions(
            query = "nokia",
            googleSuggestions = parsed,
            bookmarks = bookmarks,
            searchEngineName = "Google",
            homeUrl = "https://www.google.com"
        )
        assertEquals(com.example.browser.SearchSuggestionKind.QUERY_ACTION, combined.first().kind)
        assertEquals("Search Google", combined.first().subtitle)
        assertTrue(combined.any { it.kind == com.example.browser.SearchSuggestionKind.GOOGLE_SUGGEST && it.text == "nokia 112" })
        assertTrue(combined.any { it.kind == com.example.browser.SearchSuggestionKind.BOOKMARK && it.titleOrText() == "Nokia Wiki" })
        assertTrue(combined.any { it.kind == com.example.browser.SearchSuggestionKind.HISTORY })

        val urlSuggestions = com.example.browser.BrowserSearchSuggestions.buildCombinedSuggestions(
            query = "example.com",
            googleSuggestions = emptyList(),
            bookmarks = emptyList(),
            searchEngineName = "Google",
            homeUrl = "https://www.google.com"
        )
        assertEquals(com.example.browser.SearchSuggestionKind.URL_ACTION, urlSuggestions.first().kind)
    }

    private fun com.example.browser.BrowserSuggestionItem.titleOrText(): String = text

    @Test
    fun dpadUpFocusesUrlBarAtTopAndDownReturnsToPage() {
        assertTrue(
            com.example.browser.NokiaBrowserFacade.shouldFocusUrlBarOnUp(
                scrollY = 0,
                commandType = com.example.browser.BrowserCommandType.SCROLL_BY,
                scrollDy = -96,
                hasCandidateAbove = false
            )
        )
        assertFalse(
            com.example.browser.NokiaBrowserFacade.shouldFocusUrlBarOnUp(
                scrollY = 120,
                commandType = com.example.browser.BrowserCommandType.SCROLL_BY,
                scrollDy = -96,
                hasCandidateAbove = false
            )
        )
        assertFalse(
            com.example.browser.NokiaBrowserFacade.shouldFocusUrlBarOnUp(
                scrollY = 0,
                commandType = com.example.browser.BrowserCommandType.FOCUS_NEXT,
                scrollDy = -12,
                hasCandidateAbove = true
            )
        )

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.navigateTo(com.example.model.S40Screen.WebBrowserView("https://www.google.com"))
        vm.updateBrowserScrollY(0)

        com.example.browser.NokiaBrowserFacade.setUrlBarFocused(true)
        assertTrue(vm.browserUrlBarFocused.value)

        // Pressing DOWN returns focus back to the webpage
        vm.handleBrowserPageKey(S40Key.DPAD_DOWN, isLongPress = false, repeatTicks = 0)
        assertFalse(vm.browserUrlBarFocused.value)

        // Pressing SELECT while URL bar is focused opens BrowserAddressBar (Nokia keypad address bar)
        com.example.browser.NokiaBrowserFacade.setUrlBarFocused(true)
        vm.handleBrowserPageKey(S40Key.SELECT, isLongPress = false, repeatTicks = 0)
        assertFalse(vm.browserUrlBarFocused.value)
        assertTrue(vm.currentScreen.value is com.example.model.S40Screen.BrowserAddressBar)
    }

    @Test
    fun editableWebFieldFocusesDirectlyWithoutCustomDialog() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.navigateTo(com.example.model.S40Screen.WebBrowserView("https://www.google.com"))

        com.example.browser.NokiaBrowserFacade.updateDomFocusCandidates(
            listOf(
                com.example.browser.BrowserFocusCandidate(
                    nodeId = 1,
                    tagName = "INPUT",
                    label = "Search",
                    href = "",
                    normX = 0.1f,
                    normY = 0.3f,
                    normW = 0.8f,
                    normH = 0.08f,
                    isEditable = true
                )
            )
        )
        val before = vm.browserFocusInputEvent.value
        vm.handleBrowserPageKey(S40Key.SELECT, isLongPress = false, repeatTicks = 0)
        assertEquals(before + 1, vm.browserFocusInputEvent.value)
        assertNull("Custom text input popup dialog must NOT appear on SELECT before DOM confirms editable", vm.dialog.value)

        // When DOM signals editable element activated, Nokia keypad dialog captures text without Android IME
        vm.openBrowserEditableInputDialog("Search")
        val dlg = vm.dialog.value
        assertTrue(dlg != null && dlg.isInput)
        dlg?.onConfirmText?.invoke("nokia s40")
        assertEquals("nokia s40", vm.browserInjectTextEvent.value.second)
    }

    @Test
    fun hardwareRepeatUpHoldTogglesTorchViaNokiaS40OsCore() {
        com.example.nativeos.NokiaNativeBridge.setTorch(false)
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        assertFalse(vm.torchEnabled.value)
        // Hardware keyboard hold arrives with isRepeat = true when repeat >= 4
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = true)
        assertTrue("Hardware DPAD_UP hold should turn torch ON", vm.torchEnabled.value)
        assertTrue("Nokia S40 OS core torch state must sync ON", com.example.nativeos.NokiaNativeBridge.isTorchOn())

        // Subsequent repeat ticks must not toggle again until release
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = true)
        assertTrue(vm.torchEnabled.value)

        vm.onKeyRelease(S40Key.DPAD_UP)
        vm.onKeyLongPress(S40Key.DPAD_UP, isRepeat = true)
        assertFalse("Second hardware hold should turn torch OFF", vm.torchEnabled.value)
        assertFalse("Nokia S40 OS core torch state must sync OFF", com.example.nativeos.NokiaNativeBridge.isTorchOn())
    }

    @Test
    fun smtpEmailServiceHelpersAndShareEmailRoutingWork() {
        assertEquals(587, com.example.nativeos.NokiaNativeBridge.mailDefaultPort(com.example.nativeos.NokiaNativeBridge.SMTP_SEC_STARTTLS))
        assertEquals(465, com.example.nativeos.NokiaNativeBridge.mailDefaultPort(com.example.nativeos.NokiaNativeBridge.SMTP_SEC_SSL_TLS))
        assertEquals(25, com.example.nativeos.NokiaNativeBridge.mailDefaultPort(com.example.nativeos.NokiaNativeBridge.SMTP_SEC_NONE))

        assertTrue(com.example.nativeos.NokiaNativeBridge.mailIsValidEmail("friend@example.com"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.mailIsValidEmail("bad\r\nuser@example.com"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.mailIsValidEmail("not-an-email"))
        assertTrue(com.example.nativeos.NokiaNativeBridge.mailIsValidSmtpHost("smtp.example.com"))
        assertTrue(com.example.nativeos.NokiaNativeBridge.mailIsValidSmtpHost("[::1]"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.mailIsValidSmtpHost("[not an ipv6!]"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.mailIsValidSmtpHost("https://smtp.example.com"))
        assertTrue(
            com.example.nativeos.NokiaNativeBridge.mailIsValidSmtpConfig(
                senderEmail = "me@example.com",
                senderName = "Nokia User",
                smtpHost = "smtp.example.com",
                smtpPort = 587
            )
        )
        assertFalse(
            com.example.nativeos.NokiaNativeBridge.mailIsValidSmtpConfig(
                senderEmail = "me@example.com",
                senderName = "Bad\r\nName",
                smtpHost = "smtp.example.com",
                smtpPort = 587
            )
        )
        assertEquals(
            "Hi  Bcc: evil@x.com",
            com.example.nativeos.NokiaNativeBridge.mailSanitizeHeader("Hi\r\nBcc: evil@x.com")
        )
        assertEquals(
            "..dotline\r\nplain\r\n...double",
            com.example.nativeos.NokiaNativeBridge.mailDotStuffBody(".dotline\nplain\r\n..double")
        )
        assertEquals(250, com.example.nativeos.NokiaNativeBridge.mailParseReplyCode("250-PIPELINING"))
        assertEquals(250, com.example.nativeos.NokiaNativeBridge.mailParseReplyCode("250 OK"))
        assertEquals(-1, com.example.nativeos.NokiaNativeBridge.mailParseReplyCode("bad"))

        val rfcMsg = com.example.nativeos.NokiaNativeBridge.mailBuildRfc5322(
            fromEmail = "me@example.com",
            fromName = "Nokia User",
            toEmail = "friend@example.com",
            subject = "Hello\r\nWorld",
            body = ".First line\nSecond",
            dateRfc2822 = "Wed, 30 Dec 2026 06:00:00 +0000"
        )
        assertTrue(rfcMsg.contains("From: \"Nokia User\" <me@example.com>\r\n"))
        assertTrue(rfcMsg.contains("Subject: Hello  World\r\n"))
        assertTrue(rfcMsg.contains("\r\n\r\n..First line\r\nSecond"))

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        // Share EMAIL always routes to native Nokia Mail compose screen
        com.example.platform.NokiaShare.shareText("Meet at 6pm", title = "Plan")
        vm.executeShareTarget(com.example.platform.ShareTarget.EMAIL)
        val sharedCompose = vm.currentScreen.value as com.example.model.S40Screen.MessageCompose
        assertEquals("EMAIL", sharedCompose.type)
        assertEquals("Plan", vm.composeSubject.value)

        // Reply to EMAIL preserves EMAIL type and Re: subject
        vm.replyToMessage(
            com.example.data.MessageEntity(
                folder = "EMAIL",
                senderOrRecipient = "friend@example.com",
                subject = "Meeting",
                body = "See you",
                type = "EMAIL"
            )
        )
        val replyCompose = vm.currentScreen.value as com.example.model.S40Screen.MessageCompose
        assertEquals("EMAIL", replyCompose.type)
        assertEquals("Re: Meeting", vm.composeSubject.value)
        assertEquals("friend@example.com", vm.composeRecipient.value)

        // Password field dialog masks input
        vm.openBrowserEditableInputDialog("Enter your password")
        assertTrue(vm.dialog.value?.isPassword == true)
        vm.dismissDialog()
    }

    @Test
    fun chromiumFacadeReportsUnboundWithoutWebViewAndClearsSafely() {
        assertFalse(
            "Without libnokia_chromium_content.so, Chromium must never report ready",
            com.example.browser.NokiaBrowserFacade.isChromiumContentApiActive
        )
        assertTrue(
            com.example.engine.BrowserEnvironment.engineSummary(app).contains("Chromium")
        )
        // Must never throw even when no Chromium wrapper binary is bundled
        com.example.engine.BrowserEnvironment.clearChromiumData()
    }

    @Test
    fun syncCurrentBrowserUrl_doesNotEmitLoadUrlEvent() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        val initialSeq = vm.browserLoadUrlEvent.value.first
        vm.syncCurrentBrowserUrl("https://www.google.com/search?q=nokia+112")
        assertEquals("https://www.google.com/search?q=nokia+112", vm.browserUrl.value)
        assertEquals("Passive redirect/URL sync must never trigger a WebView reload event", initialSeq, vm.browserLoadUrlEvent.value.first)

        vm.syncCurrentBrowserUrl("https://www.google.com/search?q=nokia+112&sei=abc123")
        assertEquals("https://www.google.com/search?q=nokia+112&sei=abc123", vm.browserUrl.value)
        assertEquals(initialSeq, vm.browserLoadUrlEvent.value.first)

        vm.setBrowserUrl("https://en.wikipedia.org")
        assertEquals("https://en.wikipedia.org", vm.browserUrl.value)
        assertEquals(initialSeq + 1, vm.browserLoadUrlEvent.value.first)
        assertEquals("https://en.wikipedia.org", vm.browserLoadUrlEvent.value.second)
    }
}
