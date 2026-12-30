#include "NokiaAccessibility.hpp"

#include <algorithm>
#include <cctype>
#include <iomanip>
#include <sstream>

namespace nokia {

namespace {
bool hasNonWhitespace(std::string_view text) {
    for (unsigned char ch : text) {
        if (!std::isspace(ch)) return true;
    }
    return false;
}
} // namespace

NokiaAccessibility::NokiaAccessibility() {
    config_.high_contrast_focus = false;
    config_.selection_highlight_high_contrast = false;
    config_.pointer_speed = 1.0f;
    config_.text_scale = 1.0f;
    config_.long_press_ms = 420u;
    config_.key_repeat_ms = 140u;
    config_.announcements_enabled = true;
    config_.tts_enabled = false;
}

NokiaA11yConfig NokiaAccessibility::clampConfig(const NokiaA11yConfig& raw) {
    NokiaA11yConfig out = raw;
    out.pointer_speed = std::clamp(out.pointer_speed, 0.5f, 3.0f);
    out.text_scale = std::clamp(out.text_scale, 0.85f, 1.6f);
    out.long_press_ms = std::clamp<uint32_t>(out.long_press_ms, 250u, 1000u);
    out.key_repeat_ms = std::clamp<uint32_t>(out.key_repeat_ms, 60u, 300u);
    return out;
}

void NokiaAccessibility::setProvider(const NokiaAccessibilityOps* ops) {
    std::lock_guard<std::mutex> lock(mutex_);
    provider_ = ops;
    if (provider_ != nullptr && provider_->on_config_changed != nullptr) {
        provider_->on_config_changed(provider_->user_data, &config_);
    }
}

void NokiaAccessibility::setConfig(const NokiaA11yConfig& config) {
    std::lock_guard<std::mutex> lock(mutex_);
    config_ = clampConfig(config);
    if (!config_.tts_enabled && provider_ != nullptr && provider_->stop_speaking != nullptr) {
        provider_->stop_speaking(provider_->user_data);
    }
    if (provider_ != nullptr && provider_->on_config_changed != nullptr) {
        provider_->on_config_changed(provider_->user_data, &config_);
    }
}

NokiaA11yConfig NokiaAccessibility::config() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return config_;
}

bool NokiaAccessibility::isScreenReaderActive() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (provider_ != nullptr && provider_->is_screen_reader_active != nullptr) {
        return provider_->is_screen_reader_active(provider_->user_data);
    }
    return false;
}

bool NokiaAccessibility::shouldAnnounce(std::string_view message) const {
    if (!hasNonWhitespace(message)) return false;
    std::lock_guard<std::mutex> lock(mutex_);
    return config_.announcements_enabled;
}

bool NokiaAccessibility::shouldSpeak(std::string_view message) const {
    if (!hasNonWhitespace(message)) return false;
    std::lock_guard<std::mutex> lock(mutex_);
    return config_.tts_enabled;
}

void NokiaAccessibility::recordAnnouncement(std::string_view message) {
    if (!hasNonWhitespace(message)) return;
    std::lock_guard<std::mutex> lock(mutex_);
    lastAnnouncement_.assign(message);
}

std::string NokiaAccessibility::lastAnnouncement() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return lastAnnouncement_;
}

std::string NokiaAccessibility::statusSummary() const {
    std::lock_guard<std::mutex> lock(mutex_);
    std::ostringstream os;
    os << (config_.high_contrast_focus ? "HC" : "STD")
       << "/" << (config_.announcements_enabled ? "Ann" : "Mute")
       << "/" << (config_.tts_enabled ? "TTS" : "NoTTS")
       << "/" << std::fixed << std::setprecision(1) << config_.pointer_speed << "x";
    return os.str();
}

NokiaServiceStatus NokiaAccessibility::announce(std::string_view message, NokiaA11yPriority priority) {
    if (!hasNonWhitespace(message)) return NokiaServiceStatus::NOKIA_SVC_EMPTY;
    std::lock_guard<std::mutex> lock(mutex_);
    lastAnnouncement_.assign(message);
    if (!config_.announcements_enabled) return NokiaServiceStatus::NOKIA_SVC_OK;
    if (provider_ == nullptr || provider_->announce == nullptr) {
        return NokiaServiceStatus::NOKIA_SVC_UNSUPPORTED;
    }
    std::string copy(message);
    return provider_->announce(provider_->user_data, copy.c_str(), priority);
}

NokiaServiceStatus NokiaAccessibility::speak(std::string_view message, bool interruptPrevious) {
    if (!hasNonWhitespace(message)) return NokiaServiceStatus::NOKIA_SVC_EMPTY;
    std::lock_guard<std::mutex> lock(mutex_);
    if (!config_.tts_enabled) return NokiaServiceStatus::NOKIA_SVC_OK;
    if (provider_ == nullptr || provider_->speak == nullptr) {
        return NokiaServiceStatus::NOKIA_SVC_UNSUPPORTED;
    }
    std::string copy(message);
    return provider_->speak(provider_->user_data, copy.c_str(), interruptPrevious);
}

void NokiaAccessibility::stopSpeaking() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (provider_ != nullptr && provider_->stop_speaking != nullptr) {
        provider_->stop_speaking(provider_->user_data);
    }
}

} // namespace nokia
