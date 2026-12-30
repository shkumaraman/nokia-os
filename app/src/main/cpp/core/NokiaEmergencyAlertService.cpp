#include "NokiaEmergencyAlertService.hpp"

#include <algorithm>

namespace nokia {

namespace {

std::string truncateUtf8Safe(const std::string& input, size_t maxBytes) {
    if (input.size() <= maxBytes) return input;
    size_t end = maxBytes;
    while (end > 0 && (static_cast<unsigned char>(input[end]) & 0xC0u) == 0x80u) {
        --end;
    }
    return input.substr(0, end);
}

EmergencyAlertCategory clampCategory(int32_t categoryId) noexcept {
    switch (categoryId) {
        case 0: return EmergencyAlertCategory::NATIONAL_MANDATORY;
        case 1: return EmergencyAlertCategory::EXTREME_THREAT;
        case 2: return EmergencyAlertCategory::SEVERE_THREAT;
        case 3: return EmergencyAlertCategory::AMBER_ALERT;
        case 4: return EmergencyAlertCategory::TEST_ALERT;
        default: return EmergencyAlertCategory::NATIONAL_MANDATORY;
    }
}

} // namespace

void NokiaEmergencyAlertService::syncConfig(const EmergencyAlertConfig& cfg) {
    config_ = cfg;
    config_.nationalMandatoryAlwaysOn = true; // Never allow National Mandatory to be disabled
}

EmergencyAlertConfig NokiaEmergencyAlertService::config() const noexcept {
    return config_;
}

bool NokiaEmergencyAlertService::canDisableCategory(int32_t categoryId) noexcept {
    return clampCategory(categoryId) != EmergencyAlertCategory::NATIONAL_MANDATORY;
}

bool NokiaEmergencyAlertService::isMandatoryCategory(int32_t categoryId) noexcept {
    return clampCategory(categoryId) == EmergencyAlertCategory::NATIONAL_MANDATORY;
}

bool NokiaEmergencyAlertService::shouldOverrideSilent(int32_t categoryId) noexcept {
    switch (clampCategory(categoryId)) {
        case EmergencyAlertCategory::NATIONAL_MANDATORY:
        case EmergencyAlertCategory::EXTREME_THREAT:
        case EmergencyAlertCategory::SEVERE_THREAT:
            return true;
        case EmergencyAlertCategory::AMBER_ALERT:
        case EmergencyAlertCategory::TEST_ALERT:
            return false;
    }
    return false;
}

int32_t NokiaEmergencyAlertService::channelForCategory(int32_t categoryId) noexcept {
    switch (clampCategory(categoryId)) {
        case EmergencyAlertCategory::NATIONAL_MANDATORY: return 4370;
        case EmergencyAlertCategory::EXTREME_THREAT: return 4371;
        case EmergencyAlertCategory::SEVERE_THREAT: return 4375;
        case EmergencyAlertCategory::AMBER_ALERT: return 4379;
        case EmergencyAlertCategory::TEST_ALERT: return 4380;
    }
    return 4370;
}

EmergencyAlertCategory NokiaEmergencyAlertService::categoryForChannel(int32_t channelId) noexcept {
    if (channelId == 4370 || channelId == 919 || channelId == 4383) {
        return EmergencyAlertCategory::NATIONAL_MANDATORY;
    }
    if (channelId >= 4371 && channelId <= 4374) return EmergencyAlertCategory::EXTREME_THREAT;
    if (channelId >= 4375 && channelId <= 4378) return EmergencyAlertCategory::SEVERE_THREAT;
    if (channelId == 4379 || channelId == 4392) return EmergencyAlertCategory::AMBER_ALERT;
    if (channelId == 4380 || channelId == 4381 || channelId == 4398) return EmergencyAlertCategory::TEST_ALERT;
    return EmergencyAlertCategory::NATIONAL_MANDATORY;
}

std::string NokiaEmergencyAlertService::categoryLabel(int32_t categoryId) {
    switch (clampCategory(categoryId)) {
        case EmergencyAlertCategory::NATIONAL_MANDATORY: return "National alert (Mandatory)";
        case EmergencyAlertCategory::EXTREME_THREAT: return "Extreme threat";
        case EmergencyAlertCategory::SEVERE_THREAT: return "Severe threat";
        case EmergencyAlertCategory::AMBER_ALERT: return "AMBER alert";
        case EmergencyAlertCategory::TEST_ALERT: return "Test alert";
    }
    return "Emergency alert";
}

bool NokiaEmergencyAlertService::isCategoryEnabled(int32_t categoryId) const noexcept {
    switch (clampCategory(categoryId)) {
        case EmergencyAlertCategory::NATIONAL_MANDATORY: return true;
        case EmergencyAlertCategory::EXTREME_THREAT: return config_.extremeAlertsEnabled;
        case EmergencyAlertCategory::SEVERE_THREAT: return config_.severeAlertsEnabled;
        case EmergencyAlertCategory::AMBER_ALERT: return config_.amberAlertsEnabled;
        case EmergencyAlertCategory::TEST_ALERT: return config_.testAlertsEnabled;
    }
    return true;
}

bool NokiaEmergencyAlertService::setCategoryEnabled(int32_t categoryId, bool enabled) noexcept {
    const EmergencyAlertCategory cat = clampCategory(categoryId);
    if (cat == EmergencyAlertCategory::NATIONAL_MANDATORY) {
        config_.nationalMandatoryAlwaysOn = true;
        return false; // Mandatory alerts cannot be disabled
    }
    switch (cat) {
        case EmergencyAlertCategory::EXTREME_THREAT:
            config_.extremeAlertsEnabled = enabled;
            return true;
        case EmergencyAlertCategory::SEVERE_THREAT:
            config_.severeAlertsEnabled = enabled;
            return true;
        case EmergencyAlertCategory::AMBER_ALERT:
            config_.amberAlertsEnabled = enabled;
            return true;
        case EmergencyAlertCategory::TEST_ALERT:
            config_.testAlertsEnabled = enabled;
            return true;
        case EmergencyAlertCategory::NATIONAL_MANDATORY:
            return false;
    }
    return false;
}

bool NokiaEmergencyAlertService::shouldDisplayAlert(int32_t categoryId) const noexcept {
    return isCategoryEnabled(categoryId);
}

bool NokiaEmergencyAlertService::dispatchAlert(
    int32_t categoryId,
    const std::string& titleUtf8,
    const std::string& bodyUtf8,
    int64_t timestampMs
) {
    if (!shouldDisplayAlert(categoryId)) {
        return false;
    }
    const EmergencyAlertCategory cat = clampCategory(categoryId);
    EmergencyAlertRecord rec;
    rec.id = nextAlertId_++;
    rec.channelId = channelForCategory(categoryId);
    rec.category = cat;
    rec.title = titleUtf8.empty() ? categoryLabel(categoryId) : truncateUtf8Safe(titleUtf8, kMaxTitleBytes);
    rec.body = truncateUtf8Safe(bodyUtf8, kMaxBodyBytes);
    rec.timestampMs = timestampMs;
    rec.acknowledged = false;

    active_ = rec;
    hasActive_ = true;

    history_.insert(history_.begin(), rec);
    if (history_.size() > kMaxHistory) {
        history_.resize(kMaxHistory);
    }
    return true;
}

bool NokiaEmergencyAlertService::hasActiveAlert() const noexcept {
    return hasActive_;
}

EmergencyAlertRecord NokiaEmergencyAlertService::activeAlert() const {
    return active_;
}

void NokiaEmergencyAlertService::dismissActiveAlert() {
    if (!hasActive_) return;
    active_.acknowledged = true;
    for (auto& item : history_) {
        if (item.id == active_.id) {
            item.acknowledged = true;
            break;
        }
    }
    hasActive_ = false;
}

std::vector<EmergencyAlertRecord> NokiaEmergencyAlertService::history() const {
    return history_;
}

void NokiaEmergencyAlertService::clearHistory() {
    history_.clear();
}

} // namespace nokia
