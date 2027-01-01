#include "NokiaCameraService.hpp"
#include <algorithm>
#include <cmath>

namespace nokia {

float NokiaCameraService::clampZoom(float zoomRatio) noexcept {
    if (!std::isfinite(zoomRatio)) return kMinZoom;
    const float clamped = std::clamp(zoomRatio, kMinZoom, kMaxZoom);
    // Keep clean 0.1x precision to avoid floating drift during repeated +0.5/-0.5 steps
    return std::round(clamped * 10.0f) / 10.0f;
}

void NokiaCameraService::syncHardwareOptions(const NokiaHalDevice& hal) const {
    if (hal.camera.set_zoom) {
        hal.camera.set_zoom(hal.user_ctx, state_.zoomRatio);
    }
    if (hal.camera.set_filter) {
        hal.camera.set_filter(hal.user_ctx, state_.filter);
    }
    if (hal.camera.set_white_balance) {
        hal.camera.set_white_balance(hal.user_ctx, state_.whiteBalance);
    }
    if (hal.camera.set_night_mode) {
        hal.camera.set_night_mode(hal.user_ctx, state_.nightMode);
    }
    if (hal.camera.set_flash) {
        hal.camera.set_flash(hal.user_ctx, state_.flashEnabled && !state_.frontLens);
    }
}

bool NokiaCameraService::open(const NokiaHalDevice& hal, bool frontLens, NokiaCameraMode mode) {
    if (!hal.camera.is_available || !hal.camera.is_available(hal.user_ctx)) {
        state_.isOpen = false;
        state_.recording = false;
        state_.recordingPaused = false;
        return false;
    }
    if (!hal.camera.open || !hal.camera.open(hal.user_ctx, frontLens)) {
        state_.isOpen = false;
        state_.recording = false;
        state_.recordingPaused = false;
        return false;
    }
    state_.isOpen = true;
    state_.frontLens = frontLens;
    state_.mode = mode;
    state_.recording = false;
    state_.recordingPaused = false;
    syncHardwareOptions(hal);
    return true;
}

void NokiaCameraService::close(const NokiaHalDevice& hal) {
    if (state_.recording && hal.camera.stop_recording) {
        hal.camera.stop_recording(hal.user_ctx);
    }
    if (hal.camera.close) {
        hal.camera.close(hal.user_ctx);
    }
    state_.isOpen = false;
    state_.recording = false;
    state_.recordingPaused = false;
}

bool NokiaCameraService::switchLens(const NokiaHalDevice& hal, bool frontLens) {
    if (state_.recording) {
        return false;
    }
    if (state_.isOpen && hal.camera.switch_lens) {
        if (!hal.camera.switch_lens(hal.user_ctx, frontLens)) {
            return false;
        }
    }
    state_.frontLens = frontLens;
    if (hal.camera.set_flash) {
        hal.camera.set_flash(hal.user_ctx, state_.flashEnabled && !state_.frontLens);
    }
    return true;
}

bool NokiaCameraService::setMode(NokiaCameraMode mode) {
    if (state_.recording && mode != NOKIA_CAMERA_VIDEO) {
        return false;
    }
    state_.mode = mode;
    return true;
}

float NokiaCameraService::setZoom(const NokiaHalDevice& hal, float zoomRatio) {
    state_.zoomRatio = clampZoom(zoomRatio);
    if (hal.camera.set_zoom) {
        hal.camera.set_zoom(hal.user_ctx, state_.zoomRatio);
    }
    return state_.zoomRatio;
}

float NokiaCameraService::adjustZoom(const NokiaHalDevice& hal, float delta) {
    return setZoom(hal, state_.zoomRatio + delta);
}

bool NokiaCameraService::capturePhoto(const NokiaHalDevice& hal, const char* outPath) {
    if (!state_.isOpen || !outPath || !outPath[0]) return false;
    if (!hal.camera.capture_photo) return false;
    const bool ok = hal.camera.capture_photo(hal.user_ctx, outPath);
    if (ok) {
        state_.photosCaptured += 1U;
    }
    return ok;
}

bool NokiaCameraService::startRecording(const NokiaHalDevice& hal, const char* outPath) {
    if (!state_.isOpen || !outPath || !outPath[0]) return false;
    if (state_.recording) return true;
    if (!hal.camera.start_recording) return false;
    if (!hal.camera.start_recording(hal.user_ctx, outPath)) {
        return false;
    }
    state_.mode = NOKIA_CAMERA_VIDEO;
    state_.recording = true;
    state_.recordingPaused = false;
    return true;
}

bool NokiaCameraService::stopRecording(const NokiaHalDevice& hal) {
    const bool wasRecording = state_.recording;
    bool ok = true;
    if (hal.camera.stop_recording) {
        ok = hal.camera.stop_recording(hal.user_ctx);
    }
    if (wasRecording && ok) {
        state_.videosRecorded += 1U;
    }
    state_.recording = false;
    state_.recordingPaused = false;
    return ok;
}

bool NokiaCameraService::pauseRecording(const NokiaHalDevice& hal, bool paused) {
    if (!state_.isOpen || !state_.recording || !hal.camera.pause_recording) {
        return false;
    }
    if (state_.recordingPaused == paused) {
        return true;
    }
    if (!hal.camera.pause_recording(hal.user_ctx, paused)) {
        return false;
    }
    state_.recordingPaused = paused;
    return true;
}

NokiaCameraFilter NokiaCameraService::cycleFilter(const NokiaHalDevice& hal) {
    const int next = (static_cast<int>(state_.filter) + 1) % 4;
    state_.filter = static_cast<NokiaCameraFilter>(next);
    if (hal.camera.set_filter) {
        hal.camera.set_filter(hal.user_ctx, state_.filter);
    }
    return state_.filter;
}

NokiaCameraQuality NokiaCameraService::cycleQuality() {
    const int next = (static_cast<int>(state_.quality) + 1) % 3;
    state_.quality = static_cast<NokiaCameraQuality>(next);
    return state_.quality;
}

NokiaCameraSize NokiaCameraService::cycleSize() {
    const int next = (static_cast<int>(state_.size) + 1) % 3;
    state_.size = static_cast<NokiaCameraSize>(next);
    return state_.size;
}

NokiaCameraWhiteBalance NokiaCameraService::cycleWhiteBalance(const NokiaHalDevice& hal) {
    const int next = (static_cast<int>(state_.whiteBalance) + 1) % 4;
    state_.whiteBalance = static_cast<NokiaCameraWhiteBalance>(next);
    if (hal.camera.set_white_balance) {
        hal.camera.set_white_balance(hal.user_ctx, state_.whiteBalance);
    }
    return state_.whiteBalance;
}

int32_t NokiaCameraService::cycleTimer() {
    switch (state_.timerSec) {
        case 0: state_.timerSec = 3; break;
        case 3: state_.timerSec = 5; break;
        case 5: state_.timerSec = 10; break;
        default: state_.timerSec = 0; break;
    }
    return state_.timerSec;
}

bool NokiaCameraService::toggleNightMode(const NokiaHalDevice& hal) {
    state_.nightMode = !state_.nightMode;
    if (hal.camera.set_night_mode) {
        hal.camera.set_night_mode(hal.user_ctx, state_.nightMode);
    }
    return state_.nightMode;
}

void NokiaCameraService::setGridEnabled(bool enabled) {
    state_.gridEnabled = enabled;
}

bool NokiaCameraService::toggleGrid() {
    state_.gridEnabled = !state_.gridEnabled;
    return state_.gridEnabled;
}

bool NokiaCameraService::toggleSounds() {
    state_.soundsEnabled = !state_.soundsEnabled;
    return state_.soundsEnabled;
}

void NokiaCameraService::setFlash(const NokiaHalDevice& hal, bool enabled) {
    state_.flashEnabled = enabled;
    if (hal.camera.set_flash) {
        hal.camera.set_flash(hal.user_ctx, enabled && !state_.frontLens);
    }
}

CameraKeyAction NokiaCameraService::handleKey(const NokiaHalDevice& hal, NokiaKeyCode code) {
    switch (code) {
        case NOKIA_KEY_UP:
        case NOKIA_KEY_HASH:
            adjustZoom(hal, +0.5f);
            return CameraKeyAction::ZOOM_CHANGED;
        case NOKIA_KEY_DOWN:
        case NOKIA_KEY_STAR:
            adjustZoom(hal, -0.5f);
            return CameraKeyAction::ZOOM_CHANGED;
        case NOKIA_KEY_NUM_0:
            switchLens(hal, !state_.frontLens);
            return CameraKeyAction::LENS_SWITCHED;
        case NOKIA_KEY_NUM_1:
            toggleNightMode(hal);
            return CameraKeyAction::NIGHT_MODE_TOGGLED;
        case NOKIA_KEY_NUM_2:
            cycleFilter(hal);
            return CameraKeyAction::FILTER_CHANGED;
        case NOKIA_KEY_NUM_3:
            if (state_.mode == NOKIA_CAMERA_STILL) {
                toggleGrid();
                return CameraKeyAction::GRID_TOGGLED;
            }
            return CameraKeyAction::NONE;
        case NOKIA_KEY_SELECT:
            return (state_.mode == NOKIA_CAMERA_VIDEO)
                ? CameraKeyAction::TRIGGER_VIDEO_TOGGLE
                : CameraKeyAction::TRIGGER_SHUTTER;
        default:
            return CameraKeyAction::NONE;
    }
}

} // namespace nokia
