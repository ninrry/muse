package luzzr.muse.data.lyrics

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import luzzr.muse.core.log.MuseLog
import luzzr.muse.domain.lyrics.VocalEnvelope
import java.io.File
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Pure-Kotlin vocal-band DSP kernel (unit-testable on JVM without Android framework).
 *
 * Applies stereo mid-channel extraction with gentle side suppression, 1st-order 300Hz–3400Hz
 * vocal bandpass filtering, and 20ms RMS frame pooling normalized to [0f, 1f].
 */
internal object VocalDsp {
    const val DEFAULT_FRAME_MS = 20
    private const val HPF_CUTOFF_HZ = 300.0
    private const val LPF_CUTOFF_HZ = 3400.0
    private const val SIDE_SUPPRESSION = 0.30f
    private const val PCM_NORM = 1f / 32768f

    class StreamingEnvelopeBuilder(
        private val sampleRate: Int,
        private val channelCount: Int,
        private val frameDurationMs: Int = DEFAULT_FRAME_MS
    ) {
        private val samplesPerFrame = max(1, (sampleRate * frameDurationMs) / 1000)
        private val hpAlpha: Float
        private val lpAlpha: Float
        private var prevHpIn = 0f
        private var prevHpOut = 0f
        private var prevLpOut = 0f
        private var frameSumSq = 0.0
        private var frameCount = 0
        private val frames = ArrayList<Float>(12_000)

        init {
            val dt = 1.0 / sampleRate.coerceAtLeast(8_000)
            val rcHp = 1.0 / (2.0 * PI * HPF_CUTOFF_HZ)
            hpAlpha = (rcHp / (rcHp + dt)).toFloat()
            val rcLp = 1.0 / (2.0 * PI * LPF_CUTOFF_HZ)
            lpAlpha = (dt / (rcLp + dt)).toFloat()
        }

        fun consumePcm16(samples: ShortArray, count: Int = samples.size) {
            val channels = channelCount.coerceAtLeast(1)
            var idx = 0
            while (idx + channels <= count) {
                val mono = if (channels >= 2) {
                    val left = samples[idx] * PCM_NORM
                    val right = samples[idx + 1] * PCM_NORM
                    val mid = 0.5f * (left + right)
                    val side = 0.5f * (left - right)
                    val suppressed = abs(mid) - SIDE_SUPPRESSION * abs(side)
                    if (suppressed <= 0f) 0f else if (mid >= 0f) suppressed else -suppressed
                } else {
                    samples[idx] * PCM_NORM
                }
                processMonoSample(mono)
                idx += channels
            }
        }

        private fun processMonoSample(x: Float) {
            val hp = hpAlpha * (prevHpOut + x - prevHpIn)
            prevHpIn = x
            prevHpOut = hp
            val bp = prevLpOut + lpAlpha * (hp - prevLpOut)
            prevLpOut = bp

            frameSumSq += (bp * bp).toDouble()
            frameCount++
            if (frameCount >= samplesPerFrame) {
                frames.add(sqrt(frameSumSq / frameCount).toFloat())
                frameSumSq = 0.0
                frameCount = 0
            }
        }

        fun build(): VocalEnvelope {
            if (frameCount > 0) {
                frames.add(sqrt(frameSumSq / frameCount).toFloat())
                frameSumSq = 0.0
                frameCount = 0
            }
            if (frames.isEmpty()) return VocalEnvelope(frameDurationMs, FloatArray(0))
            val sorted = frames.sorted()
            val p98 = sorted[(sorted.lastIndex * 98) / 100].coerceAtLeast(1e-5f)
            val normalized = FloatArray(frames.size) { i ->
                (frames[i] / p98).coerceIn(0f, 1f)
            }
            return VocalEnvelope(frameDurationMs, normalized)
        }
    }

    fun extractEnvelopeFromPcm(
        samples: ShortArray,
        sampleRate: Int,
        channelCount: Int,
        frameDurationMs: Int = DEFAULT_FRAME_MS
    ): VocalEnvelope {
        val builder = StreamingEnvelopeBuilder(sampleRate, channelCount, frameDurationMs)
        builder.consumePcm16(samples, samples.size)
        return builder.build()
    }
}

/**
 * Extracts a lightweight 20ms vocal-band energy envelope via Android native MediaCodec.
 * Falls back cleanly to null for unsupported codecs (e.g. DSD/APE) or unreadable streams.
 */
@Singleton
class VocalEnvelopeExtractor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun extract(filePath: String, contentUri: String?): VocalEnvelope? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(DECODE_TIMEOUT_MS) {
            runCatching { decodeTrack(filePath, contentUri) }
                .onFailure { MuseLog.w(TAG, "Vocal envelope extraction skipped: ${it.message}") }
                .getOrNull()
        }
    }

    private fun decodeTrack(filePath: String, contentUri: String?): VocalEnvelope? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            if (!setDataSource(extractor, filePath, contentUri)) return null
            val trackIndex = selectAudioTrack(extractor) ?: return null
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            return pumpDecoder(extractor, codec, sampleRate, channels)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun setDataSource(extractor: MediaExtractor, filePath: String, contentUri: String?): Boolean {
        if (filePath.isNotBlank() && File(filePath).canRead()) {
            extractor.setDataSource(filePath)
            return true
        }
        if (!contentUri.isNullOrBlank()) {
            extractor.setDataSource(context, Uri.parse(contentUri), null)
            return true
        }
        return false
    }

    private fun selectAudioTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
            if (mime != null && mime.startsWith("audio/")) return i
        }
        return null
    }

    private fun pumpDecoder(extractor: MediaExtractor, codec: MediaCodec, initialSampleRate: Int, initialChannels: Int): VocalEnvelope {
        var builder = VocalDsp.StreamingEnvelopeBuilder(initialSampleRate, initialChannels)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        var scratch = ShortArray(4096)

        while (!outputDone) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(CODEC_WAIT_US)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    val read = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                    if (read < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(info, CODEC_WAIT_US)
            when {
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shortCount = info.size / 2
                        if (scratch.size < shortCount) scratch = ShortArray(shortCount)
                        outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(scratch, 0, shortCount)
                        builder.consumePcm16(scratch, shortCount)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val fmt = codec.outputFormat
                    val sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (sr != initialSampleRate || ch != initialChannels) {
                        builder = VocalDsp.StreamingEnvelopeBuilder(sr, ch)
                    }
                }
            }
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "VocalEnvelopeExtractor"
        private const val DECODE_TIMEOUT_MS = 4_000L
        private const val CODEC_WAIT_US = 5_000L
    }
}
