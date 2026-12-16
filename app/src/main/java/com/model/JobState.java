package com.model;

import java.time.Instant;
import java.util.UUID;

public final class JobState {
    public final UUID id;
    public final Instant createdAt = Instant.now();
    public final boolean videoOutput;
    public volatile JobStatus status = JobStatus.QUEUED;
    public volatile int progress;
    public volatile String message = "Job đã được xếp hàng";
    public volatile String error;
    public volatile Instant updatedAt = createdAt;

    public JobState(UUID id, boolean videoOutput) { this.id = id; this.videoOutput = videoOutput; }
    public synchronized void update(JobStatus status, int progress, String message) {
        this.status = status; this.progress = progress; this.message = message; this.updatedAt = Instant.now();
    }
    public synchronized void fail(String error) {
        this.status = JobStatus.FAILED; this.error = error; this.message = "Xử lý thất bại"; this.updatedAt = Instant.now();
    }
    public JobInfo snapshot() { return new JobInfo(id, status, progress, message, error, createdAt, updatedAt, videoOutput); }
}
