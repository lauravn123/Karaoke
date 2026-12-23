Kiến Trúc Dự Án — KaraokeLite
Tài liệu này mô tả kiến trúc tổng thể phiên bản cơ bản (đã chạy ổn định sơ bộ, chưa bao gồm các tính năng nâng cao) của ứng dụng KaraokeLite tối ưu cho Galaxy Tab S10 Lite (chế độ Samsung DeX, màn hình ngang). Mục tiêu là giúp dễ dàng bảo trì và mở rộng tính năng mới mà không làm hỏng logic cũ.

1. Ngôn Ngữ & Công Nghệ Sử Dụng
Ngôn ngữ: Kotlin
Giao diện (UI): Jetpack Compose (Material 3, Dark Theme)
Mạng & API: OkHttp + org.json gọi trực tiếp YouTube Data API v3 để tìm kiếm bài hát bằng API Key cá nhân.
Trình phát video: Android WebView nạp trực tiếp giao diện di động https://m.youtube.com/watch?v=<videoId>, kết hợp tiêm CSS/JavaScript (evaluateJavascript) và cầu nối @JavascriptInterface (AndroidBridge).
Lưu trữ cục bộ: Android SharedPreferences (lưu API Key) và trạng thái bộ nhớ RAM (mutableStateListOf, mutableStateOf) cho hàng chờ phát.
Tự động hóa build: GitHub Actions (gradle assembleDebug) xuất file APK debug.
2. Cấu Trúc Thư Mục Chính
lauravn123/Karaoke/
├── .github/workflows/          # Cấu hình GitHub Actions build Debug APK
├── app/
│   ├── build.gradle.kts        # Khai báo dependencies (Compose, OkHttp, Material 3)
│   └── src/main/
│       ├── AndroidManifest.xml # Quyền Internet và cấu hình Activity
│       └── java/com/example/karaokelite/
│           ├── MainActivity.kt      # Giao diện chính, WebView, quản lý hàng chờ, fullscreen & audio
│           └── YouTubeExtractor.kt  # Quản lý API Key, gọi YouTube Data API v3 & giải mã HTML entity
└── ARCHITECTURE.md             # Tài liệu kiến trúc này
Vai trò của 2 tệp mã nguồn cốt lõi
YouTubeExtractor.kt:
Định nghĩa model KaraokeItem(id, title, channel, url, durationSec).
Khởi tạo, làm sạch (sanitizeKey loại bỏ [ ] và khoảng trắng thừa), lưu và đọc YouTube API Key qua SharedPreferences (karaoke_prefs).
Tìm kiếm video qua YouTube Data API v3, tự động thêm từ khóa "karaoke" nếu người dùng chưa nhập, và giải mã ký tự HTML (&quot;, &amp;...) bằng Html.fromHtml.
MainActivity.kt:
Chia màn hình ngang thành 2 vùng: Khung phát video (trái) và Thanh bên lề (phải) gồm 2 tab Tìm bài / Chờ.
Tích hợp cụm nút nổi trên khung phát: Full khung / Thu nhỏ, Mở Brave, Qua bài, Ẩn/Hiện danh sách (>).
Điều khiển WebView phát video, hỗ trợ phóng to chỉ trong khung bên trái (onShowCustomView), tự động bỏ tắt tiếng / ép play() và chuyển bài tiếp theo qua PlayerBridge.
3. Lưu Trữ Dữ Liệu & Ghi Chú Về Nét Vẽ S Pen
Trạng thái lưu trữ hiện tại trong ứng dụng
YouTube API Key: Lưu bền vững bằng SharedPreferences với khóa youtube_api_key trong tệp karaoke_prefs.
Danh sách chờ (queue) và kết quả tìm kiếm: Lưu tạm thời trên bộ nhớ RAM bằng Compose State (remember { mutableStateListOf<KaraokeItem>() }).
Lưu trữ dữ liệu nét vẽ S Pen (nếu tích hợp hoặc dùng chung dự án)
Hiện trạng: Trong mã nguồn KaraokeLite hiện tại chưa có module vẽ/nhận nét S Pen.
Định hướng chuẩn khi bổ sung nét vẽ S Pen: Nên tách thành package/tệp riêng (ví dụ spen/StrokeStorage.kt) và lưu mỗi nét vẽ dưới dạng danh sách điểm (x, y, pressure, timestamp) kèm thuộc tính nét (color, strokeWidth, toolType) vào tệp JSON/nhị phân cục bộ trong context.filesDir hoặc cơ sở dữ liệu Room, tuyệt đối không lưu chung vào SharedPreferences (vì dung lượng lớn sẽ gây giật/chậm UI).
4. Các Quy Tắc Cốt Lõi Khi Phát Triển Tiếp
Để không làm hỏng các lỗi đã được xử lý triệt để ở phiên bản hiện tại, cần tuân thủ các nguyên tắc sau:

Không quay lại dùng thư viện trung gian / scraper không chính thức (NewPipeExtractor, Piped, Invidious) cho tìm kiếm — giữ nguyên YouTube Data API v3 với API Key cá nhân do người dùng nhập.
Không đổi lại sang URL /embed/ trong WebView — tiếp tục dùng https://m.youtube.com/watch?v=<videoId> để tránh Lỗi 153 / chặn nhúng của YouTube.
Giữ key(Unit) cho AndroidView chứa WebView — khi ẩn/hiện thanh bên (showSidebar), không để Compose hủy và tạo lại WebView, luôn gọi onResume() và resumeTimers() để video không bị tạm dừng (pause).
Cẩn trọng với CSS tiêm vào m.youtube.com:
Chỉ ẩn các phần phụ (header, gợi ý, bình luận, metadata).
Không đặt position: fixed; z-index: 9999 hoặc nền đen phủ đè lên thẻ <video> để tránh lỗi có tiếng nhưng màn hình đen.
Không dùng MutationObserver chạy vô hạn trên toàn bộ DOM.
Chỉ phóng to trong khung bên trái: Khi xử lý onShowCustomView, giữ nguyên giá trị showSidebar để danh sách bài hát bên phải và nút Qua bài nổi vẫn hoạt động.
Luôn làm sạch dữ liệu đầu vào & đầu ra:
Mọi API Key lưu/đọc phải đi qua sanitizeKey() (bắt đầu bằng AIza).
Mọi tiêu đề/tên kênh từ API phải giải mã HTML entity trước khi hiển thị lên UI.
Mặc định bật âm thanh khi chuyển bài: Giữ logic kiểm tra AudioManager.STREAM_MUSIC kết hợp tiêm JS gỡ thuộc tính muted và gọi play() theo nhịp trễ ngắn sau onPageFinished.
