#include "../nokia_platform_services.h"

#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

typedef struct LinuxClipboardMemState {
    char* data;
    size_t len;
    bool sensitive;
} LinuxClipboardMemState;

static pthread_mutex_t g_svc_mu = PTHREAD_MUTEX_INITIALIZER;

static LinuxClipboardMemState g_mem_clip = {NULL, 0u, false};
static bool g_has_custom_clip = false;
static NokiaClipboardOps g_custom_clip = {NULL, NULL, NULL, NULL, NULL};

static bool g_has_custom_share = false;
static NokiaShareOps g_custom_share = {NULL, NULL, NULL, NULL};

static bool g_has_custom_a11y = false;
static NokiaAccessibilityOps g_custom_a11y = {NULL, NULL, NULL, NULL, NULL, NULL};
#define MAX_PENDING_TTS_PIDS 16
static pid_t g_tts_pid = (pid_t)-1;
static pid_t g_pending_tts_pids[MAX_PENDING_TTS_PIDS] = {0};

static bool linux_svc_has_tool(const char* name) {
    static const char* const kDirs[4] = {"/usr/bin", "/bin", "/usr/local/bin", "/usr/sbin"};
    char path[128];
    for (size_t i = 0u; i < 4u; ++i) {
        size_t dl = strlen(kDirs[i]);
        size_t nl = strlen(name);
        if (dl + 1u + nl + 1u > sizeof(path)) continue;
        memcpy(path, kDirs[i], dl);
        path[dl] = '/';
        memcpy(path + dl + 1u, name, nl + 1u);
        if (access(path, X_OK) == 0) return true;
    }
    return false;
}

static void linux_svc_exec_child(const char* const argv[]) {
    int devnull = open("/dev/null", O_RDWR);
    if (devnull >= 0) {
        dup2(devnull, STDIN_FILENO);
        dup2(devnull, STDOUT_FILENO);
        dup2(devnull, STDERR_FILENO);
        if (devnull > 2) close(devnull);
    }
    char* exec_argv[8];
    size_t i = 0u;
    while (i < 7u && argv[i] != NULL) {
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

static bool linux_svc_spawn_detached(const char* const argv[]) {
    pid_t mid = fork();
    if (mid < 0) return false;
    if (mid == 0) {
        pid_t gc = fork();
        if (gc < 0) _exit(127);
        if (gc == 0) {
            linux_svc_exec_child(argv);
        }
        _exit(0);
    }
    int st = 0;
    while (waitpid(mid, &st, 0) < 0 && errno == EINTR) {}
    return true;
}

static pid_t linux_svc_spawn_tracked(const char* const argv[]) {
    pid_t pid = fork();
    if (pid < 0) return (pid_t)-1;
    if (pid == 0) {
        linux_svc_exec_child(argv);
    }
    return pid;
}

static void linux_svc_reap_pending_tts_locked(void) {
    int st = 0;
    for (size_t i = 0u; i < MAX_PENDING_TTS_PIDS; ++i) {
        if (g_pending_tts_pids[i] > 0) {
            pid_t r = waitpid(g_pending_tts_pids[i], &st, WNOHANG);
            if (r == g_pending_tts_pids[i] || (r < 0 && errno == ECHILD)) {
                g_pending_tts_pids[i] = (pid_t)0;
            }
        }
    }
}

static void linux_svc_track_pending_tts_locked(pid_t pid) {
    if (pid <= 0) return;
    int st = 0;
    pid_t r = waitpid(pid, &st, WNOHANG);
    if (r == pid || (r < 0 && errno == ECHILD)) {
        return;
    }
    for (size_t i = 0u; i < MAX_PENDING_TTS_PIDS; ++i) {
        if (g_pending_tts_pids[i] <= 0) {
            g_pending_tts_pids[i] = pid;
            return;
        }
    }
    // Pool full: wait briefly for oldest terminated child so no zombie leaks
    kill(g_pending_tts_pids[0], SIGKILL);
    while (waitpid(g_pending_tts_pids[0], &st, 0) < 0 && errno == EINTR) {}
    g_pending_tts_pids[0] = pid;
}

static bool linux_svc_write_all(int fd, const char* data, size_t len) {
    size_t written = 0u;
    while (written < len) {
        ssize_t w = write(fd, data + written, len - written);
        if (w < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (w == 0) return false;
        written += (size_t)w;
    }
    return true;
}

static NokiaServiceStatus mem_clip_write(void* user_data,
                                         const char* utf8_text,
                                         size_t byte_len,
                                         bool is_sensitive) {
    (void)user_data;
    if (utf8_text == NULL) return NOKIA_SVC_INVALID_ARG;
    if (byte_len == 0u) return NOKIA_SVC_EMPTY;
    if (byte_len > NOKIA_CLIPBOARD_MAX_BYTES) return NOKIA_SVC_TOO_LARGE;

    char* next = (char*)malloc(byte_len + 1u);
    if (next == NULL) return NOKIA_SVC_ERROR;
    memcpy(next, utf8_text, byte_len);
    next[byte_len] = '\0';

    pthread_mutex_lock(&g_svc_mu);
    if (g_mem_clip.data != NULL) {
        if (g_mem_clip.sensitive) {
            memset(g_mem_clip.data, 0, g_mem_clip.len);
        }
        free(g_mem_clip.data);
    }
    g_mem_clip.data = next;
    g_mem_clip.len = byte_len;
    g_mem_clip.sensitive = is_sensitive;
    pthread_mutex_unlock(&g_svc_mu);
    return NOKIA_SVC_OK;
}

static NokiaServiceStatus mem_clip_read(void* user_data,
                                        char* out_buf,
                                        size_t buf_cap,
                                        size_t* out_byte_len,
                                        bool* out_is_sensitive) {
    (void)user_data;
    if (out_byte_len == NULL) return NOKIA_SVC_INVALID_ARG;
    pthread_mutex_lock(&g_svc_mu);
    if (g_mem_clip.data == NULL || g_mem_clip.len == 0u) {
        *out_byte_len = 0u;
        if (out_is_sensitive != NULL) *out_is_sensitive = false;
        pthread_mutex_unlock(&g_svc_mu);
        return NOKIA_SVC_EMPTY;
    }
    *out_byte_len = g_mem_clip.len;
    if (out_is_sensitive != NULL) *out_is_sensitive = g_mem_clip.sensitive;
    if (out_buf == NULL || buf_cap < g_mem_clip.len) {
        pthread_mutex_unlock(&g_svc_mu);
        return NOKIA_SVC_TOO_LARGE;
    }
    memcpy(out_buf, g_mem_clip.data, g_mem_clip.len);
    if (buf_cap > g_mem_clip.len) {
        out_buf[g_mem_clip.len] = '\0';
    }
    pthread_mutex_unlock(&g_svc_mu);
    return NOKIA_SVC_OK;
}

static bool mem_clip_has_text(void* user_data) {
    (void)user_data;
    pthread_mutex_lock(&g_svc_mu);
    bool has = g_mem_clip.data != NULL && g_mem_clip.len > 0u;
    pthread_mutex_unlock(&g_svc_mu);
    return has;
}

static NokiaServiceStatus mem_clip_clear(void* user_data) {
    (void)user_data;
    pthread_mutex_lock(&g_svc_mu);
    if (g_mem_clip.data != NULL) {
        if (g_mem_clip.sensitive) {
            memset(g_mem_clip.data, 0, g_mem_clip.len);
        }
        free(g_mem_clip.data);
        g_mem_clip.data = NULL;
    }
    g_mem_clip.len = 0u;
    g_mem_clip.sensitive = false;
    pthread_mutex_unlock(&g_svc_mu);
    return NOKIA_SVC_OK;
}

static const NokiaClipboardOps g_default_mem_clip_ops = {
    NULL,
    mem_clip_write,
    mem_clip_read,
    mem_clip_has_text,
    mem_clip_clear
};

static bool default_share_supported(void* user_data) {
    (void)user_data;
    return linux_svc_has_tool("xdg-open");
}

static NokiaServiceStatus default_share_text(void* user_data,
                                             const char* title_utf8,
                                             const char* text_utf8) {
    (void)user_data;
    (void)title_utf8;
    if (text_utf8 == NULL || text_utf8[0] == '\0') return NOKIA_SVC_INVALID_ARG;
    if (!linux_svc_has_tool("xdg-open")) return NOKIA_SVC_UNSUPPORTED;
    char tmpl[] = "/tmp/nokia_share_XXXXXX";
    int fd = mkstemp(tmpl);
    if (fd < 0) return NOKIA_SVC_ERROR;
    size_t len = strlen(text_utf8);
    bool wrote_ok = linux_svc_write_all(fd, text_utf8, len);
    if (close(fd) != 0) wrote_ok = false;
    if (!wrote_ok) {
        unlink(tmpl);
        return NOKIA_SVC_ERROR;
    }
    const char* argv[] = {
        "/bin/sh",
        "-c",
        "xdg-open \"$1\" >/dev/null 2>&1; sleep 60; rm -f -- \"$1\"",
        "_",
        tmpl,
        NULL
    };
    if (!linux_svc_spawn_detached(argv)) {
        unlink(tmpl);
        return NOKIA_SVC_ERROR;
    }
    return NOKIA_SVC_OK;
}

static NokiaServiceStatus default_share_url(void* user_data,
                                            const char* title_utf8,
                                            const char* url_utf8) {
    (void)user_data;
    (void)title_utf8;
    if (url_utf8 == NULL || url_utf8[0] == '\0') return NOKIA_SVC_INVALID_ARG;
    if (strncmp(url_utf8, "https://", 8) != 0 && strncmp(url_utf8, "http://", 7) != 0) {
        return NOKIA_SVC_INVALID_ARG;
    }
    if (!linux_svc_has_tool("xdg-open")) return NOKIA_SVC_UNSUPPORTED;
    const char* argv[] = {"xdg-open", url_utf8, NULL};
    if (!linux_svc_spawn_detached(argv)) return NOKIA_SVC_ERROR;
    return NOKIA_SVC_OK;
}

static const NokiaShareOps g_default_share_ops = {
    NULL,
    default_share_supported,
    default_share_text,
    default_share_url
};

static bool default_a11y_active(void* user_data) {
    (void)user_data;
    return linux_svc_has_tool("espeak-ng") || linux_svc_has_tool("espeak");
}

static void default_a11y_stop_locked(void) {
    linux_svc_reap_pending_tts_locked();
    if (g_tts_pid > 0) {
        kill(g_tts_pid, SIGTERM);
        linux_svc_track_pending_tts_locked(g_tts_pid);
        g_tts_pid = (pid_t)-1;
    }
}

static NokiaServiceStatus default_a11y_speak(void* user_data,
                                             const char* text_utf8,
                                             bool interrupt_previous) {
    (void)user_data;
    if (text_utf8 == NULL || text_utf8[0] == '\0') return NOKIA_SVC_INVALID_ARG;
    const char* tool = linux_svc_has_tool("espeak-ng") ? "espeak-ng" :
                       (linux_svc_has_tool("espeak") ? "espeak" : NULL);
    if (tool == NULL) return NOKIA_SVC_UNSUPPORTED;
    pthread_mutex_lock(&g_svc_mu);
    linux_svc_reap_pending_tts_locked();
    const char* argv[] = {tool, "--", text_utf8, NULL};
    if (interrupt_previous) {
        default_a11y_stop_locked();
        pid_t pid = linux_svc_spawn_tracked(argv);
        if (pid > 0) g_tts_pid = pid;
        pthread_mutex_unlock(&g_svc_mu);
        return pid > 0 ? NOKIA_SVC_OK : NOKIA_SVC_ERROR;
    }
    bool ok = linux_svc_spawn_detached(argv);
    pthread_mutex_unlock(&g_svc_mu);
    return ok ? NOKIA_SVC_OK : NOKIA_SVC_ERROR;
}

static NokiaServiceStatus default_a11y_announce(void* user_data,
                                                const char* text_utf8,
                                                NokiaA11yPriority priority) {
    return default_a11y_speak(user_data, text_utf8, priority == NOKIA_A11Y_ASSERTIVE);
}

static void default_a11y_stop(void* user_data) {
    (void)user_data;
    pthread_mutex_lock(&g_svc_mu);
    default_a11y_stop_locked();
    pthread_mutex_unlock(&g_svc_mu);
}

static void default_a11y_cfg(void* user_data, const NokiaA11yConfig* config) {
    (void)user_data;
    (void)config;
}

static const NokiaAccessibilityOps g_default_a11y_ops = {
    NULL,
    default_a11y_active,
    default_a11y_announce,
    default_a11y_speak,
    default_a11y_stop,
    default_a11y_cfg
};

void nokia_linux_clipboard_register_provider(const NokiaClipboardOps* ops) {
    pthread_mutex_lock(&g_svc_mu);
    if (ops != NULL) {
        g_custom_clip = *ops;
        g_has_custom_clip = true;
    } else {
        g_has_custom_clip = false;
    }
    pthread_mutex_unlock(&g_svc_mu);
}

const NokiaClipboardOps* nokia_linux_clipboard_ops(void) {
    pthread_mutex_lock(&g_svc_mu);
    const NokiaClipboardOps* ops = g_has_custom_clip ? &g_custom_clip : &g_default_mem_clip_ops;
    pthread_mutex_unlock(&g_svc_mu);
    return ops;
}

void nokia_linux_share_register_provider(const NokiaShareOps* ops) {
    pthread_mutex_lock(&g_svc_mu);
    if (ops != NULL) {
        g_custom_share = *ops;
        g_has_custom_share = true;
    } else {
        g_has_custom_share = false;
    }
    pthread_mutex_unlock(&g_svc_mu);
}

const NokiaShareOps* nokia_linux_share_ops(void) {
    pthread_mutex_lock(&g_svc_mu);
    const NokiaShareOps* ops = g_has_custom_share ? &g_custom_share : &g_default_share_ops;
    pthread_mutex_unlock(&g_svc_mu);
    return ops;
}

void nokia_linux_accessibility_register_provider(const NokiaAccessibilityOps* ops) {
    pthread_mutex_lock(&g_svc_mu);
    if (ops != NULL) {
        g_custom_a11y = *ops;
        g_has_custom_a11y = true;
    } else {
        g_has_custom_a11y = false;
    }
    pthread_mutex_unlock(&g_svc_mu);
}

const NokiaAccessibilityOps* nokia_linux_accessibility_ops(void) {
    pthread_mutex_lock(&g_svc_mu);
    const NokiaAccessibilityOps* ops = g_has_custom_a11y ? &g_custom_a11y : &g_default_a11y_ops;
    pthread_mutex_unlock(&g_svc_mu);
    return ops;
}

const NokiaClipboardOps* nokia_platform_clipboard_ops(void) {
    return nokia_linux_clipboard_ops();
}

const NokiaShareOps* nokia_platform_share_ops(void) {
    return nokia_linux_share_ops();
}

const NokiaAccessibilityOps* nokia_platform_accessibility_ops(void) {
    return nokia_linux_accessibility_ops();
}
