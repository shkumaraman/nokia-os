package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.R
import com.example.model.S40Key
import com.example.nativeos.NokiaNativeBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

class SoundEngine(private val context: Context) {
    companion object {
        val RINGTONE_NAMES = listOf(
            "Nokia Tune",
            "Alablaster",
            "Blue Ice",
            "Desk Phone",
            "Destiny",
            "Espionage",
            "Everlasting",
            "Mars"
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var melodyJob: Job? = null
    private var musicProgressJob: Job? = null
    private var keyToneJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private val playerLock = Any()
    private val playbackToken = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var musicActive: Boolean = false
    @Volatile
    private var musicPaused: Boolean = false
    @Volatile
    private var activeMusicToken: Long = -1L
    @Volatile
    private var lastSeekToken: Long = -1L
    @Volatile
    private var lastSeekTargetMs: Int = 0
    @Volatile
    private var lastSeekAtMs: Long = 0L
    @Volatile
    private var onMusicInterrupted: (() -> Unit)? = null

    fun setMusicInterruptedListener(listener: (() -> Unit)?) {
        onMusicInterrupted = listener
    }

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun vibrate(durationMs: Long = 35L, enabled: Boolean = true, usageAlarm: Boolean = false) {
        if (!enabled) return
        NokiaNativeBridge.vibrate(durationMs.toInt())
        try {
            val v = vibrator ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                vibrateWithAttributes(v, effect, usageAlarm)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(durationMs)
            }
        } catch (_: Exception) {
        }
    }

    fun vibrateWaveform(timings: LongArray, enabled: Boolean = true, usageAlarm: Boolean = false) {
        if (!enabled || timings.isEmpty()) return
        NokiaNativeBridge.vibrate(timings.sum().coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        try {
            val v = vibrator ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(timings, -1)
                vibrateWithAttributes(v, effect, usageAlarm)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(timings, -1)
            }
        } catch (_: Exception) {
        }
    }

    private fun vibrateWithAttributes(v: Vibrator, effect: VibrationEffect, usageAlarm: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val usage = if (usageAlarm) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_TOUCH
            v.vibrate(effect, VibrationAttributes.createForUsage(usage))
        } else if (usageAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            v.vibrate(effect, attrs)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(effect)
        }
    }

    fun playKeyTone(key: S40Key, level: Int, vibrateHint: Boolean = true) {
        if (vibrateHint) vibrate(18L, true)
        if (level <= 0) return
        val dtmf = when (key) {
            S40Key.NUM_1 -> 697.0 to 1209.0
            S40Key.NUM_2 -> 697.0 to 1336.0
            S40Key.NUM_3 -> 697.0 to 1477.0
            S40Key.NUM_4 -> 770.0 to 1209.0
            S40Key.NUM_5 -> 770.0 to 1336.0
            S40Key.NUM_6 -> 770.0 to 1477.0
            S40Key.NUM_7 -> 852.0 to 1209.0
            S40Key.NUM_8 -> 852.0 to 1336.0
            S40Key.NUM_9 -> 852.0 to 1477.0
            S40Key.STAR -> 941.0 to 1209.0
            S40Key.NUM_0 -> 941.0 to 1336.0
            S40Key.HASH -> 941.0 to 1477.0
            S40Key.CALL -> 1046.5 to 0.0
            S40Key.END_POWER -> 440.0 to 0.0
            else -> 1174.66 to 0.0
        }
        val amp = when (level.coerceIn(1, 3)) {
            1 -> 0.16f
            2 -> 0.28f
            else -> 0.40f
        }
        val durationMs = if (dtmf.second > 0.0) 75 else 42
        keyToneJob?.cancel()
        keyToneJob = scope.launch {
            playToneBurst(dtmf.first, durationMs, amp, secondFreqHz = dtmf.second)
        }
    }

    fun playBootChime(enabled: Boolean = true) {
        if (!enabled) return
        val notes = listOf(
            659.25 to 125, 587.33 to 125, 369.99 to 220, 415.30 to 220,
            554.37 to 125, 493.88 to 125, 293.66 to 220, 329.63 to 220,
            493.88 to 125, 440.00 to 125, 277.18 to 220, 329.63 to 220,
            440.00 to 420
        )
        playSequence(notes, 0.22f)
    }

    fun playShutdownChime(enabled: Boolean = true) {
        if (!enabled) return
        val notes = listOf(
            523.25 to 130,
            440.00 to 130,
            349.23 to 180,
            261.63 to 300
        )
        playSequence(notes, 0.16f)
    }

    fun playSmsAlert(silent: Boolean, vibrateOn: Boolean, toneName: String = "Message 1") {
        stopMelody(notifyMusicInterrupted = true)
        if (vibrateOn) vibrate(160L, true)
        if (silent || toneName == "Silent") return
        when (toneName) {
            "Beep" -> playSequence(listOf(1244.5 to 110), 0.20f)
            "Message 2" -> playSequence(
                listOf(880.0 to 95, 0.0 to 55, 1174.66 to 95, 0.0 to 55, 1567.98 to 140),
                0.22f
            )
            else -> if (!playRawAudio(R.raw.rt_message_1, volume = 0.85f, loop = false, vibrateOn = false)) {
                val notes = listOf(
                    1046.5 to 90, 0.0 to 70,
                    1046.5 to 90, 0.0 to 140,
                    1318.5 to 110, 0.0 to 70,
                    1318.5 to 110
                )
                playSequence(notes, 0.22f)
            }
        }
    }

    fun playWarningTone(silent: Boolean, enabled: Boolean = true) {
        if (silent || !enabled) return
        playSequence(listOf(440.0 to 90, 0.0 to 50, 349.2 to 130), 0.18f)
    }

    fun playDtmfTone(ch: Char) {
        val pair = when (ch) {
            '1' -> 697.0 to 1209.0
            '2' -> 697.0 to 1336.0
            '3' -> 697.0 to 1477.0
            '4' -> 770.0 to 1209.0
            '5' -> 770.0 to 1336.0
            '6' -> 770.0 to 1477.0
            '7' -> 852.0 to 1209.0
            '8' -> 852.0 to 1336.0
            '9' -> 852.0 to 1477.0
            '*' -> 941.0 to 1209.0
            '0' -> 941.0 to 1336.0
            '#' -> 941.0 to 1477.0
            else -> return
        }
        keyToneJob?.cancel()
        keyToneJob = scope.launch {
            playToneBurst(pair.first, 90, 0.24f, secondFreqHz = pair.second)
        }
    }

    fun playEmergencyAlertTone(
        soundEnabled: Boolean,
        vibrateEnabled: Boolean,
        mandatory: Boolean,
        overrideSilent: Boolean = mandatory
    ) {
        val shouldVibrate = mandatory || vibrateEnabled
        val shouldPlaySound = mandatory || soundEnabled
        val alarmPriority = mandatory || overrideSilent
        if (shouldVibrate) {
            vibrateWaveform(longArrayOf(0L, 420L, 160L, 420L, 160L, 600L), enabled = true, usageAlarm = alarmPriority)
        }
        if (!shouldPlaySound) return
        melodyJob?.cancel()
        melodyJob = scope.launch {
            repeat(2) {
                playToneBurst(853.0, 220, if (alarmPriority) 0.42f else 0.30f, secondFreqHz = 960.0, usageAlarm = alarmPriority)
                kotlinx.coroutines.delay(90L)
                playToneBurst(853.0, 220, if (alarmPriority) 0.42f else 0.30f, secondFreqHz = 960.0, usageAlarm = alarmPriority)
                kotlinx.coroutines.delay(140L)
            }
        }
    }

    fun playRingtone(
        name: String,
        volumeLevel: Int,
        loop: Boolean = false,
        vibrateOn: Boolean = false,
        ringingType: String = "Ringing"
    ) {
        stopMelody(notifyMusicInterrupted = true)
        if (ringingType == "Silent" || (volumeLevel <= 0 && !vibrateOn)) {
            if (vibrateOn) vibrate(220L, true)
            return
        }
        if (ringingType == "Beep once") {
            if (vibrateOn) vibrate(180L, true)
            if (volumeLevel > 0) {
                playSequence(listOf(1244.5 to 140), (0.045f * volumeLevel).coerceIn(0.05f, 0.25f))
            }
            return
        }
        val actualLoop = if (ringingType == "Ring once") false else loop
        val ascending = ringingType == "Ascending"
        val vol = (volumeLevel / 5f).coerceIn(0f, 1f)
        val rawRes = ringtoneRawRes(name)
        if (vol > 0f && playRawAudio(rawRes, volume = vol, loop = actualLoop, vibrateOn = vibrateOn, ascending = ascending)) {
            return
        }
        // Fallback sine burst if MediaPlayer unavailable or volume == 0 with vibrate only
        val notes = ringtoneNotes(name)
        val targetAmp = (0.045f * volumeLevel).coerceIn(0f, 0.28f)
        melodyJob = scope.launch {
            var pass = 0
            do {
                if (vibrateOn) vibrate(220L, true)
                val factor = if (ascending) ((pass + 1) / 3f).coerceIn(0.25f, 1f) else 1f
                for ((freq, ms) in notes) {
                    if (!isActive) break
                    if (targetAmp > 0f && freq > 0.0) {
                        playToneBurst(freq, ms, targetAmp * factor)
                    } else {
                        delay(ms.toLong())
                    }
                }
                pass++
                if (actualLoop) delay(450L)
            } while (actualLoop && isActive)
        }
    }

    fun playGameBeep(freq: Double = 880.0, ms: Int = 55, silent: Boolean = false) {
        if (silent) return
        scope.launch { playToneBurst(freq, ms, 0.14f) }
    }

    fun playLocalAudioFile(path: String, silent: Boolean = false) {
        if (silent) return
        val realPath = path.removePrefix("file://")
        val file = java.io.File(realPath)
        if (!file.exists() || file.length() == 0L) return
        playMusicFile(
            path = realPath,
            volumePercent = 85,
            silent = false,
            onPrepared = {},
            onProgress = { _, _ -> },
            onCompleted = {},
            onError = {}
        )
    }

    fun isMusicSessionActive(): Boolean = synchronized(playerLock) {
        musicActive && mediaPlayer != null && activeMusicToken == playbackToken.get()
    }

    fun playMusicFile(
        path: String,
        volumePercent: Int,
        silent: Boolean = false,
        onPrepared: (durationMs: Int) -> Unit,
        onProgress: (positionMs: Int, durationMs: Int) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        stopMelody()
        val realPath = path.removePrefix("file://")
        val file = java.io.File(realPath)
        if (!file.exists() || file.length() == 0L) {
            onError("Audio file missing or empty")
            return
        }
        val token = playbackToken.incrementAndGet()
        val vol = if (silent) 0f else (volumePercent.coerceIn(0, 100) / 100f)
        melodyJob = scope.launch {
            var mp: MediaPlayer? = null
            try {
                mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(realPath)
                    setVolume(vol, vol)
                    prepare()
                }
                if (!isActive || playbackToken.get() != token) {
                    runCatching { mp.release() }
                    return@launch
                }
                val durationMs = runCatching { mp.duration }.getOrDefault(0).coerceAtLeast(0)
                synchronized(playerLock) {
                    if (playbackToken.get() != token) {
                        runCatching { mp.release() }
                        return@launch
                    }
                    releasePlayerLocked()
                    mediaPlayer = mp
                    musicActive = true
                    musicPaused = false
                    activeMusicToken = token
                }
                mp.setOnCompletionListener { finished ->
                    val shouldNotify = synchronized(playerLock) {
                        val matches = mediaPlayer === finished && activeMusicToken == token
                        if (matches) {
                            musicActive = false
                            musicPaused = false
                            activeMusicToken = -1L
                            mediaPlayer = null
                        }
                        matches
                    }
                    musicProgressJob?.cancel()
                    musicProgressJob = null
                    runCatching { finished.release() }
                    if (shouldNotify) {
                        onCompleted()
                    }
                }
                mp.setOnErrorListener { failed, what, extra ->
                    val shouldNotify = synchronized(playerLock) {
                        val matches = mediaPlayer === failed && activeMusicToken == token
                        if (matches) {
                            musicActive = false
                            musicPaused = false
                            activeMusicToken = -1L
                            mediaPlayer = null
                        }
                        matches
                    }
                    musicProgressJob?.cancel()
                    musicProgressJob = null
                    runCatching { failed.release() }
                    if (shouldNotify) {
                        onError("Playback error ($what/$extra)")
                    }
                    true
                }
                synchronized(playerLock) {
                    if (mediaPlayer === mp && playbackToken.get() == token) {
                        mp.start()
                    } else {
                        runCatching { mp.release() }
                        return@launch
                    }
                }
                onPrepared(durationMs)
                startMusicProgressLoop(token, onProgress)
            } catch (e: Exception) {
                runCatching { mp?.release() }
                if (playbackToken.get() == token) {
                    synchronized(playerLock) {
                        if (activeMusicToken == token) {
                            musicActive = false
                            musicPaused = false
                            activeMusicToken = -1L
                            mediaPlayer = null
                        }
                    }
                    onError(e.message?.take(60) ?: "Cannot play audio format")
                }
            }
        }
    }

    /**
     * Streams a real live HTTPS internet radio URL using Android MediaPlayer.prepareAsync().
     * Never plays synthetic/fake audio on failure.
     */
    fun playRadioStream(
        streamUrl: String,
        volumePercent: Int,
        silent: Boolean,
        onBuffering: () -> Unit,
        onPlaying: () -> Unit,
        onError: (String) -> Unit
    ) {
        stopMelody()
        val url = streamUrl.trim()
        if (!url.startsWith("https://", ignoreCase = true)) {
            onError("HTTPS stream URL required")
            return
        }
        val token = playbackToken.incrementAndGet()
        val vol = if (silent) 0f else (volumePercent.coerceIn(0, 100) / 100f)
        onBuffering()
        melodyJob = scope.launch {
            var mp: MediaPlayer? = null
            try {
                mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setVolume(vol, vol)
                    runCatching {
                        setDataSource(
                            context,
                            Uri.parse(url),
                            mapOf("User-Agent" to "NokiaS40LiveRadio/1.0", "Icy-MetaData" to "0")
                        )
                    }.getOrElse {
                        setDataSource(url)
                    }
                }
                if (!isActive || playbackToken.get() != token) {
                    runCatching { mp.release() }
                    return@launch
                }
                synchronized(playerLock) {
                    if (playbackToken.get() != token) {
                        runCatching { mp.release() }
                        return@launch
                    }
                    releasePlayerLocked()
                    mediaPlayer = mp
                    musicActive = true
                    musicPaused = false
                    activeMusicToken = token
                }
                mp.setOnPreparedListener { ready ->
                    val shouldStart = synchronized(playerLock) {
                        mediaPlayer === ready && activeMusicToken == token && playbackToken.get() == token
                    }
                    if (!shouldStart) {
                        runCatching { ready.release() }
                        return@setOnPreparedListener
                    }
                    runCatching {
                        ready.start()
                        onPlaying()
                    }.onFailure { ex ->
                        synchronized(playerLock) {
                            if (mediaPlayer === ready && activeMusicToken == token) {
                                musicActive = false
                                musicPaused = false
                                activeMusicToken = -1L
                                mediaPlayer = null
                            }
                        }
                        runCatching { ready.release() }
                        onError(ex.message?.take(48) ?: "Stream start failed")
                    }
                }
                mp.setOnInfoListener { active, what, _ ->
                    val matches = synchronized(playerLock) {
                        mediaPlayer === active && activeMusicToken == token
                    }
                    if (matches) {
                        when (what) {
                            MediaPlayer.MEDIA_INFO_BUFFERING_START -> onBuffering()
                            MediaPlayer.MEDIA_INFO_BUFFERING_END,
                            MediaPlayer.MEDIA_INFO_AUDIO_NOT_PLAYING -> Unit
                        }
                        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
                            onPlaying()
                        }
                    }
                    false
                }
                mp.setOnCompletionListener { finished ->
                    val shouldNotify = synchronized(playerLock) {
                        val matches = mediaPlayer === finished && activeMusicToken == token
                        if (matches) {
                            musicActive = false
                            musicPaused = false
                            activeMusicToken = -1L
                            mediaPlayer = null
                        }
                        matches
                    }
                    runCatching { finished.release() }
                    if (shouldNotify) {
                        onError("Stream ended")
                    }
                }
                mp.setOnErrorListener { failed, what, extra ->
                    val shouldNotify = synchronized(playerLock) {
                        val matches = mediaPlayer === failed && activeMusicToken == token
                        if (matches) {
                            musicActive = false
                            musicPaused = false
                            activeMusicToken = -1L
                            mediaPlayer = null
                        }
                        matches
                    }
                    runCatching { failed.release() }
                    if (shouldNotify) {
                        onError("Stream unavailable ($what/$extra)")
                    }
                    true
                }
                mp.prepareAsync()
            } catch (e: Exception) {
                runCatching { mp?.release() }
                if (playbackToken.get() == token) {
                    synchronized(playerLock) {
                        if (activeMusicToken == token) {
                            musicActive = false
                            musicPaused = false
                            activeMusicToken = -1L
                            mediaPlayer = null
                        }
                    }
                    onError(e.message?.take(56) ?: "Cannot open radio stream")
                }
            }
        }
    }

    fun hasHeadsetConnected(): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                when (dev.type) {
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                    else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                }
            }
        }.getOrDefault(false)
    }

    private fun startMusicProgressLoop(
        token: Long,
        onProgress: (positionMs: Int, durationMs: Int) -> Unit
    ) {
        musicProgressJob?.cancel()
        musicProgressJob = scope.launch {
            while (isActive && playbackToken.get() == token && musicActive && !musicPaused) {
                val pair = synchronized(playerLock) {
                    val mp = mediaPlayer
                    if (mp != null && musicActive && !musicPaused && activeMusicToken == token) {
                        val now = SystemClock.elapsedRealtime()
                        if (lastSeekToken == token && (now - lastSeekAtMs) < 350L) {
                            lastSeekTargetMs to runCatching { mp.duration.coerceAtLeast(0) }.getOrDefault(0)
                        } else {
                            runCatching { mp.currentPosition.coerceAtLeast(0) to mp.duration.coerceAtLeast(0) }.getOrNull()
                        }
                    } else null
                }
                if (pair != null) {
                    onProgress(pair.first, pair.second)
                }
                delay(300L)
            }
        }
    }

    fun pauseMusic(): Int? {
        musicProgressJob?.cancel()
        musicProgressJob = null
        return synchronized(playerLock) {
            val mp = mediaPlayer
            if (mp != null && musicActive && activeMusicToken == playbackToken.get()) {
                runCatching {
                    if (mp.isPlaying) mp.pause()
                    musicPaused = true
                    mp.currentPosition.coerceAtLeast(0)
                }.getOrNull()
            } else null
        }
    }

    fun resumeMusic(onProgress: (positionMs: Int, durationMs: Int) -> Unit): Boolean {
        val token = synchronized(playerLock) {
            val mp = mediaPlayer
            if (mp != null && musicActive && musicPaused && activeMusicToken == playbackToken.get()) {
                val ok = runCatching {
                    mp.start()
                    musicPaused = false
                }.isSuccess
                if (ok) activeMusicToken else -1L
            } else -1L
        }
        if (token > 0L) {
            startMusicProgressLoop(token, onProgress)
            return true
        }
        return false
    }

    fun seekMusicBy(deltaMs: Int): Pair<Int, Int>? = synchronized(playerLock) {
        val mp = mediaPlayer
        if (mp != null && musicActive && activeMusicToken == playbackToken.get()) {
            runCatching {
                val dur = mp.duration.coerceAtLeast(0)
                val now = SystemClock.elapsedRealtime()
                val base = if (lastSeekToken == activeMusicToken && (now - lastSeekAtMs) < 700L) {
                    lastSeekTargetMs
                } else {
                    mp.currentPosition.coerceAtLeast(0)
                }
                val target = (base + deltaMs).coerceIn(0, dur)
                mp.seekTo(target)
                lastSeekToken = activeMusicToken
                lastSeekTargetMs = target
                lastSeekAtMs = now
                target to dur
            }.getOrNull()
        } else null
    }

    fun seekMusicTo(posMs: Int): Pair<Int, Int>? = synchronized(playerLock) {
        val mp = mediaPlayer
        if (mp != null && musicActive && activeMusicToken == playbackToken.get()) {
            runCatching {
                val dur = mp.duration.coerceAtLeast(0)
                val target = posMs.coerceIn(0, dur)
                mp.seekTo(target)
                lastSeekToken = activeMusicToken
                lastSeekTargetMs = target
                lastSeekAtMs = SystemClock.elapsedRealtime()
                target to dur
            }.getOrNull()
        } else null
    }

    fun setMusicVolume(volumePercent: Int, silent: Boolean = false) {
        val vol = if (silent) 0f else (volumePercent.coerceIn(0, 100) / 100f)
        synchronized(playerLock) {
            val mp = mediaPlayer
            if (mp != null && musicActive && activeMusicToken == playbackToken.get()) {
                runCatching { mp.setVolume(vol, vol) }
            }
        }
    }

    fun stopMelody(notifyMusicInterrupted: Boolean = false) {
        playbackToken.incrementAndGet()
        musicProgressJob?.cancel()
        musicProgressJob = null
        melodyJob?.cancel()
        melodyJob = null
        runCatching { vibrator?.cancel() }
        val wasMusicActive = synchronized(playerLock) {
            val active = musicActive
            releasePlayerLocked()
            active
        }
        if (notifyMusicInterrupted && wasMusicActive) {
            onMusicInterrupted?.invoke()
        }
    }

    private fun playRawAudio(resId: Int, volume: Float, loop: Boolean, vibrateOn: Boolean, ascending: Boolean = false): Boolean {
        stopMelody()
        val token = playbackToken.incrementAndGet()
        melodyJob = scope.launch {
            if (vibrateOn) {
                launch {
                    do {
                        vibrate(220L, true)
                        delay(1200L)
                    } while (loop && isActive && playbackToken.get() == token)
                }
            }
            var mp: MediaPlayer? = null
            try {
                val afd = context.applicationContext.resources.openRawResourceFd(resId) ?: return@launch
                val initVol = if (ascending) (volume * 0.20f).coerceAtLeast(0.04f) else volume
                mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    afd.use {
                        setDataSource(it.fileDescriptor, it.startOffset, it.length)
                    }
                    isLooping = loop
                    setVolume(initVol, initVol)
                    prepare()
                }
                if (!isActive || playbackToken.get() != token) {
                    mp.release()
                    return@launch
                }
                synchronized(playerLock) {
                    if (!isActive || playbackToken.get() != token) {
                        mp.release()
                        return@launch
                    }
                    releasePlayerLocked()
                    mediaPlayer = mp
                    mp.setOnCompletionListener { finished ->
                        synchronized(playerLock) {
                            if (mediaPlayer === finished) {
                                mediaPlayer = null
                            }
                        }
                        try {
                            finished.release()
                        } catch (_: Exception) {
                        }
                        if (!loop && playbackToken.get() == token) {
                            melodyJob?.cancel()
                            melodyJob = null
                        }
                    }
                    mp.setOnErrorListener { failed, _, _ ->
                        synchronized(playerLock) {
                            if (mediaPlayer === failed) {
                                mediaPlayer = null
                            }
                        }
                        try {
                            failed.release()
                        } catch (_: Exception) {
                        }
                        true
                    }
                    mp.start()
                }
                if (ascending) {
                    for (step in 2..6) {
                        delay(420L)
                        if (!isActive || playbackToken.get() != token) break
                        val stepVol = (volume * (step / 6f)).coerceIn(0f, volume)
                        synchronized(playerLock) {
                            if (mediaPlayer === mp) {
                                runCatching { mp.setVolume(stepVol, stepVol) }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                try {
                    mp?.release()
                } catch (_: Exception) {
                }
            }
        }
        return true
    }

    private fun releasePlayerLocked() {
        val old = mediaPlayer
        mediaPlayer = null
        musicActive = false
        musicPaused = false
        activeMusicToken = -1L
        lastSeekToken = -1L
        lastSeekTargetMs = 0
        lastSeekAtMs = 0L
        if (old != null) {
            try {
                if (old.isPlaying) old.stop()
            } catch (_: Exception) {
            }
            try {
                old.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun ringtoneRawRes(name: String): Int = when (name) {
        "Alablaster" -> R.raw.rt_alablaster
        "Blue Ice" -> R.raw.rt_blue_ice
        "Desk Phone", "Retro Beep" -> R.raw.rt_desk_phone
        "Destiny" -> R.raw.rt_destiny
        "Espionage" -> R.raw.rt_espionage
        "Everlasting" -> R.raw.rt_everlasting
        "Mars" -> R.raw.rt_mars
        "Nokia Tune", "Classic Tune" -> R.raw.rt_nokia_tune
        else -> R.raw.rt_nokia_tune
    }

    private fun ringtoneNotes(name: String): List<Pair<Double, Int>> = when (name) {
        "Espionage" -> listOf(
            329.6 to 140, 349.2 to 140, 392.0 to 140, 0.0 to 60,
            493.9 to 220, 466.2 to 220, 440.0 to 260
        )
        "Desk Phone", "Retro Beep" -> listOf(
            987.8 to 110, 0.0 to 80, 987.8 to 110, 0.0 to 160,
            1318.5 to 140, 0.0 to 80, 1318.5 to 140
        )
        else -> listOf(
            659.3 to 120, 587.3 to 120, 370.0 to 210, 415.3 to 210,
            554.4 to 120, 493.9 to 120, 293.7 to 210, 329.6 to 210,
            493.9 to 120, 440.0 to 120, 277.2 to 210, 329.6 to 210,
            440.0 to 360
        )
    }

    private fun playSequence(notes: List<Pair<Double, Int>>, amplitude: Float) {
        stopMelody()
        melodyJob = scope.launch {
            for ((freq, ms) in notes) {
                if (!isActive) break
                if (freq > 0.0) {
                    playToneBurst(freq, ms, amplitude)
                } else {
                    delay(ms.toLong())
                }
            }
        }
    }

    private fun playToneBurst(
        freqHz: Double,
        durationMs: Int,
        amplitude: Float,
        secondFreqHz: Double = 0.0,
        usageAlarm: Boolean = false
    ) {
        try {
            val sampleRate = 22050
            val count = (sampleRate * durationMs / 1000.0).toInt().coerceAtLeast(1)
            val samples = ShortArray(count)
            val fade = (count * 0.12).toInt().coerceAtLeast(1)
            for (i in 0 until count) {
                val env = when {
                    i < fade -> i.toFloat() / fade
                    i > count - fade -> (count - i).toFloat() / fade
                    else -> 1f
                }
                val wave = if (secondFreqHz > 0.0) {
                    0.5 * (sin(2.0 * PI * i * freqHz / sampleRate) + sin(2.0 * PI * i * secondFreqHz / sampleRate))
                } else {
                    sin(2.0 * PI * i * freqHz / sampleRate)
                }
                samples[i] = (wave * amplitude * env * Short.MAX_VALUE).toInt().toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(if (usageAlarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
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
        } catch (_: Exception) {
        }
    }
}
