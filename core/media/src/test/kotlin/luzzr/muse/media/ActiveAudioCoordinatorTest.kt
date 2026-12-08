package luzzr.muse.media

import luzzr.muse.player.PlayerState
import luzzr.muse.player.SessionPersistenceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveAudioCoordinatorTest {

    @Test
    fun `requesting read-along play pauses music and updates channels`() {
        val coordinator = ActiveAudioCoordinator()
        var musicPaused = 0
        coordinator.registerMusicPauseHandler { musicPaused++ }

        coordinator.onChannelPlayRequested(ActiveAudioChannel.MUSIC)
        assertEquals(ActiveAudioChannel.MUSIC, coordinator.activeChannel.value)
        assertEquals(ActiveAudioChannel.MUSIC, coordinator.lastActiveChannel.value)

        coordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)
        assertEquals(1, musicPaused)
        assertEquals(ActiveAudioChannel.READ_ALONG, coordinator.activeChannel.value)
        assertEquals(ActiveAudioChannel.READ_ALONG, coordinator.lastActiveChannel.value)
    }

    @Test
    fun `requesting music play pauses read-along`() {
        val coordinator = ActiveAudioCoordinator()
        var readAlongPaused = 0
        coordinator.registerReadAlongPauseHandler { readAlongPaused++ }

        coordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)
        coordinator.onChannelPlayRequested(ActiveAudioChannel.MUSIC)

        assertEquals(1, readAlongPaused)
        assertEquals(ActiveAudioChannel.MUSIC, coordinator.activeChannel.value)
        assertEquals(ActiveAudioChannel.MUSIC, coordinator.lastActiveChannel.value)
    }

    @Test
    fun `pausing clears activeChannel while keeping lastActiveChannel`() {
        val coordinator = ActiveAudioCoordinator()
        coordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)

        coordinator.onChannelPaused(ActiveAudioChannel.READ_ALONG)

        assertEquals(ActiveAudioChannel.NONE, coordinator.activeChannel.value)
        assertEquals(ActiveAudioChannel.READ_ALONG, coordinator.lastActiveChannel.value)
    }

    @Test
    fun `stopping clears both activeChannel and lastActiveChannel`() {
        val coordinator = ActiveAudioCoordinator()
        coordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)

        coordinator.onChannelStopped(ActiveAudioChannel.READ_ALONG)

        assertEquals(ActiveAudioChannel.NONE, coordinator.activeChannel.value)
        assertEquals(ActiveAudioChannel.NONE, coordinator.lastActiveChannel.value)
    }

    @Test
    fun `pauseAll pauses both channels via sleepTimer integration`() {
        val coordinator = ActiveAudioCoordinator()
        var musicPaused = false
        var readAlongPaused = false
        coordinator.registerMusicPauseHandler { musicPaused = true }
        coordinator.registerReadAlongPauseHandler { readAlongPaused = true }
        val playerState = PlayerState(SessionPersistenceManager(), coordinator)

        coordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)
        playerState.sleepTimer.onTimerElapsed?.invoke()

        assertTrue(musicPaused)
        assertTrue(readAlongPaused)
        assertEquals(ActiveAudioChannel.NONE, coordinator.activeChannel.value)
    }
}
