package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class MediaTrackMeta(
    val artist: String = "Unknown",
    val durationMs: Long = 0L,
    val hasEmbeddedArt: Boolean = false
)

/**
 * Thread-safe, IO-backed metadata and thumbnail cache for audio album art,
 * video keyframe thumbnails, and duration/artist extraction via MediaMetadataRetriever.
 */
object MediaMetadataCache {
    private const val MAX_BITMAP_ENTRIES = 64
    private const val MAX_THUMB_DIM_PX = 256

    private val metaMap = ConcurrentHashMap<String, MediaTrackMeta>()
    private val bitmapCache = object : LruCache<String, Bitmap>(MAX_BITMAP_ENTRIES) {}
    private val negativeBitmapKeys = ConcurrentHashMap.newKeySet<String>()

    private val _cacheVersion = MutableStateFlow(0)
    val cacheVersion: StateFlow<Int> = _cacheVersion.asStateFlow()

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "--:--"
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatSizeLabel(sizeKb: Int): String {
        val kb = sizeKb.coerceAtLeast(0)
        return when {
            kb >= 1024 -> {
                val mb = kb / 1024.0
                if (mb >= 10.0) "${mb.toInt()} MB" else String.format(Locale.US, "%.1f MB", mb)
            }
            else -> "$kb KB"
        }
    }

    fun peekMeta(resourceKey: String): MediaTrackMeta? =
        if (resourceKey.isBlank()) null else metaMap[resourceKey]

    fun peekBitmap(cacheKey: String): Bitmap? {
        if (cacheKey.isBlank()) return null
        val bmp = bitmapCache.get(cacheKey)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun putTestMeta(resourceKey: String, meta: MediaTrackMeta) {
        if (resourceKey.isNotBlank()) {
            metaMap[resourceKey] = meta
            _cacheVersion.value = _cacheVersion.value + 1
        }
    }

    fun clearAll() {
        metaMap.clear()
        negativeBitmapKeys.clear()
        bitmapCache.evictAll()
        _cacheVersion.value = _cacheVersion.value + 1
    }

    suspend fun getOrLoadAudioInfo(
        context: Context,
        resourceKey: String
    ): Pair<MediaTrackMeta, Bitmap?> = withContext(Dispatchers.IO) {
        if (resourceKey.isBlank()) return@withContext MediaTrackMeta() to null
        val cachedMeta = metaMap[resourceKey]
        val artKey = "aud:$resourceKey"
        val cachedBmp = peekBitmap(artKey)
        if (cachedMeta != null && (cachedBmp != null || !cachedMeta.hasEmbeddedArt || negativeBitmapKeys.contains(artKey))) {
            return@withContext cachedMeta to cachedBmp
        }

        val retriever = MediaMetadataRetriever()
        var artist = "Unknown"
        var durationMs = 0L
        var artBitmap: Bitmap? = cachedBmp
        var hasArt = cachedBmp != null
        try {
            if (configureRetriever(context, retriever, resourceKey)) {
                val rawArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                if (!rawArtist.isNullOrBlank()) {
                    artist = rawArtist.trim()
                }
                val rawDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                durationMs = rawDur?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                if (artBitmap == null && !negativeBitmapKeys.contains(artKey)) {
                    val bytes = retriever.embeddedPicture
                    if (bytes != null && bytes.isNotEmpty()) {
                        val decoded = decodeSampledBytes(bytes, MAX_THUMB_DIM_PX)
                        if (decoded != null) {
                            artBitmap = decoded
                            hasArt = true
                            bitmapCache.put(artKey, decoded)
                        } else {
                            negativeBitmapKeys.add(artKey)
                        }
                    } else {
                        negativeBitmapKeys.add(artKey)
                    }
                }
            } else {
                negativeBitmapKeys.add(artKey)
            }
        } catch (_: Throwable) {
            negativeBitmapKeys.add(artKey)
        } finally {
            runCatching { retriever.release() }
        }
        val result = MediaTrackMeta(artist = artist, durationMs = durationMs, hasEmbeddedArt = hasArt)
        metaMap[resourceKey] = result
        _cacheVersion.value = _cacheVersion.value + 1
        result to artBitmap
    }

    suspend fun getOrLoadVideoInfo(
        context: Context,
        resourceKey: String
    ): Pair<MediaTrackMeta, Bitmap?> = withContext(Dispatchers.IO) {
        if (resourceKey.isBlank()) return@withContext MediaTrackMeta() to null
        val cachedMeta = metaMap[resourceKey]
        val vidKey = "vid:$resourceKey"
        val cachedBmp = peekBitmap(vidKey)
        if (cachedMeta != null && (cachedBmp != null || negativeBitmapKeys.contains(vidKey))) {
            return@withContext cachedMeta to cachedBmp
        }

        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var frameBmp: Bitmap? = cachedBmp
        try {
            if (configureRetriever(context, retriever, resourceKey)) {
                val rawDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                durationMs = rawDur?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                if (frameBmp == null && !negativeBitmapKeys.contains(vidKey)) {
                    val seekUs = if (durationMs > 2500L) 1_000_000L else 0L
                    val rawFrame = retriever.getFrameAtTime(seekUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(-1L)
                    if (rawFrame != null && !rawFrame.isRecycled) {
                        val scaled = scaleBitmapToMax(rawFrame, MAX_THUMB_DIM_PX)
                        if (scaled !== rawFrame && !rawFrame.isRecycled) {
                            rawFrame.recycle()
                        }
                        frameBmp = scaled
                        bitmapCache.put(vidKey, scaled)
                    } else {
                        negativeBitmapKeys.add(vidKey)
                    }
                }
            } else {
                negativeBitmapKeys.add(vidKey)
            }
        } catch (_: Throwable) {
            negativeBitmapKeys.add(vidKey)
        } finally {
            runCatching { retriever.release() }
        }
        val result = MediaTrackMeta(artist = "", durationMs = durationMs, hasEmbeddedArt = frameBmp != null)
        metaMap[resourceKey] = result
        _cacheVersion.value = _cacheVersion.value + 1
        result to frameBmp
    }

    suspend fun getOrLoadImageThumbnail(
        context: Context,
        resourceKey: String
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (resourceKey.isBlank()) return@withContext null
        val imgKey = "img:$resourceKey"
        peekBitmap(imgKey)?.let { return@withContext it }
        if (negativeBitmapKeys.contains(imgKey)) return@withContext null

        val bmp = runCatching {
            if (resourceKey.startsWith("wp:")) {
                val resName = resourceKey.removePrefix("wp:").trim()
                val resId = if (resName.isNotEmpty()) {
                    context.resources.getIdentifier(resName, "drawable", context.packageName)
                } else 0
                if (resId != 0) decodeSampledResource(context, resId, MAX_THUMB_DIM_PX) else null
            } else if (resourceKey.startsWith("content://")) {
                val uri = Uri.parse(resourceKey)
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, MAX_THUMB_DIM_PX)
                opts.inJustDecodeBounds = false
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } else {
                val path = resourceKey.removePrefix("file://")
                val file = File(path)
                if (!file.exists()) {
                    null
                } else {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, MAX_THUMB_DIM_PX)
                    opts.inJustDecodeBounds = false
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                }
            }
        }.getOrNull()

        if (bmp != null && !bmp.isRecycled) {
            bitmapCache.put(imgKey, bmp)
            _cacheVersion.value = _cacheVersion.value + 1
            bmp
        } else {
            negativeBitmapKeys.add(imgKey)
            null
        }
    }

    private fun configureRetriever(
        context: Context,
        retriever: MediaMetadataRetriever,
        resourceKey: String
    ): Boolean {
        return if (resourceKey.startsWith("content://")) {
            retriever.setDataSource(context, Uri.parse(resourceKey))
            true
        } else {
            val clean = resourceKey.removePrefix("file://")
            val file = File(clean)
            if (!file.exists() || !file.canRead()) {
                false
            } else {
                retriever.setDataSource(file.absolutePath)
                true
            }
        }
    }

    private fun decodeSampledBytes(bytes: ByteArray, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
        opts.inJustDecodeBounds = false
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val scaled = scaleBitmapToMax(bmp, maxDim)
        if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
        return scaled
    }

    private fun decodeSampledResource(context: Context, resId: Int, maxDim: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, opts)
        opts.inSampleSize = computeInSampleSize(opts.outWidth, opts.outHeight, maxDim)
        opts.inJustDecodeBounds = false
        val bmp = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return null
        val scaled = scaleBitmapToMax(bmp, maxDim)
        if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
        return scaled
    }

    private fun computeInSampleSize(w: Int, h: Int, maxDim: Int): Int {
        var sample = 1
        val maxSide = maxOf(w, h)
        if (maxSide > maxDim && maxDim > 0) {
            while ((maxSide / sample) >= maxDim * 2) {
                sample *= 2
            }
        }
        return sample
    }

    private fun scaleBitmapToMax(bmp: Bitmap, maxDim: Int): Bitmap {
        val w = bmp.width
        val h = bmp.height
        val maxSide = maxOf(w, h)
        if (maxSide <= maxDim || w <= 0 || h <= 0) return bmp
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val dstW = (w * ratio).toInt().coerceAtLeast(1)
        val dstH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bmp, dstW, dstH, true)
    }
}
