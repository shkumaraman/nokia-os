package com.example.j2me

import com.example.nativeos.NokiaNativeBridge
import java.io.ByteArrayInputStream
import java.io.DataInputStream

/**
 * Parses standard JVM `.class` bytecode files (Java 1.1 through Java 8 / CLDC 1.1).
 * Delegates parsing and strict bounds validation to pure C++20 NokiaJvmCore when
 * libnokia_os.so is loaded, keeping the Kotlin parser as an exact Robolectric fallback.
 */
object ClassFileParser {
    private const val MAGIC = 0xCAFEBABE.toInt()
    private const val NJCF_MAGIC = 0x4E4A4346 // 'NJCF'

    fun parse(bytes: ByteArray): JvmClassFile {
        val nativePacket = NokiaNativeBridge.jvmParseClassNative(bytes)
        if (nativePacket != null && nativePacket.isNotEmpty()) {
            val status = nativePacket[0].toInt() and 0xFF
            if (status == 0) {
                return deserializeNjcf(nativePacket, offset = 1, length = nativePacket.size - 1)
            }
            val msg = if (nativePacket.size > 1) {
                String(nativePacket, 1, nativePacket.size - 1, Charsets.UTF_8)
            } else {
                "Invalid class file"
            }
            throw IllegalArgumentException(msg)
        }
        return parseKotlinFallback(bytes)
    }

    private fun deserializeNjcf(buf: ByteArray, offset: Int, length: Int): JvmClassFile {
        val dis = DataInputStream(ByteArrayInputStream(buf, offset, length))
        val magic = dis.readInt()
        require(magic == NJCF_MAGIC) { "Invalid NJCF magic: 0x${magic.toString(16)}" }

        fun readStr(): String {
            val len = dis.readInt()
            require(len in 0..length) { "Invalid NJCF string length: $len" }
            if (len == 0) return ""
            val raw = ByteArray(len)
            dis.readFully(raw)
            return String(raw, Charsets.UTF_8)
        }

        val thisClass = readStr()
        val superRaw = readStr()
        val superName = superRaw.ifEmpty { null }
        val accessFlags = dis.readUnsignedShort()

        val ifCount = dis.readUnsignedShort()
        val interfaces = List(ifCount) { readStr() }

        val cpCount = dis.readInt()
        require(cpCount in 0..length + 16) { "Invalid NJCF constant pool count: $cpCount" }
        val cp = Array<ConstantPoolEntry>(cpCount) { ConstantPoolEntry.Empty }
        for (i in 0 until cpCount) {
            cp[i] = when (dis.readUnsignedByte()) {
                1 -> ConstantPoolEntry.Utf8(readStr())
                3 -> ConstantPoolEntry.IntConst(dis.readInt())
                4 -> ConstantPoolEntry.FloatConst(dis.readFloat())
                5 -> ConstantPoolEntry.LongConst(dis.readLong())
                6 -> ConstantPoolEntry.DoubleConst(dis.readDouble())
                7 -> ConstantPoolEntry.ClassRef(dis.readUnsignedShort())
                8 -> ConstantPoolEntry.StringRef(dis.readUnsignedShort())
                9 -> ConstantPoolEntry.FieldRef(dis.readUnsignedShort(), dis.readUnsignedShort())
                10 -> ConstantPoolEntry.MethodRef(dis.readUnsignedShort(), dis.readUnsignedShort())
                11 -> ConstantPoolEntry.InterfaceMethodRef(dis.readUnsignedShort(), dis.readUnsignedShort())
                12 -> ConstantPoolEntry.NameAndType(dis.readUnsignedShort(), dis.readUnsignedShort())
                else -> ConstantPoolEntry.Empty
            }
        }

        val fieldCount = dis.readUnsignedShort()
        val fields = List(fieldCount) {
            val fFlags = dis.readUnsignedShort()
            val fName = readStr()
            val fDesc = readStr()
            val constVal: Any? = when (dis.readUnsignedByte()) {
                1 -> dis.readInt()
                2 -> dis.readFloat()
                3 -> dis.readLong()
                4 -> dis.readDouble()
                5 -> readStr()
                else -> null
            }
            JvmFieldInfo(fFlags, fName, fDesc, constVal)
        }

        val methodCount = dis.readUnsignedShort()
        val methods = List(methodCount) {
            val mFlags = dis.readUnsignedShort()
            val mName = readStr()
            val mDesc = readStr()
            val hasCode = dis.readUnsignedByte() != 0
            val codeAttr = if (hasCode) {
                val maxStack = dis.readUnsignedShort()
                val maxLocals = dis.readUnsignedShort()
                val codeLen = dis.readInt()
                require(codeLen in 0..length) { "Invalid NJCF bytecode length: $codeLen" }
                val codeBytes = ByteArray(codeLen)
                dis.readFully(codeBytes)
                val exCount = dis.readUnsignedShort()
                val exceptions = List(exCount) {
                    val startPc = dis.readUnsignedShort()
                    val endPc = dis.readUnsignedShort()
                    val handlerPc = dis.readUnsignedShort()
                    val catchRaw = readStr()
                    ExceptionHandler(
                        startPc = startPc,
                        endPc = endPc,
                        handlerPc = handlerPc,
                        catchType = catchRaw.ifEmpty { null }
                    )
                }
                CodeAttribute(maxStack, maxLocals, codeBytes, exceptions)
            } else {
                null
            }
            JvmMethodInfo(thisClass, mFlags, mName, mDesc, codeAttr)
        }

        return JvmClassFile(
            name = thisClass,
            superName = superName,
            interfaces = interfaces,
            accessFlags = accessFlags,
            constantPool = cp,
            fields = fields,
            methods = methods
        )
    }

    private fun parseKotlinFallback(bytes: ByteArray): JvmClassFile {
        val dis = DataInputStream(ByteArrayInputStream(bytes))
        val magic = dis.readInt()
        require(magic == MAGIC) { "Invalid class magic: 0x${magic.toString(16)}" }
        dis.readUnsignedShort() // minor version
        dis.readUnsignedShort() // major version

        val cpCount = dis.readUnsignedShort()
        require(cpCount in 1..bytes.size.coerceAtLeast(1) + 16) { "Invalid constant pool count: $cpCount" }
        val cp = Array<ConstantPoolEntry>(cpCount) { ConstantPoolEntry.Empty }
        var idx = 1
        while (idx < cpCount) {
            when (val tag = dis.readUnsignedByte()) {
                1 -> cp[idx] = ConstantPoolEntry.Utf8(dis.readUTF())
                3 -> cp[idx] = ConstantPoolEntry.IntConst(dis.readInt())
                4 -> cp[idx] = ConstantPoolEntry.FloatConst(dis.readFloat())
                5 -> {
                    cp[idx] = ConstantPoolEntry.LongConst(dis.readLong())
                    idx++ // occupies 2 slots
                }
                6 -> {
                    cp[idx] = ConstantPoolEntry.DoubleConst(dis.readDouble())
                    idx++ // occupies 2 slots
                }
                7 -> cp[idx] = ConstantPoolEntry.ClassRef(dis.readUnsignedShort())
                8 -> cp[idx] = ConstantPoolEntry.StringRef(dis.readUnsignedShort())
                9 -> cp[idx] = ConstantPoolEntry.FieldRef(dis.readUnsignedShort(), dis.readUnsignedShort())
                10 -> cp[idx] = ConstantPoolEntry.MethodRef(dis.readUnsignedShort(), dis.readUnsignedShort())
                11 -> cp[idx] = ConstantPoolEntry.InterfaceMethodRef(dis.readUnsignedShort(), dis.readUnsignedShort())
                12 -> cp[idx] = ConstantPoolEntry.NameAndType(dis.readUnsignedShort(), dis.readUnsignedShort())
                15 -> { dis.readUnsignedByte(); dis.readUnsignedShort() } // MethodHandle
                16 -> dis.readUnsignedShort() // MethodType
                17, 18 -> { dis.readUnsignedShort(); dis.readUnsignedShort() } // Dynamic / InvokeDynamic
                19, 20 -> dis.readUnsignedShort() // Module / Package
                else -> throw IllegalArgumentException("Unsupported constant pool tag: $tag at index $idx")
            }
            idx++
        }

        fun utf8(i: Int): String = (cp.getOrNull(i) as? ConstantPoolEntry.Utf8)?.value ?: ""
        fun clsName(i: Int): String {
            if (i <= 0) return ""
            val ref = cp.getOrNull(i) as? ConstantPoolEntry.ClassRef ?: return ""
            return utf8(ref.nameIndex)
        }

        val accessFlags = dis.readUnsignedShort()
        val thisClass = clsName(dis.readUnsignedShort())
        val superIdx = dis.readUnsignedShort()
        val superName = if (superIdx == 0) null else clsName(superIdx)

        val ifCount = dis.readUnsignedShort()
        require(ifCount <= bytes.size) { "Invalid interface count: $ifCount" }
        val interfaces = List(ifCount) { clsName(dis.readUnsignedShort()) }

        val fieldCount = dis.readUnsignedShort()
        require(fieldCount <= bytes.size) { "Invalid field count: $fieldCount" }
        val fields = MutableList(fieldCount) {
            val fFlags = dis.readUnsignedShort()
            val fName = utf8(dis.readUnsignedShort())
            val fDesc = utf8(dis.readUnsignedShort())
            val attrCount = dis.readUnsignedShort()
            var constVal: Any? = null
            repeat(attrCount) {
                val aName = utf8(dis.readUnsignedShort())
                val aLen = dis.readInt()
                require(aLen in 0..bytes.size) { "Invalid field attribute length: $aLen" }
                val aBytes = ByteArray(aLen)
                dis.readFully(aBytes)
                if (aName == "ConstantValue" && aLen == 2) {
                    val cvIdx = ((aBytes[0].toInt() and 0xFF) shl 8) or (aBytes[1].toInt() and 0xFF)
                    constVal = when (val e = cp.getOrNull(cvIdx)) {
                        is ConstantPoolEntry.IntConst -> e.value
                        is ConstantPoolEntry.FloatConst -> e.value
                        is ConstantPoolEntry.LongConst -> e.value
                        is ConstantPoolEntry.DoubleConst -> e.value
                        is ConstantPoolEntry.StringRef -> utf8(e.stringIndex)
                        else -> null
                    }
                }
            }
            JvmFieldInfo(fFlags, fName, fDesc, constVal)
        }

        val methodCount = dis.readUnsignedShort()
        require(methodCount <= bytes.size) { "Invalid method count: $methodCount" }
        val methods = MutableList(methodCount) {
            val mFlags = dis.readUnsignedShort()
            val mName = utf8(dis.readUnsignedShort())
            val mDesc = utf8(dis.readUnsignedShort())
            val attrCount = dis.readUnsignedShort()
            var codeAttr: CodeAttribute? = null
            repeat(attrCount) {
                val aName = utf8(dis.readUnsignedShort())
                val aLen = dis.readInt()
                require(aLen in 0..bytes.size) { "Invalid method attribute length: $aLen" }
                val aBytes = ByteArray(aLen)
                dis.readFully(aBytes)
                if (aName == "Code") {
                    codeAttr = parseCodeAttribute(aBytes, ::clsName)
                }
            }
            JvmMethodInfo(thisClass, mFlags, mName, mDesc, codeAttr)
        }

        return JvmClassFile(
            name = thisClass,
            superName = superName,
            interfaces = interfaces,
            accessFlags = accessFlags,
            constantPool = cp,
            fields = fields,
            methods = methods
        )
    }

    private fun parseCodeAttribute(
        bytes: ByteArray,
        resolveClass: (Int) -> String
    ): CodeAttribute {
        val dis = DataInputStream(ByteArrayInputStream(bytes))
        val maxStack = dis.readUnsignedShort().coerceAtMost(4096)
        val maxLocals = dis.readUnsignedShort().coerceAtMost(4096)
        val codeLen = dis.readInt()
        require(codeLen in 0..bytes.size) { "Invalid bytecode length: $codeLen" }
        val code = ByteArray(codeLen)
        dis.readFully(code)
        val exLen = dis.readUnsignedShort()
        require(exLen <= bytes.size) { "Invalid exception table length: $exLen" }
        val exceptions = List(exLen) {
            val startPc = dis.readUnsignedShort()
            val endPc = dis.readUnsignedShort()
            val handlerPc = dis.readUnsignedShort()
            val catchIdx = dis.readUnsignedShort()
            ExceptionHandler(
                startPc = startPc,
                endPc = endPc,
                handlerPc = handlerPc,
                catchType = if (catchIdx == 0) null else resolveClass(catchIdx)
            )
        }
        return CodeAttribute(maxStack, maxLocals, code, exceptions)
    }
}
