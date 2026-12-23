package com.example.karaokelite

import android.content.Context
import android.text.Html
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
    private const val KEY_API_KEY = "youtube_api_key"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private var apiKey: String = ""

    private fun sanitizeKey(raw: String): String {
        return raw.trim()
            .removePrefix("[")
            .removeSuffix("]")
            .trim()
    }

    fun init(context: Context) {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_API_KEY, "")
            .orEmpty()
        apiKey = sanitizeKey(saved)
    }

    fun getApiKey(): String = apiKey

    fun setApiKey(context: Context, key: String) {
        apiKey = sanitizeKey(key)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_API_KEY, apiKey)
            .apply()
    }

    private fun decodeHtml(text: String): String {
        return Html.fromHtml(text, Html.FROM_HTML_MODE_LEGACY).toString()
    }

    suspend fun searchKaraoke(query: String): List<KaraokeItem> = withContext(Dispatchers.IO) {
        val cleanKey = sanitizeKey(apiKey)
        if (cleanKey.isBlank() || !cleanKey.startsWith("AIza")) {
            throw IOException("API Key không hợp lệ (bấm bánh răng để dán lại mã AIza...)")
        }

        val finalQuery = if (query.contains("karaoke", ignoreCase = true)) query else "$query karaoke"
        val encoded = URLEncoder.encode(finalQuery, "UTF-8")
        val url = "https://www.googleapis.com/youtube/v3/search" +
            "?part=snippet&type=video&maxResults=20&q=$encoded&key=$cleanKey"

        val req = Request.Builder()
            .url(url)
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("Lỗi API (${resp.code}): Kiểm tra lại API Key")
            }

            val root = JSONObject(body)
            val items = root.optJSONArray("items") ?: JSONArray()
            val results = mutableListOf<KaraokeItem>()

            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val idObj = obj.optJSONObject("id") ?: continue
                val videoId = idObj.optString("videoId", "")
                if (videoId.isBlank()) continue

                val snippet = obj.optJSONObject("snippet") ?: JSONObject()
                val rawTitle = snippet.optString("title", "Không rõ tiêu đề")
                val rawChannel = snippet.optString("channelTitle", "")

                results.add(
                    KaraokeItem(
                        id = videoId,
                        title = decodeHtml(rawTitle),
                        channel = decodeHtml(rawChannel),
                        url = videoId,
                        durationSec = 0L
                    )
                )
            }
            results
        }
    }
}
