package luzzr.muse.ui.screens.library.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.model.Album
import luzzr.muse.domain.model.Artist
import luzzr.muse.domain.model.Song
import luzzr.muse.feature.library.R
import luzzr.muse.ui.animation.MotionDuration
import luzzr.muse.ui.animation.MotionEasing
import luzzr.muse.ui.components.AlbumArtThumbnail
import luzzr.muse.ui.components.LocalReduceMotion
import luzzr.muse.ui.components.MuseDualActionRow
import luzzr.muse.ui.components.MusePrimaryAction
import luzzr.muse.ui.components.SongListItem
import luzzr.muse.ui.screens.library.tabs.AlbumListTab
import luzzr.muse.ui.screens.library.tabs.ArtistListTab
import luzzr.muse.ui.screens.library.tabs.SongListTab
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.MuseDimens
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens

@Composable
fun LibraryContent(
    selectedTab: Int,
    songs: List<Song>,
    albums: List<Album>,
    artists: List<Artist>,
    currentSongId: Long?,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShareSong: (Song) -> Unit,
    onSearchMetadata: (Song) -> Unit,
    onEditMetadata: (Song) -> Unit,
    onDeleteSong: (Song) -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onShowAlbumSongs: (Album) -> Unit,
    onShowArtistSongs: (Artist) -> Unit,
    modifier: Modifier = Modifier,
    isAudioPlaying: Boolean = false,
    // Selection mode parameters
    isSelectionMode: Boolean = false,
    selectedSongIds: Set<Long> = emptySet(),
    onEnterSelectionMode: () -> Unit = {},
    onToggleSelection: (Long) -> Unit = {},
    onExitSelectionMode: () -> Unit = {},
    onAddSelectedToPlaylist: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onFetchLyricsForSelected: () -> Unit = {},
    lyricsFetchProgress: Pair<Int, Int>? = null,
    sortType: luzzr.muse.domain.model.SortType = luzzr.muse.domain.model.SortType.TITLE_ASC,
    isSearching: Boolean = false
) {
    val reduceMotion = LocalReduceMotion.current
    val bgColor = MaterialTheme.colorScheme.background
    Box(modifier = modifier) {
        AnimatedContent(
            targetState = selectedTab,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = if (reduceMotion) {
                { EnterTransition.None togetherWith ExitTransition.None }
            } else {
                {
                    val enterMs = MotionDuration.medium2
                    val exitMs = MotionDuration.medium1
                    if (targetState > initialState) {
                        (
                            slideInHorizontally(
                                initialOffsetX = { it / 4 },
                                animationSpec = tween(enterMs, easing = MotionEasing.emphasizedDecelerate)
                            ) + fadeIn(tween(enterMs))
                            ).togetherWith(
                            slideOutHorizontally(
                                targetOffsetX = { -it / 5 },
                                animationSpec = tween(exitMs, easing = MotionEasing.accelerate)
                            ) + fadeOut(tween(exitMs))
                        )
                    } else {
                        (
                            slideInHorizontally(
                                initialOffsetX = { -it / 4 },
                                animationSpec = tween(enterMs, easing = MotionEasing.emphasizedDecelerate)
                            ) + fadeIn(tween(enterMs))
                            ).togetherWith(
                            slideOutHorizontally(
                                targetOffsetX = { it / 5 },
                                animationSpec = tween(exitMs, easing = MotionEasing.accelerate)
                            ) + fadeOut(tween(exitMs))
                        )
                    }
                }
            },
            label = "tab_content"
        ) { tab ->
            when (tab) {
                0 -> SongListTab(
                    songs = songs,
                    currentSongId = currentSongId,
                    isAudioPlaying = isAudioPlaying,
                    onPlaySongs = onPlaySongs,
                    onShareSong = onShareSong,
                    onSearchMetadata = onSearchMetadata,
                    onEditMetadata = onEditMetadata,
                    onDeleteSong = onDeleteSong,
                    onAddToPlaylist = onAddToPlaylist,
                    isSelectionMode = isSelectionMode,
                    selectedSongIds = selectedSongIds,
                    onEnterSelectionMode = onEnterSelectionMode,
                    onToggleSelection = onToggleSelection,
                    onExitSelectionMode = onExitSelectionMode,
                    onAddSelectedToPlaylist = onAddSelectedToPlaylist,
                    onSelectAll = onSelectAll,
                    onFetchLyricsForSelected = onFetchLyricsForSelected,
                    lyricsFetchProgress = lyricsFetchProgress,
                    sortType = sortType,
                    isSearching = isSearching
                )
                1 -> AlbumListTab(albums, onShowAlbumSongs, isSearching = isSearching)
                2 -> ArtistListTab(artists, onShowArtistSongs, isSearching = isSearching)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0f to bgColor,
                        0.45f to bgColor.copy(alpha = 0.72f),
                        1f to Color.Transparent
                    )
                )
        )
    }
}

@Composable
fun LibraryDetailPanel(
    albumDetail: Pair<Album, List<Song>>?,
    artistDetail: Pair<Artist, List<Song>>?,
    currentSong: Song?,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShuffleSongs: (List<Song>) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        albumDetail != null -> {
            val (album, songs) = albumDetail
            DetailTrackPane(
                title = album.title,
                subtitle = album.artist,
                metaLine = stringResource(R.string.library_song_count, songs.size),
                artworkUri = album.artworkUri,
                songs = songs,
                currentSongId = currentSong?.id,
                onPlaySongs = onPlaySongs,
                onShuffleSongs = onShuffleSongs,
                modifier = modifier
            )
        }
        artistDetail != null -> {
            val (artist, songs) = artistDetail
            DetailTrackPane(
                title = artist.name,
                subtitle = "",
                metaLine = stringResource(R.string.library_artist_summary, artist.songCount, artist.albumCount),
                artworkUri = songs.firstOrNull()?.artworkUri,
                songs = songs,
                currentSongId = currentSong?.id,
                onPlaySongs = onPlaySongs,
                onShuffleSongs = onShuffleSongs,
                modifier = modifier
            )
        }
        else -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(AppSpacing.xlg),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
                ) {
                    Icon(
                        imageVector = MuseIcons.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(AppSpacing.xxxlg),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                    )
                    if (currentSong != null) {
                        ElevatedCard(
                            shape = MuseShapeTokens.Item,
                            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 0.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(AppSpacing.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AlbumArtThumbnail(
                                    artworkUri = currentSong.artworkUri,
                                    placeholder = currentSong.title.take(1).uppercase(),
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(Modifier.width(AppSpacing.sm))
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    Text(
                                        text = stringResource(R.string.library_now_playing),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = currentSong.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = currentSong.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.library_detail_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailTrackPane(
    title: String,
    subtitle: String,
    metaLine: String,
    artworkUri: String?,
    songs: List<Song>,
    currentSongId: Long?,
    onPlaySongs: (List<Song>, Int) -> Unit,
    onShuffleSongs: (List<Song>) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = AppSpacing.md)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = AppSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(AppSpacing.md))
            ) {
                AlbumArtThumbnail(
                    artworkUri = artworkUri,
                    placeholder = title.take(1).uppercase(),
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(AppSpacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(AppSpacing.sm))
                MuseDualActionRow(
                    primary = MusePrimaryAction(
                        label = stringResource(R.string.library_play_all),
                        icon = MuseIcons.Play,
                        onClick = { if (songs.isNotEmpty()) onPlaySongs(songs, 0) }
                    ),
                    secondary = MusePrimaryAction(
                        label = stringResource(R.string.library_shuffle),
                        icon = MuseIcons.Shuffle,
                        onClick = { onShuffleSongs(songs) }
                    )
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = AppSpacing.xs)
        ) {
            itemsIndexed(
                items = songs,
                key = { _, song -> song.id }
            ) { index, song ->
                SongListItem(
                    song = song,
                    isPlaying = currentSongId == song.id,
                    onClick = { onPlaySongs(songs, index) },
                    artworkSize = MuseDimens.ArtworkSizeSmall
                )
            }
            item { Spacer(Modifier.height(MuseDimens.MiniPlayerClearance)) }
        }
    }
}
