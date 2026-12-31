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
import java.io.ByteArrayOutputStream
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Handles 16 kHz mono float PCM live microphone recording &
 * on-device audio/video decoding via Android MediaExtractor + MediaCodec.
 */
object AudioHelper {
    const val SAMPLE_RATE = 16000

    @SuppressLint("MissingPermission")
    fun createMicRecorder(): AudioRecord {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(SAMPLE_RATE)
        return AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2,
        )
    }

    /** Decodes any Android-supported audio or video URI to mono 16 kHz FloatArray [-1, 1]. */
    suspend fun decodeUriTo16kMono(context: Context, uri: Uri): FloatArray = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var audioTrack = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrack = i
                format = f
                break
            }
        }
        require(audioTrack >= 0 && format != null) { "No audio track found in selected file" }
        extractor.selectTrack(audioTrack)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val pcmShorts = ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false

        try {
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val read = extractor.readSampleData(buf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)!!
                    if (info.size > 0) {
                        val chunk = ByteArray(info.size)
                        buf.position(info.offset)
                        buf.get(chunk)
                        pcmShorts.write(chunk)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                }
            }
        } finally {
            codec.stop(); codec.release(); extractor.release()
        }

        val rawBytes = pcmShorts.toByteArray()
        val shortBuf = java.nio.ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val frames = shortBuf.remaining() / channels
        val mono = FloatArray(frames)
        for (i in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += shortBuf.get() / 32768f
            mono[i] = sum / channels
        }
        if (srcRate == SAMPLE_RATE) return@withContext mono
        // Linear resample to 16 kHz
        val outLen = ((frames.toDouble() * SAMPLE_RATE) / srcRate).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        val ratio = srcRate.toDouble() / SAMPLE_RATE
        for (i in 0 until outLen) {
            val pos = i * ratio
            val k = pos.toInt().coerceIn(0, frames - 1)
            val k2 = (k + 1).coerceIn(0, frames - 1)
            val f = (pos - k).toFloat()
            out[i] = mono[k] + (mono[k2] - mono[k]) * f
        }
        out
    }

    fun computeRmsPeaks(pcm: FloatArray, buckets: Int = 48): List<Float> {
        if (pcm.isEmpty()) return List(buckets) { 0.1f }
        val step = pcm.size.toFloat() / buckets
        val raw = FloatArray(buckets)
        var maxV = 1e-4f
        for (b in 0 until buckets) {
            val s = (b * step).toInt()
            val e = ((b + 1) * step).toInt().coerceAtMost(pcm.size)
            var peak = 0f
            for (i in s until e) {
                val a = abs(pcm[i])
                if (a > peak) peak = a
            }
            raw[b] = peak
            if (peak > maxV) maxV = peak
        }
        return raw.map { (it / maxV).coerceIn(0.08f, 1f) }
    }
}
