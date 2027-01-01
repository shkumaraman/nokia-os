#include "NokiaSettingsService.hpp"

#include <algorithm>
#include <cctype>
#include <cstdio>
#include <sstream>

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

std::string truncateUtf8(std::string s, size_t maxBytes) {
    if (s.size() <= maxBytes) return s;
    size_t cut = maxBytes;
    while (cut > 0 && (static_cast<unsigned char>(s[cut]) & 0xC0u) == 0x80u) {
        --cut;
    }
    s.resize(cut);
    return s;
}

std::string sanitizeSimLabel(const std::string& raw, const char* fallback) {
    const std::string trimmed = trimCopy(raw);
    if (trimmed.empty()) return fallback;
    return truncateUtf8(trimmed, 20);
}

} // namespace

void NokiaSettingsService::syncState(const NokiaSettingsState& state) {
    state_.languageCode = normalizeLanguageCode(state.languageCode);
    state_.time24h = state.time24h;
    state_.dateFormat = normalizeDateFormat(state.dateFormat);
    state_.autoTimeUpdate = state.autoTimeUpdate;
    state_.timeZone = trimCopy(state.timeZone).empty() ? "GMT+05:30" : truncateUtf8(trimCopy(state.timeZone), 24);

    state_.dualSimMode = normalizeDualSimMode(state.dualSimMode);
    state_.sim1Name = sanitizeSimLabel(state.sim1Name, "SIM 1");
    state_.sim2Name = sanitizeSimLabel(state.sim2Name, "SIM 2");
    state_.defaultCallSim = normalizeDefaultSimPref(state.defaultCallSim, true);
    state_.defaultSmsSim = normalizeDefaultSimPref(state.defaultSmsSim, true);
    state_.defaultDataSim = normalizeDefaultSimPref(state.defaultDataSim, false);

    state_.configDefaultName = trimCopy(state.configDefaultName).empty()
        ? "Nokia Personal"
        : truncateUtf8(trimCopy(state.configDefaultName), 32);
    const std::string cleanApn = trimCopy(state.configApn);
    state_.configApn = isValidApn(cleanApn) ? cleanApn : "internet";
    state_.configProxy = truncateUtf8(trimCopy(state.configProxy), 64);
    state_.configProxyPort = isValidProxyPort(state.configProxyPort) ? state.configProxyPort : 0;
    state_.configApnUser = truncateUtf8(trimCopy(state.configApnUser), 64);
    state_.configApnAuth = normalizeApnAuth(state.configApnAuth);
    state_.configPreferredBrowser = trimCopy(state.configPreferredBrowser).empty()
        ? "Nokia WPE WebKit"
        : truncateUtf8(trimCopy(state.configPreferredBrowser), 32);
    state_.configTlsRequired = state.configTlsRequired;
    state_.configActive = state.configActive;
}

NokiaSettingsState NokiaSettingsService::state() const {
    return state_;
}

namespace {

struct LangEntry {
    const char* code;
    const char* label;
    bool isRtl;
};

constexpr LangEntry kSupportedLanguages[] = {
    {"en", "English", false},
    {"es", "Español", false},
    {"fr", "Français", false},
    {"de", "Deutsch", false},
    // 22 Eighth Schedule official languages of India
    {"as", "অসমীয়া", false},
    {"bn", "বাংলা", false},
    {"brx", "बर'", false},
    {"doi", "डोगरी", false},
    {"gu", "ગુજરાતી", false},
    {"hi", "हिन्दी", false},
    {"kn", "ಕನ್ನಡ", false},
    {"ks", "कॉशुर / كأشُر", true},
    {"kok", "कोंकणी", false},
    {"mai", "मैथिली", false},
    {"ml", "മലയാളം", false},
    {"mni", "মৈতৈলোন্", false},
    {"mr", "मराठी", false},
    {"ne", "नेपाली", false},
    {"or", "ଓଡ଼ିଆ", false},
    {"pa", "ਪੰਜਾਬੀ", false},
    {"sa", "संस्कृतम्", false},
    {"sat", "ᱥᱟᱱᱛᱟᱲᱤ", false},
    {"sd", "सिन्धी / سنڌي", true},
    {"ta", "தமிழ்", false},
    {"te", "తెలుగు", false},
    {"ur", "اردو", true},
};

} // namespace

const std::vector<NokiaLanguageOption>& NokiaSettingsService::supportedLanguages() {
    static const std::vector<NokiaLanguageOption> kList = [] {
        std::vector<NokiaLanguageOption> out;
        out.reserve(sizeof(kSupportedLanguages) / sizeof(kSupportedLanguages[0]));
        for (const auto& entry : kSupportedLanguages) {
            out.push_back(NokiaLanguageOption{entry.code, entry.label, entry.isRtl});
        }
        return out;
    }();
    return kList;
}

std::string NokiaSettingsService::normalizeLanguageCode(const std::string& rawCode) {
    const std::string low = toLowerCopy(trimCopy(rawCode));
    for (const auto& entry : kSupportedLanguages) {
        if (low == entry.code) {
            return entry.code;
        }
    }
    return "en";
}

std::string NokiaSettingsService::languageLabel(const std::string& rawCode) {
    const std::string code = normalizeLanguageCode(rawCode);
    for (const auto& entry : kSupportedLanguages) {
        if (code == entry.code) {
            return entry.label;
        }
    }
    return "English";
}

bool NokiaSettingsService::isRtlLanguage(const std::string& rawCode) {
    const std::string code = normalizeLanguageCode(rawCode);
    for (const auto& entry : kSupportedLanguages) {
        if (code == entry.code) {
            return entry.isRtl;
        }
    }
    return false;
}

std::string NokiaSettingsService::normalizeDateFormat(const std::string& rawFormat) {
    const std::string trimmed = trimCopy(rawFormat);
    if (trimmed == "MM/dd/yyyy" || trimmed == "yyyy-MM-dd") {
        return trimmed;
    }
    return "dd.MM.yyyy";
}

std::string NokiaSettingsService::formatTimeHm(int32_t hour24, int32_t minute, bool time24h) {
    const int32_t safeHour = ((hour24 % 24) + 24) % 24;
    const int32_t safeMin = ((minute % 60) + 60) % 60;
    char buf[16]{};
    if (time24h) {
        std::snprintf(buf, sizeof(buf), "%02d:%02d", safeHour, safeMin);
    } else {
        const bool isPm = safeHour >= 12;
        int32_t h12 = safeHour % 12;
        if (h12 == 0) h12 = 12;
        std::snprintf(buf, sizeof(buf), "%d:%02d %s", h12, safeMin, isPm ? "PM" : "AM");
    }
    return std::string(buf);
}

bool NokiaSettingsService::isValidApn(const std::string& rawApn) noexcept {
    if (rawApn.empty() || rawApn.size() > 63) return false;
    bool hasAlnum = false;
    unsigned char prev = 0;
    for (size_t i = 0; i < rawApn.size(); ++i) {
        const unsigned char c = static_cast<unsigned char>(rawApn[i]);
        const bool isAlnum = std::isalnum(c) != 0;
        const bool isDot = c == '.';
        const bool isHyphen = c == '-' || c == '_';
        if (!isAlnum && !isDot && !isHyphen) return false;
        if (isAlnum) hasAlnum = true;
        if ((i == 0 || i + 1 == rawApn.size()) && (isDot || isHyphen)) return false;
        if (isDot && prev == '.') return false;
        prev = c;
    }
    return hasAlnum;
}

bool NokiaSettingsService::isValidProxyPort(int32_t port) noexcept {
    return port >= 0 && port <= 65535;
}

std::string NokiaSettingsService::normalizeApnAuth(const std::string& rawAuth) {
    const std::string low = toLowerCopy(trimCopy(rawAuth));
    if (low == "pap") return "PAP";
    if (low == "chap") return "CHAP";
    return "None";
}

std::string NokiaSettingsService::normalizeDualSimMode(const std::string& rawMode) {
    const std::string low = toLowerCopy(trimCopy(rawMode));
    if (low == "sim 1 only" || low == "sim1") return "SIM 1 only";
    if (low == "sim 2 only" || low == "sim2") return "SIM 2 only";
    return "Dual SIM";
}

std::string NokiaSettingsService::normalizeDefaultSimPref(const std::string& rawPref, bool allowAsk) {
    const std::string low = toLowerCopy(trimCopy(rawPref));
    if (low == "sim 1" || low == "sim1") return "SIM 1";
    if (low == "sim 2" || low == "sim2") return "SIM 2";
    return allowAsk ? "Ask always" : "SIM 1";
}

SimSlotResolution NokiaSettingsService::resolveSimSlot(
    SimActionKind kind,
    const std::string& dualSimMode,
    const std::string& defaultPref,
    bool sim1Ready,
    bool sim2Ready
) {
    const std::string mode = normalizeDualSimMode(dualSimMode);
    const bool allowSim1 = sim1Ready && (mode != "SIM 2 only");
    const bool allowSim2 = sim2Ready && (mode != "SIM 1 only");

    if (!allowSim1 && !allowSim2) {
        return SimSlotResolution::NONE;
    }
    if (allowSim1 && !allowSim2) {
        return SimSlotResolution::SIM_1;
    }
    if (!allowSim1 && allowSim2) {
        return SimSlotResolution::SIM_2;
    }

    // Both SIM 1 and SIM 2 are active and allowed in Dual SIM mode
    const bool allowAsk = (kind != SimActionKind::DATA);
    const std::string pref = normalizeDefaultSimPref(defaultPref, allowAsk);
    if (pref == "SIM 1") return SimSlotResolution::SIM_1;
    if (pref == "SIM 2") return SimSlotResolution::SIM_2;
    return allowAsk ? SimSlotResolution::ASK : SimSlotResolution::SIM_1;
}

std::string NokiaSettingsService::statusSummary() const {
    std::ostringstream os;
    os << state_.languageCode
       << "/" << (state_.time24h ? "24h" : "12h")
       << "/" << (state_.dualSimMode == "Dual SIM" ? "DS" : (state_.dualSimMode == "SIM 1 only" ? "S1" : "S2"))
       << "/apn:" << state_.configApn;
    return os.str();
}

} // namespace nokia
