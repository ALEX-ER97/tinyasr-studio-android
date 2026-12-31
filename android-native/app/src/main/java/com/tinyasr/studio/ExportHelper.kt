package com.tinyasr.studio

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class SegmentItem(val start: Double, val end: Double, val text: String)

data class TranscriptStats(
    val words: Int,
    val chars: Int,
    val charsNoSpace: Int,
    val sentences: Int,
    val wpm: Int,
    val readMin: Int,
    val hiPct: Int,
    val enPct: Int,
    val topWords: List<Pair<String, Int>>,
)

object ExportHelper {
    private val VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e",
    )
    private val MATRAS = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ं' to "n", 'ँ' to "n",
        'ः' to "h", 'ॉ' to "o", 'ॅ' to "e",
    )
    private val CONS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
        'ष' to "sh", 'स' to "s", 'ह' to "h", 'ळ' to "l",
    )

    fun devanagariToRoman(input: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            val next = input.getOrNull(i + 1) ?: '\u0000'
            val c = CONS[ch]
            when {
                c != null -> {
                    when {
                        next == '्' -> { sb.append(c); i++ }
                        MATRAS.containsKey(next) -> { sb.append(c).append(MATRAS[next]); i++ }
                        next != '\u0000' && (CONS.containsKey(next) || next == 'ं' || next == 'ँ') -> sb.append(c).append('a')
                        else -> sb.append(c)
                    }
                }
                VOWELS.containsKey(ch) -> sb.append(VOWELS[ch])
                MATRAS.containsKey(ch) -> sb.append(MATRAS[ch])
                ch == '।' || ch == '॥' -> sb.append('.')
                ch == '्' || ch == '़' -> Unit
                else -> sb.append(ch)
            }
            i++
        }
        return sb.toString()
    }

    fun wordsToText(words: List<WordToken>, romanize: Boolean = false): String {
        val sb = StringBuilder()
        words.forEachIndexed { i, w ->
            if (w.text == "\n" || w.text == "\n\n") sb.append(w.text)
            else {
                if (i > 0 && !w.join && sb.isNotEmpty() && !sb.endsWith("\n")) sb.append(' ')
                sb.append(w.text)
            }
        }
        val res = sb.toString().trim()
        return if (romanize) devanagariToRoman(res) else res
    }

    private fun fmtTime(sec: Double, sep: Char): String {
        val ms = (sec.coerceAtLeast(0.0) * 1000.0).roundToLong()
        val h = ms / 3_600_000
        val m = (ms % 3_600_000) / 60_000
        val s = (ms % 60_000) / 1000
        val r = ms % 1000
        return "%02d:%02d:%02d%c%03d".format(h, m, s, sep, r)
    }

    fun groupSegments(words: List<WordToken>, maxChars: Int = 42, romanize: Boolean = false): List<SegmentItem> {
        val segs = mutableListOf<SegmentItem>()
        val cur = mutableListOf<WordToken>()
        var len = 0
        fun flush() {
            if (cur.isNotEmpty()) {
                segs.add(SegmentItem(cur.first().start, cur.last().end, wordsToText(cur, romanize)))
                cur.clear(); len = 0
            }
        }
        for (w in words) {
            if (w.text == "\n" || w.text == "\n\n") { flush(); continue }
            if (cur.isNotEmpty() && len + w.text.length + 1 > maxChars) flush()
            cur.add(w); len += w.text.length + 1
            if (w.text.endsWith(".") || w.text.endsWith("।") || w.text.endsWith("?") || w.text.endsWith("!")) flush()
        }
        flush()
        return segs
    }

    fun toTimedText(words: List<WordToken>, maxChars: Int = 42, romanize: Boolean = false): String =
        groupSegments(words, maxChars, romanize).joinToString("\n") {
            "[${fmtTime(it.start, '.').substring(3, 11)}] ${it.text}"
        }

    fun toSrt(words: List<WordToken>, maxChars: Int = 42, romanize: Boolean = false): String =
        groupSegments(words, maxChars, romanize).mapIndexed { i, seg ->
            "${i + 1}\n${fmtTime(seg.start, ',')} --> ${fmtTime(seg.end, ',')}\n${seg.text}\n"
        }.joinToString("\n")

    fun toVtt(words: List<WordToken>, maxChars: Int = 42, romanize: Boolean = false): String =
        "WEBVTT\n\n" + groupSegments(words, maxChars, romanize).joinToString("\n") { seg ->
            "${fmtTime(seg.start, '.')} --> ${fmtTime(seg.end, '.')}\n${seg.text}\n"
        }

    fun toLrc(words: List<WordToken>, maxChars: Int = 42, romanize: Boolean = false): String =
        groupSegments(words, maxChars, romanize).joinToString("\n") { seg ->
            val mm = (seg.start / 60).toInt()
            val ss = (seg.start % 60).toInt()
            val cc = ((seg.start * 100) % 100).toInt()
            "[%02d:%02d.%02d] %s".format(mm, ss, cc, seg.text)
        }

    fun toMarkdown(
        words: List<WordToken>,
        lang: String,
        maxChars: Int = 42,
        romanize: Boolean = false,
        bookmarks: List<BookmarkItem> = emptyList(),
    ): String {
        val base = "# TinyASR Studio Transcript\n- **Language:** $lang\n\n---\n\n" +
            groupSegments(words, maxChars, romanize).joinToString("\n") {
                "- `${fmtTime(it.start, '.').substring(3, 8)}` ${it.text}"
            }
        if (bookmarks.isEmpty()) return base
        val hl = bookmarks.joinToString("\n") {
            "- ★ `${fmtTime(it.timeSec, '.').substring(3, 8)}` ${it.note}"
        }
        return "$base\n\n---\n\n## Highlights & Bookmarks\n\n$hl"
    }

    fun toJson(words: List<WordToken>, lang: String, durationSec: Double, speedRtf: Double?, romanize: Boolean = false): String {
        val root = JSONObject()
        root.put("engine", "TinyASR Studio Native Android")
        root.put("lang", lang)
        root.put("durationSec", durationSec)
        if (speedRtf != null) root.put("speedRTF", speedRtf)
        root.put("text", wordsToText(words, romanize))
        val arr = JSONArray()
        for (w in words) {
            arr.put(JSONObject().put("text", if (romanize) devanagariToRoman(w.text) else w.text).put("start", w.start).put("end", w.end))
        }
        root.put("words", arr)
        return root.toString(2)
    }

    fun removeFillers(text: String): String =
        text.replace(
            Regex("""(?<![\p{L}\p{N}_])(?:um+|uh+|erm?|ah+|तो\s+मतलब|अच्छा\s+जी|मतलब)(?![\p{L}\p{N}_])[,.]?""", RegexOption.IGNORE_CASE),
            " ",
        )
            .replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\s+([.,!?।])"""), "$1")
            .trim()

    fun fixPunctuationSpacing(text: String): String =
        text.replace(Regex("""[ \t]{2,}"""), " ")
            .replace(Regex("""\s+([.,!?।;:])"""), "$1")
            .replace(Regex("""([.,!?।])([A-Za-z\u0900-\u097F])"""), "$1 $2")
            .trim()

    fun swapDandaPeriod(text: String): String =
        if (text.contains('।')) text.replace('।', '.') else text.replace(Regex("""\.(\s|$)"""), "।$1")

    fun autoCapitalize(text: String): String =
        Regex("""(^\s*[a-z])|([.!?]\s+[a-z])""").replace(text) { it.value.uppercase() }

    fun removeCustomWords(text: String, csv: String): String {
        var out = text
        csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { w ->
            out = out.replace(Regex("""(?<![\p{L}\p{N}_])${Regex.escape(w)}(?![\p{L}\p{N}_])""", RegexOption.IGNORE_CASE), "")
        }
        return out.replace(Regex("""[ \t]{2,}"""), " ").trim()
    }

    fun romanToDevanagariBasic(input: String): String {
        val s = input.lowercase()
        val pairs = listOf(
            "shri" to "श्री", "chh" to "छ", "ksh" to "क्ष", "gya" to "ज्ञ", "kh" to "ख", "gh" to "घ",
            "ch" to "च", "jh" to "झ", "th" to "थ", "dh" to "ध", "ph" to "फ", "bh" to "भ", "sh" to "श",
            "ng" to "ंग", "ny" to "न्य", "aa" to "ा", "ee" to "ी", "oo" to "ू", "ai" to "ै", "au" to "ौ",
            "k" to "क", "g" to "ग", "j" to "ज", "t" to "त", "d" to "द", "n" to "न", "p" to "प", "b" to "ब",
            "m" to "म", "y" to "य", "r" to "र", "l" to "ल", "v" to "व", "w" to "व", "s" to "स", "h" to "ह",
            "f" to "फ", "z" to "ज़", "q" to "क", "x" to "क्स", "a" to "ा", "i" to "ि", "u" to "ु",
            "e" to "े", "o" to "ो", "c" to "क",
        )
        val leadMap = mapOf("ा" to "आ", "ि" to "इ", "ी" to "ई", "ु" to "उ", "ू" to "ऊ", "े" to "ए", "ै" to "ऐ", "ो" to "ओ", "ौ" to "औ")
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch !in 'a'..'z') { sb.append(input[i]); i++; continue }
            var matched = false
            for ((k, v) in pairs) {
                if (s.startsWith(k, i)) {
                    if (i == 0 || s[i - 1] !in 'a'..'z') {
                        if (k == "a" && i + 1 < s.length && s[i + 1] in 'a'..'z') sb.append("अ")
                        else sb.append(leadMap[v] ?: v)
                    } else sb.append(v)
                    i += k.length; matched = true; break
                }
            }
            if (!matched) { sb.append(ch); i++ }
        }
        return sb.toString()
    }

    fun applyDictionary(text: String, rules: List<DictionaryRule>): String {
        var out = text
        for (r in rules) {
            if (r.from.isNotBlank()) {
                out = out.replace(r.from, r.to, ignoreCase = true)
            }
        }
        return out
    }

    /** Creates an offline ZIP archive containing .txt and .srt for every entry. */
    fun buildZipBytes(entries: List<Triple<String, String, String>>): ByteArray {
        val bos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bos).use { zos ->
            val used = mutableSetOf<String>()
            fun safePut(name: String, content: String) {
                var clean = name.replace(Regex("""[<>:"/\\|?*]+"""), "_").ifBlank { "file" }
                var candidate = clean
                var idx = 1
                while (!used.add(candidate)) {
                    val dot = clean.lastIndexOf('.')
                    candidate = if (dot > 0) "${clean.substring(0, dot)}_$idx${clean.substring(dot)}" else "${clean}_$idx"
                    idx++
                }
                zos.putNextEntry(java.util.zip.ZipEntry(candidate))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            for ((baseName, txt, srt) in entries) {
                val stem = baseName.replace(Regex("""\.[^.]+$"""), "")
                safePut("$stem.txt", txt)
                if (srt.isNotBlank()) safePut("$stem.srt", srt)
            }
        }
        return bos.toByteArray()
    }

    fun computeStats(text: String, durationSec: Double): TranscriptStats {
        val words = text.split(Regex("""\s+""")).filter { it.isNotBlank() }
        val charsNoSpace = text.replace(Regex("""\s+"""), "").length
        val sentences = text.split(Regex("""[.!?।？！]+""")).count { it.isNotBlank() }
        val wpm = if (durationSec > 1.0) ((words.size / durationSec) * 60.0).roundToInt() else 0
        val readMin = ceil(words.size / 200.0).toInt().coerceAtLeast(1)
        var deva = 0; var latin = 0
        for (ch in text) {
            if (ch in '\u0900'..'\u097F') deva++
            else if (ch in 'A'..'Z' || ch in 'a'..'z') latin++
        }
        val tot = (deva + latin).coerceAtLeast(1)
        val stop = setOf("the","is","and","to","of","a","in","that","it","for","के","का","की","है","हैं","में","से","को","पर","और","यह","एक")
        val freq = mutableMapOf<String, Int>()
        for (w in words) {
            val k = w.lowercase().trim('.', ',', '!', '?', '।', ';', ':', '"', '\'')
            if (k.length < 3 || k in stop) continue
            freq[k] = (freq[k] ?: 0) + 1
        }
        val top = freq.entries.sortedByDescending { it.value }.take(6).map { it.key to it.value }
        return TranscriptStats(words.size, text.length, charsNoSpace, sentences, wpm, readMin, (deva * 100) / tot, (latin * 100) / tot, top)
    }
}
