package luzzr.muse.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@AndroidEntryPoint
class ReadAlongPlaybackService : MediaSessionService() {

    @Inject lateinit var engine: ReadAlongPlaybackEngine

    private var mediaSession: MediaSession? = null
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var stateObserverJob: Job? = null
    private var coverLoadJob: Job? = null
    private var cachedCoverPath: String? = null
    private var cachedCoverBitmap: Bitmap? = null
    private var lastNotificationSignature: NotificationSignature? = null

    private data class NotificationSignature(
        val bookTitle: String,
        val chapterTitle: String,
        val isPlaying: Boolean,
        val coverPath: String?
    )

    override fun onCreate() {
        super.onCreate()
        createChannel()

        val player = engine.getOrCreatePlayer()
        val sessionBuilder = MediaSession.Builder(this, player)
            .setId(SESSION_ID)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launchIntent ->
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            sessionBuilder.setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
        val session = sessionBuilder.build()
        mediaSession = session
        addSession(session)

        stateObserverJob = serviceScope.launch {
            engine.state.collect { state ->
                val signature = NotificationSignature(
                    bookTitle = state.bookTitle,
                    chapterTitle = state.chapterTitle,
                    isPlaying = state.isPlaying,
                    coverPath = state.coverPath
                )
                if (signature != lastNotificationSignature) {
                    lastNotificationSignature = signature
                    loadCoverAsync(state.coverPath)
                    updateNotification()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> engine.togglePlay()
            ACTION_STOP -> {
                engine.stop()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val extraTitle = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
        val extraSubtitle = intent?.getStringExtra(EXTRA_SUBTITLE)?.takeIf { it.isNotBlank() }
        promoteForeground(extraTitle, extraSubtitle)
        return START_NOT_STICKY
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    @OptIn(UnstableApi::class)
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        // [ATT-06] Manage NOTIFICATION_ID = 4108 explicitly to never collide with MusicService (1001).
        if (startInForegroundRequired) {
            promoteForeground()
        } else {
            updateNotification()
        }
    }

    override fun onDestroy() {
        coverLoadJob?.cancel()
        stateObserverJob?.cancel()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun promoteForeground(fallbackTitle: String? = null, fallbackSubtitle: String? = null) {
        loadCoverAsync(engine.state.value.coverPath)
        val notification = buildNotification(fallbackTitle, fallbackSubtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        if (mediaSession == null) return
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification())
    }

    @OptIn(UnstableApi::class)
    private fun buildNotification(fallbackTitle: String? = null, fallbackSubtitle: String? = null): Notification {
        val currentState = engine.state.value
        val title = currentState.bookTitle.ifBlank {
            fallbackTitle ?: getString(R.string.readalong_default_title)
        }
        val subtitle = currentState.chapterTitle.ifBlank {
            fallbackSubtitle ?: getString(R.string.readalong_notification_channel_desc)
        }
        val isPlaying = currentState.isPlaying
        val contentIntent = mediaSession?.sessionActivity ?: packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val playPauseIntent = PendingIntent.getForegroundService(
            this,
            10,
            Intent(this, ReadAlongPlaybackService::class.java).setAction(ACTION_PLAY_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(currentCoverBitmap())
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(isPlaying)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                NotificationCompat.Action.Builder(
                    if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    getString(if (isPlaying) R.string.player_pause else R.string.player_play),
                    playPauseIntent
                ).build()
            )
            .setStyle(
                mediaSession?.let { session ->
                    MediaStyleNotificationHelper.MediaStyle(session)
                        .setShowActionsInCompactView(0)
                }
            )
            .build()
    }

    private fun currentCoverBitmap(): Bitmap? {
        val path = engine.state.value.coverPath ?: return null
        return if (path == cachedCoverPath) cachedCoverBitmap else null
    }

    private fun loadCoverAsync(coverPath: String?) {
        if (coverPath.isNullOrBlank()) {
            coverLoadJob?.cancel()
            cachedCoverPath = null
            cachedCoverBitmap = null
            return
        }
        if (coverPath == cachedCoverPath && cachedCoverBitmap != null) return
        coverLoadJob?.cancel()
        coverLoadJob = serviceScope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodeSampledCover(coverPath) }
            if (engine.state.value.coverPath == coverPath) {
                cachedCoverPath = coverPath
                cachedCoverBitmap = bitmap
                updateNotification()
            }
        }
    }

    private fun decodeSampledCover(coverPath: String): Bitmap? {
        return try {
            val file = File(coverPath)
            if (!file.isFile) return null
            val bytes = file.readBytes()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > COVER_MAX_PX) {
                sampleSize *= 2
            }
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sampleSize }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.readalong_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.readalong_notification_channel_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SUBTITLE = "extra_subtitle"
        const val ACTION_PLAY_PAUSE = "luzzr.muse.readalong.action.PLAY_PAUSE"
        const val ACTION_STOP = "luzzr.muse.readalong.action.STOP"
        private const val SESSION_ID = "readalong_session"
        private const val CHANNEL_ID = "readalong-playback"
        private const val NOTIFICATION_ID = 4108
        private const val COVER_MAX_PX = 256
    }
}
