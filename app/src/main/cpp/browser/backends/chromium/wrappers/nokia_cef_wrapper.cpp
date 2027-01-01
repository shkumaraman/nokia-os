#include "../nokia_chromium_c_api.h"
#include "../../../../hal/nokia_gpu_hal.h"

#if defined(NOKIA_HAS_CEF)

#include "include/cef_app.h"
#include "include/cef_browser.h"
#include "include/cef_client.h"
#include "include/cef_cookie.h"
#include "include/cef_display_handler.h"
#include "include/cef_download_handler.h"
#include "include/cef_life_span_handler.h"
#include "include/cef_load_handler.h"
#include "include/cef_render_handler.h"
#include "include/cef_request_handler.h"
#include "include/cef_ssl_status.h"
#include "include/cef_version.h"

#include <algorithm>
#include <atomic>
#include <cctype>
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
    std::string downloadDir;
    std::string userAgent;
    std::map<int32_t, std::pair<std::string, std::string>> tabMeta;
    std::map<int32_t, CefRefPtr<CefBrowser>> tabs;
    CefRefPtr<CefBrowser> browser;
};

std::string sanitizeFileName(const std::string& raw) {
    std::string out;
    out.reserve(raw.size());
    for (char c : raw) {
        if (c == '/' || c == '\\' || c == ':' || c == '*' || c == '?' ||
            c == '"' || c == '<' || c == '>' || c == '|' || static_cast<unsigned char>(c) < 0x20) {
            out.push_back('_');
        } else {
            out.push_back(c);
        }
    }
    while (!out.empty() && (out.front() == '.' || out.front() == ' ')) out.erase(out.begin());
    return out.empty() ? "download.bin" : out;
}

std::string jsonQuoteString(const std::string& input) {
    std::string out;
    out.reserve(input.size() + 2);
    out.push_back('"');
    for (unsigned char c : input) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    static constexpr char kHex[] = "0123456789abcdef";
                    out += "\\u00";
                    out.push_back(kHex[(c >> 4) & 0x0F]);
                    out.push_back(kHex[c & 0x0F]);
                } else {
                    out.push_back(static_cast<char>(c));
                }
                break;
        }
    }
    out.push_back('"');
    return out;
}

bool pathEndsWithIgnoreCase(const std::string& urlOrName, const char* ext) {
    size_t end = urlOrName.find_first_of("?#");
    std::string clean = (end == std::string::npos) ? urlOrName : urlOrName.substr(0, end);
    const size_t extLen = std::strlen(ext);
    if (clean.size() < extLen) return false;
    for (size_t i = 0; i < extLen; ++i) {
        if (std::tolower(static_cast<unsigned char>(clean[clean.size() - extLen + i])) !=
            std::tolower(static_cast<unsigned char>(ext[i]))) {
            return false;
        }
    }
    return true;
}

bool isJ2mePackagePath(const std::string& urlOrName) {
    return pathEndsWithIgnoreCase(urlOrName, ".jar") || pathEndsWithIgnoreCase(urlOrName, ".jad");
}

std::string guessNameFromUrl(const std::string& url, const std::string& mime) {
    size_t end = url.find_first_of("?#");
    std::string clean = (end == std::string::npos) ? url : url.substr(0, end);
    size_t slash = clean.rfind('/');
    if (slash != std::string::npos && slash + 1 < clean.size()) {
        std::string tail = sanitizeFileName(clean.substr(slash + 1));
        if (tail.find('.') != std::string::npos) return tail;
    }
    if (mime == "application/java-archive") return "download.jar";
    if (mime == "text/vnd.sun.j2me.app-descriptor") return "download.jad";
    return "download.bin";
}

constexpr const char* kBridgePrefix = "__NOKIA_OS__:";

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
    bool canGoBack = false;
    bool canGoForward = false;
    if (browser) {
        canGoBack = browser->CanGoBack();
        canGoForward = browser->CanGoForward();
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
        ev.can_go_back = canGoBack;
        ev.can_go_forward = canGoForward;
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

    bool OnConsoleMessage(
        CefRefPtr<CefBrowser> browser,
        cef_log_severity_t,
        const CefString& message,
        const CefString&,
        int
    ) override {
        if (!state_) return false;
        const std::string msg = message.ToString();
        if (msg.rfind(kBridgePrefix, 0) != 0) return false;
        const std::string body = msg.substr(std::strlen(kBridgePrefix));
        const size_t sep = body.find(':');
        if (sep == std::string::npos) return true;
        const std::string kind = body.substr(0, sep);
        const std::string payload = body.substr(sep + 1);

        NokiaChromiumHostCallbacksV1 cbCopy{};
        int32_t tabId = 1;
        {
            std::lock_guard<std::mutex> lock(state_->mu);
            tabId = resolveTabIdLocked(*state_, browser);
            cbCopy = state_->callbacks;
        }
        if (kind == "FOCUS" && cbCopy.on_focus_nodes_json) {
            cbCopy.on_focus_nodes_json(cbCopy.user_data, tabId, payload.c_str());
        } else if (kind == "HOVER" && cbCopy.on_pointer_hover_json) {
            cbCopy.on_pointer_hover_json(cbCopy.user_data, tabId, payload.c_str());
        } else if (kind == "SEL" && cbCopy.on_selection_read) {
            cbCopy.on_selection_read(cbCopy.user_data, tabId, payload.c_str());
        } else if (kind == "EDIT" && cbCopy.on_editable_activated) {
            // Format: <type>\t<label>\t<value>
            const size_t t1 = payload.find('\t');
            const size_t t2 = (t1 == std::string::npos) ? std::string::npos : payload.find('\t', t1 + 1);
            const std::string htmlType = (t1 == std::string::npos) ? "text" : payload.substr(0, t1);
            const std::string label = (t1 == std::string::npos) ? "Text"
                : (t2 == std::string::npos ? payload.substr(t1 + 1) : payload.substr(t1 + 1, t2 - t1 - 1));
            const std::string value = (t2 == std::string::npos) ? "" : payload.substr(t2 + 1);
            cbCopy.on_editable_activated(cbCopy.user_data, tabId, label.c_str(), value.c_str(), htmlType.c_str());
        }
        return true;
    }

private:
    NokiaCefWrapperState* state_;
    IMPLEMENT_REFCOUNTING(NokiaCefDisplayHandler);
};

class NokiaCefDownloadHandler final : public CefDownloadHandler {
public:
    explicit NokiaCefDownloadHandler(NokiaCefWrapperState* state) : state_(state) {}

    bool OnBeforeDownload(
        CefRefPtr<CefBrowser> browser,
        CefRefPtr<CefDownloadItem> downloadItem,
        const CefString& suggestedName,
        CefRefPtr<CefBeforeDownloadCallback> callback
    ) override {
        if (!state_ || !downloadItem || !callback) return false;
        const std::string url = downloadItem->GetURL().ToString();
        const std::string mime = downloadItem->GetMimeType().ToString();
        const std::string rawName = suggestedName.ToString();
        const std::string fileName = rawName.empty() ? guessNameFromUrl(url, mime) : sanitizeFileName(rawName);
        const int64_t totalBytes = downloadItem->GetTotalBytes();

        NokiaChromiumHostCallbacksV1 cbCopy{};
        int32_t tabId = 1;
        std::string referer;
        std::string destPath;
        {
            std::lock_guard<std::mutex> lock(state_->mu);
            tabId = resolveTabIdLocked(*state_, browser);
            referer = state_->tabMeta[tabId].first;
            cbCopy = state_->callbacks;
            if (!state_->downloadDir.empty()) {
                destPath = state_->downloadDir;
                if (destPath.back() != '/' && destPath.back() != '\\') destPath.push_back('/');
                destPath += fileName;
            }
        }
        // Always treat .jar/.jad and normal files as download-only; manual install from Downloads / File Manager.
        if (cbCopy.on_download_requested) {
            cbCopy.on_download_requested(
                cbCopy.user_data,
                tabId,
                fileName.c_str(),
                url.c_str(),
                mime.c_str(),
                totalBytes,
                referer.c_str()
            );
        }
        if (destPath.empty()) {
            return false;
        }
        callback->Continue(destPath, false);
        return true;
    }

    void OnDownloadUpdated(
        CefRefPtr<CefBrowser>,
        CefRefPtr<CefDownloadItem>,
        CefRefPtr<CefDownloadItemCallback>
    ) override {
        // Strictly download-only: never auto-install .jar/.jad packages upon completion.
    }

private:
    NokiaCefWrapperState* state_;
    IMPLEMENT_REFCOUNTING(NokiaCefDownloadHandler);
};

class NokiaCefRequestHandler final : public CefRequestHandler {
public:
    explicit NokiaCefRequestHandler(NokiaCefWrapperState* state) : state_(state) {}

    bool OnBeforeBrowse(
        CefRefPtr<CefBrowser> browser,
        CefRefPtr<CefFrame> frame,
        CefRefPtr<CefRequest> request,
        bool,
        bool
    ) override {
        if (!state_ || !frame || !frame->IsMain() || !request) return false;
        const std::string url = request->GetURL().ToString();
        if (!isJ2mePackagePath(url)) return false;
        const std::string mime = pathEndsWithIgnoreCase(url, ".jad")
            ? "text/vnd.sun.j2me.app-descriptor"
            : "application/java-archive";
        const std::string fileName = guessNameFromUrl(url, mime);
        NokiaChromiumHostCallbacksV1 cbCopy{};
        int32_t tabId = 1;
        std::string referer;
        {
            std::lock_guard<std::mutex> lock(state_->mu);
            tabId = resolveTabIdLocked(*state_, browser);
            referer = state_->tabMeta[tabId].first;
            cbCopy = state_->callbacks;
        }
        if (cbCopy.on_download_requested) {
            cbCopy.on_download_requested(
                cbCopy.user_data,
                tabId,
                fileName.c_str(),
                url.c_str(),
                mime.c_str(),
                0,
                referer.c_str()
            );
            return true;
        }
        return false;
    }

    bool OnCertificateError(
        CefRefPtr<CefBrowser> browser,
        cef_errorcode_t certError,
        const CefString&,
        CefRefPtr<CefSSLInfo>,
        CefRefPtr<CefCallback> callback
    ) override {
        if (callback) callback->Cancel();
        emitNavigationEvent(
            state_,
            browser,
            NOKIA_CHROMIUM_LOAD_FAILED,
            0,
            "TLS certificate error (" + std::to_string(static_cast<int>(certError)) + ")"
        );
        return false;
    }

private:
    NokiaCefWrapperState* state_;
    IMPLEMENT_REFCOUNTING(NokiaCefRequestHandler);
};

class NokiaCefLifeSpanHandler final : public CefLifeSpanHandler {
public:
    explicit NokiaCefLifeSpanHandler(NokiaCefWrapperState*) {}

    bool OnBeforePopup(
        CefRefPtr<CefBrowser> browser,
        CefRefPtr<CefFrame>,
#if defined(CEF_VERSION_MAJOR) && CEF_VERSION_MAJOR >= 131
        int,
#endif
        const CefString& targetUrl,
        const CefString&,
        WindowOpenDisposition,
        bool,
        const CefPopupFeatures&,
        CefWindowInfo&,
        CefRefPtr<CefClient>&,
        CefBrowserSettings&,
        CefRefPtr<CefDictionaryValue>&,
        bool*
    ) override {
        if (browser && !targetUrl.empty()) {
            if (CefRefPtr<CefFrame> mainFrame = browser->GetMainFrame()) {
                mainFrame->LoadURL(targetUrl);
            }
        }
        return true;
    }

private:
    IMPLEMENT_REFCOUNTING(NokiaCefLifeSpanHandler);
};

class NokiaCefClient final : public CefClient {
public:
    explicit NokiaCefClient(NokiaCefWrapperState* state)
        : renderHandler_(new NokiaCefRenderHandler(state)),
          loadHandler_(new NokiaCefLoadHandler(state)),
          displayHandler_(new NokiaCefDisplayHandler(state)),
          downloadHandler_(new NokiaCefDownloadHandler(state)),
          requestHandler_(new NokiaCefRequestHandler(state)),
          lifeSpanHandler_(new NokiaCefLifeSpanHandler(state)) {}

    CefRefPtr<CefRenderHandler> GetRenderHandler() override { return renderHandler_; }
    CefRefPtr<CefLoadHandler> GetLoadHandler() override { return loadHandler_; }
    CefRefPtr<CefDisplayHandler> GetDisplayHandler() override { return displayHandler_; }
    CefRefPtr<CefDownloadHandler> GetDownloadHandler() override { return downloadHandler_; }
    CefRefPtr<CefRequestHandler> GetRequestHandler() override { return requestHandler_; }
    CefRefPtr<CefLifeSpanHandler> GetLifeSpanHandler() override { return lifeSpanHandler_; }

private:
    CefRefPtr<NokiaCefRenderHandler> renderHandler_;
    CefRefPtr<NokiaCefLoadHandler> loadHandler_;
    CefRefPtr<NokiaCefDisplayHandler> displayHandler_;
    CefRefPtr<NokiaCefDownloadHandler> downloadHandler_;
    CefRefPtr<NokiaCefRequestHandler> requestHandler_;
    CefRefPtr<NokiaCefLifeSpanHandler> lifeSpanHandler_;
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
        if (cfg->user_agent != nullptr && cfg->user_agent[0] != '\0') {
            CefString(&settings.user_agent).FromString(cfg->user_agent);
        }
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
    s->userAgent = (cfg->user_agent != nullptr) ? cfg->user_agent : "";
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
        if (cfg->user_agent != nullptr && cfg->user_agent[0] != '\0') {
            s->userAgent = cfg->user_agent;
        }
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

void api_scan_focus_nodes(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    bool jsEnabled = true;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        jsEnabled = s->jsEnabled;
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser || !jsEnabled) return;
    if (CefRefPtr<CefFrame> frame = browser->GetMainFrame()) {
        static constexpr const char* kJsScan =
            "(function(){var vw=Math.max(window.innerWidth||1,1),vh=Math.max(window.innerHeight||1,1);"
            "var els=document.querySelectorAll('a[href],button,input,textarea,select,[role=button],[role=link]');"
            "var out=[],id=1;for(var i=0;i<els.length&&out.length<48;i++){var el=els[i],r=el.getBoundingClientRect();"
            "if(r.width<4||r.height<4||r.bottom<0||r.top>vh)continue;"
            "var tag=(el.tagName||'').toUpperCase(),type=(el.getAttribute('type')||'').toLowerCase();"
            "var edit=(tag==='TEXTAREA'||el.isContentEditable||(tag==='INPUT'&&type!=='submit'&&type!=='button'&&type!=='checkbox'&&type!=='radio'&&type!=='hidden'));"
            "var label=(el.innerText||el.value||el.getAttribute('aria-label')||el.getAttribute('placeholder')||el.getAttribute('title')||'').trim().slice(0,48);"
            "var href=(el.href||el.getAttribute('href')||'').slice(0,240);"
            "out.push({id:id++,tag:tag,label:label,href:href,x:Math.max(0,Math.min(1,r.left/vw)),y:Math.max(0,Math.min(1,r.top/vh)),w:Math.max(0,Math.min(1,r.width/vw)),h:Math.max(0,Math.min(1,r.height/vh)),edit:edit});}"
            "console.log('__NOKIA_OS__:FOCUS:'+JSON.stringify(out));})();";
        frame->ExecuteJavaScript(kJsScan, frame->GetURL(), 0);
    }
}

void api_inspect_at_pointer(void* ctx, int32_t tabId, float normX, float normY) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    bool jsEnabled = true;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        jsEnabled = s->jsEnabled;
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser || !jsEnabled) return;
    if (CefRefPtr<CefFrame> frame = browser->GetMainFrame()) {
        const float cx = std::clamp(normX, 0.0f, 1.0f);
        const float cy = std::clamp(normY, 0.0f, 1.0f);
        const std::string js =
            "(function(){var x=Math.round((window.innerWidth||1)*" + std::to_string(cx) +
            "),y=Math.round((window.innerHeight||1)*" + std::to_string(cy) +
            ");var el=document.elementFromPoint(x,y);if(!el){console.log('__NOKIA_OS__:HOVER:{}');return;}"
            "var node=el.closest('a,button,input,textarea,select,[role=button],[role=link]')||el;"
            "var r=node.getBoundingClientRect(),vw=Math.max(window.innerWidth||1,1),vh=Math.max(window.innerHeight||1,1);"
            "var tag=(node.tagName||'').toUpperCase(),type=(node.getAttribute('type')||'').toLowerCase();"
            "var edit=(tag==='TEXTAREA'||node.isContentEditable||(tag==='INPUT'&&type!=='submit'&&type!=='button'&&type!=='checkbox'&&type!=='radio'&&type!=='hidden'));"
            "var inter=(edit||tag==='A'||tag==='BUTTON'||tag==='SELECT'||node.getAttribute('role')==='button'||node.getAttribute('role')==='link'||typeof node.onclick==='function');"
            "console.log('__NOKIA_OS__:HOVER:'+JSON.stringify({tag:tag,label:(node.innerText||node.value||node.getAttribute('placeholder')||node.getAttribute('aria-label')||'').trim().slice(0,48),href:(node.href||node.getAttribute('href')||'').slice(0,240),edit:edit,inter:inter,x:Math.max(0,Math.min(1,r.left/vw)),y:Math.max(0,Math.min(1,r.top/vh)),w:Math.max(0,Math.min(1,r.width/vw)),h:Math.max(0,Math.min(1,r.height/vh))}));})();";
        frame->ExecuteJavaScript(js, frame->GetURL(), 0);
    }
}

void api_activate_node(void* ctx, int32_t tabId, int32_t, float normX, float normY) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    bool jsEnabled = true;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        jsEnabled = s->jsEnabled;
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser) return;
    if (jsEnabled) {
        if (CefRefPtr<CefFrame> frame = browser->GetMainFrame()) {
            const float cx = std::clamp(normX, 0.0f, 1.0f);
            const float cy = std::clamp(normY, 0.0f, 1.0f);
            const std::string js =
                "(function(){var x=Math.round((window.innerWidth||1)*" + std::to_string(cx) +
                "),y=Math.round((window.innerHeight||1)*" + std::to_string(cy) +
                ");var el=document.elementFromPoint(x,y);if(!el)return;"
                "var node=el.closest('a,button,input,textarea,select,[role=button],[role=link]')||el;"
                "var tag=(node.tagName||'').toUpperCase(),type=(node.getAttribute('type')||'text').toLowerCase();"
                "var edit=(tag==='TEXTAREA'||node.isContentEditable||(tag==='INPUT'&&type!=='submit'&&type!=='button'&&type!=='checkbox'&&type!=='radio'&&type!=='hidden'));"
                "if(edit){node.focus();var lbl=(node.getAttribute('aria-label')||node.getAttribute('placeholder')||node.getAttribute('name')||'Text').replace(/[\\t\\r\\n]/g,' ').slice(0,40);"
                "var val=(node.value!=null?String(node.value):(node.innerText||'')).replace(/[\\t\\r\\n]/g,' ').slice(0,500);"
                "console.log('__NOKIA_OS__:EDIT:'+type+'\\t'+lbl+'\\t'+val);}else{node.click();}})();";
            frame->ExecuteJavaScript(js, frame->GetURL(), 0);
            return;
        }
    }
    api_send_pointer_event(ctx, tabId, normX, normY, NOKIA_CHROMIUM_POINTER_DOWN);
    api_send_pointer_event(ctx, tabId, normX, normY, NOKIA_CHROMIUM_POINTER_UP);
}

void api_inject_text(void* ctx, int32_t tabId, const char* text, bool replaceAll) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s || !text) return;
    CefRefPtr<CefBrowser> browser;
    bool jsEnabled = true;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        jsEnabled = s->jsEnabled;
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser || !jsEnabled) return;
    if (CefRefPtr<CefFrame> frame = browser->GetMainFrame()) {
        const std::string quoted = jsonQuoteString(text);
        const std::string rep = replaceAll ? "true" : "false";
        const std::string js =
            "(function(){var el=document.activeElement;if(!el)return;var tag=(el.tagName||'').toUpperCase();var txt=" +
            quoted +
            ";if(tag==='INPUT'||tag==='TEXTAREA'){if(" + rep +
            "||typeof el.selectionStart!=='number'||typeof el.selectionEnd!=='number'){el.value=txt;}"
            "else{var s=el.selectionStart,e=el.selectionEnd,v=el.value||'';el.value=v.slice(0,s)+txt+v.slice(e);"
            "var c=s+txt.length;try{el.setSelectionRange(c,c);}catch(_){}}"
            "el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}"
            "else if(el.isContentEditable){if(" + rep + "){el.innerText=txt;}else if(document.execCommand){document.execCommand('insertText',false,txt);}"
            "else{el.innerText=(el.innerText||'')+txt;}el.dispatchEvent(new Event('input',{bubbles:true}));}})();";
        frame->ExecuteJavaScript(js, frame->GetURL(), 0);
    }
}

void api_read_selection(void* ctx, int32_t tabId) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    CefRefPtr<CefBrowser> browser;
    bool jsEnabled = true;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        jsEnabled = s->jsEnabled;
        browser = resolveBrowserLocked(*s, tabId);
    }
    if (!browser || !jsEnabled) return;
    if (CefRefPtr<CefFrame> frame = browser->GetMainFrame()) {
        static constexpr const char* kJsSel =
            "(function(){var el=document.activeElement;var sel='';"
            "if(el&&(el.tagName==='INPUT'||el.tagName==='TEXTAREA')&&typeof el.selectionStart==='number'&&typeof el.selectionEnd==='number'&&el.selectionEnd>el.selectionStart){"
            "sel=(el.value||'').slice(el.selectionStart,el.selectionEnd);}else if(window.getSelection){sel=window.getSelection().toString();}"
            "console.log('__NOKIA_OS__:SEL:'+sel);})();";
        frame->ExecuteJavaScript(kJsSel, frame->GetURL(), 0);
    }
}

void api_set_download_dir(void* ctx, const char* downloadDirPath) {
    auto* s = static_cast<NokiaCefWrapperState*>(ctx);
    if (!s) return;
    std::lock_guard<std::mutex> lock(s->mu);
    s->downloadDir = downloadDirPath ? downloadDirPath : "";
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
    api_set_app_profile,
    api_scan_focus_nodes,
    api_inspect_at_pointer,
    api_inject_text,
    api_read_selection,
    api_set_download_dir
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
