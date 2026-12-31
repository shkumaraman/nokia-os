#ifndef NOKIA_GPU_HAL_H
#define NOKIA_GPU_HAL_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* ============================================================================
 * Pure C17 GPU Hardware Abstraction Layer (OpenGL ES 3.0 Backend Contract)
 * Zero Android/JNI/Linux-UI dependencies.
 * Implemented by:
 *   - platform/android/nokia_gpu_android.cpp (NDK EGL + GLESv3)
 *   - platform/linux/nokia_gpu_linux.cpp     (Linux DRM/GBM/Mesa EGL + GLESv3)
 * On GPU-less hardware, drivers report is_hardware_available() == false and an
 * explicit "GPU ERROR: ..." message (no silent software/Kotlin fallback).
 * ============================================================================ */

typedef enum NokiaGpuStatus {
    NOKIA_GPU_OK = 0,
    NOKIA_GPU_ERR_UNAVAILABLE = 1,
    NOKIA_GPU_ERR_NO_CONTEXT = 2,
    NOKIA_GPU_ERR_INVALID_ARG = 3,
    NOKIA_GPU_ERR_COMPILE = 4,
    NOKIA_GPU_ERR_LINK = 5,
    NOKIA_GPU_ERR_DRIVER = 6
} NokiaGpuStatus;

typedef enum NokiaGpuShaderType {
    NOKIA_GPU_SHADER_VERTEX = 0x8B31,
    NOKIA_GPU_SHADER_FRAGMENT = 0x8B30
} NokiaGpuShaderType;

typedef enum NokiaGpuBufferTarget {
    NOKIA_GPU_ARRAY_BUFFER = 0x8892,
    NOKIA_GPU_ELEMENT_ARRAY_BUFFER = 0x8893
} NokiaGpuBufferTarget;

typedef enum NokiaGpuBufferUsage {
    NOKIA_GPU_STATIC_DRAW = 0x88E4,
    NOKIA_GPU_DYNAMIC_DRAW = 0x88E8,
    NOKIA_GPU_STREAM_DRAW = 0x88E0
} NokiaGpuBufferUsage;

typedef enum NokiaGpuCap {
    NOKIA_GPU_CAP_DEPTH_TEST = 0x0B71,
    NOKIA_GPU_CAP_BLEND = 0x0BE2,
    NOKIA_GPU_CAP_CULL_FACE = 0x0B44
} NokiaGpuCap;

typedef enum NokiaGpuClearMask {
    NOKIA_GPU_COLOR_BUFFER_BIT = 0x00004000,
    NOKIA_GPU_DEPTH_BUFFER_BIT = 0x00000100,
    NOKIA_GPU_STENCIL_BUFFER_BIT = 0x00000400
} NokiaGpuClearMask;

typedef enum NokiaGpuPrimitive {
    NOKIA_GPU_POINTS = 0x0000,
    NOKIA_GPU_LINES = 0x0001,
    NOKIA_GPU_LINE_STRIP = 0x0003,
    NOKIA_GPU_TRIANGLES = 0x0004,
    NOKIA_GPU_TRIANGLE_STRIP = 0x0005,
    NOKIA_GPU_TRIANGLE_FAN = 0x0006
} NokiaGpuPrimitive;

typedef enum NokiaGpuDataType {
    NOKIA_GPU_BYTE = 0x1400,
    NOKIA_GPU_UNSIGNED_BYTE = 0x1401,
    NOKIA_GPU_SHORT = 0x1402,
    NOKIA_GPU_UNSIGNED_SHORT = 0x1403,
    NOKIA_GPU_INT = 0x1404,
    NOKIA_GPU_UNSIGNED_INT = 0x1405,
    NOKIA_GPU_FLOAT = 0x1406
} NokiaGpuDataType;

typedef struct NokiaHalGpuOps {
    void* ctx;

    bool (*is_hardware_available)(void* ctx);
    const char* (*get_backend_name)(void* ctx);
    const char* (*get_last_error)(void* ctx);

    NokiaGpuStatus (*create_context)(void* ctx, int32_t width, int32_t height);
    void (*destroy_context)(void* ctx);
    NokiaGpuStatus (*resize_surface)(void* ctx, int32_t width, int32_t height);
    NokiaGpuStatus (*make_current)(void* ctx);

    const char* (*get_renderer_string)(void* ctx);
    const char* (*get_version_string)(void* ctx);

    void (*viewport)(void* ctx, int32_t x, int32_t y, int32_t width, int32_t height);
    void (*clear_color)(void* ctx, float r, float g, float b, float a);
    void (*clear)(void* ctx, uint32_t mask);
    void (*set_cap)(void* ctx, uint32_t cap, bool enabled);
    void (*blend_func)(void* ctx, uint32_t src_factor, uint32_t dst_factor);

    uint32_t (*create_shader)(void* ctx, uint32_t shader_type, const char* source, char* err_buf, size_t err_cap);
    void (*delete_shader)(void* ctx, uint32_t shader_id);

    uint32_t (*create_program)(void* ctx, uint32_t vert_shader, uint32_t frag_shader, char* err_buf, size_t err_cap);
    void (*delete_program)(void* ctx, uint32_t program_id);
    void (*use_program)(void* ctx, uint32_t program_id);
    int32_t (*get_uniform_location)(void* ctx, uint32_t program_id, const char* name);

    void (*uniform_1i)(void* ctx, int32_t location, int32_t v0);
    void (*uniform_1f)(void* ctx, int32_t location, float v0);
    void (*uniform_2f)(void* ctx, int32_t location, float v0, float v1);
    void (*uniform_3f)(void* ctx, int32_t location, float v0, float v1, float v2);
    void (*uniform_4f)(void* ctx, int32_t location, float v0, float v1, float v2, float v3);
    void (*uniform_mat4)(void* ctx, int32_t location, bool transpose, const float* values16);

    uint32_t (*create_buffer)(void* ctx);
    void (*bind_buffer)(void* ctx, uint32_t target, uint32_t buffer_id);
    void (*buffer_data)(void* ctx, uint32_t target, const void* data, size_t byte_size, uint32_t usage);
    void (*delete_buffer)(void* ctx, uint32_t buffer_id);

    uint32_t (*create_vertex_array)(void* ctx);
    void (*bind_vertex_array)(void* ctx, uint32_t vao_id);
    void (*delete_vertex_array)(void* ctx, uint32_t vao_id);
    void (*vertex_attrib_pointer)(
        void* ctx,
        uint32_t index,
        int32_t size,
        uint32_t type,
        bool normalized,
        int32_t stride_bytes,
        size_t offset_bytes
    );
    void (*enable_vertex_attrib_array)(void* ctx, uint32_t index, bool enabled);

    uint32_t (*create_texture)(void* ctx);
    void (*bind_texture)(void* ctx, uint32_t unit_index, uint32_t texture_id);
    void (*texture_image_2d_rgba)(
        void* ctx,
        int32_t width,
        int32_t height,
        const uint32_t* rgba_pixels,
        bool linear_filter
    );
    void (*delete_texture)(void* ctx, uint32_t texture_id);

    void (*draw_arrays)(void* ctx, uint32_t mode, int32_t first, int32_t count);
    void (*draw_elements)(void* ctx, uint32_t mode, int32_t count, uint32_t index_type, size_t offset_bytes);

    /* Reads top-down RGBA8888 pixels from the active offscreen GLES3 surface. */
    NokiaGpuStatus (*read_rgba)(void* ctx, uint32_t* out_rgba, int32_t width, int32_t height);
} NokiaHalGpuOps;

/* Platform factory implemented by platform/android or platform/linux. */
NokiaHalGpuOps nokia_hal_create_gpu_ops(void);
void nokia_hal_destroy_gpu_ops(NokiaHalGpuOps* ops);

#ifdef __cplusplus
}
#endif

#endif /* NOKIA_GPU_HAL_H */
