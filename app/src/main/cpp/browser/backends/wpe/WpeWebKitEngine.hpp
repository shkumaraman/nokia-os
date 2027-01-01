#ifndef NOKIA_WPE_WEBKIT_ENGINE_HPP
#define NOKIA_WPE_WEBKIT_ENGINE_HPP

#include "../../include/NokiaBrowserEngine.hpp"
#include "nokia_wpe_c_api.h"

#include <mutex>
#include <unordered_map>

namespace nokia::browser {

class WpeWebKitEngine final : public IBrowserEngine {
public:
    WpeWebKitEngine() = default;
    ~WpeWebKitEngine() override;

    bool attachPrebuiltApi(const NokiaWpeApiTable* api) noexcept;
    void detachPrebuiltApi() noexcept;
    void setHostCallbacks(const NokiaWpeHostCallbacksV1* callbacks) noexcept;
    void setHostObserver(IBrowserHostObserver* observer) override;
    [[nodiscard]] static bool isValidApiTable(const NokiaWpeApiTable* api) noexcept;
    [[nodiscard]] static std::vector<std::string> buildLowRamFlags(
        const BrowserMemoryPolicy& memoryPolicy,
        const BrowserSecurityPolicy& securityPolicy
    );

    [[nodiscard]] EngineBackendKind backendKind() const noexcept override;
    [[nodiscard]] std::string engineVersionString() const override;
    [[nodiscard]] bool isNativeEngineReady() const noexcept override;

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
    [[nodiscard]] const std::vector<std::string>& activeFlags() const noexcept { return activeFlags_; }

private:
    struct TabSlot {
        std::vector<std::string> history;
        size_t historyIndex = 0;
        bool rendererAlive = false;
        int32_t scrollX = 0;
        int32_t scrollY = 0;
        int32_t zoomPercent = 100;
    };

    [[nodiscard]] NokiaWpeConfigV1 buildConfigV1(const std::string& flagsCsv) const noexcept;
    [[nodiscard]] std::string joinFlagsCsv() const;
    void applyEffectiveCallbacksLocked() noexcept;

    static void cbOnNavigationState(void* userData, const NokiaWpeNavigationEventV1* event);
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

    const NokiaWpeApiTable* api_ = nullptr;
    void* apiCtx_ = nullptr;
    mutable std::mutex callbackMutex_;
    bool hasExplicitCallbacks_ = false;
    NokiaWpeHostCallbacksV1 explicitCallbacks_{};
    NokiaWpeHostCallbacksV1 bridgeCallbacks_{};
    IBrowserHostObserver* hostObserver_ = nullptr;
    BrowserMemoryPolicy memoryPolicy_{};
    BrowserSecurityPolicy securityPolicy_{};
    BrowserSettingsConfig settings_{};
    BrowserAppProfile appProfile_ = BrowserAppProfile::STANDARD_WEB;
    std::vector<std::string> activeFlags_;
    std::unordered_map<int32_t, TabSlot> slots_;
    int32_t viewportW_ = 480;
    int32_t viewportH_ = 600;
    float dsf_ = 1.0f;
    bool initialized_ = false;
};

} // namespace nokia::browser

#endif
