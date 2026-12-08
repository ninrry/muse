package luzzr.muse.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.model.LrcLine
import luzzr.muse.domain.model.Song
import luzzr.muse.feature.player.R
import luzzr.muse.media.PlaybackRepeatMode
import luzzr.muse.media.SleepTimerMode
import luzzr.muse.ui.animation.MotionDuration
import luzzr.muse.ui.animation.MotionEasing
import luzzr.muse.ui.components.MuseBottomSheet
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.MuseDimens
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens
import luzzr.muse.ui.theme.WindowSize
import luzzr.muse.ui.theme.currentWindowSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    currentSong: Song?,
    isPlaying: Boolean,
    progressProvider: () -> Long,
    duration: Long,
    repeatMode: PlaybackRepeatMode,
    shuffleMode: Boolean,
    playlist: List<Song>,
    lyrics: List<LrcLine>,
    currentLyricLineProvider: () -> Int,
    positionProvider: () -> Long,
    lyricsLoading: Boolean,
    lyricsError: String?,
    lyricsOffsetMs: Long,
    prosodyAlignmentEnabled: Boolean = true,
    sleepTimerMode: SleepTimerMode?,
    sleepTimerRemaining: Long?,
    showLyrics: Boolean,
    dialogState: PlayerDialogState,
    innerPadding: PaddingValues = PaddingValues(),
    onBack: () -> Unit = {},
    onToggleLyrics: () -> Unit = {},
    onShowQueue: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onToggleRepeat: () -> Unit = {},
    onShowSleepTimer: () -> Unit = {},
    onDismissDialog: () -> Unit = {},
    /** second arg = custom minutes when mode is CUSTOM */
    onSetSleepTimer: (SleepTimerMode, Int?) -> Unit = { _, _ -> },
    onClearSleepTimer: () -> Unit = {},
    onAdjustLyricsOffset: (Long) -> Unit = {},
    onCalibrateLyricsOffset: (Long) -> Unit = {},
    onResetLyricsOffset: () -> Unit = {},
    onCommitLyricsOffset: () -> Unit = {},
    onSearchLyrics: () -> Unit = {},
    onToggleProsodyAlignment: (Boolean) -> Unit = {},
    onPlaySongAtIndex: (Int) -> Unit = {},
    reduceMotion: Boolean = false
) {
    var showMoreSheet by remember { mutableStateOf(false) }
    var isCalibrationMode by rememberSaveable(currentSong?.id) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (currentSong != null) {
            PlayerAmbientBackdrop(
                isPlaying = isPlaying,
                reduceMotion = reduceMotion
            )
        }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                PlayerTopBar(
                    showLyrics = showLyrics,
                    currentSong = currentSong,
                    hasSleepTimer = sleepTimerMode != null,
                    onBack = onBack,
                    onToggleLyrics = onToggleLyrics,
                    onShowMore = { showMoreSheet = true }
                )
            }
        ) { padding ->
            if (currentSong == null) {
                EmptyPlayerState(modifier = Modifier.padding(padding))
                return@Scaffold
            }

            val windowSize = currentWindowSize()

            when (windowSize) {
                WindowSize.Medium, WindowSize.Expanded -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(bottom = innerPadding.calculateBottomPadding())
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.5f)
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = AppSpacing.lg),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(Modifier.height(AppSpacing.md))
                            AlbumArtSection(song = currentSong, isPlaying = isPlaying)
                            Spacer(Modifier.height(AppSpacing.md))
                            SongInfoSection(song = currentSong)
                            Spacer(Modifier.height(AppSpacing.xs))
                        }
                        Column(
                            modifier = Modifier
                                .weight(0.5f)
                                .fillMaxSize()
                                .padding(horizontal = AppSpacing.lg)
                        ) {
                            if (showLyrics) {
                                LyricsPanel(
                                    song = currentSong,
                                    lyrics = lyrics,
                                    currentLyricLineProvider = currentLyricLineProvider,
                                    positionProvider = positionProvider,
                                    lyricsLoading = lyricsLoading,
                                    lyricsError = lyricsError,
                                    lyricsOffsetMs = lyricsOffsetMs,
                                    onAdjustLyricsOffset = onAdjustLyricsOffset,
                                    onCalibrateLyricsOffset = onCalibrateLyricsOffset,
                                    onResetLyricsOffset = onResetLyricsOffset,
                                    onCommitLyricsOffset = onCommitLyricsOffset,
                                    onSearchLyrics = onSearchLyrics,
                                    onSeek = onSeek,
                                    modifier = Modifier.weight(1f),
                                    showSongHeader = false,
                                    reduceMotion = reduceMotion,
                                    isPlaying = isPlaying,
                                    durationMs = duration,
                                    isCalibrationMode = isCalibrationMode,
                                    onCalibrationModeChange = { isCalibrationMode = it }
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            PlaybackControls(
                                modifier = Modifier.padding(horizontal = AppSpacing.lg),
                                duration = duration,
                                progressProvider = progressProvider,
                                isPlaying = isPlaying,
                                repeatMode = repeatMode,
                                shuffleMode = shuffleMode,
                                onSeek = onSeek,
                                onTogglePlayPause = onTogglePlayPause,
                                onSkipNext = onSkipNext,
                                onSkipPrevious = onSkipPrevious,
                                onCyclePlayMode = onToggleRepeat,
                                onShowQueue = onShowQueue
                            )
                            Spacer(Modifier.height(AppSpacing.sm))
                        }
                    }
                }
                WindowSize.Compact -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(bottom = innerPadding.calculateBottomPadding())
                    ) {
                        AnimatedContent(
                            targetState = showLyrics,
                            modifier = Modifier.weight(1f),
                            transitionSpec = {
                                if (reduceMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else if (targetState) {
                                    (
                                        slideInVertically(
                                            animationSpec = tween(MotionDuration.medium2, easing = MotionEasing.emphasizedDecelerate),
                                            initialOffsetY = { it / 8 }
                                        ) + fadeIn(tween(MotionDuration.medium2))
                                        ).togetherWith(
                                        fadeOut(tween(MotionDuration.short)) +
                                            scaleOutCompat()
                                    )
                                } else {
                                    (
                                        fadeIn(tween(MotionDuration.medium2)) +
                                            scaleIn(
                                                initialScale = 0.96f,
                                                animationSpec = tween(MotionDuration.medium2, easing = MotionEasing.emphasizedDecelerate)
                                            )
                                        ).togetherWith(
                                        slideOutVertically(
                                            animationSpec = tween(MotionDuration.medium1, easing = MotionEasing.accelerate),
                                            targetOffsetY = { it / 10 }
                                        ) + fadeOut(tween(MotionDuration.medium1))
                                    )
                                }
                            },
                            label = "player_lyrics_toggle"
                        ) { lyricsMode ->
                            if (lyricsMode) {
                                LyricsPanel(
                                    song = currentSong,
                                    lyrics = lyrics,
                                    currentLyricLineProvider = currentLyricLineProvider,
                                    positionProvider = positionProvider,
                                    lyricsLoading = lyricsLoading,
                                    lyricsError = lyricsError,
                                    lyricsOffsetMs = lyricsOffsetMs,
                                    onAdjustLyricsOffset = onAdjustLyricsOffset,
                                    onCalibrateLyricsOffset = onCalibrateLyricsOffset,
                                    onResetLyricsOffset = onResetLyricsOffset,
                                    onCommitLyricsOffset = onCommitLyricsOffset,
                                    onSearchLyrics = onSearchLyrics,
                                    onSeek = onSeek,
                                    modifier = Modifier.fillMaxSize(),
                                    showSongHeader = false,
                                    reduceMotion = reduceMotion,
                                    isPlaying = isPlaying,
                                    durationMs = duration,
                                    isCalibrationMode = isCalibrationMode,
                                    onCalibrationModeChange = { isCalibrationMode = it }
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = AppSpacing.lg),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Spacer(Modifier.height(AppSpacing.md))
                                    AlbumArtSection(
                                        song = currentSong,
                                        isPlaying = isPlaying,
                                        onClick = onToggleLyrics
                                    )
                                    Spacer(Modifier.height(AppSpacing.md))
                                    SongInfoSection(song = currentSong)
                                    Spacer(Modifier.height(AppSpacing.xs))
                                }
                            }
                        }

                        PlaybackControls(
                            modifier = Modifier.padding(horizontal = AppSpacing.lg),
                            duration = duration,
                            progressProvider = progressProvider,
                            isPlaying = isPlaying,
                            repeatMode = repeatMode,
                            shuffleMode = shuffleMode,
                            onSeek = onSeek,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipNext = onSkipNext,
                            onSkipPrevious = onSkipPrevious,
                            onCyclePlayMode = onToggleRepeat,
                            onShowQueue = onShowQueue
                        )

                        Spacer(Modifier.height(AppSpacing.sm))
                    }
                }
            }
        }
    }

    if (showMoreSheet && currentSong != null) {
        MuseBottomSheet(
            onDismiss = { showMoreSheet = false },
            title = stringResource(R.string.player_more_sheet_title)
        ) {
            val timerSummary = sleepTimerRemaining?.let { formatTime(it) }
                ?: stringResource(R.string.sleep_timer_off)
            PlayerMoreSheetRow(
                icon = MuseIcons.Timer,
                label = stringResource(R.string.player_sleep_timer),
                trailing = timerSummary,
                onClick = {
                    showMoreSheet = false
                    onShowSleepTimer()
                }
            )
            PlayerMoreSheetRow(
                icon = MuseIcons.Search,
                label = stringResource(R.string.lyrics_search_title),
                onClick = {
                    showMoreSheet = false
                    onSearchLyrics()
                }
            )
            val offsetSummary = if (lyricsOffsetMs == 0L) {
                stringResource(R.string.player_lyrics_offset_unadjusted)
            } else {
                stringResource(R.string.player_lyrics_offset_adjusted, lyricsOffsetMs / 1000.0)
            }
            PlayerMoreSheetRow(
                icon = MuseIcons.Tune,
                label = stringResource(R.string.player_calibration_adjust),
                trailing = offsetSummary,
                onClick = {
                    showMoreSheet = false
                    if (!showLyrics) onToggleLyrics()
                    isCalibrationMode = true
                }
            )
            PlayerMoreSheetSwitchRow(
                icon = MuseIcons.MusicNote,
                label = stringResource(R.string.player_lyrics_prosody_align),
                checked = prosodyAlignmentEnabled,
                onCheckedChange = onToggleProsodyAlignment
            )
            Spacer(Modifier.height(AppSpacing.sm))
        }
    }

    // Dialog overlays - managed by PlayerDialogState
    when (dialogState) {
        PlayerDialogState.Queue -> {
            QueueBottomSheet(
                playlist = playlist,
                currentSong = currentSong,
                onPlaySong = { index ->
                    onPlaySongAtIndex(index)
                    onDismissDialog()
                },
                onDismiss = onDismissDialog
            )
        }
        PlayerDialogState.SleepTimer -> {
            SleepTimerDialog(
                currentMode = sleepTimerMode,
                remainingMs = sleepTimerRemaining,
                onSelect = { mode, minutes ->
                    if (mode == SleepTimerMode.OFF) {
                        onClearSleepTimer()
                    } else {
                        onSetSleepTimer(mode, minutes)
                    }
                    onDismissDialog()
                },
                onDismiss = onDismissDialog
            )
        }
        PlayerDialogState.None -> { /* nothing */ }
    }
}

private fun scaleOutCompat() = scaleOut(
    targetScale = 0.96f,
    animationSpec = tween(MotionDuration.short)
)

@Composable
private fun PlayerAmbientBackdrop(isPlaying: Boolean, reduceMotion: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val drift = if (isPlaying && !reduceMotion) {
        val infinite = rememberInfiniteTransition(label = "ambient_drift")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 14_000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_phase"
        ).value
    } else {
        0.25f
    }
    val alphaScale = if (isPlaying) 1f else 0.65f
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val orb1Center = Offset(w * (0.18f + 0.12f * drift), h * (0.14f + 0.06f * drift))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primary.copy(alpha = 0.18f * alphaScale),
                    Color.Transparent
                ),
                center = orb1Center,
                radius = w * 0.72f
            ),
            radius = w * 0.72f,
            center = orb1Center
        )
        val orb2Center = Offset(w * (0.85f - 0.12f * drift), h * (0.76f - 0.08f * drift))
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    tertiary.copy(alpha = 0.14f * alphaScale),
                    Color.Transparent
                ),
                center = orb2Center,
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = orb2Center
        )
    }
}

@Composable
private fun PlayerMoreSheetRow(icon: ImageVector, label: String, trailing: String? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseDimens.TouchTarget)
            .clip(MuseShapeTokens.Item)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = AppSpacing.xs, vertical = AppSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(AppSpacing.md))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlayerMoreSheetSwitchRow(icon: ImageVector, label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MuseDimens.TouchTarget)
            .clip(MuseShapeTokens.Item)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = { onCheckedChange(!checked) }
            )
            .padding(horizontal = AppSpacing.xs, vertical = AppSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(AppSpacing.md))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun EmptyPlayerState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                MuseIcons.MusicNote,
                contentDescription = null,
                modifier = Modifier
                    .size(MuseDimens.ArtworkSizePlayer)
                    .graphicsLayer { alpha = 0.45f },
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(AppSpacing.md))
            Text(
                stringResource(R.string.player_not_playing),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
            Spacer(Modifier.height(AppSpacing.xs))
            Text(
                stringResource(R.string.player_select_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    }
}
