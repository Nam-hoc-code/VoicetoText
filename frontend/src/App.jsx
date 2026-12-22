import { useCallback, useEffect, useRef, useState } from "react";

const JOB_KEY = "voicetotext.currentJobId";
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const FINISHED = new Set(["COMPLETED", "FAILED"]);

const statusLabels = {
  QUEUED: "Đang chờ xử lý",
  VALIDATING: "Đang kiểm tra media",
  EXTRACTING: "Đang tách âm thanh",
  CLEANING: "Đang làm sạch lời nói",
  TRANSCRIBING: "Đang tạo bản chép lời DOCX",
  MUXING: "Đang ghép âm thanh vào video",
  COMPLETED: "Đã xử lý xong",
  FAILED: "Xử lý chưa hoàn tất",
};

function Icon({ name, size = 20, className = "" }) {
  const shared = {
    width: size,
    height: size,
    viewBox: "0 0 24 24",
    fill: "none",
    stroke: "currentColor",
    strokeWidth: 1.8,
    strokeLinecap: "round",
    strokeLinejoin: "round",
    className,
    "aria-hidden": true,
    focusable: "false",
  };

  const paths = {
    shield: <><path d="M12 22s8-4 8-11V5l-8-3-8 3v6c0 7 8 11 8 11Z" /><path d="m9 12 2 2 4-4" /></>,
    upload: <><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" /><path d="m17 8-5-5-5 5" /><path d="M12 3v12" /></>,
    video: <><rect x="3" y="5" width="13" height="14" rx="2" /><path d="m16 10 5-3v10l-5-3" /></>,
    audio: <><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></>,
    check: <path d="m5 12 4 4L19 6" />,
    arrow: <><path d="M7 17 17 7" /><path d="M7 7h10v10" /></>,
    trash: <><path d="M3 6h18" /><path d="M8 6V4h8v2" /><path d="m19 6-1 14H6L5 6" /><path d="M10 11v5M14 11v5" /></>,
    lock: <><rect x="4" y="10" width="16" height="11" rx="2" /><path d="M8 10V7a4 4 0 1 1 8 0v3" /></>,
    info: <><circle cx="12" cy="12" r="10" /><path d="M12 16v-4M12 8h.01" /></>,
    play: <path d="m8 5 12 7-12 7V5Z" />,
    close: <><path d="m18 6-12 12M6 6l12 12" /></>,
    file: <><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" /><path d="M14 2v6h6" /></>,
    doc: <><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" /><path d="M14 2v6h6" /><path d="M8 13h8M8 17h8" /></>,
  };

  return <svg {...shared}>{paths[name] ?? paths.info}</svg>;
}

function formatBytes(bytes) {
  if (!Number.isFinite(bytes) || bytes < 0) return "";
  if (bytes < 1024) return `${bytes} B`;
  const units = ["KB", "MB", "GB", "TB"];
  let value = bytes / 1024;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${value.toFixed(value >= 10 ? 0 : 1)} ${units[unit]}`;
}

function messageFromResponse(xhr) {
  try {
    const payload = JSON.parse(xhr.responseText);
    return payload.detail || payload.message || payload.title || "Máy chủ chưa thể nhận video. Hãy thử lại.";
  } catch {
    if (xhr.status === 413) return "Video vượt quá giới hạn upload của máy chủ.";
    if (xhr.status === 503) return "Hàng đợi đang đầy. Hãy chờ một job hoàn tất rồi thử lại.";
    return "Máy chủ chưa thể nhận video. Hãy thử lại.";
  }
}

function stepForStatus(status, transcriptOutput) {
  if (["QUEUED", "VALIDATING"].includes(status)) return 1;
  if (["EXTRACTING", "CLEANING"].includes(status)) return 2;
  if (status === "TRANSCRIBING") return 3;
  if (["MUXING", "COMPLETED"].includes(status)) return transcriptOutput ? 4 : 3;
  return 0;
}

function isVideoFile(file) {
  return file.type.startsWith("video/") || /\.(mp4|mov|mkv|webm|m4v|avi)$/i.test(file.name);
}

function isAudioFile(file) {
  return file.type.startsWith("audio/") || /\.(mp3|wav|m4a|aac|flac|ogg|opus|wma)$/i.test(file.name);
}

export default function App() {
  const [file, setFile] = useState(null);
  const [includeVideo, setIncludeVideo] = useState(false);
  const [includeTranscript, setIncludeTranscript] = useState(false);
  const [dragging, setDragging] = useState(false);
  const [job, setJob] = useState(null);
  const [uploadProgress, setUploadProgress] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [connectionNote, setConnectionNote] = useState("");
  const [restoring, setRestoring] = useState(true);
  const inputRef = useRef(null);
  const uploadRef = useRef(null);

  const rememberJob = useCallback((nextJob) => {
    setJob(nextJob);
    if (nextJob?.id) window.localStorage.setItem(JOB_KEY, nextJob.id);
  }, []);

  useEffect(() => {
    let mounted = true;
    const id = window.localStorage.getItem(JOB_KEY);
    if (!id || !UUID_PATTERN.test(id)) {
      setRestoring(false);
      return () => { mounted = false; };
    }

    fetch(`/api/jobs/${id}`)
      .then(async (response) => {
        if (!response.ok) throw new Error("Không tìm thấy job đã lưu.");
        return response.json();
      })
      .then((savedJob) => { if (mounted) rememberJob(savedJob); })
      .catch(() => { if (mounted) window.localStorage.removeItem(JOB_KEY); })
      .finally(() => { if (mounted) setRestoring(false); });

    return () => { mounted = false; };
  }, [rememberJob]);

  useEffect(() => {
    if (!job?.id || FINISHED.has(job.status)) return undefined;
    let cancelled = false;
    let timer;

    const poll = async () => {
      try {
        const response = await fetch(`/api/jobs/${job.id}`, { cache: "no-store" });
        if (response.status === 404) {
          window.localStorage.removeItem(JOB_KEY);
          if (!cancelled) {
            setJob(null);
            setError("Không tìm thấy job đã lưu trên máy này. Bạn có thể tải video lên lại.");
          }
          return;
        }
        if (!response.ok) throw new Error("Máy chủ tạm thời không phản hồi.");
        const latest = await response.json();
        if (cancelled) return;
        rememberJob(latest);
        setConnectionNote("");
      } catch {
        if (!cancelled) setConnectionNote("Đang kết nối lại với máy chủ. Trạng thái sẽ tự cập nhật khi kết nối khôi phục.");
      }
      if (!cancelled) timer = window.setTimeout(poll, 2200);
    };

    timer = window.setTimeout(poll, 1200);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [job?.id, job?.status, rememberJob]);

  const selectFile = (candidate) => {
    if (!candidate) return;
    if (inputRef.current) inputRef.current.value = "";
    const knownVideo = isVideoFile(candidate);
    if (!knownVideo && !isAudioFile(candidate)) {
      setError("Hãy chọn tệp video hoặc audio có định dạng được hỗ trợ.");
      return;
    }
    setError("");
    setFile(candidate);
    if (!knownVideo) setIncludeVideo(false);
  };

  const startJob = (event) => {
    event.preventDefault();
    if (!file || busy) return;
    setBusy(true);
    setError("");
    setConnectionNote("");
    setUploadProgress(0);

    const body = new FormData();
    body.append("file", file);
    body.append("includeVideo", String(includeVideo));
    body.append("includeTranscript", String(includeTranscript));
    const xhr = new XMLHttpRequest();
    uploadRef.current = xhr;
    xhr.open("POST", "/api/jobs");
    xhr.upload.onprogress = (progressEvent) => {
      if (progressEvent.lengthComputable) setUploadProgress(Math.round((progressEvent.loaded / progressEvent.total) * 100));
    };
    xhr.onload = () => {
      setBusy(false);
      uploadRef.current = null;
      if (xhr.status >= 200 && xhr.status < 300) {
        try {
          const createdJob = JSON.parse(xhr.responseText);
          rememberJob(createdJob);
          setUploadProgress(null);
        } catch {
          setError("Máy chủ đã nhận file nhưng phản hồi không đọc được. Hãy tải lại trang để kiểm tra job.");
        }
      } else {
        setUploadProgress(null);
        setError(messageFromResponse(xhr));
      }
    };
    xhr.onerror = () => {
      setBusy(false);
      setUploadProgress(null);
      uploadRef.current = null;
      setError("Không thể kết nối tới máy chủ. Kiểm tra ứng dụng Spring Boot rồi thử lại.");
    };
    xhr.onabort = () => {
      setBusy(false);
      setUploadProgress(null);
      uploadRef.current = null;
    };
    xhr.send(body);
  };

  const deleteJob = async () => {
    if (!job?.id || !FINISHED.has(job.status)) return;
    if (!window.confirm("Xóa job và các file liên quan khỏi máy này?")) return;
    setBusy(true);
    setError("");
    try {
      const response = await fetch(`/api/jobs/${job.id}`, { method: "DELETE" });
      if (!response.ok) throw new Error(response.status === 409 ? "Job vẫn đang được xử lý." : "Không thể xóa job lúc này.");
      window.localStorage.removeItem(JOB_KEY);
      setJob(null);
      setFile(null);
      if (inputRef.current) inputRef.current.value = "";
    } catch (requestError) {
      setError(requestError.message || "Không thể xóa job lúc này.");
    } finally {
      setBusy(false);
    }
  };

  const clearFinishedJob = () => {
    if (!job || !FINISHED.has(job.status)) return;
    window.localStorage.removeItem(JOB_KEY);
    setJob(null);
    setFile(null);
    if (inputRef.current) inputRef.current.value = "";
  };

  const activeStatus = job ? (statusLabels[job.status] ?? "Đang xử lý") : "";
  const displayedProgress = uploadProgress ?? job?.progress ?? 0;
  const activeStep = job ? stepForStatus(job.status, job.transcriptOutput) : 0;
  const complete = job?.status === "COMPLETED";
  const failed = job?.status === "FAILED";

  return (
    <div className="app-shell">
      <a className="skip-link" href="#main-content">Bỏ qua điều hướng</a>
      <header className="topbar">
        <div className="topbar-inner">
          <a className="brand" href="#top" aria-label="VoiceToText, về đầu trang">
            <span className="brand-mark" aria-hidden="true"><span /><span /><span /><span /></span>
            <span>Voice<span className="brand-light">ToText</span></span>
          </a>
          <div className="topbar-meta">
            <span className="local-pill"><Icon name="shield" size={16} /> Xử lý tại máy</span>
            <a className="top-link" href="#how-it-works">Cách hoạt động</a>
          </div>
        </div>
      </header>

      <main id="main-content" className="page-wrap">
        <section className="intro" id="top" aria-labelledby="page-title">
          <div className="eyebrow"><span className="eyebrow-dot" /> LÀM SẠCH VÀ CHÉP LỜI</div>
          <h1 id="page-title">Âm thanh rõ hơn.<br /><span>Bản chép lời sẵn sàng.</span></h1>
          <p className="intro-copy">Tải video hoặc audio lên để giảm tiếng ồn và tạo bản chép lời DOCX ngay trên máy của bạn.</p>
        </section>

        <div className="workspace-grid">
          <section className="main-column" aria-label="Tải video và theo dõi xử lý">
            <form className="upload-card surface" onSubmit={startJob}>
              <div className="card-heading">
                <div>
                  <span className="step-kicker">BƯỚC 1</span>
                  <h2>Chọn video hoặc audio</h2>
                </div>
                <span className="format-note">Tối đa 6 giờ</span>
              </div>

              <label
                className={`drop-zone${dragging ? " is-dragging" : ""}${file ? " has-file" : ""}`}
                htmlFor="video-file"
                onDragEnter={(event) => { event.preventDefault(); setDragging(true); }}
                onDragOver={(event) => event.preventDefault()}
                onDragLeave={(event) => { if (!event.currentTarget.contains(event.relatedTarget)) setDragging(false); }}
                onDrop={(event) => {
                  event.preventDefault();
                  setDragging(false);
                  selectFile(event.dataTransfer.files?.[0]);
                }}
              >
                <input
                  ref={inputRef}
                  id="video-file"
                  name="file"
                  type="file"
                  accept="video/*,audio/*,.mkv,.mov,.avi,.webm,.m4v,.mp3,.m4a,.aac,.flac,.ogg,.opus,.wma"
                  onChange={(event) => selectFile(event.target.files?.[0])}
                />
                <span className="upload-icon"><Icon name={file ? "file" : "upload"} size={24} /></span>
                <span className="drop-title">{file ? file.name : "Kéo video hoặc audio vào đây"}</span>
                <span className="drop-subtitle">{file ? `${formatBytes(file.size)} · Sẵn sàng xử lý` : "hoặc chọn file từ thiết bị của bạn"}</span>
                <span className="choose-file">{file ? "Chọn tệp khác" : "Chọn video hoặc audio"}</span>
              </label>

              <div className="form-options">
                <label className="check-row">
                  <input type="checkbox" checked={includeVideo} disabled={!file || !isVideoFile(file)} onChange={(event) => setIncludeVideo(event.target.checked)} />
                  <span className="custom-check" aria-hidden="true"><Icon name="check" size={14} /></span>
                  <span className="check-copy"><strong>Ghép âm thanh mới vào video</strong><small>{file && !isVideoFile(file) ? "Chỉ áp dụng cho tệp video" : "Xuất thêm một file MP4 với âm thanh đã làm sạch"}</small></span>
                </label>
                <label className="check-row">
                  <input type="checkbox" checked={includeTranscript} onChange={(event) => setIncludeTranscript(event.target.checked)} />
                  <span className="custom-check" aria-hidden="true"><Icon name="check" size={14} /></span>
                  <span className="check-copy"><strong>Tạo bản chép lời DOCX</strong><small>Whisper chạy cục bộ; lần đầu tải model khoảng vài trăm MB, CPU có thể xử lý lâu hơn video</small></span>
                </label>
              </div>

              <button className="primary-button" type="submit" disabled={!file || busy}>
                {busy && uploadProgress !== null ? <span className="button-spinner" aria-hidden="true" /> : <Icon name="play" size={18} />}
                {busy && uploadProgress !== null ? "Đang tải video lên" : "Bắt đầu làm sạch"}
                {!busy && <span className="button-arrow" aria-hidden="true">→</span>}
              </button>
              <p className="upload-footnote"><Icon name="lock" size={14} /> File được xử lý cục bộ, không tải lên dịch vụ đám mây.</p>
            </form>

            {(uploadProgress !== null || job || restoring) && (
              <section className={`job-card surface${failed ? " is-failed" : ""}${complete ? " is-complete" : ""}`} aria-labelledby="job-heading">
                <div className="job-topline">
                  <div>
                    <span className="step-kicker">{uploadProgress !== null ? "ĐANG TẢI VIDEO" : "BƯỚC 2–3"}</span>
                    <h2 id="job-heading">{uploadProgress !== null ? "Đang gửi video đến máy xử lý" : (activeStatus || (restoring ? "Đang khôi phục job" : "Job của bạn"))}</h2>
                  </div>
                  {job && <span className={`status-badge ${failed ? "badge-error" : complete ? "badge-success" : "badge-working"}`}><span className="status-dot" />{activeStatus}</span>}
                </div>

                {uploadProgress !== null ? (
                  <div className="uploading-state" role="status" aria-live="polite">
                    <div className="progress-copy"><span>Đang tải lên</span><strong>{uploadProgress}%</strong></div>
                    <div className="progress-track"><div className="progress-value" style={{ width: `${uploadProgress}%` }} /></div>
                    <p>Giữ trang này mở đến khi video được gửi xong.</p>
                    <button className="cancel-upload" type="button" onClick={() => uploadRef.current?.abort()}>Hủy tải lên</button>
                  </div>
                ) : job ? (
                  <>
                    <ol className="steps-list" aria-label="Các bước xử lý media">
                      {["Kiểm tra media", "Làm sạch lời nói", ...(job.transcriptOutput ? ["Chép lời thành DOCX"] : []), job.videoOutput ? "Xuất video mới" : "Tạo file âm thanh"].map((label, index) => {
                        const number = index + 1;
                        const isDone = complete || (activeStep > number && !failed);
                        const isCurrent = !complete && !failed && activeStep === number;
                        return (
                          <li className={`${isDone ? "step-done" : ""}${isCurrent ? " step-current" : ""}`} key={label}>
                            <span className="step-indicator">{isDone ? <Icon name="check" size={14} /> : number}</span>
                            <span>{label}</span>
                          </li>
                        );
                      })}
                    </ol>
                    <div className="progress-copy"><span>{job.message || activeStatus}</span><strong>{job.progress}%</strong></div>
                    <div className="progress-track" role="progressbar" aria-label="Tiến độ xử lý" aria-valuemin="0" aria-valuemax="100" aria-valuenow={job.progress}>
                      <div className={`progress-value${failed ? " progress-error" : ""}`} style={{ width: `${Math.max(0, Math.min(100, job.progress))}%` }} />
                    </div>
                    <p className="progress-note">Phần trăm thể hiện các mốc xử lý hiện có; FFmpeg chưa báo tiến độ chi tiết theo từng giây.</p>

                    {connectionNote && <p className="connection-note" role="status" aria-live="polite">{connectionNote}</p>}
                    {failed && <div className="error-callout" role="alert"><Icon name="info" size={18} /><div><strong>Job chưa hoàn tất</strong><span>{job.error || "Hãy xóa job này và thử lại với video khác."}</span></div></div>}

                    {complete && (
                      <div className="results-area" aria-labelledby="results-title">
                        <div className="results-heading"><span className="result-check"><Icon name="check" size={16} /></span><div><h3 id="results-title">Kết quả đã sẵn sàng</h3><p>Tệp vẫn nằm trên thiết bị của bạn.</p></div></div>
                        <div className="result-item">
                          <span className="result-file-icon audio-file"><Icon name="audio" size={20} /></span>
                          <div className="result-meta"><strong>Âm thanh sạch</strong><span>WAV · lời nói đã giảm ồn</span></div>
                          <a className="download-button" href={`/api/jobs/${job.id}/audio`} download aria-label="Tải âm thanh WAV đã làm sạch">Tải WAV <Icon name="arrow" size={15} /></a>
                        </div>
                        <audio className="audio-preview" controls preload="none" src={`/api/jobs/${job.id}/audio`} aria-label="Nghe thử âm thanh đã làm sạch">Trình duyệt không hỗ trợ nghe audio.</audio>
                        {job.videoOutput && <div className="result-item video-result"><span className="result-file-icon video-file"><Icon name="video" size={20} /></span><div className="result-meta"><strong>Video đã ghép âm thanh</strong><span>MP4 · giữ hình ảnh gốc</span></div><a className="download-button" href={`/api/jobs/${job.id}/video`} download aria-label="Tải video đã ghép âm thanh">Tải MP4 <Icon name="arrow" size={15} /></a></div>}
                        {job.transcriptOutput && <div className="result-item video-result"><span className="result-file-icon audio-file"><Icon name="doc" size={20} /></span><div className="result-meta"><strong>Bản chép lời</strong><span>DOCX · sẵn sàng đưa vào NotebookLM</span></div><a className="download-button" href={`/api/jobs/${job.id}/transcript`} download aria-label="Tải bản chép lời DOCX">Tải DOCX <Icon name="arrow" size={15} /></a></div>}
                      </div>
                    )}

                    {FINISHED.has(job.status) && (
                      <div className="job-actions">
                        <button className="quiet-button" type="button" onClick={clearFinishedJob}>Tạo job mới</button>
                        <button className="delete-button" type="button" onClick={deleteJob} disabled={busy}><Icon name="trash" size={16} /> Xóa job và file</button>
                      </div>
                    )}
                  </>
                ) : <p className="restoring-copy">Đang tải trạng thái job đã lưu…</p>}
              </section>
            )}

            {error && <div className="form-error" role="alert" aria-live="assertive"><Icon name="info" size={18} /><span>{error}</span><button type="button" aria-label="Đóng thông báo lỗi" onClick={() => setError("")}><Icon name="close" size={16} /></button></div>}
          </section>

          <aside className="side-column">
            <section className="privacy-card surface" aria-labelledby="privacy-title">
              <span className="privacy-icon"><Icon name="shield" size={22} /></span>
              <div><h2 id="privacy-title">Riêng tư ngay từ đầu</h2><p>Video và âm thanh được xử lý bởi ứng dụng trên máy của bạn. Không cần tài khoản hay dịch vụ đám mây.</p></div>
              <ul className="privacy-list"><li><Icon name="check" size={15} /> File không rời máy chủ local</li><li><Icon name="check" size={15} /> Xóa job và file bất cứ lúc nào</li></ul>
            </section>

            <section className="how-card surface" id="how-it-works" aria-labelledby="how-title">
              <div className="side-heading"><span className="step-kicker">QUY TRÌNH</span><h2 id="how-title">Ba bước đơn giản</h2></div>
              <ol className="how-list">
                  <li><span className="how-number">01</span><div><strong>Tải media lên</strong><p>Chọn video hoặc audio dài tối đa 6 giờ.</p></div></li>
                <li><span className="how-number">02</span><div><strong>Giảm tiếng ồn</strong><p>FFmpeg xử lý audio cục bộ.</p></div></li>
                 <li><span className="how-number">03</span><div><strong>Nghe và tải</strong><p>Nhận WAV sạch, MP4 mới hoặc bản chép lời DOCX.</p></div></li>
              </ol>
            </section>

            <div className="quality-note"><Icon name="info" size={17} /><p>Kết quả tùy thuộc âm thanh đầu vào. Công cụ hiện giảm tiếng ồn nền, chưa tách lời khỏi nhạc hoặc người nói chồng lấn.</p></div>
          </aside>
        </div>

        <footer className="page-footer"><span>VoiceToText · Chạy cục bộ trên thiết bị của bạn</span><span>Không tải video lên đám mây</span></footer>
      </main>
    </div>
  );
}
