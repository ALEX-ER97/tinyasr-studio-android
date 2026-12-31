package com.tinyasr.studio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.zip.GZIPInputStream

data class WordToken(val text: String, val start: Double, val end: Double, val join: Boolean = false)

/**
 * Kotlin JNI wrapper around the official Rust TinyASR C-API (libtinyasr.a).
 * Bundles ONLY Hindi (hi-mr-ur.tzf.gz) and English (en-ru-uk.tzf.gz) packs
 * plus Silero VAD, tinylid, and tinypar.
 */
class TinyAsrEngine(private val context: Context) {

    init {
        System.loadLibrary("tinyasr_jni")
    }

    private val modelDir = File(context.filesDir, "tinyasr_models")
    private var hiHandle: Long = 0
    private var enHandle: Long = 0
    private var lidHandle: Long = 0

    @Volatile private var activeThreads: Int = 2
    @Volatile private var useTinypar: Boolean = true
    @Volatile var lastError: String? = null
    private val activeNativeOps = java.util.concurrent.atomic.AtomicInteger(0)

    // Context biasing
    var ctxTitle: String = ""
    var ctxDesc: String = ""
    var ctxCaption: String = ""
    var ctxScore: Float = 1.5f

    private external fun nativeVersion(): Int
    private external fun nativeLastError(): String
    private external fun nativeLoadModel(asrPath: String, vadPath: String, paraPath: String, threads: Int): Long
    private external fun nativeSetThreads(handle: Long, threads: Int)
    private external fun nativeSetPara(handle: Long, paraPath: String): Int
    private external fun nativeFreeModel(handle: Long)

    private external fun nativeSessionNew(modelHandle: Long, lang: String, beam: Int, lowCpu: Int): Long
    private external fun nativeSessionSetContext(sHandle: Long, title: String, desc: String, caption: String, score: Float)
    private external fun nativeSessionPush(sHandle: Long, pcm: FloatArray): String
    private external fun nativeSessionFinish(sHandle: Long): String
    private external fun nativeSessionFree(sHandle: Long)

    private external fun nativeFileNew(modelHandle: Long, lang: String, beam: Int): Long
    private external fun nativeFileSetContext(fHandle: Long, title: String, desc: String, caption: String, score: Float)
    private external fun nativeFilePush(fHandle: Long, pcm: FloatArray, offset: Int, length: Int)
    private external fun nativeFileFinish(fHandle: Long)
    private external fun nativeFileNext(fHandle: Long): String?
    private external fun nativeFileProgress(fHandle: Long): Float
    private external fun nativeFileFree(fHandle: Long)

    private external fun nativeLidLoad(lidPath: String, vadPath: String, threads: Int): Long
    private external fun nativeLidDetect(lidHandle: Long, pcm: FloatArray, candidates: String): String
    private external fun nativeLidFree(lidHandle: Long)

    fun version(): Int = nativeVersion()
    fun nativeError(): String = try { nativeLastError() } catch (_: Throwable) { "" }

    fun isHiLoaded(): Boolean = hiHandle != 0L
    fun isEnLoaded(): Boolean = enHandle != 0L

    /** Unpacks model assets (.dat / .gz / plain) once to internal storage with gzip magic-byte auto-detect. */
    private suspend fun ensureUnpacked(baseName: String): File = withContext(Dispatchers.IO) {
        modelDir.mkdirs()
        val out = File(modelDir, baseName)
        if (out.exists() && out.length() > 1024L) return@withContext out

        val candidates = listOf("$baseName.dat", baseName, "$baseName.gz")
        val available = try { context.assets.list("models")?.toList().orEmpty() } catch (_: Throwable) { emptyList() }
        val match = candidates.firstOrNull { it in available }
            ?: available.firstOrNull { it.startsWith(baseName) }
            ?: throw IllegalStateException("Missing asset models/$baseName. Found: ${available.joinToString()}")

        val tmp = File(modelDir, "$baseName.tmp")
        context.assets.open("models/$match").use { raw ->
            val bufIn = java.io.BufferedInputStream(raw, 64 * 1024)
            bufIn.mark(4)
            val b0 = bufIn.read()
            val b1 = bufIn.read()
            bufIn.reset()
            val isGzip = (b0 == 0x1f && b1 == 0x8b)
            val stream = if (isGzip) GZIPInputStream(bufIn, 64 * 1024) else bufIn
            stream.use { inp ->
                tmp.outputStream().use { fos -> inp.copyTo(fos, 256 * 1024) }
            }
        }
        if (tmp.length() <= 0L) {
            tmp.delete()
            throw IllegalStateException("Unpacked $baseName is empty!")
        }
        if (out.exists()) out.delete()
        tmp.renameTo(out)
        out
    }

    suspend fun loadPack(pack: String, threads: Int = activeThreads, tinypar: Boolean = useTinypar): Boolean =
        withContext(Dispatchers.IO) {
            activeNativeOps.incrementAndGet()
            try {
                lastError = null
                val maxCores = Runtime.getRuntime().availableProcessors().coerceIn(4, 32)
                activeThreads = threads.coerceIn(1, maxCores)
                useTinypar = tinypar
                val vad = ensureUnpacked("silero_vad.onnx")
                val paraPath = if (tinypar) ensureUnpacked("tinypar.tpar").absolutePath else ""
                when (pack) {
                    "hi" -> {
                        if (hiHandle != 0L) return@withContext true
                        val asr = ensureUnpacked("hi-mr-ur.tzf")
                        hiHandle = nativeLoadModel(asr.absolutePath, vad.absolutePath, paraPath, activeThreads)
                        if (hiHandle == 0L) lastError = nativeError().ifBlank { "Failed loading Hindi model (${asr.length()} bytes)" }
                        hiHandle != 0L
                    }
                    "en" -> {
                        if (enHandle != 0L) return@withContext true
                        val asr = ensureUnpacked("en-ru-uk.tzf")
                        enHandle = nativeLoadModel(asr.absolutePath, vad.absolutePath, paraPath, activeThreads)
                        if (enHandle == 0L) lastError = nativeError().ifBlank { "Failed loading English model (${asr.length()} bytes)" }
                        enHandle != 0L
                    }
                    else -> false
                }
            } catch (e: Throwable) {
                lastError = e.message ?: e::class.java.simpleName
                false
            } finally {
                activeNativeOps.decrementAndGet()
            }
        }

    suspend fun detectLanguage(pcm16k: FloatArray): Pair<String, Float>? = withContext(Dispatchers.IO) {
        if (lidHandle == 0L) {
            val vad = ensureUnpacked("silero_vad.onnx")
            val lid = ensureUnpacked("tinylid.bin")
            lidHandle = nativeLidLoad(lid.absolutePath, vad.absolutePath, activeThreads)
        }
        if (lidHandle == 0L) return@withContext null
        // Cap LID input to first 30s for instant detection on long recordings!
        val sampleCap = 30 * 16000
        val slice = if (pcm16k.size > sampleCap) pcm16k.copyOfRange(0, sampleCap) else pcm16k
        val res = nativeLidDetect(lidHandle, slice, "hi,en")
        if (res.isBlank()) return@withContext null
        val parts = res.split(":")
        val lang = parts.getOrNull(0) ?: return@withContext null
        val prob = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
        lang to prob
    }

    suspend fun preloadBoth(threads: Int = activeThreads, tinypar: Boolean = useTinypar): Boolean {
        val h = loadPack("hi", threads, tinypar)
        val e = loadPack("en", threads, tinypar)
        return h && e
    }

    fun isLidLoaded(): Boolean = lidHandle != 0L

    fun setThreads(threads: Int) {
        activeThreads = threads
        if (hiHandle != 0L) nativeSetThreads(hiHandle, threads)
        if (enHandle != 0L) nativeSetThreads(enHandle, threads)
    }

    suspend fun setParagraphs(enabled: Boolean) = withContext(Dispatchers.IO) {
        useTinypar = enabled
        val path = if (enabled) ensureUnpacked("tinypar.tpar").absolutePath else ""
        if (hiHandle != 0L) nativeSetPara(hiHandle, path)
        if (enHandle != 0L) nativeSetPara(enHandle, path)
    }

    private fun handleForLang(lang: String): Long = if (lang == "en") enHandle else hiHandle

    fun startSession(lang: String, beam: Int, lowCpu: Boolean): Long {
        val mh = handleForLang(lang)
        val s = nativeSessionNew(mh, lang, beam, if (lowCpu) 1 else 0)
        if (s != 0L && (ctxTitle.isNotBlank() || ctxDesc.isNotBlank() || ctxCaption.isNotBlank())) {
            nativeSessionSetContext(s, ctxTitle, ctxDesc, ctxCaption, ctxScore)
        }
        return s
    }

    fun pushSessionAudio(session: Long, pcm: FloatArray): String = nativeSessionPush(session, pcm)
    fun finishSession(session: Long): String = nativeSessionFinish(session)
    fun freeSession(session: Long) = nativeSessionFree(session)

    /** Reads only the first 30 seconds from a disk-backed PCM file for instant LID (< 2 MB RAM). */
    suspend fun detectLanguageFromDisk(diskPcm: DiskPcm): Pair<String, Float>? = withContext(Dispatchers.IO) {
        activeNativeOps.incrementAndGet()
        try {
            if (lidHandle == 0L) {
                val vad = ensureUnpacked("silero_vad.onnx")
                val lid = ensureUnpacked("tinylid.bin")
                lidHandle = nativeLidLoad(lid.absolutePath, vad.absolutePath, activeThreads)
            }
            if (lidHandle == 0L) return@withContext null
            val capSamples = minOf(30L * 16000L, diskPcm.samples).toInt()
            if (capSamples <= 0) return@withContext null
            val byteBuf = ByteArray(capSamples * 2)
            val got = diskPcm.file.inputStream().use { inp ->
                var off = 0
                while (off < byteBuf.size) {
                    val n = inp.read(byteBuf, off, byteBuf.size - off)
                    if (n <= 0) break
                    off += n
                }
                off
            }
            val nSamples = got / 2
            if (nSamples <= 0) return@withContext null
            val slice = FloatArray(nSamples) { i ->
                val lo = byteBuf[i * 2].toInt() and 0xFF
                val hi = byteBuf[i * 2 + 1].toInt()
                ((hi shl 8) or lo).toShort() / 32768f
            }
            val res = nativeLidDetect(lidHandle, slice, "hi,en")
            if (res.isBlank()) return@withContext null
            val parts = res.split(":")
            val lang = parts.getOrNull(0) ?: return@withContext null
            val prob = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
            lang to prob
        } finally {
            activeNativeOps.decrementAndGet()
        }
    }

    /**
     * Streams 5-second chunks directly from a disk-backed 16-bit PCM file into TinyASR's
     * native file decoder. Keeps peak PCM RAM under ~1 MB even for 1–3 hour audio/video!
     */
    suspend fun transcribeDiskPcm(
        diskPcm: DiskPcm,
        lang: String,
        beam: Int,
        onProgress: (Float) -> Unit,
        onWords: (List<WordToken>) -> Unit,
    ): Double = withContext(Dispatchers.IO) {
        val pack = if (lang == "en") "en" else "hi"
        val loaded = loadPack(pack, activeThreads, useTinypar)
        if (!loaded) throw IllegalStateException(lastError ?: "Could not load $pack model pack")
        activeNativeOps.incrementAndGet()
        val mh = handleForLang(lang)
        val fh = try { nativeFileNew(mh, lang, beam) } catch (t: Throwable) { activeNativeOps.decrementAndGet(); throw t }
        if (fh == 0L) {
            activeNativeOps.decrementAndGet()
            throw IllegalArgumentException(nativeError().ifBlank { "Could not start TinyASR file transcription for $lang" })
        }
        if (ctxTitle.isNotBlank() || ctxDesc.isNotBlank() || ctxCaption.isNotBlank()) {
            nativeFileSetContext(fh, ctxTitle, ctxDesc, ctxCaption, ctxScore)
        }
        val t0 = System.nanoTime()
        val chunkSamples = 80_000 // 5s window = ~480 KB reusable RAM total!
        val byteBuf = ByteArray(chunkSamples * 2)
        val floatBuf = FloatArray(chunkSamples)
        try {
            diskPcm.file.inputStream().buffered(64 * 1024).use { inp ->
                while (true) {
                    var filled = 0
                    while (filled < byteBuf.size) {
                        val n = inp.read(byteBuf, filled, byteBuf.size - filled)
                        if (n <= 0) break
                        filled += n
                    }
                    val nSamples = filled / 2
                    if (nSamples <= 0) break
                    for (i in 0 until nSamples) {
                        val lo = byteBuf[i * 2].toInt() and 0xFF
                        val hi = byteBuf[i * 2 + 1].toInt()
                        floatBuf[i] = ((hi shl 8) or lo).toShort() / 32768f
                    }
                    nativeFilePush(fh, floatBuf, 0, nSamples)
                    drainFile(fh, onWords)
                    onProgress(nativeFileProgress(fh).coerceIn(0f, 1f))
                    if (filled < byteBuf.size) break
                }
            }
            nativeFileFinish(fh)
            drainFile(fh, onWords)
            onProgress(1f)
        } finally {
            nativeFileFree(fh)
            activeNativeOps.decrementAndGet()
        }
        val elapsedSec = (System.nanoTime() - t0) / 1e9
        val audioSec = diskPcm.durationSec
        if (elapsedSec > 0) audioSec / elapsedSec else 0.0
    }

    suspend fun transcribeFile(
        pcm16k: FloatArray,
        lang: String,
        beam: Int,
        onProgress: (Float) -> Unit,
        onWords: (List<WordToken>) -> Unit,
    ): Double = withContext(Dispatchers.IO) {
        val pack = if (lang == "en") "en" else "hi"
        val loaded = loadPack(pack, activeThreads, useTinypar)
        if (!loaded) throw IllegalStateException(lastError ?: "Could not load $pack model pack")
        val mh = handleForLang(lang)
        val fh = nativeFileNew(mh, lang, beam)
        require(fh != 0L) { nativeError().ifBlank { "Could not start TinyASR file transcription for $lang" } }
        if (ctxTitle.isNotBlank() || ctxDesc.isNotBlank() || ctxCaption.isNotBlank()) {
            nativeFileSetContext(fh, ctxTitle, ctxDesc, ctxCaption, ctxScore)
        }
        val t0 = System.nanoTime()
        try {
            val chunk = 80_000
            var off = 0
            while (off < pcm16k.size) {
                val len = minOf(chunk, pcm16k.size - off)
                nativeFilePush(fh, pcm16k, off, len)
                drainFile(fh, onWords)
                onProgress(nativeFileProgress(fh).coerceIn(0f, 1f))
                off += len
            }
            nativeFileFinish(fh)
            drainFile(fh, onWords)
            onProgress(1f)
        } finally {
            nativeFileFree(fh)
        }
        val elapsedSec = (System.nanoTime() - t0) / 1e9
        val audioSec = pcm16k.size / 16000.0
        if (elapsedSec > 0) audioSec / elapsedSec else 0.0
    }

    private fun drainFile(fh: Long, onWords: (List<WordToken>) -> Unit) {
        while (true) {
            val raw = nativeFileNext(fh) ?: break
            val arr = JSONArray(raw)
            if (arr.length() == 0) continue
            val out = ArrayList<WordToken>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(WordToken(o.getString("text"), o.optDouble("start", 0.0), o.optDouble("end", 0.0), o.optBoolean("join", false)))
            }
            onWords(out)
        }
    }

    fun tryFreeRamIfIdle(): Boolean {
        if (activeNativeOps.get() > 0) return false
        freeRam()
        return true
    }

    @Synchronized
    fun freeRam() {
        if (hiHandle != 0L) { nativeFreeModel(hiHandle); hiHandle = 0L }
        if (enHandle != 0L) { nativeFreeModel(enHandle); enHandle = 0L }
        if (lidHandle != 0L) { nativeLidFree(lidHandle); lidHandle = 0L }
    }
}
