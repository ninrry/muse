package luzzr.muse.ui.screens.audiobook

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import luzzr.muse.domain.model.ReadAlongAnnotation
import luzzr.muse.domain.model.ReadAlongAnnotationColor
import luzzr.muse.domain.model.ReadAlongBook
import luzzr.muse.domain.model.ReadAlongBookmark
import luzzr.muse.domain.model.ReadAlongFontFamily
import luzzr.muse.domain.model.ReadAlongFontWeight
import luzzr.muse.domain.model.ReadAlongPagerMode
import luzzr.muse.domain.model.ReadAlongSearchHit
import luzzr.muse.domain.model.ReadAlongTheme
import luzzr.muse.domain.model.ReadAlongTocEntry
import luzzr.muse.feature.audiobook.R
import luzzr.muse.media.SleepTimerMode
import luzzr.muse.ui.components.MuseAlertDialog
import luzzr.muse.ui.components.MuseBottomSheet
import luzzr.muse.ui.theme.AppSpacing
import luzzr.muse.ui.theme.MuseIcons
import luzzr.muse.ui.theme.MuseShapeTokens
import kotlin.math.roundToInt

@Composable
internal fun TableOfContents(book: ReadAlongBook, currentChapterId: String?, onSelect: (ReadAlongTocEntry) -> Unit) {
    val toc = book.toc
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm)
    ) {
        if (toc.isEmpty()) {
            Text(
                text = stringResource(R.string.readalong_reader_toc_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(toc, key = { it.id }) { entry ->
                    val isCurrent = book.chapters.getOrNull(entry.chapterIndex)?.id == currentChapterId
                    Surface(
                        onClick = { onSelect(entry) },
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                        shape = MuseShapeTokens.Item
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = (entry.depth * AppSpacing.md.value).dp,
                                    end = AppSpacing.sm,
                                    top = 10.dp,
                                    bottom = 10.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isCurrent) {
                                Icon(
                                    MuseIcons.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(AppSpacing.xs))
                            }
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReaderSettingsSheet(
    state: ReadAlongReaderUiState,
    onFontScale: (Float) -> Unit,
    onFontFamily: (ReadAlongFontFamily) -> Unit,
    onFontWeight: (ReadAlongFontWeight) -> Unit,
    onLineHeight: (Float) -> Unit,
    onParagraphSpacing: (Float) -> Unit,
    onPagerMode: (ReadAlongPagerMode) -> Unit,
    onTheme: (ReadAlongTheme) -> Unit,
    onAutoFollow: (Boolean) -> Unit,
    onSpeed: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.md)
    ) {
        Text(
            stringResource(
                R.string.readalong_reader_settings_font,
                (state.settings.fontScale * 100).roundToInt()
            ),
            style = MaterialTheme.typography.labelLarge
        )
        Slider(value = state.settings.fontScale, onValueChange = onFontScale, valueRange = 0.6f..2.0f)
        Text(stringResource(R.string.readalong_reader_font_family), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            ReadAlongFontFamily.values().forEach { family ->
                FilterChip(
                    selected = state.settings.fontFamily == family,
                    onClick = { onFontFamily(family) },
                    label = { Text(fontFamilyLabel(family)) }
                )
            }
        }
        Text(stringResource(R.string.readalong_reader_font_weight), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            ReadAlongFontWeight.values().forEach { weight ->
                FilterChip(
                    selected = state.settings.fontWeight == weight,
                    onClick = { onFontWeight(weight) },
                    label = { Text(fontWeightLabel(weight)) }
                )
            }
        }
        Text(
            stringResource(
                R.string.readalong_reader_settings_line_height,
                state.settings.lineHeightScale.formatOneDecimal()
            ),
            style = MaterialTheme.typography.labelLarge
        )
        Slider(value = state.settings.lineHeightScale, onValueChange = onLineHeight, valueRange = 1.1f..2.6f)
        Text(
            stringResource(
                R.string.readalong_reader_paragraph_spacing,
                state.settings.paragraphSpacing.formatOneDecimal()
            ),
            style = MaterialTheme.typography.labelLarge
        )
        Slider(value = state.settings.paragraphSpacing, onValueChange = onParagraphSpacing, valueRange = 0.5f..2.5f)
        Text(stringResource(R.string.readalong_reader_pager_mode), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            FilterChip(
                selected = state.settings.pagerMode == ReadAlongPagerMode.SCROLL,
                onClick = { onPagerMode(ReadAlongPagerMode.SCROLL) },
                label = { Text(stringResource(R.string.readalong_reader_pager_scroll)) }
            )
            FilterChip(
                selected = state.settings.pagerMode == ReadAlongPagerMode.PAGED,
                onClick = { onPagerMode(ReadAlongPagerMode.PAGED) },
                label = { Text(stringResource(R.string.readalong_reader_pager_paged)) }
            )
        }
        Text(stringResource(R.string.readalong_reader_settings_theme), style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            ReadAlongTheme.values().forEach { theme ->
                FilterChip(
                    selected = state.settings.theme == theme,
                    onClick = { onTheme(theme) },
                    label = { Text(themeLabel(theme)) }
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(MuseIcons.Speed, contentDescription = null)
            Spacer(Modifier.width(AppSpacing.xs))
            Text(
                stringResource(
                    R.string.readalong_reader_settings_speed,
                    state.settings.playbackSpeed.formatOneDecimal() + "x"
                ),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Slider(value = state.settings.playbackSpeed, onValueChange = onSpeed, valueRange = 0.5f..3f)
        FilterChip(
            selected = state.settings.autoFollow,
            onClick = { onAutoFollow(!state.settings.autoFollow) },
            label = { Text(stringResource(R.string.readalong_reader_settings_auto_follow)) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchSheet(
    book: ReadAlongBook?,
    active: Boolean,
    results: List<ReadAlongSearchHit>,
    onSearch: (String) -> Unit,
    onPick: (ReadAlongSearchHit) -> Unit,
    onDismiss: () -> Unit
) {
    MuseBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            var query by remember { mutableStateOf("") }
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    onSearch(it)
                },
                label = { Text(stringResource(R.string.readalong_reader_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (results.isEmpty() && active && query.isNotBlank()) {
                Text(
                    text = stringResource(R.string.readalong_reader_search_no_results),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (results.isNotEmpty()) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(results) { hit ->
                        val chapterTitle = remember(book, hit.chapterId, hit.chapterHref) {
                            book?.chapters?.firstOrNull {
                                it.id == hit.chapterId || it.href == hit.chapterHref
                            }?.title.orEmpty().ifBlank { hit.chapterId }
                        }
                        Surface(
                            onClick = { onPick(hit) },
                            shape = MuseShapeTokens.Item,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(modifier = Modifier.padding(horizontal = AppSpacing.sm, vertical = 8.dp)) {
                                Text(hit.excerpt, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = chapterTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepTimerSheet(remainingMs: Long?, onPick: (SleepTimerMode) -> Unit, onDismiss: () -> Unit) {
    MuseBottomSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.readalong_sleep_timer_title)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xs)
        ) {
            val presets = listOf(
                SleepTimerMode.MIN_15 to "15 分钟",
                SleepTimerMode.MIN_30 to "30 分钟",
                SleepTimerMode.MIN_45 to "45 分钟",
                SleepTimerMode.MIN_60 to "60 分钟"
            )
            presets.forEach { (mode, label) ->
                Surface(
                    onClick = { onPick(mode) },
                    shape = MuseShapeTokens.Item,
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    ListItem(
                        headlineContent = { Text(label) }
                    )
                }
            }
            if (remainingMs != null) {
                Surface(
                    onClick = { onPick(SleepTimerMode.OFF) },
                    shape = MuseShapeTokens.Item,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.readalong_sleep_timer_off),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnotationsSheet(annotations: List<ReadAlongAnnotation>, onDelete: (String) -> Unit, onDismiss: () -> Unit) {
    MuseBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            Text(
                stringResource(R.string.readalong_annotations_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (annotations.isEmpty()) {
                Text(stringResource(R.string.readalong_annotations_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(annotations, key = { it.id }) { ann ->
                        Surface(shape = MuseShapeTokens.Item, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(modifier = Modifier.padding(AppSpacing.sm)) {
                                Text("「${ann.quote}」", style = MaterialTheme.typography.bodyMedium, maxLines = 3)
                                if (ann.note.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        ann.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = { onDelete(ann.id) }) {
                                        Text("删除", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookmarksSheet(
    bookmarks: List<ReadAlongBookmark>,
    onPick: (ReadAlongBookmark) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    MuseBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = AppSpacing.lg, vertical = AppSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)
        ) {
            Text(
                stringResource(R.string.readalong_bookmarks_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (bookmarks.isEmpty()) {
                Text(stringResource(R.string.readalong_bookmarks_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(bookmarks, key = { it.id }) { bookmark ->
                        Surface(
                            onClick = { onPick(bookmark) },
                            shape = MuseShapeTokens.Item,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(modifier = Modifier.padding(AppSpacing.sm)) {
                                Text(bookmark.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = formatDuration(bookmark.audioPositionMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = { onDelete(bookmark.id) }) {
                                        Text("删除", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AnnotationComposerDialog(range: IntRange, onConfirm: (ReadAlongAnnotationColor, String) -> Unit, onDismiss: () -> Unit) {
    var color by remember { mutableStateOf(ReadAlongAnnotationColor.YELLOW) }
    var note by remember { mutableStateOf("") }
    MuseAlertDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.readalong_annotations_add),
        confirmLabel = "保存",
        dismissLabel = stringResource(R.string.readalong_shelf_delete_cancel),
        onConfirm = { onConfirm(color, note) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.sm)) {
                Text(
                    "选区 ${range.first}-${range.last}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.xs)
                ) {
                    ReadAlongAnnotationColor.values().forEach { c ->
                        FilterChip(
                            selected = color == c,
                            onClick = { color = c },
                            label = { Text(colorLabel(c)) }
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("笔记") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    )
}

private fun colorLabel(color: ReadAlongAnnotationColor): String = when (color) {
    ReadAlongAnnotationColor.YELLOW -> "黄"
    ReadAlongAnnotationColor.GREEN -> "绿"
    ReadAlongAnnotationColor.PINK -> "粉"
    ReadAlongAnnotationColor.BLUE -> "蓝"
    ReadAlongAnnotationColor.UNDERLINE -> "线"
}

private fun fontFamilyLabel(family: ReadAlongFontFamily): String = when (family) {
    ReadAlongFontFamily.BOOK -> "书籍"
    ReadAlongFontFamily.SERIF -> "衬线"
    ReadAlongFontFamily.SANS -> "无衬线"
    ReadAlongFontFamily.MONO -> "等宽"
    ReadAlongFontFamily.SYSTEM -> "系统"
}

private fun fontWeightLabel(weight: ReadAlongFontWeight): String = when (weight) {
    ReadAlongFontWeight.REGULAR -> "细"
    ReadAlongFontWeight.MEDIUM -> "中"
    ReadAlongFontWeight.SEMIBOLD -> "粗"
}

private fun themeLabel(theme: ReadAlongTheme): String = when (theme) {
    ReadAlongTheme.PAPER -> "米纸"
    ReadAlongTheme.SEPIA -> "暖棕"
    ReadAlongTheme.NIGHT -> "夜间"
}
