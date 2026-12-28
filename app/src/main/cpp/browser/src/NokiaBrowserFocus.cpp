#include "../include/NokiaBrowserFocus.hpp"

#include <algorithm>
#include <cmath>
#include <limits>

namespace nokia::browser {

void NokiaBrowserFocus::setCandidates(std::vector<BrowserFocusNode> nodes) {
    nodes_ = std::move(nodes);
    if (nodes_.empty()) {
        activeNodeId_ = -1;
        return;
    }

    // 1. Preserve focus by exact nodeId if still present
    for (const auto& n : nodes_) {
        if (n.nodeId == activeNodeId_) {
            lastValidRect_ = n.rect;
            lastFocusedHref_ = n.href;
            lastFocusedLabel_ = n.label;
            return;
        }
    }

    // 2. Fallback across DOM updates: match same href + label if nodeId was regenerated
    if (!lastFocusedHref_.empty() || !lastFocusedLabel_.empty()) {
        for (const auto& n : nodes_) {
            if (!lastFocusedHref_.empty() && n.href == lastFocusedHref_) {
                activeNodeId_ = n.nodeId;
                lastValidRect_ = n.rect;
                return;
            }
            if (!lastFocusedLabel_.empty() && n.label == lastFocusedLabel_ && n.rect.isValid()) {
                activeNodeId_ = n.nodeId;
                lastValidRect_ = n.rect;
                return;
            }
        }
    }

    // 3. Fallback by nearest valid rect inside viewport
    if (lastValidRect_.isValid()) {
        float bestDist = std::numeric_limits<float>::max();
        int32_t bestId = nodes_.front().nodeId;
        for (const auto& n : nodes_) {
            if (!n.rect.isValid()) continue;
            const float dx = n.rect.centerX() - lastValidRect_.centerX();
            const float dy = n.rect.centerY() - lastValidRect_.centerY();
            const float d2 = dx * dx + dy * dy;
            if (d2 < bestDist) {
                bestDist = d2;
                bestId = n.nodeId;
            }
        }
        activeNodeId_ = bestId;
        if (const auto* f = currentFocus()) {
            lastValidRect_ = f->rect;
            lastFocusedHref_ = f->href;
            lastFocusedLabel_ = f->label;
        }
        return;
    }

    activeNodeId_ = nodes_.front().nodeId;
    lastValidRect_ = nodes_.front().rect;
    lastFocusedHref_ = nodes_.front().href;
    lastFocusedLabel_ = nodes_.front().label;
}

void NokiaBrowserFocus::clear() {
    nodes_.clear();
    activeNodeId_ = -1;
    lastValidRect_ = FocusRect{};
    lastFocusedHref_.clear();
    lastFocusedLabel_.clear();
}

const BrowserFocusNode* NokiaBrowserFocus::currentFocus() const noexcept {
    for (const auto& n : nodes_) {
        if (n.nodeId == activeNodeId_) return &n;
    }
    return nullptr;
}

bool NokiaBrowserFocus::focusNodeById(int32_t nodeId) {
    for (const auto& n : nodes_) {
        if (n.nodeId == nodeId) {
            activeNodeId_ = nodeId;
            lastValidRect_ = n.rect;
            lastFocusedHref_ = n.href;
            lastFocusedLabel_ = n.label;
            return true;
        }
    }
    return false;
}

int32_t NokiaBrowserFocus::scrollStepPx(bool isLongPress, int32_t repeatTicks) const noexcept {
    if (!isLongPress) return 96;
    const int32_t clamped = std::clamp(repeatTicks, 1, 8);
    return 96 + clamped * 44; // Progressive acceleration up to 448px per tick
}

int32_t NokiaBrowserFocus::findBestCandidate(FocusDirection dir) const {
    if (nodes_.empty()) return -1;
    const auto* cur = currentFocus();
    if (!cur) return nodes_.front().nodeId;

    const float cx = cur->rect.centerX();
    const float cy = cur->rect.centerY();

    int32_t bestId = -1;
    float bestScore = std::numeric_limits<float>::max();

    for (const auto& cand : nodes_) {
        if (cand.nodeId == cur->nodeId || !cand.rect.isValid()) continue;
        const float tx = cand.rect.centerX();
        const float ty = cand.rect.centerY();
        const float dx = tx - cx;
        const float dy = ty - cy;

        bool validDir = false;
        float primaryDist = 0.0f;
        float orthoDist = 0.0f;

        switch (dir) {
            case FocusDirection::UP:
                validDir = (dy < -0.012f);
                primaryDist = -dy;
                orthoDist = std::fabs(dx);
                break;
            case FocusDirection::DOWN:
                validDir = (dy > 0.012f);
                primaryDist = dy;
                orthoDist = std::fabs(dx);
                break;
            case FocusDirection::LEFT:
                validDir = (dx < -0.012f) || (std::fabs(dy) < 0.045f && dx < -0.004f);
                primaryDist = -dx;
                orthoDist = std::fabs(dy);
                break;
            case FocusDirection::RIGHT:
                validDir = (dx > 0.012f) || (std::fabs(dy) < 0.045f && dx > 0.004f);
                primaryDist = dx;
                orthoDist = std::fabs(dy);
                break;
        }

        if (!validDir) continue;

        // Strong preference for elements aligned in the navigation corridor and close to current focus
        const float score = primaryDist + orthoDist * 2.2f;
        if (score < bestScore) {
            bestScore = score;
            bestId = cand.nodeId;
        }
    }

    return bestId;
}

BrowserNavigationCommand NokiaBrowserFocus::step(
    FocusDirection dir,
    bool isLongPress,
    int32_t repeatTicks
) {
    BrowserNavigationCommand cmd;
    cmd.direction = dir;
    cmd.repeatMultiplier = isLongPress ? std::clamp(repeatTicks + 1, 2, 6) : 1;
    const int32_t stepPx = scrollStepPx(isLongPress, repeatTicks);

    // Long press UP/DOWN prioritizes accelerated webpage scrolling so long articles scroll smoothly
    if (isLongPress && (dir == FocusDirection::UP || dir == FocusDirection::DOWN)) {
        cmd.type = BrowserNavigationCommand::Type::SCROLL_BY;
        cmd.scrollDy = (dir == FocusDirection::UP) ? -stepPx : stepPx;
        return cmd;
    }

    const int32_t nextId = findBestCandidate(dir);
    if (nextId != -1) {
        const auto* prev = currentFocus();
        focusNodeById(nextId);
        const auto* next = currentFocus();
        // If next focusable is near edge of visible viewport, pair focus jump with scroll hint
        cmd.type = BrowserNavigationCommand::Type::FOCUS_NEXT;
        cmd.targetNodeId = nextId;
        if (next && next->rect.y > 0.84f && dir == FocusDirection::DOWN) {
            cmd.scrollDy = 72;
        } else if (next && next->rect.y < 0.14f && dir == FocusDirection::UP) {
            cmd.scrollDy = -72;
        } else if (prev && next && dir == FocusDirection::RIGHT && next->rect.x > 0.88f) {
            cmd.scrollDx = 64;
        } else if (prev && next && dir == FocusDirection::LEFT && next->rect.x < 0.12f) {
            cmd.scrollDx = -64;
        }
        return cmd;
    }

    // No focusable element further in direction -> scroll webpage cleanly
    cmd.type = BrowserNavigationCommand::Type::SCROLL_BY;
    switch (dir) {
        case FocusDirection::UP: cmd.scrollDy = -stepPx; break;
        case FocusDirection::DOWN: cmd.scrollDy = stepPx; break;
        case FocusDirection::LEFT: cmd.scrollDx = -stepPx; break;
        case FocusDirection::RIGHT: cmd.scrollDx = stepPx; break;
    }
    return cmd;
}

} // namespace nokia::browser
