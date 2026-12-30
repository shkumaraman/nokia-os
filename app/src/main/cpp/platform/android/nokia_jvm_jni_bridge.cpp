#include <jni.h>
#include <android/log.h>

#include <algorithm>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

#include "../../core/NokiaJvmCore.hpp"
#include "../../core/NokiaJvmInterpreter.hpp"

#define LOG_TAG "NokiaJvmBridge"

namespace {

constexpr uint8_t kTagNull = 0;
constexpr uint8_t kTagInt = 1;
constexpr uint8_t kTagLong = 2;
constexpr uint8_t kTagFloat = 3;
constexpr uint8_t kTagDouble = 4;
constexpr uint8_t kTagString = 5;
constexpr uint8_t kTagObject = 6;
constexpr uint8_t kTagArray = 7;
constexpr uint8_t kTagClassRef = 8;

constexpr uint8_t kHostNotHandled = 0;
constexpr uint8_t kHostHandled = 1;
constexpr uint8_t kHostThrew = 2;
constexpr uint8_t kHostDestroyed = 3;
constexpr uint8_t kHostStepLimit = 4;

constexpr uint8_t kExecOk = 0;
constexpr uint8_t kExecThrew = 1;
constexpr uint8_t kExecDestroyed = 2;
constexpr uint8_t kExecStepLimit = 3;
constexpr uint8_t kExecError = 4;

constexpr int kMaxCodecDepth = 16;

class ByteWriter {
public:
    void writeU1(uint8_t v) { buf_.push_back(v); }
    void writeI2(int16_t v) {
        const auto u = static_cast<uint16_t>(v);
        buf_.push_back(static_cast<uint8_t>((u >> 8) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>(u & 0xFFu));
    }
    void writeI4(int32_t v) {
        const auto u = static_cast<uint32_t>(v);
        buf_.push_back(static_cast<uint8_t>((u >> 24) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>((u >> 16) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>((u >> 8) & 0xFFu));
        buf_.push_back(static_cast<uint8_t>(u & 0xFFu));
    }
    void writeI8(int64_t v) {
        const auto u = static_cast<uint64_t>(v);
        for (int shift = 56; shift >= 0; shift -= 8) {
            buf_.push_back(static_cast<uint8_t>((u >> shift) & 0xFFu));
        }
    }
    void writeF4(float v) {
        uint32_t bits = 0;
        std::memcpy(&bits, &v, sizeof(bits));
        writeI4(static_cast<int32_t>(bits));
    }
    void writeF8(double v) {
        uint64_t bits = 0;
        std::memcpy(&bits, &v, sizeof(bits));
        writeI8(static_cast<int64_t>(bits));
    }
    void writeStr(const std::string& s) {
        writeI4(static_cast<int32_t>(s.size()));
        buf_.insert(buf_.end(), s.begin(), s.end());
    }
    [[nodiscard]] const std::vector<uint8_t>& data() const noexcept { return buf_; }

private:
    std::vector<uint8_t> buf_;
};

class ByteReader {
public:
    ByteReader(const uint8_t* ptr, size_t len) : ptr_(ptr), len_(len) {}

    [[nodiscard]] bool has(size_t n) const noexcept { return pos_ + n <= len_; }
    [[nodiscard]] bool ok() const noexcept { return ok_; }

    uint8_t readU1() {
        if (!has(1)) { ok_ = false; return 0; }
        return ptr_[pos_++];
    }
    int16_t readI2() {
        if (!has(2)) { ok_ = false; return 0; }
        const uint16_t u = (static_cast<uint16_t>(ptr_[pos_]) << 8) |
                           static_cast<uint16_t>(ptr_[pos_ + 1]);
        pos_ += 2;
        return static_cast<int16_t>(u);
    }
    int32_t readI4() {
        if (!has(4)) { ok_ = false; return 0; }
        const uint32_t u = (static_cast<uint32_t>(ptr_[pos_]) << 24) |
                           (static_cast<uint32_t>(ptr_[pos_ + 1]) << 16) |
                           (static_cast<uint32_t>(ptr_[pos_ + 2]) << 8) |
                           static_cast<uint32_t>(ptr_[pos_ + 3]);
        pos_ += 4;
        return static_cast<int32_t>(u);
    }
    int64_t readI8() {
        if (!has(8)) { ok_ = false; return 0; }
        uint64_t u = 0;
        for (int i = 0; i < 8; ++i) {
            u = (u << 8) | static_cast<uint64_t>(ptr_[pos_ + i]);
        }
        pos_ += 8;
        return static_cast<int64_t>(u);
    }
    float readF4() {
        const uint32_t bits = static_cast<uint32_t>(readI4());
        float f = 0.0f;
        std::memcpy(&f, &bits, sizeof(f));
        return f;
    }
    double readF8() {
        const uint64_t bits = static_cast<uint64_t>(readI8());
        double d = 0.0;
        std::memcpy(&d, &bits, sizeof(d));
        return d;
    }
    std::string readStr() {
        const int32_t n = readI4();
        if (!ok_ || n < 0 || !has(static_cast<size_t>(n))) {
            ok_ = false;
            return {};
        }
        std::string s(reinterpret_cast<const char*>(ptr_ + pos_), static_cast<size_t>(n));
        pos_ += static_cast<size_t>(n);
        return s;
    }

private:
    const uint8_t* ptr_;
    size_t len_;
    size_t pos_ = 0;
    bool ok_ = true;
};

std::string fromJString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return out;
}

jbyteArray toJByteArray(JNIEnv* env, const std::vector<uint8_t>& data) {
    jbyteArray arr = env->NewByteArray(static_cast<jsize>(data.size()));
    if (!arr) return nullptr;
    if (!data.empty()) {
        env->SetByteArrayRegion(arr, 0, static_cast<jsize>(data.size()),
                                reinterpret_cast<const jbyte*>(data.data()));
    }
    return arr;
}

std::vector<uint8_t> fromJByteArray(JNIEnv* env, jbyteArray arr) {
    std::vector<uint8_t> out;
    if (!arr) return out;
    const jsize n = env->GetArrayLength(arr);
    if (n <= 0) return out;
    out.resize(static_cast<size_t>(n));
    env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte*>(out.data()));
    return out;
}

struct ScopedJniEnv {
    JavaVM* vm = nullptr;
    JNIEnv* env = nullptr;
    bool didAttach = false;

    explicit ScopedJniEnv(JavaVM* javaVm) : vm(javaVm) {
        if (!vm) return;
        const jint st = vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
        if (st == JNI_EDETACHED) {
            if (vm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
                didAttach = true;
            } else {
                env = nullptr;
            }
        } else if (st != JNI_OK) {
            env = nullptr;
        }
    }

    ~ScopedJniEnv() {
        if (didAttach && vm) {
            vm->DetachCurrentThread();
        }
    }
};

class NativeJvmSession final : public nokia::INokiaJvmHost {
public:
    NativeJvmSession(JavaVM* vm, JNIEnv* env, jobject callbackObj)
        : vm_(vm),
          callbackGlobal_(env->NewGlobalRef(callbackObj)),
          interpreter_(*this) {
        jclass cls = env->GetObjectClass(callbackObj);
        mLoadRawClass_ = env->GetMethodID(cls, "loadRawClassBytes", "(Ljava/lang/String;)[B");
        mIsSubclass_ = env->GetMethodID(cls, "isSubclassOf", "(Ljava/lang/String;Ljava/lang/String;)Z");
        mInvokeHost_ = env->GetMethodID(
            cls,
            "invokeHostMethod",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[B[BZZ)[B"
        );
        mReadStatic_ = env->GetMethodID(
            cls,
            "readHostStaticField",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)[B"
        );
        mUnsupported_ = env->GetMethodID(
            cls,
            "onUnsupportedCall",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V"
        );
        mProgress_ = env->GetMethodID(cls, "onCooperativeProgress", "()Z");
        env->DeleteLocalRef(cls);
    }

    ~NativeJvmSession() override {
        if (callbackGlobal_ && vm_) {
            ScopedJniEnv jni(vm_);
            if (jni.env) {
                jni.env->DeleteGlobalRef(callbackGlobal_);
            }
            callbackGlobal_ = nullptr;
        }
        std::lock_guard<std::mutex> lock(tableMutex_);
        objects_.clear();
        classes_.clear();
        missingClasses_.clear();
    }

    nokia::NokiaJvmInterpreter& interpreter() noexcept { return interpreter_; }

    int64_t registerObject(const std::shared_ptr<nokia::JvmObjectInstance>& obj) {
        if (!obj) return 0;
        if (obj->objId == 0) {
            obj->objId = interpreter_.allocateObjectId();
        }
        std::lock_guard<std::mutex> lock(tableMutex_);
        objects_[obj->objId] = obj;
        return obj->objId;
    }

    std::shared_ptr<nokia::JvmObjectInstance> lookupOrCreateObject(int64_t objId, const std::string& className) {
        if (objId == 0) return nullptr;
        std::lock_guard<std::mutex> lock(tableMutex_);
        auto it = objects_.find(objId);
        if (it != objects_.end()) return it->second;
        auto obj = std::make_shared<nokia::JvmObjectInstance>();
        obj->objId = objId;
        obj->className = className;
        objects_[objId] = obj;
        return obj;
    }

    void encodeValue(ByteWriter& w, const nokia::JvmValue& v, int depth = 0) {
        if (depth > kMaxCodecDepth) {
            w.writeU1(kTagNull);
            return;
        }
        switch (v.kind) {
            case nokia::JvmValueKind::NULL_REF:
                w.writeU1(kTagNull);
                break;
            case nokia::JvmValueKind::INT:
                w.writeU1(kTagInt);
                w.writeI4(v.intVal);
                break;
            case nokia::JvmValueKind::LONG:
                w.writeU1(kTagLong);
                w.writeI8(v.longVal);
                break;
            case nokia::JvmValueKind::FLOAT:
                w.writeU1(kTagFloat);
                w.writeF4(v.floatVal);
                break;
            case nokia::JvmValueKind::DOUBLE:
                w.writeU1(kTagDouble);
                w.writeF8(v.doubleVal);
                break;
            case nokia::JvmValueKind::STRING:
                w.writeU1(kTagString);
                w.writeStr(v.strVal);
                break;
            case nokia::JvmValueKind::OBJECT: {
                if (!v.objVal) {
                    w.writeU1(kTagNull);
                } else {
                    const int64_t id = registerObject(v.objVal);
                    if (v.objVal->className == "java/lang/Class") {
                        auto it = v.objVal->fields.find("__className__:Ljava/lang/String;");
                        if (it != v.objVal->fields.end() && it->second.kind == nokia::JvmValueKind::STRING) {
                            w.writeU1(kTagClassRef);
                            w.writeI8(id);
                            w.writeStr(it->second.strVal);
                            break;
                        }
                    }
                    w.writeU1(kTagObject);
                    w.writeI8(id);
                    w.writeStr(v.objVal->className);
                }
                break;
            }
            case nokia::JvmValueKind::ARRAY: {
                if (!v.arrVal) {
                    w.writeU1(kTagNull);
                } else {
                    w.writeU1(kTagArray);
                    const char t = v.arrVal->elemType;
                    w.writeU1(static_cast<uint8_t>(t));
                    const auto& els = v.arrVal->elements;
                    w.writeI4(static_cast<int32_t>(els.size()));
                    for (const auto& el : els) {
                        switch (t) {
                            case 'B':
                            case 'Z':
                                w.writeU1(static_cast<uint8_t>(el.asInt() & 0xFF));
                                break;
                            case 'C':
                            case 'S':
                                w.writeI2(static_cast<int16_t>(el.asInt()));
                                break;
                            case 'I':
                                w.writeI4(el.asInt());
                                break;
                            case 'F':
                                w.writeF4(el.asFloat());
                                break;
                            case 'J':
                                w.writeI8(el.asLong());
                                break;
                            case 'D':
                                w.writeF8(el.asDouble());
                                break;
                            default:
                                encodeValue(w, el, depth + 1);
                                break;
                        }
                    }
                }
                break;
            }
        }
    }

    nokia::JvmValue decodeValue(ByteReader& r, int depth = 0) {
        if (!r.ok() || depth > kMaxCodecDepth) return nokia::JvmValue::nullRef();
        const uint8_t tag = r.readU1();
        if (!r.ok()) return nokia::JvmValue::nullRef();
        switch (tag) {
            case kTagNull: return nokia::JvmValue::nullRef();
            case kTagInt: return nokia::JvmValue::ofInt(r.readI4());
            case kTagLong: return nokia::JvmValue::ofLong(r.readI8());
            case kTagFloat: return nokia::JvmValue::ofFloat(r.readF4());
            case kTagDouble: return nokia::JvmValue::ofDouble(r.readF8());
            case kTagString: return nokia::JvmValue::ofString(r.readStr());
            case kTagObject: {
                const int64_t id = r.readI8();
                const std::string cls = r.readStr();
                return nokia::JvmValue::ofObject(lookupOrCreateObject(id, cls));
            }
            case kTagClassRef: {
                const int64_t id = r.readI8();
                const std::string targetCls = r.readStr();
                auto obj = lookupOrCreateObject(id, "java/lang/Class");
                if (obj) {
                    obj->fields["__className__:Ljava/lang/String;"] = nokia::JvmValue::ofString(targetCls);
                }
                return nokia::JvmValue::ofObject(obj);
            }
            case kTagArray: {
                const char elemType = static_cast<char>(r.readU1());
                const int32_t count = r.readI4();
                if (!r.ok() || count < 0 || count > 1048576) return nokia::JvmValue::nullRef();
                auto arr = std::make_shared<nokia::JvmArrayInstance>();
                arr->arrId = interpreter_.allocateArrayId();
                arr->elemType = elemType;
                arr->elements.resize(static_cast<size_t>(count));
                for (int32_t i = 0; i < count && r.ok(); ++i) {
                    const size_t idx = static_cast<size_t>(i);
                    switch (elemType) {
                        case 'B':
                            arr->elements[idx] = nokia::JvmValue::ofInt(static_cast<int8_t>(r.readU1()));
                            break;
                        case 'Z':
                            arr->elements[idx] = nokia::JvmValue::ofInt(r.readU1() ? 1 : 0);
                            break;
                        case 'C':
                            arr->elements[idx] = nokia::JvmValue::ofInt(static_cast<uint16_t>(r.readI2()));
                            break;
                        case 'S':
                            arr->elements[idx] = nokia::JvmValue::ofInt(r.readI2());
                            break;
                        case 'I':
                            arr->elements[idx] = nokia::JvmValue::ofInt(r.readI4());
                            break;
                        case 'F':
                            arr->elements[idx] = nokia::JvmValue::ofFloat(r.readF4());
                            break;
                        case 'J':
                            arr->elements[idx] = nokia::JvmValue::ofLong(r.readI8());
                            break;
                        case 'D':
                            arr->elements[idx] = nokia::JvmValue::ofDouble(r.readF8());
                            break;
                        default:
                            arr->elements[idx] = decodeValue(r, depth + 1);
                            break;
                    }
                }
                return nokia::JvmValue::ofArray(std::move(arr));
            }
            default:
                return nokia::JvmValue::nullRef();
        }
    }

    std::vector<nokia::JvmValue> decodeArgsPacket(JNIEnv* env, jbyteArray argsPacket) {
        std::vector<nokia::JvmValue> out;
        if (!argsPacket) return out;
        const auto bytes = fromJByteArray(env, argsPacket);
        if (bytes.empty()) return out;
        ByteReader r(bytes.data(), bytes.size());
        const int32_t count = r.readI4();
        if (!r.ok() || count <= 0 || count > 255) return out;
        out.reserve(static_cast<size_t>(count));
        for (int32_t i = 0; i < count && r.ok(); ++i) {
            out.push_back(decodeValue(r));
        }
        return out;
    }

    const nokia::JvmClassFile* loadClass(const std::string& internalName) override {
        std::string norm = internalName;
        std::replace(norm.begin(), norm.end(), '.', '/');
        {
            std::lock_guard<std::mutex> lock(tableMutex_);
            auto it = classes_.find(norm);
            if (it != classes_.end()) return it->second.get();
            if (missingClasses_.count(norm)) return nullptr;
        }

        ScopedJniEnv jni(vm_);
        if (!jni.env || !mLoadRawClass_) return nullptr;

        jstring jName = jni.env->NewStringUTF(norm.c_str());
        auto rawArr = static_cast<jbyteArray>(jni.env->CallObjectMethod(callbackGlobal_, mLoadRawClass_, jName));
        jni.env->DeleteLocalRef(jName);
        if (jni.env->ExceptionCheck()) {
            jni.env->ExceptionClear();
            return nullptr;
        }
        if (!rawArr) {
            std::lock_guard<std::mutex> lock(tableMutex_);
            missingClasses_.insert(norm);
            return nullptr;
        }
        const auto bytes = fromJByteArray(jni.env, rawArr);
        jni.env->DeleteLocalRef(rawArr);

        auto cf = std::make_unique<nokia::JvmClassFile>();
        std::string err;
        if (!nokia::NokiaJvmCore::parseClassFile(bytes.data(), bytes.size(), *cf, err)) {
            std::lock_guard<std::mutex> lock(tableMutex_);
            missingClasses_.insert(norm);
            return nullptr;
        }

        std::lock_guard<std::mutex> lock(tableMutex_);
        auto* rawPtr = cf.get();
        classes_[norm] = std::move(cf);
        return rawPtr;
    }

    bool isSubclassOf(const std::string& subName, const std::string& superName) override {
        ScopedJniEnv jni(vm_);
        if (!jni.env || !mIsSubclass_) return subName == superName || superName == "java/lang/Object";
        jstring jSub = jni.env->NewStringUTF(subName.c_str());
        jstring jSup = jni.env->NewStringUTF(superName.c_str());
        const jboolean res = jni.env->CallBooleanMethod(callbackGlobal_, mIsSubclass_, jSub, jSup);
        jni.env->DeleteLocalRef(jSub);
        jni.env->DeleteLocalRef(jSup);
        if (jni.env->ExceptionCheck()) {
            jni.env->ExceptionClear();
            return false;
        }
        return res == JNI_TRUE;
    }

    nokia::JvmHostCallResult invokeHostMethod(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor,
        const nokia::JvmValue& receiver,
        const std::vector<nokia::JvmValue>& args,
        bool isStatic,
        bool isSpecial
    ) override {
        nokia::JvmHostCallResult out;
        ScopedJniEnv jni(vm_);
        if (!jni.env || !mInvokeHost_) return out;

        ByteWriter aw;
        aw.writeI4(static_cast<int32_t>(args.size()));
        for (const auto& a : args) {
            encodeValue(aw, a);
        }

        ByteWriter rw;
        if (!isStatic) {
            encodeValue(rw, receiver);
        }

        jstring jOwner = jni.env->NewStringUTF(owner.c_str());
        jstring jName = jni.env->NewStringUTF(name.c_str());
        jstring jDesc = jni.env->NewStringUTF(descriptor.c_str());
        jbyteArray jReceiver = toJByteArray(jni.env, rw.data());
        jbyteArray jArgs = toJByteArray(jni.env, aw.data());

        auto jResp = static_cast<jbyteArray>(jni.env->CallObjectMethod(
            callbackGlobal_,
            mInvokeHost_,
            jOwner,
            jName,
            jDesc,
            jReceiver,
            jArgs,
            isStatic ? JNI_TRUE : JNI_FALSE,
            isSpecial ? JNI_TRUE : JNI_FALSE
        ));

        jni.env->DeleteLocalRef(jOwner);
        jni.env->DeleteLocalRef(jName);
        jni.env->DeleteLocalRef(jDesc);
        jni.env->DeleteLocalRef(jReceiver);
        jni.env->DeleteLocalRef(jArgs);

        if (jni.env->ExceptionCheck()) {
            jni.env->ExceptionClear();
            out.handled = true;
            out.threwException = true;
            out.thrownObject = nokia::NokiaJvmInterpreter::makeExceptionObject("java/lang/RuntimeException", "JNI host exception");
            return out;
        }
        if (!jResp) return out;

        const auto resp = fromJByteArray(jni.env, jResp);
        jni.env->DeleteLocalRef(jResp);
        if (resp.empty()) return out;

        ByteReader r(resp.data(), resp.size());
        const uint8_t status = r.readU1();
        if (status == kHostNotHandled) {
            return out;
        }
        if (status == kHostDestroyed) {
            out.handled = true;
            out.destroyed = true;
            return out;
        }
        if (status == kHostStepLimit) {
            out.handled = true;
            out.stepLimitExceeded = true;
            return out;
        }
        if (status == kHostThrew) {
            out.handled = true;
            out.threwException = true;
            const auto exVal = decodeValue(r);
            if (exVal.kind == nokia::JvmValueKind::OBJECT && exVal.objVal) {
                out.thrownObject = exVal.objVal;
            } else {
                const std::string msg = (exVal.kind == nokia::JvmValueKind::STRING) ? exVal.strVal : "Host exception";
                out.thrownObject = nokia::NokiaJvmInterpreter::makeExceptionObject("java/lang/RuntimeException", msg);
            }
            return out;
        }
        if (status == kHostHandled) {
            out.handled = true;
            out.returnValue = decodeValue(r);
            const int32_t wbCount = r.readI4();
            if (r.ok() && wbCount > 0) {
                for (int32_t i = 0; i < wbCount && r.ok(); ++i) {
                    const int32_t argIdx = r.readI4();
                    const auto updated = decodeValue(r);
                    if (argIdx >= 0 && static_cast<size_t>(argIdx) < args.size() &&
                        args[static_cast<size_t>(argIdx)].kind == nokia::JvmValueKind::ARRAY &&
                        args[static_cast<size_t>(argIdx)].arrVal &&
                        updated.kind == nokia::JvmValueKind::ARRAY &&
                        updated.arrVal) {
                        auto& dst = args[static_cast<size_t>(argIdx)].arrVal->elements;
                        const auto& src = updated.arrVal->elements;
                        const size_t n = std::min(dst.size(), src.size());
                        for (size_t k = 0; k < n; ++k) {
                            dst[k] = src[k];
                        }
                    }
                }
            }
        }
        return out;
    }

    nokia::JvmHostCallResult readHostStaticField(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor
    ) override {
        nokia::JvmHostCallResult out;
        ScopedJniEnv jni(vm_);
        if (!jni.env || !mReadStatic_) return out;

        jstring jOwner = jni.env->NewStringUTF(owner.c_str());
        jstring jName = jni.env->NewStringUTF(name.c_str());
        jstring jDesc = jni.env->NewStringUTF(descriptor.c_str());
        auto jResp = static_cast<jbyteArray>(jni.env->CallObjectMethod(
            callbackGlobal_, mReadStatic_, jOwner, jName, jDesc
        ));
        jni.env->DeleteLocalRef(jOwner);
        jni.env->DeleteLocalRef(jName);
        jni.env->DeleteLocalRef(jDesc);
        if (jni.env->ExceptionCheck()) {
            jni.env->ExceptionClear();
            return out;
        }
        if (!jResp) return out;
        const auto resp = fromJByteArray(jni.env, jResp);
        jni.env->DeleteLocalRef(jResp);
        if (resp.empty()) return out;
        ByteReader r(resp.data(), resp.size());
        if (r.readU1() == kHostHandled) {
            out.handled = true;
            out.returnValue = decodeValue(r);
        }
        return out;
    }

    void onUnsupportedCall(
        const std::string& owner,
        const std::string& name,
        const std::string& descriptor
    ) override {
        ScopedJniEnv jni(vm_);
        if (!jni.env || !mUnsupported_) return;
        jstring jOwner = jni.env->NewStringUTF(owner.c_str());
        jstring jName = jni.env->NewStringUTF(name.c_str());
        jstring jDesc = jni.env->NewStringUTF(descriptor.c_str());
        jni.env->CallVoidMethod(callbackGlobal_, mUnsupported_, jOwner, jName, jDesc);
        jni.env->DeleteLocalRef(jOwner);
        jni.env->DeleteLocalRef(jName);
        jni.env->DeleteLocalRef(jDesc);
        if (jni.env->ExceptionCheck()) {
            jni.env->ExceptionClear();
        }
    }

    bool onCooperativeProgress() override {
        ScopedJniEnv jni(vm_);
        if (!jni.env || !mProgress_) return true;
        const jboolean cont = jni.env->CallBooleanMethod(callbackGlobal_, mProgress_);
        if (jni.env->ExceptionCheck()) {
            jni.env->ExceptionClear();
            return false;
        }
        return cont == JNI_TRUE;
    }

    jbyteArray packExecResult(JNIEnv* env, const nokia::JvmExecResult& res) {
        ByteWriter w;
        if (res.ok) {
            w.writeU1(kExecOk);
            encodeValue(w, res.returnValue);
        } else if (res.destroyed) {
            w.writeU1(kExecDestroyed);
            w.writeStr(res.errorMessage);
        } else if (res.stepLimitExceeded) {
            w.writeU1(kExecStepLimit);
            w.writeStr(res.errorMessage);
        } else if (res.thrownObject) {
            w.writeU1(kExecThrew);
            encodeValue(w, nokia::JvmValue::ofObject(res.thrownObject));
            w.writeStr(res.errorMessage);
        } else {
            w.writeU1(kExecError);
            w.writeStr(res.errorMessage);
        }
        return toJByteArray(env, w.data());
    }

private:
    JavaVM* vm_ = nullptr;
    jobject callbackGlobal_ = nullptr;
    jmethodID mLoadRawClass_ = nullptr;
    jmethodID mIsSubclass_ = nullptr;
    jmethodID mInvokeHost_ = nullptr;
    jmethodID mReadStatic_ = nullptr;
    jmethodID mUnsupported_ = nullptr;
    jmethodID mProgress_ = nullptr;

    std::mutex tableMutex_;
    std::unordered_map<int64_t, std::shared_ptr<nokia::JvmObjectInstance>> objects_;
    std::unordered_map<std::string, std::unique_ptr<nokia::JvmClassFile>> classes_;
    std::unordered_set<std::string> missingClasses_;

    nokia::NokiaJvmInterpreter interpreter_;
};

std::mutex gSessionsMutex;
std::unordered_map<int64_t, std::shared_ptr<NativeJvmSession>> gSessions;
int64_t gNextSessionHandle = 1;

std::shared_ptr<NativeJvmSession> getSession(jlong handle) {
    std::lock_guard<std::mutex> lock(gSessionsMutex);
    auto it = gSessions.find(static_cast<int64_t>(handle));
    return (it != gSessions.end()) ? it->second : nullptr;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmCreate(
    JNIEnv* env,
    jobject /* thiz */,
    jobject hostCallback
) {
    if (!hostCallback) return 0;
    JavaVM* vm = nullptr;
    if (env->GetJavaVM(&vm) != JNI_OK || !vm) return 0;
    auto session = std::make_shared<NativeJvmSession>(vm, env, hostCallback);
    std::lock_guard<std::mutex> lock(gSessionsMutex);
    const int64_t handle = gNextSessionHandle++;
    gSessions[handle] = std::move(session);
    return static_cast<jlong>(handle);
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmDestroy(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    std::shared_ptr<NativeJvmSession> doomed;
    {
        std::lock_guard<std::mutex> lock(gSessionsMutex);
        auto it = gSessions.find(static_cast<int64_t>(handle));
        if (it != gSessions.end()) {
            doomed = std::move(it->second);
            gSessions.erase(it);
        }
    }
    doomed.reset();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmResetStepBudget(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto session = getSession(handle);
    if (session) session->interpreter().resetActiveStepBudget();
}

JNIEXPORT void JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmSetMaxSteps(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle,
    jint maxSteps
) {
    auto session = getSession(handle);
    if (session && maxSteps > 0) {
        session->interpreter().setMaxStepsPerCall(static_cast<uint64_t>(maxSteps));
    }
}

JNIEXPORT jlong JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmTotalSteps(
    JNIEnv* /* env */,
    jobject /* thiz */,
    jlong handle
) {
    auto session = getSession(handle);
    return session ? static_cast<jlong>(session->interpreter().totalStepsExecuted()) : 0;
}

JNIEXPORT jlong JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmNewInstance(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jstring className
) {
    auto session = getSession(handle);
    if (!session) return 0;
    auto obj = session->interpreter().newInstance(fromJString(env, className));
    return static_cast<jlong>(session->registerObject(obj));
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmInvokeVirtual(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jlong objId,
    jstring owner,
    jstring name,
    jstring desc,
    jbyteArray argsPacket
) {
    auto session = getSession(handle);
    if (!session) return nullptr;
    const std::string ownerStr = fromJString(env, owner);
    auto obj = session->lookupOrCreateObject(static_cast<int64_t>(objId), ownerStr);
    const auto args = session->decodeArgsPacket(env, argsPacket);
    const auto res = session->interpreter().invokeVirtual(
        nokia::JvmValue::ofObject(obj),
        ownerStr,
        fromJString(env, name),
        fromJString(env, desc),
        args
    );
    return session->packExecResult(env, res);
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmInvokeSpecial(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jlong objId,
    jstring owner,
    jstring name,
    jstring desc,
    jbyteArray argsPacket
) {
    auto session = getSession(handle);
    if (!session) return nullptr;
    const std::string ownerStr = fromJString(env, owner);
    auto obj = session->lookupOrCreateObject(static_cast<int64_t>(objId), ownerStr);
    const auto args = session->decodeArgsPacket(env, argsPacket);
    const auto res = session->interpreter().invokeSpecial(
        nokia::JvmValue::ofObject(obj),
        ownerStr,
        fromJString(env, name),
        fromJString(env, desc),
        args
    );
    return session->packExecResult(env, res);
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_nativeos_NokiaNativeBridge_nativeJvmVmInvokeStatic(
    JNIEnv* env,
    jobject /* thiz */,
    jlong handle,
    jstring owner,
    jstring name,
    jstring desc,
    jbyteArray argsPacket
) {
    auto session = getSession(handle);
    if (!session) return nullptr;
    const auto args = session->decodeArgsPacket(env, argsPacket);
    const auto res = session->interpreter().invokeStatic(
        fromJString(env, owner),
        fromJString(env, name),
        fromJString(env, desc),
        args
    );
    return session->packExecResult(env, res);
}

} // extern "C"
