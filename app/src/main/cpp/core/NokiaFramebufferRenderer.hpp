#ifndef NOKIA_FRAMEBUFFER_RENDERER_HPP
#define NOKIA_FRAMEBUFFER_RENDERER_HPP

#include <cstdint>
#include <string>
#include <vector>

#include "NokiaUiEngine.hpp"

namespace nokia {

struct NokiaPhotoEditState;

/**
 * Pure C++20 rendering context passed into NokiaFramebufferRenderer.
 * All color values are standard 0xAARRGGBB (converted internally to little-endian RGBA_8888).
 */
struct NokiaFbRenderState {
    uint32_t accentArgb = 0xFF1472D4u;
    uint32_t headerArgb = 0xFF0C4899u;
    uint32_t screenBgArgb = 0xFFF6F9FEu;
    uint32_t textPrimaryArgb = 0xFF0D1D34u;
    uint32_t textSecondaryArgb = 0xFF526885u;

    std::string clockText = "12:00";
    std::string dateText = "01.01.2026";
    std::string operatorName = "NOKIA";
    std::string profileLabel = "General";
    int32_t signalBars = 4;
    int32_t batteryPercent = 100;
    bool charging = false;
    bool silent = false;
    bool torchOn = false;
    int32_t unreadCount = 0;
    bool isRtl = false;

    // Dynamic screen override (allows rendering live OS screens directly in C++20)
    int32_t mode = 0; // 0 = engine default, 1 = list, 2 = doc, 3 = hero/card, 4 = calculator, 5 = calendar grid, 6 = screen-off / always-on display, 7 = J2ME canvas
    std::string headerTitle;
    std::string headerBadge;
    std::string softLeft;
    std::string softCenter;
    std::string softRight;
    int32_t selectedIndex = -1; // -1 = use engine.currentSelectedIndex()
    int32_t activeRowIndex = -1;
    bool showRadioDots = false;
    bool showMainMenuIcons = false;
    bool showChevrons = false;
    bool stackedForm = false;
    std::vector<std::string> rowLabels;
    std::vector<std::string> rowValues;
    std::vector<std::string> rowSubtitles;
    std::vector<int32_t> rowIcons;       // Optional NokiaRowIcon int per row (0/absent = none)
    std::vector<int32_t> rowBarPercents; // Optional usage bar per row (-1/absent = hidden, 0..100 = bar)
    std::vector<std::string> contextLabels;
    std::string bodyText;
    std::string dialogMessage;

    // Mode 3 (hero/media/call/dialer/timer/radio/recorder/overlay) & Mode 4 (calculator) & Mode 5 (calendar)
    std::string heroValue;
    std::string heroSub;
    std::string heroStatus;
    int32_t heroProgress = -1;   // -1 = hidden, 0..100 = progress bar
    int32_t heroBars = 0;        // 0 = hidden, 1..5 = level/equalizer active bar count
    bool heroDarkSurface = false; // true = OLED dark mode (e.g. screensaver / alarm / keyguard)
    int32_t calYear = 2026;
    int32_t calMonth = 0;        // 0-indexed (0 = Jan .. 11 = Dec)
    int32_t calSelectedDay = 1;
    int32_t calTodayDay = 0;     // 0 = none
    uint32_t calEventMask = 0u;  // bit (day-1) set when day has event

    // Mode 7 (J2ME MIDlet live canvas)
    const uint32_t* j2mePixels = nullptr; // Source RGBA_8888 pixel buffer
    int32_t j2meStridePx = 0;
    int32_t j2meWidth = 0;
    int32_t j2meHeight = 0;
    int32_t j2meScaleMode = 0;            // 0=ADAPTIVE, 1=ASPECT_FIT, 2=INTEGER, 3=STRETCH
    int32_t j2meTargetW = 128;
    int32_t j2meTargetH = 160;
    int32_t j2meTick = 0;
    int32_t displayDpi = 240;

    // Standby wallpaper RGBA_8888 pixel buffer (optional)
    const uint32_t* wallpaperPixels = nullptr;
    int32_t wallpaperStridePx = 0;
    int32_t wallpaperWidth = 0;
    int32_t wallpaperHeight = 0;

    // Mode 3 with heroStatus == "IMAGE_EDITOR" (Pure C++ OS Photo Editor)
    const uint32_t* editorPixels = nullptr;
    int32_t editorStridePx = 0;
    int32_t editorWidth = 0;
    int32_t editorHeight = 0;
    const NokiaPhotoEditState* editorState = nullptr;

    // Mode 8 (Full-Screen Edge-to-Edge Active-Theme Symbol Picker)
    int32_t symbolTab = 0;         // 0=Emoji, 1=Symbol
    bool symbolInTabBar = false;
    int32_t symbolSelectedIdx = 0;
    std::vector<std::string> symbolItems;

    // Mode 9 (Boot / Power-off / Recovery / Crash Recovery)
    int32_t bootState = 0;         // 1=BOOTING, 4=RECOVERY, 5=CRASH_RECOVERY
    int32_t bootProgress = 0;      // 0..100

    // Mode 10 (Pure C++ Multi-Tap Text Input Editor)
    std::string inputBadge = "Abc";
    std::string inputText;
    std::string inputHint;
    int32_t inputCaretGrapheme = 0;
    bool inputHasSelection = false;
    bool inputMultiline = false;
    std::vector<std::string> t9Candidates;
    int32_t t9SelectedIndex = 0;

    // Transient floating toast pill (rendered above the softkey bar, never in header bar)
    std::string toastMessage;
};

/**
 * Standalone, zero-Android-dependency C++20 32-bit pixel framebuffer UI renderer.
 * Renders the canonical Nokia Series 40 screen directly from NokiaUiEngine state
 * into a caller-owned RGBA_8888 pixel buffer (AndroidBitmap_lockPixels or Linux fbdev).
 */
class NokiaFramebufferRenderer {
public:
    static bool render(
        uint32_t* pixels,
        int32_t stridePx,
        int32_t width,
        int32_t height,
        const NokiaUiEngine& engine,
        const NokiaFbRenderState& state
    ) noexcept;

    static void renderPhotoOverlayText(
        uint32_t* pixels,
        int32_t stridePx,
        int32_t bufW,
        int32_t bufH,
        int32_t photoX,
        int32_t photoY,
        int32_t photoW,
        int32_t photoH,
        const NokiaPhotoEditState& editorState,
        bool isRtl
    ) noexcept;

    [[nodiscard]] static constexpr uint32_t argbToRgba(uint32_t argb) noexcept {
        const uint32_t a = (argb >> 24) & 0xFFu;
        const uint32_t r = (argb >> 16) & 0xFFu;
        const uint32_t g = (argb >> 8) & 0xFFu;
        const uint32_t b = argb & 0xFFu;
        return r | (g << 8) | (b << 16) | (a << 24);
    }

private:
    NokiaFramebufferRenderer() = delete;
};

} // namespace nokia

#endif // NOKIA_FRAMEBUFFER_RENDERER_HPP
