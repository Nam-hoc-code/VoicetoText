# Persist Job State

- Type: feature
- Scope: BE
- Branch: `feature/persist-job-state` (local only; not pushed)
- Slug: `persist-job-state`
- Date: 2026-12-16
- Status: Done

## 1. Requirement

Implement a high-priority remaining project capability so job status and access to completed outputs survive application restarts, while keeping media processing local and preserving the existing REST API.

## 2. Acceptance Criteria

| # | Acceptance Criterion | Status | Notes |
|---|---|---|---|
| 1 | Persist accepted jobs before scheduling | Done | Save and flush metadata before enqueueing work. |
| 2 | Keep job state across restart | Done | H2 file database under configured storage root. Repository round-trip verified; whole-process restart not separately automated. |
| 3 | Fail interrupted jobs safely on startup | Done | Startup recovery marks nonterminal records `FAILED` with an interruption message and cleans partial artifacts. |
| 4 | Keep completed job outputs available | Done | Terminal metadata and output files remain in local storage; result endpoint checks file presence. |
| 5 | Return 404 for missing result files | Done | Service returns `404` without exposing a path or stack trace. |
| 6 | Persist every state transition | Done | Each processing transition is saved and flushed. |
| 7 | Remove metadata and files on delete | Done | Files are removed before deleting the metadata record. |
| 8 | Block deletion while active | Done | Existing `409` behavior retained. |
| 9 | Clean rejected queued jobs | Done | A rejected bounded-queue submission removes the row and files. |
| 10 | Keep persistence local/configurable | Done | Database and job directories derive from `APP_STORAGE_DIR`; media bytes stay out of H2. |

## 3. Implementation Summary

- Added H2 in file mode and a JPA repository for `JobState`.
- Persisted job creation and status transitions; marked interrupted work failed at application startup.
- Preserved the API response shape, made missing output return `404`, and kept delete behavior consistent.
- Updated README and backlog to describe persistence and remaining work.

## 4. File Changes

| Status | File | Description |
|--------|------|-------------|
| Modified | `app/pom.xml` | Added H2 runtime dependency. |
| Added | `app/src/main/java/com/config/PersistenceConfig.java` | Creates storage directory and configures local H2 file database. |
| Added | `app/src/main/java/com/repository/JobRepository.java` | JPA job repository. |
| Modified | `app/src/main/java/com/model/JobState.java` | Mapped job state to the H2 entity. |
| Modified | `app/src/main/java/com/service/JobService.java` | Persistence, recovery, output validation, and coordinated deletion. |
| Modified | `app/src/main/resources/application.properties` | Enables JPA schema management. |
| Added/Modified | `app/src/test/java/com/service/JobPersistenceTests.java`, `app/src/test/java/com/AppApplicationTests.java` | Persistence, recovery, missing output, delete, and context tests. |
| Modified | `README.md`, `BACKLOG.md` | Documented H2 behavior and updated backlog. |

## 5. Review Results

- Verdict: Approve
- Findings: no Critical, High, or Medium findings. Low note: `DriverManagerDataSource` has no connection pool; acceptable for this single-worker local MVP.

## 6. Testing Results

### Unit/Build Tests

- Command: `./mvnw.cmd -q test`
- Result: Passed; 7 tests total, 0 failures, 0 errors, 0 skipped.
- `git diff --check`: passed.

### API Tests

MockMvc verification passed:

| Endpoint | Method | Expected | Actual | Result |
|----------|--------|----------|--------|--------|
| `/api/jobs/{id}` | GET | Persisted state and progress, `200` | `200`, expected JSON fields | Pass |
| `/api/jobs/{id}` | DELETE | Active job returns `409` | `409` | Pass |
| `/api/jobs/{id}/audio` | GET | Missing result returns `404` | `404` | Pass |
| `/api/jobs/{id}` | DELETE | Terminal job deletes row and returns `204` | `204`, row removed | Pass |

## 7. Open Issues / Follow-ups

- The tests reload data from H2 and exercise recovery logic but do not automate stopping and relaunching a full application process.
- Jobs are marked failed after restart; resuming from checkpoints remains a separate backlog item.
- API authentication and ownership checks remain outstanding. Keep the service local until those are implemented.
