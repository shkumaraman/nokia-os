#include "../include/NokiaBrowserEngine.hpp"

#include <algorithm>
#include <cctype>
#include <sstream>

namespace nokia::browser {

namespace {
std::string trimWhitespace(const std::string& input) {
    size_t start = 0;
    while (start < input.size() && std::isspace(static_cast<unsigned char>(input[start]))) ++start;
    size_t end = input.size();
    while (end > start && std::isspace(static_cast<unsigned char>(input[end - 1]))) --end;
    return input.substr(start, end - start);
}

std::string toLowerAscii(std::string s) {
    for (char& c : s) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return s;
}

std::string urlEncode(const std::string& query) {
    std::ostringstream out;
    for (unsigned char c : query) {
        if (std::isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~') {
            out << static_cast<char>(c);
        } else if (c == ' ') {
            out << '+';
        } else {
            static constexpr char hex[] = "0123456789ABCDEF";
            out << '%' << hex[(c >> 4) & 0xF] << hex[c & 0xF];
        }
    }
    return out.str();
}

std::string extractOrigin(const std::string& url) {
    const size_t schemeEnd = url.find("://");
    if (schemeEnd == std::string::npos) return url;
    const size_t hostStart = schemeEnd + 3;
    const size_t pathStart = url.find('/', hostStart);
    return (pathStart == std::string::npos) ? url : url.substr(0, pathStart);
}
} // namespace

class NokiaBrowserController::EngineObserverAdapter final : public IBrowserHostObserver {
public:
    explicit EngineObserverAdapter(NokiaBrowserController* owner) : owner_(owner) {}

    void onNavigationState(
        int32_t tabId,
        const std::string& url,
        const std::string& title,
        BrowserLoadState loadState,
        int32_t progress,
        bool tlsVerified,
        bool canGoBack,
        bool canGoForward,
        const std::string& errorText
    ) override {
        if (!owner_) return;
        owner_->onEngineNavigationState(
            tabId,
            url,
            title,
            loadState,
            progress,
            tlsVerified,
            errorText,
            canGoBack,
            canGoForward
        );
        if (auto* obs = owner_->copyObserver()) {
            obs->onNavigationState(tabId, url, title, loadState, progress, tlsVerified, canGoBack, canGoForward, errorText);
        }
    }

    void onFrameReady(int32_t tabId, int32_t widthPx, int32_t heightPx) override {
        if (auto* obs = owner_ ? owner_->copyObserver() : nullptr) {
            obs->onFrameReady(tabId, widthPx, heightPx);
        }
    }

    void onFocusNodesJson(int32_t tabId, const std::string& nodesJson) override {
        if (auto* obs = owner_ ? owner_->copyObserver() : nullptr) {
            obs->onFocusNodesJson(tabId, nodesJson);
        }
    }

    void onPointerHoverJson(int32_t tabId, const std::string& hoverJson) override {
        if (auto* obs = owner_ ? owner_->copyObserver() : nullptr) {
            obs->onPointerHoverJson(tabId, hoverJson);
        }
    }

    void onEditableActivated(
        int32_t tabId,
        const std::string& fieldLabel,
        const std::string& initialValue,
        const std::string& htmlInputType
    ) override {
        if (auto* obs = owner_ ? owner_->copyObserver() : nullptr) {
            obs->onEditableActivated(tabId, fieldLabel, initialValue, htmlInputType);
        }
    }

    void onSelectionRead(int32_t tabId, const std::string& selectedText) override {
        if (auto* obs = owner_ ? owner_->copyObserver() : nullptr) {
            obs->onSelectionRead(tabId, selectedText);
        }
    }

    void onDownloadRequested(
        int32_t tabId,
        const std::string& fileName,
        const std::string& url,
        const std::string& mimeType,
        int64_t totalBytes,
        const std::string& referer
    ) override {
        if (auto* obs = owner_ ? owner_->copyObserver() : nullptr) {
            obs->onDownloadRequested(tabId, fileName, url, mimeType, totalBytes, referer);
        }
    }

private:
    NokiaBrowserController* owner_;
};

NokiaBrowserController::NokiaBrowserController(std::unique_ptr<IBrowserEngine> engine)
    : engine_(std::move(engine)),
      engineObserverAdapter_(std::make_unique<EngineObserverAdapter>(this)) {
    tabs_.push_back(BrowserTabSummary{
        .tabId = 1,
        .url = "https://www.google.com",
        .title = "Google",
        .isActive = true,
        .hasLiveRenderer = false,
        .loadState = BrowserLoadState::IDLE
    });
    if (engine_) {
        engine_->setHostObserver(engineObserverAdapter_.get());
    }
}

NokiaBrowserController::~NokiaBrowserController() {
    setHostObserver(nullptr);
    if (engine_) {
        engine_->setHostObserver(nullptr);
        engine_->shutdown();
    }
}

void NokiaBrowserController::setHostObserver(IBrowserHostObserver* observer) {
    std::lock_guard<std::mutex> lock(observerMutex_);
    hostObserver_ = observer;
}

IBrowserHostObserver* NokiaBrowserController::copyObserver() const noexcept {
    std::lock_guard<std::mutex> lock(observerMutex_);
    return hostObserver_;
}

bool NokiaBrowserController::initialize(
    const BrowserMemoryPolicy& memoryPolicy,
    const BrowserSecurityPolicy& securityPolicy,
    const BrowserSettingsConfig& settings
) {
    std::lock_guard<std::mutex> lock(mutex_);
    memoryPolicy_ = memoryPolicy;
    securityPolicy_ = securityPolicy;
    settings_ = settings;

    if (memoryPolicy_.targetSystemRamMb <= 512 || settings_.lowRam512MbMode) {
        memoryPolicy_.maxActiveRenderers = 1;
        memoryPolicy_.bfCacheEntries = 0;
        memoryPolicy_.preloadPages = false;
        memoryPolicy_.purgeInactiveRenderers = true;
    }

    bool ok = true;
    if (engine_) {
        ok = engine_->initialize(memoryPolicy_, securityPolicy_, settings_);
        engine_->createTab(activeTabId_);
        engine_->activateTab(activeTabId_);
    }
    initialized_ = ok;
    return ok;
}

void NokiaBrowserController::setViewport(int32_t widthPx, int32_t heightPx, float deviceScaleFactor) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) {
        engine_->setViewportSize(std::max(128, widthPx), std::max(160, heightPx), std::max(1.0f, deviceScaleFactor));
    }
}

void NokiaBrowserController::updateSettings(const BrowserSettingsConfig& settings) {
    std::lock_guard<std::mutex> lock(mutex_);
    settings_ = settings;
    if (settings_.lowRam512MbMode) {
        memoryPolicy_.maxActiveRenderers = 1;
        memoryPolicy_.bfCacheEntries = 0;
        memoryPolicy_.preloadPages = false;
        memoryPolicy_.purgeInactiveRenderers = true;
    }
    if (engine_) {
        engine_->applySettings(settings_);
        engine_->setZoomPercent(activeTabId_, settings_.zoomPercent, settings_.textScalePercent);
    }
}

void NokiaBrowserController::notifyMemoryPressure(MemoryPressureLevel level) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!engine_) return;
    if (level == MemoryPressureLevel::CRITICAL || memoryPolicy_.purgeInactiveRenderers) {
        engine_->evictBackgroundRenderers(activeTabId_);
        for (auto& t : tabs_) {
            if (t.tabId != activeTabId_) {
                t.hasLiveRenderer = false;
            }
        }
    }
    engine_->applyMemoryPressure(level);
}

void NokiaBrowserController::setAppProfile(BrowserAppProfile profile) {
    std::lock_guard<std::mutex> lock(mutex_);
    appProfile_ = profile;
    if (engine_) {
        engine_->setAppProfile(profile);
    }
}

BrowserAppProfile NokiaBrowserController::activeAppProfile() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return appProfile_;
}

bool NokiaBrowserController::isSchemeAllowed(const std::string& url) const {
    const std::string lower = toLowerAscii(trimWhitespace(url));
    if (lower.starts_with("https://")) return true;
    if (lower.starts_with("http://")) return true;
    if (lower.starts_with("file://")) return securityPolicy_.allowFileUrls;
    if (lower.starts_with("javascript:")) return securityPolicy_.allowJavascriptUrls;
    return false;
}

std::string NokiaBrowserController::normalizeAddressOrSearch(const std::string& rawInput) const {
    const std::string trimmed = trimWhitespace(rawInput);
    if (trimmed.empty()) return settings_.homeUrl;
    const std::string lower = toLowerAscii(trimmed);

    if (lower.starts_with("https://")) return trimmed;
    if (lower.starts_with("http://")) {
        if (!securityPolicy_.requireHttpsUpgrade) return trimmed;
        if (lower.starts_with("http://localhost") || lower.starts_with("http://127.0.0.1")) {
            return trimmed;
        }
        return "https://" + trimmed.substr(7);
    }
    if (lower.find("://") != std::string::npos || lower.starts_with("javascript:") ||
        lower.starts_with("vbscript:") || lower.starts_with("data:") ||
        lower.starts_with("content:") || lower.starts_with("file:")) {
        return settings_.homeUrl;
    }

    const bool looksLikeDomain = (trimmed.find('.') != std::string::npos) && (trimmed.find(' ') == std::string::npos);
    if (looksLikeDomain) {
        return std::string(securityPolicy_.requireHttpsUpgrade ? "https://" : "http://") + trimmed;
    }
    return settings_.searchEngineTemplate + urlEncode(trimmed);
}

BrowserTabSummary* NokiaBrowserController::findTabMutable(int32_t tabId) {
    for (auto& t : tabs_) {
        if (t.tabId == tabId) return &t;
    }
    return nullptr;
}

void NokiaBrowserController::enforceLowRamTabPolicy(int32_t activeId) {
    if (!engine_) return;
    if (memoryPolicy_.purgeInactiveRenderers || memoryPolicy_.maxActiveRenderers <= 1) {
        engine_->evictBackgroundRenderers(activeId);
        for (auto& t : tabs_) {
            t.hasLiveRenderer = (t.tabId == activeId);
        }
    }
}

bool NokiaBrowserController::navigate(const std::string& rawUrlOrQuery) {
    int32_t tabId = 0;
    std::string safeUrl;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        safeUrl = normalizeAddressOrSearch(rawUrlOrQuery);
        if (!isSchemeAllowed(safeUrl)) return false;

        focus_.clear();
        resetPointerUnlocked();
        if (auto* tab = findTabMutable(activeTabId_)) {
            tab->url = safeUrl;
            tab->loadState = BrowserLoadState::LOADING;
            tab->hasLiveRenderer = true;
        }

        activePageInfo_.url = safeUrl;
        activePageInfo_.origin = extractOrigin(safeUrl);
        activePageInfo_.isHttps = toLowerAscii(safeUrl).starts_with("https://");
        activePageInfo_.tlsVerified = false;
        activePageInfo_.loadState = BrowserLoadState::LOADING;
        activePageInfo_.loadProgress = 5;
        activePageInfo_.lastError.clear();

        enforceLowRamTabPolicy(activeTabId_);
        tabId = activeTabId_;
        engine = engine_.get();
    }
    return engine ? engine->loadUrl(tabId, safeUrl) : true;
}

bool NokiaBrowserController::openMailApp(const std::string& gmailUrl) {
    int32_t tabId = 0;
    std::string safeUrl;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        appProfile_ = BrowserAppProfile::GMAIL_MAIL_APP;
        if (engine_) {
            engine_->setAppProfile(appProfile_);
        }
        const std::string raw = gmailUrl.empty() ? "https://mail.google.com/" : gmailUrl;
        safeUrl = normalizeAddressOrSearch(raw);
        if (!isSchemeAllowed(safeUrl)) return false;

        focus_.clear();
        resetPointerUnlocked();
        if (auto* tab = findTabMutable(activeTabId_)) {
            tab->url = safeUrl;
            tab->title = "Gmail";
            tab->loadState = BrowserLoadState::LOADING;
            tab->hasLiveRenderer = true;
        }

        activePageInfo_.url = safeUrl;
        activePageInfo_.title = "Gmail";
        activePageInfo_.origin = extractOrigin(safeUrl);
        activePageInfo_.isHttps = toLowerAscii(safeUrl).starts_with("https://");
        activePageInfo_.tlsVerified = false;
        activePageInfo_.loadState = BrowserLoadState::LOADING;
        activePageInfo_.loadProgress = 5;
        activePageInfo_.lastError.clear();

        enforceLowRamTabPolicy(activeTabId_);
        tabId = activeTabId_;
        engine = engine_.get();
    }
    return engine ? engine->loadUrl(tabId, safeUrl) : true;
}

BrowserCursorKind NokiaBrowserController::resolveCursorKind(
    bool isLoading,
    bool isEditable,
    bool isInteractive
) noexcept {
    if (isLoading) return BrowserCursorKind::LOADING_SPINNER;
    if (isEditable) return BrowserCursorKind::TEXT_IBEAM;
    if (isInteractive) return BrowserCursorKind::HAND_POINTER;
    return BrowserCursorKind::ARROW;
}

void NokiaBrowserController::stop() {
    int32_t tabId = 0;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        tabId = activeTabId_;
        engine = engine_.get();
        activePageInfo_.loadState = BrowserLoadState::LOADED;
        activePageInfo_.loadProgress = 100;
    }
    if (engine) engine->stopLoading(tabId);
}

void NokiaBrowserController::reload() {
    int32_t tabId = 0;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        focus_.clear();
        resetPointerUnlocked();
        activePageInfo_.loadState = BrowserLoadState::LOADING;
        activePageInfo_.loadProgress = 5;
        tabId = activeTabId_;
        engine = engine_.get();
    }
    if (engine) engine->reload(tabId);
}

bool NokiaBrowserController::back() {
    int32_t tabId = 0;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        focus_.clear();
        resetPointerUnlocked();
        tabId = activeTabId_;
        engine = engine_.get();
    }
    return engine ? engine->goBack(tabId) : false;
}

bool NokiaBrowserController::forward() {
    int32_t tabId = 0;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        focus_.clear();
        resetPointerUnlocked();
        tabId = activeTabId_;
        engine = engine_.get();
    }
    return engine ? engine->goForward(tabId) : false;
}

int32_t NokiaBrowserController::openNewTab(const std::string& urlOrEmpty) {
    int32_t newId = 0;
    std::string targetUrl;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        const int32_t maxTabs = std::clamp(memoryPolicy_.maxCachedTabs + 2, 1, 3);
        if (static_cast<int32_t>(tabs_.size()) >= maxTabs) {
            // Evict oldest inactive tab to protect 512 MB RAM
            auto it = std::find_if(tabs_.begin(), tabs_.end(), [this](const BrowserTabSummary& t) {
                return t.tabId != activeTabId_;
            });
            if (it != tabs_.end()) {
                if (engine_) engine_->closeTab(it->tabId);
                tabs_.erase(it);
            }
        }

        newId = nextTabId_++;
        targetUrl = urlOrEmpty.empty() ? settings_.homeUrl : normalizeAddressOrSearch(urlOrEmpty);
        for (auto& t : tabs_) t.isActive = false;
        tabs_.push_back(BrowserTabSummary{
            .tabId = newId,
            .url = targetUrl,
            .title = "Loading...",
            .isActive = true,
            .hasLiveRenderer = true,
            .loadState = BrowserLoadState::LOADING
        });
        activeTabId_ = newId;
        focus_.clear();
        resetPointerUnlocked();

        if (engine_) {
            engine_->createTab(newId);
            engine_->activateTab(newId);
            enforceLowRamTabPolicy(newId);
        }
        engine = engine_.get();
    }
    if (engine) engine->loadUrl(newId, targetUrl);
    return newId;
}

bool NokiaBrowserController::switchToTab(int32_t tabId) {
    std::string reloadUrl;
    IBrowserEngine* engine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        auto* target = findTabMutable(tabId);
        if (!target) return false;

        for (auto& t : tabs_) t.isActive = (t.tabId == tabId);
        activeTabId_ = tabId;
        focus_.clear();
        resetPointerUnlocked();

        activePageInfo_.url = target->url;
        activePageInfo_.title = target->title;
        activePageInfo_.origin = extractOrigin(target->url);
        activePageInfo_.isHttps = toLowerAscii(target->url).starts_with("https://");
        activePageInfo_.loadState = target->loadState;

        if (engine_) {
            engine_->activateTab(tabId);
            enforceLowRamTabPolicy(tabId);
            if (!target->hasLiveRenderer && !target->url.empty()) {
                reloadUrl = target->url;
            }
        }
        target->hasLiveRenderer = true;
        engine = engine_.get();
    }
    if (engine && !reloadUrl.empty()) {
        engine->loadUrl(tabId, reloadUrl);
    }
    return true;
}

bool NokiaBrowserController::closeTab(int32_t tabId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (tabs_.size() <= 1) return false;
    auto it = std::find_if(tabs_.begin(), tabs_.end(), [tabId](const BrowserTabSummary& t) {
        return t.tabId == tabId;
    });
    if (it == tabs_.end()) return false;

    const bool closingActive = (it->tabId == activeTabId_);
    if (engine_) engine_->closeTab(tabId);
    tabs_.erase(it);

    if (closingActive && !tabs_.empty()) {
        tabs_.back().isActive = true;
        activeTabId_ = tabs_.back().tabId;
        if (engine_) {
            engine_->activateTab(activeTabId_);
            enforceLowRamTabPolicy(activeTabId_);
        }
    }
    return true;
}

BrowserNavigationCommand NokiaBrowserController::handleKey(
    NokiaKeyCode code,
    bool isLongPress,
    int32_t repeatTicks
) {
    BrowserNavigationCommand cmd;
    int32_t goBackTabId = 0;
    IBrowserEngine* goBackEngine = nullptr;
    {
        std::lock_guard<std::mutex> lock(mutex_);
        cmd = NokiaBrowserInput::mapPageKey(code, isLongPress, repeatTicks);

        if (cmd.type == BrowserNavigationCommand::Type::FOCUS_NEXT) {
            cmd = focus_.step(cmd.direction, isLongPress, repeatTicks);
            if (engine_ && (cmd.scrollDx != 0 || cmd.scrollDy != 0)) {
                engine_->scrollBy(activeTabId_, cmd.scrollDx, cmd.scrollDy);
            }
            return cmd;
        }

        if (cmd.type == BrowserNavigationCommand::Type::ACTIVATE_FOCUSED) {
            const auto* focused = focus_.currentFocus();
            if (focused) {
                cmd.targetNodeId = focused->nodeId;
                if (engine_) {
                    engine_->activateNode(activeTabId_, focused->nodeId, focused->rect.centerX(), focused->rect.centerY());
                }
            }
            return cmd;
        }

        if (cmd.type == BrowserNavigationCommand::Type::SCROLL_BY) {
            if (engine_ && (cmd.scrollDx != 0 || cmd.scrollDy != 0)) {
                engine_->scrollBy(activeTabId_, cmd.scrollDx, cmd.scrollDy);
            }
        } else if (cmd.type == BrowserNavigationCommand::Type::SCROLL_TOP && engine_) {
            engine_->scrollToEdge(activeTabId_, false);
        } else if (cmd.type == BrowserNavigationCommand::Type::SCROLL_BOTTOM && engine_) {
            engine_->scrollToEdge(activeTabId_, true);
        } else if (cmd.type == BrowserNavigationCommand::Type::ZOOM_IN) {
            settings_.zoomPercent = std::clamp(settings_.zoomPercent + 15, 70, 200);
            if (engine_) engine_->setZoomPercent(activeTabId_, settings_.zoomPercent, settings_.textScalePercent);
        } else if (cmd.type == BrowserNavigationCommand::Type::ZOOM_OUT) {
            settings_.zoomPercent = std::clamp(settings_.zoomPercent - 15, 70, 200);
            if (engine_) engine_->setZoomPercent(activeTabId_, settings_.zoomPercent, settings_.textScalePercent);
        } else if (cmd.type == BrowserNavigationCommand::Type::GO_BACK && engine_) {
            goBackTabId = activeTabId_;
            goBackEngine = engine_.get();
        }
    }

    if (goBackEngine) {
        goBackEngine->goBack(goBackTabId);
    }
    return cmd;
}

void NokiaBrowserController::updateFocusNodes(std::vector<BrowserFocusNode> nodes) {
    std::lock_guard<std::mutex> lock(mutex_);
    focus_.setCandidates(std::move(nodes));
    if (pointer_.visible) {
        updatePointerHoveredCandidateUnlocked();
    }
}

void NokiaBrowserController::resetPointerUnlocked() {
    pointer_.normX = 0.5f;
    pointer_.normY = 0.35f;
    pointer_.hoveredNodeId = -1;
    pointer_.hoveredTag.clear();
    pointer_.hoveredLabel.clear();
    pointer_.hoveredHref.clear();
    pointer_.hoveredIsEditable = false;
    pointer_.hoveredIsInteractive = false;
    pointer_.hoveredRect = FocusRect{};
}

void NokiaBrowserController::updatePointerHoveredCandidateUnlocked() {
    const BrowserFocusNode* hit = nullptr;
    for (const auto& c : focus_.candidates()) {
        if (pointer_.normX >= c.rect.x && pointer_.normX <= c.rect.x + c.rect.w &&
            pointer_.normY >= c.rect.y && pointer_.normY <= c.rect.y + c.rect.h) {
            hit = &c;
            break;
        }
    }
    if (hit != nullptr) {
        const float cx = std::clamp(hit->rect.x, 0.0f, 1.0f);
        const float cy = std::clamp(hit->rect.y, 0.0f, 1.0f);
        const float cw = std::clamp(hit->rect.w, 0.0f, std::max(0.0f, 1.0f - cx));
        const float ch = std::clamp(hit->rect.h, 0.0f, std::max(0.0f, 1.0f - cy));
        pointer_.hoveredNodeId = hit->nodeId;
        pointer_.hoveredTag = hit->tagName;
        pointer_.hoveredLabel = hit->label;
        pointer_.hoveredHref = hit->href;
        pointer_.hoveredIsEditable = hit->isEditable;
        pointer_.hoveredIsInteractive = hit->isInteractive || hit->isEditable || !hit->tagName.empty() || !hit->label.empty() || !hit->href.empty();
        pointer_.hoveredRect = FocusRect{cx, cy, cw, ch};
        focus_.focusNodeById(hit->nodeId);
    } else {
        pointer_.hoveredNodeId = -1;
        pointer_.hoveredTag.clear();
        pointer_.hoveredLabel.clear();
        pointer_.hoveredHref.clear();
        pointer_.hoveredIsEditable = false;
        pointer_.hoveredIsInteractive = false;
        pointer_.hoveredRect = FocusRect{};
    }
}

void NokiaBrowserController::setPointerMode(bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    pointer_.visible = enabled;
    if (enabled) {
        updatePointerHoveredCandidateUnlocked();
    }
}

void NokiaBrowserController::setPointerSpeed(float speed) {
    std::lock_guard<std::mutex> lock(mutex_);
    pointer_.speed = std::clamp(speed, 0.5f, 3.0f);
}

void NokiaBrowserController::resetPointer() {
    std::lock_guard<std::mutex> lock(mutex_);
    focus_.clear();
    resetPointerUnlocked();
}

void NokiaBrowserController::onPointerViewportScrolled() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (pointer_.visible) {
        updatePointerHoveredCandidateUnlocked();
    }
}

BrowserNavigationCommand NokiaBrowserController::movePointer(
    NokiaKeyCode code,
    bool isLongPress,
    int32_t repeatTicks
) {
    std::lock_guard<std::mutex> lock(mutex_);
    const float speed = std::clamp(pointer_.speed, 0.5f, 3.0f);
    const float baseStep = 0.045f * speed;
    const float accel = isLongPress ? (1.0f + static_cast<float>(std::clamp(repeatTicks, 1, 5)) * 0.30f) : 1.0f;
    const float step = std::min(baseStep * accel, 0.18f);
    const int32_t scrollStep = std::clamp(static_cast<int32_t>(84.0f * speed * accel), 48, 280);

    float nx = pointer_.normX;
    float ny = pointer_.normY;
    int32_t scrollDx = 0;
    int32_t scrollDy = 0;

    switch (code) {
        case NOKIA_KEY_UP:
        case NOKIA_KEY_NUM_2:
            if (ny - step < 0.015f) {
                ny = 0.015f;
                scrollDy = -scrollStep;
            } else {
                ny -= step;
            }
            break;
        case NOKIA_KEY_DOWN:
        case NOKIA_KEY_NUM_8:
            if (ny + step > 0.985f) {
                ny = 0.985f;
                scrollDy = scrollStep;
            } else {
                ny += step;
            }
            break;
        case NOKIA_KEY_LEFT:
        case NOKIA_KEY_NUM_4:
            if (nx - step < 0.010f) {
                nx = 0.010f;
                scrollDx = -scrollStep;
            } else {
                nx -= step;
            }
            break;
        case NOKIA_KEY_RIGHT:
        case NOKIA_KEY_NUM_6:
            if (nx + step > 0.990f) {
                nx = 0.990f;
                scrollDx = scrollStep;
            } else {
                nx += step;
            }
            break;
        default:
            return BrowserNavigationCommand{};
    }

    pointer_.normX = std::clamp(nx, 0.005f, 0.995f);
    pointer_.normY = std::clamp(ny, 0.005f, 0.995f);
    pointer_.visible = true;
    updatePointerHoveredCandidateUnlocked();

    if (engine_ && (scrollDx != 0 || scrollDy != 0)) {
        engine_->scrollBy(activeTabId_, scrollDx, scrollDy);
    }

    BrowserNavigationCommand cmd;
    cmd.type = BrowserNavigationCommand::Type::MOVE_POINTER;
    cmd.scrollDx = scrollDx;
    cmd.scrollDy = scrollDy;
    cmd.targetNodeId = pointer_.hoveredNodeId;
    cmd.repeatMultiplier = isLongPress ? std::clamp(repeatTicks + 1, 2, 6) : 1;
    return cmd;
}

void NokiaBrowserController::updatePointerHoverFromDom(
    const std::string& tag,
    const std::string& label,
    const std::string& href,
    bool isEditable,
    bool isInteractive,
    const FocusRect& rect
) {
    std::lock_guard<std::mutex> lock(mutex_);
    const bool effectiveInteractive = isInteractive || isEditable || !tag.empty() || !label.empty() || !href.empty();
    const float cx = std::clamp(rect.x, 0.0f, 1.0f);
    const float cy = std::clamp(rect.y, 0.0f, 1.0f);
    const float cw = std::clamp(rect.w, 0.0f, std::max(0.0f, 1.0f - cx));
    const float ch = std::clamp(rect.h, 0.0f, std::max(0.0f, 1.0f - cy));
    pointer_.hoveredTag = tag;
    pointer_.hoveredLabel = label;
    pointer_.hoveredHref = href;
    pointer_.hoveredIsEditable = isEditable;
    pointer_.hoveredIsInteractive = effectiveInteractive;
    pointer_.hoveredRect = FocusRect{cx, cy, cw, ch};
}

BrowserPointerState NokiaBrowserController::pointerState() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return pointer_;
}

const BrowserFocusNode* NokiaBrowserController::currentFocusNode() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return focus_.currentFocus();
}

BrowserPageInfo NokiaBrowserController::activePageInfo() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return activePageInfo_;
}

std::vector<BrowserTabSummary> NokiaBrowserController::tabsSnapshot() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return tabs_;
}

BrowserSettingsConfig NokiaBrowserController::currentSettings() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return settings_;
}

BrowserMemoryPolicy NokiaBrowserController::currentMemoryPolicy() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return memoryPolicy_;
}

BrowserSecurityPolicy NokiaBrowserController::currentSecurityPolicy() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return securityPolicy_;
}

bool NokiaBrowserController::isNativeEngineLoaded() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return engine_ ? engine_->isNativeEngineReady() : false;
}

std::string NokiaBrowserController::engineSummary() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return engine_ ? engine_->engineVersionString() : "Unbound";
}

bool NokiaBrowserController::attachSurface(void* nativeSurface, int32_t widthPx, int32_t heightPx) {
    std::lock_guard<std::mutex> lock(mutex_);
    return engine_ ? engine_->attachSurface(nativeSurface, widthPx, heightPx) : false;
}

void NokiaBrowserController::detachSurface() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->detachSurface();
}

bool NokiaBrowserController::copyFrameRgba(
    uint8_t* dstRgba,
    int32_t dstStrideBytes,
    int32_t widthPx,
    int32_t heightPx
) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!engine_ || dstRgba == nullptr || widthPx <= 0 || heightPx <= 0 || dstStrideBytes < widthPx * 4) {
        return false;
    }
    return engine_->copyFrameRgba(dstRgba, dstStrideBytes, widthPx, heightPx);
}

void NokiaBrowserController::sendKeyEvent(NokiaKeyCode code, bool pressed, bool isLongPress) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->sendKeyEvent(activeTabId_, static_cast<int32_t>(code), pressed, isLongPress);
}

void NokiaBrowserController::sendPointerEvent(float normX, float normY, int32_t eventKind) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) {
        engine_->sendPointerEvent(
            activeTabId_,
            std::clamp(normX, 0.0f, 1.0f),
            std::clamp(normY, 0.0f, 1.0f),
            std::clamp(eventKind, 0, 2)
        );
    }
}

void NokiaBrowserController::scrollBy(int32_t dxPx, int32_t dyPx) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->scrollBy(activeTabId_, dxPx, dyPx);
}

void NokiaBrowserController::scrollToEdge(bool bottom) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->scrollToEdge(activeTabId_, bottom);
}

void NokiaBrowserController::activateNode(int32_t nodeId, float normX, float normY) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) {
        engine_->activateNode(
            activeTabId_,
            nodeId,
            std::clamp(normX, 0.0f, 1.0f),
            std::clamp(normY, 0.0f, 1.0f)
        );
    }
}

void NokiaBrowserController::clearBrowsingData() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->clearBrowsingData();
}

void NokiaBrowserController::scanFocusNodes() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->scanFocusNodes(activeTabId_);
}

void NokiaBrowserController::inspectAtPointer(float normX, float normY) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) {
        engine_->inspectAtPointer(
            activeTabId_,
            std::clamp(normX, 0.0f, 1.0f),
            std::clamp(normY, 0.0f, 1.0f)
        );
    }
}

void NokiaBrowserController::injectText(const std::string& text, bool replaceAll) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->injectText(activeTabId_, text, replaceAll);
}

void NokiaBrowserController::readSelection() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->readSelection(activeTabId_);
}

void NokiaBrowserController::setDownloadDirectory(const std::string& downloadDirPath) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (engine_) engine_->setDownloadDirectory(downloadDirPath);
}

void NokiaBrowserController::onEngineNavigationState(
    int32_t tabId,
    const std::string& url,
    const std::string& title,
    BrowserLoadState loadState,
    int32_t progress,
    bool tlsVerified,
    const std::string& errorText,
    bool canGoBack,
    bool canGoForward
) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (auto* tab = findTabMutable(tabId)) {
        if (!url.empty()) tab->url = url;
        if (!title.empty()) tab->title = title;
        tab->loadState = loadState;
    }
    if (tabId == activeTabId_) {
        if (!url.empty()) {
            activePageInfo_.url = url;
            activePageInfo_.origin = extractOrigin(url);
            activePageInfo_.isHttps = toLowerAscii(url).starts_with("https://");
        }
        if (!title.empty()) activePageInfo_.title = title;
        activePageInfo_.loadState = loadState;
        activePageInfo_.loadProgress = std::clamp(progress, 0, 100);
        activePageInfo_.tlsVerified = tlsVerified;
        activePageInfo_.canGoBack = canGoBack;
        activePageInfo_.canGoForward = canGoForward;
        activePageInfo_.lastError = errorText;
    }
}

} // namespace nokia::browser
