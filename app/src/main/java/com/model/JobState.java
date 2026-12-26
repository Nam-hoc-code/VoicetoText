package com.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "processing_jobs")
public class JobState {
    @Id
    public UUID id;
    @Column(nullable = false, updatable = false)
    public Instant createdAt;
    @Column(nullable = false)
    public boolean videoOutput;
    @Column(nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    public boolean transcriptOutput;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 24)
    public JobStatus status;
    @Column(nullable = false)
    public int progress;
    @Column(nullable = false, length = 512)
    public String message;
    @Column(length = 2000)
    public String error;
    @Column(nullable = false)
    public Instant updatedAt;

    protected JobState() { }

    public JobState(UUID id, boolean videoOutput) {
        this(id, videoOutput, false);
    }

    public JobState(UUID id, boolean videoOutput, boolean transcriptOutput) {
        this.id = id;
        this.videoOutput = videoOutput;
        this.transcriptOutput = transcriptOutput;
        this.status = JobStatus.QUEUED;
        this.progress = 0;
        this.message = "Job đã được xếp hàng";
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }
    public synchronized void update(JobStatus status, int progress, String message) {
        this.status = status; this.progress = progress; this.message = message; this.updatedAt = Instant.now();
    }
    public synchronized void fail(String error) {
        this.status = JobStatus.FAILED; this.error = error; this.message = "Xử lý thất bại"; this.updatedAt = Instant.now();
    }
    public JobInfo snapshot() { return new JobInfo(id, status, progress, message, error, createdAt, updatedAt, videoOutput, transcriptOutput); }
}
