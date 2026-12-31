#ifndef NOKIA_CHROMIUM_CONTENT_ENGINE_HPP
#define NOKIA_CHROMIUM_CONTENT_ENGINE_HPP

#include "../../include/NokiaBrowserEngine.hpp"
#include "ChromiumMemoryPolicy.hpp"
#include "nokia_chromium_c_api.h"

#include <unordered_map>

namespace nokia::browser {

/**
 * Chromium Content API / Prebuilt CEF backend isolated behind IBrowserEngine.
 *
 * Supports two real integration paths:
 * 1) Prebuilt C ABI wrapper (`nokia_chromium_c_api.h`) attached via attachPrebuiltApi()
 *    — lets Android/Linux ship a ~100-300 MB prebuilt Chromium/CEF library with no 100+ GB
 *    Chromium source checkout inside this repository.
 * 2) Direct //content/public headers when compiled with NOKIA_HAS_CHROMIUM_CONTENT=1.
 *
 * When neither real engine is bound, enforces controller state, memory policies, and
 * command-line switches while reporting isNativeChromiumReady() == false honestly.
 */
class ChromiumContentEngine final : public IBrowserEngine {
public:
    ChromiumContentEngine() = default;
    ~ChromiumContentEngine() override;

    /**
     * Validates and binds a versioned prebuilt Chromium/CEF C ABI table.
     * Returns false without modifying state if abi_version, struct_size, or required
     * lifecycle callbacks are invalid.
     */
    bool attachPrebuiltApi(const NokiaChromiumApiTable* api) noexcept;
    void detachPrebuiltApi() noexcept;
    void setHostCallbacks(const NokiaChromiumHostCallbacksV1* callbacks) noexcept;
    void setHostObserver(IBrowserHostObserver* observer) override;
    [[nodiscard]] static bool isValidApiTable(const NokiaChromiumApiTable* api) noexcept;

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
    bool attachSurface(void* nativeSurface, int32_t widthPx, int32_t heightPx) override;
    void detachSurface() override;
    bool copyFrameRgba(uint8_t* dstRgba, int32_t dstStrideBytes, int32_t widthPx, int32_t heightPx) override;
    void sendKeyEvent(int32_t tabId, int32_t halKeyCode, bool pressed, bool isLongPress) override;
    void sendPointerEvent(int32_t tabId, float normX, float normY, int32_t eventKind) override;
    void clearBrowsingData() override;
    void scanFocusNodes(int32_t tabId) override;
    void inspectAtPointer(int32_t tabId, float normX, float normY) override;
    void injectText(int32_t tabId, const std::string& text, bool replaceAll) override;
    void readSelection(int32_t tabId) override;
    void setDownloadDirectory(const std::string& downloadDirPath) override;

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

    [[nodiscard]] NokiaChromiumConfigV1 buildConfigV1(const std::string& switchesCsv) const noexcept;
    [[nodiscard]] std::string joinSwitchesCsv() const;
    void applyEffectiveCallbacksLocked() noexcept;

    static void cbOnNavigationState(void* userData, const NokiaChromiumNavigationEventV1* event);
    static void cbOnFrameReady(void* userData, int32_t tabId, int32_t widthPx, int32_t heightPx);
    static void cbOnFocusNodesJson(void* userData, int32_t tabId, const char* nodesJson);
    static void cbOnPointerHoverJson(void* userData, int32_t tabId, const char* hoverJson);
    static void cbOnEditableActivated(
        void* userData,
        int32_t tabId,
        const char* fieldLabel,
        const char* initialValue,
        const char* htmlInputType
    );
    static void cbOnSelectionRead(void* userData, int32_t tabId, const char* selectedText);
    static void cbOnDownloadRequested(
        void* userData,
        int32_t tabId,
        const char* fileName,
        const char* url,
        const char* mimeType,
        int64_t totalBytes,
        const char* referer
    );

    const NokiaChromiumApiTable* api_ = nullptr;
    void* apiCtx_ = nullptr;
    mutable std::mutex callbackMutex_;
    bool hasExplicitCallbacks_ = false;
    NokiaChromiumHostCallbacksV1 explicitCallbacks_{};
    NokiaChromiumHostCallbacksV1 bridgeCallbacks_{};
    IBrowserHostObserver* hostObserver_ = nullptr;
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
