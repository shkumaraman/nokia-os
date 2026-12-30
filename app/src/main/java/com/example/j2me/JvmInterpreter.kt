package com.example.j2me

import kotlin.math.abs

/**
 * Callback interface allowing the bytecode interpreter to invoke host-provided
 * CLDC 1.1 / MIDP 2.0 / Nokia UI API methods natively.
 */
interface HostMethodHandler {
    fun invokeHostMethod(
        owner: String,
        name: String,
        descriptor: String,
        receiver: Any?,
        args: Array<Any?>,
        isStatic: Boolean,
        isSpecial: Boolean
    ): HostCallResult

    fun readHostStaticField(owner: String, name: String, descriptor: String): HostCallResult
    fun onUnsupportedCall(owner: String, name: String, descriptor: String)
}

sealed class HostCallResult {
    data object NotHandled : HostCallResult()
    data class Handled(val returnValue: Any?) : HostCallResult()
}

/**
 * Pure-Kotlin stack-based JVM bytecode interpreter supporting CLDC 1.1 / MIDP 2.0 opcodes,
 * static initializers (`<clinit>`), virtual/interface/special/static dispatch,
 * arrays (including multi-dimensional), and full exception table unwinding.
 */
class JvmInterpreter(
    val loader: JarClassLoader,
    private val host: HostMethodHandler
) : JvmRuntimeEngine {
    private val staticFields = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.ConcurrentHashMap<String, Any>>()
    private val initializedClasses = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val classInitLocks = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val initializingByThread = ThreadLocal.withInitial { HashSet<String>() }
    private val activeBudget = ThreadLocal<StepBudget?>()
    private val stepCounter = java.util.concurrent.atomic.AtomicLong(0L)

    @Volatile
    override var maxStepsPerCall: Int = 8_000_000
    override val totalStepsExecuted: Long get() = stepCounter.get()

    override fun resetActiveStepBudget() {
        activeBudget.get()?.steps = 0
    }

    private fun wrapStaticVal(v: Any?): Any = v ?: NULL_SENTINEL
    private fun unwrapStaticVal(v: Any?): Any? = if (v === NULL_SENTINEL) null else v

    fun ensureClassInitialized(className: String, stepBudget: StepBudget = StepBudget(maxStepsPerCall)) {
        val norm = className.replace('.', '/')
        if (norm in initializedClasses) return
        val threadInit = initializingByThread.get() ?: return
        if (norm in threadInit) return
        val cf = loader.loadClass(norm) ?: return
        val lock = classInitLocks.computeIfAbsent(norm) { Any() }
        synchronized(lock) {
            if (norm in initializedClasses || norm in threadInit) return
            threadInit.add(norm)
            try {
                val map = staticFields.computeIfAbsent(norm) { java.util.concurrent.ConcurrentHashMap() }
                for (f in cf.fields) {
                    if (f.isStatic) {
                        map["${f.name}:${f.descriptor}"] = wrapStaticVal(f.constantValue ?: JvmDescriptors.defaultValue(f.descriptor))
                    }
                }
                cf.superName?.let { ensureClassInitialized(it, stepBudget) }
                val clinit = cf.findMethod("<clinit>", "()V")
                if (clinit != null) {
                    executeMethodInternal(cf, clinit, null, emptyArray(), stepBudget)
                }
                initializedClasses.add(norm)
            } finally {
                threadInit.remove(norm)
            }
        }
    }

    override fun newInstance(className: String): JvmObject {
        val norm = className.replace('.', '/')
        ensureClassInitialized(norm)
        val obj = JvmObject(norm)
        initInstanceFields(obj, norm)
        return obj
    }

    private fun initInstanceFields(obj: JvmObject, className: String) {
        val cf = loader.loadClass(className) ?: return
        cf.superName?.let { initInstanceFields(obj, it) }
        for (f in cf.fields) {
            if (!f.isStatic) {
                val key = "${f.name}:${f.descriptor}"
                if (key !in obj.fields) {
                    obj.fields[key] = JvmDescriptors.defaultValue(f.descriptor)
                }
            }
        }
    }

    override fun invokeVirtual(receiver: Any?, owner: String, name: String, descriptor: String, args: Array<Any?>): Any? {
        val budget = StepBudget(maxStepsPerCall)
        val prev = activeBudget.get()
        activeBudget.set(budget)
        return try {
            dispatchMethod(owner, name, descriptor, receiver, args, isStatic = false, isSpecial = false, budget = budget)
        } finally {
            activeBudget.set(prev)
        }
    }

    override fun invokeStatic(owner: String, name: String, descriptor: String, args: Array<Any?>): Any? {
        val budget = StepBudget(maxStepsPerCall)
        val prev = activeBudget.get()
        activeBudget.set(budget)
        return try {
            dispatchMethod(owner, name, descriptor, null, args, isStatic = true, isSpecial = false, budget = budget)
        } finally {
            activeBudget.set(prev)
        }
    }

    override fun invokeSpecial(receiver: Any?, owner: String, name: String, descriptor: String, args: Array<Any?>): Any? {
        val budget = StepBudget(maxStepsPerCall)
        val prev = activeBudget.get()
        activeBudget.set(budget)
        return try {
            dispatchMethod(owner, name, descriptor, receiver, args, isStatic = false, isSpecial = true, budget = budget)
        } finally {
            activeBudget.set(prev)
        }
    }

    private fun findMethodInHierarchy(startClass: String, name: String, descriptor: String): Pair<JvmClassFile, JvmMethodInfo>? {
        var cur: String? = startClass.replace('.', '/')
        val visited = HashSet<String>()
        while (cur != null && visited.add(cur)) {
            val cf = loader.loadClass(cur) ?: return null
            val m = cf.findMethod(name, descriptor)
            if (m != null && !m.isAbstract) return cf to m
            cur = cf.superName
        }
        return null
    }

    private fun dispatchMethod(
        owner: String,
        name: String,
        descriptor: String,
        receiver: Any?,
        args: Array<Any?>,
        isStatic: Boolean,
        isSpecial: Boolean,
        budget: StepBudget
    ): Any? {
        val targetOwner = if (!isStatic && !isSpecial && receiver is JvmObject) receiver.className else owner
        if (isStatic) ensureClassInitialized(owner, budget)

        // Check if user JAR overrides or implements this method directly
        val resolved = if (isSpecial) {
            findMethodInHierarchy(owner, name, descriptor)
        } else if (isStatic) {
            loader.loadClass(owner)?.let { cf -> cf.findMethod(name, descriptor)?.let { cf to it } }
        } else {
            findMethodInHierarchy(targetOwner, name, descriptor)
        }

        if (resolved != null && !resolved.second.isNative && resolved.second.code != null) {
            if (!isStatic && receiver == null) {
                throw JvmThrowable(JvmObject("java/lang/NullPointerException").apply {
                    fields["detailMessage"] = "invoke $name on null"
                })
            }
            return executeMethodInternal(resolved.first, resolved.second, receiver, args, budget)
        }

        // Delegate to host CLDC / MIDP / Nokia UI bridge
        val hostRes = host.invokeHostMethod(owner, name, descriptor, receiver, args, isStatic, isSpecial)
        if (hostRes is HostCallResult.Handled) return hostRes.returnValue

        // Try superclass owner if a subclass inherited a host method (e.g. FullCanvas.repaint -> Canvas.repaint)
        if (!isStatic && receiver is JvmObject) {
            var sup: String? = loader.loadClass(owner)?.superName ?: owner
            val seen = HashSet<String>()
            while (sup != null && seen.add(sup)) {
                val res = host.invokeHostMethod(sup, name, descriptor, receiver, args, false, isSpecial)
                if (res is HostCallResult.Handled) return res.returnValue
                sup = loader.loadClass(sup)?.superName
            }
        }

        // Gracefully tolerate constructors of Object / host classes and void hooks
        if (name == "<init>" || name == "<clinit>") return null
        host.onUnsupportedCall(owner, name, descriptor)
        return JvmDescriptors.defaultValue(JvmDescriptors.returnType(descriptor))
    }

    private fun executeMethodInternal(
        cf: JvmClassFile,
        method: JvmMethodInfo,
        receiver: Any?,
        args: Array<Any?>,
        budget: StepBudget
    ): Any? {
        val codeAttr = method.code ?: return null
        val code = codeAttr.code
        val locals = arrayOfNulls<Any?>(codeAttr.maxLocals.coerceAtLeast(args.size * 2 + 4))
        var localIdx = 0
        if (!method.isStatic) {
            locals[localIdx++] = receiver
        }
        val argTypes = JvmDescriptors.argTypes(method.descriptor)
        for (i in args.indices) {
            val v = args[i]
            locals[localIdx++] = v
            val ch = argTypes.getOrNull(i)?.firstOrNull() ?: 'I'
            if (JvmDescriptors.isWideArg(ch)) {
                localIdx++ // long & double occupy 2 local slots
            }
        }

        val stack = arrayOfNulls<Any?>(codeAttr.maxStack.coerceAtLeast(16) + 8)
        var sp = 0
        var pc = 0

        fun push(v: Any?) { stack[sp++] = v }
        fun pop(): Any? { return stack[--sp] }
        fun u1(pos: Int): Int = code[pos].toInt() and 0xFF
        fun s1(pos: Int): Int = code[pos].toInt()
        fun u2(pos: Int): Int = (u1(pos) shl 8) or u1(pos + 1)
        fun s2(pos: Int): Int = ((code[pos].toInt() shl 8) or (code[pos + 1].toInt() and 0xFF)).toShort().toInt()
        fun s4(pos: Int): Int = (u1(pos) shl 24) or (u1(pos + 1) shl 16) or (u1(pos + 2) shl 8) or u1(pos + 3)

        fun throwJvmException(ex: JvmObject, throwPc: Int): Int {
            for (h in codeAttr.exceptions) {
                if (throwPc in h.startPc until h.endPc) {
                    val ct = h.catchType
                    if (ct == null || loader.isSubclassOf(ex.className, ct)) {
                        sp = 0
                        push(ex)
                        return h.handlerPc
                    }
                }
            }
            throw JvmThrowable(ex)
        }

        while (pc < code.size) {
            if (++budget.steps > budget.limit) {
                throw JvmExecutionLimitException("Step budget exceeded (${budget.limit}) in ${cf.name}.${method.name}")
            }
            stepCounter.incrementAndGet()
            val opPc = pc
            val op = u1(pc++)
            try {
                when (op) {
                    0x00 -> Unit // nop
                    0x01 -> push(null) // aconst_null
                    0x02 -> push(-1) // iconst_m1
                    0x03 -> push(0); 0x04 -> push(1); 0x05 -> push(2)
                    0x06 -> push(3); 0x07 -> push(4); 0x08 -> push(5)
                    0x09 -> push(0L); 0x0A -> push(1L)
                    0x0B -> push(0f); 0x0C -> push(1f); 0x0D -> push(2f)
                    0x0E -> push(0.0); 0x0F -> push(1.0)
                    0x10 -> { push(s1(pc)); pc += 1 } // bipush
                    0x11 -> { push(s2(pc)); pc += 2 } // sipush
                    0x12 -> {
                        val v = cf.resolveLdc(u1(pc))
                        push(if (v is JvmClassToken) JvmObject("java/lang/Class", nativeData = v.className) else v)
                        pc += 1
                    } // ldc
                    0x13, 0x14 -> {
                        val v = cf.resolveLdc(u2(pc))
                        push(if (v is JvmClassToken) JvmObject("java/lang/Class", nativeData = v.className) else v)
                        pc += 2
                    } // ldc_w / ldc2_w

                    0x15, 0x16, 0x17, 0x18, 0x19 -> { push(locals[u1(pc)]); pc += 1 } // xload
                    0x1A, 0x1E, 0x22, 0x26, 0x2A -> push(locals[0])
                    0x1B, 0x1F, 0x23, 0x27, 0x2B -> push(locals[1])
                    0x1C, 0x20, 0x24, 0x28, 0x2C -> push(locals[2])
                    0x1D, 0x21, 0x25, 0x29, 0x2D -> push(locals[3])

                    0x2E -> { val i = JvmConvert.toInt(pop()); val a = pop() as IntArray; push(a[i]) } // iaload
                    0x2F -> { val i = JvmConvert.toInt(pop()); val a = pop() as LongArray; push(a[i]) } // laload
                    0x30 -> { val i = JvmConvert.toInt(pop()); val a = pop() as FloatArray; push(a[i]) } // faload
                    0x31 -> { val i = JvmConvert.toInt(pop()); val a = pop() as DoubleArray; push(a[i]) } // daload
                    0x32 -> { val i = JvmConvert.toInt(pop()); val a = pop() as Array<*>; push(a[i]) } // aaload
                    0x33 -> {
                        val i = JvmConvert.toInt(pop())
                        val v = when (val a = pop()) {
                            is ByteArray -> a[i].toInt()
                            is BooleanArray -> if (a[i]) 1 else 0
                            else -> 0
                        }
                        push(v)
                    } // baload
                    0x34 -> { val i = JvmConvert.toInt(pop()); val a = pop() as CharArray; push(a[i].code) } // caload
                    0x35 -> { val i = JvmConvert.toInt(pop()); val a = pop() as ShortArray; push(a[i].toInt()) } // saload

                    0x36, 0x37, 0x38, 0x39, 0x3A -> { locals[u1(pc)] = pop(); pc += 1 } // xstore
                    0x3B, 0x3F, 0x43, 0x47, 0x4B -> locals[0] = pop()
                    0x3C, 0x40, 0x44, 0x48, 0x4C -> locals[1] = pop()
                    0x3D, 0x41, 0x45, 0x49, 0x4D -> locals[2] = pop()
                    0x3E, 0x42, 0x46, 0x4A, 0x4E -> locals[3] = pop()

                    0x4F -> { val v = JvmConvert.toInt(pop()); val i = JvmConvert.toInt(pop()); (pop() as IntArray)[i] = v } // iastore
                    0x50 -> { val v = JvmConvert.toLong(pop()); val i = JvmConvert.toInt(pop()); (pop() as LongArray)[i] = v } // lastore
                    0x51 -> { val v = JvmConvert.toFloat(pop()); val i = JvmConvert.toInt(pop()); (pop() as FloatArray)[i] = v } // fastore
                    0x52 -> { val v = JvmConvert.toDouble(pop()); val i = JvmConvert.toInt(pop()); (pop() as DoubleArray)[i] = v } // dastore
                    0x53 -> { @Suppress("UNCHECKED_CAST") val v = pop(); val i = JvmConvert.toInt(pop()); (pop() as Array<Any?>)[i] = v } // aastore
                    0x54 -> {
                        val v = JvmConvert.toInt(pop())
                        val i = JvmConvert.toInt(pop())
                        when (val a = pop()) {
                            is ByteArray -> a[i] = v.toByte()
                            is BooleanArray -> a[i] = (v and 1) != 0
                        }
                    } // bastore
                    0x55 -> { val v = JvmConvert.toInt(pop()); val i = JvmConvert.toInt(pop()); (pop() as CharArray)[i] = v.toChar() } // castore
                    0x56 -> { val v = JvmConvert.toInt(pop()); val i = JvmConvert.toInt(pop()); (pop() as ShortArray)[i] = v.toShort() } // sastore

                    0x57 -> sp-- // pop
                    0x58 -> { // pop2
                        val top = stack[--sp]
                        if (top !is Long && top !is Double && sp > 0) sp--
                    }
                    0x59 -> { val v = stack[sp - 1]; push(v) } // dup
                    0x5A -> { // dup_x1
                        val v1 = pop(); val v2 = pop()
                        push(v1); push(v2); push(v1)
                    }
                    0x5B -> { // dup_x2
                        val v1 = pop(); val v2 = pop()
                        if (v2 is Long || v2 is Double) {
                            push(v1); push(v2); push(v1)
                        } else {
                            val v3 = pop()
                            push(v1); push(v3); push(v2); push(v1)
                        }
                    }
                    0x5C -> { // dup2
                        val v1 = stack[sp - 1]
                        if (v1 is Long || v1 is Double) {
                            push(v1)
                        } else {
                            val v2 = stack[sp - 2]
                            push(v2); push(v1)
                        }
                    }
                    0x5D -> { // dup2_x1
                        val v1 = pop()
                        if (v1 is Long || v1 is Double) {
                            val v2 = pop()
                            push(v1); push(v2); push(v1)
                        } else {
                            val v2 = pop(); val v3 = pop()
                            push(v2); push(v1); push(v3); push(v2); push(v1)
                        }
                    }
                    0x5E -> { // dup2_x2
                        val v1 = pop()
                        if (v1 is Long || v1 is Double) {
                            val v2 = pop()
                            if (v2 is Long || v2 is Double) {
                                push(v1); push(v2); push(v1)
                            } else {
                                val v3 = pop()
                                push(v1); push(v3); push(v2); push(v1)
                            }
                        } else {
                            val v2 = pop(); val v3 = pop()
                            if (v3 is Long || v3 is Double) {
                                push(v2); push(v1); push(v3); push(v2); push(v1)
                            } else {
                                val v4 = pop()
                                push(v2); push(v1); push(v4); push(v3); push(v2); push(v1)
                            }
                        }
                    }
                    0x5F -> { val a = pop(); val b = pop(); push(a); push(b) } // swap

                    0x60 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a + b) }
                    0x61 -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a + b) }
                    0x62 -> { val b = JvmConvert.toFloat(pop()); val a = JvmConvert.toFloat(pop()); push(a + b) }
                    0x63 -> { val b = JvmConvert.toDouble(pop()); val a = JvmConvert.toDouble(pop()); push(a + b) }

                    0x64 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a - b) }
                    0x65 -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a - b) }
                    0x66 -> { val b = JvmConvert.toFloat(pop()); val a = JvmConvert.toFloat(pop()); push(a - b) }
                    0x67 -> { val b = JvmConvert.toDouble(pop()); val a = JvmConvert.toDouble(pop()); push(a - b) }

                    0x68 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a * b) }
                    0x69 -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a * b) }
                    0x6A -> { val b = JvmConvert.toFloat(pop()); val a = JvmConvert.toFloat(pop()); push(a * b) }
                    0x6B -> { val b = JvmConvert.toDouble(pop()); val a = JvmConvert.toDouble(pop()); push(a * b) }

                    0x6C -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a / b) }
                    0x6D -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a / b) }
                    0x6E -> { val b = JvmConvert.toFloat(pop()); val a = JvmConvert.toFloat(pop()); push(a / b) }
                    0x6F -> { val b = JvmConvert.toDouble(pop()); val a = JvmConvert.toDouble(pop()); push(a / b) }

                    0x70 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a % b) }
                    0x71 -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a % b) }
                    0x72 -> { val b = JvmConvert.toFloat(pop()); val a = JvmConvert.toFloat(pop()); push(a % b) }
                    0x73 -> { val b = JvmConvert.toDouble(pop()); val a = JvmConvert.toDouble(pop()); push(a % b) }

                    0x74 -> push(-JvmConvert.toInt(pop()))
                    0x75 -> push(-JvmConvert.toLong(pop()))
                    0x76 -> push(-JvmConvert.toFloat(pop()))
                    0x77 -> push(-JvmConvert.toDouble(pop()))

                    0x78 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a shl (b and 31)) }
                    0x79 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toLong(pop()); push(a shl (b and 63)) }
                    0x7A -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a shr (b and 31)) }
                    0x7B -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toLong(pop()); push(a shr (b and 63)) }
                    0x7C -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a ushr (b and 31)) }
                    0x7D -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toLong(pop()); push(a ushr (b and 63)) }

                    0x7E -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a and b) }
                    0x7F -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a and b) }
                    0x80 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a or b) }
                    0x81 -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a or b) }
                    0x82 -> { val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); push(a xor b) }
                    0x83 -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a xor b) }

                    0x84 -> { // iinc
                        val idx = u1(pc); val delta = s1(pc + 1); pc += 2
                        locals[idx] = JvmConvert.toInt(locals[idx]) + delta
                    }

                    0x85 -> push(JvmConvert.toInt(pop()).toLong())
                    0x86 -> push(JvmConvert.toInt(pop()).toFloat())
                    0x87 -> push(JvmConvert.toInt(pop()).toDouble())
                    0x88 -> push(JvmConvert.toLong(pop()).toInt())
                    0x89 -> push(JvmConvert.toLong(pop()).toFloat())
                    0x8A -> push(JvmConvert.toLong(pop()).toDouble())
                    0x8B -> push(JvmConvert.toFloat(pop()).toInt())
                    0x8C -> push(JvmConvert.toFloat(pop()).toLong())
                    0x8D -> push(JvmConvert.toFloat(pop()).toDouble())
                    0x8E -> push(JvmConvert.toDouble(pop()).toInt())
                    0x8F -> push(JvmConvert.toDouble(pop()).toLong())
                    0x90 -> push(JvmConvert.toDouble(pop()).toFloat())
                    0x91 -> push(JvmConvert.toInt(pop()).toByte().toInt())
                    0x92 -> push(JvmConvert.toInt(pop()).toChar().code)
                    0x93 -> push(JvmConvert.toInt(pop()).toShort().toInt())

                    0x94 -> { val b = JvmConvert.toLong(pop()); val a = JvmConvert.toLong(pop()); push(a.compareTo(b)) }
                    0x95 -> { val b = JvmConvert.toFloat(pop()); val a = JvmConvert.toFloat(pop()); push(if (a.isNaN() || b.isNaN()) -1 else a.compareTo(b)) }
                    0x96 -> { val b = JvmConvert.toFloat(pop()); val a = JvmConvert.toFloat(pop()); push(if (a.isNaN() || b.isNaN()) 1 else a.compareTo(b)) }
                    0x97 -> { val b = JvmConvert.toDouble(pop()); val a = JvmConvert.toDouble(pop()); push(if (a.isNaN() || b.isNaN()) -1 else a.compareTo(b)) }
                    0x98 -> { val b = JvmConvert.toDouble(pop()); val a = JvmConvert.toDouble(pop()); push(if (a.isNaN() || b.isNaN()) 1 else a.compareTo(b)) }

                    0x99 -> { val off = s2(pc); pc += 2; if (JvmConvert.toInt(pop()) == 0) pc = opPc + off }
                    0x9A -> { val off = s2(pc); pc += 2; if (JvmConvert.toInt(pop()) != 0) pc = opPc + off }
                    0x9B -> { val off = s2(pc); pc += 2; if (JvmConvert.toInt(pop()) < 0) pc = opPc + off }
                    0x9C -> { val off = s2(pc); pc += 2; if (JvmConvert.toInt(pop()) >= 0) pc = opPc + off }
                    0x9D -> { val off = s2(pc); pc += 2; if (JvmConvert.toInt(pop()) > 0) pc = opPc + off }
                    0x9E -> { val off = s2(pc); pc += 2; if (JvmConvert.toInt(pop()) <= 0) pc = opPc + off }

                    0x9F -> { val off = s2(pc); pc += 2; val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); if (a == b) pc = opPc + off }
                    0xA0 -> { val off = s2(pc); pc += 2; val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); if (a != b) pc = opPc + off }
                    0xA1 -> { val off = s2(pc); pc += 2; val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); if (a < b) pc = opPc + off }
                    0xA2 -> { val off = s2(pc); pc += 2; val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); if (a >= b) pc = opPc + off }
                    0xA3 -> { val off = s2(pc); pc += 2; val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); if (a > b) pc = opPc + off }
                    0xA4 -> { val off = s2(pc); pc += 2; val b = JvmConvert.toInt(pop()); val a = JvmConvert.toInt(pop()); if (a <= b) pc = opPc + off }

                    0xA5 -> { val off = s2(pc); pc += 2; val b = pop(); val a = pop(); if (a === b) pc = opPc + off }
                    0xA6 -> { val off = s2(pc); pc += 2; val b = pop(); val a = pop(); if (a !== b) pc = opPc + off }
                    0xA7 -> { val off = s2(pc); pc = opPc + off } // goto
                    0xA8 -> { val off = s2(pc); push(pc + 2); pc = opPc + off } // jsr
                    0xA9 -> { val idx = u1(pc); pc = JvmConvert.toInt(locals[idx]) } // ret

                    0xAA -> { // tableswitch
                        val pad = (4 - (pc % 4)) % 4
                        var p = pc + pad
                        val def = s4(p); val low = s4(p + 4); val high = s4(p + 8)
                        p += 12
                        val key = JvmConvert.toInt(pop())
                        pc = if (key in low..high) opPc + s4(p + (key - low) * 4) else opPc + def
                    }
                    0xAB -> { // lookupswitch
                        val pad = (4 - (pc % 4)) % 4
                        var p = pc + pad
                        val def = s4(p); val npairs = s4(p + 4)
                        p += 8
                        val key = JvmConvert.toInt(pop())
                        var target = opPc + def
                        for (i in 0 until npairs) {
                            val match = s4(p + i * 8)
                            if (match == key) {
                                target = opPc + s4(p + i * 8 + 4)
                                break
                            }
                        }
                        pc = target
                    }

                    0xAC, 0xAD, 0xAE, 0xAF, 0xB0 -> return pop()
                    0xB1 -> return null // return

                    0xB2 -> { // getstatic
                        val ref = cf.getMemberRef(u2(pc))!!; pc += 2
                        val (owner, fName, fDesc) = ref
                        val hostField = host.readHostStaticField(owner, fName, fDesc)
                        if (hostField is HostCallResult.Handled) {
                            push(hostField.returnValue)
                        } else {
                            ensureClassInitialized(owner, budget)
                            val raw = staticFields[owner]?.get("$fName:$fDesc")
                            push(if (raw == null) JvmDescriptors.defaultValue(fDesc) else unwrapStaticVal(raw))
                        }
                    }
                    0xB3 -> { // putstatic
                        val ref = cf.getMemberRef(u2(pc))!!; pc += 2
                        val (owner, fName, fDesc) = ref
                        val value = pop()
                        ensureClassInitialized(owner, budget)
                        staticFields.computeIfAbsent(owner) { java.util.concurrent.ConcurrentHashMap() }["$fName:$fDesc"] = wrapStaticVal(value)
                    }
                    0xB4 -> { // getfield
                        val ref = cf.getMemberRef(u2(pc))!!; pc += 2
                        val (_, fName, fDesc) = ref
                        val obj = pop() as? JvmObject
                            ?: throw JvmThrowable(JvmObject("java/lang/NullPointerException").also { it.fields["detailMessage"] = "getfield $fName on null" })
                        push(obj.fields["$fName:$fDesc"] ?: JvmDescriptors.defaultValue(fDesc))
                    }
                    0xB5 -> { // putfield
                        val ref = cf.getMemberRef(u2(pc))!!; pc += 2
                        val (_, fName, fDesc) = ref
                        val value = pop()
                        val obj = pop() as? JvmObject
                            ?: throw JvmThrowable(JvmObject("java/lang/NullPointerException").also { it.fields["detailMessage"] = "putfield $fName on null" })
                        obj.fields["$fName:$fDesc"] = value
                    }

                    0xB6, 0xB7, 0xB8, 0xB9 -> { // invokevirtual, invokespecial, invokestatic, invokeinterface
                        val ref = cf.getMemberRef(u2(pc))!!
                        pc += if (op == 0xB9) 4 else 2
                        val (owner, mName, mDesc) = ref
                        val argc = JvmDescriptors.countArgs(mDesc)
                        val callArgs = arrayOfNulls<Any?>(argc)
                        for (i in argc - 1 downTo 0) callArgs[i] = pop()
                        val rec = if (op == 0xB8) null else pop()
                        val ret = dispatchMethod(
                            owner = owner,
                            name = mName,
                            descriptor = mDesc,
                            receiver = rec,
                            args = callArgs,
                            isStatic = (op == 0xB8),
                            isSpecial = (op == 0xB7),
                            budget = budget
                        )
                        if (JvmDescriptors.returnType(mDesc) != "V") push(ret)
                    }

                    0xBB -> { // new
                        val cls = cf.getClassName(u2(pc)).replace('.', '/'); pc += 2
                        ensureClassInitialized(cls, budget)
                        val obj = JvmObject(cls)
                        initInstanceFields(obj, cls)
                        push(obj)
                    }
                    0xBC -> { // newarray
                        val atype = u1(pc); pc += 1
                        val count = JvmConvert.toInt(pop()).coerceAtLeast(0)
                        val arr: Any = when (atype) {
                            4 -> BooleanArray(count)
                            5 -> CharArray(count)
                            6 -> FloatArray(count)
                            7 -> DoubleArray(count)
                            8 -> ByteArray(count)
                            9 -> ShortArray(count)
                            10 -> IntArray(count)
                            11 -> LongArray(count)
                            else -> arrayOfNulls<Any?>(count)
                        }
                        push(arr)
                    }
                    0xBD -> { // anewarray
                        pc += 2
                        val count = JvmConvert.toInt(pop()).coerceAtLeast(0)
                        push(arrayOfNulls<Any?>(count))
                    }
                    0xBE -> { // arraylength
                        val len = when (val a = pop()) {
                            is IntArray -> a.size
                            is LongArray -> a.size
                            is FloatArray -> a.size
                            is DoubleArray -> a.size
                            is ByteArray -> a.size
                            is BooleanArray -> a.size
                            is CharArray -> a.size
                            is ShortArray -> a.size
                            is Array<*> -> a.size
                            else -> 0
                        }
                        push(len)
                    }
                    0xBF -> { // athrow
                        val ex = pop() as? JvmObject ?: JvmObject("java/lang/NullPointerException")
                        pc = throwJvmException(ex, opPc)
                    }
                    0xC0 -> pc += 2 // checkcast (permissive in sandbox)
                    0xC1 -> { // instanceof
                        val target = cf.getClassName(u2(pc)); pc += 2
                        val obj = pop()
                        val matches = when (obj) {
                            null -> false
                            is String -> target == "java/lang/String" || target == "java/lang/Object"
                            is JvmObject -> loader.isSubclassOf(obj.className, target) || target == "java/lang/Object"
                            else -> target == "java/lang/Object"
                        }
                        push(if (matches) 1 else 0)
                    }
                    0xC2, 0xC3 -> { pop() } // monitorenter / monitorexit (cooperative scheduler)
                    0xC4 -> { // wide
                        val subOp = u1(pc++)
                        val idx = u2(pc); pc += 2
                        when (subOp) {
                            0x15, 0x16, 0x17, 0x18, 0x19 -> push(locals[idx])
                            0x36, 0x37, 0x38, 0x39, 0x3A -> locals[idx] = pop()
                            0x84 -> { val delta = s2(pc); pc += 2; locals[idx] = JvmConvert.toInt(locals[idx]) + delta }
                            0xA9 -> pc = JvmConvert.toInt(locals[idx])
                        }
                    }
                    0xC5 -> { // multianewarray
                        val desc = cf.getClassName(u2(pc)); val dims = u1(pc + 2); pc += 3
                        val sizes = IntArray(dims)
                        for (i in dims - 1 downTo 0) sizes[i] = JvmConvert.toInt(pop()).coerceAtLeast(0)
                        push(allocateMultiArray(sizes, 0, desc))
                    }
                    0xC6 -> { val off = s2(pc); pc += 2; if (pop() == null) pc = opPc + off } // ifnull
                    0xC7 -> { val off = s2(pc); pc += 2; if (pop() != null) pc = opPc + off } // ifnonnull
                    0xC8 -> { val off = s4(pc); pc = opPc + off } // goto_w
                    0xC9 -> { val off = s4(pc); push(pc + 4); pc = opPc + off } // jsr_w
                    else -> throw IllegalStateException("Unsupported opcode 0x${op.toString(16)} in ${cf.name}.${method.name}@$opPc")
                }
            } catch (e: JvmThrowable) {
                pc = throwJvmException(e.obj, opPc)
            } catch (e: JvmMidletDestroyedException) {
                throw e
            } catch (e: JvmExecutionLimitException) {
                throw e
            } catch (e: ArithmeticException) {
                pc = throwJvmException(JvmObject("java/lang/ArithmeticException").also { it.fields["detailMessage"] = e.message }, opPc)
            } catch (e: ArrayIndexOutOfBoundsException) {
                pc = throwJvmException(JvmObject("java/lang/ArrayIndexOutOfBoundsException").also { it.fields["detailMessage"] = e.message }, opPc)
            } catch (e: NullPointerException) {
                pc = throwJvmException(JvmObject("java/lang/NullPointerException").also { it.fields["detailMessage"] = e.message }, opPc)
            }
        }
        return null
    }

    private fun allocateMultiArray(sizes: IntArray, depth: Int, desc: String): Any {
        val len = sizes[depth]
        if (depth == sizes.lastIndex) {
            return when (desc.lastOrNull()) {
                'I' -> IntArray(len)
                'J' -> LongArray(len)
                'F' -> FloatArray(len)
                'D' -> DoubleArray(len)
                'B' -> ByteArray(len)
                'Z' -> BooleanArray(len)
                'C' -> CharArray(len)
                'S' -> ShortArray(len)
                else -> arrayOfNulls<Any?>(len)
            }
        }
        return Array<Any?>(len) { allocateMultiArray(sizes, depth + 1, desc) }
    }

    class StepBudget(val limit: Int, @Volatile var steps: Int = 0)

    private companion object {
        val NULL_SENTINEL = Any()
    }
}

internal fun safeAbs(v: Int): Int = abs(v)
