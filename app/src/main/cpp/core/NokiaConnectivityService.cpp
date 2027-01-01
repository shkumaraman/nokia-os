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
    if (!state_.bluetoothOn) {
        btScanning_ = false;
        for (auto& d : btDevices_) {
            d.connected = false;
        }
    }
    if (!state_.wifiEnabled) {
        wifiScanning_ = false;
        wifiConnectedSsid_.clear();
        for (auto& n : wifiNetworks_) {
            n.connected = false;
        }
    }
    if (!state_.hotspotOn) {
        hotspotClients_ = 0;
        hotspotGatewayIp_.clear();
    }
}

NokiaConnectivityState NokiaConnectivityService::state() const {
    return state_;
}

void NokiaConnectivityService::setBluetooth(bool on, bool visible, const std::string& name) {
    state_.bluetoothOn = !state_.flightMode && on;
    state_.bluetoothVisible = state_.bluetoothOn && visible;
    state_.bluetoothName = sanitizeDeviceLabel(name, "Nokia 112FE");
    if (!state_.bluetoothOn) {
        btScanning_ = false;
        for (auto& d : btDevices_) {
            d.connected = false;
        }
    }
}

void NokiaConnectivityService::setWifi(bool enabled, bool connected) {
    state_.wifiEnabled = !state_.flightMode && enabled;
    state_.wifiConnected = state_.wifiEnabled && connected;
    if (!state_.wifiEnabled) {
        wifiScanning_ = false;
        wifiConnectedSsid_.clear();
        for (auto& n : wifiNetworks_) {
            n.connected = false;
        }
    } else if (!state_.wifiConnected) {
        wifiConnectedSsid_.clear();
        for (auto& n : wifiNetworks_) {
            n.connected = false;
        }
    }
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
    if (!state_.hotspotOn) {
        hotspotClients_ = 0;
        hotspotGatewayIp_.clear();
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
        btScanning_ = false;
        for (auto& d : btDevices_) {
            d.connected = false;
        }
        state_.wifiEnabled = false;
        state_.wifiConnected = false;
        wifiScanning_ = false;
        wifiConnectedSsid_.clear();
        for (auto& n : wifiNetworks_) {
            n.connected = false;
        }
        state_.hotspotOn = false;
        hotspotClients_ = 0;
        hotspotGatewayIp_.clear();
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

bool NokiaConnectivityService::isValidBtAddress(const std::string& raw) noexcept {
    if (raw.size() != 17u) return false;
    for (size_t i = 0; i < 17u; ++i) {
        const unsigned char c = static_cast<unsigned char>(raw[i]);
        if ((i % 3u) == 2u) {
            if (c != ':') return false;
        } else {
            if (!std::isxdigit(c)) return false;
        }
    }
    return true;
}

std::string NokiaConnectivityService::normalizeBtAddress(const std::string& raw) {
    const std::string trimmed = trimCopy(raw);
    if (!isValidBtAddress(trimmed)) return "";
    std::string out = trimmed;
    for (char& ch : out) {
        ch = static_cast<char>(std::toupper(static_cast<unsigned char>(ch)));
    }
    return out;
}

void NokiaConnectivityService::btSetScanning(bool scanning, const std::string& error) {
    btScanning_ = state_.bluetoothOn && !state_.flightMode && scanning;
    btLastError_ = trimCopy(error);
}

bool NokiaConnectivityService::btIsScanning() const noexcept {
    return btScanning_;
}

std::string NokiaConnectivityService::btLastError() const {
    return btLastError_;
}

bool NokiaConnectivityService::btUpsertDevice(const NokiaBtDeviceInfo& dev) {
    const std::string normAddr = normalizeBtAddress(dev.address);
    if (normAddr.empty()) return false;
    NokiaBtDeviceInfo clean = dev;
    clean.address = normAddr;
    clean.name = sanitizeDeviceLabel(dev.name, normAddr);
    clean.rssi = std::clamp(dev.rssi, -127, 20);
    if (!clean.paired) clean.connected = false;
    for (auto& existing : btDevices_) {
        if (existing.address == normAddr) {
            existing.name = (clean.name == normAddr && existing.name != normAddr) ? existing.name : clean.name;
            existing.rssi = clean.rssi;
            if (clean.deviceClass != NokiaBtDevClass::UNKNOWN) {
                existing.deviceClass = clean.deviceClass;
            }
            existing.paired = clean.paired;
            existing.connected = clean.connected;
            return true;
        }
    }
    if (btDevices_.size() >= 64u) {
        auto evictIt = std::find_if(btDevices_.begin(), btDevices_.end(), [](const NokiaBtDeviceInfo& d) {
            return !d.paired && !d.connected;
        });
        if (evictIt != btDevices_.end()) {
            btDevices_.erase(evictIt);
        } else {
            return false;
        }
    }
    btDevices_.push_back(clean);
    return true;
}

void NokiaConnectivityService::btReplaceDevices(const std::vector<NokiaBtDeviceInfo>& devices) {
    btDevices_.clear();
    for (const auto& d : devices) {
        (void)btUpsertDevice(d);
    }
}

bool NokiaConnectivityService::btRemoveDevice(const std::string& rawAddress) {
    const std::string norm = normalizeBtAddress(rawAddress);
    if (norm.empty()) return false;
    const size_t before = btDevices_.size();
    btDevices_.erase(
        std::remove_if(btDevices_.begin(), btDevices_.end(), [&](const NokiaBtDeviceInfo& d) {
            return d.address == norm;
        }),
        btDevices_.end()
    );
    return btDevices_.size() != before;
}

void NokiaConnectivityService::btClearScanResults() {
    btDevices_.erase(
        std::remove_if(btDevices_.begin(), btDevices_.end(), [](const NokiaBtDeviceInfo& d) {
            return !d.paired;
        }),
        btDevices_.end()
    );
}

std::vector<NokiaBtDeviceInfo> NokiaConnectivityService::btPairedDevices() const {
    std::vector<NokiaBtDeviceInfo> out;
    for (const auto& d : btDevices_) {
        if (d.paired) out.push_back(d);
    }
    std::sort(out.begin(), out.end(), [](const NokiaBtDeviceInfo& a, const NokiaBtDeviceInfo& b) {
        if (a.connected != b.connected) return a.connected > b.connected;
        return a.name < b.name;
    });
    return out;
}

std::vector<NokiaBtDeviceInfo> NokiaConnectivityService::btDiscoveredDevices() const {
    std::vector<NokiaBtDeviceInfo> out;
    for (const auto& d : btDevices_) {
        if (!d.paired) out.push_back(d);
    }
    std::sort(out.begin(), out.end(), [](const NokiaBtDeviceInfo& a, const NokiaBtDeviceInfo& b) {
        if (a.rssi != b.rssi) return a.rssi > b.rssi;
        return a.name < b.name;
    });
    return out;
}

std::vector<NokiaBtDeviceInfo> NokiaConnectivityService::btAllDevices() const {
    std::vector<NokiaBtDeviceInfo> out = btDevices_;
    std::sort(out.begin(), out.end(), [](const NokiaBtDeviceInfo& a, const NokiaBtDeviceInfo& b) {
        if (a.connected != b.connected) return a.connected > b.connected;
        if (a.paired != b.paired) return a.paired > b.paired;
        if (a.rssi != b.rssi) return a.rssi > b.rssi;
        return a.name < b.name;
    });
    return out;
}

bool NokiaConnectivityService::btFindDevice(const std::string& rawAddress, NokiaBtDeviceInfo& out) const {
    const std::string norm = normalizeBtAddress(rawAddress);
    if (norm.empty()) return false;
    for (const auto& d : btDevices_) {
        if (d.address == norm) {
            out = d;
            return true;
        }
    }
    return false;
}

bool NokiaConnectivityService::btMarkPaired(const std::string& rawAddress, bool paired) {
    const std::string norm = normalizeBtAddress(rawAddress);
    if (norm.empty()) return false;
    for (auto& d : btDevices_) {
        if (d.address == norm) {
            d.paired = paired;
            if (!paired) d.connected = false;
            return true;
        }
    }
    return false;
}

bool NokiaConnectivityService::btMarkConnected(const std::string& rawAddress, bool connected) {
    const std::string norm = normalizeBtAddress(rawAddress);
    if (norm.empty()) return false;
    for (auto& d : btDevices_) {
        if (d.address == norm) {
            if (connected) d.paired = true;
            d.connected = connected;
            return true;
        }
    }
    return false;
}

bool NokiaConnectivityService::isValidWifiSsid(const std::string& raw) {
    return !normalizeWifiSsid(raw).empty();
}

std::string NokiaConnectivityService::normalizeWifiSsid(const std::string& raw) {
    const std::string t = trimCopy(raw);
    if (t.empty() || t.size() > 32u) return "";
    for (unsigned char c : t) {
        if (c < 0x20u || c == 0x7Fu) return "";
    }
    return t;
}

std::string NokiaConnectivityService::wifiSecurityLabel(NokiaWifiSecType sec) {
    switch (sec) {
        case NokiaWifiSecType::OPEN: return "Open";
        case NokiaWifiSecType::WEP: return "WEP";
        case NokiaWifiSecType::WPA_PSK: return "WPA";
        case NokiaWifiSecType::WPA2_PSK: return "WPA2";
        case NokiaWifiSecType::WPA3_SAE: return "WPA3";
        case NokiaWifiSecType::EAP: return "802.1X";
    }
    return "WPA2";
}

void NokiaConnectivityService::wifiSetScanning(bool scanning, const std::string& error) {
    wifiScanning_ = state_.wifiEnabled && !state_.flightMode && scanning;
    wifiLastError_ = trimCopy(error);
}

bool NokiaConnectivityService::wifiIsScanning() const noexcept {
    return wifiScanning_;
}

std::string NokiaConnectivityService::wifiLastError() const {
    return wifiLastError_;
}

bool NokiaConnectivityService::wifiUpsertNetwork(const NokiaWifiNetworkInfo& net) {
    const std::string cleanSsid = normalizeWifiSsid(net.ssid);
    if (cleanSsid.empty()) return false;
    NokiaWifiNetworkInfo clean = net;
    clean.ssid = cleanSsid;
    clean.bssid = normalizeBtAddress(net.bssid);
    clean.rssi = std::clamp(net.rssi, -120, 0);
    if (clean.freqMhz <= 0) clean.freqMhz = 2412;
    if (clean.connected) {
        clean.saved = true;
        for (auto& existing : wifiNetworks_) {
            existing.connected = false;
        }
        wifiConnectedSsid_ = cleanSsid;
        state_.wifiConnected = state_.wifiEnabled && !state_.flightMode;
    }
    for (auto& existing : wifiNetworks_) {
        if (existing.ssid == cleanSsid) {
            if (!clean.bssid.empty()) existing.bssid = clean.bssid;
            existing.rssi = clean.rssi;
            existing.freqMhz = clean.freqMhz;
            existing.security = clean.security;
            existing.saved = existing.saved || clean.saved;
            existing.connected = clean.connected;
            return true;
        }
    }
    if (wifiNetworks_.size() >= 64u) {
        auto evictIt = std::find_if(wifiNetworks_.begin(), wifiNetworks_.end(), [](const NokiaWifiNetworkInfo& w) {
            return !w.saved && !w.connected;
        });
        if (evictIt != wifiNetworks_.end()) {
            wifiNetworks_.erase(evictIt);
        } else {
            return false;
        }
    }
    wifiNetworks_.push_back(clean);
    return true;
}

void NokiaConnectivityService::wifiReplaceNetworks(const std::vector<NokiaWifiNetworkInfo>& networks) {
    wifiNetworks_.clear();
    wifiConnectedSsid_.clear();
    state_.wifiConnected = false;
    for (const auto& w : networks) {
        (void)wifiUpsertNetwork(w);
    }
}

void NokiaConnectivityService::wifiClearScanResults() {
    wifiNetworks_.erase(
        std::remove_if(wifiNetworks_.begin(), wifiNetworks_.end(), [](const NokiaWifiNetworkInfo& w) {
            return !w.saved && !w.connected;
        }),
        wifiNetworks_.end()
    );
}

std::vector<NokiaWifiNetworkInfo> NokiaConnectivityService::wifiAllNetworks() const {
    std::vector<NokiaWifiNetworkInfo> out = wifiNetworks_;
    std::sort(out.begin(), out.end(), [](const NokiaWifiNetworkInfo& a, const NokiaWifiNetworkInfo& b) {
        if (a.connected != b.connected) return a.connected > b.connected;
        if (a.saved != b.saved) return a.saved > b.saved;
        if (a.rssi != b.rssi) return a.rssi > b.rssi;
        return a.ssid < b.ssid;
    });
    return out;
}

bool NokiaConnectivityService::wifiFindNetwork(const std::string& rawSsid, NokiaWifiNetworkInfo& out) const {
    const std::string clean = normalizeWifiSsid(rawSsid);
    if (clean.empty()) return false;
    for (const auto& n : wifiNetworks_) {
        if (n.ssid == clean) {
            out = n;
            return true;
        }
    }
    return false;
}

bool NokiaConnectivityService::wifiMarkConnected(const std::string& rawSsid, bool connected) {
    const std::string clean = normalizeWifiSsid(rawSsid);
    if (clean.empty()) return false;
    bool found = false;
    for (auto& n : wifiNetworks_) {
        if (n.ssid == clean) {
            found = true;
            n.connected = connected;
            if (connected) n.saved = true;
        } else if (connected) {
            n.connected = false;
        }
    }
    if (!found && connected) {
        NokiaWifiNetworkInfo info;
        info.ssid = clean;
        info.rssi = -55;
        info.saved = true;
        info.connected = true;
        return wifiUpsertNetwork(info);
    }
    if (connected) {
        wifiConnectedSsid_ = clean;
        state_.wifiConnected = state_.wifiEnabled && !state_.flightMode;
    } else if (wifiConnectedSsid_ == clean) {
        wifiConnectedSsid_.clear();
        state_.wifiConnected = false;
    }
    return found;
}

bool NokiaConnectivityService::wifiForgetNetwork(const std::string& rawSsid) {
    const std::string clean = normalizeWifiSsid(rawSsid);
    if (clean.empty()) return false;
    const size_t before = wifiNetworks_.size();
    wifiNetworks_.erase(
        std::remove_if(wifiNetworks_.begin(), wifiNetworks_.end(), [&](const NokiaWifiNetworkInfo& n) {
            return n.ssid == clean;
        }),
        wifiNetworks_.end()
    );
    if (wifiConnectedSsid_ == clean) {
        wifiConnectedSsid_.clear();
        state_.wifiConnected = false;
    }
    return wifiNetworks_.size() != before;
}

std::string NokiaConnectivityService::wifiConnectedSsid() const {
    return wifiConnectedSsid_;
}

void NokiaConnectivityService::hotspotSyncTelemetry(
    int32_t clientCount,
    const std::string& gatewayIp,
    const std::string& error
) {
    hotspotClients_ = std::max<int32_t>(0, clientCount);
    hotspotGatewayIp_ = trimCopy(gatewayIp);
    hotspotLastError_ = trimCopy(error);
}

int32_t NokiaConnectivityService::hotspotClientCount() const noexcept {
    return hotspotClients_;
}

std::string NokiaConnectivityService::hotspotGatewayIp() const {
    return hotspotGatewayIp_;
}

std::string NokiaConnectivityService::hotspotLastError() const {
    return hotspotLastError_;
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
    if (lower == "mass storage") {
        return "Mass storage";
    }
    if (lower == "media transfer" || lower == "ptp") {
        return "Media transfer";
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
