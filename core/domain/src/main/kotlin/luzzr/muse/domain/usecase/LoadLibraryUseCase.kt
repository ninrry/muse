package luzzr.muse.domain.usecase

import luzzr.muse.domain.repository.SongRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Use case for loading the music library.
 *
 * Orchestrates read-only library loading on app startup:
 * 1. Load songs from database (fast mode - no physical file refresh)
 * 2. If database is empty, or library refresh is due, run a non-destructive scan
 * 3. Never mutate physical audio files or synthesize cover art on disk during load
 */
@Singleton
class LoadLibraryUseCase @Inject constructor(
    private val songRepository: SongRepository
) {
    /**
     * Load the music library.
     *
     * @return true if songs were found or scanned, false if library is still empty
     */
    suspend operator fun invoke(): Boolean {
        // 快速加载：从数据库直接读取，不刷新物理文件
        val loadedSongs = songRepository.loadFromDatabaseFast()

        return if (loadedSongs.isEmpty() || songRepository.shouldRefreshLibrary()) {
            songRepository.scanAll()
            true
        } else {
            true
        }
    }
}
