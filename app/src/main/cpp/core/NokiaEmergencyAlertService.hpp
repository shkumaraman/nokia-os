#ifndef NOKIA_EMERGENCY_ALERT_SERVICE_HPP
#define NOKIA_EMERGENCY_ALERT_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class EmergencyAlertCategory : int32_t {
    NATIONAL_MANDATORY = 0, // Presidential / National alert (cannot be disabled)
    EXTREME_THREAT = 1,
    SEVERE_THREAT = 2,
    AMBER_ALERT = 3,
    TEST_ALERT = 4
};

struct EmergencyAlertConfig {
    bool nationalMandatoryAlwaysOn = true; // Invariant: locked ON
    bool extremeAlertsEnabled = true;
    bool severeAlertsEnabled = true;
    bool amberAlertsEnabled = true;
    bool testAlertsEnabled = false;
    bool alertSoundEnabled = true;
    bool alertVibrateEnabled = true;
};

struct EmergencyAlertRecord {
    int64_t id = 0;
    int32_t channelId = 4370;
    EmergencyAlertCategory category = EmergencyAlertCategory::NATIONAL_MANDATORY;
    std::string title;
    std::string body;
    int64_t timestampMs = 0;
    bool acknowledged = false;
};

/**
 * Pure C++20 Nokia S40 OS Wireless Emergency Alerts (WEA / Cell Broadcast) Service.
 * Zero dependency on Android SDK, JNI, or Kotlin.
 * - Enforces that NATIONAL_MANDATORY alerts can NEVER be turned off.
 * - Gates Extreme, Severe, AMBER, and Test alerts by user preferences.
 * - Safely preserves UTF-8 strings (Hindi/English/Emoji) with valid sequence truncation.
 */
class NokiaEmergencyAlertService {
public:
    static constexpr size_t kMaxHistory = 30;
    static constexpr size_t kMaxTitleBytes = 128;
    static constexpr size_t kMaxBodyBytes = 1024;

    NokiaEmergencyAlertService() = default;

    void syncConfig(const EmergencyAlertConfig& cfg);
    [[nodiscard]] EmergencyAlertConfig config() const noexcept;

    [[nodiscard]] static bool canDisableCategory(int32_t categoryId) noexcept;
    [[nodiscard]] static bool isMandatoryCategory(int32_t categoryId) noexcept;
    [[nodiscard]] static bool shouldOverrideSilent(int32_t categoryId) noexcept;
    [[nodiscard]] static int32_t channelForCategory(int32_t categoryId) noexcept;
    [[nodiscard]] static EmergencyAlertCategory categoryForChannel(int32_t channelId) noexcept;
    [[nodiscard]] static std::string categoryLabel(int32_t categoryId);

    [[nodiscard]] bool isCategoryEnabled(int32_t categoryId) const noexcept;
    bool setCategoryEnabled(int32_t categoryId, bool enabled) noexcept;
    [[nodiscard]] bool shouldDisplayAlert(int32_t categoryId) const noexcept;

    bool dispatchAlert(
        int32_t categoryId,
        const std::string& titleUtf8,
        const std::string& bodyUtf8,
        int64_t timestampMs
    );

    [[nodiscard]] bool hasActiveAlert() const noexcept;
    [[nodiscard]] EmergencyAlertRecord activeAlert() const;
    void dismissActiveAlert();

    [[nodiscard]] std::vector<EmergencyAlertRecord> history() const;
    void clearHistory();

private:
    EmergencyAlertConfig config_{};
    bool hasActive_ = false;
    EmergencyAlertRecord active_{};
    std::vector<EmergencyAlertRecord> history_;
    int64_t nextAlertId_ = 1;
};

} // namespace nokia

#endif // NOKIA_EMERGENCY_ALERT_SERVICE_HPP
