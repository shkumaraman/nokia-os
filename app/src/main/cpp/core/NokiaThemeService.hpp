#ifndef NOKIA_THEME_SERVICE_HPP
#define NOKIA_THEME_SERVICE_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

/**
 * Pure C++20 Nokia S40 OS Theme & Wallpaper Service.
 * Zero dependency on Android SDK, JNI, Kotlin, or any OS-specific headers.
 * Single source of truth for all theme palettes (ARGB uint32_t), wallpaper
 * pairing, dark/light classification, and active theme/wallpaper state.
 */
struct NokiaThemePalette {
    std::string id;
    std::string displayName;
    std::string matchingWallpaperId;
    bool isDark = false;
    uint32_t statusBarBg = 0xFF082E66u;
    uint32_t headerBgTop = 0xFF1F7FE0u;
    uint32_t headerBgBottom = 0xFF0C4899u;
    uint32_t screenBg = 0xFFF6F9FEu;
    uint32_t textPrimary = 0xFF0D1D34u;
    uint32_t textSecondary = 0xFF526885u;
    uint32_t highlightTop = 0xFF2F94FFu;
    uint32_t highlightBottom = 0xFF0D5DC4u;
    uint32_t highlightText = 0xFFFFFFFFu;
    uint32_t dividerColor = 0xFFDCE6F4u;
    uint32_t softkeyBgTop = 0xFF1668C4u;
    uint32_t softkeyBgBottom = 0xFF093675u;
    uint32_t softkeyText = 0xFFFFFFFFu;
    uint32_t accent = 0xFF1472D4u;
    uint32_t standbyClockColor = 0xFFFFFFFFu;
};

class NokiaThemeService {
public:
    static constexpr const char* kDefaultThemeId = "nokia_blue";
    static constexpr const char* kDefaultWallpaperId = "nokia_blue";

    [[nodiscard]] static const std::vector<NokiaThemePalette>& presets();
    [[nodiscard]] static std::string resolveThemeId(const std::string& rawId);
    [[nodiscard]] static std::string resolveWallpaperId(const std::string& rawId);
    [[nodiscard]] static NokiaThemePalette paletteForId(const std::string& rawId);
    [[nodiscard]] static std::string matchingWallpaperForTheme(const std::string& rawThemeId);
    [[nodiscard]] static std::string recommendedStandbyFontColor(const std::string& rawThemeId);
    [[nodiscard]] static std::string normalizeStandbyFontColor(const std::string& rawColor);
    [[nodiscard]] static bool isStandbyScrimLight(const std::string& rawFontColor) noexcept;

    void setActiveTheme(const std::string& rawId);
    [[nodiscard]] std::string activeThemeId() const;
    void setActiveWallpaper(const std::string& rawId);
    [[nodiscard]] std::string activeWallpaperId() const;

private:
    std::string activeThemeId_ = kDefaultThemeId;
    std::string activeWallpaperId_ = kDefaultWallpaperId;
};

} // namespace nokia

#endif // NOKIA_THEME_SERVICE_HPP
