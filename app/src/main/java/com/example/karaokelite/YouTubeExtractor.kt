package com.example.karaokelite

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem

data class KaraokeItem(
    val id: String,
    val title: String,
    val channel: String,
    val url: String,
    val durationSec: Long
)

object YouTubeExtractor {
    private var initialized = false

    fun init() {
        if (!initialized) {
            NewPipe.init(DownloaderImpl.getInstance())
            initialized = true
        }
    }

    suspend fun searchKaraoke(query: String): List<KaraokeItem> = withContext(Dispatchers.IO) {
        init()
        val finalQuery = if (query.contains("karaoke", ignoreCase = true)) query else "$query karaoke"
        val extractor = ServiceList.YouTube.getSearchExtractor(finalQuery)
        extractor.fetchPage()

        extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .take(20)
            .mapNotNull { item ->
                val url = item.url ?: return@mapNotNull null
                KaraokeItem(
                    id = url,
                    title = item.name ?: "Không rõ tiêu đề",
                    channel = item.uploaderName ?: "",
                    url = url,
                    durationSec = item.duration
                )
            }
    }

    suspend fun getPlayableStreamUrl(videoUrl: String): String? = withContext(Dispatchers.IO) {
        init()
        val extractor = ServiceList.YouTube.getStreamExtractor(videoUrl)
        extractor.fetchPage()

        // Ưu tiên luồng video có sẵn cả hình + tiếng (muxed) chất lượng cao nhất (720p/360p)
        val bestMuxed = extractor.videoStreams
            .filter { !it.isVideoOnly && !it.content.isNullOrBlank() }
            .maxByOrNull { it.resolution?.replace("p", "")?.toIntOrNull() ?: 0 }

        bestMuxed?.content
    }
}
