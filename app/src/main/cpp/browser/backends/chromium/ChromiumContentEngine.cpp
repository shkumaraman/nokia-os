#include "ChromiumContentEngine.hpp"

#include <algorithm>

#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
// External Chromium Content API SDK headers (provided via NOKIA_CHROMIUM_ROOT)
#include "base/memory/memory_pressure_listener.h"
#include "content/public/browser/navigation_controller.h"
#include "content/public/browser/web_contents.h"
#endif

namespace nokia::browser {

ChromiumContentEngine::~ChromiumContentEngine() {
    {
        std::lock_guard<std::mutex> lock(callbackMutex_);
        hostObserver_ = nullptr;
        hasExplicitCallbacks_ = false;
        explicitCallbacks_ = NokiaChromiumHostCallbacksV1{};
        if (api_ != nullptr && apiCtx_ != nullptr && api_->set_callbacks != nullptr) {
            api_->set_callbacks(apiCtx_, nullptr);
        }
    }
    shutdown();
    detachPrebuiltApi();
}

bool ChromiumContentEngine::isValidApiTable(const NokiaChromiumApiTable* api) noexcept {
    if (api == nullptr) return false;
    if (api->abi_version != NOKIA_CHROMIUM_C_API_VERSION) return false;
    if (api->struct_size < sizeof(NokiaChromiumApiTable)) return false;
    return api->create != nullptr &&
           api->destroy != nullptr &&
           api->initialize != nullptr &&
           api->shutdown != nullptr &&
           api->load_url != nullptr;
}

bool ChromiumContentEngine::attachPrebuiltApi(const NokiaChromiumApiTable* api) noexcept {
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

void ChromiumContentEngine::detachPrebuiltApi() noexcept {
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

std::string ChromiumContentEngine::joinSwitchesCsv() const {
    std::string out;
    for (size_t i = 0; i < activeSwitches_.size(); ++i) {
        if (i > 0) out.push_back(',');
        out += activeSwitches_[i];
    }
    return out;
}

NokiaChromiumConfigV1 ChromiumContentEngine::buildConfigV1(const std::string& switchesCsv) const noexcept {
    NokiaChromiumConfigV1 cfg{};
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
    cfg.switches_csv = switchesCsv.c_str();
    cfg.user_agent = settings_.userAgent.empty() ? nullptr : settings_.userAgent.c_str();
    return cfg;
}

EngineBackendKind ChromiumContentEngine::backendKind() const noexcept {
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    return EngineBackendKind::CHROMIUM_CONTENT_API;
#else
    if (api_ != nullptr && apiCtx_ != nullptr) {
        return EngineBackendKind::CHROMIUM_CONTENT_API;
    }
    return EngineBackendKind::UNBOUND;
#endif
}

std::string ChromiumContentEngine::engineVersionString() const {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->version_string != nullptr) {
        const char* ver = api_->version_string(apiCtx_);
        if (ver != nullptr && ver[0] != '\0') {
            return ver;
        }
    }
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    return "Chromium Content API (Direct C++ WebContents)";
#else
    return "Chromium Prebuilt C ABI Not Linked (Ready for libnokia_chromium_content.so)";
#endif
}

bool ChromiumContentEngine::isNativeChromiumReady() const noexcept {
    if (api_ != nullptr && apiCtx_ != nullptr) {
        return initialized_;
    }
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    return initialized_;
#else
    return false;
#endif
}

bool ChromiumContentEngine::initialize(
    const BrowserMemoryPolicy& memoryPolicy,
    const BrowserSecurityPolicy& securityPolicy,
    const BrowserSettingsConfig& settings
) {
    memoryPolicy_ = memoryPolicy;
    securityPolicy_ = securityPolicy;
    settings_ = settings;
    activeSwitches_ = ChromiumMemoryPolicy::buildCommandLineSwitches(memoryPolicy_, securityPolicy_);
    if (api_ != nullptr && apiCtx_ != nullptr) {
        {
            std::lock_guard<std::mutex> lock(callbackMutex_);
            applyEffectiveCallbacksLocked();
        }
        const std::string csv = joinSwitchesCsv();
        const NokiaChromiumConfigV1 cfg = buildConfigV1(csv);
        if (!api_->initialize(apiCtx_, &cfg)) {
            initialized_ = false;
            return false;
        }
    }
    initialized_ = true;
    return true;
}

void ChromiumContentEngine::shutdown() {
    if (api_ != nullptr && apiCtx_ != nullptr && initialized_ && api_->shutdown != nullptr) {
        api_->shutdown(apiCtx_);
    }
    slots_.clear();
    initialized_ = false;
}

void ChromiumContentEngine::setViewportSize(int32_t widthPx, int32_t heightPx, float deviceScaleFactor) {
    viewportW_ = std::max(128, widthPx);
    viewportH_ = std::max(160, heightPx);
    dsf_ = std::max(1.0f, deviceScaleFactor);
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_viewport != nullptr) {
        api_->set_viewport(apiCtx_, viewportW_, viewportH_, dsf_);
    }
}

void ChromiumContentEngine::applySettings(const BrowserSettingsConfig& settings) {
    settings_ = settings;
    if (api_ != nullptr && apiCtx_ != nullptr && api_->apply_settings != nullptr) {
        const std::string csv = joinSwitchesCsv();
        const NokiaChromiumConfigV1 cfg = buildConfigV1(csv);
        api_->apply_settings(apiCtx_, &cfg);
    }
}

void ChromiumContentEngine::applyMemoryPressure(MemoryPressureLevel level) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->apply_memory_pressure != nullptr) {
        const int32_t lvl = (level == MemoryPressureLevel::CRITICAL) ? 2 :
                            (level == MemoryPressureLevel::MODERATE) ? 1 : 0;
        api_->apply_memory_pressure(apiCtx_, lvl);
        return;
    }
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    const auto crLevel = (level == MemoryPressureLevel::CRITICAL)
        ? base::MemoryPressureListener::MEMORY_PRESSURE_LEVEL_CRITICAL
        : (level == MemoryPressureLevel::MODERATE)
            ? base::MemoryPressureListener::MEMORY_PRESSURE_LEVEL_MODERATE
            : base::MemoryPressureListener::MEMORY_PRESSURE_LEVEL_NONE;
    base::MemoryPressureListener::NotifyMemoryPressure(crLevel);
#else
    (void)level;
#endif
}

bool ChromiumContentEngine::loadUrl(int32_t tabId, const std::string& normalizedUrl) {
    if (api_ != nullptr && apiCtx_ != nullptr) {
        if (!api_->load_url(apiCtx_, tabId, normalizedUrl.c_str())) {
            return false;
        }
    }
    auto& slot = slots_[tabId];
    slot.rendererAlive = true;
    if (slot.history.empty() || slot.history[slot.historyIndex] != normalizedUrl) {
        if (slot.historyIndex + 1 < slot.history.size()) {
            slot.history.erase(slot.history.begin() + static_cast<ptrdiff_t>(slot.historyIndex + 1), slot.history.end());
        }
        slot.history.push_back(normalizedUrl);
        slot.historyIndex = slot.history.size() - 1;
    }
    slot.scrollX = 0;
    slot.scrollY = 0;
    return true;
}

void ChromiumContentEngine::stopLoading(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->stop_loading != nullptr) {
        api_->stop_loading(apiCtx_, tabId);
    }
}

void ChromiumContentEngine::reload(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->reload != nullptr) {
        api_->reload(apiCtx_, tabId);
    }
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.rendererAlive = true;
    }
}

bool ChromiumContentEngine::goBack(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->go_back != nullptr) {
        if (!api_->go_back(apiCtx_, tabId)) {
            return false;
        }
        if (auto it = slots_.find(tabId); it != slots_.end() && it->second.historyIndex > 0) {
            it->second.historyIndex--;
            it->second.rendererAlive = true;
        }
        return true;
    }
    auto it = slots_.find(tabId);
    if (it == slots_.end() || it->second.historyIndex == 0) return false;
    it->second.historyIndex--;
    it->second.rendererAlive = true;
    return true;
}

bool ChromiumContentEngine::goForward(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->go_forward != nullptr) {
        if (!api_->go_forward(apiCtx_, tabId)) {
            return false;
        }
        if (auto it = slots_.find(tabId); it != slots_.end() && it->second.historyIndex + 1 < it->second.history.size()) {
            it->second.historyIndex++;
            it->second.rendererAlive = true;
        }
        return true;
    }
    auto it = slots_.find(tabId);
    if (it == slots_.end() || it->second.historyIndex + 1 >= it->second.history.size()) return false;
    it->second.historyIndex++;
    it->second.rendererAlive = true;
    return true;
}

void ChromiumContentEngine::createTab(int32_t tabId) {
    slots_.try_emplace(tabId, TabSlot{});
    if (api_ != nullptr && apiCtx_ != nullptr && api_->create_tab != nullptr) {
        api_->create_tab(apiCtx_, tabId);
    }
}

void ChromiumContentEngine::activateTab(int32_t tabId) {
    slots_[tabId].rendererAlive = true;
    if (api_ != nullptr && apiCtx_ != nullptr && api_->activate_tab != nullptr) {
        api_->activate_tab(apiCtx_, tabId);
    }
}

void ChromiumContentEngine::closeTab(int32_t tabId) {
    slots_.erase(tabId);
    if (api_ != nullptr && apiCtx_ != nullptr && api_->close_tab != nullptr) {
        api_->close_tab(apiCtx_, tabId);
    }
}

void ChromiumContentEngine::evictBackgroundRenderers(int32_t keepTabId) {
    for (auto& [id, slot] : slots_) {
        if (id != keepTabId) {
            slot.rendererAlive = false;
        }
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->evict_background_renderers != nullptr) {
        api_->evict_background_renderers(apiCtx_, keepTabId);
    }
}

void ChromiumContentEngine::scrollBy(int32_t tabId, int32_t dxPx, int32_t dyPx) {
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.scrollX = std::max(0, it->second.scrollX + dxPx);
        it->second.scrollY = std::max(0, it->second.scrollY + dyPx);
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->scroll_by != nullptr) {
        api_->scroll_by(apiCtx_, tabId, dxPx, dyPx);
    }
}

void ChromiumContentEngine::scrollToEdge(int32_t tabId, bool bottom) {
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.scrollY = bottom ? 100000 : 0;
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->scroll_to_edge != nullptr) {
        api_->scroll_to_edge(apiCtx_, tabId, bottom);
    }
}

void ChromiumContentEngine::activateNode(int32_t tabId, int32_t nodeId, float normX, float normY) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->activate_node != nullptr) {
        api_->activate_node(apiCtx_, tabId, nodeId, normX, normY);
    }
}

void ChromiumContentEngine::setZoomPercent(int32_t tabId, int32_t zoomPercent, int32_t textScalePercent) {
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.zoomPercent = std::clamp(zoomPercent, 70, 200);
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_zoom_percent != nullptr) {
        api_->set_zoom_percent(apiCtx_, tabId, std::clamp(zoomPercent, 70, 200), textScalePercent);
    }
}

void ChromiumContentEngine::setAppProfile(BrowserAppProfile profile) {
    appProfile_ = profile;
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_app_profile != nullptr) {
        api_->set_app_profile(apiCtx_, static_cast<int32_t>(profile));
    }
}

void ChromiumContentEngine::applyEffectiveCallbacksLocked() noexcept {
    if (api_ == nullptr || apiCtx_ == nullptr || api_->set_callbacks == nullptr) return;
    if (hasExplicitCallbacks_ || hostObserver_ != nullptr) {
        bridgeCallbacks_.user_data = this;
        bridgeCallbacks_.on_navigation_state = &ChromiumContentEngine::cbOnNavigationState;
        bridgeCallbacks_.on_frame_ready = &ChromiumContentEngine::cbOnFrameReady;
        bridgeCallbacks_.on_focus_nodes_json = &ChromiumContentEngine::cbOnFocusNodesJson;
        bridgeCallbacks_.on_pointer_hover_json = &ChromiumContentEngine::cbOnPointerHoverJson;
        bridgeCallbacks_.on_editable_activated = &ChromiumContentEngine::cbOnEditableActivated;
        bridgeCallbacks_.on_selection_read = &ChromiumContentEngine::cbOnSelectionRead;
        bridgeCallbacks_.on_download_requested = &ChromiumContentEngine::cbOnDownloadRequested;
        api_->set_callbacks(apiCtx_, &bridgeCallbacks_);
    } else {
        api_->set_callbacks(apiCtx_, nullptr);
    }
}

void ChromiumContentEngine::setHostCallbacks(const NokiaChromiumHostCallbacksV1* callbacks) noexcept {
    std::lock_guard<std::mutex> lock(callbackMutex_);
    hasExplicitCallbacks_ = (callbacks != nullptr);
    explicitCallbacks_ = callbacks ? *callbacks : NokiaChromiumHostCallbacksV1{};
    applyEffectiveCallbacksLocked();
}

void ChromiumContentEngine::setHostObserver(IBrowserHostObserver* observer) {
    std::lock_guard<std::mutex> lock(callbackMutex_);
    hostObserver_ = observer;
    applyEffectiveCallbacksLocked();
}

void ChromiumContentEngine::cbOnNavigationState(void* userData, const NokiaChromiumNavigationEventV1* event) {
    auto* self = static_cast<ChromiumContentEngine*>(userData);
    if (!self || !event) return;
    NokiaChromiumHostCallbacksV1 explicitCopy{};
    bool hasExplicit = false;
    IBrowserHostObserver* observer = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        hasExplicit = self->hasExplicitCallbacks_;
        explicitCopy = self->explicitCallbacks_;
        observer = self->hostObserver_;
    }
    if (hasExplicit && explicitCopy.on_navigation_state != nullptr) {
        explicitCopy.on_navigation_state(explicitCopy.user_data, event);
    }
    if (observer != nullptr) {
        const std::string err = event->error_text ? event->error_text : "";
        BrowserLoadState loadState = BrowserLoadState::IDLE;
        switch (event->load_state) {
            case NOKIA_CHROMIUM_LOAD_LOADING: loadState = BrowserLoadState::LOADING; break;
            case NOKIA_CHROMIUM_LOAD_LOADED: loadState = BrowserLoadState::LOADED; break;
            case NOKIA_CHROMIUM_LOAD_FAILED:
                loadState = (err.find("TLS") != std::string::npos || err.find("cert") != std::string::npos)
                    ? BrowserLoadState::ERROR_TLS
                    : BrowserLoadState::ERROR_NETWORK;
                break;
            default: loadState = BrowserLoadState::IDLE; break;
        }
        observer->onNavigationState(
            event->tab_id,
            event->url ? event->url : "",
            event->title ? event->title : "",
            loadState,
            event->progress,
            event->tls_verified,
            event->can_go_back,
            event->can_go_forward,
            err
        );
    }
}

void ChromiumContentEngine::cbOnFrameReady(void* userData, int32_t tabId, int32_t widthPx, int32_t heightPx) {
    auto* self = static_cast<ChromiumContentEngine*>(userData);
    if (!self) return;
    NokiaChromiumHostCallbacksV1 explicitCopy{};
    bool hasExplicit = false;
    IBrowserHostObserver* observer = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        hasExplicit = self->hasExplicitCallbacks_;
        explicitCopy = self->explicitCallbacks_;
        observer = self->hostObserver_;
    }
    if (hasExplicit && explicitCopy.on_frame_ready != nullptr) {
        explicitCopy.on_frame_ready(explicitCopy.user_data, tabId, widthPx, heightPx);
    }
    if (observer != nullptr) {
        observer->onFrameReady(tabId, widthPx, heightPx);
    }
}

void ChromiumContentEngine::cbOnFocusNodesJson(void* userData, int32_t tabId, const char* nodesJson) {
    auto* self = static_cast<ChromiumContentEngine*>(userData);
    if (!self) return;
    NokiaChromiumHostCallbacksV1 explicitCopy{};
    bool hasExplicit = false;
    IBrowserHostObserver* observer = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        hasExplicit = self->hasExplicitCallbacks_;
        explicitCopy = self->explicitCallbacks_;
        observer = self->hostObserver_;
    }
    if (hasExplicit && explicitCopy.on_focus_nodes_json != nullptr) {
        explicitCopy.on_focus_nodes_json(explicitCopy.user_data, tabId, nodesJson);
    }
    if (observer != nullptr) {
        observer->onFocusNodesJson(tabId, nodesJson ? nodesJson : "");
    }
}

void ChromiumContentEngine::cbOnPointerHoverJson(void* userData, int32_t tabId, const char* hoverJson) {
    auto* self = static_cast<ChromiumContentEngine*>(userData);
    if (!self) return;
    NokiaChromiumHostCallbacksV1 explicitCopy{};
    bool hasExplicit = false;
    IBrowserHostObserver* observer = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        hasExplicit = self->hasExplicitCallbacks_;
        explicitCopy = self->explicitCallbacks_;
        observer = self->hostObserver_;
    }
    if (hasExplicit && explicitCopy.on_pointer_hover_json != nullptr) {
        explicitCopy.on_pointer_hover_json(explicitCopy.user_data, tabId, hoverJson);
    }
    if (observer != nullptr) {
        observer->onPointerHoverJson(tabId, hoverJson ? hoverJson : "");
    }
}

void ChromiumContentEngine::cbOnEditableActivated(
    void* userData,
    int32_t tabId,
    const char* fieldLabel,
    const char* initialValue,
    const char* htmlInputType
) {
    auto* self = static_cast<ChromiumContentEngine*>(userData);
    if (!self) return;
    NokiaChromiumHostCallbacksV1 explicitCopy{};
    bool hasExplicit = false;
    IBrowserHostObserver* observer = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        hasExplicit = self->hasExplicitCallbacks_;
        explicitCopy = self->explicitCallbacks_;
        observer = self->hostObserver_;
    }
    if (hasExplicit && explicitCopy.on_editable_activated != nullptr) {
        explicitCopy.on_editable_activated(explicitCopy.user_data, tabId, fieldLabel, initialValue, htmlInputType);
    }
    if (observer != nullptr) {
        observer->onEditableActivated(
            tabId,
            fieldLabel ? fieldLabel : "",
            initialValue ? initialValue : "",
            htmlInputType ? htmlInputType : ""
        );
    }
}

void ChromiumContentEngine::cbOnSelectionRead(void* userData, int32_t tabId, const char* selectedText) {
    auto* self = static_cast<ChromiumContentEngine*>(userData);
    if (!self) return;
    NokiaChromiumHostCallbacksV1 explicitCopy{};
    bool hasExplicit = false;
    IBrowserHostObserver* observer = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        hasExplicit = self->hasExplicitCallbacks_;
        explicitCopy = self->explicitCallbacks_;
        observer = self->hostObserver_;
    }
    if (hasExplicit && explicitCopy.on_selection_read != nullptr) {
        explicitCopy.on_selection_read(explicitCopy.user_data, tabId, selectedText);
    }
    if (observer != nullptr) {
        observer->onSelectionRead(tabId, selectedText ? selectedText : "");
    }
}

void ChromiumContentEngine::cbOnDownloadRequested(
    void* userData,
    int32_t tabId,
    const char* fileName,
    const char* url,
    const char* mimeType,
    int64_t totalBytes,
    const char* referer
) {
    auto* self = static_cast<ChromiumContentEngine*>(userData);
    if (!self) return;
    NokiaChromiumHostCallbacksV1 explicitCopy{};
    bool hasExplicit = false;
    IBrowserHostObserver* observer = nullptr;
    {
        std::lock_guard<std::mutex> lock(self->callbackMutex_);
        hasExplicit = self->hasExplicitCallbacks_;
        explicitCopy = self->explicitCallbacks_;
        observer = self->hostObserver_;
    }
    if (hasExplicit && explicitCopy.on_download_requested != nullptr) {
        explicitCopy.on_download_requested(
            explicitCopy.user_data,
            tabId,
            fileName,
            url,
            mimeType,
            totalBytes,
            referer
        );
    }
    if (observer != nullptr) {
        observer->onDownloadRequested(
            tabId,
            fileName ? fileName : "",
            url ? url : "",
            mimeType ? mimeType : "",
            totalBytes,
            referer ? referer : ""
        );
    }
}

bool ChromiumContentEngine::attachSurface(void* nativeSurface, int32_t widthPx, int32_t heightPx) {
    viewportW_ = std::max(128, widthPx);
    viewportH_ = std::max(160, heightPx);
    if (api_ != nullptr && apiCtx_ != nullptr && api_->attach_surface != nullptr) {
        return api_->attach_surface(apiCtx_, nativeSurface, viewportW_, viewportH_);
    }
    return false;
}

void ChromiumContentEngine::detachSurface() {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->detach_surface != nullptr) {
        api_->detach_surface(apiCtx_);
    }
}

bool ChromiumContentEngine::copyFrameRgba(
    uint8_t* dstRgba,
    int32_t dstStrideBytes,
    int32_t widthPx,
    int32_t heightPx
) {
    if (dstRgba == nullptr || widthPx <= 0 || heightPx <= 0 || dstStrideBytes < widthPx * 4) {
        return false;
    }
    if (api_ != nullptr && apiCtx_ != nullptr && api_->copy_frame_rgba != nullptr) {
        return api_->copy_frame_rgba(apiCtx_, dstRgba, dstStrideBytes, widthPx, heightPx);
    }
    return false;
}

void ChromiumContentEngine::sendKeyEvent(int32_t tabId, int32_t halKeyCode, bool pressed, bool isLongPress) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->send_key_event != nullptr) {
        api_->send_key_event(apiCtx_, tabId, halKeyCode, pressed, isLongPress);
    }
}

void ChromiumContentEngine::sendPointerEvent(int32_t tabId, float normX, float normY, int32_t eventKind) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->send_pointer_event != nullptr) {
        api_->send_pointer_event(apiCtx_, tabId, normX, normY, eventKind);
    }
}

void ChromiumContentEngine::clearBrowsingData() {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->clear_browsing_data != nullptr) {
        api_->clear_browsing_data(apiCtx_);
    }
}

void ChromiumContentEngine::scanFocusNodes(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->scan_focus_nodes != nullptr) {
        api_->scan_focus_nodes(apiCtx_, tabId);
    }
}

void ChromiumContentEngine::inspectAtPointer(int32_t tabId, float normX, float normY) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->inspect_at_pointer != nullptr) {
        api_->inspect_at_pointer(apiCtx_, tabId, normX, normY);
    }
}

void ChromiumContentEngine::injectText(int32_t tabId, const std::string& text, bool replaceAll) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->inject_text != nullptr) {
        api_->inject_text(apiCtx_, tabId, text.c_str(), replaceAll);
    }
}

void ChromiumContentEngine::readSelection(int32_t tabId) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->read_selection != nullptr) {
        api_->read_selection(apiCtx_, tabId);
    }
}

void ChromiumContentEngine::setDownloadDirectory(const std::string& downloadDirPath) {
    if (api_ != nullptr && apiCtx_ != nullptr && api_->set_download_dir != nullptr) {
        api_->set_download_dir(apiCtx_, downloadDirPath.c_str());
    }
}

} // namespace nokia::browser
