package luzzr.muse.domain.lyrics

import luzzr.muse.domain.model.LrcLine
import luzzr.muse.domain.model.Song

/**
 * Tiered alignment provenance for word-level karaoke timing (Scheme C hybrid architecture).
 * - [NATIVE]: Authoritative word timestamps from QRC/YRC/KRC or enhanced local LRC.
 * - [HEURISTIC]: Real-time vocal-band envelope + linguistic prosody refinement.
 * - [AI_FORCED]: Reserved slot for optional on-device CTC forced alignment.
 */
enum class LyricsAlignmentTier {
    NATIVE,
    HEURISTIC,
    AI_FORCED
}

/**
 * Compact 50fps (default 20ms) vocal-band normalized energy curve for a track.
 */
class VocalEnvelope(
    val frameDurationMs: Int,
    val energies: FloatArray
) {
    val durationMs: Long
        get() = energies.size.toLong() * frameDurationMs

    fun frameIndexAt(timeMs: Long): Int {
        if (energies.isEmpty() || frameDurationMs <= 0) return -1
        return (timeMs / frameDurationMs).toInt().coerceIn(0, energies.lastIndex)
    }

    fun energyAt(timeMs: Long): Float {
        val idx = frameIndexAt(timeMs)
        return if (idx >= 0) energies[idx] else 0f
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VocalEnvelope) return false
        return frameDurationMs == other.frameDurationMs && energies.contentEquals(other.energies)
    }

    override fun hashCode(): Int = 31 * frameDurationMs + energies.contentHashCode()
}

/**
 * Enriches line-level lyrics with word-level timing segments while preserving native word timings.
 */
interface LyricsWordAligner {
    val tier: LyricsAlignmentTier

    suspend fun align(song: Song, lines: List<LrcLine>): List<LrcLine>
}
