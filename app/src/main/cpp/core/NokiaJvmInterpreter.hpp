#ifndef NOKIA_JVM_INTERPRETER_HPP
#define NOKIA_JVM_INTERPRETER_HPP

#include "NokiaJvmCore.hpp"

#include <cstdint>
#include <memory>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

namespace nokia {

struct JvmObjectInstance;
struct JvmArrayInstance;

enum class JvmValueKind : uint8_t {
    NULL_REF = 0,
    INT = 1,
    LONG = 2,
    FLOAT = 3,
    DOUBLE = 4,
    STRING = 5,
    OBJECT = 6,
    ARRAY = 7
};

struct JvmValue {
    JvmValueKind kind = JvmValueKind::NULL_REF;
    int32_t intVal = 0;
    int64_t longVal = 0;
    float floatVal = 0.0f;
    double doubleVal = 0.0;
    std::string strVal;
    std::shared_ptr<JvmObjectInstance> objVal;
    std::shared_ptr<JvmArrayInstance> arrVal;

    [[nodiscard]] static JvmValue nullRef() noexcept { return JvmValue{}; }
    [[nodiscard]] static JvmValue ofInt(int32_t v) noexcept {
        JvmValue out; out.kind = JvmValueKind::INT; out.intVal = v; return out;
    }
    [[nodiscard]] static JvmValue ofLong(int64_t v) noexcept {
        JvmValue out; out.kind = JvmValueKind::LONG; out.longVal = v; return out;
    }
    [[nodiscard]] static JvmValue ofFloat(float v) noexcept {
        JvmValue out; out.kind = JvmValueKind::FLOAT; out.floatVal = v; return out;
    }
    [[nodiscard]] static JvmValue ofDouble(double v) noexcept {
        JvmValue out; out.kind = JvmValueKind::DOUBLE; out.doubleVal = v; return out;
    }
    [[nodiscard]] static JvmValue ofString(std::string v) {
        JvmValue out; out.kind = JvmValueKind::STRING; out.strVal = std::move(v); return out;
    }
    [[nodiscard]] static JvmValue ofObject(std::shared_ptr<JvmObjectInstance> v) {
        JvmValue out;
        if (v) { out.kind = JvmValueKind::OBJECT; out.objVal = std::move(v); }
        return out;
    }
    [[nodiscard]] static JvmValue ofArray(std::shared_ptr<JvmArrayInstance> v) {
        JvmValue out;
        if (v) { out.kind = JvmValueKind::ARRAY; out.arrVal = std::move(v); }
        return out;
    }

    [[nodiscard]] bool isNull() const noexcept { return kind == JvmValueKind::NULL_REF; }
    [[nodiscard]] bool isWide() const noexcept { return kind == JvmValueKind::LONG || kind == JvmValueKind::DOUBLE; }

    [[nodiscard]] int32_t asInt() const noexcept {
        switch (kind) {
            case JvmValueKind::INT: return intVal;
            case JvmValueKind::LONG: return static_cast<int32_t>(longVal);
            case JvmValueKind::FLOAT: return static_cast<int32_t>(floatVal);
            case JvmValueKind::DOUBLE: return static_cast<int32_t>(doubleVal);
            default: return 0;
        }
    }

    [[nodiscard]] int64_t asLong() const noexcept {
        switch (kind) {
            case JvmValueKind::LONG: return longVal;
            case JvmValueKind::INT: return static_cast<int64_t>(intVal);
            case JvmValueKind::FLOAT: return static_cast<int64_t>(floatVal);
            case JvmValueKind::DOUBLE: return static_cast<int64_t>(doubleVal);
            default: return 0;
        }
    }

    [[nodiscard]] float asFloat() const noexcept {
        switch (kind) {
            case JvmValueKind::FLOAT: return floatVal;
            case JvmValueKind::INT: return static_cast<float>(intVal);
            case JvmValueKind::LONG: return static_cast<float>(longVal);
            case JvmValueKind::DOUBLE: return static_cast<float>(doubleVal);
            default: return 0.0f;
        }
    }

    [[nodiscard]] double asDouble() const noexcept {
        switch (kind) {
            case JvmValueKind::DOUBLE: return doubleVal;
            case JvmValueKind::FLOAT: return static_cast<double>(floatVal);
            case JvmValueKind::INT: return static_cast<double>(intVal);
            case JvmValueKind::LONG: return static_cast<double>(longVal);
            default: return 0.0;
        }
    }

    [[nodiscard]] bool sameRef(const JvmValue& other) const noexcept {
        if (kind != other.kind) return false;
        switch (kind) {
            case JvmValueKind::NULL_REF: return true;
            case JvmValueKind::OBJECT: return objVal.get() == other.objVal.get();
            case JvmValueKind::ARRAY: return arrVal.get() == other.arrVal.get();
            case JvmValueKind::STRING: return strVal == other.strVal;
            case JvmValueKind::INT: return intVal == other.intVal;
            case JvmValueKind::LONG: return longVal == other.longVal;
            case JvmValueKind::FLOAT: return floatVal == other.floatVal;
            case JvmValueKind::DOUBLE: return doubleVal == other.doubleVal;
            default: return false;
        }
    }
};

struct JvmObjectInstance {
    std::string className;
    std::unordered_map<std::string, JvmValue> fields;
    int64_t nativeHandle = 0;
};

struct JvmArrayInstance {
    char elemType = 'L'; // I, J, F, D, B, Z, C, S, L
    std::vector<JvmValue> elements;
};

struct JvmHostCallResult {
    bool handled = false;
    JvmValue returnValue = JvmValue::nullRef();
    bool threwException = false;
    std::shared_ptr<JvmObjectInstance> thrownObject;
};

struct JvmExecResult {
    bool ok = true;
    JvmValue returnValue = JvmValue::nullRef();
    std::shared_ptr<JvmObjectInstance> thrownObject;
    std::string errorMessage;
    bool stepLimitExceeded = false;
};

/**
 * Portable host interface for CLDC 1.1 / MIDP 2.0 / Nokia UI APIs.
 * Lets NokiaJvmInterpreter execute cleanly on both embedded Linux and Android hosts.
 */
class INokiaJvmHost {
public:
    virtual ~INokiaJvmHost() = default;
    virtual const JvmClassFile* loadClass(const std::string& internalName) = 0;
    virtual bool isSubclassOf(const std::string& subName, const std::string& superName) = 0;
    virtual JvmHostCallResult invokeHostMethod(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor,
        const JvmValue& receiver,
        const std::vector<JvmValue>& args,
        bool isStatic,
        bool isSpecial
    ) = 0;
    virtual JvmHostCallResult readHostStaticField(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor
    ) = 0;
    virtual void onUnsupportedCall(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor
    ) = 0;
};

/**
 * Pure C++20 stack-based CLDC 1.1 / MIDP 2.0 JVM bytecode interpreter.
 * Enforces a per-call step budget watchdog and safe exception unwinding without native crashes.
 */
class NokiaJvmInterpreter {
public:
    explicit NokiaJvmInterpreter(INokiaJvmHost& host);

    void setMaxStepsPerCall(uint64_t maxSteps) noexcept { maxStepsPerCall_ = maxSteps > 0 ? maxSteps : 600000ULL; }
    [[nodiscard]] uint64_t maxStepsPerCall() const noexcept { return maxStepsPerCall_; }
    [[nodiscard]] uint64_t totalStepsExecuted() const noexcept { return totalStepsExecuted_; }

    JvmExecResult ensureClassInitialized(const std::string& className);
    std::shared_ptr<JvmObjectInstance> newInstance(const std::string& className);

    JvmExecResult invokeStatic(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor,
        const std::vector<JvmValue>& args = {}
    );
    JvmExecResult invokeVirtual(
        const JvmValue& receiver,
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor,
        const std::vector<JvmValue>& args = {}
    );
    JvmExecResult invokeSpecial(
        const JvmValue& receiver,
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor,
        const std::vector<JvmValue>& args = {}
    );

    [[nodiscard]] static JvmValue defaultValueForDescriptor(const std::string& descriptor);
    [[nodiscard]] static std::shared_ptr<JvmObjectInstance> makeExceptionObject(
        const std::string& className,
        const std::string& message
    );

private:
    struct StepBudget {
        uint64_t limit = 600000ULL;
        uint64_t steps = 0ULL;
    };

    void initInstanceFields(JvmObjectInstance& obj, const std::string& className);
    JvmExecResult ensureClassInitializedInternal(const std::string& className, StepBudget& budget);
    const JvmClassFile* findMethodInHierarchy(
        const std::string& startClass,
        const std::string& name,
        const std::string& descriptor,
        const JvmMethodInfo*& outMethod
    );
    JvmExecResult dispatchMethod(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor,
        const JvmValue& receiver,
        const std::vector<JvmValue>& args,
        bool isStatic,
        bool isSpecial,
        StepBudget& budget
    );
    JvmExecResult executeMethod(
        const JvmClassFile& cf,
        const JvmMethodInfo& method,
        const JvmValue& receiver,
        const std::vector<JvmValue>& args,
        StepBudget& budget
    );
    std::shared_ptr<JvmArrayInstance> allocateMultiArray(
        const std::vector<int32_t>& sizes,
        size_t depth,
        const std::string& descriptor
    );

    INokiaJvmHost& host_;
    std::unordered_map<std::string, std::unordered_map<std::string, JvmValue>> staticFields_;
    std::unordered_set<std::string> initializedClasses_;
    std::unordered_set<std::string> initializingClasses_;
    uint64_t maxStepsPerCall_ = 600000ULL;
    uint64_t totalStepsExecuted_ = 0ULL;
};

} // namespace nokia

#endif // NOKIA_JVM_INTERPRETER_HPP
