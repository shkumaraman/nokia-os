package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import java.util.Locale

/**
 * Provides strict HTTPS URL normalization, device User-Agent metadata, and Chromium WebView storage helpers.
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

    /**
     * Returns a compatible mobile User-Agent string without leaking Android UI shells.
     */
    fun realDeviceUserAgent(context: Context): String {
        return try {
            val raw = WebSettings.getDefaultUserAgent(context)
            raw.replace("; wv)", ")").replace("; wv;", ";").trim()
        } catch (_: Exception) {
            val model = Build.MODEL.ifBlank { "Nokia" }
            val release = Build.VERSION.RELEASE.ifBlank { "14" }
            "Mozilla/5.0 (Linux; Android $release; $model) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        }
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
     * Inspects the embedded WebView rendering engine version.
     */
    fun engineSummary(context: Context): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val pkg = WebView.getCurrentWebViewPackage()
                if (pkg != null) {
                    val label = if (pkg.packageName.contains("chrome", ignoreCase = true)) "Nokia Web" else "Nokia Web"
                    "$label ${pkg.versionName ?: ""}".trim()
                } else {
                    "Nokia Web Engine"
                }
            } else {
                "Nokia Web Engine"
            }
        } catch (_: Exception) {
            "Nokia Web Engine"
        }
    }

    /**
     * Clears Chromium WebView cookies, localStorage, IndexedDB, and session storage.
     */
    fun clearChromiumData() {
        try {
            val cookies = CookieManager.getInstance()
            cookies.removeAllCookies(null)
            cookies.flush()
        } catch (_: Exception) {
        }
        try {
            WebStorage.getInstance().deleteAllData()
        } catch (_: Exception) {
        }
    }
}
