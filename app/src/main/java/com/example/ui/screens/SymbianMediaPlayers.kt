package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.SystemClock
import android.util.LruCache
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.FileItemEntity
import com.example.engine.FileStorageEngine
import com.example.engine.S40Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

private object VideoThumbCache {
    private val cache = object : LruCache<String, Bitmap>(24) {}
    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bmp: Bitmap) {
        cache.put(key, bmp)
    }
}

@Composable
internal fun rememberRealVideoThumbnail(resourceKey: String, reqSize: Int = 240): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(initialValue = null, resourceKey, reqSize) {
        value = if (FileStorageEngine.isRealFilePath(resourceKey)) {
            val cacheKey = "$resourceKey@$reqSize"
            VideoThumbCache.get(cacheKey)?.asImageBitmap() ?: withContext(Dispatchers.IO) {
                val realPath = resourceKey.removePrefix("file://")
                val file = File(realPath)
                if (!file.exists() || file.length() == 0L) return@withContext null
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(realPath)
                    val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                        ?: return@withContext null
                    val scale = reqSize.toFloat() / max(frame.width, frame.height).coerceAtLeast(1)
                    val scaled = if (scale < 1f) {
                        val w = (frame.width * scale).toInt().coerceAtLeast(1)
                        val h = (frame.height * scale).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(frame, w, h, true).also {
                            if (it !== frame) frame.recycle()
                        }
                    } else frame
                    VideoThumbCache.put(cacheKey, scaled)
                    scaled.asImageBitmap()
                } catch (_: Exception) {
                    null
                } finally {
                    runCatching { retriever.release() }
                }
            }
        } else null
    }
    return bmp
}

private fun applyFitVideoTransform(view: TextureView, videoW: Int, videoH: Int) {
    val viewW = view.width.toFloat()
    val viewH = view.height.toFloat()
    if (viewW <= 0f || viewH <= 0f || videoW <= 0 || videoH <= 0) return
    val videoAspect = videoW.toFloat() / videoH.toFloat()
    val viewAspect = viewW / viewH
    val scaleX: Float
    val scaleY: Float
    if (videoAspect > viewAspect) {
        scaleX = 1f
        scaleY = viewAspect / videoAspect
    } else {
        scaleX = videoAspect / viewAspect
        scaleY = 1f
    }
    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
    view.setTransform(matrix)
}

/**
 * Pure Android TextureView + MediaPlayer decoder surface rendered behind the Nokia OS C++ framebuffer.
 * All Video Player chrome, controls, seekbar, volume, softkeys, and dialogs are drawn in C++ OS.
 */
@Composable
fun NokiaVideoSurfaceView(
    file: FileItemEntity?,
    settings: S40Settings,
    volumePercent: Int,
    isMuted: Boolean,
    isLandscape: Boolean,
    playPauseTrigger: Int,
    seekRequestSeq: Int,
    seekDeltaMs: Int,
    seekDirectRequestSeq: Int,
    seekDirectFraction: Float,
    restartTrigger: Int,
    onPlaybackStateChanged: (playing: Boolean, positionMs: Int, durationMs: Int, prepared: Boolean, errorMsg: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    if (file == null) {
        LaunchedEffect(Unit) {
            onPlaybackStateChanged(false, 0, 0, false, "Video not found")
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("video_player_missing")
        )
        return
    }

    val realPath = remember(file.id, file.resourceKey) {
        if (FileStorageEngine.isRealFilePath(file.resourceKey)) file.resourceKey.removePrefix("file://") else ""
    }
    val fileExists = remember(file.id, realPath) {
        realPath.isNotEmpty() && File(realPath).let { it.exists() && it.length() > 0L }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var mediaPlayer by remember(file.id, realPath) { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember(file.id, realPath) { mutableStateOf<Surface?>(null) }
    var textureViewRef by remember(file.id, realPath) { mutableStateOf<TextureView?>(null) }
    var isPrepared by remember(file.id, realPath) { mutableStateOf(false) }
    var isPlaying by remember(file.id, realPath) { mutableStateOf(false) }
    var isCompleted by remember(file.id, realPath) { mutableStateOf(false) }
    var positionMs by remember(file.id, realPath) { mutableIntStateOf(0) }
    var durationMs by remember(file.id, realPath) { mutableIntStateOf(0) }
    var videoW by remember(file.id, realPath) { mutableIntStateOf(0) }
    var videoH by remember(file.id, realPath) { mutableIntStateOf(0) }
    var errorMsg by remember(file.id, realPath) {
        mutableStateOf(if (fileExists) null else "Video file missing")
    }

    LaunchedEffect(file.id, realPath, fileExists) {
        if (!fileExists) {
            onPlaybackStateChanged(false, 0, 0, false, "Video file missing")
        } else {
            onPlaybackStateChanged(false, 0, 0, false, null)
        }
    }

    val effVolume = if (isMuted || settings.isSilent) 0f else (volumePercent.coerceIn(0, 100) / 100f)

    LaunchedEffect(effVolume, mediaPlayer, isPrepared) {
        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            runCatching { mp.setVolume(effVolume, effVolume) }
        }
    }

    var handledPlayPause by remember(realPath) { mutableIntStateOf(playPauseTrigger) }
    LaunchedEffect(playPauseTrigger, mediaPlayer, isPrepared) {
        if (playPauseTrigger == handledPlayPause) return@LaunchedEffect
        handledPlayPause = playPauseTrigger
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                isPlaying = false
                positionMs = mp.currentPosition.coerceAtLeast(0)
            } else {
                if (isCompleted) {
                    mp.seekTo(0)
                    positionMs = 0
                    isCompleted = false
                }
                mp.start()
                isPlaying = true
            }
            onPlaybackStateChanged(isPlaying, positionMs, durationMs, isPrepared, errorMsg)
        }
    }

    var handledSeek by remember(realPath) { mutableIntStateOf(seekRequestSeq) }
    var lastSeekTargetMs by remember(realPath) { mutableIntStateOf(0) }
    var lastSeekAtMs by remember(realPath) { mutableStateOf(0L) }
    LaunchedEffect(seekRequestSeq, mediaPlayer, isPrepared) {
        if (seekRequestSeq == handledSeek) return@LaunchedEffect
        handledSeek = seekRequestSeq
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        runCatching {
            val dur = mp.duration.coerceAtLeast(0)
            val now = SystemClock.elapsedRealtime()
            val base = if (lastSeekAtMs > 0L && (now - lastSeekAtMs) < 700L) {
                lastSeekTargetMs
            } else {
                mp.currentPosition.coerceAtLeast(0)
            }
            val target = (base + seekDeltaMs).coerceIn(0, dur)
            mp.seekTo(target)
            lastSeekTargetMs = target
            lastSeekAtMs = now
            positionMs = target
            durationMs = dur
            if (target < dur) isCompleted = false
            onPlaybackStateChanged(isPlaying, positionMs, durationMs, isPrepared, errorMsg)
        }
    }

    var handledDirectSeek by remember(realPath) { mutableIntStateOf(seekDirectRequestSeq) }
    LaunchedEffect(seekDirectRequestSeq, mediaPlayer, isPrepared) {
        if (seekDirectRequestSeq == handledDirectSeek) return@LaunchedEffect
        handledDirectSeek = seekDirectRequestSeq
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        runCatching {
            val dur = mp.duration.coerceAtLeast(durationMs).coerceAtLeast(0)
            val target = (seekDirectFraction.coerceIn(0f, 1f) * dur).toInt().coerceIn(0, dur)
            mp.seekTo(target)
            lastSeekTargetMs = target
            lastSeekAtMs = SystemClock.elapsedRealtime()
            positionMs = target
            durationMs = dur
            if (target < dur) isCompleted = false
            onPlaybackStateChanged(isPlaying, positionMs, durationMs, isPrepared, errorMsg)
        }
    }

    var handledRestart by remember(realPath) { mutableIntStateOf(restartTrigger) }
    LaunchedEffect(restartTrigger, mediaPlayer, isPrepared) {
        if (restartTrigger == handledRestart) return@LaunchedEffect
        handledRestart = restartTrigger
        val mp = mediaPlayer ?: return@LaunchedEffect
        if (!isPrepared) return@LaunchedEffect
        runCatching {
            mp.seekTo(0)
            mp.start()
            positionMs = 0
            lastSeekTargetMs = 0
            lastSeekAtMs = 0L
            isCompleted = false
            isPlaying = true
            onPlaybackStateChanged(true, 0, durationMs, true, errorMsg)
        }
    }

    LaunchedEffect(mediaPlayer, isPrepared, isPlaying) {
        while (isPrepared && isPlaying) {
            val mp = mediaPlayer ?: break
            runCatching {
                val now = SystemClock.elapsedRealtime()
                if (lastSeekAtMs == 0L || (now - lastSeekAtMs) >= 350L) {
                    positionMs = mp.currentPosition.coerceAtLeast(0)
                }
                val dur = mp.duration.coerceAtLeast(0)
                if (dur > 0) durationMs = dur
                onPlaybackStateChanged(true, positionMs, durationMs, true, errorMsg)
            }
            delay(250L)
        }
    }

    DisposableEffect(lifecycleOwner, realPath) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val mp = mediaPlayer
                if (mp != null && isPrepared) {
                    runCatching {
                        if (mp.isPlaying) {
                            mp.pause()
                            isPlaying = false
                            positionMs = mp.currentPosition.coerceAtLeast(0)
                            onPlaybackStateChanged(false, positionMs, durationMs, true, errorMsg)
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(realPath) {
        onDispose {
            val mp = mediaPlayer
            mediaPlayer = null
            if (mp != null) {
                runCatching { if (mp.isPlaying) mp.stop() }
                runCatching { mp.reset() }
                runCatching { mp.release() }
            }
            activeSurface?.let { runCatching { it.release() } }
            activeSurface = null
            onPlaybackStateChanged(false, 0, 0, false, null)
        }
    }

    LaunchedEffect(isLandscape, videoW, videoH, textureViewRef) {
        val tv = textureViewRef
        if (tv != null && videoW > 0 && videoH > 0) {
            applyFitVideoTransform(tv, videoW, videoH)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("video_player_screen")
    ) {
        if (errorMsg == null) {
            androidx.compose.runtime.key(realPath) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            textureViewRef = this
                            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                                val tv = v as? TextureView ?: return@addOnLayoutChangeListener
                                if (videoW > 0 && videoH > 0) {
                                    applyFitVideoTransform(tv, videoW, videoH)
                                }
                            }
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                private var listenerMp: MediaPlayer? = null
                                private var listenerSurface: Surface? = null

                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                                    val surface = Surface(st)
                                    listenerSurface = surface
                                    activeSurface = surface
                                    val mp = MediaPlayer()
                                    listenerMp = mp
                                    mediaPlayer = mp
                                    runCatching {
                                        mp.setAudioAttributes(
                                            AudioAttributes.Builder()
                                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                                .build()
                                        )
                                        mp.setSurface(surface)
                                        mp.setDataSource(realPath)
                                        mp.setVolume(effVolume, effVolume)
                                        mp.setOnVideoSizeChangedListener { _, vw, vh ->
                                            if (listenerMp !== mp) return@setOnVideoSizeChangedListener
                                            videoW = vw
                                            videoH = vh
                                            applyFitVideoTransform(this@apply, vw, vh)
                                        }
                                        mp.setOnPreparedListener { readyMp ->
                                            if (listenerMp !== readyMp) return@setOnPreparedListener
                                            isPrepared = true
                                            isCompleted = false
                                            val dur = readyMp.duration.coerceAtLeast(0)
                                            durationMs = dur
                                            positionMs = 0
                                            if (readyMp.videoWidth > 0 && readyMp.videoHeight > 0) {
                                                videoW = readyMp.videoWidth
                                                videoH = readyMp.videoHeight
                                                applyFitVideoTransform(this@apply, videoW, videoH)
                                            }
                                            readyMp.setVolume(effVolume, effVolume)
                                            runCatching {
                                                readyMp.start()
                                                isPlaying = true
                                            }
                                            onPlaybackStateChanged(isPlaying, 0, dur, true, null)
                                        }
                                        mp.setOnCompletionListener { doneMp ->
                                            if (listenerMp !== doneMp) return@setOnCompletionListener
                                            isPlaying = false
                                            isCompleted = true
                                            positionMs = durationMs
                                            onPlaybackStateChanged(false, durationMs, durationMs, true, null)
                                        }
                                        mp.setOnErrorListener { failedMp, what, extra ->
                                            if (listenerMp !== failedMp) return@setOnErrorListener true
                                            isPlaying = false
                                            isPrepared = false
                                            val msg = "Cannot play video ($what/$extra)"
                                            errorMsg = msg
                                            onPlaybackStateChanged(false, 0, 0, false, msg)
                                            true
                                        }
                                        mp.prepareAsync()
                                    }.onFailure { err ->
                                        isPrepared = false
                                        isPlaying = false
                                        val msg = err.message?.take(48) ?: "Cannot open video"
                                        errorMsg = msg
                                        runCatching { mp.release() }
                                        if (listenerMp === mp) listenerMp = null
                                        if (mediaPlayer === mp) mediaPlayer = null
                                        onPlaybackStateChanged(false, 0, 0, false, msg)
                                    }
                                }

                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                                    applyFitVideoTransform(this@apply, videoW, videoH)
                                }

                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    val mp = listenerMp
                                    listenerMp = null
                                    if (mediaPlayer === mp) {
                                        mediaPlayer = null
                                        isPrepared = false
                                        isPlaying = false
                                    }
                                    if (mp != null) {
                                        runCatching { if (mp.isPlaying) mp.stop() }
                                        runCatching { mp.reset() }
                                        runCatching { mp.release() }
                                    }
                                    val surf = listenerSurface
                                    listenerSurface = null
                                    if (activeSurface === surf) activeSurface = null
                                    surf?.let { runCatching { it.release() } }
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }
                    },
                    update = { view ->
                        if (videoW > 0 && videoH > 0) {
                            applyFitVideoTransform(view, videoW, videoH)
                        }
                    }
                )
            }
        }
    }
}
