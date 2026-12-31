package com.example

import com.example.j2me.ClassFileParser
import com.example.j2me.JarClassLoader
import com.example.j2me.JvmInterpreter
import com.example.j2me.MidletVmEngine
import com.example.j2me.MidpKeyMap
import com.example.model.S40Key
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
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
 * End-to-end verification of the J2ME MIDP 2.0 / CLDC 1.1 bytecode VM host lifecycle.
 * Uses test-only [JvmInterpreter] on JVM host when `libnokia_os.so` is absent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MidletVmEngineTest {

    @Before
    fun registerTestJvmRuntime() {
        MidletVmEngine.testRuntimeFactory = { loader, host -> JvmInterpreter(loader, host) }
    }

    @After
    fun clearTestJvmRuntime() {
        MidletVmEngine.testRuntimeFactory = null
    }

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

    @Test
    fun jadInstallation_resolvesSiblingJarAndAttachesExecutableJar() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        com.example.engine.BootCrashManager.clearCrashState(app)
        val appsDir = com.example.engine.FileStorageEngine.folderDir(app, "Apps")
        val jarDest = File(appsDir, "TestBoxGame.jar")
        val srcJar = createSyntheticMovingBoxMidletJar()
        srcJar.copyTo(jarDest, overwrite = true)
        srcJar.delete()

        val jadFile = File(appsDir, "TestBoxGame.jad")
        val jadText = """
            MIDlet-Name: Box Demo JAD
            MIDlet-Vendor: Nokia Test
            MIDlet-Version: 1.2
            MIDlet-Jar-URL: TestBoxGame.jar
            MIDlet-1: Box Demo, , com.test.BoxMidlet
            MIDlet-Permissions: javax.microedition.io.Connector.http
        """.trimIndent()
        jadFile.writeText(jadText)

        try {
            val vm = com.example.viewmodel.S40ViewModel(app)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            vm.skipBoot()
            vm.installJadFile(
                com.example.data.FileItemEntity(
                    name = jadFile.name,
                    folder = "Apps",
                    storage = "Phone",
                    mimeType = "text/vnd.sun.j2me.app-descriptor",
                    sizeKb = 1,
                    resourceKey = jadFile.absolutePath,
                    contentText = jadText
                )
            )
            val deadline = System.currentTimeMillis() + 5000L
            while (vm.installOverlay.value?.stage != com.example.viewmodel.InstallStage.DONE && System.currentTimeMillis() < deadline) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(50, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(20L)
            }
            val installed = vm.installOverlay.value?.installedApp
            assertNotNull("JAD installer must complete and create J2meAppEntity", installed)
            assertEquals("Box Demo JAD", installed?.name)
            assertTrue(
                "JAD installer must attach real .jar path instead of CustomMidlet",
                installed?.midletClass?.endsWith(".jar", ignoreCase = true) == true &&
                    File(installed.midletClass).exists()
            )
        } finally {
            jadFile.delete()
            jarDest.delete()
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

    @Test
    fun realBytecodeJar_withoutPermissions_blocksNetworkAndFileCallsCleanly() {
        val urls = listOf("https://example.com", "file:///etc/passwd")
        urls.forEach { targetUrl ->
            val jarFile = createConnectorCallerMidletJar(targetUrl)
            try {
                var popupCount = 0
                val engine = MidletVmEngine(
                    jarFile = jarFile,
                    appId = "untrusted_net_file",
                    initialRmsJson = "{}",
                    width = 128,
                    height = 160,
                    onVibrate = {},
                    onBeep = { _, _ -> },
                    onSaveRms = { _, _ -> },
                    onDestroyed = {},
                    onCheckPermission = { 0 },
                    onRequestPermission = { _, cb ->
                        popupCount++
                        cb(false)
                    }
                )
                engine.start()
                val deadline = System.currentTimeMillis() + 3000L
                while (engine.uiState.value.errorText == null && System.currentTimeMillis() < deadline) {
                    Thread.sleep(20L)
                }
                val err = engine.uiState.value.errorText
                assertNotNull("Expected VM SecurityException error for $targetUrl", err)
                assertTrue("Expected permission denied message for $targetUrl, got: $err", err!!.contains("permission denied", ignoreCase = true))
                assertEquals("Undeclared call must not prompt user", 0, popupCount)
                engine.stop()
            } finally {
                jarFile.delete()
            }
        }
    }

    @Test
    fun corruptAndOversizedJars_neverCrashParserLoaderVmOrInstaller() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        com.example.engine.BootCrashManager.clearCrashState(app)
        val vm = com.example.viewmodel.S40ViewModel(app)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        vm.skipBoot()

        // 1. Corrupt random-byte JAR
        val corruptJar = File.createTempFile("corrupt_", ".jar")
        try {
            corruptJar.writeBytes(byteArrayOf(0x13, 0x37, 0x00, 0xFF.toByte(), 0x42, 0x19, 0x7A))
            val parsedCorrupt = com.example.engine.FileStorageEngine.parseJarFile(corruptJar)
            assertEquals(false, parsedCorrupt.isValid)
            assertNotNull(parsedCorrupt.errorReason)

            val loaderCorrupt = JarClassLoader(corruptJar)
            assertNotNull(loaderCorrupt.loadError)
            assertNull(com.example.engine.JarIconExtractor.getIcon(corruptJar.absolutePath))

            val eng = MidletVmEngine(corruptJar, "corrupt_vm", "{}", 128, 160, {}, { _, _ -> }, { _, _ -> }, {})
            eng.start()
            val d1 = System.currentTimeMillis() + 3000L
            while (eng.uiState.value.errorText == null && System.currentTimeMillis() < d1) Thread.sleep(20L)
            assertNotNull("Corrupt JAR must fail cleanly inside VM", eng.uiState.value.errorText)
            eng.stop()

            vm.installJarFile(
                com.example.data.FileItemEntity(
                    name = corruptJar.name,
                    folder = "Apps",
                    storage = "Phone",
                    mimeType = "application/java-archive",
                    sizeKb = 1,
                    resourceKey = corruptJar.absolutePath,
                    contentText = ""
                )
            )
            val d2 = System.currentTimeMillis() + 3000L
            while (vm.installOverlay.value?.stage != com.example.viewmodel.InstallStage.ERROR && System.currentTimeMillis() < d2) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(30, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(20L)
            }
            assertEquals(com.example.viewmodel.InstallStage.ERROR, vm.installOverlay.value?.stage)
        } finally {
            corruptJar.delete()
        }

        // 2. Malformed .class with huge field attribute length header (anti-OOM check)
        val badClassBytes = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeInt(0xCAFEBABE.toInt())
                writeShort(0); writeShort(49)
                writeShort(3) // 2 cp entries
                writeByte(1); writeUTF("com/test/Bad")
                writeByte(7); writeShort(1)
                writeShort(0x0021); writeShort(2); writeShort(2)
                writeShort(0) // 0 interfaces
                writeShort(1) // 1 field
                writeShort(0x0001); writeShort(1); writeShort(1)
                writeShort(1) // 1 field attribute
                writeShort(1)
                writeInt(0x7FFFFFFF) // huge 2GB attribute length trap!
            }
        }.toByteArray()
        var threwIllegalArg = false
        try {
            ClassFileParser.parse(badClassBytes)
        } catch (_: IllegalArgumentException) {
            threwIllegalArg = true
        }
        assertTrue("Malformed huge attribute length must throw IllegalArgumentException instead of OOM", threwIllegalArg)

        // 3. Oversized (>32 MB) sparse JAR file must be rejected cleanly with zero OOM
        val hugeJar = File.createTempFile("huge_", ".jar")
        try {
            java.io.RandomAccessFile(hugeJar, "rw").use { raf ->
                raf.setLength(33L * 1024L * 1024L)
            }
            val parsedHuge = com.example.engine.FileStorageEngine.parseJarFile(hugeJar)
            assertEquals(false, parsedHuge.isValid)
            assertTrue(parsedHuge.errorReason?.contains("too large", ignoreCase = true) == true)

            val loaderHuge = JarClassLoader(hugeJar)
            assertNotNull(loaderHuge.loadError)
            assertNull(com.example.engine.JarIconExtractor.getIcon(hugeJar.absolutePath))

            vm.installJarFile(
                com.example.data.FileItemEntity(
                    name = hugeJar.name,
                    folder = "Apps",
                    storage = "Phone",
                    mimeType = "application/java-archive",
                    sizeKb = 33792,
                    resourceKey = hugeJar.absolutePath,
                    contentText = ""
                )
            )
            val d3 = System.currentTimeMillis() + 3000L
            while (vm.installOverlay.value?.stage != com.example.viewmodel.InstallStage.ERROR && System.currentTimeMillis() < d3) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(30, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(20L)
            }
            assertEquals(com.example.viewmodel.InstallStage.ERROR, vm.installOverlay.value?.stage)
        } finally {
            hugeJar.delete()
        }
    }

    private fun createConnectorCallerMidletJar(targetUrl: String): File {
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
        fun addString(value: String): Int {
            val ui = addUtf8(value)
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(8); writeShort(ui) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }
        fun addNat(name: String, desc: String): Int {
            val ni = addUtf8(name); val di = addUtf8(desc)
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(12); writeShort(ni); writeShort(di) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }
        fun addMethodRef(clsIdx: Int, natIdx: Int): Int {
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(10); writeShort(clsIdx); writeShort(natIdx) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }

        val thisCls = addClass("com/test/UntrustedMidlet")
        val superCls = addClass("javax/microedition/midlet/MIDlet")
        val connectorCls = addClass("javax/microedition/io/Connector")
        val urlStrConst = addString(targetUrl)
        val codeAttr = addUtf8("Code")
        val initName = addUtf8("<init>")
        val voidDesc = addUtf8("()V")
        val superInitRef = addMethodRef(superCls, addNat("<init>", "()V"))
        val startAppName = addUtf8("startApp")
        val openRef = addMethodRef(connectorCls, addNat("open", "(Ljava/lang/String;)Ljavax/microedition/io/Connection;"))

        out.writeInt(0xCAFEBABE.toInt()); out.writeShort(0); out.writeShort(49)
        out.writeShort(cpEntries.size + 1); cpEntries.forEach { out.write(it) }
        out.writeShort(0x0021); out.writeShort(thisCls); out.writeShort(superCls)
        out.writeShort(0); out.writeShort(0); out.writeShort(2)

        fun writeMethod(nameIdx: Int, descIdx: Int, maxStack: Int, maxLocals: Int, code: ByteArray) {
            out.writeShort(0x0001); out.writeShort(nameIdx); out.writeShort(descIdx)
            out.writeShort(1); out.writeShort(codeAttr); out.writeInt(12 + code.size)
            out.writeShort(maxStack); out.writeShort(maxLocals); out.writeInt(code.size)
            out.write(code); out.writeShort(0); out.writeShort(0)
        }

        writeMethod(initName, voidDesc, 1, 1, byteArrayOf(0x2A, 0xB7.toByte(), (superInitRef shr 8).toByte(), superInitRef.toByte(), 0xB1.toByte()))
        writeMethod(startAppName, voidDesc, 2, 1, byteArrayOf(
            0x12, urlStrConst.toByte(), // ldc url
            0xB8.toByte(), (openRef shr 8).toByte(), openRef.toByte(), // invokestatic Connector.open
            0x57, // pop
            0xB1.toByte()
        ))
        out.writeShort(0)

        val tempJar = File.createTempFile("untrusted_midlet_", ".jar")
        val manifest = """
            Manifest-Version: 1.0
            MIDlet-Name: Untrusted App
            MIDlet-Vendor: Unknown
            MIDlet-Version: 1.0
            MIDlet-1: Untrusted App, , com.test.UntrustedMidlet
            MicroEdition-Profile: MIDP-2.0
            MicroEdition-Configuration: CLDC-1.1
            
        """.trimIndent().replace("\n", "\r\n")
        JarOutputStream(tempJar.outputStream()).use { jos ->
            jos.putNextEntry(JarEntry("META-INF/MANIFEST.MF"))
            jos.write(manifest.toByteArray(Charsets.UTF_8))
            jos.closeEntry()
            jos.putNextEntry(JarEntry("com/test/UntrustedMidlet.class"))
            jos.write(baos.toByteArray())
            jos.closeEntry()
        }
        return tempJar
    }

    @org.junit.Test
    fun jvmCoreBridgeAndDescriptorsParity() {
        assertEquals(3, com.example.j2me.JvmDescriptors.countArgs("(ILjava/lang/String;[J)V"))
        assertEquals(
            listOf("I", "Ljava/lang/String;", "[[D"),
            com.example.j2me.JvmDescriptors.argTypes("(ILjava/lang/String;[[D)Z")
        )
        assertEquals("J", com.example.j2me.JvmDescriptors.returnType("(II)J"))
        assertEquals(1, MidpKeyMap.keyCodeToGameAction(-1))
        assertEquals(8, MidpKeyMap.keyCodeToGameAction(53))
        assertEquals(-5, MidpKeyMap.gameActionToKeyCode(8))
        assertEquals("SOFT1", MidpKeyMap.keyName(-6))
        assertEquals(
            "javax/microedition/lcdui/Canvas",
            com.example.nativeos.NokiaNativeBridge.jvmHostSuperClass("com/nokia/mid/ui/FullCanvas")
        )
        assertEquals(
            "",
            com.example.nativeos.NokiaNativeBridge.jvmHostSuperClass("unknown/Class")
        )
    }

    @Test
    fun threadedGameCanvasLoop_rendersWithoutDeadlockAndPreservesFlush() {
        val jarFile = createSyntheticThreadedGameCanvasJar()
        try {
            val engine = MidletVmEngine(
                jarFile = jarFile,
                appId = "test_threaded_gc",
                initialRmsJson = "{}",
                width = 128,
                height = 160,
                onVibrate = {},
                onBeep = { _, _ -> },
                onSaveRms = { _, _ -> },
                onDestroyed = {}
            )
            engine.start()

            // Wait until the background Thread has drawn and flushed green (0xFF00FF00)
            val deadline = System.currentTimeMillis() + 3000L
            var sawGreen = false
            while (System.currentTimeMillis() < deadline) {
                val bmp = engine.frameBitmap.value
                if (bmp != null && bmp.getPixel(40, 40) == 0xFF00FF00.toInt()) {
                    sawGreen = true
                    break
                }
                Thread.sleep(20L)
            }
            assertNull("VM error: ${engine.uiState.value.errorText}", engine.uiState.value.errorText)
            assertTrue("Background GameCanvas thread must render green pixel without black screen", sawGreen)

            // Pause, resize (triggers repaint/paint(Graphics)), key event, resume, and stop must never deadlock
            val opStart = System.currentTimeMillis()
            engine.pause()
            engine.resize(128, 160)
            Thread.sleep(40L)
            val afterPaintColor = engine.frameBitmap.value?.getPixel(40, 40)
            assertEquals("GameCanvas.paint() must preserve flushed frame instead of wiping it", 0xFF00FF00.toInt(), afterPaintColor)
            engine.onKeyDown(S40Key.DPAD_RIGHT)
            engine.resume()
            Thread.sleep(40L)
            engine.stop()
            val elapsedMs = System.currentTimeMillis() - opStart
            assertTrue("pause/resize/resume/stop must finish promptly without deadlock (took ${elapsedMs}ms)", elapsedMs < 2500L)
        } finally {
            jarFile.delete()
        }
    }

    @Test
    fun endPowerInJ2meRunner_opensExitSheetWithCancelLeftAndExitRight() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        com.example.engine.BootCrashManager.clearCrashState(app)
        val vm = com.example.viewmodel.S40ViewModel(app)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        vm.skipBoot()

        vm.navigateTo(com.example.model.S40Screen.J2meRunner("test_game_id"))
        assertTrue(vm.currentScreen.value is com.example.model.S40Screen.J2meRunner)

        // Red button opens exit confirmation sheet
        vm.onKeyPress(S40Key.END_POWER)
        val dlg1 = vm.dialog.value
        assertNotNull("Red button inside game must open Exit game? sheet", dlg1)
        assertEquals("Exit game?", dlg1?.title)
        assertEquals("Cancel", dlg1?.leftSoftLabel)
        assertEquals("Exit", dlg1?.rightSoftLabel)
        assertEquals(true, dlg1?.confirmOnRight)

        // Left Softkey (Cancel) dismisses sheet and stays in game
        vm.onKeyPress(S40Key.SOFT_LEFT)
        assertNull(vm.dialog.value)
        assertTrue("Cancel must keep user inside J2meRunner", vm.currentScreen.value is com.example.model.S40Screen.J2meRunner)

        // Red button again -> Right Softkey (Exit) closes game and navigates back
        vm.onKeyPress(S40Key.END_POWER)
        assertNotNull(vm.dialog.value)
        vm.onKeyPress(S40Key.SOFT_RIGHT)
        assertNull(vm.dialog.value)
        assertTrue("Exit must leave J2meRunner", vm.currentScreen.value !is com.example.model.S40Screen.J2meRunner)
    }

    @Test
    fun graphiteSilverTheme_matchesNativePaletteAndIsNeutralNotBlue() {
        val preset = com.example.model.S40ThemePreset.GRAPHITE_SILVER
        val native = com.example.nativeos.NokiaNativeBridge.themePaletteForId("graphite_silver")
        assertNotNull(native)
        assertEquals(native.accent.toInt(), colorToArgb(preset.accent))
        assertEquals(native.headerBgTop.toInt(), colorToArgb(preset.headerBgTop))
        assertEquals(native.headerBgBottom.toInt(), colorToArgb(preset.headerBgBottom))

        // Verify brushed titanium colors are neutral (blue channel doesn't dominate red by > 40)
        listOf(preset.accent, preset.headerBgTop, preset.headerBgBottom).forEach { c ->
            val r = (c.red * 255f).toInt()
            val b = (c.blue * 255f).toInt()
            assertTrue("Graphite Silver color should be neutral titanium, got R=$r B=$b", (b - r) <= 40)
        }
    }

    private fun colorToArgb(c: androidx.compose.ui.graphics.Color): Int {
        val a = (c.alpha * 255f + 0.5f).toInt() and 0xFF
        val r = (c.red * 255f + 0.5f).toInt() and 0xFF
        val g = (c.green * 255f + 0.5f).toInt() and 0xFF
        val b = (c.blue * 255f + 0.5f).toInt() and 0xFF
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun createSyntheticThreadedGameCanvasJar(): File {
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
            val ni = addUtf8(name); val di = addUtf8(desc)
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(12); writeShort(ni); writeShort(di) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }
        fun addMethodRef(clsIdx: Int, natIdx: Int): Int {
            val b = ByteArrayOutputStream()
            DataOutputStream(b).apply { writeByte(10); writeShort(clsIdx); writeShort(natIdx) }
            cpEntries.add(b.toByteArray())
            return cpEntries.size
        }

        val thisCls = addClass("com/test/ThreadedGcMidlet")
        val superCls = addClass("javax/microedition/lcdui/game/GameCanvas")
        val displayCls = addClass("javax/microedition/lcdui/Display")
        val gfxCls = addClass("javax/microedition/lcdui/Graphics")
        val threadCls = addClass("java/lang/Thread")

        val codeAttr = addUtf8("Code")
        val initName = addUtf8("<init>")
        val voidDesc = addUtf8("()V")
        val startAppName = addUtf8("startApp")
        val runName = addUtf8("run")

        val superInitRef = addMethodRef(superCls, addNat("<init>", "(Z)V"))
        val getDisplayRef = addMethodRef(displayCls, addNat("getDisplay", "(Ljavax/microedition/midlet/MIDlet;)Ljavax/microedition/lcdui/Display;"))
        val setCurrentRef = addMethodRef(displayCls, addNat("setCurrent", "(Ljavax/microedition/lcdui/Displayable;)V"))
        val threadInitRef = addMethodRef(threadCls, addNat("<init>", "(Ljava/lang/Runnable;)V"))
        val threadStartRef = addMethodRef(threadCls, addNat("start", "()V"))
        val threadSleepRef = addMethodRef(threadCls, addNat("sleep", "(J)V"))
        val getGraphicsRef = addMethodRef(thisCls, addNat("getGraphics", "()Ljavax/microedition/lcdui/Graphics;"))
        val flushGraphicsRef = addMethodRef(thisCls, addNat("flushGraphics", "()V"))
        val setColorRef = addMethodRef(gfxCls, addNat("setColor", "(I)V"))
        val fillRectRef = addMethodRef(gfxCls, addNat("fillRect", "(IIII)V"))

        out.writeInt(0xCAFEBABE.toInt()); out.writeShort(0); out.writeShort(49)
        out.writeShort(cpEntries.size + 1); cpEntries.forEach { out.write(it) }
        out.writeShort(0x0021); out.writeShort(thisCls); out.writeShort(superCls)
        out.writeShort(0); out.writeShort(0); out.writeShort(3)

        fun writeMethod(nameIdx: Int, descIdx: Int, maxStack: Int, maxLocals: Int, code: ByteArray) {
            out.writeShort(0x0001); out.writeShort(nameIdx); out.writeShort(descIdx)
            out.writeShort(1); out.writeShort(codeAttr); out.writeInt(12 + code.size)
            out.writeShort(maxStack); out.writeShort(maxLocals); out.writeInt(code.size)
            out.write(code); out.writeShort(0); out.writeShort(0)
        }

        // <init>: super(false); return;
        writeMethod(initName, voidDesc, 2, 1, ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(0x2A) // aload_0
                writeByte(0x03) // iconst_0
                writeByte(0xB7); writeShort(superInitRef)
                writeByte(0xB1)
            }
        }.toByteArray())

        // startApp: Display.getDisplay(this).setCurrent(this); new Thread(this).start(); return;
        writeMethod(startAppName, voidDesc, 3, 1, ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(0x2A)
                writeByte(0xB8); writeShort(getDisplayRef)
                writeByte(0x2A)
                writeByte(0xB6); writeShort(setCurrentRef)
                writeByte(0xBB); writeShort(threadCls)
                writeByte(0x59) // dup
                writeByte(0x2A) // aload_0 (Runnable)
                writeByte(0xB7); writeShort(threadInitRef)
                writeByte(0xB6); writeShort(threadStartRef)
                writeByte(0xB1)
            }
        }.toByteArray())

        // run: g = getGraphics(); while(true) { g.setColor(0x00FF00); g.fillRect(0,0,128,160); flushGraphics(); Thread.sleep(16L); }
        val runCode = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(0x2A) // aload_0
                writeByte(0xB6); writeShort(getGraphicsRef)
                writeByte(0x4C) // astore_1 (g)
                val loopOffset = size()
                writeByte(0x2B) // aload_1
                writeByte(0x11); writeShort(255)
                writeByte(0x10); writeByte(8)
                writeByte(0x78) // 0x00FF00
                writeByte(0xB6); writeShort(setColorRef)
                writeByte(0x2B)
                writeByte(0x03); writeByte(0x03)
                writeByte(0x11); writeShort(128)
                writeByte(0x11); writeShort(160)
                writeByte(0xB6); writeShort(fillRectRef)
                writeByte(0x2A)
                writeByte(0xB6); writeShort(flushGraphicsRef)
                writeByte(0x10); writeByte(16)
                writeByte(0x85) // i2l
                writeByte(0xB8); writeShort(threadSleepRef)
                val backJump = loopOffset - size()
                writeByte(0xA7); writeShort(backJump)
                writeByte(0xB1)
            }
        }.toByteArray()
        writeMethod(runName, voidDesc, 5, 2, runCode)

        out.writeShort(0)

        val tempJar = File.createTempFile("threaded_gc_", ".jar")
        val manifest = """
            Manifest-Version: 1.0
            MIDlet-Name: Threaded GC
            MIDlet-Vendor: Test
            MIDlet-Version: 1.0
            MIDlet-1: Threaded GC, , com.test.ThreadedGcMidlet
            MicroEdition-Profile: MIDP-2.0
            MicroEdition-Configuration: CLDC-1.1
            
        """.trimIndent().replace("\n", "\r\n")
        JarOutputStream(tempJar.outputStream()).use { jos ->
            jos.putNextEntry(JarEntry("META-INF/MANIFEST.MF"))
            jos.write(manifest.toByteArray(Charsets.UTF_8))
            jos.closeEntry()
            jos.putNextEntry(JarEntry("com/test/ThreadedGcMidlet.class"))
            jos.write(baos.toByteArray())
            jos.closeEntry()
        }
        return tempJar
    }

    @Test
    fun jvmValuePacketCodec_roundTripsAllTypesClassRefsAndArrayWriteback() {
        val objects = HashMap<Long, com.example.j2me.JvmObject>()
        val ids = java.util.IdentityHashMap<com.example.j2me.JvmObject, Long>()
        var nextId = -1L
        val idOf: (com.example.j2me.JvmObject) -> Long = { o ->
            ids.getOrPut(o) {
                val id = nextId--
                objects[id] = o
                id
            }
        }
        val objFor: (Long, String) -> com.example.j2me.JvmObject = { id, cls ->
            objects.getOrPut(id) { com.example.j2me.JvmObject(cls) }
        }

        val sampleObj = com.example.j2me.JvmObject("com/test/Sprite")
        val sampleCls = com.example.j2me.JvmObject("java/lang/Class", nativeData = "com/test/Sprite")
        val byteBuf = byteArrayOf(1, 2, -3, 127)
        val intBuf = intArrayOf(10, -20, 300)
        val args: Array<Any?> = arrayOf(
            null,
            42,
            1234567890123L,
            3.5f,
            2.718281828,
            "Nokia OS C++20",
            sampleObj,
            sampleCls,
            byteBuf,
            intBuf,
            arrayOf<Any?>("a", 7, null)
        )

        val encoded = com.example.j2me.JvmValuePacket.encodeArgs(args, idOf)
        val decoded = com.example.j2me.JvmValuePacket.decodeArgs(encoded, objFor)
        assertEquals(args.size, decoded.size)
        assertNull(decoded[0])
        assertEquals(42, decoded[1])
        assertEquals(1234567890123L, decoded[2])
        assertEquals(3.5f, decoded[3] as Float, 0.0001f)
        assertEquals(2.718281828, decoded[4] as Double, 0.0000001)
        assertEquals("Nokia OS C++20", decoded[5])
        assertTrue(decoded[6] === sampleObj)
        val decodedCls = decoded[7] as com.example.j2me.JvmObject
        assertEquals("java/lang/Class", decodedCls.className)
        assertEquals("com/test/Sprite", decodedCls.nativeData)
        assertTrue(byteBuf.contentEquals(decoded[8] as ByteArray))
        assertTrue(intBuf.contentEquals(decoded[9] as IntArray))
        val objArr = decoded[10] as Array<*>
        assertEquals("a", objArr[0])
        assertEquals(7, objArr[1])
        assertNull(objArr[2])

        // Verify host response array writeback includes mutated ByteArray & IntArray args
        val resp = com.example.j2me.JvmValuePacket.encodeHostHandled(99, args, idOf)
        java.io.DataInputStream(java.io.ByteArrayInputStream(resp)).use { inp ->
            assertEquals(com.example.j2me.JvmValuePacket.HOST_HANDLED, inp.readUnsignedByte())
            assertEquals(99, com.example.j2me.JvmValuePacket.decodeValue(inp, objFor))
            val wbCount = inp.readInt()
            assertEquals(3, wbCount) // byteBuf (8), intBuf (9), objArr (10)
            assertEquals(8, inp.readInt())
            assertTrue(byteBuf.contentEquals(com.example.j2me.JvmValuePacket.decodeValue(inp, objFor) as ByteArray))
            assertEquals(9, inp.readInt())
            assertTrue(intBuf.contentEquals(com.example.j2me.JvmValuePacket.decodeValue(inp, objFor) as IntArray))
            assertEquals(10, inp.readInt())
            assertEquals(3, (com.example.j2me.JvmValuePacket.decodeValue(inp, objFor) as Array<*>).size)
        }

        // Verify String receiver packet dispatches faithfully via NativeJvmHostCallback
        val fakeLoader = object : com.example.j2me.HostMethodHandler {
            override fun invokeHostMethod(
                owner: String,
                name: String,
                descriptor: String,
                receiver: Any?,
                args: Array<Any?>,
                isStatic: Boolean,
                isSpecial: Boolean
            ): com.example.j2me.HostCallResult {
                return if (owner == "java/lang/String" && name == "length" && receiver is String) {
                    com.example.j2me.HostCallResult.Handled(receiver.length)
                } else {
                    com.example.j2me.HostCallResult.NotHandled
                }
            }
            override fun readHostStaticField(owner: String, name: String, descriptor: String) =
                com.example.j2me.HostCallResult.NotHandled
            override fun onUnsupportedCall(owner: String, name: String, descriptor: String) {}
        }
        val dummyJar = createSyntheticMovingBoxMidletJar()
        try {
            val cb = com.example.j2me.NativeJvmHostCallback(
                loader = JarClassLoader(dummyJar),
                host = fakeLoader,
                progressCheck = { true },
                objectIdOf = idOf,
                objectForId = objFor
            )
            val recBaos = java.io.ByteArrayOutputStream()
            java.io.DataOutputStream(recBaos).use { out ->
                com.example.j2me.JvmValuePacket.encodeValue(out, "NokiaOS", idOf)
            }
            val emptyArgs = com.example.j2me.JvmValuePacket.encodeArgs(emptyArray(), idOf)
            val strLenResp = cb.invokeHostMethod(
                "java/lang/String", "length", "()I", recBaos.toByteArray(), emptyArgs, false, false
            )
            java.io.DataInputStream(java.io.ByteArrayInputStream(strLenResp)).use { inp ->
                assertEquals(com.example.j2me.JvmValuePacket.HOST_HANDLED, inp.readUnsignedByte())
                assertEquals(7, com.example.j2me.JvmValuePacket.decodeValue(inp, objFor))
            }
        } finally {
            dummyJar.delete()
        }
    }

    @Test
    fun pausedSelectResumesMidlet_andErroredJarLeavesRunnerOnRightSoftkey() {
        val jarFile = createSyntheticMovingBoxMidletJar()
        val host = object : com.example.engine.J2meHostBridge {
            override fun requestPermission(
                appId: String,
                appName: String,
                permission: com.example.engine.SandboxPermission,
                reason: String,
                onResult: (Boolean) -> Unit
            ) = onResult(false)
            override fun vibrate(ms: Long) {}
            override fun beep(freq: Double, ms: Int) {}
            override fun saveRms(appId: String, rmsJson: String) {}
            override fun showToast(text: String) {}
        }
        val runtime = com.example.engine.J2meRuntime(host)
        try {
            runtime.startApp(
                appId = "box_pause_test",
                appName = "Box Pause Test",
                midletClass = jarFile.absolutePath,
                initialRmsJson = "{}"
            )
            val deadline = System.currentTimeMillis() + 3000L
            while (runtime.vmFrameBitmap.value == null && System.currentTimeMillis() < deadline) {
                runtime.tick()
                Thread.sleep(25L)
            }
            assertNotNull("Expected initial rendered frame", runtime.vmFrameBitmap.value)
            assertTrue(runtime.isVmActiveAndUnpaused)

            // Pause app -> SELECT must resume instead of being dropped
            runtime.pauseApp()
            assertEquals(com.example.engine.MidletState.PAUSED, runtime.snapshot.value.state)
            assertTrue(runtime.vmUiState.value.paused)
            assertTrue(!runtime.isVmActiveAndUnpaused)

            runtime.handleKey(S40Key.SELECT)
            assertEquals(com.example.engine.MidletState.ACTIVE, runtime.snapshot.value.state)
            assertTrue(!runtime.vmUiState.value.paused)
            assertTrue(runtime.isVmActiveAndUnpaused)
            runtime.destroyApp()

            // Broken/invalid JAR -> errorText published, isRealJarVmActive = false, no stuck softkey trap
            val badJar = File.createTempFile("corrupt_", ".jar")
            try {
                badJar.writeText("not-a-valid-jar")
                runtime.startApp(
                    appId = "bad_jar",
                    appName = "Bad JAR",
                    midletClass = badJar.absolutePath,
                    initialRmsJson = "{}"
                )
                val errDeadline = System.currentTimeMillis() + 3000L
                while (runtime.vmUiState.value.errorText == null && System.currentTimeMillis() < errDeadline) {
                    runtime.tick()
                    Thread.sleep(25L)
                }
                assertNotNull("Corrupt JAR must expose explicit errorText", runtime.vmUiState.value.errorText)
                assertNull("Corrupt JAR must not paint a fake Compose/Kotlin error bitmap", runtime.vmFrameBitmap.value)
                assertTrue("Errored VM must not mark itself active", !runtime.isRealJarVmActive)
            } finally {
                badJar.delete()
            }
        } finally {
            runtime.destroyApp()
            jarFile.delete()
        }
    }
}
