package com.example.platform

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.WifiNetworkSuggestion
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Base64
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.nativeos.NokiaNativeBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.math.PI
import kotlin.math.sin

data class HostSurfaceState(
    val mode: Int = NokiaNativeBridge.SURFACE_NONE,
    val arg: String = "",
    val frontLens: Boolean = false,
    val landscape: Boolean = false
)

data class HostCameraParams(
    val zoomRatio: Float = 1.0f,
    val filterIdx: Int = 0,
    val wbIdx: Int = 0,
    val nightMode: Boolean = false,
    val flashEnabled: Boolean = false
)

sealed interface HostSurfaceCommand {
    data class CapturePhoto(val outPath: String) : HostSurfaceCommand
    data class StartRecording(val outPath: String) : HostSurfaceCommand
    data object StopRecording : HostSurfaceCommand
    data class VideoOpen(val path: String) : HostSurfaceCommand
    data object VideoPlay : HostSurfaceCommand
    data object VideoPause : HostSurfaceCommand
    data object VideoStop : HostSurfaceCommand
    data class VideoSeek(val posMs: Long) : HostSurfaceCommand
    data class VideoVolume(val percent: Int) : HostSurfaceCommand
    data class VideoMuted(val muted: Boolean) : HostSurfaceCommand
    data class BrowserAction(val cmd: String) : HostSurfaceCommand
}

/**
 * Pure HAL hardware adapter invoked by C++ `nokia_host_jni.cpp`.
 * Contains zero OS routing, UI screens, or database persistence.
 */
class NokiaHalHostAdapter(
    private val context: Context,
    private val onPickFileRequest: (mimeHint: String, target: String) -> Unit,
    private val onPermissionRequest: (permission: String) -> Unit,
    private val onShutdownRequested: () -> Unit
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _surfaceState = MutableStateFlow(HostSurfaceState())
    val surfaceState: StateFlow<HostSurfaceState> = _surfaceState.asStateFlow()

    private val _cameraParams = MutableStateFlow(HostCameraParams())
    val cameraParams: StateFlow<HostCameraParams> = _cameraParams.asStateFlow()

    private val _commands = MutableSharedFlow<HostSurfaceCommand>(extraBufferCapacity = 32)
    val commands: SharedFlow<HostSurfaceCommand> = _commands.asSharedFlow()

    private val _torchOn = MutableStateFlow(false)
    val torchOn: StateFlow<Boolean> = _torchOn.asStateFlow()

    private val _brightnessPct = MutableStateFlow(85)
    val brightnessPct: StateFlow<Int> = _brightnessPct.asStateFlow()

    private val playerLock = Any()
    private var mediaPlayer: MediaPlayer? = null
    private var ringtonePlayer: MediaPlayer? = null
    private var audioProgressJob: Job? = null
    private var activeMediaKind: Int = NokiaNativeBridge.MEDIA_KIND_AUDIO
    private var audioVolumePercent: Int = 80
    private var audioMuted: Boolean = false

    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false

    private val btAclConnected = ConcurrentHashMap.newKeySet<String>()
    private val discoveredBt = ConcurrentHashMap<String, BtDeviceEntry>()
    private val wifiNetCallback = AtomicReference<ConnectivityManager.NetworkCallback?>(null)
    private val hotspotReservation = AtomicReference<WifiManager.LocalOnlyHotspotReservation?>(null)

    private data class BtDeviceEntry(
        val addr: String,
        val name: String,
        val rssi: Int,
        val devClass: Int,
        val paired: Boolean,
        val connected: Boolean
    )

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = (status == TextToSpeech.SUCCESS)
                if (ttsReady) {
                    runCatching { tts?.language = Locale.getDefault() }
                }
            }
        }
    }

    fun release() {
        audioProgressJob?.cancel()
        synchronized(playerLock) {
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
            runCatching { ringtonePlayer?.release() }
            ringtonePlayer = null
        }
        hotspotReservation.getAndSet(null)?.let { runCatching { it.close() } }
        wifiNetCallback.getAndSet(null)?.let { cb ->
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        runCatching { tts?.shutdown() }
    }

    // ==================== JNI Host Surface & Action Callbacks ====================

    fun onHostSetSurfaceMode(mode: Int, arg: String, frontLens: Boolean, landscape: Boolean) {
        _surfaceState.value = HostSurfaceState(mode, arg, frontLens, landscape)
    }

    fun onHostRequestAction(action: Int, arg1: String, arg2: String): Boolean {
        return when (action) {
            NokiaNativeBridge.HOST_ACT_PICK_FILE -> {
                onPickFileRequest(arg1, arg2)
                true
            }
            NokiaNativeBridge.HOST_ACT_SEND_SMTP_MAIL -> {
                sendSmtpAsync(arg1, arg2)
                true
            }
            NokiaNativeBridge.HOST_ACT_OPEN_BT_SETTINGS -> {
                openIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            NokiaNativeBridge.HOST_ACT_OPEN_WIFI_SETTINGS -> {
                val panel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_WIFI)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }
                openIntent(panel) || openIntent(Intent(Settings.ACTION_WIFI_SETTINGS))
            }
            NokiaNativeBridge.HOST_ACT_REQUEST_PERMISSION -> {
                onPermissionRequest(arg1)
                true
            }
            NokiaNativeBridge.HOST_ACT_PLAY_RINGTONE -> {
                playRingtone(arg1, arg2)
                true
            }
            NokiaNativeBridge.HOST_ACT_STOP_RINGTONE -> {
                stopRingtone()
                true
            }
            NokiaNativeBridge.HOST_ACT_BROWSER_CMD -> {
                _commands.tryEmit(HostSurfaceCommand.BrowserAction(arg1))
                true
            }
            else -> false
        }
    }

    private fun openIntent(intent: Intent): Boolean = runCatching {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
        true
    }.getOrDefault(false)

    // ==================== Display, Audio, Haptics & Power HAL ====================

    fun onSetBrightness(percent: Int) {
        _brightnessPct.value = percent.coerceIn(10, 100)
    }

    fun onBeep(freqHz: Int, durationMs: Int) {
        if (freqHz <= 0 || durationMs <= 0) return
        scope.launch { playToneBurst(freqHz.toDouble(), durationMs.coerceIn(10, 1200), 0.22f) }
    }

    fun onAudioVolume(percent: Int) {
        audioVolumePercent = percent.coerceIn(0, 100)
        val v = if (audioMuted) 0f else (audioVolumePercent / 100f)
        synchronized(playerLock) {
            runCatching { mediaPlayer?.setVolume(v, v) }
        }
    }

    fun onAudioStop() {
        stopRingtone()
        audioProgressJob?.cancel()
        synchronized(playerLock) {
            runCatching { mediaPlayer?.stop() }
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
        }
    }

    fun onVibrate(durationMs: Int) {
        val ms = durationMs.coerceIn(5, 3000).toLong()
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val eff = VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    vib.vibrate(eff, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
                } else {
                    vib.vibrate(eff)
                }
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(ms)
            }
        }
    }

    fun onSetTorch(enabled: Boolean) {
        _torchOn.value = enabled
        runCatching {
            val cm = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
                if (hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
                    cm.setTorchMode(id, enabled)
                    break
                }
            }
        }
    }

    fun onShutdown() {
        onAudioStop()
        onSetTorch(false)
        onShutdownRequested()
    }

    fun onUsbSetMode(mode: Int): Boolean = mode in 0..3

    // ==================== Media & Radio HAL ====================

    fun onMediaOpen(path: String, kind: Int): Boolean {
        activeMediaKind = kind
        if (kind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoOpen(path))
            return true
        }
        val cleanPath = path.removePrefix("file://")
        val f = File(cleanPath)
        if (!f.exists() || f.length() == 0L) return false
        audioProgressJob?.cancel()
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(cleanPath)
                prepare()
                val v = if (audioMuted) 0f else (audioVolumePercent / 100f)
                setVolume(v, v)
                setOnCompletionListener {
                    NokiaNativeBridge.updateHostSurfaceStatus(
                        NokiaNativeBridge.MEDIA_STOPPED,
                        0L,
                        runCatching { duration.toLong() }.getOrDefault(0L),
                        ""
                    )
                }
                setOnErrorListener { _, what, extra ->
                    NokiaNativeBridge.updateHostSurfaceStatus(
                        NokiaNativeBridge.MEDIA_ERROR,
                        0L,
                        0L,
                        "Playback error ($what/$extra)"
                    )
                    true
                }
            }
            synchronized(playerLock) {
                runCatching { mediaPlayer?.release() }
                mediaPlayer = mp
            }
            NokiaNativeBridge.updateHostSurfaceStatus(
                NokiaNativeBridge.MEDIA_PAUSED,
                0L,
                mp.duration.toLong().coerceAtLeast(0L),
                ""
            )
            true
        }.getOrDefault(false)
    }

    fun onMediaPlay(): Boolean {
        if (activeMediaKind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoPlay)
            return true
        }
        val ok = synchronized(playerLock) {
            runCatching {
                val mp = mediaPlayer ?: return@synchronized false
                mp.start()
                true
            }.getOrDefault(false)
        }
        if (ok) startAudioProgressTicker()
        return ok
    }

    fun onMediaPause(): Boolean {
        if (activeMediaKind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoPause)
            return true
        }
        audioProgressJob?.cancel()
        return synchronized(playerLock) {
            runCatching {
                val mp = mediaPlayer ?: return@synchronized false
                if (mp.isPlaying) mp.pause()
                NokiaNativeBridge.updateHostSurfaceStatus(
                    NokiaNativeBridge.MEDIA_PAUSED,
                    mp.currentPosition.toLong().coerceAtLeast(0L),
                    mp.duration.toLong().coerceAtLeast(0L),
                    ""
                )
                true
            }.getOrDefault(false)
        }
    }

    fun onMediaStop() {
        if (activeMediaKind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoStop)
            return
        }
        onAudioStop()
        NokiaNativeBridge.updateHostSurfaceStatus(NokiaNativeBridge.MEDIA_STOPPED, 0L, 0L, "")
    }

    fun onMediaSeek(posMs: Long): Boolean {
        if (activeMediaKind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoSeek(posMs))
            return true
        }
        return synchronized(playerLock) {
            runCatching {
                val mp = mediaPlayer ?: return@synchronized false
                val target = posMs.toInt().coerceIn(0, mp.duration.coerceAtLeast(0))
                mp.seekTo(target)
                true
            }.getOrDefault(false)
        }
    }

    fun onMediaSetVolume(percent: Int) {
        onAudioVolume(percent)
        if (activeMediaKind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoVolume(percent))
        }
    }

    fun onMediaSetMuted(muted: Boolean) {
        audioMuted = muted
        onAudioVolume(audioVolumePercent)
        if (activeMediaKind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoMuted(muted))
        }
    }

    private fun startAudioProgressTicker() {
        audioProgressJob?.cancel()
        audioProgressJob = scope.launch {
            while (isActive) {
                val snapshot = synchronized(playerLock) {
                    val mp = mediaPlayer
                    if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
                        mp.currentPosition.toLong().coerceAtLeast(0L) to mp.duration.toLong().coerceAtLeast(0L)
                    } else null
                }
                if (snapshot == null) break
                NokiaNativeBridge.updateHostSurfaceStatus(
                    NokiaNativeBridge.MEDIA_PLAYING,
                    snapshot.first,
                    snapshot.second,
                    ""
                )
                delay(250L)
            }
        }
    }

    fun onRadioPlayStream(url: String): Boolean {
        val clean = url.trim()
        if (!clean.startsWith("https://", ignoreCase = true)) return false
        audioProgressJob?.cancel()
        scope.launch {
            runCatching {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(clean)
                    val v = if (audioMuted) 0f else (audioVolumePercent / 100f)
                    setVolume(v, v)
                    setOnPreparedListener { ready ->
                        runCatching { ready.start() }
                    }
                    prepareAsync()
                }
                synchronized(playerLock) {
                    runCatching { mediaPlayer?.release() }
                    mediaPlayer = mp
                }
            }
        }
        return true
    }

    fun onRadioStopStream() {
        onAudioStop()
    }

    // ==================== Camera HAL ====================

    fun onCamAvailable(): Boolean =
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    fun onCamOpen(frontLens: Boolean): Boolean {
        val prev = _surfaceState.value
        if (prev.mode == NokiaNativeBridge.SURFACE_NONE) {
            _surfaceState.value = prev.copy(frontLens = frontLens)
        }
        return true
    }

    fun onCamClose() {
        _commands.tryEmit(HostSurfaceCommand.StopRecording)
    }

    fun onCamCapturePhoto(outPath: String): Boolean {
        runCatching { File(outPath).parentFile?.mkdirs() }
        _commands.tryEmit(HostSurfaceCommand.CapturePhoto(outPath))
        return true
    }

    fun onCamStartRec(outPath: String): Boolean {
        runCatching { File(outPath).parentFile?.mkdirs() }
        _commands.tryEmit(HostSurfaceCommand.StartRecording(outPath))
        return true
    }

    fun onCamStopRec(): Boolean {
        _commands.tryEmit(HostSurfaceCommand.StopRecording)
        return true
    }

    fun onCamZoom(zoomRatio: Float) {
        _cameraParams.value = _cameraParams.value.copy(zoomRatio = zoomRatio)
    }

    fun onCamSwitchLens(frontLens: Boolean): Boolean {
        _surfaceState.value = _surfaceState.value.copy(frontLens = frontLens)
        return true
    }

    fun onCamFilter(filterIdx: Int) {
        _cameraParams.value = _cameraParams.value.copy(filterIdx = filterIdx)
    }

    fun onCamWb(wbIdx: Int) {
        _cameraParams.value = _cameraParams.value.copy(wbIdx = wbIdx)
    }

    fun onCamNight(enabled: Boolean) {
        _cameraParams.value = _cameraParams.value.copy(nightMode = enabled)
    }

    fun onCamFlash(enabled: Boolean) {
        _cameraParams.value = _cameraParams.value.copy(flashEnabled = enabled)
    }

    // ==================== Bluetooth HAL ====================

    private fun btAdapter(): BluetoothAdapter? = runCatching {
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }.getOrNull()

    private fun hasBtScanPerm(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasBtConnPerm(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    } else true

    @SuppressLint("MissingPermission")
    fun syncBtTelemetry(scanningOverride: Boolean? = null) {
        val bt = btAdapter()
        if (bt == null) {
            NokiaNativeBridge.nativeHalUpdateBtState(
                false, false, "", emptyArray(), emptyArray(), IntArray(0), IntArray(0), BooleanArray(0), BooleanArray(0)
            )
            return
        }
        val enabled = runCatching { bt.isEnabled }.getOrDefault(false)
        val scanning = scanningOverride ?: (enabled && hasBtScanPerm() && runCatching { bt.isDiscovering }.getOrDefault(false))
        val adapterName = if (hasBtConnPerm()) runCatching { bt.name }.getOrNull().orEmpty() else ""

        val merged = LinkedHashMap<String, BtDeviceEntry>()
        if (enabled && hasBtConnPerm()) {
            val bonded = runCatching { bt.bondedDevices }.getOrNull().orEmpty()
            for (d in bonded) {
                val addr = (d.address ?: "").uppercase(Locale.US)
                if (addr.isEmpty()) continue
                val cls = when (runCatching { d.bluetoothClass?.majorDeviceClass }.getOrNull()) {
                    BluetoothClass.Device.Major.PHONE -> 1
                    BluetoothClass.Device.Major.AUDIO_VIDEO -> 2
                    BluetoothClass.Device.Major.COMPUTER -> 3
                    BluetoothClass.Device.Major.PERIPHERAL -> 4
                    else -> 0
                }
                merged[addr] = BtDeviceEntry(
                    addr = addr,
                    name = runCatching { d.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: addr,
                    rssi = -58,
                    devClass = cls,
                    paired = true,
                    connected = addr in btAclConnected
                )
            }
        }
        for ((addr, entry) in discoveredBt) {
            if (addr !in merged) merged[addr] = entry
        }
        val list = merged.values.toList()
        NokiaNativeBridge.nativeHalUpdateBtState(
            enabled = enabled,
            scanning = scanning,
            adapterName = adapterName,
            addresses = list.map { it.addr }.toTypedArray(),
            names = list.map { it.name }.toTypedArray(),
            rssis = list.map { it.rssi }.toIntArray(),
            devClasses = list.map { it.devClass }.toIntArray(),
            pairedFlags = list.map { it.paired }.toBooleanArray(),
            connectedFlags = list.map { it.connected }.toBooleanArray()
        )
    }

    fun onBtDeviceDiscovered(dev: BluetoothDevice, rssi: Int, aclConn: Boolean? = null) {
        val addr = (dev.address ?: "").uppercase(Locale.US)
        if (addr.isEmpty()) return
        if (aclConn == true) btAclConnected.add(addr)
        else if (aclConn == false) btAclConnected.remove(addr)
        @SuppressLint("MissingPermission")
        val label = if (hasBtConnPerm()) runCatching { dev.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: addr else addr
        @SuppressLint("MissingPermission")
        val bonded = if (hasBtConnPerm()) runCatching { dev.bondState == BluetoothDevice.BOND_BONDED }.getOrDefault(false) else false
        discoveredBt[addr] = BtDeviceEntry(addr, label, rssi, 0, bonded, addr in btAclConnected)
        syncBtTelemetry()
    }

    fun onBtAvailable(): Boolean = btAdapter() != null

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun onBtSetEnabled(enabled: Boolean): Boolean {
        val bt = btAdapter() ?: return false
        if (!hasBtConnPerm()) {
            onPermissionRequest(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_CONNECT else Manifest.permission.ACCESS_COARSE_LOCATION)
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return if (enabled) openIntent(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else openIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        }
        val ok = runCatching { if (enabled) bt.enable() else bt.disable() }.getOrDefault(false)
        syncBtTelemetry()
        return ok
    }

    fun onBtSetDiscoverable(discoverable: Boolean, timeoutSec: Int): Boolean {
        if (!discoverable) return true
        return openIntent(
            Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, timeoutSec.coerceIn(1, 300))
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun onBtSetName(name: String): Boolean {
        val bt = btAdapter() ?: return false
        if (!hasBtConnPerm()) return false
        val ok = runCatching { bt.setName(name.trim().take(32)) }.getOrDefault(false)
        syncBtTelemetry()
        return ok
    }

    @SuppressLint("MissingPermission")
    fun onBtStartScan(): Boolean {
        val bt = btAdapter() ?: return false
        if (!hasBtScanPerm()) {
            onPermissionRequest(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Manifest.permission.BLUETOOTH_SCAN else Manifest.permission.ACCESS_COARSE_LOCATION)
            return false
        }
        if (!bt.isEnabled) return false
        discoveredBt.clear()
        val ok = runCatching { bt.startDiscovery() }.getOrDefault(false)
        syncBtTelemetry(scanningOverride = ok)
        return ok
    }

    @SuppressLint("MissingPermission")
    fun onBtStopScan() {
        val bt = btAdapter() ?: return
        if (hasBtScanPerm()) runCatching { if (bt.isDiscovering) bt.cancelDiscovery() }
        syncBtTelemetry(scanningOverride = false)
    }

    @SuppressLint("MissingPermission")
    fun onBtPair(addr: String): Boolean {
        val bt = btAdapter() ?: return false
        if (!hasBtConnPerm()) return false
        return runCatching { bt.getRemoteDevice(addr.uppercase(Locale.US)).createBond() }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun onBtUnpair(addr: String): Boolean {
        val bt = btAdapter() ?: return false
        if (!hasBtConnPerm()) return false
        val norm = addr.uppercase(Locale.US)
        val ok = runCatching {
            val dev = bt.getRemoteDevice(norm)
            (dev.javaClass.getMethod("removeBond").invoke(dev) as? Boolean) == true
        }.getOrDefault(false)
        if (ok) {
            btAclConnected.remove(norm)
            discoveredBt.remove(norm)
            syncBtTelemetry()
        }
        return ok
    }

    @SuppressLint("MissingPermission")
    fun onBtConnect(addr: String): Boolean {
        val bt = btAdapter() ?: return false
        if (!hasBtConnPerm()) return false
        val dev = runCatching { bt.getRemoteDevice(addr.uppercase(Locale.US)) }.getOrNull() ?: return false
        bt.getProfileProxy(appContext, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                runCatching { proxy?.javaClass?.getMethod("connect", BluetoothDevice::class.java)?.invoke(proxy, dev) }
                runCatching { if (proxy != null) bt.closeProfileProxy(profile, proxy) }
            }
            override fun onServiceDisconnected(profile: Int) {}
        }, BluetoothProfile.A2DP)
        return true
    }

    @SuppressLint("MissingPermission")
    fun onBtDisconnect(addr: String) {
        btAclConnected.remove(addr.uppercase(Locale.US))
        syncBtTelemetry()
    }

    fun onBtSendFile(addr: String, filePath: String): Boolean {
        val f = File(filePath.removePrefix("file://"))
        if (!f.exists() || !f.isFile) return false
        val uri = runCatching { FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", f) }.getOrNull()
            ?: return false
        val mime = S40FilePicker.guessMimeFromName(f.name)
        val direct = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setPackage("com.android.bluetooth")
        }
        if (openIntent(direct)) return true
        val chooser = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            "Send via Bluetooth"
        )
        return openIntent(chooser)
    }

    // ==================== Wi-Fi & Hotspot HAL ====================

    private fun wifiMgr(): WifiManager? =
        runCatching { appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager }.getOrNull()

    private fun hasWifiPerm(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun syncWifiTelemetry(scanning: Boolean = false) {
        val wm = wifiMgr()
        if (wm == null) {
            NokiaNativeBridge.nativeHalUpdateWifiState(
                false, false, "", emptyArray(), emptyArray(), IntArray(0), IntArray(0), IntArray(0), BooleanArray(0), BooleanArray(0)
            )
            return
        }
        val enabled = runCatching { wm.isWifiEnabled }.getOrDefault(false)
        if (!enabled) {
            NokiaNativeBridge.nativeHalUpdateWifiState(
                false, false, "", emptyArray(), emptyArray(), IntArray(0), IntArray(0), IntArray(0), BooleanArray(0), BooleanArray(0)
            )
            return
        }
        val connRaw = runCatching { wm.connectionInfo?.ssid?.trim()?.trim('"') ?: "" }.getOrDefault("")
        val activeSsid = if (connRaw == "<unknown ssid>") "" else connRaw
        val results = if (hasWifiPerm()) runCatching { wm.scanResults }.getOrNull().orEmpty() else emptyList()
        val ssids = mutableListOf<String>()
        val bssids = mutableListOf<String>()
        val rssis = mutableListOf<Int>()
        val freqs = mutableListOf<Int>()
        val secs = mutableListOf<Int>()
        val saved = mutableListOf<Boolean>()
        val connected = mutableListOf<Boolean>()

        fun parseSec(caps: String?): Int {
            val u = (caps ?: "").uppercase(Locale.US)
            return when {
                u.contains("EAP") -> 5
                u.contains("SAE") || u.contains("WPA3") -> 4
                u.contains("WPA2") || u.contains("RSN") -> 3
                u.contains("WPA") -> 2
                u.contains("WEP") -> 1
                else -> 0
            }
        }

        if (activeSsid.isNotEmpty() && results.none { sr -> extractSsid(sr) == activeSsid }) {
            ssids.add(activeSsid)
            bssids.add(runCatching { wm.connectionInfo?.bssid }.getOrNull().orEmpty())
            rssis.add(runCatching { wm.connectionInfo?.rssi }.getOrNull() ?: -55)
            freqs.add(runCatching { wm.connectionInfo?.frequency }.getOrNull() ?: 2412)
            secs.add(3)
            saved.add(true)
            connected.add(true)
        }
        for (sr in results) {
            val ssid = extractSsid(sr)
            if (ssid.isEmpty()) continue
            val isConn = activeSsid.isNotEmpty() && activeSsid == ssid
            ssids.add(ssid)
            bssids.add(sr.BSSID ?: "")
            rssis.add(sr.level)
            freqs.add(sr.frequency)
            secs.add(parseSec(sr.capabilities))
            saved.add(isConn)
            connected.add(isConn)
        }
        NokiaNativeBridge.nativeHalUpdateWifiState(
            enabled = true,
            scanning = scanning,
            connectedSsid = activeSsid,
            ssids = ssids.toTypedArray(),
            bssids = bssids.toTypedArray(),
            rssis = rssis.toIntArray(),
            freqMhzs = freqs.toIntArray(),
            securities = secs.toIntArray(),
            savedFlags = saved.toBooleanArray(),
            connectedFlags = connected.toBooleanArray()
        )
    }

    @Suppress("DEPRECATION")
    private fun extractSsid(sr: ScanResult): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) sr.wifiSsid?.toString()?.trim()?.trim('"') ?: ""
        else (sr.SSID ?: "").trim().trim('"')

    fun onWifiAvailable(): Boolean = wifiMgr() != null

    @Suppress("DEPRECATION")
    fun onWifiSetEnabled(enabled: Boolean): Boolean {
        val wm = wifiMgr() ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return onHostRequestAction(NokiaNativeBridge.HOST_ACT_OPEN_WIFI_SETTINGS, "", "")
        }
        val ok = runCatching { wm.setWifiEnabled(enabled) }.getOrDefault(false)
        syncWifiTelemetry()
        return ok
    }

    @Suppress("DEPRECATION")
    fun onWifiStartScan(): Boolean {
        val wm = wifiMgr() ?: return false
        if (!hasWifiPerm()) {
            onPermissionRequest(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.NEARBY_WIFI_DEVICES else Manifest.permission.ACCESS_FINE_LOCATION)
            return false
        }
        syncWifiTelemetry(scanning = true)
        val ok = runCatching { wm.startScan() }.getOrDefault(false)
        if (!ok) syncWifiTelemetry(scanning = false)
        return ok
    }

    @Suppress("DEPRECATION")
    fun onWifiConnect(ssid: String, password: String, security: Int): Boolean {
        val wm = wifiMgr() ?: return false
        val clean = ssid.trim()
        if (clean.isEmpty()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val sug = WifiNetworkSuggestion.Builder().setSsid(clean).apply {
                when (security) {
                    4 -> setWpa3Passphrase(password)
                    2, 3 -> setWpa2Passphrase(password)
                    else -> if (password.isNotEmpty()) setWpa2Passphrase(password)
                }
            }.build()
            runCatching { wm.addNetworkSuggestions(listOf(sug)) }
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val spec = WifiNetworkSpecifier.Builder().setSsid(clean).apply {
                when (security) {
                    4 -> setWpa3Passphrase(password)
                    2, 3 -> setWpa2Passphrase(password)
                    else -> if (password.isNotEmpty()) setWpa2Passphrase(password)
                }
            }.build()
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .setNetworkSpecifier(spec)
                .build()
            wifiNetCallback.getAndSet(null)?.let { runCatching { cm.unregisterNetworkCallback(it) } }
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { syncWifiTelemetry() }
                override fun onLost(network: Network) { syncWifiTelemetry() }
            }
            wifiNetCallback.set(cb)
            return runCatching { cm.requestNetwork(req, cb); true }.getOrDefault(false)
        }
        return false
    }

    @Suppress("DEPRECATION")
    fun onWifiDisconnect() {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        wifiNetCallback.getAndSet(null)?.let { runCatching { cm?.unregisterNetworkCallback(it) } }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            runCatching { wifiMgr()?.disconnect() }
        }
        syncWifiTelemetry()
    }

    fun onWifiForget(ssid: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val wm = wifiMgr() ?: return false
            val target = WifiNetworkSuggestion.Builder().setSsid(ssid).build()
            runCatching { wm.removeNetworkSuggestions(listOf(target)) }
        }
        syncWifiTelemetry()
        return true
    }

    fun onHotspotAvailable(): Boolean = wifiMgr() != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun onHotspotSetEnabled(enabled: Boolean, ssid: String, password: String, security: String): Boolean {
        val wm = wifiMgr() ?: return false
        if (!enabled) {
            hotspotReservation.getAndSet(null)?.let { runCatching { it.close() } }
            NokiaNativeBridge.nativeHalUpdateHotspotState(false, 0, "", ssid)
            return true
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !hasWifiPerm()) return false
        hotspotReservation.getAndSet(null)?.let { runCatching { it.close() } }
        return runCatching {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation?) {
                    hotspotReservation.set(reservation)
                    val liveSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        reservation?.softApConfiguration?.ssid ?: ssid
                    } else ssid
                    NokiaNativeBridge.nativeHalUpdateHotspotState(true, 0, "192.168.43.1", liveSsid)
                }
                override fun onStopped() {
                    hotspotReservation.set(null)
                    NokiaNativeBridge.nativeHalUpdateHotspotState(false, 0, "", ssid)
                }
                override fun onFailed(reason: Int) {
                    hotspotReservation.set(null)
                    NokiaNativeBridge.nativeHalUpdateHotspotState(false, 0, "", ssid)
                }
            }, Handler(Looper.getMainLooper()))
            true
        }.getOrDefault(false)
    }

    // ==================== Telephony HAL ====================

    @SuppressLint("MissingPermission", "HardwareIds")
    fun onTelGetImei(): String {
        val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return ""
        return runCatching {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                tm.getImei(0) ?: tm.imei
            } else {
                @Suppress("DEPRECATION")
                tm.deviceId
            }
            raw?.trim()?.takeIf { s -> s.length in 14..17 && s.all { it.isDigit() } }.orEmpty()
        }.getOrDefault("")
    }

    fun onTelPlaceCall(simSlot: Int, number: String): Boolean = number.isNotBlank()

    fun onTelEndCall() = Unit

    fun onTelSendDtmf(digit: Char): Boolean {
        val pair = when (digit) {
            '1' -> 697.0 to 1209.0; '2' -> 697.0 to 1336.0; '3' -> 697.0 to 1477.0
            '4' -> 770.0 to 1209.0; '5' -> 770.0 to 1336.0; '6' -> 770.0 to 1477.0
            '7' -> 852.0 to 1209.0; '8' -> 852.0 to 1336.0; '9' -> 852.0 to 1477.0
            '*' -> 941.0 to 1209.0; '0' -> 941.0 to 1336.0; '#' -> 941.0 to 1477.0
            else -> return false
        }
        scope.launch { playToneBurst(pair.first, 85, 0.24f, pair.second) }
        return true
    }

    fun onTelSendSms(simSlot: Int, number: String, text: String): Boolean = number.isNotBlank()

    // ==================== Clipboard, Share, Accessibility ====================

    fun onClipboardWrite(text: String, isSensitive: Boolean): Int {
        val mgr = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return NokiaNativeBridge.CLIP_UNSUPPORTED
        if (text.isEmpty()) return NokiaNativeBridge.CLIP_EMPTY
        return try {
            val clip = ClipData.newPlainText("Nokia OS", text)
            if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            mgr.setPrimaryClip(clip)
            NokiaNativeBridge.CLIP_OK
        } catch (_: SecurityException) {
            NokiaNativeBridge.CLIP_DENIED
        } catch (_: RuntimeException) {
            NokiaNativeBridge.CLIP_UNSUPPORTED
        }
    }

    fun onClipboardRead(): String {
        val mgr = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        return runCatching {
            if (!mgr.hasPrimaryClip()) return@runCatching ""
            val clip = mgr.primaryClip ?: return@runCatching ""
            if (clip.itemCount <= 0) "" else clip.getItemAt(0).coerceToText(appContext)?.toString().orEmpty()
        }.getOrDefault("")
    }

    fun onClipboardHasText(): Boolean {
        val mgr = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        return runCatching { mgr.hasPrimaryClip() && (mgr.primaryClip?.itemCount ?: 0) > 0 }.getOrDefault(false)
    }

    fun onClipboardClear(): Int {
        val mgr = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return NokiaNativeBridge.CLIP_UNSUPPORTED
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) mgr.clearPrimaryClip()
            else mgr.setPrimaryClip(ClipData.newPlainText("", ""))
            NokiaNativeBridge.CLIP_OK
        } catch (_: SecurityException) {
            NokiaNativeBridge.CLIP_DENIED
        }
    }

    fun onShareText(title: String, text: String): Int {
        if (text.isBlank()) return NokiaNativeBridge.SHARE_EMPTY
        val intent = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                if (title.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
            },
            title.ifBlank { "Share" }
        )
        return if (openIntent(intent)) NokiaNativeBridge.SHARE_OK else NokiaNativeBridge.SHARE_ERROR
    }

    fun onShareUrl(title: String, url: String): Int {
        val clean = url.trim()
        val lower = clean.lowercase(Locale.US)
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            return NokiaNativeBridge.SHARE_INVALID_URL
        }
        return onShareText(title, clean)
    }

    @Suppress("DEPRECATION")
    fun onA11yAnnounce(text: String, priority: Int): Int {
        if (text.isBlank()) return NokiaNativeBridge.A11Y_OK
        val am = appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return NokiaNativeBridge.A11Y_UNSUPPORTED
        if (!am.isEnabled) return NokiaNativeBridge.A11Y_OK
        runCatching {
            val ev = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT).apply {
                packageName = appContext.packageName
                className = NokiaHalHostAdapter::class.java.name
                this.text.add(text)
            }
            am.sendAccessibilityEvent(ev)
        }
        return NokiaNativeBridge.A11Y_OK
    }

    fun onA11ySpeak(text: String, interrupt: Boolean): Int {
        if (!ttsReady || text.isBlank()) return NokiaNativeBridge.A11Y_UNSUPPORTED
        val queueMode = if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val rc = tts?.speak(text, queueMode, null, "nokia_hal_${System.currentTimeMillis()}") ?: TextToSpeech.ERROR
        return if (rc == TextToSpeech.SUCCESS) NokiaNativeBridge.A11Y_OK else NokiaNativeBridge.A11Y_ERROR
    }

    fun onA11yStopSpeaking() {
        runCatching { tts?.stop() }
    }

    // ==================== System Telemetry Sync ====================

    fun pushBatteryFromIntent(intent: Intent? = null) {
        val batIntent = intent ?: appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 88
        val status = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        NokiaNativeBridge.nativeHalSetPowerState(pct, charging)
    }

    @SuppressLint("MissingPermission")
    fun pushSimTelemetry() {
        val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        if (tm == null) {
            NokiaNativeBridge.nativeHalUpdateSimInfo(0, NokiaNativeBridge.SIM_ABSENT, "", 0, 0)
            return
        }
        val carrier = tm.networkOperatorName.orEmpty().ifBlank { tm.simOperatorName.orEmpty() }
        val simState = tm.simState
        val status = when (simState) {
            TelephonyManager.SIM_STATE_READY -> NokiaNativeBridge.SIM_READY
            TelephonyManager.SIM_STATE_PIN_REQUIRED -> NokiaNativeBridge.SIM_PIN_LOCKED
            TelephonyManager.SIM_STATE_PUK_REQUIRED -> NokiaNativeBridge.SIM_PUK_LOCKED
            else -> NokiaNativeBridge.SIM_ABSENT
        }
        val bars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { tm.signalStrength?.level ?: 3 }.getOrDefault(3)
        } else 3
        val count = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tm.activeModemCount.coerceIn(0, 2)
        } else 1
        NokiaNativeBridge.nativeHalUpdateSimInfo(
            0,
            status,
            carrier.ifBlank { if (status == NokiaNativeBridge.SIM_READY) "Nokia GSM" else "" },
            bars.coerceIn(0, 4),
            count.coerceAtLeast(1)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            runCatching {
                val sm = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                    val subs = sm?.activeSubscriptionInfoList.orEmpty()
                    if (subs.size >= 2) {
                        val s2 = subs[1]
                        NokiaNativeBridge.nativeHalUpdateSimInfo(
                            1,
                            NokiaNativeBridge.SIM_READY,
                            s2.carrierName?.toString().orEmpty().ifBlank { "SIM 2" },
                            3,
                            2
                        )
                    }
                }
            }
        }
    }

    fun pushHeadsetTelemetry() {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val plugged = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                dev.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    dev.type == android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    dev.type == android.media.AudioDeviceInfo.TYPE_USB_HEADSET ||
                    dev.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
        }.getOrDefault(false)
        NokiaNativeBridge.nativeHalSetHeadsetPlugged(plugged)
    }

    // ==================== Private Ringtone, Beep & SMTP Helpers ====================

    private fun playRingtone(name: String, kind: String) {
        stopRingtone()
        val resId = when (name) {
            "Alablaster" -> R.raw.rt_alablaster
            "Blue Ice" -> R.raw.rt_blue_ice
            "Desk Phone", "Retro Beep" -> R.raw.rt_desk_phone
            "Destiny" -> R.raw.rt_destiny
            "Espionage" -> R.raw.rt_espionage
            "Everlasting" -> R.raw.rt_everlasting
            "Mars" -> R.raw.rt_mars
            else -> R.raw.rt_nokia_tune
        }
        scope.launch {
            runCatching {
                val afd = appContext.resources.openRawResourceFd(resId) ?: return@launch
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(if (kind == "alarm") AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                    isLooping = (kind == "alarm" || kind == "ring")
                    prepare()
                    start()
                }
                synchronized(playerLock) {
                    runCatching { ringtonePlayer?.release() }
                    ringtonePlayer = mp
                }
            }
        }
    }

    private fun stopRingtone() {
        synchronized(playerLock) {
            runCatching { ringtonePlayer?.stop() }
            runCatching { ringtonePlayer?.release() }
            ringtonePlayer = null
        }
    }

    private fun playToneBurst(freqHz: Double, durationMs: Int, amplitude: Float, secondFreqHz: Double = 0.0) {
        runCatching {
            val sr = 22050
            val count = (sr * durationMs / 1000.0).toInt().coerceAtLeast(1)
            val samples = ShortArray(count)
            val fade = (count * 0.12).toInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val env = when {
                    i < fade -> i.toFloat() / fade
                    i > count - fade -> (count - i).toFloat() / fade
                    else -> 1f
                }
                val wave = if (secondFreqHz > 0.0) {
                    0.5 * (sin(2.0 * PI * i * freqHz / sr) + sin(2.0 * PI * i * secondFreqHz / sr))
                } else {
                    sin(2.0 * PI * i * freqHz / sr)
                }
                samples[i] = (wave * amplitude * env * Short.MAX_VALUE).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 18L)
            track.stop()
            track.release()
        }
    }

    private fun sendSmtpAsync(toEmail: String, rfc5322: String) {
        scope.launch {
            val cfg = runCatching { NokiaNativeBridge.nativeOsGetSmtpConfig() }.getOrNull() ?: return@launch
            if (cfg.size < 7) return@launch
            val fromEmail = cfg[0].trim()
            val host = cfg[2].trim()
            val port = cfg[3].toIntOrNull() ?: 587
            val username = cfg[4].trim().ifBlank { fromEmail }
            val password = cfg[5]
            val sec = cfg[6].toIntOrNull() ?: 0
            if (fromEmail.isEmpty() || host.isEmpty() || toEmail.isBlank()) return@launch

            runCatching {
                val baseSocket = Socket()
                baseSocket.connect(InetSocketAddress(host, port), 12_000)
                baseSocket.soTimeout = 15_000
                var activeSocket: Socket = if (sec == 1) {
                    val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(baseSocket, host, port, true) as SSLSocket
                    ssl.soTimeout = 15_000
                    ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                    ssl.startHandshake()
                    ssl
                } else baseSocket

                activeSocket.use { sock ->
                    var reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                    var writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), StandardCharsets.UTF_8))
                    fun readReply(): Pair<Int, String> {
                        val sb = StringBuilder()
                        var code = -1
                        while (true) {
                            val line = reader.readLine() ?: break
                            sb.append(line).append('\n')
                            val c = line.take(3).toIntOrNull()
                            if (c != null) {
                                code = c
                                if (line.length < 4 || line[3] == ' ') break
                            }
                        }
                        return code to sb.toString()
                    }
                    fun cmd(line: String): Pair<Int, String> {
                        writer.write(line); writer.write("\r\n"); writer.flush()
                        return readReply()
                    }

                    readReply()
                    var ehlo = cmd("EHLO nokia.local")
                    if (sec == 0) {
                        cmd("STARTTLS")
                        val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(activeSocket, host, port, true) as SSLSocket
                        ssl.soTimeout = 15_000
                        ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                        ssl.startHandshake()
                        activeSocket = ssl
                        reader = BufferedReader(InputStreamReader(ssl.getInputStream(), StandardCharsets.UTF_8))
                        writer = BufferedWriter(OutputStreamWriter(ssl.getOutputStream(), StandardCharsets.UTF_8))
                        ehlo = cmd("EHLO nokia.local")
                    }
                    if (password.isNotEmpty()) {
                        if (ehlo.second.contains("PLAIN", ignoreCase = true)) {
                            val raw = "\u0000$username\u0000$password".toByteArray(StandardCharsets.UTF_8)
                            cmd("AUTH PLAIN ${Base64.encodeToString(raw, Base64.NO_WRAP)}")
                        } else {
                            cmd("AUTH LOGIN")
                            cmd(Base64.encodeToString(username.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP))
                            cmd(Base64.encodeToString(password.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP))
                        }
                    }
                    cmd("MAIL FROM:<$fromEmail>")
                    cmd("RCPT TO:<${toEmail.trim()}>")
                    cmd("DATA")
                    writer.write(rfc5322)
                    if (!rfc5322.endsWith("\r\n")) writer.write("\r\n")
                    writer.write(".\r\n"); writer.flush()
                    readReply()
                    runCatching { cmd("QUIT") }
                }
            }
        }
    }
}
