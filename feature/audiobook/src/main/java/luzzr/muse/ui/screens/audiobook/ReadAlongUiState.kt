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
    val theme: ReadAlongTheme = ReadAlongTheme.PAPER,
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
    val totalChars = book?.chapters?.sumOf { it.sourceChars } ?: return null
    if (totalChars <= 0) return null
    val chapter = book.chapters.getOrNull(progress.chapterIndex) ?: return null
    val remainingChars = chapter.sourceChars.coerceAtLeast(0)
    val effective = durationMs.coerceAtLeast(chapter.audioDurationMs).coerceAtLeast(0L)
    if (effective <= 0L || positionMs <= 0L) {
        // crude estimate: 400 chars / min
        return (remainingChars / 400).coerceAtLeast(0)
    }
    val charsPerMs = chapter.sourceChars.toDouble() / effective.toDouble()
    val remainingMs = ((remainingChars - positionMs * charsPerMs) / charsPerMs).coerceAtLeast(0.0)
    return (remainingMs / 60_000.0).toInt().coerceAtLeast(0)
}
