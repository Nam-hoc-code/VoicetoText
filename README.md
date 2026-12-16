# Video Speech Cleanup

Ứng dụng Spring Boot xử lý video ngay trên máy cục bộ, tạo audio WAV đã khử ồn cơ bản và tùy chọn ghép audio đó vào video gốc. Ứng dụng nhận video dài tối đa 6 giờ theo cấu hình mặc định.

## Chức năng hiện có

- Tải video lên và tạo job xử lý nền.
- Dùng `ffprobe` để kiểm tra audio stream và thời lượng video.
- Trích xuất audio mono PCM 48 kHz, sau đó khử ồn bằng bộ lọc `afftdn` của FFmpeg.
- Theo dõi trạng thái và tiến độ xử lý; trả lỗi nếu job thất bại.
- Tải file WAV sạch hoặc video MP4 đã ghép audio mới.
- Xóa file của job đã hoàn tất hoặc thất bại.
- Lưu file trong thư mục riêng theo job; gọi FFmpeg/ffprobe bằng danh sách tham số, không ghép lệnh shell.

> Bộ lọc hiện tại là baseline khử ồn, không tách lời nói khỏi nhạc hoặc giọng nói chồng lấn và không bảo đảm chất lượng “99%”.

## Kiến trúc

- `com.controller`: REST endpoints và chuyển đổi HTTP.
- `com.service`: điều phối job và quy trình FFmpeg.
- `com.model`: trạng thái job và dữ liệu JSON trả về.
- Lớp HTTP của Spring/Jackson tạo JSON response; dự án chưa có giao diện web hoặc template view.

## Yêu cầu

- Java 25 và Maven (hoặc Maven Wrapper có sẵn).
- FFmpeg và ffprobe cài trên máy, truy cập được qua `PATH`.
- Dung lượng đĩa trống cho video đầu vào và kết quả.

## Thiết lập và chạy

Mở terminal tại thư mục `app`:

```powershell
./mvnw.cmd spring-boot:run
```

Mặc định API chạy tại `http://localhost:8080`. Có thể cấu hình bằng biến môi trường:

| Biến | Mặc định | Mô tả |
| --- | --- | --- |
| `APP_STORAGE_DIR` | `./data/jobs` | Thư mục lưu file theo job |
| `MAX_UPLOAD_SIZE` | `20GB` | Giới hạn kích thước multipart upload |
| `MAX_VIDEO_DURATION_SECONDS` | `21600` | Thời lượng video tối đa, tính bằng giây |
| `FFMPEG` / `FFPROBE` | `ffmpeg` / `ffprobe` | Tên hoặc đường dẫn executable |
| `SERVER_PORT` | `8080` | Cổng HTTP |

## API

| Phương thức | Đường dẫn | Mô tả |
| --- | --- | --- |
| `POST` | `/api/jobs` | Multipart upload: `file` bắt buộc, `includeVideo` tùy chọn (mặc định `false`). Trả job record. |
| `GET` | `/api/jobs/{id}` | Xem trạng thái, tiến độ và thông báo lỗi nếu có. |
| `GET` | `/api/jobs/{id}/audio` | Tải WAV sau khi job hoàn thành. |
| `GET` | `/api/jobs/{id}/video` | Tải MP4 nếu đã bật `includeVideo`. |
| `DELETE` | `/api/jobs/{id}` | Xóa job đã hoàn tất hoặc thất bại cùng các file liên quan. |

Trạng thái job gồm `QUEUED`, `VALIDATING`, `EXTRACTING`, `CLEANING`, `MUXING`, `COMPLETED`, `FAILED`.

Ví dụ tải video:

```powershell
curl.exe -F "file=@D:\media\input.mp4" -F "includeVideo=true" http://localhost:8080/api/jobs
```

## Lưu ý vận hành

Job metadata hiện chỉ lưu trong bộ nhớ; khởi động lại ứng dụng sẽ mất trạng thái job. API chưa có xác thực, vì vậy chỉ chạy trên máy cục bộ đáng tin cậy. Thời lượng được kiểm tra sau khi upload; hãy đặt giới hạn upload phù hợp với dung lượng đĩa.

Các hạng mục phát triển tiếp theo được theo dõi trong [BACKLOG.md](BACKLOG.md).
