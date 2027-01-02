#ifndef NOKIA_OS_RUNTIME_HPP
#define NOKIA_OS_RUNTIME_HPP

#include <cstdint>
#include <functional>
#include <memory>
#include <string>
#include <utility>
#include <vector>

#include "../hal/nokia_hal.h"
#include "NokiaDatabase.hpp"
#include "NokiaFramebufferRenderer.hpp"
#include "NokiaInputController.hpp"
#include "NokiaMailService.hpp"
#include "NokiaUiEngine.hpp"

namespace nokia {

class NokiaOsCore;

/**
 * Pure C++20 Master OS Runtime & State Orchestrator.
 * Zero dependency on Android, JNI, Kotlin, or Compose.
 * Drives Boot/Recovery, Power Options, Sleep/AOD, Keyguard, Alarms, Dialer/Active Call,
 * Pure C++ Multi-Tap/T9 + Symbol Picker, all 106 S40 screens, SQLite3 state,
 * and HAL Surface Mode lifecycle.
 */
class NokiaOsRuntime {
public:
    explicit NokiaOsRuntime(NokiaOsCore& core);
    ~NokiaOsRuntime() = default;

    void onCoreInitialized();
    void loadSettingsFromDb();

    void onKey(NokiaKeyCode code, bool isLongPress, int32_t repeatCount, bool isRelease, uint64_t nowMs);
    void tick(uint64_t nowMs);
    bool renderFramebuffer(uint32_t* rgbaPixels, int32_t stridePx, int32_t width, int32_t height);
    void buildRenderState(NokiaFbRenderState& out, int32_t width, int32_t height) const;

    // Modals & Helpers for C++ screens
    void openTextInput(const TextInputConfig& cfg, std::function<void(const std::string&)> onCommit);
    void openConfirmDialog(const std::string& title, const std::string& message, std::function<void()> onConfirm);
    void openContextOptions(std::vector<std::string> labels, std::function<void(int32_t)> onSelect);
    void showToast(const std::string& message, uint64_t nowMs = 0);
    void navigateToRoute(const std::string& route);
    void popBackAndSync();
    void popToStandbyAndSync();

    // Host adapter async event injections (via C++ HAL host -> Core)
    void submitPickedFile(const std::string& path, const std::string& name, const std::string& mime, int32_t sizeKb);
    void updateHostSurfaceStatus(int32_t mediaState, uint64_t posMs, uint64_t durMs, const std::string& error);
    void onBrowserNavigationEvent(const std::string& url, const std::string& title, int32_t progressPct);

    [[nodiscard]] bool isKeypadLocked() const noexcept { return keypadLocked_; }
    void setKeypadLocked(bool locked);
    [[nodiscard]] bool isPhoneLocked() const noexcept { return phoneLocked_; }
    void setPhoneLocked(bool locked);

    [[nodiscard]] NokiaHostSurfaceMode activeSurfaceMode() const noexcept { return surfaceMode_; }
    [[nodiscard]] const std::string& activeSurfaceArg() const noexcept { return surfaceArg_; }
    void setSurfaceMode(NokiaHostSurfaceMode mode, const std::string& arg = "", bool frontLens = false, bool landscape = false);
    void syncSurfaceModeForCurrentScreen();

    [[nodiscard]] NokiaInputController& inputController() noexcept { return input_; }
    [[nodiscard]] const NokiaInputController& inputController() const noexcept { return input_; }

    // Clock / telemetry helpers formatted via NokiaSettingsService + HAL timer
    [[nodiscard]] std::string formattedClock() const;
    [[nodiscard]] std::string formattedDate() const;
    [[nodiscard]] int32_t signalBars() const;
    [[nodiscard]] std::string operatorName() const;
    [[nodiscard]] std::string readHalImei() const;
    void showImeiDialog();

private:
    enum class ActiveSheet : int32_t {
        NONE = 0,
        SCREEN_CONTEXT = 1,
        CONFIRM_DIALOG = 2,
        POWER_OPTIONS = 3
    };

    enum class PendingPickTarget : int32_t {
        NONE = 0,
        MESSAGE_ATTACHMENT = 1,
        J2ME_JAR_IMPORT = 2,
        WALLPAPER_FILE = 3
    };

    // Sub-state: Contacts, Messaging & Call Register (NokiaAppContactsMsg.cpp)
    struct ContactsMsgState {
        std::string contactSearchQuery;
        int64_t selectedContactId = 0;
        DbContact editingContact{};
        bool editingNewContact = false;
        std::string selectedGroup = "Family";

        std::string activeMsgFolder = "INBOX";
        int64_t selectedMsgId = 0;
        int64_t editingDraftId = 0;
        std::string composeTo;
        std::string composeSubject;
        std::string composeBody;
        std::string composeType = "SMS";
        std::string composeAttPath;
        std::string composeAttName;
        std::string composeAttMime;
        int32_t composeAttSizeKb = 0;

        std::string callLogFilter = "MISSED";
        std::string ussdCommand;
        std::string ussdResponse;
        std::string imHandle = "nokia_friend";
        std::string imHistory;
        std::string voiceMailboxNumber = "121";
        std::string msgCentreNumber = "+919820005000";
        bool deliveryReports = true;

        int64_t totalDialledSec = 0;
        int64_t totalReceivedSec = 0;
        int64_t dataSentKb = 128;
        int64_t dataRecvKb = 1024;
        std::string mailSelectedFolder = "Inbox";
        NokiaSmtpConfig smtpConfig{};
    };

    // Sub-state: Settings & Connectivity (NokiaAppSettingsConn.cpp)
    struct SettingsConnState {
        std::string editingProfileId = "general";
        std::string toneTarget = "ringtone";
        std::string selectedPermAppId = "snake_classic";
        std::string selectedPermAppName = "Snake Classic";
        std::string permHeaderTitle = "Applications";
        std::string selectedBtAddr;
        std::string selectedWifiSsid;
        std::string standbyFontColor = "white";
        std::string accessPin = "1234";
        bool simPinEnabled = false;
        bool phoneLockEnabled = false;
        int32_t bootModePref = 0; // 0=Normal, 1=Fast
        bool divertAllCalls = false;
        bool divertWhenBusy = false;
        bool divertNoAnswer = false;
        bool divertUnreachable = false;
        bool callWaiting = true;
        bool speedDialEnabled = true;
        bool anykeyAnswer = false;
        bool summaryAfterCall = true;
        bool autoRedial = false;
        std::string sendCallerId = "Network";
        bool barOutgoing = false;
        bool barIncoming = false;
        bool barInternational = false;
        std::string hotspotPassword = "nokia112fe";
        std::string updateUrl;
        bool hasGpsFix = false;
        double gpsLat = 0.0;
        double gpsLon = 0.0;
        std::string gpsStatus = "No GPS fix";
    };

    // Sub-state: Media & Files & Camera & Photo Viewer (NokiaAppMediaFiles.cpp)
    struct MediaFilesState {
        int32_t selectedVolume = 0; // 0=Phone, 1=Memory card
        std::string currentRelPath;
        std::string selectedEntryName;
        std::string selectedEntryRelPath;
        std::string selectedAbsPath;
        bool selectedEntryIsDir = false;
        uint64_t selectedEntrySize = 0;
        int64_t selectedDbFileId = 0;
        std::string galleryCategory = "Images";

        std::vector<uint32_t> viewerPixels;
        int32_t viewerW = 0;
        int32_t viewerH = 0;
        int32_t viewerZoomPct = 100;
        int32_t viewerRotationDeg = 0;
        std::string viewerError;

        bool slideshowActive = false;
        int32_t slideshowIndex = 0;
        uint64_t slideshowNextMs = 0;
        std::vector<std::pair<std::string, std::string>> slideshowItems; // (name, absPath)

        bool cameraVideoMode = false;
        int32_t cameraCountdownSec = 0;
        uint64_t cameraNextBeepMs = 0;
        uint64_t cameraRecStartMs = 0;
        uint64_t cameraRecAccumMs = 0;
        std::string cameraRecActivePath;
        std::string cameraRecActiveName;

        bool videoHudVisible = true;
        uint64_t videoHudHideAtMs = 0;
        bool videoLandscape = false;
        bool videoPreparing = false;
        std::string videoError;

        uint64_t musicVolBarUntilMs = 0;
        uint64_t radioVolBarUntilMs = 0;
        int32_t eqPresetIndex = 0;

        int32_t voiceRecState = 0; // 0=READY, 1=REC, 2=PAUSED
        uint64_t voiceRecStartMs = 0;
        uint64_t voiceRecAccumMs = 0;
        int32_t voiceRecBars = 0;
        std::string voiceLastClipName;
        std::string voiceActivePath;
    };

    // Sub-state: Organiser, Apps/J2ME & Browser (NokiaAppOrganiserAppsWeb.cpp)
    struct OrgAppsWebState {
        int32_t calYear = 2026;
        int32_t calMonth = 0; // 0..11
        int32_t calSelectedDay = 1;
        int32_t calTodayDay = 1;

        int64_t editingNoteId = 0;
        std::string editingNoteTitle;
        std::string editingNoteBody;
        int32_t noteFocusField = 0; // 0=title, 1=body

        double calcCurrent = 0.0;
        double calcPrev = 0.0;
        std::string calcInputStr = "0";
        std::string calcPendingOp;
        bool calcHasPrev = false;
        bool calcFreshEntry = true;

        int32_t timerInitialSec = 300;
        int64_t timerRemainMs = 300000;
        bool timerRunning = false;
        bool timerDone = false;
        uint64_t timerLastTickMs = 0;

        bool swRunning = false;
        uint64_t swElapsedMs = 0;
        uint64_t swLastTickMs = 0;
        std::vector<std::string> swLaps;

        // Alarm editor state (0=list, 1=set_time, 2=settings, 3=repeat)
        int32_t alarmViewMode = 0;
        int32_t alarmListSel = 0;
        int32_t alarmSettingsSel = 0;
        int64_t alarmEditId = 0;
        int32_t alarmEditHour24 = 6;
        int32_t alarmEditMin = 30;
        int32_t alarmOrigHour24 = 6;
        int32_t alarmOrigMin = 30;
        bool alarmTimeFromSettings = false;
        int32_t alarmEditSeg = 0;       // 0=Hour, 1=Minute, 2=AM/PM
        std::string alarmEditDigitBuf;
        int32_t alarmEditRepeatMask = 0x3E; // Mon-Fri default
        int32_t alarmRepeatDraftMask = 0x3E;
        int32_t alarmRepeatRowSel = 2;  // 0=Once, 1=Daily, 2=Custom days
        int32_t alarmRepeatDayIdx = 1;  // 0=Sun .. 6=Sat
        std::string alarmEditSound = "Beep";
        int32_t alarmEditVol = 3;       // 1..5
        int32_t alarmEditSnoozeMin = 5; // 0=Off, 5, 10, 15
        bool alarmEditEnabled = true;
        bool alarmEditVibrate = true;
        std::string alarmEditLabel = "Alarm";

        // World clock selected city index
        int32_t worldClockIndex = 0;

        std::string appCategory = "Games";
        std::string activeAppId;
        std::string activeAppName = "Snake Classic";
        std::string compatReportText;

        bool j2mePaused = false;
        int32_t j2meGameKind = 0; // 0=Snake, 1=Bounce, 2=Space, 3=Sudoku
        std::vector<uint32_t> j2meFrame;
        int32_t j2meScore = 0;
        uint64_t j2meLastStepMs = 0;
        int32_t j2meDir = 1; // 0=U,1=R,2=D,3=L
        int32_t j2mePlayerX = 8;
        int32_t j2mePlayerY = 10;
        int32_t j2meTargetX = 11;
        int32_t j2meTargetY = 6;
        int32_t j2meVx = 1;
        int32_t j2meVy = 1;
        int32_t j2meTickCount = 0;
        bool j2meUsingJvm = false;
        std::string j2meError;

        std::string browserUrl = "https://en.m.wikipedia.org";
        std::string browserTitle = "Internet";
        int32_t browserProgressPct = 100;
        int32_t browserActiveTab = 0;
        std::vector<std::pair<std::string, std::string>> browserTabs; // (title, url)
        bool browserJsEnabled = true;
        bool browserImagesEnabled = true;
        bool browserPopupBlock = true;
        bool browserDesktopMode = false;
    };

    // Core routing & input handlers (NokiaOsRuntime.cpp)
    void handleRecoveryKey(NokiaKeyCode code);
    void handlePowerOptionsKey(NokiaKeyCode code, uint64_t nowMs);
    void handleConfirmDialogKey(NokiaKeyCode code);
    void handleKeyguardKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    void handlePhoneLockKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    void handleAlarmRingingKey(NokiaKeyCode code, uint64_t nowMs);
    void handleDialerKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    void handleActiveCallKey(NokiaKeyCode code, uint64_t nowMs);
    void handleScreenKey(NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    void openScreenOptions();
    void dispatchRouteActivation(const std::string& route);

    void startCall(const std::string& rawNumber, uint64_t nowMs);
    void endActiveCall(uint64_t nowMs);
    void checkDueAlarms(uint64_t nowMs);

    void ensureWallpaperPixels(int32_t width, int32_t height) const;
    void applyScreenFbData(NokiaFbRenderState& out, int32_t width, int32_t height) const;
    void emitFeedbackForKey(NokiaKeyCode code);
    void syncProfileEffects();
    [[nodiscard]] uint64_t bootDurationMs() const noexcept;
    void stopAllActiveMediaAndRecorders();
    void clearVolatileMemory();
    void syncBrowserSettingsToHost() const;
    [[nodiscard]] std::string formatRfc5322Now() const;
    [[nodiscard]] int32_t resolvedCallSimSlot() const;
    [[nodiscard]] int32_t resolvedSmsSimSlot() const;

    // Modular domain dispatchers (Contacts/Msg, Settings/Conn, Media/Files, Organiser/Apps/Web)
    bool handleContactsMsgRoute(const std::string& route);
    bool handleContactsMsgKey(NokiaUiScreenId sid, NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    bool openContactsMsgOptions(NokiaUiScreenId sid);
    bool renderContactsMsgScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const;

    bool handleSettingsConnRoute(const std::string& route);
    bool handleSettingsConnKey(NokiaUiScreenId sid, NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    bool openSettingsConnOptions(NokiaUiScreenId sid);
    bool renderSettingsConnScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const;

    bool handleMediaFilesRoute(const std::string& route);
    bool handleMediaFilesKey(NokiaUiScreenId sid, NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    bool openMediaFilesOptions(NokiaUiScreenId sid);
    bool renderMediaFilesScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const;
    void tickMediaFiles(uint64_t nowMs);
    void finalizeStoppedVideoClip(uint64_t nowMs);
    void loadGalleryOrFmEntryDetail(const std::string& name, const std::string& relPath, const std::string& absPath, bool isDir, uint64_t sizeBytes, int64_t dbId);

    bool handleOrgAppsWebRoute(const std::string& route);
    bool handleOrgAppsWebKey(NokiaUiScreenId sid, NokiaKeyCode code, bool isLongPress, uint64_t nowMs);
    bool openOrgAppsWebOptions(NokiaUiScreenId sid);
    bool renderOrgAppsWebScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const;
    void tickOrgAppsWeb(uint64_t nowMs);
    void stepJ2meSimulation(NokiaKeyCode keyPressed);

    NokiaOsCore& core_;
    NokiaInputController input_{};

    uint64_t lastTickMs_ = 0;
    uint64_t bootStartMs_ = 0;
    uint64_t lastActivityMs_ = 0;
    bool keypadLocked_ = false;
    bool phoneLocked_ = false;
    std::string phoneLockBuf_;
    std::string phoneLockError_;
    bool unlockArmed_ = false;
    uint64_t unlockArmUntilMs_ = 0;
    std::string keyguardEmergencyBuf_;
    uint64_t keyguardEmergencyUntilMs_ = 0;

    // Power / recovery / dialog / context sheets
    ActiveSheet sheet_ = ActiveSheet::NONE;
    int32_t recoveryIndex_ = 0;
    std::string dialogMessage_;
    std::function<void()> onDialogConfirm_;
    std::vector<std::string> contextOptionLabels_;
    std::function<void(int32_t)> onContextOption_;
    std::vector<std::string> powerOptionLabels_;

    // Pending external host action state (e.g. photo picker / JAR import)
    PendingPickTarget pendingPickTarget_ = PendingPickTarget::NONE;

    // Toast notification
    std::string toastText_;
    uint64_t toastUntilMs_ = 0;

    // Active Call & Dialer state
    std::string dialerBuffer_;
    std::string activeCallNumber_;
    std::string activeCallName_;
    std::string activeCallStatus_ = "ENDED";
    std::string activeCallDtmf_;
    uint64_t callStartMs_ = 0;
    bool callMuted_ = false;
    bool callSpeaker_ = false;
    int32_t activeCallSimSlot_ = 1;

    // Alarm ringing & snooze state
    bool alarmRinging_ = false;
    std::string ringingAlarmLabel_;
    std::string ringingAlarmTime_;
    std::string ringingAlarmWeekday_;
    int32_t ringingAlarmSnoozeMin_ = 5;
    std::string ringingAlarmRingtone_ = "Beep";
    bool ringingAlarmVibrate_ = true;
    std::string lastTriggeredHm_;
    bool snoozeActive_ = false;
    int64_t snoozeTargetEpochMin_ = 0;
    std::string snoozeLabel_;
    int32_t snoozeMin_ = 5;
    std::string snoozeRingtone_ = "Beep";
    bool snoozeVibrate_ = true;

    // Active Hardware Surface Mode (driven via HAL host ops)
    NokiaHostSurfaceMode surfaceMode_ = NOKIA_HOST_SURFACE_NONE;
    std::string surfaceArg_;
    bool surfaceFrontLens_ = false;
    bool surfaceLandscape_ = false;
    bool bootVideoActive_ = false;

    // Screen-specific transient & persisted settings
    std::string activeProfileId_ = "general";
    bool flightMode_ = false;
    int32_t screenTimeoutSec_ = 30;
    int32_t autoKeyguardSec_ = 0;
    bool alwaysOnClock_ = false;
    bool aodAnalogue_ = false;
    int32_t displayBrightness_ = 85;

    // Cached active wallpaper buffer (decoded custom file or procedural preset artwork)
    mutable std::string cachedWallpaperId_;
    mutable int32_t cachedWallpaperW_ = 0;
    mutable int32_t cachedWallpaperH_ = 0;
    mutable std::vector<uint32_t> cachedWallpaperPixels_;

    // Domain controller states
    ContactsMsgState cm_{};
    SettingsConnState sc_{};
    MediaFilesState mf_{};
    OrgAppsWebState oaw_{};
};

} // namespace nokia

#endif // NOKIA_OS_RUNTIME_HPP
