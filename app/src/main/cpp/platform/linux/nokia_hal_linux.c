#include "../../hal/nokia_hal.h"

#include <errno.h>
#include <fcntl.h>
#include <linux/fb.h>
#include <linux/input.h>
#include <linux/videodev2.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <time.h>
#include <unistd.h>

#define NOKIA_MAX_EVDEV_FDS 16

typedef struct LinuxHwState {
    int fb_fd;
    int input_fds[NOKIA_MAX_EVDEV_FDS];
    int input_fd_count;
    uint32_t* fb_ptr;
    size_t fb_bytes;
    int32_t fb_w;
    int32_t fb_h;
    int32_t fb_stride_px;
    int32_t fb_bpp;
    size_t fb_stride_bytes;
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
    int radio_fd;
    bool radio_cap_low;
    int32_t radio_freq_khz;
    bool radio_muted;
} LinuxHwState;

static pthread_mutex_t g_hw_mu = PTHREAD_MUTEX_INITIALIZER;

static LinuxHwState g_hw = {
    -1, {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1}, 0, NULL, 0, 240, 320, 240, 32, 960u, 160, 100, 75, NOKIA_HW_POWER_ACTIVE, false, NOKIA_USB_MODE_NONE,
    NOKIA_MEDIA_NONE, NOKIA_MEDIA_IDLE, 0ULL, 0ULL, 80, false,
    false, false, false, 1.0f, NOKIA_CAM_FILTER_NORMAL, NOKIA_CAM_WB_AUTO, false, false,
    NOKIA_MAIL_MODE_SMTP,
    -1, true, 98300, true
};

/* --- 1. Display HAL --- */
static int linux_disp_init(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.fb_ptr && g_hw.fb_bytes > 0) {
        munmap(g_hw.fb_ptr, g_hw.fb_bytes);
        g_hw.fb_ptr = NULL;
    }
    if (g_hw.fb_fd >= 0) { close(g_hw.fb_fd); g_hw.fb_fd = -1; }
    for (int i = 0; i < g_hw.input_fd_count; ++i) {
        if (g_hw.input_fds[i] >= 0) { close(g_hw.input_fds[i]); g_hw.input_fds[i] = -1; }
    }
    g_hw.input_fd_count = 0;
    g_hw.fb_fd = open("/dev/fb0", O_RDWR);
    if (g_hw.fb_fd >= 0) {
        struct fb_var_screeninfo vinfo;
        struct fb_fix_screeninfo finfo;
        if (ioctl(g_hw.fb_fd, FBIOGET_VSCREENINFO, &vinfo) == 0 &&
            ioctl(g_hw.fb_fd, FBIOGET_FSCREENINFO, &finfo) == 0 &&
            vinfo.xres > 0 && vinfo.yres > 0 &&
            ((vinfo.bits_per_pixel == 32 && finfo.line_length >= vinfo.xres * 4u) ||
             (vinfo.bits_per_pixel == 16 && finfo.line_length >= vinfo.xres * 2u))) {
            g_hw.fb_w = (int32_t)vinfo.xres;
            g_hw.fb_h = (int32_t)vinfo.yres;
            g_hw.fb_bpp = (int32_t)vinfo.bits_per_pixel;
            g_hw.fb_stride_bytes = (size_t)finfo.line_length;
            g_hw.fb_stride_px = (vinfo.bits_per_pixel == 32)
                ? (int32_t)(finfo.line_length / 4u)
                : (int32_t)(finfo.line_length / 2u);
            g_hw.fb_bytes = (size_t)finfo.line_length * (size_t)vinfo.yres;
            void* m = mmap(NULL, g_hw.fb_bytes, PROT_READ | PROT_WRITE, MAP_SHARED, g_hw.fb_fd, 0);
            g_hw.fb_ptr = (m == MAP_FAILED) ? NULL : (uint32_t*)m;
        }
    }
    for (int idx = 0; idx < NOKIA_MAX_EVDEV_FDS && g_hw.input_fd_count < NOKIA_MAX_EVDEV_FDS; ++idx) {
        char path[32];
        snprintf(path, sizeof(path), "/dev/input/event%d", idx);
        int fd = open(path, O_RDONLY | O_NONBLOCK);
        if (fd < 0) continue;
        unsigned long evbits[2] = {0ul, 0ul};
        const size_t wordBits = sizeof(unsigned long) * 8u;
        const size_t wordIdx = (size_t)EV_KEY / wordBits;
        const unsigned long bitMask = 1ul << ((size_t)EV_KEY % wordBits);
        if (ioctl(fd, EVIOCGBIT(0, sizeof(evbits)), evbits) >= 0 &&
            wordIdx < 2u && (evbits[wordIdx] & bitMask) != 0ul) {
            g_hw.input_fds[g_hw.input_fd_count++] = fd;
        } else {
            close(fd);
        }
    }
    if (out_w) *out_w = g_hw.fb_w;
    if (out_h) *out_h = g_hw.fb_h;
    if (out_dpi) *out_dpi = g_hw.dpi;
    pthread_mutex_unlock(&g_hw_mu);
    return 0;
}

static void linux_disp_get_info(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (out_w) *out_w = g_hw.fb_w;
    if (out_h) *out_h = g_hw.fb_h;
    if (out_dpi) *out_dpi = g_hw.dpi;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_disp_present(void* ctx, const uint32_t* pixels, int32_t w, int32_t h) {
    (void)ctx;
    if (!pixels || w <= 0 || h <= 0) return;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.fb_ptr) {
        int32_t cw = w < g_hw.fb_w ? w : g_hw.fb_w;
        int32_t ch = h < g_hw.fb_h ? h : g_hw.fb_h;
        if (g_hw.fb_bpp == 16) {
            uint8_t* dst_bytes = (uint8_t*)g_hw.fb_ptr;
            for (int32_t y = 0; y < ch; ++y) {
                const uint32_t* src_row = pixels + (size_t)y * (size_t)w;
                uint16_t* dst_row = (uint16_t*)(void*)(dst_bytes + (size_t)y * g_hw.fb_stride_bytes);
                for (int32_t x = 0; x < cw; ++x) {
                    const uint32_t px = src_row[x];
                    const uint16_t r = (uint16_t)((px & 0xFFu) >> 3);
                    const uint16_t g = (uint16_t)(((px >> 8) & 0xFFu) >> 2);
                    const uint16_t b = (uint16_t)(((px >> 16) & 0xFFu) >> 3);
                    dst_row[x] = (uint16_t)((r << 11) | (g << 5) | b);
                }
            }
        } else {
            for (int32_t y = 0; y < ch; ++y) {
                memcpy(g_hw.fb_ptr + (size_t)y * (size_t)g_hw.fb_stride_px, pixels + (size_t)y * (size_t)w, (size_t)cw * sizeof(uint32_t));
            }
        }
    }
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_disp_brightness(void* ctx, uint8_t percent) {
    (void)ctx;
    const uint8_t clamped = percent > 100 ? 100 : percent;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.brightness = clamped;
    pthread_mutex_unlock(&g_hw_mu);

    static const char* const kBacklightDirs[2] = {
        "/sys/class/backlight/backlight",
        "/sys/class/backlight/acpi_video0"
    };
    for (size_t i = 0; i < 2u; ++i) {
        char max_path[96];
        char cur_path[96];
        snprintf(max_path, sizeof(max_path), "%s/max_brightness", kBacklightDirs[i]);
        snprintf(cur_path, sizeof(cur_path), "%s/brightness", kBacklightDirs[i]);
        int max_val = 255;
        FILE* fm = fopen(max_path, "r");
        if (fm) {
            if (fscanf(fm, "%d", &max_val) != 1 || max_val <= 0) max_val = 255;
            fclose(fm);
        }
        FILE* fb = fopen(cur_path, "w");
        if (fb) {
            int scaled = (int)((clamped * (uint32_t)max_val + 50u) / 100u);
            fprintf(fb, "%d\n", scaled);
            fclose(fb);
            break;
        }
    }
}

static void linux_disp_shutdown(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.fb_ptr && g_hw.fb_bytes > 0) {
        munmap(g_hw.fb_ptr, g_hw.fb_bytes);
        g_hw.fb_ptr = NULL;
    }
    if (g_hw.fb_fd >= 0) { close(g_hw.fb_fd); g_hw.fb_fd = -1; }
    for (int i = 0; i < g_hw.input_fd_count; ++i) {
        if (g_hw.input_fds[i] >= 0) { close(g_hw.input_fds[i]); g_hw.input_fds[i] = -1; }
    }
    g_hw.input_fd_count = 0;
    pthread_mutex_unlock(&g_hw_mu);
}

/* --- 2. Keypad / Input HAL --- */
static bool linux_input_poll(void* ctx, NokiaHalKeyEvent* out_event) {
    (void)ctx;
    if (!out_event) return false;
    int fds[NOKIA_MAX_EVDEV_FDS];
    int count = 0;
    pthread_mutex_lock(&g_hw_mu);
    count = g_hw.input_fd_count;
    for (int i = 0; i < count; ++i) {
        fds[i] = g_hw.input_fds[i];
    }
    pthread_mutex_unlock(&g_hw_mu);
    struct input_event ev;
    for (int i = 0; i < count; ++i) {
        if (fds[i] < 0) continue;
        while (read(fds[i], &ev, sizeof(ev)) == (ssize_t)sizeof(ev)) {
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
    }
    return false;
}

/* --- 3. Audio HAL --- */
static void linux_audio_beep(void* ctx, uint32_t freq_hz, uint32_t duration_ms) {
    (void)ctx; (void)freq_hz; (void)duration_ms;
}

static void linux_audio_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.volume = percent > 100 ? 100 : percent;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_audio_stop(void* ctx) {
    (void)ctx;
}

/* --- 4. Storage HAL (POSIX relative sandbox path) --- */
static bool safe_linux_path(const char* rel_path, char* out, size_t cap) {
    if (!rel_path || !rel_path[0] || rel_path[0] == '/' || strstr(rel_path, "..") != NULL) return false;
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
    if (max_len > 0x7FFFFFFFu) max_len = 0x7FFFFFFFu;
    char buf[256];
    if (!safe_linux_path(rel_path, buf, sizeof(buf))) return -1;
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

static bool linux_storage_write(void* ctx, const char* rel_path, const uint8_t* data, size_t len) {
    (void)ctx;
    if (!data) return false;
    mkdir("./nokia_fs", 0755);
    char buf[256];
    if (!safe_linux_path(rel_path, buf, sizeof(buf))) return false;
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
    pthread_mutex_lock(&g_hw_mu);
    g_hw.power_mode = mode;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_power_vibrate(void* ctx, uint32_t duration_ms) {
    (void)ctx;
    FILE* f = fopen("/sys/class/timed_output/vibrator/enable", "w");
    if (f) {
        fprintf(f, "%u\n", (unsigned)duration_ms);
        fclose(f);
        return;
    }
    FILE* led = fopen("/sys/class/leds/vibrator/brightness", "w");
    if (led) {
        fprintf(led, "%d\n", duration_ms > 0u ? 255 : 0);
        fclose(led);
    }
}

static void linux_power_set_torch_locked(bool enabled) {
    g_hw.torch_on = enabled;
    FILE* f = fopen("/sys/class/leds/flashlight/brightness", "w");
    if (f) {
        fprintf(f, "%d\n", enabled ? 255 : 0);
        fclose(f);
    }
}

static void linux_power_set_torch(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    linux_power_set_torch_locked(enabled);
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_power_get_torch(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    bool on = g_hw.torch_on;
    pthread_mutex_unlock(&g_hw_mu);
    return on;
}

static void linux_power_shutdown(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    linux_power_set_torch_locked(false);
    g_hw.power_mode = NOKIA_HW_POWER_OFF;
    pthread_mutex_unlock(&g_hw_mu);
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
    pthread_mutex_lock(&g_hw_mu);
    NokiaUsbMode mode = g_hw.usb_mode;
    pthread_mutex_unlock(&g_hw_mu);
    return mode;
}

static bool linux_usb_set_mode(void* ctx, NokiaUsbMode mode) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.usb_mode = mode;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

/* --- 8. Media Playback HAL (Linux Audio/Video backend contract for FFmpeg/GStreamer/ALSA) --- */
static bool linux_media_open(void* ctx, const char* path, NokiaMediaKind kind) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (!path || !path[0] || kind == NOKIA_MEDIA_NONE || access(path, R_OK) != 0) {
        g_hw.media_state = NOKIA_MEDIA_ERROR;
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.media_kind = kind;
    g_hw.media_state = NOKIA_MEDIA_STOPPED;
    g_hw.media_pos_ms = 0ULL;
    g_hw.media_dur_ms = 0ULL;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static bool linux_media_play(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.media_kind == NOKIA_MEDIA_NONE || g_hw.media_state == NOKIA_MEDIA_ERROR) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.media_state = NOKIA_MEDIA_PLAYING;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static bool linux_media_pause(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.media_state != NOKIA_MEDIA_PLAYING) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.media_state = NOKIA_MEDIA_PAUSED;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_media_stop(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.media_state = NOKIA_MEDIA_STOPPED;
    g_hw.media_pos_ms = 0ULL;
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_media_seek(void* ctx, uint64_t position_ms) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.media_kind == NOKIA_MEDIA_NONE) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.media_pos_ms = (g_hw.media_dur_ms > 0ULL && position_ms > g_hw.media_dur_ms)
        ? g_hw.media_dur_ms : position_ms;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_media_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.media_volume = percent > 100 ? 100 : percent;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_media_muted(void* ctx, bool muted) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.media_muted = muted;
    pthread_mutex_unlock(&g_hw_mu);
}

static NokiaMediaState linux_media_state(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    NokiaMediaState st = g_hw.media_state;
    pthread_mutex_unlock(&g_hw_mu);
    return st;
}

static uint64_t linux_media_pos(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    uint64_t pos = g_hw.media_pos_ms;
    pthread_mutex_unlock(&g_hw_mu);
    return pos;
}

static uint64_t linux_media_dur(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    uint64_t dur = g_hw.media_dur_ms;
    pthread_mutex_unlock(&g_hw_mu);
    return dur;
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
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_open = true;
    g_hw.camera_front = front_lens;
    g_hw.camera_recording = false;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_cam_close(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_open = false;
    g_hw.camera_recording = false;
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_cam_photo(void* ctx, const char* out_path) {
    (void)ctx;
    (void)out_path;
    return false;
}

static bool linux_cam_start_rec(void* ctx, const char* out_path) {
    (void)ctx;
    (void)out_path;
    return false;
}

static bool linux_cam_stop_rec(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_recording = false;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_cam_zoom(void* ctx, float zoom_ratio) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_zoom = zoom_ratio < 1.0f ? 1.0f : (zoom_ratio > 8.0f ? 8.0f : zoom_ratio);
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_cam_switch(void* ctx, bool front_lens) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (!g_hw.camera_open) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.camera_front = front_lens;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_cam_filter(void* ctx, NokiaCameraFilter filter) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_filter = filter;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_cam_wb(void* ctx, NokiaCameraWhiteBalance wb) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_wb = wb;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_cam_night(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_night = enabled;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_cam_flash(void* ctx, bool enabled) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.camera_flash = enabled;
    pthread_mutex_unlock(&g_hw_mu);
}

/* --- 10. SMTP Email HAL --- */
static NokiaMailAppMode linux_mail_get_mode(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    NokiaMailAppMode mode = g_hw.mail_mode;
    pthread_mutex_unlock(&g_hw_mu);
    return mode;
}

static bool linux_mail_set_mode(void* ctx, NokiaMailAppMode mode) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.mail_mode = mode;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static bool linux_mail_is_smtp_configured(void* ctx) {
    (void)ctx;
    return false;
}

/* --- 11. Hardware FM Radio Tuner HAL (Linux V4L2 /dev/radio0) --- */
static bool linux_radio_available(void* ctx) {
    (void)ctx;
    return access("/dev/radio0", F_OK) == 0;
}

static bool linux_radio_apply_mute_locked(bool muted) {
    if (g_hw.radio_fd < 0) return false;
    struct v4l2_control ctrl;
    memset(&ctrl, 0, sizeof(ctrl));
    ctrl.id = V4L2_CID_AUDIO_MUTE;
    ctrl.value = muted ? 1 : 0;
    if (ioctl(g_hw.radio_fd, VIDIOC_S_CTRL, &ctrl) == 0) {
        g_hw.radio_muted = muted;
        return true;
    }
    return false;
}

static bool linux_radio_set_freq_locked(int32_t freq_khz) {
    if (freq_khz < 87500) freq_khz = 87500;
    if (freq_khz > 108000) freq_khz = 108000;
    g_hw.radio_freq_khz = freq_khz;
    if (g_hw.radio_fd < 0) return false;
    struct v4l2_frequency vf;
    memset(&vf, 0, sizeof(vf));
    vf.tuner = 0u;
    vf.type = V4L2_TUNER_RADIO;
    /* V4L2 units: 62.5 Hz when V4L2_TUNER_CAP_LOW is set (freq_khz * 16), else 62.5 kHz */
    vf.frequency = g_hw.radio_cap_low
        ? (uint32_t)((uint64_t)freq_khz * 16ULL)
        : (uint32_t)((uint64_t)freq_khz * 10ULL / 625ULL);
    return ioctl(g_hw.radio_fd, VIDIOC_S_FREQUENCY, &vf) == 0;
}

static bool linux_radio_open(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.radio_fd < 0) {
        int fd = open("/dev/radio0", O_RDWR | O_NONBLOCK);
        if (fd < 0) {
            pthread_mutex_unlock(&g_hw_mu);
            return false;
        }
        struct v4l2_tuner tuner;
        memset(&tuner, 0, sizeof(tuner));
        tuner.index = 0u;
        bool cap_low = true;
        if (ioctl(fd, VIDIOC_G_TUNER, &tuner) == 0) {
            cap_low = (tuner.capability & V4L2_TUNER_CAP_LOW) != 0u;
        }
        g_hw.radio_fd = fd;
        g_hw.radio_cap_low = cap_low;
    }
    linux_radio_set_freq_locked(g_hw.radio_freq_khz);
    linux_radio_apply_mute_locked(false);
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_radio_close(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.radio_fd >= 0) {
        linux_radio_apply_mute_locked(true);
        close(g_hw.radio_fd);
        g_hw.radio_fd = -1;
    }
    g_hw.radio_muted = true;
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_radio_set_freq(void* ctx, int32_t freq_khz) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    bool ok = linux_radio_set_freq_locked(freq_khz);
    pthread_mutex_unlock(&g_hw_mu);
    return ok;
}

static int32_t linux_radio_get_freq(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    int32_t f = g_hw.radio_freq_khz;
    pthread_mutex_unlock(&g_hw_mu);
    return f;
}

static int32_t linux_radio_seek(void* ctx, bool upward) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.radio_fd < 0) {
        pthread_mutex_unlock(&g_hw_mu);
        return -1;
    }
    struct v4l2_hw_freq_seek seek;
    memset(&seek, 0, sizeof(seek));
    seek.tuner = 0u;
    seek.type = V4L2_TUNER_RADIO;
    seek.seek_upward = upward ? 1u : 0u;
    seek.wrap_around = 1u;
    if (ioctl(g_hw.radio_fd, VIDIOC_S_HW_FREQ_SEEK, &seek) == 0) {
        struct v4l2_frequency vf;
        memset(&vf, 0, sizeof(vf));
        vf.tuner = 0u;
        if (ioctl(g_hw.radio_fd, VIDIOC_G_FREQUENCY, &vf) == 0) {
            uint64_t khz = g_hw.radio_cap_low
                ? ((uint64_t)vf.frequency / 16ULL)
                : (((uint64_t)vf.frequency * 625ULL) / 10ULL);
            if (khz < 87500ULL) khz = 87500ULL;
            if (khz > 108000ULL) khz = 108000ULL;
            g_hw.radio_freq_khz = (int32_t)khz;
        }
        int32_t res = g_hw.radio_freq_khz;
        pthread_mutex_unlock(&g_hw_mu);
        return res;
    }
    pthread_mutex_unlock(&g_hw_mu);
    return -1;
}

static int32_t linux_radio_signal(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.radio_fd < 0) {
        pthread_mutex_unlock(&g_hw_mu);
        return 0;
    }
    struct v4l2_tuner tuner;
    memset(&tuner, 0, sizeof(tuner));
    tuner.index = 0u;
    int32_t pct = 0;
    if (ioctl(g_hw.radio_fd, VIDIOC_G_TUNER, &tuner) == 0 && tuner.signal > 0) {
        pct = (int32_t)((tuner.signal * 100) / 65535);
        if (pct > 100) pct = 100;
    }
    pthread_mutex_unlock(&g_hw_mu);
    return pct;
}

static bool linux_radio_set_muted(void* ctx, bool muted) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    bool ok = linux_radio_apply_mute_locked(muted);
    pthread_mutex_unlock(&g_hw_mu);
    return ok;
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
    dev.mail.is_smtp_configured = linux_mail_is_smtp_configured;

    dev.radio.is_available = linux_radio_available;
    dev.radio.open = linux_radio_open;
    dev.radio.close = linux_radio_close;
    dev.radio.set_frequency_khz = linux_radio_set_freq;
    dev.radio.get_frequency_khz = linux_radio_get_freq;
    dev.radio.seek = linux_radio_seek;
    dev.radio.get_signal_rssi = linux_radio_signal;
    dev.radio.set_muted = linux_radio_set_muted;
    return dev;
}
