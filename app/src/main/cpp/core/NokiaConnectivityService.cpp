#include "NokiaConnectivityService.hpp"

#include <algorithm>
#include <cctype>

namespace nokia {

namespace {

std::string trimCopy(const std::string& raw) {
    size_t start = 0;
    while (start < raw.size() && std::isspace(static_cast<unsigned char>(raw[start]))) {
        ++start;
    }
    size_t end = raw.size();
    while (end > start && std::isspace(static_cast<unsigned char>(raw[end - 1]))) {
        --end;
    }
    return raw.substr(start, end - start);
}

std::string toLowerCopy(std::string s) {
    std::transform(s.begin(), s.end(), s.begin(), [](unsigned char c) {
        return static_cast<char>(std::tolower(c));
    });
    return s;
}

} // namespace

void NokiaConnectivityService::syncState(const NokiaConnectivityState& state) {
    state_.flightMode = state.flightMode;
    state_.bluetoothOn = !state.flightMode && state.bluetoothOn;
    state_.bluetoothVisible = state_.bluetoothOn && state.bluetoothVisible;
    state_.bluetoothName = sanitizeDeviceLabel(state.bluetoothName, "Nokia 112FE");
    state_.wifiEnabled = !state.flightMode && state.wifiEnabled;
    state_.wifiConnected = state_.wifiEnabled && state.wifiConnected;
    state_.hotspotOn = !state.flightMode && state.hotspotOn;
    state_.hotspotSsid = sanitizeDeviceLabel(state.hotspotSsid, "Nokia-112FE");
    const std::string secLower = toLowerCopy(trimCopy(state.hotspotSecurity));
    if (secLower == "open") {
        state_.hotspotSecurity = "Open";
    } else if (secLower == "wpa-psk") {
        state_.hotspotSecurity = "WPA-PSK";
    } else {
        state_.hotspotSecurity = "WPA2-PSK";
    }
    state_.mobileDataEnabled = !state.flightMode && state.mobileDataEnabled;
    state_.usbMode = normalizeUsbMode(state.usbMode);
    state_.locationEnabled = !state.flightMode && state.locationEnabled;
}

NokiaConnectivityState NokiaConnectivityService::state() const {
    return state_;
}

void NokiaConnectivityService::setBluetooth(bool on, bool visible, const std::string& name) {
    state_.bluetoothOn = !state_.flightMode && on;
    state_.bluetoothVisible = state_.bluetoothOn && visible;
    state_.bluetoothName = sanitizeDeviceLabel(name, "Nokia 112FE");
}

void NokiaConnectivityService::setWifi(bool enabled, bool connected) {
    state_.wifiEnabled = !state_.flightMode && enabled;
    state_.wifiConnected = state_.wifiEnabled && connected;
}

void NokiaConnectivityService::setHotspot(bool on, const std::string& ssid, const std::string& security) {
    state_.hotspotOn = !state_.flightMode && on;
    state_.hotspotSsid = sanitizeDeviceLabel(ssid, "Nokia-112FE");
    const std::string secLower = toLowerCopy(trimCopy(security));
    if (secLower == "open") {
        state_.hotspotSecurity = "Open";
    } else if (secLower == "wpa-psk") {
        state_.hotspotSecurity = "WPA-PSK";
    } else {
        state_.hotspotSecurity = "WPA2-PSK";
    }
}

void NokiaConnectivityService::setMobileData(bool enabled) {
    state_.mobileDataEnabled = !state_.flightMode && enabled;
}

void NokiaConnectivityService::setFlightMode(bool enabled) {
    state_.flightMode = enabled;
    if (enabled) {
        state_.bluetoothOn = false;
        state_.bluetoothVisible = false;
        state_.wifiEnabled = false;
        state_.wifiConnected = false;
        state_.hotspotOn = false;
        state_.mobileDataEnabled = false;
        state_.locationEnabled = false;
    }
}

void NokiaConnectivityService::setUsbMode(const std::string& rawMode) {
    state_.usbMode = normalizeUsbMode(rawMode);
}

void NokiaConnectivityService::setLocationEnabled(bool enabled) {
    state_.locationEnabled = !state_.flightMode && enabled;
}

ConnectivityPolicyResult NokiaConnectivityService::canEnableBluetooth(bool flightMode) noexcept {
    return flightMode ? ConnectivityPolicyResult::ERR_FLIGHT_MODE : ConnectivityPolicyResult::ALLOW;
}

ConnectivityPolicyResult NokiaConnectivityService::canEnableWifi(bool flightMode) noexcept {
    return flightMode ? ConnectivityPolicyResult::ERR_FLIGHT_MODE : ConnectivityPolicyResult::ALLOW;
}

ConnectivityPolicyResult NokiaConnectivityService::canEnableMobileData(bool flightMode) noexcept {
    return flightMode ? ConnectivityPolicyResult::ERR_FLIGHT_MODE : ConnectivityPolicyResult::ALLOW;
}

ConnectivityPolicyResult NokiaConnectivityService::canEnableLocation(bool flightMode) noexcept {
    return flightMode ? ConnectivityPolicyResult::ERR_FLIGHT_MODE : ConnectivityPolicyResult::ALLOW;
}

ConnectivityPolicyResult NokiaConnectivityService::canEnableHotspot(
    bool flightMode,
    const std::string& ssid,
    const std::string& password,
    const std::string& security
) {
    if (flightMode) return ConnectivityPolicyResult::ERR_FLIGHT_MODE;
    const std::string cleanSsid = trimCopy(ssid);
    if (cleanSsid.empty() || cleanSsid.size() > 32) {
        return ConnectivityPolicyResult::ERR_INVALID_SSID;
    }
    if (!isValidHotspotPassword(password, security)) {
        return ConnectivityPolicyResult::ERR_INVALID_PASSWORD;
    }
    return ConnectivityPolicyResult::ALLOW;
}

bool NokiaConnectivityService::isValidHotspotPassword(
    const std::string& password,
    const std::string& security
) noexcept {
    if (security == "Open" || security == "open" || security == "OPEN") {
        return true;
    }
    return password.size() >= 8 && password.size() <= 63;
}

std::string NokiaConnectivityService::cycleHotspotSecurity(const std::string& current) {
    const std::string norm = toLowerCopy(trimCopy(current));
    if (norm == "wpa2-psk") return "WPA-PSK";
    if (norm == "wpa-psk") return "Open";
    return "WPA2-PSK";
}

std::string NokiaConnectivityService::normalizeUsbMode(const std::string& rawMode) {
    const std::string trimmed = trimCopy(rawMode);
    const std::string lower = toLowerCopy(trimmed);
    if (lower == "file transfer" || lower == "file storage" || lower == "mtp") {
        return "File storage";
    }
    if (lower == "charging only" || lower == "charging") {
        return "Charging only";
    }
    return "Ask on connection";
}

std::string NokiaConnectivityService::sanitizeDeviceLabel(
    const std::string& raw,
    const std::string& fallback
) {
    std::string out = trimCopy(raw);
    if (out.empty()) return fallback;
    if (out.size() > 32) {
        size_t cut = 32;
        while (cut > 0 && (static_cast<unsigned char>(out[cut]) & 0xC0u) == 0x80u) {
            --cut;
        }
        out.resize(cut);
    }
    return out.empty() ? fallback : out;
}

std::string NokiaConnectivityService::statusSummary() const {
    if (state_.flightMode) return "FLIGHT";
    std::string out;
    auto append = [&](const char* tag) {
        if (!out.empty()) out += '+';
        out += tag;
    };
    if (state_.wifiConnected) append("WiFi");
    else if (state_.wifiEnabled) append("WiFi*");
    if (state_.hotspotOn) append("AP");
    if (state_.bluetoothOn) append("BT");
    if (state_.mobileDataEnabled) append("DATA");
    if (out.empty()) return "OFF";
    return out;
}

} // namespace nokia
