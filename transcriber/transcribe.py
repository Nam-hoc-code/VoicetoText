import argparse
import math
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

from docx import Document
from faster_whisper import WhisperModel


CHUNK_SECONDS = 300


def emit(value):
    print(value, flush=True)


def probe_duration(source, ffprobe):
    result = subprocess.run(
        [ffprobe, "-v", "error", "-show_entries", "format=duration", "-of", "default=noprint_wrappers=1:nokey=1", str(source)],
        check=True,
        capture_output=True,
        text=True,
    )
    duration = float(result.stdout.strip())
    if not math.isfinite(duration) or duration <= 0:
        raise RuntimeError("Could not read a valid audio duration")
    return duration


def format_time(seconds):
    value = max(0, int(seconds))
    hours, remainder = divmod(value, 3600)
    minutes, seconds = divmod(remainder, 60)
    return f"{hours:02}:{minutes:02}:{seconds:02}"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("input")
    parser.add_argument("output")
    parser.add_argument("--model", default="small")
    parser.add_argument("--cache-dir", required=True)
    parser.add_argument("--ffmpeg", default="ffmpeg")
    parser.add_argument("--ffprobe", default="ffprobe")
    parser.add_argument("--temp-dir", required=True)
    args = parser.parse_args()
    source = Path(args.input)
    target = Path(args.output)
    duration = probe_duration(source, args.ffprobe)
    chunk_count = math.ceil(duration / CHUNK_SECONDS)

    emit("MODEL_LOADING")
    model = WhisperModel(args.model, device="cpu", compute_type="int8", download_root=args.cache_dir)
    emit("MODEL_READY")
    document = Document()
    document.add_heading("Transcript", level=1)
    document.add_paragraph(f"Source file: {source.name}")
    recognized = False
    detected_language = None

    temporary_root = Path(args.temp_dir)
    temporary_root.mkdir(parents=True, exist_ok=True)
    try:
        with tempfile.TemporaryDirectory(prefix="transcribe-", dir=temporary_root) as temp_dir:
            temp = Path(temp_dir)
            for index in range(chunk_count):
                offset = index * CHUNK_SECONDS
                chunk = temp / f"chunk-{index:06d}.wav"
                command = [
                    args.ffmpeg, "-nostdin", "-v", "error", "-ss", str(offset), "-i", str(source),
                    "-t", str(CHUNK_SECONDS), "-vn", "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", "-y", str(chunk),
                ]
                subprocess.run(command, check=True, capture_output=True)
                if not chunk.is_file() or chunk.stat().st_size <= 44:
                    raise RuntimeError("Could not read a valid audio duration")

                segments, info = model.transcribe(
                    str(chunk), beam_size=5, vad_filter=True, language=detected_language
                )
                if detected_language is None:
                    detected_language = info.language
                for segment in segments:
                    text = segment.text.strip()
                    if text:
                        recognized = True
                        timestamp = format_time(offset + segment.start)
                        document.add_paragraph(f"Source file: {source.name}")
                emit(f"PROGRESS {index + 1}/{chunk_count}")
    finally:
        shutil.rmtree(temporary_root, ignore_errors=True)

    if not recognized:
        document.add_paragraph("No speech was recognized in this file.")
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary_target = target.with_suffix(".tmp.docx")
    try:
        document.save(temporary_target)
        temporary_target.replace(target)
    finally:
        temporary_target.unlink(missing_ok=True)
    emit("DONE")


if __name__ == "__main__":
    try:
        main()
    except Exception:
        print("ERROR: Could not load the model or create the DOCX transcript.", file=sys.stderr, flush=True)
        sys.exit(1)
