package luzzr.muse.ui.screens.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.model.Song
import luzzr.muse.feature.player.R
import luzzr.muse.ui.components.AlbumArtThumbnail
import luzzr.muse.ui.components.MuseBottomSheet
import luzzr.muse.ui.components.MuseSheetSpacer
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.MuseDimens
import luzzr.muse.ui.theme.MuseShapeTokens

/**
 * Bottom sheet displaying the current playback queue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(playlist: List<Song>, currentSong: Song?, onPlaySong: (Int) -> Unit, onDismiss: () -> Unit) {
    val sheetTitle = if (playlist.isNotEmpty()) {
        stringResource(R.string.player_queue_title_count, playlist.size)
    } else {
        stringResource(R.string.player_queue)
    }
    MuseBottomSheet(
        onDismiss = onDismiss,
        title = sheetTitle
    ) {
        if (playlist.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MuseDimens.QueueSheetEmptyHeight),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.player_queue_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val currentIndex = playlist.indexOfFirst { it.id == currentSong?.id }
            val listState = rememberLazyListState()
            LaunchedEffect(currentIndex, playlist.size) {
                if (currentIndex >= 0) {
                    listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xxxs)
            ) {
                itemsIndexed(
                    items = playlist,
                    key = { index, item -> "${item.id}_$index" },
                    contentType = { _, _ -> "queue_item" }
                ) { index, item ->
                    val isCurrent = item.id == currentSong?.id
                    Surface(
                        onClick = { onPlaySong(index) },
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = MuseShapeTokens.Item
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs)
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtThumbnail(
                                artworkUri = item.artworkUri,
                                placeholder = item.title.take(1).uppercase(),
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.width(AppSpacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(AppSpacing.xs))
                            Text(
                                item.formattedDuration,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        MuseSheetSpacer()
    }
}
