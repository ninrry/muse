package luzzr.muse.ui.screens.audiobook

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import luzzr.muse.domain.model.ReadAlongAnnotation
import luzzr.muse.domain.model.ReadAlongAnnotationColor
import luzzr.muse.domain.model.ReadAlongBookmark
import luzzr.muse.domain.model.ReadAlongFontFamily
import luzzr.muse.domain.model.ReadAlongFontWeight
import luzzr.muse.domain.model.ReadAlongPagerMode
import luzzr.muse.domain.model.ReadAlongSearchHit
import luzzr.muse.domain.model.ReadAlongTheme
import luzzr.muse.feature.audiobook.R
import luzzr.muse.media.SleepTimerMode
import luzzr.muse.ui.animation.MotionReader
import luzzr.muse.ui.components.LocalReduceMotion
import luzzr.muse.ui.components.MuseBottomSheet
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
fun ReadAlongRoute(bookId: String, innerPadding: PaddingValues, onBack: () -> Unit, viewModel: ReadAlongViewModel = hiltViewModel()) {
    val state by viewModel.reader.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(bookId, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.beginReading(bookId)
                Lifecycle.Event.ON_STOP -> viewModel.endReading()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            viewModel.beginReading(bookId)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.endReading()
        }
    }
    val annotations by viewModel.observeAnnotations(bookId).collectAsStateWithLifecycle(initialValue = emptyList())
    val bookmarks by viewModel.observeBookmarks(bookId).collectAsStateWithLifecycle(initialValue = emptyList())
    val sleepTimerFlow = remember(viewModel) {
        viewModel.sleepTimer?.remainingMs ?: MutableStateFlow(null)
    }
    val sleepRemainingMs by sleepTimerFlow.collectAsStateWithLifecycle()
    LaunchedEffect(bookId) { viewModel.openBook(bookId) }
    BackHandler {
        viewModel.saveCurrentProgress()
        onBack()
    }
    ReadAlongScreen(
        state = state,
        annotations = annotations,
        bookmarks = bookmarks,
        sleepRemainingMs = sleepRemainingMs,
        outerPadding = innerPadding,
        onBack = {
            viewModel.saveCurrentProgress()
            onBack()
        },
        onTogglePlay = viewModel::togglePlay,
        onSeek = viewModel::seekTo,
        onJumpToText = viewModel::seekToTextRange,
        onTextRangeConsumed = viewModel::clearTextRangeRequest,
        onFragmentConsumed = viewModel::clearFragmentRequest,
        onScrollProgress = viewModel::saveScrollProgress,
        onPageProgress = viewModel::savePageProgress,
        onChapter = viewModel::switchChapter,
        onSentenceSeek = viewModel::seekToSentenceByHref,
        onTocJump = viewModel::seekToChapterByHref,
        onBookmarkJump = viewModel::jumpToBookmark,
        onStartSleepTimer = { mode -> viewModel.sleepTimer?.start(mode) },
        onCancelSleepTimer = { viewModel.sleepTimer?.stop() },
        onFontScale = viewModel::setFontScale,
        onFontFamily = viewModel::setFontFamily,
        onFontWeight = viewModel::setFontWeight,
        onLineHeight = viewModel::setLineHeightScale,
        onParagraphSpacing = viewModel::setParagraphSpacing,
        onPagerMode = viewModel::setPagerMode,
        onTheme = viewModel::setTheme,
        onAutoFollow = viewModel::setAutoFollow,
        onSpeed = viewModel::setPlaybackSpeed,
        onAddAnnotation = viewModel::addAnnotation,
        onDeleteAnnotation = viewModel::deleteAnnotation,
        onAddBookmark = viewModel::addBookmark,
        onDeleteBookmark = viewModel::deleteBookmark,
        onSearch = { query -> viewModel.searchBook(bookId, query) },
        onSearchHit = viewModel::jumpToSearchHit,
        onCloseSearch = viewModel::clearSearch
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadAlongScreen(
    state: ReadAlongReaderUiState,
    annotations: List<ReadAlongAnnotation>,
    bookmarks: List<ReadAlongBookmark>,
    sleepRemainingMs: Long?,
    outerPadding: PaddingValues,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onJumpToText: (Int, Int) -> Unit,
    onTextRangeConsumed: () -> Unit,
    onFragmentConsumed: () -> Unit,
    onScrollProgress: (Float) -> Unit,
    onPageProgress: (Float) -> Unit,
    onChapter: (Int, Boolean) -> Unit,
    onSentenceSeek: (String, String?) -> Unit,
    onTocJump: (String, String?) -> Unit,
    onBookmarkJump: (ReadAlongBookmark) -> Unit,
    onStartSleepTimer: (SleepTimerMode) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onFontScale: (Float) -> Unit,
    onFontFamily: (ReadAlongFontFamily) -> Unit,
    onFontWeight: (ReadAlongFontWeight) -> Unit,
    onLineHeight: (Float) -> Unit,
    onParagraphSpacing: (Float) -> Unit,
    onPagerMode: (ReadAlongPagerMode) -> Unit,
    onTheme: (ReadAlongTheme) -> Unit,
    onAutoFollow: (Boolean) -> Unit,
    onSpeed: (Float) -> Unit,
    onAddAnnotation: (Int, Int, ReadAlongAnnotationColor, String) -> Unit,
    onDeleteAnnotation: (String) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onSearch: (String) -> Unit,
    onSearchHit: (ReadAlongSearchHit) -> Unit,
    onCloseSearch: () -> Unit
) {
    var showToc by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showAnnotations by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showMoreActions by remember { mutableStateOf(false) }
    var jumpMode by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }
    val pendingSelection = remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val pendingRange = pendingSelection.value?.let { it.first..it.second }
    val book = state.book
    val chapter = state.chapterData?.chapter
    val chrome = readerChromePalette(state.settings.theme)
    val reduceMotion = LocalReduceMotion.current

    val previousReadingIndex = chapter?.index?.let { current -> book?.previousReadingChapterIndex(current) }
    val nextReadingIndex = chapter?.index?.let { current -> book?.nextReadingChapterIndex(current) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(chrome.background)
            .padding(outerPadding)
    ) {
        // Full-bleed reader surface: chrome visibility changes float over content
        // instead of resizing the WebView and jarring the scroll position.
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.isLoading -> LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 40.dp, vertical = 64.dp)
                )
                state.error != null -> Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = state.error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.size(AppSpacing.md))
                    Button(onClick = onBack) { Text(stringResource(R.string.readalong_reader_error_back)) }
                }
                state.chapterData != null && chapter != null && book != null -> Box(
                    modifier = Modifier.fillMaxSize()
                ) {
                    ReadAlongChapterView(
                        chapterData = state.chapterData,
                        packageRoot = book.packageRoot,
                        textIndex = state.textIndex,
                        activeUnitIndex = state.activeUnitIndex,
                        activeSentenceIndex = state.activeSentenceIndex,
                        isPlaying = state.isPlaying,
                        targetTextRange = state.requestedTextRange,
                        targetFragment = state.requestedFragment,
                        settings = state.settings,
                        annotations = annotations,
                        scrollProgress = state.progress.scrollProgress,
                        pageProgress = state.progress.pageProgress,
                        onScrollProgress = onScrollProgress,
                        onPageProgress = onPageProgress,
                        onTextRangeConsumed = onTextRangeConsumed,
                        onFragmentConsumed = onFragmentConsumed,
                        onPageBoundary = { delta ->
                            val target = if (delta < 0) previousReadingIndex else nextReadingIndex
                            target?.let { onChapter(it, state.isPlaying) }
                        },
                        onReaderTap = { chromeVisible = !chromeVisible },
                        onSeekToSentence = { href, elementId, _ -> onSentenceSeek(href, elementId) },
                        onLongPressSelection = { start, end ->
                            if (jumpMode) {
                                onJumpToText(start, end)
                                jumpMode = false
                            } else {
                                pendingSelection.value = start to end
                            }
                        },
                        jumpMode = jumpMode,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.readalong_reader_loading),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            AnimatedVisibility(
                visible = chromeVisible,
                enter = if (reduceMotion) EnterTransition.None else MotionReader.chromeEnter,
                exit = if (reduceMotion) ExitTransition.None else MotionReader.chromeExit
            ) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = book?.title ?: stringResource(R.string.readalong_reader_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            chapter?.title?.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    text = it,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chrome.secondary
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(MuseIcons.ArrowBack, contentDescription = stringResource(R.string.readalong_action_back))
                        }
                    },
                    actions = {
                        IconButton(onClick = { showToc = true }, enabled = book != null) {
                            Icon(MuseIcons.Toc, contentDescription = stringResource(R.string.readalong_action_toc))
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(MuseIcons.Settings, contentDescription = stringResource(R.string.readalong_action_settings))
                        }
                        Box {
                            IconButton(onClick = { showMoreActions = true }, enabled = book != null) {
                                Icon(MuseIcons.MoreVert, contentDescription = stringResource(R.string.readalong_action_more))
                            }
                            ReadAlongMoreMenu(
                                expanded = showMoreActions,
                                jumpMode = jumpMode,
                                hasChapter = chapter != null,
                                onDismiss = { showMoreActions = false },
                                onSearch = { showSearch = true },
                                onAddBookmark = { onAddBookmark("") },
                                onShowAnnotations = { showAnnotations = true },
                                onShowBookmarks = { showBookmarks = true },
                                onToggleJumpMode = { jumpMode = !jumpMode }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = chrome.background.copy(alpha = 0.94f),
                        scrolledContainerColor = chrome.surface,
                        navigationIconContentColor = chrome.content,
                        titleContentColor = chrome.content,
                        actionIconContentColor = chrome.content
                    )
                )
            }

            if (jumpMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.xs),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = MuseShapeTokens.Pill,
                        color = chrome.surface.copy(alpha = 0.96f),
                        tonalElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                start = AppSpacing.md,
                                end = AppSpacing.xs,
                                top = 4.dp,
                                bottom = 4.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.readalong_jump_mode_banner),
                                style = MaterialTheme.typography.labelMedium,
                                color = chrome.content
                            )
                            IconButton(
                                onClick = { jumpMode = false },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    MuseIcons.Close,
                                    contentDescription = stringResource(R.string.readalong_action_close_jump),
                                    modifier = Modifier.size(16.dp),
                                    tint = chrome.content
                                )
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = if (reduceMotion) EnterTransition.None else MotionReader.controlsEnter,
            exit = if (reduceMotion) ExitTransition.None else MotionReader.controlsExit,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ReadAlongControls(
                state = state,
                sleepRemainingMs = sleepRemainingMs,
                onTogglePlay = onTogglePlay,
                onSeek = onSeek,
                onCycleSpeed = {
                    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                    val current = state.settings.playbackSpeed
                    val nextIndex = speeds.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
                        .let { idx -> if (idx < 0) 1 else (idx + 1) % speeds.size }
                    onSpeed(speeds[nextIndex])
                },
                onOpenSleepTimer = { showSleepTimer = true },
                canPrevious = previousReadingIndex != null,
                canNext = nextReadingIndex != null,
                onPrevious = { previousReadingIndex?.let { onChapter(it, true) } },
                onNext = { nextReadingIndex?.let { onChapter(it, true) } }
            )
        }
    }

    if (showToc && book != null) {
        MuseBottomSheet(onDismiss = { showToc = false }, title = stringResource(R.string.readalong_reader_toc_title)) {
            TableOfContents(
                book = book,
                currentChapterId = chapter?.id,
                onSelect = { entry ->
                    showToc = false
                    onTocJump(entry.href, entry.fragment)
                }
            )
        }
    }

    if (showSettings) {
        MuseBottomSheet(onDismiss = { showSettings = false }, title = stringResource(R.string.readalong_reader_settings_title)) {
            ReaderSettingsSheet(
                state = state,
                onFontScale = onFontScale,
                onFontFamily = onFontFamily,
                onFontWeight = onFontWeight,
                onLineHeight = onLineHeight,
                onParagraphSpacing = onParagraphSpacing,
                onPagerMode = onPagerMode,
                onTheme = onTheme,
                onAutoFollow = onAutoFollow,
                onSpeed = onSpeed
            )
        }
    }

    if (showSearch) {
        SearchSheet(
            book = book,
            active = state.searchActive,
            results = state.searchResults,
            onSearch = onSearch,
            onPick = {
                onSearchHit(it)
                showSearch = false
            },
            onDismiss = {
                onCloseSearch()
                showSearch = false
            }
        )
    }

    if (showAnnotations) {
        AnnotationsSheet(
            annotations = annotations,
            onDelete = onDeleteAnnotation,
            onDismiss = { showAnnotations = false }
        )
    }

    if (showBookmarks) {
        BookmarksSheet(
            bookmarks = bookmarks,
            onPick = {
                onBookmarkJump(it)
                showBookmarks = false
            },
            onDelete = onDeleteBookmark,
            onDismiss = { showBookmarks = false }
        )
    }

    if (showSleepTimer) {
        SleepTimerSheet(
            remainingMs = sleepRemainingMs,
            onPick = { mode ->
                if (mode == SleepTimerMode.OFF) {
                    onCancelSleepTimer()
                } else {
                    onStartSleepTimer(mode)
                }
                showSleepTimer = false
            },
            onDismiss = { showSleepTimer = false }
        )
    }

    pendingRange?.let { range ->
        AnnotationComposerDialog(
            range = range,
            onConfirm = { color, note ->
                onAddAnnotation(range.first, range.last + 1, color, note)
                pendingSelection.value = null
            },
            onDismiss = { pendingSelection.value = null }
        )
    }
}

@Composable
private fun ReadAlongMoreMenu(
    expanded: Boolean,
    jumpMode: Boolean,
    hasChapter: Boolean,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
    onAddBookmark: () -> Unit,
    onShowAnnotations: () -> Unit,
    onShowBookmarks: () -> Unit,
    onToggleJumpMode: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.readalong_reader_search_hint)) },
            onClick = {
                onDismiss()
                onSearch()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.readalong_bookmarks_add)) },
            onClick = {
                onDismiss()
                onAddBookmark()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.readalong_annotations_title)) },
            onClick = {
                onDismiss()
                onShowAnnotations()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.readalong_bookmarks_title)) },
            onClick = {
                onDismiss()
                onShowBookmarks()
            }
        )
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (jumpMode) {
                            R.string.readalong_action_close_jump
                        } else {
                            R.string.readalong_action_jump_text
                        }
                    )
                )
            },
            enabled = hasChapter,
            onClick = {
                onDismiss()
                onToggleJumpMode()
            }
        )
    }
}
