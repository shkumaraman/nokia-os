package com.example.j2me

/**
 * Core runtime value types and descriptor utilities for the pure-Kotlin
 * CLDC 1.1 / MIDP 2.0 JVM bytecode virtual machine.
 */

sealed class ConstantPoolEntry {
    data object Empty : ConstantPoolEntry()
    data class Utf8(val value: String) : ConstantPoolEntry()
    data class IntConst(val value: Int) : ConstantPoolEntry()
    data class FloatConst(val value: Float) : ConstantPoolEntry()
    data class LongConst(val value: Long) : ConstantPoolEntry()
    data class DoubleConst(val value: Double) : ConstantPoolEntry()
    data class ClassRef(val nameIndex: Int) : ConstantPoolEntry()
    data class StringRef(val stringIndex: Int) : ConstantPoolEntry()
    data class FieldRef(val classIndex: Int, val nameAndTypeIndex: Int) : ConstantPoolEntry()
    data class MethodRef(val classIndex: Int, val nameAndTypeIndex: Int) : ConstantPoolEntry()
    data class InterfaceMethodRef(val classIndex: Int, val nameAndTypeIndex: Int) : ConstantPoolEntry()
    data class NameAndType(val nameIndex: Int, val descriptorIndex: Int) : ConstantPoolEntry()
}

data class ExceptionHandler(
    val startPc: Int,
    val endPc: Int,
    val handlerPc: Int,
    val catchType: String? // null = finally/catch-all
)

data class CodeAttribute(
    val maxStack: Int,
    val maxLocals: Int,
    val code: ByteArray,
    val exceptions: List<ExceptionHandler>
)

data class JvmFieldInfo(
    val accessFlags: Int,
    val name: String,
    val descriptor: String,
    val constantValue: Any? = null
) {
    val isStatic: Boolean get() = (accessFlags and ACC_STATIC) != 0
}

data class JvmMethodInfo(
    val owner: String,
    val accessFlags: Int,
    val name: String,
    val descriptor: String,
    val code: CodeAttribute?
) {
    val isStatic: Boolean get() = (accessFlags and ACC_STATIC) != 0
    val isNative: Boolean get() = (accessFlags and ACC_NATIVE) != 0
    val isAbstract: Boolean get() = (accessFlags and ACC_ABSTRACT) != 0
}

data class JvmClassFile(
    val name: String,
    val superName: String?,
    val interfaces: List<String>,
    val accessFlags: Int,
    val constantPool: Array<ConstantPoolEntry>,
    val fields: List<JvmFieldInfo>,
    val methods: List<JvmMethodInfo>
) {
    private val methodMap: Map<String, JvmMethodInfo> = methods.associateBy { "${it.name}${it.descriptor}" }
    private val fieldMap: Map<String, JvmFieldInfo> = fields.associateBy { "${it.name}:${it.descriptor}" }

    fun findMethod(name: String, descriptor: String): JvmMethodInfo? = methodMap["$name$descriptor"]
    fun findField(name: String, descriptor: String): JvmFieldInfo? = fieldMap["$name:$descriptor"]

    fun getUtf8(index: Int): String =
        (constantPool.getOrNull(index) as? ConstantPoolEntry.Utf8)?.value ?: ""

    fun getClassName(index: Int): String {
        val ref = constantPool.getOrNull(index) as? ConstantPoolEntry.ClassRef ?: return ""
        return getUtf8(ref.nameIndex)
    }

    fun getMemberRef(index: Int): Triple<String, String, String>? {
        val (clsIdx, ntIdx) = when (val entry = constantPool.getOrNull(index)) {
            is ConstantPoolEntry.FieldRef -> entry.classIndex to entry.nameAndTypeIndex
            is ConstantPoolEntry.MethodRef -> entry.classIndex to entry.nameAndTypeIndex
            is ConstantPoolEntry.InterfaceMethodRef -> entry.classIndex to entry.nameAndTypeIndex
            else -> return null
        }
        val nt = constantPool.getOrNull(ntIdx) as? ConstantPoolEntry.NameAndType ?: return null
        return Triple(getClassName(clsIdx), getUtf8(nt.nameIndex), getUtf8(nt.descriptorIndex))
    }

    fun resolveLdc(index: Int): Any? = when (val entry = constantPool.getOrNull(index)) {
        is ConstantPoolEntry.IntConst -> entry.value
        is ConstantPoolEntry.FloatConst -> entry.value
        is ConstantPoolEntry.LongConst -> entry.value
        is ConstantPoolEntry.DoubleConst -> entry.value
        is ConstantPoolEntry.StringRef -> getUtf8(entry.stringIndex)
        is ConstantPoolEntry.ClassRef -> JvmClassToken(getUtf8(entry.nameIndex))
        else -> null
    }
}

data class JvmClassToken(val className: String)

/**
 * Runtime object instance in the sandboxed JVM.
 * Host-backed objects (StringBuffer, Graphics, Image, Vector, etc.) store native state in [nativeData].
 */
open class JvmObject(
    val className: String,
    var nativeData: Any? = null
) {
    val fields: HashMap<String, Any?> = HashMap()

    fun getInt(key: String, default: Int = 0): Int = when (val v = fields[key]) {
        is Int -> v
        is Boolean -> if (v) 1 else 0
        is Byte -> v.toInt()
        is Short -> v.toInt()
        is Char -> v.code
        is Number -> v.toInt()
        else -> default
    }

    fun getLong(key: String, default: Long = 0L): Long = when (val v = fields[key]) {
        is Long -> v
        is Number -> v.toLong()
        else -> default
    }

    fun getFloat(key: String, default: Float = 0f): Float = when (val v = fields[key]) {
        is Float -> v
        is Number -> v.toFloat()
        else -> default
    }

    fun getDouble(key: String, default: Double = 0.0): Double = when (val v = fields[key]) {
        is Double -> v
        is Number -> v.toDouble()
        else -> default
    }

    override fun toString(): String = "JvmObject($className)"
}

class JvmThrowable(val obj: JvmObject) : RuntimeException(obj.fields["detailMessage"] as? String ?: obj.className)

class JvmExecutionLimitException(message: String) : RuntimeException(message)

class JvmMidletDestroyedException : RuntimeException("MIDlet destroyed")

const val ACC_STATIC = 0x0008
const val ACC_NATIVE = 0x0100
const val ACC_ABSTRACT = 0x0400

object JvmDescriptors {
    fun countArgs(descriptor: String): Int {
        var count = 0
        var i = 1 // skip '('
        while (i < descriptor.length && descriptor[i] != ')') {
            when (descriptor[i]) {
                'L' -> {
                    i = descriptor.indexOf(';', i)
                    if (i < 0) return count
                    count++
                    i++
                }
                '[' -> {
                    while (i < descriptor.length && descriptor[i] == '[') i++
                    if (i < descriptor.length && descriptor[i] == 'L') {
                        i = descriptor.indexOf(';', i)
                        if (i < 0) return count
                    }
                    count++
                    i++
                }
                'J', 'D' -> {
                    count++
                    i++
                }
                else -> {
                    count++
                    i++
                }
            }
        }
        return count
    }

    fun isWideArg(typeChar: Char): Boolean = typeChar == 'J' || typeChar == 'D'

    fun argTypes(descriptor: String): List<String> {
        val result = mutableListOf<String>()
        var i = 1
        while (i < descriptor.length && descriptor[i] != ')') {
            val start = i
            when (descriptor[i]) {
                'L' -> {
                    val end = descriptor.indexOf(';', i)
                    if (end < 0) break
                    i = end + 1
                }
                '[' -> {
                    while (i < descriptor.length && descriptor[i] == '[') i++
                    if (i < descriptor.length && descriptor[i] == 'L') {
                        val end = descriptor.indexOf(';', i)
                        if (end < 0) break
                        i = end + 1
                    } else {
                        i++
                    }
                }
                else -> i++
            }
            result.add(descriptor.substring(start, i))
        }
        return result
    }

    fun returnType(descriptor: String): String {
        val idx = descriptor.indexOf(')')
        return if (idx >= 0 && idx + 1 < descriptor.length) descriptor.substring(idx + 1) else "V"
    }

    fun defaultValue(descriptor: String): Any? = when (descriptor.firstOrNull()) {
        'I', 'B', 'S', 'C', 'Z' -> 0
        'J' -> 0L
        'F' -> 0f
        'D' -> 0.0
        else -> null
    }
}

object JvmConvert {
    fun toInt(v: Any?): Int = when (v) {
        is Int -> v
        is Boolean -> if (v) 1 else 0
        is Byte -> v.toInt()
        is Short -> v.toInt()
        is Char -> v.code
        is Long -> v.toInt()
        is Float -> v.toInt()
        is Double -> v.toInt()
        null -> 0
        else -> 0
    }

    fun toLong(v: Any?): Long = when (v) {
        is Long -> v
        is Int -> v.toLong()
        is Number -> v.toLong()
        is Boolean -> if (v) 1L else 0L
        is Char -> v.code.toLong()
        else -> 0L
    }

    fun toFloat(v: Any?): Float = when (v) {
        is Float -> v
        is Number -> v.toFloat()
        else -> 0f
    }

    fun toDouble(v: Any?): Double = when (v) {
        is Double -> v
        is Number -> v.toDouble()
        else -> 0.0
    }

    fun asString(v: Any?): String = when (v) {
        null -> "null"
        is String -> v
        is JvmObject -> (v.nativeData as? StringBuilder)?.toString()
            ?: (v.nativeData as? String)
            ?: v.fields["detailMessage"]?.toString()
            ?: v.toString()
        else -> v.toString()
    }
}
