package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.FileStorageEngine
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Live CameraX viewfinder rendered directly inside the Nokia S40 OS screen.
 * Captures real photos/videos into Nokia S40 OS storage without launching Android's Camera app.
 */
@Composable
fun NokiaOsCameraPreview(
    isVideo: Boolean,
    useFrontCamera: Boolean,
    zoomRatio: Float,
    torchEnabled: Boolean = false,
    nightMode: Boolean = false,
    cameraQuality: String = "High",
    cameraFilter: String = "Normal",
    captureTrigger: Int,
    videoToggleTrigger: Int,
    onRecordingStateChanged: (Boolean) -> Unit,
    onPhotoCaptured: (File) -> Unit,
    onVideoSaved: (File) -> Unit,
    onCameraError: (String) -> Unit,
    onCameraClosed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    val latestOnRecording by rememberUpdatedState(onRecordingStateChanged)
    val latestOnPhoto by rememberUpdatedState(onPhotoCaptured)
    val latestOnVideo by rememberUpdatedState(onVideoSaved)
    val latestOnError by rememberUpdatedState(onCameraError)
    val latestOnCameraClosed by rememberUpdatedState(onCameraClosed)
    val latestTorchEnabled by rememberUpdatedState(torchEnabled)
    val latestFilter by rememberUpdatedState(cameraFilter)

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCaptureRef by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }
    // Track already-seen triggers so re-entering or switching modes never fires a stale action.
    var handledCaptureTrigger by remember { mutableIntStateOf(captureTrigger) }
    var handledVideoTrigger by remember { mutableIntStateOf(videoToggleTrigger) }

    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            clipToOutline = true
        }
    }

    DisposableEffect(lifecycleOwner, isVideo, useFrontCamera) {
        var disposed = false
        var boundProvider: ProcessCameraProvider? = null
        var boundUseCases: List<UseCase> = emptyList()
        previewError = null

        val future = try {
            ProcessCameraProvider.getInstance(context)
        } catch (_: Exception) {
            previewError = "Camera unavailable"
            latestOnError("Camera unavailable")
            null
        }

        val bindRunnable = Runnable {
            if (disposed || future == null) return@Runnable
            try {
                val provider = future.get()
                boundProvider = provider

                val desiredSelector = if (useFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val selector = when {
                    provider.hasCamera(desiredSelector) -> desiredSelector
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> {
                        previewError = "No camera lens found"
                        latestOnError("No camera lens found")
                        return@Runnable
                    }
                }

                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                provider.unbindAll()
                val bound = if (isVideo) {
                    val primaryRecorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.fromOrderedList(
                                listOf(Quality.HD, Quality.SD, Quality.FHD, Quality.LOWEST),
                                FallbackStrategy.higherQualityOrLowerThan(Quality.LOWEST)
                            )
                        )
                        .build()
                    val primaryVc = VideoCapture.withOutput(primaryRecorder)
                    try {
                        val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, primaryVc)
                        imageCaptureRef = null
                        videoCaptureRef = primaryVc
                        boundUseCases = listOf(preview, primaryVc)
                        cam
                    } catch (_: Exception) {
                        provider.unbindAll()
                        val fallbackRecorder = Recorder.Builder().build()
                        val fallbackVc = VideoCapture.withOutput(fallbackRecorder)
                        val fallbackPreview = Preview.Builder().build().also {
                            it.setSurfaceProvider(previewView.surfaceProvider)
                        }
                        val cam = provider.bindToLifecycle(lifecycleOwner, selector, fallbackPreview, fallbackVc)
                        imageCaptureRef = null
                        videoCaptureRef = fallbackVc
                        boundUseCases = listOf(fallbackPreview, fallbackVc)
                        cam
                    }
                } else {
                    val jpegQ = when (cameraQuality) {
                        "Basic" -> 68
                        "Normal" -> 82
                        else -> 95
                    }
                    val ic = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setJpegQuality(jpegQ)
                        .build()
                    videoCaptureRef = null
                    imageCaptureRef = ic
                    boundUseCases = listOf(preview, ic)
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, ic)
                }
                cameraRef = bound
                val zState = bound.cameraInfo.zoomState.value
                if (zState != null) {
                    bound.cameraControl.setZoomRatio(zoomRatio.coerceIn(zState.minZoomRatio, zState.maxZoomRatio))
                }
                if (bound.cameraInfo.hasFlashUnit() && !useFrontCamera) {
                    runCatching { bound.cameraControl.enableTorch(latestTorchEnabled) }
                }
            } catch (e: Exception) {
                val detail = e.localizedMessage?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                previewError = "Unable to start camera preview$detail"
                latestOnError("Unable to start camera preview")
            }
        }

        future?.addListener(bindRunnable, mainExecutor)

        onDispose {
            disposed = true
            val rec = activeRecording
            activeRecording = null
            if (rec != null) {
                runCatching { rec.stop() }
            }
            latestOnRecording(false)
            cameraRef = null
            imageCaptureRef = null
            videoCaptureRef = null
            runCatching {
                if (boundUseCases.isNotEmpty()) {
                    boundProvider?.unbind(*boundUseCases.toTypedArray())
                }
            }
            latestOnCameraClosed()
        }
    }

    LaunchedEffect(zoomRatio, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        val zState = cam.cameraInfo.zoomState.value ?: return@LaunchedEffect
        runCatching {
            cam.cameraControl.setZoomRatio(zoomRatio.coerceIn(zState.minZoomRatio, zState.maxZoomRatio))
        }
    }

    LaunchedEffect(torchEnabled, useFrontCamera, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        if (cam.cameraInfo.hasFlashUnit()) {
            runCatching {
                cam.cameraControl.enableTorch(torchEnabled && !useFrontCamera)
            }
        }
    }

    LaunchedEffect(nightMode, cameraRef) {
        val cam = cameraRef ?: return@LaunchedEffect
        val exp = cam.cameraInfo.exposureState
        if (exp.isExposureCompensationSupported) {
            val range = exp.exposureCompensationRange
            val targetIdx = if (nightMode) (range.upper / 2).coerceAtLeast(1).coerceAtMost(range.upper) else 0
            if (range.contains(targetIdx)) {
                runCatching { cam.cameraControl.setExposureCompensationIndex(targetIdx) }
            }
        }
    }

    LaunchedEffect(captureTrigger) {
        if (captureTrigger <= handledCaptureTrigger) return@LaunchedEffect
        handledCaptureTrigger = captureTrigger
        if (isVideo) return@LaunchedEffect
        val ic = imageCaptureRef ?: run {
            latestOnError("Camera not ready")
            return@LaunchedEffect
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dir = FileStorageEngine.folderDir(context, "Images")
        val outFile = FileStorageEngine.uniqueFile(dir, "CAM_$stamp.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
        val chosenFilter = latestFilter
        ic.takePicture(
            opts,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    if (outFile.exists() && outFile.length() > 0L) {
                        if (chosenFilter != "Normal") {
                            java.util.concurrent.Executors.newSingleThreadExecutor().execute {
                                applyCameraFilterToJpegFile(outFile, chosenFilter)
                                mainExecutor.execute { latestOnPhoto(outFile) }
                            }
                        } else {
                            latestOnPhoto(outFile)
                        }
                    } else {
                        outFile.delete()
                        latestOnError("Photo capture failed")
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    outFile.delete()
                    latestOnError("Photo capture failed")
                }
            }
        )
    }

    LaunchedEffect(videoToggleTrigger) {
        if (videoToggleTrigger <= handledVideoTrigger) return@LaunchedEffect
        handledVideoTrigger = videoToggleTrigger
        if (!isVideo) return@LaunchedEffect
        val currentRec = activeRecording
        if (currentRec != null) {
            runCatching { currentRec.stop() }
            return@LaunchedEffect
        }
        val vc = videoCaptureRef ?: run {
            latestOnError("Video camera not ready")
            return@LaunchedEffect
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dir = FileStorageEngine.folderDir(context, "Videos")
        if (!dir.exists()) dir.mkdirs()
        val outFile = FileStorageEngine.uniqueFile(dir, "VID_$stamp.mp4")
        val fileOpts = FileOutputOptions.Builder(outFile).build()
        val hasMicPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        fun startRecording(enableAudio: Boolean): Boolean {
            return try {
                var pending = vc.output.prepareRecording(context, fileOpts)
                if (enableAudio) {
                    pending = try {
                        pending.withAudioEnabled()
                    } catch (_: SecurityException) {
                        vc.output.prepareRecording(context, fileOpts)
                    }
                }
                val recording = pending.start(mainExecutor) { event ->
                    when (event) {
                        is VideoRecordEvent.Start -> latestOnRecording(true)
                        is VideoRecordEvent.Finalize -> {
                            activeRecording = null
                            latestOnRecording(false)
                            val err = event.error
                            val acceptableFinalize = !event.hasError() ||
                                err == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE ||
                                err == VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED ||
                                err == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
                            if (acceptableFinalize && outFile.exists() && outFile.length() > 0L) {
                                latestOnVideo(outFile)
                            } else {
                                outFile.delete()
                                if (event.hasError()) {
                                    val msg = when (err) {
                                        VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> "Storage full"
                                        VideoRecordEvent.Finalize.ERROR_ENCODING_FAILED -> "Video encoder failed"
                                        VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA -> "No video data captured"
                                        VideoRecordEvent.Finalize.ERROR_RECORDER_ERROR -> "Recorder unavailable"
                                        VideoRecordEvent.Finalize.ERROR_INVALID_OUTPUT_OPTIONS -> "Invalid video output path"
                                        else -> "Video recording failed (code $err)"
                                    }
                                    latestOnError(msg)
                                }
                            }
                        }
                    }
                }
                activeRecording = recording
                true
            } catch (_: Exception) {
                false
            }
        }

        val started = startRecording(hasMicPermission) || (hasMicPermission && startRecording(false))
        if (!started) {
            outFile.delete()
            latestOnRecording(false)
            latestOnError("Unable to start video recording")
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier
                .fillMaxSize()
                .testTag("nokia_camera_preview")
        )
        previewError?.let { err ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xDD0A0E14))
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = err,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun applyCameraFilterToJpegFile(file: File, filter: String) {
    try {
        val raw = FileStorageEngine.decodeSampledBitmap(file.absolutePath, 1920, 1920) ?: return
        val out = Bitmap.createBitmap(raw.width, raw.height, Bitmap.Config.ARGB_8888)
        val cm = ColorMatrix()
        when (filter) {
            "Greyscale" -> cm.setSaturation(0f)
            "Sepia" -> {
                cm.setSaturation(0f)
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.08f, 0f, 0f, 0f, 18f,
                            0f, 0.94f, 0f, 0f, 8f,
                            0f, 0f, 0.74f, 0f, -8f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            "Negative" -> cm.set(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            else -> {
                raw.recycle()
                out.recycle()
                return
            }
        }
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
        Canvas(out).drawBitmap(raw, 0f, 0f, paint)
        raw.recycle()
        file.outputStream().use { fos ->
            out.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        out.recycle()
    } catch (_: Throwable) {
    }
}
