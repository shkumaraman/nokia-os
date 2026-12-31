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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.geometry.Offset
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

private fun applyVideoTransform(view: TextureView, videoW: Int, videoH: Int, fillMode: Boolean) {
    val viewW = view.width.toFloat()
    val viewH = view.height.toFloat()
    if (viewW <= 0f || viewH <= 0f || videoW <= 0 || videoH <= 0) return
    val scaleX: Float
    val scaleY: Float
    val videoAspect = videoW.toFloat() / videoH.toFloat()
    val viewAspect = viewW / viewH
    if (!fillMode) {
        if (videoAspect > viewAspect) {
            // Video is wider than viewport: fit width, letterbox top/bottom
            scaleX = 1f
            scaleY = viewAspect / videoAspect
        } else {
            // Video is taller than viewport: fit height, pillarbox left/right
            scaleX = videoAspect / viewAspect
            scaleY = 1f
        }
    } else {
        if (videoAspect > viewAspect) {
            // Crop sides to fill viewport vertically while keeping exact ratio
            scaleX = videoAspect / viewAspect
            scaleY = 1f
        } else {
            // Crop top/bottom to fill viewport horizontally while keeping exact ratio
            scaleX = 1f
            scaleY = viewAspect / videoAspect
        }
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
    onTogglePlayPause: () -> Unit = {},
    isFullscreen: Boolean = false,
    fillMode: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onToggleFillMode: () -> Unit = {},
    onToggleMute: () -> Unit = {},
    onSeekDelta: (Int) -> Unit = {},
    onOpenOptions: () -> Unit = {},
    onBack: () -> Unit = {}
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

    var showHud by remember(realPath) { mutableStateOf(true) }
    var hudInteractTick by remember(realPath) { mutableIntStateOf(0) }
    val bumpHud: () -> Unit = {
        showHud = true
        hudInteractTick += 1
    }

    LaunchedEffect(playPauseTrigger, seekRequestSeq, restartTrigger, isFullscreen, fillMode, isMuted, volumePercent) {
        if (errorMsg == null) {
            showHud = true
            hudInteractTick += 1
        }
    }

    LaunchedEffect(showHud, hudInteractTick, isPlaying, errorMsg) {
        if (showHud && isPlaying && errorMsg == null) {
            delay(3500L)
            showHud = false
        }
    }

    // Recompute transform cleanly whenever Fill/Fit mode, Fullscreen state, or dimensions change
    LaunchedEffect(fillMode, isFullscreen, videoW, videoH, textureViewRef) {
        val tv = textureViewRef
        if (tv != null && videoW > 0 && videoH > 0) {
            applyVideoTransform(tv, videoW, videoH, fillMode)
        }
    }

    val seekToDirectMs: (Int) -> Unit = { targetMs ->
        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            runCatching {
                val dur = mp.duration.coerceAtLeast(durationMs).coerceAtLeast(0)
                val clamped = targetMs.coerceIn(0, dur)
                mp.seekTo(clamped)
                lastSeekTargetMs = clamped
                lastSeekAtMs = SystemClock.elapsedRealtime()
                positionMs = clamped
                durationMs = dur
                if (clamped < dur) isCompleted = false
                onPlaybackStateChanged(isPlaying, positionMs, durationMs)
            }
        }
        bumpHud()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(errorMsg) {
                if (errorMsg == null) {
                    detectTapGestures(
                        onTap = { showHud = !showHud; if (showHud) hudInteractTick += 1 },
                        onDoubleTap = { onToggleFullscreen(); bumpHud() }
                    )
                }
            }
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
                                applyVideoTransform(tv, videoW, videoH, fillMode)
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
                                        applyVideoTransform(this@apply, vw, vh, fillMode)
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
                                            applyVideoTransform(this@apply, videoW, videoH, fillMode)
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
                                        showHud = true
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
                                applyVideoTransform(this@apply, videoW, videoH, fillMode)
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
                        applyVideoTransform(view, videoW, videoH, fillMode)
                    }
                }
            )
            }
        }

        // Modern minimal top HUD bar (auto-hides during playback)
        AnimatedVisibility(
            visible = showHud || errorMsg != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .then(if (isFullscreen) Modifier.statusBarsPadding() else Modifier)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isFullscreen) {
                    IconButton(
                        onClick = { onBack(); bumpHud() },
                        modifier = Modifier.testTag("video_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Exit full screen",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = file.name,
                        fontSize = if (isFullscreen) 13.5.sp else 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (videoW > 0 && videoH > 0) {
                        Text(
                            text = "${videoW}×${videoH}",
                            fontFamily = S40Mono,
                            fontSize = if (isFullscreen) 9.5.sp else 8.5.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = if (fillMode) 0.28f else 0.14f))
                            .clickable { onToggleFillMode(); bumpHud() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .testTag("video_ratio_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AspectRatio,
                                contentDescription = if (fillMode) "Fill screen" else "Fit video aspect ratio",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (fillMode) "FILL" else "FIT",
                                fontFamily = S40Mono,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                    IconButton(
                        onClick = { onToggleFullscreen(); bumpHud() },
                        modifier = Modifier.testTag("fullscreen_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = if (isFullscreen) "Exit full screen" else "Full screen",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 22.dp else 18.dp)
                        )
                    }
                    if (isFullscreen) {
                        IconButton(
                            onClick = { onOpenOptions(); bumpHud() },
                            modifier = Modifier.testTag("video_options_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = "Video options",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Center playback / error / loading indicator
        when {
            errorMsg != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 18.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xEE181115))
                        .padding(16.dp),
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
                        .size(34.dp)
                )
            }
            showHud || !isPlaying -> {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 26.dp else 16.dp)
                ) {
                    IconButton(
                        onClick = { onSeekDelta(-10_000); bumpHud() },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x66000000))
                            .testTag("video_seek_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay10,
                            contentDescription = "Back 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 26.dp else 20.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(if (isFullscreen) 64.dp else 52.dp)
                            .clip(CircleShape)
                            .background(settings.theme.accent.copy(alpha = 0.90f))
                            .clickable { onTogglePlayPause(); bumpHud() }
                            .semantics { role = Role.Button }
                            .testTag("video_play_pause_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isCompleted -> Icons.Filled.Replay
                                isPlaying -> Icons.Filled.Pause
                                else -> Icons.Filled.PlayArrow
                            },
                            contentDescription = when {
                                isCompleted -> "Replay video"
                                isPlaying -> "Pause video"
                                else -> "Play video"
                            },
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 34.dp else 28.dp)
                        )
                    }
                    IconButton(
                        onClick = { onSeekDelta(10_000); bumpHud() },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x66000000))
                            .testTag("video_seek_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forward10,
                            contentDescription = "Forward 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 26.dp else 20.dp)
                        )
                    }
                }
            }
        }

        // Modern floating frosted-glass bottom seekbar + time & mute capsule
        AnimatedVisibility(
            visible = errorMsg == null && (showHud || !isPlaying),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            var seekBarWidthPx by remember { mutableIntStateOf(1) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD8000000))))
                    .then(if (isFullscreen) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xAA0F172A))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .onSizeChanged { seekBarWidthPx = it.width.coerceAtLeast(1) }
                            .pointerInput(durationMs, isPrepared) {
                                detectTapGestures { offset ->
                                    if (durationMs > 0) {
                                        val target = ((offset.x / seekBarWidthPx.toFloat()).coerceIn(0f, 1f) * durationMs).toInt()
                                        seekToDirectMs(target)
                                    }
                                }
                            }
                            .pointerInput(durationMs, isPrepared) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    if (durationMs > 0) {
                                        val target = ((change.position.x / seekBarWidthPx.toFloat()).coerceIn(0f, 1f) * durationMs).toInt()
                                        seekToDirectMs(target)
                                    }
                                }
                            }
                            .testTag("video_seek_bar"),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        androidx.compose.foundation.Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                        ) {
                            val cy = size.height * 0.5f
                            val trackH = if (isFullscreen) 5.dp.toPx() else 4.dp.toPx()
                            val corner = androidx.compose.ui.geometry.CornerRadius(trackH * 0.5f, trackH * 0.5f)
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.25f),
                                topLeft = Offset(0f, cy - trackH * 0.5f),
                                size = androidx.compose.ui.geometry.Size(size.width, trackH),
                                cornerRadius = corner
                            )
                            val fillW = (size.width * fraction).coerceIn(0f, size.width)
                            if (fillW > 0f) {
                                drawRoundRect(
                                    color = settings.theme.accent,
                                    topLeft = Offset(0f, cy - trackH * 0.5f),
                                    size = androidx.compose.ui.geometry.Size(fillW, trackH),
                                    cornerRadius = corner
                                )
                            }
                            val knobR = if (isFullscreen) 6.5.dp.toPx() else 5.5.dp.toPx()
                            val knobX = fillW.coerceIn(knobR, (size.width - knobR).coerceAtLeast(knobR))
                            drawCircle(color = settings.theme.accent, radius = knobR, center = Offset(knobX, cy))
                            drawCircle(color = Color.White, radius = knobR * 0.48f, center = Offset(knobX, cy))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${S40ViewModel.formatDuration(positionMs / 1000)}  /  ${S40ViewModel.formatDuration(durationMs / 1000)}",
                            fontFamily = S40Mono,
                            fontSize = if (isFullscreen) 11.sp else 9.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.92f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = { onToggleMute(); bumpHud() },
                                modifier = Modifier.testTag("video_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (isMuted || settings.isSilent || volumePercent <= 0) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = if (isMuted) "Muted" else "Volume $volumePercent percent",
                                    tint = if (isMuted) Color(0xFFFFAB91) else Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = if (isMuted || settings.isSilent) "OFF" else "$volumePercent%",
                                fontFamily = S40Mono,
                                fontSize = if (isFullscreen) 10.sp else 9.sp,
                                color = if (isMuted) Color(0xFFFFAB91) else Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }
    }
}
