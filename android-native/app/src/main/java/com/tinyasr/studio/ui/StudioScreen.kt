package com.tinyasr.studio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tinyasr.studio.*
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

data class BatchItemUi(
    val id: Int,
    val name: String,
    val status: String, // queued | running | done | error
    val progress: Float,
    val langOverride: String,
    val detectedLang: String,
    val speedRtf: Double?,
    val elapsedSec: Double = 0.0,
    val text: String,
    val error: String?,
    val hasUri: Boolean = true,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    isDark: Boolean,
    themePreset: String,
    glassAlpha: Float,
    animateWaves: Boolean,
    fontSize: Float,
    onToggleTheme: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onChangeAlpha: (Float) -> Unit,
    onChangeFontSize: (Float) -> Unit,
    onToggleAnimateWaves: (Boolean) -> Unit,
    langMode: String,
    onSelectLang: (String) -> Unit,
    autoHiScript: String,
    onSelectAutoHiScript: (String) -> Unit,
    beam: Int,
    onToggleBeam: () -> Unit,
    onSelectBeam: (Int) -> Unit,
    lowCpu: Boolean,
    onToggleLowCpu: (Boolean) -> Unit,
    threads: Int,
    onUpdateThreads: (Int) -> Unit,
    tinypar: Boolean,
    onToggleTinypar: (Boolean) -> Unit,
    silencePause: Boolean,
    onToggleSilencePause: (Boolean) -> Unit,
    autoDraft: Boolean,
    onToggleAutoDraft: (Boolean) -> Unit,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    autoScroll: Boolean,
    onToggleAutoScroll: (Boolean) -> Unit,
    autoCleanCache: Boolean,
    onToggleAutoCleanCache: (Boolean) -> Unit,
    autoCheckUpdates: Boolean,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    autoStopMinutes: Int,
    onUpdateAutoStopMinutes: (Int) -> Unit,
    customFillers: String,
    onUpdateCustomFillers: (String) -> Unit,
    // 🧠 SMART Features
    smAutoDetect: Boolean,
    onToggleSmAutoDetect: (Boolean) -> Unit,
    smVoiceCmd: Boolean,
    onToggleSmVoiceCmd: (Boolean) -> Unit,
    smAutoSummary: Boolean,
    onToggleSmAutoSummary: (Boolean) -> Unit,
    smAutoName: Boolean,
    onToggleSmAutoName: (Boolean) -> Unit,
    smNumFormat: Boolean,
    onToggleSmNumFormat: (Boolean) -> Unit,
    smBilingualSrt: Boolean,
    onToggleSmBilingualSrt: (Boolean) -> Unit,
    smAppLock: Boolean,
    onToggleSmAppLock: (Boolean) -> Unit,
    smWifiSync: Boolean,
    onToggleSmWifiSync: (Boolean) -> Unit,
    smPcUrl: String,
    onUpdateSmPcUrl: (String) -> Unit,
    smBannedWords: String,
    onUpdateSmBannedWords: (String) -> Unit,
    showTelemetry: Boolean,
    onToggleShowTelemetry: (Boolean) -> Unit,
    smartExtraFlags: Map<String, Boolean>,
    onToggleSmartExtraFlag: (String, Boolean) -> Unit,
    telRamText: String,
    telTimeText: String,
    telWpmText: String,
    telMicText: String,
    telMicState: String,
    telVadState: String,
    telBattText: String,
    telCacheText: String,
    isSpeaking: Boolean,
    onToggleSpeak: () -> Unit,
    onShareQuoteCard: () -> Unit,
    onBackupSettings: () -> Unit,
    onRestoreSettings: () -> Unit,
    onAddBatchFolder: () -> Unit,
    smartBenchNote: String,
    onRunSmartBenchmark: () -> Unit,
    onSendToPcWifi: () -> Unit,
    isAppUnlocked: Boolean,
    onRequestUnlock: () -> Unit,
    bookmarks: List<BookmarkItem>,
    onAddBookmark: (Double, String) -> Unit,
    onDeleteBookmark: (Int) -> Unit,
    hasSavedBatchSession: Boolean,
    onRestoreBatchSession: () -> Unit,
    onDismissBatchSession: () -> Unit,
    hasNewUpdateBadge: Boolean,
    srtChars: Int,
    onUpdateSrtChars: (Int) -> Unit,
    hiLoaded: Boolean,
    enLoaded: Boolean,
    lidLoaded: Boolean,
    onPreloadBoth: () -> Unit,
    onFreeRam: () -> Unit,
    onResetSettings: () -> Unit,
    // Recording / Media
    isRecording: Boolean,
    isRecPaused: Boolean,
    onToggleRecord: () -> Unit,
    onToggleRecPause: () -> Unit,
    onPickFile: () -> Unit,
    onRerun: () -> Unit,
    onRemoveMedia: () -> Unit,
    onSaveWav: () -> Unit,
    hasWav: Boolean,
    hasMedia: Boolean,
    onClear: () -> Unit,
    // Player state
    isPlaying: Boolean,
    playerPosSec: Double,
    playerDurSec: Double,
    playbackSpeed: Float,
    isLooping: Boolean,
    onPlayPause: () -> Unit,
    onSeekSec: (Double) -> Unit,
    onSkipSec: (Double) -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleLoop: () -> Unit,
    // Transcript
    status: String,
    speedRtf: Double?,
    durationSec: Double,
    progress: Float,
    lidBadge: String?,
    waveform: List<Float>,
    words: List<WordToken>,
    transcriptText: String,
    onUpdateText: (String) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    romanize: Boolean,
    onToggleRomanize: () -> Unit,
    hasDraft: Boolean,
    onRestoreDraft: () -> Unit,
    onDismissDraft: () -> Unit,
    // Exports
    copyFormat: String,
    onSelectCopyFormat: (String) -> Unit,
    onCopy: (String) -> Unit,
    onSaveHistory: () -> Unit,
    onExportExt: (String, Boolean) -> Unit, // (ext, saveToFile)
    // Context Biasing + Profiles
    ctxTitle: String,
    ctxDesc: String,
    ctxCaption: String,
    ctxScore: Float,
    onApplyContext: (String, String, String, Float) -> Unit,
    onClearContext: () -> Unit,
    profiles: List<ContextProfile>,
    onSaveProfile: (String, String, String, String, Float) -> Unit,
    onDeleteProfile: (Int) -> Unit,
    dictionaryRules: List<DictionaryRule>,
    onAddDictionaryRule: (String, String) -> Unit,
    onDeleteDictionaryRule: (Int) -> Unit,
    onApplyDictionaryNow: () -> Unit,
    // History
    historyItems: List<String>,
    onRestoreHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    // Batch Queue
    batchItems: List<BatchItemUi>,
    batchRunning: Boolean,
    onAddBatchFiles: () -> Unit,
    onStartBatch: () -> Unit,
    onRerunAllBatch: () -> Unit,
    onRenameBatch: (Int, String) -> Unit,
    onShareBatchFile: (Int, String) -> Unit,
    onSetBatchLang: (Int, String) -> Unit,
    onRetryBatch: (Int) -> Unit,
    onOpenBatch: (Int) -> Unit,
    onRemoveBatch: (Int) -> Unit,
    onMergeBatch: () -> Unit,
    onExportBatchZip: () -> Unit,
    onClearBatch: () -> Unit,
    // Updater & Diagnostics
    releases: List<AppRelease>,
    checkingUpdates: Boolean,
    updateError: String?,
    downloadingTag: String?,
    downloadProgress: Float,
    onCheckUpdates: () -> Unit,
    onInstallRelease: (AppRelease) -> Unit,
    onShareAppLink: (AppRelease?) -> Unit,
    onCopyAppLink: (AppRelease?) -> Unit,
    cachedApksCount: Int,
    cachedApksBytes: Long,
    onCleanApks: () -> Unit,
    lastCrashLog: String?,
    diagErrorCount: Int,
    onBuildFullDiagReport: () -> String,
    onCopyCrashLog: () -> Unit,
    onShareDiagLog: () -> Unit,
    onSaveDiagLog: () -> Unit,
    onClearCrashLog: () -> Unit,
) {
    val pal = buildGlassPalette(isDark, themePreset, glassAlpha)

    var activeTab by remember { mutableStateOf("studio") } // studio | batch
    var viewMode by remember { mutableStateOf("paragraph") } // paragraph | segments | edit
    var showSettings by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showCleanup by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showTeleprompter by remember { mutableStateOf(false) }
    var tpObsMode by remember { mutableStateOf(false) }
    var tpSize by remember { mutableStateOf(36f) }

    var searchText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var editingSegIdx by remember { mutableStateOf(-1) }
    var editingSegVal by remember { mutableStateOf("") }

    var profileName by remember { mutableStateOf("") }
    var cTitle by remember(ctxTitle) { mutableStateOf(ctxTitle) }
    var cDesc by remember(ctxDesc) { mutableStateOf(ctxDesc) }
    var cCaption by remember(ctxCaption) { mutableStateOf(ctxCaption) }
    var cScore by remember(ctxScore) { mutableStateOf(ctxScore) }
    var viewingRelease by remember { mutableStateOf<AppRelease?>(null) }
    var expandedBatchIds by remember { mutableStateOf(setOf<Int>()) }
    var openedBatchName by remember { mutableStateOf<String?>(null) }
    var openedBatchId by remember { mutableStateOf<Int?>(null) }
    var batchSearch by remember { mutableStateOf("") }
    var batchFilter by remember { mutableStateOf("all") }
    var renamingBatchItem by remember { mutableStateOf<BatchItemUi?>(null) }
    var renameText by remember { mutableStateOf("") }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var bookmarkNote by remember { mutableStateOf("") }
    var bookmarkSec by remember { mutableStateOf(0.0) }
    var showCompareDialog by remember { mutableStateOf(false) }
    var showSummaryDialog by remember { mutableStateOf(false) }
    var showChaptersDialog by remember { mutableStateOf(false) }
    var showGlobalSearchDialog by remember { mutableStateOf(false) }
    var globalSearchQuery by remember { mutableStateOf("") }
    var showDiagViewer by remember { mutableStateOf(false) }
    var diagReportPreview by remember { mutableStateOf("") }
    var localPcUrl by remember(smPcUrl) { mutableStateOf(smPcUrl) }
    var localBannedWords by remember(smBannedWords) { mutableStateOf(smBannedWords) }
    var compareSnapA by remember { mutableStateOf<Pair<String, String>?>(null) }
    var localCustomFillers by remember(customFillers) { mutableStateOf(customFillers) }

    val shownText = remember(transcriptText, romanize) {
        if (romanize) ExportHelper.devanagariToRoman(transcriptText) else transcriptText
    }
    fun sf(key: String): Boolean = smartExtraFlags[key] != false
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()

    BackHandler(enabled = drawerState.isOpen) {
        drawerScope.launch { drawerState.close() }
    }

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = pal.accentCyan,
            onPrimary = Color.Black,
            secondary = pal.accentViolet,
            tertiary = pal.accentEmerald,
            background = pal.bgTop,
            surface = Color(0xFF0A101D),
            onBackground = pal.textPrimary,
            onSurface = pal.textPrimary,
            onSurfaceVariant = pal.textSecondary,
            outline = pal.glassBorder,
            error = pal.accentRose,
        )
    } else {
        lightColorScheme(
            primary = pal.accentCyan,
            onPrimary = Color.White,
            secondary = pal.accentViolet,
            tertiary = pal.accentEmerald,
            background = pal.bgTop,
            surface = Color(0xFFFFFFFF),
            onBackground = pal.textPrimary,
            onSurface = pal.textPrimary,
            onSurfaceVariant = pal.textSecondary,
            outline = pal.glassBorder,
            error = pal.accentRose,
        )
    }

    MaterialTheme(colorScheme = colorScheme) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !showTeleprompter,
        scrimColor = if (isDark) Color(0x99000000) else Color(0x550F172A),
        drawerContent = {
            StudioSidebarContent(
                pal = pal,
                isDark = isDark,
                activeTab = activeTab,
                batchCount = batchItems.size,
                themePreset = themePreset,
                glassAlpha = glassAlpha,
                animateWaves = animateWaves,
                fontSize = fontSize,
                langMode = langMode,
                autoHiScript = autoHiScript,
                beam = beam,
                threads = threads,
                lowCpu = lowCpu,
                tinypar = tinypar,
                silencePause = silencePause,
                autoDraft = autoDraft,
                keepScreenOn = keepScreenOn,
                autoScroll = autoScroll,
                autoCleanCache = autoCleanCache,
                autoCheckUpdates = autoCheckUpdates,
                showTelemetry = showTelemetry,
                autoStopMinutes = autoStopMinutes,
                hasNewUpdateBadge = hasNewUpdateBadge,
                srtChars = srtChars,
                hiLoaded = hiLoaded,
                enLoaded = enLoaded,
                lidLoaded = lidLoaded,
                onClose = { drawerScope.launch { drawerState.close() } },
                onSelectTab = { activeTab = it; drawerScope.launch { drawerState.close() } },
                onToggleTheme = onToggleTheme,
                onSelectPreset = onSelectPreset,
                onChangeAlpha = onChangeAlpha,
                onChangeFontSize = onChangeFontSize,
                onToggleAnimateWaves = onToggleAnimateWaves,
                onSelectLang = onSelectLang,
                onSelectAutoHiScript = onSelectAutoHiScript,
                onToggleBeam = onToggleBeam,
                onSelectBeam = onSelectBeam,
                onUpdateThreads = onUpdateThreads,
                onUpdateSrtChars = onUpdateSrtChars,
                onToggleTinypar = onToggleTinypar,
                onToggleLowCpu = onToggleLowCpu,
                onToggleSilencePause = onToggleSilencePause,
                onToggleAutoDraft = onToggleAutoDraft,
                onToggleKeepScreenOn = onToggleKeepScreenOn,
                onToggleAutoScroll = onToggleAutoScroll,
                onToggleAutoCleanCache = onToggleAutoCleanCache,
                onToggleAutoCheckUpdates = onToggleAutoCheckUpdates,
                onToggleShowTelemetry = onToggleShowTelemetry,
                onUpdateAutoStopMinutes = onUpdateAutoStopMinutes,
                onPickFile = { drawerScope.launch { drawerState.close() }; openedBatchName = null; onPickFile() },
                onOpenTeleprompter = { drawerScope.launch { drawerState.close() }; showTeleprompter = true },
                onOpenStats = { drawerScope.launch { drawerState.close() }; showStats = true },
                onOpenHistory = { drawerScope.launch { drawerState.close() }; showHistory = true },
                onOpenSettings = { drawerScope.launch { drawerState.close() }; showSettings = true },
                onShareAppLink = { onShareAppLink(null) },
                onCopyAppLink = { onCopyAppLink(null) },
                onPreloadBoth = onPreloadBoth,
                onFreeRam = onFreeRam,
                onResetSettings = onResetSettings,
            )
        },
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(pal.bgTop, pal.bgMid, pal.bgBottom)))
    ) {
        // Silk Wireframe Wave Mesh Backdrop (isolated composable — 0% idle GPU when animateWaves is OFF!)
        SilkWaveBackdrop(pal = pal, animate = animateWaves && !showTeleprompter)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            // Top Glass Header (spacious on 360dp phones — zero text clipping!)
            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(999.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box {
                        GlassPill("☰", pal.accentCyan, pal) { drawerScope.launch { drawerState.open() } }
                        if (hasNewUpdateBadge) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .align(Alignment.TopEnd)
                                    .background(pal.accentEmerald, CircleShape)
                                    .border(1.dp, Color.White, CircleShape)
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "TinyASR Studio",
                            color = pal.accentCyan,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "HI • EN • v${BuildConfig.VERSION_NAME} • ${threads}T",
                            color = pal.accentEmerald,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlassPill("↗", pal.accentEmerald, pal) { onShareAppLink(null) }
                        GlassPill(if (isDark) "☀" else "☾", pal.accentAmber, pal, onClick = onToggleTheme)
                        GlassPill("⚙", pal.accentViolet, pal) { showSettings = true }
                    }
                }
            }

            // Studio / Batch Switcher + Language Mode + Beam Pill
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassPill("Studio", if (activeTab == "studio") Color.White else pal.accentCyan, pal, active = activeTab == "studio") { activeTab = "studio" }
                GlassPill(
                    if (batchItems.isEmpty()) "Batch" else "Batch (${batchItems.size})",
                    if (activeTab == "batch") Color.White else pal.accentViolet,
                    pal, active = activeTab == "batch",
                ) { activeTab = "batch" }
                if (activeTab == "studio") {
                    listOf("auto" to "Auto", "hi" to "हिन्दी+EN", "hi-Deva" to "देवनागरी", "en" to "English").forEach { (code, label) ->
                        val active = langMode == code
                        GlassPill(label, if (active) Color.White else pal.accentEmerald, pal, active = active) { onSelectLang(code) }
                    }
                    GlassPill(if (beam <= 1) "⚡ B1" else "🎯 B$beam", pal.accentAmber, pal, onClick = onToggleBeam)
                    GlassPill("📺", pal.accentCyan, pal) { showTeleprompter = true }
                    GlassPill("📊", pal.accentViolet, pal) { showStats = true }
                    GlassPill("◷", pal.accentAmber, pal) { showHistory = true }
                }
            }

            if (activeTab == "batch") {
                // ---------------- BATCH QUEUE VIEW ----------------
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassPill("+ Add Files", pal.accentCyan, pal, onClick = onAddBatchFiles)
                    GlassPill("📁 Folder", pal.accentEmerald, pal, onClick = onAddBatchFolder)
                    GlassPill(if (batchRunning) "Running…" else "▶ Start", Color.White, pal, active = !batchRunning && batchItems.any { it.status == "queued" }) {
                        if (!batchRunning) onStartBatch()
                    }
                    GlassPill("↻ Re-run All", pal.accentViolet, pal) {
                        if (!batchRunning) onRerunAllBatch()
                    }
                    GlassPill("Merge All", pal.accentEmerald, pal) {
                        onMergeBatch()
                        if (batchItems.any { it.status == "done" }) activeTab = "studio"
                    }
                    GlassPill("Export .ZIP", pal.accentAmber, pal, onClick = onExportBatchZip)
                    GlassPill("Clear", pal.accentRose, pal) {
                        expandedBatchIds = emptySet()
                        openedBatchName = null
                        openedBatchId = null
                        onClearBatch()
                    }
                }
                // Auto-Save Batch Session Restore Banner
                if (hasSavedBatchSession) {
                    GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("💾 Restore last batch session?", color = pal.accentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            GlassPill("Restore", pal.accentEmerald, pal, onClick = onRestoreBatchSession)
                            GlassPill("✕", pal.accentRose, pal, onClick = onDismissBatchSession)
                        }
                    }
                }
                // Batch Overall Progress & ETA
                if (batchItems.isNotEmpty()) {
                    val doneCnt = batchItems.count { it.status == "done" }
                    val totEl = batchItems.filter { it.status == "done" }.sumOf { it.elapsedSec }
                    val rem = batchItems.count { it.status == "queued" || it.status == "running" }
                    val eta = if (batchRunning && doneCnt > 0 && rem > 0) " · ETA ~${"%.0f".format((totEl / doneCnt) * rem)}s" else ""
                    Text(
                        "$doneCnt / ${batchItems.size} files · Total: ${"%.1f".format(totEl)}s$eta",
                        color = pal.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    )
                }
                // Search & Filter Pills in Batch Queue
                OutlinedTextField(
                    value = batchSearch,
                    onValueChange = { batchSearch = it },
                    label = { Text("Search batch filename or text…", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("all" to "All", "done" to "Done", "queued" to "Queued", "error" to "Error").forEach { (k, lbl) ->
                        GlassPill(lbl, if (batchFilter == k) Color.White else pal.accentCyan, pal, active = batchFilter == k) { batchFilter = k }
                    }
                }
                val visibleBatch = remember(batchItems.toList(), batchSearch, batchFilter) {
                    val q = batchSearch.trim().lowercase()
                    batchItems.filter { item ->
                        (batchFilter == "all" || item.status == batchFilter) &&
                            (q.isEmpty() || item.name.lowercase().contains(q) || item.text.lowercase().contains(q))
                    }
                }
                GlassCard(pal, Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(20.dp)) {
                    if (visibleBatch.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(14.dp)) {
                            Text(
                                if (batchItems.isEmpty()) "Tap '+ Add Files' to queue multiple audio/video files for offline Hindi/English transcription."
                                else "No batch items match your search/filter.",
                                color = pal.textSecondary, fontSize = 13.5.sp,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(visibleBatch, key = { _, it -> it.id }) { _, it ->
                                val isDone = it.status == "done"
                                val isOpen = isDone && expandedBatchIds.contains(it.id)
                                val togglePreview = {
                                    expandedBatchIds = if (isOpen) expandedBatchIds - it.id else expandedBatchIds + it.id
                                }
                                GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .then(if (isDone) Modifier.clickable { togglePreview() } else Modifier),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                (if (isDone) (if (isOpen) "▾ " else "▸ ") else "") + it.name,
                                                color = pal.textPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                if (it.status == "running") "RUNNING ${(it.progress * 100).toInt()}%" else it.status.uppercase(),
                                                color = when (it.status) {
                                                    "done" -> pal.accentEmerald
                                                    "error" -> pal.accentRose
                                                    "running" -> pal.accentCyan
                                                    else -> pal.accentAmber
                                                },
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                        if (it.status == "running") {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                LinearProgressIndicator(progress = { it.progress }, modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape))
                                                Text("${(it.progress * 100).toInt()}%", color = pal.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                            }
                                        }
                                        if (it.error != null) Text(it.error, color = pal.accentRose, fontSize = 11.sp)
                                        if (it.speedRtf != null) {
                                            val metaHint = if (isDone && !isOpen) " · Tap to view" else ""
                                            val tookStr = if (it.elapsedSec > 0.05) " · took ${"%.1f".format(it.elapsedSec)}s" else ""
                                            Text("${it.detectedLang} · ${"%.1f".format(it.speedRtf)}× RT$tookStr$metaHint", color = pal.accentCyan, fontSize = 11.sp)
                                        }
                                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            val nextLang = when (it.langOverride) {
                                                "auto" -> "hi"; "hi" -> "hi-Deva"; "hi-Deva" -> "en"; else -> "auto"
                                            }
                                            GlassPill("✎", pal.accentAmber, pal) { renamingBatchItem = it; renameText = it.name }
                                            GlassPill("Lang: ${it.langOverride}", pal.accentAmber, pal) { onSetBatchLang(it.id, nextLang) }
                                            if (isDone) {
                                                GlassPill(if (isOpen) "Hide" else "View", if (isOpen) Color.White else pal.accentCyan, pal, active = isOpen) { togglePreview() }
                                                GlassPill("Open", pal.accentEmerald, pal) { openedBatchId = it.id; openedBatchName = it.name; onOpenBatch(it.id); activeTab = "studio" }
                                                if (it.hasUri) GlassPill("↻ Re-run", pal.accentViolet, pal) { if (!batchRunning) onRetryBatch(it.id) }
                                                GlassPill(".TXT", pal.accentCyan, pal) { onShareBatchFile(it.id, "txt") }
                                                GlassPill(".SRT", pal.accentAmber, pal) { onShareBatchFile(it.id, "srt") }
                                            }
                                            if (it.status == "queued" && it.hasUri && !batchRunning) {
                                                GlassPill("▶ Run", pal.accentCyan, pal) { onRetryBatch(it.id) }
                                            }
                                            if (it.status == "error" && it.hasUri) GlassPill("↻ Retry", pal.accentCyan, pal) { if (!batchRunning) onRetryBatch(it.id) }
                                            GlassPill("✕", pal.accentRose, pal) {
                                                expandedBatchIds = expandedBatchIds - it.id
                                                if (openedBatchId == it.id) { openedBatchId = null; openedBatchName = null }
                                                onRemoveBatch(it.id)
                                            }
                                        }
                                        if (isOpen) {
                                            val shownBatchTxt = remember(it.text, romanize) {
                                                if (romanize) ExportHelper.devanagariToRoman(it.text) else it.text
                                            }
                                            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(12.dp)) {
                                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(
                                                        shownBatchTxt.ifBlank { "(Empty transcript)" },
                                                        color = pal.textPrimary,
                                                        fontSize = (fontSize - 1f).coerceAtLeast(13f).sp,
                                                        lineHeight = (fontSize * 1.48f).sp,
                                                    )
                                                    HorizontalDivider(color = pal.glassBorder)
                                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        GlassPill("⧉ Copy", pal.accentCyan, pal) { onCopy(shownBatchTxt) }
                                                        GlassPill("Open in Studio", pal.accentEmerald, pal) { openedBatchId = it.id; openedBatchName = it.name; onOpenBatch(it.id); activeTab = "studio" }
                                                        if (it.hasUri) GlassPill("↻ Re-run", pal.accentViolet, pal) { if (!batchRunning) onRetryBatch(it.id) }
                                                        GlassPill("▴ Hide", pal.accentAmber, pal) { togglePreview() }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // ---------------- STUDIO VIEW ----------------
                // Back to Batch Queue Banner (with ◀ / ▶ Prev/Next navigation!)
                if (openedBatchName != null) {
                    val curIdx = batchItems.indexOfFirst { it.id == openedBatchId }
                    GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassPill("← Batch", Color.White, pal, active = true) { activeTab = "batch" }
                            if (curIdx > 0) {
                                GlassPill("◀", pal.accentCyan, pal) {
                                    val prev = batchItems[curIdx - 1]
                                    openedBatchId = prev.id; openedBatchName = prev.name; onOpenBatch(prev.id)
                                }
                            }
                            if (curIdx >= 0 && curIdx < batchItems.lastIndex) {
                                GlassPill("▶", pal.accentCyan, pal) {
                                    val next = batchItems[curIdx + 1]
                                    openedBatchId = next.id; openedBatchName = next.name; onOpenBatch(next.id)
                                }
                            }
                            Text(
                                openedBatchName ?: "",
                                color = pal.accentCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            GlassPill("✕", pal.accentRose, pal) { openedBatchId = null; openedBatchName = null }
                        }
                    }
                }

                // Draft Restore Banner
                if (hasDraft) {
                    GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("💾 Unsaved draft found", color = pal.accentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                GlassPill("Restore", pal.accentEmerald, pal, onClick = onRestoreDraft)
                                GlassPill("✕", pal.accentRose, pal, onClick = onDismissDraft)
                            }
                        }
                    }
                }

                // Primary Actions Row (never clips Record button on 360dp phones!)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { if (!isRecording) openedBatchName = null; onToggleRecord() },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (isRecording) pal.accentRose else pal.accentCyan),
                            modifier = Modifier.weight(1f).widthIn(min = 110.dp).height(42.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Text(if (isRecording) "■ Stop" else "● Record", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.5.sp, maxLines = 1, softWrap = false)
                        }
                        if (isRecording) {
                            GlassPill(if (isRecPaused) "▶ Resume" else "❚❚ Pause", pal.accentAmber, pal, active = isRecPaused, onClick = onToggleRecPause)
                        }
                        GlassPill("Upload", pal.accentViolet, pal) { openedBatchName = null; onPickFile() }
                        GlassPill("Clear", pal.accentRose, pal) { openedBatchName = null; onClear() }
                    }
                    if (hasMedia) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassPill("↻ Re-run", pal.accentCyan, pal, onClick = onRerun)
                            if (hasWav) GlassPill("WAV", pal.accentEmerald, pal, onClick = onSaveWav)
                            GlassPill("Replace", pal.accentViolet, pal) { openedBatchName = null; onPickFile() }
                            GlassPill("✕ Remove Media", pal.accentRose, pal) { openedBatchName = null; onRemoveMedia() }
                        }
                    }
                }

                // Status + Clickable Waveform Card (Fixed Overlap!)
                GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(16.dp)) {
                    Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                status,
                                color = pal.accentEmerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (lidBadge != null) {
                                Text(lidBadge, color = pal.accentAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            if (speedRtf != null && speedRtf > 0) {
                                Text("%.1f× RT".format(speedRtf), color = pal.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                        }
                        if (progress in 0.005f..0.999f) {
                            val pct = (progress * 100f).toInt().coerceIn(0, 100)
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape),
                                )
                                Text(
                                    "$pct%",
                                    color = pal.accentCyan,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                )
                            }
                        }
                        WaveformSeekBar(
                            waveform = waveform,
                            isRecording = isRecording,
                            playerPosSec = playerPosSec,
                            playerDurSec = playerDurSec,
                            pal = pal,
                            onSeekSec = onSeekSec,
                        )
                        if (showTelemetry) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val vadCol = when (telVadState) {
                                    "speak" -> pal.accentEmerald; "pause" -> pal.accentAmber; else -> pal.textSecondary
                                }
                                val vadLbl = when (telVadState) {
                                    "speak" -> "● Speak"; "silence" -> "○ Silence"; "pause" -> "● Pause"; else -> "○ Idle"
                                }
                                val micCol = when (telMicState) {
                                    "crit" -> pal.accentRose; "warn" -> pal.accentAmber; "ok" -> pal.accentEmerald; else -> pal.textSecondary
                                }
                                TelemetryChip(vadLbl, vadCol, pal)
                                TelemetryChip(telRamText, pal.accentCyan, pal)
                                TelemetryChip(telTimeText, pal.accentAmber, pal)
                                TelemetryChip(telWpmText, pal.accentViolet, pal)
                                TelemetryChip(telMicText, micCol, pal)
                                if (telBattText.isNotBlank()) TelemetryChip(telBattText, if (telBattText.contains("HOT")) pal.accentRose else pal.accentEmerald, pal)
                                if (telCacheText.isNotBlank()) TelemetryChip(telCacheText, pal.textSecondary, pal)
                                TelemetryChip("B$beam · ${threads}T · ${langMode.uppercase()}" + if (lowCpu) " · Lite" else "", pal.accentCyan, pal)
                            }
                        }
                    }
                }

                // Built-in Liquid Glass Audio Player (when media loaded!)
                if (hasMedia && playerDurSec > 0.1) {
                    GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                GlassPill(if (isPlaying) "❚❚" else "▶", Color.White, pal, active = true, onClick = onPlayPause)
                                GlassPill("-5s", pal.accentCyan, pal) { onSkipSec(-5.0) }
                                GlassPill("+5s", pal.accentCyan, pal) { onSkipSec(5.0) }
                                Text(
                                    "${fmtShort(playerPosSec)}/${fmtShort(playerDurSec)}",
                                    color = pal.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassPill("${playbackSpeed}×", pal.accentAmber, pal, onClick = onCycleSpeed)
                                GlassPill("↻", if (isLooping) Color.White else pal.accentViolet, pal, active = isLooping, onClick = onToggleLoop)
                            }
                            Slider(
                                value = playerPosSec.toFloat().coerceIn(0f, playerDurSec.toFloat()),
                                onValueChange = { onSeekSec(it.toDouble()) },
                                valueRange = 0f..playerDurSec.toFloat().coerceAtLeast(0.1f),
                                modifier = Modifier.fillMaxWidth().height(20.dp),
                            )
                        }
                    }
                }

                // View & Tool Pills
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    listOf("paragraph" to "Paragraph", "segments" to "Segments", "edit" to "Edit").forEach { (m, l) ->
                        GlassPill(l, if (viewMode == m) Color.White else pal.accentCyan, pal, active = viewMode == m) { viewMode = m }
                    }
                    GlassPill("अ↔A", if (romanize) Color.White else pal.accentViolet, pal, active = romanize, onClick = onToggleRomanize)
                    GlassPill("✨ Clean", pal.accentAmber, pal, active = showCleanup) { showCleanup = !showCleanup; showSearch = false }
                    GlassPill("★ Mark", pal.accentAmber, pal) { bookmarkSec = playerPosSec; bookmarkNote = ""; showBookmarkDialog = true }
                    if (smAutoSummary) GlassPill("🧠 Sum", pal.accentEmerald, pal) { showSummaryDialog = true }
                    if (sf("chapters") || sf("hashtags")) GlassPill(if (sf("chapters")) "📑 Ch." else "# Tags", pal.accentCyan, pal) { showChaptersDialog = true }
                    if (sf("tts")) GlassPill(if (isSpeaking) "■ Stop" else "🔊 Read", pal.accentAmber, pal, active = isSpeaking, onClick = onToggleSpeak)
                    if (sf("quoteCard")) GlassPill("🖼 Card", pal.accentViolet, pal, onClick = onShareQuoteCard)
                    if (sf("globalSearch")) GlassPill("🌐 All", pal.accentAmber, pal) { showGlobalSearchDialog = true }
                    GlassPill("⇆ Diff", pal.accentCyan, pal) { showCompareDialog = true }
                    GlassPill("🔎 Find", pal.accentEmerald, pal, active = showSearch) { showSearch = !showSearch; showCleanup = false }
                    if (viewMode == "edit") {
                        if (canUndo) GlassPill("↶", pal.accentCyan, pal, onClick = onUndo)
                        if (canRedo) GlassPill("↷", pal.accentCyan, pal, onClick = onRedo)
                    }
                    GlassPill("A−", pal.accentViolet, pal) { onChangeFontSize((fontSize - 1f).coerceAtLeast(12f)) }
                    GlassPill("A+", pal.accentViolet, pal) { onChangeFontSize((fontSize + 1f).coerceAtMost(28f)) }
                }

                if (showCleanup) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            GlassPill("No Fillers", pal.accentAmber, pal) { onUpdateText(ExportHelper.removeFillers(transcriptText)) }
                            GlassPill("Fix Spaces", pal.accentCyan, pal) { onUpdateText(ExportHelper.fixPunctuationSpacing(transcriptText)) }
                            GlassPill("Auto-Cap", pal.accentEmerald, pal) { onUpdateText(ExportHelper.autoCapitalize(transcriptText)) }
                            if (smNumFormat) GlassPill("123 Format", pal.accentAmber, pal) { onUpdateText(SmartFeatures.formatNumbersUrls(transcriptText)) }
                            if (smVoiceCmd) GlassPill("Voice Cmd", pal.accentCyan, pal) { onUpdateText(SmartFeatures.applyVoiceCommands(transcriptText)) }
                            if (sf("dialogue")) GlassPill("Dialogue", pal.accentEmerald, pal) { onUpdateText(SmartFeatures.formatSpeakerTurns(words)) }
                            if (sf("pii")) GlassPill("🔒 PII", pal.accentRose, pal) { onUpdateText(SmartFeatures.redactPII(transcriptText)) }
                            if (sf("profanity")) GlassPill("🛡 Mask", pal.accentAmber, pal) { onUpdateText(SmartFeatures.maskProfanity(transcriptText, localBannedWords)) }
                            GlassPill("A→अ", pal.accentViolet, pal) { onUpdateText(ExportHelper.romanToDevanagariBasic(transcriptText)) }
                            GlassPill("। ↔ .", pal.accentViolet, pal) { onUpdateText(ExportHelper.swapDandaPeriod(transcriptText)) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = localCustomFillers,
                                onValueChange = { localCustomFillers = it; onUpdateCustomFillers(it) },
                                label = { Text("Custom remove words (a,b)", fontSize = 10.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            GlassPill("Remove", pal.accentRose, pal) {
                                if (localCustomFillers.isNotBlank()) onUpdateText(ExportHelper.removeCustomWords(transcriptText, localCustomFillers))
                            }
                        }
                    }
                }
                if (bookmarks.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                        bookmarks.forEachIndexed { idx, bm ->
                            GlassPill("★ ${fmtShort(bm.timeSec)} ${bm.note.take(12)}", pal.accentAmber, pal) {
                                if (playerDurSec > 0.1) onSeekSec(bm.timeSec)
                            }
                            GlassPill("✕", pal.accentRose, pal) { onDeleteBookmark(idx) }
                        }
                    }
                }

                if (showSearch) {
                    val matchCount = if (searchText.isNotBlank()) Regex.escape(searchText).toRegex(RegexOption.IGNORE_CASE).findAll(shownText).count() else 0
                    GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(value = searchText, onValueChange = { searchText = it }, label = { Text("Find ($matchCount)", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                GlassPill("Replace All", pal.accentEmerald, pal) {
                                    if (searchText.isNotEmpty()) onUpdateText(transcriptText.replace(searchText, replaceText, ignoreCase = true))
                                }
                                GlassPill("Close", pal.accentRose, pal) { showSearch = false }
                            }
                        }
                    }
                }

                // #17 Script Ratio & Language Heatmap Bar
                val heatBins = remember(shownText, smartExtraFlags["heatmap"]) {
                    if (sf("heatmap")) SmartFeatures.computeScriptHeatmap(shownText, 20) else emptyList()
                }
                if (heatBins.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        heatBins.forEach { t ->
                            val c = when (t) { "hi" -> pal.accentEmerald; "en" -> pal.accentCyan; "mix" -> pal.accentAmber; else -> pal.glassBorder }
                            Box(Modifier.weight(1f).fillMaxHeight().background(c))
                        }
                    }
                }

                // Main Transcript Stage
                GlassCard(pal, Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(20.dp)) {
                    Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        when {
                            viewMode == "edit" -> {
                                OutlinedTextField(
                                    value = transcriptText,
                                    onValueChange = onUpdateText,
                                    modifier = Modifier.fillMaxSize(),
                                    textStyle = LocalTextStyle.current.copy(fontSize = fontSize.sp, color = pal.textPrimary, lineHeight = (fontSize * 1.55f).sp),
                                    placeholder = { Text("Edit your transcript here…") },
                                )
                            }
                            shownText.isBlank() -> {
                                Text(
                                    "Transcript यहाँ दिखेगा / Appears here\n\nTap Record or Upload an audio/video file (100% offline on-device).",
                                    color = pal.textSecondary,
                                    fontSize = 14.5.sp,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                            }
                            viewMode == "segments" -> {
                                val segs = remember(words.size, srtChars, romanize) {
                                    ExportHelper.groupSegments(words, srtChars, romanize)
                                }
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    itemsIndexed(segs, key = { idx, s -> "${idx}_${s.start}" }) { idx, seg ->
                                        val isSegActive = playerDurSec > 0.1 && playerPosSec >= seg.start && playerPosSec <= seg.end + 0.2
                                        val segShape = RoundedCornerShape(12.dp)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(segShape)
                                                .background(if (isSegActive) pal.accentCyan.copy(alpha = 0.22f) else pal.glassFill)
                                                .border(if (isSegActive) 1.5.dp else 1.1.dp, if (isSegActive) pal.accentCyan else pal.glassBorder, segShape),
                                        ) {
                                            Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                if (editingSegIdx == idx) {
                                                    OutlinedTextField(value = editingSegVal, onValueChange = { editingSegVal = it }, modifier = Modifier.fillMaxWidth())
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        GlassPill("Save", pal.accentEmerald, pal) {
                                                            if (seg.text.isNotBlank()) onUpdateText(transcriptText.replace(seg.text, editingSegVal))
                                                            editingSegIdx = -1
                                                        }
                                                        GlassPill("Cancel", pal.accentRose, pal) { editingSegIdx = -1 }
                                                    }
                                                } else {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Text(fmtShort(seg.start), color = pal.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                        Text(seg.text, color = pal.textPrimary, fontSize = fontSize.sp, modifier = Modifier.weight(1f))
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        if (playerDurSec > 0.1) GlassPill("▶", pal.accentCyan, pal) { onSeekSec(seg.start) }
                                                        GlassPill("✎", pal.accentAmber, pal) { editingSegIdx = idx; editingSegVal = seg.text }
                                                        GlassPill("⧉", pal.accentEmerald, pal) { onCopy(seg.text) }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                InteractiveParagraphView(
                                    words = words,
                                    rawTranscript = transcriptText,
                                    shownText = shownText,
                                    romanize = romanize,
                                    fontSize = fontSize,
                                    isRecording = isRecording,
                                    autoScroll = autoScroll,
                                    isPlaying = isPlaying,
                                    playerPosSec = playerPosSec,
                                    playerDurSec = playerDurSec,
                                    pal = pal,
                                    onSeekSec = onSeekSec,
                                )
                            }
                        }
                    }
                }

                // Export Row (Copy Format Selector + Share + Save-to-File)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassPill("Copy", Color.White, pal, active = true) { onCopy(copyFormat) }
                    val nextCopy = when (copyFormat) { "plain" -> "timed"; "timed" -> "md"; else -> "plain" }
                    GlassPill(copyFormat.uppercase(), pal.accentViolet, pal) { onSelectCopyFormat(nextCopy) }
                    GlassPill("★ Save", pal.accentAmber, pal, onClick = onSaveHistory)
                    listOf("txt" to ".TXT", "srt" to ".SRT", "dual_srt" to "Dual .SRT", "vtt" to ".VTT", "lrc" to ".LRC", "md" to ".MD", "pdf" to ".PDF", "json" to ".JSON").forEach { (ext, lbl) ->
                        if (ext == "dual_srt" && !smBilingualSrt) return@forEach
                        val tint = when (ext) {
                            "txt" -> pal.accentCyan; "srt" -> pal.accentAmber; "dual_srt" -> pal.accentEmerald
                            "vtt" -> pal.accentEmerald; "lrc" -> pal.accentRose; "md" -> pal.accentViolet
                            "pdf" -> pal.accentAmber; else -> pal.accentCyan
                        }
                        GlassPill(lbl, tint, pal) { onExportExt(ext, true) }
                    }
                }
            }
        }

        // ---------------- Live Caption / Teleprompter Overlay ----------------
        if (showTeleprompter) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (tpObsMode) Color(0xFF00FF00) else Color(0xE8020612))
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        GlassPill(if (isRecording) "● LIVE CAPTION" else "CAPTION VIEW", Color.White, pal, active = true) {}
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassPill("OBS", if (tpObsMode) Color.White else pal.accentEmerald, pal, active = tpObsMode) { tpObsMode = !tpObsMode }
                            GlassPill("✕ Exit", pal.accentRose, pal) { showTeleprompter = false }
                        }
                    }
                    Slider(value = tpSize, onValueChange = { tpSize = it }, valueRange = 20f..64f)
                    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.BottomCenter) {
                        Text(
                            shownText.ifBlank { "Waiting for speech… / बोलना शुरू करें…" }.takeLast(450),
                            color = if (tpObsMode) Color.Black else Color.White,
                            fontSize = tpSize.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = (tpSize * 1.4f).sp,
                        )
                    }
                }
            }
        }

        // ---------------- Settings & Updates Dialog ----------------
        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⚙ Settings & Updates", color = pal.accentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("v${BuildConfig.VERSION_NAME}", color = pal.accentEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                        // APP UPDATES & ALL VERSIONS
                        Text("APP UPDATES & ALL VERSIONS", color = pal.accentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Installed: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", color = pal.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    GlassPill("↗ Share App Link", pal.accentEmerald, pal) { onShareAppLink(null) }
                                    GlassPill("⧉ Copy Link", pal.accentCyan, pal) { onCopyAppLink(null) }
                                }
                                GlassPill("📄 What's New in v${BuildConfig.VERSION_NAME}", pal.accentCyan, pal) {
                                    viewingRelease = releases.firstOrNull { it.tag.removePrefix("v") == BuildConfig.VERSION_NAME }
                                        ?: AppRelease(
                                            tag = "v${BuildConfig.VERSION_NAME}", name = "TinyASR Studio v${BuildConfig.VERSION_NAME}", publishedAt = "Installed",
                                            notes = "• Fixed crash during file transcription (`UnknownFormatConversionException: Conversion = '·'` caused by unescaped `%` in live progress label)\n• Upgraded Errors & Diagnostics Logger (`DiagnosticsLogger.kt`): rich device/RAM/state crash reports, 40-step breadcrumbs, persistent error timeline (<= 64 KB), View Full Logs modal, Share & Save .TXT\n• Hardened Batch filenames with `%` and ALL `.format()` strings across the app\n• Fixed `onTrimMemory` treating `TRIM_MEMORY_UI_HIDDEN` as critical RAM pressure + added `activeNativeOps` thread-safety in `TinyAsrEngine`",
                                            apkUrl = "", apkName = "", apkSizeBytes = 0L, isLatest = false,
                                        )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Cached: $cachedApksCount APK (${AppUpdater.formatMb(cachedApksBytes)})", color = pal.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    GlassPill("🗑 Clean", pal.accentRose, pal, onClick = onCleanApks)
                                }
                                Button(
                                    onClick = onCheckUpdates,
                                    enabled = !checkingUpdates && downloadingTag == null,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.fillMaxWidth().height(38.dp),
                                ) {
                                    Text(if (checkingUpdates) "Checking…" else "↻ Check Latest & Older Versions", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                                if (updateError != null) Text("Error: $updateError", color = pal.accentRose, fontSize = 11.sp)
                                if (releases.isNotEmpty()) {
                                    val latest = releases.first()
                                    val hasNewer = AppUpdater.isNewerTag(latest.tag, BuildConfig.VERSION_NAME)
                                    HorizontalDivider(color = pal.glassBorder)
                                    Text(if (hasNewer) "🆕 Latest: ${latest.tag}" else "✅ Latest: ${latest.tag}", color = if (hasNewer) pal.accentEmerald else pal.accentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        GlassPill("📄 Changes", pal.accentCyan, pal) { viewingRelease = latest }
                                        GlassPill("↗ Share", pal.accentAmber, pal) { onShareAppLink(latest) }
                                        if (downloadingTag == latest.tag) {
                                            Text("${(downloadProgress * 100).toInt()}%", color = pal.accentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterVertically))
                                        } else {
                                            GlassPill(if (hasNewer) "⬇ Update" else "↻ Re-install", pal.accentEmerald, pal) { onInstallRelease(latest) }
                                        }
                                    }
                                    if (downloadingTag == latest.tag) LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape))
                                    val older = releases.drop(1)
                                    if (older.isNotEmpty()) {
                                        Text("OLDER VERSIONS (${older.size}) — Tap to read", color = pal.accentViolet, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        older.forEach { rel ->
                                            GlassCard(pal, Modifier.fillMaxWidth().clickable { viewingRelease = rel }, RoundedCornerShape(10.dp)) {
                                                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text("${rel.tag} 📄", color = pal.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                        Text("${rel.publishedAt} · ${AppUpdater.formatMb(rel.apkSizeBytes)}", color = pal.textSecondary, fontSize = 10.sp)
                                                    }
                                                    GlassPill("↗", pal.accentAmber, pal) { onShareAppLink(rel) }
                                                    if (downloadingTag == rel.tag) Text("${(downloadProgress * 100).toInt()}%", color = pal.accentCyan, fontSize = 11.sp)
                                                    else GlassPill("⬇", pal.accentCyan, pal) { onInstallRelease(rel) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // ENGINE & PERFORMANCE
                        HorizontalDivider(color = pal.glassBorder)
                        Text("ENGINE & PERFORMANCE", color = pal.accentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        val maxDeviceThreads = remember { Runtime.getRuntime().availableProcessors().coerceIn(2, 32) }
                        Text("CPU Threads: $threads / $maxDeviceThreads cores (higher = faster)", color = pal.textPrimary, fontSize = 12.sp)
                        Slider(
                            value = threads.toFloat().coerceIn(1f, maxDeviceThreads.toFloat()),
                            onValueChange = { onUpdateThreads(it.toInt().coerceIn(1, maxDeviceThreads)) },
                            valueRange = 1f..maxDeviceThreads.toFloat(),
                            steps = (maxDeviceThreads - 2).coerceAtLeast(0),
                        )
                        Text("Beam Width: B$beam (higher = more accurate)", color = pal.textPrimary, fontSize = 12.sp)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(1 to "B1 Fast", 2 to "B2 Bal", 4 to "B4 Best", 8 to "B8 Max").forEach { (b, lbl) ->
                                GlassPill(lbl, if (beam == b) Color.White else pal.accentAmber, pal, active = beam == b) { onSelectBeam(b) }
                            }
                        }
                        Text("Auto Hindi Script: $autoHiScript", color = pal.textPrimary, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassPill("hi (HI+EN)", if (autoHiScript == "hi") Color.White else pal.accentAmber, pal, active = autoHiScript == "hi") { onSelectAutoHiScript("hi") }
                            GlassPill("hi-Deva (शुद्ध)", if (autoHiScript == "hi-Deva") Color.White else pal.accentRose, pal, active = autoHiScript == "hi-Deva") { onSelectAutoHiScript("hi-Deva") }
                        }
                        SettingToggle("Paragraph Splitting (tinypar)", tinypar, pal, onToggleTinypar)
                        SettingToggle("Low-CPU Live Mode", lowCpu, pal, onToggleLowCpu)
                        SettingToggle("Silence Auto-Pause (3s)", silencePause, pal, onToggleSilencePause)
                        SettingToggle("Auto-Save Draft", autoDraft, pal, onToggleAutoDraft)
                        SettingToggle("Auto-Scroll Live Transcript", autoScroll, pal, onToggleAutoScroll)
                        SettingToggle("Keep Screen On", keepScreenOn, pal, onToggleKeepScreenOn)
                        SettingToggle("Auto-Delete Old Cache", autoCleanCache, pal, onToggleAutoCleanCache)
                        SettingToggle("Auto-Check Updates (24h)", autoCheckUpdates, pal, onToggleAutoCheckUpdates)
                        SettingToggle("Show Live Indicators (RAM/Time/Batt)", showTelemetry, pal, onToggleShowTelemetry)
                        Text("Auto-Stop Recording Timer: ${if (autoStopMinutes == 0) "Off" else "${autoStopMinutes}m"}", color = pal.textPrimary, fontSize = 12.sp)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (m, lbl) ->
                                GlassPill(lbl, if (autoStopMinutes == m) Color.White else pal.accentAmber, pal, active = autoStopMinutes == m) { onUpdateAutoStopMinutes(m) }
                            }
                        }
                        Text("SRT Max Chars: $srtChars", color = pal.textPrimary, fontSize = 12.sp)
                        Slider(value = srtChars.toFloat(), onValueChange = { onUpdateSrtChars(it.toInt()) }, valueRange = 24f..80f)

                        // 🧠 SMART FEATURES (Dedicated Category — Individual ON/OFF Toggles)
                        HorizontalDivider(color = pal.glassBorder)
                        Text("🧠 SMART FEATURES (ON / OFF)", color = pal.accentEmerald, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Isolated add-ons — ZERO change to native TinyASR engine!", color = pal.textSecondary, fontSize = 10.5.sp)
                        SettingToggle("#1 Auto-Detect Benchmark", smAutoDetect, pal, onToggleSmAutoDetect)
                        Text(smartBenchNote, color = pal.accentCyan, fontSize = 10.5.sp)
                        GlassPill("⚡ Run 1s Benchmark", pal.accentEmerald, pal, onClick = onRunSmartBenchmark)
                        SettingToggle("#2 Voice Commands (new line / पूर्ण विराम)", smVoiceCmd, pal, onToggleSmVoiceCmd)
                        SettingToggle("#3 Auto-Summary & Key Points", smAutoSummary, pal, onToggleSmAutoSummary)
                        SettingToggle("#5 Smart Auto-Naming (exports)", smAutoName, pal, onToggleSmAutoName)
                        SettingToggle("#6 Numbers, Times & URLs Formatter", smNumFormat, pal, onToggleSmNumFormat)
                        SettingToggle("#7 Bilingual Dual-Line .SRT", smBilingualSrt, pal, onToggleSmBilingualSrt)
                        SettingToggle("#9 Smart App Lock (PIN / Biometric)", smAppLock, pal, onToggleSmAppLock)
                        SettingToggle("#10 Local Wi-Fi Sync (Phone → PC)", smWifiSync, pal, onToggleSmWifiSync)
                        if (smWifiSync) {
                            OutlinedTextField(
                                value = localPcUrl,
                                onValueChange = { localPcUrl = it; onUpdateSmPcUrl(it) },
                                label = { Text("PC LAN URL (http://192.168.x.x:8765)", fontSize = 10.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            GlassPill("📱 Send Transcript to PC", pal.accentCyan, pal, onClick = onSendToPcWifi)
                        }
                        SettingToggle("#11 Smart Chapters (YouTube Timestamps)", sf("chapters"), pal) { onToggleSmartExtraFlag("chapters", it) }
                        SettingToggle("#12 Speaker Turns / Dialogue Formatter", sf("dialogue"), pal) { onToggleSmartExtraFlag("dialogue", it) }
                        SettingToggle("#13 Topic Tags & Hashtags Generator", sf("hashtags"), pal) { onToggleSmartExtraFlag("hashtags", it) }
                        SettingToggle("#14 Read-Aloud (Offline TTS)", sf("tts"), pal) { onToggleSmartExtraFlag("tts", it) }
                        SettingToggle("#15 PII / Privacy Redactor", sf("pii"), pal) { onToggleSmartExtraFlag("pii", it) }
                        SettingToggle("#16 Profanity / Abuse Masking", sf("profanity"), pal) { onToggleSmartExtraFlag("profanity", it) }
                        if (sf("profanity")) {
                            OutlinedTextField(
                                value = localBannedWords,
                                onValueChange = { localBannedWords = it; onUpdateSmBannedWords(it) },
                                label = { Text("#16 Custom Banned Words (a,b)", fontSize = 10.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        SettingToggle("#17 Script Ratio & Heatmap Bar", sf("heatmap"), pal) { onToggleSmartExtraFlag("heatmap", it) }
                        SettingToggle("#18 Auto-Backup & Restore (.JSON)", sf("backup"), pal) { onToggleSmartExtraFlag("backup", it) }
                        if (sf("backup")) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                GlassPill("⬇ Backup JSON", pal.accentEmerald, pal, onClick = onBackupSettings)
                                GlassPill("⬆ Restore JSON", pal.accentCyan, pal, onClick = onRestoreSettings)
                            }
                        }
                        SettingToggle("#19 Quote Card / Status Poster (.PNG)", sf("quoteCard"), pal) { onToggleSmartExtraFlag("quoteCard", it) }
                        SettingToggle("#20 Global Search (History + Batch)", sf("globalSearch"), pal) { onToggleSmartExtraFlag("globalSearch", it) }

                        // CUSTOM FIND-REPLACE DICTIONARY
                        HorizontalDivider(color = pal.glassBorder)
                        Text("CUSTOM DICTIONARY AUTO-FIX", color = pal.accentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        var dictFrom by remember { mutableStateOf("") }
                        var dictTo by remember { mutableStateOf("") }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            OutlinedTextField(value = dictFrom, onValueChange = { dictFrom = it }, label = { Text("Wrong", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = dictTo, onValueChange = { dictTo = it }, label = { Text("Fix", fontSize = 10.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassPill("+ Add Rule", pal.accentEmerald, pal) {
                                if (dictFrom.isNotBlank()) { onAddDictionaryRule(dictFrom, dictTo); dictFrom = ""; dictTo = "" }
                            }
                            if (dictionaryRules.isNotEmpty()) GlassPill("Apply Now", pal.accentCyan, pal, onClick = onApplyDictionaryNow)
                        }
                        dictionaryRules.forEachIndexed { idx, r ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${r.from}  →  ${r.to}", color = pal.textSecondary, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                                GlassPill("✕", pal.accentRose, pal) { onDeleteDictionaryRule(idx) }
                            }
                        }

                        // MODEL PACKS
                        HorizontalDivider(color = pal.glassBorder)
                        Text("MODEL PACKS (HI & EN ONLY)", color = pal.accentEmerald, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Hindi: ${if (hiLoaded) "Loaded ✓" else "Standby"} · English: ${if (enLoaded) "Loaded ✓" else "Standby"} · LID: ${if (lidLoaded) "Loaded ✓" else "Standby"}", color = pal.textSecondary, fontSize = 11.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassPill("Preload HI+EN", pal.accentEmerald, pal, onClick = onPreloadBoth)
                            GlassPill("Free RAM", pal.accentRose, pal, onClick = onFreeRam)
                        }

                        // CONTEXT BIASING + SAVED PROFILES
                        HorizontalDivider(color = pal.glassBorder)
                        Text("CONTEXT BIASING & PROFILES", color = pal.accentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        if (profiles.isNotEmpty()) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                profiles.forEachIndexed { idx, p ->
                                    GlassPill(p.name, pal.accentCyan, pal) {
                                        cTitle = p.title; cDesc = p.desc; cCaption = p.caption; cScore = p.score
                                        onApplyContext(p.title, p.desc, p.caption, p.score)
                                    }
                                    GlassPill("✕", pal.accentRose, pal) { onDeleteProfile(idx) }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = profileName, onValueChange = { profileName = it }, label = { Text("Profile name", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            GlassPill("Save", pal.accentEmerald, pal) {
                                if (profileName.isNotBlank()) { onSaveProfile(profileName, cTitle, cDesc, cCaption, cScore); profileName = "" }
                            }
                        }
                        OutlinedTextField(value = cTitle, onValueChange = { cTitle = it }, label = { Text("Title / Speaker") }, singleLine = true)
                        OutlinedTextField(value = cDesc, onValueChange = { cDesc = it }, label = { Text("Keywords / Names") })
                        OutlinedTextField(value = cCaption, onValueChange = { cCaption = it }, label = { Text("Caption Note") }, singleLine = true)
                        Text("Bias Score: %.1f".format(cScore), color = pal.textPrimary, fontSize = 12.sp)
                        Slider(value = cScore, onValueChange = { cScore = it }, valueRange = 0f..4f)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlassPill("Apply Bias", pal.accentEmerald, pal) { onApplyContext(cTitle, cDesc, cCaption, cScore) }
                            GlassPill("Clear Bias", pal.accentRose, pal) { cTitle = ""; cDesc = ""; cCaption = ""; onClearContext() }
                        }

                        // LIQUID GLASS APPEARANCE
                        HorizontalDivider(color = pal.glassBorder)
                        Text("LIQUID GLASS APPEARANCE", color = pal.accentViolet, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("emerald" to "Emerald", "crystal" to "Crystal", "ocean" to "Ocean", "sunset" to "Sunset", "steel" to "Steel").forEach { (id, lbl) ->
                                GlassPill(lbl, if (themePreset == id) Color.White else pal.accentCyan, pal, active = themePreset == id) { onSelectPreset(id) }
                            }
                        }
                        Text("Glass Opacity: ${(glassAlpha * 100).toInt()}%", color = pal.textPrimary, fontSize = 12.sp)
                        Slider(value = glassAlpha, onValueChange = onChangeAlpha, valueRange = 0.04f..0.40f)
                        SettingToggle("Animated Silk Waves", animateWaves, pal, onToggleAnimateWaves)
                        GlassPill("Reset All Defaults", pal.accentRose, pal, onClick = onResetSettings)

                        // DIAGNOSTICS & LOGS (Always available — offline Device + Crash + Error Timeline!)
                        HorizontalDivider(color = pal.glassBorder)
                        Text("🩺 DIAGNOSTICS & LOGS", color = if (!lastCrashLog.isNullOrBlank()) pal.accentRose else pal.accentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(10.dp)) {
                            Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val healthLabel = when {
                                    !lastCrashLog.isNullOrBlank() -> "⚠ Last crash saved · $diagErrorCount error(s)"
                                    diagErrorCount > 0 -> "● No crashes · $diagErrorCount logged error(s)"
                                    else -> "✓ Healthy · No crashes or errors"
                                }
                                Text(
                                    healthLabel,
                                    color = when {
                                        !lastCrashLog.isNullOrBlank() -> pal.accentRose
                                        diagErrorCount > 0 -> pal.accentAmber
                                        else -> pal.accentEmerald
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (!lastCrashLog.isNullOrBlank()) {
                                    Text(lastCrashLog.take(360), color = pal.textSecondary, fontSize = 9.5.sp, lineHeight = 13.sp)
                                }
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    GlassPill("📄 View Logs", pal.accentCyan, pal) {
                                        diagReportPreview = onBuildFullDiagReport()
                                        showDiagViewer = true
                                    }
                                    GlassPill("⧉ Copy Report", pal.accentEmerald, pal, onClick = onCopyCrashLog)
                                    GlassPill("↗ Share", pal.accentAmber, pal, onClick = onShareDiagLog)
                                    GlassPill("⬇ .TXT", pal.accentViolet, pal, onClick = onSaveDiagLog)
                                    GlassPill("🗑 Clear", pal.accentRose, pal, onClick = onClearCrashLog)
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Close") } },
            )
        }

        // Diagnostics & Full Logs Viewer Dialog
        if (showDiagViewer) {
            AlertDialog(
                onDismissRequest = { showDiagViewer = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("🩺 Diagnostics & Event Log", color = pal.accentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        GlassPill("↻", pal.accentEmerald, pal) { diagReportPreview = onBuildFullDiagReport() }
                    }
                },
                text = {
                    Column(Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            GlassPill("⧉ Copy", pal.accentEmerald, pal, onClick = onCopyCrashLog)
                            GlassPill("↗ Share", pal.accentAmber, pal, onClick = onShareDiagLog)
                            GlassPill("⬇ .TXT", pal.accentViolet, pal, onClick = onSaveDiagLog)
                            GlassPill("🗑 Clear", pal.accentRose, pal) {
                                onClearCrashLog()
                                diagReportPreview = onBuildFullDiagReport()
                            }
                        }
                        Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                            Text(
                                diagReportPreview.ifBlank { "No diagnostics available." },
                                color = pal.textPrimary,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showDiagViewer = false }) { Text("Close") }
                },
            )
        }

        // Release Changelog Reader
        viewingRelease?.let { rel ->
            AlertDialog(
                onDismissRequest = { viewingRelease = null },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = {
                    Column {
                        Text("📄 What's New — ${rel.tag}", color = pal.accentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text(if (rel.apkSizeBytes > 0) "${rel.publishedAt} · ${AppUpdater.formatMb(rel.apkSizeBytes)}" else rel.publishedAt, color = pal.accentEmerald, fontSize = 11.sp)
                    }
                },
                text = {
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        Text(rel.notes.ifBlank { "No changelog." }, color = pal.textPrimary, fontSize = 12.5.sp, lineHeight = 19.sp)
                    }
                },
                confirmButton = {
                    if (rel.apkUrl.isNotBlank()) TextButton(onClick = { onInstallRelease(rel); viewingRelease = null }) { Text("⬇ Download & Install", color = pal.accentEmerald) }
                    else TextButton(onClick = { viewingRelease = null }) { Text("Close") }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (rel.apkUrl.isNotBlank()) TextButton(onClick = { onShareAppLink(rel) }) { Text("↗ Share", color = pal.accentAmber) }
                        TextButton(onClick = { viewingRelease = null }) { Text("Close") }
                    }
                },
            )
        }

        // Stats Dialog
        if (showStats) {
            val st = ExportHelper.computeStats(transcriptText, durationSec)
            AlertDialog(
                onDismissRequest = { showStats = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = { Text("📊 Transcript Insights", color = pal.accentCyan, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Words: ${st.words} · Chars: ${st.chars} (${st.charsNoSpace} no space)", color = pal.textPrimary, fontSize = 13.sp)
                        Text("Speed: ${st.wpm} WPM · Sentences: ${st.sentences} · ~${st.readMin} min read", color = pal.accentEmerald, fontSize = 13.sp)
                        Text("Script Mix: Hindi ${st.hiPct}% / English ${st.enPct}%", color = pal.accentAmber, fontSize = 13.sp)
                        if (st.topWords.isNotEmpty()) Text("Top Words: " + st.topWords.joinToString(", ") { "${it.first} ×${it.second}" }, color = pal.accentViolet, fontSize = 12.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { showStats = false }) { Text("Close") } },
            )
        }

        // History Dialog
        if (showHistory) {
            AlertDialog(
                onDismissRequest = { showHistory = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("◷ Saved History", color = pal.accentAmber, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClearHistory) { Text("Clear", color = pal.accentRose) }
                    }
                },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (historyItems.isEmpty()) Text("No saved transcripts yet.", color = pal.textSecondary, fontSize = 13.sp)
                        historyItems.forEach { item ->
                            GlassCard(pal, Modifier.fillMaxWidth().clickable { onRestoreHistory(item); showHistory = false }, RoundedCornerShape(12.dp)) {
                                Text(item.take(150), color = pal.textPrimary, fontSize = 12.5.sp, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Close") } },
            )
        }

        // Batch Inline Rename Dialog
        renamingBatchItem?.let { target ->
            AlertDialog(
                onDismissRequest = { renamingBatchItem = null },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = { Text("✎ Rename Batch Label", color = pal.accentAmber, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(value = renameText, onValueChange = { renameText = it }, label = { Text("Custom name for export") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                },
                confirmButton = {
                    TextButton(onClick = {
                        onRenameBatch(target.id, renameText)
                        if (openedBatchId == target.id) openedBatchName = renameText.trim()
                        renamingBatchItem = null
                    }) { Text("Save", color = pal.accentEmerald) }
                },
                dismissButton = { TextButton(onClick = { renamingBatchItem = null }) { Text("Cancel") } },
            )
        }

        // Add Bookmark Dialog
        if (showBookmarkDialog) {
            AlertDialog(
                onDismissRequest = { showBookmarkDialog = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = { Text("★ Bookmark @ ${fmtShort(bookmarkSec)}", color = pal.accentAmber, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(value = bookmarkNote, onValueChange = { bookmarkNote = it }, label = { Text("Note / Highlight") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                },
                confirmButton = {
                    TextButton(onClick = { onAddBookmark(bookmarkSec, bookmarkNote); showBookmarkDialog = false }) { Text("Save ★", color = pal.accentEmerald) }
                },
                dismissButton = { TextButton(onClick = { showBookmarkDialog = false }) { Text("Cancel") } },
            )
        }

        // Diff / Compare Dialog (Snapshot A vs Current B)
        if (showCompareDialog) {
            AlertDialog(
                onDismissRequest = { showCompareDialog = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = { Text("⇆ Compare Outputs (A vs B)", color = pal.accentCyan, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassPill("Save Current as Snapshot A", pal.accentEmerald, pal) {
                            compareSnapA = "A ($langMode · B$beam)" to shownText
                        }
                        val snapA = compareSnapA
                        if (snapA == null) {
                            Text("Tap 'Save Current as Snapshot A', then switch B1/B4 or Language, tap ↻ Re-run, and compare here!", color = pal.textSecondary, fontSize = 12.sp)
                        } else {
                            val (lblA, txtA) = snapA
                            Text("$lblA (${txtA.split(Regex("\\s+")).count { it.isNotBlank() }}w):", color = pal.accentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(10.dp)) {
                                Text(txtA.take(500).ifBlank { "(Empty)" }, color = pal.textPrimary, fontSize = 11.5.sp, modifier = Modifier.padding(8.dp))
                            }
                            Text("Current B ($langMode · B$beam, ${shownText.split(Regex("\\s+")).count { it.isNotBlank() }}w):", color = pal.accentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(10.dp)) {
                                Text(shownText.take(500).ifBlank { "(Empty)" }, color = pal.textPrimary, fontSize = 11.5.sp, modifier = Modifier.padding(8.dp))
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showCompareDialog = false }) { Text("Close") } },
            )
        }

        // Smart Auto-Summary Dialog (100% Offline)
        if (showSummaryDialog) {
            val summaryText = remember(transcriptText) { SmartFeatures.extractSummary(transcriptText) }
            AlertDialog(
                onDismissRequest = { showSummaryDialog = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = { Text("🧠 Smart Summary & Key Points", color = pal.accentEmerald, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        Text(summaryText, color = pal.textPrimary, fontSize = 12.5.sp, lineHeight = 19.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { onCopy(summaryText) }) { Text("⧉ Copy Summary", color = pal.accentCyan) } },
                dismissButton = { TextButton(onClick = { showSummaryDialog = false }) { Text("Close") } },
            )
        }

        // #11 / #13 Chapters & Hashtags Dialog
        if (showChaptersDialog) {
            val chText = remember(words.size, transcriptText, smartExtraFlags["chapters"], smartExtraFlags["hashtags"]) {
                buildString {
                    if (sf("chapters")) {
                        append("YouTube Chapters:\n")
                        append(SmartFeatures.generateChapters(words))
                    }
                    if (sf("hashtags")) {
                        if (isNotEmpty()) append("\n\n")
                        append("Hashtags / Tags:\n")
                        append(SmartFeatures.generateHashtags(transcriptText))
                    }
                }
            }
            val dlgTitle = when {
                sf("chapters") && sf("hashtags") -> "📑 Chapters & Hashtags"
                sf("chapters") -> "📑 YouTube Chapters"
                else -> "# Hashtags & Tags"
            }
            AlertDialog(
                onDismissRequest = { showChaptersDialog = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = { Text(dlgTitle, color = pal.accentCyan, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        Text(chText, color = pal.textPrimary, fontSize = 12.5.sp, lineHeight = 19.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { onCopy(chText) }) { Text("⧉ Copy All", color = pal.accentEmerald) } },
                dismissButton = { TextButton(onClick = { showChaptersDialog = false }) { Text("Close") } },
            )
        }

        // #20 Global Search Across ALL History + Batch Transcripts
        if (showGlobalSearchDialog) {
            val q = globalSearchQuery.trim().lowercase()
            val batchHits = batchItems.filter { it.text.isNotBlank() && (q.isEmpty() || it.text.lowercase().contains(q) || it.name.lowercase().contains(q)) }
            val histHits = historyItems.mapIndexedNotNull { idx, h -> if (q.isEmpty() || h.lowercase().contains(q)) idx to h else null }
            AlertDialog(
                onDismissRequest = { showGlobalSearchDialog = false },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = { Text("🌐 Global Search (All)", color = pal.accentAmber, fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.heightIn(max = 400.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = globalSearchQuery, onValueChange = { globalSearchQuery = it }, label = { Text("Search History & Batch…") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (batchHits.isEmpty() && histHits.isEmpty()) Text("No matching transcripts found.", color = pal.textSecondary, fontSize = 12.sp)
                            batchHits.forEach { b ->
                                GlassCard(pal, Modifier.fillMaxWidth().clickable { openedBatchId = b.id; openedBatchName = b.name; onOpenBatch(b.id); activeTab = "studio"; showGlobalSearchDialog = false }, RoundedCornerShape(10.dp)) {
                                    Column(Modifier.padding(8.dp)) {
                                        Text("[Batch] ${b.name}", color = pal.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Text(b.text.take(120), color = pal.textPrimary, fontSize = 11.5.sp)
                                    }
                                }
                            }
                            histHits.forEach { (i, h) ->
                                GlassCard(pal, Modifier.fillMaxWidth().clickable { onRestoreHistory(h); showGlobalSearchDialog = false }, RoundedCornerShape(10.dp)) {
                                    Column(Modifier.padding(8.dp)) {
                                        Text("[History #${i + 1}]", color = pal.accentEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        Text(h.take(120), color = pal.textPrimary, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showGlobalSearchDialog = false }) { Text("Close") } },
            )
        }

        // Smart App Lock Overlay (#9 Built-in Keyguard PIN / Fingerprint / Face)
        if (!isAppUnlocked) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xF2020612)),
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(pal, Modifier.padding(24.dp), RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("🔒 TinyASR Studio Locked", color = pal.accentCyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Unlock with your phone PIN, Face or Fingerprint to view private transcripts.", color = pal.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                        GlassPill("Unlock Now", Color.White, pal, active = true, onClick = onRequestUnlock)
                    }
                }
            }
        }
    }
    }
    }
}

@Composable
private fun StudioSidebarContent(
    pal: GlassPalette,
    isDark: Boolean,
    activeTab: String,
    batchCount: Int,
    themePreset: String,
    glassAlpha: Float,
    animateWaves: Boolean,
    fontSize: Float,
    langMode: String,
    autoHiScript: String,
    beam: Int,
    threads: Int,
    lowCpu: Boolean,
    tinypar: Boolean,
    silencePause: Boolean,
    autoDraft: Boolean,
    keepScreenOn: Boolean,
    autoScroll: Boolean,
    autoCleanCache: Boolean,
    autoCheckUpdates: Boolean,
    showTelemetry: Boolean,
    autoStopMinutes: Int,
    hasNewUpdateBadge: Boolean,
    srtChars: Int,
    hiLoaded: Boolean,
    enLoaded: Boolean,
    lidLoaded: Boolean,
    onClose: () -> Unit,
    onSelectTab: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onChangeAlpha: (Float) -> Unit,
    onChangeFontSize: (Float) -> Unit,
    onToggleAnimateWaves: (Boolean) -> Unit,
    onSelectLang: (String) -> Unit,
    onSelectAutoHiScript: (String) -> Unit,
    onToggleBeam: () -> Unit,
    onSelectBeam: (Int) -> Unit,
    onUpdateThreads: (Int) -> Unit,
    onUpdateSrtChars: (Int) -> Unit,
    onToggleTinypar: (Boolean) -> Unit,
    onToggleLowCpu: (Boolean) -> Unit,
    onToggleSilencePause: (Boolean) -> Unit,
    onToggleAutoDraft: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onToggleAutoScroll: (Boolean) -> Unit,
    onToggleAutoCleanCache: (Boolean) -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onToggleShowTelemetry: (Boolean) -> Unit,
    onUpdateAutoStopMinutes: (Int) -> Unit,
    onPickFile: () -> Unit,
    onOpenTeleprompter: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onShareAppLink: () -> Unit,
    onCopyAppLink: () -> Unit,
    onPreloadBoth: () -> Unit,
    onFreeRam: () -> Unit,
    onResetSettings: () -> Unit,
) {
    ModalDrawerSheet(
        modifier = Modifier.fillMaxWidth(0.84f).widthIn(max = 330.dp),
        drawerContainerColor = if (isDark) Color(0xEE060B16) else Color(0xF5FFFFFF),
        drawerContentColor = pal.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            // Sidebar Brand Header
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("TinyASR Studio", color = pal.accentCyan, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    Text("v${BuildConfig.VERSION_NAME} • HI & EN Offline • ${threads}T", color = pal.accentEmerald, fontSize = 10.5.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    GlassPill(if (isDark) "☀" else "☾", pal.accentAmber, pal, onClick = onToggleTheme)
                    GlassPill("✕", pal.accentRose, pal, onClick = onClose)
                }
            }
            Text("← Swipe left to close menu", color = pal.textSecondary, fontSize = 10.sp)
            HorizontalDivider(color = pal.glassBorder)

            // Share App Download Link Card
            Text("SHARE APP WITH FRIENDS", color = pal.accentEmerald, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Share direct APK download link so anyone can install & use offline.", color = pal.textSecondary, fontSize = 11.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlassPill("↗ Share Link", Color.White, pal, active = true, onClick = onShareAppLink)
                        GlassPill("⧉ Copy URL", pal.accentCyan, pal, onClick = onCopyAppLink)
                    }
                }
            }

            // Quick Navigation
            HorizontalDivider(color = pal.glassBorder)
            Text("NAVIGATION & TOOLS", color = pal.accentCyan, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                GlassPill("Studio", if (activeTab == "studio") Color.White else pal.accentCyan, pal, active = activeTab == "studio") { onSelectTab("studio") }
                GlassPill(if (batchCount == 0) "Batch" else "Batch ($batchCount)", if (activeTab == "batch") Color.White else pal.accentViolet, pal, active = activeTab == "batch") { onSelectTab("batch") }
                GlassPill("Upload", pal.accentEmerald, pal, onClick = onPickFile)
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                GlassPill("📺 Caption", pal.accentEmerald, pal, onClick = onOpenTeleprompter)
                GlassPill("📊 Stats", pal.accentCyan, pal, onClick = onOpenStats)
                GlassPill("◷ History", pal.accentAmber, pal, onClick = onOpenHistory)
            }
            GlassPill(
                if (hasNewUpdateBadge) "⚙ Updates • Profiles • Dictionary (NEW!)" else "⚙ Full Settings, Profiles & Updates",
                if (hasNewUpdateBadge) Color.White else pal.accentViolet,
                pal,
                active = hasNewUpdateBadge,
                onClick = onOpenSettings,
            )

            // Language & Engine Controls
            HorizontalDivider(color = pal.glassBorder)
            Text("LANGUAGE & ENGINE", color = pal.accentAmber, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("auto" to "Auto", "hi" to "हिन्दी+EN", "hi-Deva" to "देवनागरी", "en" to "English").forEach { (code, lbl) ->
                    GlassPill(lbl, if (langMode == code) Color.White else pal.accentEmerald, pal, active = langMode == code) { onSelectLang(code) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassPill("hi (HI+EN)", if (autoHiScript == "hi") Color.White else pal.accentAmber, pal, active = autoHiScript == "hi") { onSelectAutoHiScript("hi") }
                GlassPill("hi-Deva", if (autoHiScript == "hi-Deva") Color.White else pal.accentRose, pal, active = autoHiScript == "hi-Deva") { onSelectAutoHiScript("hi-Deva") }
                GlassPill(if (beam <= 1) "⚡ B1 Fast" else "🎯 B$beam", pal.accentCyan, pal, onClick = onToggleBeam)
            }
            Text("Beam Width: B$beam", color = pal.textPrimary, fontSize = 11.5.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(1 to "B1 Fast", 2 to "B2 Bal", 4 to "B4 Best", 8 to "B8 Max").forEach { (b, lbl) ->
                    GlassPill(lbl, if (beam == b) Color.White else pal.accentAmber, pal, active = beam == b) { onSelectBeam(b) }
                }
            }
            val maxDeviceThreads = remember { Runtime.getRuntime().availableProcessors().coerceIn(2, 32) }
            Text("CPU Threads: $threads / $maxDeviceThreads cores", color = pal.textPrimary, fontSize = 11.5.sp)
            Slider(
                value = threads.toFloat().coerceIn(1f, maxDeviceThreads.toFloat()),
                onValueChange = { onUpdateThreads(it.toInt().coerceIn(1, maxDeviceThreads)) },
                valueRange = 1f..maxDeviceThreads.toFloat(),
                steps = (maxDeviceThreads - 2).coerceAtLeast(0),
            )
            Text("SRT Max Chars: $srtChars", color = pal.textPrimary, fontSize = 11.5.sp)
            Slider(value = srtChars.toFloat(), onValueChange = { onUpdateSrtChars(it.toInt()) }, valueRange = 24f..80f)

            // All Feature & Performance Toggles
            HorizontalDivider(color = pal.glassBorder)
            Text("ALL OPTIONS & PERFORMANCE", color = pal.accentEmerald, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
            SettingToggle("Paragraph Splitting (tinypar)", tinypar, pal, onToggleTinypar)
            SettingToggle("Low-CPU Live Mode", lowCpu, pal, onToggleLowCpu)
            SettingToggle("Silence Auto-Pause (3s)", silencePause, pal, onToggleSilencePause)
            SettingToggle("Auto-Save Draft", autoDraft, pal, onToggleAutoDraft)
            SettingToggle("Auto-Scroll Live Transcript", autoScroll, pal, onToggleAutoScroll)
            SettingToggle("Keep Screen On", keepScreenOn, pal, onToggleKeepScreenOn)
            SettingToggle("Auto-Delete Old Cache", autoCleanCache, pal, onToggleAutoCleanCache)
            SettingToggle("Auto-Check Updates (24h)", autoCheckUpdates, pal, onToggleAutoCheckUpdates)
            SettingToggle("Show Live Indicators (RAM/Time)", showTelemetry, pal, onToggleShowTelemetry)
            Text("Auto-Stop Timer: ${if (autoStopMinutes == 0) "Off" else "${autoStopMinutes}m"}", color = pal.textPrimary, fontSize = 11.5.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (m, lbl) ->
                    GlassPill(lbl, if (autoStopMinutes == m) Color.White else pal.accentAmber, pal, active = autoStopMinutes == m) { onUpdateAutoStopMinutes(m) }
                }
            }
            SettingToggle("Animated Silk Waves", animateWaves, pal, onToggleAnimateWaves)

            // Appearance & Theme Presets
            HorizontalDivider(color = pal.glassBorder)
            Text("APPEARANCE & TEXT", color = pal.accentViolet, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("emerald" to "Emerald", "crystal" to "Crystal", "ocean" to "Ocean", "sunset" to "Sunset", "steel" to "Steel").forEach { (id, lbl) ->
                    GlassPill(lbl, if (themePreset == id) Color.White else pal.accentCyan, pal, active = themePreset == id) { onSelectPreset(id) }
                }
            }
            Text("Glass Opacity: ${(glassAlpha * 100).toInt()}%", color = pal.textPrimary, fontSize = 11.5.sp)
            Slider(value = glassAlpha, onValueChange = onChangeAlpha, valueRange = 0.04f..0.40f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Text Size: ${fontSize.toInt()}sp", color = pal.textPrimary, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                GlassPill("A−", pal.accentViolet, pal) { onChangeFontSize((fontSize - 1f).coerceAtLeast(12f)) }
                GlassPill("A+", pal.accentViolet, pal) { onChangeFontSize((fontSize + 1f).coerceAtMost(28f)) }
            }

            // Model Packs & Maintenance
            HorizontalDivider(color = pal.glassBorder)
            Text("MODEL PACKS & RAM", color = pal.accentRose, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
            Text("HI: ${if (hiLoaded) "✓" else "Standby"} · EN: ${if (enLoaded) "✓" else "Standby"} · LID: ${if (lidLoaded) "✓" else "Standby"}", color = pal.textSecondary, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                GlassPill("Preload HI+EN", pal.accentEmerald, pal, onClick = onPreloadBoth)
                GlassPill("Free RAM", pal.accentRose, pal, onClick = onFreeRam)
                GlassPill("Reset", pal.accentAmber, pal, onClick = onResetSettings)
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

private fun fmtShort(sec: Double): String {
    val s = sec.coerceAtLeast(0.0).toInt()
    return "%02d:%02d".format(s / 60, s % 60)
}

@Composable
private fun SilkWaveBackdrop(pal: GlassPalette, animate: Boolean) {
    val phase = if (animate) {
        val inf = rememberInfiniteTransition(label = "wave")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = (Math.PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(tween(22000, easing = LinearEasing)),
            label = "phase",
        )
        p
    } else 0.4f

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val lines = 16
        for (i in 0 until lines) {
            val k = i.toFloat() / (lines - 1) - 0.5f
            val path = Path()
            for (s in 0..32) {
                val u = s / 32f
                val x = u * w
                val cy = h * (0.68f - u * 0.44f) + sin(u * 5.0 + phase).toFloat() * h * 0.08f
                val spread = sin(u * 3.8 + phase * 0.4f).toFloat() * h * 0.11f + cos(u * 2.1).toFloat() * h * 0.04f
                val y = cy + k * spread * 1.85f
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = if (i % 2 == 0) pal.waveA else pal.waveB, style = Stroke(width = 1.5f))
        }
    }
}

@Composable
private fun WaveformSeekBar(
    waveform: List<Float>,
    isRecording: Boolean,
    playerPosSec: Double,
    playerDurSec: Double,
    pal: GlassPalette,
    onSeekSec: (Double) -> Unit,
) {
    val playFrac = if (playerDurSec > 0.1) (playerPosSec / playerDurSec).toFloat().coerceIn(0f, 1f) else 0f
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(playerDurSec) {
                detectTapGestures { offset ->
                    if (playerDurSec > 0.1) {
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        onSeekSec(f * playerDurSec)
                    }
                }
            }
    ) {
        val n = waveform.size.coerceAtLeast(1)
        val bw = size.width / n
        waveform.forEachIndexed { idx, v ->
            val bh = (v * size.height).coerceAtLeast(3f)
            val frac = idx.toFloat() / n
            val barColor = when {
                isRecording -> pal.accentRose
                playFrac > 0f && frac <= playFrac -> pal.accentEmerald
                else -> pal.accentCyan.copy(alpha = if (playFrac > 0f) 0.4f else 0.9f)
            }
            drawLine(
                color = barColor,
                start = Offset(idx * bw + bw / 2, (size.height - bh) / 2),
                end = Offset(idx * bw + bw / 2, (size.height + bh) / 2),
                strokeWidth = (bw * 0.56f).coerceAtLeast(2f),
            )
        }
    }
}

@Composable
private fun InteractiveParagraphView(
    words: List<WordToken>,
    rawTranscript: String,
    shownText: String,
    romanize: Boolean,
    fontSize: Float,
    isRecording: Boolean,
    autoScroll: Boolean,
    isPlaying: Boolean,
    playerPosSec: Double,
    playerDurSec: Double,
    pal: GlassPalette,
    onSeekSec: (Double) -> Unit,
) {
    val pScroll = rememberScrollState()
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }

    LaunchedEffect(shownText, autoScroll) {
        if (autoScroll && isRecording) pScroll.animateScrollTo(pScroll.maxValue)
    }

    // Build single text + char range map ONCE per transcript change (works on 10,000+ words with ZERO lag!)
    val indexed = remember(words.size, rawTranscript, romanize) {
        val rawOk = words.isNotEmpty() && ExportHelper.wordsToText(words) == rawTranscript
        if (!rawOk) null
        else {
            val sb = StringBuilder()
            val ranges = ArrayList<Triple<Int, Int, Double>>(words.size)
            words.forEachIndexed { idx, w ->
                if (w.text == "\n" || w.text == "\n\n") {
                    sb.append(w.text)
                } else {
                    if (idx > 0 && !w.join && sb.isNotEmpty() && !sb.endsWith("\n")) sb.append(' ')
                    val disp = if (romanize) ExportHelper.devanagariToRoman(w.text) else w.text
                    val st = sb.length
                    sb.append(disp)
                    ranges.add(Triple(st, sb.length, w.start))
                }
            }
            sb.toString() to ranges
        }
    }

    val activeRangeIdx = if (indexed != null && playerDurSec > 0.1) {
        findActiveRangeIndex(indexed.second, playerPosSec)
    } else -1

    // Auto-scroll smoothly to keep active highlighted word visible during playback!
    LaunchedEffect(activeRangeIdx, isPlaying, autoScroll) {
        if (autoScroll && isPlaying && indexed != null && activeRangeIdx in indexed.second.indices) {
            val layout = textLayout ?: return@LaunchedEffect
            val charOff = indexed.second[activeRangeIdx].first.coerceIn(0, layout.layoutInput.text.length.coerceAtLeast(1) - 1)
            val line = layout.getLineForOffset(charOff)
            val lineTop = layout.getLineTop(line).toInt()
            val target = (lineTop - 160).coerceIn(0, pScroll.maxValue)
            if (kotlin.math.abs(target - pScroll.value) > 120) {
                pScroll.animateScrollTo(target)
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(pScroll)) {
        if (indexed != null && playerDurSec > 0.1) {
            val (fullText, ranges) = indexed
            val annotated = remember(fullText, activeRangeIdx, pal.accentCyan) {
                buildAnnotatedString {
                    append(fullText)
                    if (activeRangeIdx in ranges.indices) {
                        val (s, e, _) = ranges[activeRangeIdx]
                        addStyle(
                            style = SpanStyle(
                                color = Color.White,
                                background = pal.accentCyan.copy(alpha = 0.72f),
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            start = s.coerceIn(0, fullText.length),
                            end = e.coerceIn(0, fullText.length),
                        )
                    }
                }
            }
            Text(
                text = annotated,
                color = pal.textPrimary,
                fontSize = fontSize.sp,
                lineHeight = (fontSize * 1.62f).sp,
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(ranges) {
                        detectTapGestures { offset ->
                            val layout = textLayout ?: return@detectTapGestures
                            val charPos = layout.getOffsetForPosition(offset)
                            val hit = findRangeForCharOffset(ranges, charPos)
                            if (hit != null) onSeekSec(hit.third)
                        }
                    },
            )
        } else {
            Text(shownText, color = pal.textPrimary, fontSize = fontSize.sp, lineHeight = (fontSize * 1.58f).sp)
        }
    }
}

private fun findActiveRangeIndex(ranges: List<Triple<Int, Int, Double>>, posSec: Double): Int {
    var lo = 0; var hi = ranges.lastIndex; var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (ranges[mid].third <= posSec) { ans = mid; lo = mid + 1 } else hi = mid - 1
    }
    return ans
}

private fun findRangeForCharOffset(ranges: List<Triple<Int, Int, Double>>, charPos: Int): Triple<Int, Int, Double>? {
    var lo = 0; var hi = ranges.lastIndex
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val r = ranges[mid]
        when {
            charPos < r.first -> hi = mid - 1
            charPos > r.second -> lo = mid + 1
            else -> return r
        }
    }
    return null
}

@Composable
private fun TelemetryChip(text: String, color: Color, pal: GlassPalette) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(pal.glassFill)
            .border(0.8.dp, pal.glassBorder, shape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(text, color = color, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, pal: GlassPalette, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = pal.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun GlassCard(pal: GlassPalette, modifier: Modifier, shape: RoundedCornerShape, content: @Composable () -> Unit) {
    Box(modifier = modifier.clip(shape).background(pal.glassFill).border(1.1.dp, pal.glassBorder, shape)) { content() }
}

@Composable
private fun GlassPill(text: String, tint: Color, pal: GlassPalette, active: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) Brush.horizontalGradient(listOf(pal.accentCyan, pal.accentViolet)) else Brush.horizontalGradient(listOf(pal.glassFill, pal.glassFill)))
            .border(1.dp, if (active) Color.White else pal.glassBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (active) Color.White else tint, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}
