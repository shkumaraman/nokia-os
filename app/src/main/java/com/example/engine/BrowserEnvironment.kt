package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import java.util.Locale

/**
 * Provides real Android device identity, system Chromium/WebView package inspection,
 * strict HTTPS URL normalization, and handoff to the device's main system browser.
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
     * Returns the real Android device's Chromium User-Agent string (matching actual Build.MODEL,
     * Android version, and installed Chromium version) so sites like Instagram Web detect
     * the genuine device instead of a fake feature-phone string.
     */
    fun realDeviceUserAgent(context: Context): String {
        return try {
            val raw = WebSettings.getDefaultUserAgent(context)
            // Remove only the embedded WebView "; wv" token so modern logins behave like Chrome Mobile
            raw.replace("; wv)", ")").replace("; wv;", ";").trim()
        } catch (_: Exception) {
            val model = Build.MODEL.ifBlank { "Android" }
            val release = Build.VERSION.RELEASE.ifBlank { "14" }
            "Mozilla/5.0 (Linux; Android $release; $model) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        }
    }

    /**
     * Human-readable real device identity reported to websites (e.g., "Google Pixel 8 • Android 15").
     */
    fun deviceIdentityLabel(): String {
        val mfr = Build.MANUFACTURER.replaceFirstChar { it.uppercase(Locale.US) }
        val model = Build.MODEL.ifBlank { "Device" }
        val fullName = if (model.startsWith(mfr, ignoreCase = true)) model else "$mfr $model"
        return "$fullName • Android ${Build.VERSION.RELEASE}"
    }

    /**
     * Inspects the device's actual Chromium / Android System WebView provider package and version.
     */
    fun engineSummary(context: Context): String {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val pkg = WebView.getCurrentWebViewPackage()
                if (pkg != null) {
                    val label = if (pkg.packageName.contains("chrome", ignoreCase = true)) "Chrome" else "Chromium"
                    "$label ${pkg.versionName ?: ""}".trim()
                } else {
                    "System Chromium"
                }
            } else {
                "System Chromium"
            }
        } catch (_: Exception) {
            "System Chromium"
        }
    }

    /**
     * Resolves the label of the device's default external browser (Chrome, Firefox, Edge, etc.).
     */
    fun defaultBrowserLabel(context: Context): String {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            info?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: "System browser"
        } catch (_: Exception) {
            "System browser"
        }
    }

    /**
     * Opens an HTTPS/HTTP URL directly in the user's real installed main browser (Chrome / default).
     */
    fun openInSystemBrowser(context: Context, rawUrl: String): Boolean {
        val safeUrl = normalizeHttpsUrl(rawUrl)
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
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
