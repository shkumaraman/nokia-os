#ifndef NOKIA_HAL_H
#define NOKIA_HAL_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* ============================================================================
 * Pure C17 Hardware Abstraction Layer (HAL) — C11 source compatible
 * Strictly hardware access only — zero OS UI policy, zero Android/JNI deps.
 * ============================================================================ */

typedef enum NokiaKeyCode {
    NOKIA_KEY_NONE = 0,
    NOKIA_KEY_UP = 1,
    NOKIA_KEY_DOWN = 2,
    NOKIA_KEY_LEFT = 3,
    NOKIA_KEY_RIGHT = 4,
    NOKIA_KEY_SELECT = 5,
    NOKIA_KEY_SOFT_LEFT = 6,
    NOKIA_KEY_SOFT_RIGHT = 7,
    NOKIA_KEY_CALL = 8,
    NOKIA_KEY_END = 9,
    NOKIA_KEY_NUM_0 = 10,
    NOKIA_KEY_NUM_1 = 11,
    NOKIA_KEY_NUM_2 = 12,
    NOKIA_KEY_NUM_3 = 13,
    NOKIA_KEY_NUM_4 = 14,
    NOKIA_KEY_NUM_5 = 15,
    NOKIA_KEY_NUM_6 = 16,
    NOKIA_KEY_NUM_7 = 17,
    NOKIA_KEY_NUM_8 = 18,
    NOKIA_KEY_NUM_9 = 19,
    NOKIA_KEY_STAR = 20,
    NOKIA_KEY_HASH = 21
} NokiaKeyCode;

typedef enum NokiaHwPowerMode {
    NOKIA_HW_POWER_ACTIVE = 0,
    NOKIA_HW_POWER_DIM = 1,
    NOKIA_HW_POWER_SLEEP = 2,
    NOKIA_HW_POWER_OFF = 3
} NokiaHwPowerMode;

typedef enum NokiaUsbMode {
    NOKIA_USB_MODE_NONE = 0,
    NOKIA_USB_MODE_CHARGE_ONLY = 1,
    NOKIA_USB_MODE_MASS_STORAGE = 2,
    NOKIA_USB_MODE_PTP = 3
} NokiaUsbMode;

typedef enum NokiaMediaKind {
    NOKIA_MEDIA_NONE = 0,
    NOKIA_MEDIA_AUDIO = 1,
    NOKIA_MEDIA_VIDEO = 2
} NokiaMediaKind;

typedef enum NokiaMediaState {
    NOKIA_MEDIA_IDLE = 0,
    NOKIA_MEDIA_PLAYING = 1,
    NOKIA_MEDIA_PAUSED = 2,
    NOKIA_MEDIA_STOPPED = 3,
    NOKIA_MEDIA_ERROR = 4
} NokiaMediaState;

typedef enum NokiaMailAppMode {
    NOKIA_MAIL_MODE_SMTP = 0,
    NOKIA_MAIL_MODE_LOCAL = 1
} NokiaMailAppMode;

typedef enum NokiaSmtpSecurity {
    NOKIA_SMTP_SEC_STARTTLS = 0,
    NOKIA_SMTP_SEC_SSL_TLS = 1,
    NOKIA_SMTP_SEC_NONE = 2
} NokiaSmtpSecurity;

typedef struct NokiaHalKeyEvent {
    NokiaKeyCode code;
    bool pressed;
    uint64_t timestamp_ms;
} NokiaHalKeyEvent;

#define NOKIA_HAL_KEY_QUEUE_CAP 64

typedef struct NokiaHalKeyQueue {
    NokiaHalKeyEvent items[NOKIA_HAL_KEY_QUEUE_CAP];
    uint32_t head;
    uint32_t tail;
    uint32_t count;
} NokiaHalKeyQueue;

/* 1. Display hardware interface */
typedef struct NokiaHalDisplayOps {
    int (*init)(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi);
    void (*get_info)(void* ctx, int32_t* out_w, int32_t* out_h, int32_t* out_dpi);
    void (*present_rgba)(void* ctx, const uint32_t* pixels, int32_t w, int32_t h);
    void (*set_brightness)(void* ctx, uint8_t percent);
    void (*shutdown)(void* ctx);
} NokiaHalDisplayOps;

/* 2. Keypad / input hardware interface */
typedef struct NokiaHalInputOps {
    bool (*poll_key)(void* ctx, NokiaHalKeyEvent* out_event);
} NokiaHalInputOps;

/* 3. Audio & Voice Recorder hardware interface */
typedef struct NokiaHalAudioOps {
    void (*beep)(void* ctx, uint32_t freq_hz, uint32_t duration_ms);
    void (*set_volume)(void* ctx, uint8_t percent);
    void (*stop)(void* ctx);
    bool (*rec_start)(void* ctx, const char* out_path);
    bool (*rec_pause)(void* ctx, bool paused);
    bool (*rec_stop)(void* ctx);
    int32_t (*rec_get_amplitude)(void* ctx);
    bool (*rec_is_recording)(void* ctx);
    bool (*set_eq_preset)(void* ctx, int32_t preset_index);
} NokiaHalAudioOps;

/* 4. Storage hardware interface */
typedef struct NokiaHalStorageOps {
    bool (*exists)(void* ctx, const char* rel_path);
    int32_t (*read_bytes)(void* ctx, const char* rel_path, uint8_t* out_buf, size_t max_len);
    bool (*write_bytes)(void* ctx, const char* rel_path, const uint8_t* data, size_t len);
    bool (*remove_file)(void* ctx, const char* rel_path);
    uint64_t (*available_bytes)(void* ctx);
    const char* (*get_data_dir)(void* ctx);
} NokiaHalStorageOps;

/* 5. Power management hardware interface */
typedef struct NokiaHalPowerOps {
    uint8_t (*get_battery_percent)(void* ctx);
    bool (*is_charging)(void* ctx);
    void (*set_power_mode)(void* ctx, NokiaHwPowerMode mode);
    void (*vibrate)(void* ctx, uint32_t duration_ms);
    void (*set_torch)(void* ctx, bool enabled);
    bool (*get_torch)(void* ctx);
    void (*request_shutdown)(void* ctx);
} NokiaHalPowerOps;

/* 6. Timer / clock hardware interface */
typedef struct NokiaHalTimerOps {
    uint64_t (*monotonic_ms)(void* ctx);
    uint64_t (*epoch_ms)(void* ctx);
    void (*sleep_ms)(void* ctx, uint32_t ms);
} NokiaHalTimerOps;

/* 7. USB gadget / data cable hardware interface */
typedef struct NokiaHalUsbOps {
    bool (*is_connected)(void* ctx);
    bool (*is_data_cable)(void* ctx);
    NokiaUsbMode (*get_mode)(void* ctx);
    bool (*set_mode)(void* ctx, NokiaUsbMode mode);
} NokiaHalUsbOps;

/* 8. Media playback hardware interface (Audio & Video Player HAL — FFmpeg/GStreamer/MediaPlayer) */
typedef struct NokiaHalMediaOps {
    bool (*open)(void* ctx, const char* path, NokiaMediaKind kind);
    bool (*play)(void* ctx);
    bool (*pause)(void* ctx);
    void (*stop)(void* ctx);
    bool (*seek_ms)(void* ctx, uint64_t position_ms);
    void (*set_volume)(void* ctx, uint8_t percent);
    void (*set_muted)(void* ctx, bool muted);
    NokiaMediaState (*get_state)(void* ctx);
    uint64_t (*get_position_ms)(void* ctx);
    uint64_t (*get_duration_ms)(void* ctx);
    int32_t (*extract_thumbnail)(void* ctx, const char* path, uint32_t* out_rgba, int32_t w, int32_t h);
} NokiaHalMediaOps;

typedef enum NokiaCameraMode {
    NOKIA_CAMERA_STILL = 0,
    NOKIA_CAMERA_VIDEO = 1
} NokiaCameraMode;

typedef enum NokiaCameraFilter {
    NOKIA_CAM_FILTER_NORMAL = 0,
    NOKIA_CAM_FILTER_GREYSCALE = 1,
    NOKIA_CAM_FILTER_SEPIA = 2,
    NOKIA_CAM_FILTER_NEGATIVE = 3
} NokiaCameraFilter;

typedef enum NokiaCameraQuality {
    NOKIA_CAM_QUALITY_HIGH = 0,
    NOKIA_CAM_QUALITY_NORMAL = 1,
    NOKIA_CAM_QUALITY_BASIC = 2
} NokiaCameraQuality;

typedef enum NokiaCameraSize {
    NOKIA_CAM_SIZE_VGA = 0,    /* 640x480 */
    NOKIA_CAM_SIZE_QVGA = 1,   /* 320x240 */
    NOKIA_CAM_SIZE_QQVGA = 2   /* 160x120 */
} NokiaCameraSize;

typedef enum NokiaCameraWhiteBalance {
    NOKIA_CAM_WB_AUTO = 0,
    NOKIA_CAM_WB_DAYLIGHT = 1,
    NOKIA_CAM_WB_TUNGSTEN = 2,
    NOKIA_CAM_WB_FLUORESCENT = 3
} NokiaCameraWhiteBalance;

/* 9. Camera hardware interface (V4L2 on Linux / CameraX in Android APK host) */
typedef struct NokiaHalCameraOps {
    bool (*is_available)(void* ctx);
    bool (*open)(void* ctx, bool front_lens);
    void (*close)(void* ctx);
    bool (*capture_photo)(void* ctx, const char* out_path);
    bool (*start_recording)(void* ctx, const char* out_path);
    bool (*stop_recording)(void* ctx);
    bool (*pause_recording)(void* ctx, bool paused);
    void (*set_zoom)(void* ctx, float zoom_ratio);
    bool (*switch_lens)(void* ctx, bool front_lens);
    void (*set_filter)(void* ctx, NokiaCameraFilter filter);
    void (*set_white_balance)(void* ctx, NokiaCameraWhiteBalance wb);
    void (*set_night_mode)(void* ctx, bool enabled);
    void (*set_flash)(void* ctx, bool enabled);
} NokiaHalCameraOps;

/* 10. SMTP / IMAP Email host integration HAL */
typedef struct NokiaHalMailOps {
    NokiaMailAppMode (*get_mode)(void* ctx);
    bool (*set_mode)(void* ctx, NokiaMailAppMode mode);
    bool (*is_smtp_configured)(void* ctx);
    bool (*send_smtp)(void* ctx, const char* host, int32_t port, int32_t security, const char* username, const char* password, const char* from_email, const char* to_email, const char* rfc5322_body);
    bool (*sync_imap)(void* ctx, const char* host, int32_t port, const char* username, const char* password, int32_t max_messages, char* out_json, size_t max_len);
} NokiaHalMailOps;

/* 11. Hardware FM & online stream Radio HAL */
typedef struct NokiaHalRadioOps {
    bool (*is_available)(void* ctx);
    bool (*open)(void* ctx);
    void (*close)(void* ctx);
    bool (*set_frequency_khz)(void* ctx, int32_t freq_khz);
    int32_t (*get_frequency_khz)(void* ctx);
    int32_t (*seek)(void* ctx, bool upward);
    int32_t (*get_signal_rssi)(void* ctx);
    bool (*set_muted)(void* ctx, bool muted);
    bool (*is_headset_plugged)(void* ctx);
    bool (*play_stream)(void* ctx, const char* url);
    void (*stop_stream)(void* ctx);
    bool (*fetch_directory)(void* ctx, const char* country_code, const char* query, char* out_json, size_t max_len);
} NokiaHalRadioOps;

/* 12. Bluetooth hardware interface (BlueZ/D-Bus/OBEX on Linux / host adapter) */
typedef enum NokiaBtDeviceClass {
    NOKIA_BT_DEV_UNKNOWN = 0,
    NOKIA_BT_DEV_PHONE = 1,
    NOKIA_BT_DEV_AUDIO = 2,
    NOKIA_BT_DEV_COMPUTER = 3,
    NOKIA_BT_DEV_PERIPHERAL = 4
} NokiaBtDeviceClass;

typedef struct NokiaHalBtDevice {
    char addr[24];
    char name[64];
    int32_t rssi;
    NokiaBtDeviceClass dev_class;
    bool paired;
    bool connected;
} NokiaHalBtDevice;

typedef struct NokiaHalBluetoothOps {
    bool (*is_available)(void* ctx);
    bool (*is_enabled)(void* ctx);
    bool (*set_enabled)(void* ctx, bool enabled);
    bool (*set_discoverable)(void* ctx, bool discoverable, uint32_t timeout_sec);
    bool (*set_name)(void* ctx, const char* name);
    bool (*start_scan)(void* ctx);
    void (*stop_scan)(void* ctx);
    bool (*is_scanning)(void* ctx);
    int32_t (*get_devices)(void* ctx, NokiaHalBtDevice* out_devices, int32_t max_count);
    bool (*pair_device)(void* ctx, const char* addr);
    bool (*unpair_device)(void* ctx, const char* addr);
    bool (*connect_device)(void* ctx, const char* addr);
    void (*disconnect_device)(void* ctx, const char* addr);
    bool (*send_file)(void* ctx, const char* addr, const char* file_path);
} NokiaHalBluetoothOps;

/* 13. Wi-Fi (WLAN) hardware interface (Linux nl80211/nmcli/wpa_cli + sysfs / host adapter) */
typedef enum NokiaWifiSecurity {
    NOKIA_WIFI_SEC_OPEN = 0,
    NOKIA_WIFI_SEC_WEP = 1,
    NOKIA_WIFI_SEC_WPA_PSK = 2,
    NOKIA_WIFI_SEC_WPA2_PSK = 3,
    NOKIA_WIFI_SEC_WPA3_SAE = 4,
    NOKIA_WIFI_SEC_EAP = 5
} NokiaWifiSecurity;

typedef struct NokiaHalWifiNetwork {
    char ssid[64];
    char bssid[24];
    int32_t rssi;
    int32_t freq_mhz;
    NokiaWifiSecurity security;
    bool saved;
    bool connected;
} NokiaHalWifiNetwork;

typedef struct NokiaHalWifiOps {
    bool (*is_available)(void* ctx);
    bool (*is_enabled)(void* ctx);
    bool (*set_enabled)(void* ctx, bool enabled);
    bool (*start_scan)(void* ctx);
    bool (*is_scanning)(void* ctx);
    int32_t (*get_networks)(void* ctx, NokiaHalWifiNetwork* out_networks, int32_t max_count);
    bool (*get_connected_ssid)(void* ctx, char* out_ssid, size_t max_len);
    bool (*connect_network)(void* ctx, const char* ssid, const char* password, NokiaWifiSecurity security);
    void (*disconnect)(void* ctx);
    bool (*forget_network)(void* ctx, const char* ssid);
} NokiaHalWifiOps;

/* 14. Wi-Fi Hotspot / SoftAP hardware interface (Linux AP / NetworkManager / host SoftAP) */
typedef struct NokiaHalHotspotOps {
    bool (*is_available)(void* ctx);
    bool (*is_active)(void* ctx);
    bool (*set_enabled)(void* ctx, bool enabled, const char* ssid, const char* password, const char* security);
    int32_t (*get_client_count)(void* ctx);
    bool (*get_ip_address)(void* ctx, char* out_ip, size_t max_len);
} NokiaHalHotspotOps;

/* 15. SIM / Telephony modem HAL */
typedef enum NokiaHalSimStatus {
    NOKIA_HAL_SIM_ABSENT = 0,
    NOKIA_HAL_SIM_READY = 1,
    NOKIA_HAL_SIM_PIN_LOCKED = 2,
    NOKIA_HAL_SIM_PUK_LOCKED = 3
} NokiaHalSimStatus;

typedef struct NokiaHalSimInfo {
    int32_t slot;
    NokiaHalSimStatus status;
    char carrier[64];
    int32_t signal_bars;
} NokiaHalSimInfo;

typedef struct NokiaHalTelephonyOps {
    int32_t (*get_sim_count)(void* ctx);
    NokiaHalSimInfo (*get_sim_info)(void* ctx, int32_t slot);
    bool (*get_imei)(void* ctx, char* out_imei, size_t max_len);
    bool (*place_call)(void* ctx, int32_t sim_slot, const char* number);
    void (*end_call)(void* ctx);
    bool (*send_dtmf)(void* ctx, char digit);
    bool (*send_sms)(void* ctx, int32_t sim_slot, const char* number, const char* text);
    bool (*send_ussd)(void* ctx, int32_t sim_slot, const char* code, char* out_response, size_t max_len);
    bool (*send_mms)(void* ctx, int32_t sim_slot, const char* number, const char* subject, const char* body, const char* attachment_path);
    bool (*set_call_divert)(void* ctx, int32_t sim_slot, int32_t reason, bool enable, const char* target_number);
    bool (*set_call_barring)(void* ctx, int32_t sim_slot, int32_t facility, bool enable, const char* pin);
} NokiaHalTelephonyOps;

/* 15b. Location / GPS HAL */
typedef struct NokiaHalLocationOps {
    bool (*is_available)(void* ctx);
    bool (*get_fix)(void* ctx, double* out_lat, double* out_lon, float* out_acc_m, char* out_status, size_t status_cap);
} NokiaHalLocationOps;

/* 16. Thin Host Surface & OS Action Dispatch HAL (zero OS logic in host) */
typedef enum NokiaHostSurfaceMode {
    NOKIA_HOST_SURFACE_NONE = 0,
    NOKIA_HOST_SURFACE_CAMERA_STILL = 1,
    NOKIA_HOST_SURFACE_CAMERA_VIDEO = 2,
    NOKIA_HOST_SURFACE_VIDEO_PLAYER = 3,
    NOKIA_HOST_SURFACE_BROWSER_WEBVIEW = 4,
    NOKIA_HOST_SURFACE_BOOT_VIDEO = 5
} NokiaHostSurfaceMode;

typedef enum NokiaHostAction {
    NOKIA_HOST_ACT_NONE = 0,
    NOKIA_HOST_ACT_PICK_FILE = 1,
    NOKIA_HOST_ACT_SEND_SMTP_MAIL = 2,
    NOKIA_HOST_ACT_OPEN_BT_SETTINGS = 3,
    NOKIA_HOST_ACT_OPEN_WIFI_SETTINGS = 4,
    NOKIA_HOST_ACT_REQUEST_PERMISSION = 5,
    NOKIA_HOST_ACT_PLAY_RINGTONE = 6,
    NOKIA_HOST_ACT_STOP_RINGTONE = 7,
    NOKIA_HOST_ACT_BROWSER_CMD = 8,
    NOKIA_HOST_ACT_SEND_USSD = 9,
    NOKIA_HOST_ACT_SEND_MMS = 10,
    NOKIA_HOST_ACT_SYNC_IMAP = 11,
    NOKIA_HOST_ACT_CHECK_UPDATE = 12,
    NOKIA_HOST_ACT_FETCH_RADIO_DIR = 13,
    NOKIA_HOST_ACT_PLAY_KEY_TONE = 14,
    NOKIA_HOST_ACT_HAS_BOOT_VIDEO = 15
} NokiaHostAction;

typedef struct NokiaHalHostOps {
    void (*set_surface_mode)(void* ctx, NokiaHostSurfaceMode mode, const char* arg, bool front_lens, bool landscape);
    bool (*request_action)(void* ctx, NokiaHostAction action, const char* arg1, const char* arg2);
} NokiaHalHostOps;

/* Unified platform HAL device bundle injected into NokiaOsCore */
typedef struct NokiaHalDevice {
    const char* backend_name;
    void* user_ctx;
    NokiaHalDisplayOps display;
    NokiaHalInputOps input;
    NokiaHalAudioOps audio;
    NokiaHalStorageOps storage;
    NokiaHalPowerOps power;
    NokiaHalTimerOps timer;
    NokiaHalUsbOps usb;
    NokiaHalMediaOps media;
    NokiaHalCameraOps camera;
    NokiaHalMailOps mail;
    NokiaHalRadioOps radio;
    NokiaHalBluetoothOps bluetooth;
    NokiaHalWifiOps wifi;
    NokiaHalHotspotOps hotspot;
    NokiaHalTelephonyOps telephony;
    NokiaHalLocationOps location;
    NokiaHalHostOps host;
} NokiaHalDevice;

/* Pure C11 lock-free keypad ring-buffer helpers (hardware-agnostic) */
void nokia_hal_key_queue_init(NokiaHalKeyQueue* q);
bool nokia_hal_key_queue_push(NokiaHalKeyQueue* q, NokiaKeyCode code, bool pressed, uint64_t ts_ms);
bool nokia_hal_key_queue_pop(NokiaHalKeyQueue* q, NokiaHalKeyEvent* out_event);

/* Platform factory (implemented by hal/android or hal/linux) */
NokiaHalDevice nokia_hal_create_platform_device(void);

#ifdef __cplusplus
}
#endif

#endif /* NOKIA_HAL_H */
