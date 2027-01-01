#include "../nokia_platform_services.h"

#include <pthread.h>
#include <stdlib.h>
#include <string.h>

/**
 * Embedded Linux platform service providers.
 * Completely independent of X11, Wayland, GTK, Qt, or any desktop environment.
 * Hardware integrators or desktop launchers may register custom providers via
 * nokia_linux_*_register_provider() without changing NokiaOsCore.
 */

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
    return false;
}

static NokiaServiceStatus default_share_unsupported(void* user_data,
                                                    const char* title_utf8,
                                                    const char* payload_utf8) {
    (void)user_data;
    (void)title_utf8;
    (void)payload_utf8;
    return NOKIA_SVC_UNSUPPORTED;
}

static const NokiaShareOps g_default_share_ops = {
    NULL,
    default_share_supported,
    default_share_unsupported,
    default_share_unsupported
};

static bool default_a11y_active(void* user_data) {
    (void)user_data;
    return false;
}

static NokiaServiceStatus default_a11y_announce(void* user_data,
                                                const char* text_utf8,
                                                NokiaA11yPriority priority) {
    (void)user_data;
    (void)text_utf8;
    (void)priority;
    return NOKIA_SVC_UNSUPPORTED;
}

static NokiaServiceStatus default_a11y_speak(void* user_data,
                                             const char* text_utf8,
                                             bool interrupt_previous) {
    (void)user_data;
    (void)text_utf8;
    (void)interrupt_previous;
    return NOKIA_SVC_UNSUPPORTED;
}

static void default_a11y_stop(void* user_data) {
    (void)user_data;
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
