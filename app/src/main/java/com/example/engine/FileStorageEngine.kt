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
import com.example.data.FileItemEntity
import com.example.nativeos.NokiaNativeBridge
import com.example.viewmodel.FileSortMode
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
    val category: String,
    val isValid: Boolean = true,
    val errorReason: String? = null
)

data class ImportedDiskFile(
    val file: File,
    val displayName: String,
    val folder: String,
    val mimeType: String,
    val sizeKb: Int
)

sealed interface FileBrowserEntry {
    val name: String
    val relPath: String
    val storage: String
    val modifiedAt: Long

    data class Directory(
        override val name: String,
        override val relPath: String,
        override val storage: String,
        val childCount: Int,
        override val modifiedAt: Long,
        val isBuiltIn: Boolean
    ) : FileBrowserEntry

    data class FileItem(
        val entity: FileItemEntity,
        override val relPath: String,
        val existsOnDisk: Boolean
    ) : FileBrowserEntry {
        override val name: String get() = entity.name
        override val storage: String get() = entity.storage.ifBlank { "Phone" }
        override val modifiedAt: Long get() = entity.createdAt
    }
}

data class FileCopyDestination(
    val storage: String,
    val relPath: String,
    val label: String
)

/**
 * Real on-device file storage inside app-private storage (`filesDir/s40_files/`)
 * and optional removable SD card (`<sd>/s40_files/`), backed by Nokia OS C++20 `NokiaFileManagerService`.
 */
object FileStorageEngine {
    val FOLDERS = listOf("Images", "Videos", "Music", "Recordings", "Apps", "Others")

    fun syncNativeStorageRoots(context: Context) {
        val phoneRoot = rootDir(context)
        NokiaNativeBridge.fsSetStorageRoot("Phone", phoneRoot.absolutePath, true)
        val sdRoot = sdCardRootDir(context)
        NokiaNativeBridge.fsSetStorageRoot("MemoryCard", sdRoot?.absolutePath ?: "", sdRoot != null)
    }

    fun rootDir(context: Context): File {
        val dir = File(context.filesDir, "s40_files")
        if (!dir.exists()) dir.mkdirs()
        FOLDERS.forEach { name ->
            val sub = File(dir, name)
            if (!sub.exists()) sub.mkdirs()
        }
        return dir
    }

    fun isBuiltInFolder(folder: String): Boolean {
        val norm = NokiaNativeBridge.fsNormalizeRelPath(folder)
        return norm in FOLDERS
    }

    fun sdCardRootDir(context: Context): File? {
        val sd = S40SystemActions.readRemovableSdCard(context) ?: return null
        val dir = File(sd.rootDir, "s40_files")
        if (!dir.exists()) dir.mkdirs()
        FOLDERS.forEach { name ->
            val sub = File(dir, name)
            if (!sub.exists()) sub.mkdirs()
        }
        return dir
    }

    fun rootDirForStorage(context: Context, storage: String = "Phone"): File {
        if (storage == "MemoryCard") {
            sdCardRootDir(context)?.let { return it }
        }
        return rootDir(context)
    }

    fun resolveRelDir(
        context: Context,
        relPath: String,
        storage: String = "Phone",
        createIfMissing: Boolean = true
    ): File {
        val root = rootDirForStorage(context, storage)
        val norm = NokiaNativeBridge.fsNormalizeRelPath(relPath)
        val dir = if (norm.isEmpty()) root else File(root, norm)
        if (createIfMissing && !dir.exists()) dir.mkdirs()
        return dir
    }

    fun folderDir(context: Context, folder: String, storage: String = "Phone"): File {
        val safeFolder = sanitizeFolderPath(folder)
        return resolveRelDir(context, safeFolder, storage)
    }

    fun relPathForDiskFile(context: Context, filePath: String, storage: String = "Phone"): String? {
        if (!isRealFilePath(filePath)) return null
        val cleanPath = filePath.removePrefix("file://")
        val root = rootDirForStorage(context, storage).canonicalPath
        val fileCanon = runCatching { File(cleanPath).canonicalPath }.getOrNull() ?: return null
        return if (fileCanon == root) {
            ""
        } else if (fileCanon.startsWith(root + File.separator)) {
            fileCanon.substring(root.length + 1).replace(File.separatorChar, '/')
        } else {
            null
        }
    }

    fun detectStorageForPath(context: Context, filePath: String, fallbackStorage: String = "Phone"): String {
        val cleanPath = filePath.removePrefix("file://")
        val sdRoot = sdCardRootDir(context)?.canonicalPath
        val canon = runCatching { File(cleanPath).canonicalPath }.getOrNull() ?: return fallbackStorage.ifBlank { "Phone" }
        if (sdRoot != null && (canon == sdRoot || canon.startsWith(sdRoot + File.separator))) {
            return "MemoryCard"
        }
        return "Phone"
    }

    fun listCustomFolders(context: Context, storage: String = "Phone"): List<String> {
        return try {
            val root = if (storage == "MemoryCard") (sdCardRootDir(context) ?: return emptyList()) else rootDir(context)
            root.listFiles()
                ?.filter { it.isDirectory && it.name !in FOLDERS && !it.name.startsWith(".") }
                ?.map { it.name }
                ?.sortedBy { it.lowercase(Locale.US) }
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun listAllFolders(context: Context, storage: String = "Phone"): List<String> {
        return FOLDERS + listCustomFolders(context, storage)
    }

    fun listAllSubdirectories(context: Context, storage: String = "Phone", maxDepth: Int = 3): List<String> {
        return try {
            val root = if (storage == "MemoryCard") (sdCardRootDir(context) ?: return emptyList()) else rootDir(context)
            val result = mutableListOf<String>()
            fun walk(dir: File, prefix: String, depth: Int) {
                if (depth > maxDepth) return
                val children = dir.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedWith(compareBy<File>({ it.name !in FOLDERS }, { it.name.lowercase(Locale.US) }))
                    ?: emptyList()
                for (c in children) {
                    val rel = if (prefix.isEmpty()) c.name else "$prefix/${c.name}"
                    result.add(rel)
                    walk(c, rel, depth + 1)
                }
            }
            walk(root, "", 1)
            result
        } catch (_: Exception) {
            listAllFolders(context, storage)
        }
    }

    fun createFolderOnDisk(
        context: Context,
        folderName: String,
        storage: String = "Phone",
        parentRelPath: String = ""
    ): File? {
        return try {
            syncNativeStorageRoots(context)
            val relCreated = NokiaNativeBridge.fsCreateFolder(storage, parentRelPath, folderName) ?: return null
            resolveRelDir(context, relCreated, storage)
        } catch (_: Exception) {
            null
        }
    }

    fun renameFolderOnDisk(
        context: Context,
        oldRelPath: String,
        newName: String,
        storage: String = "Phone"
    ): File? {
        if (isBuiltInFolder(oldRelPath)) return null
        return try {
            syncNativeStorageRoots(context)
            val relRenamed = NokiaNativeBridge.fsRenameEntry(storage, oldRelPath, newName) ?: return null
            resolveRelDir(context, relRenamed, storage)
        } catch (_: Exception) {
            null
        }
    }

    fun deleteFolderOnDisk(context: Context, folderRelPath: String, storage: String = "Phone"): Boolean {
        if (isBuiltInFolder(folderRelPath)) return false
        return try {
            syncNativeStorageRoots(context)
            NokiaNativeBridge.fsDeleteEntry(storage, folderRelPath)
        } catch (_: Exception) {
            false
        }
    }

    fun folderDisplayName(folder: String): String {
        val norm = NokiaNativeBridge.fsNormalizeRelPath(folder)
        if (norm.isEmpty()) return "Phone memory"
        return when (norm) {
            "Images" -> "Images"
            "Videos" -> "Videos"
            "Music" -> "Music files"
            "Recordings" -> "Recordings"
            "Apps" -> "Apps & games"
            "Others" -> "Others"
            else -> norm.substringAfterLast('/')
        }
    }

    /**
     * Builds the unified real filesystem index for [relPath] on [storage] (directories + disk files + matching Room rows).
     */
    fun listDirectoryEntries(
        context: Context,
        relPath: String,
        storage: String,
        dbFiles: List<FileItemEntity>,
        sortMode: FileSortMode,
        searchQuery: String = "",
        includeDirectories: Boolean = true
    ): List<FileBrowserEntry> {
        val effStorage = if (storage == "MemoryCard" && sdCardRootDir(context) != null) "MemoryCard" else "Phone"
        val normDir = NokiaNativeBridge.fsNormalizeRelPath(relPath)
        val dir = resolveRelDir(context, normDir, effStorage, createIfMissing = false)
        val query = searchQuery.trim()

        val diskChildren = if (dir.exists() && dir.isDirectory) {
            runCatching {
                dir.listFiles()?.filter { !it.name.startsWith(".") }.orEmpty()
            }.getOrDefault(emptyList())
        } else emptyList()

        val matchedDbIds = HashSet<Long>()
        val dbByCanonPath = HashMap<String, FileItemEntity>()
        dbFiles.forEach { entity ->
            if (isRealFilePath(entity.resourceKey)) {
                val canon = runCatching { File(entity.resourceKey.removePrefix("file://")).canonicalPath }.getOrNull()
                if (canon != null) dbByCanonPath[canon] = entity
            }
        }

        val dirEntries = mutableListOf<FileBrowserEntry.Directory>()
        val fileEntries = mutableListOf<FileBrowserEntry.FileItem>()

        if (includeDirectories) {
            diskChildren.filter { it.isDirectory }.forEach { sub ->
                if (query.isEmpty() || sub.name.contains(query, ignoreCase = true)) {
                    val childRel = if (normDir.isEmpty()) sub.name else "$normDir/${sub.name}"
                    val childCount = runCatching {
                        sub.listFiles()?.count { !it.name.startsWith(".") } ?: 0
                    }.getOrDefault(0)
                    dirEntries.add(
                        FileBrowserEntry.Directory(
                            name = sub.name,
                            relPath = childRel,
                            storage = effStorage,
                            childCount = childCount,
                            modifiedAt = sub.lastModified(),
                            isBuiltIn = isBuiltInFolder(childRel)
                        )
                    )
                }
            }
        }

        var nextSyntheticId = -1L
        diskChildren.filter { it.isFile }.forEach { diskFile ->
            if (query.isNotEmpty() && !diskFile.name.contains(query, ignoreCase = true)) return@forEach
            val canon = runCatching { diskFile.canonicalPath }.getOrDefault(diskFile.absolutePath)
            val existing = dbByCanonPath[canon]
            val mime = existing?.mimeType?.takeIf { it.isNotBlank() }
                ?: guessMimeFromName(diskFile.name)
                ?: "application/octet-stream"
            val kb = ((diskFile.length() + 1023L) / 1024L).coerceAtLeast(1L).toInt()
            val entity = if (existing != null) {
                matchedDbIds.add(existing.id)
                existing.copy(
                    name = diskFile.name,
                    folder = normDir,
                    storage = effStorage,
                    sizeKb = kb
                )
            } else {
                FileItemEntity(
                    id = nextSyntheticId--,
                    name = diskFile.name,
                    folder = normDir,
                    storage = effStorage,
                    mimeType = mime,
                    sizeKb = kb,
                    resourceKey = diskFile.absolutePath,
                    contentText = "",
                    createdAt = diskFile.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            }
            val itemRel = if (normDir.isEmpty()) diskFile.name else "$normDir/${diskFile.name}"
            fileEntries.add(FileBrowserEntry.FileItem(entity = entity, relPath = itemRel, existsOnDisk = true))
        }

        // Also include virtual/Room-only entries scoped cleanly to this exact folder & storage (e.g. unit test fixtures)
        dbFiles.forEach { entity ->
            if (entity.id in matchedDbIds) return@forEach
            val stMatch = storage == "All" || entity.storage == effStorage || (effStorage == "Phone" && entity.storage.isBlank())
            val entityFolder = NokiaNativeBridge.fsNormalizeRelPath(entity.folder)
            if (entityFolder != normDir || !stMatch) return@forEach
            if (query.isNotEmpty() && !entity.name.contains(query, ignoreCase = true)) return@forEach
            // Skip stale disk pointers whose files were deleted outside Room
            if (isRealFilePath(entity.resourceKey)) {
                val f = File(entity.resourceKey.removePrefix("file://"))
                if (!f.exists()) return@forEach
            }
            val itemRel = if (normDir.isEmpty()) entity.name else "$normDir/${entity.name}"
            fileEntries.add(
                FileBrowserEntry.FileItem(
                    entity = entity,
                    relPath = itemRel,
                    existsOnDisk = isRealFilePath(entity.resourceKey)
                )
            )
        }

        val sortedDirs = when (sortMode) {
            FileSortMode.NAME -> dirEntries.sortedBy { it.name.lowercase(Locale.US) }
            FileSortMode.SIZE -> dirEntries.sortedWith(compareByDescending<FileBrowserEntry.Directory> { it.childCount }.thenBy { it.name.lowercase(Locale.US) })
            FileSortMode.DATE -> dirEntries.sortedWith(compareBy<FileBrowserEntry.Directory>({ !it.isBuiltIn }, { it.name.lowercase(Locale.US) }))
        }

        val sortedFiles = when (sortMode) {
            FileSortMode.NAME -> fileEntries.sortedBy { it.name.lowercase(Locale.US) }
            FileSortMode.SIZE -> fileEntries.sortedByDescending { it.entity.sizeKb }
            FileSortMode.DATE -> fileEntries.sortedByDescending { it.entity.createdAt }
        }

        return sortedDirs + sortedFiles
    }

    /**
     * Scans disk children (real files on disk) in [relPath] that are not yet tracked in [dbFiles].
     */
    fun findUntrackedDiskFiles(
        context: Context,
        relPath: String,
        storage: String,
        dbFiles: List<FileItemEntity>
    ): List<FileItemEntity> {
        val effStorage = if (storage == "MemoryCard" && sdCardRootDir(context) != null) "MemoryCard" else "Phone"
        val normDir = NokiaNativeBridge.fsNormalizeRelPath(relPath)
        val dir = resolveRelDir(context, normDir, effStorage, createIfMissing = false)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val knownPaths = dbFiles.mapNotNull { entity ->
            if (isRealFilePath(entity.resourceKey)) {
                runCatching { File(entity.resourceKey.removePrefix("file://")).canonicalPath }.getOrNull()
            } else null
        }.toSet()

        val diskFiles = runCatching {
            dir.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }.orEmpty()
        }.getOrDefault(emptyList())

        val missing = mutableListOf<FileItemEntity>()
        for (f in diskFiles) {
            val canon = runCatching { f.canonicalPath }.getOrDefault(f.absolutePath)
            if (canon in knownPaths) continue
            val mime = guessMimeFromName(f.name) ?: "application/octet-stream"
            val kb = ((f.length() + 1023L) / 1024L).coerceAtLeast(1L).toInt()
            missing.add(
                FileItemEntity(
                    name = f.name,
                    folder = normDir,
                    storage = effStorage,
                    mimeType = mime,
                    sizeKb = kb,
                    resourceKey = f.absolutePath,
                    contentText = "",
                    createdAt = f.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                )
            )
        }
        return missing
    }

    fun countItemsInFolder(
        context: Context,
        relPath: String,
        storage: String,
        dbFiles: List<FileItemEntity>
    ): Int {
        val effStorage = if (storage == "MemoryCard" && sdCardRootDir(context) != null) "MemoryCard" else "Phone"
        val normDir = NokiaNativeBridge.fsNormalizeRelPath(relPath)
        val dir = resolveRelDir(context, normDir, effStorage, createIfMissing = false)
        val diskListing = if (dir.exists() && dir.isDirectory) {
            runCatching { dir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        } else emptyList()
        val diskCount = diskListing.count { !it.name.startsWith(".") }
        val diskPaths = diskListing
            .filter { it.isFile }
            .mapNotNull { runCatching { it.canonicalPath }.getOrNull() }
            .toSet()
        val extraDb = dbFiles.count { entity ->
            val stMatch = entity.storage == effStorage || (effStorage == "Phone" && entity.storage.isBlank())
            val sameFolder = NokiaNativeBridge.fsNormalizeRelPath(entity.folder) == normDir
            if (!stMatch || !sameFolder) return@count false
            if (isRealFilePath(entity.resourceKey)) {
                val f = File(entity.resourceKey.removePrefix("file://"))
                f.exists() && (runCatching { f.canonicalPath }.getOrNull() !in diskPaths)
            } else true
        }
        return diskCount + extraDb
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

    fun isVideoFile(fileName: String, mimeType: String? = null, folder: String? = null): Boolean {
        val lower = fileName.lowercase(Locale.US)
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        if (lower.endsWith(".jar") || lower.endsWith(".jad")) return false
        return mime.startsWith("video/") ||
            lower.endsWith(".mp4") || lower.endsWith(".3gp") || lower.endsWith(".mkv") ||
            lower.endsWith(".webm") || lower.endsWith(".mov") || lower.endsWith(".m4v") ||
            lower.endsWith(".avi")
    }

    fun isAudioFile(fileName: String, mimeType: String? = null, folder: String? = null): Boolean {
        val lower = fileName.lowercase(Locale.US)
        val mime = mimeType.orEmpty().lowercase(Locale.US)
        if (lower.endsWith(".jar") || lower.endsWith(".jad") || isVideoFile(fileName, mimeType, folder)) return false
        return mime.startsWith("audio/") ||
            lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") ||
            lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".flac") ||
            lower.endsWith(".amr") || lower.endsWith(".opus") ||
            lower.endsWith(".mid") || lower.endsWith(".midi")
    }

    fun importFromUri(context: Context, uri: Uri, preferredFolder: String? = null): ImportedDiskFile? {
        return try {
            val cr = context.contentResolver
            val rawName = queryDisplayName(context, uri)
            val mime = cr.getType(uri)
                ?: guessMimeFromName(rawName)
                ?: "application/octet-stream"
            val finalName = sanitizeFileName(ensureExtension(rawName, mime))
            val sanitizedPref = preferredFolder?.let { sanitizeFolderPath(it) }?.takeIf { it.isNotBlank() }
            val targetFolder = sanitizedPref ?: inferFolder(finalName, mime)
            val dir = folderDir(context, targetFolder)
            val destFile = uniqueFile(dir, finalName)

            val maxCopyBytes = when {
                finalName.endsWith(".jar", ignoreCase = true) -> NokiaNativeBridge.MAX_JAR_FILE_BYTES
                finalName.endsWith(".jad", ignoreCase = true) -> 1024L * 1024L
                else -> 256L * 1024L * 1024L
            }
            var copied = 0L
            var exceeded = false
            cr.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        copied += read
                        if (copied > maxCopyBytes) {
                            exceeded = true
                            break
                        }
                        output.write(buf, 0, read)
                    }
                }
            } ?: return null
            if (exceeded) {
                destFile.delete()
                return null
            }

            val kb = ((destFile.length() + 1023L) / 1024L).toInt().coerceAtLeast(1)
            ImportedDiskFile(
                file = destFile,
                displayName = destFile.name,
                folder = targetFolder,
                mimeType = mime,
                sizeKb = kb
            )
        } catch (_: Throwable) {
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

    fun writeTextFile(context: Context, folder: String, fileName: String, content: String, storage: String = "Phone"): File {
        syncNativeStorageRoots(context)
        val normFolder = NokiaNativeBridge.fsNormalizeRelPath(folder)
        val safeName = sanitizeFileName(fileName)
        val createdRel = NokiaNativeBridge.fsWriteTextFile(storage, normFolder, safeName, content)
        if (createdRel != null) {
            return File(rootDirForStorage(context, storage), createdRel)
        }
        val dir = resolveRelDir(context, normFolder, storage)
        val dest = uniqueFile(dir, safeName)
        dest.writeText(content)
        return dest
    }

    fun copyFileOnDisk(context: Context, srcPath: String, targetFolder: String, newName: String, targetStorage: String = "Phone"): File? {
        return try {
            val cleanSrc = srcPath.removePrefix("file://")
            val src = File(cleanSrc)
            if (!src.exists()) return null
            val normFolder = NokiaNativeBridge.fsNormalizeRelPath(targetFolder)
            val srcStorage = detectStorageForPath(context, cleanSrc)
            val srcRel = relPathForDiskFile(context, cleanSrc, srcStorage)
            if (srcRel != null) {
                syncNativeStorageRoots(context)
                val destRel = NokiaNativeBridge.fsCopyEntry(srcStorage, srcRel, targetStorage, normFolder, sanitizeFileName(newName))
                if (destRel != null) {
                    return File(rootDirForStorage(context, targetStorage), destRel)
                }
            }
            val dest = uniqueFile(resolveRelDir(context, normFolder, targetStorage), sanitizeFileName(newName))
            src.copyTo(dest, overwrite = false)
            dest
        } catch (_: Exception) {
            null
        }
    }

    fun moveFileOnDisk(context: Context, srcPath: String, targetFolder: String, name: String, targetStorage: String = "Phone"): File? {
        return try {
            val cleanSrc = srcPath.removePrefix("file://")
            val src = File(cleanSrc)
            if (!src.exists()) return null
            val normFolder = NokiaNativeBridge.fsNormalizeRelPath(targetFolder)
            val srcStorage = detectStorageForPath(context, cleanSrc)
            val srcRel = relPathForDiskFile(context, cleanSrc, srcStorage)
            if (srcRel != null) {
                syncNativeStorageRoots(context)
                val destRel = NokiaNativeBridge.fsMoveEntry(srcStorage, srcRel, targetStorage, normFolder)
                if (destRel != null) {
                    return File(rootDirForStorage(context, targetStorage), destRel)
                }
            }
            val dest = uniqueFile(resolveRelDir(context, normFolder, targetStorage), sanitizeFileName(name))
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

    fun renameFileOnDisk(context: Context, srcPath: String, newName: String): File? {
        return try {
            val cleanSrc = srcPath.removePrefix("file://")
            val src = File(cleanSrc)
            if (!src.exists() || !src.isFile) return null
            val cleanName = sanitizeFileName(newName)
            if (cleanName.isBlank()) return null
            val srcStorage = detectStorageForPath(context, cleanSrc)
            val srcRel = relPathForDiskFile(context, cleanSrc, srcStorage)
            if (srcRel != null) {
                syncNativeStorageRoots(context)
                val renamedRel = NokiaNativeBridge.fsRenameEntry(srcStorage, srcRel, cleanName)
                if (renamedRel != null) {
                    return File(rootDirForStorage(context, srcStorage), renamedRel)
                }
                return null
            }
            renameFileOnDisk(cleanSrc, cleanName)
        } catch (_: Exception) {
            null
        }
    }

    fun renameFileOnDisk(srcPath: String, newName: String): File? {
        return try {
            val src = File(srcPath.removePrefix("file://"))
            if (!src.exists() || !src.isFile) return null
            val cleanName = sanitizeFileName(newName)
            if (cleanName.isBlank()) return null
            val dest = File(src.parentFile, cleanName)
            if (src.canonicalPath == dest.canonicalPath) return src
            if (dest.exists()) return null
            if (src.renameTo(dest)) dest else null
        } catch (_: Exception) {
            null
        }
    }

    fun deleteFileOnDisk(context: Context, path: String): Boolean {
        return try {
            if (!isRealFilePath(path)) return true
            val cleanPath = path.removePrefix("file://")
            val storage = detectStorageForPath(context, cleanPath)
            val rel = relPathForDiskFile(context, cleanPath, storage)
            if (rel != null && rel.isNotEmpty()) {
                syncNativeStorageRoots(context)
                return NokiaNativeBridge.fsDeleteEntry(storage, rel)
            }
            deleteFileOnDisk(cleanPath)
        } catch (_: Exception) {
            false
        }
    }

    fun deleteFileOnDisk(path: String): Boolean {
        return try {
            if (path.startsWith("/") || path.startsWith("file://")) {
                val f = File(path.removePrefix("file://"))
                if (f.exists()) f.deleteRecursively() else true
            } else true
        } catch (_: Exception) {
            false
        }
    }

    fun totalUsedBytes(context: Context, storage: String = "Phone"): Long {
        return try {
            val root = if (storage == "MemoryCard") (sdCardRootDir(context) ?: return 0L) else rootDir(context)
            root.walkTopDown().filter { it.isFile }.sumOf { it.length() }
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
            val bmp = BitmapFactory.decodeFile(realPath, opts) ?: return null
            val orient = runCatching {
                android.media.ExifInterface(realPath).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
            val matrix = android.graphics.Matrix()
            when (orient) {
                android.media.ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                android.media.ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                android.media.ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                android.media.ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
                android.media.ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
                else -> return bmp
            }
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            if (rotated !== bmp && !bmp.isRecycled) bmp.recycle()
            rotated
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
        var isValid = true
        var errorReason: String? = null

        val fileBytes = jarFile.length()
        val osStatus = NokiaNativeBridge.fsValidateJarFile(jarFile.absolutePath)
        if (osStatus == NokiaNativeBridge.JarValidationStatus.MISSING_OR_EMPTY) {
            return ParsedJarInfo(
                name = name,
                vendor = vendor,
                version = version,
                mainClass = mainClass,
                profile = profile,
                config = config,
                rawManifest = "Empty or missing JAR archive",
                sizeKb = 0,
                entryCount = 0,
                classEntries = emptyList(),
                category = "Collection",
                isValid = false,
                errorReason = "JAR file is empty or missing"
            )
        }
        if (osStatus == NokiaNativeBridge.JarValidationStatus.TOO_LARGE) {
            val sizeKb = ((fileBytes + 1023L) / 1024L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            return ParsedJarInfo(
                name = name,
                vendor = vendor,
                version = version,
                mainClass = mainClass,
                profile = profile,
                config = config,
                rawManifest = "JAR archive exceeds 32 MB limit",
                sizeKb = sizeKb,
                entryCount = 0,
                classEntries = emptyList(),
                category = "Collection",
                isValid = false,
                errorReason = "JAR file too large (max 32 MB)"
            )
        }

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
                        val mBytes = zip.getInputStream(entry).use { stream ->
                            com.example.j2me.JarClassLoader.readBounded(stream, com.example.j2me.JarClassLoader.MAX_MANIFEST_BYTES)
                        }
                        if (mBytes != null) {
                            rawManifest = mBytes.toString(Charsets.UTF_8)
                        }
                    }
                }
            }
            if (entryCount == 0) {
                isValid = false
                errorReason = "JAR archive contains no entries"
            } else if (rawManifest.isNotBlank()) {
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
        } catch (_: Throwable) {
            isValid = false
            errorReason = "Corrupted or invalid JAR archive"
            rawManifest = "Invalid or unreadable JAR archive"
        }

        val lower = "$name ${jarFile.name}".lowercase(Locale.US)
        val isGame = listOf("game", "bounce", "snake", "race", "bloxx", "impact", "chess", "run", "arcade", "rally", "soccer", "cricket", "sonic", "mario", "asphalt", "diamond", "rush", "puzzle")
            .any { lower.contains(it) }
        val sizeKb = ((fileBytes + 1023L) / 1024L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1)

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
            category = if (isGame) "Games" else "Collection",
            isValid = isValid,
            errorReason = errorReason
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

    private val extToMime = mapOf(
        "jar" to "application/java-archive",
        "jad" to "text/vnd.sun.j2me.app-descriptor",
        "txt" to "text/plain",
        "html" to "text/html",
        "htm" to "text/html",
        "css" to "text/css",
        "js" to "application/javascript",
        "json" to "application/json",
        "xml" to "application/xml",
        "csv" to "text/csv",
        "pdf" to "application/pdf",
        "zip" to "application/zip",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "svg" to "image/svg+xml",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "m4a" to "audio/mp4",
        "amr" to "audio/amr",
        "mid" to "audio/midi",
        "midi" to "audio/midi",
        "mp4" to "video/mp4",
        "3gp" to "video/3gpp",
        "webm" to "video/webm",
        "mkv" to "video/x-matroska"
    )

    private val mimeToExt = mapOf(
        "application/java-archive" to "jar",
        "text/vnd.sun.j2me.app-descriptor" to "jad",
        "text/plain" to "txt",
        "text/html" to "html",
        "application/json" to "json",
        "application/pdf" to "pdf",
        "application/zip" to "zip",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "audio/mpeg" to "mp3",
        "audio/wav" to "wav",
        "audio/ogg" to "ogg",
        "audio/mp4" to "m4a",
        "video/mp4" to "mp4",
        "video/3gpp" to "3gp",
        "video/webm" to "webm"
    )

    fun guessMimeFromName(name: String): String? {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return if (ext.isNotEmpty()) extToMime[ext] else null
    }

    fun guessExtensionFromMime(mime: String?): String? {
        val clean = mime?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        return mimeToExt[clean]
    }

    fun guessFileName(url: String, contentDisposition: String?, mimeType: String?): String {
        val cdName = contentDisposition?.let { cd ->
            val utf8Match = Regex("filename\\*\\s*=\\s*UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(cd)
            if (utf8Match != null) {
                runCatching { java.net.URLDecoder.decode(utf8Match.groupValues[1].trim(), "UTF-8") }.getOrNull()
            } else {
                Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE)
                    .find(cd)?.groupValues?.get(1)?.trim()
            }
        }?.takeIf { it.isNotBlank() }

        val urlName = if (cdName == null) {
            val noQuery = url.substringBefore('#').substringBefore('?')
            val last = noQuery.substringAfterLast('/', "")
            runCatching { java.net.URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
                .takeIf { it.isNotBlank() && it != "download" }
        } else null

        val base = sanitizeFileName(cdName ?: urlName ?: "download")
        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US)
        return if (!base.contains('.') && !cleanMime.isNullOrBlank()) {
            ensureExtension(base, cleanMime)
        } else if (!base.contains('.')) {
            "$base.bin"
        } else {
            base
        }
    }

    private fun ensureExtension(name: String, mime: String): String {
        if (name.contains('.')) return name
        val ext = guessExtensionFromMime(mime)
        return if (!ext.isNullOrBlank()) "$name.$ext" else name
    }

    fun sanitizeFileName(name: String): String {
        val clean = name.replace("..", "").replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        return clean.ifBlank { "file_${System.currentTimeMillis() % 10000}" }
    }

    fun sanitizeFolderName(name: String): String {
        return name
            .replace("..", "")
            .replace(Regex("[\\\\/:*?\"<>|]"), "")
            .trim()
            .trim('.')
    }

    fun sanitizeFolderPath(path: String): String {
        return NokiaNativeBridge.fsNormalizeRelPath(path)
    }

    fun uniqueFile(dir: File, name: String): File {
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
