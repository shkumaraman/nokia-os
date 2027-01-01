#include "../nokia_platform_services.h"
#include "nokia_hal_android.h"

#include <string.h>

static NokiaServiceStatus android_clip_write(
    void* user_data,
    const char* utf8_text,
    size_t byte_len,
    bool is_sensitive
) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_clipboard_write) {
        return cb->on_clipboard_write(cb->host_ctx, utf8_text, byte_len, is_sensitive);
    }
    return NOKIA_SVC_UNSUPPORTED;
}

static NokiaServiceStatus android_clip_read(
    void* user_data,
    char* out_buf,
    size_t buf_cap,
    size_t* out_byte_len,
    bool* out_is_sensitive
) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_clipboard_read) {
        return cb->on_clipboard_read(cb->host_ctx, out_buf, buf_cap, out_byte_len, out_is_sensitive);
    }
    return NOKIA_SVC_UNSUPPORTED;
}

static bool android_clip_has_text(void* user_data) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_clipboard_has_text) {
        return cb->on_clipboard_has_text(cb->host_ctx);
    }
    return false;
}

static NokiaServiceStatus android_clip_clear(void* user_data) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_clipboard_clear) {
        return cb->on_clipboard_clear(cb->host_ctx);
    }
    return NOKIA_SVC_UNSUPPORTED;
}

static bool android_share_supported(void* user_data) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_share_supported) {
        return cb->on_share_supported(cb->host_ctx);
    }
    return false;
}

static NokiaServiceStatus android_share_text(
    void* user_data,
    const char* title_utf8,
    const char* text_utf8
) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_share_text) {
        return cb->on_share_text(cb->host_ctx, title_utf8, text_utf8);
    }
    return NOKIA_SVC_UNSUPPORTED;
}

static NokiaServiceStatus android_share_url(
    void* user_data,
    const char* title_utf8,
    const char* url_utf8
) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_share_url) {
        return cb->on_share_url(cb->host_ctx, title_utf8, url_utf8);
    }
    return NOKIA_SVC_UNSUPPORTED;
}

static bool android_a11y_is_active(void* user_data) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_a11y_is_active) {
        return cb->on_a11y_is_active(cb->host_ctx);
    }
    return false;
}

static NokiaServiceStatus android_a11y_announce(
    void* user_data,
    const char* text_utf8,
    NokiaA11yPriority priority
) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_a11y_announce) {
        return cb->on_a11y_announce(cb->host_ctx, text_utf8, priority);
    }
    return NOKIA_SVC_UNSUPPORTED;
}

static NokiaServiceStatus android_a11y_speak(
    void* user_data,
    const char* text_utf8,
    bool interrupt_previous
) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_a11y_speak) {
        return cb->on_a11y_speak(cb->host_ctx, text_utf8, interrupt_previous);
    }
    return NOKIA_SVC_UNSUPPORTED;
}

static void android_a11y_stop_speaking(void* user_data) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_a11y_stop_speaking) {
        cb->on_a11y_stop_speaking(cb->host_ctx);
    }
}

static void android_a11y_config_changed(void* user_data, const NokiaA11yConfig* config) {
    (void)user_data;
    const NokiaAndroidHostCallbacks* cb = nokia_android_hal_get_host_callbacks();
    if (cb && cb->on_a11y_config_changed) {
        cb->on_a11y_config_changed(cb->host_ctx, config);
    }
}

static const NokiaClipboardOps g_android_clipboard_ops = {
    NULL,
    android_clip_write,
    android_clip_read,
    android_clip_has_text,
    android_clip_clear
};

static const NokiaShareOps g_android_share_ops = {
    NULL,
    android_share_supported,
    android_share_text,
    android_share_url
};

static const NokiaAccessibilityOps g_android_a11y_ops = {
    NULL,
    android_a11y_is_active,
    android_a11y_announce,
    android_a11y_speak,
    android_a11y_stop_speaking,
    android_a11y_config_changed
};

const NokiaClipboardOps* nokia_platform_clipboard_ops(void) {
    return &g_android_clipboard_ops;
}

const NokiaShareOps* nokia_platform_share_ops(void) {
    return &g_android_share_ops;
}

const NokiaAccessibilityOps* nokia_platform_accessibility_ops(void) {
    return &g_android_a11y_ops;
}
