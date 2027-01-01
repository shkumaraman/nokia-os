#ifndef NOKIA_OS_CORE_HPP
#define NOKIA_OS_CORE_HPP

#include <cstdint>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include "NokiaDisplayEngine.hpp"
#include "NokiaCameraService.hpp"
#include "NokiaFileManagerService.hpp"
#include "NokiaMailService.hpp"
#include "NokiaTelephonyService.hpp"
#include "NokiaPermissionService.hpp"
#include "NokiaRadioService.hpp"
#include "NokiaMediaPlayerService.hpp"
#include "NokiaPhotoEditorService.hpp"
#include "NokiaCalculatorService.hpp"
#include "NokiaThemeService.hpp"
#include "NokiaProfileService.hpp"
#include "NokiaInputService.hpp"
#include "NokiaStrings.hpp"
#include "NokiaLocaleStrings.hpp"
#include "NokiaConnectivityService.hpp"
#include "NokiaSettingsService.hpp"
#include "NokiaEmergencyAlertService.hpp"
#include "NokiaAccessibility.hpp"
#include "NokiaUiEngine.hpp"
#include "NokiaFramebufferRenderer.hpp"
#include "NokiaDatabase.hpp"
#include "NokiaJvmCore.hpp"
#include "NokiaJvmInterpreter.hpp"
#include "../hal/nokia_hal.h"

namespace nokia {

class NokiaOsRuntime;
struct TextInputConfig;

enum class OsLifecycleState : int32_t {
    POWER_OFF = 0,
    BOOTING = 1,
    READY = 2,
    SLEEP = 3,
    RECOVERY = 4,
    CRASH_RECOVERY = 5
};

enum class NokiaBootMode : int32_t {
    NORMAL = 0,
    FAST_BOOT = 1,
    RECOVERY = 2,
    CRASH_RECOVERY = 3
};

/**
 * Platform-independent C++20 Main OS Core.
 * Zero dependency on Android SDK, JNI, Kotlin, or any OS-specific headers.
 * Communicates with hardware strictly through the C17 NokiaHalDevice interfaces.
 */
class NokiaOsCore {
public:
    explicit NokiaOsCore(NokiaHalDevice hal = nokia_hal_create_platform_device());
    ~NokiaOsCore();

    void initialize(int32_t physW, int32_t physH, int32_t dpi);
    bool openDatabase(const std::string& explicitPath = "");
    [[nodiscard]] NokiaDatabase& db() noexcept { return db_; }
    [[nodiscard]] const NokiaDatabase& db() const noexcept { return db_; }
    NokiaBootMode beginBoot(NokiaBootMode requestedMode);
    void markBootHealthy();
    void recordCrashMarker();
    void shutdownCleanly();
    void setLifecycleState(OsLifecycleState state);
    [[nodiscard]] OsLifecycleState lifecycleState() const;
    [[nodiscard]] NokiaBootMode activeBootMode() const;
    [[nodiscard]] uint32_t bootFailureCount() const;

    // Display & Adaptive Resolution Engine
    void setPhysicalDisplay(int32_t physW, int32_t physH, int32_t dpi);
    DisplayMetrics resolveAppViewport(int32_t targetLogicalW, int32_t targetLogicalH, ScaleMode mode);
    [[nodiscard]] DisplayMetrics currentViewport() const;
    void setDisplayBrightness(uint8_t percent);

    // Keypad / Input HAL delegation
    void pushKey(NokiaKeyCode code, bool pressed);
    bool pollKey(NokiaHalKeyEvent& outEvent);
    bool handleStandbyKey(NokiaKeyCode code, bool isLongPress);
    [[nodiscard]] uint64_t totalKeyEvents() const;

    // Audio / Power / Storage / Timer HAL delegation
    void playBeep(uint32_t freqHz, uint32_t durationMs);
    void vibrate(uint32_t durationMs);
    void setTorch(bool enabled);
    bool toggleTorch();
    [[nodiscard]] bool isTorchOn() const;
    [[nodiscard]] uint8_t batteryPercent() const;
    [[nodiscard]] bool isCharging() const;
    [[nodiscard]] uint64_t uptimeMs() const;

    // SMTP Email OS Service
    [[nodiscard]] NokiaMailAppMode mailMode() const;
    void setMailMode(NokiaMailAppMode mode);
    void setMailSmtpConfig(const NokiaSmtpConfig& cfg);
    [[nodiscard]] NokiaSmtpConfig mailSmtpConfig() const;
    [[nodiscard]] bool isMailSmtpConfigured() const;
    [[nodiscard]] std::string mailBuildRfc5322(
        const std::string& fromEmail,
        const std::string& fromName,
        const std::string& toEmail,
        const std::string& subject,
        const std::string& body,
        const std::string& dateRfc2822
    ) const;

    // Media playback HAL + Pure C++20 Music & Video Player OS Service
    bool mediaOpen(const char* path, NokiaMediaKind kind);
    bool mediaPlay();
    bool mediaPause();
    void mediaStop();
    bool mediaSeekMs(uint64_t positionMs);
    void mediaSetVolume(uint8_t percent);
    void mediaSetMuted(bool muted);
    [[nodiscard]] NokiaMediaState mediaState() const;
    [[nodiscard]] uint64_t mediaPositionMs() const;
    [[nodiscard]] uint64_t mediaDurationMs() const;

    [[nodiscard]] static bool mediaIsAudioFile(const std::string& name, const std::string& mimeType, const std::string& folder);
    [[nodiscard]] static bool mediaIsVideoFile(const std::string& name, const std::string& mimeType, const std::string& folder);
    [[nodiscard]] static NokiaMediaKind mediaClassifyKind(const std::string& name, const std::string& mimeType, const std::string& folder);
    [[nodiscard]] static MediaKeyAction mediaHandleMusicKey(NokiaKeyCode code, bool isLongPress, bool isRepeat) noexcept;
    [[nodiscard]] static MediaKeyAction mediaHandleVideoKey(NokiaKeyCode code, bool isLongPress, bool isRepeat) noexcept;
    [[nodiscard]] static uint64_t mediaSeekDeltaForKey(bool isForward, bool isRepeat) noexcept;

    void musicSetPlaylist(const std::vector<NokiaMediaTrack>& tracks);
    [[nodiscard]] NokiaMusicPlayerState musicState() const;
    bool musicOpen(int64_t fileId, const std::string& path, const std::string& name, int32_t indexInList);
    bool musicPlay();
    bool musicPause();
    void musicStop();
    uint64_t musicSeekBy(int64_t deltaMs);
    uint64_t musicSeekTo(uint64_t positionMs);
    int32_t musicSelectTrack(int32_t index);
    int32_t musicStepTrack(int32_t delta);
    int32_t musicNextIndexOnComplete(uint64_t randomSeed);
    uint8_t musicSetVolume(int32_t percent);
    uint8_t musicAdjustVolume(int32_t delta);
    void musicSetRepeat(bool enabled);
    bool musicToggleRepeat();
    void musicSetRepeatMode(int32_t mode);
    int32_t musicCycleRepeatMode();
    [[nodiscard]] int32_t musicRepeatMode() const;
    void musicSetShuffle(bool enabled);
    bool musicToggleShuffle();
    void musicSyncState(NokiaMediaState state, uint64_t positionMs, uint64_t durationMs, const std::string& error = "");

    void videoSetPlaylist(const std::vector<NokiaMediaTrack>& tracks);
    [[nodiscard]] NokiaVideoPlayerState videoState() const;
    bool videoOpen(int64_t fileId, const std::string& path, const std::string& name, int32_t indexInList);
    bool videoPlay();
    bool videoPause();
    void videoStop();
    uint64_t videoSeekBy(int64_t deltaMs);
    uint64_t videoSeekTo(uint64_t positionMs);
    int32_t videoStep(int32_t delta);
    uint8_t videoSetVolume(int32_t percent);
    uint8_t videoAdjustVolume(int32_t delta);
    void videoSetMuted(bool muted);
    bool videoToggleMute();
    void videoSyncState(NokiaMediaState state, uint64_t positionMs, uint64_t durationMs, const std::string& error = "");

    // Camera HAL + Nokia S40 OS Camera Service delegation (V4L2 on Linux / CameraX in Android APK host)
    [[nodiscard]] bool cameraAvailable() const;
    bool cameraOpen(bool frontLens, NokiaCameraMode mode = NOKIA_CAMERA_STILL);
    void cameraClose();
    bool cameraCapturePhoto(const char* outPath);
    bool cameraStartRecording(const char* outPath);
    bool cameraStopRecording();
    bool cameraPauseRecording(bool paused);
    float cameraSetZoom(float zoomRatio);
    float cameraAdjustZoom(float delta);
    bool cameraSwitchLens(bool frontLens);
    bool cameraSetMode(NokiaCameraMode mode);
    NokiaCameraFilter cameraCycleFilter();
    NokiaCameraQuality cameraCycleQuality();
    NokiaCameraSize cameraCycleSize();
    NokiaCameraWhiteBalance cameraCycleWhiteBalance();
    int32_t cameraCycleTimer();
    bool cameraToggleNightMode();
    void cameraSetGrid(bool enabled);
    bool cameraToggleGrid();
    bool cameraToggleSounds();
    void cameraSetFlash(bool enabled);
    CameraKeyAction handleCameraKey(NokiaKeyCode code);
    [[nodiscard]] NokiaCameraState cameraState() const;

    // File Manager OS Service delegation
    void fsSetStorageRoot(NokiaStorageVolume volume, const std::string& rootPath, bool mounted);
    [[nodiscard]] bool fsIsStorageMounted(NokiaStorageVolume volume) const;
    [[nodiscard]] std::string fsStorageRoot(NokiaStorageVolume volume) const;
    [[nodiscard]] std::vector<NokiaFsEntry> fsListEntries(
        NokiaStorageVolume volume,
        const std::string& relPath,
        FileSortOrder sortOrder = FileSortOrder::DATE,
        const std::string& searchQuery = ""
    ) const;
    [[nodiscard]] NokiaVolumeStats fsVolumeStats(NokiaStorageVolume volume) const;
    bool fsCreateFolder(
        NokiaStorageVolume volume,
        const std::string& parentRelPath,
        const std::string& folderName,
        std::string& outRelPath
    ) const;
    bool fsRenameEntry(
        NokiaStorageVolume volume,
        const std::string& relPath,
        const std::string& newName,
        std::string& outNewRelPath
    ) const;
    bool fsCopyEntry(
        NokiaStorageVolume srcVolume,
        const std::string& srcRelPath,
        NokiaStorageVolume dstVolume,
        const std::string& dstParentRelPath,
        const std::string& preferredName,
        std::string& outDestRelPath
    ) const;
    bool fsMoveEntry(
        NokiaStorageVolume srcVolume,
        const std::string& srcRelPath,
        NokiaStorageVolume dstVolume,
        const std::string& dstParentRelPath,
        std::string& outDestRelPath
    ) const;
    bool fsDeleteEntry(NokiaStorageVolume volume, const std::string& relPath) const;
    bool fsWriteTextFile(
        NokiaStorageVolume volume,
        const std::string& parentRelPath,
        const std::string& fileName,
        const std::string& content,
        std::string& outRelPath
    ) const;
    void fsSetClipboard(
        FileClipboardOp op,
        NokiaStorageVolume sourceVolume,
        const std::string& sourceRelPath,
        const std::string& displayName,
        bool isDirectory
    );
    void fsClearClipboard();
    [[nodiscard]] NokiaFileClipboard fsClipboard() const;
    bool fsPasteClipboard(
        NokiaStorageVolume dstVolume,
        const std::string& dstParentRelPath,
        std::string& outDestRelPath
    );
    [[nodiscard]] FileSortOrder fsSortOrder() const;
    FileSortOrder fsCycleSortOrder();
    [[nodiscard]] static JarValidationStatus fsValidateJarSize(uint64_t sizeBytes) noexcept;
    [[nodiscard]] static JarValidationStatus fsValidateJarFile(const std::string& absPath, uint64_t* outSizeBytes = nullptr);

    // Telephony, SIM, MMI/USSD & SMS/MMS OS Service delegation
    [[nodiscard]] static std::string telNormalizePhoneNumber(const std::string& raw);
    [[nodiscard]] static bool telIsEmergencyNumber(const std::string& raw);
    [[nodiscard]] static std::string telEmergencyServiceLabel(const std::string& raw);
    [[nodiscard]] static bool telIsInternationalNumber(const std::string& raw);
    [[nodiscard]] static CallAuthResult telEvaluateCallPolicy(
        const std::string& rawNumber,
        bool flightMode,
        NokiaSimState simState,
        bool pukBlocked,
        bool barOutgoing,
        bool barInternational,
        bool fixedDialling,
        bool numberInContacts
    );
    [[nodiscard]] static ParsedMmiCommand telParseMmiCommand(const std::string& raw);
    [[nodiscard]] static bool telIsGsm7Text(const std::string& utf8Text);
    [[nodiscard]] static SmsSegmentMetrics telCalculateSmsSegments(const std::string& utf8Text);
    [[nodiscard]] static int32_t telEstimateMmsSizeKb(
        const std::string& subjectUtf8,
        const std::string& bodyUtf8,
        int32_t attachmentSizeKb
    );
    [[nodiscard]] static std::string telBuildVCard21(
        const std::string& name,
        const std::string& phone,
        const std::string& phone2,
        const std::string& email
    );
    [[nodiscard]] static bool telIsValidDtmfChar(char ch) noexcept;
    [[nodiscard]] static std::string telAppendDtmfDigit(const std::string& currentBuffer, char ch);
    [[nodiscard]] static std::string telBackspaceDtmfDigit(const std::string& currentBuffer);

    // Sandbox Permission OS Service delegation
    [[nodiscard]] static bool permSupportsOneTime(NokiaSandboxPermission perm) noexcept;
    [[nodiscard]] static NokiaPermissionDecision permNextDecisionCycle(NokiaPermissionDecision cur) noexcept;
    [[nodiscard]] static int32_t permMapMidpToken(const std::string& rawToken);
    [[nodiscard]] static std::vector<int32_t> permDeclaredFromManifest(const std::string& rawManifest);
    void permSetSessionGrant(const std::string& appId, int32_t permId, bool granted);
    [[nodiscard]] bool permHasSessionGrant(const std::string& appId, int32_t permId) const;
    void permClearSessionForApp(const std::string& appId);
    void permClearAllSessions();

    // Live Radio OS Service delegation
    void radioSetStations(const std::vector<NokiaRadioStation>& stations);
    void radioClearStations();
    [[nodiscard]] int32_t radioStationCount() const;
    [[nodiscard]] int32_t radioCurrentIndex() const;
    [[nodiscard]] int32_t radioSelectStation(int32_t index);
    [[nodiscard]] int32_t radioStepStation(int32_t delta);
    [[nodiscard]] NokiaRadioStation radioCurrentStation() const;
    void radioSetPlayState(RadioPlayState state);
    [[nodiscard]] RadioPlayState radioPlayState() const;
    void radioSetLastError(const std::string& error);
    [[nodiscard]] std::string radioLastError() const;
    void radioSetLoudspeaker(bool enabled);
    [[nodiscard]] bool radioIsLoudspeaker() const;
    void radioSetTunerMode(RadioTunerMode mode);
    [[nodiscard]] RadioTunerMode radioTunerMode() const;
    [[nodiscard]] bool radioIsHwAvailable() const;
    bool radioHwOpen();
    void radioHwClose();
    int32_t radioSetHwFreqKhz(int32_t freqKhz);
    [[nodiscard]] int32_t radioHwFreqKhz() const;
    int32_t radioStepHwFreq(int32_t deltaSteps);
    int32_t radioHwSeek(bool upward);
    [[nodiscard]] int32_t radioHwSignal();
    [[nodiscard]] static std::string radioFormatFreqMhz(int32_t freqKhz);
    [[nodiscard]] static bool radioIsValidStreamUrl(const std::string& url, bool requireHttps = true);
    [[nodiscard]] static std::string radioBuildApiSearchUrl(
        const std::string& host,
        const std::string& countryCode,
        const std::string& query,
        int32_t limit = 25
    );

    // Calculator OS Service delegation
    [[nodiscard]] static double calcEvaluateBinary(double a, double b, const std::string& op) noexcept;
    [[nodiscard]] static double calcEvaluateUnary(double value, const std::string& fn) noexcept;
    [[nodiscard]] static double calcEvaluatePercent(
        double prev,
        bool hasPrev,
        const std::string& prevOp,
        double current
    ) noexcept;
    [[nodiscard]] static std::string calcFormatNumber(double value);

    // Theme & Wallpaper OS Service delegation
    [[nodiscard]] static std::string themeResolveId(const std::string& rawId);
    [[nodiscard]] static std::string themeResolveWallpaperId(const std::string& rawId);
    [[nodiscard]] static NokiaThemePalette themePaletteForId(const std::string& rawId);
    [[nodiscard]] static std::string themeMatchingWallpaper(const std::string& rawThemeId);
    [[nodiscard]] static std::string themeNormalizeStandbyFontColor(const std::string& rawColor);
    [[nodiscard]] static bool themeIsStandbyScrimLight(const std::string& rawFontColor) noexcept;
    void themeSetActive(const std::string& rawId);
    [[nodiscard]] std::string themeActiveId() const;
    void themeSetActiveWallpaper(const std::string& rawId);
    [[nodiscard]] std::string themeActiveWallpaperId() const;

    // Sound Profile OS Service delegation
    [[nodiscard]] static NokiaProfileDefaults profileDefaultsFor(const std::string& rawId);

    // Multi-Tap & T9 Input OS Service delegation
    [[nodiscard]] static int32_t inputNextMode(int32_t mode) noexcept;
    [[nodiscard]] static int32_t inputDefaultModeForType(int32_t inputType) noexcept;
    [[nodiscard]] static bool inputIsNumericOnlyType(int32_t inputType) noexcept;
    [[nodiscard]] static bool inputIsPasswordType(int32_t inputType) noexcept;
    [[nodiscard]] static bool inputAllowsModeSwitch(int32_t inputType) noexcept;
    [[nodiscard]] static int32_t inputTypeFromHtmlType(const std::string& htmlType) noexcept;
    [[nodiscard]] static std::string inputFormatDateDigits(const std::string& rawDigits);
    [[nodiscard]] static std::string inputFormatTimeDigits(const std::string& rawDigits);
    [[nodiscard]] static std::string inputBadgeFor(int32_t mode, const std::string& langCode);
    [[nodiscard]] static std::vector<std::string> inputT9Candidates(const std::string& digits);
    [[nodiscard]] static std::string inputCharForMultiTap(
        char keyChar,
        int32_t tapCount,
        int32_t mode,
        const std::string& langCode
    );
    [[nodiscard]] static const std::vector<std::string>& inputEmojiPalette();
    [[nodiscard]] static const std::vector<std::string>& inputSymbolPalette();
    [[nodiscard]] static NokiaInputService::SymbolPickerNavResult inputSymbolPickerHandleKey(
        int32_t activeTab,
        bool inTabBar,
        int32_t selectedIndex,
        int32_t keyCode
    ) noexcept;

    // Connectivity OS Service delegation (Bluetooth, Wi-Fi, Hotspot, Mobile Data, Flight, USB, Location)
    void connSyncState(const NokiaConnectivityState& state);
    [[nodiscard]] NokiaConnectivityState connState() const;
    [[nodiscard]] std::string connStatusSummary() const;
    [[nodiscard]] static ConnectivityPolicyResult connCanEnableBluetooth(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult connCanEnableWifi(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult connCanEnableMobileData(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult connCanEnableLocation(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult connCanEnableHotspot(
        bool flightMode,
        const std::string& ssid,
        const std::string& password,
        const std::string& security
    );
    [[nodiscard]] static bool connIsValidHotspotPassword(
        const std::string& password,
        const std::string& security
    ) noexcept;
    [[nodiscard]] static std::string connCycleHotspotSecurity(const std::string& current);
    [[nodiscard]] static std::string connNormalizeUsbMode(const std::string& rawMode);

    // Bluetooth scan, pair, connect, OBEX file send & HAL delegation
    [[nodiscard]] static bool btIsValidAddress(const std::string& raw) noexcept;
    [[nodiscard]] static std::string btNormalizeAddress(const std::string& raw);
    void btSetScanning(bool scanning, const std::string& error = "");
    [[nodiscard]] bool btIsScanning() const;
    [[nodiscard]] std::string btLastError() const;
    bool btUpsertDevice(const NokiaBtDeviceInfo& dev);
    void btReplaceDevices(const std::vector<NokiaBtDeviceInfo>& devices);
    bool btRemoveDevice(const std::string& rawAddress);
    void btClearScanResults();
    [[nodiscard]] std::vector<NokiaBtDeviceInfo> btPairedDevices() const;
    [[nodiscard]] std::vector<NokiaBtDeviceInfo> btDiscoveredDevices() const;
    [[nodiscard]] std::vector<NokiaBtDeviceInfo> btAllDevices() const;
    [[nodiscard]] bool btFindDevice(const std::string& rawAddress, NokiaBtDeviceInfo& out) const;
    bool btMarkPaired(const std::string& rawAddress, bool paired);
    bool btMarkConnected(const std::string& rawAddress, bool connected);
    [[nodiscard]] bool btHwAvailable() const;
    [[nodiscard]] bool btHwEnabled() const;
    bool btHwSetEnabled(bool enabled);
    bool btHwSetDiscoverable(bool discoverable, uint32_t timeoutSec = 120u);
    bool btHwSetName(const std::string& name);
    bool btHwStartScan();
    void btHwStopScan();
    [[nodiscard]] bool btHwIsScanning() const;
    int32_t btHwSyncDevicesFromHal();
    bool btHwPair(const std::string& rawAddress);
    bool btHwUnpair(const std::string& rawAddress);
    bool btHwConnect(const std::string& rawAddress);
    void btHwDisconnect(const std::string& rawAddress);
    bool btHwSendFile(const std::string& rawAddress, const std::string& filePath);

    // Wi-Fi (WLAN) & Hotspot OS Service + HAL delegation
    [[nodiscard]] static bool wifiIsValidSsid(const std::string& raw);
    [[nodiscard]] static std::string wifiNormalizeSsid(const std::string& raw);
    [[nodiscard]] static std::string wifiSecurityLabel(NokiaWifiSecType sec);
    void wifiSetScanning(bool scanning, const std::string& error = "");
    [[nodiscard]] bool wifiIsScanning() const;
    [[nodiscard]] std::string wifiLastError() const;
    bool wifiUpsertNetwork(const NokiaWifiNetworkInfo& net);
    void wifiReplaceNetworks(const std::vector<NokiaWifiNetworkInfo>& networks);
    void wifiClearScanResults();
    [[nodiscard]] std::vector<NokiaWifiNetworkInfo> wifiAllNetworks() const;
    [[nodiscard]] bool wifiFindNetwork(const std::string& rawSsid, NokiaWifiNetworkInfo& out) const;
    bool wifiMarkConnected(const std::string& rawSsid, bool connected);
    bool wifiForgetNetwork(const std::string& rawSsid);
    [[nodiscard]] std::string wifiConnectedSsid() const;
    [[nodiscard]] bool wifiHwAvailable() const;
    [[nodiscard]] bool wifiHwEnabled() const;
    bool wifiHwSetEnabled(bool enabled);
    bool wifiHwStartScan();
    [[nodiscard]] bool wifiHwIsScanning() const;
    int32_t wifiHwSyncNetworksFromHal();
    bool wifiHwConnect(const std::string& ssid, const std::string& password, NokiaWifiSecType security);
    void wifiHwDisconnect();
    bool wifiHwForget(const std::string& ssid);

    void hotspotSyncTelemetry(int32_t clientCount, const std::string& gatewayIp, const std::string& error = "");
    [[nodiscard]] int32_t hotspotClientCount() const;
    [[nodiscard]] std::string hotspotGatewayIp() const;
    [[nodiscard]] std::string hotspotLastError() const;
    [[nodiscard]] bool hotspotHwAvailable() const;
    [[nodiscard]] bool hotspotHwActive() const;
    bool hotspotHwSetEnabled(bool enabled, const std::string& ssid, const std::string& password, const std::string& security);
    void hotspotHwSyncFromHal();

    // Settings OS Service delegation (Language, 12h/24h Time, APN, Dual SIM)
    void settingsSyncState(const NokiaSettingsState& state);
    [[nodiscard]] NokiaSettingsState settingsState() const;
    [[nodiscard]] std::string settingsStatusSummary() const;
    [[nodiscard]] static std::string settingsNormalizeLanguageCode(const std::string& rawCode);
    [[nodiscard]] static std::string settingsLanguageLabel(const std::string& rawCode);
    [[nodiscard]] static bool settingsIsRtlLanguage(const std::string& rawCode);
    [[nodiscard]] static const NokiaLocaleStrings& localeStringsFor(std::string_view langCode) noexcept;
    [[nodiscard]] static std::string settingsNormalizeDateFormat(const std::string& rawFormat);
    [[nodiscard]] static std::string settingsFormatTimeHm(int32_t hour24, int32_t minute, bool time24h);
    [[nodiscard]] static bool settingsIsValidApn(const std::string& rawApn) noexcept;
    [[nodiscard]] static bool settingsIsValidProxyPort(int32_t port) noexcept;
    [[nodiscard]] static std::string settingsNormalizeApnAuth(const std::string& rawAuth);
    [[nodiscard]] static std::string settingsNormalizeDualSimMode(const std::string& rawMode);
    [[nodiscard]] static SimSlotResolution settingsResolveSimSlot(
        SimActionKind kind,
        const std::string& dualSimMode,
        const std::string& defaultPref,
        bool sim1Ready,
        bool sim2Ready
    );

    // Accessibility OS Service delegation
    void a11ySetProvider(const NokiaAccessibilityOps* ops);
    NokiaA11yConfig a11ySetConfig(const NokiaA11yConfig& config);
    [[nodiscard]] NokiaA11yConfig a11yConfig() const;
    [[nodiscard]] bool a11yIsScreenReaderActive() const;
    [[nodiscard]] bool a11yShouldAnnounce(const std::string& message) const;
    [[nodiscard]] bool a11yShouldSpeak(const std::string& message) const;
    void a11yRecordAnnouncement(const std::string& message);
    [[nodiscard]] std::string a11yLastAnnouncement() const;
    [[nodiscard]] std::string a11yStatusSummary() const;
    NokiaServiceStatus a11yAnnounce(const std::string& message,
                                    NokiaA11yPriority priority = NokiaA11yPriority::NOKIA_A11Y_POLITE);
    NokiaServiceStatus a11ySpeak(const std::string& message, bool interruptPrevious = true);
    void a11yStopSpeaking();

    // Emergency Alerts (WEA / Cell Broadcast) OS Service delegation
    void alertSyncConfig(const EmergencyAlertConfig& config);
    [[nodiscard]] EmergencyAlertConfig alertConfig() const;
    [[nodiscard]] static bool alertCanDisableCategory(int32_t categoryId) noexcept;
    [[nodiscard]] static bool alertIsMandatoryCategory(int32_t categoryId) noexcept;
    [[nodiscard]] static bool alertShouldOverrideSilent(int32_t categoryId) noexcept;
    [[nodiscard]] static int32_t alertChannelForCategory(int32_t categoryId) noexcept;
    [[nodiscard]] static std::string alertCategoryLabel(int32_t categoryId);
    [[nodiscard]] bool alertIsCategoryEnabled(int32_t categoryId) const;
    bool alertSetCategoryEnabled(int32_t categoryId, bool enabled);
    [[nodiscard]] bool alertShouldDisplay(int32_t categoryId) const;
    bool alertDispatch(
        int32_t categoryId,
        const std::string& titleUtf8,
        const std::string& bodyUtf8,
        int64_t timestampMs
    );
    [[nodiscard]] bool alertHasActive() const;
    [[nodiscard]] EmergencyAlertRecord alertActive() const;
    void alertDismissActive();
    [[nodiscard]] std::vector<EmergencyAlertRecord> alertHistory() const;
    void alertClearHistory();

    // CLDC 1.1 / MIDP 2.0 JVM Core Service delegation
    [[nodiscard]] static bool jvmParseClassSerialized(
        const uint8_t* bytes,
        size_t size,
        std::vector<uint8_t>& outSerialized,
        std::string& outError
    );
    [[nodiscard]] static int32_t jvmCountMethodArgs(const std::string& descriptor);
    [[nodiscard]] static std::vector<std::string> jvmMethodArgTypes(const std::string& descriptor);
    [[nodiscard]] static std::string jvmMethodReturnType(const std::string& descriptor);
    [[nodiscard]] static int32_t jvmMidpKeyToGameAction(int32_t keyCode) noexcept;
    [[nodiscard]] static int32_t jvmMidpGameActionToKeyCode(int32_t action) noexcept;
    [[nodiscard]] static std::string jvmMidpKeyName(int32_t keyCode);
    [[nodiscard]] static std::string jvmHostSuperClass(const std::string& internalName);

    // Hardware-agnostic RGBA_8888 compositor renderer (pixel order: R,G,B,A in memory)
    void renderAdaptiveCanvas(
        uint32_t* rgbaPixels,
        int32_t stridePixels,
        int32_t bufWidth,
        int32_t bufHeight,
        int32_t targetLogicalW,
        int32_t targetLogicalH,
        ScaleMode mode,
        int32_t tick
    );

    // Pure C++20 UI Navigation & State Engine (Phase 1)
    void uiResetToStandby();
    void uiPushScreen(
        const std::string& routeKey,
        const std::string& title = "",
        const std::string& leftSoft = "",
        const std::string& centerSoft = "",
        const std::string& rightSoft = "Back",
        int32_t itemCount = 0,
        int32_t initialIndex = 0
    );
    void uiReplaceTop(
        const std::string& routeKey,
        const std::string& title = "",
        const std::string& leftSoft = "",
        const std::string& centerSoft = "",
        const std::string& rightSoft = "Back",
        int32_t itemCount = 0,
        int32_t initialIndex = 0
    );
    bool uiPopBack();
    void uiPopToStandby();
    void uiSetSelectedIndex(int32_t index);
    void uiSetItemCount(int32_t count);
    void uiSetMainMenuGridMode(bool isGrid);
    void uiOpenContextMenu(int32_t itemCount, int32_t initialIndex = 0);
    void uiCloseContextMenu();
    void uiOpenDialog(bool isConfirm, bool confirmOnRight, const std::string& title = "");
    void uiCloseDialog();
    [[nodiscard]] int32_t uiActiveOverlay() const;
    [[nodiscard]] int32_t uiContextMenuIndex() const;
    [[nodiscard]] int32_t uiContextMenuCount() const;
    int32_t uiMoveSelection(int32_t delta, int32_t itemCount, bool wrap = true);
    [[nodiscard]] static int32_t uiMoveGrid3(int32_t currentIdx, int32_t size, int32_t keyCode) noexcept;
    [[nodiscard]] NokiaUiActionResult uiHandleKey(int32_t keyCode, int32_t itemCount);
    [[nodiscard]] NokiaUiActionResult uiHandleOverlayKey(int32_t keyCode);
    [[nodiscard]] std::string uiCurrentRoute() const;
    [[nodiscard]] std::string uiCurrentTitle() const;
    [[nodiscard]] int32_t uiCurrentSelectedIndex() const;
    [[nodiscard]] int32_t uiCurrentItemCount() const;
    [[nodiscard]] int32_t uiBackstackDepth() const;
    [[nodiscard]] NokiaUiSoftkeys uiCurrentSoftkeys() const;
    [[nodiscard]] std::vector<std::string> uiBackstackRoutes() const;
    [[nodiscard]] static int32_t uiMainMenuItemCount() noexcept;
    [[nodiscard]] static std::string uiMainMenuRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t uiSettingsHomeItemCount() noexcept;
    [[nodiscard]] static std::string uiSettingsHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t uiMessagingHomeItemCount() noexcept;
    [[nodiscard]] static std::string uiMessagingHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t uiCallRegisterHomeItemCount() noexcept;
    [[nodiscard]] static std::string uiCallRegisterHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t uiProfilesItemCount() noexcept;
    [[nodiscard]] static std::string uiProfileIdForIndex(int32_t index);
    [[nodiscard]] static int32_t uiMediaHomeItemCount() noexcept;
    [[nodiscard]] static std::string uiMediaHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t uiOrganiserHomeItemCount() noexcept;
    [[nodiscard]] static std::string uiOrganiserHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t uiWebHomeItemCount() noexcept;
    [[nodiscard]] static std::string uiWebHomeRouteForIndex(int32_t index);
    [[nodiscard]] static int32_t uiShortcutsItemCount() noexcept;
    [[nodiscard]] static std::string uiShortcutIdForIndex(int32_t index);
    [[nodiscard]] std::string uiStatusSummary() const;
    bool uiRenderFramebuffer(
        uint32_t* pixels,
        int32_t stridePx,
        int32_t width,
        int32_t height,
        const NokiaFbRenderState& state
    ) const;

    // Pure C++20 Photo Editor OS Service
    void editorOpen(int64_t fileId);
    void editorClearSource();
    void editorSetSourcePixels(
        const uint32_t* rgbaPixels,
        int32_t stridePx,
        int32_t width,
        int32_t height
    );
    [[nodiscard]] NokiaPhotoEditState editorStateCopy() const;
    PhotoEditorKeyResult editorHandleKey(NokiaKeyCode code, bool isLongPress, int32_t repeatCount);
    void editorSetOverlayTextAndMove(const std::string& rawText);
    void editorClearText();
    void editorUndo();
    void editorResetAll();
    void editorEnterMode(PhotoEditorMode mode);
    void editorSelectTool(int32_t toolIdx);
    void editorSetTextStyle(PhotoEditorTextStyle style);
    void editorSetTextColor(PhotoEditorTextColor color);
    void editorSetBrightness(int32_t value);
    void editorSetFilter(PhotoEditorFilter filter);
    void editorRotateDraftBy(int32_t deltaDeg);
    void editorToggleDraftFlip(bool horizontal);
    [[nodiscard]] bool editorHasChanges() const;
    bool editorRenderExportRgba(
        const uint32_t* highResSrc,
        int32_t highResStridePx,
        int32_t highResW,
        int32_t highResH,
        std::vector<uint32_t>& outRgba,
        int32_t& outW,
        int32_t& outH
    ) const;
    bool editorLoadFile(
        const std::string& path,
        int32_t maxDim = 640,
        std::string* outError = nullptr,
        int64_t expectedFileId = -1
    );
    bool editorSaveEditedJpeg(
        const std::string& srcPath,
        const std::string& dstPath,
        int32_t maxDim = 1280,
        int32_t quality = 90,
        std::string* outError = nullptr
    ) const;

    [[nodiscard]] std::string gpuOpenGlVersion() const;
    [[nodiscard]] std::string telemetrySummary() const;

    // Master C++20 OS Runtime Entrypoints (Zero Android/Kotlin Screen or State Logic)
    void osOnKey(NokiaKeyCode code, bool isLongPress, int32_t repeatCount, bool isRelease, uint64_t nowMs);
    void osTick(uint64_t nowMs);
    bool osRenderFramebuffer(uint32_t* rgbaPixels, int32_t stridePixels, int32_t width, int32_t height);
    void osOpenTextInput(const TextInputConfig& cfg, std::function<void(const std::string&)> onCommit);
    void osSubmitPickedFile(const std::string& path, const std::string& name, const std::string& mime, int32_t sizeKb);
    void osUpdateHostSurfaceStatus(int32_t mediaState, uint64_t posMs, uint64_t durMs, const std::string& error);
    void osBrowserNavigationEvent(const std::string& url, const std::string& title, int32_t progressPct);
    [[nodiscard]] NokiaHostSurfaceMode osActiveSurfaceMode() const;
    [[nodiscard]] std::string osActiveSurfaceArg() const;
    [[nodiscard]] bool osIsKeypadLocked() const;
    [[nodiscard]] NokiaOsRuntime& osRuntime();
    [[nodiscard]] const NokiaOsRuntime& osRuntime() const;

private:
    friend class NokiaOsRuntime;
    uint64_t halMonotonicMs() const;
    void loadBootJournalUnlocked();
    void persistBootJournalUnlocked() const;

    mutable std::mutex mutex_;
    NokiaHalDevice hal_{};
    NokiaHalKeyQueue keyQueue_{};
    DisplayMetrics activeMetrics_{};
    NokiaCameraService cameraService_{};
    NokiaFileManagerService fileService_{};
    NokiaMailService mailService_{};
    NokiaPermissionService permissionService_{};
    NokiaRadioService radioService_{};
    NokiaMediaPlayerService mediaService_{};
    NokiaPhotoEditorService photoEditorService_{};
    NokiaThemeService themeService_{};
    NokiaConnectivityService connectivityService_{};
    NokiaSettingsService settingsService_{};
    NokiaEmergencyAlertService emergencyAlertService_{};
    NokiaAccessibility accessibilityService_{};
    NokiaUiEngine uiEngine_{};
    NokiaDatabase db_{};
    mutable bool gpuVersionProbed_ = false;
    mutable std::string cachedGpuVersion_;
    OsLifecycleState state_ = OsLifecycleState::BOOTING;
    NokiaBootMode activeBootMode_ = NokiaBootMode::NORMAL;
    uint32_t bootFailureCount_ = 0;
    bool uncleanBootPending_ = false;
    bool crashFlag_ = false;
    bool bootJournalLoaded_ = false;
    int32_t physW_ = 512;
    int32_t physH_ = 640;
    int32_t dpi_ = 240;
    uint64_t bootTimeMs_ = 0;
    uint64_t keyCount_ = 0;
    bool torchOn_ = false;
    bool initialized_ = false;
    mutable std::mutex runtimeMutex_;
    std::unique_ptr<NokiaOsRuntime> runtime_;
};

} // namespace nokia

#endif // NOKIA_OS_CORE_HPP
