#ifndef NOKIA_SETTINGS_SERVICE_HPP
#define NOKIA_SETTINGS_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class SimActionKind : int32_t {
    CALL = 0,
    SMS = 1,
    DATA = 2
};

enum class SimSlotResolution : int32_t {
    NONE = 0,
    SIM_1 = 1,
    SIM_2 = 2,
    ASK = 3
};

struct NokiaLanguageOption {
    const char* code;
    const char* label;
    bool isRtl;
};

struct NokiaSettingsState {
    std::string languageCode = "en";
    bool time24h = false;
    std::string dateFormat = "dd.MM.yyyy";
    bool autoTimeUpdate = true;
    std::string timeZone = "GMT+05:30";

    // Dual SIM policy
    std::string dualSimMode = "Dual SIM";     // "Dual SIM", "SIM 1 only", "SIM 2 only"
    std::string sim1Name = "SIM 1";
    std::string sim2Name = "SIM 2";
    std::string defaultCallSim = "Ask always"; // "Ask always", "SIM 1", "SIM 2"
    std::string defaultSmsSim = "Ask always";  // "Ask always", "SIM 1", "SIM 2"
    std::string defaultDataSim = "SIM 1";      // "SIM 1", "SIM 2"

    // APN & Configuration profile
    std::string configDefaultName = "Nokia Personal";
    std::string configApn = "internet";
    std::string configProxy = "";
    int32_t configProxyPort = 0;
    std::string configApnUser = "";
    std::string configApnAuth = "None"; // "None", "PAP", "CHAP"
    std::string configPreferredBrowser = "Nokia WPE WebKit";
    bool configTlsRequired = true;
    bool configActive = true;
};

/**
 * Pure C++20 Nokia S40 OS Settings Service.
 * Owns language normalization, 12h/24h date-time formatting rules,
 * APN / configuration validation, and Dual SIM call/SMS/data slot resolution
 * with zero Android/JNI dependencies.
 */
class NokiaSettingsService {
public:
    NokiaSettingsService() = default;

    void syncState(const NokiaSettingsState& state);
    [[nodiscard]] NokiaSettingsState state() const;

    // Language helpers ("en", "es", "fr", "de" + 22 Indian Eighth Schedule languages)
    [[nodiscard]] static std::string normalizeLanguageCode(const std::string& rawCode);
    [[nodiscard]] static std::string languageLabel(const std::string& rawCode);
    [[nodiscard]] static bool isRtlLanguage(const std::string& rawCode);
    [[nodiscard]] static int32_t indianLanguageCount() noexcept { return 22; }
    [[nodiscard]] static const std::vector<NokiaLanguageOption>& supportedLanguages();

    // Date & Time helpers (12h/24h like Android/Nokia)
    [[nodiscard]] static std::string normalizeDateFormat(const std::string& rawFormat);
    [[nodiscard]] static std::string formatTimeHm(int32_t hour24, int32_t minute, bool time24h);

    // APN & Configuration validation
    [[nodiscard]] static bool isValidApn(const std::string& rawApn) noexcept;
    [[nodiscard]] static bool isValidProxyPort(int32_t port) noexcept;
    [[nodiscard]] static std::string normalizeApnAuth(const std::string& rawAuth);

    // Dual SIM normalization & resolution
    [[nodiscard]] static std::string normalizeDualSimMode(const std::string& rawMode);
    [[nodiscard]] static std::string normalizeDefaultSimPref(const std::string& rawPref, bool allowAsk);
    [[nodiscard]] static SimSlotResolution resolveSimSlot(
        SimActionKind kind,
        const std::string& dualSimMode,
        const std::string& defaultPref,
        bool sim1Ready,
        bool sim2Ready
    );

    [[nodiscard]] std::string statusSummary() const;

private:
    NokiaSettingsState state_{};
};

} // namespace nokia

#endif // NOKIA_SETTINGS_SERVICE_HPP
