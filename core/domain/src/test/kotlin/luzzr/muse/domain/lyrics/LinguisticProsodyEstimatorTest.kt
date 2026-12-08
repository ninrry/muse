package luzzr.muse.domain.lyrics

import luzzr.muse.domain.model.LrcLine
import luzzr.muse.domain.model.WordSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinguisticProsodyEstimatorTest {

    @Test
    fun `preserves native Tier 0 word timings untouched`() {
        val nativeWords = listOf(
            WordSegment("你", 1_000L, 0, 1, 300L),
            WordSegment("好", 1_300L, 1, 2, 500L)
        )
        val lines = listOf(
            LrcLine(1_000L, "你好", words = nativeWords),
            LrcLine(3_000L, "世界", words = null)
        )

        val result = LinguisticProsodyEstimator.estimateAll(lines, trackDurationMs = 10_000L)

        assertEquals(nativeWords, result[0].words)
        assertNotNull(result[1].words)
        assertEquals(2, result[1].words!!.size)
    }

    @Test
    fun `chinese soft particle gets shorter duration than phrase tail`() {
        val line = LrcLine(0L, "风吹过的夜")
        val words = LinguisticProsodyEstimator.estimateLineWords(line, lineEndMs = 3_000L)

        assertEquals(5, words.size)
        val softParticle = words[3] // "的"
        val phraseTail = words[4] // "夜"
        assertTrue(
            "Expected soft particle (${softParticle.durationMs}ms) < phrase tail (${phraseTail.durationMs}ms)",
            softParticle.durationMs!! < phraseTail.durationMs!!
        )
    }

    @Test
    fun `trims excessive trailing interlude using natural cap and vocal envelope`() {
        // 4-char line spanning 12s (long instrumental gap after 2.4s)
        val energies = FloatArray(600) { idx -> if (idx in 10..120) 0.85f else 0.02f }
        val envelope = VocalEnvelope(frameDurationMs = 20, energies = energies)
        val line = LrcLine(0L, "再见青春")

        val words = LinguisticProsodyEstimator.estimateLineWords(line, lineEndMs = 12_000L, envelope = envelope)

        assertEquals(4, words.size)
        val lastEnd = words.last().timeMs + words.last().durationMs!!
        assertTrue("Expected lead trim >= 180ms, got ${words.first().timeMs}", words.first().timeMs >= 180L)
        assertTrue("Expected tail trim <= 3000ms, got $lastEnd", lastEnd <= 3_000L)
    }

    @Test
    fun `english words allocate time by syllable count and timestamps stay monotonic`() {
        val line = LrcLine(1_000L, "I remember everything")
        val words = LinguisticProsodyEstimator.estimateLineWords(line, lineEndMs = 4_000L)

        assertEquals(3, words.size)
        assertTrue(words[0].durationMs!! < words[1].durationMs!!)
        assertTrue(words[1].timeMs >= words[0].timeMs + words[0].durationMs!!)
        assertTrue(words[2].timeMs >= words[1].timeMs + words[1].durationMs!!)
    }
}
