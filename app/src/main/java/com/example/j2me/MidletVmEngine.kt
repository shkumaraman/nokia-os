package com.example.j2me

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Base64
import com.example.model.S40Key
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class MidletUiSnapshot(
    val running: Boolean = false,
    val paused: Boolean = false,
    val appName: String = "",
    val width: Int = 240,
    val height: Int = 320,
    val leftCommandLabel: String = "",
    val rightCommandLabel: String = "",
    val frameSeq: Long = 0L,
    val statusText: String = "",
    val errorText: String? = null
)

/**
 * Pure-Kotlin J2ME MIDP 2.0 / CLDC 1.1 Virtual Machine runner.
 * Executes real `.jar` MIDlet `.class` bytecode into a live Android [Bitmap] framebuffer
 * with full Nokia keypad routing, persistent RMS storage, timers, and threads.
 */
class MidletVmEngine(
    private val jarFile: File,
    private val appId: String,
    private val initialRmsJson: String,
    private val width: Int,
    private val height: Int,
    private val onVibrate: (Long) -> Unit,
    private val onBeep: (Double, Int) -> Unit,
    private val onSaveRms: (String, String) -> Unit,
    private val onDestroyed: () -> Unit,
    private val onCheckPermission: (String) -> Int = { 0 },
    private val onRequestPermission: (String, (Boolean) -> Unit) -> Unit = { _, cb -> cb(false) }
) {
    private val _frameBitmap = MutableStateFlow<Bitmap?>(null)
    val frameBitmap: StateFlow<Bitmap?> = _frameBitmap.asStateFlow()

    private val _uiState = MutableStateFlow(MidletUiSnapshot(width = width, height = height))
    val uiState: StateFlow<MidletUiSnapshot> = _uiState.asStateFlow()

    private val running = AtomicBoolean(false)
    private val paused = AtomicBoolean(false)
    private val repaintPending = AtomicBoolean(false)
    private val keyStates = AtomicInteger(0)
    private val eventQueue = ConcurrentLinkedQueue<() -> Unit>()
    private val frameSeq = AtomicInteger(0)

    private var backBuffer: Bitmap = Bitmap.createBitmap(width.coerceAtLeast(128), height.coerceAtLeast(160), Bitmap.Config.ARGB_8888)
    private var rmsRootJson: JSONObject = runCatching { JSONObject(initialRmsJson) }.getOrDefault(JSONObject())

    private var loader: JarClassLoader? = null
    private var interpreter: JvmInterpreter? = null
    private var bridge: MidpRuntimeBridge? = null
    private var midletObj: JvmObject? = null
    private var executor: ScheduledExecutorService? = null
    private val workerThreads = mutableListOf<Thread>()
    private val vmLock = Any()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        executor = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "nokia-j2me-vm").apply { isDaemon = true }
        }
        executor?.execute {
            try {
                val jarLoader = JarClassLoader(jarFile)
                loader = jarLoader
                if (jarLoader.loadError != null) {
                    throw IllegalStateException(jarLoader.loadError)
                }
                val mainClass = jarLoader.mainMidletClass
                    ?: throw IllegalStateException("No MIDlet-1 class found in JAR")
                val midpBridge = MidpRuntimeBridge(
                    loader = jarLoader,
                    screenWidth = { backBuffer.width },
                    screenHeight = { backBuffer.height },
                    keyStatesProvider = { keyStates.get() },
                    onSetCurrent = { d ->
                        updateCommandLabels()
                        if (d != null && jarLoader.isSubclassOf(d.className, "javax/microedition/lcdui/Canvas")) {
                            eventQueue.offer { safeInvoke(d, d.className, "showNotify", "()V") }
                        }
                        repaintPending.set(true)
                    },
                    onRepaint = { repaintPending.set(true) },
                    onFlushGraphics = { img -> publishBitmapCopy(img.bitmap) },
                    onVibrate = onVibrate,
                    onBeep = onBeep,
                    onLoadRms = ::loadRmsStore,
                    onSaveRms = ::saveRmsStore,
                    onDestroyRequested = { stop() },
                    onLog = { /* sandboxed stdout */ },
                    onCheckPermission = onCheckPermission,
                    onRequestPermission = onRequestPermission
                )
                bridge = midpBridge
                val vm = JvmInterpreter(jarLoader, midpBridge)
                interpreter = vm

                midpBridge.onThreadStart = { threadObj -> spawnWorkerThread(threadObj) }
                midpBridge.onTimerSchedule = { taskObj, delayMs, periodMs -> scheduleTimerTask(taskObj, delayMs, periodMs) }

                _uiState.value = MidletUiSnapshot(
                    running = true,
                    paused = false,
                    appName = jarLoader.mainMidletName,
                    width = backBuffer.width,
                    height = backBuffer.height,
                    statusText = "Starting ${jarLoader.mainMidletName}..."
                )

                val instance: JvmObject
                synchronized(vmLock) {
                    instance = vm.newInstance(mainClass)
                    midletObj = instance
                    vm.invokeSpecial(instance, mainClass, "<init>", "()V")
                    vm.invokeVirtual(instance, mainClass, "startApp", "()V")
                }

                updateCommandLabels()
                drainEvents()
                repaintPending.set(false)
                renderCurrentDisplayable()
                _uiState.value = _uiState.value.copy(
                    statusText = "${jarLoader.mainMidletName} • ${backBuffer.width}×${backBuffer.height}"
                )

                // Cooperative 30fps event & paint loop on the VM thread
                executor?.scheduleWithFixedDelay({
                    if (!running.get() || paused.get()) return@scheduleWithFixedDelay
                    drainEvents()
                    if (repaintPending.compareAndSet(true, false)) {
                        renderCurrentDisplayable()
                    }
                }, 16L, 33L, TimeUnit.MILLISECONDS)
            } catch (_: JvmMidletDestroyedException) {
                stop()
            } catch (t: Throwable) {
                running.set(false)
                _uiState.value = _uiState.value.copy(
                    running = false,
                    errorText = "${t.javaClass.simpleName}: ${t.message ?: "Failed to run JAR"}",
                    statusText = "VM error"
                )
                renderFallbackError(t.message ?: "Unable to start MIDlet")
            }
        }
    }

    fun pause() {
        if (!running.get() || paused.getAndSet(true)) return
        _uiState.value = _uiState.value.copy(paused = true, statusText = "Paused")
        val m = midletObj ?: return
        executor?.execute {
            safeInvoke(m, m.className, "pauseApp", "()V")
        }
    }

    fun resume() {
        if (!running.get() || !paused.getAndSet(false)) return
        _uiState.value = _uiState.value.copy(paused = false, statusText = "${_uiState.value.appName} • ${backBuffer.width}×${backBuffer.height}")
        val m = midletObj ?: return
        eventQueue.offer {
            safeInvoke(m, m.className, "startApp", "()V")
            repaintPending.set(true)
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        val m = midletObj
        midletObj = null
        synchronized(workerThreads) {
            workerThreads.forEach { it.interrupt() }
            workerThreads.clear()
        }
        executor?.shutdownNow()
        executor = null
        if (m != null) {
            runCatching {
                synchronized(vmLock) {
                    interpreter?.invokeVirtual(m, m.className, "destroyApp", "(Z)V", arrayOf(1))
                }
            }
        }
        _uiState.value = _uiState.value.copy(running = false, statusText = "Stopped")
        onDestroyed()
    }

    fun resize(newW: Int, newH: Int) {
        val w = newW.coerceIn(96, 512)
        val h = newH.coerceIn(96, 640)
        if (w == backBuffer.width && h == backBuffer.height) return
        backBuffer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        _uiState.value = _uiState.value.copy(width = w, height = h)
        val d = bridge?.currentDisplayable
        if (d != null && loader?.isSubclassOf(d.className, "javax/microedition/lcdui/Canvas") == true) {
            eventQueue.offer {
                safeInvoke(d, d.className, "sizeChanged", "(II)V", arrayOf(w, h))
                repaintPending.set(true)
            }
        }
    }

    fun onKeyDown(key: S40Key) {
        if (!running.get() || paused.get()) return
        val code = s40ToMidpKeyCode(key) ?: return
        val bit = gameStateBit(key)
        if (bit != 0) keyStates.updateAndGet { it or bit }

        val b = bridge ?: return
        val d = b.currentDisplayable ?: return
        // If current screen is a Form/List/Alert (not a Canvas), handle built-in navigation & commands
        if (loader?.isSubclassOf(d.className, "javax/microedition/lcdui/Canvas") != true) {
            handleLcduiScreenKey(d, key)
            return
        }
        // Check softkeys: invoke MIDP Command if registered, otherwise deliver -6 / -7 to Canvas.keyPressed
        if (key == S40Key.SOFT_LEFT && triggerSoftkeyCommand(d, isRight = false)) return
        if (key == S40Key.SOFT_RIGHT && triggerSoftkeyCommand(d, isRight = true)) return

        eventQueue.offer {
            safeInvoke(d, d.className, "keyPressed", "(I)V", arrayOf(code))
            repaintPending.set(true)
        }
    }

    fun onKeyRepeat(key: S40Key) {
        if (!running.get() || paused.get()) return
        val code = s40ToMidpKeyCode(key) ?: return
        val d = bridge?.currentDisplayable ?: return
        if (loader?.isSubclassOf(d.className, "javax/microedition/lcdui/Canvas") == true) {
            eventQueue.offer {
                safeInvoke(d, d.className, "keyRepeated", "(I)V", arrayOf(code))
                repaintPending.set(true)
            }
        }
    }

    fun onKeyUp(key: S40Key) {
        val code = s40ToMidpKeyCode(key) ?: return
        val bit = gameStateBit(key)
        if (bit != 0) keyStates.updateAndGet { it and bit.inv() }
        if (!running.get() || paused.get()) return
        val d = bridge?.currentDisplayable ?: return
        if (loader?.isSubclassOf(d.className, "javax/microedition/lcdui/Canvas") == true) {
            eventQueue.offer {
                safeInvoke(d, d.className, "keyReleased", "(I)V", arrayOf(code))
                repaintPending.set(true)
            }
        }
    }

    private fun handleLcduiScreenKey(d: JvmObject, key: S40Key) {
        @Suppress("UNCHECKED_CAST")
        val items = d.fields["__items__"] as? List<String>
        when (key) {
            S40Key.DPAD_UP -> if (!items.isNullOrEmpty()) {
                d.fields["__selected__"] = (d.getInt("__selected__", 0) - 1 + items.size) % items.size
                repaintPending.set(true)
            }
            S40Key.DPAD_DOWN -> if (!items.isNullOrEmpty()) {
                d.fields["__selected__"] = (d.getInt("__selected__", 0) + 1) % items.size
                repaintPending.set(true)
            }
            S40Key.SELECT, S40Key.SOFT_LEFT -> triggerSoftkeyCommand(d, isRight = false)
            S40Key.SOFT_RIGHT -> triggerSoftkeyCommand(d, isRight = true)
            else -> Unit
        }
    }

    private fun triggerSoftkeyCommand(d: JvmObject, isRight: Boolean): Boolean {
        val b = bridge ?: return false
        val cmds = b.displayableCommands[d].orEmpty()
        val listener = b.displayableListeners[d] ?: return false
        if (cmds.isEmpty()) return false
        val sorted = cmds.sortedBy { it.priority }
        val chosen = if (isRight) {
            sorted.firstOrNull { it.type in listOf(2, 3, 7) } ?: sorted.getOrNull(1)
        } else {
            sorted.firstOrNull { it.type !in listOf(2, 3, 7) } ?: sorted.firstOrNull()
        } ?: return false
        eventQueue.offer {
            safeInvoke(
                listener,
                listener.className,
                "commandAction",
                "(Ljavax/microedition/lcdui/Command;Ljavax/microedition/lcdui/Displayable;)V",
                arrayOf(chosen.obj, d)
            )
            repaintPending.set(true)
        }
        return true
    }

    private fun updateCommandLabels() {
        val d = bridge?.currentDisplayable
        val cmds = if (d != null) bridge?.displayableCommands?.get(d).orEmpty() else emptyList()
        val sorted = cmds.sortedBy { it.priority }
        val left = sorted.firstOrNull { it.type !in listOf(2, 3, 7) }?.label.orEmpty()
        val right = sorted.firstOrNull { it.type in listOf(2, 3, 7) }?.label.orEmpty()
        _uiState.value = _uiState.value.copy(leftCommandLabel = left, rightCommandLabel = right)
    }

    private fun drainEvents() {
        var count = 0
        while (count < 16) {
            val task = eventQueue.poll() ?: break
            task()
            count++
        }
    }

    private fun renderCurrentDisplayable() {
        val d = bridge?.currentDisplayable ?: return
        val vm = interpreter ?: return
        val isCanvas = loader?.isSubclassOf(d.className, "javax/microedition/lcdui/Canvas") == true
        if (isCanvas) {
            val g = MidpGraphics(backBuffer)
            val gObj = JvmObject("javax/microedition/lcdui/Graphics", nativeData = g)
            try {
                synchronized(vmLock) {
                    vm.invokeVirtual(d, d.className, "paint", "(Ljavax/microedition/lcdui/Graphics;)V", arrayOf(gObj))
                }
                publishBitmapCopy(backBuffer)
            } catch (_: JvmMidletDestroyedException) {
                stop()
            } catch (t: Throwable) {
                renderFallbackError("paint(): ${t.message}")
            }
        } else {
            renderLcduiScreen(d)
        }
    }

    private fun renderLcduiScreen(d: JvmObject) {
        val canvas = Canvas(backBuffer)
        canvas.drawColor(0xFFF3F6FB.toInt())
        val title = (d.fields["__title__"] as? String).orEmpty().ifBlank { _uiState.value.appName }
        val barPaint = Paint().apply { color = 0xFF1565C0.toInt() }
        canvas.drawRect(0f, 0f, backBuffer.width.toFloat(), 24f, barPaint)
        val titlePaint = Paint().apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isAntiAlias = true
        }
        canvas.drawText(title, 8f, 17f, titlePaint)

        val textPaint = Paint().apply {
            color = 0xFF1E293B.toInt()
            textSize = 12f
            isAntiAlias = true
        }
        var y = 44f
        val body = d.fields["__text__"] as? String
        if (!body.isNullOrBlank()) {
            canvas.drawText(body, 8f, y, textPaint)
            y += 20f
        }
        @Suppress("UNCHECKED_CAST")
        val items = d.fields["__items__"] as? List<String>
        val sel = d.getInt("__selected__", 0)
        items?.forEachIndexed { idx, label ->
            if (idx == sel) {
                canvas.drawRect(4f, y - 14f, backBuffer.width - 4f, y + 6f, barPaint)
                textPaint.color = 0xFFFFFFFF.toInt()
            } else {
                textPaint.color = 0xFF1E293B.toInt()
            }
            canvas.drawText(label, 10f, y, textPaint)
            y += 22f
        }
        publishBitmapCopy(backBuffer)
    }

    private fun renderFallbackError(message: String) {
        val canvas = Canvas(backBuffer)
        canvas.drawColor(0xFF0E1B2A.toInt())
        val p = Paint().apply {
            color = 0xFFFF8A80.toInt()
            textSize = 11f
            typeface = Typeface.MONOSPACE
            isAntiAlias = true
        }
        canvas.drawText("MIDlet Error", 8f, 22f, p)
        p.color = 0xFFCFD8DC.toInt()
        val chunks = message.chunked(26).take(8)
        chunks.forEachIndexed { idx, line -> canvas.drawText(line, 8f, 42f + idx * 15f, p) }
        publishBitmapCopy(backBuffer)
    }

    private fun publishBitmapCopy(src: Bitmap) {
        val copy = src.copy(Bitmap.Config.ARGB_8888, false)
        _frameBitmap.value = copy
        _uiState.value = _uiState.value.copy(frameSeq = frameSeq.incrementAndGet().toLong())
    }

    private fun spawnWorkerThread(threadObj: JvmObject) {
        val target = (threadObj.fields["__target__"] as? JvmObject) ?: threadObj
        val t = Thread({
            try {
                // Cooperative execution: serialize interpreter state cleanly without busy spinning
                safeInvoke(target, target.className, "run", "()V")
            } catch (_: InterruptedException) {
            } catch (_: JvmMidletDestroyedException) {
                stop()
            }
        }, "nokia-midlet-worker").apply { isDaemon = true }
        synchronized(workerThreads) {
            if (workerThreads.size < 6) {
                workerThreads.add(t)
                t.start()
            }
        }
    }

    private fun scheduleTimerTask(taskObj: JvmObject, delayMs: Long, periodMs: Long) {
        val exec = executor ?: return
        val runnable = Runnable {
            if (!running.get() || paused.get()) return@Runnable
            eventQueue.offer { safeInvoke(taskObj, taskObj.className, "run", "()V") }
        }
        if (periodMs > 0L) {
            exec.scheduleAtFixedRate(runnable, delayMs, periodMs, TimeUnit.MILLISECONDS)
        } else {
            exec.schedule(runnable, delayMs, TimeUnit.MILLISECONDS)
        }
    }

    private fun safeInvoke(receiver: JvmObject, owner: String, name: String, desc: String, args: Array<Any?> = emptyArray()) {
        val vm = interpreter ?: return
        try {
            synchronized(vmLock) {
                vm.invokeVirtual(receiver, owner, name, desc, args)
            }
        } catch (_: JvmMidletDestroyedException) {
            stop()
        } catch (t: Throwable) {
            if (t !is JvmExecutionLimitException) {
                _uiState.value = _uiState.value.copy(statusText = "Err: ${t.message?.take(28) ?: t.javaClass.simpleName}")
            }
        }
    }

    private fun loadRmsStore(name: String): MutableMap<Int, ByteArray> {
        val result = HashMap<Int, ByteArray>()
        val obj = rmsRootJson.optJSONObject("rms_$name") ?: return result
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val id = k.toIntOrNull() ?: continue
            val b64 = obj.optString(k, "")
            if (b64.isNotEmpty()) {
                runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrNull()?.let { result[id] = it }
            }
        }
        return result
    }

    private fun saveRmsStore(name: String, records: Map<Int, ByteArray>) {
        val obj = JSONObject()
        records.forEach { (id, bytes) ->
            obj.put(id.toString(), Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
        rmsRootJson.put("rms_$name", obj)
        onSaveRms(appId, rmsRootJson.toString())
    }

    private fun s40ToMidpKeyCode(key: S40Key): Int? = when (key) {
        S40Key.DPAD_UP -> -1
        S40Key.DPAD_DOWN -> -2
        S40Key.DPAD_LEFT -> -3
        S40Key.DPAD_RIGHT -> -4
        S40Key.SELECT -> -5
        S40Key.SOFT_LEFT -> -6
        S40Key.SOFT_RIGHT -> -7
        S40Key.NUM_0 -> 48
        S40Key.NUM_1 -> 49
        S40Key.NUM_2 -> 50
        S40Key.NUM_3 -> 51
        S40Key.NUM_4 -> 52
        S40Key.NUM_5 -> 53
        S40Key.NUM_6 -> 54
        S40Key.NUM_7 -> 55
        S40Key.NUM_8 -> 56
        S40Key.NUM_9 -> 57
        S40Key.STAR -> 42
        S40Key.HASH -> 35
        else -> null
    }

    private fun gameStateBit(key: S40Key): Int = when (key) {
        S40Key.DPAD_UP, S40Key.NUM_2 -> 0x0002
        S40Key.DPAD_LEFT, S40Key.NUM_4 -> 0x0004
        S40Key.DPAD_RIGHT, S40Key.NUM_6 -> 0x0020
        S40Key.DPAD_DOWN, S40Key.NUM_8 -> 0x0040
        S40Key.SELECT, S40Key.NUM_5 -> 0x0100
        else -> 0
    }
}
