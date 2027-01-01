#ifndef NOKIA_PHOTO_EDITOR_SERVICE_HPP
#define NOKIA_PHOTO_EDITOR_SERVICE_HPP

#include "../hal/nokia_hal.h"
#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

enum class PhotoEditorMode : int32_t {
    TOOLS = 0,
    MOVE_TEXT = 1,
    TEXT_STYLE = 2,
    BRIGHTNESS = 3,
    FILTER = 4,
    ROTATE = 5,
    FLIP = 6
};

enum class PhotoEditorTool : int32_t {
    TEXT = 0,
    BRIGHTNESS = 1,
    FILTER = 2,
    ROTATE = 3,
    FLIP = 4,
    COUNT = 5
};

enum class PhotoEditorTextStyle : int32_t {
    FILL = 0,
    OUTLINE = 1,
    SHADOW = 2,
    COUNT = 3
};

enum class PhotoEditorTextColor : int32_t {
    WHITE = 0,
    BLACK = 1,
    RED = 2,
    YELLOW = 3,
    GREEN = 4,
    BLUE = 5,
    COUNT = 6
};

enum class PhotoEditorFilter : int32_t {
    NORMAL = 0,
    BW = 1,
    SEPIA = 2,
    VIVID = 3,
    WARM = 4,
    COOL = 5,
    COUNT = 6
};

enum class PhotoEditorKeyResult : int32_t {
    NONE = 0,
    REDRAW = 1,
    OPEN_TEXT_DIALOG = 2,
    OPEN_OPTIONS = 3,
    CONFIRM_DISCARD_EXIT = 4,
    EXIT_CLEAN = 5,
    TOAST_APPLIED = 6,
    TOAST_DISCARDED = 7
};

struct NokiaPhotoEditSnapshot {
    int32_t rotationDeg = 0;
    bool flipH = false;
    bool flipV = false;
    PhotoEditorFilter filter = PhotoEditorFilter::NORMAL;
    int32_t brightness = 0;
    std::string overlayText;
    PhotoEditorTextColor textColor = PhotoEditorTextColor::WHITE;
    PhotoEditorTextStyle textStyle = PhotoEditorTextStyle::OUTLINE;
    float textX = 0.5f;
    float textY = 0.5f;
    bool hasCustomTextPos = false;

    bool operator==(const NokiaPhotoEditSnapshot& o) const noexcept {
        return rotationDeg == o.rotationDeg &&
               flipH == o.flipH &&
               flipV == o.flipV &&
               filter == o.filter &&
               brightness == o.brightness &&
               overlayText == o.overlayText &&
               textColor == o.textColor &&
               textStyle == o.textStyle &&
               textX == o.textX &&
               textY == o.textY &&
               hasCustomTextPos == o.hasCustomTextPos;
    }
    bool operator!=(const NokiaPhotoEditSnapshot& o) const noexcept {
        return !(*this == o);
    }
};

struct NokiaPhotoEditState {
    int64_t fileId = -1;
    int32_t rotationDeg = 0;
    bool flipH = false;
    bool flipV = false;
    PhotoEditorFilter filter = PhotoEditorFilter::NORMAL;
    int32_t brightness = 0;
    std::string overlayText;
    PhotoEditorTextColor textColor = PhotoEditorTextColor::WHITE;
    PhotoEditorTextStyle textStyle = PhotoEditorTextStyle::OUTLINE;
    float textX = 0.5f;
    float textY = 0.84f;
    bool hasCustomTextPos = false;

    int32_t activeToolIndex = 0;
    PhotoEditorMode activeMode = PhotoEditorMode::TOOLS;
    bool hasModeEntry = false;
    NokiaPhotoEditSnapshot modeEntrySnapshot{};
    bool hasStyleEntry = false;
    NokiaPhotoEditSnapshot styleEntrySnapshot{};
    PhotoEditorMode styleReturnMode = PhotoEditorMode::MOVE_TEXT;
    int32_t styleRowFocus = 0; // 0 = style chips, 1 = color swatches
    int32_t flipFocusIdx = 0;  // 0 = horizontal, 1 = vertical
    int32_t rotateFocusIdx = 1; // 0 = left 90, 1 = right 90

    std::vector<NokiaPhotoEditSnapshot> undoStack;

    // Last rendered photo bounds inside framebuffer (updated by renderer)
    mutable float previewPhotoW = 360.0f;
    mutable float previewPhotoH = 360.0f;
    mutable float textHalfWFrac = 0.14f;
    mutable float textHalfHFrac = 0.06f;

    [[nodiscard]] bool hasChanges() const noexcept {
        return rotationDeg != 0 || flipH || flipV ||
               filter != PhotoEditorFilter::NORMAL || brightness != 0 ||
               !overlayText.empty();
    }

    [[nodiscard]] NokiaPhotoEditSnapshot snapshot() const {
        return NokiaPhotoEditSnapshot{
            rotationDeg, flipH, flipV, filter, brightness,
            overlayText, textColor, textStyle, textX, textY, hasCustomTextPos
        };
    }
};

/**
 * Pure C++20 Nokia S40 OS Photo Editor Service.
 * Zero dependency on Android SDK, JNI, Kotlin, or Compose.
 * Owns mode-locked D-pad editing, draft Apply/Discard rollback, undo stack,
 * ColorMatrix filter/brightness pixel math, rotation/flip transforms, and
 * normalized bounds-clamped text positioning.
 */
class NokiaPhotoEditorService {
public:
    static constexpr int32_t kMinBrightness = -40;
    static constexpr int32_t kMaxBrightness = 40;
    static constexpr int32_t kBrightnessStep = 5;
    static constexpr size_t kMaxUndoDepth = 15;

    void open(int64_t fileId);
    void clearSourcePixels();
    void setSourcePixels(
        const uint32_t* rgbaPixels,
        int32_t stridePx,
        int32_t width,
        int32_t height
    );

    [[nodiscard]] const NokiaPhotoEditState& state() const noexcept { return state_; }
    [[nodiscard]] const uint32_t* sourcePixels() const noexcept {
        return sourcePixels_.empty() ? nullptr : sourcePixels_.data();
    }
    [[nodiscard]] int32_t sourceWidth() const noexcept { return srcW_; }
    [[nodiscard]] int32_t sourceHeight() const noexcept { return srcH_; }

    // Mode & editing actions
    void enterMode(PhotoEditorMode mode);
    void applyActiveMode();
    void discardActiveMode();
    void setOverlayTextAndEnterMove(const std::string& rawText);
    void clearText();
    void undo();
    void resetAll();
    void resetRotation();
    void moveTool(int32_t delta);
    void nudgeText(float dxPx, float dyPx);
    void setTextStyle(PhotoEditorTextStyle style);
    void setTextColor(PhotoEditorTextColor color);
    void stepStyleRow(int32_t delta);
    void stepStyleOption(int32_t delta);
    void setBrightness(int32_t value);
    void adjustBrightness(int32_t delta);
    void setFilter(PhotoEditorFilter filter);
    void stepFilter(int32_t delta);
    void rotateDraftBy(int32_t deltaDeg);
    void toggleDraftFlip(bool horizontal);
    void updatePreviewMetrics(float photoW, float photoH, float halfWFrac, float halfHFrac) const noexcept;

    // Mode-locked keypad handler
    PhotoEditorKeyResult handleKey(NokiaKeyCode code, bool isLongPress, int32_t repeatCount);

    // Chrome labels derived strictly from OS state
    [[nodiscard]] const char* headerTitle() const noexcept;
    [[nodiscard]] std::string headerBadge() const;
    [[nodiscard]] const char* softLeftLabel() const noexcept;
    [[nodiscard]] const char* softCenterLabel() const noexcept;
    [[nodiscard]] const char* softRightLabel() const noexcept;

    // Metadata helpers
    [[nodiscard]] static const char* filterLabel(PhotoEditorFilter f) noexcept;
    [[nodiscard]] static const char* textStyleLabel(PhotoEditorTextStyle s) noexcept;
    [[nodiscard]] static const char* textColorLabel(PhotoEditorTextColor c) noexcept;
    [[nodiscard]] static uint32_t textColorArgb(PhotoEditorTextColor c) noexcept;
    [[nodiscard]] static uint32_t textOutlineArgb(PhotoEditorTextColor c) noexcept;
    [[nodiscard]] static float moveStepPx(int32_t repeatCount) noexcept;
    static void clampTextCenter(
        float& x, float& y, float halfBoxWFrac, float halfBoxHFrac
    ) noexcept;

    /**
     * Builds the 4x5 row-major color matrix matching NokiaImageEditor.colorMatrixArrayFor.
     * Returns false when identity (Normal + brightness 0).
     */
    [[nodiscard]] static bool buildColorMatrix(
        PhotoEditorFilter filter,
        int32_t brightness,
        float out[20]
    ) noexcept;

    /**
     * Renders transformed + color-filtered RGBA_8888 pixels into a caller buffer
     * without allocating memory (used for real-time C++ framebuffer previews).
     */
    static bool blitTransformedRgba(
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
    ) noexcept;

    /**
     * Renders an export-ready RGBA_8888 pixel buffer from sourcePixels_ (or optional
     * caller-provided high-res source buffer) applying rotate, flip, filter, brightness.
     * Text overlay compositing can be performed by NokiaFramebufferRenderer helper or caller.
     */
    bool renderExportBaseRgba(
        const uint32_t* highResSrc,
        int32_t highResStridePx,
        int32_t highResW,
        int32_t highResH,
        std::vector<uint32_t>& outRgba,
        int32_t& outW,
        int32_t& outH
    ) const;

private:
    void pushUndoSnapshot(const NokiaPhotoEditSnapshot& snap);
    void applySnapshot(const NokiaPhotoEditSnapshot& snap);

    NokiaPhotoEditState state_{};
    std::vector<uint32_t> sourcePixels_;
    int32_t srcW_ = 0;
    int32_t srcH_ = 0;
};

} // namespace nokia

#endif // NOKIA_PHOTO_EDITOR_SERVICE_HPP
