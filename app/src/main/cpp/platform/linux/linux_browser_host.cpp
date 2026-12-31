#include "../../browser/backends/chromium/ChromiumContentEngine.hpp"
#include "../../browser/backends/chromium/ChromiumMemoryPolicy.hpp"
#include "../../browser/include/NokiaBrowserEngine.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../common/ChromiumDynamicLoader.hpp"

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
          chromiumLoader_(),
          browser_([this] {
              auto engine = std::make_unique<nokia::browser::ChromiumContentEngine>();
              chromiumLoader_.loadAndAttach(*engine);
              return engine;
          }()) {}

    void setHostObserver(nokia::browser::IBrowserHostObserver* observer) {
        browser_.setHostObserver(observer);
    }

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
            browser_.sendKeyEvent(ev.code, ev.pressed, false);
            if (ev.pressed) {
                browser_.handleKey(ev.code, false, 0);
            }
        }
    }

    bool copyFrameRgba(uint8_t* dstRgba, int32_t dstStrideBytes, int32_t widthPx, int32_t heightPx) {
        return browser_.copyFrameRgba(dstRgba, dstStrideBytes, widthPx, heightPx);
    }

    void sendPointerEvent(float normX, float normY, int32_t eventKind) {
        browser_.sendPointerEvent(normX, normY, eventKind);
    }

    void scrollBy(int32_t dxPx, int32_t dyPx) {
        browser_.scrollBy(dxPx, dyPx);
    }

    void scrollToEdge(bool bottom) {
        browser_.scrollToEdge(bottom);
    }

    void activateNode(int32_t nodeId, float normX, float normY) {
        browser_.activateNode(nodeId, normX, normY);
    }

    void scanFocusNodes() {
        browser_.scanFocusNodes();
    }

    void inspectAtPointer(float normX, float normY) {
        browser_.inspectAtPointer(normX, normY);
    }

    void injectText(const std::string& text, bool replaceAll) {
        browser_.injectText(text, replaceAll);
    }

    void readSelection() {
        browser_.readSelection();
    }

    void setDownloadDirectory(const std::string& dirPath) {
        browser_.setDownloadDirectory(dirPath);
    }

    void clearBrowsingData() {
        browser_.clearBrowsingData();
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

    [[nodiscard]] bool isChromiumReady() const noexcept {
        return browser_.isNativeChromiumLoaded();
    }

    [[nodiscard]] const std::string& chromiumLoadStatus() const noexcept {
        return chromiumLoader_.lastStatus();
    }

private:
    nokia::NokiaOsCore osCore_;
    nokia::platform::ChromiumDynamicLoader chromiumLoader_;
    nokia::browser::NokiaBrowserController browser_;
};

} // namespace nokia::linux_host
