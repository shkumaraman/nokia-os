#include "NokiaFbOverlays.hpp"

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <string_view>
#include <vector>

#include "NokiaFontEngine.hpp"
#include "NokiaInputService.hpp"
#include "NokiaPhotoEditorService.hpp"
#include "NokiaTextEditor.hpp"

namespace nokia {

namespace {

constexpr uint8_t chA(uint32_t c) noexcept { return static_cast<uint8_t>((c >> 24) & 0xFFu); }
constexpr uint8_t chR(uint32_t c) noexcept { return static_cast<uint8_t>((c >> 16) & 0xFFu); }
constexpr uint8_t chG(uint32_t c) noexcept { return static_cast<uint8_t>((c >> 8) & 0xFFu); }
constexpr uint8_t chB(uint32_t c) noexcept { return static_cast<uint8_t>(c & 0xFFu); }

constexpr uint32_t packRgba(uint8_t r, uint8_t g, uint8_t b, uint8_t a = 255u) noexcept {
    return static_cast<uint32_t>(r) |
           (static_cast<uint32_t>(g) << 8) |
           (static_cast<uint32_t>(b) << 16) |
           (static_cast<uint32_t>(a) << 24);
}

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
    return makeArgb(
        255u,
        static_cast<uint8_t>((static_cast<int32_t>(chR(c0)) * inv + static_cast<int32_t>(chR(c1)) * t) / den),
        static_cast<uint8_t>((static_cast<int32_t>(chG(c0)) * inv + static_cast<int32_t>(chG(c1)) * t) / den),
        static_cast<uint8_t>((static_cast<int32_t>(chB(c0)) * inv + static_cast<int32_t>(chB(c1)) * t) / den)
    );
}

constexpr uint32_t adjustArgb(uint32_t argb, int32_t delta) noexcept {
    return makeArgb(
        chA(argb),
        static_cast<uint8_t>(std::clamp(static_cast<int32_t>(chR(argb)) + delta, 0, 255)),
        static_cast<uint8_t>(std::clamp(static_cast<int32_t>(chG(argb)) + delta, 0, 255)),
        static_cast<uint8_t>(std::clamp(static_cast<int32_t>(chB(argb)) + delta, 0, 255))
    );
}

constexpr bool isDark(uint32_t argb) noexcept {
    return (static_cast<int32_t>(chR(argb)) * 299 +
            static_cast<int32_t>(chG(argb)) * 587 +
            static_cast<int32_t>(chB(argb)) * 114) / 1000 < 128;
}

struct OvlCanvas {
    uint32_t* pixels = nullptr;
    int32_t stride = 0;
    int32_t w = 0;
    int32_t h = 0;
    bool isRtl = false;

    void blendPx(int32_t x, int32_t y, uint32_t argb, uint8_t alpha) const noexcept {
        if (x < 0 || y < 0 || x >= w || y >= h || alpha == 0) return;
        uint32_t& dst = pixels[static_cast<size_t>(y) * static_cast<size_t>(stride) + static_cast<size_t>(x)];
        if (alpha == 255) {
            dst = packRgba(chR(argb), chG(argb), chB(argb), 255u);
            return;
        }
        const int32_t dr = static_cast<int32_t>(dst & 0xFFu);
        const int32_t dg = static_cast<int32_t>((dst >> 8) & 0xFFu);
        const int32_t db = static_cast<int32_t>((dst >> 16) & 0xFFu);
        const int32_t inv = 255 - static_cast<int32_t>(alpha);
        dst = packRgba(
            static_cast<uint8_t>((static_cast<int32_t>(chR(argb)) * alpha + dr * inv) / 255),
            static_cast<uint8_t>((static_cast<int32_t>(chG(argb)) * alpha + dg * inv) / 255),
            static_cast<uint8_t>((static_cast<int32_t>(chB(argb)) * alpha + db * inv) / 255),
            255u
        );
    }

    void fillRect(int32_t x, int32_t y, int32_t rw, int32_t rh, uint32_t argb) const noexcept {
        const int32_t x0 = std::max(0, x);
        const int32_t y0 = std::max(0, y);
        const int32_t x1 = std::min(w, x + rw);
        const int32_t y1 = std::min(h, y + rh);
        if (x0 >= x1 || y0 >= y1) return;
        const uint32_t c = packRgba(chR(argb), chG(argb), chB(argb), 255u);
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

    void fillGradientV(int32_t x, int32_t y, int32_t rw, int32_t rh, uint32_t top, uint32_t bot) const noexcept {
        if (rw <= 0 || rh <= 0) return;
        const int32_t denom = std::max(1, rh - 1);
        for (int32_t dy = 0; dy < rh; ++dy) {
            fillRect(x, y + dy, rw, 1, lerpArgb(top, bot, dy, denom));
        }
    }

    void fillRoundRect(int32_t x, int32_t y, int32_t rw, int32_t rh, float rad, uint32_t argb, uint8_t opacity = 255u) const noexcept {
        if (rw <= 0 || rh <= 0) return;
        const float hx = static_cast<float>(rw) * 0.5f;
        const float hy = static_cast<float>(rh) * 0.5f;
        const float cx = static_cast<float>(x) + hx;
        const float cy = static_cast<float>(y) + hy;
        const float r = std::clamp(rad, 0.0f, std::min(hx, hy));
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
                const float d = std::sqrt(ox * ox + oy * oy) + std::min(std::max(qx, qy), 0.0f) - r;
                const float cov = std::clamp(0.5f - d, 0.0f, 1.0f);
                if (cov > 0.004f) {
                    blendPx(px, py, argb, static_cast<uint8_t>(std::clamp(cov * static_cast<float>(opacity), 0.0f, 255.0f)));
                }
            }
        }
    }

    void drawRoundBorder(int32_t x, int32_t y, int32_t rw, int32_t rh, float rad, uint32_t argb, float thick = 1.4f) const noexcept {
        if (rw <= 0 || rh <= 0) return;
        const float hx = static_cast<float>(rw) * 0.5f;
        const float hy = static_cast<float>(rh) * 0.5f;
        const float cx = static_cast<float>(x) + hx;
        const float cy = static_cast<float>(y) + hy;
        const float r = std::clamp(rad, 0.0f, std::min(hx, hy));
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
                const float d = std::sqrt(ox * ox + oy * oy) + std::min(std::max(qx, qy), 0.0f) - r;
                const float cov = std::clamp(1.0f - std::fabs(d + thick * 0.5f) / std::max(0.8f, thick * 0.65f), 0.0f, 1.0f);
                if (cov > 0.02f) {
                    blendPx(px, py, argb, static_cast<uint8_t>(cov * 255.0f));
                }
            }
        }
    }

    void drawCircleAA(float cx, float cy, float r, uint32_t argb, uint8_t opacity = 255u) const noexcept {
        if (r <= 0.1f) return;
        const int32_t x0 = std::max(0, static_cast<int32_t>(std::floor(cx - r - 1.5f)));
        const int32_t y0 = std::max(0, static_cast<int32_t>(std::floor(cy - r - 1.5f)));
        const int32_t x1 = std::min(w - 1, static_cast<int32_t>(std::ceil(cx + r + 1.5f)));
        const int32_t y1 = std::min(h - 1, static_cast<int32_t>(std::ceil(cy + r + 1.5f)));
        for (int32_t py = y0; py <= y1; ++py) {
            const float dy = (static_cast<float>(py) + 0.5f) - cy;
            for (int32_t px = x0; px <= x1; ++px) {
                const float dx = (static_cast<float>(px) + 0.5f) - cx;
                const float d = std::sqrt(dx * dx + dy * dy) - r;
                const float cov = std::clamp(0.5f - d, 0.0f, 1.0f);
                if (cov > 0.004f) {
                    blendPx(px, py, argb, static_cast<uint8_t>(std::clamp(cov * static_cast<float>(opacity), 0.0f, 255.0f)));
                }
            }
        }
    }

    void drawArcThick(float cx, float cy, float r, float thick, float a0Deg, float a1Deg, uint32_t argb) const noexcept {
        const float halfT = std::max(0.6f, thick * 0.5f);
        const int32_t x0 = std::max(0, static_cast<int32_t>(std::floor(cx - r - halfT - 2.0f)));
        const int32_t y0 = std::max(0, static_cast<int32_t>(std::floor(cy - r - halfT - 2.0f)));
        const int32_t x1 = std::min(w - 1, static_cast<int32_t>(std::ceil(cx + r + halfT + 2.0f)));
        const int32_t y1 = std::min(h - 1, static_cast<int32_t>(std::ceil(cy + r + halfT + 2.0f)));
        constexpr float kRadToDeg = 57.2957795f;
        for (int32_t py = y0; py <= y1; ++py) {
            const float dy = (static_cast<float>(py) + 0.5f) - cy;
            for (int32_t px = x0; px <= x1; ++px) {
                const float dx = (static_cast<float>(px) + 0.5f) - cx;
                const float ang = std::atan2(dy, dx) * kRadToDeg;
                if (ang < a0Deg || ang > a1Deg) continue;
                const float d = std::fabs(std::sqrt(dx * dx + dy * dy) - r) - halfT;
                const float cov = std::clamp(0.5f - d, 0.0f, 1.0f);
                if (cov > 0.004f) blendPx(px, py, argb, static_cast<uint8_t>(cov * 255.0f));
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
                if (cov > 0.004f) blendPx(px, py, argb, static_cast<uint8_t>(cov * 255.0f));
            }
        }
    }

    static int32_t ttfPxHeight(int32_t scale) noexcept {
        switch (std::max<int32_t>(1, scale)) {
            case 1: return 13;
            case 2: return 22;
            case 3: return 27;
            case 4: return 34;
            default: return scale * 7 + 6;
        }
    }

    int32_t textWidth(std::string_view s, int32_t scale) const {
        if (s.empty()) return 0;
        const int32_t sc = std::max<int32_t>(1, scale);
        const auto& fe = NokiaFontEngine::instance();
        if (fe.hasAnyFontLoaded()) {
            return fe.measureTextWidth(s, ttfPxHeight(sc), isRtl);
        }
        int32_t wPx = 0;
        size_t pos = 0;
        while (pos < s.size()) {
            const uint32_t cp = NokiaFontEngine::decodeUtf8(s, pos);
            if (cp == 0xFE0Eu || cp == 0xFE0Fu || cp == 0x200Cu || cp == 0x200Du) continue;
            wPx += isEmojiOrSpecialGlyph(cp) ? (8 * sc) : (6 * sc);
        }
        return std::max(0, wPx - sc);
    }

    void drawAscii5x7(int32_t x, int32_t y, char ch, uint32_t argb, int32_t sc) const noexcept {
        static constexpr std::array<std::array<uint8_t, 7>, 95> k5x7 = {{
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
        const unsigned char uc = static_cast<unsigned char>(ch);
        const size_t idx = (uc >= 32u && uc <= 126u) ? static_cast<size_t>(uc - 32u) : static_cast<size_t>('?' - 32);
        const auto& rows = k5x7[idx];
        const int32_t s = std::max<int32_t>(1, sc);
        for (int32_t r = 0; r < 7; ++r) {
            for (int32_t c = 0; c < 5; ++c) {
                if ((rows[static_cast<size_t>(r)] & (1u << (4 - c))) != 0u) {
                    fillRect(x + c * s, y + r * s, s, s, argb);
                }
            }
        }
    }

    void drawText(int32_t x, int32_t y, std::string_view str, uint32_t argb, int32_t scale) const {
        const int32_t sc = std::max<int32_t>(1, scale);
        const auto& fe = NokiaFontEngine::instance();
        if (fe.hasAnyFontLoaded()) {
            const int32_t pxH = ttfPxHeight(sc);
            const auto shaped = fe.shapeText(str, pxH, isRtl);
            const int32_t ascent = fe.getLineAscent(NokiaFontScript::LATIN, pxH);
            const int32_t baselineY = y + (7 * sc + ascent) / 2 - (sc >= 3 ? 2 : 1);
            int32_t penX = x;
            for (const auto& sg : shaped) {
                if (!sg.isFallbackAscii && sg.glyphIndex > 0) {
                    if (const auto* bmp = fe.getGlyphBitmap(sg.script, sg.glyphIndex, pxH)) {
                        for (int32_t r = 0; r < bmp->height; ++r) {
                            const size_t rowOff = static_cast<size_t>(r) * static_cast<size_t>(bmp->width);
                            for (int32_t c = 0; c < bmp->width; ++c) {
                                const uint8_t a = bmp->alpha[rowOff + static_cast<size_t>(c)];
                                if (a > 4u) blendPx(penX + bmp->xoff + sg.offsetX + c, baselineY + bmp->yoff + sg.offsetY + r, argb, a);
                            }
                        }
                    }
                    penX += sg.advanceX;
                } else if (sg.codepoint == 0xFE0Eu || sg.codepoint == 0xFE0Fu || sg.codepoint == 0x200Cu || sg.codepoint == 0x200Du) {
                    continue;
                } else if (drawInlineEmojiOrSymbol(pixels, stride, w, h, penX, y + (7 * sc - pxH) / 2, pxH, sg.codepoint, argb)) {
                    penX += sg.advanceX;
                } else {
                    const char fb = (sg.codepoint >= 32u && sg.codepoint <= 126u) ? static_cast<char>(sg.codepoint) : '?';
                    drawAscii5x7(penX, y, fb, argb, sc);
                    penX += 6 * sc;
                }
            }
            return;
        }
        int32_t cx = x;
        size_t pos = 0;
        while (pos < str.size()) {
            const uint32_t cp = NokiaFontEngine::decodeUtf8(str, pos);
            if (cp == 0xFE0Eu || cp == 0xFE0Fu || cp == 0x200Cu || cp == 0x200Du) continue;
            if (isEmojiOrSpecialGlyph(cp)) {
                drawInlineEmojiOrSymbol(pixels, stride, w, h, cx, y, 7 * sc, cp, argb);
                cx += 8 * sc;
            } else {
                const char fb = (cp >= 32u && cp <= 126u) ? static_cast<char>(cp) : '?';
                drawAscii5x7(cx, y, fb, argb, sc);
                cx += 6 * sc;
            }
        }
    }

    void drawCenteredText(int32_t cx, int32_t y, std::string_view str, uint32_t argb, int32_t sc) const {
        drawText(cx - textWidth(str, sc) / 2, y, str, argb, sc);
    }

    void drawRightText(int32_t rx, int32_t y, std::string_view str, uint32_t argb, int32_t sc) const {
        drawText(rx - textWidth(str, sc), y, str, argb, sc);
    }
};

OvlCanvas makeCanvas(const NokiaFbOverlayRenderCtx& ctx) noexcept {
    return OvlCanvas{ctx.pixels, ctx.stride, ctx.w, ctx.h, ctx.isRtl};
}

} // namespace

bool isEmojiOrSpecialGlyph(uint32_t cp) noexcept {
    return (cp >= 0x1F300u && cp <= 0x1FAFFu) ||
           (cp >= 0x2600u && cp <= 0x27BFu) ||
           cp == 0x2B50u || cp == 0x20B9u || cp == 0x20ACu || cp == 0x00A3u;
}

bool drawInlineEmojiOrSymbol(
    uint32_t* pixels,
    int32_t stride,
    int32_t w,
    int32_t h,
    int32_t x,
    int32_t y,
    int32_t boxSize,
    uint32_t cp,
    uint32_t fgArgb
) noexcept {
    if (!pixels || boxSize < 6 || !isEmojiOrSpecialGlyph(cp)) return false;
    OvlCanvas cv{pixels, stride, w, h, false};
    const float sz = static_cast<float>(boxSize);
    const float cx = static_cast<float>(x) + sz * 0.5f;
    const float cy = static_cast<float>(y) + sz * 0.5f;
    const float r = sz * 0.42f;
    const float th = std::max(1.2f, sz * 0.085f);

    // Smiley faces (yellow base + facial expression)
    const bool isFace =
        cp == 0x1F600u || cp == 0x1F601u || cp == 0x1F602u || cp == 0x1F60Au ||
        cp == 0x1F60Du || cp == 0x1F618u || cp == 0x1F609u || cp == 0x1F60Eu ||
        cp == 0x1F622u || cp == 0x1F62Du || cp == 0x1F621u || cp == 0x1F631u;
    if (isFace) {
        const uint32_t faceCol = (cp == 0x1F621u) ? 0xFFEF5350u : 0xFFFFCA28u;
        const uint32_t rimCol = (cp == 0x1F621u) ? 0xFFB71C1Cu : 0xFFF59E0Bu;
        const uint32_t darkInk = 0xFF2B1B0Eu;
        cv.drawCircleAA(cx, cy, r, rimCol);
        cv.drawCircleAA(cx, cy, r * 0.90f, faceCol);

        const float eyeY = cy - r * 0.22f;
        const float eyeDx = r * 0.34f;
        if (cp == 0x1F60Eu) {
            // Sunglasses
            cv.fillRoundRect(static_cast<int32_t>(cx - r * 0.68f), static_cast<int32_t>(eyeY - r * 0.16f),
                             static_cast<int32_t>(r * 0.60f), static_cast<int32_t>(r * 0.34f), r * 0.1f, 0xFF111827u);
            cv.fillRoundRect(static_cast<int32_t>(cx + r * 0.08f), static_cast<int32_t>(eyeY - r * 0.16f),
                             static_cast<int32_t>(r * 0.60f), static_cast<int32_t>(r * 0.34f), r * 0.1f, 0xFF111827u);
            cv.drawSegmentAA(cx - r * 0.72f, eyeY - r * 0.08f, cx + r * 0.72f, eyeY - r * 0.08f, th * 0.8f, 0xFF111827u);
        } else if (cp == 0x1F60Du) {
            // Heart eyes
            cv.drawCircleAA(cx - eyeDx, eyeY, r * 0.17f, 0xFFE11D48u);
            cv.drawCircleAA(cx + eyeDx, eyeY, r * 0.17f, 0xFFE11D48u);
        } else if (cp == 0x1F609u || cp == 0x1F618u) {
            // Wink
            cv.drawSegmentAA(cx - eyeDx - r * 0.12f, eyeY, cx - eyeDx + r * 0.12f, eyeY, th, darkInk);
            cv.drawCircleAA(cx + eyeDx, eyeY, r * 0.12f, darkInk);
        } else {
            cv.drawCircleAA(cx - eyeDx, eyeY, cp == 0x1F631u ? r * 0.16f : r * 0.12f, darkInk);
            cv.drawCircleAA(cx + eyeDx, eyeY, cp == 0x1F631u ? r * 0.16f : r * 0.12f, darkInk);
        }

        if (cp == 0x1F602u || cp == 0x1F622u || cp == 0x1F62Du) {
            // Tears
            cv.drawCircleAA(cx - eyeDx * 1.15f, eyeY + r * 0.30f, r * 0.12f, 0xFF38BDF8u);
            cv.drawCircleAA(cx + eyeDx * 1.15f, eyeY + r * 0.30f, r * 0.12f, 0xFF38BDF8u);
        }
        if (cp == 0x1F622u || cp == 0x1F62Du || cp == 0x1F621u) {
            // Frown
            cv.drawArcThick(cx, cy + r * 0.56f, r * 0.36f, th, -150.0f, -30.0f, darkInk);
        } else if (cp == 0x1F631u) {
            // Shock O mouth
            cv.drawCircleAA(cx, cy + r * 0.35f, r * 0.22f, darkInk);
        } else if (cp == 0x1F618u) {
            // Kiss heart
            cv.drawCircleAA(cx + r * 0.56f, cy + r * 0.28f, r * 0.16f, 0xFFE11D48u);
            cv.drawArcThick(cx, cy + r * 0.20f, r * 0.26f, th, 20.0f, 160.0f, darkInk);
        } else {
            // Smile
            cv.drawArcThick(cx, cy + r * 0.08f, r * 0.44f, th, 25.0f, 155.0f, darkInk);
        }
        return true;
    }

    // Heart & Broken Heart
    if (cp == 0x2764u || cp == 0x1F494u) {
        const uint32_t col = 0xFFE11D48u;
        cv.drawCircleAA(cx - r * 0.34f, cy - r * 0.20f, r * 0.42f, col);
        cv.drawCircleAA(cx + r * 0.34f, cy - r * 0.20f, r * 0.42f, col);
        for (int32_t row = 0; row <= static_cast<int32_t>(r * 0.85f); ++row) {
            const float t = static_cast<float>(row) / std::max(1.0f, r * 0.85f);
            const float halfW = (r * 0.72f) * (1.0f - t);
            cv.fillRect(static_cast<int32_t>(cx - halfW), static_cast<int32_t>(cy - r * 0.05f) + row,
                        std::max<int32_t>(1, static_cast<int32_t>(halfW * 2.0f)), 1, col);
        }
        if (cp == 0x1F494u) {
            cv.drawSegmentAA(cx, cy - r * 0.45f, cx - r * 0.14f, cy, th, 0xFFFFFFFFu);
            cv.drawSegmentAA(cx - r * 0.14f, cy, cx + r * 0.10f, cy + r * 0.55f, th, 0xFFFFFFFFu);
        }
        return true;
    }

    // Star / Sparkles
    if (cp == 0x2B50u || cp == 0x2728u) {
        const uint32_t col = 0xFFFBBF24u;
        cv.drawSegmentAA(cx, cy - r * 0.85f, cx, cy + r * 0.85f, th * 1.15f, col);
        cv.drawSegmentAA(cx - r * 0.85f, cy, cx + r * 0.85f, cy, th * 1.15f, col);
        cv.drawSegmentAA(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.55f, th * 0.9f, col);
        cv.drawSegmentAA(cx - r * 0.55f, cy + r * 0.55f, cx + r * 0.55f, cy - r * 0.55f, th * 0.9f, col);
        cv.drawCircleAA(cx, cy, r * 0.34f, col);
        return true;
    }

    // Fire
    if (cp == 0x1F525u) {
        cv.drawCircleAA(cx, cy + r * 0.18f, r * 0.62f, 0xFFF97316u);
        cv.drawSegmentAA(cx, cy - r * 0.88f, cx - r * 0.38f, cy + r * 0.15f, th * 1.6f, 0xFFF97316u);
        cv.drawSegmentAA(cx, cy - r * 0.88f, cx + r * 0.38f, cy + r * 0.15f, th * 1.6f, 0xFFF97316u);
        cv.drawCircleAA(cx, cy + r * 0.28f, r * 0.30f, 0xFFFDE047u);
        return true;
    }

    // Green Checkmark
    if (cp == 0x2705u) {
        cv.fillRoundRect(static_cast<int32_t>(cx - r), static_cast<int32_t>(cy - r),
                         static_cast<int32_t>(r * 2.0f), static_cast<int32_t>(r * 2.0f), r * 0.35f, 0xFF16A34Au);
        cv.drawSegmentAA(cx - r * 0.45f, cy + r * 0.05f, cx - r * 0.10f, cy + r * 0.42f, th * 1.25f, 0xFFFFFFFFu);
        cv.drawSegmentAA(cx - r * 0.10f, cy + r * 0.42f, cx + r * 0.52f, cy - r * 0.38f, th * 1.25f, 0xFFFFFFFFu);
        return true;
    }

    // Thumbs up / down / hands / party / coffee / cake / rose / music / phone
    if (cp == 0x1F44Du || cp == 0x1F44Eu || cp == 0x1F64Fu || cp == 0x1F44Cu || cp == 0x1F44Fu || cp == 0x1F64Cu) {
        const uint32_t skin = 0xFFFBBF24u;
        const uint32_t cuff = 0xFF2563EBu;
        cv.drawCircleAA(cx, cy + r * 0.10f, r * 0.55f, skin);
        if (cp == 0x1F44Du) {
            cv.drawSegmentAA(cx - r * 0.05f, cy - r * 0.15f, cx - r * 0.05f, cy - r * 0.78f, th * 1.6f, skin);
            cv.fillRoundRect(static_cast<int32_t>(cx - r * 0.78f), static_cast<int32_t>(cy - r * 0.15f),
                             static_cast<int32_t>(r * 0.36f), static_cast<int32_t>(r * 0.72f), r * 0.12f, cuff);
        } else if (cp == 0x1F44Eu) {
            cv.drawSegmentAA(cx - r * 0.05f, cy + r * 0.15f, cx - r * 0.05f, cy + r * 0.78f, th * 1.6f, skin);
            cv.fillRoundRect(static_cast<int32_t>(cx - r * 0.78f), static_cast<int32_t>(cy - r * 0.55f),
                             static_cast<int32_t>(r * 0.36f), static_cast<int32_t>(r * 0.72f), r * 0.12f, cuff);
        } else {
            cv.drawCircleAA(cx - r * 0.25f, cy - r * 0.25f, r * 0.26f, skin);
            cv.drawCircleAA(cx + r * 0.25f, cy - r * 0.25f, r * 0.26f, skin);
        }
        return true;
    }

    if (cp == 0x1F389u) {
        cv.drawSegmentAA(cx - r * 0.65f, cy + r * 0.65f, cx + r * 0.15f, cy - r * 0.15f, th * 2.2f, 0xFFF59E0Bu);
        cv.drawCircleAA(cx + r * 0.48f, cy - r * 0.48f, r * 0.20f, 0xFFEF4444u);
        cv.drawCircleAA(cx - r * 0.10f, cy - r * 0.68f, r * 0.16f, 0xFF3B82F6u);
        cv.drawCircleAA(cx + r * 0.68f, cy + r * 0.05f, r * 0.16f, 0xFF10B981u);
        return true;
    }

    if (cp == 0x2615u) {
        cv.fillRoundRect(static_cast<int32_t>(cx - r * 0.55f), static_cast<int32_t>(cy - r * 0.15f),
                         static_cast<int32_t>(r * 1.05f), static_cast<int32_t>(r * 0.85f), r * 0.24f, 0xFF78350Fu);
        cv.drawRoundBorder(static_cast<int32_t>(cx + r * 0.38f), static_cast<int32_t>(cy - r * 0.02f),
                           static_cast<int32_t>(r * 0.38f), static_cast<int32_t>(r * 0.45f), r * 0.18f, 0xFF78350Fu, th);
        cv.drawSegmentAA(cx - r * 0.20f, cy - r * 0.35f, cx - r * 0.10f, cy - r * 0.72f, th * 0.8f, 0xFF94A3B8u);
        cv.drawSegmentAA(cx + r * 0.15f, cy - r * 0.35f, cx + r * 0.25f, cy - r * 0.72f, th * 0.8f, 0xFF94A3B8u);
        return true;
    }

    if (cp == 0x1F382u) {
        cv.fillRoundRect(static_cast<int32_t>(cx - r * 0.70f), static_cast<int32_t>(cy - r * 0.10f),
                         static_cast<int32_t>(r * 1.40f), static_cast<int32_t>(r * 0.80f), r * 0.16f, 0xFFF472B6u);
        cv.fillRect(static_cast<int32_t>(cx - r * 0.70f), static_cast<int32_t>(cy - r * 0.10f),
                    static_cast<int32_t>(r * 1.40f), static_cast<int32_t>(r * 0.26f), 0xFFFDF2F8u);
        cv.drawSegmentAA(cx, cy - r * 0.12f, cx, cy - r * 0.56f, th, 0xFF3B82F6u);
        cv.drawCircleAA(cx, cy - r * 0.70f, r * 0.16f, 0xFFF97316u);
        return true;
    }

    if (cp == 0x1F339u) {
        cv.drawSegmentAA(cx, cy + r * 0.10f, cx, cy + r * 0.85f, th, 0xFF16A34Au);
        cv.drawCircleAA(cx, cy - r * 0.22f, r * 0.52f, 0xFFE11D48u);
        cv.drawCircleAA(cx - r * 0.12f, cy - r * 0.30f, r * 0.20f, 0xFFFB7185u);
        return true;
    }

    if (cp == 0x1F3B5u) {
        cv.drawCircleAA(cx - r * 0.34f, cy + r * 0.45f, r * 0.24f, 0xFF6366F1u);
        cv.drawCircleAA(cx + r * 0.38f, cy + r * 0.32f, r * 0.24f, 0xFF6366F1u);
        cv.drawSegmentAA(cx - r * 0.15f, cy + r * 0.40f, cx - r * 0.15f, cy - r * 0.55f, th, 0xFF6366F1u);
        cv.drawSegmentAA(cx + r * 0.56f, cy + r * 0.28f, cx + r * 0.56f, cy - r * 0.68f, th, 0xFF6366F1u);
        cv.drawSegmentAA(cx - r * 0.15f, cy - r * 0.55f, cx + r * 0.56f, cy - r * 0.68f, th * 1.4f, 0xFF6366F1u);
        return true;
    }

    if (cp == 0x1F4F1u) {
        cv.fillRoundRect(static_cast<int32_t>(cx - r * 0.48f), static_cast<int32_t>(cy - r * 0.82f),
                         static_cast<int32_t>(r * 0.96f), static_cast<int32_t>(r * 1.64f), r * 0.20f, 0xFF334155u);
        cv.fillRect(static_cast<int32_t>(cx - r * 0.34f), static_cast<int32_t>(cy - r * 0.58f),
                    static_cast<int32_t>(r * 0.68f), static_cast<int32_t>(r * 0.98f), 0xFF38BDF8u);
        cv.drawCircleAA(cx, cy + r * 0.60f, r * 0.12f, 0xFF94A3B8u);
        return true;
    }

    // INR Rupee symbol fallback (₹ U+20B9)
    if (cp == 0x20B9u) {
        cv.drawSegmentAA(cx - r * 0.55f, cy - r * 0.65f, cx + r * 0.55f, cy - r * 0.65f, th, fgArgb);
        cv.drawSegmentAA(cx - r * 0.55f, cy - r * 0.25f, cx + r * 0.55f, cy - r * 0.25f, th, fgArgb);
        cv.drawArcThick(cx - r * 0.08f, cy - r * 0.25f, r * 0.42f, th, -90.0f, 90.0f, fgArgb);
        cv.drawSegmentAA(cx - r * 0.35f, cy + r * 0.16f, cx + r * 0.42f, cy + r * 0.72f, th, fgArgb);
        return true;
    }

    // Generic colorful badge fallback for any other emoji range
    if (cp >= 0x1F300u && cp <= 0x1FAFFu) {
        cv.drawCircleAA(cx, cy, r * 0.80f, 0xFF38BDF8u);
        cv.drawCircleAA(cx, cy, r * 0.42f, 0xFFFFFFFFu, 180u);
        return true;
    }
    return false;
}

void renderSymbolPickerStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
) {
    const OvlCanvas cv = makeCanvas(ctx);
    const bool hi = (ctx.w >= 400);
    const bool dark = isDark(ctx.screenBgArgb);
    const uint32_t bg = ctx.screenBgArgb;
    const uint32_t chromeBg = dark ? adjustArgb(bg, 14) : 0xFFFFFFFFu;
    const uint32_t divider = dark ? adjustArgb(bg, 32) : lerpArgb(bg, ctx.textSecondaryArgb, 1, 5);
    const uint32_t focusBg = dark ? lerpArgb(chromeBg, ctx.accentArgb, 1, 3) : lerpArgb(0xFFFFFFFFu, ctx.accentArgb, 1, 7);
    const uint32_t pillBg = dark ? adjustArgb(chromeBg, 18) : lerpArgb(bg, ctx.accentArgb, 1, 14);

    // Edge-to-edge fill across the entire picker region
    cv.fillRect(0, topY, ctx.w, std::max(0, botY - topY), bg);

    // Top Edge-to-Edge Segmented Tab Strip ([Emoji] | [Symbol])
    const int32_t tabBarH = hi ? 64 : 26;
    cv.fillRect(0, topY, ctx.w, tabBarH, chromeBg);
    cv.fillRect(0, topY + tabBarH - (hi ? 2 : 1), ctx.w, hi ? 2 : 1, divider);

    const int32_t halfW = ctx.w / 2;
    const int32_t tabPad = hi ? 8 : 3;
    const int32_t tabSc = hi ? 3 : 1;
    const int32_t tabGlyphH = NokiaFontEngine::instance().hasAnyFontLoaded() ? OvlCanvas::ttfPxHeight(tabSc) : (7 * tabSc);

    for (int32_t t = 0; t < 2; ++t) {
        const bool isActive = (state.symbolTab == t);
        const bool hasFocus = state.symbolInTabBar && isActive;
        const int32_t tx = (t == 0) ? tabPad : (halfW + tabPad / 2);
        const int32_t tw = halfW - tabPad - tabPad / 2;
        const int32_t ty = topY + tabPad;
        const int32_t th = tabBarH - tabPad * 2 - (hi ? 2 : 1);
        const uint32_t tBg = hasFocus ? ctx.accentArgb : (isActive ? focusBg : pillBg);
        const uint32_t tFg = hasFocus ? 0xFFFFFFFFu : (isActive ? ctx.accentArgb : ctx.textSecondaryArgb);
        cv.fillRoundRect(tx, ty, tw, th, hi ? 14.0f : 6.0f, tBg);
        if (isActive && !hasFocus) {
            cv.drawRoundBorder(tx, ty, tw, th, hi ? 14.0f : 6.0f, ctx.accentArgb, hi ? 2.0f : 1.0f);
        }
        cv.drawCenteredText(tx + tw / 2, ty + (th - tabGlyphH) / 2, t == 0 ? "Emoji" : "Symbol", tFg, tabSc);
    }

    // 5-Column Edge-to-Edge Palette Grid (NO footer navigation hints)
    const int32_t gridTop = topY + tabBarH;
    const int32_t gridH = std::max(1, botY - gridTop);
    const auto& fallbackList = (state.symbolTab == 1)
        ? NokiaInputService::symbolPalette()
        : NokiaInputService::emojiPalette();
    const auto& items = state.symbolItems.empty() ? fallbackList : state.symbolItems;
    const int32_t count = static_cast<int32_t>(items.size());
    if (count <= 0) return;

    constexpr int32_t kCols = 5;
    const int32_t totalRows = (count + kCols - 1) / kCols;
    const int32_t outerPad = hi ? 10 : 4;
    const int32_t gap = hi ? 8 : 3;
    const int32_t cellW = std::max(12, (ctx.w - outerPad * 2 - gap * (kCols - 1)) / kCols);
    const int32_t prefCellH = std::max(hi ? 66 : 26, (gridH - outerPad * 2 - gap * 5) / 6);
    const int32_t visRows = std::max(1, (gridH - outerPad * 2 + gap) / (prefCellH + gap));
    const int32_t cellH = std::min(prefCellH + (hi ? 8 : 4), std::max(20, (gridH - outerPad * 2 - gap * (visRows - 1)) / visRows));

    const int32_t selIdx = std::clamp<int32_t>(state.symbolSelectedIdx, 0, count - 1);
    const int32_t selRow = selIdx / kCols;
    int32_t firstRow = 0;
    if (selRow >= visRows) firstRow = selRow - visRows + 1;
    if (firstRow + visRows > totalRows) firstRow = std::max(0, totalRows - visRows);

    const int32_t usedH = std::min(totalRows, visRows) * cellH + std::max(0, std::min(totalRows, visRows) - 1) * gap;
    const int32_t startY = gridTop + std::max(outerPad, (gridH - usedH) / 2);

    for (int32_t r = 0; r < visRows && (firstRow + r) < totalRows; ++r) {
        const int32_t rowIdx = firstRow + r;
        const int32_t cy = startY + r * (cellH + gap);
        for (int32_t c = 0; c < kCols; ++c) {
            const int32_t itemIdx = rowIdx * kCols + c;
            if (itemIdx >= count) break;
            const int32_t cx = outerPad + c * (cellW + gap);
            const bool focused = (!state.symbolInTabBar && itemIdx == selIdx);
            const float rad = hi ? 14.0f : 6.0f;

            cv.fillRoundRect(cx, cy, cellW, cellH, rad, focused ? focusBg : chromeBg);
            cv.drawRoundBorder(
                cx, cy, cellW, cellH, rad,
                focused ? ctx.accentArgb : divider,
                focused ? (hi ? 2.6f : 1.3f) : (hi ? 1.0f : 0.7f)
            );

            const std::string& glyph = items[static_cast<size_t>(itemIdx)];
            size_t pos = 0;
            const uint32_t cp = NokiaFontEngine::decodeUtf8(glyph, pos);
            if (state.symbolTab == 0 && isEmojiOrSpecialGlyph(cp)) {
                const int32_t box = std::min(cellW, cellH) - (hi ? 18 : 8);
                drawInlineEmojiOrSymbol(
                    ctx.pixels, ctx.stride, ctx.w, ctx.h,
                    cx + (cellW - box) / 2,
                    cy + (cellH - box) / 2,
                    box,
                    cp,
                    ctx.textPrimaryArgb
                );
            } else {
                const int32_t gSc = hi ? 4 : 2;
                const int32_t gH = NokiaFontEngine::instance().hasAnyFontLoaded() ? OvlCanvas::ttfPxHeight(gSc) : (7 * gSc);
                cv.drawCenteredText(cx + cellW / 2, cy + (cellH - gH) / 2, glyph, focused ? ctx.accentArgb : ctx.textPrimaryArgb, gSc);
            }
        }
    }
}

void renderBootSplashScreen(
    const NokiaFbOverlayRenderCtx& ctx,
    const NokiaFbRenderState& state
) {
    const OvlCanvas cv = makeCanvas(ctx);
    const bool hi = (ctx.w >= 400);
    cv.fillGradientV(0, 0, ctx.w, ctx.h, adjustArgb(ctx.headerTopArgb, -18), 0xFF040D1Eu);

    const float cx = static_cast<float>(ctx.w) * 0.5f;
    const float cy = static_cast<float>(ctx.h) * 0.40f;
    const float ringR = hi ? 64.0f : 28.0f;
    cv.drawCircleAA(cx, cy, ringR * 1.45f, ctx.accentArgb, 56u);
    cv.drawArcThick(cx, cy, ringR, hi ? 6.0f : 3.0f, -180.0f, 180.0f, 0xFFFFFFFFu);

    const int32_t logoSc = hi ? 7 : 3;
    cv.drawCenteredText(ctx.w / 2, static_cast<int32_t>(cy - 7 * logoSc / 2), "NOKIA", 0xFFFFFFFFu, logoSc);

    const int32_t subSc = hi ? 3 : 1;
    cv.drawCenteredText(ctx.w / 2, static_cast<int32_t>(cy + ringR) + (hi ? 26 : 12), "Series 40 OS", 0xFFB8D4F8u, subSc);

    // Boot progress bar
    const int32_t barW = std::min(ctx.w - (hi ? 96 : 40), hi ? 280 : 140);
    const int32_t barH = hi ? 10 : 4;
    const int32_t barX = (ctx.w - barW) / 2;
    const int32_t barY = ctx.h - (hi ? 110 : 48);
    const int32_t pct = std::clamp(state.bootProgress, 0, 100);
    cv.fillRoundRect(barX, barY, barW, barH, static_cast<float>(barH) * 0.5f, 0xFF1A2D4Cu);
    const int32_t fw = (barW * pct) / 100;
    if (fw > 0) {
        cv.fillRoundRect(barX, barY, std::max(barH, fw), barH, static_cast<float>(barH) * 0.5f, 0xFFFFFFFFu);
    }
}

void renderTextInputStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
) {
    const OvlCanvas cv = makeCanvas(ctx);
    const bool hi = (ctx.w >= 400);
    const bool dark = isDark(ctx.screenBgArgb);
    const uint32_t bg = ctx.screenBgArgb;
    const uint32_t cardBg = dark ? adjustArgb(bg, 14) : 0xFFFFFFFFu;
    const uint32_t borderCol = state.inputHasSelection ? 0xFFF59E0Bu : ctx.accentArgb;
    const uint32_t pillBg = dark ? adjustArgb(bg, 24) : lerpArgb(bg, ctx.accentArgb, 1, 10);

    cv.fillRect(0, topY, ctx.w, std::max(0, botY - topY), bg);

    const int32_t pad = hi ? 16 : 6;
    const bool hasT9 = !state.t9Candidates.empty();
    const int32_t t9BarH = hasT9 ? (hi ? 54 : 22) : 0;
    const int32_t cardX = pad;
    const int32_t cardY = topY + pad;
    const int32_t cardW = std::max(32, ctx.w - pad * 2);
    const int32_t cardH = std::max(hi ? 80 : 34, botY - topY - pad * 2 - t9BarH - (hasT9 ? (hi ? 10 : 4) : 0));

    cv.fillRoundRect(cardX, cardY, cardW, cardH, hi ? 18.0f : 8.0f, cardBg);
    cv.drawRoundBorder(cardX, cardY, cardW, cardH, hi ? 18.0f : 8.0f, borderCol, hi ? 2.2f : 1.1f);

    const int32_t textPad = hi ? 16 : 6;
    const int32_t tx0 = cardX + textPad;
    const int32_t ty0 = cardY + textPad;
    const int32_t maxW = std::max(24, cardW - textPad * 2);
    const int32_t sc = hi ? 3 : 1;
    const bool hasTtf = NokiaFontEngine::instance().hasAnyFontLoaded();
    const int32_t lineH = (hasTtf ? OvlCanvas::ttfPxHeight(sc) : 7 * sc) + (hi ? 8 : 3);

    if (state.inputText.empty()) {
        if (!state.inputHint.empty()) {
            cv.drawText(tx0, ty0, state.inputHint, ctx.textSecondaryArgb, sc);
        }
        cv.fillRect(ctx.isRtl ? (tx0 + maxW - (hi ? 3 : 2)) : tx0, ty0, hi ? 3 : 2, lineH - (hi ? 4 : 1), ctx.accentArgb);
    } else {
        // Wrap grapheme clusters cleanly so multi-byte emoji never split and long notes scroll with the caret
        const auto bounds = NokiaTextEditor::graphemeBoundaries(state.inputText);
        const int32_t gCount = bounds.size() > 1u ? static_cast<int32_t>(bounds.size() - 1u) : 0;
        const int32_t targetCaret = std::clamp<int32_t>(state.inputCaretGrapheme, 0, gCount);

        struct WrappedLine {
            int32_t startG = 0;
            int32_t endG = 0;
        };
        std::vector<WrappedLine> lines;
        lines.reserve(16u);

        int32_t caretLine = 0;
        int32_t caretXOff = 0;
        bool caretPlaced = (targetCaret == 0);

        int32_t gIdx = 0;
        while (gIdx < gCount) {
            const std::string_view firstG(
                state.inputText.data() + bounds[static_cast<size_t>(gIdx)],
                bounds[static_cast<size_t>(gIdx + 1)] - bounds[static_cast<size_t>(gIdx)]
            );
            if (firstG == "\n") {
                lines.push_back(WrappedLine{gIdx, gIdx});
                ++gIdx;
                if (!caretPlaced && targetCaret == gIdx) {
                    caretLine = static_cast<int32_t>(lines.size());
                    caretXOff = 0;
                    caretPlaced = true;
                }
                if (gIdx == gCount) {
                    lines.push_back(WrappedLine{gIdx, gIdx});
                }
                continue;
            }
            int32_t lineEndG = gIdx;
            int32_t lastSpaceG = -1;
            while (lineEndG < gCount) {
                const std::string_view gSlice(
                    state.inputText.data() + bounds[static_cast<size_t>(lineEndG)],
                    bounds[static_cast<size_t>(lineEndG + 1)] - bounds[static_cast<size_t>(lineEndG)]
                );
                if (gSlice == "\n") break;
                const std::string_view candLine(
                    state.inputText.data() + bounds[static_cast<size_t>(gIdx)],
                    bounds[static_cast<size_t>(lineEndG + 1)] - bounds[static_cast<size_t>(gIdx)]
                );
                if (cv.textWidth(candLine, sc) > maxW && lineEndG > gIdx) {
                    if (lastSpaceG > gIdx) lineEndG = lastSpaceG + 1;
                    break;
                }
                if (gSlice == " ") lastSpaceG = lineEndG;
                ++lineEndG;
            }
            const int32_t lineIdx = static_cast<int32_t>(lines.size());
            lines.push_back(WrappedLine{gIdx, lineEndG});
            if (!caretPlaced && targetCaret >= gIdx && targetCaret <= lineEndG) {
                const std::string_view prefix(
                    state.inputText.data() + bounds[static_cast<size_t>(gIdx)],
                    bounds[static_cast<size_t>(targetCaret)] - bounds[static_cast<size_t>(gIdx)]
                );
                caretLine = lineIdx;
                caretXOff = cv.textWidth(prefix, sc) + (hi ? 2 : 1);
                caretPlaced = true;
            }
            gIdx = lineEndG;
            if (gIdx < gCount) {
                const std::string_view nextG(
                    state.inputText.data() + bounds[static_cast<size_t>(gIdx)],
                    bounds[static_cast<size_t>(gIdx + 1)] - bounds[static_cast<size_t>(gIdx)]
                );
                if (nextG == "\n") {
                    ++gIdx;
                    if (!caretPlaced && targetCaret == gIdx) {
                        caretLine = static_cast<int32_t>(lines.size());
                        caretXOff = 0;
                        caretPlaced = true;
                    }
                    if (gIdx == gCount) {
                        lines.push_back(WrappedLine{gIdx, gIdx});
                    }
                }
            }
        }
        if (lines.empty()) {
            lines.push_back(WrappedLine{0, 0});
        }
        if (!caretPlaced) {
            caretLine = static_cast<int32_t>(lines.size()) - 1;
            const auto& lastL = lines.back();
            const std::string_view lastStr(
                state.inputText.data() + bounds[static_cast<size_t>(lastL.startG)],
                bounds[static_cast<size_t>(lastL.endG)] - bounds[static_cast<size_t>(lastL.startG)]
            );
            caretXOff = cv.textWidth(lastStr, sc) + (hi ? 2 : 1);
        }

        const int32_t availH = std::max(lineH, (cardY + cardH - textPad / 2) - ty0);
        const int32_t maxVisLines = std::max(1, availH / lineH);
        const int32_t totalLines = static_cast<int32_t>(lines.size());
        const int32_t safeCaretLine = std::clamp<int32_t>(caretLine, 0, totalLines - 1);
        int32_t firstLine = 0;
        if (safeCaretLine >= maxVisLines) {
            firstLine = safeCaretLine - maxVisLines + 1;
        }
        const int32_t endLine = std::min<int32_t>(totalLines, firstLine + maxVisLines);
        for (int32_t li = firstLine; li < endLine; ++li) {
            const auto& ln = lines[static_cast<size_t>(li)];
            if (ln.endG > ln.startG) {
                const std::string_view lineStr(
                    state.inputText.data() + bounds[static_cast<size_t>(ln.startG)],
                    bounds[static_cast<size_t>(ln.endG)] - bounds[static_cast<size_t>(ln.startG)]
                );
                cv.drawText(tx0, ty0 + (li - firstLine) * lineH, lineStr, ctx.textPrimaryArgb, sc);
            }
        }
        const int32_t caretDrawX = std::min(tx0 + caretXOff, cardX + cardW - textPad);
        const int32_t caretDrawY = ty0 + (safeCaretLine - firstLine) * lineH;
        cv.fillRect(caretDrawX, caretDrawY, hi ? 3 : 2, lineH - (hi ? 4 : 1), ctx.accentArgb);
    }

    // T9 Candidate Strip right below input box
    if (hasT9) {
        const int32_t barY = cardY + cardH + (hi ? 8 : 3);
        int32_t px = cardX;
        const int32_t maxBarX = ctx.w - cardX;
        const int32_t cSc = hi ? 2 : 1;
        const int32_t cGlyphH = hasTtf ? OvlCanvas::ttfPxHeight(cSc) : (7 * cSc);
        const int32_t count = static_cast<int32_t>(state.t9Candidates.size());
        const int32_t sel = std::clamp<int32_t>(state.t9SelectedIndex, 0, count - 1);
        for (int32_t i = 0; i < count && px < maxBarX - (hi ? 40 : 18); ++i) {
            const std::string& word = state.t9Candidates[static_cast<size_t>(i)];
            const int32_t pillW = cv.textWidth(word, cSc) + (hi ? 24 : 10);
            if (px + pillW > maxBarX) break;
            const bool active = (i == sel);
            cv.fillRoundRect(px, barY, pillW, t9BarH - (hi ? 8 : 2), hi ? 12.0f : 5.0f, active ? ctx.accentArgb : pillBg);
            cv.drawCenteredText(
                px + pillW / 2,
                barY + (t9BarH - (hi ? 8 : 2) - cGlyphH) / 2,
                word,
                active ? 0xFFFFFFFFu : ctx.textPrimaryArgb,
                cSc
            );
            px += pillW + (hi ? 8 : 4);
        }
    }
}

void renderCameraHudStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
) {
    const OvlCanvas cv = makeCanvas(ctx);
    const bool hi = (ctx.w >= 400);
    const int32_t stageH = std::max(40, botY - topY);
    const int32_t hudTopH = hi ? 48 : 22;
    const int32_t hudBotH = hi ? 56 : 24;
    const int32_t viewY = topY + hudTopH;
    const int32_t viewH = std::max(24, stageH - hudTopH - hudBotH);

    // Top translucent camera badge strip + transparent viewfinder cutout + bottom status bar
    cv.fillRect(0, topY, ctx.w, hudTopH, 0xFF0A0E16u);
    cv.clearTransparentRect(0, viewY, ctx.w, viewH);
    cv.fillRect(0, viewY + viewH, ctx.w, botY - (viewY + viewH), 0xFF0A0E16u);

    const bool isRec = (state.bodyText.find("REC=1") != std::string::npos);
    const bool isGrid = (state.bodyText.find("GRID=1") != std::string::npos);
    const bool isFront = (state.bodyText.find("LENS=Front") != std::string::npos);
    const int32_t sc = hi ? 2 : 1;

    // Top badges: lens + zoom + filter
    const std::string leftBadge = isRec ? ("REC " + state.heroValue) : (isFront ? "Front" : "Rear");
    if (isRec) {
        cv.drawCircleAA(static_cast<float>(hi ? 20 : 10), static_cast<float>(topY + hudTopH / 2), hi ? 7.0f : 3.0f, 0xFFEF4444u);
    }
    cv.drawText(isRec ? (hi ? 34 : 16) : (hi ? 14 : 6), topY + (hudTopH - 7 * sc) / 2, leftBadge, isRec ? 0xFFFF8A80u : 0xFFFFFFFFu, sc);
    if (!state.heroSub.empty()) {
        cv.drawRightText(ctx.w - (hi ? 14 : 6), topY + (hudTopH - 7 * sc) / 2, state.heroSub, 0xFFCBD5E1u, sc);
    }

    // Crisp corner focus reticles over transparent viewfinder cutout (alpha-safe solid thin strokes)
    const int32_t pad = hi ? 22 : 10;
    const int32_t arm = hi ? 28 : 12;
    const float lw = hi ? 2.2f : 1.1f;
    const int32_t vx0 = pad;
    const int32_t vy0 = viewY + pad;
    const int32_t vx1 = ctx.w - pad;
    const int32_t vy1 = viewY + viewH - pad;
    const uint32_t retCol = isRec ? 0xFFEF4444u : 0xFFFFFFFFu;
    cv.drawSegmentAA(static_cast<float>(vx0), static_cast<float>(vy0), static_cast<float>(vx0 + arm), static_cast<float>(vy0), lw, retCol);
    cv.drawSegmentAA(static_cast<float>(vx0), static_cast<float>(vy0), static_cast<float>(vx0), static_cast<float>(vy0 + arm), lw, retCol);
    cv.drawSegmentAA(static_cast<float>(vx1), static_cast<float>(vy0), static_cast<float>(vx1 - arm), static_cast<float>(vy0), lw, retCol);
    cv.drawSegmentAA(static_cast<float>(vx1), static_cast<float>(vy0), static_cast<float>(vx1), static_cast<float>(vy0 + arm), lw, retCol);
    cv.drawSegmentAA(static_cast<float>(vx0), static_cast<float>(vy1), static_cast<float>(vx0 + arm), static_cast<float>(vy1), lw, retCol);
    cv.drawSegmentAA(static_cast<float>(vx0), static_cast<float>(vy1), static_cast<float>(vx0), static_cast<float>(vy1 - arm), lw, retCol);
    cv.drawSegmentAA(static_cast<float>(vx1), static_cast<float>(vy1), static_cast<float>(vx1 - arm), static_cast<float>(vy1), lw, retCol);
    cv.drawSegmentAA(static_cast<float>(vx1), static_cast<float>(vy1), static_cast<float>(vx1), static_cast<float>(vy1 - arm), lw, retCol);

    if (isGrid && viewH > 40) {
        const uint32_t gCol = 0xFF94A3B8u;
        cv.fillRect(ctx.w / 3, viewY, 1, viewH, gCol);
        cv.fillRect((ctx.w * 2) / 3, viewY, 1, viewH, gCol);
        cv.fillRect(0, viewY + viewH / 3, ctx.w, 1, gCol);
        cv.fillRect(0, viewY + (viewH * 2) / 3, ctx.w, 1, gCol);
    }

    // Bottom camera quick hints / zoom + timer countdown
    if (state.heroProgress > 0) {
        const int32_t tSc = hi ? 8 : 3;
        cv.drawCenteredText(ctx.w / 2, viewY + viewH / 2 - (7 * tSc) / 2, std::to_string(state.heroProgress), 0xFFFFFFFFu, tSc);
    }
    const std::string botInfo = state.heroValue.empty() ? "Up/Dn:Zoom  *:Filter  #:Lens" : state.heroValue;
    cv.drawCenteredText(ctx.w / 2, viewY + viewH + (hudBotH - 7 * sc) / 2, isRec ? "Select: Stop  *: Pause" : botInfo, 0xFFE2E8F0u, sc);
}

void renderPhotoViewerStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
) {
    const OvlCanvas cv = makeCanvas(ctx);
    const bool hi = (ctx.w >= 400);
    const bool dark = isDark(ctx.screenBgArgb);
    const uint32_t stageBg = 0xFF0B1018u;
    const int32_t stageH = std::max(32, botY - topY);
    cv.fillRect(0, topY, ctx.w, stageH, stageBg);

    const int32_t infoH = hi ? 44 : 20;
    const int32_t viewTop = topY + (hi ? 8 : 3);
    const int32_t viewBot = std::max(viewTop + 20, botY - infoH);
    const int32_t viewW = ctx.w - (hi ? 20 : 8);
    const int32_t viewH = viewBot - viewTop;

    if (state.editorPixels != nullptr && state.editorWidth > 0 && state.editorHeight > 0) {
        const int32_t rot = state.calYear != 2026 ? ((state.calYear % 360 + 360) % 360) : 0;
        const bool swap = (rot == 90 || rot == 270);
        const float imgW = static_cast<float>(swap ? state.editorHeight : state.editorWidth);
        const float imgH = static_cast<float>(swap ? state.editorWidth : state.editorHeight);
        const float zoom = std::clamp(static_cast<float>(std::max(100, state.heroProgress)) / 100.0f, 1.0f, 4.0f);
        const float scaleFit = std::min(static_cast<float>(viewW) / imgW, static_cast<float>(viewH) / imgH) * zoom;
        const int32_t dstW = std::clamp(static_cast<int32_t>(imgW * scaleFit), 8, ctx.w);
        const int32_t dstH = std::clamp(static_cast<int32_t>(imgH * scaleFit), 8, std::max(8, viewBot - viewTop));
        const int32_t dstX = (ctx.w - dstW) / 2;
        const int32_t dstY = viewTop + (viewH - dstH) / 2;
        NokiaPhotoEditorService::blitTransformedRgba(
            state.editorPixels,
            state.editorStridePx > 0 ? state.editorStridePx : state.editorWidth,
            state.editorWidth,
            state.editorHeight,
            ctx.pixels,
            ctx.stride,
            ctx.w,
            ctx.h,
            dstX,
            dstY,
            dstW,
            dstH,
            rot,
            false,
            false,
            PhotoEditorFilter::NORMAL,
            0
        );
    } else {
        const int32_t sc = hi ? 3 : 1;
        cv.drawCenteredText(ctx.w / 2, viewTop + viewH / 2 - (7 * sc) / 2, state.heroValue.empty() ? "No image preview" : state.heroValue, 0xFFCBD5E1u, sc);
    }

    cv.fillRect(0, viewBot, ctx.w, botY - viewBot, dark ? 0xFF101824u : 0xFF152030u);
    const int32_t sc = hi ? 2 : 1;
    if (!state.heroSub.empty()) {
        cv.drawText(hi ? 14 : 6, viewBot + (infoH - 7 * sc) / 2, state.heroSub, 0xFFE2E8F0u, sc);
    }
    if (!state.bodyText.empty()) {
        cv.drawRightText(ctx.w - (hi ? 14 : 6), viewBot + (infoH - 7 * sc) / 2, state.bodyText, 0xFF94A3B8u, sc);
    }
}

void renderBrowserHudStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
) {
    const OvlCanvas cv = makeCanvas(ctx);
    const bool hi = (ctx.w >= 400);
    const bool dark = isDark(ctx.screenBgArgb);
    const uint32_t barBg = dark ? adjustArgb(ctx.screenBgArgb, 14) : 0xFFF1F5F9u;
    const uint32_t pillBg = dark ? adjustArgb(ctx.screenBgArgb, 26) : 0xFFFFFFFFu;
    const int32_t urlBarH = hi ? 54 : 24;
    const int32_t stageTop = topY + urlBarH;
    const int32_t stageH = std::max(24, botY - stageTop);

    cv.fillRect(0, topY, ctx.w, urlBarH, barBg);
    const int32_t pad = hi ? 10 : 4;
    cv.fillRoundRect(pad, topY + (hi ? 6 : 2), ctx.w - pad * 2, urlBarH - (hi ? 12 : 4), hi ? 14.0f : 6.0f, pillBg);
    cv.drawRoundBorder(pad, topY + (hi ? 6 : 2), ctx.w - pad * 2, urlBarH - (hi ? 12 : 4), hi ? 14.0f : 6.0f, ctx.accentArgb, 1.2f);
    const int32_t sc = hi ? 2 : 1;
    const std::string urlTxt = state.heroValue.empty() ? "https://..." : state.heroValue;
    cv.drawText(pad + (hi ? 12 : 5), topY + (urlBarH - 7 * sc) / 2, urlTxt, ctx.textPrimaryArgb, sc);

    if (state.heroProgress >= 0 && state.heroProgress < 100) {
        const int32_t pw = ((ctx.w) * std::clamp(state.heroProgress, 0, 100)) / 100;
        cv.fillRect(0, stageTop - (hi ? 3 : 1), pw, hi ? 3 : 1, ctx.accentArgb);
    }

    // Transparent cutout so underlying Chromium / WebView host renders cleanly below address bar
    cv.clearTransparentRect(0, stageTop, ctx.w, stageH);
}

} // namespace nokia
