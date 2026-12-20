# Acceptance Criteria: Persist Job State

## Scope

Persist job metadata locally so job status and output access survive an application restart. Keep media files in the existing per-job storage directory. Use a local embedded database (H2 file mode) unless project constraints require another store. This feature does not add multi-user ownership or distributed workers.

## Acceptance Criteria

1. **New jobs persist before processing**  
   Given a valid uploaded video and available queue capacity, when the API accepts the job, then it stores the job record before returning the job ID and schedules processing.

2. **Status survives restart**  
   Given a job was accepted and the application shuts down, when the application restarts against the same configured storage/database, then `GET /api/jobs/{id}` returns its persisted state and timestamps.

3. **Interrupted active jobs recover safely**  
   Given a persisted job was in a non-terminal state when the process stopped, when the application starts, then it marks that job `FAILED` with a restart/interruption explanation unless resumable checkpoints are implemented, and does not claim processing is still active.

4. **Terminal jobs remain usable after restart**  
   Given a job completed and its output file still exists, when the application restarts, then the status endpoint still reports `COMPLETED` and the applicable audio/video download remains available.

5. **Missing output is handled consistently**  
   Given a persisted completed job but a required result file is missing, when a client requests that result, then the API returns `404` and does not expose a filesystem path or stack trace.

6. **State transitions persist**  
   Given a job progresses through validation, extraction, cleanup, muxing, completion, or failure, when each state transition occurs, then its status, progress, message, error (when failed), and `updatedAt` are persisted.

7. **Deletion removes metadata and files**  
   Given a terminal job, when `DELETE /api/jobs/{id}` succeeds, then its database row and per-job files are removed; a subsequent status request returns `404`.

8. **Active-job deletion remains blocked**  
   Given a job is queued or processing, when a client tries to delete it, then the API returns `409` and leaves its metadata and files intact.

9. **Queue rejection leaves no orphan job**  
   Given the bounded processing queue is full, when a new job is submitted, then the API returns `503` and removes any partially written metadata/files for that rejected request.

10. **Local storage remains configurable**  
    Given `APP_STORAGE_DIR` is configured, when the application starts, then the database and job artifacts are stored under the configured local storage root; no media or metadata is sent to a cloud service.

## API Contract

No endpoint or response shape change is required. Preserve:

- `POST /api/jobs` multipart `file`, optional `includeVideo`; returns `JobInfo`.
- `GET /api/jobs/{id}` returns the existing `JobInfo` fields.
- `GET /api/jobs/{id}/audio` and `/video` return files only when the job is completed and the file exists.
- `DELETE /api/jobs/{id}` returns `204` on successful deletion, `409` while active, and `404` when unknown.

## Non-goals

- Resume FFmpeg/model work from checkpoints after restart.
- Multi-instance or distributed job execution.
- Authentication, ownership, and access-control changes.
- Changing audio cleanup quality or model selection.

## Risks and Implementation Order

1. Add embedded persistent storage/configuration and a job entity/repository.
2. Persist creation and each state transition; ensure transaction boundaries do not hold across long FFmpeg processes.
3. Reconcile non-terminal jobs on startup as failed/interrupted.
4. Verify download/delete behavior with persisted state and missing files.
5. Add focused service/repository and API tests, then run the Maven test/build workflow.

The key risk is inconsistency between a database record and filesystem artifacts during abrupt shutdown or delete. Handle startup reconciliation and file checks explicitly; do not store media bytes in the database.
