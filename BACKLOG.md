# Backlog

## Đã hoàn thành trong MVP

- [x] Upload video và tạo job xử lý cục bộ.
- [x] Kiểm tra media stream và thời lượng bằng `ffprobe` (mặc định tối đa 6 giờ).
- [x] Trích xuất audio mono 48 kHz PCM và khử ồn bằng FFmpeg `afftdn`.
- [x] Tùy chọn thay audio video trong khi copy stream hình ảnh.
- [x] Báo trạng thái/tiến độ, tải kết quả audio/video và xóa job đã kết thúc.
- [x] Lưu file trong thư mục riêng cho từng job; gọi tiến trình bằng danh sách tham số.

## Còn lại

- [ ] Lưu bền trạng thái job và hỗ trợ tiếp tục sau khi ứng dụng khởi động lại.
- [ ] Tạo Python worker dùng mô hình local (DeepFilterNet cho nhiễu; đánh giá source separation cho nhạc và giọng chồng lấn).
- [ ] Chia audio thành đoạn có overlap, checkpoint/retry từng đoạn và báo tiến độ chính xác hơn.
- [ ] Thêm xác thực và phân quyền trước khi mở API ngoài máy cục bộ.
- [ ] Thêm giao diện trình duyệt, quota dung lượng và chính sách tự dọn file cũ.
- [ ] Xây bộ dữ liệu đánh giá và báo cáo nghe thử/SI-SDR/SNR theo đoạn.
- [ ] Bổ sung integration test cho media sai, video dài, job bị gián đoạn và quyền truy cập.
