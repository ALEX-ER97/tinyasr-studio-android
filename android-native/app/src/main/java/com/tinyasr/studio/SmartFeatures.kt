package com.tinyasr.studio

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.sin

data class SmartBenchmarkResult(
    val ms: Long,
    val cores: Int,
    val ramGb: Double,
    val threads: Int,
    val beam: Int,
    val lowCpu: Boolean,
    val tier: String,
)

/**
 * Isolated SMART Features module — ZERO changes to TinyASR native Rust/C++/JNI core!
 * Every feature is gated behind its own ON/OFF toggle in StudioPrefs.
 */
object SmartFeatures {

    // #1 Smart Auto-Detect Mode (universal micro benchmark for ANY Android device)
    suspend fun runBenchmark(context: Context): SmartBenchmarkResult = withContext(Dispatchers.Default) {
        val t0 = System.nanoTime()
        var acc = 0.5
        for (i in 1..2_000_000) acc += sin(i * 0.001) * 0.5
        val ms = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
        if (acc < -1e12) acc = 0.0 // prevent DCE
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val mi = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
        val ramGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0)

        val (threads, beam, lowCpu, tier) = when {
            ms < 85 && cores >= 8 && ramGb >= 6.5 -> listOf(cores.coerceAtMost(6), 4, false, "Flagship / Fast")
            ms < 180 && cores >= 6 && ramGb >= 4.5 -> listOf((cores / 2).coerceIn(3, 4), 2, false, "Balanced / Mid-Range")
            else -> listOf((cores / 2).coerceIn(2, 3).coerceAtMost(cores), 1, true, "Lite / Power-Saver")
        }
        SmartBenchmarkResult(ms, cores, ramGb, threads as Int, beam as Int, lowCpu as Boolean, tier as String)
    }

    // #2 Smart Voice Commands (Hands-Free Dictation)
    fun applyVoiceCommands(text: String): String {
        if (text.isBlank()) return text
        var out = text
            .replace(Regex("""\s*(नया पैराग्राफ|new paragraph)\s*""", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("""\s*(नई लाइन|new line)\s*""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""\s*पूर्ण विराम\s*"""), "। ")
            .replace(Regex("""\s*full stop\s*""", RegexOption.IGNORE_CASE), ". ")
            .replace(Regex("""\s*(कॉमा|comma)\s*""", RegexOption.IGNORE_CASE), ", ")
            .replace(Regex("""\s*(प्रश्न चिह्न|question mark)\s*""", RegexOption.IGNORE_CASE), "? ")
        out = out.replace(Regex("""[^.!?।\n]*[.!?।]?\s*(अंडू|undo last)\s*""", RegexOption.IGNORE_CASE), "")
        return out.replace(Regex("""[ \t]{2,}"""), " ").trim()
    }

    // #3 Smart Auto-Summary & Key Points Extractor (100% offline!)
    fun extractSummary(text: String): String {
        val clean = text.trim()
        if (clean.isBlank()) return "(Empty transcript)"
        val sents = clean.split(Regex("""(?<=[.!?।])\s+|\n+""")).map { it.trim() }.filter { it.length > 8 }
        if (sents.isEmpty()) return clean
        val stop = setOf("the","is","and","to","of","a","in","that","it","for","के","का","की","है","हैं","में","से","को","पर","और","यह","वह","एक","तो","भी","नहीं","था","थे","थी","कर","हो","रहा","रही")
        val freq = mutableMapOf<String, Int>()
        for (w in clean.lowercase().split(Regex("""\s+"""))) {
            val k = w.trim('.', ',', '!', '?', '।', ';', ':', '"', '\'')
            if (k.length < 3 || k in stop) continue
            freq[k] = (freq[k] ?: 0) + 1
        }
        val bullets = sents.mapIndexed { idx, s ->
            var sc = if (idx == 0) 1.5 else 0.0
            for (w in s.lowercase().split(Regex("""\s+"""))) {
                sc += (freq[w.trim('.', ',', '!', '?', '।', ';', ':', '"', '\'')] ?: 0)
            }
            if (s.any { it.isDigit() }) sc += 2.0
            Triple(idx, s, sc)
        }.sortedByDescending { it.third }.take(5).sortedBy { it.first }.map { it.second }

        val actionRe = Regex("""(करना|करेंगे|भेज|देख|call|send|check|need|must|tomorrow|कल|आज|please|inform|submit|बताना)""", RegexOption.IGNORE_CASE)
        val actions = sents.filter { actionRe.containsMatchIn(it) }.take(5)
        val numbers = Regex("""\b\d+(?:[:.,/-]\d+)*%?\b""").findAll(clean).map { it.value }.distinct().take(12).toList()

        return buildString {
            appendLine("📌 Summary (Top Key Points):")
            bullets.forEach { appendLine("• $it") }
            if (actions.isNotEmpty()) {
                appendLine("\n✅ Action Items:")
                actions.forEach { appendLine("- $it") }
            }
            if (numbers.isNotEmpty()) {
                append("\n🔢 Numbers / Times: ${numbers.joinToString(", ")}")
            }
        }.trim()
    }

    // #5 Smart Auto-Naming (Transcript -> clean export filename)
    fun suggestFilename(text: String, ext: String): String {
        val stop = setOf("the","is","and","to","of","a","in","that","it","क्या","कर","रहा","है","हैं","मैं","तू","तो","नहीं","हाँ","के","का","की","से","में","को","पर","और","यह","वह","एक")
        val stem = text.trim().split(Regex("""\s+"""))
            .map { it.replace(Regex("""[.,!?।;:"'()<>\\/|?*]+"""), "").trim() }
            .filter { it.length >= 2 && it.lowercase() !in stop }
            .take(4)
            .joinToString("_")
            .take(40)
            .ifBlank { "TinyASR_Note" }
        return "$stem.$ext"
    }

    // #6 Smart Numbers, Times & URL Formatter
    fun formatNumbersUrls(text: String): String {
        if (text.isBlank()) return text
        val rules = listOf(
            Regex("""पचहत्तर\s*(परसेंट|प्रतिशत|%)""") to "75%",
            Regex("""पचास\s*(परसेंट|प्रतिशत|%)""") to "50%",
            Regex("""सत्तर\s*(परसेंट|प्रतिशत|%)""") to "70%",
            Regex("""सौ\s*(परसेंट|प्रतिशत|%)""") to "100%",
            Regex("""साढ़े\s*एक\s*बजे""") to "1:30",
            Regex("""साढ़े\s*दो\s*बजे""") to "2:30",
            Regex("""साढ़े\s*तीन\s*बजे""") to "3:30",
            Regex("""साढ़े\s*चार\s*बजे""") to "4:30",
            Regex("""साढ़े\s*(पाँच|पांच)\s*बजे""") to "5:30",
            Regex("""साढ़े\s*छह\s*बजे""") to "6:30",
            Regex("""साढ़े\s*सात\s*बजे""") to "7:30",
            Regex("""साढ़े\s*आठ\s*बजे""") to "8:30",
            Regex("""साढ़े\s*नौ\s*बजे""") to "9:30",
            Regex("""साढ़े\s*दस\s*बजे""") to "10:30",
            Regex("""डेढ़""") to "1.5",
            Regex("""ढाई""") to "2.5",
            Regex("""(\d+)\s*(परसेंट|प्रतिशत|percent)""", RegexOption.IGNORE_CASE) to "$1%",
            Regex("""\s+डॉट\s+कॉम(?=$|[\s.,!?।;:"'()\[\]{}<>])""") to ".com",
            Regex("""\s+dot\s+com\b""", RegexOption.IGNORE_CASE) to ".com",
            Regex("""\s+डॉट\s+इन(?=$|[\s.,!?।;:"'()\[\]{}<>])""") to ".in",
            Regex("""\s+dot\s+in\b""", RegexOption.IGNORE_CASE) to ".in",
            Regex("""\s+डॉट\s+ओआरजी(?=$|[\s.,!?।;:"'()\[\]{}<>])""") to ".org",
            Regex("""व्हाट्सएप""") to "WhatsApp",
            Regex("""इंस्टाग्राम""") to "Instagram",
            Regex("""यूट्यूब""") to "YouTube",
        )
        var out = text
        for ((re, rep) in rules) out = out.replace(re, rep)
        return out
    }

    // #7 Smart Bilingual Dual-Line .SRT (Devanagari + Roman Hinglish)
    fun toBilingualSrt(words: List<WordToken>, maxChars: Int = 42): String {
        val segs = ExportHelper.groupSegments(words, maxChars, romanize = false)
        fun fmt(sec: Double): String {
            val ms = (sec.coerceAtLeast(0.0) * 1000.0).toLong()
            val h = ms / 3_600_000; val m = (ms % 3_600_000) / 60_000; val s = (ms % 60_000) / 1000; val r = ms % 1000
            return "%02d:%02d:%02d,%03d".format(h, m, s, r)
        }
        return segs.mapIndexed { i, seg ->
            val l1 = seg.text
            val l2 = ExportHelper.devanagariToRoman(l1)
            val body = if (l1 == l2) l1 else "$l1\n$l2"
            "${i + 1}\n${fmt(seg.start)} --> ${fmt(seg.end)}\n$body\n"
        }.joinToString("\n")
    }

    // #10 Local Wi-Fi Sync (Phone -> PC server.py --lan)
    suspend fun sendToPcWifi(pcBaseUrl: String, title: String, lang: String, text: String): String = withContext(Dispatchers.IO) {
        val cleanBase = pcBaseUrl.trim().trimEnd('/')
        require(cleanBase.startsWith("http://") || cleanBase.startsWith("https://")) { "Enter URL like http://192.168.1.5:8765" }
        val conn = (URL("$cleanBase/api/sync-inbox").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connectTimeout = 5000
            readTimeout = 8000
            doOutput = true
        }
        try {
            val body = JSONObject().put("title", title).put("lang", lang).put("text", text).toString().toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("PC returned HTTP $code (is server.py running with --lan?)")
            "Sent to PC Wi-Fi Inbox!"
        } finally {
            conn.disconnect()
        }
    }

    // #11 Smart Chapter Generator (YouTube Timestamps)
    fun generateChapters(words: List<WordToken>): String {
        val clean = words.filter { it.text != "\n" && it.text != "\n\n" }
        if (clean.isEmpty()) return "00:00 Intro"
        val stop = setOf("the","is","and","to","of","a","in","that","it","for","क्या","कर","रहा","है","हैं","में","से","को","पर","और","यह","वह","एक","तो","भी","नहीं","था","थे","थी","हो")
        val chapters = mutableListOf<String>()
        val bucket = mutableListOf<WordToken>()
        var startSec = clean.first().start
        var lastEnd = startSec
        fun flush() {
            if (bucket.isEmpty()) return
            val freq = mutableMapOf<String, Int>()
            for (w in bucket) {
                val k = w.text.lowercase().trim('.', ',', '!', '?', '।', ';', ':', '"', '\'')
                if (k.length < 3 || k in stop) continue
                freq[k] = (freq[k] ?: 0) + 1
            }
            val label = if (chapters.isEmpty()) "Intro" else freq.entries.sortedByDescending { it.value }.take(3).joinToString(" ") { it.key }.ifBlank { "Topic" }
            val mm = (startSec / 60).toInt(); val ss = (startSec % 60).toInt()
            chapters.add("%02d:%02d %s".format(mm, ss, label.replaceFirstChar { it.uppercase() }))
            bucket.clear()
        }
        for (w in clean) {
            val gap = w.start - lastEnd
            if (bucket.size >= 25 && (gap >= 1.8 || (w.start - startSec) >= 55.0)) {
                flush(); startSec = w.start
            }
            bucket.add(w); lastEnd = if (w.end > w.start) w.end else w.start
        }
        flush()
        return chapters.joinToString("\n")
    }

    // #12 Smart Speaker Turns / Dialogue Formatter (Heuristic)
    fun formatSpeakerTurns(words: List<WordToken>): String {
        val clean = words.filter { it.text != "\n" && it.text != "\n\n" }
        if (clean.isEmpty()) return ""
        var spk = "A"; var lastEnd = clean.first().start
        val lines = mutableListOf<String>(); val cur = mutableListOf<String>()
        fun flush() {
            if (cur.isEmpty()) return
            lines.add("Speaker $spk: " + cur.joinToString(" ").replace(Regex("""\s+([.,!?।])"""), "$1"))
            cur.clear(); spk = if (spk == "A") "B" else "A"
        }
        for (w in clean) {
            if (cur.size >= 3 && (w.start - lastEnd) >= 1.2) flush()
            cur.add(w.text)
            if ((w.text.endsWith("?") || w.text.endsWith("？")) && cur.size >= 3) flush()
            lastEnd = if (w.end > w.start) w.end else w.start
        }
        flush()
        return lines.joinToString("\n\n")
    }

    // #13 Smart SEO Tags / Hashtags Generator
    fun generateHashtags(text: String): String {
        val stop = setOf("the","is","and","to","of","a","in","that","it","for","with","this","have","from","not","are","was","you","के","का","की","है","हैं","में","से","को","पर","और","यह","वह","एक","तो","भी","नहीं","था","थे","थी","कर","हो","रहा","रही","क्या","मैं","तुम","आप","हम")
        val freq = mutableMapOf<String, Int>()
        for (w in text.split(Regex("""\s+"""))) {
            val k = w.replace(Regex("""[.,!?।;:"'()<>\\/|?*]+"""), "").trim()
            if (k.length < 3 || k.lowercase() in stop || k.all { it.isDigit() }) continue
            freq[k] = (freq[k] ?: 0) + 1
        }
        val tags = freq.entries.sortedByDescending { it.value }.take(12).map { "#${it.key}" }
        return if (tags.isNotEmpty()) tags.joinToString(" ") else "#TinyASR #Hindi #English"
    }

    // #15 Smart PII / Privacy Redactor
    fun redactPII(text: String): String = text
        .replace(Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")) { m ->
            val parts = m.value.split("@")
            "${parts[0].first()}***@${parts.getOrElse(1) { "" }}"
        }
        .replace(Regex("""\b(\+?91[-\s]?)?([6-9]\d)\d{6}(\d{2})\b"""), "$1$2XXXXXX$3")
        .replace(Regex("""\b\d{4}[-\s]?\d{4}[-\s]?\d{4}\b"""), "XXXX-XXXX-XXXX")
        .replace(Regex("""\b(?:otp|pin|code|password)\s*[:=-]?\s*\d{4,6}\b""", RegexOption.IGNORE_CASE), "[REDACTED]")

    // #16 Smart Profanity / Abuse Masking (YouTube-Safe Mode)
    private val DEFAULT_BANNED = listOf("fuck","shit","bitch","asshole","bastard","chutiya","madarchod","bhenchod","bc","mc","gandu","harami","saala","kamina")
    fun maskProfanity(text: String, customCsv: String = "", mask: String = "***"): String {
        val all = (DEFAULT_BANNED + customCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }).distinct()
        var out = text
        for (w in all) {
            out = out.replace(Regex("""(?<![\p{L}\p{N}_])${Regex.escape(w)}(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE), mask)
        }
        return out
    }

    // #17 Smart Script Ratio & Language Heatmap ("hi" | "en" | "mix")
    fun computeScriptHeatmap(text: String, bins: Int = 18): List<String> {
        val clean = text.trim()
        if (clean.length < 10) return emptyList()
        val step = (clean.length / bins).coerceAtLeast(1)
        val out = mutableListOf<String>()
        var i = 0
        while (i < clean.length) {
            val s = clean.substring(i, (i + step).coerceAtMost(clean.length))
            var hi = 0; var en = 0
            for (ch in s) {
                if (ch in '\u0900'..'\u097F') hi++
                else if (ch in 'A'..'Z' || ch in 'a'..'z') en++
            }
            val tot = hi + en
            out.add(when {
                tot == 0 -> "idle"
                hi.toFloat() / tot > 0.7f -> "hi"
                en.toFloat() / tot > 0.7f -> "en"
                else -> "mix"
            })
            i += step
        }
        return out
    }

    // #19 Smart Quote Poster Card (.PNG via Android Canvas — 100% offline!)
    fun renderQuoteCardPng(quoteText: String, outFile: File): File {
        val size = 1080
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(Color.parseColor("#020617"), Color.parseColor("#052E2B"), Color.parseColor("#1E1033")),
                null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(24, 255, 255, 255) }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.argb(75, 255, 255, 255)
        }
        val rect = RectF(86f, 130f, size - 86f, size - 130f)
        canvas.drawRoundRect(rect, 44f, 44f, cardFill)
        canvas.drawRoundRect(rect, 44f, 44f, cardStroke)

        val qPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8"); textSize = 86f; typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("“", 136f, 250f, qPaint)

        val txt = quoteText.trim().take(320).ifBlank { "TinyASR Studio" }
        val maxBodyWidth = size - 290
        val maxBodyHeight = 560 // keeps safe gap above footer at y = size - 175
        var bodySize = 44f
        var bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC"); textSize = bodySize
        }
        var layout = StaticLayout.Builder.obtain(txt, 0, txt.length, bodyPaint, maxBodyWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(8f, 1.25f)
            .build()
        while (layout.height > maxBodyHeight && bodySize > 24f) {
            bodySize -= 4f
            bodyPaint.textSize = bodySize
            layout = StaticLayout.Builder.obtain(txt, 0, txt.length, bodyPaint, maxBodyWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1.22f)
                .build()
        }
        if (layout.height > maxBodyHeight) {
            val maxLines = (maxBodyHeight / (bodySize * 1.35f)).toInt().coerceAtLeast(3)
            layout = StaticLayout.Builder.obtain(txt, 0, txt.length, bodyPaint, maxBodyWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1.22f)
                .setMaxLines(maxLines)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
        }
        canvas.save()
        canvas.translate(145f, 290f)
        layout.draw(canvas)
        canvas.restore()

        val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#34D399"); textSize = 28f; typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("TinyASR Studio • Offline HI / EN", 145f, size - 175f, footPaint)

        outFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bmp.recycle()
        return outFile
    }
}
