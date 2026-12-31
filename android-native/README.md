# TinyASR Studio — Native Android App (Kotlin + Rust C-API / NDK)

100% **offline**, **zero-INTERNET-permission** native Android app (`arm64-v8a`) with **Liquid Glassmorphism + Silk Wave Compose UI** and bundled **Hindi (`hi`, `hi-Deva`) & English (`en`)** model packs only (~68.5 MiB).

## Project Structure
- `app/src/main/cpp/tinyasr_jni.cpp` — Complete JNI bridge to official `tinyasr.h` & `tinylid.h`
- `app/src/main/cpp/CMakeLists.txt` — Links `libtinyasr.a` + Android NDK libraries
- `app/src/main/java/com/tinyasr/studio/TinyAsrEngine.kt` — Kotlin wrapper + one-time streaming asset unpacker
- `app/src/main/java/com/tinyasr/studio/AudioHelper.kt` — Live 16 kHz `AudioRecord` + `MediaExtractor`/`MediaCodec` decoder
- `app/src/main/java/com/tinyasr/studio/ExportHelper.kt` — `.TXT`, `.SRT`, `.VTT`, `.LRC`, `.MD` exporters + filler cleaner
- `app/src/main/java/com/tinyasr/studio/ui/` — Liquid Glass Dark (Black) & Light (White) Compose UI with silk wireframe wave mesh

## How to Build the `.APK`

### Method 1: Cloud Build via GitHub Actions (Recommended — No 10 GB SDK Needed!)
1. Push this folder to a GitHub repository.
2. Go to **Actions → Build TinyASR Studio Native Android APK → Run workflow**.
3. Wait ~5–8 minutes for GitHub to compile `libtinyasr.a` (ARM64 NEON/dotprod), bundle HI & EN models, and build `app-debug.apk`.
4. Download the **`TinyASR-Studio-HI-EN-arm64-apk`** artifact and install it on your phone!

### Method 2: Local Build on Windows
Install Rust (`stable` + `aarch64-linux-android`), `cargo-ndk`, Android Studio SDK (`platform 35`, `NDK 27.2.12479018`, `CMake 3.22.1`), and Gradle, then run:
```powershell
.\build-apk.ps1
```
Output APK: `app\build\outputs\apk\debug\app-debug.apk`
Install via your existing `adb.exe`:
```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
