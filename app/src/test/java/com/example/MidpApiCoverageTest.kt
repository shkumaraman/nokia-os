package com.example

import com.example.j2me.HostCallResult
import com.example.j2me.JarClassLoader
import com.example.j2me.JvmObject
import com.example.j2me.MidletVmEngine
import com.example.j2me.MidpImage
import com.example.j2me.MidpRuntimeBridge
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MidpApiCoverageTest {

    private fun createEmptyJar(): File {
        val file = File.createTempFile("nokia_api_test_", ".jar")
        file.deleteOnExit()
        val manifest = Manifest().apply {
            mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            mainAttributes.putValue("MIDlet-1", "Test, , com.test.Dummy")
        }
        JarOutputStream(file.outputStream(), manifest).use { /* empty jar */ }
        return file
    }

    private fun createBridge(
        jar: File = createEmptyJar(),
        permissionStatus: (String) -> Int = { 1 }
    ): MidpRuntimeBridge = MidpRuntimeBridge(
        loader = JarClassLoader(jar),
        screenWidth = { 240 },
        screenHeight = { 320 },
        keyStatesProvider = { 0 },
        onSetCurrent = {},
        onRepaint = {},
        onFlushGraphics = {},
        onVibrate = {},
        onBeep = { _, _ -> },
        onLoadRms = { mutableMapOf() },
        onSaveRms = { _, _ -> },
        onDestroyRequested = {},
        onLog = {},
        onCheckPermission = permissionStatus
    )

    private fun call(
        bridge: MidpRuntimeBridge,
        owner: String,
        name: String,
        desc: String,
        receiver: Any? = null,
        args: Array<Any?> = emptyArray(),
        isStatic: Boolean = false
    ): Any? {
        val res = bridge.invokeHostMethod(owner, name, desc, receiver, args, isStatic, isSpecial = false)
        assertTrue("Expected handled: $owner.$name$desc", res is HostCallResult.Handled)
        return (res as HostCallResult.Handled).returnValue
    }

    @Test
    fun cldcNumericWrappersMathStringBufferAndDataStreamsWork() {
        val b = createBridge()

        val fObj = call(b, "java/lang/Float", "valueOf", "(F)Ljava/lang/Float;", args = arrayOf(3.5f), isStatic = true) as JvmObject
        assertEquals(3.5f, call(b, "java/lang/Float", "floatValue", "()F", receiver = fObj) as Float, 0.001f)
        assertEquals(3, call(b, "java/lang/Float", "intValue", "()I", receiver = fObj))
        assertEquals(1, call(b, "java/lang/Float", "isNaN", "(F)Z", args = arrayOf(Float.NaN), isStatic = true))

        val dObj = call(b, "java/lang/Double", "valueOf", "(Ljava/lang/String;)Ljava/lang/Double;", args = arrayOf("2.25"), isStatic = true) as JvmObject
        assertEquals(2.25, call(b, "java/lang/Double", "doubleValue", "()D", receiver = dObj) as Double, 0.0001)
        assertEquals("1010", call(b, "java/lang/Integer", "toBinaryString", "(I)Ljava/lang/String;", args = arrayOf(10), isStatic = true))
        assertEquals(8.0, call(b, "java/lang/Math", "pow", "(DD)D", args = arrayOf(2.0, 3.0), isStatic = true) as Double, 0.0001)
        assertEquals(4L, call(b, "java/lang/Math", "round", "(D)J", args = arrayOf(3.6), isStatic = true))

        val sb = JvmObject("java/lang/StringBuffer")
        call(b, "java/lang/StringBuffer", "<init>", "(Ljava/lang/String;)V", receiver = sb, args = arrayOf("nokia"))
        call(b, "java/lang/StringBuffer", "reverse", "()Ljava/lang/StringBuffer;", receiver = sb)
        assertEquals("aikon", call(b, "java/lang/StringBuffer", "toString", "()Ljava/lang/String;", receiver = sb))
        assertEquals(2, call(b, "java/lang/StringBuffer", "indexOf", "(Ljava/lang/String;)I", receiver = sb, args = arrayOf("kon")))

        val baos = JvmObject("java/io/ByteArrayOutputStream")
        call(b, "java/io/ByteArrayOutputStream", "<init>", "()V", receiver = baos)
        val dos = JvmObject("java/io/DataOutputStream")
        call(b, "java/io/DataOutputStream", "<init>", "(Ljava/io/OutputStream;)V", receiver = dos, args = arrayOf(baos))
        call(b, "java/io/DataOutputStream", "writeFloat", "(F)V", receiver = dos, args = arrayOf(1.5f))
        call(b, "java/io/DataOutputStream", "writeDouble", "(D)V", receiver = dos, args = arrayOf(9.75))
        assertEquals(12, call(b, "java/io/DataOutputStream", "size", "()I", receiver = dos))

        val bytes = call(b, "java/io/ByteArrayOutputStream", "toByteArray", "()[B", receiver = baos) as ByteArray
        val bais = JvmObject("java/io/ByteArrayInputStream")
        call(b, "java/io/ByteArrayInputStream", "<init>", "([B)V", receiver = bais, args = arrayOf(bytes))
        val dis = JvmObject("java/io/DataInputStream")
        call(b, "java/io/DataInputStream", "<init>", "(Ljava/io/InputStream;)V", receiver = dis, args = arrayOf(bais))
        assertEquals(1.5f, call(b, "java/io/DataInputStream", "readFloat", "()F", receiver = dis) as Float, 0.001f)
        assertEquals(9.75, call(b, "java/io/DataInputStream", "readDouble", "()D", receiver = dis) as Double, 0.0001)

        val vec = JvmObject("java/util/Vector")
        call(b, "java/util/Vector", "<init>", "()V", receiver = vec)
        call(b, "java/util/Vector", "addElement", "(Ljava/lang/Object;)V", receiver = vec, args = arrayOf("a"))
        call(b, "java/util/Vector", "addElement", "(Ljava/lang/Object;)V", receiver = vec, args = arrayOf("b"))
        call(b, "java/util/Vector", "addElement", "(Ljava/lang/Object;)V", receiver = vec, args = arrayOf("a"))
        assertEquals(2, call(b, "java/util/Vector", "lastIndexOf", "(Ljava/lang/Object;)I", receiver = vec, args = arrayOf("a")))
        call(b, "java/util/Vector", "setSize", "(I)V", receiver = vec, args = arrayOf(1))
        assertEquals(1, call(b, "java/util/Vector", "size", "()I", receiver = vec))

        assertEquals(1, call(b, "java/lang/String", "regionMatches", "(ZILjava/lang/String;II)Z", receiver = "Hello World", args = arrayOf(1, 6, "world", 0, 5)))
    }

    @Test
    fun lcduiGameSpriteTiledLayerAndLayerManagerWork() {
        val b = createBridge()
        val sheet = JvmObject("javax/microedition/lcdui/Image", nativeData = MidpImage.createMutable(32, 16))
        val targetImg = MidpImage.createMutable(64, 64)
        val g = JvmObject("javax/microedition/lcdui/Graphics", nativeData = targetImg.createGraphics())

        // Sprite with two 16x16 frames
        val s1 = JvmObject("javax/microedition/lcdui/game/Sprite")
        call(b, "javax/microedition/lcdui/game/Sprite", "<init>", "(Ljavax/microedition/lcdui/Image;II)V", receiver = s1, args = arrayOf(sheet, 16, 16))
        assertEquals(2, call(b, "javax/microedition/lcdui/game/Sprite", "getRawFrameCount", "()I", receiver = s1))
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = s1, args = arrayOf(10, 10))
        call(b, "javax/microedition/lcdui/game/Sprite", "setTransform", "(I)V", receiver = s1, args = arrayOf(5)) // TRANS_ROT90
        assertEquals(16, call(b, "javax/microedition/lcdui/game/Sprite", "getWidth", "()I", receiver = s1))
        call(b, "javax/microedition/lcdui/game/Sprite", "nextFrame", "()V", receiver = s1)
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "getFrame", "()I", receiver = s1))

        val s2 = JvmObject("javax/microedition/lcdui/game/Sprite")
        call(b, "javax/microedition/lcdui/game/Sprite", "<init>", "(Ljavax/microedition/lcdui/game/Sprite;)V", receiver = s2, args = arrayOf(s1))
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = s2, args = arrayOf(20, 20))
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/Sprite;Z)Z", receiver = s1, args = arrayOf(s2, 0)))
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = s2, args = arrayOf(50, 50))
        assertEquals(0, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/Sprite;Z)Z", receiver = s1, args = arrayOf(s2, 0)))

        // TiledLayer with animated tile + collision
        val tl = JvmObject("javax/microedition/lcdui/game/TiledLayer")
        call(b, "javax/microedition/lcdui/game/TiledLayer", "<init>", "(IILjavax/microedition/lcdui/Image;II)V", receiver = tl, args = arrayOf(4, 4, sheet, 16, 16))
        val anim = call(b, "javax/microedition/lcdui/game/TiledLayer", "createAnimatedTile", "(I)I", receiver = tl, args = arrayOf(1)) as Int
        assertEquals(-1, anim)
        call(b, "javax/microedition/lcdui/game/TiledLayer", "setCell", "(III)V", receiver = tl, args = arrayOf(0, 0, anim))
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/TiledLayer;Z)Z", receiver = s1, args = arrayOf(tl, 0)))
        call(b, "javax/microedition/lcdui/game/TiledLayer", "setAnimatedTile", "(II)V", receiver = tl, args = arrayOf(anim, 0))
        assertEquals(0, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/TiledLayer;Z)Z", receiver = s1, args = arrayOf(tl, 0)))

        // LayerManager ordering & paint
        val lm = JvmObject("javax/microedition/lcdui/game/LayerManager")
        call(b, "javax/microedition/lcdui/game/LayerManager", "<init>", "()V", receiver = lm)
        call(b, "javax/microedition/lcdui/game/LayerManager", "append", "(Ljavax/microedition/lcdui/game/Layer;)V", receiver = lm, args = arrayOf(s1))
        call(b, "javax/microedition/lcdui/game/LayerManager", "append", "(Ljavax/microedition/lcdui/game/Layer;)V", receiver = lm, args = arrayOf(tl))
        assertEquals(2, call(b, "javax/microedition/lcdui/game/LayerManager", "getSize", "()I", receiver = lm))
        call(b, "javax/microedition/lcdui/game/LayerManager", "setViewWindow", "(IIII)V", receiver = lm, args = arrayOf(0, 0, 64, 64))
        call(b, "javax/microedition/lcdui/game/LayerManager", "paint", "(Ljavax/microedition/lcdui/Graphics;II)V", receiver = lm, args = arrayOf(g, 0, 0))
    }

    @Test
    fun recordEnumerationPlayerLifecycleAndLcduiWidgetsWork() {
        val b = createBridge()

        val rs = call(b, "javax/microedition/rms/RecordStore", "openRecordStore", "(Ljava/lang/String;Z)Ljavax/microedition/rms/RecordStore;", args = arrayOf("scores", 1), isStatic = true) as JvmObject
        val p1 = "A".toByteArray()
        val p2 = "B".toByteArray()
        call(b, "javax/microedition/rms/RecordStore", "addRecord", "([BII)I", receiver = rs, args = arrayOf(p1, 0, p1.size))
        call(b, "javax/microedition/rms/RecordStore", "addRecord", "([BII)I", receiver = rs, args = arrayOf(p2, 0, p2.size))

        val en = call(b, "javax/microedition/rms/RecordStore", "enumerateRecords", "(Ljavax/microedition/rms/RecordFilter;Ljavax/microedition/rms/RecordComparator;Z)Ljavax/microedition/rms/RecordEnumeration;", receiver = rs, args = arrayOf(null, null, 1)) as JvmObject
        assertEquals(2, call(b, "javax/microedition/rms/RecordEnumeration", "numRecords", "()I", receiver = en))
        assertEquals(1, call(b, "javax/microedition/rms/RecordEnumeration", "hasNextElement", "()Z", receiver = en))
        assertArrayEquals(p1, call(b, "javax/microedition/rms/RecordEnumeration", "nextRecord", "()[B", receiver = en) as ByteArray)
        assertArrayEquals(p2, call(b, "javax/microedition/rms/RecordEnumeration", "nextRecord", "()[B", receiver = en) as ByteArray)
        assertEquals(0, call(b, "javax/microedition/rms/RecordEnumeration", "hasNextElement", "()Z", receiver = en))
        call(b, "javax/microedition/rms/RecordEnumeration", "reset", "()V", receiver = en)
        assertEquals(1, call(b, "javax/microedition/rms/RecordEnumeration", "hasNextElement", "()Z", receiver = en))

        val player = call(b, "javax/microedition/media/Manager", "createPlayer", "(Ljava/lang/String;)Ljavax/microedition/media/Player;", args = arrayOf("tone://"), isStatic = true) as JvmObject
        assertEquals(100, call(b, "javax/microedition/media/Player", "getState", "()I", receiver = player))
        call(b, "javax/microedition/media/Player", "realize", "()V", receiver = player)
        assertEquals(200, call(b, "javax/microedition/media/Player", "getState", "()I", receiver = player))
        call(b, "javax/microedition/media/Player", "start", "()V", receiver = player)
        assertEquals(400, call(b, "javax/microedition/media/Player", "getState", "()I", receiver = player))
        val vc = call(b, "javax/microedition/media/Player", "getControl", "(Ljava/lang/String;)Ljavax/microedition/media/Control;", receiver = player, args = arrayOf("VolumeControl")) as JvmObject
        assertNotNull(vc)
        assertEquals(55, call(b, "javax/microedition/media/control/VolumeControl", "setLevel", "(I)I", receiver = vc, args = arrayOf(55)))
        assertEquals(55, call(b, "javax/microedition/media/control/VolumeControl", "getLevel", "()I", receiver = vc))
        call(b, "javax/microedition/media/Player", "close", "()V", receiver = player)
        assertEquals(0, call(b, "javax/microedition/media/Player", "getState", "()I", receiver = player))
        call(b, "javax/microedition/media/Player", "start", "()V", receiver = player)
        assertEquals(0, call(b, "javax/microedition/media/Player", "getState", "()I", receiver = player))

        val list = JvmObject("javax/microedition/lcdui/List")
        call(b, "javax/microedition/lcdui/List", "<init>", "(Ljava/lang/String;I[Ljava/lang/String;[Ljavax/microedition/lcdui/Image;)V", receiver = list, args = arrayOf("Menu", 3, arrayOf("Play", "Exit"), null))
        assertEquals(2, call(b, "javax/microedition/lcdui/List", "size", "()I", receiver = list))
        call(b, "javax/microedition/lcdui/List", "insert", "(ILjava/lang/String;Ljavax/microedition/lcdui/Image;)V", receiver = list, args = arrayOf(1, "Scores", null))
        assertEquals("Scores", call(b, "javax/microedition/lcdui/List", "getString", "(I)Ljava/lang/String;", receiver = list, args = arrayOf(1)))
        call(b, "javax/microedition/lcdui/List", "delete", "(I)V", receiver = list, args = arrayOf(0))
        assertEquals("Scores", call(b, "javax/microedition/lcdui/List", "getString", "(I)Ljava/lang/String;", receiver = list, args = arrayOf(0)))

        val gauge = JvmObject("javax/microedition/lcdui/Gauge")
        call(b, "javax/microedition/lcdui/Gauge", "<init>", "(Ljava/lang/String;ZII)V", receiver = gauge, args = arrayOf("Vol", 1, 10, 4))
        assertEquals(4, call(b, "javax/microedition/lcdui/Gauge", "getValue", "()I", receiver = gauge))
        call(b, "javax/microedition/lcdui/Gauge", "setValue", "(I)V", receiver = gauge, args = arrayOf(99))
        assertEquals(10, call(b, "javax/microedition/lcdui/Gauge", "getValue", "()I", receiver = gauge))
    }

    @Test
    fun selectLcduiItemIsIgnoredWhenStopped() {
        val engine = MidletVmEngine(
            jarFile = createEmptyJar(),
            appId = "test_app",
            initialRmsJson = "{}",
            width = 240,
            height = 320,
            onVibrate = {},
            onBeep = { _, _ -> },
            onSaveRms = { _, _ -> },
            onDestroyed = {}
        )
        engine.selectLcduiItem(2)
        assertFalse(engine.uiState.value.running)
        assertEquals(0, engine.uiState.value.lcduiSelectedIndex)
    }

    @Test
    fun spritePixelLevelCollisionSupportsRotationTiledLayerAndImage() {
        val b = createBridge()
        val transparent = 0x00000000
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()

        // 4x4 sprite A: only top-left (0,0) opaque
        val pxA = IntArray(16) { transparent }.also { it[0] = red }
        val imgA = call(
            b, "javax/microedition/lcdui/Image", "createRGBImage",
            "([IIIZ)Ljavax/microedition/lcdui/Image;",
            args = arrayOf(pxA, 4, 4, 1), isStatic = true
        ) as JvmObject

        // 4x4 sprite B: only bottom-right (3,3) opaque
        val pxB = IntArray(16) { transparent }.also { it[15] = blue }
        val imgB = call(
            b, "javax/microedition/lcdui/Image", "createRGBImage",
            "([IIIZ)Ljavax/microedition/lcdui/Image;",
            args = arrayOf(pxB, 4, 4, 1), isStatic = true
        ) as JvmObject

        val sA = JvmObject("javax/microedition/lcdui/game/Sprite")
        call(b, "javax/microedition/lcdui/game/Sprite", "<init>", "(Ljavax/microedition/lcdui/Image;)V", receiver = sA, args = arrayOf(imgA))
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = sA, args = arrayOf(0, 0))

        val sB = JvmObject("javax/microedition/lcdui/game/Sprite")
        call(b, "javax/microedition/lcdui/game/Sprite", "<init>", "(Ljavax/microedition/lcdui/Image;)V", receiver = sB, args = arrayOf(imgB))
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = sB, args = arrayOf(0, 0))

        // Bounding boxes overlap, opaque pixels do NOT overlap
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/Sprite;Z)Z", receiver = sA, args = arrayOf(sB, 0)))
        assertEquals(0, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/Sprite;Z)Z", receiver = sA, args = arrayOf(sB, 1)))

        // Move sB to (-3,-3) so sB's (3,3) hits sA's (0,0)
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = sB, args = arrayOf(-3, -3))
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/Sprite;Z)Z", receiver = sA, args = arrayOf(sB, 1)))

        // Rotate sA by TRANS_ROT90 (5): (0,0) moves to (3,0), so (-3,-3) misses and (0,-3) hits
        call(b, "javax/microedition/lcdui/game/Sprite", "setTransform", "(I)V", receiver = sA, args = arrayOf(5))
        assertEquals(0, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/Sprite;Z)Z", receiver = sA, args = arrayOf(sB, 1)))
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = sB, args = arrayOf(0, -3))
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/Sprite;Z)Z", receiver = sA, args = arrayOf(sB, 1)))

        // Sprite vs Image pixel-level collision (sA rotated pixel is at (3,0))
        call(b, "javax/microedition/lcdui/game/Sprite", "setTransform", "(I)V", receiver = sA, args = arrayOf(0)) // back to (0,0)
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/Image;IIZ)Z", receiver = sA, args = arrayOf(imgB, -3, -3, 1)))
        assertEquals(0, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/Image;IIZ)Z", receiver = sA, args = arrayOf(imgB, 0, 0, 1)))

        // Sprite vs TiledLayer pixel-level collision
        val tl = JvmObject("javax/microedition/lcdui/game/TiledLayer")
        call(b, "javax/microedition/lcdui/game/TiledLayer", "<init>", "(IILjavax/microedition/lcdui/Image;II)V", receiver = tl, args = arrayOf(2, 2, imgB, 4, 4))
        call(b, "javax/microedition/lcdui/game/TiledLayer", "setCell", "(III)V", receiver = tl, args = arrayOf(0, 0, 1))
        assertEquals(0, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/TiledLayer;Z)Z", receiver = sA, args = arrayOf(tl, 1)))
        call(b, "javax/microedition/lcdui/game/Sprite", "setPosition", "(II)V", receiver = sA, args = arrayOf(3, 3))
        assertEquals(1, call(b, "javax/microedition/lcdui/game/Sprite", "collidesWith", "(Ljavax/microedition/lcdui/game/TiledLayer;Z)Z", receiver = sA, args = arrayOf(tl, 1)))
    }

    @Test
    fun directGraphicsNokiaSoundRmsMetadataAndImageItemWork() {
        val beeps = mutableListOf<Pair<Double, Int>>()
        var allowMedia = 1
        val b = MidpRuntimeBridge(
            loader = JarClassLoader(createEmptyJar()),
            screenWidth = { 240 },
            screenHeight = { 320 },
            keyStatesProvider = { 0 },
            onSetCurrent = {},
            onRepaint = {},
            onFlushGraphics = {},
            onVibrate = {},
            onBeep = { f, d -> beeps.add(f to d) },
            onLoadRms = { mutableMapOf() },
            onSaveRms = { _, _ -> },
            onDestroyRequested = {},
            onLog = {},
            onCheckPermission = { if (it == "media") allowMedia else 1 }
        )

        // DirectGraphics polygon, pixels, manipulated drawImage, pixel format, alpha
        val canvasImg = MidpImage.createMutable(32, 32)
        val gObj = JvmObject("javax/microedition/lcdui/Graphics", nativeData = canvasImg.createGraphics())
        val dg = call(b, "com/nokia/mid/ui/DirectUtils", "getDirectGraphics", "(Ljavax/microedition/lcdui/Graphics;)Lcom/nokia/mid/ui/DirectGraphics;", args = arrayOf(gObj), isStatic = true) as JvmObject
        assertEquals(8888, call(b, "com/nokia/mid/ui/DirectGraphics", "getNativePixelFormat", "()I", receiver = dg))
        call(b, "javax/microedition/lcdui/Graphics", "setColor", "(I)V", receiver = gObj, args = arrayOf(0x00FF0000))
        assertEquals(0xFF, call(b, "com/nokia/mid/ui/DirectGraphics", "getAlphaComponent", "()I", receiver = dg))

        val xs = intArrayOf(2, 10, 6)
        val ys = intArrayOf(2, 2, 10)
        call(b, "com/nokia/mid/ui/DirectGraphics", "fillPolygon", "([II[IIII)V", receiver = dg, args = arrayOf(xs, 0, ys, 0, 3, 0xFFFF0000.toInt()))
        call(b, "com/nokia/mid/ui/DirectGraphics", "drawPolygon", "([II[IIII)V", receiver = dg, args = arrayOf(xs, 0, ys, 0, 3, 0xFF00FF00.toInt()))

        // drawPixels with RGB565 (565), ARGB4444 (4444), and IntArray
        val rgb565 = shortArrayOf(0xF800.toShort(), 0x07E0.toShort(), 0x001F.toShort(), 0xFFFF.toShort())
        call(b, "com/nokia/mid/ui/DirectGraphics", "drawPixels", "([SZIIIIIIII)V", receiver = dg, args = arrayOf(rgb565, 0, 0, 2, 12, 12, 2, 2, 0, 565))
        val argb4444 = shortArrayOf(0xF0F0.toShort(), 0x0000.toShort(), 0x8F00.toShort(), 0xF00F.toShort())
        call(b, "com/nokia/mid/ui/DirectGraphics", "drawPixels", "([SZIIIIIIII)V", receiver = dg, args = arrayOf(argb4444, 1, 0, 2, 16, 12, 2, 2, 0, 4444))
        val intPx = intArrayOf(0xFF112233.toInt(), 0xFF445566.toInt())
        call(b, "com/nokia/mid/ui/DirectGraphics", "drawPixels", "([IZIIIIIIII)V", receiver = dg, args = arrayOf(intPx, 0, 0, 2, 20, 12, 2, 1, 0, 8888))

        // 5-arg DirectGraphics.drawImage with FLIP_HORIZONTAL (8192)
        val smallImg = call(b, "javax/microedition/lcdui/Image", "createRGBImage", "([IIIZ)Ljavax/microedition/lcdui/Image;", args = arrayOf(intPx, 2, 1, 0), isStatic = true) as JvmObject
        call(b, "com/nokia/mid/ui/DirectGraphics", "drawImage", "(Ljavax/microedition/lcdui/Image;IIII)V", receiver = dg, args = arrayOf(smallImg, 4, 20, 20, 8192))

        // com/nokia/mid/sound/Sound
        val snd = JvmObject("com/nokia/mid/sound/Sound")
        call(b, "com/nokia/mid/sound/Sound", "<init>", "(IJ)V", receiver = snd, args = arrayOf(523, 150L))
        call(b, "com/nokia/mid/sound/Sound", "setGain", "(I)V", receiver = snd, args = arrayOf(180))
        assertEquals(180, call(b, "com/nokia/mid/sound/Sound", "getGain", "()I", receiver = snd))
        assertEquals(1, call(b, "com/nokia/mid/sound/Sound", "getState", "()I", receiver = snd))
        call(b, "com/nokia/mid/sound/Sound", "play", "(I)V", receiver = snd, args = arrayOf(1))
        assertEquals(1, beeps.size)
        assertEquals(523.0, beeps[0].first, 0.1)
        assertEquals(150, beeps[0].second)
        allowMedia = 0
        call(b, "com/nokia/mid/sound/Sound", "play", "(I)V", receiver = snd, args = arrayOf(1))
        assertEquals(1, beeps.size)
        call(b, "com/nokia/mid/sound/Sound", "stop", "()V", receiver = snd)
        assertEquals(1, call(b, "com/nokia/mid/sound/Sound", "getState", "()I", receiver = snd))
        call(b, "com/nokia/mid/sound/Sound", "release", "()V", receiver = snd)
        assertEquals(3, call(b, "com/nokia/mid/sound/Sound", "getState", "()I", receiver = snd))
        val formats = call(b, "com/nokia/mid/sound/Sound", "getSupportedFormats", "()[I", isStatic = true) as IntArray
        assertTrue(formats.isNotEmpty())

        // RecordStore metadata + live keepUpdated RecordEnumeration
        val rs = call(b, "javax/microedition/rms/RecordStore", "openRecordStore", "(Ljava/lang/String;Z)Ljavax/microedition/rms/RecordStore;", args = arrayOf("meta_rs", 1), isStatic = true) as JvmObject
        assertEquals("meta_rs", call(b, "javax/microedition/rms/RecordStore", "getName", "()Ljava/lang/String;", receiver = rs))
        val vBefore = call(b, "javax/microedition/rms/RecordStore", "getVersion", "()I", receiver = rs) as Int
        val enLive = call(b, "javax/microedition/rms/RecordStore", "enumerateRecords", "(Ljavax/microedition/rms/RecordFilter;Ljavax/microedition/rms/RecordComparator;Z)Ljavax/microedition/rms/RecordEnumeration;", receiver = rs, args = arrayOf(null, null, 1)) as JvmObject
        assertEquals(0, call(b, "javax/microedition/rms/RecordEnumeration", "numRecords", "()I", receiver = enLive))

        val rec = "hello".toByteArray()
        call(b, "javax/microedition/rms/RecordStore", "addRecord", "([BII)I", receiver = rs, args = arrayOf(rec, 0, rec.size))
        val vAfter = call(b, "javax/microedition/rms/RecordStore", "getVersion", "()I", receiver = rs) as Int
        assertTrue(vAfter > vBefore)
        assertTrue((call(b, "javax/microedition/rms/RecordStore", "getLastModified", "()J", receiver = rs) as Long) > 0L)
        assertEquals(1, call(b, "javax/microedition/rms/RecordEnumeration", "numRecords", "()I", receiver = enLive))

        // Destroyed enumeration stays empty even after more writes
        call(b, "javax/microedition/rms/RecordEnumeration", "destroy", "()V", receiver = enLive)
        call(b, "javax/microedition/rms/RecordStore", "addRecord", "([BII)I", receiver = rs, args = arrayOf(rec, 0, rec.size))
        assertEquals(0, call(b, "javax/microedition/rms/RecordEnumeration", "numRecords", "()I", receiver = enLive))

        // ImageItem accessors
        val imgItem = JvmObject("javax/microedition/lcdui/ImageItem")
        call(b, "javax/microedition/lcdui/ImageItem", "<init>", "(Ljava/lang/String;Ljavax/microedition/lcdui/Image;ILjava/lang/String;)V", receiver = imgItem, args = arrayOf("Logo", smallImg, 0, "alt"))
        assertEquals(smallImg, call(b, "javax/microedition/lcdui/ImageItem", "getImage", "()Ljavax/microedition/lcdui/Image;", receiver = imgItem))
        assertEquals("alt", call(b, "javax/microedition/lcdui/ImageItem", "getAltText", "()Ljava/lang/String;", receiver = imgItem))
        call(b, "javax/microedition/lcdui/ImageItem", "setImage", "(Ljavax/microedition/lcdui/Image;)V", receiver = imgItem, args = arrayOf(null))
        call(b, "javax/microedition/lcdui/ImageItem", "setAltText", "(Ljava/lang/String;)V", receiver = imgItem, args = arrayOf("none"))
        assertEquals(null, call(b, "javax/microedition/lcdui/ImageItem", "getImage", "()Ljavax/microedition/lcdui/Image;", receiver = imgItem))
        assertEquals("none", call(b, "javax/microedition/lcdui/ImageItem", "getAltText", "()Ljava/lang/String;", receiver = imgItem))
    }
}
