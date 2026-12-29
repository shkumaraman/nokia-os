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
    private val parsedCache = HashMap<String, JvmClassFile>()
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

        if (!jarFile.exists() || !jarFile.isFile || jarFile.length() <= 0L) {
            err = "JAR file is missing or empty"
        } else if (jarFile.length() > MAX_JAR_FILE_BYTES) {
            err = "JAR file too large (max ${MAX_JAR_FILE_BYTES / (1024 * 1024)} MB)"
        } else {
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
        return resourceCache[clean]
            ?: resourceCache[clean.removePrefix("/")]
            ?: resourceCache["/${clean.removePrefix("/")}"]
            ?: resourceCache.entries.firstOrNull { it.key.equals(clean, ignoreCase = true) }?.value
    }

    fun isSubclassOf(subName: String, superName: String): Boolean {
        if (subName == superName) return true
        var cur: String? = subName
        val visited = HashSet<String>()
        while (cur != null && visited.add(cur)) {
            if (cur == superName) return true
            val cf = loadClass(cur)
            if (cf != null) {
                if (cf.interfaces.any { isSubclassOf(it, superName) }) return true
                cur = cf.superName
            } else {
                cur = HOST_SUPER_MAP[cur]
            }
        }
        return false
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
        const val MAX_JAR_FILE_BYTES = 32L * 1024L * 1024L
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

        private val HOST_SUPER_MAP = mapOf(
            "com/nokia/mid/ui/FullCanvas" to "javax/microedition/lcdui/Canvas",
            "javax/microedition/lcdui/game/GameCanvas" to "javax/microedition/lcdui/Canvas",
            "javax/microedition/lcdui/Canvas" to "javax/microedition/lcdui/Displayable",
            "javax/microedition/lcdui/Screen" to "javax/microedition/lcdui/Displayable",
            "javax/microedition/lcdui/Form" to "javax/microedition/lcdui/Screen",
            "javax/microedition/lcdui/List" to "javax/microedition/lcdui/Screen",
            "javax/microedition/lcdui/TextBox" to "javax/microedition/lcdui/Screen",
            "javax/microedition/lcdui/Alert" to "javax/microedition/lcdui/Screen",
            "javax/microedition/lcdui/StringItem" to "javax/microedition/lcdui/Item",
            "javax/microedition/lcdui/ImageItem" to "javax/microedition/lcdui/Item",
            "javax/microedition/lcdui/TextField" to "javax/microedition/lcdui/Item",
            "javax/microedition/lcdui/Gauge" to "javax/microedition/lcdui/Item",
            "java/lang/Exception" to "java/lang/Throwable",
            "java/lang/RuntimeException" to "java/lang/Exception",
            "java/lang/SecurityException" to "java/lang/RuntimeException",
            "java/lang/NullPointerException" to "java/lang/RuntimeException",
            "java/lang/ArrayIndexOutOfBoundsException" to "java/lang/RuntimeException",
            "java/lang/IllegalArgumentException" to "java/lang/RuntimeException",
            "java/lang/NumberFormatException" to "java/lang/IllegalArgumentException",
            "java/io/IOException" to "java/lang/Exception",
            "java/io/ByteArrayInputStream" to "java/io/InputStream",
            "java/io/DataInputStream" to "java/io/InputStream",
            "java/io/ByteArrayOutputStream" to "java/io/OutputStream",
            "java/io/DataOutputStream" to "java/io/OutputStream"
        )
    }
}
