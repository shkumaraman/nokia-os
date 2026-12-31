package com.example.j2me

import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.pow

/**
 * MIDP 2.0 Command representation for Displayable softkeys & menus.
 */
data class MidpCommand(
    val obj: JvmObject,
    val label: String,
    val type: Int,
    val priority: Int
)

/**
 * Native implementation of MIDP 2.0 (`javax/microedition/midlet`, `lcdui`, `lcdui/game`,
 * `rms`, `media`) and Nokia UI APIs (`com/nokia/mid/ui/FullCanvas`, `DeviceControl`, `DirectUtils`).
 */
class MidpRuntimeBridge(
    private val loader: JarClassLoader,
    private val screenWidth: () -> Int,
    private val screenHeight: () -> Int,
    private val keyStatesProvider: () -> Int,
    private val onSetCurrent: (JvmObject?) -> Unit,
    private val onRepaint: () -> Unit,
    private val onFlushGraphics: (MidpImage) -> Unit,
    private val onVibrate: (Long) -> Unit,
    private val onBeep: (Double, Int) -> Unit,
    private val onLoadRms: (String) -> MutableMap<Int, ByteArray>,
    private val onSaveRms: (String, Map<Int, ByteArray>) -> Unit,
    private val onDestroyRequested: () -> Unit,
    private val onLog: (String) -> Unit,
    private val onCheckPermission: (String) -> Int = { 0 },
    private val onRequestPermission: (String, (Boolean) -> Unit) -> Unit = { _, cb -> cb(false) },
    private val onCooperativeProgress: () -> Unit = {}
) : HostMethodHandler {

    private val cldc = CldcLibraryHandler(
        loader = loader,
        onStartThread = { t -> onThreadStart?.invoke(t) },
        onScheduleTimerTask = { task, delayMs, periodMs -> onTimerSchedule?.invoke(task, delayMs, periodMs) },
        onLog = onLog,
        onCooperativeProgress = onCooperativeProgress
    )

    var onThreadStart: ((JvmObject) -> Unit)? = null
    var onTimerSchedule: ((JvmObject, Long, Long) -> Unit)? = null

    @Volatile
    private var currentDisplayObj: JvmObject? = null
    @Volatile
    var currentDisplayable: JvmObject? = null
        private set
    val displayableCommands = java.util.concurrent.ConcurrentHashMap<JvmObject, MutableList<MidpCommand>>()
    val displayableListeners = java.util.concurrent.ConcurrentHashMap<JvmObject, JvmObject>()
    val rmsStores = java.util.concurrent.ConcurrentHashMap<String, MutableMap<Int, ByteArray>>()
    val unsupportedCalls = java.util.Collections.synchronizedSet(LinkedHashSet<String>())

    override fun readHostStaticField(owner: String, name: String, descriptor: String): HostCallResult = when {
        owner == "java/lang/System" && (name == "out" || name == "err") ->
            HostCallResult.Handled(JvmObject("java/io/PrintStream"))
        owner == "javax/microedition/lcdui/AlertType" ->
            HostCallResult.Handled(JvmObject("javax/microedition/lcdui/AlertType", nativeData = name))
        owner == "javax/microedition/lcdui/Canvas" || owner == "com/nokia/mid/ui/FullCanvas" -> when (name) {
            "UP" -> HostCallResult.Handled(1)
            "LEFT" -> HostCallResult.Handled(2)
            "RIGHT" -> HostCallResult.Handled(5)
            "DOWN" -> HostCallResult.Handled(6)
            "FIRE" -> HostCallResult.Handled(8)
            "GAME_A" -> HostCallResult.Handled(9)
            "GAME_B" -> HostCallResult.Handled(10)
            "GAME_C" -> HostCallResult.Handled(11)
            "GAME_D" -> HostCallResult.Handled(12)
            "KEY_NUM0" -> HostCallResult.Handled(48)
            "KEY_NUM1" -> HostCallResult.Handled(49)
            "KEY_NUM2" -> HostCallResult.Handled(50)
            "KEY_NUM3" -> HostCallResult.Handled(51)
            "KEY_NUM4" -> HostCallResult.Handled(52)
            "KEY_NUM5" -> HostCallResult.Handled(53)
            "KEY_NUM6" -> HostCallResult.Handled(54)
            "KEY_NUM7" -> HostCallResult.Handled(55)
            "KEY_NUM8" -> HostCallResult.Handled(56)
            "KEY_NUM9" -> HostCallResult.Handled(57)
            "KEY_STAR" -> HostCallResult.Handled(42)
            "KEY_POUND" -> HostCallResult.Handled(35)
            "KEY_SOFTKEY1" -> HostCallResult.Handled(-6)
            "KEY_SOFTKEY2" -> HostCallResult.Handled(-7)
            "KEY_SOFTKEY3" -> HostCallResult.Handled(-5)
            "KEY_SEND" -> HostCallResult.Handled(-10)
            "KEY_END" -> HostCallResult.Handled(-11)
            "KEY_UP_ARROW" -> HostCallResult.Handled(-1)
            "KEY_DOWN_ARROW" -> HostCallResult.Handled(-2)
            "KEY_LEFT_ARROW" -> HostCallResult.Handled(-3)
            "KEY_RIGHT_ARROW" -> HostCallResult.Handled(-4)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/lcdui/game/GameCanvas" -> when (name) {
            "UP_PRESSED" -> HostCallResult.Handled(0x0002)
            "LEFT_PRESSED" -> HostCallResult.Handled(0x0004)
            "RIGHT_PRESSED" -> HostCallResult.Handled(0x0020)
            "DOWN_PRESSED" -> HostCallResult.Handled(0x0040)
            "FIRE_PRESSED" -> HostCallResult.Handled(0x0100)
            "GAME_A_PRESSED" -> HostCallResult.Handled(0x0200)
            "GAME_B_PRESSED" -> HostCallResult.Handled(0x0400)
            "GAME_C_PRESSED" -> HostCallResult.Handled(0x0800)
            "GAME_D_PRESSED" -> HostCallResult.Handled(0x1000)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/lcdui/Graphics" -> when (name) {
            "HCENTER" -> HostCallResult.Handled(1)
            "VCENTER" -> HostCallResult.Handled(2)
            "LEFT" -> HostCallResult.Handled(4)
            "RIGHT" -> HostCallResult.Handled(8)
            "TOP" -> HostCallResult.Handled(16)
            "BOTTOM" -> HostCallResult.Handled(32)
            "BASELINE" -> HostCallResult.Handled(64)
            "SOLID" -> HostCallResult.Handled(0)
            "DOTTED" -> HostCallResult.Handled(1)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/lcdui/Font" -> when (name) {
            "FACE_SYSTEM" -> HostCallResult.Handled(0)
            "FACE_MONOSPACE" -> HostCallResult.Handled(32)
            "FACE_PROPORTIONAL" -> HostCallResult.Handled(64)
            "STYLE_PLAIN" -> HostCallResult.Handled(0)
            "STYLE_BOLD" -> HostCallResult.Handled(1)
            "STYLE_ITALIC" -> HostCallResult.Handled(2)
            "STYLE_UNDERLINED" -> HostCallResult.Handled(4)
            "SIZE_MEDIUM" -> HostCallResult.Handled(0)
            "SIZE_SMALL" -> HostCallResult.Handled(8)
            "SIZE_LARGE" -> HostCallResult.Handled(16)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/lcdui/Command" -> when (name) {
            "SCREEN" -> HostCallResult.Handled(1)
            "BACK" -> HostCallResult.Handled(2)
            "CANCEL" -> HostCallResult.Handled(3)
            "OK" -> HostCallResult.Handled(4)
            "HELP" -> HostCallResult.Handled(5)
            "STOP" -> HostCallResult.Handled(6)
            "EXIT" -> HostCallResult.Handled(7)
            "ITEM" -> HostCallResult.Handled(8)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/lcdui/game/Sprite" -> when (name) {
            "TRANS_NONE" -> HostCallResult.Handled(0)
            "TRANS_MIRROR_ROT180" -> HostCallResult.Handled(1)
            "TRANS_MIRROR" -> HostCallResult.Handled(2)
            "TRANS_ROT180" -> HostCallResult.Handled(3)
            "TRANS_MIRROR_ROT270" -> HostCallResult.Handled(4)
            "TRANS_ROT90" -> HostCallResult.Handled(5)
            "TRANS_ROT270" -> HostCallResult.Handled(6)
            "TRANS_MIRROR_ROT90" -> HostCallResult.Handled(7)
            else -> HostCallResult.NotHandled
        }
        owner == "java/lang/Integer" -> when (name) {
            "MAX_VALUE" -> HostCallResult.Handled(Int.MAX_VALUE)
            "MIN_VALUE" -> HostCallResult.Handled(Int.MIN_VALUE)
            else -> HostCallResult.NotHandled
        }
        owner == "java/lang/Long" -> when (name) {
            "MAX_VALUE" -> HostCallResult.Handled(Long.MAX_VALUE)
            "MIN_VALUE" -> HostCallResult.Handled(Long.MIN_VALUE)
            else -> HostCallResult.NotHandled
        }
        owner == "java/lang/Math" -> when (name) {
            "PI" -> HostCallResult.Handled(Math.PI)
            "E" -> HostCallResult.Handled(Math.E)
            else -> HostCallResult.NotHandled
        }
        else -> HostCallResult.NotHandled
    }

    override fun invokeHostMethod(
        owner: String,
        name: String,
        descriptor: String,
        receiver: Any?,
        args: Array<Any?>,
        isStatic: Boolean,
        isSpecial: Boolean
    ): HostCallResult {
        val cldcRes = cldc.handle(owner, name, descriptor, receiver, args, isStatic)
        if (cldcRes is HostCallResult.Handled) return cldcRes

        return when (owner) {
            "javax/microedition/midlet/MIDlet" -> handleMidlet(name, args)
            "javax/microedition/lcdui/Display" -> handleDisplay(name, args)
            "javax/microedition/lcdui/Displayable", "javax/microedition/lcdui/Screen" -> handleDisplayable(name, receiver, args)
            "javax/microedition/lcdui/Canvas", "com/nokia/mid/ui/FullCanvas" -> handleCanvas(name, receiver, args)
            "javax/microedition/lcdui/game/GameCanvas" -> handleGameCanvas(name, receiver, args)
            "javax/microedition/lcdui/Graphics", "com/nokia/mid/ui/DirectGraphics" -> handleGraphics(name, descriptor, receiver, args)
            "javax/microedition/lcdui/Image" -> handleImage(name, descriptor, receiver, args, isStatic)
            "javax/microedition/lcdui/Font" -> handleFont(name, descriptor, receiver, args, isStatic)
            "javax/microedition/lcdui/Command" -> handleCommand(name, receiver, args)
            "javax/microedition/lcdui/Form",
            "javax/microedition/lcdui/List",
            "javax/microedition/lcdui/TextBox",
            "javax/microedition/lcdui/Alert",
            "javax/microedition/lcdui/StringItem",
            "javax/microedition/lcdui/ImageItem",
            "javax/microedition/lcdui/TextField",
            "javax/microedition/lcdui/Gauge",
            "javax/microedition/lcdui/Ticker" -> handleLcduiWidgets(owner, name, receiver, args)
            "javax/microedition/rms/RecordStore" -> handleRecordStore(name, descriptor, receiver, args, isStatic)
            "javax/microedition/io/Connector" -> handleConnector(name, args)
            "javax/microedition/io/file/FileConnection",
            "javax/microedition/io/file/FileSystemRegistry" -> handleFileConnection(name, args)
            "javax/microedition/io/HttpConnection",
            "javax/microedition/io/ContentConnection",
            "javax/microedition/io/StreamConnection",
            "javax/microedition/io/InputConnection",
            "javax/microedition/io/Connection" -> handleHttpConnection(name, receiver, args)
            "javax/microedition/media/Manager" -> handleMediaManager(name, args)
            "javax/microedition/media/Player" -> HostCallResult.Handled(if (name == "getState") 300 else null)
            "com/nokia/mid/ui/DeviceControl" -> handleDeviceControl(name, args)
            "com/nokia/mid/ui/DirectUtils" -> handleDirectUtils(name, args)
            else -> HostCallResult.NotHandled
        }
    }

    override fun onUnsupportedCall(owner: String, name: String, descriptor: String) {
        if (unsupportedCalls.size < 20) {
            unsupportedCalls.add("$owner.$name$descriptor")
        }
    }

    private fun handleMidlet(name: String, args: Array<Any?>): HostCallResult = when (name) {
        "<init>", "notifyPaused", "resumeRequest" -> HostCallResult.Handled(null)
        "getAppProperty" -> HostCallResult.Handled(loader.manifestProps[JvmConvert.asString(args.getOrNull(0))])
        "notifyDestroyed" -> { onDestroyRequested(); throw JvmMidletDestroyedException() }
        "platformRequest" -> {
            val url = JvmConvert.asString(args.getOrNull(0)).lowercase(Locale.ROOT)
            val reqToken = when {
                url.startsWith("http://") || url.startsWith("https://") -> "internet"
                url.startsWith("file://") -> "file_access"
                url.startsWith("tel:") -> "phone"
                url.startsWith("sms:") || url.startsWith("smsto:") -> "sms"
                else -> ""
            }
            val status = if (reqToken.isNotEmpty()) onCheckPermission(reqToken) else 0
            val granted = status == 1
            if (status == -1 && reqToken.isNotEmpty()) {
                onRequestPermission(reqToken) { /* prompt user only if declared in manifest */ }
            }
            HostCallResult.Handled(if (granted) 1 else 0)
        }
        "checkPermission" -> HostCallResult.Handled(onCheckPermission(JvmConvert.asString(args.getOrNull(0))))
        else -> HostCallResult.NotHandled
    }

    private fun handleDisplay(name: String, args: Array<Any?>): HostCallResult = when (name) {
        "getDisplay" -> {
            val d = currentDisplayObj ?: JvmObject("javax/microedition/lcdui/Display").also { currentDisplayObj = it }
            HostCallResult.Handled(d)
        }
        "setCurrent" -> {
            val target = (if (args.size >= 2) args[1] else args.getOrNull(0)) as? JvmObject
            currentDisplayable = target
            onSetCurrent(target)
            onRepaint()
            HostCallResult.Handled(null)
        }
        "getCurrent" -> HostCallResult.Handled(currentDisplayable)
        "vibrate" -> {
            val ms = JvmConvert.toInt(args.getOrNull(0)).toLong().coerceAtLeast(0L)
            if (ms > 0L) onVibrate(ms)
            HostCallResult.Handled(1)
        }
        "flashBacklight" -> HostCallResult.Handled(1)
        "isColor" -> HostCallResult.Handled(1)
        "numColors" -> HostCallResult.Handled(65536)
        "numAlphaLevels" -> HostCallResult.Handled(256)
        "getBestImageWidth", "getBestImageHeight" -> HostCallResult.Handled(24)
        "callSerially" -> {
            val r = args.getOrNull(0) as? JvmObject
            if (r != null) onThreadStart?.invoke(JvmObject("java/lang/Thread").also { it.fields["__target__"] = r })
            HostCallResult.Handled(null)
        }
        else -> HostCallResult.NotHandled
    }

    private fun handleDisplayable(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject
        return when (name) {
            "<init>" -> HostCallResult.Handled(null)
            "getWidth" -> HostCallResult.Handled(screenWidth())
            "getHeight" -> HostCallResult.Handled(screenHeight())
            "isShown" -> HostCallResult.Handled(if (obj === currentDisplayable) 1 else 0)
            "setTitle" -> { obj?.fields?.set("__title__", JvmConvert.asString(args[0])); HostCallResult.Handled(null) }
            "getTitle" -> HostCallResult.Handled(obj?.fields?.get("__title__") as? String)
            "addCommand" -> {
                val cmdObj = args.getOrNull(0) as? JvmObject
                if (obj != null && cmdObj != null) {
                    val cmd = cmdObj.nativeData as? MidpCommand
                        ?: MidpCommand(cmdObj, "OK", 4, 1)
                    val list = displayableCommands.getOrPut(obj) { mutableListOf() }
                    if (list.none { it.obj === cmdObj }) list.add(cmd)
                }
                HostCallResult.Handled(null)
            }
            "removeCommand" -> {
                val cmdObj = args.getOrNull(0) as? JvmObject
                if (obj != null && cmdObj != null) {
                    displayableCommands[obj]?.removeAll { it.obj === cmdObj }
                }
                HostCallResult.Handled(null)
            }
            "setCommandListener" -> {
                val l = args.getOrNull(0) as? JvmObject
                if (obj != null) {
                    if (l != null) displayableListeners[obj] = l else displayableListeners.remove(obj)
                }
                HostCallResult.Handled(null)
            }
            "setTicker", "getTicker" -> HostCallResult.Handled(null)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleCanvas(name: String, receiver: Any?, args: Array<Any?>): HostCallResult = when (name) {
        "<init>" -> HostCallResult.Handled(null)
        "repaint", "serviceRepaints" -> {
            onCooperativeProgress()
            onRepaint()
            HostCallResult.Handled(null)
        }
        "setFullScreenMode" -> HostCallResult.Handled(null)
        "hasPointerEvents", "hasPointerMotionEvents" -> HostCallResult.Handled(0)
        "hasRepeatEvents" -> HostCallResult.Handled(1)
        "isDoubleBuffered" -> HostCallResult.Handled(1)
        "getGameAction" -> HostCallResult.Handled(MidpKeyMap.keyCodeToGameAction(JvmConvert.toInt(args[0])))
        "getKeyCode" -> HostCallResult.Handled(MidpKeyMap.gameActionToKeyCode(JvmConvert.toInt(args[0])))
        "getKeyName" -> HostCallResult.Handled(MidpKeyMap.keyName(JvmConvert.toInt(args[0])))
        "showNotify", "hideNotify", "keyPressed", "keyReleased", "keyRepeated", "sizeChanged" -> HostCallResult.Handled(null)
        else -> handleDisplayable(name, receiver, args)
    }

    private fun handleGameCanvas(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject
        return when (name) {
            "<init>" -> {
                if (obj != null) {
                    obj.nativeData = MidpImage.createMutable(screenWidth(), screenHeight())
                }
                HostCallResult.Handled(null)
            }
            "getGraphics" -> {
                val img = (obj?.nativeData as? MidpImage)
                    ?: MidpImage.createMutable(screenWidth(), screenHeight()).also { obj?.nativeData = it }
                HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Graphics", nativeData = img.createGraphics()))
            }
            "flushGraphics" -> {
                onCooperativeProgress()
                val img = obj?.nativeData as? MidpImage
                if (img != null) onFlushGraphics(img)
                HostCallResult.Handled(null)
            }
            "paint" -> {
                val img = obj?.nativeData as? MidpImage
                val g = (args.getOrNull(0) as? JvmObject)?.nativeData as? MidpGraphics
                if (img != null && g != null) {
                    g.drawImage(img, 0, 0, 20)
                }
                HostCallResult.Handled(null)
            }
            "getKeyStates" -> HostCallResult.Handled(keyStatesProvider())
            else -> handleCanvas(name, receiver, args)
        }
    }

    private fun handleGraphics(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val g = (receiver as? JvmObject)?.nativeData as? MidpGraphics ?: return HostCallResult.Handled(0)
        return when (name) {
            "setColor" -> {
                if (args.size >= 3) g.setColor(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]))
                else g.setColor(JvmConvert.toInt(args[0]))
                HostCallResult.Handled(null)
            }
            "setARGBColor" -> { g.setArgbColor(JvmConvert.toInt(args[0])); HostCallResult.Handled(null) }
            "getColor" -> HostCallResult.Handled(g.colorArgb and 0x00FFFFFF)
            "getRedComponent" -> HostCallResult.Handled((g.colorArgb shr 16) and 0xFF)
            "getGreenComponent" -> HostCallResult.Handled((g.colorArgb shr 8) and 0xFF)
            "getBlueComponent" -> HostCallResult.Handled(g.colorArgb and 0xFF)
            "setGrayScale" -> { val v = JvmConvert.toInt(args[0]).coerceIn(0, 255); g.setColor(v, v, v); HostCallResult.Handled(null) }
            "fillRect" -> { g.fillRect(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3])); HostCallResult.Handled(null) }
            "drawRect" -> { g.drawRect(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3])); HostCallResult.Handled(null) }
            "fillRoundRect" -> { g.fillRoundRect(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5])); HostCallResult.Handled(null) }
            "drawRoundRect" -> { g.drawRoundRect(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5])); HostCallResult.Handled(null) }
            "drawLine" -> { g.drawLine(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3])); HostCallResult.Handled(null) }
            "fillArc" -> { g.fillArc(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5])); HostCallResult.Handled(null) }
            "drawArc" -> { g.drawArc(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5])); HostCallResult.Handled(null) }
            "fillTriangle" -> { g.fillTriangle(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5])); HostCallResult.Handled(null) }
            "drawString" -> { g.drawString(JvmConvert.asString(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3])); HostCallResult.Handled(null) }
            "drawSubstring" -> {
                val s = JvmConvert.asString(args[0])
                val off = JvmConvert.toInt(args[1]).coerceIn(0, s.length)
                val len = JvmConvert.toInt(args[2]).coerceIn(0, s.length - off)
                g.drawString(s.substring(off, off + len), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5]))
                HostCallResult.Handled(null)
            }
            "drawChar" -> { g.drawString(JvmConvert.toInt(args[0]).toChar().toString(), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3])); HostCallResult.Handled(null) }
            "drawChars" -> {
                val arr = args[0] as CharArray
                val off = JvmConvert.toInt(args[1]).coerceIn(0, arr.size)
                val len = JvmConvert.toInt(args[2]).coerceIn(0, arr.size - off)
                g.drawString(String(arr, off, len), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5]))
                HostCallResult.Handled(null)
            }
            "drawImage" -> {
                val img = (args[0] as? JvmObject)?.nativeData as? MidpImage
                if (img != null) {
                    val anchor = if (args.size >= 4) JvmConvert.toInt(args[3]) else 20
                    g.drawImage(img, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), anchor)
                }
                HostCallResult.Handled(null)
            }
            "drawRegion" -> {
                val img = (args[0] as? JvmObject)?.nativeData as? MidpImage
                if (img != null) {
                    g.drawRegion(
                        img,
                        JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]),
                        JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]),
                        JvmConvert.toInt(args[5]),
                        JvmConvert.toInt(args[6]), JvmConvert.toInt(args[7]),
                        JvmConvert.toInt(args[8])
                    )
                }
                HostCallResult.Handled(null)
            }
            "drawRGB" -> {
                val rgb = args[0] as? IntArray
                if (rgb != null) {
                    g.drawRgb(
                        rgb, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]),
                        JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]),
                        JvmConvert.toInt(args[5]), JvmConvert.toInt(args[6]),
                        JvmConvert.toInt(args[7]) != 0
                    )
                }
                HostCallResult.Handled(null)
            }
            "copyArea" -> {
                g.copyArea(
                    JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]),
                    JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]),
                    JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5]),
                    JvmConvert.toInt(args[6])
                )
                HostCallResult.Handled(null)
            }
            "setClip" -> { g.setClip(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3])); HostCallResult.Handled(null) }
            "clipRect" -> { g.clipRect(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3])); HostCallResult.Handled(null) }
            "getClipX" -> HostCallResult.Handled(g.getClipX())
            "getClipY" -> HostCallResult.Handled(g.getClipY())
            "getClipWidth" -> HostCallResult.Handled(g.getClipWidth())
            "getClipHeight" -> HostCallResult.Handled(g.getClipHeight())
            "translate" -> { g.translate(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1])); HostCallResult.Handled(null) }
            "getTranslateX" -> HostCallResult.Handled(g.translateX)
            "getTranslateY" -> HostCallResult.Handled(g.translateY)
            "setFont" -> {
                val f = (args[0] as? JvmObject)?.nativeData as? MidpFont ?: MidpFont()
                g.font = f
                HostCallResult.Handled(null)
            }
            "getFont" -> HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Font", nativeData = g.font))
            "setStrokeStyle" -> { g.strokeStyle = JvmConvert.toInt(args[0]); HostCallResult.Handled(null) }
            "getStrokeStyle" -> HostCallResult.Handled(g.strokeStyle)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleImage(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult {
        if (isStatic && name == "createImage") {
            val img = when {
                desc == "(Ljava/lang/String;)Ljavax/microedition/lcdui/Image;" -> {
                    val path = JvmConvert.asString(args[0])
                    loader.getResource(path)?.let { MidpImage.fromBytes(it) } ?: MidpImage.createMutable(16, 16)
                }
                desc == "(Ljava/io/InputStream;)Ljavax/microedition/lcdui/Image;" -> {
                    val stream = (args.getOrNull(0) as? JvmObject)?.nativeData as? java.io.InputStream
                    val bytes = runCatching { stream?.readBytes() }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) MidpImage.fromBytes(bytes) ?: MidpImage.createMutable(16, 16)
                    else MidpImage.createMutable(16, 16)
                }
                desc == "(II)Ljavax/microedition/lcdui/Image;" ->
                    MidpImage.createMutable(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]))
                desc == "([BII)Ljavax/microedition/lcdui/Image;" -> {
                    val b = args[0] as ByteArray
                    MidpImage.fromBytes(b, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2])) ?: MidpImage.createMutable(1, 1)
                }
                desc.startsWith("(Ljavax/microedition/lcdui/Image;") -> {
                    val src = (args[0] as? JvmObject)?.nativeData as? MidpImage
                    if (src != null) {
                        val bmp = if (args.size >= 6) MidpImage.transformBitmap(src.bitmap, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5]))
                        else src.bitmap
                        MidpImage(bmp, mutable = false)
                    } else MidpImage.createMutable(1, 1)
                }
                else -> MidpImage.createMutable(16, 16)
            }
            return HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Image", nativeData = img))
        }
        if (isStatic && name == "createRGBImage") {
            val img = MidpImage.createFromRgb(args[0] as IntArray, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), JvmConvert.toInt(args[3]) != 0)
            return HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Image", nativeData = img))
        }
        val img = (receiver as? JvmObject)?.nativeData as? MidpImage ?: return HostCallResult.Handled(0)
        return when (name) {
            "getWidth" -> HostCallResult.Handled(img.width)
            "getHeight" -> HostCallResult.Handled(img.height)
            "isMutable" -> HostCallResult.Handled(if (img.mutable) 1 else 0)
            "getGraphics" -> HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Graphics", nativeData = img.createGraphics()))
            "getRGB" -> {
                val out = args[0] as IntArray
                img.bitmap.getPixels(
                    out, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]),
                    JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]),
                    JvmConvert.toInt(args[5]), JvmConvert.toInt(args[6])
                )
                HostCallResult.Handled(null)
            }
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleFont(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult {
        if (isStatic && name == "getDefaultFont") {
            return HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Font", nativeData = MidpFont()))
        }
        if (isStatic && name == "getFont") {
            val f = if (args.size >= 3) MidpFont(JvmConvert.toInt(args[0]), JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2])) else MidpFont()
            return HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Font", nativeData = f))
        }
        val f = (receiver as? JvmObject)?.nativeData as? MidpFont ?: MidpFont()
        return when (name) {
            "getHeight" -> HostCallResult.Handled(f.height())
            "getBaselinePosition" -> HostCallResult.Handled(f.baseline())
            "stringWidth" -> HostCallResult.Handled(f.stringWidth(JvmConvert.asString(args[0])))
            "substringWidth" -> {
                val s = JvmConvert.asString(args[0])
                val off = JvmConvert.toInt(args[1]).coerceIn(0, s.length)
                val len = JvmConvert.toInt(args[2]).coerceIn(0, s.length - off)
                HostCallResult.Handled(f.stringWidth(s.substring(off, off + len)))
            }
            "charWidth" -> HostCallResult.Handled(f.stringWidth(JvmConvert.toInt(args[0]).toChar().toString()))
            "isBold" -> HostCallResult.Handled(if ((f.style and 1) != 0) 1 else 0)
            "isItalic" -> HostCallResult.Handled(if ((f.style and 2) != 0) 1 else 0)
            "isPlain" -> HostCallResult.Handled(if (f.style == 0) 1 else 0)
            "getFace" -> HostCallResult.Handled(f.face)
            "getStyle" -> HostCallResult.Handled(f.style)
            "getSize" -> HostCallResult.Handled(f.size)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleCommand(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        return when (name) {
            "<init>" -> {
                val label = JvmConvert.asString(args.getOrNull(0))
                val type = if (args.size >= 3) JvmConvert.toInt(args[args.size - 2]) else 1
                val priority = if (args.size >= 2) JvmConvert.toInt(args[args.size - 1]) else 1
                obj.nativeData = MidpCommand(obj, label, type, priority)
                HostCallResult.Handled(null)
            }
            "getLabel" -> HostCallResult.Handled((obj.nativeData as? MidpCommand)?.label ?: "")
            "getCommandType" -> HostCallResult.Handled((obj.nativeData as? MidpCommand)?.type ?: 1)
            "getPriority" -> HostCallResult.Handled((obj.nativeData as? MidpCommand)?.priority ?: 1)
            else -> HostCallResult.NotHandled
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handleLcduiWidgets(owner: String, name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        return when (name) {
            "<init>" -> {
                if (args.isNotEmpty() && args[0] is String) obj.fields["__title__"] = args[0]
                if (owner == "javax/microedition/lcdui/Form") obj.fields["__items__"] = mutableListOf<String>()
                if (owner == "javax/microedition/lcdui/List") obj.fields["__items__"] = mutableListOf<String>()
                if (owner == "javax/microedition/lcdui/Alert" && args.size >= 2) obj.fields["__text__"] = JvmConvert.asString(args[1])
                if (owner == "javax/microedition/lcdui/TextBox" && args.size >= 2) obj.fields["__text__"] = JvmConvert.asString(args[1])
                if (owner == "javax/microedition/lcdui/StringItem" && args.size >= 2) obj.fields["__text__"] = JvmConvert.asString(args[1])
                HostCallResult.Handled(null)
            }
            "append" -> {
                val list = (obj.fields["__items__"] as? MutableList<String>) ?: mutableListOf<String>().also { obj.fields["__items__"] = it }
                val text = when (val item = args.getOrNull(0)) {
                    is String -> item
                    is JvmObject -> (item.fields["__text__"] as? String) ?: (item.fields["__title__"] as? String) ?: ""
                    else -> ""
                }
                list.add(text)
                HostCallResult.Handled(list.lastIndex)
            }
            "getSelectedIndex" -> HostCallResult.Handled(obj.getInt("__selected__", 0))
            "setSelectedIndex" -> { obj.fields["__selected__"] = JvmConvert.toInt(args[0]); HostCallResult.Handled(null) }
            "getString" -> HostCallResult.Handled(if (args.isEmpty()) obj.fields["__text__"] as? String ?: "" else (obj.fields["__items__"] as? List<String>)?.getOrNull(JvmConvert.toInt(args[0])) ?: "")
            "setString" -> { obj.fields["__text__"] = JvmConvert.asString(args[0]); HostCallResult.Handled(null) }
            "size" -> HostCallResult.Handled((obj.fields["__items__"] as? List<*>)?.size ?: 0)
            "deleteAll" -> { (obj.fields["__items__"] as? MutableList<*>)?.clear(); HostCallResult.Handled(null) }
            "setTimeout", "setFitPolicy", "setSelectCommand", "setItemStateListener" -> HostCallResult.Handled(null)
            else -> handleDisplayable(name, receiver, args)
        }
    }

    private fun handleRecordStore(name: String, desc: String, receiver: Any?, args: Array<Any?>, isStatic: Boolean): HostCallResult {
        if (isStatic && name == "openRecordStore") {
            val rsName = JvmConvert.asString(args[0])
            val map = rmsStores.getOrPut(rsName) { onLoadRms(rsName) }
            return HostCallResult.Handled(JvmObject("javax/microedition/rms/RecordStore", nativeData = rsName to map))
        }
        if (isStatic && name == "deleteRecordStore") {
            val rsName = JvmConvert.asString(args[0])
            rmsStores.remove(rsName)
            onSaveRms(rsName, emptyMap())
            return HostCallResult.Handled(null)
        }
        if (isStatic && name == "listRecordStores") {
            return HostCallResult.Handled(rmsStores.keys.toTypedArray())
        }
        @Suppress("UNCHECKED_CAST")
        val pair = (receiver as? JvmObject)?.nativeData as? Pair<String, MutableMap<Int, ByteArray>>
            ?: return HostCallResult.Handled(null)
        val (rsName, map) = pair
        return when (name) {
            "closeRecordStore" -> { onSaveRms(rsName, map); HostCallResult.Handled(null) }
            "getNumRecords" -> HostCallResult.Handled(map.size)
            "getNextRecordID" -> HostCallResult.Handled((map.keys.maxOrNull() ?: 0) + 1)
            "getRecordSize" -> HostCallResult.Handled(map[JvmConvert.toInt(args[0])]?.size ?: 0)
            "addRecord" -> {
                val src = args[0] as ByteArray
                val off = JvmConvert.toInt(args[1])
                val len = JvmConvert.toInt(args[2])
                val id = (map.keys.maxOrNull() ?: 0) + 1
                map[id] = src.copyOfRange(off, (off + len).coerceAtMost(src.size))
                onSaveRms(rsName, map)
                HostCallResult.Handled(id)
            }
            "setRecord" -> {
                val id = JvmConvert.toInt(args[0])
                val src = args[1] as ByteArray
                val off = JvmConvert.toInt(args[2])
                val len = JvmConvert.toInt(args[3])
                map[id] = src.copyOfRange(off, (off + len).coerceAtMost(src.size))
                onSaveRms(rsName, map)
                HostCallResult.Handled(null)
            }
            "getRecord" -> {
                val data = map[JvmConvert.toInt(args[0])] ?: ByteArray(0)
                if (args.size >= 3 && args[1] is ByteArray) {
                    val dst = args[1] as ByteArray
                    val off = JvmConvert.toInt(args[2])
                    data.copyInto(dst, off, 0, minOf(data.size, dst.size - off))
                    HostCallResult.Handled(data.size)
                } else HostCallResult.Handled(data.copyOf())
            }
            "deleteRecord" -> { map.remove(JvmConvert.toInt(args[0])); onSaveRms(rsName, map); HostCallResult.Handled(null) }
            "getSizeAvailable" -> HostCallResult.Handled(1024 * 1024)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleMediaManager(name: String, args: Array<Any?>): HostCallResult = when (name) {
        "playTone" -> {
            val status = onCheckPermission("media")
            if (status == 1) {
                val note = JvmConvert.toInt(args.getOrNull(0))
                val duration = JvmConvert.toInt(args.getOrNull(1)).coerceIn(20, 400)
                val freq = 440.0 * 2.0.pow((note - 69) / 12.0)
                onBeep(freq, duration)
            } else if (status == -1) {
                onRequestPermission("media") { granted ->
                    if (granted) {
                        val note = JvmConvert.toInt(args.getOrNull(0))
                        val duration = JvmConvert.toInt(args.getOrNull(1)).coerceIn(20, 400)
                        val freq = 440.0 * 2.0.pow((note - 69) / 12.0)
                        onBeep(freq, duration)
                    }
                }
            }
            HostCallResult.Handled(null)
        }
        "createPlayer" -> {
            val locator = JvmConvert.asString(args.getOrNull(0)).lowercase(Locale.ROOT)
            val reqToken = when {
                locator.startsWith("capture://video") || locator.startsWith("capture://image") -> "camera"
                locator.startsWith("capture://audio") -> "microphone"
                locator.startsWith("http://") || locator.startsWith("https://") -> "internet"
                locator.startsWith("file://") -> "file_access"
                else -> "media"
            }
            val status = onCheckPermission(reqToken)
            if (status == 1) {
                HostCallResult.Handled(JvmObject("javax/microedition/media/Player"))
            } else {
                if (status == -1) {
                    onRequestPermission(reqToken) { /* user decides for next call */ }
                }
                throw securityException("Media permission denied: $reqToken")
            }
        }
        else -> HostCallResult.NotHandled
    }

    private fun handleDeviceControl(name: String, args: Array<Any?>): HostCallResult = when (name) {
        "startVibra" -> { onVibrate(JvmConvert.toLong(args.getOrNull(1)).coerceIn(20L, 400L)); HostCallResult.Handled(null) }
        "stopVibra", "setLights", "flashLights" -> HostCallResult.Handled(null)
        else -> HostCallResult.NotHandled
    }

    private fun handleDirectUtils(name: String, args: Array<Any?>): HostCallResult = when (name) {
        "getDirectGraphics" -> HostCallResult.Handled(args.getOrNull(0))
        "createImage" -> {
            val w = JvmConvert.toInt(args[0])
            val h = JvmConvert.toInt(args[1])
            val argb = JvmConvert.toInt(args[2])
            val img = MidpImage.createMutable(w, h)
            img.bitmap.eraseColor(argb)
            HostCallResult.Handled(JvmObject("javax/microedition/lcdui/Image", nativeData = img))
        }
        else -> HostCallResult.NotHandled
    }

    private fun securityException(message: String): JvmThrowable =
        JvmThrowable(JvmObject("java/lang/SecurityException").also { it.fields["detailMessage"] = message })

    private fun handleConnector(name: String, args: Array<Any?>): HostCallResult {
        val rawUrl = JvmConvert.asString(args.getOrNull(0)).trim()
        val lower = rawUrl.lowercase(Locale.ROOT)
        val isHttp = lower.startsWith("https://") || lower.startsWith("http://")
        val isSocket = lower.startsWith("socket://") || lower.startsWith("ssl://") || lower.startsWith("datagram://")
        val isFile = lower.startsWith("file://")
        if (isFile) {
            val status = onCheckPermission("file_access")
            if (status != 1) {
                if (status == -1) onRequestPermission("file_access") { /* prompt only when declared */ }
                throw securityException("File access permission denied")
            }
            val normPath = lower.removePrefix("file://")
            if (
                normPath.contains("..") ||
                normPath.startsWith("/etc/") ||
                normPath.startsWith("/data/") ||
                normPath.startsWith("/proc/") ||
                normPath.startsWith("/sys/")
            ) {
                throw securityException("Sandboxed file access denied")
            }
            throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = "Sandboxed file read/write not mounted" })
        }
        if (isHttp || isSocket) {
            val status = onCheckPermission("internet")
            if (status != 1) {
                if (status == -1) onRequestPermission("internet") { /* prompt only when declared */ }
                throw securityException("Network permission denied")
            }
            if (!isHttp) {
                throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = "Unsupported socket transport: $rawUrl" })
            }
            val session = MidpHttpSession(rawUrl)
            return when (name) {
                "open" -> HostCallResult.Handled(JvmObject("javax/microedition/io/HttpConnection", nativeData = session))
                "openInputStream" -> HostCallResult.Handled(JvmObject("java/io/ByteArrayInputStream", nativeData = session.openStream()))
                "openDataInputStream" -> HostCallResult.Handled(JvmObject("java/io/DataInputStream", nativeData = java.io.DataInputStream(session.openStream())))
                else -> HostCallResult.NotHandled
            }
        }
        throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = "Unsupported protocol: $rawUrl" })
    }

    private fun handleFileConnection(name: String, args: Array<Any?>): HostCallResult {
        val status = onCheckPermission("file_access")
        if (status != 1) {
            if (status == -1) onRequestPermission("file_access") { /* prompt only when declared */ }
            throw securityException("FileConnection permission denied")
        }
        return when (name) {
            "exists", "isDirectory", "canRead", "canWrite" -> HostCallResult.Handled(0)
            "fileSize" -> HostCallResult.Handled(-1L)
            "close" -> HostCallResult.Handled(null)
            else -> throw securityException("Sandboxed FileConnection access denied")
        }
    }

    private fun handleHttpConnection(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val session = (receiver as? JvmObject)?.nativeData as? MidpHttpSession ?: return HostCallResult.Handled(null)
        return when (name) {
            "setRequestMethod" -> { session.method = JvmConvert.asString(args.getOrNull(0)); HostCallResult.Handled(null) }
            "setRequestProperty" -> {
                session.headers[JvmConvert.asString(args.getOrNull(0))] = JvmConvert.asString(args.getOrNull(1))
                HostCallResult.Handled(null)
            }
            "getResponseCode" -> HostCallResult.Handled(session.execute().code)
            "getLength" -> HostCallResult.Handled(session.execute().bytes.size.toLong())
            "getType" -> HostCallResult.Handled(session.execute().contentType)
            "getEncoding" -> HostCallResult.Handled("UTF-8")
            "openInputStream" -> HostCallResult.Handled(JvmObject("java/io/ByteArrayInputStream", nativeData = session.openStream()))
            "openDataInputStream" -> HostCallResult.Handled(JvmObject("java/io/DataInputStream", nativeData = java.io.DataInputStream(session.openStream())))
            "close" -> { session.close(); HostCallResult.Handled(null) }
            else -> HostCallResult.NotHandled
        }
    }

    private class MidpHttpSession(val url: String) {
        var method: String = "GET"
        val headers = LinkedHashMap<String, String>()
        private var cached: HttpResult? = null

        data class HttpResult(val code: Int, val contentType: String, val bytes: ByteArray)

        fun execute(): HttpResult {
            cached?.let { return it }
            val reqBuilder = okhttp3.Request.Builder().url(url).method(method.uppercase(Locale.ROOT), null)
            headers.forEach { (k, v) -> reqBuilder.addHeader(k, v) }
            val result = sharedHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                val data = resp.body?.bytes() ?: ByteArray(0)
                val ct = resp.body?.contentType()?.toString() ?: "application/octet-stream"
                HttpResult(resp.code, ct, data)
            }
            cached = result
            return result
        }

        fun openStream(): java.io.InputStream = ByteArrayInputStream(execute().bytes)
        fun close() { cached = null }
    }

    companion object {
        private val sharedHttpClient: okhttp3.OkHttpClient by lazy {
            okhttp3.OkHttpClient.Builder()
                .followRedirects(true)
                .followSslRedirects(false)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}

object MidpKeyMap {
    fun keyCodeToGameAction(keyCode: Int): Int =
        com.example.nativeos.NokiaNativeBridge.jvmKeyToGameAction(keyCode)

    fun gameActionToKeyCode(action: Int): Int =
        com.example.nativeos.NokiaNativeBridge.jvmGameActionToKey(action)

    fun keyName(keyCode: Int): String =
        com.example.nativeos.NokiaNativeBridge.jvmKeyName(keyCode)
}
