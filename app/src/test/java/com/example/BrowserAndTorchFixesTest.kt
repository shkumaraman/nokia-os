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
        assertEquals("nokia s40", vm.browserInjectTextEvent.value?.second)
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
    fun gmailWebViewMailAppModeAndNokiaOsMailHelpersWork() {
        val composeUrl = com.example.nativeos.NokiaNativeBridge.composeGmailUrl(
            to = "friend@gmail.com",
            subject = "Hello Nokia",
            body = "Sent from 112FE"
        )
        assertTrue(composeUrl.startsWith("https://mail.google.com/mail/?view=cm&fs=1"))
        assertTrue(composeUrl.contains("to=friend%40gmail.com"))
        assertTrue(composeUrl.contains("su=Hello%20Nokia"))
        assertTrue(composeUrl.contains("body=Sent%20from%20112FE"))
        assertTrue(com.example.nativeos.NokiaNativeBridge.isGmailComposeUrl(composeUrl))
        assertTrue(com.example.nativeos.NokiaNativeBridge.isTrustedGmailUrl(composeUrl))
        assertTrue(com.example.nativeos.NokiaNativeBridge.isGoogleSignInUrl("https://accounts.google.com/v3/signin"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.isTrustedGmailUrl("http://mail.google.com/"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.isTrustedGmailUrl("https://evil.example.com/mail.google.com"))

        assertTrue(com.example.nativeos.NokiaNativeBridge.hasGoogleSessionCookie("SID=abc123; HSID=xyz"))
        assertTrue(com.example.nativeos.NokiaNativeBridge.hasGoogleSessionCookie("__Secure-1PSID=tok; Path=/"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.hasGoogleSessionCookie("NID=only; CONSENT=YES+"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.hasGoogleSessionCookie(""))

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        vm.openGmailInbox()
        val mailView = vm.currentScreen.value as com.example.model.S40Screen.WebBrowserView
        assertTrue(mailView.isMailApp)
        assertEquals("https://mail.google.com/", mailView.initialUrl)

        // Pressing UP inside Gmail WebView must not focus a browser URL bar
        vm.updateBrowserScrollY(0)
        com.example.browser.NokiaBrowserFacade.setUrlBarFocused(false)
        vm.handleBrowserPageKey(S40Key.DPAD_UP, isLongPress = false, repeatTicks = 0)
        assertFalse(vm.browserUrlBarFocused.value)

        // Password field inside Google Sign-In masks input
        vm.openBrowserEditableInputDialog("Enter your password")
        assertTrue(vm.dialog.value?.isPassword == true)
        vm.dismissDialog()

        // Share EMAIL routes to Gmail Compose WebView when online with no attachment
        vm.setSetting("mobile_data_enabled", "true")
        vm.setSetting("flight_mode", "false")
        val deadline1 = System.currentTimeMillis() + 2000L
        while ((!vm.settings.value.mobileDataEnabled || vm.settings.value.flightMode) && System.currentTimeMillis() < deadline1) {
            shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.MILLISECONDS)
        }
        com.example.platform.NokiaShare.shareText("Meet at 6pm", title = "Plan")
        vm.executeShareTarget(com.example.platform.ShareTarget.EMAIL)
        val sharedCompose = vm.currentScreen.value as com.example.model.S40Screen.WebBrowserView
        assertTrue(sharedCompose.isMailApp)
        assertTrue(sharedCompose.initialUrl.contains("view=cm"))

        // Offline fallback routes Share EMAIL to local MessageCompose("EMAIL")
        vm.setSetting("mobile_data_enabled", "false")
        val deadline2 = System.currentTimeMillis() + 2000L
        while (vm.settings.value.mobileDataEnabled && System.currentTimeMillis() < deadline2) {
            shadowOf(Looper.getMainLooper()).idleFor(30, TimeUnit.MILLISECONDS)
        }
        com.example.platform.NokiaShare.shareText("Offline draft", title = "Note")
        vm.executeShareTarget(com.example.platform.ShareTarget.EMAIL)
        val offlineCompose = vm.currentScreen.value as com.example.model.S40Screen.MessageCompose
        assertEquals("EMAIL", offlineCompose.type)
    }

    @Test
    fun noImeWebViewBlocksSystemKeyboardAndMailAppHasNoHeader() {
        val webView = com.example.browser.ui.NoImeWebView(app)
        assertFalse("WebView must never report itself as an Android text editor", webView.onCheckIsTextEditor())
        assertNull("WebView must return null InputConnection so phone keyboard never opens", webView.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
        assertFalse(webView.isFocusableInTouchMode)

        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        vm.skipBoot()
        shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)

        vm.openGmailInbox()
        vm.onKeyPress(S40Key.NUM_0)
        assertTrue(
            "Pressing 0 inside Gmail must keep fullscreen Gmail active instead of opening browser URL bar",
            vm.currentScreen.value is com.example.model.S40Screen.WebBrowserView &&
                (vm.currentScreen.value as com.example.model.S40Screen.WebBrowserView).isMailApp
        )
        assertTrue(com.example.browser.NokiaBrowserFacade.openMailApp("https://mail.google.com/"))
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
