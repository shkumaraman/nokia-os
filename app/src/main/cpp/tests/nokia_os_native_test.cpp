#include "../core/NokiaAccessibility.hpp"
#include "../core/NokiaClipboard.hpp"
#include "../core/NokiaDisplayEngine.hpp"
#include "../core/NokiaOsCore.hpp"
#include "../core/NokiaTextEditor.hpp"
#include "../hal/nokia_platform_services.h"

#include <cassert>
#include <cmath>
#include <cstdint>
#include <iostream>
#include <vector>

namespace {

struct VirtualDisplayState {
    int32_t width = 240;
    int32_t height = 320;
    int32_t dpi = 160;
    int32_t framesPresented = 0;
    uint8_t brightness = 100;
};

int vdispInit(void* ctx, int32_t* outW, int32_t* outH, int32_t* outDpi) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (outW) *outW = st->width;
    if (outH) *outH = st->height;
    if (outDpi) *outDpi = st->dpi;
    return 0;
}

void vdispGetInfo(void* ctx, int32_t* outW, int32_t* outH, int32_t* outDpi) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (outW) *outW = st->width;
    if (outH) *outH = st->height;
    if (outDpi) *outDpi = st->dpi;
}

void vdispPresent(void* ctx, const uint32_t* pixels, int32_t w, int32_t h) {
    auto* st = static_cast<VirtualDisplayState*>(ctx);
    if (pixels && w > 0 && h > 0) {
        st->framesPresented++;
    }
}

void vdispBrightness(void* ctx, uint8_t pct) {
    static_cast<VirtualDisplayState*>(ctx)->brightness = pct;
}

uint64_t vtimerMonotonic(void*) {
    static uint64_t tick = 1000ULL;
    tick += 16ULL;
    return tick;
}

NokiaHalDevice makeVirtualHal(VirtualDisplayState& state) {
    NokiaHalDevice dev{};
    dev.backend_name = "Virtual-Linux-Test-HAL";
    dev.user_ctx = &state;
    dev.display.init = vdispInit;
    dev.display.get_info = vdispGetInfo;
    dev.display.present_rgba = vdispPresent;
    dev.display.set_brightness = vdispBrightness;
    dev.timer.monotonic_ms = vtimerMonotonic;
    return dev;
}

} // namespace

int main() {
    VirtualDisplayState vdisp;
    nokia::NokiaOsCore core(makeVirtualHal(vdisp));

    core.initialize(480, 640, 240);
    assert(core.lifecycleState() == nokia::OsLifecycleState::READY);

    auto adaptive = core.resolveAppViewport(128, 160, nokia::ScaleMode::ADAPTIVE);
    assert(adaptive.physicalW == 480 && adaptive.physicalH == 640);
    assert(adaptive.logicalW >= 128 && adaptive.logicalH >= 160);

    auto integer = core.resolveAppViewport(128, 160, nokia::ScaleMode::INTEGER);
    assert(integer.vpW == 384 && integer.vpH == 480);
    assert(integer.scalePercent == 300);

    core.setPhysicalDisplay(800, 480, 200);
    auto fit = core.resolveAppViewport(240, 320, nokia::ScaleMode::ASPECT_FIT);
    assert(fit.vpW == 360 && fit.vpH == 480);

    core.pushKey(NOKIA_KEY_UP, true);
    core.pushKey(NOKIA_KEY_SELECT, true);
    NokiaHalKeyEvent ev{};
    assert(core.pollKey(ev) && ev.code == NOKIA_KEY_UP && ev.pressed);
    assert(core.pollKey(ev) && ev.code == NOKIA_KEY_SELECT && ev.pressed);
    assert(!core.pollKey(ev));
    assert(core.totalKeyEvents() == 2);

    std::vector<uint32_t> fb(static_cast<size_t>(800) * 480, 0U);
    core.renderAdaptiveCanvas(fb.data(), 800, 800, 480, 240, 320, nokia::ScaleMode::ADAPTIVE, 5);
    assert(vdisp.framesPresented == 1);

    assert(!core.isTorchOn());
    core.setTorch(true);
    assert(core.isTorchOn());
    assert(!core.toggleTorch());
    assert(!core.isTorchOn());
    core.setTorch(true);
    core.shutdownCleanly();
    assert(!core.isTorchOn());

    // Universal Clipboard (Embedded Linux provider + core policy)
    nokia::NokiaClipboard clipboard;
    clipboard.setProvider(nokia_linux_clipboard_ops());
    assert(!clipboard.hasText());
    assert(clipboard.pasteText().status == NOKIA_SVC_EMPTY);
    assert(clipboard.copyUrl("javascript:alert(1)").status == NOKIA_SVC_INVALID_ARG);
    assert(clipboard.copyUrl("https://nokia.example/docs").ok());
    const uint64_t gen1 = clipboard.generation();
    assert(clipboard.copyUrl("https://nokia.example/docs").ok());
    assert(clipboard.generation() == gen1); // redundant write suppressed
    assert(clipboard.readText().text == "https://nokia.example/docs");
    assert(clipboard.copyText("नमस्ते Nokia 👨‍👩‍👧‍👦", false).ok());
    assert(clipboard.readText().text == "नमस्ते Nokia 👨‍👩‍👧‍👦");
    assert(clipboard.clear().ok());
    assert(!clipboard.hasText());

    // Universal Text Editor (graphemes, multiline, selection, clipboard, undo/redo)
    nokia::NokiaTextEditor editor("Line1\nनमस्ते 🚀\nLine3");
    editor.moveHome(false);
    editor.selectLineAtCaret();
    assert(editor.selectedText() == "Line3");
    assert(editor.cut(clipboard).ok());
    assert(editor.text() == "Line1\nनमस्ते 🚀\n");
    assert(editor.undo());
    assert(editor.text() == "Line1\nनमस्ते 🚀\nLine3");
    assert(editor.redo());
    assert(editor.paste(clipboard).ok());
    assert(editor.text() == "Line1\nनमस्ते 🚀\nLine3");

    // Verify ZWJ family emoji stays intact as one grapheme boundary step
    nokia::NokiaTextEditor emojiEd("A👨‍👩‍👧‍👦B");
    emojiEd.moveLeft(false); // before B
    emojiEd.moveLeft(true);  // selects entire family emoji
    assert(emojiEd.selectedText() == "👨‍👩‍👧‍👦");

    // Accessibility config clamping & non-blocking announce/speak
    nokia::NokiaAccessibility a11y;
    NokiaA11yConfig raw{};
    raw.high_contrast_focus = true;
    raw.pointer_speed = 99.0f;
    raw.text_scale = 0.2f;
    raw.long_press_ms = 50;
    raw.key_repeat_ms = 900;
    a11y.setConfig(raw);
    const auto clamped = a11y.config();
    assert(clamped.high_contrast_focus);
    assert(std::fabs(clamped.pointer_speed - 3.0f) < 0.01f);
    assert(std::fabs(clamped.text_scale - 0.85f) < 0.01f);
    assert(clamped.long_press_ms == 250u);
    assert(clamped.key_repeat_ms == 300u);
    assert(a11y.announce("Focus moved") == NOKIA_SVC_UNSUPPORTED || a11y.announce("Focus moved") == NOKIA_SVC_OK);

    std::cout << core.telemetrySummary() << '\n';
    return 0;
}
