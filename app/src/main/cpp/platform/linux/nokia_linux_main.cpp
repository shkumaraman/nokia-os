#include "../../core/NokiaFontEngine.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../../hal/nokia_hal.h"

#include <csignal>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <iostream>
#include <vector>

namespace {

volatile sig_atomic_t g_running = 1;

void onSignal(int) {
    g_running = 0;
}

}

int main(int argc, char** argv) {
    bool headlessCheck = false;
    for (int i = 1; i < argc; ++i) {
        if (argv[i] != nullptr && std::strcmp(argv[i], "--headless-check") == 0) {
            headlessCheck = true;
        }
    }

    std::signal(SIGINT, onSignal);
    std::signal(SIGTERM, onSignal);

    NokiaHalDevice hal = nokia_hal_create_platform_device();
    nokia::NokiaOsCore core(hal);
    core.beginBoot(nokia::NokiaBootMode::NORMAL);
    core.initialize(0, 0, 160);

    const char* envFontDir = std::getenv("NOKIA_FONT_DIR");
    const char* fontDir = (envFontDir != nullptr && envFontDir[0] != '\0')
        ? envFontDir
        : "/usr/share/fonts/nokia";
    nokia::NokiaFontEngine::instance().loadFontsFromDirectory(fontDir);

    const auto vp = core.currentViewport();
    const int32_t width = vp.physicalW > 0 ? vp.physicalW : 240;
    const int32_t height = vp.physicalH > 0 ? vp.physicalH : 320;
    std::vector<uint32_t> framebuffer(
        static_cast<size_t>(width) * static_cast<size_t>(height),
        0xFF000000u
    );

    core.markBootHealthy();

    nokia::NokiaFbRenderState fbState{};
    fbState.mode = 0;
    fbState.softLeft = "Go to";
    fbState.softCenter = "Menu";
    fbState.softRight = "Names";

    if (headlessCheck) {
        const bool rendered = core.uiRenderFramebuffer(
            framebuffer.data(),
            width,
            width,
            height,
            fbState
        );
        std::cout << core.telemetrySummary() << '\n';
        core.shutdownCleanly();
        return rendered ? 0 : 1;
    }

    while (g_running) {
        NokiaHalKeyEvent ev{};
        while (core.pollKey(ev)) {
            if (ev.pressed) {
                (void)core.uiHandleKey(static_cast<int32_t>(ev.code), 0);
            }
        }
        if (core.uiRenderFramebuffer(framebuffer.data(), width, width, height, fbState)) {
            if (hal.display.present_rgba != nullptr) {
                hal.display.present_rgba(hal.user_ctx, framebuffer.data(), width, height);
            }
        }
        if (hal.timer.sleep_ms != nullptr) {
            hal.timer.sleep_ms(hal.user_ctx, 16u);
        }
    }

    core.shutdownCleanly();
    return 0;
}
