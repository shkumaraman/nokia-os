#ifndef NOKIA_BROWSER_TYPES_HPP
#define NOKIA_BROWSER_TYPES_HPP

#include <cstdint>
#include <string>
#include <vector>

namespace nokia::browser {

enum class EngineBackendKind : int32_t {
    UNBOUND = 0,
    CHROMIUM_CONTENT_API = 1,
    ANDROID_SYSTEM_CHROMIUM_FALLBACK = 2
};

enum class BrowserLoadState : int32_t {
    IDLE = 0,
    LOADING = 1,
    LOADED = 2,
    ERROR_NETWORK = 3,
    ERROR_TLS = 4,
    OFFLINE = 5
};

enum class MemoryPressureLevel : int32_t {
    NONE = 0,
    MODERATE = 1,
    CRITICAL = 2
};

enum class FocusDirection : int32_t {
    UP = 0,
    DOWN = 1,
    LEFT = 2,
    RIGHT = 3
};

enum class KeypadInputMode : int32_t {
    NUMERIC = 0,
    ABC_LOWER = 1,
    ABC_UPPER = 2,
    T9 = 3
};

struct FocusRect {
    float x = 0.0f;      // Normalized [0..1] viewport coordinates
    float y = 0.0f;
    float w = 0.0f;
    float h = 0.0f;

    [[nodiscard]] bool isValid() const noexcept {
        return w > 0.001f && h > 0.001f;
    }

    [[nodiscard]] float centerX() const noexcept { return x + w * 0.5f; }
    [[nodiscard]] float centerY() const noexcept { return y + h * 0.5f; }
};

struct BrowserFocusNode {
    int32_t nodeId = -1;
    std::string tagName;
    std::string label;
    std::string href;
    FocusRect rect{};
    bool isEditable = false;
    bool isInteractive = false;
};

struct BrowserMemoryPolicy {
    int32_t targetSystemRamMb = 512;
    int32_t maxActiveRenderers = 1;
    int32_t maxCachedTabs = 1;
    int32_t v8HeapLimitMb = 96;
    int32_t decodedImageCacheMb = 16;
    int32_t diskCacheMb = 24;
    int32_t bfCacheEntries = 0;       // 0 on 512 MB profile to reclaim renderer memory immediately
    bool preloadPages = false;
    bool gpuRasterization = false;
    bool purgeInactiveRenderers = true;
};

struct BrowserSecurityPolicy {
    bool requireHttpsUpgrade = true;
    bool blockMixedContent = true;
    bool allowFileUrls = false;
    bool allowJavascriptUrls = false;
    bool enforceStrictCertValidation = true;
    bool enableSiteIsolation = true;
    bool enableSafeBrowsing = true;
    bool blockThirdPartyCookies = true;
};

struct BrowserSettingsConfig {
    bool javascriptEnabled = true;
    bool imagesEnabled = true;
    bool cookiesEnabled = true;
    bool lowRam512MbMode = true;
    int32_t zoomPercent = 100;
    int32_t textScalePercent = 100;
    std::string homeUrl = "https://www.google.com";
    std::string searchEngineTemplate = "https://www.google.com/search?q=";
    std::string userAgent = "Mozilla/5.0 (Linux; Android 14; Nokia) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
};

struct BrowserPageInfo {
    std::string url;
    std::string title;
    std::string origin;
    bool isHttps = false;
    bool tlsVerified = false;
    std::string tlsSummary = "TLS 1.3";
    int32_t httpStatus = 200;
    int32_t loadProgress = 0;
    BrowserLoadState loadState = BrowserLoadState::IDLE;
    bool canGoBack = false;
    bool canGoForward = false;
    std::string lastError;
};

struct BrowserTabSummary {
    int32_t tabId = 1;
    std::string url;
    std::string title;
    bool isActive = true;
    bool hasLiveRenderer = false;
    BrowserLoadState loadState = BrowserLoadState::IDLE;
};

enum class BrowserInteractionMode : int32_t {
    PAGE_SCROLL = 0,
    POINTER = 1,
    TEXT_CARET = 2,
    TEXT_SELECTION = 3
};

enum class BrowserAppProfile : int32_t {
    STANDARD_WEB = 0,
    GMAIL_MAIL_APP = 1
};

enum class BrowserCursorKind : int32_t {
    ARROW = 0,
    HAND_POINTER = 1,
    TEXT_IBEAM = 2,
    LOADING_SPINNER = 3
};

struct BrowserPointerState {
    float normX = 0.5f;
    float normY = 0.35f;
    float speed = 1.0f;
    bool visible = false;
    int32_t hoveredNodeId = -1;
    std::string hoveredTag;
    std::string hoveredLabel;
    std::string hoveredHref;
    bool hoveredIsEditable = false;
    bool hoveredIsInteractive = false;
    FocusRect hoveredRect{};
};

struct BrowserNavigationCommand {
    enum class Type : int32_t {
        NONE = 0,
        SCROLL_BY = 1,
        FOCUS_NEXT = 2,
        ACTIVATE_FOCUSED = 3,
        OPEN_URL_BAR = 4,
        OPEN_HOME = 5,
        OPEN_BOOKMARKS = 6,
        ZOOM_IN = 7,
        ZOOM_OUT = 8,
        SCROLL_TOP = 9,
        SCROLL_BOTTOM = 10,
        GO_BACK = 11,
        OPEN_OPTIONS = 12,
        MOVE_POINTER = 13,
        OPEN_CONTEXT_MENU = 14
    };

    Type type = Type::NONE;
    int32_t scrollDx = 0;
    int32_t scrollDy = 0;
    FocusDirection direction = FocusDirection::DOWN;
    int32_t repeatMultiplier = 1;
    int32_t targetNodeId = -1;
};

} // namespace nokia::browser

#endif // NOKIA_BROWSER_TYPES_HPP
