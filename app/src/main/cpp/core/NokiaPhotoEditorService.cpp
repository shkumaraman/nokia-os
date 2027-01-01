#include "NokiaPhotoEditorService.hpp"
#include <algorithm>
#include <cmath>
#include <cstring>

namespace nokia {

namespace {

inline int32_t normalizeRotation(int32_t deg) noexcept {
    return ((deg % 360) + 360) % 360;
}

inline std::string trimAndCapUtf8(const std::string& raw, size_t maxChars) {
    size_t start = 0;
    while (start < raw.size() && (raw[start] == ' ' || raw[start] == '\t' || raw[start] == '\n' || raw[start] == '\r')) {
        ++start;
    }
    size_t end = raw.size();
    while (end > start && (raw[end - 1] == ' ' || raw[end - 1] == '\t' || raw[end - 1] == '\n' || raw[end - 1] == '\r')) {
        --end;
    }
    if (start >= end) return {};
    std::string out;
    out.reserve(std::min(end - start, maxChars * 4));
    size_t chars = 0;
    size_t i = start;
    while (i < end && chars < maxChars) {
        const unsigned char c = static_cast<unsigned char>(raw[i]);
        size_t len = 1;
        if ((c & 0xE0u) == 0xC0u) len = 2;
        else if ((c & 0xF0u) == 0xE0u) len = 3;
        else if ((c & 0xF8u) == 0xF0u) len = 4;
        if (i + len > end) break;
        out.append(raw, i, len);
        i += len;
        ++chars;
    }
    return out;
}

inline uint8_t clampByte(int32_t v) noexcept {
    return static_cast<uint8_t>(v < 0 ? 0 : (v > 255 ? 255 : v));
}

} // namespace

void NokiaPhotoEditorService::open(int64_t fileId) {
    state_ = NokiaPhotoEditState{};
    state_.fileId = fileId;
}

void NokiaPhotoEditorService::clearSourcePixels() {
    sourcePixels_.clear();
    srcW_ = 0;
    srcH_ = 0;
}

void NokiaPhotoEditorService::setSourcePixels(
    const uint32_t* rgbaPixels,
    int32_t stridePx,
    int32_t width,
    int32_t height
) {
    if (rgbaPixels == nullptr || width <= 0 || height <= 0 || stridePx < width) {
        clearSourcePixels();
        return;
    }
    sourcePixels_.resize(static_cast<size_t>(width) * static_cast<size_t>(height));
    for (int32_t y = 0; y < height; ++y) {
        std::memcpy(
            sourcePixels_.data() + static_cast<size_t>(y) * static_cast<size_t>(width),
            rgbaPixels + static_cast<size_t>(y) * static_cast<size_t>(stridePx),
            static_cast<size_t>(width) * sizeof(uint32_t)
        );
    }
    srcW_ = width;
    srcH_ = height;
}

void NokiaPhotoEditorService::pushUndoSnapshot(const NokiaPhotoEditSnapshot& snap) {
    state_.undoStack.push_back(snap);
    if (state_.undoStack.size() > kMaxUndoDepth) {
        state_.undoStack.erase(
            state_.undoStack.begin(),
            state_.undoStack.begin() + static_cast<std::ptrdiff_t>(state_.undoStack.size() - kMaxUndoDepth)
        );
    }
}

void NokiaPhotoEditorService::applySnapshot(const NokiaPhotoEditSnapshot& snap) {
    state_.rotationDeg = snap.rotationDeg;
    state_.flipH = snap.flipH;
    state_.flipV = snap.flipV;
    state_.filter = snap.filter;
    state_.brightness = snap.brightness;
    state_.overlayText = snap.overlayText;
    state_.textColor = snap.textColor;
    state_.textStyle = snap.textStyle;
    state_.textX = snap.textX;
    state_.textY = snap.textY;
    state_.hasCustomTextPos = snap.hasCustomTextPos;
}

void NokiaPhotoEditorService::clampTextCenter(
    float& x,
    float& y,
    float halfBoxWFrac,
    float halfBoxHFrac
) noexcept {
    const float hw = std::clamp(halfBoxWFrac, 0.0f, 0.5f);
    const float hh = std::clamp(halfBoxHFrac, 0.0f, 0.5f);
    x = (hw >= 0.5f) ? 0.5f : std::clamp(x, hw, 1.0f - hw);
    y = (hh >= 0.5f) ? 0.5f : std::clamp(y, hh, 1.0f - hh);
}

float NokiaPhotoEditorService::moveStepPx(int32_t repeatCount) noexcept {
    if (repeatCount <= 0) return 4.0f;
    if (repeatCount < 4) return 8.0f;
    if (repeatCount < 8) return 12.0f;
    return 16.0f;
}

void NokiaPhotoEditorService::enterMode(PhotoEditorMode mode) {
    if (mode == PhotoEditorMode::TOOLS) {
        state_.activeMode = PhotoEditorMode::TOOLS;
        state_.hasModeEntry = false;
        state_.hasStyleEntry = false;
        return;
    }
    if (mode == PhotoEditorMode::TEXT_STYLE) {
        state_.styleEntrySnapshot = state_.snapshot();
        state_.hasStyleEntry = true;
        state_.styleReturnMode = (state_.activeMode == PhotoEditorMode::MOVE_TEXT)
            ? PhotoEditorMode::MOVE_TEXT
            : PhotoEditorMode::TOOLS;
        state_.styleRowFocus = 0;
        state_.activeMode = PhotoEditorMode::TEXT_STYLE;
        return;
    }
    state_.modeEntrySnapshot = state_.snapshot();
    state_.hasModeEntry = true;
    state_.hasStyleEntry = false;
    state_.activeMode = mode;
}

void NokiaPhotoEditorService::applyActiveMode() {
    if (state_.activeMode == PhotoEditorMode::TOOLS) return;
    if (state_.activeMode == PhotoEditorMode::TEXT_STYLE) {
        if (state_.styleReturnMode == PhotoEditorMode::TOOLS &&
            state_.hasStyleEntry &&
            state_.styleEntrySnapshot != state_.snapshot()) {
            pushUndoSnapshot(state_.styleEntrySnapshot);
        }
        state_.activeMode = state_.styleReturnMode;
        state_.hasStyleEntry = false;
        return;
    }
    if (state_.hasModeEntry && state_.modeEntrySnapshot != state_.snapshot()) {
        pushUndoSnapshot(state_.modeEntrySnapshot);
    }
    state_.activeMode = PhotoEditorMode::TOOLS;
    state_.hasModeEntry = false;
    state_.hasStyleEntry = false;
}

void NokiaPhotoEditorService::discardActiveMode() {
    if (state_.activeMode == PhotoEditorMode::TOOLS) return;
    if (state_.activeMode == PhotoEditorMode::TEXT_STYLE) {
        if (state_.hasStyleEntry) {
            applySnapshot(state_.styleEntrySnapshot);
        }
        state_.activeMode = state_.styleReturnMode;
        state_.hasStyleEntry = false;
        return;
    }
    if (state_.hasModeEntry) {
        applySnapshot(state_.modeEntrySnapshot);
    }
    state_.activeMode = PhotoEditorMode::TOOLS;
    state_.hasModeEntry = false;
    state_.hasStyleEntry = false;
}

void NokiaPhotoEditorService::setOverlayTextAndEnterMove(const std::string& rawText) {
    const std::string cleaned = trimAndCapUtf8(rawText, 80);
    if (cleaned.empty()) {
        clearText();
        return;
    }
    const NokiaPhotoEditSnapshot entry = state_.snapshot();
    const bool isNew = state_.overlayText.empty();
    state_.overlayText = cleaned;
    if (isNew) {
        state_.textX = 0.5f;
        state_.textY = 0.5f;
    }
    state_.hasCustomTextPos = true;
    state_.modeEntrySnapshot = entry;
    state_.hasModeEntry = true;
    state_.hasStyleEntry = false;
    state_.activeMode = PhotoEditorMode::MOVE_TEXT;
}

void NokiaPhotoEditorService::clearText() {
    if (state_.overlayText.empty()) {
        state_.activeMode = PhotoEditorMode::TOOLS;
        state_.hasModeEntry = false;
        return;
    }
    pushUndoSnapshot(state_.snapshot());
    state_.overlayText.clear();
    state_.hasCustomTextPos = false;
    state_.textX = 0.5f;
    state_.textY = 0.84f;
    state_.activeMode = PhotoEditorMode::TOOLS;
    state_.hasModeEntry = false;
    state_.hasStyleEntry = false;
}

void NokiaPhotoEditorService::undo() {
    if (state_.undoStack.empty()) return;
    const NokiaPhotoEditSnapshot prev = state_.undoStack.back();
    state_.undoStack.pop_back();
    applySnapshot(prev);
    state_.activeMode = PhotoEditorMode::TOOLS;
    state_.hasModeEntry = false;
    state_.hasStyleEntry = false;
}

void NokiaPhotoEditorService::resetAll() {
    if (!state_.hasChanges()) return;
    pushUndoSnapshot(state_.snapshot());
    state_.rotationDeg = 0;
    state_.flipH = false;
    state_.flipV = false;
    state_.filter = PhotoEditorFilter::NORMAL;
    state_.brightness = 0;
    state_.overlayText.clear();
    state_.textColor = PhotoEditorTextColor::WHITE;
    state_.textStyle = PhotoEditorTextStyle::OUTLINE;
    state_.textX = 0.5f;
    state_.textY = 0.84f;
    state_.hasCustomTextPos = false;
    state_.activeMode = PhotoEditorMode::TOOLS;
    state_.hasModeEntry = false;
    state_.hasStyleEntry = false;
}

void NokiaPhotoEditorService::resetRotation() {
    if (state_.rotationDeg == 0) return;
    pushUndoSnapshot(state_.snapshot());
    state_.rotationDeg = 0;
}

void NokiaPhotoEditorService::moveTool(int32_t delta) {
    constexpr int32_t kCount = static_cast<int32_t>(PhotoEditorTool::COUNT);
    state_.activeToolIndex = ((state_.activeToolIndex + delta) % kCount + kCount) % kCount;
}

void NokiaPhotoEditorService::nudgeText(float dxPx, float dyPx) {
    const float w = std::max(1.0f, state_.previewPhotoW);
    const float h = std::max(1.0f, state_.previewPhotoH);
    float nx = state_.textX + (dxPx / w);
    float ny = state_.textY + (dyPx / h);
    clampTextCenter(nx, ny, state_.textHalfWFrac, state_.textHalfHFrac);
    state_.textX = nx;
    state_.textY = ny;
    state_.hasCustomTextPos = true;
}

void NokiaPhotoEditorService::setTextStyle(PhotoEditorTextStyle style) {
    state_.textStyle = style;
}

void NokiaPhotoEditorService::setTextColor(PhotoEditorTextColor color) {
    state_.textColor = color;
}

void NokiaPhotoEditorService::stepStyleRow(int32_t delta) {
    state_.styleRowFocus = ((state_.styleRowFocus + delta) % 2 + 2) % 2;
}

void NokiaPhotoEditorService::stepStyleOption(int32_t delta) {
    if (state_.styleRowFocus == 0) {
        constexpr int32_t kCount = static_cast<int32_t>(PhotoEditorTextStyle::COUNT);
        const int32_t cur = static_cast<int32_t>(state_.textStyle);
        state_.textStyle = static_cast<PhotoEditorTextStyle>(((cur + delta) % kCount + kCount) % kCount);
    } else {
        constexpr int32_t kCount = static_cast<int32_t>(PhotoEditorTextColor::COUNT);
        const int32_t cur = static_cast<int32_t>(state_.textColor);
        state_.textColor = static_cast<PhotoEditorTextColor>(((cur + delta) % kCount + kCount) % kCount);
    }
}

void NokiaPhotoEditorService::setBrightness(int32_t value) {
    state_.brightness = std::clamp(value, kMinBrightness, kMaxBrightness);
}

void NokiaPhotoEditorService::adjustBrightness(int32_t delta) {
    state_.brightness = std::clamp(state_.brightness + delta, kMinBrightness, kMaxBrightness);
}

void NokiaPhotoEditorService::setFilter(PhotoEditorFilter filter) {
    state_.filter = filter;
}

void NokiaPhotoEditorService::stepFilter(int32_t delta) {
    constexpr int32_t kCount = static_cast<int32_t>(PhotoEditorFilter::COUNT);
    const int32_t cur = static_cast<int32_t>(state_.filter);
    state_.filter = static_cast<PhotoEditorFilter>(((cur + delta) % kCount + kCount) % kCount);
}

void NokiaPhotoEditorService::rotateDraftBy(int32_t deltaDeg) {
    state_.rotationDeg = normalizeRotation(state_.rotationDeg + deltaDeg);
    state_.rotateFocusIdx = (deltaDeg < 0) ? 0 : 1;
}

void NokiaPhotoEditorService::toggleDraftFlip(bool horizontal) {
    if (horizontal) {
        state_.flipH = !state_.flipH;
        state_.flipFocusIdx = 0;
    } else {
        state_.flipV = !state_.flipV;
        state_.flipFocusIdx = 1;
    }
}

void NokiaPhotoEditorService::updatePreviewMetrics(
    float photoW,
    float photoH,
    float halfWFrac,
    float halfHFrac
) const noexcept {
    if (photoW > 1.0f) state_.previewPhotoW = photoW;
    if (photoH > 1.0f) state_.previewPhotoH = photoH;
    state_.textHalfWFrac = std::clamp(halfWFrac, 0.0f, 0.48f);
    state_.textHalfHFrac = std::clamp(halfHFrac, 0.0f, 0.48f);
}

PhotoEditorKeyResult NokiaPhotoEditorService::handleKey(
    NokiaKeyCode code,
    bool isLongPress,
    int32_t repeatCount
) {
    const auto mode = state_.activeMode;

    if (isLongPress) {
        switch (mode) {
            case PhotoEditorMode::MOVE_TEXT: {
                const float step = moveStepPx(repeatCount);
                if (code == NOKIA_KEY_UP) { nudgeText(0.0f, -step); return PhotoEditorKeyResult::REDRAW; }
                if (code == NOKIA_KEY_DOWN) { nudgeText(0.0f, step); return PhotoEditorKeyResult::REDRAW; }
                if (code == NOKIA_KEY_LEFT) { nudgeText(-step, 0.0f); return PhotoEditorKeyResult::REDRAW; }
                if (code == NOKIA_KEY_RIGHT) { nudgeText(step, 0.0f); return PhotoEditorKeyResult::REDRAW; }
                return PhotoEditorKeyResult::NONE;
            }
            case PhotoEditorMode::BRIGHTNESS: {
                const int32_t step = (repeatCount >= 4) ? (kBrightnessStep * 2) : kBrightnessStep;
                if (code == NOKIA_KEY_LEFT) { adjustBrightness(-step); return PhotoEditorKeyResult::REDRAW; }
                if (code == NOKIA_KEY_RIGHT) { adjustBrightness(step); return PhotoEditorKeyResult::REDRAW; }
                return PhotoEditorKeyResult::NONE;
            }
            default:
                return PhotoEditorKeyResult::NONE;
        }
    }

    if (code == NOKIA_KEY_SOFT_RIGHT) {
        if (mode != PhotoEditorMode::TOOLS) {
            discardActiveMode();
            return PhotoEditorKeyResult::TOAST_DISCARDED;
        }
        return state_.hasChanges()
            ? PhotoEditorKeyResult::CONFIRM_DISCARD_EXIT
            : PhotoEditorKeyResult::EXIT_CLEAN;
    }

    if (code == NOKIA_KEY_SOFT_LEFT) {
        if (mode == PhotoEditorMode::TOOLS) {
            return PhotoEditorKeyResult::OPEN_OPTIONS;
        }
        if (mode == PhotoEditorMode::MOVE_TEXT) {
            enterMode(PhotoEditorMode::TEXT_STYLE);
            return PhotoEditorKeyResult::REDRAW;
        }
        return PhotoEditorKeyResult::NONE;
    }

    if (code == NOKIA_KEY_SELECT) {
        if (mode == PhotoEditorMode::TOOLS) {
            switch (static_cast<PhotoEditorTool>(state_.activeToolIndex)) {
                case PhotoEditorTool::TEXT: return PhotoEditorKeyResult::OPEN_TEXT_DIALOG;
                case PhotoEditorTool::BRIGHTNESS: enterMode(PhotoEditorMode::BRIGHTNESS); return PhotoEditorKeyResult::REDRAW;
                case PhotoEditorTool::FILTER: enterMode(PhotoEditorMode::FILTER); return PhotoEditorKeyResult::REDRAW;
                case PhotoEditorTool::ROTATE: enterMode(PhotoEditorMode::ROTATE); return PhotoEditorKeyResult::REDRAW;
                case PhotoEditorTool::FLIP: enterMode(PhotoEditorMode::FLIP); return PhotoEditorKeyResult::REDRAW;
                default: return PhotoEditorKeyResult::NONE;
            }
        }
        applyActiveMode();
        return PhotoEditorKeyResult::TOAST_APPLIED;
    }

    switch (mode) {
        case PhotoEditorMode::TOOLS:
            if (code == NOKIA_KEY_LEFT) { moveTool(-1); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_RIGHT) { moveTool(1); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_STAR) { undo(); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_HASH) { resetRotation(); return PhotoEditorKeyResult::REDRAW; }
            return PhotoEditorKeyResult::NONE;

        case PhotoEditorMode::MOVE_TEXT:
            if (code == NOKIA_KEY_UP) { nudgeText(0.0f, -4.0f); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_DOWN) { nudgeText(0.0f, 4.0f); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_LEFT) { nudgeText(-4.0f, 0.0f); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_RIGHT) { nudgeText(4.0f, 0.0f); return PhotoEditorKeyResult::REDRAW; }
            return PhotoEditorKeyResult::NONE;

        case PhotoEditorMode::TEXT_STYLE:
            if (code == NOKIA_KEY_UP) { stepStyleRow(-1); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_DOWN) { stepStyleRow(1); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_LEFT) { stepStyleOption(-1); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_RIGHT) { stepStyleOption(1); return PhotoEditorKeyResult::REDRAW; }
            return PhotoEditorKeyResult::NONE;

        case PhotoEditorMode::BRIGHTNESS:
            if (code == NOKIA_KEY_LEFT) { adjustBrightness(-kBrightnessStep); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_RIGHT) { adjustBrightness(kBrightnessStep); return PhotoEditorKeyResult::REDRAW; }
            return PhotoEditorKeyResult::NONE;

        case PhotoEditorMode::FILTER:
            if (code == NOKIA_KEY_LEFT) { stepFilter(-1); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_RIGHT) { stepFilter(1); return PhotoEditorKeyResult::REDRAW; }
            return PhotoEditorKeyResult::NONE;

        case PhotoEditorMode::ROTATE:
            if (code == NOKIA_KEY_LEFT) { rotateDraftBy(-90); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_RIGHT) { rotateDraftBy(90); return PhotoEditorKeyResult::REDRAW; }
            return PhotoEditorKeyResult::NONE;

        case PhotoEditorMode::FLIP:
            if (code == NOKIA_KEY_LEFT) { toggleDraftFlip(true); return PhotoEditorKeyResult::REDRAW; }
            if (code == NOKIA_KEY_RIGHT) { toggleDraftFlip(false); return PhotoEditorKeyResult::REDRAW; }
            return PhotoEditorKeyResult::NONE;
    }
    return PhotoEditorKeyResult::NONE;
}

const char* NokiaPhotoEditorService::headerTitle() const noexcept {
    switch (state_.activeMode) {
        case PhotoEditorMode::TOOLS: return "Edit photo";
        case PhotoEditorMode::MOVE_TEXT: return "Move text";
        case PhotoEditorMode::TEXT_STYLE: return "Text style";
        case PhotoEditorMode::BRIGHTNESS: return "Brightness";
        case PhotoEditorMode::FILTER: return "Filter";
        case PhotoEditorMode::ROTATE: return "Rotate";
        case PhotoEditorMode::FLIP: return "Flip";
    }
    return "Edit photo";
}

std::string NokiaPhotoEditorService::headerBadge() const {
    std::string out;
    auto push = [&](const std::string& token) {
        if (!out.empty()) out.push_back(' ');
        out += token;
    };
    int32_t count = 0;
    if (state_.rotationDeg != 0 && count < 2) { push(std::to_string(state_.rotationDeg) + "d"); ++count; }
    if (state_.flipH && count < 2) { push("H"); ++count; }
    if (state_.flipV && count < 2) { push("V"); ++count; }
    if (state_.filter != PhotoEditorFilter::NORMAL && count < 2) { push(filterLabel(state_.filter)); ++count; }
    if (state_.brightness != 0 && count < 2) {
        push((state_.brightness > 0 ? "+" : "") + std::to_string(state_.brightness) + "%");
    }
    return out;
}

const char* NokiaPhotoEditorService::softLeftLabel() const noexcept {
    switch (state_.activeMode) {
        case PhotoEditorMode::TOOLS: return "Options";
        case PhotoEditorMode::MOVE_TEXT: return "Style";
        default: return "";
    }
}

const char* NokiaPhotoEditorService::softCenterLabel() const noexcept {
    return (state_.activeMode == PhotoEditorMode::TOOLS) ? "Select" : "Apply";
}

const char* NokiaPhotoEditorService::softRightLabel() const noexcept {
    return (state_.activeMode == PhotoEditorMode::TOOLS) ? "Back" : "Discard";
}

const char* NokiaPhotoEditorService::filterLabel(PhotoEditorFilter f) noexcept {
    switch (f) {
        case PhotoEditorFilter::NORMAL: return "Normal";
        case PhotoEditorFilter::BW: return "B&W";
        case PhotoEditorFilter::SEPIA: return "Sepia";
        case PhotoEditorFilter::VIVID: return "Vivid";
        case PhotoEditorFilter::WARM: return "Warm";
        case PhotoEditorFilter::COOL: return "Cool";
        default: return "Normal";
    }
}

const char* NokiaPhotoEditorService::textStyleLabel(PhotoEditorTextStyle s) noexcept {
    switch (s) {
        case PhotoEditorTextStyle::FILL: return "Fill";
        case PhotoEditorTextStyle::OUTLINE: return "Outline";
        case PhotoEditorTextStyle::SHADOW: return "Shadow";
        default: return "Outline";
    }
}

const char* NokiaPhotoEditorService::textColorLabel(PhotoEditorTextColor c) noexcept {
    switch (c) {
        case PhotoEditorTextColor::WHITE: return "White";
        case PhotoEditorTextColor::BLACK: return "Black";
        case PhotoEditorTextColor::RED: return "Red";
        case PhotoEditorTextColor::YELLOW: return "Yellow";
        case PhotoEditorTextColor::GREEN: return "Green";
        case PhotoEditorTextColor::BLUE: return "Blue";
        default: return "White";
    }
}

uint32_t NokiaPhotoEditorService::textColorArgb(PhotoEditorTextColor c) noexcept {
    switch (c) {
        case PhotoEditorTextColor::WHITE: return 0xFFFFFFFFu;
        case PhotoEditorTextColor::BLACK: return 0xFF101010u;
        case PhotoEditorTextColor::RED: return 0xFFE53935u;
        case PhotoEditorTextColor::YELLOW: return 0xFFFDD835u;
        case PhotoEditorTextColor::GREEN: return 0xFF43A047u;
        case PhotoEditorTextColor::BLUE: return 0xFF1E88E5u;
        default: return 0xFFFFFFFFu;
    }
}

uint32_t NokiaPhotoEditorService::textOutlineArgb(PhotoEditorTextColor c) noexcept {
    return (c == PhotoEditorTextColor::BLACK) ? 0xE6FFFFFFu : 0xE6000000u;
}

bool NokiaPhotoEditorService::buildColorMatrix(
    PhotoEditorFilter filter,
    int32_t brightness,
    float out[20]
) noexcept {
    const int32_t clampedBri = std::clamp(brightness, kMinBrightness, kMaxBrightness);
    if (filter == PhotoEditorFilter::NORMAL && clampedBri == 0) {
        return false;
    }
    // Start identity
    float m[20] = {
        1.0f, 0.0f, 0.0f, 0.0f, 0.0f,
        0.0f, 1.0f, 0.0f, 0.0f, 0.0f,
        0.0f, 0.0f, 1.0f, 0.0f, 0.0f,
        0.0f, 0.0f, 0.0f, 1.0f, 0.0f
    };
    switch (filter) {
        case PhotoEditorFilter::NORMAL:
            break;
        case PhotoEditorFilter::BW: {
            m[0] = 0.213f; m[1] = 0.715f; m[2] = 0.072f;
            m[5] = 0.213f; m[6] = 0.715f; m[7] = 0.072f;
            m[10] = 0.213f; m[11] = 0.715f; m[12] = 0.072f;
            break;
        }
        case PhotoEditorFilter::SEPIA: {
            m[0] = 0.393f; m[1] = 0.769f; m[2] = 0.189f;
            m[5] = 0.349f; m[6] = 0.686f; m[7] = 0.168f;
            m[10] = 0.272f; m[11] = 0.534f; m[12] = 0.131f;
            break;
        }
        case PhotoEditorFilter::VIVID: {
            const float s = 1.45f;
            const float inv = 1.0f - s;
            const float lr = 0.213f * inv;
            const float lg = 0.715f * inv;
            const float lb = 0.072f * inv;
            m[0] = (lr + s) * 1.08f; m[1] = lg * 1.08f; m[2] = lb * 1.08f; m[4] = -10.0f;
            m[5] = lr * 1.08f; m[6] = (lg + s) * 1.08f; m[7] = lb * 1.08f; m[9] = -10.0f;
            m[10] = lr * 1.08f; m[11] = lg * 1.08f; m[12] = (lb + s) * 1.08f; m[14] = -10.0f;
            break;
        }
        case PhotoEditorFilter::WARM: {
            m[0] = 1.08f; m[4] = 14.0f;
            m[6] = 1.02f; m[9] = 4.0f;
            m[12] = 0.88f; m[14] = -14.0f;
            break;
        }
        case PhotoEditorFilter::COOL: {
            m[0] = 0.90f; m[4] = -14.0f;
            m[6] = 1.01f; m[9] = 2.0f;
            m[12] = 1.10f; m[14] = 16.0f;
            break;
        }
        default:
            break;
    }
    if (clampedBri != 0) {
        const float b = static_cast<float>(clampedBri) * 1.5f;
        m[4] += b;
        m[9] += b;
        m[14] += b;
    }
    std::memcpy(out, m, sizeof(m));
    return true;
}

bool NokiaPhotoEditorService::blitTransformedRgba(
    const uint32_t* srcRgba,
    int32_t srcStridePx,
    int32_t srcW,
    int32_t srcH,
    uint32_t* dstRgba,
    int32_t dstStridePx,
    int32_t dstBufW,
    int32_t dstBufH,
    int32_t dstX,
    int32_t dstY,
    int32_t dstW,
    int32_t dstH,
    int32_t rotationDeg,
    bool flipH,
    bool flipV,
    PhotoEditorFilter filter,
    int32_t brightness
) noexcept {
    if (srcRgba == nullptr || dstRgba == nullptr ||
        srcW <= 0 || srcH <= 0 || srcStridePx < srcW ||
        dstW <= 0 || dstH <= 0 || dstBufW <= 0 || dstBufH <= 0) {
        return false;
    }

    const int32_t rot = normalizeRotation(rotationDeg);
    float cm[20];
    const bool useCm = buildColorMatrix(filter, brightness, cm);

    // Pre-scale matrix to 8.8 fixed-point for zero-overhead per-pixel math
    int32_t iCm[12] = {0};
    if (useCm) {
        iCm[0] = static_cast<int32_t>(cm[0] * 256.0f);
        iCm[1] = static_cast<int32_t>(cm[1] * 256.0f);
        iCm[2] = static_cast<int32_t>(cm[2] * 256.0f);
        iCm[3] = static_cast<int32_t>(cm[4] * 256.0f);
        iCm[4] = static_cast<int32_t>(cm[5] * 256.0f);
        iCm[5] = static_cast<int32_t>(cm[6] * 256.0f);
        iCm[6] = static_cast<int32_t>(cm[7] * 256.0f);
        iCm[7] = static_cast<int32_t>(cm[9] * 256.0f);
        iCm[8] = static_cast<int32_t>(cm[10] * 256.0f);
        iCm[9] = static_cast<int32_t>(cm[11] * 256.0f);
        iCm[10] = static_cast<int32_t>(cm[12] * 256.0f);
        iCm[11] = static_cast<int32_t>(cm[14] * 256.0f);
    }

    const int32_t xStart = std::max(0, dstX);
    const int32_t yStart = std::max(0, dstY);
    const int32_t xEnd = std::min(dstBufW, dstX + dstW);
    const int32_t yEnd = std::min(dstBufH, dstY + dstH);

    for (int32_t py = yStart; py < yEnd; ++py) {
        float v = (static_cast<float>(py - dstY) + 0.5f) / static_cast<float>(dstH);
        if (flipV) v = 1.0f - v;
        uint32_t* dstRow = dstRgba + static_cast<size_t>(py) * static_cast<size_t>(dstStridePx);

        for (int32_t px = xStart; px < xEnd; ++px) {
            float u = (static_cast<float>(px - dstX) + 0.5f) / static_cast<float>(dstW);
            if (flipH) u = 1.0f - u;

            float su = u;
            float sv = v;
            switch (rot) {
                case 90:  su = v;        sv = 1.0f - u; break;
                case 180: su = 1.0f - u; sv = 1.0f - v; break;
                case 270: su = 1.0f - v; sv = u;        break;
                default:  break;
            }
            const int32_t sx = std::clamp(static_cast<int32_t>(su * static_cast<float>(srcW)), 0, srcW - 1);
            const int32_t sy = std::clamp(static_cast<int32_t>(sv * static_cast<float>(srcH)), 0, srcH - 1);
            uint32_t p = srcRgba[static_cast<size_t>(sy) * static_cast<size_t>(srcStridePx) + static_cast<size_t>(sx)];

            if (useCm) {
                const int32_t r = static_cast<int32_t>(p & 0xFFu);
                const int32_t g = static_cast<int32_t>((p >> 8) & 0xFFu);
                const int32_t b = static_cast<int32_t>((p >> 16) & 0xFFu);
                const uint32_t nr = clampByte((r * iCm[0] + g * iCm[1] + b * iCm[2] + iCm[3]) >> 8);
                const uint32_t ng = clampByte((r * iCm[4] + g * iCm[5] + b * iCm[6] + iCm[7]) >> 8);
                const uint32_t nb = clampByte((r * iCm[8] + g * iCm[9] + b * iCm[10] + iCm[11]) >> 8);
                p = nr | (ng << 8) | (nb << 16) | 0xFF000000u;
            } else {
                p |= 0xFF000000u;
            }
            dstRow[px] = p;
        }
    }
    return true;
}

bool NokiaPhotoEditorService::renderExportBaseRgba(
    const uint32_t* highResSrc,
    int32_t highResStridePx,
    int32_t highResW,
    int32_t highResH,
    std::vector<uint32_t>& outRgba,
    int32_t& outW,
    int32_t& outH
) const {
    const uint32_t* src = (highResSrc != nullptr && highResW > 0 && highResH > 0)
        ? highResSrc
        : sourcePixels();
    const int32_t sW = (highResSrc != nullptr && highResW > 0 && highResH > 0) ? highResW : srcW_;
    const int32_t sH = (highResSrc != nullptr && highResW > 0 && highResH > 0) ? highResH : srcH_;
    const int32_t sStride = (highResSrc != nullptr && highResW > 0 && highResH > 0) ? highResStridePx : srcW_;

    if (src == nullptr || sW <= 0 || sH <= 0) return false;

    const int32_t rot = normalizeRotation(state_.rotationDeg);
    const bool swapped = (rot == 90 || rot == 270);
    outW = swapped ? sH : sW;
    outH = swapped ? sW : sH;
    outRgba.assign(static_cast<size_t>(outW) * static_cast<size_t>(outH), 0xFF000000u);

    return blitTransformedRgba(
        src, sStride, sW, sH,
        outRgba.data(), outW, outW, outH,
        0, 0, outW, outH,
        rot, state_.flipH, state_.flipV,
        state_.filter, state_.brightness
    );
}

} // namespace nokia
