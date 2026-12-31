package com.example.j2me

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Loads `.class` bytecode files, `META-INF/MANIFEST.MF` properties, and resource bytes
 * directly from any `.jar` MIDlet archive (pure data read — no DexClassLoader / DCL).
 * Enforces file size and decompressed memory caps so corrupt or huge JARs never crash the host.
 */
class JarClassLoader(val jarFile: File) {
    private val classBytesCache = HashMap<String, ByteArray>()
    private val resourceCache = HashMap<String, ByteArray>()
    private val parsedCache = java.util.concurrent.ConcurrentHashMap<String, JvmClassFile>()
    private val subclassCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    val manifestProps: Map<String, String>
    val mainMidletName: String
    val mainMidletClass: String?
    val classNames: List<String>
    val loadError: String?

    init {
        val rawManifest = StringBuilder()
        val names = mutableListOf<String>()
        var err: String? = null
        var totalCachedBytes = 0L

        when (com.example.nativeos.NokiaNativeBridge.fsValidateJarFile(jarFile.absolutePath)) {
            com.example.nativeos.NokiaNativeBridge.JarValidationStatus.MISSING_OR_EMPTY -> {
                err = "JAR file is missing or empty"
            }
            com.example.nativeos.NokiaNativeBridge.JarValidationStatus.TOO_LARGE -> {
                err = "JAR file too large (max ${MAX_JAR_FILE_BYTES / (1024 * 1024)} MB)"
            }
            com.example.nativeos.NokiaNativeBridge.JarValidationStatus.NOT_A_JAR -> {
                err = "Not a valid .jar archive"
            }
            com.example.nativeos.NokiaNativeBridge.JarValidationStatus.OK -> {
                try {
                ZipFile(jarFile).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val norm = entry.name.replace('\\', '/')
                        if (norm.equals("META-INF/MANIFEST.MF", ignoreCase = true)) {
                            val bytes = zip.getInputStream(entry).use { readBounded(it, MAX_MANIFEST_BYTES) }
                            if (bytes != null) rawManifest.append(bytes.toString(Charsets.UTF_8))
                        } else if (norm.endsWith(".class")) {
                            if (entry.size > MAX_CLASS_BYTES || totalCachedBytes >= MAX_TOTAL_DECOMPRESSED_BYTES) continue
                            val bytes = zip.getInputStream(entry).use { readBounded(it, MAX_CLASS_BYTES) } ?: continue
                            if (totalCachedBytes + bytes.size > MAX_TOTAL_DECOMPRESSED_BYTES) {
                                err = "JAR archive exceeds VM memory budget"
                                break
                            }
                            totalCachedBytes += bytes.size
                            val internal = norm.removeSuffix(".class")
                            classBytesCache[internal] = bytes
                            names.add(internal)
                        } else {
                            if (entry.size > MAX_RESOURCE_BYTES || totalCachedBytes >= MAX_TOTAL_DECOMPRESSED_BYTES) continue
                            val remaining = (MAX_TOTAL_DECOMPRESSED_BYTES - totalCachedBytes)
                                .coerceAtMost(MAX_RESOURCE_BYTES.toLong()).toInt()
                            val bytes = zip.getInputStream(entry).use { readBounded(it, remaining) } ?: continue
                            totalCachedBytes += bytes.size
                            resourceCache[norm] = bytes
                            if (!norm.startsWith("/")) {
                                resourceCache["/$norm"] = bytes
                            }
                        }
                    }
                }
                } catch (_: Throwable) {
                    err = "Corrupted or invalid JAR archive"
                }
            }
        }

        loadError = err
        classNames = names
        manifestProps = parseManifest(rawManifest.toString())
        val midlet1 = manifestProps["MIDlet-1"].orEmpty()
        val parts = midlet1.split(",").map { it.trim() }
        mainMidletName = manifestProps["MIDlet-Name"]?.takeIf { it.isNotBlank() }
            ?: parts.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: jarFile.nameWithoutExtension
        mainMidletClass = if (err != null) null else parts.getOrNull(2)
            ?.takeIf { it.isNotBlank() }
            ?.replace('.', '/')
            ?: names.firstOrNull()
    }

    fun hasClass(internalName: String): Boolean = internalName in classBytesCache

    fun getClassBytes(internalName: String): ByteArray? =
        classBytesCache[internalName.replace('.', '/')]

    fun loadClass(internalName: String): JvmClassFile? {
        val norm = internalName.replace('.', '/')
        parsedCache[norm]?.let { return it }
        val bytes = classBytesCache[norm] ?: return null
        return try {
            ClassFileParser.parse(bytes).also { parsedCache[norm] = it }
        } catch (_: Throwable) {
            null
        }
    }

    fun getResource(path: String): ByteArray? {
        val clean = path.replace('\\', '/')
        val stripped = clean.removePrefix("/")
        return resourceCache[clean]
            ?: resourceCache[stripped]
            ?: resourceCache["/$stripped"]
            ?: resourceCache.entries.firstOrNull { it.key.equals(clean, ignoreCase = true) }?.value
            ?: resourceCache.entries.firstOrNull { it.key.equals(stripped, ignoreCase = true) }?.value
            ?: resourceCache.entries.firstOrNull { it.key.equals("/$stripped", ignoreCase = true) }?.value
            ?: if (stripped.isNotEmpty()) {
                resourceCache.entries.singleOrNull {
                    it.key.endsWith("/$stripped", ignoreCase = true)
                }?.value
            } else null
    }

    fun isSubclassOf(subName: String, superName: String): Boolean {
        if (subName == superName) return true
        val key = "$subName->$superName"
        subclassCache[key]?.let { return it }
        var cur: String? = subName
        val visited = HashSet<String>()
        var found = false
        while (cur != null && visited.add(cur)) {
            if (cur == superName) {
                found = true
                break
            }
            val cf = loadClass(cur)
            if (cf != null) {
                if (cf.interfaces.any { isSubclassOf(it, superName) }) {
                    found = true
                    break
                }
                cur = cf.superName
            } else {
                cur = com.example.nativeos.NokiaNativeBridge.jvmHostSuperClass(cur).ifEmpty { null }
            }
        }
        subclassCache[key] = found
        return found
    }

    private fun parseManifest(raw: String): Map<String, String> {
        val unfolded = raw.replace("\r\n ", "").replace("\n ", "")
        return unfolded.lines()
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
            }
            .toMap()
    }

    companion object {
        const val MAX_JAR_FILE_BYTES = com.example.nativeos.NokiaNativeBridge.MAX_JAR_FILE_BYTES
        const val MAX_MANIFEST_BYTES = 256 * 1024
        const val MAX_CLASS_BYTES = 2 * 1024 * 1024
        const val MAX_RESOURCE_BYTES = 4 * 1024 * 1024
        const val MAX_TOTAL_DECOMPRESSED_BYTES = 24L * 1024L * 1024L

        fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
            if (maxBytes <= 0) return null
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }
}
