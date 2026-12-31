#include "NokiaGpuEngine.hpp"

#include <sstream>

namespace nokia {

namespace {

constexpr int32_t kMaxSurfaceDim = 4096;
constexpr size_t kMaxBufferBytes = 64u * 1024u * 1024u;

std::string formatDriverError(const NokiaHalGpuOps& ops, const std::string& fallback) {
    if (ops.get_last_error) {
        const char* raw = ops.get_last_error(ops.ctx);
        if (raw && raw[0] != '\0') {
            std::string s(raw);
            if (s.rfind("GPU ERROR:", 0) == 0) return s;
            return "GPU ERROR: " + s;
        }
    }
    if (fallback.rfind("GPU ERROR:", 0) == 0) return fallback;
    return "GPU ERROR: " + fallback;
}

} // namespace

NokiaGpuEngine::NokiaGpuEngine(NokiaHalGpuOps ops) : ops_(ops), ownsOps_(false) {}

NokiaGpuEngine::NokiaGpuEngine() : ops_(nokia_hal_create_gpu_ops()), ownsOps_(true) {}

NokiaGpuEngine::~NokiaGpuEngine() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (contextReady_) {
        clearTrackedResourcesLocked();
        if (ops_.destroy_context) ops_.destroy_context(ops_.ctx);
        contextReady_ = false;
    }
    if (ownsOps_) {
        nokia_hal_destroy_gpu_ops(&ops_);
    }
}

void NokiaGpuEngine::setErrorLocked(const std::string& msg) {
    if (msg.rfind("GPU ERROR:", 0) == 0) {
        lastError_ = msg;
    } else {
        lastError_ = "GPU ERROR: " + msg;
    }
}

void NokiaGpuEngine::clearTrackedResourcesLocked() {
    if (contextReady_ && (!ops_.make_current || ops_.make_current(ops_.ctx) == NOKIA_GPU_OK)) {
        if (ops_.delete_program) {
            for (uint32_t id : programs_) ops_.delete_program(ops_.ctx, id);
        }
        if (ops_.delete_shader) {
            for (uint32_t id : shaders_) ops_.delete_shader(ops_.ctx, id);
        }
        if (ops_.delete_buffer) {
            for (uint32_t id : buffers_) ops_.delete_buffer(ops_.ctx, id);
        }
        if (ops_.delete_vertex_array) {
            for (uint32_t id : vaos_) ops_.delete_vertex_array(ops_.ctx, id);
        }
        if (ops_.delete_texture) {
            for (uint32_t id : textures_) ops_.delete_texture(ops_.ctx, id);
        }
    }
    programs_.clear();
    shaders_.clear();
    buffers_.clear();
    vaos_.clear();
    textures_.clear();
}

bool NokiaGpuEngine::ensureContextLocked() {
    if (!contextReady_) {
        setErrorLocked("OpenGL ES 3.0 context not initialized");
        return false;
    }
    if (ops_.make_current) {
        const NokiaGpuStatus st = ops_.make_current(ops_.ctx);
        if (st != NOKIA_GPU_OK) {
            setErrorLocked(formatDriverError(ops_, "Failed to make GLES 3.0 context current"));
            return false;
        }
    }
    return true;
}

bool NokiaGpuEngine::isHardwareAvailable() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return ops_.is_hardware_available && ops_.is_hardware_available(ops_.ctx);
}

bool NokiaGpuEngine::hasContext() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return contextReady_;
}

std::string NokiaGpuEngine::backendName() const {
    std::lock_guard<std::mutex> lock(mutex_);
    const char* name = ops_.get_backend_name ? ops_.get_backend_name(ops_.ctx) : nullptr;
    return (name && name[0] != '\0') ? std::string(name) : "none";
}

std::string NokiaGpuEngine::rendererString() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!contextReady_ || !ops_.get_renderer_string) return "";
    const char* s = ops_.get_renderer_string(ops_.ctx);
    return s ? std::string(s) : "";
}

std::string NokiaGpuEngine::versionString() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!contextReady_ || !ops_.get_version_string) return "";
    const char* s = ops_.get_version_string(ops_.ctx);
    return s ? std::string(s) : "";
}

std::string NokiaGpuEngine::lastError() const {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!lastError_.empty()) return lastError_;
    if (ops_.get_last_error) {
        const char* s = ops_.get_last_error(ops_.ctx);
        if (s && s[0] != '\0') return std::string(s);
    }
    return "";
}

int32_t NokiaGpuEngine::surfaceWidth() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return width_;
}

int32_t NokiaGpuEngine::surfaceHeight() const {
    std::lock_guard<std::mutex> lock(mutex_);
    return height_;
}

bool NokiaGpuEngine::initContext(int32_t width, int32_t height) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (width <= 0 || height <= 0 || width > kMaxSurfaceDim || height > kMaxSurfaceDim) {
        setErrorLocked("Invalid GLES 3.0 surface dimensions");
        return false;
    }
    if (!ops_.is_hardware_available || !ops_.is_hardware_available(ops_.ctx) || !ops_.create_context) {
        setErrorLocked(formatDriverError(ops_, "No OpenGL ES 3.0 GPU available"));
        return false;
    }
    if (contextReady_) {
        if (width_ == width && height_ == height) {
            return ensureContextLocked();
        }
        if (ops_.resize_surface && ops_.resize_surface(ops_.ctx, width, height) == NOKIA_GPU_OK) {
            width_ = width;
            height_ = height;
            lastError_.clear();
            return true;
        }
        clearTrackedResourcesLocked();
        if (ops_.destroy_context) ops_.destroy_context(ops_.ctx);
        contextReady_ = false;
    }
    const NokiaGpuStatus st = ops_.create_context(ops_.ctx, width, height);
    if (st != NOKIA_GPU_OK) {
        setErrorLocked(formatDriverError(ops_, "Failed to create OpenGL ES 3.0 context"));
        return false;
    }
    contextReady_ = true;
    width_ = width;
    height_ = height;
    lastError_.clear();
    return true;
}

bool NokiaGpuEngine::resizeSurface(int32_t width, int32_t height) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked()) return false;
    if (width <= 0 || height <= 0 || width > kMaxSurfaceDim || height > kMaxSurfaceDim) {
        setErrorLocked("Invalid GLES 3.0 surface dimensions");
        return false;
    }
    if (!ops_.resize_surface) {
        setErrorLocked("Surface resize unsupported by backend");
        return false;
    }
    if (ops_.resize_surface(ops_.ctx, width, height) != NOKIA_GPU_OK) {
        setErrorLocked(formatDriverError(ops_, "Failed to resize GLES 3.0 surface"));
        return false;
    }
    width_ = width;
    height_ = height;
    lastError_.clear();
    return true;
}

void NokiaGpuEngine::destroyContext() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!contextReady_) return;
    clearTrackedResourcesLocked();
    if (ops_.destroy_context) ops_.destroy_context(ops_.ctx);
    contextReady_ = false;
    width_ = 0;
    height_ = 0;
}

bool NokiaGpuEngine::viewport(int32_t x, int32_t y, int32_t width, int32_t height) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.viewport) return false;
    if (width < 0 || height < 0) {
        setErrorLocked("Negative viewport dimensions");
        return false;
    }
    ops_.viewport(ops_.ctx, x, y, width, height);
    return true;
}

bool NokiaGpuEngine::clearColor(float r, float g, float b, float a) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.clear_color) return false;
    ops_.clear_color(ops_.ctx, r, g, b, a);
    return true;
}

bool NokiaGpuEngine::clear(uint32_t mask) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.clear) return false;
    ops_.clear(ops_.ctx, mask);
    return true;
}

bool NokiaGpuEngine::setCap(uint32_t cap, bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.set_cap) return false;
    ops_.set_cap(ops_.ctx, cap, enabled);
    return true;
}

bool NokiaGpuEngine::blendFunc(uint32_t srcFactor, uint32_t dstFactor) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.blend_func) return false;
    ops_.blend_func(ops_.ctx, srcFactor, dstFactor);
    return true;
}

uint32_t NokiaGpuEngine::createShader(uint32_t shaderType, const std::string& source) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.create_shader) return 0;
    if (shaderType != NOKIA_GPU_SHADER_VERTEX && shaderType != NOKIA_GPU_SHADER_FRAGMENT) {
        setErrorLocked("Unsupported shader type");
        return 0;
    }
    if (source.empty()) {
        setErrorLocked("Shader source is empty");
        return 0;
    }
    char errBuf[512] = {};
    const uint32_t id = ops_.create_shader(ops_.ctx, shaderType, source.c_str(), errBuf, sizeof(errBuf));
    if (id == 0) {
        setErrorLocked(errBuf[0] != '\0' ? std::string(errBuf) : "Shader compilation failed");
        return 0;
    }
    shaders_.insert(id);
    lastError_.clear();
    return id;
}

bool NokiaGpuEngine::deleteShader(uint32_t shaderId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || shaderId == 0) return false;
    if (shaders_.erase(shaderId) == 0) return false;
    if (ops_.delete_shader) ops_.delete_shader(ops_.ctx, shaderId);
    return true;
}

uint32_t NokiaGpuEngine::createProgram(uint32_t vertShader, uint32_t fragShader) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.create_program) return 0;
    if (shaders_.count(vertShader) == 0 || shaders_.count(fragShader) == 0) {
        setErrorLocked("Invalid shader handle passed to createProgram");
        return 0;
    }
    char errBuf[512] = {};
    const uint32_t id = ops_.create_program(ops_.ctx, vertShader, fragShader, errBuf, sizeof(errBuf));
    if (id == 0) {
        setErrorLocked(errBuf[0] != '\0' ? std::string(errBuf) : "Program link failed");
        return 0;
    }
    programs_.insert(id);
    lastError_.clear();
    return id;
}

bool NokiaGpuEngine::deleteProgram(uint32_t programId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || programId == 0) return false;
    if (programs_.erase(programId) == 0) return false;
    if (ops_.delete_program) ops_.delete_program(ops_.ctx, programId);
    return true;
}

bool NokiaGpuEngine::useProgram(uint32_t programId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.use_program) return false;
    if (programId != 0 && programs_.count(programId) == 0) {
        setErrorLocked("Invalid program handle");
        return false;
    }
    ops_.use_program(ops_.ctx, programId);
    return true;
}

int32_t NokiaGpuEngine::getUniformLocation(uint32_t programId, const std::string& name) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.get_uniform_location) return -1;
    if (programs_.count(programId) == 0 || name.empty()) return -1;
    return ops_.get_uniform_location(ops_.ctx, programId, name.c_str());
}

bool NokiaGpuEngine::uniform1i(int32_t loc, int32_t v0) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.uniform_1i || loc < 0) return false;
    ops_.uniform_1i(ops_.ctx, loc, v0);
    return true;
}

bool NokiaGpuEngine::uniform1f(int32_t loc, float v0) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.uniform_1f || loc < 0) return false;
    ops_.uniform_1f(ops_.ctx, loc, v0);
    return true;
}

bool NokiaGpuEngine::uniform2f(int32_t loc, float v0, float v1) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.uniform_2f || loc < 0) return false;
    ops_.uniform_2f(ops_.ctx, loc, v0, v1);
    return true;
}

bool NokiaGpuEngine::uniform3f(int32_t loc, float v0, float v1, float v2) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.uniform_3f || loc < 0) return false;
    ops_.uniform_3f(ops_.ctx, loc, v0, v1, v2);
    return true;
}

bool NokiaGpuEngine::uniform4f(int32_t loc, float v0, float v1, float v2, float v3) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.uniform_4f || loc < 0) return false;
    ops_.uniform_4f(ops_.ctx, loc, v0, v1, v2, v3);
    return true;
}

bool NokiaGpuEngine::uniformMat4(int32_t loc, bool transpose, const float* values16) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.uniform_mat4 || loc < 0 || !values16) return false;
    ops_.uniform_mat4(ops_.ctx, loc, transpose, values16);
    return true;
}

uint32_t NokiaGpuEngine::createBuffer() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.create_buffer) return 0;
    const uint32_t id = ops_.create_buffer(ops_.ctx);
    if (id != 0) buffers_.insert(id);
    return id;
}

bool NokiaGpuEngine::bindBuffer(uint32_t target, uint32_t bufferId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.bind_buffer) return false;
    if (bufferId != 0 && buffers_.count(bufferId) == 0) {
        setErrorLocked("Invalid buffer handle");
        return false;
    }
    ops_.bind_buffer(ops_.ctx, target, bufferId);
    return true;
}

bool NokiaGpuEngine::bufferData(uint32_t target, const void* data, size_t byteSize, uint32_t usage) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.buffer_data) return false;
    if (byteSize > kMaxBufferBytes) {
        setErrorLocked("Buffer size exceeds 64 MB limit");
        return false;
    }
    ops_.buffer_data(ops_.ctx, target, data, byteSize, usage);
    return true;
}

bool NokiaGpuEngine::deleteBuffer(uint32_t bufferId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || bufferId == 0) return false;
    if (buffers_.erase(bufferId) == 0) return false;
    if (ops_.delete_buffer) ops_.delete_buffer(ops_.ctx, bufferId);
    return true;
}

uint32_t NokiaGpuEngine::createVertexArray() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.create_vertex_array) return 0;
    const uint32_t id = ops_.create_vertex_array(ops_.ctx);
    if (id != 0) vaos_.insert(id);
    return id;
}

bool NokiaGpuEngine::bindVertexArray(uint32_t vaoId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.bind_vertex_array) return false;
    if (vaoId != 0 && vaos_.count(vaoId) == 0) {
        setErrorLocked("Invalid vertex array handle");
        return false;
    }
    ops_.bind_vertex_array(ops_.ctx, vaoId);
    return true;
}

bool NokiaGpuEngine::deleteVertexArray(uint32_t vaoId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || vaoId == 0) return false;
    if (vaos_.erase(vaoId) == 0) return false;
    if (ops_.delete_vertex_array) ops_.delete_vertex_array(ops_.ctx, vaoId);
    return true;
}

bool NokiaGpuEngine::vertexAttribPointer(
    uint32_t index,
    int32_t size,
    uint32_t type,
    bool normalized,
    int32_t strideBytes,
    size_t offsetBytes
) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.vertex_attrib_pointer) return false;
    if (size < 1 || size > 4 || strideBytes < 0) {
        setErrorLocked("Invalid vertexAttribPointer arguments");
        return false;
    }
    ops_.vertex_attrib_pointer(ops_.ctx, index, size, type, normalized, strideBytes, offsetBytes);
    return true;
}

bool NokiaGpuEngine::enableVertexAttribArray(uint32_t index, bool enabled) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.enable_vertex_attrib_array) return false;
    ops_.enable_vertex_attrib_array(ops_.ctx, index, enabled);
    return true;
}

uint32_t NokiaGpuEngine::createTexture() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.create_texture) return 0;
    const uint32_t id = ops_.create_texture(ops_.ctx);
    if (id != 0) textures_.insert(id);
    return id;
}

bool NokiaGpuEngine::bindTexture(uint32_t unitIndex, uint32_t textureId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.bind_texture) return false;
    if (unitIndex >= 32u) {
        setErrorLocked("Texture unit index out of range (max 31)");
        return false;
    }
    if (textureId != 0 && textures_.count(textureId) == 0) {
        setErrorLocked("Invalid texture handle");
        return false;
    }
    ops_.bind_texture(ops_.ctx, unitIndex, textureId);
    return true;
}

bool NokiaGpuEngine::textureImage2dRgba(int32_t width, int32_t height, const uint32_t* pixels, bool linearFilter) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.texture_image_2d_rgba) return false;
    if (width <= 0 || height <= 0 || width > kMaxSurfaceDim || height > kMaxSurfaceDim || !pixels) {
        setErrorLocked("Invalid texture dimensions or null pixel buffer");
        return false;
    }
    ops_.texture_image_2d_rgba(ops_.ctx, width, height, pixels, linearFilter);
    return true;
}

bool NokiaGpuEngine::deleteTexture(uint32_t textureId) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || textureId == 0) return false;
    if (textures_.erase(textureId) == 0) return false;
    if (ops_.delete_texture) ops_.delete_texture(ops_.ctx, textureId);
    return true;
}

bool NokiaGpuEngine::drawArrays(uint32_t mode, int32_t first, int32_t count) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.draw_arrays) return false;
    if (first < 0 || count < 0) {
        setErrorLocked("Invalid drawArrays range");
        return false;
    }
    ops_.draw_arrays(ops_.ctx, mode, first, count);
    return true;
}

bool NokiaGpuEngine::drawElements(uint32_t mode, int32_t count, uint32_t indexType, size_t offsetBytes) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.draw_elements) return false;
    if (count < 0) {
        setErrorLocked("Invalid drawElements count");
        return false;
    }
    ops_.draw_elements(ops_.ctx, mode, count, indexType, offsetBytes);
    return true;
}

bool NokiaGpuEngine::readFramebufferRgba(std::vector<uint32_t>& outRgba, int32_t& outW, int32_t& outH) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureContextLocked() || !ops_.read_rgba || width_ <= 0 || height_ <= 0) return false;
    outW = width_;
    outH = height_;
    outRgba.resize(static_cast<size_t>(width_) * static_cast<size_t>(height_));
    const NokiaGpuStatus st = ops_.read_rgba(ops_.ctx, outRgba.data(), width_, height_);
    if (st != NOKIA_GPU_OK) {
        setErrorLocked(formatDriverError(ops_, "Failed to read GLES 3.0 framebuffer"));
        return false;
    }
    return true;
}

std::string NokiaGpuEngine::statusSummary() const {
    std::lock_guard<std::mutex> lock(mutex_);
    std::ostringstream oss;
    const char* backend = ops_.get_backend_name ? ops_.get_backend_name(ops_.ctx) : "none";
    const bool avail = ops_.is_hardware_available && ops_.is_hardware_available(ops_.ctx);
    oss << "Backend: " << (backend ? backend : "none")
        << " | GLES3 available: " << (avail ? "yes" : "no")
        << " | Context: " << (contextReady_ ? "active" : "idle");
    if (contextReady_) {
        oss << " (" << width_ << "x" << height_ << ")";
        if (ops_.get_renderer_string) {
            const char* r = ops_.get_renderer_string(ops_.ctx);
            if (r && r[0] != '\0') oss << " | GPU: " << r;
        }
    }
    if (!lastError_.empty()) {
        oss << " | " << lastError_;
    }
    return oss.str();
}

} // namespace nokia
