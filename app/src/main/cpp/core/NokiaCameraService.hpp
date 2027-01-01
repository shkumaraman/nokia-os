#ifndef NOKIA_CAMERA_SERVICE_HPP
#define NOKIA_CAMERA_SERVICE_HPP

#include "../hal/nokia_hal.h"
#include <cstdint>

namespace nokia {

enum class CameraKeyAction : int32_t {
    NONE = 0,
    ZOOM_CHANGED = 1,
    LENS_SWITCHED = 2,
    NIGHT_MODE_TOGGLED = 3,
    FILTER_CHANGED = 4,
    GRID_TOGGLED = 5,
    TRIGGER_SHUTTER = 6,
    TRIGGER_VIDEO_TOGGLE = 7
};

struct NokiaCameraState {
    bool isOpen = false;
    NokiaCameraMode mode = NOKIA_CAMERA_STILL;
    bool frontLens = false;
    bool recording = false;
    bool recordingPaused = false;
    float zoomRatio = 1.0f;
    NokiaCameraFilter filter = NOKIA_CAM_FILTER_NORMAL;
    NokiaCameraQuality quality = NOKIA_CAM_QUALITY_HIGH;
    NokiaCameraSize size = NOKIA_CAM_SIZE_VGA;
    NokiaCameraWhiteBalance whiteBalance = NOKIA_CAM_WB_AUTO;
    int32_t timerSec = 0;
    bool nightMode = false;
    bool gridEnabled = false;
    bool soundsEnabled = true;
    bool flashEnabled = false;
    uint32_t photosCaptured = 0;
    uint32_t videosRecorded = 0;
};

/**
 * Pure C++20 Nokia S40 OS Camera & Video Recorder Service.
 * Zero Android SDK, JNI, or Kotlin dependencies.
 * Owns camera session state, lens/zoom/filter/WB/timer/night-mode/grid policy,
 * and hardware keypad bindings, delegating sensor I/O strictly through NokiaHalCameraOps.
 */
class NokiaCameraService {
public:
    static constexpr float kMinZoom = 1.0f;
    static constexpr float kMaxZoom = 4.0f;

    bool open(const NokiaHalDevice& hal, bool frontLens, NokiaCameraMode mode);
    void close(const NokiaHalDevice& hal);
    bool switchLens(const NokiaHalDevice& hal, bool frontLens);
    bool setMode(NokiaCameraMode mode);

    float setZoom(const NokiaHalDevice& hal, float zoomRatio);
    float adjustZoom(const NokiaHalDevice& hal, float delta);

    bool capturePhoto(const NokiaHalDevice& hal, const char* outPath);
    bool startRecording(const NokiaHalDevice& hal, const char* outPath);
    bool stopRecording(const NokiaHalDevice& hal);
    bool pauseRecording(const NokiaHalDevice& hal, bool paused);

    NokiaCameraFilter cycleFilter(const NokiaHalDevice& hal);
    NokiaCameraQuality cycleQuality();
    NokiaCameraSize cycleSize();
    NokiaCameraWhiteBalance cycleWhiteBalance(const NokiaHalDevice& hal);
    int32_t cycleTimer();

    bool toggleNightMode(const NokiaHalDevice& hal);
    void setGridEnabled(bool enabled);
    bool toggleGrid();
    bool toggleSounds();
    void setFlash(const NokiaHalDevice& hal, bool enabled);

    CameraKeyAction handleKey(const NokiaHalDevice& hal, NokiaKeyCode code);

    [[nodiscard]] const NokiaCameraState& state() const noexcept { return state_; }
    [[nodiscard]] static float clampZoom(float zoomRatio) noexcept;

private:
    void syncHardwareOptions(const NokiaHalDevice& hal) const;
    NokiaCameraState state_{};
};

} // namespace nokia

#endif // NOKIA_CAMERA_SERVICE_HPP
