#include "../../hal/nokia_hal.h"

#include <fcntl.h>
#include <linux/fb.h>
#include <linux/input.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <time.h>
#include <unistd.h>

typedef struct LinuxHwState {
    int fb_fd;
    int input_fd;
    uint32_t* fb_ptr;
    size_t fb_bytes;
    int32_t fb_w;
    int32_t fb_h;
    int32_t dpi;
    uint8_t brightness;
    uint8_t volume;
    NokiaHwPowerMode power_mode;
    bool torch_on;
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
} LinuxHwState;

static LinuxHwState g_hw = {
    -1, -1, NULL, 0, 240, 320, 160, 100, 75, NOKIA_HW_POWER_ACTIVE, false, NOKIA_USB_MODE_NONE,
    NOKIA_MEDIA_NONE, NOKIA_MEDIA_IDLE, 0ULL, 0ULL, 80, false,
    false, false, false, 1.0f, NOKIA_CAM_FILTER_NORMAL, NOKIA_CAM_WB_AUTO, false, false,
    NOKIA_MAIL_MODE_GMAIL_WEB
};

/* --- 1. Display HAL --- */
static int linux_disp_init(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    g_hw.fb_fd = open("/dev/fb0", O_RDWR);
    if (g_hw.fb_fd >= 0) {
        struct fb_var_screeninfo vinfo;
        if (ioctl(g_hw.fb_fd, FBIOGET_VSCREENINFO, &vinfo) == 0 && vinfo.xres > 0 && vinfo.yres > 0) {
            g_hw.fb_w = (int32_t)vinfo.xres;
            g_hw.fb_h = (int32_t)vinfo.yres;
            g_hw.fb_bytes = (size_t)vinfo.xres * (size_t)vinfo.yres * (size_t)(vinfo.bits_per_pixel / 8);
            void* m = mmap(NULL, g_hw.fb_bytes, PROT_READ | PROT_WRITE, MAP_SHARED, g_hw.fb_fd, 0);
            g_hw.fb_ptr = (m == MAP_FAILED) ? NULL : (uint32_t*)m;
        }
    }
    g_hw.input_fd = open("/dev/input/event0", O_RDONLY | O_NONBLOCK);
    if (out_w) *out_w = g_hw.fb_w;
    if (out_h) *out_h = g_hw.fb_h;
    if (out_dpi) *out_dpi = g_hw.dpi;
    return 0;
}

static void linux_disp_get_info(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    if (out_w) *out_w = g_hw.fb_w;
    if (out_h) *out_h = g_hw.fb_h;
    if (out_dpi) *out_dpi = g_hw.dpi;
}

static void linux_disp_present(void* ctx, const uint32_t* pixels, int32_t w, int32_t h) {
    (void)ctx;
    if (!g_hw.fb_ptr || !pixels) return;
    int32_t cw = w < g_hw.fb_w ? w : g_hw.fb_w;
    int32_t ch = h < g_hw.fb_h ? h : g_hw.fb_h;
    for (int32_t y = 0; y < ch; ++y) {
        memcpy(g_hw.fb_ptr + y * g_hw.fb_w, pixels + y * w, (size_t)cw * sizeof(uint32_t));
    }
}

static void linux_disp_brightness(void* ctx, uint8_t percent) {
    (void)ctx;
    g_hw.brightness = percent > 100 ? 100 : percent;
}

static void linux_disp_shutdown(void* ctx) {
    (void)ctx;
    if (g_hw.fb_ptr && g_hw.fb_bytes > 0) {
        munmap(g_hw.fb_ptr, g_hw.fb_bytes);
        g_hw.fb_ptr = NULL;
    }
    if (g_hw.fb_fd >= 0) { close(g_hw.fb_fd); g_hw.fb_fd = -1; }
    if (g_hw.input_fd >= 0) { close(g_hw.input_fd); g_hw.input_fd = -1; }
}

/* --- 2. Keypad / Input HAL --- */
static bool linux_input_poll(void* ctx, NokiaHalKeyEvent* out_event) {
    (void)ctx;
    if (g_hw.input_fd < 0 || !out_event) return false;
    struct input_event ev;
    while (read(g_hw.input_fd, &ev, sizeof(ev)) == (ssize_t)sizeof(ev)) {
        if (ev.type == EV_KEY && (ev.value == 0 || ev.value == 1)) {
            NokiaKeyCode code = NOKIA_KEY_NONE;
            switch (ev.code) {
                case KEY_UP: code = NOKIA_KEY_UP; break;
                case KEY_DOWN: code = NOKIA_KEY_DOWN; break;
                case KEY_LEFT: code = NOKIA_KEY_LEFT; break;
                case KEY_RIGHT: code = NOKIA_KEY_RIGHT; break;
                case KEY_ENTER:
                case KEY_OK:
                case KEY_KPENTER: code = NOKIA_KEY_SELECT; break;
                case KEY_F1: code = NOKIA_KEY_SOFT_LEFT; break;
                case KEY_F2: code = NOKIA_KEY_SOFT_RIGHT; break;
                case KEY_PHONE: code = NOKIA_KEY_CALL; break;
                case KEY_BACKSPACE:
                case KEY_ESC: code = NOKIA_KEY_END; break;
                case KEY_0:
                case KEY_NUMERIC_0: code = NOKIA_KEY_NUM_0; break;
                case KEY_1:
                case KEY_NUMERIC_1: code = NOKIA_KEY_NUM_1; break;
                case KEY_2:
                case KEY_NUMERIC_2: code = NOKIA_KEY_NUM_2; break;
                case KEY_3:
                case KEY_NUMERIC_3: code = NOKIA_KEY_NUM_3; break;
                case KEY_4:
                case KEY_NUMERIC_4: code = NOKIA_KEY_NUM_4; break;
                case KEY_5:
                case KEY_NUMERIC_5: code = NOKIA_KEY_NUM_5; break;
                case KEY_6:
                case KEY_NUMERIC_6: code = NOKIA_KEY_NUM_6; break;
                case KEY_7:
                case KEY_NUMERIC_7: code = NOKIA_KEY_NUM_7; break;
                case KEY_8:
                case KEY_NUMERIC_8: code = NOKIA_KEY_NUM_8; break;
                case KEY_9:
                case KEY_NUMERIC_9: code = NOKIA_KEY_NUM_9; break;
                case KEY_KPASTERISK:
                case KEY_NUMERIC_STAR: code = NOKIA_KEY_STAR; break;
                case KEY_NUMERIC_POUND: code = NOKIA_KEY_HASH; break;
                default: break;
            }
            if (code != NOKIA_KEY_NONE) {
                out_event->code = code;
                out_event->pressed = (ev.value == 1);
                out_event->timestamp_ms = (uint64_t)ev.time.tv_sec * 1000ULL + (uint64_t)(ev.time.tv_usec / 1000ULL);
                return true;
            }
        }
    }
    return false;
}

/* --- 3. Audio HAL --- */
static void linux_audio_beep(void* ctx, uint32_t freq_hz, uint32_t duration_ms) {
    (void)ctx; (void)freq_hz; (void)duration_ms;
}

static void linux_audio_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    g_hw.volume = percent > 100 ? 100 : percent;
}

static void linux_audio_stop(void* ctx) {
    (void)ctx;
}

/* --- 4. Storage HAL (POSIX relative sandbox path) --- */
static bool safe_linux_path(const char* rel_path, char* out, size_t cap) {
    if (!rel_path || !rel_path[0] || strstr(rel_path, "..") != NULL) return false;
    int n = snprintf(out, cap, "./nokia_fs/%s", rel_path);
    return n > 0 && (size_t)n < cap;
}

static bool linux_storage_exists(void* ctx, const char* rel_path) {
    (void)ctx;
    char buf[256];
    if (!safe_linux_path(rel_path, buf, sizeof(buf))) return false;
    return access(buf, F_OK) == 0;
}

static int32_t linux_storage_read(void* ctx, const char* rel_path, uint8_t* out_buf, size_t max_len) {
    (void)ctx;
    if (!out_buf || max_len == 0) return -1;
    char buf[256];
    if (!safe_linux_path(rel_path, buf, sizeof(buf))) return -1;
    int fd = open(buf, O_RDONLY);
    if (fd < 0) return -1;
    ssize_t r = read(fd, out_buf, max_len);
    close(fd);
    return r >= 0 ? (int32_t)r : -1;
}

static bool linux_storage_write(void* ctx, const char* rel_path, const uint8_t* data, size_t len) {
    (void)ctx;
    if (!data) return false;
    mkdir("./nokia_fs", 0755);
    char buf[256];
    if (!safe_linux_path(rel_path, buf, sizeof(buf))) return false;
    int fd = open(buf, O_WRONLY | O_CREAT | O_TRUNC, 0644);
    if (fd < 0) return false;
    ssize_t w = write(fd, data, len);
    close(fd);
    return w == (ssize_t)len;
}

static bool linux_storage_remove(void* ctx, const char* rel_path) {
    (void)ctx;
    char buf[256];
    if (!safe_linux_path(rel_path, buf, sizeof(buf))) return false;
    return unlink(buf) == 0;
}

static uint64_t linux_storage_avail(void* ctx) {
    (void)ctx;
    struct statvfs st;
    if (statvfs(".", &st) != 0) return 0ULL;
    return (uint64_t)st.f_bavail * (uint64_t)st.f_frsize;
}

/* --- 5. Power Management HAL --- */
static uint8_t linux_power_battery(void* ctx) {
    (void)ctx;
    FILE* f = fopen("/sys/class/power_supply/battery/capacity", "r");
    if (!f) return 100;
    int pct = 100;
    if (fscanf(f, "%d", &pct) != 1) pct = 100;
    fclose(f);
    if (pct < 0) pct = 0;
    if (pct > 100) pct = 100;
    return (uint8_t)pct;
}

static bool linux_power_charging(void* ctx) {
    (void)ctx;
    FILE* f = fopen("/sys/class/power_supply/battery/status", "r");
    if (!f) return false;
    char status[32] = {0};
    bool charging = false;
    if (fgets(status, sizeof(status), f) != NULL) {
        charging = strstr(status, "Charging") != NULL || strstr(status, "Full") != NULL;
    }
    fclose(f);
    return charging;
}

static void linux_power_set_mode(void* ctx, NokiaHwPowerMode mode) {
    (void)ctx;
    g_hw.power_mode = mode;
}

static void linux_power_vibrate(void* ctx, uint32_t duration_ms) {
    (void)ctx; (void)duration_ms;
}

static void linux_power_set_torch(void* ctx, bool enabled) {
    (void)ctx;
    g_hw.torch_on = enabled;
    FILE* f = fopen("/sys/class/leds/flashlight/brightness", "w");
    if (f) {
        fprintf(f, "%d\n", enabled ? 255 : 0);
        fclose(f);
    }
}

static bool linux_power_get_torch(void* ctx) {
    (void)ctx;
    return g_hw.torch_on;
}

static void linux_power_shutdown(void* ctx) {
    (void)ctx;
    linux_power_set_torch(ctx, false);
    g_hw.power_mode = NOKIA_HW_POWER_OFF;
}

/* --- 6. Timer / Clock HAL --- */
static uint64_t linux_timer_monotonic_ms(void* ctx) {
    (void)ctx;
    struct timespec ts;
    if (clock_gettime(CLOCK_MONOTONIC, &ts) != 0) return 0ULL;
    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)(ts.tv_nsec / 1000000ULL);
}

static uint64_t linux_timer_epoch_ms(void* ctx) {
    (void)ctx;
    struct timespec ts;
    if (clock_gettime(CLOCK_REALTIME, &ts) != 0) return 0ULL;
    return (uint64_t)ts.tv_sec * 1000ULL + (uint64_t)(ts.tv_nsec / 1000000ULL);
}

static void linux_timer_sleep_ms(void* ctx, uint32_t ms) {
    (void)ctx;
    struct timespec req;
    req.tv_sec = (time_t)(ms / 1000U);
    req.tv_nsec = (long)(ms % 1000U) * 1000000L;
    nanosleep(&req, NULL);
}

/* --- 7. USB Gadget / Data Cable HAL (Linux sysfs) --- */
static bool linux_usb_is_connected(void* ctx) {
    (void)ctx;
    FILE* f = fopen("/sys/class/power_supply/usb/online", "r");
    if (f) {
        int online = 0;
        if (fscanf(f, "%d", &online) == 1 && online != 0) {
            fclose(f);
            return true;
        }
        fclose(f);
    }
    return false;
}

static bool linux_usb_is_data_cable(void* ctx) {
    (void)ctx;
    FILE* f = fopen("/sys/class/udc/state", "r");
    if (f) {
        char state[64] = {0};
        if (fgets(state, sizeof(state), f) != NULL) {
            fclose(f);
            return strstr(state, "configured") != NULL;
        }
        fclose(f);
    }
    return false;
}

static NokiaUsbMode linux_usb_get_mode(void* ctx) {
    (void)ctx;
    return g_hw.usb_mode;
}

static bool linux_usb_set_mode(void* ctx, NokiaUsbMode mode) {
    (void)ctx;
    g_hw.usb_mode = mode;
    return true;
}

/* --- 8. Media Playback HAL (Linux Audio/Video backend contract for FFmpeg/GStreamer/ALSA) --- */
static bool linux_media_open(void* ctx, const char* path, NokiaMediaKind kind) {
    (void)ctx;
    if (!path || !path[0] || kind == NOKIA_MEDIA_NONE || access(path, R_OK) != 0) {
        g_hw.media_state = NOKIA_MEDIA_ERROR;
        return false;
    }
    g_hw.media_kind = kind;
    g_hw.media_state = NOKIA_MEDIA_STOPPED;
    g_hw.media_pos_ms = 0ULL;
    g_hw.media_dur_ms = 0ULL;
    return true;
}

static bool linux_media_play(void* ctx) {
    (void)ctx;
    if (g_hw.media_kind == NOKIA_MEDIA_NONE || g_hw.media_state == NOKIA_MEDIA_ERROR) return false;
    g_hw.media_state = NOKIA_MEDIA_PLAYING;
    return true;
}

static bool linux_media_pause(void* ctx) {
    (void)ctx;
    if (g_hw.media_state != NOKIA_MEDIA_PLAYING) return false;
    g_hw.media_state = NOKIA_MEDIA_PAUSED;
    return true;
}

static void linux_media_stop(void* ctx) {
    (void)ctx;
    g_hw.media_state = NOKIA_MEDIA_STOPPED;
    g_hw.media_pos_ms = 0ULL;
}

static bool linux_media_seek(void* ctx, uint64_t position_ms) {
    (void)ctx;
    if (g_hw.media_kind == NOKIA_MEDIA_NONE) return false;
    g_hw.media_pos_ms = (g_hw.media_dur_ms > 0ULL && position_ms > g_hw.media_dur_ms)
        ? g_hw.media_dur_ms : position_ms;
    return true;
}

static void linux_media_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    g_hw.media_volume = percent > 100 ? 100 : percent;
}

static void linux_media_muted(void* ctx, bool muted) {
    (void)ctx;
    g_hw.media_muted = muted;
}

static NokiaMediaState linux_media_state(void* ctx) {
    (void)ctx;
    return g_hw.media_state;
}

static uint64_t linux_media_pos(void* ctx) {
    (void)ctx;
    return g_hw.media_pos_ms;
}

static uint64_t linux_media_dur(void* ctx) {
    (void)ctx;
    return g_hw.media_dur_ms;
}

static int32_t linux_media_thumb(void* ctx, const char* path, uint32_t* out_rgba, int32_t w, int32_t h) {
    (void)ctx; (void)path; (void)out_rgba; (void)w; (void)h;
    return -1; /* Hook for libavcodec/FFmpeg frame decoder on Linux hardware */
}

/* --- 9. Camera HAL (Linux V4L2 /dev/video0 probe) --- */
static bool linux_cam_available(void* ctx) {
    (void)ctx;
    return access("/dev/video0", F_OK) == 0;
}

static bool linux_cam_open(void* ctx, bool front_lens) {
    if (!linux_cam_available(ctx)) return false;
    g_hw.camera_open = true;
    g_hw.camera_front = front_lens;
    return true;
}

static void linux_cam_close(void* ctx) {
    (void)ctx;
    g_hw.camera_open = false;
    g_hw.camera_recording = false;
}

static bool linux_cam_photo(void* ctx, const char* out_path) {
    (void)ctx;
    return g_hw.camera_open && out_path && out_path[0];
}

static bool linux_cam_start_rec(void* ctx, const char* out_path) {
    (void)ctx;
    if (!g_hw.camera_open || !out_path || !out_path[0]) return false;
    g_hw.camera_recording = true;
    return true;
}

static bool linux_cam_stop_rec(void* ctx) {
    (void)ctx;
    g_hw.camera_recording = false;
    return true;
}

static void linux_cam_zoom(void* ctx, float zoom_ratio) {
    (void)ctx;
    g_hw.camera_zoom = zoom_ratio < 1.0f ? 1.0f : (zoom_ratio > 8.0f ? 8.0f : zoom_ratio);
}

static bool linux_cam_switch(void* ctx, bool front_lens) {
    (void)ctx;
    if (!g_hw.camera_open) return false;
    g_hw.camera_front = front_lens;
    return true;
}

static void linux_cam_filter(void* ctx, NokiaCameraFilter filter) {
    (void)ctx;
    g_hw.camera_filter = filter;
}

static void linux_cam_wb(void* ctx, NokiaCameraWhiteBalance wb) {
    (void)ctx;
    g_hw.camera_wb = wb;
}

static void linux_cam_night(void* ctx, bool enabled) {
    (void)ctx;
    g_hw.camera_night = enabled;
}

static void linux_cam_flash(void* ctx, bool enabled) {
    (void)ctx;
    g_hw.camera_flash = enabled;
}

/* --- 10. Mail / Gmail WebApp HAL --- */
static NokiaMailAppMode linux_mail_get_mode(void* ctx) {
    (void)ctx;
    return g_hw.mail_mode;
}

static bool linux_mail_set_mode(void* ctx, NokiaMailAppMode mode) {
    (void)ctx;
    g_hw.mail_mode = mode;
    return true;
}

static bool linux_mail_has_session_cookie(void* ctx, const char* raw_cookie_header) {
    (void)ctx;
    if (!raw_cookie_header || !raw_cookie_header[0]) return false;
    return strstr(raw_cookie_header, "SID=") != NULL ||
           strstr(raw_cookie_header, "HSID=") != NULL ||
           strstr(raw_cookie_header, "SSID=") != NULL ||
           strstr(raw_cookie_header, "APISID=") != NULL ||
           strstr(raw_cookie_header, "SAPISID=") != NULL ||
           strstr(raw_cookie_header, "__Secure-1PSID=") != NULL ||
           strstr(raw_cookie_header, "__Secure-3PSID=") != NULL;
}

static bool linux_mail_is_trusted_origin(void* ctx, const char* url) {
    (void)ctx;
    if (!url || strncmp(url, "https://", 8) != 0) return false;
    return strstr(url, "https://mail.google.com") == url ||
           strstr(url, "https://accounts.google.com") == url ||
           strstr(url, "https://accounts.youtube.com") == url ||
           strstr(url, "https://myaccount.google.com") == url ||
           strstr(url, "https://gds.google.com") == url ||
           strstr(url, "https://www.google.com") == url ||
           strstr(url, "https://workspace.google.com") == url;
}

NokiaHalDevice nokia_hal_create_platform_device(void) {
    NokiaHalDevice dev;
    memset(&dev, 0, sizeof(dev));
    dev.backend_name = "Linux-C-HAL (/dev/fb0 + evdev + sysfs + v4l2 + POSIX)";
    dev.user_ctx = &g_hw;

    dev.display.init = linux_disp_init;
    dev.display.get_info = linux_disp_get_info;
    dev.display.present_rgba = linux_disp_present;
    dev.display.set_brightness = linux_disp_brightness;
    dev.display.shutdown = linux_disp_shutdown;

    dev.input.poll_key = linux_input_poll;

    dev.audio.beep = linux_audio_beep;
    dev.audio.set_volume = linux_audio_volume;
    dev.audio.stop = linux_audio_stop;

    dev.storage.exists = linux_storage_exists;
    dev.storage.read_bytes = linux_storage_read;
    dev.storage.write_bytes = linux_storage_write;
    dev.storage.remove_file = linux_storage_remove;
    dev.storage.available_bytes = linux_storage_avail;

    dev.power.get_battery_percent = linux_power_battery;
    dev.power.is_charging = linux_power_charging;
    dev.power.set_power_mode = linux_power_set_mode;
    dev.power.vibrate = linux_power_vibrate;
    dev.power.set_torch = linux_power_set_torch;
    dev.power.get_torch = linux_power_get_torch;
    dev.power.request_shutdown = linux_power_shutdown;

    dev.timer.monotonic_ms = linux_timer_monotonic_ms;
    dev.timer.epoch_ms = linux_timer_epoch_ms;
    dev.timer.sleep_ms = linux_timer_sleep_ms;

    dev.usb.is_connected = linux_usb_is_connected;
    dev.usb.is_data_cable = linux_usb_is_data_cable;
    dev.usb.get_mode = linux_usb_get_mode;
    dev.usb.set_mode = linux_usb_set_mode;

    dev.media.open = linux_media_open;
    dev.media.play = linux_media_play;
    dev.media.pause = linux_media_pause;
    dev.media.stop = linux_media_stop;
    dev.media.seek_ms = linux_media_seek;
    dev.media.set_volume = linux_media_volume;
    dev.media.set_muted = linux_media_muted;
    dev.media.get_state = linux_media_state;
    dev.media.get_position_ms = linux_media_pos;
    dev.media.get_duration_ms = linux_media_dur;
    dev.media.extract_thumbnail = linux_media_thumb;

    dev.camera.is_available = linux_cam_available;
    dev.camera.open = linux_cam_open;
    dev.camera.close = linux_cam_close;
    dev.camera.capture_photo = linux_cam_photo;
    dev.camera.start_recording = linux_cam_start_rec;
    dev.camera.stop_recording = linux_cam_stop_rec;
    dev.camera.set_zoom = linux_cam_zoom;
    dev.camera.switch_lens = linux_cam_switch;
    dev.camera.set_filter = linux_cam_filter;
    dev.camera.set_white_balance = linux_cam_wb;
    dev.camera.set_night_mode = linux_cam_night;
    dev.camera.set_flash = linux_cam_flash;

    dev.mail.get_mode = linux_mail_get_mode;
    dev.mail.set_mode = linux_mail_set_mode;
    dev.mail.has_session_cookie = linux_mail_has_session_cookie;
    dev.mail.is_trusted_origin = linux_mail_is_trusted_origin;
    return dev;
}
