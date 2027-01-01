#ifndef NOKIA_PLATFORM_SERVICES_H
#define NOKIA_PLATFORM_SERVICES_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Platform-independent status codes for clipboard, share, and accessibility
 * services. Operations must return an explicit failure status rather than
 * reporting success when a backend rejects or cannot fulfill a request.
 */
typedef enum NokiaServiceStatus {
    NOKIA_SVC_OK = 0,
    NOKIA_SVC_EMPTY = 1,
    NOKIA_SVC_DENIED = 2,
    NOKIA_SVC_TOO_LARGE = 3,
    NOKIA_SVC_UNSUPPORTED = 4,
    NOKIA_SVC_INVALID_ARG = 5,
    NOKIA_SVC_ERROR = 6
} NokiaServiceStatus;

/** Default clipboard UTF-8 byte ceiling (1 MiB) to guard low-RAM targets. */
#define NOKIA_CLIPBOARD_MAX_BYTES (1024u * 1024u)

/**
 * Portable clipboard provider interface.
 * Implementations exist independently of Android, X11, Wayland, or any
 * specific desktop environment.
 */
typedef struct NokiaClipboardOps {
    void* user_data;
    NokiaServiceStatus (*write_text)(void* user_data,
                                     const char* utf8_text,
                                     size_t byte_len,
                                     bool is_sensitive);
    NokiaServiceStatus (*read_text)(void* user_data,
                                    char* out_buf,
                                    size_t buf_cap,
                                    size_t* out_byte_len,
                                    bool* out_is_sensitive);
    bool (*has_text)(void* user_data);
    NokiaServiceStatus (*clear)(void* user_data);
} NokiaClipboardOps;

/**
 * Portable share provider interface (Android Intent.ACTION_SEND, Linux
 * desktop/D-Bus portal, embedded companion daemon, etc.).
 */
typedef struct NokiaShareOps {
    void* user_data;
    bool (*is_supported)(void* user_data);
    NokiaServiceStatus (*share_text)(void* user_data,
                                     const char* title_utf8,
                                     const char* text_utf8);
    NokiaServiceStatus (*share_url)(void* user_data,
                                    const char* title_utf8,
                                    const char* url_utf8);
} NokiaShareOps;

typedef enum NokiaA11yPriority {
    NOKIA_A11Y_POLITE = 0,
    NOKIA_A11Y_ASSERTIVE = 1
} NokiaA11yPriority;

typedef struct NokiaA11yConfig {
    bool high_contrast_focus;
    bool selection_highlight_high_contrast;
    float pointer_speed;      /* 0.5 .. 3.0 */
    float text_scale;         /* 0.85 .. 1.6 */
    uint32_t long_press_ms;   /* 250 .. 1000 */
    uint32_t key_repeat_ms;   /* 60 .. 300 */
    bool announcements_enabled;
    bool tts_enabled;
} NokiaA11yConfig;

/**
 * Portable accessibility provider interface (non-blocking if unavailable).
 */
typedef struct NokiaAccessibilityOps {
    void* user_data;
    bool (*is_screen_reader_active)(void* user_data);
    NokiaServiceStatus (*announce)(void* user_data,
                                   const char* text_utf8,
                                   NokiaA11yPriority priority);
    NokiaServiceStatus (*speak)(void* user_data,
                                const char* text_utf8,
                                bool interrupt_previous);
    void (*stop_speaking)(void* user_data);
    void (*on_config_changed)(void* user_data, const NokiaA11yConfig* config);
} NokiaAccessibilityOps;

/* Portable platform service accessors (implemented by hal/android and hal/linux) */
const NokiaClipboardOps* nokia_platform_clipboard_ops(void);
const NokiaShareOps* nokia_platform_share_ops(void);
const NokiaAccessibilityOps* nokia_platform_accessibility_ops(void);

/* Linux provider registration & compatibility aliases */
void nokia_linux_clipboard_register_provider(const NokiaClipboardOps* ops);
const NokiaClipboardOps* nokia_linux_clipboard_ops(void);

void nokia_linux_share_register_provider(const NokiaShareOps* ops);
const NokiaShareOps* nokia_linux_share_ops(void);

void nokia_linux_accessibility_register_provider(const NokiaAccessibilityOps* ops);
const NokiaAccessibilityOps* nokia_linux_accessibility_ops(void);

#ifdef __cplusplus
}
#endif

#endif /* NOKIA_PLATFORM_SERVICES_H */
