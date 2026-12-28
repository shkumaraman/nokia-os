#ifndef NOKIA_OS_CORE_HPP
#define NOKIA_OS_CORE_HPP

#include <cstdint>
#include <mutex>
#include <string>
#include "NokiaDisplayEngine.hpp"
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
