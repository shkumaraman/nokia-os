#ifndef NOKIA_WALLPAPER_ART_HPP
#define NOKIA_WALLPAPER_ART_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

/**
 * Pure C++20 procedural silk-wave wallpaper generator for built-in Nokia S40 presets.
 * Outputs tightly packed little-endian RGBA_8888 pixels matching NokiaImageCodec
 * and NokiaFramebufferRenderer so Standby and Main Menu render distinct artwork
 * for every built-in wallpaper without requiring bundled raster files.
 */
void generatePresetWallpaperRgba(
    const std::string& wallpaperId,
    int32_t maxWidth,
    int32_t maxHeight,
    std::vector<uint32_t>& outPixels,
    int32_t& outWidth,
    int32_t& outHeight
);

} // namespace nokia

#endif // NOKIA_WALLPAPER_ART_HPP
