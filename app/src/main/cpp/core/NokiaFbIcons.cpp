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

constexpr IconPalette kIconPalettes[20] = {
    {0xFFFFCA28u, 0xFFE65100u, 0xFFFFE57Fu}, // 0 Messaging (warm gold-orange)
    {0xFF38BDF8u, 0xFF0369A1u, 0xFFBAE6FDu}, // 1 Mail (sky blue)
    {0xFF60A5FAu, 0xFF1D4ED8u, 0xFFBFDBFEu}, // 2 Contacts (royal blue)
    {0xFF4ADE80u, 0xFF15803Du, 0xFFBBF7D0u}, // 3 Call log (fresh green)
    {0xFFF472B6u, 0xFFEC4899u, 0xFFFCE7F3u}, // 4 Gallery (bright rose-pink)
    {0xFF2DD4BFu, 0xFF0F766Eu, 0xFF99F6E4u}, // 5 Files (teal)
    {0xFFBAE6FDu, 0xFF38BDF8u, 0xFFE0F2FEu}, // 6 Media (fresh light sky-blue)
    {0xFFA78BFAu, 0xFF6D28D9u, 0xFFDDD6FEu}, // 7 Organiser (violet purple)
    {0xFF22D3EEu, 0xFF0E7490u, 0xFFA5F3FCu}, // 8 Calendar (ocean cyan)
    {0xFFFB923Cu, 0xFFC2410Cu, 0xFFFED7AAu}, // 9 Calculator (tangerine)
    {0xFF818CF8u, 0xFF3730A3u, 0xFFC7D2FEu}, // 10 Apps (indigo)
    {0xFF6366F1u, 0xFF312E81u, 0xFFC7D2FEu}, // 11 Alarms (deep indigo)
    {0xFF64748Bu, 0xFF1E293Bu, 0xFFCBD5E1u}, // 12 Camera (titanium slate)
    {0xFF0EA5E9u, 0xFF075985u, 0xFF7DD3FCu}, // 13 Internet (ocean globe blue)
    {0xFF94A3B8u, 0xFF334155u, 0xFFE2E8F0u}, // 14 Settings (brushed steel)
    {0xFFC084FCu, 0xFF9333EAu, 0xFFF3E8FFu}, // 15 Music (bright violet)
    {0xFFFBBF24u, 0xFFEA580Cu, 0xFFFEF3C7u}, // 16 Radio (sunny amber-orange)
    {0xFFFB7185u, 0xFFE11D48u, 0xFFFFE4E6u}, // 17 Recorder (bright coral-rose)
    {0xFFFACC15u, 0xFFCA8A04u, 0xFFFEF08Au}, // 18 Notes (sticky note amber-gold)
    {0xFF34D399u, 0xFF047857u, 0xFFA7F3D0u}  // 19 SIM services (emerald)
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
        case 0: { // Messaging: classic Nokia S40 golden-accent speech envelope
            const float body = sdRoundBox(u, v + 0.02f, 0.275f, 0.185f, 0.048f);
            paint(body, 0xFFFFFFFFu);
            const float tail = sdSegment(u, v, -0.12f, 0.15f, -0.22f, 0.26f) - 0.032f;
            paint(tail, 0xFFFFFFFFu);
            const float lowerCrease = std::min(
                sdSegment(u, v, -0.22f, 0.14f, -0.05f, 0.01f) - 0.014f,
                sdSegment(u, v, 0.22f, 0.14f, 0.05f, 0.01f) - 0.014f
            );
            paint(lowerCrease, 0xFFFDE68Au);
            const float flapL = sdSegment(u, v, -0.22f, -0.10f, 0.0f, 0.065f) - 0.024f;
            const float flapR = sdSegment(u, v, 0.22f, -0.10f, 0.0f, 0.065f) - 0.024f;
            paint(std::min(flapL, flapR), 0xFFD97706u);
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
        case 4: { // Gallery: crisp photo frame with bright sky, golden sun & emerald hills
            paint(sdRoundBox(u, v, 0.275f, 0.225f, 0.05f), 0xFFFFFFFFu);
            const float innerRect = sdRoundBox(u, v, 0.21f, 0.16f, 0.02f);
            paint(innerRect, 0xFF7DD3FCu);
            paint(std::max(innerRect, sdCircle(u, v, 0.105f, -0.065f, 0.056f)), 0xFFFDE047u);
            const float m1 = std::max(innerRect, std::max(v - 0.16f, (std::fabs(u + 0.07f) * 1.15f - (v + 0.02f)) / 1.52f));
            const float m2 = std::max(innerRect, std::max(v - 0.16f, (std::fabs(u - 0.08f) * 1.25f - (v - 0.02f)) / 1.60f));
            paint(std::min(m1, m2), 0xFF4ADE80u);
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
        case 6: { // Media: #333333 charcoal filmstrip reel on light-blue tile + coral-red Play badge with white triangle
            const float fcx = -0.032f;
            const float fcy = -0.032f;
            const float stripHalfW = 0.285f;
            const float stripHalfH = 0.205f;
            const float stripOuter = sdRoundBox(u - fcx, v - fcy, stripHalfW, stripHalfH, 0.034f);
            // Soft shadow behind filmstrip for crisp lift on light-blue tile
            paint(sdRoundBox(u - fcx, v - (fcy + 0.022f), stripHalfW, stripHalfH, 0.034f), 0xFF0C4A6Eu, 0.30f);
            // Dark charcoal (#222222) outer rim
            paint(stripOuter, 0xFF222222u);
            // Graphite charcoal (#333333) filmstrip body gradient
            const float stripInner = sdRoundBox(u - fcx, v - fcy, stripHalfW - 0.018f, stripHalfH - 0.018f, 0.022f);
            const float bodyT = std::clamp((v - (fcy - stripHalfH)) / (stripHalfH * 2.0f), 0.0f, 1.0f);
            uint32_t filmCol = lerpArgbF(0xFF424242u, 0xFF282828u, bodyT);
            // Subtle glossy #333333-#4A4A4A frame window in the middle of the filmstrip
            if (std::fabs(v - fcy) < 0.104f) {
                const float frameGrad = std::clamp((u - (fcx - stripHalfW)) / (stripHalfW * 2.0f), 0.0f, 1.0f);
                filmCol = lerpArgbF(0xFF2E2E2Eu, 0xFF484848u, std::sin(frameGrad * 3.14159265f));
                // Subtle diagonal studio sheen across dark film frames
                const float diag = std::fabs((u - fcx) * 0.78f + (v - fcy) * 0.62f + 0.04f);
                if (diag < 0.070f) {
                    filmCol = lerpArgbF(filmCol, 0xFFFFFFFFu, (1.0f - diag / 0.070f) * 0.24f);
                }
            }
            paint(stripInner, filmCol);
            // Crisp vertical frame dividers + dark sprocket track rails
            const float divClip = std::max(stripInner, std::fabs(v - fcy) - 0.104f);
            for (int32_t d = -1; d <= 1; ++d) {
                const float dx = fcx + static_cast<float>(d) * 0.128f;
                paint(std::max(divClip, std::fabs(u - dx) - 0.010f), 0xFFD4D4D8u, 0.76f);
            }
            paint(std::max(stripInner, std::fabs((v - fcy) + 0.106f) - 0.008f), 0xFF1A1A1Au, 0.68f);
            paint(std::max(stripInner, std::fabs((v - fcy) - 0.106f) - 0.008f), 0xFF1A1A1Au, 0.68f);
            // 5 bright white sprocket holes along top and bottom edges
            for (int32_t i = -2; i <= 2; ++i) {
                const float hx = fcx + static_cast<float>(i) * 0.110f;
                paint(sdRoundBox(u - hx, v - (fcy - 0.148f), 0.032f, 0.025f, 0.008f), 0xFFFFFFFFu);
                paint(sdRoundBox(u - hx, v - (fcy + 0.148f), 0.032f, 0.025f, 0.008f), 0xFFFFFFFFu);
            }

            // Overlapping lower-right soft coral-red Play circle badge with crisp white rim
            const float bcx = 0.155f;
            const float bcy = 0.125f;
            const float bR = 0.165f;
            paint(sdCircle(u, v, bcx, bcy + 0.020f, bR + 0.016f), 0xFF0C4A6Eu, 0.34f);
            paint(sdCircle(u, v, bcx, bcy, bR), 0xFFFFFFFFu);
            const float badgeT = std::clamp((v - (bcy - bR)) / (bR * 2.0f), 0.0f, 1.0f);
            paint(sdCircle(u, v, bcx, bcy, bR - 0.024f), lerpArgbF(0xFFFB7185u, 0xFFEF4444u, badgeT));
            // Crisp pure-white Play triangle (exact Euclidean SDF)
            const float tx = u - bcx;
            const float ty = v - bcy;
            const float tLeft = -0.044f - tx;
            const float tTop = ((tx + 0.044f) * (0.072f / 0.124f) + ty - 0.072f) * 0.865f;
            const float tBot = ((tx + 0.044f) * (0.072f / 0.124f) - ty - 0.072f) * 0.865f;
            const float playTri = std::max({tLeft, tTop, tBot});
            paint(playTri, 0xFFFFFFFFu);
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
        case 10: { // Apps: authentic Nokia 2700c crisp 2x2 glossy blue + pearl-silver tiles
            paint(sdRoundBox(u + 0.132f, v + 0.132f, 0.106f, 0.106f, 0.032f), 0xFF38BDF8u);
            paint(sdRoundBox(u - 0.132f, v + 0.132f, 0.106f, 0.106f, 0.032f), 0xFFF1F5F9u);
            paint(sdRoundBox(u + 0.132f, v - 0.132f, 0.106f, 0.106f, 0.032f), 0xFFE2E8F0u);
            paint(sdRoundBox(u - 0.132f, v - 0.132f, 0.106f, 0.106f, 0.032f), 0xFFFFFFFFu);
            paint(sdRoundBox(u + 0.132f, v + 0.17f, 0.080f, 0.024f, 0.012f), 0xFFFFFFFFu, 0.55f);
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
        case 13: { // Internet: Nokia 2700c ocean-blue globe with crisp green continents & meridians
            const float sphere = sdCircle(u, v, 0.0f, 0.0f, 0.240f);
            paint(sphere, 0xFF0284C7u, 0.90f);
            // Stylized emerald continent patches clipped inside globe sphere
            const float contA = std::max(sphere, sdRoundBox(u + 0.07f, v + 0.06f, 0.095f, 0.072f, 0.055f));
            const float contB = std::max(sphere, sdRoundBox(u - 0.10f, v - 0.07f, 0.088f, 0.082f, 0.052f));
            const float contC = std::max(sphere, sdCircle(u, v, -0.14f, 0.09f, 0.055f));
            paint(std::min({contA, contB, contC}), 0xFF4ADE80u, 0.92f);
            // Crisp specular dome highlight upper-left
            paint(std::max(sphere, sdCircle(u, v, -0.075f, -0.085f, 0.115f)), 0xFFFFFFFFu, 0.22f);
            paint(sdRing(u, v, 0.0f, 0.0f, 0.236f, 0.022f), 0xFFFFFFFFu);
            paint(sdSegment(u, v, -0.228f, 0.0f, 0.228f, 0.0f) - 0.015f, 0xFFFFFFFFu, 0.85f);
            paint(sdSegment(u, v, 0.0f, -0.228f, 0.0f, 0.228f) - 0.015f, 0xFFFFFFFFu, 0.85f);
            constexpr float a = 0.122f;
            constexpr float b = 0.234f;
            const float rx = u / a;
            const float ry = v / b;
            const float len = std::sqrt(rx * rx + ry * ry);
            const float gx = u / (a * a);
            const float gy = v / (b * b);
            const float grad = (len > 1e-4f) ? (std::sqrt(gx * gx + gy * gy) / len) : 1.0f;
            const float mer = std::fabs(len - 1.0f) / std::max(1.0f, grad) - 0.015f;
            paint(mer, 0xFFE0F2FEu, 0.88f);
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
        case 15: { // Music: crisp white double beamed eighth-note
            const float beam = sdSegment(u, v, -0.055f, -0.175f, 0.175f, -0.220f) - 0.036f;
            const float s1 = sdSegment(u, v, -0.060f, -0.170f, -0.060f, 0.135f) - 0.025f;
            const float s2 = sdSegment(u, v, 0.170f, -0.215f, 0.170f, 0.090f) - 0.025f;
            const float h1 = sdCircle(u, v, -0.125f, 0.145f, 0.074f);
            const float h2 = sdCircle(u, v, 0.105f, 0.100f, 0.074f);
            paint(std::min({beam, s1, s2, h1, h2}), 0xFFFFFFFFu);
            paint(sdCircle(u, v, -0.145f, 0.128f, 0.024f), 0xFFF3E8FFu, 0.72f);
            paint(sdCircle(u, v, 0.085f, 0.083f, 0.024f), 0xFFF3E8FFu, 0.72f);
            break;
        }
        case 16: { // Radio: classic pocket FM radio with antenna, dial window & speaker dots
            paint(sdSegment(u, v, -0.16f, -0.09f, 0.16f, -0.26f) - 0.018f, 0xFFFFFFFFu);
            paint(sdCircle(u, v, 0.16f, -0.26f, 0.026f), 0xFFFEF3C7u);
            paint(sdRoundBox(u, v + 0.04f, 0.27f, 0.175f, 0.048f), 0xFFFFFFFFu);
            paint(sdRoundBox(u + 0.10f, v - 0.02f, 0.115f, 0.056f, 0.018f), 0xFFEA580Cu, 0.85f);
            paint(sdRoundBox(u + 0.10f, v - 0.02f, 0.022f, 0.048f, 0.008f), 0xFFFEF3C7u);
            paint(sdCircle(u, v, 0.12f, 0.04f, 0.082f), 0xFFEA580Cu, 0.82f);
            paint(sdCircle(u, v, 0.12f, 0.04f, 0.036f), 0xFFFEF3C7u);
            break;
        }
        case 17: { // Recorder: crisp upright white studio condenser microphone
            // Capsule centered in upper half (v = -0.08), spanning v = -0.245 .. +0.085
            paint(sdRoundBox(u, v + 0.080f, 0.095f, 0.165f, 0.095f), 0xFFFFFFFFu);
            // Three horizontal grille slits inside the upper capsule dome
            for (int32_t g = -1; g <= 1; ++g) {
                const float gy = -0.100f + static_cast<float>(g) * 0.048f;
                paint(sdRoundBox(u, v - gy, 0.056f, 0.011f, 0.006f), 0xFFE11D48u, 0.78f);
            }
            // U-shaped cradle hugging lower half of capsule with rounded end caps
            const float cradleArc = std::max(sdRing(u, v, 0.0f, -0.015f, 0.155f, 0.023f), -v - 0.015f);
            const float capL = sdCircle(u, v, -0.155f, -0.015f, 0.023f);
            const float capR = sdCircle(u, v, 0.155f, -0.015f, 0.023f);
            const float cradle = std::min({cradleArc, capL, capR});
            // Vertical stem + pill-shaped bottom stand base (v = +0.255)
            const float stem = sdSegment(u, v, 0.0f, 0.140f, 0.0f, 0.255f) - 0.023f;
            const float base = sdRoundBox(u, v - 0.255f, 0.115f, 0.023f, 0.023f);
            paint(std::min({cradle, stem, base}), 0xFFFFFFFFu);
            break;
        }
        case 18: { // Notes: crisp white folded notepad sheet with amber header + ruled lines + pencil
            const float page = sdRoundBox(u + 0.03f, v, 0.185f, 0.235f, 0.038f);
            paint(page, 0xFFFFFFFFu);
            // Warm notepad binding header
            paint(std::max(page, v + 0.125f), 0xFFB45309u, 0.86f);
            // Ruled ink lines inside page
            paint(sdRoundBox(u + 0.055f, v + 0.035f, 0.115f, 0.015f, 0.007f), 0xFFD97706u, 0.78f);
            paint(sdRoundBox(u + 0.055f, v - 0.045f, 0.115f, 0.015f, 0.007f), 0xFFD97706u, 0.78f);
            paint(sdRoundBox(u + 0.080f, v - 0.125f, 0.090f, 0.015f, 0.007f), 0xFFD97706u, 0.78f);
            // Slanted pencil overlay on lower-right corner
            paint(sdSegment(u, v, 0.045f, 0.165f, 0.235f, -0.045f) - 0.042f, 0xFF92400Eu);
            paint(sdSegment(u, v, 0.065f, 0.145f, 0.215f, -0.025f) - 0.026f, 0xFFFEF08Au);
            paint(sdCircle(u, v, 0.028f, 0.182f, 0.024f), 0xFF334155u);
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
    const int32_t safeIdx = std::clamp(index, 0, 19);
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
            const float sdShadow = sdRoundBox(dx, dy - size * 0.055f, half + 0.4f, half + 0.4f, radius);
            if (sdShadow < 3.6f) {
                const float shAlpha = std::clamp(1.0f - (sdShadow + 0.4f) / 4.0f, 0.0f, 1.0f);
                blendAaPx(pixels, stridePx, bufW, bufH, px, py, 0xFF000000u, shAlpha * shAlpha * (focused ? 0.34f : 0.22f));
            }

            // Focused subtle crisp halo ring
            if (focused) {
                const float sdGlow = sdRoundBox(dx, dy, half + 2.4f, half + 2.4f, radius + 2.4f);
                if (sdGlow < 2.6f && sdGlow > -0.8f) {
                    const float glowA = std::clamp(1.0f - std::fabs(sdGlow - 0.4f) / 2.6f, 0.0f, 1.0f);
                    blendAaPx(pixels, stridePx, bufW, bufH, px, py, focusAccentArgb, glowA * 0.56f);
                }
            }

            const float sd = sdRoundBox(dx, dy, half, half, radius);
            const float tileCov = cov(sd, 0.85f);
            if (tileCov <= 0.002f) continue;

            // Vertical gradient fill
            const float tGrad = std::clamp((dy + half) / size, 0.0f, 1.0f);
            uint32_t col = lerpArgbF(pal.top, pal.bot, tGrad);

            // Signature Nokia S40 curved upper-half glass reflection
            const float u = dx * pxUnit;
            const float v = dy * pxUnit;
            const float glossCurve = -0.02f + 0.14f * (u * u * 4.0f);
            if (v < glossCurve) {
                const float glossAmt = std::clamp((glossCurve - v) * 2.15f, 0.0f, 1.0f) * (0.26f + 0.14f * (0.5f - v));
                col = lerpArgbF(col, 0xFFFFFFFFu, glossAmt);
            }

            // Crisp inner rim bevel (bright top catch-light, subtle dark bottom seat)
            if (sd > -1.7f) {
                const float rimFactor = std::clamp((sd + 1.7f) / 1.4f, 0.0f, 1.0f);
                col = lerpArgbF(col, (dy < 0.0f) ? 0xFFFFFFFFu : 0xFF000000u, rimFactor * ((dy < 0.0f) ? 0.56f : 0.28f));
            }

            // Composite crisp anti-aliased glyph + subtle depth shadow
            uint32_t shCol = 0;
            float shA = 0.0f;
            sampleIconGlyph(safeIdx, u, v - 0.028f, pxUnit, shCol, shA);
            if (shA > 0.002f) {
                col = lerpArgbF(col, 0xFF000000u, shA * 0.28f);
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

namespace {

inline void paintLayer(
    uint32_t& outColor,
    float& outAlpha,
    float dist,
    float aa,
    uint32_t col,
    float op = 1.0f
) noexcept {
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
}

inline float sdEllipseApprox(float px, float py, float cx, float cy, float rx, float ry) noexcept {
    const float nx = (px - cx) / rx;
    const float ny = (py - cy) / ry;
    const float len = std::sqrt(nx * nx + ny * ny);
    if (len < 1e-5f) return -std::min(rx, ry);
    const float gx = nx / rx;
    const float gy = ny / ry;
    const float grad = std::sqrt(gx * gx + gy * gy) / len;
    return (len - 1.0f) / std::max(1e-4f, grad);
}

// Authentic classic Sun Java / Nokia S40 coffee cup:
// Blue porcelain cup with handle, layered blue saucer swooshes, and two wavy red steam wisps.
void sampleJavaCupIcon(float u, float v, float aa, uint32_t& outColor, float& outAlpha) noexcept {
    // 1. Subtle rounded porcelain card tile so blue cup + red steam pop on BOTH light & dark/blue rows
    const float card = sdRoundBox(u, v, 0.44f, 0.44f, 0.14f);
    const uint32_t bgCol = lerpArgbF(0xFFFFFFFFu, 0xFFE6F0FAu, std::clamp(v + 0.5f, 0.0f, 1.0f));
    paintLayer(outColor, outAlpha, card, aa, bgCol);
    const float border = std::fabs(card + 0.015f) - 0.016f;
    paintLayer(outColor, outAlpha, border, aa, 0xFFB8CCE4u, 0.90f);

    // 2. Classic twin wavy red steam wisps rising above the cup
    const float w1x = u + 0.04f + 0.045f * std::sin((v + 0.10f) * 18.0f);
    const float s1 = sdSegment(w1x, v, -0.02f, -0.34f, -0.02f, -0.05f) - 0.022f;
    const float w2x = u - 0.09f + 0.040f * std::sin((v + 0.02f) * 19.0f);
    const float s2 = sdSegment(w2x, v, 0.02f, -0.28f, 0.02f, -0.06f) - 0.019f;
    paintLayer(outColor, outAlpha, std::min(s1, s2), aa, 0xFFE53935u);
    // Warm orange-red specular streak inside main wisp
    paintLayer(outColor, outAlpha, s1 + 0.008f, aa, 0xFFFF6D3Au, 0.70f);

    // 3. Blue saucer swoosh ellipses beneath cup
    const float saucerBack = sdEllipseApprox(u, v, -0.01f, 0.255f, 0.26f, 0.055f);
    const float saucerCut = sdEllipseApprox(u, v, -0.01f, 0.228f, 0.24f, 0.046f);
    const float saucer1 = std::max(saucerBack, -saucerCut);
    paintLayer(outColor, outAlpha, saucer1, aa, 0xFF1565C0u);

    const float saucerFront = sdEllipseApprox(u, v, 0.0f, 0.305f, 0.305f, 0.058f);
    const float saucerFrontCut = sdEllipseApprox(u, v, 0.0f, 0.278f, 0.28f, 0.045f);
    paintLayer(outColor, outAlpha, std::max(saucerFront, -saucerFrontCut), aa, 0xFF0D47A1u);

    // 4. Right-side curved cup handle
    const float handleRing = sdRing(u, v, 0.145f, 0.085f, 0.092f, 0.026f);
    const float handleMask = std::max(handleRing, -(u - 0.10f));
    paintLayer(outColor, outAlpha, handleMask, aa, 0xFF1565C0u);

    // 5. Blue porcelain cup body (slightly tapered bowl silhouette)
    const float taper = std::clamp((v - 0.0f) * 0.28f, 0.0f, 0.075f);
    const float cupBody = sdRoundBox(u + 0.02f, v - 0.095f, 0.185f - taper, 0.140f, 0.055f);
    // Clip flat top rim
    const float cupShaped = std::max(cupBody, -(v + 0.032f));
    const uint32_t cupCol = lerpArgbF(0xFF2B7DE9u, 0xFF0F4C9Cu, std::clamp((u + 0.20f) * 2.2f + (v - 0.0f) * 1.4f, 0.0f, 1.0f));
    paintLayer(outColor, outAlpha, cupShaped, aa, cupCol);

    // 6. Specular highlight stripe on left curve of cup
    const float spec = sdSegment(u, v, -0.105f, 0.015f, -0.095f, 0.175f) - 0.018f;
    paintLayer(outColor, outAlpha, std::max(cupShaped, spec), aa, 0xFFFFFFFFu, 0.45f);

    // 7. Cup top rim ellipse + warm coffee surface
    const float rim = sdEllipseApprox(u, v, -0.02f, -0.028f, 0.180f, 0.038f);
    paintLayer(outColor, outAlpha, rim, aa, 0xFF4F9CF9u);
    const float coffee = sdEllipseApprox(u, v, -0.02f, -0.026f, 0.142f, 0.024f);
    paintLayer(outColor, outAlpha, coffee, aa, 0xFF5D3A1Au);
}

void sampleFolderIcon(NokiaRowIcon kind, float u, float v, float aa, uint32_t& outColor, float& outAlpha) noexcept {
    // Classic Nokia Series 40 warm golden-amber layered folder
    const uint32_t tabCol = (kind == NokiaRowIcon::FOLDER_APPS) ? 0xFF3F51B5u : 0xFFD97706u;
    const uint32_t backCol = (kind == NokiaRowIcon::FOLDER_APPS) ? 0xFF303F9Fu : 0xFFF59E0Bu;
    const uint32_t frontTop = (kind == NokiaRowIcon::FOLDER_APPS) ? 0xFF5C6BC0u : 0xFFFDE047u;
    const uint32_t frontBot = (kind == NokiaRowIcon::FOLDER_APPS) ? 0xFF283593u : 0xFFF59E0Bu;

    const float tab = sdRoundBox(u + 0.18f, v + 0.22f, 0.18f, 0.085f, 0.038f);
    const float back = sdRoundBox(u, v + 0.02f, 0.40f, 0.27f, 0.06f);
    paintLayer(outColor, outAlpha, tab, aa, tabCol);
    paintLayer(outColor, outAlpha, back, aa, backCol);

    // Inner white sheet peeking out of folder for richness
    const float sheet = sdRoundBox(u, v - 0.05f, 0.32f, 0.16f, 0.03f);
    paintLayer(outColor, outAlpha, sheet, aa, 0xFFFFFFFFu, 0.92f);

    // Glossy front flap
    const float front = sdRoundBox(u, v - 0.10f, 0.41f, 0.23f, 0.06f);
    const uint32_t fCol = lerpArgbF(frontTop, frontBot, std::clamp((v + 0.12f) * 2.1f, 0.0f, 1.0f));
    paintLayer(outColor, outAlpha, front, aa, fCol);

    // Top sheen on front flap
    const float sheen = sdRoundBox(u, v + 0.085f, 0.36f, 0.026f, 0.014f);
    paintLayer(outColor, outAlpha, std::max(front, sheen), aa, 0xFFFFFFFFu, 0.36f);

    // Crisp themed emblem inside folder flap
    switch (kind) {
        case NokiaRowIcon::FOLDER_IMAGES: {
            const float fr = sdRoundBox(u, v - 0.11f, 0.16f, 0.12f, 0.025f);
            paintLayer(outColor, outAlpha, fr, aa, 0xFFFFFFFFu);
            const float inner = sdRoundBox(u, v - 0.11f, 0.125f, 0.088f, 0.015f);
            paintLayer(outColor, outAlpha, inner, aa, 0xFF0284C7u);
            paintLayer(outColor, outAlpha, std::max(inner, sdCircle(u, v, 0.055f, 0.075f, 0.03f)), aa, 0xFFFDE047u);
            const float m = std::max(inner, std::max(v - 0.20f, (std::fabs(u + 0.02f) * 1.1f - (v - 0.09f)) / 1.48f));
            paintLayer(outColor, outAlpha, m, aa, 0xFF22C55Eu);
            break;
        }
        case NokiaRowIcon::FOLDER_VIDEOS: {
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.11f, 0.135f), aa, 0xFFDC2626u);
            const float p1 = sdSegment(u, v, -0.04f, 0.045f, -0.04f, 0.175f) - 0.020f;
            const float p2 = sdSegment(u, v, -0.04f, 0.045f, 0.075f, 0.11f) - 0.020f;
            const float p3 = sdSegment(u, v, -0.04f, 0.175f, 0.075f, 0.11f) - 0.020f;
            paintLayer(outColor, outAlpha, std::min({p1, p2, p3}), aa, 0xFFFFFFFFu);
            break;
        }
        case NokiaRowIcon::FOLDER_MUSIC: {
            const float stemL = sdSegment(u, v, -0.055f, 0.02f, -0.055f, 0.18f) - 0.018f;
            const float stemR = sdSegment(u, v, 0.095f, -0.01f, 0.095f, 0.15f) - 0.018f;
            const float beam = sdSegment(u, v, -0.055f, 0.02f, 0.095f, -0.01f) - 0.026f;
            const float hL = sdCircle(u, v, -0.09f, 0.19f, 0.048f);
            const float hR = sdCircle(u, v, 0.06f, 0.16f, 0.048f);
            paintLayer(outColor, outAlpha, std::min({stemL, stemR, beam, hL, hR}), aa, 0xFFBE185Du);
            break;
        }
        case NokiaRowIcon::FOLDER_RECORDINGS: {
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.08f, 0.052f, 0.082f, 0.052f), aa, 0xFF0F766Eu);
            const float arc = std::max(sdRing(u, v, 0.0f, 0.11f, 0.095f, 0.017f), -(v - 0.10f));
            const float stand = sdSegment(u, v, 0.0f, 0.205f, 0.0f, 0.26f) - 0.016f;
            const float base = sdSegment(u, v, -0.065f, 0.26f, 0.065f, 0.26f) - 0.016f;
            paintLayer(outColor, outAlpha, std::min({arc, stand, base}), aa, 0xFF0F766Eu);
            break;
        }
        case NokiaRowIcon::FOLDER_APPS: {
            // Crisp mini white/red Java-style steam + tile badge on indigo apps folder
            const float b1 = sdRoundBox(u + 0.085f, v - 0.05f, 0.065f, 0.065f, 0.018f);
            const float b2 = sdRoundBox(u - 0.085f, v - 0.05f, 0.065f, 0.065f, 0.018f);
            const float b3 = sdRoundBox(u + 0.085f, v - 0.20f, 0.065f, 0.065f, 0.018f);
            const float b4 = sdRoundBox(u - 0.085f, v - 0.20f, 0.065f, 0.065f, 0.018f);
            paintLayer(outColor, outAlpha, b1, aa, 0xFFFFFFFFu);
            paintLayer(outColor, outAlpha, b2, aa, 0xFFFDE047u);
            paintLayer(outColor, outAlpha, b3, aa, 0xFF38BDF8u);
            paintLayer(outColor, outAlpha, b4, aa, 0xFFFFFFFFu);
            break;
        }
        case NokiaRowIcon::FOLDER_OTHERS: {
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.11f, 0.14f, 0.022f, 0.01f), aa, 0xFF78350Fu, 0.65f);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.18f, 0.10f, 0.022f, 0.01f), aa, 0xFF78350Fu, 0.55f);
            break;
        }
        default:
            break;
    }
}

void sampleRowIconPixel(NokiaRowIcon kind, float u, float v, float pxUnit, uint32_t& outColor, float& outAlpha) noexcept {
    const float aa = std::max(0.005f, pxUnit * 0.90f);
    outColor = 0xFFFFFFFFu;
    outAlpha = 0.0f;

    switch (kind) {
        case NokiaRowIcon::DRIVE_PHONE: {
            // Classic sleek Nokia phone / internal memory icon
            const float body = sdRoundBox(u, v, 0.26f, 0.42f, 0.085f);
            const uint32_t bodyCol = lerpArgbF(0xFF475569u, 0xFF0F172Au, std::clamp((v + 0.45f) * 1.2f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, body, aa, bodyCol);
            // Rim highlight
            paintLayer(outColor, outAlpha, std::fabs(body + 0.014f) - 0.012f, aa, 0xFFCBD5E1u, 0.65f);
            // Glowing Nokia screen
            const float scr = sdRoundBox(u, v + 0.11f, 0.185f, 0.185f, 0.028f);
            const uint32_t scrCol = lerpArgbF(0xFF38BDF8u, 0xFF0284C7u, std::clamp((v + 0.28f) * 2.5f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, scr, aa, scrCol);
            // Subtle storage bar inside phone screen
            paintLayer(outColor, outAlpha, sdRoundBox(u, v + 0.02f, 0.12f, 0.022f, 0.010f), aa, 0xFFFFFFFFu, 0.85f);
            // Classic earpiece + D-pad + 3x3 mini keypad dots
            paintLayer(outColor, outAlpha, sdRoundBox(u, v + 0.34f, 0.07f, 0.012f, 0.006f), aa, 0xFF94A3B8u);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.15f, 0.075f, 0.042f, 0.018f), aa, 0xFFE2E8F0u);
            for (int32_t r = 0; r < 2; ++r) {
                for (int32_t c = -1; c <= 1; ++c) {
                    const float kx = c * 0.105f;
                    const float ky = 0.255f + r * 0.080f;
                    paintLayer(outColor, outAlpha, sdRoundBox(u - kx, v - ky, 0.036f, 0.022f, 0.008f), aa, 0xFF94A3B8u);
                }
            }
            break;
        }
        case NokiaRowIcon::DRIVE_SD: {
            // Authentic microSD card silhouette with notched side & gold contacts
            const float mainCard = sdRoundBox(u, v, 0.30f, 0.40f, 0.055f);
            // Cut top-right chamfer corner
            const float chamfer = (u - v) - 0.46f;
            const float notch = sdRoundBox(u - 0.30f, v + 0.10f, 0.065f, 0.075f, 0.012f);
            const float sdBody = std::max({mainCard, chamfer, -notch});
            const uint32_t col = lerpArgbF(0xFF334155u, 0xFF0F172Au, std::clamp(v + 0.5f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, sdBody, aa, col);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.11f, 0.22f, 0.13f, 0.025f), aa, 0xFF0EA5E9u);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.11f, 0.16f, 0.022f, 0.01f), aa, 0xFFFFFFFFu, 0.85f);
            // Gold pins along top edge
            for (int32_t i = 0; i < 4; ++i) {
                const float px = -0.17f + i * 0.095f;
                paintLayer(outColor, outAlpha, sdRoundBox(u - px, v + 0.27f, 0.028f, 0.065f, 0.008f), aa, 0xFFFBBF24u);
            }
            break;
        }
        case NokiaRowIcon::FOLDER:
        case NokiaRowIcon::FOLDER_IMAGES:
        case NokiaRowIcon::FOLDER_VIDEOS:
        case NokiaRowIcon::FOLDER_MUSIC:
        case NokiaRowIcon::FOLDER_RECORDINGS:
        case NokiaRowIcon::FOLDER_APPS:
        case NokiaRowIcon::FOLDER_OTHERS:
            sampleFolderIcon(kind, u, v, aa, outColor, outAlpha);
            break;
        case NokiaRowIcon::FILE_JAVA_CUP:
        case NokiaRowIcon::APP_JAVA:
            sampleJavaCupIcon(u, v, aa, outColor, outAlpha);
            break;
        case NokiaRowIcon::APP_GAME: {
            // Classic glossy Nokia S40 indigo-violet game controller tile
            const float tile = sdRoundBox(u, v, 0.43f, 0.43f, 0.14f);
            const uint32_t bg = lerpArgbF(0xFF7C3AEDu, 0xFF3730A3u, std::clamp(v + 0.5f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, tile, aa, bg);
            // Upper sheen
            if (v < -0.02f) {
                paintLayer(outColor, outAlpha, tile, aa, 0xFFFFFFFFu, 0.16f * (0.5f - v));
            }
            // Gamepad body
            const float padBar = sdRoundBox(u, v - 0.02f, 0.25f, 0.145f, 0.08f);
            const float gripL = sdCircle(u, v, -0.20f, 0.11f, 0.105f);
            const float gripR = sdCircle(u, v, 0.20f, 0.11f, 0.105f);
            paintLayer(outColor, outAlpha, std::min({padBar, gripL, gripR}), aa, 0xFFFFFFFFu);
            // D-pad on left
            const float dh = sdRoundBox(u + 0.14f, v - 0.01f, 0.070f, 0.024f, 0.008f);
            const float dv = sdRoundBox(u + 0.14f, v - 0.01f, 0.024f, 0.070f, 0.008f);
            paintLayer(outColor, outAlpha, std::min(dh, dv), aa, 0xFF312E81u);
            // Action buttons on right
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.11f, -0.02f, 0.030f), aa, 0xFF10B981u);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.19f, 0.03f, 0.030f), aa, 0xFFEF4444u);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.19f, -0.07f, 0.026f), aa, 0xFFFBBF24u);
            break;
        }
        case NokiaRowIcon::FILE_IMAGE: {
            const float card = sdRoundBox(u, v, 0.42f, 0.36f, 0.09f);
            paintLayer(outColor, outAlpha, card, aa, 0xFFFFFFFFu);
            paintLayer(outColor, outAlpha, std::fabs(card + 0.015f) - 0.014f, aa, 0xFFCBD5E1u);
            const float inner = sdRoundBox(u, v, 0.34f, 0.28f, 0.04f);
            const uint32_t sky = lerpArgbF(0xFF38BDF8u, 0xFFBAE6FDu, std::clamp((v + 0.3f) * 1.8f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, inner, aa, sky);
            paintLayer(outColor, outAlpha, std::max(inner, sdCircle(u, v, 0.16f, -0.10f, 0.085f)), aa, 0xFFFDE047u);
            const float m1 = std::max(inner, std::max(v - 0.28f, (std::fabs(u + 0.12f) * 1.05f - (v - 0.04f)) / 1.45f));
            const float m2 = std::max(inner, std::max(v - 0.28f, (std::fabs(u - 0.14f) * 1.25f - (v - 0.10f)) / 1.60f));
            paintLayer(outColor, outAlpha, std::min(m1, m2), aa, 0xFF16A34Au);
            break;
        }
        case NokiaRowIcon::FILE_AUDIO: {
            const float tile = sdRoundBox(u, v, 0.42f, 0.42f, 0.14f);
            const uint32_t bg = lerpArgbF(0xFFF472B6u, 0xFFEC4899u, std::clamp(v + 0.5f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, tile, aa, bg);
            const float stemL = sdSegment(u, v, -0.11f, -0.20f, -0.11f, 0.17f) - 0.028f;
            const float stemR = sdSegment(u, v, 0.18f, -0.24f, 0.18f, 0.12f) - 0.028f;
            const float beam = sdSegment(u, v, -0.11f, -0.19f, 0.18f, -0.24f) - 0.044f;
            const float headL = sdCircle(u, v, -0.175f, 0.18f, 0.088f);
            const float headR = sdCircle(u, v, 0.115f, 0.13f, 0.088f);
            paintLayer(outColor, outAlpha, std::min({stemL, stemR, beam, headL, headR}), aa, 0xFFFFFFFFu);
            break;
        }
        case NokiaRowIcon::FILE_VIDEO: {
            const float tile = sdRoundBox(u, v, 0.42f, 0.36f, 0.11f);
            const uint32_t bg = lerpArgbF(0xFFFF9A4Du, 0xFFF97316u, std::clamp(v + 0.5f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, tile, aa, bg);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.0f, 0.21f), aa, 0xFFFFFFFFu);
            const float p1 = sdSegment(u, v, -0.06f, -0.095f, -0.06f, 0.095f) - 0.024f;
            const float p2 = sdSegment(u, v, -0.06f, -0.095f, 0.10f, 0.0f) - 0.024f;
            const float p3 = sdSegment(u, v, -0.06f, 0.095f, 0.10f, 0.0f) - 0.024f;
            paintLayer(outColor, outAlpha, std::min({p1, p2, p3}), aa, 0xFFF97316u);
            break;
        }
        case NokiaRowIcon::FILE_DOC: {
            const float sheet = sdRoundBox(u, v, 0.32f, 0.42f, 0.06f);
            paintLayer(outColor, outAlpha, sheet, aa, 0xFFFFFFFFu);
            paintLayer(outColor, outAlpha, std::fabs(sheet + 0.015f) - 0.014f, aa, 0xFF94A3B8u);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v + 0.18f, 0.20f, 0.032f, 0.014f), aa, 0xFF0284C7u);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v + 0.04f, 0.20f, 0.022f, 0.010f), aa, 0xFF64748Bu);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.08f, 0.20f, 0.022f, 0.010f), aa, 0xFF94A3B8u);
            paintLayer(outColor, outAlpha, sdRoundBox(u + 0.06f, v - 0.20f, 0.14f, 0.022f, 0.010f), aa, 0xFF94A3B8u);
            break;
        }
        case NokiaRowIcon::FILE_ARCHIVE: {
            const float box = sdRoundBox(u, v, 0.38f, 0.38f, 0.08f);
            const uint32_t bg = lerpArgbF(0xFFD97706u, 0xFF92400Eu, std::clamp(v + 0.5f, 0.0f, 1.0f));
            paintLayer(outColor, outAlpha, box, aa, bg);
            paintLayer(outColor, outAlpha, sdRoundBox(u, v, 0.055f, 0.37f, 0.01f), aa, 0xFFFEF3C7u);
            for (int32_t i = -2; i <= 2; ++i) {
                paintLayer(outColor, outAlpha, sdRoundBox(u, v - i * 0.12f, 0.085f, 0.022f, 0.008f), aa, 0xFF78350Fu);
            }
            paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.04f, 0.095f, 0.065f, 0.018f), aa, 0xFFFFFFFFu);
            break;
        }
        case NokiaRowIcon::FILE_OTHER: {
            const float sheet = sdRoundBox(u, v, 0.32f, 0.41f, 0.06f);
            paintLayer(outColor, outAlpha, sheet, aa, 0xFFF1F5F9u);
            paintLayer(outColor, outAlpha, std::fabs(sheet + 0.015f) - 0.014f, aa, 0xFF94A3B8u);
            paintLayer(outColor, outAlpha, sdCircle(u, v, -0.09f, 0.0f, 0.036f), aa, 0xFF64748Bu);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.0f, 0.036f), aa, 0xFF64748Bu);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.09f, 0.0f, 0.036f), aa, 0xFF64748Bu);
            break;
        }
        default: {
            const int32_t rawId = static_cast<int32_t>(kind);
            if (rawId < static_cast<int32_t>(NokiaRowIcon::SET_PROFILES) || rawId > static_cast<int32_t>(NokiaRowIcon::SET_RESTORE)) {
                break;
            }
            struct SetPal { uint32_t top; uint32_t bot; uint32_t rim; };
            static constexpr SetPal kSetPal[19] = {
                {0xFF8B5CF6u, 0xFF5B21B6u, 0xFFDDD6FEu}, // 0 Profiles
                {0xFFF43F5Eu, 0xFFBE123Cu, 0xFFFECDD3u}, // 1 Tones
                {0xFF38BDF8u, 0xFF0369A1u, 0xFFBAE6FDu}, // 2 Display
                {0xFF2DD4BFu, 0xFF0F766Eu, 0xFF99F6E4u}, // 3 Date & time
                {0xFFFBBF24u, 0xFFD97706u, 0xFFFEF3C7u}, // 4 Shortcuts
                {0xFF60A5FAu, 0xFF1D4ED8u, 0xFFBFDBFEu}, // 5 Connectivity
                {0xFF34D399u, 0xFF047857u, 0xFFA7F3D0u}, // 6 Location
                {0xFF4ADE80u, 0xFF15803Du, 0xFFBBF7D0u}, // 7 Call settings
                {0xFF22D3EEu, 0xFF0E7490u, 0xFFA5F3FCu}, // 8 Dual SIM
                {0xFF818CF8u, 0xFF3730A3u, 0xFFC7D2FEu}, // 9 Phone
                {0xFFC084FCu, 0xFF7E22CEu, 0xFFE9D5FFu}, // 10 Enhancements
                {0xFF64748Bu, 0xFF334155u, 0xFFCBD5E1u}, // 11 Configuration
                {0xFFFB7185u, 0xFF9F1239u, 0xFFFFE4E6u}, // 12 Security
                {0xFF3B82F6u, 0xFF1E3A8Au, 0xFFDBEAFEu}, // 13 Accessibility
                {0xFFEF4444u, 0xFF991B1Bu, 0xFFFEE2E2u}, // 14 Emergency alerts
                {0xFF6366F1u, 0xFF312E81u, 0xFFE0E7FFu}, // 15 Applications
                {0xFFF59E0Bu, 0xFFB45309u, 0xFFFEF3C7u}, // 16 Memory
                {0xFF0EA5E9u, 0xFF075985u, 0xFFE0F2FEu}, // 17 Device info
                {0xFFFB923Cu, 0xFFC2410Cu, 0xFFFFEDD5u}, // 18 Restore factory
            };
            const int32_t sIdx = rawId - static_cast<int32_t>(NokiaRowIcon::SET_PROFILES);
            const auto& pal = kSetPal[sIdx];
            const float tile = sdRoundBox(u, v, 0.43f, 0.43f, 0.14f);
            const float gy = std::clamp((v + 0.43f) / 0.86f, 0.0f, 1.0f);
            paintLayer(outColor, outAlpha, tile, aa, lerpArgbF(pal.top, pal.bot, gy));
            // Gloss top highlight sheen
            const float gloss = std::max(tile + 0.03f, v + 0.04f);
            if (gloss < aa) {
                const float ga = cov(gloss, aa) * 0.24f * (1.0f - std::clamp((v + 0.43f) * 2.0f, 0.0f, 1.0f));
                if (ga > 0.002f) {
                    outColor = lerpArgbF(outColor, 0xFFFFFFFFu, ga);
                }
            }
            paintLayer(outColor, outAlpha, std::fabs(tile + 0.015f) - 0.012f, aa, pal.rim);

            constexpr uint32_t W = 0xFFFFFFFFu;
            switch (kind) {
                case NokiaRowIcon::SET_PROFILES: {
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, -0.13f, 0.105f), aa, W);
                    paintLayer(outColor, outAlpha, std::max(sdCircle(u, v, 0.0f, 0.23f, 0.22f), v - 0.23f), aa, W);
                    break;
                }
                case NokiaRowIcon::SET_TONES: {
                    paintLayer(outColor, outAlpha, sdCircle(u, v, -0.10f, 0.14f, 0.088f), aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.15f, 0.08f, 0.088f), aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.02f, 0.12f, -0.02f, -0.18f) - 0.030f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.23f, 0.06f, 0.23f, -0.23f) - 0.030f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.02f, -0.18f, 0.23f, -0.23f) - 0.042f, aa, W);
                    break;
                }
                case NokiaRowIcon::SET_DISPLAY: {
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.0f, 0.12f), aa, W);
                    for (int32_t i = 0; i < 8; ++i) {
                        const float ang = static_cast<float>(i) * (3.14159265f / 4.0f);
                        const float ca = std::cos(ang), sa = std::sin(ang);
                        paintLayer(outColor, outAlpha, sdSegment(u, v, ca * 0.19f, sa * 0.19f, ca * 0.27f, sa * 0.27f) - 0.026f, aa, W);
                    }
                    break;
                }
                case NokiaRowIcon::SET_DATETIME: {
                    paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.25f, 0.032f), aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.0f, 0.0f, -0.14f) - 0.028f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.0f, 0.12f, 0.05f) - 0.028f, aa, W);
                    break;
                }
                case NokiaRowIcon::SET_SHORTCUTS: {
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.05f, -0.26f, -0.12f, 0.03f) - 0.048f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.12f, 0.03f, 0.10f, 0.01f) - 0.042f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.10f, 0.01f, -0.05f, 0.26f) - 0.048f, aa, W);
                    break;
                }
                case NokiaRowIcon::SET_CONNECTIVITY: {
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.25f, 0.0f, 0.25f) - 0.028f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.25f, 0.16f, -0.11f) - 0.026f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.16f, -0.11f, -0.13f, 0.12f) - 0.026f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.25f, 0.16f, 0.11f) - 0.026f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.16f, 0.11f, -0.13f, -0.12f) - 0.026f, aa, W);
                    break;
                }
                case NokiaRowIcon::SET_LOCATION: {
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, -0.09f, 0.17f), aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.10f, 0.03f, 0.0f, 0.26f) - 0.048f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.10f, 0.03f, 0.0f, 0.26f) - 0.048f, aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, -0.09f, 0.07f), aa, pal.bot);
                    break;
                }
                case NokiaRowIcon::SET_CALL: {
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.16f, -0.18f, -0.06f, -0.04f) - 0.056f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.08f, -0.06f, 0.06f, 0.08f) - 0.048f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.04f, 0.06f, 0.18f, 0.16f) - 0.056f, aa, W);
                    break;
                }
                case NokiaRowIcon::SET_DUAL_SIM: {
                    paintLayer(outColor, outAlpha, sdRoundBox(u + 0.10f, v + 0.04f, 0.13f, 0.18f, 0.03f), aa, 0xFFE0F2FEu);
                    paintLayer(outColor, outAlpha, sdRoundBox(u - 0.10f, v - 0.04f, 0.13f, 0.18f, 0.03f), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u - 0.10f, v - 0.04f, 0.06f, 0.08f, 0.015f), aa, pal.bot);
                    break;
                }
                case NokiaRowIcon::SET_PHONE: {
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v, 0.17f, 0.27f, 0.055f), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v + 0.08f, 0.12f, 0.11f, 0.02f), aa, pal.bot);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, -0.07f, 0.10f, 0.024f), aa, pal.bot);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.10f, 0.024f), aa, pal.bot);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.07f, 0.10f, 0.024f), aa, pal.bot);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, -0.07f, 0.18f, 0.024f), aa, pal.bot);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.18f, 0.024f), aa, pal.bot);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.07f, 0.18f, 0.024f), aa, pal.bot);
                    break;
                }
                case NokiaRowIcon::SET_ENHANCEMENTS: {
                    paintLayer(outColor, outAlpha, std::max(sdRing(u, v, 0.0f, 0.02f, 0.20f, 0.032f), v - 0.02f), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u + 0.19f, v - 0.08f, 0.055f, 0.10f, 0.03f), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u - 0.19f, v - 0.08f, 0.055f, 0.10f, 0.03f), aa, W);
                    break;
                }
                case NokiaRowIcon::SET_CONFIG: {
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v + 0.12f, 0.23f, 0.025f, 0.012f), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v, 0.23f, 0.025f, 0.012f), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.12f, 0.23f, 0.025f, 0.012f), aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, -0.09f, -0.12f, 0.055f), aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.10f, 0.0f, 0.055f), aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, -0.04f, 0.12f, 0.055f), aa, W);
                    break;
                }
                case NokiaRowIcon::SET_SECURITY: {
                    paintLayer(outColor, outAlpha, std::max(sdRing(u, v, 0.0f, -0.09f, 0.13f, 0.032f), v + 0.04f), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.09f, 0.20f, 0.15f, 0.045f), aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.08f, 0.042f), aa, pal.bot);
                    break;
                }
                case NokiaRowIcon::SET_ACCESSIBILITY: {
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, -0.19f, 0.068f), aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.22f, -0.04f, 0.22f, -0.04f) - 0.032f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.06f, 0.0f, 0.09f) - 0.036f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.09f, -0.12f, 0.25f) - 0.034f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.09f, 0.12f, 0.25f) - 0.034f, aa, W);
                    break;
                }
                case NokiaRowIcon::SET_EMERGENCY: {
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.23f, -0.23f, 0.19f) - 0.032f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.23f, 0.23f, 0.19f) - 0.032f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, -0.23f, 0.19f, 0.23f, 0.19f) - 0.032f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.08f, 0.0f, 0.06f) - 0.034f, aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.13f, 0.034f), aa, W);
                    break;
                }
                case NokiaRowIcon::SET_PERMISSIONS: {
                    // Applications 2x2 rounded grid glyph
                    const float sq = 0.092f;
                    const float rad = 0.036f;
                    const float off = 0.125f;
                    paintLayer(outColor, outAlpha, sdRoundBox(u + off, v + off, sq, sq, rad), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u - off, v + off, sq, sq, rad), aa, pal.rim);
                    paintLayer(outColor, outAlpha, sdRoundBox(u + off, v - off, sq, sq, rad), aa, W);
                    paintLayer(outColor, outAlpha, sdRoundBox(u - off, v - off, sq, sq, rad), aa, W);
                    break;
                }
                case NokiaRowIcon::SET_MEMORY: {
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v, 0.18f, 0.23f, 0.04f), aa, W);
                    for (int32_t i = -1; i <= 1; ++i) {
                        paintLayer(outColor, outAlpha, sdRoundBox(u + i * 0.075f, v + 0.11f, 0.024f, 0.06f, 0.008f), aa, pal.bot);
                    }
                    paintLayer(outColor, outAlpha, sdRoundBox(u, v - 0.10f, 0.11f, 0.06f, 0.018f), aa, pal.bot);
                    break;
                }
                case NokiaRowIcon::SET_DEVICE_INFO: {
                    paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.25f, 0.030f), aa, W);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, -0.11f, 0.038f), aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.02f, 0.0f, 0.14f) - 0.036f, aa, W);
                    break;
                }
                case NokiaRowIcon::SET_RESTORE: {
                    paintLayer(outColor, outAlpha, std::max(sdRing(u, v, 0.0f, 0.0f, 0.21f, 0.034f), (u > 0.05f && v < -0.05f) ? 1.0f : -1.0f), aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.04f, -0.20f, 0.19f, -0.19f) - 0.034f, aa, W);
                    paintLayer(outColor, outAlpha, sdSegment(u, v, 0.04f, -0.20f, 0.09f, -0.07f) - 0.034f, aa, W);
                    break;
                }
                default:
                    break;
            }
            break;
        }
    }
}

} // namespace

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
) noexcept {
    if (pixels == nullptr || size < 8.0f || icon == NokiaRowIcon::NONE) return;
    const float half = size * 0.5f;
    const int32_t pad = 3;
    const int32_t x0 = std::max(0, static_cast<int32_t>(std::floor(cx - half)) - pad);
    const int32_t y0 = std::max(0, static_cast<int32_t>(std::floor(cy - half)) - pad);
    const int32_t x1 = std::min(bufW - 1, static_cast<int32_t>(std::ceil(cx + half)) + pad);
    const int32_t y1 = std::min(bufH - 1, static_cast<int32_t>(std::ceil(cy + half)) + pad);
    const float pxUnit = 1.0f / std::max(1.0f, size);

    for (int32_t py = y0; py <= y1; ++py) {
        const float v = ((static_cast<float>(py) + 0.5f) - cy) * pxUnit;
        for (int32_t px = x0; px <= x1; ++px) {
            const float u = ((static_cast<float>(px) + 0.5f) - cx) * pxUnit;
            // Subtle crisp drop shadow underneath icon
            uint32_t shCol = 0;
            float shA = 0.0f;
            sampleRowIconPixel(icon, u, v - 0.04f, pxUnit, shCol, shA);
            if (shA > 0.002f) {
                blendAaPx(pixels, stridePx, bufW, bufH, px, py, 0xFF000000u, shA * (focused ? 0.28f : 0.14f));
            }
            uint32_t col = 0;
            float a = 0.0f;
            sampleRowIconPixel(icon, u, v, pxUnit, col, a);
            if (a > 0.002f) {
                blendAaPx(pixels, stridePx, bufW, bufH, px, py, col, a);
            }
        }
    }
}

namespace {

void sampleHeroArtPixel(
    NokiaHeroArt kind,
    float u,
    float v,
    float aa,
    bool active,
    bool darkSurface,
    uint32_t accentArgb,
    uint32_t& outColor,
    float& outAlpha
) noexcept {
    outColor = 0u;
    outAlpha = 0.0f;
    const uint32_t accentHi = lerpArgbF(accentArgb, 0xFFFFFFFFu, 0.35f);
    const uint32_t accentLo = lerpArgbF(accentArgb, 0xFF000000u, 0.35f);

    switch (kind) {
        case NokiaHeroArt::RADIO: {
            // 1. Vibrant broadcast radio signal waves radiating from antenna tip
            const uint32_t wavePrimary = active ? 0xFF22C55Eu : 0xFF38BDF8u;
            const uint32_t waveSecondary = active ? 0xFFFACC15u : 0xFF818CF8u;
            const float waveOp = active ? 0.96f : 0.62f;
            const float antennaTipX = 0.24f;
            const float antennaTipY = -0.36f;
            const float arc1 = sdRing(u, v, antennaTipX, antennaTipY, 0.095f, 0.017f);
            const float arc2 = sdRing(u, v, antennaTipX, antennaTipY, 0.168f, 0.015f);
            const float arcMaskR = std::max(-(u - antennaTipX + 0.01f), v - antennaTipY - 0.12f);
            const float arcMaskL = std::max(u - antennaTipX + 0.01f, v - antennaTipY - 0.12f);
            paintLayer(outColor, outAlpha, std::max(arc1, arcMaskR), aa, wavePrimary, waveOp);
            paintLayer(outColor, outAlpha, std::max(arc2, arcMaskR), aa, waveSecondary, waveOp * 0.85f);
            paintLayer(outColor, outAlpha, std::max(arc1, arcMaskL), aa, wavePrimary, waveOp * 0.78f);
            paintLayer(outColor, outAlpha, std::max(arc2, arcMaskL), aa, waveSecondary, waveOp * 0.55f);

            // 2. Chrome telescoping antenna rod & glossy amber/emerald tip orb
            const float ant = sdSegment(u, v, -0.18f, -0.07f, antennaTipX, antennaTipY) - 0.018f;
            paintLayer(outColor, outAlpha, ant, aa, 0xFFE2E8F0u);
            paintLayer(outColor, outAlpha, sdSegment(u, v, -0.18f, -0.07f, 0.03f, -0.215f) - 0.022f, aa, 0xFF94A3B8u);
            paintLayer(outColor, outAlpha, sdCircle(u, v, antennaTipX, antennaTipY, 0.042f), aa, active ? 0xFFF97316u : 0xFF0EA5E9u);
            paintLayer(outColor, outAlpha, sdCircle(u, v, antennaTipX - 0.012f, antennaTipY - 0.012f, 0.017f), aa, 0xFFFFFFFFu, 0.75f);

            // 3. Soft drop shadow + colorful glossy Nokia S40 pocket radio body (royal blue -> vivid cyan-indigo)
            const float shadow = sdRoundBox(u, v - 0.15f, 0.36f, 0.23f, 0.085f);
            paintLayer(outColor, outAlpha, shadow, aa * 3.0f, 0xFF020617u, darkSurface ? 0.55f : 0.28f);
            const float body = sdRoundBox(u, v - 0.11f, 0.36f, 0.23f, 0.082f);
            const float bodyT = std::clamp((v + 0.12f) * 2.15f, 0.0f, 1.0f);
            const uint32_t bodyTop = lerpArgbF(0xFF0EA5E9u, 0xFF3B82F6u, 0.35f);
            const uint32_t bodyBot = lerpArgbF(0xFF1D4ED8u, 0xFF4F46E5u, 0.45f);
            const uint32_t bodyCol = lerpArgbF(bodyTop, bodyBot, bodyT);
            paintLayer(outColor, outAlpha, body, aa, bodyCol);

            // Warm coral-amber side accent band at bottom trim for playful modern color pop
            const float trim = std::max(body, -(v - 0.285f));
            paintLayer(outColor, outAlpha, trim, aa, 0xFFF97316u, 0.92f);
            const float trimHi = std::max(body, std::fabs(v - 0.282f) - 0.010f);
            paintLayer(outColor, outAlpha, trimHi, aa, 0xFFFDE047u, 0.85f);

            // Crisp glossy top specular sheen & silver bezel rim
            const float gloss = std::max(body + 0.025f, v + 0.015f);
            paintLayer(outColor, outAlpha, gloss, aa * 2.2f, 0xFFFFFFFFu, 0.24f);
            const float rim = std::fabs(body + 0.013f) - 0.012f;
            paintLayer(outColor, outAlpha, rim, aa, 0xFFBAE6FDu, 0.90f);

            // 4. Luminous aqua/sky FM tuning window on upper-left
            const float lcdFrame = sdRoundBox(u + 0.082f, v + 0.012f, 0.195f, 0.088f, 0.032f);
            paintLayer(outColor, outAlpha, lcdFrame, aa, 0xFF0F172Au);
            const float lcd = sdRoundBox(u + 0.082f, v + 0.012f, 0.176f, 0.070f, 0.022f);
            const uint32_t lcdTop = active ? 0xFF34D399u : 0xFF38BDF8u;
            const uint32_t lcdBot = active ? 0xFF059669u : 0xFF0284C7u;
            paintLayer(outColor, outAlpha, lcd, aa, lerpArgbF(lcdTop, lcdBot, std::clamp((v + 0.08f) * 7.0f, 0.0f, 1.0f)));
            paintLayer(outColor, outAlpha, sdSegment(u, v, -0.215f, -0.008f, 0.05f, -0.008f) - 0.007f, aa, 0xFFFFFFFFu, 0.65f);
            for (int32_t ti = -2; ti <= 2; ++ti) {
                const float tx = -0.082f + static_cast<float>(ti) * 0.056f;
                const float thTop = (ti % 2 == 0) ? -0.048f : -0.030f;
                paintLayer(outColor, outAlpha, sdSegment(u, v, tx, thTop, tx, 0.020f) - 0.007f, aa, 0xFFFFFFFFu, 0.85f);
            }
            const float needle = sdSegment(u, v, -0.025f, -0.056f, -0.025f, 0.038f) - 0.013f;
            paintLayer(outColor, outAlpha, needle, aa, 0xFFEF4444u);
            paintLayer(outColor, outAlpha, sdCircle(u, v, -0.025f, -0.056f, 0.018f), aa, 0xFFFDE047u);

            // 5. Golden metallic rotary tuning knob on right side
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.218f, 0.055f, 0.088f), aa, 0xFF0F172Au, 0.55f);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.218f, 0.048f, 0.082f), aa, 0xFFF59E0Bu);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.218f, 0.048f, 0.060f), aa, 0xFFFDE68Au);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.218f, 0.048f, 0.040f), aa, 0xFFFBBF24u);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.236f, 0.028f, 0.016f), aa, 0xFF78350Fu);

            // 6. Crisp perforated metallic speaker grille (2 rows x 4 dots) with aqua highlight
            for (int32_t gr = 0; gr < 2; ++gr) {
                for (int32_t gc = 0; gc < 4; ++gc) {
                    const float dx = -0.220f + static_cast<float>(gc) * 0.088f;
                    const float dy = 0.145f + static_cast<float>(gr) * 0.072f;
                    paintLayer(outColor, outAlpha, sdCircle(u, v, dx, dy, 0.025f), aa, 0xFF0F172Au, 0.85f);
                    paintLayer(outColor, outAlpha, sdCircle(u, v, dx, dy - 0.004f, 0.013f), aa, active ? 0xFFFDE047u : 0xFFBAE6FDu, 0.85f);
                }
            }
            break;
        }
        case NokiaHeroArt::MUSIC: {
            // Modern centered glossy CD / vinyl disc with concentric grooves, sheen arc & accent label
            const float outerR = 0.455f;
            const float disc = sdCircle(u, v, 0.0f, 0.0f, outerR);
            const uint32_t discTop = darkSurface ? 0xFF334155u : 0xFF283548u;
            const uint32_t discBot = darkSurface ? 0xFF0F172Au : 0xFF111827u;
            paintLayer(outColor, outAlpha, disc, aa, lerpArgbF(discTop, discBot, std::clamp(v + 0.5f, 0.0f, 1.0f)));

            // Diagonal pearlescent CD light reflection wedge inside the disc
            const float diagDist = std::fabs(u * 0.72f - v * 0.69f);
            const float sheenWedge = std::max(disc, diagDist - 0.145f);
            paintLayer(outColor, outAlpha, sheenWedge, aa * 6.0f, active ? 0xFFE0F2FEu : 0xFFCBD5E1u, active ? 0.24f : 0.14f);
            const float sheenCore = std::max(disc, std::fabs(u * 0.72f - v * 0.69f) - 0.055f);
            paintLayer(outColor, outAlpha, sheenCore, aa * 4.0f, 0xFFFFFFFFu, active ? 0.20f : 0.11f);

            // Fine concentric optical/vinyl groove rings
            paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.395f, 0.006f), aa, 0xFF94A3B8u, 0.38f);
            paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.340f, 0.005f), aa, 0xFF64748Bu, 0.35f);
            paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.285f, 0.006f), aa, 0xFF94A3B8u, 0.30f);
            paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.230f, 0.005f), aa, 0xFF64748Bu, 0.32f);

            // Metallic chamfer outer rim
            paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, outerR - 0.009f, 0.011f), aa, darkSurface ? 0xFFCBD5E1u : 0xFF94A3B8u, 0.68f);

            // Inner glowing accent label + crisp silver ring + spindle hole
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.0f, 0.165f), aa, lerpArgbF(accentHi, accentLo, std::clamp((v + 0.16f) * 3.1f, 0.0f, 1.0f)));
            paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.165f, 0.009f), aa, 0xFFFFFFFFu, 0.55f);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.0f, 0.068f), aa, darkSurface ? 0xFF0F172Au : 0xFFF1F5F9u);
            paintLayer(outColor, outAlpha, sdRing(u, v, 0.0f, 0.0f, 0.068f, 0.008f), aa, 0xFFFFFFFFu, 0.60f);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.0f, 0.036f), aa, darkSurface ? 0xFF050811u : 0xFF0F172Au);
            break;
        }
        case NokiaHeroArt::MICROPHONE: {
            const uint32_t micCol = darkSurface ? 0xFFE2E8F0u : 0xFF1E293Bu;
            const uint32_t waveCol = active ? 0xFFEF4444u : accentArgb;
            if (active) {
                const float w1L = sdRing(u, v, -0.22f, -0.10f, 0.11f, 0.014f);
                const float w1R = sdRing(u, v, 0.22f, -0.10f, 0.11f, 0.014f);
                paintLayer(outColor, outAlpha, std::max(w1L, u + 0.23f), aa, waveCol, 0.85f);
                paintLayer(outColor, outAlpha, std::max(w1R, -(u - 0.23f)), aa, waveCol, 0.85f);
            }
            const float head = sdRoundBox(u, v + 0.11f, 0.12f, 0.19f, 0.11f);
            paintLayer(outColor, outAlpha, head, aa, lerpArgbF(0xFF64748Bu, 0xFF334155u, std::clamp(v + 0.3f, 0.0f, 1.0f)));
            for (int32_t i = -1; i <= 1; ++i) {
                const float ly = -0.14f + static_cast<float>(i) * 0.055f;
                paintLayer(outColor, outAlpha, sdSegment(u, v, -0.075f, ly, 0.075f, ly) - 0.009f, aa, 0xFFCBD5E1u, 0.8f);
            }
            const float cradle = sdRing(u, v, 0.0f, 0.02f, 0.19f, 0.018f);
            paintLayer(outColor, outAlpha, std::max(cradle, -v), aa, micCol);
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.21f, 0.0f, 0.34f) - 0.020f, aa, micCol);
            paintLayer(outColor, outAlpha, sdSegment(u, v, -0.15f, 0.34f, 0.15f, 0.34f) - 0.022f, aa, micCol);
            if (active) {
                paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, -0.21f, 0.030f), aa, 0xFFEF4444u);
            }
            break;
        }
        case NokiaHeroArt::STOPWATCH: {
            const uint32_t bodyCol = darkSurface ? 0xFFCBD5E1u : 0xFF334155u;
            paintLayer(outColor, outAlpha, sdRoundBox(u, v + 0.35f, 0.06f, 0.045f, 0.018f), aa, bodyCol);
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.19f, -0.21f, 0.26f, -0.28f) - 0.024f, aa, accentArgb);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.04f, 0.31f), aa, bodyCol);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.04f, 0.26f), aa, darkSurface ? 0xFF0F172Au : 0xFFFFFFFFu);
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.04f, 0.12f, -0.11f) - 0.018f, aa, active ? 0xFFEF4444u : accentArgb);
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.04f, -0.11f, 0.04f) - 0.015f, aa, darkSurface ? 0xFFFFFFFFu : 0xFF1E293Bu);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.04f, 0.028f), aa, accentArgb);
            break;
        }
        case NokiaHeroArt::ALARM: {
            const uint32_t metalCol = darkSurface ? 0xFFE2E8F0u : 0xFF1E293Bu;
            const uint32_t bellCol = active ? accentHi : accentArgb;
            const uint32_t faceCol = darkSurface ? 0xFF0F172Au : 0xFFFFFFFFu;
            const uint32_t handCol = darkSurface ? 0xFFFFFFFFu : 0xFF0F172Au;

            // Acoustic ringing arcs flanking left & right bells
            if (active) {
                const float arcL = sdRing(u, v, -0.25f, -0.24f, 0.165f, 0.014f);
                const float arcR = sdRing(u, v, 0.25f, -0.24f, 0.165f, 0.014f);
                paintLayer(outColor, outAlpha, std::max(arcL, u + 0.29f), aa, accentArgb, 0.85f);
                paintLayer(outColor, outAlpha, std::max(arcR, -(u - 0.29f)), aa, accentArgb, 0.85f);
            }

            // Two classic Nokia alarm feet & top hammer stem
            paintLayer(outColor, outAlpha, sdSegment(u, v, -0.17f, 0.26f, -0.23f, 0.36f) - 0.024f, aa, metalCol);
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.17f, 0.26f, 0.23f, 0.36f) - 0.024f, aa, metalCol);
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, -0.25f, 0.0f, -0.34f) - 0.018f, aa, metalCol);

            // Twin bells (diagonal tilted circles cut clean by main dial)
            paintLayer(outColor, outAlpha, sdCircle(u, v, -0.23f, -0.23f, 0.105f), aa, bellCol);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.23f, -0.23f, 0.105f), aa, bellCol);

            // Outer clock bezel & inner face
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.04f, 0.305f), aa, accentArgb);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.04f, 0.255f), aa, faceCol);

            // Hour & minute hands + center pin
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.04f, 0.0f, -0.12f) - 0.018f, aa, handCol);
            paintLayer(outColor, outAlpha, sdSegment(u, v, 0.0f, 0.04f, 0.11f, 0.10f) - 0.015f, aa, accentArgb);
            paintLayer(outColor, outAlpha, sdCircle(u, v, 0.0f, 0.04f, 0.028f), aa, accentArgb);
            break;
        }
        default:
            break;
    }
}

} // namespace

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
) noexcept {
    if (pixels == nullptr || size < 16.0f || kind == NokiaHeroArt::NONE) return;
    const float half = size * 0.5f;
    const int32_t x0 = std::max(0, static_cast<int32_t>(std::floor(cx - half)) - 2);
    const int32_t y0 = std::max(0, static_cast<int32_t>(std::floor(cy - half)) - 2);
    const int32_t x1 = std::min(bufW - 1, static_cast<int32_t>(std::ceil(cx + half)) + 2);
    const int32_t y1 = std::min(bufH - 1, static_cast<int32_t>(std::ceil(cy + half)) + 2);
    const float pxUnit = 1.0f / std::max(1.0f, size);
    const float aa = std::max(0.004f, pxUnit * 0.85f);

    for (int32_t py = y0; py <= y1; ++py) {
        const float v = ((static_cast<float>(py) + 0.5f) - cy) * pxUnit;
        for (int32_t px = x0; px <= x1; ++px) {
            const float u = ((static_cast<float>(px) + 0.5f) - cx) * pxUnit;
            uint32_t col = 0;
            float a = 0.0f;
            sampleHeroArtPixel(kind, u, v, aa, active, darkSurface, accentArgb, col, a);
            if (a > 0.002f) {
                blendAaPx(pixels, stridePx, bufW, bufH, px, py, col, a);
            }
        }
    }
}

} // namespace nokia
