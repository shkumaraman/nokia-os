#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <cstdint>
#include <string>
#include "../../core/NokiaDisplayEngine.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../../core/NokiaClipboard.hpp"
#include "../../core/NokiaTextEditor.hpp"
#include "../../core/NokiaAccessibility.hpp"

#define LOG_TAG "NokiaOSNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {
nokia::NokiaOsCore& osCore() {
    static nokia::NokiaOsCore instance;
    return instance;
}

nokia::NokiaClipboard& nativeClipboard() {
    static nokia::NokiaClipboard instance;
    return instance;
}

nokia::NokiaAccessibility& nativeAccessibility() {
    static nokia::NokiaAccessibility instance;
    return instance;
}

nokia::ScaleMode toScaleMode(jint mode) {
    switch (mode) {
        case 1: return nokia::ScaleMode::ASPECT_FIT;
        case 2: return nokia::ScaleMode::INTEGER;
        case 3: return nokia::ScaleMode::STRETCH;
        default: return nokia::ScaleMode::ADAPTIVE;
    }
}

NokiaKeyCode toKeyCode(jint code) {
    if (code >= NOKIA_KEY_NONE && code <= NOKIA_KEY_HASH) {
        return static_cast<NokiaKeyCode>(code);
    }
    return NOKIA_KEY_NONE;
}

jintArray packMetrics(JNIEnv* env, const nokia::DisplayMetrics& m) {
    jint out[11] = {
        m.physicalW,
        m.physicalH,
        m.logicalW,
        m.logicalH,
        m.vpX,
        m.vpY,
        m.vpW,
        m.vpH,
        m.scalePercent,
        m.densityDpi,
        static_cast<jint>(m.mode)
    };
    jintArray arr = env->NewIntArray(11);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 11, out);
    }
    return arr;
}
} // namespace

extern "C" {

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInit(
    JNIEnv* env,
    jobject /* thiz */,
    jint physW,
    jint physH,
    jint dpi
) {
    auto& core = osCore();
    core.initialize(physW, physH, dpi);
    LOGI("Initialized pure C++20 NokiaOsCore: %dx%d @ %ddpi", physW, physH, dpi);
    return packMetrics(env, core.currentViewport());
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSetPhysicalDisplay(
    JNIEnv* env,
    jobject /* thiz */,
    jint physW,
    jint physH,
    jint dpi
) {
    auto& core = osCore();
    core.setPhysicalDisplay(physW, physH, dpi);
    return packMetrics(env, core.currentViewport());
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeResolveViewport(
    JNIEnv* env,
    jobject /* thiz */,
    jint targetW,
    jint targetH,
    jint scaleMode
) {
    auto metrics = osCore().resolveAppViewport(targetW, targetH, toScaleMode(scaleMode));
    return packMetrics(env, metrics);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePushKey(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint keyCode,
    jboolean pressed
) {
    osCore().pushKey(toKeyCode(keyCode), pressed == JNI_TRUE);
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePollKey(
    JNIEnv* env,
    jobject /* thiz */
) {
    NokiaHalKeyEvent ev{};
    if (!osCore().pollKey(ev)) {
        return nullptr;
    }
    jint packed[2] = { static_cast<jint>(ev.code), ev.pressed ? 1 : 0 };
    jintArray arr = env->NewIntArray(2);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 2, packed);
    }
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRenderBitmap(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jint targetW,
    jint targetH,
    jint scaleMode,
    jint tick
) {
    if (bitmap == nullptr) return JNI_FALSE;
    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return JNI_FALSE;
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888) {
        return JNI_FALSE;
    }
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || pixels == nullptr) {
        return JNI_FALSE;
    }
    const int32_t stridePx = static_cast<int32_t>(info.stride / 4U);
    osCore().renderAdaptiveCanvas(
        static_cast<uint32_t*>(pixels),
        stridePx,
        static_cast<int32_t>(info.width),
        static_cast<int32_t>(info.height),
        targetW,
        targetH,
        toScaleMode(scaleMode),
        tick
    );
    AndroidBitmap_unlockPixels(env, bitmap);
    return JNI_TRUE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeGetTelemetry(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::string summary = osCore().telemetrySummary();
    return env->NewStringUTF(summary.c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBeginBoot(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint requestedMode
) {
    auto mode = nokia::NokiaBootMode::NORMAL;
    switch (requestedMode) {
        case 1: mode = nokia::NokiaBootMode::FAST_BOOT; break;
        case 2: mode = nokia::NokiaBootMode::RECOVERY; break;
        case 3: mode = nokia::NokiaBootMode::CRASH_RECOVERY; break;
        default: break;
    }
    return static_cast<jint>(osCore().beginBoot(mode));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMarkBootHealthy(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().markBootHealthy();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRecordCrashMarker(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().recordCrashMarker();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeShutdownCleanly(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().shutdownCleanly();
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBootFailureCount(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().bootFailureCount());
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSetTorch(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean enabled
) {
    osCore().setTorch(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeIsTorchOn(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().isTorchOn() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVibrate(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint durationMs
) {
    if (durationMs > 0) {
        osCore().vibrate(static_cast<uint32_t>(durationMs));
    }
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeClipboardCopy(
    JNIEnv* env,
    jobject /* thiz */,
    jstring text,
    jboolean isSensitive
) {
    if (!text) return static_cast<jint>(NokiaServiceStatus::NOKIA_SVC_EMPTY);
    const char* chars = env->GetStringUTFChars(text, nullptr);
    std::string utf8 = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(text, chars);
    auto res = nativeClipboard().copyText(utf8, isSensitive == JNI_TRUE);
    return static_cast<jint>(res.status);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeClipboardRead(
    JNIEnv* env,
    jobject /* thiz */
) {
    auto res = nativeClipboard().readText();
    if (!res.ok()) return env->NewStringUTF("");
    return env->NewStringUTF(res.text.c_str());
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeClipboardClear(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    nativeClipboard().clear();
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCountGraphemes(
    JNIEnv* env,
    jobject /* thiz */,
    jstring text
) {
    if (!text) return 0;
    const char* chars = env->GetStringUTFChars(text, nullptr);
    std::string utf8 = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(text, chars);
    auto bounds = nokia::NokiaTextEditor::graphemeBoundaries(utf8);
    return bounds.empty() ? 0 : static_cast<jint>(bounds.size() - 1u);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUpdateA11yConfig(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean highContrastFocus,
    jboolean highContrastSelection,
    jfloat pointerSpeed,
    jfloat textScale,
    jint longPressMs,
    jint keyRepeatMs,
    jboolean announcements,
    jboolean ttsEnabled
) {
    NokiaA11yConfig cfg{};
    cfg.high_contrast_focus = (highContrastFocus == JNI_TRUE);
    cfg.selection_highlight_high_contrast = (highContrastSelection == JNI_TRUE);
    cfg.pointer_speed = pointerSpeed;
    cfg.text_scale = textScale;
    cfg.long_press_ms = static_cast<uint32_t>(longPressMs > 0 ? longPressMs : 420);
    cfg.key_repeat_ms = static_cast<uint32_t>(keyRepeatMs > 0 ? keyRepeatMs : 140);
    cfg.announcements_enabled = (announcements == JNI_TRUE);
    cfg.tts_enabled = (ttsEnabled == JNI_TRUE);
    nativeAccessibility().setConfig(cfg);
}

} // extern "C"
