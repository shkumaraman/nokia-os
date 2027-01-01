#include "../nokia_wpe_c_api.h"

#if defined(NOKIA_HAS_WPE_WEBKIT)

#include <glib.h>
#include <wayland-server-core.h>
#include <wayland-server-protocol.h>
#include <wpe/fdo.h>
#include <wpe/unstable/initialize-shm.h>
#include <wpe/webkit.h>
#include <wpe/wpe.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <functional>
#include <future>
#include <map>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <utility>
#include <vector>

namespace {

std::mutex g_wpeLoaderMu;
bool g_wpeLoaderReady = false;

bool ensureWpeLoaderInitialized() {
    std::lock_guard<std::mutex> lock(g_wpeLoaderMu);
    if (g_wpeLoaderReady) return true;
    if (!wpe_loader_init("libWPEBackend-fdo-1.0.so.1") &&
        !wpe_loader_init("libWPEBackend-fdo-1.0.so")) {
        return false;
    }
    wpe_fdo_initialize_shm();
    g_wpeLoaderReady = true;
    return true;
}

std::string jsonEscape(const std::string& in) {
    std::string out;
    out.reserve(in.size() + 2);
    out.push_back('"');
    for (unsigned char c : in) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c >= 0x20) out.push_back(static_cast<char>(c));
                break;
        }
    }
    out.push_back('"');
    return out;
}

struct WpeWrapperState;

struct WpeTabState {
    int32_t tabId = 1;
    struct wpe_view_backend_exportable_fdo* exportable = nullptr;
    WebKitWebView* webView = nullptr;
    std::string lastUrl;
    std::string lastTitle;
    bool tlsVerified = true;
    std::unique_ptr<std::pair<WpeWrapperState*, WpeTabState*>> callbackCtx;
};

struct WpeWrapperState {
    std::mutex mu;
    NokiaWpeHostCallbacksV1 callbacks{};
    std::atomic<bool> initialized{false};
    std::atomic<int32_t> width{480};
    std::atomic<int32_t> height{600};
    float dsf = 1.0f;
    std::atomic<int32_t> zoomPercent{100};
    std::atomic<int32_t> activeTabId{1};
    bool jsEnabled = true;
    bool imagesEnabled = true;
    bool cookiesEnabled = true;
    bool tlsRequired = true;
    std::string userAgent;
    std::string downloadDir;

    std::vector<uint8_t> rgbaFrame;
    int32_t frameW = 0;
    int32_t frameH = 0;

    GMainContext* mainCtx = nullptr;
    GMainLoop* mainLoop = nullptr;
    std::thread loopThread;
    WebKitWebContext* webCtx = nullptr;
#if defined(NOKIA_WPE_API_2_0)
    WebKitNetworkSession* netSession = nullptr;
#endif
    std::map<int32_t, std::unique_ptr<WpeTabState>> tabs;
    std::atomic<bool> stopping{false};
};

struct InvokeTask {
    std::function<void()> fn;
};

gboolean runInvokeTask(gpointer data) {
    auto* task = static_cast<InvokeTask*>(data);
    if (task && task->fn) task->fn();
    delete task;
    return G_SOURCE_REMOVE;
}

void postToLoop(WpeWrapperState* s, std::function<void()> fn) {
    if (!s || !s->mainCtx || s->stopping.load()) return;
    if (g_main_context_is_owner(s->mainCtx)) {
        fn();
        return;
    }
    auto* task = new InvokeTask{std::move(fn)};
    g_main_context_invoke(s->mainCtx, runInvokeTask, task);
}

template <typename R>
R callOnLoopSync(WpeWrapperState* s, std::function<R()> fn, R fallback) {
    if (!s || !s->mainCtx || s->stopping.load()) return fallback;
    if (g_main_context_is_owner(s->mainCtx)) {
        return fn();
    }
    auto promise = std::make_shared<std::promise<R>>();
    auto fut = promise->get_future();
    postToLoop(s, [promise, fn = std::move(fn)]() {
        promise->set_value(fn());
    });
    if (fut.wait_for(std::chrono::seconds(5)) != std::future_status::ready) {
        return fallback;
    }
    return fut.get();
}

void emitNavigation(WpeWrapperState* s, WpeTabState* tab, int32_t loadState, int32_t progress, const char* err) {
    NokiaWpeHostCallbacksV1 cb{};
    {
        std::lock_guard<std::mutex> lock(s->mu);
        cb = s->callbacks;
    }
    if (!cb.on_navigation_state || !tab || !tab->webView) return;
    const char* uri = webkit_web_view_get_uri(tab->webView);
    const char* title = webkit_web_view_get_title(tab->webView);
    if (uri && uri[0] != '\0') tab->lastUrl = uri;
    if (title && title[0] != '\0') tab->lastTitle = title;
    NokiaWpeNavigationEventV1 ev{};
    ev.tab_id = tab->tabId;
    ev.url = tab->lastUrl.c_str();
    ev.title = tab->lastTitle.c_str();
    ev.load_state = loadState;
    ev.progress = progress;
    ev.tls_verified = tab->tlsVerified;
    ev.error_text = err ? err : "";
    ev.can_go_back = webkit_web_view_can_go_back(tab->webView) != FALSE;
    ev.can_go_forward = webkit_web_view_can_go_forward(tab->webView) != FALSE;
    cb.on_navigation_state(cb.user_data, &ev);
}

void onShmExported(void* data, struct wpe_fdo_shm_exported_buffer* buffer) {
    auto* s = static_cast<WpeWrapperState*>(data);
    if (!s || !buffer) return;
    WpeTabState* active = nullptr;
    const int32_t curActive = s->activeTabId.load();
    {
        auto it = s->tabs.find(curActive);
        if (it != s->tabs.end()) active = it->second.get();
    }
    struct wl_resource* res = wpe_fdo_shm_exported_buffer_get_resource(buffer);
    struct wl_shm_buffer* shm = res ? wl_shm_buffer_get(res) : nullptr;
    int32_t outW = 0;
    int32_t outH = 0;
    if (shm) {
        wl_shm_buffer_begin_access(shm);
        const int32_t w = wl_shm_buffer_get_width(shm);
        const int32_t h = wl_shm_buffer_get_height(shm);
        const int32_t stride = wl_shm_buffer_get_stride(shm);
        const uint32_t fmt = wl_shm_buffer_get_format(shm);
        const auto* src = static_cast<const uint8_t*>(wl_shm_buffer_get_data(shm));
        if (src && w > 0 && h > 0 && stride >= w * 4) {
            std::lock_guard<std::mutex> lock(s->mu);
            s->rgbaFrame.resize(static_cast<size_t>(w) * static_cast<size_t>(h) * 4u);
            s->frameW = w;
            s->frameH = h;
            const bool isArgbOrXrgb = (fmt == WL_SHM_FORMAT_ARGB8888 || fmt == WL_SHM_FORMAT_XRGB8888);
            const bool opaque = (fmt == WL_SHM_FORMAT_XRGB8888 || fmt == WL_SHM_FORMAT_XBGR8888);
            for (int32_t y = 0; y < h; ++y) {
                const uint8_t* srcRow = src + static_cast<size_t>(y) * static_cast<size_t>(stride);
                uint8_t* dstRow = s->rgbaFrame.data() + static_cast<size_t>(y) * static_cast<size_t>(w) * 4u;
                for (int32_t x = 0; x < w; ++x) {
                    if (isArgbOrXrgb) {
                        dstRow[x * 4 + 0] = srcRow[x * 4 + 2];
                        dstRow[x * 4 + 1] = srcRow[x * 4 + 1];
                        dstRow[x * 4 + 2] = srcRow[x * 4 + 0];
                        dstRow[x * 4 + 3] = opaque ? 0xFFu : srcRow[x * 4 + 3];
                    } else {
                        dstRow[x * 4 + 0] = srcRow[x * 4 + 0];
                        dstRow[x * 4 + 1] = srcRow[x * 4 + 1];
                        dstRow[x * 4 + 2] = srcRow[x * 4 + 2];
                        dstRow[x * 4 + 3] = opaque ? 0xFFu : srcRow[x * 4 + 3];
                    }
                }
            }
            outW = w;
            outH = h;
        }
        wl_shm_buffer_end_access(shm);
    }
    if (active && active->exportable) {
        wpe_view_backend_exportable_fdo_dispatch_release_shm_exported_buffer(active->exportable, buffer);
        wpe_view_backend_exportable_fdo_dispatch_frame_complete(active->exportable);
    }
    if (outW > 0 && outH > 0) {
        NokiaWpeHostCallbacksV1 cb{};
        int32_t tabId = s->activeTabId.load();
        {
            std::lock_guard<std::mutex> lock(s->mu);
            cb = s->callbacks;
        }
        if (cb.on_frame_ready) {
            cb.on_frame_ready(cb.user_data, tabId, outW, outH);
        }
    }
}

void onLoadChanged(WebKitWebView*, WebKitLoadEvent ev, gpointer userData) {
    auto* pair = static_cast<std::pair<WpeWrapperState*, WpeTabState*>*>(userData);
    if (!pair || !pair->first || !pair->second) return;
    auto* s = pair->first;
    auto* tab = pair->second;
    switch (ev) {
        case WEBKIT_LOAD_STARTED:
            tab->tlsVerified = true;
            emitNavigation(s, tab, NOKIA_WPE_LOAD_LOADING, 15, "");
            break;
        case WEBKIT_LOAD_COMMITTED:
            emitNavigation(s, tab, NOKIA_WPE_LOAD_LOADING, 60, "");
            break;
        case WEBKIT_LOAD_FINISHED:
            emitNavigation(s, tab, NOKIA_WPE_LOAD_LOADED, 100, "");
            break;
        default:
            break;
    }
}

gboolean onLoadFailed(WebKitWebView*, WebKitLoadEvent, gchar* failingUri, GError* error, gpointer userData) {
    auto* pair = static_cast<std::pair<WpeWrapperState*, WpeTabState*>*>(userData);
    if (!pair || !pair->first || !pair->second) return FALSE;
    if (failingUri) pair->second->lastUrl = failingUri;
    emitNavigation(pair->first, pair->second, NOKIA_WPE_LOAD_FAILED, 100,
                   (error && error->message) ? error->message : "Load failed");
    return FALSE;
}

gboolean onTlsFailed(WebKitWebView*, gchar* failingUri, GTlsCertificate*, GTlsCertificateFlags, gpointer userData) {
    auto* pair = static_cast<std::pair<WpeWrapperState*, WpeTabState*>*>(userData);
    if (!pair || !pair->first || !pair->second) return TRUE;
    pair->second->tlsVerified = false;
    if (failingUri) pair->second->lastUrl = failingUri;
    emitNavigation(pair->first, pair->second, NOKIA_WPE_LOAD_FAILED, 100, "TLS certificate error");
    return TRUE;
}

void onDownloadStarted(GObject*, WebKitDownload* download, gpointer userData) {
    auto* s = static_cast<WpeWrapperState*>(userData);
    if (!s || !download) return;
    NokiaWpeHostCallbacksV1 cb{};
    int32_t tabId = 1;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        cb = s->callbacks;
        tabId = s->activeTabId.load();
    }
    WebKitURIRequest* req = webkit_download_get_request(download);
    const char* uri = req ? webkit_uri_request_get_uri(req) : "";
    const char* dest = webkit_download_get_destination(download);
    if (cb.on_download_requested) {
        cb.on_download_requested(cb.user_data, tabId, dest ? dest : "download.bin", uri ? uri : "",
                                 "application/octet-stream", -1, "");
    }
    webkit_download_cancel(download);
}

void applySettingsToView(WpeWrapperState* s, WebKitWebView* view) {
    if (!s || !view) return;
    WebKitSettings* st = webkit_web_view_get_settings(view);
    if (!st) return;
    webkit_settings_set_enable_javascript(st, s->jsEnabled ? TRUE : FALSE);
    webkit_settings_set_auto_load_images(st, s->imagesEnabled ? TRUE : FALSE);
    webkit_settings_set_enable_page_cache(st, FALSE);
    webkit_settings_set_enable_dns_prefetching(st, FALSE);
    if (!s->userAgent.empty()) {
        webkit_settings_set_user_agent(st, s->userAgent.c_str());
    }
    const double zoom = std::clamp(static_cast<double>(s->zoomPercent.load()) / 100.0, 0.5, 2.5);
    webkit_web_view_set_zoom_level(view, zoom);
}

void runJs(WebKitWebView* view, const std::string& script, GAsyncReadyCallback cb, gpointer userData) {
    if (!view || script.empty()) return;
#if WEBKIT_CHECK_VERSION(2, 40, 0)
    webkit_web_view_evaluate_javascript(view, script.c_str(), static_cast<gssize>(script.size()),
                                        nullptr, nullptr, nullptr, cb, userData);
#else
    webkit_web_view_run_javascript(view, script.c_str(), nullptr, cb, userData);
#endif
}

struct JsCallbackCtx {
    WpeWrapperState* state = nullptr;
    int32_t tabId = 1;
    int32_t kind = 0; // 0=focus, 1=hover, 2=selection
};

void onJsResult(GObject* source, GAsyncResult* res, gpointer userData) {
    std::unique_ptr<JsCallbackCtx> ctx(static_cast<JsCallbackCtx*>(userData));
    auto* view = WEBKIT_WEB_VIEW(source);
    if (!ctx || !ctx->state || !view) return;
    GError* err = nullptr;
    std::string str;
#if WEBKIT_CHECK_VERSION(2, 40, 0)
    JSCValue* val = webkit_web_view_evaluate_javascript_finish(view, res, &err);
    if (val) {
        if (jsc_value_is_string(val)) {
            gchar* s = jsc_value_to_string(val);
            if (s) { str = s; g_free(s); }
        }
        g_object_unref(val);
    }
#else
    WebKitJavascriptResult* jsRes = webkit_web_view_run_javascript_finish(view, res, &err);
    if (jsRes) {
        JSCValue* val = webkit_javascript_result_get_js_value(jsRes);
        if (val && jsc_value_is_string(val)) {
            gchar* s = jsc_value_to_string(val);
            if (s) { str = s; g_free(s); }
        }
        webkit_javascript_result_unref(jsRes);
    }
#endif
    if (err) g_error_free(err);
    NokiaWpeHostCallbacksV1 cb{};
    {
        std::lock_guard<std::mutex> lock(ctx->state->mu);
        cb = ctx->state->callbacks;
    }
    if (ctx->kind == 0 && cb.on_focus_nodes_json) {
        cb.on_focus_nodes_json(cb.user_data, ctx->tabId, str.empty() ? "[]" : str.c_str());
    } else if (ctx->kind == 1 && cb.on_pointer_hover_json) {
        cb.on_pointer_hover_json(cb.user_data, ctx->tabId, str.empty() ? "{}" : str.c_str());
    } else if (ctx->kind == 2 && cb.on_selection_read) {
        cb.on_selection_read(cb.user_data, ctx->tabId, str.c_str());
    }
}

void ensureTabOnLoop(WpeWrapperState* s, int32_t tabId) {
    if (!s || s->tabs.find(tabId) != s->tabs.end()) return;
    if (!ensureWpeLoaderInitialized()) return;

    auto tab = std::make_unique<WpeTabState>();
    tab->tabId = tabId;

    static struct wpe_view_backend_exportable_fdo_client kFdoClient = []() {
        struct wpe_view_backend_exportable_fdo_client c{};
        c.export_shm_buffer = onShmExported;
        return c;
    }();

    tab->exportable = wpe_view_backend_exportable_fdo_create(
        &kFdoClient,
        s,
        static_cast<uint32_t>(std::max<int32_t>(1, s->width.load())),
        static_cast<uint32_t>(std::max<int32_t>(1, s->height.load()))
    );
    if (!tab->exportable) return;
    struct wpe_view_backend* rawBackend = wpe_view_backend_exportable_fdo_get_view_backend(tab->exportable);
    WebKitWebViewBackend* wkBackend = webkit_web_view_backend_new(rawBackend, nullptr, nullptr);
    tab->webView = WEBKIT_WEB_VIEW(g_object_new(
        WEBKIT_TYPE_WEB_VIEW,
        "backend", wkBackend,
        "web-context", s->webCtx,
#if defined(NOKIA_WPE_API_2_0)
        "network-session", s->netSession,
#endif
        nullptr
    ));
    if (!tab->webView) {
        wpe_view_backend_exportable_fdo_destroy(tab->exportable);
        return;
    }

    tab->callbackCtx = std::make_unique<std::pair<WpeWrapperState*, WpeTabState*>>(s, tab.get());
    auto* pair = tab->callbackCtx.get();
    g_signal_connect(tab->webView, "load-changed", G_CALLBACK(onLoadChanged), pair);
    g_signal_connect(tab->webView, "load-failed", G_CALLBACK(onLoadFailed), pair);
    g_signal_connect(tab->webView, "load-failed-with-tls-errors", G_CALLBACK(onTlsFailed), pair);
    applySettingsToView(s, tab->webView);
    s->tabs[tabId] = std::move(tab);
}

void destroyTabOnLoop(WpeWrapperState* s, int32_t tabId) {
    auto it = s->tabs.find(tabId);
    if (it == s->tabs.end()) return;
    if (it->second->webView) {
        g_object_unref(it->second->webView);
        it->second->webView = nullptr;
    }
    if (it->second->exportable) {
        wpe_view_backend_exportable_fdo_destroy(it->second->exportable);
        it->second->exportable = nullptr;
    }
    s->tabs.erase(it);
}

WebKitWebView* activeView(WpeWrapperState* s, int32_t tabId) {
    auto it = s->tabs.find(tabId);
    if (it == s->tabs.end()) return nullptr;
    return it->second->webView;
}

void* apiCreate() {
    return new WpeWrapperState();
}

void stopLoopThread(WpeWrapperState* s) {
    if (!s) return;
    s->stopping.store(true);
    if (s->mainCtx && s->mainLoop) {
        GMainLoop* loop = s->mainLoop;
        g_main_context_invoke(s->mainCtx, [](gpointer data) -> gboolean {
            g_main_loop_quit(static_cast<GMainLoop*>(data));
            return G_SOURCE_REMOVE;
        }, loop);
        g_main_context_wakeup(s->mainCtx);
    }
    if (s->loopThread.joinable()) {
        s->loopThread.join();
    }
    if (s->mainLoop) {
        g_main_loop_unref(s->mainLoop);
        s->mainLoop = nullptr;
    }
    if (s->mainCtx) {
        g_main_context_unref(s->mainCtx);
        s->mainCtx = nullptr;
    }
}

void apiDestroy(void* ctx) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s) return;
    stopLoopThread(s);
    delete s;
}

const char* apiVersionString(void*) {
#if defined(NOKIA_WPE_API_2_0)
    return "WPE WebKit 2.0 (FDO SHM Offscreen)";
#else
    return "WPE WebKit (FDO SHM Offscreen)";
#endif
}

void apiSetCallbacks(void* ctx, const NokiaWpeHostCallbacksV1* callbacks) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s) return;
    std::lock_guard<std::mutex> lock(s->mu);
    s->callbacks = callbacks ? *callbacks : NokiaWpeHostCallbacksV1{};
}

bool apiInitialize(void* ctx, const NokiaWpeConfigV1* config) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s || !config) return false;
    if (!ensureWpeLoaderInitialized()) return false;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        s->jsEnabled = config->js_enabled;
        s->imagesEnabled = config->images_enabled;
        s->cookiesEnabled = config->cookies_enabled;
        s->tlsRequired = config->tls_required;
        s->zoomPercent.store(config->zoom_percent > 0 ? config->zoom_percent : 100);
        s->userAgent = config->user_agent ? config->user_agent : "";
    }
    if (!s->mainCtx) {
        s->stopping.store(false);
        s->mainCtx = g_main_context_new();
        s->mainLoop = g_main_loop_new(s->mainCtx, FALSE);
        std::promise<bool> ready;
        auto fut = ready.get_future();
        s->loopThread = std::thread([s, &ready]() {
            g_main_context_push_thread_default(s->mainCtx);
            s->webCtx = webkit_web_context_new();
            webkit_web_context_set_cache_model(s->webCtx, WEBKIT_CACHE_MODEL_DOCUMENT_VIEWER);
#if defined(NOKIA_WPE_API_2_0)
            s->netSession = webkit_network_session_new_ephemeral();
            webkit_network_session_set_tls_errors_policy(s->netSession, WEBKIT_TLS_ERRORS_POLICY_FAIL);
            g_signal_connect(s->netSession, "download-started", G_CALLBACK(onDownloadStarted), s);
            WebKitCookieManager* cm = webkit_network_session_get_cookie_manager(s->netSession);
            if (cm) {
                webkit_cookie_manager_set_accept_policy(cm, s->cookiesEnabled ? WEBKIT_COOKIE_POLICY_ACCEPT_NO_THIRD_PARTY : WEBKIT_COOKIE_POLICY_ACCEPT_NEVER);
            }
#else
            g_signal_connect(s->webCtx, "download-started", G_CALLBACK(onDownloadStarted), s);
            webkit_web_context_set_tls_errors_policy(s->webCtx, WEBKIT_TLS_ERRORS_POLICY_FAIL);
#endif
            ready.set_value(true);
            if (!s->stopping.load()) {
                g_main_loop_run(s->mainLoop);
            }
            std::vector<int32_t> ids;
            for (const auto& [id, t] : s->tabs) {
                (void)t;
                ids.push_back(id);
            }
            for (int32_t id : ids) destroyTabOnLoop(s, id);
#if defined(NOKIA_WPE_API_2_0)
            if (s->netSession) { g_object_unref(s->netSession); s->netSession = nullptr; }
#endif
            if (s->webCtx) { g_object_unref(s->webCtx); s->webCtx = nullptr; }
            g_main_context_pop_thread_default(s->mainCtx);
        });
        fut.wait();
    }
    s->initialized = true;
    return true;
}

void apiShutdown(void* ctx) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s) return;
    s->initialized = false;
    stopLoopThread(s);
}

void apiSetViewport(void* ctx, int32_t w, int32_t h, float dsf) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s || w <= 0 || h <= 0) return;
    s->width.store(w);
    s->height.store(h);
    s->dsf = dsf > 0.0f ? dsf : 1.0f;
    postToLoop(s, [s, w, h]() {
        for (auto& [id, tab] : s->tabs) {
            (void)id;
            if (tab->exportable) {
                wpe_view_backend_dispatch_set_size(
                    wpe_view_backend_exportable_fdo_get_view_backend(tab->exportable),
                    static_cast<uint32_t>(w),
                    static_cast<uint32_t>(h)
                );
            }
        }
    });
}

bool apiAttachSurface(void* ctx, void*, int32_t w, int32_t h) {
    apiSetViewport(ctx, w, h, 1.0f);
    return ctx != nullptr && w > 0 && h > 0;
}

void apiDetachSurface(void*) {}

bool apiCopyFrameRgba(void* ctx, uint8_t* dstRgba, int32_t dstStrideBytes, int32_t w, int32_t h) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s || !dstRgba || w <= 0 || h <= 0 || dstStrideBytes < w * 4) return false;
    std::lock_guard<std::mutex> lock(s->mu);
    if (s->rgbaFrame.empty() || s->frameW <= 0 || s->frameH <= 0) return false;
    const int32_t copyW = std::min(w, s->frameW);
    const int32_t copyH = std::min(h, s->frameH);
    for (int32_t y = 0; y < copyH; ++y) {
        std::memcpy(
            dstRgba + static_cast<size_t>(y) * static_cast<size_t>(dstStrideBytes),
            s->rgbaFrame.data() + static_cast<size_t>(y) * static_cast<size_t>(s->frameW) * 4u,
            static_cast<size_t>(copyW) * 4u
        );
    }
    return true;
}

void apiApplySettings(void* ctx, const NokiaWpeConfigV1* config) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s || !config) return;
    bool cookiesEnabled = true;
    {
        std::lock_guard<std::mutex> lock(s->mu);
        s->jsEnabled = config->js_enabled;
        s->imagesEnabled = config->images_enabled;
        s->cookiesEnabled = config->cookies_enabled;
        s->tlsRequired = config->tls_required;
        cookiesEnabled = s->cookiesEnabled;
        s->zoomPercent.store(config->zoom_percent > 0 ? config->zoom_percent : 100);
        if (config->user_agent) s->userAgent = config->user_agent;
    }
    postToLoop(s, [s, cookiesEnabled]() {
#if defined(NOKIA_WPE_API_2_0)
        if (s->netSession) {
            WebKitCookieManager* cm = webkit_network_session_get_cookie_manager(s->netSession);
            if (cm) {
                webkit_cookie_manager_set_accept_policy(cm, cookiesEnabled ? WEBKIT_COOKIE_POLICY_ACCEPT_NO_THIRD_PARTY : WEBKIT_COOKIE_POLICY_ACCEPT_NEVER);
            }
        }
#else
        (void)cookiesEnabled;
#endif
        for (auto& [id, tab] : s->tabs) {
            (void)id;
            applySettingsToView(s, tab->webView);
        }
    });
}

void apiApplyMemoryPressure(void* ctx, int32_t level) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s || level < 2) return;
    postToLoop(s, [s]() {
#if defined(NOKIA_WPE_API_2_0)
        if (s->netSession) {
            WebKitWebsiteDataManager* dm = webkit_network_session_get_website_data_manager(s->netSession);
            if (dm) {
                webkit_website_data_manager_clear(dm, WEBKIT_WEBSITE_DATA_MEMORY_CACHE, 0, nullptr, nullptr, nullptr);
            }
        }
#else
        if (s->webCtx) {
            webkit_web_context_clear_cache(s->webCtx);
        }
#endif
        std::vector<int32_t> drop;
        const int32_t curActive = s->activeTabId.load();
        for (const auto& [id, tab] : s->tabs) {
            (void)tab;
            if (id != curActive) drop.push_back(id);
        }
        for (int32_t id : drop) destroyTabOnLoop(s, id);
    });
}

void apiClearBrowsingData(void* ctx) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s) return;
    postToLoop(s, [s]() {
#if defined(NOKIA_WPE_API_2_0)
        if (s->netSession) {
            WebKitWebsiteDataManager* dm = webkit_network_session_get_website_data_manager(s->netSession);
            if (dm) {
                webkit_website_data_manager_clear(dm, WEBKIT_WEBSITE_DATA_ALL, 0, nullptr, nullptr, nullptr);
            }
        }
#else
        if (s->webCtx) {
            webkit_web_context_clear_cache(s->webCtx);
        }
#endif
    });
}

bool apiLoadUrl(void* ctx, int32_t tabId, const char* url) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s || !url || url[0] == '\0') return false;
    std::string target(url);
    s->activeTabId.store(tabId);
    postToLoop(s, [s, tabId, target]() {
        ensureTabOnLoop(s, tabId);
        if (WebKitWebView* view = activeView(s, tabId)) {
            webkit_web_view_load_uri(view, target.c_str());
        }
    });
    return true;
}

void apiStopLoading(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId]() {
        if (WebKitWebView* view = activeView(s, tabId)) webkit_web_view_stop_loading(view);
    });
}

void apiReload(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId]() {
        if (WebKitWebView* view = activeView(s, tabId)) webkit_web_view_reload(view);
    });
}

bool apiGoBack(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    return callOnLoopSync<bool>(s, [s, tabId]() -> bool {
        WebKitWebView* view = activeView(s, tabId);
        if (!view || !webkit_web_view_can_go_back(view)) return false;
        webkit_web_view_go_back(view);
        return true;
    }, false);
}

bool apiGoForward(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    return callOnLoopSync<bool>(s, [s, tabId]() -> bool {
        WebKitWebView* view = activeView(s, tabId);
        if (!view || !webkit_web_view_can_go_forward(view)) return false;
        webkit_web_view_go_forward(view);
        return true;
    }, false);
}

void apiCreateTab(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId]() { ensureTabOnLoop(s, tabId); });
}

void apiActivateTab(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s) return;
    s->activeTabId.store(tabId);
    postToLoop(s, [s, tabId]() { ensureTabOnLoop(s, tabId); });
}

void apiCloseTab(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId]() { destroyTabOnLoop(s, tabId); });
}

void apiEvictBackgroundRenderers(void* ctx, int32_t keepTabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, keepTabId]() {
        std::vector<int32_t> drop;
        for (const auto& [id, tab] : s->tabs) {
            (void)tab;
            if (id != keepTabId) drop.push_back(id);
        }
        for (int32_t id : drop) destroyTabOnLoop(s, id);
    });
}

void apiSendKeyEvent(void* ctx, int32_t tabId, int32_t halKeyCode, bool pressed, bool) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId, halKeyCode, pressed]() {
        auto it = s->tabs.find(tabId);
        if (it == s->tabs.end() || !it->second->exportable) return;
        struct wpe_input_keyboard_event ev{};
        ev.pressed = pressed;
        ev.hardware_key_code = static_cast<uint32_t>(halKeyCode);
        ev.key_code = static_cast<uint32_t>(halKeyCode);
        wpe_view_backend_dispatch_keyboard_event(
            wpe_view_backend_exportable_fdo_get_view_backend(it->second->exportable),
            &ev
        );
    });
}

void apiSendPointerEvent(void* ctx, int32_t tabId, float normX, float normY, int32_t eventKind) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId, normX, normY, eventKind]() {
        auto it = s->tabs.find(tabId);
        if (it == s->tabs.end() || !it->second->exportable) return;
        struct wpe_input_pointer_event ev{};
        ev.x = static_cast<int32_t>(std::clamp(normX, 0.0f, 1.0f) * static_cast<float>(s->width.load()));
        ev.y = static_cast<int32_t>(std::clamp(normY, 0.0f, 1.0f) * static_cast<float>(s->height.load()));
        if (eventKind == NOKIA_WPE_POINTER_MOVE) {
            ev.type = wpe_input_pointer_event_type_motion;
        } else {
            ev.type = wpe_input_pointer_event_type_button;
            ev.button = 1;
            ev.state = (eventKind == NOKIA_WPE_POINTER_DOWN) ? 1u : 0u;
        }
        wpe_view_backend_dispatch_pointer_event(
            wpe_view_backend_exportable_fdo_get_view_backend(it->second->exportable),
            &ev
        );
    });
}

void apiScrollBy(void* ctx, int32_t tabId, int32_t dx, int32_t dy) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId, dx, dy]() {
        if (WebKitWebView* view = activeView(s, tabId)) {
            runJs(view, "window.scrollBy(" + std::to_string(dx) + "," + std::to_string(dy) + ");", nullptr, nullptr);
        }
    });
}

void apiScrollToEdge(void* ctx, int32_t tabId, bool bottom) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId, bottom]() {
        if (WebKitWebView* view = activeView(s, tabId)) {
            const std::string js = bottom
                ? "window.scrollTo(0, document.documentElement.scrollHeight);"
                : "window.scrollTo(0, 0);";
            runJs(view, js, nullptr, nullptr);
        }
    });
}

void apiActivateNode(void* ctx, int32_t tabId, int32_t, float normX, float normY) {
    apiSendPointerEvent(ctx, tabId, normX, normY, NOKIA_WPE_POINTER_DOWN);
    apiSendPointerEvent(ctx, tabId, normX, normY, NOKIA_WPE_POINTER_UP);
}

void apiSetZoomPercent(void* ctx, int32_t tabId, int32_t zoomPercent, int32_t) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s) return;
    s->zoomPercent.store(std::clamp(zoomPercent, 50, 250));
    postToLoop(s, [s, tabId]() {
        if (WebKitWebView* view = activeView(s, tabId)) {
            webkit_web_view_set_zoom_level(view, static_cast<double>(s->zoomPercent.load()) / 100.0);
        }
    });
}

void apiSetAppProfile(void*, int32_t) {}

void apiScanFocusNodes(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId]() {
        WebKitWebView* view = activeView(s, tabId);
        if (!view) return;
        static const char* kJs =
            "(function(){var els=document.querySelectorAll('a,button,input,textarea,select,[role=button]');"
            "var out=[];var w=window.innerWidth||1,h=window.innerHeight||1;"
            "for(var i=0;i<Math.min(els.length,60);i++){var e=els[i],r=e.getBoundingClientRect();"
            "if(r.width<=1||r.height<=1)continue;"
            "out.push({id:i+1,tag:e.tagName,label:(e.innerText||e.value||e.placeholder||'').slice(0,48),"
            "href:e.href||'',x:r.left/w,y:r.top/h,w:r.width/w,h:r.height/h,"
            "edit:(e.tagName==='INPUT'||e.tagName==='TEXTAREA'),inter:true});}"
            "return JSON.stringify(out);})()";
        runJs(view, kJs, onJsResult, new JsCallbackCtx{s, tabId, 0});
    });
}

void apiInspectAtPointer(void* ctx, int32_t tabId, float normX, float normY) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId, normX, normY]() {
        WebKitWebView* view = activeView(s, tabId);
        if (!view) return;
        const std::string js =
            "(function(){var w=window.innerWidth||1,h=window.innerHeight||1;"
            "var e=document.elementFromPoint(" + std::to_string(normX) + "*w," + std::to_string(normY) + "*h);"
            "if(!e)return '{}';var r=e.getBoundingClientRect();"
            "return JSON.stringify({tag:e.tagName,label:(e.innerText||e.value||'').slice(0,48),"
            "href:e.href||'',edit:(e.tagName==='INPUT'||e.tagName==='TEXTAREA'),"
            "inter:(e.tagName==='A'||e.tagName==='BUTTON'||e.tagName==='INPUT'),"
            "x:r.left/w,y:r.top/h,w:r.width/w,h:r.height/h});})()";
        runJs(view, js, onJsResult, new JsCallbackCtx{s, tabId, 1});
    });
}

void apiInjectText(void* ctx, int32_t tabId, const char* text, bool replaceAll) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    std::string payload = text ? text : "";
    postToLoop(s, [s, tabId, payload, replaceAll]() {
        WebKitWebView* view = activeView(s, tabId);
        if (!view) return;
        const std::string js =
            "(function(){var e=document.activeElement;if(!e)return;"
            "if('value' in e){e.value=" + std::string(replaceAll ? "" : "(e.value||'')+") + jsonEscape(payload) +
            ";e.dispatchEvent(new Event('input',{bubbles:true}));}})()";
        runJs(view, js, nullptr, nullptr);
    });
}

void apiReadSelection(void* ctx, int32_t tabId) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    postToLoop(s, [s, tabId]() {
        WebKitWebView* view = activeView(s, tabId);
        if (!view) return;
        runJs(view, "(window.getSelection?window.getSelection().toString():'')",
              onJsResult, new JsCallbackCtx{s, tabId, 2});
    });
}

void apiSetDownloadDir(void* ctx, const char* dir) {
    auto* s = static_cast<WpeWrapperState*>(ctx);
    if (!s) return;
    std::lock_guard<std::mutex> lock(s->mu);
    s->downloadDir = dir ? dir : "";
}

const NokiaWpeApiTable kWpeApiV1 = {
    NOKIA_WPE_C_API_VERSION,
    sizeof(NokiaWpeApiTable),
    apiCreate,
    apiDestroy,
    apiVersionString,
    apiInitialize,
    apiShutdown,
    apiSetCallbacks,
    apiSetViewport,
    apiAttachSurface,
    apiDetachSurface,
    apiCopyFrameRgba,
    apiApplySettings,
    apiApplyMemoryPressure,
    apiClearBrowsingData,
    apiLoadUrl,
    apiStopLoading,
    apiReload,
    apiGoBack,
    apiGoForward,
    apiCreateTab,
    apiActivateTab,
    apiCloseTab,
    apiEvictBackgroundRenderers,
    apiSendKeyEvent,
    apiSendPointerEvent,
    apiScrollBy,
    apiScrollToEdge,
    apiActivateNode,
    apiSetZoomPercent,
    apiSetAppProfile,
    apiScanFocusNodes,
    apiInspectAtPointer,
    apiInjectText,
    apiReadSelection,
    apiSetDownloadDir
};

} // namespace

extern "C" bool nokia_wpe_get_api_v1(const NokiaWpeApiTable** out_table) {
    if (!out_table) return false;
    *out_table = &kWpeApiV1;
    return true;
}

#else

extern "C" bool nokia_wpe_get_api_v1(const NokiaWpeApiTable** out_table) {
    if (out_table) *out_table = nullptr;
    return false;
}

#endif
