package com.example.karaokelite

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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

    var showKeyDialog by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf(YouTubeExtractor.getApiKey()) }

    var searchResults by remember { mutableStateOf<List<KaraokeItem>>(emptyList()) }
    val queue = remember { mutableStateListOf<KaraokeItem>() }
    var currentSong by remember { mutableStateOf<KaraokeItem?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    var customView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    fun exitFullscreen() {
        val view = customView
        if (view != null) {
            (view.parent as? ViewGroup)?.removeView(view)
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
        }
    }

    BackHandler(enabled = customView != null) {
        exitFullscreen()
    }

    fun loadVideoInWebView(videoId: String) {
        exitFullscreen()
        val watchUrl = "https://m.youtube.com/watch?v=$videoId"
        webViewRef?.loadUrl(watchUrl)
    }

    fun openExternalPlayer(videoId: String) {
        val url = "https://www.youtube.com/watch?v=$videoId"
        val braveIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.brave.browser")
        }
        try {
            context.startActivity(braveIntent)
        } catch (_: Exception) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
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
            onDismissRequest = { showKeyDialog = false },
            title = { Text("Cài đặt YouTube API Key") },
            text = {
                Column {
                    Text(
                        "Dán API Key của YouTube Data API v3 (bắt đầu bằng AIza...).",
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
                TextButton(onClick = { showKeyDialog = false }) { Text("Đóng") }
            }
        )
    }

    Row(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1115))) {
        // KHU VỰC PHÁT VIDEO BÊN TRÁI (Fullscreen chỉ nằm gọn trong khung này)
        Box(
            modifier = Modifier
                .weight(if (showSidebar) 0.68f else 1f)
                .fillMaxHeight()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(android.graphics.Color.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 14; SM-X216B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                if (customView != null) {
                                    callback?.onCustomViewHidden()
                                    return
                                }
                                // Giữ nguyên showSidebar = true để danh sách bài hát bên phải vẫn hiển thị
                                customView = view
                                customViewCallback = callback
                            }

                            override fun onHideCustomView() {
                                exitFullscreen()
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val host = request?.url?.host.orEmpty()
                                return !(host.contains("youtube.com") || host.contains("googlevideo.com") || host.contains("ytimg.com"))
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(
                                    """
                                    (function() {
                                        function ensureAudioAndEvents() {
                                            var vids = document.getElementsByTagName('video');
                                            for (var i = 0; i < vids.length; i++) {
                                                var v = vids[i];
                                                // Luôn bật âm thanh mặc định khi tải/qua bài
                                                v.muted = false;
                                                v.volume = 1.0;
                                                if (v.paused) {
                                                    v.play().catch(function(){});
                                                }
                                                if (!v.dataset.endedHooked) {
                                                    v.dataset.endedHooked = '1';
                                                    v.addEventListener('ended', function() {
                                                        if (window.AndroidBridge) window.AndroidBridge.onVideoEnded();
                                                    }, { once: true });
                                                }
                                            }
                                            // Tự bấm nút bỏ tắt tiếng nếu giao diện m.youtube.com hiện nút unmute
                                            var unmuteBtn = document.querySelector('button[aria-label*="Unmute"], button[aria-label*="Bật âm thanh"], .ytp-unmute');
                                            if (unmuteBtn) {
                                                unmuteBtn.click();
                                            }
                                        }
                                        ensureAudioAndEvents();
                                        var tries = 0;
                                        var timer = setInterval(function() {
                                            ensureAudioAndEvents();
                                            tries++;
                                            if (tries >= 12) clearInterval(timer);
                                        }, 500);
                                    })();
                                    """.trimIndent(),
                                    null
                                )
                            }
                        }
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

            // Lớp phủ video toàn màn hình — chỉ chiếm 100% của Box bên trái
            customView?.let { activeCustomView ->
                AndroidView(
                    factory = {
                        (activeCustomView.parent as? ViewGroup)?.removeView(activeCustomView)
                        activeCustomView.apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                )
            }

            if (currentSong == null && customView == null) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Tìm & ghim bài karaoke ở thanh bên để bắt đầu",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 18.sp
                    )
                    if (YouTubeExtractor.getApiKey().isBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = {
                            keyInput = YouTubeExtractor.getApiKey()
                            showKeyDialog = true
                        }) {
                            Text("Nhập YouTube API Key")
                        }
                    }
                }
            }

            // CỤM NÚT NỔI — luôn hiển thị đè lên khung video (kể cả khi full bên YouTube)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (customView != null) {
                    FilledTonalButton(onClick = { exitFullscreen() }) {
                        Icon(Icons.Default.FullscreenExit, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Thu nhỏ")
                    }
                } else {
                    currentSong?.let { song ->
                        FilledTonalButton(onClick = { openExternalPlayer(song.id) }) {
                            Icon(Icons.Default.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Mở Brave")
                        }
                    }
                }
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

        // THANH DANH SÁCH BÀI HÁT BÊN PHẢI (luôn giữ hiển thị khi full bên YouTube)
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
