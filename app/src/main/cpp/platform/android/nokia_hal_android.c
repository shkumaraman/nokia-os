#include "../../hal/nokia_hal.h"
#include <string.h>
#include <time.h>

typedef struct AndroidHalState {
    int32_t phys_w;
    int32_t phys_h;
    int32_t dpi;
    uint8_t brightness;
    uint8_t volume;
    uint8_t battery_pct;
    NokiaHwPowerMode power_mode;
    bool torch_on;
} AndroidHalState;

static AndroidHalState g_android_hal = { 512, 640, 240, 100, 75, 100, NOKIA_HW_POWER_ACTIVE, false };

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
    return dev;
}
