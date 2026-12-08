package luzzr.muse.data.lyrics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import luzzr.muse.domain.lyrics.LinguisticProsodyEstimator
import luzzr.muse.domain.lyrics.LyricsAlignmentTier
import luzzr.muse.domain.lyrics.LyricsWordAligner
import luzzr.muse.domain.lyrics.VocalEnvelope
import luzzr.muse.domain.model.LrcLine
import luzzr.muse.domain.model.Song
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tier-1 [LyricsWordAligner] combining [VocalEnvelopeExtractor] with [LinguisticProsodyEstimator].
 *
 * Caches compact vocal envelopes in memory and private cacheDir so repeated plays are instant.
 * Native word-synced lines (Tier 0) are always preserved verbatim.
 */
@Singleton
class HeuristicLyricsWordAligner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val envelopeExtractor: VocalEnvelopeExtractor
) : LyricsWordAligner {

    override val tier: LyricsAlignmentTier = LyricsAlignmentTier.HEURISTIC

    private val memoryCache = object : LinkedHashMap<String, VocalEnvelope>(CACHE_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, VocalEnvelope>?): Boolean = size > CACHE_CAPACITY
    }

    override suspend fun align(song: Song, lines: List<LrcLine>): List<LrcLine> = withContext(Dispatchers.Default) {
        if (lines.isEmpty()) return@withContext lines
        // Fast path: if every line already has authoritative Tier-0 word timings, skip DSP work.
        if (lines.all { !it.words.isNullOrEmpty() }) return@withContext lines

        val envelope = loadOrExtractEnvelope(song)
        LinguisticProsodyEstimator.estimateAll(
            lines = lines,
            trackDurationMs = song.duration,
            envelope = envelope
        )
    }

    private suspend fun loadOrExtractEnvelope(song: Song): VocalEnvelope? {
        val key = "${song.id}_${song.dateModified}_${song.size}"
        synchronized(memoryCache) {
            memoryCache[key]?.let { return it }
        }

        val cacheFile = File(File(context.cacheDir, CACHE_DIR), "$key.env")
        readDiskEnvelope(cacheFile)?.let { diskEnv ->
            synchronized(memoryCache) { memoryCache[key] = diskEnv }
            return diskEnv
        }

        val extracted = envelopeExtractor.extract(song.filePath, song.uri) ?: return null
        if (extracted.energies.isNotEmpty()) {
            synchronized(memoryCache) { memoryCache[key] = extracted }
            writeDiskEnvelope(cacheFile, extracted)
        }
        return extracted
    }

    private fun readDiskEnvelope(file: File): VocalEnvelope? {
        if (!file.exists()) return null
        return runCatching {
            DataInputStream(file.inputStream().buffered()).use { dis ->
                val version = dis.readInt()
                if (version != CACHE_FORMAT_VERSION) return null
                val frameMs = dis.readInt()
                val count = dis.readInt()
                if (frameMs <= 0 || count <= 0 || count > MAX_ENVELOPE_FRAMES) return null
                val energies = FloatArray(count) { dis.readUnsignedByte() / 255f }
                VocalEnvelope(frameMs, energies)
            }
        }.getOrNull()
    }

    private fun writeDiskEnvelope(file: File, envelope: VocalEnvelope) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { dos ->
                dos.writeInt(CACHE_FORMAT_VERSION)
                dos.writeInt(envelope.frameDurationMs)
                dos.writeInt(envelope.energies.size)
                for (v in envelope.energies) {
                    dos.writeByte((v.coerceIn(0f, 1f) * 255f).toInt())
                }
            }
            if (!tmp.renameTo(file)) tmp.delete()
        }
    }

    companion object {
        private const val CACHE_DIR = "lyrics_align"
        private const val CACHE_CAPACITY = 32
        private const val CACHE_FORMAT_VERSION = 1
        private const val MAX_ENVELOPE_FRAMES = 600_000
    }
}
