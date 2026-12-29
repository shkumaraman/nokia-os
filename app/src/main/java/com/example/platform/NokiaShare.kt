package com.example.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

enum class ShareStatus {
    OK,
    EMPTY,
    INVALID_URL,
    UNSUPPORTED,
    ERROR
}

data class ShareRequest(
    val title: String = "",
    val text: String = "",
    val url: String = ""
) {
    fun toPlainPayload(): String = when {
        url.isNotBlank() && text.isNotBlank() -> "$text\n$url"
        url.isNotBlank() -> url
        else -> text
    }
}

data class ShareResult(
    val status: ShareStatus,
    val message: String = ""
) {
    val isSuccess: Boolean get() = status == ShareStatus.OK
}

/**
 * Platform-independent share provider interface.
 * Android uses Intent.ACTION_SEND; Embedded Linux registers a native share provider.
 */
interface NokiaShareProvider {
    fun isSupported(): Boolean
    fun share(request: ShareRequest): ShareResult
}

class AndroidShareProvider(
    private val context: Context
) : NokiaShareProvider {

    override fun isSupported(): Boolean = true

    override fun share(request: ShareRequest): ShareResult {
        if (request.url.isNotBlank() && !NokiaClipboard.isSafeUrl(request.url)) {
            return ShareResult(ShareStatus.INVALID_URL, "Unsupported URL scheme")
        }
        val payload = request.toPlainPayload().trim()
        if (payload.isEmpty()) {
            return ShareResult(ShareStatus.EMPTY, "Nothing to share")
        }
        return try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, payload)
                if (request.title.isNotBlank()) {
                    putExtra(Intent.EXTRA_SUBJECT, request.title)
                }
            }
            val chooser = Intent.createChooser(sendIntent, request.title.ifBlank { "Share" }).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            ShareResult(ShareStatus.OK, "Opened share sheet")
        } catch (_: ActivityNotFoundException) {
            ShareResult(ShareStatus.UNSUPPORTED, "No share target available")
        } catch (_: RuntimeException) {
            ShareResult(ShareStatus.ERROR, "Unable to share")
        }
    }
}

class UnsupportedShareProvider : NokiaShareProvider {
    override fun isSupported(): Boolean = false
    override fun share(request: ShareRequest): ShareResult {
        return ShareResult(ShareStatus.UNSUPPORTED, "Sharing unavailable on this platform")
    }
}

object NokiaShare {
    @Volatile
    private var provider: NokiaShareProvider = UnsupportedShareProvider()

    fun installAndroidProvider(context: Context) {
        provider = AndroidShareProvider(context.applicationContext)
    }

    fun setProvider(newProvider: NokiaShareProvider) {
        provider = newProvider
    }

    fun isSupported(): Boolean = provider.isSupported()

    fun shareText(text: String, title: String = ""): ShareResult {
        if (text.isBlank()) {
            return ShareResult(ShareStatus.EMPTY, "Nothing to share")
        }
        return provider.share(ShareRequest(title = title, text = text))
    }

    fun shareUrl(url: String, title: String = ""): ShareResult {
        val trimmed = url.trim()
        if (!NokiaClipboard.isSafeUrl(trimmed)) {
            return ShareResult(ShareStatus.INVALID_URL, "Unsupported URL scheme")
        }
        return provider.share(ShareRequest(title = title, url = trimmed))
    }
}
