#ifndef NOKIA_HAL_ANDROID_H
#define NOKIA_HAL_ANDROID_H

#include "../nokia_hal.h"
#include "../nokia_platform_services.h"

#ifdef __cplusplus
extern "C" {
#endif

typedef struct NokiaAndroidHostCallbacks {
    void* host_ctx;

    /* Display & Audio */
    void (*on_set_brightness)(void* ctx, uint8_t percent);
    void (*on_beep)(void* ctx, uint32_t freq_hz, uint32_t duration_ms);
    void (*on_audio_volume)(void* ctx, uint8_t percent);
    void (*on_audio_stop)(void* ctx);
    bool (*on_audio_rec_start)(void* ctx, const char* out_path);
    bool (*on_audio_rec_pause)(void* ctx, bool paused);
    bool (*on_audio_rec_stop)(void* ctx);
    int32_t (*on_audio_rec_amplitude)(void* ctx);
    bool (*on_audio_set_eq_preset)(void* ctx, int32_t preset_index);

    /* Power & USB */
    void (*on_vibrate)(void* ctx, uint32_t duration_ms);
    void (*on_set_torch)(void* ctx, bool enabled);
    void (*on_shutdown)(void* ctx);
    bool (*on_usb_set_mode)(void* ctx, NokiaUsbMode mode);

    /* Media */
    bool (*on_media_open)(void* ctx, const char* path, NokiaMediaKind kind);
    bool (*on_media_play)(void* ctx);
    bool (*on_media_pause)(void* ctx);
    void (*on_media_stop)(void* ctx);
    bool (*on_media_seek)(void* ctx, uint64_t position_ms);
    void (*on_media_set_volume)(void* ctx, uint8_t percent);
    void (*on_media_set_muted)(void* ctx, bool muted);

    /* Camera */
    bool (*on_cam_available)(void* ctx);
    bool (*on_cam_open)(void* ctx, bool front_lens);
    void (*on_cam_close)(void* ctx);
    bool (*on_cam_capture_photo)(void* ctx, const char* out_path);
    bool (*on_cam_start_rec)(void* ctx, const char* out_path);
    bool (*on_cam_stop_rec)(void* ctx);
    bool (*on_cam_pause_rec)(void* ctx, bool paused);
    void (*on_cam_zoom)(void* ctx, float zoom_ratio);
    bool (*on_cam_switch_lens)(void* ctx, bool front_lens);
    void (*on_cam_filter)(void* ctx, NokiaCameraFilter filter);
    void (*on_cam_wb)(void* ctx, NokiaCameraWhiteBalance wb);
    void (*on_cam_night)(void* ctx, bool enabled);
    void (*on_cam_flash)(void* ctx, bool enabled);

    /* Radio */
    bool (*on_radio_play_stream)(void* ctx, const char* url);
    void (*on_radio_stop_stream)(void* ctx);
    bool (*on_radio_fetch_directory)(void* ctx, const char* country_code, const char* query, char* out_json, size_t max_len);

    /* Bluetooth */
    bool (*on_bt_available)(void* ctx);
    bool (*on_bt_set_enabled)(void* ctx, bool enabled);
    bool (*on_bt_set_discoverable)(void* ctx, bool discoverable, uint32_t timeout_sec);
    bool (*on_bt_set_name)(void* ctx, const char* name);
    bool (*on_bt_start_scan)(void* ctx);
    void (*on_bt_stop_scan)(void* ctx);
    bool (*on_bt_pair)(void* ctx, const char* addr);
    bool (*on_bt_unpair)(void* ctx, const char* addr);
    bool (*on_bt_connect)(void* ctx, const char* addr);
    void (*on_bt_disconnect)(void* ctx, const char* addr);
    bool (*on_bt_send_file)(void* ctx, const char* addr, const char* file_path);

    /* Wi-Fi & Hotspot */
    bool (*on_wifi_available)(void* ctx);
    bool (*on_wifi_set_enabled)(void* ctx, bool enabled);
    bool (*on_wifi_start_scan)(void* ctx);
    bool (*on_wifi_connect)(void* ctx, const char* ssid, const char* password, NokiaWifiSecurity security);
    void (*on_wifi_disconnect)(void* ctx);
    bool (*on_wifi_forget)(void* ctx, const char* ssid);
    bool (*on_hotspot_available)(void* ctx);
    bool (*on_hotspot_set_enabled)(void* ctx, bool enabled, const char* ssid, const char* password, const char* security);

    /* Telephony */
    bool (*on_tel_get_imei)(void* ctx, char* out_imei, size_t max_len);
    bool (*on_tel_place_call)(void* ctx, int32_t sim_slot, const char* number);
    void (*on_tel_end_call)(void* ctx);
    bool (*on_tel_send_dtmf)(void* ctx, char digit);
    bool (*on_tel_send_sms)(void* ctx, int32_t sim_slot, const char* number, const char* text);
    bool (*on_tel_send_ussd)(void* ctx, int32_t sim_slot, const char* code, char* out_resp, size_t max_len);
    bool (*on_tel_send_mms)(void* ctx, int32_t sim_slot, const char* number, const char* text, const char* att_path, const char* mime);
    bool (*on_tel_set_call_divert)(void* ctx, int32_t sim_slot, int32_t mode, bool enabled, const char* target);
    bool (*on_tel_set_call_barring)(void* ctx, int32_t sim_slot, int32_t mode, bool enabled, const char* pin);

    /* Mail */
    bool (*on_mail_send_smtp)(void* ctx, const char* host, int32_t port, int32_t security, const char* user, const char* pass, const char* from_email, const char* to_email, const char* rfc5322);
    bool (*on_mail_sync_imap)(void* ctx, const char* host, int32_t port, const char* user, const char* pass, int32_t max_msgs, char* out_json, size_t max_len);

    /* Location */
    bool (*on_loc_available)(void* ctx);
    bool (*on_loc_get_fix)(void* ctx, double* out_lat, double* out_lon, float* out_acc_m, uint64_t* out_ts_ms);

    /* Thin Host Surface & Action Dispatch */
    void (*on_host_set_surface_mode)(void* ctx, NokiaHostSurfaceMode mode, const char* arg, bool front_lens, bool landscape);
    bool (*on_host_request_action)(void* ctx, NokiaHostAction action, const char* arg1, const char* arg2);

    /* Platform Services: Clipboard, Share, Accessibility */
    NokiaServiceStatus (*on_clipboard_write)(void* ctx, const char* utf8_text, size_t byte_len, bool is_sensitive);
    NokiaServiceStatus (*on_clipboard_read)(void* ctx, char* out_buf, size_t buf_cap, size_t* out_byte_len, bool* out_is_sensitive);
    bool (*on_clipboard_has_text)(void* ctx);
    NokiaServiceStatus (*on_clipboard_clear)(void* ctx);

    bool (*on_share_supported)(void* ctx);
    NokiaServiceStatus (*on_share_text)(void* ctx, const char* title_utf8, const char* text_utf8);
    NokiaServiceStatus (*on_share_url)(void* ctx, const char* title_utf8, const char* url_utf8);

    bool (*on_a11y_is_active)(void* ctx);
    NokiaServiceStatus (*on_a11y_announce)(void* ctx, const char* text_utf8, NokiaA11yPriority priority);
    NokiaServiceStatus (*on_a11y_speak)(void* ctx, const char* text_utf8, bool interrupt_previous);
    void (*on_a11y_stop_speaking)(void* ctx);
    void (*on_a11y_config_changed)(void* ctx, const NokiaA11yConfig* config);
} NokiaAndroidHostCallbacks;

void nokia_android_hal_register_host_callbacks(const NokiaAndroidHostCallbacks* callbacks);
const NokiaAndroidHostCallbacks* nokia_android_hal_get_host_callbacks(void);

void nokia_android_hal_set_data_dir(const char* path);
const char* nokia_android_hal_get_data_dir(void);

void nokia_android_hal_set_display_info(int32_t w, int32_t h, int32_t dpi);
bool nokia_android_hal_push_key(NokiaKeyCode code, bool pressed, uint64_t ts_ms);

void nokia_android_hal_set_power_state(uint8_t battery_pct, bool charging);
void nokia_android_hal_set_usb_state(bool connected, bool data_cable, NokiaUsbMode mode);
void nokia_android_hal_set_headset_plugged(bool plugged);
void nokia_android_hal_set_mail_smtp_configured(bool configured);

void nokia_android_hal_update_sim_info(
    int32_t slot,
    NokiaHalSimStatus status,
    const char* carrier,
    int32_t signal_bars,
    int32_t sim_count
);
void nokia_android_hal_update_media_telemetry(NokiaMediaState state, uint64_t pos_ms, uint64_t dur_ms);
void nokia_android_hal_update_bt_devices(
    const NokiaHalBtDevice* devices,
    int32_t count,
    bool scanning,
    bool enabled,
    const char* name
);
void nokia_android_hal_update_wifi_networks(
    const NokiaHalWifiNetwork* nets,
    int32_t count,
    bool scanning,
    bool enabled,
    const char* connected_ssid
);
void nokia_android_hal_update_hotspot_state(bool active, int32_t clients, const char* ip, const char* ssid);

#ifdef __cplusplus
}
#endif

#endif /* NOKIA_HAL_ANDROID_H */
