#include <jni.h>
#include <android/bitmap.h>
#include <android/log.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "../../core/NokiaOsCore.hpp"
#include "../../hal/android/nokia_hal_android.h"
#include "nokia_jni_utf.hpp"

#define LOG_TAG "NokiaHostJni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace nokia::jni {
nokia::NokiaOsCore& sharedOsCore();
} // namespace nokia::jni

namespace {

NokiaKeyCode toKeyCode(jint code) {
    if (code >= NOKIA_KEY_NONE && code <= NOKIA_KEY_HASH) {
        return static_cast<NokiaKeyCode>(code);
    }
    return NOKIA_KEY_NONE;
}

struct HostMethodIds {
    jmethodID onHostSetSurfaceMode = nullptr;
    jmethodID onHostRequestAction = nullptr;
    jmethodID onSetBrightness = nullptr;
    jmethodID onBeep = nullptr;
    jmethodID onAudioVolume = nullptr;
    jmethodID onAudioStop = nullptr;
    jmethodID onAudioRecStart = nullptr;
    jmethodID onAudioRecPause = nullptr;
    jmethodID onAudioRecStop = nullptr;
    jmethodID onAudioRecAmplitude = nullptr;
    jmethodID onAudioSetEqPreset = nullptr;
    jmethodID onVibrate = nullptr;
    jmethodID onSetTorch = nullptr;
    jmethodID onShutdown = nullptr;
    jmethodID onUsbSetMode = nullptr;
    jmethodID onMediaOpen = nullptr;
    jmethodID onMediaPlay = nullptr;
    jmethodID onMediaPause = nullptr;
    jmethodID onMediaStop = nullptr;
    jmethodID onMediaSeek = nullptr;
    jmethodID onMediaSetVolume = nullptr;
    jmethodID onMediaSetMuted = nullptr;
    jmethodID onCamAvailable = nullptr;
    jmethodID onCamOpen = nullptr;
    jmethodID onCamClose = nullptr;
    jmethodID onCamCapturePhoto = nullptr;
    jmethodID onCamStartRec = nullptr;
    jmethodID onCamStopRec = nullptr;
    jmethodID onCamPauseRec = nullptr;
    jmethodID onCamZoom = nullptr;
    jmethodID onCamSwitchLens = nullptr;
    jmethodID onCamFilter = nullptr;
    jmethodID onCamWb = nullptr;
    jmethodID onCamNight = nullptr;
    jmethodID onCamFlash = nullptr;
    jmethodID onRadioPlayStream = nullptr;
    jmethodID onRadioStopStream = nullptr;
    jmethodID onRadioFetchDirectory = nullptr;
    jmethodID onBtAvailable = nullptr;
    jmethodID onBtSetEnabled = nullptr;
    jmethodID onBtSetDiscoverable = nullptr;
    jmethodID onBtSetName = nullptr;
    jmethodID onBtStartScan = nullptr;
    jmethodID onBtStopScan = nullptr;
    jmethodID onBtPair = nullptr;
    jmethodID onBtUnpair = nullptr;
    jmethodID onBtConnect = nullptr;
    jmethodID onBtDisconnect = nullptr;
    jmethodID onBtSendFile = nullptr;
    jmethodID onWifiAvailable = nullptr;
    jmethodID onWifiSetEnabled = nullptr;
    jmethodID onWifiStartScan = nullptr;
    jmethodID onWifiConnect = nullptr;
    jmethodID onWifiDisconnect = nullptr;
    jmethodID onWifiForget = nullptr;
    jmethodID onHotspotAvailable = nullptr;
    jmethodID onHotspotSetEnabled = nullptr;
    jmethodID onTelGetImei = nullptr;
    jmethodID onTelPlaceCall = nullptr;
    jmethodID onTelEndCall = nullptr;
    jmethodID onTelSendDtmf = nullptr;
    jmethodID onTelSendSms = nullptr;
    jmethodID onTelSendUssd = nullptr;
    jmethodID onTelSendMms = nullptr;
    jmethodID onTelSetCallDivert = nullptr;
    jmethodID onTelSetCallBarring = nullptr;
    jmethodID onMailSendSmtp = nullptr;
    jmethodID onMailSyncImap = nullptr;
    jmethodID onLocAvailable = nullptr;
    jmethodID onLocGetFix = nullptr;
    jmethodID onClipboardWrite = nullptr;
    jmethodID onClipboardRead = nullptr;
    jmethodID onClipboardHasText = nullptr;
    jmethodID onClipboardClear = nullptr;
    jmethodID onShareText = nullptr;
    jmethodID onShareUrl = nullptr;
    jmethodID onA11yAnnounce = nullptr;
    jmethodID onA11ySpeak = nullptr;
    jmethodID onA11yStopSpeaking = nullptr;
};

std::mutex gHostMu;
JavaVM* gJvm = nullptr;
jobject gAdapterGlobal = nullptr;
HostMethodIds gMids{};

jmethodID findOptMethod(JNIEnv* env, jclass cls, const char* name, const char* sig) {
    if (!env || !cls) return nullptr;
    jmethodID mid = env->GetMethodID(cls, name, sig);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        return nullptr;
    }
    return mid;
}

class HostCallScope {
public:
    HostCallScope() {
        JavaVM* vm = nullptr;
        {
            std::lock_guard<std::mutex> lk(gHostMu);
            vm = gJvm;
        }
        if (!vm) return;
        const jint st = vm->GetEnv(reinterpret_cast<void**>(&env_), JNI_VERSION_1_6);
        if (st == JNI_EDETACHED) {
            if (vm->AttachCurrentThread(&env_, nullptr) != JNI_OK) {
                env_ = nullptr;
                return;
            }
            attached_ = true;
            vm_ = vm;
        } else if (st != JNI_OK) {
            env_ = nullptr;
            return;
        }
        std::lock_guard<std::mutex> lk(gHostMu);
        if (gAdapterGlobal != nullptr) {
            adapter_ = env_->NewLocalRef(gAdapterGlobal);
            mids_ = gMids;
        }
    }

    ~HostCallScope() {
        if (env_) {
            if (env_->ExceptionCheck()) {
                env_->ExceptionClear();
            }
            if (adapter_) {
                env_->DeleteLocalRef(adapter_);
            }
        }
        if (attached_ && vm_) {
            vm_->DetachCurrentThread();
        }
    }

    HostCallScope(const HostCallScope&) = delete;
    HostCallScope& operator=(const HostCallScope&) = delete;

    [[nodiscard]] bool valid() const noexcept { return env_ != nullptr && adapter_ != nullptr; }
    [[nodiscard]] JNIEnv* env() const noexcept { return env_; }
    [[nodiscard]] jobject adapter() const noexcept { return adapter_; }
    [[nodiscard]] const HostMethodIds& mids() const noexcept { return mids_; }

    jstring makeStr(const char* utf8) const {
        return nokia::jni::toJString(env_, utf8 ? std::string_view(utf8) : std::string_view());
    }

    void clearEx() const {
        if (env_ && env_->ExceptionCheck()) {
            env_->ExceptionClear();
        }
    }

private:
    JavaVM* vm_ = nullptr;
    JNIEnv* env_ = nullptr;
    jobject adapter_ = nullptr;
    HostMethodIds mids_{};
    bool attached_ = false;
};

void cbHostSetSurfaceMode(void*, NokiaHostSurfaceMode mode, const char* arg, bool frontLens, bool landscape) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onHostSetSurfaceMode) return;
    jstring jArg = sc.makeStr(arg);
    sc.env()->CallVoidMethod(
        sc.adapter(),
        sc.mids().onHostSetSurfaceMode,
        static_cast<jint>(mode),
        jArg,
        frontLens ? JNI_TRUE : JNI_FALSE,
        landscape ? JNI_TRUE : JNI_FALSE
    );
    sc.clearEx();
    if (jArg) sc.env()->DeleteLocalRef(jArg);
}

bool cbHostRequestAction(void*, NokiaHostAction action, const char* arg1, const char* arg2) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onHostRequestAction) return false;
    jstring jA1 = sc.makeStr(arg1);
    jstring jA2 = sc.makeStr(arg2);
    const jboolean ok = sc.env()->CallBooleanMethod(
        sc.adapter(),
        sc.mids().onHostRequestAction,
        static_cast<jint>(action),
        jA1,
        jA2
    );
    sc.clearEx();
    if (jA1) sc.env()->DeleteLocalRef(jA1);
    if (jA2) sc.env()->DeleteLocalRef(jA2);
    return ok == JNI_TRUE;
}

void cbSetBrightness(void*, uint8_t pct) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onSetBrightness) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onSetBrightness, static_cast<jint>(pct));
    sc.clearEx();
}

void cbBeep(void*, uint32_t freqHz, uint32_t durationMs) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBeep) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onBeep, static_cast<jint>(freqHz), static_cast<jint>(durationMs));
    sc.clearEx();
}

void cbAudioVolume(void*, uint8_t pct) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onAudioVolume) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onAudioVolume, static_cast<jint>(pct));
    sc.clearEx();
}

void cbAudioStop(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onAudioStop) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onAudioStop);
    sc.clearEx();
}

bool cbAudioRecStart(void*, const char* outPath) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onAudioRecStart) return false;
    jstring jPath = sc.makeStr(outPath);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onAudioRecStart, jPath);
    sc.clearEx();
    if (jPath) sc.env()->DeleteLocalRef(jPath);
    return ok == JNI_TRUE;
}

bool cbAudioRecPause(void*, bool paused) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onAudioRecPause) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onAudioRecPause, paused ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbAudioRecStop(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onAudioRecStop) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onAudioRecStop);
    sc.clearEx();
    return ok == JNI_TRUE;
}

int32_t cbAudioRecAmplitude(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onAudioRecAmplitude) return 0;
    const jint amp = sc.env()->CallIntMethod(sc.adapter(), sc.mids().onAudioRecAmplitude);
    sc.clearEx();
    return static_cast<int32_t>(amp);
}

bool cbAudioSetEqPreset(void*, int32_t presetIndex) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onAudioSetEqPreset) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onAudioSetEqPreset, static_cast<jint>(presetIndex));
    sc.clearEx();
    return ok == JNI_TRUE;
}

void cbVibrate(void*, uint32_t durationMs) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onVibrate) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onVibrate, static_cast<jint>(durationMs));
    sc.clearEx();
}

void cbSetTorch(void*, bool enabled) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onSetTorch) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onSetTorch, enabled ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
}

void cbShutdown(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onShutdown) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onShutdown);
    sc.clearEx();
}

bool cbUsbSetMode(void*, NokiaUsbMode mode) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onUsbSetMode) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onUsbSetMode, static_cast<jint>(mode));
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbMediaOpen(void*, const char* path, NokiaMediaKind kind) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMediaOpen) return false;
    jstring jPath = sc.makeStr(path);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onMediaOpen, jPath, static_cast<jint>(kind));
    sc.clearEx();
    if (jPath) sc.env()->DeleteLocalRef(jPath);
    return ok == JNI_TRUE;
}

bool cbMediaPlay(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMediaPlay) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onMediaPlay);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbMediaPause(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMediaPause) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onMediaPause);
    sc.clearEx();
    return ok == JNI_TRUE;
}

void cbMediaStop(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMediaStop) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onMediaStop);
    sc.clearEx();
}

bool cbMediaSeek(void*, uint64_t posMs) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMediaSeek) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onMediaSeek, static_cast<jlong>(posMs));
    sc.clearEx();
    return ok == JNI_TRUE;
}

void cbMediaSetVolume(void*, uint8_t pct) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMediaSetVolume) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onMediaSetVolume, static_cast<jint>(pct));
    sc.clearEx();
}

void cbMediaSetMuted(void*, bool muted) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMediaSetMuted) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onMediaSetMuted, muted ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
}

bool cbCamAvailable(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamAvailable) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onCamAvailable);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbCamOpen(void*, bool frontLens) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamOpen) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onCamOpen, frontLens ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    return ok == JNI_TRUE;
}

void cbCamClose(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamClose) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onCamClose);
    sc.clearEx();
}

bool cbCamCapturePhoto(void*, const char* outPath) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamCapturePhoto) return false;
    jstring jPath = sc.makeStr(outPath);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onCamCapturePhoto, jPath);
    sc.clearEx();
    if (jPath) sc.env()->DeleteLocalRef(jPath);
    return ok == JNI_TRUE;
}

bool cbCamStartRec(void*, const char* outPath) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamStartRec) return false;
    jstring jPath = sc.makeStr(outPath);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onCamStartRec, jPath);
    sc.clearEx();
    if (jPath) sc.env()->DeleteLocalRef(jPath);
    return ok == JNI_TRUE;
}

bool cbCamStopRec(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamStopRec) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onCamStopRec);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbCamPauseRec(void*, bool paused) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamPauseRec) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onCamPauseRec, paused ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    return ok == JNI_TRUE;
}

void cbCamZoom(void*, float zoom) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamZoom) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onCamZoom, static_cast<jfloat>(zoom));
    sc.clearEx();
}

bool cbCamSwitchLens(void*, bool frontLens) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamSwitchLens) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onCamSwitchLens, frontLens ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    return ok == JNI_TRUE;
}

void cbCamFilter(void*, NokiaCameraFilter f) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamFilter) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onCamFilter, static_cast<jint>(f));
    sc.clearEx();
}

void cbCamWb(void*, NokiaCameraWhiteBalance wb) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamWb) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onCamWb, static_cast<jint>(wb));
    sc.clearEx();
}

void cbCamNight(void*, bool enabled) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamNight) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onCamNight, enabled ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
}

void cbCamFlash(void*, bool enabled) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onCamFlash) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onCamFlash, enabled ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
}

bool cbRadioPlayStream(void*, const char* url) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onRadioPlayStream) return false;
    jstring jUrl = sc.makeStr(url);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onRadioPlayStream, jUrl);
    sc.clearEx();
    if (jUrl) sc.env()->DeleteLocalRef(jUrl);
    return ok == JNI_TRUE;
}

void cbRadioStopStream(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onRadioStopStream) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onRadioStopStream);
    sc.clearEx();
}

bool cbRadioFetchDirectory(void*, const char* country, const char* query, char* outJson, size_t maxLen) {
    if (outJson && maxLen > 0u) outJson[0] = '\0';
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onRadioFetchDirectory || !outJson || maxLen == 0u) return false;
    jstring jCountry = sc.makeStr(country);
    jstring jQuery = sc.makeStr(query);
    auto jResp = static_cast<jstring>(sc.env()->CallObjectMethod(sc.adapter(), sc.mids().onRadioFetchDirectory, jCountry, jQuery));
    sc.clearEx();
    if (jCountry) sc.env()->DeleteLocalRef(jCountry);
    if (jQuery) sc.env()->DeleteLocalRef(jQuery);
    if (!jResp) return false;
    const std::string s = nokia::jni::fromJString(sc.env(), jResp);
    sc.env()->DeleteLocalRef(jResp);
    if (s.empty()) return false;
    const size_t n = std::min(s.size(), maxLen - 1u);
    std::memcpy(outJson, s.data(), n);
    outJson[n] = '\0';
    return true;
}

bool cbBtAvailable(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtAvailable) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtAvailable);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbBtSetEnabled(void*, bool enabled) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtSetEnabled) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtSetEnabled, enabled ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbBtSetDiscoverable(void*, bool disc, uint32_t timeoutSec) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtSetDiscoverable) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtSetDiscoverable, disc ? JNI_TRUE : JNI_FALSE, static_cast<jint>(timeoutSec));
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbBtSetName(void*, const char* name) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtSetName) return true;
    jstring jName = sc.makeStr(name);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtSetName, jName);
    sc.clearEx();
    if (jName) sc.env()->DeleteLocalRef(jName);
    return ok == JNI_TRUE;
}

bool cbBtStartScan(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtStartScan) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtStartScan);
    sc.clearEx();
    return ok == JNI_TRUE;
}

void cbBtStopScan(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtStopScan) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onBtStopScan);
    sc.clearEx();
}

bool cbBtPair(void*, const char* addr) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtPair) return false;
    jstring jAddr = sc.makeStr(addr);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtPair, jAddr);
    sc.clearEx();
    if (jAddr) sc.env()->DeleteLocalRef(jAddr);
    return ok == JNI_TRUE;
}

bool cbBtUnpair(void*, const char* addr) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtUnpair) return false;
    jstring jAddr = sc.makeStr(addr);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtUnpair, jAddr);
    sc.clearEx();
    if (jAddr) sc.env()->DeleteLocalRef(jAddr);
    return ok == JNI_TRUE;
}

bool cbBtConnect(void*, const char* addr) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtConnect) return false;
    jstring jAddr = sc.makeStr(addr);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtConnect, jAddr);
    sc.clearEx();
    if (jAddr) sc.env()->DeleteLocalRef(jAddr);
    return ok == JNI_TRUE;
}

void cbBtDisconnect(void*, const char* addr) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtDisconnect) return;
    jstring jAddr = sc.makeStr(addr);
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onBtDisconnect, jAddr);
    sc.clearEx();
    if (jAddr) sc.env()->DeleteLocalRef(jAddr);
}

bool cbBtSendFile(void*, const char* addr, const char* filePath) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onBtSendFile) return false;
    jstring jAddr = sc.makeStr(addr);
    jstring jPath = sc.makeStr(filePath);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onBtSendFile, jAddr, jPath);
    sc.clearEx();
    if (jAddr) sc.env()->DeleteLocalRef(jAddr);
    if (jPath) sc.env()->DeleteLocalRef(jPath);
    return ok == JNI_TRUE;
}

bool cbWifiAvailable(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onWifiAvailable) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onWifiAvailable);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbWifiSetEnabled(void*, bool enabled) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onWifiSetEnabled) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onWifiSetEnabled, enabled ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbWifiStartScan(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onWifiStartScan) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onWifiStartScan);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbWifiConnect(void*, const char* ssid, const char* password, NokiaWifiSecurity sec) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onWifiConnect) return false;
    jstring jSsid = sc.makeStr(ssid);
    jstring jPass = sc.makeStr(password);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onWifiConnect, jSsid, jPass, static_cast<jint>(sec));
    sc.clearEx();
    if (jSsid) sc.env()->DeleteLocalRef(jSsid);
    if (jPass) sc.env()->DeleteLocalRef(jPass);
    return ok == JNI_TRUE;
}

void cbWifiDisconnect(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onWifiDisconnect) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onWifiDisconnect);
    sc.clearEx();
}

bool cbWifiForget(void*, const char* ssid) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onWifiForget) return false;
    jstring jSsid = sc.makeStr(ssid);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onWifiForget, jSsid);
    sc.clearEx();
    if (jSsid) sc.env()->DeleteLocalRef(jSsid);
    return ok == JNI_TRUE;
}

bool cbHotspotAvailable(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onHotspotAvailable) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onHotspotAvailable);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbHotspotSetEnabled(void*, bool enabled, const char* ssid, const char* password, const char* security) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onHotspotSetEnabled) return false;
    jstring jSsid = sc.makeStr(ssid);
    jstring jPass = sc.makeStr(password);
    jstring jSec = sc.makeStr(security);
    const jboolean ok = sc.env()->CallBooleanMethod(
        sc.adapter(),
        sc.mids().onHotspotSetEnabled,
        enabled ? JNI_TRUE : JNI_FALSE,
        jSsid,
        jPass,
        jSec
    );
    sc.clearEx();
    if (jSsid) sc.env()->DeleteLocalRef(jSsid);
    if (jPass) sc.env()->DeleteLocalRef(jPass);
    if (jSec) sc.env()->DeleteLocalRef(jSec);
    return ok == JNI_TRUE;
}

bool cbTelGetImei(void*, char* outImei, size_t maxLen) {
    if (!outImei || maxLen == 0u) return false;
    outImei[0] = '\0';
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelGetImei) return false;
    auto jImei = static_cast<jstring>(sc.env()->CallObjectMethod(sc.adapter(), sc.mids().onTelGetImei));
    sc.clearEx();
    if (!jImei) return false;
    const std::string raw = nokia::jni::fromJString(sc.env(), jImei);
    sc.env()->DeleteLocalRef(jImei);
    if (raw.size() < 14u || raw.size() > 17u || raw.size() >= maxLen) return false;
    for (char ch : raw) {
        if (ch < '0' || ch > '9') return false;
    }
    std::memcpy(outImei, raw.data(), raw.size());
    outImei[raw.size()] = '\0';
    return true;
}

bool cbTelPlaceCall(void*, int32_t simSlot, const char* number) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelPlaceCall) return true;
    jstring jNum = sc.makeStr(number);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onTelPlaceCall, static_cast<jint>(simSlot), jNum);
    sc.clearEx();
    if (jNum) sc.env()->DeleteLocalRef(jNum);
    return ok == JNI_TRUE;
}

void cbTelEndCall(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelEndCall) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onTelEndCall);
    sc.clearEx();
}

bool cbTelSendDtmf(void*, char digit) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelSendDtmf) return true;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onTelSendDtmf, static_cast<jchar>(digit));
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbTelSendSms(void*, int32_t simSlot, const char* number, const char* text) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelSendSms) return false;
    jstring jNum = sc.makeStr(number);
    jstring jTxt = sc.makeStr(text);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onTelSendSms, static_cast<jint>(simSlot), jNum, jTxt);
    sc.clearEx();
    if (jNum) sc.env()->DeleteLocalRef(jNum);
    if (jTxt) sc.env()->DeleteLocalRef(jTxt);
    return ok == JNI_TRUE;
}

bool cbTelSendUssd(void*, int32_t simSlot, const char* code, char* outResp, size_t maxLen) {
    if (outResp && maxLen > 0u) outResp[0] = '\0';
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelSendUssd) return false;
    jstring jCode = sc.makeStr(code);
    auto jResp = static_cast<jstring>(sc.env()->CallObjectMethod(sc.adapter(), sc.mids().onTelSendUssd, static_cast<jint>(simSlot), jCode));
    sc.clearEx();
    if (jCode) sc.env()->DeleteLocalRef(jCode);
    if (!jResp) return false;
    const std::string s = nokia::jni::fromJString(sc.env(), jResp);
    sc.env()->DeleteLocalRef(jResp);
    if (outResp && maxLen > 0u && !s.empty()) {
        const size_t n = std::min(s.size(), maxLen - 1u);
        std::memcpy(outResp, s.data(), n);
        outResp[n] = '\0';
    }
    return !s.empty();
}

bool cbTelSendMms(void*, int32_t simSlot, const char* number, const char* text, const char* attPath, const char* mime) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelSendMms) return false;
    jstring jNum = sc.makeStr(number);
    jstring jTxt = sc.makeStr(text);
    jstring jAtt = sc.makeStr(attPath);
    jstring jMime = sc.makeStr(mime);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onTelSendMms, static_cast<jint>(simSlot), jNum, jTxt, jAtt, jMime);
    sc.clearEx();
    if (jNum) sc.env()->DeleteLocalRef(jNum);
    if (jTxt) sc.env()->DeleteLocalRef(jTxt);
    if (jAtt) sc.env()->DeleteLocalRef(jAtt);
    if (jMime) sc.env()->DeleteLocalRef(jMime);
    return ok == JNI_TRUE;
}

bool cbTelSetCallDivert(void*, int32_t simSlot, int32_t mode, bool enabled, const char* target) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelSetCallDivert) return false;
    jstring jTgt = sc.makeStr(target);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onTelSetCallDivert, static_cast<jint>(simSlot), static_cast<jint>(mode), enabled ? JNI_TRUE : JNI_FALSE, jTgt);
    sc.clearEx();
    if (jTgt) sc.env()->DeleteLocalRef(jTgt);
    return ok == JNI_TRUE;
}

bool cbTelSetCallBarring(void*, int32_t simSlot, int32_t mode, bool enabled, const char* pin) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onTelSetCallBarring) return false;
    jstring jPin = sc.makeStr(pin);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onTelSetCallBarring, static_cast<jint>(simSlot), static_cast<jint>(mode), enabled ? JNI_TRUE : JNI_FALSE, jPin);
    sc.clearEx();
    if (jPin) sc.env()->DeleteLocalRef(jPin);
    return ok == JNI_TRUE;
}

bool cbMailSendSmtp(void*, const char* host, int32_t port, int32_t sec, const char* user, const char* pass, const char* from, const char* to, const char* rfc) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMailSendSmtp) return false;
    jstring jHost = sc.makeStr(host);
    jstring jUser = sc.makeStr(user);
    jstring jPass = sc.makeStr(pass);
    jstring jFrom = sc.makeStr(from);
    jstring jTo = sc.makeStr(to);
    jstring jRfc = sc.makeStr(rfc);
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onMailSendSmtp, jHost, static_cast<jint>(port), static_cast<jint>(sec), jUser, jPass, jFrom, jTo, jRfc);
    sc.clearEx();
    if (jHost) sc.env()->DeleteLocalRef(jHost);
    if (jUser) sc.env()->DeleteLocalRef(jUser);
    if (jPass) sc.env()->DeleteLocalRef(jPass);
    if (jFrom) sc.env()->DeleteLocalRef(jFrom);
    if (jTo) sc.env()->DeleteLocalRef(jTo);
    if (jRfc) sc.env()->DeleteLocalRef(jRfc);
    return ok == JNI_TRUE;
}

bool cbMailSyncImap(void*, const char* host, int32_t port, const char* user, const char* pass, int32_t maxMsgs, char* outJson, size_t maxLen) {
    if (outJson && maxLen > 0u) outJson[0] = '\0';
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onMailSyncImap || !outJson || maxLen == 0u) return false;
    jstring jHost = sc.makeStr(host);
    jstring jUser = sc.makeStr(user);
    jstring jPass = sc.makeStr(pass);
    auto jResp = static_cast<jstring>(sc.env()->CallObjectMethod(sc.adapter(), sc.mids().onMailSyncImap, jHost, static_cast<jint>(port), jUser, jPass, static_cast<jint>(maxMsgs)));
    sc.clearEx();
    if (jHost) sc.env()->DeleteLocalRef(jHost);
    if (jUser) sc.env()->DeleteLocalRef(jUser);
    if (jPass) sc.env()->DeleteLocalRef(jPass);
    if (!jResp) return false;
    const std::string s = nokia::jni::fromJString(sc.env(), jResp);
    sc.env()->DeleteLocalRef(jResp);
    if (s.empty()) return false;
    const size_t n = std::min(s.size(), maxLen - 1u);
    std::memcpy(outJson, s.data(), n);
    outJson[n] = '\0';
    return true;
}

bool cbLocAvailable(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onLocAvailable) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onLocAvailable);
    sc.clearEx();
    return ok == JNI_TRUE;
}

bool cbLocGetFix(void*, double* outLat, double* outLon, float* outAcc, uint64_t* outTs) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onLocGetFix) return false;
    auto arr = static_cast<jdoubleArray>(sc.env()->CallObjectMethod(sc.adapter(), sc.mids().onLocGetFix));
    sc.clearEx();
    if (!arr) return false;
    const jsize len = sc.env()->GetArrayLength(arr);
    if (len < 2) {
        sc.env()->DeleteLocalRef(arr);
        return false;
    }
    jdouble vals[4]{};
    sc.env()->GetDoubleArrayRegion(arr, 0, std::min<jsize>(len, 4), vals);
    sc.env()->DeleteLocalRef(arr);
    if (outLat) *outLat = vals[0];
    if (outLon) *outLon = vals[1];
    if (outAcc && len >= 3) *outAcc = static_cast<float>(vals[2]);
    if (outTs && len >= 4) *outTs = static_cast<uint64_t>(std::max(0.0, vals[3]));
    return true;
}

NokiaServiceStatus cbClipboardWrite(void*, const char* utf8Text, size_t byteLen, bool isSensitive) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onClipboardWrite) return NOKIA_SVC_UNSUPPORTED;
    const std::string s = (utf8Text && byteLen > 0) ? std::string(utf8Text, byteLen) : std::string();
    jstring jTxt = nokia::jni::toJString(sc.env(), s);
    const jint res = sc.env()->CallIntMethod(sc.adapter(), sc.mids().onClipboardWrite, jTxt, isSensitive ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    if (jTxt) sc.env()->DeleteLocalRef(jTxt);
    return static_cast<NokiaServiceStatus>(res);
}

NokiaServiceStatus cbClipboardRead(void*, char* outBuf, size_t bufCap, size_t* outByteLen, bool* outIsSensitive) {
    HostCallScope sc;
    if (outByteLen) *outByteLen = 0;
    if (outIsSensitive) *outIsSensitive = false;
    if (!sc.valid() || !sc.mids().onClipboardRead || !outBuf || bufCap == 0) return NOKIA_SVC_UNSUPPORTED;
    auto jTxt = static_cast<jstring>(sc.env()->CallObjectMethod(sc.adapter(), sc.mids().onClipboardRead));
    sc.clearEx();
    if (!jTxt) return NOKIA_SVC_EMPTY;
    const std::string s = nokia::jni::fromJString(sc.env(), jTxt);
    sc.env()->DeleteLocalRef(jTxt);
    if (s.empty()) return NOKIA_SVC_EMPTY;
    const size_t copyN = std::min(s.size(), bufCap - 1u);
    std::memcpy(outBuf, s.data(), copyN);
    outBuf[copyN] = '\0';
    if (outByteLen) *outByteLen = copyN;
    return NOKIA_SVC_OK;
}

bool cbClipboardHasText(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onClipboardHasText) return false;
    const jboolean ok = sc.env()->CallBooleanMethod(sc.adapter(), sc.mids().onClipboardHasText);
    sc.clearEx();
    return ok == JNI_TRUE;
}

NokiaServiceStatus cbClipboardClear(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onClipboardClear) return NOKIA_SVC_UNSUPPORTED;
    const jint res = sc.env()->CallIntMethod(sc.adapter(), sc.mids().onClipboardClear);
    sc.clearEx();
    return static_cast<NokiaServiceStatus>(res);
}

bool cbShareSupported(void*) { return true; }

NokiaServiceStatus cbShareText(void*, const char* titleUtf8, const char* textUtf8) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onShareText) return NOKIA_SVC_UNSUPPORTED;
    jstring jTitle = sc.makeStr(titleUtf8);
    jstring jTxt = sc.makeStr(textUtf8);
    const jint res = sc.env()->CallIntMethod(sc.adapter(), sc.mids().onShareText, jTitle, jTxt);
    sc.clearEx();
    if (jTitle) sc.env()->DeleteLocalRef(jTitle);
    if (jTxt) sc.env()->DeleteLocalRef(jTxt);
    return static_cast<NokiaServiceStatus>(res);
}

NokiaServiceStatus cbShareUrl(void*, const char* titleUtf8, const char* urlUtf8) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onShareUrl) return NOKIA_SVC_UNSUPPORTED;
    jstring jTitle = sc.makeStr(titleUtf8);
    jstring jUrl = sc.makeStr(urlUtf8);
    const jint res = sc.env()->CallIntMethod(sc.adapter(), sc.mids().onShareUrl, jTitle, jUrl);
    sc.clearEx();
    if (jTitle) sc.env()->DeleteLocalRef(jTitle);
    if (jUrl) sc.env()->DeleteLocalRef(jUrl);
    return static_cast<NokiaServiceStatus>(res);
}

NokiaServiceStatus cbA11yAnnounce(void*, const char* textUtf8, NokiaA11yPriority prio) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onA11yAnnounce) return NOKIA_SVC_UNSUPPORTED;
    jstring jTxt = sc.makeStr(textUtf8);
    const jint res = sc.env()->CallIntMethod(sc.adapter(), sc.mids().onA11yAnnounce, jTxt, static_cast<jint>(prio));
    sc.clearEx();
    if (jTxt) sc.env()->DeleteLocalRef(jTxt);
    return static_cast<NokiaServiceStatus>(res);
}

NokiaServiceStatus cbA11ySpeak(void*, const char* textUtf8, bool interruptPrevious) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onA11ySpeak) return NOKIA_SVC_UNSUPPORTED;
    jstring jTxt = sc.makeStr(textUtf8);
    const jint res = sc.env()->CallIntMethod(sc.adapter(), sc.mids().onA11ySpeak, jTxt, interruptPrevious ? JNI_TRUE : JNI_FALSE);
    sc.clearEx();
    if (jTxt) sc.env()->DeleteLocalRef(jTxt);
    return static_cast<NokiaServiceStatus>(res);
}

void cbA11yStopSpeaking(void*) {
    HostCallScope sc;
    if (!sc.valid() || !sc.mids().onA11yStopSpeaking) return;
    sc.env()->CallVoidMethod(sc.adapter(), sc.mids().onA11yStopSpeaking);
    sc.clearEx();
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsRegisterHostAdapter(
    JNIEnv* env,
    jobject /* thiz */,
    jobject adapter
) {
    if (!env) return;
    JavaVM* vm = nullptr;
    env->GetJavaVM(&vm);

    std::lock_guard<std::mutex> lk(gHostMu);
    if (gAdapterGlobal != nullptr) {
        env->DeleteGlobalRef(gAdapterGlobal);
        gAdapterGlobal = nullptr;
    }
    gMids = HostMethodIds{};
    gJvm = vm;

    if (adapter == nullptr) {
        nokia_android_hal_register_host_callbacks(nullptr);
        return;
    }

    gAdapterGlobal = env->NewGlobalRef(adapter);
    jclass cls = env->GetObjectClass(adapter);
    if (cls != nullptr) {
        gMids.onHostSetSurfaceMode = findOptMethod(env, cls, "onHostSetSurfaceMode", "(ILjava/lang/String;ZZ)V");
        gMids.onHostRequestAction = findOptMethod(env, cls, "onHostRequestAction", "(ILjava/lang/String;Ljava/lang/String;)Z");
        gMids.onSetBrightness = findOptMethod(env, cls, "onSetBrightness", "(I)V");
        gMids.onBeep = findOptMethod(env, cls, "onBeep", "(II)V");
        gMids.onAudioVolume = findOptMethod(env, cls, "onAudioVolume", "(I)V");
        gMids.onAudioStop = findOptMethod(env, cls, "onAudioStop", "()V");
        gMids.onAudioRecStart = findOptMethod(env, cls, "onAudioRecStart", "(Ljava/lang/String;)Z");
        gMids.onAudioRecPause = findOptMethod(env, cls, "onAudioRecPause", "(Z)Z");
        gMids.onAudioRecStop = findOptMethod(env, cls, "onAudioRecStop", "()Z");
        gMids.onAudioRecAmplitude = findOptMethod(env, cls, "onAudioRecAmplitude", "()I");
        gMids.onAudioSetEqPreset = findOptMethod(env, cls, "onAudioSetEqPreset", "(I)Z");
        gMids.onVibrate = findOptMethod(env, cls, "onVibrate", "(I)V");
        gMids.onSetTorch = findOptMethod(env, cls, "onSetTorch", "(Z)V");
        gMids.onShutdown = findOptMethod(env, cls, "onShutdown", "()V");
        gMids.onUsbSetMode = findOptMethod(env, cls, "onUsbSetMode", "(I)Z");
        gMids.onMediaOpen = findOptMethod(env, cls, "onMediaOpen", "(Ljava/lang/String;I)Z");
        gMids.onMediaPlay = findOptMethod(env, cls, "onMediaPlay", "()Z");
        gMids.onMediaPause = findOptMethod(env, cls, "onMediaPause", "()Z");
        gMids.onMediaStop = findOptMethod(env, cls, "onMediaStop", "()V");
        gMids.onMediaSeek = findOptMethod(env, cls, "onMediaSeek", "(J)Z");
        gMids.onMediaSetVolume = findOptMethod(env, cls, "onMediaSetVolume", "(I)V");
        gMids.onMediaSetMuted = findOptMethod(env, cls, "onMediaSetMuted", "(Z)V");
        gMids.onCamAvailable = findOptMethod(env, cls, "onCamAvailable", "()Z");
        gMids.onCamOpen = findOptMethod(env, cls, "onCamOpen", "(Z)Z");
        gMids.onCamClose = findOptMethod(env, cls, "onCamClose", "()V");
        gMids.onCamCapturePhoto = findOptMethod(env, cls, "onCamCapturePhoto", "(Ljava/lang/String;)Z");
        gMids.onCamStartRec = findOptMethod(env, cls, "onCamStartRec", "(Ljava/lang/String;)Z");
        gMids.onCamStopRec = findOptMethod(env, cls, "onCamStopRec", "()Z");
        gMids.onCamPauseRec = findOptMethod(env, cls, "onCamPauseRec", "(Z)Z");
        gMids.onCamZoom = findOptMethod(env, cls, "onCamZoom", "(F)V");
        gMids.onCamSwitchLens = findOptMethod(env, cls, "onCamSwitchLens", "(Z)Z");
        gMids.onCamFilter = findOptMethod(env, cls, "onCamFilter", "(I)V");
        gMids.onCamWb = findOptMethod(env, cls, "onCamWb", "(I)V");
        gMids.onCamNight = findOptMethod(env, cls, "onCamNight", "(Z)V");
        gMids.onCamFlash = findOptMethod(env, cls, "onCamFlash", "(Z)V");
        gMids.onRadioPlayStream = findOptMethod(env, cls, "onRadioPlayStream", "(Ljava/lang/String;)Z");
        gMids.onRadioStopStream = findOptMethod(env, cls, "onRadioStopStream", "()V");
        gMids.onRadioFetchDirectory = findOptMethod(env, cls, "onRadioFetchDirectory", "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;");
        gMids.onBtAvailable = findOptMethod(env, cls, "onBtAvailable", "()Z");
        gMids.onBtSetEnabled = findOptMethod(env, cls, "onBtSetEnabled", "(Z)Z");
        gMids.onBtSetDiscoverable = findOptMethod(env, cls, "onBtSetDiscoverable", "(ZI)Z");
        gMids.onBtSetName = findOptMethod(env, cls, "onBtSetName", "(Ljava/lang/String;)Z");
        gMids.onBtStartScan = findOptMethod(env, cls, "onBtStartScan", "()Z");
        gMids.onBtStopScan = findOptMethod(env, cls, "onBtStopScan", "()V");
        gMids.onBtPair = findOptMethod(env, cls, "onBtPair", "(Ljava/lang/String;)Z");
        gMids.onBtUnpair = findOptMethod(env, cls, "onBtUnpair", "(Ljava/lang/String;)Z");
        gMids.onBtConnect = findOptMethod(env, cls, "onBtConnect", "(Ljava/lang/String;)Z");
        gMids.onBtDisconnect = findOptMethod(env, cls, "onBtDisconnect", "(Ljava/lang/String;)V");
        gMids.onBtSendFile = findOptMethod(env, cls, "onBtSendFile", "(Ljava/lang/String;Ljava/lang/String;)Z");
        gMids.onWifiAvailable = findOptMethod(env, cls, "onWifiAvailable", "()Z");
        gMids.onWifiSetEnabled = findOptMethod(env, cls, "onWifiSetEnabled", "(Z)Z");
        gMids.onWifiStartScan = findOptMethod(env, cls, "onWifiStartScan", "()Z");
        gMids.onWifiConnect = findOptMethod(env, cls, "onWifiConnect", "(Ljava/lang/String;Ljava/lang/String;I)Z");
        gMids.onWifiDisconnect = findOptMethod(env, cls, "onWifiDisconnect", "()V");
        gMids.onWifiForget = findOptMethod(env, cls, "onWifiForget", "(Ljava/lang/String;)Z");
        gMids.onHotspotAvailable = findOptMethod(env, cls, "onHotspotAvailable", "()Z");
        gMids.onHotspotSetEnabled = findOptMethod(env, cls, "onHotspotSetEnabled", "(ZLjava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z");
        gMids.onTelGetImei = findOptMethod(env, cls, "onTelGetImei", "()Ljava/lang/String;");
        gMids.onTelPlaceCall = findOptMethod(env, cls, "onTelPlaceCall", "(ILjava/lang/String;)Z");
        gMids.onTelEndCall = findOptMethod(env, cls, "onTelEndCall", "()V");
        gMids.onTelSendDtmf = findOptMethod(env, cls, "onTelSendDtmf", "(C)Z");
        gMids.onTelSendSms = findOptMethod(env, cls, "onTelSendSms", "(ILjava/lang/String;Ljava/lang/String;)Z");
        gMids.onTelSendUssd = findOptMethod(env, cls, "onTelSendUssd", "(ILjava/lang/String;)Ljava/lang/String;");
        gMids.onTelSendMms = findOptMethod(env, cls, "onTelSendMms", "(ILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z");
        gMids.onTelSetCallDivert = findOptMethod(env, cls, "onTelSetCallDivert", "(IIZLjava/lang/String;)Z");
        gMids.onTelSetCallBarring = findOptMethod(env, cls, "onTelSetCallBarring", "(IIZLjava/lang/String;)Z");
        gMids.onMailSendSmtp = findOptMethod(env, cls, "onMailSendSmtp", "(Ljava/lang/String;IILjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z");
        gMids.onMailSyncImap = findOptMethod(env, cls, "onMailSyncImap", "(Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;I)Ljava/lang/String;");
        gMids.onLocAvailable = findOptMethod(env, cls, "onLocAvailable", "()Z");
        gMids.onLocGetFix = findOptMethod(env, cls, "onLocGetFix", "()[D");
        gMids.onClipboardWrite = findOptMethod(env, cls, "onClipboardWrite", "(Ljava/lang/String;Z)I");
        gMids.onClipboardRead = findOptMethod(env, cls, "onClipboardRead", "()Ljava/lang/String;");
        gMids.onClipboardHasText = findOptMethod(env, cls, "onClipboardHasText", "()Z");
        gMids.onClipboardClear = findOptMethod(env, cls, "onClipboardClear", "()I");
        gMids.onShareText = findOptMethod(env, cls, "onShareText", "(Ljava/lang/String;Ljava/lang/String;)I");
        gMids.onShareUrl = findOptMethod(env, cls, "onShareUrl", "(Ljava/lang/String;Ljava/lang/String;)I");
        gMids.onA11yAnnounce = findOptMethod(env, cls, "onA11yAnnounce", "(Ljava/lang/String;I)I");
        gMids.onA11ySpeak = findOptMethod(env, cls, "onA11ySpeak", "(Ljava/lang/String;Z)I");
        gMids.onA11yStopSpeaking = findOptMethod(env, cls, "onA11yStopSpeaking", "()V");
        env->DeleteLocalRef(cls);
    }

    NokiaAndroidHostCallbacks cb{};
    cb.host_ctx = nullptr;
    cb.on_set_brightness = cbSetBrightness;
    cb.on_beep = cbBeep;
    cb.on_audio_volume = cbAudioVolume;
    cb.on_audio_stop = cbAudioStop;
    cb.on_audio_rec_start = cbAudioRecStart;
    cb.on_audio_rec_pause = cbAudioRecPause;
    cb.on_audio_rec_stop = cbAudioRecStop;
    cb.on_audio_rec_amplitude = cbAudioRecAmplitude;
    cb.on_audio_set_eq_preset = cbAudioSetEqPreset;
    cb.on_vibrate = cbVibrate;
    cb.on_set_torch = cbSetTorch;
    cb.on_shutdown = cbShutdown;
    cb.on_usb_set_mode = cbUsbSetMode;
    cb.on_media_open = cbMediaOpen;
    cb.on_media_play = cbMediaPlay;
    cb.on_media_pause = cbMediaPause;
    cb.on_media_stop = cbMediaStop;
    cb.on_media_seek = cbMediaSeek;
    cb.on_media_set_volume = cbMediaSetVolume;
    cb.on_media_set_muted = cbMediaSetMuted;
    cb.on_cam_available = cbCamAvailable;
    cb.on_cam_open = cbCamOpen;
    cb.on_cam_close = cbCamClose;
    cb.on_cam_capture_photo = cbCamCapturePhoto;
    cb.on_cam_start_rec = cbCamStartRec;
    cb.on_cam_stop_rec = cbCamStopRec;
    cb.on_cam_pause_rec = cbCamPauseRec;
    cb.on_cam_zoom = cbCamZoom;
    cb.on_cam_switch_lens = cbCamSwitchLens;
    cb.on_cam_filter = cbCamFilter;
    cb.on_cam_wb = cbCamWb;
    cb.on_cam_night = cbCamNight;
    cb.on_cam_flash = cbCamFlash;
    cb.on_radio_play_stream = cbRadioPlayStream;
    cb.on_radio_stop_stream = cbRadioStopStream;
    cb.on_radio_fetch_directory = cbRadioFetchDirectory;
    cb.on_bt_available = cbBtAvailable;
    cb.on_bt_set_enabled = cbBtSetEnabled;
    cb.on_bt_set_discoverable = cbBtSetDiscoverable;
    cb.on_bt_set_name = cbBtSetName;
    cb.on_bt_start_scan = cbBtStartScan;
    cb.on_bt_stop_scan = cbBtStopScan;
    cb.on_bt_pair = cbBtPair;
    cb.on_bt_unpair = cbBtUnpair;
    cb.on_bt_connect = cbBtConnect;
    cb.on_bt_disconnect = cbBtDisconnect;
    cb.on_bt_send_file = cbBtSendFile;
    cb.on_wifi_available = cbWifiAvailable;
    cb.on_wifi_set_enabled = cbWifiSetEnabled;
    cb.on_wifi_start_scan = cbWifiStartScan;
    cb.on_wifi_connect = cbWifiConnect;
    cb.on_wifi_disconnect = cbWifiDisconnect;
    cb.on_wifi_forget = cbWifiForget;
    cb.on_hotspot_available = cbHotspotAvailable;
    cb.on_hotspot_set_enabled = cbHotspotSetEnabled;
    cb.on_tel_get_imei = cbTelGetImei;
    cb.on_tel_place_call = cbTelPlaceCall;
    cb.on_tel_end_call = cbTelEndCall;
    cb.on_tel_send_dtmf = cbTelSendDtmf;
    cb.on_tel_send_sms = cbTelSendSms;
    cb.on_tel_send_ussd = cbTelSendUssd;
    cb.on_tel_send_mms = cbTelSendMms;
    cb.on_tel_set_call_divert = cbTelSetCallDivert;
    cb.on_tel_set_call_barring = cbTelSetCallBarring;
    cb.on_mail_send_smtp = cbMailSendSmtp;
    cb.on_mail_sync_imap = cbMailSyncImap;
    cb.on_loc_available = cbLocAvailable;
    cb.on_loc_get_fix = cbLocGetFix;
    cb.on_host_set_surface_mode = cbHostSetSurfaceMode;
    cb.on_host_request_action = cbHostRequestAction;
    cb.on_clipboard_write = cbClipboardWrite;
    cb.on_clipboard_read = cbClipboardRead;
    cb.on_clipboard_has_text = cbClipboardHasText;
    cb.on_clipboard_clear = cbClipboardClear;
    cb.on_share_supported = cbShareSupported;
    cb.on_share_text = cbShareText;
    cb.on_share_url = cbShareUrl;
    cb.on_a11y_announce = cbA11yAnnounce;
    cb.on_a11y_speak = cbA11ySpeak;
    cb.on_a11y_stop_speaking = cbA11yStopSpeaking;

    nokia_android_hal_register_host_callbacks(&cb);
    LOGI("Registered thin Android HAL host adapter");
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsSetDatabasePath(
    JNIEnv* env,
    jobject /* thiz */,
    jstring dbPath
) {
    const std::string p = nokia::jni::fromJString(env, dbPath);
    return nokia::jni::sharedOsCore().openDatabase(p) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsSetStorageRoots(
    JNIEnv* env,
    jobject /* thiz */,
    jstring phoneRoot,
    jstring sdRoot,
    jboolean sdMounted
) {
    auto& core = nokia::jni::sharedOsCore();
    const std::string phone = nokia::jni::fromJString(env, phoneRoot);
    const std::string sd = nokia::jni::fromJString(env, sdRoot);
    if (!phone.empty()) {
        core.fsSetStorageRoot(nokia::NokiaStorageVolume::PHONE, phone, true);
    }
    if (!sd.empty()) {
        core.fsSetStorageRoot(nokia::NokiaStorageVolume::MEMORY_CARD, sd, sdMounted == JNI_TRUE);
    } else {
        core.fsSetStorageRoot(nokia::NokiaStorageVolume::MEMORY_CARD, "", false);
    }
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsInitialize(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint physW,
    jint physH,
    jint dpi
) {
    nokia::jni::sharedOsCore().initialize(static_cast<int32_t>(physW), static_cast<int32_t>(physH), static_cast<int32_t>(dpi));
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsOnKey(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jint keyCode,
    jboolean isLongPress,
    jint repeatCount,
    jboolean isRelease,
    jlong nowMs
) {
    nokia::jni::sharedOsCore().osOnKey(
        toKeyCode(keyCode),
        isLongPress == JNI_TRUE,
        static_cast<int32_t>(repeatCount),
        isRelease == JNI_TRUE,
        nowMs > 0 ? static_cast<uint64_t>(nowMs) : 0ULL
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsTick(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong nowMs
) {
    nokia::jni::sharedOsCore().osTick(nowMs > 0 ? static_cast<uint64_t>(nowMs) : 0ULL);
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsRenderFramebuffer(
    JNIEnv* env,
    jobject /* thiz */,
    jobject bitmap
) {
    if (!env || bitmap == nullptr) return JNI_FALSE;
    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS) {
        return JNI_FALSE;
    }
    if (info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width < 1 || info.height < 1) {
        return JNI_FALSE;
    }
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS || pixels == nullptr) {
        return JNI_FALSE;
    }
    const int32_t stridePx = static_cast<int32_t>(info.stride / sizeof(uint32_t));
    const bool ok = nokia::jni::sharedOsCore().osRenderFramebuffer(
        static_cast<uint32_t*>(pixels),
        stridePx,
        static_cast<int32_t>(info.width),
        static_cast<int32_t>(info.height)
    );
    AndroidBitmap_unlockPixels(env, bitmap);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsSubmitPickedFile(
    JNIEnv* env,
    jobject /* thiz */,
    jstring path,
    jstring name,
    jstring mime,
    jint sizeKb
) {
    nokia::jni::sharedOsCore().osSubmitPickedFile(
        nokia::jni::fromJString(env, path),
        nokia::jni::fromJString(env, name),
        nokia::jni::fromJString(env, mime),
        static_cast<int32_t>(sizeKb)
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsUpdateHostSurfaceStatus(
    JNIEnv* env,
    jobject /* thiz */,
    jint mediaState,
    jlong posMs,
    jlong durMs,
    jstring error
) {
    NokiaMediaState ms = NOKIA_MEDIA_IDLE;
    switch (mediaState) {
        case 1: ms = NOKIA_MEDIA_PLAYING; break;
        case 2: ms = NOKIA_MEDIA_PAUSED; break;
        case 3: ms = NOKIA_MEDIA_STOPPED; break;
        case 4: ms = NOKIA_MEDIA_ERROR; break;
        default: break;
    }
    const uint64_t p = posMs > 0 ? static_cast<uint64_t>(posMs) : 0ULL;
    const uint64_t d = durMs > 0 ? static_cast<uint64_t>(durMs) : 0ULL;
    nokia_android_hal_update_media_telemetry(ms, p, d);
    nokia::jni::sharedOsCore().osUpdateHostSurfaceStatus(
        static_cast<int32_t>(mediaState),
        p,
        d,
        nokia::jni::fromJString(env, error)
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsBrowserNavigationEvent(
    JNIEnv* env,
    jobject /* thiz */,
    jstring url,
    jstring title,
    jint progressPct
) {
    nokia::jni::sharedOsCore().osBrowserNavigationEvent(
        nokia::jni::fromJString(env, url),
        nokia::jni::fromJString(env, title),
        static_cast<int32_t>(progressPct)
    );
}

JNIEXPORT jint JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsGetActiveSurfaceMode(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return static_cast<jint>(nokia::jni::sharedOsCore().osActiveSurfaceMode());
}

JNIEXPORT jstring JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsGetActiveSurfaceArg(
    JNIEnv* env,
    jobject /* thiz */
) {
    return nokia::jni::toJString(env, nokia::jni::sharedOsCore().osActiveSurfaceArg());
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsIsKeypadLocked(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return nokia::jni::sharedOsCore().osIsKeypadLocked() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsIsTorchOn(
    JNIEnv* /* env */,
    jobject /* thiz */
) {
    return nokia::jni::sharedOsCore().isTorchOn() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jobjectArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeOsGetSmtpConfig(
    JNIEnv* env,
    jobject /* thiz */
) {
    jclass strCls = env->FindClass("java/lang/String");
    if (!strCls) return nullptr;
    const auto cfg = nokia::jni::sharedOsCore().mailSmtpConfig();
    jobjectArray arr = env->NewObjectArray(7, strCls, nullptr);
    if (!arr) return nullptr;
    const std::string portStr = std::to_string(cfg.smtpPort);
    const std::string secStr = std::to_string(static_cast<int32_t>(cfg.security));
    const std::string vals[7] = {
        cfg.senderEmail, cfg.senderName, cfg.smtpHost, portStr, cfg.username, cfg.password, secStr
    };
    for (jsize i = 0; i < 7; ++i) {
        jstring js = nokia::jni::toJString(env, vals[i]);
        env->SetObjectArrayElement(arr, i, js);
        if (js) env->DeleteLocalRef(js);
    }
    env->DeleteLocalRef(strCls);
    return arr;
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalSetMailSmtpConfigured(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jboolean configured
) {
    nokia_android_hal_set_mail_smtp_configured(configured == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalUpdateBtState(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean enabled,
    jboolean scanning,
    jstring adapterName,
    jobjectArray addresses,
    jobjectArray names,
    jintArray rssis,
    jintArray devClasses,
    jbooleanArray pairedFlags,
    jbooleanArray connectedFlags
) {
    const std::string nameStr = nokia::jni::fromJString(env, adapterName);
    const jsize count = (addresses != nullptr) ? env->GetArrayLength(addresses) : 0;
    std::vector<NokiaHalBtDevice> devs(static_cast<size_t>(std::max<jsize>(0, count)));
    jint* rPtr = rssis ? env->GetIntArrayElements(rssis, nullptr) : nullptr;
    jint* cPtr = devClasses ? env->GetIntArrayElements(devClasses, nullptr) : nullptr;
    jboolean* pPtr = pairedFlags ? env->GetBooleanArrayElements(pairedFlags, nullptr) : nullptr;
    jboolean* connPtr = connectedFlags ? env->GetBooleanArrayElements(connectedFlags, nullptr) : nullptr;

    for (jsize i = 0; i < count; ++i) {
        NokiaHalBtDevice& d = devs[static_cast<size_t>(i)];
        std::memset(&d, 0, sizeof(d));
        auto* addrObj = static_cast<jstring>(env->GetObjectArrayElement(addresses, i));
        const std::string addrStr = nokia::jni::fromJString(env, addrObj);
        if (addrObj) env->DeleteLocalRef(addrObj);
        std::snprintf(d.addr, sizeof(d.addr), "%s", addrStr.c_str());

        if (names && i < env->GetArrayLength(names)) {
            auto* nmObj = static_cast<jstring>(env->GetObjectArrayElement(names, i));
            const std::string nmStr = nokia::jni::fromJString(env, nmObj);
            if (nmObj) env->DeleteLocalRef(nmObj);
            std::snprintf(d.name, sizeof(d.name), "%s", nmStr.c_str());
        }
        d.rssi = (rPtr && i < env->GetArrayLength(rssis)) ? rPtr[i] : -65;
        const int32_t clsVal = (cPtr && i < env->GetArrayLength(devClasses)) ? cPtr[i] : 0;
        d.dev_class = (clsVal >= 0 && clsVal <= 4) ? static_cast<NokiaBtDeviceClass>(clsVal) : NOKIA_BT_DEV_UNKNOWN;
        d.paired = (pPtr && i < env->GetArrayLength(pairedFlags)) ? (pPtr[i] == JNI_TRUE) : false;
        d.connected = (connPtr && i < env->GetArrayLength(connectedFlags)) ? (connPtr[i] == JNI_TRUE) : false;
    }

    if (rPtr) env->ReleaseIntArrayElements(rssis, rPtr, JNI_ABORT);
    if (cPtr) env->ReleaseIntArrayElements(devClasses, cPtr, JNI_ABORT);
    if (pPtr) env->ReleaseBooleanArrayElements(pairedFlags, pPtr, JNI_ABORT);
    if (connPtr) env->ReleaseBooleanArrayElements(connectedFlags, connPtr, JNI_ABORT);

    nokia_android_hal_update_bt_devices(
        devs.empty() ? nullptr : devs.data(),
        static_cast<int32_t>(devs.size()),
        scanning == JNI_TRUE,
        enabled == JNI_TRUE,
        nameStr.empty() ? nullptr : nameStr.c_str()
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalUpdateWifiState(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean enabled,
    jboolean scanning,
    jstring connectedSsid,
    jobjectArray ssids,
    jobjectArray bssids,
    jintArray rssis,
    jintArray freqMhzs,
    jintArray securities,
    jbooleanArray savedFlags,
    jbooleanArray connectedFlags
) {
    const std::string connSsidStr = nokia::jni::fromJString(env, connectedSsid);
    const jsize count = (ssids != nullptr) ? env->GetArrayLength(ssids) : 0;
    std::vector<NokiaHalWifiNetwork> nets(static_cast<size_t>(std::max<jsize>(0, count)));
    jint* rPtr = rssis ? env->GetIntArrayElements(rssis, nullptr) : nullptr;
    jint* fPtr = freqMhzs ? env->GetIntArrayElements(freqMhzs, nullptr) : nullptr;
    jint* sPtr = securities ? env->GetIntArrayElements(securities, nullptr) : nullptr;
    jboolean* savPtr = savedFlags ? env->GetBooleanArrayElements(savedFlags, nullptr) : nullptr;
    jboolean* connPtr = connectedFlags ? env->GetBooleanArrayElements(connectedFlags, nullptr) : nullptr;

    for (jsize i = 0; i < count; ++i) {
        NokiaHalWifiNetwork& n = nets[static_cast<size_t>(i)];
        std::memset(&n, 0, sizeof(n));
        auto* ssidObj = static_cast<jstring>(env->GetObjectArrayElement(ssids, i));
        const std::string ssidStr = nokia::jni::fromJString(env, ssidObj);
        if (ssidObj) env->DeleteLocalRef(ssidObj);
        std::snprintf(n.ssid, sizeof(n.ssid), "%s", ssidStr.c_str());

        if (bssids && i < env->GetArrayLength(bssids)) {
            auto* bObj = static_cast<jstring>(env->GetObjectArrayElement(bssids, i));
            const std::string bStr = nokia::jni::fromJString(env, bObj);
            if (bObj) env->DeleteLocalRef(bObj);
            std::snprintf(n.bssid, sizeof(n.bssid), "%s", bStr.c_str());
        }
        n.rssi = (rPtr && i < env->GetArrayLength(rssis)) ? rPtr[i] : -65;
        n.freq_mhz = (fPtr && i < env->GetArrayLength(freqMhzs)) ? fPtr[i] : 2412;
        const int32_t secVal = (sPtr && i < env->GetArrayLength(securities)) ? sPtr[i] : 0;
        n.security = (secVal >= 0 && secVal <= 5) ? static_cast<NokiaWifiSecurity>(secVal) : NOKIA_WIFI_SEC_OPEN;
        n.saved = (savPtr && i < env->GetArrayLength(savedFlags)) ? (savPtr[i] == JNI_TRUE) : false;
        n.connected = (connPtr && i < env->GetArrayLength(connectedFlags)) ? (connPtr[i] == JNI_TRUE) : false;
    }

    if (rPtr) env->ReleaseIntArrayElements(rssis, rPtr, JNI_ABORT);
    if (fPtr) env->ReleaseIntArrayElements(freqMhzs, fPtr, JNI_ABORT);
    if (sPtr) env->ReleaseIntArrayElements(securities, sPtr, JNI_ABORT);
    if (savPtr) env->ReleaseBooleanArrayElements(savedFlags, savPtr, JNI_ABORT);
    if (connPtr) env->ReleaseBooleanArrayElements(connectedFlags, connPtr, JNI_ABORT);

    nokia_android_hal_update_wifi_networks(
        nets.empty() ? nullptr : nets.data(),
        static_cast<int32_t>(nets.size()),
        scanning == JNI_TRUE,
        enabled == JNI_TRUE,
        connSsidStr.c_str()
    );
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeHalUpdateHotspotState(
    JNIEnv* env,
    jobject /* thiz */,
    jboolean active,
    jint clients,
    jstring ip,
    jstring ssid
) {
    const std::string ipStr = nokia::jni::fromJString(env, ip);
    const std::string ssidStr = nokia::jni::fromJString(env, ssid);
    nokia_android_hal_update_hotspot_state(
        active == JNI_TRUE,
        static_cast<int32_t>(clients),
        ipStr.empty() ? nullptr : ipStr.c_str(),
        ssidStr.empty() ? nullptr : ssidStr.c_str()
    );
}

} // extern "C"
