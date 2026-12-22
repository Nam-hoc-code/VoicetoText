# Acceptance Criteria: Audio to DOCX

## Scope

- Add local speech transcription for uploaded media alongside the existing audio-cleaning workflow.
- Produce a downloadable `.docx` transcript suitable for importing into NotebookLM.
- Keep uploaded audio and generated transcript on the local application host. Do not add a cloud transcription service.
- Surface transcription status and failures through the existing job API and React job view.

## Non-goals

- Guarantee a specific word error rate or diarization quality.
- Resume transcription after application restart.
- Translate or summarize the transcript.
- Upload the transcript to NotebookLM automatically.

## Acceptance criteria

1. **Choose transcription output** — Given a valid supported video or audio file, when the user submits it with transcript output enabled, then the job runs local speech recognition and retains the existing cleaned-audio option.
2. **Validate media** — Given a file with no audio stream, an unsupported/corrupt input, or a duration above the configured maximum, when processing starts, then the job fails with a safe, readable error and removes partial transcript artifacts.
3. **Show progress** — Given transcription is queued or running, when the client polls the existing job endpoint, then it receives persisted status/progress and a message that identifies transcription as the current stage.
4. **Download DOCX** — Given a transcript job completes, when the user requests its document result, then the API returns a valid `.docx` attachment with the transcript text and a useful filename.
5. **Keep existing behavior** — Given transcript output is not selected, when a user submits media, then current cleaned WAV and optional MP4 behavior remains available and API compatibility is preserved.
6. **Handle long recordings** — Given a media file at or under the configured six-hour maximum and upload limit, when transcription completes, then transcript generation uses bounded-memory processing/chunking and does not require loading the full audio or transcript into memory at once.
7. **Handle empty speech** — Given a valid audio stream with no recognizable speech, when transcription completes, then the user receives a valid document that clearly reports no speech was recognized, rather than a broken download.
8. **Recover interrupted jobs** — Given the application restarts while transcription is active, when startup recovery runs, then the job is marked failed and partial transcript files are removed, consistent with existing job recovery behavior.
9. **Delete outputs** — Given a completed or failed job, when the user deletes it, then its transcript and associated media artifacts are removed along with persisted job metadata.
10. **Explain local model setup** — Given transcription requires a local model, when the user first enables transcription or starts a job without the model available, then the UI explains model download size, first-run setup, CPU processing time, and current download/initialization state before presenting actionable failure.

## Edge cases and risks

- Local model binaries and weights can substantially increase Docker image or first-run download size; pin model identity and document storage location.
- CPU-only transcription of recordings near six hours may take many hours. Expose stage-level status and avoid claiming precise completion time.
- Supported input languages and language selection need explicit product behavior; MVP should state the model's supported language behavior rather than imply universal accuracy.
- Multipart upload and model initialization need independent error handling; model initialization must not turn every request into an opaque server error.
- The `.docx` writer must escape user-derived transcript text safely and close/clean temporary files on failure.

## Implementation order

1. Define transcript job option/status/result contract, keeping old upload requests compatible.
2. Add local model/runtime configuration and media-to-transcription adapter with bounded chunking.
3. Persist transcription artifacts/status and add DOCX generation/download endpoint.
4. Add backend tests for success, invalid media, no-speech result, failure cleanup, restart recovery, and delete behavior.
5. Add UI opt-in, stage/progress text, model setup messaging, and DOCX download.
6. Document model download/storage, runtime requirements, and Docker behavior; build and verify the container.
