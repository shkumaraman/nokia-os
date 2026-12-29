package com.example.browser

import com.example.data.BookmarkEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class SearchSuggestionKind {
    QUERY_ACTION,
    URL_ACTION,
    GOOGLE_SUGGEST,
    BOOKMARK,
    HISTORY
}

data class BrowserSuggestionItem(
    val text: String,
    val subtitle: String = "",
    val targetUrlOrQuery: String,
    val kind: SearchSuggestionKind
)

/**
 * Live Google autocomplete suggestions + local Bookmarks/History matcher for the Chrome-style omnibox.
 * Uses HTTPS only with short timeouts and fails gracefully to local Bookmarks/History when offline.
 */
object BrowserSearchSuggestions {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun isLikelyUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("https://") || lower.startsWith("http://")) return true
        if (lower == "localhost" || lower.startsWith("localhost:") || lower.startsWith("localhost/")) return true
        if (trimmed.contains(' ')) return false
        val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore(':')
        val dotIdx = hostPart.indexOf('.')
        return dotIdx > 0 && dotIdx < hostPart.lastIndex && !hostPart.endsWith('.')
    }

    /**
     * Parses OpenSearch JSON array returned by Google suggestqueries (`["query", ["s1", "s2", ...]]`).
     */
    fun parseGoogleSuggestionsJson(rawJson: String): List<String> {
        val clean = rawJson.trim()
        if (!clean.startsWith("[")) return emptyList()
        return runCatching {
            val root = JSONArray(clean)
            if (root.length() < 2) return@runCatching emptyList()
            val arr = root.optJSONArray(1) ?: return@runCatching emptyList()
            val result = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val value = arr.optString(i, "").trim()
                if (value.isNotEmpty() && result.none { it.equals(value, ignoreCase = true) }) {
                    result.add(value)
                }
                if (result.size >= 7) break
            }
            result
        }.getOrDefault(emptyList())
    }

    suspend fun fetchGoogleSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2 || isLikelyUrl(trimmed)) return@withContext emptyList()
        val encoded = runCatching { URLEncoder.encode(trimmed, "UTF-8") }.getOrNull()
            ?: return@withContext emptyList()
        val url = "https://suggestqueries.google.com/complete/search?client=firefox&q=$encoded"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                parseGoogleSuggestionsJson(body)
            }
        }.getOrDefault(emptyList())
    }

    fun buildCombinedSuggestions(
        query: String,
        googleSuggestions: List<String>,
        bookmarks: List<BookmarkEntity>,
        searchEngineName: String,
        homeUrl: String
    ): List<BrowserSuggestionItem> {
        val trimmed = query.trim()
        val qLower = trimmed.lowercase(Locale.US)
        val out = mutableListOf<BrowserSuggestionItem>()
        val seenKeys = mutableSetOf<String>()

        fun addUnique(item: BrowserSuggestionItem) {
            val key = "${item.kind}:${item.targetUrlOrQuery.lowercase(Locale.US)}"
            if (seenKeys.add(key)) out.add(item)
        }

        if (trimmed.isEmpty()) {
            val cleanHome = homeUrl.ifBlank { "https://www.google.com" }
            addUnique(
                BrowserSuggestionItem(
                    text = "Google",
                    subtitle = cleanHome.removePrefix("https://").removePrefix("http://"),
                    targetUrlOrQuery = cleanHome,
                    kind = SearchSuggestionKind.URL_ACTION
                )
            )
            bookmarks.filter { it.folder == "Bookmarks" }
                .distinctBy { it.url.lowercase(Locale.US) }
                .take(4)
                .forEach { bm ->
                    addUnique(
                        BrowserSuggestionItem(
                            text = bm.title.ifBlank { bm.url.removePrefix("https://") },
                            subtitle = bm.url.removePrefix("https://").removePrefix("http://"),
                            targetUrlOrQuery = bm.url,
                            kind = SearchSuggestionKind.BOOKMARK
                        )
                    )
                }
            bookmarks.filter { it.folder == "History" }
                .distinctBy { it.url.lowercase(Locale.US) }
                .take(5)
                .forEach { h ->
                    val alreadyBookmarked = seenKeys.any { it.endsWith(":${h.url.lowercase(Locale.US)}") }
                    if (!alreadyBookmarked) {
                        addUnique(
                            BrowserSuggestionItem(
                                text = h.title.ifBlank { h.url.removePrefix("https://") },
                                subtitle = h.url.removePrefix("https://").removePrefix("http://"),
                                targetUrlOrQuery = h.url,
                                kind = SearchSuggestionKind.HISTORY
                            )
                        )
                    }
                }
            return out
        }

        if (isLikelyUrl(trimmed)) {
            val display = trimmed.removePrefix("https://").removePrefix("http://")
            addUnique(
                BrowserSuggestionItem(
                    text = display,
                    subtitle = "Open website",
                    targetUrlOrQuery = trimmed,
                    kind = SearchSuggestionKind.URL_ACTION
                )
            )
        } else {
            addUnique(
                BrowserSuggestionItem(
                    text = trimmed,
                    subtitle = "Search $searchEngineName",
                    targetUrlOrQuery = trimmed,
                    kind = SearchSuggestionKind.QUERY_ACTION
                )
            )
        }

        googleSuggestions.forEach { s ->
            if (!s.equals(trimmed, ignoreCase = true)) {
                addUnique(
                    BrowserSuggestionItem(
                        text = s,
                        subtitle = "",
                        targetUrlOrQuery = s,
                        kind = SearchSuggestionKind.GOOGLE_SUGGEST
                    )
                )
            }
        }

        bookmarks.filter { it.folder == "Bookmarks" }
            .filter {
                it.title.lowercase(Locale.US).contains(qLower) ||
                    it.url.lowercase(Locale.US).contains(qLower)
            }
            .distinctBy { it.url.lowercase(Locale.US) }
            .take(3)
            .forEach { bm ->
                addUnique(
                    BrowserSuggestionItem(
                        text = bm.title.ifBlank { bm.url.removePrefix("https://") },
                        subtitle = bm.url.removePrefix("https://").removePrefix("http://"),
                        targetUrlOrQuery = bm.url,
                        kind = SearchSuggestionKind.BOOKMARK
                    )
                )
            }

        bookmarks.filter { it.folder == "History" }
            .filter {
                it.title.lowercase(Locale.US).contains(qLower) ||
                    it.url.lowercase(Locale.US).contains(qLower)
            }
            .distinctBy { it.url.lowercase(Locale.US) }
            .take(3)
            .forEach { h ->
                val alreadyListed = seenKeys.any { it.endsWith(":${h.url.lowercase(Locale.US)}") }
                if (!alreadyListed) {
                    addUnique(
                        BrowserSuggestionItem(
                            text = h.title.ifBlank { h.url.removePrefix("https://") },
                            subtitle = h.url.removePrefix("https://").removePrefix("http://"),
                            targetUrlOrQuery = h.url,
                            kind = SearchSuggestionKind.HISTORY
                        )
                    )
                }
            }

        return out
    }
}
