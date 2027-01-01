#include "NokiaThemeService.hpp"
#include <algorithm>
#include <cctype>

namespace nokia {

namespace {
std::string normalizeId(const std::string& raw) {
    std::string out;
    out.reserve(raw.size());
    for (unsigned char ch : raw) {
        if (std::isspace(ch)) continue;
        out.push_back(static_cast<char>(std::tolower(ch)));
    }
    return out;
}
} // namespace

const std::vector<NokiaThemePalette>& NokiaThemeService::presets() {
    static const std::vector<NokiaThemePalette> kPresets = {
        {
            "nokia_blue",
            "Nokia Blue",
            "nokia_blue",
            false,
            0xFF082E66u, 0xFF1F7FE0u, 0xFF0C4899u, 0xFFF6F9FEu,
            0xFF0D1D34u, 0xFF526885u, 0xFF2F94FFu, 0xFF0D5DC4u,
            0xFFFFFFFFu, 0xFFDCE6F4u, 0xFF1668C4u, 0xFF093675u,
            0xFFFFFFFFu, 0xFF1472D4u, 0xFFFFFFFFu
        },
        {
            "xpress_red",
            "Midnight Red",
            "xpress_red",
            true,
            0xFF140D11u, 0xFFD1263Bu, 0xFF7D1121u, 0xFF121218u,
            0xFFF5F6F8u, 0xFFA7ABB5u, 0xFFEA3E52u, 0xFFA4192Au,
            0xFFFFFFFFu, 0xFF272733u, 0xFF2B161Eu, 0xFF120B0Eu,
            0xFFFFDCE0u, 0xFFE63946u, 0xFFFFFFFFu
        },
        {
            "emerald_silk",
            "Emerald Silk",
            "emerald_silk",
            false,
            0xFF073B33u, 0xFF189980u, 0xFF0B6052u, 0xFFF2FAF8u,
            0xFF0A2A24u, 0xFF426B62u, 0xFF21B097u, 0xFF0C7866u,
            0xFFFFFFFFu, 0xFFCDE5DFu, 0xFF127A67u, 0xFF084239u,
            0xFFFFFFFFu, 0xFF118872u, 0xFFFFFFFFu
        },
        {
            "graphite_silver",
            "Graphite Silver",
            "graphite_silver",
            false,
            0xFF181D24u, 0xFF4D5868u, 0xFF252D37u, 0xFFF2F4F7u,
            0xFF151C24u, 0xFF56606Du, 0xFF6B7889u, 0xFF3A4452u,
            0xFFFFFFFFu, 0xFFD3DAE3u, 0xFF39424Fu, 0xFF1A2028u,
            0xFFFFFFFFu, 0xFF4B5665u, 0xFFFFFFFFu
        },
        {
            "warm_amber",
            "Sunset Amber",
            "warm_amber",
            false,
            0xFF522D08u, 0xFFE68409u, 0xFF9C4E05u, 0xFFFFFBF4u,
            0xFF2B1805u, 0xFF75522Fu, 0xFFF59E0Bu, 0xFFB85609u,
            0xFFFFFFFFu, 0xFFEDE0CCu, 0xFFBD6708u, 0xFF693704u,
            0xFFFFFFFFu, 0xFFD97706u, 0xFFFFFFFFu
        }
    };
    return kPresets;
}

std::string NokiaThemeService::resolveThemeId(const std::string& rawId) {
    const std::string norm = normalizeId(rawId);
    // Backward-compatible alias for Midnight Red
    if (norm == "midnight_red" || norm == "midnight_slate") {
        return "xpress_red";
    }
    if (norm == "sunset_amber") {
        return "warm_amber";
    }
    for (const auto& p : presets()) {
        if (p.id == norm) return p.id;
    }
    return kDefaultThemeId;
}

std::string NokiaThemeService::resolveWallpaperId(const std::string& rawId) {
    // Preserve custom image file paths (from host file picker or Gallery "Set as wallpaper")
    size_t start = 0;
    while (start < rawId.size() && std::isspace(static_cast<unsigned char>(rawId[start]))) ++start;
    size_t end = rawId.size();
    while (end > start && std::isspace(static_cast<unsigned char>(rawId[end - 1]))) --end;
    const std::string trimmed = rawId.substr(start, end - start);
    if (trimmed.find('/') != std::string::npos || trimmed.find('\\') != std::string::npos) {
        return trimmed;
    }

    const std::string norm = normalizeId(trimmed);
    if (norm == "sunset_amber") return "warm_amber";
    if (norm == "midnight_red" || norm == "midnight_slate") return "xpress_red";
    if (norm == "cozy_doll" || norm == "green_valley" || norm == "sakura_art" || norm == "ocean_aurora") {
        return norm;
    }
    for (const auto& p : presets()) {
        if (p.matchingWallpaperId == norm) return p.matchingWallpaperId;
    }
    return kDefaultWallpaperId;
}

NokiaThemePalette NokiaThemeService::paletteForId(const std::string& rawId) {
    const std::string resolved = resolveThemeId(rawId);
    for (const auto& p : presets()) {
        if (p.id == resolved) return p;
    }
    return presets().front();
}

std::string NokiaThemeService::matchingWallpaperForTheme(const std::string& rawThemeId) {
    return paletteForId(rawThemeId).matchingWallpaperId;
}

std::string NokiaThemeService::recommendedStandbyFontColor(const std::string& rawThemeId) {
    const std::string resolved = resolveThemeId(rawThemeId);
    if (resolved == "graphite_silver") return "white";
    return "white";
}

std::string NokiaThemeService::normalizeStandbyFontColor(const std::string& rawColor) {
    const std::string norm = normalizeId(rawColor);
    if (norm == "black") return "black";
    if (norm == "cyan") return "cyan";
    return "white";
}

bool NokiaThemeService::isStandbyScrimLight(const std::string& rawFontColor) noexcept {
    return normalizeId(rawFontColor) == "black";
}

void NokiaThemeService::setActiveTheme(const std::string& rawId) {
    activeThemeId_ = resolveThemeId(rawId);
}

std::string NokiaThemeService::activeThemeId() const {
    return activeThemeId_;
}

void NokiaThemeService::setActiveWallpaper(const std::string& rawId) {
    activeWallpaperId_ = resolveWallpaperId(rawId);
}

std::string NokiaThemeService::activeWallpaperId() const {
    return activeWallpaperId_;
}

} // namespace nokia
