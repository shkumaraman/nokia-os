#include "NokiaWallpaperArt.hpp"

#include <algorithm>
#include <cmath>

#include "NokiaThemeService.hpp"

namespace nokia {

namespace {

constexpr int32_t argbCh(uint32_t c, int shift) noexcept {
    return static_cast<int32_t>((c >> shift) & 0xFFu);
}

constexpr uint32_t packRgba(int32_t r, int32_t g, int32_t b) noexcept {
    return static_cast<uint32_t>(std::clamp(r, 0, 255)) |
           (static_cast<uint32_t>(std::clamp(g, 0, 255)) << 8) |
           (static_cast<uint32_t>(std::clamp(b, 0, 255)) << 16) |
           0xFF000000u;
}

uint32_t lerpArgb(uint32_t a, uint32_t b, float t) noexcept {
    const float u = std::clamp(t, 0.0f, 1.0f);
    return (static_cast<uint32_t>(argbCh(a, 16) + (argbCh(b, 16) - argbCh(a, 16)) * u) << 16) |
           (static_cast<uint32_t>(argbCh(a, 8) + (argbCh(b, 8) - argbCh(a, 8)) * u) << 8) |
           static_cast<uint32_t>(argbCh(a, 0) + (argbCh(b, 0) - argbCh(a, 0)) * u) |
           0xFF000000u;
}

struct WallpaperStops {
    uint32_t topCol = 0xFF0A3A7Eu;
    uint32_t botCol = 0xFF061E46u;
    uint32_t waveA = 0xFF3FA0FFu;
    uint32_t waveB = 0xFF1472D4u;
    float phaseShift = 0.0f;
};

WallpaperStops stopsForPreset(const std::string& activeId) {
    if (activeId == "xpress_red") {
        return {0xFF380912u, 0xFF12060Au, 0xFFFF4D62u, 0xFFA4192Au, 0.9f};
    }
    if (activeId == "emerald_silk") {
        return {0xFF0A4E42u, 0xFF05241Eu, 0xFF2FE0BAu, 0xFF0F826Du, 1.7f};
    }
    if (activeId == "graphite_silver") {
        return {0xFF2C3440u, 0xFF12171Eu, 0xFFA8B4C6u, 0xFF546072u, 2.4f};
    }
    if (activeId == "warm_amber") {
        return {0xFF8C4408u, 0xFF3D1D04u, 0xFFFFB533u, 0xFFD96F06u, 3.1f};
    }
    if (activeId == "cozy_doll") {
        return {0xFF7D3A62u, 0xFF32162Bu, 0xFFFFA0CEu, 0xFFC75290u, 0.5f};
    }
    if (activeId == "green_valley") {
        return {0xFF1C5E3Au, 0xFF0B2A1Bu, 0xFF7EE07Au, 0xFF2B9154u, 1.3f};
    }
    if (activeId == "sakura_art") {
        return {0xFF8C4D69u, 0xFF3D1F30u, 0xFFFFCFE0u, 0xFFE378A2u, 2.1f};
    }
    if (activeId == "ocean_aurora") {
        return {0xFF09425Eu, 0xFF041C2Eu, 0xFF4CF0DFu, 0xFF1682B5u, 2.9f};
    }
    const auto pal = NokiaThemeService::paletteForId(activeId);
    return {pal.headerBgTop, pal.statusBarBg, pal.highlightTop, pal.accent, 0.0f};
}

} // namespace

void generatePresetWallpaperRgba(
    const std::string& wallpaperId,
    int32_t maxWidth,
    int32_t maxHeight,
    std::vector<uint32_t>& outPixels,
    int32_t& outWidth,
    int32_t& outHeight
) {
    const int32_t genW = std::clamp(maxWidth, 64, 240);
    const int32_t genH = std::clamp(maxHeight, 64, 320);
    const WallpaperStops s = stopsForPreset(wallpaperId);

    outPixels.assign(static_cast<size_t>(genW) * static_cast<size_t>(genH), 0xFF000000u);
    const float fw = static_cast<float>(genW);
    const float fh = static_cast<float>(std::max(1, genH));

    for (int32_t py = 0; py < genH; ++py) {
        const float v = static_cast<float>(py) / fh;
        const uint32_t base = lerpArgb(s.topCol, s.botCol, v);
        const int32_t br = argbCh(base, 16);
        const int32_t bg = argbCh(base, 8);
        const int32_t bb = argbCh(base, 0);

        const float c1x = fw * (0.28f + 0.56f * std::sin(v * 2.25f + 0.15f + s.phaseShift));
        const float w1 = fw * (0.24f + 0.14f * (1.0f - std::fabs(v - 0.45f)));
        const float c2x = fw * (0.88f - 0.70f * v + 0.14f * std::sin(v * 3.2f + s.phaseShift * 0.7f));
        const float w2 = fw * (0.19f + 0.08f * v);
        const float c3x = fw * (0.14f + 0.74f * std::sin(v * 1.65f + 0.8f + s.phaseShift * 0.5f));
        const float w3 = fw * 0.08f;

        uint32_t* row = outPixels.data() + static_cast<size_t>(py) * static_cast<size_t>(genW);
        for (int32_t px = 0; px < genW; ++px) {
            int32_t r = br;
            int32_t g = bg;
            int32_t b = bb;
            const float fpx = static_cast<float>(px);

            const float d1 = std::fabs(fpx - c1x) / std::max(1.0f, w1);
            if (d1 < 1.0f) {
                const float a1 = (1.0f - d1) * (1.0f - d1) * 0.42f;
                r = static_cast<int32_t>(r + (argbCh(s.waveA, 16) - r) * a1);
                g = static_cast<int32_t>(g + (argbCh(s.waveA, 8) - g) * a1);
                b = static_cast<int32_t>(b + (argbCh(s.waveA, 0) - b) * a1);
            }
            const float d2 = std::fabs(fpx - c2x) / std::max(1.0f, w2);
            if (d2 < 1.0f) {
                const float a2 = (1.0f - d2) * (1.0f - d2) * 0.36f;
                r = static_cast<int32_t>(r + (argbCh(s.waveB, 16) - r) * a2);
                g = static_cast<int32_t>(g + (argbCh(s.waveB, 8) - g) * a2);
                b = static_cast<int32_t>(b + (argbCh(s.waveB, 0) - b) * a2);
            }
            const float d3 = std::fabs(fpx - c3x) / std::max(1.0f, w3);
            if (d3 < 1.0f) {
                const float t3 = 1.0f - d3;
                const float a3 = t3 * t3 * t3 * 0.28f;
                r = static_cast<int32_t>(r + (255 - r) * a3);
                g = static_cast<int32_t>(g + (255 - g) * a3);
                b = static_cast<int32_t>(b + (255 - b) * a3);
            }
            row[px] = packRgba(r, g, b);
        }
    }

    outWidth = genW;
    outHeight = genH;
}

} // namespace nokia
