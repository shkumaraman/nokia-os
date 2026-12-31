package com.example.engine

import android.content.Context
import com.example.nativeos.NokiaNativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Fetches real live HTTPS internet radio stations from the public, no-key Radio Browser API.
 * Strictly validates every stream URL via pure C++20 NokiaRadioService (via NokiaNativeBridge)
 * and persists user-saved presets locally. Zero fake/mock stations or synth audio fallbacks.
 */
object RadioDirectoryClient {

    private val apiMirrors = listOf(
        "https://de1.api.radio-browser.info",
        "https://at1.api.radio-browser.info",
        "https://fr1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info"
    )

    private const val PREFS_NAME = "nokia_radio_presets_prefs"
    private const val KEY_PRESETS_JSON = "saved_presets_json"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    data class FetchResult(
        val stations: List<NokiaNativeBridge.RadioStation>,
        val error: String? = null
    )

    suspend fun fetchLiveStations(
        countryCode: String = "IN",
        query: String = "",
        limit: Int = 25
    ): FetchResult = withContext(Dispatchers.IO) {
        var lastError = "Unable to reach radio directory"
        for (mirror in apiMirrors) {
            val apiUrl = NokiaNativeBridge.radioBuildApiSearchUrl(
                host = mirror,
                countryCode = countryCode,
                query = query,
                limit = limit
            )
            val attempt = runCatching {
                val req = Request.Builder()
                    .url(apiUrl)
                    .header("User-Agent", "NokiaS40LiveRadio/1.0")
                    .header("Accept", "application/json")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "Directory HTTP ${resp.code}"
                        return@use null
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) {
                        lastError = "Empty station list"
                        return@use null
                    }
                    parseStationsJson(body)
                }
            }.getOrElse { ex ->
                lastError = ex.message?.take(48)?.ifBlank { null } ?: ex.javaClass.simpleName
                null
            }
            if (!attempt.isNullOrEmpty()) {
                return@withContext FetchResult(stations = attempt, error = null)
            }
        }
        FetchResult(stations = emptyList(), error = lastError)
    }

    internal fun parseStationsJson(rawJson: String): List<NokiaNativeBridge.RadioStation> {
        val arr = JSONArray(rawJson)
        val seenUrls = HashSet<String>()
        val verified = ArrayList<NokiaNativeBridge.RadioStation>(arr.length())
        val fallback = ArrayList<NokiaNativeBridge.RadioStation>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val resolvedUrl = obj.optString("url_resolved", "").trim()
                .ifBlank { obj.optString("url", "").trim() }
            if (!NokiaNativeBridge.radioIsValidStreamUrl(resolvedUrl, requireHttps = true)) continue
            val lowerUrl = resolvedUrl.lowercase()
            // Skip indirect playlist files that Android MediaPlayer cannot play directly
            if (lowerUrl.endsWith(".pls") || lowerUrl.endsWith(".m3u") || lowerUrl.endsWith(".asx") || lowerUrl.endsWith(".ram")) {
                continue
            }
            if (!seenUrls.add(lowerUrl)) continue

            val codec = obj.optString("codec", "").trim().uppercase()
            if (codec.contains("WMA") || codec.contains("REAL")) continue

            val name = obj.optString("name", "").trim().ifBlank { "Live Station" }
            val country = obj.optString("countrycode", "").trim()
                .ifBlank { obj.optString("country", "").trim() }
                .take(18)
            val id = obj.optString("stationuuid", "").trim().ifBlank { resolvedUrl }
            val bitrate = obj.optInt("bitrate", 0).coerceAtLeast(0)
            val station = NokiaNativeBridge.RadioStation(
                id = id,
                name = name.take(48),
                country = country,
                codec = codec.ifBlank { "STREAM" }.take(12),
                streamUrl = resolvedUrl,
                bitrateKbps = bitrate
            )
            if (obj.optInt("lastcheckok", 1) == 1) {
                verified.add(station)
            } else {
                fallback.add(station)
            }
        }
        return if (verified.isNotEmpty()) verified + fallback else fallback
    }

    fun loadPresets(context: Context): List<NokiaNativeBridge.RadioStation> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PRESETS_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val url = o.optString("streamUrl", "")
                    if (!NokiaNativeBridge.radioIsValidStreamUrl(url, requireHttps = true)) continue
                    add(
                        NokiaNativeBridge.RadioStation(
                            id = o.optString("id", url),
                            name = o.optString("name", "Saved Station").take(48),
                            country = o.optString("country", "").take(24),
                            codec = o.optString("codec", "STREAM").take(12),
                            streamUrl = url,
                            bitrateKbps = o.optInt("bitrateKbps", 0).coerceAtLeast(0)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePresets(context: Context, presets: List<NokiaNativeBridge.RadioStation>) {
        val arr = JSONArray()
        presets.take(12).forEach { st ->
            arr.put(
                JSONObject().apply {
                    put("id", st.id)
                    put("name", st.name)
                    put("country", st.country)
                    put("codec", st.codec)
                    put("streamUrl", st.streamUrl)
                    put("bitrateKbps", st.bitrateKbps)
                }
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRESETS_JSON, arr.toString())
            .apply()
    }

    data class RadioCountry(
        val code: String,
        val name: String
    )

    private val cachedCountries: List<RadioCountry> by lazy {
        val iso = java.util.Locale.getISOCountries()
            .mapNotNull { code ->
                val name = java.util.Locale("", code).getDisplayCountry(java.util.Locale.ENGLISH).trim()
                if (name.isBlank()) null else RadioCountry(code = code, name = name)
            }
            .sortedBy { it.name }
        listOf(RadioCountry(code = "", name = "World (All)")) + iso
    }

    fun allCountries(): List<RadioCountry> = cachedCountries

    fun filterCountries(query: String): List<RadioCountry> {
        val q = query.trim()
        if (q.isEmpty()) return cachedCountries
        return cachedCountries.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.code.equals(q, ignoreCase = true) ||
                (it.code.isEmpty() && "world".contains(q, ignoreCase = true))
        }
    }
}
