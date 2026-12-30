#ifndef NOKIA_BROWSER_FOCUS_HPP
#define NOKIA_BROWSER_FOCUS_HPP

#include "NokiaBrowserTypes.hpp"
#include <cstdint>
#include <vector>

namespace nokia::browser {

/**
 * Traditional Nokia 4-way D-pad Spatial Focus & Accelerated Scroll Engine.
 * Selects focusable DOM elements deterministically without touchscreen input
 * and preserves focus across dynamic DOM updates.
 */
class NokiaBrowserFocus {
public:
    void setCandidates(std::vector<BrowserFocusNode> nodes);
    void clear();

    [[nodiscard]] const BrowserFocusNode* currentFocus() const noexcept;
    [[nodiscard]] const std::vector<BrowserFocusNode>& candidates() const noexcept { return nodes_; }
    [[nodiscard]] int32_t currentNodeId() const noexcept { return activeNodeId_; }
    [[nodiscard]] size_t candidateCount() const noexcept { return nodes_.size(); }

    // Moves focus or requests directional scroll when no closer element lies in viewport band
    BrowserNavigationCommand step(FocusDirection dir, bool isLongPress, int32_t repeatTicks);

    // Selects by explicit node id (e.g. synced from Blink spatial nav)
    bool focusNodeById(int32_t nodeId);

private:
    [[nodiscard]] int32_t findBestCandidate(FocusDirection dir) const;
    [[nodiscard]] int32_t scrollStepPx(bool isLongPress, int32_t repeatTicks) const noexcept;

    std::vector<BrowserFocusNode> nodes_;
    int32_t activeNodeId_ = -1;
    FocusRect lastValidRect_{};
    std::string lastFocusedHref_;
    std::string lastFocusedLabel_;
};

} // namespace nokia::browser

#endif // NOKIA_BROWSER_FOCUS_HPP
