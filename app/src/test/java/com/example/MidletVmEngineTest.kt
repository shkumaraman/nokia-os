package com.example

import com.example.j2me.ClassFileParser
import com.example.j2me.JarClassLoader
import com.example.j2me.MidletVmEngine
import com.example.j2me.MidpKeyMap
import com.example.model.S40Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

/**
 * End-to-end verification of the pure-Kotlin J2ME MIDP 2.0 / CLDC 1.1 bytecode VM.
 * Constructs real JVM `.class` bytecode inside a real `.jar` MIDlet archive and executes it!
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MidletVmEngineTest {

    @Test
    fun midpKeyMap_matchesOfficialNokiaAndMidpConstants() {
        assertEquals(1, MidpKeyMap.keyCodeToGameAction(-1)) // UP
        assertEquals(6, MidpKeyMap.keyCodeToGameAction(-2)) // DOWN
        assertEquals(2, MidpKeyMap.keyCodeToGameAction(-3)) // LEFT
        assertEquals(5, MidpKeyMap.keyCodeToGameAction(-4)) // RIGHT
        assertEquals(8, MidpKeyMap.keyCodeToGameAction(-5)) // FIRE
        assertEquals(1, MidpKeyMap.keyCodeToGameAction(50)) // '2'
        assertEquals(2, MidpKeyMap.keyCodeToGameAction(52)) // '4'
        assertEquals(8, MidpKeyMap.keyCodeToGameAction(53)) // '5'
        assertEquals(5, MidpKeyMap.keyCodeToGameAction(54)) // '6'
        assertEquals(6, MidpKeyMap.keyCodeToGameAction(56)) // '8'
        assertEquals("SOFT1", MidpKeyMap.keyName(-6))
        assertEquals("SOFT2", MidpKeyMap.keyName(-7))
    }

    @Test
    fun realJarMidlet_executesBytecodeRendersBitmapAndHandlesKeyEvents() {
        val jarFile = createSyntheticMovingBoxMidletJar()
        try {
            val parsedLoader = JarClassLoader(jarFile)
            assertEquals("com/test/BoxMidlet", parsedLoader.mainMidletClass)
            assertTrue(parsedLoader.hasClass("com/test/BoxMidlet"))
            val cf = parsedLoader.loadClass("com/test/BoxMidlet")
            assertNotNull(cf)
            assertEquals("com/test/BoxMidlet", cf?.name)

            val savedRms = mutableListOf<String>()
            val engine = MidletVmEngine(
                jarFile = jarFile,
                appId = "test_box_midlet",
                initialRmsJson = "{}",
                width = 128,
                height = 160,
                onVibrate = {},
                onBeep = { _, _ -> },
                onSaveRms = { _, json -> savedRms.add(json) },
                onDestroyed = {}
            )
            engine.start()

            // Wait for VM to run <init> -> startApp -> setCurrent(this) -> paint(Graphics)
            val deadline1 = System.currentTimeMillis() + 3000L
            while (engine.frameBitmap.value == null && System.currentTimeMillis() < deadline1) {
                Thread.sleep(25L)
            }
            val initialFrame = engine.frameBitmap.value
            assertNull("VM error: ${engine.uiState.value.errorText}", engine.uiState.value.errorText)
            assertNotNull("VM must render a real Bitmap frame from bytecode paint()", initialFrame)
            // Initial paint fills red square (0xFFFF0000) at x=10, y=10, size 20x20 on white background
            val initialColorAtStart = initialFrame!!.getPixel(15, 15)
            val initialColorAtMoved = initialFrame.getPixel(35, 15)
            assertEquals(0xFFFF0000.toInt(), initialColorAtStart)
            assertEquals(0xFFFFFFFF.toInt(), initialColorAtMoved)

            // Send Nokia RIGHT key (-4): bytecode moves box x += 20 (from 10 to 30) and repaints
            val seqBefore = engine.uiState.value.frameSeq
            engine.onKeyDown(S40Key.DPAD_RIGHT)
            val deadline2 = System.currentTimeMillis() + 3000L
            while (engine.uiState.value.frameSeq <= seqBefore && System.currentTimeMillis() < deadline2) {
                Thread.sleep(25L)
            }
            val movedFrame = engine.frameBitmap.value!!
            assertEquals(0xFFFFFFFF.toInt(), movedFrame.getPixel(15, 15))
            assertEquals(0xFFFF0000.toInt(), movedFrame.getPixel(35, 15))

            engine.stop()
        } finally {
            jarFile.delete()
        }
    }

    /**
     * Generates a real, valid JVM class file (`com/test/BoxMidlet` extending `MIDlet` + `Canvas`
     * style callbacks directly for compact bytecode verification):
     * - Fields: `int x`
     * - `<init>()V`: calls `super.<init>()V`, sets `this.x = 10`
     * - `startApp()V`: calls `Display.getDisplay(this).setCurrent(this)`
     * - `paint(Graphics)V`: white fillRect(0,0,128,160), red fillRect(this.x, 10, 20, 20)
     * - `keyPressed(int)V`: `this.x += 20`
     */
    private fun createSyntheticMovingBoxMidletJar(): File {
        val classBytes = buildBoxCanvasMidletClassBytes()
        val parsed = ClassFileParser.parse(classBytes)
        assertEquals("com/test/BoxMidlet", parsed.name)

        val tempJar = File.createTempFile("box_midlet_", ".jar")
        val manifest = """
            Manifest-Version: 1.0
            MIDlet-Name: Box Demo
            MIDlet-Vendor: Test
            MIDlet-Version: 1.0
            MIDlet-1: Box Demo, , com.test.BoxMidlet
            MicroEdition-Profile: MIDP-2.0
            MicroEdition-Configuration: CLDC-1.1
            
        """.trimIndent().replace("\n", "\r\n")
        JarOutputStream(tempJar.outputStream()).use { jos ->
            jos.putNextEntry(JarEntry("META-INF/MANIFEST.MF"))
            jos.write(manifest.toByteArray(Charsets.UTF_8))
            jos.closeEntry()
            jos.putNextEntry(JarEntry("com/test/BoxMidlet.class"))
            jos.write(classBytes)
            jos.closeEntry()
        }
        return tempJar
    }

    private fun buildBoxCanvasMidletClassBytes(): ByteArray {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        val cpEntries = mutableListOf<ByteArray>()
        fun addUtf8(s: String): Int {
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(1); writeUTF(s) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }
        fun addClass(name: String): Int {
            val ni = addUtf8(name)
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(7); writeShort(ni) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }
        fun addNat(name: String, desc: String): Int {
            val ni = addUtf8(name)
            val di = addUtf8(desc)
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(12); writeShort(ni); writeShort(di) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }
        fun addFieldRef(clsIdx: Int, natIdx: Int): Int {
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(9); writeShort(clsIdx); writeShort(natIdx) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }
        fun addMethodRef(clsIdx: Int, natIdx: Int): Int {
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(10); writeShort(clsIdx); writeShort(natIdx) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }

        val thisCls = addClass("com/test/BoxMidlet")
        val superCls = addClass("javax/microedition/lcdui/Canvas")
        val displayCls = addClass("javax/microedition/lcdui/Display")
        val gfxCls = addClass("javax/microedition/lcdui/Graphics")

        val codeAttrName = addUtf8("Code")
        val fXName = addUtf8("x")
        val fXDesc = addUtf8("I")
        val fXRef = addFieldRef(thisCls, addNat("x", "I"))

        val initName = addUtf8("<init>")
        val voidDesc = addUtf8("()V")
        val superInitRef = addMethodRef(superCls, addNat("<init>", "()V"))

        val startAppName = addUtf8("startApp")
        val getDisplayRef = addMethodRef(displayCls, addNat("getDisplay", "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;"))
        val setCurrentRef = addMethodRef(displayCls, addNat("setCurrent", "(Ljavax/microedition/lcdui/Displayable;)V"))

        val paintName = addUtf8("paint")
        val paintDesc = addUtf8("(Ljavax/microedition/lcdui/Graphics;)V")
        val setColorRef = addMethodRef(gfxCls, addNat("setColor", "(I)V"))
        val fillRectRef = addMethodRef(gfxCls, addNat("fillRect", "(IIII)V"))

        val keyPressedName = addUtf8("keyPressed")
        val keyPressedDesc = addUtf8("(I)V")

        // Header
        out.writeInt(0xCAFEBABE.toInt())
        out.writeShort(0)
        out.writeShort(49) // Java 5 / standard class
        out.writeShort(cpEntries.size + 1)
        cpEntries.forEach { out.write(it) }
        out.writeShort(0x0021) // public super
        out.writeShort(thisCls)
        out.writeShort(superCls)
        out.writeShort(0) // interfaces

        // Fields: int x;
        out.writeShort(1)
        out.writeShort(0x0001)
        out.writeShort(fXName)
        out.writeShort(fXDesc)
        out.writeShort(0)

        // Methods: <init>, startApp, paint, keyPressed
        out.writeShort(4)

        fun writeMethod(nameIdx: Int, descIdx: Int, maxStack: Int, maxLocals: Int, bytecode: ByteArray) {
            out.writeShort(0x0001) // public
            out.writeShort(nameIdx)
            out.writeShort(descIdx)
            out.writeShort(1) // Code attribute
            out.writeShort(codeAttrName)
            out.writeInt(12 + bytecode.size)
            out.writeShort(maxStack)
            out.writeShort(maxLocals)
            out.writeInt(bytecode.size)
            out.write(bytecode)
            out.writeShort(0) // exceptions
            out.writeShort(0) // sub-attrs
        }

        // <init>: super.<init>(); this.x = 10; return;
        writeMethod(initName, voidDesc, 2, 1, ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(0x2A) // aload_0
                writeByte(0xB7); writeShort(superInitRef)
                writeByte(0x2A) // aload_0
                writeByte(0x10); writeByte(10) // bipush 10
                writeByte(0xB5); writeShort(fXRef)
                writeByte(0xB1) // return
            }
        }.toByteArray())

        // startApp: Display.getDisplay(this).setCurrent(this); return;
        writeMethod(startAppName, voidDesc, 2, 1, ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(0x2A) // aload_0
                writeByte(0xB8); writeShort(getDisplayRef)
                writeByte(0x2A) // aload_0
                writeByte(0xB6); writeShort(setCurrentRef)
                writeByte(0xB1) // return
            }
        }.toByteArray())

        // paint(Graphics g): g.setColor(0xFFFFFF); g.fillRect(0,0,128,160); g.setColor(0xFF0000); g.fillRect(this.x,10,20,20);
        writeMethod(paintName, paintDesc, 5, 2, ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(0x2B) // aload_1 (g)
                // ldc not needed — compute 0xFFFFFF with iconst_m1
                writeByte(0x02) // iconst_m1 (0xFFFFFFFF)
                writeByte(0xB6); writeShort(setColorRef)
                writeByte(0x2B) // aload_1
                writeByte(0x03) // iconst_0
                writeByte(0x03) // iconst_0
                writeByte(0x11); writeShort(128) // sipush 128
                writeByte(0x11); writeShort(160) // sipush 160
                writeByte(0xB6); writeShort(fillRectRef)
                writeByte(0x2B) // aload_1
                // 0xFF0000 = 255 << 16
                writeByte(0x11); writeShort(255)
                writeByte(0x10); writeByte(16)
                writeByte(0x78) // ishl
                writeByte(0xB6); writeShort(setColorRef)
                writeByte(0x2B) // aload_1
                writeByte(0x2A); writeByte(0xB4); writeShort(fXRef) // this.x
                writeByte(0x10); writeByte(10)
                writeByte(0x10); writeByte(20)
                writeByte(0x10); writeByte(20)
                writeByte(0xB6); writeShort(fillRectRef)
                writeByte(0xB1) // return
            }
        }.toByteArray())

        // keyPressed(int key): this.x = this.x + 20; return;
        writeMethod(keyPressedName, keyPressedDesc, 3, 2, ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(0x2A) // aload_0
                writeByte(0x2A); writeByte(0xB4); writeShort(fXRef) // this.x
                writeByte(0x10); writeByte(20) // bipush 20
                writeByte(0x60) // iadd
                writeByte(0xB5); writeShort(fXRef) // putfield x
                writeByte(0xB1) // return
            }
        }.toByteArray())

        out.writeShort(0) // class attributes
        return baos.toByteArray()
    }
}
