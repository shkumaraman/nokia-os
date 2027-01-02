#include "NokiaOsRuntime.hpp"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdio>
#include <ctime>

#include "NokiaImageCodec.hpp"
#include "NokiaOsCore.hpp"
#include "NokiaProfileService.hpp"
#include "NokiaTelephonyService.hpp"
#include "NokiaThemeService.hpp"
#include "NokiaWallpaperArt.hpp"

namespace nokia {

namespace {

NokiaUiKey toUiKey(NokiaKeyCode code) noexcept {
    switch (code) {
        case NOKIA_KEY_UP: return NokiaUiKey::UP;
        case NOKIA_KEY_DOWN: return NokiaUiKey::DOWN;
        case NOKIA_KEY_LEFT: return NokiaUiKey::LEFT;
        case NOKIA_KEY_RIGHT: return NokiaUiKey::RIGHT;
        case NOKIA_KEY_SELECT: return NokiaUiKey::SELECT;
        case NOKIA_KEY_SOFT_LEFT: return NokiaUiKey::SOFT_LEFT;
        case NOKIA_KEY_SOFT_RIGHT: return NokiaUiKey::SOFT_RIGHT;
        case NOKIA_KEY_CALL: return NokiaUiKey::CALL;
        case NOKIA_KEY_END: return NokiaUiKey::END_POWER;
        default: return NokiaUiKey::NONE;
    }
}

char dialKeyChar(NokiaKeyCode code, bool isLongPress) noexcept {
    switch (code) {
        case NOKIA_KEY_NUM_0: return isLongPress ? '+' : '0';
        case NOKIA_KEY_NUM_1: return '1';
        case NOKIA_KEY_NUM_2: return '2';
        case NOKIA_KEY_NUM_3: return '3';
        case NOKIA_KEY_NUM_4: return '4';
        case NOKIA_KEY_NUM_5: return '5';
        case NOKIA_KEY_NUM_6: return '6';
        case NOKIA_KEY_NUM_7: return '7';
        case NOKIA_KEY_NUM_8: return '8';
        case NOKIA_KEY_NUM_9: return '9';
        case NOKIA_KEY_STAR: return '*';
        case NOKIA_KEY_HASH: return '#';
        default: return '\0';
    }
}

const std::vector<std::string>& recoveryOptions() {
    static const std::vector<std::string> kOpts = {
        "Normal boot",
        "Clear temp sessions",
        "Factory reset settings",
        "Wipe all user data",
        "Power off"
    };
    return kOpts;
}

} // namespace

NokiaOsRuntime::NokiaOsRuntime(NokiaOsCore& core) : core_(core) {}

void NokiaOsRuntime::onCoreInitialized() {
    loadSettingsFromDb();
    bootStartMs_ = 0ULL;
    lastTickMs_ = 0ULL;
    lastActivityMs_ = 0ULL;
    if (oaw_.browserTabs.empty()) {
        oaw_.browserTabs.emplace_back("Home", oaw_.browserUrl);
    }
    if (core_.lifecycleState() == OsLifecycleState::READY) {
        core_.uiEngine_.resetToStandby();
        if (sc_.phoneLockEnabled) {
            setPhoneLocked(true);
        }
        if (!core_.db_.isOpen() && !core_.db_.lastError().empty()) {
            openConfirmDialog("Database error", core_.db_.lastError(), nullptr);
        }
    }
    syncSurfaceModeForCurrentScreen();
}

void NokiaOsRuntime::loadSettingsFromDb() {
    if (!core_.db_.isOpen()) return;
    const auto all = core_.db_.listSettings();
    auto getStr = [&](const char* key, const std::string& defVal) -> std::string {
        const auto it = all.find(key);
        return (it != all.end() && !it->second.empty()) ? it->second : defVal;
    };
    auto getBool = [&](const char* key, bool defVal) -> bool {
        const auto it = all.find(key);
        if (it == all.end()) return defVal;
        return it->second == "1" || it->second == "true";
    };
    auto getInt = [&](const char* key, int32_t defVal) -> int32_t {
        const auto it = all.find(key);
        if (it == all.end()) return defVal;
        try {
            return std::stoi(it->second);
        } catch (...) {
            return defVal;
        }
    };

    const std::string themeId = getStr("theme_id", NokiaThemeService::kDefaultThemeId);
    const std::string wallId = getStr("wallpaper_id", NokiaThemeService::matchingWallpaperForTheme(themeId));
    core_.themeService_.setActiveTheme(themeId);
    core_.themeService_.setActiveWallpaper(wallId);
    sc_.standbyFontColor = NokiaThemeService::normalizeStandbyFontColor(getStr("standby_font_color", "white"));

    NokiaSettingsState st = core_.settingsService_.state();
    st.languageCode = NokiaSettingsService::normalizeLanguageCode(getStr("language_code", "en"));
    st.time24h = getBool("time_24h", false);
    st.dateFormat = NokiaSettingsService::normalizeDateFormat(getStr("date_format", "dd.MM.yyyy"));
    st.autoTimeUpdate = getBool("auto_time_update", true);
    st.dualSimMode = NokiaSettingsService::normalizeDualSimMode(getStr("dual_sim_mode", "Dual SIM"));
    st.defaultCallSim = NokiaSettingsService::normalizeDefaultSimPref(getStr("default_call_sim", "Ask always"), true);
    st.defaultSmsSim = NokiaSettingsService::normalizeDefaultSimPref(getStr("default_sms_sim", "Ask always"), true);
    st.defaultDataSim = NokiaSettingsService::normalizeDefaultSimPref(getStr("default_data_sim", "SIM 1"), false);
    st.configDefaultName = getStr("config_name", "Nokia Personal");
    st.configApn = getStr("config_apn", "internet");
    st.configProxy = getStr("config_proxy", "");
    st.configProxyPort = std::clamp(getInt("config_port", 0), 0, 65535);
    st.configApnAuth = NokiaSettingsService::normalizeApnAuth(getStr("config_auth", "None"));
    core_.settingsService_.syncState(st);

    activeProfileId_ = getStr("active_profile", "general");
    flightMode_ = getBool("flight_mode", false);
    core_.uiEngine_.setMainMenuGridMode(getStr("menu_view", "grid") != "list");
    screenTimeoutSec_ = std::clamp(getInt("screen_timeout_sec", 30), 10, 300);
    autoKeyguardSec_ = std::clamp(getInt("auto_keyguard_sec", 0), 0, 300);
    alwaysOnClock_ = getBool("always_on_clock", false);
    aodAnalogue_ = (getStr("aod_style", "digital") == "analogue");
    displayBrightness_ = std::clamp(getInt("brightness_pct", 85), 10, 100);
    core_.setDisplayBrightness(static_cast<uint8_t>(displayBrightness_));

    NokiaConnectivityState conn = core_.connectivityService_.state();
    conn.flightMode = flightMode_;
    conn.bluetoothOn = !flightMode_ && getBool("bt_enabled", false);
    conn.wifiEnabled = !flightMode_ && getBool("wifi_enabled", false);
    conn.locationEnabled = !flightMode_ && getBool("location_enabled", false);
    conn.mobileDataEnabled = !flightMode_ && getBool("mobile_data_enabled", true);
    conn.hotspotSsid = getStr("hotspot_ssid", "Nokia-112FE");
    conn.hotspotSecurity = getStr("hotspot_sec", "WPA2-PSK");
    conn.usbMode = NokiaConnectivityService::normalizeUsbMode(getStr("usb_mode", "Ask on connection"));
    core_.connectivityService_.syncState(conn);
    sc_.hotspotPassword = getStr("hotspot_pass", "nokia112fe");
    sc_.simPinEnabled = getBool("sim_pin_enabled", false);
    sc_.phoneLockEnabled = getBool("phone_lock_enabled", false);
    sc_.accessPin = getStr("access_pin", "1234");
    sc_.bootModePref = std::clamp(getInt("boot_mode_pref", 0), 0, 1);
    sc_.callWaiting = getBool("call_waiting", true);
    sc_.speedDialEnabled = getBool("speed_dial_enabled", true);
    sc_.anykeyAnswer = getBool("anykey_answer", false);
    sc_.summaryAfterCall = getBool("summary_after_call", true);
    sc_.autoRedial = getBool("auto_redial", false);
    sc_.sendCallerId = getStr("send_caller_id", "Network");
    sc_.divertAllCalls = getBool("divert_all", false);
    sc_.divertWhenBusy = getBool("divert_busy", false);
    sc_.divertNoAnswer = getBool("divert_no_answer", false);
    sc_.divertUnreachable = getBool("divert_unreachable", false);
    sc_.barOutgoing = getBool("bar_outgoing", false);
    sc_.barIncoming = getBool("bar_incoming", false);
    sc_.barInternational = getBool("bar_international", false);

    cm_.voiceMailboxNumber = getStr("voice_mailbox", "121");
    cm_.msgCentreNumber = getStr("msg_centre", "+919820005000");
    cm_.deliveryReports = getBool("delivery_reports", true);
    cm_.smtpConfig.senderEmail = getStr("smtp_email", "");
    cm_.smtpConfig.senderName = getStr("smtp_name", "Nokia User");
    cm_.smtpConfig.smtpHost = getStr("smtp_host", "");
    cm_.smtpConfig.smtpPort = std::clamp(getInt("smtp_port", 587), 1, 65535);
    cm_.smtpConfig.username = getStr("smtp_user", "");
    cm_.smtpConfig.password = getStr("smtp_pass", "");
    const int32_t sec = getInt("smtp_sec", 0);
    cm_.smtpConfig.security = (sec == 1) ? NOKIA_SMTP_SEC_SSL_TLS : (sec == 2 ? NOKIA_SMTP_SEC_NONE : NOKIA_SMTP_SEC_STARTTLS);
    core_.mailService_.setSmtpConfig(cm_.smtpConfig);

    mf_.eqPresetIndex = std::clamp(getInt("eq_preset", 0), 0, 5);
    if (core_.hal_.audio.set_eq_preset != nullptr) {
        (void)core_.hal_.audio.set_eq_preset(core_.hal_.user_ctx, mf_.eqPresetIndex);
    }
    oaw_.browserJsEnabled = getBool("browser_js", true);
    oaw_.browserImagesEnabled = getBool("browser_img", true);
    oaw_.browserPopupBlock = getBool("browser_popup", true);
    oaw_.browserDesktopMode = getBool("browser_desktop", false);
}

uint64_t NokiaOsRuntime::bootDurationMs() const noexcept {
    return (sc_.bootModePref == 1) ? 350ULL : 1100ULL;
}

void NokiaOsRuntime::syncBrowserSettingsToHost() const {
    if (core_.hal_.host.request_action == nullptr) return;
    const std::string cfg =
        std::string("js=") + (oaw_.browserJsEnabled ? "1" : "0") +
        ";img=" + (oaw_.browserImagesEnabled ? "1" : "0") +
        ";popup=" + (oaw_.browserPopupBlock ? "1" : "0") +
        ";desktop=" + (oaw_.browserDesktopMode ? "1" : "0");
    (void)core_.hal_.host.request_action(
        core_.hal_.user_ctx, NOKIA_HOST_ACT_BROWSER_CMD, "config", cfg.c_str()
    );
}

std::string NokiaOsRuntime::formatRfc5322Now() const {
    uint64_t epochMs = 0;
    if (core_.hal_.timer.epoch_ms != nullptr) {
        epochMs = core_.hal_.timer.epoch_ms(core_.hal_.user_ctx);
    }
    if (epochMs == 0) {
        epochMs = static_cast<uint64_t>(std::time(nullptr)) * 1000ULL;
    }
    const time_t sec = static_cast<time_t>(epochMs / 1000ULL);
    std::tm tmBuf{};
#if defined(_WIN32)
    if (gmtime_s(&tmBuf, &sec) != 0) return "Thu, 01 Jan 1970 00:00:00 +0000";
#else
    if (gmtime_r(&sec, &tmBuf) == nullptr) return "Thu, 01 Jan 1970 00:00:00 +0000";
#endif
    static constexpr const char* kDays[7] = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
    static constexpr const char* kMonths[12] = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
                                                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
    const int wday = std::clamp(tmBuf.tm_wday, 0, 6);
    const int mon = std::clamp(tmBuf.tm_mon, 0, 11);
    char buf[48]{};
    std::snprintf(
        buf,
        sizeof(buf),
        "%s, %02d %s %04d %02d:%02d:%02d +0000",
        kDays[wday],
        tmBuf.tm_mday,
        kMonths[mon],
        tmBuf.tm_year + 1900,
        tmBuf.tm_hour,
        tmBuf.tm_min,
        tmBuf.tm_sec
    );
    return std::string(buf);
}

void NokiaOsRuntime::stopAllActiveMediaAndRecorders() {
    if (core_.cameraService_.state().recording) {
        if (core_.cameraStopRecording()) {
            finalizeStoppedVideoClip(lastTickMs_);
        }
    }
    core_.cameraClose();
    mf_.cameraCountdownSec = 0;
    mf_.cameraRecStartMs = 0;
    mf_.cameraRecAccumMs = 0;
    mf_.cameraRecActivePath.clear();
    mf_.cameraRecActiveName.clear();

    if (mf_.voiceRecState == 1 || mf_.voiceRecState == 2) {
        if (core_.hal_.audio.rec_stop != nullptr) {
            (void)core_.hal_.audio.rec_stop(core_.hal_.user_ctx);
        }
        if (!mf_.voiceActivePath.empty()) {
            std::remove(mf_.voiceActivePath.c_str());
        }
        mf_.voiceRecState = 0;
        mf_.voiceRecStartMs = 0;
        mf_.voiceRecAccumMs = 0;
        mf_.voiceRecBars = 0;
        mf_.voiceActivePath.clear();
    }

    core_.videoStop();
    core_.musicStop();
    core_.radioHwClose();
    if (core_.radioTunerMode() == RadioTunerMode::ONLINE &&
        core_.radioPlayState() != RadioPlayState::STOPPED &&
        core_.hal_.radio.stop_stream != nullptr) {
        core_.hal_.radio.stop_stream(core_.hal_.user_ctx);
    }
    core_.radioSetPlayState(RadioPlayState::STOPPED);

    if (alarmRinging_ && core_.hal_.host.request_action != nullptr) {
        (void)core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_STOP_RINGTONE, "", "");
    }
    alarmRinging_ = false;
    mf_.slideshowActive = false;
}

void NokiaOsRuntime::clearVolatileMemory() {
    stopAllActiveMediaAndRecorders();
    setSurfaceMode(NOKIA_HOST_SURFACE_NONE);
    core_.setTorch(false);

    // Clear active text input and both text/file clipboards
    input_.close();
    (void)input_.clipboard().clear();
    core_.fsClearClipboard();
    core_.permClearAllSessions();

    // Clear overlays, callbacks, pending pickers, toasts, and lock buffers
    sheet_ = ActiveSheet::NONE;
    dialogMessage_.clear();
    onDialogConfirm_ = nullptr;
    contextOptionLabels_.clear();
    onContextOption_ = nullptr;
    powerOptionLabels_.clear();
    pendingPickTarget_ = PendingPickTarget::NONE;
    toastText_.clear();
    toastUntilMs_ = 0;

    keypadLocked_ = false;
    phoneLockBuf_.clear();
    phoneLockError_.clear();
    unlockArmed_ = false;
    unlockArmUntilMs_ = 0;
    keyguardEmergencyBuf_.clear();
    keyguardEmergencyUntilMs_ = 0;

    // Clear dialer and active call state
    dialerBuffer_.clear();
    activeCallNumber_.clear();
    activeCallName_.clear();
    activeCallStatus_ = "ENDED";
    activeCallDtmf_.clear();
    callStartMs_ = 0;
    callMuted_ = false;
    callSpeaker_ = false;
    activeCallSimSlot_ = 1;

    // Clear transient ringing/snooze alarm state (persistent alarms stay in DB)
    alarmRinging_ = false;
    ringingAlarmLabel_.clear();
    ringingAlarmTime_.clear();
    ringingAlarmWeekday_.clear();
    lastTriggeredHm_.clear();
    snoozeActive_ = false;
    snoozeTargetEpochMin_ = 0;
    snoozeLabel_.clear();

    // Clear volatile Contacts/Messaging drafts & search state (preserve DB-backed prefs/counters)
    cm_.contactSearchQuery.clear();
    cm_.selectedContactId = 0;
    cm_.editingContact = DbContact{};
    cm_.editingNewContact = false;
    cm_.activeMsgFolder = "INBOX";
    cm_.selectedMsgId = 0;
    cm_.editingDraftId = 0;
    cm_.composeTo.clear();
    cm_.composeSubject.clear();
    cm_.composeBody.clear();
    cm_.composeType = "SMS";
    cm_.composeAttPath.clear();
    cm_.composeAttName.clear();
    cm_.composeAttMime.clear();
    cm_.composeAttSizeKb = 0;
    cm_.callLogFilter = "MISSED";
    cm_.ussdCommand.clear();
    cm_.ussdResponse.clear();
    cm_.imHistory.clear();
    cm_.mailSelectedFolder = "Inbox";

    // Clear volatile Media/Files/Viewer/Camera/Recorder RAM buffers
    mf_.selectedVolume = 0;
    mf_.currentRelPath.clear();
    mf_.selectedEntryName.clear();
    mf_.selectedEntryRelPath.clear();
    mf_.selectedAbsPath.clear();
    mf_.selectedEntryIsDir = false;
    mf_.selectedEntrySize = 0;
    mf_.selectedDbFileId = 0;
    mf_.galleryCategory = "Images";
    mf_.viewerPixels.clear();
    mf_.viewerPixels.shrink_to_fit();
    mf_.viewerW = 0;
    mf_.viewerH = 0;
    mf_.viewerZoomPct = 100;
    mf_.viewerRotationDeg = 0;
    mf_.viewerError.clear();
    mf_.slideshowActive = false;
    mf_.slideshowIndex = 0;
    mf_.slideshowNextMs = 0;
    mf_.slideshowItems.clear();
    mf_.slideshowItems.shrink_to_fit();
    mf_.cameraVideoMode = false;
    mf_.cameraCountdownSec = 0;
    mf_.cameraNextBeepMs = 0;
    mf_.cameraRecStartMs = 0;
    mf_.cameraRecAccumMs = 0;
    mf_.cameraRecActivePath.clear();
    mf_.cameraRecActiveName.clear();
    mf_.videoHudVisible = true;
    mf_.videoHudHideAtMs = 0;
    mf_.videoLandscape = false;
    mf_.videoPreparing = false;
    mf_.videoError.clear();
    mf_.musicVolBarUntilMs = 0;
    mf_.radioVolBarUntilMs = 0;
    mf_.voiceRecState = 0;
    mf_.voiceRecStartMs = 0;
    mf_.voiceRecAccumMs = 0;
    mf_.voiceRecBars = 0;
    mf_.voiceLastClipName.clear();
    mf_.voiceActivePath.clear();

    // Clear volatile Organiser/J2ME/Browser session state (preserve persisted browser flags)
    oaw_.editingNoteId = 0;
    oaw_.editingNoteTitle.clear();
    oaw_.editingNoteBody.clear();
    oaw_.noteFocusField = 0;
    oaw_.calcCurrent = 0.0;
    oaw_.calcPrev = 0.0;
    oaw_.calcInputStr = "0";
    oaw_.calcPendingOp.clear();
    oaw_.calcHasPrev = false;
    oaw_.calcFreshEntry = true;
    oaw_.timerInitialSec = 300;
    oaw_.timerRemainMs = 300000;
    oaw_.timerRunning = false;
    oaw_.timerDone = false;
    oaw_.timerLastTickMs = 0;
    oaw_.swRunning = false;
    oaw_.swElapsedMs = 0;
    oaw_.swLastTickMs = 0;
    oaw_.swLaps.clear();
    oaw_.swLaps.shrink_to_fit();
    oaw_.alarmViewMode = 0;
    oaw_.alarmListSel = 0;
    oaw_.alarmSettingsSel = 0;
    oaw_.alarmEditId = 0;
    oaw_.alarmEditDigitBuf.clear();
    oaw_.appCategory = "Games";
    oaw_.activeAppId.clear();
    oaw_.activeAppName = "Snake Classic";
    oaw_.compatReportText.clear();
    oaw_.j2mePaused = false;
    oaw_.j2meGameKind = 0;
    oaw_.j2meFrame.clear();
    oaw_.j2meFrame.shrink_to_fit();
    oaw_.j2meScore = 0;
    oaw_.j2meLastStepMs = 0;
    oaw_.j2meDir = 1;
    oaw_.j2mePlayerX = 8;
    oaw_.j2mePlayerY = 10;
    oaw_.j2meTargetX = 11;
    oaw_.j2meTargetY = 6;
    oaw_.j2meVx = 1;
    oaw_.j2meVy = 1;
    oaw_.j2meTickCount = 0;
    oaw_.j2meUsingJvm = false;
    oaw_.j2meError.clear();
    oaw_.browserUrl = "https://en.m.wikipedia.org";
    oaw_.browserTitle = "Internet";
    oaw_.browserProgressPct = 100;
    oaw_.browserActiveTab = 0;
    oaw_.browserTabs.clear();
    oaw_.browserTabs.shrink_to_fit();

    // Release cached decoded wallpaper RAM (rebuilt lazily on next render)
    cachedWallpaperId_.clear();
    cachedWallpaperW_ = 0;
    cachedWallpaperH_ = 0;
    cachedWallpaperPixels_.clear();
    cachedWallpaperPixels_.shrink_to_fit();

    // Reset navigation stack back to fresh standby
    core_.uiEngine_.resetToStandby();
}

void NokiaOsRuntime::setSurfaceMode(NokiaHostSurfaceMode mode, const std::string& arg, bool frontLens, bool landscape) {
    if (surfaceMode_ == mode && surfaceArg_ == arg && surfaceFrontLens_ == frontLens && surfaceLandscape_ == landscape) {
        return;
    }
    surfaceMode_ = mode;
    surfaceArg_ = arg;
    surfaceFrontLens_ = frontLens;
    surfaceLandscape_ = landscape;
    if (core_.hal_.host.set_surface_mode != nullptr) {
        core_.hal_.host.set_surface_mode(core_.hal_.user_ctx, mode, arg.c_str(), frontLens, landscape);
    }
}

void NokiaOsRuntime::syncSurfaceModeForCurrentScreen() {
    if (core_.lifecycleState() == OsLifecycleState::BOOTING) {
        if (sc_.bootModePref != 1 && core_.hal_.host.request_action != nullptr &&
            core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_HAS_BOOT_VIDEO, "", "")) {
            bootVideoActive_ = true;
            setSurfaceMode(NOKIA_HOST_SURFACE_BOOT_VIDEO, "", false, false);
        } else {
            bootVideoActive_ = false;
            setSurfaceMode(NOKIA_HOST_SURFACE_NONE);
        }
        return;
    }
    bootVideoActive_ = false;
    if (core_.lifecycleState() != OsLifecycleState::READY || alarmRinging_ || phoneLocked_ || keypadLocked_ || input_.isOpen() || activeCallStatus_ != "ENDED") {
        setSurfaceMode(NOKIA_HOST_SURFACE_NONE);
        return;
    }
    const auto sid = core_.uiEngine_.currentScreenId();
    if (sid == NokiaUiScreenId::CAMERA_APP) {
        const auto cam = core_.cameraService_.state();
        setSurfaceMode(NOKIA_HOST_SURFACE_CAMERA_STILL, "", cam.frontLens, false);
    } else if (sid == NokiaUiScreenId::VIDEO_RECORDER) {
        const auto cam = core_.cameraService_.state();
        setSurfaceMode(NOKIA_HOST_SURFACE_CAMERA_VIDEO, "", cam.frontLens, false);
    } else if (sid == NokiaUiScreenId::VIDEO_PLAYER) {
        const auto track = core_.mediaService_.currentVideoTrack();
        setSurfaceMode(NOKIA_HOST_SURFACE_VIDEO_PLAYER, track.path, false, mf_.videoLandscape);
    } else if (sid == NokiaUiScreenId::WEB_BROWSER_VIEW) {
        const bool wasBrowser = (surfaceMode_ == NOKIA_HOST_SURFACE_BROWSER_WEBVIEW);
        setSurfaceMode(NOKIA_HOST_SURFACE_BROWSER_WEBVIEW, oaw_.browserUrl, false, false);
        if (!wasBrowser) {
            syncBrowserSettingsToHost();
        }
    } else {
        setSurfaceMode(NOKIA_HOST_SURFACE_NONE);
    }
}

void NokiaOsRuntime::popBackAndSync() {
    const auto leaving = core_.uiEngine_.currentScreenId();
    if (leaving == NokiaUiScreenId::CAMERA_APP || leaving == NokiaUiScreenId::VIDEO_RECORDER) {
        if (core_.cameraService_.state().recording) {
            if (core_.cameraStopRecording()) {
                finalizeStoppedVideoClip(lastTickMs_);
            }
        }
        core_.cameraClose();
        mf_.cameraCountdownSec = 0;
        mf_.cameraRecStartMs = 0;
        mf_.cameraRecAccumMs = 0;
        mf_.cameraRecActivePath.clear();
        mf_.cameraRecActiveName.clear();
    } else if (leaving == NokiaUiScreenId::VIDEO_PLAYER) {
        core_.videoStop();
    } else if (leaving == NokiaUiScreenId::SLIDESHOW) {
        mf_.slideshowActive = false;
    } else if (leaving == NokiaUiScreenId::VOICE_RECORDER && (mf_.voiceRecState == 1 || mf_.voiceRecState == 2)) {
        if (core_.hal_.audio.rec_stop != nullptr) {
            (void)core_.hal_.audio.rec_stop(core_.hal_.user_ctx);
        }
        if (!mf_.voiceActivePath.empty()) {
            std::remove(mf_.voiceActivePath.c_str());
        }
        mf_.voiceRecState = 0;
        mf_.voiceRecStartMs = 0;
        mf_.voiceRecAccumMs = 0;
        mf_.voiceRecBars = 0;
        mf_.voiceActivePath.clear();
    }
    core_.uiEngine_.popBack();
    syncSurfaceModeForCurrentScreen();
}

void NokiaOsRuntime::popToStandbyAndSync() {
    const auto leaving = core_.uiEngine_.currentScreenId();
    if (leaving == NokiaUiScreenId::CAMERA_APP || leaving == NokiaUiScreenId::VIDEO_RECORDER) {
        if (core_.cameraService_.state().recording) {
            if (core_.cameraStopRecording()) {
                finalizeStoppedVideoClip(lastTickMs_);
            }
        }
        core_.cameraClose();
        mf_.cameraCountdownSec = 0;
        mf_.cameraRecStartMs = 0;
        mf_.cameraRecAccumMs = 0;
        mf_.cameraRecActivePath.clear();
        mf_.cameraRecActiveName.clear();
    } else if (leaving == NokiaUiScreenId::VIDEO_PLAYER) {
        core_.videoStop();
    } else if (leaving == NokiaUiScreenId::VOICE_RECORDER && (mf_.voiceRecState == 1 || mf_.voiceRecState == 2)) {
        if (core_.hal_.audio.rec_stop != nullptr) {
            (void)core_.hal_.audio.rec_stop(core_.hal_.user_ctx);
        }
        if (!mf_.voiceActivePath.empty()) {
            std::remove(mf_.voiceActivePath.c_str());
        }
        mf_.voiceRecState = 0;
        mf_.voiceRecStartMs = 0;
        mf_.voiceRecAccumMs = 0;
        mf_.voiceRecBars = 0;
        mf_.voiceActivePath.clear();
    }
    mf_.slideshowActive = false;
    core_.uiEngine_.popToStandby();
    syncSurfaceModeForCurrentScreen();
}

void NokiaOsRuntime::setKeypadLocked(bool locked) {
    keypadLocked_ = locked;
    unlockArmed_ = false;
    unlockArmUntilMs_ = 0;
    keyguardEmergencyBuf_.clear();
    keyguardEmergencyUntilMs_ = 0;
    syncSurfaceModeForCurrentScreen();
}

void NokiaOsRuntime::setPhoneLocked(bool locked) {
    phoneLocked_ = locked;
    phoneLockBuf_.clear();
    phoneLockError_.clear();
    if (locked) {
        sheet_ = ActiveSheet::NONE;
        core_.uiEngine_.closeContextMenu();
    }
    syncSurfaceModeForCurrentScreen();
}

void NokiaOsRuntime::showToast(const std::string& message, uint64_t nowMs) {
    toastText_ = message;
    const uint64_t baseMs = (nowMs > 0) ? nowMs : (lastTickMs_ > 0 ? lastTickMs_ : core_.halMonotonicMs());
    toastUntilMs_ = baseMs + 2200ULL;
}

void NokiaOsRuntime::openTextInput(const TextInputConfig& cfg, std::function<void(const std::string&)> onCommit) {
    TextInputConfig resolved = cfg;
    if (resolved.langCode.empty()) {
        resolved.langCode = core_.settingsService_.state().languageCode;
    }
    input_.open(resolved, std::move(onCommit));
    if (sheet_ != ActiveSheet::NONE) {
        sheet_ = ActiveSheet::NONE;
        core_.uiEngine_.closeContextMenu();
        core_.uiEngine_.closeDialog();
    }
    syncSurfaceModeForCurrentScreen();
}

void NokiaOsRuntime::openConfirmDialog(const std::string& title, const std::string& message, std::function<void()> onConfirm) {
    const bool hasConfirm = static_cast<bool>(onConfirm);
    sheet_ = ActiveSheet::CONFIRM_DIALOG;
    dialogMessage_ = message;
    onDialogConfirm_ = std::move(onConfirm);
    core_.uiEngine_.openDialog(hasConfirm, false, title);
}

void NokiaOsRuntime::openContextOptions(std::vector<std::string> labels, std::function<void(int32_t)> onSelect) {
    if (labels.empty()) return;
    contextOptionLabels_ = std::move(labels);
    onContextOption_ = std::move(onSelect);
    sheet_ = ActiveSheet::SCREEN_CONTEXT;
    core_.uiEngine_.openContextMenu(static_cast<int32_t>(contextOptionLabels_.size()), 0);
}

void NokiaOsRuntime::submitPickedFile(const std::string& path, const std::string& name, const std::string& mime, int32_t sizeKb) {
    const auto target = pendingPickTarget_;
    pendingPickTarget_ = PendingPickTarget::NONE;
    if (path.empty()) return;

    if (target == PendingPickTarget::MESSAGE_ATTACHMENT) {
        cm_.composeAttPath = path;
        cm_.composeAttName = name.empty() ? "attachment" : name;
        cm_.composeAttMime = mime.empty() ? "application/octet-stream" : mime;
        cm_.composeAttSizeKb = std::max<int32_t>(1, sizeKb);
        if (cm_.composeType == "SMS") cm_.composeType = "MMS";
        showToast("Attached: " + cm_.composeAttName);
    } else if (target == PendingPickTarget::J2ME_JAR_IMPORT) {
        uint64_t jarBytes = 0;
        const auto st = NokiaOsCore::fsValidateJarFile(path, &jarBytes);
        if (st == JarValidationStatus::TOO_LARGE) {
            showToast("JAR exceeds 32 MB limit");
            return;
        }
        DbJ2meApp app;
        app.id = "jar_" + std::to_string(core_.halMonotonicMs());
        app.name = name.empty() ? "MIDlet App" : name;
        app.vendor = "User JAR";
        app.version = "1.0.0";
        app.jarName = path;
        app.sizeKb = std::max<int32_t>(1, sizeKb > 0 ? sizeKb : static_cast<int32_t>(jarBytes / 1024ULL));
        app.description = "Installed Java ME MIDP 2.0 application";
        app.midletClass = "MainMidlet";
        app.category = "Apps";
        app.isBuiltIn = false;
        app.isInstalled = true;
        core_.db_.saveJ2meApp(app);
        showToast("Installed: " + app.name);
    } else if (target == PendingPickTarget::WALLPAPER_FILE) {
        core_.themeService_.setActiveWallpaper(path);
        if (core_.db_.isOpen()) core_.db_.setSetting("wallpaper_id", path);
        showToast("Wallpaper updated");
    }
}

void NokiaOsRuntime::updateHostSurfaceStatus(int32_t mediaState, uint64_t posMs, uint64_t durMs, const std::string& error) {
    if (error == "boot_video_done" && core_.lifecycleState() == OsLifecycleState::BOOTING) {
        bootVideoActive_ = false;
        core_.markBootHealthy();
        core_.uiEngine_.resetToStandby();
        if (sc_.phoneLockEnabled) {
            setPhoneLocked(true);
        }
        lastActivityMs_ = lastTickMs_;
        syncSurfaceModeForCurrentScreen();
        return;
    }
    NokiaMediaState ms = NOKIA_MEDIA_IDLE;
    switch (mediaState) {
        case 1: ms = NOKIA_MEDIA_PLAYING; break;
        case 2: ms = NOKIA_MEDIA_PAUSED; break;
        case 3: ms = NOKIA_MEDIA_STOPPED; break;
        case 4: ms = NOKIA_MEDIA_ERROR; break;
        default: break;
    }
    const auto sid = core_.uiEngine_.currentScreenId();
    if (sid == NokiaUiScreenId::VIDEO_PLAYER) {
        core_.videoSyncState(ms, posMs, durMs, error);
        mf_.videoPreparing = (ms == NOKIA_MEDIA_IDLE && error.empty());
        mf_.videoError = error;
    } else if (sid == NokiaUiScreenId::CAMERA_APP || sid == NokiaUiScreenId::VIDEO_RECORDER) {
        if (ms == NOKIA_MEDIA_ERROR && !error.empty()) {
            showToast(error);
        }
        return;
    } else if (sid == NokiaUiScreenId::MUSIC_PLAYER ||
               core_.mediaService_.activeKind() == NOKIA_MEDIA_AUDIO) {
        core_.musicSyncState(ms, posMs, durMs, error);
        if (ms == NOKIA_MEDIA_STOPPED) {
            const int32_t nextIdx = core_.musicNextIndexOnComplete(core_.halMonotonicMs());
            if (nextIdx >= 0) {
                (void)core_.musicSelectTrack(nextIdx);
                const auto tr = core_.mediaService_.currentAudioTrack();
                if (!tr.path.empty() && core_.musicOpen(tr.id, tr.path, tr.name, nextIdx)) {
                    (void)core_.musicPlay();
                }
            }
        }
    }
}

void NokiaOsRuntime::onBrowserNavigationEvent(const std::string& url, const std::string& title, int32_t progressPct) {
    if (!url.empty()) {
        oaw_.browserUrl = url;
        if (surfaceMode_ == NOKIA_HOST_SURFACE_BROWSER_WEBVIEW) {
            surfaceArg_ = url;
        }
        if (oaw_.browserActiveTab >= 0 && oaw_.browserActiveTab < static_cast<int32_t>(oaw_.browserTabs.size())) {
            oaw_.browserTabs[static_cast<size_t>(oaw_.browserActiveTab)].second = url;
        }
    }
    if (!title.empty()) {
        oaw_.browserTitle = title;
        if (oaw_.browserActiveTab >= 0 && oaw_.browserActiveTab < static_cast<int32_t>(oaw_.browserTabs.size())) {
            oaw_.browserTabs[static_cast<size_t>(oaw_.browserActiveTab)].first = title;
        }
    }
    oaw_.browserProgressPct = std::clamp(progressPct, 0, 100);
    if (progressPct >= 100 && !url.empty() && core_.db_.isOpen()) {
        DbBookmark hist;
        hist.title = title.empty() ? url : title;
        hist.url = url;
        hist.folder = "History";
        hist.createdAt = static_cast<int64_t>(core_.halMonotonicMs());
        core_.db_.insertBookmark(hist);
    }
}

void NokiaOsRuntime::emitFeedbackForKey(NokiaKeyCode code) {
    if (code == NOKIA_KEY_NONE) return;
    const auto prof = NokiaProfileService::defaultsFor(activeProfileId_);
    int32_t keypadLevel = prof.keypadToneLevel;
    bool vibratingAlert = prof.vibratingAlert;
    if (core_.db_.isOpen()) {
        const std::string pfx = "prof_" + activeProfileId_ + "_";
        const std::string lvlStr = core_.db_.getSetting(pfx + "keypad_lvl", "");
        if (!lvlStr.empty()) {
            try {
                keypadLevel = std::clamp(std::stoi(lvlStr), 0, 3);
            } catch (...) {}
        }
        const std::string vibStr = core_.db_.getSetting(pfx + "vibrate", "");
        if (!vibStr.empty()) {
            vibratingAlert = (vibStr == "1" || vibStr == "true");
        }
    }
    if (keypadLevel > 0) {
        const char ch = dialKeyChar(code, false);
        const char* toneTag = "nav";
        char singleBuf[2] = {0, 0};
        if (ch >= '0' && ch <= '9') {
            singleBuf[0] = ch;
            toneTag = singleBuf;
        } else if (ch == '*') {
            toneTag = "*";
        } else if (ch == '#') {
            toneTag = "#";
        }
        const std::string lvlArg = std::to_string(keypadLevel);
        const bool handled = (core_.hal_.host.request_action != nullptr) &&
            core_.hal_.host.request_action(
                core_.hal_.user_ctx,
                NOKIA_HOST_ACT_PLAY_KEY_TONE,
                toneTag,
                lvlArg.c_str()
            );
        if (!handled) {
            core_.playBeep(940u, static_cast<uint32_t>(12 + keypadLevel * 4));
        }
    }
    if (vibratingAlert) {
        core_.vibrate(14u);
    }
}

void NokiaOsRuntime::syncProfileEffects() {
    if (core_.db_.isOpen()) {
        core_.db_.setSetting("active_profile", activeProfileId_);
    }
}

int32_t NokiaOsRuntime::resolvedCallSimSlot() const {
    const auto& st = core_.settingsService_.state();
    if (st.dualSimMode == "SIM 1 only") return 0;
    if (st.dualSimMode == "SIM 2 only") return 1;
    if (st.defaultCallSim == "SIM 2") return 1;
    if (st.defaultCallSim == "SIM 1") return 0;
    if (core_.hal_.telephony.get_sim_info != nullptr) {
        const auto s0 = core_.hal_.telephony.get_sim_info(core_.hal_.user_ctx, 0);
        if (s0.status == NOKIA_HAL_SIM_READY) return 0;
        const auto s1 = core_.hal_.telephony.get_sim_info(core_.hal_.user_ctx, 1);
        if (s1.status == NOKIA_HAL_SIM_READY) return 1;
    }
    return 0;
}

int32_t NokiaOsRuntime::resolvedSmsSimSlot() const {
    const auto& st = core_.settingsService_.state();
    if (st.dualSimMode == "SIM 1 only") return 0;
    if (st.dualSimMode == "SIM 2 only") return 1;
    if (st.defaultSmsSim == "SIM 2") return 1;
    if (st.defaultSmsSim == "SIM 1") return 0;
    if (core_.hal_.telephony.get_sim_info != nullptr) {
        const auto s0 = core_.hal_.telephony.get_sim_info(core_.hal_.user_ctx, 0);
        if (s0.status == NOKIA_HAL_SIM_READY) return 0;
        const auto s1 = core_.hal_.telephony.get_sim_info(core_.hal_.user_ctx, 1);
        if (s1.status == NOKIA_HAL_SIM_READY) return 1;
    }
    return 0;
}

std::string NokiaOsRuntime::formattedClock() const {
    uint64_t epochMs = 0;
    if (core_.hal_.timer.epoch_ms != nullptr) {
        epochMs = core_.hal_.timer.epoch_ms(core_.hal_.user_ctx);
    }
    if (epochMs == 0) return "12:00";
    const time_t sec = static_cast<time_t>(epochMs / 1000ULL);
    std::tm tmBuf{};
#if defined(_WIN32)
    localtime_s(&tmBuf, &sec);
#else
    localtime_r(&sec, &tmBuf);
#endif
    return NokiaSettingsService::formatTimeHm(tmBuf.tm_hour, tmBuf.tm_min, core_.settingsService_.state().time24h);
}

std::string NokiaOsRuntime::formattedDate() const {
    uint64_t epochMs = 0;
    if (core_.hal_.timer.epoch_ms != nullptr) {
        epochMs = core_.hal_.timer.epoch_ms(core_.hal_.user_ctx);
    }
    if (epochMs == 0) return "01.01.2026";
    const time_t sec = static_cast<time_t>(epochMs / 1000ULL);
    std::tm tmBuf{};
#if defined(_WIN32)
    localtime_s(&tmBuf, &sec);
#else
    localtime_r(&sec, &tmBuf);
#endif
    const int day = tmBuf.tm_mday;
    const int mon = tmBuf.tm_mon + 1;
    const int yr = tmBuf.tm_year + 1900;
    char buf[32]{};
    const std::string fmt = core_.settingsService_.state().dateFormat;
    if (fmt == "yyyy-MM-dd") {
        std::snprintf(buf, sizeof(buf), "%04d-%02d-%02d", yr, mon, day);
    } else if (fmt == "MM/dd/yyyy") {
        std::snprintf(buf, sizeof(buf), "%02d/%02d/%04d", mon, day, yr);
    } else {
        std::snprintf(buf, sizeof(buf), "%02d.%02d.%04d", day, mon, yr);
    }
    return std::string(buf);
}

int32_t NokiaOsRuntime::signalBars() const {
    if (flightMode_) return 0;
    if (core_.hal_.telephony.get_sim_info != nullptr) {
        const int32_t slot = resolvedCallSimSlot();
        const auto sim = core_.hal_.telephony.get_sim_info(core_.hal_.user_ctx, slot);
        if (sim.status == NOKIA_HAL_SIM_READY) {
            return std::clamp<int32_t>(sim.signal_bars, 0, 5);
        }
        return 0;
    }
    return 4;
}

std::string NokiaOsRuntime::operatorName() const {
    if (flightMode_) return "Flight mode";
    if (core_.hal_.telephony.get_sim_info != nullptr) {
        const int32_t slot = resolvedCallSimSlot();
        const auto sim = core_.hal_.telephony.get_sim_info(core_.hal_.user_ctx, slot);
        if (sim.status == NOKIA_HAL_SIM_READY && sim.carrier[0] != '\0') {
            return std::string(sim.carrier);
        }
        if (sim.status == NOKIA_HAL_SIM_ABSENT) return "Insert SIM";
        if (sim.status == NOKIA_HAL_SIM_PIN_LOCKED) return "SIM locked";
        if (sim.status == NOKIA_HAL_SIM_PUK_LOCKED) return "SIM PUK locked";
    }
    return "NOKIA";
}

std::string NokiaOsRuntime::readHalImei() const {
    if (core_.hal_.telephony.get_imei != nullptr) {
        char buf[32]{};
        if (core_.hal_.telephony.get_imei(core_.hal_.user_ctx, buf, sizeof(buf))) {
            buf[sizeof(buf) - 1] = '\0';
            const std::string imei(buf);
            if (imei.size() >= 14u && imei.size() <= 17u &&
                std::all_of(imei.begin(), imei.end(), [](unsigned char ch) { return ch >= '0' && ch <= '9'; })) {
                return imei;
            }
        }
    }
    return "Unavailable";
}

void NokiaOsRuntime::showImeiDialog() {
    openConfirmDialog("Serial No.", std::string("IMEI: ") + readHalImei() + "\nOS: " + OS_NAME, nullptr);
}

void NokiaOsRuntime::checkDueAlarms(uint64_t /*nowMs*/) {
    if (alarmRinging_ || !core_.db_.isOpen()) return;
    if (core_.hal_.timer.epoch_ms == nullptr) return;
    const uint64_t epochMs = core_.hal_.timer.epoch_ms(core_.hal_.user_ctx);
    if (epochMs == 0) return;
    const int64_t epochMin = static_cast<int64_t>(epochMs / 60000ULL);
    const time_t sec = static_cast<time_t>(epochMs / 1000ULL);
    std::tm tmBuf{};
#if defined(_WIN32)
    localtime_s(&tmBuf, &sec);
#else
    localtime_r(&sec, &tmBuf);
#endif
    static constexpr const char* kWeekdays[7] = {
        "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"
    };
    const std::string weekday = kWeekdays[std::clamp(tmBuf.tm_wday, 0, 6)];

    auto format12h = [](int32_t h24, int32_t m) -> std::string {
        const bool pm = (h24 >= 12);
        int32_t h12 = h24 % 12;
        if (h12 == 0) h12 = 12;
        char b[16]{};
        std::snprintf(b, sizeof(b), "%02d:%02d %s", h12, std::clamp(m, 0, 59), pm ? "PM" : "AM");
        return std::string(b);
    };

    if (snoozeActive_ && epochMin >= snoozeTargetEpochMin_) {
        snoozeActive_ = false;
        alarmRinging_ = true;
        ringingAlarmLabel_ = snoozeLabel_.empty() ? "Alarm" : snoozeLabel_;
        ringingAlarmTime_ = format12h(tmBuf.tm_hour, tmBuf.tm_min);
        ringingAlarmWeekday_ = weekday;
        ringingAlarmSnoozeMin_ = (snoozeMin_ > 0) ? snoozeMin_ : 5;
        ringingAlarmRingtone_ = snoozeRingtone_.empty() ? "Beep" : snoozeRingtone_;
        ringingAlarmVibrate_ = snoozeVibrate_;
        if (core_.lifecycleState() == OsLifecycleState::SLEEP) {
            core_.setLifecycleState(OsLifecycleState::READY);
            if (core_.hal_.power.set_power_mode != nullptr) {
                core_.hal_.power.set_power_mode(core_.hal_.user_ctx, NOKIA_HW_POWER_ACTIVE);
            }
        }
        syncSurfaceModeForCurrentScreen();
        if (core_.hal_.host.request_action != nullptr) {
            core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PLAY_RINGTONE, ringingAlarmRingtone_.c_str(), "alarm");
        }
        if (ringingAlarmVibrate_) core_.vibrate(400u);
        return;
    }

    char hm[8]{};
    std::snprintf(hm, sizeof(hm), "%02d:%02d", tmBuf.tm_hour, tmBuf.tm_min);
    const std::string curHm(hm);
    if (curHm == lastTriggeredHm_) return;

    const int32_t todayBit = (1 << std::clamp(tmBuf.tm_wday, 0, 6));
    const auto alarms = core_.db_.listAlarms();
    for (const auto& al : alarms) {
        if (!al.isEnabled || al.timeHm != curHm) continue;
        const bool isOnce = (al.repeatDaysMask == 0 && !al.repeatDaily);
        const bool matchesDay = al.repeatDaily || al.repeatDaysMask == 0 || ((al.repeatDaysMask & todayBit) != 0);
        if (!matchesDay) continue;

        alarmRinging_ = true;
        ringingAlarmLabel_ = al.label.empty() ? "Alarm" : al.label;
        ringingAlarmTime_ = format12h(tmBuf.tm_hour, tmBuf.tm_min);
        ringingAlarmWeekday_ = weekday;
        ringingAlarmRingtone_ = al.ringtone.empty() ? "Beep" : al.ringtone;
        ringingAlarmVibrate_ = al.vibrate;
        const std::string snzStr = core_.db_.getSetting("alarm_snooze_" + std::to_string(al.id), "5");
        int32_t snzVal = 5;
        try { snzVal = std::stoi(snzStr); } catch (...) {}
        ringingAlarmSnoozeMin_ = (snzVal == 0 || snzVal == 5 || snzVal == 10 || snzVal == 15) ? snzVal : 5;
        lastTriggeredHm_ = curHm;
        if (isOnce) {
            DbAlarm copy = al;
            copy.isEnabled = false;
            core_.db_.saveAlarm(copy);
        }
        if (core_.lifecycleState() == OsLifecycleState::SLEEP) {
            core_.setLifecycleState(OsLifecycleState::READY);
            if (core_.hal_.power.set_power_mode != nullptr) {
                core_.hal_.power.set_power_mode(core_.hal_.user_ctx, NOKIA_HW_POWER_ACTIVE);
            }
        }
        syncSurfaceModeForCurrentScreen();
        if (core_.hal_.host.request_action != nullptr) {
            core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PLAY_RINGTONE, ringingAlarmRingtone_.c_str(), "alarm");
        }
        if (al.vibrate) core_.vibrate(400u);
        break;
    }
}

void NokiaOsRuntime::tick(uint64_t nowMs) {
    lastTickMs_ = nowMs;

    if (core_.lifecycleState() == OsLifecycleState::BOOTING) {
        if (bootStartMs_ == 0 || nowMs < bootStartMs_) bootStartMs_ = nowMs;
        const uint64_t waitMs = bootVideoActive_ ? 8000ULL : bootDurationMs();
        if (nowMs >= bootStartMs_ + waitMs) {
            bootVideoActive_ = false;
            core_.markBootHealthy();
            core_.uiEngine_.resetToStandby();
            if (sc_.phoneLockEnabled) {
                setPhoneLocked(true);
            }
            lastActivityMs_ = nowMs;
            syncSurfaceModeForCurrentScreen();
        }
        return;
    }

    if (core_.lifecycleState() == OsLifecycleState::POWER_OFF) {
        return;
    }

    if (unlockArmed_ && nowMs >= unlockArmUntilMs_) {
        unlockArmed_ = false;
    }
    if (!keyguardEmergencyBuf_.empty() && nowMs >= keyguardEmergencyUntilMs_) {
        keyguardEmergencyBuf_.clear();
        keyguardEmergencyUntilMs_ = 0;
    }
    if (!toastText_.empty() && nowMs >= toastUntilMs_) {
        toastText_.clear();
    }

    if (input_.isOpen()) {
        input_.tick(nowMs);
    }

    if (core_.lifecycleState() == OsLifecycleState::SLEEP) {
        checkDueAlarms(nowMs);
        tickMediaFiles(nowMs);
        tickOrgAppsWeb(nowMs);
        return;
    }

    if (core_.lifecycleState() == OsLifecycleState::READY) {
        checkDueAlarms(nowMs);
        tickMediaFiles(nowMs);
        tickOrgAppsWeb(nowMs);

        const bool canIdleLock =
            surfaceMode_ == NOKIA_HOST_SURFACE_NONE &&
            !input_.isOpen() &&
            !alarmRinging_ &&
            activeCallStatus_ == "ENDED" &&
            !oaw_.timerRunning &&
            !oaw_.swRunning &&
            mf_.voiceRecState != 1 &&
            !core_.cameraService_.state().recording &&
            lastActivityMs_ > 0;

        if (canIdleLock && autoKeyguardSec_ > 0 && !keypadLocked_ && !phoneLocked_ &&
            nowMs >= lastActivityMs_ + static_cast<uint64_t>(autoKeyguardSec_) * 1000ULL) {
            setKeypadLocked(true);
        }

        if (canIdleLock &&
            nowMs >= lastActivityMs_ + static_cast<uint64_t>(screenTimeoutSec_) * 1000ULL) {
            core_.setLifecycleState(OsLifecycleState::SLEEP);
            if (core_.hal_.power.set_power_mode != nullptr) {
                core_.hal_.power.set_power_mode(
                    core_.hal_.user_ctx,
                    alwaysOnClock_ ? NOKIA_HW_POWER_DIM : NOKIA_HW_POWER_SLEEP
                );
            }
        }
    }
}

void NokiaOsRuntime::onKey(NokiaKeyCode code, bool isLongPress, int32_t repeatCount, bool isRelease, uint64_t nowMs) {
    if (isRelease || code == NOKIA_KEY_NONE) {
        return;
    }
    core_.pushKey(code, true);
    lastActivityMs_ = nowMs;

    const auto state = core_.lifecycleState();

    // Wake from Power Off
    if (state == OsLifecycleState::POWER_OFF) {
        if (code == NOKIA_KEY_END && isLongPress) {
            clearVolatileMemory();
            loadSettingsFromDb();
            phoneLocked_ = sc_.phoneLockEnabled;
            bootStartMs_ = nowMs;
            core_.beginBoot(NokiaBootMode::NORMAL);
            syncSurfaceModeForCurrentScreen();
        }
        return;
    }

    // Boot sequence shortcut to Recovery (UP or * during boot)
    if (state == OsLifecycleState::BOOTING) {
        if (code == NOKIA_KEY_STAR || code == NOKIA_KEY_UP) {
            core_.beginBoot(NokiaBootMode::RECOVERY);
            recoveryIndex_ = 0;
        }
        return;
    }

    // Wake from Sleep / Always-On Display
    if (state == OsLifecycleState::SLEEP) {
        core_.setLifecycleState(OsLifecycleState::READY);
        if (core_.hal_.power.set_power_mode != nullptr) {
            core_.hal_.power.set_power_mode(core_.hal_.user_ctx, NOKIA_HW_POWER_ACTIVE);
        }
        emitFeedbackForKey(code);
        syncSurfaceModeForCurrentScreen();
        return;
    }

    emitFeedbackForKey(code);

    if (state == OsLifecycleState::RECOVERY || state == OsLifecycleState::CRASH_RECOVERY) {
        handleRecoveryKey(code);
        return;
    }

    if (alarmRinging_) {
        handleAlarmRingingKey(code, nowMs);
        return;
    }

    // Global long-press END -> Power Options sheet
    if (code == NOKIA_KEY_END && isLongPress) {
        if (sheet_ == ActiveSheet::POWER_OPTIONS) {
            sheet_ = ActiveSheet::NONE;
            core_.uiEngine_.closeContextMenu();
            return;
        }
        if (phoneLocked_) {
            powerOptionLabels_ = {
                "Power off",
                "Restart"
            };
        } else {
            powerOptionLabels_ = {
                "Power off",
                "Restart",
                (activeProfileId_ == "silent") ? "Activate General" : "Activate Silent",
                keypadLocked_ ? "Unlock keypad" : "Lock keypad",
                flightMode_ ? "Flight mode: Off" : "Flight mode: On"
            };
            if (sc_.phoneLockEnabled) {
                powerOptionLabels_.push_back("Lock phone");
            }
        }
        sheet_ = ActiveSheet::POWER_OPTIONS;
        core_.uiEngine_.openContextMenu(static_cast<int32_t>(powerOptionLabels_.size()), 0);
        return;
    }

    if (sheet_ == ActiveSheet::POWER_OPTIONS) {
        handlePowerOptionsKey(code, nowMs);
        return;
    }
    if (sheet_ == ActiveSheet::CONFIRM_DIALOG) {
        handleConfirmDialogKey(code);
        return;
    }

    if (activeCallStatus_ != "ENDED") {
        handleActiveCallKey(code, nowMs);
        return;
    }

    if (phoneLocked_) {
        handlePhoneLockKey(code, isLongPress, nowMs);
        return;
    }

    if (keypadLocked_) {
        handleKeyguardKey(code, isLongPress, nowMs);
        return;
    }

    if (input_.isOpen()) {
        const auto outcome = input_.handleKey(code, isLongPress, repeatCount, nowMs);
        if (input_.isOptionsMenuOpen()) {
            const auto opts = input_.optionLabels();
            core_.uiEngine_.openContextMenu(static_cast<int32_t>(opts.size()), input_.optionsIndex());
        } else if (core_.uiEngine_.activeOverlay() == NokiaUiOverlayType::CONTEXT_MENU) {
            core_.uiEngine_.closeContextMenu();
        }
        if (!input_.isOpen()) {
            syncSurfaceModeForCurrentScreen();
        }
        if (outcome != InputKeyOutcome::NONE) {
            return;
        }
    }

    handleScreenKey(code, isLongPress, nowMs);
}

void NokiaOsRuntime::handleRecoveryKey(NokiaKeyCode code) {
    const int32_t count = static_cast<int32_t>(recoveryOptions().size());
    if (sheet_ == ActiveSheet::CONFIRM_DIALOG) {
        handleConfirmDialogKey(code);
        return;
    }
    switch (code) {
        case NOKIA_KEY_UP:
            recoveryIndex_ = (recoveryIndex_ - 1 + count) % count;
            break;
        case NOKIA_KEY_DOWN:
            recoveryIndex_ = (recoveryIndex_ + 1) % count;
            break;
        case NOKIA_KEY_SELECT:
        case NOKIA_KEY_SOFT_LEFT:
            switch (recoveryIndex_) {
                case 0:
                    clearVolatileMemory();
                    loadSettingsFromDb();
                    phoneLocked_ = sc_.phoneLockEnabled;
                    core_.beginBoot(NokiaBootMode::FAST_BOOT);
                    core_.markBootHealthy();
                    syncSurfaceModeForCurrentScreen();
                    break;
                case 1:
                    clearVolatileMemory();
                    loadSettingsFromDb();
                    phoneLocked_ = sc_.phoneLockEnabled;
                    core_.beginBoot(NokiaBootMode::FAST_BOOT);
                    core_.markBootHealthy();
                    syncSurfaceModeForCurrentScreen();
                    showToast("Sessions cleared");
                    break;
                case 2:
                    core_.db_.resetFactorySettings();
                    clearVolatileMemory();
                    loadSettingsFromDb();
                    phoneLocked_ = sc_.phoneLockEnabled;
                    core_.beginBoot(NokiaBootMode::FAST_BOOT);
                    core_.markBootHealthy();
                    syncSurfaceModeForCurrentScreen();
                    showToast("Settings reset");
                    break;
                case 3:
                    openConfirmDialog("Wipe all data", "Erase all contacts, messages & files?", [this]() {
                        core_.db_.resetFactoryAll();
                        clearVolatileMemory();
                        loadSettingsFromDb();
                        phoneLocked_ = sc_.phoneLockEnabled;
                        core_.beginBoot(NokiaBootMode::FAST_BOOT);
                        core_.markBootHealthy();
                        syncSurfaceModeForCurrentScreen();
                        showToast("Factory reset done");
                    });
                    break;
                case 4:
                    clearVolatileMemory();
                    core_.shutdownCleanly();
                    break;
                default:
                    break;
            }
            break;
        case NOKIA_KEY_END:
            clearVolatileMemory();
            core_.shutdownCleanly();
            break;
        default:
            break;
    }
}

void NokiaOsRuntime::handlePowerOptionsKey(NokiaKeyCode code, uint64_t nowMs) {
    const auto res = core_.uiEngine_.handleOverlayKey(toUiKey(code));
    if (res.type == NokiaUiActionType::DISMISS_OVERLAY || res.type == NokiaUiActionType::GO_STANDBY) {
        sheet_ = ActiveSheet::NONE;
        return;
    }
    if (res.type == NokiaUiActionType::SELECT_CONTEXT_OPTION) {
        sheet_ = ActiveSheet::NONE;
        switch (res.selectedIndex) {
            case 0:
                clearVolatileMemory();
                core_.shutdownCleanly();
                break;
            case 1:
                clearVolatileMemory();
                loadSettingsFromDb();
                phoneLocked_ = sc_.phoneLockEnabled;
                bootStartMs_ = nowMs;
                core_.beginBoot(sc_.bootModePref == 1 ? NokiaBootMode::FAST_BOOT : NokiaBootMode::NORMAL);
                syncSurfaceModeForCurrentScreen();
                break;
            case 2:
                activeProfileId_ = (activeProfileId_ == "silent") ? "general" : "silent";
                syncProfileEffects();
                showToast(activeProfileId_ == "silent" ? "Silent activated" : "General activated", nowMs);
                break;
            case 3:
                setKeypadLocked(!keypadLocked_);
                if (keypadLocked_) {
                    popToStandbyAndSync();
                }
                showToast(keypadLocked_ ? "Keypad locked" : "Keypad unlocked", nowMs);
                break;
            case 4:
                flightMode_ = !flightMode_;
                if (core_.db_.isOpen()) core_.db_.setSetting("flight_mode", flightMode_ ? "1" : "0");
                {
                    auto c = core_.connectivityService_.state();
                    c.flightMode = flightMode_;
                    if (flightMode_) {
                        if (c.bluetoothOn) (void)core_.btHwSetEnabled(false);
                        if (c.wifiEnabled) (void)core_.wifiHwSetEnabled(false);
                        if (c.hotspotOn) (void)core_.hotspotHwSetEnabled(false, c.hotspotSsid, sc_.hotspotPassword, c.hotspotSecurity);
                        c.wifiEnabled = false;
                        c.bluetoothOn = false;
                        c.hotspotOn = false;
                        c.mobileDataEnabled = false;
                    }
                    core_.connectivityService_.syncState(c);
                }
                showToast(flightMode_ ? "Flight mode on" : "Flight mode off", nowMs);
                break;
            case 5:
                setPhoneLocked(true);
                popToStandbyAndSync();
                showToast("Phone locked", nowMs);
                break;
            default:
                break;
        }
    }
}

void NokiaOsRuntime::handleConfirmDialogKey(NokiaKeyCode code) {
    const auto res = core_.uiEngine_.handleOverlayKey(toUiKey(code));
    if (res.type == NokiaUiActionType::CONFIRM_DIALOG) {
        sheet_ = ActiveSheet::NONE;
        auto fn = std::move(onDialogConfirm_);
        onDialogConfirm_ = nullptr;
        dialogMessage_.clear();
        if (fn) fn();
    } else if (res.type == NokiaUiActionType::DISMISS_OVERLAY) {
        sheet_ = ActiveSheet::NONE;
        onDialogConfirm_ = nullptr;
        dialogMessage_.clear();
    }
}

void NokiaOsRuntime::handleKeyguardKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs) {
    if (code == NOKIA_KEY_SOFT_LEFT) {
        keyguardEmergencyBuf_.clear();
        keyguardEmergencyUntilMs_ = 0;
        unlockArmed_ = true;
        unlockArmUntilMs_ = nowMs + 2800ULL;
        return;
    }
    if (code == NOKIA_KEY_STAR && unlockArmed_) {
        setKeypadLocked(false);
        showToast("Keypad unlocked", nowMs);
        return;
    }
    if (code == NOKIA_KEY_SOFT_RIGHT && !keyguardEmergencyBuf_.empty()) {
        keyguardEmergencyBuf_.pop_back();
        keyguardEmergencyUntilMs_ = keyguardEmergencyBuf_.empty() ? 0 : (nowMs + 6000ULL);
        return;
    }
    if (!isLongPress && code >= NOKIA_KEY_NUM_0 && code <= NOKIA_KEY_NUM_9) {
        unlockArmed_ = false;
        if (keyguardEmergencyBuf_.size() < 6u) {
            keyguardEmergencyBuf_.push_back(static_cast<char>('0' + (code - NOKIA_KEY_NUM_0)));
        }
        keyguardEmergencyUntilMs_ = nowMs + 6000ULL;
        return;
    }
    if (code == NOKIA_KEY_CALL) {
        if (!keyguardEmergencyBuf_.empty()) {
            const std::string em = keyguardEmergencyBuf_;
            keyguardEmergencyBuf_.clear();
            keyguardEmergencyUntilMs_ = 0;
            if (NokiaTelephonyService::isEmergencyNumber(em)) {
                setKeypadLocked(false);
                startCall(em, nowMs);
            } else {
                showToast("Emergency numbers only", nowMs);
            }
            return;
        }
        unlockArmed_ = true;
        unlockArmUntilMs_ = nowMs + 2800ULL;
    }
}

void NokiaOsRuntime::handlePhoneLockKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs) {
    if (code == NOKIA_KEY_SOFT_RIGHT) {
        if (!phoneLockBuf_.empty()) {
            phoneLockBuf_.pop_back();
            phoneLockError_.clear();
        }
        return;
    }
    if (!isLongPress && code >= NOKIA_KEY_NUM_0 && code <= NOKIA_KEY_NUM_9) {
        if (phoneLockBuf_.size() < 8u) {
            phoneLockBuf_.push_back(static_cast<char>('0' + (code - NOKIA_KEY_NUM_0)));
        }
        phoneLockError_.clear();
        return;
    }
    if (code == NOKIA_KEY_CALL) {
        if (!phoneLockBuf_.empty() && NokiaTelephonyService::isEmergencyNumber(phoneLockBuf_)) {
            const std::string em = phoneLockBuf_;
            phoneLockBuf_.clear();
            phoneLockError_.clear();
            startCall(em, nowMs);
        }
        return;
    }
    if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
        if (phoneLockBuf_ == sc_.accessPin) {
            setPhoneLocked(false);
            showToast("Phone unlocked", nowMs);
        } else {
            phoneLockBuf_.clear();
            phoneLockError_ = "Wrong security code";
            core_.playBeep(320u, 140u);
            core_.vibrate(120u);
        }
    }
}

void NokiaOsRuntime::handleAlarmRingingKey(NokiaKeyCode code, uint64_t nowMs) {
    if (code == NOKIA_KEY_SOFT_LEFT || code == NOKIA_KEY_SELECT) {
        const int32_t snz = (ringingAlarmSnoozeMin_ > 0) ? ringingAlarmSnoozeMin_ : 5;
        alarmRinging_ = false;
        if (core_.hal_.host.request_action != nullptr) {
            core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_STOP_RINGTONE, "", "");
        }
        if (core_.hal_.timer.epoch_ms != nullptr) {
            const uint64_t epochMs = core_.hal_.timer.epoch_ms(core_.hal_.user_ctx);
            if (epochMs > 0) {
                snoozeActive_ = true;
                snoozeTargetEpochMin_ = static_cast<int64_t>(epochMs / 60000ULL) + snz;
                snoozeLabel_ = ringingAlarmLabel_;
                snoozeMin_ = snz;
                snoozeRingtone_ = ringingAlarmRingtone_;
                snoozeVibrate_ = ringingAlarmVibrate_;
            }
        }
        syncSurfaceModeForCurrentScreen();
        showToast("Snoozed " + std::to_string(snz) + " min", nowMs);
    } else if (code == NOKIA_KEY_SOFT_RIGHT || code == NOKIA_KEY_END) {
        alarmRinging_ = false;
        snoozeActive_ = false;
        snoozeTargetEpochMin_ = 0;
        if (core_.hal_.host.request_action != nullptr) {
            core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_STOP_RINGTONE, "", "");
        }
        syncSurfaceModeForCurrentScreen();
        showToast("Alarm stopped", nowMs);
    }
}

void NokiaOsRuntime::startCall(const std::string& rawNumber, uint64_t nowMs) {
    const std::string num = NokiaTelephonyService::normalizePhoneNumber(rawNumber);
    if (num.empty()) return;
    const int32_t simSlot = resolvedCallSimSlot();
    activeCallSimSlot_ = simSlot + 1;

    const auto parsed = NokiaTelephonyService::parseMmiCommand(num);
    if (parsed.type == MmiCommandType::SHOW_IMEI) {
        showImeiDialog();
        return;
    }
    if (parsed.type != MmiCommandType::NONE) {
        if (flightMode_) {
            showToast("Flight mode active", nowMs);
            return;
        }
        if (parsed.type == MmiCommandType::CANCEL_ALL_DIVERTS) {
            bool ok = true;
            if (core_.hal_.telephony.set_call_divert != nullptr) {
                ok = core_.hal_.telephony.set_call_divert(core_.hal_.user_ctx, activeCallSimSlot_ - 1, 4, false, "");
            }
            if (ok) {
                sc_.divertAllCalls = false;
                sc_.divertWhenBusy = false;
                sc_.divertNoAnswer = false;
                sc_.divertUnreachable = false;
                if (core_.db_.isOpen()) {
                    core_.db_.setSetting("divert_all", "0");
                    core_.db_.setSetting("divert_busy", "0");
                    core_.db_.setSetting("divert_no_answer", "0");
                    core_.db_.setSetting("divert_unreachable", "0");
                }
                showToast("All diverts cancelled", nowMs);
            } else {
                showToast("Divert cancel failed", nowMs);
            }
            return;
        }
        if (parsed.type == MmiCommandType::ACTIVATE_DIVERT_ALL) {
            bool ok = true;
            if (core_.hal_.telephony.set_call_divert != nullptr) {
                ok = core_.hal_.telephony.set_call_divert(core_.hal_.user_ctx, activeCallSimSlot_ - 1, 0, true, parsed.arg1.c_str());
            }
            if (ok) {
                sc_.divertAllCalls = true;
                if (core_.db_.isOpen()) core_.db_.setSetting("divert_all", "1");
                showToast("Divert all active", nowMs);
            } else {
                showToast("Divert activation failed", nowMs);
            }
            return;
        }
        if (parsed.type == MmiCommandType::CANCEL_DIVERT_ALL) {
            bool ok = true;
            if (core_.hal_.telephony.set_call_divert != nullptr) {
                ok = core_.hal_.telephony.set_call_divert(core_.hal_.user_ctx, activeCallSimSlot_ - 1, 0, false, "");
            }
            if (ok) {
                sc_.divertAllCalls = false;
                if (core_.db_.isOpen()) core_.db_.setSetting("divert_all", "0");
                showToast("Divert all cancelled", nowMs);
            } else {
                showToast("Divert cancel failed", nowMs);
            }
            return;
        }
        if (core_.hal_.telephony.send_ussd != nullptr) {
            char resp[512]{};
            if (core_.hal_.telephony.send_ussd(core_.hal_.user_ctx, activeCallSimSlot_ - 1, num.c_str(), resp, sizeof(resp)) && resp[0] != '\0') {
                if (num == "*43#" || num == "#43#") {
                    sc_.callWaiting = (num == "*43#");
                    if (core_.db_.isOpen()) core_.db_.setSetting("call_waiting", sc_.callWaiting ? "1" : "0");
                } else if (num == "*31#" || num == "#31#") {
                    sc_.sendCallerId = (num == "*31#") ? "Yes" : "No";
                    if (core_.db_.isOpen()) core_.db_.setSetting("send_caller_id", sc_.sendCallerId);
                }
                openConfirmDialog("Service", resp, nullptr);
            } else {
                showToast("USSD request failed", nowMs);
            }
        } else {
            showToast("Modem USSD unavailable", nowMs);
        }
        return;
    }

    const auto sim = (core_.hal_.telephony.get_sim_info != nullptr)
        ? core_.hal_.telephony.get_sim_info(core_.hal_.user_ctx, simSlot)
        : NokiaHalSimInfo{simSlot, NOKIA_HAL_SIM_READY, "NOKIA", 4};
    const NokiaSimState simState = (sim.status == NOKIA_HAL_SIM_READY) ? NokiaSimState::READY : NokiaSimState::ABSENT;
    const auto auth = NokiaTelephonyService::evaluateCallPolicy(
        num, flightMode_, simState, false, sc_.barOutgoing, sc_.barInternational, false, true
    );
    if (auth != CallAuthResult::ALLOW && auth != CallAuthResult::ALLOW_EMERGENCY) {
        const char* reason = "Cannot place call";
        switch (auth) {
            case CallAuthResult::ERR_FLIGHT_MODE: reason = "Flight mode active"; break;
            case CallAuthResult::ERR_NO_SIM: reason = "Insert SIM card"; break;
            case CallAuthResult::ERR_PIN_LOCKED: reason = "SIM PIN locked"; break;
            case CallAuthResult::ERR_PUK_LOCKED: reason = "SIM PUK locked"; break;
            case CallAuthResult::ERR_BARRED_OUTGOING: reason = "Outgoing calls barred"; break;
            case CallAuthResult::ERR_BARRED_INTERNATIONAL: reason = "International calls barred"; break;
            case CallAuthResult::ERR_FIXED_DIALLING: reason = "Fixed dialling active"; break;
            default: break;
        }
        showToast(reason, nowMs);
        return;
    }

    activeCallNumber_ = num;
    activeCallName_.clear();
    if (core_.db_.isOpen()) {
        for (const auto& c : core_.db_.listContacts()) {
            if (NokiaTelephonyService::normalizePhoneNumber(c.phone) == num ||
                NokiaTelephonyService::normalizePhoneNumber(c.phone2) == num) {
                activeCallName_ = c.name;
                break;
            }
        }
    }
    if (activeCallName_.empty() && NokiaTelephonyService::isEmergencyNumber(num)) {
        activeCallName_ = NokiaTelephonyService::emergencyServiceLabel(num);
    }
    activeCallStatus_ = "CONNECTED";
    activeCallDtmf_.clear();
    callMuted_ = false;
    callSpeaker_ = false;
    callStartMs_ = nowMs;
    syncSurfaceModeForCurrentScreen();
    if (core_.hal_.telephony.place_call != nullptr) {
        core_.hal_.telephony.place_call(core_.hal_.user_ctx, activeCallSimSlot_ - 1, num.c_str());
    }
}

void NokiaOsRuntime::endActiveCall(uint64_t nowMs) {
    if (activeCallStatus_ == "ENDED") return;
    const int32_t durSec = (nowMs >= callStartMs_) ? static_cast<int32_t>((nowMs - callStartMs_) / 1000ULL) : 0;
    cm_.totalDialledSec += durSec;
    if (core_.hal_.telephony.end_call != nullptr) {
        core_.hal_.telephony.end_call(core_.hal_.user_ctx);
    }
    if (core_.db_.isOpen() && !activeCallNumber_.empty()) {
        DbCallLog log;
        log.name = activeCallName_;
        log.number = activeCallNumber_;
        log.type = "DIALLED";
        log.timestamp = (core_.hal_.timer.epoch_ms != nullptr)
            ? static_cast<int64_t>(core_.hal_.timer.epoch_ms(core_.hal_.user_ctx))
            : static_cast<int64_t>(nowMs);
        log.durationSeconds = durSec;
        core_.db_.insertCallLog(log);
    }
    activeCallStatus_ = "ENDED";
    activeCallNumber_.clear();
    activeCallName_.clear();
    activeCallDtmf_.clear();
    syncSurfaceModeForCurrentScreen();
    if (sc_.summaryAfterCall) {
        char sbuf[32]{};
        std::snprintf(sbuf, sizeof(sbuf), "Call ended %02d:%02d", durSec / 60, durSec % 60);
        showToast(sbuf, nowMs);
    } else {
        showToast("Call ended", nowMs);
    }
}

void NokiaOsRuntime::handleActiveCallKey(NokiaKeyCode code, uint64_t nowMs) {
    if (code == NOKIA_KEY_END || code == NOKIA_KEY_SOFT_LEFT) {
        endActiveCall(nowMs);
        return;
    }
    if (code == NOKIA_KEY_SELECT) {
        callMuted_ = !callMuted_;
        return;
    }
    if (code == NOKIA_KEY_SOFT_RIGHT) {
        callSpeaker_ = !callSpeaker_;
        return;
    }
    const char ch = dialKeyChar(code, false);
    if (NokiaTelephonyService::isValidDtmfChar(ch)) {
        activeCallDtmf_ = NokiaTelephonyService::appendDtmfDigit(activeCallDtmf_, ch);
        if (core_.hal_.telephony.send_dtmf != nullptr) {
            core_.hal_.telephony.send_dtmf(core_.hal_.user_ctx, ch);
        }
    }
}

void NokiaOsRuntime::handleDialerKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs) {
    if (code == NOKIA_KEY_END) {
        dialerBuffer_.clear();
        popToStandbyAndSync();
        return;
    }
    if (code == NOKIA_KEY_CALL || code == NOKIA_KEY_SELECT) {
        if (!dialerBuffer_.empty()) {
            const std::string num = dialerBuffer_;
            dialerBuffer_.clear();
            popToStandbyAndSync();
            startCall(num, nowMs);
        }
        return;
    }
    if (code == NOKIA_KEY_SOFT_RIGHT) {
        if (isLongPress || dialerBuffer_.size() <= 1u) {
            dialerBuffer_.clear();
            popBackAndSync();
        } else {
            dialerBuffer_.pop_back();
        }
        return;
    }
    if (code == NOKIA_KEY_SOFT_LEFT) {
        if (!dialerBuffer_.empty()) {
            openScreenOptions();
        }
        return;
    }
    const char ch = dialKeyChar(code, isLongPress);
    if (ch != '\0' && dialerBuffer_.size() < 32u) {
        dialerBuffer_.push_back(ch);
    }
}

void NokiaOsRuntime::navigateToRoute(const std::string& rawRoute) {
    std::string route = rawRoute;
    if (route == "camera") route = "camera_app";
    else if (route == "call_register") route = "call_register_home";
    else if (route == "connectivity") route = "connectivity_settings";

    if (route == "standby") {
        popToStandbyAndSync();
        return;
    }
    if (route == "main_menu") {
        core_.uiEngine_.pushScreen("main_menu", "Menu", "Options", "Select", "Back", NokiaUiEngine::mainMenuItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "settings_home") {
        core_.uiEngine_.pushScreen("settings_home", "Settings", "Select", "Open", "Back", NokiaUiEngine::settingsHomeItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "profiles_list") {
        core_.uiEngine_.pushScreen("profiles_list", "Profiles", "Options", "Activate", "Back", NokiaUiEngine::profilesItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "messaging_home") {
        core_.uiEngine_.pushScreen("messaging_home", "Messaging", "Options", "Select", "Back", NokiaUiEngine::messagingHomeItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "call_register_home") {
        core_.uiEngine_.pushScreen("call_register_home", "Call log", "Options", "Select", "Back", NokiaUiEngine::callRegisterHomeItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "media_home") {
        core_.uiEngine_.pushScreen("media_home", "Media", "Select", "Open", "Back", NokiaUiEngine::mediaHomeItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "organiser_home") {
        core_.uiEngine_.pushScreen("organiser_home", "Organiser", "Select", "Open", "Back", NokiaUiEngine::organiserHomeItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "web_home") {
        core_.uiEngine_.pushScreen("web_home", "Internet", "Select", "Open", "Back", NokiaUiEngine::webHomeItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "go_to_shortcuts") {
        core_.uiEngine_.pushScreen("go_to_shortcuts", "Go to", "Options", "Select", "Back", NokiaUiEngine::shortcutsItemCount(), 0);
        syncSurfaceModeForCurrentScreen();
        return;
    }
    if (route == "toggle_flashlight") {
        const bool on = core_.toggleTorch();
        showToast(on ? "Flashlight on" : "Flashlight off");
        return;
    }

    if (handleContactsMsgRoute(route) ||
        handleSettingsConnRoute(route) ||
        handleMediaFilesRoute(route) ||
        handleOrgAppsWebRoute(route)) {
        syncSurfaceModeForCurrentScreen();
        return;
    }

    core_.uiEngine_.pushScreen(route, "", "", "", "Back", 0, 0);
    syncSurfaceModeForCurrentScreen();
}

void NokiaOsRuntime::openScreenOptions() {
    const auto screenId = core_.uiEngine_.currentScreenId();
    if (screenId == NokiaUiScreenId::MAIN_MENU) {
        openContextOptions(
            {"Open", core_.uiEngine_.isMainMenuGridMode() ? "Switch to list view" : "Switch to grid view"},
            [this](int32_t idx) {
                if (idx == 0) {
                    dispatchRouteActivation(NokiaUiEngine::mainMenuRouteForIndex(core_.uiEngine_.currentSelectedIndex()));
                } else if (idx == 1) {
                    const bool nextGrid = !core_.uiEngine_.isMainMenuGridMode();
                    core_.uiEngine_.setMainMenuGridMode(nextGrid);
                    if (core_.db_.isOpen()) core_.db_.setSetting("menu_view", nextGrid ? "grid" : "list");
                }
            }
        );
        return;
    }
    if (screenId == NokiaUiScreenId::DIALER) {
        openContextOptions({"Call", "Save to contacts", "Send SMS"}, [this](int32_t idx) {
            if (dialerBuffer_.empty()) return;
            const std::string num = dialerBuffer_;
            if (idx == 0) {
                dialerBuffer_.clear();
                popToStandbyAndSync();
                startCall(num, lastTickMs_);
            } else if (idx == 1) {
                openTextInput(TextInputConfig{"Contact name", "", "Enter name", NokiaInputService::kTypeText, 48, false, false, ""}, [this, num](const std::string& name) {
                    DbContact c;
                    c.name = name;
                    c.phone = num;
                    core_.db_.saveContact(c);
                    showToast("Saved to Contacts");
                });
            } else if (idx == 2) {
                dialerBuffer_.clear();
                cm_.editingDraftId = 0;
                cm_.composeTo = num;
                cm_.composeType = "SMS";
                navigateToRoute("message_compose");
            }
        });
        return;
    }
    if (screenId == NokiaUiScreenId::PROFILES_LIST) {
        const int32_t sel = core_.uiEngine_.currentSelectedIndex();
        const std::string pid = NokiaUiEngine::profileIdForIndex(sel);
        openContextOptions({"Activate", "Personalise"}, [this, pid](int32_t idx) {
            if (idx == 0) {
                activeProfileId_ = pid;
                syncProfileEffects();
                showToast(NokiaProfileService::defaultsFor(pid).displayName);
            } else if (idx == 1) {
                sc_.editingProfileId = pid;
                navigateToRoute("profile_edit");
            }
        });
        return;
    }

    if (openContactsMsgOptions(screenId) ||
        openSettingsConnOptions(screenId) ||
        openMediaFilesOptions(screenId) ||
        openOrgAppsWebOptions(screenId)) {
        return;
    }
}

void NokiaOsRuntime::dispatchRouteActivation(const std::string& route) {
    navigateToRoute(route);
}

void NokiaOsRuntime::handleScreenKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs) {
    const auto screenId = core_.uiEngine_.currentScreenId();

    if (sheet_ == ActiveSheet::SCREEN_CONTEXT) {
        const auto res = core_.uiEngine_.handleOverlayKey(toUiKey(code));
        if (res.type == NokiaUiActionType::DISMISS_OVERLAY || res.type == NokiaUiActionType::GO_STANDBY) {
            sheet_ = ActiveSheet::NONE;
            onContextOption_ = nullptr;
            contextOptionLabels_.clear();
            if (res.type == NokiaUiActionType::GO_STANDBY) popToStandbyAndSync();
        } else if (res.type == NokiaUiActionType::SELECT_CONTEXT_OPTION) {
            sheet_ = ActiveSheet::NONE;
            auto fn = std::move(onContextOption_);
            onContextOption_ = nullptr;
            contextOptionLabels_.clear();
            if (fn) fn(res.selectedIndex);
        }
        return;
    }

    if (screenId == NokiaUiScreenId::DIALER) {
        handleDialerKey(code, isLongPress, nowMs);
        return;
    }

    if (screenId == NokiaUiScreenId::STANDBY) {
        if (code == NOKIA_KEY_HASH && isLongPress) {
            activeProfileId_ = (activeProfileId_ == "silent") ? "general" : "silent";
            syncProfileEffects();
            showToast(activeProfileId_ == "silent" ? "Silent activated" : "General activated", nowMs);
            return;
        }
        if (code == NOKIA_KEY_STAR && isLongPress) {
            const bool on = core_.toggleTorch();
            showToast(on ? "Flashlight on" : "Flashlight off", nowMs);
            return;
        }
        if (code == NOKIA_KEY_CALL) {
            navigateToRoute("call_log_dialled");
            return;
        }
        if (isLongPress && sc_.speedDialEnabled && code >= NOKIA_KEY_NUM_2 && code <= NOKIA_KEY_NUM_9 && core_.db_.isOpen()) {
            const int32_t sdKey = static_cast<int32_t>(code - NOKIA_KEY_NUM_0);
            for (const auto& c : core_.db_.listContacts()) {
                if (c.speedDialKey == sdKey && !c.phone.empty()) {
                    startCall(c.phone, nowMs);
                    return;
                }
            }
            showToast("Key " + std::to_string(sdKey) + " not assigned", nowMs);
            return;
        }
        const char ch = dialKeyChar(code, isLongPress);
        if (ch != '\0') {
            dialerBuffer_.assign(1u, ch);
            core_.uiEngine_.pushScreen("dialer", "", "Options", "Call", "Clear", 0, 0);
            return;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            navigateToRoute("go_to_shortcuts");
            return;
        }
        if (code == NOKIA_KEY_SOFT_RIGHT) {
            navigateToRoute("contacts_list");
            return;
        }
        if (code == NOKIA_KEY_SELECT) {
            navigateToRoute("main_menu");
            return;
        }
        if (code == NOKIA_KEY_UP) {
            navigateToRoute("camera_app");
            return;
        }
        if (code == NOKIA_KEY_DOWN) {
            navigateToRoute("contacts_list");
            return;
        }
        if (code == NOKIA_KEY_LEFT) {
            navigateToRoute("message_compose_sms");
            return;
        }
        if (code == NOKIA_KEY_RIGHT) {
            navigateToRoute("calendar_month");
            return;
        }
        return;
    }

    if (code == NOKIA_KEY_END) {
        popToStandbyAndSync();
        return;
    }

    if (screenId == NokiaUiScreenId::MAIN_MENU && code == NOKIA_KEY_SOFT_LEFT) {
        openScreenOptions();
        return;
    }

    if (screenId == NokiaUiScreenId::PROFILES_LIST && code == NOKIA_KEY_SOFT_LEFT) {
        openScreenOptions();
        return;
    }

    // Domain screen key controllers (handle domain-specific screens first)
    if (handleContactsMsgKey(screenId, code, isLongPress, nowMs) ||
        handleSettingsConnKey(screenId, code, isLongPress, nowMs) ||
        handleMediaFilesKey(screenId, code, isLongPress, nowMs) ||
        handleOrgAppsWebKey(screenId, code, isLongPress, nowMs)) {
        return;
    }

    const auto action = core_.uiEngine_.handleKey(toUiKey(code), core_.uiEngine_.currentItemCount());
    switch (action.type) {
        case NokiaUiActionType::POP_BACK:
        case NokiaUiActionType::GO_STANDBY:
            syncSurfaceModeForCurrentScreen();
            break;
        case NokiaUiActionType::OPEN_MAIN_MENU:
            navigateToRoute("main_menu");
            break;
        case NokiaUiActionType::ACTIVATE:
        case NokiaUiActionType::NAVIGATE_SETTINGS_ITEM:
        case NokiaUiActionType::NAVIGATE_MESSAGING_ITEM:
        case NokiaUiActionType::NAVIGATE_CALL_REGISTER_ITEM:
        case NokiaUiActionType::NAVIGATE_MEDIA_ITEM:
        case NokiaUiActionType::NAVIGATE_ORGANISER_ITEM:
        case NokiaUiActionType::NAVIGATE_WEB_ITEM:
            if (!action.targetRoute.empty()) {
                dispatchRouteActivation(action.targetRoute);
            }
            break;
        case NokiaUiActionType::ACTIVATE_PROFILE:
            activeProfileId_ = action.targetRoute;
            syncProfileEffects();
            showToast(NokiaProfileService::defaultsFor(activeProfileId_).displayName, nowMs);
            break;
        case NokiaUiActionType::ACTIVATE_SHORTCUT:
            if (action.targetRoute == "flashlight") {
                const bool on = core_.toggleTorch();
                showToast(on ? "Flashlight on" : "Flashlight off", nowMs);
            } else if (action.targetRoute == "create_sms") {
                navigateToRoute("message_compose_sms");
            } else if (action.targetRoute == "contacts") {
                navigateToRoute("contacts_list");
            } else if (action.targetRoute == "alarms") {
                navigateToRoute("alarm_clock");
            } else if (action.targetRoute == "calculator") {
                navigateToRoute("calculator");
            } else if (action.targetRoute == "camera") {
                navigateToRoute("camera_app");
            } else if (action.targetRoute == "music") {
                navigateToRoute("music_player");
            } else if (action.targetRoute == "radio") {
                navigateToRoute("fm_radio");
            } else if (action.targetRoute == "notes") {
                navigateToRoute("notes_list");
            } else if (action.targetRoute == "bluetooth") {
                navigateToRoute("bluetooth_manager");
            } else if (action.targetRoute == "profiles") {
                navigateToRoute("profiles_list");
            } else if (action.targetRoute == "browser") {
                navigateToRoute("web_home");
            } else {
                navigateToRoute(action.targetRoute);
            }
            break;
        default:
            break;
    }
}

void NokiaOsRuntime::applyScreenFbData(NokiaFbRenderState& out, int32_t /*width*/, int32_t /*height*/) const {
    const auto screenId = core_.uiEngine_.currentScreenId();
    if (screenId == NokiaUiScreenId::DIALER) {
        out.mode = 3;
        out.headerTitle.clear();
        out.heroStatus = "DIALER";
        out.heroValue = dialerBuffer_;
        out.heroSub = dialerBuffer_.empty() ? "" : operatorName();
        out.softLeft = dialerBuffer_.empty() ? "" : "Options";
        out.softCenter = dialerBuffer_.empty() ? "" : "Call";
        out.softRight = dialerBuffer_.empty() ? "Back" : "Clear";
        return;
    }
    if (screenId == NokiaUiScreenId::SIM_SERVICES) {
        out.mode = 1;
        out.headerTitle = "SIM services";
        out.showChevrons = true;
        out.rowLabels = {"Balance enquiry", "My SIM number", "Carrier portal", "SIM toolkit status"};
        out.rowValues = {"*123#", "*1#", operatorName(), "Ready"};
        return;
    }

    if (renderContactsMsgScreen(screenId, out) ||
        renderSettingsConnScreen(screenId, out) ||
        renderMediaFilesScreen(screenId, out) ||
        renderOrgAppsWebScreen(screenId, out)) {
        return;
    }
}

void NokiaOsRuntime::ensureWallpaperPixels(int32_t width, int32_t height) const {
    const int32_t targetW = std::clamp(width, 64, 720);
    const int32_t targetH = std::clamp(height, 64, 960);
    const std::string activeId = core_.themeService_.activeWallpaperId();
    if (cachedWallpaperId_ == activeId &&
        cachedWallpaperW_ == targetW &&
        cachedWallpaperH_ == targetH) {
        return;
    }

    const bool isFilePath = (activeId.find('/') != std::string::npos || activeId.find('\\') != std::string::npos);
    if (isFilePath) {
        NokiaDecodedImage decoded;
        if (NokiaImageCodec::decodeFile(activeId, std::max(targetW, targetH), decoded) && !decoded.empty()) {
            cachedWallpaperId_ = activeId;
            cachedWallpaperW_ = decoded.width;
            cachedWallpaperH_ = decoded.height;
            cachedWallpaperPixels_ = std::move(decoded.rgbaPixels);
            return;
        }
    }

    generatePresetWallpaperRgba(
        activeId,
        targetW,
        targetH,
        cachedWallpaperPixels_,
        cachedWallpaperW_,
        cachedWallpaperH_
    );
    cachedWallpaperId_ = activeId;
}

void NokiaOsRuntime::buildRenderState(NokiaFbRenderState& out, int32_t width, int32_t height) const {
    const auto pal = NokiaThemeService::paletteForId(core_.themeService_.activeThemeId());
    out.accentArgb = pal.accent;
    out.headerArgb = pal.headerBgBottom;
    out.screenBgArgb = pal.screenBg;
    out.textPrimaryArgb = pal.textPrimary;
    out.textSecondaryArgb = pal.textSecondary;

    ensureWallpaperPixels(width, height);
    if (!cachedWallpaperPixels_.empty() && cachedWallpaperW_ > 0 && cachedWallpaperH_ > 0) {
        out.wallpaperPixels = cachedWallpaperPixels_.data();
        out.wallpaperStridePx = cachedWallpaperW_;
        out.wallpaperWidth = cachedWallpaperW_;
        out.wallpaperHeight = cachedWallpaperH_;
    }

    out.clockText = formattedClock();
    out.dateText = formattedDate();
    out.operatorName = operatorName();
    out.profileLabel = NokiaProfileService::defaultsFor(activeProfileId_).displayName;
    out.signalBars = signalBars();
    out.batteryPercent = core_.batteryPercent();
    out.charging = core_.isCharging();
    out.silent = (activeProfileId_ == "silent");
    out.torchOn = core_.isTorchOn();
    out.isRtl = NokiaSettingsService::isRtlLanguage(core_.settingsService_.state().languageCode);
    out.displayDpi = core_.dpi_;
    if (sc_.standbyFontColor == "black" &&
        core_.uiEngine_.currentScreenId() == NokiaUiScreenId::STANDBY &&
        !alarmRinging_) {
        out.heroStatus = "STANDBY_DARK_FONT";
    }

    if (core_.db_.isOpen()) {
        int32_t unread = 0;
        for (const auto& m : core_.db_.listMessages()) {
            if (m.folder == "INBOX" && !m.isRead) ++unread;
        }
        out.unreadCount = unread;
    }

    if (core_.lifecycleState() == OsLifecycleState::POWER_OFF) {
        out.mode = 6;
        out.heroDarkSurface = false;
        out.clockText.clear();
        return;
    }

    if (core_.lifecycleState() == OsLifecycleState::BOOTING) {
        out.mode = 9;
        out.bootState = 1;
        const uint64_t elapsed = (lastTickMs_ >= bootStartMs_) ? (lastTickMs_ - bootStartMs_) : 0ULL;
        const uint64_t durMs = std::max<uint64_t>(1ULL, bootDurationMs());
        out.bootProgress = static_cast<int32_t>(std::min<uint64_t>(100ULL, (elapsed * 100ULL) / durMs));
        return;
    }

    if (core_.lifecycleState() == OsLifecycleState::SLEEP) {
        out.mode = 6;
        out.heroDarkSurface = alwaysOnClock_;
        if (alwaysOnClock_) {
            out.heroProgress = (core_.batteryPercent() <= 20u) ? 1 : 0;
            if (aodAnalogue_) {
                uint64_t epochMs = 0;
                if (core_.hal_.timer.epoch_ms != nullptr) {
                    epochMs = core_.hal_.timer.epoch_ms(core_.hal_.user_ctx);
                }
                std::tm tmBuf{};
                if (epochMs > 0) {
                    const time_t sec = static_cast<time_t>(epochMs / 1000ULL);
#if defined(_WIN32)
                    localtime_s(&tmBuf, &sec);
#else
                    localtime_r(&sec, &tmBuf);
#endif
                }
                out.heroStatus = "ANALOGUE";
                out.calSelectedDay = tmBuf.tm_hour;
                out.calTodayDay = tmBuf.tm_min;
            }
            out.heroValue = out.clockText;
            out.heroSub = out.dateText;
        } else {
            out.clockText.clear();
            out.dateText.clear();
        }
        return;
    }

    if (core_.lifecycleState() == OsLifecycleState::RECOVERY ||
        core_.lifecycleState() == OsLifecycleState::CRASH_RECOVERY) {
        out.mode = 9;
        out.bootState = (core_.lifecycleState() == OsLifecycleState::CRASH_RECOVERY) ? 5 : 4;
        out.headerTitle = (out.bootState == 5) ? "Crash recovery" : "Recovery";
        out.rowLabels = recoveryOptions();
        out.selectedIndex = recoveryIndex_;
        out.softLeft = "Select";
        out.softCenter = "Open";
        out.softRight = "Power off";
        if (sheet_ == ActiveSheet::CONFIRM_DIALOG) {
            out.dialogMessage = dialogMessage_;
        }
        return;
    }

    if (alarmRinging_) {
        out.mode = 3;
        out.heroDarkSurface = false;
        out.headerTitle = "Alarm";
        out.heroStatus = "ALARM_RINGING";
        out.heroValue = ringingAlarmTime_;
        out.heroSub = ringingAlarmWeekday_.empty() ? "Monday" : ringingAlarmWeekday_;
        out.bodyText = ringingAlarmLabel_;
        out.softLeft = "Snooze";
        out.softCenter = "Snooze";
        out.softRight = "Stop";
        return;
    }

    if (activeCallStatus_ != "ENDED") {
        out.mode = 3;
        out.heroDarkSurface = true;
        out.heroStatus = activeCallStatus_;
        out.heroValue = activeCallName_.empty() ? activeCallNumber_ : activeCallName_;
        out.heroSub = activeCallName_.empty() ? "" : activeCallNumber_;
        const uint64_t sec = (lastTickMs_ >= callStartMs_) ? ((lastTickMs_ - callStartMs_) / 1000ULL) : 0ULL;
        char tbuf[16]{};
        std::snprintf(tbuf, sizeof(tbuf), "%02llu:%02llu",
                      static_cast<unsigned long long>(sec / 60ULL),
                      static_cast<unsigned long long>(sec % 60ULL));
        out.rowLabels = {"Time", "DTMF", "SIM", "Mic", "Audio"};
        out.rowValues = {
            tbuf,
            activeCallDtmf_,
            "SIM " + std::to_string(activeCallSimSlot_),
            callMuted_ ? "Muted" : "Active",
            callSpeaker_ ? "Loudspeaker" : "Earpiece"
        };
        out.softLeft = "End";
        out.softCenter = callMuted_ ? "Unmute" : "Mute";
        out.softRight = callSpeaker_ ? "Earpiece" : "Loudsp.";
        return;
    }

    if (phoneLocked_) {
        out.mode = 3;
        out.heroDarkSurface = true;
        out.heroStatus = "PHONE_LOCKED";
        out.heroValue = phoneLockBuf_.empty() ? "Locked" : std::string(phoneLockBuf_.size(), '*');
        const bool isEm = !phoneLockBuf_.empty() && NokiaTelephonyService::isEmergencyNumber(phoneLockBuf_);
        out.heroSub = !phoneLockError_.empty()
            ? phoneLockError_
            : (isEm ? "Emergency - Press Call" : "Enter security code");
        out.softLeft = "Unlock";
        out.softCenter = isEm ? "Call" : "";
        out.softRight = phoneLockBuf_.empty() ? "" : "Clear";
        return;
    }

    if (keypadLocked_) {
        out.mode = 3;
        out.heroDarkSurface = true;
        if (!keyguardEmergencyBuf_.empty()) {
            out.heroValue = keyguardEmergencyBuf_;
            out.heroSub = NokiaTelephonyService::isEmergencyNumber(keyguardEmergencyBuf_)
                ? "Emergency - Press Call"
                : "Emergency dial";
            out.softLeft = "Unlock";
            out.softCenter = NokiaTelephonyService::isEmergencyNumber(keyguardEmergencyBuf_) ? "Call" : "";
            out.softRight = "Clear";
        } else {
            out.heroValue = out.clockText;
            out.heroSub = unlockArmed_ ? "Now press *" : "Press Unlock then *";
            out.softLeft = "Unlock";
            out.softCenter = "";
            out.softRight = "";
        }
        return;
    }

    if (input_.isOpen()) {
        if (input_.isSymbolPickerOpen()) {
            out.mode = 8;
            out.symbolTab = input_.symbolActiveTab();
            out.symbolInTabBar = input_.symbolInTabBar();
            out.symbolSelectedIdx = input_.symbolSelectedIndex();
            out.symbolItems = (out.symbolTab == NokiaInputService::kSymbolTabSymbol)
                ? NokiaInputService::symbolPalette()
                : NokiaInputService::emojiPalette();
            out.softLeft = out.symbolInTabBar ? "Open" : "Insert";
            out.softCenter = "Select";
            out.softRight = "Back";
            return;
        }
        out.mode = 10;
        out.headerTitle = input_.config().title;
        out.inputBadge = input_.inputModeBadge();
        out.headerBadge = out.inputBadge;
        out.inputText = input_.displayText();
        out.inputHint = input_.config().hint;
        out.inputCaretGrapheme = static_cast<int32_t>(input_.caretGraphemeIndex());
        out.inputHasSelection = input_.isSelectionMode() || input_.hasSelection();
        out.inputMultiline = input_.config().multiline;
        out.t9Candidates = input_.t9Candidates();
        out.t9SelectedIndex = input_.t9CandidateIndex();
        out.softLeft = "Options";
        out.softCenter = "OK";
        out.softRight = (out.inputText.empty() && input_.t9Digits().empty()) ? "Back" : "Clear";
        if (input_.isOptionsMenuOpen()) {
            out.contextLabels = input_.optionLabels();
        }
        if (!toastText_.empty()) {
            out.toastMessage = toastText_;
        }
        return;
    }

    applyScreenFbData(out, width, height);

    if (sheet_ == ActiveSheet::POWER_OPTIONS) {
        out.contextLabels = powerOptionLabels_;
    } else if (sheet_ == ActiveSheet::SCREEN_CONTEXT) {
        out.contextLabels = contextOptionLabels_;
    } else if (sheet_ == ActiveSheet::CONFIRM_DIALOG) {
        out.dialogMessage = dialogMessage_;
    }

    if (!toastText_.empty()) {
        out.toastMessage = toastText_;
    }
}

bool NokiaOsRuntime::renderFramebuffer(uint32_t* rgbaPixels, int32_t stridePx, int32_t width, int32_t height) {
    if (!rgbaPixels || width < 64 || height < 64 || stridePx < width) return false;
    NokiaFbRenderState state;
    buildRenderState(state, width, height);
    const bool ok = NokiaFramebufferRenderer::render(rgbaPixels, stridePx, width, height, core_.uiEngine_, state);
    if (ok && core_.hal_.display.present_rgba != nullptr) {
        core_.hal_.display.present_rgba(core_.hal_.user_ctx, rgbaPixels, width, height);
    }
    return ok;
}

} // namespace nokia
