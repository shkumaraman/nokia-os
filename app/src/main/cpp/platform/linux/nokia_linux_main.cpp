#include "../../core/NokiaFontEngine.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../../hal/nokia_hal.h"

#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <iostream>
#include <string>
#include <vector>

namespace {

volatile sig_atomic_t g_running = 1;

void onSignal(int) {
    g_running = 0;
}

void syncLinuxFbState(
    const NokiaHalDevice& hal,
    const nokia::NokiaOsCore& core,
    nokia::NokiaFbRenderState& fbState
) {
    if (hal.power.get_battery_percent != nullptr) {
        fbState.batteryPercent = static_cast<int32_t>(hal.power.get_battery_percent(hal.user_ctx));
    }
    if (hal.power.is_charging != nullptr) {
        fbState.charging = hal.power.is_charging(hal.user_ctx);
    }
    fbState.torchOn = core.isTorchOn();

    const std::time_t nowSec = std::time(nullptr);
    std::tm tmLocal{};
    if (localtime_r(&nowSec, &tmLocal) != nullptr) {
        char buf[16];
        std::snprintf(buf, sizeof(buf), "%02d:%02d", tmLocal.tm_hour, tmLocal.tm_min);
        fbState.clockText = buf;
        std::snprintf(
            buf,
            sizeof(buf),
            "%02d.%02d.%04d",
            tmLocal.tm_mday,
            tmLocal.tm_mon + 1,
            tmLocal.tm_year + 1900
        );
        fbState.dateText = buf;
    }
    const std::string route = core.uiCurrentRoute();
    if (route == "image_editor") {
        fbState.mode = 3;
        fbState.heroStatus = "IMAGE_EDITOR";
    } else {
        fbState.mode = 0; // Keep softkeys empty so NokiaUiEngine::currentSoftkeys() controls every screen
        fbState.heroStatus.clear();
    }
}

void dispatchUiAction(
    nokia::NokiaOsCore& core,
    int32_t halKeyCode,
    const nokia::NokiaUiActionResult& act
) {
    using nokia::NokiaUiActionType;
    using nokia::NokiaUiEngine;
    switch (act.type) {
        case NokiaUiActionType::OPEN_MAIN_MENU:
            core.uiPushScreen("main_menu", "Menu", "Options", "Select", "Back",
                              NokiaUiEngine::mainMenuItemCount(), 0);
            break;
        case NokiaUiActionType::ACTIVATE:
            if (core.uiCurrentRoute() == "standby" && halKeyCode == NOKIA_KEY_SOFT_LEFT) {
                core.uiPushScreen("go_to_shortcuts", "Go to", "Select", "Open", "Back",
                                  NokiaUiEngine::shortcutsItemCount(), 0);
            } else if (core.uiCurrentRoute() == "standby" && halKeyCode == NOKIA_KEY_SOFT_RIGHT) {
                core.uiPushScreen("contacts_list", "Contacts", "Options", "View", "Back", 0, 0);
            } else if (!act.targetRoute.empty()) {
                core.uiPushScreen(act.targetRoute, "", "Options", "Open", "Back", 0, 0);
            }
            break;
        case NokiaUiActionType::NAVIGATE_SETTINGS_ITEM:
        case NokiaUiActionType::NAVIGATE_MESSAGING_ITEM:
        case NokiaUiActionType::NAVIGATE_CALL_REGISTER_ITEM:
        case NokiaUiActionType::NAVIGATE_MEDIA_ITEM:
        case NokiaUiActionType::NAVIGATE_ORGANISER_ITEM:
        case NokiaUiActionType::NAVIGATE_WEB_ITEM:
            if (!act.targetRoute.empty()) {
                core.uiPushScreen(act.targetRoute, "", "Options", "Open", "Back", 0, 0);
            }
            break;
        case NokiaUiActionType::ACTIVATE_SHORTCUT:
            if (!act.targetRoute.empty()) {
                if (act.targetRoute == "image_editor") {
                    core.editorOpen(0);
                }
                core.uiPushScreen(act.targetRoute, "", "Options", "Open", "Back", 0, 0);
            }
            break;
        default:
            break;
    }
}

} // namespace

int main(int argc, char** argv) {
    bool headlessCheck = false;
    std::string editPath;
    for (int i = 1; i < argc; ++i) {
        if (argv[i] != nullptr && std::strcmp(argv[i], "--headless-check") == 0) {
            headlessCheck = true;
        } else if (argv[i] != nullptr && std::strcmp(argv[i], "--edit") == 0 && i + 1 < argc && argv[i + 1] != nullptr) {
            editPath = argv[++i];
        }
    }

    std::signal(SIGINT, onSignal);
    std::signal(SIGTERM, onSignal);

    NokiaHalDevice hal = nokia_hal_create_platform_device();
    nokia::NokiaOsCore core(hal);
    core.beginBoot(nokia::NokiaBootMode::NORMAL);
    core.initialize(0, 0, 240);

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

    core.markBootHealthy();

    if (!editPath.empty()) {
        std::string err;
        core.editorOpen(1);
        if (!core.editorLoadFile(editPath, 640, &err)) {
            std::cerr << "Failed to load image for editor: " << err << '\n';
        }
        core.uiPushScreen("image_editor", "Edit photo", "Options", "Select", "Back", 0, 0);
    }

    nokia::NokiaFbRenderState fbState{};
    fbState.mode = 0; // Keep softkeys empty so NokiaUiEngine::currentSoftkeys() controls every screen
    syncLinuxFbState(hal, core, fbState);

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
                const std::string curRoute = core.uiCurrentRoute();
                if (curRoute == "image_editor") {
                    const auto res = core.editorHandleKey(ev.code, false, 0);
                    if (res == nokia::PhotoEditorKeyResult::EXIT_CLEAN ||
                        res == nokia::PhotoEditorKeyResult::CONFIRM_DISCARD_EXIT) {
                        core.editorClearSource();
                        (void)core.uiPopBack();
                    }
                } else if (curRoute == "standby" && ev.code == NOKIA_KEY_UP) {
                    (void)core.handleStandbyKey(NOKIA_KEY_UP, true);
                } else {
                    const auto act = core.uiHandleKey(static_cast<int32_t>(ev.code), core.uiCurrentItemCount());
                    dispatchUiAction(core, static_cast<int32_t>(ev.code), act);
                }
            }
        }
        syncLinuxFbState(hal, core, fbState);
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
