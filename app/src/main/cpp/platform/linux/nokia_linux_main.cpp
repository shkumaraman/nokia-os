#include "../../core/NokiaFontEngine.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../../hal/nokia_hal.h"
#include "linux_browser_host.hpp"

#include <csignal>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <iostream>
#include <string>
#include <vector>

namespace {

volatile sig_atomic_t g_running = 1;

void onSignal(int) {
    g_running = 0;
}

uint64_t monotonicNowMs(const NokiaHalDevice& hal) {
    return hal.timer.monotonic_ms ? hal.timer.monotonic_ms(hal.user_ctx) : 0ULL;
}

class CoreBrowserObserver final : public nokia::browser::IBrowserHostObserver {
public:
    explicit CoreBrowserObserver(nokia::NokiaOsCore& core) : core_(core) {}

    void onNavigationState(
        int32_t,
        const std::string& url,
        const std::string& title,
        nokia::browser::BrowserLoadState,
        int32_t progress,
        bool,
        bool,
        bool,
        const std::string&
    ) override {
        core_.osBrowserNavigationEvent(url, title, progress);
    }

    void onFrameReady(int32_t, int32_t, int32_t) override {}
    void onFocusNodesJson(int32_t, const std::string&) override {}
    void onPointerHoverJson(int32_t, const std::string&) override {}
    void onEditableActivated(int32_t, const std::string&, const std::string&, const std::string&) override {}
    void onSelectionRead(int32_t, const std::string&) override {}
    void onDownloadRequested(int32_t, const std::string&, const std::string&, const std::string&, int64_t, const std::string&) override {}

private:
    nokia::NokiaOsCore& core_;
};

} // namespace

int main(int argc, char** argv) {
    bool headlessCheck = false;
    bool recoveryBoot = false;
    std::string editPath;
    for (int i = 1; i < argc; ++i) {
        if (argv[i] != nullptr && std::strcmp(argv[i], "--headless-check") == 0) {
            headlessCheck = true;
        } else if (argv[i] != nullptr && std::strcmp(argv[i], "--recovery") == 0) {
            recoveryBoot = true;
        } else if (argv[i] != nullptr && std::strcmp(argv[i], "--edit") == 0 && i + 1 < argc && argv[i + 1] != nullptr) {
            editPath = argv[++i];
        }
    }

    std::signal(SIGINT, onSignal);
    std::signal(SIGTERM, onSignal);

    NokiaHalDevice hal = nokia_hal_create_platform_device();
    nokia::NokiaOsCore core(hal);
    core.initialize(0, 0, 240);

    const auto requestedMode = recoveryBoot ? nokia::NokiaBootMode::RECOVERY : nokia::NokiaBootMode::NORMAL;
    const auto resolvedMode = core.beginBoot(requestedMode);

    const char* envFontDir = std::getenv("NOKIA_FONT_DIR");
    const char* fontDir = (envFontDir != nullptr && envFontDir[0] != '\0')
        ? envFontDir
        : "/usr/share/fonts/nokia";
    nokia::NokiaFontEngine::instance().loadFontsFromDirectory(fontDir);

    const auto vp = core.currentViewport();
    const int32_t width = vp.physicalW > 0 ? vp.physicalW : 480;
    const int32_t height = vp.physicalH > 0 ? vp.physicalH : 600;
    std::vector<uint32_t> framebuffer(
        static_cast<size_t>(width) * static_cast<size_t>(height),
        0xFF000000u
    );

    nokia::linux_host::LinuxBrowserHost browserHost;
    CoreBrowserObserver browserObserver(core);
    browserHost.setHostObserver(&browserObserver);
    std::string activeBrowserUrl;

    if (!editPath.empty()) {
        std::string err;
        core.editorOpen(1);
        if (!core.editorLoadFile(editPath, 640, &err)) {
            std::cerr << "Failed to load image for editor: " << err << '\n';
        }
        core.uiPushScreen("image_editor", "Edit photo", "Options", "Select", "Back", 0, 0);
    }

    const bool isNormalBoot = (resolvedMode == nokia::NokiaBootMode::NORMAL || resolvedMode == nokia::NokiaBootMode::FAST_BOOT);
    uint64_t nowMs = monotonicNowMs(hal);
    core.osTick(nowMs);

    if (headlessCheck) {
        const bool rendered = core.osRenderFramebuffer(
            framebuffer.data(),
            width,
            width,
            height
        );
        if (rendered && isNormalBoot) {
            core.markBootHealthy();
        }
        std::cout << core.telemetrySummary() << '\n';
        core.shutdownCleanly();
        return rendered ? 0 : 1;
    }

    if (isNormalBoot) {
        core.markBootHealthy();
    }

    NokiaKeyCode lastPressedCode = NOKIA_KEY_NONE;
    uint64_t pressStartMs = 0;
    bool longPressFired = false;

    while (g_running) {
        nowMs = monotonicNowMs(hal);
        NokiaHalKeyEvent ev{};
        while (core.pollKey(ev)) {
            const uint64_t evMs = ev.timestamp_ms > 0 ? ev.timestamp_ms : nowMs;
            const auto surface = core.osActiveSurfaceMode();
            if (surface == NOKIA_HOST_SURFACE_BROWSER_WEBVIEW && browserHost.isStarted()) {
                if (ev.code == NOKIA_KEY_END && ev.pressed) {
                    browserHost.stop();
                    activeBrowserUrl.clear();
                    core.osOnKey(ev.code, false, 0, false, evMs);
                    continue;
                }
                if (ev.code != NOKIA_KEY_SOFT_LEFT && ev.code != NOKIA_KEY_SOFT_RIGHT) {
                    browserHost.handleKeyEvent(static_cast<int32_t>(ev.code), ev.pressed, false);
                }
            }
            if (ev.pressed) {
                if (lastPressedCode != ev.code) {
                    lastPressedCode = ev.code;
                    pressStartMs = evMs;
                    longPressFired = false;
                }
                core.osOnKey(ev.code, false, 0, false, evMs);
            } else {
                core.osOnKey(ev.code, false, 0, true, evMs);
                if (lastPressedCode == ev.code) {
                    lastPressedCode = NOKIA_KEY_NONE;
                    longPressFired = false;
                }
            }
        }

        if (lastPressedCode != NOKIA_KEY_NONE && !longPressFired && (nowMs - pressStartMs) >= 650ULL) {
            longPressFired = true;
            core.osOnKey(lastPressedCode, true, 1, false, nowMs);
        }

        core.osTick(nowMs);
        if (core.lifecycleState() == nokia::OsLifecycleState::POWER_OFF) {
            break;
        }

        const auto surface = core.osActiveSurfaceMode();
        if (surface == NOKIA_HOST_SURFACE_BROWSER_WEBVIEW) {
            const std::string targetUrl = core.osActiveSurfaceArg();
            const std::string url = targetUrl.empty() ? "https://en.m.wikipedia.org" : targetUrl;
            if (!browserHost.isStarted()) {
                const float scale = static_cast<float>(vp.densityDpi > 0 ? vp.densityDpi : 160) / 160.0f;
                if (browserHost.start(512, url, width, height, scale)) {
                    activeBrowserUrl = url;
                }
            } else if (url != activeBrowserUrl) {
                browserHost.navigate(url);
                activeBrowserUrl = url;
            }
        } else if (browserHost.isStarted()) {
            browserHost.stop();
            activeBrowserUrl.clear();
        }

        bool presented = false;
        if (surface == NOKIA_HOST_SURFACE_BROWSER_WEBVIEW && browserHost.isStarted() && browserHost.isEngineReady()) {
            const int32_t strideBytes = width * 4;
            presented = browserHost.copyFrameRgba(
                reinterpret_cast<uint8_t*>(framebuffer.data()),
                strideBytes,
                width,
                height
            );
        }
        if (!presented) {
            presented = core.osRenderFramebuffer(
                framebuffer.data(),
                width,
                width,
                height
            );
        }
        if (presented && hal.display.present_rgba != nullptr) {
            hal.display.present_rgba(hal.user_ctx, framebuffer.data(), width, height);
        }
        if (hal.timer.sleep_ms != nullptr) {
            hal.timer.sleep_ms(hal.user_ctx, 16u);
        }
    }

    browserHost.stop();
    core.shutdownCleanly();
    return 0;
}
