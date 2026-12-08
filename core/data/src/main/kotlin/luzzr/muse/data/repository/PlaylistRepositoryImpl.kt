package luzzr.muse.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import luzzr.muse.core.log.MuseLog
import luzzr.muse.core.result.OperationError
import luzzr.muse.core.result.OperationResult
import luzzr.muse.data.database.PlaylistDao
import luzzr.muse.data.database.PlaylistEntity
import luzzr.muse.data.database.PlaylistItemEntity
import luzzr.muse.data.mapper.toSong
import luzzr.muse.domain.model.Playlist
import luzzr.muse.domain.model.Song
import luzzr.muse.domain.repository.PlaylistRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Implementation of PlaylistRepository using dedicated playlists table.
 * Observes [PlaylistDao.observePlaylistsWithCounts] so playlist item counts remain
 * reactive across all item mutations, and uses SQL JOINs to avoid N+1 queries.
 */
@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlistDao: PlaylistDao,
    @Named("application_scope") private val scope: CoroutineScope
) : PlaylistRepository {

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())

    init {
        scope.launch {
            playlistDao.observePlaylistsWithCounts().collect { rows ->
                _playlists.value = rows.map { row -> row.playlist.toPlaylist(row.songCount) }
            }
        }
    }

    override fun getAllPlaylists(): Flow<List<Playlist>> = _playlists.asStateFlow()

    override suspend fun getPlaylist(playlistId: Long): Playlist? {
        val entity = playlistDao.getPlaylistById(playlistId) ?: return null
        val itemCount = playlistDao.getItemCount(playlistId)
        return entity.toPlaylist(itemCount)
    }

    override suspend fun createPlaylist(name: String, description: String, artworkUri: String?): Long {
        val now = System.currentTimeMillis()
        val tempEntity = PlaylistEntity(
            name = name,
            description = description,
            artworkUri = null,
            createdAt = now,
            updatedAt = now
        )
        val id = playlistDao.insertPlaylist(tempEntity)
        if (artworkUri != null) {
            when (val coverResult = savePlaylistCover(id, artworkUri)) {
                is OperationResult.Success -> {
                    val persistedUri = coverResult.value
                    if (persistedUri != null) {
                        playlistDao.updatePlaylist(tempEntity.copy(id = id, artworkUri = persistedUri))
                    }
                }
                is OperationResult.Failure -> {
                    MuseLog.w("PlaylistRepository", "createPlaylist cover save failed: ${coverResult.message}")
                }
            }
        }
        return id
    }

    override suspend fun updatePlaylist(playlist: Playlist): OperationResult<Unit> {
        return try {
            val existing = playlistDao.getPlaylistById(playlist.id)
            val persistedUri = if (playlist.artworkUri != existing?.artworkUri) {
                when (val coverResult = savePlaylistCover(playlist.id, playlist.artworkUri)) {
                    is OperationResult.Success -> coverResult.value.also { newUri ->
                        if (newUri != existing?.artworkUri) {
                            existing?.artworkUri?.let(::deleteOwnedArtwork)
                        }
                    }
                    is OperationResult.Failure -> return coverResult
                }
            } else {
                existing?.artworkUri
            }
            val entity = PlaylistEntity(
                id = playlist.id,
                name = playlist.name,
                description = playlist.description,
                artworkUri = persistedUri,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            playlistDao.updatePlaylist(entity)
            OperationResult.Success(Unit)
        } catch (e: Exception) {
            MuseLog.e("PlaylistRepository", "Failed to update playlist", e)
            OperationResult.Failure(OperationError.DATABASE, e.message)
        }
    }

    override suspend fun deletePlaylist(playlistId: Long): OperationResult<Unit> {
        return try {
            val existing = playlistDao.getPlaylistById(playlistId)
            existing?.artworkUri?.let(::deleteOwnedArtwork)
            playlistDao.deletePlaylistCascade(playlistId)
            OperationResult.Success(Unit)
        } catch (e: Exception) {
            MuseLog.e("PlaylistRepository", "Failed to delete playlist", e)
            OperationResult.Failure(OperationError.DATABASE, e.message)
        }
    }

    override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> {
        return playlistDao.observeSongsForPlaylist(playlistId).map { entities ->
            entities.map { it.toSong() }
        }
    }

    override suspend fun getPlaylistSongsSync(playlistId: Long): List<Song> {
        return playlistDao.observeSongsForPlaylist(playlistId).first().map { it.toSong() }
    }

    override suspend fun addSongToPlaylist(playlistId: Long, songId: Long) {
        val existingItems = playlistDao.getItemsForPlaylistSync(playlistId)
        val maxSortOrder = existingItems.maxOfOrNull { it.sortOrder } ?: 0
        val item = PlaylistItemEntity(
            playlistId = playlistId,
            songId = songId,
            sortOrder = maxSortOrder + 1
        )
        playlistDao.insertPlaylistItem(item)
    }

    override suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) {
        val existingItems = playlistDao.getItemsForPlaylistSync(playlistId)
        val maxSortOrder = existingItems.maxOfOrNull { it.sortOrder } ?: 0
        val items = songIds.mapIndexed { index, songId ->
            PlaylistItemEntity(
                playlistId = playlistId,
                songId = songId,
                sortOrder = maxSortOrder + index + 1
            )
        }
        playlistDao.insertPlaylistItems(items)
    }

    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
        playlistDao.deletePlaylistItem(playlistId, songId)
    }

    override suspend fun reorderPlaylist(playlistId: Long, songIds: List<Long>) {
        playlistDao.reorderPlaylistItems(playlistId, songIds)
    }

    override suspend fun isSongInPlaylist(playlistId: Long, songId: Long): Boolean {
        return playlistDao.getPlaylistItem(playlistId, songId) != null
    }

    override suspend fun getPlaylistsForSong(songId: Long): List<Playlist> {
        val allPlaylists = playlistDao.observePlaylistsWithCounts().first()
        return allPlaylists.filter { row ->
            playlistDao.getPlaylistItem(row.playlist.id, songId) != null
        }.map { row -> row.playlist.toPlaylist(row.songCount) }
    }

    private fun PlaylistEntity.toPlaylist(songCount: Int): Playlist {
        return Playlist(
            id = id,
            name = name,
            description = description,
            artworkUri = artworkUri,
            songCount = songCount,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    private suspend fun savePlaylistCover(playlistId: Long, sourceUriString: String?): OperationResult<String?> =
        withContext(Dispatchers.IO) {
            if (sourceUriString == null) return@withContext OperationResult.Success(null)
            val sourceUri = sourceUriString.toUri()
            val coverDirectory = File(context.filesDir, PLAYLIST_COVER_DIRECTORY).apply { mkdirs() }
            if (sourceUri.scheme == "file" && sourceUri.path?.startsWith(coverDirectory.absolutePath) == true) {
                return@withContext OperationResult.Success(sourceUriString)
            }

            var decoded: Bitmap? = null
            var cropped: Bitmap? = null
            val targetFile = File(coverDirectory, "playlist_${playlistId}_${System.currentTimeMillis()}.jpg")
            val tempFile = File(coverDirectory, ".${targetFile.name}.tmp")
            try {
                val source = ImageDecoder.createSource(context.contentResolver, sourceUri)
                decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val width = info.size.width
                    val height = info.size.height
                    val maxSide = maxOf(width, height)
                    if (width > 0 && height > 0 && maxSide > MAX_PLAYLIST_COVER_DIMENSION) {
                        val scale = MAX_PLAYLIST_COVER_DIMENSION.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (width * scale).toInt().coerceAtLeast(1),
                            (height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }

                cropped = cropToSquare(decoded)
                FileOutputStream(tempFile).use { out ->
                    if (!cropped.compress(Bitmap.CompressFormat.JPEG, COVER_JPEG_QUALITY, out)) {
                        throw IOException("Failed to compress playlist cover")
                    }
                    out.flush()
                    out.fd.sync()
                }
                moveCoverIntoPlace(tempFile, targetFile)
                OperationResult.Success(Uri.fromFile(targetFile).toString())
            } catch (e: SecurityException) {
                MuseLog.e("PlaylistRepository", "Permission denied saving playlist cover", e)
                tempFile.delete()
                OperationResult.Failure(OperationError.PERMISSION_DENIED, e.message)
            } catch (e: IOException) {
                MuseLog.e("PlaylistRepository", "Failed to save playlist cover", e)
                tempFile.delete()
                OperationResult.Failure(OperationError.IO, e.message)
            } catch (e: Exception) {
                MuseLog.e("PlaylistRepository", "Failed to save playlist cover", e)
                tempFile.delete()
                OperationResult.Failure(OperationError.UNKNOWN, e.message)
            } finally {
                if (cropped != null && cropped !== decoded) {
                    cropped.recycle()
                }
                decoded?.recycle()
            }
        }

    private fun moveCoverIntoPlace(staged: File, destination: File) {
        try {
            Files.move(
                staged.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                staged.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    private fun cropToSquare(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        return when {
            h > w -> Bitmap.createBitmap(source, 0, 0, w, w)
            w > h -> {
                val left = (w - h) / 2
                Bitmap.createBitmap(source, left, 0, h, h)
            }
            else -> source
        }
    }

    private fun deleteOwnedArtwork(uri: String) {
        val file = runCatching { File(uri.toUri().path.orEmpty()) }.getOrNull() ?: return
        val coverDirectory = File(context.filesDir, PLAYLIST_COVER_DIRECTORY)
        if (file.parentFile == coverDirectory) file.delete()
    }

    private companion object {
        const val PLAYLIST_COVER_DIRECTORY = "playlist_covers"
        const val MAX_PLAYLIST_COVER_DIMENSION = 512
        const val COVER_JPEG_QUALITY = 90
    }
}
