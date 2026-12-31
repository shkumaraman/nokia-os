#include "../../hal/nokia_gpu_hal.h"

#include <cstring>
#include <string>

#ifdef NOKIA_HAS_LINUX_GLES3
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <algorithm>
#include <cstdio>
#include <vector>
#endif

namespace {

#ifdef NOKIA_HAS_LINUX_GLES3

struct LinuxGpuCtx {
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
        lastError = (msg.rfind("GPU ERROR:", 0) == 0) ? msg : ("GPU ERROR: " + msg);
    }

    bool ensureDisplayConfig() {
        if (display == EGL_NO_DISPLAY) {
            display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
            if (display == EGL_NO_DISPLAY) {
                setError("Linux EGL display unavailable");
                return false;
            }
            EGLint major = 0, minor = 0;
            if (!eglInitialize(display, &major, &minor)) {
                setError("eglInitialize failed on Linux");
                display = EGL_NO_DISPLAY;
                return false;
            }
        }
        if (!config) {
            const EGLint attribs[] = {
                EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
                EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
                EGL_DEPTH_SIZE, 16,
                EGL_NONE
            };
            EGLint n = 0;
            if (!eglChooseConfig(display, attribs, &config, 1, &n) || n <= 0) {
                setError("No OpenGL ES 3.0 EGL config found on Linux");
                config = nullptr;
                return false;
            }
        }
        return true;
    }
};

LinuxGpuCtx* asCtx(void* raw) { return static_cast<LinuxGpuCtx*>(raw); }

bool linux_avail(void* raw) {
    auto* c = asCtx(raw);
    if (!c) return false;
    return (c->context != EGL_NO_CONTEXT) || c->ensureDisplayConfig();
}
const char* linux_name(void*) { return "linux-mesa-egl-gles3"; }
const char* linux_err(void* raw) { auto* c = asCtx(raw); return c ? c->lastError.c_str() : "GPU ERROR: null ctx"; }

void linux_destroy(void* raw) {
    auto* c = asCtx(raw);
    if (!c) return;
    if (c->display != EGL_NO_DISPLAY) {
        eglMakeCurrent(c->display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (c->surface != EGL_NO_SURFACE) eglDestroySurface(c->display, c->surface);
        if (c->context != EGL_NO_CONTEXT) eglDestroyContext(c->display, c->context);
    }
    c->surface = EGL_NO_SURFACE;
    c->context = EGL_NO_CONTEXT;
    c->width = 0;
    c->height = 0;
    c->renderer.clear();
    c->version.clear();
    c->flipScratch.clear();
}

NokiaGpuStatus linux_create(void* raw, int32_t w, int32_t h) {
    auto* c = asCtx(raw);
    if (!c || w <= 0 || h <= 0) return NOKIA_GPU_ERR_INVALID_ARG;
    linux_destroy(c);
    if (!c->ensureDisplayConfig()) return NOKIA_GPU_ERR_UNAVAILABLE;
    const EGLint ctxAttribs[] = { EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE };
    c->context = eglCreateContext(c->display, c->config, EGL_NO_CONTEXT, ctxAttribs);
    if (c->context == EGL_NO_CONTEXT) {
        c->setError("Linux GLES 3.0 context creation failed");
        return NOKIA_GPU_ERR_UNAVAILABLE;
    }
    const EGLint surfAttribs[] = { EGL_WIDTH, w, EGL_HEIGHT, h, EGL_NONE };
    c->surface = eglCreatePbufferSurface(c->display, c->config, surfAttribs);
    if (c->surface == EGL_NO_SURFACE || !eglMakeCurrent(c->display, c->surface, c->surface, c->context)) {
        linux_destroy(c);
        c->setError("Linux EGL surface creation failed");
        return NOKIA_GPU_ERR_DRIVER;
    }
    const char* ver = reinterpret_cast<const char*>(glGetString(GL_VERSION));
    const char* ren = reinterpret_cast<const char*>(glGetString(GL_RENDERER));
    c->version = ver ? ver : "";
    c->renderer = ren ? ren : "";
    if (c->version.find("OpenGL ES 3.") == std::string::npos) {
        linux_destroy(c);
        c->setError("Linux GPU driver does not support OpenGL ES 3.0");
        return NOKIA_GPU_ERR_UNAVAILABLE;
    }
    c->width = w;
    c->height = h;
    c->lastError.clear();
    return NOKIA_GPU_OK;
}

NokiaGpuStatus linux_make_current(void* raw) {
    auto* c = asCtx(raw);
    if (!c || c->context == EGL_NO_CONTEXT) return NOKIA_GPU_ERR_NO_CONTEXT;
    return eglMakeCurrent(c->display, c->surface, c->surface, c->context) ? NOKIA_GPU_OK : NOKIA_GPU_ERR_DRIVER;
}

NokiaGpuStatus linux_resize(void* raw, int32_t w, int32_t h) {
    auto* c = asCtx(raw);
    if (!c || c->display == EGL_NO_DISPLAY || c->context == EGL_NO_CONTEXT) return NOKIA_GPU_ERR_NO_CONTEXT;
    if (w <= 0 || h <= 0) return NOKIA_GPU_ERR_INVALID_ARG;
    const EGLint surfAttribs[] = { EGL_WIDTH, w, EGL_HEIGHT, h, EGL_NONE };
    EGLSurface nextSurf = eglCreatePbufferSurface(c->display, c->config, surfAttribs);
    if (nextSurf == EGL_NO_SURFACE) {
        c->setError("Failed to resize Linux EGL pbuffer surface");
        return NOKIA_GPU_ERR_DRIVER;
    }
    if (!eglMakeCurrent(c->display, nextSurf, nextSurf, c->context)) {
        eglDestroySurface(c->display, nextSurf);
        c->setError("Failed to bind resized Linux EGL surface");
        return NOKIA_GPU_ERR_DRIVER;
    }
    if (c->surface != EGL_NO_SURFACE) {
        eglDestroySurface(c->display, c->surface);
    }
    c->surface = nextSurf;
    c->width = w;
    c->height = h;
    glViewport(0, 0, w, h);
    return NOKIA_GPU_OK;
}

const char* linux_renderer(void* raw) { auto* c = asCtx(raw); return c ? c->renderer.c_str() : ""; }
const char* linux_version(void* raw) { auto* c = asCtx(raw); return c ? c->version.c_str() : ""; }
void linux_viewport(void*, int32_t x, int32_t y, int32_t w, int32_t h) { glViewport(x, y, w, h); }
void linux_clear_color(void*, float r, float g, float b, float a) { glClearColor(r, g, b, a); }
void linux_clear(void*, uint32_t mask) { glClear(static_cast<GLbitfield>(mask)); }
void linux_set_cap(void*, uint32_t cap, bool on) { if (on) glEnable(cap); else glDisable(cap); }
void linux_blend_func(void*, uint32_t s, uint32_t d) { glBlendFunc(s, d); }

uint32_t linux_create_shader(void* raw, uint32_t type, const char* src, char* errBuf, size_t errCap) {
    auto* c = asCtx(raw);
    GLuint sh = glCreateShader(type);
    if (!sh) return 0;
    glShaderSource(sh, 1, &src, nullptr);
    glCompileShader(sh);
    GLint ok = GL_FALSE;
    glGetShaderiv(sh, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        GLint n = 0; glGetShaderiv(sh, GL_INFO_LOG_LENGTH, &n);
        std::string log(static_cast<size_t>(std::max(n, 1)), '\0');
        glGetShaderInfoLog(sh, n, nullptr, log.data());
        glDeleteShader(sh);
        if (c) c->setError(std::string("Shader compile failed: ") + log.c_str());
        if (errBuf && errCap > 0) std::snprintf(errBuf, errCap, "%s", c ? c->lastError.c_str() : "GPU ERROR: shader compile failed");
        return 0;
    }
    return sh;
}
void linux_delete_shader(void*, uint32_t id) { glDeleteShader(id); }

uint32_t linux_create_program(void* raw, uint32_t v, uint32_t f, char* errBuf, size_t errCap) {
    auto* c = asCtx(raw);
    GLuint p = glCreateProgram();
    if (!p) return 0;
    glAttachShader(p, v); glAttachShader(p, f); glLinkProgram(p);
    GLint ok = GL_FALSE;
    glGetProgramiv(p, GL_LINK_STATUS, &ok);
    if (!ok) {
        GLint n = 0; glGetProgramiv(p, GL_INFO_LOG_LENGTH, &n);
        std::string log(static_cast<size_t>(std::max(n, 1)), '\0');
        glGetProgramInfoLog(p, n, nullptr, log.data());
        glDeleteProgram(p);
        if (c) c->setError(std::string("Program link failed: ") + log.c_str());
        if (errBuf && errCap > 0) std::snprintf(errBuf, errCap, "%s", c ? c->lastError.c_str() : "GPU ERROR: program link failed");
        return 0;
    }
    return p;
}
void linux_delete_program(void*, uint32_t id) { glDeleteProgram(id); }
void linux_use_program(void*, uint32_t id) { glUseProgram(id); }
int32_t linux_uniform_loc(void*, uint32_t p, const char* name) { return glGetUniformLocation(p, name); }
void linux_u1i(void*, int32_t l, int32_t v) { glUniform1i(l, v); }
void linux_u1f(void*, int32_t l, float v) { glUniform1f(l, v); }
void linux_u2f(void*, int32_t l, float a, float b) { glUniform2f(l, a, b); }
void linux_u3f(void*, int32_t l, float a, float b, float c) { glUniform3f(l, a, b, c); }
void linux_u4f(void*, int32_t l, float a, float b, float c, float d) { glUniform4f(l, a, b, c, d); }
void linux_um4(void*, int32_t l, bool t, const float* m) { glUniformMatrix4fv(l, 1, t ? GL_TRUE : GL_FALSE, m); }
uint32_t linux_gen_buf(void*) { GLuint b = 0; glGenBuffers(1, &b); return b; }
void linux_bind_buf(void*, uint32_t t, uint32_t b) { glBindBuffer(t, b); }
void linux_buf_data(void*, uint32_t t, const void* d, size_t n, uint32_t u) { glBufferData(t, static_cast<GLsizeiptr>(n), d, u); }
void linux_del_buf(void*, uint32_t b) { GLuint g = b; glDeleteBuffers(1, &g); }
uint32_t linux_gen_vao(void*) { GLuint v = 0; glGenVertexArrays(1, &v); return v; }
void linux_bind_vao(void*, uint32_t v) { glBindVertexArray(v); }
void linux_del_vao(void*, uint32_t v) { GLuint g = v; glDeleteVertexArrays(1, &g); }
void linux_attr_ptr(void*, uint32_t i, int32_t sz, uint32_t t, bool norm, int32_t st, size_t off) {
    glVertexAttribPointer(i, sz, t, norm ? GL_TRUE : GL_FALSE, st, reinterpret_cast<const void*>(off));
}
void linux_en_attr(void*, uint32_t i, bool en) { if (en) glEnableVertexAttribArray(i); else glDisableVertexAttribArray(i); }
uint32_t linux_gen_tex(void*) { GLuint t = 0; glGenTextures(1, &t); return t; }
void linux_bind_tex(void*, uint32_t u, uint32_t t) {
    if (u >= 32u) return;
    glActiveTexture(GL_TEXTURE0 + u);
    glBindTexture(GL_TEXTURE_2D, t);
}
void linux_tex_2d(void*, int32_t w, int32_t h, const uint32_t* px, bool lin) {
    const GLint f = lin ? GL_LINEAR : GL_NEAREST;
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, f);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, f);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, px);
}
void linux_del_tex(void*, uint32_t t) { GLuint g = t; glDeleteTextures(1, &g); }
void linux_draw_arr(void*, uint32_t m, int32_t f, int32_t c) { glDrawArrays(m, f, c); }
void linux_draw_el(void*, uint32_t m, int32_t c, uint32_t t, size_t off) { glDrawElements(m, c, t, reinterpret_cast<const void*>(off)); }
NokiaGpuStatus linux_read_rgba(void* raw, uint32_t* out, int32_t w, int32_t h) {
    auto* c = asCtx(raw);
    if (!c || !out || w <= 0 || h <= 0) return NOKIA_GPU_ERR_INVALID_ARG;
    if (c->context == EGL_NO_CONTEXT || c->surface == EGL_NO_SURFACE) return NOKIA_GPU_ERR_NO_CONTEXT;
    if (w > c->width || h > c->height) return NOKIA_GPU_ERR_INVALID_ARG;
    c->flipScratch.resize(static_cast<size_t>(w) * static_cast<size_t>(h));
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
    for (int32_t y = 0; y < h; ++y) {
        std::memcpy(
            out + static_cast<size_t>(y) * static_cast<size_t>(w),
            c->flipScratch.data() + static_cast<size_t>(h - 1 - y) * static_cast<size_t>(w),
            static_cast<size_t>(w) * sizeof(uint32_t)
        );
    }
    return NOKIA_GPU_OK;
}

#else

bool linux_no_gpu_avail(void*) { return false; }
const char* linux_no_gpu_name(void*) { return "linux-no-gles3"; }
const char* linux_no_gpu_err(void*) {
    return "GPU ERROR: No OpenGL ES 3.0 GPU driver linked (GPU-less Linux target — 2D CPU framebuffer active)";
}
NokiaGpuStatus linux_no_gpu_status(void*, int32_t, int32_t) { return NOKIA_GPU_ERR_UNAVAILABLE; }

#endif

} // namespace

extern "C" {

NokiaHalGpuOps nokia_hal_create_gpu_ops(void) {
    NokiaHalGpuOps ops{};
#ifdef NOKIA_HAS_LINUX_GLES3
    ops.ctx = new LinuxGpuCtx();
    ops.is_hardware_available = linux_avail;
    ops.get_backend_name = linux_name;
    ops.get_last_error = linux_err;
    ops.create_context = linux_create;
    ops.destroy_context = linux_destroy;
    ops.resize_surface = linux_resize;
    ops.make_current = linux_make_current;
    ops.get_renderer_string = linux_renderer;
    ops.get_version_string = linux_version;
    ops.viewport = linux_viewport;
    ops.clear_color = linux_clear_color;
    ops.clear = linux_clear;
    ops.set_cap = linux_set_cap;
    ops.blend_func = linux_blend_func;
    ops.create_shader = linux_create_shader;
    ops.delete_shader = linux_delete_shader;
    ops.create_program = linux_create_program;
    ops.delete_program = linux_delete_program;
    ops.use_program = linux_use_program;
    ops.get_uniform_location = linux_uniform_loc;
    ops.uniform_1i = linux_u1i;
    ops.uniform_1f = linux_u1f;
    ops.uniform_2f = linux_u2f;
    ops.uniform_3f = linux_u3f;
    ops.uniform_4f = linux_u4f;
    ops.uniform_mat4 = linux_um4;
    ops.create_buffer = linux_gen_buf;
    ops.bind_buffer = linux_bind_buf;
    ops.buffer_data = linux_buf_data;
    ops.delete_buffer = linux_del_buf;
    ops.create_vertex_array = linux_gen_vao;
    ops.bind_vertex_array = linux_bind_vao;
    ops.delete_vertex_array = linux_del_vao;
    ops.vertex_attrib_pointer = linux_attr_ptr;
    ops.enable_vertex_attrib_array = linux_en_attr;
    ops.create_texture = linux_gen_tex;
    ops.bind_texture = linux_bind_tex;
    ops.texture_image_2d_rgba = linux_tex_2d;
    ops.delete_texture = linux_del_tex;
    ops.draw_arrays = linux_draw_arr;
    ops.draw_elements = linux_draw_el;
    ops.read_rgba = linux_read_rgba;
#else
    ops.is_hardware_available = linux_no_gpu_avail;
    ops.get_backend_name = linux_no_gpu_name;
    ops.get_last_error = linux_no_gpu_err;
    ops.create_context = linux_no_gpu_status;
#endif
    return ops;
}

void nokia_hal_destroy_gpu_ops(NokiaHalGpuOps* ops) {
    if (!ops) return;
#ifdef NOKIA_HAS_LINUX_GLES3
    if (ops->ctx) {
        auto* c = asCtx(ops->ctx);
        linux_destroy(ops->ctx);
        if (c->display != EGL_NO_DISPLAY) {
            eglTerminate(c->display);
            c->display = EGL_NO_DISPLAY;
        }
        delete c;
        ops->ctx = nullptr;
    }
#endif
}

} // extern "C"
