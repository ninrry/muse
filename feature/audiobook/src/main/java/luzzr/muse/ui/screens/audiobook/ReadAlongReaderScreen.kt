package luzzr.muse.ui.screens.audiobook

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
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
import luzzr.muse.ui.theme.LocalMuseDarkTheme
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
        onJumpToAnnotation = viewModel::jumpToAnnotation,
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
    onJumpToAnnotation: (ReadAlongAnnotation) -> Unit,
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
    var userScrolledAway by remember { mutableStateOf(false) }
    var resumeFollowNonce by remember { mutableIntStateOf(0) }
    val pendingSelection = remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val pendingRange = pendingSelection.value?.let { it.first..it.second }
    val book = state.book
    val chapter = state.chapterData?.chapter
    val appDarkTheme = LocalMuseDarkTheme.current
    val readerIsDark = state.settings.theme.isDark(appDarkTheme)
    val chrome = readerChromePalette(state.settings.theme)
    val reduceMotion = LocalReduceMotion.current
    ReaderSystemBarsSync(readerIsDark = readerIsDark, appDarkTheme = appDarkTheme)

    LaunchedEffect(chapter?.id, state.isPlaying) {
        if (!state.isPlaying) userScrolledAway = false
    }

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
                        resumeFollowNonce = resumeFollowNonce,
                        onUserScrollAway = { away -> userScrolledAway = away },
                        modifier = Modifier.fillMaxSize()
                    )
                    ReaderEdgeFeathering(
                        chrome = chrome,
                        chromeVisible = chromeVisible,
                        chapterFraction = if (state.settings.pagerMode == ReadAlongPagerMode.PAGED) {
                            state.progress.pageProgress
                        } else {
                            state.progress.scrollProgress
                        }.coerceIn(0f, 1f)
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

        ReadAlongTopChrome(
            bookTitle = book?.title ?: stringResource(R.string.readalong_reader_title),
            chapterTitle = chapter?.title?.takeIf { it.isNotBlank() },
            hasBook = book != null,
            chrome = chrome,
            chromeVisible = chromeVisible,
            jumpMode = jumpMode,
            reduceMotion = reduceMotion,
            onBack = onBack,
            onOpenToc = { showToc = true },
            onOpenSettings = { showSettings = true },
            onOpenMore = { showMoreActions = true },
            onCloseJumpMode = { jumpMode = false },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        )

        ResumeFollowPill(
            visible = userScrolledAway && state.isPlaying && state.settings.autoFollow && !chromeVisible,
            chrome = chrome,
            reduceMotion = reduceMotion,
            onClick = {
                userScrolledAway = false
                resumeFollowNonce += 1
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = AppSpacing.lg)
        )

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
                onAutoFollow = onAutoFollow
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
            onPick = {
                showAnnotations = false
                onJumpToAnnotation(it)
            },
            onDelete = onDeleteAnnotation,
            onDismiss = { showAnnotations = false }
        )
    }

    if (showMoreActions) {
        ReadAlongMoreSheet(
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
        val selectedQuote = remember(range, state.textIndex) {
            val plain = state.textIndex?.plainText.orEmpty()
            if (plain.isEmpty()) {
                ""
            } else {
                val s = range.first.coerceIn(0, plain.length)
                val e = (range.last + 1).coerceIn(s, plain.length)
                plain.substring(s, e).trim()
            }
        }
        AnnotationComposerDialog(
            range = range,
            selectedQuote = selectedQuote,
            onConfirm = { color, note ->
                onAddAnnotation(range.first, range.last + 1, color, note)
                pendingSelection.value = null
            },
            onDismiss = { pendingSelection.value = null }
        )
    }
}

@Composable
private fun ReaderSystemBarsSync(readerIsDark: Boolean, appDarkTheme: Boolean) {
    val context = LocalContext.current
    DisposableEffect(readerIsDark, appDarkTheme, context) {
        val window = (context as? Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !readerIsDark
                isAppearanceLightNavigationBars = !readerIsDark
            }
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !appDarkTheme
                    isAppearanceLightNavigationBars = !appDarkTheme
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.ReaderEdgeFeathering(
    chrome: ReadAlongChromePalette,
    chromeVisible: Boolean,
    chapterFraction: Float
) {
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .height(36.dp)
            .background(Brush.verticalGradient(colors = listOf(chrome.background, Color.Transparent)))
    )
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(52.dp)
            .background(Brush.verticalGradient(colors = listOf(Color.Transparent, chrome.background)))
    )
    if (!chromeVisible) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars)
                .fillMaxWidth(chapterFraction)
                .height(2.dp)
                .background(chrome.accent.copy(alpha = 0.65f))
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadAlongTopChrome(
    bookTitle: String,
    chapterTitle: String?,
    hasBook: Boolean,
    chrome: ReadAlongChromePalette,
    chromeVisible: Boolean,
    jumpMode: Boolean,
    reduceMotion: Boolean,
    onBack: () -> Unit,
    onOpenToc: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMore: () -> Unit,
    onCloseJumpMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        AnimatedVisibility(
            visible = chromeVisible,
            enter = if (reduceMotion) EnterTransition.None else MotionReader.chromeEnter,
            exit = if (reduceMotion) ExitTransition.None else MotionReader.chromeExit
        ) {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = bookTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        chapterTitle?.let {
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
                    IconButton(onClick = onOpenToc, enabled = hasBook) {
                        Icon(MuseIcons.Toc, contentDescription = stringResource(R.string.readalong_action_toc))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(MuseIcons.Settings, contentDescription = stringResource(R.string.readalong_action_settings))
                    }
                    IconButton(onClick = onOpenMore, enabled = hasBook) {
                        Icon(MuseIcons.MoreVert, contentDescription = stringResource(R.string.readalong_action_more))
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
                        modifier = Modifier.padding(start = AppSpacing.md, end = AppSpacing.xs, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.readalong_jump_mode_banner),
                            style = MaterialTheme.typography.labelMedium,
                            color = chrome.content
                        )
                        IconButton(onClick = onCloseJumpMode, modifier = Modifier.size(32.dp)) {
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
}

@Composable
private fun ResumeFollowPill(
    visible: Boolean,
    chrome: ReadAlongChromePalette,
    reduceMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = if (reduceMotion) EnterTransition.None else fadeIn(),
        exit = if (reduceMotion) ExitTransition.None else fadeOut(),
        modifier = modifier
    ) {
        Surface(
            onClick = onClick,
            shape = MuseShapeTokens.Pill,
            color = chrome.surface.copy(alpha = 0.96f),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = AppSpacing.md, vertical = AppSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    MuseIcons.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = chrome.accent
                )
                Spacer(Modifier.width(AppSpacing.xs))
                Text(
                    text = stringResource(R.string.readalong_resume_follow),
                    style = MaterialTheme.typography.labelMedium,
                    color = chrome.content
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadAlongMoreSheet(
    jumpMode: Boolean,
    hasChapter: Boolean,
    onDismiss: () -> Unit,
    onSearch: () -> Unit,
    onAddBookmark: () -> Unit,
    onShowAnnotations: () -> Unit,
    onShowBookmarks: () -> Unit,
    onToggleJumpMode: () -> Unit
) {
    MuseBottomSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.readalong_more_sheet_title)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = AppSpacing.sm, vertical = AppSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                onClick = {
                    onDismiss()
                    onSearch()
                },
                shape = MuseShapeTokens.Item,
                color = Color.Transparent
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.readalong_reader_search_hint)) },
                    leadingContent = { Icon(MuseIcons.Search, contentDescription = null) }
                )
            }
            Surface(
                onClick = {
                    onDismiss()
                    onAddBookmark()
                },
                shape = MuseShapeTokens.Item,
                color = Color.Transparent
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.readalong_bookmarks_add)) },
                    leadingContent = { Icon(MuseIcons.BookmarkAdd, contentDescription = null) }
                )
            }
            Surface(
                onClick = {
                    onDismiss()
                    onShowBookmarks()
                },
                shape = MuseShapeTokens.Item,
                color = Color.Transparent
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.readalong_bookmarks_title)) },
                    leadingContent = { Icon(MuseIcons.Book, contentDescription = null) }
                )
            }
            Surface(
                onClick = {
                    onDismiss()
                    onShowAnnotations()
                },
                shape = MuseShapeTokens.Item,
                color = Color.Transparent
            ) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.readalong_annotations_title)) },
                    leadingContent = { Icon(MuseIcons.Edit, contentDescription = null) }
                )
            }
            if (hasChapter) {
                Surface(
                    onClick = {
                        onDismiss()
                        onToggleJumpMode()
                    },
                    shape = MuseShapeTokens.Item,
                    color = if (jumpMode) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                ) {
                    ListItem(
                        headlineContent = {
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
                        leadingContent = { Icon(MuseIcons.GraphicEq, contentDescription = null) }
                    )
                }
            }
        }
    }
}
