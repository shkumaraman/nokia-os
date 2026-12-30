package com.example

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.browser.BrowserClipboardPolicy
import com.example.browser.NokiaBrowserFacade
import com.example.engine.BootCrashManager
import com.example.model.S40Key
import com.example.model.S40Screen
import com.example.viewmodel.S40ViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class BrowserUcArrowTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        BootCrashManager.clearCrashState(app)
        NokiaBrowserFacade.clearFocus()
        NokiaBrowserFacade.setPointerMode(false)
    }

    @After
    fun tearDown() {
        NokiaBrowserFacade.clearFocus()
        NokiaBrowserFacade.setPointerMode(false)
    }

    @Test
    fun browserStartsWithUcArrowEnabledAndMovesWithoutDisablingOnBack() {
        val vm = S40ViewModel(app)
        shadowOf(Looper.getMainLooper()).idleFor(80, TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(S40Screen.WebBrowserView("https://www.google.com"))
        assertTrue("UC arrow cursor should be active by default", NokiaBrowserFacade.pointerState.value.isVisible)

        val startX = NokiaBrowserFacade.pointerState.value.normX
        val startY = NokiaBrowserFacade.pointerState.value.normY
        val inspectBefore = vm.browserInspectPointerEvent.value

        vm.onKeyPress(S40Key.DPAD_DOWN)
        vm.onKeyPress(S40Key.DPAD_RIGHT)
        val moved = NokiaBrowserFacade.pointerState.value
        assertTrue("Arrow should move down", moved.normY > startY)
        assertTrue("Arrow should move right", moved.normX > startX)
        assertTrue("Moving arrow should inspect element under tip", vm.browserInspectPointerEvent.value > inspectBefore)

        // Pressing Back should navigate back rather than killing arrow cursor mode
        NokiaBrowserFacade.onNavigationUpdate(url = "https://www.google.com/search?q=nokia", isLoading = false, canGoBack = true)
        val backBefore = vm.browserBackEvent.value
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertEquals(backBefore + 1, vm.browserBackEvent.value)
        assertTrue("Arrow cursor must stay active after Back", NokiaBrowserFacade.pointerState.value.isVisible)
    }

    @Test
    fun dynamicSuggestionHoverRectAndKeyupDispatchWork() {
        NokiaBrowserFacade.setPointerMode(true)
        NokiaBrowserFacade.updatePointerHoverFromDom(
            tag = "DIV",
            label = "nokia 112 price",
            href = "",
            isEditable = false,
            rectX = 0.08f,
            rectY = 0.42f,
            rectW = 0.84f,
            rectH = 0.07f
        )
        val ptr = NokiaBrowserFacade.pointerState.value
        assertEquals("nokia 112 price", ptr.hoveredLabel)
        assertTrue(ptr.hasHoveredRect)
        assertFalse(ptr.hoveredIsEditable)

        val inspectJs = BrowserClipboardPolicy.jsInspectAtNormalized(0.5f, 0.45f)
        assertTrue(inspectJs.contains("""role="option""""))
        assertTrue(inspectJs.contains(".sbct"))

        val pasteJs = BrowserClipboardPolicy.jsPasteIntoFocusedEditable("nokia")
        assertTrue(pasteJs.contains("keyup"))
        assertTrue(pasteJs.contains("getOwnPropertyDescriptor"))
    }

    @Test
    fun windowsStyleCursorStatesAndExtendedDomSelectorsWork() {
        assertEquals(
            com.example.browser.BrowserCursorKind.LOADING_SPINNER,
            NokiaBrowserFacade.resolveCursorKind(
                isLoading = true,
                pointer = com.example.browser.BrowserPointerState(isVisible = true, hoveredIsEditable = true, hoveredIsInteractive = true)
            )
        )
        assertEquals(
            com.example.browser.BrowserCursorKind.TEXT_IBEAM,
            NokiaBrowserFacade.resolveCursorKind(
                isLoading = false,
                pointer = com.example.browser.BrowserPointerState(isVisible = true, hoveredIsEditable = true)
            )
        )
        assertEquals(
            com.example.browser.BrowserCursorKind.HAND_POINTER,
            NokiaBrowserFacade.resolveCursorKind(
                isLoading = false,
                pointer = com.example.browser.BrowserPointerState(isVisible = true, hoveredIsInteractive = true)
            )
        )
        assertEquals(
            com.example.browser.BrowserCursorKind.ARROW,
            NokiaBrowserFacade.resolveCursorKind(
                isLoading = false,
                pointer = com.example.browser.BrowserPointerState(isVisible = true)
            )
        )

        val inspectJs = BrowserClipboardPolicy.jsInspectAtNormalized(0.5f, 0.5f)
        assertTrue(inspectJs.contains("elementsFromPoint"))
        assertTrue(inspectJs.contains("""role="searchbox""""))
        assertTrue(inspectJs.contains("""contenteditable="plaintext-only""""))
        assertTrue(inspectJs.contains("getComputedStyle"))
        assertTrue(inspectJs.contains("interactive:isInteractive"))
        assertTrue(inspectJs.contains("topAction"))
        assertTrue(inspectJs.contains("__nokiaLastEditable"))

        val focusJs = BrowserClipboardPolicy.jsFocusEditableDirect(-1, 0.5f, 0.4f)
        assertTrue(focusJs.contains("elementsFromPoint"))
        assertTrue(focusJs.contains("__nokiaLastEditable"))

        val setJs = BrowserClipboardPolicy.jsSetFocusedEditableValue("test@gmail.com")
        assertTrue(setJs.contains("window.__nokiaLastEditable"))
        assertTrue(setJs.contains("getOwnPropertyDescriptor"))
    }

    @Test
    fun pointerReachesTightRightEdgeClipsHoverRectAndRoutesAccessibilityViaOsBridge() {
        NokiaBrowserFacade.setPointerSpeed(2.0f)
        NokiaBrowserFacade.setPointerMode(true)
        var lastScrollDx = 0
        repeat(10) {
            val move = NokiaBrowserFacade.movePointer(S40Key.DPAD_RIGHT)
            if (move.scrollDx != 0) lastScrollDx = move.scrollDx
        }
        val rightEdge = NokiaBrowserFacade.pointerState.value
        assertTrue("Pointer should reach near right edge without dead space", rightEdge.normX >= 0.985f)
        assertTrue("Right edge press should trigger horizontal scroll", lastScrollDx > 0)

        // Hover rect extending past viewport right is clipped tightly and giant wrapper boxes are suppressed
        NokiaBrowserFacade.updatePointerHoverFromDom(
            tag = "A",
            label = "Right Edge Action",
            href = "https://example.com/edge",
            isEditable = false,
            rectX = 0.85f,
            rectY = 0.25f,
            rectW = 0.60f,
            rectH = 0.06f
        )
        val clipped = NokiaBrowserFacade.pointerState.value
        assertTrue(clipped.hoveredW <= 0.151f)
        assertTrue(clipped.hasHoveredRect)

        NokiaBrowserFacade.updatePointerHoverFromDom(
            tag = "DIV",
            label = "Container",
            href = "",
            isEditable = false,
            rectX = 0.02f,
            rectY = 0.05f,
            rectW = 0.95f,
            rectH = 0.70f
        )
        assertFalse(NokiaBrowserFacade.pointerState.value.hasHoveredRect)

        val inspectJs = BrowserClipboardPolicy.jsInspectAtNormalized(0.95f, 0.5f)
        assertTrue(inspectJs.contains("Math.min(vw,r.right)"))

        // Accessibility routes clamping and gating through NokiaNativeBridge / NokiaOS core
        val clamped = com.example.nativeos.NokiaNativeBridge.syncAccessibilityConfig(
            com.example.accessibility.AccessibilityConfig(
                highContrastFocus = true,
                pointerSpeed = 9.0f,
                announcementsEnabled = true,
                ttsEnabled = false
            )
        )
        assertEquals(3.0f, clamped.pointerSpeed, 0.001f)
        assertTrue(com.example.nativeos.NokiaNativeBridge.a11yShouldAnnounce("Pointer active"))
        assertFalse(com.example.nativeos.NokiaNativeBridge.a11yShouldSpeak("Pointer active"))
        assertTrue(com.example.accessibility.NokiaAccessibility.osStatusSummary().contains("HC/Ann/NoTTS/3.0x"))
    }
}
