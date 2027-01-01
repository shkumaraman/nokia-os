#ifndef NOKIA_FB_ICONS_HPP
#define NOKIA_FB_ICONS_HPP

#include <cstdint>

namespace nokia {

/**
 * Pure C++20 anti-aliased multi-color glossy Nokia Series 40 icon pack.
 * Draws all 16 Main Menu squircle icons (and focused pop-up glow) directly into
 * a caller-owned little-endian RGBA_8888 pixel buffer with zero Android deps.
 */
void drawNokiaMenuIconGlossy(
    uint32_t* pixels,
    int32_t stridePx,
    int32_t bufW,
    int32_t bufH,
    float cx,
    float cy,
    float size,
    int32_t index,
    bool focused,
    uint32_t focusAccentArgb
) noexcept;

/**
 * Pure C++20 row icon identifiers for File Manager, Gallery, Installer,
 * and installed Applications & Games lists. Keep values synced with Kotlin NokiaRowIconIds.
 */
enum class NokiaRowIcon : int32_t {
    NONE = 0,
    DRIVE_PHONE = 1,
    DRIVE_SD = 2,
    FOLDER = 3,
    FOLDER_IMAGES = 4,
    FOLDER_VIDEOS = 5,
    FOLDER_MUSIC = 6,
    FOLDER_RECORDINGS = 7,
    FOLDER_APPS = 8,
    FOLDER_OTHERS = 9,
    FILE_IMAGE = 10,
    FILE_AUDIO = 11,
    FILE_VIDEO = 12,
    FILE_DOC = 13,
    FILE_JAVA_CUP = 14,
    FILE_ARCHIVE = 15,
    FILE_OTHER = 16,
    APP_JAVA = 17,
    APP_GAME = 18,
    SET_PROFILES = 19,
    SET_TONES = 20,
    SET_DISPLAY = 21,
    SET_DATETIME = 22,
    SET_SHORTCUTS = 23,
    SET_CONNECTIVITY = 24,
    SET_LOCATION = 25,
    SET_CALL = 26,
    SET_DUAL_SIM = 27,
    SET_PHONE = 28,
    SET_ENHANCEMENTS = 29,
    SET_CONFIG = 30,
    SET_SECURITY = 31,
    SET_ACCESSIBILITY = 32,
    SET_EMERGENCY = 33,
    SET_PERMISSIONS = 34,
    SET_MEMORY = 35,
    SET_DEVICE_INFO = 36,
    SET_RESTORE = 37
};

/**
 * Pure C++20 anti-aliased multi-color glossy Nokia Series 40 row icon renderer.
 * Draws storage drives, golden S40 folders, file-type badges, classic steaming
 * Java coffee cup (blue cup + saucer + red steam), and game controller badges
 * directly into a caller-owned RGBA_8888 pixel buffer with zero Android deps.
 */
void drawNokiaRowIcon(
    uint32_t* pixels,
    int32_t stridePx,
    int32_t bufW,
    int32_t bufH,
    float cx,
    float cy,
    float size,
    NokiaRowIcon icon,
    bool focused
) noexcept;

enum class NokiaHeroArt : int32_t {
    NONE = 0,
    RADIO = 1,
    MUSIC = 2,
    MICROPHONE = 3,
    STOPWATCH = 4,
    TIMER = 5,
    ALARM = 6
};

void drawNokiaHeroArt(
    uint32_t* pixels,
    int32_t stridePx,
    int32_t bufW,
    int32_t bufH,
    float cx,
    float cy,
    float size,
    NokiaHeroArt kind,
    bool active,
    bool darkSurface,
    uint32_t accentArgb
) noexcept;

} // namespace nokia

#endif // NOKIA_FB_ICONS_HPP
