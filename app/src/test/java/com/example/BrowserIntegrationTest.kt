package com.example

import com.example.browser.BrowserAddressEditorState
import com.example.browser.BrowserCommandType
import com.example.browser.BrowserFocusCandidate
import com.example.browser.BrowserInputAdapter
import com.example.browser.NokiaBrowserFacade
import com.example.engine.S40Settings
import com.example.engine.TextInputMode
import com.example.model.S40Key
import com.example.model.S40Language
import com.example.model.S40Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BrowserIntegrationTest {

    @Test
    fun classicS40SoftkeysAndNumericShortcutsMapCorrectly() {
        assertEquals("Options", S40Screen.WebBrowserView().leftSoftLabel)
        assertEquals("Back", S40Screen.WebBrowserView().rightSoftLabel)
        assertEquals("Open", S40Screen.WebBrowserView().centerSoftLabel)

        assertEquals(
            BrowserCommandType.OPEN_OPTIONS,
            NokiaBrowserFacade.dispatchPageKey(S40Key.SOFT_LEFT, isLongPress = false, repeatTicks = 0).type
        )
        assertEquals(
            BrowserCommandType.GO_BACK,
            NokiaBrowserFacade.dispatchPageKey(S40Key.SOFT_RIGHT, isLongPress = false, repeatTicks = 0).type
        )
        assertEquals(
            BrowserCommandType.ACTIVATE_FOCUSED,
            NokiaBrowserFacade.dispatchPageKey(S40Key.SELECT, isLongPress = false, repeatTicks = 0).type
        )
        assertEquals(
            BrowserCommandType.OPEN_URL_BAR,
            NokiaBrowserFacade.dispatchPageKey(S40Key.NUM_0, isLongPress = false, repeatTicks = 0).type
        )
        assertEquals(
            BrowserCommandType.ZOOM_OUT,
            NokiaBrowserFacade.dispatchPageKey(S40Key.STAR, isLongPress = false, repeatTicks = 0).type
        )
        assertEquals(
            BrowserCommandType.ZOOM_IN,
            NokiaBrowserFacade.dispatchPageKey(S40Key.HASH, isLongPress = false, repeatTicks = 0).type
        )
    }

    @Test
    fun longPressScrollAcceleratesAndFocusPreservesAcrossDomRefresh() {
        NokiaBrowserFacade.clearFocus()
        NokiaBrowserFacade.setPointerMode(false)
        val firstPass = listOf(
            BrowserFocusCandidate(1, "A", "News", "https://example.com/news", 0.1f, 0.1f, 0.4f, 0.1f),
            BrowserFocusCandidate(2, "A", "Sports", "https://example.com/sports", 0.1f, 0.3f, 0.4f, 0.1f)
        )
        NokiaBrowserFacade.updateDomFocusCandidates(firstPass)
        assertEquals("News", NokiaBrowserFacade.focusHighlight.value.label)

        // Simulate DOM refresh where nodeId shifted from 1 -> 10 while href stayed identical
        val refreshedPass = listOf(
            BrowserFocusCandidate(9, "A", "Home", "https://example.com/", 0.1f, 0.02f, 0.4f, 0.06f),
            BrowserFocusCandidate(10, "A", "News", "https://example.com/news", 0.1f, 0.12f, 0.4f, 0.1f)
        )
        NokiaBrowserFacade.updateDomFocusCandidates(refreshedPass)
        assertEquals(10, NokiaBrowserFacade.focusHighlight.value.nodeId)
        assertEquals("News", NokiaBrowserFacade.focusHighlight.value.label)

        val shortScroll = NokiaBrowserFacade.dispatchPageKey(S40Key.DPAD_DOWN, isLongPress = false, repeatTicks = 0)
        val longScroll = NokiaBrowserFacade.dispatchPageKey(S40Key.DPAD_DOWN, isLongPress = true, repeatTicks = 4)
        assertEquals(BrowserCommandType.SCROLL_BY, shortScroll.type)
        assertEquals(BrowserCommandType.SCROLL_BY, longScroll.type)
        assertTrue(longScroll.scrollDy > shortScroll.scrollDy)
    }

    @Test
    fun urlNormalizationEnforcesHttpsAndBlocksDangerousSchemes() {
        val settings = S40Settings(configTlsRequired = true, browserSearchEngine = "DuckDuckGo")
        assertEquals("https://nokia.com", NokiaBrowserFacade.normalizeInput("nokia.com", settings))
        assertEquals("https://example.org/test", NokiaBrowserFacade.normalizeInput("http://example.org/test", settings))
        assertEquals(settings.browserHome, NokiaBrowserFacade.normalizeInput("javascript:alert(1)", settings))
        assertEquals(settings.browserHome, NokiaBrowserFacade.normalizeInput("file:///etc/passwd", settings))
        assertEquals(settings.browserHome, NokiaBrowserFacade.normalizeInput("data:text/html,hi", settings))
        assertEquals(
            "https://duckduckgo.com/?q=feature%20phone",
            NokiaBrowserFacade.normalizeInput("feature phone", settings)
        )
    }

    @Test
    fun lowRamTabLifecycleSuspendsInactiveRenderers() {
        val t2 = NokiaBrowserFacade.openNewTab("https://en.wikipedia.org", lowRamMode = true)
        val tabsAfterOpen = NokiaBrowserFacade.tabs.value
        assertTrue(tabsAfterOpen.size <= 2)
        assertEquals(1, tabsAfterOpen.count { it.isActive && it.hasLiveRenderer })
        assertTrue(tabsAfterOpen.filterNot { it.tabId == t2.tabId }.all { !it.hasLiveRenderer })
    }

    @Test
    fun physicalKeypadUrlEditorSupportsMultiTapDotAndModeCycling() {
        val adapter = BrowserInputAdapter()
        var state = BrowserAddressEditorState(text = "", inputMode = TextInputMode.ABC_LOWER)

        // Tap 2 twice quickly -> 'b', wait -> tap 3 -> 'd', tap * -> '.', tap 2 -> 'a'
        state = adapter.handleAddressKey(state, S40Key.NUM_2, S40Language.EN, nowMs = 1000L)
        state = adapter.handleAddressKey(state, S40Key.NUM_2, S40Language.EN, nowMs = 1200L)
        state = adapter.handleAddressKey(state, S40Key.NUM_3, S40Language.EN, nowMs = 1400L)
        state = adapter.handleAddressKey(state, S40Key.STAR, S40Language.EN, nowMs = 1600L)
        state = adapter.handleAddressKey(state, S40Key.NUM_2, S40Language.EN, nowMs = 1800L)
        assertEquals("bd.a", state.text)

        // Backspace deletes last char cleanly
        state = adapter.backspace(state)
        assertEquals("bd.", state.text)

        // '#' switches input mode cleanly without needing touchscreen
        val prevMode = state.inputMode
        state = adapter.handleAddressKey(state, S40Key.HASH, S40Language.EN, nowMs = 2000L)
        assertFalse(state.inputMode == prevMode)
    }
}
