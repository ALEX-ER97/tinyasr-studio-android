package com.tinyasr.studio

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.tinyasr.studio.ui.StudioScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private lateinit var engine: TinyAsrEngine
    private var lastPcm: FloatArray? = null
    private var recordJob: Job? = null
    private val prefs by lazy { getSharedPreferences("tinyasr_studio_prefs", Context.MODE_PRIVATE) }

    private var isDark = mutableStateOf(true)
    private var langMode = mutableStateOf("auto")
    private var beam = mutableStateOf(4)
    private var romanize = mutableStateOf(false)
    private var srtChars = mutableStateOf(42)
    private var isRecording = mutableStateOf(false)
    private var status = mutableStateOf("Ready — Tap Record or Upload")
    private var speedRtf = mutableStateOf<Double?>(null)
    private var durationSec = mutableStateOf(0.0)
    private var progress = mutableStateOf(0f)
    private var hasMedia = mutableStateOf(false)
    private var waveform = mutableStateOf(List(44) { 0.1f })
    private val words = mutableStateListOf<WordToken>()
    private var transcriptText = mutableStateOf("")
    private val historyItems = mutableStateListOf<String>()

    // In-App Updater state
    private val releases = mutableStateListOf<AppRelease>()
    private var checkingUpdates = mutableStateOf(false)
    private var updateError = mutableStateOf<String?>(null)
    private var downloadingTag = mutableStateOf<String?>(null)
    private var downloadProgress = mutableStateOf(0f)
    private var cachedApksCount = mutableStateOf(0)
    private var cachedApksBytes = mutableStateOf(0L)
    private var lastCrashLog = mutableStateOf<String?>(null)

    private fun refreshCachedApks() {
        val (cnt, bytes) = AppUpdater.getCachedApksStats(this)
        cachedApksCount.value = cnt
        cachedApksBytes.value = bytes
    }

    private fun installCrashLogger() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val f = java.io.File(filesDir, "last_crash.txt")
                f.writeText("Thread: ${thread.name}\n${android.util.Log.getStackTraceString(throwable)}")
            } catch (_: Throwable) {}
            prev?.uncaughtException(thread, throwable)
        }
        try {
            val f = java.io.File(filesDir, "last_crash.txt")
            if (f.exists() && f.length() > 0) lastCrashLog.value = f.readText()
        } catch (_: Throwable) {}
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startLiveRecording() else toast("Microphone permission denied")
    }

    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) handlePickedFile(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashLogger()
        refreshCachedApks()
        engine = TinyAsrEngine(this)
        loadHistory()
        val ver = try { engine.version() } catch (_: Throwable) { 0 }
        status.value = "Ready (TinyASR v$ver · HI & EN Offline)"

        setContent {
            StudioScreen(
                isDark = isDark.value,
                onToggleTheme = { isDark.value = !isDark.value },
                langMode = langMode.value,
                onSelectLang = { langMode.value = it },
                beam = beam.value,
                onToggleBeam = { beam.value = if (beam.value <= 1) 4 else 1 },
                isRecording = isRecording.value,
                onToggleRecord = { toggleRecord() },
                onPickFile = { filePicker.launch(arrayOf("audio/*", "video/*")) },
                onRerun = { lastPcm?.let { transcribePcm(it) } },
                onRemoveMedia = { removeMedia() },
                hasMedia = hasMedia.value,
                onClear = { words.clear(); transcriptText.value = ""; speedRtf.value = null; status.value = "Cleared" },
                onCopy = { payload ->
                    val txt = when (payload) {
                        "timed" -> ExportHelper.toTimedText(words, srtChars.value, romanize.value)
                        "md" -> ExportHelper.toMarkdown(words, langMode.value, srtChars.value, romanize.value)
                        "plain" -> if (romanize.value) ExportHelper.devanagariToRoman(transcriptText.value) else transcriptText.value
                        else -> payload
                    }
                    copyText(txt)
                },
                onSaveHistory = { saveToHistory(transcriptText.value) },
                onExportTxt = { shareText(if (romanize.value) ExportHelper.devanagariToRoman(transcriptText.value) else transcriptText.value, "text/plain") },
                onExportSrt = { shareText(ExportHelper.toSrt(words, srtChars.value, romanize.value), "text/plain") },
                onExportVtt = { shareText(ExportHelper.toVtt(words, srtChars.value, romanize.value), "text/vtt") },
                onExportLrc = { shareText(ExportHelper.toLrc(words, srtChars.value, romanize.value), "text/plain") },
                onExportMd = { shareText(ExportHelper.toMarkdown(words, langMode.value, srtChars.value, romanize.value), "text/markdown") },
                onExportJson = { shareText(ExportHelper.toJson(words, langMode.value, durationSec.value, speedRtf.value, romanize.value), "application/json") },
                onFreeRam = { engine.freeRam(); toast("Model RAM freed!") },
                status = status.value,
                speedRtf = speedRtf.value,
                durationSec = durationSec.value,
                progress = progress.value,
                waveform = waveform.value,
                words = words,
                transcriptText = transcriptText.value,
                onUpdateText = { transcriptText.value = it },
                romanize = romanize.value,
                onToggleRomanize = { romanize.value = !romanize.value },
                srtChars = srtChars.value,
                onUpdateSrtChars = { srtChars.value = it },
                onUpdateThreads = { engine.setThreads(it) },
                onToggleTinypar = { enabled -> lifecycleScope.launch { engine.setParagraphs(enabled) } },
                onApplyContext = { t, d, c, s ->
                    engine.ctxTitle = t; engine.ctxDesc = d; engine.ctxCaption = c; engine.ctxScore = s
                    toast("Context biasing applied!")
                },
                historyItems = historyItems,
                onRestoreHistory = { transcriptText.value = it; toast("Restored from history") },
                onClearHistory = { historyItems.clear(); persistHistory(); toast("History cleared") },
                releases = releases,
                checkingUpdates = checkingUpdates.value,
                updateError = updateError.value,
                downloadingTag = downloadingTag.value,
                downloadProgress = downloadProgress.value,
                onCheckUpdates = { checkForAppUpdates() },
                onInstallRelease = { rel -> downloadAndInstallRelease(rel) },
                cachedApksCount = cachedApksCount.value,
                cachedApksBytes = cachedApksBytes.value,
                onCleanApks = {
                    val removed = AppUpdater.clearDownloadedApks(this)
                    refreshCachedApks()
                    toast(if (removed > 0) "Cleaned $removed downloaded APK(s)!" else "No cached APKs to clean")
                },
                lastCrashLog = lastCrashLog.value,
                onCopyCrashLog = { lastCrashLog.value?.let { copyText(it) } },
                onClearCrashLog = {
                    try { java.io.File(filesDir, "last_crash.txt").delete() } catch (_: Throwable) {}
                    lastCrashLog.value = null
                    toast("Crash log cleared")
                },
            )
        }
    }

    private fun checkForAppUpdates() {
        lifecycleScope.launch {
            checkingUpdates.value = true
            updateError.value = null
            try {
                val list = AppUpdater.fetchReleases()
                releases.clear()
                releases.addAll(list)
                if (list.isEmpty()) toast("No releases published on GitHub yet.")
                else toast("Found ${list.size} release(s)!")
            } catch (e: Exception) {
                updateError.value = e.message ?: "Failed to check updates"
            } finally {
                checkingUpdates.value = false
            }
        }
    }

    private fun downloadAndInstallRelease(release: AppRelease) {
        lifecycleScope.launch {
            downloadingTag.value = release.tag
            downloadProgress.value = 0f
            try {
                val apkFile = AppUpdater.downloadApk(this@MainActivity, release) { frac, _, _ ->
                    runOnUiThread { downloadProgress.value = frac }
                }
                refreshCachedApks()
                toast("Opening installer for ${release.tag}…")
                AppUpdater.installApk(this@MainActivity, apkFile)
            } catch (e: Exception) {
                refreshCachedApks()
                updateError.value = "Download error: ${e.message}"
                toast("Download failed: ${e.message}")
            } finally {
                downloadingTag.value = null
            }
        }
    }

    private fun removeMedia() {
        lastPcm = null
        hasMedia.value = false
        durationSec.value = 0.0
        waveform.value = List(44) { 0.1f }
        status.value = "Media removed"
        toast("Video / Audio removed")
    }

    private fun toggleRecord() {
        if (isRecording.value) { isRecording.value = false; return }
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) { micPermission.launch(Manifest.permission.RECORD_AUDIO); return }
        startLiveRecording()
    }

    private fun startLiveRecording() {
        isRecording.value = true
        status.value = "Preparing model…"
        words.clear()
        transcriptText.value = ""
        recordJob = lifecycleScope.launch(Dispatchers.IO) {
            var recorder: android.media.AudioRecord? = null
            var session = 0L
            val chunks = ArrayList<FloatArray>()
            var totalSamples = 0
            try {
                val activeLang = if (langMode.value == "auto") "hi" else langMode.value
                val pack = if (activeLang == "en") "en" else "hi"
                withContext(Dispatchers.Main) { status.value = "Unpacking & loading $pack model…" }
                val ok = engine.loadPack(pack)
                if (!ok) {
                    withContext(Dispatchers.Main) {
                        isRecording.value = false
                        status.value = engine.lastError ?: "Failed to load $pack model"
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) { status.value = "Starting $activeLang session…" }
                session = engine.startSession(activeLang, beam.value, lowCpu = false)
                if (session == 0L) {
                    val errMsg = engine.nativeError().ifBlank { "Failed to start TinyASR session" }
                    withContext(Dispatchers.Main) {
                        isRecording.value = false
                        status.value = errMsg
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) { status.value = "Opening microphone…" }
                recorder = AudioHelper.createMicRecorder()
                val shortBuf = ShortArray(640)
                val localWave = MutableList(44) { 0.1f }
                recorder.startRecording()
                withContext(Dispatchers.Main) { status.value = "● Listening ($activeLang)… Speak now" }

                while (isRecording.value) {
                    val n = recorder.read(shortBuf, 0, shortBuf.size)
                    if (n < 0) {
                        withContext(Dispatchers.Main) { status.value = "Mic read error: $n" }
                        break
                    }
                    if (n == 0) continue
                    val fChunk = FloatArray(n)
                    var peak = 0f
                    for (i in 0 until n) {
                        val v = shortBuf[i] / 32768f
                        fChunk[i] = v
                        val av = abs(v)
                        if (av > peak) peak = av
                    }
                    chunks.add(fChunk)
                    totalSamples += n
                    parseSessionEvents(engine.pushSessionAudio(session, fChunk))
                    localWave.removeAt(0)
                    localWave.add((peak * 4f).coerceIn(0.08f, 1f))
                    val waveCopy = localWave.toList()
                    withContext(Dispatchers.Main) { waveform.value = waveCopy }
                }
                parseSessionEvents(engine.finishSession(session))
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    isRecording.value = false
                    status.value = "Mic error: ${e.message ?: e::class.java.simpleName}"
                    toast("Recording error: ${e.message ?: "unknown"}")
                }
            } finally {
                try {
                    if (recorder != null && recorder.recordingState == android.media.AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                } catch (_: Throwable) {}
                try { recorder?.release() } catch (_: Throwable) {}
                try { if (session != 0L) engine.freeSession(session) } catch (_: Throwable) {}

                if (totalSamples > 0) {
                    val arr = FloatArray(totalSamples)
                    var off = 0
                    for (c in chunks) { c.copyInto(arr, off); off += c.size }
                    chunks.clear()
                    lastPcm = arr
                    val peaks = AudioHelper.computeRmsPeaks(arr, 44)
                    withContext(Dispatchers.Main) {
                        hasMedia.value = true
                        durationSec.value = arr.size / 16000.0
                        waveform.value = peaks
                        status.value = "Recording stopped (%.1fs)".format(durationSec.value)
                    }
                } else {
                    withContext(Dispatchers.Main) { isRecording.value = false }
                }
            }
        }
    }

    private suspend fun parseSessionEvents(raw: String) {
        if (raw.isBlank()) return
        try {
            val arr = JSONArray(raw)
            var partialStr = ""
            var sawPartial = false
            for (i in 0 until arr.length()) {
                val ev = arr.getJSONObject(i)
                when (ev.optString("type")) {
                    "commit", "replace" -> {
                        val ws = ev.optJSONArray("words") ?: continue
                        withContext(Dispatchers.Main) {
                            if (ev.optString("type") == "replace") words.clear()
                            for (j in 0 until ws.length()) {
                                val w = ws.getJSONObject(j)
                                words.add(WordToken(w.getString("text"), w.optDouble("start", 0.0), w.optDouble("end", 0.0), w.optBoolean("join", false)))
                            }
                            transcriptText.value = ExportHelper.wordsToText(words)
                        }
                        sawPartial = false
                    }
                    "partial" -> {
                        val sb = StringBuilder()
                        val open = ev.optJSONArray("open")
                        val tail = ev.optJSONArray("tail")
                        if (open != null) {
                            for (j in 0 until open.length()) {
                                val w = open.getJSONObject(j)
                                if (sb.isNotEmpty() && !w.optBoolean("join", false)) sb.append(' ')
                                sb.append(w.getString("text"))
                            }
                        }
                        if (tail != null) {
                            for (j in 0 until tail.length()) {
                                val w = tail.getJSONObject(j)
                                if (sb.isNotEmpty() && !w.optBoolean("join", false)) sb.append(' ')
                                sb.append(w.getString("text"))
                            }
                        }
                        partialStr = sb.toString()
                        sawPartial = true
                    }
                }
            }
            if (sawPartial) {
                withContext(Dispatchers.Main) {
                    val base = ExportHelper.wordsToText(words)
                    transcriptText.value = if (base.isBlank()) partialStr else if (partialStr.isBlank()) base else "$base $partialStr"
                }
            }
        } catch (_: Throwable) {
            // Ignore malformed incremental event JSON without crashing
        }
    }

    private fun handlePickedFile(uri: Uri) {
        lifecycleScope.launch {
            try {
                status.value = "Decoding audio…"
                progress.value = 0.08f
                val pcm = AudioHelper.decodeUriTo16kMono(this@MainActivity, uri)
                lastPcm = pcm
                hasMedia.value = true
                durationSec.value = pcm.size / 16000.0
                waveform.value = AudioHelper.computeRmsPeaks(pcm, 44)
                transcribePcm(pcm)
            } catch (e: Exception) {
                status.value = "Decode error: ${e.message}"
                progress.value = 0f
            }
        }
    }

    private fun transcribePcm(pcm: FloatArray) {
        lifecycleScope.launch {
            try {
                words.clear(); transcriptText.value = ""
                val chosenLang = if (langMode.value == "auto") {
                    status.value = "Detecting Hindi / English…"
                    engine.detectLanguage(pcm)?.first ?: "hi"
                } else langMode.value
                status.value = "Transcribing ($chosenLang)…"
                val rtf = engine.transcribeFile(
                    pcm16k = pcm,
                    lang = chosenLang,
                    beam = beam.value,
                    onProgress = { p -> progress.value = p },
                    onWords = { newWs ->
                        runOnUiThread {
                            words.addAll(newWs)
                            transcriptText.value = ExportHelper.wordsToText(words)
                        }
                    },
                )
                speedRtf.value = rtf
                status.value = "Done ($chosenLang) · %.1f× real time".format(rtf)
                progress.value = 0f
            } catch (e: Exception) {
                status.value = "Error: ${e.message}"
                progress.value = 0f
            }
        }
    }

    private fun saveToHistory(text: String) {
        if (text.isBlank()) return
        historyItems.add(0, text)
        if (historyItems.size > 30) historyItems.removeAt(historyItems.lastIndex)
        persistHistory()
        toast("Saved to history!")
    }

    private fun persistHistory() {
        val arr = JSONArray()
        historyItems.forEach { arr.put(it) }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun loadHistory() {
        val raw = prefs.getString("history", null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) historyItems.add(arr.getString(i))
        } catch (_: Exception) {}
    }

    private fun copyText(text: String) {
        if (text.isBlank()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("TinyASR Transcript", text))
        toast("Copied!")
    }

    private fun shareText(text: String, mime: String) {
        if (text.isBlank()) return
        val intent = Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_TEXT, text) }
        startActivity(Intent.createChooser(intent, "Export Transcript"))
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        isRecording.value = false
        recordJob?.cancel()
        engine.freeRam()
        super.onDestroy()
    }
}
