#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "../../browser/backends/chromium/ChromiumContentEngine.hpp"
#include "../../browser/backends/chromium/ChromiumMemoryPolicy.hpp"
#include "../../browser/include/NokiaBrowserEngine.hpp"

#define BLOG_TAG "NokiaBrowserNative"
#define BLOGI(...) __android_log_print(ANDROID_LOG_INFO, BLOG_TAG, __VA_ARGS__)

namespace {
nokia::browser::NokiaBrowserController& browserController() {
    static nokia::browser::NokiaBrowserController instance(
        std::make_unique<nokia::browser::ChromiumContentEngine>()
    );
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
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint systemRamMb,
    jboolean jsEnabled,
    jboolean imagesEnabled,
    jboolean cookiesEnabled,
    jboolean lowRamMode,
    jint zoomPercent,
    jint textScalePercent,
    jboolean tlsRequired
) {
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
    return env->NewStringUTF(browserController().engineSummary().c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeGetMemoryPolicySummary(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto pol = browserController().currentMemoryPolicy();
    const auto summary = nokia::browser::ChromiumMemoryPolicy::diagnosticSummary(pol);
    return env->NewStringUTF(summary.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_browser_NokiaBrowserFacade_nativeNormalizeUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawInput
) {
    if (!rawInput) return env->NewStringUTF("https://www.google.com");
    const char* chars = env->GetStringUTFChars(rawInput, nullptr);
    std::string input = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(rawInput, chars);
    const std::string normalized = browserController().normalizeAddressOrSearch(input);
    return env->NewStringUTF(normalized.c_str());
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
    jstring searchTemplate
) {
    auto cfg = browserController().currentSettings();
    cfg.javascriptEnabled = (jsEnabled == JNI_TRUE);
    cfg.imagesEnabled = (imagesEnabled == JNI_TRUE);
    cfg.cookiesEnabled = (cookiesEnabled == JNI_TRUE);
    cfg.lowRam512MbMode = (lowRamMode == JNI_TRUE);
    cfg.zoomPercent = zoomPercent;
    cfg.textScalePercent = textScalePercent;
    if (homeUrl) {
        const char* h = env->GetStringUTFChars(homeUrl, nullptr);
        if (h) { cfg.homeUrl = h; env->ReleaseStringUTFChars(homeUrl, h); }
    }
    if (searchTemplate) {
        const char* s = env->GetStringUTFChars(searchTemplate, nullptr);
        if (s) { cfg.searchEngineTemplate = s; env->ReleaseStringUTFChars(searchTemplate, s); }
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
    const jsize labelCount = labels ? env->GetArrayLength(labels) : 0;
    const jsize hrefCount = hrefs ? env->GetArrayLength(hrefs) : 0;

    auto readJStringAt = [env](jobjectArray arr, jsize len, jsize idx) -> std::string {
        if (!arr || idx >= len) return {};
        auto jstr = static_cast<jstring>(env->GetObjectArrayElement(arr, idx));
        if (!jstr) return {};
        const char* chars = env->GetStringUTFChars(jstr, nullptr);
        std::string out = chars ? chars : "";
        if (chars) env->ReleaseStringUTFChars(jstr, chars);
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
        n.label = readJStringAt(labels, labelCount, i);
        n.href = readJStringAt(hrefs, hrefCount, i);
        nodes.push_back(std::move(n));
    }

    if (ids) env->ReleaseIntArrayElements(nodeIds, ids, JNI_ABORT);
    if (rects) env->ReleaseFloatArrayElements(rects4f, rects, JNI_ABORT);
    if (inter) env->ReleaseBooleanArrayElements(interactives, inter, JNI_ABORT);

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
        const char* chars = env->GetStringUTFChars(gmailUrl, nullptr);
        if (chars) {
            if (chars[0] != '\0') target = chars;
            env->ReleaseStringUTFChars(gmailUrl, chars);
        }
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

} // extern "C"
