#include <jni.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "../../browser/backends/chromium/ChromiumContentEngine.hpp"
#include "../../browser/backends/chromium/ChromiumMemoryPolicy.hpp"
#include "../../browser/include/NokiaBrowserEngine.hpp"
#include "../common/ChromiumDynamicLoader.hpp"
#include "nokia_jni_utf.hpp"

#define BLOG_TAG "NokiaBrowserNative"
#define BLOGI(...) __android_log_print(ANDROID_LOG_INFO, BLOG_TAG, __VA_ARGS__)

namespace {
std::mutex g_jniMutex;
JavaVM* g_jvm = nullptr;
jobject g_facadeObj = nullptr;
jmethodID g_midNavState = nullptr;
jmethodID g_midFrameReady = nullptr;
jmethodID g_midFocusNodes = nullptr;
jmethodID g_midPointerHover = nullptr;
jmethodID g_midEditable = nullptr;
jmethodID g_midSelection = nullptr;
jmethodID g_midDownload = nullptr;

std::mutex g_surfaceMutex;
ANativeWindow* g_attachedWindow = nullptr;

class ScopedJniEnv {
public:
    ScopedJniEnv() = default;
    ~ScopedJniEnv() {
        if (attached_ && vm_ != nullptr) {
            vm_->DetachCurrentThread();
        }
    }

    JNIEnv* acquire(JavaVM* vm) noexcept {
        if (vm == nullptr) return nullptr;
        vm_ = vm;
        JNIEnv* env = nullptr;
        const jint status = vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (status == JNI_OK) {
            return env;
        }
        if (status == JNI_EDETACHED) {
            if (vm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
                attached_ = true;
                return env;
            }
        }
        return nullptr;
    }

private:
    JavaVM* vm_ = nullptr;
    bool attached_ = false;
};

void cacheJavaCallbacks(JNIEnv* env, jobject facadeInstance) {
    if (!env || !facadeInstance) return;
    std::lock_guard<std::mutex> lock(g_jniMutex);
    if (g_jvm == nullptr) {
        env->GetJavaVM(&g_jvm);
    }
    if (g_facadeObj == nullptr) {
        g_facadeObj = env->NewGlobalRef(facadeInstance);
    }
    if (g_midNavState != nullptr) {
        return;
    }
    jclass cls = env->GetObjectClass(facadeInstance);
    if (!cls) return;

    auto resolve = [&](const char* name, const char* sig) -> jmethodID {
        jmethodID mid = env->GetMethodID(cls, name, sig);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            return nullptr;
        }
        return mid;
    };

    g_midNavState = resolve(
        "onNativeNavigationState",
        "(ILjava/lang/String;Ljava/lang/String;IIZZZLjava/lang/String;)V"
    );
    g_midFrameReady = resolve("onNativeFrameReady", "(III)V");
    g_midFocusNodes = resolve("onNativeFocusNodesJson", "(ILjava/lang/String;)V");
    g_midPointerHover = resolve("onNativePointerHoverJson", "(ILjava/lang/String;)V");
    g_midEditable = resolve(
        "onNativeEditableActivated",
        "(ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;)V"
    );
    g_midSelection = resolve("onNativeSelectionRead", "(ILjava/lang/String;)V");
    g_midDownload = resolve(
        "onNativeDownloadRequested",
        "(ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;JLjava/lang/String;)V"
    );
    env->DeleteLocalRef(cls);
}

class AndroidBrowserHostObserver final : public nokia::browser::IBrowserHostObserver {
public:
    void onNavigationState(
        int32_t tabId,
        const std::string& url,
        const std::string& title,
        nokia::browser::BrowserLoadState loadState,
        int32_t progress,
        bool tlsVerified,
        bool canGoBack,
        bool canGoForward,
        const std::string& errorText
    ) override {
        JavaVM* vm = nullptr;
        jobject obj = nullptr;
        jmethodID mid = nullptr;
        {
            std::lock_guard<std::mutex> lock(g_jniMutex);
            vm = g_jvm;
            obj = g_facadeObj;
            mid = g_midNavState;
        }
        if (!vm || !obj || !mid) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.acquire(vm);
        if (!env) return;

        jstring jUrl = nokia::jni::toJString(env, url);
        jstring jTitle = nokia::jni::toJString(env, title);
        jstring jErr = nokia::jni::toJString(env, errorText);
        env->CallVoidMethod(
            obj,
            mid,
            static_cast<jint>(tabId),
            jUrl,
            jTitle,
            static_cast<jint>(loadState),
            static_cast<jint>(progress),
            tlsVerified ? JNI_TRUE : JNI_FALSE,
            canGoBack ? JNI_TRUE : JNI_FALSE,
            canGoForward ? JNI_TRUE : JNI_FALSE,
            jErr
        );
        if (env->ExceptionCheck()) env->ExceptionClear();
        env->DeleteLocalRef(jUrl);
        env->DeleteLocalRef(jTitle);
        env->DeleteLocalRef(jErr);
    }

    void onFrameReady(int32_t tabId, int32_t widthPx, int32_t heightPx) override {
        JavaVM* vm = nullptr;
        jobject obj = nullptr;
        jmethodID mid = nullptr;
        {
            std::lock_guard<std::mutex> lock(g_jniMutex);
            vm = g_jvm;
            obj = g_facadeObj;
            mid = g_midFrameReady;
        }
        if (!vm || !obj || !mid) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.acquire(vm);
        if (!env) return;
        env->CallVoidMethod(
            obj,
            mid,
            static_cast<jint>(tabId),
            static_cast<jint>(widthPx),
            static_cast<jint>(heightPx)
        );
        if (env->ExceptionCheck()) env->ExceptionClear();
    }

    void onFocusNodesJson(int32_t tabId, const std::string& nodesJson) override {
        dispatchSingleString(g_midFocusNodes, tabId, nodesJson);
    }

    void onPointerHoverJson(int32_t tabId, const std::string& hoverJson) override {
        dispatchSingleString(g_midPointerHover, tabId, hoverJson);
    }

    void onEditableActivated(
        int32_t tabId,
        const std::string& fieldLabel,
        const std::string& initialValue,
        const std::string& htmlInputType
    ) override {
        JavaVM* vm = nullptr;
        jobject obj = nullptr;
        jmethodID mid = nullptr;
        {
            std::lock_guard<std::mutex> lock(g_jniMutex);
            vm = g_jvm;
            obj = g_facadeObj;
            mid = g_midEditable;
        }
        if (!vm || !obj || !mid) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.acquire(vm);
        if (!env) return;

        jstring jLbl = nokia::jni::toJString(env, fieldLabel);
        jstring jVal = nokia::jni::toJString(env, initialValue);
        jstring jType = nokia::jni::toJString(env, htmlInputType);
        env->CallVoidMethod(obj, mid, static_cast<jint>(tabId), jLbl, jVal, jType);
        if (env->ExceptionCheck()) env->ExceptionClear();
        env->DeleteLocalRef(jLbl);
        env->DeleteLocalRef(jVal);
        env->DeleteLocalRef(jType);
    }

    void onSelectionRead(int32_t tabId, const std::string& selectedText) override {
        dispatchSingleString(g_midSelection, tabId, selectedText);
    }

    void onDownloadRequested(
        int32_t tabId,
        const std::string& fileName,
        const std::string& url,
        const std::string& mimeType,
        int64_t totalBytes,
        const std::string& referer
    ) override {
        JavaVM* vm = nullptr;
        jobject obj = nullptr;
        jmethodID mid = nullptr;
        {
            std::lock_guard<std::mutex> lock(g_jniMutex);
            vm = g_jvm;
            obj = g_facadeObj;
            mid = g_midDownload;
        }
        if (!vm || !obj || !mid) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.acquire(vm);
        if (!env) return;

        jstring jName = nokia::jni::toJString(env, fileName);
        jstring jUrl = nokia::jni::toJString(env, url);
        jstring jMime = nokia::jni::toJString(env, mimeType);
        jstring jRef = nokia::jni::toJString(env, referer);
        env->CallVoidMethod(
            obj,
            mid,
            static_cast<jint>(tabId),
            jName,
            jUrl,
            jMime,
            static_cast<jlong>(totalBytes),
            jRef
        );
        if (env->ExceptionCheck()) env->ExceptionClear();
        env->DeleteLocalRef(jName);
        env->DeleteLocalRef(jUrl);
        env->DeleteLocalRef(jMime);
        env->DeleteLocalRef(jRef);
    }

private:
    static void dispatchSingleString(jmethodID targetMid, int32_t tabId, const std::string& payload) {
        JavaVM* vm = nullptr;
        jobject obj = nullptr;
        {
            std::lock_guard<std::mutex> lock(g_jniMutex);
            vm = g_jvm;
            obj = g_facadeObj;
        }
        if (!vm || !obj || !targetMid) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.acquire(vm);
        if (!env) return;
        jstring jPayload = nokia::jni::toJString(env, payload);
        env->CallVoidMethod(obj, targetMid, static_cast<jint>(tabId), jPayload);
        if (env->ExceptionCheck()) env->ExceptionClear();
        env->DeleteLocalRef(jPayload);
    }
};

AndroidBrowserHostObserver& androidHostObserver() {
    static AndroidBrowserHostObserver instance;
    return instance;
}

nokia::platform::ChromiumDynamicLoader& chromiumLoader() {
    static nokia::platform::ChromiumDynamicLoader loader;
    return loader;
}

nokia::browser::NokiaBrowserController& browserController() {
    // Initialize loader first so reverse destruction tears down engine before dlclose().
    static auto& loader = chromiumLoader();
    static nokia::browser::NokiaBrowserController instance([] {
        auto engine = std::make_unique<nokia::browser::ChromiumContentEngine>();
        loader.loadAndAttach(*engine);
        BLOGI("Chromium prebuilt loader: %s", loader.lastStatus().c_str());
        return engine;
    }());
    return instance;
}

NokiaKeyCode toHalKey(jint code) {
    if (code >= NOKIA_KEY_NONE && code <= NOKIA_KEY_HASH) {
        return static_cast<NokiaKeyCode>(code);
    }
    return NOKIA_KEY_NONE;
}
} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeInitBrowser(
    JNIEnv* env,
    jobject thiz,
    jint systemRamMb,
    jboolean jsEnabled,
    jboolean imagesEnabled,
    jboolean cookiesEnabled,
    jboolean lowRamMode,
    jint zoomPercent,
    jint textScalePercent,
    jboolean tlsRequired,
    jstring userAgent
) {
    cacheJavaCallbacks(env, thiz);
    browserController().setHostObserver(&androidHostObserver());

    auto mem = nokia::browser::ChromiumMemoryPolicy::defaultForRamMb(systemRamMb);
    nokia::browser::BrowserSecurityPolicy sec;
    sec.requireHttpsUpgrade = (tlsRequired == JNI_TRUE);
    sec.enforceStrictCertValidation = true;
    sec.enableSiteIsolation = true;
    sec.enableSafeBrowsing = true;
    sec.allowFileUrls = false;
    sec.allowJavascriptUrls = false;

    nokia::browser::BrowserSettingsConfig cfg;
    cfg.javascriptEnabled = (jsEnabled == JNI_TRUE);
    cfg.imagesEnabled = (imagesEnabled == JNI_TRUE);
    cfg.cookiesEnabled = (cookiesEnabled == JNI_TRUE);
    cfg.lowRam512MbMode = (lowRamMode == JNI_TRUE);
    cfg.zoomPercent = zoomPercent;
    cfg.textScalePercent = textScalePercent;
    if (userAgent) {
        const std::string ua = nokia::jni::fromJString(env, userAgent);
        if (!ua.empty()) cfg.userAgent = ua;
    }

    const bool ok = browserController().initialize(mem, sec, cfg);
    BLOGI("Initialized NokiaBrowserController (RAM=%dMB, nativeChromium=%d)",
          systemRamMb, browserController().isNativeChromiumLoaded() ? 1 : 0);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeIsChromiumContentReady(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return browserController().isNativeChromiumLoaded() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeGetEngineSummary(
    JNIEnv* env,
    jobject /* thiz */
) {
    return nokia::jni::toJString(env, browserController().engineSummary());
}

JNIEXPORT jstring JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeGetChromiumLoadStatus(
    JNIEnv* env,
    jobject /* thiz */
) {
    (void)browserController();
    return nokia::jni::toJString(env, chromiumLoader().lastStatus());
}

JNIEXPORT jstring JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeGetMemoryPolicySummary(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto pol = browserController().currentMemoryPolicy();
    const auto summary = nokia::browser::ChromiumMemoryPolicy::diagnosticSummary(pol);
    return nokia::jni::toJString(env, summary);
}

JNIEXPORT jstring JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeNormalizeUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawInput
) {
    if (!rawInput) return nokia::jni::toJString(env, "https://www.google.com");
    const std::string input = nokia::jni::fromJString(env, rawInput);
    const std::string normalized = browserController().normalizeAddressOrSearch(input);
    return nokia::jni::toJString(env, normalized);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeUpdateSettings(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean jsEnabled,
    jboolean imagesEnabled,
    jboolean cookiesEnabled,
    jboolean lowRamMode,
    jint zoomPercent,
    jint textScalePercent,
    jstring homeUrl,
    jstring searchTemplate,
    jstring userAgent
) {
    auto cfg = browserController().currentSettings();
    cfg.javascriptEnabled = (jsEnabled == JNI_TRUE);
    cfg.imagesEnabled = (imagesEnabled == JNI_TRUE);
    cfg.cookiesEnabled = (cookiesEnabled == JNI_TRUE);
    cfg.lowRam512MbMode = (lowRamMode == JNI_TRUE);
    cfg.zoomPercent = zoomPercent;
    cfg.textScalePercent = textScalePercent;
    if (homeUrl) {
        cfg.homeUrl = nokia::jni::fromJString(env, homeUrl);
    }
    if (searchTemplate) {
        cfg.searchEngineTemplate = nokia::jni::fromJString(env, searchTemplate);
    }
    if (userAgent) {
        const std::string ua = nokia::jni::fromJString(env, userAgent);
        if (!ua.empty()) cfg.userAgent = ua;
    }
    browserController().updateSettings(cfg);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeNotifyMemoryPressure(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint level
) {
    auto lv = nokia::browser::MemoryPressureLevel::NONE;
    if (level == 1) lv = nokia::browser::MemoryPressureLevel::MODERATE;
    else if (level >= 2) lv = nokia::browser::MemoryPressureLevel::CRITICAL;
    browserController().notifyMemoryPressure(lv);
}

JNIEXPORT jintArray JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeHandlePageKey(
    JNIEnv* env,
    jobject /* thiz */,
    jint halKeyCode,
    jboolean isLongPress,
    jint repeatTicks
) {
    const auto cmd = browserController().handleKey(
        toHalKey(halKeyCode),
        isLongPress == JNI_TRUE,
        repeatTicks
    );
    jint out[5] = {
        static_cast<jint>(cmd.type),
        cmd.scrollDx,
        cmd.scrollDy,
        cmd.targetNodeId,
        cmd.repeatMultiplier
    };
    jintArray arr = env->NewIntArray(5);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 5, out);
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeUpdateFocusNodes(
    JNIEnv* env,
    jobject /* thiz */,
    jintArray nodeIds,
    jfloatArray rects4f,
    jbooleanArray interactives,
    jbooleanArray editables,
    jobjectArray tags,
    jobjectArray labels,
    jobjectArray hrefs
) {
    if (!nodeIds || !rects4f) return;
    const jsize count = env->GetArrayLength(nodeIds);
    const jsize rectLen = env->GetArrayLength(rects4f);
    if (count <= 0 || rectLen < count * 4) return;

    jint* ids = env->GetIntArrayElements(nodeIds, nullptr);
    jfloat* rects = env->GetFloatArrayElements(rects4f, nullptr);
    jboolean* inter = interactives ? env->GetBooleanArrayElements(interactives, nullptr) : nullptr;
    jboolean* edits = editables ? env->GetBooleanArrayElements(editables, nullptr) : nullptr;
    const jsize tagCount = tags ? env->GetArrayLength(tags) : 0;
    const jsize labelCount = labels ? env->GetArrayLength(labels) : 0;
    const jsize hrefCount = hrefs ? env->GetArrayLength(hrefs) : 0;

    auto readJStringAt = [env](jobjectArray arr, jsize len, jsize idx) -> std::string {
        if (!arr || idx >= len) return {};
        auto jstr = static_cast<jstring>(env->GetObjectArrayElement(arr, idx));
        if (!jstr) return {};
        std::string out = nokia::jni::fromJString(env, jstr);
        env->DeleteLocalRef(jstr);
        return out;
    };

    std::vector<nokia::browser::BrowserFocusNode> nodes;
    nodes.reserve(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        nokia::browser::BrowserFocusNode n;
        n.nodeId = ids[i];
        n.rect.x = rects[i * 4 + 0];
        n.rect.y = rects[i * 4 + 1];
        n.rect.w = rects[i * 4 + 2];
        n.rect.h = rects[i * 4 + 3];
        n.isInteractive = inter ? (inter[i] == JNI_TRUE) : true;
        n.isEditable = edits ? (edits[i] == JNI_TRUE) : false;
        n.tagName = readJStringAt(tags, tagCount, i);
        n.label = readJStringAt(labels, labelCount, i);
        n.href = readJStringAt(hrefs, hrefCount, i);
        nodes.push_back(std::move(n));
    }

    if (ids) env->ReleaseIntArrayElements(nodeIds, ids, JNI_ABORT);
    if (rects) env->ReleaseFloatArrayElements(rects4f, rects, JNI_ABORT);
    if (inter) env->ReleaseBooleanArrayElements(interactives, inter, JNI_ABORT);
    if (edits) env->ReleaseBooleanArrayElements(editables, edits, JNI_ABORT);

    browserController().updateFocusNodes(std::move(nodes));
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeOpenMailApp(
    JNIEnv* env,
    jobject /* thiz */,
    jstring gmailUrl
) {
    std::string target = "https://mail.google.com/";
    if (gmailUrl) {
        const std::string custom = nokia::jni::fromJString(env, gmailUrl);
        if (!custom.empty()) target = custom;
    }
    const bool ok = browserController().openMailApp(target);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSetAppProfile(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint profileId
) {
    const auto profile = (profileId == static_cast<jint>(nokia::browser::BrowserAppProfile::GMAIL_MAIL_APP))
        ? nokia::browser::BrowserAppProfile::GMAIL_MAIL_APP
        : nokia::browser::BrowserAppProfile::STANDARD_WEB;
    browserController().setAppProfile(profile);
}

JNIEXPORT jint JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeResolveCursorKind(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean isLoading,
    jboolean isEditable,
    jboolean isInteractive
) {
    const auto kind = nokia::browser::NokiaBrowserController::resolveCursorKind(
        isLoading == JNI_TRUE,
        isEditable == JNI_TRUE,
        isInteractive == JNI_TRUE
    );
    return static_cast<jint>(kind);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSetPointerMode(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean enabled
) {
    browserController().setPointerMode(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSetPointerSpeed(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jfloat speed
) {
    browserController().setPointerSpeed(speed);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeResetPointer(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    browserController().resetPointer();
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeOnPointerViewportScrolled(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    browserController().onPointerViewportScrolled();
}

JNIEXPORT jintArray JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeMovePointer(
    JNIEnv* env,
    jobject /* thiz */,
    jint halKeyCode,
    jboolean isLongPress,
    jint repeatTicks
) {
    const auto cmd = browserController().movePointer(
        toHalKey(halKeyCode),
        isLongPress == JNI_TRUE,
        repeatTicks
    );
    jint out[5] = {
        static_cast<jint>(cmd.type),
        cmd.scrollDx,
        cmd.scrollDy,
        cmd.targetNodeId,
        cmd.repeatMultiplier
    };
    jintArray arr = env->NewIntArray(5);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 5, out);
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeUpdatePointerHoverFromDom(
    JNIEnv* env,
    jobject /* thiz */,
    jstring tag,
    jstring label,
    jstring href,
    jboolean isEditable,
    jboolean isInteractive,
    jfloat rectX,
    jfloat rectY,
    jfloat rectW,
    jfloat rectH
) {
    const nokia::browser::FocusRect rect{rectX, rectY, rectW, rectH};
    browserController().updatePointerHoverFromDom(
        nokia::jni::fromJString(env, tag),
        nokia::jni::fromJString(env, label),
        nokia::jni::fromJString(env, href),
        isEditable == JNI_TRUE,
        isInteractive == JNI_TRUE,
        rect
    );
}

JNIEXPORT jfloatArray JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeGetPointerFloats(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto ptr = browserController().pointerState();
    jfloat out[7] = {
        ptr.normX,
        ptr.normY,
        ptr.speed,
        ptr.hoveredRect.x,
        ptr.hoveredRect.y,
        ptr.hoveredRect.w,
        ptr.hoveredRect.h
    };
    jfloatArray arr = env->NewFloatArray(7);
    if (arr != nullptr) {
        env->SetFloatArrayRegion(arr, 0, 7, out);
    }
    return arr;
}

JNIEXPORT jintArray JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeGetPointerFlags(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto ptr = browserController().pointerState();
    jint out[4] = {
        ptr.visible ? 1 : 0,
        ptr.hoveredNodeId,
        ptr.hoveredIsEditable ? 1 : 0,
        ptr.hoveredIsInteractive ? 1 : 0
    };
    jintArray arr = env->NewIntArray(4);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 4, out);
    }
    return arr;
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeGetPointerStrings(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto ptr = browserController().pointerState();
    jclass strCls = env->FindClass("java/lang/String");
    if (!strCls) return nullptr;
    jobjectArray arr = env->NewObjectArray(3, strCls, nullptr);
    if (!arr) return nullptr;
    jstring jTag = nokia::jni::toJString(env, ptr.hoveredTag);
    jstring jLabel = nokia::jni::toJString(env, ptr.hoveredLabel);
    jstring jHref = nokia::jni::toJString(env, ptr.hoveredHref);
    env->SetObjectArrayElement(arr, 0, jTag);
    env->SetObjectArrayElement(arr, 1, jLabel);
    env->SetObjectArrayElement(arr, 2, jHref);
    env->DeleteLocalRef(jTag);
    env->DeleteLocalRef(jLabel);
    env->DeleteLocalRef(jHref);
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSetBrowserViewport(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint widthPx,
    jint heightPx,
    jfloat deviceScaleFactor
) {
    browserController().setViewport(widthPx, heightPx, deviceScaleFactor);
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeNavigateUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawUrlOrQuery
) {
    if (!rawUrlOrQuery) return JNI_FALSE;
    const std::string target = nokia::jni::fromJString(env, rawUrlOrQuery);
    return browserController().navigate(target) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeBrowserBack(JNIEnv* /* env */, jobject /* thiz */) {
    return browserController().back() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeBrowserForward(JNIEnv* /* env */, jobject /* thiz */) {
    return browserController().forward() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeBrowserReload(JNIEnv* /* env */, jobject /* thiz */) {
    browserController().reload();
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeBrowserStop(JNIEnv* /* env */, jobject /* thiz */) {
    browserController().stop();
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeCopyBrowserFrameRgba(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray dstRgba,
    jint widthPx,
    jint heightPx
) {
    if (!dstRgba || widthPx <= 0 || heightPx <= 0) return JNI_FALSE;
    const jsize expectedBytes = static_cast<jsize>(static_cast<int64_t>(widthPx) * static_cast<int64_t>(heightPx) * 4);
    if (expectedBytes <= 0 || env->GetArrayLength(dstRgba) < expectedBytes) return JNI_FALSE;
    jbyte* ptr = env->GetByteArrayElements(dstRgba, nullptr);
    if (!ptr) return JNI_FALSE;
    const bool ok = browserController().copyFrameRgba(
        reinterpret_cast<uint8_t*>(ptr),
        widthPx * 4,
        widthPx,
        heightPx
    );
    env->ReleaseByteArrayElements(dstRgba, ptr, ok ? 0 : JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSendKeyEvent(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint halKeyCode,
    jboolean pressed,
    jboolean isLongPress
) {
    browserController().sendKeyEvent(toHalKey(halKeyCode), pressed == JNI_TRUE, isLongPress == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSendPointerEvent(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jfloat normX,
    jfloat normY,
    jint eventKind
) {
    browserController().sendPointerEvent(normX, normY, eventKind);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeClearBrowserData(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    browserController().clearBrowsingData();
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeScanFocusNodes(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    browserController().scanFocusNodes();
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeInspectAtPointer(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jfloat normX,
    jfloat normY
) {
    browserController().inspectAtPointer(normX, normY);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeInjectText(
    JNIEnv* env,
    jobject /* thiz */,
    jstring text,
    jboolean replaceAll
) {
    if (!text) return;
    browserController().injectText(nokia::jni::fromJString(env, text), replaceAll == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeReadSelection(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    browserController().readSelection();
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSetDownloadDir(
    JNIEnv* env,
    jobject /* thiz */,
    jstring downloadDirPath
) {
    if (!downloadDirPath) return;
    browserController().setDownloadDirectory(nokia::jni::fromJString(env, downloadDirPath));
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeScrollBy(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint dxPx,
    jint dyPx
) {
    browserController().scrollBy(dxPx, dyPx);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeScrollToEdge(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean bottom
) {
    browserController().scrollToEdge(bottom == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeActivateNode(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint nodeId,
    jfloat normX,
    jfloat normY
) {
    browserController().activateNode(nodeId, normX, normY);
}

JNIEXPORT jint JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeOpenNewTab(
    JNIEnv* env,
    jobject /* thiz */,
    jstring urlOrEmpty
) {
    const std::string target = urlOrEmpty ? nokia::jni::fromJString(env, urlOrEmpty) : "";
    return static_cast<jint>(browserController().openNewTab(target));
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeSwitchToTab(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint tabId
) {
    return browserController().switchToTab(tabId) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeCloseTab(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint tabId
) {
    return browserController().closeTab(tabId) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeAttachSurface(
    JNIEnv* env,
    jobject /* thiz */,
    jobject surface,
    jint widthPx,
    jint heightPx
) {
    std::lock_guard<std::mutex> lock(g_surfaceMutex);
    if (g_attachedWindow != nullptr) {
        browserController().detachSurface();
        ANativeWindow_release(g_attachedWindow);
        g_attachedWindow = nullptr;
    }
    if (!surface) return JNI_FALSE;
    ANativeWindow* win = ANativeWindow_fromSurface(env, surface);
    if (!win) return JNI_FALSE;
    if (!browserController().attachSurface(win, widthPx, heightPx)) {
        ANativeWindow_release(win);
        return JNI_FALSE;
    }
    g_attachedWindow = win;
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeDetachSurface(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    std::lock_guard<std::mutex> lock(g_surfaceMutex);
    browserController().detachSurface();
    if (g_attachedWindow != nullptr) {
        ANativeWindow_release(g_attachedWindow);
        g_attachedWindow = nullptr;
    }
}

} // extern "C"
