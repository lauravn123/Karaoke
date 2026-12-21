package com.example.karaokelite

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        YouTubeExtractor.init()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                KaraokeScreen()
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun KaraokeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showSidebar by remember { mutableStateOf(true) }
    var activeTab by remember { mutableIntStateOf(0) } // 0: Tìm kiếm, 1: Danh sách chờ
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isLoadingStream by remember { mutableStateOf(false) }

    var searchResults by remember { mutableStateOf<List<KaraokeItem>>(emptyList()) }
    val queue = remember { mutableStateListOf<KaraokeItem>() }
    var currentSong by remember { mutableStateOf<KaraokeItem?>(null) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    fun playSong(item: KaraokeItem) {
        scope.launch {
            isLoadingStream = true
            try {
                val streamUrl = YouTubeExtractor.getPlayableStreamUrl(item.url)
                if (streamUrl != null) {
                    currentSong = item
                    exoPlayer.setMediaItem(MediaItem.fromUri(streamUrl))
                    exoPlayer.prepare()
                    exoPlayer.play()
                } else {
                    Toast.makeText(context, "Không lấy được luồng video", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Lỗi: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                isLoadingStream = false
            }
        }
    }

    fun playNextInQueue() {
        if (queue.isNotEmpty()) {
            val next = queue.removeAt(0)
            playSong(next)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    playNextInQueue()
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Row(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115))) {
        // KHU VỰC PHÁT VIDEO (Trái)
        Box(modifier = Modifier.weight(if (showSidebar) 0.68f else 1f).fillMaxHeight()) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Hiển thị thông báo khi chưa phát hoặc đang tải
            if (currentSong == null && !isLoadingStream) {
                Text(
                    text = "Tìm & ghim bài karaoke ở thanh bên để bắt đầu",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            if (isLoadingStream) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color(0xFF38BDF8)
                )
            }

            // Nút Ẩn/Hiện Sidebar + Qua bài
            Row(
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (queue.isNotEmpty()) {
                    FilledTonalButton(onClick = { playNextInQueue() }) {
                        Icon(Icons.Default.SkipNext, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Qua bài")
                    }
                }
                FilledIconToggleButton(
                    checked = showSidebar,
                    onCheckedChange = { showSidebar = it }
                ) {
                    Icon(
                        if (showSidebar) Icons.Default.ChevronRight else Icons.Default.QueueMusic,
                        contentDescription = "Ẩn/Hiện danh sách"
                    )
                }
            }
        }

        // THANH BÊN LỀ (Phải): Tìm kiếm & Danh sách chờ
        if (showSidebar) {
            Column(
                modifier = Modifier
                    .weight(0.32f)
                    .fillMaxHeight()
                    .background(Color(0xFF171A21))
                    .padding(12.dp)
            ) {
                // Tab chuyển đổi giữa Tìm kiếm và Hàng chờ
                TabRow(selectedTabIndex = activeTab, containerColor = Color(0xFF171A21)) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        text = { Text("Tìm bài") }
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        text = { Text("Chờ (${queue.size})") }
                    )
                }

                Spacer(Modifier.height(10.dp))

                if (activeTab == 0) {
                    // Ô tìm kiếm
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Nhập tên bài hát...", maxLines = 1) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        Button(
                            onClick = {
                                if (searchQuery.isNotBlank()) {
                                    scope.launch {
                                        isSearching = true
                                        try {
                                            searchResults = YouTubeExtractor.searchKaraoke(searchQuery)
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Lỗi tìm kiếm: ${e.message}", Toast.LENGTH_SHORT).show()
                                        } finally {
                                            isSearching = false
                                        }
                                    }
                                }
                            },
                            enabled = !isSearching
                        ) {
                            Text("Tìm")
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    if (isSearching) {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(searchResults) { _, item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF222631), RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (currentSong == null) {
                                                playSong(item)
                                            } else {
                                                queue.add(item)
                                                Toast.makeText(context, "Đã ghim vào danh sách", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            item.title,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${item.channel} • ${formatTime(item.durationSec)}",
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(onClick = {
                                        if (currentSong == null) playSong(item) else {
                                            queue.add(item)
                                            Toast.makeText(context, "Đã ghim", Toast.LENGTH_SHORT).show()
                                        }
                                    }) {
                                        Icon(Icons.Default.AddCircle, contentDescription = "Ghim", tint = Color(0xFF38BDF8))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // DANH SÁCH CHỜ
                    if (queue.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Danh sách trống", color = Color(0xFF94A3B8))
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(queue) { index, item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF222631), RoundedCornerShape(8.dp))
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${index + 1}.",
                                        color = Color(0xFF38BDF8),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(end = 6.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            item.title,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            formatTime(item.durationSec),
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp
                                        )
                                    }
                                    // Nút Ưu tiên (Đẩy lên đầu hàng chờ)
                                    if (index > 0) {
                                        IconButton(onClick = {
                                            val moved = queue.removeAt(index)
                                            queue.add(0, moved)
                                        }) {
                                            Icon(Icons.Default.VerticalAlignTop, contentDescription = "Ưu tiên", tint = Color(0xFFFBBF24))
                                        }
                                    }
                                    // Nút Xóa
                                    IconButton(onClick = { queue.removeAt(index) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Xóa", tint = Color(0xFFF87171))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(seconds: Long): String {
    if (seconds <= 0) return "--:--"
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}
