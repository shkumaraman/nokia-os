#ifndef NOKIA_JVM_GLES_BINDING_HPP
#define NOKIA_JVM_GLES_BINDING_HPP

#include "NokiaGpuEngine.hpp"
#include "NokiaJvmInterpreter.hpp"

#include <string>
#include <vector>

namespace nokia {

inline constexpr const char* kNokiaGles30Class = "com/nokia/os/gl/GLES30";

bool tryReadGles30StaticField(
    const std::string& normalizedOwner,
    const std::string& fieldName,
    JvmValue& outValue
);

bool tryInvokeGles30Method(
    NokiaGpuEngine& gpu,
    const std::string& normalizedOwner,
    const std::string& methodName,
    const std::string& descriptor,
    const std::vector<JvmValue>& args,
    JvmExecResult& outResult
);

} // namespace nokia

#endif // NOKIA_JVM_GLES_BINDING_HPP
