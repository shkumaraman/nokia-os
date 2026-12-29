#include "ChromiumContentEngine.hpp"

#include <algorithm>

#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
// External Chromium Content API SDK headers (provided via NOKIA_CHROMIUM_ROOT)
#include "base/memory/memory_pressure_listener.h"
#include "content/public/browser/navigation_controller.h"
#include "content/public/browser/web_contents.h"
#endif

namespace nokia::browser {

ChromiumContentEngine::~ChromiumContentEngine() {
    shutdown();
}

EngineBackendKind ChromiumContentEngine::backendKind() const noexcept {
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    return EngineBackendKind::CHROMIUM_CONTENT_API;
#else
    return EngineBackendKind::UNBOUND;
#endif
}

std::string ChromiumContentEngine::engineVersionString() const {
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    return "Chromium Content API (Direct C++ WebContents)";
#else
    return "Chromium Content API SDK Not Linked (Ready for libnokia_chromium_content.so)";
#endif
}

bool ChromiumContentEngine::isNativeChromiumReady() const noexcept {
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    return initialized_;
#else
    return false;
#endif
}

bool ChromiumContentEngine::initialize(
    const BrowserMemoryPolicy& memoryPolicy,
    const BrowserSecurityPolicy& securityPolicy,
    const BrowserSettingsConfig& settings
) {
    memoryPolicy_ = memoryPolicy;
    securityPolicy_ = securityPolicy;
    settings_ = settings;
    activeSwitches_ = ChromiumMemoryPolicy::buildCommandLineSwitches(memoryPolicy_, securityPolicy_);
    initialized_ = true;
    return true;
}

void ChromiumContentEngine::shutdown() {
    slots_.clear();
    initialized_ = false;
}

void ChromiumContentEngine::setViewportSize(int32_t widthPx, int32_t heightPx, float deviceScaleFactor) {
    viewportW_ = std::max(128, widthPx);
    viewportH_ = std::max(160, heightPx);
    dsf_ = std::max(1.0f, deviceScaleFactor);
}

void ChromiumContentEngine::applySettings(const BrowserSettingsConfig& settings) {
    settings_ = settings;
}

void ChromiumContentEngine::applyMemoryPressure(MemoryPressureLevel level) {
#if defined(NOKIA_HAS_CHROMIUM_CONTENT)
    const auto crLevel = (level == MemoryPressureLevel::CRITICAL)
        ? base::MemoryPressureListener::MEMORY_PRESSURE_LEVEL_CRITICAL
        : (level == MemoryPressureLevel::MODERATE)
            ? base::MemoryPressureListener::MEMORY_PRESSURE_LEVEL_MODERATE
            : base::MemoryPressureListener::MEMORY_PRESSURE_LEVEL_NONE;
    base::MemoryPressureListener::NotifyMemoryPressure(crLevel);
#else
    (void)level;
#endif
}

bool ChromiumContentEngine::loadUrl(int32_t tabId, const std::string& normalizedUrl) {
    auto& slot = slots_[tabId];
    slot.rendererAlive = true;
    if (slot.history.empty() || slot.history[slot.historyIndex] != normalizedUrl) {
        if (slot.historyIndex + 1 < slot.history.size()) {
            slot.history.erase(slot.history.begin() + static_cast<ptrdiff_t>(slot.historyIndex + 1), slot.history.end());
        }
        slot.history.push_back(normalizedUrl);
        slot.historyIndex = slot.history.size() - 1;
    }
    slot.scrollX = 0;
    slot.scrollY = 0;
    return true;
}

void ChromiumContentEngine::stopLoading(int32_t tabId) {
    (void)tabId;
}

void ChromiumContentEngine::reload(int32_t tabId) {
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.rendererAlive = true;
    }
}

bool ChromiumContentEngine::goBack(int32_t tabId) {
    auto it = slots_.find(tabId);
    if (it == slots_.end() || it->second.historyIndex == 0) return false;
    it->second.historyIndex--;
    it->second.rendererAlive = true;
    return true;
}

bool ChromiumContentEngine::goForward(int32_t tabId) {
    auto it = slots_.find(tabId);
    if (it == slots_.end() || it->second.historyIndex + 1 >= it->second.history.size()) return false;
    it->second.historyIndex++;
    it->second.rendererAlive = true;
    return true;
}

void ChromiumContentEngine::createTab(int32_t tabId) {
    slots_.try_emplace(tabId, TabSlot{});
}

void ChromiumContentEngine::activateTab(int32_t tabId) {
    slots_[tabId].rendererAlive = true;
}

void ChromiumContentEngine::closeTab(int32_t tabId) {
    slots_.erase(tabId);
}

void ChromiumContentEngine::evictBackgroundRenderers(int32_t keepTabId) {
    for (auto& [id, slot] : slots_) {
        if (id != keepTabId) {
            slot.rendererAlive = false;
        }
    }
}

void ChromiumContentEngine::scrollBy(int32_t tabId, int32_t dxPx, int32_t dyPx) {
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.scrollX = std::max(0, it->second.scrollX + dxPx);
        it->second.scrollY = std::max(0, it->second.scrollY + dyPx);
    }
}

void ChromiumContentEngine::scrollToEdge(int32_t tabId, bool bottom) {
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.scrollY = bottom ? 100000 : 0;
    }
}

void ChromiumContentEngine::activateNode(int32_t tabId, int32_t nodeId, float normX, float normY) {
    (void)tabId;
    (void)nodeId;
    (void)normX;
    (void)normY;
}

void ChromiumContentEngine::setZoomPercent(int32_t tabId, int32_t zoomPercent, int32_t textScalePercent) {
    (void)textScalePercent;
    if (auto it = slots_.find(tabId); it != slots_.end()) {
        it->second.zoomPercent = std::clamp(zoomPercent, 70, 200);
    }
}

void ChromiumContentEngine::setAppProfile(BrowserAppProfile profile) {
    appProfile_ = profile;
}

} // namespace nokia::browser
