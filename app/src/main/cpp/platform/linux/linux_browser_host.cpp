#include "linux_browser_host.hpp"

#include "../../browser/backends/wpe/WpeWebKitEngine.hpp"
#include "../../core/NokiaOsCore.hpp"
#include "../common/WpeDynamicLoader.hpp"

#include <algorithm>

namespace nokia::linux_host {

namespace {

nokia::browser::BrowserMemoryPolicy defaultMemoryPolicyForRamMb(int32_t ramMb) noexcept {
    nokia::browser::BrowserMemoryPolicy p;
    p.targetSystemRamMb = std::max<int32_t>(256, ramMb);
    if (ramMb <= 512) {
        p.maxActiveRenderers = 1;
        p.maxCachedTabs = 1;
        p.v8HeapLimitMb = 96;
        p.decodedImageCacheMb = 16;
        p.diskCacheMb = 24;
        p.bfCacheEntries = 0;
        p.purgeInactiveRenderers = true;
    } else if (ramMb <= 1024) {
        p.maxActiveRenderers = 2;
        p.maxCachedTabs = 2;
        p.v8HeapLimitMb = 160;
        p.decodedImageCacheMb = 32;
        p.diskCacheMb = 48;
        p.bfCacheEntries = 0;
        p.purgeInactiveRenderers = true;
    } else {
        p.maxActiveRenderers = 3;
        p.maxCachedTabs = 3;
        p.v8HeapLimitMb = 256;
        p.decodedImageCacheMb = 64;
        p.diskCacheMb = 96;
        p.bfCacheEntries = 1;
        p.purgeInactiveRenderers = false;
    }
    return p;
}

} // namespace

struct LinuxBrowserHost::Impl {
    std::unique_ptr<nokia::NokiaOsCore> osCore;
    nokia::platform::WpeDynamicLoader wpeLoader;
    std::string backendName = "wpe_webkit";
    std::string loadStatus = "WPE WebKit backend not initialized";
    nokia::browser::NokiaBrowserController browser;
    bool started = false;

    std::unique_ptr<nokia::browser::IBrowserEngine> createEngine() {
        auto wpe = std::make_unique<nokia::browser::WpeWebKitEngine>();
        wpeLoader.loadAndAttach(*wpe);
        loadStatus = wpeLoader.lastStatus();
        return wpe;
    }

    nokia::NokiaOsCore& ensureOsCore() {
        if (!osCore) {
            osCore = std::make_unique<nokia::NokiaOsCore>(nokia_hal_create_platform_device());
        }
        return *osCore;
    }

    Impl() : browser(createEngine()) {}
};

LinuxBrowserHost::LinuxBrowserHost() : impl_(std::make_unique<Impl>()) {}
LinuxBrowserHost::~LinuxBrowserHost() = default;

void LinuxBrowserHost::setHostObserver(nokia::browser::IBrowserHostObserver* observer) {
    impl_->browser.setHostObserver(observer);
}

bool LinuxBrowserHost::start(int32_t targetRamMb, const std::string& initialUrl, int32_t widthPx, int32_t heightPx, float scale) {
    if (widthPx <= 0 || heightPx <= 0) {
        auto& osCore = impl_->ensureOsCore();
        osCore.initialize(0, 0, 160);
        const auto vp = osCore.currentViewport();
        widthPx = vp.physicalW;
        heightPx = vp.physicalH;
        scale = static_cast<float>(vp.densityDpi) / 160.0f;
    }
    const auto mem = defaultMemoryPolicyForRamMb(targetRamMb);
    nokia::browser::BrowserSecurityPolicy sec;
    nokia::browser::BrowserSettingsConfig cfg;
    cfg.lowRam512MbMode = (targetRamMb <= 512);

    if (!impl_->started) {
        if (!impl_->browser.initialize(mem, sec, cfg)) {
            return false;
        }
        impl_->started = true;
    }
    impl_->browser.setViewport(widthPx, heightPx, scale);
    return impl_->browser.navigate(initialUrl);
}

void LinuxBrowserHost::stop() {
    if (impl_->started) {
        impl_->browser.stop();
        impl_->browser.detachSurface();
        impl_->started = false;
    }
}

bool LinuxBrowserHost::isStarted() const noexcept {
    return impl_->started;
}

bool LinuxBrowserHost::navigate(const std::string& url) {
    return impl_->browser.navigate(url);
}

void LinuxBrowserHost::handleKeyEvent(int32_t keyCode, bool pressed, bool isLongPress) {
    impl_->browser.sendKeyEvent(static_cast<NokiaKeyCode>(keyCode), pressed, isLongPress);
    if (pressed) {
        impl_->browser.handleKey(static_cast<NokiaKeyCode>(keyCode), isLongPress, 0);
    }
}

void LinuxBrowserHost::pollHardwareKeypad() {
    auto& osCore = impl_->ensureOsCore();
    NokiaHalKeyEvent ev{};
    while (osCore.pollKey(ev)) {
        impl_->browser.sendKeyEvent(ev.code, ev.pressed, false);
        if (ev.pressed) {
            impl_->browser.handleKey(ev.code, false, 0);
        }
    }
}

bool LinuxBrowserHost::copyFrameRgba(uint8_t* dstRgba, int32_t dstStrideBytes, int32_t widthPx, int32_t heightPx) {
    return impl_->browser.copyFrameRgba(dstRgba, dstStrideBytes, widthPx, heightPx);
}

void LinuxBrowserHost::sendPointerEvent(float normX, float normY, int32_t eventKind) {
    impl_->browser.sendPointerEvent(normX, normY, eventKind);
}

void LinuxBrowserHost::scrollBy(int32_t dxPx, int32_t dyPx) {
    impl_->browser.scrollBy(dxPx, dyPx);
}

void LinuxBrowserHost::scrollToEdge(bool bottom) {
    impl_->browser.scrollToEdge(bottom);
}

void LinuxBrowserHost::activateNode(int32_t nodeId, float normX, float normY) {
    impl_->browser.activateNode(nodeId, normX, normY);
}

void LinuxBrowserHost::scanFocusNodes() {
    impl_->browser.scanFocusNodes();
}

void LinuxBrowserHost::inspectAtPointer(float normX, float normY) {
    impl_->browser.inspectAtPointer(normX, normY);
}

void LinuxBrowserHost::injectText(const std::string& text, bool replaceAll) {
    impl_->browser.injectText(text, replaceAll);
}

void LinuxBrowserHost::readSelection() {
    impl_->browser.readSelection();
}

void LinuxBrowserHost::setDownloadDirectory(const std::string& dirPath) {
    impl_->browser.setDownloadDirectory(dirPath);
}

void LinuxBrowserHost::clearBrowsingData() {
    impl_->browser.clearBrowsingData();
}

bool LinuxBrowserHost::openGmailApp(const std::string& gmailUrl) {
    return impl_->browser.openMailApp(gmailUrl);
}

nokia::browser::BrowserCursorKind LinuxBrowserHost::cursorKind(
    bool isLoading,
    bool isEditable,
    bool isInteractive
) const noexcept {
    return nokia::browser::NokiaBrowserController::resolveCursorKind(isLoading, isEditable, isInteractive);
}

bool LinuxBrowserHost::isEngineReady() const noexcept {
    return impl_->browser.isNativeEngineLoaded();
}

const std::string& LinuxBrowserHost::activeBackendName() const noexcept {
    return impl_->backendName;
}

const std::string& LinuxBrowserHost::engineLoadStatus() const noexcept {
    return impl_->loadStatus;
}

} // namespace nokia::linux_host
