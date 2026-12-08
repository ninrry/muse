package luzzr.muse.ui.screens.home

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import luzzr.muse.core.result.OperationError
import luzzr.muse.core.result.OperationResult
import luzzr.muse.domain.model.Playlist
import luzzr.muse.domain.model.Song
import luzzr.muse.domain.repository.PlaylistRepository
import luzzr.muse.feature.home.R
import luzzr.muse.media.PlaybackActionController
import luzzr.muse.media.PlaybackController
import luzzr.muse.media.PlaybackState
import luzzr.muse.ui.state.UiText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDetailViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val playlistRepository: PlaylistRepository = mockk(relaxed = true)
    private val playbackController: PlaybackController = mockk(relaxed = true)
    private val playbackActionController: PlaybackActionController = mockk(relaxed = true)
    private val playbackState = MutableStateFlow(PlaybackState())
    private lateinit var viewModel: PlaylistDetailViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { playbackController.state } returns playbackState
        viewModel = PlaylistDetailViewModel(
            playlistRepository = playlistRepository,
            playbackController = playbackController,
            playbackActionController = playbackActionController
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadPlaylist cancels prior collector so stale emissions do not overwrite`() = runTest(testDispatcher) {
        val playlist1Flow = MutableSharedFlow<List<Song>>(replay = 0)
        val playlist2Flow = MutableSharedFlow<List<Song>>(replay = 1)
        val playlist1 = Playlist(id = 1L, name = "First")
        val playlist2 = Playlist(id = 2L, name = "Second")
        val song1 = Song(id = 10L, title = "From First")
        val song2 = Song(id = 20L, title = "From Second")

        coEvery { playlistRepository.getPlaylist(1L) } returns playlist1
        coEvery { playlistRepository.getPlaylist(2L) } returns playlist2
        every { playlistRepository.getPlaylistSongs(1L) } returns playlist1Flow
        every { playlistRepository.getPlaylistSongs(2L) } returns playlist2Flow

        viewModel.loadPlaylist(1L)
        testScheduler.advanceUntilIdle()

        viewModel.loadPlaylist(2L)
        testScheduler.advanceUntilIdle()

        playlist2Flow.emit(listOf(song2))
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(song2), viewModel.uiState.value.songs)

        playlist1Flow.emit(listOf(song1))
        testScheduler.advanceUntilIdle()
        assertEquals(playlist2, viewModel.uiState.value.playlist)
        assertEquals(listOf(song2), viewModel.uiState.value.songs)
    }

    @Test
    fun `RemoveSong delegates to repository and emits removed message`() = runTest(testDispatcher) {
        val playlist = Playlist(id = 5L, name = "Favorites")
        coEvery { playlistRepository.getPlaylist(5L) } returns playlist
        every { playlistRepository.getPlaylistSongs(5L) } returns MutableStateFlow(emptyList())
        coEvery { playlistRepository.removeSongFromPlaylist(5L, 99L) } returns Unit

        viewModel.loadPlaylist(5L)
        testScheduler.advanceUntilIdle()

        val effects = mutableListOf<PlaylistDetailUiEffect>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiEffect.collect { effects += it }
        }

        viewModel.onEvent(PlaylistDetailUiEvent.RemoveSong(99L))
        testScheduler.advanceUntilIdle()

        coVerify(exactly = 1) { playlistRepository.removeSongFromPlaylist(5L, 99L) }
        assertEquals(
            listOf(PlaylistDetailUiEffect.ShowMessage(UiText.Resource(R.string.playlist_song_removed))),
            effects
        )
        collector.cancel()
    }

    @Test
    fun `EditPlaylist updates uiState and emits updated message`() = runTest(testDispatcher) {
        val playlist = Playlist(id = 7L, name = "Old", description = "Old desc")
        coEvery { playlistRepository.getPlaylist(7L) } returns playlist
        every { playlistRepository.getPlaylistSongs(7L) } returns MutableStateFlow(emptyList())
        coEvery { playlistRepository.updatePlaylist(any()) } returns OperationResult.Success(Unit)

        viewModel.loadPlaylist(7L)
        testScheduler.advanceUntilIdle()

        val effects = mutableListOf<PlaylistDetailUiEffect>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiEffect.collect { effects += it }
        }

        viewModel.onEvent(PlaylistDetailUiEvent.EditPlaylist(name = "New", description = "New desc"))
        testScheduler.advanceUntilIdle()

        assertEquals("New", viewModel.uiState.value.playlist?.name)
        assertEquals("New desc", viewModel.uiState.value.playlist?.description)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(
            listOf(PlaylistDetailUiEffect.ShowMessage(UiText.Resource(R.string.playlist_updated))),
            effects
        )
        collector.cancel()
    }

    @Test
    fun `DeletePlaylist emits NavigateBack on success and failure message on error`() = runTest(testDispatcher) {
        val playlist = Playlist(id = 9L, name = "Temp")
        coEvery { playlistRepository.getPlaylist(9L) } returns playlist
        every { playlistRepository.getPlaylistSongs(9L) } returns MutableStateFlow(emptyList())
        coEvery { playlistRepository.deletePlaylist(9L) } returns OperationResult.Failure(OperationError.IO)

        viewModel.loadPlaylist(9L)
        testScheduler.advanceUntilIdle()

        val effects = mutableListOf<PlaylistDetailUiEffect>()
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiEffect.collect { effects += it }
        }

        viewModel.onEvent(PlaylistDetailUiEvent.DeletePlaylist)
        testScheduler.advanceUntilIdle()
        assertEquals(
            PlaylistDetailUiEffect.ShowMessage(UiText.Resource(R.string.playlist_delete_failed)),
            effects.last()
        )

        coEvery { playlistRepository.deletePlaylist(9L) } returns OperationResult.Success(Unit)
        viewModel.onEvent(PlaylistDetailUiEvent.DeletePlaylist)
        testScheduler.advanceUntilIdle()
        assertEquals(PlaylistDetailUiEffect.NavigateBack, effects.last())

        collector.cancel()
    }
}
