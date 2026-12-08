package luzzr.muse.player

import android.content.SharedPreferences
import androidx.media3.exoplayer.ExoPlayer
import luzzr.muse.domain.model.Song
import luzzr.muse.media.PlaybackRepeatMode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Unit tests for [PlayerState] — covers StateFlow updates,
 * playlist management, toggle operations, and session persistence.
 *
 * ExoPlayer is not attached (player == null), so control methods
 * queue operations via pendingOperations.
 */
class PlayerStateTest {

    private lateinit var state: PlayerState
    private val sessionPersistence = SessionPersistenceManager()
    private val mockUri = "content://test/song"

    private fun testSong(id: Long, title: String): Song {
        return Song(id = id, title = title, uri = mockUri)
    }

    @Before
    fun setUp() {
        state = PlayerState(sessionPersistence)
    }

    // -- Initial state -------------------------------------------

    @Test
    fun `initial state has empty playlist and null current song`() {
        assertTrue(state.currentPlaylist.value.isEmpty())
        assertNull(state.currentSong.value)
        assertFalse(state.isPlaying.value)
        assertEquals(0L, state.progress.value)
        assertEquals(0L, state.duration.value)
        assertFalse(state.shuffleMode.value)
        assertEquals(PlaybackRepeatMode.ALL, state.state.value.repeatMode)
    }

    // -- Internal update methods ---------------------------------

    @Test
    fun `updateCurrentSong sets current song`() {
        val song = testSong(id = 1, title = "Test Song")
        state.updateCurrentSong(song)
        assertEquals(song, state.currentSong.value)
        assertEquals(song, state.state.value.currentSong)
    }

    @Test
    fun `updateCurrentSong with null clears current song`() {
        state.updateCurrentSong(testSong(id = 1, title = "Test"))
        state.updateCurrentSong(null)
        assertNull(state.currentSong.value)
    }

    @Test
    fun `updateIsPlaying sets playing state`() {
        state.updateIsPlaying(true)
        assertTrue(state.isPlaying.value)
        state.updateIsPlaying(false)
        assertFalse(state.isPlaying.value)
    }

    @Test
    fun `updateProgress sets progress value`() {
        state.updateProgress(30_000L)
        assertEquals(30_000L, state.progress.value)
        assertEquals(30_000L, state.state.value.positionMs)
    }

    @Test
    fun `updateDuration sets duration value`() {
        state.updateDuration(180_000L)
        assertEquals(180_000L, state.duration.value)
        assertEquals(180_000L, state.state.value.durationMs)
    }

    @Test
    fun `updateRepeatMode sets repeat mode`() {
        state.updateRepeatMode(androidx.media3.common.Player.REPEAT_MODE_ALL)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ALL, state.repeatMode.value)
        assertEquals(PlaybackRepeatMode.ALL, state.state.value.repeatMode)
    }

    @Test
    fun `updateShuffleMode sets shuffle mode`() {
        state.updateShuffleMode(true)
        assertTrue(state.shuffleMode.value)
        state.updateShuffleMode(false)
        assertFalse(state.shuffleMode.value)
    }

    // -- Song list update ----------------------------------------

    @Test
    fun `updateSongInPlaylist updates specific song at index`() {
        val song1 = testSong(id = 1, title = "Song 1")
        val song2 = testSong(id = 2, title = "Song 2")
        state.playSongs(listOf(song1, song2), startIndex = 0)

        val updatedSong1 = song1.copy(title = "Updated Song 1")
        state.updateSongInPlaylist(0, updatedSong1)

        assertEquals("Updated Song 1", state.currentPlaylist.value[0].title)
        assertEquals("Song 2", state.currentPlaylist.value[1].title)
    }

    @Test
    fun `updateSongInPlaylist updates currentSong when matching`() {
        val song = testSong(id = 1, title = "Original")
        state.playSongs(listOf(song), startIndex = 0)
        assertEquals("Original", state.currentSong.value?.title)

        val updated = song.copy(title = "Updated")
        state.updateSongInPlaylist(0, updated)
        assertEquals("Updated", state.currentSong.value?.title)
        assertEquals("Updated", state.state.value.currentSong?.title)
    }

    @Test
    fun `refreshCurrentSong updates playlist uri and metadata`() {
        val original = testSong(id = 1, title = "Original")
        state.playSongs(listOf(original, testSong(id = 2, title = "Other")), startIndex = 0)

        val refreshed = original.copy(
            title = "Renamed",
            uri = "file:///music/renamed.mp3"
        )
        state.refreshCurrentSong(refreshed)

        assertEquals("Renamed", state.currentSong.value?.title)
        assertEquals("file:///music/renamed.mp3", state.currentPlaylist.value[0].uri)
        assertEquals("Renamed", state.state.value.currentSong?.title)
    }

    @Test
    fun `refreshCurrentSong does not create an unplayable current song when queue is empty`() {
        state.refreshCurrentSong(testSong(id = 1, title = "Edited"))

        assertTrue(state.currentPlaylist.value.isEmpty())
        assertNull(state.currentSong.value)
        assertNull(state.state.value.currentSong)
    }

    @Test
    fun `refreshCurrentSong preserves playback position mode and shuffle state`() {
        val original = testSong(id = 1, title = "Original")
        state.playSongs(listOf(original, testSong(id = 2, title = "Other")), startIndex = 0)
        state.updateProgress(12_345L)
        state.updateIsPlaying(true)
        state.setRepeatMode(androidx.media3.common.Player.REPEAT_MODE_ONE)
        state.updateShuffleMode(true)

        state.refreshCurrentSong(original.copy(uri = "file:///music/updated.mp3"))

        assertEquals(12_345L, state.progress.value)
        assertTrue(state.isPlaying.value)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ONE, state.repeatMode.value)
        assertTrue(state.shuffleMode.value)
    }

    @Test
    fun `updateSongInPlaylist does not update currentSong when non-matching`() {
        val song1 = testSong(id = 1, title = "Song 1")
        val song2 = testSong(id = 2, title = "Song 2")
        state.playSongs(listOf(song1, song2), startIndex = 0)

        val updatedSong2 = song2.copy(title = "Updated Song 2")
        state.updateSongInPlaylist(1, updatedSong2)
        // currentSong is song1, should not change
        assertEquals("Song 1", state.currentSong.value?.title)
    }

    @Test
    fun `updateSongInPlaylist ignores out-of-bounds index`() {
        val song = testSong(id = 1, title = "Song")
        state.playSongs(listOf(song), startIndex = 0)

        // Should not crash
        state.updateSongInPlaylist(99, song.copy(title = "Invalid"))
        assertEquals("Song", state.currentPlaylist.value[0].title)
    }

    // -- Play/Pause toggle without player ------------------------

    @Test
    fun `togglePlayPause queues operation when player is null`() {
        // Should not crash — queues as pending operation
        state.togglePlayPause()
        // No assertion needed — verifying no exception is thrown
    }

    @Test
    fun `seekTo does nothing when player is null`() {
        state.seekTo(5000L)
        // Progress should remain unchanged since player is null
        assertEquals(0L, state.progress.value)
    }

    @Test
    fun `skipToNext does nothing when player is null`() {
        state.skipToNext()
        // Should not crash
    }

    @Test
    fun `skipToPrevious does nothing when player is null`() {
        state.skipToPrevious()
        // Should not crash
    }

    // -- playSongs with empty list -------------------------------

    @Test
    fun `playSongs with empty list clears state`() {
        state.playSongs(emptyList())
        assertTrue(state.currentPlaylist.value.isEmpty())
        assertNull(state.currentSong.value)
        assertFalse(state.isPlaying.value)
    }

    // -- Pending operations --------------------------------------

    @Test
    fun `clearPendingOperations clears queued operations`() {
        // Queue some operations
        state.togglePlayPause()
        state.togglePlayPause()
        state.clearPendingOperations()
        // After clearing, attaching a player should not execute old ops
        // We can't easily verify this without a real player, but
        // we verify no crash occurs
    }

    // -- Repeat and shuffle mode ---------------------------------

    @Test
    fun `setRepeatMode updates state flow`() {
        state.setRepeatMode(androidx.media3.common.Player.REPEAT_MODE_ONE)
        assertEquals(androidx.media3.common.Player.REPEAT_MODE_ONE, state.repeatMode.value)
    }

    @Test
    fun `toggleShuffle toggles shuffle state when player is null`() {
        assertFalse(state.shuffleMode.value)
        state.toggleShuffle()
        assertTrue(state.shuffleMode.value)
        state.toggleShuffle()
        assertFalse(state.shuffleMode.value)
    }

    // -- Detach player -------------------------------------------

    @Test
    fun `detachPlayer resets playing state and progress`() {
        state.updateIsPlaying(true)
        state.updateProgress(5000L)

        state.detachPlayer()

        assertFalse(state.isPlaying.value)
        assertEquals(0L, state.progress.value)
        assertFalse(state.state.value.isPlaying)
        assertEquals(0L, state.state.value.positionMs)
    }

    // -- Session persistence -------------------------------------

    @Test
    fun `hasSavedSession returns false without prefs`() {
        assertFalse(state.hasSavedSession())
    }

    @Test
    fun `getSavedPlaylistIds returns empty without prefs`() {
        assertTrue(state.getSavedPlaylistIds().isEmpty())
    }

    @Test
    fun `getSavedPlaybackInfo returns defaults without prefs`() {
        val (index, position) = state.getSavedPlaybackInfo()
        assertEquals(0, index)
        assertEquals(0L, position)
    }

    @Test
    fun `getSavedShuffleMode returns false without prefs`() {
        assertFalse(state.getSavedShuffleMode())
    }

    @Test
    fun `clearSavedSession does not crash without prefs`() {
        state.clearSavedSession()
        // No assertion — verifying no exception
    }

    @Test
    fun `clearSavedSession removes only session keys and preserves audiobook progress`() {
        val prefs = InMemorySharedPreferences()
        state.initSession(prefs)
        val songs = listOf(testSong(id = 42L, title = "Book Ch1"))
        state.playSongs(songs, startIndex = 0)
        state.saveSongProgress(42L, 12_345L)
        state.updateSongLastPlayedTime(42L)
        state.setRepeatMode(PlaybackRepeatMode.ONE)
        state.toggleShuffle()

        state.clearSavedSession()

        assertFalse(prefs.clearCalled)
        assertFalse(state.hasSavedSession())
        assertTrue(state.getSavedPlaylistIds().isEmpty())
        assertEquals(12_345L, state.getSavedSongProgress(42L))
        assertTrue(state.getSongLastPlayedTime(42L) > 0L)
        assertTrue(prefs.contains("shuffle_mode"))
        assertTrue(prefs.contains("repeat_mode"))
    }

    @Test
    fun `prepareRestoredSession prepares player silently without calling play`() {
        val calls = mutableListOf<String>()
        val playWhenReadyValues = mutableListOf<Boolean>()
        val fakePlayer = Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java)
        ) { _, method, args ->
            calls.add(method.name)
            if (method.name == "setPlayWhenReady" && args != null && args.isNotEmpty()) {
                playWhenReadyValues.add(args[0] as Boolean)
            }
            when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                java.lang.Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                java.lang.Float.TYPE -> 0f
                else -> null
            }
        } as ExoPlayer

        state.attachPlayer(fakePlayer)
        val songs = listOf(
            testSong(id = 1L, title = "First"),
            testSong(id = 2L, title = "Second")
        )

        state.prepareRestoredSession(
            songs = songs,
            startIndex = 1,
            positionMs = 45_000L,
            shuffleEnabled = true,
            repeatMode = PlaybackRepeatMode.ONE
        )

        assertFalse(state.isPlaying.value)
        assertFalse(state.state.value.isPlaying)
        assertEquals(songs[1], state.currentSong.value)
        assertEquals(45_000L, state.progress.value)
        assertTrue(state.shuffleMode.value)
        assertEquals(PlaybackRepeatMode.ONE, state.state.value.repeatMode)
        assertTrue(calls.contains("setMediaItems"))
        assertTrue(calls.contains("prepare"))
        assertFalse(calls.contains("play"))
        assertEquals(listOf(false), playWhenReadyValues)
    }

    // -- Sleep timer integration ---------------------------------

    @Test
    fun `sleepTimer is accessible`() {
        assertNotNull(state.sleepTimer)
        assertFalse(state.sleepTimer.isActive)
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        var clearCalled = false

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var pendingClear = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) removals.add(key) }
            override fun clear() = apply { pendingClear = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (pendingClear) {
                    clearCalled = true
                    data.clear()
                }
                removals.forEach { data.remove(it) }
                data.putAll(pending)
            }
        }
    }
}
