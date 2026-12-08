package luzzr.muse.ui.state

import luzzr.muse.core.log.MuseLog
import luzzr.muse.domain.repository.SongRepository
import luzzr.muse.media.PlaybackController
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SessionRestoreManager @Inject constructor(
    private val songRepository: SongRepository,
    private val playbackController: PlaybackController
) : SessionRestoreController {

    override suspend fun restoreIfNeeded() {
        if (playbackController.state.value.playlist.isNotEmpty()) return
        if (!playbackController.hasSavedSession()) return

        MuseLog.w("SessionRestoreManager", "restoreIfNeeded: playlist empty, restoring saved session")
        val ids = playbackController.getSavedPlaylistIds()
        if (ids.isEmpty()) return
        val (savedIndex, savedPos) = playbackController.getSavedPlaybackInfo()
        MuseLog.w("SessionRestoreManager", "restoreSessionFromPrefs: ids=${ids.size} idx=$savedIndex pos=$savedPos")
        try {
            val allSongs = songRepository.songs.value.let { songs ->
                if (songs.isEmpty()) songRepository.loadFromDatabaseFast() else songs
            }
            val savedSongs = ids.mapNotNull { id -> allSongs.find { it.id == id } }
            if (savedSongs.isEmpty()) {
                MuseLog.w("SessionRestoreManager", "restoreSessionFromPrefs: no matching songs, clearing")
                playbackController.clearSavedSession()
                return
            }
            playbackController.prepareRestoredSession(
                songs = savedSongs,
                startIndex = savedIndex.coerceIn(0, savedSongs.size - 1),
                positionMs = savedPos,
                shuffleEnabled = playbackController.getSavedShuffleMode(),
                repeatMode = playbackController.getSavedRepeatMode()
            )
            MuseLog.w("SessionRestoreManager", "restoreSessionFromPrefs: done, ${savedSongs.size} songs prepared silently")
        } catch (e: Exception) {
            MuseLog.e("SessionRestoreManager", "restoreSessionFromPrefs failed", e)
        }
    }
}
