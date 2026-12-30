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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.FileItemEntity
import com.example.engine.FileStorageEngine
import com.example.engine.S40Settings
import com.example.ui.theme.S40Mono
import com.example.viewmodel.S40ViewModel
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

private fun applyFitCenterTransform(view: TextureView, videoW: Int, videoH: Int) {
    val viewW = view.width.toFloat()
    val viewH = view.height.toFloat()
    if (viewW <= 0f || viewH <= 0f || videoW <= 0 || videoH <= 0) return
    val scaleX: Float
    val scaleY: Float
    val videoAspect = videoW.toFloat() / videoH.toFloat()
    val viewAspect = viewW / viewH
    if (videoAspect > viewAspect) {
        // Video is wider than screen: fit width, letterbox top/bottom
        scaleX = 1f
        scaleY = viewAspect / videoAspect
    } else {
        // Video is taller than screen: fit height, pillarbox left/right
        scaleX = videoAspect / viewAspect
        scaleY = 1f
    }
    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
    view.setTransform(matrix)
}

@Composable
fun NokiaVideoPlayerScreen(
    file: FileItemEntity?,
    settings: S40Settings,
    videoIndexLabel: String,
    volumePercent: Int,
    isMuted: Boolean,
    playPauseTrigger: Int,
    seekRequestSeq: Int,
    seekDeltaMs: Int,
    restartTrigger: Int,
    onPlaybackStateChanged: (playing: Boolean, positionMs: Int, durationMs: Int) -> Unit,
    onTogglePlayPause: () -> Unit = {}
) {
    if (file == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("video_player_missing"),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.ErrorOutline, contentDescription = "Video missing", tint = Color(0xFFFF8A80), modifier = Modifier.size(34.dp))
                Text("Video not found", fontSize = 13.sp, color = Color.White, fontWeight = FontWeight.Medium)
            }
        }
        return
    }

    val realPath = remember(file.resourceKey) {
        if (FileStorageEngine.isRealFilePath(file.resourceKey)) file.resourceKey.removePrefix("file://") else ""
    }
    val fileExists = remember(realPath) {
        realPath.isNotEmpty() && File(realPath).let { it.exists() && it.length() > 0L }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var mediaPlayer by remember(realPath) { mutableStateOf<MediaPlayer?>(null) }
    var activeSurface by remember(realPath) { mutableStateOf<Surface?>(null) }
    var textureViewRef by remember(realPath) { mutableStateOf<TextureView?>(null) }
    var isPrepared by remember(realPath) { mutableStateOf(false) }
    var isPlaying by remember(realPath) { mutableStateOf(false) }
    var isCompleted by remember(realPath) { mutableStateOf(false) }
    var positionMs by remember(realPath) { mutableIntStateOf(0) }
    var durationMs by remember(realPath) { mutableIntStateOf(0) }
    var videoW by remember(realPath) { mutableIntStateOf(0) }
    var videoH by remember(realPath) { mutableIntStateOf(0) }
    var errorMsg by remember(realPath) {
        mutableStateOf(
            if (fileExists) null else "Video file missing or empty"
        )
    }

    val effVolume = if (isMuted || settings.isSilent) 0f else (volumePercent.coerceIn(0, 100) / 100f)

    // Keep volume synced live
    LaunchedEffect(effVolume, mediaPlayer, isPrepared) {
        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            runCatching { mp.setVolume(effVolume, effVolume) }
        }
    }

    // Track current trigger baselines per file so opening a new video doesn't replay old triggers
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
            onPlaybackStateChanged(isPlaying, positionMs, durationMs)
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
            onPlaybackStateChanged(isPlaying, positionMs, durationMs)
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
            onPlaybackStateChanged(true, 0, durationMs)
        }
    }

    // Poll real video playback position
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
                onPlaybackStateChanged(true, positionMs, durationMs)
            }
            delay(250L)
        }
    }

    // Pause cleanly if app goes to background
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
                            onPlaybackStateChanged(false, positionMs, durationMs)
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

    // Always release MediaPlayer & Surface on leave / file switch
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
            onPlaybackStateChanged(false, 0, 0)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(enabled = errorMsg == null) { onTogglePlayPause() }
            .testTag("video_player_screen")
    ) {
        if (errorMsg == null) {
            androidx.compose.runtime.key(realPath) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                    TextureView(ctx).apply {
                        textureViewRef = this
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
                                        applyFitCenterTransform(this@apply, vw, vh)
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
                                            applyFitCenterTransform(this@apply, videoW, videoH)
                                        }
                                        readyMp.setVolume(effVolume, effVolume)
                                        runCatching {
                                            readyMp.start()
                                            isPlaying = true
                                        }
                                        onPlaybackStateChanged(isPlaying, 0, dur)
                                    }
                                    mp.setOnCompletionListener { doneMp ->
                                        if (listenerMp !== doneMp) return@setOnCompletionListener
                                        isPlaying = false
                                        isCompleted = true
                                        positionMs = durationMs
                                        onPlaybackStateChanged(false, durationMs, durationMs)
                                    }
                                    mp.setOnErrorListener { failedMp, what, extra ->
                                        if (listenerMp !== failedMp) return@setOnErrorListener true
                                        isPlaying = false
                                        isPrepared = false
                                        errorMsg = "Cannot play video ($what/$extra)"
                                        onPlaybackStateChanged(false, 0, 0)
                                        true
                                    }
                                    mp.prepareAsync()
                                }.onFailure { err ->
                                    isPrepared = false
                                    isPlaying = false
                                    errorMsg = err.message?.take(60) ?: "Cannot open video"
                                    runCatching { mp.release() }
                                    if (listenerMp === mp) listenerMp = null
                                    if (mediaPlayer === mp) mediaPlayer = null
                                    onPlaybackStateChanged(false, 0, 0)
                                }
                            }

                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                                applyFitCenterTransform(this@apply, videoW, videoH)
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
                        applyFitCenterTransform(view, videoW, videoH)
                    }
                }
            )
            }
        }

        // Top translucent info bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = file.name,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (videoIndexLabel.isNotEmpty()) {
                    Text(
                        text = videoIndexLabel,
                        fontFamily = S40Mono,
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                Icon(
                    imageVector = if (isMuted || settings.isSilent || volumePercent <= 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = if (isMuted) "Muted" else "Volume $volumePercent percent",
                    tint = if (isMuted) Color(0xFFFFAB91) else Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (isMuted || settings.isSilent) "MUTE" else "$volumePercent%",
                    fontFamily = S40Mono,
                    fontSize = 10.sp,
                    color = if (isMuted) Color(0xFFFFAB91) else Color.White.copy(alpha = 0.9f)
                )
            }
        }

        // Center status: Error, Loading, Paused, or Replay
        when {
            errorMsg != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 18.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xDD1A1014))
                        .border(1.dp, Color(0x66FF5252), RoundedCornerShape(10.dp))
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.ErrorOutline, contentDescription = "Video error", tint = Color(0xFFFF8A80), modifier = Modifier.size(30.dp))
                    Text(
                        text = errorMsg ?: "Playback error",
                        fontSize = 12.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Press Back to return",
                        fontSize = 10.5.sp,
                        color = Color.LightGray
                    )
                }
            }
            !isPrepared -> {
                CircularProgressIndicator(
                    color = settings.theme.accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(32.dp)
                )
            }
            !isPlaying -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color(0xB3000000))
                        .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isCompleted) Icons.Filled.Replay else Icons.Filled.PlayArrow,
                        contentDescription = if (isCompleted) "Replay" else "Paused",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        // Bottom translucent playback bar
        if (errorMsg == null) {
            val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD000000))))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.25f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction.coerceAtLeast(0.01f))
                            .clip(RoundedCornerShape(2.dp))
                            .background(settings.theme.accent)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Playing" else "Paused",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = S40ViewModel.formatDuration(positionMs / 1000),
                            fontFamily = S40Mono,
                            fontSize = 10.5.sp,
                            color = Color.White
                        )
                    }
                    Text(
                        text = "◄► / Hold Seek  ▲▼ Vol",
                        fontFamily = S40Mono,
                        fontSize = 8.5.sp,
                        color = Color.White.copy(alpha = 0.65f)
                    )
                    Text(
                        text = S40ViewModel.formatDuration(durationMs / 1000),
                        fontFamily = S40Mono,
                        fontSize = 10.5.sp,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }
    }
}
