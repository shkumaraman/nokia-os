package com.example.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.os.Build
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.nativeos.NokiaNativeBridge
import com.example.platform.HostSurfaceCommand
import com.example.platform.HostSurfaceState
import com.example.platform.NokiaHalHostAdapter
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import java.util.Locale

private class NoImeWebView(context: Context) : WebView(context) {
    override fun onCheckIsTextEditor(): Boolean = false
}

/**
 * Pure C++20 Framebuffer display host.
 * Draws the 480x600 RGBA_8888 C++ framebuffer directly on top of hardware surface cutouts
 * (CameraX viewfinder, TextureView Video Player, or WebView Browser) when active.
 */
@Composable
fun NokiaScreenHost(
    hostAdapter: NokiaHalHostAdapter,
    surfaceState: HostSurfaceState,
    onRequestPermission: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val framebuffer = remember {
        Bitmap.createBitmap(480, 600, Bitmap.Config.ARGB_8888).apply { setHasAlpha(true) }
    }
    var frameRevision by remember { mutableIntStateOf(0) }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }

    LaunchedEffect(Unit) {
        while (isActive) {
            val now = System.currentTimeMillis()
            NokiaNativeBridge.tick(now)
            if (NokiaNativeBridge.renderFramebuffer(framebuffer)) {
                frameRevision++
            }
            delay(33L)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("nokia_framebuffer_host")
    ) {
        val fbHeight = maxHeight
        when (surfaceState.mode) {
            NokiaNativeBridge.SURFACE_CAMERA_STILL,
            NokiaNativeBridge.SURFACE_CAMERA_VIDEO -> {
                CameraHardwareLayer(
                    isVideo = surfaceState.mode == NokiaNativeBridge.SURFACE_CAMERA_VIDEO,
                    frontLens = surfaceState.frontLens,
                    hostAdapter = hostAdapter,
                    onRequestPermission = onRequestPermission,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = fbHeight * (168f / 600f),
                            bottom = fbHeight * (68f / 600f)
                        )
                )
            }
            NokiaNativeBridge.SURFACE_VIDEO_PLAYER -> {
                VideoHardwareLayer(
                    initialPath = surfaceState.arg,
                    hostAdapter = hostAdapter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            NokiaNativeBridge.SURFACE_BROWSER_WEBVIEW -> {
                BrowserHardwareLayer(
                    targetUrl = surfaceState.arg,
                    hostAdapter = hostAdapter,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = fbHeight * (174f / 600f),
                            bottom = fbHeight * (68f / 600f)
                        )
                )
            }
        }

        // Crisp 480x600 C++ RGBA Framebuffer layered over hardware cutouts
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .testTag("nokia_framebuffer_canvas")
        ) {
            @Suppress("UNUSED_VARIABLE")
            val rev = frameRevision
            val dst = RectF(0f, 0f, size.width, size.height)
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawBitmap(framebuffer, null, dst, paint)
            }
        }

        if (surfaceState.mode == NokiaNativeBridge.SURFACE_BOOT_VIDEO) {
            BootVideoHardwareLayer(
                hostAdapter = hostAdapter,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun BootVideoHardwareLayer(
    hostAdapter: NokiaHalHostAdapter,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }
    var playerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var completed by remember { mutableStateOf(false) }

    fun finishBootVideo() {
        if (!completed) {
            completed = true
            NokiaNativeBridge.updateHostSurfaceStatus(
                NokiaNativeBridge.MEDIA_STOPPED,
                0L,
                0L,
                "boot_video_done"
            )
        }
    }

    LaunchedEffect(surfaceRef) {
        val surf = surfaceRef ?: return@LaunchedEffect
        val afd = hostAdapter.openBootHandshakeVideoFd()
        val filePath = if (afd == null) hostAdapter.bootHandshakeVideoFilePath() else null
        if (afd == null && filePath == null) {
            finishBootVideo()
            return@LaunchedEffect
        }
        var allocatedMp: MediaPlayer? = null
        runCatching {
            val mp = MediaPlayer()
            allocatedMp = mp
            mp.apply {
                setSurface(surf)
                if (afd != null) {
                    afd.use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                } else if (filePath != null) {
                    setDataSource(filePath)
                }
                isLooping = false
                setOnPreparedListener { ready ->
                    ready.start()
                }
                setOnCompletionListener {
                    finishBootVideo()
                }
                setOnErrorListener { _, _, _ ->
                    finishBootVideo()
                    true
                }
                prepareAsync()
            }
            playerRef = mp
        }.onFailure {
            runCatching { allocatedMp?.release() }
            finishBootVideo()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { playerRef?.release() }
            playerRef = null
            runCatching { surfaceRef?.release() }
            surfaceRef = null
        }
    }

    AndroidView(
        factory = {
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        surfaceRef = Surface(st)
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        runCatching { playerRef?.setSurface(null) }
                        runCatching { surfaceRef?.release() }
                        surfaceRef = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier.testTag("boot_handshake_video_view")
    )
}

@Composable
private fun CameraHardwareLayer(
    isVideo: Boolean,
    frontLens: Boolean,
    hostAdapter: NokiaHalHostAdapter,
    onRequestPermission: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    val hasCameraPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    LaunchedEffect(hasCameraPerm) {
        if (!hasCameraPerm) {
            onRequestPermission(Manifest.permission.CAMERA)
        }
    }
    if (!hasCameraPerm) return

    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var pendingRecordPath by remember { mutableStateOf<String?>(null) }

    @SuppressLint("MissingPermission")
    fun beginRecording(vc: VideoCapture<Recorder>, outPath: String) {
        runCatching { activeRecording?.stop() }
        val f = File(outPath).apply { parentFile?.mkdirs() }
        val out = FileOutputOptions.Builder(f).build()
        val pending = vc.output.prepareRecording(context, out).let { prep ->
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (hasMic) prep.withAudioEnabled() else prep
        }
        var startedRec: Recording? = null
        startedRec = pending.start(mainExecutor) { ev ->
            if (ev is VideoRecordEvent.Finalize) {
                if (ev.hasError()) {
                    val msg = ev.cause?.message ?: "Recording error (${ev.error})"
                    NokiaNativeBridge.updateHostSurfaceStatus(NokiaNativeBridge.MEDIA_ERROR, 0L, 0L, msg)
                }
                if (activeRecording === startedRec) {
                    activeRecording = null
                }
            }
        }
        activeRecording = startedRec
    }

    DisposableEffect(lifecycleOwner, isVideo, frontLens) {
        var disposed = false
        var boundProvider: ProcessCameraProvider? = null
        val future = runCatching { ProcessCameraProvider.getInstance(context) }.getOrNull()
        val bindRunnable = Runnable {
            if (disposed || future == null) return@Runnable
            runCatching {
                val provider = future.get()
                boundProvider = provider
                val desired = if (frontLens) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val selector = when {
                    provider.hasCamera(desired) -> desired
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    else -> CameraSelector.DEFAULT_FRONT_CAMERA
                }
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                provider.unbindAll()
                if (isVideo) {
                    val rec = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.fromOrderedList(
                                listOf(Quality.HD, Quality.SD, Quality.LOWEST),
                                FallbackStrategy.higherQualityOrLowerThan(Quality.LOWEST)
                            )
                        ).build()
                    val vc = VideoCapture.withOutput(rec)
                    cameraRef = provider.bindToLifecycle(lifecycleOwner, selector, preview, vc)
                    imageCaptureRef = null
                    videoCaptureRef = vc
                    val queued = pendingRecordPath
                    if (!queued.isNullOrBlank()) {
                        pendingRecordPath = null
                        beginRecording(vc, queued)
                    }
                } else {
                    val ic = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    cameraRef = provider.bindToLifecycle(lifecycleOwner, selector, preview, ic)
                    videoCaptureRef = null
                    imageCaptureRef = ic
                }
            }
        }
        future?.addListener(bindRunnable, mainExecutor)
        onDispose {
            disposed = true
            pendingRecordPath = null
            runCatching { activeRecording?.stop() }
            activeRecording = null
            cameraRef = null
            imageCaptureRef = null
            videoCaptureRef = null
            runCatching { boundProvider?.unbindAll() }
        }
    }

    LaunchedEffect(frontLens, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        hostAdapter.cameraParams.collect { params ->
            cam.cameraInfo.zoomState.value?.let { zs ->
                runCatching { cam.cameraControl.setZoomRatio(params.zoomRatio.coerceIn(zs.minZoomRatio, zs.maxZoomRatio)) }
            }
            if (cam.cameraInfo.hasFlashUnit() && !frontLens) {
                runCatching { cam.cameraControl.enableTorch(params.flashEnabled) }
            }
            val cm = ColorMatrix()
            when (params.filterIdx) {
                1 -> cm.setSaturation(0f) // Mono
                2 -> cm.setScale(1.1f, 0.95f, 0.72f, 1f) // Sepia
                3 -> cm.set(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                ) // Negative
            }
            if (params.filterIdx == 0) {
                previewView.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
            } else {
                previewView.setLayerType(
                    android.view.View.LAYER_TYPE_HARDWARE,
                    Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        hostAdapter.commands.collect { cmd ->
            when (cmd) {
                is HostSurfaceCommand.CapturePhoto -> {
                    val ic = imageCaptureRef ?: return@collect
                    val f = File(cmd.outPath).apply { parentFile?.mkdirs() }
                    val opts = ImageCapture.OutputFileOptions.Builder(f).build()
                    ic.takePicture(opts, mainExecutor, object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) = Unit
                        override fun onError(exception: ImageCaptureException) {
                            NokiaNativeBridge.updateHostSurfaceStatus(
                                NokiaNativeBridge.MEDIA_ERROR,
                                0L,
                                0L,
                                exception.message ?: "Photo capture failed"
                            )
                        }
                    })
                }
                is HostSurfaceCommand.StartRecording -> {
                    val vc = videoCaptureRef
                    if (vc == null) {
                        pendingRecordPath = cmd.outPath
                    } else {
                        pendingRecordPath = null
                        beginRecording(vc, cmd.outPath)
                    }
                }
                is HostSurfaceCommand.StopRecording -> {
                    pendingRecordPath = null
                    runCatching { activeRecording?.stop() }
                    activeRecording = null
                }
                is HostSurfaceCommand.PauseRecording -> {
                    runCatching {
                        if (cmd.paused) activeRecording?.pause() else activeRecording?.resume()
                    }
                }
                else -> Unit
            }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier.testTag("camera_hardware_view")
    )
}

@Composable
private fun VideoHardwareLayer(
    initialPath: String,
    hostAdapter: NokiaHalHostAdapter,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var surfaceRef by remember { mutableStateOf<Surface?>(null) }
    var playerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPrepared by remember { mutableStateOf(false) }
    var activePath by remember(initialPath) { mutableStateOf(initialPath) }
    var openSeq by remember { mutableIntStateOf(0) }
    var lastPositionMs by remember(activePath, openSeq) { mutableStateOf(0L) }
    var volumeFraction by remember { mutableStateOf(0.8f) }
    var isMuted by remember { mutableStateOf(false) }

    fun prepareAndPlay(path: String, surface: Surface) {
        val clean = path.removePrefix("file://")
        val f = File(clean)
        if (!f.exists() || f.length() == 0L) {
            isPrepared = false
            NokiaNativeBridge.updateHostSurfaceStatus(NokiaNativeBridge.MEDIA_ERROR, 0L, 0L, "Video file missing")
            return
        }
        isPrepared = false
        runCatching { playerRef?.release() }
        playerRef = null
        runCatching {
            val mp = MediaPlayer().apply {
                setSurface(surface)
                setDataSource(clean)
                setOnPreparedListener { ready ->
                    isPrepared = true
                    val v = if (isMuted) 0f else volumeFraction
                    runCatching { ready.setVolume(v, v) }
                    val dur = ready.duration.toLong().coerceAtLeast(0L)
                    val resumeAt = if (dur > 0L) lastPositionMs.coerceIn(0L, dur) else 0L
                    if (resumeAt > 0L) {
                        runCatching { ready.seekTo(resumeAt.toInt()) }
                    }
                    ready.start()
                    NokiaNativeBridge.updateHostSurfaceStatus(
                        NokiaNativeBridge.MEDIA_PLAYING,
                        resumeAt,
                        dur,
                        ""
                    )
                }
                setOnCompletionListener { ready ->
                    lastPositionMs = 0L
                    NokiaNativeBridge.updateHostSurfaceStatus(
                        NokiaNativeBridge.MEDIA_STOPPED,
                        0L,
                        ready.duration.toLong().coerceAtLeast(0L),
                        ""
                    )
                }
                setOnErrorListener { _, what, extra ->
                    isPrepared = false
                    NokiaNativeBridge.updateHostSurfaceStatus(NokiaNativeBridge.MEDIA_ERROR, 0L, 0L, "Video error ($what/$extra)")
                    true
                }
                prepareAsync()
            }
            playerRef = mp
        }.onFailure { err ->
            isPrepared = false
            NokiaNativeBridge.updateHostSurfaceStatus(NokiaNativeBridge.MEDIA_ERROR, 0L, 0L, err.message ?: "Video unsupported")
        }
    }

    LaunchedEffect(surfaceRef, activePath, openSeq) {
        val surf = surfaceRef ?: return@LaunchedEffect
        if (activePath.isNotBlank()) {
            prepareAndPlay(activePath, surf)
        }
    }

    LaunchedEffect(playerRef, isPrepared) {
        while (isActive) {
            val mp = playerRef
            if (mp != null && isPrepared && runCatching { mp.isPlaying }.getOrDefault(false)) {
                val pos = mp.currentPosition.toLong().coerceAtLeast(0L)
                lastPositionMs = pos
                NokiaNativeBridge.updateHostSurfaceStatus(
                    NokiaNativeBridge.MEDIA_PLAYING,
                    pos,
                    mp.duration.toLong().coerceAtLeast(0L),
                    ""
                )
            }
            delay(250L)
        }
    }

    LaunchedEffect(Unit) {
        hostAdapter.commands.collect { cmd ->
            val mp = playerRef
            when (cmd) {
                is HostSurfaceCommand.VideoOpen -> {
                    activePath = cmd.path
                    openSeq++
                }
                is HostSurfaceCommand.VideoPlay -> {
                    runCatching {
                        if (mp != null && isPrepared) {
                            mp.start()
                            NokiaNativeBridge.updateHostSurfaceStatus(
                                NokiaNativeBridge.MEDIA_PLAYING,
                                mp.currentPosition.toLong().coerceAtLeast(0L),
                                mp.duration.toLong().coerceAtLeast(0L),
                                ""
                            )
                        }
                    }
                }
                is HostSurfaceCommand.VideoPause -> {
                    runCatching {
                        if (mp != null && isPrepared && mp.isPlaying) {
                            mp.pause()
                            NokiaNativeBridge.updateHostSurfaceStatus(
                                NokiaNativeBridge.MEDIA_PAUSED,
                                mp.currentPosition.toLong().coerceAtLeast(0L),
                                mp.duration.toLong().coerceAtLeast(0L),
                                ""
                            )
                        }
                    }
                }
                is HostSurfaceCommand.VideoStop -> {
                    isPrepared = false
                    lastPositionMs = 0L
                    runCatching { mp?.stop() }
                    runCatching { mp?.release() }
                    playerRef = null
                    NokiaNativeBridge.updateHostSurfaceStatus(NokiaNativeBridge.MEDIA_STOPPED, 0L, 0L, "")
                }
                is HostSurfaceCommand.VideoSeek -> {
                    runCatching {
                        if (mp != null && isPrepared) {
                            val dur = mp.duration.toLong().coerceAtLeast(0L)
                            val targetMs = cmd.posMs.coerceIn(0L, dur)
                            lastPositionMs = targetMs
                            mp.seekTo(targetMs.toInt())
                            val state = if (mp.isPlaying) NokiaNativeBridge.MEDIA_PLAYING else NokiaNativeBridge.MEDIA_PAUSED
                            NokiaNativeBridge.updateHostSurfaceStatus(state, targetMs, dur, "")
                        }
                    }
                }
                is HostSurfaceCommand.VideoVolume -> {
                    volumeFraction = cmd.percent.coerceIn(0, 100) / 100f
                    val v = if (isMuted) 0f else volumeFraction
                    runCatching { mp?.setVolume(v, v) }
                }
                is HostSurfaceCommand.VideoMuted -> {
                    isMuted = cmd.muted
                    val v = if (isMuted) 0f else volumeFraction
                    runCatching { mp?.setVolume(v, v) }
                }
                else -> Unit
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isPrepared = false
            runCatching { playerRef?.release() }
            playerRef = null
            runCatching { surfaceRef?.release() }
            surfaceRef = null
        }
    }

    AndroidView(
        factory = {
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                        surfaceRef = Surface(st)
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        playerRef?.let { mp ->
                            if (isPrepared) {
                                runCatching { lastPositionMs = mp.currentPosition.toLong().coerceAtLeast(0L) }
                            }
                            runCatching { mp.setSurface(null) }
                        }
                        runCatching { surfaceRef?.release() }
                        surfaceRef = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier.testTag("video_hardware_view")
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserHardwareLayer(
    targetUrl: String,
    hostAdapter: NokiaHalHostAdapter,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val browserConfig by hostAdapter.browserConfig.collectAsState()
    var webViewRef by remember { mutableStateOf<NoImeWebView?>(null) }
    var lastLoadedUrl by remember { mutableStateOf("") }
    val defaultUa = remember(context) { runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull().orEmpty() }
    var appliedDesktopMode by remember { mutableStateOf(browserConfig.desktopMode) }

    fun applyConfig(wv: NoImeWebView) {
        wv.settings.apply {
            javaScriptEnabled = browserConfig.jsEnabled
            loadsImagesAutomatically = browserConfig.imagesEnabled
            blockNetworkImage = !browserConfig.imagesEnabled
            javaScriptCanOpenWindowsAutomatically = !browserConfig.popupBlock
            setSupportMultipleWindows(browserConfig.popupBlock)
            val desiredUa = if (browserConfig.desktopMode) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
            } else {
                defaultUa.ifBlank { null }
            }
            if (userAgentString != desiredUa) {
                userAgentString = desiredUa
            }
        }
    }

    LaunchedEffect(webViewRef, browserConfig) {
        val wv = webViewRef ?: return@LaunchedEffect
        applyConfig(wv)
        if (appliedDesktopMode != browserConfig.desktopMode) {
            appliedDesktopMode = browserConfig.desktopMode
            if (lastLoadedUrl.isNotBlank()) wv.reload()
        }
    }

    LaunchedEffect(targetUrl, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        val clean = targetUrl.trim()
        if (clean.isNotEmpty() && clean != lastLoadedUrl) {
            val lower = clean.lowercase(Locale.US)
            if (lower.startsWith("https://") || lower.startsWith("http://") || lower == "about:blank") {
                lastLoadedUrl = clean
                wv.loadUrl(clean)
            }
        }
    }

    LaunchedEffect(Unit) {
        hostAdapter.commands.collect { cmd ->
            if (cmd is HostSurfaceCommand.BrowserAction) {
                val wv = webViewRef ?: return@collect
                when (cmd.cmd) {
                    "back" -> if (wv.canGoBack()) wv.goBack()
                    "reload" -> wv.reload()
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webViewRef?.stopLoading() }
            runCatching { webViewRef?.destroy() }
            webViewRef = null
        }
    }

    AndroidView(
        factory = {
            NoImeWebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.apply {
                    domStorageEnabled = true
                    useWideViewPort = true
                    loadWithOverviewMode = true
                    setSupportZoom(true)
                    builtInZoomControls = false
                    displayZoomControls = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }
                applyConfig(this)
                CookieManager.getInstance().setAcceptCookie(true)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val u = request?.url?.toString().orEmpty().lowercase(Locale.US)
                        return !(u.startsWith("https://") || u.startsWith("http://") || u == "about:blank")
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val finalUrl = url.orEmpty()
                        lastLoadedUrl = finalUrl
                        NokiaNativeBridge.browserNavigationEvent(finalUrl, view?.title.orEmpty(), 100)
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        NokiaNativeBridge.browserNavigationEvent(
                            view?.url.orEmpty(),
                            view?.title.orEmpty(),
                            newProgress
                        )
                    }
                }
                webViewRef = this
            }
        },
        modifier = modifier.testTag("browser_hardware_view")
    )
}
