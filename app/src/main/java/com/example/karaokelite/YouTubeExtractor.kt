package com.example.karaokelite

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class KaraokeItem(
    val id: String,
    val title: String,
    val channel: String,
    val url: String,
    val durationSec: Long
)

object YouTubeExtractor {
    private const val PREFS_NAME = "karaoke_prefs"
    private const val KEY_BASE_URL = "api_base_url"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val presetServers = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://pipedapi.r4fo.com",
        "https://yewtu.be",
        "https://inv.nadeko.net",
        "https://invidious.nerdvpn.de",
        "https://invidious.privacyredirect.com"
    )

    private var currentBaseUrl: String = presetServers.first()

    fun init(context: Context? = null) {
        if (context != null) {
            val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_BASE_URL, null)
            if (!saved.isNullOrBlank()) {
                currentBaseUrl = saved.trim().removeSuffix("/")
            }
        }
    }

    fun getBaseUrl(): String = currentBaseUrl

    fun setBaseUrl(context: Context, url: String) {
        val cleaned = url.trim().removeSuffix("/")
        if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
            currentBaseUrl = cleaned
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_BASE_URL, cleaned)
                .apply()
        }
    }

    private fun getRaw(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7")
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ($url)")
            val trimmed = body.trimStart()
            if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
                throw IOException("Không phải JSON ($url)")
            }
            return trimmed
        }
    }

    private fun fetchDynamicPipedInstances(): List<String> {
        return try {
            val raw = getRaw("https://piped-instances.kavin.rocks/")
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val apiUrl = obj.optString("api_url", "").trim().removeSuffix("/")
                    if (apiUrl.startsWith("https://")) add(apiUrl)
                }
            }.distinct().take(8)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun isInvidious(base: String): Boolean {
        return base.contains("inv", ignoreCase = true) || base.contains("yewtu", ignoreCase = true)
    }

    private fun buildCandidates(): List<String> {
        val dynamicServers = fetchDynamicPipedInstances()
        return (listOf(currentBaseUrl) + dynamicServers + presetServers)
            .map { it.trim().removeSuffix("/") }
            .filter { it.isNotBlank() }
            .distinct()
    }

    suspend fun searchKaraoke(query: String): List<KaraokeItem> = withContext(Dispatchers.IO) {
        val finalQuery = if (query.contains("karaoke", ignoreCase = true)) query else "$query karaoke"
        val encoded = URLEncoder.encode(finalQuery, "UTF-8")

        val candidates = buildCandidates()
        val errors = mutableListOf<String>()

        for (base in candidates) {
            try {
                val url = if (isInvidious(base)) {
                    "$base/api/v1/search?q=$encoded&type=video"
                } else {
                    "$base/search?q=$encoded&filter=videos"
                }
                val raw = getRaw(url)
                val parsed = parseSearch(raw, isInvidious(base))
                if (parsed.isNotEmpty()) {
                    currentBaseUrl = base
                    return@withContext parsed
                }
            } catch (e: Exception) {
                errors.add(e.message ?: "lỗi")
            }
        }
        throw IOException(errors.lastOrNull() ?: "Không tìm thấy kết quả từ máy chủ nào")
    }

    private fun parseSearch(raw: String, invidious: Boolean): List<KaraokeItem> {
        val results = mutableListOf<KaraokeItem>()
        if (invidious && raw.trimStart().startsWith("[")) {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("type") != "video") continue
                val id = obj.optString("videoId", "")
                if (id.isBlank()) continue
                results.add(
                    KaraokeItem(
                        id = id,
                        title = obj.optString("title", "Không rõ tiêu đề"),
                        channel = obj.optString("author", ""),
                        url = id,
                        durationSec = obj.optLong("lengthSeconds", 0L)
                    )
                )
                if (results.size >= 20) break
            }
        } else {
            val root = JSONObject(raw)
            val items = root.optJSONArray("items") ?: JSONArray()
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                if (obj.optString("type", "stream") != "stream") continue
                val id = obj.optString("url", "").substringAfter("v=").substringBefore("&")
                if (id.isBlank()) continue
                results.add(
                    KaraokeItem(
                        id = id,
                        title = obj.optString("title", "Không rõ tiêu đề"),
                        channel = obj.optString("uploaderName", ""),
                        url = id,
                        durationSec = obj.optLong("duration", 0L)
                    )
                )
                if (results.size >= 20) break
            }
        }
        return results
    }

    suspend fun getPlayableStreamUrl(videoIdOrUrl: String): String? = withContext(Dispatchers.IO) {
        val videoId = if (videoIdOrUrl.contains("v=")) {
            videoIdOrUrl.substringAfter("v=").substringBefore("&")
        } else {
            videoIdOrUrl
        }

        val candidates = buildCandidates()
        for (base in candidates) {
            try {
                if (isInvidious(base)) {
                    val raw = getRaw("$base/api/v1/videos/$videoId")
                    val root = JSONObject(raw)
                    val formats = root.optJSONArray("formatStreams") ?: JSONArray()
                    for (i in 0 until formats.length()) {
                        val f = formats.optJSONObject(i) ?: continue
                        val u = f.optString("url", "")
                        if (u.isNotBlank()) return@withContext u
                    }
                    val hls = root.optString("hlsUrl", "")
                    if (hls.isNotBlank()) return@withContext hls
                } else {
                    val raw = getRaw("$base/streams/$videoId")
                    val root = JSONObject(raw)
                    val videoStreams = root.optJSONArray("videoStreams") ?: JSONArray()
                    var bestUrl: String? = null
                    var bestHeight = -1
                    for (i in 0 until videoStreams.length()) {
                        val s = videoStreams.optJSONObject(i) ?: continue
                        if (!s.optBoolean("videoOnly", true)) {
                            val u = s.optString("url", "")
                            val h = s.optInt("height", 0)
                            if (u.isNotBlank() && h > bestHeight) {
                                bestHeight = h
                                bestUrl = u
                            }
                        }
                    }
                    if (bestUrl != null) return@withContext bestUrl
                    val hls = root.optString("hls", "")
                    if (hls.isNotBlank()) return@withContext hls
                }
            } catch (_: Exception) {
            }
        }
        null
    }
}
