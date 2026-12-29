#include "../../browser/backends/chromium/ChromiumContentEngine.hpp"
#include "../../browser/backends/chromium/ChromiumMemoryPolicy.hpp"
#include "../../browser/include/NokiaBrowserEngine.hpp"
#include "../../core/NokiaOsCore.hpp"

#include <memory>

namespace nokia::linux_host {

/**
 * Embedded Linux Browser Host linking pure C++20 NokiaOsCore + C17 Linux HAL
 * with Chromium Content API (Ozone DRM / Wayland / Framebuffer) behind IBrowserEngine.
 */
class LinuxBrowserHost {
public:
    LinuxBrowserHost()
        : osCore_(nokia_hal_create_platform_device()),
          browser_(std::make_unique<nokia::browser::ChromiumContentEngine>()) {}

    bool start(int32_t targetRamMb, const std::string& initialUrl) {
        osCore_.initialize(0, 0, 160);
        const auto vp = osCore_.currentViewport();

        auto mem = nokia::browser::ChromiumMemoryPolicy::defaultForRamMb(targetRamMb);
        nokia::browser::BrowserSecurityPolicy sec;
        nokia::browser::BrowserSettingsConfig cfg;
        cfg.lowRam512MbMode = (targetRamMb <= 512);

        if (!browser_.initialize(mem, sec, cfg)) return false;
        browser_.setViewport(vp.physicalW, vp.physicalH, static_cast<float>(vp.densityDpi) / 160.0f);
        return browser_.navigate(initialUrl);
    }

    void pollHardwareKeypad() {
        NokiaHalKeyEvent ev{};
        while (osCore_.pollKey(ev)) {
            if (ev.pressed) {
                browser_.handleKey(ev.code, false, 0);
            }
        }
    }

    bool openGmailApp(const std::string& gmailUrl = "https://mail.google.com/") {
        return browser_.openMailApp(gmailUrl);
    }

    [[nodiscard]] nokia::browser::BrowserCursorKind cursorKind(
        bool isLoading,
        bool isEditable,
        bool isInteractive
    ) const noexcept {
        (void)this;
        return nokia::browser::NokiaBrowserController::resolveCursorKind(isLoading, isEditable, isInteractive);
    }

private:
    nokia::NokiaOsCore osCore_;
    nokia::browser::NokiaBrowserController browser_;
};

} // namespace nokia::linux_host
