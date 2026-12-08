package luzzr.muse.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import luzzr.muse.core.log.MuseLog
import luzzr.muse.domain.repository.SongRepository
import luzzr.muse.media.PlaybackController

@HiltWorker
class SessionRestoreWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val playbackController: PlaybackController,
    private val songRepository: SongRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val ids = playbackController.getSavedPlaylistIds()
            if (ids.isNotEmpty()) {
                val songs = songRepository.loadFromDatabaseFast()
                val savedSongs = ids.mapNotNull { id -> songs.find { it.id == id } }
                if (savedSongs.isNotEmpty()) {
                    // Restore session state (playlist + seek position) silently without starting playback
                    // or a foreground service on background launch.
                    val (savedIndex, savedPos) = playbackController.getSavedPlaybackInfo()
                    playbackController.prepareRestoredSession(
                        songs = savedSongs,
                        startIndex = savedIndex.coerceIn(0, savedSongs.size - 1),
                        positionMs = savedPos,
                        shuffleEnabled = playbackController.getSavedShuffleMode(),
                        repeatMode = playbackController.getSavedRepeatMode()
                    )
                }
            }
            Result.success()
        } catch (e: Exception) {
            MuseLog.e("SessionRestoreWorker", "Restore failed", e)
            Result.retry()
        }
    }
}
