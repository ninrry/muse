package luzzr.muse.ui.screens.settings.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.healthcheck.AudioHealthProgress
import luzzr.muse.domain.model.MusicUsageStats
import luzzr.muse.domain.model.ReadAlongUsageStats
import luzzr.muse.domain.model.Song
import luzzr.muse.feature.settings.R
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens
import java.util.Locale

private data class LibraryDashboardSummary(
    val songCount: Int,
    val albumCount: Int,
    val artistCount: Int,
    val totalDurationMs: Long,
    val totalSizeBytes: Long
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardSection(
    songs: List<Song>,
    musicStats: MusicUsageStats,
    readAlongStats: ReadAlongUsageStats,
    audioHealthProgress: AudioHealthProgress?,
    onCheckAudioHealth: () -> Unit,
    onDismissAudioHealthResult: () -> Unit
) {
    SectionHeader(
        title = stringResource(R.string.settings_group_dashboard),
        icon = MuseIcons.GraphicEq
    )

    val librarySummary = remember(songs) {
        val albums = HashSet<String>(songs.size)
        val artists = HashSet<String>(songs.size)
        var totalDuration = 0L
        var totalSize = 0L
        for (song in songs) {
            albums.add(song.album)
            artists.add(song.artist)
            totalDuration += song.duration
            totalSize += song.size
        }
        LibraryDashboardSummary(
            songCount = songs.size,
            albumCount = albums.size,
            artistCount = artists.size,
            totalDurationMs = totalDuration,
            totalSizeBytes = totalSize
        )
    }

    // 1. 曲库总览徽章卡
    SettingsGroupCard {
        Text(
            stringResource(R.string.settings_stats),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(AppSpacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            StatBadge("${librarySummary.songCount}", stringResource(R.string.settings_songs), Modifier.weight(1f))
            StatBadge("${librarySummary.albumCount}", stringResource(R.string.settings_albums), Modifier.weight(1f))
            StatBadge("${librarySummary.artistCount}", stringResource(R.string.settings_artists), Modifier.weight(1f))
        }
        Spacer(Modifier.height(AppSpacing.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            val hours = librarySummary.totalDurationMs / 3_600_000
            val minutes = (librarySummary.totalDurationMs % 3_600_000) / 60_000
            val durationText = if (hours > 0) {
                stringResource(R.string.settings_hours_minutes, hours.toInt(), minutes.toInt())
            } else {
                stringResource(R.string.settings_minutes, minutes.toInt())
            }
            StatBadge(durationText, stringResource(R.string.settings_duration), Modifier.weight(1f))
            StatBadge(formatStorage(librarySummary.totalSizeBytes), stringResource(R.string.settings_storage), Modifier.weight(1f))
        }
    }

    Spacer(Modifier.height(AppSpacing.xxs))

    // 2. 收听与阅读时长 Tab 卡片
    var selectedTab by remember { mutableIntStateOf(0) }
    SettingsGroupCard {
        SecondaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clip(RoundedCornerShape(8.dp))
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(stringResource(R.string.settings_tab_music)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(stringResource(R.string.settings_tab_readalong)) }
            )
        }
        Spacer(Modifier.height(AppSpacing.md))
        if (selectedTab == 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem(formatUsageDuration(musicStats.totalListenedMs), stringResource(R.string.settings_music_total_listened))
                StatItem(formatUsageDuration(musicStats.todayListenedMs), stringResource(R.string.settings_music_today_listened))
            }
            Spacer(Modifier.height(AppSpacing.sm))
            HorizontalDivider()
            Spacer(Modifier.height(AppSpacing.sm))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem("${musicStats.playCount}", stringResource(R.string.settings_music_play_count))
                StatItem("${musicStats.listenedSongCount}", stringResource(R.string.settings_music_listened_songs))
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem(formatUsageDuration(readAlongStats.totalReadMs), stringResource(R.string.settings_readalong_total_read))
                StatItem(formatUsageDuration(readAlongStats.todayReadMs), stringResource(R.string.settings_readalong_today_read))
            }
            Spacer(Modifier.height(AppSpacing.sm))
            HorizontalDivider()
            Spacer(Modifier.height(AppSpacing.sm))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem(formatUsageDuration(readAlongStats.weekReadMs), stringResource(R.string.settings_readalong_week_read))
                StatItem(formatUsageDuration(readAlongStats.totalListenedMs), stringResource(R.string.settings_readalong_total_listened))
            }
        }
    }

    Spacer(Modifier.height(AppSpacing.xxs))

    // 3. 音频健康体检卡
    AudioHealthSection(audioHealthProgress, onCheckAudioHealth, onDismissAudioHealthResult)
}

@Composable
private fun AudioHealthSection(progress: AudioHealthProgress?, onCheck: () -> Unit, onDismissResult: () -> Unit) {
    SettingsGroupCard {
        Text(
            stringResource(R.string.settings_audio_health_title),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.settings_audio_health_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(AppSpacing.sm))
        when {
            progress == null -> {
                FilledTonalButton(
                    onClick = onCheck,
                    modifier = Modifier.fillMaxWidth(),
                    shape = MuseShapeTokens.Pill
                ) {
                    Icon(MuseIcons.Radar, contentDescription = null, modifier = Modifier.size(AppSpacing.md))
                    Spacer(Modifier.width(AppSpacing.xxs))
                    Text(stringResource(R.string.settings_audio_health_button))
                }
            }
            !progress.isFinished -> {
                Text(
                    stringResource(
                        R.string.settings_audio_health_progress,
                        progress.current,
                        progress.total
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                LinearProgressIndicator(
                    progress = { progress.current.toFloat() / progress.total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().padding(top = AppSpacing.xs)
                )
            }
            else -> {
                Text(
                    stringResource(
                        R.string.settings_audio_health_done,
                        progress.healthy,
                        progress.damaged,
                        progress.missing,
                        progress.unsupported
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
                val problemCount = progress.damaged + progress.missing + progress.unsupported
                if (problemCount > 0) {
                    Spacer(Modifier.height(AppSpacing.xs))
                    Text(
                        stringResource(R.string.settings_audio_health_advice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    progress.examples.forEach { example ->
                        Text(
                            "• $example",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(AppSpacing.sm))
                FilledTonalButton(
                    onClick = onDismissResult,
                    modifier = Modifier.align(Alignment.End),
                    shape = MuseShapeTokens.Pill
                ) {
                    Text(stringResource(R.string.settings_close))
                }
            }
        }
    }
}

private fun formatUsageDuration(durationMs: Long): String {
    val minutes = durationMs / 60_000L
    val hours = minutes / 60L
    return when {
        hours > 0L -> "${hours}小时${minutes % 60L}分钟"
        durationMs > 0L && minutes == 0L -> "不足1分钟"
        else -> "${minutes}分钟"
    }
}

private fun formatStorage(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes >= 1_073_741_824 -> String.format(Locale.getDefault(), "%.1f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> String.format(Locale.getDefault(), "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1_024 -> String.format(Locale.getDefault(), "%.1f KB", bytes / 1_024.0)
    else -> "$bytes B"
}
