package com.example.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import java.util.zip.ZipFile

/**
 * Extracts and caches authentic `MIDlet-Icon` / `MIDlet-1` PNG/image icons directly
 * from real `.jar` archives on disk, returning null safely when absent or invalid.
 */
object JarIconExtractor {
    private val cache = object : LruCache<String, Bitmap>(64) {}

    fun extractManifestIconPath(rawManifest: String): String? {
        if (rawManifest.isBlank()) return null
        val unfolded = rawManifest
            .replace("\r\n ", "")
            .replace("\n ", "")
        val map = unfolded.lines()
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
            }
            .toMap()

        val explicit = map["MIDlet-Icon"]?.trim()?.trimStart('/')
        if (!explicit.isNullOrBlank()) return explicit

        val midlet1 = map["MIDlet-1"]
        if (!midlet1.isNullOrBlank()) {
            val parts = midlet1.split(",")
            if (parts.size >= 2) {
                val icon = parts[1].trim().trimStart('/')
                if (icon.isNotBlank()) return icon
            }
        }
        return null
    }

    fun getIcon(jarPath: String): Bitmap? {
        val cleanPath = jarPath.removePrefix("file://")
        if (cleanPath.isBlank()) return null
        cache.get(cleanPath)?.let { if (!it.isRecycled) return it }

        val file = File(cleanPath)
        if (!file.exists() || !file.isFile) return null
        if (!file.name.endsWith(".jar", ignoreCase = true)) return null
        if (file.length() <= 0L || file.length() > com.example.j2me.JarClassLoader.MAX_JAR_FILE_BYTES) return null

        val bmp = try {
            ZipFile(file).use { zip ->
                val manifestEntry = zip.getEntry("META-INF/MANIFEST.MF")
                    ?: zip.entries().asSequence().firstOrNull {
                        it.name.equals("META-INF/MANIFEST.MF", ignoreCase = true)
                    }
                val manifestText = manifestEntry?.let { entry ->
                    zip.getInputStream(entry).use { stream ->
                        com.example.j2me.JarClassLoader.readBounded(stream, com.example.j2me.JarClassLoader.MAX_MANIFEST_BYTES)
                            ?.toString(Charsets.UTF_8)
                    }
                }.orEmpty()

                val iconPath = extractManifestIconPath(manifestText)
                val targetEntry = when {
                    !iconPath.isNullOrBlank() ->
                        zip.getEntry(iconPath)
                            ?: zip.entries().asSequence().firstOrNull {
                                it.name.equals(iconPath, ignoreCase = true) ||
                                    it.name.endsWith("/$iconPath", ignoreCase = true)
                            }
                    else -> null
                } ?: zip.entries().asSequence().firstOrNull { entry ->
                    val lower = entry.name.lowercase()
                    !entry.isDirectory &&
                        (lower.endsWith("icon.png") || lower.endsWith("icon.jpg") || lower.endsWith("ic.png"))
                }

                targetEntry?.let { entry ->
                    zip.getInputStream(entry).use { stream ->
                        val bytes = com.example.j2me.JarClassLoader.readBounded(stream, 2 * 1024 * 1024)
                        if (bytes != null && bytes.isNotEmpty()) {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        } else null
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }

        if (bmp != null) {
            cache.put(cleanPath, bmp)
        }
        return bmp
    }
}
