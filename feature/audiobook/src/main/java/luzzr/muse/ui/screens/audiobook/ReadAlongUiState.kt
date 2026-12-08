package luzzr.muse.ui.screens.audiobook

import luzzr.muse.domain.model.ReadAlongBook
import luzzr.muse.domain.model.ReadAlongChapterData
import luzzr.muse.domain.model.ReadAlongFontFamily
import luzzr.muse.domain.model.ReadAlongFontWeight
import luzzr.muse.domain.model.ReadAlongMarker
import luzzr.muse.domain.model.ReadAlongPagerMode
import luzzr.muse.domain.model.ReadAlongProgress
import luzzr.muse.domain.model.ReadAlongSearchHit
import luzzr.muse.domain.model.ReadAlongSettings
import luzzr.muse.domain.model.ReadAlongTheme

data class ReadAlongShelfUiState(
    val isImporting: Boolean = false,
    val importedBook: ReadAlongBook? = null,
    val warnings: List<String> = emptyList(),
    val error: String? = null
)

data class ReadAlongReaderUiState(
    val book: ReadAlongBook? = null,
    val chapterData: ReadAlongChapterData? = null,
    val textIndex: luzzr.muse.domain.model.ReadAlongTextIndex? = null,
    val lastMarker: ReadAlongMarker? = null,
    val progress: ReadAlongProgress = ReadAlongProgress(bookId = ""),
    val settings: ReadAlongSettingsState = ReadAlongSettingsState(),
    val playbackPositionMs: Long = 0L,
    val playbackDurationMs: Long = 0L,
    val activeUnitIndex: Int = -1,
    val activeSentenceIndex: Int = -1,
    val requestedTextRange: IntRange? = null,
    val requestedFragment: String? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val searchActive: Boolean = false,
    val searchResults: List<ReadAlongSearchHit> = emptyList(),
    val remainingMinutes: Int? = null
)

data class ReadAlongSettingsState(
    val fontScale: Float = 1f,
    val lineHeightScale: Float = 1.6f,
    val fontFamily: ReadAlongFontFamily = ReadAlongFontFamily.BOOK,
    val fontWeight: ReadAlongFontWeight = ReadAlongFontWeight.REGULAR,
    val paragraphSpacing: Float = 1f,
    val pagerMode: ReadAlongPagerMode = ReadAlongPagerMode.SCROLL,
    val theme: ReadAlongTheme = ReadAlongTheme.SYSTEM,
    val autoFollow: Boolean = true,
    val playbackSpeed: Float = 1f
)

internal fun ReadAlongSettingsState.toDomainSettings(): ReadAlongSettings = ReadAlongSettings(
    fontScale = fontScale,
    lineHeightScale = lineHeightScale,
    fontFamily = fontFamily,
    fontWeight = fontWeight,
    paragraphSpacing = paragraphSpacing,
    pagerMode = pagerMode,
    theme = theme,
    autoFollow = autoFollow,
    playbackSpeed = playbackSpeed
)

internal fun settingsFrom(progress: ReadAlongProgress): ReadAlongSettingsState = ReadAlongSettingsState(
    fontScale = progress.fontScale,
    lineHeightScale = progress.lineHeightScale,
    fontFamily = progress.fontFamily,
    fontWeight = progress.fontWeight,
    paragraphSpacing = progress.paragraphSpacing,
    pagerMode = progress.pagerMode,
    theme = progress.theme,
    autoFollow = progress.autoFollow,
    playbackSpeed = progress.playbackSpeed
)

internal fun sentenceForUnit(data: ReadAlongChapterData, unitIndex: Int) = if (unitIndex < 0) {
    null
} else {
    run {
        var cursor = 0
        for (sentence in data.sentences) {
            if (unitIndex < cursor + sentence.units.size) return@run sentence
            cursor += sentence.units.size
        }
        null
    }
}

internal fun findActiveSentence(data: ReadAlongChapterData, positionMs: Long): Int =
    data.sentences.indexOfFirst { positionMs >= it.chapterStartMs && positionMs < it.chapterEndMs }
        .takeIf { it >= 0 }
        ?: data.sentences.indexOfLast { positionMs >= it.chapterStartMs }
            .takeIf { it >= 0 }
        ?: -1

internal fun estimateRemainingMinutes(
    book: ReadAlongBook?,
    progress: ReadAlongProgress,
    positionMs: Long = progress.audioPositionMs,
    durationMs: Long = 0L
): Int? {
    val chapters = book?.chapters ?: return null
    val totalChars = chapters.sumOf { it.sourceChars }
    if (totalChars <= 0) return null
    val currentIndex = progress.chapterIndex.coerceIn(0, chapters.lastIndex)
    val chapter = chapters[currentIndex]
    val subsequentChars = chapters.drop(currentIndex + 1).sumOf { it.sourceChars.coerceAtLeast(0) }
    val chapterChars = chapter.sourceChars.coerceAtLeast(0)
    val speed = progress.playbackSpeed.coerceIn(0.5f, 3.0f).toDouble()
    val effectiveDuration = durationMs.coerceAtLeast(chapter.audioDurationMs).coerceAtLeast(0L)
    val currentRemainingMs = if (effectiveDuration > 0L) {
        (effectiveDuration - positionMs.coerceIn(0L, effectiveDuration)).toDouble() / speed
    } else {
        val ratio = if (progress.pagerMode == ReadAlongPagerMode.PAGED) {
            progress.pageProgress.coerceIn(0f, 1f)
        } else {
            progress.scrollProgress.coerceIn(0f, 1f)
        }
        ((chapterChars * (1.0 - ratio)) / (400.0 * speed)) * 60_000.0
    }
    val subsequentDurationMs = chapters.drop(currentIndex + 1).sumOf { it.audioDurationMs.coerceAtLeast(0L) }
    val subsequentRemainingMs = if (subsequentDurationMs > 0L) {
        subsequentDurationMs.toDouble() / speed
    } else {
        (subsequentChars.toDouble() / (400.0 * speed)) * 60_000.0
    }
    return ((currentRemainingMs + subsequentRemainingMs) / 60_000.0).toInt().coerceAtLeast(0)
}
