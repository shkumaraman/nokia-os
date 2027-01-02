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
import android.location.Location
import android.location.LocationManager
import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.SoundPool
import android.media.audiofx.Equalizer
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
import android.os.HandlerThread
import android.os.Looper
import android.os.PersistableBundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.telecom.TelecomManager
import android.telephony.SmsManager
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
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

data class HostBrowserConfig(
    val jsEnabled: Boolean = true,
    val imagesEnabled: Boolean = true,
    val popupBlock: Boolean = true,
    val desktopMode: Boolean = false
)

sealed interface HostSurfaceCommand {
    data class CapturePhoto(val outPath: String) : HostSurfaceCommand
    data class StartRecording(val outPath: String) : HostSurfaceCommand
    data object StopRecording : HostSurfaceCommand
    data class PauseRecording(val paused: Boolean) : HostSurfaceCommand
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

    private val _browserConfig = MutableStateFlow(HostBrowserConfig())
    val browserConfig: StateFlow<HostBrowserConfig> = _browserConfig.asStateFlow()

    private val _commands = MutableSharedFlow<HostSurfaceCommand>(extraBufferCapacity = 32)
    val commands: SharedFlow<HostSurfaceCommand> = _commands.asSharedFlow()

    private val _torchOn = MutableStateFlow(false)
    val torchOn: StateFlow<Boolean> = _torchOn.asStateFlow()

    private val _brightnessPct = MutableStateFlow(85)
    val brightnessPct: StateFlow<Int> = _brightnessPct.asStateFlow()

    private val playerLock = Any()
    private var mediaPlayer: MediaPlayer? = null
    private var ringtonePlayer: MediaPlayer? = null
    private var audioEqualizer: Equalizer? = null
    private var eqPresetIndex: Int = 0
    private var audioProgressJob: Job? = null
    private var activeMediaKind: Int = NokiaNativeBridge.MEDIA_KIND_AUDIO
    private var audioVolumePercent: Int = 80
    private var audioMuted: Boolean = false

    private val recLock = Any()
    private var audioRecord: AudioRecord? = null
    private var recJob: Job? = null
    private val recRunning = AtomicBoolean(false)
    private val recPaused = AtomicBoolean(false)
    private val recPeakAmp = AtomicInteger(0)
    private var recOutputFile: File? = null
    private var recDataBytes: Long = 0L

    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false

    private val btAclConnected = ConcurrentHashMap.newKeySet<String>()
    private val discoveredBt = ConcurrentHashMap<String, BtDeviceEntry>()
    private val wifiNetCallback = AtomicReference<ConnectivityManager.NetworkCallback?>(null)
    private val hotspotReservation = AtomicReference<WifiManager.LocalOnlyHotspotReservation?>(null)
    private val ioExecutor: ExecutorService = Executors.newCachedThreadPool()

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

    private val tonePoolLock = Any()
    private var tonePool: SoundPool? = null
    private val keyToneIds = ConcurrentHashMap<String, Int>()
    private val keyToneLoaded = ConcurrentHashMap.newKeySet<Int>()

    fun warmUpKeypadTones() {
        ensureTonePoolReady()
    }

    private fun ensureTonePoolReady() {
        synchronized(tonePoolLock) {
            if (tonePool != null) return
            val pool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) keyToneLoaded.add(sampleId)
            }
            tonePool = pool
            scope.launch {
                val toneDir = File(appContext.cacheDir, "nokia_tones").apply { mkdirs() }
                val specs = listOf(
                    "1" to (697.0 to 1209.0), "2" to (697.0 to 1336.0), "3" to (697.0 to 1477.0),
                    "4" to (770.0 to 1209.0), "5" to (770.0 to 1336.0), "6" to (770.0 to 1477.0),
                    "7" to (852.0 to 1209.0), "8" to (852.0 to 1336.0), "9" to (852.0 to 1477.0),
                    "*" to (941.0 to 1209.0), "0" to (941.0 to 1336.0), "#" to (941.0 to 1477.0)
                )
                for ((tag, pair) in specs) {
                    val name = when (tag) {
                        "*" -> "dtmf_star.wav"
                        "#" -> "dtmf_hash.wav"
                        else -> "dtmf_$tag.wav"
                    }
                    val wavFile = File(toneDir, name)
                    if (!wavFile.exists() || wavFile.length() <= 44L) {
                        writeDtmfWav(wavFile, pair.first, pair.second, durationMs = 68)
                    }
                    val id = synchronized(tonePoolLock) {
                        if (tonePool !== pool) return@launch
                        runCatching { pool.load(wavFile.absolutePath, 1) }.getOrDefault(0)
                    }
                    if (id > 0) keyToneIds[tag] = id
                }
                val clickFile = File(toneDir, "key_click.wav")
                if (!clickFile.exists() || clickFile.length() <= 44L) {
                    writeSoftClickWav(clickFile, durationMs = 24)
                }
                val clickId = synchronized(tonePoolLock) {
                    if (tonePool !== pool) return@launch
                    runCatching { pool.load(clickFile.absolutePath, 1) }.getOrDefault(0)
                }
                if (clickId > 0) keyToneIds["nav"] = clickId
            }
        }
    }

    private fun writeWavPcm16(outFile: File, sampleRate: Int, samples: ShortArray) {
        val dataBytes = samples.size * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(StandardCharsets.US_ASCII))
        buf.putInt(36 + dataBytes)
        buf.put("WAVE".toByteArray(StandardCharsets.US_ASCII))
        buf.put("fmt ".toByteArray(StandardCharsets.US_ASCII))
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(1) // Mono
        buf.putInt(sampleRate)
        buf.putInt(sampleRate * 2)
        buf.putShort(2) // Block align
        buf.putShort(16) // Bits per sample
        buf.put("data".toByteArray(StandardCharsets.US_ASCII))
        buf.putInt(dataBytes)
        for (s in samples) buf.putShort(s)
        runCatching { FileOutputStream(outFile).use { it.write(buf.array()) } }
    }

    private fun writeDtmfWav(outFile: File, fLow: Double, fHigh: Double, durationMs: Int) {
        val sr = 22050
        val count = (sr * durationMs / 1000.0).toInt().coerceAtLeast(1)
        val samples = ShortArray(count)
        val attack = (sr * 0.005).toInt().coerceAtLeast(1)
        val release = (sr * 0.010).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val env = when {
                i < attack -> 0.5 * (1.0 - cos(PI * i / attack))
                i > count - release -> 0.5 * (1.0 - cos(PI * (count - i) / release))
                else -> 1.0
            }
            val wave = 0.5 * (sin(2.0 * PI * i * fLow / sr) + sin(2.0 * PI * i * fHigh / sr))
            samples[i] = (wave * 0.85 * env * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        writeWavPcm16(outFile, sr, samples)
    }

    private fun writeSoftClickWav(outFile: File, durationMs: Int) {
        val sr = 22050
        val count = (sr * durationMs / 1000.0).toInt().coerceAtLeast(1)
        val samples = ShortArray(count)
        val attack = (sr * 0.0015).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val t = i.toDouble() / sr
            val env = (if (i < attack) i.toDouble() / attack else 1.0) * exp(-t * 145.0)
            val body = 0.72 * sin(2.0 * PI * 1160.0 * t) + 0.28 * sin(2.0 * PI * 2120.0 * t)
            samples[i] = (body * 0.70 * env * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        writeWavPcm16(outFile, sr, samples)
    }

    private fun playKeyTone(toneTag: String, level: Int) {
        ensureTonePoolReady()
        val vol = when (level.coerceIn(0, 3)) {
            0 -> return
            1 -> 0.30f
            2 -> 0.52f
            else -> 0.78f
        }
        val key = if (keyToneIds.containsKey(toneTag)) toneTag else "nav"
        val soundId = keyToneIds[key] ?: 0
        val played = synchronized(tonePoolLock) {
            val pool = tonePool
            if (pool != null && soundId > 0 && keyToneLoaded.contains(soundId)) {
                runCatching { pool.play(soundId, vol, vol, 1, 0, 1f) }.getOrDefault(0) != 0
            } else {
                false
            }
        }
        if (played) return
        val pair = dtmfFreqPair(toneTag)
        scope.launch {
            if (pair != null) {
                playToneBurst(pair.first, 64, vol * 0.42f, pair.second)
            } else {
                playToneBurst(1160.0, 22, vol * 0.32f)
            }
        }
    }

    private fun dtmfFreqPair(tag: String): Pair<Double, Double>? = when (tag) {
        "1" -> 697.0 to 1209.0; "2" -> 697.0 to 1336.0; "3" -> 697.0 to 1477.0
        "4" -> 770.0 to 1209.0; "5" -> 770.0 to 1336.0; "6" -> 770.0 to 1477.0
        "7" -> 852.0 to 1209.0; "8" -> 852.0 to 1336.0; "9" -> 852.0 to 1477.0
        "*" -> 941.0 to 1209.0; "0" -> 941.0 to 1336.0; "#" -> 941.0 to 1477.0
        else -> null
    }

    fun hasBootHandshakeVideo(): Boolean {
        val rawId = appContext.resources.getIdentifier("boot_handshake", "raw", appContext.packageName)
        if (rawId != 0) return true
        val hasAsset = runCatching {
            appContext.assets.openFd("boot/boot_handshake.mp4").use { it.length > 0L }
        }.getOrDefault(false)
        if (hasAsset) return true
        val internalFile = File(appContext.filesDir, "nokia_fs/boot_handshake.mp4")
        return internalFile.exists() && internalFile.length() > 0L
    }

    fun openBootHandshakeVideoFd(): AssetFileDescriptor? {
        val rawId = appContext.resources.getIdentifier("boot_handshake", "raw", appContext.packageName)
        if (rawId != 0) {
            return runCatching { appContext.resources.openRawResourceFd(rawId) }.getOrNull()
        }
        return runCatching { appContext.assets.openFd("boot/boot_handshake.mp4") }.getOrNull()
    }

    fun bootHandshakeVideoFilePath(): String? {
        val internalFile = File(appContext.filesDir, "nokia_fs/boot_handshake.mp4")
        return if (internalFile.exists() && internalFile.length() > 0L) internalFile.absolutePath else null
    }

    fun release() {
        onAudioRecStop()
        audioProgressJob?.cancel()
        synchronized(tonePoolLock) {
            runCatching { tonePool?.release() }
            tonePool = null
            keyToneIds.clear()
            keyToneLoaded.clear()
        }
        synchronized(playerLock) {
            runCatching { audioEqualizer?.release() }
            audioEqualizer = null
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
        runCatching { ioExecutor.shutdownNow() }
    }

    private fun <T> runOnWorker(timeoutMs: Long, fallback: T, block: () -> T): T {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            return runCatching(block).getOrDefault(fallback)
        }
        return runCatching {
            ioExecutor.submit(block).get(timeoutMs, TimeUnit.MILLISECONDS)
        }.getOrDefault(fallback)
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
            NokiaNativeBridge.HOST_ACT_PLAY_KEY_TONE -> {
                playKeyTone(arg1, arg2.toIntOrNull() ?: 2)
                true
            }
            NokiaNativeBridge.HOST_ACT_HAS_BOOT_VIDEO -> {
                hasBootHandshakeVideo()
            }
            NokiaNativeBridge.HOST_ACT_BROWSER_CMD -> {
                if (arg1 == "config") {
                    val map = arg2.split(";").mapNotNull { entry ->
                        val kv = entry.split("=", limit = 2)
                        if (kv.size == 2) kv[0] to (kv[1] == "1") else null
                    }.toMap()
                    val cur = _browserConfig.value
                    _browserConfig.value = cur.copy(
                        jsEnabled = map["js"] ?: cur.jsEnabled,
                        imagesEnabled = map["img"] ?: cur.imagesEnabled,
                        popupBlock = map["popup"] ?: cur.popupBlock,
                        desktopMode = map["desktop"] ?: cur.desktopMode
                    )
                } else {
                    _commands.tryEmit(HostSurfaceCommand.BrowserAction(arg1))
                }
                true
            }
            NokiaNativeBridge.HOST_ACT_SEND_USSD -> {
                scope.launch { onTelSendUssd(0, arg1) }
                true
            }
            NokiaNativeBridge.HOST_ACT_SEND_MMS -> {
                val parts = arg2.split("|", limit = 3)
                val att = parts.getOrNull(0).orEmpty()
                val mime = parts.getOrNull(1).orEmpty()
                val body = parts.getOrNull(2).orEmpty()
                onTelSendMms(0, arg1, body, att, mime)
            }
            NokiaNativeBridge.HOST_ACT_SYNC_IMAP -> {
                val meta = arg2.split("|", limit = 2)
                val user = meta.getOrNull(0).orEmpty()
                val pass = meta.getOrNull(1).orEmpty()
                scope.launch { onMailSyncImap(arg1, 993, user, pass, 15) }
                true
            }
            NokiaNativeBridge.HOST_ACT_CHECK_UPDATE -> {
                val url = arg1.trim()
                if (!url.startsWith("https://", ignoreCase = true)) {
                    false
                } else {
                    scope.launch { checkUpdateEndpoint(url, arg2) }
                    true
                }
            }
            NokiaNativeBridge.HOST_ACT_FETCH_RADIO_DIR -> {
                scope.launch { onRadioFetchDirectory(arg1, arg2) }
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
            runCatching { audioEqualizer?.release() }
            audioEqualizer = null
            runCatching { mediaPlayer?.stop() }
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
        }
    }

    @SuppressLint("MissingPermission")
    fun onAudioRecStart(outPath: String): Boolean {
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onPermissionRequest(Manifest.permission.RECORD_AUDIO)
            return false
        }
        onAudioRecStop()
        val cleanPath = outPath.removePrefix("file://").trim()
        if (cleanPath.isEmpty()) return false
        val outFile = File(cleanPath)
        runCatching { outFile.parentFile?.mkdirs() }
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val bufBytes = (minBuf * 2).coerceAtLeast(4096)
        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufBytes
            )
        }.getOrNull() ?: return false
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            return false
        }
        return try {
            FileOutputStream(outFile).use { fos ->
                fos.write(ByteArray(44))
            }
            synchronized(recLock) {
                audioRecord = recorder
                recOutputFile = outFile
                recDataBytes = 0L
                recPaused.set(false)
                recPeakAmp.set(0)
                recRunning.set(true)
            }
            recorder.startRecording()
            recJob = scope.launch {
                val pcm = ShortArray(bufBytes / 2)
                val raw = ByteArray(pcm.size * 2)
                runCatching {
                    FileOutputStream(outFile, true).use { fos ->
                        while (recRunning.get() && isActive) {
                            val read = recorder.read(pcm, 0, pcm.size)
                            if (read > 0 && !recPaused.get()) {
                                var peak = 0
                                for (i in 0 until read) {
                                    val s = pcm[i].toInt()
                                    val a = abs(s)
                                    if (a > peak) peak = a
                                    raw[i * 2] = (s and 0xFF).toByte()
                                    raw[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                                }
                                fos.write(raw, 0, read * 2)
                                synchronized(recLock) {
                                    recDataBytes += (read * 2).toLong()
                                }
                                recPeakAmp.set(((peak * 100) / 32767).coerceIn(0, 100))
                            } else if (recPaused.get()) {
                                recPeakAmp.set(0)
                                if (read <= 0) delay(40L)
                            }
                        }
                        fos.flush()
                    }
                }
            }
            true
        } catch (_: Throwable) {
            runCatching { recorder.release() }
            synchronized(recLock) {
                audioRecord = null
                recRunning.set(false)
            }
            false
        }
    }

    fun onAudioRecPause(paused: Boolean): Boolean {
        if (!recRunning.get()) return false
        recPaused.set(paused)
        if (paused) recPeakAmp.set(0)
        return true
    }

    fun onAudioRecStop(): Boolean {
        val wasRunning = recRunning.getAndSet(false)
        recPaused.set(false)
        recPeakAmp.set(0)
        val rec: AudioRecord?
        val outFile: File?
        val job: Job?
        synchronized(recLock) {
            rec = audioRecord
            audioRecord = null
            outFile = recOutputFile
            recOutputFile = null
            job = recJob
            recJob = null
        }
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        if (job != null) {
            val done = CountDownLatch(1)
            job.invokeOnCompletion { done.countDown() }
            runCatching { done.await(800L, TimeUnit.MILLISECONDS) }
            job.cancel()
        }
        if (outFile != null && outFile.exists()) {
            val dataLen = (outFile.length() - 44L).coerceAtLeast(0L)
            patchWavHeader(outFile, 16000, 1, 16, dataLen)
        }
        return wasRunning || outFile != null
    }

    fun onAudioRecAmplitude(): Int {
        return if (recRunning.get() && !recPaused.get()) recPeakAmp.get() else 0
    }

    fun onAudioSetEqPreset(presetIndex: Int): Boolean {
        eqPresetIndex = presetIndex.coerceIn(0, 6)
        return synchronized(playerLock) {
            val mp = mediaPlayer ?: return@synchronized true
            applyEqualizerLocked(mp)
        }
    }

    private fun applyEqualizerLocked(mp: MediaPlayer): Boolean {
        return runCatching {
            val eq = audioEqualizer ?: Equalizer(0, mp.audioSessionId).also { audioEqualizer = it }
            eq.enabled = true
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minLv = range[0].toInt()
            val maxLv = range[1].toInt()
            val profile = when (eqPresetIndex) {
                1 -> intArrayOf(-100, 200, 350, 200, -100)
                2 -> intArrayOf(300, 150, -100, 200, 350)
                3 -> intArrayOf(250, 100, -100, 150, 250)
                4 -> intArrayOf(300, 200, -100, 200, 250)
                5 -> intArrayOf(500, 350, 0, -50, -50)
                6 -> intArrayOf(-200, 100, 400, 250, -100)
                else -> intArrayOf(0, 0, 0, 0, 0)
            }
            for (b in 0 until bands) {
                val pIdx = ((b * profile.size) / bands.coerceAtLeast(1)).coerceIn(0, profile.lastIndex)
                val target = profile[pIdx].coerceIn(minLv, maxLv).toShort()
                eq.setBandLevel(b.toShort(), target)
            }
            true
        }.getOrDefault(false)
    }

    private fun patchWavHeader(file: File, sampleRate: Int, channels: Int, bitsPerSample: Int, dataBytes: Long) {
        runCatching {
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val riffSize = dataBytes + 36L
            val h = ByteArray(44)
            "RIFF".toByteArray(StandardCharsets.US_ASCII).copyInto(h, 0)
            writeLeInt(h, 4, riffSize.toInt())
            "WAVE".toByteArray(StandardCharsets.US_ASCII).copyInto(h, 8)
            "fmt ".toByteArray(StandardCharsets.US_ASCII).copyInto(h, 12)
            writeLeInt(h, 16, 16)
            writeLeShort(h, 20, 1)
            writeLeShort(h, 22, channels)
            writeLeInt(h, 24, sampleRate)
            writeLeInt(h, 28, byteRate)
            writeLeShort(h, 32, blockAlign)
            writeLeShort(h, 34, bitsPerSample)
            "data".toByteArray(StandardCharsets.US_ASCII).copyInto(h, 36)
            writeLeInt(h, 40, dataBytes.toInt())
            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(0L)
                raf.write(h)
            }
        }
    }

    private fun writeLeInt(buf: ByteArray, off: Int, v: Int) {
        buf[off] = (v and 0xFF).toByte()
        buf[off + 1] = ((v shr 8) and 0xFF).toByte()
        buf[off + 2] = ((v shr 16) and 0xFF).toByte()
        buf[off + 3] = ((v shr 24) and 0xFF).toByte()
    }

    private fun writeLeShort(buf: ByteArray, off: Int, v: Int) {
        buf[off] = (v and 0xFF).toByte()
        buf[off + 1] = ((v shr 8) and 0xFF).toByte()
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

    fun onUsbSetMode(mode: Int): Boolean {
        return when (mode) {
            NokiaNativeBridge.USB_MODE_NONE, NokiaNativeBridge.USB_MODE_CHARGE_ONLY -> true
            NokiaNativeBridge.USB_MODE_MASS_STORAGE, NokiaNativeBridge.USB_MODE_PTP -> {
                openIntent(Intent("android.settings.USB_SETTINGS")) ||
                    openIntent(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
            }
            else -> false
        }
    }

    // ==================== Media & Radio HAL ====================

    fun onMediaOpen(path: String, kind: Int): Boolean {
        activeMediaKind = kind
        if (kind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoOpen(path))
            return true
        }
        audioProgressJob?.cancel()
        synchronized(playerLock) {
            runCatching { audioEqualizer?.release() }
            audioEqualizer = null
            runCatching { mediaPlayer?.stop() }
            runCatching { mediaPlayer?.release() }
            mediaPlayer = null
        }
        val cleanPath = path.removePrefix("file://")
        val f = File(cleanPath)
        if (!f.exists() || f.length() == 0L) return false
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
                    audioProgressJob?.cancel()
                    val durMs = runCatching { duration.toLong() }.getOrDefault(0L)
                    scope.launch {
                        NokiaNativeBridge.updateHostSurfaceStatus(
                            NokiaNativeBridge.MEDIA_STOPPED,
                            0L,
                            durMs,
                            ""
                        )
                    }
                }
                setOnErrorListener { _, what, extra ->
                    audioProgressJob?.cancel()
                    scope.launch {
                        NokiaNativeBridge.updateHostSurfaceStatus(
                            NokiaNativeBridge.MEDIA_ERROR,
                            0L,
                            0L,
                            "Playback error ($what/$extra)"
                        )
                    }
                    true
                }
            }
            val durMs = runCatching { mp.duration.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
            synchronized(playerLock) {
                runCatching { audioEqualizer?.release() }
                audioEqualizer = null
                runCatching { mediaPlayer?.release() }
                mediaPlayer = mp
                if (eqPresetIndex != 0) applyEqualizerLocked(mp)
            }
            scope.launch {
                val stillPaused = synchronized(playerLock) {
                    mediaPlayer === mp && !runCatching { mp.isPlaying }.getOrDefault(false)
                }
                if (stillPaused) {
                    NokiaNativeBridge.updateHostSurfaceStatus(
                        NokiaNativeBridge.MEDIA_PAUSED,
                        0L,
                        durMs,
                        ""
                    )
                }
            }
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
        val pausedInfo = synchronized(playerLock) {
            runCatching {
                val mp = mediaPlayer ?: return@synchronized null
                if (mp.isPlaying) mp.pause()
                Triple(
                    mp,
                    mp.currentPosition.toLong().coerceAtLeast(0L),
                    mp.duration.toLong().coerceAtLeast(0L)
                )
            }.getOrNull()
        } ?: return false
        scope.launch {
            val (mp, posMs, durMs) = pausedInfo
            val stillPaused = synchronized(playerLock) {
                mediaPlayer === mp && !runCatching { mp.isPlaying }.getOrDefault(false)
            }
            if (stillPaused) {
                NokiaNativeBridge.updateHostSurfaceStatus(
                    NokiaNativeBridge.MEDIA_PAUSED,
                    posMs,
                    durMs,
                    ""
                )
            }
        }
        return true
    }

    fun onMediaStop() {
        if (activeMediaKind == NokiaNativeBridge.MEDIA_KIND_VIDEO) {
            _commands.tryEmit(HostSurfaceCommand.VideoStop)
            return
        }
        onAudioStop()
        scope.launch {
            NokiaNativeBridge.updateHostSurfaceStatus(NokiaNativeBridge.MEDIA_STOPPED, 0L, 0L, "")
        }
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
                if (snapshot == null || !isActive) break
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
        activeMediaKind = 0
        scope.launch {
            var mp: MediaPlayer? = null
            runCatching {
                mp = MediaPlayer().apply {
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
                    setOnCompletionListener { finished ->
                        synchronized(playerLock) {
                            if (mediaPlayer === finished) {
                                runCatching { finished.release() }
                                mediaPlayer = null
                            }
                        }
                    }
                    setOnErrorListener { failed, _, _ ->
                        synchronized(playerLock) {
                            if (mediaPlayer === failed) {
                                runCatching { failed.release() }
                                mediaPlayer = null
                            }
                        }
                        true
                    }
                    prepareAsync()
                }
                synchronized(playerLock) {
                    runCatching { audioEqualizer?.release() }
                    audioEqualizer = null
                    runCatching { mediaPlayer?.stop() }
                    runCatching { mediaPlayer?.release() }
                    mediaPlayer = mp
                }
            }.onFailure {
                runCatching { mp?.release() }
            }
        }
        return true
    }

    fun onRadioStopStream() {
        onAudioStop()
    }

    fun onRadioFetchDirectory(country: String, query: String): String {
        return runOnWorker(8_000L, "") {
            val urlStr = if (country.isNotBlank() || query.isNotBlank()) {
                val c = URLEncoder.encode(country.trim(), "UTF-8")
                val q = URLEncoder.encode(query.trim(), "UTF-8")
                "https://de1.api.radio-browser.info/json/stations/search?limit=12&order=votes&reverse=true&hidebroken=true&countrycode=$c&name=$q"
            } else {
                "https://de1.api.radio-browser.info/json/stations/topvote/12"
            }
            val conn = (URL(urlStr).openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "NokiaOS/1.0")
            }
            try {
                if (conn.responseCode !in 200..299) return@runOnWorker ""
                val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                val arr = JSONArray(body)
                val out = JSONArray()
                val limit = arr.length().coerceAtMost(12)
                for (i in 0 until limit) {
                    val item = arr.optJSONObject(i) ?: continue
                    val name = item.optString("name").trim()
                    val url = item.optString("url_resolved").trim().ifBlank { item.optString("url").trim() }
                    if (name.isNotEmpty() && url.startsWith("https://", ignoreCase = true)) {
                        out.put(JSONObject().put("name", name.take(36)).put("url_resolved", url))
                    }
                }
                if (out.length() == 0) "" else out.toString()
            } finally {
                conn.disconnect()
            }
        }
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

    @Suppress("unused")
    fun onCamPauseRec(paused: Boolean): Boolean {
        _commands.tryEmit(HostSurfaceCommand.PauseRecording(paused))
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
        val norm = addr.uppercase(Locale.US)
        btAclConnected.remove(norm)
        val bt = btAdapter()
        if (bt != null && hasBtConnPerm() && norm.isNotEmpty()) {
            val dev = runCatching { bt.getRemoteDevice(norm) }.getOrNull()
            if (dev != null) {
                for (profileId in intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
                    runCatching {
                        bt.getProfileProxy(appContext, object : BluetoothProfile.ServiceListener {
                            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                                runCatching {
                                    proxy?.javaClass?.getMethod("disconnect", BluetoothDevice::class.java)?.invoke(proxy, dev)
                                }
                                runCatching { if (proxy != null) bt.closeProfileProxy(profile, proxy) }
                            }
                            override fun onServiceDisconnected(profile: Int) {}
                        }, profileId)
                    }
                }
            }
        }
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

    @SuppressLint("MissingPermission")
    fun onTelPlaceCall(simSlot: Int, number: String): Boolean {
        val clean = number.trim()
        if (clean.isEmpty()) return false
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            onPermissionRequest(Manifest.permission.CALL_PHONE)
            return false
        }
        val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(clean)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("com.android.phone.extra.slot", simSlot.coerceIn(0, 1))
        }
        return openIntent(intent)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun onTelEndCall() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
                onPermissionRequest(Manifest.permission.ANSWER_PHONE_CALLS)
                return
            }
            val telecom = appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return
            runCatching { telecom.endCall() }
        }
    }

    fun onTelSendDtmf(digit: Char): Boolean {
        val tag = digit.toString()
        if (dtmfFreqPair(tag) == null) return false
        playKeyTone(tag, 3)
        return true
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun onTelSendSms(simSlot: Int, number: String, text: String): Boolean {
        val clean = number.trim()
        if (clean.isEmpty() || text.isEmpty()) return false
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            onPermissionRequest(Manifest.permission.SEND_SMS)
            return false
        }
        return runCatching {
            val sms = resolveSmsManager(simSlot) ?: return@runCatching false
            val parts = sms.divideMessage(text)
            if (parts.size > 1) sms.sendMultipartTextMessage(clean, null, parts, null, null)
            else sms.sendTextMessage(clean, null, text, null, null)
            true
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun resolveSmsManager(simSlot: Int): SmsManager? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1 &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        ) {
            val sm = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val sub = sm?.activeSubscriptionInfoList?.getOrNull(simSlot)
            if (sub != null) {
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    appContext.getSystemService(SmsManager::class.java)?.createForSubscriptionId(sub.subscriptionId)
                } else {
                    SmsManager.getSmsManagerForSubscriptionId(sub.subscriptionId)
                }
            }
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(SmsManager::class.java)
        } else {
            SmsManager.getDefault()
        }
    }

    @SuppressLint("MissingPermission")
    fun onTelSendUssd(simSlot: Int, code: String): String {
        val clean = code.trim()
        if (clean.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return ""
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            onPermissionRequest(Manifest.permission.CALL_PHONE)
            return ""
        }
        var tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return ""
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            val sm = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val sub = sm?.activeSubscriptionInfoList?.getOrNull(simSlot)
            if (sub != null) tm = tm.createForSubscriptionId(sub.subscriptionId)
        }
        val latch = CountDownLatch(1)
        val result = AtomicReference("")
        val ht = HandlerThread("nokia-ussd").apply { start() }
        try {
            val ok = runCatching {
                tm.sendUssdRequest(
                    clean,
                    object : TelephonyManager.UssdResponseCallback() {
                        override fun onReceiveUssdResponse(
                            telephonyManager: TelephonyManager?,
                            request: String?,
                            response: CharSequence?
                        ) {
                            result.set(response?.toString().orEmpty())
                            latch.countDown()
                        }
                        override fun onReceiveUssdResponseFailed(
                            telephonyManager: TelephonyManager?,
                            request: String?,
                            failureCode: Int
                        ) {
                            latch.countDown()
                        }
                    },
                    Handler(ht.looper)
                )
                true
            }.getOrDefault(false)
            if (!ok) return ""
            runCatching { latch.await(4500L, TimeUnit.MILLISECONDS) }
            return result.get()
        } finally {
            runCatching { ht.quitSafely() }
        }
    }

    fun onTelSendMms(simSlot: Int, number: String, text: String, attPath: String, mime: String): Boolean {
        val dest = number.trim()
        val body = text.trim()
        val cleanAtt = attPath.removePrefix("file://").trim()
        if (dest.isEmpty() && body.isEmpty() && cleanAtt.isEmpty()) return false
        if (cleanAtt.isNotEmpty()) {
            val orig = File(cleanAtt)
            if (!orig.exists() || !orig.isFile) return false
            val authority = "${appContext.packageName}.fileprovider"
            val streamUri = runCatching {
                FileProvider.getUriForFile(appContext, authority, orig)
            }.getOrNull() ?: runCatching {
                val staged = File(File(appContext.cacheDir, "bt_share").apply { mkdirs() }, orig.name)
                orig.copyTo(staged, overwrite = true)
                FileProvider.getUriForFile(appContext, authority, staged)
            }.getOrNull() ?: return false
            val resolvedMime = mime.trim().ifBlank { S40FilePicker.guessMimeFromName(orig.name) }
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                if (dest.isNotEmpty()) putExtra("address", dest)
                if (body.isNotEmpty()) {
                    putExtra("sms_body", body)
                    putExtra(Intent.EXTRA_TEXT, body)
                }
                putExtra(Intent.EXTRA_STREAM, streamUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            return openIntent(Intent.createChooser(sendIntent, "Send MMS"))
        }
        val smsUri = Uri.parse("smsto:${Uri.encode(dest)}")
        val textIntent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
            if (body.isNotEmpty()) putExtra("sms_body", body)
        }
        return openIntent(textIntent)
    }

    fun onTelSetCallDivert(simSlot: Int, mode: Int, enabled: Boolean, target: String): Boolean {
        if (mode == 4) {
            return onTelSendUssd(simSlot, "##002#").isNotEmpty()
        }
        val code = when (mode) {
            0 -> "21"
            1 -> "67"
            2 -> "61"
            3 -> "62"
            else -> return false
        }
        val mmi = if (enabled) {
            val cleanTarget = target.filter { it.isDigit() || it == '+' }
            if (cleanTarget.isEmpty()) return false
            "**$code*$cleanTarget#"
        } else {
            "##$code#"
        }
        return onTelSendUssd(simSlot, mmi).isNotEmpty()
    }

    fun onTelSetCallBarring(simSlot: Int, mode: Int, enabled: Boolean, pin: String): Boolean {
        val cleanPin = pin.filter { it.isDigit() }
        if (cleanPin.length < 4) return false
        val code = when (mode) {
            0 -> "33"
            1 -> "35"
            2 -> "331"
            3 -> "351"
            else -> return false
        }
        val prefix = if (enabled) "*" else "#"
        return onTelSendUssd(simSlot, "$prefix$code*$cleanPin#").isNotEmpty()
    }

    fun onMailSendSmtp(
        host: String,
        port: Int,
        sec: Int,
        user: String,
        pass: String,
        from: String,
        to: String,
        rfc: String
    ): Boolean {
        return runOnWorker(15_000L, false) {
            sendSmtpSync(host, port, sec, user, pass, from, to, rfc)
        }
    }

    fun onMailSyncImap(host: String, port: Int, user: String, pass: String, maxMsgs: Int): String {
        val h = sanitizeHeader(host)
        val u = sanitizeHeader(user)
        if (h.isEmpty() || u.isEmpty() || pass.isEmpty()) return ""
        val p = if (port in 1..65535) port else 993
        val limit = maxMsgs.coerceIn(1, 30)
        return runOnWorker(12_000L, "") {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sock = factory.createSocket() as SSLSocket
            sock.connect(InetSocketAddress(h, p), 8_000)
            sock.soTimeout = 10_000
            sock.sslParameters = sock.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            sock.startHandshake()
            sock.use { s ->
                val reader = BufferedReader(InputStreamReader(s.inputStream, StandardCharsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(s.outputStream, StandardCharsets.UTF_8))
                fun sendTag(tag: String, cmd: String): List<String> {
                    writer.write("$tag $cmd\r\n")
                    writer.flush()
                    val lines = mutableListOf<String>()
                    while (true) {
                        val line = reader.readLine() ?: break
                        lines.add(line)
                        if (line.startsWith("$tag ")) break
                    }
                    return lines
                }
                fun imapQuote(v: String): String = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "") + "\""
                reader.readLine()
                val loginResp = sendTag("A1", "LOGIN ${imapQuote(u)} ${imapQuote(pass)}")
                if (loginResp.lastOrNull()?.contains(" OK", ignoreCase = true) != true) return@runOnWorker ""
                val selResp = sendTag("A2", "SELECT INBOX")
                var exists = 0
                for (l in selResp) {
                    val m = Regex("""^\*\s+(\d+)\s+EXISTS""", RegexOption.IGNORE_CASE).find(l)
                    if (m != null) exists = m.groupValues[1].toIntOrNull() ?: 0
                }
                if (exists <= 0) {
                    runCatching { sendTag("A4", "LOGOUT") }
                    return@runOnWorker "[]"
                }
                val start = (exists - limit + 1).coerceAtLeast(1)
                val fetchLines = sendTag("A3", "FETCH $start:$exists (BODY.PEEK[HEADER.FIELDS (FROM SUBJECT)])")
                runCatching { sendTag("A4", "LOGOUT") }
                val out = JSONArray()
                var curFrom = ""
                var curSubj = ""
                var inMsg = false
                fun flush() {
                    if (inMsg && (curFrom.isNotEmpty() || curSubj.isNotEmpty())) {
                        out.put(JSONObject().put("subject", curSubj.take(120)).put("from", curFrom.take(80)))
                    }
                    curFrom = ""
                    curSubj = ""
                    inMsg = false
                }
                for (line in fetchLines) {
                    when {
                        line.startsWith("* ") && line.contains("FETCH", ignoreCase = true) -> {
                            flush()
                            inMsg = true
                        }
                        line.startsWith("From:", ignoreCase = true) -> curFrom = line.substring(5).trim()
                        line.startsWith("Subject:", ignoreCase = true) -> curSubj = line.substring(8).trim()
                    }
                }
                flush()
                out.toString()
            }
        }
    }

    fun onLocAvailable(): Boolean {
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun onLocGetFix(): DoubleArray? {
        val hasFine = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            onPermissionRequest(Manifest.permission.ACCESS_FINE_LOCATION)
            return null
        }
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val best: Location = listOfNotNull(
            if (hasFine) runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull() else null,
            runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
        ).maxByOrNull { it.time } ?: return null
        return doubleArrayOf(best.latitude, best.longitude, best.accuracy.toDouble(), best.time.toDouble())
    }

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
        val bars = if (status == NokiaNativeBridge.SIM_READY && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { tm.signalStrength?.level ?: 0 }.getOrDefault(0)
        } else 0
        val count = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tm.activeModemCount.coerceIn(0, 2)
        } else {
            if (status != NokiaNativeBridge.SIM_ABSENT) 1 else 0
        }
        NokiaNativeBridge.nativeHalUpdateSimInfo(
            0,
            status,
            carrier.ifBlank { if (status == NokiaNativeBridge.SIM_READY) "SIM 1" else "Unavailable" },
            bars.coerceIn(0, 4),
            count
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            runCatching {
                val sm = appContext.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                    val subs = sm?.activeSubscriptionInfoList.orEmpty()
                    if (subs.size >= 2) {
                        val s2 = subs[1]
                        val s2Bars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            runCatching { tm.createForSubscriptionId(s2.subscriptionId).signalStrength?.level ?: 0 }.getOrDefault(0)
                        } else 0
                        NokiaNativeBridge.nativeHalUpdateSimInfo(
                            1,
                            NokiaNativeBridge.SIM_READY,
                            s2.carrierName?.toString().orEmpty().ifBlank { "SIM 2" },
                            s2Bars.coerceIn(0, 4),
                            subs.size.coerceAtMost(2)
                        )
                    } else {
                        NokiaNativeBridge.nativeHalUpdateSimInfo(
                            1,
                            NokiaNativeBridge.SIM_ABSENT,
                            "",
                            0,
                            subs.size.coerceAtMost(2)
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
        val trimmed = name.trim()
        if (trimmed.equals("Off", ignoreCase = true) || trimmed.equals("Silent", ignoreCase = true)) {
            return
        }
        val resId = when {
            trimmed.equals("Alablaster", ignoreCase = true) || trimmed.equals("Chime", ignoreCase = true) -> R.raw.rt_alablaster
            trimmed.equals("Blue Ice", ignoreCase = true) || trimmed.equals("Whisper", ignoreCase = true) -> R.raw.rt_blue_ice
            trimmed.equals("Desk Phone", ignoreCase = true) ||
                trimmed.equals("Retro Beep", ignoreCase = true) ||
                trimmed.equals("Beep", ignoreCase = true) ||
                trimmed.equals("Beeps", ignoreCase = true) -> R.raw.rt_desk_phone
            trimmed.equals("Destiny", ignoreCase = true) -> R.raw.rt_destiny
            trimmed.equals("Espionage", ignoreCase = true) -> R.raw.rt_espionage
            trimmed.equals("Everlasting", ignoreCase = true) || trimmed.equals("Ascending", ignoreCase = true) -> R.raw.rt_everlasting
            trimmed.equals("Mars", ignoreCase = true) -> R.raw.rt_mars
            trimmed.equals("Message Alert", ignoreCase = true) ||
                trimmed.equals("Message 1", ignoreCase = true) ||
                kind == "msg" || kind == "sms" -> R.raw.rt_message_1
            trimmed.equals("Nokia Tune", ignoreCase = true) ||
                trimmed.equals("Nokia Tune Classic", ignoreCase = true) ||
                trimmed.isEmpty() -> R.raw.rt_nokia_tune
            else -> R.raw.rt_nokia_tune
        }
        val usage = when (kind) {
            "alarm" -> AudioAttributes.USAGE_ALARM
            "ring" -> AudioAttributes.USAGE_NOTIFICATION_RINGTONE
            "msg", "sms" -> AudioAttributes.USAGE_NOTIFICATION
            else -> AudioAttributes.USAGE_MEDIA
        }
        scope.launch {
            runCatching {
                val afd = appContext.resources.openRawResourceFd(resId) ?: return@launch
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(usage)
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
            val fade = (sr * 0.006).toInt().coerceAtLeast(1).coerceAtMost(count / 2)
            for (i in 0 until count) {
                val env = when {
                    i < fade -> 0.5 * (1.0 - cos(PI * i / fade))
                    i > count - fade -> 0.5 * (1.0 - cos(PI * (count - i) / fade))
                    else -> 1.0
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
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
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

    private fun sanitizeHeader(v: String): String = v.replace("\r", "").replace("\n", "").trim()

    private fun checkUpdateEndpoint(url: String, currentVersion: String) {
        runCatching {
            val conn = (URL(url).openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "NokiaOS/$currentVersion")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun sendSmtpSync(
        host: String,
        port: Int,
        sec: Int,
        username: String,
        password: String,
        fromEmail: String,
        toEmail: String,
        rfc5322: String
    ): Boolean {
        val h = sanitizeHeader(host)
        val from = sanitizeHeader(fromEmail)
        val to = sanitizeHeader(toEmail)
        val user = sanitizeHeader(username).ifBlank { from }
        if (h.isEmpty() || from.isEmpty() || to.isEmpty()) return false
        val p = if (port in 1..65535) port else 587
        return runCatching {
            val baseSocket = Socket()
            baseSocket.connect(InetSocketAddress(h, p), 12_000)
            baseSocket.soTimeout = 15_000
            var activeSocket: Socket = if (sec == 1) {
                val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(baseSocket, h, p, true) as SSLSocket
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
                    val st = cmd("STARTTLS")
                    if (st.first in 200..299) {
                        val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(activeSocket, h, p, true) as SSLSocket
                        ssl.soTimeout = 15_000
                        ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                        ssl.startHandshake()
                        activeSocket = ssl
                        reader = BufferedReader(InputStreamReader(ssl.getInputStream(), StandardCharsets.UTF_8))
                        writer = BufferedWriter(OutputStreamWriter(ssl.getOutputStream(), StandardCharsets.UTF_8))
                        ehlo = cmd("EHLO nokia.local")
                    }
                }
                if (password.isNotEmpty()) {
                    if (ehlo.second.contains("PLAIN", ignoreCase = true)) {
                        val raw = "\u0000$user\u0000$password".toByteArray(StandardCharsets.UTF_8)
                        val auth = cmd("AUTH PLAIN ${Base64.encodeToString(raw, Base64.NO_WRAP)}")
                        if (auth.first !in 200..299) return@runCatching false
                    } else {
                        cmd("AUTH LOGIN")
                        cmd(Base64.encodeToString(user.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP))
                        val auth = cmd(Base64.encodeToString(password.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP))
                        if (auth.first !in 200..299) return@runCatching false
                    }
                }
                if (cmd("MAIL FROM:<$from>").first !in 200..299) return@runCatching false
                if (cmd("RCPT TO:<$to>").first !in 200..299) return@runCatching false
                if (cmd("DATA").first !in 300..399) return@runCatching false
                writer.write(rfc5322)
                if (!rfc5322.endsWith("\r\n")) writer.write("\r\n")
                writer.write(".\r\n"); writer.flush()
                val ok = readReply().first in 200..299
                runCatching { cmd("QUIT") }
                ok
            }
        }.getOrDefault(false)
    }

    private fun sendSmtpAsync(toEmail: String, rfc5322: String) {
        scope.launch {
            val cfg = runCatching { NokiaNativeBridge.nativeOsGetSmtpConfig() }.getOrNull() ?: return@launch
            if (cfg.size < 7) return@launch
            sendSmtpSync(
                host = cfg[2],
                port = cfg[3].toIntOrNull() ?: 587,
                sec = cfg[6].toIntOrNull() ?: 0,
                username = cfg[4],
                password = cfg[5],
                fromEmail = cfg[0],
                toEmail = toEmail,
                rfc5322 = rfc5322
            )
        }
    }
}
