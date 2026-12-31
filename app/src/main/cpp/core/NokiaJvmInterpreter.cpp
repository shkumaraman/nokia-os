#include "NokiaJvmInterpreter.hpp"
#include "NokiaGpuEngine.hpp"
#include "NokiaJvmGlesBinding.hpp"

#include <algorithm>
#include <climits>
#include <cmath>
#include <cstdint>

namespace nokia {

namespace {

std::string normalizeClassName(std::string name) {
    std::replace(name.begin(), name.end(), '.', '/');
    return name;
}

thread_local void* gActiveBudgetPtr = nullptr;

struct ScopedActiveBudget {
    void* prev;
    explicit ScopedActiveBudget(void* current) noexcept : prev(gActiveBudgetPtr) {
        gActiveBudgetPtr = current;
    }
    ~ScopedActiveBudget() noexcept {
        gActiveBudgetPtr = prev;
    }
    ScopedActiveBudget(const ScopedActiveBudget&) = delete;
    ScopedActiveBudget& operator=(const ScopedActiveBudget&) = delete;
};

} // namespace

JvmValue NokiaJvmInterpreter::resolveLdcEntry(const JvmClassFile& cf, size_t index) {
    if (index >= cf.constantPool.size()) return JvmValue::nullRef();
    const auto& e = cf.constantPool[index];
    switch (e.tag) {
        case JvmConstantTag::INT: return JvmValue::ofInt(e.intVal);
        case JvmConstantTag::FLOAT: return JvmValue::ofFloat(e.floatVal);
        case JvmConstantTag::LONG: return JvmValue::ofLong(e.longVal);
        case JvmConstantTag::DOUBLE: return JvmValue::ofDouble(e.doubleVal);
        case JvmConstantTag::STRING_REF: return JvmValue::ofString(cf.getUtf8(e.index1));
        case JvmConstantTag::CLASS_REF: {
            auto clsObj = makeObject("java/lang/Class");
            clsObj->fields["__className__:Ljava/lang/String;"] = JvmValue::ofString(cf.getUtf8(e.index1));
            return JvmValue::ofObject(std::move(clsObj));
        }
        default: return JvmValue::nullRef();
    }
}

void NokiaJvmInterpreter::setGpuEngine(std::shared_ptr<NokiaGpuEngine> engine) {
    std::lock_guard<std::mutex> lock(stateMutex_);
    gpuEngine_ = std::move(engine);
}

std::shared_ptr<NokiaGpuEngine> NokiaJvmInterpreter::ensureGpuEngine() {
    std::lock_guard<std::mutex> lock(stateMutex_);
    if (!gpuEngine_) {
        gpuEngine_ = std::make_shared<NokiaGpuEngine>();
    }
    return gpuEngine_;
}

namespace {

JvmValue fieldDefaultConst(const JvmFieldInfo& f) {
    switch (f.constKind) {
        case JvmConstValueKind::INT: return JvmValue::ofInt(f.constInt);
        case JvmConstValueKind::FLOAT: return JvmValue::ofFloat(f.constFloat);
        case JvmConstValueKind::LONG: return JvmValue::ofLong(f.constLong);
        case JvmConstValueKind::DOUBLE: return JvmValue::ofDouble(f.constDouble);
        case JvmConstValueKind::STRING: return JvmValue::ofString(f.constString);
        case JvmConstValueKind::NONE:
        default: return NokiaJvmInterpreter::defaultValueForDescriptor(f.descriptor);
    }
}

uint8_t readU1(const std::vector<uint8_t>& code, size_t pos) noexcept {
    return (pos < code.size()) ? code[pos] : 0u;
}

int8_t readS1(const std::vector<uint8_t>& code, size_t pos) noexcept {
    return static_cast<int8_t>(readU1(code, pos));
}

uint16_t readU2(const std::vector<uint8_t>& code, size_t pos) noexcept {
    return static_cast<uint16_t>((static_cast<uint16_t>(readU1(code, pos)) << 8u) |
                                 static_cast<uint16_t>(readU1(code, pos + 1u)));
}

int16_t readS2(const std::vector<uint8_t>& code, size_t pos) noexcept {
    return static_cast<int16_t>(readU2(code, pos));
}

int32_t readS4(const std::vector<uint8_t>& code, size_t pos) noexcept {
    const uint32_t u = (static_cast<uint32_t>(readU1(code, pos)) << 24u) |
                       (static_cast<uint32_t>(readU1(code, pos + 1u)) << 16u) |
                       (static_cast<uint32_t>(readU1(code, pos + 2u)) << 8u) |
                       static_cast<uint32_t>(readU1(code, pos + 3u));
    return static_cast<int32_t>(u);
}

int32_t compareFloat(float a, float b, int32_t nanResult) noexcept {
    if (std::isnan(a) || std::isnan(b)) return nanResult;
    if (a < b) return -1;
    if (a > b) return 1;
    return 0;
}

int32_t compareDouble(double a, double b, int32_t nanResult) noexcept {
    if (std::isnan(a) || std::isnan(b)) return nanResult;
    if (a < b) return -1;
    if (a > b) return 1;
    return 0;
}

} // namespace

NokiaJvmInterpreter::NokiaJvmInterpreter(INokiaJvmHost& host) : host_(host) {}

JvmValue NokiaJvmInterpreter::defaultValueForDescriptor(const std::string& descriptor) {
    if (descriptor.empty()) return JvmValue::nullRef();
    switch (descriptor[0]) {
        case 'I': case 'B': case 'S': case 'C': case 'Z': return JvmValue::ofInt(0);
        case 'J': return JvmValue::ofLong(0);
        case 'F': return JvmValue::ofFloat(0.0f);
        case 'D': return JvmValue::ofDouble(0.0);
        default: return JvmValue::nullRef();
    }
}

std::shared_ptr<JvmObjectInstance> NokiaJvmInterpreter::makeExceptionObject(
    const std::string& className,
    const std::string& message
) {
    auto ex = std::make_shared<JvmObjectInstance>();
    ex->className = className;
    ex->fields["detailMessage"] = JvmValue::ofString(message);
    return ex;
}

void NokiaJvmInterpreter::resetActiveStepBudget() noexcept {
    if (gActiveBudgetPtr != nullptr) {
        static_cast<StepBudget*>(gActiveBudgetPtr)->steps = 0ULL;
    }
}

std::shared_ptr<JvmObjectInstance> NokiaJvmInterpreter::makeObject(const std::string& className) {
    auto obj = std::make_shared<JvmObjectInstance>();
    obj->objId = allocateObjectId();
    obj->className = normalizeClassName(className);
    return obj;
}

JvmExecResult NokiaJvmInterpreter::ensureClassInitialized(const std::string& className) {
    StepBudget budget{maxStepsPerCall(), 0ULL};
    ScopedActiveBudget guard(&budget);
    return ensureClassInitializedInternal(className, budget);
}

JvmExecResult NokiaJvmInterpreter::ensureClassInitializedInternal(
    const std::string& className,
    StepBudget& budget
) {
    const std::string norm = normalizeClassName(className);
    const std::thread::id self = std::this_thread::get_id();
    {
        std::unique_lock<std::mutex> lock(stateMutex_);
        while (true) {
            if (initializedClasses_.count(norm)) return JvmExecResult{};
            auto it = initializingByThread_.find(norm);
            if (it == initializingByThread_.end()) {
                initializingByThread_[norm] = self;
                break;
            }
            if (it->second == self) {
                return JvmExecResult{}; // reentrant on same thread
            }
            initCv_.wait(lock);
        }
    }

    const JvmClassFile* cf = host_.loadClass(norm);
    if (!cf) {
        std::lock_guard<std::mutex> lock(stateMutex_);
        initializingByThread_.erase(norm);
        initCv_.notify_all();
        return JvmExecResult{};
    }

    {
        std::lock_guard<std::mutex> lock(stateMutex_);
        auto& fieldMap = staticFields_[norm];
        for (const auto& f : cf->fields) {
            if (f.isStatic()) {
                fieldMap[f.name + ":" + f.descriptor] = fieldDefaultConst(f);
            }
        }
    }

    JvmExecResult res;
    if (!cf->superName.empty()) {
        res = ensureClassInitializedInternal(cf->superName, budget);
    }
    if (res.ok) {
        const JvmMethodInfo* clinit = cf->findMethod("<clinit>", "()V");
        if (clinit && clinit->hasCode) {
            res = executeMethod(*cf, *clinit, JvmValue::nullRef(), {}, budget);
        }
    }

    {
        std::lock_guard<std::mutex> lock(stateMutex_);
        initializingByThread_.erase(norm);
        if (res.ok) {
            initializedClasses_.insert(norm);
        }
        initCv_.notify_all();
    }
    return res;
}

NokiaJvmInterpreter::CachedMemberRef NokiaJvmInterpreter::getCachedMemberRef(
    const JvmClassFile& cf,
    uint16_t cpIndex
) {
    {
        std::lock_guard<std::mutex> lock(cacheMutex_);
        auto itCls = memberRefCache_.find(&cf);
        if (itCls != memberRefCache_.end()) {
            auto itRef = itCls->second.find(cpIndex);
            if (itRef != itCls->second.end()) {
                return itRef->second;
            }
        }
    }
    CachedMemberRef cached;
    JvmMemberRef ref;
    if (cf.getMemberRef(cpIndex, ref)) {
        cached.valid = true;
        cached.owner = ref.owner;
        cached.normalizedOwner = normalizeClassName(ref.owner);
        cached.name = ref.name;
        cached.descriptor = ref.descriptor;
        cached.fieldKey = ref.name + ":" + ref.descriptor;
        if (!ref.descriptor.empty() && ref.descriptor[0] == '(') {
            cached.argc = NokiaJvmCore::countMethodArgs(ref.descriptor);
            cached.returnType = NokiaJvmCore::methodReturnType(ref.descriptor);
            cached.isVoid = (cached.returnType == "V");
        }
    }
    std::lock_guard<std::mutex> lock(cacheMutex_);
    return memberRefCache_[&cf].emplace(cpIndex, std::move(cached)).first->second;
}

const std::vector<std::string>& NokiaJvmInterpreter::getCachedArgTypes(
    const std::string& descriptor
) {
    std::lock_guard<std::mutex> lock(cacheMutex_);
    auto it = argTypesCache_.find(descriptor);
    if (it != argTypesCache_.end()) return it->second;
    return argTypesCache_.emplace(descriptor, NokiaJvmCore::methodArgTypes(descriptor)).first->second;
}

void NokiaJvmInterpreter::initInstanceFields(JvmObjectInstance& obj, const std::string& className) {
    const std::string norm = normalizeClassName(className);
    std::vector<std::pair<std::string, JvmValue>> tmpl;
    bool hit = false;
    {
        std::lock_guard<std::mutex> lock(cacheMutex_);
        auto it = fieldTemplateCache_.find(norm);
        if (it != fieldTemplateCache_.end()) {
            tmpl = it->second;
            hit = true;
        }
    }
    if (!hit) {
        std::vector<const JvmClassFile*> chain;
        std::unordered_set<std::string> visited;
        std::string cur = norm;
        while (!cur.empty() && visited.insert(cur).second) {
            const JvmClassFile* cf = host_.loadClass(cur);
            if (!cf) break;
            chain.push_back(cf);
            cur = cf->superName;
        }
        std::unordered_set<std::string> seenKeys;
        for (auto it = chain.rbegin(); it != chain.rend(); ++it) {
            for (const auto& f : (*it)->fields) {
                if (!f.isStatic()) {
                    const std::string key = f.name + ":" + f.descriptor;
                    if (seenKeys.insert(key).second) {
                        tmpl.emplace_back(key, defaultValueForDescriptor(f.descriptor));
                    }
                }
            }
        }
        std::lock_guard<std::mutex> lock(cacheMutex_);
        fieldTemplateCache_.emplace(norm, tmpl);
    }
    std::lock_guard<std::mutex> lock(objectFieldsMutex_);
    for (const auto& [k, v] : tmpl) {
        if (obj.fields.find(k) == obj.fields.end()) {
            obj.fields.emplace(k, v);
        }
    }
}

std::shared_ptr<JvmObjectInstance> NokiaJvmInterpreter::newInstance(const std::string& className) {
    const std::string norm = normalizeClassName(className);
    (void)ensureClassInitialized(norm);
    auto obj = makeObject(norm);
    initInstanceFields(*obj, norm);
    return obj;
}

const JvmClassFile* NokiaJvmInterpreter::findMethodInHierarchy(
    const std::string& startClass,
    const std::string& name,
    const std::string& descriptor,
    const JvmMethodInfo*& outMethod
) {
    outMethod = nullptr;
    const std::string normStart = normalizeClassName(startClass);
    const std::string cacheKey = normStart + "#" + name + descriptor;
    {
        std::lock_guard<std::mutex> lock(cacheMutex_);
        auto it = methodCache_.find(cacheKey);
        if (it != methodCache_.end()) {
            outMethod = it->second.method;
            return it->second.ownerClass;
        }
    }
    std::string cur = normStart;
    std::unordered_set<std::string> visited;
    const JvmClassFile* foundOwner = nullptr;
    const JvmMethodInfo* foundMethod = nullptr;
    while (!cur.empty() && visited.insert(cur).second) {
        const JvmClassFile* cf = host_.loadClass(cur);
        if (!cf) break;
        const JvmMethodInfo* m = cf->findMethod(name, descriptor);
        if (m && !m->isAbstract()) {
            foundOwner = cf;
            foundMethod = m;
            break;
        }
        cur = cf->superName;
    }
    {
        std::lock_guard<std::mutex> lock(cacheMutex_);
        methodCache_.emplace(cacheKey, CachedMethodEntry{foundOwner, foundMethod});
    }
    outMethod = foundMethod;
    return foundOwner;
}

JvmExecResult NokiaJvmInterpreter::invokeStatic(
    const std::string& owner,
    const std::string& name,
    const std::string& descriptor,
    const std::vector<JvmValue>& args
) {
    StepBudget budget{maxStepsPerCall(), 0ULL};
    ScopedActiveBudget guard(&budget);
    return dispatchMethod(owner, name, descriptor, JvmValue::nullRef(), args, true, false, budget);
}

JvmExecResult NokiaJvmInterpreter::invokeVirtual(
    const JvmValue& receiver,
    const std::string& owner,
    const std::string& name,
    const std::string& descriptor,
    const std::vector<JvmValue>& args
) {
    StepBudget budget{maxStepsPerCall(), 0ULL};
    ScopedActiveBudget guard(&budget);
    return dispatchMethod(owner, name, descriptor, receiver, args, false, false, budget);
}

JvmExecResult NokiaJvmInterpreter::invokeSpecial(
    const JvmValue& receiver,
    const std::string& owner,
    const std::string& name,
    const std::string& descriptor,
    const std::vector<JvmValue>& args
) {
    StepBudget budget{maxStepsPerCall(), 0ULL};
    ScopedActiveBudget guard(&budget);
    return dispatchMethod(owner, name, descriptor, receiver, args, false, true, budget);
}

JvmExecResult NokiaJvmInterpreter::dispatchMethod(
    const std::string& owner,
    const std::string& name,
    const std::string& descriptor,
    const JvmValue& receiver,
    const std::vector<JvmValue>& args,
    bool isStatic,
    bool isSpecial,
    StepBudget& budget
) {
    const std::string targetOwner =
        (!isStatic && !isSpecial && receiver.kind == JvmValueKind::OBJECT && receiver.objVal)
            ? receiver.objVal->className
            : normalizeClassName(owner);

    if (isStatic && targetOwner == kNokiaGles30Class) {
        JvmExecResult glOut;
        if (tryInvokeGles30Method(*ensureGpuEngine(), targetOwner, name, descriptor, args, glOut)) {
            return glOut;
        }
    }

    if (isStatic) {
        auto initRes = ensureClassInitializedInternal(owner, budget);
        if (!initRes.ok) return initRes;
    }

    const JvmMethodInfo* resolvedMethod = nullptr;
    const JvmClassFile* resolvedClass = nullptr;
    if (isSpecial) {
        resolvedClass = findMethodInHierarchy(owner, name, descriptor, resolvedMethod);
    } else if (isStatic) {
        const JvmClassFile* cf = host_.loadClass(normalizeClassName(owner));
        if (cf) {
            resolvedMethod = cf->findMethod(name, descriptor);
            if (resolvedMethod) resolvedClass = cf;
        }
    } else {
        resolvedClass = findMethodInHierarchy(targetOwner, name, descriptor, resolvedMethod);
    }

    if (resolvedClass && resolvedMethod && !resolvedMethod->isNative() && resolvedMethod->hasCode) {
        if (!isStatic && receiver.isNull()) {
            JvmExecResult npe;
            npe.ok = false;
            npe.thrownObject = makeExceptionObject("java/lang/NullPointerException", "invoke " + name + " on null");
            npe.errorMessage = npe.thrownObject->className;
            return npe;
        }
        return executeMethod(*resolvedClass, *resolvedMethod, receiver, args, budget);
    }

    auto hostRes = host_.invokeHostMethod(owner, name, descriptor, receiver, args, isStatic, isSpecial);
    if (hostRes.destroyed || hostRes.stepLimitExceeded) {
        JvmExecResult out;
        out.ok = false;
        out.destroyed = hostRes.destroyed;
        out.stepLimitExceeded = hostRes.stepLimitExceeded;
        out.errorMessage = hostRes.destroyed ? "MIDlet destroyed" : "Step budget exceeded";
        return out;
    }
    if (hostRes.handled) {
        JvmExecResult out;
        if (hostRes.threwException) {
            out.ok = false;
            out.thrownObject = hostRes.thrownObject
                ? hostRes.thrownObject
                : makeExceptionObject("java/lang/RuntimeException", "Host exception");
            out.errorMessage = out.thrownObject->className;
        } else {
            out.returnValue = hostRes.returnValue;
        }
        return out;
    }

    if (!isStatic && receiver.kind == JvmValueKind::OBJECT && receiver.objVal) {
        const JvmClassFile* ownerCf = host_.loadClass(normalizeClassName(owner));
        std::string sup = ownerCf ? ownerCf->superName : normalizeClassName(owner);
        std::unordered_set<std::string> seen;
        while (!sup.empty() && seen.insert(sup).second) {
            auto supRes = host_.invokeHostMethod(sup, name, descriptor, receiver, args, false, isSpecial);
            if (supRes.destroyed || supRes.stepLimitExceeded) {
                JvmExecResult out;
                out.ok = false;
                out.destroyed = supRes.destroyed;
                out.stepLimitExceeded = supRes.stepLimitExceeded;
                out.errorMessage = supRes.destroyed ? "MIDlet destroyed" : "Step budget exceeded";
                return out;
            }
            if (supRes.handled) {
                JvmExecResult out;
                if (supRes.threwException) {
                    out.ok = false;
                    out.thrownObject = supRes.thrownObject
                        ? supRes.thrownObject
                        : makeExceptionObject("java/lang/RuntimeException", "Host exception");
                    out.errorMessage = out.thrownObject->className;
                } else {
                    out.returnValue = supRes.returnValue;
                }
                return out;
            }
            const JvmClassFile* scf = host_.loadClass(sup);
            sup = scf ? scf->superName : NokiaJvmCore::hostSuperClass(sup);
        }
    }

    if (name == "<init>" || name == "<clinit>") {
        return JvmExecResult{};
    }
    host_.onUnsupportedCall(owner, name, descriptor);
    JvmExecResult fallback;
    fallback.returnValue = defaultValueForDescriptor(NokiaJvmCore::methodReturnType(descriptor));
    return fallback;
}

std::shared_ptr<JvmArrayInstance> NokiaJvmInterpreter::allocateMultiArray(
    const std::vector<int32_t>& sizes,
    size_t depth,
    const std::string& descriptor
) {
    auto arr = std::make_shared<JvmArrayInstance>();
    arr->arrId = allocateArrayId();
    const size_t len = (depth < sizes.size() && sizes[depth] > 0)
        ? static_cast<size_t>(sizes[depth])
        : 0u;
    if (depth + 1u >= sizes.size()) {
        const char tail = descriptor.empty() ? 'L' : descriptor.back();
        arr->elemType = tail;
        arr->elements.resize(len);
        const std::string elemDesc(1, tail);
        for (size_t i = 0; i < len; ++i) {
            arr->elements[i] = defaultValueForDescriptor(elemDesc);
        }
        return arr;
    }
    arr->elemType = 'L';
    arr->elements.resize(len);
    for (size_t i = 0; i < len; ++i) {
        arr->elements[i] = JvmValue::ofArray(allocateMultiArray(sizes, depth + 1u, descriptor));
    }
    return arr;
}

JvmExecResult NokiaJvmInterpreter::executeMethod(
    const JvmClassFile& cf,
    const JvmMethodInfo& method,
    const JvmValue& receiver,
    const std::vector<JvmValue>& args,
    StepBudget& budget
) {
    if (!method.hasCode) return JvmExecResult{};
    const auto& codeAttr = method.code;
    const auto& code = codeAttr.code;

    const size_t localCount = std::max<size_t>(codeAttr.maxLocals, args.size() * 2u + 4u);
    std::vector<JvmValue> locals(localCount);
    size_t localIdx = 0u;
    if (!method.isStatic() && localIdx < locals.size()) {
        locals[localIdx++] = receiver;
    }
    const auto& argTypes = getCachedArgTypes(method.descriptor);
    for (size_t i = 0; i < args.size() && localIdx < locals.size(); ++i) {
        locals[localIdx++] = args[i];
        const char ch = (i < argTypes.size() && !argTypes[i].empty()) ? argTypes[i][0] : 'I';
        if (NokiaJvmCore::isWideDescriptor(ch) && localIdx < locals.size()) {
            ++localIdx;
        }
    }

    const size_t stackCap = static_cast<size_t>(std::max<uint16_t>(codeAttr.maxStack, 16u)) + 16u;
    std::vector<JvmValue> stack(stackCap);
    size_t sp = 0u;
    size_t pc = 0u;
    uint64_t pendingSteps = 0ULL;

    auto flushSteps = [&]() noexcept {
        if (pendingSteps != 0ULL) {
            totalStepsExecuted_.fetch_add(pendingSteps, std::memory_order_relaxed);
            pendingSteps = 0ULL;
        }
    };
    struct ScopedStepFlush {
        decltype(flushSteps)& fn;
        ~ScopedStepFlush() noexcept { fn(); }
    } stepFlusher{flushSteps};

    auto push = [&](JvmValue v) {
        if (sp < stack.size()) stack[sp++] = std::move(v);
    };
    auto pop = [&]() -> JvmValue {
        return (sp > 0u) ? std::move(stack[--sp]) : JvmValue::nullRef();
    };
    auto handleThrow = [&](std::shared_ptr<JvmObjectInstance> ex, size_t throwPc) -> bool {
        for (const auto& h : codeAttr.exceptions) {
            if (throwPc >= h.startPc && throwPc < h.endPc) {
                if (h.catchType.empty() || host_.isSubclassOf(ex->className, h.catchType)) {
                    sp = 0u;
                    push(JvmValue::ofObject(std::move(ex)));
                    pc = h.handlerPc;
                    return true;
                }
            }
        }
        return false;
    };

    while (pc < code.size()) {
        if (budget.steps != 0u && (budget.steps & 0x3FFFu) == 0u && !host_.onCooperativeProgress()) {
            JvmExecResult stopRes;
            stopRes.ok = false;
            stopRes.destroyed = true;
            stopRes.errorMessage = "MIDlet destroyed";
            return stopRes;
        }
        if (++budget.steps > budget.limit) {
            JvmExecResult lim;
            lim.ok = false;
            lim.stepLimitExceeded = true;
            lim.errorMessage = "Step budget exceeded in " + cf.name + "." + method.name;
            return lim;
        }
        if (++pendingSteps >= 256ULL) {
            flushSteps();
        }
        const size_t opPc = pc;
        const uint8_t op = readU1(code, pc++);

        std::shared_ptr<JvmObjectInstance> pendingEx;

        switch (op) {
            case 0x00: break; // nop
            case 0x01: push(JvmValue::nullRef()); break;
            case 0x02: push(JvmValue::ofInt(-1)); break;
            case 0x03: push(JvmValue::ofInt(0)); break;
            case 0x04: push(JvmValue::ofInt(1)); break;
            case 0x05: push(JvmValue::ofInt(2)); break;
            case 0x06: push(JvmValue::ofInt(3)); break;
            case 0x07: push(JvmValue::ofInt(4)); break;
            case 0x08: push(JvmValue::ofInt(5)); break;
            case 0x09: push(JvmValue::ofLong(0)); break;
            case 0x0A: push(JvmValue::ofLong(1)); break;
            case 0x0B: push(JvmValue::ofFloat(0.0f)); break;
            case 0x0C: push(JvmValue::ofFloat(1.0f)); break;
            case 0x0D: push(JvmValue::ofFloat(2.0f)); break;
            case 0x0E: push(JvmValue::ofDouble(0.0)); break;
            case 0x0F: push(JvmValue::ofDouble(1.0)); break;
            case 0x10: push(JvmValue::ofInt(readS1(code, pc))); pc += 1u; break;
            case 0x11: push(JvmValue::ofInt(readS2(code, pc))); pc += 2u; break;
            case 0x12: push(resolveLdcEntry(cf, readU1(code, pc))); pc += 1u; break;
            case 0x13: case 0x14: push(resolveLdcEntry(cf, readU2(code, pc))); pc += 2u; break;

            case 0x15: case 0x16: case 0x17: case 0x18: case 0x19: {
                const size_t idx = readU1(code, pc++);
                push(idx < locals.size() ? locals[idx] : JvmValue::nullRef());
                break;
            }
            case 0x1A: case 0x1E: case 0x22: case 0x26: case 0x2A: push(locals[0]); break;
            case 0x1B: case 0x1F: case 0x23: case 0x27: case 0x2B: push(locals[1]); break;
            case 0x1C: case 0x20: case 0x24: case 0x28: case 0x2C: push(locals[2]); break;
            case 0x1D: case 0x21: case 0x25: case 0x29: case 0x2D: push(locals[3]); break;

            case 0x2E: case 0x2F: case 0x30: case 0x31:
            case 0x32: case 0x33: case 0x34: case 0x35: { // xaload
                const int32_t i = pop().asInt();
                const JvmValue a = pop();
                if (!a.arrVal) {
                    pendingEx = makeExceptionObject("java/lang/NullPointerException", "array load on null");
                } else if (i < 0 || static_cast<size_t>(i) >= a.arrVal->elements.size()) {
                    pendingEx = makeExceptionObject("java/lang/ArrayIndexOutOfBoundsException", "index " + std::to_string(i));
                } else {
                    push(a.arrVal->elements[static_cast<size_t>(i)]);
                }
                break;
            }

            case 0x36: case 0x37: case 0x38: case 0x39: case 0x3A: {
                const size_t idx = readU1(code, pc++);
                if (idx < locals.size()) locals[idx] = pop();
                else (void)pop();
                break;
            }
            case 0x3B: case 0x3F: case 0x43: case 0x47: case 0x4B: locals[0] = pop(); break;
            case 0x3C: case 0x40: case 0x44: case 0x48: case 0x4C: locals[1] = pop(); break;
            case 0x3D: case 0x41: case 0x45: case 0x49: case 0x4D: locals[2] = pop(); break;
            case 0x3E: case 0x42: case 0x46: case 0x4A: case 0x4E: locals[3] = pop(); break;

            case 0x4F: case 0x50: case 0x51: case 0x52:
            case 0x53: case 0x54: case 0x55: case 0x56: { // xastore
                JvmValue v = pop();
                const int32_t i = pop().asInt();
                const JvmValue a = pop();
                if (!a.arrVal) {
                    pendingEx = makeExceptionObject("java/lang/NullPointerException", "array store on null");
                } else if (i < 0 || static_cast<size_t>(i) >= a.arrVal->elements.size()) {
                    pendingEx = makeExceptionObject("java/lang/ArrayIndexOutOfBoundsException", "index " + std::to_string(i));
                } else {
                    if (op == 0x54 && a.arrVal->elemType == 'B') {
                        v = JvmValue::ofInt(static_cast<int8_t>(v.asInt()));
                    } else if (op == 0x54 && a.arrVal->elemType == 'Z') {
                        v = JvmValue::ofInt(v.asInt() & 1);
                    } else if (op == 0x55) {
                        v = JvmValue::ofInt(static_cast<uint16_t>(v.asInt()));
                    } else if (op == 0x56) {
                        v = JvmValue::ofInt(static_cast<int16_t>(v.asInt()));
                    }
                    a.arrVal->elements[static_cast<size_t>(i)] = std::move(v);
                }
                break;
            }

            case 0x57: if (sp > 0u) --sp; break; // pop
            case 0x58: { // pop2
                const JvmValue top = pop();
                if (!top.isWide() && sp > 0u) --sp;
                break;
            }
            case 0x59: if (sp > 0u) push(stack[sp - 1u]); break; // dup
            case 0x5A: { // dup_x1
                JvmValue v1 = pop();
                JvmValue v2 = pop();
                push(v1); push(std::move(v2)); push(std::move(v1));
                break;
            }
            case 0x5B: { // dup_x2
                JvmValue v1 = pop();
                JvmValue v2 = pop();
                if (v2.isWide()) {
                    push(v1); push(std::move(v2)); push(std::move(v1));
                } else {
                    JvmValue v3 = pop();
                    push(v1); push(std::move(v3)); push(std::move(v2)); push(std::move(v1));
                }
                break;
            }
            case 0x5C: { // dup2
                if (sp > 0u && stack[sp - 1u].isWide()) {
                    push(stack[sp - 1u]);
                } else if (sp >= 2u) {
                    JvmValue v1 = stack[sp - 1u];
                    JvmValue v2 = stack[sp - 2u];
                    push(std::move(v2)); push(std::move(v1));
                }
                break;
            }
            case 0x5D: { // dup2_x1
                JvmValue v1 = pop();
                if (v1.isWide()) {
                    JvmValue v2 = pop();
                    push(v1); push(std::move(v2)); push(std::move(v1));
                } else {
                    JvmValue v2 = pop();
                    JvmValue v3 = pop();
                    push(v2); push(v1); push(std::move(v3)); push(std::move(v2)); push(std::move(v1));
                }
                break;
            }
            case 0x5E: { // dup2_x2
                JvmValue v1 = pop();
                if (v1.isWide()) {
                    JvmValue v2 = pop();
                    if (v2.isWide()) {
                        push(v1); push(std::move(v2)); push(std::move(v1));
                    } else {
                        JvmValue v3 = pop();
                        push(v1); push(std::move(v3)); push(std::move(v2)); push(std::move(v1));
                    }
                } else {
                    JvmValue v2 = pop();
                    JvmValue v3 = pop();
                    if (v3.isWide()) {
                        push(v2); push(v1); push(std::move(v3)); push(std::move(v2)); push(std::move(v1));
                    } else {
                        JvmValue v4 = pop();
                        push(v2); push(v1); push(std::move(v4)); push(std::move(v3)); push(std::move(v2)); push(std::move(v1));
                    }
                }
                break;
            }
            case 0x5F: { // swap
                JvmValue a = pop();
                JvmValue b = pop();
                push(std::move(a)); push(std::move(b));
                break;
            }

            case 0x60: { const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); push(JvmValue::ofInt(static_cast<int32_t>(static_cast<uint32_t>(a) + static_cast<uint32_t>(b)))); break; }
            case 0x61: { const int64_t b = pop().asLong(); const int64_t a = pop().asLong(); push(JvmValue::ofLong(static_cast<int64_t>(static_cast<uint64_t>(a) + static_cast<uint64_t>(b)))); break; }
            case 0x62: { const float b = pop().asFloat(); const float a = pop().asFloat(); push(JvmValue::ofFloat(a + b)); break; }
            case 0x63: { const double b = pop().asDouble(); const double a = pop().asDouble(); push(JvmValue::ofDouble(a + b)); break; }

            case 0x64: { const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); push(JvmValue::ofInt(static_cast<int32_t>(static_cast<uint32_t>(a) - static_cast<uint32_t>(b)))); break; }
            case 0x65: { const int64_t b = pop().asLong(); const int64_t a = pop().asLong(); push(JvmValue::ofLong(static_cast<int64_t>(static_cast<uint64_t>(a) - static_cast<uint64_t>(b)))); break; }
            case 0x66: { const float b = pop().asFloat(); const float a = pop().asFloat(); push(JvmValue::ofFloat(a - b)); break; }
            case 0x67: { const double b = pop().asDouble(); const double a = pop().asDouble(); push(JvmValue::ofDouble(a - b)); break; }

            case 0x68: { const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); push(JvmValue::ofInt(static_cast<int32_t>(static_cast<uint32_t>(a) * static_cast<uint32_t>(b)))); break; }
            case 0x69: { const int64_t b = pop().asLong(); const int64_t a = pop().asLong(); push(JvmValue::ofLong(static_cast<int64_t>(static_cast<uint64_t>(a) * static_cast<uint64_t>(b)))); break; }
            case 0x6A: { const float b = pop().asFloat(); const float a = pop().asFloat(); push(JvmValue::ofFloat(a * b)); break; }
            case 0x6B: { const double b = pop().asDouble(); const double a = pop().asDouble(); push(JvmValue::ofDouble(a * b)); break; }

            case 0x6C: {
                const int32_t b = pop().asInt();
                const int32_t a = pop().asInt();
                if (b == 0) pendingEx = makeExceptionObject("java/lang/ArithmeticException", "/ by zero");
                else push(JvmValue::ofInt(a == INT32_MIN && b == -1 ? INT32_MIN : (a / b)));
                break;
            }
            case 0x6D: {
                const int64_t b = pop().asLong();
                const int64_t a = pop().asLong();
                if (b == 0) pendingEx = makeExceptionObject("java/lang/ArithmeticException", "/ by zero");
                else push(JvmValue::ofLong(a == INT64_MIN && b == -1 ? INT64_MIN : (a / b)));
                break;
            }
            case 0x6E: { const float b = pop().asFloat(); const float a = pop().asFloat(); push(JvmValue::ofFloat(a / b)); break; }
            case 0x6F: { const double b = pop().asDouble(); const double a = pop().asDouble(); push(JvmValue::ofDouble(a / b)); break; }

            case 0x70: {
                const int32_t b = pop().asInt();
                const int32_t a = pop().asInt();
                if (b == 0) pendingEx = makeExceptionObject("java/lang/ArithmeticException", "/ by zero");
                else push(JvmValue::ofInt(a == INT32_MIN && b == -1 ? 0 : (a % b)));
                break;
            }
            case 0x71: {
                const int64_t b = pop().asLong();
                const int64_t a = pop().asLong();
                if (b == 0) pendingEx = makeExceptionObject("java/lang/ArithmeticException", "/ by zero");
                else push(JvmValue::ofLong(a == INT64_MIN && b == -1 ? 0 : (a % b)));
                break;
            }
            case 0x72: { const float b = pop().asFloat(); const float a = pop().asFloat(); push(JvmValue::ofFloat(std::fmod(a, b))); break; }
            case 0x73: { const double b = pop().asDouble(); const double a = pop().asDouble(); push(JvmValue::ofDouble(std::fmod(a, b))); break; }

            case 0x74: push(JvmValue::ofInt(static_cast<int32_t>(0u - static_cast<uint32_t>(pop().asInt())))); break;
            case 0x75: push(JvmValue::ofLong(static_cast<int64_t>(0ULL - static_cast<uint64_t>(pop().asLong())))); break;
            case 0x76: push(JvmValue::ofFloat(-pop().asFloat())); break;
            case 0x77: push(JvmValue::ofDouble(-pop().asDouble())); break;

            case 0x78: { const int32_t b = pop().asInt() & 31; const int32_t a = pop().asInt(); push(JvmValue::ofInt(static_cast<int32_t>(static_cast<uint32_t>(a) << b))); break; }
            case 0x79: { const int32_t b = pop().asInt() & 63; const int64_t a = pop().asLong(); push(JvmValue::ofLong(static_cast<int64_t>(static_cast<uint64_t>(a) << b))); break; }
            case 0x7A: { const int32_t b = pop().asInt() & 31; const int32_t a = pop().asInt(); push(JvmValue::ofInt(a >> b)); break; }
            case 0x7B: { const int32_t b = pop().asInt() & 63; const int64_t a = pop().asLong(); push(JvmValue::ofLong(a >> b)); break; }
            case 0x7C: { const int32_t b = pop().asInt() & 31; const int32_t a = pop().asInt(); push(JvmValue::ofInt(static_cast<int32_t>(static_cast<uint32_t>(a) >> b))); break; }
            case 0x7D: { const int32_t b = pop().asInt() & 63; const int64_t a = pop().asLong(); push(JvmValue::ofLong(static_cast<int64_t>(static_cast<uint64_t>(a) >> b))); break; }

            case 0x7E: { const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); push(JvmValue::ofInt(a & b)); break; }
            case 0x7F: { const int64_t b = pop().asLong(); const int64_t a = pop().asLong(); push(JvmValue::ofLong(a & b)); break; }
            case 0x80: { const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); push(JvmValue::ofInt(a | b)); break; }
            case 0x81: { const int64_t b = pop().asLong(); const int64_t a = pop().asLong(); push(JvmValue::ofLong(a | b)); break; }
            case 0x82: { const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); push(JvmValue::ofInt(a ^ b)); break; }
            case 0x83: { const int64_t b = pop().asLong(); const int64_t a = pop().asLong(); push(JvmValue::ofLong(a ^ b)); break; }

            case 0x84: { // iinc
                const size_t idx = readU1(code, pc);
                const int32_t delta = readS1(code, pc + 1u);
                pc += 2u;
                if (idx < locals.size()) {
                    locals[idx] = JvmValue::ofInt(static_cast<int32_t>(
                        static_cast<uint32_t>(locals[idx].asInt()) + static_cast<uint32_t>(delta)));
                }
                break;
            }

            case 0x85: push(JvmValue::ofLong(pop().asInt())); break;
            case 0x86: push(JvmValue::ofFloat(static_cast<float>(pop().asInt()))); break;
            case 0x87: push(JvmValue::ofDouble(static_cast<double>(pop().asInt()))); break;
            case 0x88: push(JvmValue::ofInt(static_cast<int32_t>(pop().asLong()))); break;
            case 0x89: push(JvmValue::ofFloat(static_cast<float>(pop().asLong()))); break;
            case 0x8A: push(JvmValue::ofDouble(static_cast<double>(pop().asLong()))); break;
            case 0x8B: push(JvmValue::ofInt(static_cast<int32_t>(pop().asFloat()))); break;
            case 0x8C: push(JvmValue::ofLong(static_cast<int64_t>(pop().asFloat()))); break;
            case 0x8D: push(JvmValue::ofDouble(static_cast<double>(pop().asFloat()))); break;
            case 0x8E: push(JvmValue::ofInt(static_cast<int32_t>(pop().asDouble()))); break;
            case 0x8F: push(JvmValue::ofLong(static_cast<int64_t>(pop().asDouble()))); break;
            case 0x90: push(JvmValue::ofFloat(static_cast<float>(pop().asDouble()))); break;
            case 0x91: push(JvmValue::ofInt(static_cast<int8_t>(pop().asInt()))); break;
            case 0x92: push(JvmValue::ofInt(static_cast<uint16_t>(pop().asInt()))); break;
            case 0x93: push(JvmValue::ofInt(static_cast<int16_t>(pop().asInt()))); break;

            case 0x94: { const int64_t b = pop().asLong(); const int64_t a = pop().asLong(); push(JvmValue::ofInt(a < b ? -1 : (a > b ? 1 : 0))); break; }
            case 0x95: { const float b = pop().asFloat(); const float a = pop().asFloat(); push(JvmValue::ofInt(compareFloat(a, b, -1))); break; }
            case 0x96: { const float b = pop().asFloat(); const float a = pop().asFloat(); push(JvmValue::ofInt(compareFloat(a, b, 1))); break; }
            case 0x97: { const double b = pop().asDouble(); const double a = pop().asDouble(); push(JvmValue::ofInt(compareDouble(a, b, -1))); break; }
            case 0x98: { const double b = pop().asDouble(); const double a = pop().asDouble(); push(JvmValue::ofInt(compareDouble(a, b, 1))); break; }

            case 0x99: { const int32_t off = readS2(code, pc); pc += 2u; if (pop().asInt() == 0) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0x9A: { const int32_t off = readS2(code, pc); pc += 2u; if (pop().asInt() != 0) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0x9B: { const int32_t off = readS2(code, pc); pc += 2u; if (pop().asInt() < 0) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0x9C: { const int32_t off = readS2(code, pc); pc += 2u; if (pop().asInt() >= 0) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0x9D: { const int32_t off = readS2(code, pc); pc += 2u; if (pop().asInt() > 0) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0x9E: { const int32_t off = readS2(code, pc); pc += 2u; if (pop().asInt() <= 0) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }

            case 0x9F: { const int32_t off = readS2(code, pc); pc += 2u; const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); if (a == b) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA0: { const int32_t off = readS2(code, pc); pc += 2u; const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); if (a != b) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA1: { const int32_t off = readS2(code, pc); pc += 2u; const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); if (a < b) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA2: { const int32_t off = readS2(code, pc); pc += 2u; const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); if (a >= b) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA3: { const int32_t off = readS2(code, pc); pc += 2u; const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); if (a > b) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA4: { const int32_t off = readS2(code, pc); pc += 2u; const int32_t b = pop().asInt(); const int32_t a = pop().asInt(); if (a <= b) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }

            case 0xA5: { const int32_t off = readS2(code, pc); pc += 2u; const JvmValue b = pop(); const JvmValue a = pop(); if (a.sameRef(b)) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA6: { const int32_t off = readS2(code, pc); pc += 2u; const JvmValue b = pop(); const JvmValue a = pop(); if (!a.sameRef(b)) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA7: { const int32_t off = readS2(code, pc); pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA8: { const int32_t off = readS2(code, pc); push(JvmValue::ofInt(static_cast<int32_t>(pc + 2u))); pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xA9: { const size_t idx = readU1(code, pc); if (idx < locals.size()) pc = static_cast<size_t>(std::max<int32_t>(0, locals[idx].asInt())); break; }

            case 0xAA: { // tableswitch
                const size_t pad = (4u - (pc % 4u)) % 4u;
                const size_t p = pc + pad;
                if (p + 12u > code.size()) {
                    pendingEx = makeExceptionObject("java/lang/VerifyError", "truncated tableswitch");
                    break;
                }
                const int32_t def = readS4(code, p);
                const int32_t low = readS4(code, p + 4u);
                const int32_t high = readS4(code, p + 8u);
                const int32_t key = pop().asInt();
                int32_t targetOff = def;
                if (high >= low && key >= low && key <= high) {
                    const uint64_t idx = static_cast<uint64_t>(static_cast<int64_t>(key) - static_cast<int64_t>(low));
                    const uint64_t entryOff = static_cast<uint64_t>(p) + 12u + idx * 4u;
                    if (entryOff + 4u <= code.size()) {
                        targetOff = readS4(code, static_cast<size_t>(entryOff));
                    }
                }
                pc = static_cast<size_t>(static_cast<int64_t>(opPc) + targetOff);
                break;
            }
            case 0xAB: { // lookupswitch
                const size_t pad = (4u - (pc % 4u)) % 4u;
                const size_t p = pc + pad;
                if (p + 8u > code.size()) {
                    pendingEx = makeExceptionObject("java/lang/VerifyError", "truncated lookupswitch");
                    break;
                }
                const int32_t def = readS4(code, p);
                const int32_t npairs = readS4(code, p + 4u);
                const int32_t key = pop().asInt();
                int32_t targetOff = def;
                const size_t maxPairs = (code.size() - (p + 8u)) / 8u;
                const size_t safePairs = (npairs > 0) ? std::min<size_t>(static_cast<size_t>(npairs), maxPairs) : 0u;
                for (size_t i = 0u; i < safePairs; ++i) {
                    const size_t entryOff = p + 8u + i * 8u;
                    if (readS4(code, entryOff) == key) {
                        targetOff = readS4(code, entryOff + 4u);
                        break;
                    }
                }
                pc = static_cast<size_t>(static_cast<int64_t>(opPc) + targetOff);
                break;
            }

            case 0xAC: case 0xAD: case 0xAE: case 0xAF: case 0xB0: {
                JvmExecResult out;
                out.returnValue = pop();
                return out;
            }
            case 0xB1:
                return JvmExecResult{};

            case 0xB2: { // getstatic
                const CachedMemberRef ref = getCachedMemberRef(cf, readU2(code, pc));
                pc += 2u;
                if (!ref.valid) {
                    pendingEx = makeExceptionObject("java/lang/NoSuchFieldError", "invalid field ref");
                    break;
                }
                JvmValue glVal;
                if (tryReadGles30StaticField(ref.normalizedOwner, ref.name, glVal)) {
                    push(glVal);
                    break;
                }
                auto hostField = host_.readHostStaticField(ref.owner, ref.name, ref.descriptor);
                if (hostField.handled) {
                    push(hostField.returnValue);
                } else {
                    auto initRes = ensureClassInitializedInternal(ref.owner, budget);
                    if (!initRes.ok) {
                        if (initRes.destroyed || initRes.stepLimitExceeded || !initRes.thrownObject) return initRes;
                        pendingEx = initRes.thrownObject;
                        break;
                    }
                    std::lock_guard<std::mutex> lock(stateMutex_);
                    auto itCls = staticFields_.find(ref.normalizedOwner);
                    if (itCls != staticFields_.end()) {
                        auto itF = itCls->second.find(ref.fieldKey);
                        if (itF != itCls->second.end()) {
                            push(itF->second);
                            break;
                        }
                    }
                    push(defaultValueForDescriptor(ref.descriptor));
                }
                break;
            }
            case 0xB3: { // putstatic
                const CachedMemberRef ref = getCachedMemberRef(cf, readU2(code, pc));
                pc += 2u;
                JvmValue val = pop();
                if (!ref.valid) {
                    pendingEx = makeExceptionObject("java/lang/NoSuchFieldError", "invalid field ref");
                    break;
                }
                auto initRes = ensureClassInitializedInternal(ref.owner, budget);
                if (!initRes.ok) {
                    if (initRes.destroyed || initRes.stepLimitExceeded || !initRes.thrownObject) return initRes;
                    pendingEx = initRes.thrownObject;
                    break;
                }
                std::lock_guard<std::mutex> lock(stateMutex_);
                staticFields_[ref.normalizedOwner][ref.fieldKey] = std::move(val);
                break;
            }
            case 0xB4: { // getfield
                const CachedMemberRef ref = getCachedMemberRef(cf, readU2(code, pc));
                pc += 2u;
                const JvmValue obj = pop();
                if (!obj.objVal) {
                    pendingEx = makeExceptionObject("java/lang/NullPointerException", "getfield " + ref.name + " on null");
                } else if (!ref.valid) {
                    pendingEx = makeExceptionObject("java/lang/NoSuchFieldError", "invalid field ref");
                } else {
                    std::lock_guard<std::mutex> lock(objectFieldsMutex_);
                    auto it = obj.objVal->fields.find(ref.fieldKey);
                    push(it != obj.objVal->fields.end() ? it->second : defaultValueForDescriptor(ref.descriptor));
                }
                break;
            }
            case 0xB5: { // putfield
                const CachedMemberRef ref = getCachedMemberRef(cf, readU2(code, pc));
                pc += 2u;
                JvmValue val = pop();
                const JvmValue obj = pop();
                if (!obj.objVal) {
                    pendingEx = makeExceptionObject("java/lang/NullPointerException", "putfield " + ref.name + " on null");
                } else if (!ref.valid) {
                    pendingEx = makeExceptionObject("java/lang/NoSuchFieldError", "invalid field ref");
                } else {
                    std::lock_guard<std::mutex> lock(objectFieldsMutex_);
                    obj.objVal->fields[ref.fieldKey] = std::move(val);
                }
                break;
            }

            case 0xB6: case 0xB7: case 0xB8: case 0xB9: {
                const CachedMemberRef ref = getCachedMemberRef(cf, readU2(code, pc));
                pc += (op == 0xB9u) ? 4u : 2u;
                if (!ref.valid) {
                    pendingEx = makeExceptionObject("java/lang/NoSuchMethodError", "invalid method ref");
                    break;
                }
                const int32_t argc = ref.argc;
                std::vector<JvmValue> callArgs(static_cast<size_t>(std::max<int32_t>(0, argc)));
                for (int32_t i = argc - 1; i >= 0; --i) {
                    callArgs[static_cast<size_t>(i)] = pop();
                }
                const JvmValue rec = (op == 0xB8u) ? JvmValue::nullRef() : pop();
                auto callRes = dispatchMethod(
                    ref.owner, ref.name, ref.descriptor, rec, callArgs,
                    op == 0xB8u, op == 0xB7u, budget
                );
                if (!callRes.ok) {
                    if (callRes.destroyed || callRes.stepLimitExceeded || !callRes.thrownObject) return callRes;
                    pendingEx = callRes.thrownObject;
                } else if (!ref.isVoid) {
                    push(std::move(callRes.returnValue));
                }
                break;
            }

            case 0xBB: { // new
                const std::string cls = normalizeClassName(cf.getClassName(readU2(code, pc)));
                pc += 2u;
                auto initRes = ensureClassInitializedInternal(cls, budget);
                if (!initRes.ok) {
                    if (initRes.destroyed || initRes.stepLimitExceeded || !initRes.thrownObject) return initRes;
                    pendingEx = initRes.thrownObject;
                    break;
                }
                auto obj = makeObject(cls);
                initInstanceFields(*obj, cls);
                push(JvmValue::ofObject(std::move(obj)));
                break;
            }
            case 0xBC: { // newarray
                const uint8_t atype = readU1(code, pc++);
                const int32_t count = pop().asInt();
                if (count < 0) {
                    pendingEx = makeExceptionObject("java/lang/NegativeArraySizeException", std::to_string(count));
                    break;
                }
                if (count > 1048576) {
                    pendingEx = makeExceptionObject("java/lang/OutOfMemoryError", "array too large: " + std::to_string(count));
                    break;
                }
                auto arr = std::make_shared<JvmArrayInstance>();
                arr->arrId = allocateArrayId();
                switch (atype) {
                    case 4: arr->elemType = 'Z'; break;
                    case 5: arr->elemType = 'C'; break;
                    case 6: arr->elemType = 'F'; break;
                    case 7: arr->elemType = 'D'; break;
                    case 8: arr->elemType = 'B'; break;
                    case 9: arr->elemType = 'S'; break;
                    case 10: arr->elemType = 'I'; break;
                    case 11: arr->elemType = 'J'; break;
                    default: arr->elemType = 'L'; break;
                }
                arr->elements.resize(static_cast<size_t>(count), defaultValueForDescriptor(std::string(1, arr->elemType)));
                push(JvmValue::ofArray(std::move(arr)));
                break;
            }
            case 0xBD: { // anewarray
                pc += 2u;
                const int32_t count = pop().asInt();
                if (count < 0) {
                    pendingEx = makeExceptionObject("java/lang/NegativeArraySizeException", std::to_string(count));
                    break;
                }
                if (count > 1048576) {
                    pendingEx = makeExceptionObject("java/lang/OutOfMemoryError", "array too large: " + std::to_string(count));
                    break;
                }
                auto arr = std::make_shared<JvmArrayInstance>();
                arr->arrId = allocateArrayId();
                arr->elemType = 'L';
                arr->elements.resize(static_cast<size_t>(count));
                push(JvmValue::ofArray(std::move(arr)));
                break;
            }
            case 0xBE: { // arraylength
                const JvmValue a = pop();
                if (!a.arrVal) {
                    pendingEx = makeExceptionObject("java/lang/NullPointerException", "arraylength on null");
                } else {
                    push(JvmValue::ofInt(static_cast<int32_t>(a.arrVal->elements.size())));
                }
                break;
            }
            case 0xBF: { // athrow
                const JvmValue exVal = pop();
                pendingEx = exVal.objVal
                    ? exVal.objVal
                    : makeExceptionObject("java/lang/NullPointerException", "athrow null");
                break;
            }
            case 0xC0: pc += 2u; break; // checkcast
            case 0xC1: { // instanceof
                const std::string target = cf.getClassName(readU2(code, pc));
                pc += 2u;
                const JvmValue obj = pop();
                bool match = false;
                if (obj.kind == JvmValueKind::STRING) {
                    match = (target == "java/lang/String" || target == "java/lang/Object");
                } else if (obj.kind == JvmValueKind::OBJECT && obj.objVal) {
                    match = (target == "java/lang/Object" || host_.isSubclassOf(obj.objVal->className, target));
                } else if (!obj.isNull()) {
                    match = (target == "java/lang/Object");
                }
                push(JvmValue::ofInt(match ? 1 : 0));
                break;
            }
            case 0xC2: case 0xC3: (void)pop(); break; // monitorenter / monitorexit
            case 0xC4: { // wide
                const uint8_t subOp = readU1(code, pc++);
                const size_t idx = readU2(code, pc);
                pc += 2u;
                if (subOp >= 0x15u && subOp <= 0x19u) {
                    push(idx < locals.size() ? locals[idx] : JvmValue::nullRef());
                } else if (subOp >= 0x36u && subOp <= 0x3Au) {
                    if (idx < locals.size()) locals[idx] = pop();
                    else (void)pop();
                } else if (subOp == 0x84u) {
                    const int32_t delta = readS2(code, pc);
                    pc += 2u;
                    if (idx < locals.size()) {
                        locals[idx] = JvmValue::ofInt(static_cast<int32_t>(
                            static_cast<uint32_t>(locals[idx].asInt()) + static_cast<uint32_t>(delta)));
                    }
                } else if (subOp == 0xA9u && idx < locals.size()) {
                    pc = static_cast<size_t>(std::max<int32_t>(0, locals[idx].asInt()));
                }
                break;
            }
            case 0xC5: { // multianewarray
                const std::string desc = cf.getClassName(readU2(code, pc));
                const uint8_t dims = readU1(code, pc + 2u);
                pc += 3u;
                std::vector<int32_t> sizes(dims);
                bool neg = false;
                uint64_t totalCells = 1u;
                bool overflow = false;
                for (int32_t i = static_cast<int32_t>(dims) - 1; i >= 0; --i) {
                    const int32_t sz = pop().asInt();
                    if (sz < 0) neg = true;
                    sizes[static_cast<size_t>(i)] = sz;
                    if (!neg) {
                        if (sz == 0) totalCells = 0u;
                        else if (totalCells > 1048576u / static_cast<uint64_t>(sz)) overflow = true;
                        else totalCells *= static_cast<uint64_t>(sz);
                    }
                }
                if (neg) {
                    pendingEx = makeExceptionObject("java/lang/NegativeArraySizeException", "multianewarray");
                } else if (overflow) {
                    pendingEx = makeExceptionObject("java/lang/OutOfMemoryError", "multianewarray too large");
                } else {
                    push(JvmValue::ofArray(allocateMultiArray(sizes, 0u, desc)));
                }
                break;
            }
            case 0xC6: { const int32_t off = readS2(code, pc); pc += 2u; if (pop().isNull()) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xC7: { const int32_t off = readS2(code, pc); pc += 2u; if (!pop().isNull()) pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xC8: { const int32_t off = readS4(code, pc); pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            case 0xC9: { const int32_t off = readS4(code, pc); push(JvmValue::ofInt(static_cast<int32_t>(pc + 4u))); pc = static_cast<size_t>(static_cast<int64_t>(opPc) + off); break; }
            default: {
                JvmExecResult err;
                err.ok = false;
                err.errorMessage = "Unsupported opcode in " + cf.name + "." + method.name + "@" + std::to_string(opPc);
                return err;
            }
        }

        if (pendingEx) {
            if (!handleThrow(pendingEx, opPc)) {
                JvmExecResult uncaught;
                uncaught.ok = false;
                uncaught.thrownObject = std::move(pendingEx);
                uncaught.errorMessage = uncaught.thrownObject->className;
                return uncaught;
            }
        }
    }

    return JvmExecResult{};
}

} // namespace nokia
