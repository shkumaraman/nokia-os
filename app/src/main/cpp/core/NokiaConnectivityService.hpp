#ifndef NOKIA_CONNECTIVITY_SERVICE_HPP
#define NOKIA_CONNECTIVITY_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class NokiaBtDevClass : int32_t {
    UNKNOWN = 0,
    PHONE = 1,
    AUDIO = 2,
    COMPUTER = 3,
    PERIPHERAL = 4
};

struct NokiaBtDeviceInfo {
    std::string address;
    std::string name;
    int32_t rssi = -127;
    NokiaBtDevClass deviceClass = NokiaBtDevClass::UNKNOWN;
    bool paired = false;
    bool connected = false;
};

enum class NokiaWifiSecType : int32_t {
    OPEN = 0,
    WEP = 1,
    WPA_PSK = 2,
    WPA2_PSK = 3,
    WPA3_SAE = 4,
    EAP = 5
};

struct NokiaWifiNetworkInfo {
    std::string ssid;
    std::string bssid;
    int32_t rssi = -100;
    int32_t freqMhz = 2412;
    NokiaWifiSecType security = NokiaWifiSecType::OPEN;
    bool saved = false;
    bool connected = false;
};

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

    // Bluetooth device discovery, pairing, connection & cleanup
    [[nodiscard]] static bool isValidBtAddress(const std::string& raw) noexcept;
    [[nodiscard]] static std::string normalizeBtAddress(const std::string& raw);
    void btSetScanning(bool scanning, const std::string& error = "");
    [[nodiscard]] bool btIsScanning() const noexcept;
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

    // Wi-Fi (WLAN) discovery, saved networks, connection & Hotspot telemetry
    [[nodiscard]] static bool isValidWifiSsid(const std::string& raw);
    [[nodiscard]] static std::string normalizeWifiSsid(const std::string& raw);
    [[nodiscard]] static std::string wifiSecurityLabel(NokiaWifiSecType sec);
    void wifiSetScanning(bool scanning, const std::string& error = "");
    [[nodiscard]] bool wifiIsScanning() const noexcept;
    [[nodiscard]] std::string wifiLastError() const;
    bool wifiUpsertNetwork(const NokiaWifiNetworkInfo& net);
    void wifiReplaceNetworks(const std::vector<NokiaWifiNetworkInfo>& networks);
    void wifiClearScanResults();
    [[nodiscard]] std::vector<NokiaWifiNetworkInfo> wifiAllNetworks() const;
    [[nodiscard]] bool wifiFindNetwork(const std::string& rawSsid, NokiaWifiNetworkInfo& out) const;
    bool wifiMarkConnected(const std::string& rawSsid, bool connected);
    bool wifiForgetNetwork(const std::string& rawSsid);
    [[nodiscard]] std::string wifiConnectedSsid() const;

    void hotspotSyncTelemetry(int32_t clientCount, const std::string& gatewayIp, const std::string& error = "");
    [[nodiscard]] int32_t hotspotClientCount() const noexcept;
    [[nodiscard]] std::string hotspotGatewayIp() const;
    [[nodiscard]] std::string hotspotLastError() const;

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
    bool btScanning_ = false;
    std::string btLastError_;
    std::vector<NokiaBtDeviceInfo> btDevices_;
    bool wifiScanning_ = false;
    std::string wifiLastError_;
    std::string wifiConnectedSsid_;
    std::vector<NokiaWifiNetworkInfo> wifiNetworks_;
    int32_t hotspotClients_ = 0;
    std::string hotspotGatewayIp_;
    std::string hotspotLastError_;
};

} // namespace nokia

#endif // NOKIA_CONNECTIVITY_SERVICE_HPP
