#include "NokiaFramebufferRenderer.hpp"
#include "NokiaDisplayEngine.hpp"
#include "NokiaFbIcons.hpp"
#include "NokiaFontEngine.hpp"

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
        return sc * 7 + (sc <= 3 ? 4 : 6);
    }

    [[nodiscard]] int32_t textWidth(std::string_view str, int32_t scale) const noexcept {
        if (str.empty()) return 0;
        const int32_t sc = std::max<int32_t>(1, scale);
        const auto& fe = NokiaFontEngine::instance();
        if (fe.hasAnyFontLoaded()) {
            return fe.measureTextWidth(str, ttfPixelHeight(sc), isRtl);
        }
        return static_cast<int32_t>(NokiaFontEngine::utf8Length(str)) * (6 * sc) - sc;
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
                } else {
                    const char fbCh = (sg.codepoint >= 32u && sg.codepoint <= 126u) ? static_cast<char>(sg.codepoint) : '?';
                    drawChar(penX, y, fbCh, argb, sc);
                    penX += 6 * sc;
                }
            }
            return;
        }
        int32_t cx = x;
        for (char ch : clipped) {
            drawChar(cx, y, ch, argb, sc);
            cx += 6 * sc;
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

constexpr const char* kSettingsLabels[20] = {
    "Profiles", "Tones", "Display", "Date & time",
    "Shortcuts", "Connectivity", "Location", "Call settings",
    "Dual SIM", "Phone", "Enhancements", "Configuration",
    "Security", "Accessibility", "Emerg. alerts", "Permissions",
    "SW update", "Memory", "Device info", "Restore fact."
};

constexpr const char* kDisplaySettingsLabels[14] = {
    "Wallpaper", "Theme", "Menu view", "Active stdby",
    "Font colour", "Font size", "Nav icons", "Brightness",
    "Screen timeout", "Always-on", "Screen saver", "Power saver",
    "App res.", "Game scaling"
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

constexpr const char* kProfileLabels[5] = {
    "General", "Silent", "Meeting", "Outdoor", "Pager"
};

constexpr const char* kMediaLabels[6] = {
    "Camera", "Video rec.", "Music player", "Equalizer", "FM Radio", "Voice rec."
};

constexpr const char* kOrganiserLabels[5] = {
    "To-do list", "Notes", "Timer", "Stopwatch", "Flashlight"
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
    if (route.empty()) return "Nokia OS";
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
    cv.fillGradientV(0, 0, cv.w, barH, adjustArgb(barBg, 18), barBg);
    cv.fillDimRect(0, 0, cv.w, barH / 2, 0xFFFFFFFFu, 14);
    cv.fillRect(0, barH - s, cv.w, s, adjustArgb(barBg, 38));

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
            const uint32_t col = (i < bars) ? fg : adjustArgb(barBg, 68);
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
    cv.fillRoundRect(bx + 1, by + 1, batW - 2, batH - 2, hi ? 3.5f : 1.5f * s, 0xFF060A0Fu, 120);
    cv.drawRoundBorder(bx, by, batW, batH, hi ? 4.5f : 2.0f * s, fg, hi ? 2.2f : static_cast<float>(s));
    cv.fillRoundRect(bx + batW, by + (hi ? 6 : 3 * s), hi ? 5 : 2 * s, batH - (hi ? 12 : 6 * s), hi ? 2.0f : 1.0f, fg);
    const int32_t pct = std::clamp(st.batteryPercent, 0, 100);
    const int32_t segCount = 4;
    const int32_t litSegs = pct <= 0 ? 0 : std::clamp((pct + 24) / 25, 1, segCount);
    const int32_t pad = hi ? 4 : 2 * s;
    const int32_t segGap = hi ? 3 : s;
    const int32_t innerW = batW - 2 * pad - (segCount - 1) * segGap;
    const int32_t segW = std::max(hi ? 6 : 2 * s, innerW / segCount);
    const uint32_t batCol = st.charging ? 0xFF69F0AEu : (pct <= 20 ? 0xFFFF5252u : (pct <= 45 ? 0xFFFFD54Fu : 0xFF4CD964u));
    for (int32_t i = 0; i < litSegs; ++i) {
        const int32_t segX = bx + pad + i * (segW + segGap);
        cv.fillRoundRect(segX, by + pad, segW, batH - 2 * pad, hi ? 1.5f : 0.8f * s, batCol);
    }

    if (st.charging) {
        // Subtle bright charging bolt glyph to the left of clock/battery
        const int32_t lx = bx - (hi ? 16 : 6 * s);
        const int32_t ly = by + (hi ? 2 : 1);
        cv.drawSegmentAA(static_cast<float>(lx + (hi ? 6 : 2)), static_cast<float>(ly),
                         static_cast<float>(lx), static_cast<float>(ly + (hi ? 11 : 4)), hi ? 2.6f : 1.2f, 0xFFFFEB3Bu);
        cv.drawSegmentAA(static_cast<float>(lx), static_cast<float>(ly + (hi ? 10 : 4)),
                         static_cast<float>(lx + (hi ? 7 : 3)), static_cast<float>(ly + (hi ? 10 : 4)), hi ? 2.6f : 1.2f, 0xFFFFEB3Bu);
        cv.drawSegmentAA(static_cast<float>(lx + (hi ? 7 : 3)), static_cast<float>(ly + (hi ? 10 : 4)),
                         static_cast<float>(lx + (hi ? 1 : 0)), static_cast<float>(ly + (hi ? 20 : 8)), hi ? 2.6f : 1.2f, 0xFFFFEB3Bu);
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
    if (st.silent) {
        const int32_t silSc = hi ? 2 : 1;
        const int32_t pw = hi ? 56 : 22 * s;
        const int32_t ph = hi ? 26 : 10 * s;
        const int32_t py = (barH - ph) / 2;
        cv.fillRoundRect(leftCursor, py, pw, ph, static_cast<float>(ph) * 0.5f, 0xFFFF5252u, 195);
        cv.drawCenteredText(leftCursor + pw / 2, py + (ph - 7 * silSc) / 2, "SIL", 0xFFFFFFFFu, silSc, pw - 4);
    }

    if (showClock && !st.clockText.empty()) {
        const int32_t clockRight = bx - (st.charging ? (hi ? 26 : 11 * s) : (hi ? 14 : 5 * s));
        cv.drawRightText(clockRight, (barH - 7 * cv.subTextS) / 2, st.clockText, fg, cv.subTextS, hi ? 168 : 82 * s);
    }
}

bool isNumericCountBadge(std::string_view badge) {
    if (badge.empty()) return false;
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

void drawHeaderBar(const Canvas& cv, int32_t y, int32_t h, uint32_t topArgb, uint32_t botArgb, std::string_view title, std::string_view rawBadge) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    const std::string_view badge = isNumericCountBadge(rawBadge) ? std::string_view() : rawBadge;
    cv.fillGradientV(0, y, cv.w, h, topArgb, botArgb);
    cv.fillDimRect(0, y, cv.w, h / 2 - s, 0xFFFFFFFFu, 26);
    cv.fillRect(0, y, cv.w, s, adjustArgb(topArgb, 42));
    cv.fillRect(0, y + h - s, cv.w, s, adjustArgb(botArgb, -42));

    const int32_t sidePad = hi ? 20 : 10 * s;
    const int32_t badgeSc = hi ? 2 : 1;
    const int32_t badgeTextW = badge.empty() ? 0 : cv.textWidth(badge, badgeSc);
    const int32_t badgePadX = hi ? 14 : 6 * s;
    const int32_t badgePillW = badge.empty() ? 0 : (badgeTextW + badgePadX * 2);
    const int32_t badgePillH = hi ? 34 : 15 * s;
    const int32_t titleMaxW = std::max(40, cv.w - sidePad * 2 - (badge.empty() ? 0 : badgePillW + sidePad / 2));
    const int32_t titleSc = cv.pickFittingScale(title, titleMaxW, cv.textS, cv.subTextS);
    const int32_t textY = y + (h - 7 * titleSc) / 2;
    const int32_t bPillY = y + (h - badgePillH) / 2;

    if (cv.isRtl) {
        cv.drawRightText(cv.w - sidePad, textY + s, title, 0xFF041020u, titleSc, titleMaxW);
        cv.drawRightText(cv.w - sidePad, textY, title, 0xFFFFFFFFu, titleSc, titleMaxW);
        if (!badge.empty()) {
            cv.fillRoundRect(sidePad, bPillY, badgePillW, badgePillH, static_cast<float>(badgePillH) * 0.5f, 0xFF000000u, 72);
            cv.drawRoundBorder(sidePad, bPillY, badgePillW, badgePillH, static_cast<float>(badgePillH) * 0.5f, 0xFFFFFFFFu, hi ? 1.2f : 0.8f);
            cv.drawCenteredText(sidePad + badgePillW / 2, bPillY + (badgePillH - 7 * badgeSc) / 2, badge, 0xFFF0F6FFu, badgeSc, badgePillW - 4);
        }
    } else {
        cv.drawText(sidePad, textY + s, title, 0xFF041020u, titleSc, titleMaxW);
        cv.drawText(sidePad, textY, title, 0xFFFFFFFFu, titleSc, titleMaxW);
        if (!badge.empty()) {
            const int32_t bPillX = cv.w - sidePad - badgePillW;
            cv.fillRoundRect(bPillX, bPillY, badgePillW, badgePillH, static_cast<float>(badgePillH) * 0.5f, 0xFF000000u, 72);
            cv.drawRoundBorder(bPillX, bPillY, badgePillW, badgePillH, static_cast<float>(badgePillH) * 0.5f, 0xFFFFFFFFu, hi ? 1.2f : 0.8f);
            cv.drawCenteredText(bPillX + badgePillW / 2, bPillY + (badgePillH - 7 * badgeSc) / 2, badge, 0xFFF0F6FFu, badgeSc, badgePillW - 4);
        }
    }
}

void drawSoftkeyBar(const Canvas& cv, int32_t y, int32_t h, uint32_t topArgb, uint32_t botArgb, const NokiaUiSoftkeys& sk, bool isDarkTheme) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    if (isDarkTheme) {
        // Authentic Nokia C2-01 crisp pearl-white bottom softkey bar on dark themes
        const int32_t insetX = hi ? 6 : 3 * s;
        const int32_t insetY = hi ? 4 : 2 * s;
        cv.fillRect(0, y, cv.w, h, adjustArgb(botArgb, -12));
        cv.fillRoundGradientV(
            insetX, y + insetY,
            cv.w - insetX * 2, h - insetY * 2,
            hi ? 12.0f : 5.0f * s,
            0xFFFFFFFFu, 0xFFD9E3F0u
        );
        cv.drawRoundBorder(
            insetX, y + insetY,
            cv.w - insetX * 2, h - insetY * 2,
            hi ? 12.0f : 5.0f * s,
            0xFFFFFFFFu, hi ? 1.4f : 0.8f
        );
    } else {
        cv.fillGradientV(0, y, cv.w, h, topArgb, botArgb);
        cv.fillDimRect(0, y, cv.w, h / 2 - s, 0xFFFFFFFFu, 26);
        cv.fillRect(0, y, cv.w, s, adjustArgb(topArgb, 56));
    }

    const int32_t pad = hi ? 14 : 6 * s;
    const int32_t usableW = std::max(72, cv.w - pad * 2);
    const int32_t sideMax = std::max(24, usableW / 3);
    const int32_t centerMax = std::max(24, usableW / 3 + (hi ? 16 : 6 * s));
    const uint32_t sideFg = isDarkTheme ? adjustArgb(botArgb, -24) : 0xFFF2F7FFu;
    const uint32_t centerFg = isDarkTheme ? 0xFF0A1628u : 0xFFFFFFFFu;
    const uint32_t shadowCol = isDarkTheme ? 0xFFFFFFFFu : 0xFF041020u;

    // Shared balanced scale across all softkeys so no label looks oversized or tiny
    int32_t sharedSc = cv.textS;
    if (!sk.left.empty()) {
        sharedSc = std::min(sharedSc, cv.pickFittingScale(sk.left, sideMax, cv.textS, cv.subTextS));
    }
    if (!sk.center.empty()) {
        sharedSc = std::min(sharedSc, cv.pickFittingScale(sk.center, centerMax, cv.textS, cv.subTextS));
    }
    if (!sk.right.empty()) {
        sharedSc = std::min(sharedSc, cv.pickFittingScale(sk.right, sideMax, cv.textS, cv.subTextS));
    }
    const int32_t ty = y + (h - 7 * sharedSc) / 2;

    if (!sk.left.empty()) {
        if (!isDarkTheme) cv.drawText(pad, ty + s, sk.left, shadowCol, sharedSc, sideMax);
        cv.drawText(pad, ty, sk.left, sideFg, sharedSc, sideMax);
    }
    if (!sk.center.empty()) {
        cv.drawCenteredText(cv.w / 2, ty + s, sk.center, isDarkTheme ? 0xFFFFFFFFu : shadowCol, sharedSc, centerMax);
        cv.drawCenteredText(cv.w / 2, ty, sk.center, centerFg, sharedSc, centerMax);
    }
    if (!sk.right.empty()) {
        if (!isDarkTheme) cv.drawRightText(cv.w - pad, ty + s, sk.right, shadowCol, sharedSc, sideMax);
        cv.drawRightText(cv.w - pad, ty, sk.right, sideFg, sharedSc, sideMax);
    }
}

void drawStandbyScreen(const Canvas& cv, int32_t topY, int32_t botY, const NokiaFbRenderState& st) {
    const int32_t s = cv.s;
    const bool hi = (cv.w >= 400);
    const int32_t bh = std::max(1, botY - topY);

    if (st.wallpaperPixels != nullptr && st.wallpaperWidth > 0 && st.wallpaperHeight > 0 && st.wallpaperStridePx >= st.wallpaperWidth) {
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
            const int32_t scrimAlpha = (dy < (bh * 3) / 5) ? 46 : 24;
            const int32_t keep = 255 - scrimAlpha;
            for (int32_t dx = 0; dx < cv.w; ++dx) {
                const int32_t sx = std::clamp(
                    static_cast<int32_t>(cropX + (static_cast<int64_t>(dx) * cropW) / dstW),
                    0,
                    st.wallpaperWidth - 1
                );
                const uint32_t px = sRow[sx];
                const uint8_t r = static_cast<uint8_t>((static_cast<int32_t>(px & 0xFFu) * keep) / 255);
                const uint8_t g = static_cast<uint8_t>((static_cast<int32_t>((px >> 8) & 0xFFu) * keep) / 255);
                const uint8_t b = static_cast<uint8_t>((static_cast<int32_t>((px >> 16) & 0xFFu) * keep) / 255);
                dRow[dx] = packRgbaBytes(r, g, b, 255u);
            }
        }
    } else {
        const uint32_t wallTop = adjustArgb(st.headerArgb, 24);
        const uint32_t wallBot = adjustArgb(st.headerArgb, -58);
        cv.fillGradientV(0, topY, cv.w, bh, wallTop, wallBot);

        // Soft atmospheric radial light orbs reminiscent of Nokia Blue Silk Wave
        cv.drawSoftGlowCircle(cv.w * 0.22f, topY + bh * 0.26f, cv.w * 0.52f, adjustArgb(st.accentArgb, 55), 88);
        cv.drawSoftGlowCircle(cv.w * 0.80f, topY + bh * 0.62f, cv.w * 0.45f, 0xFFFFFFFFu, 36);
    }

    // Huge bold digital clock with AM/PM inline in exact same font scale & spacing as Lock Screen
    const int32_t clockScale = hi ? cv.pickFittingScale(st.clockText, cv.w - 28, 9, 5) : 2;
    const int32_t clockY = topY + bh / 5;
    cv.drawCenteredText(cv.w / 2 + s, clockY + s, st.clockText, 0xFF000000u, clockScale, cv.w - 20);
    cv.drawCenteredText(cv.w / 2, clockY, st.clockText, 0xFFFFFFFFu, clockScale, cv.w - 20);

    const int32_t afterClockY = clockY + 7 * clockScale;

    // Date line
    const int32_t dateSc = hi ? cv.pickFittingScale(st.dateText, cv.w - 40, 3, 2) : 1;
    const int32_t dateY = afterClockY + (hi ? 22 : 10 * s);
    cv.drawCenteredText(cv.w / 2, dateY + s, st.dateText, 0xFF051324u, dateSc, cv.w - 28);
    cv.drawCenteredText(cv.w / 2, dateY, st.dateText, 0xFFE3F0FFu, dateSc, cv.w - 28);

    // Carrier name
    const int32_t opSc = hi ? cv.pickFittingScale(st.operatorName, cv.w - 48, 4, 3) : 2;
    const int32_t opY = dateY + 7 * dateSc + (hi ? 52 : 26 * s);
    cv.drawCenteredText(cv.w / 2, opY + s, st.operatorName, 0xFF051324u, opSc, cv.w - 32);
    cv.drawCenteredText(cv.w / 2, opY, st.operatorName, 0xFFFFFFFFu, opSc, cv.w - 32);

    // Glossy rounded profile pill
    const int32_t pillSc = hi ? cv.pickFittingScale(st.profileLabel, cv.w - 96, 3, 2) : 1;
    const int32_t pillW = std::min(cv.w - (hi ? 60 : 40 * s), std::max(hi ? 210 : 88 * s, cv.textWidth(st.profileLabel, pillSc) + (hi ? 56 : 28 * s)));
    const int32_t pillH = hi ? 54 : 20 * s;
    const int32_t pillX = (cv.w - pillW) / 2;
    const int32_t pillY = opY + 7 * opSc + (hi ? 34 : 18 * s);
    cv.fillRoundRect(pillX, pillY, pillW, pillH, static_cast<float>(pillH) * 0.5f, 0xFF000000u, 85);
    cv.drawRoundBorder(pillX, pillY, pillW, pillH, static_cast<float>(pillH) * 0.5f, adjustArgb(st.accentArgb, 75), hi ? 2.2f : static_cast<float>(s));
    cv.drawCenteredText(cv.w / 2, pillY + (pillH - 7 * pillSc) / 2, st.profileLabel, 0xFFEFF6FFu, pillSc, pillW - 20);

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
    const bool dark = isDarkColor(st.screenBgArgb);
    if (showMainMenuIcons) {
        drawNokiaSilkWaveBg(cv, topY, botY, st.screenBgArgb, st.accentArgb, dark);
    } else {
        cv.fillRect(0, topY, cv.w, botY - topY, st.screenBgArgb);
    }

    const int32_t count = static_cast<int32_t>(labels.size());
    if (count <= 0) {
        cv.drawCenteredText(cv.w / 2, topY + (botY - topY) / 2 - 7 * cv.textS / 2, "(Empty)", st.textSecondaryArgb, cv.textS);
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
    const uint32_t hlTop = adjustArgb(st.accentArgb, 30);
    const uint32_t hlBot = adjustArgb(st.accentArgb, -22);
    const uint32_t divCol = dark ? adjustArgb(st.screenBgArgb, 24) : adjustArgb(st.screenBgArgb, -20);

    const bool hasRowIcons = !st.rowIcons.empty() && !showMainMenuIcons;
    for (int32_t slot = 0; slot < maxVis && (first + slot) < count; ++slot) {
        const int32_t idx = first + slot;
        const int32_t ry = listStartY + slot * rowH;
        const bool focused = (idx == sel);
        const int32_t barPct = (static_cast<size_t>(idx) < st.rowBarPercents.size())
            ? st.rowBarPercents[static_cast<size_t>(idx)]
            : -1;
        const bool isBarRow = (barPct >= 0);

        if (focused) {
            const int32_t rx = hi ? 10 : 5;
            const int32_t rry = ry + (hi ? 3 : 1);
            const int32_t rrw = cv.w - rx - rightPad;
            const int32_t rrh = rowH - (hi ? 6 : 2);
            const float rrRad = hi ? 14.0f : 6.0f;
            // Subtle drop shadow beneath active pill row
            cv.fillRoundRect(rx, rry + (hi ? 3 : 1), rrw, rrh, rrRad, 0xFF000000u, dark ? 95 : 42);
            if (dark) {
                // Authentic Nokia C2-01 crisp pearl-white highlight bar on dark list themes
                cv.fillRoundGradientV(rx, rry, rrw, rrh, rrRad, 0xFFFFFFFFu, 0xFFD9E6F5u);
                cv.drawRoundBorder(rx, rry, rrw, rrh, rrRad, 0xFFFFFFFFu, hi ? 1.8f : 1.0f);
            } else {
                cv.fillRoundGradientV(rx, rry, rrw, rrh, rrRad, hlTop, hlBot);
                cv.fillDimRect(rx + (hi ? 6 : 3), rry + 1, rrw - (hi ? 12 : 6), rrh / 2 - 1, 0xFFFFFFFFu, 28);
                cv.drawRoundBorder(rx, rry, rrw, rrh, rrRad, adjustArgb(st.accentArgb, -28), hi ? 1.4f : 0.8f);
            }
        } else if (isBarRow) {
            const uint32_t cardBg = dark ? adjustArgb(st.screenBgArgb, 16) : 0xFFFFFFFFu;
            const uint32_t cardBorder = dark ? adjustArgb(st.screenBgArgb, 38) : adjustArgb(st.screenBgArgb, -24);
            cv.fillRoundRect(
                hi ? 10 : 5, ry + (hi ? 3 : 1),
                cv.w - (hi ? 10 : 5) - rightPad, rowH - (hi ? 6 : 2),
                hi ? 12.0f : 5.0f, cardBg
            );
            cv.drawRoundBorder(
                hi ? 10 : 5, ry + (hi ? 3 : 1),
                cv.w - (hi ? 10 : 5) - rightPad, rowH - (hi ? 6 : 2),
                hi ? 12.0f : 5.0f, cardBorder, hi ? 1.5f : 1.0f
            );
        } else {
            cv.fillRect(hi ? 20 : 10, ry + rowH - s, cv.w - (hi ? 26 : 14) - rightPad, s, divCol);
        }

        const uint32_t txtCol = focused ? (dark ? adjustArgb(st.headerArgb, -55) : 0xFFFFFFFFu) : st.textPrimaryArgb;
        const uint32_t subCol = focused ? (dark ? st.accentArgb : 0xFFDCEBFFu) : st.accentArgb;
        int32_t tx = hi ? 22 : 12;
        int32_t rowRightX = cv.w - rightPad - (hi ? 16 : 8);
        if (showMainMenuIcons) {
            const float iconSz = hi ? 52.0f : 19.0f;
            drawNokiaMenuIconGlossy(
                cv.pixels, cv.stride, cv.w, cv.h,
                static_cast<float>(tx) + iconSz * 0.5f,
                static_cast<float>(ry + rowH / 2),
                iconSz, idx, focused, adjustArgb(st.accentArgb, 60)
            );
            tx += hi ? 66 : 26;
        } else if (hasRowIcons) {
            const int32_t rawIcon = (static_cast<size_t>(idx) < st.rowIcons.size()) ? st.rowIcons[static_cast<size_t>(idx)] : 0;
            const float iconSz = hi ? 50.0f : 20.0f;
            const int32_t iconSlotW = hi ? 62 : 25;
            if (rawIcon > 0) {
                const float icx = cv.isRtl
                    ? (static_cast<float>(rowRightX) - iconSz * 0.5f)
                    : (static_cast<float>(hi ? 18 : 8) + iconSz * 0.5f);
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
                rowRightX -= iconSlotW;
            } else {
                tx = (hi ? 18 : 8) + iconSlotW;
            }
        } else if (showRadioDot) {
            const int32_t ds = hi ? 24 : 9;
            const int32_t dy = ry + (rowH - ds) / 2;
            cv.drawRoundBorder(tx, dy, ds, ds, ds * 0.5f, txtCol, hi ? 2.4f : 1.0f);
            if (idx == activeHighlightRow) {
                const int32_t ins = hi ? 6 : 2;
                cv.fillRoundRect(tx + ins, dy + ins, ds - 2 * ins, ds - 2 * ins, (ds - 2 * ins) * 0.5f, (focused && !dark) ? 0xFFFFFFFFu : st.accentArgb);
            }
            tx += ds + (hi ? 16 : 5);
        }

        const std::string_view label = labels[static_cast<size_t>(idx)];
        const std::string_view val = (static_cast<size_t>(idx) < values.size()) ? std::string_view(values[static_cast<size_t>(idx)]) : std::string_view();
        const int32_t innerW = std::max(32, rowRightX - tx);

        if (isBarRow) {
            // Spacious Nokia S40 storage drive card:
            // Line 1: Drive title + right-aligned % used
            // Line 2: Glossy color-coded storage bar
            // Line 3: Actual used / total / free summary
            const int32_t clampedPct = std::clamp(barPct, 0, 100);
            const std::string pctText = std::to_string(clampedPct) + "%";
            const int32_t titleSc = cv.subTextS;
            const int32_t pctSc = hi ? 2 : 1;
            const int32_t statsSc = hi ? 2 : 1;
            const int32_t topLineY = ry + (hi ? 13 : 3);
            const int32_t pctW = cv.textWidth(pctText, pctSc);
            if (cv.isRtl) {
                cv.drawRightText(rowRightX, topLineY, label, txtCol, titleSc, std::max(24, innerW - pctW - (hi ? 12 : 4)));
                cv.drawText(tx, topLineY, pctText, subCol, pctSc, pctW + 6);
            } else {
                cv.drawText(tx, topLineY, label, txtCol, titleSc, std::max(24, innerW - pctW - (hi ? 12 : 4)));
                cv.drawRightText(rowRightX, topLineY, pctText, subCol, pctSc, pctW + 6);
            }

            const int32_t barY = ry + (hi ? 37 : 11);
            const int32_t barH = hi ? 10 : 4;
            const uint32_t trackCol = focused
                ? (dark ? 0xFFC5D0DEu : 0xFF0A2E66u)
                : (dark ? adjustArgb(st.screenBgArgb, 36) : 0xFFE2E8F0u);
            const uint32_t fillCol = (focused && !dark)
                ? 0xFFFFFFFFu
                : (clampedPct >= 90 ? 0xFFDC2626u : (clampedPct >= 75 ? 0xFFD97706u : st.accentArgb));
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
                const uint32_t statsCol = focused ? (dark ? adjustArgb(st.headerArgb, -30) : 0xFFE3F2FDu) : st.textSecondaryArgb;
                if (cv.isRtl) {
                    cv.drawRightText(rowRightX, statsY, val, statsCol, fitSc, innerW);
                } else {
                    cv.drawText(tx, statsY, val, statsCol, fitSc, innerW);
                }
            }
        } else if (val.empty()) {
            const int32_t lsc = cv.pickFittingScale(label, innerW, cv.textS, cv.subTextS);
            if (cv.isRtl) {
                cv.drawRightText(rowRightX, ry + (rowH - 7 * lsc) / 2, label, txtCol, lsc, innerW);
            } else {
                cv.drawText(tx, ry + (rowH - 7 * lsc) / 2, label, txtCol, lsc, innerW);
            }
        } else {
            const int32_t labelW = cv.textWidth(label, cv.textS);
            const int32_t valW = cv.textWidth(val, cv.subTextS);
            if (labelW + valW + (hi ? 24 : 8) <= innerW) {
                if (cv.isRtl) {
                    cv.drawRightText(rowRightX, ry + (rowH - 7 * cv.textS) / 2, label, txtCol, cv.textS, innerW - valW - (hi ? 16 : 6));
                    cv.drawText(tx, ry + (rowH - 7 * cv.subTextS) / 2, val, subCol, cv.subTextS, valW + 8);
                } else {
                    cv.drawText(tx, ry + (rowH - 7 * cv.textS) / 2, label, txtCol, cv.textS, innerW - valW - (hi ? 16 : 6));
                    cv.drawRightText(rowRightX, ry + (rowH - 7 * cv.subTextS) / 2, val, subCol, cv.subTextS, valW + 8);
                }
            } else {
                // Two-line spacious stack: title top, live value bottom
                const int32_t lsc = cv.pickFittingScale(label, innerW, cv.subTextS, 1);
                const int32_t vsc = hi ? 2 : 1;
                const int32_t totalTextH = 7 * lsc + (hi ? 8 : 3) + 7 * vsc;
                const int32_t ty = ry + (rowH - totalTextH) / 2;
                const uint32_t stackValCol = focused ? (dark ? adjustArgb(st.headerArgb, -25) : 0xFFE3F2FDu) : st.textSecondaryArgb;
                if (cv.isRtl) {
                    cv.drawRightText(rowRightX, ty, label, txtCol, lsc, innerW);
                    cv.drawRightText(rowRightX, ty + 7 * lsc + (hi ? 8 : 3), val, stackValCol, vsc, innerW);
                } else {
                    cv.drawText(tx, ty, label, txtCol, lsc, innerW);
                    cv.drawText(tx, ty + 7 * lsc + (hi ? 8 : 3), val, stackValCol, vsc, innerW);
                }
            }
        }
    }

    if (hasScroll) {
        const int32_t trackW = hi ? 4 : 2;
        const int32_t thumbW = hi ? 8 : 4;
        const int32_t trackX = cv.w - (hi ? 11 : 5);
        const int32_t trackY = topY + (hi ? 10 : 5);
        const int32_t trackH = botY - topY - (hi ? 20 : 10);
        cv.fillRoundRect(trackX + (thumbW - trackW) / 2, trackY, trackW, trackH, trackW * 0.5f, dark ? 0xFF6B7788u : divCol);
        const int32_t thumbH = std::max(hi ? 38 : 16, (trackH * maxVis) / count);
        const int32_t maxOffset = std::max(1, count - maxVis);
        const int32_t thumbY = trackY + ((trackH - thumbH) * first) / maxOffset;
        cv.fillRoundRect(trackX, thumbY, thumbW, thumbH, thumbW * 0.5f, dark ? 0xFFF2F6FCu : st.accentArgb);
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
    const bool dark = isDarkColor(st.screenBgArgb);
    // Sweeping glossy Nokia 2700c / S40 silk wave grid background
    drawNokiaSilkWaveBg(cv, topY, botY, st.screenBgArgb, st.accentArgb, dark);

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
    const int32_t labelH = hi ? 26 : 12;
    const float baseIconSz = static_cast<float>(std::min(cellW - (hi ? 34 : 18), cellH - labelH - (hi ? 24 : 11)));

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
                const int32_t cx0 = x + (hi ? 5 : 3);
                const int32_t cy0 = y + (hi ? 3 : 2);
                const int32_t cw0 = cellW - (hi ? 10 : 6);
                const int32_t ch0 = cellH - (hi ? 6 : 4);
                const float cRad = hi ? 16.0f : 8.0f;
                // Soft contact shadow under selected tile card
                cv.fillRoundRect(cx0, cy0 + (hi ? 4 : 2), cw0, ch0, cRad, 0xFF000000u, dark ? 110 : 44);
                if (dark) {
                    // Iconic Nokia 2700c crisp pearl-white vertical focus tile card
                    cv.fillRoundGradientV(cx0, cy0, cw0, ch0, cRad, 0xFFFFFFFFu, 0xFFD5DCE5u, 242);
                    cv.drawRoundBorder(cx0, cy0, cw0, ch0, cRad, 0xFFFFFFFFu, hi ? 2.0f : 1.0f);
                } else {
                    // Crisp icy-white glossy focus tile with accent border on light themes
                    cv.fillRoundGradientV(cx0, cy0, cw0, ch0, cRad, 0xFFFFFFFFu, adjustArgb(st.accentArgb, 130), 235);
                    cv.drawRoundBorder(cx0, cy0, cw0, ch0, cRad, adjustArgb(st.accentArgb, 18), hi ? 2.4f : 1.3f);
                }
            }

            drawNokiaMenuIconGlossy(
                cv.pixels, cv.stride, cv.w, cv.h,
                icx, icy,
                focused ? (baseIconSz + (hi ? 10.0f : 5.0f)) : baseIconSz,
                idx, focused, adjustArgb(st.accentArgb, 45)
            );

            const int32_t lblSc = cv.subTextS;
            const int32_t lblY = y + cellH - labelH + 1;
            if (!focused) {
                cv.drawCenteredText(
                    x + cellW / 2,
                    lblY + (hi ? 2 : 1),
                    kMainMenuLabels[idx],
                    dark ? 0xFF000000u : 0xFFFFFFFFu,
                    lblSc,
                    cellW - (hi ? 10 : 5)
                );
            }
            cv.drawCenteredText(
                x + cellW / 2,
                lblY,
                kMainMenuLabels[idx],
                focused ? (dark ? 0xFF0B1624u : adjustArgb(st.accentArgb, -50)) : st.textPrimaryArgb,
                lblSc,
                cellW - (hi ? 10 : 5)
            );
        }
    }

    if (totalRows > rowsVis) {
        // Slim classic Nokia 2700c right-edge track + thicker white pill thumb
        const int32_t trackW = hi ? 4 : 2;
        const int32_t thumbW = hi ? 8 : 4;
        const int32_t trackX = cv.w - (hi ? 10 : 5);
        const int32_t trackY = topY + (hi ? 12 : 6);
        const int32_t trackH = gridH - (hi ? 24 : 12);
        cv.fillRoundRect(trackX + (thumbW - trackW) / 2, trackY, trackW, trackH, trackW * 0.5f, dark ? 0xFFB0BCCBu : adjustArgb(st.screenBgArgb, -36));
        const int32_t thumbH = std::max(hi ? 40 : 18, (trackH * rowsVis) / totalRows);
        const int32_t thumbY = trackY + ((trackH - thumbH) * firstRow) / std::max(1, totalRows - rowsVis);
        cv.fillRoundRect(trackX, thumbY, thumbW, thumbH, thumbW * 0.5f, dark ? 0xFFFFFFFFu : st.accentArgb);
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
        cv.subTextS,
        hi ? 12 : 4
    );
}

void drawOverlays(const Canvas& cv, int32_t softY, const NokiaUiEngine& engine, const NokiaFbRenderState& st) {
    const auto ov = engine.activeOverlay();
    if (ov == NokiaUiOverlayType::NONE) return;
    const bool hi = (cv.w >= 400);
    const bool dark = isDarkColor(st.screenBgArgb);

    cv.fillDimRect(0, 0, cv.w, softY, 0xFF000000u, 130);

    if (ov == NokiaUiOverlayType::CONTEXT_MENU) {
        const int32_t rawCount = !st.contextLabels.empty() ? static_cast<int32_t>(st.contextLabels.size()) : engine.contextMenuCount();
        const int32_t count = std::max(1, rawCount);
        const int32_t sel = std::clamp(engine.contextMenuIndex(), 0, count - 1);
        const int32_t maxVis = std::min(5, count);
        const int32_t rowH = hi ? 64 : 24;
        const int32_t padY = hi ? 10 : 4;
        const int32_t cardH = maxVis * rowH + padY * 2;
        const int32_t cardW = std::min(cv.w - (hi ? 32 : 16), hi ? 370 : 185);
        const int32_t cardX = hi ? 14 : 8;
        const int32_t cardY = std::max(hi ? 54 : 24, softY - cardH - (hi ? 10 : 5));
        const uint32_t cardBg = dark ? adjustArgb(st.screenBgArgb, 24) : 0xFFFFFFFFu;

        cv.fillRoundRect(cardX, cardY, cardW, cardH, hi ? 14.0f : 6.0f, cardBg);
        cv.drawRoundBorder(cardX, cardY, cardW, cardH, hi ? 14.0f : 6.0f, adjustArgb(st.headerArgb, 25), hi ? 2.4f : 1.2f);

        int32_t first = 0;
        if (sel >= maxVis) first = sel - maxVis + 1;
        const bool hasScroll = count > maxVis;
        const int32_t padRight = hi ? (hasScroll ? 20 : 10) : ((hasScroll ? 10 : 5));
        const int32_t maxTW = cardW - (hi ? 32 : 16) - padRight;
        int32_t menuSc = cv.textS;
        for (int32_t slot = 0; slot < maxVis && (first + slot) < count; ++slot) {
            const int32_t idx = first + slot;
            const std::string label = (static_cast<size_t>(idx) < st.contextLabels.size())
                ? st.contextLabels[static_cast<size_t>(idx)]
                : ("Option " + std::to_string(idx + 1));
            menuSc = std::min(menuSc, cv.pickFittingScale(label, maxTW, cv.textS, cv.subTextS));
        }
        for (int32_t slot = 0; slot < maxVis && (first + slot) < count; ++slot) {
            const int32_t idx = first + slot;
            const int32_t ry = cardY + padY + slot * rowH;
            const bool focused = (idx == sel);
            if (focused) {
                cv.fillRoundGradientV(cardX + (hi ? 8 : 4), ry + 2, cardW - (hi ? 8 : 4) - padRight, rowH - 4, hi ? 10.0f : 4.0f, adjustArgb(st.accentArgb, 24), adjustArgb(st.accentArgb, -22));
            }
            const std::string label = (static_cast<size_t>(idx) < st.contextLabels.size())
                ? st.contextLabels[static_cast<size_t>(idx)]
                : ("Option " + std::to_string(idx + 1));
            cv.drawText(cardX + (hi ? 18 : 9), ry + (rowH - 7 * menuSc) / 2, label, focused ? 0xFFFFFFFFu : st.textPrimaryArgb, menuSc, maxTW);
        }
        if (hasScroll) {
            const int32_t trackX = cardX + cardW - (hi ? 12 : 6);
            const int32_t trackY = cardY + padY + (hi ? 4 : 2);
            const int32_t trackH = maxVis * rowH - (hi ? 8 : 4);
            const uint32_t divCol = dark ? adjustArgb(st.screenBgArgb, 38) : adjustArgb(st.screenBgArgb, -28);
            cv.fillRoundRect(trackX, trackY, hi ? 5 : 2, trackH, 2.0f, divCol);
            const int32_t thumbH = std::max(hi ? 28 : 12, (trackH * maxVis) / count);
            const int32_t thumbY = trackY + ((trackH - thumbH) * first) / std::max(1, count - maxVis);
            cv.fillRoundRect(trackX, thumbY, hi ? 5 : 2, thumbH, 2.0f, st.accentArgb);
        }
        return;
    }

    if (ov == NokiaUiOverlayType::DIALOG) {
        const int32_t cardW = cv.w - (hi ? 44 : 28);
        const int32_t hdrH = hi ? 60 : 24;
        const std::string msg = !st.dialogMessage.empty()
            ? st.dialogMessage
            : (engine.isDialogConfirmOnRight() ? "Press right softkey to confirm." : "Press left softkey to confirm.");
        const int32_t textW = cardW - (hi ? 48 : 24);
        const int32_t lineGap = hi ? 10 : 4;
        const int32_t lineH = 7 * cv.subTextS + lineGap;
        const int32_t maxChars = std::max(1, (textW + cv.subTextS) / (6 * cv.subTextS));
        int32_t lineCount = 0;
        {
            size_t pos = 0;
            while (pos < msg.size()) {
                if (msg[pos] == '\n') {
                    ++lineCount;
                    ++pos;
                    continue;
                }
                const size_t nl = msg.find('\n', pos);
                const size_t paraEnd = (nl == std::string::npos) ? msg.size() : nl;
                size_t p = pos;
                while (p < paraEnd) {
                    while (p < paraEnd && msg[p] == ' ') ++p;
                    if (p >= paraEnd) break;
                    size_t take = std::min(static_cast<size_t>(maxChars), paraEnd - p);
                    if (p + take < paraEnd) {
                        const size_t sp = msg.rfind(' ', p + take);
                        if (sp != std::string::npos && sp > p) {
                            take = sp - p;
                        }
                    }
                    ++lineCount;
                    p += take;
                }
                pos = (nl == std::string::npos) ? msg.size() : (nl + 1);
            }
        }
        lineCount = std::max(1, lineCount);
        const int32_t neededH = hdrH + (hi ? 48 : 22) + lineCount * lineH;
        const int32_t minCardH = hi ? 210 : 96;
        const int32_t maxCardH = std::max(minCardH, softY - (hi ? 52 : 24));
        const int32_t cardH = std::clamp(neededH, minCardH, maxCardH);
        const int32_t cardX = (cv.w - cardW) / 2;
        const int32_t cardY = (softY - cardH) / 2;
        const uint32_t cardBg = dark ? adjustArgb(st.screenBgArgb, 24) : 0xFFFFFFFFu;
        cv.fillRoundRect(cardX, cardY, cardW, cardH, hi ? 16.0f : 7.0f, cardBg);
        cv.drawRoundBorder(cardX, cardY, cardW, cardH, hi ? 16.0f : 7.0f, adjustArgb(st.headerArgb, 25), hi ? 2.6f : 1.3f);
        cv.fillRoundGradientV(cardX + 2, cardY + 2, cardW - 4, hdrH - 2, hi ? 14.0f : 6.0f, adjustArgb(st.headerArgb, 26), st.headerArgb);
        const std::string title = engine.dialogTitle().empty() ? "Confirm" : engine.dialogTitle();
        const int32_t tsc = cv.pickFittingScale(title, cardW - 36, cv.textS, cv.subTextS);
        cv.drawCenteredText(cv.w / 2, cardY + (hdrH - 7 * tsc) / 2, title, 0xFFFFFFFFu, tsc, cardW - 28);

        cv.drawWrappedText(
            cardX + (hi ? 24 : 12),
            cardY + hdrH + (hi ? 22 : 10),
            textW,
            cardH - hdrH - (hi ? 34 : 16),
            msg,
            st.textPrimaryArgb,
            cv.subTextS,
            lineGap
        );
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
        const int32_t totalH = std::max(1, botY - topY);
        const bool dark = isDarkColor(st.screenBgArgb);
        const uint32_t topWash = dark ? adjustArgb(st.screenBgArgb, 12) : lerpArgb(st.screenBgArgb, st.accentArgb, 1, 12);
        cv.fillGradientV(0, topY, cv.w, totalH, topWash, st.screenBgArgb);

        const int32_t maxW = cv.w - (hi ? 28 : 12);
        const float artSize = hi ? 136.0f : 60.0f;
        const float artCx = static_cast<float>(cv.w) * 0.5f;
        const float artCy = static_cast<float>(topY) + static_cast<float>(totalH) * 0.30f;
        cv.drawSoftGlowCircle(artCx, artCy, artSize * 0.92f, st.accentArgb, dark ? 48 : 28);
        drawNokiaHeroArt(cv.pixels, cv.stride, cv.w, cv.h, artCx, artCy, artSize, NokiaHeroArt::ALARM, true, dark, st.accentArgb);

        int32_t curY = static_cast<int32_t>(artCy + artSize * 0.5f) + (hi ? 24 : 10);
        if (!st.heroValue.empty()) {
            const int32_t vSc = cv.pickFittingScale(st.heroValue, maxW, hi ? 8 : 3, hi ? 2 : 1);
            cv.drawCenteredText(cv.w / 2, curY, st.heroValue, st.textPrimaryArgb, vSc, maxW);
            curY += 7 * vSc + (hi ? 16 : 6);
        }
        if (!st.heroSub.empty()) {
            const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 4 : 2, 1);
            cv.drawCenteredText(cv.w / 2, curY, st.heroSub, st.textSecondaryArgb, sSc, maxW);
            curY += 7 * sSc + (hi ? 14 : 6);
        }
        if (!st.bodyText.empty()) {
            const int32_t bSc = cv.pickFittingScale(st.bodyText, maxW, hi ? 2 : 1, 1);
            cv.drawCenteredText(cv.w / 2, curY, st.bodyText, st.accentArgb, bSc, maxW);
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
    const bool isFmRadio = (st.headerTitle == "Live Radio");
    const bool isMusicPlayer = (st.headerTitle == "Music player");
    const bool isVoiceRec = (st.headerTitle == "Recorder");
    const bool isTimer = (st.headerTitle == "Timer");
    const bool isStopwatch = (st.headerTitle == "Stopwatch");

    // 2. Classic Nokia S40 Live FM Radio (central Radio receiver icon + broadcast arcs + tuner band + bottom rows)
    if (isFmRadio) {
        const uint32_t topWash = dark ? adjustArgb(bg, 10) : lerpArgb(bg, st.accentArgb, 1, 14);
        const uint32_t botWash = bg;
        const int32_t showcaseH = hasRows ? std::min(totalH - (hi ? 148 : 66), hi ? 260 : 120) : totalH;
        cv.fillGradientV(0, topY, cv.w, showcaseH, topWash, botWash);
        if (hasRows) {
            cv.fillRect(0, topY + showcaseH, cv.w, botY - (topY + showcaseH), bg);
        }

        const bool onAir = (st.heroStatus == "ON AIR");
        const bool buffering = (st.heroStatus == "BUFFERING");
        const uint32_t statusDot = onAir ? 0xFF16A34Au : (buffering ? 0xFFD97706u : st.textSecondaryArgb);

        // Top compact status bar (left live indicator, right stream codec/bitrate)
        const int32_t topRowY = topY + (hi ? 12 : 5);
        const float dotR = hi ? 6.0f : 3.0f;
        cv.drawFilledCircleAA(static_cast<float>(sidePad + (hi ? 6 : 3)), static_cast<float>(topRowY + (hi ? 8 : 4)), dotR, statusDot);
        const std::string liveTxt = st.heroStatus.empty() ? "READY" : st.heroStatus;
        cv.drawText(sidePad + (hi ? 18 : 9), topRowY + (hi ? 1 : 0), liveTxt, onAir ? 0xFF16A34Au : st.textSecondaryArgb, hi ? 2 : 1, maxW / 2);
        if (!st.heroValue.empty()) {
            cv.drawRightText(cv.w - sidePad, topRowY + (hi ? 1 : 0), st.heroValue, st.accentArgb, hi ? 2 : 1, maxW / 2);
        }

        // Centered glowing Radio Art Icon
        const float artSize = hi ? (hasRows ? 106.0f : 148.0f) : (hasRows ? 46.0f : 66.0f);
        const float artCx = static_cast<float>(cv.w) * 0.5f;
        const float artCy = static_cast<float>(topY) + (hi ? (hasRows ? 88.0f : 142.0f) : (hasRows ? 39.0f : 62.0f));
        cv.drawSoftGlowCircle(artCx, artCy, artSize * 0.92f, st.accentArgb, onAir ? 48 : 22);
        drawNokiaHeroArt(cv.pixels, cv.stride, cv.w, cv.h, artCx, artCy, artSize, NokiaHeroArt::RADIO, onAir || buffering, dark, st.accentArgb);

        // Station title centered cleanly
        int32_t textY = static_cast<int32_t>(artCy + artSize * 0.5f) + (hi ? 12 : 5);
        if (!st.heroSub.empty()) {
            const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 3 : 1, 1);
            cv.drawCenteredText(cv.w / 2, textY, st.heroSub, primaryText, sSc, maxW);
            textY += 7 * sSc + (hi ? 14 : 6);
        }

        // Classic Nokia S40 Horizontal FM Frequency Tuner Scale + Signal Bars
        const int32_t scaleW = cv.w - sidePad * 2;
        const int32_t scaleY = std::min(topY + showcaseH - (hi ? 26 : 12), textY + (hi ? 6 : 2));
        const uint32_t tickCol = dark ? adjustArgb(bg, 65) : adjustArgb(bg, -45);
        const int32_t ticks = hi ? 17 : 13;
        for (int32_t ti = 0; ti < ticks; ++ti) {
            const int32_t tx = sidePad + (ti * (scaleW - 2)) / (ticks - 1);
            const bool major = (ti % 4 == 0);
            const int32_t th = major ? (hi ? 14 : 6) : (hi ? 8 : 3);
            cv.fillRect(tx, scaleY + ((hi ? 14 : 6) - th) / 2, hi ? 2 : 1, th, tickCol);
        }
        // Derive linear FM tuner needle offset from MHz readout if present, else deterministic station hash
        int32_t needlePct = 50;
        const size_t dotPos = st.heroValue.find('.');
        if (dotPos != std::string::npos && st.heroValue.find("MHZ") != std::string::npos) {
            int32_t intPart = 0;
            for (size_t i = 0; i < dotPos; ++i) {
                if (st.heroValue[i] >= '0' && st.heroValue[i] <= '9') {
                    intPart = intPart * 10 + (st.heroValue[i] - '0');
                }
            }
            const int32_t tenth = (dotPos + 1 < st.heroValue.size() && st.heroValue[dotPos + 1] >= '0' && st.heroValue[dotPos + 1] <= '9')
                ? (st.heroValue[dotPos + 1] - '0') : 0;
            const int32_t khz = std::clamp(intPart * 1000 + tenth * 100, 87500, 108000);
            needlePct = 6 + ((khz - 87500) * 88) / (108000 - 87500);
        } else if (!st.heroSub.empty()) {
            uint32_t stHash = 0u;
            for (char c : st.heroSub) stHash = stHash * 131u + static_cast<uint8_t>(c);
            needlePct = static_cast<int32_t>(12u + (stHash % 76u));
        }
        const int32_t needleX = sidePad + ((scaleW - (hi ? 6 : 3)) * needlePct) / 100;
        cv.fillRoundRect(needleX, scaleY - (hi ? 2 : 1), hi ? 6 : 3, hi ? 18 : 8, 2.5f, onAir ? 0xFF16A34Au : st.accentArgb);

        if (hasRows) {
            cv.fillRect(sidePad, topY + showcaseH - 1, cv.w - sidePad * 2, 1, divCol);
            drawScrollingList(cv, topY + showcaseH, botY, st.rowLabels, st.rowValues, activeSel, st);
        }
        return;
    }

    // 3. Modern Clean Music Player (big centered glossy CD + song title + seek scrubber + Shuffle/Prev/Play-Pause/Next/Repeat icons)
    if (isMusicPlayer) {
        const uint32_t topWash = dark ? adjustArgb(bg, 14) : lerpArgb(bg, st.accentArgb, 1, 10);
        cv.fillGradientV(0, topY, cv.w, totalH, topWash, bg);

        const bool playing = (st.heroStatus == "PLAYING");
        const bool shuffleOn = (st.bodyText.find("SHF=1") != std::string::npos);
        const bool repeatOn = (st.bodyText.find("RPT=1") != std::string::npos);

        // Minimal status dot + compact live 5-bar equalizer at top
        const int32_t topRowY = topY + (hi ? 16 : 6);
        cv.drawFilledCircleAA(static_cast<float>(sidePad + (hi ? 6 : 3)), static_cast<float>(topRowY + (hi ? 8 : 4)), hi ? 5.5f : 2.5f, playing ? st.accentArgb : secondaryText);
        if (st.heroBars > 0) {
            const int32_t eqW = hi ? 6 : 3;
            const int32_t eqGap = hi ? 4 : 2;
            const int32_t eqMaxH = hi ? 18 : 8;
            const int32_t eqBaseY = topRowY + eqMaxH;
            const int32_t eqX0 = cv.w - sidePad - (5 * eqW + 4 * eqGap);
            for (int32_t i = 0; i < 5; ++i) {
                const int32_t bh = ((i == 0 || i == 4) ? 50 : ((i == 1 || i == 3) ? 80 : 100)) * eqMaxH / 100;
                const bool lit = (i < st.heroBars);
                cv.fillRoundRect(eqX0 + i * (eqW + eqGap), eqBaseY - bh, eqW, bh, 2.0f, lit ? st.accentArgb : divCol);
            }
        }

        // Large centered CD / vinyl disc with soft ambient glow
        const float artSize = hi ? 196.0f : 80.0f;
        const float artCx = static_cast<float>(cv.w) * 0.5f;
        const float artCy = static_cast<float>(topY) + (hi ? 128.0f : 52.0f);
        cv.drawSoftGlowCircle(artCx, artCy, artSize * 0.88f, st.accentArgb, playing ? 58 : 26);
        drawNokiaHeroArt(cv.pixels, cv.stride, cv.w, cv.h, artCx, artCy, artSize, NokiaHeroArt::MUSIC, playing, dark, st.accentArgb);

        // Clean centered song name
        const int32_t titleY = topY + (hi ? 236 : 96);
        if (!st.heroSub.empty()) {
            const int32_t sSc = cv.pickFittingScale(st.heroSub, maxW, hi ? 3 : 1, hi ? 2 : 1);
            cv.drawCenteredText(cv.w / 2, titleY, st.heroSub, primaryText, sSc, maxW);
        }

        // Modern progress scrubber with crisp glowing knob + left/right mm:ss timestamps
        const int32_t pbW = cv.w - sidePad * 2;
        const int32_t pbH = hi ? 8 : 4;
        const int32_t pbY = topY + (hi ? 278 : 114);
        const int32_t pct = std::clamp(st.heroProgress, 0, 100);
        const uint32_t trackCol = dark ? adjustArgb(bg, 38) : adjustArgb(bg, -26);
        cv.fillRoundRect(sidePad, pbY, pbW, pbH, static_cast<float>(pbH) * 0.5f, trackCol);
        const int32_t fw = (pbW * pct) / 100;
        if (fw > 0) {
            cv.fillRoundRect(sidePad, pbY, std::max(pbH, fw), pbH, static_cast<float>(pbH) * 0.5f, st.accentArgb);
        }
        const float knobX = static_cast<float>(sidePad + std::clamp(fw, pbH / 2, pbW - pbH / 2));
        const float knobY = static_cast<float>(pbY) + static_cast<float>(pbH) * 0.5f;
        cv.drawFilledCircleAA(knobX, knobY, hi ? 9.0f : 4.0f, st.accentArgb);
        cv.drawFilledCircleAA(knobX, knobY, hi ? 4.0f : 1.8f, 0xFFFFFFFFu);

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
        const int32_t timeY = pbY + pbH + (hi ? 9 : 4);
        const int32_t tSc = hi ? 2 : 1;
        if (!leftTime.empty()) {
            cv.drawText(sidePad, timeY, leftTime, secondaryText, tSc, maxW / 2);
        }
        if (!rightTime.empty()) {
            cv.drawRightText(cv.w - sidePad, timeY, rightTime, secondaryText, tSc, maxW / 2);
        }

        // Modern 5-icon transport control row: Shuffle · Prev · Play/Pause · Next · Repeat
        const float ctrlCy = static_cast<float>(topY + totalH - (hi ? 52 : 24));
        const float cx = static_cast<float>(cv.w) * 0.5f;
        const float outerStep = hi ? 158.0f : 76.0f;
        const float innerStep = hi ? 86.0f : 40.0f;
        const float iconStroke = hi ? 3.2f : 1.5f;
        const float unit = hi ? 1.0f : 0.48f;

        // 1. Shuffle icon (left outer)
        {
            const float sx = cx - outerStep;
            const uint32_t col = shuffleOn ? st.accentArgb : secondaryText;
            const float dx = 12.0f * unit;
            const float dy = 8.0f * unit;
            cv.drawSegmentAA(sx - dx, ctrlCy + dy, sx + dx, ctrlCy - dy, iconStroke, col);
            cv.drawSegmentAA(sx - dx, ctrlCy - dy, sx + dx, ctrlCy + dy, iconStroke, col);
            cv.drawSegmentAA(sx + dx, ctrlCy - dy, sx + dx - 5.5f * unit, ctrlCy - dy, iconStroke, col);
            cv.drawSegmentAA(sx + dx, ctrlCy - dy, sx + dx, ctrlCy - dy + 5.5f * unit, iconStroke, col);
            cv.drawSegmentAA(sx + dx, ctrlCy + dy, sx + dx - 5.5f * unit, ctrlCy + dy, iconStroke, col);
            cv.drawSegmentAA(sx + dx, ctrlCy + dy, sx + dx, ctrlCy + dy - 5.5f * unit, iconStroke, col);
            if (shuffleOn) {
                cv.drawFilledCircleAA(sx, ctrlCy + 19.0f * unit, hi ? 3.2f : 1.6f, st.accentArgb);
            }
        }

        // 2. Previous track icon (left inner)
        {
            const float px = cx - innerStep;
            const float barX = px - 10.0f * unit;
            cv.drawSegmentAA(barX, ctrlCy - 12.0f * unit, barX, ctrlCy + 12.0f * unit, hi ? 4.0f : 2.0f, primaryText);
            for (int32_t k = 0; k <= 12; ++k) {
                const float t = static_cast<float>(k) / 12.0f;
                const float lx = px + (10.0f - 16.0f * t) * unit;
                const float halfH = (12.0f * (1.0f - t)) * unit;
                cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, primaryText);
            }
        }

        // 3. Prominent Play / Pause circular accent button (center)
        {
            const float btnR = hi ? 32.0f : 15.0f;
            cv.drawSoftGlowCircle(cx, ctrlCy, btnR * 1.45f, st.accentArgb, playing ? 56 : 36);
            cv.drawFilledCircleAA(cx, ctrlCy, btnR, st.accentArgb);
            if (playing) {
                const float bw = hi ? 6.5f : 3.0f;
                const float bh = hi ? 24.0f : 11.0f;
                const float gap = hi ? 6.5f : 3.0f;
                cv.fillRoundRect(static_cast<int32_t>(cx - gap - bw), static_cast<int32_t>(ctrlCy - bh * 0.5f), static_cast<int32_t>(bw), static_cast<int32_t>(bh), 2.5f, 0xFFFFFFFFu);
                cv.fillRoundRect(static_cast<int32_t>(cx + gap), static_cast<int32_t>(ctrlCy - bh * 0.5f), static_cast<int32_t>(bw), static_cast<int32_t>(bh), 2.5f, 0xFFFFFFFFu);
            } else {
                for (int32_t k = 0; k <= 14; ++k) {
                    const float t = static_cast<float>(k) / 14.0f;
                    const float lx = cx + (-8.0f + 22.0f * t) * unit;
                    const float halfH = (13.0f * (1.0f - t)) * unit;
                    cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.6f : 1.3f, 0xFFFFFFFFu);
                }
            }
        }

        // 4. Next track icon (right inner)
        {
            const float nx = cx + innerStep;
            const float barX = nx + 10.0f * unit;
            cv.drawSegmentAA(barX, ctrlCy - 12.0f * unit, barX, ctrlCy + 12.0f * unit, hi ? 4.0f : 2.0f, primaryText);
            for (int32_t k = 0; k <= 12; ++k) {
                const float t = static_cast<float>(k) / 12.0f;
                const float lx = nx + (-10.0f + 16.0f * t) * unit;
                const float halfH = (12.0f * (1.0f - t)) * unit;
                cv.drawSegmentAA(lx, ctrlCy - halfH, lx, ctrlCy + halfH, hi ? 2.4f : 1.2f, primaryText);
            }
        }

        // 5. Repeat icon (right outer)
        {
            const float rx = cx + outerStep;
            const uint32_t col = repeatOn ? st.accentArgb : secondaryText;
            const float dx = 12.0f * unit;
            const float dy = 8.0f * unit;
            cv.drawSegmentAA(rx - dx, ctrlCy - dy, rx + dx, ctrlCy - dy, iconStroke, col);
            cv.drawSegmentAA(rx + dx, ctrlCy - dy, rx + dx, ctrlCy + dy, iconStroke, col);
            cv.drawSegmentAA(rx + dx, ctrlCy + dy, rx - dx, ctrlCy + dy, iconStroke, col);
            cv.drawSegmentAA(rx - dx, ctrlCy + dy, rx - dx, ctrlCy - dy, iconStroke, col);
            cv.drawSegmentAA(rx + dx, ctrlCy - dy, rx + dx - 5.5f * unit, ctrlCy - dy - 4.5f * unit, iconStroke, col);
            cv.drawSegmentAA(rx + dx, ctrlCy - dy, rx + dx - 5.5f * unit, ctrlCy - dy + 4.5f * unit, iconStroke, col);
            if (repeatOn) {
                cv.drawFilledCircleAA(rx, ctrlCy + 19.0f * unit, hi ? 3.2f : 1.6f, st.accentArgb);
            }
        }
        return;
    }

    // 4. Voice Recorder (borderless full-bleed S40 Microphone Art + digital timer + live level bars)
    if (isVoiceRec) {
        const bool isRec = (st.heroStatus.find("REC") != std::string::npos);
        cv.fillRect(0, topY, cv.w, totalH, bg);
        const uint32_t glowCol = isRec ? 0xFFEF4444u : st.accentArgb;

        // Status pill
        const int32_t pSc = hi ? 2 : 1;
        const int32_t pW = std::min(maxW, std::max(hi ? 118 : 56, cv.textWidth(st.heroStatus, pSc) + (hi ? 32 : 14)));
        const int32_t pH = hi ? 32 : 14;
        const int32_t pY = topY + (hi ? 18 : 7);
        cv.fillRoundRect((cv.w - pW) / 2, pY, pW, pH, static_cast<float>(pH) * 0.5f, isRec ? 0xFFD32F2Fu : st.accentArgb);
        cv.drawCenteredText(cv.w / 2, pY + (pH - 7 * pSc) / 2, st.heroStatus, 0xFFFFFFFFu, pSc, pW - 8);

        const float artSz = hi ? 114.0f : 50.0f;
        const float artCy = static_cast<float>(pY + pH) + (hi ? 74.0f : 34.0f);
        cv.drawSoftGlowCircle(cv.w * 0.5f, artCy, artSz * 0.90f, glowCol, isRec ? 56 : 24);
        drawNokiaHeroArt(cv.pixels, cv.stride, cv.w, cv.h, cv.w * 0.5f, artCy, artSz, NokiaHeroArt::MICROPHONE, isRec, dark, st.accentArgb);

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

    // 7. Remaining Mode 3 screens (Alarm, J2ME VM errors, USSD, Messaging/Note/URL editors) — clean borderless layouts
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
        cv.drawWrappedText(sidePad, curY + (hi ? 6 : 2), maxW, remainH, st.bodyText, primaryText, cv.subTextS, hi ? 10 : 4);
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
    cv.fillRect(0, topY, cv.w, botY - topY, st.screenBgArgb);

    const int32_t padX = hi ? 14 : 6;
    const int32_t gridW = cv.w - padX * 2;
    const int32_t cellW = gridW / 7;
    const int32_t hdrY = topY + (hi ? 10 : 4);
    const int32_t hdrH = hi ? 28 : 12;
    static constexpr const char* kDow[7] = {"M", "T", "W", "T", "F", "S", "S"};
    const uint32_t sundayCol = 0xFFD93025u;
    for (int32_t c = 0; c < 7; ++c) {
        cv.drawCenteredText(
            padX + c * cellW + cellW / 2,
            hdrY + (hdrH - 7 * cv.subTextS) / 2,
            kDow[c],
            (c == 6) ? sundayCol : st.textSecondaryArgb,
            cv.subTextS
        );
    }

    const int32_t dim = daysInMonthCalc(st.calYear, st.calMonth);
    const int32_t firstDow = dayOfWeekMon0(st.calYear, st.calMonth, 1);
    const int32_t totalCells = firstDow + dim;
    const int32_t weeks = (totalCells + 6) / 7;
    const int32_t gridTop = hdrY + hdrH + (hi ? 4 : 2);
    const int32_t cellH = hi ? (weeks >= 6 ? 40 : 46) : (weeks >= 6 ? 18 : 21);
    const int32_t selDay = std::clamp(st.calSelectedDay, 1, dim);

    for (int32_t d = 1; d <= dim; ++d) {
        const int32_t slot = firstDow + (d - 1);
        const int32_t r = slot / 7;
        const int32_t c = slot % 7;
        const int32_t cx = padX + c * cellW;
        const int32_t cy = gridTop + r * cellH;
        const bool isSel = (d == selDay);
        const bool isToday = (d == st.calTodayDay);
        const bool isSun = (c == 6);
        const bool hasEv = (d >= 1 && d <= 31) && ((st.calEventMask & (1u << (d - 1))) != 0u);

        if (isSel) {
            cv.fillRoundRect(cx + 3, cy + 2, cellW - 6, cellH - 4, hi ? 8.0f : 4.0f, isSun ? sundayCol : st.accentArgb);
        } else if (isToday) {
            cv.drawRoundBorder(cx + 3, cy + 2, cellW - 6, cellH - 4, hi ? 8.0f : 4.0f, isSun ? sundayCol : st.accentArgb, hi ? 2.2f : 1.0f);
        }

        const uint32_t tCol = isSel ? 0xFFFFFFFFu : (isSun ? sundayCol : st.textPrimaryArgb);
        const std::string ds = std::to_string(d);
        cv.drawCenteredText(cx + cellW / 2, cy + (cellH - 7 * cv.subTextS) / 2 - (hasEv ? (hi ? 4 : 1) : 0), ds, tCol, cv.subTextS);
        if (hasEv) {
            const int32_t dsSz = hi ? 6 : 3;
            cv.fillRoundRect(cx + (cellW - dsSz) / 2, cy + cellH - dsSz - (hi ? 6 : 2), dsSz, dsSz, dsSz * 0.5f, isSel ? 0xFFFFFFFFu : (isSun ? sundayCol : st.accentArgb));
        }
    }

    const int32_t listTop = gridTop + weeks * cellH + (hi ? 10 : 4);
    cv.fillRect(padX, listTop - (hi ? 5 : 2), gridW, 2, dark ? adjustArgb(st.screenBgArgb, 28) : adjustArgb(st.screenBgArgb, -22));
    if (listTop < botY - 24) {
        drawScrollingList(cv, listTop, botY, st.rowLabels, st.rowValues, activeSel, st);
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
        const int32_t sSc = cv.pickFittingScale(sub, cardW - 24, cv.subTextS, 1);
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

} // namespace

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

    const int32_t statusH = hi ? 50 : 20 * scale;
    const int32_t headerH = hi ? 66 : 26 * scale;
    const int32_t softH = hi ? 68 : 26 * scale;
    const int32_t softY = height - softH;

    const auto screenId = engine.currentScreenId();
    const bool isStandby = (screenId == NokiaUiScreenId::STANDBY && state.mode == 0);
    const int32_t activeSel = (state.selectedIndex >= 0) ? state.selectedIndex : engine.currentSelectedIndex();
    const uint32_t statusBg = adjustArgb(state.headerArgb, -36);
    const uint32_t hdrTop = adjustArgb(state.headerArgb, 30);
    const uint32_t hdrBot = state.headerArgb;
    const uint32_t softTop = adjustArgb(state.headerArgb, 22);
    const uint32_t softBot = adjustArgb(state.headerArgb, -34);

    drawStatusBar(cv, statusH, statusBg, 0xFFFFFFFFu, state, !isStandby);

    if (state.mode == 1) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, hdr, state.headerBadge);
        drawScrollingList(
            cv, statusH + headerH, softY,
            state.rowLabels, state.rowValues, activeSel, state,
            state.showRadioDots, state.activeRowIndex, state.showMainMenuIcons
        );
    } else if (state.mode == 2) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, hdr, state.headerBadge);
        drawDocumentView(cv, statusH + headerH, softY, state);
    } else if (state.mode == 3) {
        if (state.headerTitle.empty() && (state.heroDarkSurface || state.heroStatus == "DIALER" || state.heroStatus == "ALARM_RINGING")) {
            drawHeroScreen(cv, statusH, softY, state, activeSel);
        } else {
            const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
            drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, hdr, state.headerBadge);
            drawHeroScreen(cv, statusH + headerH, softY, state, activeSel);
        }
    } else if (state.mode == 4) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Calculator";
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, hdr, state.headerBadge);
        drawCalculatorScreen(cv, statusH + headerH, softY, state);
    } else if (state.mode == 5) {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : "Calendar";
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, hdr, state.headerBadge);
        drawCalendarScreen(cv, statusH + headerH, softY, state, activeSel);
    } else if (state.mode == 7) {
        drawJ2meScreen(cv, statusH, softY, state);
    } else if (isStandby) {
        drawStandbyScreen(cv, statusH, softY, state);
    } else if (screenId == NokiaUiScreenId::MAIN_MENU) {
        const int32_t count = std::clamp(engine.currentItemCount() > 0 ? engine.currentItemCount() : 19, 1, 20);
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Menu", "");
        if (engine.isMainMenuGridMode()) {
            drawMainMenuGrid(cv, statusH + headerH, softY, count, activeSel, state);
        } else {
            drawStaticScrollingList(cv, statusH + headerH, softY, kMainMenuLabels, count, activeSel, state, false, -1, true);
        }
    } else if (screenId == NokiaUiScreenId::SETTINGS_HOME) {
        const int32_t count = 20;
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Settings", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kSettingsLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::DISPLAY_SETTINGS) {
        const int32_t count = 14;
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Display", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kDisplaySettingsLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::MESSAGING_HOME) {
        const int32_t count = 15;
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Messaging", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kMessagingLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::CALL_REGISTER_HOME) {
        const int32_t count = std::clamp(engine.currentItemCount() > 0 ? engine.currentItemCount() : 6, 1, 7);
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Call log", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kCallRegisterLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::PROFILES_LIST) {
        const int32_t count = 5;
        int32_t activeIdx = 0;
        for (int32_t i = 0; i < count; ++i) {
            if (state.profileLabel == kProfileLabels[i]) { activeIdx = i; break; }
        }
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Profiles", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kProfileLabels, count, activeSel, state, true, activeIdx, false);
    } else if (screenId == NokiaUiScreenId::MEDIA_HOME) {
        const int32_t count = 6;
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Media", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kMediaLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::ORGANISER_HOME) {
        const int32_t count = 5;
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Organiser", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kOrganiserLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::WEB_HOME) {
        const int32_t count = 8;
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Internet", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kWebLabels, count, activeSel, state);
    } else if (screenId == NokiaUiScreenId::GO_TO_SHORTCUTS) {
        const int32_t count = 12;
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, "Go to", "");
        drawStaticScrollingList(cv, statusH + headerH, softY, kShortcutLabels, count, activeSel, state);
    } else {
        const std::string hdr = !state.headerTitle.empty() ? state.headerTitle : (engine.currentTitle().empty() ? humanizeRoute(engine.currentRoute()) : engine.currentTitle());
        drawHeaderBar(cv, statusH, headerH, hdrTop, hdrBot, hdr, state.headerBadge);
        drawGenericScreen(cv, statusH + headerH, softY, engine, state);
    }

    drawOverlays(cv, softY, engine, state);

    NokiaUiSoftkeys sk = engine.currentSoftkeys();
    const bool isFullOverlay = (state.mode == 3 && state.headerTitle.empty() && (state.heroDarkSurface || state.heroStatus == "DIALER" || state.heroStatus == "ALARM_RINGING"));
    const bool hasCustomSoftkeys = !state.softLeft.empty() || !state.softCenter.empty() || !state.softRight.empty();
    if (isFullOverlay || hasCustomSoftkeys) {
        sk.left = state.softLeft;
        sk.center = state.softCenter;
        sk.right = state.softRight;
    }
    drawSoftkeyBar(cv, softY, softH, softTop, softBot, sk, isDarkColor(state.screenBgArgb));
    return true;
}

} // namespace nokia
