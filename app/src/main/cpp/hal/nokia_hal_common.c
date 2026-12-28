#include "nokia_hal.h"

void nokia_hal_key_queue_init(NokiaHalKeyQueue* q) {
    if (!q) return;
    q->head = 0;
    q->tail = 0;
    q->count = 0;
}

bool nokia_hal_key_queue_push(NokiaHalKeyQueue* q, NokiaKeyCode code, bool pressed, uint64_t ts_ms) {
    if (!q) return false;
    if (q->count >= NOKIA_HAL_KEY_QUEUE_CAP) {
        q->head = (q->head + 1) % NOKIA_HAL_KEY_QUEUE_CAP;
        q->count--;
    }
    q->items[q->tail].code = code;
    q->items[q->tail].pressed = pressed;
    q->items[q->tail].timestamp_ms = ts_ms;
    q->tail = (q->tail + 1) % NOKIA_HAL_KEY_QUEUE_CAP;
    q->count++;
    return true;
}

bool nokia_hal_key_queue_pop(NokiaHalKeyQueue* q, NokiaHalKeyEvent* out_event) {
    if (!q || !out_event || q->count == 0) return false;
    *out_event = q->items[q->head];
    q->head = (q->head + 1) % NOKIA_HAL_KEY_QUEUE_CAP;
    q->count--;
    return true;
}
