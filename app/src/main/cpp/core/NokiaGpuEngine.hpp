#ifndef NOKIA_GPU_ENGINE_HPP
#define NOKIA_GPU_ENGINE_HPP

#include "../hal/nokia_gpu_hal.h"

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_set>
#include <vector>

namespace nokia {

/**
 * Pure C++20 OpenGL ES 3.0 resource manager and state facade.
 * Strictly delegates to NokiaHalGpuOps (Android NDK EGL+GLESv3 or Linux DRM/GBM/Mesa EGL+GLESv3).
 * Never performs silent software/Kotlin fallback — if no ES 3.0 GPU driver is available,
 * every draw/context call reports an explicit "GPU ERROR: ..." status.
 */
class NokiaGpuEngine {
public:
    explicit NokiaGpuEngine(NokiaHalGpuOps ops);
    NokiaGpuEngine();
    ~NokiaGpuEngine();

    NokiaGpuEngine(const NokiaGpuEngine&) = delete;
    NokiaGpuEngine& operator=(const NokiaGpuEngine&) = delete;

    [[nodiscard]] bool isHardwareAvailable() const;
    [[nodiscard]] bool hasContext() const;
    [[nodiscard]] std::string backendName() const;
    [[nodiscard]] std::string rendererString() const;
    [[nodiscard]] std::string versionString() const;
    [[nodiscard]] std::string lastError() const;
    [[nodiscard]] int32_t surfaceWidth() const;
    [[nodiscard]] int32_t surfaceHeight() const;

    bool initContext(int32_t width, int32_t height);
    bool resizeSurface(int32_t width, int32_t height);
    void destroyContext();

    bool viewport(int32_t x, int32_t y, int32_t width, int32_t height);
    bool clearColor(float r, float g, float b, float a);
    bool clear(uint32_t mask);
    bool setCap(uint32_t cap, bool enabled);
    bool blendFunc(uint32_t srcFactor, uint32_t dstFactor);

    uint32_t createShader(uint32_t shaderType, const std::string& source);
    bool deleteShader(uint32_t shaderId);

    uint32_t createProgram(uint32_t vertShader, uint32_t fragShader);
    bool deleteProgram(uint32_t programId);
    bool useProgram(uint32_t programId);
    int32_t getUniformLocation(uint32_t programId, const std::string& name);

    bool uniform1i(int32_t loc, int32_t v0);
    bool uniform1f(int32_t loc, float v0);
    bool uniform2f(int32_t loc, float v0, float v1);
    bool uniform3f(int32_t loc, float v0, float v1, float v2);
    bool uniform4f(int32_t loc, float v0, float v1, float v2, float v3);
    bool uniformMat4(int32_t loc, bool transpose, const float* values16);

    uint32_t createBuffer();
    bool bindBuffer(uint32_t target, uint32_t bufferId);
    bool bufferData(uint32_t target, const void* data, size_t byteSize, uint32_t usage);
    bool deleteBuffer(uint32_t bufferId);

    uint32_t createVertexArray();
    bool bindVertexArray(uint32_t vaoId);
    bool deleteVertexArray(uint32_t vaoId);
    bool vertexAttribPointer(
        uint32_t index,
        int32_t size,
        uint32_t type,
        bool normalized,
        int32_t strideBytes,
        size_t offsetBytes
    );
    bool enableVertexAttribArray(uint32_t index, bool enabled);

    uint32_t createTexture();
    bool bindTexture(uint32_t unitIndex, uint32_t textureId);
    bool textureImage2dRgba(int32_t width, int32_t height, const uint32_t* pixels, bool linearFilter);
    bool deleteTexture(uint32_t textureId);

    bool drawArrays(uint32_t mode, int32_t first, int32_t count);
    bool drawElements(uint32_t mode, int32_t count, uint32_t indexType, size_t offsetBytes);

    bool readFramebufferRgba(std::vector<uint32_t>& outRgba, int32_t& outW, int32_t& outH);

    /* Read-only status string suitable for OS diagnostics & VM ERROR cards. */
    [[nodiscard]] std::string statusSummary() const;

private:
    bool ensureContextLocked();
    void setErrorLocked(const std::string& msg);
    void clearTrackedResourcesLocked();

    mutable std::mutex mutex_;
    NokiaHalGpuOps ops_{};
    bool ownsOps_ = false;
    bool contextReady_ = false;
    int32_t width_ = 0;
    int32_t height_ = 0;
    std::string lastError_;

    std::unordered_set<uint32_t> shaders_;
    std::unordered_set<uint32_t> programs_;
    std::unordered_set<uint32_t> buffers_;
    std::unordered_set<uint32_t> vaos_;
    std::unordered_set<uint32_t> textures_;
};

} // namespace nokia

#endif // NOKIA_GPU_ENGINE_HPP
