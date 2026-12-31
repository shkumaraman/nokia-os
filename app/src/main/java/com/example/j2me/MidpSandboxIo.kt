package com.example.j2me

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Tracks all open sandboxed I/O handles (TCP/TLS sockets, UDP datagrams, FileConnections, streams)
 * for a running MIDlet so they are forcefully closed when the MIDlet stops/is killed — mirroring
 * Android's process lifecycle cleanup.
 */
class MidpConnectionRegistry {
    private val active = Collections.synchronizedSet(LinkedHashSet<Closeable>())

    fun register(handle: Closeable) {
        active.add(handle)
    }

    fun unregister(handle: Closeable) {
        active.remove(handle)
    }

    fun closeAll() {
        val snapshot = synchronized(active) {
            val copy = active.toList()
            active.clear()
            copy
        }
        for (h in snapshot) {
            runCatching { h.close() }
        }
    }
}

/**
 * Wait-and-resume runtime permission gate matching Android's runtime permission UX:
 * - status == 1 (Allow / Only this time) -> returns true immediately.
 * - status == 0 (Don't allow / Undeclared) -> returns false immediately.
 * - status == -1 (Ask every time) -> triggers the OS prompt and waits on the VM/worker thread
 *   until the user chooses, the timeout elapses, or the MIDlet is stopped.
 */
object MidpPermissionWaiter {
    private const val POLL_SLICE_MS = 150L
    private const val MAX_WAIT_MS = 60_000L

    fun ensurePermission(
        token: String,
        onCheckPermission: (String) -> Int,
        onRequestPermission: (String, (Boolean) -> Unit) -> Unit,
        isStillRunning: () -> Boolean,
        timeoutMs: Long = MAX_WAIT_MS
    ): Boolean {
        return when (onCheckPermission(token)) {
            1 -> true
            -1 -> {
                val latch = CountDownLatch(1)
                val granted = AtomicBoolean(false)
                val decided = AtomicBoolean(false)
                onRequestPermission(token) { allowed ->
                    if (decided.compareAndSet(false, true)) {
                        granted.set(allowed)
                        latch.countDown()
                    }
                }
                val deadline = System.currentTimeMillis() + timeoutMs.coerceAtLeast(POLL_SLICE_MS)
                while (latch.count > 0) {
                    if (!isStillRunning() || Thread.currentThread().isInterrupted) {
                        return false
                    }
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) {
                        return false
                    }
                    val waitMs = minOf(remaining, POLL_SLICE_MS)
                    try {
                        latch.await(waitMs, TimeUnit.MILLISECONDS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return false
                    }
                }
                granted.get()
            }
            else -> false
        }
    }
}

/**
 * Sandboxed JSR-75 (`FileConnection` / `FileSystemRegistry`) virtual filesystem for J2ME apps.
 * Exposes ONLY app-private Nokia OS drives:
 * - `C:/` -> per-MIDlet private sandbox folder (`context.filesDir/s40_j2me_sandbox/<appId>/`)
 * - `E:/` -> Nokia OS virtual memory/storage (`context.filesDir/s40_files/`)
 *
 * Real Android system paths (`/data`, `/sdcard`, `/storage`, `/etc`, `/proc`, `/sys`) and any
 * path traversal (`..`, backslashes, symlinks escaping root) are strictly rejected.
 */
class MidpVirtualFileSystem(
    privateAppRoot: File?,
    sharedStorageRoot: File?
) {
    private val driveRoots: LinkedHashMap<String, File> = linkedMapOf<String, File>().apply {
        privateAppRoot?.let {
            if (!it.exists()) it.mkdirs()
            put("C", it.canonicalFile)
        }
        sharedStorageRoot?.let {
            if (!it.exists()) it.mkdirs()
            put("E", it.canonicalFile)
        }
    }

    fun isMounted(): Boolean = driveRoots.isNotEmpty()

    fun listRoots(): List<String> = driveRoots.keys.map { "$it:/" }

    data class ResolvedPath(
        val drive: String,
        val relPath: String,
        val rootDir: File,
        val file: File
    ) {
        val virtualUrl: String
            get() {
                val suffix = if (relPath.isEmpty()) "" else relPath
                val trailing = if (file.isDirectory && suffix.isNotEmpty() && !suffix.endsWith("/")) "/" else ""
                return "file:///$drive:/$suffix$trailing"
            }

        val virtualPath: String
            get() = "/$drive:/" + (if (relPath.isEmpty()) "" else relPath.substringBeforeLast('/', missingDelimiterValue = "") .let { if (it.isEmpty()) "" else "$it/" })

        val virtualName: String
            get() = if (relPath.isEmpty()) "$drive:/" else {
                val base = file.name
                if (file.isDirectory && base.isNotEmpty()) "$base/" else base
            }

        /**
         * True when this path targets Nokia OS media storage on E:/ (Images, Videos, Music,
         * Recordings) or an image/video/audio file extension, so it is gated by the separate
         * `media` permission rather than general `file_access` ("Files").
         */
        val isMediaPath: Boolean
            get() = drive == "E" && isMediaRelativePath(relPath)

        val requiredPermissionToken: String
            get() = if (isMediaPath) "media" else "file_access"
    }

    fun resolve(rawUrl: String): ResolvedPath {
        if (!isMounted()) {
            throw IOException("Sandboxed virtual storage not mounted")
        }
        val trimmed = rawUrl.trim()
        if (trimmed.contains('\u0000') || trimmed.contains('\\')) {
            throw SecurityException("Invalid file path characters")
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        if (!lower.startsWith("file://")) {
            throw IOException("Unsupported file URL: $rawUrl")
        }
        var rest = trimmed.substring("file://".length)
        if (rest.lowercase(Locale.ROOT).startsWith("localhost/")) {
            rest = rest.substring("localhost".length)
        }
        if (rest.startsWith("/")) {
            rest = rest.substring(1)
        }
        val restLower = rest.lowercase(Locale.ROOT)
        if (
            restLower.startsWith("etc/") ||
            restLower.startsWith("data/") ||
            restLower.startsWith("proc/") ||
            restLower.startsWith("sys/") ||
            restLower.startsWith("sdcard/") ||
            restLower.startsWith("storage/") ||
            restLower.startsWith("system/")
        ) {
            throw SecurityException("Sandboxed file access denied")
        }

        // Parse virtual drive letter: C:/..., E:/..., c/..., e/...
        val drive: String
        val rawRel: String
        when {
            rest.length >= 2 && rest[1] == ':' && rest[0].isLetter() -> {
                drive = rest[0].uppercaseChar().toString()
                rawRel = rest.substring(2).trimStart('/')
            }
            rest.length >= 1 && rest[0].isLetter() && (rest.length == 1 || rest[1] == '/') -> {
                drive = rest[0].uppercaseChar().toString()
                rawRel = if (rest.length > 1) rest.substring(2).trimStart('/') else ""
            }
            else -> throw SecurityException("Access denied: use file:///C:/ or file:///E:/")
        }

        val rootDir = driveRoots[drive]
            ?: throw SecurityException("Drive $drive:/ is not available")

        // Decode percent-encoded paths safely without truncating on '#', '?', or '+'
        val decoded = runCatching {
            URLDecoder.decode(rawRel.replace("+", "%2B"), "UTF-8")
        }.getOrElse { rawRel }
        if (decoded.contains('\u0000') || decoded.contains('\\')) {
            throw SecurityException("Invalid path")
        }
        val segments = decoded.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == ".." || it == "." }) {
            throw SecurityException("Path traversal blocked")
        }

        val cleanRel = segments.joinToString("/")
        val target = (if (cleanRel.isEmpty()) rootDir else File(rootDir, cleanRel)).canonicalFile
        val rootCanon = rootDir.canonicalPath
        val targetCanon = target.canonicalPath
        if (targetCanon != rootCanon && !targetCanon.startsWith(rootCanon + File.separator)) {
            throw SecurityException("Sandboxed path escape blocked")
        }
        return ResolvedPath(drive = drive, relPath = cleanRel, rootDir = rootDir, file = target)
    }

    companion object {
        private val MEDIA_FOLDERS = setOf("images", "videos", "music", "recordings")
        private val MEDIA_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic",
            "mp4", "3gp", "mkv", "avi", "mov", "webm",
            "mp3", "wav", "amr", "mid", "midi", "aac", "ogg", "m4a", "flac"
        )

        fun isMediaRelativePath(relPath: String): Boolean {
            if (relPath.isBlank()) return false
            val firstSegment = relPath.substringBefore('/').lowercase(Locale.ROOT)
            if (firstSegment in MEDIA_FOLDERS) return true
            val fileName = relPath.substringAfterLast('/')
            val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
            return ext.isNotEmpty() && ext in MEDIA_EXTENSIONS
        }

        fun matchesWildcard(name: String, filter: String?): Boolean {
            if (filter.isNullOrEmpty() || filter == "*") return true
            val regexStr = buildString {
                append('^')
                for (ch in filter) {
                    when (ch) {
                        '*' -> append(".*")
                        '?' -> append('.')
                        '.', '(', ')', '+', '|', '^', '$', '[', ']', '{', '}', '\\' -> {
                            append('\\').append(ch)
                        }
                        else -> append(ch)
                    }
                }
                append('$')
            }
            return Regex(regexStr, RegexOption.IGNORE_CASE).matches(name)
        }
    }
}

class MidpFileConnectionSession(
    private val fs: MidpVirtualFileSystem,
    initialUrl: String,
    private val registry: MidpConnectionRegistry
) : Closeable {
    var path: MidpVirtualFileSystem.ResolvedPath = fs.resolve(initialUrl)
        private set

    private val openStreams = Collections.synchronizedList(mutableListOf<Closeable>())
    @Volatile
    private var closed = false

    init {
        registry.register(this)
    }

    private fun ensureOpen() {
        if (closed) throw IOException("FileConnection is closed")
    }

    fun isOpen(): Boolean = !closed

    fun exists(): Boolean { ensureOpen(); return path.file.exists() }
    fun isDirectory(): Boolean { ensureOpen(); return path.file.isDirectory }
    fun isHidden(): Boolean { ensureOpen(); return path.file.isHidden }
    fun canRead(): Boolean { ensureOpen(); return path.file.canRead() }
    fun canWrite(): Boolean {
        ensureOpen()
        return if (path.file.exists()) path.file.canWrite() else (path.file.parentFile?.canWrite() == true)
    }

    fun fileSize(): Long {
        ensureOpen()
        return if (path.file.exists() && path.file.isFile) path.file.length() else -1L
    }

    fun directorySize(includeSubDirs: Boolean): Long {
        ensureOpen()
        if (!path.file.isDirectory) return -1L
        return if (includeSubDirs) {
            path.file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        } else {
            path.file.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        }
    }

    fun lastModified(): Long { ensureOpen(); return path.file.lastModified() }
    fun totalSize(): Long { ensureOpen(); return path.rootDir.totalSpace.coerceAtLeast(0L) }
    fun availableSize(): Long { ensureOpen(); return path.rootDir.usableSpace.coerceAtLeast(0L) }
    fun usedSize(): Long {
        ensureOpen()
        return (totalSize() - availableSize()).coerceAtLeast(0L)
    }

    fun list(filter: String? = null, includeHidden: Boolean = false): List<String> {
        ensureOpen()
        if (!path.file.exists() || !path.file.isDirectory) return emptyList()
        val entries = path.file.listFiles() ?: return emptyList()
        return entries
            .filter { includeHidden || !it.isHidden }
            .filter { MidpVirtualFileSystem.matchesWildcard(it.name, filter) }
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
            .map { if (it.isDirectory) "${it.name}/" else it.name }
    }

    fun create() {
        ensureOpen()
        path.file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        if (!path.file.createNewFile()) {
            throw IOException("File already exists or could not be created")
        }
    }

    fun mkdir() {
        ensureOpen()
        if (!path.file.mkdirs()) {
            throw IOException("Directory already exists or could not be created")
        }
    }

    fun delete() {
        ensureOpen()
        if (!path.file.exists()) throw IOException("File does not exist")
        if (path.file.canonicalPath == path.rootDir.canonicalPath) {
            throw SecurityException("Cannot delete virtual drive root")
        }
        if (!path.file.delete()) throw IOException("Could not delete file")
    }

    fun rename(newName: String) {
        ensureOpen()
        val clean = newName.trim().trimEnd('/')
        if (clean.isEmpty() || clean.contains('/') || clean.contains('\\') || clean.contains("..") || clean.contains('\u0000')) {
            throw SecurityException("Invalid rename target")
        }
        if (!path.file.exists()) throw IOException("File does not exist")
        if (path.file.canonicalPath == path.rootDir.canonicalPath) {
            throw SecurityException("Cannot rename virtual drive root")
        }
        val parent = path.file.parentFile ?: throw IOException("No parent directory")
        val dest = File(parent, clean).canonicalFile
        val rootCanon = path.rootDir.canonicalPath
        if (!dest.canonicalPath.startsWith(rootCanon + File.separator)) {
            throw SecurityException("Rename escapes sandbox")
        }
        if (!path.file.renameTo(dest)) throw IOException("Rename failed")
        val newRel = if (path.relPath.contains('/')) {
            path.relPath.substringBeforeLast('/') + "/" + clean
        } else {
            clean
        }
        path = MidpVirtualFileSystem.ResolvedPath(path.drive, newRel, path.rootDir, dest)
    }

    fun truncate(byteOffset: Long) {
        ensureOpen()
        if (!path.file.isFile) throw IOException("Not a regular file")
        RandomAccessFile(path.file, "rw").use { raf ->
            raf.setLength(byteOffset.coerceAtLeast(0L))
        }
    }

    fun openInputStream(): InputStream {
        ensureOpen()
        if (!path.file.isFile) throw IOException("File not found: ${path.virtualUrl}")
        val s = FileInputStream(path.file)
        openStreams.add(s)
        return s
    }

    fun openOutputStream(byteOffset: Long? = null): OutputStream {
        ensureOpen()
        path.file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val s: OutputStream = if (byteOffset != null && byteOffset >= 0L && path.file.exists()) {
            val raf = RandomAccessFile(path.file, "rw")
            raf.seek(byteOffset.coerceAtMost(raf.length()))
            object : OutputStream() {
                override fun write(b: Int) = raf.write(b)
                override fun write(b: ByteArray, off: Int, len: Int) = raf.write(b, off, len)
                override fun close() = raf.close()
            }
        } else {
            FileOutputStream(path.file, false)
        }
        openStreams.add(s)
        return s
    }

    override fun close() {
        if (closed) return
        closed = true
        registry.unregister(this)
        val snapshot = synchronized(openStreams) {
            val copy = openStreams.toList()
            openStreams.clear()
            copy
        }
        snapshot.forEach { runCatching { it.close() } }
    }
}

/**
 * SSRF & private-network guard for J2ME TCP/TLS/UDP sockets.
 * Blocks loopback, link-local, site-local/RFC1918, unspecified, multicast, and IPv6 ULA addresses
 * so untrusted MIDlets cannot scan the user's LAN or reach local device services.
 */
object MidpSocketGuard {
    data class HostPort(val scheme: String, val host: String, val port: Int)

    fun parseEndpoint(rawUrl: String): HostPort {
        val trimmed = rawUrl.trim()
        val sep = trimmed.indexOf("://")
        if (sep <= 0) throw IOException("Invalid socket URL: $rawUrl")
        val scheme = trimmed.substring(0, sep).lowercase(Locale.ROOT)
        if (scheme != "socket" && scheme != "ssl" && scheme != "datagram") {
            throw IOException("Unsupported socket scheme: $scheme")
        }
        val authority = trimmed.substring(sep + 3).substringBefore(';').substringBefore('/')
        val host: String
        val portStr: String
        if (authority.startsWith("[")) {
            val endBracket = authority.indexOf(']')
            if (endBracket <= 1 || endBracket + 1 >= authority.length || authority[endBracket + 1] != ':') {
                throw IOException("Invalid IPv6 socket endpoint: $rawUrl")
            }
            host = authority.substring(1, endBracket)
            portStr = authority.substring(endBracket + 2)
        } else {
            val colon = authority.lastIndexOf(':')
            if (colon <= 0 || colon >= authority.length - 1) {
                throw IOException("Socket URL requires host:port: $rawUrl")
            }
            host = authority.substring(0, colon)
            portStr = authority.substring(colon + 1)
        }
        val port = portStr.toIntOrNull()
        if (host.isBlank() || port == null || port !in 1..65535) {
            throw IOException("Invalid host or port in socket URL: $rawUrl")
        }
        return HostPort(scheme = scheme, host = host, port = port)
    }

    fun isBlockedAddress(addr: InetAddress): Boolean {
        if (
            addr.isLoopbackAddress ||
            addr.isAnyLocalAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return true
        }
        val bytes = addr.address
        if (addr is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // CGNAT 100.64.0.0/10 and 0.0.0.0/8
            if (b0 == 0 || (b0 == 100 && b1 in 64..127)) return true
        }
        if (addr is Inet6Address && bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            // Unique Local Address fc00::/7
            if ((b0 and 0xFE) == 0xFC) return true
            // Check IPv4-mapped IPv6 ::ffff:a.b.c.d
            val isV4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isV4Mapped) {
                val v4 = byteArrayOf(bytes[12], bytes[13], bytes[14], bytes[15])
                return isBlockedAddress(InetAddress.getByAddress(v4))
            }
        }
        return false
    }

    fun resolvePublicAddress(host: String): InetAddress {
        val lower = host.trim().lowercase(Locale.ROOT)
        if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local")) {
            throw SecurityException("Blocked local network host: $host")
        }
        val candidates = InetAddress.getAllByName(host)
        if (candidates.isEmpty()) throw IOException("Unable to resolve host: $host")
        for (addr in candidates) {
            if (isBlockedAddress(addr)) {
                throw SecurityException("Blocked private/loopback address for host: $host")
            }
        }
        return candidates.first()
    }
}

class MidpSocketSession(
    rawUrl: String,
    private val registry: MidpConnectionRegistry,
    connectTimeoutMs: Int = 10_000,
    soTimeoutMs: Int = 15_000
) : Closeable {
    private val endpoint = MidpSocketGuard.parseEndpoint(rawUrl)
    private val socket: Socket
    private val inputStream: InputStream
    private val outputStream: OutputStream
    @Volatile
    private var closed = false

    init {
        val targetAddr = MidpSocketGuard.resolvePublicAddress(endpoint.host)
        val rawSocket = Socket()
        try {
            rawSocket.soTimeout = soTimeoutMs
            rawSocket.connect(InetSocketAddress(targetAddr, endpoint.port), connectTimeoutMs)
            socket = if (endpoint.scheme == "ssl") {
                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val sslSocket = sslFactory.createSocket(rawSocket, endpoint.host, endpoint.port, true) as SSLSocket
                sslSocket.soTimeout = soTimeoutMs
                sslSocket.startHandshake()
                sslSocket
            } else {
                rawSocket
            }
            inputStream = socket.getInputStream()
            outputStream = socket.getOutputStream()
            registry.register(this)
        } catch (t: Throwable) {
            runCatching { rawSocket.close() }
            throw t
        }
    }

    fun openInputStream(): InputStream = inputStream
    fun openOutputStream(): OutputStream = outputStream
    fun openDataInputStream(): DataInputStream = DataInputStream(inputStream)
    fun openDataOutputStream(): DataOutputStream = DataOutputStream(outputStream)

    fun getAddress(): String = socket.inetAddress?.hostAddress ?: endpoint.host
    fun getPort(): Int = socket.port
    fun getLocalAddress(): String = socket.localAddress?.hostAddress ?: "0.0.0.0"
    fun getLocalPort(): Int = socket.localPort

    fun setSocketOption(option: Int, value: Int) {
        when (option) {
            0 -> socket.tcpNoDelay = value != 0
            1 -> if (value > 0) socket.setSoLinger(true, value.coerceAtMost(300)) else socket.setSoLinger(false, 0)
            2 -> socket.keepAlive = value != 0
            3 -> socket.receiveBufferSize = value.coerceAtLeast(64)
            4 -> socket.sendBufferSize = value.coerceAtLeast(64)
        }
    }

    fun getSocketOption(option: Int): Int = when (option) {
        0 -> if (socket.tcpNoDelay) 1 else 0
        1 -> socket.soLinger.coerceAtLeast(0)
        2 -> if (socket.keepAlive) 1 else 0
        3 -> socket.receiveBufferSize
        4 -> socket.sendBufferSize
        else -> 0
    }

    override fun close() {
        if (closed) return
        closed = true
        registry.unregister(this)
        runCatching { inputStream.close() }
        runCatching { outputStream.close() }
        runCatching { socket.close() }
    }
}

class MidpDatagramState(
    var buffer: ByteArray,
    var offset: Int = 0,
    var length: Int = buffer.size,
    var address: String = ""
)

class MidpDatagramSession(
    rawUrl: String,
    private val registry: MidpConnectionRegistry,
    soTimeoutMs: Int = 10_000
) : Closeable {
    private val defaultEndpoint = MidpSocketGuard.parseEndpoint(rawUrl)
    private val defaultAddr: InetAddress = MidpSocketGuard.resolvePublicAddress(defaultEndpoint.host)
    private val socket = DatagramSocket().apply {
        soTimeout = soTimeoutMs
    }
    @Volatile
    private var closed = false

    init {
        registry.register(this)
    }

    fun getMaximumLength(): Int = 1400
    fun getNominalLength(): Int = 512

    fun newDatagram(size: Int): MidpDatagramState =
        MidpDatagramState(ByteArray(size.coerceIn(0, 65507)), 0, size.coerceIn(0, 65507), "datagram://${defaultEndpoint.host}:${defaultEndpoint.port}")

    fun newDatagram(buf: ByteArray, size: Int, addr: String? = null): MidpDatagramState =
        MidpDatagramState(buf, 0, size.coerceIn(0, buf.size), addr ?: "datagram://${defaultEndpoint.host}:${defaultEndpoint.port}")

    fun send(state: MidpDatagramState) {
        if (closed) throw IOException("DatagramConnection closed")
        val target = if (state.address.isNotBlank()) {
            val ep = MidpSocketGuard.parseEndpoint(state.address)
            ep to MidpSocketGuard.resolvePublicAddress(ep.host)
        } else {
            defaultEndpoint to defaultAddr
        }
        val pkt = DatagramPacket(state.buffer, state.offset, state.length, target.second, target.first.port)
        socket.send(pkt)
    }

    fun receive(state: MidpDatagramState) {
        if (closed) throw IOException("DatagramConnection closed")
        val pkt = DatagramPacket(state.buffer, state.offset, state.buffer.size - state.offset)
        socket.receive(pkt)
        state.length = pkt.length
        state.address = "datagram://${pkt.address.hostAddress}:${pkt.port}"
    }

    override fun close() {
        if (closed) return
        closed = true
        registry.unregister(this)
        runCatching { socket.close() }
    }
}
