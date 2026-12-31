# TinyASR Studio (हिन्दी + English)

On-device, offline speech recognition powered by **TelegramMessenger/TinyASR** (WebAssembly SIMD + Multi-threading) with a **Liquid Glassmorphism** web GUI.

## Installed Language Packs (ONLY Hindi & English)
- `models/hi-mr-ur.tzf.gz` — Hindi (`hi` with inline English, `hi-Deva` pure Devanagari)
- `models/en-ru-uk.tzf.gz` — English (`en`)
- `models/silero_vad.onnx.gz` — Silero Voice Activity Detection
- `models/tinylid.bin.gz` — Spoken Language Auto-Detection (`hi` / `en`)
- `models/tinypar.tpar.gz` — Automatic paragraph & line-break segmentation

## How to Run
- **Start:** Double-click **`run.bat`** (starts server cleanly in background, saves PID, avoids duplicates, opens browser). Or use `start.bat` / `python server.py`.
- **Stop / Kill:** Double-click **`stopkill.bat`** (stops saved PID, port `8765` listener, and any stray `server.py` process).
Then open `http://127.0.0.1:8765/` in Chrome / Edge / Brave.

> `server.py` automatically sends `Cross-Origin-Opener-Policy: same-origin` and `Cross-Origin-Embedder-Policy: require-corp` headers so `SharedArrayBuffer` works for multi-threaded WASM inference, and provides an optional local `ffmpeg` fallback (`/api/convert`) for formats like `.opus`, `.ogg`, `.mkv`, `.flac`, `.wma`.

## Features Included
- **Live Microphone Dictation** with real-time waveform, VAD glow, streaming partial text, and End-of-Turn (EOU) probability
- **File & Video Studio** with drag-and-drop, clickable word-level playback sync, and automatic ffmpeg fallback
- **Batch Queue** for transcribing multiple audio/video files sequentially with bulk export
- **Auto Language Detection (`tinylid`)** between Hindi and English with live confidence meter
- **Context Biasing** (`title`, `description`, `caption`, bias `score`) for names, brands, and technical vocabulary
- **Beam Width Control** (`1` Greedy fastest / `2` / `4` Default / `8`), **Thread Count**, **Low-CPU Mode**, **Relaxed SIMD**, and **Paragraph Splitting (`tinypar`)**
- **Transcript Search, Inline Edit, Paragraph/Segments View, Timestamp Toggle**
- **Exports:** Copy, `.TXT`, `.SRT`, `.VTT`, `.JSON`, and **Save Recording `.WAV`**
- **History Drawer** (persisted in `localStorage`)
- **Liquid Glassmorphism Customization:** Dark/Light glass, 5 Aurora color themes, blur & opacity sliders, animated background orbs, font size, keyboard shortcuts (`Space` record/stop, `Ctrl+K` search, `Ctrl+S` export, `Ctrl+,` settings)
