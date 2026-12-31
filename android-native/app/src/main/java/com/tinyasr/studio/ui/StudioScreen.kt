package com.tinyasr.studio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tinyasr.studio.AppRelease
import com.tinyasr.studio.AppUpdater
import com.tinyasr.studio.BuildConfig
import com.tinyasr.studio.ExportHelper
import com.tinyasr.studio.WordToken
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun StudioScreen(
    isDark: Boolean,
    onToggleTheme: () -> Unit,
    langMode: String,
    onSelectLang: (String) -> Unit,
    beam: Int,
    onToggleBeam: () -> Unit,
    isRecording: Boolean,
    onToggleRecord: () -> Unit,
    onPickFile: () -> Unit,
    onRerun: () -> Unit,
    onRemoveMedia: () -> Unit,
    hasMedia: Boolean,
    onClear: () -> Unit,
    onCopy: (String) -> Unit,
    onSaveHistory: () -> Unit,
    onExportTxt: () -> Unit,
    onExportSrt: () -> Unit,
    onExportVtt: () -> Unit,
    onExportLrc: () -> Unit,
    onExportMd: () -> Unit,
    onExportJson: () -> Unit,
    onFreeRam: () -> Unit,
    status: String,
    speedRtf: Double?,
    durationSec: Double,
    progress: Float,
    waveform: List<Float>,
    words: List<WordToken>,
    transcriptText: String,
    onUpdateText: (String) -> Unit,
    romanize: Boolean,
    onToggleRomanize: () -> Unit,
    srtChars: Int,
    onUpdateSrtChars: (Int) -> Unit,
    onUpdateThreads: (Int) -> Unit,
    onToggleTinypar: (Boolean) -> Unit,
    onApplyContext: (String, String, String, Float) -> Unit,
    historyItems: List<String>,
    onRestoreHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    // In-App Updater state
    releases: List<AppRelease>,
    checkingUpdates: Boolean,
    updateError: String?,
    downloadingTag: String?,
    downloadProgress: Float,
    onCheckUpdates: () -> Unit,
    onInstallRelease: (AppRelease) -> Unit,
    cachedApksCount: Int = 0,
    cachedApksBytes: Long = 0L,
    onCleanApks: () -> Unit = {},
    lastCrashLog: String? = null,
    onCopyCrashLog: () -> Unit = {},
    onClearCrashLog: () -> Unit = {},
) {
    val pal = if (isDark) DarkGlassPalette else LightGlassPalette
    var showSettings by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showCleanup by remember { mutableStateOf(false) }
    var showReplace by remember { mutableStateOf(false) }
    var viewingRelease by remember { mutableStateOf<AppRelease?>(null) }

    var viewMode by remember { mutableStateOf("paragraph") } // paragraph | segments | edit
    var findText by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var copyFormat by remember { mutableStateOf("plain") }

    var threads by remember { mutableStateOf(2f) }
    var tinypar by remember { mutableStateOf(true) }
    var srtCharsLocal by remember { mutableStateOf(srtChars.toFloat()) }
    var ctxTitle by remember { mutableStateOf("") }
    var ctxDesc by remember { mutableStateOf("") }
    var ctxCaption by remember { mutableStateOf("") }
    var ctxScore by remember { mutableStateOf(1.5f) }

    val shownText = if (romanize) ExportHelper.devanagariToRoman(transcriptText) else transcriptText

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(pal.bgTop, pal.bgBottom)))
    ) {
        // Silk Wireframe Wave Mesh Backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val lines = 16
            val c1 = if (isDark) Color(0x555EFCA0) else Color(0x44059669)
            val c2 = if (isDark) Color(0x4422D3EE) else Color(0x380284C7)
            for (i in 0 until lines) {
                val k = i.toFloat() / (lines - 1) - 0.5f
                val path = Path()
                for (s in 0..40) {
                    val u = s / 40f
                    val x = u * w
                    val cy = h * (0.65f - u * 0.42f) + sin(u * 5.0 + 0.4).toFloat() * h * 0.08f
                    val spread = sin(u * 3.8).toFloat() * h * 0.11f + cos(u * 2.1).toFloat() * h * 0.04f
                    val y = cy + k * spread * 1.8f
                    if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = if (i % 2 == 0) c1 else c2, style = Stroke(width = 1.6f))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Top Glass Header
            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(999.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("TinyASR Studio", color = pal.accentCyan, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Text("HI • EN • v${BuildConfig.VERSION_NAME}", color = pal.accentEmerald, fontSize = 10.5.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        GlassPill("📊", pal.accentCyan, pal, onClick = { showStats = true })
                        GlassPill("◷", pal.accentAmber, pal, onClick = { showHistory = true })
                        GlassPill(if (isDark) "☀" else "☾", pal.accentCyan, pal, onClick = onToggleTheme)
                        GlassPill("⚙", pal.accentViolet, pal, onClick = { showSettings = true })
                    }
                }
            }

            // Language Mode + Beam Pill
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("auto" to "Auto", "hi" to "हिन्दी+EN", "hi-Deva" to "देवनागरी", "en" to "English").forEach { (code, label) ->
                    val active = langMode == code
                    GlassPill(label, if (active) Color.White else pal.accentCyan, pal, active = active) { onSelectLang(code) }
                }
                GlassPill(if (beam <= 1) "⚡ B1" else "🎯 B4", pal.accentAmber, pal, onClick = onToggleBeam)
            }

            // Primary Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onToggleRecord,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (isRecording) pal.accentRose else pal.accentCyan),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) {
                    Text(if (isRecording) "■ Stop" else "● Record", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.5.sp)
                }
                GlassPill("Upload", pal.accentViolet, pal, onClick = onPickFile)
                if (hasMedia) {
                    GlassPill("↻", pal.accentCyan, pal, onClick = onRerun)
                    GlassPill("✕", pal.accentRose, pal, onClick = onRemoveMedia)
                }
                GlassPill("Clear", pal.accentRose, pal, onClick = onClear)
            }

            // Status & Waveform Card
            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(status, color = pal.accentEmerald, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (speedRtf != null && speedRtf > 0) {
                            Text("%.1f× RT".format(speedRtf), color = pal.accentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (progress in 0.01f..0.99f) {
                        Spacer(Modifier.height(5.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape))
                    }
                    Spacer(Modifier.height(5.dp))
                    Canvas(modifier = Modifier.fillMaxWidth().height(28.dp)) {
                        val n = waveform.size.coerceAtLeast(1)
                        val bw = size.width / n
                        waveform.forEachIndexed { idx, v ->
                            val bh = (v * size.height).coerceAtLeast(3f)
                            drawLine(
                                color = if (isRecording) pal.accentRose else pal.accentCyan,
                                start = Offset(idx * bw + bw / 2, (size.height - bh) / 2),
                                end = Offset(idx * bw + bw / 2, (size.height + bh) / 2),
                                strokeWidth = (bw * 0.56f).coerceAtLeast(2f),
                            )
                        }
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
                GlassPill("✨ Clean", pal.accentAmber, pal, active = showCleanup) { showCleanup = !showCleanup; showReplace = false }
                GlassPill("⇄ Find", pal.accentEmerald, pal, active = showReplace) { showReplace = !showReplace; showCleanup = false }
            }

            // Smart Cleanup inline bar
            if (showCleanup) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    GlassPill("No Fillers", pal.accentAmber, pal) { onUpdateText(ExportHelper.removeFillers(transcriptText)) }
                    GlassPill("Fix Spaces", pal.accentCyan, pal) { onUpdateText(ExportHelper.fixPunctuationSpacing(transcriptText)) }
                    GlassPill("। ↔ .", pal.accentViolet, pal) { onUpdateText(ExportHelper.swapDandaPeriod(transcriptText)) }
                }
            }

            // Find & Replace bar
            if (showReplace) {
                GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text("Find", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace", fontSize = 11.sp) }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassPill("Replace All", pal.accentEmerald, pal) {
                                if (findText.isNotEmpty()) onUpdateText(transcriptText.replace(findText, replaceText, ignoreCase = true))
                            }
                            GlassPill("Close", pal.accentRose, pal) { showReplace = false }
                        }
                    }
                }
            }

            // Main Transcript Stage
            GlassCard(pal, Modifier.weight(1f).fillMaxWidth(), RoundedCornerShape(22.dp)) {
                Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    when {
                        viewMode == "edit" -> {
                            OutlinedTextField(
                                value = transcriptText,
                                onValueChange = onUpdateText,
                                modifier = Modifier.fillMaxSize(),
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
                            val segs = ExportHelper.groupSegments(words, srtChars, romanize)
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                segs.forEach { seg ->
                                    GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(12.dp)) {
                                        Row(Modifier.fillMaxWidth().padding(9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("%02d:%02d".format((seg.start / 60).toInt(), (seg.start % 60).toInt()), color = pal.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            Text(seg.text, color = pal.textPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                            GlassPill("⧉", pal.accentEmerald, pal) { onCopy(seg.text) }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                Text(shownText, color = pal.textPrimary, fontSize = 16.5.sp, lineHeight = 26.sp)
                            }
                        }
                    }
                }
            }

            // Export Row
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                GlassPill("Copy", Color.White, pal, active = true) { onCopy(copyFormat) }
                GlassPill("★ Save", pal.accentAmber, pal, onClick = onSaveHistory)
                GlassPill(".TXT", pal.accentCyan, pal, onClick = onExportTxt)
                GlassPill(".SRT", pal.accentAmber, pal, onClick = onExportSrt)
                GlassPill(".VTT", pal.accentEmerald, pal, onClick = onExportVtt)
                GlassPill(".LRC", pal.accentRose, pal, onClick = onExportLrc)
                GlassPill(".MD", pal.accentViolet, pal, onClick = onExportMd)
                GlassPill(".JSON", pal.accentCyan, pal, onClick = onExportJson)
            }
        }

        // Settings Dialog (Includes In-App Updater: Latest & All Older Versions!)
        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                containerColor = if (isDark) Color(0xF2080E1C) else Color(0xF8FFFFFF),
                title = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("⚙ Settings & Updates", color = pal.accentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Text("v${BuildConfig.VERSION_NAME}", color = pal.accentEmerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    ) {
                        // ---- APP UPDATES & ALL OLDER VERSIONS ----
                        Text("APP UPDATES & ALL VERSIONS", color = pal.accentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Installed: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                    color = pal.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                                )
                                Text("Repo: ${AppUpdater.REPO}", color = pal.textSecondary, fontSize = 11.sp)
                                GlassPill("📄 What's New in v${BuildConfig.VERSION_NAME}", pal.accentCyan, pal) {
                                    viewingRelease = releases.firstOrNull {
                                        it.tag.removePrefix("v") == BuildConfig.VERSION_NAME
                                    } ?: AppRelease(
                                        tag = "v${BuildConfig.VERSION_NAME}",
                                        name = "TinyASR Studio v${BuildConfig.VERSION_NAME}",
                                        publishedAt = "Installed",
                                        notes = "• Offline Hindi (hi, hi-Deva) & English (en) TinyASR INT4 + Silero VAD + tinylid + tinypar\n" +
                                                "• Liquid Glass UI (Dark Black & Light White modes) + Silk Wave backdrop\n" +
                                                "• Live Record / Upload / Re-run / Remove / Waveform timeline\n" +
                                                "• Paragraph / Segments (copy per line) / Edit views + Search & Replace\n" +
                                                "• Devanagari ↔ Roman Hinglish converter (अ↔A) + Smart Cleanup (No Fillers / Fix Spaces / ।↔.)\n" +
                                                "• Transcript Insights (WPM, chars, HI/EN mix, top words) + Saved History\n" +
                                                "• Context Biasing + CPU Threads + tinypar toggle + Free RAM\n" +
                                                "• Exports: Copy, .TXT, .SRT, .VTT, .LRC, .MD, .JSON\n" +
                                                "• In-App Updater (Latest & All Older Versions) + Clean Downloaded APKs\n" +
                                                "• Consistent signing keystore for conflict-free updates\n" +
                                                "• MIC fallback, MediaCodec guards, 8× lower live RAM & Crash Log Viewer",
                                        apkUrl = "",
                                        apkName = "",
                                        apkSizeBytes = 0L,
                                        isLatest = false,
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        "Cached: $cachedApksCount APK (${AppUpdater.formatMb(cachedApksBytes)})",
                                        color = pal.textSecondary,
                                        fontSize = 11.sp,
                                    )
                                    GlassPill("🗑 Clean APKs", pal.accentRose, pal, onClick = onCleanApks)
                                }
                                Button(
                                    onClick = onCheckUpdates,
                                    enabled = !checkingUpdates && downloadingTag == null,
                                    shape = RoundedCornerShape(999.dp),
                                    modifier = Modifier.fillMaxWidth().height(38.dp),
                                ) {
                                    Text(if (checkingUpdates) "Checking GitHub Releases…" else "↻ Check Latest & Older Versions", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                if (updateError != null) {
                                    Text("Error: $updateError", color = pal.accentRose, fontSize = 11.sp)
                                }

                                if (releases.isNotEmpty()) {
                                    val latest = releases.first()
                                    val hasNewer = AppUpdater.isNewerTag(latest.tag, BuildConfig.VERSION_NAME)
                                    HorizontalDivider(color = pal.glassBorder)
                                    Text(
                                        if (hasNewer) "🆕 Latest Update Available: ${latest.tag}" else "✅ Latest Version: ${latest.tag}",
                                        color = if (hasNewer) pal.accentEmerald else pal.accentCyan,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "${latest.publishedAt} · ${AppUpdater.formatMb(latest.apkSizeBytes)}",
                                        color = pal.textSecondary,
                                        fontSize = 11.sp,
                                    )
                                    Text(latest.notes.take(120) + if (latest.notes.length > 120) "…" else "", color = pal.textSecondary, fontSize = 11.sp, lineHeight = 15.sp)

                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                        GlassPill("📄 Changes", pal.accentCyan, pal) { viewingRelease = latest }
                                        if (downloadingTag == latest.tag) {
                                            Text("Downloading ${(downloadProgress * 100).toInt()}%", color = pal.accentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterVertically))
                                        } else {
                                            GlassPill(if (hasNewer) "⬇ Update" else "↻ Re-install", pal.accentEmerald, pal) {
                                                onInstallRelease(latest)
                                            }
                                        }
                                    }
                                    if (downloadingTag == latest.tag) {
                                        LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
                                    }

                                    // All Older Versions List (click to read changes OR download/install!)
                                    val older = releases.drop(1)
                                    if (older.isNotEmpty()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text("OLDER VERSIONS (${older.size}) — Tap to read changes", color = pal.accentViolet, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                        older.forEach { rel ->
                                            GlassCard(pal, Modifier.fillMaxWidth().clickable { viewingRelease = rel }, RoundedCornerShape(10.dp)) {
                                                Row(
                                                    Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text("${rel.tag}  📄", color = pal.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                                        Text("${rel.publishedAt} · ${AppUpdater.formatMb(rel.apkSizeBytes)}", color = pal.textSecondary, fontSize = 10.5.sp)
                                                    }
                                                    if (downloadingTag == rel.tag) {
                                                        Text("${(downloadProgress * 100).toInt()}%", color = pal.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                    } else {
                                                        GlassPill("⬇ Install", pal.accentCyan, pal) { onInstallRelease(rel) }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = pal.glassBorder)
                        Text("ENGINE & SUBTITLES", color = pal.accentCyan, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        Text("CPU Threads: ${threads.toInt()}", color = pal.textPrimary, fontSize = 12.5.sp)
                        Slider(value = threads, onValueChange = { threads = it; onUpdateThreads(it.toInt()) }, valueRange = 1f..4f, steps = 2)
                        Text("SRT Max Chars: ${srtCharsLocal.toInt()}", color = pal.textPrimary, fontSize = 12.5.sp)
                        Slider(value = srtCharsLocal, onValueChange = { srtCharsLocal = it; onUpdateSrtChars(it.toInt()) }, valueRange = 24f..80f)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Paragraph Splitting (tinypar)", color = pal.textPrimary, fontSize = 12.5.sp)
                            Switch(checked = tinypar, onCheckedChange = { tinypar = it; onToggleTinypar(it) })
                        }

                        HorizontalDivider(color = pal.glassBorder)
                        Text("CONTEXT BIASING", color = pal.accentEmerald, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                        OutlinedTextField(value = ctxTitle, onValueChange = { ctxTitle = it }, label = { Text("Title / Speaker") }, singleLine = true)
                        OutlinedTextField(value = ctxDesc, onValueChange = { ctxDesc = it }, label = { Text("Keywords / Names") })
                        OutlinedTextField(value = ctxCaption, onValueChange = { ctxCaption = it }, label = { Text("Caption Note") }, singleLine = true)
                        Text("Bias Score: %.1f".format(ctxScore), color = pal.textPrimary, fontSize = 12.5.sp)
                        Slider(value = ctxScore, onValueChange = { ctxScore = it }, valueRange = 0f..4f)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onApplyContext(ctxTitle, ctxDesc, ctxCaption, ctxScore) }) { Text("Apply Bias") }
                            TextButton(onClick = { onFreeRam() }) { Text("Free RAM", color = pal.accentRose) }
                        }

                        if (!lastCrashLog.isNullOrBlank()) {
                            HorizontalDivider(color = pal.glassBorder)
                            Text("CRASH DIAGNOSTICS", color = pal.accentRose, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                            GlassCard(pal, Modifier.fillMaxWidth(), RoundedCornerShape(10.dp)) {
                                Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(lastCrashLog.take(360), color = pal.textSecondary, fontSize = 10.sp, lineHeight = 13.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GlassPill("Copy Log", pal.accentCyan, pal, onClick = onCopyCrashLog)
                                        GlassPill("Clear", pal.accentRose, pal, onClick = onClearCrashLog)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Close") } },
            )
        }

        // Release Changelog Reader Dialog (Click any version to see full changes!)
        viewingRelease?.let { rel ->
            AlertDialog(
                onDismissRequest = { viewingRelease = null },
                containerColor = if (isDark) Color(0xF5080E1C) else Color(0xFAFFFFFF),
                title = {
                    Column {
                        Text("📄 What's New — ${rel.tag}", color = pal.accentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 16.5.sp)
                        Text(
                            if (rel.apkSizeBytes > 0) "${rel.publishedAt} · ${AppUpdater.formatMb(rel.apkSizeBytes)}" else rel.publishedAt,
                            color = pal.accentEmerald,
                            fontSize = 11.5.sp,
                        )
                    }
                },
                text = {
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(rel.notes.ifBlank { "No changelog provided for this version." }, color = pal.textPrimary, fontSize = 13.sp, lineHeight = 20.sp)
                    }
                },
                confirmButton = {
                    if (rel.apkUrl.isNotBlank()) {
                        TextButton(onClick = { onInstallRelease(rel); viewingRelease = null }) {
                            Text("⬇ Download & Install", color = pal.accentEmerald, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        TextButton(onClick = { viewingRelease = null }) { Text("Close") }
                    }
                },
                dismissButton = {
                    if (rel.apkUrl.isNotBlank()) {
                        TextButton(onClick = { viewingRelease = null }) { Text("Close") }
                    }
                },
            )
        }

        // Insights / Stats Dialog
        if (showStats) {
            val st = ExportHelper.computeStats(transcriptText, durationSec)
            AlertDialog(
                onDismissRequest = { showStats = false },
                containerColor = if (isDark) Color(0xF2080E1C) else Color(0xF8FFFFFF),
                title = { Text("📊 Transcript Insights", color = pal.accentCyan, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Words: ${st.words}  ·  Chars: ${st.chars} (${st.charsNoSpace} no space)", color = pal.textPrimary, fontSize = 13.sp)
                        Text("Speed: ${st.wpm} WPM  ·  Sentences: ${st.sentences}  ·  ~${st.readMin} min read", color = pal.accentEmerald, fontSize = 13.sp)
                        Text("Script Mix: Hindi ${st.hiPct}% / English ${st.enPct}%", color = pal.accentAmber, fontSize = 13.sp)
                        if (st.topWords.isNotEmpty()) {
                            Text("Top Words: " + st.topWords.joinToString(", ") { "${it.first} ×${it.second}" }, color = pal.accentViolet, fontSize = 12.5.sp)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showStats = false }) { Text("Close") } },
            )
        }

        // History Dialog
        if (showHistory) {
            AlertDialog(
                onDismissRequest = { showHistory = false },
                containerColor = if (isDark) Color(0xF2080E1C) else Color(0xF8FFFFFF),
                title = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("◷ Saved History", color = pal.accentAmber, fontWeight = FontWeight.Bold)
                        TextButton(onClick = onClearHistory) { Text("Clear", color = pal.accentRose) }
                    }
                },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (historyItems.isEmpty()) Text("No saved transcripts yet.", color = pal.textSecondary, fontSize = 13.sp)
                        historyItems.forEach { item ->
                            GlassCard(pal, Modifier.fillMaxWidth().clickable { onRestoreHistory(item); showHistory = false }, RoundedCornerShape(12.dp)) {
                                Text(item.take(140), color = pal.textPrimary, fontSize = 12.5.sp, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Close") } },
            )
        }
    }
}

@Composable
private fun GlassCard(pal: GlassPalette, modifier: Modifier, shape: RoundedCornerShape, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(pal.glassFill)
            .border(1.2.dp, pal.glassBorder, shape),
    ) { content() }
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
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = tint, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}
