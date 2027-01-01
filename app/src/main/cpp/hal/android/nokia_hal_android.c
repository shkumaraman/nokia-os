#include "nokia_hal_android.h"

#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <time.h>
#include <unistd.h>

#define ANDROID_HAL_MAX_BT_DEVICES 64
#define ANDROID_HAL_MAX_WIFI_NETS 64
#define ANDROID_HAL_MAX_SIMS 2

typedef struct AndroidHalState {
    int32_t phys_w;
    int32_t phys_h;
    int32_t dpi;
    uint8_t brightness;
    uint8_t volume;
    uint8_t battery_pct;
    bool charging;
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
    bool camera_rec_paused;
    float camera_zoom;
    NokiaCameraFilter camera_filter;
    NokiaCameraWhiteBalance camera_wb;
    bool camera_night;
    bool camera_flash;
    NokiaMailAppMode mail_mode;
    bool mail_smtp_configured;
    int32_t radio_freq_khz;
    bool radio_muted;
    bool headset_plugged;
    bool bt_enabled;
    bool bt_discoverable;
    bool bt_scanning;
    char bt_name[64];
    NokiaHalBtDevice bt_devices[ANDROID_HAL_MAX_BT_DEVICES];
    int32_t bt_device_count;
    bool wifi_enabled;
    bool wifi_scanning;
    char wifi_connected_ssid[64];
    NokiaHalWifiNetwork wifi_networks[ANDROID_HAL_MAX_WIFI_NETS];
    int32_t wifi_network_count;
    bool hotspot_active;
    char hotspot_ssid[64];
    char hotspot_ip[48];
    int32_t hotspot_clients;
    int32_t sim_count;
    NokiaHalSimInfo sims[ANDROID_HAL_MAX_SIMS];
    char data_dir[512];
    NokiaHalKeyQueue key_queue;
    bool key_queue_inited;
    NokiaAndroidHostCallbacks callbacks;
} AndroidHalState;

static pthread_mutex_t g_android_mu = PTHREAD_MUTEX_INITIALIZER;

static AndroidHalState g_android_hal = {
    512, 640, 240, 100, 75, 100, false, NOKIA_HW_POWER_ACTIVE, false,
    false, false, NOKIA_USB_MODE_NONE,
    NOKIA_MEDIA_NONE, NOKIA_MEDIA_IDLE, 0ULL, 0ULL, 80, false,
    false, false, false, false, 1.0f,
    NOKIA_CAM_FILTER_NORMAL, NOKIA_CAM_WB_AUTO, false, false,
    NOKIA_MAIL_MODE_SMTP, false,
    98300, true, false,
    false, false, false, "Nokia 112FE",
    {{"", "", 0, NOKIA_BT_DEV_UNKNOWN, false, false}}, 0,
    false, false, "",
    {{"", "", 0, 0, NOKIA_WIFI_SEC_OPEN, false, false}}, 0,
    false, "Nokia-112FE", "192.168.43.1", 0,
    0,
    {{0, NOKIA_HAL_SIM_ABSENT, "", 0}, {1, NOKIA_HAL_SIM_ABSENT, "", 0}},
    "",
    {{{NOKIA_KEY_NONE, false, 0ULL}}, 0u, 0u, 0u},
    false,
    {0}
};

/* --- Host Callback Registration & State Injectors --- */
void nokia_android_hal_register_host_callbacks(const NokiaAndroidHostCallbacks* callbacks) {
    pthread_mutex_lock(&g_android_mu);
    if (callbacks) {
        g_android_hal.callbacks = *callbacks;
    } else {
        memset(&g_android_hal.callbacks, 0, sizeof(g_android_hal.callbacks));
    }
    pthread_mutex_unlock(&g_android_mu);
}

const NokiaAndroidHostCallbacks* nokia_android_hal_get_host_callbacks(void) {
    return &g_android_hal.callbacks;
}

static bool ensure_dir_recursive(const char* path) {
    if (!path || !path[0]) return false;
    char tmp[512];
    size_t len = strlen(path);
    if (len == 0u || len >= sizeof(tmp)) return false;
    memcpy(tmp, path, len + 1u);
    for (char* p = tmp + 1; *p; ++p) {
        if (*p == '/') {
            *p = '\0';
            if (mkdir(tmp, 0755) != 0 && errno != EEXIST) return false;
            *p = '/';
        }
    }
    if (mkdir(tmp, 0755) != 0 && errno != EEXIST) return false;
    return true;
}

void nokia_android_hal_set_data_dir(const char* path) {
    if (!path || !path[0]) return;
    pthread_mutex_lock(&g_android_mu);
    snprintf(g_android_hal.data_dir, sizeof(g_android_hal.data_dir), "%s", path);
    size_t len = strlen(g_android_hal.data_dir);
    while (len > 1u && g_android_hal.data_dir[len - 1u] == '/') {
        g_android_hal.data_dir[--len] = '\0';
    }
    ensure_dir_recursive(g_android_hal.data_dir);
    pthread_mutex_unlock(&g_android_mu);
}

const char* nokia_android_hal_get_data_dir(void) {
    pthread_mutex_lock(&g_android_mu);
    if (g_android_hal.data_dir[0] == '\0') {
        snprintf(g_android_hal.data_dir, sizeof(g_android_hal.data_dir), "./nokia_fs");
        mkdir(g_android_hal.data_dir, 0755);
    }
    pthread_mutex_unlock(&g_android_mu);
    return g_android_hal.data_dir;
}

void nokia_android_hal_set_display_info(int32_t w, int32_t h, int32_t dpi) {
    pthread_mutex_lock(&g_android_mu);
    if (w > 0) g_android_hal.phys_w = w;
    if (h > 0) g_android_hal.phys_h = h;
    if (dpi > 0) g_android_hal.dpi = dpi;
    pthread_mutex_unlock(&g_android_mu);
}

bool nokia_android_hal_push_key(NokiaKeyCode code, bool pressed, uint64_t ts_ms) {
    pthread_mutex_lock(&g_android_mu);
    if (!g_android_hal.key_queue_inited) {
        nokia_hal_key_queue_init(&g_android_hal.key_queue);
        g_android_hal.key_queue_inited = true;
    }
    bool ok = nokia_hal_key_queue_push(&g_android_hal.key_queue, code, pressed, ts_ms);
    pthread_mutex_unlock(&g_android_mu);
    return ok;
}

void nokia_android_hal_set_power_state(uint8_t battery_pct, bool charging) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.battery_pct = battery_pct > 100 ? 100 : battery_pct;
    g_android_hal.charging = charging;
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_set_usb_state(bool connected, bool data_cable, NokiaUsbMode mode) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.usb_connected = connected;
    g_android_hal.usb_data_cable = data_cable;
    g_android_hal.usb_mode = mode;
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_set_headset_plugged(bool plugged) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.headset_plugged = plugged;
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_set_mail_smtp_configured(bool configured) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.mail_smtp_configured = configured;
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_update_sim_info(
    int32_t slot,
    NokiaHalSimStatus status,
    const char* carrier,
    int32_t signal_bars,
    int32_t sim_count
) {
    pthread_mutex_lock(&g_android_mu);
    if (sim_count >= 0 && sim_count <= ANDROID_HAL_MAX_SIMS) {
        g_android_hal.sim_count = sim_count;
    }
    if (slot >= 0 && slot < ANDROID_HAL_MAX_SIMS) {
        g_android_hal.sims[slot].slot = slot;
        g_android_hal.sims[slot].status = status;
        g_android_hal.sims[slot].signal_bars = signal_bars < 0 ? 0 : (signal_bars > 5 ? 5 : signal_bars);
        snprintf(g_android_hal.sims[slot].carrier, sizeof(g_android_hal.sims[slot].carrier), "%s", carrier ? carrier : "");
    }
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_update_media_telemetry(NokiaMediaState state, uint64_t pos_ms, uint64_t dur_ms) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.media_state = state;
    g_android_hal.media_pos_ms = pos_ms;
    g_android_hal.media_dur_ms = dur_ms;
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_update_bt_devices(
    const NokiaHalBtDevice* devices,
    int32_t count,
    bool scanning,
    bool enabled,
    const char* name
) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.bt_scanning = scanning;
    g_android_hal.bt_enabled = enabled;
    if (name && name[0]) {
        snprintf(g_android_hal.bt_name, sizeof(g_android_hal.bt_name), "%s", name);
    }
    int32_t copy_n = 0;
    if (devices && count > 0) {
        copy_n = count > ANDROID_HAL_MAX_BT_DEVICES ? ANDROID_HAL_MAX_BT_DEVICES : count;
        memcpy(g_android_hal.bt_devices, devices, (size_t)copy_n * sizeof(NokiaHalBtDevice));
    }
    g_android_hal.bt_device_count = copy_n;
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_update_wifi_networks(
    const NokiaHalWifiNetwork* nets,
    int32_t count,
    bool scanning,
    bool enabled,
    const char* connected_ssid
) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.wifi_scanning = scanning;
    g_android_hal.wifi_enabled = enabled;
    snprintf(g_android_hal.wifi_connected_ssid, sizeof(g_android_hal.wifi_connected_ssid), "%s", connected_ssid ? connected_ssid : "");
    int32_t copy_n = 0;
    if (nets && count > 0) {
        copy_n = count > ANDROID_HAL_MAX_WIFI_NETS ? ANDROID_HAL_MAX_WIFI_NETS : count;
        memcpy(g_android_hal.wifi_networks, nets, (size_t)copy_n * sizeof(NokiaHalWifiNetwork));
    }
    g_android_hal.wifi_network_count = copy_n;
    pthread_mutex_unlock(&g_android_mu);
}

void nokia_android_hal_update_hotspot_state(bool active, int32_t clients, const char* ip, const char* ssid) {
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.hotspot_active = active;
    g_android_hal.hotspot_clients = clients < 0 ? 0 : clients;
    if (ip && ip[0]) {
        snprintf(g_android_hal.hotspot_ip, sizeof(g_android_hal.hotspot_ip), "%s", ip);
    }
    if (ssid && ssid[0]) {
        snprintf(g_android_hal.hotspot_ssid, sizeof(g_android_hal.hotspot_ssid), "%s", ssid);
    }
    pthread_mutex_unlock(&g_android_mu);
}

/* --- 1. Display HAL --- */
static int android_disp_init(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    if (out_w) *out_w = g_android_hal.phys_w;
    if (out_h) *out_h = g_android_hal.phys_h;
    if (out_dpi) *out_dpi = g_android_hal.dpi;
    pthread_mutex_unlock(&g_android_mu);
    return 0;
}

static void android_disp_get_info(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    if (out_w) *out_w = g_android_hal.phys_w;
    if (out_h) *out_h = g_android_hal.phys_h;
    if (out_dpi) *out_dpi = g_android_hal.dpi;
    pthread_mutex_unlock(&g_android_mu);
}

static void android_disp_present(void* ctx, const uint32_t* pixels, int32_t w, int32_t h) {
    (void)ctx; (void)pixels; (void)w; (void)h;
    /* Framebuffer presentation on Android is pulled into Surface/Bitmap by host render pass */
}

static void android_disp_brightness(void* ctx, uint8_t percent) {
    (void)ctx;
    uint8_t clamped = percent > 100 ? 100 : percent;
    void (*fn)(void*, uint8_t) = NULL;
    void* hctx = NULL;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.brightness = clamped;
    fn = g_android_hal.callbacks.on_set_brightness;
    hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, clamped);
}

static void android_disp_shutdown(void* ctx) {
    (void)ctx;
}

/* --- 2. Input HAL --- */
static bool android_input_poll(void* ctx, NokiaHalKeyEvent* out_event) {
    (void)ctx;
    if (!out_event) return false;
    pthread_mutex_lock(&g_android_mu);
    if (!g_android_hal.key_queue_inited) {
        nokia_hal_key_queue_init(&g_android_hal.key_queue);
        g_android_hal.key_queue_inited = true;
    }
    bool popped = nokia_hal_key_queue_pop(&g_android_hal.key_queue, out_event);
    pthread_mutex_unlock(&g_android_mu);
    return popped;
}

/* --- 3. Audio HAL --- */
static void android_audio_beep(void* ctx, uint32_t freq_hz, uint32_t duration_ms) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    void (*fn)(void*, uint32_t, uint32_t) = g_android_hal.callbacks.on_beep;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, freq_hz, duration_ms);
}

static void android_audio_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    uint8_t clamped = percent > 100 ? 100 : percent;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.volume = clamped;
    void (*fn)(void*, uint8_t) = g_android_hal.callbacks.on_audio_volume;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, clamped);
}

static void android_audio_stop(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    void (*fn)(void*) = g_android_hal.callbacks.on_audio_stop;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

static bool android_audio_rec_start(void* ctx, const char* out_path) {
    (void)ctx;
    if (!out_path || !out_path[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_audio_rec_start;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, out_path) : false;
}

static bool android_audio_rec_pause(void* ctx, bool paused) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, bool) = g_android_hal.callbacks.on_audio_rec_pause;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, paused) : false;
}

static bool android_audio_rec_stop(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*) = g_android_hal.callbacks.on_audio_rec_stop;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : false;
}

static int32_t android_audio_rec_amp(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    int32_t (*fn)(void*) = g_android_hal.callbacks.on_audio_rec_amplitude;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : 0;
}

static bool android_audio_set_eq_preset(void* ctx, int32_t preset_index) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, int32_t) = g_android_hal.callbacks.on_audio_set_eq_preset;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, preset_index) : false;
}

/* --- 4. Storage HAL (POSIX sandboxed inside Android filesDir) --- */
static bool safe_android_path(const char* rel_path, char* out, size_t cap) {
    if (!rel_path || !rel_path[0] || rel_path[0] == '/' ||
        strchr(rel_path, '\\') != NULL || strstr(rel_path, "..") != NULL) {
        return false;
    }
    const char* base = nokia_android_hal_get_data_dir();
    int n = snprintf(out, cap, "%s/%s", base, rel_path);
    return n > 0 && (size_t)n < cap;
}

static bool ensure_android_parent_dirs(const char* full_path, size_t base_len) {
    char tmp[768];
    size_t len = strlen(full_path);
    if (len == 0u || len >= sizeof(tmp)) return false;
    memcpy(tmp, full_path, len + 1u);
    size_t start = base_len > 1u ? base_len + 1u : 1u;
    for (char* p = tmp + start; *p; ++p) {
        if (*p == '/') {
            *p = '\0';
            if (mkdir(tmp, 0755) != 0 && errno != EEXIST) return false;
            *p = '/';
        }
    }
    return true;
}

static bool android_storage_exists(void* ctx, const char* rel_path) {
    (void)ctx;
    char buf[768];
    if (!safe_android_path(rel_path, buf, sizeof(buf))) return false;
    return access(buf, F_OK) == 0;
}

static int32_t android_storage_read(void* ctx, const char* rel_path, uint8_t* out_buf, size_t max_len) {
    (void)ctx;
    if (!out_buf || max_len == 0u) return -1;
    if (max_len > 0x7FFFFFFFu) max_len = 0x7FFFFFFFu;
    char buf[768];
    if (!safe_android_path(rel_path, buf, sizeof(buf))) return -1;
    int fd = open(buf, O_RDONLY);
    if (fd < 0) return -1;
    size_t total = 0u;
    while (total < max_len) {
        ssize_t r = read(fd, out_buf + total, max_len - total);
        if (r < 0) {
            if (errno == EINTR) continue;
            close(fd);
            return -1;
        }
        if (r == 0) break;
        total += (size_t)r;
    }
    close(fd);
    return (int32_t)total;
}

static bool android_storage_write(void* ctx, const char* rel_path, const uint8_t* data, size_t len) {
    (void)ctx;
    if (!data && len > 0u) return false;
    const char* base = nokia_android_hal_get_data_dir();
    if (!ensure_dir_recursive(base)) return false;
    char buf[768];
    if (!safe_android_path(rel_path, buf, sizeof(buf))) return false;
    if (!ensure_android_parent_dirs(buf, strlen(base))) return false;
    int fd = open(buf, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) return false;
    size_t total = 0u;
    while (total < len) {
        ssize_t w = write(fd, data + total, len - total);
        if (w < 0) {
            if (errno == EINTR) continue;
            close(fd);
            return false;
        }
        total += (size_t)w;
    }
    close(fd);
    return true;
}

static bool android_storage_remove(void* ctx, const char* rel_path) {
    (void)ctx;
    char buf[768];
    if (!safe_android_path(rel_path, buf, sizeof(buf))) return false;
    return unlink(buf) == 0;
}

static uint64_t android_storage_avail(void* ctx) {
    (void)ctx;
    const char* base = nokia_android_hal_get_data_dir();
    struct statvfs st;
    if (statvfs(base, &st) != 0) return 0ULL;
    return (uint64_t)st.f_bavail * (uint64_t)st.f_frsize;
}

static const char* android_storage_get_data_dir(void* ctx) {
    (void)ctx;
    return nokia_android_hal_get_data_dir();
}

/* --- 5. Power Management HAL --- */
static uint8_t android_power_battery(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    uint8_t pct = g_android_hal.battery_pct;
    pthread_mutex_unlock(&g_android_mu);
    return pct;
}

static bool android_power_charging(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool chg = g_android_hal.charging;
    pthread_mutex_unlock(&g_android_mu);
    return chg;
}

static void android_power_set_mode(void* ctx, NokiaHwPowerMode mode) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.power_mode = mode;
    pthread_mutex_unlock(&g_android_mu);
}

static void android_power_vibrate(void* ctx, uint32_t duration_ms) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    void (*fn)(void*, uint32_t) = g_android_hal.callbacks.on_vibrate;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, duration_ms);
}

static void android_power_set_torch(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.torch_on = enabled;
    void (*fn)(void*, bool) = g_android_hal.callbacks.on_set_torch;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, enabled);
}

static bool android_power_get_torch(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool on = g_android_hal.torch_on;
    pthread_mutex_unlock(&g_android_mu);
    return on;
}

static void android_power_shutdown(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.torch_on = false;
    g_android_hal.power_mode = NOKIA_HW_POWER_OFF;
    void (*fn)(void*) = g_android_hal.callbacks.on_shutdown;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

/* --- 6. Timer / Clock HAL --- */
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

/* --- 7. USB HAL --- */
static bool android_usb_connected(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool c = g_android_hal.usb_connected;
    pthread_mutex_unlock(&g_android_mu);
    return c;
}

static bool android_usb_data_cable(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool d = g_android_hal.usb_data_cable;
    pthread_mutex_unlock(&g_android_mu);
    return d;
}

static NokiaUsbMode android_usb_get_mode(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    NokiaUsbMode m = g_android_hal.usb_mode;
    pthread_mutex_unlock(&g_android_mu);
    return m;
}

static bool android_usb_set_mode(void* ctx, NokiaUsbMode mode) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.usb_mode = mode;
    bool (*fn)(void*, NokiaUsbMode) = g_android_hal.callbacks.on_usb_set_mode;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, mode) : true;
}

/* --- 8. Media HAL --- */
static bool android_media_open(void* ctx, const char* path, NokiaMediaKind kind) {
    (void)ctx;
    if (!path || !path[0] || kind == NOKIA_MEDIA_NONE) return false;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.media_kind = kind;
    g_android_hal.media_state = NOKIA_MEDIA_STOPPED;
    g_android_hal.media_pos_ms = 0ULL;
    bool (*fn)(void*, const char*, NokiaMediaKind) = g_android_hal.callbacks.on_media_open;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, path, kind) : true;
}

static bool android_media_play(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    if (g_android_hal.media_kind == NOKIA_MEDIA_NONE) {
        pthread_mutex_unlock(&g_android_mu);
        return false;
    }
    g_android_hal.media_state = NOKIA_MEDIA_PLAYING;
    bool (*fn)(void*) = g_android_hal.callbacks.on_media_play;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : true;
}

static bool android_media_pause(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    if (g_android_hal.media_state != NOKIA_MEDIA_PLAYING) {
        pthread_mutex_unlock(&g_android_mu);
        return false;
    }
    g_android_hal.media_state = NOKIA_MEDIA_PAUSED;
    bool (*fn)(void*) = g_android_hal.callbacks.on_media_pause;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : true;
}

static void android_media_stop(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.media_state = NOKIA_MEDIA_STOPPED;
    g_android_hal.media_pos_ms = 0ULL;
    void (*fn)(void*) = g_android_hal.callbacks.on_media_stop;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

static bool android_media_seek(void* ctx, uint64_t position_ms) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.media_pos_ms = position_ms;
    bool (*fn)(void*, uint64_t) = g_android_hal.callbacks.on_media_seek;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, position_ms) : true;
}

static void android_media_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    uint8_t clamped = percent > 100 ? 100 : percent;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.media_volume = clamped;
    void (*fn)(void*, uint8_t) = g_android_hal.callbacks.on_media_set_volume;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, clamped);
}

static void android_media_muted(void* ctx, bool muted) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.media_muted = muted;
    void (*fn)(void*, bool) = g_android_hal.callbacks.on_media_set_muted;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, muted);
}

static NokiaMediaState android_media_state(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    NokiaMediaState st = g_android_hal.media_state;
    pthread_mutex_unlock(&g_android_mu);
    return st;
}

static uint64_t android_media_pos(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    uint64_t pos = g_android_hal.media_pos_ms;
    pthread_mutex_unlock(&g_android_mu);
    return pos;
}

static uint64_t android_media_dur(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    uint64_t dur = g_android_hal.media_dur_ms;
    pthread_mutex_unlock(&g_android_mu);
    return dur;
}

static int32_t android_media_thumb(void* ctx, const char* path, uint32_t* out_rgba, int32_t w, int32_t h) {
    (void)ctx; (void)path; (void)out_rgba; (void)w; (void)h;
    return -1;
}

/* --- 9. Camera HAL --- */
static bool android_cam_available(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*) = g_android_hal.callbacks.on_cam_available;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : true;
}

static bool android_cam_open(void* ctx, bool front_lens) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_open = true;
    g_android_hal.camera_front = front_lens;
    g_android_hal.camera_rec_paused = false;
    bool (*fn)(void*, bool) = g_android_hal.callbacks.on_cam_open;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, front_lens) : true;
}

static void android_cam_close(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_open = false;
    g_android_hal.camera_recording = false;
    g_android_hal.camera_rec_paused = false;
    void (*fn)(void*) = g_android_hal.callbacks.on_cam_close;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

static bool android_cam_photo(void* ctx, const char* out_path) {
    (void)ctx;
    if (!out_path || !out_path[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    bool is_open = g_android_hal.camera_open;
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_cam_capture_photo;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (!is_open) return false;
    return fn ? fn(hctx, out_path) : true;
}

static bool android_cam_start_rec(void* ctx, const char* out_path) {
    (void)ctx;
    if (!out_path || !out_path[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    if (!g_android_hal.camera_open) {
        pthread_mutex_unlock(&g_android_mu);
        return false;
    }
    g_android_hal.camera_recording = true;
    g_android_hal.camera_rec_paused = false;
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_cam_start_rec;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, out_path) : true;
}

static bool android_cam_stop_rec(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_recording = false;
    g_android_hal.camera_rec_paused = false;
    bool (*fn)(void*) = g_android_hal.callbacks.on_cam_stop_rec;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : true;
}

static bool android_cam_pause_rec(void* ctx, bool paused) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    if (!g_android_hal.camera_open || !g_android_hal.camera_recording) {
        pthread_mutex_unlock(&g_android_mu);
        return false;
    }
    bool (*fn)(void*, bool) = g_android_hal.callbacks.on_cam_pause_rec;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    const bool ok = fn ? fn(hctx, paused) : true;
    if (ok) {
        pthread_mutex_lock(&g_android_mu);
        if (g_android_hal.camera_open && g_android_hal.camera_recording) {
            g_android_hal.camera_rec_paused = paused;
        }
        pthread_mutex_unlock(&g_android_mu);
    }
    return ok;
}

static void android_cam_zoom(void* ctx, float zoom_ratio) {
    (void)ctx;
    float clamped = zoom_ratio < 1.0f ? 1.0f : (zoom_ratio > 8.0f ? 8.0f : zoom_ratio);
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_zoom = clamped;
    void (*fn)(void*, float) = g_android_hal.callbacks.on_cam_zoom;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, clamped);
}

static bool android_cam_switch(void* ctx, bool front_lens) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_front = front_lens;
    bool (*fn)(void*, bool) = g_android_hal.callbacks.on_cam_switch_lens;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, front_lens) : true;
}

static void android_cam_filter(void* ctx, NokiaCameraFilter filter) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_filter = filter;
    void (*fn)(void*, NokiaCameraFilter) = g_android_hal.callbacks.on_cam_filter;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, filter);
}

static void android_cam_wb(void* ctx, NokiaCameraWhiteBalance wb) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_wb = wb;
    void (*fn)(void*, NokiaCameraWhiteBalance) = g_android_hal.callbacks.on_cam_wb;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, wb);
}

static void android_cam_night(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_night = enabled;
    void (*fn)(void*, bool) = g_android_hal.callbacks.on_cam_night;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, enabled);
}

static void android_cam_flash(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.camera_flash = enabled;
    void (*fn)(void*, bool) = g_android_hal.callbacks.on_cam_flash;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, enabled);
}

/* --- 10. SMTP Email HAL --- */
static NokiaMailAppMode android_mail_get_mode(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    NokiaMailAppMode m = g_android_hal.mail_mode;
    pthread_mutex_unlock(&g_android_mu);
    return m;
}

static bool android_mail_set_mode(void* ctx, NokiaMailAppMode mode) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.mail_mode = mode;
    pthread_mutex_unlock(&g_android_mu);
    return true;
}

static bool android_mail_is_smtp_configured(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool cfg = g_android_hal.mail_smtp_configured;
    pthread_mutex_unlock(&g_android_mu);
    return cfg;
}

static bool android_mail_send_smtp(void* ctx, const char* host, int32_t port, int32_t security, const char* username, const char* password, const char* from_email, const char* to_email, const char* rfc5322_body) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*, int32_t, int32_t, const char*, const char*, const char*, const char*, const char*) = g_android_hal.callbacks.on_mail_send_smtp;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, host, port, security, username, password, from_email, to_email, rfc5322_body) : false;
}

static bool android_mail_sync_imap(void* ctx, const char* host, int32_t port, const char* username, const char* password, int32_t max_messages, char* out_json, size_t max_len) {
    (void)ctx;
    if (out_json && max_len > 0u) out_json[0] = '\0';
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*, int32_t, const char*, const char*, int32_t, char*, size_t) = g_android_hal.callbacks.on_mail_sync_imap;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, host, port, username, password, max_messages, out_json, max_len) : false;
}

/* --- 11. Radio HAL --- */
static bool android_radio_available(void* ctx) {
    (void)ctx;
    return access("/dev/radio0", F_OK) == 0 || access("/dev/fm", F_OK) == 0;
}

static bool android_radio_open(void* ctx) {
    return android_radio_available(ctx);
}

static void android_radio_close(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.radio_muted = true;
    pthread_mutex_unlock(&g_android_mu);
}

static bool android_radio_set_freq(void* ctx, int32_t freq_khz) {
    if (freq_khz < 87500) freq_khz = 87500;
    if (freq_khz > 108000) freq_khz = 108000;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.radio_freq_khz = freq_khz;
    pthread_mutex_unlock(&g_android_mu);
    return android_radio_available(ctx);
}

static int32_t android_radio_get_freq(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    int32_t f = g_android_hal.radio_freq_khz;
    pthread_mutex_unlock(&g_android_mu);
    return f;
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
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.radio_muted = muted;
    pthread_mutex_unlock(&g_android_mu);
    return android_radio_available(ctx);
}

static bool android_radio_is_headset_plugged(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool plugged = g_android_hal.headset_plugged;
    pthread_mutex_unlock(&g_android_mu);
    return plugged;
}

static bool android_radio_play_stream(void* ctx, const char* url) {
    (void)ctx;
    if (!url || !url[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_radio_play_stream;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, url) : false;
}

static void android_radio_stop_stream(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    void (*fn)(void*) = g_android_hal.callbacks.on_radio_stop_stream;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

static bool android_radio_fetch_directory(void* ctx, const char* country_code, const char* query, char* out_json, size_t max_len) {
    (void)ctx;
    if (out_json && max_len > 0u) out_json[0] = '\0';
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*, const char*, char*, size_t) = g_android_hal.callbacks.on_radio_fetch_directory;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, country_code, query, out_json, max_len) : false;
}

/* --- 12. Bluetooth HAL --- */
static bool android_bt_available(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*) = g_android_hal.callbacks.on_bt_available;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : true;
}

static bool android_bt_is_enabled(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool e = g_android_hal.bt_enabled;
    pthread_mutex_unlock(&g_android_mu);
    return e;
}

static bool android_bt_set_enabled(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.bt_enabled = enabled;
    if (!enabled) {
        g_android_hal.bt_discoverable = false;
        g_android_hal.bt_scanning = false;
    }
    bool (*fn)(void*, bool) = g_android_hal.callbacks.on_bt_set_enabled;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, enabled) : true;
}

static bool android_bt_set_discoverable(void* ctx, bool discoverable, uint32_t timeout_sec) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool en = g_android_hal.bt_enabled;
    g_android_hal.bt_discoverable = en && discoverable;
    bool (*fn)(void*, bool, uint32_t) = g_android_hal.callbacks.on_bt_set_discoverable;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (!en) return false;
    return fn ? fn(hctx, discoverable, timeout_sec) : true;
}

static bool android_bt_set_name(void* ctx, const char* name) {
    (void)ctx;
    if (!name || !name[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    snprintf(g_android_hal.bt_name, sizeof(g_android_hal.bt_name), "%s", name);
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_bt_set_name;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, name) : true;
}

static bool android_bt_start_scan(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    if (!g_android_hal.bt_enabled) {
        pthread_mutex_unlock(&g_android_mu);
        return false;
    }
    g_android_hal.bt_scanning = true;
    bool (*fn)(void*) = g_android_hal.callbacks.on_bt_start_scan;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : true;
}

static void android_bt_stop_scan(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.bt_scanning = false;
    void (*fn)(void*) = g_android_hal.callbacks.on_bt_stop_scan;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

static bool android_bt_is_scanning(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool s = g_android_hal.bt_scanning;
    pthread_mutex_unlock(&g_android_mu);
    return s;
}

static int32_t android_bt_get_devices(void* ctx, NokiaHalBtDevice* out_devices, int32_t max_count) {
    (void)ctx;
    if (!out_devices || max_count <= 0) return 0;
    pthread_mutex_lock(&g_android_mu);
    int32_t n = g_android_hal.bt_device_count < max_count ? g_android_hal.bt_device_count : max_count;
    if (n > 0) {
        memcpy(out_devices, g_android_hal.bt_devices, (size_t)n * sizeof(NokiaHalBtDevice));
    }
    pthread_mutex_unlock(&g_android_mu);
    return n;
}

static bool android_bt_pair(void* ctx, const char* addr) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_bt_pair;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, addr) : false;
}

static bool android_bt_unpair(void* ctx, const char* addr) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_bt_unpair;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, addr) : false;
}

static bool android_bt_connect(void* ctx, const char* addr) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_bt_connect;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, addr) : false;
}

static void android_bt_disconnect(void* ctx, const char* addr) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    void (*fn)(void*, const char*) = g_android_hal.callbacks.on_bt_disconnect;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, addr);
}

static bool android_bt_send_file(void* ctx, const char* addr, const char* file_path) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*, const char*) = g_android_hal.callbacks.on_bt_send_file;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, addr, file_path) : false;
}

/* --- 13. Wi-Fi & 14. Hotspot HAL --- */
static bool android_wifi_available(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*) = g_android_hal.callbacks.on_wifi_available;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : false;
}

static bool android_wifi_is_enabled(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool e = g_android_hal.wifi_enabled;
    pthread_mutex_unlock(&g_android_mu);
    return e;
}

static bool android_wifi_set_enabled(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.wifi_enabled = enabled;
    if (!enabled) {
        g_android_hal.wifi_scanning = false;
        g_android_hal.wifi_connected_ssid[0] = '\0';
    }
    bool (*fn)(void*, bool) = g_android_hal.callbacks.on_wifi_set_enabled;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, enabled) : true;
}

static bool android_wifi_start_scan(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.wifi_scanning = true;
    bool (*fn)(void*) = g_android_hal.callbacks.on_wifi_start_scan;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : false;
}

static bool android_wifi_is_scanning(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool s = g_android_hal.wifi_scanning;
    pthread_mutex_unlock(&g_android_mu);
    return s;
}

static int32_t android_wifi_get_networks(void* ctx, NokiaHalWifiNetwork* out_networks, int32_t max_count) {
    (void)ctx;
    if (!out_networks || max_count <= 0) return 0;
    pthread_mutex_lock(&g_android_mu);
    int32_t n = g_android_hal.wifi_network_count < max_count ? g_android_hal.wifi_network_count : max_count;
    if (n > 0) {
        memcpy(out_networks, g_android_hal.wifi_networks, (size_t)n * sizeof(NokiaHalWifiNetwork));
    }
    pthread_mutex_unlock(&g_android_mu);
    return n;
}

static bool android_wifi_get_connected_ssid(void* ctx, char* out_ssid, size_t max_len) {
    (void)ctx;
    if (!out_ssid || max_len == 0u) return false;
    pthread_mutex_lock(&g_android_mu);
    bool has = g_android_hal.wifi_connected_ssid[0] != '\0';
    if (has) {
        snprintf(out_ssid, max_len, "%s", g_android_hal.wifi_connected_ssid);
    } else {
        out_ssid[0] = '\0';
    }
    pthread_mutex_unlock(&g_android_mu);
    return has;
}

static bool android_wifi_connect_network(void* ctx, const char* ssid, const char* password, NokiaWifiSecurity security) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*, const char*, NokiaWifiSecurity) = g_android_hal.callbacks.on_wifi_connect;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, ssid, password, security) : false;
}

static void android_wifi_disconnect(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.wifi_connected_ssid[0] = '\0';
    void (*fn)(void*) = g_android_hal.callbacks.on_wifi_disconnect;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

static bool android_wifi_forget_network(void* ctx, const char* ssid) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, const char*) = g_android_hal.callbacks.on_wifi_forget;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, ssid) : false;
}

static bool android_hotspot_available(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*) = g_android_hal.callbacks.on_hotspot_available;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : false;
}

static bool android_hotspot_is_active(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool a = g_android_hal.hotspot_active;
    pthread_mutex_unlock(&g_android_mu);
    return a;
}

static bool android_hotspot_set_enabled(void* ctx, bool enabled, const char* ssid, const char* password, const char* security) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    g_android_hal.hotspot_active = enabled;
    if (enabled && ssid && ssid[0] != '\0') {
        snprintf(g_android_hal.hotspot_ssid, sizeof(g_android_hal.hotspot_ssid), "%s", ssid);
    }
    bool (*fn)(void*, bool, const char*, const char*, const char*) = g_android_hal.callbacks.on_hotspot_set_enabled;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, enabled, ssid, password, security) : true;
}

static int32_t android_hotspot_get_client_count(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    int32_t c = g_android_hal.hotspot_clients;
    pthread_mutex_unlock(&g_android_mu);
    return c;
}

static bool android_hotspot_get_ip_address(void* ctx, char* out_ip, size_t max_len) {
    (void)ctx;
    if (!out_ip || max_len == 0u) return false;
    pthread_mutex_lock(&g_android_mu);
    bool act = g_android_hal.hotspot_active;
    if (act) {
        snprintf(out_ip, max_len, "%s", g_android_hal.hotspot_ip);
    } else {
        out_ip[0] = '\0';
    }
    pthread_mutex_unlock(&g_android_mu);
    return act;
}

/* --- 15. Telephony HAL --- */
static int32_t android_tel_get_sim_count(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    int32_t c = g_android_hal.sim_count;
    pthread_mutex_unlock(&g_android_mu);
    return c;
}

static NokiaHalSimInfo android_tel_get_sim_info(void* ctx, int32_t slot) {
    (void)ctx;
    NokiaHalSimInfo info;
    memset(&info, 0, sizeof(info));
    info.slot = slot;
    info.status = NOKIA_HAL_SIM_ABSENT;
    pthread_mutex_lock(&g_android_mu);
    if (slot >= 0 && slot < ANDROID_HAL_MAX_SIMS) {
        info = g_android_hal.sims[slot];
    }
    pthread_mutex_unlock(&g_android_mu);
    return info;
}

static bool android_tel_is_valid_imei(const char* s) {
    if (!s) return false;
    size_t len = strlen(s);
    if (len < 14u || len > 17u) return false;
    for (size_t i = 0u; i < len; ++i) {
        if (s[i] < '0' || s[i] > '9') return false;
    }
    return true;
}

static bool android_tel_get_imei(void* ctx, char* out_imei, size_t max_len) {
    (void)ctx;
    if (!out_imei || max_len == 0u) return false;
    out_imei[0] = '\0';
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, char*, size_t) = g_android_hal.callbacks.on_tel_get_imei;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (!fn) return false;
    if (!fn(hctx, out_imei, max_len)) {
        out_imei[0] = '\0';
        return false;
    }
    out_imei[max_len - 1u] = '\0';
    if (!android_tel_is_valid_imei(out_imei)) {
        out_imei[0] = '\0';
        return false;
    }
    return true;
}

static bool android_tel_place_call(void* ctx, int32_t sim_slot, const char* number) {
    (void)ctx;
    if (!number || !number[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, int32_t, const char*) = g_android_hal.callbacks.on_tel_place_call;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, sim_slot, number) : true;
}

static void android_tel_end_call(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    void (*fn)(void*) = g_android_hal.callbacks.on_tel_end_call;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx);
}

static bool android_tel_send_dtmf(void* ctx, char digit) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, char) = g_android_hal.callbacks.on_tel_send_dtmf;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, digit) : (digit != '\0');
}

static bool android_tel_send_sms(void* ctx, int32_t sim_slot, const char* number, const char* text) {
    (void)ctx;
    if (!number || !number[0] || !text) return false;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, int32_t, const char*, const char*) = g_android_hal.callbacks.on_tel_send_sms;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, sim_slot, number, text) : false;
}

static bool android_tel_send_ussd(void* ctx, int32_t sim_slot, const char* code, char* out_resp, size_t max_len) {
    (void)ctx;
    if (out_resp && max_len > 0u) out_resp[0] = '\0';
    if (!code || !code[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, int32_t, const char*, char*, size_t) = g_android_hal.callbacks.on_tel_send_ussd;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, sim_slot, code, out_resp, max_len) : false;
}

static bool android_tel_send_mms(void* ctx, int32_t sim_slot, const char* number, const char* text, const char* att_path, const char* mime) {
    (void)ctx;
    if (!number || !number[0]) return false;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, int32_t, const char*, const char*, const char*, const char*) = g_android_hal.callbacks.on_tel_send_mms;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, sim_slot, number, text ? text : "", att_path ? att_path : "", mime ? mime : "") : false;
}

static bool android_tel_set_call_divert(void* ctx, int32_t sim_slot, int32_t mode, bool enabled, const char* target) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, int32_t, int32_t, bool, const char*) = g_android_hal.callbacks.on_tel_set_call_divert;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, sim_slot, mode, enabled, target ? target : "") : false;
}

static bool android_tel_set_call_barring(void* ctx, int32_t sim_slot, int32_t mode, bool enabled, const char* pin) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, int32_t, int32_t, bool, const char*) = g_android_hal.callbacks.on_tel_set_call_barring;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, sim_slot, mode, enabled, pin ? pin : "") : false;
}

static bool android_loc_available(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*) = g_android_hal.callbacks.on_loc_available;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx) : false;
}

static bool android_loc_get_fix(void* ctx, double* out_lat, double* out_lon, float* out_acc_m, char* out_status, size_t status_cap) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, double*, double*, float*, uint64_t*) = g_android_hal.callbacks.on_loc_get_fix;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (!fn) {
        if (out_status && status_cap > 0u) snprintf(out_status, status_cap, "Unavailable");
        return false;
    }
    uint64_t ts = 0ULL;
    const bool ok = fn(hctx, out_lat, out_lon, out_acc_m, &ts);
    if (out_status && status_cap > 0u) {
        snprintf(out_status, status_cap, ok ? "GPS Fix" : "No fix");
    }
    return ok;
}

/* --- 16. Thin Host Surface & Action Dispatch HAL --- */
static void android_host_set_surface_mode(void* ctx, NokiaHostSurfaceMode mode, const char* arg, bool front_lens, bool landscape) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    void (*fn)(void*, NokiaHostSurfaceMode, const char*, bool, bool) = g_android_hal.callbacks.on_host_set_surface_mode;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    if (fn) fn(hctx, mode, arg ? arg : "", front_lens, landscape);
}

static bool android_host_request_action(void* ctx, NokiaHostAction action, const char* arg1, const char* arg2) {
    (void)ctx;
    pthread_mutex_lock(&g_android_mu);
    bool (*fn)(void*, NokiaHostAction, const char*, const char*) = g_android_hal.callbacks.on_host_request_action;
    void* hctx = g_android_hal.callbacks.host_ctx;
    pthread_mutex_unlock(&g_android_mu);
    return fn ? fn(hctx, action, arg1 ? arg1 : "", arg2 ? arg2 : "") : false;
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
    dev.audio.rec_start = android_audio_rec_start;
    dev.audio.rec_pause = android_audio_rec_pause;
    dev.audio.rec_stop = android_audio_rec_stop;
    dev.audio.rec_get_amplitude = android_audio_rec_amp;
    dev.audio.set_eq_preset = android_audio_set_eq_preset;

    dev.storage.exists = android_storage_exists;
    dev.storage.read_bytes = android_storage_read;
    dev.storage.write_bytes = android_storage_write;
    dev.storage.remove_file = android_storage_remove;
    dev.storage.available_bytes = android_storage_avail;
    dev.storage.get_data_dir = android_storage_get_data_dir;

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
    dev.camera.pause_recording = android_cam_pause_rec;
    dev.camera.set_zoom = android_cam_zoom;
    dev.camera.switch_lens = android_cam_switch;
    dev.camera.set_filter = android_cam_filter;
    dev.camera.set_white_balance = android_cam_wb;
    dev.camera.set_night_mode = android_cam_night;
    dev.camera.set_flash = android_cam_flash;

    dev.mail.get_mode = android_mail_get_mode;
    dev.mail.set_mode = android_mail_set_mode;
    dev.mail.is_smtp_configured = android_mail_is_smtp_configured;
    dev.mail.send_smtp = android_mail_send_smtp;
    dev.mail.sync_imap = android_mail_sync_imap;

    dev.radio.is_available = android_radio_available;
    dev.radio.open = android_radio_open;
    dev.radio.close = android_radio_close;
    dev.radio.set_frequency_khz = android_radio_set_freq;
    dev.radio.get_frequency_khz = android_radio_get_freq;
    dev.radio.seek = android_radio_seek;
    dev.radio.get_signal_rssi = android_radio_signal;
    dev.radio.set_muted = android_radio_set_muted;
    dev.radio.is_headset_plugged = android_radio_is_headset_plugged;
    dev.radio.play_stream = android_radio_play_stream;
    dev.radio.stop_stream = android_radio_stop_stream;
    dev.radio.fetch_directory = android_radio_fetch_directory;

    dev.bluetooth.is_available = android_bt_available;
    dev.bluetooth.is_enabled = android_bt_is_enabled;
    dev.bluetooth.set_enabled = android_bt_set_enabled;
    dev.bluetooth.set_discoverable = android_bt_set_discoverable;
    dev.bluetooth.set_name = android_bt_set_name;
    dev.bluetooth.start_scan = android_bt_start_scan;
    dev.bluetooth.stop_scan = android_bt_stop_scan;
    dev.bluetooth.is_scanning = android_bt_is_scanning;
    dev.bluetooth.get_devices = android_bt_get_devices;
    dev.bluetooth.pair_device = android_bt_pair;
    dev.bluetooth.unpair_device = android_bt_unpair;
    dev.bluetooth.connect_device = android_bt_connect;
    dev.bluetooth.disconnect_device = android_bt_disconnect;
    dev.bluetooth.send_file = android_bt_send_file;

    dev.wifi.is_available = android_wifi_available;
    dev.wifi.is_enabled = android_wifi_is_enabled;
    dev.wifi.set_enabled = android_wifi_set_enabled;
    dev.wifi.start_scan = android_wifi_start_scan;
    dev.wifi.is_scanning = android_wifi_is_scanning;
    dev.wifi.get_networks = android_wifi_get_networks;
    dev.wifi.get_connected_ssid = android_wifi_get_connected_ssid;
    dev.wifi.connect_network = android_wifi_connect_network;
    dev.wifi.disconnect = android_wifi_disconnect;
    dev.wifi.forget_network = android_wifi_forget_network;

    dev.hotspot.is_available = android_hotspot_available;
    dev.hotspot.is_active = android_hotspot_is_active;
    dev.hotspot.set_enabled = android_hotspot_set_enabled;
    dev.hotspot.get_client_count = android_hotspot_get_client_count;
    dev.hotspot.get_ip_address = android_hotspot_get_ip_address;

    dev.telephony.get_sim_count = android_tel_get_sim_count;
    dev.telephony.get_sim_info = android_tel_get_sim_info;
    dev.telephony.get_imei = android_tel_get_imei;
    dev.telephony.place_call = android_tel_place_call;
    dev.telephony.end_call = android_tel_end_call;
    dev.telephony.send_dtmf = android_tel_send_dtmf;
    dev.telephony.send_sms = android_tel_send_sms;
    dev.telephony.send_ussd = android_tel_send_ussd;
    dev.telephony.send_mms = android_tel_send_mms;
    dev.telephony.set_call_divert = android_tel_set_call_divert;
    dev.telephony.set_call_barring = android_tel_set_call_barring;

    dev.location.is_available = android_loc_available;
    dev.location.get_fix = android_loc_get_fix;

    dev.host.set_surface_mode = android_host_set_surface_mode;
    dev.host.request_action = android_host_request_action;

    return dev;
}
