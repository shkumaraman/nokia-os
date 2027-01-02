#include "../nokia_hal.h"

#include <arpa/inet.h>
#include <ctype.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/fb.h>
#include <linux/input.h>
#include <linux/videodev2.h>
#include <netinet/in.h>
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/statvfs.h>
#include <sys/time.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

#define NOKIA_MAX_EVDEV_FDS 16

static bool linux_bt_has_tool(const char* name);
static int linux_bt_exec_capture(const char* const argv[], char* out_buf, size_t out_cap);
static uint64_t linux_timer_monotonic_ms(void* ctx);

static pid_t linux_spawn_bg(const char* const argv[]) {
    pid_t pid = fork();
    if (pid < 0) return (pid_t)-1;
    if (pid == 0) {
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDIN_FILENO);
            dup2(devnull, STDOUT_FILENO);
            dup2(devnull, STDERR_FILENO);
            if (devnull > 2) close(devnull);
        }
        char* exec_argv[24];
        size_t i = 0u;
        while (i < 23u && argv[i] != NULL) {
            size_t len = strlen(argv[i]) + 1u;
            exec_argv[i] = (char*)malloc(len);
            if (!exec_argv[i]) _exit(127);
            memcpy(exec_argv[i], argv[i], len);
            ++i;
        }
        exec_argv[i] = NULL;
        execvp(exec_argv[0], exec_argv);
        _exit(127);
    }
    return pid;
}

static void linux_kill_pid(pid_t* pid) {
    if (pid && *pid > 0) {
        kill(*pid, SIGTERM);
        int st = 0;
        for (int i = 0; i < 10; ++i) {
            if (waitpid(*pid, &st, WNOHANG) == *pid) break;
            struct timespec ts = {0, 10000000L};
            nanosleep(&ts, NULL);
        }
        if (waitpid(*pid, &st, WNOHANG) == 0) {
            kill(*pid, SIGKILL);
            waitpid(*pid, &st, 0);
        }
        *pid = (pid_t)-1;
    }
}

static const char* linux_eq_filter_for_preset(int32_t preset) {
    switch (preset) {
        case 1: return "equalizer=f=120:t=q:w=1:g=4,equalizer=f=1000:t=q:w=1:g=2,equalizer=f=8000:t=q:w=1:g=3";
        case 2: return "equalizer=f=100:t=q:w=1:g=5,equalizer=f=1000:t=q:w=1:g=-1,equalizer=f=6000:t=q:w=1:g=4";
        case 3: return "equalizer=f=150:t=q:w=1:g=3,equalizer=f=1000:t=q:w=1:g=2,equalizer=f=4000:t=q:w=1:g=3";
        case 4: return "equalizer=f=120:t=q:w=1:g=2,equalizer=f=2000:t=q:w=1:g=3,equalizer=f=10000:t=q:w=1:g=4";
        case 5: return "equalizer=f=80:t=q:w=1:g=6,equalizer=f=180:t=q:w=1:g=4,equalizer=f=2000:t=q:w=1:g=0";
        default: return "";
    }
}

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
    bool fb_swap_rb;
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
    bool bt_enabled;
    bool bt_discoverable;
    bool bt_scanning;
    bool bt_scan_stop_req;
    pid_t bt_scan_pid;
    pthread_t bt_scan_thread;
    bool bt_scan_thread_active;
    char bt_name[64];
    bool wifi_enabled;
    bool wifi_scanning;
    char wifi_connected_ssid[64];
    bool hotspot_active;
    char hotspot_ssid[64];
    char hotspot_ip[48];
    int32_t hotspot_clients;
    pid_t audio_beep_pid;
    pid_t media_pid;
    char media_path[512];
    uint64_t media_start_ms;
    pid_t radio_stream_pid;
    pid_t rec_pid;
    char rec_path[512];
    bool rec_paused;
    int32_t eq_preset;
    pid_t cam_rec_pid;
    bool camera_rec_paused;
    char active_call_path[128];
    int32_t active_call_sim_slot;
} LinuxHwState;

static pthread_mutex_t g_hw_mu = PTHREAD_MUTEX_INITIALIZER;

static LinuxHwState g_hw = {
    -1, {-1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1}, 0, NULL, 0, 480, 600, 480, 32, false, 1920u, 240, 100, 75, NOKIA_HW_POWER_ACTIVE, false, NOKIA_USB_MODE_NONE,
    NOKIA_MEDIA_NONE, NOKIA_MEDIA_IDLE, 0ULL, 0ULL, 80, false,
    false, false, false, 1.0f, NOKIA_CAM_FILTER_NORMAL, NOKIA_CAM_WB_AUTO, false, false,
    NOKIA_MAIL_MODE_SMTP,
    -1, true, 98300, true,
    false, false, false, false, (pid_t)-1, (pthread_t)0, false, "Nokia 112FE",
    false, false, "", false, "Nokia-112FE", "10.42.0.1", 0,
    (pid_t)-1, (pid_t)-1, "", 0ULL, (pid_t)-1, (pid_t)-1, "", false, 0, (pid_t)-1, false, "", 0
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
    g_hw.fb_swap_rb = false;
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
            g_hw.fb_swap_rb = (vinfo.bits_per_pixel == 32 && vinfo.red.offset == 16u && vinfo.blue.offset == 0u);
            g_hw.fb_stride_bytes = (size_t)finfo.line_length;
            g_hw.fb_stride_px = (vinfo.bits_per_pixel == 32)
                ? (int32_t)(finfo.line_length / 4u)
                : (int32_t)(finfo.line_length / 2u);
            g_hw.fb_bytes = (size_t)finfo.line_length * (size_t)vinfo.yres;
            void* m = mmap(NULL, g_hw.fb_bytes, PROT_READ | PROT_WRITE, MAP_SHARED, g_hw.fb_fd, 0);
            g_hw.fb_ptr = (m == MAP_FAILED) ? NULL : (uint32_t*)m;
        }
    }
    for (int idx = 0; idx < 32 && g_hw.input_fd_count < NOKIA_MAX_EVDEV_FDS; ++idx) {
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
        } else if (g_hw.fb_swap_rb) {
            for (int32_t y = 0; y < ch; ++y) {
                const uint32_t* src_row = pixels + (size_t)y * (size_t)w;
                uint32_t* dst_row = g_hw.fb_ptr + (size_t)y * (size_t)g_hw.fb_stride_px;
                for (int32_t x = 0; x < cw; ++x) {
                    const uint32_t px = src_row[x];
                    const uint32_t r = px & 0xFFu;
                    const uint32_t g = (px >> 8) & 0xFFu;
                    const uint32_t b = (px >> 16) & 0xFFu;
                    const uint32_t a = (px >> 24) & 0xFFu;
                    dst_row[x] = b | (g << 8) | (r << 16) | (a << 24);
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
    if (g_hw.media_pid > 0 && g_hw.media_state == NOKIA_MEDIA_PAUSED) kill(g_hw.media_pid, SIGCONT);
    if (g_hw.rec_pid > 0 && g_hw.rec_paused) kill(g_hw.rec_pid, SIGCONT);
    if (g_hw.cam_rec_pid > 0 && g_hw.camera_rec_paused) kill(g_hw.cam_rec_pid, SIGCONT);
    linux_kill_pid(&g_hw.audio_beep_pid);
    linux_kill_pid(&g_hw.media_pid);
    linux_kill_pid(&g_hw.radio_stream_pid);
    linux_kill_pid(&g_hw.rec_pid);
    linux_kill_pid(&g_hw.cam_rec_pid);
    g_hw.media_state = NOKIA_MEDIA_STOPPED;
    g_hw.rec_paused = false;
    g_hw.camera_recording = false;
    g_hw.camera_rec_paused = false;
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
                case KEY_F1:
                case KEY_MENU: code = NOKIA_KEY_SOFT_LEFT; break;
                case KEY_F2:
                case KEY_BACK: code = NOKIA_KEY_SOFT_RIGHT; break;
                case KEY_PHONE:
                case KEY_SEND: code = NOKIA_KEY_CALL; break;
                case KEY_BACKSPACE:
                case KEY_ESC:
                case KEY_POWER: code = NOKIA_KEY_END; break;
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

/* --- 3. Audio & Voice Recorder HAL --- */
static void linux_audio_beep(void* ctx, uint32_t freq_hz, uint32_t duration_ms) {
    (void)ctx;
    if (freq_hz < 50u) freq_hz = 440u;
    if (freq_hz > 12000u) freq_hz = 12000u;
    if (duration_ms < 10u) duration_ms = 40u;
    if (duration_ms > 5000u) duration_ms = 5000u;
    if (!linux_bt_has_tool("ffplay")) return;

    char src[96];
    char vol[16];
    pthread_mutex_lock(&g_hw_mu);
    linux_kill_pid(&g_hw.audio_beep_pid);
    snprintf(vol, sizeof(vol), "%u", (unsigned)g_hw.volume);
    snprintf(src, sizeof(src), "sine=frequency=%u:duration=%.3f", (unsigned)freq_hz, (double)duration_ms / 1000.0);
    const char* argv[] = {"ffplay", "-nodisp", "-autoexit", "-loglevel", "quiet", "-volume", vol, "-f", "lavfi", "-i", src, NULL};
    g_hw.audio_beep_pid = linux_spawn_bg(argv);
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_audio_volume(void* ctx, uint8_t percent) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.volume = percent > 100 ? 100 : percent;
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_audio_stop(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    linux_kill_pid(&g_hw.audio_beep_pid);
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_audio_rec_start(void* ctx, const char* out_path) {
    (void)ctx;
    if (!out_path || !out_path[0]) return false;
    pthread_mutex_lock(&g_hw_mu);
    linux_kill_pid(&g_hw.rec_pid);
    g_hw.rec_paused = false;
    snprintf(g_hw.rec_path, sizeof(g_hw.rec_path), "%s", out_path);
    pid_t pid = (pid_t)-1;
    if (linux_bt_has_tool("arecord")) {
        const char* argv[] = {"arecord", "-f", "S16_LE", "-r", "16000", "-c", "1", "-t", "wav", out_path, NULL};
        pid = linux_spawn_bg(argv);
    } else if (linux_bt_has_tool("ffmpeg")) {
        const char* argv[] = {"ffmpeg", "-y", "-loglevel", "quiet", "-f", "alsa", "-i", "default", "-ac", "1", "-ar", "16000", out_path, NULL};
        pid = linux_spawn_bg(argv);
    }
    if (pid > 0) {
        struct timespec ts = {0, 40000000L};
        nanosleep(&ts, NULL);
        int st = 0;
        if (waitpid(pid, &st, WNOHANG) == pid) {
            pid = (pid_t)-1;
        }
    }
    g_hw.rec_pid = pid;
    pthread_mutex_unlock(&g_hw_mu);
    return pid > 0;
}

static bool linux_audio_rec_pause(void* ctx, bool paused) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.rec_pid <= 0) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    kill(g_hw.rec_pid, paused ? SIGSTOP : SIGCONT);
    g_hw.rec_paused = paused;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static bool linux_audio_rec_stop(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    bool was_rec = (g_hw.rec_pid > 0);
    if (g_hw.rec_pid > 0 && g_hw.rec_paused) {
        kill(g_hw.rec_pid, SIGCONT);
    }
    linux_kill_pid(&g_hw.rec_pid);
    g_hw.rec_paused = false;
    bool file_ok = (g_hw.rec_path[0] != '\0' && access(g_hw.rec_path, R_OK) == 0);
    pthread_mutex_unlock(&g_hw_mu);
    return was_rec && file_ok;
}

static int32_t linux_audio_rec_amp(void* ctx) {
    (void)ctx;
    char path[512] = {0};
    bool active = false;
    pthread_mutex_lock(&g_hw_mu);
    active = (g_hw.rec_pid > 0 && !g_hw.rec_paused);
    if (active) snprintf(path, sizeof(path), "%s", g_hw.rec_path);
    pthread_mutex_unlock(&g_hw_mu);
    if (!active || path[0] == '\0') return 0;

    int fd = open(path, O_RDONLY);
    if (fd < 0) return 0;
    struct stat st;
    if (fstat(fd, &st) != 0 || st.st_size <= 44) {
        close(fd);
        return 0;
    }
    off_t want = 1024;
    if (st.st_size - 44 < want) want = st.st_size - 44;
    if (lseek(fd, st.st_size - want, SEEK_SET) < 0) {
        close(fd);
        return 0;
    }
    uint8_t buf[1024];
    ssize_t n = read(fd, buf, (size_t)want);
    close(fd);
    if (n < 2) return 0;
    int32_t peak = 0;
    for (ssize_t i = 0; i + 1 < n; i += 2) {
        int16_t s = (int16_t)((uint16_t)buf[i] | ((uint16_t)buf[i + 1] << 8));
        int32_t a = s < 0 ? -(int32_t)s : (int32_t)s;
        if (a > peak) peak = a;
    }
    int32_t pct = (peak * 100) / 32768;
    return pct > 100 ? 100 : pct;
}

static bool linux_audio_rec_is_recording(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    bool r = (g_hw.rec_pid > 0);
    pthread_mutex_unlock(&g_hw_mu);
    return r;
}

static bool linux_audio_set_eq_preset(void* ctx, int32_t preset_index) {
    (void)ctx;
    if (preset_index < 0 || preset_index > 4) return false;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.eq_preset = preset_index;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

/* --- 4. Storage HAL (POSIX relative sandbox path) --- */
static bool safe_linux_path(const char* rel_path, char* out, size_t cap) {
    if (!rel_path || !rel_path[0] || rel_path[0] == '/' ||
        strchr(rel_path, '\\') != NULL || strstr(rel_path, "..") != NULL) {
        return false;
    }
    int n = snprintf(out, cap, "./nokia_fs/%s", rel_path);
    return n > 0 && (size_t)n < cap;
}

static bool ensure_linux_parent_dirs(const char* full_path) {
    char tmp[256];
    size_t len = strlen(full_path);
    if (len == 0 || len >= sizeof(tmp)) return false;
    memcpy(tmp, full_path, len + 1u);
    for (char* p = tmp + 2; *p; ++p) {
        if (*p == '/') {
            *p = '\0';
            if (mkdir(tmp, 0755) != 0 && errno != EEXIST) return false;
            *p = '/';
        }
    }
    return true;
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
    if (mkdir("./nokia_fs", 0755) != 0 && errno != EEXIST) return false;
    char buf[256];
    if (!safe_linux_path(rel_path, buf, sizeof(buf))) return false;
    if (!ensure_linux_parent_dirs(buf)) return false;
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

static const char* linux_storage_get_data_dir(void* ctx) {
    (void)ctx;
    static char data_dir[512] = {0};
    pthread_mutex_lock(&g_hw_mu);
    if (data_dir[0] == '\0') {
        const char* env_dir = getenv("NOKIA_DATA_DIR");
        const char* xdg = getenv("XDG_DATA_HOME");
        const char* home = getenv("HOME");
        if (env_dir && env_dir[0]) {
            snprintf(data_dir, sizeof(data_dir), "%s", env_dir);
        } else if (xdg && xdg[0]) {
            snprintf(data_dir, sizeof(data_dir), "%s/nokia-os", xdg);
        } else if (home && home[0]) {
            snprintf(data_dir, sizeof(data_dir), "%s/.local/share/nokia-os", home);
        } else {
            snprintf(data_dir, sizeof(data_dir), "./nokia_fs");
        }
        mkdir(data_dir, 0755);
    }
    pthread_mutex_unlock(&g_hw_mu);
    return data_dir;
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
    const char* fn = "none";
    switch (mode) {
        case NOKIA_USB_MODE_CHARGE_ONLY: fn = "charge_only"; break;
        case NOKIA_USB_MODE_MASS_STORAGE: fn = "mass_storage"; break;
        case NOKIA_USB_MODE_PTP: fn = "ptp"; break;
        default: fn = "none"; break;
    }
    bool wrote = false;
    FILE* f = fopen("/sys/class/android_usb/android0/functions", "w");
    if (f) {
        fprintf(f, "%s\n", fn);
        wrote = (fclose(f) == 0);
    } else if (access("/sys/kernel/config/usb_gadget", W_OK) == 0) {
        FILE* udc = fopen("/sys/kernel/config/usb_gadget/g1/UDC", "w");
        if (udc) {
            fprintf(udc, "%s\n", mode == NOKIA_USB_MODE_NONE ? "" : fn);
            wrote = (fclose(udc) == 0);
        }
    }
    if (!wrote) return false;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.usb_mode = mode;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

/* --- 8. Media Playback HAL (Linux mpv/ffplay/ffprobe subprocess pipeline) --- */
static bool linux_media_open(void* ctx, const char* path, NokiaMediaKind kind) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    linux_kill_pid(&g_hw.media_pid);
    if (!path || !path[0] || kind == NOKIA_MEDIA_NONE || access(path, R_OK) != 0) {
        g_hw.media_state = NOKIA_MEDIA_ERROR;
        g_hw.media_path[0] = '\0';
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.media_kind = kind;
    g_hw.media_state = NOKIA_MEDIA_STOPPED;
    g_hw.media_pos_ms = 0ULL;
    g_hw.media_dur_ms = 0ULL;
    snprintf(g_hw.media_path, sizeof(g_hw.media_path), "%s", path);
    pthread_mutex_unlock(&g_hw_mu);

    if (linux_bt_has_tool("ffprobe")) {
        char out[64];
        const char* argv[] = {"ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "default=noprint_wrappers=1:nokey=1", path, NULL};
        if (linux_bt_exec_capture(argv, out, sizeof(out)) == 0 && out[0] != '\0') {
            double sec = strtod(out, NULL);
            if (sec > 0.0) {
                pthread_mutex_lock(&g_hw_mu);
                g_hw.media_dur_ms = (uint64_t)(sec * 1000.0);
                pthread_mutex_unlock(&g_hw_mu);
            }
        }
    }
    return true;
}

static bool linux_media_play(void* ctx) {
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.media_kind == NOKIA_MEDIA_NONE || g_hw.media_state == NOKIA_MEDIA_ERROR || g_hw.media_path[0] == '\0') {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    if (g_hw.media_state == NOKIA_MEDIA_PAUSED && g_hw.media_pid > 0) {
        kill(g_hw.media_pid, SIGCONT);
        g_hw.media_state = NOKIA_MEDIA_PLAYING;
        g_hw.media_start_ms = linux_timer_monotonic_ms(ctx);
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    linux_kill_pid(&g_hw.media_pid);
    char vol_str[16];
    snprintf(vol_str, sizeof(vol_str), "%u", g_hw.media_muted ? 0u : (unsigned)g_hw.media_volume);
    const char* eq = linux_eq_filter_for_preset(g_hw.eq_preset);
    pid_t pid = (pid_t)-1;
    if (linux_bt_has_tool("ffplay")) {
        if (g_hw.media_kind == NOKIA_MEDIA_AUDIO) {
            if (eq[0] != '\0') {
                const char* argv[] = {"ffplay", "-nodisp", "-autoexit", "-loglevel", "quiet", "-volume", vol_str, "-af", eq, g_hw.media_path, NULL};
                pid = linux_spawn_bg(argv);
            } else {
                const char* argv[] = {"ffplay", "-nodisp", "-autoexit", "-loglevel", "quiet", "-volume", vol_str, g_hw.media_path, NULL};
                pid = linux_spawn_bg(argv);
            }
        } else {
            if (eq[0] != '\0') {
                const char* argv[] = {"ffplay", "-autoexit", "-loglevel", "quiet", "-volume", vol_str, "-af", eq, g_hw.media_path, NULL};
                pid = linux_spawn_bg(argv);
            } else {
                const char* argv[] = {"ffplay", "-autoexit", "-loglevel", "quiet", "-volume", vol_str, g_hw.media_path, NULL};
                pid = linux_spawn_bg(argv);
            }
        }
    } else if (linux_bt_has_tool("mpv")) {
        char mpv_vol[32];
        snprintf(mpv_vol, sizeof(mpv_vol), "--volume=%s", vol_str);
        if (g_hw.media_kind == NOKIA_MEDIA_AUDIO) {
            const char* argv[] = {"mpv", "--no-video", mpv_vol, g_hw.media_path, NULL};
            pid = linux_spawn_bg(argv);
        } else {
            const char* argv[] = {"mpv", mpv_vol, g_hw.media_path, NULL};
            pid = linux_spawn_bg(argv);
        }
    }
    g_hw.media_pid = pid;
    g_hw.media_state = (pid > 0) ? NOKIA_MEDIA_PLAYING : NOKIA_MEDIA_ERROR;
    g_hw.media_start_ms = linux_timer_monotonic_ms(ctx);
    pthread_mutex_unlock(&g_hw_mu);
    return pid > 0;
}

static bool linux_media_pause(void* ctx) {
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.media_state != NOKIA_MEDIA_PLAYING) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    if (g_hw.media_pid > 0) {
        kill(g_hw.media_pid, SIGSTOP);
    }
    uint64_t now = linux_timer_monotonic_ms(ctx);
    if (now >= g_hw.media_start_ms) g_hw.media_pos_ms += (now - g_hw.media_start_ms);
    g_hw.media_state = NOKIA_MEDIA_PAUSED;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_media_stop(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.media_pid > 0 && g_hw.media_state == NOKIA_MEDIA_PAUSED) {
        kill(g_hw.media_pid, SIGCONT);
    }
    linux_kill_pid(&g_hw.media_pid);
    g_hw.media_state = NOKIA_MEDIA_STOPPED;
    g_hw.media_pos_ms = 0ULL;
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_media_seek(void* ctx, uint64_t position_ms) {
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.media_kind == NOKIA_MEDIA_NONE) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.media_pos_ms = (g_hw.media_dur_ms > 0ULL && position_ms > g_hw.media_dur_ms)
        ? g_hw.media_dur_ms : position_ms;
    bool was_playing = (g_hw.media_state == NOKIA_MEDIA_PLAYING);
    if (was_playing && linux_bt_has_tool("ffplay")) {
        linux_kill_pid(&g_hw.media_pid);
        char ss[24];
        char vol_str[16];
        const char* eq = linux_eq_filter_for_preset(g_hw.eq_preset);
        snprintf(ss, sizeof(ss), "%.3f", (double)g_hw.media_pos_ms / 1000.0);
        snprintf(vol_str, sizeof(vol_str), "%u", g_hw.media_muted ? 0u : (unsigned)g_hw.media_volume);
        if (g_hw.media_kind == NOKIA_MEDIA_AUDIO) {
            if (eq[0] != '\0') {
                const char* argv[] = {"ffplay", "-nodisp", "-autoexit", "-loglevel", "quiet", "-ss", ss, "-volume", vol_str, "-af", eq, g_hw.media_path, NULL};
                g_hw.media_pid = linux_spawn_bg(argv);
            } else {
                const char* argv[] = {"ffplay", "-nodisp", "-autoexit", "-loglevel", "quiet", "-ss", ss, "-volume", vol_str, g_hw.media_path, NULL};
                g_hw.media_pid = linux_spawn_bg(argv);
            }
        } else {
            if (eq[0] != '\0') {
                const char* argv[] = {"ffplay", "-autoexit", "-loglevel", "quiet", "-ss", ss, "-volume", vol_str, "-af", eq, g_hw.media_path, NULL};
                g_hw.media_pid = linux_spawn_bg(argv);
            } else {
                const char* argv[] = {"ffplay", "-autoexit", "-loglevel", "quiet", "-ss", ss, "-volume", vol_str, g_hw.media_path, NULL};
                g_hw.media_pid = linux_spawn_bg(argv);
            }
        }
        g_hw.media_start_ms = linux_timer_monotonic_ms(ctx);
    }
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
    if (g_hw.media_pid > 0 && g_hw.media_state == NOKIA_MEDIA_PLAYING) {
        int st = 0;
        if (waitpid(g_hw.media_pid, &st, WNOHANG) == g_hw.media_pid) {
            g_hw.media_pid = (pid_t)-1;
            g_hw.media_state = NOKIA_MEDIA_STOPPED;
        }
    }
    NokiaMediaState st = g_hw.media_state;
    pthread_mutex_unlock(&g_hw_mu);
    return st;
}

static uint64_t linux_media_pos(void* ctx) {
    pthread_mutex_lock(&g_hw_mu);
    uint64_t pos = g_hw.media_pos_ms;
    if (g_hw.media_state == NOKIA_MEDIA_PLAYING) {
        uint64_t now = linux_timer_monotonic_ms(ctx);
        if (now >= g_hw.media_start_ms) pos += (now - g_hw.media_start_ms);
    }
    if (g_hw.media_dur_ms > 0ULL && pos > g_hw.media_dur_ms) pos = g_hw.media_dur_ms;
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
    (void)ctx;
    if (!path || !out_rgba || w <= 0 || h <= 0 || !linux_bt_has_tool("ffmpeg")) return -1;
    char scale[48];
    snprintf(scale, sizeof(scale), "scale=%d:%d", (int)w, (int)h);
    char tmpl[] = "/tmp/nokia_thumb_XXXXXX";
    int fd = mkstemp(tmpl);
    if (fd < 0) return -1;
    close(fd);
    const char* argv[] = {"ffmpeg", "-y", "-loglevel", "quiet", "-i", path, "-frames:v", "1", "-vf", scale, "-f", "rawvideo", "-pix_fmt", "rgba", tmpl, NULL};
    int rc = linux_bt_exec_capture(argv, NULL, 0u);
    int32_t res = -1;
    if (rc == 0) {
        int rfd = open(tmpl, O_RDONLY);
        if (rfd >= 0) {
            size_t need = (size_t)w * (size_t)h * 4u;
            uint8_t* dst = (uint8_t*)out_rgba;
            size_t got = 0u;
            while (got < need) {
                ssize_t r = read(rfd, dst + got, need - got);
                if (r <= 0) break;
                got += (size_t)r;
            }
            close(rfd);
            if (got == need) res = 0;
        }
    }
    unlink(tmpl);
    return res;
}

/* --- 9. Camera HAL (Linux V4L2 /dev/video0 + ffmpeg capture) --- */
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
    g_hw.camera_rec_paused = false;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_cam_close(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.cam_rec_pid > 0 && g_hw.camera_rec_paused) kill(g_hw.cam_rec_pid, SIGCONT);
    linux_kill_pid(&g_hw.cam_rec_pid);
    g_hw.camera_open = false;
    g_hw.camera_recording = false;
    g_hw.camera_rec_paused = false;
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_cam_photo(void* ctx, const char* out_path) {
    if (!linux_cam_available(ctx) || !out_path || !out_path[0] || !linux_bt_has_tool("ffmpeg")) {
        return false;
    }
    pthread_mutex_lock(&g_hw_mu);
    bool use_front = g_hw.camera_front;
    pthread_mutex_unlock(&g_hw_mu);
    const char* dev = use_front && access("/dev/video1", F_OK) == 0 ? "/dev/video1" : "/dev/video0";
    const char* argv[] = {"ffmpeg", "-y", "-loglevel", "quiet", "-f", "v4l2", "-i", dev, "-frames:v", "1", out_path, NULL};
    return linux_bt_exec_capture(argv, NULL, 0u) == 0 && access(out_path, R_OK) == 0;
}

static bool linux_cam_start_rec(void* ctx, const char* out_path) {
    if (!linux_cam_available(ctx) || !out_path || !out_path[0] || !linux_bt_has_tool("ffmpeg")) {
        return false;
    }
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.cam_rec_pid > 0 && g_hw.camera_rec_paused) kill(g_hw.cam_rec_pid, SIGCONT);
    linux_kill_pid(&g_hw.cam_rec_pid);
    const char* dev = g_hw.camera_front && access("/dev/video1", F_OK) == 0 ? "/dev/video1" : "/dev/video0";
    const char* argv[] = {"ffmpeg", "-y", "-loglevel", "quiet", "-f", "v4l2", "-i", dev, "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", out_path, NULL};
    pid_t pid = linux_spawn_bg(argv);
    g_hw.cam_rec_pid = pid;
    g_hw.camera_recording = (pid > 0);
    g_hw.camera_rec_paused = false;
    pthread_mutex_unlock(&g_hw_mu);
    return pid > 0;
}

static bool linux_cam_stop_rec(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.cam_rec_pid > 0) {
        if (g_hw.camera_rec_paused) kill(g_hw.cam_rec_pid, SIGCONT);
        kill(g_hw.cam_rec_pid, SIGINT);
        int st = 0;
        for (int i = 0; i < 20; ++i) {
            if (waitpid(g_hw.cam_rec_pid, &st, WNOHANG) == g_hw.cam_rec_pid) break;
            struct timespec ts = {0, 25000000L};
            nanosleep(&ts, NULL);
        }
        linux_kill_pid(&g_hw.cam_rec_pid);
    }
    g_hw.camera_recording = false;
    g_hw.camera_rec_paused = false;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static bool linux_cam_pause_rec(void* ctx, bool paused) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    if (!g_hw.camera_open || !g_hw.camera_recording || g_hw.cam_rec_pid <= 0) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    if (g_hw.camera_rec_paused == paused) {
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    if (kill(g_hw.cam_rec_pid, paused ? SIGSTOP : SIGCONT) != 0) {
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.camera_rec_paused = paused;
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

/* --- 10. SMTP / IMAP Email HAL (TLS/STARTTLS via openssl s_client) --- */
static bool linux_mail_sanitize_field(const char* raw, char* out, size_t cap) {
    if (!raw || !out || cap < 2u) return false;
    size_t len = 0u;
    for (size_t i = 0u; raw[i] != '\0' && len + 1u < cap; ++i) {
        unsigned char c = (unsigned char)raw[i];
        if (c < 0x20u || c == 0x7Fu) return false;
        out[len++] = (char)c;
    }
    out[len] = '\0';
    return len > 0u;
}

static bool linux_mail_b64_encode(const uint8_t* in, size_t in_len, char* out, size_t out_cap) {
    static const char kTbl[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    size_t out_len = ((in_len + 2u) / 3u) * 4u;
    if (out_len + 1u > out_cap) return false;
    size_t j = 0u;
    for (size_t i = 0u; i < in_len; i += 3u) {
        uint32_t v = ((uint32_t)in[i]) << 16;
        if (i + 1u < in_len) v |= ((uint32_t)in[i + 1u]) << 8;
        if (i + 2u < in_len) v |= (uint32_t)in[i + 2u];
        out[j++] = kTbl[(v >> 18) & 0x3Fu];
        out[j++] = kTbl[(v >> 12) & 0x3Fu];
        out[j++] = (i + 1u < in_len) ? kTbl[(v >> 6) & 0x3Fu] : '=';
        out[j++] = (i + 2u < in_len) ? kTbl[v & 0x3Fu] : '=';
    }
    out[j] = '\0';
    return true;
}

static bool linux_mail_exec_tls_session(
    const char* host,
    int32_t port,
    bool starttls_smtp,
    const char* tx_data,
    size_t tx_len,
    char* rx_buf,
    size_t rx_cap
) {
    if (!host || !host[0] || port <= 0 || port > 65535 || !linux_bt_has_tool("openssl")) {
        return false;
    }
    char target[320];
    int n = snprintf(target, sizeof(target), "%s:%d", host, (int)port);
    if (n <= 0 || (size_t)n >= sizeof(target)) return false;

    int in_pipe[2] = {-1, -1};
    int out_pipe[2] = {-1, -1};
    if (pipe(in_pipe) != 0) return false;
    if (pipe(out_pipe) != 0) {
        close(in_pipe[0]);
        close(in_pipe[1]);
        return false;
    }

    pid_t pid = fork();
    if (pid < 0) {
        close(in_pipe[0]); close(in_pipe[1]);
        close(out_pipe[0]); close(out_pipe[1]);
        return false;
    }
    if (pid == 0) {
        close(in_pipe[1]);
        close(out_pipe[0]);
        dup2(in_pipe[0], STDIN_FILENO);
        dup2(out_pipe[1], STDOUT_FILENO);
        int devnull = open("/dev/null", O_WRONLY);
        if (devnull >= 0) {
            dup2(devnull, STDERR_FILENO);
            if (devnull > 2) close(devnull);
        }
        close(in_pipe[0]);
        close(out_pipe[1]);
        char* argv[10];
        int k = 0;
        argv[k++] = "openssl";
        argv[k++] = "s_client";
        argv[k++] = "-quiet";
        argv[k++] = "-crlf";
        argv[k++] = "-connect";
        argv[k++] = target;
        if (starttls_smtp) {
            argv[k++] = "-starttls";
            argv[k++] = "smtp";
        }
        argv[k] = NULL;
        execvp("openssl", argv);
        _exit(127);
    }
    close(in_pipe[0]);
    close(out_pipe[1]);

    size_t sent = 0u;
    while (sent < tx_len) {
        ssize_t w = write(in_pipe[1], tx_data + sent, tx_len - sent);
        if (w <= 0) break;
        sent += (size_t)w;
    }
    close(in_pipe[1]);

    if (rx_buf && rx_cap > 1u) {
        size_t got = 0u;
        while (got + 1u < rx_cap) {
            ssize_t r = read(out_pipe[0], rx_buf + got, (rx_cap - 1u) - got);
            if (r < 0) {
                if (errno == EINTR) continue;
                break;
            }
            if (r == 0) break;
            got += (size_t)r;
        }
        rx_buf[got] = '\0';
    }
    close(out_pipe[0]);
    int st = 0;
    waitpid(pid, &st, 0);
    return WIFEXITED(st) && WEXITSTATUS(st) == 0;
}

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
    const char* host = getenv("NOKIA_SMTP_HOST");
    const char* email = getenv("NOKIA_SMTP_EMAIL");
    return linux_bt_has_tool("openssl") && host && host[0] != '\0' && email && email[0] != '\0';
}

static bool linux_mail_send_smtp(
    void* ctx,
    const char* host,
    int32_t port,
    int32_t security,
    const char* username,
    const char* password,
    const char* from_email,
    const char* to_email,
    const char* rfc5322_body
) {
    (void)ctx;
    char chost[256], cfrom[256], cto[256], cuser[256];
    if (!linux_mail_sanitize_field(host, chost, sizeof(chost)) ||
        !linux_mail_sanitize_field(from_email, cfrom, sizeof(cfrom)) ||
        !linux_mail_sanitize_field(to_email, cto, sizeof(cto)) ||
        !rfc5322_body || !rfc5322_body[0]) {
        return false;
    }
    if (security == 2) return false;
    if (!linux_mail_sanitize_field(username && username[0] ? username : cfrom, cuser, sizeof(cuser))) {
        return false;
    }

    char script[16384];
    int pos = snprintf(script, sizeof(script), "EHLO nokia.local\r\n");
    if (pos <= 0) return false;

    if (password && password[0] != '\0') {
        uint8_t raw[512];
        size_t ulen = strlen(cuser);
        size_t plen = strlen(password);
        if (2u + ulen + plen < sizeof(raw)) {
            raw[0] = 0u;
            memcpy(raw + 1u, cuser, ulen);
            raw[1u + ulen] = 0u;
            memcpy(raw + 2u + ulen, password, plen);
            char b64[768];
            if (linux_mail_b64_encode(raw, 2u + ulen + plen, b64, sizeof(b64))) {
                int w = snprintf(script + pos, sizeof(script) - (size_t)pos, "AUTH PLAIN %s\r\n", b64);
                if (w <= 0 || (size_t)w >= sizeof(script) - (size_t)pos) return false;
                pos += w;
            }
        }
    }
    int tail = snprintf(script + pos, sizeof(script) - (size_t)pos,
                        "MAIL FROM:<%s>\r\nRCPT TO:<%s>\r\nDATA\r\n%s\r\n.\r\nQUIT\r\n",
                        cfrom, cto, rfc5322_body);
    if (tail <= 0 || (size_t)tail >= sizeof(script) - (size_t)pos) return false;
    pos += tail;

    char rx[4096] = {0};
    bool ok = linux_mail_exec_tls_session(chost, port > 0 ? port : 587, security == 0, script, (size_t)pos, rx, sizeof(rx));
    if (!ok) return false;
    bool saw_data_354 = false;
    bool saw_final_250 = false;
    char* saveptr = NULL;
    for (char* line = strtok_r(rx, "\r\n", &saveptr); line != NULL; line = strtok_r(NULL, "\r\n", &saveptr)) {
        if (line[0] == '4' || line[0] == '5') return false;
        if (strncmp(line, "354", 3) == 0) saw_data_354 = true;
        else if (saw_data_354 && strncmp(line, "250", 3) == 0) saw_final_250 = true;
    }
    return saw_data_354 && saw_final_250;
}

static bool linux_starts_with_ci(const char* s, const char* prefix) {
    if (!s || !prefix) return false;
    while (*prefix != '\0') {
        if (tolower((unsigned char)*s) != tolower((unsigned char)*prefix)) return false;
        ++s;
        ++prefix;
    }
    return true;
}

static bool linux_json_append_escaped(char* out, size_t cap, size_t* pos, const char* src, size_t max_chars) {
    if (!out || !pos || !src) return false;
    size_t count = 0u;
    for (size_t i = 0u; src[i] != '\0' && count < max_chars; ++i, ++count) {
        unsigned char c = (unsigned char)src[i];
        if (c < 0x20u) continue;
        if (c == '"' || c == '\\') {
            if (*pos + 3u >= cap) return false;
            out[(*pos)++] = '\\';
            out[(*pos)++] = (char)c;
        } else {
            if (*pos + 2u >= cap) return false;
            out[(*pos)++] = (char)c;
        }
    }
    out[*pos] = '\0';
    return true;
}

static bool linux_mail_sync_imap(
    void* ctx,
    const char* host,
    int32_t port,
    const char* username,
    const char* password,
    int32_t max_messages,
    char* out_json,
    size_t max_len
) {
    (void)ctx;
    if (out_json && max_len > 0u) out_json[0] = '\0';
    char chost[256], cuser[256], cpass[256];
    if (!linux_mail_sanitize_field(host, chost, sizeof(chost)) ||
        !linux_mail_sanitize_field(username, cuser, sizeof(cuser)) ||
        !linux_mail_sanitize_field(password, cpass, sizeof(cpass)) ||
        !out_json || max_len < 16u) {
        return false;
    }
    if (max_messages <= 0) max_messages = 10;
    if (max_messages > 25) max_messages = 25;

    char script[1024];
    int pos = snprintf(script, sizeof(script),
                       "A1 LOGIN \"%s\" \"%s\"\r\n"
                       "A2 SELECT INBOX\r\n"
                       "A3 FETCH 1:%d (BODY.PEEK[HEADER.FIELDS (FROM SUBJECT)])\r\n"
                       "A4 LOGOUT\r\n",
                       cuser, cpass, (int)max_messages);
    if (pos <= 0 || (size_t)pos >= sizeof(script)) return false;

    char raw_rx[32768];
    if (!linux_mail_exec_tls_session(chost, port > 0 ? port : 993, false, script, (size_t)pos, raw_rx, sizeof(raw_rx))) {
        return false;
    }
    if (strstr(raw_rx, "A1 OK") == NULL && strstr(raw_rx, "a1 OK") == NULL) {
        return false;
    }

    size_t jpos = 0u;
    out_json[jpos++] = '[';
    out_json[jpos] = '\0';
    bool first = true;
    bool in_msg = false;
    char cur_subj[256] = {0};
    char cur_from[192] = {0};
    char* saveptr = NULL;
    for (char* line = strtok_r(raw_rx, "\r\n", &saveptr); ; line = strtok_r(NULL, "\r\n", &saveptr)) {
        const bool is_fetch = (line != NULL && line[0] == '*' && strstr(line, "FETCH") != NULL);
        if (line == NULL || is_fetch) {
            if (in_msg && (cur_subj[0] != '\0' || cur_from[0] != '\0')) {
                if (!first) {
                    if (jpos + 2u >= max_len) break;
                    out_json[jpos++] = ',';
                }
                if (jpos + 16u >= max_len) break;
                int w = snprintf(out_json + jpos, max_len - jpos, "{\"subject\":\"");
                if (w <= 0 || (size_t)w >= max_len - jpos) break;
                jpos += (size_t)w;
                if (!linux_json_append_escaped(out_json, max_len, &jpos, cur_subj, 120u)) break;
                w = snprintf(out_json + jpos, max_len - jpos, "\",\"from\":\"");
                if (w <= 0 || (size_t)w >= max_len - jpos) break;
                jpos += (size_t)w;
                if (!linux_json_append_escaped(out_json, max_len, &jpos, cur_from, 80u)) break;
                if (jpos + 3u >= max_len) break;
                out_json[jpos++] = '"';
                out_json[jpos++] = '}';
                out_json[jpos] = '\0';
                first = false;
            }
            cur_subj[0] = '\0';
            cur_from[0] = '\0';
            if (line == NULL) break;
            in_msg = true;
            continue;
        }
        if (!in_msg) continue;
        if (linux_starts_with_ci(line, "Subject:")) {
            const char* v = line + 8;
            while (*v == ' ' || *v == '\t') ++v;
            snprintf(cur_subj, sizeof(cur_subj), "%s", v);
        } else if (linux_starts_with_ci(line, "From:")) {
            const char* v = line + 5;
            while (*v == ' ' || *v == '\t') ++v;
            snprintf(cur_from, sizeof(cur_from), "%s", v);
        }
    }
    if (jpos + 2u <= max_len) {
        out_json[jpos++] = ']';
        out_json[jpos] = '\0';
    }
    return true;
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

static bool linux_radio_is_headset_plugged(void* ctx) {
    (void)ctx;
    /* Probe ALSA/extcon jack state when available; false on headless host */
    return access("/sys/class/switch/h2w/state", R_OK) == 0;
}

static bool linux_radio_play_stream(void* ctx, const char* url) {
    (void)ctx;
    if (!url || (strncmp(url, "https://", 8) != 0 && strncmp(url, "http://", 7) != 0)) {
        return false;
    }
    pthread_mutex_lock(&g_hw_mu);
    linux_kill_pid(&g_hw.radio_stream_pid);
    char vol_str[16];
    snprintf(vol_str, sizeof(vol_str), "%u", (unsigned)g_hw.volume);
    const char* eq = linux_eq_filter_for_preset(g_hw.eq_preset);
    pid_t pid = (pid_t)-1;
    if (linux_bt_has_tool("ffplay")) {
        if (eq[0] != '\0') {
            const char* argv[] = {"ffplay", "-nodisp", "-loglevel", "quiet", "-volume", vol_str, "-af", eq, url, NULL};
            pid = linux_spawn_bg(argv);
        } else {
            const char* argv[] = {"ffplay", "-nodisp", "-loglevel", "quiet", "-volume", vol_str, url, NULL};
            pid = linux_spawn_bg(argv);
        }
    } else if (linux_bt_has_tool("mpv")) {
        char mpv_vol[32];
        snprintf(mpv_vol, sizeof(mpv_vol), "--volume=%s", vol_str);
        const char* argv[] = {"mpv", "--no-video", mpv_vol, url, NULL};
        pid = linux_spawn_bg(argv);
    }
    g_hw.radio_stream_pid = pid;
    pthread_mutex_unlock(&g_hw_mu);
    return pid > 0;
}

static void linux_radio_stop_stream(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    linux_kill_pid(&g_hw.radio_stream_pid);
    pthread_mutex_unlock(&g_hw_mu);
}

static void linux_url_encode(const char* src, char* out, size_t cap) {
    static const char kHex[] = "0123456789ABCDEF";
    if (!out || cap == 0u) return;
    size_t j = 0u;
    if (src) {
        for (size_t i = 0u; src[i] != '\0' && j + 4u < cap; ++i) {
            unsigned char c = (unsigned char)src[i];
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') ||
                c == '-' || c == '_' || c == '.') {
                out[j++] = (char)c;
            } else {
                out[j++] = '%';
                out[j++] = kHex[(c >> 4) & 0x0Fu];
                out[j++] = kHex[c & 0x0Fu];
            }
        }
    }
    out[j] = '\0';
}

static bool linux_radio_fetch_directory(void* ctx, const char* country_code, const char* query, char* out_json, size_t max_len) {
    (void)ctx;
    if (!out_json || max_len < 4u) return false;
    out_json[0] = '\0';
    if (!linux_bt_has_tool("curl")) return false;
    char clean_cc[8] = {0};
    size_t cci = 0u;
    if (country_code) {
        for (size_t i = 0u; country_code[i] != '\0' && cci + 1u < sizeof(clean_cc); ++i) {
            unsigned char c = (unsigned char)country_code[i];
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                clean_cc[cci++] = (char)toupper(c);
            }
        }
    }
    if (clean_cc[0] == '\0') snprintf(clean_cc, sizeof(clean_cc), "%s", "IN");
    char enc_query[192] = {0};
    linux_url_encode(query, enc_query, sizeof(enc_query));
    char url[512];
    if (enc_query[0] != '\0') {
        snprintf(url, sizeof(url), "https://de1.api.radio-browser.info/json/stations/search?is_https=true&countrycode=%s&name=%s&limit=25&order=clickcount&reverse=true", clean_cc, enc_query);
    } else {
        snprintf(url, sizeof(url), "https://de1.api.radio-browser.info/json/stations/search?is_https=true&countrycode=%s&limit=25&order=clickcount&reverse=true", clean_cc);
    }
    const char* argv[] = {"curl", "-fsSL", "--max-time", "8", url, NULL};
    return linux_bt_exec_capture(argv, out_json, max_len) == 0 && out_json[0] == '[';
}

/* --- 12. Bluetooth HAL (Linux BlueZ / sysfs / OBEX without shell injection) --- */
static bool linux_bt_is_valid_mac(const char* addr) {
    if (!addr || strlen(addr) != 17u) return false;
    for (size_t i = 0; i < 17u; ++i) {
        unsigned char c = (unsigned char)addr[i];
        if ((i % 3u) == 2u) {
            if (c != ':') return false;
        } else {
            if (!isxdigit(c)) return false;
        }
    }
    return true;
}

static bool linux_bt_has_tool(const char* name) {
    static const char* const kDirs[4] = {"/usr/bin", "/bin", "/usr/local/bin", "/sbin"};
    char path[128];
    for (size_t i = 0; i < 4u; ++i) {
        int n = snprintf(path, sizeof(path), "%s/%s", kDirs[i], name);
        if (n > 0 && (size_t)n < sizeof(path) && access(path, X_OK) == 0) {
            return true;
        }
    }
    return false;
}

static int linux_bt_exec_capture(const char* const argv[], char* out_buf, size_t out_cap) {
    int pipefd[2] = {-1, -1};
    if (out_buf && out_cap > 0u) {
        out_buf[0] = '\0';
        if (pipe(pipefd) != 0) return -1;
    }
    pid_t pid = fork();
    if (pid < 0) {
        if (pipefd[0] >= 0) close(pipefd[0]);
        if (pipefd[1] >= 0) close(pipefd[1]);
        return -1;
    }
    if (pid == 0) {
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDIN_FILENO);
            if (pipefd[1] < 0) dup2(devnull, STDOUT_FILENO);
            dup2(devnull, STDERR_FILENO);
            if (devnull > 2) close(devnull);
        }
        if (pipefd[1] >= 0) {
            close(pipefd[0]);
            dup2(pipefd[1], STDOUT_FILENO);
            if (pipefd[1] > 2) close(pipefd[1]);
        }
        /* execvp requires char* const* per POSIX */
        char* exec_argv[16];
        size_t i = 0;
        while (i < 15u && argv[i] != NULL) {
            size_t len = strlen(argv[i]) + 1u;
            exec_argv[i] = (char*)malloc(len);
            if (!exec_argv[i]) _exit(127);
            memcpy(exec_argv[i], argv[i], len);
            ++i;
        }
        exec_argv[i] = NULL;
        execvp(exec_argv[0], exec_argv);
        _exit(127);
    }
    if (pipefd[1] >= 0) close(pipefd[1]);
    if (pipefd[0] >= 0 && out_buf && out_cap > 1u) {
        size_t total = 0u;
        while (total + 1u < out_cap) {
            ssize_t r = read(pipefd[0], out_buf + total, (out_cap - 1u) - total);
            if (r < 0) {
                if (errno == EINTR) continue;
                break;
            }
            if (r == 0) break;
            total += (size_t)r;
        }
        out_buf[total] = '\0';
        close(pipefd[0]);
    } else if (pipefd[0] >= 0) {
        close(pipefd[0]);
    }
    int status = 0;
    if (waitpid(pid, &status, 0) < 0) return -1;
    if (!WIFEXITED(status)) return -1;
    return WEXITSTATUS(status);
}

static void* linux_bt_scan_worker(void* arg) {
    (void)arg;
    pid_t child = fork();
    if (child == 0) {
        int devnull = open("/dev/null", O_RDWR);
        if (devnull >= 0) {
            dup2(devnull, STDIN_FILENO);
            dup2(devnull, STDOUT_FILENO);
            dup2(devnull, STDERR_FILENO);
            if (devnull > 2) close(devnull);
        }
        char arg0[] = "bluetoothctl";
        char arg1[] = "scan";
        char arg2[] = "on";
        char* scan_argv[] = {arg0, arg1, arg2, NULL};
        execvp(arg0, scan_argv);
        _exit(127);
    }
    if (child > 0) {
        pthread_mutex_lock(&g_hw_mu);
        g_hw.bt_scan_pid = child;
        pthread_mutex_unlock(&g_hw_mu);

        for (int tick = 0; tick < 80; ++tick) {
            pthread_mutex_lock(&g_hw_mu);
            bool stop_req = g_hw.bt_scan_stop_req || !g_hw.bt_enabled;
            pthread_mutex_unlock(&g_hw_mu);
            if (stop_req) break;
            int st = 0;
            if (waitpid(child, &st, WNOHANG) == child) {
                child = (pid_t)-1;
                break;
            }
            struct timespec ts = {0, 100000000L};
            nanosleep(&ts, NULL);
        }
        if (child > 0) {
            kill(child, SIGTERM);
            int st = 0;
            waitpid(child, &st, 0);
        }
        const char* off_argv[] = {"bluetoothctl", "scan", "off", NULL};
        (void)linux_bt_exec_capture(off_argv, NULL, 0u);
    }
    pthread_mutex_lock(&g_hw_mu);
    g_hw.bt_scan_pid = (pid_t)-1;
    g_hw.bt_scanning = false;
    g_hw.bt_scan_stop_req = false;
    pthread_mutex_unlock(&g_hw_mu);
    return NULL;
}

static bool linux_bt_available(void* ctx) {
    (void)ctx;
    if (access("/sys/class/bluetooth/hci0", F_OK) == 0) return true;
    return access("/run/dbus/system_bus_socket", F_OK) == 0 && linux_bt_has_tool("bluetoothctl");
}

static bool linux_bt_is_enabled(void* ctx) {
    if (!linux_bt_available(ctx)) return false;
    char out[1024];
    const char* argv[] = {"bluetoothctl", "show", NULL};
    if (linux_bt_exec_capture(argv, out, sizeof(out)) == 0 && out[0] != '\0') {
        bool powered = strstr(out, "Powered: yes") != NULL;
        pthread_mutex_lock(&g_hw_mu);
        g_hw.bt_enabled = powered;
        pthread_mutex_unlock(&g_hw_mu);
        return powered;
    }
    pthread_mutex_lock(&g_hw_mu);
    bool en = g_hw.bt_enabled;
    pthread_mutex_unlock(&g_hw_mu);
    return en;
}

static void linux_bt_stop_scan(void* ctx) {
    (void)ctx;
    pthread_t th;
    bool join_needed = false;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.bt_scan_stop_req = true;
    if (g_hw.bt_scan_pid > 0) {
        kill(g_hw.bt_scan_pid, SIGTERM);
    }
    join_needed = g_hw.bt_scan_thread_active;
    th = g_hw.bt_scan_thread;
    g_hw.bt_scan_thread_active = false;
    g_hw.bt_scanning = false;
    pthread_mutex_unlock(&g_hw_mu);
    if (join_needed) {
        pthread_join(th, NULL);
    }
}

static bool linux_bt_set_enabled(void* ctx, bool enabled) {
    if (!linux_bt_available(ctx)) return false;
    if (!enabled) {
        linux_bt_stop_scan(ctx);
    }
    const char* argv[] = {"bluetoothctl", "power", enabled ? "on" : "off", NULL};
    if (linux_bt_exec_capture(argv, NULL, 0u) == 0) {
        pthread_mutex_lock(&g_hw_mu);
        g_hw.bt_enabled = enabled;
        if (!enabled) g_hw.bt_discoverable = false;
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    return false;
}

static bool linux_bt_set_discoverable(void* ctx, bool discoverable, uint32_t timeout_sec) {
    (void)timeout_sec;
    if (!linux_bt_available(ctx)) return false;
    const char* argv[] = {"bluetoothctl", "discoverable", discoverable ? "on" : "off", NULL};
    if (linux_bt_exec_capture(argv, NULL, 0u) == 0) {
        pthread_mutex_lock(&g_hw_mu);
        g_hw.bt_discoverable = discoverable;
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    return false;
}

static bool linux_bt_set_name(void* ctx, const char* name) {
    if (!name || !name[0]) return false;
    char clean[64];
    size_t len = 0u;
    for (size_t i = 0; name[i] != '\0' && len + 1u < sizeof(clean); ++i) {
        unsigned char c = (unsigned char)name[i];
        if (c >= 0x20u && c != 0x7Fu) clean[len++] = (char)c;
    }
    clean[len] = '\0';
    if (len == 0u) return false;
    pthread_mutex_lock(&g_hw_mu);
    memcpy(g_hw.bt_name, clean, len + 1u);
    pthread_mutex_unlock(&g_hw_mu);
    if (!linux_bt_available(ctx)) return false;
    const char* argv[] = {"bluetoothctl", "system-alias", clean, NULL};
    return linux_bt_exec_capture(argv, NULL, 0u) == 0;
}

static bool linux_bt_start_scan(void* ctx) {
    if (!linux_bt_available(ctx) || !linux_bt_is_enabled(ctx)) return false;
    linux_bt_stop_scan(ctx);
    pthread_mutex_lock(&g_hw_mu);
    g_hw.bt_scanning = true;
    g_hw.bt_scan_stop_req = false;
    if (pthread_create(&g_hw.bt_scan_thread, NULL, linux_bt_scan_worker, NULL) != 0) {
        g_hw.bt_scanning = false;
        pthread_mutex_unlock(&g_hw_mu);
        return false;
    }
    g_hw.bt_scan_thread_active = true;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static bool linux_bt_is_scanning(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    bool s = g_hw.bt_scanning;
    pthread_mutex_unlock(&g_hw_mu);
    return s;
}

static NokiaBtDeviceClass linux_bt_class_from_info(const char* info_buf) {
    if (!info_buf) return NOKIA_BT_DEV_UNKNOWN;
    if (strstr(info_buf, "audio-headset") || strstr(info_buf, "audio-headphones") ||
        strstr(info_buf, "audio-card") || strstr(info_buf, "Audio Sink")) {
        return NOKIA_BT_DEV_AUDIO;
    }
    if (strstr(info_buf, "phone") || strstr(info_buf, "Phone")) {
        return NOKIA_BT_DEV_PHONE;
    }
    if (strstr(info_buf, "computer")) {
        return NOKIA_BT_DEV_COMPUTER;
    }
    if (strstr(info_buf, "input-")) {
        return NOKIA_BT_DEV_PERIPHERAL;
    }
    return NOKIA_BT_DEV_UNKNOWN;
}

static int32_t linux_bt_get_devices(void* ctx, NokiaHalBtDevice* out_devices, int32_t max_count) {
    if (!out_devices || max_count <= 0 || !linux_bt_available(ctx)) return 0;
    char dev_out[8192];
    const char* argv[] = {"bluetoothctl", "devices", NULL};
    if (linux_bt_exec_capture(argv, dev_out, sizeof(dev_out)) != 0 || dev_out[0] == '\0') {
        return 0;
    }
    int32_t count = 0;
    char* saveptr = NULL;
    for (char* line = strtok_r(dev_out, "\r\n", &saveptr);
         line != NULL && count < max_count;
         line = strtok_r(NULL, "\r\n", &saveptr)) {
        if (strncmp(line, "Device ", 7) != 0) continue;
        const char* mac_start = line + 7;
        char mac[24] = {0};
        if (strlen(mac_start) < 17u) continue;
        memcpy(mac, mac_start, 17u);
        mac[17] = '\0';
        if (!linux_bt_is_valid_mac(mac)) continue;

        NokiaHalBtDevice item;
        memset(&item, 0, sizeof(item));
        memcpy(item.addr, mac, 18u);
        item.rssi = -70;
        const char* name_start = (strlen(mac_start) > 18u) ? (mac_start + 18u) : mac;
        snprintf(item.name, sizeof(item.name), "%s", name_start[0] ? name_start : mac);

        char info_out[2048];
        const char* info_argv[] = {"bluetoothctl", "info", mac, NULL};
        if (linux_bt_exec_capture(info_argv, info_out, sizeof(info_out)) == 0 && info_out[0] != '\0') {
            item.paired = strstr(info_out, "Paired: yes") != NULL;
            item.connected = strstr(info_out, "Connected: yes") != NULL;
            item.dev_class = linux_bt_class_from_info(info_out);
            const char* rssi_ptr = strstr(info_out, "RSSI:");
            if (rssi_ptr != NULL) {
                int rssi_val = 0;
                if (sscanf(rssi_ptr + 5, "%d", &rssi_val) == 1) {
                    if (rssi_val >= -127 && rssi_val <= 20) item.rssi = (int32_t)rssi_val;
                }
            }
        }
        out_devices[count++] = item;
    }
    return count;
}

static bool linux_bt_pair(void* ctx, const char* addr) {
    if (!linux_bt_available(ctx) || !linux_bt_is_valid_mac(addr)) return false;
    const char* pair_argv[] = {"bluetoothctl", "pair", addr, NULL};
    if (linux_bt_exec_capture(pair_argv, NULL, 0u) != 0) return false;
    const char* trust_argv[] = {"bluetoothctl", "trust", addr, NULL};
    (void)linux_bt_exec_capture(trust_argv, NULL, 0u);
    return true;
}

static bool linux_bt_unpair(void* ctx, const char* addr) {
    if (!linux_bt_available(ctx) || !linux_bt_is_valid_mac(addr)) return false;
    const char* argv[] = {"bluetoothctl", "remove", addr, NULL};
    return linux_bt_exec_capture(argv, NULL, 0u) == 0;
}

static bool linux_bt_connect(void* ctx, const char* addr) {
    if (!linux_bt_available(ctx) || !linux_bt_is_valid_mac(addr)) return false;
    const char* argv[] = {"bluetoothctl", "connect", addr, NULL};
    return linux_bt_exec_capture(argv, NULL, 0u) == 0;
}

static void linux_bt_disconnect(void* ctx, const char* addr) {
    if (!linux_bt_available(ctx) || !linux_bt_is_valid_mac(addr)) return;
    const char* argv[] = {"bluetoothctl", "disconnect", addr, NULL};
    (void)linux_bt_exec_capture(argv, NULL, 0u);
}

static bool linux_bt_send_file(void* ctx, const char* addr, const char* file_path) {
    if (!linux_bt_available(ctx) || !linux_bt_is_valid_mac(addr) || !file_path || !file_path[0]) {
        return false;
    }
    if (access(file_path, R_OK) != 0) return false;
    if (linux_bt_has_tool("bt-obex")) {
        const char* argv[] = {"bt-obex", "-p", addr, file_path, NULL};
        return linux_bt_exec_capture(argv, NULL, 0u) == 0;
    }
    return false;
}

/* --- 13. Wi-Fi (WLAN) & 14. Hotspot HAL (Linux sysfs + NetworkManager / wpa_cli) --- */
static bool linux_net_find_wifi_iface(char* out_iface, size_t cap) {
    if (!out_iface || cap == 0u) return false;
    out_iface[0] = '\0';
    DIR* dir = opendir("/sys/class/net");
    if (!dir) return false;
    struct dirent* ent;
    while ((ent = readdir(dir)) != NULL) {
        if (ent->d_name[0] == '.') continue;
        char wpath[320];
        int n = snprintf(wpath, sizeof(wpath), "/sys/class/net/%s/wireless", ent->d_name);
        if (n > 0 && (size_t)n < sizeof(wpath) && access(wpath, F_OK) == 0) {
            snprintf(out_iface, cap, "%s", ent->d_name);
            closedir(dir);
            return true;
        }
    }
    closedir(dir);
    return false;
}

static bool linux_wifi_sanitize_arg(const char* raw, char* out, size_t cap) {
    if (!raw || !out || cap < 2u) return false;
    size_t len = 0u;
    for (size_t i = 0; raw[i] != '\0' && len + 1u < cap; ++i) {
        unsigned char c = (unsigned char)raw[i];
        if (c < 0x20u || c == 0x7Fu) return false;
        out[len++] = (char)c;
    }
    out[len] = '\0';
    return len > 0u;
}

static bool linux_wifi_available(void* ctx) {
    (void)ctx;
    char iface[64];
    if (linux_net_find_wifi_iface(iface, sizeof(iface))) return true;
    return access("/run/dbus/system_bus_socket", F_OK) == 0 && linux_bt_has_tool("nmcli");
}

static bool linux_wifi_is_enabled(void* ctx) {
    if (!linux_wifi_available(ctx)) return false;
    if (linux_bt_has_tool("nmcli")) {
        char out[128];
        const char* argv[] = {"nmcli", "-t", "-f", "WIFI", "g", NULL};
        if (linux_bt_exec_capture(argv, out, sizeof(out)) == 0 && out[0] != '\0') {
            bool en = strncmp(out, "enabled", 7) == 0;
            pthread_mutex_lock(&g_hw_mu);
            g_hw.wifi_enabled = en;
            pthread_mutex_unlock(&g_hw_mu);
            return en;
        }
    }
    pthread_mutex_lock(&g_hw_mu);
    bool en = g_hw.wifi_enabled;
    pthread_mutex_unlock(&g_hw_mu);
    return en;
}

static bool linux_wifi_set_enabled(void* ctx, bool enabled) {
    if (!linux_wifi_available(ctx)) return false;
    if (linux_bt_has_tool("nmcli")) {
        const char* argv[] = {"nmcli", "radio", "wifi", enabled ? "on" : "off", NULL};
        if (linux_bt_exec_capture(argv, NULL, 0u) == 0) {
            pthread_mutex_lock(&g_hw_mu);
            g_hw.wifi_enabled = enabled;
            if (!enabled) {
                g_hw.wifi_scanning = false;
                g_hw.wifi_connected_ssid[0] = '\0';
            }
            pthread_mutex_unlock(&g_hw_mu);
            return true;
        }
    }
    return false;
}

static bool linux_wifi_start_scan(void* ctx) {
    if (!linux_wifi_available(ctx) || !linux_wifi_is_enabled(ctx)) return false;
    pthread_mutex_lock(&g_hw_mu);
    g_hw.wifi_scanning = true;
    pthread_mutex_unlock(&g_hw_mu);
    bool ok = false;
    if (linux_bt_has_tool("nmcli")) {
        const char* argv[] = {"nmcli", "device", "wifi", "rescan", NULL};
        ok = (linux_bt_exec_capture(argv, NULL, 0u) == 0);
    } else if (linux_bt_has_tool("wpa_cli")) {
        const char* argv[] = {"wpa_cli", "scan", NULL};
        ok = (linux_bt_exec_capture(argv, NULL, 0u) == 0);
    }
    pthread_mutex_lock(&g_hw_mu);
    g_hw.wifi_scanning = false;
    pthread_mutex_unlock(&g_hw_mu);
    return ok;
}

static bool linux_wifi_is_scanning(void* ctx) {
    (void)ctx;
    pthread_mutex_lock(&g_hw_mu);
    bool s = g_hw.wifi_scanning;
    pthread_mutex_unlock(&g_hw_mu);
    return s;
}

static NokiaWifiSecurity linux_wifi_parse_sec(const char* sec_text) {
    if (!sec_text || !sec_text[0] || strcmp(sec_text, "--") == 0) {
        return NOKIA_WIFI_SEC_OPEN;
    }
    if (strstr(sec_text, "802.1X") || strstr(sec_text, "EAP")) return NOKIA_WIFI_SEC_EAP;
    if (strstr(sec_text, "WPA3") || strstr(sec_text, "SAE")) return NOKIA_WIFI_SEC_WPA3_SAE;
    if (strstr(sec_text, "WPA2")) return NOKIA_WIFI_SEC_WPA2_PSK;
    if (strstr(sec_text, "WPA")) return NOKIA_WIFI_SEC_WPA_PSK;
    if (strstr(sec_text, "WEP")) return NOKIA_WIFI_SEC_WEP;
    return NOKIA_WIFI_SEC_OPEN;
}

static const char* linux_wifi_split_terse_field(const char* cursor, char* out, size_t cap) {
    if (!cursor || !out || cap == 0u) return NULL;
    size_t len = 0u;
    while (*cursor != '\0') {
        if (cursor[0] == '\\' && cursor[1] != '\0') {
            if (len + 1u < cap) out[len++] = cursor[1];
            cursor += 2;
            continue;
        }
        if (*cursor == ':') {
            ++cursor;
            break;
        }
        if (len + 1u < cap) out[len++] = *cursor;
        ++cursor;
    }
    out[len] = '\0';
    return cursor;
}

static int32_t linux_wifi_get_networks(void* ctx, NokiaHalWifiNetwork* out_networks, int32_t max_count) {
    if (!out_networks || max_count <= 0 || !linux_wifi_available(ctx)) return 0;
    if (!linux_bt_has_tool("nmcli")) return 0;
    char out[8192];
    const char* argv[] = {"nmcli", "-t", "-f", "ACTIVE,SSID,BSSID,SIGNAL,SECURITY", "device", "wifi", "list", NULL};
    if (linux_bt_exec_capture(argv, out, sizeof(out)) != 0 || out[0] == '\0') {
        return 0;
    }
    int32_t count = 0;
    char* saveptr = NULL;
    for (char* line = strtok_r(out, "\r\n", &saveptr);
         line != NULL && count < max_count;
         line = strtok_r(NULL, "\r\n", &saveptr)) {
        char active[8] = {0};
        char ssid[64] = {0};
        char bssid[24] = {0};
        char sig_str[16] = {0};
        char sec_str[48] = {0};
        const char* p = line;
        p = linux_wifi_split_terse_field(p, active, sizeof(active));
        p = linux_wifi_split_terse_field(p, ssid, sizeof(ssid));
        p = linux_wifi_split_terse_field(p, bssid, sizeof(bssid));
        p = linux_wifi_split_terse_field(p, sig_str, sizeof(sig_str));
        (void)linux_wifi_split_terse_field(p, sec_str, sizeof(sec_str));
        if (ssid[0] == '\0') continue;

        int sig_pct = atoi(sig_str);
        if (sig_pct < 0) sig_pct = 0;
        if (sig_pct > 100) sig_pct = 100;
        NokiaHalWifiNetwork item;
        memset(&item, 0, sizeof(item));
        snprintf(item.ssid, sizeof(item.ssid), "%s", ssid);
        snprintf(item.bssid, sizeof(item.bssid), "%s", bssid);
        item.rssi = -100 + (sig_pct / 2);
        item.freq_mhz = 2412;
        item.security = linux_wifi_parse_sec(sec_str);
        item.connected = (strcmp(active, "yes") == 0);
        item.saved = item.connected;
        if (item.connected) {
            pthread_mutex_lock(&g_hw_mu);
            snprintf(g_hw.wifi_connected_ssid, sizeof(g_hw.wifi_connected_ssid), "%s", item.ssid);
            pthread_mutex_unlock(&g_hw_mu);
        }
        out_networks[count++] = item;
    }
    return count;
}

static bool linux_wifi_get_connected_ssid(void* ctx, char* out_ssid, size_t max_len) {
    if (!out_ssid || max_len == 0u) return false;
    out_ssid[0] = '\0';
    if (!linux_wifi_available(ctx)) return false;
    if (linux_bt_has_tool("nmcli")) {
        char out[2048];
        const char* argv[] = {"nmcli", "-t", "-f", "ACTIVE,SSID", "device", "wifi", NULL};
        if (linux_bt_exec_capture(argv, out, sizeof(out)) == 0 && out[0] != '\0') {
            char* saveptr = NULL;
            for (char* line = strtok_r(out, "\r\n", &saveptr);
                 line != NULL;
                 line = strtok_r(NULL, "\r\n", &saveptr)) {
                if (strncmp(line, "yes:", 4) == 0 && line[4] != '\0') {
                    char unescaped[64] = {0};
                    (void)linux_wifi_split_terse_field(line + 4, unescaped, sizeof(unescaped));
                    if (unescaped[0] != '\0') {
                        snprintf(out_ssid, max_len, "%s", unescaped);
                        pthread_mutex_lock(&g_hw_mu);
                        snprintf(g_hw.wifi_connected_ssid, sizeof(g_hw.wifi_connected_ssid), "%s", out_ssid);
                        pthread_mutex_unlock(&g_hw_mu);
                        return true;
                    }
                }
            }
        }
    }
    pthread_mutex_lock(&g_hw_mu);
    if (g_hw.wifi_connected_ssid[0] != '\0') {
        snprintf(out_ssid, max_len, "%s", g_hw.wifi_connected_ssid);
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    pthread_mutex_unlock(&g_hw_mu);
    return false;
}

static bool linux_wifi_connect_network(void* ctx, const char* ssid, const char* password, NokiaWifiSecurity security) {
    (void)security;
    char clean_ssid[64];
    if (!linux_wifi_available(ctx) || !linux_wifi_sanitize_arg(ssid, clean_ssid, sizeof(clean_ssid))) {
        return false;
    }
    if (!linux_bt_has_tool("nmcli")) return false;
    int rc = -1;
    if (password && password[0] != '\0') {
        char clean_pw[68];
        if (!linux_wifi_sanitize_arg(password, clean_pw, sizeof(clean_pw))) return false;
        const char* argv[] = {"nmcli", "device", "wifi", "connect", clean_ssid, "password", clean_pw, NULL};
        rc = linux_bt_exec_capture(argv, NULL, 0u);
    } else {
        const char* argv[] = {"nmcli", "device", "wifi", "connect", clean_ssid, NULL};
        rc = linux_bt_exec_capture(argv, NULL, 0u);
    }
    if (rc == 0) {
        pthread_mutex_lock(&g_hw_mu);
        g_hw.wifi_enabled = true;
        snprintf(g_hw.wifi_connected_ssid, sizeof(g_hw.wifi_connected_ssid), "%s", clean_ssid);
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    return false;
}

static void linux_wifi_disconnect(void* ctx) {
    if (!linux_wifi_available(ctx)) return;
    char iface[64];
    if (linux_net_find_wifi_iface(iface, sizeof(iface)) && linux_bt_has_tool("nmcli")) {
        const char* argv[] = {"nmcli", "device", "disconnect", iface, NULL};
        (void)linux_bt_exec_capture(argv, NULL, 0u);
    }
    pthread_mutex_lock(&g_hw_mu);
    g_hw.wifi_connected_ssid[0] = '\0';
    pthread_mutex_unlock(&g_hw_mu);
}

static bool linux_wifi_forget_network(void* ctx, const char* ssid) {
    char clean_ssid[64];
    if (!linux_wifi_available(ctx) || !linux_wifi_sanitize_arg(ssid, clean_ssid, sizeof(clean_ssid))) {
        return false;
    }
    if (!linux_bt_has_tool("nmcli")) return false;
    const char* argv[] = {"nmcli", "connection", "delete", "id", clean_ssid, NULL};
    if (linux_bt_exec_capture(argv, NULL, 0u) == 0) {
        pthread_mutex_lock(&g_hw_mu);
        if (strcmp(g_hw.wifi_connected_ssid, clean_ssid) == 0) {
            g_hw.wifi_connected_ssid[0] = '\0';
        }
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    return false;
}

static bool linux_hotspot_available(void* ctx) {
    return linux_wifi_available(ctx) && linux_bt_has_tool("nmcli");
}

static bool linux_hotspot_is_active(void* ctx) {
    if (!linux_hotspot_available(ctx)) return false;
    char out[1024];
    const char* argv[] = {"nmcli", "-t", "-f", "NAME", "connection", "show", "--active", NULL};
    if (linux_bt_exec_capture(argv, out, sizeof(out)) == 0 && out[0] != '\0') {
        bool active = false;
        char* saveptr = NULL;
        for (char* line = strtok_r(out, "\r\n", &saveptr);
             line != NULL;
             line = strtok_r(NULL, "\r\n", &saveptr)) {
            if (strcmp(line, "Hotspot") == 0) {
                active = true;
                break;
            }
        }
        pthread_mutex_lock(&g_hw_mu);
        g_hw.hotspot_active = active;
        pthread_mutex_unlock(&g_hw_mu);
        return active;
    }
    pthread_mutex_lock(&g_hw_mu);
    bool active = g_hw.hotspot_active;
    pthread_mutex_unlock(&g_hw_mu);
    return active;
}

static bool linux_hotspot_set_enabled(void* ctx, bool enabled, const char* ssid, const char* password, const char* security) {
    if (!linux_hotspot_available(ctx)) return false;
    if (!enabled) {
        const char* argv[] = {"nmcli", "connection", "down", "Hotspot", NULL};
        int rc = linux_bt_exec_capture(argv, NULL, 0u);
        pthread_mutex_lock(&g_hw_mu);
        g_hw.hotspot_active = false;
        g_hw.hotspot_clients = 0;
        pthread_mutex_unlock(&g_hw_mu);
        return rc == 0;
    }
    char clean_ssid[64];
    if (!linux_wifi_sanitize_arg(ssid, clean_ssid, sizeof(clean_ssid))) return false;
    char iface[64];
    if (!linux_net_find_wifi_iface(iface, sizeof(iface))) {
        snprintf(iface, sizeof(iface), "wlan0");
    }
    const bool is_open = (security && (strcmp(security, "Open") == 0 || strcmp(security, "open") == 0));
    int rc = -1;
    if (is_open) {
        const char* argv[] = {"nmcli", "device", "wifi", "hotspot", "ifname", iface, "ssid", clean_ssid, NULL};
        rc = linux_bt_exec_capture(argv, NULL, 0u);
    } else {
        char clean_pw[68];
        if (!linux_wifi_sanitize_arg(password, clean_pw, sizeof(clean_pw)) || strlen(clean_pw) < 8u) {
            return false;
        }
        const char* argv[] = {"nmcli", "device", "wifi", "hotspot", "ifname", iface, "ssid", clean_ssid, "password", clean_pw, NULL};
        rc = linux_bt_exec_capture(argv, NULL, 0u);
    }
    if (rc == 0) {
        pthread_mutex_lock(&g_hw_mu);
        g_hw.hotspot_active = true;
        snprintf(g_hw.hotspot_ssid, sizeof(g_hw.hotspot_ssid), "%s", clean_ssid);
        snprintf(g_hw.hotspot_ip, sizeof(g_hw.hotspot_ip), "10.42.0.1");
        pthread_mutex_unlock(&g_hw_mu);
        return true;
    }
    return false;
}

static int32_t linux_hotspot_get_client_count(void* ctx) {
    if (!linux_hotspot_is_active(ctx)) return 0;
    char iface[64];
    if (!linux_net_find_wifi_iface(iface, sizeof(iface))) return 0;
    FILE* fp = fopen("/proc/net/arp", "r");
    if (!fp) return 0;
    char line[256];
    int32_t clients = 0;
    bool first = true;
    while (fgets(line, sizeof(line), fp) != NULL) {
        if (first) {
            first = false;
            continue;
        }
        char ip[64] = {0};
        char hw[16] = {0};
        char flags[16] = {0};
        char mac[32] = {0};
        char mask[32] = {0};
        char dev[64] = {0};
        if (sscanf(line, "%63s %15s %15s %31s %31s %63s", ip, hw, flags, mac, mask, dev) == 6) {
            if (strcmp(dev, iface) == 0 && strcmp(flags, "0x0") != 0) {
                ++clients;
            }
        }
    }
    fclose(fp);
    pthread_mutex_lock(&g_hw_mu);
    g_hw.hotspot_clients = clients;
    pthread_mutex_unlock(&g_hw_mu);
    return clients;
}

static bool linux_hotspot_get_ip_address(void* ctx, char* out_ip, size_t max_len) {
    if (!out_ip || max_len == 0u) return false;
    out_ip[0] = '\0';
    if (!linux_hotspot_is_active(ctx)) return false;
    pthread_mutex_lock(&g_hw_mu);
    snprintf(out_ip, max_len, "%s", g_hw.hotspot_ip[0] ? g_hw.hotspot_ip : "10.42.0.1");
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

/* --- 15. SIM / Telephony Modem HAL (ModemManager mmcli on Linux) --- */
static bool linux_tel_parse_kv(const char* src, const char* key, char* out, size_t cap) {
    if (!src || !key || !out || cap == 0u) return false;
    out[0] = '\0';
    const char* p = strstr(src, key);
    if (!p) return false;
    const char* line_end = strpbrk(p, "\r\n");
    const char* colon = strchr(p, ':');
    if (!colon || (line_end && colon > line_end)) return false;
    ++colon;
    while (*colon == ' ' || *colon == '\t') ++colon;
    size_t n = 0u;
    while (colon[n] != '\0' && colon[n] != '\r' && colon[n] != '\n' && n + 1u < cap) {
        out[n] = colon[n];
        ++n;
    }
    while (n > 0u && (out[n - 1u] == ' ' || out[n - 1u] == '\t')) --n;
    out[n] = '\0';
    return n > 0u && strcmp(out, "--") != 0;
}

static bool linux_tel_is_safe_number(const char* num) {
    if (!num || !num[0]) return false;
    for (size_t i = 0u; num[i] != '\0'; ++i) {
        char c = num[i];
        if (!((c >= '0' && c <= '9') || c == '+' || c == '*' || c == '#' || c == 'p' || c == 'w')) {
            return false;
        }
    }
    return true;
}

static int32_t linux_tel_get_sim_count(void* ctx) {
    (void)ctx;
    if (!linux_bt_has_tool("mmcli")) return 0;
    char out[2048];
    const char* argv[] = {"mmcli", "-L", NULL};
    if (linux_bt_exec_capture(argv, out, sizeof(out)) != 0 || out[0] == '\0') {
        return 0;
    }
    int32_t count = 0;
    const char* p = out;
    while ((p = strstr(p, "/org/freedesktop/ModemManager1/Modem/")) != NULL) {
        ++count;
        p += 37;
    }
    return count > 2 ? 2 : count;
}

static NokiaHalSimInfo linux_tel_get_sim_info(void* ctx, int32_t slot) {
    (void)ctx;
    NokiaHalSimInfo info;
    memset(&info, 0, sizeof(info));
    info.slot = slot;
    info.status = NOKIA_HAL_SIM_ABSENT;
    snprintf(info.carrier, sizeof(info.carrier), "%s", "Unavailable");
    info.signal_bars = 0;
    if (slot < 0 || slot > 1 || !linux_bt_has_tool("mmcli")) return info;

    char idx_str[8];
    snprintf(idx_str, sizeof(idx_str), "%d", (int)slot);
    char out[4096];
    const char* argv[] = {"mmcli", "-m", idx_str, "-K", NULL};
    if (linux_bt_exec_capture(argv, out, sizeof(out)) != 0 || out[0] == '\0') {
        return info;
    }
    char val[128];
    if (linux_tel_parse_kv(out, "modem.generic.state", val, sizeof(val))) {
        if (strcmp(val, "locked") == 0) info.status = NOKIA_HAL_SIM_PIN_LOCKED;
        else if (strcmp(val, "registered") == 0 || strcmp(val, "connected") == 0 || strcmp(val, "enabled") == 0) {
            info.status = NOKIA_HAL_SIM_READY;
        }
    }
    if (linux_tel_parse_kv(out, "modem.3gpp.operator-name", val, sizeof(val))) {
        snprintf(info.carrier, sizeof(info.carrier), "%s", val);
    }
    if (linux_tel_parse_kv(out, "modem.generic.signal-quality.value", val, sizeof(val))) {
        int pct = atoi(val);
        if (pct < 0) pct = 0;
        if (pct > 100) pct = 100;
        info.signal_bars = (pct + 19) / 20;
        if (info.signal_bars > 5) info.signal_bars = 5;
    }
    return info;
}

static bool linux_tel_is_valid_imei(const char* s) {
    if (!s) return false;
    size_t len = strlen(s);
    if (len < 14u || len > 17u) return false;
    for (size_t i = 0u; i < len; ++i) {
        if (s[i] < '0' || s[i] > '9') return false;
    }
    return true;
}

static bool linux_tel_get_imei(void* ctx, char* out_imei, size_t max_len) {
    (void)ctx;
    if (!out_imei || max_len == 0u) return false;
    out_imei[0] = '\0';
    if (!linux_bt_has_tool("mmcli")) return false;
    char mm_out[4096];
    const char* argv[] = {"mmcli", "-m", "0", "-K", NULL};
    if (linux_bt_exec_capture(argv, mm_out, sizeof(mm_out)) != 0 || mm_out[0] == '\0') {
        return false;
    }
    const char* keys[2] = {
        "modem.3gpp.imei",
        "modem.generic.equipment-identifier"
    };
    for (size_t k = 0u; k < 2u; ++k) {
        char candidate[32];
        if (linux_tel_parse_kv(mm_out, keys[k], candidate, sizeof(candidate)) &&
            linux_tel_is_valid_imei(candidate) && strlen(candidate) < max_len) {
            snprintf(out_imei, max_len, "%s", candidate);
            return true;
        }
    }
    return false;
}

static bool linux_tel_place_call(void* ctx, int32_t sim_slot, const char* number) {
    (void)ctx;
    if (!linux_bt_has_tool("mmcli") || !linux_tel_is_safe_number(number)) return false;
    char idx_str[8];
    char num_arg[96];
    snprintf(idx_str, sizeof(idx_str), "%d", sim_slot == 1 ? 1 : 0);
    snprintf(num_arg, sizeof(num_arg), "number=%s", number);
    char out[1024];
    const char* create_argv[] = {"mmcli", "-m", idx_str, "--voice-create-call", num_arg, NULL};
    if (linux_bt_exec_capture(create_argv, out, sizeof(out)) != 0 || out[0] == '\0') return false;
    const char* p = strstr(out, "/org/freedesktop/ModemManager1/Call/");
    if (!p) return false;
    char call_path[128] = {0};
    size_t n = 0u;
    while (p[n] != '\0' && p[n] != ' ' && p[n] != '\r' && p[n] != '\n' && n + 1u < sizeof(call_path)) {
        call_path[n] = p[n];
        ++n;
    }
    call_path[n] = '\0';
    const char* start_argv[] = {"mmcli", "-o", call_path, "--start", NULL};
    if (linux_bt_exec_capture(start_argv, NULL, 0u) != 0) {
        return false;
    }
    pthread_mutex_lock(&g_hw_mu);
    snprintf(g_hw.active_call_path, sizeof(g_hw.active_call_path), "%s", call_path);
    g_hw.active_call_sim_slot = (sim_slot == 1) ? 1 : 0;
    pthread_mutex_unlock(&g_hw_mu);
    return true;
}

static void linux_tel_end_call(void* ctx) {
    (void)ctx;
    if (!linux_bt_has_tool("mmcli")) return;
    char call_path[128] = {0};
    int32_t sim_slot = 0;
    pthread_mutex_lock(&g_hw_mu);
    snprintf(call_path, sizeof(call_path), "%s", g_hw.active_call_path);
    sim_slot = g_hw.active_call_sim_slot;
    g_hw.active_call_path[0] = '\0';
    pthread_mutex_unlock(&g_hw_mu);
    if (call_path[0] != '\0') {
        const char* argv[] = {"mmcli", "-o", call_path, "--hangup", NULL};
        (void)linux_bt_exec_capture(argv, NULL, 0u);
    } else {
        char idx_str[8];
        snprintf(idx_str, sizeof(idx_str), "%d", sim_slot == 1 ? 1 : 0);
        const char* argv[] = {"mmcli", "-m", idx_str, "--voice-hangup-all", NULL};
        (void)linux_bt_exec_capture(argv, NULL, 0u);
    }
}

static bool linux_tel_send_dtmf(void* ctx, char digit) {
    (void)ctx;
    if (!linux_bt_has_tool("mmcli")) return false;
    if (!((digit >= '0' && digit <= '9') || digit == '*' || digit == '#')) return false;
    char call_path[128] = {0};
    pthread_mutex_lock(&g_hw_mu);
    snprintf(call_path, sizeof(call_path), "%s", g_hw.active_call_path);
    pthread_mutex_unlock(&g_hw_mu);
    if (call_path[0] == '\0') return false;
    char d[2] = {digit, '\0'};
    const char* argv[] = {"mmcli", "-o", call_path, "--send-dtmf", d, NULL};
    return linux_bt_exec_capture(argv, NULL, 0u) == 0;
}

static bool linux_tel_send_sms(void* ctx, int32_t sim_slot, const char* number, const char* text) {
    (void)ctx;
    if (!linux_bt_has_tool("mmcli") || !linux_tel_is_safe_number(number) || !text || !text[0]) return false;
    for (const char* p = text; *p; ++p) {
        if (*p == '\'' || *p == '\r' || *p == '\n') return false;
    }
    char idx_str[8];
    char spec[512];
    snprintf(idx_str, sizeof(idx_str), "%d", sim_slot == 1 ? 1 : 0);
    int n = snprintf(spec, sizeof(spec), "number='%s',text='%s'", number, text);
    if (n <= 0 || (size_t)n >= sizeof(spec)) return false;
    char out[1024];
    const char* create_argv[] = {"mmcli", "-m", idx_str, "--messaging-create-sms", spec, NULL};
    if (linux_bt_exec_capture(create_argv, out, sizeof(out)) != 0 || out[0] == '\0') return false;
    const char* p = strstr(out, "/org/freedesktop/ModemManager1/SMS/");
    if (!p) return false;
    char sms_path[128] = {0};
    size_t len = 0u;
    while (p[len] != '\0' && p[len] != ' ' && p[len] != '\r' && p[len] != '\n' && len + 1u < sizeof(sms_path)) {
        sms_path[len] = p[len];
        ++len;
    }
    sms_path[len] = '\0';
    const char* send_argv[] = {"mmcli", "-s", sms_path, "--send", NULL};
    return linux_bt_exec_capture(send_argv, NULL, 0u) == 0;
}

static bool linux_tel_send_ussd(void* ctx, int32_t sim_slot, const char* code, char* out_response, size_t max_len) {
    (void)ctx;
    if (out_response && max_len > 0u) out_response[0] = '\0';
    if (!linux_bt_has_tool("mmcli") || !linux_tel_is_safe_number(code) || !out_response || max_len < 2u) {
        return false;
    }
    char idx_str[8];
    snprintf(idx_str, sizeof(idx_str), "%d", sim_slot == 1 ? 1 : 0);
    const char* argv[] = {"mmcli", "-m", idx_str, "--3gpp-ussd-initiate", code, NULL};
    return linux_bt_exec_capture(argv, out_response, max_len) == 0 && out_response[0] != '\0';
}

static bool linux_tel_send_mms(void* ctx, int32_t sim_slot, const char* number, const char* subject, const char* body, const char* attachment_path) {
    (void)ctx; (void)sim_slot; (void)number; (void)subject; (void)body; (void)attachment_path;
    return false;
}

static bool linux_tel_is_digits_only(const char* s, size_t exact_len) {
    if (!s) return false;
    size_t len = strlen(s);
    if (len != exact_len) return false;
    for (size_t i = 0u; i < len; ++i) {
        if (s[i] < '0' || s[i] > '9') return false;
    }
    return true;
}

/* Reason codes (aligned with 3GPP TS 22.030):
 * 0 = Unconditional / All voice calls (21)
 * 1 = Busy (67)
 * 2 = No reply / Not answered (61)
 * 3 = Not reachable (62)
 * 4 = Cancel all diverts (##002#)
 */
static bool linux_tel_set_call_divert(void* ctx, int32_t sim_slot, int32_t reason, bool enable, const char* target_number) {
    char code[96];
    if (reason == 4) {
        snprintf(code, sizeof(code), "##002#");
    } else {
        const char* fac = NULL;
        switch (reason) {
            case 0: fac = "21"; break;
            case 1: fac = "67"; break;
            case 2: fac = "61"; break;
            case 3: fac = "62"; break;
            default: return false;
        }
        if (enable) {
            if (!target_number || !target_number[0] || !linux_tel_is_safe_number(target_number)) {
                return false;
            }
            snprintf(code, sizeof(code), "**%s*%s#", fac, target_number);
        } else {
            snprintf(code, sizeof(code), "##%s#", fac);
        }
    }
    char resp[512];
    return linux_tel_send_ussd(ctx, sim_slot, code, resp, sizeof(resp));
}

/* Facility codes (aligned with 3GPP TS 22.030):
 * 0 = All outgoing calls (33)
 * 1 = All incoming calls (35)
 * 2 = Outgoing international (331)
 * 3 = Incoming when roaming (351)
 */
static bool linux_tel_set_call_barring(void* ctx, int32_t sim_slot, int32_t facility, bool enable, const char* pin) {
    if (!linux_tel_is_digits_only(pin, 4u)) return false;
    const char* fac = (facility == 0) ? "33" : (facility == 1 ? "35" : (facility == 2 ? "331" : (facility == 3 ? "351" : NULL)));
    if (!fac) return false;
    char code[64];
    snprintf(code, sizeof(code), "%s%s*%s#", enable ? "*" : "#", fac, pin);
    char resp[512];
    return linux_tel_send_ussd(ctx, sim_slot, code, resp, sizeof(resp));
}

/* --- 15b. Location / GPS HAL (gpsd TCP client on 127.0.0.1:2947) --- */
static bool linux_loc_get_fix(void* ctx, double* out_lat, double* out_lon, float* out_acc_m, char* out_status, size_t status_cap) {
    (void)ctx;
    if (out_status && status_cap > 0u) snprintf(out_status, status_cap, "%s", "gpsd unavailable");
    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return false;
    struct timeval tv;
    tv.tv_sec = 1;
    tv.tv_usec = 0;
    setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof(tv));
    setsockopt(fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));

    struct sockaddr_in addr;
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(2947);
    addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    if (connect(fd, (struct sockaddr*)&addr, sizeof(addr)) != 0) {
        close(fd);
        return false;
    }
    const char* watch = "?WATCH={\"enable\":true,\"json\":true};\n";
    (void)send(fd, watch, strlen(watch), 0);
    char buf[2048];
    bool ok = false;
    for (int i = 0; i < 4; ++i) {
        ssize_t n = recv(fd, buf, sizeof(buf) - 1u, 0);
        if (n <= 0) break;
        buf[n] = '\0';
        const char* tpv = strstr(buf, "\"class\":\"TPV\"");
        if (tpv) {
            const char* plat = strstr(tpv, "\"lat\":");
            const char* plon = strstr(tpv, "\"lon\":");
            if (plat && plon) {
                if (out_lat) *out_lat = strtod(plat + 6, NULL);
                if (out_lon) *out_lon = strtod(plon + 6, NULL);
                const char* pepx = strstr(tpv, "\"epx\":");
                if (out_acc_m) *out_acc_m = pepx ? (float)strtod(pepx + 6, NULL) : 10.0f;
                if (out_status && status_cap > 0u) snprintf(out_status, status_cap, "%s", "GPS Fix (gpsd)");
                ok = true;
                break;
            }
        }
    }
    close(fd);
    if (!ok && out_status && status_cap > 0u) {
        snprintf(out_status, status_cap, "%s", "Searching GPS satellites");
    }
    return ok;
}

static bool linux_loc_is_available(void* ctx) {
    (void)ctx;
    int fd = socket(AF_INET, SOCK_STREAM, 0);
    if (fd < 0) return false;
    struct sockaddr_in addr;
    memset(&addr, 0, sizeof(addr));
    addr.sin_family = AF_INET;
    addr.sin_port = htons(2947);
    addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    bool ok = (connect(fd, (struct sockaddr*)&addr, sizeof(addr)) == 0);
    close(fd);
    return ok;
}

/* --- 16. Thin Host Surface & Action Dispatch HAL --- */
static void linux_host_set_surface_mode(void* ctx, NokiaHostSurfaceMode mode, const char* arg, bool front_lens, bool landscape) {
    (void)ctx; (void)mode; (void)arg; (void)front_lens; (void)landscape;
}

static bool linux_host_request_action(void* ctx, NokiaHostAction action, const char* arg1, const char* arg2) {
    switch (action) {
        case NOKIA_HOST_ACT_SEND_SMTP_MAIL: {
            const char* host = getenv("NOKIA_SMTP_HOST");
            const char* port_s = getenv("NOKIA_SMTP_PORT");
            const char* sec_s = getenv("NOKIA_SMTP_SEC");
            const char* user = getenv("NOKIA_SMTP_USER");
            const char* pass = getenv("NOKIA_SMTP_PASS");
            const char* from = getenv("NOKIA_SMTP_EMAIL");
            int32_t port = (port_s && port_s[0]) ? atoi(port_s) : 587;
            int32_t sec = (sec_s && sec_s[0]) ? atoi(sec_s) : 0;
            return linux_mail_send_smtp(ctx, host, port, sec, user, pass, from, arg1, arg2);
        }
        case NOKIA_HOST_ACT_SEND_USSD: {
            char resp[512];
            return linux_tel_send_ussd(ctx, 0, arg1, resp, sizeof(resp));
        }
        case NOKIA_HOST_ACT_PLAY_RINGTONE: {
            const char* raw_tone = (arg1 && arg1[0]) ? arg1 : "";
            if (strcasecmp(raw_tone, "Off") == 0 || strcasecmp(raw_tone, "Silent") == 0) {
                linux_audio_stop(ctx);
                return true;
            }
            if (!linux_bt_has_tool("ffplay")) return false;
            pthread_mutex_lock(&g_hw_mu);
            linux_kill_pid(&g_hw.audio_beep_pid);
            const char* tone = raw_tone[0] ? raw_tone : "nokia_tune";
            if (strchr(tone, '/') != NULL || strchr(tone, '\\') != NULL || strstr(tone, "..") != NULL) {
                tone = "nokia_tune";
            }
            char path[256];
            snprintf(path, sizeof(path), "/usr/share/sounds/nokia/%s.wav", tone);
            if (access(path, R_OK) == 0) {
                const char* argv[] = {"ffplay", "-nodisp", "-autoexit", "-loglevel", "quiet", path, NULL};
                g_hw.audio_beep_pid = linux_spawn_bg(argv);
                pthread_mutex_unlock(&g_hw_mu);
                return g_hw.audio_beep_pid > 0;
            }
            pthread_mutex_unlock(&g_hw_mu);
            linux_audio_beep(ctx, 880u, 220u);
            return true;
        }
        case NOKIA_HOST_ACT_STOP_RINGTONE:
            linux_audio_stop(ctx);
            return true;
        case NOKIA_HOST_ACT_CHECK_UPDATE: {
            const char* url = (arg1 && arg1[0]) ? arg1 : getenv("NOKIA_UPDATE_URL");
            if (!url || strncmp(url, "https://", 8) != 0 || !linux_bt_has_tool("curl")) return false;
            char body[1024];
            const char* argv[] = {"curl", "-fsSL", "--max-time", "6", url, NULL};
            return linux_bt_exec_capture(argv, body, sizeof(body)) == 0 && body[0] != '\0';
        }
        default:
            return false;
    }
}

NokiaHalDevice nokia_hal_create_platform_device(void) {
    NokiaHalDevice dev;
    memset(&dev, 0, sizeof(dev));
    dev.backend_name = "Linux-C-HAL (/dev/fb0 + evdev + sysfs + v4l2 + BlueZ + WLAN + POSIX)";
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
    dev.audio.rec_start = linux_audio_rec_start;
    dev.audio.rec_pause = linux_audio_rec_pause;
    dev.audio.rec_stop = linux_audio_rec_stop;
    dev.audio.rec_get_amplitude = linux_audio_rec_amp;
    dev.audio.rec_is_recording = linux_audio_rec_is_recording;
    dev.audio.set_eq_preset = linux_audio_set_eq_preset;

    dev.storage.exists = linux_storage_exists;
    dev.storage.read_bytes = linux_storage_read;
    dev.storage.write_bytes = linux_storage_write;
    dev.storage.remove_file = linux_storage_remove;
    dev.storage.available_bytes = linux_storage_avail;
    dev.storage.get_data_dir = linux_storage_get_data_dir;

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
    dev.camera.pause_recording = linux_cam_pause_rec;
    dev.camera.set_zoom = linux_cam_zoom;
    dev.camera.switch_lens = linux_cam_switch;
    dev.camera.set_filter = linux_cam_filter;
    dev.camera.set_white_balance = linux_cam_wb;
    dev.camera.set_night_mode = linux_cam_night;
    dev.camera.set_flash = linux_cam_flash;

    dev.mail.get_mode = linux_mail_get_mode;
    dev.mail.set_mode = linux_mail_set_mode;
    dev.mail.is_smtp_configured = linux_mail_is_smtp_configured;
    dev.mail.send_smtp = linux_mail_send_smtp;
    dev.mail.sync_imap = linux_mail_sync_imap;

    dev.radio.is_available = linux_radio_available;
    dev.radio.open = linux_radio_open;
    dev.radio.close = linux_radio_close;
    dev.radio.set_frequency_khz = linux_radio_set_freq;
    dev.radio.get_frequency_khz = linux_radio_get_freq;
    dev.radio.seek = linux_radio_seek;
    dev.radio.get_signal_rssi = linux_radio_signal;
    dev.radio.set_muted = linux_radio_set_muted;
    dev.radio.is_headset_plugged = linux_radio_is_headset_plugged;
    dev.radio.play_stream = linux_radio_play_stream;
    dev.radio.stop_stream = linux_radio_stop_stream;
    dev.radio.fetch_directory = linux_radio_fetch_directory;

    dev.bluetooth.is_available = linux_bt_available;
    dev.bluetooth.is_enabled = linux_bt_is_enabled;
    dev.bluetooth.set_enabled = linux_bt_set_enabled;
    dev.bluetooth.set_discoverable = linux_bt_set_discoverable;
    dev.bluetooth.set_name = linux_bt_set_name;
    dev.bluetooth.start_scan = linux_bt_start_scan;
    dev.bluetooth.stop_scan = linux_bt_stop_scan;
    dev.bluetooth.is_scanning = linux_bt_is_scanning;
    dev.bluetooth.get_devices = linux_bt_get_devices;
    dev.bluetooth.pair_device = linux_bt_pair;
    dev.bluetooth.unpair_device = linux_bt_unpair;
    dev.bluetooth.connect_device = linux_bt_connect;
    dev.bluetooth.disconnect_device = linux_bt_disconnect;
    dev.bluetooth.send_file = linux_bt_send_file;

    dev.wifi.is_available = linux_wifi_available;
    dev.wifi.is_enabled = linux_wifi_is_enabled;
    dev.wifi.set_enabled = linux_wifi_set_enabled;
    dev.wifi.start_scan = linux_wifi_start_scan;
    dev.wifi.is_scanning = linux_wifi_is_scanning;
    dev.wifi.get_networks = linux_wifi_get_networks;
    dev.wifi.get_connected_ssid = linux_wifi_get_connected_ssid;
    dev.wifi.connect_network = linux_wifi_connect_network;
    dev.wifi.disconnect = linux_wifi_disconnect;
    dev.wifi.forget_network = linux_wifi_forget_network;

    dev.hotspot.is_available = linux_hotspot_available;
    dev.hotspot.is_active = linux_hotspot_is_active;
    dev.hotspot.set_enabled = linux_hotspot_set_enabled;
    dev.hotspot.get_client_count = linux_hotspot_get_client_count;
    dev.hotspot.get_ip_address = linux_hotspot_get_ip_address;

    dev.telephony.get_sim_count = linux_tel_get_sim_count;
    dev.telephony.get_sim_info = linux_tel_get_sim_info;
    dev.telephony.get_imei = linux_tel_get_imei;
    dev.telephony.place_call = linux_tel_place_call;
    dev.telephony.end_call = linux_tel_end_call;
    dev.telephony.send_dtmf = linux_tel_send_dtmf;
    dev.telephony.send_sms = linux_tel_send_sms;
    dev.telephony.send_ussd = linux_tel_send_ussd;
    dev.telephony.send_mms = linux_tel_send_mms;
    dev.telephony.set_call_divert = linux_tel_set_call_divert;
    dev.telephony.set_call_barring = linux_tel_set_call_barring;

    dev.location.is_available = linux_loc_is_available;
    dev.location.get_fix = linux_loc_get_fix;

    dev.host.set_surface_mode = linux_host_set_surface_mode;
    dev.host.request_action = linux_host_request_action;
    return dev;
}
