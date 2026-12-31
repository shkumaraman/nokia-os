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

    // 9. Prebuilt Chromium/CEF C ABI v1 validation & honest dispatch
    {
        ChromiumContentEngine unbound;
        assert(unbound.backendKind() == EngineBackendKind::UNBOUND);
        assert(!unbound.isNativeChromiumReady());

        NokiaChromiumApiTable badAbi{};
        badAbi.abi_version = 999u;
        badAbi.struct_size = sizeof(NokiaChromiumApiTable);
        assert(!unbound.attachPrebuiltApi(&badAbi));
        assert(!unbound.isNativeChromiumReady());

        struct StubApiState {
            bool initialized = false;
            bool surfaceAttached = false;
            int loads = 0;
            int pressure = -1;
            int zooms = 0;
            int scrolls = 0;
            int evictedKeep = -1;
            int keys = 0;
            int pointers = 0;
            int cleared = 0;
            bool callbacksSet = false;
            std::string lastUrl;
        };
        NokiaChromiumApiTable validAbi{};
        validAbi.abi_version = NOKIA_CHROMIUM_C_API_VERSION;
        validAbi.struct_size = sizeof(NokiaChromiumApiTable);
        validAbi.create = []() -> void* { return new StubApiState{}; };
        validAbi.destroy = [](void* ctx) { delete static_cast<StubApiState*>(ctx); };
        validAbi.version_string = [](void*) -> const char* { return "Prebuilt CEF Test ABI v1"; };
        validAbi.initialize = [](void* ctx, const NokiaChromiumConfigV1* c) -> bool {
            if (!c || c->max_active_renderers != 1) return false;
            static_cast<StubApiState*>(ctx)->initialized = true;
            return true;
        };
        validAbi.shutdown = [](void* ctx) { static_cast<StubApiState*>(ctx)->initialized = false; };
        validAbi.set_callbacks = [](void* ctx, const NokiaChromiumHostCallbacksV1* cb) {
            static_cast<StubApiState*>(ctx)->callbacksSet = (cb != nullptr);
        };
        validAbi.attach_surface = [](void* ctx, void*, int32_t w, int32_t h) -> bool {
            static_cast<StubApiState*>(ctx)->surfaceAttached = (w > 0 && h > 0);
            return static_cast<StubApiState*>(ctx)->surfaceAttached;
        };
        validAbi.detach_surface = [](void* ctx) {
            static_cast<StubApiState*>(ctx)->surfaceAttached = false;
        };
        validAbi.copy_frame_rgba = [](void*, uint8_t* dst, int32_t stride, int32_t w, int32_t h) -> bool {
            if (!dst || stride < w * 4 || w <= 0 || h <= 0) return false;
            dst[0] = 0x11;
            dst[1] = 0x22;
            dst[2] = 0x33;
            dst[3] = 0xFF;
            return true;
        };
        validAbi.apply_memory_pressure = [](void* ctx, int32_t lvl) { static_cast<StubApiState*>(ctx)->pressure = lvl; };
        validAbi.clear_browsing_data = [](void* ctx) { ++static_cast<StubApiState*>(ctx)->cleared; };
        validAbi.load_url = [](void* ctx, int32_t, const char* u) -> bool {
            auto* s = static_cast<StubApiState*>(ctx);
            ++s->loads;
            s->lastUrl = u ? u : "";
            return true;
        };
        validAbi.evict_background_renderers = [](void* ctx, int32_t keep) { static_cast<StubApiState*>(ctx)->evictedKeep = keep; };
        validAbi.send_key_event = [](void* ctx, int32_t, int32_t, bool, bool) { ++static_cast<StubApiState*>(ctx)->keys; };
        validAbi.send_pointer_event = [](void* ctx, int32_t, float, float, int32_t) { ++static_cast<StubApiState*>(ctx)->pointers; };
        validAbi.scroll_by = [](void* ctx, int32_t, int32_t, int32_t) { ++static_cast<StubApiState*>(ctx)->scrolls; };
        validAbi.set_zoom_percent = [](void* ctx, int32_t, int32_t, int32_t) { ++static_cast<StubApiState*>(ctx)->zooms; };

        ChromiumContentEngine bound;
        assert(bound.attachPrebuiltApi(&validAbi));
        assert(bound.backendKind() == EngineBackendKind::CHROMIUM_CONTENT_API);
        assert(bound.engineVersionString() == "Prebuilt CEF Test ABI v1");
        assert(!bound.isNativeChromiumReady());
        assert(bound.initialize(mem512, sec, cfg));
        assert(bound.isNativeChromiumReady());

        NokiaChromiumHostCallbacksV1 hostCb{};
        bound.setHostCallbacks(&hostCb);
        assert(bound.attachSurface(nullptr, 480, 600));
        uint8_t px[16]{};
        assert(bound.copyFrameRgba(px, 8, 2, 2));
        assert(px[0] == 0x11 && px[1] == 0x22 && px[2] == 0x33 && px[3] == 0xFF);
        bound.detachSurface();
        bound.sendKeyEvent(1, NOKIA_KEY_DOWN, true, false);
        bound.sendPointerEvent(1, 0.5f, 0.5f, NOKIA_CHROMIUM_POINTER_DOWN);
        bound.clearBrowsingData();

        assert(bound.loadUrl(1, "https://example.org"));
        bound.applyMemoryPressure(MemoryPressureLevel::CRITICAL);
        bound.evictBackgroundRenderers(1);
        bound.scrollBy(1, 0, 120);
        bound.setZoomPercent(1, 130, 100);
        bound.shutdown();
        assert(!bound.isNativeChromiumReady());
    }

    std::cout << "NokiaBrowser C++20 native tests PASSED\n";
    return 0;
}
