package luzzr.muse.ui.screens.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.model.Song
import luzzr.muse.feature.player.R
import luzzr.muse.ui.animation.MotionDuration
import luzzr.muse.ui.components.LocalReduceMotion
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerTopBar(
    showLyrics: Boolean,
    currentSong: Song?,
    hasSleepTimer: Boolean = false,
    onBack: () -> Unit,
    onToggleLyrics: () -> Unit,
    onShowMore: () -> Unit
) {
    val reduceMotion = LocalReduceMotion.current
    val toggleDesc = stringResource(
        if (showLyrics) R.string.player_toggle_artwork else R.string.player_toggle_lyrics
    )
    CenterAlignedTopAppBar(
        title = {
            val interaction = remember { MutableInteractionSource() }
            if (showLyrics && currentSong != null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(MuseShapeTokens.Item)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onToggleLyrics
                        )
                        .semantics {
                            contentDescription = toggleDesc
                            role = Role.Button
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = currentSong.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = currentSong.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                val dot0Width by animateDpAsState(
                    targetValue = if (!showLyrics) 18.dp else 6.dp,
                    animationSpec = if (reduceMotion) snap() else tween(MotionDuration.medium1),
                    label = "dot0"
                )
                val dot1Width by animateDpAsState(
                    targetValue = if (showLyrics) 18.dp else 6.dp,
                    animationSpec = if (reduceMotion) snap() else tween(MotionDuration.medium1),
                    label = "dot1"
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(MuseShapeTokens.Pill)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onToggleLyrics
                        )
                        .semantics {
                            contentDescription = toggleDesc
                            role = Role.Button
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(dot0Width)
                            .height(6.dp)
                            .clip(MuseShapeTokens.Pill)
                            .background(
                                if (!showLyrics) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                    )
                    Box(
                        modifier = Modifier
                            .width(dot1Width)
                            .height(6.dp)
                            .clip(MuseShapeTokens.Pill)
                            .background(
                                if (showLyrics) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            )
                    )
                }
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = MuseIcons.ChevronDown,
                    contentDescription = stringResource(R.string.player_back)
                )
            }
        },
        actions = {
            IconButton(onClick = onShowMore) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = MuseIcons.MoreVert,
                        contentDescription = stringResource(R.string.player_more_options)
                    )
                    if (hasSleepTimer) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent
        )
    )
}
