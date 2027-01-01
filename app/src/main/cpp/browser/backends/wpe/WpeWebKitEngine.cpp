#include "WpeWebKitEngine.hpp"

#include <algorithm>

namespace nokia::browser {

WpeWebKitEngine::~WpeWebKitEngine() {
    {
        std::lock_guard<std::mutex> lock(callbackMutex_);
        hostObserver_ = nullptr;
        hasExplicitCallbacks_ = false;
        explicitCallbacks_ = NokiaWpeHostCallbacksV1{};
        if (api_ != nullptr && apiCtx_ != nullptr && api_->set_callbacks != nullptr) {
            api_->set_callbacks(apiCtx_, nullptr);
        }
    }
    shutdown();
    detachPrebuiltApi();
}

bool WpeWebKitEngine::isValidApiTable(const NokiaWpeApiTable* api) noexcept {
    if (api == nullptr) return false;
    if (api->abi_version != NOKIA_WPE_C_API_VERSION) return false;
    if (api->struct_size < sizeof(NokiaWpeApiTable)) return false;
    return api->create != nullptr &&
           api->destroy != nullptr &&
           api->initialize != nullptr &&
           api->shutdown != nullptr &&
           api->load_url != nullptr;
}

std::vector<std::string> WpeWebKitEngine::buildLowRamFlags(
    const BrowserMemoryPolicy& memoryPolicy,
    const BrowserSecurityPolicy& securityPolicy
) {
    std::vector<std::string> flags;
    flags.push_back("wpe_cache_model=document_viewer");
    flags.push_back("wpe_page_cache=" + std::string(memoryPolicy.bfCacheEntries > 0 ? "1" : "0"));
    flags.push_back("wpe_max_web_processes=" + std::to_string(std::max<int32_t>(1, memoryPolicy.maxActiveRenderers)));
    flags.push_back("wpe_jsc_ram_mb=" + std::to_string(std::max<int32_t>(32, memoryPolicy.v8HeapLimitMb)));
    flags.push_back("wpe_disk_cache_mb=" + std::to_string(std::max<int32_t>(0, memoryPolicy.diskCacheMb)));
    flags.push_back("wpe_tls_strict=" + std::string(securityPolicy.enforceStrictCertValidation ? "1" : "0"));
    flags.push_back("wpe_block_mixed=" + std::string(securityPolicy.blockMixedContent ? "1" : "0"));
    flags.push_back("wpe_block_3p_cookies=" + std::string(securityPolicy.blockThirdPartyCookies ? "1" : "0"));
    flags.push_back("wpe_spatial_nav=1");
    return flags;
}

bool WpeWebKitEngine::attachPrebuiltApi(const NokiaWpeApiTable* api) noexcept {
    if (!isValidApiTable(api)) {
        return false;
    }
    if (api_ == api && apiCtx_ != nullptr) {
        std::lock_guard<std::mutex> lock(callbackMutex_);
        applyEffectiveCallbacksLocked();
        return true;
    }
    shutdown();
    detachPrebuiltApi();
    void* ctx = api->create();
    if (ctx == nullptr) {
        return false;
    }
    api_ = api;
    apiCtx_ = ctx;
    {
        std::lock_guard<std::mutex> lock(callbackMutex_);
        applyEffectiveCallbacksLocked();
    }
    return true;
}

void WpeWebKitEngine::detachPrebuiltApi() noexcept {
    if (api_ != nullptr && apiCtx_ != nullptr) {
        if (api_->set_callbacks != nullptr) {
            api_->set_callbacks(apiCtx_, nullptr);
        }
        if (initialized_ && api_->shutdown != nullptr) {
            api_->shutdown(apiCtx_);
        }
        api_->destroy(apiCtx_);
    }
    api_ = nullptr;
    apiCtx_ = nullptr;
    initialized_ = false;
}

std::string WpeWebKitEngine::joinFlagsCsv() const {
    std::string out;
    for (size_t i = 0; i < activeFlags_.size(); ++i) {
        if (i > 0) out.push_back(',');
        out += activeFlags_[i];
    }
    return out;
}

NokiaWpeConfigV1 WpeWebKitEngine::buildConfigV1(const std::string& flagsCsv) const noexcept {
    NokiaWpeConfigV1 cfg{};
    cfg.max_active_renderers = memoryPolicy_.maxActiveRenderers;
    cfg.v8_heap_limit_mb = memoryPolicy_.v8HeapLimitMb;
    cfg.bf_cache_entries = memoryPolicy_.bfCacheEntries;
    cfg.purge_inactive_renderers = memoryPolicy_.purgeInactiveRenderers;
    cfg.js_enabled = settings_.javascriptEnabled;
    cfg.images_enabled = settings_.imagesEnabled;
    cfg.cookies_enabled = settings_.cookiesEnabled;
    cfg.tls_required = securityPolicy_.requireHttpsUpgrade;
    cfg.zoom_percent = settings_.zoomPercent;
    cfg.text_scale_percent = settings_.textScalePercent;
    cfg.switches_csv = flagsCsv.c_str();
    cfg.user_agent = settings_.userAgent.empty() ? nullptr : settings_.userAgent.c_str();
    return cfg;
}

EngineBackendKind WpeWebKitEngine::backendKind() const noexcept {
#if defined(NOKIA_HAS_WPE_WEBKIT)
    return EngineBackendKind::WPE_WEBKIT;
#else
    if (api_ != nullptr && apiCtx_ != nullptr) {
        return EngineBackendKind::WPE_WEBKIT;
    }
    return EngineBackendKind::UNBOUND;
#endif
}

std::string WpeWebKitEngine::engineVersionString() const {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->version_string != nullptr) {
        const char* ver = api_->version_string(apiCtx_);
        if (ver != nullptr && ver[0] != '\0') {
            return ver;
        }
    }
    return "WPE WebKit Not Linked (Ready for libnokia_wpe_webkit.so)";
}

bool WpeWebKitEngine::isNativeEngineReady() const noexcept {
    if (api_ != nullptr && apiCtx_ != nullptr) {
        return initialized_;
    }
    return false;
}

bool WpeWebKitEngine::initialize(
    const BrowserMemoryPolicy& memoryPolicy,
    const BrowserSecurityPolicy& securityPolicy,
    const BrowserSettingsConfig& settings
) {
    memoryPolicy_ = memoryPolicy;
    securityPolicy_ = securityPolicy;
    settings_ = settings;
    activeFlags_ = buildLowRamFlags(memoryPolicy_, securityPolicy_);
    if (api_ != nullptr && apiCtx_ != nullptr) {
        {
            std::lock_guard<std::mutex> lock(callbackMutex_);
            applyEffectiveCallbacksLocked();
        }
        const std::string csv = joinFlagsCsv();
        const NokiaWpeConfigV1 cfg = buildConfigV1(csv);
        if (!api_->initialize(apiCtx_, &cfg)) {
            initialized_ = false;
            return false;
        }
    }
    initialized_ = true;
    return true;
}

void WpeWebKitEngine::shutdown() {
    if (initialized_ && api_ != nullptr && apiCtx_ != nullptr && api_->shutdown != nullptr) {
        api_->shutdown(apiCtx_);
    }
    slots_.clear();
    initialized_ = false;
}

void WpeWebKitEngine::setViewportSize(int32_t widthPx, int32_t heightPx, float deviceScaleFactor) {
    viewportW_ = std::max<int32_t>(1, widthPx);
    viewportH_ = std::max<int32_t>(1, heightPx);
    dsf_ = std::max(0.5f, deviceScaleFactor);
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_viewport != nullptr) {
        api_->set_viewport(apiCtx_, viewportW_, viewportH_, dsf_);
    }
}

void WpeWebKitEngine::applySettings(const BrowserSettingsConfig& settings) {
    settings_ = settings;
    if (api_ != nullptr && apiCtx_ != nullptr && api_->apply_settings != nullptr) {
        const std::string csv = joinFlagsCsv();
        const NokiaWpeConfigV1 cfg = buildConfigV1(csv);
        api_->apply_settings(apiCtx_, &cfg);
    }
}

void WpeWebKitEngine::applyMemoryPressure(MemoryPressureLevel level) {
    if (level == MemoryPressureLevel::CRITICAL) {
        for (auto& [id, slot] : slots_) {
            (void)id;
            slot.rendererAlive = false;
        }
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->apply_memory_pressure != nullptr) {
        api_->apply_memory_pressure(apiCtx_, static_cast<int32_t>(level));
    }
}

bool WpeWebKitEngine::loadUrl(int32_t tabId, const std::string& normalizedUrl) {
    if (!initialized_ || normalizedUrl.empty()) return false;
    auto& slot = slots_[tabId];
    slot.rendererAlive = true;
    if (slot.history.empty()) {
        slot.history.push_back(normalizedUrl);
        slot.historyIndex = 0;
    } else if (slot.history[slot.historyIndex] != normalizedUrl) {
        if (slot.historyIndex + 1 < slot.history.size()) {
            slot.history.erase(slot.history.begin() + static_cast<std::ptrdiff_t>(slot.historyIndex + 1), slot.history.end());
        }
        slot.history.push_back(normalizedUrl);
        slot.historyIndex = slot.history.size() - 1;
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->load_url != nullptr) {
        return api_->load_url(apiCtx_, tabId, normalizedUrl.c_str());
    }
    return true;
}

void WpeWebKitEngine::stopLoading(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->stop_loading != nullptr) {
        api_->stop_loading(apiCtx_, tabId);
    }
}

void WpeWebKitEngine::reload(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->reload != nullptr) {
        api_->reload(apiCtx_, tabId);
    }
}

bool WpeWebKitEngine::goBack(int32_t tabId) {
    auto it = slots_.find(tabId);
    if (api_ != nullptr && apiCtx_ != nullptr && api_->go_back != nullptr) {
        const bool ok = api_->go_back(apiCtx_, tabId);
        if (ok && it != slots_.end() && it->second.historyIndex > 0) --it->second.historyIndex;
        return ok;
    }
    if (it != slots_.end() && it->second.historyIndex > 0) {
        --it->second.historyIndex;
        return true;
    }
    return false;
}

bool WpeWebKitEngine::goForward(int32_t tabId) {
    auto it = slots_.find(tabId);
    if (api_ != nullptr && apiCtx_ != nullptr && api_->go_forward != nullptr) {
        const bool ok = api_->go_forward(apiCtx_, tabId);
        if (ok && it != slots_.end() && it->second.historyIndex + 1 < it->second.history.size()) ++it->second.historyIndex;
        return ok;
    }
    if (it != slots_.end() && it->second.historyIndex + 1 < it->second.history.size()) {
        ++it->second.historyIndex;
        return true;
    }
    return false;
}

void WpeWebKitEngine::createTab(int32_t tabId) {
    slots_[tabId] = TabSlot{};
    if (api_ != nullptr && apiCtx_ != nullptr && api_->create_tab != nullptr) {
        api_->create_tab(apiCtx_, tabId);
    }
}

void WpeWebKitEngine::activateTab(int32_t tabId) {
    auto& slot = slots_[tabId];
    slot.rendererAlive = true;
    if (api_ != nullptr && apiCtx_ != nullptr && api_->activate_tab != nullptr) {
        api_->activate_tab(apiCtx_, tabId);
    }
}

void WpeWebKitEngine::closeTab(int32_t tabId) {
    slots_.erase(tabId);
    if (api_ != nullptr && apiCtx_ != nullptr && api_->close_tab != nullptr) {
        api_->close_tab(apiCtx_, tabId);
    }
}

void WpeWebKitEngine::evictBackgroundRenderers(int32_t keepTabId) {
    for (auto& [id, slot] : slots_) {
        if (id != keepTabId) {
            slot.rendererAlive = false;
        }
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->evict_background_renderers != nullptr) {
        api_->evict_background_renderers(apiCtx_, keepTabId);
    }
}

void WpeWebKitEngine::scrollBy(int32_t tabId, int32_t dxPx, int32_t dyPx) {
    auto it = slots_.find(tabId);
    if (it != slots_.end()) {
        it->second.scrollX = std::max<int32_t>(0, it->second.scrollX + dxPx);
        it->second.scrollY = std::max<int32_t>(0, it->second.scrollY + dyPx);
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->scroll_by != nullptr) {
        api_->scroll_by(apiCtx_, tabId, dxPx, dyPx);
    }
}

void WpeWebKitEngine::scrollToEdge(int32_t tabId, bool bottom) {
    if (!bottom) {
        auto it = slots_.find(tabId);
        if (it != slots_.end()) it->second.scrollY = 0;
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->scroll_to_edge != nullptr) {
        api_->scroll_to_edge(apiCtx_, tabId, bottom);
    }
}

void WpeWebKitEngine::activateNode(int32_t tabId, int32_t nodeId, float normX, float normY) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->activate_node != nullptr) {
        api_->activate_node(apiCtx_, tabId, nodeId, normX, normY);
    }
}

void WpeWebKitEngine::setZoomPercent(int32_t tabId, int32_t zoomPercent, int32_t textScalePercent) {
    auto it = slots_.find(tabId);
    if (it != slots_.end()) {
        it->second.zoomPercent = std::clamp(zoomPercent, 50, 250);
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_zoom_percent != nullptr) {
        api_->set_zoom_percent(apiCtx_, tabId, zoomPercent, textScalePercent);
    }
}

void WpeWebKitEngine::setAppProfile(BrowserAppProfile profile) {
    appProfile_ = profile;
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_app_profile != nullptr) {
        api_->set_app_profile(apiCtx_, static_cast<int32_t>(profile));
    }
}

bool WpeWebKitEngine::attachSurface(void* nativeSurface, int32_t widthPx, int32_t heightPx) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->attach_surface != nullptr) {
        return api_->attach_surface(apiCtx_, nativeSurface, widthPx, heightPx);
    }
    return false;
}

void WpeWebKitEngine::detachSurface() {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->detach_surface != nullptr) {
        api_->detach_surface(apiCtx_);
    }
}

bool WpeWebKitEngine::copyFrameRgba(uint8_t* dstRgba, int32_t dstStrideBytes, int32_t widthPx, int32_t heightPx) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->copy_frame_rgba != nullptr) {
        return api_->copy_frame_rgba(apiCtx_, dstRgba, dstStrideBytes, widthPx, heightPx);
    }
    return false;
}

void WpeWebKitEngine::sendKeyEvent(int32_t tabId, int32_t halKeyCode, bool pressed, bool isLongPress) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->send_key_event != nullptr) {
        api_->send_key_event(apiCtx_, tabId, halKeyCode, pressed, isLongPress);
    }
}

void WpeWebKitEngine::sendPointerEvent(int32_t tabId, float normX, float normY, int32_t eventKind) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->send_pointer_event != nullptr) {
        api_->send_pointer_event(apiCtx_, tabId, normX, normY, eventKind);
    }
}

void WpeWebKitEngine::clearBrowsingData() {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->clear_browsing_data != nullptr) {
        api_->clear_browsing_data(apiCtx_);
    }
}

void WpeWebKitEngine::scanFocusNodes(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->scan_focus_nodes != nullptr) {
        api_->scan_focus_nodes(apiCtx_, tabId);
    }
}

void WpeWebKitEngine::inspectAtPointer(int32_t tabId, float normX, float normY) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->inspect_at_pointer != nullptr) {
        api_->inspect_at_pointer(apiCtx_, tabId, normX, normY);
    }
}

void WpeWebKitEngine::injectText(int32_t tabId, const std::string& text, bool replaceAll) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->inject_text != nullptr) {
        api_->inject_text(apiCtx_, tabId, text.c_str(), replaceAll);
    }
}

void WpeWebKitEngine::readSelection(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->read_selection != nullptr) {
        api_->read_selection(apiCtx_, tabId);
    }
}

void WpeWebKitEngine::setDownloadDirectory(const std::string& downloadDirPath) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_download_dir != nullptr) {
        api_->set_download_dir(apiCtx_, downloadDirPath.c_str());
    }
}

void WpeWebKitEngine::setHostCallbacks(const NokiaWpeHostCallbacksV1* callbacks) noexcept {
    std::lock_guard<std::mutex> lock(callbackMutex_);
    if (callbacks != nullptr) {
        explicitCallbacks_ = *callbacks;
        hasExplicitCallbacks_ = true;
    } else {
        explicitCallbacks_ = NokiaWpeHostCallbacksV1{};
        hasExplicitCallbacks_ = false;
    }
    applyEffectiveCallbacksLocked();
}

void WpeWebKitEngine::setHostObserver(IBrowserHostObserver* observer) {
    std::lock_guard<std::mutex> lock(callbackMutex_);
    hostObserver_ = observer;
    applyEffectiveCallbacksLocked();
}

void WpeWebKitEngine::applyEffectiveCallbacksLocked() noexcept {
    if (api_ == nullptr || apiCtx_ == nullptr || api_->set_callbacks == nullptr) {
        return;
    }
    if (hasExplicitCallbacks_) {
        api_->set_callbacks(apiCtx_, &explicitCallbacks_);
        return;
    }
    if (hostObserver_ != nullptr) {
        bridgeCallbacks_ = NokiaWpeHostCallbacksV1{};
        bridgeCallbacks_.user_data = this;
        bridgeCallbacks_.on_navigation_state = &WpeWebKitEngine::cbOnNavigationState;
        bridgeCallbacks_.on_frame_ready = &WpeWebKitEngine::cbOnFrameReady;
        bridgeCallbacks_.on_focus_nodes_json = &WpeWebKitEngine::cbOnFocusNodesJson;
        bridgeCallbacks_.on_pointer_hover_json = &WpeWebKitEngine::cbOnPointerHoverJson;
        bridgeCallbacks_.on_editable_activated = &WpeWebKitEngine::cbOnEditableActivated;
        bridgeCallbacks_.on_selection_read = &WpeWebKitEngine::cbOnSelectionRead;
        bridgeCallbacks_.on_download_requested = &WpeWebKitEngine::cbOnDownloadRequested;
        api_->set_callbacks(apiCtx_, &bridgeCallbacks_);
        return;
    }
    api_->set_callbacks(apiCtx_, nullptr);
}

void WpeWebKitEngine::cbOnNavigationState(void* userData, const NokiaWpeNavigationEventV1* event) {
    if (userData == nullptr || event == nullptr) return;
    auto* self = static_cast<WpeWebKitEngine*>(userData);
    IBrowserHostObserver* obs = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        obs = self->hostObserver_;
    }
    if (obs == nullptr) return;
    BrowserLoadState ls = BrowserLoadState::IDLE;
    switch (event->load_state) {
        case NOKIA_WPE_LOAD_LOADING: ls = BrowserLoadState::LOADING; break;
        case NOKIA_WPE_LOAD_LOADED: ls = BrowserLoadState::LOADED; break;
        case NOKIA_WPE_LOAD_FAILED:
            ls = event->tls_verified ? BrowserLoadState::ERROR_NETWORK : BrowserLoadState::ERROR_TLS;
            break;
        default: break;
    }
    obs->onNavigationState(
        event->tab_id,
        event->url != nullptr ? event->url : "",
        event->title != nullptr ? event->title : "",
        ls,
        event->progress,
        event->tls_verified,
        event->can_go_back,
        event->can_go_forward,
        event->error_text != nullptr ? event->error_text : ""
    );
}

void WpeWebKitEngine::cbOnFrameReady(void* userData, int32_t tabId, int32_t widthPx, int32_t heightPx) {
    if (userData == nullptr) return;
    auto* self = static_cast<WpeWebKitEngine*>(userData);
    IBrowserHostObserver* obs = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        obs = self->hostObserver_;
    }
    if (obs != nullptr) obs->onFrameReady(tabId, widthPx, heightPx);
}

void WpeWebKitEngine::cbOnFocusNodesJson(void* userData, int32_t tabId, const char* nodesJson) {
    if (userData == nullptr) return;
    auto* self = static_cast<WpeWebKitEngine*>(userData);
    IBrowserHostObserver* obs = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        obs = self->hostObserver_;
    }
    if (obs != nullptr) obs->onFocusNodesJson(tabId, nodesJson != nullptr ? nodesJson : "[]");
}

void WpeWebKitEngine::cbOnPointerHoverJson(void* userData, int32_t tabId, const char* hoverJson) {
    if (userData == nullptr) return;
    auto* self = static_cast<WpeWebKitEngine*>(userData);
    IBrowserHostObserver* obs = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        obs = self->hostObserver_;
    }
    if (obs != nullptr) obs->onPointerHoverJson(tabId, hoverJson != nullptr ? hoverJson : "{}");
}

void WpeWebKitEngine::cbOnEditableActivated(
    void* userData,
    int32_t tabId,
    const char* fieldLabel,
    const char* initialValue,
    const char* htmlInputType
) {
    if (userData == nullptr) return;
    auto* self = static_cast<WpeWebKitEngine*>(userData);
    IBrowserHostObserver* obs = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        obs = self->hostObserver_;
    }
    if (obs != nullptr) {
        obs->onEditableActivated(
            tabId,
            fieldLabel != nullptr ? fieldLabel : "",
            initialValue != nullptr ? initialValue : "",
            htmlInputType != nullptr ? htmlInputType : "text"
        );
    }
}

void WpeWebKitEngine::cbOnSelectionRead(void* userData, int32_t tabId, const char* selectedText) {
    if (userData == nullptr) return;
    auto* self = static_cast<WpeWebKitEngine*>(userData);
    IBrowserHostObserver* obs = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        obs = self->hostObserver_;
    }
    if (obs != nullptr) obs->onSelectionRead(tabId, selectedText != nullptr ? selectedText : "");
}

void WpeWebKitEngine::cbOnDownloadRequested(
    void* userData,
    int32_t tabId,
    const char* fileName,
    const char* url,
    const char* mimeType,
    int64_t totalBytes,
    const char* referer
) {
    if (userData == nullptr) return;
    auto* self = static_cast<WpeWebKitEngine*>(userData);
    IBrowserHostObserver* obs = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        obs = self->hostObserver_;
    }
    if (obs != nullptr) {
        obs->onDownloadRequested(
            tabId,
            fileName != nullptr ? fileName : "download.bin",
            url != nullptr ? url : "",
            mimeType != nullptr ? mimeType : "application/octet-stream",
            totalBytes,
            referer != nullptr ? referer : ""
        );
    }
}

} // namespace nokia::browser
