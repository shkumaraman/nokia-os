#include "NokiaFbIcons.hpp"

#include <algorithm>
#include <cmath>
#include <cstddef>

namespace nokia {

namespace {

constexpr uint8_t chR(uint32_t argb) noexcept { return static_cast<uint8_t>((argb >> 16) & 0xFFu); }
constexpr uint8_t chG(uint32_t argb) noexcept { return static_cast<uint8_t>((argb >> 8) & 0xFFu); }
constexpr uint8_t chB(uint32_t argb) noexcept { return static_cast<uint8_t>(argb & 0xFFu); }

constexpr uint32_t lerpArgbF(uint32_t c0, uint32_t c1, float t) noexcept {
    const float u = std::clamp(t, 0.0f, 1.0f);
    const float inv = 1.0f - u;
    const uint8_t r = static_cast<uint8_t>(std::clamp(chR(c0) * inv + chR(c1) * u, 0.0f, 255.0f));
    const uint8_t g = static_cast<uint8_t>(std::clamp(chG(c0) * inv + chG(c1) * u, 0.0f, 255.0f));
    const uint8_t b = static_cast<uint8_t>(std::clamp(chB(c0) * inv + chB(c1) * u, 0.0f, 255.0f));
    return 0xFF000000u | (static_cast<uint32_t>(r) << 16) | (static_cast<uint32_t>(g) << 8) | b;
}

inline void blendAaPx(
    uint32_t* pixels,
    int32_t stridePx,
    int32_t bufW,
    int32_t bufH,
    int32_t x,
    int32_t y,
    uint32_t argb,
    float alpha
) noexcept {
    if (x < 0 || y < 0 || x >= bufW || y >= bufH || alpha <= 0.002f) return;
    const float a = std::clamp(alpha, 0.0f, 1.0f);
    uint32_t& dst = pixels[static_cast<size_t>(y) * static_cast<size_t>(stridePx) + static_cast<size_t>(x)];
    const float dr = static_cast<float>(dst & 0xFFu);
    const float dg = static_cast<float>((dst >> 8) & 0xFFu);
    const float db = static_cast<float>((dst >> 16) & 0xFFu);
    const float inv = 1.0f - a;
    const uint8_t nr = static_cast<uint8_t>(std::clamp(chR(argb) * a + dr * inv, 0.0f, 255.0f));
    const uint8_t ng = static_cast<uint8_t>(std::clamp(chG(argb) * a + dg * inv, 0.0f, 255.0f));
    const uint8_t nb = static_cast<uint8_t>(std::clamp(chB(argb) * a + db * inv, 0.0f, 255.0f));
    dst = static_cast<uint32_t>(nr) |
          (static_cast<uint32_t>(ng) << 8) |
          (static_cast<uint32_t>(nb) << 16) |
          0xFF000000u;
}

// Signed distance to a rounded box centered at (0,0) with half-extents (hx,hy) and radius r
inline float sdRoundBox(float px, float py, float hx, float hy, float r) noexcept {
    const float qx = std::fabs(px) - (hx - r);
    const float qy = std::fabs(py) - (hy - r);
    const float ox = std::max(qx, 0.0f);
    const float oy = std::max(qy, 0.0f);
    return std::sqrt(ox * ox + oy * oy) + std::min(std::max(qx, qy), 0.0f) - r;
}

inline float sdCircle(float px, float py, float cx, float cy, float r) noexcept {
    const float dx = px - cx;
    const float dy = py - cy;
    return std::sqrt(dx * dx + dy * dy) - r;
}

inline float sdSegment(float px, float py, float ax, float ay, float bx, float by) noexcept {
    const float pax = px - ax;
    const float pay = py - ay;
    const float bax = bx - ax;
    const float bay = by - ay;
    const float denom = bax * bax + bay * bay;
    const float h = (denom > 1e-6f) ? std::clamp((pax * bax + pay * bay) / denom, 0.0f, 1.0f) : 0.0f;
    const float dx = pax - bax * h;
    const float dy = pay - bay * h;
    return std::sqrt(dx * dx + dy * dy);
}

inline float sdRing(float px, float py, float cx, float cy, float r, float halfThick) noexcept {
    return std::fabs(sdCircle(px, py, cx, cy, r)) - halfThick;
}

inline float cov(float dist, float aa = 0.85f) noexcept {
    return std::clamp(0.5f - dist / std::max(0.0005f, aa), 0.0f, 1.0f);
}

struct IconPalette {
    uint32_t top;
    uint32_t bot;
    uint32_t rim;
};

constexpr IconPalette kIconPalettes[16] = {
    {0xFFFFCA28u, 0xFFE65100u, 0xFFFFE57Fu}, // 0 Messaging (warm gold-orange)
    {0xFF38BDF8u, 0xFF0369A1u, 0xFFBAE6FDu}, // 1 Mail (sky blue)
    {0xFF60A5FAu, 0xFF1D4ED8u, 0xFFBFDBFEu}, // 2 Contacts (royal blue)
    {0xFF4ADE80u, 0xFF15803Du, 0xFFBBF7D0u}, // 3 Call log (fresh green)
    {0xFFF472B6u, 0xFFBE185Du, 0xFFFBCFE8u}, // 4 Gallery (vivid magenta-pink)
    {0xFF2DD4BFu, 0xFF0F766Eu, 0xFF99F6E4u}, // 5 Files (teal)
    {0xFFFB7185u, 0xFFBE123Cu, 0xFFFECDD3u}, // 6 Media (crimson red)
    {0xFFA78BFAu, 0xFF6D28D9u, 0xFFDDD6FEu}, // 7 Organiser (violet purple)
    {0xFF22D3EEu, 0xFF0E7490u, 0xFFA5F3FCu}, // 8 Calendar (ocean cyan)
    {0xFFFB923Cu, 0xFFC2410Cu, 0xFFFED7AAu}, // 9 Calculator (tangerine)
    {0xFF818CF8u, 0xFF3730A3u, 0xFFC7D2FEu}, // 10 Apps (indigo)
    {0xFF6366F1u, 0xFF312E81u, 0xFFC7D2FEu}, // 11 Alarms (deep indigo)
    {0xFF64748Bu, 0xFF1E293Bu, 0xFFCBD5E1u}, // 12 Camera (titanium slate)
    {0xFF0EA5E9u, 0xFF075985u, 0xFF7DD3FCu}, // 13 Internet (ocean globe blue)
    {0xFF94A3B8u, 0xFF334155u, 0xFFE2E8F0u}, // 14 Settings (brushed steel)
    {0xFF34D399u, 0xFF047857u, 0xFFA7F3D0u}  // 15 SIM services (emerald)
};

// Returns (color, alpha) in normalized icon coordinates u, v in [-0.5, +0.5]
void sampleIconGlyph(int32_t idx, float u, float v, float pxUnit, uint32_t& outColor, float& outAlpha) noexcept {
    const float aa = std::max(0.004f, pxUnit * 0.85f);
    outColor = 0xFFFFFFFFu;
    outAlpha = 0.0f;

    auto paint = [&](float dist, uint32_t col, float op = 1.0f) {
        const float a = cov(dist, aa) * op;
        if (a > 0.002f) {
            if (outAlpha < 0.002f || a >= 0.999f) {
                outColor = col;
                outAlpha = a;
            } else {
                const float na = a + outAlpha * (1.0f - a);
                const float mix = a / std::max(1e-5f, na);
                outColor = lerpArgbF(outColor, col, mix);
                outAlpha = na;
            }
        }
    };

    switch (idx) {
        case 0: { // Messaging: sleek rounded speech-envelope
            const float body = sdRoundBox(u, v + 0.02f, 0.27f, 0.18f, 0.05f);
            paint(body, 0xFFFFFFFFu);
            const float tail = sdSegment(u, v, -0.12f, 0.15f, -0.22f, 0.26f) - 0.032f;
            paint(tail, 0xFFFFFFFFu);
            const float flapL = sdSegment(u, v, -0.21f, -0.10f, 0.0f, 0.06f) - 0.023f;
            const float flapR = sdSegment(u, v, 0.21f, -0.10f, 0.0f, 0.06f) - 0.023f;
            paint(std::min(flapL, flapR), 0xFFE65100u);
            break;
        }
        case 1: { // Mail: envelope + glossy red @ badge
            const float body = sdRoundBox(u, v + 0.04f, 0.27f, 0.175f, 0.045f);
            paint(body, 0xFFFFFFFFu);
            const float flap = std::min(
                sdSegment(u, v, -0.22f, -0.09f, 0.0f, 0.08f) - 0.024f,
                sdSegment(u, v, 0.22f, -0.09f, 0.0f, 0.08f) - 0.024f
            );
            paint(flap, 0xFF0369A1u);
            paint(sdCircle(u, v, 0.19f, -0.15f, 0.125f), 0xFFEF4444u);
            paint(sdRing(u, v, 0.19f, -0.15f, 0.062f, 0.019f), 0xFFFFFFFFu);
            paint(sdCircle(u, v, 0.19f, -0.15f, 0.024f), 0xFFFFFFFFu);
            break;
        }
        case 2: { // Contacts: crisp portrait avatar
            const float head = sdCircle(u, v, 0.0f, -0.12f, 0.132f);
            const float shoulders = sdRoundBox(u, v - 0.17f, 0.23f, 0.125f, 0.115f);
            paint(std::min(head, shoulders), 0xFFFFFFFFu);
            paint(sdRoundBox(u - 0.23f, v + 0.14f, 0.045f, 0.022f, 0.01f), 0xFFBFDBFEu);
            paint(sdRoundBox(u - 0.23f, v + 0.04f, 0.045f, 0.022f, 0.01f), 0xFFBFDBFEu);
            break;
        }
        case 3: { // Call Register: classic handset + diagonal outgoing arrow
            const float ear = sdRoundBox(u + 0.11f, v + 0.12f, 0.085f, 0.052f, 0.036f);
            const float mouth = sdRoundBox(u + 0.11f, v - 0.15f, 0.085f, 0.052f, 0.036f);
            const float stem = sdSegment(u, v, -0.16f, -0.12f, -0.16f, 0.15f) - 0.048f;
            paint(std::min({ear, mouth, stem}), 0xFFFFFFFFu);
            const float arrow = std::min({
                sdSegment(u, v, 0.04f, 0.10f, 0.21f, -0.10f) - 0.028f,
                sdSegment(u, v, 0.08f, -0.10f, 0.21f, -0.10f) - 0.028f,
                sdSegment(u, v, 0.21f, -0.10f, 0.21f, 0.04f) - 0.028f
            });
            paint(arrow, 0xFFDCFCE7u);
            break;
        }
        case 4: { // Gallery: crisp photo frame with golden sun & clamped mountains
            paint(sdRoundBox(u, v, 0.275f, 0.225f, 0.05f), 0xFFFFFFFFu);
            const float innerRect = sdRoundBox(u, v, 0.21f, 0.16f, 0.02f);
            paint(innerRect, 0xFF3B0764u);
            paint(std::max(innerRect, sdCircle(u, v, 0.105f, -0.065f, 0.056f)), 0xFFFDE047u);
            const float m1 = std::max(innerRect, std::max(v - 0.16f, (std::fabs(u + 0.07f) * 1.15f - (v + 0.02f)) / 1.52f));
            const float m2 = std::max(innerRect, std::max(v - 0.16f, (std::fabs(u - 0.08f) * 1.25f - (v - 0.02f)) / 1.60f));
            paint(std::min(m1, m2), 0xFFEC4899u);
            break;
        }
        case 5: { // Files: layered golden-cream folder
            const float tab = sdRoundBox(u + 0.13f, v + 0.16f, 0.125f, 0.068f, 0.028f);
            const float back = sdRoundBox(u, v + 0.02f, 0.265f, 0.195f, 0.045f);
            paint(std::min(tab, back), 0xFFFDE68Au);
            const float front = sdRoundBox(u, v - 0.05f, 0.265f, 0.15f, 0.04f);
            paint(front, 0xFFFFFFFFu);
            paint(sdRoundBox(u, v - 0.03f, 0.145f, 0.020f, 0.009f), 0xFF0F766Eu, 0.85f);
            break;
        }
        case 6: { // Media: crisp twin eighth music notes
            const float stemL = sdSegment(u, v, -0.10f, -0.18f, -0.10f, 0.16f) - 0.028f;
            const float stemR = sdSegment(u, v, 0.18f, -0.23f, 0.18f, 0.10f) - 0.028f;
            const float beam = sdSegment(u, v, -0.10f, -0.17f, 0.18f, -0.22f) - 0.044f;
            const float headL = sdCircle(u, v, -0.165f, 0.17f, 0.086f);
            const float headR = sdCircle(u, v, 0.115f, 0.11f, 0.086f);
            paint(std::min({stemL, stemR, beam, headL, headR}), 0xFFFFFFFFu);
            break;
        }
        case 7: { // Organiser: sleek briefcase with clasp
            const float handle = sdRing(u, v, 0.0f, -0.18f, 0.092f, 0.026f);
            if (v < -0.12f) paint(handle, 0xFFFFFFFFu);
            paint(sdRoundBox(u, v - 0.04f, 0.265f, 0.185f, 0.05f), 0xFFFFFFFFu);
            paint(sdRoundBox(u, v - 0.01f, 0.265f, 0.018f, 0.006f), 0xFF6D28D9u, 0.78f);
            paint(sdRoundBox(u, v - 0.02f, 0.06f, 0.045f, 0.018f), 0xFFEDE9FEu);
            paint(sdCircle(u, v, 0.0f, 0.02f, 0.022f), 0xFF5B21B6u);
            break;
        }
        case 8: { // Calendar: white sheet + red header + rings + dots
            paint(sdRoundBox(u, v - 0.02f, 0.245f, 0.235f, 0.045f), 0xFFFFFFFFu);
            const float header = sdRoundBox(u, v + 0.15f, 0.245f, 0.072f, 0.028f);
            paint(header, 0xFFEF4444u);
            paint(sdRoundBox(u + 0.11f, v + 0.22f, 0.026f, 0.048f, 0.012f), 0xFFF1F5F9u);
            paint(sdRoundBox(u - 0.11f, v + 0.22f, 0.026f, 0.048f, 0.012f), 0xFFF1F5F9u);
            for (int32_t r = 0; r < 2; ++r) {
                for (int32_t c = 0; c < 3; ++c) {
                    const float gx = -0.115f + c * 0.115f;
                    const float gy = 0.03f + r * 0.108f;
                    const uint32_t dotCol = (r == 0 && c == 1) ? 0xFFEF4444u : 0xFF0E7490u;
                    paint(sdRoundBox(u - gx, v - gy, 0.036f, 0.036f, 0.010f), dotCol);
                }
            }
            break;
        }
        case 9: { // Calculator: white body + LCD + 6 buttons
            paint(sdRoundBox(u, v, 0.21f, 0.265f, 0.05f), 0xFFFFFFFFu);
            paint(sdRoundBox(u, v + 0.125f, 0.145f, 0.068f, 0.02f), 0xFF0F172Au);
            paint(sdRoundBox(u - 0.05f, v + 0.125f, 0.062f, 0.018f, 0.008f), 0xFF4ADE80u);
            for (int32_t r = 0; r < 2; ++r) {
                for (int32_t c = 0; c < 3; ++c) {
                    const float bx = -0.095f + c * 0.095f;
                    const float by = 0.045f + r * 0.11f;
                    const uint32_t keyCol = (c == 2 && r == 1) ? 0xFFF97316u : 0xFF64748Bu;
                    paint(sdRoundBox(u - bx, v - by, 0.035f, 0.035f, 0.010f), keyCol);
                }
            }
            break;
        }
        case 10: { // Apps: crisp 2x2 rounded app tiles
            paint(sdRoundBox(u + 0.13f, v + 0.13f, 0.102f, 0.102f, 0.032f), 0xFFFFFFFFu);
            paint(sdRoundBox(u - 0.13f, v + 0.13f, 0.102f, 0.102f, 0.032f), 0xFFFDE047u);
            paint(sdRoundBox(u + 0.13f, v - 0.13f, 0.102f, 0.102f, 0.032f), 0xFFBAE6FDu);
            paint(sdRoundBox(u - 0.13f, v - 0.13f, 0.102f, 0.102f, 0.032f), 0xFFFFFFFFu);
            break;
        }
        case 11: { // Alarms: twin-bell clock
            paint(sdCircle(u, v, -0.175f, -0.175f, 0.084f), 0xFFFDE047u);
            paint(sdCircle(u, v, 0.175f, -0.175f, 0.084f), 0xFFFDE047u);
            paint(sdSegment(u, v, -0.14f, 0.18f, -0.20f, 0.255f) - 0.025f, 0xFFFFFFFFu);
            paint(sdSegment(u, v, 0.14f, 0.18f, 0.20f, 0.255f) - 0.025f, 0xFFFFFFFFu);
            paint(sdCircle(u, v, 0.0f, 0.02f, 0.205f), 0xFFFFFFFFu);
            paint(sdCircle(u, v, 0.0f, 0.02f, 0.158f), 0xFFE0E7FFu);
            paint(sdSegment(u, v, 0.0f, 0.02f, 0.0f, -0.09f) - 0.022f, 0xFF312E81u);
            paint(sdSegment(u, v, 0.0f, 0.02f, 0.09f, 0.05f) - 0.022f, 0xFF312E81u);
            paint(sdCircle(u, v, 0.0f, 0.02f, 0.028f), 0xFFEF4444u);
            break;
        }
        case 12: { // Camera: body + viewfinder + deep glass lens
            paint(sdRoundBox(u, v + 0.16f, 0.10f, 0.06f, 0.025f), 0xFFE2E8F0u);
            paint(sdRoundBox(u, v - 0.02f, 0.275f, 0.18f, 0.05f), 0xFFFFFFFFu);
            paint(sdCircle(u, v, 0.0f, 0.02f, 0.122f), 0xFF334155u);
            paint(sdCircle(u, v, 0.0f, 0.02f, 0.090f), 0xFF0EA5E9u);
            paint(sdCircle(u, v, 0.0f, 0.02f, 0.050f), 0xFF0F172Au);
            paint(sdCircle(u, v, -0.028f, -0.008f, 0.022f), 0xFFFFFFFFu, 0.90f);
            paint(sdCircle(u, v, 0.18f, -0.09f, 0.026f), 0xFFEF4444u);
            break;
        }
        case 13: { // Internet: crisp globe + normalized latitude/longitude meridians
            paint(sdCircle(u, v, 0.0f, 0.0f, 0.235f), 0xFF075985u, 0.55f);
            paint(sdRing(u, v, 0.0f, 0.0f, 0.230f, 0.024f), 0xFFFFFFFFu);
            paint(sdSegment(u, v, -0.225f, 0.0f, 0.225f, 0.0f) - 0.019f, 0xFFFFFFFFu);
            paint(sdSegment(u, v, -0.18f, -0.115f, 0.18f, -0.115f) - 0.016f, 0xFFBAE6FDu);
            paint(sdSegment(u, v, -0.18f, 0.115f, 0.18f, 0.115f) - 0.016f, 0xFFBAE6FDu);
            paint(sdSegment(u, v, 0.0f, -0.225f, 0.0f, 0.225f) - 0.018f, 0xFFFFFFFFu);
            constexpr float a = 0.122f;
            constexpr float b = 0.230f;
            const float rx = u / a;
            const float ry = v / b;
            const float len = std::sqrt(rx * rx + ry * ry);
            const float gx = u / (a * a);
            const float gy = v / (b * b);
            const float grad = (len > 1e-4f) ? (std::sqrt(gx * gx + gy * gy) / len) : 1.0f;
            const float mer = std::fabs(len - 1.0f) / std::max(1.0f, grad) - 0.017f;
            paint(mer, 0xFFFFFFFFu);
            break;
        }
        case 14: { // Settings: exact Euclidean 8-tooth machined gear
            constexpr float kInvSqrt2 = 0.70710678f;
            const float ru = (u + v) * kInvSqrt2;
            const float rv = (-u + v) * kInvSqrt2;
            const float t0 = sdRoundBox(u, v, 0.270f, 0.052f, 0.018f);
            const float t1 = sdRoundBox(u, v, 0.052f, 0.270f, 0.018f);
            const float t2 = sdRoundBox(ru, rv, 0.270f, 0.052f, 0.018f);
            const float t3 = sdRoundBox(ru, rv, 0.052f, 0.270f, 0.018f);
            const float body = sdCircle(u, v, 0.0f, 0.0f, 0.195f);
            paint(std::min({body, t0, t1, t2, t3}), 0xFFFFFFFFu);
            paint(sdCircle(u, v, 0.0f, 0.0f, 0.092f), 0xFF1E293Bu);
            paint(sdRing(u, v, 0.0f, 0.0f, 0.112f, 0.014f), 0xFFCBD5E1u);
            break;
        }
        default: { // SIM services: chamfered chip card
            const float card = sdRoundBox(u, v, 0.20f, 0.245f, 0.045f);
            paint(card, 0xFFFFFFFFu);
            paint(sdRoundBox(u, v - 0.05f, 0.115f, 0.095f, 0.025f), 0xFFFBBF24u);
            paint(sdSegment(u, v, -0.11f, 0.05f, 0.11f, 0.05f) - 0.016f, 0xFF92400Eu);
            paint(sdSegment(u, v, 0.0f, -0.04f, 0.0f, 0.14f) - 0.016f, 0xFF92400Eu);
            break;
        }
    }
}

} // namespace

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
) noexcept {
    if (pixels == nullptr || size < 10.0f) return;
    const int32_t safeIdx = std::clamp(index, 0, 15);
    const IconPalette& pal = kIconPalettes[safeIdx];

    const float half = size * 0.5f;
    const float radius = size * 0.23f;
    const int32_t pad = focused ? 6 : 4;
    const int32_t x0 = std::max(0, static_cast<int32_t>(std::floor(cx - half)) - pad);
    const int32_t y0 = std::max(0, static_cast<int32_t>(std::floor(cy - half)) - pad);
    const int32_t x1 = std::min(bufW - 1, static_cast<int32_t>(std::ceil(cx + half)) + pad);
    const int32_t y1 = std::min(bufH - 1, static_cast<int32_t>(std::ceil(cy + half)) + pad);
    const float pxUnit = 1.0f / std::max(1.0f, size);

    for (int32_t py = y0; py <= y1; ++py) {
        const float dy = (static_cast<float>(py) + 0.5f) - cy;
        for (int32_t px = x0; px <= x1; ++px) {
            const float dx = (static_cast<float>(px) + 0.5f) - cx;

            // Crisp compact drop shadow below tile
            const float sdShadow = sdRoundBox(dx, dy - size * 0.045f, half + 0.3f, half + 0.3f, radius);
            if (sdShadow < 3.0f) {
                const float shAlpha = std::clamp(1.0f - (sdShadow + 0.3f) / 3.3f, 0.0f, 1.0f);
                blendAaPx(pixels, stridePx, bufW, bufH, px, py, 0xFF000000u, shAlpha * shAlpha * (focused ? 0.28f : 0.18f));
            }

            // Focused subtle crisp halo ring
            if (focused) {
                const float sdGlow = sdRoundBox(dx, dy, half + 2.2f, half + 2.2f, radius + 2.2f);
                if (sdGlow < 2.2f && sdGlow > -0.8f) {
                    const float glowA = std::clamp(1.0f - std::fabs(sdGlow - 0.4f) / 2.2f, 0.0f, 1.0f);
                    blendAaPx(pixels, stridePx, bufW, bufH, px, py, focusAccentArgb, glowA * 0.48f);
                }
            }

            const float sd = sdRoundBox(dx, dy, half, half, radius);
            const float tileCov = cov(sd, 0.85f);
            if (tileCov <= 0.002f) continue;

            // Vertical gradient fill
            const float tGrad = std::clamp((dy + half) / size, 0.0f, 1.0f);
            uint32_t col = lerpArgbF(pal.top, pal.bot, tGrad);

            // Subtle upper Nokia glass sheen (keeps high glyph contrast)
            const float u = dx * pxUnit;
            const float v = dy * pxUnit;
            const float glossCurve = -0.04f + 0.12f * (u * u * 4.0f);
            if (v < glossCurve) {
                const float glossAmt = std::clamp((glossCurve - v) * 2.0f, 0.0f, 1.0f) * (0.20f + 0.10f * (0.5f - v));
                col = lerpArgbF(col, 0xFFFFFFFFu, glossAmt);
            }

            // Crisp inner rim bevel
            if (sd > -1.5f) {
                const float rimFactor = std::clamp((sd + 1.5f) / 1.3f, 0.0f, 1.0f);
                col = lerpArgbF(col, (dy < 0.0f) ? pal.rim : 0xFF000000u, rimFactor * ((dy < 0.0f) ? 0.48f : 0.22f));
            }

            // Composite crisp anti-aliased glyph + subtle depth shadow
            uint32_t shCol = 0;
            float shA = 0.0f;
            sampleIconGlyph(safeIdx, u, v - 0.025f, pxUnit, shCol, shA);
            if (shA > 0.002f) {
                col = lerpArgbF(col, 0xFF000000u, shA * 0.24f);
            }

            uint32_t gCol = 0;
            float gA = 0.0f;
            sampleIconGlyph(safeIdx, u, v, pxUnit, gCol, gA);
            if (gA > 0.002f) {
                col = lerpArgbF(col, gCol, gA);
            }

            blendAaPx(pixels, stridePx, bufW, bufH, px, py, col, tileCov);
        }
    }
}

} // namespace nokia
