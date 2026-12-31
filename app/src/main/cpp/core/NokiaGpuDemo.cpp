#include "NokiaGpuDemo.hpp"

#include <algorithm>
#include <array>
#include <cmath>

namespace nokia {

namespace {

constexpr const char* kVertShaderSrc = R"(#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
)";

constexpr const char* kFragShaderSrc = R"(#version 300 es
precision highp float;
in vec2 vUv;
uniform float uTime;
uniform float uAspect;
out vec4 fragColor;

float sdBox(vec2 p, vec2 b) {
    vec2 d = abs(p) - b;
    return length(max(d, 0.0)) + min(max(d.x, d.y), 0.0);
}

void main() {
    vec2 p = vUv * 2.0 - 1.0;
    p.x *= uAspect;

    // Deep Nokia midnight gradient backdrop
    vec3 col = mix(vec3(0.03, 0.08, 0.16), vec3(0.06, 0.18, 0.31), vUv.y);

    // Subtle animated neon perspective grid
    vec2 gp = p * 5.0 + vec2(0.0, uTime * 1.4);
    vec2 cell = abs(fract(gp - 0.5) - 0.5) / max(fwidth(gp), vec2(0.001));
    float gridLine = 1.0 - min(min(cell.x, cell.y), 1.0);
    col += vec3(0.07, 0.25, 0.42) * gridLine * 0.55;

    // Bouncing rotating 3D-lit diamond prism
    float bx = sin(uTime * 1.35) * max(0.25, uAspect * 0.52);
    float by = cos(uTime * 1.85) * 0.42;
    vec2 q = p - vec2(bx, by);
    float ang = uTime * 1.6;
    float cs = cos(ang);
    float sn = sin(ang);
    vec2 rq = vec2(cs * q.x - sn * q.y, sn * q.x + cs * q.y);

    float d = sdBox(rq, vec2(0.20));
    float glow = exp(-max(d, 0.0) * 6.5);
    col += vec3(0.10, 0.72, 0.96) * glow * 0.55;

    if (d < 0.0) {
        float bevel = smoothstep(-0.20, 0.0, d);
        vec3 base = mix(vec3(0.14, 0.88, 0.62), vec3(0.07, 0.45, 0.90), bevel);
        float shine = pow(max(0.0, 1.0 - length(rq - vec2(-0.07, 0.07)) * 3.2), 2.0);
        col = base + vec3(0.55, 0.95, 1.0) * shine * 0.55;
    }

    // Crisp outer Nokia-blue frame border
    vec2 edge = abs(vUv - 0.5);
    if (edge.x > 0.485 || edge.y > 0.485) {
        col = vec3(0.05, 0.36, 0.82);
    }

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
)";

constexpr std::array<float, 12> kQuadVerts = {
    -1.0f, -1.0f,
     1.0f, -1.0f,
    -1.0f,  1.0f,
    -1.0f,  1.0f,
     1.0f, -1.0f,
     1.0f,  1.0f
};

} // namespace

NokiaGpuDemo::~NokiaGpuDemo() {
    shutdown();
}

void NokiaGpuDemo::releaseResourcesLocked() {
    if (gpu_.hasContext()) {
        if (program_ != 0) gpu_.deleteProgram(program_);
        if (vbo_ != 0) gpu_.deleteBuffer(vbo_);
        if (vao_ != 0) gpu_.deleteVertexArray(vao_);
    }
    program_ = 0;
    vbo_ = 0;
    vao_ = 0;
    uTimeLoc_ = -1;
    uAspectLoc_ = -1;
}

void NokiaGpuDemo::shutdown() {
    releaseResourcesLocked();
    gpu_.destroyContext();
    lastW_ = 0;
    lastH_ = 0;
}

std::string NokiaGpuDemo::rendererLabel() const {
    const std::string ren = gpu_.rendererString();
    if (!ren.empty()) return ren;
    return gpu_.backendName();
}

std::string NokiaGpuDemo::openGlVersion() const {
    return gpu_.versionString();
}

bool NokiaGpuDemo::ensureResourcesLocked(int32_t width, int32_t height, std::string& outError) {
    if (!gpu_.isHardwareAvailable()) {
        outError = gpu_.lastError().empty()
            ? "GPU ERROR: No OpenGL ES 3.0 GPU available (2D CPU UI remains active)"
            : gpu_.lastError();
        return false;
    }

    if (!gpu_.hasContext()) {
        if (!gpu_.initContext(width, height)) {
            outError = gpu_.lastError().empty()
                ? "GPU ERROR: Failed to initialize OpenGL ES 3.0 context"
                : gpu_.lastError();
            return false;
        }
        lastW_ = width;
        lastH_ = height;
    } else if (width != lastW_ || height != lastH_) {
        if (!gpu_.resizeSurface(width, height)) {
            releaseResourcesLocked();
            gpu_.destroyContext();
            if (!gpu_.initContext(width, height)) {
                outError = gpu_.lastError().empty()
                    ? "GPU ERROR: Failed to resize OpenGL ES 3.0 surface"
                    : gpu_.lastError();
                return false;
            }
        }
        lastW_ = width;
        lastH_ = height;
    }

    if (program_ != 0 && vao_ != 0 && vbo_ != 0) {
        return true;
    }

    const uint32_t vs = gpu_.createShader(NOKIA_GPU_SHADER_VERTEX, kVertShaderSrc);
    if (vs == 0) {
        outError = gpu_.lastError();
        return false;
    }
    const uint32_t fs = gpu_.createShader(NOKIA_GPU_SHADER_FRAGMENT, kFragShaderSrc);
    if (fs == 0) {
        gpu_.deleteShader(vs);
        outError = gpu_.lastError();
        return false;
    }
    program_ = gpu_.createProgram(vs, fs);
    gpu_.deleteShader(vs);
    gpu_.deleteShader(fs);
    if (program_ == 0) {
        outError = gpu_.lastError();
        return false;
    }

    uTimeLoc_ = gpu_.getUniformLocation(program_, "uTime");
    uAspectLoc_ = gpu_.getUniformLocation(program_, "uAspect");

    vao_ = gpu_.createVertexArray();
    vbo_ = gpu_.createBuffer();
    if (vao_ == 0 || vbo_ == 0) {
        releaseResourcesLocked();
        outError = gpu_.lastError().empty()
            ? "GPU ERROR: Failed to allocate GLES 3.0 VAO/VBO"
            : gpu_.lastError();
        return false;
    }

    const bool ok =
        gpu_.bindVertexArray(vao_) &&
        gpu_.bindBuffer(NOKIA_GPU_ARRAY_BUFFER, vbo_) &&
        gpu_.bufferData(NOKIA_GPU_ARRAY_BUFFER, kQuadVerts.data(), sizeof(kQuadVerts), NOKIA_GPU_STATIC_DRAW) &&
        gpu_.vertexAttribPointer(0u, 2, NOKIA_GPU_FLOAT, false, static_cast<int32_t>(2 * sizeof(float)), 0u) &&
        gpu_.enableVertexAttribArray(0u, true);

    if (!ok) {
        releaseResourcesLocked();
        outError = gpu_.lastError();
        return false;
    }
    return true;
}

bool NokiaGpuDemo::renderFrame(
    int32_t width,
    int32_t height,
    int32_t tick,
    std::vector<uint32_t>& outRgba,
    std::string& outError
) {
    const int32_t w = std::clamp(width, 64, 1024);
    const int32_t h = std::clamp(height, 64, 1024);
    if (!ensureResourcesLocked(w, h, outError)) {
        return false;
    }

    const float timeSec = static_cast<float>(std::max(0, tick)) * 0.06f;
    const float aspect = static_cast<float>(w) / static_cast<float>(h);

    const bool drew =
        gpu_.viewport(0, 0, w, h) &&
        gpu_.clearColor(0.03f, 0.08f, 0.16f, 1.0f) &&
        gpu_.clear(NOKIA_GPU_COLOR_BUFFER_BIT) &&
        gpu_.useProgram(program_) &&
        gpu_.uniform1f(uTimeLoc_, timeSec) &&
        gpu_.uniform1f(uAspectLoc_, aspect) &&
        gpu_.bindVertexArray(vao_) &&
        gpu_.drawArrays(NOKIA_GPU_TRIANGLES, 0, 6);

    if (!drew) {
        outError = gpu_.lastError().empty()
            ? "GPU ERROR: GLES 3.0 draw call failed"
            : gpu_.lastError();
        return false;
    }

    int32_t readW = 0, readH = 0;
    if (!gpu_.readFramebufferRgba(outRgba, readW, readH) || readW != w || readH != h) {
        outError = gpu_.lastError().empty()
            ? "GPU ERROR: GLES 3.0 framebuffer readback failed"
            : gpu_.lastError();
        return false;
    }
    outError.clear();
    return true;
}

} // namespace nokia
