package luzzr.muse.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import luzzr.muse.domain.model.MediaUsageType
import luzzr.muse.domain.model.ReadAlongUnit
import luzzr.muse.domain.model.readAlongActiveUnitIndex
import luzzr.muse.domain.repository.MediaUsageRepository
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * ExoPlayer-backed engine for audio already imported with a read-along package.
 * It never generates speech and never invents an audio path.
 */
@Singleton
class ReadAlongPlaybackEngine @Inject constructor(
    @ApplicationContext context: Context,
    private val usageRepository: MediaUsageRepository,
    private val activeAudioCoordinator: ActiveAudioCoordinator
) : ReadAlongAudioSource {
    constructor(
        context: Context,
        usageRepository: MediaUsageRepository
    ) : this(context, usageRepository, ActiveAudioCoordinator())

    private val appContext = context.applicationContext
    private var playerInstance: ExoPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ReadAlongPlaybackState())
    override val state: StateFlow<ReadAlongPlaybackState> = _state.asStateFlow()
    private var ticker: Job? = null
    private var currentBookId: String? = null
    private var currentChapterId: String? = null
    private var currentBookTitle: String = ""
    private var currentChapterTitle: String = ""
    private var currentCoverPath: String? = null
    private var currentSentenceUnits: List<ReadAlongUnit> = emptyList()
    private var currentSentenceStartMs: Long = 0L
    private var currentSentenceEndMs: Long = 0L
    private val usageTracker = BatchedUsageTracker()
    private var usageStarted = false
    private var completedChapterId: String? = null
    private var audioSource: AudioSource = AudioSource.None
    private var pendingSpeed: Float = 1f

    private sealed interface AudioSource {
        data object None : AudioSource
        data class File(val path: String) : AudioSource
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                activeAudioCoordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)
                startTicker()
            } else {
                stopTicker()
                activeAudioCoordinator.onChannelPaused(ActiveAudioChannel.READ_ALONG)
            }
            publish()
        }

        override fun onPlaybackStateChanged(playbackState: Int) = publish()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = publish()
    }

    init {
        activeAudioCoordinator.registerReadAlongPauseHandler {
            scope.launch { pause() }
        }
    }

    internal fun getOrCreatePlayer(): ExoPlayer {
        playerInstance?.let { return it }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        return ExoPlayer.Builder(appContext)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .also { created ->
                created.playbackParameters = PlaybackParameters(pendingSpeed)
                created.addListener(playerListener)
                playerInstance = created
            }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive && playerInstance?.isPlaying == true) {
                publish()
                delay(80L)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }

    override fun load(
        bookId: String,
        chapterId: String,
        units: List<ReadAlongUnit>,
        sentenceStartMs: Long,
        sentenceEndMs: Long,
        audioFile: String?,
        initialPositionMs: Long,
        autoPlay: Boolean,
        bookTitle: String,
        chapterTitle: String,
        coverPath: String?
    ) {
        flushUsage()
        usageTracker.reset()
        usageStarted = false
        currentBookId = bookId
        currentChapterId = chapterId
        currentBookTitle = bookTitle
        currentChapterTitle = chapterTitle
        currentCoverPath = coverPath
        currentSentenceUnits = units
        currentSentenceStartMs = sentenceStartMs
        currentSentenceEndMs = sentenceEndMs
        val path = audioFile?.takeIf { it.isNotBlank() && File(it).isFile }
        if (path == null) {
            flushUsage()
            audioSource = AudioSource.None
            stopTicker()
            playerInstance?.stop()
            stopService()
            _state.value = ReadAlongPlaybackState(
                bookId = bookId,
                currentChapterId = chapterId,
                bookTitle = bookTitle,
                chapterTitle = chapterTitle,
                coverPath = coverPath,
                speed = pendingSpeed
            )
            return
        }
        audioSource = AudioSource.File(path)
        val player = getOrCreatePlayer()
        val requestedUri = Uri.fromFile(File(path))
        val currentUri = player.currentMediaItem?.localConfiguration?.uri?.toString()
        val shouldReplace = currentUri != requestedUri.toString()
        val needsPrepare = shouldPrepareReadAlongMedia(
            currentUri = currentUri,
            requestedUri = requestedUri.toString(),
            isIdle = player.playbackState == Player.STATE_IDLE
        )
        if (shouldReplace) {
            val metadata = MediaMetadata.Builder()
                .setTitle(chapterTitle.ifBlank { bookTitle.ifBlank { chapterId } })
                .setDisplayTitle(chapterTitle.ifBlank { bookTitle.ifBlank { chapterId } })
                .setArtist(bookTitle)
                .setAlbumTitle(bookTitle)
                .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .apply {
                    coverPath
                        ?.takeIf { it.isNotBlank() && File(it).isFile }
                        ?.let { setArtworkUri(Uri.fromFile(File(it))) }
                }
                .build()
            player.setMediaItem(
                MediaItem.Builder()
                    .setMediaId(chapterId)
                    .setUri(requestedUri)
                    .setMediaMetadata(metadata)
                    .build()
            )
        }
        if (needsPrepare) {
            player.prepare()
        }
        player.seekTo(initialPositionMs.coerceAtLeast(0L))
        if (autoPlay) {
            activeAudioCoordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)
            startService(bookTitle, chapterTitle)
        }
        player.playWhenReady = autoPlay
        publish()
    }

    override fun seekTo(positionMs: Long) {
        flushUsage()
        playerInstance?.seekTo(positionMs.coerceAtLeast(0L))
        publish()
    }

    override fun setRate(rate: Float) {
        pendingSpeed = rate.coerceIn(0.5f, 3f)
        playerInstance?.playbackParameters = PlaybackParameters(pendingSpeed)
        publish()
    }

    override fun togglePlay() {
        val player = playerInstance ?: return
        if (player.isPlaying) {
            pause()
        } else if (player.currentMediaItem != null) {
            activeAudioCoordinator.onChannelPlayRequested(ActiveAudioChannel.READ_ALONG)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            startService(currentBookTitle, currentChapterTitle)
            player.play()
            publish()
        }
    }

    override fun pause() {
        val player = playerInstance ?: return
        if (player.isPlaying || player.playWhenReady) {
            player.pause()
        }
        stopTicker()
        activeAudioCoordinator.onChannelPaused(ActiveAudioChannel.READ_ALONG)
        publish()
    }

    override fun stop() {
        flushUsage()
        usageTracker.reset()
        usageStarted = false
        stopTicker()
        playerInstance?.stop()
        playerInstance?.clearMediaItems()
        currentBookId = null
        currentChapterId = null
        currentBookTitle = ""
        currentChapterTitle = ""
        currentCoverPath = null
        completedChapterId = null
        audioSource = AudioSource.None
        activeAudioCoordinator.onChannelStopped(ActiveAudioChannel.READ_ALONG)
        stopService()
        publish()
    }

    override fun unitIndexAt(positionMs: Long, units: List<ReadAlongUnit>): Int = readAlongActiveUnitIndex(units, positionMs)

    private fun startService(bookTitle: String?, chapterTitle: String?) {
        val title = bookTitle?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.readalong_default_title)
        val intent = Intent(appContext, ReadAlongPlaybackService::class.java)
            .putExtra(ReadAlongPlaybackService.EXTRA_TITLE, title)
            .putExtra(ReadAlongPlaybackService.EXTRA_SUBTITLE, chapterTitle.orEmpty())
        ContextCompat.startForegroundService(appContext, intent)
    }

    private fun stopService() {
        appContext.stopService(Intent(appContext, ReadAlongPlaybackService::class.java))
    }

    private fun publish() {
        val player = playerInstance
        val isPlaying = player?.isPlaying == true
        if (isPlaying && usageTracker.start()) {
            usageStarted = true
            currentBookId?.let { bookId ->
                scope.launch { usageRepository.recordPlayStart(MediaUsageType.AUDIOBOOK, bookId) }
            }
        } else if (isPlaying) {
            flushUsageBatch()
        } else {
            flushUsage()
        }
        val duration = player?.duration?.takeIf { it >= 0L } ?: 0L
        val playbackState = player?.playbackState ?: Player.STATE_IDLE
        _state.value = ReadAlongPlaybackState(
            bookId = currentBookId,
            currentChapterId = currentChapterId,
            bookTitle = currentBookTitle,
            chapterTitle = currentChapterTitle,
            coverPath = currentCoverPath,
            isPlaying = isPlaying,
            isEnded = playbackState == Player.STATE_ENDED,
            positionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L,
            durationMs = duration,
            speed = player?.playbackParameters?.speed ?: pendingSpeed
        )
        if (playbackState == Player.STATE_ENDED && completedChapterId != currentChapterId) {
            completedChapterId = currentChapterId
            currentBookId?.let { bookId ->
                scope.launch { usageRepository.recordCompletion(MediaUsageType.AUDIOBOOK, bookId) }
            }
            usageStarted = false
            usageTracker.reset()
        } else if (playbackState != Player.STATE_ENDED) {
            completedChapterId = null
        }
    }

    private fun flushUsageBatch() {
        val bookId = currentBookId ?: return
        val delta = usageTracker.takeBatch()
        if (delta > 0L && usageStarted) {
            scope.launch { usageRepository.recordListened(MediaUsageType.AUDIOBOOK, bookId, delta) }
        }
    }

    private fun flushUsage() {
        val delta = usageTracker.pause()
        val bookId = currentBookId
        if (delta > 0L && usageStarted && bookId != null) {
            scope.launch { usageRepository.recordListened(MediaUsageType.AUDIOBOOK, bookId, delta) }
        }
    }
}

data class ReadAlongPlaybackState(
    val currentChapterId: String? = null,
    val isPlaying: Boolean = false,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val bookId: String? = null,
    val bookTitle: String = "",
    val chapterTitle: String = "",
    val coverPath: String? = null
)
