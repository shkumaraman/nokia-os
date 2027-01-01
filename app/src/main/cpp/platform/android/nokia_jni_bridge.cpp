#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>

#include <algorithm>
#include <cstdint>
#include <string>
#include <vector>

#include "../../core/NokiaFontEngine.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../../hal/android/nokia_hal_android.h"
#include "nokia_jni_utf.hpp"

#define LOG_TAG "NokiaOSNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {
nokia::NokiaOsCore& osCore() {
    static nokia::NokiaOsCore instance;
    return instance;
}
}

namespace nokia::jni {
nokia::NokiaOsCore& sharedOsCore() {
    return osCore();
}
}

extern "C" {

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

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalSetDataDir(
    JNIEnv* env,
    jobject /* thiz */,
    jstring path
) {
    const std::string dir = nokia::jni::fromJString(env, path);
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
    const std::string c = nokia::jni::fromJString(env, carrier);
    nokia_android_hal_update_sim_info(
        static_cast<int32_t>(slot),
        st,
        c.c_str(),
        static_cast<int32_t>(signalBars),
        static_cast<int32_t>(simCount)
    );
}

}
