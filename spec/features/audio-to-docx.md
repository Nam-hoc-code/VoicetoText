# Audio to DOCX transcript

## Status

Proposal only. The request field, status additions, and endpoint below do not exist in the current API.

## User flow

The current React upload flow selects a video and submits it to `POST /api/jobs`. Add one opt-in checkbox named **Tạo bản chép lời DOCX** (Create DOCX transcript). This option is distinct from the existing **Ghép âm thanh mới vào video** checkbox (`includeVideo`). Keep the existing cleaned-WAV output in the current workflow; the transcript option requests an additional document output. Accept both videos with audio and audio-only media for transcript/clean-audio jobs.

Expand the picker to accept video plus common audio formats (`audio/*`, `.mp3`, `.wav`, `.m4a`, `.aac`, `.flac`, `.ogg`, `.opus`, `.wma`). For transcript/clean-audio jobs, validate that the input has an audio stream. The optional MP4 output is only available for inputs with a video stream.

When the option is selected, show the existing job card and poll `GET /api/jobs/{id}`. Reuse its `progress`, `message`, `status`, `error`, `createdAt`, `updatedAt`, `videoOutput`, and `id` values. Add a visible transcription stage label to the status map. Only show a DOCX download action after `status === COMPLETED` and a successful server response.

## Current API contract

`POST /api/jobs` accepts multipart field `file` and optional boolean `includeVideo` (default `false`), and returns the existing `JobInfo` JSON. `GET /api/jobs/{id}` returns that same job status shape. `GET /api/jobs/{id}/audio` downloads `speech-clean.wav`; `GET /api/jobs/{id}/video` downloads `cleaned-video.mp4` when `videoOutput` is true. `DELETE /api/jobs/{id}` removes a terminal job and its files.

Current statuses are `QUEUED`, `VALIDATING`, `EXTRACTING`, `CLEANING`, `MUXING`, `COMPLETED`, and `FAILED`. Existing `JobInfo` fields are `id`, `status`, `progress`, `message`, `error`, `createdAt`, `updatedAt`, and `videoOutput`. Do not assume transcript metadata already exists.

## Proposed compatible API additions

- Add optional multipart boolean `includeTranscript` to `POST /api/jobs`, default `false`; existing clients that omit it keep current behavior.
- Add status `TRANSCRIBING` (or a clearly documented equivalent) to represent local speech recognition. Keep the existing terminal statuses.
- Add `GET /api/jobs/{id}/transcript` as a proposal for a DOCX attachment (`application/vnd.openxmlformats-officedocument.wordprocessingml.document`) named from the job or source media. Return `404` when the job did not request a transcript or no transcript file exists, and `409` while processing is incomplete, matching the current result endpoint conventions.
- Preserve the current `JobInfo` fields. `videoOutput` continues to mean only “a cleaned MP4 was requested”; it must not be repurposed for transcript availability. If the UI needs to know the requested transcript flag after a reload, propose a separate explicit `transcriptOutput` field in `JobInfo` rather than infer it from `message` or file availability.

## UI mapping

| UI element | Current contract | Proposed behavior |
|---|---|---|
| File picker | Video files only | Accept video with audio and common audio-only media |
| Transcript checkbox | No current field | Submit proposed `includeTranscript=true` |
| MP4 checkbox | `includeVideo` | Preserve unchanged |
| Job status/progress | `JobInfo.status`, `progress`, `message` | Add transcription-stage copy using `TRANSCRIBING` |
| Failure message | `JobInfo.error` | Show safe server error text and keep existing retry/new-job actions |
| DOCX link | No current endpoint | Show after completion; target proposed `/api/jobs/{id}/transcript` |
| WAV/MP4 links | Existing `/audio`, optional `/video` | Preserve unchanged |

## Local model messaging

The checkbox/help text must say transcription runs locally. Explain that first use may download a large model and that CPU processing can take longer than the recording. Surface model download/loading separately from media processing if implementation distinguishes those states. Do not claim a fixed duration or transcription accuracy.

## Non-goals

- Uploading transcripts or audio to NotebookLM automatically.
- Cloud speech recognition, translation, summaries, speaker diarization, and transcript editing.
- Changing the meaning of current WAV or MP4 results.
