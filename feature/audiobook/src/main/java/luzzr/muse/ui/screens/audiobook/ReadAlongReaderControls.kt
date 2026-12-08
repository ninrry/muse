package luzzr.muse.ui.screens.audiobook

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.model.ReadAlongTheme
import luzzr.muse.feature.audiobook.R
import luzzr.muse.ui.components.MuseProgressSlider
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.DarkBackground
import luzzr.muse.ui.theme.DarkPrimary
import luzzr.muse.ui.theme.DarkSurfaceContainer
import luzzr.muse.ui.theme.LightBackground
import luzzr.muse.ui.theme.LightPrimary
import luzzr.muse.ui.theme.LightSurfaceContainerLow
import luzzr.muse.ui.theme.LocalMuseDarkTheme
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens
import luzzr.muse.ui.theme.OnDarkBackground
import luzzr.muse.ui.theme.OnDarkSurfaceVariant
import luzzr.muse.ui.theme.OnLightBackground
import luzzr.muse.ui.theme.OnLightSurfaceVariant
import java.util.Locale
import kotlin.math.roundToInt

internal data class ReadAlongChromePalette(
    val background: Color,
    val surface: Color,
    val content: Color,
    val secondary: Color,
    val accent: Color
)

internal fun ReadAlongTheme.resolve(appDarkTheme: Boolean): ReadAlongTheme = when (this) {
    ReadAlongTheme.SYSTEM -> if (appDarkTheme) ReadAlongTheme.NIGHT else ReadAlongTheme.PAPER
    else -> this
}

internal fun ReadAlongTheme.isDark(appDarkTheme: Boolean): Boolean = resolve(appDarkTheme) == ReadAlongTheme.NIGHT

internal fun ReadAlongTheme.chromePalette(appDarkTheme: Boolean = false): ReadAlongChromePalette = when (resolve(appDarkTheme)) {
    ReadAlongTheme.PAPER, ReadAlongTheme.SYSTEM -> ReadAlongChromePalette(
        background = LightBackground,
        surface = LightSurfaceContainerLow,
        content = OnLightBackground,
        secondary = OnLightSurfaceVariant,
        accent = LightPrimary
    )
    ReadAlongTheme.SEPIA -> ReadAlongChromePalette(
        background = Color(0xFFF1E6D0),
        surface = Color(0xFFE9D9BB),
        content = Color(0xFF4B4033),
        secondary = Color(0xFF7B6A55),
        accent = Color(0xFF9B6E42)
    )
    ReadAlongTheme.NIGHT -> ReadAlongChromePalette(
        background = DarkBackground,
        surface = DarkSurfaceContainer,
        content = OnDarkBackground,
        secondary = OnDarkSurfaceVariant,
        accent = DarkPrimary
    )
}

@Composable
internal fun readerChromePalette(theme: ReadAlongTheme): ReadAlongChromePalette {
    val appDarkTheme = LocalMuseDarkTheme.current
    return remember(theme, appDarkTheme) { theme.chromePalette(appDarkTheme) }
}

@Composable
internal fun ReadAlongControls(
    state: ReadAlongReaderUiState,
    sleepRemainingMs: Long?,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    canPrevious: Boolean,
    canNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val duration = state.playbackDurationMs
    val position = state.playbackPositionMs.coerceIn(0L, duration.coerceAtLeast(0L))
    val book = state.book
    val chapter = state.chapterData?.chapter
    val chrome = readerChromePalette(state.settings.theme)
    Surface(
        color = chrome.surface.copy(alpha = 0.96f),
        contentColor = chrome.content,
        tonalElevation = 0.dp,
        shape = MuseShapeTokens.Sheet
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.xs)
        ) {
            if (book != null && chapter != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        MuseIcons.GraphicEq,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = chrome.accent
                    )
                    Spacer(Modifier.width(AppSpacing.xxs))
                    Text(
                        text = stringResource(
                            R.string.readalong_chapter_listening,
                            book.readingChapterOrdinal(chapter.index) ?: (chapter.index + 1).coerceAtLeast(1),
                            book.readingChapterCount
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = chrome.secondary
                    )
                    Spacer(Modifier.width(AppSpacing.sm))
                    state.remainingMinutes?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                MuseIcons.HourglassEmpty,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = chrome.secondary
                            )
                            Spacer(Modifier.width(AppSpacing.xxs))
                            Text(
                                text = stringResource(R.string.readalong_reader_remaining_minutes, it),
                                style = MaterialTheme.typography.labelSmall,
                                color = chrome.secondary
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        onClick = onCycleSpeed,
                        shape = MuseShapeTokens.Pill,
                        color = chrome.background.copy(alpha = 0.72f)
                    ) {
                        Text(
                            text = stringResource(
                                R.string.readalong_speed_badge,
                                state.settings.playbackSpeed.formatOneDecimal()
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = chrome.content,
                            modifier = Modifier.padding(horizontal = AppSpacing.xs, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.width(AppSpacing.xxs))
                    Surface(
                        onClick = onOpenSleepTimer,
                        shape = MuseShapeTokens.Pill,
                        color = if (sleepRemainingMs != null) {
                            chrome.accent.copy(alpha = 0.18f)
                        } else {
                            chrome.background.copy(alpha = 0.72f)
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = AppSpacing.xs, vertical = 4.dp)
                        ) {
                            Icon(
                                MuseIcons.Timer,
                                contentDescription = stringResource(R.string.readalong_sleep_timer_title),
                                modifier = Modifier.size(12.dp),
                                tint = if (sleepRemainingMs != null) chrome.accent else chrome.secondary
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = sleepRemainingMs?.let(::formatDuration)
                                    ?: stringResource(R.string.readalong_sleep_timer),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sleepRemainingMs != null) chrome.accent else chrome.content
                            )
                        }
                    }
                }
                Spacer(Modifier.height(AppSpacing.xxs))
            }
            if (duration > 0L) {
                var draggingFraction by remember(duration, chapter?.id) { mutableStateOf<Float?>(null) }
                val activeFraction = draggingFraction ?: (position.toFloat() / duration.toFloat())
                val displayPosition = draggingFraction?.let { (it * duration).roundToInt().toLong() } ?: position
                MuseProgressSlider(
                    value = activeFraction,
                    onValueChange = { value -> draggingFraction = value.coerceIn(0f, 1f) },
                    onValueChangeFinished = {
                        val pending = draggingFraction
                        draggingFraction = null
                        if (pending != null) {
                            onSeek((pending * duration).roundToInt().toLong())
                        }
                    },
                    onValueChangeCancel = { draggingFraction = null },
                    activeColor = chrome.accent,
                    inactiveColor = chrome.secondary.copy(alpha = 0.28f),
                    thumbColor = chrome.accent,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatDuration(displayPosition), style = MaterialTheme.typography.labelSmall, color = chrome.secondary)
                    Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall, color = chrome.secondary)
                }
            } else {
                Text(
                    text = stringResource(R.string.readalong_reader_no_audio),
                    style = MaterialTheme.typography.labelSmall,
                    color = chrome.secondary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = { onSeek((position - 10_000L).coerceAtLeast(0L)) }, enabled = duration > 0) {
                    Icon(
                        MuseIcons.Replay10,
                        contentDescription = stringResource(R.string.readalong_action_seek_back),
                        tint = chrome.content
                    )
                }
                IconButton(onClick = onPrevious, enabled = canPrevious) {
                    Icon(
                        MuseIcons.SkipPrevious,
                        contentDescription = stringResource(R.string.readalong_action_prev_chapter),
                        tint = chrome.content
                    )
                }
                val hasAudio = !chapter?.audioPath.isNullOrBlank()
                Surface(
                    onClick = { if (hasAudio) onTogglePlay() },
                    shape = CircleShape,
                    color = if (hasAudio) chrome.accent else chrome.secondary.copy(alpha = 0.22f)
                ) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (state.isPlaying) MuseIcons.Pause else MuseIcons.Play,
                            contentDescription = if (state.isPlaying) {
                                stringResource(R.string.readalong_action_pause)
                            } else {
                                stringResource(R.string.readalong_action_play)
                            },
                            tint = if (hasAudio) chrome.background else chrome.secondary
                        )
                    }
                }
                IconButton(
                    onClick = onNext,
                    enabled = canNext
                ) {
                    Icon(
                        MuseIcons.SkipNext,
                        contentDescription = stringResource(R.string.readalong_action_next_chapter),
                        tint = chrome.content
                    )
                }
                IconButton(onClick = { onSeek((position + 10_000L).coerceAtMost(duration)) }, enabled = duration > 0) {
                    Icon(
                        MuseIcons.Forward10,
                        contentDescription = stringResource(R.string.readalong_action_seek_forward),
                        tint = chrome.content
                    )
                }
            }
        }
    }
}

internal fun formatDuration(value: Long): String {
    val totalSeconds = (value / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }
}

internal fun Float.formatOneDecimal(): String = String.format(Locale.getDefault(), "%.1f", this)
