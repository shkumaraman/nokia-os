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

} // namespace nokia

#endif // NOKIA_FB_ICONS_HPP
