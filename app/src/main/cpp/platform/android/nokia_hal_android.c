#include "../../hal/nokia_hal.h"
#include <string.h>
#include <time.h>
#include <unistd.h>

typedef struct AndroidHalState {
    int32_t phys_w;
    int32_t phys_h;
    int32_t dpi;
    uint8_t brightness;
    uint8_t volume;
    uint8_t battery_pct;
    NokiaHwPowerMode power_mode;
    bool torch_on;
    bool usb_connected;
    bool usb_data_cable;
    NokiaUsbMode usb_mode;
    NokiaMediaKind media_kind;
    NokiaMediaState media_state;
    uint64_t media_pos_ms;
    uint64_t media_dur_ms;
    uint8_t media_volume;
    bool media_muted;
    bool camera_open;
    bool camera_front;
    bool camera_recording;
    float camera_zoom;
    NokiaCameraFilter camera_filter;
    NokiaCameraWhiteBalance camera_wb;
    bool camera_night;
    bool camera_flash;
    NokiaMailAppMode mail_mode;
    int32_t radio_freq_khz;
    bool radio_muted;
} AndroidHalState;

static AndroidHalState g_android_hal = {
    512, 640, 240, 100, 75, 100, NOKIA_HW_POWER_ACTIVE, false,
    false, false, NOKIA_USB_MODE_NONE,
    NOKIA_MEDIA_NONE, NOKIA_MEDIA_IDLE, 0ULL, 0ULL, 80, false,
    false, false, false, 1.0f,
    NOKIA_CAM_FILTER_NORMAL, NOKIA_CAM_WB_AUTO, false, false,
    NOKIA_MAIL_MODE_SMTP,
    98300, true
};

static int android_disp_init(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    if (out_w) *out_w = g_android_hal.phys_w;
    if (out_h) *out_h = g_android_hal.phys_h;
    if (out_dpi) *out_dpi = g_android_hal.dpi;
    return 0;
}

static void android_disp_get_info(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    if (out_w) *out_w = g_android_hal.phys_w;
    if (out_h) *out_h = g_android_hal.phys_h;
    if (out_dpi) *out_dpi = g_android_hal.dpi;
}

static void android_disp_present(void* ctx, const uint32_t* pixels, int32_t w, int32_t h) {
    (void)ctx; (void)pixels; (void)w; (void)h;
}

static void android_disp_brightness(void* ctx, uint8_t percent) {
    (void)ctx;
    g_android_hal.brightness = percent > 100 ? 100 : percent;
}

static void android_disp_shutdown(void* ctx) {
    (void)ctx;
}

static bool android_input_poll(void* ctx, NokiaHalKeyEvent* out_event) {
    (void)ctx; (void)out_event;
    return false;
}

static void android_audio_beep(void* ctx, uint32_t freq_hz, uint32_t duration_ms) {
    (void)ctx; (void)freq_hz; (void)duration_ms;
}

static void android_audio_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    g_android_hal.volume = percent > 100 ? 100 : percent;
}

static void android_audio_stop(void* ctx) {
    (void)ctx;
}

static bool android_storage_exists(void* ctx, const char* rel_path) {
    (void)ctx; (void)rel_path;
    return false;
}

static int32_t android_storage_read(void* ctx, const char* rel_path, uint8_t* out_buf, size_t max_len) {
    (void)ctx; (void)rel_path; (void)out_buf; (void)max_len;
    return -1;
}

static bool android_storage_write(void* ctx, const char* rel_path, const uint8_t* data, size_t len) {
    (void)ctx; (void)rel_path; (void)data; (void)len;
    return false;
}

static bool android_storage_remove(void* ctx, const char* rel_path) {
    (void)ctx; (void)rel_path;
    return false;
}

static uint64_t android_storage_avail(void* ctx) {
    (void)ctx;
    return 0ULL;
}

static uint8_t android_power_battery(void* ctx) {
    (void)ctx;
    return g_android_hal.battery_pct;
}

static bool android_power_charging(void* ctx) {
    (void)ctx;
    return false;
}

static void android_power_set_mode(void* ctx, NokiaHwPowerMode mode) {
    (void)ctx;
    g_android_hal.power_mode = mode;
}

static void android_power_vibrate(void* ctx, uint32_t duration_ms) {
    (void)ctx; (void)duration_ms;
}

static void android_power_set_torch(void* ctx, bool enabled) {
    (void)ctx;
    g_android_hal.torch_on = enabled;
}

static bool android_power_get_torch(void* ctx) {
    (void)ctx;
    return g_android_hal.torch_on;
}

static void android_power_shutdown(void* ctx) {
    (void)ctx;
    g_android_hal.torch_on = false;
    g_android_hal.power_mode = NOKIA_HW_POWER_OFF;
}

static uint64_t android_timer_monotonic_ms(void* ctx) {
    (void)ctx;
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0ULL;
    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)(ts.tv_nsec / 1000000ULL);
}

static uint64_t android_timer_epoch_ms(void* ctx) {
    (void)ctx;
    struct timespec ts;
    if (clock_gettime(CLOCK_REALTIME, &ts) != 0) return 0ULL;
    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)(ts.tv_nsec / 1000000ULL);
}

static void android_timer_sleep_ms(void* ctx, uint32_t ms) {
    (void)ctx;
    struct timespec req;
    req.tv_sec = (time_t)(ms / 1000U);
    req.tv_nsec = (long)(ms % 1000U) * 1000000L;
    nanosleep(&req, NULL);
}

static bool android_usb_connected(void* ctx) {
    (void)ctx;
    return g_android_hal.usb_connected;
}

static bool android_usb_data_cable(void* ctx) {
    (void)ctx;
    return g_android_hal.usb_data_cable;
}

static NokiaUsbMode android_usb_get_mode(void* ctx) {
    (void)ctx;
    return g_android_hal.usb_mode;
}

static bool android_usb_set_mode(void* ctx, NokiaUsbMode mode) {
    (void)ctx;
    g_android_hal.usb_mode = mode;
    return true;
}

/* --- 8. Media HAL (delegated to Android APK MediaPlayer/TextureView host) --- */
static bool android_media_open(void* ctx, const char* path, NokiaMediaKind kind) {
    (void)ctx;
    if (!path || !path[0] || kind == NOKIA_MEDIA_NONE) return false;
    g_android_hal.media_kind = kind;
    g_android_hal.media_state = NOKIA_MEDIA_STOPPED;
    g_android_hal.media_pos_ms = 0ULL;
    return true;
}

static bool android_media_play(void* ctx) {
    (void)ctx;
    if (g_android_hal.media_kind == NOKIA_MEDIA_NONE) return false;
    g_android_hal.media_state = NOKIA_MEDIA_PLAYING;
    return true;
}

static bool android_media_pause(void* ctx) {
    (void)ctx;
    if (g_android_hal.media_state != NOKIA_MEDIA_PLAYING) return false;
    g_android_hal.media_state = NOKIA_MEDIA_PAUSED;
    return true;
}

static void android_media_stop(void* ctx) {
    (void)ctx;
    g_android_hal.media_state = NOKIA_MEDIA_STOPPED;
    g_android_hal.media_pos_ms = 0ULL;
}

static bool android_media_seek(void* ctx, uint64_t position_ms) {
    (void)ctx;
    g_android_hal.media_pos_ms = position_ms;
    return true;
}

static void android_media_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    g_android_hal.media_volume = percent > 100 ? 100 : percent;
}

static void android_media_muted(void* ctx, bool muted) {
    (void)ctx;
    g_android_hal.media_muted = muted;
}

static NokiaMediaState android_media_state(void* ctx) {
    (void)ctx;
    return g_android_hal.media_state;
}

static uint64_t android_media_pos(void* ctx) {
    (void)ctx;
    return g_android_hal.media_pos_ms;
}

static uint64_t android_media_dur(void* ctx) {
    (void)ctx;
    return g_android_hal.media_dur_ms;
}

static int32_t android_media_thumb(void* ctx, const char* path, uint32_t* out_rgba, int32_t w, int32_t h) {
    (void)ctx; (void)path; (void)out_rgba; (void)w; (void)h;
    return -1; /* Handled by Android host MediaMetadataRetriever */
}

/* --- 9. Camera HAL (delegated to Android APK CameraX host) --- */
static bool android_cam_available(void* ctx) {
    (void)ctx;
    return true;
}

static bool android_cam_open(void* ctx, bool front_lens) {
    (void)ctx;
    g_android_hal.camera_open = true;
    g_android_hal.camera_front = front_lens;
    return true;
}

static void android_cam_close(void* ctx) {
    (void)ctx;
    g_android_hal.camera_open = false;
    g_android_hal.camera_recording = false;
}

static bool android_cam_photo(void* ctx, const char* out_path) {
    (void)ctx;
    return g_android_hal.camera_open && out_path && out_path[0];
}

static bool android_cam_start_rec(void* ctx, const char* out_path) {
    (void)ctx;
    if (!g_android_hal.camera_open || !out_path || !out_path[0]) return false;
    g_android_hal.camera_recording = true;
    return true;
}

static bool android_cam_stop_rec(void* ctx) {
    (void)ctx;
    g_android_hal.camera_recording = false;
    return true;
}

static void android_cam_zoom(void* ctx, float zoom_ratio) {
    (void)ctx;
    g_android_hal.camera_zoom = zoom_ratio < 1.0f ? 1.0f : (zoom_ratio > 8.0f ? 8.0f : zoom_ratio);
}

static bool android_cam_switch(void* ctx, bool front_lens) {
    (void)ctx;
    g_android_hal.camera_front = front_lens;
    return true;
}

static void android_cam_filter(void* ctx, NokiaCameraFilter filter) {
    (void)ctx;
    g_android_hal.camera_filter = filter;
}

static void android_cam_wb(void* ctx, NokiaCameraWhiteBalance wb) {
    (void)ctx;
    g_android_hal.camera_wb = wb;
}

static void android_cam_night(void* ctx, bool enabled) {
    (void)ctx;
    g_android_hal.camera_night = enabled;
}

static void android_cam_flash(void* ctx, bool enabled) {
    (void)ctx;
    g_android_hal.camera_flash = enabled;
}

/* --- 10. SMTP Email HAL --- */
static NokiaMailAppMode android_mail_get_mode(void* ctx) {
    (void)ctx;
    return g_android_hal.mail_mode;
}

static bool android_mail_set_mode(void* ctx, NokiaMailAppMode mode) {
    (void)ctx;
    g_android_hal.mail_mode = mode;
    return true;
}

static bool android_mail_is_smtp_configured(void* ctx) {
    (void)ctx;
    return false;
}

/* --- 11. Hardware FM Radio Tuner HAL (Android host delegates BroadcastRadio to Kotlin/Java; probes V4L2/FM nodes if accessible) --- */
static bool android_radio_available(void* ctx) {
    (void)ctx;
    return access("/dev/radio0", F_OK) == 0 || access("/dev/fm", F_OK) == 0;
}

static bool android_radio_open(void* ctx) {
    return android_radio_available(ctx);
}

static void android_radio_close(void* ctx) {
    (void)ctx;
    g_android_hal.radio_muted = true;
}

static bool android_radio_set_freq(void* ctx, int32_t freq_khz) {
    (void)ctx;
    if (freq_khz < 87500) freq_khz = 87500;
    if (freq_khz > 108000) freq_khz = 108000;
    g_android_hal.radio_freq_khz = freq_khz;
    return android_radio_available(ctx);
}

static int32_t android_radio_get_freq(void* ctx) {
    (void)ctx;
    return g_android_hal.radio_freq_khz;
}

static int32_t android_radio_seek(void* ctx, bool upward) {
    (void)ctx; (void)upward;
    return -1;
}

static int32_t android_radio_signal(void* ctx) {
    (void)ctx;
    return 0;
}

static bool android_radio_set_muted(void* ctx, bool muted) {
    (void)ctx;
    g_android_hal.radio_muted = muted;
    return android_radio_available(ctx);
}

NokiaHalDevice nokia_hal_create_platform_device(void) {
    NokiaHalDevice dev;
    memset(&dev, 0, sizeof(dev));
    dev.backend_name = "Android-Host-HAL";
    dev.user_ctx = &g_android_hal;

    dev.display.init = android_disp_init;
    dev.display.get_info = android_disp_get_info;
    dev.display.present_rgba = android_disp_present;
    dev.display.set_brightness = android_disp_brightness;
    dev.display.shutdown = android_disp_shutdown;

    dev.input.poll_key = android_input_poll;

    dev.audio.beep = android_audio_beep;
    dev.audio.set_volume = android_audio_volume;
    dev.audio.stop = android_audio_stop;

    dev.storage.exists = android_storage_exists;
    dev.storage.read_bytes = android_storage_read;
    dev.storage.write_bytes = android_storage_write;
    dev.storage.remove_file = android_storage_remove;
    dev.storage.available_bytes = android_storage_avail;

    dev.power.get_battery_percent = android_power_battery;
    dev.power.is_charging = android_power_charging;
    dev.power.set_power_mode = android_power_set_mode;
    dev.power.vibrate = android_power_vibrate;
    dev.power.set_torch = android_power_set_torch;
    dev.power.get_torch = android_power_get_torch;
    dev.power.request_shutdown = android_power_shutdown;

    dev.timer.monotonic_ms = android_timer_monotonic_ms;
    dev.timer.epoch_ms = android_timer_epoch_ms;
    dev.timer.sleep_ms = android_timer_sleep_ms;

    dev.usb.is_connected = android_usb_connected;
    dev.usb.is_data_cable = android_usb_data_cable;
    dev.usb.get_mode = android_usb_get_mode;
    dev.usb.set_mode = android_usb_set_mode;

    dev.media.open = android_media_open;
    dev.media.play = android_media_play;
    dev.media.pause = android_media_pause;
    dev.media.stop = android_media_stop;
    dev.media.seek_ms = android_media_seek;
    dev.media.set_volume = android_media_volume;
    dev.media.set_muted = android_media_muted;
    dev.media.get_state = android_media_state;
    dev.media.get_position_ms = android_media_pos;
    dev.media.get_duration_ms = android_media_dur;
    dev.media.extract_thumbnail = android_media_thumb;

    dev.camera.is_available = android_cam_available;
    dev.camera.open = android_cam_open;
    dev.camera.close = android_cam_close;
    dev.camera.capture_photo = android_cam_photo;
    dev.camera.start_recording = android_cam_start_rec;
    dev.camera.stop_recording = android_cam_stop_rec;
    dev.camera.set_zoom = android_cam_zoom;
    dev.camera.switch_lens = android_cam_switch;
    dev.camera.set_filter = android_cam_filter;
    dev.camera.set_white_balance = android_cam_wb;
    dev.camera.set_night_mode = android_cam_night;
    dev.camera.set_flash = android_cam_flash;

    dev.mail.get_mode = android_mail_get_mode;
    dev.mail.set_mode = android_mail_set_mode;
    dev.mail.is_smtp_configured = android_mail_is_smtp_configured;

    dev.radio.is_available = android_radio_available;
    dev.radio.open = android_radio_open;
    dev.radio.close = android_radio_close;
    dev.radio.set_frequency_khz = android_radio_set_freq;
    dev.radio.get_frequency_khz = android_radio_get_freq;
    dev.radio.seek = android_radio_seek;
    dev.radio.get_signal_rssi = android_radio_signal;
    dev.radio.set_muted = android_radio_set_muted;
    return dev;
}
