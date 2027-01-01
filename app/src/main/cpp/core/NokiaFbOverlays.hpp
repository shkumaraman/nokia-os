#ifndef NOKIA_FB_OVERLAYS_HPP
#define NOKIA_FB_OVERLAYS_HPP

#include <cstdint>
#include "NokiaFramebufferRenderer.hpp"
#include "NokiaUiEngine.hpp"

namespace nokia {

/**
 * Pure C++20 overlay & specialized screen framebuffer helpers:
 * - Anti-aliased color/vector glyphs for EmojiPalette (30 emojis) + Unicode symbols
 * - Mode 8: Full-Screen Edge-to-Edge Active-Theme Symbol Picker ([Emoji] [Symbol], ZERO nav hints)
 * - Mode 9: Boot Splash & Recovery / Crash Recovery Console
 * - Mode 10: Pure C++ Multi-Tap / T9 Text Input Editor Screen with T9 candidate bar & cursor
 */
struct NokiaFbOverlayRenderCtx {
    uint32_t* pixels = nullptr;
    int32_t stride = 0;
    int32_t w = 0;
    int32_t h = 0;
    bool isRtl = false;
    uint32_t accentArgb = 0xFF1472D4u;
    uint32_t headerTopArgb = 0xFF1F7FE0u;
    uint32_t headerBotArgb = 0xFF0C4899u;
    uint32_t screenBgArgb = 0xFFF6F9FEu;
    uint32_t textPrimaryArgb = 0xFF0D1D34u;
    uint32_t textSecondaryArgb = 0xFF526885u;
};

[[nodiscard]] bool isEmojiOrSpecialGlyph(uint32_t cp) noexcept;

bool drawInlineEmojiOrSymbol(
    uint32_t* pixels,
    int32_t stride,
    int32_t w,
    int32_t h,
    int32_t x,
    int32_t y,
    int32_t boxSize,
    uint32_t codepoint,
    uint32_t fgArgb
) noexcept;

void renderSymbolPickerStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
);

void renderBootSplashScreen(
    const NokiaFbOverlayRenderCtx& ctx,
    const NokiaFbRenderState& state
);

void renderTextInputStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
);

void renderCameraHudStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
);

void renderPhotoViewerStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
);

void renderBrowserHudStage(
    const NokiaFbOverlayRenderCtx& ctx,
    int32_t topY,
    int32_t botY,
    const NokiaFbRenderState& state
);

} // namespace nokia

#endif // NOKIA_FB_OVERLAYS_HPP
