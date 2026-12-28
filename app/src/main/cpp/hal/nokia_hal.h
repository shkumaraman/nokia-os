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

/* 3. Audio hardware interface */
typedef struct NokiaHalAudioOps {
    void (*beep)(void* ctx, uint32_t freq_hz, uint32_t duration_ms);
    void (*set_volume)(void* ctx, uint8_t percent);
    void (*stop)(void* ctx);
} NokiaHalAudioOps;

/* 4. Storage hardware interface */
typedef struct NokiaHalStorageOps {
    bool (*exists)(void* ctx, const char* rel_path);
    int32_t (*read_bytes)(void* ctx, const char* rel_path, uint8_t* out_buf, size_t max_len);
    bool (*write_bytes)(void* ctx, const char* rel_path, const uint8_t* data, size_t len);
    bool (*remove_file)(void* ctx, const char* rel_path);
    uint64_t (*available_bytes)(void* ctx);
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
} NokiaHalDevice;

/* Pure C11 lock-free keypad ring-buffer helpers (hardware-agnostic) */
void nokia_hal_key_queue_init(NokiaHalKeyQueue* q);
bool nokia_hal_key_queue_push(NokiaHalKeyQueue* q, NokiaKeyCode code, bool pressed, uint64_t ts_ms);
bool nokia_hal_key_queue_pop(NokiaHalKeyQueue* q, NokiaHalKeyEvent* out_event);

/* Platform factory (implemented by platform/android or platform/linux) */
NokiaHalDevice nokia_hal_create_platform_device(void);

#ifdef __cplusplus
}
#endif

#endif /* NOKIA_HAL_H */
