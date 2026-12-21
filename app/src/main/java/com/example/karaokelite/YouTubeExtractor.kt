package com.example.karaokelite

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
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
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // Danh sách máy chủ Piped công cộng (tự động thử lần lượt nếu 1 cái lỗi)
    private val instances = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://pipedapi.r4fo.com",
        "https://api.piped.yt"
    )

    fun init() {
        // Không cần khởi tạo gì cho Piped API
    }

    private fun fetchJson(path: String): String {
        var lastError: Exception? = null
        for (base in instances) {
            try {
                val request = Request.Builder()
                    .url("$base$path")
                    .header("User-Agent", "KaraokeLite/1.0")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string()
                        if (!body.isNullOrBlank()) return body
                    }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: Exception("Không kết nối được máy chủ Piped nào")
    }

    suspend fun searchKaraoke(query: String): List<KaraokeItem> = withContext(Dispatchers.IO) {
        val finalQuery = if (query.contains("karaoke", ignoreCase = true)) query else "$query karaoke"
        val encoded = URLEncoder.encode(finalQuery, "UTF-8")
        val jsonText = fetchJson("/search?q=$encoded&filter=videos")

        val root = JSONObject(jsonText)
        val items: JSONArray = root.optJSONArray("items") ?: JSONArray()
        val results = mutableListOf<KaraokeItem>()

        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val type = obj.optString("type", "stream")
            if (type != "stream") continue

            // Piped trả url dạng "/watch?v=VIDEO_ID"
            val rawUrl = obj.optString("url", "")
            val videoId = rawUrl.substringAfter("v=").substringBefore("&")
            if (videoId.isBlank()) continue

            results.add(
                KaraokeItem(
                    id = videoId,
                    title = obj.optString("title", "Không rõ tiêu đề"),
                    channel = obj.optString("uploaderName", ""),
                    url = videoId, // Lưu videoId để truyền vào getPlayableStreamUrl
                    durationSec = obj.optLong("duration", 0L)
                )
            )
            if (results.size >= 20) break
        }
        results
    }

    suspend fun getPlayableStreamUrl(videoIdOrUrl: String): String? = withContext(Dispatchers.IO) {
        val videoId = if (videoIdOrUrl.contains("v=")) {
            videoIdOrUrl.substringAfter("v=").substringBefore("&")
        } else {
            videoIdOrUrl
        }

        val jsonText = fetchJson("/streams/$videoId")
        val root = JSONObject(jsonText)

        // 1. Ưu tiên luồng MP4 có sẵn cả hình + tiếng (videoOnly == false)
        val videoStreams = root.optJSONArray("videoStreams") ?: JSONArray()
        var bestUrl: String? = null
        var bestHeight = -1

        for (i in 0 until videoStreams.length()) {
            val s = videoStreams.optJSONObject(i) ?: continue
            val videoOnly = s.optBoolean("videoOnly", true)
            val streamUrl = s.optString("url", "")
            if (!videoOnly && streamUrl.isNotBlank()) {
                val height = s.optInt("height", 0)
                if (height > bestHeight) {
                    bestHeight = height
                    bestUrl = streamUrl
                }
            }
        }

        // 2. Fallback: dùng HLS (m3u8) nếu không có luồng muxed
        if (bestUrl == null) {
            val hls = root.optString("hls", "")
            if (hls.isNotBlank()) bestUrl = hls
        }

        bestUrl
    }
}
