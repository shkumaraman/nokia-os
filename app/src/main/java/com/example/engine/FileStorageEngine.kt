package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipFile

data class ParsedJarInfo(
    val name: String,
    val vendor: String,
    val version: String,
    val mainClass: String,
    val profile: String,
    val config: String,
    val rawManifest: String,
    val sizeKb: Int,
    val entryCount: Int,
    val classEntries: List<String>,
    val category: String
)

data class ImportedDiskFile(
    val file: File,
    val displayName: String,
    val folder: String,
    val mimeType: String,
    val sizeKb: Int
)

/**
 * Real on-device file storage inside app-private storage (`filesDir/s40_files/`).
 * Keeps real files, real byte sizes, real JPEG captures, and real `.jar` archives on disk.
 */
object FileStorageEngine {
    val FOLDERS = listOf("Images", "Videos", "Music", "Recordings", "Apps", "Others")

    fun rootDir(context: Context): File {
        val dir = File(context.filesDir, "s40_files")
        if (!dir.exists()) dir.mkdirs()
        FOLDERS.forEach { name ->
            val sub = File(dir, name)
            if (!sub.exists()) sub.mkdirs()
        }
        return dir
    }

    fun folderDir(context: Context, folder: String): File {
        val safeFolder = if (folder in FOLDERS) folder else "Others"
        val dir = File(rootDir(context), safeFolder)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun folderDisplayName(folder: String): String = when (folder) {
        "Images" -> "Images"
        "Videos" -> "Videos"
        "Music" -> "Music files"
        "Recordings" -> "Recordings"
        "Apps" -> "Apps & .jar"
        else -> "Others"
    }

    fun inferFolder(fileName: String, mimeType: String?): String {
        val lower = fileName.lowercase(Locale.US)
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        return when {
            lower.endsWith(".jar") || lower.endsWith(".jad") ||
                mime.contains("java-archive") -> "Apps"
            mime.startsWith("image/") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".gif") -> "Images"
            mime.startsWith("video/") || lower.endsWith(".mp4") || lower.endsWith(".3gp") ||
                lower.endsWith(".mkv") || lower.endsWith(".webm") -> "Videos"
            lower.endsWith(".amr") || mime == "audio/amr" -> "Recordings"
            mime.startsWith("audio/") || lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
                lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".mid") -> "Music"
            else -> "Others"
        }
    }

    fun importFromUri(context: Context, uri: Uri, preferredFolder: String? = null): ImportedDiskFile? {
        return try {
            val cr = context.contentResolver
            val rawName = queryDisplayName(context, uri)
            val mime = cr.getType(uri)
                ?: guessMimeFromName(rawName)
                ?: "application/octet-stream"
            val finalName = sanitizeFileName(ensureExtension(rawName, mime))
            val targetFolder = preferredFolder?.takeIf { it in FOLDERS } ?: inferFolder(finalName, mime)
            val dir = folderDir(context, targetFolder)
            val destFile = uniqueFile(dir, finalName)

            cr.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            val kb = ((destFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
            ImportedDiskFile(
                file = destFile,
                displayName = destFile.name,
                folder = targetFolder,
                mimeType = mime,
                sizeKb = kb
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveCameraFrame(
        context: Context,
        fileName: String,
        filter: String,
        width: Int = 640,
        height: Int = 480
    ): File {
        val dir = folderDir(context, "Images")
        val dest = uniqueFile(dir, sanitizeFileName(fileName))
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val baseCenter = when (filter) {
            "Sepia" -> AndroidColor.rgb(42, 30, 18)
            "Negative" -> AndroidColor.rgb(225, 228, 232)
            "Greyscale" -> AndroidColor.rgb(34, 34, 34)
            else -> AndroidColor.rgb(22, 26, 34)
        }
        val baseEdge = when (filter) {
            "Sepia" -> AndroidColor.rgb(18, 12, 8)
            "Negative" -> AndroidColor.rgb(190, 195, 204)
            else -> AndroidColor.rgb(6, 8, 12)
        }
        val paint = Paint().apply {
            shader = RadialGradient(
                width * 0.5f, height * 0.5f, width * 0.72f,
                baseCenter, baseEdge, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        FileOutputStream(dest).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        bmp.recycle()
        return dest
    }

    fun writeTextFile(context: Context, folder: String, fileName: String, content: String): File {
        val dir = folderDir(context, folder)
        val safeName = sanitizeFileName(fileName)
        val dest = uniqueFile(dir, safeName)
        dest.writeText(content)
        return dest
    }

    fun copyFileOnDisk(context: Context, srcPath: String, targetFolder: String, newName: String): File? {
        return try {
            val src = File(srcPath.removePrefix("file://"))
            if (!src.exists()) return null
            val dest = uniqueFile(folderDir(context, targetFolder), sanitizeFileName(newName))
            src.copyTo(dest, overwrite = false)
            dest
        } catch (_: Exception) {
            null
        }
    }

    fun moveFileOnDisk(context: Context, srcPath: String, targetFolder: String, name: String): File? {
        return try {
            val src = File(srcPath.removePrefix("file://"))
            if (!src.exists()) return null
            val dest = uniqueFile(folderDir(context, targetFolder), sanitizeFileName(name))
            if (src.absolutePath == dest.absolutePath) return src
            if (src.renameTo(dest)) {
                dest
            } else {
                src.copyTo(dest, overwrite = false)
                src.delete()
                dest
            }
        } catch (_: Exception) {
            null
        }
    }

    fun renameFileOnDisk(srcPath: String, newName: String): File? {
        return try {
            val src = File(srcPath.removePrefix("file://"))
            if (!src.exists()) return null
            val dest = File(src.parentFile, sanitizeFileName(newName))
            if (src.renameTo(dest)) dest else null
        } catch (_: Exception) {
            null
        }
    }

    fun deleteFileOnDisk(path: String): Boolean {
        return try {
            if (path.startsWith("/") || path.startsWith("file://")) {
                val f = File(path.removePrefix("file://"))
                if (f.exists()) f.delete() else true
            } else true
        } catch (_: Exception) {
            false
        }
    }

    fun totalUsedBytes(context: Context): Long {
        return try {
            rootDir(context).walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } catch (_: Exception) {
            0L
        }
    }

    fun formatSize(sizeKb: Int): String = when {
        sizeKb >= 1024 -> String.format(Locale.US, "%.1f MB", sizeKb / 1024f)
        else -> "$sizeKb KB"
    }

    fun isRealFilePath(resourceKey: String): Boolean {
        if (resourceKey.isBlank()) return false
        return resourceKey.startsWith("/") || resourceKey.startsWith("file://")
    }

    fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        return try {
            val realPath = path.removePrefix("file://")
            val file = File(realPath)
            if (!file.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(realPath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= reqWidth && bounds.outHeight / (sample * 2) >= reqHeight) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(realPath, opts)
        } catch (_: Exception) {
            null
        }
    }

    fun parseJarFile(jarFile: File): ParsedJarInfo {
        var name = jarFile.nameWithoutExtension
        var vendor = "Unknown"
        var version = "1.0"
        var mainClass = "CustomMidlet"
        var profile = "MIDP-2.0"
        var config = "CLDC-1.1"
        var rawManifest = ""
        val classes = mutableListOf<String>()
        var entryCount = 0

        try {
            ZipFile(jarFile).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    entryCount++
                    if (entry.name.endsWith(".class") && classes.size < 40) {
                        classes.add(entry.name)
                    }
                    if (entry.name.equals("META-INF/MANIFEST.MF", ignoreCase = true)) {
                        rawManifest = zip.getInputStream(entry).bufferedReader().use { it.readText() }
                    }
                }
            }
            if (rawManifest.isNotBlank()) {
                val unfolded = rawManifest
                    .replace("\r\n ", "")
                    .replace("\n ", "")
                val map = unfolded.lines()
                    .mapNotNull { line ->
                        val idx = line.indexOf(':')
                        if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
                    }
                    .toMap()
                name = map["MIDlet-Name"]?.takeIf { it.isNotBlank() } ?: name
                vendor = map["MIDlet-Vendor"]?.takeIf { it.isNotBlank() } ?: vendor
                version = map["MIDlet-Version"]?.takeIf { it.isNotBlank() } ?: version
                profile = map["MicroEdition-Profile"]?.takeIf { it.isNotBlank() } ?: profile
                config = map["MicroEdition-Configuration"]?.takeIf { it.isNotBlank() } ?: config
                val m1 = map["MIDlet-1"]
                if (!m1.isNullOrBlank()) {
                    val parts = m1.split(",").map { it.trim() }
                    if (parts.size >= 3 && parts[2].isNotBlank()) mainClass = parts[2]
                }
            }
        } catch (_: Exception) {
            rawManifest = "Invalid or unreadable JAR archive"
        }

        val lower = "$name ${jarFile.name}".lowercase(Locale.US)
        val isGame = listOf("game", "bounce", "snake", "race", "bloxx", "impact", "chess", "run", "arcade", "rally", "soccer", "cricket", "sonic", "mario", "asphalt", "diamond", "rush", "puzzle")
            .any { lower.contains(it) }
        val sizeKb = ((jarFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)

        return ParsedJarInfo(
            name = name,
            vendor = vendor,
            version = version,
            mainClass = mainClass,
            profile = profile,
            config = config,
            rawManifest = rawManifest.ifBlank { "No MANIFEST.MF found in archive." },
            sizeKb = sizeKb,
            entryCount = entryCount,
            classEntries = classes,
            category = if (isGame) "Games" else "Collection"
        )
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val n = cursor.getString(idx)
                    if (!n.isNullOrBlank()) return n
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file_${System.currentTimeMillis()}"
    }

    private fun guessMimeFromName(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext == "jar") return "application/java-archive"
        if (ext == "jad") return "text/vnd.sun.j2me.app-descriptor"
        return if (ext.isNotEmpty()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) else null
    }

    private fun ensureExtension(name: String, mime: String): String {
        if (name.contains('.')) return name
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
        return if (!ext.isNullOrBlank()) "$name.$ext" else name
    }

    private fun sanitizeFileName(name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return clean.ifBlank { "file_${System.currentTimeMillis() % 10000}" }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "${base}_$i.$ext" else "${base}_$i"
            candidate = File(dir, nextName)
            i++
        }
        return candidate
    }
}
