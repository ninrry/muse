package luzzr.muse.ui.screens.library

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import luzzr.muse.domain.model.Song
import luzzr.muse.feature.library.R
import luzzr.muse.ui.screens.library.components.LibraryContent
import luzzr.muse.ui.screens.library.components.LibraryDetailPanel
import luzzr.muse.ui.screens.library.components.LibraryTabs
import luzzr.muse.ui.state.asString
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.WindowSize
import luzzr.muse.ui.theme.currentWindowSize
import kotlinx.coroutines.flow.collectLatest

@Composable
fun LibraryRoute(
    viewModel: LibraryViewModel,
    showSearch: Boolean,
    scaffoldPadding: PaddingValues,
    innerPadding: PaddingValues,
    onSelectionModeChange: (Boolean) -> Unit = {}
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val filteredAlbums by viewModel.filteredAlbums.collectAsStateWithLifecycle()
    val filteredArtists by viewModel.filteredArtists.collectAsStateWithLifecycle()
    val albumDetail by viewModel.albumDetail.collectAsStateWithLifecycle()
    val artistDetail by viewModel.artistDetail.collectAsStateWithLifecycle()
    val currentSortType by viewModel.sortType.collectAsStateWithLifecycle()
    val currentSong by viewModel.currentSong.collectAsStateWithLifecycle()
    val isAudioPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Selection mode state
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val lyricsFetchProgress by viewModel.lyricsFetchProgress.collectAsStateWithLifecycle()
    val batchMessage by viewModel.batchMessage.collectAsStateWithLifecycle()
    val selectedSongIds by viewModel.selectedSongIds.collectAsStateWithLifecycle()

    LaunchedEffect(isSelectionMode) {
        onSelectionModeChange(isSelectionMode)
    }
    DisposableEffect(Unit) {
        onDispose { onSelectionModeChange(false) }
    }

    var subTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val isSearching = searchQuery.isNotBlank()

    LaunchedEffect(viewModel, context) {
        viewModel.uiEffect.collectLatest { effect ->
            when (effect) {
                is LibraryUiEffect.ShowSnackbar -> snackbarHostState.showSnackbar(effect.message.asString(context))
            }
        }
    }

    val currentBatchMessage = batchMessage
    val batchDisplayMessage = if (currentBatchMessage == null) {
        null
    } else {
        when {
            currentBatchMessage.startsWith("done:") -> {
                val values = currentBatchMessage.removePrefix("done:").split(':').mapNotNull { it.toIntOrNull() }
                if (values.size == 3) {
                    stringResource(R.string.lyrics_batch_done, values[0], values[1], values[2])
                } else {
                    currentBatchMessage
                }
            }
            currentBatchMessage.startsWith("skip_all:") -> {
                val skipped = currentBatchMessage.removePrefix("skip_all:").toIntOrNull() ?: 0
                stringResource(R.string.lyrics_batch_done, 0, skipped, 0)
            }
            else -> currentBatchMessage
        }
    }
    LaunchedEffect(currentBatchMessage, batchDisplayMessage) {
        val displayMessage = batchDisplayMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(displayMessage)
        viewModel.clearBatchMessage()
    }

    val windowSize = currentWindowSize()

    Box(modifier = Modifier.fillMaxSize()) {
        when (windowSize) {
            WindowSize.Medium, WindowSize.Expanded -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(scaffoldPadding)
                        .padding(bottom = innerPadding.calculateBottomPadding())
                ) {
                    Column(modifier = Modifier.weight(0.4f).fillMaxSize()) {
                        val activeSongs = if (isSearching) searchResults else songs
                        LibraryTabs(
                            selectedTab = subTab,
                            onTabSelected = { index ->
                                subTab = index
                                if (index == 1 || index == 2) viewModel.refreshStats()
                            },
                            currentSortType = currentSortType,
                            onSortChange = viewModel::cycleSortType,
                            songCount = activeSongs.size,
                            searchQuery = searchQuery,
                            onSearchQueryChange = viewModel::search,
                            showSearch = showSearch,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = luzzr.muse.ui.theme.MuseDimens.ScreenPaddingH,
                                    end = luzzr.muse.ui.theme.MuseDimens.ScreenPaddingH,
                                    top = AppSpacing.xs,
                                    bottom = AppSpacing.xxs
                                )
                        )

                        LibraryContent(
                            selectedTab = subTab,
                            songs = activeSongs,
                            albums = filteredAlbums,
                            artists = filteredArtists,
                            currentSongId = currentSong?.id,
                            isAudioPlaying = isAudioPlaying,
                            onPlaySongs = viewModel::playSongs,
                            onShareSong = { shareSongFile(context, it) },
                            onSearchMetadata = viewModel::requestSearchMetadata,
                            onEditMetadata = viewModel::requestRenameSong,
                            onDeleteSong = viewModel::requestDeleteSong,
                            onAddToPlaylist = viewModel::requestAddToPlaylist,
                            onShowAlbumSongs = viewModel::showAlbumSongs,
                            onShowArtistSongs = viewModel::showArtistSongs,
                            isSelectionMode = isSelectionMode,
                            selectedSongIds = selectedSongIds,
                            onEnterSelectionMode = viewModel::enterSelectionMode,
                            onToggleSelection = viewModel::toggleSongSelection,
                            onExitSelectionMode = viewModel::exitSelectionMode,
                            onAddSelectedToPlaylist = viewModel::requestAddSelectedToPlaylist,
                            onSelectAll = viewModel::selectAllSongs,
                            onFetchLyricsForSelected = viewModel::fetchLyricsForSelected,
                            lyricsFetchProgress = lyricsFetchProgress,
                            sortType = currentSortType,
                            isSearching = isSearching,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    LibraryDetailPanel(
                        albumDetail = albumDetail,
                        artistDetail = artistDetail,
                        currentSong = currentSong,
                        onPlaySongs = viewModel::playSongs,
                        onShuffleSongs = viewModel::playShuffled,
                        modifier = Modifier.weight(0.6f)
                    )
                }
            }
            WindowSize.Compact -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = scaffoldPadding.calculateBottomPadding())
                ) {
                    val activeSongs = if (isSearching) searchResults else songs
                    LibraryTabs(
                        selectedTab = subTab,
                        onTabSelected = { index ->
                            subTab = index
                            if (index == 1 || index == 2) viewModel.refreshStats()
                        },
                        currentSortType = currentSortType,
                        onSortChange = viewModel::cycleSortType,
                        songCount = activeSongs.size,
                        searchQuery = searchQuery,
                        onSearchQueryChange = viewModel::search,
                        showSearch = showSearch,
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(
                                start = luzzr.muse.ui.theme.MuseDimens.ScreenPaddingH,
                                end = luzzr.muse.ui.theme.MuseDimens.ScreenPaddingH,
                                top = AppSpacing.xs
                            )
                    )

                    Spacer(Modifier.height(AppSpacing.xxs))

                    LibraryContent(
                        selectedTab = subTab,
                        songs = activeSongs,
                        albums = filteredAlbums,
                        artists = filteredArtists,
                        currentSongId = currentSong?.id,
                        isAudioPlaying = isAudioPlaying,
                        onPlaySongs = viewModel::playSongs,
                        onShareSong = { shareSongFile(context, it) },
                        onSearchMetadata = viewModel::requestSearchMetadata,
                        onEditMetadata = viewModel::requestRenameSong,
                        onDeleteSong = viewModel::requestDeleteSong,
                        onAddToPlaylist = viewModel::requestAddToPlaylist,
                        onShowAlbumSongs = viewModel::showAlbumSongs,
                        onShowArtistSongs = viewModel::showArtistSongs,
                        isSelectionMode = isSelectionMode,
                        selectedSongIds = selectedSongIds,
                        onEnterSelectionMode = viewModel::enterSelectionMode,
                        onToggleSelection = viewModel::toggleSongSelection,
                        onExitSelectionMode = viewModel::exitSelectionMode,
                        onAddSelectedToPlaylist = viewModel::requestAddSelectedToPlaylist,
                        onSelectAll = viewModel::selectAllSongs,
                        onFetchLyricsForSelected = viewModel::fetchLyricsForSelected,
                        lyricsFetchProgress = lyricsFetchProgress,
                        sortType = currentSortType,
                        isSearching = isSearching,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = innerPadding.calculateBottomPadding())
        )
    }

    // Single song add to playlist dialog
    val songToAddToPlaylist by viewModel.songToAddToPlaylist.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    if (songToAddToPlaylist != null) {
        AddToPlaylistDialog(
            playlists = playlists,
            selectedCount = if (isSelectionMode) selectedSongIds.size else 1,
            isBatchMode = isSelectionMode,
            onDismiss = viewModel::cancelAddToPlaylist,
            onPlaylistSelected = { playlistId ->
                if (isSelectionMode && selectedSongIds.isNotEmpty()) {
                    viewModel.addSelectedSongsToPlaylist(playlistId)
                } else {
                    viewModel.addSongToPlaylist(playlistId)
                }
            }
        )
    }

    LibraryDialogs(
        viewModel = viewModel,
        showDetailSheets = windowSize == WindowSize.Compact
    )
}

private fun shareSongFile(context: Context, song: Song) {
    val songUri = song.uri.toUri()
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "audio/*"
        putExtra(Intent.EXTRA_STREAM, songUri)
        clipData = ClipData.newUri(context.contentResolver, song.title, songUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.action_share_song)))
}
