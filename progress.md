Tiến Độ Dự Án — KaraokeLite
​Cập nhật lần cuối: 23/12/2026
​1. Các tính năng hiện tại đã chạy ổn định
​Tìm kiếm trực tiếp trong app: Tích hợp YouTube Data API v3 kèm hộp thoại nhập/lưu API Key cá nhân (SharedPreferences).
​Quản lý hàng chờ (Queue): Ghim bài hát, xem danh sách chờ, ưu tiên đẩy bài lên đầu, xóa bài và nút Qua bài nổi trực tiếp trên màn hình phát.
​Giao diện tối ưu cho Galaxy Tab S10 Lite (DeX): Chia màn hình ngang gồm khung phát video bên trái và thanh bên lề (Tìm bài / Chờ) bên phải, có nút > ẩn/hiện danh sách.
​Phát video & Tự động hóa: Tự động nạp giao diện m.youtube.com/watch?v=..., tự động phát (autoplay), mặc định bật âm thanh khi chuyển bài và tự phóng to gọn trong khung trái (vẫn giữ danh sách bên phải và nút nổi).
​Phương án dự phòng: Có nút Mở Brave để chuyển nhanh sang trình duyệt ngoài khi cần.
​Tự động build APK: Workflow GitHub Actions (gradle assembleDebug) chạy thành công.
​2. Những lỗi vừa mới sửa xong
​Lỗi 153 / chặn nhúng video: Chuyển từ /embed/ sang nạp thẳng https://m.youtube.com/watch?v=<videoId> trong WebView.
​Lỗi biên dịch Unresolved reference: KaraokeItem: Dọn sạch dòng tiêu đề/ký tự thừa dính ở đầu file YouTubeExtractor.kt.
​Lỗi Expected URL scheme 'http' or 'https': Thêm hàm sanitizeKey() tự động lọc bỏ dấu ngoặc vuông [ ] và khoảng trắng thừa trong API Key.
​Lỗi hiển thị ký tự HTML &quot;: Giải mã HTML entity bằng Html.fromHtml cho tiêu đề và tên kênh.
​Lỗi có tiếng nhưng màn hình đen thui: Bỏ position: fixed; z-index: 9999, nền đen phủ đè và MutationObserver chạy vô hạn; chuyển sang CSS gọn nhẹ áp theo nhịp trễ.
​Lỗi mất full khung & tắt tiếng mặc định: Bổ sung đồng bộ âm lượng hệ thống (AudioManager) và tiêm JS gỡ thuộc tính muted + ép play().
​Lỗi video bị tạm dừng (pause) khi bấm > ẩn danh sách: Cố định AndroidView bằng key(Unit) và gọi onResume() / resumeTimers() khi đổi trạng thái thanh bên.
​3. Việc dự định làm tiếp theo & Gợi ý tính năng nâng cao
​Lưu bền vững hàng chờ (Queue Persistence): Lưu danh sách chờ vào SharedPreferences hoặc Room để không mất bài khi vô tình thoát app.
​Lịch sử & Bài hát yêu thích: Thêm tab lưu các bài karaoke thường hát để chọn lại nhanh mà không tốn quota API Key.
​Bộ nhớ đệm (Cache) tìm kiếm: Lưu tạm kết quả tìm kiếm cùng từ khóa để giảm số lần gọi YouTube Data API v3 mỗi ngày.
​Tìm kiếm bằng giọng nói (Voice Search): Tích hợp micro trên thanh tìm kiếm để chọn bài tiện hơn khi đang cầm mic hát.
​Điều khiển từ xa qua điện thoại (QR Code / LAN): Cho phép người ngồi xa quét mã hoặc mở trang web nội bộ để tự tìm và ghim bài vào hàng chờ trên tablet.
​Tối ưu lọc quảng cáo/tự động bỏ qua (Skip Ad): Hỗ trợ phát hiện và nhắc/tự bấm nút "Bỏ qua quảng cáo" khi giao diện YouTube hiển thị.
