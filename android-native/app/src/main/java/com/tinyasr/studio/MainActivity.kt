package com.tinyasr.studio

import android.Manifest
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.tinyasr.studio.ui.BatchItemUi
import com.tinyasr.studio.ui.StudioScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import kotlin.math.abs

private data class BatchEntry(
    val id: Int,
    val uri: Uri?,
    var name: String,
    var langOverride: String = "auto",
    var status: String = "queued",
    var progress: Float = 0f,
    var detectedLang: String = "",
    var speedRtf: Double? = null,
    var elapsedSec: Double = 0.0,
    var words: List<WordToken> = emptyList(),
    var text: String = "",
    var error: String? = null,
)

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_WIDGET_RECORD = "com.tinyasr.studio.ACTION_WIDGET_RECORD"
    }

    private lateinit var engine: TinyAsrEngine
    private lateinit var prefs: StudioPrefs
    private var lastPcm: FloatArray? = null
    private var lastDiskPcm: DiskPcm? = null
    private var lastWavFile: File? = null
    private var lastMediaUri: Uri? = null
    private var isTranscribingFile = false
    private var activePcmPath: String? = null
    private var pcmSeq = 0
    private var mediaPlayer: MediaPlayer? = null
    private var playerTicker: Job? = null
    private var recordJob: Job? = null
    private var batchSeq = 0
    private var openedBatchId: Int? = null
    private val batchEntries = mutableListOf<BatchEntry>()

    // Persisted UI settings
    private var isDark = mutableStateOf(true)
    private var themePreset = mutableStateOf("emerald")
    private var glassAlpha = mutableStateOf(0.12f)
    private var animateWaves = mutableStateOf(false)
    private var fontSize = mutableStateOf(16f)
    private var langMode = mutableStateOf("auto")
    private var autoHiScript = mutableStateOf("hi")
    private var beam = mutableStateOf(1)
    private var threads = mutableStateOf(3)
    private var lowCpu = mutableStateOf(true)
    private var tinypar = mutableStateOf(true)
    private var silencePause = mutableStateOf(false)
    private var autoDraft = mutableStateOf(true)
    private var keepScreenOn = mutableStateOf(true)
    private var autoScroll = mutableStateOf(true)
    private var autoCleanCache = mutableStateOf(true)
    private var autoCheckUpdates = mutableStateOf(true)
    private var autoStopMinutes = mutableStateOf(0)
    private var customFillers = mutableStateOf("")
    // 🧠 SMART Features toggles (all isolated — zero impact on native core!)
    private var smAutoDetect = mutableStateOf(false)
    private var smVoiceCmd = mutableStateOf(false)
    private var smAutoSummary = mutableStateOf(true)
    private var smAutoName = mutableStateOf(false)
    private var smNumFormat = mutableStateOf(false)
    private var smBilingualSrt = mutableStateOf(false)
    private var smAppLock = mutableStateOf(false)
    private var smWifiSync = mutableStateOf(false)
    private var smPcUrl = mutableStateOf("")
    private var smBannedWords = mutableStateOf("")
    private var showTelemetry = mutableStateOf(true)
    private val smartExtraFlags = mutableStateMapOf<String, Boolean>()
    private var telRamText = mutableStateOf("RAM —")
    private var telTimeText = mutableStateOf("Time —")
    private var telWpmText = mutableStateOf("0w · — WPM")
    private var telMicText = mutableStateOf("Mic Idle")
    private var telMicState = mutableStateOf("idle") // idle | ok | warn | crit
    private var telVadState = mutableStateOf("idle") // idle | speak | silence | pause
    private var telBattText = mutableStateOf("")
    private var telCacheText = mutableStateOf("")
    private var lastDecodeSec = 0.0
    private var recStartMsForWpm = 0L
    private var telTickCount = 0
    private var lastWcTextLen = -1
    private var lastWcCached = 0
    private var tts: TextToSpeech? = null
    private var isSpeaking = mutableStateOf(false)
    private var smartBenchNote = mutableStateOf("Tap Run Benchmark to auto-tune for your device")
    private var isAppUnlocked = mutableStateOf(true)
    private var hasNewUpdateBadge = mutableStateOf(false)
    private var hasSavedBatchSession = mutableStateOf(false)
    private val bookmarks = mutableStateListOf<BookmarkItem>()
    private var srtChars = mutableStateOf(42)
    private var copyFormat = mutableStateOf("plain")
    private var romanize = mutableStateOf(false)
    private var ctxTitle = mutableStateOf("")
    private var ctxDesc = mutableStateOf("")
    private var ctxCaption = mutableStateOf("")
    private var ctxScore = mutableStateOf(1.5f)

    // Runtime state
    private var hiLoaded = mutableStateOf(false)
    private var enLoaded = mutableStateOf(false)
    private var lidLoaded = mutableStateOf(false)
    private var isRecording = mutableStateOf(false)
    private var isRecPaused = mutableStateOf(false)
    private var status = mutableStateOf("Ready — Tap Record or Upload")
    private var speedRtf = mutableStateOf<Double?>(null)
    private var durationSec = mutableStateOf(0.0)
    private var progress = mutableStateOf(0f)
    private var lidBadge = mutableStateOf<String?>(null)
    private var hasMedia = mutableStateOf(false)
    private var hasWav = mutableStateOf(false)
    private var waveform = mutableStateOf(List(44) { 0.1f })
    private val words = mutableStateListOf<WordToken>()
    private var transcriptText = mutableStateOf("")
    private val undoStack = mutableStateListOf<String>()
    private val redoStack = mutableStateListOf<String>()
    private var hasDraft = mutableStateOf(false)
    private val historyItems = mutableStateListOf<String>()
    private val profiles = mutableStateListOf<ContextProfile>()
    private val dictionaryRules = mutableStateListOf<DictionaryRule>()
    private val batchUi = mutableStateListOf<BatchItemUi>()
    private var batchRunning = mutableStateOf(false)

    // Player state
    private var isPlaying = mutableStateOf(false)
    private var playerPosSec = mutableStateOf(0.0)
    private var playerDurSec = mutableStateOf(0.0)
    private var playbackSpeed = mutableStateOf(1f)
    private var isLooping = mutableStateOf(false)

    // Updater & Crash log
    private val releases = mutableStateListOf<AppRelease>()
    private var checkingUpdates = mutableStateOf(false)
    private var updateError = mutableStateOf<String?>(null)
    private var downloadingTag = mutableStateOf<String?>(null)
    private var downloadProgress = mutableStateOf(0f)
    private var cachedApksCount = mutableStateOf(0)
    private var cachedApksBytes = mutableStateOf(0L)
    private var lastCrashLog = mutableStateOf<String?>(null)
    private var diagErrorCount = mutableStateOf(0)

    private var pendingSaveContent: String = ""
    private var pendingSaveBytes: ByteArray? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (isRecording.value && !isRecPaused.value &&
            (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        ) {
            isRecPaused.value = true
            status.value = "Paused (incoming call / audio focus)"
            try { startService(Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_PAUSE)) } catch (_: Throwable) {}
            toast("Recording auto-paused")
        }
    }

    private val stopRecReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                RecordingService.BROADCAST_STOP -> if (isRecording.value) isRecording.value = false
                RecordingService.BROADCAST_PAUSE -> if (isRecording.value) toggleRecPauseInternal()
            }
        }
    }

    private fun toggleRecPauseInternal() {
        isRecPaused.value = !isRecPaused.value
        status.value = if (isRecPaused.value) "Recording paused" else "● Listening…"
        try {
            val act = if (isRecPaused.value) RecordingService.ACTION_PAUSE else RecordingService.ACTION_START
            startService(Intent(this, RecordingService::class.java).setAction(act))
        } catch (_: Throwable) {}
    }

    private val unlockLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) { isAppUnlocked.value = true; toast("Unlocked!") }
        else toast("Authentication required")
    }
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            startLiveRecording()
        } else toast("Microphone permission denied")
    }
    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) handlePickedFile(uri)
    }
    private val batchPicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { u -> batchEntries.add(BatchEntry(++batchSeq, u, getDisplayName(u))) }
            syncBatchUi()
        }
    }
    private val batchFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri: Uri? ->
        if (treeUri != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val found = mutableListOf<Pair<Uri, String>>()
                fun walk(parentDocId: String) {
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                    try {
                        contentResolver.query(
                            childrenUri,
                            arrayOf(
                                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                DocumentsContract.Document.COLUMN_MIME_TYPE,
                            ),
                            null, null, null,
                        )?.use { c ->
                            while (c.moveToNext()) {
                                val docId = c.getString(0)
                                val name = c.getString(1) ?: "file"
                                val mime = c.getString(2) ?: ""
                                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                    walk(docId)
                                } else if (mime.startsWith("audio/") || mime.startsWith("video/") ||
                                    Regex("""\.(mp3|wav|m4a|ogg|opus|flac|aac|wma|amr|webm|mp4|mkv|mov|avi|3gp)$""", RegexOption.IGNORE_CASE).containsMatchIn(name)
                                ) {
                                    found.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, docId) to name)
                                }
                            }
                        }
                    } catch (_: Throwable) {}
                }
                walk(DocumentsContract.getTreeDocumentId(treeUri))
                withContext(Dispatchers.Main) {
                    if (found.isEmpty()) toast("No audio/video files found in folder")
                    else {
                        found.forEach { (u, nm) -> batchEntries.add(BatchEntry(++batchSeq, u, nm)) }
                        syncBatchUi()
                        toast("Added ${found.size} file(s) from folder!")
                    }
                }
            }
        }
    }
    private val backupRestorePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) restoreFullSettingsJson(uri)
    }
    private val saveDocLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        if (uri != null) {
            try {
                val bytes = pendingSaveBytes ?: pendingSaveContent.toByteArray(Charsets.UTF_8)
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                pendingSaveBytes = null
                toast("File saved!")
            } catch (e: Throwable) { toast("Save error: ${e.message}") }
        }
    }

    private fun currentEngineStateSummary(): String =
        "lang=${langMode.value} hiScript=${autoHiScript.value} beam=B${beam.value} threads=${threads.value} lowCpu=${lowCpu.value} tinypar=${tinypar.value} " +
            "hi=${hiLoaded.value} en=${enLoaded.value} lid=${lidLoaded.value} rec=${isRecording.value} fileBusy=$isTranscribingFile batchBusy=${batchRunning.value}"

    private fun installCrashLogger() {
        DiagnosticsLogger.init(this)
        DiagnosticsLogger.installCrashHandler(this) { currentEngineStateSummary() }
        lastCrashLog.value = DiagnosticsLogger.readCrashLog(this)
        diagErrorCount.value = DiagnosticsLogger.errorCount
    }

    private fun logDiagError(tag: String, msg: String, err: Throwable? = null) {
        DiagnosticsLogger.error(tag, msg, err)
        diagErrorCount.value = DiagnosticsLogger.errorCount
    }

    private fun loadAllPrefs() {
        isDark.value = prefs.isDark
        themePreset.value = prefs.themePreset
        glassAlpha.value = prefs.glassAlpha
        animateWaves.value = prefs.animateWaves
        fontSize.value = prefs.fontSize
        langMode.value = prefs.langMode
        autoHiScript.value = prefs.autoHiScript
        beam.value = prefs.beam
        threads.value = prefs.threads
        lowCpu.value = prefs.lowCpu
        tinypar.value = prefs.tinypar
        silencePause.value = prefs.silencePause
        autoDraft.value = prefs.autoDraft
        keepScreenOn.value = prefs.keepScreenOn
        autoScroll.value = prefs.autoScroll
        autoCleanCache.value = prefs.autoCleanCache
        autoCheckUpdates.value = prefs.autoCheckUpdates
        autoStopMinutes.value = prefs.autoStopMinutes
        customFillers.value = prefs.customFillers
        smAutoDetect.value = prefs.smAutoDetect
        smVoiceCmd.value = prefs.smVoiceCmd
        smAutoSummary.value = prefs.smAutoSummary
        smAutoName.value = prefs.smAutoName
        smNumFormat.value = prefs.smNumFormat
        smBilingualSrt.value = prefs.smBilingualSrt
        smAppLock.value = prefs.smAppLock
        smWifiSync.value = prefs.smWifiSync
        smPcUrl.value = prefs.smPcUrl
        smBannedWords.value = prefs.smBannedWords
        showTelemetry.value = prefs.showTelemetry
        smartExtraFlags.clear(); smartExtraFlags.putAll(prefs.getSmartExtraMap())
        srtChars.value = prefs.srtChars
        copyFormat.value = prefs.copyFormat
        ctxTitle.value = prefs.ctxTitle
        ctxDesc.value = prefs.ctxDesc
        ctxCaption.value = prefs.ctxCaption
        ctxScore.value = prefs.ctxScore
        historyItems.clear(); historyItems.addAll(prefs.loadHistory())
        profiles.clear(); profiles.addAll(prefs.loadProfiles())
        dictionaryRules.clear(); dictionaryRules.addAll(prefs.loadDictionary())
        hasDraft.value = prefs.autoDraft && prefs.draftText.isNotBlank()
        applyKeepScreenOn(keepScreenOn.value)
    }

    private fun applyKeepScreenOn(on: Boolean) {
        if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == ACTION_WIDGET_RECORD) {
            if (isAppUnlocked.value && !isRecording.value) toggleRecord()
            return
        }
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri != null) {
            toast("Shared audio/video loaded!")
            handlePickedFile(uri)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun syncPackBadges() {
        hiLoaded.value = engine.isHiLoaded()
        enLoaded.value = engine.isEnLoaded()
        lidLoaded.value = engine.isLidLoaded()
    }

    private fun refreshCachedApks() {
        val (cnt, bytes) = AppUpdater.getCachedApksStats(this)
        cachedApksCount.value = cnt; cachedApksBytes.value = bytes
    }

    private fun getDisplayName(uri: Uri): String {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "audio_${batchSeq}"
        } catch (_: Throwable) { "audio_${batchSeq}" }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashLogger()
        prefs = StudioPrefs(this)
        loadAllPrefs()
        if (autoCleanCache.value) {
            try { File(cacheDir, "last_recording.wav").takeIf { it.exists() }?.delete() } catch (_: Throwable) {}
        }
        refreshCachedApks()
        if (smAppLock.value) {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            if (km.isDeviceSecure) {
                isAppUnlocked.value = false
                @Suppress("DEPRECATION")
                val lockIntent = km.createConfirmDeviceCredentialIntent("TinyASR Studio Lock", "Unlock your private transcripts")
                if (lockIntent != null) unlockLauncher.launch(lockIntent)
                else isAppUnlocked.value = true
            }
        }
        hasSavedBatchSession.value = File(filesDir, "last_batch_session.json").let { it.exists() && it.length() > 10L }
        val recFilter = IntentFilter().apply {
            addAction(RecordingService.BROADCAST_STOP)
            addAction(RecordingService.BROADCAST_PAUSE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stopRecReceiver, recFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(stopRecReceiver, recFilter)
        }
        engine = TinyAsrEngine(this).apply {
            ctxTitle = this@MainActivity.ctxTitle.value
            ctxDesc = this@MainActivity.ctxDesc.value
            ctxCaption = this@MainActivity.ctxCaption.value
            ctxScore = this@MainActivity.ctxScore.value
        }
        val ver = try { engine.version() } catch (_: Throwable) { 0 }
        status.value = "Ready (TinyASR v$ver · HI & EN Offline · ${threads.value}T)"

        // #1 Smart Auto-Detect Benchmark on launch if toggle enabled
        if (smAutoDetect.value) {
            lifecycleScope.launch {
                val r = SmartFeatures.runBenchmark(this@MainActivity)
                threads.value = r.threads; prefs.threads = r.threads; engine.setThreads(r.threads)
                beam.value = r.beam; prefs.beam = r.beam
                lowCpu.value = r.lowCpu; prefs.lowCpu = r.lowCpu
                smartBenchNote.value = "${r.tier} (${r.ms}ms · ${r.cores}C · ${"%.1f".format(r.ramGb)}GB) → Auto ${r.threads}T · B${r.beam}"
            }
        }
        // Lightweight 1.8s Live Telemetry Ticker (skips work when backgrounded — 0% idle battery!)
        lifecycleScope.launch {
            while (true) {
                if (showTelemetry.value && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                    updateAndroidTelemetry()
                }
                delay(1800)
            }
        }
        // Optional 24h silent update check
        if (autoCheckUpdates.value && System.currentTimeMillis() - prefs.lastUpdateCheckMs > 24L * 3600_000L) {
            lifecycleScope.launch {
                try {
                    val list = AppUpdater.fetchReleases()
                    prefs.lastUpdateCheckMs = System.currentTimeMillis()
                    releases.clear(); releases.addAll(list)
                    val latest = list.firstOrNull()
                    hasNewUpdateBadge.value = latest != null && AppUpdater.isNewerTag(latest.tag, BuildConfig.VERSION_NAME)
                } catch (_: Throwable) {}
            }
        }
        handleIncomingIntent(intent)

        setContent {
            StudioScreen(
                isDark = isDark.value,
                themePreset = themePreset.value,
                glassAlpha = glassAlpha.value,
                animateWaves = animateWaves.value,
                fontSize = fontSize.value,
                onToggleTheme = { isDark.value = !isDark.value; prefs.isDark = isDark.value },
                onSelectPreset = { themePreset.value = it; prefs.themePreset = it },
                onChangeAlpha = { glassAlpha.value = it; prefs.glassAlpha = it },
                onChangeFontSize = { fontSize.value = it; prefs.fontSize = it },
                onToggleAnimateWaves = { animateWaves.value = it; prefs.animateWaves = it },
                langMode = langMode.value,
                onSelectLang = { langMode.value = it; prefs.langMode = it },
                autoHiScript = autoHiScript.value,
                onSelectAutoHiScript = { autoHiScript.value = it; prefs.autoHiScript = it },
                beam = beam.value,
                onToggleBeam = { beam.value = if (beam.value <= 1) 4 else 1; prefs.beam = beam.value },
                onSelectBeam = { b -> beam.value = b; prefs.beam = b; toast("Beam set to B$b") },
                lowCpu = lowCpu.value,
                onToggleLowCpu = { lowCpu.value = it; prefs.lowCpu = it },
                threads = threads.value,
                onUpdateThreads = { threads.value = it; prefs.threads = it; engine.setThreads(it) },
                tinypar = tinypar.value,
                onToggleTinypar = { en -> tinypar.value = en; prefs.tinypar = en; lifecycleScope.launch { engine.setParagraphs(en) } },
                silencePause = silencePause.value,
                onToggleSilencePause = { silencePause.value = it; prefs.silencePause = it },
                autoDraft = autoDraft.value,
                onToggleAutoDraft = { autoDraft.value = it; prefs.autoDraft = it },
                keepScreenOn = keepScreenOn.value,
                onToggleKeepScreenOn = { keepScreenOn.value = it; prefs.keepScreenOn = it; applyKeepScreenOn(it) },
                autoScroll = autoScroll.value,
                onToggleAutoScroll = { autoScroll.value = it; prefs.autoScroll = it },
                autoCleanCache = autoCleanCache.value,
                onToggleAutoCleanCache = { autoCleanCache.value = it; prefs.autoCleanCache = it },
                autoCheckUpdates = autoCheckUpdates.value,
                onToggleAutoCheckUpdates = { autoCheckUpdates.value = it; prefs.autoCheckUpdates = it },
                autoStopMinutes = autoStopMinutes.value,
                onUpdateAutoStopMinutes = { autoStopMinutes.value = it; prefs.autoStopMinutes = it },
                customFillers = customFillers.value,
                onUpdateCustomFillers = { customFillers.value = it; prefs.customFillers = it },
                // 🧠 SMART Features
                smAutoDetect = smAutoDetect.value,
                onToggleSmAutoDetect = { smAutoDetect.value = it; prefs.smAutoDetect = it },
                smVoiceCmd = smVoiceCmd.value,
                onToggleSmVoiceCmd = { smVoiceCmd.value = it; prefs.smVoiceCmd = it },
                smAutoSummary = smAutoSummary.value,
                onToggleSmAutoSummary = { smAutoSummary.value = it; prefs.smAutoSummary = it },
                smAutoName = smAutoName.value,
                onToggleSmAutoName = { smAutoName.value = it; prefs.smAutoName = it },
                smNumFormat = smNumFormat.value,
                onToggleSmNumFormat = { smNumFormat.value = it; prefs.smNumFormat = it },
                smBilingualSrt = smBilingualSrt.value,
                onToggleSmBilingualSrt = { smBilingualSrt.value = it; prefs.smBilingualSrt = it },
                smAppLock = smAppLock.value,
                onToggleSmAppLock = { enabled ->
                    val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    if (enabled && !km.isDeviceSecure) toast("Set a phone PIN/Fingerprint first")
                    else { smAppLock.value = enabled; prefs.smAppLock = enabled; toast(if (enabled) "App Lock ON" else "App Lock OFF") }
                },
                smWifiSync = smWifiSync.value,
                onToggleSmWifiSync = { smWifiSync.value = it; prefs.smWifiSync = it },
                smPcUrl = smPcUrl.value,
                onUpdateSmPcUrl = { smPcUrl.value = it; prefs.smPcUrl = it },
                smBannedWords = smBannedWords.value,
                onUpdateSmBannedWords = { smBannedWords.value = it; prefs.smBannedWords = it },
                showTelemetry = showTelemetry.value,
                onToggleShowTelemetry = { showTelemetry.value = it; prefs.showTelemetry = it; if (it) updateAndroidTelemetry() },
                smartExtraFlags = smartExtraFlags.toMap(),
                onToggleSmartExtraFlag = { k, v ->
                    smartExtraFlags[k] = v
                    prefs.setSmartExtraFlag(k, v)
                    if (k == "tts" && !v) {
                        try { tts?.stop() } catch (_: Throwable) {}
                        isSpeaking.value = false
                    }
                },
                telRamText = telRamText.value,
                telTimeText = telTimeText.value,
                telWpmText = telWpmText.value,
                telMicText = telMicText.value,
                telMicState = telMicState.value,
                telVadState = telVadState.value,
                telBattText = telBattText.value,
                telCacheText = telCacheText.value,
                isSpeaking = isSpeaking.value,
                onToggleSpeak = { toggleReadAloud() },
                onShareQuoteCard = { shareQuoteCardPoster() },
                onBackupSettings = { backupFullSettingsJson() },
                onRestoreSettings = { backupRestorePicker.launch(arrayOf("application/json", "*/*")) },
                onAddBatchFolder = { batchFolderPicker.launch(null) },
                smartBenchNote = smartBenchNote.value,
                onRunSmartBenchmark = {
                    lifecycleScope.launch {
                        smartBenchNote.value = "Running 1s benchmark…"
                        val r = SmartFeatures.runBenchmark(this@MainActivity)
                        threads.value = r.threads; prefs.threads = r.threads; engine.setThreads(r.threads)
                        beam.value = r.beam; prefs.beam = r.beam
                        lowCpu.value = r.lowCpu; prefs.lowCpu = r.lowCpu
                        smartBenchNote.value = "${r.tier} (${r.ms}ms · ${r.cores}C · ${"%.1f".format(r.ramGb)}GB) → ${r.threads}T · B${r.beam}"
                        toast("Benchmark: ${r.tier} (${r.threads}T · B${r.beam})")
                    }
                },
                onSendToPcWifi = {
                    val txt = transcriptText.value
                    if (txt.isBlank()) toast("No transcript to send")
                    else if (smPcUrl.value.isBlank()) toast("Enter PC LAN URL in Settings → SMART")
                    else lifecycleScope.launch {
                        try {
                            val title = openedBatchId?.let { id -> batchEntries.find { it.id == id }?.name } ?: "Android Recording"
                            val msg = SmartFeatures.sendToPcWifi(smPcUrl.value, title, langMode.value, txt)
                            toast(msg)
                        } catch (ex: Throwable) { toast("Wi-Fi sync error: ${ex.message}") }
                    }
                },
                isAppUnlocked = isAppUnlocked.value,
                onRequestUnlock = {
                    val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                    @Suppress("DEPRECATION")
                    val li = km.createConfirmDeviceCredentialIntent("TinyASR Studio Lock", "Unlock your private transcripts")
                    if (li != null) unlockLauncher.launch(li) else isAppUnlocked.value = true
                },
                bookmarks = bookmarks,
                onAddBookmark = { sec, note ->
                    bookmarks.add(BookmarkItem(sec, note))
                    bookmarks.sortBy { it.timeSec }
                    toast("★ Bookmark added (included in .MD & .PDF)!")
                },
                onDeleteBookmark = { idx -> if (idx in bookmarks.indices) bookmarks.removeAt(idx) },
                hasSavedBatchSession = hasSavedBatchSession.value,
                onRestoreBatchSession = { restoreBatchSession() },
                onDismissBatchSession = {
                    try { File(filesDir, "last_batch_session.json").delete() } catch (_: Throwable) {}
                    hasSavedBatchSession.value = false
                },
                hasNewUpdateBadge = hasNewUpdateBadge.value,
                srtChars = srtChars.value,
                onUpdateSrtChars = { srtChars.value = it; prefs.srtChars = it },
                hiLoaded = hiLoaded.value,
                enLoaded = enLoaded.value,
                lidLoaded = lidLoaded.value,
                onPreloadBoth = {
                    lifecycleScope.launch {
                        status.value = "Preloading HI + EN packs…"
                        engine.preloadBoth(threads.value, tinypar.value)
                        syncPackBadges()
                        status.value = "HI & EN packs ready in RAM!"
                        toast("Both packs loaded!")
                    }
                },
                onFreeRam = { engine.freeRam(); syncPackBadges(); toast("Model RAM freed!") },
                onResetSettings = { prefs.resetDefaults(); loadAllPrefs(); toast("Settings reset!") },
                isRecording = isRecording.value,
                isRecPaused = isRecPaused.value,
                onToggleRecord = { toggleRecord() },
                onToggleRecPause = { toggleRecPauseInternal() },
                onPickFile = { filePicker.launch(arrayOf("audio/*", "video/*")) },
                onRerun = {
                    val dp = lastDiskPcm
                    val pcm = lastPcm
                    val uri = lastMediaUri
                    when {
                        dp != null && dp.file.exists() -> transcribeDiskPcm(dp)
                        pcm != null -> transcribePcm(pcm)
                        uri != null -> handlePickedFile(uri)
                        else -> toast("No audio loaded")
                    }
                },
                onRemoveMedia = { removeMedia() },
                onSaveWav = { lastWavFile?.let { shareFileTextOrInfo(it) } },
                hasWav = hasWav.value,
                hasMedia = hasMedia.value,
                onClear = {
                    try { tts?.stop() } catch (_: Throwable) {}; isSpeaking.value = false
                    words.clear(); transcriptText.value = ""; undoStack.clear(); redoStack.clear()
                    speedRtf.value = null; lidBadge.value = null; progress.value = 0f; openedBatchId = null
                    if (!hasMedia.value) durationSec.value = 0.0
                    status.value = "Cleared"
                },
                isPlaying = isPlaying.value,
                playerPosSec = playerPosSec.value,
                playerDurSec = playerDurSec.value,
                playbackSpeed = playbackSpeed.value,
                isLooping = isLooping.value,
                onPlayPause = { togglePlayPause() },
                onSeekSec = { seekPlayerTo(it) },
                onSkipSec = { d -> seekPlayerTo((playerPosSec.value + d).coerceIn(0.0, playerDurSec.value)) },
                onCycleSpeed = { cyclePlaybackSpeed() },
                onToggleLoop = { isLooping.value = !isLooping.value; mediaPlayer?.isLooping = isLooping.value },
                status = status.value,
                speedRtf = speedRtf.value,
                durationSec = durationSec.value,
                progress = progress.value,
                lidBadge = lidBadge.value,
                waveform = waveform.value,
                words = words,
                transcriptText = transcriptText.value,
                onUpdateText = { newTxt ->
                    if (newTxt != transcriptText.value) {
                        undoStack.add(transcriptText.value)
                        if (undoStack.size > 40) undoStack.removeAt(0)
                        redoStack.clear()
                        transcriptText.value = newTxt
                        if (prefs.autoDraft) prefs.draftText = newTxt
                    }
                },
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                onUndo = {
                    if (undoStack.isNotEmpty()) {
                        redoStack.add(transcriptText.value)
                        transcriptText.value = undoStack.removeAt(undoStack.lastIndex)
                    }
                },
                onRedo = {
                    if (redoStack.isNotEmpty()) {
                        undoStack.add(transcriptText.value)
                        transcriptText.value = redoStack.removeAt(redoStack.lastIndex)
                    }
                },
                romanize = romanize.value,
                onToggleRomanize = { romanize.value = !romanize.value },
                hasDraft = hasDraft.value,
                onRestoreDraft = { transcriptText.value = prefs.draftText; hasDraft.value = false; toast("Draft restored!") },
                onDismissDraft = { prefs.draftText = ""; hasDraft.value = false },
                copyFormat = copyFormat.value,
                onSelectCopyFormat = { copyFormat.value = it; prefs.copyFormat = it },
                onCopy = { fmt ->
                    val txt = when (fmt) {
                        "timed" -> ExportHelper.toTimedText(words, srtChars.value, romanize.value)
                        "md" -> ExportHelper.toMarkdown(words, langMode.value, srtChars.value, romanize.value, bookmarks)
                        "plain" -> if (romanize.value) ExportHelper.devanagariToRoman(transcriptText.value) else transcriptText.value
                        else -> fmt
                    }
                    copyText(txt)
                },
                onSaveHistory = { saveToHistory(transcriptText.value) },
                onExportExt = { ext, saveToFile -> exportTranscript(ext, saveToFile) },
                ctxTitle = ctxTitle.value,
                ctxDesc = ctxDesc.value,
                ctxCaption = ctxCaption.value,
                ctxScore = ctxScore.value,
                onApplyContext = { t, d, c, s ->
                    ctxTitle.value = t; ctxDesc.value = d; ctxCaption.value = c; ctxScore.value = s
                    prefs.ctxTitle = t; prefs.ctxDesc = d; prefs.ctxCaption = c; prefs.ctxScore = s
                    engine.ctxTitle = t; engine.ctxDesc = d; engine.ctxCaption = c; engine.ctxScore = s
                    toast("Context biasing saved & applied!")
                },
                onClearContext = {
                    ctxTitle.value = ""; ctxDesc.value = ""; ctxCaption.value = ""
                    prefs.ctxTitle = ""; prefs.ctxDesc = ""; prefs.ctxCaption = ""
                    engine.ctxTitle = ""; engine.ctxDesc = ""; engine.ctxCaption = ""
                    toast("Biasing cleared")
                },
                profiles = profiles,
                onSaveProfile = { nm, t, d, c, s ->
                    profiles.add(ContextProfile(nm, t, d, c, s))
                    prefs.saveProfiles(profiles)
                    toast("Saved profile '$nm'")
                },
                onDeleteProfile = { idx -> if (idx in profiles.indices) { profiles.removeAt(idx); prefs.saveProfiles(profiles) } },
                dictionaryRules = dictionaryRules,
                onAddDictionaryRule = { f, t ->
                    dictionaryRules.add(DictionaryRule(f, t))
                    prefs.saveDictionary(dictionaryRules)
                    toast("Rule added!")
                },
                onDeleteDictionaryRule = { idx ->
                    if (idx in dictionaryRules.indices) { dictionaryRules.removeAt(idx); prefs.saveDictionary(dictionaryRules) }
                },
                onApplyDictionaryNow = {
                    val fixed = ExportHelper.applyDictionary(transcriptText.value, dictionaryRules)
                    if (fixed != transcriptText.value) {
                        undoStack.add(transcriptText.value)
                        if (undoStack.size > 40) undoStack.removeAt(0)
                        redoStack.clear()
                        transcriptText.value = fixed
                        if (prefs.autoDraft) prefs.draftText = fixed
                    }
                    toast("Dictionary applied!")
                },
                historyItems = historyItems,
                onRestoreHistory = { transcriptText.value = it; toast("Restored!") },
                onClearHistory = { historyItems.clear(); prefs.saveHistory(historyItems); toast("History cleared") },
                batchItems = batchUi,
                batchRunning = batchRunning.value,
                onAddBatchFiles = { batchPicker.launch(arrayOf("audio/*", "video/*")) },
                onStartBatch = { runBatchQueue() },
                onRerunAllBatch = {
                    if (!batchRunning.value) {
                        var n = 0
                        batchEntries.forEach { if (it.uri != null && (it.status == "done" || it.status == "error")) { it.status = "queued"; it.progress = 0f; it.error = null; n++ } }
                        if (n > 0) { syncBatchUi(); runBatchQueue() } else toast("No audio-backed items to re-run")
                    }
                },
                onRenameBatch = { id, newName ->
                    batchEntries.find { it.id == id }?.let {
                        if (newName.isNotBlank()) { it.name = newName.trim(); saveBatchSession(); syncBatchUi(); toast("Renamed!") }
                    }
                },
                onShareBatchFile = { id, ext ->
                    batchEntries.find { it.id == id }?.let { e ->
                        val body = if (ext == "srt") ExportHelper.toSrt(e.words, srtChars.value, romanize.value) else e.text
                        if (body.isBlank()) toast("Empty transcript")
                        else startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${e.name}.$ext")
                            putExtra(Intent.EXTRA_TEXT, body)
                        }, "Share ${e.name}.$ext"))
                    }
                },
                onSetBatchLang = { id, l -> batchEntries.find { it.id == id }?.langOverride = l; syncBatchUi() },
                onRetryBatch = { id ->
                    batchEntries.find { it.id == id }?.let {
                        if (it.uri == null) { toast("Source audio not available for restored item"); return@let }
                        it.status = "queued"; it.progress = 0f; it.error = null
                    }
                    syncBatchUi()
                    runBatchQueue(onlyId = id)
                },
                onOpenBatch = { id ->
                    batchEntries.find { it.id == id }?.let { e ->
                        try { tts?.stop() } catch (_: Throwable) {}; isSpeaking.value = false
                        openedBatchId = id
                        progress.value = 0f
                        lastPcm = null; deleteLastDiskPcm(); lastWavFile = null; hasWav.value = false; hasMedia.value = e.uri != null
                        words.clear(); words.addAll(e.words); transcriptText.value = e.text
                        speedRtf.value = e.speedRtf
                        lidBadge.value = e.detectedLang.takeIf { it.isNotBlank() }?.uppercase()
                        waveform.value = List(44) { 0.1f }
                        status.value = "Batch: ${e.name}" + if (e.detectedLang.isNotBlank()) " (${e.detectedLang})" else ""
                        e.uri?.let { u ->
                            setupMediaPlayer(u)
                            durationSec.value = playerDurSec.value
                            lifecycleScope.launch {
                                try {
                                    val mySeq = ++pcmSeq
                                    val tmpPcm = File(cacheDir, "tinyasr_pcm_studio_$mySeq.i16")
                                    val dp = AudioHelper.decodeUriToDiskPcm(this@MainActivity, u, tmpPcm)
                                    if (openedBatchId == id && mySeq == pcmSeq) {
                                        deleteLastDiskPcm()
                                        lastDiskPcm = dp
                                        durationSec.value = dp.durationSec
                                        waveform.value = dp.peaks
                                    } else {
                                        tmpPcm.delete()
                                    }
                                } catch (_: Throwable) {}
                            }
                        }
                    }
                },
                onRemoveBatch = { id -> batchEntries.removeAll { it.id == id }; syncBatchUi() },
                onMergeBatch = {
                    val done = batchEntries.filter { it.status == "done" }
                    if (done.isNotEmpty()) {
                        transcriptText.value = done.joinToString("\n\n") { "=== ${it.name} (${it.detectedLang}) ===\n${it.text}" }
                        toast("Merged ${done.size} transcripts!")
                    }
                },
                onExportBatchZip = {
                    val done = batchEntries.filter { it.status == "done" }
                    if (done.isEmpty()) { toast("No completed batch files yet"); }
                    else {
                        val entries = done.map { Triple(it.name, it.text, ExportHelper.toSrt(it.words, srtChars.value, romanize.value)) }
                        pendingSaveBytes = ExportHelper.buildZipBytes(entries)
                        saveDocLauncher.launch("tinyasr-batch-${System.currentTimeMillis() / 1000}.zip")
                    }
                },
                onClearBatch = {
                    batchEntries.clear(); openedBatchId = null
                    try { File(filesDir, "last_batch_session.json").delete() } catch (_: Throwable) {}
                    hasSavedBatchSession.value = false
                    syncBatchUi()
                },
                releases = releases,
                checkingUpdates = checkingUpdates.value,
                updateError = updateError.value,
                downloadingTag = downloadingTag.value,
                downloadProgress = downloadProgress.value,
                onCheckUpdates = { checkForAppUpdates() },
                onInstallRelease = { downloadAndInstallRelease(it) },
                onShareAppLink = { rel ->
                    val msg = AppUpdater.buildShareMessage(rel ?: releases.firstOrNull())
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Download TinyASR Studio Android APK")
                        putExtra(Intent.EXTRA_TEXT, msg)
                    }, "Share TinyASR Studio Download Link"))
                },
                onCopyAppLink = { rel ->
                    val url = (rel ?: releases.firstOrNull())?.apkUrl?.takeIf { it.isNotBlank() }
                        ?: AppUpdater.LATEST_RELEASE_URL
                    copyText(url)
                    toast("Download link copied!")
                },
                cachedApksCount = cachedApksCount.value,
                cachedApksBytes = cachedApksBytes.value,
                onCleanApks = {
                    val r = AppUpdater.clearDownloadedApks(this)
                    refreshCachedApks()
                    toast(if (r > 0) "Cleaned $r APK(s)!" else "No cached APKs")
                },
                lastCrashLog = lastCrashLog.value,
                diagErrorCount = diagErrorCount.value,
                onBuildFullDiagReport = { DiagnosticsLogger.buildFullReport(this, currentEngineStateSummary()) },
                onCopyCrashLog = {
                    val report = DiagnosticsLogger.buildFullReport(this, currentEngineStateSummary())
                    copyText(report)
                    toast("Full diagnostics report copied!")
                },
                onShareDiagLog = {
                    val report = DiagnosticsLogger.buildFullReport(this, currentEngineStateSummary())
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "TinyASR Studio v${BuildConfig.VERSION_NAME} Diagnostics")
                        putExtra(Intent.EXTRA_TEXT, report)
                    }, "Share Diagnostics Log"))
                },
                onSaveDiagLog = {
                    pendingSaveBytes = null
                    pendingSaveContent = DiagnosticsLogger.buildFullReport(this, currentEngineStateSummary())
                    saveDocLauncher.launch("tinyasr-diagnostics-${System.currentTimeMillis() / 1000}.txt")
                },
                onClearCrashLog = {
                    DiagnosticsLogger.clearAll(this)
                    lastCrashLog.value = null
                    diagErrorCount.value = 0
                    toast("Diagnostics & crash logs cleared")
                },
            )
        }
    }

    // ---------------- Built-in Liquid Glass MediaPlayer ----------------
    private fun setupMediaPlayer(uri: Uri) {
        releasePlayer()
        try {
            lastMediaUri = uri
            val mp = MediaPlayer().apply {
                setDataSource(this@MainActivity, uri)
                isLooping = this@MainActivity.isLooping.value
                prepare()
            }
            mp.setOnCompletionListener { isPlaying.value = false; playerPosSec.value = 0.0 }
            mediaPlayer = mp
            playerDurSec.value = mp.duration / 1000.0
            playerPosSec.value = 0.0
            isPlaying.value = false
            startPlayerTicker()
        } catch (_: Throwable) {
            playerDurSec.value = 0.0
        }
    }

    private fun startPlayerTicker() {
        playerTicker?.cancel()
        playerTicker = lifecycleScope.launch {
            while (true) {
                val mp = mediaPlayer
                if (mp != null && isPlaying.value) {
                    try {
                        val pos = mp.currentPosition / 1000.0
                        if (abs(pos - playerPosSec.value) >= 0.06) playerPosSec.value = pos
                    } catch (_: Throwable) {}
                }
                delay(120)
            }
        }
    }

    private fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        try {
            if (mp.isPlaying) { mp.pause(); isPlaying.value = false }
            else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && playbackSpeed.value != 1f) {
                    mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed.value)
                }
                mp.start()
                isPlaying.value = true
            }
        } catch (_: Throwable) {}
    }

    private fun seekPlayerTo(sec: Double) {
        val mp = mediaPlayer ?: return
        try {
            mp.seekTo((sec * 1000.0).toInt().coerceIn(0, mp.duration))
            playerPosSec.value = sec
        } catch (_: Throwable) {}
    }

    private fun cyclePlaybackSpeed() {
        val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        val next = speeds[(speeds.indexOf(playbackSpeed.value) + 1) % speeds.size]
        playbackSpeed.value = next
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val mp = mediaPlayer ?: return
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(next)
                if (!wasPlaying) mp.pause()
            } catch (_: Throwable) {}
        }
    }

    private fun releasePlayer() {
        playerTicker?.cancel()
        try { mediaPlayer?.stop() } catch (_: Throwable) {}
        try { mediaPlayer?.release() } catch (_: Throwable) {}
        mediaPlayer = null
        isPlaying.value = false; playerPosSec.value = 0.0; playerDurSec.value = 0.0
    }

    // ---------------- Batch Queue ----------------
    private fun saveBatchSession() {
        try {
            val done = batchEntries.filter { it.status == "done" }
            if (done.isEmpty()) return
            val arr = JSONArray()
            for (e in done) {
                val wArr = JSONArray()
                for (w in e.words) wArr.put(org.json.JSONObject().put("text", w.text).put("start", w.start).put("end", w.end).put("join", w.join))
                arr.put(
                    org.json.JSONObject()
                        .put("name", e.name)
                        .put("langOverride", e.langOverride)
                        .put("detectedLang", e.detectedLang)
                        .put("speedRtf", e.speedRtf ?: 0.0)
                        .put("text", e.text)
                        .put("words", wArr)
                )
            }
            File(filesDir, "last_batch_session.json").writeText(arr.toString())
        } catch (_: Throwable) {}
    }

    private fun restoreBatchSession() {
        try {
            val f = File(filesDir, "last_batch_session.json")
            if (!f.exists()) return
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ws = mutableListOf<WordToken>()
                val wa = o.optJSONArray("words")
                if (wa != null) {
                    for (j in 0 until wa.length()) {
                        val wo = wa.getJSONObject(j)
                        ws.add(WordToken(wo.getString("text"), wo.optDouble("start", 0.0), wo.optDouble("end", 0.0), wo.optBoolean("join", false)))
                    }
                }
                batchEntries.add(
                    BatchEntry(
                        id = ++batchSeq, uri = null, name = o.optString("name", "saved_$i"),
                        langOverride = o.optString("langOverride", "auto"), status = "done", progress = 1f,
                        detectedLang = o.optString("detectedLang", ""),
                        speedRtf = o.optDouble("speedRtf", 0.0).takeIf { it > 0.0 },
                        words = ws, text = o.optString("text", ""),
                    )
                )
            }
            hasSavedBatchSession.value = false
            syncBatchUi()
            toast("Restored ${arr.length()} batch transcript(s)!")
        } catch (ex: Throwable) { toast("Restore error: ${ex.message}") }
    }

    private fun updateAndroidTelemetry() {
        try {
            val rt = Runtime.getRuntime()
            val jvmUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
            val nativeMb = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)
            val mi = ActivityManager.MemoryInfo()
            (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            val freeGb = mi.availMem / (1024.0 * 1024.0 * 1024.0)
            val totGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0)
            telRamText.value = "RAM ${jvmUsedMb + nativeMb}MB · %.1f/%.1fG".format(freeGb, totGb)

            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                when (pm.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_MODERATE -> " WARM"
                    PowerManager.THERMAL_STATUS_SEVERE, PowerManager.THERMAL_STATUS_CRITICAL, PowerManager.THERMAL_STATUS_EMERGENCY -> " HOT!"
                    else -> ""
                }
            } else ""
            telBattText.value = if (pct in 0..100) "🔋$pct%$thermal" else ""

            // Disk cache size checked on Dispatchers.IO only every ~14s (zero Main-Thread jank!)
            if (telTickCount++ % 8 == 0) {
                lifecycleScope.launch(Dispatchers.IO) {
                    val cacheMb = (cacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L) / (1024.0 * 1024.0)
                    val apkMb = cachedApksBytes.value / (1024.0 * 1024.0)
                    withContext(Dispatchers.Main) { telCacheText.value = "Cache %.1fM · APK %.0fM".format(cacheMb, apkMb) }
                }
            }

            // Cached word count (zero regex split when text length unchanged!)
            val curLen = transcriptText.value.length
            if (curLen != lastWcTextLen) {
                lastWcTextLen = curLen
                lastWcCached = if (curLen == 0) 0 else transcriptText.value.split(Regex("""\s+""")).count { it.isNotBlank() }
            }
            val dur = if (isRecording.value && recStartMsForWpm > 0L) (System.currentTimeMillis() - recStartMsForWpm) / 1000.0 else durationSec.value
            val wpm = if (dur > 2.0) ((lastWcCached / dur) * 60.0).toInt() else 0
            telWpmText.value = if (wpm > 0) "${lastWcCached}w · $wpm WPM" else "${lastWcCached}w"
            if (!isRecording.value) { telMicText.value = "Mic Idle"; telMicState.value = "idle"; if (progress.value <= 0f) telVadState.value = "idle" }
        } catch (_: Throwable) {}
    }

    private fun syncBatchUi() {
        batchUi.clear()
        batchUi.addAll(batchEntries.map { BatchItemUi(it.id, it.name, it.status, it.progress, it.langOverride, it.detectedLang, it.speedRtf, it.elapsedSec, it.text, it.error, it.uri != null) })
    }

    private fun runBatchQueue(onlyId: Int? = null) {
        if (batchRunning.value) return
        batchRunning.value = true
        lifecycleScope.launch {
            for (e in batchEntries.toList()) {
                if (onlyId != null) {
                    if (e.id != onlyId) continue
                } else if (e.status != "queued") {
                    continue
                }
                val u = e.uri ?: continue
                e.status = "running"; e.progress = 0f; e.error = null; syncBatchUi()
                val batchPcmFile = File(cacheDir, "tinyasr_pcm_batch.i16")
                try {
                    val dp = AudioHelper.decodeUriToDiskPcm(this@MainActivity, u, batchPcmFile)
                    val chosen = if (e.langOverride == "auto") {
                        val det = engine.detectLanguageFromDisk(dp)
                        if (det?.first == "en") "en" else autoHiScript.value
                    } else e.langOverride
                    e.detectedLang = chosen
                    val collected = mutableListOf<WordToken>()
                    val bt0 = System.nanoTime()
                    var lastBatchUiMs = 0L
                    var lastBatchPct = -1
                    val rtf = engine.transcribeDiskPcm(
                        diskPcm = dp, lang = chosen, beam = beam.value,
                        onProgress = { p ->
                            e.progress = p
                            val nowMs = android.os.SystemClock.elapsedRealtime()
                            val pct = (p * 100f).toInt()
                            if (pct >= 100 || (pct != lastBatchPct && nowMs - lastBatchUiMs >= 120L)) {
                                lastBatchUiMs = nowMs
                                lastBatchPct = pct
                                runOnUiThread { syncBatchUi() }
                            }
                        },
                        onWords = { collected.addAll(it) },
                    )
                    e.elapsedSec = (System.nanoTime() - bt0) / 1e9
                    e.words = collected
                    val rawTxt = ExportHelper.wordsToText(collected)
                    var processed = if (dictionaryRules.isNotEmpty()) ExportHelper.applyDictionary(rawTxt, dictionaryRules) else rawTxt
                    if (smVoiceCmd.value) processed = SmartFeatures.applyVoiceCommands(processed)
                    if (smNumFormat.value) processed = SmartFeatures.formatNumbersUrls(processed)
                    e.text = processed
                    e.speedRtf = rtf
                    e.status = "done"; e.progress = 1f
                    if (openedBatchId == e.id) {
                        words.clear(); words.addAll(e.words); transcriptText.value = e.text
                        speedRtf.value = rtf; lidBadge.value = chosen.uppercase()
                        status.value = "Batch: ${e.name} ($chosen) · ${"%.1f".format(rtf)}× RT"
                    }
                } catch (ex: Throwable) {
                    logDiagError("batch", "File failed: ${e.name}", ex)
                    e.status = "error"; e.error = ex.message ?: "Failed"
                } finally {
                    try { batchPcmFile.delete() } catch (_: Throwable) {}
                }
                syncPackBadges(); syncBatchUi()
            }
            saveBatchSession()
            batchRunning.value = false
            toast("Batch queue completed!")
        }
    }

    // ---------------- Recording, File Upload & Re-run ----------------
    private fun toggleRecord() {
        if (isRecording.value) { isRecording.value = false; return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO); return
        }
        startLiveRecording()
    }

    private fun startLiveRecording() {
        releasePlayer()
        isRecording.value = true
        isRecPaused.value = false
        try {
            val svc = Intent(this, RecordingService::class.java).setAction(RecordingService.ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc) else startService(svc)
        } catch (_: Throwable) {}
        status.value = "Preparing model…"
        words.clear(); transcriptText.value = ""; lidBadge.value = null
        recordJob = lifecycleScope.launch(Dispatchers.IO) {
            var recorder: android.media.AudioRecord? = null
            var session = 0L
            val chunks = ArrayList<FloatArray>()
            var totalSamples = 0
            var silenceStart = 0L
            try {
                val activeLang = if (langMode.value == "auto") autoHiScript.value else langMode.value
                val pack = if (activeLang == "en") "en" else "hi"
                withContext(Dispatchers.Main) { status.value = "Loading $pack model…" }
                val ok = engine.loadPack(pack, threads.value, tinypar.value)
                withContext(Dispatchers.Main) { syncPackBadges() }
                if (!ok) {
                    withContext(Dispatchers.Main) { isRecording.value = false; status.value = engine.lastError ?: "Load failed" }
                    return@launch
                }
                session = engine.startSession(activeLang, beam.value, lowCpu.value)
                if (session == 0L) {
                    withContext(Dispatchers.Main) { isRecording.value = false; status.value = engine.nativeError().ifBlank { "Session failed" } }
                    return@launch
                }
                recorder = AudioHelper.createMicRecorder()
                val audioMgr = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                @Suppress("DEPRECATION")
                try { audioMgr.requestAudioFocus(audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) } catch (_: Throwable) {}
                val shortBuf = ShortArray(640)
                val localWave = MutableList(44) { 0.1f }
                var lastWaveUiMs = 0L
                val recStartMs = System.currentTimeMillis()
                recStartMsForWpm = recStartMs
                recorder.startRecording()
                withContext(Dispatchers.Main) { status.value = "● Listening ($activeLang)…" }

                while (isRecording.value) {
                    if (autoStopMinutes.value > 0 && System.currentTimeMillis() - recStartMs >= autoStopMinutes.value * 60_000L) {
                        withContext(Dispatchers.Main) { toast("Auto-stop timer (${autoStopMinutes.value}m) reached!") }
                        isRecording.value = false
                        break
                    }
                    val n = recorder.read(shortBuf, 0, shortBuf.size)
                    if (n < 0) { withContext(Dispatchers.Main) { status.value = "Mic read error: $n" }; break }
                    if (n == 0) continue
                    val fChunk = FloatArray(n)
                    var peak = 0f
                    for (i in 0 until n) {
                        val v = shortBuf[i] / 32768f
                        fChunk[i] = v
                        val av = abs(v); if (av > peak) peak = av
                    }
                    if (isRecPaused.value) {
                        withContext(Dispatchers.Main) { telVadState.value = "pause" }
                        continue
                    }
                    // Optional Silence Auto-Pause
                    if (silencePause.value) {
                        if (peak < 0.008f) {
                            if (silenceStart == 0L) silenceStart = System.currentTimeMillis()
                            if (System.currentTimeMillis() - silenceStart > 3000L) {
                                withContext(Dispatchers.Main) { telVadState.value = "pause" }
                                continue
                            }
                        } else {
                            silenceStart = 0L
                        }
                    }
                    chunks.add(fChunk); totalSamples += n
                    parseSessionEvents(engine.pushSessionAudio(session, fChunk))
                    localWave.removeAt(0); localWave.add((peak * 4f).coerceIn(0.08f, 1f))
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastWaveUiMs >= 80L) {
                        lastWaveUiMs = nowMs
                        val db = if (peak > 1e-5f) (20.0 * kotlin.math.log10(peak.toDouble())) else -90.0
                        val wc = localWave.toList()
                        withContext(Dispatchers.Main) {
                            waveform.value = wc
                            telMicText.value = when {
                                db >= -1.5 -> "Mic %.0fdB CLIP!".format(db)
                                db < -45.0 -> "Mic %.0fdB LOW".format(db)
                                else -> "Mic %.0fdB".format(db)
                            }
                            telMicState.value = when { db >= -1.5 -> "crit"; db < -45.0 -> "warn"; else -> "ok" }
                            telVadState.value = if (db > -45.0) "speak" else "silence"
                        }
                    }
                }
                parseSessionEvents(engine.finishSession(session))
            } catch (e: Throwable) {
                logDiagError("mic", "Recording error", e)
                withContext(Dispatchers.Main) { isRecording.value = false; status.value = "Mic error: ${e.message}" }
            } finally {
                isRecPaused.value = false
                try {
                    val audioMgr = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    @Suppress("DEPRECATION")
                    audioMgr.abandonAudioFocus(audioFocusListener)
                } catch (_: Throwable) {}
                try { startService(Intent(this@MainActivity, RecordingService::class.java).setAction(RecordingService.ACTION_STOP)) } catch (_: Throwable) {}
                try { if (recorder != null && recorder.recordingState == android.media.AudioRecord.RECORDSTATE_RECORDING) recorder.stop() } catch (_: Throwable) {}
                try { recorder?.release() } catch (_: Throwable) {}
                try { if (session != 0L) engine.freeSession(session) } catch (_: Throwable) {}
                if (totalSamples > 0) {
                    val arr = FloatArray(totalSamples)
                    var off = 0
                    for (c in chunks) { c.copyInto(arr, off); off += c.size }
                    chunks.clear()
                    lastPcm = arr
                    val wavOut = File(cacheDir, "last_recording.wav")
                    try {
                        AudioHelper.saveWavFile(arr, wavOut)
                        lastWavFile = wavOut
                    } catch (_: Throwable) {}
                    val peaks = AudioHelper.computeRmsPeaks(arr, 44)
                    withContext(Dispatchers.Main) {
                        deleteLastDiskPcm()
                        hasMedia.value = true; hasWav.value = lastWavFile != null
                        durationSec.value = arr.size / 16000.0; waveform.value = peaks
                        lastWavFile?.let { setupMediaPlayer(Uri.fromFile(it)) }
                        if (prefs.autoDraft && transcriptText.value.isNotBlank()) prefs.draftText = transcriptText.value
                        status.value = "Stopped (%.1fs)".format(durationSec.value)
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
            var partialStr = ""; var sawPartial = false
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
                            if (prefs.autoDraft) prefs.draftText = transcriptText.value
                        }
                        sawPartial = false
                    }
                    "partial" -> {
                        val sb = StringBuilder()
                        listOf("open", "tail").forEach { key ->
                            val a = ev.optJSONArray(key) ?: return@forEach
                            for (j in 0 until a.length()) {
                                val w = a.getJSONObject(j)
                                if (sb.isNotEmpty() && !w.optBoolean("join", false)) sb.append(' ')
                                sb.append(w.getString("text"))
                            }
                        }
                        partialStr = sb.toString(); sawPartial = true
                    }
                }
            }
            if (sawPartial) {
                withContext(Dispatchers.Main) {
                    val base = ExportHelper.wordsToText(words)
                    transcriptText.value = if (base.isBlank()) partialStr else if (partialStr.isBlank()) base else "$base $partialStr"
                }
            }
        } catch (_: Throwable) {}
    }

    private fun deleteLastDiskPcm() {
        val old = lastDiskPcm?.file
        lastDiskPcm = null
        if (old != null && old.absolutePath != activePcmPath) {
            try { if (old.exists()) old.delete() } catch (_: Throwable) {}
        }
    }

    private fun handlePickedFile(uri: Uri) {
        openedBatchId = null
        val mySeq = ++pcmSeq
        lifecycleScope.launch {
            val dt0 = System.nanoTime()
            val decodeTicker = lifecycleScope.launch {
                while (true) {
                    val el = (System.nanoTime() - dt0) / 1e9
                    status.value = "Decoding audio… %.0fs".format(el)
                    telTimeText.value = "Decoding %.0fs…".format(el)
                    delay(500)
                }
            }
            val tmpPcm = File(cacheDir, "tinyasr_pcm_studio_$mySeq.i16")
            try {
                status.value = "Decoding audio (low-RAM)…"; progress.value = 0.04f; telVadState.value = "pause"
                val dp = AudioHelper.decodeUriToDiskPcm(this@MainActivity, uri, tmpPcm)
                decodeTicker.cancel()
                if (mySeq != pcmSeq) {
                    try { tmpPcm.delete() } catch (_: Throwable) {}
                    return@launch
                }
                lastDecodeSec = (System.nanoTime() - dt0) / 1e9
                deleteLastDiskPcm()
                lastPcm = null; lastDiskPcm = dp; lastWavFile = null; hasWav.value = false; hasMedia.value = true
                durationSec.value = dp.durationSec
                waveform.value = dp.peaks
                setupMediaPlayer(uri)
                transcribeDiskPcm(dp)
            } catch (e: Throwable) {
                decodeTicker.cancel()
                try { tmpPcm.delete() } catch (_: Throwable) {}
                logDiagError("decode", "Decode failed", e)
                if (mySeq == pcmSeq) {
                    status.value = "Decode error: ${e.message}"; progress.value = 0f; telVadState.value = "idle"
                }
            }
        }
    }

    private fun transcribeDiskPcm(dp: DiskPcm) {
        if (isTranscribingFile) { toast("Already transcribing a file"); return }
        lifecycleScope.launch {
            isTranscribingFile = true
            activePcmPath = dp.file.absolutePath
            try {
                words.clear(); transcriptText.value = ""; lidBadge.value = null
                val audioSec = dp.durationSec
                val chosenLang = if (langMode.value == "auto") {
                    status.value = "Detecting Hindi / English…"
                    val det = engine.detectLanguageFromDisk(dp)
                    syncPackBadges()
                    if (det != null) {
                        val pct = (det.second * 100).toInt()
                        lidBadge.value = "${det.first.uppercase()} $pct%"
                        if (det.first == "en") "en" else autoHiScript.value
                    } else autoHiScript.value
                } else langMode.value
                status.value = "Transcribing ($chosenLang · ${threads.value}T · B${beam.value})…"
                val t0 = System.nanoTime()
                telVadState.value = "pause"
                val rtf = engine.transcribeDiskPcm(
                    diskPcm = dp, lang = chosenLang, beam = beam.value,
                    onProgress = { p ->
                        progress.value = p
                        val pct = (p * 100f).toInt().coerceIn(0, 100)
                        val el = (System.nanoTime() - t0) / 1e9
                        val eta = if (p > 0.04f) el * (1f - p) / p else 0.0
                        val liveRtf = if (el > 0.2) (audioSec * p) / el else 0.0
                        val elStr = "%.1f".format(el)
                        val etaTxt = if (eta > 0.2) " · ETA ~${"%.0f".format(eta)}s" else ""
                        runOnUiThread {
                            if (liveRtf > 0) speedRtf.value = liveRtf
                            status.value = "Transcribing $pct% · ${elStr}s$etaTxt"
                            telTimeText.value = "$pct% · ${elStr}s$etaTxt"
                        }
                    },
                    onWords = { newWs ->
                        runOnUiThread {
                            words.addAll(newWs)
                            transcriptText.value = ExportHelper.wordsToText(words)
                            if (prefs.autoDraft) prefs.draftText = transcriptText.value
                        }
                    },
                )
                val asrSec = (System.nanoTime() - t0) / 1e9
                val totalSec = lastDecodeSec + asrSec
                syncPackBadges()
                if (dictionaryRules.isNotEmpty()) {
                    transcriptText.value = ExportHelper.applyDictionary(transcriptText.value, dictionaryRules)
                }
                if (smVoiceCmd.value) transcriptText.value = SmartFeatures.applyVoiceCommands(transcriptText.value)
                if (smNumFormat.value) transcriptText.value = SmartFeatures.formatNumbersUrls(transcriptText.value)
                speedRtf.value = rtf
                telTimeText.value = if (lastDecodeSec > 0.05) "Dec %.1fs · ASR %.1fs · Tot %.1fs".format(lastDecodeSec, asrSec, totalSec) else "Took %.1fs".format(asrSec)
                status.value = "Done ($chosenLang) · %.1f× RT · %.1fs took".format(rtf, totalSec)
                progress.value = 0f; telVadState.value = "idle"; lastDecodeSec = 0.0
            } catch (e: Throwable) {
                logDiagError("asr_disk", "Transcription failed", e)
                status.value = "Error: ${e.message}"; progress.value = 0f; telVadState.value = "idle"
            } finally {
                isTranscribingFile = false
                activePcmPath = null
                if (lastDiskPcm?.file?.absolutePath != dp.file.absolutePath) {
                    try { if (dp.file.exists()) dp.file.delete() } catch (_: Throwable) {}
                }
            }
        }
    }

    private fun transcribePcm(pcm: FloatArray) {
        lifecycleScope.launch {
            isTranscribingFile = true
            try {
                words.clear(); transcriptText.value = ""; lidBadge.value = null
                val audioSec = pcm.size / 16000.0
                val chosenLang = if (langMode.value == "auto") {
                    status.value = "Detecting Hindi / English…"
                    val det = engine.detectLanguage(pcm)
                    syncPackBadges()
                    if (det != null) {
                        val pct = (det.second * 100).toInt()
                        lidBadge.value = "${det.first.uppercase()} $pct%"
                        if (det.first == "en") "en" else autoHiScript.value
                    } else autoHiScript.value
                } else langMode.value
                status.value = "Transcribing ($chosenLang · ${threads.value}T · B${beam.value})…"
                val t0 = System.nanoTime()
                telVadState.value = "pause"
                val rtf = engine.transcribeFile(
                    pcm16k = pcm, lang = chosenLang, beam = beam.value,
                    onProgress = { p ->
                        progress.value = p
                        val pct = (p * 100f).toInt().coerceIn(0, 100)
                        val el = (System.nanoTime() - t0) / 1e9
                        val eta = if (p > 0.04f) el * (1f - p) / p else 0.0
                        val liveRtf = if (el > 0.2) (audioSec * p) / el else 0.0
                        val elStr = "%.1f".format(el)
                        val etaTxt = if (eta > 0.2) " · ETA ~${"%.0f".format(eta)}s" else ""
                        runOnUiThread {
                            if (liveRtf > 0) speedRtf.value = liveRtf
                            status.value = "Transcribing $pct% · ${elStr}s$etaTxt"
                            telTimeText.value = "$pct% · ${elStr}s$etaTxt"
                        }
                    },
                    onWords = { newWs ->
                        runOnUiThread {
                            words.addAll(newWs)
                            transcriptText.value = ExportHelper.wordsToText(words)
                            if (prefs.autoDraft) prefs.draftText = transcriptText.value
                        }
                    },
                )
                val asrSec = (System.nanoTime() - t0) / 1e9
                val totalSec = lastDecodeSec + asrSec
                syncPackBadges()
                if (dictionaryRules.isNotEmpty()) {
                    transcriptText.value = ExportHelper.applyDictionary(transcriptText.value, dictionaryRules)
                }
                if (smVoiceCmd.value) transcriptText.value = SmartFeatures.applyVoiceCommands(transcriptText.value)
                if (smNumFormat.value) transcriptText.value = SmartFeatures.formatNumbersUrls(transcriptText.value)
                speedRtf.value = rtf
                telTimeText.value = if (lastDecodeSec > 0.05) "Dec %.1fs · ASR %.1fs · Tot %.1fs".format(lastDecodeSec, asrSec, totalSec) else "Took %.1fs".format(asrSec)
                status.value = "Done ($chosenLang) · %.1f× RT · %.1fs took".format(rtf, totalSec)
                progress.value = 0f; telVadState.value = "idle"; lastDecodeSec = 0.0
            } catch (e: Throwable) { logDiagError("asr_pcm", "Transcription failed", e); status.value = "Error: ${e.message}"; progress.value = 0f; telVadState.value = "idle" }
            finally { isTranscribingFile = false }
        }
    }

    private fun removeMedia() {
        releasePlayer()
        openedBatchId = null
        deleteLastDiskPcm()
        lastPcm = null; lastWavFile = null; lastMediaUri = null
        hasMedia.value = false; hasWav.value = false; durationSec.value = 0.0; progress.value = 0f
        lidBadge.value = null; waveform.value = List(44) { 0.1f }
        status.value = "Media removed"; toast("Removed")
    }

    private fun smartOutName(ext: String): String =
        if (smAutoName.value && transcriptText.value.isNotBlank()) SmartFeatures.suggestFilename(transcriptText.value, ext)
        else "tinyasr-${System.currentTimeMillis() / 1000}.$ext"

    private fun exportTranscript(ext: String, saveToFile: Boolean) {
        if (ext == "pdf") {
            val txt = if (romanize.value) ExportHelper.devanagariToRoman(transcriptText.value) else transcriptText.value
            if (txt.isBlank()) { toast("Nothing to export"); return }
            try {
                pendingSaveBytes = PdfHelper.buildTranscriptPdfBytes(
                    title = "TinyASR Studio Transcript",
                    lang = langMode.value,
                    durationSec = durationSec.value,
                    text = txt,
                    bookmarks = bookmarks.toList(),
                )
                pendingSaveContent = ""
                saveDocLauncher.launch(smartOutName("pdf"))
            } catch (e: Throwable) { toast("PDF error: ${e.message}") }
            return
        }
        val text = when (ext) {
            "srt" -> if (smBilingualSrt.value) SmartFeatures.toBilingualSrt(words, srtChars.value) else ExportHelper.toSrt(words, srtChars.value, romanize.value)
            "dual_srt" -> SmartFeatures.toBilingualSrt(words, srtChars.value)
            "vtt" -> ExportHelper.toVtt(words, srtChars.value, romanize.value)
            "lrc" -> ExportHelper.toLrc(words, srtChars.value, romanize.value)
            "md" -> ExportHelper.toMarkdown(words, langMode.value, srtChars.value, romanize.value, bookmarks)
            "json" -> ExportHelper.toJson(words, langMode.value, durationSec.value, speedRtf.value, romanize.value)
            else -> if (romanize.value) ExportHelper.devanagariToRoman(transcriptText.value) else transcriptText.value
        }
        if (text.isBlank()) { toast("Nothing to export"); return }
        if (saveToFile) {
            pendingSaveBytes = null
            pendingSaveContent = text
            val realExt = if (ext == "dual_srt") "bilingual.srt" else ext
            saveDocLauncher.launch(smartOutName(realExt))
        } else {
            val mime = if (ext == "json") "application/json" else "text/plain"
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_TEXT, text) }, "Export .$ext"))
        }
    }

    private fun shareFileTextOrInfo(file: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val i = Intent(Intent.ACTION_SEND).apply { type = "audio/wav"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            startActivity(Intent.createChooser(i, "Save / Share WAV"))
        } catch (e: Throwable) { toast("WAV share error: ${e.message}") }
    }

    private fun checkForAppUpdates() {
        lifecycleScope.launch {
            checkingUpdates.value = true; updateError.value = null
            try {
                val list = AppUpdater.fetchReleases()
                releases.clear(); releases.addAll(list)
                toast(if (list.isEmpty()) "No releases found" else "Found ${list.size} version(s)!")
            } catch (e: Exception) { logDiagError("updater", "Check updates failed", e); updateError.value = e.message }
            finally { checkingUpdates.value = false }
        }
    }

    private fun downloadAndInstallRelease(release: AppRelease) {
        lifecycleScope.launch {
            downloadingTag.value = release.tag; downloadProgress.value = 0f
            try {
                val apkFile = AppUpdater.downloadApk(this@MainActivity, release) { frac, _, _ ->
                    runOnUiThread { downloadProgress.value = frac }
                }
                refreshCachedApks()
                toast("Opening installer for ${release.tag}…")
                AppUpdater.installApk(this@MainActivity, apkFile)
            } catch (e: Exception) {
                logDiagError("updater", "Download failed for ${release.tag}", e)
                refreshCachedApks(); updateError.value = "Download error: ${e.message}"
            } finally { downloadingTag.value = null }
        }
    }

    private fun saveToHistory(text: String) {
        if (text.isBlank()) { toast("Nothing to save yet"); return }
        historyItems.add(0, text)
        if (historyItems.size > 40) historyItems.removeAt(historyItems.lastIndex)
        prefs.saveHistory(historyItems)
        toast("Saved to history!")
    }

    private fun copyText(text: String) {
        if (text.isBlank()) { toast("Nothing to copy yet"); return }
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("TinyASR", text))
        toast("Copied!")
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun toggleReadAloud() {
        val txt = if (romanize.value) ExportHelper.devanagariToRoman(transcriptText.value) else transcriptText.value
        if (isSpeaking.value) {
            try { tts?.stop() } catch (_: Throwable) {}
            isSpeaking.value = false
            return
        }
        if (txt.isBlank()) { toast("Nothing to read"); return }
        if (tts == null) {
            tts = TextToSpeech(this) { st ->
                if (st == TextToSpeech.SUCCESS) speakNow(txt)
                else runOnUiThread { toast("TTS engine unavailable") }
            }
        } else speakNow(txt)
    }

    private fun speakNow(txt: String) {
        if (smartExtraFlags["tts"] == false) { isSpeaking.value = false; return }
        val loc = if (txt.any { it in '\u0900'..'\u097F' }) java.util.Locale("hi", "IN") else java.util.Locale.ENGLISH
        try {
            tts?.language = loc
            tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) { runOnUiThread { isSpeaking.value = true } }
                override fun onDone(id: String?) { runOnUiThread { isSpeaking.value = false } }
                @Deprecated("Deprecated")
                override fun onError(id: String?) { runOnUiThread { isSpeaking.value = false } }
            })
            tts?.speak(txt.take(3800), TextToSpeech.QUEUE_FLUSH, null, "tinyasr_tts")
        } catch (e: Throwable) { toast("TTS error: ${e.message}") }
    }

    private fun shareQuoteCardPoster() {
        val txt = if (romanize.value) ExportHelper.devanagariToRoman(transcriptText.value) else transcriptText.value
        if (txt.isBlank()) { toast("Nothing to create poster from"); return }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val outFile = SmartFeatures.renderQuoteCardPng(txt, File(cacheDir, "tinyasr_quote_card.png"))
                withContext(Dispatchers.Main) {
                    val uri = androidx.core.content.FileProvider.getUriForFile(this@MainActivity, "${packageName}.fileprovider", outFile)
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, "Share Quote Card Poster"))
                }
            } catch (e: Throwable) { withContext(Dispatchers.Main) { toast("Poster error: ${e.message}") } }
        }
    }

    private fun backupFullSettingsJson() {
        try {
            val root = org.json.JSONObject()
                .put("app", "TinyASR Studio Android")
                .put("themePreset", themePreset.value)
                .put("isDark", isDark.value)
                .put("langMode", langMode.value)
                .put("autoHiScript", autoHiScript.value)
                .put("beam", beam.value)
                .put("threads", threads.value)
                .put("lowCpu", lowCpu.value)
                .put("tinypar", tinypar.value)
                .put("silencePause", silencePause.value)
                .put("autoDraft", autoDraft.value)
                .put("keepScreenOn", keepScreenOn.value)
                .put("autoScroll", autoScroll.value)
                .put("autoCleanCache", autoCleanCache.value)
                .put("autoCheckUpdates", autoCheckUpdates.value)
                .put("autoStopMinutes", autoStopMinutes.value)
                .put("srtChars", srtChars.value)
                .put("srtDur", prefs.srtDur.toDouble())
                .put("fontSize", fontSize.value.toDouble())
                .put("glassAlpha", glassAlpha.value.toDouble())
                .put("animateWaves", animateWaves.value)
                .put("copyFormat", copyFormat.value)
                .put("customFillers", customFillers.value)
                .put("smAutoDetect", smAutoDetect.value)
                .put("smAutoSummary", smAutoSummary.value)
                .put("smAppLock", smAppLock.value)
                .put("smBannedWords", smBannedWords.value)
                .put("smAutoName", smAutoName.value)
                .put("smNumFormat", smNumFormat.value)
                .put("smBilingualSrt", smBilingualSrt.value)
                .put("smVoiceCmd", smVoiceCmd.value)
                .put("smWifiSync", smWifiSync.value)
                .put("showTelemetry", showTelemetry.value)
                .put("smPcUrl", smPcUrl.value)
                .put("smartExtraFlags", org.json.JSONObject().apply {
                    smartExtraFlags.forEach { (k, v) -> put(k, v) }
                })
                .put("dictionary", org.json.JSONArray().apply { dictionaryRules.forEach { put(org.json.JSONObject().put("from", it.from).put("to", it.to)) } })
                .put("profiles", org.json.JSONArray().apply { profiles.forEach { put(org.json.JSONObject().put("name", it.name).put("title", it.title).put("desc", it.desc).put("caption", it.caption).put("score", it.score.toDouble())) } })
            pendingSaveBytes = null
            pendingSaveContent = root.toString(2)
            saveDocLauncher.launch("tinyasr-settings-backup.json")
        } catch (e: Throwable) { toast("Backup error: ${e.message}") }
    }

    private fun restoreFullSettingsJson(uri: Uri) {
        try {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
            val o = org.json.JSONObject(raw)
            if (o.has("themePreset")) { themePreset.value = o.getString("themePreset"); prefs.themePreset = themePreset.value }
            if (o.has("isDark")) { isDark.value = o.getBoolean("isDark"); prefs.isDark = isDark.value }
            if (o.has("langMode")) { langMode.value = o.getString("langMode"); prefs.langMode = langMode.value }
            if (o.has("autoHiScript")) { autoHiScript.value = o.getString("autoHiScript"); prefs.autoHiScript = autoHiScript.value }
            if (o.has("beam")) { beam.value = o.getInt("beam"); prefs.beam = beam.value }
            if (o.has("threads")) { threads.value = o.getInt("threads"); prefs.threads = threads.value; engine.setThreads(threads.value) }
            if (o.has("lowCpu")) { lowCpu.value = o.getBoolean("lowCpu"); prefs.lowCpu = lowCpu.value }
            if (o.has("tinypar")) { tinypar.value = o.getBoolean("tinypar"); prefs.tinypar = tinypar.value }
            if (o.has("silencePause")) { silencePause.value = o.getBoolean("silencePause"); prefs.silencePause = silencePause.value }
            if (o.has("autoDraft")) { autoDraft.value = o.getBoolean("autoDraft"); prefs.autoDraft = autoDraft.value }
            if (o.has("keepScreenOn")) { keepScreenOn.value = o.getBoolean("keepScreenOn"); prefs.keepScreenOn = keepScreenOn.value; applyKeepScreenOn(keepScreenOn.value) }
            if (o.has("autoScroll")) { autoScroll.value = o.getBoolean("autoScroll"); prefs.autoScroll = autoScroll.value }
            if (o.has("autoCleanCache")) { autoCleanCache.value = o.getBoolean("autoCleanCache"); prefs.autoCleanCache = autoCleanCache.value }
            if (o.has("autoCheckUpdates")) { autoCheckUpdates.value = o.getBoolean("autoCheckUpdates"); prefs.autoCheckUpdates = autoCheckUpdates.value }
            if (o.has("autoStopMinutes")) { autoStopMinutes.value = o.getInt("autoStopMinutes"); prefs.autoStopMinutes = autoStopMinutes.value }
            if (o.has("srtChars")) { srtChars.value = o.getInt("srtChars"); prefs.srtChars = srtChars.value }
            if (o.has("srtDur")) { prefs.srtDur = o.getDouble("srtDur").toFloat() }
            if (o.has("fontSize")) { fontSize.value = o.getDouble("fontSize").toFloat().coerceIn(12f, 28f); prefs.fontSize = fontSize.value }
            if (o.has("glassAlpha")) { glassAlpha.value = o.getDouble("glassAlpha").toFloat().coerceIn(0.04f, 0.40f); prefs.glassAlpha = glassAlpha.value }
            if (o.has("animateWaves")) { animateWaves.value = o.getBoolean("animateWaves"); prefs.animateWaves = animateWaves.value }
            if (o.has("copyFormat")) { copyFormat.value = o.getString("copyFormat"); prefs.copyFormat = copyFormat.value }
            if (o.has("customFillers")) { customFillers.value = o.getString("customFillers"); prefs.customFillers = customFillers.value }
            if (o.has("smAppLock")) {
                val wantLock = o.getBoolean("smAppLock")
                val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                if (!wantLock || km.isDeviceSecure) { smAppLock.value = wantLock; prefs.smAppLock = wantLock }
            }
            if (o.has("smAutoDetect")) { smAutoDetect.value = o.getBoolean("smAutoDetect"); prefs.smAutoDetect = smAutoDetect.value }
            if (o.has("smAutoSummary")) { smAutoSummary.value = o.getBoolean("smAutoSummary"); prefs.smAutoSummary = smAutoSummary.value }
            if (o.has("smAutoName")) { smAutoName.value = o.getBoolean("smAutoName"); prefs.smAutoName = smAutoName.value }
            if (o.has("smNumFormat")) { smNumFormat.value = o.getBoolean("smNumFormat"); prefs.smNumFormat = smNumFormat.value }
            if (o.has("smBilingualSrt")) { smBilingualSrt.value = o.getBoolean("smBilingualSrt"); prefs.smBilingualSrt = smBilingualSrt.value }
            if (o.has("smVoiceCmd")) { smVoiceCmd.value = o.getBoolean("smVoiceCmd"); prefs.smVoiceCmd = smVoiceCmd.value }
            if (o.has("smWifiSync")) { smWifiSync.value = o.getBoolean("smWifiSync"); prefs.smWifiSync = smWifiSync.value }
            if (o.has("showTelemetry")) { showTelemetry.value = o.getBoolean("showTelemetry"); prefs.showTelemetry = showTelemetry.value }
            if (o.has("smBannedWords")) { smBannedWords.value = o.getString("smBannedWords"); prefs.smBannedWords = smBannedWords.value }
            if (o.has("smPcUrl")) { smPcUrl.value = o.getString("smPcUrl"); prefs.smPcUrl = smPcUrl.value }
            o.optJSONObject("smartExtraFlags")?.let { sfObj ->
                val keys = sfObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = sfObj.optBoolean(k, true)
                    smartExtraFlags[k] = v
                    prefs.setSmartExtraFlag(k, v)
                }
            }
            o.optJSONArray("dictionary")?.let { arr ->
                dictionaryRules.clear()
                for (i in 0 until arr.length()) { val r = arr.getJSONObject(i); dictionaryRules.add(DictionaryRule(r.getString("from"), r.optString("to"))) }
                prefs.saveDictionary(dictionaryRules)
            }
            o.optJSONArray("profiles")?.let { arr ->
                profiles.clear()
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONObject(i)
                    profiles.add(ContextProfile(p.getString("name"), p.optString("title"), p.optString("desc"), p.optString("caption"), p.optDouble("score", 1.5).toFloat()))
                }
                prefs.saveProfiles(profiles)
            }
            toast("All settings restored!")
        } catch (e: Throwable) { logDiagError("backup", "Restore settings failed", e); toast("Restore error: ${e.message}") }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // NOTE: TRIM_MEMORY_UI_HIDDEN (20) is numerically > TRIM_MEMORY_RUNNING_CRITICAL (15)!
        // Never treat UI_HIDDEN (switching apps / opening file picker) as critical memory pressure!
        val isRealLow = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        val isRealCritical = level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        if (isRealLow) {
            DiagnosticsLogger.warn("memory", "onTrimMemory level=$level (low)")
            if (lastDiskPcm != null || lastWavFile != null || lastMediaUri != null) {
                lastPcm = null
            }
            while (undoStack.size > 10) undoStack.removeAt(0)
            while (redoStack.size > 10) redoStack.removeAt(0)
        }
        if (isRealCritical && ::engine.isInitialized &&
            !isRecording.value && !batchRunning.value && !isTranscribingFile
        ) {
            lifecycleScope.launch(Dispatchers.IO) {
                if (!isRecording.value && !batchRunning.value && !isTranscribingFile) {
                    if (engine.tryFreeRamIfIdle()) {
                        withContext(Dispatchers.Main) { syncPackBadges() }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        isRecording.value = false
        recordJob?.cancel()
        deleteLastDiskPcm()
        try { File(cacheDir, "tinyasr_pcm_batch.i16").delete() } catch (_: Throwable) {}
        try { tts?.stop(); tts?.shutdown() } catch (_: Throwable) {}
        try { unregisterReceiver(stopRecReceiver) } catch (_: Throwable) {}
        releasePlayer()
        engine.freeRam()
        super.onDestroy()
    }
}
