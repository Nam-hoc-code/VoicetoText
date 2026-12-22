# Video Speech Cleanup

Ứng dụng Spring Boot xử lý video ngay trên máy cục bộ, tạo audio WAV đã khử ồn cơ bản và tùy chọn ghép audio đó vào video gốc. Ứng dụng nhận video dài tối đa 6 giờ theo cấu hình mặc định.

## Chức năng hiện có

- Tải video lên và tạo job xử lý nền.
- Dùng `ffprobe` để kiểm tra audio stream và thời lượng video.
- Trích xuất audio mono PCM 48 kHz, sau đó khử ồn bằng bộ lọc `afftdn` của FFmpeg.
- Theo dõi trạng thái và tiến độ xử lý; trả lỗi nếu job thất bại.
- Tải file WAV sạch hoặc video MP4 đã ghép audio mới.
- Tùy chọn nhận dạng lời nói bằng Whisper local và tải bản chép lời DOCX.
- Xóa file của job đã hoàn tất hoặc thất bại.
- Lưu trạng thái job trong H2 local file mode; file media được giữ ngoài database trong thư mục riêng theo job.
- Gọi FFmpeg/ffprobe bằng danh sách tham số, không ghép lệnh shell.

> Bộ lọc hiện tại là baseline khử ồn, không tách lời nói khỏi nhạc hoặc giọng nói chồng lấn và không bảo đảm chất lượng “99%”. Job đang xử lý khi ứng dụng tắt sẽ được đánh dấu thất bại do gián đoạn khi khởi động lại; MVP chưa tiếp tục từ checkpoint.

## Kiến trúc

- `com.controller`: REST endpoints và chuyển đổi HTTP.
- `com.service`: điều phối job và quy trình FFmpeg.
- `com.model`: trạng thái job và dữ liệu JSON trả về.
- `com.repository`: truy cập metadata job trong H2.
- `frontend`: giao diện React/Vite responsive; dev server proxy API về Spring Boot, production build được Spring Boot phục vụ từ static resources.

## Yêu cầu

- Java 25 và Maven (hoặc Maven Wrapper có sẵn).
- Node.js và npm để chạy/build frontend React/Vite.
- Python 3.12 và pip để bật Whisper khi chạy backend trực tiếp (Docker đã cài sẵn).
- FFmpeg và ffprobe cài trên máy, truy cập được qua `PATH`.
- Dung lượng đĩa trống cho video đầu vào và kết quả.

## Thiết lập và chạy

### Chạy bằng Docker

Từ thư mục gốc dự án, build image và khởi động ứng dụng:

```powershell
docker compose up --build -d
```

Mở `http://localhost:8081` (host port trong `compose.yaml`). Dữ liệu job và model Whisper được giữ trong volume Compose sau khi container khởi động lại. Khi tạo DOCX lần đầu, ứng dụng cần internet để tải model Whisper `small` (vài trăm MB); các lần sau dùng bản đã cache. Nhận dạng chạy trên CPU và có thể lâu hơn thời lượng video. Xem log bằng `docker compose logs -f`; dừng ứng dụng bằng `docker compose down`.

### Chạy giao diện phát triển

Terminal 1 — chạy backend tại thư mục `app`:

```powershell
python -m pip install -r ..\transcriber\requirements.txt
./mvnw.cmd spring-boot:run
```

Terminal 2 — chạy frontend tại thư mục `frontend`:

```powershell
npm ci
npm run dev
```

Mở `http://127.0.0.1:5173`. Vite chuyển tiếp `/api` tới Spring Boot trên cổng `8080`.

### Build gói chạy chung

Từ thư mục `frontend`, build React vào static resources của Spring Boot; sau đó đóng gói backend:

```powershell
npm run build
Set-Location ..\app
./mvnw.cmd package
java -jar target\app-0.0.1-SNAPSHOT.jar
```

Mở `http://localhost:8080` để dùng giao diện được đóng gói cùng backend.

Mặc định API chạy tại `http://localhost:8080`. Có thể cấu hình bằng biến môi trường:

| Biến | Mặc định | Mô tả |
| --- | --- | --- |
| `APP_STORAGE_DIR` | `./data/jobs` | Thư mục lưu database và file theo job |
| `MAX_UPLOAD_SIZE` | `20GB` | Giới hạn kích thước multipart upload |
| `MAX_VIDEO_DURATION_SECONDS` | `21600` | Thời lượng video tối đa, tính bằng giây |
| `FFMPEG` / `FFPROBE` | `ffmpeg` / `ffprobe` | Tên hoặc đường dẫn executable |
| `PYTHON` | `python` | Python chạy worker Whisper local |
| `TRANSCRIBER_SCRIPT` | `../transcriber/transcribe.py` | Đường dẫn worker nhận dạng lời nói |
| `WHISPER_MODEL` | `small` | Model Whisper đa ngôn ngữ dùng CPU int8 |
| `SERVER_PORT` | `8080` | Cổng HTTP |
| `SERVER_ADDRESS` | `127.0.0.1` | Địa chỉ bind; mặc định chỉ nhận kết nối trên máy này |

## API

| Phương thức | Đường dẫn | Mô tả |
| --- | --- | --- |
| `POST` | `/api/jobs` | Multipart upload video có audio: `file` bắt buộc; `includeVideo` và `includeTranscript` tùy chọn (mặc định `false`). Trả job record. |
| `GET` | `/api/jobs/{id}` | Xem trạng thái, tiến độ và thông báo lỗi nếu có. |
| `GET` | `/api/jobs/{id}/audio` | Tải WAV sau khi job hoàn thành. |
| `GET` | `/api/jobs/{id}/video` | Tải MP4 nếu đã bật `includeVideo`. |
| `GET` | `/api/jobs/{id}/transcript` | Tải DOCX nếu đã bật `includeTranscript`. |
| `DELETE` | `/api/jobs/{id}` | Xóa job đã hoàn tất hoặc thất bại cùng các file liên quan. |

Trạng thái job gồm `QUEUED`, `VALIDATING`, `EXTRACTING`, `CLEANING`, `TRANSCRIBING`, `MUXING`, `COMPLETED`, `FAILED`.

Ví dụ tải video:

```powershell
curl.exe -F "file=@D:\media\input.mp4" -F "includeVideo=true" http://localhost:8080/api/jobs
```

## Lưu ý vận hành

Whisper chạy cục bộ, không gửi audio tới API bên ngoài. Lần đầu cần kết nối internet để tải model. Ứng dụng nhận video có audio và các định dạng audio phổ biến; tùy chọn ghép MP4 chỉ bật cho đầu vào là video. API chưa có xác thực, vì vậy chỉ chạy trên máy cục bộ đáng tin cậy. Thời lượng được kiểm tra sau khi upload; hãy đặt giới hạn upload phù hợp với dung lượng đĩa.

Các hạng mục phát triển tiếp theo được theo dõi trong [BACKLOG.md](BACKLOG.md).
