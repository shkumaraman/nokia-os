#include "../nokia_chromium_c_api.h"
#include "../../../../hal/nokia_gpu_hal.h"

#if defined(NOKIA_HAS_CEF)

#include "include/cef_app.h"
#include "include/cef_browser.h"
#include "include/cef_client.h"
#include "include/cef_cookie.h"
#include "include/cef_display_handler.h"
#include "include/cef_load_handler.h"
#include "include/cef_render_handler.h"
#include "include/cef_ssl_status.h"

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <map>
#include <mutex>
#include <string>
#include <vector>

namespace {

struct DirtyRect {
    int32_t x = 0;
    int32_t y = 0;
    int32_t width = 0;
    int32_t height = 0;
};

struct NokiaCefWrapperState {
    std::mutex mu;
    NokiaChromiumHostCallbacksV1 callbacks{};
    bool initialized = false;
    int32_t width = 480;
    int32_t height = 600;
    float dsf = 1.0f;
    int32_t zoomPercent = 100;
    int32_t activeTabId = 1;
    std::vector<uint8_t> rgbaFrame;
    std::vector<DirtyRect> pendingDirtyRects;
    int32_t frameW = 0;
    int32_t frameH = 0;
    const NokiaHalGpuOps* gpuOps = nullptr;
    uint32_t gpuTextureId = 0;
    bool gpuDirty = false;
    bool ownsCefInit = false;
    bool jsEnabled = true;
    bool imagesEnabled = true;
    int32_t appProfile = 0;
    std::string lastUrl;
    std::string lastTitle;
    std::map<int32_t, std::pair<std::string, std::string>> tabMeta;
    std::map<int32_t, CefRefPtr<CefBrowser>> tabs;
    CefRefPtr<CefBrowser> browser;
};

CefRefPtr<CefBrowser> resolveBrowserLocked(NokiaCefWrapperState& s, int32_t tabId) {
    if (auto it = s.tabs.find(tabId); it != s.tabs.end() && it->second) {
        return it->second;
    }
    return s.browser;
}

int32_t resolveTabIdLocked(const NokiaCefWrapperState& s, const CefRefPtr<CefBrowser>& browser) {
    if (browser) {
        for (const auto& kv : s.tabs) {
            if (kv.second && kv.second.get() == browser.get()) {
                return kv.first;
            }
        }
    }
    return s.activeTabId;
}

double zoomPercentToCefLevel(int32_t zoomPercent) {
    const double clamped = static_cast<double>(std::clamp(zoomPercent, 70, 200));
    return std::log(clamped / 100.0) / std::log(1.2);
}

std::atomic<int32_t> g_cefInitCount{0};
std::atomic<bool> g_cefShutDown{false};

void emitNavigationEvent(
    NokiaCefWrapperState* state,
    CefRefPtr<CefBrowser> browser,
    int32_t loadState,
    int32_t progress,
    const std::string& errorText
) {
    if (!state) return;
    NokiaChromiumHostCallbacksV1 cbCopy{};
    int32_t tabId = 1;
    std::string url;
    std::string title;
    bool tlsVerified = false;
    if (browser) {
        if (CefRefPtr<CefFrame> frame = browser->GetMainFrame()) {
            url = frame->GetURL().ToString();
        }
        if (CefRefPtr<CefBrowserHost> host = browser->GetHost()) {
            if (CefRefPtr<CefNavigationEntry> entry = host->GetVisibleNavigationEntry()) {
                if (CefRefPtr<CefSSLStatus> ssl = entry->GetSSLStatus()) {
                    tlsVerified = ssl->IsSecureConnection() && (ssl->GetCertStatus() == CERT_STATUS_NONE);
                }
            }
        }
    }
    {
        std::lock_guard<std::mutex> lock(state->mu);
        tabId = resolveTabIdLocked(*state, browser);
        auto& meta = state->tabMeta[tabId];
        if (!url.empty()) meta.first = url;
        else url = meta.first;
        title = meta.second;
        if (tabId == state->activeTabId) {
            if (!url.empty()) state->lastUrl = url;
            if (!title.empty()) state->lastTitle = title;
        }
        cbCopy = state->callbacks;
    }
    if (cbCopy.on_navigation_state) {
        NokiaChromiumNavigationEventV1 ev{};
        ev.tab_id = tabId;
        ev.url = url.c_str();
        ev.title = title.c_str();
        ev.load_state = loadState;
        ev.progress = progress;
        ev.tls_verified = tlsVerified;
        ev.error_text = errorText.empty() ? nullptr : errorText.c_str();
        cbCopy.on_navigation_state(cbCopy.user_data, &ev);
    }
}

void swizzleDirtyRectBgraToRgba(
    const uint8_t* srcBgra,
    int32_t frameW,
    int32_t frameH,
    const DirtyRect& rect,
    std::vector<uint8_t>& dstRgba
) {
    const int32_t x0 = std::max(0, rect.x);
    const int32_t y0 = std::max(0, rect.y);
    const int32_t x1 = std::min(frameW, rect.x + rect.width);
    const int32_t y1 = std::min(frameH, rect.y + rect.height);
    if (x0 >= x1 || y0 >= y1) return;

    for (int32_t y = y0; y < y1; ++y) {
        const size_t rowOffset = static_cast<size_t>(y) * static_cast<size_t>(frameW) * 4u;
        for (int32_t x = x0; x < x1; ++x) {
            const size_t idx = rowOffset + static_cast<size_t>(x) * 4u;
            dstRgba[idx + 0] = srcBgra[idx + 2];
            dstRgba[idx + 1] = srcBgra[idx + 1];
            dstRgba[idx + 2] = srcBgra[idx + 0];
            dstRgba[idx + 3] = srcBgra[idx + 3];
        }
    }
}

class NokiaCefRenderHandler final : public CefRenderHandler {
public:
    explicit NokiaCefRenderHandler(NokiaCefWrapperState* state) : state_(state) {}

    void GetViewRect(CefRefPtr<CefBrowser>, CefRect& rect) override {
        if (!state_) {
            rect = CefRect(0, 0, 480, 600);
            return;
        }
        std::lock_guard<std::mutex> lock(state_->mu);
        rect = CefRect(0, 0, std::max(128, state_->width), std::max(160, state_->height));
    }

    void OnPaint(
        CefRefPtr<CefBrowser> browser,
        PaintElementType type,
        const RectList& dirtyRects,
        const void* buffer,
        int width,
        int height
    ) override {
        if (type != PET_VIEW || !state_ || !buffer || width <= 0 || height <= 0) return;

        const auto* src = static_cast<const uint8_t*>(buffer);
        const size_t requiredBytes =
            static_cast<size_t>(width) * static_cast<size_t>(height) * 4u;

        NokiaChromiumHostCallbacksV1 cbCopy{};
        int32_t tabId = 1;
        {
            std::lock_guard<std::mutex> lock(state_->mu);
            tabId = resolveTabIdLocked(*state_, browser);
            if (tabId != state_->activeTabId) {
                return;
            }
            const bool resized =
                (state_->frameW != width) ||
                (state_->frameH != height) ||
                (state_->rgbaFrame.size() != requiredBytes);

            if (resized) {
                state_->rgbaFrame.resize(requiredBytes);
                state_->frameW = width;
                state_->frameH = height;
                state_->pendingDirtyRects.clear();
                DirtyRect full{0, 0, width, height};
                swizzleDirtyRectBgraToRgba(src, width, height, full, state_->rgbaFrame);
                state_->pendingDirtyRects.push_back(full);
            } else if (dirtyRects.empty()) {
                DirtyRect full{0, 0, width, height};
                swizzleDirtyRectBgraToRgba(src, width, height, full, state_->rgbaFrame);
                state_->pendingDirtyRects.push_back(full);
            } else {
                for (const auto& dr : dirtyRects) {
                    DirtyRect clipped{dr.x, dr.y, dr.width, dr.height};
                    swizzleDirtyRectBgraToRgba(src, width, height, clipped, state_->rgbaFrame);
                    state_->pendingDirtyRects.push_back(clipped);
                }
            }

            state_->gpuDirty = true;
            cbCopy = state_->callbacks;
        }

        if (cbCopy.on_frame_ready) {
            cbCopy.on_frame_ready(cbCopy.user_data, tabId, width, height);
        }
    }

private:
    NokiaCefWrapperState* state_;
    IMPLEMENT_REFCOUNTING(NokiaCefRenderHandler);
};

class NokiaCefLoadHandler final : public CefLoadHandler {
public:
    explicit NokiaCefLoadHandler(NokiaCefWrapperState* state) : state_(state) {}

    void OnLoadingStateChange(
        CefRefPtr<CefBrowser> browser,
        bool isLoading,
        bool,
        bool
    ) override {
        emitNavigationEvent(
            state_,
            browser,
            isLoading ? NOKIA_CHROMIUM_LOAD_LOADING : NOKIA_CHROMIUM_LOAD_LOADED,
            isLoading ? 25 : 100,
            ""
        );
    }

    void OnLoadError(
        CefRefPtr<CefBrowser> browser,
        CefRefPtr<CefFrame> frame,
        ErrorCode,
        const CefString& errorText,
        const CefString&
    ) override {
        if (!frame || !frame->IsMain()) return;
        emitNavigationEvent(state_, browser, NOKIA_CHROMIUM_LOAD_FAILED, 0, errorText.ToString());
    }

private:
    NokiaCefWrapperState* state_;
    IMPLEMENT_REFCOUNTING(NokiaCefLoadHandler);
};

class NokiaCefDisplayHandler final : public CefDisplayHandler {
public:
    explicit NokiaCefDisplayHandler(NokiaCefWrapperState* state) : state_(state) {}

    void OnAddressChange(CefRefPtr<CefBrowser> browser, CefRefPtr<CefFrame> frame, const CefString& url) override {
        if (!state_ || !frame || !frame->IsMain()) return;
        {
            std::lock_guard<std::mutex> lock(state_->mu);
            const int32_t tabId = resolveTabIdLocked(*state_, browser);
            state_->tabMeta[tabId].first = url.ToString();
            if (tabId == state_->activeTabId) {
                state_->lastUrl = url.ToString();
            }
        }
        emitNavigationEvent(state_, browser, NOKIA_CHROMIUM_LOAD_LOADING, 40, "");
    }

    void OnTitleChange(CefRefPtr<CefBrowser> browser, const CefString& title) override {
        if (!state_) return;
        {
            std::lock_guard<std::mutex> lock(state_->mu);
            const int32_t tabId = resolveTabIdLocked(*state_, browser);
            state_->tabMeta[tabId].second = title.ToString();
            if (tabId == state_->activeTabId) {
                state_->lastTitle = title.ToString();
            }
        }
        emitNavigationEvent(state_, browser, NOKIA_CHROMIUM_LOAD_LOADED, 100, "");
    }

private:
    NokiaCefWrapperState* state_;
    IMPLEMENT_REFCOUNTING(NokiaCefDisplayHandler);
};

class NokiaCefClient final : public CefClient {
public:
    explicit NokiaCefClient(NokiaCefWrapperState* state)
        : renderHandler_(new NokiaCefRenderHandler(state)),
          loadHandler_(new NokiaCefLoadHandler(state)),
          displayHandler_(new NokiaCefDisplayHandler(state)) {}

    CefRefPtr<CefRenderHandler> GetRenderHandler() override {
        return renderHandler_;
    }

    CefRefPtr<CefLoadHandler> GetLoadHandler() override {
        return loadHandler_;
    }

    CefRefPtr<CefDisplayHandler> GetDisplayHandler() override {
        return displayHandler_;
    }

private:
    CefRefPtr<NokiaCefRenderHandler> renderHandler_;
    CefRefPtr<NokiaCefLoadHandler> loadHandler_;
    CefRefPtr<NokiaCefDisplayHandler> displayHandler_;
    IMPLEMENT_REFCOUNTING(NokiaCefClient);
};

class NokiaCefApp final : public CefApp {
public:
    NokiaCefApp() = default;

    void OnBeforeCommandLineProcessing(
        const CefString&,
        CefRefPtr<CefCommandLine> commandLine
    ) override {
        if (!commandLine) return;
        commandLine->AppendSwitch("disable-gpu-compositing");
        commandLine->AppendSwitch("enable-begin-frame-scheduling");
    }

private:
    IMPLEMENT_REFCOUNTING(NokiaCefApp);
};

void* api_create(void) {
    return new NokiaCefWrapperState{};
}

void api_shutdown(void* ctx);

void api_destroy(void* ctx) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    api_shutdown(s);
    delete s;
}

const char* api_version_string(void*) {
    return "Prebuilt Linux CEF C++ OSR Wrapper v1";
}

bool api_initialize(void* ctx, const NokiaChromiumConfigV1* cfg) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || !cfg) return false;

    if (g_cefShutDown.load(std::memory_order_acquire)) {
        return false;
    }

    bool didCefInit = false;
    if (g_cefInitCount.fetch_add(1, std::memory_order_acq_rel) == 0) {
        CefMainArgs mainArgs(0, nullptr);
        CefSettings settings;
        settings.windowless_rendering_enabled = true;
        settings.no_sandbox = false;
        CefRefPtr<NokiaCefApp> app(new NokiaCefApp());
        if (!CefInitialize(mainArgs, settings, app, nullptr)) {
            g_cefInitCount.fetch_sub(1, std::memory_order_acq_rel);
            return false;
        }
        didCefInit = true;
    }

    CefWindowInfo windowInfo;
    windowInfo.SetAsWindowless(0);

    CefBrowserSettings browserSettings;
    browserSettings.javascript = cfg->js_enabled ? STATE_ENABLED : STATE_DISABLED;
    browserSettings.image_loading = cfg->images_enabled ? STATE_ENABLED : STATE_DISABLED;

    CefRefPtr<NokiaCefClient> client(new NokiaCefClient(s));
    CefRefPtr<CefBrowser> browser = CefBrowserHost::CreateBrowserSync(
        windowInfo,
        client,
        "about:blank",
        browserSettings,
        nullptr,
        nullptr
    );
    if (!browser) {
        if (g_cefInitCount.fetch_sub(1, std::memory_order_acq_rel) == 1) {
            g_cefShutDown.store(true, std::memory_order_release);
            CefShutdown();
        }
        return false;
    }

    if (cfg->zoom_percent != 100) {
        browser->GetHost()->SetZoomLevel(zoomPercentToCefLevel(cfg->zoom_percent));
    }

    std::lock_guard<std::mutex> lock(s->mu);
    s->browser = browser;
    s->tabs[s->activeTabId] = browser;
    s->jsEnabled = cfg->js_enabled;
    s->imagesEnabled = cfg->images_enabled;
    s->zoomPercent = cfg->zoom_percent;
    s->ownsCefInit = didCefInit || s->ownsCefInit;
    s->initialized = true;
    return true;
}

void api_shutdown(void* ctx) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    std::vector<CefRefPtr<CefBrowser>> toClose;
    bool wasInit = false;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        wasInit = s->initialized;
        for (auto& kv : s->tabs) {
            if (kv.second) toClose.push_back(kv.second);
        }
        s->tabs.clear();
        s->tabMeta.clear();
        if (s->browser) {
            bool alreadyListed = false;
            for (const auto& b : toClose) {
                if (b.get() == s->browser.get()) {
                    alreadyListed = true;
                    break;
                }
            }
            if (!alreadyListed) toClose.push_back(s->browser);
        }
        s->browser = nullptr;
        s->rgbaFrame.clear();
        s->pendingDirtyRects.clear();
        s->frameW = 0;
        s->frameH = 0;
        s->gpuOps = nullptr;
        s->gpuTextureId = 0;
        s->gpuDirty = false;
        s->ownsCefInit = false;
        s->initialized = false;
    }
    for (auto& b : toClose) {
        b->GetHost()->CloseBrowser(true);
    }
    if (wasInit && g_cefInitCount.fetch_sub(1, std::memory_order_acq_rel) == 1) {
        g_cefShutDown.store(true, std::memory_order_release);
        CefShutdown();
    }
}

void api_set_callbacks(void* ctx, const NokiaChromiumHostCallbacksV1* cb) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    std::lock_guard<std::mutex> lock(s->mu);
    s->callbacks = cb ? *cb : NokiaChromiumHostCallbacksV1{};
}

void api_set_viewport(void* ctx, int32_t w, int32_t h, float dsf) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    std::vector<CefRefPtr<CefBrowser>> browsers;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        s->width = std::max(128, w);
        s->height = std::max(160, h);
        s->dsf = std::max(1.0f, dsf);
        for (const auto& kv : s->tabs) {
            if (kv.second) browsers.push_back(kv.second);
        }
        if (browsers.empty() && s->browser) {
            browsers.push_back(s->browser);
        }
    }
    for (auto& b : browsers) {
        b->GetHost()->WasResized();
    }
}

bool api_attach_surface(void* ctx, void* nativeSurface, int32_t w, int32_t h) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || !nativeSurface) return false;
    auto* gpu = static_cast<const NokiaHalGpuOps*>(nativeSurface);
    if (gpu->create_texture == nullptr || gpu->bind_texture == nullptr ||
        gpu->texture_image_2d_rgba == nullptr) {
        return false;
    }
    std::lock_guard<std::mutex> lock(s->mu);
    s->width = std::max(128, w);
    s->height = std::max(160, h);
    s->gpuOps = gpu;
    if (s->gpuTextureId == 0) {
        s->gpuTextureId = gpu->create_texture(gpu->ctx);
    }
    return s->gpuTextureId != 0;
}

void api_detach_surface(void* ctx) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    std::lock_guard<std::mutex> lock(s->mu);
    if (s->gpuOps != nullptr && s->gpuTextureId != 0 && s->gpuOps->delete_texture != nullptr) {
        s->gpuOps->delete_texture(s->gpuOps->ctx, s->gpuTextureId);
    }
    s->gpuOps = nullptr;
    s->gpuTextureId = 0;
    s->gpuDirty = false;
}

bool api_copy_frame_rgba(void* ctx, uint8_t* dst, int32_t dstStride, int32_t w, int32_t h) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || !dst || w <= 0 || h <= 0 || dstStride < w * 4) return false;
    std::lock_guard<std::mutex> lock(s->mu);
    if (s->rgbaFrame.empty() || s->frameW <= 0 || s->frameH <= 0) return false;
    const int32_t copyW = std::min(w, s->frameW);
    const int32_t copyH = std::min(h, s->frameH);
    const size_t srcStride = static_cast<size_t>(s->frameW) * 4u;
    const size_t rowBytes = static_cast<size_t>(copyW) * 4u;
    for (int32_t y = 0; y < copyH; ++y) {
        std::memcpy(
            dst + static_cast<size_t>(y) * static_cast<size_t>(dstStride),
            s->rgbaFrame.data() + static_cast<size_t>(y) * srcStride,
            rowBytes
        );
    }
    return true;
}

void api_clear_browsing_data(void*) {
    CefRefPtr<CefCookieManager> cm = CefCookieManager::GetGlobalManager(nullptr);
    if (cm) {
        cm->DeleteCookies("", "", nullptr);
    }
}

void api_apply_settings(void* ctx, const NokiaChromiumConfigV1* cfg) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || !cfg) return;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        s->jsEnabled = cfg->js_enabled;
        s->imagesEnabled = cfg->images_enabled;
        s->zoomPercent = cfg->zoom_percent;
        browser = resolveBrowserLocked(*s, s->activeTabId);
    }
    if (browser) {
        browser->GetHost()->SetZoomLevel(zoomPercentToCefLevel(cfg->zoom_percent));
    }
}

void api_apply_memory_pressure(void* ctx, int32_t level) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || level < 2) return;
    std::vector<CefRefPtr<CefBrowser>> evicted;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        for (auto it = s->tabs.begin(); it != s->tabs.end(); ) {
            if (it->first != s->activeTabId) {
                if (it->second) evicted.push_back(it->second);
                it = s->tabs.erase(it);
            } else {
                ++it;
            }
        }
    }
    for (auto& b : evicted) {
        b->GetHost()->CloseBrowser(true);
    }
}

void api_create_tab(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    bool jsEnabled = true;
    bool imagesEnabled = true;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        if (!s->initialized) return;
        if (s->tabs.find(tabId) != s->tabs.end()) return;
        jsEnabled = s->jsEnabled;
        imagesEnabled = s->imagesEnabled;
    }
    CefWindowInfo windowInfo;
    windowInfo.SetAsWindowless(0);
    CefBrowserSettings browserSettings;
    browserSettings.javascript = jsEnabled ? STATE_ENABLED : STATE_DISABLED;
    browserSettings.image_loading = imagesEnabled ? STATE_ENABLED : STATE_DISABLED;
    CefRefPtr<NokiaCefClient> client(new NokiaCefClient(s));
    CefRefPtr<CefBrowser> browser = CefBrowserHost::CreateBrowserSync(
        windowInfo,
        client,
        "about:blank",
        browserSettings,
        nullptr,
        nullptr
    );
    if (!browser) return;
    std::lock_guard<std::mutex> lock(s->mu);
    s->tabs[tabId] = browser;
    if (!s->browser) s->browser = browser;
}

void api_activate_tab(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> active;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        s->activeTabId = tabId;
        active = resolveBrowserLocked(*s, tabId);
        if (active) s->browser = active;
    }
    if (active) {
        active->GetHost()->WasResized();
        active->GetHost()->Invalidate(PET_VIEW);
    }
}

void api_close_tab(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> closing;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        if (auto it = s->tabs.find(tabId); it != s->tabs.end()) {
            closing = it->second;
            s->tabs.erase(it);
        }
        s->tabMeta.erase(tabId);
        if (closing && s->browser.get() == closing.get()) {
            s->browser = s->tabs.empty() ? nullptr : s->tabs.begin()->second;
            if (!s->tabs.empty()) s->activeTabId = s->tabs.begin()->first;
        }
    }
    if (closing) {
        closing->GetHost()->CloseBrowser(true);
    }
}

void api_evict_background_renderers(void* ctx, int32_t keepTabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    std::vector<CefRefPtr<CefBrowser>> evicted;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        for (auto it = s->tabs.begin(); it != s->tabs.end(); ) {
            if (it->first != keepTabId) {
                if (it->second) evicted.push_back(it->second);
                s->tabMeta.erase(it->first);
                it = s->tabs.erase(it);
            } else {
                ++it;
            }
        }
        if (auto it = s->tabs.find(keepTabId); it != s->tabs.end()) {
            s->browser = it->second;
            s->activeTabId = keepTabId;
        }
    }
    for (auto& b : evicted) {
        b->GetHost()->CloseBrowser(true);
    }
}

bool api_load_url(void* ctx, int32_t tabId, const char* url) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || !url) return false;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        s->activeTabId = tabId;
        browser = resolveBrowserLocked(*s, tabId);
        if (browser) s->browser = browser;
    }
    if (!browser) return false;
    CefRefPtr<CefFrame> frame = browser->GetMainFrame();
    if (!frame) return false;
    frame->LoadURL(url);
    return true;
}

void api_stop_loading(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (browser) browser->StopLoad();
}

void api_reload(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (browser) browser->Reload();
}

bool api_go_back(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return false;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser || !browser->CanGoBack()) return false;
    browser->GoBack();
    return true;
}

bool api_go_forward(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return false;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser || !browser->CanGoForward()) return false;
    browser->GoForward();
    return true;
}

void api_send_key_event(void* ctx, int32_t tabId, int32_t halKeyCode, bool pressed, bool) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser) return;
    CefKeyEvent ev{};
    ev.type = pressed ? KEYEVENT_KEYDOWN : KEYEVENT_KEYUP;
    ev.windows_key_code = halKeyCode;
    ev.native_key_code = halKeyCode;
    ev.is_system_key = false;
    ev.focus_on_editable_field = false;
    browser->GetHost()->SendKeyEvent(ev);
}

void api_send_pointer_event(void* ctx, int32_t tabId, float normX, float normY, int32_t eventKind) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    int32_t w = 480;
    int32_t h = 600;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
        w = s->width;
        h = s->height;
    }
    if (!browser) return;
    CefMouseEvent ev;
    ev.x = static_cast<int>(std::clamp(normX, 0.0f, 1.0f) * static_cast<float>(w));
    ev.y = static_cast<int>(std::clamp(normY, 0.0f, 1.0f) * static_cast<float>(h));
    if (eventKind == NOKIA_CHROMIUM_POINTER_MOVE) {
        browser->GetHost()->SendMouseMoveEvent(ev, false);
    } else {
        const bool mouseUp = (eventKind == NOKIA_CHROMIUM_POINTER_UP);
        browser->GetHost()->SendMouseClickEvent(ev, MBT_LEFT, mouseUp, 1);
    }
}

void api_scroll_by(void* ctx, int32_t tabId, int32_t dx, int32_t dy) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    int32_t w = 480;
    int32_t h = 600;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
        w = s->width;
        h = s->height;
    }
    if (!browser) return;
    CefMouseEvent ev;
    ev.x = w / 2;
    ev.y = h / 2;
    browser->GetHost()->SendMouseWheelEvent(ev, -dx, -dy);
}

void api_scroll_to_edge(void* ctx, int32_t tabId, bool bottom) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser) return;
    if (CefRefPtr<CefFrame> frame = browser->GetMainFrame()) {
        const char* js = bottom
            ? "window.scrollTo(0,document.documentElement.scrollHeight);"
            : "window.scrollTo(0,0);";
        frame->ExecuteJavaScript(js, frame->GetURL(), 0);
    }
}

void api_activate_node(void* ctx, int32_t tabId, int32_t, float normX, float normY) {
    api_send_pointer_event(ctx, tabId, normX, normY, NOKIA_CHROMIUM_POINTER_DOWN);
    api_send_pointer_event(ctx, tabId, normX, normY, NOKIA_CHROMIUM_POINTER_UP);
}

void api_set_zoom_percent(void* ctx, int32_t tabId, int32_t zoomPercent, int32_t) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        s->zoomPercent = std::clamp(zoomPercent, 70, 200);
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (browser) {
        browser->GetHost()->SetZoomLevel(zoomPercentToCefLevel(zoomPercent));
    }
}

void api_set_app_profile(void* ctx, int32_t profileId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    std::lock_guard<std::mutex> lock(s->mu);
    s->appProfile = profileId;
}

const NokiaChromiumApiTable kCefApiTable = {
    NOKIA_CHROMIUM_C_API_VERSION,
    static_cast<uint32_t>(sizeof(NokiaChromiumApiTable)),
    api_create,
    api_destroy,
    api_version_string,
    api_initialize,
    api_shutdown,
    api_set_callbacks,
    api_set_viewport,
    api_attach_surface,
    api_detach_surface,
    api_copy_frame_rgba,
    api_apply_settings,
    api_apply_memory_pressure,
    api_clear_browsing_data,
    api_load_url,
    api_stop_loading,
    api_reload,
    api_go_back,
    api_go_forward,
    api_create_tab,
    api_activate_tab,
    api_close_tab,
    api_evict_background_renderers,
    api_send_key_event,
    api_send_pointer_event,
    api_scroll_by,
    api_scroll_to_edge,
    api_activate_node,
    api_set_zoom_percent,
    api_set_app_profile
};

}

extern "C" bool nokia_cef_blit_dirty_rects_to_gpu(
    void* ctx,
    const NokiaHalGpuOps* gpu,
    uint32_t texture_id
) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || !gpu || texture_id == 0) return false;
    if (!gpu->bind_texture || !gpu->texture_image_2d_rgba) return false;
    std::lock_guard<std::mutex> lock(s->mu);
    if (s->rgbaFrame.empty() || s->frameW <= 0 || s->frameH <= 0) return false;
    if (s->pendingDirtyRects.empty() && !s->gpuDirty) return false;
    gpu->bind_texture(gpu->ctx, 0u, texture_id);
    gpu->texture_image_2d_rgba(
        gpu->ctx,
        s->frameW,
        s->frameH,
        reinterpret_cast<const uint32_t*>(s->rgbaFrame.data()),
        true
    );
    s->pendingDirtyRects.clear();
    s->gpuDirty = false;
    return true;
}

extern "C" bool nokia_chromium_get_api_v1(const NokiaChromiumApiTable** out_table) {
    if (!out_table) return false;
    *out_table = &kCefApiTable;
    return true;
}

#endif
