#ifndef NOKIA_ACCESSIBILITY_HPP
#define NOKIA_ACCESSIBILITY_HPP

#include <mutex>
#include <string>
#include <string_view>
#include "../hal/nokia_platform_services.h"

namespace nokia {

/**
 * Non-blocking, platform-independent accessibility service for Nokia OS.
 * Supports high-contrast focus, clear selection highlight, configurable
 * pointer/long-press/key-repeat timing, screen-reader announcements, and TTS.
 */
class NokiaAccessibility {
public:
    NokiaAccessibility();

    void setProvider(const NokiaAccessibilityOps* ops);

    [[nodiscard]] static NokiaA11yConfig clampConfig(const NokiaA11yConfig& raw);
    void setConfig(const NokiaA11yConfig& config);
    [[nodiscard]] NokiaA11yConfig config() const;

    [[nodiscard]] bool isScreenReaderActive() const;
    [[nodiscard]] bool shouldAnnounce(std::string_view message) const;
    [[nodiscard]] bool shouldSpeak(std::string_view message) const;
    void recordAnnouncement(std::string_view message);
    [[nodiscard]] std::string lastAnnouncement() const;
    [[nodiscard]] std::string statusSummary() const;

    NokiaServiceStatus announce(std::string_view message,
                                NokiaA11yPriority priority = NokiaA11yPriority::NOKIA_A11Y_POLITE);
    NokiaServiceStatus speak(std::string_view message, bool interruptPrevious = true);
    void stopSpeaking();

private:
    mutable std::mutex mutex_;
    const NokiaAccessibilityOps* provider_ = nullptr;
    NokiaA11yConfig config_{};
    std::string lastAnnouncement_{};
};

} // namespace nokia

#endif // NOKIA_ACCESSIBILITY_HPP
