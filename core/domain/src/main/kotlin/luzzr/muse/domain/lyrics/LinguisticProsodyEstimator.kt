package luzzr.muse.domain.lyrics

import luzzr.muse.domain.model.LrcLine
import luzzr.muse.domain.model.WordSegment
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure-Kotlin Tier-1 prosody & vocal-envelope word timing estimator.
 *
 * Refines plain line-level LRC into natural word-level karaoke segments by combining:
 * 1. Multilingual phonetic weighting (CJK soft particles vs sustain tails, English syllable count,
 *    Japanese kana/kanji, and punctuation breathing pauses).
 * 2. Effective singing-window trimming (removes leading/trailing instrumental interludes).
 * 3. Smooth, jitter-clamped modulation from a vocal-band energy envelope when available.
 */
object LinguisticProsodyEstimator {

    private val SOFT_CJK_PARTICLES = setOf(
        '的', '了', '着', '过', '地', '得', '呢', '吧', '吗', '啊', '呀', '嘛', '哦', '噢', '啦', '呗'
    )
    private val PAUSE_PUNCTUATION = setOf(',', '，', '、', ';', '；', ':', '：', '。', '.', '!', '！', '?', '？', '—', '…')
    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u', 'y')

    private const val SOFT_WEIGHT = 0.58f
    private const val BASE_WEIGHT = 1.0f
    private const val PHRASE_TAIL_BOOST = 1.45f
    private const val ENGLISH_SYLLABLE_WEIGHT = 0.95f
    private const val PUNCTUATION_PAUSE_MS = 110L
    private const val SPACE_PAUSE_MS = 55L
    private const val MAX_MS_PER_WEIGHT = 680f
    private const val MIN_WINDOW_MS = 350L
    private const val MIN_TOKEN_MS = 45L
    private const val MAX_LEAD_TRIM_MS = 600L
    private const val MAX_LEAD_TRIM_FRACTION = 0.22f
    private const val ENERGY_FLOOR_RATIO = 0.22f
    private const val MIN_DYNAMIC_VARIANCE = 0.008f
    private const val MODULATION_MIN = 0.65f
    private const val MODULATION_MAX = 1.75f

    private data class ProsodyToken(
        val text: String,
        val charStart: Int,
        val charEndExclusive: Int,
        val weight: Float,
        val trailingPauseMs: Long = 0L
    )

    fun estimateAll(lines: List<LrcLine>, trackDurationMs: Long = 0L, envelope: VocalEnvelope? = null): List<LrcLine> {
        if (lines.isEmpty()) return lines
        val timeline = LyricsTimeline(lines)
        return timeline.lines.mapIndexed { index, line ->
            // Tier 0 guard: never overwrite authoritative native word-synced timing.
            if (!line.words.isNullOrEmpty()) {
                line
            } else {
                val lineEndMs = timeline.lineEndMs(index, trackDurationMs)
                val estimated = estimateLineWords(line, lineEndMs, envelope)
                if (estimated.isEmpty()) line else line.copy(words = estimated)
            }
        }
    }

    fun estimateLineWords(line: LrcLine, lineEndMs: Long, envelope: VocalEnvelope? = null): List<WordSegment> {
        val text = line.text
        if (text.isBlank()) return emptyList()
        val rawSpanMs = (lineEndMs - line.timestamp).coerceAtLeast(MIN_WINDOW_MS)
        val tokens = tokenizeWithProsody(text)
        if (tokens.isEmpty()) return emptyList()

        val totalWeight = tokens.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(0.1f)
        val rawPauseTotal = tokens.sumOf { it.trailingPauseMs }
        val (singStartMs, singEndMs) = resolveSingingWindow(
            lineStartMs = line.timestamp,
            lineEndMs = line.timestamp + rawSpanMs,
            totalWeight = totalWeight,
            totalPauseMs = rawPauseTotal,
            envelope = envelope
        )
        val activeSpanMs = (singEndMs - singStartMs).coerceAtLeast(MIN_WINDOW_MS)
        val modulatedWeights = modulateWeightsWithEnvelope(tokens, singStartMs, singEndMs, envelope)

        val pauseBudgetMs = min(rawPauseTotal, (activeSpanMs * 0.25f).toLong())
        val pauseScale = if (rawPauseTotal > 0L) pauseBudgetMs.toFloat() / rawPauseTotal else 0f
        val speechBudgetMs = (activeSpanMs - pauseBudgetMs).coerceAtLeast(tokens.size * MIN_TOKEN_MS)
        val totalModWeight = modulatedWeights.sum().coerceAtLeast(0.1f)

        return buildSegments(
            tokens = tokens,
            weights = modulatedWeights,
            totalWeight = totalModWeight,
            singStartMs = singStartMs,
            singEndMs = singEndMs,
            speechBudgetMs = speechBudgetMs,
            pauseScale = pauseScale
        )
    }

    private fun buildSegments(
        tokens: List<ProsodyToken>,
        weights: FloatArray,
        totalWeight: Float,
        singStartMs: Long,
        singEndMs: Long,
        speechBudgetMs: Long,
        pauseScale: Float
    ): List<WordSegment> {
        val segments = ArrayList<WordSegment>(tokens.size)
        var cursorMs = singStartMs.toFloat()
        tokens.forEachIndexed { idx, token ->
            val tokenStartMs = cursorMs.toLong().coerceIn(singStartMs, singEndMs - 1L)
            val shareMs = (speechBudgetMs * (weights[idx] / totalWeight)).coerceAtLeast(MIN_TOKEN_MS.toFloat())
            val pauseMs = token.trailingPauseMs * pauseScale
            val isLast = idx == tokens.lastIndex
            val tokenEndMs = if (isLast) {
                singEndMs
            } else {
                (cursorMs + shareMs).toLong().coerceIn(tokenStartMs + 1L, singEndMs)
            }
            segments.add(
                WordSegment(
                    text = token.text,
                    timeMs = tokenStartMs,
                    charStart = token.charStart,
                    charEndExclusive = token.charEndExclusive,
                    durationMs = (tokenEndMs - tokenStartMs).coerceAtLeast(1L)
                )
            )
            cursorMs += shareMs + pauseMs
        }
        return segments
    }

    private fun tokenizeWithProsody(text: String): List<ProsodyToken> {
        val raw = mutableListOf<ProsodyToken>()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch.isWhitespace() -> {
                    attachPauseToLast(raw, SPACE_PAUSE_MS)
                    i++
                }
                ch in PAUSE_PUNCTUATION -> {
                    attachPauseToLast(raw, PUNCTUATION_PAUSE_MS)
                    i++
                }
                isLatinOrDigit(ch) -> {
                    val start = i
                    while (i < text.length && (isLatinOrDigit(text[i]) || text[i] == '\'' || text[i] == '-')) {
                        i++
                    }
                    val word = text.substring(start, i)
                    val syllables = estimateLatinSyllables(word)
                    raw.add(ProsodyToken(word, start, i, syllables * ENGLISH_SYLLABLE_WEIGHT))
                }
                isCjkOrKana(ch) -> {
                    val base = if (ch in SOFT_CJK_PARTICLES) SOFT_WEIGHT else BASE_WEIGHT
                    raw.add(ProsodyToken(ch.toString(), i, i + 1, base))
                    i++
                }
                else -> {
                    raw.add(ProsodyToken(ch.toString(), i, i + 1, SOFT_WEIGHT))
                    i++
                }
            }
        }
        if (raw.isEmpty()) return raw

        // Boost phrase-ending tokens (natural sustain / vibrato at clause or line end).
        return raw.mapIndexed { idx, token ->
            val isPhraseEnd = idx == raw.lastIndex || token.trailingPauseMs >= PUNCTUATION_PAUSE_MS
            if (isPhraseEnd && token.weight >= BASE_WEIGHT * 0.9f) {
                token.copy(weight = token.weight * PHRASE_TAIL_BOOST)
            } else {
                token
            }
        }
    }

    private fun attachPauseToLast(tokens: MutableList<ProsodyToken>, pauseMs: Long) {
        if (tokens.isEmpty()) return
        val last = tokens.last()
        tokens[tokens.lastIndex] = last.copy(trailingPauseMs = max(last.trailingPauseMs, pauseMs))
    }

    private fun resolveSingingWindow(
        lineStartMs: Long,
        lineEndMs: Long,
        totalWeight: Float,
        totalPauseMs: Long,
        envelope: VocalEnvelope?
    ): Pair<Long, Long> {
        val rawSpan = (lineEndMs - lineStartMs).coerceAtLeast(MIN_WINDOW_MS)
        val maxNaturalSpan = (totalWeight * MAX_MS_PER_WEIGHT + totalPauseMs).toLong().coerceAtLeast(MIN_WINDOW_MS)
        val cappedEndMs = lineStartMs + min(rawSpan, maxNaturalSpan)

        if (envelope == null || envelope.energies.isEmpty()) {
            return lineStartMs to cappedEndMs
        }

        val startIdx = envelope.frameIndexAt(lineStartMs)
        val endIdx = envelope.frameIndexAt(lineEndMs)
        if (startIdx < 0 || endIdx <= startIdx) return lineStartMs to cappedEndMs

        var peak = 0f
        var minVal = Float.MAX_VALUE
        for (idx in startIdx..endIdx) {
            val e = envelope.energies[idx]
            if (e > peak) peak = e
            if (e < minVal) minVal = e
        }
        if (peak <= 0.01f) return lineStartMs to cappedEndMs
        val threshold = minVal + (peak - minVal) * ENERGY_FLOOR_RATIO

        val maxLeadFrames = (
            min(MAX_LEAD_TRIM_MS, (rawSpan * MAX_LEAD_TRIM_FRACTION).toLong()) /
                envelope.frameDurationMs.coerceAtLeast(1)
            ).toInt()
        var firstActive = startIdx
        val leadLimit = min(endIdx, startIdx + maxLeadFrames)
        while (firstActive < leadLimit && envelope.energies[firstActive] < threshold) {
            firstActive++
        }

        var lastActive = endIdx
        while (lastActive > firstActive && envelope.energies[lastActive] < threshold) {
            lastActive--
        }

        val trimmedStart = (firstActive.toLong() * envelope.frameDurationMs).coerceIn(lineStartMs, cappedEndMs)
        val envEnd = ((lastActive + 1).toLong() * envelope.frameDurationMs).coerceIn(trimmedStart, lineEndMs)
        val finalEnd = min(envEnd, trimmedStart + maxNaturalSpan).coerceAtLeast(trimmedStart + MIN_WINDOW_MS)
        return trimmedStart to min(finalEnd, lineEndMs)
    }

    private fun modulateWeightsWithEnvelope(
        tokens: List<ProsodyToken>,
        singStartMs: Long,
        singEndMs: Long,
        envelope: VocalEnvelope?
    ): FloatArray {
        val base = FloatArray(tokens.size) { tokens[it].weight }
        if (envelope == null || envelope.energies.isEmpty() || tokens.size < 2) return base

        val span = (singEndMs - singStartMs).coerceAtLeast(1L)
        val totalBase = base.sum().coerceAtLeast(0.1f)
        val sampled = FloatArray(tokens.size)
        var acc = 0f
        for (i in tokens.indices) {
            val midFraction = (acc + base[i] * 0.5f) / totalBase
            val sampleMs = singStartMs + (span * midFraction).toLong()
            sampled[i] = envelope.energyAt(sampleMs)
            acc += base[i]
        }

        val mean = sampled.average().toFloat()
        if (mean <= 0.01f) return base
        var variance = 0f
        for (v in sampled) {
            val d = v - mean
            variance += d * d
        }
        variance /= sampled.size
        // Flat wall-of-sound (e.g., dense rock/EDM chorus): fall back cleanly to pure linguistic prior.
        if (variance < MIN_DYNAMIC_VARIANCE) return base

        val rawMod = FloatArray(tokens.size) { i ->
            val ratio = sqrt((sampled[i] / mean).coerceAtLeast(0.1f))
            ratio.coerceIn(MODULATION_MIN, MODULATION_MAX)
        }
        // 3-tap smoothing prevents abrupt speed jumps.
        return FloatArray(tokens.size) { i ->
            val prev = rawMod[max(0, i - 1)]
            val curr = rawMod[i]
            val next = rawMod[min(tokens.lastIndex, i + 1)]
            val smoothFactor = (prev * 0.25f + curr * 0.5f + next * 0.25f)
            base[i] * smoothFactor
        }
    }

    private fun estimateLatinSyllables(word: String): Int {
        val lower = word.lowercase().filter { it in 'a'..'z' }
        if (lower.isEmpty()) return 1
        var count = 0
        var prevVowel = false
        for (ch in lower) {
            val isV = ch in VOWELS
            if (isV && !prevVowel) count++
            prevVowel = isV
        }
        if (lower.endsWith("e") && count > 1 && !lower.endsWith("le")) count--
        return count.coerceAtLeast(1)
    }

    private fun isLatinOrDigit(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'

    private fun isCjkOrKana(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0x3040..0x30FF ||
            code in 0xAC00..0xD7AF
    }
}
