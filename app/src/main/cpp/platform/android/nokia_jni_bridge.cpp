#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <cmath>
#include <string>
#include <vector>
#include "../../core/NokiaDisplayEngine.hpp"
#include "../../core/NokiaFontEngine.hpp"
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
#include "../../core/NokiaPhotoEditorService.hpp"
#include "../../core/NokiaCalculatorService.hpp"
#include "../../core/NokiaJvmCore.hpp"
#include "../../core/NokiaJvmInterpreter.hpp"
#include "../../hal/android/nokia_hal_android.h"
#include "nokia_jni_utf.hpp"

#define LOG_TAG "NokiaOSNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {
nokia::NokiaOsCore& osCore() {
    static nokia::NokiaOsCore instance;
    return instance;
}
} // namespace

namespace nokia::jni {
nokia::NokiaOsCore& sharedOsCore() {
    return osCore();
}
} // namespace nokia::jni

namespace {

nokia::NokiaClipboard& nativeClipboard() {
    static nokia::NokiaClipboard instance;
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
    return nokia::jni::fromJString(env, value);
}

jstring toJString(JNIEnv* env, std::string_view utf8) {
    return nokia::jni::toJString(env, utf8);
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
    return toJString(env, summary);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeGetOpenGlVersion(
    JNIEnv* env,
    jobject /* thiz */
) {
    std::string version = osCore().gpuOpenGlVersion();
    return toJString(env, version);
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

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailSetSmtpConfig(
    JNIEnv* env,
    jobject /* thiz */,
    jstring senderEmail,
    jstring senderName,
    jstring smtpHost,
    jint smtpPort,
    jint securityMode,
    jstring username,
    jstring password
) {
    nokia::NokiaSmtpConfig cfg;
    cfg.senderEmail = fromJString(env, senderEmail);
    cfg.senderName = fromJString(env, senderName);
    cfg.smtpHost = fromJString(env, smtpHost);
    cfg.smtpPort = static_cast<int32_t>(smtpPort);
    cfg.security = (securityMode == 1)
        ? NOKIA_SMTP_SEC_SSL_TLS
        : (securityMode == 2 ? NOKIA_SMTP_SEC_NONE : NOKIA_SMTP_SEC_STARTTLS);
    cfg.username = fromJString(env, username);
    cfg.password = fromJString(env, password);
    osCore().setMailSmtpConfig(cfg);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailIsSmtpConfigured(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().isMailSmtpConfigured() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailIsValidEmail(
    JNIEnv* env,
    jobject /* thiz */,
    jstring email
) {
    return nokia::NokiaMailService::isValidEmailAddress(fromJString(env, email))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailIsValidSmtpHost(
    JNIEnv* env,
    jobject /* thiz */,
    jstring host
) {
    return nokia::NokiaMailService::isValidSmtpHost(fromJString(env, host))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailIsValidSmtpConfig(
    JNIEnv* env,
    jobject /* thiz */,
    jstring senderEmail,
    jstring senderName,
    jstring smtpHost,
    jint smtpPort,
    jint securityMode,
    jstring username
) {
    nokia::NokiaSmtpConfig cfg;
    cfg.senderEmail = fromJString(env, senderEmail);
    cfg.senderName = fromJString(env, senderName);
    cfg.smtpHost = fromJString(env, smtpHost);
    cfg.smtpPort = static_cast<int32_t>(smtpPort);
    cfg.security = (securityMode == 1)
        ? NOKIA_SMTP_SEC_SSL_TLS
        : (securityMode == 2 ? NOKIA_SMTP_SEC_NONE : NOKIA_SMTP_SEC_STARTTLS);
    cfg.username = fromJString(env, username);
    return nokia::NokiaMailService::isValidSmtpConfig(cfg) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailSanitizeHeader(
    JNIEnv* env,
    jobject /* thiz */,
    jstring raw
) {
    const std::string out = nokia::NokiaMailService::sanitizeHeaderValue(fromJString(env, raw));
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailDotStuffBody(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawBody
) {
    const std::string out = nokia::NokiaMailService::dotStuffBody(fromJString(env, rawBody));
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailBuildRfc5322(
    JNIEnv* env,
    jobject /* thiz */,
    jstring fromEmail,
    jstring fromName,
    jstring toEmail,
    jstring subject,
    jstring body,
    jstring dateRfc2822
) {
    const std::string out = osCore().mailBuildRfc5322(
        fromJString(env, fromEmail),
        fromJString(env, fromName),
        fromJString(env, toEmail),
        fromJString(env, subject),
        fromJString(env, body),
        fromJString(env, dateRfc2822)
    );
    return toJString(env, out);
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailParseReplyCode(
    JNIEnv* env,
    jobject /* thiz */,
    jstring line
) {
    return static_cast<jint>(nokia::NokiaMailService::parseSmtpReplyCode(fromJString(env, line)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMailDefaultPort(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint securityMode
) {
    const NokiaSmtpSecurity sec = (securityMode == 1)
        ? NOKIA_SMTP_SEC_SSL_TLS
        : (securityMode == 2 ? NOKIA_SMTP_SEC_NONE : NOKIA_SMTP_SEC_STARTTLS);
    return static_cast<jint>(nokia::NokiaMailService::defaultPortForSecurity(sec));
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
    const std::string utf8 = fromJString(env, text);
    auto res = nativeClipboard().copyText(utf8, isSensitive == JNI_TRUE);
    return static_cast<jint>(res.status);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeClipboardRead(
    JNIEnv* env,
    jobject /* thiz */
) {
    auto res = nativeClipboard().readText();
    if (!res.ok()) return toJString(env, "");
    return toJString(env, res.text);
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
    const std::string utf8 = fromJString(env, text);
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
    osCore().a11ySetConfig(cfg);
}

JNIEXPORT jfloatArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeA11ySyncAndGetConfig(
    JNIEnv* env,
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
    NokiaA11yConfig raw{};
    raw.high_contrast_focus = (highContrastFocus == JNI_TRUE);
    raw.selection_highlight_high_contrast = (highContrastSelection == JNI_TRUE);
    raw.pointer_speed = pointerSpeed;
    raw.text_scale = textScale;
    raw.long_press_ms = static_cast<uint32_t>(longPressMs > 0 ? longPressMs : 0);
    raw.key_repeat_ms = static_cast<uint32_t>(keyRepeatMs > 0 ? keyRepeatMs : 0);
    raw.announcements_enabled = (announcements == JNI_TRUE);
    raw.tts_enabled = (ttsEnabled == JNI_TRUE);
    const NokiaA11yConfig clamped = osCore().a11ySetConfig(raw);
    jfloat packed[8] = {
        clamped.high_contrast_focus ? 1.0f : 0.0f,
        clamped.selection_highlight_high_contrast ? 1.0f : 0.0f,
        clamped.pointer_speed,
        clamped.text_scale,
        static_cast<jfloat>(clamped.long_press_ms),
        static_cast<jfloat>(clamped.key_repeat_ms),
        clamped.announcements_enabled ? 1.0f : 0.0f,
        clamped.tts_enabled ? 1.0f : 0.0f
    };
    jfloatArray out = env->NewFloatArray(8);
    if (out != nullptr) {
        env->SetFloatArrayRegion(out, 0, 8, packed);
    }
    return out;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeA11yShouldAnnounce(
    JNIEnv* env,
    jobject /* thiz */,
    jstring message
) {
    const std::string text = fromJString(env, message);
    osCore().a11yRecordAnnouncement(text);
    return osCore().a11yShouldAnnounce(text) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeA11yShouldSpeak(
    JNIEnv* env,
    jobject /* thiz */,
    jstring message
) {
    const std::string text = fromJString(env, message);
    return osCore().a11yShouldSpeak(text) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeA11yStatusSummary(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().a11yStatusSummary());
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
    return toJString(env, clean);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeFsNormalizeRelPath(
    JNIEnv* env,
    jobject /* thiz */,
    jstring relPath
) {
    const std::string norm = nokia::NokiaFileManagerService::normalizeRelPath(fromJString(env, relPath));
    return toJString(env, norm);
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
    return toJString(env, ok ? outRel : "");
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
    return toJString(env, ok ? outRel : "");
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
    return toJString(env, ok ? outRel : "");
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
    return toJString(env, ok ? outRel : "");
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
    return toJString(env, ok ? outRel : "");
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
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(5, strCls, nullptr);
    if (arr != nullptr) {
        const std::string fields[5] = {
            std::to_string(static_cast<int>(clip.op)),
            clip.sourceVolume == nokia::NokiaStorageVolume::MEMORY_CARD ? "MemoryCard" : "Phone",
            clip.sourceRelPath,
            clip.displayName,
            clip.isDirectory ? "1" : "0"
        };
        for (jsize i = 0; i < 5; ++i) {
            jstring s = toJString(env, fields[i]);
            env->SetObjectArrayElement(arr, i, s);
            env->DeleteLocalRef(s);
        }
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
    return toJString(env, ok ? outRel : "");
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
    return toJString(env, norm);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelIsEmergency(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawNumber
) {
    return nokia::NokiaOsCore::telIsEmergencyNumber(fromJString(env, rawNumber)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelEmergencyServiceLabel(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawNumber
) {
    return toJString(env, nokia::NokiaOsCore::telEmergencyServiceLabel(fromJString(env, rawNumber)));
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
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(4, strCls, nullptr);
    if (arr != nullptr) {
        const std::string fields[4] = {
            std::to_string(static_cast<int>(cmd.type)),
            cmd.arg1,
            cmd.arg2,
            cmd.arg3
        };
        for (jsize i = 0; i < 4; ++i) {
            jstring s = toJString(env, fields[i]);
            env->SetObjectArrayElement(arr, i, s);
            env->DeleteLocalRef(s);
        }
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
    return toJString(env, vcard);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelAppendDtmfDigit(
    JNIEnv* env,
    jobject /* thiz */,
    jstring currentBuffer,
    jchar ch
) {
    const std::string buf = fromJString(env, currentBuffer);
    const char asciiCh = (ch <= 0x7F) ? static_cast<char>(ch) : '\0';
    return toJString(env, nokia::NokiaOsCore::telAppendDtmfDigit(buf, asciiCh));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeTelBackspaceDtmfDigit(
    JNIEnv* env,
    jobject /* thiz */,
    jstring currentBuffer
) {
    const std::string buf = fromJString(env, currentBuffer);
    return toJString(env, nokia::NokiaOsCore::telBackspaceDtmfDigit(buf));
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
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(args.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < args.size(); ++i) {
            jstring item = toJString(env, args[i]);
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
    return toJString(env, ret);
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
    return toJString(env, name);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmHostSuperClass(
    JNIEnv* env,
    jobject /* thiz */,
    jstring internalName
) {
    const std::string sup = nokia::NokiaOsCore::jvmHostSuperClass(fromJString(env, internalName));
    return toJString(env, sup);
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
    return toJString(env, built);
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

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioSetTunerMode(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint modeId
) {
    const auto mode = (modeId == 1)
        ? nokia::RadioTunerMode::OFFLINE_HW
        : nokia::RadioTunerMode::ONLINE;
    osCore().radioSetTunerMode(mode);
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioTunerMode(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().radioTunerMode());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioHwAvailable(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().radioIsHwAvailable() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioHwOpen(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().radioHwOpen() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioHwClose(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().radioHwClose();
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioSetHwFreqKhz(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint freqKhz
) {
    return static_cast<jint>(osCore().radioSetHwFreqKhz(static_cast<int32_t>(freqKhz)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioHwFreqKhz(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().radioHwFreqKhz());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioStepHwFreq(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint deltaSteps
) {
    return static_cast<jint>(osCore().radioStepHwFreq(static_cast<int32_t>(deltaSteps)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioHwSeek(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean upward
) {
    return static_cast<jint>(osCore().radioHwSeek(upward == JNI_TRUE));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioHwSignal(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().radioHwSignal());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeRadioFormatFreqMhz(
    JNIEnv* env,
    jobject /* thiz */,
    jint freqKhz
) {
    return toJString(env, nokia::NokiaOsCore::radioFormatFreqMhz(static_cast<int32_t>(freqKhz)));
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
    return toJString(env, out);
}

// ==================== Theme & Wallpaper OS Service ====================

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeResolveId(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawId
) {
    const std::string out = nokia::NokiaOsCore::themeResolveId(fromJString(env, rawId));
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeResolveWallpaperId(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawId
) {
    const std::string out = nokia::NokiaOsCore::themeResolveWallpaperId(fromJString(env, rawId));
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeThemeMatchingWallpaper(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawThemeId
) {
    const std::string out = nokia::NokiaOsCore::themeMatchingWallpaper(fromJString(env, rawThemeId));
    return toJString(env, out);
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
    return toJString(env, out);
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
    return toJString(env, out);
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
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(7, strCls, nullptr);
    if (arr != nullptr) {
        for (jsize i = 0; i < 7; ++i) {
            jstring s = toJString(env, fields[i]);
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
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputFormatTimeDigits(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawDigits
) {
    const std::string out = nokia::NokiaOsCore::inputFormatTimeDigits(fromJString(env, rawDigits));
    return toJString(env, out);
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
    return toJString(env, out);
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputT9Candidates(
    JNIEnv* env,
    jobject /* thiz */,
    jstring digits
) {
    const auto list = nokia::NokiaOsCore::inputT9Candidates(fromJString(env, digits));
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(list.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < list.size(); ++i) {
            jstring s = toJString(env, list[i]);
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
    return toJString(env, out);
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputEmojiPalette(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto& list = nokia::NokiaOsCore::inputEmojiPalette();
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(list.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < list.size(); ++i) {
            jstring s = toJString(env, list[i]);
            env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputSymbolPalette(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto& list = nokia::NokiaOsCore::inputSymbolPalette();
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(list.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < list.size(); ++i) {
            jstring s = toJString(env, list[i]);
            env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInputSymbolPickerHandleKey(
    JNIEnv* env,
    jobject /* thiz */,
    jint activeTab,
    jboolean inTabBar,
    jint selectedIndex,
    jint keyCode
) {
    const auto r = nokia::NokiaOsCore::inputSymbolPickerHandleKey(
        static_cast<int32_t>(activeTab),
        inTabBar == JNI_TRUE,
        static_cast<int32_t>(selectedIndex),
        static_cast<int32_t>(keyCode)
    );
    const jint packed[4] = {
        static_cast<jint>(r.action),
        static_cast<jint>(r.activeTab),
        r.inTabBar ? 1 : 0,
        static_cast<jint>(r.selectedIndex)
    };
    jintArray out = env->NewIntArray(4);
    if (out != nullptr) {
        env->SetIntArrayRegion(out, 0, 4, packed);
    }
    return out;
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
    return toJString(env, out);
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
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeConnNormalizeUsbMode(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawMode
) {
    const std::string out = nokia::NokiaOsCore::connNormalizeUsbMode(fromJString(env, rawMode));
    return toJString(env, out);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtIsValidAddress(
    JNIEnv* env,
    jobject /* thiz */,
    jstring address
) {
    return nokia::NokiaOsCore::btIsValidAddress(fromJString(env, address)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtNormalizeAddress(
    JNIEnv* env,
    jobject /* thiz */,
    jstring address
) {
    return toJString(env, nokia::NokiaOsCore::btNormalizeAddress(fromJString(env, address)));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtSetScanning(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean scanning,
    jstring errorText
) {
    osCore().btSetScanning(scanning == JNI_TRUE, fromJString(env, errorText));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtIsScanning(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().btIsScanning() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtLastError(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().btLastError());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtUpsertDevice(
    JNIEnv* env,
    jobject /* thiz */,
    jstring address,
    jstring name,
    jint rssi,
    jint devClass,
    jboolean paired,
    jboolean connected
) {
    nokia::NokiaBtDeviceInfo dev{};
    dev.address = fromJString(env, address);
    dev.name = fromJString(env, name);
    dev.rssi = static_cast<int32_t>(rssi);
    dev.deviceClass = static_cast<nokia::NokiaBtDevClass>(devClass);
    dev.paired = paired == JNI_TRUE;
    dev.connected = connected == JNI_TRUE;
    return osCore().btUpsertDevice(dev) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtRemoveDevice(
    JNIEnv* env,
    jobject /* thiz */,
    jstring address
) {
    return osCore().btRemoveDevice(fromJString(env, address)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtClearScanResults(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().btClearScanResults();
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtMarkPaired(
    JNIEnv* env,
    jobject /* thiz */,
    jstring address,
    jboolean paired
) {
    return osCore().btMarkPaired(fromJString(env, address), paired == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtMarkConnected(
    JNIEnv* env,
    jobject /* thiz */,
    jstring address,
    jboolean connected
) {
    return osCore().btMarkConnected(fromJString(env, address), connected == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeBtGetDevicesPacked(
    JNIEnv* env,
    jobject /* thiz */,
    jint filterMode
) {
    std::vector<nokia::NokiaBtDeviceInfo> list;
    if (filterMode == 1) {
        list = osCore().btPairedDevices();
    } else if (filterMode == 2) {
        list = osCore().btDiscoveredDevices();
    } else {
        list = osCore().btAllDevices();
    }
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(list.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < list.size(); ++i) {
            std::string cleanName = list[i].name;
            for (char& c : cleanName) {
                if (c == '\t' || c == '\n' || c == '\r') c = ' ';
            }
            const std::string packed =
                list[i].address + "\t" +
                cleanName + "\t" +
                std::to_string(list[i].rssi) + "\t" +
                std::to_string(static_cast<int32_t>(list[i].deviceClass)) + "\t" +
                (list[i].paired ? "1" : "0") + "\t" +
                (list[i].connected ? "1" : "0");
            jstring s = toJString(env, packed);
            env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiIsValidSsid(
    JNIEnv* env,
    jobject /* thiz */,
    jstring ssid
) {
    return nokia::NokiaOsCore::wifiIsValidSsid(fromJString(env, ssid)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiNormalizeSsid(
    JNIEnv* env,
    jobject /* thiz */,
    jstring ssid
) {
    return toJString(env, nokia::NokiaOsCore::wifiNormalizeSsid(fromJString(env, ssid)));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiSetScanning(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean scanning,
    jstring errorText
) {
    osCore().wifiSetScanning(scanning == JNI_TRUE, fromJString(env, errorText));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiIsScanning(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().wifiIsScanning() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiLastError(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().wifiLastError());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiUpsertNetwork(
    JNIEnv* env,
    jobject /* thiz */,
    jstring ssid,
    jstring bssid,
    jint rssi,
    jint freqMhz,
    jint security,
    jboolean saved,
    jboolean connected
) {
    nokia::NokiaWifiNetworkInfo net{};
    net.ssid = fromJString(env, ssid);
    net.bssid = fromJString(env, bssid);
    net.rssi = static_cast<int32_t>(rssi);
    net.freqMhz = static_cast<int32_t>(freqMhz);
    net.security = static_cast<nokia::NokiaWifiSecType>(security);
    net.saved = saved == JNI_TRUE;
    net.connected = connected == JNI_TRUE;
    return osCore().wifiUpsertNetwork(net) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiClearScanResults(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().wifiClearScanResults();
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiMarkConnected(
    JNIEnv* env,
    jobject /* thiz */,
    jstring ssid,
    jboolean connected
) {
    return osCore().wifiMarkConnected(fromJString(env, ssid), connected == JNI_TRUE) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiForgetNetwork(
    JNIEnv* env,
    jobject /* thiz */,
    jstring ssid
) {
    return osCore().wifiForgetNetwork(fromJString(env, ssid)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiConnectedSsid(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().wifiConnectedSsid());
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeWifiGetNetworksPacked(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto list = osCore().wifiAllNetworks();
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(list.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < list.size(); ++i) {
            std::string cleanSsid = list[i].ssid;
            for (char& c : cleanSsid) {
                if (c == '\t' || c == '\n' || c == '\r') c = ' ';
            }
            const std::string packed =
                cleanSsid + "\t" +
                list[i].bssid + "\t" +
                std::to_string(list[i].rssi) + "\t" +
                std::to_string(list[i].freqMhz) + "\t" +
                std::to_string(static_cast<int32_t>(list[i].security)) + "\t" +
                (list[i].saved ? "1" : "0") + "\t" +
                (list[i].connected ? "1" : "0");
            jstring s = toJString(env, packed);
            env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHotspotSyncTelemetry(
    JNIEnv* env,
    jobject /* thiz */,
    jint clientCount,
    jstring gatewayIp,
    jstring errorText
) {
    osCore().hotspotSyncTelemetry(
        static_cast<int32_t>(clientCount),
        fromJString(env, gatewayIp),
        fromJString(env, errorText)
    );
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHotspotClientCount(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().hotspotClientCount());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHotspotGatewayIp(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().hotspotGatewayIp());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHotspotLastError(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().hotspotLastError());
}

// ============================================================================
// Pure C++20 Nokia S40 OS Settings Service JNI Bridge
// ============================================================================

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsSyncState(
    JNIEnv* env,
    jobject /* thiz */,
    jstring languageCode,
    jboolean time24h,
    jstring dateFormat,
    jboolean autoTimeUpdate,
    jstring timeZone,
    jstring dualSimMode,
    jstring sim1Name,
    jstring sim2Name,
    jstring defaultCallSim,
    jstring defaultSmsSim,
    jstring defaultDataSim,
    jstring configDefaultName,
    jstring configApn,
    jstring configProxy,
    jint configProxyPort,
    jstring configApnUser,
    jstring configApnAuth,
    jstring configPreferredBrowser,
    jboolean configTlsRequired,
    jboolean configActive
) {
    nokia::NokiaSettingsState st{};
    st.languageCode = fromJString(env, languageCode);
    st.time24h = time24h == JNI_TRUE;
    st.dateFormat = fromJString(env, dateFormat);
    st.autoTimeUpdate = autoTimeUpdate == JNI_TRUE;
    st.timeZone = fromJString(env, timeZone);
    st.dualSimMode = fromJString(env, dualSimMode);
    st.sim1Name = fromJString(env, sim1Name);
    st.sim2Name = fromJString(env, sim2Name);
    st.defaultCallSim = fromJString(env, defaultCallSim);
    st.defaultSmsSim = fromJString(env, defaultSmsSim);
    st.defaultDataSim = fromJString(env, defaultDataSim);
    st.configDefaultName = fromJString(env, configDefaultName);
    st.configApn = fromJString(env, configApn);
    st.configProxy = fromJString(env, configProxy);
    st.configProxyPort = configProxyPort;
    st.configApnUser = fromJString(env, configApnUser);
    st.configApnAuth = fromJString(env, configApnAuth);
    st.configPreferredBrowser = fromJString(env, configPreferredBrowser);
    st.configTlsRequired = configTlsRequired == JNI_TRUE;
    st.configActive = configActive == JNI_TRUE;
    osCore().settingsSyncState(st);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsStatusSummary(
    JNIEnv* env,
    jobject /* thiz */
) {
    const std::string out = osCore().settingsStatusSummary();
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsNormalizeLanguageCode(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawCode
) {
    const std::string out = nokia::NokiaOsCore::settingsNormalizeLanguageCode(fromJString(env, rawCode));
    return toJString(env, out);
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsLanguageLabel(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawCode
) {
    const std::string out = nokia::NokiaOsCore::settingsLanguageLabel(fromJString(env, rawCode));
    return toJString(env, out);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsIsRtlLanguage(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawCode
) {
    return nokia::NokiaOsCore::settingsIsRtlLanguage(fromJString(env, rawCode)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeGetLocaleStrings(
    JNIEnv* env,
    jobject /* thiz */,
    jstring langCode
) {
    const std::string code = fromJString(env, langCode);
    const nokia::NokiaLocaleStrings& ls = nokia::NokiaOsCore::localeStringsFor(code);
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    const char* const fields[24] = {
        ls.menu, ls.goTo, ls.names, ls.options, ls.back, ls.select,
        ls.ok, ls.cancel, ls.exit, ls.clear, ls.messaging, ls.contacts,
        ls.callRegister, ls.settings, ls.gallery, ls.files, ls.media, ls.camera,
        ls.organiser, ls.games, ls.applications, ls.web, ls.unlock, ls.keypadLocked
    };
    jobjectArray arr = env->NewObjectArray(24, strCls, nullptr);
    if (arr != nullptr) {
        for (jsize i = 0; i < 24; ++i) {
            jstring s = toJString(env, fields[i] ? fields[i] : "");
            env->SetObjectArrayElement(arr, i, s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsFormatTimeHm(
    JNIEnv* env,
    jobject /* thiz */,
    jint hour24,
    jint minute,
    jboolean time24h
) {
    const std::string out = nokia::NokiaOsCore::settingsFormatTimeHm(hour24, minute, time24h == JNI_TRUE);
    return toJString(env, out);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsIsValidApn(
    JNIEnv* env,
    jobject /* thiz */,
    jstring rawApn
) {
    return nokia::NokiaOsCore::settingsIsValidApn(fromJString(env, rawApn)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsIsValidProxyPort(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint port
) {
    return nokia::NokiaOsCore::settingsIsValidProxyPort(port) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeSettingsResolveSimSlot(
    JNIEnv* env,
    jobject /* thiz */,
    jint actionKind,
    jstring dualSimMode,
    jstring defaultPref,
    jboolean sim1Ready,
    jboolean sim2Ready
) {
    const auto kind = (actionKind == 1)
        ? nokia::SimActionKind::SMS
        : (actionKind == 2 ? nokia::SimActionKind::DATA : nokia::SimActionKind::CALL);
    const auto res = nokia::NokiaOsCore::settingsResolveSimSlot(
        kind,
        fromJString(env, dualSimMode),
        fromJString(env, defaultPref),
        sim1Ready == JNI_TRUE,
        sim2Ready == JNI_TRUE
    );
    return static_cast<jint>(res);
}

// ============================================================================
// Pure C++20 Nokia S40 OS Music Player & Video Player Service JNI Bridge
// ============================================================================

static NokiaMediaState toMediaState(jint stateId) noexcept {
    switch (stateId) {
        case 1: return NOKIA_MEDIA_PLAYING;
        case 2: return NOKIA_MEDIA_PAUSED;
        case 3: return NOKIA_MEDIA_STOPPED;
        case 4: return NOKIA_MEDIA_ERROR;
        default: return NOKIA_MEDIA_IDLE;
    }
}

static std::vector<nokia::NokiaMediaTrack> readMediaTracksFromJni(
    JNIEnv* env,
    jlongArray ids,
    jobjectArray names,
    jobjectArray paths,
    jobjectArray mimeTypes,
    jintArray sizesKb,
    NokiaMediaKind kind
) {
    std::vector<nokia::NokiaMediaTrack> out;
    if (!ids || !names || !paths) return out;
    const jsize n = env->GetArrayLength(ids);
    if (n <= 0) return out;
    jlong* idPtr = env->GetLongArrayElements(ids, nullptr);
    jint* szPtr = sizesKb ? env->GetIntArrayElements(sizesKb, nullptr) : nullptr;
    const jsize nameLen = env->GetArrayLength(names);
    const jsize pathLen = env->GetArrayLength(paths);
    const jsize mimeLen = mimeTypes ? env->GetArrayLength(mimeTypes) : 0;
    const jsize szLen = sizesKb ? env->GetArrayLength(sizesKb) : 0;
    out.reserve(static_cast<size_t>(n));
    for (jsize i = 0; i < n; ++i) {
        nokia::NokiaMediaTrack tr;
        tr.id = idPtr ? static_cast<int64_t>(idPtr[i]) : 0;
        if (i < nameLen) {
            auto s = static_cast<jstring>(env->GetObjectArrayElement(names, i));
            tr.name = fromJString(env, s);
            if (s) env->DeleteLocalRef(s);
        }
        if (i < pathLen) {
            auto s = static_cast<jstring>(env->GetObjectArrayElement(paths, i));
            tr.path = fromJString(env, s);
            if (s) env->DeleteLocalRef(s);
        }
        if (mimeTypes && i < mimeLen) {
            auto s = static_cast<jstring>(env->GetObjectArrayElement(mimeTypes, i));
            tr.mimeType = fromJString(env, s);
            if (s) env->DeleteLocalRef(s);
        }
        if (szPtr && i < szLen) {
            tr.sizeKb = static_cast<int32_t>(szPtr[i]);
        }
        tr.kind = kind;
        out.push_back(std::move(tr));
    }
    if (idPtr) env->ReleaseLongArrayElements(ids, idPtr, JNI_ABORT);
    if (szPtr) env->ReleaseIntArrayElements(sizesKb, szPtr, JNI_ABORT);
    return out;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMediaIsAudioFile(
    JNIEnv* env, jobject /* thiz */, jstring name, jstring mimeType, jstring folder
) {
    return nokia::NokiaOsCore::mediaIsAudioFile(
        fromJString(env, name), fromJString(env, mimeType), fromJString(env, folder)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMediaIsVideoFile(
    JNIEnv* env, jobject /* thiz */, jstring name, jstring mimeType, jstring folder
) {
    return nokia::NokiaOsCore::mediaIsVideoFile(
        fromJString(env, name), fromJString(env, mimeType), fromJString(env, folder)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMediaHandleMusicKey(
    JNIEnv* /* env */, jobject /* thiz */, jint keyCode, jboolean isLongPress, jboolean isRepeat
) {
    return static_cast<jint>(nokia::NokiaOsCore::mediaHandleMusicKey(
        static_cast<NokiaKeyCode>(keyCode), isLongPress == JNI_TRUE, isRepeat == JNI_TRUE
    ));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMediaHandleVideoKey(
    JNIEnv* /* env */, jobject /* thiz */, jint keyCode, jboolean isLongPress, jboolean isRepeat
) {
    return static_cast<jint>(nokia::NokiaOsCore::mediaHandleVideoKey(
        static_cast<NokiaKeyCode>(keyCode), isLongPress == JNI_TRUE, isRepeat == JNI_TRUE
    ));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMediaSeekDeltaForKey(
    JNIEnv* /* env */, jobject /* thiz */, jboolean isForward, jboolean isRepeat
) {
    const uint64_t step = nokia::NokiaOsCore::mediaSeekDeltaForKey(
        isForward == JNI_TRUE, isRepeat == JNI_TRUE
    );
    return isForward == JNI_TRUE ? static_cast<jint>(step) : -static_cast<jint>(step);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicSetPlaylist(
    JNIEnv* env, jobject /* thiz */,
    jlongArray ids, jobjectArray names, jobjectArray paths, jobjectArray mimeTypes, jintArray sizesKb
) {
    osCore().musicSetPlaylist(readMediaTracksFromJni(env, ids, names, paths, mimeTypes, sizesKb, NOKIA_MEDIA_AUDIO));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicOpen(
    JNIEnv* env, jobject /* thiz */, jlong fileId, jstring path, jstring name, jint indexInList
) {
    return osCore().musicOpen(
        static_cast<int64_t>(fileId), fromJString(env, path), fromJString(env, name), static_cast<int32_t>(indexInList)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicPlay(JNIEnv* /* env */, jobject /* thiz */) {
    return osCore().musicPlay() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicPause(JNIEnv* /* env */, jobject /* thiz */) {
    return osCore().musicPause() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicStop(JNIEnv* /* env */, jobject /* thiz */) {
    osCore().musicStop();
}

JNIEXPORT jlong JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicSeekBy(JNIEnv* /* env */, jobject /* thiz */, jlong deltaMs) {
    return static_cast<jlong>(osCore().musicSeekBy(static_cast<int64_t>(deltaMs)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicStepTrack(JNIEnv* /* env */, jobject /* thiz */, jint delta) {
    return static_cast<jint>(osCore().musicStepTrack(static_cast<int32_t>(delta)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicNextIndexOnComplete(JNIEnv* /* env */, jobject /* thiz */, jlong seed) {
    return static_cast<jint>(osCore().musicNextIndexOnComplete(static_cast<uint64_t>(seed)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicAdjustVolume(JNIEnv* /* env */, jobject /* thiz */, jint delta) {
    return static_cast<jint>(osCore().musicAdjustVolume(static_cast<int32_t>(delta)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicSetVolume(JNIEnv* /* env */, jobject /* thiz */, jint percent) {
    return static_cast<jint>(osCore().musicSetVolume(static_cast<int32_t>(percent)));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicToggleRepeat(JNIEnv* /* env */, jobject /* thiz */) {
    return osCore().musicToggleRepeat() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicSetRepeatMode(JNIEnv* /* env */, jobject /* thiz */, jint mode) {
    osCore().musicSetRepeatMode(static_cast<int32_t>(mode));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicCycleRepeatMode(JNIEnv* /* env */, jobject /* thiz */) {
    return static_cast<jint>(osCore().musicCycleRepeatMode());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicRepeatMode(JNIEnv* /* env */, jobject /* thiz */) {
    return static_cast<jint>(osCore().musicRepeatMode());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicToggleShuffle(JNIEnv* /* env */, jobject /* thiz */) {
    return osCore().musicToggleShuffle() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeMusicSyncState(
    JNIEnv* env, jobject /* thiz */, jint stateId, jlong positionMs, jlong durationMs, jstring error
) {
    osCore().musicSyncState(
        toMediaState(stateId),
        positionMs < 0 ? 0ULL : static_cast<uint64_t>(positionMs),
        durationMs < 0 ? 0ULL : static_cast<uint64_t>(durationMs),
        fromJString(env, error)
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoSetPlaylist(
    JNIEnv* env, jobject /* thiz */,
    jlongArray ids, jobjectArray names, jobjectArray paths, jobjectArray mimeTypes, jintArray sizesKb
) {
    osCore().videoSetPlaylist(readMediaTracksFromJni(env, ids, names, paths, mimeTypes, sizesKb, NOKIA_MEDIA_VIDEO));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoOpen(
    JNIEnv* env, jobject /* thiz */, jlong fileId, jstring path, jstring name, jint indexInList
) {
    return osCore().videoOpen(
        static_cast<int64_t>(fileId), fromJString(env, path), fromJString(env, name), static_cast<int32_t>(indexInList)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoPlay(JNIEnv* /* env */, jobject /* thiz */) {
    return osCore().videoPlay() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoPause(JNIEnv* /* env */, jobject /* thiz */) {
    return osCore().videoPause() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoStop(JNIEnv* /* env */, jobject /* thiz */) {
    osCore().videoStop();
}

JNIEXPORT jlong JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoSeekBy(JNIEnv* /* env */, jobject /* thiz */, jlong deltaMs) {
    return static_cast<jlong>(osCore().videoSeekBy(static_cast<int64_t>(deltaMs)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoStep(JNIEnv* /* env */, jobject /* thiz */, jint delta) {
    return static_cast<jint>(osCore().videoStep(static_cast<int32_t>(delta)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoAdjustVolume(JNIEnv* /* env */, jobject /* thiz */, jint delta) {
    return static_cast<jint>(osCore().videoAdjustVolume(static_cast<int32_t>(delta)));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoSetVolume(JNIEnv* /* env */, jobject /* thiz */, jint percent) {
    return static_cast<jint>(osCore().videoSetVolume(static_cast<int32_t>(percent)));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoToggleMute(JNIEnv* /* env */, jobject /* thiz */) {
    return osCore().videoToggleMute() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeVideoSyncState(
    JNIEnv* env, jobject /* thiz */, jint stateId, jlong positionMs, jlong durationMs, jstring error
) {
    osCore().videoSyncState(
        toMediaState(stateId),
        positionMs < 0 ? 0ULL : static_cast<uint64_t>(positionMs),
        durationMs < 0 ? 0ULL : static_cast<uint64_t>(durationMs),
        fromJString(env, error)
    );
}

// ============================================================================
// Pure C++20 Nokia S40 OS Emergency Alerts (WEA / Cell Broadcast) JNI Bridge
// ============================================================================

static jobjectArray packAlertRecordToStringArray(JNIEnv* env, const nokia::EmergencyAlertRecord& rec) {
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(8, strCls, nullptr);
    if (arr != nullptr) {
        const int32_t catId = static_cast<int32_t>(rec.category);
        const std::string fields[8] = {
            std::to_string(rec.id),
            std::to_string(rec.channelId),
            std::to_string(catId),
            nokia::NokiaOsCore::alertCategoryLabel(catId),
            rec.title,
            rec.body,
            std::to_string(rec.timestampMs),
            rec.acknowledged ? "1" : "0"
        };
        for (jsize i = 0; i < 8; ++i) {
            jstring s = toJString(env, fields[i]);
            env->SetObjectArrayElement(arr, i, s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertSyncConfig(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean extremeEnabled,
    jboolean severeEnabled,
    jboolean amberEnabled,
    jboolean testEnabled,
    jboolean soundEnabled,
    jboolean vibrateEnabled
) {
    nokia::EmergencyAlertConfig cfg{};
    cfg.nationalMandatoryAlwaysOn = true;
    cfg.extremeAlertsEnabled = (extremeEnabled == JNI_TRUE);
    cfg.severeAlertsEnabled = (severeEnabled == JNI_TRUE);
    cfg.amberAlertsEnabled = (amberEnabled == JNI_TRUE);
    cfg.testAlertsEnabled = (testEnabled == JNI_TRUE);
    cfg.alertSoundEnabled = (soundEnabled == JNI_TRUE);
    cfg.alertVibrateEnabled = (vibrateEnabled == JNI_TRUE);
    osCore().alertSyncConfig(cfg);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertCanDisableCategory(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint categoryId
) {
    return nokia::NokiaOsCore::alertCanDisableCategory(static_cast<int32_t>(categoryId))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertIsCategoryEnabled(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint categoryId
) {
    return osCore().alertIsCategoryEnabled(static_cast<int32_t>(categoryId))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertSetCategoryEnabled(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint categoryId,
    jboolean enabled
) {
    return osCore().alertSetCategoryEnabled(static_cast<int32_t>(categoryId), enabled == JNI_TRUE)
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertShouldDisplay(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint categoryId
) {
    return osCore().alertShouldDisplay(static_cast<int32_t>(categoryId))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertIsMandatoryCategory(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint categoryId
) {
    return nokia::NokiaOsCore::alertIsMandatoryCategory(static_cast<int32_t>(categoryId))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertShouldOverrideSilent(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint categoryId
) {
    return nokia::NokiaOsCore::alertShouldOverrideSilent(static_cast<int32_t>(categoryId))
        ? JNI_TRUE
        : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertDispatch(
    JNIEnv* env,
    jobject /* thiz */,
    jint categoryId,
    jstring titleUtf8,
    jstring bodyUtf8,
    jlong timestampMs
) {
    return osCore().alertDispatch(
        static_cast<int32_t>(categoryId),
        fromJString(env, titleUtf8),
        fromJString(env, bodyUtf8),
        static_cast<int64_t>(timestampMs)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertHasActive(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().alertHasActive() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertActiveFields(
    JNIEnv* env,
    jobject /* thiz */
) {
    if (!osCore().alertHasActive()) {
        return nullptr;
    }
    return packAlertRecordToStringArray(env, osCore().alertActive());
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertDismissActive(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().alertDismissActive();
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertHistoryFields(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto list = osCore().alertHistory();
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    const size_t n = list.size();
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(n * 8u), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < n; ++i) {
            const auto& rec = list[i];
            const size_t base = i * 8u;
            const int32_t catId = static_cast<int32_t>(rec.category);
            jstring s0 = toJString(env, std::to_string(rec.id));
            jstring s1 = toJString(env, std::to_string(rec.channelId));
            jstring s2 = toJString(env, std::to_string(catId));
            jstring s3 = toJString(env, nokia::NokiaOsCore::alertCategoryLabel(catId));
            jstring s4 = toJString(env, rec.title);
            jstring s5 = toJString(env, rec.body);
            jstring s6 = toJString(env, std::to_string(rec.timestampMs));
            jstring s7 = toJString(env, rec.acknowledged ? "1" : "0");
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 0u), s0);
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 1u), s1);
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 2u), s2);
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 3u), s3);
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 4u), s4);
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 5u), s5);
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 6u), s6);
            env->SetObjectArrayElement(arr, static_cast<jsize>(base + 7u), s7);
            env->DeleteLocalRef(s0);
            env->DeleteLocalRef(s1);
            env->DeleteLocalRef(s2);
            env->DeleteLocalRef(s3);
            env->DeleteLocalRef(s4);
            env->DeleteLocalRef(s5);
            env->DeleteLocalRef(s6);
            env->DeleteLocalRef(s7);
        }
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeAlertClearHistory(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().alertClearHistory();
}

// ==================== Pure C++20 UI Navigation & State Engine (Phase 1) ====================

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiResetToStandby(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().uiResetToStandby();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiPushScreen(
    JNIEnv* env,
    jobject /* thiz */,
    jstring routeKey,
    jstring title,
    jstring leftSoft,
    jstring centerSoft,
    jstring rightSoft,
    jint itemCount,
    jint initialIndex
) {
    osCore().uiPushScreen(
        fromJString(env, routeKey),
        fromJString(env, title),
        fromJString(env, leftSoft),
        fromJString(env, centerSoft),
        fromJString(env, rightSoft),
        static_cast<int32_t>(itemCount),
        static_cast<int32_t>(initialIndex)
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiReplaceTop(
    JNIEnv* env,
    jobject /* thiz */,
    jstring routeKey,
    jstring title,
    jstring leftSoft,
    jstring centerSoft,
    jstring rightSoft,
    jint itemCount,
    jint initialIndex
) {
    osCore().uiReplaceTop(
        fromJString(env, routeKey),
        fromJString(env, title),
        fromJString(env, leftSoft),
        fromJString(env, centerSoft),
        fromJString(env, rightSoft),
        static_cast<int32_t>(itemCount),
        static_cast<int32_t>(initialIndex)
    );
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiPopBack(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().uiPopBack() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiPopToStandby(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().uiPopToStandby();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiSetSelectedIndex(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint index
) {
    osCore().uiSetSelectedIndex(static_cast<int32_t>(index));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiSetItemCount(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint count
) {
    osCore().uiSetItemCount(static_cast<int32_t>(count));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiSetMainMenuGridMode(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean isGrid
) {
    osCore().uiSetMainMenuGridMode(isGrid == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiMoveSelection(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint delta,
    jint itemCount,
    jboolean wrap
) {
    return static_cast<jint>(osCore().uiMoveSelection(
        static_cast<int32_t>(delta),
        static_cast<int32_t>(itemCount),
        wrap == JNI_TRUE
    ));
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiMoveGrid3(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint currentIdx,
    jint size,
    jint keyCode
) {
    return static_cast<jint>(nokia::NokiaOsCore::uiMoveGrid3(
        static_cast<int32_t>(currentIdx),
        static_cast<int32_t>(size),
        static_cast<int32_t>(keyCode)
    ));
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiHandleKey(
    JNIEnv* env,
    jobject /* thiz */,
    jint keyCode,
    jint itemCount
) {
    const auto res = osCore().uiHandleKey(
        static_cast<int32_t>(keyCode),
        static_cast<int32_t>(itemCount)
    );
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(3, strCls, nullptr);
    if (arr != nullptr) {
        jstring s0 = toJString(env, std::to_string(static_cast<int32_t>(res.type)));
        jstring s1 = toJString(env, std::to_string(res.selectedIndex));
        jstring s2 = toJString(env, res.targetRoute);
        env->SetObjectArrayElement(arr, 0, s0);
        env->SetObjectArrayElement(arr, 1, s1);
        env->SetObjectArrayElement(arr, 2, s2);
        env->DeleteLocalRef(s0);
        env->DeleteLocalRef(s1);
        env->DeleteLocalRef(s2);
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCurrentRoute(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().uiCurrentRoute());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCurrentTitle(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().uiCurrentTitle());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCurrentSelectedIndex(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().uiCurrentSelectedIndex());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCurrentItemCount(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().uiCurrentItemCount());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiBackstackDepth(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().uiBackstackDepth());
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCurrentSoftkeys(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto sk = osCore().uiCurrentSoftkeys();
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(3, strCls, nullptr);
    if (arr != nullptr) {
        jstring s0 = toJString(env, sk.left);
        jstring s1 = toJString(env, sk.center);
        jstring s2 = toJString(env, sk.right);
        env->SetObjectArrayElement(arr, 0, s0);
        env->SetObjectArrayElement(arr, 1, s1);
        env->SetObjectArrayElement(arr, 2, s2);
        env->DeleteLocalRef(s0);
        env->DeleteLocalRef(s1);
        env->DeleteLocalRef(s2);
    }
    return arr;
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiBackstackRoutes(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto routes = osCore().uiBackstackRoutes();
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(static_cast<jsize>(routes.size()), strCls, nullptr);
    if (arr != nullptr) {
        for (size_t i = 0; i < routes.size(); ++i) {
            jstring s = toJString(env, routes[i]);
            env->SetObjectArrayElement(arr, static_cast<jsize>(i), s);
            env->DeleteLocalRef(s);
        }
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiMainMenuRouteForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiMainMenuRouteForIndex(static_cast<int32_t>(index)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiSettingsHomeRouteForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiSettingsHomeRouteForIndex(static_cast<int32_t>(index)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiStatusSummary(
    JNIEnv* env,
    jobject /* thiz */
) {
    return toJString(env, osCore().uiStatusSummary());
}

// ==================== Phase 2: Overlays, Messages, Call Register, Profiles ====================

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiOpenContextMenu(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint itemCount,
    jint initialIndex
) {
    osCore().uiOpenContextMenu(static_cast<int32_t>(itemCount), static_cast<int32_t>(initialIndex));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCloseContextMenu(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().uiCloseContextMenu();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiOpenDialog(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean isConfirm,
    jboolean confirmOnRight,
    jstring title
) {
    osCore().uiOpenDialog(isConfirm == JNI_TRUE, confirmOnRight == JNI_TRUE, fromJString(env, title));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCloseDialog(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().uiCloseDialog();
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiActiveOverlay(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().uiActiveOverlay());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiContextMenuIndex(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().uiContextMenuIndex());
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiContextMenuCount(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(osCore().uiContextMenuCount());
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiHandleOverlayKey(
    JNIEnv* env,
    jobject /* thiz */,
    jint keyCode
) {
    const auto res = osCore().uiHandleOverlayKey(static_cast<int32_t>(keyCode));
    jclass strCls = env->FindClass("java/lang/String");
    if (strCls == nullptr) return nullptr;
    jobjectArray arr = env->NewObjectArray(3, strCls, nullptr);
    if (arr != nullptr) {
        jstring s0 = toJString(env, std::to_string(static_cast<int32_t>(res.type)));
        jstring s1 = toJString(env, std::to_string(res.selectedIndex));
        jstring s2 = toJString(env, res.targetRoute);
        env->SetObjectArrayElement(arr, 0, s0);
        env->SetObjectArrayElement(arr, 1, s1);
        env->SetObjectArrayElement(arr, 2, s2);
        env->DeleteLocalRef(s0);
        env->DeleteLocalRef(s1);
        env->DeleteLocalRef(s2);
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiMessagingHomeRouteForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiMessagingHomeRouteForIndex(static_cast<int32_t>(index)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiCallRegisterHomeRouteForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiCallRegisterHomeRouteForIndex(static_cast<int32_t>(index)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiProfileIdForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiProfileIdForIndex(static_cast<int32_t>(index)));
}

// ==================== Phase 3: Media, Organiser, Browser & Shortcuts Hubs ====================

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiMediaHomeRouteForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiMediaHomeRouteForIndex(static_cast<int32_t>(index)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiOrganiserHomeRouteForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiOrganiserHomeRouteForIndex(static_cast<int32_t>(index)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiWebHomeRouteForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiWebHomeRouteForIndex(static_cast<int32_t>(index)));
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiShortcutIdForIndex(
    JNIEnv* env,
    jobject /* thiz */,
    jint index
) {
    return toJString(env, nokia::NokiaOsCore::uiShortcutIdForIndex(static_cast<int32_t>(index)));
}

// ==================== Pure C++20 Pixel Framebuffer UI Renderer ====================

static std::vector<std::string> fromJStringArray(JNIEnv* env, jobjectArray arr) {
    std::vector<std::string> out;
    if (env == nullptr || arr == nullptr) return out;
    const jsize len = env->GetArrayLength(arr);
    if (len <= 0) return out;
    out.reserve(static_cast<size_t>(len));
    for (jsize i = 0; i < len; ++i) {
        auto item = static_cast<jstring>(env->GetObjectArrayElement(arr, i));
        out.push_back(fromJString(env, item));
        if (item != nullptr) {
            env->DeleteLocalRef(item);
        }
    }
    return out;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeUiRenderFramebuffer(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap,
    jint accentArgb,
    jint headerArgb,
    jint screenBgArgb,
    jint textPrimaryArgb,
    jint textSecondaryArgb,
    jstring clockText,
    jstring dateText,
    jstring operatorName,
    jstring profileLabel,
    jint signalBars,
    jint batteryPercent,
    jboolean charging,
    jboolean silent,
    jboolean torchOn,
    jint unreadCount,
    jint mode,
    jstring headerTitle,
    jstring headerBadge,
    jstring softLeft,
    jstring softCenter,
    jstring softRight,
    jint selectedIndex,
    jint activeRowIndex,
    jboolean showRadioDots,
    jboolean showMainMenuIcons,
    jobjectArray rowLabels,
    jobjectArray rowValues,
    jobjectArray contextLabels,
    jstring bodyText,
    jstring dialogMessage,
    jstring heroValue,
    jstring heroSub,
    jstring heroStatus,
    jboolean heroDarkSurface,
    jintArray extraInts,
    jobject j2meBitmap,
    jintArray rowIcons,
    jintArray rowBarPercents,
    jobject wallpaperBitmap,
    jobjectArray rowSubtitles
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

    nokia::NokiaFbRenderState state;
    state.accentArgb = static_cast<uint32_t>(accentArgb);
    state.headerArgb = static_cast<uint32_t>(headerArgb);
    state.screenBgArgb = static_cast<uint32_t>(screenBgArgb);
    state.textPrimaryArgb = static_cast<uint32_t>(textPrimaryArgb);
    state.textSecondaryArgb = static_cast<uint32_t>(textSecondaryArgb);
    state.clockText = fromJString(env, clockText);
    state.dateText = fromJString(env, dateText);
    state.operatorName = fromJString(env, operatorName);
    state.profileLabel = fromJString(env, profileLabel);
    state.signalBars = static_cast<int32_t>(signalBars);
    state.batteryPercent = static_cast<int32_t>(batteryPercent);
    state.charging = (charging == JNI_TRUE);
    state.silent = (silent == JNI_TRUE);
    state.torchOn = (torchOn == JNI_TRUE);
    state.unreadCount = static_cast<int32_t>(unreadCount);
    state.mode = static_cast<int32_t>(mode);
    state.headerTitle = fromJString(env, headerTitle);
    state.headerBadge = fromJString(env, headerBadge);
    state.softLeft = fromJString(env, softLeft);
    state.softCenter = fromJString(env, softCenter);
    state.softRight = fromJString(env, softRight);
    state.selectedIndex = static_cast<int32_t>(selectedIndex);
    state.activeRowIndex = static_cast<int32_t>(activeRowIndex);
    state.showRadioDots = (showRadioDots == JNI_TRUE);
    state.showMainMenuIcons = (showMainMenuIcons == JNI_TRUE);
    state.rowLabels = fromJStringArray(env, rowLabels);
    state.rowValues = fromJStringArray(env, rowValues);
    state.rowSubtitles = fromJStringArray(env, rowSubtitles);
    if (rowIcons != nullptr) {
        const jsize len = env->GetArrayLength(rowIcons);
        if (len > 0) {
            state.rowIcons.resize(static_cast<size_t>(len));
            env->GetIntArrayRegion(rowIcons, 0, len, reinterpret_cast<jint*>(state.rowIcons.data()));
        }
    }
    if (rowBarPercents != nullptr) {
        const jsize len = env->GetArrayLength(rowBarPercents);
        if (len > 0) {
            state.rowBarPercents.resize(static_cast<size_t>(len));
            env->GetIntArrayRegion(rowBarPercents, 0, len, reinterpret_cast<jint*>(state.rowBarPercents.data()));
        }
    }
    state.contextLabels = fromJStringArray(env, contextLabels);
    state.bodyText = fromJString(env, bodyText);
    state.dialogMessage = fromJString(env, dialogMessage);
    state.heroValue = fromJString(env, heroValue);
    state.heroSub = fromJString(env, heroSub);
    state.heroStatus = fromJString(env, heroStatus);
    state.heroDarkSurface = (heroDarkSurface == JNI_TRUE);
    if (extraInts != nullptr) {
        const jsize len = env->GetArrayLength(extraInts);
        if (len > 0) {
            jint buf[12]{-1, 0, 2026, 0, 1, 0, 0, 0, 0, 128, 160, 0};
            const jsize copyLen = len < 12 ? len : 12;
            env->GetIntArrayRegion(extraInts, 0, copyLen, buf);
            state.heroProgress = static_cast<int32_t>(buf[0]);
            state.heroBars = static_cast<int32_t>(buf[1]);
            state.calYear = static_cast<int32_t>(buf[2]);
            state.calMonth = static_cast<int32_t>(buf[3]);
            state.calSelectedDay = static_cast<int32_t>(buf[4]);
            state.calTodayDay = static_cast<int32_t>(buf[5]);
            state.calEventMask = static_cast<uint32_t>(buf[6]);
            state.showChevrons = ((buf[7] & 1) != 0);
            state.stackedForm = ((buf[7] & 2) != 0);
            state.j2meScaleMode = static_cast<int32_t>(buf[8]);
            state.j2meTargetW = static_cast<int32_t>(buf[9]);
            state.j2meTargetH = static_cast<int32_t>(buf[10]);
            state.j2meTick = static_cast<int32_t>(buf[11]);
        }
    }

    bool j2meLocked = false;
    if (j2meBitmap != nullptr) {
        AndroidBitmapInfo jInfo{};
        void* jPixels = nullptr;
        if (AndroidBitmap_getInfo(env, j2meBitmap, &jInfo) == ANDROID_BITMAP_RESULT_SUCCESS &&
            jInfo.format == ANDROID_BITMAP_FORMAT_RGBA_8888 &&
            jInfo.width > 0 &&
            jInfo.height > 0 &&
            AndroidBitmap_lockPixels(env, j2meBitmap, &jPixels) == ANDROID_BITMAP_RESULT_SUCCESS &&
            jPixels != nullptr) {
            j2meLocked = true;
            state.j2mePixels = static_cast<const uint32_t*>(jPixels);
            state.j2meStridePx = static_cast<int32_t>(jInfo.stride / 4U);
            state.j2meWidth = static_cast<int32_t>(jInfo.width);
            state.j2meHeight = static_cast<int32_t>(jInfo.height);
        }
    }

    bool wpLocked = false;
    if (wallpaperBitmap != nullptr) {
        AndroidBitmapInfo wInfo{};
        void* wPixels = nullptr;
        if (AndroidBitmap_getInfo(env, wallpaperBitmap, &wInfo) == ANDROID_BITMAP_RESULT_SUCCESS &&
            wInfo.format == ANDROID_BITMAP_FORMAT_RGBA_8888 &&
            wInfo.width > 0 &&
            wInfo.height > 0 &&
            AndroidBitmap_lockPixels(env, wallpaperBitmap, &wPixels) == ANDROID_BITMAP_RESULT_SUCCESS &&
            wPixels != nullptr) {
            wpLocked = true;
            state.wallpaperPixels = static_cast<const uint32_t*>(wPixels);
            state.wallpaperStridePx = static_cast<int32_t>(wInfo.stride / 4U);
            state.wallpaperWidth = static_cast<int32_t>(wInfo.width);
            state.wallpaperHeight = static_cast<int32_t>(wInfo.height);
        }
    }

    const int32_t stridePx = static_cast<int32_t>(info.stride / 4U);
    state.isRtl = nokia::NokiaOsCore::settingsIsRtlLanguage(osCore().settingsState().languageCode);
    const bool ok = osCore().uiRenderFramebuffer(
        static_cast<uint32_t*>(pixels),
        stridePx,
        static_cast<int32_t>(info.width),
        static_cast<int32_t>(info.height),
        state
    );
    if (wpLocked) {
        AndroidBitmap_unlockPixels(env, wallpaperBitmap);
    }
    if (j2meLocked) {
        AndroidBitmap_unlockPixels(env, j2meBitmap);
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeInitFonts(
    JNIEnv* env,
    jobject /* thiz */,
    jobject assetManagerObj
) {
    if (assetManagerObj == nullptr) {
        return static_cast<jint>(nokia::NokiaFontEngine::instance().loadedFontCount());
    }
    AAssetManager* mgr = AAssetManager_fromJava(env, assetManagerObj);
    if (mgr == nullptr) {
        return static_cast<jint>(nokia::NokiaFontEngine::instance().loadedFontCount());
    }

    auto& engine = nokia::NokiaFontEngine::instance();
    constexpr size_t kScriptCount = static_cast<size_t>(nokia::NokiaFontScript::COUNT);
    constexpr off64_t kMaxFontBytes = 8 * 1024 * 1024;
    for (size_t i = 0; i < kScriptCount; ++i) {
        const auto script = static_cast<nokia::NokiaFontScript>(i);
        if (engine.hasFont(script)) continue;
        const char* fileName = nokia::NokiaFontEngine::fontFileName(script);
        if (fileName == nullptr || fileName[0] == '\0') continue;

        const std::string assetPath = std::string("fonts/") + fileName;
        AAsset* asset = AAssetManager_open(mgr, assetPath.c_str(), AASSET_MODE_BUFFER);
        if (asset == nullptr) continue;

        const off64_t len = AAsset_getLength64(asset);
        if (len > 0 && len <= kMaxFontBytes) {
            std::vector<uint8_t> buf(static_cast<size_t>(len));
            size_t totalRead = 0;
            while (totalRead < buf.size()) {
                const int n = AAsset_read(asset, buf.data() + totalRead, buf.size() - totalRead);
                if (n <= 0) break;
                totalRead += static_cast<size_t>(n);
            }
            if (totalRead == buf.size()) {
                engine.loadFontFromMemory(script, buf.data(), buf.size());
            }
        }
        AAsset_close(asset);
    }
    LOGI("NokiaFontEngine loaded %zu/%zu Noto Sans script fonts", engine.loadedFontCount(), kScriptCount);
    return static_cast<jint>(engine.loadedFontCount());
}

// ==================== Pure C++20 Photo Editor JNI Bridge ====================

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorOpen(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong fileId
) {
    osCore().editorOpen(static_cast<int64_t>(fileId));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorClearSource(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().editorClearSource();
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSetSourceBitmap(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    if (bitmap == nullptr) {
        osCore().editorClearSource();
        return JNI_FALSE;
    }
    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return JNI_FALSE;
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width < 1 || info.height < 1) {
        return JNI_FALSE;
    }
    void* px = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &px) != ANDROID_BITMAP_RESULT_SUCCESS || px == nullptr) {
        return JNI_FALSE;
    }
    const int32_t stridePx = static_cast<int32_t>(info.stride / sizeof(uint32_t));
    osCore().editorSetSourcePixels(
        static_cast<const uint32_t*>(px),
        stridePx,
        static_cast<int32_t>(info.width),
        static_cast<int32_t>(info.height)
    );
    AndroidBitmap_unlockPixels(env, bitmap);
    return JNI_TRUE;
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorHandleKey(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint keyCode,
    jboolean isLongPress,
    jint repeatCount
) {
    const auto res = osCore().editorHandleKey(
        toKeyCode(keyCode),
        isLongPress == JNI_TRUE,
        static_cast<int32_t>(repeatCount)
    );
    return static_cast<jint>(res);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSetOverlayText(
    JNIEnv* env,
    jobject /* thiz */,
    jstring text
) {
    osCore().editorSetOverlayTextAndMove(fromJString(env, text));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorClearText(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().editorClearText();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorUndo(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().editorUndo();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorResetAll(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    osCore().editorResetAll();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorEnterMode(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint mode
) {
    const int32_t clamped = std::clamp(static_cast<int32_t>(mode), 0, 6);
    osCore().editorEnterMode(static_cast<nokia::PhotoEditorMode>(clamped));
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorHasChanges(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return osCore().editorHasChanges() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jintArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorGetSnapshotInts(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto st = osCore().editorStateCopy();
    jint vals[13] = {
        static_cast<jint>(st.activeMode),
        static_cast<jint>(st.activeToolIndex),
        static_cast<jint>(st.rotationDeg),
        st.flipH ? 1 : 0,
        st.flipV ? 1 : 0,
        static_cast<jint>(st.filter),
        static_cast<jint>(st.brightness),
        static_cast<jint>(st.textColor),
        static_cast<jint>(st.textStyle),
        static_cast<jint>(st.styleRowFocus),
        static_cast<jint>(st.undoStack.size()),
        st.hasChanges() ? 1 : 0,
        st.overlayText.empty() ? 0 : 1
    };
    jintArray arr = env->NewIntArray(13);
    if (arr != nullptr) {
        env->SetIntArrayRegion(arr, 0, 13, vals);
    }
    return arr;
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorGetOverlayText(
    JNIEnv* env,
    jobject /* thiz */
) {
    const auto st = osCore().editorStateCopy();
    return toJString(env, st.overlayText);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorRenderExportInto(
    JNIEnv* env,
    jobject /* thiz */,
    jobject highResSrcBitmap,
    jobject outBitmap
) {
    if (outBitmap == nullptr) return JNI_FALSE;

    AndroidBitmapInfo outInfo{};
    if (AndroidBitmap_getInfo(env, outBitmap, &outInfo) != ANDROID_BITMAP_RESULT_SUCCESS ||
        outInfo.format != ANDROID_BITMAP_FORMAT_RGBA_8888 ||
        outInfo.width < 1 || outInfo.height < 1) {
        return JNI_FALSE;
    }

    const uint32_t* srcPx = nullptr;
    int32_t srcStride = 0;
    int32_t srcW = 0;
    int32_t srcH = 0;
    bool srcLocked = false;
    void* rawSrc = nullptr;
    if (highResSrcBitmap != nullptr) {
        AndroidBitmapInfo srcInfo{};
        if (AndroidBitmap_getInfo(env, highResSrcBitmap, &srcInfo) == ANDROID_BITMAP_RESULT_SUCCESS &&
            srcInfo.format == ANDROID_BITMAP_FORMAT_RGBA_8888 &&
            srcInfo.width >= 1 && srcInfo.height >= 1 &&
            AndroidBitmap_lockPixels(env, highResSrcBitmap, &rawSrc) == ANDROID_BITMAP_RESULT_SUCCESS &&
            rawSrc != nullptr) {
            srcPx = static_cast<const uint32_t*>(rawSrc);
            srcStride = static_cast<int32_t>(srcInfo.stride / sizeof(uint32_t));
            srcW = static_cast<int32_t>(srcInfo.width);
            srcH = static_cast<int32_t>(srcInfo.height);
            srcLocked = true;
        }
    }

    std::vector<uint32_t> rendered;
    int32_t renW = 0;
    int32_t renH = 0;
    const bool ok = osCore().editorRenderExportRgba(srcPx, srcStride, srcW, srcH, rendered, renW, renH);
    if (srcLocked) {
        AndroidBitmap_unlockPixels(env, highResSrcBitmap);
    }
    if (!ok || renW != static_cast<int32_t>(outInfo.width) || renH != static_cast<int32_t>(outInfo.height)) {
        return JNI_FALSE;
    }

    void* rawOut = nullptr;
    if (AndroidBitmap_lockPixels(env, outBitmap, &rawOut) != ANDROID_BITMAP_RESULT_SUCCESS || rawOut == nullptr) {
        return JNI_FALSE;
    }
    auto* dst = static_cast<uint32_t*>(rawOut);
    const int32_t dstStride = static_cast<int32_t>(outInfo.stride / sizeof(uint32_t));
    for (int32_t y = 0; y < renH; ++y) {
        std::memcpy(
            dst + static_cast<size_t>(y) * static_cast<size_t>(dstStride),
            rendered.data() + static_cast<size_t>(y) * static_cast<size_t>(renW),
            static_cast<size_t>(renW) * sizeof(uint32_t)
        );
    }
    AndroidBitmap_unlockPixels(env, outBitmap);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorLoadFile(
    JNIEnv* env,
    jobject /* thiz */,
    jstring path,
    jint maxDim,
    jlong expectedFileId
) {
    const std::string p = fromJString(env, path);
    if (p.empty()) return JNI_FALSE;
    return osCore().editorLoadFile(
        p,
        static_cast<int32_t>(maxDim),
        nullptr,
        static_cast<int64_t>(expectedFileId)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSaveEditedJpeg(
    JNIEnv* env,
    jobject /* thiz */,
    jstring srcPath,
    jstring dstPath,
    jint maxDim,
    jint quality
) {
    const std::string src = fromJString(env, srcPath);
    const std::string dst = fromJString(env, dstPath);
    if (dst.empty()) return JNI_FALSE;
    return osCore().editorSaveEditedJpeg(
        src,
        dst,
        static_cast<int32_t>(maxDim),
        static_cast<int32_t>(quality)
    ) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSelectTool(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint toolIdx
) {
    osCore().editorSelectTool(static_cast<int32_t>(toolIdx));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSetTextStyle(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint styleIdx
) {
    const int32_t clamped = std::clamp(static_cast<int32_t>(styleIdx), 0, 2);
    osCore().editorSetTextStyle(static_cast<nokia::PhotoEditorTextStyle>(clamped));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSetTextColor(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint colorIdx
) {
    const int32_t clamped = std::clamp(static_cast<int32_t>(colorIdx), 0, 5);
    osCore().editorSetTextColor(static_cast<nokia::PhotoEditorTextColor>(clamped));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSetBrightness(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint value
) {
    osCore().editorSetBrightness(static_cast<int32_t>(value));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeEditorSetFilter(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint filterIdx
) {
    const int32_t clamped = std::clamp(static_cast<int32_t>(filterIdx), 0, 5);
    osCore().editorSetFilter(static_cast<nokia::PhotoEditorFilter>(clamped));
}

// ==================== Android Host HAL Telemetry & Control ====================

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalSetDataDir(
    JNIEnv* env,
    jobject /* thiz */,
    jstring path
) {
    const std::string dir = fromJString(env, path);
    if (!dir.empty()) {
        nokia_android_hal_set_data_dir(dir.c_str());
    }
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalSetPowerState(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint batteryPercent,
    jboolean charging
) {
    const int32_t pct = std::clamp(static_cast<int32_t>(batteryPercent), 0, 100);
    nokia_android_hal_set_power_state(static_cast<uint8_t>(pct), charging == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalSetUsbState(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean connected,
    jboolean dataCable,
    jint usbMode
) {
    NokiaUsbMode mode = NOKIA_USB_MODE_NONE;
    switch (usbMode) {
        case 1: mode = NOKIA_USB_MODE_CHARGE_ONLY; break;
        case 2: mode = NOKIA_USB_MODE_MASS_STORAGE; break;
        case 3: mode = NOKIA_USB_MODE_PTP; break;
        default: break;
    }
    nokia_android_hal_set_usb_state(connected == JNI_TRUE, dataCable == JNI_TRUE, mode);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalSetHeadsetPlugged(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean plugged
) {
    nokia_android_hal_set_headset_plugged(plugged == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalUpdateSimInfo(
    JNIEnv* env,
    jobject /* thiz */,
    jint slot,
    jint status,
    jstring carrier,
    jint signalBars,
    jint simCount
) {
    NokiaHalSimStatus st = NOKIA_HAL_SIM_ABSENT;
    switch (status) {
        case 1: st = NOKIA_HAL_SIM_READY; break;
        case 2: st = NOKIA_HAL_SIM_PIN_LOCKED; break;
        case 3: st = NOKIA_HAL_SIM_PUK_LOCKED; break;
        default: break;
    }
    const std::string c = fromJString(env, carrier);
    nokia_android_hal_update_sim_info(
        static_cast<int32_t>(slot),
        st,
        c.c_str(),
        static_cast<int32_t>(signalBars),
        static_cast<int32_t>(simCount)
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalUpdateMediaTelemetry(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint state,
    jlong posMs,
    jlong durMs
) {
    NokiaMediaState ms = NOKIA_MEDIA_IDLE;
    switch (state) {
        case 1: ms = NOKIA_MEDIA_PLAYING; break;
        case 2: ms = NOKIA_MEDIA_PAUSED; break;
        case 3: ms = NOKIA_MEDIA_STOPPED; break;
        case 4: ms = NOKIA_MEDIA_ERROR; break;
        default: break;
    }
    nokia_android_hal_update_media_telemetry(
        ms,
        posMs > 0 ? static_cast<uint64_t>(posMs) : 0ULL,
        durMs > 0 ? static_cast<uint64_t>(durMs) : 0ULL
    );
}

} // extern "C"
