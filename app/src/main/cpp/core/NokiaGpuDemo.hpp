#ifndef NOKIA_GPU_DEMO_HPP
#define NOKIA_GPU_DEMO_HPP

#include "NokiaGpuEngine.hpp"

#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

/**
 * Built-in pure C++20 OpenGL ES 3.0 scene renderer for Nokia OS Native Display / Game Preview.
 * Uses real #version 300 es shaders, VAO, VBO, uniforms, and readback via NokiaGpuEngine.
 * Zero Kotlin GL code and zero silent CPU fallback: if no GLES 3.0 GPU is available,
 * returns false with an explicit "GPU ERROR: ..." diagnostic message.
 */
class NokiaGpuDemo {
public:
    NokiaGpuDemo() = default;
    ~NokiaGpuDemo();

    NokiaGpuDemo(const NokiaGpuDemo&) = delete;
    NokiaGpuDemo& operator=(const NokiaGpuDemo&) = delete;

    bool renderFrame(
        int32_t width,
        int32_t height,
        int32_t tick,
        std::vector<uint32_t>& outRgba,
        std::string& outError
    );

    void shutdown();

    [[nodiscard]] std::string rendererLabel() const;
    [[nodiscard]] std::string openGlVersion() const;

private:
    bool ensureResourcesLocked(int32_t width, int32_t height, std::string& outError);
    void releaseResourcesLocked();

    NokiaGpuEngine gpu_{};
    uint32_t program_ = 0;
    uint32_t vao_ = 0;
    uint32_t vbo_ = 0;
    int32_t uTimeLoc_ = -1;
    int32_t uAspectLoc_ = -1;
    int32_t lastW_ = 0;
    int32_t lastH_ = 0;
};

} // namespace nokia

#endif // NOKIA_GPU_DEMO_HPP
