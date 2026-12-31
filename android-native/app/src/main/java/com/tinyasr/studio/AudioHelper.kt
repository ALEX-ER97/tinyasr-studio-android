package com.tinyasr.studio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Disk-backed 16 kHz mono 16-bit signed PCM store.
 * Keeps peak RAM under ~2 MB even for 1–3 hour audio/video files!
 */
data class DiskPcm(
    val file: File,
    val samples: Long,
    val peaks: List<Float>,
) {
    val durationSec: Double get() = samples / 16000.0
}

/**
 * Low-RAM Streaming Audio Engine:
 * - Live 16 kHz mono recording with VOICE_RECOGNITION -> MIC fallback (Vivo/Oppo safe)
 * - Streaming MediaExtractor + MediaCodec decoder straight to disk-backed 16-bit PCM
 *   (< 2 MB peak RAM even on 1+ hour files!) with single-pass RMS waveform calculation.
 */
object AudioHelper {
    const val SAMPLE_RATE = 16000

    @SuppressLint("MissingPermission")
    fun createMicRecorder(): AudioRecord {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        ).let { if (it <= 0) SAMPLE_RATE * 2 else it }

        for (src in listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)) {
            try {
                val rec = AudioRecord(src, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
                if (rec.state == AudioRecord.STATE_INITIALIZED) return rec
                rec.release()
            } catch (_: Throwable) {}
        }
        throw IllegalStateException("Could not initialize microphone (AudioRecord).")
    }

    /**
     * Streams MediaCodec output directly to a 16-bit LE PCM file on disk (< 2 MB peak RAM
     * even on 1–3 hour lectures!) and computes waveform peaks in the same single pass.
     */
    suspend fun decodeUriToDiskPcm(
        context: Context,
        uri: Uri,
        outFile: File,
        buckets: Int = 44,
    ): DiskPcm = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var fos: BufferedOutputStream? = null
        try {
            outFile.parentFile?.mkdirs()
            if (outFile.exists()) outFile.delete()
            val outStream = BufferedOutputStream(FileOutputStream(outFile), 64 * 1024)
            fos = outStream

            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) { audioTrack = i; format = f; break }
            }
            require(audioTrack >= 0 && format != null) { "No audio track found in selected file" }
            extractor.selectTrack(audioTrack)

            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("Missing audio MIME type")
            val srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1) else SAMPLE_RATE
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1) else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val ratio = srcRate.toDouble() / SAMPLE_RATE.toDouble()
            var fracPos = 0.0
            var totalSamples = 0L
            val writeBuf = ByteBuffer.allocate(32 * 1024).order(ByteOrder.LITTLE_ENDIAN)

            // Streaming RMS micro-buckets (capped to <= 2048 floats = 8 KB RAM!)
            val microRms = ArrayList<Float>(512)
            var microSumSq = 0.0
            var microCount = 0
            var microSize = 8000 // 0.5s window at 16kHz; auto-doubles when > 2048 buckets

            fun pushSample(s: Float) {
                val clamped = s.coerceIn(-1f, 1f)
                writeBuf.putShort((clamped * 32767f).toInt().toShort())
                if (!writeBuf.hasRemaining()) {
                    outStream.write(writeBuf.array())
                    writeBuf.clear()
                }
                totalSamples++
                microSumSq += (clamped * clamped).toDouble()
                microCount++
                if (microCount >= microSize) {
                    microRms.add(sqrt(microSumSq / microCount).toFloat())
                    microSumSq = 0.0
                    microCount = 0
                    if (microRms.size >= 2048) {
                        var j = 0
                        for (i in 0 until microRms.size step 2) {
                            val a = microRms[i]
                            val b = if (i + 1 < microRms.size) microRms[i + 1] else a
                            microRms[j++] = sqrt(((a * a + b * b) * 0.5f).toDouble()).toFloat()
                        }
                        while (microRms.size > j) microRms.removeAt(microRms.lastIndex)
                        microSize *= 2
                    }
                }
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var safetyTicks = 0
            var eosWaitTicks = 0

            while (!outputDone && safetyTicks < 1_500_000) {
                safetyTicks++
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val read = extractor.readSampleData(buf, 0)
                            if (read < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx >= 0 -> {
                        eosWaitTicks = 0
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && info.size >= 2 * channels) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val sb = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val basePos = sb.position()
                            val frames = sb.remaining() / channels
                            if (frames > 0) {
                                fun sampleAt(frameIdx: Int): Float {
                                    val idx = basePos + frameIdx * channels
                                    return if (channels == 1) {
                                        sb.get(idx) / 32768f
                                    } else {
                                        var sum = 0f
                                        for (c in 0 until channels) sum += sb.get(idx + c) / 32768f
                                        sum / channels
                                    }
                                }
                                if (srcRate == SAMPLE_RATE) {
                                    for (i in 0 until frames) pushSample(sampleAt(i))
                                } else {
                                    while (fracPos < frames) {
                                        val k = fracPos.toInt()
                                        val k2 = (k + 1).coerceAtMost(frames - 1)
                                        val f = (fracPos - k).toFloat()
                                        val s1 = sampleAt(k)
                                        pushSample(if (k2 == k) s1 else s1 + (sampleAt(k2) - s1) * f)
                                        fracPos += ratio
                                    }
                                    fracPos -= frames
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone -> {
                        if (++eosWaitTicks > 150) outputDone = true
                    }
                }
            }

            if (writeBuf.position() > 0) {
                outStream.write(writeBuf.array(), 0, writeBuf.position())
                writeBuf.clear()
            }
            outStream.flush()
            outStream.close()
            fos = null

            if (microCount > 0) microRms.add(sqrt(microSumSq / microCount).toFloat())
            if (totalSamples <= 0L) {
                outFile.delete()
                throw IllegalStateException("Decoded audio is empty")
            }

            val peaks = if (microRms.isEmpty()) {
                List(buckets) { 0.1f }
            } else {
                val raw = FloatArray(buckets)
                var maxV = 1e-4f
                for (b in 0 until buckets) {
                    val s = (b * microRms.size) / buckets
                    val e = (((b + 1) * microRms.size) / buckets).coerceAtLeast(s + 1).coerceAtMost(microRms.size)
                    var sum = 0.0
                    for (i in s until e) sum += microRms[i] * microRms[i]
                    val rms = sqrt(sum / (e - s)).toFloat()
                    raw[b] = rms
                    if (rms > maxV) maxV = rms
                }
                raw.map { Math.pow((it / maxV).coerceIn(0f, 1f).toDouble(), 0.78).toFloat().coerceIn(0.08f, 1f) }
            }
            DiskPcm(outFile, totalSamples, peaks)
        } finally {
            try { fos?.close() } catch (_: Throwable) {}
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    /** Streaming decode directly to 16 kHz mono FloatArray without buffering full raw PCM bytes in RAM. */
    suspend fun decodeUriTo16kMono(context: Context, uri: Uri): FloatArray = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) { audioTrack = i; format = f; break }
            }
            require(audioTrack >= 0 && format != null) { "No audio track found in selected file" }
            extractor.selectTrack(audioTrack)

            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("Missing audio MIME type")
            val srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1) else SAMPLE_RATE
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1) else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            // Streaming resampler state (zero full-file raw byte buffer!)
            val ratio = srcRate.toDouble() / SAMPLE_RATE.toDouble()
            var fracPos = 0.0
            val outChunks = ArrayList<FloatArray>()
            var outTotal = 0
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var safetyTicks = 0
            var eosWaitTicks = 0

            while (!outputDone && safetyTicks < 600_000) {
                safetyTicks++
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val read = extractor.readSampleData(buf, 0)
                            if (read < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx >= 0 -> {
                        eosWaitTicks = 0
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && info.size >= 2 * channels) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val sb = buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val basePos = sb.position()
                            val frames = sb.remaining() / channels
                            if (frames > 0) {
                                fun sampleAt(frameIdx: Int): Float {
                                    val idx = basePos + frameIdx * channels
                                    return if (channels == 1) {
                                        sb.get(idx) / 32768f
                                    } else {
                                        var sum = 0f
                                        for (c in 0 until channels) sum += sb.get(idx + c) / 32768f
                                        sum / channels
                                    }
                                }
                                // Direct streaming resample from ShortBuffer (zero intermediate mono FloatArray!)
                                val resampled = if (srcRate == SAMPLE_RATE) {
                                    FloatArray(frames) { sampleAt(it) }
                                } else {
                                    val est = ((frames - fracPos) / ratio).toInt().coerceAtLeast(0) + 1
                                    val tmp = FloatArray(est)
                                    var w = 0
                                    while (fracPos < frames && w < tmp.size) {
                                        val k = fracPos.toInt()
                                        val k2 = (k + 1).coerceAtMost(frames - 1)
                                        val f = (fracPos - k).toFloat()
                                        val s1 = sampleAt(k)
                                        tmp[w++] = if (k2 == k) s1 else s1 + (sampleAt(k2) - s1) * f
                                        fracPos += ratio
                                    }
                                    fracPos -= frames
                                    if (w == tmp.size) tmp else tmp.copyOf(w)
                                }
                                if (resampled.isNotEmpty()) {
                                    outChunks.add(resampled)
                                    outTotal += resampled.size
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone -> {
                        if (++eosWaitTicks > 150) outputDone = true
                    }
                }
            }

            if (outTotal <= 0) throw IllegalStateException("Decoded audio is empty")
            val merged = FloatArray(outTotal)
            var off = 0
            for (c in outChunks) { c.copyInto(merged, off); off += c.size }
            outChunks.clear()
            merged
        } finally {
            try { codec?.stop() } catch (_: Throwable) {}
            try { codec?.release() } catch (_: Throwable) {}
            try { extractor.release() } catch (_: Throwable) {}
        }
    }

    fun computeRmsPeaks(pcm: FloatArray, buckets: Int = 44): List<Float> {
        if (pcm.isEmpty()) return List(buckets) { 0.1f }
        val step = pcm.size.toFloat() / buckets
        val raw = FloatArray(buckets)
        var maxV = 1e-4f
        for (b in 0 until buckets) {
            val s = (b * step).toInt()
            val e = ((b + 1) * step).toInt().coerceAtMost(pcm.size)
            val cnt = (e - s).coerceAtLeast(1)
            val stride = if (cnt > 1000) cnt / 500 else 1
            var sumSq = 0.0
            var sampled = 0
            var i = s
            while (i < e) {
                val v = pcm[i].toDouble()
                sumSq += v * v
                sampled++
                i += stride
            }
            val rms = sqrt(sumSq / sampled.coerceAtLeast(1)).toFloat()
            raw[b] = rms
            if (rms > maxV) maxV = rms
        }
        return raw.map { Math.pow((it / maxV).coerceIn(0f, 1f).toDouble(), 0.78).toFloat().coerceIn(0.08f, 1f) }
    }

    suspend fun saveWavFile(pcm: FloatArray, outFile: File): File = withContext(Dispatchers.IO) {
        val dataBytes = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataBytes)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1)
        header.putShort(1)
        header.putInt(SAMPLE_RATE)
        header.putInt(SAMPLE_RATE * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataBytes)

        outFile.outputStream().buffered(64 * 1024).use { out ->
            out.write(header.array())
            val buf = ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN)
            for (v in pcm) {
                buf.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                if (!buf.hasRemaining()) { out.write(buf.array()); buf.clear() }
            }
            if (buf.position() > 0) out.write(buf.array(), 0, buf.position())
        }
        outFile
    }
}
