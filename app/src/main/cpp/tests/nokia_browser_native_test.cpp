#include "../browser/backends/chromium/ChromiumContentEngine.hpp"
#include "../browser/backends/chromium/ChromiumMemoryPolicy.hpp"
#include "../browser/include/NokiaBrowserEngine.hpp"
#include "../browser/include/NokiaBrowserFocus.hpp"
#include "../browser/include/NokiaBrowserInput.hpp"

#include <cassert>
#include <iostream>
#include <memory>

int main() {
    using namespace nokia::browser;

    // 1. 512 MB low-memory policy switches preserve sandboxing & site isolation
    const auto mem512 = ChromiumMemoryPolicy::defaultForRamMb(512);
    assert(mem512.maxActiveRenderers == 1);
    assert(mem512.v8HeapLimitMb == 96);
    assert(mem512.bfCacheEntries == 0);
    assert(mem512.purgeInactiveRenderers);

    BrowserSecurityPolicy sec;
    const auto flags = ChromiumMemoryPolicy::buildCommandLineSwitches(mem512, sec);
    bool hasSiteIso = false;
    bool hasSpatial = false;
    bool hasHeapCap = false;
    for (const auto& f : flags) {
        if (f == "--site-per-process") hasSiteIso = true;
        if (f == "--enable-spatial-navigation") hasSpatial = true;
        if (f == "--js-flags=--max-old-space-size=96") hasHeapCap = true;
        assert(f != "--no-sandbox");
        assert(f != "--ignore-certificate-errors");
    }
    assert(hasSiteIso && hasSpatial && hasHeapCap);

    // 2. Controller URL security normalization & scheme blocking
    NokiaBrowserController ctrl(std::make_unique<ChromiumContentEngine>());
    BrowserSettingsConfig cfg;
    assert(ctrl.initialize(mem512, sec, cfg));
    assert(ctrl.normalizeAddressOrSearch("example.com") == "https://example.com");
    assert(ctrl.normalizeAddressOrSearch("http://news.ycombinator.com") == "https://news.ycombinator.com");
    assert(ctrl.normalizeAddressOrSearch("javascript:alert(1)") == "https://www.google.com");
    assert(ctrl.normalizeAddressOrSearch("file:///etc/passwd") == "https://www.google.com");
    assert(ctrl.normalizeAddressOrSearch("nokia s40") == "https://www.google.com/search?q=nokia+s40");

    // 3. Classic Nokia S40 softkey & numeric shortcuts
    assert(ctrl.handleKey(NOKIA_KEY_SOFT_LEFT, false, 0).type == BrowserNavigationCommand::Type::OPEN_OPTIONS);
    assert(ctrl.handleKey(NOKIA_KEY_SOFT_RIGHT, false, 0).type == BrowserNavigationCommand::Type::GO_BACK);
    assert(ctrl.handleKey(NOKIA_KEY_NUM_0, false, 0).type == BrowserNavigationCommand::Type::OPEN_URL_BAR);
    assert(ctrl.handleKey(NOKIA_KEY_HASH, false, 0).type == BrowserNavigationCommand::Type::ZOOM_IN);
    assert(ctrl.currentSettings().zoomPercent == 115);

    // 4. 4-way D-pad spatial focus & focus preservation across DOM updates
    ctrl.updateFocusNodes({
        BrowserFocusNode{1, "A", "News", "https://example.com/news", {0.1f, 0.1f, 0.3f, 0.08f}, false, true},
        BrowserFocusNode{2, "A", "Sports", "https://example.com/sports", {0.1f, 0.3f, 0.3f, 0.08f}, false, true},
        BrowserFocusNode{3, "BUTTON", "Menu", "", {0.6f, 0.3f, 0.25f, 0.08f}, false, true}
    });
    assert(ctrl.currentFocusNode() && ctrl.currentFocusNode()->nodeId == 1);
    auto moveDown = ctrl.handleKey(NOKIA_KEY_DOWN, false, 0);
    assert(moveDown.type == BrowserNavigationCommand::Type::FOCUS_NEXT && moveDown.targetNodeId == 2);
    auto moveRight = ctrl.handleKey(NOKIA_KEY_RIGHT, false, 0);
    assert(moveRight.type == BrowserNavigationCommand::Type::FOCUS_NEXT && moveRight.targetNodeId == 3);

    // DOM refresh changes node IDs -> nearest/label match preserves focus on "Menu"
    ctrl.updateFocusNodes({
        BrowserFocusNode{10, "A", "News", "https://example.com/news", {0.1f, 0.1f, 0.3f, 0.08f}, false, true},
        BrowserFocusNode{20, "BUTTON", "Menu", "", {0.6f, 0.31f, 0.25f, 0.08f}, false, true}
    });
    assert(ctrl.currentFocusNode() && ctrl.currentFocusNode()->nodeId == 20);

    // Long press accelerates webpage scroll
    auto accelScroll = ctrl.handleKey(NOKIA_KEY_DOWN, true, 4);
    assert(accelScroll.type == BrowserNavigationCommand::Type::SCROLL_BY && accelScroll.scrollDy > 200);

    // 5. Multi-tab eviction under 512 MB profile
    const int32_t t2 = ctrl.openNewTab("https://wikipedia.org");
    assert(t2 > 1);
    const auto tabs = ctrl.tabsSnapshot();
    assert(tabs.size() == 2);
    assert(!tabs[0].hasLiveRenderer && tabs[1].hasLiveRenderer);

    // 6. Multi-tap URL editor without touchscreen keyboard
    NokiaBrowserInput editor;
    editor.beginUrlEdit("", KeypadInputMode::ABC_LOWER);
    editor.handleEditorKey(NOKIA_KEY_NUM_6, 100); // 'm'
    editor.handleEditorKey(NOKIA_KEY_NUM_6, 250); // 'n'
    editor.handleEditorKey(NOKIA_KEY_NUM_2, 900); // 'a'
    assert(editor.buffer() == "na");

    // 7. Fullscreen Gmail WebApp Chromium profile & dynamic Windows-style cursor resolution
    assert(ctrl.openMailApp("https://mail.google.com/"));
    assert(ctrl.activeAppProfile() == BrowserAppProfile::GMAIL_MAIL_APP);
    assert(ctrl.activePageInfo().title == "Gmail");
    assert(NokiaBrowserController::resolveCursorKind(true, false, false) == BrowserCursorKind::LOADING_SPINNER);
    assert(NokiaBrowserController::resolveCursorKind(true, true, true) == BrowserCursorKind::LOADING_SPINNER);
    assert(NokiaBrowserController::resolveCursorKind(false, true, true) == BrowserCursorKind::TEXT_IBEAM);
    assert(NokiaBrowserController::resolveCursorKind(false, true, false) == BrowserCursorKind::TEXT_IBEAM);
    assert(NokiaBrowserController::resolveCursorKind(false, false, true) == BrowserCursorKind::HAND_POINTER);
    assert(NokiaBrowserController::resolveCursorKind(false, false, false) == BrowserCursorKind::ARROW);

    // 8. C++20 D-pad Pointer Engine: right/bottom tight reachability + DOM hover rect clamping
    ctrl.setPointerSpeed(2.0f);
    ctrl.setPointerMode(true);
    for (int i = 0; i < 12; ++i) {
        ctrl.movePointer(NOKIA_KEY_RIGHT, false, 0);
    }
    const auto ptrRight = ctrl.pointerState();
    assert(ptrRight.visible);
    assert(ptrRight.normX >= 0.985f && ptrRight.normX <= 0.995f);
    ctrl.updatePointerHoverFromDom("A", "Edge Link", "https://example.com", false, true, {0.85f, 0.2f, 0.5f, 0.05f});
    const auto ptrHover = ctrl.pointerState();
    assert(ptrHover.hoveredRect.w <= 0.16f);

    std::cout << "NokiaBrowser C++20 native tests PASSED\n";
    return 0;
}
