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
    private val onCooperativeProgress: () -> Unit = {},
    private val virtualFs: MidpVirtualFileSystem? = null,
    private val isStillRunning: () -> Boolean = { true }
) : HostMethodHandler {

    private val connectionRegistry = MidpConnectionRegistry()

    fun closeAllConnections() {
        connectionRegistry.closeAll()
    }

    private fun ensurePerm(token: String): Boolean =
        MidpPermissionWaiter.ensurePermission(
            token = token,
            onCheckPermission = onCheckPermission,
            onRequestPermission = onRequestPermission,
            isStillRunning = isStillRunning
        )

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
    private val rmsMeta = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Long>>() // version to lastModified
    private val rmsEnumerations = java.util.concurrent.ConcurrentHashMap<String, MutableList<RecordEnumerationState>>()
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
        owner == "java/lang/Byte" -> when (name) {
            "MAX_VALUE" -> HostCallResult.Handled(Byte.MAX_VALUE.toInt())
            "MIN_VALUE" -> HostCallResult.Handled(Byte.MIN_VALUE.toInt())
            else -> HostCallResult.NotHandled
        }
        owner == "java/lang/Short" -> when (name) {
            "MAX_VALUE" -> HostCallResult.Handled(Short.MAX_VALUE.toInt())
            "MIN_VALUE" -> HostCallResult.Handled(Short.MIN_VALUE.toInt())
            else -> HostCallResult.NotHandled
        }
        owner == "java/lang/Float" -> when (name) {
            "MAX_VALUE" -> HostCallResult.Handled(Float.MAX_VALUE)
            "MIN_VALUE" -> HostCallResult.Handled(Float.MIN_VALUE)
            "NaN" -> HostCallResult.Handled(Float.NaN)
            "POSITIVE_INFINITY" -> HostCallResult.Handled(Float.POSITIVE_INFINITY)
            "NEGATIVE_INFINITY" -> HostCallResult.Handled(Float.NEGATIVE_INFINITY)
            else -> HostCallResult.NotHandled
        }
        owner == "java/lang/Double" -> when (name) {
            "MAX_VALUE" -> HostCallResult.Handled(Double.MAX_VALUE)
            "MIN_VALUE" -> HostCallResult.Handled(Double.MIN_VALUE)
            "NaN" -> HostCallResult.Handled(Double.NaN)
            "POSITIVE_INFINITY" -> HostCallResult.Handled(Double.POSITIVE_INFINITY)
            "NEGATIVE_INFINITY" -> HostCallResult.Handled(Double.NEGATIVE_INFINITY)
            else -> HostCallResult.NotHandled
        }
        owner == "java/util/Calendar" -> when (name) {
            "YEAR" -> HostCallResult.Handled(java.util.Calendar.YEAR)
            "MONTH" -> HostCallResult.Handled(java.util.Calendar.MONTH)
            "DATE", "DAY_OF_MONTH" -> HostCallResult.Handled(java.util.Calendar.DAY_OF_MONTH)
            "DAY_OF_WEEK" -> HostCallResult.Handled(java.util.Calendar.DAY_OF_WEEK)
            "HOUR" -> HostCallResult.Handled(java.util.Calendar.HOUR)
            "HOUR_OF_DAY" -> HostCallResult.Handled(java.util.Calendar.HOUR_OF_DAY)
            "MINUTE" -> HostCallResult.Handled(java.util.Calendar.MINUTE)
            "SECOND" -> HostCallResult.Handled(java.util.Calendar.SECOND)
            "MILLISECOND" -> HostCallResult.Handled(java.util.Calendar.MILLISECOND)
            "AM_PM" -> HostCallResult.Handled(java.util.Calendar.AM_PM)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/lcdui/Alert" && name == "FOREVER" -> HostCallResult.Handled(-2)
        owner == "javax/microedition/lcdui/Choice" -> when (name) {
            "EXCLUSIVE" -> HostCallResult.Handled(1)
            "MULTIPLE" -> HostCallResult.Handled(2)
            "IMPLICIT" -> HostCallResult.Handled(3)
            "POPUP" -> HostCallResult.Handled(4)
            "TEXT_WRAP_DEFAULT" -> HostCallResult.Handled(0)
            "TEXT_WRAP_ON" -> HostCallResult.Handled(1)
            "TEXT_WRAP_OFF" -> HostCallResult.Handled(2)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/lcdui/TextField" -> when (name) {
            "ANY" -> HostCallResult.Handled(0)
            "EMAILADDR" -> HostCallResult.Handled(1)
            "NUMERIC" -> HostCallResult.Handled(2)
            "PHONENUMBER" -> HostCallResult.Handled(3)
            "URL" -> HostCallResult.Handled(4)
            "DECIMAL" -> HostCallResult.Handled(5)
            "PASSWORD" -> HostCallResult.Handled(65536)
            else -> HostCallResult.NotHandled
        }
        owner == "javax/microedition/media/Player" -> when (name) {
            "CLOSED" -> HostCallResult.Handled(0)
            "UNREALIZED" -> HostCallResult.Handled(100)
            "REALIZED" -> HostCallResult.Handled(200)
            "PREFETCHED" -> HostCallResult.Handled(300)
            "STARTED" -> HostCallResult.Handled(400)
            "TIME_UNKNOWN" -> HostCallResult.Handled(-1L)
            else -> HostCallResult.NotHandled
        }
        owner == "com/nokia/mid/ui/DirectGraphics" -> when (name) {
            "FLIP_HORIZONTAL" -> HostCallResult.Handled(8192)
            "FLIP_VERTICAL" -> HostCallResult.Handled(16384)
            "ROTATE_90" -> HostCallResult.Handled(90)
            "ROTATE_180" -> HostCallResult.Handled(180)
            "ROTATE_270" -> HostCallResult.Handled(270)
            "TYPE_USHORT_4444_ARGB" -> HostCallResult.Handled(4444)
            "TYPE_USHORT_565_RGB" -> HostCallResult.Handled(565)
            "TYPE_INT_8888_ARGB" -> HostCallResult.Handled(8888)
            else -> HostCallResult.NotHandled
        }
        owner == "com/nokia/mid/sound/Sound" -> when (name) {
            "SOUND_PLAYING" -> HostCallResult.Handled(0)
            "SOUND_STOPPED" -> HostCallResult.Handled(1)
            "SOUND_UNINITIALIZED" -> HostCallResult.Handled(3)
            "FORMAT_TONE" -> HostCallResult.Handled(1)
            "FORMAT_WAV" -> HostCallResult.Handled(5)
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
            "javax/microedition/lcdui/game/Layer",
            "javax/microedition/lcdui/game/LayerManager",
            "javax/microedition/lcdui/game/Sprite",
            "javax/microedition/lcdui/game/TiledLayer" -> MidpGameApiHandler.handle(owner, name, descriptor, receiver, args)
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
            "javax/microedition/lcdui/ChoiceGroup",
            "javax/microedition/lcdui/DateField",
            "javax/microedition/lcdui/Spacer",
            "javax/microedition/lcdui/Ticker" -> handleLcduiWidgets(owner, name, receiver, args)
            "javax/microedition/rms/RecordStore" -> handleRecordStore(name, descriptor, receiver, args, isStatic)
            "javax/microedition/rms/RecordEnumeration" -> handleRecordEnumeration(name, receiver, args)
            "javax/microedition/io/Connector" -> handleConnector(name, args)
            "javax/microedition/io/file/FileSystemRegistry" -> handleFileSystemRegistry(name)
            "javax/microedition/io/file/FileConnection" -> handleFileConnection(name, receiver, args)
            "javax/microedition/io/SocketConnection",
            "javax/microedition/io/SecureConnection" -> handleSocketConnection(name, receiver, args)
            "javax/microedition/io/DatagramConnection" -> handleDatagramConnection(name, receiver, args)
            "javax/microedition/io/Datagram" -> handleDatagram(name, receiver, args)
            "javax/microedition/io/HttpConnection",
            "javax/microedition/io/ContentConnection",
            "javax/microedition/io/StreamConnection",
            "javax/microedition/io/OutputConnection",
            "javax/microedition/io/InputConnection",
            "javax/microedition/io/Connection" -> handleConnection(name, receiver, args)
            "javax/microedition/media/Manager" -> handleMediaManager(name, args)
            "javax/microedition/media/Player" -> handlePlayer(name, receiver, args)
            "javax/microedition/media/control/VolumeControl" -> handleVolumeControl(name, receiver, args)
            "com/nokia/mid/ui/DeviceControl" -> handleDeviceControl(name, args)
            "com/nokia/mid/ui/DirectUtils" -> handleDirectUtils(name, args)
            "com/nokia/mid/sound/Sound" -> handleNokiaSound(name, descriptor, receiver, args)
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
        "getColor" -> HostCallResult.Handled(when (JvmConvert.toInt(args.getOrNull(0))) {
            0 -> 0xFFFFFF // COLOR_BACKGROUND
            1 -> 0x000000 // COLOR_FOREGROUND
            2 -> 0x1565C0 // COLOR_HIGHLIGHTED_BACKGROUND
            3 -> 0xFFFFFF // COLOR_HIGHLIGHTED_FOREGROUND
            4 -> 0xCCCCCC // COLOR_BORDER
            5 -> 0x1565C0 // COLOR_HIGHLIGHTED_BORDER
            else -> 0x000000
        })
        "getBorderStyle" -> HostCallResult.Handled(0)
        "setCurrentItem" -> {
            onRepaint()
            HostCallResult.Handled(null)
        }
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
                    if (args.size >= 5) {
                        val manip = JvmConvert.toInt(args[4])
                        val transform = nokiaManipulationToMidpTransform(manip)
                        g.drawRegion(img, 0, 0, img.width, img.height, transform, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), anchor)
                    } else {
                        g.drawImage(img, JvmConvert.toInt(args[1]), JvmConvert.toInt(args[2]), anchor)
                    }
                }
                HostCallResult.Handled(null)
            }
            "fillPolygon" -> {
                val xs = args.getOrNull(0) as? IntArray
                val ys = args.getOrNull(2) as? IntArray
                if (xs != null && ys != null) {
                    g.fillPolygon(xs, JvmConvert.toInt(args[1]), ys, JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5]))
                }
                HostCallResult.Handled(null)
            }
            "drawPolygon" -> {
                val xs = args.getOrNull(0) as? IntArray
                val ys = args.getOrNull(2) as? IntArray
                if (xs != null && ys != null) {
                    g.drawPolygon(xs, JvmConvert.toInt(args[1]), ys, JvmConvert.toInt(args[3]), JvmConvert.toInt(args[4]), JvmConvert.toInt(args[5]))
                }
                HostCallResult.Handled(null)
            }
            "drawPixels" -> {
                val off = JvmConvert.toInt(args.getOrNull(2))
                val scan = JvmConvert.toInt(args.getOrNull(3))
                val x = JvmConvert.toInt(args.getOrNull(4))
                val y = JvmConvert.toInt(args.getOrNull(5))
                val w = JvmConvert.toInt(args.getOrNull(6))
                val h = JvmConvert.toInt(args.getOrNull(7))
                val format = JvmConvert.toInt(args.getOrNull(9))
                val transparent = JvmConvert.toInt(args.getOrNull(1)) != 0
                val intPx = args.getOrNull(0) as? IntArray
                val shortPx = args.getOrNull(0) as? ShortArray
                if (intPx != null) {
                    g.drawRgb(intPx, off, scan, x, y, w, h, transparent)
                } else if (shortPx != null && w > 0 && h > 0) {
                    val converted = IntArray(w * h)
                    for (row in 0 until h) {
                        for (col in 0 until w) {
                            val idx = off + row * scan + col
                            if (idx !in shortPx.indices) continue
                            val p = shortPx[idx].toInt() and 0xFFFF
                            converted[row * w + col] = if (format == 565) {
                                val r = ((p ushr 11) and 0x1F) * 255 / 31
                                val gr = ((p ushr 5) and 0x3F) * 255 / 63
                                val bl = (p and 0x1F) * 255 / 31
                                (0xFF shl 24) or (r shl 16) or (gr shl 8) or bl
                            } else {
                                val a = ((p ushr 12) and 0xF) * 17
                                val r = ((p ushr 8) and 0xF) * 17
                                val gr = ((p ushr 4) and 0xF) * 17
                                val bl = (p and 0xF) * 17
                                (a shl 24) or (r shl 16) or (gr shl 8) or bl
                            }
                        }
                    }
                    g.drawRgb(converted, 0, w, x, y, w, h, format != 565 && transparent)
                }
                HostCallResult.Handled(null)
            }
            "getNativePixelFormat" -> HostCallResult.Handled(8888)
            "getAlphaComponent" -> HostCallResult.Handled((g.colorArgb ushr 24) and 0xFF)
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
        fun itemText(item: Any?): String = when (item) {
            is String -> item
            is JvmObject -> (item.fields["__text__"] as? String) ?: (item.fields["__title__"] as? String) ?: ""
            else -> ""
        }
        return when (name) {
            "<init>" -> {
                if (args.isNotEmpty() && args[0] is String) obj.fields["__title__"] = args[0]
                if (owner == "javax/microedition/lcdui/Form" ||
                    owner == "javax/microedition/lcdui/List" ||
                    owner == "javax/microedition/lcdui/ChoiceGroup"
                ) {
                    obj.fields["__items__"] = mutableListOf<String>()
                    obj.fields["__item_objs__"] = mutableListOf<Any?>()
                }
                if (owner == "javax/microedition/lcdui/List" && args.size >= 3 && args[2] is Array<*>) {
                    val items = obj.fields["__items__"] as MutableList<String>
                    val objs = obj.fields["__item_objs__"] as MutableList<Any?>
                    (args[2] as Array<*>).forEach {
                        items.add(JvmConvert.asString(it))
                        objs.add(it)
                    }
                }
                if (owner == "javax/microedition/lcdui/ChoiceGroup" && args.size >= 3 && args[2] is Array<*>) {
                    val items = obj.fields["__items__"] as MutableList<String>
                    val objs = obj.fields["__item_objs__"] as MutableList<Any?>
                    (args[2] as Array<*>).forEach {
                        items.add(JvmConvert.asString(it))
                        objs.add(it)
                    }
                }
                if (owner == "javax/microedition/lcdui/Alert" && args.size >= 2) obj.fields["__text__"] = JvmConvert.asString(args[1])
                if (owner == "javax/microedition/lcdui/TextBox" && args.size >= 2) obj.fields["__text__"] = JvmConvert.asString(args[1])
                if (owner == "javax/microedition/lcdui/TextField" && args.size >= 2) obj.fields["__text__"] = JvmConvert.asString(args[1])
                if (owner == "javax/microedition/lcdui/StringItem" && args.size >= 2) obj.fields["__text__"] = JvmConvert.asString(args[1])
                if (owner == "javax/microedition/lcdui/ImageItem") {
                    if (args.size >= 2) obj.fields["__image__"] = args[1]
                    if (args.size >= 4 && args[3] != null) obj.fields["__alt_text__"] = JvmConvert.asString(args[3])
                }
                if (owner == "javax/microedition/lcdui/Gauge") {
                    if (args.size >= 3) obj.fields["__max__"] = JvmConvert.toInt(args[2])
                    if (args.size >= 4) obj.fields["__value__"] = JvmConvert.toInt(args[3])
                }
                HostCallResult.Handled(null)
            }
            "append" -> {
                val list = (obj.fields["__items__"] as? MutableList<String>) ?: mutableListOf<String>().also { obj.fields["__items__"] = it }
                val objs = (obj.fields["__item_objs__"] as? MutableList<Any?>) ?: mutableListOf<Any?>().also { obj.fields["__item_objs__"] = it }
                val item = args.getOrNull(0)
                list.add(itemText(item))
                objs.add(item)
                HostCallResult.Handled(list.lastIndex)
            }
            "insert" -> {
                val idx = JvmConvert.toInt(args.getOrNull(0))
                val item = args.getOrNull(1)
                val list = (obj.fields["__items__"] as? MutableList<String>) ?: mutableListOf<String>().also { obj.fields["__items__"] = it }
                val objs = (obj.fields["__item_objs__"] as? MutableList<Any?>) ?: mutableListOf<Any?>().also { obj.fields["__item_objs__"] = it }
                val clamped = idx.coerceIn(0, list.size)
                list.add(clamped, itemText(item))
                objs.add(clamped.coerceIn(0, objs.size), item)
                HostCallResult.Handled(null)
            }
            "set" -> {
                val idx = JvmConvert.toInt(args.getOrNull(0))
                val item = args.getOrNull(1)
                val list = obj.fields["__items__"] as? MutableList<String>
                val objs = obj.fields["__item_objs__"] as? MutableList<Any?>
                if (list != null && idx in list.indices) list[idx] = itemText(item)
                if (objs != null && idx in objs.indices) objs[idx] = item
                HostCallResult.Handled(null)
            }
            "get" -> {
                val idx = JvmConvert.toInt(args.getOrNull(0))
                val objs = obj.fields["__item_objs__"] as? List<Any?>
                HostCallResult.Handled(objs?.getOrNull(idx))
            }
            "delete" -> {
                val idx = JvmConvert.toInt(args.getOrNull(0))
                val list = obj.fields["__items__"] as? MutableList<String>
                val objs = obj.fields["__item_objs__"] as? MutableList<Any?>
                if (list != null && idx in list.indices) list.removeAt(idx)
                if (objs != null && idx in objs.indices) objs.removeAt(idx)
                HostCallResult.Handled(null)
            }
            "getSelectedIndex" -> HostCallResult.Handled(obj.getInt("__selected__", 0))
            "setSelectedIndex" -> { obj.fields["__selected__"] = JvmConvert.toInt(args[0]); HostCallResult.Handled(null) }
            "isSelected" -> HostCallResult.Handled(if (obj.getInt("__selected__", 0) == JvmConvert.toInt(args.getOrNull(0))) 1 else 0)
            "getString" -> HostCallResult.Handled(if (args.isEmpty()) obj.fields["__text__"] as? String ?: "" else (obj.fields["__items__"] as? List<String>)?.getOrNull(JvmConvert.toInt(args[0])) ?: "")
            "setString" -> { obj.fields["__text__"] = JvmConvert.asString(args[0]); HostCallResult.Handled(null) }
            "getText" -> HostCallResult.Handled(obj.fields["__text__"] as? String ?: "")
            "setText" -> { obj.fields["__text__"] = JvmConvert.asString(args[0]); HostCallResult.Handled(null) }
            "getLabel" -> HostCallResult.Handled(obj.fields["__title__"] as? String ?: "")
            "setLabel" -> { obj.fields["__title__"] = JvmConvert.asString(args[0]); HostCallResult.Handled(null) }
            "getValue" -> HostCallResult.Handled(obj.getInt("__value__", 0))
            "setValue" -> {
                val max = obj.getInt("__max__", 100).coerceAtLeast(0)
                obj.fields["__value__"] = JvmConvert.toInt(args.getOrNull(0)).coerceIn(0, max)
                HostCallResult.Handled(null)
            }
            "getMaxValue" -> HostCallResult.Handled(obj.getInt("__max__", 100))
            "setMaxValue" -> { obj.fields["__max__"] = JvmConvert.toInt(args.getOrNull(0)).coerceAtLeast(0); HostCallResult.Handled(null) }
            "getMaxSize" -> HostCallResult.Handled(obj.getInt("__max_size__", 1024))
            "setMaxSize" -> {
                val max = JvmConvert.toInt(args.getOrNull(0)).coerceAtLeast(1)
                obj.fields["__max_size__"] = max
                HostCallResult.Handled(max)
            }
            "size" -> {
                val items = obj.fields["__items__"] as? List<*>
                if (items != null) HostCallResult.Handled(items.size)
                else HostCallResult.Handled((obj.fields["__text__"] as? String)?.length ?: 0)
            }
            "deleteAll" -> {
                (obj.fields["__items__"] as? MutableList<*>)?.clear()
                (obj.fields["__item_objs__"] as? MutableList<*>)?.clear()
                HostCallResult.Handled(null)
            }
            "getTimeout" -> HostCallResult.Handled(obj.getInt("__timeout__", 2000))
            "setTimeout" -> { obj.fields["__timeout__"] = JvmConvert.toInt(args.getOrNull(0)); HostCallResult.Handled(null) }
            "getType" -> HostCallResult.Handled(obj.fields["__alert_type__"])
            "setType" -> { obj.fields["__alert_type__"] = args.getOrNull(0); HostCallResult.Handled(null) }
            "getImage" -> HostCallResult.Handled(obj.fields["__image__"])
            "setImage" -> { obj.fields["__image__"] = args.getOrNull(0); HostCallResult.Handled(null) }
            "getAltText" -> HostCallResult.Handled(obj.fields["__alt_text__"] as? String)
            "setAltText" -> { obj.fields["__alt_text__"] = JvmConvert.asString(args.getOrNull(0)); HostCallResult.Handled(null) }
            "setFitPolicy", "setSelectCommand", "setItemStateListener", "setDefaultCommand", "setLayout", "setDate" -> HostCallResult.Handled(null)
            "getDate" -> HostCallResult.Handled(JvmObject("java/util/Date", nativeData = java.util.Date()))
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
        fun touchRms(nameKey: String) {
            val prev = rmsMeta[nameKey] ?: (1 to 0L)
            rmsMeta[nameKey] = (prev.first + 1) to System.currentTimeMillis()
            val list = rmsEnumerations[nameKey] ?: return
            synchronized(list) {
                val it = list.iterator()
                while (it.hasNext()) {
                    val enumSt = it.next()
                    if (enumSt.isDestroyed()) {
                        it.remove()
                    } else if (enumSt.keptUpdated) {
                        enumSt.rebuild()
                    }
                }
            }
        }
        return when (name) {
            "closeRecordStore" -> { onSaveRms(rsName, map); HostCallResult.Handled(null) }
            "getName" -> HostCallResult.Handled(rsName)
            "getVersion" -> HostCallResult.Handled(rmsMeta[rsName]?.first ?: 1)
            "getLastModified" -> HostCallResult.Handled(rmsMeta[rsName]?.second ?: System.currentTimeMillis())
            "addRecordListener", "removeRecordListener" -> HostCallResult.Handled(null)
            "getNumRecords" -> HostCallResult.Handled(map.size)
            "getNextRecordID" -> HostCallResult.Handled((map.keys.maxOrNull() ?: 0) + 1)
            "getRecordSize" -> HostCallResult.Handled(map[JvmConvert.toInt(args[0])]?.size ?: 0)
            "addRecord" -> {
                val src = args[0] as ByteArray
                val off = JvmConvert.toInt(args[1])
                val len = JvmConvert.toInt(args[2])
                val id = (map.keys.maxOrNull() ?: 0) + 1
                map[id] = src.copyOfRange(off, (off + len).coerceAtMost(src.size))
                touchRms(rsName)
                onSaveRms(rsName, map)
                HostCallResult.Handled(id)
            }
            "setRecord" -> {
                val id = JvmConvert.toInt(args[0])
                val src = args[1] as ByteArray
                val off = JvmConvert.toInt(args[2])
                val len = JvmConvert.toInt(args[3])
                map[id] = src.copyOfRange(off, (off + len).coerceAtMost(src.size))
                touchRms(rsName)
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
            "deleteRecord" -> {
                map.remove(JvmConvert.toInt(args[0]))
                touchRms(rsName)
                onSaveRms(rsName, map)
                HostCallResult.Handled(null)
            }
            "getSizeAvailable" -> HostCallResult.Handled(1024 * 1024)
            "enumerateRecords" -> {
                val keepUpdated = args.size >= 3 && JvmConvert.toInt(args[2]) != 0
                val enumState = RecordEnumerationState(map, keepUpdated)
                rmsEnumerations.getOrPut(rsName) { java.util.Collections.synchronizedList(mutableListOf()) }.add(enumState)
                HostCallResult.Handled(JvmObject("javax/microedition/rms/RecordEnumeration", nativeData = enumState))
            }
            else -> HostCallResult.NotHandled
        }
    }

    private class RecordEnumerationState(
        private val store: MutableMap<Int, ByteArray>,
        var keptUpdated: Boolean
    ) {
        private var ids: List<Int> = store.keys.sorted()
        private var cursor: Int = 0
        private var destroyed: Boolean = false

        fun isDestroyed(): Boolean = destroyed

        fun rebuild() {
            if (destroyed) return
            ids = store.keys.sorted()
            cursor = cursor.coerceIn(0, ids.size)
        }

        fun hasNext(): Boolean = !destroyed && cursor < ids.size
        fun hasPrev(): Boolean = !destroyed && cursor > 0
        fun numRecords(): Int = if (destroyed) 0 else ids.size
        fun reset() { cursor = 0 }
        fun destroy() { destroyed = true; ids = emptyList(); cursor = 0 }

        fun nextRecordId(): Int {
            if (!hasNext()) return -1
            return ids[cursor++]
        }

        fun prevRecordId(): Int {
            if (!hasPrev()) return -1
            return ids[--cursor]
        }

        fun nextRecord(): ByteArray {
            val id = nextRecordId()
            return store[id]?.copyOf() ?: ByteArray(0)
        }

        fun prevRecord(): ByteArray {
            val id = prevRecordId()
            return store[id]?.copyOf() ?: ByteArray(0)
        }
    }

    private fun handleRecordEnumeration(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val state = (receiver as? JvmObject)?.nativeData as? RecordEnumerationState ?: return HostCallResult.Handled(0)
        return when (name) {
            "hasNextElement" -> HostCallResult.Handled(if (state.hasNext()) 1 else 0)
            "hasPreviousElement" -> HostCallResult.Handled(if (state.hasPrev()) 1 else 0)
            "nextRecordId" -> HostCallResult.Handled(state.nextRecordId())
            "previousRecordId" -> HostCallResult.Handled(state.prevRecordId())
            "nextRecord" -> HostCallResult.Handled(state.nextRecord())
            "previousRecord" -> HostCallResult.Handled(state.prevRecord())
            "numRecords" -> HostCallResult.Handled(state.numRecords())
            "reset" -> { state.reset(); HostCallResult.Handled(null) }
            "rebuild" -> { state.rebuild(); HostCallResult.Handled(null) }
            "isKeptUpdated" -> HostCallResult.Handled(if (state.keptUpdated) 1 else 0)
            "keepUpdated" -> { state.keptUpdated = JvmConvert.toInt(args.getOrNull(0)) != 0; HostCallResult.Handled(null) }
            "destroy" -> { state.destroy(); HostCallResult.Handled(null) }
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
            val rawLocator = JvmConvert.asString(args.getOrNull(0)).trim()
            val locator = rawLocator.lowercase(Locale.ROOT)
            val reqToken = when {
                locator.startsWith("capture://video") || locator.startsWith("capture://image") -> "camera"
                locator.startsWith("capture://audio") -> "microphone"
                locator.startsWith("http://") || locator.startsWith("https://") -> "internet"
                locator.startsWith("file://") -> {
                    val fs = virtualFs
                    if (fs != null) {
                        runCatching { fs.resolve(rawLocator).requiredPermissionToken }
                            .getOrDefault("file_access")
                    } else if (MidpVirtualFileSystem.isMediaRelativePath(rawLocator.removePrefix("file://").trimStart('/'))) {
                        "media"
                    } else {
                        "file_access"
                    }
                }
                else -> "media"
            }
            if (ensurePerm(reqToken)) {
                HostCallResult.Handled(JvmObject("javax/microedition/media/Player").also {
                    it.fields["__state__"] = 100 // UNREALIZED
                    it.fields["__volume__"] = 100
                    it.fields["__muted__"] = 0
                })
            } else {
                throw securityException("Media permission denied: $reqToken")
            }
        }
        else -> HostCallResult.NotHandled
    }

    private fun handlePlayer(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        val cur = obj.getInt("__state__", 100)
        return when (name) {
            "realize" -> { if (cur in 1..199) obj.fields["__state__"] = 200; HostCallResult.Handled(null) }
            "prefetch" -> { if (cur in 1..299) obj.fields["__state__"] = 300; HostCallResult.Handled(null) }
            "start" -> { if (cur != 0) obj.fields["__state__"] = 400; HostCallResult.Handled(null) }
            "stop" -> { if (cur == 400) obj.fields["__state__"] = 300; HostCallResult.Handled(null) }
            "deallocate" -> { if (cur > 200) obj.fields["__state__"] = 200; HostCallResult.Handled(null) }
            "close" -> { obj.fields["__state__"] = 0; HostCallResult.Handled(null) }
            "getState" -> HostCallResult.Handled(cur)
            "setLoopCount" -> { obj.fields["__loop__"] = JvmConvert.toInt(args.getOrNull(0)); HostCallResult.Handled(null) }
            "getMediaTime" -> HostCallResult.Handled(obj.getLong("__media_time__", 0L))
            "setMediaTime" -> {
                val t = JvmConvert.toLong(args.getOrNull(0)).coerceAtLeast(0L)
                obj.fields["__media_time__"] = t
                HostCallResult.Handled(t)
            }
            "getDuration" -> HostCallResult.Handled(-1L)
            "getControl" -> {
                val ctrlType = JvmConvert.asString(args.getOrNull(0))
                if (ctrlType.contains("VolumeControl")) {
                    HostCallResult.Handled(JvmObject("javax/microedition/media/control/VolumeControl", nativeData = obj))
                } else HostCallResult.Handled(null)
            }
            "addPlayerListener", "removePlayerListener" -> HostCallResult.Handled(null)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleVolumeControl(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val player = (receiver as? JvmObject)?.nativeData as? JvmObject ?: return HostCallResult.Handled(0)
        return when (name) {
            "getLevel" -> HostCallResult.Handled(player.getInt("__volume__", 100))
            "setLevel" -> {
                val lvl = JvmConvert.toInt(args.getOrNull(0)).coerceIn(0, 100)
                player.fields["__volume__"] = lvl
                HostCallResult.Handled(lvl)
            }
            "isMuted" -> HostCallResult.Handled(player.getInt("__muted__", 0))
            "setMute" -> {
                player.fields["__muted__"] = if (JvmConvert.toInt(args.getOrNull(0)) != 0) 1 else 0
                HostCallResult.Handled(null)
            }
            else -> HostCallResult.NotHandled
        }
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

    private fun nokiaManipulationToMidpTransform(manip: Int): Int {
        val flipH = (manip and 8192) != 0
        val flipV = (manip and 16384) != 0
        val rot = when {
            (manip and 270) == 270 -> 270
            (manip and 180) == 180 -> 180
            (manip and 90) == 90 -> 90
            else -> 0
        }
        return when {
            rot == 0 && flipH && flipV -> 3
            rot == 0 && flipH -> 2
            rot == 0 && flipV -> 1
            rot == 90 && flipH -> 7
            rot == 90 -> 5
            rot == 180 && flipH -> 1
            rot == 180 && flipV -> 2
            rot == 180 -> 3
            rot == 270 && flipH -> 4
            rot == 270 -> 6
            else -> 0
        }
    }

    private fun handleNokiaSound(name: String, desc: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        if (name == "getConcurrentSoundCount") return HostCallResult.Handled(4)
        if (name == "getSupportedFormats") return HostCallResult.Handled(intArrayOf(1, 5))
        val obj = receiver as? JvmObject ?: return HostCallResult.Handled(null)
        return when (name) {
            "<init>", "init" -> {
                if (desc.startsWith("(IJ")) {
                    obj.fields["__freq__"] = JvmConvert.toInt(args.getOrNull(0)).coerceIn(20, 12000)
                    obj.fields["__dur__"] = JvmConvert.toLong(args.getOrNull(1)).coerceIn(20L, 400L).toInt()
                } else {
                    obj.fields["__freq__"] = 880
                    obj.fields["__dur__"] = 120
                }
                obj.fields["__state__"] = 1 // SOUND_STOPPED
                obj.fields["__gain__"] = obj.getInt("__gain__", 255)
                HostCallResult.Handled(null)
            }
            "play" -> {
                obj.fields["__state__"] = 0 // SOUND_PLAYING
                val status = onCheckPermission("media")
                if (status == 1) {
                    val freq = obj.getInt("__freq__", 880).toDouble()
                    val dur = obj.getInt("__dur__", 120)
                    onBeep(freq, dur)
                }
                obj.fields["__state__"] = 1 // SOUND_STOPPED after short beep
                HostCallResult.Handled(null)
            }
            "stop" -> { obj.fields["__state__"] = 1; HostCallResult.Handled(null) }
            "resume" -> { obj.fields["__state__"] = 0; HostCallResult.Handled(null) }
            "release" -> { obj.fields["__state__"] = 3; HostCallResult.Handled(null) }
            "getState" -> HostCallResult.Handled(obj.getInt("__state__", 3))
            "getGain" -> HostCallResult.Handled(obj.getInt("__gain__", 255))
            "setGain" -> { obj.fields["__gain__"] = JvmConvert.toInt(args.getOrNull(0)).coerceIn(0, 255); HostCallResult.Handled(null) }
            "setSoundListener" -> HostCallResult.Handled(null)
            else -> HostCallResult.NotHandled
        }
    }

    private fun securityException(message: String): JvmThrowable =
        JvmThrowable(JvmObject("java/lang/SecurityException").also { it.fields["detailMessage"] = message })

    private fun handleConnector(name: String, args: Array<Any?>): HostCallResult {
        val rawUrl = JvmConvert.asString(args.getOrNull(0)).trim()
        val lower = rawUrl.lowercase(Locale.ROOT)
        val isHttp = lower.startsWith("https://") || lower.startsWith("http://")
        val isTcp = lower.startsWith("socket://") || lower.startsWith("ssl://")
        val isUdp = lower.startsWith("datagram://")
        val isFile = lower.startsWith("file://")
        if (isFile) {
            val fs = virtualFs ?: run {
                if (!ensurePerm("file_access")) {
                    throw securityException("Files permission denied")
                }
                throw JvmThrowable(
                    JvmObject("java/io/IOException").also { it.fields["detailMessage"] = "Sandboxed virtual storage not mounted" }
                )
            }
            val resolved = try {
                fs.resolve(rawUrl)
            } catch (se: SecurityException) {
                throw securityException(se.message ?: "Sandboxed file access denied")
            } catch (io: java.io.IOException) {
                throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = io.message ?: "File I/O error" })
            }
            val reqPerm = resolved.requiredPermissionToken
            if (!ensurePerm(reqPerm)) {
                val label = if (reqPerm == "media") "Media" else "Files"
                throw securityException("$label permission denied")
            }
            val session = try {
                MidpFileConnectionSession(fs, rawUrl, connectionRegistry)
            } catch (se: SecurityException) {
                throw securityException(se.message ?: "Sandboxed file access denied")
            } catch (io: java.io.IOException) {
                throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = io.message ?: "File I/O error" })
            }
            return when (name) {
                "open" -> HostCallResult.Handled(JvmObject("javax/microedition/io/file/FileConnection", nativeData = session))
                "openInputStream" -> HostCallResult.Handled(JvmObject("java/io/InputStream", nativeData = session.openInputStream()))
                "openDataInputStream" -> HostCallResult.Handled(JvmObject("java/io/DataInputStream", nativeData = java.io.DataInputStream(session.openInputStream())))
                "openOutputStream" -> HostCallResult.Handled(JvmObject("java/io/OutputStream", nativeData = session.openOutputStream()))
                "openDataOutputStream" -> HostCallResult.Handled(JvmObject("java/io/DataOutputStream", nativeData = java.io.DataOutputStream(session.openOutputStream())))
                else -> HostCallResult.NotHandled
            }
        }
        if (isHttp || isTcp || isUdp) {
            if (!ensurePerm("internet")) {
                throw securityException("Network permission denied")
            }
            if (isTcp) {
                val session = try {
                    MidpSocketSession(rawUrl, connectionRegistry)
                } catch (se: SecurityException) {
                    throw securityException(se.message ?: "Blocked network address")
                } catch (io: java.io.IOException) {
                    throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = io.message ?: "Socket connection failed" })
                }
                val cls = if (lower.startsWith("ssl://")) {
                    "javax/microedition/io/SecureConnection"
                } else {
                    "javax/microedition/io/SocketConnection"
                }
                return when (name) {
                    "open" -> HostCallResult.Handled(JvmObject(cls, nativeData = session))
                    "openInputStream" -> HostCallResult.Handled(JvmObject("java/io/InputStream", nativeData = session.openInputStream()))
                    "openDataInputStream" -> HostCallResult.Handled(JvmObject("java/io/DataInputStream", nativeData = session.openDataInputStream()))
                    "openOutputStream" -> HostCallResult.Handled(JvmObject("java/io/OutputStream", nativeData = session.openOutputStream()))
                    "openDataOutputStream" -> HostCallResult.Handled(JvmObject("java/io/DataOutputStream", nativeData = session.openDataOutputStream()))
                    else -> HostCallResult.NotHandled
                }
            }
            if (isUdp) {
                val session = try {
                    MidpDatagramSession(rawUrl, connectionRegistry)
                } catch (se: SecurityException) {
                    throw securityException(se.message ?: "Blocked network address")
                } catch (io: java.io.IOException) {
                    throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = io.message ?: "Datagram open failed" })
                }
                return when (name) {
                    "open" -> HostCallResult.Handled(JvmObject("javax/microedition/io/DatagramConnection", nativeData = session))
                    else -> HostCallResult.NotHandled
                }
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

    private fun handleFileSystemRegistry(name: String): HostCallResult {
        if (!ensurePerm("file_access")) {
            throw securityException("FileSystemRegistry permission denied")
        }
        return when (name) {
            "listRoots" -> {
                val roots = virtualFs?.listRoots().orEmpty()
                HostCallResult.Handled(JvmObject("java/util/Enumeration", nativeData = roots.iterator()))
            }
            "addFileSystemListener", "removeFileSystemListener" -> HostCallResult.Handled(1)
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleFileConnection(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val session = (receiver as? JvmObject)?.nativeData as? MidpFileConnectionSession
            ?: run {
                if (!ensurePerm("file_access")) {
                    throw securityException("Files permission denied")
                }
                return when (name) {
                    "exists", "isDirectory", "canRead", "canWrite", "isHidden" -> HostCallResult.Handled(0)
                    "fileSize", "directorySize", "totalSize", "availableSize", "usedSize" -> HostCallResult.Handled(-1L)
                    "close" -> HostCallResult.Handled(null)
                    else -> throw securityException("Sandboxed FileConnection access denied")
                }
            }
        val reqPerm = session.path.requiredPermissionToken
        if (!ensurePerm(reqPerm)) {
            val label = if (reqPerm == "media") "Media" else "Files"
            throw securityException("$label permission denied")
        }
        return try {
            when (name) {
                "exists" -> HostCallResult.Handled(if (session.exists()) 1 else 0)
                "isDirectory" -> HostCallResult.Handled(if (session.isDirectory()) 1 else 0)
                "isHidden" -> HostCallResult.Handled(if (session.isHidden()) 1 else 0)
                "canRead" -> HostCallResult.Handled(if (session.canRead()) 1 else 0)
                "canWrite" -> HostCallResult.Handled(if (session.canWrite()) 1 else 0)
                "fileSize" -> HostCallResult.Handled(session.fileSize())
                "directorySize" -> HostCallResult.Handled(session.directorySize(JvmConvert.toInt(args.getOrNull(0)) != 0))
                "totalSize" -> HostCallResult.Handled(session.totalSize())
                "availableSize" -> HostCallResult.Handled(session.availableSize())
                "usedSize" -> HostCallResult.Handled(session.usedSize())
                "lastModified" -> HostCallResult.Handled(session.lastModified())
                "getURL" -> HostCallResult.Handled(session.path.virtualUrl)
                "getPath" -> HostCallResult.Handled(session.path.virtualPath)
                "getName" -> HostCallResult.Handled(session.path.virtualName)
                "list" -> {
                    val filter = args.getOrNull(0)?.let { JvmConvert.asString(it) }
                    val includeHidden = args.size >= 2 && JvmConvert.toInt(args[1]) != 0
                    HostCallResult.Handled(JvmObject("java/util/Enumeration", nativeData = session.list(filter, includeHidden).iterator()))
                }
                "create" -> { session.create(); HostCallResult.Handled(null) }
                "mkdir" -> { session.mkdir(); HostCallResult.Handled(null) }
                "delete" -> { session.delete(); HostCallResult.Handled(null) }
                "rename" -> {
                    val newName = JvmConvert.asString(args.getOrNull(0))
                    val targetRel = if (session.path.relPath.contains('/')) {
                        session.path.relPath.substringBeforeLast('/') + "/" + newName.trim().trimEnd('/')
                    } else {
                        newName.trim().trimEnd('/')
                    }
                    val targetPerm = if (session.path.drive == "E" && MidpVirtualFileSystem.isMediaRelativePath(targetRel)) {
                        "media"
                    } else {
                        "file_access"
                    }
                    if (targetPerm != reqPerm && !ensurePerm(targetPerm)) {
                        val label = if (targetPerm == "media") "Media" else "Files"
                        throw securityException("$label permission denied")
                    }
                    session.rename(newName)
                    HostCallResult.Handled(null)
                }
                "truncate" -> { session.truncate(JvmConvert.toLong(args.getOrNull(0))); HostCallResult.Handled(null) }
                "openInputStream" -> HostCallResult.Handled(JvmObject("java/io/InputStream", nativeData = session.openInputStream()))
                "openDataInputStream" -> HostCallResult.Handled(JvmObject("java/io/DataInputStream", nativeData = java.io.DataInputStream(session.openInputStream())))
                "openOutputStream" -> {
                    val offset = args.getOrNull(0)?.let { JvmConvert.toLong(it) }
                    HostCallResult.Handled(JvmObject("java/io/OutputStream", nativeData = session.openOutputStream(offset)))
                }
                "openDataOutputStream" -> HostCallResult.Handled(JvmObject("java/io/DataOutputStream", nativeData = java.io.DataOutputStream(session.openOutputStream())))
                "close" -> { session.close(); HostCallResult.Handled(null) }
                "isOpen" -> HostCallResult.Handled(if (session.isOpen()) 1 else 0)
                else -> HostCallResult.NotHandled
            }
        } catch (se: SecurityException) {
            throw securityException(se.message ?: "Sandboxed FileConnection access denied")
        } catch (io: java.io.IOException) {
            throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = io.message ?: "File I/O error" })
        }
    }

    private fun handleSocketConnection(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val session = (receiver as? JvmObject)?.nativeData as? MidpSocketSession
            ?: return HostCallResult.Handled(null)
        return try {
            when (name) {
                "openInputStream" -> HostCallResult.Handled(JvmObject("java/io/InputStream", nativeData = session.openInputStream()))
                "openDataInputStream" -> HostCallResult.Handled(JvmObject("java/io/DataInputStream", nativeData = session.openDataInputStream()))
                "openOutputStream" -> HostCallResult.Handled(JvmObject("java/io/OutputStream", nativeData = session.openOutputStream()))
                "openDataOutputStream" -> HostCallResult.Handled(JvmObject("java/io/DataOutputStream", nativeData = session.openDataOutputStream()))
                "getAddress" -> HostCallResult.Handled(session.getAddress())
                "getPort" -> HostCallResult.Handled(session.getPort())
                "getLocalAddress" -> HostCallResult.Handled(session.getLocalAddress())
                "getLocalPort" -> HostCallResult.Handled(session.getLocalPort())
                "setSocketOption" -> {
                    session.setSocketOption(JvmConvert.toInt(args.getOrNull(0)), JvmConvert.toInt(args.getOrNull(1)))
                    HostCallResult.Handled(null)
                }
                "getSocketOption" -> HostCallResult.Handled(session.getSocketOption(JvmConvert.toInt(args.getOrNull(0))))
                "close" -> { session.close(); HostCallResult.Handled(null) }
                else -> HostCallResult.NotHandled
            }
        } catch (io: java.io.IOException) {
            throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = io.message ?: "Socket I/O error" })
        }
    }

    private fun handleDatagramConnection(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val session = (receiver as? JvmObject)?.nativeData as? MidpDatagramSession
            ?: return HostCallResult.Handled(null)
        return try {
            when (name) {
                "getMaximumLength" -> HostCallResult.Handled(session.getMaximumLength())
                "getNominalLength" -> HostCallResult.Handled(session.getNominalLength())
                "newDatagram" -> {
                    val state = when {
                        args.size >= 3 && args[0] is ByteArray ->
                            session.newDatagram(args[0] as ByteArray, JvmConvert.toInt(args[1]), JvmConvert.asString(args[2]))
                        args.size >= 2 && args[0] is ByteArray ->
                            session.newDatagram(args[0] as ByteArray, JvmConvert.toInt(args[1]))
                        args.size >= 2 ->
                            session.newDatagram(JvmConvert.toInt(args[0])).apply { address = JvmConvert.asString(args[1]) }
                        else -> session.newDatagram(JvmConvert.toInt(args.getOrNull(0)))
                    }
                    HostCallResult.Handled(JvmObject("javax/microedition/io/Datagram", nativeData = state))
                }
                "send" -> {
                    val dgram = (args.getOrNull(0) as? JvmObject)?.nativeData as? MidpDatagramState
                        ?: throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = "Invalid datagram" })
                    session.send(dgram)
                    HostCallResult.Handled(null)
                }
                "receive" -> {
                    val dgram = (args.getOrNull(0) as? JvmObject)?.nativeData as? MidpDatagramState
                        ?: throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = "Invalid datagram" })
                    session.receive(dgram)
                    HostCallResult.Handled(null)
                }
                "close" -> { session.close(); HostCallResult.Handled(null) }
                else -> HostCallResult.NotHandled
            }
        } catch (se: SecurityException) {
            throw securityException(se.message ?: "Blocked datagram target")
        } catch (io: java.io.IOException) {
            throw JvmThrowable(JvmObject("java/io/IOException").also { it.fields["detailMessage"] = io.message ?: "Datagram I/O error" })
        }
    }

    private fun handleDatagram(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val state = (receiver as? JvmObject)?.nativeData as? MidpDatagramState
            ?: return HostCallResult.Handled(null)
        return when (name) {
            "getAddress" -> HostCallResult.Handled(state.address)
            "setAddress" -> { state.address = JvmConvert.asString(args.getOrNull(0)); HostCallResult.Handled(null) }
            "getData" -> HostCallResult.Handled(state.buffer)
            "getOffset" -> HostCallResult.Handled(state.offset)
            "getLength" -> HostCallResult.Handled(state.length)
            "setLength" -> { state.length = JvmConvert.toInt(args.getOrNull(0)).coerceIn(0, state.buffer.size - state.offset); HostCallResult.Handled(null) }
            "setData" -> {
                val buf = args.getOrNull(0) as? ByteArray ?: ByteArray(0)
                val off = JvmConvert.toInt(args.getOrNull(1)).coerceIn(0, buf.size)
                val len = JvmConvert.toInt(args.getOrNull(2)).coerceIn(0, buf.size - off)
                state.buffer = buf
                state.offset = off
                state.length = len
                HostCallResult.Handled(null)
            }
            "reset" -> { state.offset = 0; state.length = state.buffer.size; HostCallResult.Handled(null) }
            else -> HostCallResult.NotHandled
        }
    }

    private fun handleConnection(name: String, receiver: Any?, args: Array<Any?>): HostCallResult {
        val native = (receiver as? JvmObject)?.nativeData
        return when (native) {
            is MidpFileConnectionSession -> handleFileConnection(name, receiver, args)
            is MidpSocketSession -> handleSocketConnection(name, receiver, args)
            is MidpDatagramSession -> handleDatagramConnection(name, receiver, args)
            is MidpHttpSession -> handleHttpConnection(name, receiver, args)
            else -> HostCallResult.Handled(null)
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
