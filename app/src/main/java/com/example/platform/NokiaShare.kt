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

enum class ShareTarget(val label: String, val subtitle: String) {
    MESSAGE_SMS("Message", "Send via SMS / MMS"),
    CONTACT_SMS("Send to contact", "Pick a saved contact"),
    EMAIL("E-mail", "Compose mail with content"),
    NOTES("Save to Notes", "Keep inside Nokia Notes"),
    COPY("Copy", "Copy text or link"),
    BLUETOOTH("Bluetooth", "Open Bluetooth transfer")
}

data class ShareRequest(
    val title: String = "",
    val text: String = "",
    val url: String = "",
    val mimeType: String = "text/plain",
    val filePath: String = "",
    val fileName: String = "",
    val fileSizeKb: Int = 0
) {
    val isFileShare: Boolean get() = filePath.isNotBlank() || fileName.isNotBlank()

    fun toPlainPayload(): String = when {
        url.isNotBlank() && text.isNotBlank() -> "$text\n$url"
        url.isNotBlank() -> url
        text.isNotBlank() -> text
        fileName.isNotBlank() -> fileName
        else -> ""
    }
}

data class ShareResult(
    val status: ShareStatus,
    val message: String = ""
) {
    val isSuccess: Boolean get() = status == ShareStatus.OK
}

/**
 * Platform-independent Nokia OS (S40) Share API provider contract.
 * Inside Nokia OS, [NokiaOsShareProvider] routes every share call into the native
 * bottom-up Share Sheet (Message, Contact, E-mail, Notes, Copy, Bluetooth).
 * External hosts (Android Intent / Linux portal) can still register a custom provider.
 */
interface NokiaShareProvider {
    fun isSupported(): Boolean
    fun share(request: ShareRequest): ShareResult
}

class NokiaOsShareProvider(
    private val onOpenSheet: (ShareRequest) -> Unit
) : NokiaShareProvider {

    override fun isSupported(): Boolean = true

    override fun share(request: ShareRequest): ShareResult {
        if (request.url.isNotBlank() && !NokiaClipboard.isSafeUrl(request.url)) {
            return ShareResult(ShareStatus.INVALID_URL, "Unsupported URL scheme")
        }
        val payload = request.toPlainPayload().trim()
        if (payload.isEmpty() && !request.isFileShare) {
            return ShareResult(ShareStatus.EMPTY, "Nothing to share")
        }
        return try {
            onOpenSheet(request)
            ShareResult(ShareStatus.OK, "Opened share menu")
        } catch (_: RuntimeException) {
            ShareResult(ShareStatus.ERROR, "Unable to open share menu")
        }
    }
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

    /** Primary Nokia S40 OS entrypoint: opens the native in-OS Share Sheet. */
    fun installNokiaOsProvider(onOpenSheet: (ShareRequest) -> Unit) {
        provider = NokiaOsShareProvider(onOpenSheet)
    }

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

    fun shareFile(
        filePath: String,
        fileName: String,
        mimeType: String = "*/*",
        fileSizeKb: Int = 0,
        title: String = fileName,
        fallbackText: String = ""
    ): ShareResult {
        if (filePath.isBlank() && fileName.isBlank() && fallbackText.isBlank()) {
            return ShareResult(ShareStatus.EMPTY, "Nothing to share")
        }
        return provider.share(
            ShareRequest(
                title = title.ifBlank { fileName },
                text = fallbackText,
                mimeType = mimeType.ifBlank { "*/*" },
                filePath = filePath,
                fileName = fileName,
                fileSizeKb = fileSizeKb.coerceAtLeast(0)
            )
        )
    }

    fun share(request: ShareRequest): ShareResult = provider.share(request)
}
