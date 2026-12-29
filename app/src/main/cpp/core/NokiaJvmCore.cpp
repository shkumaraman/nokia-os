#include "NokiaJvmCore.hpp"

#include <algorithm>
#include <cstring>

namespace nokia {

namespace {

class BigEndianReader {
public:
    BigEndianReader(const uint8_t* data, size_t size) noexcept
        : data_(data), size_(size), pos_(0) {}

    [[nodiscard]] size_t remaining() const noexcept { return (pos_ <= size_) ? (size_ - pos_) : 0u; }

    bool readU1(uint8_t& out) noexcept {
        if (remaining() < 1u) return false;
        out = data_[pos_++];
        return true;
    }

    bool readU2(uint16_t& out) noexcept {
        if (remaining() < 2u) return false;
        out = static_cast<uint16_t>((static_cast<uint16_t>(data_[pos_]) << 8u) |
                                    static_cast<uint16_t>(data_[pos_ + 1u]));
        pos_ += 2u;
        return true;
    }

    bool readU4(uint32_t& out) noexcept {
        if (remaining() < 4u) return false;
        out = (static_cast<uint32_t>(data_[pos_]) << 24u) |
              (static_cast<uint32_t>(data_[pos_ + 1u]) << 16u) |
              (static_cast<uint32_t>(data_[pos_ + 2u]) << 8u) |
              static_cast<uint32_t>(data_[pos_ + 3u]);
        pos_ += 4u;
        return true;
    }

    bool readI4(int32_t& out) noexcept {
        uint32_t raw = 0;
        if (!readU4(raw)) return false;
        std::memcpy(&out, &raw, sizeof(out));
        return true;
    }

    bool readI8(int64_t& out) noexcept {
        uint32_t hi = 0;
        uint32_t lo = 0;
        if (!readU4(hi) || !readU4(lo)) return false;
        const uint64_t raw = (static_cast<uint64_t>(hi) << 32u) | static_cast<uint64_t>(lo);
        std::memcpy(&out, &raw, sizeof(out));
        return true;
    }

    bool readF4(float& out) noexcept {
        uint32_t raw = 0;
        if (!readU4(raw)) return false;
        std::memcpy(&out, &raw, sizeof(out));
        return true;
    }

    bool readF8(double& out) noexcept {
        uint32_t hi = 0;
        uint32_t lo = 0;
        if (!readU4(hi) || !readU4(lo)) return false;
        const uint64_t raw = (static_cast<uint64_t>(hi) << 32u) | static_cast<uint64_t>(lo);
        std::memcpy(&out, &raw, sizeof(out));
        return true;
    }

    bool readBytes(size_t count, std::vector<uint8_t>& out) {
        if (count > remaining()) return false;
        out.assign(data_ + pos_, data_ + pos_ + count);
        pos_ += count;
        return true;
    }

    bool readRawSlice(size_t count, const uint8_t*& outPtr) noexcept {
        if (count > remaining()) return false;
        outPtr = data_ + pos_;
        pos_ += count;
        return true;
    }

    bool skip(size_t count) noexcept {
        if (count > remaining()) return false;
        pos_ += count;
        return true;
    }

    bool readModifiedUtf8(std::string& out) {
        uint16_t len = 0;
        if (!readU2(len)) return false;
        if (len > remaining()) return false;
        out.assign(reinterpret_cast<const char*>(data_ + pos_), len);
        pos_ += len;
        return true;
    }

private:
    const uint8_t* data_;
    size_t size_;
    size_t pos_;
};

class BinaryWriter {
public:
    void writeU1(uint8_t v) { buf_.push_back(v); }

    void writeU2(uint16_t v) {
        buf_.push_back(static_cast<uint8_t>((v >> 8u) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>(v & 0xFFu));
    }

    void writeU4(uint32_t v) {
        buf_.push_back(static_cast<uint8_t>((v >> 24u) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>((v >> 16u) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>((v >> 8u) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>(v & 0xFFu));
    }

    void writeI4(int32_t v) {
        uint32_t raw = 0;
        std::memcpy(&raw, &v, sizeof(raw));
        writeU4(raw);
    }

    void writeI8(int64_t v) {
        uint64_t raw = 0;
        std::memcpy(&raw, &v, sizeof(raw));
        writeU4(static_cast<uint32_t>((raw >> 32u) & 0xFFFFFFFFu));
        writeU4(static_cast<uint32_t>(raw & 0xFFFFFFFFu));
    }

    void writeF4(float v) {
        uint32_t raw = 0;
        std::memcpy(&raw, &v, sizeof(raw));
        writeU4(raw);
    }

    void writeF8(double v) {
        uint64_t raw = 0;
        std::memcpy(&raw, &v, sizeof(raw));
        writeU4(static_cast<uint32_t>((raw >> 32u) & 0xFFFFFFFFu));
        writeU4(static_cast<uint32_t>(raw & 0xFFFFFFFFu));
    }

    void writeString(const std::string& s) {
        const uint32_t len = static_cast<uint32_t>(std::min<size_t>(s.size(), 0x7FFFFFFFu));
        writeU4(len);
        buf_.insert(buf_.end(), s.data(), s.data() + len);
    }

    void writeBytes(const std::vector<uint8_t>& bytes) {
        const uint32_t len = static_cast<uint32_t>(bytes.size());
        writeU4(len);
        buf_.insert(buf_.end(), bytes.begin(), bytes.end());
    }

    [[nodiscard]] std::vector<uint8_t> take() { return std::move(buf_); }

private:
    std::vector<uint8_t> buf_;
};

bool parseCodeAttribute(
    const uint8_t* data,
    size_t size,
    const JvmClassFile& cf,
    JvmCodeAttribute& outCode,
    std::string& outError
) {
    BigEndianReader r(data, size);
    uint16_t rawMaxStack = 0;
    uint16_t rawMaxLocals = 0;
    uint32_t codeLen = 0;
    if (!r.readU2(rawMaxStack) || !r.readU2(rawMaxLocals) || !r.readU4(codeLen)) {
        outError = "Truncated Code attribute header";
        return false;
    }
    if (codeLen > size || codeLen > r.remaining()) {
        outError = "Invalid bytecode length";
        return false;
    }
    outCode.maxStack = std::min<uint16_t>(rawMaxStack, 4096u);
    outCode.maxLocals = std::min<uint16_t>(rawMaxLocals, 4096u);
    if (!r.readBytes(codeLen, outCode.code)) {
        outError = "Truncated bytecode body";
        return false;
    }
    uint16_t exLen = 0;
    if (!r.readU2(exLen)) {
        outError = "Truncated exception table length";
        return false;
    }
    if (static_cast<size_t>(exLen) * 8u > r.remaining()) {
        outError = "Invalid exception table length";
        return false;
    }
    outCode.exceptions.reserve(exLen);
    for (uint16_t i = 0; i < exLen; ++i) {
        JvmExceptionHandler h;
        uint16_t catchIdx = 0;
        if (!r.readU2(h.startPc) || !r.readU2(h.endPc) || !r.readU2(h.handlerPc) || !r.readU2(catchIdx)) {
            outError = "Truncated exception handler entry";
            return false;
        }
        if (catchIdx != 0u) {
            h.catchType = cf.getClassName(catchIdx);
        }
        outCode.exceptions.push_back(std::move(h));
    }
    return true;
}

} // namespace

std::string JvmClassFile::getUtf8(size_t index) const {
    if (index >= constantPool.size()) return {};
    const auto& entry = constantPool[index];
    return (entry.tag == JvmConstantTag::UTF8) ? entry.utf8 : std::string{};
}

std::string JvmClassFile::getClassName(size_t index) const {
    if (index == 0u || index >= constantPool.size()) return {};
    const auto& entry = constantPool[index];
    if (entry.tag != JvmConstantTag::CLASS_REF) return {};
    return getUtf8(entry.index1);
}

bool JvmClassFile::getMemberRef(size_t index, JvmMemberRef& outRef) const {
    if (index == 0u || index >= constantPool.size()) return false;
    const auto& entry = constantPool[index];
    if (entry.tag != JvmConstantTag::FIELD_REF &&
        entry.tag != JvmConstantTag::METHOD_REF &&
        entry.tag != JvmConstantTag::INTERFACE_METHOD_REF) {
        return false;
    }
    if (entry.index2 >= constantPool.size()) return false;
    const auto& nat = constantPool[entry.index2];
    if (nat.tag != JvmConstantTag::NAME_AND_TYPE) return false;
    outRef.owner = getClassName(entry.index1);
    outRef.name = getUtf8(nat.index1);
    outRef.descriptor = getUtf8(nat.index2);
    return true;
}

const JvmMethodInfo* JvmClassFile::findMethod(const std::string& mName, const std::string& mDesc) const {
    for (const auto& m : methods) {
        if (m.name == mName && m.descriptor == mDesc) return &m;
    }
    return nullptr;
}

const JvmFieldInfo* JvmClassFile::findField(const std::string& fName, const std::string& fDesc) const {
    for (const auto& f : fields) {
        if (f.name == fName && f.descriptor == fDesc) return &f;
    }
    return nullptr;
}

bool NokiaJvmCore::parseClassFile(
    const uint8_t* bytes,
    size_t size,
    JvmClassFile& outClass,
    std::string& outError
) {
    outClass = JvmClassFile{};
    outError.clear();
    if (!bytes || size < 10u) {
        outError = "Class buffer is too small";
        return false;
    }

    BigEndianReader r(bytes, size);
    uint32_t magic = 0;
    uint16_t minor = 0;
    uint16_t major = 0;
    uint16_t cpCount = 0;
    if (!r.readU4(magic) || magic != kClassMagic) {
        outError = "Invalid class magic";
        return false;
    }
    if (!r.readU2(minor) || !r.readU2(major) || !r.readU2(cpCount)) {
        outError = "Truncated class header";
        return false;
    }
    if (cpCount < 1u || static_cast<size_t>(cpCount) > size + 16u) {
        outError = "Invalid constant pool count";
        return false;
    }

    outClass.constantPool.resize(cpCount);
    uint32_t idx = 1u;
    while (idx < cpCount) {
        uint8_t tag = 0;
        if (!r.readU1(tag)) {
            outError = "Truncated constant pool tag";
            return false;
        }
        auto& e = outClass.constantPool[idx];
        switch (tag) {
            case 1: // Utf8
                e.tag = JvmConstantTag::UTF8;
                if (!r.readModifiedUtf8(e.utf8)) {
                    outError = "Truncated UTF-8 constant";
                    return false;
                }
                break;
            case 3: // Integer
                e.tag = JvmConstantTag::INT;
                if (!r.readI4(e.intVal)) {
                    outError = "Truncated Int constant";
                    return false;
                }
                break;
            case 4: // Float
                e.tag = JvmConstantTag::FLOAT;
                if (!r.readF4(e.floatVal)) {
                    outError = "Truncated Float constant";
                    return false;
                }
                break;
            case 5: // Long (2 slots)
                e.tag = JvmConstantTag::LONG;
                if (!r.readI8(e.longVal)) {
                    outError = "Truncated Long constant";
                    return false;
                }
                ++idx;
                break;
            case 6: // Double (2 slots)
                e.tag = JvmConstantTag::DOUBLE;
                if (!r.readF8(e.doubleVal)) {
                    outError = "Truncated Double constant";
                    return false;
                }
                ++idx;
                break;
            case 7: // Class
                e.tag = JvmConstantTag::CLASS_REF;
                if (!r.readU2(e.index1)) {
                    outError = "Truncated ClassRef";
                    return false;
                }
                break;
            case 8: // String
                e.tag = JvmConstantTag::STRING_REF;
                if (!r.readU2(e.index1)) {
                    outError = "Truncated StringRef";
                    return false;
                }
                break;
            case 9: // Fieldref
                e.tag = JvmConstantTag::FIELD_REF;
                if (!r.readU2(e.index1) || !r.readU2(e.index2)) {
                    outError = "Truncated FieldRef";
                    return false;
                }
                break;
            case 10: // Methodref
                e.tag = JvmConstantTag::METHOD_REF;
                if (!r.readU2(e.index1) || !r.readU2(e.index2)) {
                    outError = "Truncated MethodRef";
                    return false;
                }
                break;
            case 11: // InterfaceMethodref
                e.tag = JvmConstantTag::INTERFACE_METHOD_REF;
                if (!r.readU2(e.index1) || !r.readU2(e.index2)) {
                    outError = "Truncated InterfaceMethodRef";
                    return false;
                }
                break;
            case 12: // NameAndType
                e.tag = JvmConstantTag::NAME_AND_TYPE;
                if (!r.readU2(e.index1) || !r.readU2(e.index2)) {
                    outError = "Truncated NameAndType";
                    return false;
                }
                break;
            case 15: // MethodHandle
                if (!r.skip(3u)) {
                    outError = "Truncated MethodHandle";
                    return false;
                }
                break;
            case 16: // MethodType
            case 19: // Module
            case 20: // Package
                if (!r.skip(2u)) {
                    outError = "Truncated constant pool entry";
                    return false;
                }
                break;
            case 17: // Dynamic
            case 18: // InvokeDynamic
                if (!r.skip(4u)) {
                    outError = "Truncated InvokeDynamic entry";
                    return false;
                }
                break;
            default:
                outError = "Unsupported constant pool tag: " + std::to_string(tag);
                return false;
        }
        ++idx;
    }

    uint16_t thisIdx = 0;
    uint16_t superIdx = 0;
    uint16_t ifCount = 0;
    if (!r.readU2(outClass.accessFlags) || !r.readU2(thisIdx) || !r.readU2(superIdx) || !r.readU2(ifCount)) {
        outError = "Truncated class metadata";
        return false;
    }
    outClass.name = outClass.getClassName(thisIdx);
    outClass.superName = (superIdx == 0u) ? std::string{} : outClass.getClassName(superIdx);
    if (static_cast<size_t>(ifCount) * 2u > r.remaining()) {
        outError = "Invalid interface count";
        return false;
    }
    outClass.interfaces.reserve(ifCount);
    for (uint16_t i = 0; i < ifCount; ++i) {
        uint16_t ifaceIdx = 0;
        if (!r.readU2(ifaceIdx)) {
            outError = "Truncated interface entry";
            return false;
        }
        outClass.interfaces.push_back(outClass.getClassName(ifaceIdx));
    }

    uint16_t fieldCount = 0;
    if (!r.readU2(fieldCount) || static_cast<size_t>(fieldCount) > size) {
        outError = "Invalid field count";
        return false;
    }
    outClass.fields.reserve(fieldCount);
    for (uint16_t i = 0; i < fieldCount; ++i) {
        JvmFieldInfo f;
        uint16_t nameIdx = 0;
        uint16_t descIdx = 0;
        uint16_t attrCount = 0;
        if (!r.readU2(f.accessFlags) || !r.readU2(nameIdx) || !r.readU2(descIdx) || !r.readU2(attrCount)) {
            outError = "Truncated field info";
            return false;
        }
        f.name = outClass.getUtf8(nameIdx);
        f.descriptor = outClass.getUtf8(descIdx);
        for (uint16_t a = 0; a < attrCount; ++a) {
            uint16_t aNameIdx = 0;
            uint32_t aLen = 0;
            if (!r.readU2(aNameIdx) || !r.readU4(aLen)) {
                outError = "Truncated field attribute header";
                return false;
            }
            if (aLen > size || aLen > r.remaining()) {
                outError = "Invalid field attribute length";
                return false;
            }
            const uint8_t* aPtr = nullptr;
            if (!r.readRawSlice(aLen, aPtr)) {
                outError = "Truncated field attribute body";
                return false;
            }
            if (outClass.getUtf8(aNameIdx) == "ConstantValue" && aLen == 2u) {
                const uint16_t cvIdx = static_cast<uint16_t>((static_cast<uint16_t>(aPtr[0]) << 8u) |
                                                             static_cast<uint16_t>(aPtr[1]));
                if (cvIdx < outClass.constantPool.size()) {
                    const auto& ce = outClass.constantPool[cvIdx];
                    switch (ce.tag) {
                        case JvmConstantTag::INT:
                            f.constKind = JvmConstValueKind::INT;
                            f.constInt = ce.intVal;
                            break;
                        case JvmConstantTag::FLOAT:
                            f.constKind = JvmConstValueKind::FLOAT;
                            f.constFloat = ce.floatVal;
                            break;
                        case JvmConstantTag::LONG:
                            f.constKind = JvmConstValueKind::LONG;
                            f.constLong = ce.longVal;
                            break;
                        case JvmConstantTag::DOUBLE:
                            f.constKind = JvmConstValueKind::DOUBLE;
                            f.constDouble = ce.doubleVal;
                            break;
                        case JvmConstantTag::STRING_REF:
                            f.constKind = JvmConstValueKind::STRING;
                            f.constString = outClass.getUtf8(ce.index1);
                            break;
                        default:
                            break;
                    }
                }
            }
        }
        outClass.fields.push_back(std::move(f));
    }

    uint16_t methodCount = 0;
    if (!r.readU2(methodCount) || static_cast<size_t>(methodCount) > size) {
        outError = "Invalid method count";
        return false;
    }
    outClass.methods.reserve(methodCount);
    for (uint16_t i = 0; i < methodCount; ++i) {
        JvmMethodInfo m;
        m.owner = outClass.name;
        uint16_t nameIdx = 0;
        uint16_t descIdx = 0;
        uint16_t attrCount = 0;
        if (!r.readU2(m.accessFlags) || !r.readU2(nameIdx) || !r.readU2(descIdx) || !r.readU2(attrCount)) {
            outError = "Truncated method info";
            return false;
        }
        m.name = outClass.getUtf8(nameIdx);
        m.descriptor = outClass.getUtf8(descIdx);
        for (uint16_t a = 0; a < attrCount; ++a) {
            uint16_t aNameIdx = 0;
            uint32_t aLen = 0;
            if (!r.readU2(aNameIdx) || !r.readU4(aLen)) {
                outError = "Truncated method attribute header";
                return false;
            }
            if (aLen > size || aLen > r.remaining()) {
                outError = "Invalid method attribute length";
                return false;
            }
            const uint8_t* aPtr = nullptr;
            if (!r.readRawSlice(aLen, aPtr)) {
                outError = "Truncated method attribute body";
                return false;
            }
            if (outClass.getUtf8(aNameIdx) == "Code") {
                if (!parseCodeAttribute(aPtr, aLen, outClass, m.code, outError)) {
                    return false;
                }
                m.hasCode = true;
            }
        }
        outClass.methods.push_back(std::move(m));
    }

    return true;
}

std::vector<uint8_t> NokiaJvmCore::serializeClassFile(const JvmClassFile& cf) {
    BinaryWriter w;
    w.writeU4(kSerializedMagic);
    w.writeString(cf.name);
    w.writeString(cf.superName);
    w.writeU2(cf.accessFlags);

    w.writeU2(static_cast<uint16_t>(cf.interfaces.size()));
    for (const auto& iface : cf.interfaces) {
        w.writeString(iface);
    }

    w.writeU4(static_cast<uint32_t>(cf.constantPool.size()));
    for (const auto& e : cf.constantPool) {
        w.writeU1(static_cast<uint8_t>(e.tag));
        switch (e.tag) {
            case JvmConstantTag::UTF8:
                w.writeString(e.utf8);
                break;
            case JvmConstantTag::INT:
                w.writeI4(e.intVal);
                break;
            case JvmConstantTag::FLOAT:
                w.writeF4(e.floatVal);
                break;
            case JvmConstantTag::LONG:
                w.writeI8(e.longVal);
                break;
            case JvmConstantTag::DOUBLE:
                w.writeF8(e.doubleVal);
                break;
            case JvmConstantTag::CLASS_REF:
            case JvmConstantTag::STRING_REF:
                w.writeU2(e.index1);
                break;
            case JvmConstantTag::FIELD_REF:
            case JvmConstantTag::METHOD_REF:
            case JvmConstantTag::INTERFACE_METHOD_REF:
            case JvmConstantTag::NAME_AND_TYPE:
                w.writeU2(e.index1);
                w.writeU2(e.index2);
                break;
            case JvmConstantTag::EMPTY:
            default:
                break;
        }
    }

    w.writeU2(static_cast<uint16_t>(cf.fields.size()));
    for (const auto& f : cf.fields) {
        w.writeU2(f.accessFlags);
        w.writeString(f.name);
        w.writeString(f.descriptor);
        w.writeU1(static_cast<uint8_t>(f.constKind));
        switch (f.constKind) {
            case JvmConstValueKind::INT: w.writeI4(f.constInt); break;
            case JvmConstValueKind::FLOAT: w.writeF4(f.constFloat); break;
            case JvmConstValueKind::LONG: w.writeI8(f.constLong); break;
            case JvmConstValueKind::DOUBLE: w.writeF8(f.constDouble); break;
            case JvmConstValueKind::STRING: w.writeString(f.constString); break;
            case JvmConstValueKind::NONE:
            default: break;
        }
    }

    w.writeU2(static_cast<uint16_t>(cf.methods.size()));
    for (const auto& m : cf.methods) {
        w.writeU2(m.accessFlags);
        w.writeString(m.name);
        w.writeString(m.descriptor);
        w.writeU1(m.hasCode ? 1u : 0u);
        if (m.hasCode) {
            w.writeU2(m.code.maxStack);
            w.writeU2(m.code.maxLocals);
            w.writeBytes(m.code.code);
            w.writeU2(static_cast<uint16_t>(m.code.exceptions.size()));
            for (const auto& h : m.code.exceptions) {
                w.writeU2(h.startPc);
                w.writeU2(h.endPc);
                w.writeU2(h.handlerPc);
                w.writeString(h.catchType);
            }
        }
    }
    return w.take();
}

int32_t NokiaJvmCore::countMethodArgs(const std::string& descriptor) {
    return static_cast<int32_t>(methodArgTypes(descriptor).size());
}

std::vector<std::string> NokiaJvmCore::methodArgTypes(const std::string& descriptor) {
    std::vector<std::string> result;
    if (descriptor.empty() || descriptor[0] != '(') return result;
    size_t i = 1u;
    while (i < descriptor.size() && descriptor[i] != ')') {
        const size_t start = i;
        if (descriptor[i] == 'L') {
            const size_t end = descriptor.find(';', i);
            if (end == std::string::npos) break;
            i = end + 1u;
        } else if (descriptor[i] == '[') {
            while (i < descriptor.size() && descriptor[i] == '[') ++i;
            if (i < descriptor.size() && descriptor[i] == 'L') {
                const size_t end = descriptor.find(';', i);
                if (end == std::string::npos) break;
                i = end + 1u;
            } else if (i < descriptor.size()) {
                ++i;
            }
        } else {
            ++i;
        }
        result.push_back(descriptor.substr(start, i - start));
    }
    return result;
}

std::string NokiaJvmCore::methodReturnType(const std::string& descriptor) {
    const size_t idx = descriptor.find(')');
    if (idx != std::string::npos && idx + 1u < descriptor.size()) {
        return descriptor.substr(idx + 1u);
    }
    return "V";
}

bool NokiaJvmCore::isWideDescriptor(char typeChar) noexcept {
    return typeChar == 'J' || typeChar == 'D';
}

int32_t NokiaJvmCore::midpKeyToGameAction(int32_t keyCode) noexcept {
    switch (keyCode) {
        case -1: case 50: return 1; // UP / '2'
        case -3: case 52: return 2; // LEFT / '4'
        case -4: case 54: return 5; // RIGHT / '6'
        case -2: case 56: return 6; // DOWN / '8'
        case -5: case 53: return 8; // FIRE / '5'
        case 49: return 9;          // GAME_A / '1'
        case 51: return 10;         // GAME_B / '3'
        case 55: return 11;         // GAME_C / '7'
        case 57: return 12;         // GAME_D / '9'
        default: return 0;
    }
}

int32_t NokiaJvmCore::midpGameActionToKeyCode(int32_t action) noexcept {
    switch (action) {
        case 1: return -1;
        case 2: return -3;
        case 5: return -4;
        case 6: return -2;
        case 8: return -5;
        case 9: return 49;
        case 10: return 51;
        case 11: return 55;
        case 12: return 57;
        default: return 0;
    }
}

std::string NokiaJvmCore::midpKeyName(int32_t keyCode) {
    switch (keyCode) {
        case -1: return "UP";
        case -2: return "DOWN";
        case -3: return "LEFT";
        case -4: return "RIGHT";
        case -5: return "SELECT";
        case -6: return "SOFT1";
        case -7: return "SOFT2";
        case 42: return "*";
        case 35: return "#";
        default:
            if (keyCode >= 48 && keyCode <= 57) {
                return std::to_string(keyCode - 48);
            }
            return "KEY_" + std::to_string(keyCode);
    }
}

std::string NokiaJvmCore::hostSuperClass(const std::string& internalName) {
    if (internalName == "com/nokia/mid/ui/FullCanvas") return "javax/microedition/lcdui/Canvas";
    if (internalName == "javax/microedition/lcdui/game/GameCanvas") return "javax/microedition/lcdui/Canvas";
    if (internalName == "javax/microedition/lcdui/Canvas") return "javax/microedition/lcdui/Displayable";
    if (internalName == "javax/microedition/lcdui/Screen") return "javax/microedition/lcdui/Displayable";
    if (internalName == "javax/microedition/lcdui/Form") return "javax/microedition/lcdui/Screen";
    if (internalName == "javax/microedition/lcdui/List") return "javax/microedition/lcdui/Screen";
    if (internalName == "javax/microedition/lcdui/TextBox") return "javax/microedition/lcdui/Screen";
    if (internalName == "javax/microedition/lcdui/Alert") return "javax/microedition/lcdui/Screen";
    if (internalName == "javax/microedition/lcdui/StringItem") return "javax/microedition/lcdui/Item";
    if (internalName == "javax/microedition/lcdui/ImageItem") return "javax/microedition/lcdui/Item";
    if (internalName == "javax/microedition/lcdui/TextField") return "javax/microedition/lcdui/Item";
    if (internalName == "javax/microedition/lcdui/Gauge") return "javax/microedition/lcdui/Item";
    if (internalName == "java/lang/Exception") return "java/lang/Throwable";
    if (internalName == "java/lang/RuntimeException") return "java/lang/Exception";
    if (internalName == "java/lang/SecurityException") return "java/lang/RuntimeException";
    if (internalName == "java/lang/NullPointerException") return "java/lang/RuntimeException";
    if (internalName == "java/lang/ArrayIndexOutOfBoundsException") return "java/lang/RuntimeException";
    if (internalName == "java/lang/IllegalArgumentException") return "java/lang/RuntimeException";
    if (internalName == "java/lang/NumberFormatException") return "java/lang/IllegalArgumentException";
    if (internalName == "java/io/IOException") return "java/lang/Exception";
    if (internalName == "java/io/ByteArrayInputStream") return "java/io/InputStream";
    if (internalName == "java/io/DataInputStream") return "java/io/InputStream";
    if (internalName == "java/io/ByteArrayOutputStream") return "java/io/OutputStream";
    if (internalName == "java/io/DataOutputStream") return "java/io/OutputStream";
    return {};
}

} // namespace nokia
