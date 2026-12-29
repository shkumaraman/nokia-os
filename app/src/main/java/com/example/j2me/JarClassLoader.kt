package com.example.j2me

import java.io.File
import java.util.zip.ZipFile

/**
 * Loads `.class` bytecode files, `META-INF/MANIFEST.MF` properties, and resource bytes
 * directly from any `.jar` MIDlet archive (pure data read — no DexClassLoader / DCL).
 */
class JarClassLoader(val jarFile: File) {
    private val classBytesCache = HashMap<String, ByteArray>()
    private val resourceCache = HashMap<String, ByteArray>()
    private val parsedCache = HashMap<String, JvmClassFile>()
    val manifestProps: Map<String, String>
    val mainMidletName: String
    val mainMidletClass: String?
    val classNames: List<String>

    init {
        val rawManifest = StringBuilder()
        val names = mutableListOf<String>()
        ZipFile(jarFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val norm = entry.name.replace('\\', '/')
                if (norm.equals("META-INF/MANIFEST.MF", ignoreCase = true)) {
                    zip.getInputStream(entry).bufferedReader().use { rawManifest.append(it.readText()) }
                } else if (norm.endsWith(".class")) {
                    val internal = norm.removeSuffix(".class")
                    classBytesCache[internal] = zip.getInputStream(entry).use { it.readBytes() }
                    names.add(internal)
                } else {
                    // Only cache reasonably sized resources (<= 4 MB each) to guard memory
                    if (entry.size in 0L..(4L * 1024 * 1024) || entry.size == -1L) {
                        val bytes = zip.getInputStream(entry).use { it.readBytes() }
                        if (bytes.size <= 4 * 1024 * 1024) {
                            resourceCache[norm] = bytes
                            if (!norm.startsWith("/")) {
                                resourceCache["/$norm"] = bytes
                            }
                        }
                    }
                }
            }
        }
        classNames = names
        manifestProps = parseManifest(rawManifest.toString())
        val midlet1 = manifestProps["MIDlet-1"].orEmpty()
        val parts = midlet1.split(",").map { it.trim() }
        mainMidletName = manifestProps["MIDlet-Name"]?.takeIf { it.isNotBlank() }
            ?: parts.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: jarFile.nameWithoutExtension
        mainMidletClass = parts.getOrNull(2)
            ?.takeIf { it.isNotBlank() }
            ?.replace('.', '/')
            ?: names.firstOrNull()
    }

    fun hasClass(internalName: String): Boolean = internalName in classBytesCache

    fun loadClass(internalName: String): JvmClassFile? {
        val norm = internalName.replace('.', '/')
        parsedCache[norm]?.let { return it }
        val bytes = classBytesCache[norm] ?: return null
        return runCatching { ClassFileParser.parse(bytes) }.getOrNull()?.also {
            parsedCache[norm] = it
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
