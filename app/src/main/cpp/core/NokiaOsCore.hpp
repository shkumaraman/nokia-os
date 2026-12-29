#ifndef NOKIA_OS_CORE_HPP
#define NOKIA_OS_CORE_HPP

#include <cstdint>
#include <mutex>
#include <string>
#include "NokiaDisplayEngine.hpp"
#include "NokiaCameraService.hpp"
#include "NokiaFileManagerService.hpp"
#include "NokiaMailService.hpp"
#include "NokiaTelephonyService.hpp"
#include "NokiaPermissionService.hpp"
#include "NokiaJvmCore.hpp"
#include "NokiaJvmInterpreter.hpp"
#include "../hal/nokia_hal.h"

namespace nokia {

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

    // Mail / Gmail WebApp OS Service
    [[nodiscard]] NokiaMailAppMode mailMode() const;
    void setMailMode(NokiaMailAppMode mode);
    [[nodiscard]] std::string mailInboxUrl() const;
    [[nodiscard]] std::string mailAccountUrl() const;
    [[nodiscard]] std::string mailComposeUrl(
        const std::string& to,
        const std::string& subject,
        const std::string& body
    ) const;
    [[nodiscard]] bool isTrustedGmailUrl(const std::string& url) const;
    [[nodiscard]] bool hasGoogleSessionCookie(const std::string& rawCookieHeader) const;

    // Media playback HAL delegation (Audio & Video Player)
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

    // Camera HAL + Nokia S40 OS Camera Service delegation (V4L2 on Linux / CameraX in Android APK host)
    [[nodiscard]] bool cameraAvailable() const;
    bool cameraOpen(bool frontLens, NokiaCameraMode mode = NOKIA_CAMERA_STILL);
    void cameraClose();
    bool cameraCapturePhoto(const char* outPath);
    bool cameraStartRecording(const char* outPath);
    bool cameraStopRecording();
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

    // Sandbox Permission OS Service delegation
    [[nodiscard]] static bool permSupportsOneTime(NokiaSandboxPermission perm) noexcept;
    [[nodiscard]] static NokiaPermissionDecision permNextDecisionCycle(NokiaPermissionDecision cur) noexcept;
    [[nodiscard]] static int32_t permMapMidpToken(const std::string& rawToken);
    [[nodiscard]] static std::vector<int32_t> permDeclaredFromManifest(const std::string& rawManifest);
    void permSetSessionGrant(const std::string& appId, int32_t permId, bool granted);
    [[nodiscard]] bool permHasSessionGrant(const std::string& appId, int32_t permId) const;
    void permClearSessionForApp(const std::string& appId);
    void permClearAllSessions();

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

    [[nodiscard]] std::string telemetrySummary() const;

private:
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
};

} // namespace nokia

#endif // NOKIA_OS_CORE_HPP
