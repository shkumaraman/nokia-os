#include "NokiaFramebufferRenderer.hpp"
#include "NokiaDisplayEngine.hpp"
#include "NokiaFbIcons.hpp"
#include "NokiaFbOverlays.hpp"
#include "NokiaFontEngine.hpp"
#include "NokiaPhotoEditorService.hpp"
#include "NokiaStrings.hpp"

#include <algorithm>
#include <array>
#include <cctype>
#include <cmath>
#include <cstddef>
#include <cstdlib>
#include <string_view>

namespace nokia {

namespace {

// ==================== Color Helpers (0xAARRGGBB -> RGBA_8888) ====================

constexpr uint8_t chA(uint32_t argb) noexcept { return static_cast<uint8_t>((argb >> 24) & 0xFFu); }
constexpr uint8_t chR(uint32_t argb) noexcept { return static_cast<uint8_t>((argb >> 16) & 0xFFu); }
constexpr uint8_t chG(uint32_t argb) noexcept { return static_cast<uint8_t>((argb >> 8) & 0xFFu); }
constexpr uint8_t chB(uint32_t argb) noexcept { return static_cast<uint8_t>(argb & 0xFFu); }

constexpr uint32_t makeArgb(uint8_t a, uint8_t r, uint8_t g, uint8_t b) noexcept {
    return (static_cast<uint32_t>(a) << 24) |
           (static_cast<uint32_t>(r) << 16) |
           (static_cast<uint32_t>(g) << 8) |
           static_cast<uint32_t>(b);
}

constexpr uint32_t lerpArgb(uint32_t c0, uint32_t c1, int32_t num, int32_t den) noexcept {
    if (den <= 0) return c0;
    const int32_t t = std::clamp(num, 0, den);
    const int32_t inv = den - t;
    const uint8_t a = static_cast<uint8_t>((static_cast<int32_t>(chA(c0)) * inv + static_cast<int32_t>(chA(c1)) * t) / den);
    const uint8_t r = static_cast<uint8_t>((static_cast<int32_t>(chR(c0)) * inv + static_cast<int32_t>(chR(c1)) * t) / den);
    const uint8_t g = static_cast<uint8_t>((static_cast<int32_t>(chG(c0)) * inv + static_cast<int32_t>(chG(c1)) * t) / den);
    const uint8_t b = static_cast<uint8_t>((static_cast<int32_t>(chB(c0)) * inv + static_cast<int32_t>(chB(c1)) * t) / den);
    return makeArgb(a, r, g, b);
}

constexpr uint32_t adjustArgb(uint32_t argb, int32_t delta) noexcept {
    const int32_t r = std::clamp(static_cast<int32_t>(chR(argb)) + delta, 0, 255);
    const int32_t g = std::clamp(static_cast<int32_t>(chG(argb)) + delta, 0, 255);
    const int32_t b = std::clamp(static_cast<int32_t>(chB(argb)) + delta, 0, 255);
    return makeArgb(chA(argb), static_cast<uint8_t>(r), static_cast<uint8_t>(g), static_cast<uint8_t>(b));
}

constexpr bool isDarkColor(uint32_t argb) noexcept {
    const int32_t luma = (static_cast<int32_t>(chR(argb)) * 299 +
                          static_cast<int32_t>(chG(argb)) * 587 +
                          static_cast<int32_t>(chB(argb)) * 114) / 1000;
    return luma < 128;
}

constexpr uint32_t packRgbaBytes(uint8_t r, uint8_t g, uint8_t b, uint8_t a = 255u) noexcept {
    return static_cast<uint32_t>(r) |
           (static_cast<uint32_t>(g) << 8) |
           (static_cast<uint32_t>(b) << 16) |
           (static_cast<uint32_t>(a) << 24);
}

// ==================== Crisp 5x7 ASCII Bitmap Font (0x20..0x7E) ====================

constexpr std::array<std::array<uint8_t, 7>, 95> kFont5x7 = {{
    {0x00,0x00,0x00,0x00,0x00,0x00,0x00}, {0x04,0x04,0x04,0x04,0x04,0x00,0x04},
    {0x0A,0x0A,0x00,0x00,0x00,0x00,0x00}, {0x0A,0x0A,0x1F,0x0A,0x1F,0x0A,0x0A},
    {0x04,0x0F,0x14,0x0E,0x05,0x1E,0x04}, {0x18,0x19,0x02,0x04,0x08,0x13,0x03},
    {0x0C,0x12,0x14,0x08,0x15,0x12,0x0D}, {0x04,0x04,0x08,0x00,0x00,0x00,0x00},
    {0x02,0x04,0x08,0x08,0x08,0x04,0x02}, {0x08,0x04,0x02,0x02,0x02,0x04,0x08},
    {0x00,0x04,0x15,0x0E,0x15,0x04,0x00}, {0x00,0x04,0x04,0x1F,0x04,0x04,0x00},
    {0x00,0x00,0x00,0x00,0x0C,0x04,0x08}, {0x00,0x00,0x00,0x1F,0x00,0x00,0x00},
    {0x00,0x00,0x00,0x00,0x00,0x0C,0x0C}, {0x01,0x01,0x02,0x04,0x08,0x10,0x10},
    {0x0E,0x11,0x13,0x15,0x19,0x11,0x0E}, {0x04,0x0C,0x04,0x04,0x04,0x04,0x0E},
    {0x0E,0x11,0x01,0x02,0x04,0x08,0x1F}, {0x1F,0x02,0x04,0x02,0x01,0x11,0x0E},
    {0x02,0x06,0x0A,0x12,0x1F,0x02,0x02}, {0x1F,0x10,0x1E,0x01,0x01,0x11,0x0E},
    {0x06,0x08,0x10,0x1E,0x11,0x11,0x0E}, {0x1F,0x01,0x02,0x04,0x08,0x08,0x08},
    {0x0E,0x11,0x11,0x0E,0x11,0x11,0x0E}, {0x0E,0x11,0x11,0x0F,0x01,0x02,0x0C},
    {0x00,0x0C,0x0C,0x00,0x0C,0x0C,0x00}, {0x00,0x0C,0x0C,0x00,0x0C,0x04,0x08},
    {0x02,0x04,0x08,0x10,0x08,0x04,0x02}, {0x00,0x00,0x1F,0x00,0x1F,0x00,0x00},
    {0x08,0x04,0x02,0x01,0x02,0x04,0x08}, {0x0E,0x11,0x01,0x02,0x04,0x00,0x04},
    {0x0E,0x11,0x17,0x15,0x17,0x10,0x0E}, {0x0E,0x11,0x11,0x1F,0x11,0x11,0x11},
    {0x1E,0x11,0x11,0x1E,0x11,0x11,0x1E}, {0x0E,0x11,0x10,0x10,0x10,0x11,0x0E},
    {0x1C,0x12,0x11,0x11,0x11,0x12,0x1C}, {0x1F,0x10,0x10,0x1E,0x10,0x10,0x1F},
    {0x1F,0x10,0x10,0x1E,0x10,0x10,0x10}, {0x0E,0x11,0x10,0x17,0x11,0x11,0x0F},
    {0x11,0x11,0x11,0x1F,0x11,0x11,0x11}, {0x0E,0x04,0x04,0x04,0x04,0x04,0x0E},
    {0x07,0x02,0x02,0x02,0x02,0x12,0x0C}, {0x11,0x12,0x14,0x18,0x14,0x12,0x11},
    {0x10,0x10,0x10,0x10,0x10,0x10,0x1F}, {0x11,0x1B,0x15,0x15,0x11,0x11,0x11},
    {0x11,0x11,0x19,0x15,0x13,0x11,0x11}, {0x0E,0x11,0x11,0x11,0x11,0x11,0x0E},
    {0x1E,0x11,0x11,0x1E,0x10,0x10,0x10}, {0x0E,0x11,0x11,0x11,0x15,0x12,0x0D},
    {0x1E,0x11,0x11,0x1E,0x14,0x12,0x11}, {0x0E,0x11,0x10,0x0E,0x01,0x11,0x0E},
    {0x1F,0x04,0x04,0x04,0x04,0x04,0x04}, {0x11,0x11,0x11,0x11,0x11,0x11,0x0E},
    {0x11,0x11,0x11,0x11,0x11,0x0A,0x04}, {0x11,0x11,0x11,0x15,0x15,0x1B,0x11},
    {0x11,0x11,0x0A,0x04,0x0A,0x11,0x11}, {0x11,0x11,0x0A,0x04,0x04,0x04,0x04},
    {0x1F,0x01,0x02,0x04,0x08,0x10,0x1F}, {0x0E,0x08,0x08,0x08,0x08,0x08,0x0E},
    {0x10,0x10,0x08,0x04,0x02,0x01,0x01}, {0x0E,0x02,0x02,0x02,0x02,0x02,0x0E},
    {0x04,0x0A,0x11,0x00,0x00,0x00,0x00}, {0x00,0x00,0x00,0x00,0x00,0x00,0x1F},
    {0x08,0x04,0x02,0x00,0x00,0x00,0x00}, {0x00,0x00,0x0E,0x01,0x0F,0x11,0x0F},
    {0x10,0x10,0x16,0x19,0x11,0x11,0x1E}, {0x00,0x00,0x0E,0x10,0x10,0x11,0x0E},
    {0x01,0x01,0x0D,0x13,0x11,0x11,0x0F}, {0x00,0x00,0x0E,0x11,0x1F,0x10,0x0E},
    {0x06,0x09,0x08,0x1C,0x08,0x08,0x08}, {0x00,0x0F,0x11,0x11,0x0F,0x01,0x0E},
    {0x10,0x10,0x16,0x19,0x11,0x11,0x11}, {0x04,0x00,0x0C,0x04,0x04,0x04,0x0E},
    {0x02,0x00,0x06,0x02,0x02,0x12,0x0C}, {0x10,0x10,0x12,0x14,0x18,0x14,0x12},
    {0x0C,0x04,0x04,0x04,0x04,0x04,0x0E}, {0x00,0x00,0x1A,0x15,0x15,0x11,0x11},
    {0x00,0x00,0x16,0x19,0x11,0x11,0x11}, {0x00,0x00,0x0E,0x11,0x11,0x11,0x0E},
    {0x00,0x00,0x1E,0x11,0x1E,0x10,0x10}, {0x00,0x00,0x0D,0x13,0x0F,0x01,0x01},
    {0x00,0x00,0x16,0x19,0x10,0x10,0x10}, {0x00,0x00,0x0F,0x10,0x0E,0x01,0x1E},
    {0x08,0x08,0x1C,0x08,0x08,0x09,0x06}, {0x00,0x00,0x11,0x11,0x11,0x13,0x0D},
    {0x00,0x00,0x11,0x11,0x11,0x0A,0x04}, {0x00,0x00,0x11,0x11,0x15,0x15,0x0A},
    {0x00,0x00,0x11,0x0A,0x04,0x0A,0x11}, {0x00,0x00,0x11,0x11,0x0F,0x01,0x0E},
    {0x00,0x00,0x1F,0x02,0x04,0x08,0x1F}, {0x02,0x04,0x04,0x08,0x04,0x04,0x02},
    {0x04,0x04,0x04,0x04,0x04,0x04,0x04}, {0x08,0x04,0x04,0x02,0x04,0x04,0x08},
    {0x00,0x00,0x08,0x15,0x02,0x00,0x00}
}};

// ==================== 2D Anti-Aliased Canvas ====================

struct Canvas {
    uint32_t* pixels = nullptr;
    int32_t stride = 0;
    int32_t w = 0;
    int32_t h = 0;
    int32_t s = 1;       // Base geometric scale (1 for 240x320, 2 for 480x640)
    int32_t textS = 1;   // Primary legible text scale (1 for 240x320, 3 for 480x640)
    int32_t subTextS = 1;// Secondary text scale (1 for 240x320, 2 for 480x640)
    bool isRtl = false;

    void setPx(int32_t x, int32_t y, uint32_t argb) const noexcept {
        if (x < 0 || y < 0 || x >= w || y >= h) return;
        pixels[static_cast<size_t>(y) * static_cast<size_t>(stride) + static_cast<size_t>(x)] =
            NokiaFramebufferRenderer::argbToRgba(argb);
    }

    void blendPx(int32_t x, int32_t y, uint32_t argb, uint8_t alpha) const noexcept {
        if (x < 0 || y < 0 || x >= w || y >= h || alpha == 0) return;
        uint32_t& dst = pixels[static_cast<size_t>(y) * static_cast<size_t>(stride) + static_cast<size_t>(x)];
        if (alpha == 255) {
            dst = NokiaFramebufferRenderer::argbToRgba(argb);
            return;
        }
        const int32_t dr = static_cast<int32_t>(dst & 0xFFu);
        const int32_t dg = static_cast<int32_t>((dst >> 8) & 0xFFu);
        const int32_t db = static_cast<int32_t>((dst >> 16) & 0xFFu);
        const int32_t inv = 255 - static_cast<int32_t>(alpha);
        const uint8_t nr = static_cast<uint8_t>((static_cast<int32_t>(chR(argb)) * alpha + dr * inv) / 255);
        const uint8_t ng = static_cast<uint8_t>((static_cast<int32_t>(chG(argb)) * alpha + dg * inv) / 255);
        const uint8_t nb = static_cast<uint8_t>((static_cast<int32_t>(chB(argb)) * alpha + db * inv) / 255);
        dst = packRgbaBytes(nr, ng, nb, 255u);
    }

    void fillRect(int32_t x, int32_t y, int32_t rw, int32_t rh, uint32_t argb) const noexcept {
        const int32_t x0 = std::max(0, x);
        const int32_t y0 = std::max(0, y);
        const int32_t x1 = std::min(w, x + rw);
        const int32_t y1 = std::min(h, y + rh);
        if (x0 >= x1 || y0 >= y1) return;
        const uint32_t c = NokiaFramebufferRenderer::argbToRgba(argb);
        for (int32_t py = y0; py < y1; ++py) {
            uint32_t* row = pixels + static_cast<size_t>(py) * static_cast<size_t>(stride);
            std::fill(row + x0, row + x1, c);
        }
    }

    void clearTransparentRect(int32_t x, int32_t y, int32_t rw, int32_t rh) const noexcept {
        const int32_t x0 = std::max(0, x);
        const int32_t y0 = std::max(0, y);
        const int32_t x1 = std::min(w, x + rw);
        const int32_t y1 = std::min(h, y + rh);
        if (x0 >= x1 || y0 >= y1) return;
        for (int32_t py = y0; py < y1; ++py) {
            uint32_t* row = pixels + static_cast<size_t>(py) * static_cast<size_t>(stride);
            std::fill(row + x0, row + x1, 0x00000000u);
        }
    }

    void fillDimRect(int32_t x, int32_t y, int32_t rw, int32_t rh, uint32_t argb, uint8_t alpha) const noexcept {
        const int32_t x0 = std::max(0, x);
        const int32_t y0 = std::max(0, y);
        const int32_t x1 = std::min(w, x + rw);
        const int32_t y1 = std::min(h, y + rh);
        for (int32_t py = y0; py < y1; ++py) {
            for (int32_t px = x0; px < x1; ++px) {
                blendPx(px, py, argb, alpha);
            }
        }
    }

    void fillGradientV(int32_t x, int32_t y, int32_t rw, int32_t rh, uint32_t topArgb, uint32_t botArgb) const noexcept {
        if (rw <= 0 || rh <= 0) return;
        const int32_t denom = std::max(1, rh - 1);
        for (int32_t dy = 0; dy < rh; ++dy) {
            fillRect(x, y + dy, rw, 1, lerpArgb(topArgb, botArgb, dy, denom));
        }
    }

    void fillRoundGradientV(
        int32_t x, int32_t y, int32_t rw, int32_t rh,
        float radius, uint32_t topArgb, uint32_t botArgb, uint8_t opacity = 255u
    ) const noexcept {
        if (rw <= 0 || rh <= 0) return;
        const float hx = static_cast<float>(rw) * 0.5f;
        const float hy = static_cast<float>(rh) * 0.5f;
        const float cx = static_cast<float>(x) + hx;
        const float cy = static_cast<float>(y) + hy;
        const float r = std::clamp(radius, 0.0f, std::min(hx, hy));
        const int32_t x0 = std::max(0, x);
        const int32_t y0 = std::max(0, y);
        const int32_t x1 = std::min(w, x + rw);
        const int32_t y1 = std::min(h, y + rh);
        const int32_t denom = std::max(1, rh - 1);

        for (int32_t py = y0; py < y1; ++py) {
            const float dy = (static_cast<float>(py) + 0.5f) - cy;
            const uint32_t rowCol = lerpArgb(topArgb, botArgb, py - y, denom);
            for (int32_t px = x0; px < x1; ++px) {
                const float dx = (static_cast<float>(px) + 0.5f) - cx;
                const float qx = std::fabs(dx) - (hx - r);
                const float qy = std::fabs(dy) - (hy - r);
                const float ox = std::max(qx, 0.0f);
                const float oy = std::max(qy, 0.0f);
                const float dist = std::sqrt(ox * ox + oy * oy) + std::min(std::max(qx, qy), 0.0f) - r;
                const float cov = std::clamp(0.5f - dist, 0.0f, 1.0f);
                if (cov > 0.004f) {
                    const uint8_t a = static_cast<uint8_t>(std::clamp(cov * static_cast<float>(opacity), 0.0f, 255.0f));
                    blendPx(px, py, rowCol, a);
                }
            }
        }
    }

    void fillRoundRect(int32_t x, int32_t y, int32_t rw, int32_t rh, float radius, uint32_t argb, uint8_t opacity = 255u) const noexcept {
        fillRoundGradientV(x, y, rw, rh, radius, argb, argb, opacity);
    }

    void drawRoundBorder(int32_t x, int32_t y, int32_t rw, int32_t rh, float radius, uint32_t argb, float thick = 1.2f) const noexcept {
        if (rw <= 0 || rh <= 0) return;
        const float hx = static_cast<float>(rw) * 0.5f;
        const float hy = static_cast<float>(rh) * 0.5f;
        const float cx = static_cast<float>(x) + hx;
        const float cy = static_cast<float>(y) + hy;
        const float r = std::clamp(radius, 0.0f, std::min(hx, hy));
        const int32_t x0 = std::max(0, x);
        const int32_t y0 = std::max(0, y);
        const int32_t x1 = std::min(w, x + rw);
        const int32_t y1 = std::min(h, y + rh);

        for (int32_t py = y0; py < y1; ++py) {
            const float dy = (static_cast<float>(py) + 0.5f) - cy;
            for (int32_t px = x0; px < x1; ++px) {
                const float dx = (static_cast<float>(px) + 0.5f) - cx;
                const float qx = std::fabs(dx) - (hx - r);
                const float qy = std::fabs(dy) - (hy - r);
                const float ox = std::max(qx, 0.0f);
                const float oy = std::max(qy, 0.0f);
                const float dist = std::sqrt(ox * ox + oy * oy) + std::min(std::max(qx, qy), 0.0f) - r;
                const float ring = std::fabs(dist + thick * 0.5f) - thick * 0.5f;
                const float cov = std::clamp(0.5f - ring, 0.0f, 1.0f);
                if (cov > 0.004f) {
                    blendPx(px, py, argb, static_cast<uint8_t>(std::clamp(cov * 255.0f, 0.0f, 255.0f)));
                }
            }
        }
    }

    void drawSoftGlowCircle(float cx, float cy, float radius, uint32_t argb, uint8_t maxAlpha) const noexcept {
        const int32_t x0 = std::max(0, static_cast<int32_t>(cx - radius));
        const int32_t y0 = std::max(0, static_cast<int32_t>(cy - radius));
        const int32_t x1 = std::min(w - 1, static_cast<int32_t>(cx + radius));
        const int32_t y1 = std::min(h - 1, static_cast<int32_t>(cy + radius));
        for (int32_t py = y0; py <= y1; ++py) {
            const float dy = static_cast<float>(py) - cy;
            for (int32_t px = x0; px <= x1; ++px) {
                const float dx = static_cast<float>(px) - cx;
                const float d = std::sqrt(dx * dx + dy * dy) / std::max(1.0f, radius);
                if (d < 1.0f) {
                    const float falloff = (1.0f - d) * (1.0f - d);
                    blendPx(px, py, argb, static_cast<uint8_t>(falloff * maxAlpha));
                }
            }
        }
    }

    void drawLine(int32_t x0, int32_t y0, int32_t x1, int32_t y1, uint32_t argb, int32_t thick = 1) const noexcept {
        int32_t dx = std::abs(x1 - x0);
        int32_t sx = x0 < x1 ? 1 : -1;
        int32_t dy = -std::abs(y1 - y0);
        int32_t sy = y0 < y1 ? 1 : -1;
        int32_t err = dx + dy;
        while (true) {
            fillRect(x0, y0, thick, thick, argb);
            if (x0 == x1 && y0 == y1) break;
            const int32_t e2 = 2 * err;
            if (e2 >= dy) { err += dy; x0 += sx; }
            if (e2 <= dx) { err += dx; y0 += sy; }
        }
    }

    void drawCircleRingAA(float cx, float cy, float radius, float thick, uint32_t argb) const noexcept {
        const float halfT = std::max(0.5f, thick * 0.5f);
        const int32_t x0 = std::max(0, static_cast<int32_t>(std::floor(cx - radius - halfT - 2.0f)));
        const int32_t y0 = std::max(0, static_cast<int32_t>(std::floor(cy - radius - halfT - 2.0f)));
        const int32_t x1 = std::min(w - 1, static_cast<int32_t>(std::ceil(cx + radius + halfT + 2.0f)));
        const int32_t y1 = std::min(h - 1, static_cast<int32_t>(std::ceil(cy + radius + halfT + 2.0f)));
        for (int32_t py = y0; py <= y1; ++py) {
            const float dy = static_cast<float>(py) + 0.5f - cy;
            for (int32_t px = x0; px <= x1; ++px) {
                const float dx = static_cast<float>(px) + 0.5f - cx;
                const float d = std::fabs(std::sqrt(dx * dx + dy * dy) - radius) - halfT;
                const float cov = std::clamp(0.5f - d, 0.0f, 1.0f);
                if (cov > 0.004f) {
                    blendPx(px, py, argb, static_cast<uint8_t>(std::clamp(cov * 255.0f, 0.0f, 255.0f)));
                }
            }
        }
    }

    void drawFilledCircleAA(float cx, float cy, float radius, uint32_t argb) const noexcept {
        const int32_t x0 = std::max(0, static_cast<int32_t>(std::floor(cx - radius - 2.0f)));
        const int32_t y0 = std::max(0, static_cast<int32_t>(std::floor(cy - radius - 2.0f)));
        const int32_t x1 = std::min(w - 1, static_cast<int32_t>(std::ceil(cx + radius + 2.0f)));
        const int32_t y1 = std::min(h - 1, static_cast<int32_t>(std::ceil(cy + radius + 2.0f)));
        for (int32_t py = y0; py <= y1; ++py) {
            const float dy = static_cast<float>(py) + 0.5f - cy;
            for (int32_t px = x0; px <= x1; ++px) {
                const float dx = static_cast<float>(px) + 0.5f - cx;
                const float d = std::sqrt(dx * dx + dy * dy) - radius;
                const float cov = std::clamp(0.5f - d, 0.0f, 1.0f);
                if (cov > 0.004f) {
                    blendPx(px, py, argb, static_cast<uint8_t>(std::clamp(cov * 255.0f, 0.0f, 255.0f)));
                }
            }
        }
    }

    void drawSegmentAA(float x0f, float y0f, float x1f, float y1f, float thick, uint32_t argb) const noexcept {
        const float halfT = std::max(0.5f, thick * 0.5f);
        const int32_t minX = std::max(0, static_cast<int32_t>(std::floor(std::min(x0f, x1f) - halfT - 2.0f)));
        const int32_t minY = std::max(0, static_cast<int32_t>(std::floor(std::min(y0f, y1f) - halfT - 2.0f)));
        const int32_t maxX = std::min(w - 1, static_cast<int32_t>(std::ceil(std::max(x0f, x1f) + halfT + 2.0f)));
        const int32_t maxY = std::min(h - 1, static_cast<int32_t>(std::ceil(std::max(y0f, y1f) + halfT + 2.0f)));
        const float vx = x1f - x0f;
        const float vy = y1f - y0f;
        const float vLen2 = std::max(1e-5f, vx * vx + vy * vy);
        for (int32_t py = minY; py <= maxY; ++py) {
            const float ppy = static_cast<float>(py) + 0.5f - y0f;
            for (int32_t px = minX; px <= maxX; ++px) {
                const float ppx = static_cast<float>(px) + 0.5f - x0f;
                const float hProj = std::clamp((ppx * vx + ppy * vy) / vLen2, 0.0f, 1.0f);
                const float dx = ppx - vx * hProj;
                const float dy = ppy - vy * hProj;
                const float d = std::sqrt(dx * dx + dy * dy) - halfT;
                const float cov = std::clamp(0.5f - d, 0.0f, 1.0f);
                if (cov > 0.004f) {
                    blendPx(px, py, argb, static_cast<uint8_t>(std::clamp(cov * 255.0f, 0.0f, 255.0f)));
                }
            }
        }
    }

    [[nodiscard]] static int32_t ttfPixelHeight(int32_t scale) noexcept {
        const int32_t sc = std::max<int32_t>(1, scale);
        switch (sc) {
            case 1: return 13;
            case 2: return 22;
            case 3: return 27;
            case 4: return 34;
            default: return sc * 7 + 6;
        }
    }

    [[nodiscard]] int32_t textWidth(std::string_view str, int32_t scale) const noexcept {
        if (str.empty()) return 0;
        const int32_t sc = std::max<int32_t>(1, scale);
        const auto& fe = NokiaFontEngine::instance();
        if (fe.hasAnyFontLoaded()) {
            return fe.measureTextWidth(str, ttfPixelHeight(sc), isRtl);
        }
        int32_t wPx = 0;
        size_t pos = 0;
        while (pos < str.size()) {
            const uint32_t cp = NokiaFontEngine::decodeUtf8(str, pos);
            if (cp == 0xFE0Eu || cp == 0xFE0Fu || cp == 0x200Cu || cp == 0x200Du) continue;
            wPx += isEmojiOrSpecialGlyph(cp) ? (8 * sc) : (6 * sc);
        }
        return std::max(0, wPx - sc);
    }

    [[nodiscard]] std::string clipText(std::string_view str, int32_t maxWidthPx, int32_t scale) const {
        if (maxWidthPx <= 0 || str.empty()) return "";
        const int32_t sc = std::max<int32_t>(1, scale);
        const auto& fe = NokiaFontEngine::instance();
        if (fe.hasAnyFontLoaded()) {
            return fe.clipUtf8ToWidth(str, maxWidthPx, ttfPixelHeight(sc), isRtl);
        }
        const int32_t maxChars = (maxWidthPx + sc) / (6 * sc);
        if (maxChars <= 0) return "";
        if (static_cast<int32_t>(str.size()) <= maxChars) return std::string(str);
        if (maxChars <= 2) return std::string(str.substr(0, static_cast<size_t>(maxChars)));
        return std::string(str.substr(0, static_cast<size_t>(maxChars - 1))) + ".";
    }

    [[nodiscard]] int32_t pickFittingScale(std::string_view str, int32_t maxWidthPx, int32_t preferred, int32_t minScale) const noexcept {
        const int32_t floorSc = std::max(1, minScale);
        for (int32_t sc = preferred; sc >= floorSc; --sc) {
            if (textWidth(str, sc) <= maxWidthPx) return sc;
        }
        return floorSc;
    }

    void drawChar(int32_t x, int32_t y, char ch, uint32_t argb, int32_t scale) const noexcept {
        const unsigned char uc = static_cast<unsigned char>(ch);
        const size_t idx = (uc >= 32u && uc <= 126u) ? static_cast<size_t>(uc - 32u) : static_cast<size_t>('?' - 32);
        const auto& rows = kFont5x7[idx];
        const int32_t sc = std::max<int32_t>(1, scale);
        for (int32_t r = 0; r < 7; ++r) {
            const uint8_t bits = rows[static_cast<size_t>(r)];
            for (int32_t c = 0; c < 5; ++c) {
                if ((bits & (1u << (4 - c))) != 0u) {
                    fillRect(x + c * sc, y + r * sc, sc, sc, argb);
                }
            }
        }
    }

    void drawGlyphAlpha(int32_t gx, int32_t gy, const NokiaGlyphBitmap& bmp, uint32_t argb) const noexcept {
        if (bmp.width <= 0 || bmp.height <= 0 || bmp.alpha.empty()) return;
        for (int32_t r = 0; r < bmp.height; ++r) {
            const int32_t py = gy + r;
            if (py < 0 || py >= h) continue;
            const size_t rowOff = static_cast<size_t>(r) * static_cast<size_t>(bmp.width);
            for (int32_t c = 0; c < bmp.width; ++c) {
                const uint8_t a = bmp.alpha[rowOff + static_cast<size_t>(c)];
                if (a > 4u) {
                    blendPx(gx + c, py, argb, a);
                }
            }
        }
    }

    void drawText(int32_t x, int32_t y, std::string_view str, uint32_t argb, int32_t scale, int32_t maxWidthPx = 0) const {
        const int32_t sc = std::max<int32_t>(1, scale);
        const std::string clipped = (maxWidthPx > 0) ? clipText(str, maxWidthPx, sc) : std::string(str);
        const auto& fe = NokiaFontEngine::instance();
        if (fe.hasAnyFontLoaded()) {
            const int32_t pxH = ttfPixelHeight(sc);
            const auto shaped = fe.shapeText(clipped, pxH, isRtl);
            const int32_t ascent = fe.getLineAscent(NokiaFontScript::LATIN, pxH);
            const int32_t baselineY = y + (7 * sc + ascent) / 2 - (sc >= 3 ? 2 : 1);
            int32_t penX = x;
            for (const auto& sg : shaped) {
                if (!sg.isFallbackAscii && sg.glyphIndex > 0) {
                    if (const auto* bmp = fe.getGlyphBitmap(sg.script, sg.glyphIndex, pxH)) {
                        drawGlyphAlpha(penX + bmp->xoff + sg.offsetX, baselineY + bmp->yoff + sg.offsetY, *bmp, argb);
                    }
                    penX += sg.advanceX;
                } else if (sg.codepoint == 0xFE0Eu || sg.codepoint == 0xFE0Fu || sg.codepoint == 0x200Cu || sg.codepoint == 0x200Du) {
                    continue;
                } else if (drawInlineEmojiOrSymbol(pixels, stride, w, h, penX, y + (7 * sc - pxH) / 2, pxH, sg.codepoint, argb)) {
                    penX += sg.advanceX;
                } else {
                    const char fbCh = (sg.codepoint >= 32u && sg.codepoint <= 126u) ? static_cast<char>(sg.codepoint) : '?';
                    drawChar(penX, y, fbCh, argb, sc);
                    penX += 6 * sc;
                }
            }
            return;
        }
        int32_t cx = x;
        size_t pos = 0;
        while (pos < clipped.size()) {
            const uint32_t cp = NokiaFontEngine::decodeUtf8(clipped, pos);
            if (cp == 0xFE0Eu || cp == 0xFE0Fu || cp == 0x200Cu || cp == 0x200Du) continue;
            if (drawInlineEmojiOrSymbol(pixels, stride, w, h, cx, y, 7 * sc, cp, argb)) {
                cx += 8 * sc;
            } else {
                const char fbCh = (cp >= 32u && cp <= 126u) ? static_cast<char>(cp) : '?';
                drawChar(cx, y, fbCh, argb, sc);
                cx += 6 * sc;
            }
        }
    }

    void drawCenteredText(int32_t centerX, int32_t y, std::string_view str, uint32_t argb, int32_t scale, int32_t maxWidthPx = 0) const {
        const int32_t sc = std::max<int32_t>(1, scale);
        const std::string clipped = (maxWidthPx > 0) ? clipText(str, maxWidthPx, sc) : std::string(str);
        drawText(centerX - textWidth(clipped, sc) / 2, y, clipped, argb, sc, 0);
    }

    void drawRightText(int32_t rightX, int32_t y, std::string_view str, uint32_t argb, int32_t scale, int32_t maxWidthPx = 0) const {
        const int32_t sc = std::max<int32_t>(1, scale);
        const std::string clipped = (maxWidthPx > 0) ? clipText(str, maxWidthPx, sc) : std::string(str);
        drawText(rightX - textWidth(clipped, sc), y, clipped, argb, sc, 0);
    }

    void drawWrappedText(
        int32_t x, int32_t y, int32_t maxW, int32_t maxH,
        std::string_view text, uint32_t argb, int32_t scale, int32_t lineGapPx
    ) const {
        const int32_t sc = std::max<int32_t>(1, scale);
        const int32_t lineH = 7 * sc + lineGapPx + (NokiaFontEngine::instance().hasAnyFontLoaded() ? (sc <= 2 ? 4 : 6) : 0);
        int32_t cy = y;
        size_t pos = 0;

        while (pos < text.size() && (cy + 7 * sc) <= (y + maxH)) {
            if (text[pos] == '\n') {
                cy += lineH;
                ++pos;
                continue;
            }
            const size_t nl = text.find('\n', pos);
            const size_t paraEnd = (nl == std::string_view::npos) ? text.size() : nl;
            const std::string_view para = text.substr(pos, paraEnd - pos);

            size_t p = 0;
            while (p < para.size() && (cy + 7 * sc) <= (y + maxH)) {
                while (p < para.size() && para[p] == ' ') ++p;
                if (p >= para.size()) break;

                // Measure real UTF-8 word wrap fit against maxW
                size_t scan = p;
                size_t bestEnd = p;
                size_t lastSpace = std::string_view::npos;
                while (scan < para.size()) {
                    const size_t prev = scan;
                    const uint32_t cp = NokiaFontEngine::decodeUtf8(para, scan);
                    const std::string_view candidate = para.substr(p, scan - p);
                    if (textWidth(candidate, sc) > maxW) {
                        if (lastSpace != std::string_view::npos && lastSpace > p) {
                            bestEnd = lastSpace;
                        } else {
                            bestEnd = (prev > p) ? prev : scan;
                        }
                        break;
                    }
                    if (cp == ' ') lastSpace = prev;
                    bestEnd = scan;
                }
                const std::string_view lineSlice = para.substr(p, bestEnd - p);
                if (isRtl) {
                    drawRightText(x + maxW, cy, lineSlice, argb, sc, 0);
                } else {
                    drawText(x, cy, lineSlice, argb, sc, 0);
                }
                cy += lineH;
                p = bestEnd;
            }
            pos = (nl == std::string_view::npos) ? text.size() : (nl + 1);
        }
    }
};

// ==================== Fallback Route Tables ====================

constexpr const char* kMainMenuLabels[20] = {
    "Messaging", "Mail", "Contacts", "Call log",
    "Gallery", "Files", "Media", "Organiser",
    "Calendar", "Calculator", "Apps", "Alarms",
    "Camera", "Internet", "Settings", "Music",
    "Radio", "Recorder", "Notes", "SIM svcs"
};

constexpr const char* kSettingsLabels[19] = {
    "Profiles", "Tones", "Display", "Date & time",
    "Shortcuts", "Connectivity", "Location", "Call settings",
    "Dual SIM", "Phone", "Enhancements", "Configuration",
    "Security", "Accessibility", "Emerg. alerts", "Applications",
    "Memory", "Device info", "Restore fact."
};

constexpr const char* kMessagingLabels[15] = {
    "Create SMS", "Inbox", "Sent", "Drafts",
    "Outbox", "Saved", "Create MMS", "Audio msg",
    "Mail", "Flash msg", "Instant msg", "Voice mail",
    "Templates", "Svc commands", "Msg settings"
};

constexpr const char* kCallRegisterLabels[7] = {
    "Missed calls", "Received", "Dialled", "Call timers",
    "Data counters", "Message log", "Positioning"
};

constexpr const char* kProfileLabels[6] = {
    "General", "Silent", "Vibration", "Meeting", "Outdoor", "Pager"
};

constexpr const char* kMediaLabels[6] = {
    "Camera", "Video rec.", "Music player", "Equalizer", "FM Radio", "Voice rec."
};

constexpr const char* kOrganiserLabels[6] = {
    "To-do list", "Notes", "World clock", "Timer", "Stopwatch", "Flashlight"
};

constexpr const char* kWebLabels[8] = {
    "Go to addr.", "Open browser", "Bookmarks", "History",
    "Downloads", "Tabs", "Settings", "Clear data"
};

constexpr const char* kShortcutLabels[12] = {
    "Create SMS", "Contacts", "Alarms", "Calculator",
    "Camera", "Music", "Radio", "Notes",
    "Bluetooth", "Profiles", "Browser", "Flashlight"
};

std::string humanizeRoute(std::string_view route) {
    if (route.empty()) return OS_NAME;
    std::string out;
    out.reserve(route.size());
    bool capNext = true;
    for (char c : route) {
        if (c == '_' || c == '-') {
            out.push_back(' ');
            capNext = true;
        } else if (capNext) {
            out.push_back(static_cast<char>(std::toupper(static_cast<unsigned char>(c))));
            capNext = false;
        } else {
            out.push_back(c);
        }
    }
    return out;
}

// ==================== Screen Section Renderers ====================

void drawNokiaSilkWaveBg(const Canvas& cv, int32_t topY, int32_t botY, uint32_t baseBg, uint32_t accentArgb, bool dark) noexcept {
    const int32_t bh = std::max(1, botY - topY);
    const uint32_t bgTop = dark ? adjustArgb(baseBg, 10) : baseBg;
    const uint32_t bgBot = dark ? adjustArgb(baseBg, -6) : adjustArgb(baseBg, -12);
    cv.fillGradientV(0, topY, cv.w, bh, bgTop, bgBot);

    const float fw = static_cast<float>(cv.w);
    const float fh = static_cast<float>(bh);
    const uint32_t waveColA = dark ? 0xFFB8C4D4u : adjustArgb(accentArgb, 95);
    const uint32_t waveColB = dark ? 0xFF707E92u : adjustArgb(accentArgb, 45);
    const uint32_t waveColC = dark ? 0xFFFFFFFFu : 0xFFFFFFFFu;
    const int32_t maxA = dark ? 30 : 28;
    const int32_t maxB = dark ? 24 : 22;
    const int32_t maxC = dark ? 18 : 34;

    // Sweeping glossy silk wave ribbons reminiscent of Nokia 2700c / S40 6th Ed wallpaper
    for (int32_t py = topY; py < botY; ++py) {
        const float v = static_cast<float>(py - topY) / fh;
        // Ribbon 1: graceful S-curve sweeping from upper-left to mid-right
        const float c1x = fw * (0.28f + 0.56f * std::sin(v * 2.25f + 0.15f));
        const float w1 = fw * (0.24f + 0.14f * (1.0f - std::fabs(v - 0.45f)));
        // Ribbon 2: secondary diagonal sweep rising from bottom-left across right edge
        const float c2x = fw * (0.90f - 0.72f * v + 0.14f * std::sin(v * 3.4f));
        const float w2 = fw * (0.18f + 0.08f * v);
        // Ribbon 3: crisp narrow specular silk edge sweeping low-right
        const float c3x = fw * (0.12f + 0.76f * std::sin(v * 1.65f + 0.8f));
        const float w3 = fw * 0.09f;

        const int32_t xStart1 = std::max(0, static_cast<int32_t>(c1x - w1));
        const int32_t xEnd1 = std::min(cv.w, static_cast<int32_t>(c1x + w1));
        for (int32_t px = xStart1; px < xEnd1; ++px) {
            const float d = std::fabs(static_cast<float>(px) - c1x) / std::max(1.0f, w1);
            const float t = (1.0f - d) * (1.0f - d);
            cv.blendPx(px, py, waveColA, static_cast<uint8_t>(t * static_cast<float>(maxA)));
        }

        const int32_t xStart2 = std::max(0, static_cast<int32_t>(c2x - w2));
        const int32_t xEnd2 = std::min(cv.w, static_cast<int32_t>(c2x + w2));
        for (int32_t px = xStart2; px < xEnd2; ++px) {
            const float d = std::fabs(static_cast<float>(px) - c2x) / std::max(1.0f, w2);
            const float t = (1.0f - d) * (1.0f - d);
            cv.blendPx(px, py, waveColB, static_cast<uint8_t>(t * static_cast<float>(maxB)));
        }

        const int32_t xStart3 = std::max(0, static_cast<int32_t>(c3x - w3));
        const int32_t xEnd3 = std::min(cv.w, static_cast<int32_t>(c3x + w3));
        for (int32_t px = xStart3; px < xEnd3; ++px) {
            const float d = std::fabs(static_cast<float>(px) - c3x) / std::max(1.0f, w3);
            const float t = (1.0f - d);
            cv.blendPx(px, py, waveColC, static_cast<uint8_t>(t * t * t * static_cast<float>(maxC)));
        }
    }
}

struct ThemeTokens {
    bool dark = false;
    uint32_t accent = 0xFF1472D4u;
    uint32_t surfaceBg = 0xFFF6F9FEu;
    uint32_t chromeBg = 0xFFFFFFFFu;
    uint32_t divider = 0xFFD5DCEBu;
    uint32_t textPrimary = 0xFF17223Bu;
    uint32_t textSecondary = 0xFF5B6782u;
    uint32_t focusBg = 0xFFDCE8F8u;
    uint32_t focusBorder = 0xFFB5CEF0u;
    uint32_t focusText = 0xFF0D1D34u;
    uint32_t focusSub = 0xFF425A78u;
    uint32_t chevron = 0xFF7B89A2u;
    uint32_t pillBg = 0xFFE6EEF9u;
    uint32_t pillBorder = 0xFFC8D5E8u;
    uint32_t sheetBg = 0xFFFFFFFFu;
    uint32_t grip = 0xFFC5CCDAu;
};

ThemeTokens deriveThemeTokens(const NokiaFbRenderState& st) noexcept {
    ThemeTokens t;
    t.dark = isDarkColor(st.screenBgArgb);
    t.accent = st.accentArgb;
    t.surfaceBg = st.screenBgArgb;
    t.textPrimary = st.textPrimaryArgb;
    t.textSecondary = st.textSecondaryArgb;
    if (t.dark) {
        t.chromeBg = adjustArgb(t.surfaceBg, 8);
        t.divider = adjustArgb(t.surfaceBg, 28);
        t.focusBg = lerpArgb(t.surfaceBg, t.accent, 2, 7);
        t.focusBorder = lerpArgb(t.surfaceBg, t.accent, 1, 2);
        t.focusText = 0xFFFFFFFFu;
        t.focusSub = lerpArgb(t.textSecondary, 0xFFFFFFFFu, 1, 3);
        t.chevron = t.textSecondary;
        t.pillBg = adjustArgb(t.surfaceBg, 24);
        t.pillBorder = adjustArgb(t.surfaceBg, 46);
        t.sheetBg = adjustArgb(t.surfaceBg, 18);
        t.grip = adjustArgb(t.surfaceBg, 58);
    } else {
        t.chromeBg = lerpArgb(t.surfaceBg, 0xFFFFFFFFu, 1, 2);
        t.divider = adjustArgb(lerpArgb(t.surfaceBg, t.accent, 1, 10), -18);
        t.focusBg = lerpArgb(t.surfaceBg, t.accent, 1, 6);
        t.focusBorder = lerpArgb(t.surfaceBg, t.accent, 1, 3);
        t.focusText = t.textPrimary;
        t.focusSub = t.textSecondary;
        t.chevron = lerpArgb(t.textSecondary, t.surfaceBg, 1, 4);
        t.pillBg = lerpArgb(t.surfaceBg, t.accent, 1, 8);
        t.pillBorder = lerpArgb(t.divider, t.accent, 1, 6);
        t.sheetBg = 0xFFFFFFFFu;
        t.grip = lerpArgb(t.divider, t.textSecondary, 1, 4);
    }
    return t;
}

void drawChevronRight(const Canvas& cv, float cx, float cy, float size, uint32_t argb, float thick) noexcept {
    const float dx = size * 0.28f;
    const float dy = size * 0.46f;
    if (cv.isRtl) {
        cv.drawSegmentAA(cx + dx, cy - dy, cx - dx, cy, thick, argb);
        cv.drawSegmentAA(cx - dx, cy, cx + dx, cy + dy, thick, argb);
    } else {
        cv.drawSegmentAA(cx - dx, cy - dy, cx + dx, cy, thick, argb);
        cv.drawSegmentAA(cx + dx, cy, cx - dx, cy + dy, thick, argb);
    }
}

uint64_t sampleWallpaperChecksum(const NokiaFbRenderState& st) noexcept {
    if (st.wallpaperPixels == nullptr || st.wallpaperWidth <= 0 || st.wallpaperHeight <= 0) return 0u;
    uint64_t h = 14695981039346656037ULL;
    for (int32_t gy = 0; gy < 4; ++gy) {
        const int32_t sy = std::clamp((st.wallpaperHeight * (gy * 2 + 1)) / 8, 0, st.wallpaperHeight - 1);
        const uint32_t* row = st.wallpaperPixels + static_cast<size_t>(sy) * static_cast<size_t>(st.wallpaperStridePx);
        for (int32_t gx = 0; gx < 4; ++gx) {
            const int32_t sx = std::clamp((st.wallpaperWidth * (gx * 2 + 1)) / 8, 0, st.wallpaperWidth - 1);
            h ^= static_cast<uint64_t>(row[sx]);
            h *= 1099511628211ULL;
        }
    }
    return h;
}

void drawBlurredWallpaperBackdrop(
    const Canvas& cv,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& st,
    const ThemeTokens& th
) noexcept {
    const int32_t bh = std::max(1, botY - topY);
    if (st.wallpaperPixels == nullptr || st.wallpaperWidth <= 0 || st.wallpaperHeight <= 0 || st.wallpaperStridePx < st.wallpaperWidth) {
        drawNokiaSilkWaveBg(cv, topY, botY, th.surfaceBg, th.accent, th.dark);
        return;
    }

    constexpr int32_t kBw = 48;
    constexpr int32_t kBh = 60;
    struct BlurCache {
        int32_t srcW = 0;
        int32_t srcH = 0;
        int32_t srcStride = 0;
        int32_t dstW = 0;
        int32_t dstH = 0;
        uint64_t checksum = 0;
        std::array<uint32_t, kBw * kBh> blurred{};
    };
    thread_local BlurCache cache;

    const uint64_t csum = sampleWallpaperChecksum(st);
    const bool hit = (cache.srcW == st.wallpaperWidth &&
                      cache.srcH == st.wallpaperHeight &&
                      cache.srcStride == st.wallpaperStridePx &&
                      cache.dstW == cv.w &&
                      cache.dstH == bh &&
                      cache.checksum == csum);
    if (!hit) {
        std::array<uint32_t, kBw * kBh> tmp{};
        const int64_t srcW = st.wallpaperWidth;
        const int64_t srcH = st.wallpaperHeight;
        const int64_t dstW = std::max<int64_t>(1, cv.w);
        const int64_t dstH = bh;
        int64_t cropW = srcW;
        int64_t cropH = srcH;
        if (srcW * dstH > dstW * srcH) {
            cropW = std::max<int64_t>(1, (dstW * srcH) / dstH);
        } else {
            cropH = std::max<int64_t>(1, (dstH * srcW) / dstW);
        }
        const int64_t cropX = (srcW - cropW) / 2;
        const int64_t cropY = (srcH - cropH) / 2;
        for (int32_t by = 0; by < kBh; ++by) {
            const int32_t sy = std::clamp(
                static_cast<int32_t>(cropY + (static_cast<int64_t>(by) * cropH) / kBh),
                0,
                st.wallpaperHeight - 1
            );
            const uint32_t* sRow = st.wallpaperPixels + static_cast<size_t>(sy) * static_cast<size_t>(st.wallpaperStridePx);
            for (int32_t bx = 0; bx < kBw; ++bx) {
                const int32_t sx = std::clamp(
                    static_cast<int32_t>(cropX + (static_cast<int64_t>(bx) * cropW) / kBw),
                    0,
                    st.wallpaperWidth - 1
                );
                cache.blurred[static_cast<size_t>(by * kBw + bx)] = sRow[sx];
            }
        }
        // Two separable radius-2 box blur passes for smooth frosted backdrop
        constexpr int32_t kRad = 2;
        for (int pass = 0; pass < 2; ++pass) {
            // Horizontal pass
            for (int32_t by = 0; by < kBh; ++by) {
                for (int32_t bx = 0; bx < kBw; ++bx) {
                    int32_t sr = 0, sg = 0, sb = 0, cnt = 0;
                    for (int32_t k = -kRad; k <= kRad; ++k) {
                        const int32_t xx = std::clamp(bx + k, 0, kBw - 1);
                        const uint32_t px = cache.blurred[static_cast<size_t>(by * kBw + xx)];
                        sr += static_cast<int32_t>(px & 0xFFu);
                        sg += static_cast<int32_t>((px >> 8) & 0xFFu);
                        sb += static_cast<int32_t>((px >> 16) & 0xFFu);
                        ++cnt;
                    }
                    tmp[static_cast<size_t>(by * kBw + bx)] = packRgbaBytes(
                        static_cast<uint8_t>(sr / cnt),
                        static_cast<uint8_t>(sg / cnt),
                        static_cast<uint8_t>(sb / cnt),
                        255u
                    );
                }
            }
            // Vertical pass
            for (int32_t by = 0; by < kBh; ++by) {
                for (int32_t bx = 0; bx < kBw; ++bx) {
                    int32_t sr = 0, sg = 0, sb = 0, cnt = 0;
                    for (int32_t k = -kRad; k <= kRad; ++k) {
                        const int32_t yy = std::clamp(by + k, 0, kBh - 1);
                        const uint32_t px = tmp[static_cast<size_t>(yy * kBw + bx)];
                        sr += static_cast<int32_t>(px & 0xFFu);
                        sg += static_cast<int32_t>((px >> 8) & 0xFFu);
                        sb += static_cast<int32_t>((px >> 16) & 0xFFu);
                        ++cnt;
                    }
                    cache.blurred[static_cast<size_t>(by * kBw + bx)] = packRgbaBytes(
                        static_cast<uint8_t>(sr / cnt),
                        static_cast<uint8_t>(sg / cnt),
                        static_cast<uint8_t>(sb / cnt),
                        255u
                    );
                }
            }
        }
        cache.srcW = st.wallpaperWidth;
        cache.srcH = st.wallpaperHeight;
        cache.srcStride = st.wallpaperStridePx;
        cache.dstW = cv.w;
        cache.dstH = bh;
        cache.checksum = csum;
    }

    const int32_t scrimAlpha = th.dark ? 172 : 196;
    const int32_t invScrim = 255 - scrimAlpha;
    const int32_t scrR = static_cast<int32_t>(chR(th.surfaceBg)) * scrimAlpha;
    const int32_t scrG = static_cast<int32_t>(chG(th.surfaceBg)) * scrimAlpha;
    const int32_t scrB = static_cast<int32_t>(chB(th.surfaceBg)) * scrimAlpha;

    for (int32_t dy = 0; dy < bh; ++dy) {
        const int32_t py = topY + dy;
        if (py < 0 || py >= cv.h) continue;
        const float fy = (static_cast<float>(dy) * static_cast<float>(kBh - 1)) / static_cast<float>(std::max(1, bh - 1));
        const int32_t y0 = std::clamp(static_cast<int32_t>(fy), 0, kBh - 1);
        const int32_t y1 = std::min(kBh - 1, y0 + 1);
        const int32_t ty = static_cast<int32_t>((fy - static_cast<float>(y0)) * 256.0f);
        const int32_t ity = 256 - ty;
        uint32_t* dRow = cv.pixels + static_cast<size_t>(py) * static_cast<size_t>(cv.stride);

        for (int32_t dx = 0; dx < cv.w; ++dx) {
            const float fx = (static_cast<float>(dx) * static_cast<float>(kBw - 1)) / static_cast<float>(std::max(1, cv.w - 1));
            const int32_t x0 = std::clamp(static_cast<int32_t>(fx), 0, kBw - 1);
            const int32_t x1 = std::min(kBw - 1, x0 + 1);
            const int32_t tx = static_cast<int32_t>((fx - static_cast<float>(x0)) * 256.0f);
            const int32_t itx = 256 - tx;

            const uint32_t p00 = cache.blurred[static_cast<size_t>(y0 * kBw + x0)];
            const uint32_t p10 = cache.blurred[static_cast<size_t>(y0 * kBw + x1)];
            const uint32_t p01 = cache.blurred[static_cast<size_t>(y1 * kBw + x0)];
            const uint32_t p11 = cache.blurred[static_cast<size_t>(y1 * kBw + x1)];

            const int32_t rTop = (static_cast<int32_t>(p00 & 0xFFu) * itx + static_cast<int32_t>(p10 & 0xFFu) * tx) >> 8;
            const int32_t gTop = (static_cast<int32_t>((p00 >> 8) & 0xFFu) * itx + static_cast<int32_t>((p10 >> 8) & 0xFFu) * tx) >> 8;
            const int32_t bTop = (static_cast<int32_t>((p00 >> 16) & 0xFFu) * itx + static_cast<int32_t>((p10 >> 16) & 0xFFu) * tx) >> 8;

            const int32_t rBot = (static_cast<int32_t>(p01 & 0xFFu) * itx + static_cast<int32_t>(p11 & 0xFFu) * tx) >> 8;
            const int32_t gBot = (static_cast<int32_t>((p01 >> 8) & 0xFFu) * itx + static_cast<int32_t>((p11 >> 8) & 0xFFu) * tx) >> 8;
            const int32_t bBot = (static_cast<int32_t>((p01 >> 16) & 0xFFu) * itx + static_cast<int32_t>((p11 >> 16) & 0xFFu) * tx) >> 8;

            const int32_t br = (rTop * ity + rBot * ty) >> 8;
            const int32_t bg = (gTop * ity + gBot * ty) >> 8;
            const int32_t bb = (bTop * ity + bBot * ty) >> 8;

            const uint8_t nr = static_cast<uint8_t>((br * invScrim + scrR) / 255);
            const uint8_t ng = static_cast<uint8_t>((bg * invScrim + scrG) / 255);
            const uint8_t nb = static_cast<uint8_t>((bb * invScrim + scrB) / 255);
            dRow[dx] = packRgbaBytes(nr, ng, nb, 255u);
        }
    }
}

void drawSheetSoftkeyFooter(
    const Canvas& cv,
    int32_t divY,
    int32_t divH,
    int32_t keysBarH,
    const ThemeTokens& th,
    const NokiaUiSoftkeys& sk
) {
    const bool hi = (cv.w >= 400);
    cv.fillRect(0, divY, cv.w, divH, th.divider);

    const int32_t keyPadX = hi ? 22 : 10;
    const int32_t sideMaxW = std::max(28, (cv.w - keyPadX * 2) / 2 - (hi ? 8 : 4));
    const int32_t prefKeySc = hi ? 4 : 2;
    int32_t keySc = prefKeySc;
    if (!sk.left.empty()) keySc = std::min(keySc, cv.pickFittingScale(sk.left, sideMaxW, prefKeySc, hi ? 2 : 1));
    if (!sk.center.empty()) keySc = std::min(keySc, cv.pickFittingScale(sk.center, sideMaxW, prefKeySc, hi ? 2 : 1));
    if (!sk.right.empty()) keySc = std::min(keySc, cv.pickFittingScale(sk.right, sideMaxW, prefKeySc, hi ? 2 : 1));
    const int32_t keyGlyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(keySc) : (7 * keySc);
    const int32_t keyY = (divY + divH) + (keysBarH - keyGlyphH) / 2;
    const bool fauxBold = !NokiaFontEngine::instance().hasAnyFontLoaded();

    if (!sk.left.empty()) {
        cv.drawText(keyPadX, keyY, sk.left, th.textPrimary, keySc, sideMaxW);
        if (fauxBold) cv.drawText(keyPadX + 1, keyY, sk.left, th.textPrimary, keySc, sideMaxW);
    }
    if (!sk.center.empty()) {
        cv.drawCenteredText(cv.w / 2, keyY, sk.center, th.textPrimary, keySc, sideMaxW);
        if (fauxBold) cv.drawCenteredText(cv.w / 2 + 1, keyY, sk.center, th.textPrimary, keySc, sideMaxW);
    }
    if (!sk.right.empty()) {
        cv.drawRightText(cv.w - keyPadX, keyY, sk.right, th.textPrimary, keySc, sideMaxW);
        if (fauxBold) cv.drawRightText(cv.w - keyPadX + 1, keyY, sk.right, th.textPrimary, keySc, sideMaxW);
    }
}

void drawStatusBar(
    const Canvas& cv,
    int32_t barH,
    uint32_t barBg,
    uint32_t fg,
    const NokiaFbRenderState& st,
    bool showClock
) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    const bool lightBar = !isDarkColor(barBg);
    if (lightBar) {
        cv.fillRect(0, 0, cv.w, barH, barBg);
        cv.fillRect(0, barH - 1, cv.w, 1, lerpArgb(barBg, st.accentArgb, 1, 14));
    } else {
        cv.fillRect(0, 0, cv.w, barH, barBg);
        cv.fillRect(0, barH - 1, cv.w, 1, adjustArgb(barBg, 20));
    }

    // Classic Nokia S40 antenna mast + stepped signal bars (or red X when no service)
    const int32_t bars = std::clamp(st.signalBars, 0, 4);
    const int32_t ax = hi ? 16 : 6 * s;
    const int32_t baseY = barH - (hi ? 9 : 4 * s);
    const int32_t mastTopY = hi ? 11 : 4 * s;
    const int32_t mastW = hi ? 3 : s;
    cv.fillRoundRect(ax + (hi ? 4 : 2 * s), mastTopY, mastW, baseY - mastTopY, 1.0f, fg);
    // Tiny Y-shaped antenna forks at top of mast
    cv.drawSegmentAA(static_cast<float>(ax + (hi ? 1 : 0)), static_cast<float>(mastTopY + (hi ? 2 : 1)),
                     static_cast<float>(ax + (hi ? 5 : 2 * s)), static_cast<float>(mastTopY + (hi ? 10 : 4 * s)),
                     hi ? 2.4f : 1.0f, fg);
    cv.drawSegmentAA(static_cast<float>(ax + (hi ? 10 : 4 * s)), static_cast<float>(mastTopY + (hi ? 2 : 1)),
                     static_cast<float>(ax + (hi ? 6 : 2 * s)), static_cast<float>(mastTopY + (hi ? 10 : 4 * s)),
                     hi ? 2.4f : 1.0f, fg);

    const int32_t sx = ax + (hi ? 14 : 6 * s);
    int32_t leftCursor = sx;
    if (bars <= 0) {
        // Authentic Nokia S40 red 'X' offline indicator next to antenna
        const int32_t xsz = hi ? 22 : 9 * s;
        const int32_t xy0 = (barH - xsz) / 2;
        const float lw = hi ? 3.8f : 1.6f;
        cv.drawSegmentAA(static_cast<float>(sx + 2), static_cast<float>(xy0 + 2),
                         static_cast<float>(sx + xsz - 2), static_cast<float>(xy0 + xsz - 2), lw, 0xFFFF3B30u);
        cv.drawSegmentAA(static_cast<float>(sx + xsz - 2), static_cast<float>(xy0 + 2),
                         static_cast<float>(sx + 2), static_cast<float>(xy0 + xsz - 2), lw, 0xFFFF3B30u);
        leftCursor = sx + xsz + (hi ? 12 : 4 * s);
    } else {
        const int32_t barW = hi ? 7 : 3 * s;
        const int32_t barGap = hi ? 10 : 4 * s;
        for (int32_t i = 0; i < 4; ++i) {
            const int32_t bh = hi ? (10 + i * 6) : ((3 + i * 2) * s);
            const uint32_t col = (i < bars) ? fg : (lightBar ? 0xFFCBD5E1u : adjustArgb(barBg, 68));
            cv.fillRoundRect(sx + i * barGap, baseY - bh, barW, bh, hi ? 2.0f : static_cast<float>(s), col);
        }
        leftCursor = sx + (hi ? 48 : 19 * s);
    }

    // Crisp Nokia S40 segmented battery capsule (left-grouped near signal OR classic right edge)
    // Keep clock far-right like Nokia 2700c/C2 and place status badges cleanly beside signal
    const int32_t batW = hi ? 48 : 19 * s;
    const int32_t batH = hi ? 24 : 10 * s;
    const int32_t bx = cv.w - batW - (hi ? 18 : 7 * s);
    const int32_t by = (barH - batH) / 2;
    cv.fillRoundRect(bx + 1, by + 1, batW - 2, batH - 2, hi ? 3.5f : 1.5f * s, lightBar ? 0xFFE8EEF8u : 0xFF060A0Fu, lightBar ? 200 : 120);
    cv.drawRoundBorder(bx, by, batW, batH, hi ? 4.5f : 2.0f * s, fg, hi ? 2.2f : static_cast<float>(s));
    cv.fillRoundRect(bx + batW, by + (hi ? 6 : 3 * s), hi ? 5 : 2 * s, batH - (hi ? 12 : 6 * s), hi ? 2.0f : 1.0f, fg);
    const int32_t pct = std::clamp(st.batteryPercent, 0, 100);
    const int32_t segCount = 4;
    const int32_t litSegs = pct <= 0 ? 0 : std::clamp((pct + 24) / 25, 1, segCount);
    const int32_t pad = hi ? 4 : 2 * s;
    const int32_t segGap = hi ? 3 : s;
    const int32_t innerW = batW - 2 * pad - (segCount - 1) * segGap;
    const int32_t segW = std::max(hi ? 6 : 2 * s, innerW / segCount);
    const uint32_t batCol = st.charging ? (lightBar ? 0xFF16A34Au : 0xFF69F0AEu) : (pct <= 20 ? 0xFFFF5252u : (pct <= 45 ? (lightBar ? 0xFFD97706u : 0xFFFFD54Fu) : (lightBar ? 0xFF16A34Au : 0xFF4CD964u)));
    for (int32_t i = 0; i < litSegs; ++i) {
        const int32_t segX = bx + pad + i * (segW + segGap);
        cv.fillRoundRect(segX, by + pad, segW, batH - 2 * pad, hi ? 1.5f : 0.8f * s, batCol);
    }

    if (st.charging) {
        // Subtle bright charging bolt glyph to the left of clock/battery
        const uint32_t boltCol = lightBar ? 0xFFD97706u : 0xFFFFEB3Bu;
        const int32_t lx = bx - (hi ? 16 : 6 * s);
        const int32_t ly = by + (hi ? 2 : 1);
        cv.drawSegmentAA(static_cast<float>(lx + (hi ? 6 : 2)), static_cast<float>(ly),
                         static_cast<float>(lx), static_cast<float>(ly + (hi ? 11 : 4)), hi ? 2.6f : 1.2f, boltCol);
        cv.drawSegmentAA(static_cast<float>(lx), static_cast<float>(ly + (hi ? 10 : 4)),
                         static_cast<float>(lx + (hi ? 7 : 3)), static_cast<float>(ly + (hi ? 10 : 4)), hi ? 2.6f : 1.2f, boltCol);
        cv.drawSegmentAA(static_cast<float>(lx + (hi ? 7 : 3)), static_cast<float>(ly + (hi ? 10 : 4)),
                         static_cast<float>(lx + (hi ? 1 : 0)), static_cast<float>(ly + (hi ? 20 : 8)), hi ? 2.6f : 1.2f, boltCol);
    }

    if (st.unreadCount > 0) {
        const int32_t ew = hi ? 28 : 11 * s;
        const int32_t eh = hi ? 20 : 8 * s;
        const int32_t ey = (barH - eh) / 2;
        cv.fillRoundGradientV(leftCursor, ey, ew, eh, hi ? 3.5f : static_cast<float>(s), 0xFFFFE57Fu, 0xFFFFC107u);
        cv.drawLine(leftCursor + 2 * s, ey + 2 * s, leftCursor + ew / 2, ey + eh / 2 + s, 0xFF5D4037u, s);
        cv.drawLine(leftCursor + ew - 2 * s, ey + 2 * s, leftCursor + ew / 2, ey + eh / 2 + s, 0xFF5D4037u, s);
        leftCursor += ew + (hi ? 10 : 3 * s);
    }
    if (st.torchOn) {
        const int32_t ts = hi ? 16 : 7 * s;
        cv.drawSoftGlowCircle(static_cast<float>(leftCursor + ts / 2), static_cast<float>(barH / 2), static_cast<float>(ts) * 0.9f, 0xFFFFEB3Bu, 110);
        cv.fillRoundRect(leftCursor, (barH - ts) / 2, ts, ts, ts * 0.5f, 0xFFFFF176u);
        leftCursor += ts + (hi ? 10 : 3 * s);
    }
    // Crisp vector status bar profile icons (General shows NO icon per classic S40 design)
    {
        std::string prof;
        prof.reserve(st.profileLabel.size());
        for (unsigned char ch : st.profileLabel) {
            if (ch != ' ') prof.push_back(static_cast<char>(std::tolower(ch)));
        }
        const bool isGeneral = (prof == "general" || (prof.empty() && !st.silent));
        if (!isGeneral) {
            const bool isVib = (prof == "vibration");
            const bool isMeet = (prof == "meeting");
            const bool isOut = (prof == "outdoor");
            const bool isPager = (prof == "pager");
            const bool isSil = (prof == "silent" || (prof.empty() && st.silent));
            const int32_t cy = barH / 2;
            const uint32_t muteCol = lightBar ? 0xFFD93025u : 0xFFFF6B6Bu;
            if (isSil) {
                // Crossed-out speaker icon
                const int32_t ix = leftCursor;
                const int32_t iw = hi ? 24 : 11 * s;
                const float sw = hi ? 2.4f : 1.1f;
                cv.fillRoundRect(ix, cy - (hi ? 5 : 2 * s), hi ? 7 : 3 * s, hi ? 10 : 4 * s, 1.0f, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 6 : 2 * s)), static_cast<float>(cy - (hi ? 4 : 2 * s)),
                                 static_cast<float>(ix + (hi ? 15 : 6 * s)), static_cast<float>(cy - (hi ? 10 : 4 * s)), sw, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 6 : 2 * s)), static_cast<float>(cy + (hi ? 4 : 2 * s)),
                                 static_cast<float>(ix + (hi ? 15 : 6 * s)), static_cast<float>(cy + (hi ? 10 : 4 * s)), sw, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 15 : 6 * s)), static_cast<float>(cy - (hi ? 10 : 4 * s)),
                                 static_cast<float>(ix + (hi ? 15 : 6 * s)), static_cast<float>(cy + (hi ? 10 : 4 * s)), sw, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 2 : 1)), static_cast<float>(cy - (hi ? 10 : 4 * s)),
                                 static_cast<float>(ix + iw - (hi ? 1 : 0)), static_cast<float>(cy + (hi ? 10 : 4 * s)), hi ? 2.8f : 1.3f, muteCol);
                leftCursor += iw + (hi ? 10 : 4 * s);
            } else if (isVib) {
                // Vertical phone silhouette + crisp side vibration wave lines
                const int32_t ix = leftCursor;
                const int32_t iw = hi ? 28 : 13 * s;
                const int32_t phW = hi ? 12 : 5 * s;
                const int32_t phH = hi ? 20 : 9 * s;
                const int32_t phX = ix + (iw - phW) / 2;
                const int32_t phY = cy - phH / 2;
                const float sw = hi ? 2.1f : 1.0f;
                cv.drawRoundBorder(phX, phY, phW, phH, hi ? 2.4f : 1.0f, fg, sw);
                cv.fillRect(phX + (hi ? 3 : 1), phY + (hi ? 4 : 2), std::max(1, phW - (hi ? 6 : 2)), std::max(1, phH - (hi ? 9 : 4)), fg);
                // Left vibration waves
                cv.drawSegmentAA(static_cast<float>(phX - (hi ? 4 : 2)), static_cast<float>(cy - (hi ? 6 : 3)),
                                 static_cast<float>(phX - (hi ? 6 : 3)), static_cast<float>(cy), sw, fg);
                cv.drawSegmentAA(static_cast<float>(phX - (hi ? 6 : 3)), static_cast<float>(cy),
                                 static_cast<float>(phX - (hi ? 4 : 2)), static_cast<float>(cy + (hi ? 6 : 3)), sw, fg);
                // Right vibration waves
                cv.drawSegmentAA(static_cast<float>(phX + phW + (hi ? 4 : 2)), static_cast<float>(cy - (hi ? 6 : 3)),
                                 static_cast<float>(phX + phW + (hi ? 6 : 3)), static_cast<float>(cy), sw, fg);
                cv.drawSegmentAA(static_cast<float>(phX + phW + (hi ? 6 : 3)), static_cast<float>(cy),
                                 static_cast<float>(phX + phW + (hi ? 4 : 2)), static_cast<float>(cy + (hi ? 6 : 3)), sw, fg);
                leftCursor += iw + (hi ? 10 : 4 * s);
            } else if (isMeet) {
                // Discreet quiet-bell / single-beep meeting icon
                const int32_t ix = leftCursor;
                const int32_t iw = hi ? 22 : 10 * s;
                const int32_t cx = ix + iw / 2;
                const float sw = hi ? 2.2f : 1.0f;
                cv.drawRoundBorder(cx - (hi ? 7 : 3 * s), cy - (hi ? 9 : 4 * s), hi ? 14 : 6 * s, hi ? 15 : 7 * s, hi ? 6.0f : 2.5f, fg, sw);
                cv.fillRoundRect(cx - (hi ? 9 : 4 * s), cy + (hi ? 4 : 2 * s), hi ? 18 : 8 * s, hi ? 3 : 1, 1.0f, fg);
                cv.fillRoundRect(cx - (hi ? 2 : 1), cy + (hi ? 8 : 3 * s), hi ? 4 : 2, hi ? 3 : 1, 1.0f, fg);
                leftCursor += iw + (hi ? 10 : 4 * s);
            } else if (isOut) {
                // Speaker + loud sound waves for Outdoor profile
                const int32_t ix = leftCursor;
                const int32_t iw = hi ? 26 : 12 * s;
                const float sw = hi ? 2.2f : 1.0f;
                cv.fillRoundRect(ix, cy - (hi ? 5 : 2 * s), hi ? 6 : 3 * s, hi ? 10 : 4 * s, 1.0f, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 5 : 2 * s)), static_cast<float>(cy - (hi ? 4 : 2 * s)),
                                 static_cast<float>(ix + (hi ? 13 : 5 * s)), static_cast<float>(cy - (hi ? 9 : 4 * s)), sw, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 5 : 2 * s)), static_cast<float>(cy + (hi ? 4 : 2 * s)),
                                 static_cast<float>(ix + (hi ? 13 : 5 * s)), static_cast<float>(cy + (hi ? 9 : 4 * s)), sw, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 13 : 5 * s)), static_cast<float>(cy - (hi ? 9 : 4 * s)),
                                 static_cast<float>(ix + (hi ? 13 : 5 * s)), static_cast<float>(cy + (hi ? 9 : 4 * s)), sw, fg);
                // Two wave strokes
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 18 : 8 * s)), static_cast<float>(cy - (hi ? 5 : 2 * s)),
                                 static_cast<float>(ix + (hi ? 18 : 8 * s)), static_cast<float>(cy + (hi ? 5 : 2 * s)), sw, fg);
                cv.drawSegmentAA(static_cast<float>(ix + (hi ? 23 : 10 * s)), static_cast<float>(cy - (hi ? 9 : 4 * s)),
                                 static_cast<float>(ix + (hi ? 23 : 10 * s)), static_cast<float>(cy + (hi ? 9 : 4 * s)), sw, fg);
                leftCursor += iw + (hi ? 10 : 4 * s);
            } else if (isPager) {
                // Compact pager / alert box icon
                const int32_t ix = leftCursor;
                const int32_t iw = hi ? 24 : 11 * s;
                const int32_t ih = hi ? 16 : 7 * s;
                cv.drawRoundBorder(ix, cy - ih / 2, iw, ih, hi ? 3.0f : 1.2f, fg, hi ? 2.1f : 1.0f);
                cv.fillRect(ix + (hi ? 4 : 2), cy - (hi ? 4 : 2), std::max(2, iw - (hi ? 10 : 5)), hi ? 5 : 2, fg);
                cv.fillRoundRect(ix + iw - (hi ? 6 : 3), cy + (hi ? 2 : 1), hi ? 3 : 1, hi ? 3 : 1, 1.0f, st.accentArgb);
                leftCursor += iw + (hi ? 10 : 4 * s);
            }
        }
    }

    if (showClock && !st.clockText.empty()) {
        const int32_t clockSc = cv.textS;
        const int32_t clockGlyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(clockSc) : (7 * clockSc);
        const int32_t clockRight = bx - (st.charging ? (hi ? 26 : 11 * s) : (hi ? 16 : 6 * s));
        cv.drawRightText(clockRight, (barH - clockGlyphH) / 2, st.clockText, fg, clockSc, hi ? 190 : 88 * s);
    }
}

bool isNumericCountBadge(std::string_view badge) {
    if (badge.empty() || badge == "123") return false;
    bool hasDigit = false;
    for (char ch : badge) {
        if (ch >= '0' && ch <= '9') {
            hasDigit = true;
        } else if (ch != '/' && ch != ' ') {
            return false;
        }
    }
    return hasDigit;
}

void drawHeaderBar(const Canvas& cv, int32_t y, int32_t h, const ThemeTokens& th, std::string_view title, std::string_view rawBadge) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    const std::string_view badge = isNumericCountBadge(rawBadge) ? std::string_view() : rawBadge;

    const uint32_t divCol = th.divider;
    const uint32_t fg = th.textPrimary;
    const uint32_t pillBg = th.pillBg;
    const uint32_t pillBorder = th.pillBorder;
    const int32_t divH = hi ? 2 : 1;

    // Clean flat theme-adaptive header surface with thin bottom divider
    cv.fillRect(0, y, cv.w, h, th.chromeBg);
    cv.fillRect(0, y + h - divH, cv.w, divH, divCol);

    const int32_t sidePad = hi ? 20 : 10 * s;
    const int32_t badgeSc = (hi && badge.size() <= 4) ? 3 : (hi ? 2 : 1);
    const int32_t badgeTextW = badge.empty() ? 0 : cv.textWidth(badge, badgeSc);
    const int32_t badgePadX = hi ? 14 : 6 * s;
    const int32_t badgePillW = badge.empty() ? 0 : (badgeTextW + badgePadX * 2);
    const int32_t badgePillH = hi ? 38 : 16 * s;
    const int32_t bPillY = y + (h - badgePillH) / 2;

    const int32_t prefTitleSc = hi ? 4 : 2;
    const int32_t symMaxW = std::max(40, cv.w - sidePad * 2 - (badge.empty() ? 0 : (badgePillW + sidePad / 2) * 2));
    const int32_t titleSc = cv.pickFittingScale(title, symMaxW, prefTitleSc, hi ? 2 : 1);
    const int32_t titleGlyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(titleSc) : (7 * titleSc);
    const int32_t textY = y + (h - divH - titleGlyphH) / 2;

    const int32_t fullMaxW = std::max(40, cv.w - sidePad * 2 - (badge.empty() ? 0 : badgePillW + sidePad / 2));
    if (badge.empty() || cv.textWidth(title, titleSc) <= symMaxW) {
        cv.drawCenteredText(cv.w / 2, textY, title, fg, titleSc, symMaxW);
        if (!NokiaFontEngine::instance().hasAnyFontLoaded()) {
            cv.drawCenteredText(cv.w / 2 + 1, textY, title, fg, titleSc, symMaxW);
        }
    } else if (cv.isRtl) {
        cv.drawRightText(cv.w - sidePad, textY, title, fg, titleSc, fullMaxW);
    } else {
        cv.drawText(sidePad, textY, title, fg, titleSc, fullMaxW);
    }

    if (!badge.empty()) {
        const int32_t bPillX = cv.isRtl ? sidePad : (cv.w - sidePad - badgePillW);
        const int32_t bGlyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(badgeSc) : (7 * badgeSc);
        cv.fillRoundRect(bPillX, bPillY, badgePillW, badgePillH, static_cast<float>(badgePillH) * 0.5f, pillBg);
        cv.drawRoundBorder(bPillX, bPillY, badgePillW, badgePillH, static_cast<float>(badgePillH) * 0.5f, pillBorder, hi ? 1.2f : 0.8f);
        cv.drawCenteredText(bPillX + badgePillW / 2, bPillY + (badgePillH - bGlyphH) / 2, badge, fg, badgeSc, badgePillW - 4);
    }
}

void drawSoftkeyBar(const Canvas& cv, int32_t y, int32_t h, const ThemeTokens& th, const NokiaUiSoftkeys& sk) {
    const bool hi = (cv.w >= 400);
    const uint32_t barBg = th.chromeBg;
    const uint32_t divCol = th.divider;
    const uint32_t fg = th.textPrimary;
    const int32_t divH = hi ? 2 : 1;

    // Clean flat theme-adaptive softkey bar with thin top divider & plain bold labels
    cv.fillRect(0, y, cv.w, h, barBg);
    cv.fillRect(0, y, cv.w, divH, divCol);

    const int32_t pad = hi ? 22 : 10;
    const int32_t usableW = std::max(72, cv.w - pad * 2);
    const int32_t sideMax = std::max(24, usableW / 3);
    const int32_t centerMax = std::max(24, usableW / 3 + (hi ? 18 : 6));

    const int32_t prefSc = hi ? 4 : 2;
    int32_t sharedSc = prefSc;
    if (!sk.left.empty()) {
        sharedSc = std::min(sharedSc, cv.pickFittingScale(sk.left, sideMax, prefSc, hi ? 2 : 1));
    }
    if (!sk.center.empty()) {
        sharedSc = std::min(sharedSc, cv.pickFittingScale(sk.center, centerMax, prefSc, hi ? 2 : 1));
    }
    if (!sk.right.empty()) {
        sharedSc = std::min(sharedSc, cv.pickFittingScale(sk.right, sideMax, prefSc, hi ? 2 : 1));
    }
    const int32_t glyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(sharedSc) : (7 * sharedSc);
    const int32_t ty = (y + divH) + (h - divH - glyphH) / 2;
    const bool fauxBold = !NokiaFontEngine::instance().hasAnyFontLoaded();

    if (!sk.left.empty()) {
        cv.drawText(pad, ty, sk.left, fg, sharedSc, sideMax);
        if (fauxBold) cv.drawText(pad + 1, ty, sk.left, fg, sharedSc, sideMax);
    }
    if (!sk.center.empty()) {
        cv.drawCenteredText(cv.w / 2, ty, sk.center, fg, sharedSc, centerMax);
        if (fauxBold) cv.drawCenteredText(cv.w / 2 + 1, ty, sk.center, fg, sharedSc, centerMax);
    }
    if (!sk.right.empty()) {
        cv.drawRightText(cv.w - pad, ty, sk.right, fg, sharedSc, sideMax);
        if (fauxBold) cv.drawRightText(cv.w - pad + 1, ty, sk.right, fg, sharedSc, sideMax);
    }
}

void drawStandbyScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    const int32_t bh = std::max(1, botY - topY);

    const ThemeTokens th = deriveThemeTokens(st);
    const bool hasPhoto = (st.wallpaperPixels != nullptr && st.wallpaperWidth > 0 && st.wallpaperHeight > 0 && st.wallpaperStridePx >= st.wallpaperWidth);
    const bool darkFont = (st.heroStatus == "STANDBY_DARK_FONT");
    if (hasPhoto) {
        const int64_t srcW = st.wallpaperWidth;
        const int64_t srcH = st.wallpaperHeight;
        const int64_t dstW = std::max<int64_t>(1, cv.w);
        const int64_t dstH = bh;
        int64_t cropW = srcW;
        int64_t cropH = srcH;
        if (srcW * dstH > dstW * srcH) {
            cropW = std::max<int64_t>(1, (dstW * srcH) / dstH);
        } else {
            cropH = std::max<int64_t>(1, (dstH * srcW) / dstW);
        }
        const int64_t cropX = (srcW - cropW) / 2;
        const int64_t cropY = (srcH - cropH) / 2;
        for (int32_t dy = 0; dy < bh; ++dy) {
            const int32_t py = topY + dy;
            if (py < 0 || py >= cv.h) continue;
            const int32_t sy = std::clamp(
                static_cast<int32_t>(cropY + (static_cast<int64_t>(dy) * cropH) / dstH),
                0,
                st.wallpaperHeight - 1
            );
            const uint32_t* sRow = st.wallpaperPixels + static_cast<size_t>(sy) * static_cast<size_t>(st.wallpaperStridePx);
            uint32_t* dRow = cv.pixels + static_cast<size_t>(py) * static_cast<size_t>(cv.stride);
            // Gentle legibility vignette in upper/center clock region without washing out artwork
            const int32_t scrimAlpha = darkFont ? ((dy < (bh * 3) / 5) ? 92 : 42) : ((dy < (bh * 3) / 5) ? 46 : 24);
            const int32_t keep = 255 - scrimAlpha;
            const int32_t addLight = darkFont ? (255 * scrimAlpha) : 0;
            for (int32_t dx = 0; dx < cv.w; ++dx) {
                const int32_t sx = std::clamp(
                    static_cast<int32_t>(cropX + (static_cast<int64_t>(dx) * cropW) / dstW),
                    0,
                    st.wallpaperWidth - 1
                );
                const uint32_t px = sRow[sx];
                const uint8_t r = static_cast<uint8_t>((static_cast<int32_t>(px & 0xFFu) * keep + addLight) / 255);
                const uint8_t g = static_cast<uint8_t>((static_cast<int32_t>((px >> 8) & 0xFFu) * keep + addLight) / 255);
                const uint8_t b = static_cast<uint8_t>((static_cast<int32_t>((px >> 16) & 0xFFu) * keep + addLight) / 255);
                dRow[dx] = packRgbaBytes(r, g, b, 255u);
            }
        }
    } else {
        // Match the active theme's softkey bar color (white in light themes, dark in dark themes)
        cv.fillRect(0, topY, cv.w, bh, th.chromeBg);
    }

    const uint32_t fgMain = hasPhoto ? (darkFont ? 0xFF0D1D34u : 0xFFFFFFFFu) : th.textPrimary;
    const uint32_t fgDate = hasPhoto ? (darkFont ? 0xFF233856u : 0xFFE3F0FFu) : th.textSecondary;
    const uint32_t fgOp = hasPhoto ? fgMain : th.textSecondary;
    const uint32_t fgShadow = darkFont ? 0xFFFFFFFFu : 0xFF051324u;

    // Huge bold digital clock with AM/PM inline in exact same font scale & spacing as Lock Screen
    const int32_t clockScale = hi ? cv.pickFittingScale(st.clockText, cv.w - 28, 9, 5) : 2;
    const int32_t clockY = topY + bh / 5;
    if (hasPhoto) {
        cv.drawCenteredText(cv.w / 2 + s, clockY + s, st.clockText, darkFont ? 0xFFFFFFFFu : 0xFF000000u, clockScale, cv.w - 20);
    }
    cv.drawCenteredText(cv.w / 2, clockY, st.clockText, fgMain, clockScale, cv.w - 20);

    const int32_t afterClockY = clockY + 7 * clockScale;

    // Date line
    const int32_t dateSc = hi ? cv.pickFittingScale(st.dateText, cv.w - 40, 3, 2) : 1;
    const int32_t dateY = afterClockY + (hi ? 22 : 10 * s);
    if (hasPhoto) {
        cv.drawCenteredText(cv.w / 2, dateY + s, st.dateText, fgShadow, dateSc, cv.w - 28);
    }
    cv.drawCenteredText(cv.w / 2, dateY, st.dateText, fgDate, dateSc, cv.w - 28);

    // Carrier name
    const int32_t opSc = hi ? cv.pickFittingScale(st.operatorName, cv.w - 48, 4, 3) : 2;
    const int32_t opY = dateY + 7 * dateSc + (hi ? 52 : 26 * s);
    if (hasPhoto) {
        cv.drawCenteredText(cv.w / 2, opY + s, st.operatorName, fgShadow, opSc, cv.w - 32);
    }
    cv.drawCenteredText(cv.w / 2, opY, st.operatorName, fgOp, opSc, cv.w - 32);

    // Uncluttered Standby: profile status is shown cleanly via status bar icons (no text pill)

    if (st.unreadCount > 0) {
        const std::string msg = std::to_string(st.unreadCount) + " new msg";
        const int32_t nsc = hi ? cv.pickFittingScale(msg, cv.w - 84, 3, 2) : 1;
        const int32_t nw = std::min(cv.w - (hi ? 48 : 32 * s), std::max(hi ? 240 : 124 * s, cv.textWidth(msg, nsc) + (hi ? 48 : 24 * s)));
        const int32_t nh = hi ? 54 : 20 * s;
        const int32_t nx = (cv.w - nw) / 2;
        const int32_t ny = botY - (hi ? 82 : 44 * s);
        cv.fillRoundRect(nx, ny, nw, nh, hi ? 14.0f : 6.0f * s, 0xFFFFD54Fu);
        cv.drawCenteredText(cv.w / 2, ny + (nh - 7 * nsc) / 2, msg, 0xFF212121u, nsc, nw - 16);
    }
}

void drawScrollingList(
    const Canvas& cv,
    int32_t topY,
    int32_t botY,
    const std::vector<std::string>& labels,
    const std::vector<std::string>& values,
    int32_t selectedIndex,
    const NokiaFbRenderState& st,
    bool showRadioDot = false,
    int32_t activeHighlightRow = -1,
    bool showMainMenuIcons = false
) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    const ThemeTokens th = deriveThemeTokens(st);
    const bool dark = th.dark;
    if (showMainMenuIcons) {
        drawBlurredWallpaperBackdrop(cv, topY, botY, st, th);
    } else {
        cv.fillRect(0, topY, cv.w, botY - topY, th.surfaceBg);
    }

    const int32_t count = static_cast<int32_t>(labels.size());
    if (count <= 0) {
        cv.drawCenteredText(cv.w / 2, topY + (botY - topY) / 2 - 7 * cv.textS / 2, "(Empty)", th.textSecondary, cv.textS);
        return;
    }

    const int32_t sel = std::clamp(selectedIndex, 0, count - 1);
    const int32_t padY = hi ? 4 : 2;
    const int32_t baseRowH = hi ? 72 : (showMainMenuIcons ? 28 : 24);
    const int32_t rawAvailH = std::max(baseRowH, botY - topY - padY * 2);
    const int32_t maxVis = std::max(1, rawAvailH / baseRowH);
    const int32_t rowH = std::min(std::max(baseRowH, rawAvailH / maxVis), hi ? 84 : 28);
    const int32_t visTotalH = maxVis * rowH;
    const int32_t listStartY = topY + std::max(padY, (botY - topY - visTotalH) / 2);
    int32_t first = 0;
    if (sel >= maxVis) first = sel - maxVis + 1;
    if (first + maxVis > count) first = std::max(0, count - maxVis);

    const bool hasScroll = count > maxVis;
    const int32_t rightPad = hi ? (hasScroll ? 22 : 12) : ((hasScroll ? 11 : 6) * s);
    const bool hasRowIcons = !st.rowIcons.empty() && !showMainMenuIcons;
    const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();

    for (int32_t slot = 0; slot < maxVis && (first + slot) < count; ++slot) {
        const int32_t idx = first + slot;
        const int32_t ry = listStartY + slot * rowH;
        const bool focused = (idx == sel);
        const bool isLastVisible = (slot + 1 >= maxVis || idx + 1 >= count);
        const int32_t barPct = (static_cast<size_t>(idx) < st.rowBarPercents.size())
            ? st.rowBarPercents[static_cast<size_t>(idx)]
            : -1;
        const bool isBarRow = (barPct >= 0);

        if (focused) {
            const int32_t rx = hi ? 10 : 5;
            const int32_t rry = ry + (hi ? 4 : 1);
            const int32_t rrw = cv.w - rx - rightPad;
            const int32_t rrh = rowH - (hi ? 8 : 2);
            const float rrRad = hi ? 18.0f : 8.0f;
            // Soft flat accent-tinted highlight matching active theme (no solid bar or shadow)
            cv.fillRoundRect(rx, rry, rrw, rrh, rrRad, th.focusBg, showMainMenuIcons ? 235 : 255);
            cv.drawRoundBorder(rx, rry, rrw, rrh, rrRad, th.focusBorder, hi ? 1.2f : 0.8f);
        } else if (isBarRow) {
            const uint32_t cardBg = dark ? adjustArgb(th.surfaceBg, 14) : 0xFFFFFFFFu;
            cv.fillRoundRect(
                hi ? 10 : 5, ry + (hi ? 4 : 2),
                cv.w - (hi ? 10 : 5) - rightPad, rowH - (hi ? 8 : 4),
                hi ? 14.0f : 6.0f, cardBg
            );
            cv.drawRoundBorder(
                hi ? 10 : 5, ry + (hi ? 4 : 2),
                cv.w - (hi ? 10 : 5) - rightPad, rowH - (hi ? 8 : 4),
                hi ? 14.0f : 6.0f, th.divider, hi ? 1.2f : 0.8f
            );
        } else if (!isLastVisible && idx != sel - 1) {
            // Subtle hairline divider between unfocused rows; hidden adjacent to active row
            cv.fillRect(hi ? 20 : 10, ry + rowH - 1, cv.w - (hi ? 24 : 12) - rightPad, 1, th.divider);
        }

        const uint32_t txtCol = focused ? th.focusText : th.textPrimary;
        const uint32_t subTextCol = focused ? th.focusSub : th.textSecondary;
        const uint32_t valAccentCol = focused ? (dark ? 0xFFFFFFFFu : th.accent) : th.textSecondary;
        int32_t tx = hi ? 22 : 12;
        int32_t rowRightX = cv.w - rightPad - (hi ? 16 : 8);

        if (showMainMenuIcons) {
            const float iconSz = hi ? 52.0f : 19.0f;
            drawNokiaMenuIconGlossy(
                cv.pixels, cv.stride, cv.w, cv.h,
                static_cast<float>(tx) + iconSz * 0.5f,
                static_cast<float>(ry + rowH / 2),
                iconSz, idx, focused, adjustArgb(th.accent, 60)
            );
            tx += hi ? 66 : 26;
        } else if (hasRowIcons) {
            const int32_t rawIcon = (static_cast<size_t>(idx) < st.rowIcons.size()) ? st.rowIcons[static_cast<size_t>(idx)] : 0;
            const bool isVideoList = (st.headerTitle == "Videos" && rawIcon == static_cast<int32_t>(NokiaRowIcon::FILE_VIDEO));
            const float iconSz = isVideoList ? (hi ? 52.0f : 22.0f) : (hi ? 50.0f : 20.0f);
            const int32_t iconSlotW = isVideoList ? (hi ? 92 : 36) : (hi ? 62 : 25);
            if (rawIcon > 0) {
                const float icx = cv.isRtl
                    ? (static_cast<float>(rowRightX) - static_cast<float>(iconSlotW) * 0.5f)
                    : (static_cast<float>(hi ? 18 : 8) + static_cast<float>(iconSlotW) * 0.5f);
                drawNokiaRowIcon(
                    cv.pixels, cv.stride, cv.w, cv.h,
                    icx,
                    static_cast<float>(ry + rowH / 2),
                    iconSz,
                    static_cast<NokiaRowIcon>(rawIcon),
                    focused
                );
            }
            if (cv.isRtl) {
                rowRightX -= iconSlotW + (hi ? 8 : 3);
            } else {
                tx = (hi ? 18 : 8) + iconSlotW + (hi ? 10 : 4);
            }
        } else if (showRadioDot) {
            const int32_t ds = hi ? 24 : 9;
            const int32_t dy = ry + (rowH - ds) / 2;
            const bool activeRadio = (idx == activeHighlightRow);
            cv.drawRoundBorder(tx, dy, ds, ds, ds * 0.5f, activeRadio ? th.accent : th.textSecondary, hi ? 2.4f : 1.0f);
            if (activeRadio) {
                const int32_t ins = hi ? 6 : 2;
                cv.fillRoundRect(tx + ins, dy + ins, ds - 2 * ins, ds - 2 * ins, (ds - 2 * ins) * 0.5f, th.accent);
            }
            tx += ds + (hi ? 16 : 5);
        }

        const bool drawChevron = (st.showChevrons || showMainMenuIcons) && !showRadioDot && !isBarRow;
        if (drawChevron) {
            const float chevSz = hi ? 16.0f : 7.0f;
            const float chevCx = cv.isRtl
                ? static_cast<float>(tx + (hi ? 8 : 4))
                : static_cast<float>(rowRightX - (hi ? 6 : 3));
            drawChevronRight(cv, chevCx, static_cast<float>(ry + rowH / 2), chevSz, focused ? th.accent : th.chevron, hi ? 2.4f : 1.2f);
            if (cv.isRtl) {
                tx += hi ? 22 : 10;
            } else {
                rowRightX -= hi ? 22 : 10;
            }
        }

        const std::string_view label = labels[static_cast<size_t>(idx)];
        const std::string_view val = (static_cast<size_t>(idx) < values.size()) ? std::string_view(values[static_cast<size_t>(idx)]) : std::string_view();
        const std::string_view subtitle = (static_cast<size_t>(idx) < st.rowSubtitles.size()) ? std::string_view(st.rowSubtitles[static_cast<size_t>(idx)]) : std::string_view();
        const int32_t innerW = std::max(32, rowRightX - tx);

        if (isBarRow) {
            const int32_t clampedPct = std::clamp(barPct, 0, 100);
            const std::string pctText = std::to_string(clampedPct) + "%";
            const int32_t titleSc = cv.subTextS;
            const int32_t pctSc = hi ? 2 : 1;
            const int32_t statsSc = hi ? 2 : 1;
            const int32_t topLineY = ry + (hi ? 13 : 3);
            const int32_t pctW = cv.textWidth(pctText, pctSc);
            if (cv.isRtl) {
                cv.drawRightText(rowRightX, topLineY, label, txtCol, titleSc, std::max(24, innerW - pctW - (hi ? 12 : 4)));
                cv.drawText(tx, topLineY, pctText, valAccentCol, pctSc, pctW + 6);
            } else {
                cv.drawText(tx, topLineY, label, txtCol, titleSc, std::max(24, innerW - pctW - (hi ? 12 : 4)));
                cv.drawRightText(rowRightX, topLineY, pctText, valAccentCol, pctSc, pctW + 6);
            }

            const int32_t barY = ry + (hi ? 37 : 11);
            const int32_t barH = hi ? 10 : 4;
            const uint32_t trackCol = dark ? adjustArgb(th.surfaceBg, 36) : adjustArgb(th.surfaceBg, -22);
            const uint32_t fillCol = (clampedPct >= 90 ? 0xFFDC2626u : (clampedPct >= 75 ? 0xFFD97706u : th.accent));
            cv.fillRoundRect(tx, barY, innerW, barH, static_cast<float>(barH) * 0.5f, trackCol);
            const int32_t fillW = std::max(clampedPct > 0 ? barH : 0, (innerW * clampedPct) / 100);
            if (fillW > 0) {
                if (cv.isRtl) {
                    cv.fillRoundRect(rowRightX - fillW, barY, fillW, barH, static_cast<float>(barH) * 0.5f, fillCol);
                } else {
                    cv.fillRoundRect(tx, barY, fillW, barH, static_cast<float>(barH) * 0.5f, fillCol);
                }
            }

            if (!val.empty()) {
                const int32_t fitSc = cv.pickFittingScale(val, innerW, statsSc, cv.subTextS);
                const int32_t statsY = ry + (hi ? 54 : 16);
                if (cv.isRtl) {
                    cv.drawRightText(rowRightX, statsY, val, subTextCol, fitSc, innerW);
                } else {
                    cv.drawText(tx, statsY, val, subTextCol, fitSc, innerW);
                }
            }
        } else if (!subtitle.empty()) {
            // Modern S40 two-line row: Bold Title + subtle Subtitle + optional live right value + chevron
            int32_t textAreaW = innerW;
            const int32_t vSc = hi ? 2 : 1;
            int32_t rawValW = 0;
            int32_t maxBadgeW = 0;
            bool showVal = false;
            if (!val.empty() && val.size() <= 14) {
                rawValW = cv.textWidth(val, vSc);
                maxBadgeW = std::min(hi ? 128 : 56, innerW / 3);
                if (rawValW <= maxBadgeW) {
                    showVal = true;
                    textAreaW = std::max(40, innerW - rawValW - (hi ? 12 : 6));
                }
            }
            const int32_t prefTitleSc = (hi && hasTtf) ? 4 : cv.textS;
            const int32_t fitTitleSc = cv.pickFittingScale(label, textAreaW, prefTitleSc, cv.subTextS);
            const int32_t subSc = (hi && hasTtf) ? 3 : (hi ? 2 : 1);
            const int32_t tGlyphH = hasTtf ? Canvas::ttfPixelHeight(fitTitleSc) : (7 * fitTitleSc);
            const int32_t sGlyphH = hasTtf ? Canvas::ttfPixelHeight(subSc) : (7 * subSc);
            const int32_t lineGap = hi ? 3 : 2;
            const int32_t totalTextH = tGlyphH + lineGap + sGlyphH;
            const int32_t ty = ry + (rowH - totalTextH) / 2;

            if (showVal) {
                const int32_t vGlyphH = hasTtf ? Canvas::ttfPixelHeight(vSc) : (7 * vSc);
                const int32_t vY = ry + (rowH - vGlyphH) / 2;
                if (cv.isRtl) {
                    cv.drawText(tx, vY, val, valAccentCol, vSc, maxBadgeW);
                } else {
                    cv.drawRightText(rowRightX, vY, val, valAccentCol, vSc, maxBadgeW);
                }
            }
            if (cv.isRtl) {
                cv.drawRightText(rowRightX, ty, label, txtCol, fitTitleSc, textAreaW);
                if (!hasTtf) cv.drawRightText(rowRightX - 1, ty, label, txtCol, fitTitleSc, textAreaW);
                cv.drawRightText(rowRightX, ty + tGlyphH + lineGap, subtitle, subTextCol, subSc, textAreaW);
            } else {
                cv.drawText(tx, ty, label, txtCol, fitTitleSc, textAreaW);
                if (!hasTtf) cv.drawText(tx + 1, ty, label, txtCol, fitTitleSc, textAreaW);
                cv.drawText(tx, ty + tGlyphH + lineGap, subtitle, subTextCol, subSc, textAreaW);
            }
        } else if (val.empty()) {
            const int32_t prefLsc = (hi && hasTtf) ? 4 : cv.textS;
            const int32_t lsc = cv.pickFittingScale(label, innerW, prefLsc, cv.subTextS);
            const int32_t gH = hasTtf ? Canvas::ttfPixelHeight(lsc) : (7 * lsc);
            if (cv.isRtl) {
                cv.drawRightText(rowRightX, ry + (rowH - gH) / 2, label, txtCol, lsc, innerW);
                if (!hasTtf && focused) cv.drawRightText(rowRightX - 1, ry + (rowH - gH) / 2, label, txtCol, lsc, innerW);
            } else {
                cv.drawText(tx, ry + (rowH - gH) / 2, label, txtCol, lsc, innerW);
                if (!hasTtf && focused) cv.drawText(tx + 1, ry + (rowH - gH) / 2, label, txtCol, lsc, innerW);
            }
        } else {
            const int32_t prefLsc = (hi && hasTtf) ? 4 : cv.textS;
            const int32_t prefVsc = (hi && hasTtf) ? cv.textS : cv.subTextS;
            const int32_t bigLabelW = cv.textWidth(label, prefLsc);
            const int32_t medValW = cv.textWidth(val, prefVsc);
            const int32_t medLabelW = cv.textWidth(label, cv.textS);
            if (bigLabelW + medValW + (hi ? 20 : 8) <= innerW) {
                const int32_t lgH = hasTtf ? Canvas::ttfPixelHeight(prefLsc) : (7 * prefLsc);
                const int32_t vgH = hasTtf ? Canvas::ttfPixelHeight(prefVsc) : (7 * prefVsc);
                if (cv.isRtl) {
                    cv.drawRightText(rowRightX, ry + (rowH - lgH) / 2, label, txtCol, prefLsc, innerW - medValW - (hi ? 12 : 6));
                    cv.drawText(tx, ry + (rowH - vgH) / 2, val, valAccentCol, prefVsc, medValW + 8);
                } else {
                    cv.drawText(tx, ry + (rowH - lgH) / 2, label, txtCol, prefLsc, innerW - medValW - (hi ? 12 : 6));
                    cv.drawRightText(rowRightX, ry + (rowH - vgH) / 2, val, valAccentCol, prefVsc, medValW + 8);
                }
            } else if (medLabelW + medValW + (hi ? 18 : 8) <= innerW) {
                const int32_t lgH = hasTtf ? Canvas::ttfPixelHeight(cv.textS) : (7 * cv.textS);
                const int32_t vgH = hasTtf ? Canvas::ttfPixelHeight(prefVsc) : (7 * prefVsc);
                if (cv.isRtl) {
                    cv.drawRightText(rowRightX, ry + (rowH - lgH) / 2, label, txtCol, cv.textS, innerW - medValW - (hi ? 12 : 6));
                    cv.drawText(tx, ry + (rowH - vgH) / 2, val, valAccentCol, prefVsc, medValW + 8);
                } else {
                    cv.drawText(tx, ry + (rowH - lgH) / 2, label, txtCol, cv.textS, innerW - medValW - (hi ? 12 : 6));
                    cv.drawRightText(rowRightX, ry + (rowH - vgH) / 2, val, valAccentCol, prefVsc, medValW + 8);
                }
            } else {
                const int32_t lsc = cv.pickFittingScale(label, innerW, cv.textS, cv.subTextS);
                const int32_t vsc = cv.pickFittingScale(val, innerW, hi ? 2 : 1, cv.subTextS);
                const int32_t lgH = hasTtf ? Canvas::ttfPixelHeight(lsc) : (7 * lsc);
                const int32_t vgH = hasTtf ? Canvas::ttfPixelHeight(vsc) : (7 * vsc);
                const int32_t lineGap = hi ? 5 : 2;
                const int32_t totalTextH = lgH + lineGap + vgH;
                const int32_t ty = ry + (rowH - totalTextH) / 2;
                if (cv.isRtl) {
                    cv.drawRightText(rowRightX, ty, label, txtCol, lsc, innerW);
                    cv.drawRightText(rowRightX, ty + lgH + lineGap, val, subTextCol, vsc, innerW);
                } else {
                    cv.drawText(tx, ty, label, txtCol, lsc, innerW);
                    cv.drawText(tx, ty + lgH + lineGap, val, subTextCol, vsc, innerW);
                }
            }
        }
    }

    if (hasScroll) {
        const int32_t trackW = hi ? 4 : 2;
        const int32_t thumbW = hi ? 6 : 3;
        const int32_t trackX = cv.w - (hi ? 10 : 5);
        const int32_t trackY = topY + (hi ? 12 : 6);
        const int32_t trackH = botY - topY - (hi ? 24 : 12);
        cv.fillRoundRect(trackX + (thumbW - trackW) / 2, trackY, trackW, trackH, trackW * 0.5f, th.divider);
        const int32_t thumbH = std::max(hi ? 38 : 16, (trackH * maxVis) / count);
        const int32_t maxOffset = std::max(1, count - maxVis);
        const int32_t thumbY = trackY + ((trackH - thumbH) * first) / maxOffset;
        cv.fillRoundRect(trackX, thumbY, thumbW, thumbH, thumbW * 0.5f, th.accent);
    }
}

void drawStackedForm(
    const Canvas& cv,
    int32_t topY,
    int32_t botY,
    int32_t selectedIndex,
    const NokiaFbRenderState& st
) {
    const bool hi = (cv.w >= 400);
    const ThemeTokens th = deriveThemeTokens(st);
    const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
    cv.fillRect(0, topY, cv.w, botY - topY, th.surfaceBg);

    const int32_t count = static_cast<int32_t>(st.rowLabels.size());
    if (count <= 0) {
        cv.drawCenteredText(cv.w / 2, topY + (botY - topY) / 2 - 7 * cv.textS / 2, "(Empty)", th.textSecondary, cv.textS);
        return;
    }

    const int32_t sel = std::clamp(selectedIndex, 0, count - 1);
    const int32_t padX = hi ? 12 : 6;
    const int32_t padY = hi ? 6 : 3;
    const int32_t baseRowH = hi ? 68 : 28;
    const int32_t availH = std::max(baseRowH, botY - topY - padY * 2);

    bool hasSpecialRow = false;
    std::vector<int32_t> rowHeights(static_cast<size_t>(count), baseRowH);
    for (int32_t i = 0; i < count; ++i) {
        const std::string_view h = (static_cast<size_t>(i) < st.rowSubtitles.size())
            ? std::string_view(st.rowSubtitles[static_cast<size_t>(i)]) : std::string_view();
        if (h == "MULTILINE") {
            hasSpecialRow = true;
            rowHeights[static_cast<size_t>(i)] = hi ? 176 : 78;
        } else if (h == "CAPTION") {
            hasSpecialRow = true;
            rowHeights[static_cast<size_t>(i)] = hi ? 30 : 14;
        } else if (h.size() > 4 && h.substr(0, 4) == "SUB:") {
            hasSpecialRow = true;
            rowHeights[static_cast<size_t>(i)] = hi ? 84 : 36;
        }
    }

    int32_t first = 0;
    int32_t lastExclusive = count;
    int32_t maxVis = std::max(1, availH / baseRowH);
    bool hasScroll = false;

    if (!hasSpecialRow) {
        const int32_t fixedRowH = std::min(std::max(baseRowH, availH / maxVis), hi ? 78 : 34);
        std::fill(rowHeights.begin(), rowHeights.end(), fixedRowH);
        if (sel >= maxVis) first = sel - maxVis + 1;
        if (first + maxVis > count) first = std::max(0, count - maxVis);
        lastExclusive = std::min(count, first + maxVis);
        hasScroll = count > maxVis;
    } else {
        int32_t totalH = 0;
        for (int32_t h : rowHeights) totalH += h;
        if (totalH > availH) {
            hasScroll = true;
            // Ensure selected row (and trailing CAPTION row if present) fits in viewport
            int32_t targetEnd = sel;
            if (sel + 1 < count && static_cast<size_t>(sel + 1) < st.rowSubtitles.size() &&
                st.rowSubtitles[static_cast<size_t>(sel + 1)] == "CAPTION") {
                targetEnd = sel + 1;
            }
            int32_t used = rowHeights[static_cast<size_t>(targetEnd)];
            first = targetEnd;
            while (first > 0 && used + rowHeights[static_cast<size_t>(first - 1)] <= availH) {
                used += rowHeights[static_cast<size_t>(first - 1)];
                --first;
            }
            // Pull back toward top only if we jumped past sel
            if (first > sel) first = sel;
            int32_t sum = 0;
            lastExclusive = first;
            while (lastExclusive < count && sum + rowHeights[static_cast<size_t>(lastExclusive)] <= availH) {
                sum += rowHeights[static_cast<size_t>(lastExclusive)];
                ++lastExclusive;
            }
            if (lastExclusive <= first) lastExclusive = std::min(count, first + 1);
            maxVis = std::max(1, lastExclusive - first);
        }
    }

    const int32_t startY = topY + padY;
    const int32_t rightPad = hi ? (hasScroll ? 22 : 12) : (hasScroll ? 12 : 6);
    const int32_t boxW = cv.w - padX - rightPad;

    int32_t curY = startY;
    for (int32_t idx = first; idx < lastExclusive; ++idx) {
        const int32_t rowH = rowHeights[static_cast<size_t>(idx)];
        const int32_t ry = curY;
        curY += rowH;

        const std::string_view label = st.rowLabels[static_cast<size_t>(idx)];
        const std::string_view val = (static_cast<size_t>(idx) < st.rowValues.size()) ? std::string_view(st.rowValues[static_cast<size_t>(idx)]) : std::string_view();
        const std::string_view hint = (static_cast<size_t>(idx) < st.rowSubtitles.size()) ? std::string_view(st.rowSubtitles[static_cast<size_t>(idx)]) : std::string_view();
        const bool isActionRow = (hint == "ACTION");
        const bool isCaptionRow = (hint == "CAPTION");
        const bool isMultiline = (hint == "MULTILINE");
        const bool hasSubText = (hint.size() > 4 && hint.substr(0, 4) == "SUB:");
        const std::string_view subText = hasSubText ? hint.substr(4) : std::string_view();
        const bool hasTypeChev = (hint == "TYPE_CHEV");
        const bool hasPickerChev = (hint == "PICKER_CHEV");
        const bool isPlaceholder = (hint == "PLACEHOLDER");
        const bool focused = (!isCaptionRow && idx == sel);

        if (isCaptionRow) {
            const int32_t cSc = cv.subTextS;
            const int32_t cH = hasTtf ? Canvas::ttfPixelHeight(cSc) : (7 * cSc);
            const int32_t cw = cv.textWidth(label, cSc);
            const int32_t cx = padX + boxW - (hi ? 8 : 4) - std::min(boxW - (hi ? 16 : 8), cw);
            cv.drawText(cx, ry + (rowH - cH) / 2, label, th.textSecondary, cSc, boxW - (hi ? 16 : 8));
            continue;
        }

        if (focused) {
            const float rad = hi ? 16.0f : 8.0f;
            cv.fillRoundRect(padX, ry + (hi ? 2 : 1), boxW, rowH - (hi ? 4 : 2), rad, th.focusBg);
            cv.drawRoundBorder(padX, ry + (hi ? 2 : 1), boxW, rowH - (hi ? 4 : 2), rad, th.focusBorder, hi ? 1.4f : 0.8f);
        } else if (isMultiline) {
            const float rad = hi ? 16.0f : 8.0f;
            cv.fillRoundRect(padX, ry + (hi ? 2 : 1), boxW, rowH - (hi ? 4 : 2), rad, th.chromeBg);
            cv.drawRoundBorder(padX, ry + (hi ? 2 : 1), boxW, rowH - (hi ? 4 : 2), rad, th.divider, hi ? 1.0f : 0.6f);
        }

        const int32_t innerPad = hi ? 14 : 6;
        const int32_t tx = padX + innerPad;
        const int32_t innerW = std::max(32, boxW - innerPad * 2);

        if (isActionRow) {
            const int32_t aSc = cv.pickFittingScale(label, innerW, cv.textS, cv.subTextS);
            const int32_t aH = hasTtf ? Canvas::ttfPixelHeight(aSc) : (7 * aSc);
            const uint32_t aCol = focused ? th.focusText : th.accent;
            cv.drawText(tx, ry + (rowH - aH) / 2, label, aCol, aSc, innerW);
            if (!hasTtf) cv.drawText(tx + 1, ry + (rowH - aH) / 2, label, aCol, aSc, innerW);
        } else if (isMultiline) {
            const int32_t lblSc = cv.subTextS;
            const int32_t valSc = cv.textS;
            const int32_t lH = hasTtf ? Canvas::ttfPixelHeight(lblSc) : (7 * lblSc);
            const int32_t vH = hasTtf ? Canvas::ttfPixelHeight(valSc) : (7 * valSc);
            const int32_t lineStep = vH + (hi ? 6 : 3);
            const int32_t topLineY = ry + (hi ? 10 : 4);
            const uint32_t lblCol = focused ? th.focusSub : th.textSecondary;
            cv.drawText(tx, topLineY, label, lblCol, lblSc, innerW);

            std::string bodyStr(val);
            if (focused) bodyStr.push_back('|');
            const uint32_t valCol = val.empty() && !focused ? th.textSecondary : (focused ? th.focusText : th.textPrimary);
            const int32_t bodyTop = topLineY + lH + (hi ? 6 : 3);
            const int32_t maxLines = std::max(1, (ry + rowH - (hi ? 10 : 4) - bodyTop) / std::max(1, lineStep));

            std::vector<std::string> lines;
            const std::string_view bv(bodyStr);
            size_t pos = 0;
            while (pos < bv.size()) {
                if (bv[pos] == '\n') {
                    lines.emplace_back();
                    ++pos;
                    continue;
                }
                const size_t nl = bv.find('\n', pos);
                const size_t paraEnd = (nl == std::string_view::npos) ? bv.size() : nl;
                const std::string_view para = bv.substr(pos, paraEnd - pos);
                size_t p = 0;
                if (para.empty()) {
                    lines.emplace_back();
                } else {
                    while (p < para.size()) {
                        if (p > 0) {
                            while (p < para.size() && para[p] == ' ') ++p;
                            if (p >= para.size()) break;
                        }
                        size_t scan = p;
                        size_t bestEnd = p;
                        size_t lastSpace = std::string_view::npos;
                        while (scan < para.size()) {
                            const size_t prev = scan;
                            const uint32_t cp = NokiaFontEngine::decodeUtf8(para, scan);
                            if (cv.textWidth(para.substr(p, scan - p), valSc) > innerW) {
                                if (lastSpace != std::string_view::npos && lastSpace > p) {
                                    bestEnd = lastSpace;
                                } else {
                                    bestEnd = (prev > p) ? prev : scan;
                                }
                                break;
                            }
                            if (cp == ' ') lastSpace = prev;
                            bestEnd = scan;
                        }
                        lines.emplace_back(para.substr(p, bestEnd - p));
                        p = bestEnd;
                    }
                }
                pos = (nl == std::string_view::npos) ? bv.size() : (nl + 1);
            }
            if (lines.empty()) lines.emplace_back();
            const int32_t startLine = (static_cast<int32_t>(lines.size()) > maxLines)
                ? (static_cast<int32_t>(lines.size()) - maxLines) : 0;
            for (int32_t li = 0; li < maxLines && (startLine + li) < static_cast<int32_t>(lines.size()); ++li) {
                cv.drawText(tx, bodyTop + li * lineStep, lines[static_cast<size_t>(startLine + li)], valCol, valSc, innerW);
            }
        } else {
            const int32_t lblSc = cv.subTextS;
            const int32_t valSc = cv.textS;
            const int32_t lH = hasTtf ? Canvas::ttfPixelHeight(lblSc) : (7 * lblSc);
            const int32_t vH = hasTtf ? Canvas::ttfPixelHeight(valSc) : (7 * valSc);
            const int32_t gap = hi ? 3 : 1;
            const int32_t sH = hasSubText ? (lH + gap) : 0;
            const int32_t topLineY = ry + std::max(hi ? 6 : 2, (rowH - (lH + gap + vH + sH)) / 2);
            const int32_t valY = topLineY + lH + gap;

            const uint32_t lblCol = focused ? th.focusSub : th.textSecondary;
            const uint32_t valCol = isPlaceholder ? th.textSecondary : (focused ? th.focusText : th.textPrimary);

            cv.drawText(tx, topLineY, label, lblCol, lblSc, innerW - (hasTypeChev ? (hi ? 20 : 10) : 0));
            if (hasTypeChev) {
                const int32_t lw = std::min(innerW - (hi ? 20 : 10), cv.textWidth(label, lblSc));
                const float cx = static_cast<float>(tx + lw + (hi ? 10 : 5));
                drawChevronRight(cv, cx, static_cast<float>(topLineY + lH / 2), hi ? 10.0f : 5.0f, focused ? th.accent : th.chevron, hi ? 1.9f : 1.0f);
            }

            if (hasPickerChev) {
                const float cx = static_cast<float>(tx + innerW - (hi ? 6 : 3));
                drawChevronRight(cv, cx, static_cast<float>(valY + vH / 2), hi ? 12.0f : 6.0f, focused ? th.accent : th.chevron, hi ? 2.1f : 1.1f);
                cv.drawText(tx, valY, val, valCol, valSc, std::max(24, innerW - (hi ? 20 : 10)));
            } else if (!val.empty()) {
                const int32_t fitValSc = cv.pickFittingScale(val, innerW, valSc, cv.subTextS);
                const int32_t fvH = hasTtf ? Canvas::ttfPixelHeight(fitValSc) : (7 * fitValSc);
                cv.drawText(tx, valY + (vH - fvH) / 2, val, valCol, fitValSc, innerW);
            }
            if (hasSubText) {
                cv.drawText(tx, valY + vH + gap, subText, th.accent, lblSc, innerW);
            }
        }
    }

    if (hasScroll) {
        const int32_t trackW = hi ? 4 : 2;
        const int32_t thumbW = hi ? 6 : 3;
        const int32_t trackX = cv.w - (hi ? 10 : 5);
        const int32_t trackY = topY + (hi ? 12 : 6);
        const int32_t trackH = botY - topY - (hi ? 24 : 12);
        cv.fillRoundRect(trackX + (thumbW - trackW) / 2, trackY, trackW, trackH, trackW * 0.5f, th.divider);
        const int32_t thumbH = std::max(hi ? 38 : 16, (trackH * maxVis) / count);
        const int32_t maxOffset = std::max(1, count - maxVis);
        const int32_t thumbY = trackY + ((trackH - thumbH) * first) / maxOffset;
        cv.fillRoundRect(trackX, thumbY, thumbW, thumbH, thumbW * 0.5f, th.accent);
    }
}

void drawStaticScrollingList(
    const Canvas& cv,
    int32_t topY,
    int32_t botY,
    const char* const* rawLabels,
    int32_t count,
    int32_t selectedIndex,
    const NokiaFbRenderState& st,
    bool showRadioDot = false,
    int32_t activeHighlightRow = -1,
    bool showMainMenuIcons = false
) {
    std::vector<std::string> labels;
    labels.reserve(static_cast<size_t>(std::max(0, count)));
    for (int32_t i = 0; i < count; ++i) {
        labels.emplace_back(rawLabels[i]);
    }
    drawScrollingList(cv, topY, botY, labels, {}, selectedIndex, st, showRadioDot, activeHighlightRow, showMainMenuIcons);
}

void drawMainMenuGrid(
    const Canvas& cv,
    int32_t topY,
    int32_t botY,
    int32_t itemCount,
    int32_t selectedIndex,
    const NokiaFbRenderState& st
) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    const ThemeTokens th = deriveThemeTokens(st);
    // Subtle blurred active wallpaper behind Main Menu (falls back to silk wave if unset)
    drawBlurredWallpaperBackdrop(cv, topY, botY, st, th);

    const int32_t count = std::clamp(itemCount > 0 ? itemCount : 19, 1, 20);
    const int32_t sel = std::clamp(selectedIndex, 0, count - 1);
    const int32_t gridH = botY - topY;
    const int32_t cols = 3;
    const int32_t rowsVis = 3;
    const int32_t selRow = sel / cols;
    const int32_t totalRows = (count + cols - 1) / cols;
    int32_t firstRow = 0;
    if (selRow >= rowsVis) firstRow = selRow - rowsVis + 1;
    if (firstRow + rowsVis > totalRows) firstRow = std::max(0, totalRows - rowsVis);

    const int32_t padX = hi ? 10 : 5;
    const int32_t padY = hi ? 6 : 4;
    const int32_t cellW = (cv.w - padX * 2 - (hi ? 8 : 4)) / cols;
    const int32_t cellH = std::max(hi ? 96 : 44, (gridH - padY * 2) / rowsVis);
    const int32_t labelH = hi ? 32 : 13;
    const float baseIconSz = static_cast<float>(std::min(cellW - (hi ? 34 : 18), cellH - labelH - (hi ? 24 : 11)));
    const bool fauxBold = !NokiaFontEngine::instance().hasAnyFontLoaded();

    for (int32_t r = 0; r < rowsVis; ++r) {
        const int32_t absRow = firstRow + r;
        if (absRow >= totalRows) break;
        for (int32_t c = 0; c < cols; ++c) {
            const int32_t idx = absRow * cols + c;
            if (idx >= count) break;
            const int32_t x = padX + c * cellW;
            const int32_t y = topY + padY + r * cellH;
            const bool focused = (idx == sel);
            const float icx = static_cast<float>(x + cellW / 2);
            const float icy = static_cast<float>(y + (cellH - labelH) / 2);

            if (focused) {
                const int32_t cx0 = x + (hi ? 6 : 3);
                const int32_t cy0 = y + (hi ? 4 : 2);
                const int32_t cw0 = cellW - (hi ? 12 : 6);
                const int32_t ch0 = cellH - (hi ? 8 : 4);
                const float cRad = hi ? 22.0f : 10.0f;
                // Flat rounded soft theme-accent tinted selection tile
                cv.fillRoundRect(cx0, cy0, cw0, ch0, cRad, th.focusBg, 232);
                cv.drawRoundBorder(cx0, cy0, cw0, ch0, cRad, th.focusBorder, hi ? 1.5f : 0.9f);
            }

            drawNokiaMenuIconGlossy(
                cv.pixels, cv.stride, cv.w, cv.h,
                icx, icy,
                focused ? (baseIconSz + (hi ? 6.0f : 3.0f)) : baseIconSz,
                idx, focused, adjustArgb(th.accent, 45)
            );

            const int32_t lblSc = cv.subTextS;
            const int32_t lblY = y + cellH - labelH + 1;
            const uint32_t lblCol = focused ? th.focusText : th.textPrimary;
            cv.drawCenteredText(
                x + cellW / 2,
                lblY,
                kMainMenuLabels[idx],
                lblCol,
                lblSc,
                cellW - (hi ? 10 : 5)
            );
            if (focused && fauxBold) {
                cv.drawCenteredText(
                    x + cellW / 2 + 1,
                    lblY,
                    kMainMenuLabels[idx],
                    lblCol,
                    lblSc,
                    cellW - (hi ? 10 : 5)
                );
            }
        }
    }

    if (totalRows > rowsVis) {
        const int32_t trackW = hi ? 4 : 2;
        const int32_t thumbW = hi ? 6 : 3;
        const int32_t trackX = cv.w - (hi ? 10 : 5);
        const int32_t trackY = topY + (hi ? 12 : 6);
        const int32_t trackH = gridH - (hi ? 24 : 12);
        cv.fillRoundRect(trackX + (thumbW - trackW) / 2, trackY, trackW, trackH, trackW * 0.5f, th.divider);
        const int32_t thumbH = std::max(hi ? 40 : 18, (trackH * rowsVis) / totalRows);
        const int32_t thumbY = trackY + ((trackH - thumbH) * firstRow) / std::max(1, totalRows - rowsVis);
        cv.fillRoundRect(trackX, thumbY, thumbW, thumbH, thumbW * 0.5f, th.accent);
    }
    (void)s;
}

void drawDocumentView(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st) {
    const bool hi = (cv.w >= 400);
    const bool dark = isDarkColor(st.screenBgArgb);
    cv.fillRect(0, topY, cv.w, botY - topY, st.screenBgArgb);
    const int32_t pad = hi ? 18 : 10;
    const int32_t cardX = pad;
    const int32_t cardY = topY + pad;
    const int32_t cardW = cv.w - pad * 2;
    const int32_t cardH = botY - topY - pad * 2;
    cv.fillRoundRect(cardX, cardY, cardW, cardH, hi ? 14.0f : 7.0f, dark ? adjustArgb(st.screenBgArgb, 18) : 0xFFFFFFFFu);
    cv.drawRoundBorder(cardX, cardY, cardW, cardH, hi ? 14.0f : 7.0f, dark ? adjustArgb(st.screenBgArgb, 42) : adjustArgb(st.screenBgArgb, -26), hi ? 2.0f : 1.0f);
    cv.fillRect(cardX + (hi ? 20 : 10), cardY + 2, cardW - (hi ? 40 : 20), hi ? 5 : 2, st.accentArgb);

    const std::string_view text = st.bodyText.empty() ? "(No content)" : std::string_view(st.bodyText);
    const int32_t textPad = hi ? 22 : 10;
    cv.drawWrappedText(
        cardX + textPad,
        cardY + textPad + (hi ? 6 : 2),
        cardW - textPad * 2,
        cardH - textPad * 2,
        text,
        st.textPrimaryArgb,
        cv.textS,
        hi ? 12 : 4
    );
}

void drawNoteEditorScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st) {
    const bool hi = (cv.w >= 400);
    const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
    const bool dark = isDarkColor(st.screenBgArgb);
    const uint32_t bg = st.screenBgArgb;
    const uint32_t primaryText = st.textPrimaryArgb;
    const uint32_t secondaryText = st.textSecondaryArgb;
    const uint32_t divCol = dark ? adjustArgb(bg, 38) : adjustArgb(bg, -26);
    const bool focusTitle = (st.heroStatus == "NOTE_EDIT_TITLE");
    const int32_t sidePad = hi ? 22 : 10;
    const int32_t maxW = cv.w - sidePad * 2;

    cv.fillRect(0, topY, cv.w, botY - topY, bg);

    // 1. Clean editable Title strip (open paper top strip, larger readable typography)
    const int32_t titleTop = topY + (hi ? 12 : 6);
    const int32_t titleH = hi ? 66 : 26;
    const std::string titleWithCursor = (focusTitle && !st.heroValue.empty()) ? (st.heroValue + "|") : st.heroValue;
    const std::string_view titleTxt = titleWithCursor.empty() ? std::string_view("Untitled") : std::string_view(titleWithCursor);
    const uint32_t titleCol = st.heroValue.empty() ? secondaryText : primaryText;
    const int32_t prefTitleSc = (hi && hasTtf) ? 4 : cv.textS;
    const int32_t tSc = cv.pickFittingScale(titleTxt, maxW, prefTitleSc, hi ? 2 : 1);
    const int32_t tY = titleTop + (titleH - 7 * tSc) / 2;
    if (focusTitle && st.heroValue.empty()) {
        const int32_t caretH = hasTtf ? Canvas::ttfPixelHeight(tSc) : (7 * tSc);
        const int32_t caretY = titleTop + (titleH - caretH) / 2;
        cv.fillRect(sidePad, caretY, hi ? 3 : 1, caretH, st.accentArgb);
        cv.drawText(sidePad + (hi ? 8 : 4), tY, titleTxt, titleCol, tSc, maxW - (hi ? 8 : 4));
    } else {
        cv.drawText(sidePad, tY, titleTxt, titleCol, tSc, maxW);
    }
    if (focusTitle) {
        cv.fillRect(sidePad, titleTop + titleH - (hi ? 3 : 1), maxW, hi ? 3 : 1, st.accentArgb);
    } else {
        cv.fillRect(sidePad, titleTop + titleH - 1, maxW, 1, divCol);
    }

    // 2. Clean open Body area with larger readable text (no extra pills or borders)
    const int32_t bodyTop = titleTop + titleH + (hi ? 18 : 8);
    const int32_t footerH = hi ? 48 : 18;
    const int32_t bodyMaxH = std::max(24, (botY - footerH) - bodyTop);
    const int32_t bodySc = (hi && hasTtf) ? 4 : (hi ? cv.textS : 2);
    const int32_t lineGap = hi ? 12 : 4;
    if (st.bodyText.empty()) {
        if (!focusTitle) {
            const int32_t caretH = hasTtf ? Canvas::ttfPixelHeight(bodySc) : (7 * bodySc);
            cv.fillRect(sidePad, bodyTop, hi ? 3 : 1, caretH, st.accentArgb);
            cv.drawText(sidePad + (hi ? 8 : 4), bodyTop, "Write a note...", secondaryText, bodySc, maxW - (hi ? 8 : 4));
        } else {
            cv.drawText(sidePad, bodyTop, "Write a note...", secondaryText, bodySc, maxW);
        }
    } else {
        const std::string bodyDisplay = focusTitle ? st.bodyText : (st.bodyText + "|");
        // Auto-fit tail lines when long so the text being typed stays visible on screen
        const int32_t lineH = 7 * bodySc + lineGap + (hasTtf ? (bodySc <= 2 ? 4 : 6) : 0);
        const int32_t maxLines = std::max(1, bodyMaxH / std::max(1, lineH));
        size_t startPos = 0;
        {
            std::vector<size_t> lineStarts;
            lineStarts.push_back(0);
            size_t pos = 0;
            while (pos < bodyDisplay.size()) {
                if (bodyDisplay[pos] == '\n') {
                    ++pos;
                    lineStarts.push_back(pos);
                    continue;
                }
                const size_t nl = bodyDisplay.find('\n', pos);
                const size_t paraEnd = (nl == std::string::npos) ? bodyDisplay.size() : nl;
                const std::string_view para(bodyDisplay.data() + pos, paraEnd - pos);
                size_t p = 0;
                while (p < para.size()) {
                    while (p < para.size() && para[p] == ' ') ++p;
                    if (p >= para.size()) break;
                    size_t scan = p;
                    size_t bestEnd = p;
                    size_t lastSpace = std::string_view::npos;
                    while (scan < para.size()) {
                        const size_t prev = scan;
                        const uint32_t cp = NokiaFontEngine::decodeUtf8(para, scan);
                        if (cv.textWidth(para.substr(p, scan - p), bodySc) > maxW) {
                            bestEnd = (lastSpace != std::string_view::npos && lastSpace > p) ? lastSpace : ((prev > p) ? prev : scan);
                            break;
                        }
                        if (cp == ' ') lastSpace = prev;
                        bestEnd = scan;
                    }
                    p = bestEnd;
                    if (p < para.size() || nl != std::string::npos) {
                        lineStarts.push_back(pos + p);
                    }
                }
                pos = paraEnd;
            }
            if (static_cast<int32_t>(lineStarts.size()) > maxLines) {
                startPos = lineStarts[lineStarts.size() - static_cast<size_t>(maxLines)];
            }
        }
        cv.drawWrappedText(
            sidePad,
            bodyTop,
            maxW,
            bodyMaxH,
            std::string_view(bodyDisplay).substr(startPos),
            primaryText,
            bodySc,
            lineGap
        );
    }

    // 3. Minimal bottom-right Body character count only (no box/pill/extra UI)
    if (!st.heroSub.empty()) {
        const int32_t cSc = (hi && hasTtf) ? 3 : (hi ? 2 : 1);
        cv.drawRightText(cv.w - sidePad, botY - (hi ? 38 : 14), st.heroSub, secondaryText, cSc, maxW);
    }
}

void drawOverlays(const Canvas& cv, int32_t softY, const NokiaUiEngine& engine, const NokiaFbRenderState& st, const NokiaUiSoftkeys& sk) {
    (void)softY;
    const auto ov = engine.activeOverlay();
    if (ov == NokiaUiOverlayType::NONE) return;
    const bool hi = (cv.w >= 400);
    const ThemeTokens th = deriveThemeTokens(st);

    // Full-screen dark scrim behind Android-style bottom sheets
    cv.fillDimRect(0, 0, cv.w, cv.h, 0xFF000000u, 138);

    const float rad = hi ? 34.0f : 18.0f;
    const int32_t radI = hi ? 34 : 18;
    const int32_t gripTop = hi ? 16 : 8;
    const int32_t gripW = hi ? 72 : 36;
    const int32_t gripH = hi ? 8 : 4;
    const int32_t divH = hi ? 2 : 1;
    const int32_t keysBarH = hi ? 64 : 30;

    if (ov == NokiaUiOverlayType::CONTEXT_MENU) {
        const int32_t rawCount = !st.contextLabels.empty() ? static_cast<int32_t>(st.contextLabels.size()) : engine.contextMenuCount();
        const int32_t count = std::max(1, rawCount);
        const int32_t sel = std::clamp(engine.contextMenuIndex(), 0, count - 1);
        const int32_t maxVis = std::min(5, count);
        const int32_t gripGap = hi ? 16 : 8;
        const int32_t rowH = hi ? 64 : 24;
        const int32_t rowsBottomGap = hi ? 10 : 4;
        const int32_t sheetH = gripTop + gripH + gripGap + maxVis * rowH + rowsBottomGap + divH + keysBarH;
        const int32_t sheetY = std::max(hi ? 54 : 24, cv.h - sheetH);

        // Full-width rounded-top bottom sheet anchored flush at cv.h
        cv.fillRoundRect(0, sheetY, cv.w, radI * 2, rad, th.sheetBg);
        if (sheetY + radI < cv.h) {
            cv.fillRect(0, sheetY + radI, cv.w, cv.h - (sheetY + radI), th.sheetBg);
        }
        // Centered grip handle
        cv.fillRoundRect((cv.w - gripW) / 2, sheetY + gripTop, gripW, gripH, static_cast<float>(gripH) * 0.5f, th.grip);

        int32_t first = 0;
        if (sel >= maxVis) first = sel - maxVis + 1;
        const bool hasScroll = count > maxVis;
        const int32_t listStartY = sheetY + gripTop + gripH + gripGap;
        const int32_t padX = hi ? 16 : 8;
        const int32_t rightPad = hi ? (hasScroll ? 24 : 16) : (hasScroll ? 12 : 8);
        const int32_t maxTW = std::max(40, cv.w - padX * 2 - rightPad);

        int32_t menuSc = cv.textS;
        for (int32_t slot = 0; slot < maxVis && (first + slot) < count; ++slot) {
            const int32_t idx = first + slot;
            const std::string label = (static_cast<size_t>(idx) < st.contextLabels.size())
                ? st.contextLabels[static_cast<size_t>(idx)]
                : ("Option " + std::to_string(idx + 1));
            menuSc = std::min(menuSc, cv.pickFittingScale(label, maxTW, cv.textS, cv.subTextS));
        }
        const int32_t mGlyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(menuSc) : (7 * menuSc);
        const bool fauxBold = !NokiaFontEngine::instance().hasAnyFontLoaded();

        for (int32_t slot = 0; slot < maxVis && (first + slot) < count; ++slot) {
            const int32_t idx = first + slot;
            const int32_t ry = listStartY + slot * rowH;
            const bool focused = (idx == sel);
            const bool isLastVisible = (slot + 1 >= maxVis || idx + 1 >= count);
            if (focused) {
                const int32_t rrw = cv.w - padX - rightPad;
                cv.fillRoundRect(padX, ry + (hi ? 3 : 1), rrw, rowH - (hi ? 6 : 2), hi ? 16.0f : 8.0f, th.focusBg);
                cv.drawRoundBorder(padX, ry + (hi ? 3 : 1), rrw, rowH - (hi ? 6 : 2), hi ? 16.0f : 8.0f, th.focusBorder, hi ? 1.2f : 0.8f);
            } else if (!isLastVisible && idx != sel - 1) {
                cv.fillRect(padX + (hi ? 10 : 5), ry + rowH - 1, cv.w - padX * 2 - rightPad, 1, th.divider);
            }
            const std::string label = (static_cast<size_t>(idx) < st.contextLabels.size())
                ? st.contextLabels[static_cast<size_t>(idx)]
                : ("Option " + std::to_string(idx + 1));
            const uint32_t rowTxtCol = focused ? th.focusText : th.textPrimary;
            const int32_t ty = ry + (rowH - mGlyphH) / 2;
            if (cv.isRtl) {
                cv.drawRightText(cv.w - rightPad - (hi ? 16 : 8), ty, label, rowTxtCol, menuSc, maxTW);
                if (focused && fauxBold) cv.drawRightText(cv.w - rightPad - (hi ? 17 : 9), ty, label, rowTxtCol, menuSc, maxTW);
            } else {
                cv.drawText(padX + (hi ? 16 : 8), ty, label, rowTxtCol, menuSc, maxTW);
                if (focused && fauxBold) cv.drawText(padX + (hi ? 17 : 9), ty, label, rowTxtCol, menuSc, maxTW);
            }
        }
        if (hasScroll) {
            const int32_t trackX = cv.w - (hi ? 12 : 6);
            const int32_t trackY = listStartY + (hi ? 6 : 3);
            const int32_t trackH = maxVis * rowH - (hi ? 12 : 6);
            cv.fillRoundRect(trackX, trackY, hi ? 5 : 2, trackH, 2.0f, th.divider);
            const int32_t thumbH = std::max(hi ? 28 : 12, (trackH * maxVis) / count);
            const int32_t thumbY = trackY + ((trackH - thumbH) * first) / std::max(1, count - maxVis);
            cv.fillRoundRect(trackX, thumbY, hi ? 5 : 2, thumbH, 2.0f, th.accent);
        }

        // Integrated flat softkey footer (Select / Cancel)
        drawSheetSoftkeyFooter(cv, cv.h - keysBarH - divH, divH, keysBarH, th, sk);
        return;
    }

    if (ov == NokiaUiOverlayType::DIALOG) {
        const std::string title = engine.dialogTitle().empty() ? "Confirm" : engine.dialogTitle();
        const std::string msg = !st.dialogMessage.empty()
            ? st.dialogMessage
            : (engine.isDialogConfirmOnRight() ? "Unsaved changes may be lost." : "Press softkey to confirm.");

        const int32_t padX = hi ? 24 : 12;
        const int32_t textW = std::max(40, cv.w - padX * 2);
        const int32_t gripGap = hi ? 24 : 12;

        const int32_t titleSc = cv.pickFittingScale(title, textW, hi ? 4 : 2, hi ? 2 : 1);
        const int32_t titleH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(titleSc) : (7 * titleSc);
        const int32_t titleMsgGap = hi ? 12 : 6;

        const int32_t msgSc = hi ? 3 : 1;
        const int32_t msgLineGap = hi ? 10 : 4;
        const int32_t msgGlyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(msgSc) : (7 * msgSc);
        const int32_t msgLineH = msgGlyphH + msgLineGap;

        // Real UTF-8 word wrapping so every line of the subtitle centers cleanly
        std::vector<std::string_view> lines;
        {
            size_t pos = 0;
            while (pos < msg.size()) {
                if (msg[pos] == '\n') {
                    lines.emplace_back();
                    ++pos;
                    continue;
                }
                const size_t nl = msg.find('\n', pos);
                const size_t paraEnd = (nl == std::string::npos) ? msg.size() : nl;
                const std::string_view para(msg.data() + pos, paraEnd - pos);
                size_t p = 0;
                while (p < para.size()) {
                    while (p < para.size() && para[p] == ' ') ++p;
                    if (p >= para.size()) break;
                    size_t scan = p;
                    size_t bestEnd = p;
                    size_t lastSpace = std::string_view::npos;
                    while (scan < para.size()) {
                        const size_t prev = scan;
                        const uint32_t cp = NokiaFontEngine::decodeUtf8(para, scan);
                        if (cv.textWidth(para.substr(p, scan - p), msgSc) > textW) {
                            bestEnd = (lastSpace != std::string_view::npos && lastSpace > p) ? lastSpace : ((prev > p) ? prev : scan);
                            break;
                        }
                        if (cp == ' ') lastSpace = prev;
                        bestEnd = scan;
                    }
                    lines.push_back(para.substr(p, bestEnd - p));
                    p = bestEnd;
                }
                pos = (nl == std::string::npos) ? msg.size() : (nl + 1);
            }
        }
        if (lines.empty()) lines.emplace_back();

        const int32_t msgBottomGap = hi ? 32 : 16;
        const int32_t maxMsgLines = std::max(
            1,
            (cv.h - (hi ? 96 : 44) - (gripTop + gripH + gripGap + titleH + titleMsgGap + msgBottomGap + divH + keysBarH)) /
                std::max(1, msgLineH)
        );
        const int32_t drawLines = std::min(static_cast<int32_t>(lines.size()), maxMsgLines);
        const int32_t msgBlockH = drawLines * msgLineH - msgLineGap;

        const int32_t sheetH = gripTop + gripH + gripGap + titleH + titleMsgGap + msgBlockH + msgBottomGap + divH + keysBarH;
        const int32_t sheetY = std::max(hi ? 64 : 28, cv.h - sheetH);

        // Rounded top corners + crisp flat bottom edge anchored at cv.h
        cv.fillRoundRect(0, sheetY, cv.w, radI * 2, rad, th.sheetBg);
        if (sheetY + radI < cv.h) {
            cv.fillRect(0, sheetY + radI, cv.w, cv.h - (sheetY + radI), th.sheetBg);
        }

        // Centered grip handle
        cv.fillRoundRect((cv.w - gripW) / 2, sheetY + gripTop, gripW, gripH, static_cast<float>(gripH) * 0.5f, th.grip);

        // Centered bold-feel title
        int32_t curY = sheetY + gripTop + gripH + gripGap;
        cv.drawCenteredText(cv.w / 2, curY, title, th.textPrimary, titleSc, textW);
        if (!NokiaFontEngine::instance().hasAnyFontLoaded()) {
            cv.drawCenteredText(cv.w / 2 + 1, curY, title, th.textPrimary, titleSc, textW);
        }
        curY += titleH + titleMsgGap;

        // Centered wrapped subtitle message
        for (int32_t i = 0; i < drawLines; ++i) {
            if (!lines[static_cast<size_t>(i)].empty()) {
                cv.drawCenteredText(cv.w / 2, curY, lines[static_cast<size_t>(i)], th.textSecondary, msgSc, textW);
            }
            curY += msgLineH;
        }

        // Thin divider + borderless softkey labels pinned to left/right edges (zero button shapes)
        drawSheetSoftkeyFooter(cv, cv.h - keysBarH - divH, divH, keysBarH, th, sk);
    }
}

void drawHeroScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st, int32_t activeSel) {
    const bool hi = (cv.w >= 400);
    const bool isCallHero = st.heroDarkSurface && (
        st.heroStatus == "INCOMING" ||
        st.heroStatus == "DIALLING" ||
        st.heroStatus == "CONNECTED" ||
        st.heroStatus == "ON HOLD" ||
        st.heroStatus == "CONFERENCE" ||
        st.heroStatus == "CONF HELD" ||
        st.heroStatus == "ENDED"
    );
    if (isCallHero) {
        const int32_t totalH = std::max(1, botY - topY);
        const uint32_t callTop = lerpArgb(st.headerArgb, adjustArgb(st.headerArgb, -44), 1, 3);
        const uint32_t callBot = lerpArgb(adjustArgb(st.headerArgb, -68), 0xFF030711u, 1, 2);
        const uint32_t avatarBg = lerpArgb(st.accentArgb, 0xFFFFFFFFu, 1, 6);
        const uint32_t subCol = lerpArgb(0xFFFFFFFFu, st.accentArgb, 1, 5);
        const uint32_t flagCol = lerpArgb(0xFFFFFFFFu, st.accentArgb, 1, 3);
        const uint32_t holdCol = lerpArgb(st.accentArgb, 0xFFFFD54Fu, 1, 2);
        cv.fillGradientV(0, topY, cv.w, totalH, callTop, callBot);

        std::string timerText;
        std::string dtmfText;
        std::string simText;
        bool muted = false;
        bool speaker = false;
        const size_t pairCount = std::min(st.rowLabels.size(), st.rowValues.size());
        for (size_t i = 0; i < pairCount; ++i) {
            if (st.rowLabels[i] == "Time") timerText = st.rowValues[i];
            else if (st.rowLabels[i] == "DTMF") dtmfText = st.rowValues[i];
            else if (st.rowLabels[i] == "SIM") simText = st.rowValues[i];
            else if (st.rowLabels[i] == "Mic" && st.rowValues[i] == "Muted") muted = true;
            else if (st.rowLabels[i] == "Audio" && st.rowValues[i] == "Loudspeaker") speaker = true;
        }

        std::string initial = "C";
        for (char ch : st.heroValue) {
            if (ch != ' ' && ch != '\t') {
                initial = std::string(1, static_cast<char>(std::toupper(static_cast<unsigned char>(ch))));
                break;
            }
        }

        const bool hasDtmf = !dtmfText.empty();
        const int32_t maxW = cv.w - (hi ? 32 : 14);
        int32_t curY = topY + (hi ? 24 : 10);
        if (!hasDtmf) {
            const int32_t avSize = hi ? 132 : 60;
            const int32_t avX = (cv.w - avSize) / 2;
            const int32_t avY = topY + std::max(hi ? 24 : 10, (totalH - (hi ? 336 : 164)) / 2);
            cv.fillRoundRect(avX, avY, avSize, avSize, hi ? 10.0f : 5.0f, avatarBg);
            const int32_t avSc = hi ? 10 : 5;
            cv.drawCenteredText(cv.w / 2, avY + (avSize - 7 * avSc) / 2, initial, 0xFFFFFFFFu, avSc, avSize - 8);
            curY = avY + avSize + (hi ? 24 : 11);
        } else {
            curY = topY + std::max(hi ? 34 : 14, (totalH - (hi ? 240 : 120)) / 2);
        }

        if (!st.heroValue.empty()) {
            const int32_t nameSc = cv.pickFittingScale(st.heroValue, maxW, hasDtmf ? (hi ? 5 : 2) : (hi ? 6 : 3), hi ? 2 : 1);
            cv.drawCenteredText(cv.w / 2, curY, st.heroValue, 0xFFFFFFFFu, nameSc, maxW);
            curY += 7 * nameSc + (hasDtmf ? (hi ? 12 : 6) : (hi ? 16 : 8));
        }

        if (!st.heroSub.empty()) {
            const int32_t subSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 3 : 1, 1);
            cv.drawCenteredText(cv.w / 2, curY, st.heroSub, subCol, subSc, maxW);
            curY += 7 * subSc + (hasDtmf ? (hi ? 12 : 6) : (hi ? 18 : 9));
        }

        std::string statusLine;
        if (st.heroStatus == "INCOMING") statusLine = "Incoming call";
        else if (st.heroStatus == "DIALLING") statusLine = "Calling...";
        else if (st.heroStatus == "ON HOLD") statusLine = timerText.empty() ? "On hold" : ("On hold - " + timerText);
        else if (st.heroStatus == "CONFERENCE") statusLine = timerText.empty() ? "Conference" : ("Conference - " + timerText);
        else if (st.heroStatus == "CONF HELD") statusLine = "Conference on hold";
        else if (st.heroStatus == "ENDED") statusLine = timerText.empty() ? "Call ended" : ("Call ended, " + timerText);
        else statusLine = timerText.empty() ? "Connected" : timerText;

        const uint32_t statusColor = (st.heroStatus == "ON HOLD" || st.heroStatus == "CONF HELD") ? holdCol : 0xFFFFFFFFu;
        const int32_t stSc = cv.pickFittingScale(statusLine, maxW, hi ? 3 : 1, 1);
        cv.drawCenteredText(cv.w / 2, curY, statusLine, statusColor, stSc, maxW);
        curY += 7 * stSc + (hasDtmf ? (hi ? 20 : 10) : (hi ? 16 : 8));

        if (hasDtmf) {
            const int32_t curW = hi ? 3 : 2;
            const int32_t curGap = hi ? 4 : 2;
            const int32_t dMaxW = maxW - curW - curGap - 2;
            const int32_t dSc = cv.pickFittingScale(dtmfText, dMaxW, hi ? 6 : 3, 1);
            const std::string drawnDtmf = cv.clipText(dtmfText, dMaxW, dSc);
            const int32_t tw = cv.textWidth(drawnDtmf, dSc);
            const int32_t tx = cv.w / 2 - tw / 2;
            cv.drawText(tx, curY, drawnDtmf, 0xFFFFFFFFu, dSc, 0);
            const int32_t caretX = cv.isRtl ? (tx - curGap - curW) : (tx + tw + curGap);
            const int32_t caretH = std::max(7 * dSc, hi ? 24 : 10);
            cv.fillRect(caretX, curY, curW, caretH, holdCol);
            curY += 7 * dSc + (hi ? 16 : 8);
        }

        std::string flags;
        if (muted && speaker) flags = "Mic muted, Loudspeaker on";
        else if (muted) flags = "Mic muted";
        else if (speaker) flags = "Loudspeaker on";
        if (!flags.empty()) {
            const int32_t fSc = cv.pickFittingScale(flags, maxW, hi ? 2 : 1, 1);
            cv.drawCenteredText(cv.w / 2, curY, flags, flagCol, fSc, maxW);
            curY += 7 * fSc + (hi ? 12 : 5);
        }

        if (!simText.empty()) {
            const int32_t simSc = hi ? 2 : 1;
            cv.drawCenteredText(cv.w / 2, botY - (hi ? 34 : 16), simText, flagCol, simSc, maxW);
        }
        return;
    }

    if (st.heroStatus == "DIALER") {
        const int32_t totalH = std::max(1, botY - topY);
        cv.fillRect(0, topY, cv.w, totalH, st.screenBgArgb);

        const int32_t maxW = cv.w - (hi ? 24 : 10);
        const int32_t curW = hi ? 3 : 2;
        const int32_t curGap = hi ? 4 : 2;
        const int32_t availNumW = maxW - curW - curGap - (hi ? 4 : 2);
        const int32_t numCenterY = topY + (totalH * 42) / 100;

        if (st.heroValue.empty()) {
            const int32_t caretH = hi ? 42 : 18;
            cv.fillRect((cv.w - curW) / 2, numCenterY - caretH / 2, curW, caretH, st.accentArgb);
            return;
        }

        const int32_t prefSc = hi ? 7 : 3;
        const int32_t numSc = cv.pickFittingScale(st.heroValue, availNumW, prefSc, 1);
        const std::string drawnNum = cv.clipText(st.heroValue, availNumW, numSc);
        const int32_t tw = cv.textWidth(drawnNum, numSc);
        const int32_t numH = 7 * numSc;
        const int32_t numY = numCenterY - numH / 2;
        const int32_t numX = (cv.w - tw) / 2;
        cv.drawText(numX, numY, drawnNum, st.textPrimaryArgb, numSc, 0);

        const int32_t caretX = cv.isRtl ? (numX - curGap - curW) : (numX + tw + curGap);
        const int32_t caretH = std::max(numH, hi ? 24 : 10);
        cv.fillRect(caretX, numY, curW, caretH, st.accentArgb);

        if (!st.heroSub.empty()) {
            const int32_t subSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 3 : 1, 1);
            cv.drawCenteredText(cv.w / 2, numY + numH + (hi ? 20 : 8), st.heroSub, st.textSecondaryArgb, subSc, maxW);
        }
        return;
    }

    if (st.heroStatus == "ALARM_RINGING") {
        const bool dark = isDarkColor(st.screenBgArgb);
        const uint32_t bgCol = dark ? st.screenBgArgb : 0xFFFFFFFFu;
        const uint32_t fgCol = dark ? 0xFFFFFFFFu : 0xFF17223Bu;
        const uint32_t subCol = dark ? 0xFFB8CCE6u : 0xFF4A5570u;
        const int32_t totalH = std::max(1, botY - topY);
        cv.fillRect(0, topY, cv.w, totalH, bgCol);

        // Split "06:30 AM" into time part + period part
        std::string timePart = st.heroValue;
        std::string ampmPart;
        const size_t sp = timePart.find(' ');
        if (sp != std::string::npos) {
            ampmPart = timePart.substr(sp + 1);
            timePart = timePart.substr(0, sp);
        }
        const int32_t maxW = cv.w - (hi ? 32 : 14);
        const int32_t timeSc = cv.pickFittingScale(timePart, ampmPart.empty() ? maxW : (maxW * 3) / 4, hi ? 10 : 4, hi ? 3 : 2);
        const int32_t amSc = std::max(1, timeSc / 2);
        const int32_t tW = cv.textWidth(timePart, timeSc);
        const int32_t gap = ampmPart.empty() ? 0 : (hi ? 10 : 4);
        const int32_t aW = ampmPart.empty() ? 0 : cv.textWidth(ampmPart, amSc);
        const int32_t groupW = tW + gap + aW;
        const int32_t startX = (cv.w - groupW) / 2;
        const int32_t centerY = topY + totalH / 2 - (hi ? 18 : 8);
        const int32_t tH = 7 * timeSc;
        const int32_t aH = 7 * amSc;
        cv.drawText(startX, centerY - tH / 2, timePart, fgCol, timeSc, tW + 4);
        if (!ampmPart.empty()) {
            cv.drawText(startX + tW + gap, centerY + tH / 2 - aH - (hi ? 4 : 1), ampmPart, fgCol, amSc, aW + 4);
        }
        if (!st.heroSub.empty()) {
            const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 4 : 2, 1);
            cv.drawCenteredText(cv.w / 2, centerY + tH / 2 + (hi ? 24 : 10), st.heroSub, subCol, sSc, maxW);
        }
        return;
    }

    if (st.heroStatus == "ALARM_LIST") {
        const ThemeTokens th = deriveThemeTokens(st);
        const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
        const int32_t totalH = std::max(1, botY - topY);
        cv.fillRect(0, topY, cv.w, totalH, th.surfaceBg);

        const int32_t count = static_cast<int32_t>(st.rowLabels.size());
        if (count <= 0) return;
        const bool isOnlyNew = (count == 1 && (st.rowSubtitles.empty() || st.rowSubtitles[0].empty()));
        const int32_t padX = hi ? 12 : 6;
        const int32_t padY = hi ? 8 : 4;
        const int32_t rowH = isOnlyNew ? (hi ? 104 : 46) : (hi ? 88 : 40);
        const int32_t sel = std::clamp(st.selectedIndex, 0, count - 1);
        const int32_t vis = std::max(1, (totalH - padY * 2) / rowH);
        const int32_t first = std::clamp(sel - vis / 2, 0, std::max(0, count - vis));
        const int32_t prefTitleSc = (hi && hasTtf) ? 4 : cv.textS;
        const int32_t subSc = (hi && hasTtf) ? 3 : (hi ? 2 : 1);
        const int32_t valSc = (hi && hasTtf) ? cv.textS : cv.subTextS;
        const float radius = hi ? 18.0f : 8.0f;

        for (int32_t i = first; i < count && (i - first) < vis; ++i) {
            const int32_t ry = topY + padY + (i - first) * rowH;
            const int32_t rw = cv.w - padX * 2;
            const bool isSel = (i == sel);
            if (isSel) {
                cv.fillRoundRect(padX, ry + (hi ? 4 : 1), rw, rowH - (hi ? 8 : 2), radius, th.focusBg);
                cv.drawRoundBorder(padX, ry + (hi ? 4 : 1), rw, rowH - (hi ? 8 : 2), radius, th.focusBorder, hi ? 1.2f : 0.8f);
            } else if (i + 1 < count && (i - first) + 1 < vis && i != sel - 1) {
                cv.fillRect(padX + (hi ? 10 : 5), ry + rowH - 1, rw - (hi ? 20 : 10), 1, th.divider);
            }
            const int32_t innerX = padX + (hi ? 18 : 8);
            const std::string& lbl = st.rowLabels[static_cast<size_t>(i)];
            const std::string sub = (static_cast<size_t>(i) < st.rowSubtitles.size()) ? st.rowSubtitles[static_cast<size_t>(i)] : "";
            const std::string val = (static_cast<size_t>(i) < st.rowValues.size()) ? st.rowValues[static_cast<size_t>(i)] : "";
            const uint32_t txtCol = isSel ? th.focusText : th.textPrimary;
            const uint32_t subCol = isSel ? th.focusSub : th.textSecondary;
            const uint32_t valCol = (val == "On") ? th.accent : th.textSecondary;
            const int32_t valW = val.empty() ? 0 : cv.textWidth(val, valSc);
            const int32_t availLeft = rw - (hi ? 36 : 16) - (valW > 0 ? valW + (hi ? 12 : 6) : 0);

            if (sub.empty()) {
                const int32_t newPrefSc = isOnlyNew ? (hi ? (hasTtf ? 5 : 4) : 2) : prefTitleSc;
                const int32_t lSc = cv.pickFittingScale(lbl, availLeft, newPrefSc, cv.subTextS);
                const int32_t lgH = hasTtf ? Canvas::ttfPixelHeight(lSc) : (7 * lSc);
                if (isOnlyNew) {
                    cv.drawCenteredText(cv.w / 2, ry + (rowH - lgH) / 2, lbl, txtCol, lSc, availLeft);
                } else {
                    cv.drawText(innerX, ry + (rowH - lgH) / 2, lbl, txtCol, lSc, availLeft);
                }
            } else {
                const int32_t lSc = cv.pickFittingScale(lbl, availLeft, prefTitleSc, cv.subTextS);
                const int32_t lgH = hasTtf ? Canvas::ttfPixelHeight(lSc) : (7 * lSc);
                const int32_t sgH = hasTtf ? Canvas::ttfPixelHeight(subSc) : (7 * subSc);
                const int32_t gap = hi ? 4 : 2;
                const int32_t blockH = lgH + gap + sgH;
                const int32_t lY = ry + (rowH - blockH) / 2;
                cv.drawText(innerX, lY, lbl, txtCol, lSc, availLeft);
                cv.drawText(innerX, lY + lgH + gap, sub, subCol, subSc, availLeft);
            }
            if (!val.empty()) {
                const int32_t vgH = hasTtf ? Canvas::ttfPixelHeight(valSc) : (7 * valSc);
                cv.drawRightText(padX + rw - (hi ? 18 : 8), ry + (rowH - vgH) / 2, val, valCol, valSc, valW + 8);
            }
        }
        return;
    }

    if (st.heroStatus == "ALARM_SET_TIME") {
        const ThemeTokens th = deriveThemeTokens(st);
        const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
        const int32_t totalH = std::max(1, botY - topY);
        cv.fillRect(0, topY, cv.w, totalH, th.surfaceBg);

        const std::string hh = st.heroValue.empty() ? "06" : st.heroValue;
        const std::string mm = st.heroSub.empty() ? "30" : st.heroSub;
        const std::string ap = st.bodyText.empty() ? "AM" : st.bodyText;
        const int32_t seg = std::clamp(st.selectedIndex, 0, 2);

        const int32_t maxGroupW = cv.w - (hi ? 20 : 8);
        const int32_t padSegX = hi ? 14 : 6;
        const int32_t padSegY = hi ? 16 : 6;
        const int32_t gap = hi ? 8 : 3;
        const int32_t gapAp = hi ? 10 : 4;
        int32_t bigSc = hi ? 12 : 5;
        while (bigSc > 2) {
            const int32_t wSum = cv.textWidth(hh, bigSc) + padSegX * 2
                + gap + cv.textWidth(":", bigSc) + gap
                + cv.textWidth(mm, bigSc) + padSegX * 2
                + gapAp + cv.textWidth(ap, bigSc) + padSegX * 2;
            if (wSum <= maxGroupW) break;
            --bigSc;
        }
        const int32_t glyphH = hasTtf ? Canvas::ttfPixelHeight(bigSc) : (7 * bigSc);
        const int32_t hhW = cv.textWidth(hh, bigSc);
        const int32_t mmW = cv.textWidth(mm, bigSc);
        const int32_t colW = cv.textWidth(":", bigSc);
        const int32_t apW = cv.textWidth(ap, bigSc);
        const int32_t boxH = glyphH + padSegY * 2;
        const int32_t hhBoxW = hhW + padSegX * 2;
        const int32_t mmBoxW = mmW + padSegX * 2;
        const int32_t apBoxW = apW + padSegX * 2;
        const int32_t totalW = hhBoxW + gap + colW + gap + mmBoxW + gapAp + apBoxW;
        int32_t x = (cv.w - totalW) / 2;
        const int32_t cy = topY + totalH / 2;
        const float r = hi ? 18.0f : 8.0f;

        if (seg == 0) {
            cv.fillRoundRect(x, cy - boxH / 2, hhBoxW, boxH, r, th.focusBg);
            cv.drawRoundBorder(x, cy - boxH / 2, hhBoxW, boxH, r, th.focusBorder, hi ? 1.5f : 1.0f);
        }
        cv.drawText(x + padSegX, cy - glyphH / 2, hh, seg == 0 ? th.focusText : th.textPrimary, bigSc, hhW + 6);
        x += hhBoxW + gap;

        cv.drawText(x, cy - glyphH / 2, ":", th.textPrimary, bigSc, colW + 4);
        x += colW + gap;

        if (seg == 1) {
            cv.fillRoundRect(x, cy - boxH / 2, mmBoxW, boxH, r, th.focusBg);
            cv.drawRoundBorder(x, cy - boxH / 2, mmBoxW, boxH, r, th.focusBorder, hi ? 1.5f : 1.0f);
        }
        cv.drawText(x + padSegX, cy - glyphH / 2, mm, seg == 1 ? th.focusText : th.textPrimary, bigSc, mmW + 6);
        x += mmBoxW + gapAp;

        // AM/PM matches exact same scale & box height as hour and minute
        if (seg == 2) {
            cv.fillRoundRect(x, cy - boxH / 2, apBoxW, boxH, r, th.focusBg);
            cv.drawRoundBorder(x, cy - boxH / 2, apBoxW, boxH, r, th.focusBorder, hi ? 1.5f : 1.0f);
        }
        cv.drawText(x + padSegX, cy - glyphH / 2, ap, seg == 2 ? th.focusText : th.textPrimary, bigSc, apW + 6);
        return;
    }

    if (st.heroStatus == "ALARM_REPEAT") {
        const ThemeTokens th = deriveThemeTokens(st);
        const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
        const int32_t totalH = std::max(1, botY - topY);
        cv.fillRect(0, topY, cv.w, totalH, th.surfaceBg);

        const int32_t mask = (st.heroBars & 0x7F);
        const int32_t rowSel = std::clamp(st.selectedIndex, 0, 2);
        const int32_t dayFocus = std::clamp(st.heroProgress, 0, 6);
        const int32_t padX = hi ? 12 : 6;
        const int32_t padY = hi ? 10 : 5;
        const int32_t rowW = cv.w - padX * 2;
        const int32_t rowH = hi ? 80 : 34;
        const float radius = hi ? 18.0f : 8.0f;
        const int32_t prefTitleSc = (hi && hasTtf) ? 4 : cv.textS;
        const int32_t subSc = (hi && hasTtf) ? 3 : (hi ? 2 : 1);
        const int32_t titleGlyphH = hasTtf ? Canvas::ttfPixelHeight(prefTitleSc) : (7 * prefTitleSc);
        const int32_t dotOuter = hi ? 24 : 12;
        const int32_t dotInner = hi ? 12 : 6;

        auto drawRadioRow = [&](int32_t rowIdx, int32_t ry, const char* label, bool checked) {
            const bool focused = (rowSel == rowIdx);
            if (focused) {
                cv.fillRoundRect(padX, ry + (hi ? 4 : 1), rowW, rowH - (hi ? 8 : 2), radius, th.focusBg);
                cv.drawRoundBorder(padX, ry + (hi ? 4 : 1), rowW, rowH - (hi ? 8 : 2), radius, th.focusBorder, hi ? 1.2f : 0.8f);
            } else {
                cv.fillRect(padX + (hi ? 10 : 5), ry + rowH - 1, rowW - (hi ? 20 : 10), 1, th.divider);
            }
            const int32_t cx = padX + (hi ? 28 : 14);
            const int32_t cy = ry + rowH / 2;
            cv.drawCircleRingAA(static_cast<float>(cx), static_cast<float>(cy), dotOuter * 0.5f, hi ? 2.2f : 1.2f, checked ? th.accent : th.textSecondary);
            if (checked) {
                cv.fillRoundRect(cx - dotInner / 2, cy - dotInner / 2, dotInner, dotInner, dotInner * 0.5f, th.accent);
            }
            const int32_t tx = cx + dotOuter / 2 + (hi ? 16 : 8);
            cv.drawText(tx, ry + (rowH - titleGlyphH) / 2, label, focused ? th.focusText : th.textPrimary, prefTitleSc, rowW - (tx - padX) - (hi ? 14 : 6));
        };

        int32_t ry = topY + padY;
        drawRadioRow(0, ry, "Once", mask == 0);
        ry += rowH;
        drawRadioRow(1, ry, "Daily", mask == 0x7F);
        ry += rowH + (hi ? 10 : 4);

        // Row 2: Custom days card with 7 circular day chips (Sun..Sat)
        const bool daysFocused = (rowSel == 2);
        const int32_t daysAreaH = std::max(hi ? 156 : 74, botY - ry - padY);
        const int32_t cardH = std::min(daysAreaH, hi ? 186 : 88);
        if (daysFocused) {
            cv.fillRoundRect(padX, ry + (hi ? 4 : 1), rowW, cardH - (hi ? 8 : 2), radius, th.focusBg);
            cv.drawRoundBorder(padX, ry + (hi ? 4 : 1), rowW, cardH - (hi ? 8 : 2), radius, th.focusBorder, hi ? 1.2f : 0.8f);
        }
        const int32_t lblY = ry + (hi ? 20 : 8);
        const int32_t innerX = padX + (hi ? 18 : 8);
        cv.drawText(innerX, lblY, "Days", daysFocused ? th.focusText : th.textPrimary, prefTitleSc, rowW / 2);
        if (!st.heroSub.empty()) {
            const int32_t sH = hasTtf ? Canvas::ttfPixelHeight(subSc) : (7 * subSc);
            cv.drawRightText(padX + rowW - (hi ? 18 : 8), lblY + (titleGlyphH - sH) / 2, st.heroSub, th.textSecondary, subSc, rowW / 2);
        }

        // 7 circular day chips (filled solid accent when selected)
        static constexpr const char* kShortHi[7] = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};
        static constexpr const char* kShortLo[7] = {"Su", "Mo", "Tu", "We", "Th", "Fr", "Sa"};
        const int32_t chipPadX = hi ? 14 : 6;
        const int32_t chipGap = hi ? 6 : 2;
        const int32_t availChipsW = rowW - chipPadX * 2 - chipGap * 6;
        const int32_t diam = std::clamp(availChipsW / 7, 24, hi ? 60 : 32);
        const int32_t rowChipsW = diam * 7 + chipGap * 6;
        const int32_t startChipX = (cv.w - rowChipsW) / 2;
        const int32_t chipTopBase = lblY + titleGlyphH + (hi ? 18 : 8);
        const int32_t chipY = std::min(ry + cardH - diam - (hi ? 18 : 8), chipTopBase + std::max(0, (ry + cardH - chipTopBase - diam - (hi ? 18 : 8)) / 2));
        const float rChip = diam * 0.5f;
        const int32_t chipSc = hi ? ((diam >= 50 && hasTtf) ? 2 : 1) : 1;

        for (int32_t d = 0; d < 7; ++d) {
            const int32_t cx = startChipX + d * (diam + chipGap);
            const bool selected = ((mask & (1 << d)) != 0);
            const bool focusChip = (daysFocused && dayFocus == d);
            const float fcx = cx + rChip;
            const float fcy = chipY + rChip;
            if (selected) {
                cv.fillRoundRect(cx, chipY, diam, diam, rChip, th.accent);
            } else {
                const uint32_t offBg = th.dark ? adjustArgb(th.surfaceBg, 22) : 0xFFFFFFFFu;
                cv.fillRoundRect(cx, chipY, diam, diam, rChip, offBg);
                cv.drawCircleRingAA(fcx, fcy, rChip - (hi ? 1.0f : 0.6f), hi ? 1.6f : 1.0f, th.divider);
            }
            if (focusChip) {
                cv.drawCircleRingAA(fcx, fcy, rChip + (hi ? 2.5f : 1.2f), hi ? 2.4f : 1.2f, th.focusText);
            }
            const char* lbl = hi ? kShortHi[d] : kShortLo[d];
            const int32_t fitSc = cv.pickFittingScale(lbl, diam - (hi ? 6 : 2), chipSc, 1);
            const int32_t fgH = hasTtf ? Canvas::ttfPixelHeight(fitSc) : (7 * fitSc);
            cv.drawCenteredText(cx + diam / 2, chipY + (diam - fgH) / 2, lbl, selected ? 0xFFFFFFFFu : th.textPrimary, fitSc, diam - 2);
        }
        return;
    }

    if (st.heroStatus == "ALARM_SETTINGS") {
        const ThemeTokens th = deriveThemeTokens(st);
        const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
        const int32_t totalH = std::max(1, botY - topY);
        cv.fillRect(0, topY, cv.w, totalH, th.surfaceBg);

        const int32_t count = static_cast<int32_t>(st.rowLabels.size());
        if (count <= 0) return;
        const int32_t padX = hi ? 10 : 5;
        const int32_t padY = hi ? 6 : 3;
        const int32_t baseRowH = hi ? 84 : 38;
        const int32_t vis = std::max(1, (totalH - padY * 2) / baseRowH);
        const int32_t rowH = std::min(hi ? 92 : 42, std::max(baseRowH, (totalH - padY * 2) / std::min(count, vis)));
        const int32_t sel = std::clamp(st.selectedIndex, 0, count - 1);
        int32_t first = 0;
        if (sel >= vis) first = sel - vis + 1;
        if (first + vis > count) first = std::max(0, count - vis);
        const bool hasScroll = count > vis;
        const int32_t rightPad = hi ? (hasScroll ? 22 : 10) : (hasScroll ? 11 : 5);
        const int32_t prefTitleSc = (hi && hasTtf) ? 4 : cv.textS;
        const int32_t subSc = (hi && hasTtf) ? 3 : (hi ? 2 : 1);
        const int32_t valSc = (hi && hasTtf) ? cv.textS : cv.subTextS;
        const float radius = hi ? 18.0f : 8.0f;

        for (int32_t slot = 0; slot < vis && (first + slot) < count; ++slot) {
            const int32_t i = first + slot;
            const int32_t ry = topY + padY + slot * rowH;
            const int32_t rw = cv.w - padX - rightPad;
            const bool isSel = (i == sel);
            if (isSel) {
                cv.fillRoundRect(padX, ry + (hi ? 4 : 1), rw, rowH - (hi ? 8 : 2), radius, th.focusBg);
                cv.drawRoundBorder(padX, ry + (hi ? 4 : 1), rw, rowH - (hi ? 8 : 2), radius, th.focusBorder, hi ? 1.2f : 0.8f);
            } else if (slot + 1 < vis && i + 1 < count && i != sel - 1) {
                cv.fillRect(padX + (hi ? 10 : 5), ry + rowH - 1, rw - (hi ? 20 : 10), 1, th.divider);
            }
            const int32_t innerX = padX + (hi ? 16 : 8);
            int32_t rightX = padX + rw - (hi ? 16 : 8);
            const std::string& lbl = st.rowLabels[static_cast<size_t>(i)];
            const std::string sub = (static_cast<size_t>(i) < st.rowSubtitles.size()) ? st.rowSubtitles[static_cast<size_t>(i)] : "";
            const std::string val = (static_cast<size_t>(i) < st.rowValues.size()) ? st.rowValues[static_cast<size_t>(i)] : "";
            const uint32_t txtCol = isSel ? th.focusText : th.textPrimary;
            const uint32_t subCol = isSel ? th.focusSub : th.textSecondary;
            const uint32_t valCol = (val == "On") ? th.accent : (isSel ? th.focusText : th.textSecondary);

            // Show subtle chevron on drill-in rows: Time (0) and Repeat (1)
            if (i == 0 || i == 1) {
                const float chevSz = hi ? 16.0f : 7.0f;
                drawChevronRight(cv, static_cast<float>(rightX - (hi ? 6 : 3)), static_cast<float>(ry + rowH / 2), chevSz, isSel ? th.accent : th.chevron, hi ? 2.4f : 1.2f);
                rightX -= hi ? 22 : 10;
            }
            const int32_t availW = std::max(40, rightX - innerX);
            const int32_t volReserve = (i == 3) ? ((hi ? 20 : 9) * 5 + (hi ? 6 : 2) * 4 + (hi ? 12 : 6)) : 0;
            const int32_t valW = (i == 3 || val.empty()) ? 0 : cv.textWidth(val, valSc);
            const int32_t labelMaxW = std::max(32, availW - (i == 3 ? volReserve : (valW > 0 ? valW + (hi ? 12 : 6) : 0)));

            if (sub.empty()) {
                const int32_t lSc = cv.pickFittingScale(lbl, labelMaxW, prefTitleSc, cv.subTextS);
                const int32_t lgH = hasTtf ? Canvas::ttfPixelHeight(lSc) : (7 * lSc);
                cv.drawText(innerX, ry + (rowH - lgH) / 2, lbl, txtCol, lSc, labelMaxW);
            } else {
                const int32_t lSc = cv.pickFittingScale(lbl, labelMaxW, prefTitleSc, cv.subTextS);
                const int32_t lgH = hasTtf ? Canvas::ttfPixelHeight(lSc) : (7 * lSc);
                const int32_t sgH = hasTtf ? Canvas::ttfPixelHeight(subSc) : (7 * subSc);
                const int32_t gap = hi ? 3 : 2;
                const int32_t blockH = lgH + gap + sgH;
                const int32_t lY = ry + (rowH - blockH) / 2;
                cv.drawText(innerX, lY, lbl, txtCol, lSc, labelMaxW);
                cv.drawText(innerX, lY + lgH + gap, sub, subCol, subSc, labelMaxW);
            }

            if (i == 3) {
                // Crisp vector volume blocks: ■■■□□
                const int32_t vol = std::clamp(st.heroBars, 1, 5);
                const int32_t sq = hi ? 20 : 9;
                const int32_t sp = hi ? 6 : 2;
                const int32_t totalSqW = sq * 5 + sp * 4;
                const int32_t sx = rightX - totalSqW;
                const int32_t sy = ry + (rowH - sq) / 2;
                for (int32_t b = 0; b < 5; ++b) {
                    const int32_t bx = sx + b * (sq + sp);
                    if (b < vol) {
                        cv.fillRoundRect(bx, sy, sq, sq, hi ? 3.0f : 1.0f, th.accent);
                    } else {
                        cv.drawRoundBorder(bx, sy, sq, sq, hi ? 3.0f : 1.0f, th.textSecondary, hi ? 1.8f : 1.0f);
                    }
                }
            } else if (!val.empty()) {
                const int32_t vgH = hasTtf ? Canvas::ttfPixelHeight(valSc) : (7 * valSc);
                cv.drawRightText(rightX, ry + (rowH - vgH) / 2, val, valCol, valSc, valW + 8);
            }
        }
        if (hasScroll) {
            const int32_t trackX = cv.w - (hi ? 10 : 5);
            const int32_t trackW = hi ? 5 : 2;
            const int32_t trackTop = topY + padY + (hi ? 6 : 2);
            const int32_t trackH = std::max(16, totalH - padY * 2 - (hi ? 12 : 4));
            cv.fillRoundRect(trackX, trackTop, trackW, trackH, trackW * 0.5f, th.divider);
            const int32_t thumbH = std::max(hi ? 28 : 12, (trackH * vis) / count);
            const int32_t thumbY = trackTop + ((trackH - thumbH) * sel) / std::max(1, count - 1);
            cv.fillRoundRect(trackX, thumbY, trackW, thumbH, trackW * 0.5f, th.accent);
        }
        return;
    }

    if (st.heroStatus == "WORLD_CLOCK") {
        const bool dark = isDarkColor(st.screenBgArgb);
        const uint32_t bgCol = dark ? st.screenBgArgb : 0xFFFFFFFFu;
        const uint32_t oceanTop = dark ? 0xFF0C1E33u : 0xFFDCEEFFu;
        const uint32_t oceanBot = dark ? 0xFF091626u : 0xFFC4E0FAu;
        const uint32_t gridCol = dark ? 0xFF1F3854u : 0xFFBDD4ECu;
        const uint32_t landCol = dark ? 0xFF2E5942u : 0xFF7CB27Bu;
        const uint32_t landEdge = dark ? 0xFF4C8062u : 0xFF568B56u;
        const uint32_t fgCol = dark ? 0xFFFFFFFFu : 0xFF17223Bu;
        const uint32_t subCol = dark ? 0xFFB8CCE6u : 0xFF4A5570u;
        const uint32_t cardBg = dark ? 0xFF132238u : 0xFFF3F6FCu;

        const int32_t totalH = std::max(1, botY - topY);
        cv.fillRect(0, topY, cv.w, totalH, bgCol);

        const int32_t padX = hi ? 14 : 6;
        const int32_t mapX = padX;
        const int32_t mapY = topY + (hi ? 12 : 6);
        const int32_t mapW = cv.w - padX * 2;
        const int32_t mapH = std::clamp((totalH * 52) / 100, hi ? 160 : 84, hi ? 340 : 140);
        const float mapR = hi ? 18.0f : 8.0f;

        cv.fillRoundRect(mapX, mapY, mapW, mapH, mapR, oceanTop);
        cv.fillGradientV(mapX + 2, mapY + mapH / 2, mapW - 4, mapH / 2 - 2, oceanTop, oceanBot);
        cv.drawRoundBorder(mapX, mapY, mapW, mapH, mapR, gridCol, hi ? 2.0f : 1.0f);

        // Latitude & longitude grid lines
        for (int32_t g = 1; g <= 3; ++g) {
            const int32_t gy = mapY + (mapH * g) / 4;
            cv.fillRect(mapX + 2, gy, mapW - 4, 1, gridCol);
        }
        for (int32_t g = 1; g <= 5; ++g) {
            const int32_t gx = mapX + (mapW * g) / 6;
            cv.fillRect(gx, mapY + 2, 1, mapH - 4, gridCol);
        }

        // Stylized equirectangular continent blobs (normalized 0..1000 coordinates)
        struct Blob { int32_t cx, cy, rx, ry; };
        static constexpr Blob kLand[] = {
            // North America
            {205, 225, 92, 68}, {150, 290, 52, 46}, {245, 315, 38, 34}, {265, 380, 24, 30},
            // Greenland
            {390, 125, 42, 34},
            // South America
            {305, 510, 56, 60}, {322, 610, 38, 66}, {310, 710, 22, 52},
            // Europe
            {520, 215, 56, 42}, {550, 165, 34, 24},
            // Africa
            {535, 390, 68, 72}, {560, 500, 44, 68}, {552, 605, 28, 44},
            // Asia + India + SE Asia
            {690, 215, 130, 66}, {785, 250, 78, 56}, {650, 315, 62, 46},
            {718, 375, 30, 52}, {785, 380, 44, 52}, {825, 465, 36, 26},
            // Japan
            {885, 295, 14, 30},
            // Australia
            {875, 650, 66, 50}
        };
        for (const auto& b : kLand) {
            const float cx = static_cast<float>(mapX) + (static_cast<float>(b.cx) * static_cast<float>(mapW)) / 1000.0f;
            const float cy = static_cast<float>(mapY) + (static_cast<float>(b.cy) * static_cast<float>(mapH)) / 1000.0f;
            const float rx = std::max(2.0f, (static_cast<float>(b.rx) * static_cast<float>(mapW)) / 1000.0f);
            const float ry = std::max(2.0f, (static_cast<float>(b.ry) * static_cast<float>(mapH)) / 1000.0f);
            const int32_t x0 = std::max(mapX + 2, static_cast<int32_t>(cx - rx));
            const int32_t y0 = std::max(mapY + 2, static_cast<int32_t>(cy - ry));
            const int32_t x1 = std::min(mapX + mapW - 3, static_cast<int32_t>(cx + rx));
            const int32_t y1 = std::min(mapY + mapH - 3, static_cast<int32_t>(cy + ry));
            for (int32_t py = y0; py <= y1; ++py) {
                const float ny = (static_cast<float>(py) - cy) / ry;
                const float ny2 = ny * ny;
                for (int32_t px = x0; px <= x1; ++px) {
                    const float nx = (static_cast<float>(px) - cx) / rx;
                    const float d2 = nx * nx + ny2;
                    if (d2 <= 1.0f) {
                        cv.setPx(px, py, d2 > 0.78f ? landEdge : landCol);
                    }
                }
            }
        }

        // Draw city pins
        const int32_t cityCount = static_cast<int32_t>(st.rowValues.size());
        const int32_t sel = (cityCount > 0) ? std::clamp(st.selectedIndex, 0, cityCount - 1) : 0;
        float activePx = static_cast<float>(mapX + mapW / 2);
        float activePy = static_cast<float>(mapY + mapH / 2);
        for (int32_t i = 0; i < cityCount; ++i) {
            const std::string& xy = st.rowValues[static_cast<size_t>(i)];
            const size_t comma = xy.find(',');
            if (comma == std::string::npos) continue;
            const int32_t mx = std::atoi(xy.c_str());
            const int32_t my = std::atoi(xy.c_str() + comma + 1);
            const float px = static_cast<float>(mapX) + (static_cast<float>(mx) * static_cast<float>(mapW)) / 1000.0f;
            const float py = static_cast<float>(mapY) + (static_cast<float>(my) * static_cast<float>(mapH)) / 1000.0f;
            if (i == sel) {
                activePx = px;
                activePy = py;
            } else {
                cv.drawFilledCircleAA(px, py, hi ? 4.0f : 1.8f, dark ? 0xCCFFFFFFu : 0xCC17223Bu);
            }
        }
        // Highlighted active city pin with soft glow & meridian line
        cv.fillRect(static_cast<int32_t>(activePx), mapY + 2, 1, mapH - 4, lerpArgb(oceanTop, st.accentArgb, 1, 2));
        cv.drawSoftGlowCircle(activePx, activePy, hi ? 22.0f : 10.0f, st.accentArgb, 100);
        cv.drawFilledCircleAA(activePx, activePy, hi ? 9.0f : 4.0f, st.accentArgb);
        cv.drawFilledCircleAA(activePx, activePy, hi ? 4.0f : 1.8f, 0xFFFFFFFFu);

        // Info card below map
        const int32_t cardY = mapY + mapH + (hi ? 16 : 8);
        const int32_t cardH = std::max(hi ? 120 : 54, botY - cardY - (hi ? 14 : 6));
        cv.fillRoundRect(mapX, cardY, mapW, cardH, hi ? 18.0f : 8.0f, cardBg);
        cv.drawRoundBorder(mapX, cardY, mapW, cardH, hi ? 18.0f : 8.0f, gridCol, 1.0f);

        const int32_t innerMaxW = mapW - (hi ? 32 : 14);
        int32_t ty = cardY + (hi ? 20 : 8);
        if (!st.heroSub.empty()) {
            const std::string cityLine = "<  " + st.heroSub + "  >";
            const int32_t cSc = cv.pickFittingScale(cityLine, innerMaxW, hi ? 3 : 1, 1);
            cv.drawCenteredText(cv.w / 2, ty, cityLine, st.accentArgb, cSc, innerMaxW);
            ty += 7 * cSc + (hi ? 16 : 6);
        }
        if (!st.heroValue.empty()) {
            const int32_t vSc = cv.pickFittingScale(st.heroValue, innerMaxW, hi ? 6 : 3, hi ? 2 : 1);
            cv.drawCenteredText(cv.w / 2, ty, st.heroValue, fgCol, vSc, innerMaxW);
            ty += 7 * vSc + (hi ? 14 : 6);
        }
        if (!st.bodyText.empty()) {
            const int32_t bSc = cv.pickFittingScale(st.bodyText, innerMaxW, hi ? 2 : 1, 1);
            cv.drawCenteredText(cv.w / 2, ty, st.bodyText, subCol, bSc, innerMaxW);
        }
        return;
    }

    const bool dark = st.heroDarkSurface || isDarkColor(st.screenBgArgb);
    const uint32_t bg = st.heroDarkSurface ? 0xFF070B12u : st.screenBgArgb;
    const int32_t totalH = std::max(1, botY - topY);
    const bool hasRows = !st.rowLabels.empty();
    const bool framelessHero = st.heroDarkSurface && st.headerTitle.empty() && !hasRows && st.bodyText.empty() && st.heroProgress < 0 && st.heroBars <= 0;
    const uint32_t primaryText = st.heroDarkSurface ? 0xFFFFFFFFu : st.textPrimaryArgb;
    const uint32_t secondaryText = st.heroDarkSurface ? 0xFFB8CCE6u : st.textSecondaryArgb;
    const uint32_t divCol = dark ? adjustArgb(bg, 26) : lerpArgb(bg, st.textSecondaryArgb, 1, 6);

    // 1. Frameless Lock Screen
    if (framelessHero) {
        cv.fillRect(0, topY, cv.w, totalH, bg);
        cv.drawSoftGlowCircle(cv.w * 0.50f, topY + totalH * 0.36f, cv.w * 0.55f, st.accentArgb, 52);
        int32_t curY = topY + totalH / 5;
        if (!st.heroValue.empty()) {
            const int32_t maxW = cv.w - (hi ? 28 : 14);
            const int32_t pref = st.heroValue.size() <= 8 ? (hi ? 9 : 3) : (hi ? 5 : 2);
            const int32_t vSc = cv.pickFittingScale(st.heroValue, maxW, pref, hi ? 2 : 1);
            cv.drawCenteredText(cv.w / 2 + cv.s, curY + cv.s, st.heroValue, 0xFF000000u, vSc, maxW);
            cv.drawCenteredText(cv.w / 2, curY, st.heroValue, 0xFFFFFFFFu, vSc, maxW);
            curY += 7 * vSc + (hi ? 22 : 10 * cv.s);
        }
        if (!st.heroSub.empty()) {
            const int32_t maxW = cv.w - (hi ? 40 : 16);
            const int32_t sSc = hi ? cv.pickFittingScale(st.heroSub, maxW, 3, 2) : 1;
            cv.drawCenteredText(cv.w / 2, curY + cv.s, st.heroSub, 0xFF051324u, sSc, maxW);
            cv.drawCenteredText(cv.w / 2, curY, st.heroSub, 0xFFE3F0FFu, sSc, maxW);
            curY += 7 * sSc + (hi ? 52 : 26 * cv.s);
        }
        if (!st.operatorName.empty() && st.heroSub != "Press Unlock or Call") {
            const int32_t opMaxW = cv.w - (hi ? 32 : 16);
            const int32_t opSc = hi ? cv.pickFittingScale(st.operatorName, cv.w - 48, 4, 3) : 2;
            cv.drawCenteredText(cv.w / 2, curY + cv.s, st.operatorName, 0xFF051324u, opSc, opMaxW);
            cv.drawCenteredText(cv.w / 2, curY, st.operatorName, 0xFFFFFFFFu, opSc, opMaxW);
        }
        return;
    }

    const int32_t sidePad = hi ? 20 : 8;
    const int32_t maxW = cv.w - sidePad * 2;
    const bool isVideoPlayer = (st.heroStatus == "VIDEO_PLAYER");
    const bool isFmRadio = (st.headerTitle == "Live Radio" || st.headerTitle == "FM Radio");
    const bool isMusicPlayer = !isVideoPlayer && (st.headerTitle == "Music player" || st.headerTitle == "Now playing");
    const bool isVoiceRec = (st.headerTitle == "Recorder");
    const bool isTimer = (st.headerTitle == "Timer");
    const bool isStopwatch = (st.headerTitle == "Stopwatch");

    // 1b. Pure Nokia OS Video Player (transparent center stage over hardware TextureView + dark Nokia controls)
    if (isVideoPlayer) {
        const bool playing = (st.bodyText.find("PLAY=1") != std::string::npos);
        const bool muted = (st.bodyText.find("MUTED=1") != std::string::npos);
        const bool hasErr = (st.bodyText.find("ERR=1") != std::string::npos);
        const bool isPrepared = (st.bodyText.find("PREP=1") != std::string::npos);
        const bool isLandscape = (st.bodyText.find("LAND=1") != std::string::npos) || (cv.w > cv.h);

        int32_t volPct = 80;
        const size_t volPos = st.bodyText.find("VOL=");
        if (volPos != std::string::npos) {
            volPct = std::clamp(std::atoi(st.bodyText.c_str() + volPos + 4), 0, 100);
        }

        const int32_t ctrlH = isLandscape ? (hi ? 114 : 48) : (hi ? 148 : 60);
        const int32_t ctrlTopY = std::max(topY + (hi ? 80 : 34), botY - ctrlH);

        // Crystal-clear transparent cutout for decoded TextureView frames
        cv.clearTransparentRect(0, topY, cv.w, ctrlTopY - topY);

        // Center error or preparing status inside Nokia OS stage
        if (hasErr) {
            const int32_t cardW = std::min(cv.w - (hi ? 48 : 20), hi ? 360 : 180);
            const int32_t cardH = hi ? 104 : 48;
            const int32_t cardX = (cv.w - cardW) / 2;
            const int32_t cardY = topY + std::max(4, (ctrlTopY - topY - cardH) / 2);
            cv.fillRoundRect(cardX, cardY, cardW, cardH, hi ? 18.0f : 8.0f, 0xFF1A1116u);
            cv.drawRoundBorder(cardX, cardY, cardW, cardH, hi ? 18.0f : 8.0f, 0xFFFF8A80u, hi ? 2.0f : 1.0f);
            const std::string errTxt = st.heroSub.empty() ? "Cannot play video" : st.heroSub;
            const int32_t eSc = cv.pickFittingScale(errTxt, cardW - (hi ? 28 : 12), hi ? 3 : 1, 1);
            cv.drawCenteredText(cv.w / 2, cardY + (cardH - 7 * eSc) / 2, errTxt, 0xFFFFFFFFu, eSc, cardW - (hi ? 24 : 10));
        } else if (!isPrepared) {
            const int32_t pillW = hi ? 176 : 84;
            const int32_t pillH = hi ? 44 : 20;
            const int32_t pillX = (cv.w - pillW) / 2;
            const int32_t pillY = topY + std::max(4, (ctrlTopY - topY - pillH) / 2);
            cv.fillRoundRect(pillX, pillY, pillW, pillH, static_cast<float>(pillH) * 0.5f, 0xFF0E1624u);
            cv.drawRoundBorder(pillX, pillY, pillW, pillH, static_cast<float>(pillH) * 0.5f, st.accentArgb, hi ? 2.0f : 1.0f);
            const int32_t lSc = hi ? 2 : 1;
            cv.drawCenteredText(cv.w / 2, pillY + (pillH - 7 * lSc) / 2, "Loading...", 0xFFFFFFFFu, lSc, pillW - 16);
        }

        // Bottom dark Nokia Video Player control bar
        cv.fillRect(0, ctrlTopY, cv.w, botY - ctrlTopY, 0xFF080C12u);
        cv.fillRect(0, ctrlTopY, cv.w, hi ? 2 : 1, 0xFF1F2A3Au);

        const int32_t pbW = cv.w - sidePad * 2;
        const int32_t pbH = hi ? (isLandscape ? 8 : 10) : 4;
        const int32_t pbY = ctrlTopY + (isLandscape ? (hi ? 14 : 6) : (hi ? 20 : 8));
        const int32_t pct = std::clamp(st.heroProgress, 0, 100);
        cv.fillRoundRect(sidePad, pbY, pbW, pbH, static_cast<float>(pbH) * 0.5f, 0xFF283345u);
        const int32_t fw = (pbW * pct) / 100;
        if (fw > 0) {
            cv.fillRoundRect(sidePad, pbY, std::max(pbH, fw), pbH, static_cast<float>(pbH) * 0.5f, st.accentArgb);
        }
        const float knobX = static_cast<float>(sidePad + std::clamp(fw, pbH / 2, pbW - pbH / 2));
        const float knobY = static_cast<float>(pbY) + static_cast<float>(pbH) * 0.5f;
        cv.drawFilledCircleAA(knobX, knobY, hi ? (isLandscape ? 7.0f : 8.5f) : 3.5f, st.accentArgb);
        cv.drawFilledCircleAA(knobX, knobY, hi ? 3.5f : 1.5f, 0xFFFFFFFFu);

        std::string leftTime = "00:00";
        std::string rightTime = "--:--";
        const size_t slashPos = st.heroValue.find('/');
        if (slashPos != std::string::npos) {
            leftTime = st.heroValue.substr(0, slashPos);
            rightTime = st.heroValue.substr(slashPos + 1);
        }
        const int32_t metaSc = hi ? 2 : 1;
        const int32_t timeY = pbY + pbH + (isLandscape ? (hi ? 8 : 3) : (hi ? 10 : 4));
        cv.drawText(sidePad, timeY, leftTime, 0xFFE2E8F0u, metaSc, maxW / 3);
        cv.drawRightText(cv.w - sidePad, timeY, rightTime, 0xFFE2E8F0u, metaSc, maxW / 3);

        // Compact live Volume meter centered between timestamps
        {
            const std::string volLbl = muted ? "MUTE" : ("VOL " + std::to_string(volPct) + "%");
            const uint32_t volCol = muted ? 0xFFFFAB91u : st.accentArgb;
            const int32_t barW = hi ? 64 : 28;
            const int32_t barH = hi ? 6 : 3;
            const int32_t lblW = cv.textWidth(volLbl, metaSc);
            const int32_t totalVolW = barW + (hi ? 10 : 4) + lblW;
            const int32_t vx0 = (cv.w - totalVolW) / 2;
            const int32_t vyBar = timeY + (hi ? 4 : 2);
            cv.fillRoundRect(vx0, vyBar, barW, barH, 2.0f, 0xFF283345u);
            if (!muted && volPct > 0) {
                cv.fillRoundRect(vx0, vyBar, std::max(barH, (barW * volPct) / 100), barH, 2.0f, volCol);
            }
            cv.drawText(vx0 + barW + (hi ? 8 : 4), timeY, volLbl, muted ? 0xFFFFAB91u : 0xFFCBD5E1u, metaSc, lblW + 8);
        }

        // 3 transport controls: Prev | Play/Pause | Next
        const float ctrlCy = static_cast<float>(botY - (isLandscape ? (hi ? 34 : 14) : (hi ? 42 : 18)));
        const float cx = static_cast<float>(cv.w) * 0.5f;
        const float stepX = isLandscape ? (hi ? 148.0f : 66.0f) : (hi ? 124.0f : 54.0f);
        const float unit = hi ? (isLandscape ? 0.88f : 1.0f) : 0.45f;

        // Prev
        {
            const float px = cx - stepX;
            const float barX = px - 10.0f * unit;
            cv.drawSegmentAA(barX, ctrlCy - 12.0f * unit, barX, ctrlCy + 12.0f * unit, hi ? 4.0f : 2.0f, 0xFFFFFFFFu);
            for (int32_t k = 0; k <= 12; ++k) {
                const float t = static_cast<float>(k) / 12.0f;
                const float lx = px + (10.0f - 16.0f * t) * unit;
                const float halfH = (12.0f * (1.0f - t)) * unit;
                cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, 0xFFFFFFFFu);
            }
        }
        // Play / Pause center circle
        {
            const float btnR = hi ? (isLandscape ? 22.0f : 26.0f) : 11.0f;
            cv.drawFilledCircleAA(cx, ctrlCy, btnR, st.accentArgb);
            if (playing) {
                const float bw = hi ? 5.5f : 2.5f;
                const float bh = hi ? (isLandscape ? 18.0f : 21.0f) : 9.0f;
                const float gap = hi ? 5.0f : 2.5f;
                cv.fillRoundRect(static_cast<int32_t>(cx - gap - bw), static_cast<int32_t>(ctrlCy - bh * 0.5f), static_cast<int32_t>(bw), static_cast<int32_t>(bh), 2.0f, 0xFFFFFFFFu);
                cv.fillRoundRect(static_cast<int32_t>(cx + gap), static_cast<int32_t>(ctrlCy - bh * 0.5f), static_cast<int32_t>(bw), static_cast<int32_t>(bh), 2.0f, 0xFFFFFFFFu);
            } else {
                for (int32_t k = 0; k <= 14; ++k) {
                    const float t = static_cast<float>(k) / 14.0f;
                    const float lx = cx + (-6.5f + 18.0f * t) * unit;
                    const float halfH = (11.5f * (1.0f - t)) * unit;
                    cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, 0xFFFFFFFFu);
                }
            }
        }
        // Next
        {
            const float nx = cx + stepX;
            const float barX = nx + 10.0f * unit;
            cv.drawSegmentAA(barX, ctrlCy - 12.0f * unit, barX, ctrlCy + 12.0f * unit, hi ? 4.0f : 2.0f, 0xFFFFFFFFu);
            for (int32_t k = 0; k <= 12; ++k) {
                const float t = static_cast<float>(k) / 12.0f;
                const float lx = nx + (-10.0f + 16.0f * t) * unit;
                const float halfH = (12.0f * (1.0f - t)) * unit;
                cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, 0xFFFFFFFFu);
            }
        }
        return;
    }

    // 2. Clean Minimalist FM Radio (theme-aware background, giant centered frequency, compact subtitle, vertical tick dial + tall accent needle)
    if (isFmRadio) {
        const bool seeking = (st.heroStatus.find("SEEKING") != std::string::npos);
        const bool isError = (st.heroStatus == "ERROR" || st.heroStatus == "NO HW TUNER" || st.heroStatus == "NO ANTENNA");
        const bool showVolBar = (st.bodyText.find("VBAR=1") != std::string::npos);
        int32_t volPct = 80;
        const size_t volPos = st.bodyText.find("VOL=");
        if (volPos != std::string::npos) {
            volPct = std::clamp(std::atoi(st.bodyText.c_str() + volPos + 4), 0, 100);
        }

        // Solid theme background matching active OS theme (light or dark)
        cv.fillRect(0, topY, cv.w, totalH, bg);
        if (hasRows) {
            cv.fillRect(0, topY, cv.w, botY - topY, bg);
        }

        const int32_t showcaseH = hasRows ? std::min(totalH - (hi ? 148 : 66), hi ? 260 : 120) : totalH;
        const int32_t areaTop = topY;
        const int32_t areaBot = topY + showcaseH;

        // Parse numeric frequency (supports "98.3" or "98.3 MHz") for true 87.5–108.0 MHz needle mapping
        auto hasMhzUnit = [](const std::string& s) {
            if (s.size() < 3) return false;
            for (size_t i = 0; i + 3 <= s.size(); ++i) {
                const char c0 = static_cast<char>(std::toupper(static_cast<unsigned char>(s[i])));
                const char c1 = static_cast<char>(std::toupper(static_cast<unsigned char>(s[i + 1])));
                const char c2 = static_cast<char>(std::toupper(static_cast<unsigned char>(s[i + 2])));
                if (c0 == 'M' && c1 == 'H' && c2 == 'Z') return true;
            }
            return false;
        };
        const std::string rawVal = st.heroValue.empty() ? std::string("98.3") : st.heroValue;
        const bool isRealMhz = hasMhzUnit(rawVal) || hasMhzUnit(st.heroSub);

        // Display giant frequency cleanly without redundant " MHz" suffix when subtitle carries it
        std::string displayFreq = rawVal;
        if (displayFreq.size() > 4) {
            const size_t len = displayFreq.size();
            const bool endsMhz =
                std::toupper(static_cast<unsigned char>(displayFreq[len - 3])) == 'M' &&
                std::toupper(static_cast<unsigned char>(displayFreq[len - 2])) == 'H' &&
                std::toupper(static_cast<unsigned char>(displayFreq[len - 1])) == 'Z' &&
                displayFreq[len - 4] == ' ';
            if (endsMhz && hasMhzUnit(st.heroSub)) {
                displayFreq.resize(len - 4);
            }
        }

        const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
        const int32_t prefFreqSc = hi ? (hasRows ? 7 : 13) : (hasRows ? 3 : 6);
        const int32_t freqSc = cv.pickFittingScale(displayFreq, maxW, prefFreqSc, hi ? 4 : 2);
        const int32_t freqH = hasTtf ? Canvas::ttfPixelHeight(freqSc) : (7 * freqSc);

        const std::string subLine = st.heroSub;
        const int32_t prefSubSc = hi ? (hasRows ? 2 : 3) : 1;
        const int32_t subSc = subLine.empty() ? 1 : cv.pickFittingScale(subLine, maxW, prefSubSc, 1);
        const int32_t subH = subLine.empty() ? 0 : (hasTtf ? Canvas::ttfPixelHeight(subSc) : (7 * subSc));

        // Vertical tick dial dimensions proportional to mockup (200x30 dial, 3x42 needle on 240x320)
        const int32_t dialW = std::min(cv.w - sidePad * 2, hi ? 400 : 200);
        const int32_t dialH = hi ? (hasRows ? 36 : 60) : (hasRows ? 18 : 30);
        const int32_t needleOver = hi ? (hasRows ? 7 : 12) : (hasRows ? 3 : 6);
        const int32_t dialSlotH = dialH + needleOver * 2;
        const int32_t gap1 = hi ? (hasRows ? 10 : 20) : (hasRows ? 4 : 10);
        const int32_t gap2 = subLine.empty() ? 0 : (hi ? (hasRows ? 12 : 24) : (hasRows ? 6 : 12));

        const int32_t volReserve = (showVolBar && !hasRows) ? (hi ? 54 : 26) : 0;
        const int32_t stackH = freqH + (subLine.empty() ? 0 : (gap1 + subH)) + gap2 + dialSlotH;
        const int32_t usableBot = areaBot - volReserve;
        int32_t curY = areaTop + std::max(hi ? 12 : 6, (usableBot - areaTop - stackH) / 2);

        // 1. Giant centered bold frequency readout
        cv.drawCenteredText(cv.w / 2, curY, displayFreq, primaryText, freqSc, maxW);
        // Subtle 1px faux-bold strike to match crisp reference display weight
        cv.drawCenteredText(cv.w / 2 + 1, curY, displayFreq, primaryText, freqSc, maxW);
        curY += freqH;

        // 2. Clean single-line subtitle ("MHz, Station 1" / "Connect headset" / "Seeking..." / "Paused (Call)")
        if (!subLine.empty()) {
            curY += gap1;
            const uint32_t subCol = isError ? 0xFFDC2626u : secondaryText;
            cv.drawCenteredText(cv.w / 2, curY, subLine, subCol, subSc, maxW);
            curY += subH;
        }

        // 3. Repeating vertical tick-mark tuner dial with tall accent needle
        curY += gap2;
        const int32_t dialX = (cv.w - dialW) / 2;
        const int32_t dialY = curY + needleOver;
        const int32_t tickStep = hi ? 20 : 10;
        const int32_t tickW = hi ? 4 : 2;
        const uint32_t tickCol = dark ? adjustArgb(bg, 46) : lerpArgb(divCol, primaryText, 1, 7);
        for (int32_t tx = 0; tx + tickW <= dialW; tx += tickStep) {
            cv.fillRect(dialX + tx, dialY, tickW, dialH, tickCol);
        }

        // Needle position: live seek sweep, real 87.5–108.0 MHz mapping, or deterministic online position
        int32_t needlePct = 50;
        const size_t dotPos = rawVal.find('.');
        if (seeking && st.heroProgress >= 0) {
            needlePct = std::clamp(st.heroProgress, 2, 98);
        } else if (dotPos != std::string::npos && isRealMhz) {
            int32_t intPart = 0;
            for (size_t i = 0; i < dotPos; ++i) {
                if (rawVal[i] >= '0' && rawVal[i] <= '9') {
                    intPart = intPart * 10 + (rawVal[i] - '0');
                }
            }
            const int32_t tenth = (dotPos + 1 < rawVal.size() && rawVal[dotPos + 1] >= '0' && rawVal[dotPos + 1] <= '9')
                ? (rawVal[dotPos + 1] - '0') : 0;
            const int32_t khz = std::clamp(intPart * 1000 + tenth * 100, 87500, 108000);
            needlePct = ((khz - 87500) * 100) / (108000 - 87500);
        } else if (st.heroProgress >= 0) {
            needlePct = std::clamp(st.heroProgress, 2, 98);
        } else if (!subLine.empty()) {
            uint32_t stHash = 0u;
            for (char c : subLine) stHash = stHash * 131u + static_cast<uint8_t>(c);
            needlePct = static_cast<int32_t>(8u + (stHash % 84u));
        }

        const int32_t needleW = hi ? 6 : 3;
        const int32_t needleH = dialH + needleOver * 2;
        const int32_t needleX = dialX + ((dialW - needleW) * needlePct) / 100;
        const uint32_t needleCol = st.accentArgb;
        cv.fillRect(needleX, curY, needleW, needleH, needleCol);

        // 4. Optional transient volume bar shown briefly on Up/Down press
        if (showVolBar && !hasRows) {
            const int32_t vBarW = std::min(dialW, hi ? 280 : 140);
            const int32_t vBarH = hi ? 10 : 5;
            const int32_t vBarX = (cv.w - vBarW) / 2;
            const int32_t vBarY = areaBot - (hi ? 24 : 12);
            const std::string vTxt = "Volume " + std::to_string(volPct) + "%";
            const int32_t vSc = hi ? 2 : 1;
            const int32_t vTxtH = hasTtf ? Canvas::ttfPixelHeight(vSc) : (7 * vSc);
            cv.drawCenteredText(cv.w / 2, vBarY - vTxtH - (hi ? 6 : 3), vTxt, secondaryText, vSc, maxW);
            const uint32_t trackBg = dark ? adjustArgb(bg, 38) : divCol;
            cv.fillRoundRect(vBarX, vBarY, vBarW, vBarH, static_cast<float>(vBarH) * 0.5f, trackBg);
            const int32_t fillW = (vBarW * volPct) / 100;
            if (fillW > 0) {
                if (cv.isRtl) {
                    cv.fillRoundRect(vBarX + vBarW - fillW, vBarY, fillW, vBarH, static_cast<float>(vBarH) * 0.5f, st.accentArgb);
                } else {
                    cv.fillRoundRect(vBarX, vBarY, fillW, vBarH, static_cast<float>(vBarH) * 0.5f, st.accentArgb);
                }
            }
        }

        if (hasRows) {
            cv.fillRect(sidePad, areaBot - 1, cv.w - sidePad * 2, 1, divCol);
            drawScrollingList(cv, areaBot, botY, st.rowLabels, st.rowValues, activeSel, st);
        }
        return;
    }

    // 3. Modern Clean Now Playing Music Player (centered rounded album cover + title + artist + Shuffle/Repeat row + scrubber + 3 controls)
    if (isMusicPlayer) {
        const uint32_t topWash = dark ? adjustArgb(bg, 10) : bg;
        cv.fillGradientV(0, topY, cv.w, totalH, topWash, bg);

        const bool playing = (st.heroStatus == "PLAYING");
        const bool shuffleOn = (st.bodyText.find("SHF=1") != std::string::npos);
        const int32_t repeatMode = (st.bodyText.find("RPT=2") != std::string::npos)
            ? 2
            : ((st.bodyText.find("RPT=1") != std::string::npos) ? 1 : 0);
        std::string artistText = "Unknown";
        const size_t artPos = st.bodyText.find("ART=");
        if (artPos != std::string::npos) {
            const size_t semiPos = st.bodyText.find(';', artPos + 4);
            const std::string parsed = (semiPos != std::string::npos)
                ? st.bodyText.substr(artPos + 4, semiPos - (artPos + 4))
                : st.bodyText.substr(artPos + 4);
            if (!parsed.empty()) {
                artistText = parsed;
            }
        }

        // Centered square rounded album cover art frame (S40NativeFramebufferView composites real cover bitmap inside if available)
        const int32_t coverSz = hi ? 192 : 84;
        const int32_t coverX = (cv.w - coverSz) / 2;
        const int32_t coverY = topY + (hi ? 14 : 6);
        const float coverRad = hi ? 28.0f : 12.0f;
        const uint32_t coverBg = dark ? adjustArgb(st.accentArgb, -28) : 0xFF3B5B92u;
        cv.drawSoftGlowCircle(cv.w * 0.5f, static_cast<float>(coverY + coverSz / 2), coverSz * 0.65f, st.accentArgb, playing ? 36 : 16);
        cv.fillRoundRect(coverX, coverY, coverSz, coverSz, coverRad, coverBg);
        cv.drawRoundBorder(coverX, coverY, coverSz, coverSz, coverRad, dark ? adjustArgb(st.accentArgb, 45) : 0x331E3A8Au, hi ? 2.0f : 1.0f);

        // Clean crisp beamed music note emblem inside default cover
        {
            const float cCx = static_cast<float>(cv.w) * 0.5f;
            const float cCy = static_cast<float>(coverY) + static_cast<float>(coverSz) * 0.52f;
            const float u = static_cast<float>(coverSz) / 120.0f;
            const uint32_t noteCol = 0xFFFFFFFFu;
            const float nLeftX = cCx - 16.0f * u;
            const float nRightX = cCx + 16.0f * u;
            const float nLeftY = cCy + 20.0f * u;
            const float nRightY = cCy + 14.0f * u;
            const float stemTopL = cCy - 24.0f * u;
            const float stemTopR = cCy - 30.0f * u;
            cv.drawFilledCircleAA(nLeftX, nLeftY, 10.5f * u, noteCol);
            cv.drawFilledCircleAA(nRightX, nRightY, 10.5f * u, noteCol);
            cv.drawSegmentAA(nLeftX + 7.5f * u, nLeftY - 1.0f * u, nLeftX + 7.5f * u, stemTopL, 5.0f * u, noteCol);
            cv.drawSegmentAA(nRightX + 7.5f * u, nRightY - 1.0f * u, nRightX + 7.5f * u, stemTopR, 5.0f * u, noteCol);
            cv.drawSegmentAA(nLeftX + 7.5f * u, stemTopL, nRightX + 7.5f * u, stemTopR, 7.5f * u, noteCol);
        }

        // Track title + Artist centered cleanly below album art
        const int32_t titleY = coverY + coverSz + (hi ? 12 : 5);
        const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
        const std::string titleTxt = st.heroSub.empty() ? "Music" : st.heroSub;
        const int32_t sSc = cv.pickFittingScale(titleTxt, maxW, (hi && hasTtf) ? 4 : (hi ? 3 : 1), hi ? 2 : 1);
        const int32_t tGlyphH = hasTtf ? Canvas::ttfPixelHeight(sSc) : (7 * sSc);
        cv.drawCenteredText(cv.w / 2, titleY, titleTxt, primaryText, sSc, maxW);
        if (!hasTtf) cv.drawCenteredText(cv.w / 2 + 1, titleY, titleTxt, primaryText, sSc, maxW);

        const int32_t artistY = titleY + tGlyphH + (hi ? 4 : 2);
        const int32_t aSc = cv.pickFittingScale(artistText, maxW, (hi && hasTtf) ? 2 : (hi ? 2 : 1), 1);
        const int32_t aGlyphH = hasTtf ? Canvas::ttfPixelHeight(aSc) : (7 * aSc);
        cv.drawCenteredText(cv.w / 2, artistY, artistText, secondaryText, aSc, maxW);

        // Status row: Shuffle (left) and Repeat (right)
        const std::string shufStr = shuffleOn ? "Shuffle: On" : "Shuffle: Off";
        const std::string repStr = (repeatMode == 2) ? "Repeat: One" : (repeatMode == 1 ? "Repeat: All" : "Repeat: Off");
        const int32_t metaSc = hi ? 2 : 1;
        const int32_t metaGlyphH = hasTtf ? Canvas::ttfPixelHeight(metaSc) : (7 * metaSc);
        const int32_t statusY = artistY + aGlyphH + (hi ? 12 : 5);
        cv.drawText(sidePad, statusY, shufStr, shuffleOn ? st.accentArgb : secondaryText, metaSc, maxW / 2);
        cv.drawRightText(cv.w - sidePad, statusY, repStr, repeatMode != 0 ? st.accentArgb : secondaryText, metaSc, maxW / 2);

        // Progress scrubber bar
        const int32_t pbW = cv.w - sidePad * 2;
        const int32_t pbH = hi ? 10 : 4;
        const int32_t pbY = statusY + metaGlyphH + (hi ? 8 : 3);
        const int32_t pct = std::clamp(st.heroProgress, 0, 100);
        const uint32_t trackCol = dark ? adjustArgb(bg, 38) : 0xFFD5DCEBu;
        const uint32_t barFillCol = dark ? st.accentArgb : 0xFF3B5B92u;
        cv.fillRoundRect(sidePad, pbY, pbW, pbH, static_cast<float>(pbH) * 0.5f, trackCol);
        const int32_t fw = (pbW * pct) / 100;
        if (fw > 0) {
            cv.fillRoundRect(sidePad, pbY, std::max(pbH, fw), pbH, static_cast<float>(pbH) * 0.5f, barFillCol);
        }
        const float knobX = static_cast<float>(sidePad + std::clamp(fw, pbH / 2, pbW - pbH / 2));
        const float knobY = static_cast<float>(pbY) + static_cast<float>(pbH) * 0.5f;
        cv.drawFilledCircleAA(knobX, knobY, hi ? 8.5f : 3.5f, barFillCol);

        // Timestamps below bar
        std::string leftTime = st.heroValue;
        std::string rightTime;
        const size_t slashPos = st.heroValue.find('/');
        if (slashPos != std::string::npos) {
            leftTime = st.heroValue.substr(0, slashPos);
            rightTime = st.heroValue.substr(slashPos + 1);
        } else if (st.heroValue == "AUDIO") {
            leftTime = "00:00";
            rightTime = "--:--";
        }
        const int32_t timeY = pbY + pbH + (hi ? 8 : 3);
        if (!leftTime.empty()) {
            cv.drawText(sidePad, timeY, leftTime, secondaryText, metaSc, maxW / 2);
        }
        if (!rightTime.empty()) {
            cv.drawRightText(cv.w - sidePad, timeY, rightTime, secondaryText, metaSc, maxW / 2);
        }

        // Clean 3-button transport row matching mockup: Prev | Play/Pause | Next
        const float ctrlCy = static_cast<float>(topY + totalH - (hi ? 44 : 18));
        const float cx = static_cast<float>(cv.w) * 0.5f;
        const float stepX = hi ? 124.0f : 56.0f;
        const float unit = hi ? 1.0f : 0.45f;

        // 1. Previous track icon
        {
            const float px = cx - stepX;
            const float barX = px - 10.0f * unit;
            cv.drawSegmentAA(barX, ctrlCy - 12.0f * unit, barX, ctrlCy + 12.0f * unit, hi ? 4.2f : 2.0f, primaryText);
            for (int32_t k = 0; k <= 12; ++k) {
                const float t = static_cast<float>(k) / 12.0f;
                const float lx = px + (10.0f - 16.0f * t) * unit;
                const float halfH = (12.0f * (1.0f - t)) * unit;
                cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, primaryText);
            }
        }

        // 2. Play / Pause button (center)
        {
            const float btnR = hi ? 27.0f : 12.0f;
            cv.drawSoftGlowCircle(cx, ctrlCy, btnR * 1.35f, barFillCol, playing ? 44 : 24);
            cv.drawFilledCircleAA(cx, ctrlCy, btnR, barFillCol);
            if (playing) {
                const float bw = hi ? 6.0f : 2.5f;
                const float bh = hi ? 22.0f : 9.0f;
                const float gap = hi ? 5.5f : 2.5f;
                cv.fillRoundRect(static_cast<int32_t>(cx - gap - bw), static_cast<int32_t>(ctrlCy - bh * 0.5f), static_cast<int32_t>(bw), static_cast<int32_t>(bh), 2.0f, 0xFFFFFFFFu);
                cv.fillRoundRect(static_cast<int32_t>(cx + gap), static_cast<int32_t>(ctrlCy - bh * 0.5f), static_cast<int32_t>(bw), static_cast<int32_t>(bh), 2.0f, 0xFFFFFFFFu);
            } else {
                for (int32_t k = 0; k <= 14; ++k) {
                    const float t = static_cast<float>(k) / 14.0f;
                    const float lx = cx + (-7.0f + 19.0f * t) * unit;
                    const float halfH = (12.0f * (1.0f - t)) * unit;
                    cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, 0xFFFFFFFFu);
                }
            }
        }

        // 3. Next track icon
        {
            const float nx = cx + stepX;
            const float barX = nx + 10.0f * unit;
            cv.drawSegmentAA(barX, ctrlCy - 12.0f * unit, barX, ctrlCy + 12.0f * unit, hi ? 4.2f : 2.0f, primaryText);
            for (int32_t k = 0; k <= 12; ++k) {
                const float t = static_cast<float>(k) / 12.0f;
                const float lx = nx + (-10.0f + 16.0f * t) * unit;
                const float halfH = (12.0f * (1.0f - t)) * unit;
                cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, primaryText);
            }
        }

        // Transient C++ Volume pill when Up/Down adjusted
        if (st.bodyText.find("VBAR=1") != std::string::npos) {
            int32_t volPct = 80;
            const size_t vp = st.bodyText.find("VOL=");
            if (vp != std::string::npos) {
                volPct = std::clamp(std::atoi(st.bodyText.c_str() + vp + 4), 0, 100);
            }
            const int32_t pillW = hi ? 228 : 108;
            const int32_t pillH = hi ? 40 : 18;
            const int32_t pillX = (cv.w - pillW) / 2;
            const int32_t pillY = topY + (hi ? 18 : 6);
            cv.fillRoundRect(pillX, pillY, pillW, pillH, static_cast<float>(pillH) * 0.5f, 0xFF0F172Au, 232);
            cv.drawRoundBorder(pillX, pillY, pillW, pillH, static_cast<float>(pillH) * 0.5f, st.accentArgb, hi ? 1.8f : 1.0f);
            const int32_t vSc = hi ? 2 : 1;
            const int32_t bW = hi ? 96 : 42;
            const int32_t bH = hi ? 8 : 4;
            const int32_t bx = pillX + (hi ? 18 : 8);
            const int32_t by = pillY + (pillH - bH) / 2;
            cv.fillRoundRect(bx, by, bW, bH, 3.0f, 0xFF334155u);
            if (volPct > 0) {
                cv.fillRoundRect(bx, by, std::max(bH, (bW * volPct) / 100), bH, 3.0f, st.accentArgb);
            }
            const std::string vTxt = std::to_string(volPct) + "%";
            cv.drawRightText(pillX + pillW - (hi ? 18 : 8), pillY + (pillH - 7 * vSc) / 2, vTxt, 0xFFFFFFFFu, vSc, pillW / 2);
        }
        return;
    }

    // 4. Voice Recorder (borderless full-bleed S40 Microphone Art + digital timer + live level bars)
    if (isVoiceRec) {
        const bool isRec = (st.heroStatus == "REC");
        const bool isPaused = (st.heroStatus == "PAUSED");
        cv.fillRect(0, topY, cv.w, totalH, bg);
        const uint32_t glowCol = isRec ? 0xFFEF4444u : (isPaused ? 0xFFF59E0Bu : st.accentArgb);
        const uint32_t pillCol = isRec ? 0xFFD32F2Fu : (isPaused ? 0xFFD97706u : st.accentArgb);

        // Status pill
        const int32_t pSc = hi ? 2 : 1;
        const int32_t pW = std::min(maxW, std::max(hi ? 118 : 56, cv.textWidth(st.heroStatus, pSc) + (hi ? 32 : 14)));
        const int32_t pH = hi ? 32 : 14;
        const int32_t pY = topY + (hi ? 18 : 7);
        cv.fillRoundRect((cv.w - pW) / 2, pY, pW, pH, static_cast<float>(pH) * 0.5f, pillCol);
        cv.drawCenteredText(cv.w / 2, pY + (pH - 7 * pSc) / 2, st.heroStatus, 0xFFFFFFFFu, pSc, pW - 8);

        const float artSz = hi ? 114.0f : 50.0f;
        const float artCy = static_cast<float>(pY + pH) + (hi ? 74.0f : 34.0f);
        cv.drawSoftGlowCircle(cv.w * 0.5f, artCy, artSz * 0.90f, glowCol, isRec ? 56 : (isPaused ? 36 : 24));
        drawNokiaHeroArt(cv.pixels, cv.stride, cv.w, cv.h, cv.w * 0.5f, artCy, artSz, NokiaHeroArt::MICROPHONE, isRec, dark, isPaused ? 0xFFF59E0Bu : st.accentArgb);

        int32_t curY = static_cast<int32_t>(artCy + artSz * 0.5f) + (hi ? 18 : 8);
        if (!st.heroValue.empty()) {
            const int32_t vSc = cv.pickFittingScale(st.heroValue, maxW, hi ? 8 : 3, hi ? 3 : 1);
            cv.drawCenteredText(cv.w / 2, curY, st.heroValue, primaryText, vSc, maxW);
            curY += 7 * vSc + (hi ? 16 : 6);
        }
        if (st.heroBars > 0) {
            const int32_t numBars = 5;
            const int32_t bw = hi ? 24 : 9;
            const int32_t gap = hi ? 10 : 4;
            const int32_t maxBh = hi ? 32 : 14;
            const int32_t bx0 = (cv.w - (numBars * bw + (numBars - 1) * gap)) / 2;
            const int32_t barBaseY = curY + maxBh;
            for (int32_t i = 0; i < numBars; ++i) {
                const int32_t bh = ((i + 1) * maxBh) / numBars;
                const bool on = (i < st.heroBars);
                cv.fillRoundRect(bx0 + i * (bw + gap), barBaseY - bh, bw, bh, 4.0f, on ? glowCol : divCol);
            }
            curY = barBaseY + (hi ? 16 : 7);
        }
        if (!st.heroSub.empty()) {
            const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 3 : 1, 1);
            cv.drawCenteredText(cv.w / 2, curY, st.heroSub, secondaryText, sSc, maxW);
        }
        if (!st.bodyText.empty()) {
            cv.drawWrappedText(sidePad, botY - (hi ? 52 : 24), maxW, hi ? 44 : 20, st.bodyText, secondaryText, hi ? 2 : 1, hi ? 6 : 2);
        }
        return;
    }

    // 5. Countdown Timer (borderless circular AA progress dial + center time)
    if (isTimer) {
        cv.fillRect(0, topY, cv.w, totalH, bg);
        const float cx = static_cast<float>(cv.w) * 0.5f;
        const float cy = static_cast<float>(topY) + static_cast<float>(totalH) * 0.44f;
        const float radius = hi ? 108.0f : 44.0f;
        const float ringThick = hi ? 12.0f : 5.0f;
        const bool isDone = (st.heroStatus == "DONE");
        const bool isRun = (st.heroStatus == "RUNNING");
        const uint32_t arcCol = isDone ? 0xFFEF4444u : st.accentArgb;
        const uint32_t trackCol = dark ? adjustArgb(bg, 30) : adjustArgb(bg, -24);

        cv.drawCircleRingAA(cx, cy, radius, ringThick, trackCol);
        const int32_t pct = std::clamp(st.heroProgress >= 0 ? st.heroProgress : 100, 0, 100);
        if (pct > 0) {
            constexpr float kPi = 3.14159265f;
            const int32_t segs = std::max(8, (72 * pct) / 100);
            const float startA = -kPi * 0.5f;
            const float sweep = (2.0f * kPi * static_cast<float>(pct)) / 100.0f;
            for (int32_t i = 0; i < segs; ++i) {
                const float a0 = startA + (sweep * static_cast<float>(i)) / static_cast<float>(segs);
                const float a1 = startA + (sweep * static_cast<float>(i + 1)) / static_cast<float>(segs);
                cv.drawSegmentAA(cx + std::cos(a0) * radius, cy + std::sin(a0) * radius, cx + std::cos(a1) * radius, cy + std::sin(a1) * radius, ringThick, arcCol);
            }
        }

        const int32_t innerMaxW = static_cast<int32_t>(radius * 1.55f);
        const int32_t tSc = cv.pickFittingScale(st.heroValue, innerMaxW, hi ? 7 : 3, 1);
        cv.drawCenteredText(cv.w / 2, static_cast<int32_t>(cy) - (7 * tSc) / 2 - (hi ? 8 : 3), st.heroValue, primaryText, tSc, innerMaxW);
        if (!st.heroStatus.empty()) {
            cv.drawCenteredText(cv.w / 2, static_cast<int32_t>(cy) + (7 * tSc) / 2 + (hi ? 6 : 2), st.heroStatus, isRun ? arcCol : secondaryText, hi ? 2 : 1, innerMaxW);
        }
        int32_t subY = static_cast<int32_t>(cy + radius) + (hi ? 24 : 10);
        if (!st.heroSub.empty()) {
            const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 3 : 1, 1);
            cv.drawCenteredText(cv.w / 2, subY, st.heroSub, secondaryText, sSc, maxW);
        }
        if (!st.bodyText.empty()) {
            cv.drawCenteredText(cv.w / 2, botY - (hi ? 34 : 14), st.bodyText, secondaryText, hi ? 2 : 1, maxW);
        }
        return;
    }

    // 6. Stopwatch (borderless chronograph icon + big readout + optional scrollable laps below)
    if (isStopwatch) {
        cv.fillRect(0, topY, cv.w, totalH, bg);
        const bool isRun = (st.heroStatus == "RUNNING");
        const int32_t showcaseH = hasRows ? std::min(totalH - (hi ? 148 : 66), hi ? 260 : 120) : totalH;
        const float artSz = hi ? (hasRows ? 78.0f : 112.0f) : (hasRows ? 34.0f : 50.0f);
        const float artCy = static_cast<float>(topY) + (hi ? (hasRows ? 56.0f : 112.0f) : (hasRows ? 26.0f : 50.0f));
        drawNokiaHeroArt(cv.pixels, cv.stride, cv.w, cv.h, cv.w * 0.5f, artCy, artSz, NokiaHeroArt::STOPWATCH, isRun, dark, st.accentArgb);

        int32_t curY = static_cast<int32_t>(artCy + artSz * 0.5f) + (hi ? 14 : 6);
        const int32_t vSc = cv.pickFittingScale(st.heroValue, maxW, hi ? 7 : 3, hi ? 2 : 1);
        cv.drawCenteredText(cv.w / 2, curY, st.heroValue, primaryText, vSc, maxW);
        curY += 7 * vSc + (hi ? 12 : 5);
        if (!st.heroSub.empty()) {
            cv.drawCenteredText(cv.w / 2, curY, st.heroSub, isRun ? st.accentArgb : secondaryText, hi ? 2 : 1, maxW);
        }
        if (hasRows) {
            cv.fillRect(sidePad, topY + showcaseH - 1, cv.w - sidePad * 2, 1, divCol);
            drawScrollingList(cv, topY + showcaseH, botY, st.rowLabels, st.rowValues, activeSel, st);
        }
        return;
    }

    // 6b. Clean modern Notes editor (inline Title + BIG Body + bottom-right count only)
    if (st.heroStatus == "NOTE_EDIT_TITLE" || st.heroStatus == "NOTE_EDIT_BODY") {
        drawNoteEditorScreen(cv, topY, botY, st);
        return;
    }

    // 6c. Clean borderless Notes empty state (no card, no border, no top accent bar)
    if (st.heroStatus == "NOTES_EMPTY") {
        cv.fillRect(0, topY, cv.w, totalH, bg);
        const int32_t tSc = cv.pickFittingScale(st.heroValue, maxW, hi ? 4 : 2, 1);
        const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 2 : 1, 1);
        const int32_t gap = hi ? 12 : 5;
        const int32_t blockH = (7 * tSc) + (st.heroSub.empty() ? 0 : (gap + 7 * sSc));
        const int32_t startY = topY + std::max(0, (totalH - blockH) / 2);
        if (!st.heroValue.empty()) {
            cv.drawCenteredText(cv.w / 2, startY, st.heroValue, primaryText, tSc, maxW);
        }
        if (!st.heroSub.empty()) {
            cv.drawCenteredText(cv.w / 2, startY + 7 * tSc + gap, st.heroSub, secondaryText, sSc, maxW);
        }
        return;
    }

    // 7. Remaining Mode 3 screens (Alarm, J2ME VM errors, USSD, Messaging/URL editors) — clean borderless layouts
    cv.fillRect(0, topY, cv.w, totalH, bg);
    if (st.heroDarkSurface) {
        cv.drawSoftGlowCircle(cv.w * 0.50f, topY + totalH * 0.34f, cv.w * 0.55f, st.accentArgb, 52);
    }

    const int32_t showcaseH = hasRows ? std::min(totalH - (hi ? 140 : 60), hi ? 190 : 88) : totalH;
    int32_t curY = topY + (hi ? 18 : 8);
    if (!st.heroStatus.empty()) {
        const bool isErrOrRec = (st.heroStatus.find("REC") != std::string::npos ||
                                 st.heroStatus.find("RING") != std::string::npos ||
                                 st.heroStatus.find("ERROR") != std::string::npos ||
                                 st.heroStatus.find("NO JAR") != std::string::npos);
        const uint32_t pillBg = isErrOrRec ? 0xFFD32F2Fu : st.accentArgb;
        const int32_t pSc = hi ? 2 : 1;
        const int32_t pW = std::min(maxW, std::max(hi ? 104 : 52, cv.textWidth(st.heroStatus, pSc) + (hi ? 28 : 12)));
        const int32_t pH = hi ? 30 : 14;
        cv.fillRoundRect(sidePad, curY, pW, pH, static_cast<float>(pH) * 0.5f, pillBg);
        cv.drawCenteredText(sidePad + pW / 2, curY + (pH - 7 * pSc) / 2, st.heroStatus, 0xFFFFFFFFu, pSc, pW - 8);
        if (!st.heroSub.empty() && hasRows) {
            cv.drawRightText(cv.w - sidePad, curY + (pH - 7 * pSc) / 2, st.heroSub, secondaryText, pSc, maxW - pW - 12);
        }
        curY += pH + (hi ? 14 : 6);
    }

    // Inline editor/command strip without outer card border (soft tint + crisp 2px bottom accent focus bar)
    const bool isInputScreen = (!st.heroDarkSurface && (st.heroStatus == "USSD" || st.heroStatus == "DRAFT" ||
                                st.heroStatus == "SMS" || st.heroStatus == "MMS" || st.heroStatus == "EMAIL" ||
                                st.heroStatus == "URL" || st.heroStatus == "NEW NOTE" || st.heroStatus == "EDIT"));
    if (!st.heroValue.empty()) {
        if (isInputScreen) {
            const uint32_t fieldBg = dark ? adjustArgb(bg, 14) : lerpArgb(bg, st.accentArgb, 1, 18);
            const int32_t fieldH = hi ? 56 : 24;
            cv.fillRoundRect(sidePad, curY, maxW, fieldH, hi ? 8.0f : 4.0f, fieldBg);
            cv.fillRect(sidePad, curY + fieldH - (hi ? 3 : 1), maxW, hi ? 3 : 1, st.accentArgb);
            const int32_t vSc = cv.pickFittingScale(st.heroValue, maxW - (hi ? 24 : 10), hi ? 4 : 2, hi ? 2 : 1);
            cv.drawText(sidePad + (hi ? 12 : 5), curY + (fieldH - 7 * vSc) / 2, st.heroValue, primaryText, vSc, maxW - (hi ? 24 : 10));
            curY += fieldH + (hi ? 12 : 5);
        } else {
            const int32_t pref = st.heroValue.size() <= 8 ? (hi ? 8 : 3) : (hi ? 5 : 2);
            const int32_t vSc = cv.pickFittingScale(st.heroValue, maxW, pref, hi ? 2 : 1);
            cv.drawCenteredText(cv.w / 2, curY, st.heroValue, primaryText, vSc, maxW);
            curY += 7 * vSc + (hi ? 14 : 6);
        }
    }

    if (!st.heroSub.empty() && (!hasRows || st.heroStatus.empty())) {
        const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 2 : 1, 1);
        if (isInputScreen) {
            cv.drawText(sidePad, curY, st.heroSub, secondaryText, sSc, maxW);
        } else {
            cv.drawCenteredText(cv.w / 2, curY, st.heroSub, secondaryText, sSc, maxW);
        }
        curY += 7 * sSc + (hi ? 14 : 6);
    }

    if (!st.bodyText.empty() && !hasRows) {
        const int32_t remainH = std::max(24, (botY - (hi ? 16 : 6)) - curY);
        cv.drawWrappedText(sidePad, curY + (hi ? 6 : 2), maxW, remainH, st.bodyText, primaryText, cv.textS, hi ? 12 : 4);
    }

    if (hasRows) {
        cv.fillRect(sidePad, topY + showcaseH - 1, cv.w - sidePad * 2, 1, divCol);
        NokiaFbRenderState rowState = st;
        if (st.heroDarkSurface) {
            rowState.screenBgArgb = bg;
            rowState.textPrimaryArgb = primaryText;
            rowState.textSecondaryArgb = secondaryText;
        }
        drawScrollingList(cv, topY + showcaseH, botY, st.rowLabels, st.rowValues, activeSel, rowState);
    }
}

void drawCalculatorScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st) {
    const bool hi = (cv.w >= 400);
    const bool dark = isDarkColor(st.screenBgArgb);
    cv.fillRect(0, topY, cv.w, botY - topY, st.screenBgArgb);

    const int32_t pad = hi ? 18 : 8;
    const int32_t dispH = hi ? 142 : 62;
    const int32_t dispY = topY;
    const int32_t dispW = cv.w - pad * 2;
    const uint32_t dispBg = dark ? adjustArgb(st.screenBgArgb, 12) : lerpArgb(st.screenBgArgb, st.accentArgb, 1, 18);
    cv.fillRect(0, dispY, cv.w, dispH, dispBg);
    cv.fillRect(0, dispY + dispH - (hi ? 2 : 1), cv.w, hi ? 2 : 1, st.accentArgb);

    if (!st.heroSub.empty()) {
        cv.drawRightText(cv.w - pad, dispY + (hi ? 18 : 8), st.heroSub, st.textSecondaryArgb, cv.subTextS, dispW - 12);
    }
    const std::string val = st.heroValue.empty() ? "0" : st.heroValue;
    const int32_t vSc = cv.pickFittingScale(val, dispW - (hi ? 16 : 6), hi ? 8 : 3, hi ? 3 : 1);
    cv.drawRightText(cv.w - pad, dispY + dispH - 7 * vSc - (hi ? 20 : 8), val, st.textPrimaryArgb, vSc, dispW - 12);

    // Classic Nokia S40 3x3 Operator Diamond (+, -, x, /, =)
    const int32_t padAreaTop = dispY + dispH + (hi ? 22 : 10);
    const int32_t padSize = std::min(dispW - (hi ? 90 : 30), botY - padAreaTop - (hi ? 58 : 26));
    const int32_t cell = std::max(hi ? 56 : 24, padSize / 3);
    const int32_t gridW = cell * 3;
    const int32_t gx = (cv.w - gridW) / 2;
    const int32_t gy = padAreaTop + std::max(0, (botY - padAreaTop - (hi ? 48 : 20) - gridW) / 2);

    struct OpBtn { int32_t col; int32_t row; const char* sym; const char* op; };
    const OpBtn btns[5] = {
        {1, 0, "+", "+"},
        {0, 1, "/", "/"},
        {1, 1, "=", "="},
        {2, 1, "x", "x"},
        {1, 2, "-", "-"}
    };
    const int32_t gap = hi ? 8 : 3;
    for (const auto& b : btns) {
        const int32_t bx = gx + b.col * cell + gap / 2;
        const int32_t by = gy + b.row * cell + gap / 2;
        const int32_t bw = cell - gap;
        const int32_t bh = cell - gap;
        const bool isEq = (b.row == 1 && b.col == 1);
        const bool isActiveOp = (st.heroStatus == b.op);
        const uint32_t btnTop = isEq ? adjustArgb(st.headerArgb, 30) : (isActiveOp ? adjustArgb(st.accentArgb, 45) : (dark ? adjustArgb(st.screenBgArgb, 30) : 0xFFE3ECFAu));
        const uint32_t btnBot = isEq ? st.headerArgb : (isActiveOp ? st.accentArgb : (dark ? adjustArgb(st.screenBgArgb, 18) : 0xFFD2E0F6u));
        cv.fillRoundGradientV(bx, by, bw, bh, hi ? 16.0f : 7.0f, btnTop, btnBot);
        const int32_t bSc = hi ? 4 : 2;
        cv.drawCenteredText(bx + bw / 2, by + (bh - 7 * bSc) / 2, b.sym, (isEq || isActiveOp) ? 0xFFFFFFFFu : st.textPrimaryArgb, bSc);
    }

    const std::string hint = "0-9: Digits   *: Dot   #: =";
    cv.drawCenteredText(cv.w / 2, botY - (hi ? 34 : 16), hint, st.textSecondaryArgb, cv.subTextS, cv.w - 20);
}

int32_t daysInMonthCalc(int32_t year, int32_t month0) noexcept {
    static constexpr int32_t kDays[12] = {31,28,31,30,31,30,31,31,30,31,30,31};
    const int32_t m = std::clamp(month0, 0, 11);
    if (m == 1) {
        const bool leap = ((year % 4 == 0) && (year % 100 != 0)) || (year % 400 == 0);
        return leap ? 29 : 28;
    }
    return kDays[m];
}

// Returns 0 = Monday .. 6 = Sunday (Sakamoto's algorithm)
int32_t dayOfWeekMon0(int32_t year, int32_t month0, int32_t day) noexcept {
    static constexpr int32_t t[12] = {0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4};
    int32_t y = year;
    const int32_t m = std::clamp(month0, 0, 11) + 1;
    if (m < 3) y -= 1;
    const int32_t sun0 = (y + y / 4 - y / 100 + y / 400 + t[m - 1] + day) % 7;
    return (sun0 + 6) % 7;
}

void drawCalendarScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st, int32_t activeSel) {
    const bool hi = (cv.w >= 400);
    const bool dark = isDarkColor(st.screenBgArgb);
    const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
    cv.fillRect(0, topY, cv.w, botY - topY, st.screenBgArgb);

    const int32_t padX = hi ? 12 : 4;
    const int32_t gridW = cv.w - padX * 2;
    const int32_t cellW = gridW / 7;
    const int32_t totalGridW = cellW * 7;
    const int32_t gridX0 = (cv.w - totalGridW) / 2;

    const int32_t hdrY = topY + (hi ? 6 : 3);
    const int32_t hdrH = hi ? 34 : 13;
    const uint32_t stripCol = dark ? adjustArgb(st.screenBgArgb, 22) : adjustArgb(st.screenBgArgb, -12);
    cv.fillRoundRect(gridX0, hdrY, totalGridW, hdrH, hi ? 8.0f : 3.0f, stripCol);

    static constexpr const char* kDowLong[7] = {"Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"};
    static constexpr const char* kDowShort[7] = {"M", "T", "W", "T", "F", "S", "S"};
    const uint32_t sundayCol = dark ? 0xFFFF6B6Bu : 0xFFD93025u;
    const int32_t dowSc = hi ? (hasTtf ? cv.textS : cv.subTextS) : cv.subTextS;
    for (int32_t c = 0; c < 7; ++c) {
        cv.drawCenteredText(
            gridX0 + c * cellW + cellW / 2,
            hdrY + (hdrH - 7 * dowSc) / 2,
            (hi && hasTtf) ? kDowLong[c] : kDowShort[c],
            (c == 6) ? sundayCol : st.textPrimaryArgb,
            dowSc
        );
    }

    const int32_t dim = daysInMonthCalc(st.calYear, st.calMonth);
    const int32_t firstDow = dayOfWeekMon0(st.calYear, st.calMonth, 1);
    const int32_t totalCells = firstDow + dim;
    const int32_t weeks = (totalCells + 6) / 7;
    const int32_t gridTop = hdrY + hdrH + (hi ? 4 : 2);
    const int32_t cellH = hi ? (weeks >= 6 ? 48 : (weeks == 5 ? 56 : 62)) : (weeks >= 6 ? 19 : 22);
    const int32_t selDay = std::clamp(st.calSelectedDay, 1, dim);
    const int32_t daySc = hi ? (hasTtf ? 4 : cv.textS) : cv.subTextS;
    const uint32_t sunBgCol = dark ? 0xFFFF6B6Bu : 0xFFD93025u;

    for (int32_t d = 1; d <= dim; ++d) {
        const int32_t slot = firstDow + (d - 1);
        const int32_t r = slot / 7;
        const int32_t c = slot % 7;
        const int32_t cx = gridX0 + c * cellW;
        const int32_t cy = gridTop + r * cellH;
        const bool isSel = (d == selDay);
        const bool isToday = (d == st.calTodayDay);
        const bool isSun = (c == 6);
        const bool hasEv = (d >= 1 && d <= 31) && ((st.calEventMask & (1u << (d - 1))) != 0u);
        const uint32_t focusCol = isSun ? sunBgCol : st.accentArgb;
        const float rad = hi ? 10.0f : 4.0f;

        if (isSel) {
            cv.fillRoundRect(cx + 2, cy + 2, cellW - 4, cellH - 4, rad, focusCol);
        } else if (isToday) {
            cv.fillRoundRect(cx + 2, cy + 2, cellW - 4, cellH - 4, rad, focusCol, dark ? 56u : 34u);
            cv.drawRoundBorder(cx + 2, cy + 2, cellW - 4, cellH - 4, rad, focusCol, hi ? 2.6f : 1.2f);
        } else if (isSun) {
            cv.fillRoundRect(cx + 2, cy + 2, cellW - 4, cellH - 4, rad, sundayCol, dark ? 20u : 14u);
        }

        const uint32_t tCol = isSel ? 0xFFFFFFFFu : (isSun ? sundayCol : st.textPrimaryArgb);
        const std::string ds = std::to_string(d);
        const int32_t evShift = hasEv ? (hi ? 3 : 1) : 0;
        cv.drawCenteredText(
            cx + cellW / 2,
            cy + (cellH - 7 * daySc) / 2 - evShift,
            ds,
            tCol,
            daySc
        );
        if (hasEv) {
            const int32_t dsSz = hi ? 7 : 3;
            cv.fillRoundRect(
                cx + (cellW - dsSz) / 2,
                cy + cellH - dsSz - (hi ? 4 : 1),
                dsSz,
                dsSz,
                dsSz * 0.5f,
                isSel ? 0xFFFFFFFFu : focusCol
            );
        }
    }

    const int32_t listTop = gridTop + weeks * cellH + (hi ? 8 : 3);
    cv.fillRect(gridX0, listTop - (hi ? 4 : 2), totalGridW, hi ? 2 : 1, dark ? adjustArgb(st.screenBgArgb, 30) : adjustArgb(st.screenBgArgb, -24));
    if (listTop < botY - 24) {
        if (st.rowLabels.empty()) {
            cv.drawCenteredText(
                cv.w / 2,
                listTop + (botY - listTop - 7 * cv.textS) / 2,
                "No events",
                st.textSecondaryArgb,
                cv.textS
            );
        } else {
            drawScrollingList(cv, listTop, botY, st.rowLabels, st.rowValues, activeSel, st);
        }
    }
}

void drawGenericScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaUiEngine& engine, const NokiaFbRenderState& st) {
    NokiaFbRenderState copy = st;
    if (copy.bodyText.empty()) {
        copy.bodyText = engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle();
    }
    drawDocumentView(cv, topY, botY, copy);
}

void drawSleepOrAlwaysOnScreen(const Canvas& cv, const NokiaFbRenderState& st) {
    // Pure black OLED screen fill (no status bar, no softkey bar)
    cv.fillRect(0, 0, cv.w, cv.h, 0xFF000000u);
    if (!st.heroDarkSurface) {
        return; // Always-on display is OFF -> screen is completely off (black)
    }

    const bool hi = (cv.w >= 400);
    const bool powerSaverDim = (st.heroProgress == 1);
    const uint32_t primaryCol = powerSaverDim ? 0xFFC5D5E8u : 0xFFFFFFFFu;
    const uint32_t dateCol = powerSaverDim ? 0xFF7D93ACu : 0xFFB0C4DEu;

    int32_t afterClockY = (cv.h * 38) / 100;
    if (st.heroStatus == "ANALOGUE") {
        const float cx = static_cast<float>(cv.w) * 0.5f;
        const float cy = static_cast<float>(cv.h) * 0.40f;
        const float r = hi ? 124.0f : 50.0f;
        const uint32_t ringCol = powerSaverDim ? 0xFF8AA2BCu : 0xFFD8E6F8u;
        cv.drawCircleRingAA(cx, cy, r, hi ? 3.2f : 1.5f, ringCol);

        constexpr float kPi = 3.14159265f;
        for (int32_t i = 0; i < 12; ++i) {
            const bool major = (i % 3 == 0);
            const float ang = (static_cast<float>(i) * 30.0f - 90.0f) * (kPi / 180.0f);
            const float ca = std::cos(ang);
            const float sa = std::sin(ang);
            const float r0 = r * (major ? 0.80f : 0.88f);
            const float r1 = r * 0.94f;
            cv.drawSegmentAA(cx + ca * r0, cy + sa * r0, cx + ca * r1, cy + sa * r1, major ? (hi ? 3.6f : 1.6f) : (hi ? 2.0f : 1.0f), ringCol);
        }

        const int32_t hr24 = std::clamp(st.calSelectedDay, 0, 23);
        const int32_t min60 = std::clamp(st.calTodayDay, 0, 59);
        const float hAng = (static_cast<float>(hr24 % 12) * 30.0f + static_cast<float>(min60) * 0.5f - 90.0f) * (kPi / 180.0f);
        const float mAng = (static_cast<float>(min60) * 6.0f - 90.0f) * (kPi / 180.0f);
        cv.drawSegmentAA(cx, cy, cx + std::cos(hAng) * (r * 0.52f), cy + std::sin(hAng) * (r * 0.52f), hi ? 6.2f : 2.6f, primaryCol);
        cv.drawSegmentAA(cx, cy, cx + std::cos(mAng) * (r * 0.78f), cy + std::sin(mAng) * (r * 0.78f), hi ? 3.6f : 1.6f, primaryCol);
        cv.drawFilledCircleAA(cx, cy, hi ? 6.5f : 3.0f, adjustArgb(st.accentArgb, 40));

        afterClockY = static_cast<int32_t>(cy + r) + (hi ? 12 : 4);
    } else if (!st.heroValue.empty()) {
        const int32_t maxW = cv.w - (hi ? 28 : 14);
        const int32_t pref = st.heroValue.size() <= 8 ? (hi ? 9 : 3) : (hi ? 5 : 2);
        const int32_t vSc = cv.pickFittingScale(st.heroValue, maxW, pref, hi ? 2 : 1);
        const int32_t clockY = (cv.h * 35) / 100;
        cv.drawCenteredText(cv.w / 2, clockY, st.heroValue, primaryCol, vSc, maxW);
        afterClockY = clockY + 7 * vSc;
    }

    if (!st.heroSub.empty()) {
        const int32_t maxW = cv.w - (hi ? 32 : 16);
        const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 3 : 1, hi ? 2 : 1);
        cv.drawCenteredText(cv.w / 2, afterClockY + (hi ? 22 : 8), st.heroSub, dateCol, sSc, maxW);
    }
}

void drawJ2meScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st) {
    const bool hi = (cv.w >= 400);
    const int32_t availH = std::max(1, botY - topY);
    cv.fillRect(0, topY, cv.w, availH, 0xFF060B10u);

    const int32_t reqW = (st.j2meTargetW > 0) ? st.j2meTargetW : ((st.j2meWidth > 0) ? st.j2meWidth : 128);
    const int32_t reqH = (st.j2meTargetH > 0) ? st.j2meTargetH : ((st.j2meHeight > 0) ? st.j2meHeight : 160);
    const int32_t dpi = (st.displayDpi > 0) ? st.displayDpi : 240;
    const auto scaleMode = static_cast<ScaleMode>(std::clamp(st.j2meScaleMode, 0, 3));
    const DisplayMetrics m = NokiaDisplayEngine::computeViewport(cv.w, availH, dpi, reqW, reqH, scaleMode);

    const int32_t dstX = std::clamp(m.vpX, 0, cv.w - 1);
    const int32_t dstY = std::clamp(topY + m.vpY, topY, botY - 1);
    const int32_t dstW = std::clamp(m.vpW, 1, cv.w - dstX);
    const int32_t dstH = std::clamp(m.vpH, 1, botY - dstY);

    if (st.j2mePixels != nullptr && st.j2meWidth > 0 && st.j2meHeight > 0 && st.j2meStridePx >= st.j2meWidth) {
        const int32_t srcW = st.j2meWidth;
        const int32_t srcH = st.j2meHeight;
        const int32_t srcStride = st.j2meStridePx;
        for (int32_t dy = 0; dy < dstH; ++dy) {
            const int32_t sy = std::clamp((dy * srcH) / dstH, 0, srcH - 1);
            const uint32_t* srcRow = st.j2mePixels + static_cast<size_t>(sy) * static_cast<size_t>(srcStride);
            uint32_t* dstRow = cv.pixels + static_cast<size_t>(dstY + dy) * static_cast<size_t>(cv.stride) + static_cast<size_t>(dstX);
            for (int32_t dx = 0; dx < dstW; ++dx) {
                const int32_t sx = std::clamp((dx * srcW) / dstW, 0, srcW - 1);
                dstRow[dx] = srcRow[sx] | 0xFF000000u;
            }
        }
    } else {
        const int32_t pad = hi ? 20 : 8;
        const int32_t cardW = std::max(48, cv.w - pad * 2);
        const int32_t cardH = std::max(48, availH - pad * 2);
        cv.fillRoundRect(pad, topY + pad, cardW, cardH, hi ? 14.0f : 7.0f, 0xFF0E1B2Au);
        cv.drawRoundBorder(pad, topY + pad, cardW, cardH, hi ? 14.0f : 7.0f, st.accentArgb, hi ? 2.0f : 1.0f);
        const std::string title = st.heroValue.empty() ? "Java VM" : st.heroValue;
        const std::string sub = st.heroSub.empty() ? "Starting MIDlet..." : st.heroSub;
        const int32_t tSc = cv.pickFittingScale(title, cardW - 24, cv.textS, cv.subTextS);
        const int32_t sSc = cv.pickFittingScale(sub, cardW - 24, cv.subTextS, hi ? cv.subTextS : 1);
        const int32_t cy = topY + availH / 2 - (7 * tSc + 7 * sSc + (hi ? 16 : 6)) / 2;
        cv.drawCenteredText(cv.w / 2, cy, title, 0xFFFFFFFFu, tSc, cardW - 24);
        cv.drawCenteredText(cv.w / 2, cy + 7 * tSc + (hi ? 16 : 6), sub, 0xFFA7C7E7u, sSc, cardW - 24);
    }

    if (st.heroStatus == "PAUSED") {
        const int32_t bW = hi ? 132 : 56;
        const int32_t bH = hi ? 34 : 15;
        const int32_t bX = (cv.w - bW) / 2;
        const int32_t bY = topY + (hi ? 12 : 5);
        cv.fillRoundRect(bX, bY, bW, bH, static_cast<float>(bH) * 0.5f, 0xFF000000u, 210u);
        cv.drawRoundBorder(bX, bY, bW, bH, static_cast<float>(bH) * 0.5f, st.accentArgb, hi ? 2.0f : 1.0f);
        cv.drawCenteredText(cv.w / 2, bY + (bH - 7 * (hi ? 2 : 1)) / 2, "PAUSED", 0xFFFFFFFFu, hi ? 2 : 1, bW - 12);
    }
}

// ==================== Pure C++20 Photo Editor Screen ====================

void drawDashedRect(
    const Canvas& cv,
    int32_t x,
    int32_t y,
    int32_t rw,
    int32_t rh,
    uint32_t argb,
    int32_t thick,
    int32_t dashLen,
    int32_t gapLen
) noexcept {
    if (rw <= 2 || rh <= 2) return;
    const int32_t step = std::max(2, dashLen + gapLen);
    for (int32_t dx = 0; dx < rw; dx += step) {
        const int32_t seg = std::min(dashLen, rw - dx);
        cv.fillRect(x + dx, y, seg, thick, argb);
        cv.fillRect(x + dx, y + rh - thick, seg, thick, argb);
    }
    for (int32_t dy = 0; dy < rh; dy += step) {
        const int32_t seg = std::min(dashLen, rh - dy);
        cv.fillRect(x, y + dy, thick, seg, argb);
        cv.fillRect(x + rw - thick, y + dy, thick, seg, argb);
    }
}

void drawEditorOverlayTextImpl(
    const Canvas& cv,
    int32_t photoX,
    int32_t photoY,
    int32_t photoW,
    int32_t photoH,
    const NokiaPhotoEditState& ed,
    bool isLivePreview,
    bool showSelectionBox,
    uint32_t selectionArgb
) noexcept {
    if (ed.overlayText.empty() || photoW < 16 || photoH < 16 || cv.pixels == nullptr) return;

    const int32_t clipX0 = std::max(0, photoX);
    const int32_t clipY0 = std::max(0, photoY);
    const int32_t clipX1 = std::min(cv.w, photoX + photoW);
    const int32_t clipY1 = std::min(cv.h, photoY + photoH);
    if (clipX0 >= clipX1 || clipY0 >= clipY1) return;

    const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
    const int32_t maxSc = std::clamp(photoW / 95, 1, 64);
    const int32_t padX = std::max(6, photoW / 40);
    const int32_t padY = std::max(4, photoH / 55);
    const int32_t availW = std::max(12, photoW - padX * 2);
    const int32_t sc = cv.pickFittingScale(ed.overlayText, availW, maxSc, 1);
    const int32_t textW = cv.textWidth(ed.overlayText, sc);
    const int32_t textH = hasTtf ? Canvas::ttfPixelHeight(sc) : (7 * sc);
    const int32_t boxW = std::min(photoW, textW + padX * 2);
    const int32_t boxH = std::min(photoH, textH + padY * 2);

    const float halfWFrac = static_cast<float>(boxW) / (2.0f * static_cast<float>(photoW));
    const float halfHFrac = static_cast<float>(boxH) / (2.0f * static_cast<float>(photoH));
    if (isLivePreview) {
        // Keep live preview bounds fresh across all editor modes (never mutated during export)
        ed.previewPhotoW = static_cast<float>(photoW);
        ed.previewPhotoH = static_cast<float>(photoH);
        ed.textHalfWFrac = std::clamp(halfWFrac, 0.0f, 0.48f);
        ed.textHalfHFrac = std::clamp(halfHFrac, 0.0f, 0.48f);
    }

    float cxFrac = ed.textX;
    float cyFrac = ed.hasCustomTextPos ? ed.textY : 0.84f;
    NokiaPhotoEditorService::clampTextCenter(cxFrac, cyFrac, halfWFrac, halfHFrac);

    const int32_t cx = photoX + static_cast<int32_t>(std::lround(cxFrac * static_cast<float>(photoW)));
    const int32_t cy = photoY + static_cast<int32_t>(std::lround(cyFrac * static_cast<float>(photoH)));
    const int32_t drawX = cx - textW / 2;
    const int32_t drawY = cy - (7 * sc) / 2;

    const uint32_t fillArgb = NokiaPhotoEditorService::textColorArgb(ed.textColor);
    const uint32_t outlineArgb = NokiaPhotoEditorService::textOutlineArgb(ed.textColor);

    // Clip all caption glyphs strictly to the photo rectangle via a zero-overhead sub-view
    const Canvas textCv{
        cv.pixels + static_cast<size_t>(clipY0) * static_cast<size_t>(cv.stride) + static_cast<size_t>(clipX0),
        cv.stride,
        clipX1 - clipX0,
        clipY1 - clipY0,
        cv.s,
        cv.textS,
        cv.subTextS,
        cv.isRtl
    };
    const int32_t relX = drawX - clipX0;
    const int32_t relY = drawY - clipY0;

    if (ed.textStyle == PhotoEditorTextStyle::OUTLINE) {
        const int32_t stroke = std::clamp((sc + 1) / 2, 1, 8);
        static constexpr int32_t kDirs[8][2] = {
            {-1, 0}, {1, 0}, {0, -1}, {0, 1},
            {-1, -1}, {1, -1}, {-1, 1}, {1, 1}
        };
        for (const auto& d : kDirs) {
            textCv.drawText(relX + d[0] * stroke, relY + d[1] * stroke, ed.overlayText, outlineArgb, sc, 0);
        }
    } else if (ed.textStyle == PhotoEditorTextStyle::SHADOW) {
        const int32_t off = std::max(1, sc);
        const uint32_t shArgb = (ed.textColor == PhotoEditorTextColor::BLACK) ? 0xCCFFFFFFu : 0xCC000000u;
        textCv.drawText(relX + off, relY + off, ed.overlayText, shArgb, sc, 0);
    }
    textCv.drawText(relX, relY, ed.overlayText, fillArgb, sc, 0);

    if (showSelectionBox) {
        const int32_t bx = cx - boxW / 2;
        const int32_t by = cy - boxH / 2;
        const int32_t dash = std::max(4, photoW / 44);
        const int32_t gap = std::max(3, photoW / 58);
        const int32_t thick = std::max(1, cv.w / 240);
        drawDashedRect(textCv, bx - clipX0, by - clipY0, boxW, boxH, 0xCC000000u, thick + 1, dash, gap);
        drawDashedRect(textCv, bx - clipX0, by - clipY0, boxW, boxH, selectionArgb, thick, dash, gap);
    }
}

void drawEditorToolIcon(const Canvas& cv, int32_t toolIdx, int32_t cx, int32_t cy, int32_t r, uint32_t col) noexcept {
    const float fcx = static_cast<float>(cx);
    const float fcy = static_cast<float>(cy);
    const float fr = static_cast<float>(r);
    const float stroke = std::max(1.3f, fr * 0.19f);
    switch (toolIdx) {
        case 0: { // Text "T"
            const int32_t sc = std::max(1, r / 4);
            cv.drawCenteredText(cx, cy - (7 * sc) / 2, "T", col, sc, r * 2);
            break;
        }
        case 1: { // Brightness sun
            cv.drawCircleRingAA(fcx, fcy, fr * 0.44f, stroke, col);
            for (int i = 0; i < 8; ++i) {
                const float ang = static_cast<float>(i) * 0.785398f;
                const float cs = std::cos(ang);
                const float sn = std::sin(ang);
                cv.drawSegmentAA(
                    fcx + cs * fr * 0.68f, fcy + sn * fr * 0.68f,
                    fcx + cs * fr * 0.96f, fcy + sn * fr * 0.96f,
                    stroke * 0.85f, col
                );
            }
            break;
        }
        case 2: { // Filter overlapping circles
            cv.drawCircleRingAA(fcx - fr * 0.28f, fcy + fr * 0.12f, fr * 0.46f, stroke * 0.9f, col);
            cv.drawCircleRingAA(fcx + fr * 0.28f, fcy - fr * 0.12f, fr * 0.46f, stroke * 0.9f, col);
            break;
        }
        case 3: { // Rotate clockwise arc + head
            const int32_t segs = 12;
            const float rr = fr * 0.72f;
            float prevX = 0.0f;
            float prevY = 0.0f;
            for (int i = 0; i <= segs; ++i) {
                const float a = -0.9f + static_cast<float>(i) * (4.7f / static_cast<float>(segs));
                const float px = fcx + std::cos(a) * rr;
                const float py = fcy + std::sin(a) * rr;
                if (i > 0) cv.drawSegmentAA(prevX, prevY, px, py, stroke, col);
                prevX = px;
                prevY = py;
            }
            cv.drawSegmentAA(prevX, prevY, prevX - fr * 0.42f, prevY + fr * 0.05f, stroke, col);
            cv.drawSegmentAA(prevX, prevY, prevX - fr * 0.08f, prevY - fr * 0.42f, stroke, col);
            break;
        }
        case 4: { // Flip left-right arrows
            cv.drawSegmentAA(fcx - fr * 0.85f, fcy, fcx + fr * 0.85f, fcy, stroke, col);
            cv.drawSegmentAA(fcx - fr * 0.85f, fcy, fcx - fr * 0.42f, fcy - fr * 0.42f, stroke, col);
            cv.drawSegmentAA(fcx - fr * 0.85f, fcy, fcx - fr * 0.42f, fcy + fr * 0.42f, stroke, col);
            cv.drawSegmentAA(fcx + fr * 0.85f, fcy, fcx + fr * 0.42f, fcy - fr * 0.42f, stroke, col);
            cv.drawSegmentAA(fcx + fr * 0.85f, fcy, fcx + fr * 0.42f, fcy + fr * 0.42f, stroke, col);
            break;
        }
        default:
            break;
    }
}

void drawImageEditorScreen(const Canvas& cv, int32_t topY, int32_t botY, const ThemeTokens& th, const NokiaFbRenderState& st) noexcept {
    const bool hi = (cv.w >= 400);
    const int32_t totalH = std::max(40, botY - topY);
    const int32_t panelH = std::min(totalH / 2, hi ? 124 : 58);
    const int32_t panelTopY = botY - panelH;
    const int32_t stageH = std::max(24, panelTopY - topY);

    // Stage background adapted to light/dark theme so photos pop crisply
    const uint32_t stageBg = th.dark ? adjustArgb(th.surfaceBg, -10) : adjustArgb(th.surfaceBg, -14);
    cv.fillRect(0, topY, cv.w, stageH, stageBg);

    if (st.editorState == nullptr) {
        cv.drawCenteredText(cv.w / 2, topY + stageH / 2 - 8, "No photo loaded", th.textSecondary, hi ? 2 : 1, cv.w - 24);
        cv.fillRect(0, panelTopY, cv.w, panelH, th.chromeBg);
        cv.fillRect(0, panelTopY, cv.w, hi ? 2 : 1, th.divider);
        return;
    }

    const NokiaPhotoEditState& ed = *st.editorState;
    const int32_t pad = hi ? 14 : 6;
    const int32_t availW = std::max(16, cv.w - pad * 2);
    const int32_t availH = std::max(16, stageH - pad * 2);

    const bool hasSrc = (st.editorPixels != nullptr && st.editorWidth > 0 && st.editorHeight > 0);
    const int32_t rot = ((ed.rotationDeg % 360) + 360) % 360;
    const bool swapped = (rot == 90 || rot == 270);
    const float srcW = hasSrc ? static_cast<float>(swapped ? st.editorHeight : st.editorWidth) : 4.0f;
    const float srcH = hasSrc ? static_cast<float>(swapped ? st.editorWidth : st.editorHeight) : 3.0f;
    const float fitScale = std::min(static_cast<float>(availW) / srcW, static_cast<float>(availH) / srcH);
    const int32_t photoW = std::max(16, static_cast<int32_t>(std::lround(srcW * fitScale)));
    const int32_t photoH = std::max(16, static_cast<int32_t>(std::lround(srcH * fitScale)));
    const int32_t photoX = (cv.w - photoW) / 2;
    const int32_t photoY = topY + (stageH - photoH) / 2;

    // Subtle elevation frame behind the photo
    cv.fillRect(photoX - 2, photoY - 2, photoW + 4, photoH + 4, th.dark ? 0xFF000000u : 0xFFCBD5E1u);
    if (hasSrc) {
        NokiaPhotoEditorService::blitTransformedRgba(
            st.editorPixels, st.editorStridePx, st.editorWidth, st.editorHeight,
            cv.pixels, cv.stride, cv.w, cv.h,
            photoX, photoY, photoW, photoH,
            rot, ed.flipH, ed.flipV, ed.filter, ed.brightness
        );
    } else {
        cv.fillGradientV(photoX, photoY, photoW, photoH, lerpArgb(th.accent, 0xFF0F172Au, 1, 3), 0xFF1E293Bu);
        cv.drawCenteredText(cv.w / 2, photoY + photoH / 2 - (hi ? 8 : 4), "Loading photo...", 0xFFFFFFFFu, hi ? 2 : 1, photoW - 16);
    }

    // Always keep preview metrics synced when text is empty so entering Text starts cleanly
    if (ed.overlayText.empty()) {
        ed.previewPhotoW = static_cast<float>(photoW);
        ed.previewPhotoH = static_cast<float>(photoH);
    } else {
        const bool showBox = (ed.activeMode == PhotoEditorMode::MOVE_TEXT || ed.activeMode == PhotoEditorMode::TEXT_STYLE);
        drawEditorOverlayTextImpl(cv, photoX, photoY, photoW, photoH, ed, true, showBox, 0xFFFFFFFFu);
    }

    // Theme-matched bottom editor panel
    cv.fillRect(0, panelTopY, cv.w, panelH, th.chromeBg);
    cv.fillRect(0, panelTopY, cv.w, hi ? 2 : 1, th.divider);

    const int32_t sidePad = hi ? 12 : 4;
    const int32_t innerW = std::max(24, cv.w - sidePad * 2);

    switch (ed.activeMode) {
        case PhotoEditorMode::TOOLS: {
            static constexpr const char* kLabels[5] = {"Text", "Bright", "Filter", "Rotate", "Flip"};
            const int32_t gap = hi ? 8 : 3;
            const int32_t pillW = (innerW - gap * 4) / 5;
            const int32_t pillH = panelH - (hi ? 24 : 10);
            const int32_t pillY = panelTopY + (panelH - pillH) / 2;
            const float rad = hi ? 16.0f : 7.0f;
            const int32_t lblSc = hi ? 2 : 1;
            const int32_t iconR = hi ? 15 : 7;

            for (int32_t i = 0; i < 5; ++i) {
                const bool sel = (ed.activeToolIndex == i);
                const int32_t px = sidePad + i * (pillW + gap);
                cv.fillRoundRect(px, pillY, pillW, pillH, rad, sel ? th.focusBg : th.pillBg);
                cv.drawRoundBorder(px, pillY, pillW, pillH, rad, sel ? th.focusBorder : th.pillBorder, sel ? (hi ? 2.5f : 1.5f) : (hi ? 1.2f : 0.8f));
                const uint32_t fg = sel ? th.accent : th.textPrimary;
                drawEditorToolIcon(cv, i, px + pillW / 2, pillY + pillH / 2 - (hi ? 13 : 6), iconR, fg);
                cv.drawCenteredText(px + pillW / 2, pillY + pillH - (hi ? 28 : 13), kLabels[i], sel ? th.focusText : th.textSecondary, lblSc, pillW - 4);
            }
            break;
        }

        case PhotoEditorMode::MOVE_TEXT: {
            const int32_t sc = cv.pickFittingScale("Arrows move text • Hold faster", innerW - 12, hi ? 2 : 1, 1);
            const int32_t y1 = panelTopY + (panelH - (hi ? 44 : 20)) / 2;
            cv.drawCenteredText(cv.w / 2, y1, "Arrows move text", th.textPrimary, sc, innerW);
            cv.drawCenteredText(cv.w / 2, y1 + (hi ? 26 : 12), "Hold for faster • Left = Style", th.textSecondary, hi ? 2 : 1, innerW);
            break;
        }

        case PhotoEditorMode::TEXT_STYLE: {
            // Row 0: Style chips (Fill, Outline, Shadow)
            const int32_t rowGap = hi ? 10 : 4;
            const int32_t rowH = (panelH - (hi ? 22 : 10) - rowGap) / 2;
            const int32_t r0Y = panelTopY + (hi ? 10 : 4);
            const int32_t r1Y = r0Y + rowH + rowGap;

            const bool focusRow0 = (ed.styleRowFocus == 0);
            const int32_t chipGap = hi ? 10 : 4;
            const int32_t chipW = (innerW - chipGap * 2) / 3;
            const float chipRad = static_cast<float>(rowH) * 0.45f;
            for (int32_t i = 0; i < 3; ++i) {
                const bool sel = (static_cast<int32_t>(ed.textStyle) == i);
                const int32_t cx = sidePad + i * (chipW + chipGap);
                const uint32_t bg = sel ? (focusRow0 ? th.accent : th.focusBg) : th.pillBg;
                const uint32_t fg = sel ? (focusRow0 ? 0xFFFFFFFFu : th.focusText) : th.textPrimary;
                const uint32_t bd = (sel && focusRow0) ? th.accent : (sel ? th.focusBorder : th.pillBorder);
                cv.fillRoundRect(cx, r0Y, chipW, rowH, chipRad, bg);
                cv.drawRoundBorder(cx, r0Y, chipW, rowH, chipRad, bd, (sel && focusRow0) ? (hi ? 2.2f : 1.3f) : 1.0f);
                const char* lbl = NokiaPhotoEditorService::textStyleLabel(static_cast<PhotoEditorTextStyle>(i));
                const int32_t sc = hi ? 2 : 1;
                cv.drawCenteredText(cx + chipW / 2, r0Y + (rowH - 7 * sc) / 2, lbl, fg, sc, chipW - 8);
            }

            // Row 1: 6 circular color swatches
            const bool focusRow1 = (ed.styleRowFocus == 1);
            const int32_t swCount = 6;
            const int32_t swStep = innerW / swCount;
            const float swR = static_cast<float>(std::min(rowH / 2 - (hi ? 5 : 2), hi ? 18 : 8));
            const float swCy = static_cast<float>(r1Y) + static_cast<float>(rowH) * 0.5f;
            if (focusRow1) {
                cv.drawRoundBorder(sidePad - 2, r1Y - 1, innerW + 4, rowH + 2, chipRad, th.focusBorder, hi ? 1.8f : 1.0f);
            }
            for (int32_t i = 0; i < swCount; ++i) {
                const bool sel = (static_cast<int32_t>(ed.textColor) == i);
                const float swCx = static_cast<float>(sidePad + swStep * i + swStep / 2);
                const uint32_t fill = NokiaPhotoEditorService::textColorArgb(static_cast<PhotoEditorTextColor>(i));
                if (sel) {
                    cv.drawCircleRingAA(swCx, swCy, swR + (hi ? 5.0f : 2.5f), hi ? 2.6f : 1.4f, focusRow1 ? th.accent : th.textPrimary);
                }
                cv.drawFilledCircleAA(swCx, swCy, swR, fill);
                cv.drawCircleRingAA(swCx, swCy, swR, 1.0f, th.dark ? 0x66FFFFFFu : 0x44000000u);
            }
            break;
        }

        case PhotoEditorMode::BRIGHTNESS: {
            const int32_t barW = std::min(innerW - (hi ? 36 : 16), hi ? 380 : 190);
            const int32_t barH = hi ? 14 : 6;
            const int32_t barX = (cv.w - barW) / 2;
            const int32_t barY = panelTopY + (hi ? 34 : 16);
            const float barRad = static_cast<float>(barH) * 0.5f;

            // Track
            cv.fillRoundRect(barX, barY, barW, barH, barRad, th.pillBg);
            cv.drawRoundBorder(barX, barY, barW, barH, barRad, th.pillBorder, 1.0f);

            // Center tick & active fill from center
            const int32_t centerX = barX + barW / 2;
            const float norm = static_cast<float>(ed.brightness) / static_cast<float>(NokiaPhotoEditorService::kMaxBrightness);
            const int32_t thumbX = centerX + static_cast<int32_t>(std::lround(norm * static_cast<float>(barW) * 0.5f));
            if (ed.brightness > 0) {
                cv.fillRoundRect(centerX, barY, std::max(barH / 2, thumbX - centerX), barH, barRad, th.accent);
            } else if (ed.brightness < 0) {
                cv.fillRoundRect(thumbX, barY, std::max(barH / 2, centerX - thumbX), barH, barRad, th.accent);
            }
            cv.fillRect(centerX - 1, barY - (hi ? 4 : 2), hi ? 2 : 1, barH + (hi ? 8 : 4), th.textSecondary);
            const float thumbCy = static_cast<float>(barY) + static_cast<float>(barH) * 0.5f;
            cv.drawFilledCircleAA(static_cast<float>(thumbX), thumbCy, hi ? 12.0f : 5.5f, th.accent);
            cv.drawFilledCircleAA(static_cast<float>(thumbX), thumbCy, hi ? 5.0f : 2.2f, 0xFFFFFFFFu);

            const std::string pctStr = (ed.brightness > 0 ? "+" : "") + std::to_string(ed.brightness) + "%";
            const int32_t pctSc = hi ? 3 : 1;
            cv.drawCenteredText(cv.w / 2, barY + barH + (hi ? 20 : 10), pctStr, th.textPrimary, pctSc, innerW);
            break;
        }

        case PhotoEditorMode::FILTER: {
            const int32_t count = static_cast<int32_t>(PhotoEditorFilter::COUNT);
            const int32_t gap = hi ? 6 : 2;
            const int32_t chipW = (innerW - gap * (count - 1)) / count;
            const int32_t chipH = hi ? 56 : 26;
            const int32_t chipY = panelTopY + (panelH - chipH) / 2;
            const float rad = hi ? 14.0f : 6.0f;
            for (int32_t i = 0; i < count; ++i) {
                const bool sel = (static_cast<int32_t>(ed.filter) == i);
                const int32_t cx = sidePad + i * (chipW + gap);
                cv.fillRoundRect(cx, chipY, chipW, chipH, rad, sel ? th.accent : th.pillBg);
                cv.drawRoundBorder(cx, chipY, chipW, chipH, rad, sel ? th.accent : th.pillBorder, sel ? (hi ? 2.0f : 1.2f) : 1.0f);
                const char* lbl = NokiaPhotoEditorService::filterLabel(static_cast<PhotoEditorFilter>(i));
                const int32_t sc = cv.pickFittingScale(lbl, chipW - 4, hi ? 2 : 1, 1);
                cv.drawCenteredText(cx + chipW / 2, chipY + (chipH - 7 * sc) / 2, lbl, sel ? 0xFFFFFFFFu : th.textPrimary, sc, chipW - 2);
            }
            break;
        }

        case PhotoEditorMode::ROTATE: {
            const int32_t chipH = hi ? 62 : 28;
            const int32_t chipY = panelTopY + (panelH - chipH) / 2;
            const int32_t badgeW = hi ? 104 : 46;
            const int32_t gap = hi ? 12 : 6;
            const int32_t chipW = (innerW - badgeW - gap * 2) / 2;
            const float rad = hi ? 16.0f : 8.0f;
            const int32_t sc = hi ? 2 : 1;

            const bool focusL = (ed.rotateFocusIdx == 0);
            cv.fillRoundRect(sidePad, chipY, chipW, chipH, rad, focusL ? th.focusBg : th.pillBg);
            cv.drawRoundBorder(sidePad, chipY, chipW, chipH, rad, focusL ? th.focusBorder : th.pillBorder, focusL ? (hi ? 2.5f : 1.4f) : 1.0f);
            cv.drawCenteredText(sidePad + chipW / 2, chipY + (chipH - 7 * sc) / 2, "Left 90", focusL ? th.focusText : th.textPrimary, sc, chipW - 8);

            const std::string degStr = std::to_string(rot) + " deg";
            cv.drawCenteredText(cv.w / 2, chipY + (chipH - 7 * (hi ? 3 : 1)) / 2, degStr, th.accent, hi ? 3 : 1, badgeW);

            const int32_t rx = cv.w - sidePad - chipW;
            const bool focusR = (ed.rotateFocusIdx == 1);
            cv.fillRoundRect(rx, chipY, chipW, chipH, rad, focusR ? th.focusBg : th.pillBg);
            cv.drawRoundBorder(rx, chipY, chipW, chipH, rad, focusR ? th.focusBorder : th.pillBorder, focusR ? (hi ? 2.5f : 1.4f) : 1.0f);
            cv.drawCenteredText(rx + chipW / 2, chipY + (chipH - 7 * sc) / 2, "Right 90", focusR ? th.focusText : th.textPrimary, sc, chipW - 8);
            break;
        }

        case PhotoEditorMode::FLIP: {
            const int32_t gap = hi ? 14 : 6;
            const int32_t chipW = (innerW - gap) / 2;
            const int32_t chipH = hi ? 64 : 30;
            const int32_t chipY = panelTopY + (panelH - chipH) / 2;
            const float rad = hi ? 16.0f : 8.0f;
            const int32_t sc = hi ? 2 : 1;

            const bool focusH = (ed.flipFocusIdx == 0);
            const std::string hLbl = ed.flipH ? "Horizontal (ON)" : "Horizontal";
            cv.fillRoundRect(sidePad, chipY, chipW, chipH, rad, ed.flipH ? th.accent : (focusH ? th.focusBg : th.pillBg));
            cv.drawRoundBorder(sidePad, chipY, chipW, chipH, rad, focusH ? th.focusBorder : th.pillBorder, focusH ? (hi ? 2.5f : 1.4f) : 1.0f);
            cv.drawCenteredText(sidePad + chipW / 2, chipY + (chipH - 7 * sc) / 2, hLbl, ed.flipH ? 0xFFFFFFFFu : (focusH ? th.focusText : th.textPrimary), sc, chipW - 8);

            const int32_t vx = sidePad + chipW + gap;
            const bool focusV = (ed.flipFocusIdx == 1);
            const std::string vLbl = ed.flipV ? "Vertical (ON)" : "Vertical";
            cv.fillRoundRect(vx, chipY, chipW, chipH, rad, ed.flipV ? th.accent : (focusV ? th.focusBg : th.pillBg));
            cv.drawRoundBorder(vx, chipY, chipW, chipH, rad, focusV ? th.focusBorder : th.pillBorder, focusV ? (hi ? 2.5f : 1.4f) : 1.0f);
            cv.drawCenteredText(vx + chipW / 2, chipY + (chipH - 7 * sc) / 2, vLbl, ed.flipV ? 0xFFFFFFFFu : (focusV ? th.focusText : th.textPrimary), sc, chipW - 8);
            break;
        }
    }
}

} // namespace

void NokiaFramebufferRenderer::renderPhotoOverlayText(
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
) noexcept {
    if (pixels == nullptr || bufW < 16 || bufH < 16 || stridePx < bufW) return;
    const Canvas cv{pixels, stridePx, bufW, bufH, 1, 2, 1, isRtl};
    drawEditorOverlayTextImpl(cv, photoX, photoY, photoW, photoH, editorState, false, false, 0xFFFFFFFFu);
}

bool NokiaFramebufferRenderer::render(
    uint32_t* pixels,
    int32_t stridePx,
    int32_t width,
    int32_t height,
    const NokiaUiEngine& engine,
    const NokiaFbRenderState& state
) noexcept {
    if (pixels == nullptr || width < 64 || height < 64 || stridePx < width) {
        return false;
    }

    const bool hi = (width >= 400);
    const int32_t scale = std::clamp(width / 240, 1, 3);
    const int32_t textS = hi ? 3 : 1;
    const int32_t subTextS = hi ? 2 : 1;
    const Canvas cv{pixels, stridePx, width, height, scale, textS, subTextS, state.isRtl};

    if (state.mode == 6) {
        drawSleepOrAlwaysOnScreen(cv, state);
        return true;
    }

    const NokiaFbOverlayRenderCtx ovlCtx{
        pixels, stridePx, width, height, state.isRtl,
        state.accentArgb, state.headerArgb, adjustArgb(state.headerArgb, -36),
        state.screenBgArgb, state.textPrimaryArgb, state.textSecondaryArgb
    };

    if (state.mode == 9 && state.bootState == 1) {
        renderBootSplashScreen(ovlCtx, state);
        return true;
    }

    const auto screenId = engine.currentScreenId();
    const bool isStandby = (screenId == NokiaUiScreenId::STANDBY && state.mode == 0);
    const int32_t activeSel = (state.selectedIndex >= 0) ? state.selectedIndex : engine.currentSelectedIndex();
    const auto activeOv = engine.activeOverlay();

    const bool isVideoPlayer = (state.mode == 3 && state.heroStatus == "VIDEO_PLAYER");
    const bool videoHudOn = !isVideoPlayer || (state.bodyText.find("HUD=0") == std::string::npos);
    const bool videoHasStatusCard = isVideoPlayer && (state.bodyText.find("ERR=1") != std::string::npos || state.bodyText.find("PREP=0") != std::string::npos);
    const bool videoLand = isVideoPlayer && ((state.bodyText.find("LAND=1") != std::string::npos) || (width > height));

    if (isVideoPlayer && !videoHudOn && !videoHasStatusCard && activeOv == NokiaUiOverlayType::NONE) {
        cv.clearTransparentRect(0, 0, width, height);
        return true;
    }

    const int32_t statusH = ((isVideoPlayer && videoLand) || state.mode == 8) ? 0 : (hi ? 54 : 22 * scale);
    const int32_t headerH = (isVideoPlayer && videoLand) ? (hi ? 54 : 22 * scale) : (hi ? 66 : 26 * scale);
    const int32_t softH = (isVideoPlayer && videoLand) ? (hi ? 56 : 22 * scale) : (hi ? 68 : 26 * scale);
    const int32_t softY = height - softH;

    ThemeTokens th = deriveThemeTokens(state);
    if (isVideoPlayer) {
        th.dark = true;
        th.chromeBg = 0xFF0A0F18u;
        th.surfaceBg = 0xFF000000u;
        th.sheetBg = 0xFF0F1724u;
        th.divider = 0xFF1E293Bu;
        th.textPrimary = 0xFFFFFFFFu;
        th.textSecondary = 0xFF94A3B8u;
        th.focusBg = 0xFF1A2A42u;
        th.focusBorder = th.accent;
        th.focusText = 0xFFFFFFFFu;
        th.focusSub = 0xFFCBD5E1u;
        th.pillBg = 0xFF162133u;
        th.pillBorder = 0xFF334155u;
        th.grip = 0xFF475569u;
    }
    const uint32_t statusBg = th.chromeBg;
    const uint32_t statusFg = th.textPrimary;

    if (statusH > 0) {
        drawStatusBar(cv, statusH, statusBg, statusFg, state, !isStandby);
    }

    if (state.mode == 8) {
        renderSymbolPickerStage(ovlCtx, 0, softY, state);
    } else if (state.mode == 9) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (state.bootState == 5 ? "Crash recovery" : "Recovery");
        drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
        drawScrollingList(cv, statusH + headerH, softY, state.rowLabels, state.rowValues, activeSel, state, false, -1, false);
    } else if (state.mode == 10) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Enter text";
        const std::string badge = !state.headerBadge.empty() ? state.headerBadge : state.inputBadge;
        drawHeaderBar(cv, statusH, headerH, th, hdr, badge);
        renderTextInputStage(ovlCtx, statusH + headerH, softY, state);
    } else if (state.mode == 1) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
        drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
        if (state.stackedForm) {
            drawStackedForm(cv, statusH + headerH, softY, activeSel, state);
        } else {
            drawScrollingList(
                cv, statusH + headerH, softY,
                state.rowLabels, state.rowValues, activeSel, state,
                state.showRadioDots, state.activeRowIndex, state.showMainMenuIcons
            );
        }
    } else if (state.mode == 2) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
        drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
        drawDocumentView(cv, statusH + headerH, softY, state);
    } else if (state.mode == 3) {
        if (state.heroStatus == "IMAGE_EDITOR") {
            const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Edit photo";
            drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
            drawImageEditorScreen(cv, statusH + headerH, softY, th, state);
        } else if (state.heroStatus == "CAMERA_HUD") {
            const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Camera";
            drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
            renderCameraHudStage(ovlCtx, statusH + headerH, softY, state);
        } else if (state.heroStatus == "PHOTO_VIEWER") {
            const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Gallery";
            drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
            renderPhotoViewerStage(ovlCtx, statusH + headerH, softY, state);
        } else if (state.heroStatus == "BROWSER_HUD") {
            const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Internet";
            drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
            renderBrowserHudStage(ovlCtx, statusH + headerH, softY, state);
        } else if (isVideoPlayer && !videoHudOn && activeOv == NokiaUiOverlayType::NONE) {
            // Preparing/error card over clear video stage with no header/softkey chrome until tapped
            drawHeroScreen(cv, 0, height, state, activeSel);
            return true;
        } else if (state.headerTitle.empty() && (state.heroDarkSurface || state.heroStatus == "DIALER" || state.heroStatus == "ALARM_RINGING")) {
            drawHeroScreen(cv, statusH, softY, state, activeSel);
        } else {
            const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
            drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
            drawHeroScreen(cv, statusH + headerH, softY, state, activeSel);
        }
    } else if (state.mode == 4) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Calculator";
        drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
        drawCalculatorScreen(cv, statusH + headerH, softY, state);
    } else if (state.mode == 5) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Calendar";
        drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
        drawCalendarScreen(cv, statusH + headerH, softY, state, activeSel);
    } else if (state.mode == 7) {
        drawJ2meScreen(cv, statusH, softY, state);
    } else if (isStandby) {
        drawStandbyScreen(cv, statusH, softY, state);
    } else if (screenId == NokiaUiScreenId::MAIN_MENU) {
        const int32_t count = std::clamp(engine.currentItemCount() > 0 ? engine.currentItemCount() : 19, 1, 20);
        drawHeaderBar(cv, statusH, headerH, th, "Menu", "");
        if (engine.isMainMenuGridMode()) {
            drawMainMenuGrid(cv, statusH + headerH, softY, count, activeSel, state);
        } else {
            drawStaticScrollingList(cv, statusH + headerH, softY, kMainMenuLabels, count, activeSel, state, false, -1, true);
        }
    } else if (screenId == NokiaUiScreenId::SETTINGS_HOME) {
        const int32_t count = 19;
        drawHeaderBar(cv, statusH, headerH, th, "Settings", "");
        NokiaFbRenderState iconState = state;
        iconState.showChevrons = true;
        iconState.rowIcons.resize(static_cast<size_t>(count));
        for (int32_t i = 0; i < count; ++i) {
            iconState.rowIcons[static_cast<size_t>(i)] = static_cast<int32_t>(NokiaRowIcon::SET_PROFILES) + i;
        }
        drawStaticScrollingList(cv, statusH + headerH, softY, kSettingsLabels, count, activeSel, iconState);
    } else if (screenId == NokiaUiScreenId::MESSAGING_HOME) {
        const int32_t count = 15;
        drawHeaderBar(cv, statusH, headerH, th, "Messaging", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kMessagingLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::CALL_REGISTER_HOME) {
        const int32_t count = std::clamp(engine.currentItemCount() > 0 ? engine.currentItemCount() : 6, 1, 7);
        drawHeaderBar(cv, statusH, headerH, th, "Call log", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kCallRegisterLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::PROFILES_LIST) {
        const int32_t count = 6;
        int32_t activeIdx = 0;
        for (int32_t i = 0; i < count; ++i) {
            if (state.profileLabel == kProfileLabels[i]) { activeIdx = i; break; }
        }
        drawHeaderBar(cv, statusH, headerH, th, "Profiles", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kProfileLabels, count, activeSel, state, true, activeIdx, false);
    } else if (screenId == NokiaUiScreenId::MEDIA_HOME) {
        const int32_t count = 6;
        drawHeaderBar(cv, statusH, headerH, th, "Media", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kMediaLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::ORGANISER_HOME) {
        const int32_t count = 6;
        drawHeaderBar(cv, statusH, headerH, th, "Organiser", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kOrganiserLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::WEB_HOME) {
        const int32_t count = 8;
        drawHeaderBar(cv, statusH, headerH, th, "Internet", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kWebLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::GO_TO_SHORTCUTS) {
        const int32_t count = 12;
        drawHeaderBar(cv, statusH, headerH, th, "Go to", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kShortcutLabels, count, activeSel, state);
    } else {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
        drawHeaderBar(cv, statusH, headerH, th, hdr, state.headerBadge);
        drawGenericScreen(cv, statusH + headerH, softY, engine, state);
    }

    NokiaUiSoftkeys sk = engine.currentSoftkeys();
    const bool isFullOverlay = (state.mode == 3 && state.headerTitle.empty() && (state.heroDarkSurface || state.heroStatus == "DIALER" || state.heroStatus == "ALARM_RINGING"));
    const bool hasCustomSoftkeys = !state.softLeft.empty() || !state.softCenter.empty() || !state.softRight.empty();
    if (isFullOverlay || hasCustomSoftkeys) {
        sk.left = state.softLeft;
        sk.center = state.softCenter;
        sk.right = state.softRight;
    }
    const bool isBottomSheet = (activeOv == NokiaUiOverlayType::DIALOG || activeOv == NokiaUiOverlayType::CONTEXT_MENU);
    if (!isBottomSheet) {
        drawSoftkeyBar(cv, softY, softH, th, sk);
    }
    drawOverlays(cv, softY, engine, state, sk);
    if (!state.toastMessage.empty() && !isBottomSheet && state.mode != 6) {
        const int32_t marginX = hi ? 20 : 8;
        const int32_t padX = hi ? 22 : 10;
        const int32_t tSc = hi ? cv.subTextS : 1;
        const int32_t maxPillW = std::max(48, width - marginX * 2);
        const int32_t maxTextW = std::max(24, maxPillW - padX * 2);
        const std::string label = cv.clipText(state.toastMessage, maxTextW, tSc);
        const int32_t textW = cv.textWidth(label, tSc);
        const int32_t glyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? Canvas::ttfPixelHeight(tSc) : (7 * tSc);
        const int32_t pillW = std::clamp(textW + padX * 2, hi ? 84 : 44, maxPillW);
        const int32_t pillH = glyphH + (hi ? 20 : 8);
        const int32_t pillX = (width - pillW) / 2;
        const int32_t pillY = std::max(hi ? 12 : 6, softY - pillH - (hi ? 14 : 6));
        const float pillRad = static_cast<float>(pillH) * 0.5f;
        const uint32_t pillFill = th.dark ? adjustArgb(th.sheetBg, 22) : th.focusBg;
        const uint32_t pillFg = th.dark ? th.textPrimary : th.focusText;
        cv.fillRoundRect(pillX, pillY + (hi ? 3 : 1), pillW, pillH, pillRad, 0xFF000000u, th.dark ? 110u : 45u);
        cv.fillRoundRect(pillX, pillY, pillW, pillH, pillRad, pillFill, 245u);
        cv.drawRoundBorder(pillX, pillY, pillW, pillH, pillRad, th.accent, hi ? 1.8f : 1.0f);
        cv.drawCenteredText(pillX + pillW / 2, pillY + (pillH - glyphH) / 2, label, pillFg, tSc, maxTextW);
    }
    return true;
}

} // namespace nokia
