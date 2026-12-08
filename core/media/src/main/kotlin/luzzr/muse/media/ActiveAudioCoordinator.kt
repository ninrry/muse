package luzzr.muse.media

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ActiveAudioChannel {
    NONE,
    MUSIC,
    READ_ALONG
}

/**
 * Coordinates mutually exclusive active playback across [MusicService] and [ReadAlongPlaybackEngine],
 * provides unified pause-all control for [SleepTimerController], and remembers which channel was most
 * recently active so the MiniPlayer can display the right surface.
 */
@Singleton
class ActiveAudioCoordinator @Inject constructor() {

    private val _activeChannel = MutableStateFlow(ActiveAudioChannel.NONE)
    val activeChannel: StateFlow<ActiveAudioChannel> = _activeChannel.asStateFlow()

    private val _lastActiveChannel = MutableStateFlow(ActiveAudioChannel.NONE)
    val lastActiveChannel: StateFlow<ActiveAudioChannel> = _lastActiveChannel.asStateFlow()

    @Volatile
    private var musicPauseHandler: (() -> Unit)? = null

    @Volatile
    private var readAlongPauseHandler: (() -> Unit)? = null

    fun registerMusicPauseHandler(handler: () -> Unit) {
        musicPauseHandler = handler
    }

    fun unregisterMusicPauseHandler() {
        musicPauseHandler = null
    }

    fun registerReadAlongPauseHandler(handler: () -> Unit) {
        readAlongPauseHandler = handler
    }

    fun unregisterReadAlongPauseHandler() {
        readAlongPauseHandler = null
    }

    fun onChannelPlayRequested(channel: ActiveAudioChannel) {
        if (channel == ActiveAudioChannel.NONE) return
        when (channel) {
            ActiveAudioChannel.MUSIC -> readAlongPauseHandler?.invoke()
            ActiveAudioChannel.READ_ALONG -> musicPauseHandler?.invoke()
            ActiveAudioChannel.NONE -> Unit
        }
        _activeChannel.value = channel
        _lastActiveChannel.value = channel
    }

    fun onChannelPaused(channel: ActiveAudioChannel) {
        if (channel == ActiveAudioChannel.NONE) return
        if (_activeChannel.value == channel) {
            _activeChannel.value = ActiveAudioChannel.NONE
        }
    }

    fun onChannelStopped(channel: ActiveAudioChannel) {
        if (channel == ActiveAudioChannel.NONE) return
        if (_activeChannel.value == channel) {
            _activeChannel.value = ActiveAudioChannel.NONE
        }
        if (_lastActiveChannel.value == channel) {
            _lastActiveChannel.value = ActiveAudioChannel.NONE
        }
    }

    fun pauseAll() {
        musicPauseHandler?.invoke()
        readAlongPauseHandler?.invoke()
        _activeChannel.value = ActiveAudioChannel.NONE
    }
}
