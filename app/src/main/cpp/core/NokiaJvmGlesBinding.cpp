#include "NokiaJvmGlesBinding.hpp"

#include <cstdint>
#include <cstring>
#include <vector>

namespace nokia {

namespace {

bool checkGpuOp(bool ok, const NokiaGpuEngine& gpu, JvmExecResult& out, bool throwOnFail) {
    if (ok) return true;
    const std::string msg = gpu.lastError().empty() ? "GPU ERROR: OpenGL ES 3.0 call failed" : gpu.lastError();
    if (throwOnFail) {
        out.ok = false;
        out.thrownObject = NokiaJvmInterpreter::makeExceptionObject("java/lang/RuntimeException", msg);
        out.errorMessage = msg;
    }
    return false;
}

std::vector<uint8_t> extractRawBytes(const JvmValue& arrVal) {
    std::vector<uint8_t> out;
    if (arrVal.kind != JvmValueKind::ARRAY || !arrVal.arrVal) return out;
    const auto& elems = arrVal.arrVal->elements;
    switch (arrVal.arrVal->elemType) {
        case 'F': {
            out.resize(elems.size() * sizeof(float));
            for (size_t i = 0; i < elems.size(); ++i) {
                const float f = elems[i].asFloat();
                std::memcpy(out.data() + i * sizeof(float), &f, sizeof(float));
            }
            break;
        }
        case 'I': {
            out.resize(elems.size() * sizeof(int32_t));
            for (size_t i = 0; i < elems.size(); ++i) {
                const int32_t v = elems[i].asInt();
                std::memcpy(out.data() + i * sizeof(int32_t), &v, sizeof(int32_t));
            }
            break;
        }
        case 'S': {
            out.resize(elems.size() * sizeof(int16_t));
            for (size_t i = 0; i < elems.size(); ++i) {
                const int16_t v = static_cast<int16_t>(elems[i].asInt());
                std::memcpy(out.data() + i * sizeof(int16_t), &v, sizeof(int16_t));
            }
            break;
        }
        case 'B': {
            out.resize(elems.size());
            for (size_t i = 0; i < elems.size(); ++i) {
                out[i] = static_cast<uint8_t>(elems[i].asInt());
            }
            break;
        }
        default:
            break;
    }
    return out;
}

std::vector<uint32_t> extractIntPixels(const JvmValue& arrVal) {
    std::vector<uint32_t> out;
    if (arrVal.kind != JvmValueKind::ARRAY || !arrVal.arrVal) return out;
    const auto& elems = arrVal.arrVal->elements;
    out.resize(elems.size());
    for (size_t i = 0; i < elems.size(); ++i) {
        out[i] = static_cast<uint32_t>(elems[i].asInt());
    }
    return out;
}

} // namespace

bool tryReadGles30StaticField(
    const std::string& normalizedOwner,
    const std::string& fieldName,
    JvmValue& outValue
) {
    if (normalizedOwner != kNokiaGles30Class) return false;

    if (fieldName == "GL_COLOR_BUFFER_BIT") { outValue = JvmValue::ofInt(NOKIA_GPU_COLOR_BUFFER_BIT); return true; }
    if (fieldName == "GL_DEPTH_BUFFER_BIT") { outValue = JvmValue::ofInt(NOKIA_GPU_DEPTH_BUFFER_BIT); return true; }
    if (fieldName == "GL_STENCIL_BUFFER_BIT") { outValue = JvmValue::ofInt(NOKIA_GPU_STENCIL_BUFFER_BIT); return true; }

    if (fieldName == "GL_VERTEX_SHADER") { outValue = JvmValue::ofInt(NOKIA_GPU_SHADER_VERTEX); return true; }
    if (fieldName == "GL_FRAGMENT_SHADER") { outValue = JvmValue::ofInt(NOKIA_GPU_SHADER_FRAGMENT); return true; }

    if (fieldName == "GL_ARRAY_BUFFER") { outValue = JvmValue::ofInt(NOKIA_GPU_ARRAY_BUFFER); return true; }
    if (fieldName == "GL_ELEMENT_ARRAY_BUFFER") { outValue = JvmValue::ofInt(NOKIA_GPU_ELEMENT_ARRAY_BUFFER); return true; }
    if (fieldName == "GL_STATIC_DRAW") { outValue = JvmValue::ofInt(NOKIA_GPU_STATIC_DRAW); return true; }
    if (fieldName == "GL_DYNAMIC_DRAW") { outValue = JvmValue::ofInt(NOKIA_GPU_DYNAMIC_DRAW); return true; }
    if (fieldName == "GL_STREAM_DRAW") { outValue = JvmValue::ofInt(NOKIA_GPU_STREAM_DRAW); return true; }

    if (fieldName == "GL_DEPTH_TEST") { outValue = JvmValue::ofInt(NOKIA_GPU_CAP_DEPTH_TEST); return true; }
    if (fieldName == "GL_BLEND") { outValue = JvmValue::ofInt(NOKIA_GPU_CAP_BLEND); return true; }
    if (fieldName == "GL_CULL_FACE") { outValue = JvmValue::ofInt(NOKIA_GPU_CAP_CULL_FACE); return true; }

    if (fieldName == "GL_POINTS") { outValue = JvmValue::ofInt(NOKIA_GPU_POINTS); return true; }
    if (fieldName == "GL_LINES") { outValue = JvmValue::ofInt(NOKIA_GPU_LINES); return true; }
    if (fieldName == "GL_LINE_STRIP") { outValue = JvmValue::ofInt(NOKIA_GPU_LINE_STRIP); return true; }
    if (fieldName == "GL_TRIANGLES") { outValue = JvmValue::ofInt(NOKIA_GPU_TRIANGLES); return true; }
    if (fieldName == "GL_TRIANGLE_STRIP") { outValue = JvmValue::ofInt(NOKIA_GPU_TRIANGLE_STRIP); return true; }
    if (fieldName == "GL_TRIANGLE_FAN") { outValue = JvmValue::ofInt(NOKIA_GPU_TRIANGLE_FAN); return true; }

    if (fieldName == "GL_BYTE") { outValue = JvmValue::ofInt(NOKIA_GPU_BYTE); return true; }
    if (fieldName == "GL_UNSIGNED_BYTE") { outValue = JvmValue::ofInt(NOKIA_GPU_UNSIGNED_BYTE); return true; }
    if (fieldName == "GL_SHORT") { outValue = JvmValue::ofInt(NOKIA_GPU_SHORT); return true; }
    if (fieldName == "GL_UNSIGNED_SHORT") { outValue = JvmValue::ofInt(NOKIA_GPU_UNSIGNED_SHORT); return true; }
    if (fieldName == "GL_INT") { outValue = JvmValue::ofInt(NOKIA_GPU_INT); return true; }
    if (fieldName == "GL_UNSIGNED_INT") { outValue = JvmValue::ofInt(NOKIA_GPU_UNSIGNED_INT); return true; }
    if (fieldName == "GL_FLOAT") { outValue = JvmValue::ofInt(NOKIA_GPU_FLOAT); return true; }

    if (fieldName == "GL_SRC_ALPHA") { outValue = JvmValue::ofInt(0x0302); return true; }
    if (fieldName == "GL_ONE_MINUS_SRC_ALPHA") { outValue = JvmValue::ofInt(0x0303); return true; }
    if (fieldName == "GL_ONE") { outValue = JvmValue::ofInt(1); return true; }
    if (fieldName == "GL_ZERO") { outValue = JvmValue::ofInt(0); return true; }
    if (fieldName == "GL_NO_ERROR") { outValue = JvmValue::ofInt(0); return true; }
    if (fieldName == "GL_TEXTURE_2D") { outValue = JvmValue::ofInt(0x0DE1); return true; }
    if (fieldName == "GL_RGBA") { outValue = JvmValue::ofInt(0x1908); return true; }

    return false;
}

bool tryInvokeGles30Method(
    NokiaGpuEngine& gpu,
    const std::string& normalizedOwner,
    const std::string& name,
    const std::string& /*descriptor*/,
    const std::vector<JvmValue>& args,
    JvmExecResult& out
) {
    if (normalizedOwner != kNokiaGles30Class) return false;
    out = JvmExecResult{};

    const auto argInt = [&](size_t i, int32_t d = 0) -> int32_t {
        return i < args.size() ? args[i].asInt() : d;
    };
    const auto argFloat = [&](size_t i, float d = 0.0f) -> float {
        return i < args.size() ? args[i].asFloat() : d;
    };
    const auto argStr = [&](size_t i) -> std::string {
        return (i < args.size() && args[i].kind == JvmValueKind::STRING) ? args[i].strVal : std::string{};
    };

    if (name == "isSupported") {
        out.returnValue = JvmValue::ofInt(gpu.isHardwareAvailable() ? 1 : 0);
        return true;
    }
    if (name == "initContext") {
        const bool ok = gpu.initContext(argInt(0), argInt(1));
        out.returnValue = JvmValue::ofInt(ok ? 1 : 0);
        return true;
    }
    if (name == "resizeSurface") {
        out.returnValue = JvmValue::ofInt(gpu.resizeSurface(argInt(0), argInt(1)) ? 1 : 0);
        return true;
    }
    if (name == "destroyContext") {
        gpu.destroyContext();
        return true;
    }
    if (name == "getBackendName") {
        out.returnValue = JvmValue::ofString(gpu.backendName());
        return true;
    }
    if (name == "getRenderer") {
        out.returnValue = JvmValue::ofString(gpu.rendererString());
        return true;
    }
    if (name == "getVersion") {
        out.returnValue = JvmValue::ofString(gpu.versionString());
        return true;
    }
    if (name == "getLastError") {
        out.returnValue = JvmValue::ofString(gpu.lastError());
        return true;
    }
    if (name == "getStatus") {
        out.returnValue = JvmValue::ofString(gpu.statusSummary());
        return true;
    }

    if (name == "glViewport") {
        checkGpuOp(gpu.viewport(argInt(0), argInt(1), argInt(2), argInt(3)), gpu, out, true);
        return true;
    }
    if (name == "glClearColor") {
        checkGpuOp(gpu.clearColor(argFloat(0), argFloat(1), argFloat(2), argFloat(3)), gpu, out, true);
        return true;
    }
    if (name == "glClear") {
        checkGpuOp(gpu.clear(static_cast<uint32_t>(argInt(0))), gpu, out, true);
        return true;
    }
    if (name == "glEnable") {
        checkGpuOp(gpu.setCap(static_cast<uint32_t>(argInt(0)), true), gpu, out, true);
        return true;
    }
    if (name == "glDisable") {
        checkGpuOp(gpu.setCap(static_cast<uint32_t>(argInt(0)), false), gpu, out, true);
        return true;
    }
    if (name == "glBlendFunc") {
        checkGpuOp(gpu.blendFunc(static_cast<uint32_t>(argInt(0)), static_cast<uint32_t>(argInt(1))), gpu, out, true);
        return true;
    }

    if (name == "createShader") {
        const uint32_t id = gpu.createShader(static_cast<uint32_t>(argInt(0)), argStr(1));
        if (checkGpuOp(id != 0, gpu, out, true)) {
            out.returnValue = JvmValue::ofInt(static_cast<int32_t>(id));
        }
        return true;
    }
    if (name == "glDeleteShader") {
        gpu.deleteShader(static_cast<uint32_t>(argInt(0)));
        return true;
    }
    if (name == "createProgram") {
        const uint32_t id = gpu.createProgram(static_cast<uint32_t>(argInt(0)), static_cast<uint32_t>(argInt(1)));
        if (checkGpuOp(id != 0, gpu, out, true)) {
            out.returnValue = JvmValue::ofInt(static_cast<int32_t>(id));
        }
        return true;
    }
    if (name == "glDeleteProgram") {
        gpu.deleteProgram(static_cast<uint32_t>(argInt(0)));
        return true;
    }
    if (name == "glUseProgram") {
        checkGpuOp(gpu.useProgram(static_cast<uint32_t>(argInt(0))), gpu, out, true);
        return true;
    }
    if (name == "glGetUniformLocation") {
        out.returnValue = JvmValue::ofInt(gpu.getUniformLocation(static_cast<uint32_t>(argInt(0)), argStr(1)));
        return true;
    }
    if (name == "glUniform1i") {
        gpu.uniform1i(argInt(0), argInt(1));
        return true;
    }
    if (name == "glUniform1f") {
        gpu.uniform1f(argInt(0), argFloat(1));
        return true;
    }
    if (name == "glUniform2f") {
        gpu.uniform2f(argInt(0), argFloat(1), argFloat(2));
        return true;
    }
    if (name == "glUniform3f") {
        gpu.uniform3f(argInt(0), argFloat(1), argFloat(2), argFloat(3));
        return true;
    }
    if (name == "glUniform4f") {
        gpu.uniform4f(argInt(0), argFloat(1), argFloat(2), argFloat(3), argFloat(4));
        return true;
    }
    if (name == "glUniformMatrix4fv") {
        if (args.size() >= 3 && args[2].kind == JvmValueKind::ARRAY && args[2].arrVal && args[2].arrVal->elements.size() >= 16) {
            float mat[16] = {};
            for (int i = 0; i < 16; ++i) mat[i] = args[2].arrVal->elements[static_cast<size_t>(i)].asFloat();
            gpu.uniformMat4(argInt(0), argInt(1) != 0, mat);
        }
        return true;
    }

    if (name == "glGenBuffer") {
        const uint32_t id = gpu.createBuffer();
        if (checkGpuOp(id != 0, gpu, out, true)) out.returnValue = JvmValue::ofInt(static_cast<int32_t>(id));
        return true;
    }
    if (name == "glBindBuffer") {
        checkGpuOp(gpu.bindBuffer(static_cast<uint32_t>(argInt(0)), static_cast<uint32_t>(argInt(1))), gpu, out, true);
        return true;
    }
    if (name == "glBufferData") {
        const auto bytes = args.size() >= 2 ? extractRawBytes(args[1]) : std::vector<uint8_t>{};
        checkGpuOp(
            gpu.bufferData(
                static_cast<uint32_t>(argInt(0)),
                bytes.empty() ? nullptr : bytes.data(),
                bytes.size(),
                static_cast<uint32_t>(argInt(2, NOKIA_GPU_STATIC_DRAW))
            ),
            gpu,
            out,
            true
        );
        return true;
    }
    if (name == "glDeleteBuffer") {
        gpu.deleteBuffer(static_cast<uint32_t>(argInt(0)));
        return true;
    }

    if (name == "glGenVertexArray") {
        const uint32_t id = gpu.createVertexArray();
        if (checkGpuOp(id != 0, gpu, out, true)) out.returnValue = JvmValue::ofInt(static_cast<int32_t>(id));
        return true;
    }
    if (name == "glBindVertexArray") {
        checkGpuOp(gpu.bindVertexArray(static_cast<uint32_t>(argInt(0))), gpu, out, true);
        return true;
    }
    if (name == "glDeleteVertexArray") {
        gpu.deleteVertexArray(static_cast<uint32_t>(argInt(0)));
        return true;
    }
    if (name == "glVertexAttribPointer") {
        const int32_t off = argInt(5);
        if (off < 0) {
            out.ok = false;
            out.thrownObject = NokiaJvmInterpreter::makeExceptionObject("java/lang/IllegalArgumentException", "GPU ERROR: negative vertex attribute offset");
            out.errorMessage = "GPU ERROR: negative vertex attribute offset";
            return true;
        }
        checkGpuOp(
            gpu.vertexAttribPointer(
                static_cast<uint32_t>(argInt(0)),
                argInt(1),
                static_cast<uint32_t>(argInt(2, NOKIA_GPU_FLOAT)),
                argInt(3) != 0,
                argInt(4),
                static_cast<size_t>(off)
            ),
            gpu,
            out,
            true
        );
        return true;
    }
    if (name == "glEnableVertexAttribArray") {
        checkGpuOp(gpu.enableVertexAttribArray(static_cast<uint32_t>(argInt(0)), true), gpu, out, true);
        return true;
    }
    if (name == "glDisableVertexAttribArray") {
        checkGpuOp(gpu.enableVertexAttribArray(static_cast<uint32_t>(argInt(0)), false), gpu, out, true);
        return true;
    }

    if (name == "glGenTexture") {
        const uint32_t id = gpu.createTexture();
        if (checkGpuOp(id != 0, gpu, out, true)) out.returnValue = JvmValue::ofInt(static_cast<int32_t>(id));
        return true;
    }
    if (name == "glBindTexture") {
        checkGpuOp(gpu.bindTexture(static_cast<uint32_t>(argInt(0)), static_cast<uint32_t>(argInt(1))), gpu, out, true);
        return true;
    }
    if (name == "glTexImage2DRGBA") {
        const auto px = args.size() >= 3 ? extractIntPixels(args[2]) : std::vector<uint32_t>{};
        const int32_t w = argInt(0);
        const int32_t h = argInt(1);
        const uint64_t needed = (w > 0 && h > 0) ? (static_cast<uint64_t>(w) * static_cast<uint64_t>(h)) : 0ULL;
        if (w <= 0 || h <= 0 || w > 4096 || h > 4096 || static_cast<uint64_t>(px.size()) < needed) {
            out.ok = false;
            out.thrownObject = NokiaJvmInterpreter::makeExceptionObject("java/lang/IllegalArgumentException", "GPU ERROR: invalid RGBA texture buffer");
            out.errorMessage = "GPU ERROR: invalid RGBA texture buffer";
            return true;
        }
        checkGpuOp(gpu.textureImage2dRgba(w, h, px.data(), argInt(3, 1) != 0), gpu, out, true);
        return true;
    }
    if (name == "glDeleteTexture") {
        gpu.deleteTexture(static_cast<uint32_t>(argInt(0)));
        return true;
    }

    if (name == "glDrawArrays") {
        checkGpuOp(gpu.drawArrays(static_cast<uint32_t>(argInt(0)), argInt(1), argInt(2)), gpu, out, true);
        return true;
    }
    if (name == "glDrawElements") {
        const int32_t off = argInt(3);
        if (off < 0) {
            out.ok = false;
            out.thrownObject = NokiaJvmInterpreter::makeExceptionObject("java/lang/IllegalArgumentException", "GPU ERROR: negative element offset");
            out.errorMessage = "GPU ERROR: negative element offset";
            return true;
        }
        checkGpuOp(
            gpu.drawElements(
                static_cast<uint32_t>(argInt(0)),
                argInt(1),
                static_cast<uint32_t>(argInt(2, NOKIA_GPU_UNSIGNED_SHORT)),
                static_cast<size_t>(off)
            ),
            gpu,
            out,
            true
        );
        return true;
    }
    if (name == "readFramebuffer") {
        std::vector<uint32_t> rgba;
        int32_t w = 0, h = 0;
        if (!checkGpuOp(gpu.readFramebufferRgba(rgba, w, h), gpu, out, true)) {
            return true;
        }
        auto arr = std::make_shared<JvmArrayInstance>();
        arr->elemType = 'I';
        arr->elements.resize(rgba.size());
        for (size_t i = 0; i < rgba.size(); ++i) {
            arr->elements[i] = JvmValue::ofInt(static_cast<int32_t>(rgba[i]));
        }
        out.returnValue = JvmValue::ofArray(std::move(arr));
        return true;
    }

    out.ok = false;
    const std::string msg = "GPU ERROR: Unsupported GLES30 method " + name;
    out.thrownObject = NokiaJvmInterpreter::makeExceptionObject("java/lang/UnsupportedOperationException", msg);
    out.errorMessage = msg;
    return true;
}

} // namespace nokia
