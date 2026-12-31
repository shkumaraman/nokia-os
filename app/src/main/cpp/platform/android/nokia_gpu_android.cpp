#include "../../hal/nokia_gpu_hal.h"

#include <EGL/egl.h>
#include <GLES3/gl3.h>

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>

#ifndef EGL_OPENGL_ES3_BIT
#define EGL_OPENGL_ES3_BIT 0x0040
#endif

namespace {

struct AndroidGpuCtx {
    EGLDisplay display = EGL_NO_DISPLAY;
    EGLConfig config = nullptr;
    EGLContext context = EGL_NO_CONTEXT;
    EGLSurface surface = EGL_NO_SURFACE;
    int32_t width = 0;
    int32_t height = 0;
    std::string renderer;
    std::string version;
    std::string lastError;
    std::vector<uint32_t> flipScratch;

    void setError(const std::string& msg) {
        if (msg.rfind("GPU ERROR:", 0) == 0) {
            lastError = msg;
        } else {
            lastError = "GPU ERROR: " + msg;
        }
    }

    void copyErr(char* errBuf, size_t errCap, const std::string& msg) {
        setError(msg);
        if (errBuf && errCap > 0) {
            std::snprintf(errBuf, errCap, "%s", lastError.c_str());
        }
    }

    bool ensureDisplayConfig() {
        if (display == EGL_NO_DISPLAY) {
            display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
            if (display == EGL_NO_DISPLAY) {
                setError("EGL display unavailable");
                return false;
            }
            EGLint major = 0, minor = 0;
            if (!eglInitialize(display, &major, &minor)) {
                setError("eglInitialize failed");
                display = EGL_NO_DISPLAY;
                return false;
            }
        }
        if (!config) {
            const EGLint attribs[] = {
                EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
                EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL_RED_SIZE, 8,
                EGL_GREEN_SIZE, 8,
                EGL_BLUE_SIZE, 8,
                EGL_ALPHA_SIZE, 8,
                EGL_DEPTH_SIZE, 16,
                EGL_NONE
            };
            EGLint numConfigs = 0;
            if (!eglChooseConfig(display, attribs, &config, 1, &numConfigs) || numConfigs <= 0) {
                setError("No OpenGL ES 3.0 EGL config available");
                config = nullptr;
                return false;
            }
        }
        return true;
    }
};

AndroidGpuCtx* asCtx(void* raw) {
    return static_cast<AndroidGpuCtx*>(raw);
}

bool gpu_is_hardware_available(void* raw) {
    auto* c = asCtx(raw);
    if (!c) return false;
    if (c->context != EGL_NO_CONTEXT && c->surface != EGL_NO_SURFACE) return true;
    return c->ensureDisplayConfig();
}

const char* gpu_get_backend_name(void*) {
    return "android-egl-gles3";
}

const char* gpu_get_last_error(void* raw) {
    auto* c = asCtx(raw);
    return c ? c->lastError.c_str() : "GPU ERROR: null GPU context";
}

void gpu_destroy_context(void* raw) {
    auto* c = asCtx(raw);
    if (!c) return;
    if (c->display != EGL_NO_DISPLAY) {
        eglMakeCurrent(c->display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (c->surface != EGL_NO_SURFACE) {
            eglDestroySurface(c->display, c->surface);
            c->surface = EGL_NO_SURFACE;
        }
        if (c->context != EGL_NO_CONTEXT) {
            eglDestroyContext(c->display, c->context);
            c->context = EGL_NO_CONTEXT;
        }
    }
    c->width = 0;
    c->height = 0;
    c->renderer.clear();
    c->version.clear();
    c->flipScratch.clear();
}

NokiaGpuStatus gpu_make_current(void* raw) {
    auto* c = asCtx(raw);
    if (!c || c->display == EGL_NO_DISPLAY || c->context == EGL_NO_CONTEXT || c->surface == EGL_NO_SURFACE) {
        if (c) c->setError("No active EGL ES 3.0 context");
        return NOKIA_GPU_ERR_NO_CONTEXT;
    }
    if (eglGetCurrentContext() == c->context && eglGetCurrentSurface(EGL_DRAW) == c->surface) {
        return NOKIA_GPU_OK;
    }
    if (!eglMakeCurrent(c->display, c->surface, c->surface, c->context)) {
        c->setError("eglMakeCurrent failed");
        return NOKIA_GPU_ERR_DRIVER;
    }
    return NOKIA_GPU_OK;
}

NokiaGpuStatus gpu_create_context(void* raw, int32_t width, int32_t height) {
    auto* c = asCtx(raw);
    if (!c || width <= 0 || height <= 0) return NOKIA_GPU_ERR_INVALID_ARG;
    gpu_destroy_context(c);
    if (!c->ensureDisplayConfig()) return NOKIA_GPU_ERR_UNAVAILABLE;

    const EGLint ctxAttribs[] = {
        EGL_CONTEXT_CLIENT_VERSION, 3,
        EGL_NONE
    };
    c->context = eglCreateContext(c->display, c->config, EGL_NO_CONTEXT, ctxAttribs);
    if (c->context == EGL_NO_CONTEXT) {
        c->setError("OpenGL ES 3.0 context creation failed");
        return NOKIA_GPU_ERR_UNAVAILABLE;
    }

    const EGLint surfAttribs[] = {
        EGL_WIDTH, width,
        EGL_HEIGHT, height,
        EGL_NONE
    };
    c->surface = eglCreatePbufferSurface(c->display, c->config, surfAttribs);
    if (c->surface == EGL_NO_SURFACE) {
        gpu_destroy_context(c);
        c->setError("EGL pbuffer surface creation failed");
        return NOKIA_GPU_ERR_DRIVER;
    }

    if (!eglMakeCurrent(c->display, c->surface, c->surface, c->context)) {
        gpu_destroy_context(c);
        c->setError("eglMakeCurrent failed after context creation");
        return NOKIA_GPU_ERR_DRIVER;
    }

    const char* ver = reinterpret_cast<const char*>(glGetString(GL_VERSION));
    const char* ren = reinterpret_cast<const char*>(glGetString(GL_RENDERER));
    c->version = ver ? ver : "";
    c->renderer = ren ? ren : "";
    if (c->version.find("OpenGL ES 3.") == std::string::npos) {
        const std::string got = c->version.empty() ? "unknown" : c->version;
        gpu_destroy_context(c);
        c->setError("Device does not support OpenGL ES 3.0 (got: " + got + ")");
        return NOKIA_GPU_ERR_UNAVAILABLE;
    }

    c->width = width;
    c->height = height;
    c->lastError.clear();
    glViewport(0, 0, width, height);
    return NOKIA_GPU_OK;
}

NokiaGpuStatus gpu_resize_surface(void* raw, int32_t width, int32_t height) {
    auto* c = asCtx(raw);
    if (!c || c->display == EGL_NO_DISPLAY || c->context == EGL_NO_CONTEXT) return NOKIA_GPU_ERR_NO_CONTEXT;
    if (width <= 0 || height <= 0) return NOKIA_GPU_ERR_INVALID_ARG;
    const EGLint surfAttribs[] = {
        EGL_WIDTH, width,
        EGL_HEIGHT, height,
        EGL_NONE
    };
    EGLSurface nextSurf = eglCreatePbufferSurface(c->display, c->config, surfAttribs);
    if (nextSurf == EGL_NO_SURFACE) {
        c->setError("Failed to resize EGL pbuffer surface");
        return NOKIA_GPU_ERR_DRIVER;
    }
    if (!eglMakeCurrent(c->display, nextSurf, nextSurf, c->context)) {
        eglDestroySurface(c->display, nextSurf);
        c->setError("Failed to bind resized EGL surface");
        return NOKIA_GPU_ERR_DRIVER;
    }
    if (c->surface != EGL_NO_SURFACE) {
        eglDestroySurface(c->display, c->surface);
    }
    c->surface = nextSurf;
    c->width = width;
    c->height = height;
    glViewport(0, 0, width, height);
    return NOKIA_GPU_OK;
}

const char* gpu_get_renderer_string(void* raw) {
    auto* c = asCtx(raw);
    return c ? c->renderer.c_str() : "";
}

const char* gpu_get_version_string(void* raw) {
    auto* c = asCtx(raw);
    return c ? c->version.c_str() : "";
}

void gpu_viewport(void*, int32_t x, int32_t y, int32_t w, int32_t h) {
    glViewport(x, y, w, h);
}

void gpu_clear_color(void*, float r, float g, float b, float a) {
    glClearColor(r, g, b, a);
}

void gpu_clear(void*, uint32_t mask) {
    glClear(static_cast<GLbitfield>(mask));
}

void gpu_set_cap(void*, uint32_t cap, bool enabled) {
    if (enabled) glEnable(static_cast<GLenum>(cap));
    else glDisable(static_cast<GLenum>(cap));
}

void gpu_blend_func(void*, uint32_t src, uint32_t dst) {
    glBlendFunc(static_cast<GLenum>(src), static_cast<GLenum>(dst));
}

uint32_t gpu_create_shader(void* raw, uint32_t type, const char* source, char* errBuf, size_t errCap) {
    auto* c = asCtx(raw);
    const GLuint shader = glCreateShader(static_cast<GLenum>(type));
    if (shader == 0) {
        if (c) c->copyErr(errBuf, errCap, "glCreateShader returned 0");
        return 0;
    }
    glShaderSource(shader, 1, &source, nullptr);
    glCompileShader(shader);
    GLint compiled = GL_FALSE;
    glGetShaderiv(shader, GL_COMPILE_STATUS, &compiled);
    if (!compiled) {
        GLint logLen = 0;
        glGetShaderiv(shader, GL_INFO_LOG_LENGTH, &logLen);
        std::string log(static_cast<size_t>(std::max(logLen, 1)), '\0');
        glGetShaderInfoLog(shader, logLen, nullptr, log.data());
        glDeleteShader(shader);
        if (c) c->copyErr(errBuf, errCap, std::string("Shader compile failed: ") + log.c_str());
        return 0;
    }
    return static_cast<uint32_t>(shader);
}

void gpu_delete_shader(void*, uint32_t shaderId) {
    glDeleteShader(static_cast<GLuint>(shaderId));
}

uint32_t gpu_create_program(void* raw, uint32_t vert, uint32_t frag, char* errBuf, size_t errCap) {
    auto* c = asCtx(raw);
    const GLuint prog = glCreateProgram();
    if (prog == 0) {
        if (c) c->copyErr(errBuf, errCap, "glCreateProgram returned 0");
        return 0;
    }
    glAttachShader(prog, static_cast<GLuint>(vert));
    glAttachShader(prog, static_cast<GLuint>(frag));
    glLinkProgram(prog);
    GLint linked = GL_FALSE;
    glGetProgramiv(prog, GL_LINK_STATUS, &linked);
    if (!linked) {
        GLint logLen = 0;
        glGetProgramiv(prog, GL_INFO_LOG_LENGTH, &logLen);
        std::string log(static_cast<size_t>(std::max(logLen, 1)), '\0');
        glGetProgramInfoLog(prog, logLen, nullptr, log.data());
        glDeleteProgram(prog);
        if (c) c->copyErr(errBuf, errCap, std::string("Program link failed: ") + log.c_str());
        return 0;
    }
    return static_cast<uint32_t>(prog);
}

void gpu_delete_program(void*, uint32_t prog) {
    glDeleteProgram(static_cast<GLuint>(prog));
}

void gpu_use_program(void*, uint32_t prog) {
    glUseProgram(static_cast<GLuint>(prog));
}

int32_t gpu_get_uniform_location(void*, uint32_t prog, const char* name) {
    return static_cast<int32_t>(glGetUniformLocation(static_cast<GLuint>(prog), name));
}

void gpu_uniform_1i(void*, int32_t loc, int32_t v0) { glUniform1i(loc, v0); }
void gpu_uniform_1f(void*, int32_t loc, float v0) { glUniform1f(loc, v0); }
void gpu_uniform_2f(void*, int32_t loc, float v0, float v1) { glUniform2f(loc, v0, v1); }
void gpu_uniform_3f(void*, int32_t loc, float v0, float v1, float v2) { glUniform3f(loc, v0, v1, v2); }
void gpu_uniform_4f(void*, int32_t loc, float v0, float v1, float v2, float v3) { glUniform4f(loc, v0, v1, v2, v3); }
void gpu_uniform_mat4(void*, int32_t loc, bool transpose, const float* vals) {
    glUniformMatrix4fv(loc, 1, transpose ? GL_TRUE : GL_FALSE, vals);
}

uint32_t gpu_create_buffer(void*) {
    GLuint id = 0;
    glGenBuffers(1, &id);
    return static_cast<uint32_t>(id);
}

void gpu_bind_buffer(void*, uint32_t target, uint32_t id) {
    glBindBuffer(static_cast<GLenum>(target), static_cast<GLuint>(id));
}

void gpu_buffer_data(void*, uint32_t target, const void* data, size_t size, uint32_t usage) {
    glBufferData(static_cast<GLenum>(target), static_cast<GLsizeiptr>(size), data, static_cast<GLenum>(usage));
}

void gpu_delete_buffer(void*, uint32_t id) {
    const GLuint gid = static_cast<GLuint>(id);
    glDeleteBuffers(1, &gid);
}

uint32_t gpu_create_vao(void*) {
    GLuint id = 0;
    glGenVertexArrays(1, &id);
    return static_cast<uint32_t>(id);
}

void gpu_bind_vao(void*, uint32_t id) {
    glBindVertexArray(static_cast<GLuint>(id));
}

void gpu_delete_vao(void*, uint32_t id) {
    const GLuint gid = static_cast<GLuint>(id);
    glDeleteVertexArrays(1, &gid);
}

void gpu_vertex_attrib_pointer(
    void*,
    uint32_t index,
    int32_t size,
    uint32_t type,
    bool normalized,
    int32_t stride,
    size_t offset
) {
    glVertexAttribPointer(
        static_cast<GLuint>(index),
        static_cast<GLint>(size),
        static_cast<GLenum>(type),
        normalized ? GL_TRUE : GL_FALSE,
        static_cast<GLsizei>(stride),
        reinterpret_cast<const void*>(offset)
    );
}

void gpu_enable_vertex_attrib_array(void*, uint32_t index, bool enabled) {
    if (enabled) glEnableVertexAttribArray(static_cast<GLuint>(index));
    else glDisableVertexAttribArray(static_cast<GLuint>(index));
}

uint32_t gpu_create_texture(void*) {
    GLuint id = 0;
    glGenTextures(1, &id);
    return static_cast<uint32_t>(id);
}

void gpu_bind_texture(void*, uint32_t unit, uint32_t id) {
    if (unit >= 32u) return;
    glActiveTexture(GL_TEXTURE0 + unit);
    glBindTexture(GL_TEXTURE_2D, static_cast<GLuint>(id));
}

void gpu_texture_image_2d_rgba(void*, int32_t w, int32_t h, const uint32_t* pixels, bool linear) {
    const GLint filter = linear ? GL_LINEAR : GL_NEAREST;
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
}

void gpu_delete_texture(void*, uint32_t id) {
    const GLuint gid = static_cast<GLuint>(id);
    glDeleteTextures(1, &gid);
}

void gpu_draw_arrays(void*, uint32_t mode, int32_t first, int32_t count) {
    glDrawArrays(static_cast<GLenum>(mode), static_cast<GLint>(first), static_cast<GLsizei>(count));
}

void gpu_draw_elements(void*, uint32_t mode, int32_t count, uint32_t type, size_t offset) {
    glDrawElements(static_cast<GLenum>(mode), static_cast<GLsizei>(count), static_cast<GLenum>(type), reinterpret_cast<const void*>(offset));
}

NokiaGpuStatus gpu_read_rgba(void* raw, uint32_t* outRgba, int32_t w, int32_t h) {
    auto* c = asCtx(raw);
    if (!c || !outRgba || w <= 0 || h <= 0) return NOKIA_GPU_ERR_INVALID_ARG;
    if (c->context == EGL_NO_CONTEXT || c->surface == EGL_NO_SURFACE) return NOKIA_GPU_ERR_NO_CONTEXT;
    if (w > c->width || h > c->height) return NOKIA_GPU_ERR_INVALID_ARG;
    const size_t total = static_cast<size_t>(w) * static_cast<size_t>(h);
    c->flipScratch.resize(total);
    glFinish();
    while (glGetError() != GL_NO_ERROR) {}
    glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, c->flipScratch.data());
    const GLenum err = glGetError();
    if (err != GL_NO_ERROR) {
        char buf[64] = {};
        std::snprintf(buf, sizeof(buf), "glReadPixels failed (0x%x)", static_cast<unsigned>(err));
        c->setError(buf);
        return NOKIA_GPU_ERR_DRIVER;
    }
    /* Flip GL bottom-up rows into top-down order expected by NokiaFramebufferRenderer. */
    for (int32_t y = 0; y < h; ++y) {
        const uint32_t* srcRow = c->flipScratch.data() + static_cast<size_t>(h - 1 - y) * static_cast<size_t>(w);
        uint32_t* dstRow = outRgba + static_cast<size_t>(y) * static_cast<size_t>(w);
        std::memcpy(dstRow, srcRow, static_cast<size_t>(w) * sizeof(uint32_t));
    }
    return NOKIA_GPU_OK;
}

} // namespace

extern "C" {

NokiaHalGpuOps nokia_hal_create_gpu_ops(void) {
    NokiaHalGpuOps ops{};
    ops.ctx = new AndroidGpuCtx();
    ops.is_hardware_available = gpu_is_hardware_available;
    ops.get_backend_name = gpu_get_backend_name;
    ops.get_last_error = gpu_get_last_error;
    ops.create_context = gpu_create_context;
    ops.destroy_context = gpu_destroy_context;
    ops.resize_surface = gpu_resize_surface;
    ops.make_current = gpu_make_current;
    ops.get_renderer_string = gpu_get_renderer_string;
    ops.get_version_string = gpu_get_version_string;
    ops.viewport = gpu_viewport;
    ops.clear_color = gpu_clear_color;
    ops.clear = gpu_clear;
    ops.set_cap = gpu_set_cap;
    ops.blend_func = gpu_blend_func;
    ops.create_shader = gpu_create_shader;
    ops.delete_shader = gpu_delete_shader;
    ops.create_program = gpu_create_program;
    ops.delete_program = gpu_delete_program;
    ops.use_program = gpu_use_program;
    ops.get_uniform_location = gpu_get_uniform_location;
    ops.uniform_1i = gpu_uniform_1i;
    ops.uniform_1f = gpu_uniform_1f;
    ops.uniform_2f = gpu_uniform_2f;
    ops.uniform_3f = gpu_uniform_3f;
    ops.uniform_4f = gpu_uniform_4f;
    ops.uniform_mat4 = gpu_uniform_mat4;
    ops.create_buffer = gpu_create_buffer;
    ops.bind_buffer = gpu_bind_buffer;
    ops.buffer_data = gpu_buffer_data;
    ops.delete_buffer = gpu_delete_buffer;
    ops.create_vertex_array = gpu_create_vao;
    ops.bind_vertex_array = gpu_bind_vao;
    ops.delete_vertex_array = gpu_delete_vao;
    ops.vertex_attrib_pointer = gpu_vertex_attrib_pointer;
    ops.enable_vertex_attrib_array = gpu_enable_vertex_attrib_array;
    ops.create_texture = gpu_create_texture;
    ops.bind_texture = gpu_bind_texture;
    ops.texture_image_2d_rgba = gpu_texture_image_2d_rgba;
    ops.delete_texture = gpu_delete_texture;
    ops.draw_arrays = gpu_draw_arrays;
    ops.draw_elements = gpu_draw_elements;
    ops.read_rgba = gpu_read_rgba;
    return ops;
}

void nokia_hal_destroy_gpu_ops(NokiaHalGpuOps* ops) {
    if (!ops || !ops->ctx) return;
    auto* c = asCtx(ops->ctx);
    gpu_destroy_context(ops->ctx);
    if (c->display != EGL_NO_DISPLAY) {
        eglTerminate(c->display);
        c->display = EGL_NO_DISPLAY;
    }
    delete c;
    ops->ctx = nullptr;
}

} // extern "C"
