package com.example.karaokelite

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        YouTubeExtractor.init(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                KaraokeScreen()
            }
        }
    }
}

class PlayerBridge(private val onEnded: () -> Unit) {
    @JavascriptInterface
    fun onVideoEnded() {
        onEnded()
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun KaraokeScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showSidebar by remember { mutableStateOf(true) }
    var activeTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }

    var showKeyDialog by remember { mutableStateOf(YouTubeExtractor.getApiKey().isBlank()) }
    var keyInput by remember { mutableStateOf(YouTubeExtractor.getApiKey()) }

    var searchResults by remember { mutableStateOf<List<KaraokeItem>>(emptyList()) }
    val queue = remember { mutableStateListOf<KaraokeItem>() }
    var currentSong by remember { mutableStateOf<KaraokeItem?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun loadVideoInWebView(videoId: String) {
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <style>
                    html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
                    #player { width: 100%; height: 100%; }
                </style>
            </head>
            <body>
                <div id="player"></div>
                <script src="https://www.youtube.com/iframe_api"></script>
                <script>
                    var player;
                    function onYouTubeIframeAPIReady() {
                        player = new YT.Player('player', {
                            videoId: '$videoId',
                            playerVars: { 'autoplay': 1, 'rel': 0, 'playsinline': 1 },
                            events: {
                                'onStateChange': function(event) {
                                    if (event.data === YT.PlayerState.ENDED) {
                                        if (window.AndroidBridge) {
                                            window.AndroidBridge.onVideoEnded();
                                        }
                                    }
                                }
                            }
                        });
                    }
                </script>
            </body>
            </html>
        """.trimIndent()
        webViewRef?.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null)
    }

    fun playSong(item: KaraokeItem) {
        currentSong = item
        loadVideoInWebView(item.id)
    }

    fun playNextInQueue() {
        if (queue.isNotEmpty()) {
            val next = queue.removeAt(0)
            playSong(next)
        }
    }

    if (showKeyDialog) {
        AlertDialog(
            onDismissRequest = { if (YouTubeExtractor.getApiKey().isNotBlank()) showKeyDialog = false },
            title = { Text("Cài đặt YouTube API Key") },
            text = {
                Column {
                    Text(
                        "Dán API Key của YouTube Data API v3 để tìm bài trực tiếp trong app.",
                        fontSize = 13.sp,
                        color = Color(0xFF94A3B8)
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        placeholder = { Text("AIzaSy...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    YouTubeExtractor.setApiKey(context, keyInput)
                    showKeyDialog = false
                    Toast.makeText(context, "Đã lưu API Key", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Lưu")
                }
            },
            dismissButton = {
                if (YouTubeExtractor.getApiKey().isNotBlank()) {
                    TextButton(onClick = { showKeyDialog = false }) { Text("Đóng") }
                }
            }
        )
    }

    Row(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115))) {
        // KHU VỰC PHÁT VIDEO (Trái)
        Box(modifier = Modifier.weight(if (showSidebar) 0.68f else 1f).fillMaxHeight()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        addJavascriptInterface(
                            PlayerBridge {
                                post { playNextInQueue() }
                            },
                            "AndroidBridge"
                        )
                        webViewRef = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (currentSong == null) {
                Text(
                    text = "Tìm & ghim bài karaoke ở thanh bên để bắt đầu",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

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

        // THANH BÊN LỀ (Phải)
        if (showSidebar) {
            Column(
                modifier = Modifier
                    .weight(0.32f)
                    .fillMaxHeight()
                    .background(Color(0xFF171A21))
                    .padding(12.dp)
            ) {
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Nhập tên bài...", maxLines = 1) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            keyInput = YouTubeExtractor.getApiKey()
                            showKeyDialog = true
                        }) {
                            Icon(Icons.Default.Settings, contentDescription = "API Key", tint = Color(0xFF94A3B8))
                        }
                        Button(
                            onClick = {
                                if (searchQuery.isNotBlank()) {
                                    scope.launch {
                                        isSearching = true
                                        try {
                                            searchResults = YouTubeExtractor.searchKaraoke(searchQuery)
                                        } catch (e: Exception) {
                                            Toast.makeText(context, e.message ?: "Lỗi tìm kiếm", Toast.LENGTH_LONG).show()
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
                                            if (currentSong == null) playSong(item) else {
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
                                            item.channel,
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
                                            item.channel,
                                            color = Color(0xFF94A3B8),
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                    if (index > 0) {
                                        IconButton(onClick = {
                                            val moved = queue.removeAt(index)
                                            queue.add(0, moved)
                                        }) {
                                            Icon(Icons.Default.VerticalAlignTop, contentDescription = "Ưu tiên", tint = Color(0xFFFBBF24))
                                        }
                                    }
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
