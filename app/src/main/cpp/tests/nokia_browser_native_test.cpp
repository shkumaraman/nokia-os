#include "../browser/backends/wpe/WpeWebKitEngine.hpp"
#include "../browser/include/NokiaBrowserEngine.hpp"
#include "../browser/include/NokiaBrowserFocus.hpp"
#include "../browser/include/NokiaBrowserInput.hpp"

#ifdef NDEBUG
#undef NDEBUG
#endif
#include <cassert>
#include <iostream>
#include <memory>

int main() {
    using namespace nokia::browser;

    BrowserMemoryPolicy mem512;
    mem512.targetSystemRamMb = 512;
    mem512.maxActiveRenderers = 1;
    mem512.maxCachedTabs = 1;
    mem512.v8HeapLimitMb = 96;
    mem512.decodedImageCacheMb = 16;
    mem512.diskCacheMb = 24;
    mem512.bfCacheEntries = 0;
    mem512.purgeInactiveRenderers = true;

    BrowserSecurityPolicy sec;

    // 1. WPE WebKit 512 MB low-memory policy flags preserve strict TLS & spatial nav
    const auto wpeFlags = WpeWebKitEngine::buildLowRamFlags(mem512, sec);
    bool hasDocViewer = false;
    bool hasPageCacheOff = false;
    bool hasTlsStrict = false;
    bool hasSpatialNav = false;
    for (const auto& f : wpeFlags) {
        if (f == "wpe_cache_model=document_viewer") hasDocViewer = true;
        if (f == "wpe_page_cache=0") hasPageCacheOff = true;
        if (f == "wpe_tls_strict=1") hasTlsStrict = true;
        if (f == "wpe_spatial_nav=1") hasSpatialNav = true;
    }
    assert(hasDocViewer && hasPageCacheOff && hasTlsStrict && hasSpatialNav);

    // 2. Controller URL security normalization & scheme blocking
    NokiaBrowserController ctrl(std::make_unique<WpeWebKitEngine>());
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

    ctrl.updateFocusNodes({
        BrowserFocusNode{10, "A", "News", "https://example.com/news", {0.1f, 0.1f, 0.3f, 0.08f}, false, true},
        BrowserFocusNode{20, "BUTTON", "Menu", "", {0.6f, 0.31f, 0.25f, 0.08f}, false, true}
    });
    assert(ctrl.currentFocusNode() && ctrl.currentFocusNode()->nodeId == 20);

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
    editor.handleEditorKey(NOKIA_KEY_NUM_6, 100);
    editor.handleEditorKey(NOKIA_KEY_NUM_6, 250);
    editor.handleEditorKey(NOKIA_KEY_NUM_2, 900);
    assert(editor.buffer() == "na");

    // 7. Fullscreen Gmail WebApp profile & dynamic cursor resolution
    assert(ctrl.openMailApp("https://mail.google.com/"));
    assert(ctrl.activeAppProfile() == BrowserAppProfile::GMAIL_MAIL_APP);
    assert(ctrl.activePageInfo().title == "Gmail");
    assert(NokiaBrowserController::resolveCursorKind(true, false, false) == BrowserCursorKind::LOADING_SPINNER);
    assert(NokiaBrowserController::resolveCursorKind(true, true, true) == BrowserCursorKind::LOADING_SPINNER);
    assert(NokiaBrowserController::resolveCursorKind(false, true, true) == BrowserCursorKind::TEXT_IBEAM);
    assert(NokiaBrowserController::resolveCursorKind(false, true, false) == BrowserCursorKind::TEXT_IBEAM);
    assert(NokiaBrowserController::resolveCursorKind(false, false, true) == BrowserCursorKind::HAND_POINTER);
    assert(NokiaBrowserController::resolveCursorKind(false, false, false) == BrowserCursorKind::ARROW);

    // 8. C++20 D-pad Pointer Engine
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

    // 9. WPE WebKit C ABI v1 validation, surface blit & observer callbacks
    {
        WpeWebKitEngine wpeUnbound;
        assert(wpeUnbound.backendKind() == EngineBackendKind::UNBOUND);
        assert(!wpeUnbound.isNativeEngineReady());

        NokiaWpeApiTable badWpeAbi{};
        badWpeAbi.abi_version = 42u;
        badWpeAbi.struct_size = sizeof(NokiaWpeApiTable);
        assert(!wpeUnbound.attachPrebuiltApi(&badWpeAbi));
        assert(!wpeUnbound.isNativeEngineReady());

        struct StubWpeState {
            bool initialized = false;
            bool surfaceAttached = false;
            int loads = 0;
            int scrolls = 0;
            int edgeScrolls = 0;
            int activations = 0;
            int focusScans = 0;
            int hovers = 0;
            int injects = 0;
            int selReads = 0;
            int clears = 0;
            int evicts = 0;
            std::string downloadDir;
            NokiaWpeHostCallbacksV1 callbacks{};
        };
        NokiaWpeApiTable validWpe{};
        validWpe.abi_version = NOKIA_WPE_C_API_VERSION;
        validWpe.struct_size = sizeof(NokiaWpeApiTable);
        validWpe.create = []() -> void* { return new StubWpeState{}; };
        validWpe.destroy = [](void* ctx) { delete static_cast<StubWpeState*>(ctx); };
        validWpe.version_string = [](void*) -> const char* { return "WPE WebKit Test ABI v1"; };
        validWpe.initialize = [](void* ctx, const NokiaWpeConfigV1* c) -> bool {
            if (!c || c->max_active_renderers != 1) return false;
            static_cast<StubWpeState*>(ctx)->initialized = true;
            return true;
        };
        validWpe.shutdown = [](void* ctx) { static_cast<StubWpeState*>(ctx)->initialized = false; };
        validWpe.set_callbacks = [](void* ctx, const NokiaWpeHostCallbacksV1* cb) {
            static_cast<StubWpeState*>(ctx)->callbacks = cb ? *cb : NokiaWpeHostCallbacksV1{};
        };
        validWpe.attach_surface = [](void* ctx, void*, int32_t w, int32_t h) -> bool {
            static_cast<StubWpeState*>(ctx)->surfaceAttached = (w > 0 && h > 0);
            return static_cast<StubWpeState*>(ctx)->surfaceAttached;
        };
        validWpe.detach_surface = [](void* ctx) {
            static_cast<StubWpeState*>(ctx)->surfaceAttached = false;
        };
        validWpe.load_url = [](void* ctx, int32_t tabId, const char* url) -> bool {
            auto* s = static_cast<StubWpeState*>(ctx);
            ++s->loads;
            if (s->callbacks.on_navigation_state) {
                NokiaWpeNavigationEventV1 ev{};
                ev.tab_id = tabId;
                ev.url = url ? url : "";
                ev.title = "WPE Page";
                ev.load_state = NOKIA_WPE_LOAD_LOADED;
                ev.progress = 100;
                ev.tls_verified = true;
                ev.can_go_back = true;
                s->callbacks.on_navigation_state(s->callbacks.user_data, &ev);
            }
            if (s->callbacks.on_frame_ready) {
                s->callbacks.on_frame_ready(s->callbacks.user_data, tabId, 480, 600);
            }
            return true;
        };
        validWpe.scroll_by = [](void* ctx, int32_t, int32_t, int32_t) { ++static_cast<StubWpeState*>(ctx)->scrolls; };
        validWpe.scroll_to_edge = [](void* ctx, int32_t, bool) { ++static_cast<StubWpeState*>(ctx)->edgeScrolls; };
        validWpe.activate_node = [](void* ctx, int32_t tabId, int32_t, float, float) {
            auto* s = static_cast<StubWpeState*>(ctx);
            ++s->activations;
            if (s->callbacks.on_editable_activated) {
                s->callbacks.on_editable_activated(s->callbacks.user_data, tabId, "Search", "nokia", "search");
            }
        };
        validWpe.scan_focus_nodes = [](void* ctx, int32_t tabId) {
            auto* s = static_cast<StubWpeState*>(ctx);
            ++s->focusScans;
            if (s->callbacks.on_focus_nodes_json) {
                s->callbacks.on_focus_nodes_json(s->callbacks.user_data, tabId, "[{\"id\":1,\"tag\":\"A\"}]");
            }
        };
        validWpe.inspect_at_pointer = [](void* ctx, int32_t tabId, float, float) {
            auto* s = static_cast<StubWpeState*>(ctx);
            ++s->hovers;
            if (s->callbacks.on_pointer_hover_json) {
                s->callbacks.on_pointer_hover_json(s->callbacks.user_data, tabId, "{\"tag\":\"INPUT\",\"edit\":true}");
            }
        };
        validWpe.inject_text = [](void* ctx, int32_t, const char*, bool) { ++static_cast<StubWpeState*>(ctx)->injects; };
        validWpe.read_selection = [](void* ctx, int32_t tabId) {
            auto* s = static_cast<StubWpeState*>(ctx);
            ++s->selReads;
            if (s->callbacks.on_selection_read) {
                s->callbacks.on_selection_read(s->callbacks.user_data, tabId, "selected snippet");
            }
            if (s->callbacks.on_download_requested) {
                s->callbacks.on_download_requested(
                    s->callbacks.user_data,
                    tabId,
                    "app.jar",
                    "https://example.org/app.jar",
                    "application/java-archive",
                    2048,
                    "https://example.org/"
                );
            }
        };
        validWpe.set_download_dir = [](void* ctx, const char* dir) {
            static_cast<StubWpeState*>(ctx)->downloadDir = dir ? dir : "";
        };
        validWpe.clear_browsing_data = [](void* ctx) { ++static_cast<StubWpeState*>(ctx)->clears; };
        validWpe.evict_background_renderers = [](void* ctx, int32_t) { ++static_cast<StubWpeState*>(ctx)->evicts; };
        validWpe.copy_frame_rgba = [](void*, uint8_t* dst, int32_t stride, int32_t w, int32_t h) -> bool {
            if (!dst || stride < w * 4 || w <= 0 || h <= 0) return false;
            dst[0] = 0xAA;
            dst[1] = 0xBB;
            dst[2] = 0xCC;
            dst[3] = 0xFF;
            return true;
        };

        auto wpeBound = std::make_unique<WpeWebKitEngine>();
        assert(wpeBound->attachPrebuiltApi(&validWpe));
        assert(wpeBound->backendKind() == EngineBackendKind::WPE_WEBKIT);
        assert(wpeBound->engineVersionString() == "WPE WebKit Test ABI v1");
        assert(!wpeBound->isNativeEngineReady());

        struct WpeObserver final : public IBrowserHostObserver {
            int navCount = 0;
            int frameCount = 0;
            std::string title;
            std::string focusJson;
            std::string hoverJson;
            std::string editableLabel;
            std::string selectionText;
            std::string downloadName;
            bool canGoBack = false;
            void onNavigationState(
                int32_t,
                const std::string&,
                const std::string& t,
                BrowserLoadState,
                int32_t,
                bool,
                bool back,
                bool,
                const std::string&
            ) override {
                ++navCount;
                title = t;
                canGoBack = back;
            }
            void onFrameReady(int32_t, int32_t, int32_t) override { ++frameCount; }
            void onFocusNodesJson(int32_t, const std::string& json) override { focusJson = json; }
            void onPointerHoverJson(int32_t, const std::string& json) override { hoverJson = json; }
            void onEditableActivated(int32_t, const std::string& lbl, const std::string&, const std::string&) override {
                editableLabel = lbl;
            }
            void onSelectionRead(int32_t, const std::string& txt) override { selectionText = txt; }
            void onDownloadRequested(
                int32_t,
                const std::string& name,
                const std::string&,
                const std::string&,
                int64_t,
                const std::string&
            ) override {
                downloadName = name;
            }
        } wpeObs;

        NokiaBrowserController wpeCtrl(std::move(wpeBound));
        wpeCtrl.setHostObserver(&wpeObs);
        assert(wpeCtrl.initialize(mem512, sec, cfg));
        assert(wpeCtrl.isNativeEngineLoaded());

        assert(wpeCtrl.attachSurface(nullptr, 480, 600));
        uint8_t px[16]{};
        assert(wpeCtrl.copyFrameRgba(px, 8, 2, 2));
        assert(px[0] == 0xAA && px[1] == 0xBB && px[2] == 0xCC && px[3] == 0xFF);
        wpeCtrl.detachSurface();

        assert(wpeCtrl.navigate("https://example.org"));
        assert(wpeObs.navCount >= 1 && wpeObs.canGoBack && wpeObs.title == "WPE Page");
        assert(wpeObs.frameCount >= 1);

        wpeCtrl.scrollBy(0, 120);
        wpeCtrl.scrollToEdge(true);
        wpeCtrl.activateNode(1, 0.4f, 0.5f);
        assert(wpeObs.editableLabel == "Search");

        wpeCtrl.scanFocusNodes();
        assert(wpeObs.focusJson == "[{\"id\":1,\"tag\":\"A\"}]");

        wpeCtrl.inspectAtPointer(0.25f, 0.75f);
        assert(wpeObs.hoverJson == "{\"tag\":\"INPUT\",\"edit\":true}");

        wpeCtrl.injectText("hello", false);
        wpeCtrl.readSelection();
        assert(wpeObs.selectionText == "selected snippet");
        assert(wpeObs.downloadName == "app.jar");

        wpeCtrl.setDownloadDirectory("/tmp/nokia_downloads");
        wpeCtrl.clearBrowsingData();
        wpeCtrl.notifyMemoryPressure(MemoryPressureLevel::CRITICAL);
    }

    std::cout << "NokiaBrowser C++20 WPE WebKit native tests PASSED\n";
    return 0;
}
