package com.example.j2me

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.Random
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Native CLDC 1.1 standard library implementation (`java/lang`, `java/io`, `java/util`)
 * backing the sandboxed J2ME bytecode VM.
 */
class CldcLibraryHandler(
    private val loader: JarClassLoader,
    private val onStartThread: (JvmObject) -> Unit,
    private val onScheduleTimerTask: (JvmObject, Long, Long) -> Unit,
    private val onLog: (String) -> Unit,
    private val onCooperativeProgress: () -> Unit = {}
) {
    private val rng = Random()

    fun handle(
        owner: String,
        name: String,
        desc: String,
        receiver: Any?,
        args: Array<Any?>,
        isStatic: Boolean
    ): HostCallResult = when (owner) {
        "java/lang/Object" -> when (name) {
            "<init>" -> HostCallResult.Handled(null)
            "getClass" -> HostCallResult.Handled(
                JvmObject("java/lang/Class", nativeData = (receiver as? JvmObject)?.className ?: receiver?.javaClass?.name?.replace('.', '/') ?: "java/lang/Object")
            )
            "toString" -> HostCallResult.Handled(JvmConvert.asString(receiver))
            "hashCode" -> HostCallResult.Handled(System.identityHashCode(receiver))
            "equals" -> {
                val other = args.getOrNull(0)
                val eq = receiver === other || (receiver is String && other is String && receiver == other)
                HostCallResult.Handled(if (eq) 1 else 0)
            }
            "notify", "notifyAll" -> HostCallResult.Handled(null)
            "wait" -> {
                if (Thread.currentThread().isInterrupted) throw JvmMidletDestroyedException()
                val timeout = if (args.isNotEmpty()) JvmConvert.toLong(args[0]).coerceIn(1L, 120L) else 16L
                try { Thread.sleep(timeout) } catch (_: InterruptedException) { throw JvmMidletDestroyedException() }
                onCooperativeProgress()
                HostCallResult.Handled(null)
            }
            else -> HostCallResult.NotHandled
        }
        "java/lang/Class" -> handleClass(name, receiver, args)
        "java/lang/String" -> handleString(name, desc, receiver, args, isStatic)
        "java/lang/StringBuffer", "java/lang/StringBuilder" -> handleStringBuffer(owner, name, desc, receiver, args)
        "java/lang/System" -> handleSystem(name, args)
        "java/lang/Math" -> handleMath(name, desc, args)
        "java/lang/Integer" -> handleInteger(name, desc, receiver, args, isStatic)
        "java/lang/Long" -> handleLong(name, desc, receiver, args, isStatic)
        "java/lang/Byte" -> handleByte(name, desc, receiver, args, isStatic)
        "java/lang/Short" -> handleShort(name, desc, receiver, args, isStatic)
        "java/lang/Float" -> handleFloat(name, desc, receiver, args, isStatic)
        "java/lang/Double" -> handleDouble(name, desc, receiver, args, isStatic)
        "java/lang/Boolean" -> when (name) {
            "<init>" -> { (receiver as? JvmObject)?.nativeData = JvmConvert.toInt(args[0]) != 0; HostCallResult.Handled(null) }
            "booleanValue" -> HostCallResult.Handled(if ((receiver as? JvmObject)?.nativeData == true) 1 else 0)
            "valueOf" -> HostCallResult.Handled(JvmObject("java/lang/Boolean", nativeData = if (desc.startsWith("(Z")) JvmConvert.toInt(args[0]) != 0 else JvmConvert.asString(args[0]).equals("true", true)))
            "equals" -> {
                val other = args.getOrNull(0) as? JvmObject
                val eq = other?.className == "java/lang/Boolean" && other.nativeData == (receiver as? JvmObject)?.nativeData
                HostCallResult.Handled(if (eq) 1 else 0)
            }
            "hashCode" -> HostCallResult.Handled(if ((receiver as? JvmObject)?.nativeData == true) 1231 else 1237)
            "toString" -> HostCallResult.Handled(if (isStatic) (if (JvmConvert.toInt(args[0]) != 0) "true" else "false") else ((receiver as? JvmObject)?.nativeData == true).toString())
            else -> HostCallResult.NotHandled
        }
        "java/lang/Character" -> when (name) {
            "toLowerCase" -> HostCallResult.Handled(JvmConvert.toInt(args[0]).toChar().lowercaseChar().code)
            "toUpperCase" -> HostCallResult.Handled(JvmConvert.toInt(args[0]).toChar().uppercaseChar().code)
            "isDigit" -> HostCallResult.Handled(if (JvmConvert.toInt(args[0]).toChar().isDigit()) 1 else 0)
            "isLetter" -> HostCallResult.Handled(if (JvmConvert.toInt(args[0]).toChar().isLetter()) 1 else 0)
            "digit" -> HostCallResult.Handled(Character.digit(JvmConvert.toInt(args[0]).toChar(), JvmConvert.toInt(args[1])))
            else -> HostCallResult.NotHandled
        }
        "java/lang/Runtime" -> when (name) {
            "getRuntime" -> HostCallResult.Handled(JvmObject("java/lang/Runtime"))
            "freeMemory" -> HostCallResult.Handled(Runtime.getRuntime().freeMemory())
            "totalMemory" -> HostCallResult.Handled(Runtime.getRuntime().totalMemory())
            "gc" -> HostCallResult.Handled(null)
            else -> HostCallResult.NotHandled
        }
        "java/lang/Thread" -> handleThread(name, desc, receiver, args, isStatic)
        "java/lang/Throwable", "java/lang/Error", "java/lang/OutOfMemoryError",
        "java/lang/Exception", "java/lang/RuntimeException",
        "java/lang/SecurityException", "java/lang/ArithmeticException",
        "java/lang/ClassCastException", "java/lang/IndexOutOfBoundsException",
        "java/lang/StringIndexOutOfBoundsException", "java/lang/IllegalStateException",
        "java/lang/UnsupportedOperationException",
        "java/lang/NullPointerException", "java/lang/IllegalArgumentException",
        "java/lang/ArrayIndexOutOfBoundsException", "java/lang/NumberFormatException",
        "java/util/NoSuchElementException", "java/io/IOException", "java/io/EOFException" -> when (name) {
            "<init>" -> {
                val obj = receiver as? JvmObject
                if (obj != null && args.isNotEmpty()) obj.fields["detailMessage"] = JvmConvert.asString(args[0])
                HostCallResult.Handled(null)
            }
            "getMessage" -> HostCallResult.Handled((receiver as? JvmObject)?.fields?.get("detailMessage"))
            "printStackTrace" -> { onLog("Exception: ${(receiver as? JvmObject)?.className}: ${(receiver as? JvmObject)?.fields?.get("detailMessage")}"); HostCallResult.Handled(null) }
            "toString" -> HostCallResult.Handled("${(receiver as? JvmObject)?.className}: ${(receiver as? JvmObject)?.fields?.get("detailMessage") ?: ""}")
            else -> HostCallResult.NotHandled
        }
        "java/io/PrintStream" -> when (name) {
            "println", "print" -> { onLog(if (args.isNotEmpty()) JvmConvert.asString(args[0]) else ""); HostCallResult.Handled(null) }
            "flush", "close" -> HostCallResult.Handled(null)
            else -> HostCallResult.NotHandled
        }
        "java/io/ByteArrayInputStream" -> handleByteArrayIn(name, desc, receiver, args)
        "java/io/DataInputStream" -> handleDataIn(name, desc, receiver, args)
        "java/io/InputStreamReader", "java/io/Reader" -> handleInputStreamReader(name, receiver, args)
        "java/io/InputStream" -> handleInputStream(name, desc, receiver, args)
        "java/io/ByteArrayOutputStream" -> handleByteArrayOut(name, desc, receiver, args)
        "java/io/DataOutputStream" -> handleDataOut(name, desc, receiver, args)
        "java/io/OutputStream" -> handleOutputStream(name, desc, receiver, args)
        "java/util/Vector", "java/util/Stack" -> handleVector(name, desc, receiver, args)
        "java/util/Hashtable" -> handleHashtable(name, desc, receiver, args)
        "java/util/Enumeration" -> handleEnumeration(name, receiver)
        "java/util/Random" -> handleRandom(name, desc, receiver, args)
        "java/util/Date" -> handleDate(name, receiver, args)
        "java/util/TimeZone" -> handleTimeZone(name, receiver, args, isStatic)
        "java/util/Calendar" -> handleCalendar(name, receiver, args, isStatic)
        "java/util/Timer" -> when (name) {
            "<init>" -> HostCallResult.Handled(null)
            "schedule", "scheduleAtFixedRate" -> {
                val task = args.getOrNull(0) as? JvmObject
                val delayMs = JvmConvert.toLong(args.getOrNull(1)).coerceAtLeast(16L)
                val periodMs = if (args.size >= 3) JvmConvert.toLong(args[2]).coerceAtLeast(16L) else 0L
                if (task != null) onScheduleTimerTask(task, delayMs, periodMs)
                HostCallResult.Handled(null)
            }
            "cancel" -> HostCallResult.Handled(null)
            else -> HostCallResult.NotHandled
        }
        "java/util/TimerTask" -> when (name) {
            "<init>", "cancel" -> HostCallResult.Handled(null)
            "scheduledExecutionTime" -> HostCallResult.Handled(System.currentTimeMillis())
            else -> HostCallResult.NotHandled
        }
        else -> HostCallResult.NotHandled
    }

    private fun handleClass(name: String, receiver: Any?, args: Array<Any?>): HostCallResult = when (name) {
        "forName" -> {
            val cls = JvmConvert.asString(args[0]).replace('.', '/')
            HostCallResult.Handled(JvmObject("java/lang/Class", nativeData = cls))
        }
        "getResourceAsStream" -> {
            val path = JvmConvert.asString(args[0])
            val bytes = loader.getResource(path)
            if (bytes != null) {
                HostCallResult.Handled(JvmObject("java/io/ByteArrayInputStream", nativeData = ByteArrayInputStream(bytes)))
            } else {
                HostCallResult.Handled(null)
            }
        }
        "getName" -> HostCallResult.Handled(((receiver as? JvmObject)?.nativeData as? String ?: "java/lang/Object").replace('/', '.'))
        else -> HostCallResult.NotHandled
    }

    private fun handleString(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult {
        if (isStatic && name == "valueOf") {
            val v = args.getOrNull(0)
            val str = when {
                desc.startsWith("(Z") -> (JvmConvert.toInt(v) != 0).toString()
                desc.startsWith("(C") -> JvmConvert.toInt(v).toChar().toString()
                desc.startsWith("([C") && args.size == 3 && v is CharArray ->
                    String(v, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]))
                desc.startsWith("([C") && v is CharArray -> String(v)
                else -> JvmConvert.asString(v)
            }
            return HostCallResult.Handled(str)
        }
        val s = JvmConvert.asString(receiver)
        return when (name) {
            "<init>" -> {
                if (receiver is JvmObject) {
                    val built = when {
                        args.isEmpty() -> ""
                        args[0] is String -> args[0] as String
                        args[0] is CharArray && args.size >= 3 ->
                            String(args[0] as CharArray, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]))
                        args[0] is CharArray -> String(args[0] as CharArray)
                        args[0] is ByteArray && args.size >= 4 -> {
                            val cs = runCatching { java.nio.charset.Charset.forName(JvmConvert.asString(args[3])) }.getOrDefault(Charsets.UTF_8)
                            String(args[0] as ByteArray, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), cs)
                        }
                        args[0] is ByteArray && args.size == 3 ->
                            String(args[0] as ByteArray, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), Charsets.UTF_8)
                        args[0] is ByteArray && args.size == 2 -> {
                            val cs = runCatching { java.nio.charset.Charset.forName(JvmConvert.asString(args[1])) }.getOrDefault(Charsets.UTF_8)
                            String(args[0] as ByteArray, cs)
                        }
                        args[0] is ByteArray -> String(args[0] as ByteArray, Charsets.UTF_8)
                        args[0] is JvmObject -> JvmConvert.asString(args[0])
                        else -> ""
                    }
                    receiver.nativeData = built
                }
                HostCallResult.Handled(null)
            }
            "length" -> HostCallResult.Handled(s.length)
            "charAt" -> HostCallResult.Handled(s[JvmConvert.toInt(args[0])].code)
            "substring" -> {
                val start = JvmConvert.toInt(args[0]).coerceIn(0, s.length)
                val end = if (args.size >= 2) JvmConvert.toInt(args[1]).coerceIn(start, s.length) else s.length
                HostCallResult.Handled(s.substring(start, end))
            }
            "concat" -> HostCallResult.Handled(s + JvmConvert.asString(args[0]))
            "equals" -> {
                val other = args.getOrNull(0)
                val isStr = other is String || (other as? JvmObject)?.className == "java/lang/String"
                HostCallResult.Handled(if (isStr && s == JvmConvert.asString(other)) 1 else 0)
            }
            "equalsIgnoreCase" -> HostCallResult.Handled(if (s.equals(JvmConvert.asString(args[0]), true)) 1 else 0)
            "compareTo" -> HostCallResult.Handled(s.compareTo(JvmConvert.asString(args[0])))
            "startsWith" -> HostCallResult.Handled(if (s.startsWith(JvmConvert.asString(args[0]), if (args.size >= 2) JvmConvert.toInt(args[1]) else 0)) 1 else 0)
            "endsWith" -> HostCallResult.Handled(if (s.endsWith(JvmConvert.asString(args[0]))) 1 else 0)
            "indexOf" -> {
                val from = if (args.size >= 2) JvmConvert.toInt(args[1]) else 0
                val res = if (desc.startsWith("(I")) s.indexOf(JvmConvert.toInt(args[0]).toChar(), from)
                else s.indexOf(JvmConvert.asString(args[0]), from)
                HostCallResult.Handled(res)
            }
            "lastIndexOf" -> {
                val res = if (desc.startsWith("(I")) {
                    if (args.size >= 2) s.lastIndexOf(JvmConvert.toInt(args[0]).toChar(), JvmConvert.toInt(args[1]))
                    else s.lastIndexOf(JvmConvert.toInt(args[0]).toChar())
                } else s.lastIndexOf(JvmConvert.asString(args[0]))
                HostCallResult.Handled(res)
            }
            "toLowerCase" -> HostCallResult.Handled(s.lowercase(Locale.ROOT))
            "toUpperCase" -> HostCallResult.Handled(s.uppercase(Locale.ROOT))
            "trim" -> HostCallResult.Handled(s.trim())
            "replace" -> HostCallResult.Handled(s.replace(JvmConvert.toInt(args[0]).toChar(), JvmConvert.toInt(args[1]).toChar()))
            "toCharArray" -> HostCallResult.Handled(s.toCharArray())
            "getBytes" -> {
                val cs = if (args.isNotEmpty()) {
                    runCatching { java.nio.charset.Charset.forName(JvmConvert.asString(args[0])) }.getOrDefault(Charsets.UTF_8)
                } else Charsets.UTF_8
                HostCallResult.Handled(s.toByteArray(cs))
            }
            "regionMatches" -> {
                val ignoreCase = args.size >= 5 && JvmConvert.toInt(args[0]) != 0
                val off = if (args.size >= 5) 1 else 0
                val toffset = JvmConvert.toInt(args.getOrNull(off))
                val other = JvmConvert.asString(args.getOrNull(off + 1))
                val ooffset = JvmConvert.toInt(args.getOrNull(off + 2))
                val len = JvmConvert.toInt(args.getOrNull(off + 3))
                HostCallResult.Handled(if (s.regionMatches(toffset, other, ooffset, len, ignoreCase)) 1 else 0)
            }
            "intern" -> HostCallResult.Handled(s.intern())
            "getChars" -> {
                val srcBegin = JvmConvert.toInt(args[0])
                val srcEnd = JvmConvert.toInt(args[1])
                val dst = args[2] as CharArray
                val dstBegin = JvmConvert.toInt(args[3])
                s.toCharArray(dst, dstBegin, srcBegin, srcEnd)
                HostCallResult.Handled(null)
            }
            "toString" -> HostCallResult.Handled(s)
            "hashCode" -> HostCallResult.Handled(s.hashCode())
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleStringBuffer(owner: String, name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        val sb = (obj.nativeData as? StringBuilder) ?: StringBuilder().also { obj.nativeData = it }
        return when (name) {
            "<init>" -> {
                if (args.isNotEmpty() && desc.startsWith("(Ljava/lang/String;")) sb.append(JvmConvert.asString(args[0]))
                HostCallResult.Handled(null)
            }
            "append" -> {
                val v = args.getOrNull(0)
                when {
                    desc.startsWith("(Z") -> sb.append(JvmConvert.toInt(v) != 0)
                    desc.startsWith("(C") -> sb.append(JvmConvert.toInt(v).toChar())
                    desc.startsWith("(I") -> sb.append(JvmConvert.toInt(v))
                    desc.startsWith("(J") -> sb.append(JvmConvert.toLong(v))
                    desc.startsWith("(F") -> sb.append(JvmConvert.toFloat(v))
                    desc.startsWith("(D") -> sb.append(JvmConvert.toDouble(v))
                    v is CharArray && args.size == 3 -> sb.append(v, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]))
                    v is CharArray -> sb.append(v)
                    else -> sb.append(JvmConvert.asString(v))
                }
                HostCallResult.Handled(obj)
            }
            "insert" -> {
                val offset = JvmConvert.toInt(args[0]).coerceIn(0, sb.length)
                sb.insert(offset, JvmConvert.asString(args.getOrNull(1)))
                HostCallResult.Handled(obj)
            }
            "delete" -> { sb.delete(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1])); HostCallResult.Handled(obj) }
            "deleteCharAt" -> { sb.deleteCharAt(JvmConvert.toInt(args[0])); HostCallResult.Handled(obj) }
            "length" -> HostCallResult.Handled(sb.length)
            "capacity" -> HostCallResult.Handled(sb.capacity())
            "ensureCapacity" -> { sb.ensureCapacity(JvmConvert.toInt(args.getOrNull(0))); HostCallResult.Handled(null) }
            "trimToSize" -> { sb.trimToSize(); HostCallResult.Handled(null) }
            "setLength" -> { sb.setLength(JvmConvert.toInt(args[0]).coerceAtLeast(0)); HostCallResult.Handled(null) }
            "charAt" -> HostCallResult.Handled(sb[JvmConvert.toInt(args[0])].code)
            "setCharAt" -> { sb.setCharAt(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]).toChar()); HostCallResult.Handled(null) }
            "reverse" -> { sb.reverse(); HostCallResult.Handled(obj) }
            "substring" -> {
                val start = JvmConvert.toInt(args[0]).coerceIn(0, sb.length)
                val end = if (args.size >= 2) JvmConvert.toInt(args[1]).coerceIn(start, sb.length) else sb.length
                HostCallResult.Handled(sb.substring(start, end))
            }
            "indexOf" -> {
                val from = if (args.size >= 2) JvmConvert.toInt(args[1]) else 0
                HostCallResult.Handled(sb.indexOf(JvmConvert.asString(args[0]), from))
            }
            "lastIndexOf" -> {
                val str = JvmConvert.asString(args[0])
                HostCallResult.Handled(if (args.size >= 2) sb.lastIndexOf(str, JvmConvert.toInt(args[1])) else sb.lastIndexOf(str))
            }
            "replace" -> {
                val start = JvmConvert.toInt(args[0]).coerceIn(0, sb.length)
                val end = JvmConvert.toInt(args[1]).coerceIn(start, sb.length)
                sb.replace(start, end, JvmConvert.asString(args[2]))
                HostCallResult.Handled(obj)
            }
            "toString" -> HostCallResult.Handled(sb.toString())
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleSystem(name: String, args: Array<Any?>): HostCallResult = when (name) {
        "currentTimeMillis" -> HostCallResult.Handled(System.currentTimeMillis())
        "identityHashCode" -> HostCallResult.Handled(System.identityHashCode(args.getOrNull(0)))
        "gc" -> HostCallResult.Handled(null)
        "getProperty" -> {
            val key = JvmConvert.asString(args[0])
            val valStr = when (key) {
                "microedition.platform" -> "Nokia6300/07.21"
                "microedition.profiles" -> "MIDP-2.0"
                "microedition.configuration" -> "CLDC-1.1"
                "microedition.locale" -> "en-US"
                "microedition.encoding" -> "UTF-8"
                else -> null
            }
            HostCallResult.Handled(valStr)
        }
        "arraycopy" -> {
            val src = args[0]
            val srcPos = JvmConvert.toInt(args[1])
            val dst = args[2]
            val dstPos = JvmConvert.toInt(args[3])
            val len = JvmConvert.toInt(args[4])
            if (src != null && dst != null && len > 0) {
                System.arraycopy(src, srcPos, dst, dstPos, len)
            }
            HostCallResult.Handled(null)
        }
        "exit" -> throw JvmMidletDestroyedException()
        else -> HostCallResult.NotHandled
    }

    private fun handleMath(name: String, desc: String, args: Array<Any?>): HostCallResult = when (name) {
        "abs" -> when {
            desc.startsWith("(I") -> HostCallResult.Handled(abs(JvmConvert.toInt(args[0])))
            desc.startsWith("(J") -> HostCallResult.Handled(abs(JvmConvert.toLong(args[0])))
            desc.startsWith("(F") -> HostCallResult.Handled(abs(JvmConvert.toFloat(args[0])))
            else -> HostCallResult.Handled(abs(JvmConvert.toDouble(args[0])))
        }
        "min" -> when {
            desc.startsWith("(II") -> HostCallResult.Handled(min(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1])))
            desc.startsWith("(JJ") -> HostCallResult.Handled(min(JvmConvert.toLong(args[0]), JvmConvert.toLong(args[1])))
            desc.startsWith("(FF") -> HostCallResult.Handled(min(JvmConvert.toFloat(args[0]), JvmConvert.toFloat(args[1])))
            else -> HostCallResult.Handled(min(JvmConvert.toDouble(args[0]), JvmConvert.toDouble(args[1])))
        }
        "max" -> when {
            desc.startsWith("(II") -> HostCallResult.Handled(max(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1])))
            desc.startsWith("(JJ") -> HostCallResult.Handled(max(JvmConvert.toLong(args[0]), JvmConvert.toLong(args[1])))
            desc.startsWith("(FF") -> HostCallResult.Handled(max(JvmConvert.toFloat(args[0]), JvmConvert.toFloat(args[1])))
            else -> HostCallResult.Handled(max(JvmConvert.toDouble(args[0]), JvmConvert.toDouble(args[1])))
        }
        "sqrt" -> HostCallResult.Handled(sqrt(JvmConvert.toDouble(args[0])))
        "sin" -> HostCallResult.Handled(sin(JvmConvert.toDouble(args[0])))
        "cos" -> HostCallResult.Handled(cos(JvmConvert.toDouble(args[0])))
        "tan" -> HostCallResult.Handled(tan(JvmConvert.toDouble(args[0])))
        "asin" -> HostCallResult.Handled(asin(JvmConvert.toDouble(args[0])))
        "acos" -> HostCallResult.Handled(acos(JvmConvert.toDouble(args[0])))
        "atan" -> HostCallResult.Handled(atan(JvmConvert.toDouble(args[0])))
        "atan2" -> HostCallResult.Handled(atan2(JvmConvert.toDouble(args[0]), JvmConvert.toDouble(args[1])))
        "pow" -> HostCallResult.Handled(JvmConvert.toDouble(args[0]).pow(JvmConvert.toDouble(args[1])))
        "exp" -> HostCallResult.Handled(exp(JvmConvert.toDouble(args[0])))
        "log" -> HostCallResult.Handled(ln(JvmConvert.toDouble(args[0])))
        "round" -> if (desc.startsWith("(F")) HostCallResult.Handled(round(JvmConvert.toFloat(args[0])).toInt())
        else HostCallResult.Handled(round(JvmConvert.toDouble(args[0])).toLong())
        "floor" -> HostCallResult.Handled(floor(JvmConvert.toDouble(args[0])))
        "ceil" -> HostCallResult.Handled(kotlin.math.ceil(JvmConvert.toDouble(args[0])))
        "toRadians" -> HostCallResult.Handled(Math.toRadians(JvmConvert.toDouble(args[0])))
        "toDegrees" -> HostCallResult.Handled(Math.toDegrees(JvmConvert.toDouble(args[0])))
        else -> HostCallResult.NotHandled
    }

    private fun handleInteger(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult = when {
        name == "<init>" -> { (receiver as? JvmObject)?.nativeData = JvmConvert.toInt(args[0]); HostCallResult.Handled(null) }
        name == "intValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData))
        name == "byteValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toInt())
        name == "shortValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toShort().toInt())
        name == "longValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toLong())
        name == "floatValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toFloat())
        name == "doubleValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toDouble())
        name == "parseInt" -> {
            val s = JvmConvert.asString(args[0]).trim()
            val radix = if (args.size >= 2) JvmConvert.toInt(args[1]) else 10
            HostCallResult.Handled(s.toIntOrNull(radix) ?: 0)
        }
        name == "toString" && isStatic -> HostCallResult.Handled(JvmConvert.toInt(args[0]).toString(if (args.size >= 2) JvmConvert.toInt(args[1]) else 10))
        name == "toHexString" -> HostCallResult.Handled(Integer.toHexString(JvmConvert.toInt(args[0])))
        name == "toBinaryString" -> HostCallResult.Handled(Integer.toBinaryString(JvmConvert.toInt(args[0])))
        name == "toOctalString" -> HostCallResult.Handled(Integer.toOctalString(JvmConvert.toInt(args[0])))
        name == "toString" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toString())
        name == "equals" -> {
            val other = args.getOrNull(0) as? JvmObject
            HostCallResult.Handled(if (other?.className == "java/lang/Integer" && JvmConvert.toInt(other.nativeData) == JvmConvert.toInt((receiver as? JvmObject)?.nativeData)) 1 else 0)
        }
        name == "hashCode" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData))
        name == "valueOf" -> HostCallResult.Handled(JvmObject("java/lang/Integer", nativeData = if (desc.startsWith("(I")) JvmConvert.toInt(args[0]) else JvmConvert.asString(args[0]).trim().toIntOrNull() ?: 0))
        else -> HostCallResult.NotHandled
    }

    private fun handleLong(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult = when {
        name == "<init>" -> { (receiver as? JvmObject)?.nativeData = JvmConvert.toLong(args[0]); HostCallResult.Handled(null) }
        name == "longValue" -> HostCallResult.Handled(JvmConvert.toLong((receiver as? JvmObject)?.nativeData))
        name == "intValue" -> HostCallResult.Handled(JvmConvert.toLong((receiver as? JvmObject)?.nativeData).toInt())
        name == "byteValue" -> HostCallResult.Handled(JvmConvert.toLong((receiver as? JvmObject)?.nativeData).toByte().toInt())
        name == "shortValue" -> HostCallResult.Handled(JvmConvert.toLong((receiver as? JvmObject)?.nativeData).toShort().toInt())
        name == "floatValue" -> HostCallResult.Handled(JvmConvert.toLong((receiver as? JvmObject)?.nativeData).toFloat())
        name == "doubleValue" -> HostCallResult.Handled(JvmConvert.toLong((receiver as? JvmObject)?.nativeData).toDouble())
        name == "parseLong" -> HostCallResult.Handled(JvmConvert.asString(args[0]).trim().toLongOrNull(if (args.size >= 2) JvmConvert.toInt(args[1]) else 10) ?: 0L)
        name == "toHexString" -> HostCallResult.Handled(java.lang.Long.toHexString(JvmConvert.toLong(args[0])))
        name == "toString" && isStatic -> HostCallResult.Handled(JvmConvert.toLong(args[0]).toString(if (args.size >= 2) JvmConvert.toInt(args[1]) else 10))
        name == "toString" -> HostCallResult.Handled(JvmConvert.toLong((receiver as? JvmObject)?.nativeData).toString())
        name == "equals" -> {
            val other = args.getOrNull(0) as? JvmObject
            HostCallResult.Handled(if (other?.className == "java/lang/Long" && JvmConvert.toLong(other.nativeData) == JvmConvert.toLong((receiver as? JvmObject)?.nativeData)) 1 else 0)
        }
        name == "hashCode" -> {
            val v = JvmConvert.toLong((receiver as? JvmObject)?.nativeData)
            HostCallResult.Handled((v xor (v ushr 32)).toInt())
        }
        name == "valueOf" -> HostCallResult.Handled(JvmObject("java/lang/Long", nativeData = if (desc.startsWith("(J")) JvmConvert.toLong(args[0]) else JvmConvert.asString(args[0]).trim().toLongOrNull() ?: 0L))
        else -> HostCallResult.NotHandled
    }

    private fun handleByte(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult = when {
        name == "<init>" -> { (receiver as? JvmObject)?.nativeData = JvmConvert.toInt(args[0]).toByte(); HostCallResult.Handled(null) }
        name == "byteValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toInt())
        name == "shortValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toInt())
        name == "intValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toInt())
        name == "longValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toLong())
        name == "parseByte" -> HostCallResult.Handled((JvmConvert.asString(args[0]).trim().toByteOrNull(if (args.size >= 2) JvmConvert.toInt(args[1]) else 10) ?: 0).toInt())
        name == "valueOf" -> HostCallResult.Handled(JvmObject("java/lang/Byte", nativeData = if (desc.startsWith("(B")) JvmConvert.toInt(args[0]).toByte() else JvmConvert.asString(args[0]).trim().toByteOrNull() ?: 0.toByte()))
        name == "toString" && isStatic -> HostCallResult.Handled(JvmConvert.toInt(args[0]).toByte().toString())
        name == "toString" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toString())
        name == "equals" -> {
            val other = args.getOrNull(0) as? JvmObject
            HostCallResult.Handled(if (other?.className == "java/lang/Byte" && JvmConvert.toInt(other.nativeData).toByte() == JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte()) 1 else 0)
        }
        name == "hashCode" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toInt())
        else -> HostCallResult.NotHandled
    }

    private fun handleShort(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult = when {
        name == "<init>" -> { (receiver as? JvmObject)?.nativeData = JvmConvert.toInt(args[0]).toShort(); HostCallResult.Handled(null) }
        name == "shortValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toShort().toInt())
        name == "byteValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toByte().toInt())
        name == "intValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toShort().toInt())
        name == "longValue" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toShort().toLong())
        name == "parseShort" -> HostCallResult.Handled((JvmConvert.asString(args[0]).trim().toShortOrNull(if (args.size >= 2) JvmConvert.toInt(args[1]) else 10) ?: 0).toInt())
        name == "valueOf" -> HostCallResult.Handled(JvmObject("java/lang/Short", nativeData = if (desc.startsWith("(S")) JvmConvert.toInt(args[0]).toShort() else JvmConvert.asString(args[0]).trim().toShortOrNull() ?: 0.toShort()))
        name == "toString" && isStatic -> HostCallResult.Handled(JvmConvert.toInt(args[0]).toShort().toString())
        name == "toString" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toShort().toString())
        name == "equals" -> {
            val other = args.getOrNull(0) as? JvmObject
            HostCallResult.Handled(if (other?.className == "java/lang/Short" && JvmConvert.toInt(other.nativeData).toShort() == JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toShort()) 1 else 0)
        }
        name == "hashCode" -> HostCallResult.Handled(JvmConvert.toInt((receiver as? JvmObject)?.nativeData).toShort().toInt())
        else -> HostCallResult.NotHandled
    }

    private fun handleFloat(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult = when {
        name == "<init>" -> {
            val f = if (desc.startsWith("(Ljava/lang/String;")) JvmConvert.asString(args[0]).trim().toFloatOrNull() ?: 0f else JvmConvert.toFloat(args[0])
            (receiver as? JvmObject)?.nativeData = f
            HostCallResult.Handled(null)
        }
        name == "floatValue" -> HostCallResult.Handled(JvmConvert.toFloat((receiver as? JvmObject)?.nativeData))
        name == "doubleValue" -> HostCallResult.Handled(JvmConvert.toFloat((receiver as? JvmObject)?.nativeData).toDouble())
        name == "intValue" -> HostCallResult.Handled(JvmConvert.toFloat((receiver as? JvmObject)?.nativeData).toInt())
        name == "longValue" -> HostCallResult.Handled(JvmConvert.toFloat((receiver as? JvmObject)?.nativeData).toLong())
        name == "parseFloat" -> HostCallResult.Handled(JvmConvert.asString(args[0]).trim().toFloatOrNull() ?: 0f)
        name == "valueOf" -> HostCallResult.Handled(JvmObject("java/lang/Float", nativeData = if (desc.startsWith("(F")) JvmConvert.toFloat(args[0]) else JvmConvert.asString(args[0]).trim().toFloatOrNull() ?: 0f))
        name == "isNaN" -> HostCallResult.Handled(if ((if (isStatic) JvmConvert.toFloat(args[0]) else JvmConvert.toFloat((receiver as? JvmObject)?.nativeData)).isNaN()) 1 else 0)
        name == "isInfinite" -> HostCallResult.Handled(if ((if (isStatic) JvmConvert.toFloat(args[0]) else JvmConvert.toFloat((receiver as? JvmObject)?.nativeData)).isInfinite()) 1 else 0)
        name == "floatToIntBits" -> HostCallResult.Handled(java.lang.Float.floatToIntBits(JvmConvert.toFloat(args[0])))
        name == "intBitsToFloat" -> HostCallResult.Handled(java.lang.Float.intBitsToFloat(JvmConvert.toInt(args[0])))
        name == "toString" && isStatic -> HostCallResult.Handled(JvmConvert.toFloat(args[0]).toString())
        name == "toString" -> HostCallResult.Handled(JvmConvert.toFloat((receiver as? JvmObject)?.nativeData).toString())
        name == "equals" -> {
            val other = args.getOrNull(0) as? JvmObject
            HostCallResult.Handled(if (other?.className == "java/lang/Float" && java.lang.Float.floatToIntBits(JvmConvert.toFloat(other.nativeData)) == java.lang.Float.floatToIntBits(JvmConvert.toFloat((receiver as? JvmObject)?.nativeData))) 1 else 0)
        }
        name == "hashCode" -> HostCallResult.Handled(java.lang.Float.floatToIntBits(JvmConvert.toFloat((receiver as? JvmObject)?.nativeData)))
        else -> HostCallResult.NotHandled
    }

    private fun handleDouble(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult = when {
        name == "<init>" -> {
            val d = if (desc.startsWith("(Ljava/lang/String;")) JvmConvert.asString(args[0]).trim().toDoubleOrNull() ?: 0.0 else JvmConvert.toDouble(args[0])
            (receiver as? JvmObject)?.nativeData = d
            HostCallResult.Handled(null)
        }
        name == "doubleValue" -> HostCallResult.Handled(JvmConvert.toDouble((receiver as? JvmObject)?.nativeData))
        name == "floatValue" -> HostCallResult.Handled(JvmConvert.toDouble((receiver as? JvmObject)?.nativeData).toFloat())
        name == "intValue" -> HostCallResult.Handled(JvmConvert.toDouble((receiver as? JvmObject)?.nativeData).toInt())
        name == "longValue" -> HostCallResult.Handled(JvmConvert.toDouble((receiver as? JvmObject)?.nativeData).toLong())
        name == "parseDouble" -> HostCallResult.Handled(JvmConvert.asString(args[0]).trim().toDoubleOrNull() ?: 0.0)
        name == "valueOf" -> HostCallResult.Handled(JvmObject("java/lang/Double", nativeData = if (desc.startsWith("(D")) JvmConvert.toDouble(args[0]) else JvmConvert.asString(args[0]).trim().toDoubleOrNull() ?: 0.0))
        name == "isNaN" -> HostCallResult.Handled(if ((if (isStatic) JvmConvert.toDouble(args[0]) else JvmConvert.toDouble((receiver as? JvmObject)?.nativeData)).isNaN()) 1 else 0)
        name == "isInfinite" -> HostCallResult.Handled(if ((if (isStatic) JvmConvert.toDouble(args[0]) else JvmConvert.toDouble((receiver as? JvmObject)?.nativeData)).isInfinite()) 1 else 0)
        name == "doubleToLongBits" -> HostCallResult.Handled(java.lang.Double.doubleToLongBits(JvmConvert.toDouble(args[0])))
        name == "longBitsToDouble" -> HostCallResult.Handled(java.lang.Double.longBitsToDouble(JvmConvert.toLong(args[0])))
        name == "toString" && isStatic -> HostCallResult.Handled(JvmConvert.toDouble(args[0]).toString())
        name == "toString" -> HostCallResult.Handled(JvmConvert.toDouble((receiver as? JvmObject)?.nativeData).toString())
        name == "equals" -> {
            val other = args.getOrNull(0) as? JvmObject
            HostCallResult.Handled(if (other?.className == "java/lang/Double" && java.lang.Double.doubleToLongBits(JvmConvert.toDouble(other.nativeData)) == java.lang.Double.doubleToLongBits(JvmConvert.toDouble((receiver as? JvmObject)?.nativeData))) 1 else 0)
        }
        name == "hashCode" -> {
            val bits = java.lang.Double.doubleToLongBits(JvmConvert.toDouble((receiver as? JvmObject)?.nativeData))
            HostCallResult.Handled((bits xor (bits ushr 32)).toInt())
        }
        else -> HostCallResult.NotHandled
    }

    private fun handleThread(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult = when {
        isStatic && name == "sleep" -> {
            if (Thread.currentThread().isInterrupted) throw JvmMidletDestroyedException()
            val ms = JvmConvert.toLong(args.getOrNull(0)).coerceIn(1L, 120L)
            try {
                Thread.sleep(ms)
            } catch (_: InterruptedException) {
                throw JvmMidletDestroyedException()
            }
            onCooperativeProgress()
            HostCallResult.Handled(null)
        }
        isStatic && name == "yield" -> {
            if (Thread.currentThread().isInterrupted) throw JvmMidletDestroyedException()
            Thread.yield()
            onCooperativeProgress()
            HostCallResult.Handled(null)
        }
        isStatic && name == "currentThread" -> HostCallResult.Handled(JvmObject("java/lang/Thread"))
        name == "<init>" -> {
            val t = receiver as? JvmObject
            if (t != null && args.isNotEmpty() && desc.startsWith("(Ljava/lang/Runnable;")) {
                t.fields["__target__"] = args[0]
            }
            HostCallResult.Handled(null)
        }
        name == "start" -> {
            val t = receiver as? JvmObject
            if (t != null && t.fields["__started__"] != true) {
                t.fields["__started__"] = true
                onStartThread(t)
            }
            HostCallResult.Handled(null)
        }
        name == "isAlive" -> HostCallResult.Handled(if ((receiver as? JvmObject)?.fields?.get("__started__") == true) 1 else 0)
        name == "setPriority" -> HostCallResult.Handled(null)
        else -> HostCallResult.NotHandled
    }

    private fun handleByteArrayIn(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        if (name == "<init>") {
            val b = args[0] as ByteArray
            obj.nativeData = if (args.size >= 3) ByteArrayInputStream(b, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]))
            else ByteArrayInputStream(b)
            return HostCallResult.Handled(null)
        }
        return handleInputStream(name, desc, receiver, args)
    }

    private fun handleDataIn(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        if (name == "<init>") {
            val srcObj = args[0] as? JvmObject
            val src = srcObj?.nativeData as? InputStream ?: ByteArrayInputStream(ByteArray(0))
            obj.nativeData = DataInputStream(src)
            return HostCallResult.Handled(null)
        }
        val dis = obj.nativeData as? DataInputStream ?: return HostCallResult.NotHandled
        return when (name) {
            "readByte" -> HostCallResult.Handled(dis.readByte().toInt())
            "readUnsignedByte" -> HostCallResult.Handled(dis.readUnsignedByte())
            "readBoolean" -> HostCallResult.Handled(if (dis.readBoolean()) 1 else 0)
            "readShort" -> HostCallResult.Handled(dis.readShort().toInt())
            "readUnsignedShort" -> HostCallResult.Handled(dis.readUnsignedShort())
            "readChar" -> HostCallResult.Handled(dis.readChar().code)
            "readInt" -> HostCallResult.Handled(dis.readInt())
            "readLong" -> HostCallResult.Handled(dis.readLong())
            "readFloat" -> HostCallResult.Handled(dis.readFloat())
            "readDouble" -> HostCallResult.Handled(dis.readDouble())
            "readUTF" -> HostCallResult.Handled(dis.readUTF())
            "readFully" -> {
                val buf = args[0] as ByteArray
                if (args.size >= 3) dis.readFully(buf, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]))
                else dis.readFully(buf)
                HostCallResult.Handled(null)
            }
            "skipBytes" -> HostCallResult.Handled(dis.skipBytes(JvmConvert.toInt(args[0])))
            else -> handleInputStream(name, desc, receiver, args)
        }
    }

    private fun handleInputStream(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val stream = (receiver as? JvmObject)?.nativeData as? InputStream ?: return HostCallResult.Handled(-1)
        return when (name) {
            "read" -> when {
                args.isEmpty() -> HostCallResult.Handled(stream.read())
                args.size == 1 && args[0] is ByteArray -> HostCallResult.Handled(stream.read(args[0] as ByteArray))
                args.size >= 3 && args[0] is ByteArray -> HostCallResult.Handled(stream.read(args[0] as ByteArray, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2])))
                else -> HostCallResult.Handled(-1)
            }
            "available" -> HostCallResult.Handled(stream.available())
            "skip" -> HostCallResult.Handled(stream.skip(JvmConvert.toLong(args[0])))
            "markSupported" -> HostCallResult.Handled(if (stream.markSupported()) 1 else 0)
            "mark" -> { stream.mark(JvmConvert.toInt(args.getOrNull(0))); HostCallResult.Handled(null) }
            "reset" -> { runCatching { stream.reset() }; HostCallResult.Handled(null) }
            "close" -> { stream.close(); HostCallResult.Handled(null) }
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleByteArrayOut(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        if (name == "<init>") {
            obj.nativeData = ByteArrayOutputStream()
            return HostCallResult.Handled(null)
        }
        val baos = obj.nativeData as? ByteArrayOutputStream ?: ByteArrayOutputStream().also { obj.nativeData = it }
        return when (name) {
            "toByteArray" -> HostCallResult.Handled(baos.toByteArray())
            "size" -> HostCallResult.Handled(baos.size())
            "reset" -> { baos.reset(); HostCallResult.Handled(null) }
            else -> handleOutputStream(name, desc, receiver, args)
        }
    }

    private fun handleDataOut(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        if (name == "<init>") {
            val outObj = args[0] as? JvmObject
            val out = outObj?.nativeData as? OutputStream ?: ByteArrayOutputStream()
            obj.nativeData = DataOutputStream(out)
            return HostCallResult.Handled(null)
        }
        val dos = obj.nativeData as? DataOutputStream ?: return HostCallResult.NotHandled
        return when (name) {
            "writeByte" -> { dos.writeByte(JvmConvert.toInt(args[0])); HostCallResult.Handled(null) }
            "writeBoolean" -> { dos.writeBoolean(JvmConvert.toInt(args[0]) != 0); HostCallResult.Handled(null) }
            "writeShort" -> { dos.writeShort(JvmConvert.toInt(args[0])); HostCallResult.Handled(null) }
            "writeChar" -> { dos.writeChar(JvmConvert.toInt(args[0])); HostCallResult.Handled(null) }
            "writeInt" -> { dos.writeInt(JvmConvert.toInt(args[0])); HostCallResult.Handled(null) }
            "writeLong" -> { dos.writeLong(JvmConvert.toLong(args[0])); HostCallResult.Handled(null) }
            "writeFloat" -> { dos.writeFloat(JvmConvert.toFloat(args[0])); HostCallResult.Handled(null) }
            "writeDouble" -> { dos.writeDouble(JvmConvert.toDouble(args[0])); HostCallResult.Handled(null) }
            "writeBytes" -> { dos.writeBytes(JvmConvert.asString(args[0])); HostCallResult.Handled(null) }
            "writeChars" -> { dos.writeChars(JvmConvert.asString(args[0])); HostCallResult.Handled(null) }
            "writeUTF" -> { dos.writeUTF(JvmConvert.asString(args[0])); HostCallResult.Handled(null) }
            "size" -> HostCallResult.Handled(dos.size())
            else -> handleOutputStream(name, desc, receiver, args)
        }
    }

    private fun handleOutputStream(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val out = (receiver as? JvmObject)?.nativeData as? OutputStream ?: return HostCallResult.Handled(null)
        return when (name) {
            "write" -> {
                when {
                    args.size == 1 && args[0] is ByteArray -> out.write(args[0] as ByteArray)
                    args.size >= 3 && args[0] is ByteArray -> out.write(args[0] as ByteArray, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]))
                    args.isNotEmpty() -> out.write(JvmConvert.toInt(args[0]))
                }
                HostCallResult.Handled(null)
            }
            "flush" -> { out.flush(); HostCallResult.Handled(null) }
            "close" -> { out.close(); HostCallResult.Handled(null) }
            else -> HostCallResult.NotHandled
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handleVector(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        val list = (obj.nativeData as? MutableList<Any?>)
            ?: java.util.Collections.synchronizedList(mutableListOf<Any?>()).also { obj.nativeData = it }
        return synchronized(list) {
            when (name) {
                "<init>" -> HostCallResult.Handled(null)
                "addElement", "push" -> { list.add(args[0]); HostCallResult.Handled(args[0]) }
                "insertElementAt" -> { list.add(JvmConvert.toInt(args[1]).coerceIn(0, list.size), args[0]); HostCallResult.Handled(null) }
                "setElementAt" -> { list[JvmConvert.toInt(args[1])] = args[0]; HostCallResult.Handled(null) }
                "elementAt" -> HostCallResult.Handled(list[JvmConvert.toInt(args[0])])
                "firstElement" -> HostCallResult.Handled(list.firstOrNull())
                "lastElement" -> HostCallResult.Handled(list.lastOrNull())
                "pop" -> HostCallResult.Handled(if (list.isNotEmpty()) list.removeAt(list.lastIndex) else null)
                "peek" -> HostCallResult.Handled(list.lastOrNull())
                "removeElementAt" -> { list.removeAt(JvmConvert.toInt(args[0])); HostCallResult.Handled(null) }
                "removeElement" -> HostCallResult.Handled(if (list.remove(args[0])) 1 else 0)
                "removeAllElements" -> { list.clear(); HostCallResult.Handled(null) }
                "contains" -> HostCallResult.Handled(if (list.contains(args[0])) 1 else 0)
                "indexOf" -> {
                    val start = if (args.size >= 2) JvmConvert.toInt(args[1]).coerceAtLeast(0) else 0
                    val idx = if (start < list.size) list.subList(start, list.size).indexOf(args[0]) else -1
                    HostCallResult.Handled(if (idx >= 0) start + idx else -1)
                }
                "lastIndexOf" -> {
                    val end = if (args.size >= 2) JvmConvert.toInt(args[1]).coerceIn(0, list.lastIndex) else list.lastIndex
                    val idx = if (end >= 0 && list.isNotEmpty()) list.subList(0, end + 1).lastIndexOf(args[0]) else -1
                    HostCallResult.Handled(idx)
                }
                "setSize" -> {
                    val newSize = JvmConvert.toInt(args[0]).coerceAtLeast(0)
                    while (list.size > newSize) list.removeAt(list.lastIndex)
                    while (list.size < newSize) list.add(null)
                    HostCallResult.Handled(null)
                }
                "capacity" -> HostCallResult.Handled(list.size)
                "ensureCapacity", "trimToSize" -> HostCallResult.Handled(null)
                "size" -> HostCallResult.Handled(list.size)
                "isEmpty", "empty" -> HostCallResult.Handled(if (list.isEmpty()) 1 else 0)
                "elements" -> HostCallResult.Handled(JvmObject("java/util/Enumeration", nativeData = list.toList().iterator()))
                "copyInto" -> {
                    val arr = args[0] as Array<Any?>
                    for (i in list.indices) if (i < arr.size) arr[i] = list[i]
                    HostCallResult.Handled(null)
                }
                else -> HostCallResult.NotHandled
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handleHashtable(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        val map = (obj.nativeData as? MutableMap<Any, Any?>)
            ?: java.util.Collections.synchronizedMap(HashMap<Any, Any?>()).also { obj.nativeData = it }
        return synchronized(map) {
            when (name) {
                "<init>" -> HostCallResult.Handled(null)
                "put" -> { val k = args[0] ?: return@synchronized HostCallResult.Handled(null); HostCallResult.Handled(map.put(k, args[1])) }
                "get" -> HostCallResult.Handled(args[0]?.let { map[it] })
                "remove" -> HostCallResult.Handled(args[0]?.let { map.remove(it) })
                "containsKey" -> HostCallResult.Handled(if (args[0] != null && map.containsKey(args[0])) 1 else 0)
                "contains" -> HostCallResult.Handled(if (map.containsValue(args[0])) 1 else 0)
                "size" -> HostCallResult.Handled(map.size)
                "isEmpty" -> HostCallResult.Handled(if (map.isEmpty()) 1 else 0)
                "clear" -> { map.clear(); HostCallResult.Handled(null) }
                "keys" -> HostCallResult.Handled(JvmObject("java/util/Enumeration", nativeData = map.keys.toList().iterator()))
                "elements" -> HostCallResult.Handled(JvmObject("java/util/Enumeration", nativeData = map.values.toList().iterator()))
                else -> HostCallResult.NotHandled
            }
        }
    }

    private fun handleEnumeration(name: String, receiver: Any?): HostCallResult {
        val it = (receiver as? JvmObject)?.nativeData as? Iterator<*> ?: return HostCallResult.Handled(0)
        return when (name) {
            "hasMoreElements" -> HostCallResult.Handled(if (it.hasNext()) 1 else 0)
            "nextElement" -> HostCallResult.Handled(if (it.hasNext()) it.next() else null)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleRandom(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(0)
        val r = (obj.nativeData as? Random) ?: rng.also { obj.nativeData = it }
        return when (name) {
            "<init>" -> {
                obj.nativeData = if (args.isNotEmpty()) Random(JvmConvert.toLong(args[0])) else Random()
                HostCallResult.Handled(null)
            }
            "nextInt" -> HostCallResult.Handled(if (args.isNotEmpty()) {
                val n = JvmConvert.toInt(args[0])
                if (n > 0) r.nextInt(n) else 0
            } else r.nextInt())
            "nextLong" -> HostCallResult.Handled(r.nextLong())
            "nextFloat" -> HostCallResult.Handled(r.nextFloat())
            "nextDouble" -> HostCallResult.Handled(r.nextDouble())
            "setSeed" -> { r.setSeed(JvmConvert.toLong(args[0])); HostCallResult.Handled(null) }
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleInputStreamReader(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(-1)
        if (name == "<init>") {
            val src = (args.getOrNull(0) as? JvmObject)?.nativeData as? InputStream ?: ByteArrayInputStream(ByteArray(0))
            val charset = if (args.size >= 2) {
                runCatching { java.nio.charset.Charset.forName(JvmConvert.asString(args[1])) }.getOrDefault(Charsets.UTF_8)
            } else Charsets.UTF_8
            obj.nativeData = java.io.InputStreamReader(src, charset)
            return HostCallResult.Handled(null)
        }
        val reader = obj.nativeData as? java.io.Reader ?: return HostCallResult.Handled(-1)
        return when (name) {
            "read" -> when {
                args.isEmpty() -> HostCallResult.Handled(reader.read())
                args[0] is CharArray && args.size >= 3 -> HostCallResult.Handled(reader.read(args[0] as CharArray, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2])))
                args[0] is CharArray -> HostCallResult.Handled(reader.read(args[0] as CharArray))
                else -> HostCallResult.Handled(-1)
            }
            "ready" -> HostCallResult.Handled(if (reader.ready()) 1 else 0)
            "skip" -> HostCallResult.Handled(reader.skip(JvmConvert.toLong(args[0])))
            "close" -> { reader.close(); HostCallResult.Handled(null) }
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleDate(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        val date = (obj.nativeData as? java.util.Date) ?: java.util.Date().also { obj.nativeData = it }
        return when (name) {
            "<init>" -> {
                obj.nativeData = if (args.isNotEmpty()) java.util.Date(JvmConvert.toLong(args[0])) else java.util.Date()
                HostCallResult.Handled(null)
            }
            "getTime" -> HostCallResult.Handled(date.time)
            "setTime" -> { date.time = JvmConvert.toLong(args[0]); HostCallResult.Handled(null) }
            "toString" -> HostCallResult.Handled(date.toString())
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleTimeZone(name: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult {
        if (isStatic && name == "getDefault") {
            return HostCallResult.Handled(JvmObject("java/util/TimeZone", nativeData = java.util.TimeZone.getDefault()))
        }
        if (isStatic && name == "getTimeZone") {
            return HostCallResult.Handled(JvmObject("java/util/TimeZone", nativeData = java.util.TimeZone.getTimeZone(JvmConvert.asString(args.getOrNull(0)))))
        }
        val tz = (receiver as? JvmObject)?.nativeData as? java.util.TimeZone ?: java.util.TimeZone.getDefault()
        return when (name) {
            "getID" -> HostCallResult.Handled(tz.id)
            "getRawOffset" -> HostCallResult.Handled(tz.rawOffset)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleCalendar(name: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult {
        if (isStatic && name == "getInstance") {
            val tz = (args.getOrNull(0) as? JvmObject)?.nativeData as? java.util.TimeZone
            val cal = if (tz != null) java.util.Calendar.getInstance(tz) else java.util.Calendar.getInstance()
            return HostCallResult.Handled(JvmObject("java/util/Calendar", nativeData = cal))
        }
        val cal = (receiver as? JvmObject)?.nativeData as? java.util.Calendar ?: java.util.Calendar.getInstance()
        return when (name) {
            "get" -> HostCallResult.Handled(cal.get(JvmConvert.toInt(args[0])))
            "set" -> {
                if (args.size >= 2) cal.set(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]))
                HostCallResult.Handled(null)
            }
            "add" -> {
                if (args.size >= 2) cal.add(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]))
                HostCallResult.Handled(null)
            }
            "getTime" -> HostCallResult.Handled(JvmObject("java/util/Date", nativeData = cal.time))
            "setTime" -> {
                val d = (args.getOrNull(0) as? JvmObject)?.nativeData as? java.util.Date
                if (d != null) cal.time = d
                HostCallResult.Handled(null)
            }
            "getTimeZone" -> HostCallResult.Handled(JvmObject("java/util/TimeZone", nativeData = cal.timeZone))
            "setTimeZone" -> {
                val tz = (args.getOrNull(0) as? JvmObject)?.nativeData as? java.util.TimeZone
                if (tz != null) cal.timeZone = tz
                HostCallResult.Handled(null)
            }
            else -> HostCallResult.NotHandled
        }
    }
}
