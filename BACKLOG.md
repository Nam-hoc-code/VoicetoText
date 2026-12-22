# Backlog

## Đã hoàn thành

- [x] Upload video và tạo job xử lý cục bộ.
- [x] Kiểm tra media stream và thời lượng bằng `ffprobe` (mặc định tối đa 6 giờ).
- [x] Trích xuất audio mono 48 kHz PCM và khử ồn bằng FFmpeg `afftdn`.
- [x] Tùy chọn thay audio video trong khi copy stream hình ảnh.
- [x] Báo trạng thái/tiến độ, tải kết quả audio/video và xóa job đã kết thúc.
- [x] Lưu file trong thư mục riêng cho từng job; gọi tiến trình bằng danh sách tham số.
- [x] Lưu bền metadata job bằng H2 local; job đang chạy được đánh dấu gián đoạn khi ứng dụng khởi động lại.
- [x] Thêm test cho persistence, khôi phục job gián đoạn và các endpoint trạng thái/xóa/tải kết quả.
- [x] Thêm giao diện React/Vite responsive cho upload, tiến độ, nghe thử, tải kết quả và xóa job.
- [x] Nhận dạng lời nói video bằng Whisper chạy cục bộ theo từng đoạn và tải bản chép lời DOCX.

## Còn lại

- [ ] Tạo Python worker dùng mô hình local (DeepFilterNet cho nhiễu; đánh giá source separation cho nhạc và giọng chồng lấn).
- [ ] Tiếp tục job sau restart bằng checkpoint; chia audio thành đoạn overlap, retry từng đoạn và báo tiến độ chính xác hơn.
- [ ] Thêm xác thực và phân quyền trước khi mở API ngoài máy cục bộ.
- [ ] Thêm quota dung lượng và chính sách tự dọn file cũ.
- [ ] Xây bộ dữ liệu đánh giá và báo cáo nghe thử/SI-SDR/SNR theo đoạn.
- [ ] Bổ sung integration test cho media sai, video dài và quyền truy cập.
