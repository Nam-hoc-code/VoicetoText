package com.model;

import java.time.Instant;
import java.util.UUID;

public record JobInfo(UUID id, JobStatus status, int progress, String message,
                      String error, Instant createdAt, Instant updatedAt,
                      boolean videoOutput, boolean transcriptOutput) {}
