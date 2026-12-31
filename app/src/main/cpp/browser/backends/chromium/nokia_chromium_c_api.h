#ifndef NOKIA_CHROMIUM_C_API_H
#define NOKIA_CHROMIUM_C_API_H

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/**
 * Versioned C17 ABI contract for plugging any prebuilt Chromium / CEF / content_shell
 * wrapper (`libnokia_chromium_content.so`) into Nokia OS `ChromiumContentEngine`
 * without requiring a 100+ GB Chromium source checkout inside Nokia OS builds.
 *
 * A prebuilt wrapper library exports:
 *   bool nokia_chromium_get_api_v1(const NokiaChromiumApiTable** out_table);
 */
#define NOKIA_CHROMIUM_C_API_VERSION 1u

typedef enum NokiaChromiumLoadStateV1 {
    NOKIA_CHROMIUM_LOAD_IDLE = 0,
    NOKIA_CHROMIUM_LOAD_LOADING = 1,
    NOKIA_CHROMIUM_LOAD_LOADED = 2,
    NOKIA_CHROMIUM_LOAD_FAILED = 3
} NokiaChromiumLoadStateV1;

typedef enum NokiaChromiumPointerEventKindV1 {
    NOKIA_CHROMIUM_POINTER_MOVE = 0,
    NOKIA_CHROMIUM_POINTER_DOWN = 1,
    NOKIA_CHROMIUM_POINTER_UP = 2
} NokiaChromiumPointerEventKindV1;

typedef struct NokiaChromiumConfigV1 {
    int32_t max_active_renderers;
    int32_t v8_heap_limit_mb;
    int32_t bf_cache_entries;
    bool purge_inactive_renderers;
    bool js_enabled;
    bool images_enabled;
    bool cookies_enabled;
    bool tls_required;
    int32_t zoom_percent;
    int32_t text_scale_percent;
    const char* switches_csv; /* Comma-separated Chromium switches from ChromiumMemoryPolicy */
    const char* user_agent;   /* Optional custom User-Agent string (null/empty = Chromium default) */
} NokiaChromiumConfigV1;

typedef struct NokiaChromiumNavigationEventV1 {
    int32_t tab_id;
    const char* url;
    const char* title;
    int32_t load_state; /* NokiaChromiumLoadStateV1 */
    int32_t progress;   /* 0..100 */
    bool tls_verified;
    const char* error_text;
    bool can_go_back;
    bool can_go_forward;
} NokiaChromiumNavigationEventV1;

/**
 * Optional host callbacks invoked asynchronously by the wrapper when navigation
 * state changes or a new offscreen RGBA frame is ready to composite.
 */
typedef struct NokiaChromiumHostCallbacksV1 {
    void* user_data;
    void (*on_navigation_state)(void* user_data, const NokiaChromiumNavigationEventV1* event);
    void (*on_frame_ready)(void* user_data, int32_t tab_id, int32_t width_px, int32_t height_px);
    /* Optional DOM, IME, selection & download hooks (all null-checked by wrapper) */
    void (*on_focus_nodes_json)(void* user_data, int32_t tab_id, const char* nodes_json);
    void (*on_pointer_hover_json)(void* user_data, int32_t tab_id, const char* hover_json);
    void (*on_editable_activated)(
        void* user_data,
        int32_t tab_id,
        const char* field_label,
        const char* initial_value,
        const char* html_input_type
    );
    void (*on_selection_read)(void* user_data, int32_t tab_id, const char* selected_text);
    /* Download-only notification: host saves normal/.jar/.jad files for manual install only. */
    void (*on_download_requested)(
        void* user_data,
        int32_t tab_id,
        const char* file_name,
        const char* url,
        const char* mime_type,
        int64_t total_bytes,
        const char* referer
    );
} NokiaChromiumHostCallbacksV1;

typedef struct NokiaChromiumApiTable {
    uint32_t abi_version;   /* Must equal NOKIA_CHROMIUM_C_API_VERSION */
    uint32_t struct_size;   /* Must be >= sizeof(NokiaChromiumApiTable) */

    /* Required lifecycle hooks */
    void* (*create)(void);
    void (*destroy)(void* ctx);
    const char* (*version_string)(void* ctx);
    bool (*initialize)(void* ctx, const NokiaChromiumConfigV1* config);
    void (*shutdown)(void* ctx);

    /* Optional host callbacks */
    void (*set_callbacks)(void* ctx, const NokiaChromiumHostCallbacksV1* callbacks);

    /* Viewport, surface, frame copy, settings & memory pressure */
    void (*set_viewport)(void* ctx, int32_t width_px, int32_t height_px, float device_scale_factor);
    bool (*attach_surface)(void* ctx, void* native_surface, int32_t width_px, int32_t height_px);
    void (*detach_surface)(void* ctx);
    bool (*copy_frame_rgba)(void* ctx, uint8_t* dst_rgba, int32_t dst_stride_bytes, int32_t width_px, int32_t height_px);
    void (*apply_settings)(void* ctx, const NokiaChromiumConfigV1* config);
    void (*apply_memory_pressure)(void* ctx, int32_t level); /* 0=none, 1=moderate, 2=critical */
    void (*clear_browsing_data)(void* ctx);

    /* Navigation & tab lifecycle */
    bool (*load_url)(void* ctx, int32_t tab_id, const char* normalized_url);
    void (*stop_loading)(void* ctx, int32_t tab_id);
    void (*reload)(void* ctx, int32_t tab_id);
    bool (*go_back)(void* ctx, int32_t tab_id);
    bool (*go_forward)(void* ctx, int32_t tab_id);
    void (*create_tab)(void* ctx, int32_t tab_id);
    void (*activate_tab)(void* ctx, int32_t tab_id);
    void (*close_tab)(void* ctx, int32_t tab_id);
    void (*evict_background_renderers)(void* ctx, int32_t keep_tab_id);

    /* Input, scrolling, zoom & app profile */
    void (*send_key_event)(void* ctx, int32_t tab_id, int32_t hal_key_code, bool pressed, bool is_long_press);
    void (*send_pointer_event)(void* ctx, int32_t tab_id, float norm_x, float norm_y, int32_t event_kind);
    void (*scroll_by)(void* ctx, int32_t tab_id, int32_t dx_px, int32_t dy_px);
    void (*scroll_to_edge)(void* ctx, int32_t tab_id, bool bottom);
    void (*activate_node)(void* ctx, int32_t tab_id, int32_t node_id, float norm_x, float norm_y);
    void (*set_zoom_percent)(void* ctx, int32_t tab_id, int32_t zoom_percent, int32_t text_scale_percent);
    void (*set_app_profile)(void* ctx, int32_t profile_id);

    /* Optional DOM focus, pointer hover, IME text injection, selection & download directory hooks */
    void (*scan_focus_nodes)(void* ctx, int32_t tab_id);
    void (*inspect_at_pointer)(void* ctx, int32_t tab_id, float norm_x, float norm_y);
    void (*inject_text)(void* ctx, int32_t tab_id, const char* text, bool replace_all);
    void (*read_selection)(void* ctx, int32_t tab_id);
    void (*set_download_dir)(void* ctx, const char* download_dir_path);
} NokiaChromiumApiTable;

typedef bool (*NokiaChromiumGetApiV1Fn)(const NokiaChromiumApiTable** out_table);

#ifdef __cplusplus
}
#endif

#endif /* NOKIA_CHROMIUM_C_API_H */
