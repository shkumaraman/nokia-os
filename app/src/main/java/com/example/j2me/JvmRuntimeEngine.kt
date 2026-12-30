package com.example.j2me

import com.example.nativeos.NokiaNativeBridge
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Shared contract implemented by both:
 * - [NativeJvmEngine] (pure C++20 `NokiaJvmInterpreter` inside `libnokia_os.so`, used on Android)
 * - [JvmInterpreter] (pure Kotlin fallback for Robolectric JVM unit tests when `.so` is unavailable)
 */
interface JvmRuntimeEngine {
    val totalStepsExecuted: Long
    var maxStepsPerCall: Int

    fun resetActiveStepBudget()
    fun newInstance(className: String): JvmObject
    fun invokeStatic(owner: String, name: String, descriptor: String, args: Array<Any?> = emptyArray()): Any?
    fun invokeVirtual(receiver: Any?, owner: String, name: String, descriptor: String, args: Array<Any?> = emptyArray()): Any?
    fun invokeSpecial(receiver: Any?, owner: String, name: String, descriptor: String, args: Array<Any?> = emptyArray()): Any?
    fun close() {}
}

/**
 * Binary wire codec shared 1-to-1 with `platform/android/nokia_jvm_jni_bridge.cpp`.
 * Uses big-endian encoding matching `DataInputStream` / `DataOutputStream` with depth limits.
 */
object JvmValuePacket {
    const val TAG_NULL = 0
    const val TAG_INT = 1
    const val TAG_LONG = 2
    const val TAG_FLOAT = 3
    const val TAG_DOUBLE = 4
    const val TAG_STRING = 5
    const val TAG_OBJECT = 6
    const val TAG_ARRAY = 7
    const val TAG_CLASS_REF = 8

    const val HOST_NOT_HANDLED = 0
    const val HOST_HANDLED = 1
    const val HOST_THREW = 2
    const val HOST_DESTROYED = 3
    const val HOST_STEP_LIMIT = 4

    const val EXEC_OK = 0
    const val EXEC_THREW = 1
    const val EXEC_DESTROYED = 2
    const val EXEC_STEP_LIMIT = 3
    const val EXEC_ERROR = 4

    private const val MAX_CODEC_DEPTH = 16

    fun writeUtf8(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        if (bytes.isNotEmpty()) out.write(bytes)
    }

    fun readUtf8(inp: DataInputStream): String {
        val len = inp.readInt()
        if (len <= 0) return ""
        val buf = ByteArray(len)
        inp.readFully(buf)
        return String(buf, Charsets.UTF_8)
    }

    fun encodeArgs(args: Array<Any?>, objectIdOf: (JvmObject) -> Long): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeInt(args.size)
            for (arg in args) {
                encodeValue(out, arg, objectIdOf, 0)
            }
        }
        return baos.toByteArray()
    }

    fun decodeArgs(packet: ByteArray, objectForId: (Long, String) -> JvmObject): Array<Any?> {
        if (packet.isEmpty()) return emptyArray()
        DataInputStream(ByteArrayInputStream(packet)).use { inp ->
            val count = inp.readInt().coerceIn(0, 255)
            return Array(count) { decodeValue(inp, objectForId, 0) }
        }
    }

    fun encodeValue(out: DataOutputStream, value: Any?, objectIdOf: (JvmObject) -> Long, depth: Int = 0) {
        if (depth > MAX_CODEC_DEPTH || value == null) {
            out.writeByte(TAG_NULL)
            return
        }
        when (value) {
            is Boolean -> {
                out.writeByte(TAG_INT)
                out.writeInt(if (value) 1 else 0)
            }
            is Byte -> {
                out.writeByte(TAG_INT)
                out.writeInt(value.toInt())
            }
            is Short -> {
                out.writeByte(TAG_INT)
                out.writeInt(value.toInt())
            }
            is Char -> {
                out.writeByte(TAG_INT)
                out.writeInt(value.code)
            }
            is Int -> {
                out.writeByte(TAG_INT)
                out.writeInt(value)
            }
            is Long -> {
                out.writeByte(TAG_LONG)
                out.writeLong(value)
            }
            is Float -> {
                out.writeByte(TAG_FLOAT)
                out.writeInt(java.lang.Float.floatToRawIntBits(value))
            }
            is Double -> {
                out.writeByte(TAG_DOUBLE)
                out.writeLong(java.lang.Double.doubleToRawLongBits(value))
            }
            is String -> {
                out.writeByte(TAG_STRING)
                writeUtf8(out, value)
            }
            is JvmObject -> {
                val clsMeta = if (value.className == "java/lang/Class") value.nativeData as? String else null
                if (clsMeta != null) {
                    out.writeByte(TAG_CLASS_REF)
                    out.writeLong(objectIdOf(value))
                    writeUtf8(out, clsMeta)
                } else {
                    out.writeByte(TAG_OBJECT)
                    out.writeLong(objectIdOf(value))
                    writeUtf8(out, value.className)
                }
            }
            is ByteArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('B'.code)
                out.writeInt(value.size)
                out.write(value)
            }
            is BooleanArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('Z'.code)
                out.writeInt(value.size)
                for (b in value) out.writeByte(if (b) 1 else 0)
            }
            is CharArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('C'.code)
                out.writeInt(value.size)
                for (c in value) out.writeShort(c.code)
            }
            is ShortArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('S'.code)
                out.writeInt(value.size)
                for (s in value) out.writeShort(s.toInt())
            }
            is IntArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('I'.code)
                out.writeInt(value.size)
                for (i in value) out.writeInt(i)
            }
            is FloatArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('F'.code)
                out.writeInt(value.size)
                for (f in value) out.writeInt(java.lang.Float.floatToRawIntBits(f))
            }
            is LongArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('J'.code)
                out.writeInt(value.size)
                for (l in value) out.writeLong(l)
            }
            is DoubleArray -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('D'.code)
                out.writeInt(value.size)
                for (d in value) out.writeLong(java.lang.Double.doubleToRawLongBits(d))
            }
            is Array<*> -> {
                out.writeByte(TAG_ARRAY)
                out.writeByte('L'.code)
                out.writeInt(value.size)
                for (el in value) encodeValue(out, el, objectIdOf, depth + 1)
            }
            else -> out.writeByte(TAG_NULL)
        }
    }

    fun decodeValue(inp: DataInputStream, objectForId: (Long, String) -> JvmObject, depth: Int = 0): Any? {
        if (depth > MAX_CODEC_DEPTH) return null
        return when (inp.readUnsignedByte()) {
            TAG_NULL -> null
            TAG_INT -> inp.readInt()
            TAG_LONG -> inp.readLong()
            TAG_FLOAT -> java.lang.Float.intBitsToFloat(inp.readInt())
            TAG_DOUBLE -> java.lang.Double.longBitsToDouble(inp.readLong())
            TAG_STRING -> readUtf8(inp)
            TAG_OBJECT -> {
                val id = inp.readLong()
                val cls = readUtf8(inp)
                if (id == 0L) null else objectForId(id, cls)
            }
            TAG_CLASS_REF -> {
                val id = inp.readLong()
                val targetCls = readUtf8(inp)
                if (id == 0L) null else objectForId(id, "java/lang/Class").also { it.nativeData = targetCls }
            }
            TAG_ARRAY -> {
                val elemType = inp.readUnsignedByte().toChar()
                val count = inp.readInt()
                if (count < 0 || count > 1_048_576) return null
                when (elemType) {
                    'B' -> ByteArray(count).also { inp.readFully(it) }
                    'Z' -> BooleanArray(count) { inp.readUnsignedByte() != 0 }
                    'C' -> CharArray(count) { inp.readUnsignedShort().toChar() }
                    'S' -> ShortArray(count) { inp.readShort() }
                    'I' -> IntArray(count) { inp.readInt() }
                    'F' -> FloatArray(count) { java.lang.Float.intBitsToFloat(inp.readInt()) }
                    'J' -> LongArray(count) { inp.readLong() }
                    'D' -> DoubleArray(count) { java.lang.Double.longBitsToDouble(inp.readLong()) }
                    else -> Array<Any?>(count) { decodeValue(inp, objectForId, depth + 1) }
                }
            }
            else -> null
        }
    }

    fun isArrayValue(v: Any?): Boolean =
        v is ByteArray || v is BooleanArray || v is CharArray || v is ShortArray ||
            v is IntArray || v is FloatArray || v is LongArray || v is DoubleArray || v is Array<*>

    fun encodeHostHandled(
        returnValue: Any?,
        args: Array<Any?>,
        objectIdOf: (JvmObject) -> Long
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(HOST_HANDLED)
            encodeValue(out, returnValue, objectIdOf, 0)
            val arrayIndices = ArrayList<Int>()
            for (i in args.indices) {
                if (isArrayValue(args[i])) arrayIndices.add(i)
            }
            out.writeInt(arrayIndices.size)
            for (idx in arrayIndices) {
                out.writeInt(idx)
                encodeValue(out, args[idx], objectIdOf, 0)
            }
        }
        return baos.toByteArray()
    }

    fun encodeHostStatusOnly(status: Int): ByteArray = byteArrayOf(status.toByte())

    fun encodeHostThrew(thrown: Any?, objectIdOf: (JvmObject) -> Long): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.writeByte(HOST_THREW)
            encodeValue(out, thrown, objectIdOf, 0)
        }
        return baos.toByteArray()
    }
}

/**
 * Kotlin adapter invoked by C++20 `NativeJvmSession` (`nokia_jvm_jni_bridge.cpp`)
 * for class loading, subclass checks, CLDC/MIDP host calls, and cooperative progress.
 * Method names and signatures must stay synced with `nokia_jvm_jni_bridge.cpp`.
 */
@Suppress("unused")
class NativeJvmHostCallback(
    private val loader: JarClassLoader,
    private val host: HostMethodHandler,
    private val progressCheck: () -> Boolean,
    private val objectIdOf: (JvmObject) -> Long,
    private val objectForId: (Long, String) -> JvmObject
) {
    fun loadRawClassBytes(internalName: String): ByteArray? = loader.getClassBytes(internalName)

    fun isSubclassOf(subName: String, superName: String): Boolean =
        loader.isSubclassOf(subName, superName)

    fun invokeHostMethod(
        owner: String,
        name: String,
        desc: String,
        receiverPacket: ByteArray,
        argsPacket: ByteArray,
        isStatic: Boolean,
        isSpecial: Boolean
    ): ByteArray {
        val receiver = if (!isStatic && receiverPacket.isNotEmpty()) {
            DataInputStream(ByteArrayInputStream(receiverPacket)).use { inp ->
                JvmValuePacket.decodeValue(inp, objectForId, 0)
            }
        } else null
        val args = JvmValuePacket.decodeArgs(argsPacket, objectForId)
        return try {
            when (val res = host.invokeHostMethod(owner, name, desc, receiver, args, isStatic, isSpecial)) {
                is HostCallResult.NotHandled -> JvmValuePacket.encodeHostStatusOnly(JvmValuePacket.HOST_NOT_HANDLED)
                is HostCallResult.Handled -> JvmValuePacket.encodeHostHandled(res.returnValue, args, objectIdOf)
            }
        } catch (_: JvmMidletDestroyedException) {
            JvmValuePacket.encodeHostStatusOnly(JvmValuePacket.HOST_DESTROYED)
        } catch (_: JvmExecutionLimitException) {
            JvmValuePacket.encodeHostStatusOnly(JvmValuePacket.HOST_STEP_LIMIT)
        } catch (t: JvmThrowable) {
            JvmValuePacket.encodeHostThrew(t.obj, objectIdOf)
        } catch (t: Throwable) {
            JvmValuePacket.encodeHostThrew(t.message ?: t.javaClass.simpleName, objectIdOf)
        }
    }

    fun readHostStaticField(owner: String, name: String, desc: String): ByteArray {
        return when (val res = host.readHostStaticField(owner, name, desc)) {
            is HostCallResult.NotHandled -> JvmValuePacket.encodeHostStatusOnly(JvmValuePacket.HOST_NOT_HANDLED)
            is HostCallResult.Handled -> {
                val baos = ByteArrayOutputStream()
                DataOutputStream(baos).use { out ->
                    out.writeByte(JvmValuePacket.HOST_HANDLED)
                    JvmValuePacket.encodeValue(out, res.returnValue, objectIdOf, 0)
                }
                baos.toByteArray()
            }
        }
    }

    fun onUnsupportedCall(owner: String, name: String, desc: String) {
        host.onUnsupportedCall(owner, name, desc)
    }

    fun onCooperativeProgress(): Boolean = progressCheck()
}

/**
 * Native Nokia S40 OS J2ME runtime backed by pure C++20 `NokiaJvmInterpreter` in `libnokia_os.so`.
 *
 * ID allocation invariant:
 * - C++-created bytecode objects receive positive IDs (`1, 2, 3, ...`)
 * - Kotlin-created host objects receive negative IDs (`-1, -2, -3, ...`)
 * This guarantees collision-free shared object identity across the JNI boundary.
 */
class NativeJvmEngine(
    loader: JarClassLoader,
    host: HostMethodHandler,
    private val progressCheck: () -> Boolean
) : JvmRuntimeEngine {
    private val idToObject = ConcurrentHashMap<Long, JvmObject>()
    private val objectToId = IdentityHashMap<JvmObject, Long>()
    private val idLock = Any()
    private val nextHostId = AtomicLong(-1L)

    @Volatile
    private var maxSteps: Int = 8_000_000

    private val callback = NativeJvmHostCallback(
        loader = loader,
        host = host,
        progressCheck = progressCheck,
        objectIdOf = ::objectIdOf,
        objectForId = ::objectForId
    )

    @Volatile
    private var sessionHandle: Long = NokiaNativeBridge.jvmVmCreate(callback)

    val isActive: Boolean get() = sessionHandle != 0L

    override var maxStepsPerCall: Int
        get() = maxSteps
        set(value) {
            maxSteps = value.coerceAtLeast(1)
            val h = sessionHandle
            if (h != 0L) NokiaNativeBridge.jvmVmSetMaxSteps(h, maxSteps)
        }

    override val totalStepsExecuted: Long
        get() {
            val h = sessionHandle
            return if (h != 0L) NokiaNativeBridge.jvmVmTotalSteps(h) else 0L
        }

    override fun resetActiveStepBudget() {
        val h = sessionHandle
        if (h != 0L) NokiaNativeBridge.jvmVmResetStepBudget(h)
    }

    private fun objectIdOf(obj: JvmObject): Long {
        synchronized(idLock) {
            objectToId[obj]?.let { return it }
            val newId = nextHostId.getAndDecrement()
            objectToId[obj] = newId
            idToObject[newId] = obj
            return newId
        }
    }

    private fun objectForId(id: Long, className: String): JvmObject {
        idToObject[id]?.let { return it }
        synchronized(idLock) {
            idToObject[id]?.let { return it }
            val created = JvmObject(className.ifEmpty { "java/lang/Object" })
            idToObject[id] = created
            objectToId[created] = id
            return created
        }
    }

    override fun newInstance(className: String): JvmObject {
        val h = sessionHandle
        if (h == 0L) throw IllegalStateException("Native Nokia OS JVM session is not active")
        val id = NokiaNativeBridge.jvmVmNewInstance(h, className)
        if (id == 0L) throw IllegalStateException("Failed to instantiate $className in Nokia OS JVM")
        return objectForId(id, className)
    }

    override fun invokeStatic(owner: String, name: String, descriptor: String, args: Array<Any?>): Any? {
        val h = sessionHandle
        if (h == 0L) throw JvmMidletDestroyedException()
        val argsPkt = JvmValuePacket.encodeArgs(args, ::objectIdOf)
        return decodeExecResult(NokiaNativeBridge.jvmVmInvokeStatic(h, owner, name, descriptor, argsPkt))
    }

    override fun invokeVirtual(receiver: Any?, owner: String, name: String, descriptor: String, args: Array<Any?>): Any? {
        val h = sessionHandle
        if (h == 0L) throw JvmMidletDestroyedException()
        val recObj = receiver as? JvmObject ?: throw JvmThrowable(JvmObject("java/lang/NullPointerException"))
        val recId = objectIdOf(recObj)
        val argsPkt = JvmValuePacket.encodeArgs(args, ::objectIdOf)
        return decodeExecResult(NokiaNativeBridge.jvmVmInvokeVirtual(h, recId, owner, name, descriptor, argsPkt))
    }

    override fun invokeSpecial(receiver: Any?, owner: String, name: String, descriptor: String, args: Array<Any?>): Any? {
        val h = sessionHandle
        if (h == 0L) throw JvmMidletDestroyedException()
        val recObj = receiver as? JvmObject ?: throw JvmThrowable(JvmObject("java/lang/NullPointerException"))
        val recId = objectIdOf(recObj)
        val argsPkt = JvmValuePacket.encodeArgs(args, ::objectIdOf)
        return decodeExecResult(NokiaNativeBridge.jvmVmInvokeSpecial(h, recId, owner, name, descriptor, argsPkt))
    }

    private fun decodeExecResult(packet: ByteArray?): Any? {
        if (packet == null || packet.isEmpty()) return null
        DataInputStream(ByteArrayInputStream(packet)).use { inp ->
            return when (inp.readUnsignedByte()) {
                JvmValuePacket.EXEC_OK -> JvmValuePacket.decodeValue(inp, ::objectForId, 0)
                JvmValuePacket.EXEC_DESTROYED -> throw JvmMidletDestroyedException()
                JvmValuePacket.EXEC_STEP_LIMIT -> throw JvmExecutionLimitException(JvmValuePacket.readUtf8(inp))
                JvmValuePacket.EXEC_THREW -> {
                    val obj = JvmValuePacket.decodeValue(inp, ::objectForId, 0) as? JvmObject
                    val msg = JvmValuePacket.readUtf8(inp)
                    if (obj != null) throw JvmThrowable(obj)
                    throw RuntimeException(msg.ifBlank { "MIDlet exception" })
                }
                else -> throw RuntimeException(JvmValuePacket.readUtf8(inp).ifBlank { "Native JVM execution error" })
            }
        }
    }

    override fun close() {
        val h = sessionHandle
        sessionHandle = 0L
        if (h != 0L) {
            NokiaNativeBridge.jvmVmDestroy(h)
        }
        synchronized(idLock) {
            idToObject.clear()
            objectToId.clear()
        }
    }
}
