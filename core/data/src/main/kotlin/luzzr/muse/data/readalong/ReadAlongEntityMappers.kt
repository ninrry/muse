package luzzr.muse.data.readalong

import luzzr.muse.data.database.ReadAlongAnnotationEntity
import luzzr.muse.data.database.ReadAlongBookEntity
import luzzr.muse.data.database.ReadAlongBookmarkEntity
import luzzr.muse.data.database.ReadAlongMarkerEntity
import luzzr.muse.data.database.ReadAlongProgressEntity
import luzzr.muse.domain.model.ReadAlongAnnotation
import luzzr.muse.domain.model.ReadAlongAnnotationColor
import luzzr.muse.domain.model.ReadAlongBook
import luzzr.muse.domain.model.ReadAlongBookmark
import luzzr.muse.domain.model.ReadAlongChapter
import luzzr.muse.domain.model.ReadAlongFontFamily
import luzzr.muse.domain.model.ReadAlongFontWeight
import luzzr.muse.domain.model.ReadAlongMarker
import luzzr.muse.domain.model.ReadAlongPagerMode
import luzzr.muse.domain.model.ReadAlongProgress
import luzzr.muse.domain.model.ReadAlongSentence
import luzzr.muse.domain.model.ReadAlongTheme
import luzzr.muse.domain.model.ReadAlongTocEntry
import luzzr.muse.domain.model.ReadAlongUnit
import org.json.JSONArray
import org.json.JSONObject

internal fun encodeChapters(chapters: List<ReadAlongChapter>): String = JSONArray().apply {
    chapters.forEach { chapter ->
        put(
            JSONObject().apply {
                put("id", chapter.id)
                put("title", chapter.title)
                put("index", chapter.index)
                put("href", chapter.href)
                put("htmlPath", chapter.htmlPath)
                put("audioPath", chapter.audioPath)
                put("audioDurationMs", chapter.audioDurationMs)
                put("sourceChars", chapter.sourceChars)
                put("wordCount", chapter.wordCount)
                put("audioByteSize", chapter.audioByteSize)
                put("audioSha256", chapter.audioSha256)
                put("isReadingContent", chapter.isReadingContent)
                put("hasAlignment", chapter.hasAlignment)
            }
        )
    }
}.toString()

internal fun decodeChapters(value: String, fallbackHasAlignment: Boolean = false): List<ReadAlongChapter> {
    val array = JSONArray(value)
    return buildList {
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            val audioPath = item.optString("audioPath").takeIf(String::isNotBlank)
            add(
                ReadAlongChapter(
                    id = item.getString("id"),
                    title = item.getString("title"),
                    index = item.getInt("index"),
                    href = item.getString("href"),
                    htmlPath = item.getString("htmlPath"),
                    audioPath = audioPath,
                    audioDurationMs = item.optLong("audioDurationMs", 0L),
                    sourceChars = item.optInt("sourceChars", 0),
                    wordCount = item.optInt("wordCount", 0).takeIf { it > 0 }
                        ?: item.optInt("sourceChars", 0),
                    audioByteSize = item.optLong("audioByteSize", 0L),
                    audioSha256 = item.optString("audioSha256").takeIf(String::isNotBlank),
                    isReadingContent = item.optBoolean("isReadingContent", true),
                    hasAlignment = if (item.has("hasAlignment")) {
                        item.optBoolean("hasAlignment")
                    } else {
                        fallbackHasAlignment && audioPath != null
                    }
                )
            )
        }
    }
}

internal fun encodeToc(toc: List<ReadAlongTocEntry>): String = JSONArray().apply {
    toc.forEach { entry ->
        put(
            JSONObject().apply {
                put("id", entry.id)
                put("title", entry.title)
                put("href", entry.href)
                put("fragment", entry.fragment)
                put("chapterIndex", entry.chapterIndex)
                put("depth", entry.depth)
                put("parentId", entry.parentId)
            }
        )
    }
}.toString()

internal fun decodeToc(value: String, chapters: List<ReadAlongChapter>): List<ReadAlongTocEntry> = runCatching {
    val array = JSONArray(value)
    buildList {
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            add(
                ReadAlongTocEntry(
                    id = item.getString("id"),
                    title = item.getString("title"),
                    href = item.getString("href"),
                    fragment = item.optString("fragment").takeIf(String::isNotBlank),
                    chapterIndex = item.getInt("chapterIndex"),
                    depth = item.optInt("depth", 0),
                    parentId = item.optString("parentId").takeIf(String::isNotBlank)
                )
            )
        }
    }
}.getOrDefault(emptyList()).ifEmpty {
    chapters.map { chapter ->
        ReadAlongTocEntry("toc-${chapter.index}", chapter.title, chapter.href, null, chapter.index, 0, null)
    }
}

internal fun toDomain(entity: ReadAlongBookEntity): ReadAlongBook {
    val chapters = decodeChapters(entity.chaptersJson, entity.hasAlignment)
    return ReadAlongBook(
        id = entity.id,
        title = entity.title,
        author = entity.author,
        language = entity.language.ifBlank { "zh" },
        publisher = entity.publisher,
        isbn = entity.isbn,
        description = entity.description,
        pubDate = entity.pubDate,
        tags = entity.tags.split('|').filter(String::isNotBlank),
        wordCount = entity.wordCount.takeIf { it > 0 } ?: chapters.sumOf { it.sourceChars },
        totalChapters = entity.totalChapters.takeIf { it > 0 } ?: chapters.size,
        epubPath = entity.epubPath,
        packageRoot = entity.packageRoot,
        coverPath = entity.coverPath,
        chapters = chapters,
        toc = decodeToc(entity.tocJson, chapters),
        isSynchronized = entity.hasAlignment,
        sourceFingerprint = entity.sourceFingerprint,
        createdAt = entity.createdAt,
        updatedAt = entity.updatedAt
    )
}

internal fun toDomain(entity: ReadAlongProgressEntity): ReadAlongProgress = ReadAlongProgress(
    bookId = entity.bookId,
    chapterIndex = entity.chapterIndex,
    chapterId = entity.chapterId,
    audioPositionMs = entity.audioPositionMs,
    textLocator = entity.textLocator,
    characterIndex = entity.characterIndex,
    scrollProgress = entity.scrollProgress,
    pageProgress = entity.pageProgress,
    playbackSpeed = entity.playbackSpeed,
    fontScale = entity.fontScale,
    lineHeightScale = entity.lineHeightScale,
    fontFamily = runCatching { ReadAlongFontFamily.valueOf(entity.fontFamily) }
        .getOrDefault(ReadAlongFontFamily.BOOK),
    fontWeight = runCatching { ReadAlongFontWeight.valueOf(entity.fontWeight) }
        .getOrDefault(ReadAlongFontWeight.REGULAR),
    paragraphSpacing = entity.paragraphSpacing,
    pagerMode = runCatching { ReadAlongPagerMode.valueOf(entity.pagerMode) }
        .getOrDefault(ReadAlongPagerMode.SCROLL),
    theme = runCatching { ReadAlongTheme.valueOf(entity.theme) }
        .getOrDefault(ReadAlongTheme.SYSTEM),
    autoFollow = entity.autoFollow,
    totalListenedMs = entity.totalListenedMs,
    sessionStartMs = entity.sessionStartMs,
    consecutiveDays = entity.consecutiveDays,
    lastReadAt = entity.lastReadAt,
    lastListenedAt = entity.lastListenedAt,
    completed = entity.completed
)

internal fun ReadAlongProgress.toEntity(): ReadAlongProgressEntity = ReadAlongProgressEntity(
    bookId = bookId,
    chapterIndex = chapterIndex,
    chapterId = chapterId,
    audioPositionMs = audioPositionMs.coerceAtLeast(0L),
    textLocator = textLocator,
    characterIndex = characterIndex.coerceAtLeast(0),
    scrollProgress = scrollProgress.coerceIn(0f, 1f),
    pageProgress = pageProgress.coerceIn(0f, 1f),
    playbackSpeed = playbackSpeed.coerceIn(0.5f, 3f),
    fontScale = fontScale.coerceIn(0.6f, 2.0f),
    lineHeightScale = lineHeightScale.coerceIn(1.1f, 2.6f),
    fontFamily = fontFamily.name,
    fontWeight = fontWeight.name,
    paragraphSpacing = paragraphSpacing.coerceIn(0.5f, 2.5f),
    pagerMode = pagerMode.name,
    theme = theme.name,
    autoFollow = autoFollow,
    totalListenedMs = totalListenedMs.coerceAtLeast(0L),
    sessionStartMs = sessionStartMs,
    consecutiveDays = consecutiveDays,
    lastReadAt = lastReadAt,
    lastListenedAt = lastListenedAt,
    completed = completed
)

internal fun toDomain(entity: ReadAlongAnnotationEntity): ReadAlongAnnotation = ReadAlongAnnotation(
    id = entity.id,
    bookId = entity.bookId,
    chapterId = entity.chapterId,
    chapterHref = entity.chapterHref,
    elementId = entity.elementId,
    charStart = entity.charStart,
    charEnd = entity.charEnd,
    color = runCatching { ReadAlongAnnotationColor.valueOf(entity.color) }
        .getOrDefault(ReadAlongAnnotationColor.YELLOW),
    note = entity.note,
    quote = entity.quote,
    createdAt = entity.createdAt,
    updatedAt = entity.updatedAt
)

internal fun ReadAlongAnnotation.toEntity() = ReadAlongAnnotationEntity(
    id = id,
    bookId = bookId,
    chapterId = chapterId,
    chapterHref = chapterHref,
    elementId = elementId,
    charStart = charStart,
    charEnd = charEnd,
    color = color.name,
    note = note,
    quote = quote,
    createdAt = createdAt,
    updatedAt = updatedAt
)

internal fun toDomain(entity: ReadAlongBookmarkEntity): ReadAlongBookmark = ReadAlongBookmark(
    id = entity.id,
    bookId = entity.bookId,
    chapterId = entity.chapterId,
    chapterHref = entity.chapterHref,
    label = entity.label,
    charOffset = entity.charOffset,
    audioPositionMs = entity.audioPositionMs,
    createdAt = entity.createdAt
)

internal fun ReadAlongBookmark.toEntity() = ReadAlongBookmarkEntity(
    id = id,
    bookId = bookId,
    chapterId = chapterId,
    chapterHref = chapterHref,
    label = label,
    charOffset = charOffset,
    audioPositionMs = audioPositionMs,
    createdAt = createdAt
)

internal fun toDomain(entity: ReadAlongMarkerEntity): ReadAlongMarker = ReadAlongMarker(
    bookId = entity.bookId,
    chapterId = entity.chapterId,
    charOffset = entity.charOffset,
    unitIndex = entity.unitIndex,
    updatedAt = entity.updatedAt
)

internal fun ReadAlongMarker.toEntity() = ReadAlongMarkerEntity(
    bookId = bookId,
    chapterId = chapterId,
    charOffset = charOffset,
    unitIndex = unitIndex,
    updatedAt = updatedAt
)

internal fun parseSentence(json: JSONObject, chapterId: String, chapterHref: String): ReadAlongSentence? {
    if (json.optString("chapter_id") != chapterId) return null
    val locator = json.optJSONObject("source_locator") ?: return null
    if (locator.optString("epub_href") != chapterHref) return null
    val audioLocator = json.optJSONObject("audio_locator") ?: return null
    val sentenceStart = audioLocator.optDouble("chapter_start_seconds", -1.0)
    val sentenceEnd = audioLocator.optDouble("chapter_end_seconds", -1.0)
    if (sentenceStart < 0 || sentenceEnd < sentenceStart) return null
    val unitsJson = json.optJSONArray("unit_timings")
    val units = buildList {
        if (unitsJson != null) {
            for (index in 0 until unitsJson.length()) {
                val item = unitsJson.optJSONObject(index) ?: continue
                val text = item.optString("text")
                val start = item.optDouble("start", -1.0)
                val end = item.optDouble("end", -1.0)
                if (text.isNotEmpty() && start >= 0 && end >= start) {
                    add(ReadAlongUnit(text, (start * 1000).toLong(), (end * 1000).toLong()))
                }
            }
        }
    }.ifEmpty {
        val fallbackText = json.optString("spoken_text").ifBlank { json.optString("source_text") }
        if (fallbackText.isBlank()) {
            emptyList()
        } else {
            val relDurationMs = ((sentenceEnd - sentenceStart) * 1000).toLong().coerceAtLeast(0L)
            listOf(ReadAlongUnit(fallbackText, 0L, relDurationMs))
        }
    }
    return ReadAlongSentence(
        id = json.optString("sentence_id"),
        chapterId = chapterId,
        sourceText = json.optString("source_text"),
        spokenText = json.optString("spoken_text"),
        epubHref = chapterHref,
        elementId = locator.optString("element_id").takeIf(String::isNotBlank),
        elementPath = locator.optString("element_path").takeIf(String::isNotBlank),
        chapterCharStart = locator.optInt("chapter_char_start", 0),
        chapterCharEnd = locator.optInt("chapter_char_end", 0),
        quoteExact = locator.optJSONObject("text_quote")?.optString("exact").orEmpty(),
        chapterStartMs = (sentenceStart * 1000).toLong(),
        chapterEndMs = (sentenceEnd * 1000).toLong(),
        units = units
    )
}

internal fun progressRatio(book: ReadAlongBook, progress: ReadAlongProgress): Float {
    if (progress.completed) return 1f
    val readingIndices = book.readingChapterIndices
    if (readingIndices.isEmpty()) return 0f
    val ordinal = readingIndices.indexOf(progress.chapterIndex).takeIf { it >= 0 } ?: 0
    val chapter = book.chapters.getOrNull(readingIndices[ordinal])
    val chapterFraction = if (chapter != null && chapter.audioDurationMs > 0L) {
        (progress.audioPositionMs.toFloat() / chapter.audioDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        maxOf(progress.scrollProgress, progress.pageProgress).coerceIn(0f, 1f)
    }
    return ((ordinal + chapterFraction) / readingIndices.size.toFloat()).coerceIn(0f, 1f)
}

internal fun estimateWordCount(text: String): Int {
    if (text.isEmpty()) return 0
    val cjk = text.count { it.code in 0x4E00..0x9FFF || it.code in 0x3400..0x4DBF }
    val latin = text.split(Regex("[^A-Za-z0-9']+")).count { it.isNotBlank() }
    return cjk + latin
}

internal fun renderAnnotationsMarkdown(book: ReadAlongBook, annotations: List<ReadAlongAnnotation>): String {
    val byChapter = annotations.groupBy { it.chapterHref }
    val sb = StringBuilder()
    sb.appendLine("# ${book.title} 批注")
    if (book.author.isNotBlank()) sb.appendLine("作者：${book.author}")
    sb.appendLine()
    book.chapters.forEach { chapter ->
        val list = byChapter[chapter.href].orEmpty()
        if (list.isEmpty()) return@forEach
        sb.appendLine("## ${chapter.title}")
        list.forEach { annotation ->
            sb.appendLine("- [${annotation.color}] ${annotation.quote}")
            if (annotation.note.isNotBlank()) sb.appendLine("  > ${annotation.note}")
        }
        sb.appendLine()
    }
    return sb.toString()
}

internal fun renderAnnotationsJson(book: ReadAlongBook, annotations: List<ReadAlongAnnotation>): String {
    val json = JSONObject()
    json.put("bookId", book.id)
    json.put("title", book.title)
    json.put("author", book.author)
    val arr = JSONArray()
    annotations.forEach { annotation ->
        arr.put(
            JSONObject().apply {
                put("id", annotation.id)
                put("chapter", annotation.chapterId)
                put("href", annotation.chapterHref)
                put("charStart", annotation.charStart)
                put("charEnd", annotation.charEnd)
                put("color", annotation.color.name)
                put("quote", annotation.quote)
                put("note", annotation.note)
                put("createdAt", annotation.createdAt)
            }
        )
    }
    json.put("annotations", arr)
    return json.toString(2)
}
