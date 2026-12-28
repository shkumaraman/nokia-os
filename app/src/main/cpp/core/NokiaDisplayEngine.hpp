#ifndef NOKIA_DISPLAY_ENGINE_HPP
#define NOKIA_DISPLAY_ENGINE_HPP

#include <cstdint>

namespace nokia {

enum class ScaleMode : int32_t {
    ADAPTIVE = 0,   // Density-independent viewport adapting to screen dimensions & DPI
    ASPECT_FIT = 1, // Legacy fixed-resolution centered with letterbox/pillarbox
    INTEGER = 2,    // Pixel-perfect integer multiplier scaling
    STRETCH = 3     // Fill physical display panel
};

struct DisplayMetrics {
    int32_t physicalW = 512;
    int32_t physicalH = 640;
    int32_t densityDpi = 240;
    int32_t logicalW = 128;
    int32_t logicalH = 160;
    int32_t vpX = 0;
    int32_t vpY = 0;
    int32_t vpW = 512;
    int32_t vpH = 640;
    int32_t scalePercent = 400;
    ScaleMode mode = ScaleMode::ADAPTIVE;
};

/**
 * OS-level Adaptive Display & Compositor Policy (Pure C++20).
 * Separated cleanly from the C HAL, which only handles raw framebuffer & panel info.
 */
class NokiaDisplayEngine {
public:
    [[nodiscard]] static DisplayMetrics computeViewport(
        int32_t physW,
        int32_t physH,
        int32_t densityDpi,
        int32_t targetLogicalW,
        int32_t targetLogicalH,
        ScaleMode mode
    );
};

} // namespace nokia

#endif // NOKIA_DISPLAY_ENGINE_HPP
