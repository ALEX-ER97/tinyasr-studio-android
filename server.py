#!/usr/bin/env python3
"""
Local zero-dependency HTTP server for TinyASR Studio (Hindi & English).
- Serves web/ and models/ with COOP/COEP headers so SharedArrayBuffer works
  for multi-threaded WebAssembly SIMD inference.
- Streams Range requests properly for audio/video playback seeking.
- Exposes /api/info with exact downloaded model pack sizes & ffmpeg status.
- Exposes /api/convert to transparently convert non-browser audio/video files
  (e.g., .ogg, .opus, .mkv, .flac, .wma, .amr) to 16 kHz mono WAV via ffmpeg.
"""

from __future__ import annotations

import gzip
import io
import json
import mimetypes
import os
import re
import shutil
import socket
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
import webbrowser
import zipfile
from datetime import datetime
from http import HTTPStatus
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote, urlparse

ROOT = Path(__file__).resolve().parent
WEB_DIR = ROOT / "web"
MODELS_DIR = ROOT / "models"
DEFAULT_PORT = 8765

mimetypes.add_type("application/wasm", ".wasm")
mimetypes.add_type("application/javascript", ".js")
mimetypes.add_type("text/css", ".css")
mimetypes.add_type("application/gzip", ".gz")
mimetypes.add_type("application/octet-stream", ".tzf")
mimetypes.add_type("application/octet-stream", ".tpar")
mimetypes.add_type("application/octet-stream", ".onnx")

def _find_ffmpeg() -> str | None:
    local_win = ROOT / "tools" / "ffmpeg" / "ffmpeg.exe"
    if local_win.is_file():
        return str(local_win)
    local_unix = ROOT / "tools" / "ffmpeg" / "ffmpeg"
    if local_unix.is_file():
        return str(local_unix)
    return shutil.which("ffmpeg")


FFMPEG_PATH = _find_ffmpeg()
SYNC_INBOX: list[dict] = []  # In-memory local Wi-Fi transcript sync inbox


def _get_lan_ip() -> str:
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


class TinyASRHandler(SimpleHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def end_headers(self) -> None:
        # Required for SharedArrayBuffer (multi-threaded TinyASR WASM)
        self.send_header("Cross-Origin-Opener-Policy", "same-origin")
        self.send_header("Cross-Origin-Embedder-Policy", "require-corp")
        self.send_header("Cross-Origin-Resource-Policy", "same-origin")
        self.send_header("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
        self.send_header("Pragma", "no-cache")
        self.send_header("Expires", "0")
        super().end_headers()

    def _web_versions(self) -> dict:
        def mt(name: str) -> str:
            p = WEB_DIR / name
            return str(p.stat().st_mtime_ns) if p.is_file() else "0"
        css_v, js_v, smart_v, html_v = mt("styles.css"), mt("app.js"), mt("smart.js"), mt("index.html")
        return {"css": css_v, "js": js_v, "smart": smart_v, "html": html_v, "all": f"{html_v}-{css_v}-{js_v}-{smart_v}"}

    def log_message(self, format: str, *args) -> None:
        sys.stdout.write(f"[TinyASR] {self.address_string()} - {format % args}\n")
        sys.stdout.flush()

    def _send_json(self, payload: dict, status: int = 200) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _resolve_file(self, url_path: str) -> Path | None:
        clean = unquote(urlparse(url_path).path)
        if clean == "/":
            target = WEB_DIR / "index.html"
        elif clean.startswith("/models/"):
            rel = clean[len("/models/"):]
            target = (MODELS_DIR / rel).resolve()
            if MODELS_DIR.resolve() not in target.parents and target != MODELS_DIR.resolve():
                return None
        else:
            rel = clean.lstrip("/")
            target = (WEB_DIR / rel).resolve()
            if WEB_DIR.resolve() not in target.parents and target != WEB_DIR.resolve():
                return None
        if target.is_file():
            return target
        return None

    def do_GET(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path == "/api/version":
            self._send_json({"ok": True, **self._web_versions()})
            return

        if parsed.path == "/api/lan-info":
            ip = _get_lan_ip()
            port = self.server.server_address[1]
            bind_host = self.server.server_address[0]
            self._send_json({
                "ok": True,
                "ip": ip,
                "port": port,
                "lanUrl": f"http://{ip}:{port}/",
                "lanEnabled": bind_host == "0.0.0.0",
                "syncCount": len(SYNC_INBOX),
            })
            return

        if parsed.path == "/api/sync-inbox":
            self._send_json({"ok": True, "items": list(reversed(SYNC_INBOX[-30:]))})
            return

        if parsed.path == "/api/ollama":
            try:
                req = urllib.request.Request("http://127.0.0.1:11434/api/tags", method="GET")
                with urllib.request.urlopen(req, timeout=2.5) as resp:
                    data = json.loads(resp.read().decode("utf-8"))
                models = [m.get("name", "") for m in data.get("models", []) if m.get("name")]
                self._send_json({"ok": True, "running": True, "models": models})
            except Exception:
                self._send_json({"ok": True, "running": False, "models": []})
            return

        if parsed.path == "/api/info":
            models = []
            total_bytes = 0
            if MODELS_DIR.is_dir():
                for p in sorted(MODELS_DIR.iterdir()):
                    if p.is_file():
                        size = p.stat().st_size
                        total_bytes += size
                        models.append({
                            "name": p.name,
                            "bytes": size,
                            "mib": round(size / (1024 * 1024), 2),
                        })
            wasm_files = []
            if WEB_DIR.is_dir():
                for p in sorted(WEB_DIR.glob("*.wasm")):
                    wasm_files.append({
                        "name": p.name,
                        "bytes": p.stat().st_size,
                        "mib": round(p.stat().st_size / (1024 * 1024), 2),
                    })
            self._send_json({
                "ok": True,
                "version": "1.0.0",
                "packs": ["hi", "en"],
                "models": models,
                "totalModelMiB": round(total_bytes / (1024 * 1024), 2),
                "wasm": wasm_files,
                "ffmpeg": bool(FFMPEG_PATH),
                "ffmpegPath": FFMPEG_PATH or None,
                "cpuCount": os.cpu_count() or 1,
                "platform": sys.platform,
            })
            return

        if parsed.path == "/favicon.ico":
            self.send_response(HTTPStatus.NO_CONTENT)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        target = self._resolve_file(parsed.path)
        if target is None:
            self._send_json({"ok": False, "error": "Not found"}, status=404)
            return

        # Dynamically inject live mtime cache-busters into index.html so browser NEVER loads stale CSS/JS!
        if target == (WEB_DIR / "index.html"):
            vers = self._web_versions()
            html = target.read_text(encoding="utf-8")
            html = re.sub(r'href="styles\.css(\?[^"]*)?"', f'href="styles.css?v={vers["css"]}"', html)
            html = re.sub(r'src="smart\.js(\?[^"]*)?"', f'src="smart.js?v={vers["smart"]}"', html)
            html = re.sub(r'src="app\.js(\?[^"]*)?"', f'src="app.js?v={vers["js"]}"', html)
            body = html.encode("utf-8")
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return

        file_size = target.stat().st_size
        ctype, _ = mimetypes.guess_type(str(target))
        if not ctype:
            ctype = "application/octet-stream"
        if target.name.endswith(".gz"):
            # Send raw gzip bytes so browser's DecompressionStream handles gunzip cleanly
            # with accurate Content-Length progress tracking.
            ctype = "application/octet-stream"

        range_header = self.headers.get("Range")
        start, end = 0, file_size - 1
        status = HTTPStatus.OK

        if range_header and range_header.startswith("bytes="):
            try:
                spec = range_header.split("=", 1)[1].strip()
                s_str, e_str = spec.split("-", 1)
                if s_str:
                    start = int(s_str)
                if e_str:
                    end = min(int(e_str), file_size - 1)
                if 0 <= start <= end < file_size:
                    status = HTTPStatus.PARTIAL_CONTENT
            except ValueError:
                start, end = 0, file_size - 1

        length = end - start + 1
        self.send_response(status)
        self.send_header("Content-Type", ctype)
        self.send_header("Accept-Ranges", "bytes")
        self.send_header("Content-Length", str(length))
        if status == HTTPStatus.PARTIAL_CONTENT:
            self.send_header("Content-Range", f"bytes {start}-{end}/{file_size}")
        self.end_headers()

        with open(target, "rb") as f:
            f.seek(start)
            remaining = length
            while remaining > 0:
                chunk = f.read(min(256 * 1024, remaining))
                if not chunk:
                    break
                try:
                    self.wfile.write(chunk)
                except (BrokenPipeError, ConnectionResetError):
                    break
                remaining -= len(chunk)

    def _parse_multipart_stream(self, tmpdir: str) -> tuple[dict[str, str], dict[str, tuple[str, Path]]]:
        """True streaming zero-RAM-buffering multipart/form-data parser.
        Streams uploaded files (even 300-500 MB videos) straight to disk in 1 MB chunks.
        """
        ctype = self.headers.get("Content-Type", "")
        m = re.search(r'boundary=(?:"([^"]+)"|([^;\s]+))', ctype)
        if not m:
            raise ValueError("Missing multipart boundary")
        boundary = (m.group(1) or m.group(2)).encode("latin-1")
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length <= 0 or length > 512 * 1024 * 1024:
            raise ValueError("Invalid upload size (max 512 MB)")

        delim = b"--" + boundary
        tail_keep = len(delim) + 6
        remaining = length
        buf = bytearray()
        eof = False

        fields: dict[str, str] = {}
        files: dict[str, tuple[str, Path]] = {}
        cur_name: str | None = None
        cur_is_file = False
        cur_fname = ""
        cur_fh = None
        cur_fpath: Path | None = None
        cur_field_buf = bytearray()
        file_idx = 0
        state = "preamble"  # preamble | headers | body | done

        def read_more() -> None:
            nonlocal remaining, eof
            if remaining <= 0:
                eof = True
                return
            chunk = self.rfile.read(min(1024 * 1024, remaining))
            if not chunk:
                eof = True
                return
            buf.extend(chunk)
            remaining -= len(chunk)

        def finish_part() -> None:
            nonlocal cur_name, cur_is_file, cur_fname, cur_fh, cur_fpath
            if cur_name is None:
                return
            if cur_is_file:
                if cur_fh is not None:
                    cur_fh.flush()
                    cur_fh.close()
                    cur_fh = None
                if cur_fpath is not None:
                    files[cur_name] = (cur_fname, cur_fpath)
                    cur_fpath = None
            else:
                fields[cur_name] = bytes(cur_field_buf).decode("utf-8", "replace")
                cur_field_buf.clear()
            cur_name = None

        try:
            while state != "done":
                if state == "preamble":
                    if len(buf) <= tail_keep and not eof:
                        read_more()
                    idx = buf.find(delim)
                    if idx >= 0:
                        del buf[:idx + len(delim)]
                        state = "after_delim"
                    elif eof:
                        break
                    elif len(buf) > tail_keep:
                        del buf[:-tail_keep]
                elif state == "after_delim":
                    if len(buf) < 4 and not eof:
                        read_more()
                    if buf.startswith(b"--"):
                        state = "done"
                    elif buf.startswith(b"\r\n"):
                        del buf[:2]
                        state = "headers"
                    elif buf.startswith(b"\n"):
                        del buf[:1]
                        state = "headers"
                    elif eof:
                        state = "done"
                    else:
                        state = "headers"
                elif state == "headers":
                    sep = buf.find(b"\r\n\r\n")
                    sep_len = 4
                    if sep == -1:
                        sep = buf.find(b"\n\n")
                        sep_len = 2
                    if sep == -1:
                        if eof or len(buf) > 64 * 1024:
                            state = "done"
                            continue
                        read_more()
                        continue
                    hdr_blob = bytes(buf[:sep]).decode("utf-8", "replace")
                    del buf[:sep + sep_len]
                    nm = re.search(r'name="([^"]+)"', hdr_blob)
                    cur_name = nm.group(1) if nm else None
                    fn = re.search(r'filename="([^"]*)"', hdr_blob)
                    if fn and cur_name:
                        cur_is_file = True
                        cur_fname = fn.group(1)
                        ext = Path(cur_fname).suffix.lower()
                        if not ext or len(ext) > 10 or not ext[1:].isalnum():
                            ext = ".bin"
                        file_idx += 1
                        cur_fpath = Path(tmpdir) / f"upload_{file_idx}{ext}"
                        cur_fh = open(cur_fpath, "wb")
                    else:
                        cur_is_file = False
                        cur_fname = ""
                        cur_field_buf.clear()
                    state = "body"
                elif state == "body":
                    if len(buf) <= tail_keep and not eof:
                        read_more()
                    idx = buf.find(delim)
                    if idx >= 0:
                        data = bytes(buf[:idx])
                        if data.endswith(b"\r\n"):
                            data = data[:-2]
                        elif data.endswith(b"\n"):
                            data = data[:-1]
                        if cur_name:
                            if cur_is_file and cur_fh is not None:
                                cur_fh.write(data)
                            elif not cur_is_file and len(cur_field_buf) + len(data) <= 8 * 1024 * 1024:
                                cur_field_buf.extend(data)
                        finish_part()
                        del buf[:idx + len(delim)]
                        state = "after_delim"
                    elif eof:
                        if cur_name:
                            data = bytes(buf)
                            if cur_is_file and cur_fh is not None:
                                cur_fh.write(data)
                            elif not cur_is_file and len(cur_field_buf) + len(data) <= 8 * 1024 * 1024:
                                cur_field_buf.extend(data)
                        finish_part()
                        state = "done"
                    elif len(buf) > tail_keep:
                        flush_len = len(buf) - tail_keep
                        chunk = bytes(buf[:flush_len])
                        del buf[:flush_len]
                        if cur_name:
                            if cur_is_file and cur_fh is not None:
                                cur_fh.write(chunk)
                            elif not cur_is_file and len(cur_field_buf) + len(chunk) <= 8 * 1024 * 1024:
                                cur_field_buf.extend(chunk)
            return fields, files
        finally:
            if cur_fh is not None:
                try:
                    cur_fh.close()
                except OSError:
                    pass

    def _handle_zip(self) -> None:
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if length <= 0 or length > 64 * 1024 * 1024:
                self._send_json({"ok": False, "error": "Invalid JSON size"}, status=400)
                return
            payload = json.loads(self.rfile.read(length).decode("utf-8"))
            items = payload.get("files", [])
            if not isinstance(items, list) or not items:
                self._send_json({"ok": False, "error": "No files provided"}, status=400)
                return
            buf = io.BytesIO()
            with zipfile.ZipFile(buf, "w", compression=zipfile.ZIP_DEFLATED) as zf:
                used: set[str] = set()
                for item in items:
                    raw_name = Path(str(item.get("name", "transcript.txt"))).name
                    raw_name = re.sub(r'[<>:"/\\|?*]+', "_", raw_name).strip() or "transcript.txt"
                    name = raw_name
                    idx = 1
                    while name in used:
                        stem = Path(raw_name).stem
                        suf = Path(raw_name).suffix
                        name = f"{stem}_{idx}{suf}"
                        idx += 1
                    used.add(name)
                    content = str(item.get("content", "")).encode("utf-8")
                    zf.writestr(name, content)
            zbytes = buf.getvalue()
            self.send_response(HTTPStatus.OK)
            self.send_header("Content-Type", "application/zip")
            self.send_header("Content-Disposition", 'attachment; filename="tinyasr-batch-export.zip"')
            self.send_header("Content-Length", str(len(zbytes)))
            self.end_headers()
            self.wfile.write(zbytes)
        except Exception as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=500)

    def _stream_file_response(self, file_path: Path, ctype: str, download_name: str | None = None) -> None:
        size = file_path.stat().st_size
        self.send_response(HTTPStatus.OK)
        self.send_header("Content-Type", ctype)
        if download_name:
            self.send_header("Content-Disposition", f'attachment; filename="{download_name}"')
        self.send_header("Content-Length", str(size))
        self.end_headers()
        with open(file_path, "rb") as f:
            while True:
                chunk = f.read(256 * 1024)
                if not chunk:
                    break
                try:
                    self.wfile.write(chunk)
                except (BrokenPipeError, ConnectionResetError):
                    break

    def _handle_burn_subs(self) -> None:
        if not FFMPEG_PATH:
            self._send_json({"ok": False, "error": "ffmpeg not found on this system"}, status=503)
            return
        tmpdir = tempfile.mkdtemp(prefix="tinyasr_burn_")
        try:
            fields, files = self._parse_multipart_stream(tmpdir)
            if "video" not in files:
                self._send_json({"ok": False, "error": "Missing video upload"}, status=400)
                return
            srt_text = fields.get("srt", "")
            if not srt_text.strip():
                self._send_json({"ok": False, "error": "Empty SRT subtitles"}, status=400)
                return
            orig_name, in_path = files["video"]
            in_name = in_path.name
            srt_name = "subs.srt"
            out_name = "output.mp4"
            (Path(tmpdir) / srt_name).write_text(srt_text, encoding="utf-8")

            # Safe subtitle style options from Settings (color, box/outline, position, font!)
            font_size = max(12, min(56, int(fields.get("fontSize", "22") or "22")))
            margin_v = max(8, min(260, int(fields.get("marginV", "28") or "28")))
            raw_color = fields.get("fontColor", "#FFFFFF").strip().lstrip("#")
            if re.fullmatch(r"[0-9a-fA-F]{6}", raw_color):
                rr, gg, bb = raw_color[0:2], raw_color[2:4], raw_color[4:6]
                ass_primary = f"&H00{bb}{gg}{rr}".upper()
            else:
                ass_primary = "&H00FFFFFF"
            box_mode = fields.get("boxMode", "outline")
            if box_mode == "box":
                border_style, outline, shadow, back_col = 3, 2, 0, "&H80000000"
            else:
                border_style, outline, shadow, back_col = 1, 2, 1, "&H00000000"
            pos = fields.get("position", "bottom")
            # ASS Alignment: 2=bottom-center, 5=middle-center, 8=top-center
            if pos == "top":
                align = 8
            elif pos == "center":
                align = 5
            elif pos == "reels":
                align = 2
                margin_v = max(margin_v, 110)
            else:
                align = 2
            font_name = re.sub(r"[^A-Za-z0-9 _-]+", "", fields.get("fontName", "Noto Sans Devanagari")).strip() or "Noto Sans Devanagari"
            style = (
                f"FontName={font_name},FontSize={font_size},PrimaryColour={ass_primary},"
                f"OutlineColour=&H00000000,BackColour={back_col},BorderStyle={border_style},"
                f"Outline={outline},Shadow={shadow},Alignment={align},MarginV={margin_v}"
            )
            vf = f"subtitles={srt_name}:force_style='{style}'"

            cmd = [
                FFMPEG_PATH, "-y",
                "-i", in_name,
                "-vf", vf,
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "22",
                "-c:a", "aac", "-b:a", "128k",
                "-movflags", "+faststart",
                out_name,
            ]
            proc = subprocess.run(cmd, cwd=tmpdir, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=300)
            if proc.returncode != 0:
                err_msg = proc.stderr.decode("utf-8", "replace")[-500:]
                self._send_json({"ok": False, "error": f"ffmpeg subtitle burn failed: {err_msg}"}, status=422)
                return

            out_file = Path(tmpdir) / out_name
            safe_stem = re.sub(r'[<>:"/\\|?*]+', "_", Path(orig_name).stem) or "video"
            self._stream_file_response(out_file, "video/mp4", f"{safe_stem}-subtitled.mp4")
        except ValueError as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=400)
        except subprocess.TimeoutExpired:
            self._send_json({"ok": False, "error": "ffmpeg timed out"}, status=504)
        except Exception as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=500)
        finally:
            shutil.rmtree(tmpdir, ignore_errors=True)

    def _handle_trim(self) -> None:
        if not FFMPEG_PATH:
            self._send_json({"ok": False, "error": "ffmpeg not found on this system"}, status=503)
            return
        tmpdir = tempfile.mkdtemp(prefix="tinyasr_trim_")
        try:
            fields, files = self._parse_multipart_stream(tmpdir)
            if "audio" not in files:
                self._send_json({"ok": False, "error": "Missing audio/video upload"}, status=400)
                return
            start_sec = max(0.0, float(fields.get("startSec", "0") or "0"))
            end_raw = fields.get("endSec", "").strip()
            end_sec = float(end_raw) if end_raw else None
            if end_sec is not None and end_sec <= start_sec:
                self._send_json({"ok": False, "error": "End time must be greater than Start time"}, status=400)
                return
            orig_name, in_path = files["audio"]
            out_path = Path(tmpdir) / "trimmed.wav"
            cmd = [FFMPEG_PATH, "-y", "-ss", f"{start_sec:.3f}", "-i", str(in_path)]
            if end_sec is not None:
                cmd += ["-t", f"{(end_sec - start_sec):.3f}"]
            if fields.get("clean", "0") == "1":
                cmd += ["-af", "highpass=f=80,afftdn=nf=-25,loudnorm=I=-16:TP=-1.5:LRA=11"]
            cmd += ["-vn", "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", str(out_path)]
            proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=180)
            if proc.returncode != 0:
                err_msg = proc.stderr.decode("utf-8", "replace")[-400:]
                self._send_json({"ok": False, "error": f"ffmpeg trim failed: {err_msg}"}, status=422)
                return
            safe_stem = re.sub(r'[<>:"/\\|?*]+', "_", Path(orig_name).stem) or "trimmed"
            self._stream_file_response(out_path, "audio/wav", f"{safe_stem}-trim.wav")
        except ValueError as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=400)
        except subprocess.TimeoutExpired:
            self._send_json({"ok": False, "error": "ffmpeg trim timed out"}, status=504)
        except Exception as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=500)
        finally:
            shutil.rmtree(tmpdir, ignore_errors=True)

    def _handle_silence_cut(self) -> None:
        if not FFMPEG_PATH:
            self._send_json({"ok": False, "error": "ffmpeg not found"}, status=503)
            return
        tmpdir = tempfile.mkdtemp(prefix="tinyasr_sil_")
        try:
            fields, files = self._parse_multipart_stream(tmpdir)
            if "audio" not in files:
                self._send_json({"ok": False, "error": "Missing audio/video upload"}, status=400)
                return
            stop_dur = max(0.2, min(5.0, float(fields.get("minSilence", "0.6") or "0.6")))
            thresh_db = max(-60, min(-15, int(fields.get("thresholdDb", "-38") or "-38")))
            orig_name, in_path = files["audio"]
            out_path = Path(tmpdir) / "nosilence.wav"
            af = f"silenceremove=start_periods=1:start_threshold={thresh_db}dB:stop_periods=-1:stop_duration={stop_dur}:stop_threshold={thresh_db}dB"
            cmd = [FFMPEG_PATH, "-y", "-i", str(in_path), "-vn", "-af", af, "-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", str(out_path)]
            proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=180)
            if proc.returncode != 0:
                err_msg = proc.stderr.decode("utf-8", "replace")[-400:]
                self._send_json({"ok": False, "error": f"silence-cut failed: {err_msg}"}, status=422)
                return
            safe_stem = re.sub(r'[<>:"/\\|?*]+', "_", Path(orig_name).stem) or "audio"
            self._stream_file_response(out_path, "audio/wav", f"{safe_stem}-nosilence.wav")
        except Exception as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=500)
        finally:
            shutil.rmtree(tmpdir, ignore_errors=True)

    def _handle_ollama_proofread(self) -> None:
        try:
            length = int(self.headers.get("Content-Length", "0"))
            data = json.loads(self.rfile.read(length).decode("utf-8"))
            text = str(data.get("text", "")).strip()
            model = str(data.get("model", "")).strip()
            if not text:
                self._send_json({"ok": False, "error": "Empty text"}, status=400)
                return
            if not model:
                self._send_json({"ok": False, "error": "Select an Ollama model first"}, status=400)
                return
            prompt = (
                "Fix spelling, homophones (e.g. death node -> Death Note, लिख -> link, बेच -> भेज, enemy -> anime), "
                "punctuation, and minor grammar mistakes in this Hindi+English speech transcript. "
                "Keep the exact meaning, language mix, and Devanagari script. Return ONLY the corrected transcript.\n\n"
                + text
            )
            payload = json.dumps({"model": model, "prompt": prompt, "stream": False}).encode("utf-8")
            req = urllib.request.Request(
                "http://127.0.0.1:11434/api/generate",
                data=payload,
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            with urllib.request.urlopen(req, timeout=120) as resp:
                out = json.loads(resp.read().decode("utf-8"))
            self._send_json({"ok": True, "text": str(out.get("response", "")).strip()})
        except urllib.error.URLError:
            self._send_json({"ok": False, "error": "Ollama is not running on 127.0.0.1:11434 (optional local AI)"}, status=503)
        except Exception as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=500)

    def _handle_sync_inbox_post(self) -> None:
        try:
            length = int(self.headers.get("Content-Length", "0"))
            data = json.loads(self.rfile.read(min(length, 2 * 1024 * 1024)).decode("utf-8"))
            txt = str(data.get("text", "")).strip()
            if not txt:
                self._send_json({"ok": False, "error": "Empty text"}, status=400)
                return
            item = {
                "id": f"s{int(datetime.now().timestamp() * 1000)}",
                "title": str(data.get("title", "From Phone")).strip()[:80] or "From Phone",
                "lang": str(data.get("lang", "")).strip()[:16],
                "text": txt,
                "time": datetime.now().strftime("%H:%M:%S"),
            }
            SYNC_INBOX.append(item)
            if len(SYNC_INBOX) > 50:
                del SYNC_INBOX[:-50]
            self._send_json({"ok": True, "item": item, "count": len(SYNC_INBOX)})
        except Exception as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=400)

    def do_DELETE(self) -> None:
        if urlparse(self.path).path == "/api/sync-inbox":
            SYNC_INBOX.clear()
            self._send_json({"ok": True, "count": 0})
            return
        self._send_json({"ok": False, "error": "Not found"}, status=404)

    def do_POST(self) -> None:
        parsed = urlparse(self.path)
        if parsed.path == "/api/zip":
            self._handle_zip()
            return
        if parsed.path == "/api/burn-subs":
            self._handle_burn_subs()
            return
        if parsed.path == "/api/trim":
            self._handle_trim()
            return
        if parsed.path == "/api/silence-cut":
            self._handle_silence_cut()
            return
        if parsed.path == "/api/ollama":
            self._handle_ollama_proofread()
            return
        if parsed.path == "/api/sync-inbox":
            self._handle_sync_inbox_post()
            return
        if parsed.path != "/api/convert":
            self._send_json({"ok": False, "error": "Not found"}, status=404)
            return

        if not FFMPEG_PATH:
            self._send_json({"ok": False, "error": "ffmpeg not found on this system"}, status=503)
            return

        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0

        if length <= 0 or length > 512 * 1024 * 1024:
            self._send_json({"ok": False, "error": "Invalid upload size (max 512 MB)"}, status=400)
            return

        ext = Path(self.headers.get("X-Filename", "audio.bin")).suffix.lower()
        if not ext or len(ext) > 10 or not ext[1:].isalnum():
            ext = ".bin"

        in_fd, in_path = tempfile.mkstemp(prefix="tinyasr_in_", suffix=ext)
        out_fd, out_path = tempfile.mkstemp(prefix="tinyasr_out_", suffix=".wav")
        os.close(out_fd)

        try:
            with os.fdopen(in_fd, "wb") as f:
                remaining = length
                while remaining > 0:
                    chunk = self.rfile.read(min(512 * 1024, remaining))
                    if not chunk:
                        break
                    f.write(chunk)
                    remaining -= len(chunk)

            clean_audio = self.headers.get("X-Clean-Audio", "0") == "1"
            cmd = [FFMPEG_PATH, "-y", "-i", in_path, "-vn"]
            if clean_audio:
                cmd += ["-af", "highpass=f=80,afftdn=nf=-25,loudnorm=I=-16:TP=-1.5:LRA=11"]
            cmd += ["-ac", "1", "-ar", "16000", "-c:a", "pcm_s16le", out_path]
            proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=180)
            if proc.returncode != 0:
                err_msg = proc.stderr.decode("utf-8", "replace")[-400:]
                self._send_json({"ok": False, "error": f"ffmpeg failed: {err_msg}"}, status=422)
                return

            self._stream_file_response(Path(out_path), "audio/wav")
        except subprocess.TimeoutExpired:
            self._send_json({"ok": False, "error": "ffmpeg timed out"}, status=504)
        except Exception as exc:
            self._send_json({"ok": False, "error": str(exc)}, status=500)
        finally:
            for p in (in_path, out_path):
                try:
                    os.remove(p)
                except OSError:
                    pass


def main() -> None:
    port = DEFAULT_PORT
    open_browser = "--no-browser" not in sys.argv
    bind_host = "0.0.0.0" if "--lan" in sys.argv else "127.0.0.1"
    for arg in sys.argv[1:]:
        if arg.startswith("--port="):
            port = int(arg.split("=", 1)[1])

    server = ThreadingHTTPServer((bind_host, port), TinyASRHandler)
    url = f"http://127.0.0.1:{port}/"
    print("=" * 60)
    print("  TinyASR Studio (Hindi & English) - On-Device Server")
    print(f"  URL    : {url}" + (f" (LAN: http://{_get_lan_ip()}:{port}/)" if bind_host == "0.0.0.0" else ""))
    print(f"  Models : {MODELS_DIR}")
    print(f"  FFmpeg : {FFMPEG_PATH or 'Not found (browser decoding only)'}")
    print("  COOP/COEP headers enabled (Multi-threaded SIMD ready)")
    print("  Press Ctrl+C to stop.")
    print("=" * 60)
    sys.stdout.flush()

    if open_browser:
        webbrowser.open(url)

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down TinyASR Studio...")
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
