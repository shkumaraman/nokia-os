#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <algorithm>
#include <cstdint>
#include <cmath>
#include <string>
#include <vector>
#include "../../core/NokiaDisplayEngine.hpp"
#include "../../core/NokiaCameraService.hpp"
#include "../../core/NokiaFileManagerService.hpp"
#include "../../core/NokiaMailService.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../../core/NokiaClipboard.hpp"
#include "../../core/NokiaTextEditor.hpp"
#include "../../core/NokiaAccessibility.hpp"
#include "../../core/NokiaTelephonyService.hpp"
#include "../../core/NokiaPermissionService.hpp"
#include "../../core/NokiaRadioService.hpp"
#include "../../core/NokiaCalculatorService.hpp"
#include "../../core/NokiaJvmCore.hpp"
#include "../../core/NokiaJvmInterpreter.hpp"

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

std::string fromJString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return out;
}

nokia::NokiaStorageVolume toVolume(jint storageId) {
    return (storageId == 1)
        ? nokia::NokiaStorageVolume::MEMORY_CARD
        : nokia::NokiaStorageVolume::PHONE;
}

nokia::NokiaSimState toSimState(jint simStateId) {
    switch (simStateId) {
        case 0: return nokia::NokiaSimState::READY;
        case 1: return nokia::NokiaSimState::ABSENT;
        case 2: return nokia::NokiaSimState::PIN_LOCKED;
        case 3: return nokia::NokiaSimState::PUK_LOCKED;
        default: return nokia::NokiaSimState::UNKNOWN;
    }
}

nokia::NokiaSandboxPermission toSandboxPermission(jint permId) {
    if (permId >= 0 && permId <= static_cast<jint>(nokia::NokiaSandboxPermission::APP_STORAGE)) {
        return static_cast<nokia::NokiaSandboxPermission>(permId);
    }
    return nokia::NokiaSandboxPermission::APP_STORAGE;
}

nokia::NokiaPermissionDecision toPermissionDecision(jint decisionId) {
    switch (decisionId) {
        case 1: return nokia::NokiaPermissionDecision::ONLY_THIS_TIME;
        case 2: return nokia::NokiaPermissionDecision::WHILE_USING;
        case 3: return nokia::NokiaPermissionDecision::DONT_ALLOW;
        default: return nokia::NokiaPermissionDecision::ASK_EVERY_TIME;
    }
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

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeToggleTorch(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().toggleTorch() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHandleStandbyKey(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint keyCode,
    jboolean isLongPress
) {
    return osCore().handleStandbyKey(toKeyCode(keyCode), isLongPress == JNI_TRUE)
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailComposeGmailUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring to,
    jstring subject,
    jstring body
) {
    std::string url = osCore().mailComposeUrl(
        fromJString(env, to),
        fromJString(env, subject),
        fromJString(env, body)
    );
    return env->NewStringUTF(url.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailIsTrustedGmailUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring url
) {
    return osCore().isTrustedGmailUrl(fromJString(env, url)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailIsGoogleSignInUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring url
) {
    return nokia::NokiaMailService::isGoogleSignInUrl(fromJString(env, url))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailIsGmailComposeUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring url
) {
    return nokia::NokiaMailService::isGmailComposeUrl(fromJString(env, url))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailHasGoogleCookie(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawCookieHeader
) {
    return osCore().hasGoogleSessionCookie(fromJString(env, rawCookieHeader))
        ? JNI_TRUE
        : JNI_FALSE;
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

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraAvailable(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().cameraAvailable() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraOpen(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean frontLens,
    jboolean isVideo
) {
    return osCore().cameraOpen(
        frontLens == JNI_TRUE,
        isVideo == JNI_TRUE ? NOKIA_CAMERA_VIDEO : NOKIA_CAMERA_STILL
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraClose(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().cameraClose();
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraSwitchLens(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean frontLens
) {
    return osCore().cameraSwitchLens(frontLens == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jfloat JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraSetZoom(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jfloat zoomRatio
) {
    return osCore().cameraSetZoom(zoomRatio);
}

JNIEXPORT jfloat JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraAdjustZoom(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jfloat delta
) {
    return osCore().cameraAdjustZoom(delta);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraCapturePhoto(
    JNIEnv* env,
    jobject /* thiz */,
    jstring outPath
) {
    const std::string path = fromJString(env, outPath);
    return osCore().cameraCapturePhoto(path.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraStartRecording(
    JNIEnv* env,
    jobject /* thiz */,
    jstring outPath
) {
    const std::string path = fromJString(env, outPath);
    return osCore().cameraStartRecording(path.c_str()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraStopRecording(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().cameraStopRecording() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraCycleFilter(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().cameraCycleFilter());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraCycleQuality(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().cameraCycleQuality());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraCycleSize(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().cameraCycleSize());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraCycleWhiteBalance(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().cameraCycleWhiteBalance());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraCycleTimer(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().cameraCycleTimer());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraToggleNightMode(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().cameraToggleNightMode() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraSetGrid(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean enabled
) {
    osCore().cameraSetGrid(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraToggleGrid(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().cameraToggleGrid() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraToggleSounds(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().cameraToggleSounds() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraSetFlash(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean enabled
) {
    osCore().cameraSetFlash(enabled == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraHandleKey(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint keyCode
) {
    return static_cast<jint>(osCore().handleCameraKey(toKeyCode(keyCode)));
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCameraGetState(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto st = osCore().cameraState();
    jint packed[16] = {
        st.isOpen ? 1 : 0,
        st.mode == NOKIA_CAMERA_VIDEO ? 1 : 0,
        st.frontLens ? 1 : 0,
        st.recording ? 1 : 0,
        static_cast<jint>(std::lround(st.zoomRatio * 1000.0f)),
        static_cast<jint>(st.filter),
        static_cast<jint>(st.quality),
        static_cast<jint>(st.size),
        static_cast<jint>(st.whiteBalance),
        static_cast<jint>(st.timerSec),
        st.nightMode ? 1 : 0,
        st.gridEnabled ? 1 : 0,
        st.soundsEnabled ? 1 : 0,
        st.flashEnabled ? 1 : 0,
        static_cast<jint>(st.photosCaptured),
        static_cast<jint>(st.videosRecorded)
    };
    jintArray arr = env->NewIntArray(16);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 16, packed);
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsSetRoot(
    JNIEnv* env,
    jobject /* thiz */,
    jint storageId,
    jstring rootPath,
    jboolean mounted
) {
    osCore().fsSetStorageRoot(toVolume(storageId), fromJString(env, rootPath), mounted == JNI_TRUE);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsSanitizeName(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawName
) {
    const std::string clean = nokia::NokiaFileManagerService::sanitizeName(fromJString(env, rawName));
    return env->NewStringUTF(clean.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsNormalizeRelPath(
    JNIEnv* env,
    jobject /* thiz */,
    jstring relPath
) {
    const std::string norm = nokia::NokiaFileManagerService::normalizeRelPath(fromJString(env, relPath));
    return env->NewStringUTF(norm.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsIsBuiltInFolder(
    JNIEnv* env,
    jobject /* thiz */,
    jstring relPath
) {
    return nokia::NokiaFileManagerService::isBuiltInFolder(fromJString(env, relPath)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsCreateFolder(
    JNIEnv* env,
    jobject /* thiz */,
    jint storageId,
    jstring parentRelPath,
    jstring folderName
) {
    std::string outRel;
    const bool ok = osCore().fsCreateFolder(
        toVolume(storageId),
        fromJString(env, parentRelPath),
        fromJString(env, folderName),
        outRel
    );
    return env->NewStringUTF(ok ? outRel.c_str() : "");
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsRenameEntry(
    JNIEnv* env,
    jobject /* thiz */,
    jint storageId,
    jstring relPath,
    jstring newName
) {
    std::string outRel;
    const bool ok = osCore().fsRenameEntry(
        toVolume(storageId),
        fromJString(env, relPath),
        fromJString(env, newName),
        outRel
    );
    return env->NewStringUTF(ok ? outRel.c_str() : "");
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsCopyEntry(
    JNIEnv* env,
    jobject /* thiz */,
    jint srcStorageId,
    jstring srcRelPath,
    jint dstStorageId,
    jstring dstParentRelPath,
    jstring preferredName
) {
    std::string outRel;
    const bool ok = osCore().fsCopyEntry(
        toVolume(srcStorageId),
        fromJString(env, srcRelPath),
        toVolume(dstStorageId),
        fromJString(env, dstParentRelPath),
        fromJString(env, preferredName),
        outRel
    );
    return env->NewStringUTF(ok ? outRel.c_str() : "");
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsMoveEntry(
    JNIEnv* env,
    jobject /* thiz */,
    jint srcStorageId,
    jstring srcRelPath,
    jint dstStorageId,
    jstring dstParentRelPath
) {
    std::string outRel;
    const bool ok = osCore().fsMoveEntry(
        toVolume(srcStorageId),
        fromJString(env, srcRelPath),
        toVolume(dstStorageId),
        fromJString(env, dstParentRelPath),
        outRel
    );
    return env->NewStringUTF(ok ? outRel.c_str() : "");
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsDeleteEntry(
    JNIEnv* env,
    jobject /* thiz */,
    jint storageId,
    jstring relPath
) {
    return osCore().fsDeleteEntry(toVolume(storageId), fromJString(env, relPath)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsWriteTextFile(
    JNIEnv* env,
    jobject /* thiz */,
    jint storageId,
    jstring parentRelPath,
    jstring fileName,
    jstring content
) {
    std::string outRel;
    const bool ok = osCore().fsWriteTextFile(
        toVolume(storageId),
        fromJString(env, parentRelPath),
        fromJString(env, fileName),
        fromJString(env, content),
        outRel
    );
    return env->NewStringUTF(ok ? outRel.c_str() : "");
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsSetClipboard(
    JNIEnv* env,
    jobject /* thiz */,
    jint op,
    jint storageId,
    jstring relPath,
    jstring displayName,
    jboolean isDirectory
) {
    nokia::FileClipboardOp clipOp = nokia::FileClipboardOp::NONE;
    if (op == 1) clipOp = nokia::FileClipboardOp::COPY;
    else if (op == 2) clipOp = nokia::FileClipboardOp::MOVE;
    osCore().fsSetClipboard(
        clipOp,
        toVolume(storageId),
        fromJString(env, relPath),
        fromJString(env, displayName),
        isDirectory == JNI_TRUE
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsClearClipboard(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().fsClearClipboard();
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsGetClipboard(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto clip = osCore().fsClipboard();
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(5, strCls, nullptr);
    if (arr != nullptr) {
        env->SetObjectArrayElement(arr, 0, env->NewStringUTF(std::to_string(static_cast<int>(clip.op)).c_str()));
        env->SetObjectArrayElement(arr, 1, env->NewStringUTF(clip.sourceVolume == nokia::NokiaStorageVolume::MEMORY_CARD ? "MemoryCard" : "Phone"));
        env->SetObjectArrayElement(arr, 2, env->NewStringUTF(clip.sourceRelPath.c_str()));
        env->SetObjectArrayElement(arr, 3, env->NewStringUTF(clip.displayName.c_str()));
        env->SetObjectArrayElement(arr, 4, env->NewStringUTF(clip.isDirectory ? "1" : "0"));
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsPasteClipboard(
    JNIEnv* env,
    jobject /* thiz */,
    jint dstStorageId,
    jstring dstParentRelPath
) {
    std::string outRel;
    const bool ok = osCore().fsPasteClipboard(
        toVolume(dstStorageId),
        fromJString(env, dstParentRelPath),
        outRel
    );
    return env->NewStringUTF(ok ? outRel.c_str() : "");
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsValidateJarSize(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong sizeBytes
) {
    if (sizeBytes < 0) return static_cast<jint>(nokia::JarValidationStatus::MISSING_OR_EMPTY);
    return static_cast<jint>(nokia::NokiaOsCore::fsValidateJarSize(static_cast<uint64_t>(sizeBytes)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsValidateJarFile(
    JNIEnv* env,
    jobject /* thiz */,
    jstring absPath
) {
    return static_cast<jint>(nokia::NokiaOsCore::fsValidateJarFile(fromJString(env, absPath)));
}

// ==================== Telephony, SIM, MMI/USSD & SMS/MMS ====================

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelNormalizeNumber(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawNumber
) {
    const std::string norm = nokia::NokiaOsCore::telNormalizePhoneNumber(fromJString(env, rawNumber));
    return env->NewStringUTF(norm.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelIsEmergency(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawNumber
) {
    return nokia::NokiaOsCore::telIsEmergencyNumber(fromJString(env, rawNumber)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelIsInternational(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawNumber
) {
    return nokia::NokiaOsCore::telIsInternationalNumber(fromJString(env, rawNumber)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelEvaluateCall(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawNumber,
    jboolean flightMode,
    jint simStateId,
    jboolean pukBlocked,
    jboolean barOutgoing,
    jboolean barInternational,
    jboolean fixedDialling,
    jboolean inContacts
) {
    const auto res = nokia::NokiaOsCore::telEvaluateCallPolicy(
        fromJString(env, rawNumber),
        flightMode == JNI_TRUE,
        toSimState(simStateId),
        pukBlocked == JNI_TRUE,
        barOutgoing == JNI_TRUE,
        barInternational == JNI_TRUE,
        fixedDialling == JNI_TRUE,
        inContacts == JNI_TRUE
    );
    return static_cast<jint>(res);
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelParseMmi(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawCode
) {
    const auto cmd = nokia::NokiaOsCore::telParseMmiCommand(fromJString(env, rawCode));
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(4, strCls, nullptr);
    if (arr != nullptr) {
        env->SetObjectArrayElement(arr, 0, env->NewStringUTF(std::to_string(static_cast<int>(cmd.type)).c_str()));
        env->SetObjectArrayElement(arr, 1, env->NewStringUTF(cmd.arg1.c_str()));
        env->SetObjectArrayElement(arr, 2, env->NewStringUTF(cmd.arg2.c_str()));
        env->SetObjectArrayElement(arr, 3, env->NewStringUTF(cmd.arg3.c_str()));
    }
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelIsGsm7(
    JNIEnv* env,
    jobject /* thiz */,
    jstring text
) {
    return nokia::NokiaOsCore::telIsGsm7Text(fromJString(env, text)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelSmsSegments(
    JNIEnv* env,
    jobject /* thiz */,
    jstring text
) {
    const auto m = nokia::NokiaOsCore::telCalculateSmsSegments(fromJString(env, text));
    jint out[7] = {
        m.parts,
        m.remainingInPart,
        m.totalChars,
        m.unitCount,
        m.singlePartLimit,
        m.multiPartLimit,
        m.isUnicode ? 1 : 0
    };
    jintArray arr = env->NewIntArray(7);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 7, out);
    }
    return arr;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelEstimateMmsKb(
    JNIEnv* env,
    jobject /* thiz */,
    jstring subject,
    jstring body,
    jint attachmentKb
) {
    return static_cast<jint>(nokia::NokiaOsCore::telEstimateMmsSizeKb(
        fromJString(env, subject),
        fromJString(env, body),
        static_cast<int32_t>(attachmentKb)
    ));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelBuildVCard(
    JNIEnv* env,
    jobject /* thiz */,
    jstring name,
    jstring phone,
    jstring phone2,
    jstring email
) {
    const std::string vcard = nokia::NokiaOsCore::telBuildVCard21(
        fromJString(env, name),
        fromJString(env, phone),
        fromJString(env, phone2),
        fromJString(env, email)
    );
    return env->NewStringUTF(vcard.c_str());
}

// ==================== Sandbox Permission Engine ====================

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermSupportsOneTime(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint permId
) {
    return nokia::NokiaOsCore::permSupportsOneTime(toSandboxPermission(permId)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermNextDecision(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint decisionId
) {
    return static_cast<jint>(nokia::NokiaOsCore::permNextDecisionCycle(toPermissionDecision(decisionId)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermMapToken(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawToken
) {
    return static_cast<jint>(nokia::NokiaOsCore::permMapMidpToken(fromJString(env, rawToken)));
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermDeclaredFromManifest(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawManifest
) {
    const auto ids = nokia::NokiaOsCore::permDeclaredFromManifest(fromJString(env, rawManifest));
    jintArray arr = env->NewIntArray(static_cast<jsize>(ids.size()));
    if (arr != nullptr && !ids.empty()) {
        env->SetIntArrayRegion(arr, 0, static_cast<jsize>(ids.size()), ids.data());
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermSetSessionGrant(
    JNIEnv* env,
    jobject /* thiz */,
    jstring appId,
    jint permId,
    jboolean granted
) {
    osCore().permSetSessionGrant(fromJString(env, appId), static_cast<int32_t>(permId), granted == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermHasSessionGrant(
    JNIEnv* env,
    jobject /* thiz */,
    jstring appId,
    jint permId
) {
    return osCore().permHasSessionGrant(fromJString(env, appId), static_cast<int32_t>(permId))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermClearSessionForApp(
    JNIEnv* env,
    jobject /* thiz */,
    jstring appId
) {
    osCore().permClearSessionForApp(fromJString(env, appId));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativePermClearAllSessions(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().permClearAllSessions();
}

// ==================== CLDC 1.1 / MIDP 2.0 JVM Core ====================

JNIEXPORT jbyteArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmParseClass(
    JNIEnv* env,
    jobject /* thiz */,
    jbyteArray classBytes
) {
    if (classBytes == nullptr) {
        const std::string msg = "Class buffer is null";
        jbyteArray errArr = env->NewByteArray(static_cast<jsize>(1 + msg.size()));
        if (errArr != nullptr) {
            const jbyte flag = 1;
            env->SetByteArrayRegion(errArr, 0, 1, &flag);
            env->SetByteArrayRegion(errArr, 1, static_cast<jsize>(msg.size()),
                                    reinterpret_cast<const jbyte*>(msg.data()));
        }
        return errArr;
    }

    const jsize len = env->GetArrayLength(classBytes);
    jbyte* raw = env->GetByteArrayElements(classBytes, nullptr);
    std::vector<uint8_t> serialized;
    std::string errMsg;
    const bool ok = (raw != nullptr && len >= 0) &&
        nokia::NokiaOsCore::jvmParseClassSerialized(
            reinterpret_cast<const uint8_t*>(raw),
            static_cast<size_t>(len),
            serialized,
            errMsg
        );
    if (raw != nullptr) {
        env->ReleaseByteArrayElements(classBytes, raw, JNI_ABORT);
    }

    if (ok) {
        jbyteArray out = env->NewByteArray(static_cast<jsize>(1 + serialized.size()));
        if (out != nullptr) {
            const jbyte flag = 0;
            env->SetByteArrayRegion(out, 0, 1, &flag);
            if (!serialized.empty()) {
                env->SetByteArrayRegion(out, 1, static_cast<jsize>(serialized.size()),
                                        reinterpret_cast<const jbyte*>(serialized.data()));
            }
        }
        return out;
    }

    if (errMsg.empty()) errMsg = "Invalid class file";
    jbyteArray errArr = env->NewByteArray(static_cast<jsize>(1 + errMsg.size()));
    if (errArr != nullptr) {
        const jbyte flag = 1;
        env->SetByteArrayRegion(errArr, 0, 1, &flag);
        env->SetByteArrayRegion(errArr, 1, static_cast<jsize>(errMsg.size()),
                                reinterpret_cast<const jbyte*>(errMsg.data()));
    }
    return errArr;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmCountArgs(
    JNIEnv* env,
    jobject /* thiz */,
    jstring descriptor
) {
    return static_cast<jint>(nokia::NokiaOsCore::jvmCountMethodArgs(fromJString(env, descriptor)));
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmArgTypes(
    JNIEnv* env,
    jobject /* thiz */,
    jstring descriptor
) {
    const auto args = nokia::NokiaOsCore::jvmMethodArgTypes(fromJString(env, descriptor));
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(args.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < args.size(); ++i) {
            jstring item = env->NewStringUTF(args[i].c_str());
            env->SetObjectArrayElement(arr, static_cast<jsize>(i), item);
            env->DeleteLocalRef(item);
        }
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmReturnType(
    JNIEnv* env,
    jobject /* thiz */,
    jstring descriptor
) {
    const std::string ret = nokia::NokiaOsCore::jvmMethodReturnType(fromJString(env, descriptor));
    return env->NewStringUTF(ret.c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmKeyToGameAction(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint keyCode
) {
    return static_cast<jint>(nokia::NokiaOsCore::jvmMidpKeyToGameAction(static_cast<int32_t>(keyCode)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmGameActionToKey(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint action
) {
    return static_cast<jint>(nokia::NokiaOsCore::jvmMidpGameActionToKeyCode(static_cast<int32_t>(action)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmKeyName(
    JNIEnv* env,
    jobject /* thiz */,
    jint keyCode
) {
    const std::string name = nokia::NokiaOsCore::jvmMidpKeyName(static_cast<int32_t>(keyCode));
    return env->NewStringUTF(name.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmHostSuperClass(
    JNIEnv* env,
    jobject /* thiz */,
    jstring internalName
) {
    const std::string sup = nokia::NokiaOsCore::jvmHostSuperClass(fromJString(env, internalName));
    return env->NewStringUTF(sup.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioIsValidStreamUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring url,
    jboolean requireHttps
) {
    const bool ok = nokia::NokiaOsCore::radioIsValidStreamUrl(
        fromJString(env, url),
        requireHttps == JNI_TRUE
    );
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioBuildApiSearchUrl(
    JNIEnv* env,
    jobject /* thiz */,
    jstring host,
    jstring countryCode,
    jstring query,
    jint limit
) {
    const std::string built = nokia::NokiaOsCore::radioBuildApiSearchUrl(
        fromJString(env, host),
        fromJString(env, countryCode),
        fromJString(env, query),
        static_cast<int32_t>(limit)
    );
    return env->NewStringUTF(built.c_str());
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioSetStations(
    JNIEnv* env,
    jobject /* thiz */,
    jobjectArray ids,
    jobjectArray names,
    jobjectArray countries,
    jobjectArray codecs,
    jobjectArray urls,
    jintArray bitrates
) {
    if (!urls) {
        osCore().radioClearStations();
        return;
    }
    const jsize count = env->GetArrayLength(urls);
    std::vector<nokia::NokiaRadioStation> list;
    list.reserve(static_cast<size_t>(std::max<jsize>(0, count)));
    jint* brPtr = bitrates ? env->GetIntArrayElements(bitrates, nullptr) : nullptr;
    const jsize brLen = bitrates ? env->GetArrayLength(bitrates) : 0;
    for (jsize i = 0; i < count; ++i) {
        nokia::NokiaRadioStation st;
        if (ids && i < env->GetArrayLength(ids)) {
            jstring s = static_cast<jstring>(env->GetObjectArrayElement(ids, i));
            st.id = fromJString(env, s);
            if (s) env->DeleteLocalRef(s);
        }
        if (names && i < env->GetArrayLength(names)) {
            jstring s = static_cast<jstring>(env->GetObjectArrayElement(names, i));
            st.name = fromJString(env, s);
            if (s) env->DeleteLocalRef(s);
        }
        if (countries && i < env->GetArrayLength(countries)) {
            jstring s = static_cast<jstring>(env->GetObjectArrayElement(countries, i));
            st.country = fromJString(env, s);
            if (s) env->DeleteLocalRef(s);
        }
        if (codecs && i < env->GetArrayLength(codecs)) {
            jstring s = static_cast<jstring>(env->GetObjectArrayElement(codecs, i));
            st.codec = fromJString(env, s);
            if (s) env->DeleteLocalRef(s);
        }
        jstring u = static_cast<jstring>(env->GetObjectArrayElement(urls, i));
        st.streamUrl = fromJString(env, u);
        if (u) env->DeleteLocalRef(u);
        if (brPtr && i < brLen) {
            st.bitrateKbps = static_cast<int32_t>(brPtr[i]);
        }
        list.push_back(std::move(st));
    }
    if (brPtr) env->ReleaseIntArrayElements(bitrates, brPtr, JNI_ABORT);
    osCore().radioSetStations(list);
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioStationCount(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().radioStationCount());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioCurrentIndex(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().radioCurrentIndex());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioSelectStation(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint index
) {
    return static_cast<jint>(osCore().radioSelectStation(static_cast<int32_t>(index)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioStepStation(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint delta
) {
    return static_cast<jint>(osCore().radioStepStation(static_cast<int32_t>(delta)));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioSetPlayState(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint stateId
) {
    nokia::RadioPlayState st = nokia::RadioPlayState::STOPPED;
    switch (stateId) {
        case 1: st = nokia::RadioPlayState::BUFFERING; break;
        case 2: st = nokia::RadioPlayState::PLAYING; break;
        case 3: st = nokia::RadioPlayState::ERROR; break;
        default: break;
    }
    osCore().radioSetPlayState(st);
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioPlayState(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().radioPlayState());
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioSetLastError(
    JNIEnv* env,
    jobject /* thiz */,
    jstring error
) {
    osCore().radioSetLastError(fromJString(env, error));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioSetLoudspeaker(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean enabled
) {
    osCore().radioSetLoudspeaker(enabled == JNI_TRUE);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioIsLoudspeaker(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().radioIsLoudspeaker() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jdouble JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCalcEvaluateBinary(
    JNIEnv* env,
    jobject /* thiz */,
    jdouble a,
    jdouble b,
    jstring op
) {
    return static_cast<jdouble>(nokia::NokiaOsCore::calcEvaluateBinary(
        static_cast<double>(a),
        static_cast<double>(b),
        fromJString(env, op)
    ));
}

JNIEXPORT jdouble JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCalcEvaluateUnary(
    JNIEnv* env,
    jobject /* thiz */,
    jdouble value,
    jstring fn
) {
    return static_cast<jdouble>(nokia::NokiaOsCore::calcEvaluateUnary(
        static_cast<double>(value),
        fromJString(env, fn)
    ));
}

JNIEXPORT jdouble JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCalcEvaluatePercent(
    JNIEnv* env,
    jobject /* thiz */,
    jdouble prev,
    jboolean hasPrev,
    jstring prevOp,
    jdouble current
) {
    return static_cast<jdouble>(nokia::NokiaOsCore::calcEvaluatePercent(
        static_cast<double>(prev),
        hasPrev == JNI_TRUE,
        fromJString(env, prevOp),
        static_cast<double>(current)
    ));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeCalcFormatNumber(
    JNIEnv* env,
    jobject /* thiz */,
    jdouble value
) {
    const std::string out = nokia::NokiaOsCore::calcFormatNumber(static_cast<double>(value));
    return env->NewStringUTF(out.c_str());
}

// ==================== Theme & Wallpaper OS Service ====================

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeResolveId(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawId
) {
    const std::string out = nokia::NokiaOsCore::themeResolveId(fromJString(env, rawId));
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeMatchingWallpaper(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawThemeId
) {
    const std::string out = nokia::NokiaOsCore::themeMatchingWallpaper(fromJString(env, rawThemeId));
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeIsStandbyScrimLight(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawFontColor
) {
    return nokia::NokiaOsCore::themeIsStandbyScrimLight(fromJString(env, rawFontColor)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlongArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemePaletteColors(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawThemeId
) {
    const auto p = nokia::NokiaOsCore::themePaletteForId(fromJString(env, rawThemeId));
    const jlong vals[16] = {
        static_cast<jlong>(p.isDark ? 1 : 0),
        static_cast<jlong>(p.statusBarBg),
        static_cast<jlong>(p.headerBgTop),
        static_cast<jlong>(p.headerBgBottom),
        static_cast<jlong>(p.screenBg),
        static_cast<jlong>(p.textPrimary),
        static_cast<jlong>(p.textSecondary),
        static_cast<jlong>(p.highlightTop),
        static_cast<jlong>(p.highlightBottom),
        static_cast<jlong>(p.highlightText),
        static_cast<jlong>(p.dividerColor),
        static_cast<jlong>(p.softkeyBgTop),
        static_cast<jlong>(p.softkeyBgBottom),
        static_cast<jlong>(p.softkeyText),
        static_cast<jlong>(p.accent),
        static_cast<jlong>(p.standbyClockColor)
    };
    jlongArray arr = env->NewLongArray(16);
    if (arr != nullptr) {
        env->SetLongArrayRegion(arr, 0, 16, vals);
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeSetActive(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawThemeId
) {
    osCore().themeSetActive(fromJString(env, rawThemeId));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeActiveId(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string out = osCore().themeActiveId();
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeSetActiveWallpaper(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawWallpaperId
) {
    osCore().themeSetActiveWallpaper(fromJString(env, rawWallpaperId));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeActiveWallpaperId(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string out = osCore().themeActiveWallpaperId();
    return env->NewStringUTF(out.c_str());
}

// ==================== Sound Profile OS Service ====================

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeProfileDefaults(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawId
) {
    const auto d = nokia::NokiaOsCore::profileDefaultsFor(fromJString(env, rawId));
    const std::string fields[7] = {
        d.ringtone,
        d.ringingType,
        std::to_string(d.ringVolume),
        d.vibratingAlert ? "1" : "0",
        d.messageTone,
        std::to_string(d.keypadToneLevel),
        d.warningTones ? "1" : "0"
    };
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(7, strCls, nullptr);
    if (arr != nullptr) {
        for (jsize i = 0; i < 7; ++i) {
            jstring s = env->NewStringUTF(fields[i].c_str());
            env->SetObjectArrayElement(arr, i, s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

// ==================== Keypad Multi-Tap & T9 Input OS Service ====================

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputNextMode(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint mode
) {
    return static_cast<jint>(nokia::NokiaOsCore::inputNextMode(static_cast<int32_t>(mode)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputDefaultModeForType(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint inputType
) {
    return static_cast<jint>(nokia::NokiaOsCore::inputDefaultModeForType(static_cast<int32_t>(inputType)));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputIsNumericOnlyType(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint inputType
) {
    return nokia::NokiaOsCore::inputIsNumericOnlyType(static_cast<int32_t>(inputType)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputIsPasswordType(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint inputType
) {
    return nokia::NokiaOsCore::inputIsPasswordType(static_cast<int32_t>(inputType)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputAllowsModeSwitch(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint inputType
) {
    return nokia::NokiaOsCore::inputAllowsModeSwitch(static_cast<int32_t>(inputType)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputTypeFromHtmlType(
    JNIEnv* env,
    jobject /* thiz */,
    jstring htmlType
) {
    return static_cast<jint>(nokia::NokiaOsCore::inputTypeFromHtmlType(fromJString(env, htmlType)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputFormatDateDigits(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawDigits
) {
    const std::string out = nokia::NokiaOsCore::inputFormatDateDigits(fromJString(env, rawDigits));
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputFormatTimeDigits(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawDigits
) {
    const std::string out = nokia::NokiaOsCore::inputFormatTimeDigits(fromJString(env, rawDigits));
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputBadgeFor(
    JNIEnv* env,
    jobject /* thiz */,
    jint mode,
    jstring langCode
) {
    const std::string out = nokia::NokiaOsCore::inputBadgeFor(
        static_cast<int32_t>(mode),
        fromJString(env, langCode)
    );
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputT9Candidates(
    JNIEnv* env,
    jobject /* thiz */,
    jstring digits
) {
    const auto list = nokia::NokiaOsCore::inputT9Candidates(fromJString(env, digits));
    jclass strCls = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(list.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < list.size(); ++i) {
            jstring s = env->NewStringUTF(list[i].c_str());
            env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputCharForMultiTap(
    JNIEnv* env,
    jobject /* thiz */,
    jchar keyChar,
    jint tapCount,
    jint mode,
    jstring langCode
) {
    const char c = (keyChar <= 0x7F) ? static_cast<char>(keyChar) : '\0';
    const std::string out = nokia::NokiaOsCore::inputCharForMultiTap(
        c,
        static_cast<int32_t>(tapCount),
        static_cast<int32_t>(mode),
        fromJString(env, langCode)
    );
    return env->NewStringUTF(out.c_str());
}

// ==================== Connectivity OS Service ====================

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnSyncState(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean bluetoothOn,
    jboolean bluetoothVisible,
    jstring bluetoothName,
    jboolean wifiEnabled,
    jboolean wifiConnected,
    jboolean hotspotOn,
    jstring hotspotSsid,
    jstring hotspotSecurity,
    jboolean mobileDataEnabled,
    jboolean flightMode,
    jstring usbMode,
    jboolean locationEnabled
) {
    nokia::NokiaConnectivityState st{};
    st.bluetoothOn = bluetoothOn == JNI_TRUE;
    st.bluetoothVisible = bluetoothVisible == JNI_TRUE;
    st.bluetoothName = fromJString(env, bluetoothName);
    st.wifiEnabled = wifiEnabled == JNI_TRUE;
    st.wifiConnected = wifiConnected == JNI_TRUE;
    st.hotspotOn = hotspotOn == JNI_TRUE;
    st.hotspotSsid = fromJString(env, hotspotSsid);
    st.hotspotSecurity = fromJString(env, hotspotSecurity);
    st.mobileDataEnabled = mobileDataEnabled == JNI_TRUE;
    st.flightMode = flightMode == JNI_TRUE;
    st.usbMode = fromJString(env, usbMode);
    st.locationEnabled = locationEnabled == JNI_TRUE;
    osCore().connSyncState(st);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnStatusSummary(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string out = osCore().connStatusSummary();
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnCanEnableRadio(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint radioKind,
    jboolean flightMode
) {
    const bool fm = flightMode == JNI_TRUE;
    nokia::ConnectivityPolicyResult res = nokia::ConnectivityPolicyResult::ALLOW;
    switch (radioKind) {
        case 0: res = nokia::NokiaOsCore::connCanEnableBluetooth(fm); break;
        case 1: res = nokia::NokiaOsCore::connCanEnableWifi(fm); break;
        case 2: res = nokia::NokiaOsCore::connCanEnableMobileData(fm); break;
        case 3: res = nokia::NokiaOsCore::connCanEnableLocation(fm); break;
        default: res = nokia::ConnectivityPolicyResult::ALLOW; break;
    }
    return static_cast<jint>(res);
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnCanEnableHotspot(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean flightMode,
    jstring ssid,
    jstring password,
    jstring security
) {
    const auto res = nokia::NokiaOsCore::connCanEnableHotspot(
        flightMode == JNI_TRUE,
        fromJString(env, ssid),
        fromJString(env, password),
        fromJString(env, security)
    );
    return static_cast<jint>(res);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnIsValidHotspotPassword(
    JNIEnv* env,
    jobject /* thiz */,
    jstring password,
    jstring security
) {
    return nokia::NokiaOsCore::connIsValidHotspotPassword(
        fromJString(env, password),
        fromJString(env, security)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnCycleHotspotSecurity(
    JNIEnv* env,
    jobject /* thiz */,
    jstring current
) {
    const std::string out = nokia::NokiaOsCore::connCycleHotspotSecurity(fromJString(env, current));
    return env->NewStringUTF(out.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnNormalizeUsbMode(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawMode
) {
    const std::string out = nokia::NokiaOsCore::connNormalizeUsbMode(fromJString(env, rawMode));
    return env->NewStringUTF(out.c_str());
}

} // extern "C"
