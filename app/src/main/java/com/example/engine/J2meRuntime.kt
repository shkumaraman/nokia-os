package com.example.engine

import android.graphics.Bitmap
import com.example.j2me.MidletUiSnapshot
import com.example.j2me.MidletVmEngine
import com.example.model.S40Key
import com.example.nativeos.NokiaNativeBridge
import com.example.sdk.AdaptiveViewport
import com.example.sdk.NokiaDisplayProfile
import com.example.sdk.NokiaScaleMode
import com.example.sdk.NokiaViewportObserver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.Locale

/**
 * Legacy CLDC/MIDP lifecycle states.
 */
enum class MidletState { IDLE, ACTIVE, PAUSED, DESTROYED }

data class J2meCanvasSnapshot(
    val appId: String,
    val appName: String,
    val state: MidletState,
    val midletClass: String,
    val viewport: AdaptiveViewport = AdaptiveViewport(),
    val nativeTick: Int = 0,
    val infoLines: List<String> = emptyList(),
    val statusText: String = "MIDlet running"
)

interface J2meHostBridge {
    fun requestPermission(
        appId: String,
        appName: String,
        permission: SandboxPermission,
        reason: String,
        onResult: (Boolean) -> Unit
    )
    fun checkPermissionStatus(appId: String, permission: SandboxPermission): Int = -1
    fun vibrate(ms: Long)
    fun beep(freq: Double, ms: Int)
    fun saveRms(appId: String, rmsJson: String)
    fun showToast(text: String)
}

/**
 * Java ME Runtime executing real `.jar` CLDC 1.1 / MIDP 2.0 MIDlet bytecode
 * and hosting the native C++ HAL diagnostic surface.
 */
class J2meRuntime(private val host: J2meHostBridge) : NokiaViewportObserver {
    private val _snapshot = MutableStateFlow(J2meCanvasSnapshot("", "", MidletState.IDLE, ""))
    val snapshot: StateFlow<J2meCanvasSnapshot> = _snapshot.asStateFlow()

    private val _vmFrameBitmap = MutableStateFlow<Bitmap?>(null)
    val vmFrameBitmap: StateFlow<Bitmap?> = _vmFrameBitmap.asStateFlow()

    private val _vmUiState = MutableStateFlow(MidletUiSnapshot())
    val vmUiState: StateFlow<MidletUiSnapshot> = _vmUiState.asStateFlow()

    private var activeVmEngine: MidletVmEngine? = null
    val isRealJarVmActive: Boolean
        get() = activeVmEngine != null &&
            _vmUiState.value.errorText == null &&
            _snapshot.value.state != MidletState.DESTROYED
    val isVmActiveAndUnpaused: Boolean
        get() = isRealJarVmActive &&
            _snapshot.value.state == MidletState.ACTIVE &&
            !_vmUiState.value.paused

    private var activeDeclaredPermissions: Set<SandboxPermission> = emptySet()
    private var activeDisplayProfile: NokiaDisplayProfile = NokiaDisplayProfile.AUTO_NATIVE
    private var activeViewport: AdaptiveViewport = NokiaNativeBridge.viewportState.value

    override fun onViewportChanged(viewport: AdaptiveViewport) {
        activeViewport = viewport
        activeVmEngine?.resize(viewport.logicalW, viewport.logicalH)
        val cur = _snapshot.value
        if (cur.state == MidletState.IDLE || cur.state == MidletState.DESTROYED) return
        _snapshot.value = cur.copy(viewport = viewport)
    }

    fun startApp(
        appId: String,
        appName: String,
        midletClass: String,
        initialRmsJson: String,
        declaredPermissions: Set<SandboxPermission> = emptySet(),
        displayProfile: NokiaDisplayProfile = NokiaDisplayProfile.AUTO_NATIVE,
        scaleMode: NokiaScaleMode = NokiaScaleMode.ADAPTIVE,
        themeHeaderColor: Int = 0xFF1565C0.toInt(),
        themeAccentColor: Int = 0xFF1472D4.toInt()
    ) {
        stopActiveVm()
        activeDeclaredPermissions = declaredPermissions
        activeDisplayProfile = displayProfile
        val targetW = if (displayProfile.baseW > 0) displayProfile.baseW else 128
        val targetH = if (displayProfile.baseH > 0) displayProfile.baseH else 160
        activeViewport = NokiaNativeBridge.resolveViewport(targetW, targetH, scaleMode)

        _snapshot.value = when (midletClass) {
            "NativeDisplayMidlet" -> J2meCanvasSnapshot(
                appId = appId,
                appName = appName,
                state = MidletState.ACTIVE,
                midletClass = midletClass,
                viewport = activeViewport,
                nativeTick = 0,
                statusText = "GLES 3.0 • ${activeViewport.logicalW}x${activeViewport.logicalH} (${activeViewport.scalePercent}%)"
            )
            else -> {
                val jarFile = java.io.File(midletClass.removePrefix("file://"))
                if (jarFile.exists() && midletClass.endsWith(".jar", true)) {
                    val info = FileStorageEngine.parseJarFile(jarFile)
                    val engine = MidletVmEngine(
                        jarFile = jarFile,
                        appId = appId,
                        initialRmsJson = initialRmsJson,
                        width = activeViewport.logicalW.coerceIn(128, 320),
                        height = activeViewport.logicalH.coerceIn(160, 400),
                        onVibrate = { ms ->
                            if (SandboxPermission.VIBRATION in activeDeclaredPermissions) {
                                host.requestPermission(
                                    appId = appId,
                                    appName = info.name,
                                    permission = SandboxPermission.VIBRATION,
                                    reason = "Vibrate handset"
                                ) { granted ->
                                    if (granted) host.vibrate(ms)
                                }
                            }
                        },
                        onBeep = { freq, ms -> host.beep(freq, ms) },
                        onSaveRms = { id, jsonStr -> host.saveRms(id, jsonStr) },
                        onDestroyed = {
                            if (activeVmEngine != null) {
                                _snapshot.value = _snapshot.value.copy(state = MidletState.DESTROYED, statusText = "Exited")
                            }
                        },
                        onCheckPermission = { rawToken ->
                            val perm = PermissionManager.mapMidpPermissionToken(rawToken)
                            if (perm == null || perm !in activeDeclaredPermissions) {
                                0
                            } else {
                                host.checkPermissionStatus(appId, perm)
                            }
                        },
                        onRequestPermission = { rawToken, callback ->
                            val perm = PermissionManager.mapMidpPermissionToken(rawToken)
                            if (perm == null || perm !in activeDeclaredPermissions) {
                                callback(false)
                            } else {
                                host.requestPermission(
                                    appId = appId,
                                    appName = info.name,
                                    permission = perm,
                                    reason = "Access ${perm.label.lowercase(Locale.ROOT)}",
                                    onResult = callback
                                )
                            }
                        },
                        themeHeaderColor = themeHeaderColor,
                        themeAccentColor = themeAccentColor
                    )
                    activeVmEngine = engine
                    engine.start()
                    J2meCanvasSnapshot(
                        appId = appId,
                        appName = info.name,
                        state = MidletState.ACTIVE,
                        midletClass = midletClass,
                        viewport = activeViewport,
                        statusText = "${info.name} • J2ME VM"
                    )
                } else {
                    J2meCanvasSnapshot(
                        appId = appId,
                        appName = appName,
                        state = MidletState.ACTIVE,
                        midletClass = midletClass,
                        viewport = activeViewport,
                        infoLines = listOf("MIDlet: $appName", "Package file missing or descriptor-only"),
                        statusText = "No executable .jar attached"
                    )
                }
            }
        }
    }

    private fun stopActiveVm() {
        val old = activeVmEngine
        activeVmEngine = null
        old?.stop()
        _vmFrameBitmap.value = null
        _vmUiState.value = MidletUiSnapshot()
    }

    fun syncVmFlows() {
        val vm = activeVmEngine ?: return
        _vmFrameBitmap.value = vm.frameBitmap.value
        _vmUiState.value = vm.uiState.value
    }

    fun pauseApp() {
        activeVmEngine?.pause()
        syncVmFlows()
        val cur = _snapshot.value
        if (cur.state == MidletState.ACTIVE) {
            _snapshot.value = cur.copy(state = MidletState.PAUSED, statusText = "Paused")
        }
    }

    fun resumeApp() {
        activeVmEngine?.resume()
        syncVmFlows()
        val cur = _snapshot.value
        if (cur.state == MidletState.PAUSED) {
            _snapshot.value = cur.copy(state = MidletState.ACTIVE, statusText = "Resumed")
        }
    }

    fun destroyApp() {
        stopActiveVm()
        val cur = _snapshot.value
        _snapshot.value = cur.copy(state = MidletState.DESTROYED)
    }

    fun tick() {
        if (activeVmEngine != null) {
            syncVmFlows()
            return
        }
        val cur = _snapshot.value
        if (cur.state != MidletState.ACTIVE) return
        if (cur.midletClass == "NativeDisplayMidlet") {
            _snapshot.value = cur.copy(
                nativeTick = cur.nativeTick + 1,
                statusText = "GLES 3.0 • ${cur.viewport.logicalW}x${cur.viewport.logicalH} (${cur.viewport.scalePercent}%)"
            )
        }
    }

    fun handleKey(key: S40Key) {
        val cur = _snapshot.value
        if (cur.state == MidletState.PAUSED && key == S40Key.SELECT) {
            resumeApp()
            return
        }
        val vm = activeVmEngine
        if (vm != null && _vmUiState.value.errorText == null) {
            vm.onKeyDown(key)
            syncVmFlows()
            return
        }
    }

    fun handleKeyRepeat(key: S40Key) {
        val vm = activeVmEngine
        if (vm != null) {
            vm.onKeyRepeat(key)
            syncVmFlows()
        } else {
            handleKey(key)
        }
    }

    fun handleKeyRelease(key: S40Key) {
        activeVmEngine?.onKeyUp(key)
    }

    fun selectLcduiItem(index: Int) {
        activeVmEngine?.selectLcduiItem(index)
        syncVmFlows()
    }

    companion object {
        // Standard MIDP-2.0 / Nokia S40 Canvas keyCode constants
        const val KEY_UP = -1
        const val KEY_DOWN = -2
        const val KEY_LEFT = -3
        const val KEY_RIGHT = -4
        const val KEY_FIRE = -5
        const val KEY_SOFT_LEFT = -6
        const val KEY_SOFT_RIGHT = -7
        const val KEY_STAR = 42
        const val KEY_POUND = 35

        // Standard MIDP-2.0 Canvas game action constants
        const val GAME_ACTION_UP = 1
        const val GAME_ACTION_LEFT = 2
        const val GAME_ACTION_RIGHT = 5
        const val GAME_ACTION_DOWN = 6
        const val GAME_ACTION_FIRE = 8

        fun mapToMidpKeyCode(key: S40Key): Int? = when (key) {
            S40Key.DPAD_UP -> KEY_UP
            S40Key.DPAD_DOWN -> KEY_DOWN
            S40Key.DPAD_LEFT -> KEY_LEFT
            S40Key.DPAD_RIGHT -> KEY_RIGHT
            S40Key.SELECT -> KEY_FIRE
            S40Key.SOFT_LEFT -> KEY_SOFT_LEFT
            S40Key.SOFT_RIGHT -> KEY_SOFT_RIGHT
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
            S40Key.STAR -> KEY_STAR
            S40Key.HASH -> KEY_POUND
            else -> null
        }

        fun mapToMidpGameAction(key: S40Key): Int = when (key) {
            S40Key.DPAD_UP, S40Key.NUM_2 -> GAME_ACTION_UP
            S40Key.DPAD_LEFT, S40Key.NUM_4 -> GAME_ACTION_LEFT
            S40Key.DPAD_RIGHT, S40Key.NUM_6 -> GAME_ACTION_RIGHT
            S40Key.DPAD_DOWN, S40Key.NUM_8 -> GAME_ACTION_DOWN
            S40Key.SELECT, S40Key.NUM_5 -> GAME_ACTION_FIRE
            else -> 0
        }

        fun parseJadMetadata(raw: String): Map<String, String> =
            raw.replace("\r\n ", "")
                .replace("\n ", "")
                .lines()
                .mapNotNull { line ->
                    val idx = line.indexOf(':')
                    if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                }
                .toMap()

        val compatibilityReport: List<Pair<String, String>> = listOf(
            "OS Core & HAL" to "C++20 Core + C17 HAL (Portable OS)",
            "Adaptive Display" to "Density-independent logical viewport & auto-fit",
            "JVM Bytecode VM" to "C++20 CLDC-1.1 / MIDP-2.0 interpreter",
            "MIDP-2.0 Graphics" to "Real Bitmap Canvas, Image, Font, drawRegion, RGB",
            "Nokia UI APIs" to "FullCanvas, DeviceControl, DirectUtils",
            "MIDP-2.0 Game Keys" to "Press/Repeat/Release, -6/-7 softkeys, GameCanvas",
            "RMS RecordStore" to "Persistent per-app storage (Phone memory)",
            "App access controls" to "Strict manifest-declared runtime permissions"
        )
    }
}
