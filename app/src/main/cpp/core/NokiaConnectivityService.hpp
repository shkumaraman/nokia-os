#ifndef NOKIA_CONNECTIVITY_SERVICE_HPP
#define NOKIA_CONNECTIVITY_SERVICE_HPP

#include <cstdint>
#include <string>

namespace nokia {

struct NokiaConnectivityState {
    bool bluetoothOn = false;
    bool bluetoothVisible = false;
    std::string bluetoothName = "Nokia 112FE";
    bool wifiEnabled = false;
    bool wifiConnected = false;
    bool hotspotOn = false;
    std::string hotspotSsid = "Nokia-112FE";
    std::string hotspotSecurity = "WPA2-PSK";
    bool mobileDataEnabled = true;
    bool flightMode = false;
    std::string usbMode = "Ask on connection";
    bool locationEnabled = false;
};

enum class ConnectivityPolicyResult : int32_t {
    ALLOW = 0,
    ERR_FLIGHT_MODE = 1,
    ERR_INVALID_PASSWORD = 2,
    ERR_INVALID_SSID = 3
};

/**
 * Pure C++20 Nokia S40 OS Connectivity Service.
 * Owns Bluetooth, Wi-Fi, Hotspot, Mobile Data, Flight Mode, USB Mode,
 * and Positioning state/policy rules with zero Android/JNI dependencies.
 */
class NokiaConnectivityService {
public:
    NokiaConnectivityService() = default;

    void syncState(const NokiaConnectivityState& state);
    [[nodiscard]] NokiaConnectivityState state() const;

    void setBluetooth(bool on, bool visible, const std::string& name);
    void setWifi(bool enabled, bool connected);
    void setHotspot(bool on, const std::string& ssid, const std::string& security);
    void setMobileData(bool enabled);
    void setFlightMode(bool enabled);
    void setUsbMode(const std::string& rawMode);
    void setLocationEnabled(bool enabled);

    [[nodiscard]] static ConnectivityPolicyResult canEnableBluetooth(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult canEnableWifi(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult canEnableMobileData(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult canEnableLocation(bool flightMode) noexcept;
    [[nodiscard]] static ConnectivityPolicyResult canEnableHotspot(
        bool flightMode,
        const std::string& ssid,
        const std::string& password,
        const std::string& security
    );
    [[nodiscard]] static bool isValidHotspotPassword(
        const std::string& password,
        const std::string& security
    ) noexcept;
    [[nodiscard]] static std::string cycleHotspotSecurity(const std::string& current);
    [[nodiscard]] static std::string normalizeUsbMode(const std::string& rawMode);
    [[nodiscard]] static std::string sanitizeDeviceLabel(const std::string& raw, const std::string& fallback);
    [[nodiscard]] std::string statusSummary() const;

private:
    NokiaConnectivityState state_{};
};

} // namespace nokia

#endif // NOKIA_CONNECTIVITY_SERVICE_HPP
