#ifndef NOKIA_CHROMIUM_CONTENT_ENGINE_HPP
#define NOKIA_CHROMIUM_CONTENT_ENGINE_HPP

#include "../../include/NokiaBrowserEngine.hpp"
#include "ChromiumMemoryPolicy.hpp"

#include <unordered_map>

namespace nokia::browser {

/**
 * Chromium Content API (//content/public) backend isolated behind IBrowserEngine.
 *
 * When compiled against an external Chromium Content SDK (NOKIA_HAS_CHROMIUM_CONTENT=1),
 * routes all calls to content::WebContents, NavigationController, RenderWidgetHostView,
 * and base::MemoryPressureListener.
 *
 * When compiled without external Chromium prebuilts (standalone CMake / host test),
 * enforces identical controller state, memory policies, and switches while reporting
 * isNativeChromiumReady() == false so upper layers never falsely claim Content API execution.
 */
class ChromiumContentEngine final : public IBrowserEngine {
public:
    ChromiumContentEngine() = default;
    ~ChromiumContentEngine() override;

    [[nodiscard]] EngineBackendKind backendKind() const noexcept override;
    [[nodiscard]] std::string engineVersionString() const override;
    [[nodiscard]] bool isNativeChromiumReady() const noexcept override;

    bool initialize(
        const BrowserMemoryPolicy& memoryPolicy,
        const BrowserSecurityPolicy& securityPolicy,
        const BrowserSettingsConfig& settings
    ) override;
    void shutdown() override;

    void setViewportSize(int32_t widthPx, int32_t heightPx, float deviceScaleFactor) override;
    void applySettings(const BrowserSettingsConfig& settings) override;
    void applyMemoryPressure(MemoryPressureLevel level) override;

    bool loadUrl(int32_t tabId, const std::string& normalizedUrl) override;
    void stopLoading(int32_t tabId) override;
    void reload(int32_t tabId) override;
    bool goBack(int32_t tabId) override;
    bool goForward(int32_t tabId) override;
    void createTab(int32_t tabId) override;
    void activateTab(int32_t tabId) override;
    void closeTab(int32_t tabId) override;
    void evictBackgroundRenderers(int32_t keepTabId) override;

    void scrollBy(int32_t tabId, int32_t dxPx, int32_t dyPx) override;
    void scrollToEdge(int32_t tabId, bool bottom) override;
    void activateNode(int32_t tabId, int32_t nodeId, float normX, float normY) override;
    void setZoomPercent(int32_t tabId, int32_t zoomPercent, int32_t textScalePercent) override;
    void setAppProfile(BrowserAppProfile profile) override;

    [[nodiscard]] BrowserAppProfile appProfile() const noexcept { return appProfile_; }
    [[nodiscard]] const std::vector<std::string>& activeSwitches() const noexcept { return activeSwitches_; }

private:
    struct TabSlot {
        std::vector<std::string> history;
        size_t historyIndex = 0;
        bool rendererAlive = false;
        int32_t scrollX = 0;
        int32_t scrollY = 0;
        int32_t zoomPercent = 100;
    };

    BrowserMemoryPolicy memoryPolicy_{};
    BrowserSecurityPolicy securityPolicy_{};
    BrowserSettingsConfig settings_{};
    BrowserAppProfile appProfile_ = BrowserAppProfile::STANDARD_WEB;
    std::vector<std::string> activeSwitches_;
    std::unordered_map<int32_t, TabSlot> slots_;
    int32_t viewportW_ = 512;
    int32_t viewportH_ = 640;
    float dsf_ = 1.5f;
    bool initialized_ = false;
};

} // namespace nokia::browser

#endif // NOKIA_CHROMIUM_CONTENT_ENGINE_HPP
