#include "NokiaOsRuntime.hpp"

#include <algorithm>
#include <cstdio>
#include <string>
#include <vector>

#include "NokiaFbIcons.hpp"
#include "NokiaOsCore.hpp"
#include "NokiaProfileService.hpp"
#include "NokiaTelephonyService.hpp"
#include "NokiaThemeService.hpp"

namespace nokia {

namespace {

const std::vector<std::string>& ringtoneOptions() {
    static const std::vector<std::string> kTones = {
        "Nokia Tune",
        "Nokia Tune Classic",
        "Beeps",
        "Ascending",
        "Message Alert",
        "Chime",
        "Whisper",
        "Off"
    };
    return kTones;
}

const std::vector<std::string>& usbModesList() {
    static const std::vector<std::string> kModes = {
        "Ask on connection",
        "Charging only",
        "Mass storage",
        "Media transfer"
    };
    return kModes;
}

std::string formatBytesHuman(uint64_t bytes) {
    if (bytes >= 1024ULL * 1024ULL * 1024ULL) {
        char b[32]{};
        std::snprintf(b, sizeof(b), "%.1f GB", static_cast<double>(bytes) / (1024.0 * 1024.0 * 1024.0));
        return std::string(b);
    }
    if (bytes >= 1024ULL * 1024ULL) {
        char b[32]{};
        std::snprintf(b, sizeof(b), "%.1f MB", static_cast<double>(bytes) / (1024.0 * 1024.0));
        return std::string(b);
    }
    return std::to_string(bytes / 1024ULL) + " KB";
}

} // namespace

bool NokiaOsRuntime::handleSettingsConnRoute(const std::string& route) {
    if (route == "tones_settings") {
        core_.uiEngine_.pushScreen("tones_settings", "Tones", "Select", "Change", "Back", 5, 0);
        return true;
    }
    if (route == "tone_picker") {
        core_.uiEngine_.pushScreen("tone_picker", "Select tone", "Options", "Select", "Back", static_cast<int32_t>(ringtoneOptions().size()), 0);
        return true;
    }
    if (route == "profile_edit") {
        core_.uiEngine_.pushScreen("profile_edit", NokiaProfileService::defaultsFor(sc_.editingProfileId).displayName, "Save", "Change", "Back", 5, 0);
        return true;
    }
    if (route == "display_settings") {
        core_.uiEngine_.pushScreen("display_settings", "Display", "Select", "Open", "Back", 8, 0);
        return true;
    }
    if (route == "theme_picker") {
        const auto& presets = NokiaThemeService::presets();
        int32_t cur = 0;
        const std::string act = core_.themeService_.activeThemeId();
        for (size_t i = 0; i < presets.size(); ++i) {
            if (presets[i].id == act) {
                cur = static_cast<int32_t>(i);
                break;
            }
        }
        core_.uiEngine_.pushScreen("theme_picker", "Themes", "Preview", "Apply", "Back", static_cast<int32_t>(presets.size()), cur);
        return true;
    }
    if (route == "wallpaper_picker") {
        const auto& presets = NokiaThemeService::presets();
        core_.uiEngine_.pushScreen("wallpaper_picker", "Wallpaper", "Options", "Apply", "Back", static_cast<int32_t>(presets.size()) + 1, 0);
        return true;
    }
    if (route == "date_time_settings") {
        core_.uiEngine_.pushScreen("date_time_settings", "Date & time", "Options", "Change", "Back", 5, 0);
        return true;
    }
    if (route == "shortcuts_settings") {
        core_.uiEngine_.pushScreen("shortcuts_settings", "Shortcuts", "", "", "Back", 5, 0);
        return true;
    }
    if (route == "connectivity_settings") {
        core_.uiEngine_.pushScreen("connectivity_settings", "Connectivity", "Select", "Open", "Back", 6, 0);
        return true;
    }
    if (route == "bluetooth_manager") {
        core_.btHwSyncDevicesFromHal();
        core_.uiEngine_.pushScreen("bluetooth_manager", "Bluetooth", "Options", "Select", "Back", 5, 0);
        return true;
    }
    if (route == "bluetooth_paired") {
        core_.btHwSyncDevicesFromHal();
        const auto devs = core_.btPairedDevices();
        core_.uiEngine_.pushScreen("bluetooth_paired", "Paired devices", "Options", "Connect", "Back", static_cast<int32_t>(devs.size()), 0);
        return true;
    }
    if (route == "bluetooth_search") {
        (void)core_.btHwStartScan();
        core_.btHwSyncDevicesFromHal();
        const auto devs = core_.btAllDevices();
        core_.uiEngine_.pushScreen("bluetooth_search", "Search devices", "Scan", "Pair", "Back", static_cast<int32_t>(devs.size()), 0);
        return true;
    }
    if (route == "wifi_manager") {
        core_.wifiHwSyncNetworksFromHal();
        core_.uiEngine_.pushScreen("wifi_manager", "Wi-Fi", "Options", "Select", "Back", 4, 0);
        return true;
    }
    if (route == "wifi_networks") {
        core_.wifiHwSyncNetworksFromHal();
        const auto nets = core_.wifiAllNetworks();
        core_.uiEngine_.pushScreen("wifi_networks", "Wi-Fi networks", "Scan", "Connect", "Back", static_cast<int32_t>(nets.size()), 0);
        return true;
    }
    if (route == "wifi_hotspot") {
        core_.hotspotHwSyncFromHal();
        core_.uiEngine_.pushScreen("wifi_hotspot", "Wi-Fi hotspot", "Options", "Change", "Back", 5, 0);
        return true;
    }
    if (route == "location_settings") {
        core_.uiEngine_.pushScreen("location_settings", "Location", "Options", "Toggle", "Back", 3, 0);
        return true;
    }
    if (route == "call_settings") {
        core_.uiEngine_.pushScreen("call_settings", "Call settings", "Options", "Change", "Back", 8, 0);
        return true;
    }
    if (route == "call_divert_settings") {
        core_.uiEngine_.pushScreen("call_divert_settings", "Call divert", "Options", "Toggle", "Back", 5, 0);
        return true;
    }
    if (route == "call_barring_settings") {
        core_.uiEngine_.pushScreen("call_barring_settings", "Call barring", "Options", "Toggle", "Back", 3, 0);
        return true;
    }
    if (route == "dual_sim_settings") {
        core_.uiEngine_.pushScreen("dual_sim_settings", "Dual SIM", "Options", "Change", "Back", 4, 0);
        return true;
    }
    if (route == "phone_settings") {
        core_.uiEngine_.pushScreen("phone_settings", "Phone", "Select", "Open", "Back", 6, 0);
        return true;
    }
    if (route == "language_picker") {
        const auto& langs = NokiaSettingsService::supportedLanguages();
        int32_t cur = 0;
        const std::string code = core_.settingsService_.state().languageCode;
        for (size_t i = 0; i < langs.size(); ++i) {
            if (code == langs[i].code) {
                cur = static_cast<int32_t>(i);
                break;
            }
        }
        core_.uiEngine_.pushScreen("language_picker", "Language", "Apply", "Select", "Back", static_cast<int32_t>(langs.size()), cur);
        return true;
    }
    if (route == "enhancements_settings") {
        core_.uiEngine_.pushScreen("enhancements_settings", "Enhancements", "", "", "Back", 2, 0);
        return true;
    }
    if (route == "config_settings") {
        core_.uiEngine_.pushScreen("config_settings", "Configuration", "Options", "Edit", "Back", 5, 0);
        return true;
    }
    if (route == "security_settings") {
        core_.uiEngine_.pushScreen("security_settings", "Security", "Options", "Select", "Back", 3, 0);
        return true;
    }
    if (route == "access_codes_settings") {
        core_.uiEngine_.pushScreen("access_codes_settings", "Access codes", "Edit", "Change", "Back", 1, 0);
        return true;
    }
    if (route == "boot_settings") {
        core_.uiEngine_.pushScreen("boot_settings", "Boot options", "Options", "Select", "Back", 3, 0);
        return true;
    }
    if (route == "accessibility_settings") {
        core_.uiEngine_.pushScreen("accessibility_settings", "Accessibility", "Options", "Toggle", "Back", 6, 0);
        return true;
    }
    if (route == "emergency_alerts_settings") {
        core_.uiEngine_.pushScreen("emergency_alerts_settings", "Emerg. alerts", "History", "Toggle", "Back", 7, 0);
        return true;
    }
    if (route == "emergency_alerts_history") {
        const auto hist = core_.alertHistory();
        core_.uiEngine_.pushScreen("emergency_alerts_history", "Alert history", "Clear", "View", "Back", static_cast<int32_t>(hist.size()), 0);
        return true;
    }
    if (route == "permission_manager") {
        const auto apps = core_.db_.listJ2meApps();
        sc_.permHeaderTitle = (core_.uiEngine_.currentRoute() == "applications_home") ? "Java permissions" : "Applications";
        core_.uiEngine_.pushScreen("permission_manager", sc_.permHeaderTitle, "History", apps.empty() ? "" : "Open", "Back", static_cast<int32_t>(apps.size()), 0);
        return true;
    }
    if (route == "app_permission_detail") {
        core_.uiEngine_.pushScreen("app_permission_detail", sc_.selectedPermAppName.empty() ? "Permissions" : sc_.selectedPermAppName, "Reset", "Cycle", "Back", 6, 0);
        return true;
    }
    if (route == "permission_history") {
        const auto logs = core_.db_.listPermissionLogs();
        core_.uiEngine_.pushScreen("permission_history", "Perm. logs", logs.empty() ? "" : "Clear", "", "Back", static_cast<int32_t>(logs.size()), 0);
        return true;
    }
    if (route == "software_update") {
        core_.uiEngine_.pushScreen("software_update", "Device update", "Check", "Check", "Back", 4, 0);
        return true;
    }
    if (route == "memory_status") {
        core_.uiEngine_.pushScreen("memory_status", "Memory", "Refresh", "Details", "Back", 4, 0);
        return true;
    }
    if (route == "device_info") {
        core_.uiEngine_.pushScreen("device_info", "Device info", "SW update", "", "Back", 6, 0);
        return true;
    }
    if (route == "restore_factory") {
        core_.uiEngine_.pushScreen("restore_factory", "Restore fact.", "Options", "Select", "Back", 2, 0);
        return true;
    }
    return false;
}

bool NokiaOsRuntime::handleSettingsConnKey(NokiaUiScreenId sid, NokiaKeyCode code, bool /*isLongPress*/, uint64_t nowMs) {
    if (code == NOKIA_KEY_SOFT_RIGHT) {
        popBackAndSync();
        return true;
    }

    auto moveSel = [&](int32_t count) {
        core_.uiEngine_.setItemCount(count);
        if (code == NOKIA_KEY_UP) (void)core_.uiEngine_.moveSelection(-1, count, true);
        if (code == NOKIA_KEY_DOWN) (void)core_.uiEngine_.moveSelection(1, count, true);
    };

    if (sid == NokiaUiScreenId::TONES_SETTINGS || sid == NokiaUiScreenId::PROFILE_EDIT) {
        const int32_t count = 5;
        const std::string pid = (sid == NokiaUiScreenId::PROFILE_EDIT) ? sc_.editingProfileId : activeProfileId_;
        const auto def = NokiaProfileService::defaultsFor(pid);
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        const int32_t idx = core_.uiEngine_.currentSelectedIndex();
        const std::string pfx = "prof_" + pid + "_";
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT || code == NOKIA_KEY_LEFT || code == NOKIA_KEY_RIGHT) {
            switch (idx) {
                case 0:
                    sc_.toneTarget = pfx + "ringtone";
                    navigateToRoute("tone_picker");
                    break;
                case 1: {
                    int32_t vol = 3;
                    try {
                        const std::string v = core_.db_.getSetting(pfx + "vol", std::to_string(def.ringVolume));
                        vol = std::clamp(std::stoi(v), 1, 5);
                    } catch (...) {}
                    vol = (code == NOKIA_KEY_LEFT) ? std::max(1, vol - 1) : ((vol % 5) + 1);
                    core_.db_.setSetting(pfx + "vol", std::to_string(vol));
                    core_.playBeep(880u + static_cast<uint32_t>(vol) * 100u, 80u);
                    break;
                }
                case 2: {
                    const bool cur = core_.db_.getSetting(pfx + "vibrate", def.vibratingAlert ? "1" : "0") == "1";
                    core_.db_.setSetting(pfx + "vibrate", cur ? "0" : "1");
                    if (!cur) core_.vibrate(80u);
                    break;
                }
                case 3:
                    sc_.toneTarget = pfx + "msg_tone";
                    navigateToRoute("tone_picker");
                    break;
                case 4: {
                    int32_t klev = def.keypadToneLevel;
                    try {
                        const std::string v = core_.db_.getSetting(pfx + "keypad_lvl", std::to_string(def.keypadToneLevel));
                        klev = std::clamp(std::stoi(v), 0, 3);
                    } catch (...) {}
                    klev = (klev + 1) % 4;
                    core_.db_.setSetting(pfx + "keypad_lvl", std::to_string(klev));
                    break;
                }
                default:
                    break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::TONE_PICKER) {
        const auto& tones = ringtoneOptions();
        const int32_t count = static_cast<int32_t>(tones.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
            core_.db_.setSetting(sc_.toneTarget, tones[static_cast<size_t>(idx)]);
            core_.playBeep(1046u, 110u);
            showToast("Saved: " + tones[static_cast<size_t>(idx)], nowMs);
            popBackAndSync();
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::DISPLAY_SETTINGS) {
        const int32_t count = 8;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: navigateToRoute("wallpaper_picker"); break;
                case 1: navigateToRoute("theme_picker"); break;
                case 2: {
                    const bool nextGrid = !core_.uiEngine_.isMainMenuGridMode();
                    core_.uiEngine_.setMainMenuGridMode(nextGrid);
                    core_.db_.setSetting("menu_view", nextGrid ? "grid" : "list");
                    showToast(nextGrid ? "Menu: Grid" : "Menu: List", nowMs);
                    break;
                }
                case 3: {
                    sc_.standbyFontColor = (sc_.standbyFontColor == "black") ? "white" : "black";
                    core_.db_.setSetting("standby_font_color", sc_.standbyFontColor);
                    showToast("Standby font: " + sc_.standbyFontColor, nowMs);
                    break;
                }
                case 4: {
                    displayBrightness_ = (displayBrightness_ >= 100) ? 40 : (displayBrightness_ + 15);
                    core_.setDisplayBrightness(static_cast<uint8_t>(displayBrightness_));
                    core_.db_.setSetting("brightness_pct", std::to_string(displayBrightness_));
                    showToast("Brightness: " + std::to_string(displayBrightness_) + "%", nowMs);
                    break;
                }
                case 5: {
                    static constexpr int32_t kTimeouts[] = {15, 30, 60, 120};
                    int next = 30;
                    for (int i = 0; i < 4; ++i) {
                        if (kTimeouts[i] == screenTimeoutSec_) {
                            next = kTimeouts[(i + 1) % 4];
                            break;
                        }
                    }
                    screenTimeoutSec_ = next;
                    core_.db_.setSetting("screen_timeout_sec", std::to_string(screenTimeoutSec_));
                    showToast("Timeout: " + std::to_string(screenTimeoutSec_) + "s", nowMs);
                    break;
                }
                case 6: {
                    alwaysOnClock_ = !alwaysOnClock_;
                    core_.db_.setSetting("always_on_clock", alwaysOnClock_ ? "1" : "0");
                    showToast(alwaysOnClock_ ? "Always-on clock: On" : "Always-on clock: Off", nowMs);
                    break;
                }
                case 7: {
                    aodAnalogue_ = !aodAnalogue_;
                    core_.db_.setSetting("aod_style", aodAnalogue_ ? "analogue" : "digital");
                    showToast(aodAnalogue_ ? "AOD: Analogue" : "AOD: Digital", nowMs);
                    break;
                }
                default:
                    break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::THEME_PICKER) {
        const auto& presets = NokiaThemeService::presets();
        const int32_t count = static_cast<int32_t>(presets.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
            const auto& p = presets[static_cast<size_t>(idx)];
            core_.themeService_.setActiveTheme(p.id);
            core_.themeService_.setActiveWallpaper(p.matchingWallpaperId);
            core_.db_.setSetting("theme_id", p.id);
            core_.db_.setSetting("wallpaper_id", p.matchingWallpaperId);
            showToast("Theme: " + p.displayName, nowMs);
            if (code == NOKIA_KEY_SELECT) popBackAndSync();
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WALLPAPER_PICKER) {
        const auto& presets = NokiaThemeService::presets();
        const int32_t count = static_cast<int32_t>(presets.size()) + 1;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
            if (idx == static_cast<int32_t>(presets.size())) {
                pendingPickTarget_ = PendingPickTarget::WALLPAPER_FILE;
                if (core_.hal_.host.request_action != nullptr) {
                    core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PICK_FILE, "image/*", "wallpaper");
                }
            } else {
                const auto& p = presets[static_cast<size_t>(idx)];
                core_.themeService_.setActiveWallpaper(p.matchingWallpaperId);
                core_.db_.setSetting("wallpaper_id", p.matchingWallpaperId);
                showToast("Wallpaper: " + p.displayName, nowMs);
                popBackAndSync();
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::DATE_TIME_SETTINGS) {
        const int32_t count = 5;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            auto st = core_.settingsService_.state();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0:
                    st.time24h = !st.time24h;
                    core_.settingsService_.syncState(st);
                    core_.db_.setSetting("time_24h", st.time24h ? "1" : "0");
                    break;
                case 1: {
                    if (st.dateFormat == "dd.MM.yyyy") st.dateFormat = "MM/dd/yyyy";
                    else if (st.dateFormat == "MM/dd/yyyy") st.dateFormat = "yyyy-MM-dd";
                    else st.dateFormat = "dd.MM.yyyy";
                    core_.settingsService_.syncState(st);
                    core_.db_.setSetting("date_format", st.dateFormat);
                    break;
                }
                case 2:
                    st.autoTimeUpdate = !st.autoTimeUpdate;
                    core_.settingsService_.syncState(st);
                    core_.db_.setSetting("auto_time_update", st.autoTimeUpdate ? "1" : "0");
                    break;
                default:
                    showToast(formattedClock() + " " + formattedDate(), nowMs);
                    break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::SHORTCUTS_SETTINGS) {
        const int32_t count = 5;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CONNECTIVITY_SETTINGS) {
        const int32_t count = 6;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            auto conn = core_.connectivityService_.state();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: navigateToRoute("bluetooth_manager"); break;
                case 1: navigateToRoute("wifi_manager"); break;
                case 2: navigateToRoute("wifi_hotspot"); break;
                case 3: {
                    if (NokiaOsCore::connCanEnableMobileData(flightMode_) != ConnectivityPolicyResult::ALLOW) {
                        showToast("Turn off Flight mode first", nowMs);
                    } else {
                        conn.mobileDataEnabled = !conn.mobileDataEnabled;
                        core_.connectivityService_.syncState(conn);
                        core_.db_.setSetting("mobile_data_enabled", conn.mobileDataEnabled ? "1" : "0");
                    }
                    break;
                }
                case 4: {
                    flightMode_ = !flightMode_;
                    conn.flightMode = flightMode_;
                    if (flightMode_) {
                        if (conn.bluetoothOn) (void)core_.btHwSetEnabled(false);
                        if (conn.wifiEnabled) (void)core_.wifiHwSetEnabled(false);
                        if (conn.hotspotOn) (void)core_.hotspotHwSetEnabled(false, conn.hotspotSsid, sc_.hotspotPassword, conn.hotspotSecurity);
                        conn.bluetoothOn = false;
                        conn.wifiEnabled = false;
                        conn.hotspotOn = false;
                        conn.mobileDataEnabled = false;
                    }
                    core_.connectivityService_.syncState(conn);
                    core_.db_.setSetting("flight_mode", flightMode_ ? "1" : "0");
                    showToast(flightMode_ ? "Flight mode on" : "Flight mode off", nowMs);
                    break;
                }
                case 5: {
                    const auto& modes = usbModesList();
                    size_t next = 0;
                    for (size_t i = 0; i < modes.size(); ++i) {
                        if (modes[i] == conn.usbMode) {
                            next = (i + 1) % modes.size();
                            break;
                        }
                    }
                    const std::string& nextLabel = modes[next];
                    NokiaUsbMode hwMode = NOKIA_USB_MODE_NONE;
                    if (nextLabel == "Charging only") hwMode = NOKIA_USB_MODE_CHARGE_ONLY;
                    else if (nextLabel == "Mass storage") hwMode = NOKIA_USB_MODE_MASS_STORAGE;
                    else if (nextLabel == "Media transfer") hwMode = NOKIA_USB_MODE_PTP;
                    if (core_.hal_.usb.set_mode != nullptr && !core_.hal_.usb.set_mode(core_.hal_.user_ctx, hwMode)) {
                        showToast("USB mode change failed", nowMs);
                        break;
                    }
                    conn.usbMode = nextLabel;
                    core_.connectivityService_.syncState(conn);
                    core_.db_.setSetting("usb_mode", conn.usbMode);
                    showToast("USB: " + conn.usbMode, nowMs);
                    break;
                }
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BLUETOOTH_MANAGER) {
        const int32_t count = 5;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            auto conn = core_.connectivityService_.state();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: {
                    if (NokiaOsCore::connCanEnableBluetooth(flightMode_) != ConnectivityPolicyResult::ALLOW) {
                        showToast("Turn off Flight mode first", nowMs);
                        return true;
                    }
                    const bool nextOn = !conn.bluetoothOn;
                    if (!core_.btHwSetEnabled(nextOn)) {
                        showToast("Bluetooth unavailable", nowMs);
                        break;
                    }
                    conn.bluetoothOn = nextOn;
                    core_.connectivityService_.syncState(conn);
                    core_.db_.setSetting("bt_enabled", nextOn ? "1" : "0");
                    showToast(nextOn ? "Bluetooth on" : "Bluetooth off", nowMs);
                    break;
                }
                case 1: {
                    const bool nextVis = !conn.bluetoothVisible;
                    if (!core_.btHwSetDiscoverable(nextVis, 120u)) {
                        showToast("Visibility change failed", nowMs);
                        break;
                    }
                    conn.bluetoothVisible = nextVis;
                    core_.connectivityService_.syncState(conn);
                    break;
                }
                case 2: navigateToRoute("bluetooth_search"); break;
                case 3: navigateToRoute("bluetooth_paired"); break;
                case 4:
                    openTextInput(TextInputConfig{"My phone's name", conn.bluetoothName, "Enter BT name", NokiaInputService::kTypeText, 32, false, false, ""}, [this](const std::string& val) {
                        if (val.empty()) return;
                        core_.btHwSetName(val);
                        auto c = core_.connectivityService_.state();
                        c.bluetoothName = val;
                        core_.connectivityService_.syncState(c);
                        showToast("Name updated");
                    });
                    break;
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BLUETOOTH_PAIRED) {
        core_.btHwSyncDevicesFromHal();
        const auto devs = core_.btPairedDevices();
        const int32_t count = static_cast<int32_t>(devs.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT && count > 0) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& d = devs[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            if (d.connected) {
                core_.btHwDisconnect(d.address);
                showToast("Disconnected", nowMs);
            } else {
                const bool ok = core_.btHwConnect(d.address);
                showToast(ok ? "Connected" : "Connect failed", nowMs);
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BLUETOOTH_SEARCH) {
        core_.btHwSyncDevicesFromHal();
        const auto devs = core_.btAllDevices();
        const int32_t count = static_cast<int32_t>(devs.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            (void)core_.btHwStartScan();
            showToast("Scanning...", nowMs);
            return true;
        }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& d = devs[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            const bool ok = core_.btHwPair(d.address);
            showToast(ok ? "Paired with " + d.name : "Pairing failed", nowMs);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WIFI_MANAGER) {
        const int32_t count = 4;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            auto conn = core_.connectivityService_.state();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: {
                    if (NokiaOsCore::connCanEnableWifi(flightMode_) != ConnectivityPolicyResult::ALLOW) {
                        showToast("Turn off Flight mode first", nowMs);
                        return true;
                    }
                    const bool next = !conn.wifiEnabled;
                    if (!core_.wifiHwSetEnabled(next)) {
                        showToast("Wi-Fi unavailable", nowMs);
                        break;
                    }
                    conn.wifiEnabled = next;
                    core_.connectivityService_.syncState(conn);
                    core_.db_.setSetting("wifi_enabled", next ? "1" : "0");
                    showToast(next ? "Wi-Fi on" : "Wi-Fi off", nowMs);
                    break;
                }
                case 1: navigateToRoute("wifi_networks"); break;
                case 2: navigateToRoute("wifi_hotspot"); break;
                case 3:
                    core_.wifiHwDisconnect();
                    showToast("Wi-Fi disconnected", nowMs);
                    break;
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WIFI_NETWORKS) {
        core_.wifiHwSyncNetworksFromHal();
        const auto nets = core_.wifiAllNetworks();
        const int32_t count = static_cast<int32_t>(nets.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            (void)core_.wifiHwStartScan();
            showToast("Scanning Wi-Fi...", nowMs);
            return true;
        }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto net = nets[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            if (net.security == NokiaWifiSecType::OPEN) {
                (void)core_.wifiHwConnect(net.ssid, "", net.security);
                showToast("Connecting to " + net.ssid, nowMs);
            } else {
                openTextInput(TextInputConfig{"Wi-Fi password", "", "Enter password", NokiaInputService::kTypePassword, 64, false, false, ""}, [this, net](const std::string& pass) {
                    (void)core_.wifiHwConnect(net.ssid, pass, net.security);
                    showToast("Connecting to " + net.ssid);
                });
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WIFI_HOTSPOT) {
        const int32_t count = 5;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            openScreenOptions();
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            auto conn = core_.connectivityService_.state();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: {
                    const auto res = NokiaOsCore::connCanEnableHotspot(flightMode_, conn.hotspotSsid, sc_.hotspotPassword, conn.hotspotSecurity);
                    if (!conn.hotspotOn && res != ConnectivityPolicyResult::ALLOW) {
                        showToast(res == ConnectivityPolicyResult::ERR_FLIGHT_MODE ? "Flight mode active" : "Invalid SSID/password", nowMs);
                        return true;
                    }
                    const bool next = !conn.hotspotOn;
                    if (!core_.hotspotHwSetEnabled(next, conn.hotspotSsid, sc_.hotspotPassword, conn.hotspotSecurity)) {
                        showToast("Hotspot unavailable", nowMs);
                        break;
                    }
                    conn.hotspotOn = next;
                    core_.connectivityService_.syncState(conn);
                    showToast(next ? "Hotspot active" : "Hotspot stopped", nowMs);
                    break;
                }
                case 1:
                    openTextInput(TextInputConfig{"Network name", conn.hotspotSsid, "SSID", NokiaInputService::kTypeText, 32, false, false, ""}, [this](const std::string& ssid) {
                        if (ssid.empty()) return;
                        auto c = core_.connectivityService_.state();
                        c.hotspotSsid = ssid;
                        core_.connectivityService_.syncState(c);
                        core_.db_.setSetting("hotspot_ssid", ssid);
                        showToast("SSID updated");
                    });
                    break;
                case 2:
                    conn.hotspotSecurity = NokiaOsCore::connCycleHotspotSecurity(conn.hotspotSecurity);
                    core_.connectivityService_.syncState(conn);
                    core_.db_.setSetting("hotspot_sec", conn.hotspotSecurity);
                    break;
                case 3:
                    openTextInput(TextInputConfig{"Hotspot password", sc_.hotspotPassword, "Min 8 chars", NokiaInputService::kTypePassword, 32, false, false, ""}, [this](const std::string& pw) {
                        if (pw.size() < 8u) { showToast("Need 8+ chars"); return; }
                        sc_.hotspotPassword = pw;
                        core_.db_.setSetting("hotspot_pass", pw);
                        showToast("Password updated");
                    });
                    break;
                case 4:
                    showToast("Clients: " + std::to_string(core_.hotspotClientCount()), nowMs);
                    break;
                default:
                    break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::LOCATION_SETTINGS) {
        const int32_t count = 3;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            auto conn = core_.connectivityService_.state();
            if (idx == 0) {
                conn.locationEnabled = !conn.locationEnabled;
                core_.connectivityService_.syncState(conn);
                core_.db_.setSetting("location_enabled", conn.locationEnabled ? "1" : "0");
                if (!conn.locationEnabled) {
                    sc_.hasGpsFix = false;
                    sc_.gpsStatus = "GPS off";
                } else if (core_.hal_.location.get_fix != nullptr) {
                    double lat = 0.0, lon = 0.0;
                    char statusBuf[64]{};
                    if (core_.hal_.location.get_fix(core_.hal_.user_ctx, &lat, &lon, nullptr, statusBuf, sizeof(statusBuf))) {
                        sc_.hasGpsFix = true;
                        sc_.gpsLat = lat;
                        sc_.gpsLon = lon;
                        sc_.gpsStatus = std::to_string(lat).substr(0, 8) + "," + std::to_string(lon).substr(0, 8);
                    } else {
                        sc_.hasGpsFix = false;
                        sc_.gpsStatus = statusBuf[0] != '\0' ? statusBuf : "Searching / Unavailable";
                    }
                }
                showToast(conn.locationEnabled ? "GPS location on" : "GPS location off", nowMs);
            } else if (idx == 1) {
                const bool avail = core_.hal_.location.is_available != nullptr && core_.hal_.location.is_available(core_.hal_.user_ctx);
                showToast(avail ? "GPS receiver ready" : "GPS unavailable", nowMs);
            } else if (idx == 2) {
                if (core_.hal_.location.get_fix != nullptr) {
                    double lat = 0.0, lon = 0.0;
                    char statusBuf[64]{};
                    if (core_.hal_.location.get_fix(core_.hal_.user_ctx, &lat, &lon, nullptr, statusBuf, sizeof(statusBuf))) {
                        sc_.hasGpsFix = true;
                        sc_.gpsLat = lat;
                        sc_.gpsLon = lon;
                        sc_.gpsStatus = std::to_string(lat).substr(0, 8) + "," + std::to_string(lon).substr(0, 8);
                        showToast("GPS fix acquired", nowMs);
                    } else {
                        sc_.hasGpsFix = false;
                        sc_.gpsStatus = statusBuf[0] != '\0' ? statusBuf : "No GPS fix";
                        showToast(sc_.gpsStatus, nowMs);
                    }
                } else {
                    sc_.gpsStatus = "GPS unavailable";
                    showToast("GPS unavailable", nowMs);
                }
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CALL_SETTINGS) {
        const int32_t count = 8;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            if (code == NOKIA_KEY_SOFT_LEFT) {
                openScreenOptions();
                return true;
            }
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            switch (idx) {
                case 0: navigateToRoute("call_divert_settings"); break;
                case 1: navigateToRoute("call_barring_settings"); break;
                case 2: {
                    const bool enable = !sc_.callWaiting;
                    bool ok = true;
                    if (core_.hal_.telephony.send_ussd != nullptr) {
                        char resp[256]{};
                        ok = core_.hal_.telephony.send_ussd(core_.hal_.user_ctx, resolvedCallSimSlot(), enable ? "*43#" : "#43#", resp, sizeof(resp));
                    }
                    if (ok) {
                        sc_.callWaiting = enable;
                        if (core_.db_.isOpen()) core_.db_.setSetting("call_waiting", sc_.callWaiting ? "1" : "0");
                        showToast(sc_.callWaiting ? "Call waiting on" : "Call waiting off", nowMs);
                    } else {
                        showToast("Call waiting failed", nowMs);
                    }
                    break;
                }
                case 3:
                    sc_.speedDialEnabled = !sc_.speedDialEnabled;
                    if (core_.db_.isOpen()) core_.db_.setSetting("speed_dial_enabled", sc_.speedDialEnabled ? "1" : "0");
                    showToast(sc_.speedDialEnabled ? "Speed dialling on" : "Speed dialling off", nowMs);
                    break;
                case 4:
                    sc_.anykeyAnswer = !sc_.anykeyAnswer;
                    if (core_.db_.isOpen()) core_.db_.setSetting("anykey_answer", sc_.anykeyAnswer ? "1" : "0");
                    showToast(sc_.anykeyAnswer ? "Anykey answer on" : "Anykey answer off", nowMs);
                    break;
                case 5:
                    sc_.summaryAfterCall = !sc_.summaryAfterCall;
                    if (core_.db_.isOpen()) core_.db_.setSetting("summary_after_call", sc_.summaryAfterCall ? "1" : "0");
                    showToast(sc_.summaryAfterCall ? "Call summary on" : "Call summary off", nowMs);
                    break;
                case 6:
                    sc_.autoRedial = !sc_.autoRedial;
                    if (core_.db_.isOpen()) core_.db_.setSetting("auto_redial", sc_.autoRedial ? "1" : "0");
                    showToast(sc_.autoRedial ? "Auto redial on" : "Auto redial off", nowMs);
                    break;
                case 7: {
                    std::string nextId = "Network";
                    if (sc_.sendCallerId == "Network") nextId = "Yes";
                    else if (sc_.sendCallerId == "Yes") nextId = "No";
                    bool ok = true;
                    if (nextId != "Network" && core_.hal_.telephony.send_ussd != nullptr) {
                        char resp[256]{};
                        ok = core_.hal_.telephony.send_ussd(core_.hal_.user_ctx, resolvedCallSimSlot(), nextId == "Yes" ? "*31#" : "#31#", resp, sizeof(resp));
                    }
                    if (ok) {
                        sc_.sendCallerId = nextId;
                        if (core_.db_.isOpen()) core_.db_.setSetting("send_caller_id", sc_.sendCallerId);
                        showToast("Caller ID: " + sc_.sendCallerId, nowMs);
                    } else {
                        showToast("Caller ID change failed", nowMs);
                    }
                    break;
                }
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CALL_DIVERT_SETTINGS) {
        const int32_t count = 5;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            if (idx == 4) {
                bool ok = true;
                if (core_.hal_.telephony.set_call_divert != nullptr) {
                    ok = core_.hal_.telephony.set_call_divert(core_.hal_.user_ctx, resolvedCallSimSlot(), 4, false, "");
                }
                if (ok) {
                    sc_.divertAllCalls = false;
                    sc_.divertWhenBusy = false;
                    sc_.divertNoAnswer = false;
                    sc_.divertUnreachable = false;
                    if (core_.db_.isOpen()) {
                        core_.db_.setSetting("divert_all", "0");
                        core_.db_.setSetting("divert_busy", "0");
                        core_.db_.setSetting("divert_no_answer", "0");
                        core_.db_.setSetting("divert_unreachable", "0");
                    }
                    showToast("All diverts cancelled", nowMs);
                } else {
                    showToast("Divert cancel failed", nowMs);
                }
                return true;
            }
            bool* flag = (idx == 0) ? &sc_.divertAllCalls : (idx == 1 ? &sc_.divertWhenBusy : (idx == 2 ? &sc_.divertNoAnswer : &sc_.divertUnreachable));
            const char* key = (idx == 0) ? "divert_all" : (idx == 1 ? "divert_busy" : (idx == 2 ? "divert_no_answer" : "divert_unreachable"));
            const bool enable = !(*flag);
            const std::string cleanMailbox = NokiaTelephonyService::normalizePhoneNumber(cm_.voiceMailboxNumber);
            if (enable && cleanMailbox.empty()) {
                showToast("Set voice mailbox number first", nowMs);
                return true;
            }
            bool ok = true;
            if (core_.hal_.telephony.set_call_divert != nullptr) {
                ok = core_.hal_.telephony.set_call_divert(core_.hal_.user_ctx, resolvedCallSimSlot(), idx, enable, cleanMailbox.c_str());
            }
            if (ok) {
                *flag = enable;
                if (core_.db_.isOpen()) core_.db_.setSetting(key, enable ? "1" : "0");
                showToast(enable ? "Divert activated" : "Divert cancelled", nowMs);
            } else {
                showToast("Divert unsupported or failed", nowMs);
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CALL_BARRING_SETTINGS) {
        const int32_t count = 3;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            if (core_.hal_.telephony.set_call_barring == nullptr) {
                showToast("Call barring unavailable", nowMs);
                return true;
            }
            const bool enable = (idx == 0) ? !sc_.barOutgoing : (idx == 1 ? !sc_.barIncoming : !sc_.barInternational);
            openTextInput(TextInputConfig{"Barring PIN", "", "4-digit PIN", NokiaInputService::kTypePassword, 4, false, false, ""}, [this, idx, enable](const std::string& pin) {
                const bool allDigits = (pin.size() == 4u) && std::all_of(pin.begin(), pin.end(), [](unsigned char c) { return c >= '0' && c <= '9'; });
                if (!allDigits) {
                    showToast("Enter 4-digit PIN");
                    return;
                }
                if (core_.hal_.telephony.set_call_barring(core_.hal_.user_ctx, resolvedCallSimSlot(), idx, enable, pin.c_str())) {
                    const char* dbKey = (idx == 0) ? "bar_outgoing" : (idx == 1 ? "bar_incoming" : "bar_international");
                    if (idx == 0) sc_.barOutgoing = enable;
                    else if (idx == 1) sc_.barIncoming = enable;
                    else sc_.barInternational = enable;
                    if (core_.db_.isOpen()) core_.db_.setSetting(dbKey, enable ? "1" : "0");
                    showToast("Call barring updated");
                } else {
                    showToast("Barring unsupported or failed");
                }
            });
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::DUAL_SIM_SETTINGS) {
        const int32_t count = 4;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            auto st = core_.settingsService_.state();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0:
                    if (st.dualSimMode == "Dual SIM") st.dualSimMode = "SIM 1 only";
                    else if (st.dualSimMode == "SIM 1 only") st.dualSimMode = "SIM 2 only";
                    else st.dualSimMode = "Dual SIM";
                    core_.db_.setSetting("dual_sim_mode", st.dualSimMode);
                    break;
                case 1:
                    if (st.defaultCallSim == "Ask always") st.defaultCallSim = "SIM 1";
                    else if (st.defaultCallSim == "SIM 1") st.defaultCallSim = "SIM 2";
                    else st.defaultCallSim = "Ask always";
                    core_.db_.setSetting("default_call_sim", st.defaultCallSim);
                    break;
                case 2:
                    if (st.defaultSmsSim == "Ask always") st.defaultSmsSim = "SIM 1";
                    else if (st.defaultSmsSim == "SIM 1") st.defaultSmsSim = "SIM 2";
                    else st.defaultSmsSim = "Ask always";
                    core_.db_.setSetting("default_sms_sim", st.defaultSmsSim);
                    break;
                case 3:
                    st.defaultDataSim = (st.defaultDataSim == "SIM 1") ? "SIM 2" : "SIM 1";
                    core_.db_.setSetting("default_data_sim", st.defaultDataSim);
                    break;
                default: break;
            }
            core_.settingsService_.syncState(st);
            activeCallSimSlot_ = resolvedCallSimSlot() + 1;
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::PHONE_SETTINGS) {
        const int32_t count = 6;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: navigateToRoute("language_picker"); break;
                case 1: {
                    static constexpr int32_t kGuardTimes[] = {0, 15, 30, 60, 120};
                    int32_t next = 0;
                    for (int i = 0; i < 5; ++i) {
                        if (kGuardTimes[i] == autoKeyguardSec_) {
                            next = kGuardTimes[(i + 1) % 5];
                            break;
                        }
                    }
                    autoKeyguardSec_ = next;
                    core_.db_.setSetting("auto_keyguard_sec", std::to_string(autoKeyguardSec_));
                    showToast(autoKeyguardSec_ == 0 ? "Auto keyguard: Off" : ("Auto keyguard: " + std::to_string(autoKeyguardSec_) + "s"), nowMs);
                    break;
                }
                case 2:
                    setKeypadLocked(true);
                    popToStandbyAndSync();
                    showToast("Keypad locked", nowMs);
                    break;
                case 3: navigateToRoute("boot_settings"); break;
                case 4: navigateToRoute("software_update"); break;
                case 5: navigateToRoute("device_info"); break;
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::LANGUAGE_PICKER) {
        const auto& langs = NokiaSettingsService::supportedLanguages();
        const int32_t count = static_cast<int32_t>(langs.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
            auto st = core_.settingsService_.state();
            st.languageCode = langs[static_cast<size_t>(idx)].code;
            core_.settingsService_.syncState(st);
            core_.db_.setSetting("language_code", st.languageCode);
            showToast(std::string("Language: ") + langs[static_cast<size_t>(idx)].label, nowMs);
            popBackAndSync();
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::ENHANCEMENTS_SETTINGS) {
        const int32_t count = 2;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            if (core_.uiEngine_.currentSelectedIndex() == 0) {
                const bool plugged = (core_.hal_.radio.is_headset_plugged != nullptr) &&
                                     core_.hal_.radio.is_headset_plugged(core_.hal_.user_ctx);
                showToast(plugged ? "Wired headset connected" : "No headset connected", nowMs);
            } else {
                showToast(core_.isCharging() ? "Charger connected" : "Charger not connected", nowMs);
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::CONFIG_SETTINGS) {
        const int32_t count = 5;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            auto st = core_.settingsService_.state();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0:
                    openTextInput(TextInputConfig{"Profile name", st.configDefaultName, "Profile", NokiaInputService::kTypeText, 32, false, false, ""}, [this](const std::string& v) {
                        auto s = core_.settingsService_.state();
                        s.configDefaultName = v;
                        core_.settingsService_.syncState(s);
                        core_.db_.setSetting("config_name", v);
                    });
                    break;
                case 1:
                    openTextInput(TextInputConfig{"Access point (APN)", st.configApn, "internet", NokiaInputService::kTypeText, 48, false, false, ""}, [this](const std::string& v) {
                        if (!NokiaSettingsService::isValidApn(v)) { showToast("Invalid APN"); return; }
                        auto s = core_.settingsService_.state();
                        s.configApn = v;
                        core_.settingsService_.syncState(s);
                        core_.db_.setSetting("config_apn", v);
                    });
                    break;
                case 2:
                    openTextInput(TextInputConfig{"Proxy address", st.configProxy, "Optional", NokiaInputService::kTypeText, 64, false, false, ""}, [this](const std::string& v) {
                        auto s = core_.settingsService_.state();
                        s.configProxy = v;
                        core_.settingsService_.syncState(s);
                        core_.db_.setSetting("config_proxy", v);
                    });
                    break;
                case 3:
                    openTextInput(TextInputConfig{"Proxy port", std::to_string(st.configProxyPort), "0..65535", NokiaInputService::kTypeNumber, 6, false, false, ""}, [this](const std::string& v) {
                        int port = 0;
                        try { port = std::stoi(v); } catch (...) { port = -1; }
                        if (!NokiaSettingsService::isValidProxyPort(port)) { showToast("Invalid port"); return; }
                        auto s = core_.settingsService_.state();
                        s.configProxyPort = port;
                        core_.settingsService_.syncState(s);
                        core_.db_.setSetting("config_port", std::to_string(port));
                    });
                    break;
                case 4: {
                    if (st.configApnAuth == "None") st.configApnAuth = "PAP";
                    else if (st.configApnAuth == "PAP") st.configApnAuth = "CHAP";
                    else st.configApnAuth = "None";
                    core_.settingsService_.syncState(st);
                    core_.db_.setSetting("config_auth", st.configApnAuth);
                    break;
                }
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::SECURITY_SETTINGS) {
        const int32_t count = 3;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0:
                    sc_.simPinEnabled = !sc_.simPinEnabled;
                    core_.db_.setSetting("sim_pin_enabled", sc_.simPinEnabled ? "1" : "0");
                    break;
                case 1: {
                    const bool target = !sc_.phoneLockEnabled;
                    openTextInput(TextInputConfig{"Enter security code", "", "Default: 1234", NokiaInputService::kTypePassword, 8, false, false, ""}, [this, target](const std::string& entered) {
                        if (entered != sc_.accessPin) {
                            showToast("Wrong security code");
                            return;
                        }
                        sc_.phoneLockEnabled = target;
                        core_.db_.setSetting("phone_lock_enabled", target ? "1" : "0");
                        showToast(target ? "Phone lock: On" : "Phone lock: Off");
                    });
                    break;
                }
                case 2: navigateToRoute("access_codes_settings"); break;
                default: break;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::ACCESS_CODES_SETTINGS) {
        const int32_t count = 1;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            openTextInput(TextInputConfig{"Current security code", "", "Default: 1234", NokiaInputService::kTypePassword, 8, false, false, ""}, [this](const std::string& cur) {
                if (cur != sc_.accessPin) {
                    showToast("Wrong security code");
                    return;
                }
                openTextInput(TextInputConfig{"New security code", "", "4-8 digits", NokiaInputService::kTypePassword, 8, false, false, ""}, [this](const std::string& v) {
                    if (v.size() < 4u) { showToast("Min 4 digits"); return; }
                    sc_.accessPin = v;
                    core_.db_.setSetting("access_pin", v);
                    showToast("Code changed");
                });
            });
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::BOOT_SETTINGS) {
        const int32_t count = 3;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            if (idx == 0 || idx == 1) {
                sc_.bootModePref = idx;
                core_.db_.setSetting("boot_mode_pref", std::to_string(idx));
                showToast(idx == 0 ? "Normal boot selected" : "Fast boot selected", nowMs);
            } else {
                setSurfaceMode(NOKIA_HOST_SURFACE_NONE);
                core_.beginBoot(NokiaBootMode::RECOVERY);
                recoveryIndex_ = 0;
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::ACCESSIBILITY_SETTINGS) {
        const int32_t count = 6;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            auto cfg = core_.accessibilityService_.config();
            switch (core_.uiEngine_.currentSelectedIndex()) {
                case 0: cfg.high_contrast_focus = !cfg.high_contrast_focus; break;
                case 1: cfg.selection_highlight_high_contrast = !cfg.selection_highlight_high_contrast; break;
                case 2: cfg.announcements_enabled = !cfg.announcements_enabled; break;
                case 3: cfg.tts_enabled = !cfg.tts_enabled; break;
                case 4: cfg.text_scale = (cfg.text_scale >= 1.25f) ? 1.0f : 1.3f; break;
                case 5: cfg.long_press_ms = (cfg.long_press_ms >= 700u) ? 450u : 800u; break;
                default: break;
            }
            core_.a11ySetConfig(cfg);
            showToast("Accessibility updated", nowMs);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::EMERGENCY_ALERTS_SETTINGS) {
        const int32_t count = 7;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            navigateToRoute("emergency_alerts_history");
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            auto cfg = core_.alertConfig();
            if (idx == 0) {
                showToast("National alerts are mandatory", nowMs);
            } else if (idx >= 1 && idx <= 4) {
                const bool cur = core_.alertIsCategoryEnabled(idx);
                core_.alertSetCategoryEnabled(idx, !cur);
            } else if (idx == 5) {
                cfg.alertSoundEnabled = !cfg.alertSoundEnabled;
                core_.alertSyncConfig(cfg);
            } else if (idx == 6) {
                cfg.alertVibrateEnabled = !cfg.alertVibrateEnabled;
                core_.alertSyncConfig(cfg);
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::EMERGENCY_ALERTS_HISTORY) {
        const auto hist = core_.alertHistory();
        const int32_t count = static_cast<int32_t>(hist.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT && count > 0) {
            core_.alertClearHistory();
            core_.uiEngine_.setItemCount(0);
            core_.uiEngine_.setSelectedIndex(0);
            showToast("Alert history cleared", nowMs);
            return true;
        }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& a = hist[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            openConfirmDialog(a.title, a.body, nullptr);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::PERMISSION_MANAGER) {
        const auto apps = core_.db_.listJ2meApps();
        const int32_t count = static_cast<int32_t>(apps.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            navigateToRoute("permission_history");
            return true;
        }
        if (code == NOKIA_KEY_SELECT && count > 0) {
            const auto& app = apps[static_cast<size_t>(std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1))];
            sc_.selectedPermAppId = app.id;
            sc_.selectedPermAppName = app.name;
            navigateToRoute("app_permission_detail");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::APP_PERMISSION_DETAIL) {
        static constexpr const char* kPermNames[6] = {"INTERNET", "FILE_ACCESS", "CAMERA", "MICROPHONE", "LOCATION", "SMS"};
        const int32_t count = 6;
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT) {
            if (sc_.selectedPermAppId.empty()) return true;
            core_.db_.resetPermissionsForApp(sc_.selectedPermAppId);
            core_.permClearSessionForApp(sc_.selectedPermAppId);
            showToast("Permissions reset", nowMs);
            return true;
        }
        if (code == NOKIA_KEY_SELECT) {
            if (sc_.selectedPermAppId.empty()) return true;
            const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, count - 1);
            const std::string permName = kPermNames[idx];
            std::string cur = "PROMPT";
            for (const auto& r : core_.db_.listPermissionRecords()) {
                if (r.appId == sc_.selectedPermAppId && r.permission == permName) {
                    cur = r.decision;
                    break;
                }
            }
            const std::string next = (cur == "PROMPT") ? "ALLOW" : ((cur == "ALLOW") ? "DENY" : "PROMPT");
            DbPermissionRecord rec;
            rec.appId = sc_.selectedPermAppId;
            rec.permission = permName;
            rec.decision = next;
            rec.updatedAt = static_cast<int64_t>(nowMs);
            core_.db_.upsertPermissionRecord(rec);
            DbPermissionLog pl;
            pl.appId = sc_.selectedPermAppId;
            pl.appName = sc_.selectedPermAppName;
            pl.permission = permName;
            pl.decision = next;
            pl.timestamp = static_cast<int64_t>(nowMs);
            core_.db_.insertPermissionLog(pl);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::PERMISSION_HISTORY) {
        const auto logs = core_.db_.listPermissionLogs();
        const int32_t count = static_cast<int32_t>(logs.size());
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(count);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT && count > 0) {
            core_.db_.clearPermissionLogs();
            core_.uiEngine_.setItemCount(0);
            core_.uiEngine_.setSelectedIndex(0);
            showToast("Logs cleared", nowMs);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::SOFTWARE_UPDATE) {
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(4);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            if (idx == 3) {
                const std::string curUrl = core_.db_.getSetting("update_url", sc_.updateUrl);
                openTextInput(TextInputConfig{"Update endpoint URL", curUrl, "https://.../version.json", NokiaInputService::kTypeUrl, 192, false, false, ""}, [this](const std::string& v) {
                    sc_.updateUrl = v;
                    core_.db_.setSetting("update_url", v);
                    showToast("Update URL saved");
                });
                return true;
            }
            const std::string url = core_.db_.getSetting("update_url", sc_.updateUrl);
            if (url.empty()) {
                showToast("Offline: no update URL set", nowMs);
            } else if (core_.hal_.host.request_action != nullptr) {
                core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_CHECK_UPDATE, url.c_str(), "1.0.0");
                showToast("Checking for updates...", nowMs);
            } else {
                showToast("Offline mode", nowMs);
            }
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::MEMORY_STATUS) {
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(4);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            showToast("Storage stats refreshed", nowMs);
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::DEVICE_INFO) {
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(6);
            return true;
        }
        if (code == NOKIA_KEY_SOFT_LEFT || code == NOKIA_KEY_SELECT) {
            navigateToRoute("software_update");
            return true;
        }
        return true;
    }

    if (sid == NokiaUiScreenId::RESTORE_FACTORY) {
        if (code == NOKIA_KEY_UP || code == NOKIA_KEY_DOWN) {
            moveSel(2);
            return true;
        }
        if (code == NOKIA_KEY_SELECT || code == NOKIA_KEY_SOFT_LEFT) {
            const int32_t idx = core_.uiEngine_.currentSelectedIndex();
            if (idx == 0) {
                openConfirmDialog("Restore settings", "Reset theme, profile and network settings?", [this]() {
                    core_.db_.resetFactorySettings();
                    loadSettingsFromDb();
                    showToast("Settings restored");
                });
            } else {
                openConfirmDialog("Restore all data", "Erase all contacts, messages and user files?", [this]() {
                    core_.db_.resetFactoryAll();
                    loadSettingsFromDb();
                    popToStandbyAndSync();
                    showToast("Factory reset complete");
                });
            }
            return true;
        }
        return true;
    }

    return false;
}

bool NokiaOsRuntime::openSettingsConnOptions(NokiaUiScreenId sid) {
    if (sid == NokiaUiScreenId::WALLPAPER_PICKER) {
        openContextOptions({"Apply preset", "Pick photo from host"}, [this](int32_t idx) {
            if (idx == 0) {
                const auto& presets = NokiaThemeService::presets();
                const int32_t sel = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(presets.size()) - 1);
                core_.themeService_.setActiveWallpaper(presets[static_cast<size_t>(sel)].matchingWallpaperId);
                core_.db_.setSetting("wallpaper_id", presets[static_cast<size_t>(sel)].matchingWallpaperId);
                popBackAndSync();
            } else {
                pendingPickTarget_ = PendingPickTarget::WALLPAPER_FILE;
                if (core_.hal_.host.request_action != nullptr) {
                    core_.hal_.host.request_action(core_.hal_.user_ctx, NOKIA_HOST_ACT_PICK_FILE, "image/*", "wallpaper");
                }
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::BLUETOOTH_PAIRED) {
        const auto devs = core_.btPairedDevices();
        if (devs.empty()) return true;
        const int32_t idx = std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, static_cast<int32_t>(devs.size()) - 1);
        const auto dev = devs[static_cast<size_t>(idx)];
        openContextOptions({dev.connected ? "Disconnect" : "Connect", "Remove pairing"}, [this, dev](int32_t opt) {
            if (opt == 0) {
                if (dev.connected) core_.btHwDisconnect(dev.address);
                else (void)core_.btHwConnect(dev.address);
            } else {
                core_.btHwUnpair(dev.address);
                const int32_t rem = static_cast<int32_t>(core_.btPairedDevices().size());
                core_.uiEngine_.setItemCount(rem);
                core_.uiEngine_.setSelectedIndex(rem == 0 ? 0 : std::clamp(core_.uiEngine_.currentSelectedIndex(), 0, rem - 1));
                showToast("Unpaired");
            }
        });
        return true;
    }
    if (sid == NokiaUiScreenId::CALL_SETTINGS) {
        const int32_t sel = core_.uiEngine_.currentSelectedIndex();
        if (sel == 3) {
            openContextOptions({sc_.speedDialEnabled ? "Turn off" : "Turn on", "Assign keys (2-9)"}, [this](int32_t opt) {
                if (opt == 0) {
                    sc_.speedDialEnabled = !sc_.speedDialEnabled;
                    if (core_.db_.isOpen()) core_.db_.setSetting("speed_dial_enabled", sc_.speedDialEnabled ? "1" : "0");
                    showToast(sc_.speedDialEnabled ? "Speed dialling on" : "Speed dialling off");
                } else {
                    navigateToRoute("speed_dial");
                }
            });
            return true;
        }
        handleSettingsConnKey(sid, NOKIA_KEY_SELECT, false, lastTickMs_);
        return true;
    }
    if (sid == NokiaUiScreenId::BLUETOOTH_MANAGER || sid == NokiaUiScreenId::WIFI_MANAGER ||
        sid == NokiaUiScreenId::WIFI_HOTSPOT || sid == NokiaUiScreenId::TONE_PICKER ||
        sid == NokiaUiScreenId::DATE_TIME_SETTINGS || sid == NokiaUiScreenId::CONFIG_SETTINGS ||
        sid == NokiaUiScreenId::SECURITY_SETTINGS || sid == NokiaUiScreenId::DUAL_SIM_SETTINGS ||
        sid == NokiaUiScreenId::CALL_DIVERT_SETTINGS || sid == NokiaUiScreenId::CALL_BARRING_SETTINGS ||
        sid == NokiaUiScreenId::ACCESSIBILITY_SETTINGS || sid == NokiaUiScreenId::LOCATION_SETTINGS ||
        sid == NokiaUiScreenId::RESTORE_FACTORY) {
        handleSettingsConnKey(sid, NOKIA_KEY_SELECT, false, lastTickMs_);
        return true;
    }
    return false;
}

bool NokiaOsRuntime::renderSettingsConnScreen(NokiaUiScreenId sid, NokiaFbRenderState& out) const {
    if (sid == NokiaUiScreenId::PROFILES_LIST ||
        sid == NokiaUiScreenId::SETTINGS_HOME) {
        return false;
    }

    if (sid == NokiaUiScreenId::DISPLAY_SETTINGS) {
        const auto& presets = NokiaThemeService::presets();
        const std::string activeThemeId = core_.themeService_.activeThemeId();
        const std::string activeWallId = core_.themeService_.activeWallpaperId();
        std::string themeLabel = activeThemeId;
        std::string wallLabel = "Custom";
        for (const auto& p : presets) {
            if (p.id == activeThemeId) themeLabel = p.displayName;
            if (p.matchingWallpaperId == activeWallId) wallLabel = p.displayName;
        }
        out.mode = 1;
        out.headerTitle = "Display";
        out.rowLabels = {
            "Wallpaper",
            "Theme",
            "Menu view",
            "Standby font",
            "Brightness",
            "Screen timeout",
            "Always-on clock",
            "AOD style"
        };
        out.rowValues = {
            wallLabel,
            themeLabel,
            core_.uiEngine_.isMainMenuGridMode() ? "Grid" : "List",
            sc_.standbyFontColor == "black" ? "Black" : "White",
            std::to_string(displayBrightness_) + "%",
            std::to_string(screenTimeoutSec_) + "s",
            alwaysOnClock_ ? "On" : "Off",
            aodAnalogue_ ? "Analogue" : "Digital"
        };
        return true;
    }

    if (sid == NokiaUiScreenId::TONES_SETTINGS || sid == NokiaUiScreenId::PROFILE_EDIT) {
        const std::string pid = (sid == NokiaUiScreenId::PROFILE_EDIT) ? sc_.editingProfileId : activeProfileId_;
        const auto def = NokiaProfileService::defaultsFor(pid);
        const std::string pfx = "prof_" + pid + "_";
        const std::string ringtone = core_.db_.getSetting(pfx + "ringtone", def.ringtone);
        const std::string vol = core_.db_.getSetting(pfx + "vol", std::to_string(def.ringVolume));
        const bool vib = core_.db_.getSetting(pfx + "vibrate", def.vibratingAlert ? "1" : "0") == "1";
        const std::string msgTone = core_.db_.getSetting(pfx + "msg_tone", def.messageTone);
        const std::string kLvl = core_.db_.getSetting(pfx + "keypad_lvl", std::to_string(def.keypadToneLevel));
        out.mode = 1;
        out.headerTitle = (sid == NokiaUiScreenId::PROFILE_EDIT) ? def.displayName : "Tones";
        out.rowLabels = {"Ringing tone", "Ringing volume", "Vibrating alert", "Message alert", "Keypad tones"};
        out.rowValues = {ringtone, "Level " + vol, vib ? "On" : "Off", msgTone, "Level " + kLvl};
        return true;
    }

    if (sid == NokiaUiScreenId::TONE_PICKER) {
        out.mode = 1;
        out.headerTitle = "Select tone";
        out.rowLabels = ringtoneOptions();
        return true;
    }

    if (sid == NokiaUiScreenId::THEME_PICKER) {
        const auto& presets = NokiaThemeService::presets();
        const std::string act = core_.themeService_.activeThemeId();
        out.mode = 1;
        out.headerTitle = "Themes";
        out.showRadioDots = true;
        out.activeRowIndex = 0;
        for (size_t i = 0; i < presets.size(); ++i) {
            out.rowLabels.push_back(presets[i].displayName);
            out.rowValues.push_back(presets[i].isDark ? "Dark" : "Light");
            if (presets[i].id == act) out.activeRowIndex = static_cast<int32_t>(i);
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WALLPAPER_PICKER) {
        const auto& presets = NokiaThemeService::presets();
        const std::string act = core_.themeService_.activeWallpaperId();
        out.mode = 1;
        out.headerTitle = "Wallpaper";
        out.showRadioDots = true;
        out.activeRowIndex = static_cast<int32_t>(presets.size());
        for (size_t i = 0; i < presets.size(); ++i) {
            out.rowLabels.push_back(presets[i].displayName);
            if (presets[i].matchingWallpaperId == act) out.activeRowIndex = static_cast<int32_t>(i);
        }
        out.rowLabels.push_back("Custom image...");
        return true;
    }

    if (sid == NokiaUiScreenId::DATE_TIME_SETTINGS) {
        const auto st = core_.settingsService_.state();
        out.mode = 1;
        out.headerTitle = "Date & time";
        out.rowLabels = {"Time format", "Date format", "Auto-update time", "Current time", "Current date"};
        out.rowValues = {st.time24h ? "24-hour" : "12-hour", st.dateFormat, st.autoTimeUpdate ? "On" : "Off", formattedClock(), formattedDate()};
        return true;
    }

    if (sid == NokiaUiScreenId::SHORTCUTS_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Shortcuts";
        out.rowLabels = {"Left softkey", "Right softkey", "Nav key up", "Nav key left", "Nav key right"};
        out.rowValues = {"Go to", "Names", "Camera", "Create SMS", "Calendar"};
        return true;
    }

    if (sid == NokiaUiScreenId::CONNECTIVITY_SETTINGS) {
        const auto c = core_.connectivityService_.state();
        out.mode = 1;
        out.headerTitle = "Connectivity";
        out.showChevrons = true;
        out.rowLabels = {"Bluetooth", "Wi-Fi", "Wi-Fi hotspot", "Mobile data", "Flight mode", "USB mode"};
        out.rowValues = {
            c.bluetoothOn ? "On" : "Off",
            c.wifiEnabled ? (c.wifiConnected ? "Connected" : "On") : "Off",
            c.hotspotOn ? "Active" : "Off",
            c.mobileDataEnabled ? "On" : "Off",
            c.flightMode ? "On" : "Off",
            c.usbMode
        };
        return true;
    }

    if (sid == NokiaUiScreenId::BLUETOOTH_MANAGER) {
        const auto c = core_.connectivityService_.state();
        out.mode = 1;
        out.headerTitle = "Bluetooth";
        out.rowLabels = {"Bluetooth", "My phone visibility", "Search audio/dev", "Paired devices", "My phone's name"};
        out.rowValues = {
            c.bluetoothOn ? "On" : "Off",
            c.bluetoothVisible ? "Shown to all" : "Hidden",
            std::to_string(core_.btAllDevices().size()) + " found",
            std::to_string(core_.btPairedDevices().size()) + " paired",
            c.bluetoothName
        };
        return true;
    }

    if (sid == NokiaUiScreenId::BLUETOOTH_PAIRED || sid == NokiaUiScreenId::BLUETOOTH_SEARCH) {
        const auto devs = (sid == NokiaUiScreenId::BLUETOOTH_PAIRED) ? core_.btPairedDevices() : core_.btAllDevices();
        out.headerTitle = (sid == NokiaUiScreenId::BLUETOOTH_PAIRED) ? "Paired devices" : "Search devices";
        if (devs.empty()) {
            out.mode = 2;
            out.bodyText = (sid == NokiaUiScreenId::BLUETOOTH_PAIRED) ? "No paired Bluetooth devices." : "No devices found.\nPress Scan to search.";
        } else {
            out.mode = 1;
            for (const auto& d : devs) {
                out.rowLabels.push_back(d.name.empty() ? d.address : d.name);
                out.rowValues.push_back(d.connected ? "Connected" : (d.paired ? "Paired" : (std::to_string(d.rssi) + " dBm")));
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WIFI_MANAGER) {
        const auto c = core_.connectivityService_.state();
        out.mode = 1;
        out.headerTitle = "Wi-Fi";
        out.rowLabels = {"Wi-Fi", "Available networks", "Portable hotspot", "Disconnect"};
        out.rowValues = {
            c.wifiEnabled ? "On" : "Off",
            core_.wifiConnectedSsid().empty() ? (std::to_string(core_.wifiAllNetworks().size()) + " nets") : core_.wifiConnectedSsid(),
            c.hotspotOn ? "On" : "Off",
            core_.wifiConnectedSsid().empty() ? "-" : "Active"
        };
        return true;
    }

    if (sid == NokiaUiScreenId::WIFI_NETWORKS) {
        const auto nets = core_.wifiAllNetworks();
        out.headerTitle = "Wi-Fi networks";
        if (nets.empty()) {
            out.mode = 2;
            out.bodyText = "No Wi-Fi networks in range.\nPress Scan to refresh.";
        } else {
            out.mode = 1;
            for (const auto& n : nets) {
                out.rowLabels.push_back(n.ssid);
                out.rowValues.push_back(n.connected ? "Connected" : NokiaOsCore::wifiSecurityLabel(n.security));
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::WIFI_HOTSPOT) {
        const auto c = core_.connectivityService_.state();
        out.mode = 1;
        out.headerTitle = "Wi-Fi hotspot";
        out.rowLabels = {"Hotspot", "Network name", "Security", "Password", "Connected clients"};
        out.rowValues = {
            c.hotspotOn ? "Active" : "Off",
            c.hotspotSsid,
            c.hotspotSecurity,
            std::string(sc_.hotspotPassword.size(), '*'),
            std::to_string(core_.hotspotClientCount())
        };
        return true;
    }

    if (sid == NokiaUiScreenId::LOCATION_SETTINGS) {
        const auto c = core_.connectivityService_.state();
        out.mode = 1;
        out.headerTitle = "Location";
        out.rowLabels = {"GPS positioning", "Assisted GPS", "Coordinates / Fix"};
        out.rowValues = {
            c.locationEnabled ? "On" : "Off",
            core_.hal_.location.is_available != nullptr && core_.hal_.location.is_available(core_.hal_.user_ctx) ? "Ready" : "Unavailable",
            sc_.gpsStatus
        };
        return true;
    }

    if (sid == NokiaUiScreenId::CALL_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Call settings";
        out.showChevrons = false;
        out.rowLabels = {
            "Call divert",
            "Call barring",
            "Call waiting",
            "Speed dialling",
            "Anykey answer",
            "Summary after call",
            "Auto redial",
            "Send my caller ID"
        };
        out.rowValues = {
            ">",
            ">",
            sc_.callWaiting ? "On" : "Off",
            sc_.speedDialEnabled ? "On" : "Off",
            sc_.anykeyAnswer ? "On" : "Off",
            sc_.summaryAfterCall ? "On" : "Off",
            sc_.autoRedial ? "On" : "Off",
            sc_.sendCallerId
        };
        const int32_t sel = core_.uiEngine_.currentSelectedIndex();
        out.softLeft = (sel <= 1) ? "Open" : ((sel == 3) ? "Options" : "Change");
        out.softCenter = (sel <= 1) ? "Open" : "Change";
        out.softRight = "Back";
        return true;
    }

    if (sid == NokiaUiScreenId::CALL_DIVERT_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Call divert";
        out.rowLabels = {
            "All voice calls",
            "If busy",
            "If not answered",
            "If unreachable",
            "Cancel all diverts"
        };
        out.rowValues = {
            sc_.divertAllCalls ? "On" : "Off",
            sc_.divertWhenBusy ? "On" : "Off",
            sc_.divertNoAnswer ? "On" : "Off",
            sc_.divertUnreachable ? "On" : "Off",
            "Reset"
        };
        return true;
    }

    if (sid == NokiaUiScreenId::CALL_BARRING_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Call barring";
        out.rowLabels = {"Outgoing calls", "Incoming calls", "International calls"};
        out.rowValues = {sc_.barOutgoing ? "Barred" : "Off", sc_.barIncoming ? "Barred" : "Off", sc_.barInternational ? "Barred" : "Off"};
        return true;
    }

    if (sid == NokiaUiScreenId::DUAL_SIM_SETTINGS) {
        const auto st = core_.settingsService_.state();
        out.mode = 1;
        out.headerTitle = "Dual SIM";
        out.rowLabels = {"SIM mode", "Calls", "Messages", "Mobile data"};
        out.rowValues = {st.dualSimMode, st.defaultCallSim, st.defaultSmsSim, st.defaultDataSim};
        return true;
    }

    if (sid == NokiaUiScreenId::PHONE_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Phone";
        out.showChevrons = true;
        out.rowLabels = {"Language", "Auto keyguard", "Lock keypad", "Boot options", "Software update", "Device details"};
        out.rowValues = {
            NokiaSettingsService::languageLabel(core_.settingsService_.state().languageCode),
            autoKeyguardSec_ == 0 ? "Off" : (std::to_string(autoKeyguardSec_) + "s"),
            keypadLocked_ ? "Locked" : "Unlocked",
            sc_.bootModePref == 1 ? "Fast" : "Normal",
            "v1.0",
            ""
        };
        return true;
    }

    if (sid == NokiaUiScreenId::LANGUAGE_PICKER) {
        const auto& langs = NokiaSettingsService::supportedLanguages();
        const std::string cur = core_.settingsService_.state().languageCode;
        out.mode = 1;
        out.headerTitle = "Language";
        out.showRadioDots = true;
        out.activeRowIndex = 0;
        for (size_t i = 0; i < langs.size(); ++i) {
            out.rowLabels.push_back(langs[i].label);
            out.rowValues.push_back(langs[i].code);
            if (cur == langs[i].code) out.activeRowIndex = static_cast<int32_t>(i);
        }
        return true;
    }

    if (sid == NokiaUiScreenId::ENHANCEMENTS_SETTINGS) {
        const bool plugged = (core_.hal_.radio.is_headset_plugged != nullptr) &&
                             core_.hal_.radio.is_headset_plugged(core_.hal_.user_ctx);
        out.mode = 1;
        out.headerTitle = "Enhancements";
        out.rowLabels = {"Headset", "Charger"};
        out.rowValues = {plugged ? "Connected" : "None", core_.isCharging() ? "Charging" : "Not connected"};
        return true;
    }

    if (sid == NokiaUiScreenId::CONFIG_SETTINGS) {
        const auto st = core_.settingsService_.state();
        out.mode = 1;
        out.headerTitle = "Configuration";
        out.rowLabels = {"Config profile", "Access point (APN)", "Proxy address", "Proxy port", "Authentication"};
        out.rowValues = {st.configDefaultName, st.configApn, st.configProxy.empty() ? "None" : st.configProxy, std::to_string(st.configProxyPort), st.configApnAuth};
        return true;
    }

    if (sid == NokiaUiScreenId::SECURITY_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Security";
        out.rowLabels = {"PIN code request", "Phone lock", "Change access codes"};
        out.rowValues = {sc_.simPinEnabled ? "On" : "Off", sc_.phoneLockEnabled ? "On" : "Off", "Security code"};
        return true;
    }

    if (sid == NokiaUiScreenId::ACCESS_CODES_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Access codes";
        out.rowLabels = {"Security code"};
        out.rowValues = {std::string(sc_.accessPin.size(), '*')};
        return true;
    }

    if (sid == NokiaUiScreenId::BOOT_SETTINGS) {
        out.mode = 1;
        out.headerTitle = "Boot options";
        out.showRadioDots = true;
        out.activeRowIndex = sc_.bootModePref;
        out.rowLabels = {"Normal boot", "Fast boot", "Enter Recovery console"};
        return true;
    }

    if (sid == NokiaUiScreenId::ACCESSIBILITY_SETTINGS) {
        const auto cfg = core_.accessibilityService_.config();
        out.mode = 1;
        out.headerTitle = "Accessibility";
        out.rowLabels = {"High-contrast focus", "Bold selection", "Screen reader notes", "Speech / TTS", "Text size", "Key hold timing"};
        out.rowValues = {
            cfg.high_contrast_focus ? "On" : "Off",
            cfg.selection_highlight_high_contrast ? "On" : "Off",
            cfg.announcements_enabled ? "On" : "Off",
            cfg.tts_enabled ? "On" : "Off",
            cfg.text_scale > 1.1f ? "Large" : "Normal",
            std::to_string(cfg.long_press_ms) + " ms"
        };
        return true;
    }

    if (sid == NokiaUiScreenId::EMERGENCY_ALERTS_SETTINGS) {
        const auto cfg = core_.alertConfig();
        out.mode = 1;
        out.headerTitle = "Emerg. alerts";
        out.rowLabels = {"National alerts", "Extreme threats", "Severe threats", "AMBER alerts", "Test alerts", "Alert sound", "Alert vibration"};
        out.rowValues = {
            "Mandatory",
            cfg.extremeAlertsEnabled ? "On" : "Off",
            cfg.severeAlertsEnabled ? "On" : "Off",
            cfg.amberAlertsEnabled ? "On" : "Off",
            cfg.testAlertsEnabled ? "On" : "Off",
            cfg.alertSoundEnabled ? "On" : "Off",
            cfg.alertVibrateEnabled ? "On" : "Off"
        };
        return true;
    }

    if (sid == NokiaUiScreenId::EMERGENCY_ALERTS_HISTORY) {
        const auto hist = core_.alertHistory();
        out.headerTitle = "Alert history";
        if (hist.empty()) {
            out.mode = 2;
            out.bodyText = "No emergency broadcast alerts received.";
        } else {
            out.mode = 1;
            for (const auto& a : hist) {
                out.rowLabels.push_back(a.title);
                out.rowValues.push_back(NokiaEmergencyAlertService::categoryLabel(static_cast<int32_t>(a.category)));
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::PERMISSION_MANAGER) {
        const auto apps = core_.db_.listJ2meApps();
        out.headerTitle = sc_.permHeaderTitle.empty() ? "Applications" : sc_.permHeaderTitle;
        out.softLeft = "History";
        out.softCenter = apps.empty() ? "" : "Open";
        out.softRight = "Back";
        if (apps.empty()) {
            out.mode = 2;
            out.bodyText = "No applications installed.";
        } else {
            out.mode = 1;
            out.showChevrons = true;
            for (const auto& a : apps) {
                out.rowLabels.push_back(a.name);
                out.rowValues.push_back(a.vendor);
                out.rowIcons.push_back(static_cast<int32_t>(a.category == "Games" ? NokiaRowIcon::APP_GAME : NokiaRowIcon::APP_JAVA));
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::APP_PERMISSION_DETAIL) {
        static constexpr const char* kPermNames[6] = {"INTERNET", "FILE_ACCESS", "CAMERA", "MICROPHONE", "LOCATION", "SMS"};
        static constexpr const char* kPermLabels[6] = {"Network access", "User data / files", "Camera", "Microphone", "Location", "Messaging"};
        const auto recs = core_.db_.listPermissionRecords();
        out.mode = 1;
        out.headerTitle = sc_.selectedPermAppName.empty() ? "Permissions" : sc_.selectedPermAppName;
        for (int i = 0; i < 6; ++i) {
            std::string dec = "PROMPT";
            for (const auto& r : recs) {
                if (r.appId == sc_.selectedPermAppId && r.permission == kPermNames[i]) {
                    dec = r.decision;
                    break;
                }
            }
            out.rowLabels.push_back(kPermLabels[i]);
            out.rowValues.push_back(dec);
        }
        return true;
    }

    if (sid == NokiaUiScreenId::PERMISSION_HISTORY) {
        const auto logs = core_.db_.listPermissionLogs();
        out.headerTitle = "Perm. logs";
        out.softLeft = logs.empty() ? "" : "Clear";
        out.softCenter = "";
        out.softRight = "Back";
        if (logs.empty()) {
            out.mode = 2;
            out.bodyText = "No permission audit logs recorded.";
        } else {
            out.mode = 1;
            for (const auto& l : logs) {
                out.rowLabels.push_back(l.appName + ": " + l.permission);
                out.rowValues.push_back(l.decision);
            }
        }
        return true;
    }

    if (sid == NokiaUiScreenId::SOFTWARE_UPDATE) {
        const std::string url = core_.db_.getSetting("update_url", sc_.updateUrl);
        out.mode = 1;
        out.headerTitle = "Device update";
        out.rowLabels = {"OS", "Build", "Status", "Endpoint"};
        out.rowValues = {OS_NAME, "1.0.0", url.empty() ? "Offline" : "Configured", url.empty() ? "<Set URL>" : url};
        return true;
    }

    if (sid == NokiaUiScreenId::MEMORY_STATUS) {
        const auto ph = core_.fsVolumeStats(NokiaStorageVolume::PHONE);
        const auto sd = core_.fsVolumeStats(NokiaStorageVolume::MEMORY_CARD);
        out.mode = 1;
        out.headerTitle = "Memory";
        out.rowLabels = {"Phone free", "Phone used", "Memory card", "System DB"};
        out.rowValues = {
            formatBytesHuman(ph.freeBytes),
            formatBytesHuman(ph.usedByFilesBytes),
            sd.mounted ? formatBytesHuman(sd.freeBytes) : "Not mounted",
            core_.db_.isOpen() ? "Active" : "Closed"
        };
        if (ph.totalBytes > 0) {
            const int32_t usedPct = static_cast<int32_t>(std::clamp<uint64_t>(100ULL - (ph.freeBytes * 100ULL) / ph.totalBytes, 0ULL, 100ULL));
            const int32_t freePct = 100 - usedPct;
            const int32_t sdUsedPct = (sd.mounted && sd.totalBytes > 0)
                ? static_cast<int32_t>(std::clamp<uint64_t>(100ULL - (sd.freeBytes * 100ULL) / sd.totalBytes, 0ULL, 100ULL))
                : 0;
            out.rowBarPercents = {freePct, usedPct, sdUsedPct, 0};
        }
        return true;
    }

    if (sid == NokiaUiScreenId::DEVICE_INFO) {
        out.mode = 1;
        out.headerTitle = "Device info";
        out.rowLabels = {"Model", "OS", "IMEI", "Screen", "GPU", "Language"};
        out.rowValues = {
            "Nokia 112FE",
            OS_NAME,
            readHalImei(),
            std::to_string(core_.physW_) + "x" + std::to_string(core_.physH_),
            core_.gpuOpenGlVersion(),
            NokiaSettingsService::languageLabel(core_.settingsService_.state().languageCode)
        };
        return true;
    }

    if (sid == NokiaUiScreenId::RESTORE_FACTORY) {
        out.mode = 1;
        out.headerTitle = "Restore fact.";
        out.rowLabels = {"Restore settings only", "Restore all (wipe data)"};
        out.rowValues = {"Safe", "Full reset"};
        return true;
    }

    return false;
}

} // namespace nokia
