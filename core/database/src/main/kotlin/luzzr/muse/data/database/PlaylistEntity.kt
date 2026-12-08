package luzzr.muse.data.database

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val artworkUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class PlaylistWithCount(
    @Embedded val playlist: PlaylistEntity,
    val songCount: Int
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "songId"],
    indices = [Index(value = ["songId"])]
)
data class PlaylistItemEntity(
    val playlistId: Long,
    val songId: Long,
    val sortOrder: Int
)

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT p.*, COUNT(pi.songId) AS songCount
        FROM playlists p
        LEFT JOIN playlist_items pi ON p.id = pi.playlistId
        GROUP BY p.id
        ORDER BY p.createdAt DESC
        """
    )
    fun observePlaylistsWithCounts(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylistById(id: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun deletePlaylistItems(playlistId: Long)

    @Transaction
    suspend fun deletePlaylistCascade(playlistId: Long) {
        deletePlaylistItems(playlistId)
        deletePlaylist(playlistId)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItem(item: PlaylistItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun deletePlaylistItem(playlistId: Long, songId: Long)

    @Query("DELETE FROM playlist_items WHERE songId = :songId")
    suspend fun deleteSongFromAllPlaylists(songId: Long)

    @Query("DELETE FROM playlist_items WHERE songId IN (:songIds)")
    suspend fun deleteSongsFromAllPlaylists(songIds: List<Long>)

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY sortOrder ASC, songId ASC")
    fun getItemsForPlaylist(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY sortOrder ASC, songId ASC")
    suspend fun getItemsForPlaylistSync(playlistId: Long): List<PlaylistItemEntity>

    @Query(
        """
        SELECT s.*
        FROM songs s
        INNER JOIN playlist_items pi ON s.id = pi.songId
        WHERE pi.playlistId = :playlistId
        ORDER BY pi.sortOrder ASC, pi.songId ASC
        """
    )
    fun observeSongsForPlaylist(playlistId: Long): Flow<List<SongEntity>>

    @Query("SELECT COUNT(*) FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun getItemCount(playlistId: Long): Int

    @Query("UPDATE playlist_items SET sortOrder = :sortOrder WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun updateItemSortOrder(playlistId: Long, songId: Long, sortOrder: Int)

    @Transaction
    suspend fun reorderPlaylistItems(playlistId: Long, songIds: List<Long>) {
        songIds.forEachIndexed { index, songId ->
            updateItemSortOrder(playlistId, songId, index)
        }
    }

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun getPlaylistItem(playlistId: Long, songId: Long): PlaylistItemEntity?
}
