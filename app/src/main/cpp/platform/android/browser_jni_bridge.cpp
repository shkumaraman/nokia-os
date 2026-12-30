#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include "../../browser/backends/chromium/ChromiumContentEngine.hpp"
#include "../../browser/backends/chromium/ChromiumMemoryPolicy.hpp"
#include "../../browser/include/NokiaBrowserEngine.hpp"
#include "nokia_jni_utf.hpp"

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
    return nokia::jni::toJString(env, browserController().engineSummary());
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
        cfg.homeUrl = nokia::jni::fromJString(env, homeUrl);
    }
    if (searchTemplate) {
        cfg.searchEngineTemplate = nokia::jni::fromJString(env, searchTemplate);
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

} // extern "C"
