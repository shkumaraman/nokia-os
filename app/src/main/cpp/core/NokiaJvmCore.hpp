#ifndef NOKIA_JVM_CORE_HPP
#define NOKIA_JVM_CORE_HPP

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace nokia {

static constexpr uint16_t kJvmAccStatic = 0x0008u;
static constexpr uint16_t kJvmAccNative = 0x0100u;
static constexpr uint16_t kJvmAccAbstract = 0x0400u;

enum class JvmConstantTag : uint8_t {
    EMPTY = 0,
    UTF8 = 1,
    INT = 3,
    FLOAT = 4,
    LONG = 5,
    DOUBLE = 6,
    CLASS_REF = 7,
    STRING_REF = 8,
    FIELD_REF = 9,
    METHOD_REF = 10,
    INTERFACE_METHOD_REF = 11,
    NAME_AND_TYPE = 12
};

struct JvmConstantEntry {
    JvmConstantTag tag = JvmConstantTag::EMPTY;
    int32_t intVal = 0;
    float floatVal = 0.0f;
    int64_t longVal = 0;
    double doubleVal = 0.0;
    uint16_t index1 = 0;
    uint16_t index2 = 0;
    std::string utf8;
};

struct JvmExceptionHandler {
    uint16_t startPc = 0;
    uint16_t endPc = 0;
    uint16_t handlerPc = 0;
    std::string catchType; // empty = catch-all / finally
};

struct JvmCodeAttribute {
    uint16_t maxStack = 0;
    uint16_t maxLocals = 0;
    std::vector<uint8_t> code;
    std::vector<JvmExceptionHandler> exceptions;
};

enum class JvmConstValueKind : uint8_t {
    NONE = 0,
    INT = 1,
    FLOAT = 2,
    LONG = 3,
    DOUBLE = 4,
    STRING = 5
};

struct JvmFieldInfo {
    uint16_t accessFlags = 0;
    std::string name;
    std::string descriptor;
    JvmConstValueKind constKind = JvmConstValueKind::NONE;
    int32_t constInt = 0;
    float constFloat = 0.0f;
    int64_t constLong = 0;
    double constDouble = 0.0;
    std::string constString;

    [[nodiscard]] bool isStatic() const noexcept { return (accessFlags & kJvmAccStatic) != 0u; }
};

struct JvmMethodInfo {
    std::string owner;
    uint16_t accessFlags = 0;
    std::string name;
    std::string descriptor;
    bool hasCode = false;
    JvmCodeAttribute code;

    [[nodiscard]] bool isStatic() const noexcept { return (accessFlags & kJvmAccStatic) != 0u; }
    [[nodiscard]] bool isNative() const noexcept { return (accessFlags & kJvmAccNative) != 0u; }
    [[nodiscard]] bool isAbstract() const noexcept { return (accessFlags & kJvmAccAbstract) != 0u; }
};

struct JvmMemberRef {
    std::string owner;
    std::string name;
    std::string descriptor;
};

struct JvmClassFile {
    std::string name;
    std::string superName; // empty for java/lang/Object
    std::vector<std::string> interfaces;
    uint16_t accessFlags = 0;
    std::vector<JvmConstantEntry> constantPool;
    std::vector<JvmFieldInfo> fields;
    std::vector<JvmMethodInfo> methods;

    [[nodiscard]] std::string getUtf8(size_t index) const;
    [[nodiscard]] std::string getClassName(size_t index) const;
    [[nodiscard]] bool getMemberRef(size_t index, JvmMemberRef& outRef) const;
    [[nodiscard]] const JvmMethodInfo* findMethod(const std::string& mName, const std::string& mDesc) const;
    [[nodiscard]] const JvmFieldInfo* findField(const std::string& fName, const std::string& fDesc) const;
};

/**
 * Pure C++20 Nokia S40 OS CLDC 1.1 / MIDP 2.0 JVM Class Parser, Descriptor Engine,
 * MIDP Key Map, and Class Hierarchy utilities.
 * Zero dependency on Android SDK, JNI, or Kotlin.
 */
class NokiaJvmCore {
public:
    static constexpr uint32_t kClassMagic = 0xCAFEBABEu;
    static constexpr uint32_t kSerializedMagic = 0x4E4A4346u; // 'NJCF'

    [[nodiscard]] static bool parseClassFile(
        const uint8_t* bytes,
        size_t size,
        JvmClassFile& outClass,
        std::string& outError
    );

    [[nodiscard]] static std::vector<uint8_t> serializeClassFile(const JvmClassFile& cf);

    [[nodiscard]] static int32_t countMethodArgs(const std::string& descriptor);
    [[nodiscard]] static std::vector<std::string> methodArgTypes(const std::string& descriptor);
    [[nodiscard]] static std::string methodReturnType(const std::string& descriptor);
    [[nodiscard]] static bool isWideDescriptor(char typeChar) noexcept;

    [[nodiscard]] static int32_t midpKeyToGameAction(int32_t keyCode) noexcept;
    [[nodiscard]] static int32_t midpGameActionToKeyCode(int32_t action) noexcept;
    [[nodiscard]] static std::string midpKeyName(int32_t keyCode);

    [[nodiscard]] static std::string hostSuperClass(const std::string& internalName);
};

} // namespace nokia

#endif // NOKIA_JVM_CORE_HPP
