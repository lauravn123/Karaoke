package com.example.karaokelite

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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
    var defaultFullPlayer by remember { mutableStateOf(true) }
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

    fun ensureMediaVolume() {
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (current == 0) {
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (max * 0.6f).toInt().coerceAtLeast(1), 0)
            }
        } catch (_: Exception) {
        }
    }

    val fullCss = """
        header, ytm-pivot-bar, .mobile-topbar-header,
        ytm-item-section-renderer, ytm-watch-metadata,
        ytm-engagement-panel-section-list-renderer,
        .related-chips-slot-wrapper, #comments, #secondary,
        ytm-watch-next-secondary-results-renderer,
        ytm-slim-video-metadata-section-renderer,
        ytm-structured-description-content-renderer,
        .watch-below-the-player { display: none !important; }
        html, body, ytm-app, #app, ytm-watch, .watch-content,
        ytm-watch-flexy, #player-container-id {
            margin: 0 !important; padding: 0 !important;
            width: 100% !important; height: 100% !important;
            max-width: 100% !important; max-height: 100% !important;
            display: block !important; background: #000 !important; overflow: hidden !important;
        }
        #player-control-container, .player-container, ytm-player,
        .html5-video-player {
            position: fixed !important; inset: 0 !important;
            width: 100% !important; height: 100% !important;
            max-width: 100% !important; max-height: 100% !important;
            z-index: 9999 !important; background: #000 !important;
        }
        video {
            width: 100% !important; height: 100% !important;
            object-fit: contain !important; background: #000 !important;
        }
    """.trimIndent()

    fun injectPlayerEnhancements(view: WebView?, fullMode: Boolean) {
        ensureMediaVolume()
        val encodedCss = fullCss
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("\n", " ")

        view?.evaluateJavascript(
            """
            (function() {
                window.__karaokeFullMode = $fullMode;
                window.__karaokeCss = `$encodedCss`;
                var styleId = 'karaoke-full-style';

                function applyCss() {
                    var existing = document.getElementById(styleId);
                    if (window.__karaokeFullMode) {
                        if (!existing) {
                            var s = document.createElement('style');
                            s.id = styleId;
                            s.textContent = window.__karaokeCss;
                            (document.head || document.documentElement).appendChild(s);
                        }
                    } else if (existing) {
                        existing.remove();
                    }
                }

                function forcePlayAndAudio() {
                    applyCss();
                    var selectors = [
                        'button[aria-label*="Unmute"]',
                        'button[aria-label*="Bật âm thanh"]',
                        'button[aria-label*="unmute"]',
                        'button[aria-label*="mute" i]',
                        '.ytp-unmute',
                        '.ytp-mute-button[aria-pressed="true"]',
                        '.player-volume-button',
                        '.ytm-autonav-toggle-button-container button'
                    ];
                    for (var i = 0; i < selectors.length; i++) {
                        var btn = document.querySelector(selectors[i]);
                        if (btn && (btn.getAttribute('aria-pressed') === 'true' || /unmute|bật âm/i.test(btn.getAttribute('aria-label') || ''))) {
                            try { btn.click(); } catch(e) {}
                        }
                    }

                    var vids = document.getElementsByTagName('video');
                    for (var j = 0; j < vids.length; j++) {
                        var v = vids[j];
                        try {
                            v.removeAttribute('muted');
                            v.muted = false;
                            v.defaultMuted = false;
                            v.volume = 1.0;
                        } catch(e) {}
                        if (v.paused) {
                            var p = v.play();
                            if (p && p.catch) p.catch(function(){});
                        }
                        if (!v.dataset.endedHooked) {
                            v.dataset.endedHooked = '1';
                            v.addEventListener('ended', function() {
                                if (window.AndroidBridge) window.AndroidBridge.onVideoEnded();
                            }, { once: true });
                        }
                    }
                }

                forcePlayAndAudio();

                if (!window.__karaokeObserver) {
                    window.__karaokeObserver = new MutationObserver(function() {
                        forcePlayAndAudio();
                    });
                    window.__karaokeObserver.observe(document.documentElement || document.body, {
                        childList: true,
                        subtree: true
                    });
                }

                if (window.__karaokeTimer) clearInterval(window.__karaokeTimer);
                var count = 0;
                window.__karaokeTimer = setInterval(function() {
                    forcePlayAndAudio();
                    count++;
                    if (count >= 30) {
                        clearInterval(window.__karaokeTimer);
                        window.__karaokeTimer = null;
                    }
                }, 400);
            })();
            """.trimIndent(),
            null
        )
    }

    fun exitFullscreen() {
        val view = customView
        if (view != null) {
            (view.parent as? ViewGroup)?.removeView(view)
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
        }
        injectPlayerEnhancements(webViewRef, defaultFullPlayer)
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
                                customView = view
                                customViewCallback = callback
                                post { injectPlayerEnhancements(this@apply, true) }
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

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                injectPlayerEnhancements(view, defaultFullPlayer)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                injectPlayerEnhancements(view, defaultFullPlayer)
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

            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(onClick = {
                    if (customView != null) {
                        exitFullscreen()
                    } else {
                        defaultFullPlayer = !defaultFullPlayer
                        injectPlayerEnhancements(webViewRef, defaultFullPlayer)
                    }
                }) {
                    Icon(
                        if (customView != null || defaultFullPlayer) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (customView != null || defaultFullPlayer) "Thu nhỏ" else "Full khung")
                }

                if (customView == null) {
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
