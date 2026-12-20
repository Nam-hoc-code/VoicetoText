package com.service;

import com.model.JobInfo;
import com.model.JobState;
import com.model.JobStatus;
import com.repository.JobRepository;

import jakarta.annotation.PreDestroy;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.context.event.EventListener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Service
public class JobService {
    private static final Pattern SAFE_ID = Pattern.compile("^[0-9a-fA-F-]{36}$");
    private final JobRepository jobs;
    private final Path storage;
    private final long maxDuration;
    private final String ffmpeg;
    private final String ffprobe;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(2),
            r -> { Thread t = new Thread(r, "media-job-worker"); t.setDaemon(true); return t; });

    public JobService(JobRepository jobs,
                      @Value("${app.storage-dir}") String storageDir,
                      @Value("${app.max-duration-seconds}") long maxDuration,
                      @Value("${app.ffmpeg}") String ffmpeg,
                      @Value("${app.ffprobe}") String ffprobe) throws IOException {
        this.jobs = jobs;
        this.storage = Path.of(storageDir).toAbsolutePath().normalize();
        this.maxDuration = maxDuration;
        this.ffmpeg = ffmpeg;
        this.ffprobe = ffprobe;
        Files.createDirectories(storage);
    }

    public JobInfo create(MultipartFile upload, boolean includeVideo) {
        if (upload == null || upload.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chưa chọn video");
        UUID id = UUID.randomUUID();
        Path dir = directory(id);
        boolean persisted = false;
        try {
            Files.createDirectories(dir);
            Path input = dir.resolve("source.media");
            upload.transferTo(input);
            JobState job = new JobState(id, includeVideo);
            jobs.saveAndFlush(job);
            persisted = true;
            executor.execute(() -> process(id, input, dir));
            return job.snapshot();
        } catch (RejectedExecutionException e) {
            if (persisted) jobs.deleteById(id);
            deleteTree(dir);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Hàng đợi xử lý đã đầy");
        } catch (IOException e) {
            if (persisted) jobs.deleteById(id);
            deleteTree(dir);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu video", e);
        } catch (RuntimeException e) {
            if (persisted) jobs.deleteById(id);
            deleteTree(dir);
            throw e;
        }
    }

    public JobInfo get(UUID id) { return requireJob(id).snapshot(); }

    public Path result(UUID id, String kind) {
        JobState job = requireJob(id);
        if (job.status != JobStatus.COMPLETED) throw new ResponseStatusException(HttpStatus.CONFLICT, "Kết quả chưa sẵn sàng");
        Path result;
        if (kind.equals("audio")) result = directory(id).resolve("speech-clean.wav");
        else if (kind.equals("video") && job.videoOutput) result = directory(id).resolve("cleaned-video.mp4");
        else throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không có kết quả loại này");
        if (!Files.isRegularFile(result)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy file kết quả");
        return result;
    }

    public void delete(UUID id) {
        JobState job = requireJob(id);
        if (job.status != JobStatus.COMPLETED && job.status != JobStatus.FAILED)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể xóa job đã kết thúc");
        if (!deleteTree(directory(id)))
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể xóa file của job");
        jobs.delete(job);
    }

    private void process(UUID jobId, Path input, Path dir) {
        try {
            transition(jobId, JobStatus.VALIDATING, 5, "Đang xác minh video và audio stream", null);
            String probe = run(List.of(ffprobe, "-v", "error", "-show_entries", "format=duration:stream=codec_type", "-of", "default=noprint_wrappers=1", input.toString()), dir);
            if (!probe.contains("codec_type=audio")) throw new IOException("Video không có audio stream");
            double duration = parseDuration(probe);
            if (duration <= 0 || duration > maxDuration) throw new IOException("Thời lượng video vượt giới hạn (tối đa " + maxDuration + " giây)");

            Path audio = dir.resolve("speech-clean.wav");
            transition(jobId, JobStatus.EXTRACTING, 15, "Đang trích xuất audio", null);
            run(List.of(ffmpeg, "-nostdin", "-y", "-v", "error", "-i", input.toString(), "-vn", "-ac", "1", "-ar", "48000", "-c:a", "pcm_s16le", dir.resolve("source.wav").toString()), dir);

            transition(jobId, JobStatus.CLEANING, 35, "Đang khử ồn cục bộ bằng FFmpeg", null);
            run(List.of(ffmpeg, "-nostdin", "-y", "-v", "error", "-i", dir.resolve("source.wav").toString(), "-af", "afftdn=nf=-25", "-c:a", "pcm_s16le", audio.toString()), dir);
            Files.deleteIfExists(dir.resolve("source.wav"));

            if (requireJob(jobId).videoOutput) {
                transition(jobId, JobStatus.MUXING, 80, "Đang ghép audio sạch vào video", null);
                run(List.of(ffmpeg, "-nostdin", "-y", "-v", "error", "-i", input.toString(), "-i", audio.toString(), "-map", "0:v?", "-map", "1:a:0", "-c:v", "copy", "-c:a", "aac", "-shortest", "-movflags", "+faststart", dir.resolve("cleaned-video.mp4").toString()), dir);
            }
            Files.deleteIfExists(input);
            transition(jobId, JobStatus.COMPLETED, 100, "Hoàn tất", null);
        } catch (Exception e) {
            try { transition(jobId, JobStatus.FAILED, requireJob(jobId).progress, "Xử lý thất bại", safeMessage(e)); }
            catch (RuntimeException ignored) { }
            try { Files.deleteIfExists(dir.resolve("source.wav")); } catch (IOException ignored) { }
            try { Files.deleteIfExists(dir.resolve("speech-clean.wav")); } catch (IOException ignored) { }
            try { Files.deleteIfExists(dir.resolve("cleaned-video.mp4")); } catch (IOException ignored) { }
            try { Files.deleteIfExists(input); } catch (IOException ignored) { }
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedJobs() {
        for (JobState job : jobs.findAll()) {
            if (job.status != JobStatus.COMPLETED && job.status != JobStatus.FAILED) {
                job.fail("Ứng dụng đã khởi động lại khi job đang xử lý");
                jobs.saveAndFlush(job);
                cleanupInterruptedFiles(directory(job.id));
            }
        }
    }

    private void cleanupInterruptedFiles(Path dir) {
        for (String name : List.of("source.media", "source.wav", "speech-clean.wav", "cleaned-video.mp4", "process-output.tmp")) {
            try { Files.deleteIfExists(dir.resolve(name)); }
            catch (IOException ignored) { }
        }
    }

    @PreDestroy
    public void stopWorker() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private JobState transition(UUID jobId, JobStatus status, int progress, String message, String error) {
        JobState job = requireJob(jobId);
        job.update(status, progress, message);
        if (error != null) job.fail(error);
        return jobs.saveAndFlush(job);
    }

    private String run(List<String> command, Path dir) throws IOException, InterruptedException {
        Path processLog = dir.resolve("process-output.tmp");
        Process process = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true).redirectOutput(processLog.toFile()).start();
        if (!process.waitFor(12, TimeUnit.HOURS)) { process.destroyForcibly(); throw new IOException("Tác vụ FFmpeg vượt quá thời gian cho phép"); }
        byte[] captured;
        try (var log = Files.exists(processLog) ? Files.newInputStream(processLog) : java.io.InputStream.nullInputStream()) {
            captured = log.readNBytes(8192);
        }
        Files.deleteIfExists(processLog);
        String output = new String(captured, 0, Math.min(captured.length, 8192), java.nio.charset.StandardCharsets.UTF_8);
        if (process.exitValue() != 0) throw new IOException("FFmpeg/ffprobe không xử lý được file (mã lỗi " + process.exitValue() + ")");
        return output;
    }

    private double parseDuration(String probe) throws IOException {
        for (String line : probe.split("\\R")) if (line.startsWith("duration=")) {
            try { return Double.parseDouble(line.substring("duration=".length())); }
            catch (NumberFormatException e) { throw new IOException("Không đọc được thời lượng video"); }
        }
        throw new IOException("Không đọc được thời lượng video");
    }
    private String safeMessage(Exception e) {
        String value = e.getMessage();
        if (value == null || value.isBlank()) return "Lỗi xử lý không xác định";
        return value.length() > 500 ? value.substring(0, 500) : value;
    }
    private JobState requireJob(UUID id) {
        return jobs.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy job"));
    }
    private Path directory(UUID id) {
        if (!SAFE_ID.matcher(id.toString()).matches()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Job ID không hợp lệ");
        return storage.resolve(id.toString()).normalize();
    }
    private boolean deleteTree(Path root) {
        if (!root.normalize().startsWith(storage)) return false;
        if (!Files.exists(root)) return true;
        try (var paths = Files.walk(root)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }
}
