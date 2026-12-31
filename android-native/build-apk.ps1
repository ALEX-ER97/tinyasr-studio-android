# Local Windows build helper for TinyASR Studio Native Android APK (arm64-v8a)
# Prerequisites: Rust (stable + aarch64-linux-android), cargo-ndk, Android SDK + NDK 27, CMake 3.22.1, Gradle

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$RepoRoot = Split-Path -Parent $Root
$Prebuilt = "$Root\app\src\main\cpp\prebuilt\arm64-v8a"
$IncDir = "$Root\app\src\main\cpp\include"
$AssetsDir = "$Root\app\src\main\assets\models"

Write-Host "1. Checking build tools..." -ForegroundColor Cyan
foreach ($tool in @("cargo", "git", "gradle")) {
    if (-not (Get-Command $tool -ErrorAction SilentlyContinue)) {
        throw "Missing '$tool'. Install it or use GitHub Actions workflow (.github/workflows/build-android-apk.yml) to build APK in the cloud!"
    }
}
if (-not $env:ANDROID_NDK_HOME) {
    throw "Set ANDROID_NDK_HOME (e.g. C:\Users\YOU\AppData\Local\Android\Sdk\ndk\27.2.12479018)."
}

Write-Host "2. Cloning & compiling official TinyASR C-API (arm64-v8a)..." -ForegroundColor Cyan
$Tmp = "$env:TEMP\tinyasr_native_src"
if (-not (Test-Path $Tmp)) {
    git clone --depth 1 https://github.com/dkaraush/tinyasr.git $Tmp
}
Push-Location $Tmp
rustup target add aarch64-linux-android
cargo ndk -t arm64-v8a --platform 26 build --release --features c-api
Pop-Location

New-Item -ItemType Directory -Force -Path $Prebuilt, $IncDir, $AssetsDir | Out-Null
Copy-Item "$Tmp\target\aarch64-linux-android\release\libtinyasr.a" "$Prebuilt\libtinyasr.a" -Force
Copy-Item "$Tmp\include\tinyasr.h", "$Tmp\include\tinylid.h" $IncDir -Force

Write-Host "3. Copying local Hindi & English model packs into APK assets (.dat avoids AAPT2 .gz bug)..." -ForegroundColor Cyan
foreach ($f in @("hi-mr-ur.tzf.gz", "en-ru-uk.tzf.gz", "silero_vad.onnx.gz", "tinylid.bin.gz", "tinypar.tpar.gz")) {
    $out = ($f -replace '\.gz$', '.dat')
    Copy-Item "$RepoRoot\models\$f" "$AssetsDir\$out" -Force
}

Write-Host "4. Building APK with Gradle..." -ForegroundColor Cyan
Push-Location $Root
gradle assembleDebug
Pop-Location

Write-Host "DONE! APK located at: $Root\app\build\outputs\apk\debug\app-debug.apk" -ForegroundColor Green
