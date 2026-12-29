package com.example.platform

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import java.util.Locale

enum class ClipboardStatus {
    OK,
    EMPTY,
    DENIED,
    TOO_LARGE,
    UNSUPPORTED,
    INVALID_ARGUMENT,
    ERROR
}

data class ClipboardSnapshot(
    val text: String = "",
    val isSensitive: Boolean = false,
    val generation: Long = 0L
)

data class ClipboardResult(
    val status: ClipboardStatus,
    val text: String = "",
    val isSensitive: Boolean = false,
    val message: String = ""
) {
    val isSuccess: Boolean get() = status == ClipboardStatus.OK
}

/**
 * Platform-independent clipboard backend contract.
 * Implementations: AndroidClipboardBackend, InMemoryClipboardBackend, or native BSP bridge.
 */
interface NokiaClipboardBackend {
    fun writeText(text: String, isSensitive: Boolean, label: String): ClipboardStatus
    fun readText(): ClipboardResult
    fun hasText(): Boolean
    fun clear(): ClipboardStatus
}

/**
 * Real Android ClipboardManager backend with:
 * - Interoperability with other Android apps via primary clip
 * - Android 13+ EXTRA_IS_SENSITIVE flag for sensitive text
 * - Safe failure reporting on SecurityException / background focus loss
 * - UTF-8 / Hindi / multilingual / emoji / large-text safety
 */
class AndroidClipboardBackend(
    private val context: Context,
    private val maxChars: Int = NokiaClipboard.DEFAULT_MAX_CHARS
) : NokiaClipboardBackend {

    private val manager: ClipboardManager?
        get() = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    override fun writeText(text: String, isSensitive: Boolean, label: String): ClipboardStatus {
        val mgr = manager ?: return ClipboardStatus.UNSUPPORTED
        if (text.isEmpty()) return ClipboardStatus.EMPTY
        if (text.length > maxChars) return ClipboardStatus.TOO_LARGE
        return try {
            val clip = ClipData.newPlainText(label, text)
            if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            mgr.setPrimaryClip(clip)
            ClipboardStatus.OK
        } catch (_: SecurityException) {
            ClipboardStatus.DENIED
        } catch (_: RuntimeException) {
            ClipboardStatus.ERROR
        }
    }

    override fun readText(): ClipboardResult {
        val mgr = manager ?: return ClipboardResult(ClipboardStatus.UNSUPPORTED, message = "Clipboard unavailable")
        return try {
            if (!mgr.hasPrimaryClip()) {
                return ClipboardResult(ClipboardStatus.EMPTY, message = "Clipboard is empty")
            }
            val clip = mgr.primaryClip
                ?: return ClipboardResult(ClipboardStatus.DENIED, message = "Clipboard access denied")
            if (clip.itemCount <= 0) {
                return ClipboardResult(ClipboardStatus.EMPTY, message = "Clipboard is empty")
            }
            val raw = clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
            if (raw.isEmpty()) {
                return ClipboardResult(ClipboardStatus.EMPTY, message = "Clipboard is empty")
            }
            if (raw.length > maxChars) {
                return ClipboardResult(ClipboardStatus.TOO_LARGE, message = "Clipboard text too large")
            }
            val sensitive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
            } else {
                false
            }
            ClipboardResult(
                status = ClipboardStatus.OK,
                text = raw,
                isSensitive = sensitive
            )
        } catch (_: SecurityException) {
            ClipboardResult(ClipboardStatus.DENIED, message = "Clipboard access denied")
        } catch (_: RuntimeException) {
            ClipboardResult(ClipboardStatus.ERROR, message = "Clipboard read failed")
        }
    }

    override fun hasText(): Boolean {
        val mgr = manager ?: return false
        return try {
            val desc = mgr.primaryClipDescription
            mgr.hasPrimaryClip() && desc != null && (
                desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                    desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) ||
                    desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST)
                )
        } catch (_: SecurityException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun clear(): ClipboardStatus {
        val mgr = manager ?: return ClipboardStatus.UNSUPPORTED
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                mgr.clearPrimaryClip()
            } else {
                mgr.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            ClipboardStatus.OK
        } catch (_: SecurityException) {
            ClipboardStatus.DENIED
        } catch (_: RuntimeException) {
            ClipboardStatus.ERROR
        }
    }
}

/**
 * Pure JVM / headless in-memory clipboard backend for unit tests and Embedded Linux parity.
 */
class InMemoryClipboardBackend(
    private val maxChars: Int = NokiaClipboard.DEFAULT_MAX_CHARS
) : NokiaClipboardBackend {
    private var storedText: String = ""
    private var storedSensitive: Boolean = false
    var writeCount: Int = 0
        private set
    var readCount: Int = 0
        private set
    var failNextWith: ClipboardStatus? = null

    override fun writeText(text: String, isSensitive: Boolean, label: String): ClipboardStatus {
        failNextWith?.let {
            failNextWith = null
            return it
        }
        if (text.isEmpty()) return ClipboardStatus.EMPTY
        if (text.length > maxChars) return ClipboardStatus.TOO_LARGE
        storedText = text
        storedSensitive = isSensitive
        writeCount += 1
        return ClipboardStatus.OK
    }

    override fun readText(): ClipboardResult {
        failNextWith?.let {
            failNextWith = null
            return ClipboardResult(it, message = "Clipboard operation failed: $it")
        }
        readCount += 1
        if (storedText.isEmpty()) {
            return ClipboardResult(ClipboardStatus.EMPTY, message = "Clipboard is empty")
        }
        return ClipboardResult(ClipboardStatus.OK, text = storedText, isSensitive = storedSensitive)
    }

    override fun hasText(): Boolean {
        if (failNextWith != null) return false
        return storedText.isNotEmpty()
    }

    override fun clear(): ClipboardStatus {
        failNextWith?.let {
            failNextWith = null
            return it
        }
        storedText = ""
        storedSensitive = false
        return ClipboardStatus.OK
    }
}

/**
 * Universal Nokia OS Clipboard facade used by every native app and the browser.
 * Avoids redundant backend writes when identical content + sensitivity match.
 */
object NokiaClipboard {
    const val DEFAULT_MAX_CHARS: Int = 262_144 // ~256K chars (~1 MiB worst-case UTF-8)

    @Volatile
    private var backend: NokiaClipboardBackend = InMemoryClipboardBackend()

    @Volatile
    private var lastSnapshot: ClipboardSnapshot = ClipboardSnapshot()

    @Volatile
    private var hasCachedWrite: Boolean = false

    @Volatile
    var onClipboardEvent: ((String) -> Unit)? = null

    fun installAndroidBackend(context: Context) {
        setBackend(AndroidClipboardBackend(context.applicationContext))
    }

    fun setBackend(newBackend: NokiaClipboardBackend) {
        synchronized(this) {
            backend = newBackend
            lastSnapshot = ClipboardSnapshot()
            hasCachedWrite = false
        }
    }

    fun copyText(text: String, isSensitive: Boolean = false, label: String = "Nokia OS"): ClipboardResult {
        if (text.isEmpty()) {
            return ClipboardResult(ClipboardStatus.EMPTY, message = "Nothing to copy")
        }
        if (text.length > DEFAULT_MAX_CHARS) {
            return ClipboardResult(ClipboardStatus.TOO_LARGE, message = "Text is too large to copy")
        }
        val result = synchronized(this) {
            if (hasCachedWrite && lastSnapshot.text == text && lastSnapshot.isSensitive == isSensitive) {
                return@synchronized ClipboardResult(
                    status = ClipboardStatus.OK,
                    text = text,
                    isSensitive = isSensitive,
                    message = "Copied"
                )
            }
            val status = backend.writeText(text, isSensitive, label)
            if (status == ClipboardStatus.OK) {
                lastSnapshot = ClipboardSnapshot(
                    text = text,
                    isSensitive = isSensitive,
                    generation = lastSnapshot.generation + 1L
                )
                hasCachedWrite = true
                ClipboardResult(status, text = text, isSensitive = isSensitive, message = "Copied")
            } else {
                ClipboardResult(status, message = statusMessage(status, "copy"))
            }
        }
        if (result.isSuccess) {
            onClipboardEvent?.invoke(if (isSensitive) "Sensitive text copied" else "Copied to clipboard")
        }
        return result
    }

    fun cutText(selectedText: String, isSensitive: Boolean = false): ClipboardResult {
        val result = copyText(selectedText, isSensitive = isSensitive, label = "Nokia OS Cut")
        if (result.isSuccess) {
            onClipboardEvent?.invoke("Cut to clipboard")
        }
        return result
    }

    fun copySelected(selectedText: String, isSensitive: Boolean = false): ClipboardResult {
        return copyText(selectedText, isSensitive = isSensitive, label = "Nokia OS Selection")
    }

    fun copyUrl(url: String): ClipboardResult {
        val trimmed = url.trim()
        if (!isSafeUrl(trimmed)) {
            return ClipboardResult(ClipboardStatus.INVALID_ARGUMENT, message = "Unsupported URL scheme")
        }
        val result = copyText(trimmed, isSensitive = false, label = "Nokia OS URL")
        if (result.isSuccess) {
            onClipboardEvent?.invoke("Link copied")
        }
        return result
    }

    fun readText(): ClipboardResult {
        return synchronized(this) {
            val res = backend.readText()
            if (res.isSuccess) {
                lastSnapshot = ClipboardSnapshot(
                    text = res.text,
                    isSensitive = res.isSensitive,
                    generation = lastSnapshot.generation + 1L
                )
                hasCachedWrite = true
            } else if (res.status == ClipboardStatus.EMPTY) {
                lastSnapshot = ClipboardSnapshot(generation = lastSnapshot.generation + 1L)
                hasCachedWrite = true
            }
            res
        }
    }

    fun pasteText(): ClipboardResult {
        val res = readText()
        if (res.isSuccess) {
            onClipboardEvent?.invoke("Pasted from clipboard")
        }
        return res
    }

    fun hasText(): Boolean {
        return synchronized(this) { backend.hasText() }
    }

    fun clear(): ClipboardResult {
        val res = synchronized(this) {
            val status = backend.clear()
            if (status == ClipboardStatus.OK) {
                lastSnapshot = ClipboardSnapshot(generation = lastSnapshot.generation + 1L)
                hasCachedWrite = true
                ClipboardResult(ClipboardStatus.OK, message = "Clipboard cleared")
            } else {
                ClipboardResult(status, message = statusMessage(status, "clear"))
            }
        }
        if (res.isSuccess) {
            onClipboardEvent?.invoke("Clipboard cleared")
        }
        return res
    }

    fun isSafeUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("vbscript:") ||
            lower.startsWith("file:") ||
            lower.startsWith("content:")
        ) {
            return false
        }
        return lower.startsWith("https://") ||
            lower.startsWith("http://") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("tel:")
    }

    private fun statusMessage(status: ClipboardStatus, verb: String): String = when (status) {
        ClipboardStatus.OK -> "OK"
        ClipboardStatus.EMPTY -> "Clipboard is empty"
        ClipboardStatus.DENIED -> "Clipboard $verb denied"
        ClipboardStatus.TOO_LARGE -> "Text too large to $verb"
        ClipboardStatus.UNSUPPORTED -> "Clipboard unavailable"
        ClipboardStatus.INVALID_ARGUMENT -> "Invalid content"
        ClipboardStatus.ERROR -> "Clipboard $verb failed"
    }
}
