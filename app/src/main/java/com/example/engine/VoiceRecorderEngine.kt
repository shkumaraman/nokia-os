package com.example.engine

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real Android MediaRecorder engine for Nokia OS Voice Recorder.
 * Records AAC audio in MPEG-4 container (`.m4a`, `audio/mp4`) into the Nokia OS
 * private `Recordings/` folder so saved clips play back in Music Player and Files.
 */
class VoiceRecorderEngine {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null

    val isRecording: Boolean
        get() = recorder != null

    fun start(context: Context): Result<File> {
        if (recorder != null) {
            return Result.failure(IllegalStateException("Recording already in progress"))
        }
        val dir = FileStorageEngine.folderDir(context, "Recordings", "Phone")
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dest = FileStorageEngine.uniqueFile(dir, "Voice_$stamp.m4a")
        val mr = createRecorder(context)
        return try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(44_100)
            mr.setAudioEncodingBitRate(96_000)
            mr.setOutputFile(dest.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            outputFile = dest
            Result.success(dest)
        } catch (t: Throwable) {
            runCatching { mr.reset() }
            runCatching { mr.release() }
            runCatching { if (dest.exists()) dest.delete() }
            recorder = null
            outputFile = null
            Result.failure(t)
        }
    }

    /**
     * Stops active recording and returns the saved `.m4a` file, or null if capture was too short / failed.
     */
    fun stop(): File? {
        val mr = recorder ?: return null
        val file = outputFile
        recorder = null
        outputFile = null
        return try {
            mr.stop()
            mr.reset()
            mr.release()
            if (file != null && file.exists() && file.length() > 0L) file else {
                runCatching { file?.delete() }
                null
            }
        } catch (_: Throwable) {
            runCatching { mr.reset() }
            runCatching { mr.release() }
            runCatching { file?.delete() }
            null
        }
    }

    fun cancel() {
        val mr = recorder ?: return
        val file = outputFile
        recorder = null
        outputFile = null
        runCatching { mr.stop() }
        runCatching { mr.reset() }
        runCatching { mr.release() }
        runCatching { if (file != null && file.exists()) file.delete() }
    }

    fun maxAmplitudeNormalized(): Float {
        val mr = recorder ?: return 0f
        return runCatching { (mr.maxAmplitude / 32767f).coerceIn(0f, 1f) }.getOrDefault(0f)
    }

    @Suppress("DEPRECATION")
    private fun createRecorder(context: Context): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            MediaRecorder()
        }
}
