package luzzr.muse.ui.screens.library.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.model.SortType
import luzzr.muse.feature.library.R
import luzzr.muse.ui.animation.MotionDuration
import luzzr.muse.ui.animation.MotionEasing
import luzzr.muse.ui.components.LocalReduceMotion
import luzzr.muse.ui.haptic.pressScale
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.MuseDimens
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens

@Composable
fun LibraryTabs(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    currentSortType: SortType,
    onSortChange: () -> Unit,
    modifier: Modifier = Modifier,
    songCount: Int = 0,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    showSearch: Boolean = true
) {
    val subTabs = listOf(
        stringResource(R.string.library_songs),
        stringResource(R.string.library_albums),
        stringResource(R.string.library_artists)
    )
    val reduceMotion = LocalReduceMotion.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var isSearchExpanded by rememberSaveable { mutableStateOf(searchQuery.isNotEmpty()) }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isNotEmpty() && !isSearchExpanded) {
            isSearchExpanded = true
        }
    }

    BackHandler(enabled = isSearchExpanded) {
        onSearchQueryChange("")
        keyboardController?.hide()
        isSearchExpanded = false
    }

    Column(modifier = modifier) {
        AnimatedContent(
            targetState = isSearchExpanded && showSearch,
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else if (targetState) {
                    (
                        fadeIn(tween(MotionDuration.medium1)) +
                            expandHorizontally(
                                animationSpec = tween(
                                    MotionDuration.medium2,
                                    easing = MotionEasing.emphasizedDecelerate
                                ),
                                expandFrom = Alignment.End
                            )
                        ).togetherWith(fadeOut(tween(MotionDuration.short)))
                } else {
                    fadeIn(tween(MotionDuration.medium1)).togetherWith(
                        fadeOut(tween(MotionDuration.short)) +
                            shrinkHorizontally(
                                animationSpec = tween(
                                    MotionDuration.medium1,
                                    easing = MotionEasing.accelerate
                                ),
                                shrinkTowards = Alignment.End
                            )
                    )
                }
            },
            label = "library_header_morph"
        ) { expanded ->
            if (expanded) {
                val focusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    runCatching { focusRequester.requestFocus() }
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MuseDimens.TouchTarget),
                    shape = MuseShapeTokens.Pill,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = AppSpacing.md, end = AppSpacing.xxs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = MuseIcons.Search,
                            contentDescription = stringResource(R.string.action_search),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(AppSpacing.xs))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.library_search),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { keyboardController?.hide() },
                                    onDone = { keyboardController?.hide() }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (searchQuery.isNotEmpty()) {
                                    onSearchQueryChange("")
                                } else {
                                    keyboardController?.hide()
                                    isSearchExpanded = false
                                }
                            }
                        ) {
                            Icon(
                                imageVector = MuseIcons.Close,
                                contentDescription = stringResource(R.string.action_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = MuseShapeTokens.Pill,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            subTabs.forEachIndexed { index, label ->
                                Surface(
                                    onClick = { onTabSelected(index) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                    shape = MuseShapeTokens.Pill,
                                    color = if (selectedTab == index) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    }
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selectedTab == index) {
                                                FontWeight.Medium
                                            } else {
                                                FontWeight.Normal
                                            },
                                            color = if (selectedTab == index) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showSearch) {
                        val searchInteraction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = { isSearchExpanded = true },
                            interactionSource = searchInteraction,
                            modifier = Modifier
                                .size(MuseDimens.TouchTarget)
                                .pressScale(searchInteraction, 0.94f),
                            shape = MuseShapeTokens.Pill,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = MuseIcons.Search,
                                    contentDescription = stringResource(R.string.action_search),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedTab == 0,
            enter = if (reduceMotion) {
                EnterTransition.None
            } else {
                fadeIn(tween(MotionDuration.medium1)) +
                    slideInVertically(tween(MotionDuration.medium1)) { -it / 2 }
            },
            exit = if (reduceMotion) {
                ExitTransition.None
            } else {
                fadeOut(tween(MotionDuration.short)) +
                    slideOutVertically(tween(MotionDuration.short)) { -it / 2 }
            }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = AppSpacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.library_song_count, songCount),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = AppSpacing.xxs)
                )

                AnimatedContent(
                    targetState = currentSortType,
                    transitionSpec = {
                        if (reduceMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            (fadeIn(tween(MotionDuration.medium1)) + slideInVertically { it / 3 })
                                .togetherWith(fadeOut(tween(MotionDuration.short)))
                        }
                    },
                    label = "sort_label"
                ) { sort ->
                    val sortLabel = stringResource(
                        when (sort) {
                            SortType.TITLE_ASC -> R.string.sort_title_asc
                            SortType.TITLE_DESC -> R.string.sort_title_desc
                            SortType.ARTIST_ASC -> R.string.sort_artist_asc
                            SortType.ARTIST_DESC -> R.string.sort_artist_desc
                            SortType.ALBUM_ASC -> R.string.sort_album_asc
                            SortType.ALBUM_DESC -> R.string.sort_album_desc
                            SortType.DURATION_ASC -> R.string.sort_duration_asc
                            SortType.DURATION_DESC -> R.string.sort_duration_desc
                            SortType.DATE_ADDED_DESC -> R.string.sort_date_desc
                            SortType.DATE_ADDED_ASC -> R.string.sort_date_asc
                        }
                    )
                    Surface(
                        onClick = onSortChange,
                        shape = MuseShapeTokens.Pill,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        ),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = AppSpacing.sm, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                MuseIcons.Sort,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.library_sort_prefix, sortLabel),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = AppSpacing.xxs)
                            )
                        }
                    }
                }
            }
        }
    }
}
