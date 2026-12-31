package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.example.browser.NokiaBrowserFacade
import java.util.Locale

/**
 * Provides strict HTTPS URL normalization, device User-Agent metadata, and browsing-data
 * clearing helpers for both native OS Chromium C ABI and Android WebView fallback.
 */
object BrowserEnvironment {

    /**
     * Normalizes user-entered addresses to HTTPS. Only http:// / https:// schemes are permitted;
     * unsafe schemes (javascript:, file:, content:, data:) fall back to Google Home.
     */
    fun normalizeHttpsUrl(rawUrl: String, requireTls: Boolean = true): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return "https://www.google.com"
        val lower = trimmed.lowercase(Locale.US)
        return when {
            lower.startsWith("https://") -> trimmed
            lower.startsWith("http://") -> {
                val host = Uri.parse(trimmed).host?.lowercase(Locale.US).orEmpty()
                if (!requireTls || host == "localhost" || host == "127.0.0.1") trimmed
                else "https://" + trimmed.removePrefix("http://").removePrefix("HTTP://")
            }
            lower.contains("://") -> "https://www.google.com"
            lower.startsWith("javascript:") || lower.startsWith("file:") ||
                lower.startsWith("content:") || lower.startsWith("data:") -> "https://www.google.com"
            trimmed.contains('.') && !trimmed.contains(' ') -> "${if (requireTls) "https" else "http"}://$trimmed"
            else -> "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        }
    }

    const val DEFAULT_MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Nokia) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    /**
     * Returns a compatible mobile User-Agent string without referencing Android WebView.
     */
    fun realDeviceUserAgent(@Suppress("UNUSED_PARAMETER") context: Context): String {
        val model = Build.MODEL.ifBlank { "Nokia" }
        val release = Build.VERSION.RELEASE.ifBlank { "14" }
        return "Mozilla/5.0 (Linux; Android $release; $model) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }

    /**
     * Human-readable device label.
     */
    fun deviceIdentityLabel(): String {
        val mfr = Build.MANUFACTURER.replaceFirstChar { it.uppercase(Locale.US) }
        val model = Build.MODEL.ifBlank { "Device" }
        val fullName = if (model.startsWith(mfr, ignoreCase = true)) model else "$mfr $model"
        return "$fullName • Android ${Build.VERSION.RELEASE}"
    }

    /**
     * Reports the active browser engine (native OS Chromium C ABI when bundled, else Android WebView).
     */
    fun engineSummary(@Suppress("UNUSED_PARAMETER") context: Context): String {
        return if (NokiaBrowserFacade.isChromiumContentApiActive) {
            "Nokia OS Chromium C ABI"
        } else {
            "Android WebView (Chromium C ABI ready)"
        }
    }

    /**
     * Clears browsing cookies/storage inside both native OS Chromium and Android WebView fallback.
     */
    fun clearChromiumData() {
        NokiaBrowserFacade.clearBrowsingData()
        runCatching {
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
        }
        runCatching {
            WebStorage.getInstance().deleteAllData()
        }
    }
}
