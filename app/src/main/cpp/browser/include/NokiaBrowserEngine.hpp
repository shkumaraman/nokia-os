#ifndef NOKIA_BROWSER_ENGINE_HPP
#define NOKIA_BROWSER_ENGINE_HPP

#include "NokiaBrowserFocus.hpp"
#include "NokiaBrowserInput.hpp"
#include "NokiaBrowserTypes.hpp"
#include "../../hal/nokia_hal.h"

#include <cstdint>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace nokia::browser {

/**
 * Host observer receiving asynchronous navigation, frame, DOM focus/hover,
 * editable field, selection, and download events from Chromium / engine backends.
 */
class IBrowserHostObserver {
public:
    virtual ~IBrowserHostObserver() = default;

    virtual void onNavigationState(
        int32_t tabId,
        const std::string& url,
        const std::string& title,
        BrowserLoadState loadState,
        int32_t progress,
        bool tlsVerified,
        bool canGoBack,
        bool canGoForward,
        const std::string& errorText
    ) = 0;

    virtual void onFrameReady(int32_t tabId, int32_t widthPx, int32_t heightPx) = 0;
    virtual void onFocusNodesJson(int32_t tabId, const std::string& nodesJson) = 0;
    virtual void onPointerHoverJson(int32_t tabId, const std::string& hoverJson) = 0;
    virtual void onEditableActivated(
        int32_t tabId,
        const std::string& fieldLabel,
        const std::string& initialValue,
        const std::string& htmlInputType
    ) = 0;
    virtual void onSelectionRead(int32_t tabId, const std::string& selectedText) = 0;
    virtual void onDownloadRequested(
        int32_t tabId,
        const std::string& fileName,
        const std::string& url,
        const std::string& mimeType,
        int64_t totalBytes,
        const std::string& referer
    ) = 0;
};

/**
 * Abstract Browser Engine Interface.
 * Decouples Nokia Browser UI/Controller from Chromium Content API internals
 * and keeps zero Chromium symbols inside NokiaOsCore.
 */
class IBrowserEngine {
public:
    virtual ~IBrowserEngine() = default;

    [[nodiscard]] virtual EngineBackendKind backendKind() const noexcept = 0;
    [[nodiscard]] virtual std::string engineVersionString() const = 0;
    [[nodiscard]] virtual bool isNativeChromiumReady() const noexcept = 0;

    virtual void setHostObserver(IBrowserHostObserver* /* observer */) {}

    virtual bool initialize(
        const BrowserMemoryPolicy& memoryPolicy,
        const BrowserSecurityPolicy& securityPolicy,
        const BrowserSettingsConfig& settings
    ) = 0;
    virtual void shutdown() = 0;

    virtual void setViewportSize(int32_t widthPx, int32_t heightPx, float deviceScaleFactor) = 0;
    virtual void applySettings(const BrowserSettingsConfig& settings) = 0;
    virtual void applyMemoryPressure(MemoryPressureLevel level) = 0;

    virtual bool loadUrl(int32_t tabId, const std::string& normalizedUrl) = 0;
    virtual void stopLoading(int32_t tabId) = 0;
    virtual void reload(int32_t tabId) = 0;
    virtual bool goBack(int32_t tabId) = 0;
    virtual bool goForward(int32_t tabId) = 0;
    virtual void createTab(int32_t tabId) = 0;
    virtual void activateTab(int32_t tabId) = 0;
    virtual void closeTab(int32_t tabId) = 0;
    virtual void evictBackgroundRenderers(int32_t keepTabId) = 0;

    virtual void scrollBy(int32_t tabId, int32_t dxPx, int32_t dyPx) = 0;
    virtual void scrollToEdge(int32_t tabId, bool bottom) = 0;
    virtual void activateNode(int32_t tabId, int32_t nodeId, float normX, float normY) = 0;
    virtual void setZoomPercent(int32_t tabId, int32_t zoomPercent, int32_t textScalePercent) = 0;
    virtual void setAppProfile(BrowserAppProfile profile) = 0;

    // Optional OS compositor & input hooks (default no-ops for headless backends)
    virtual bool attachSurface(void* /* nativeSurface */, int32_t /* widthPx */, int32_t /* heightPx */) { return false; }
    virtual void detachSurface() {}
    virtual bool copyFrameRgba(
        uint8_t* /* dstRgba */,
        int32_t /* dstStrideBytes */,
        int32_t /* widthPx */,
        int32_t /* heightPx */
    ) { return false; }
    virtual void sendKeyEvent(int32_t /* tabId */, int32_t /* halKeyCode */, bool /* pressed */, bool /* isLongPress */) {}
    virtual void sendPointerEvent(int32_t /* tabId */, float /* normX */, float /* normY */, int32_t /* eventKind */) {}
    virtual void clearBrowsingData() {}
    virtual void scanFocusNodes(int32_t /* tabId */) {}
    virtual void inspectAtPointer(int32_t /* tabId */, float /* normX */, float /* normY */) {}
    virtual void injectText(int32_t /* tabId */, const std::string& /* text */, bool /* replaceAll */) {}
    virtual void readSelection(int32_t /* tabId */) {}
    virtual void setDownloadDirectory(const std::string& /* downloadDirPath */) {}
};

/**
 * Pure C++20 Browser Navigation, Security, Tab Lifecycle & Keypad Controller.
 * Zero dependency on Android SDK, JNI, or Kotlin.
 */
class NokiaBrowserController {
public:
    explicit NokiaBrowserController(std::unique_ptr<IBrowserEngine> engine);
    ~NokiaBrowserController();

    void setHostObserver(IBrowserHostObserver* observer);

    bool initialize(
        const BrowserMemoryPolicy& memoryPolicy,
        const BrowserSecurityPolicy& securityPolicy,
        const BrowserSettingsConfig& settings
    );

    void setViewport(int32_t widthPx, int32_t heightPx, float deviceScaleFactor);
    void updateSettings(const BrowserSettingsConfig& settings);
    void notifyMemoryPressure(MemoryPressureLevel level);
    void setAppProfile(BrowserAppProfile profile);
    [[nodiscard]] BrowserAppProfile activeAppProfile() const;

    // URL normalization & strict scheme security policy
    [[nodiscard]] std::string normalizeAddressOrSearch(const std::string& rawInput) const;
    [[nodiscard]] bool isSchemeAllowed(const std::string& url) const;

    // Navigation & multi-tab lifecycle (low-RAM single-active-renderer policy)
    bool navigate(const std::string& rawUrlOrQuery);
    bool openMailApp(const std::string& gmailUrl);
    void stop();
    void reload();
    bool back();
    bool forward();
    int32_t openNewTab(const std::string& urlOrEmpty);
    bool switchToTab(int32_t tabId);
    bool closeTab(int32_t tabId);

    // Keypad / D-pad / Focus integration via HAL key codes
    BrowserNavigationCommand handleKey(NokiaKeyCode code, bool isLongPress, int32_t repeatTicks);
    void updateFocusNodes(std::vector<BrowserFocusNode> nodes);
    [[nodiscard]] const BrowserFocusNode* currentFocusNode() const;
    [[nodiscard]] static BrowserCursorKind resolveCursorKind(
        bool isLoading,
        bool isEditable,
        bool isInteractive
    ) noexcept;

    // Independent D-pad Browser Pointer Engine (C++20)
    void setPointerMode(bool enabled);
    void setPointerSpeed(float speed);
    void resetPointer();
    void onPointerViewportScrolled();
    BrowserNavigationCommand movePointer(NokiaKeyCode code, bool isLongPress, int32_t repeatTicks);
    void updatePointerHoverFromDom(
        const std::string& tag,
        const std::string& label,
        const std::string& href,
        bool isEditable,
        bool isInteractive,
        const FocusRect& rect
    );
    [[nodiscard]] BrowserPointerState pointerState() const;

    // State & telemetry inspection
    [[nodiscard]] BrowserPageInfo activePageInfo() const;
    [[nodiscard]] std::vector<BrowserTabSummary> tabsSnapshot() const;
    [[nodiscard]] BrowserSettingsConfig currentSettings() const;
    [[nodiscard]] BrowserMemoryPolicy currentMemoryPolicy() const;
    [[nodiscard]] BrowserSecurityPolicy currentSecurityPolicy() const;
    [[nodiscard]] bool isNativeChromiumLoaded() const;
    [[nodiscard]] std::string engineSummary() const;

    // OS compositor surface, offscreen RGBA frame blit, direct input & data clear
    bool attachSurface(void* nativeSurface, int32_t widthPx, int32_t heightPx);
    void detachSurface();
    bool copyFrameRgba(uint8_t* dstRgba, int32_t dstStrideBytes, int32_t widthPx, int32_t heightPx);
    void sendKeyEvent(NokiaKeyCode code, bool pressed, bool isLongPress);
    void sendPointerEvent(float normX, float normY, int32_t eventKind);
    void scrollBy(int32_t dxPx, int32_t dyPx);
    void scrollToEdge(bool bottom);
    void activateNode(int32_t nodeId, float normX, float normY);
    void clearBrowsingData();
    void scanFocusNodes();
    void inspectAtPointer(float normX, float normY);
    void injectText(const std::string& text, bool replaceAll);
    void readSelection();
    void setDownloadDirectory(const std::string& downloadDirPath);

    void onEngineNavigationState(
        int32_t tabId,
        const std::string& url,
        const std::string& title,
        BrowserLoadState loadState,
        int32_t progress,
        bool tlsVerified,
        const std::string& errorText,
        bool canGoBack = false,
        bool canGoForward = false
    );

private:
    class EngineObserverAdapter;
    friend class EngineObserverAdapter;

    BrowserTabSummary* findTabMutable(int32_t tabId);
    void enforceLowRamTabPolicy(int32_t activeId);
    void resetPointerUnlocked();
    void updatePointerHoveredCandidateUnlocked();
    [[nodiscard]] IBrowserHostObserver* copyObserver() const noexcept;

    mutable std::mutex mutex_;
    mutable std::mutex observerMutex_;
    std::unique_ptr<IBrowserEngine> engine_;
    std::unique_ptr<EngineObserverAdapter> engineObserverAdapter_;
    IBrowserHostObserver* hostObserver_ = nullptr;
    BrowserMemoryPolicy memoryPolicy_{};
    BrowserSecurityPolicy securityPolicy_{};
    BrowserSettingsConfig settings_{};
    NokiaBrowserFocus focus_;
    BrowserPointerState pointer_{};
    std::vector<BrowserTabSummary> tabs_;
    BrowserPageInfo activePageInfo_{};
    BrowserAppProfile appProfile_ = BrowserAppProfile::STANDARD_WEB;
    int32_t activeTabId_ = 1;
    int32_t nextTabId_ = 2;
    bool initialized_ = false;
};

} // namespace nokia::browser

#endif // NOKIA_BROWSER_ENGINE_HPP
