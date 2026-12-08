package luzzr.muse.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import luzzr.muse.core.result.OperationError
import luzzr.muse.core.result.OperationResult
import luzzr.muse.data.database.ReadAlongBookEntity
import luzzr.muse.data.database.ReadAlongDao
import luzzr.muse.data.library.LibraryMediaInvalidation
import luzzr.muse.data.readalong.ALIGNMENT_FILE as SUPPORT_ALIGNMENT_FILE
import luzzr.muse.data.readalong.AUDIO_DIR
import luzzr.muse.data.readalong.AUDIO_EXTENSIONS
import luzzr.muse.data.readalong.COVER_EXTENSIONS
import luzzr.muse.data.readalong.EPUB_FILE
import luzzr.muse.data.readalong.LIBRARY_DIR
import luzzr.muse.data.readalong.MANIFEST_FILE
import luzzr.muse.data.readalong.MAX_AUDIO_BYTES
import luzzr.muse.data.readalong.MAX_HITS_PER_BOOK
import luzzr.muse.data.readalong.MAX_IMPORT_BYTES
import luzzr.muse.data.readalong.MAX_MANIFEST_BYTES
import luzzr.muse.data.readalong.MAX_TREE_DEPTH
import luzzr.muse.data.readalong.MAX_TREE_FILES
import luzzr.muse.data.readalong.ManifestMetadata
import luzzr.muse.data.readalong.ParsedEpub
import luzzr.muse.data.readalong.alignedChapterIds
import luzzr.muse.data.readalong.bindLooseAudio
import luzzr.muse.data.readalong.buildChapterAudioMap
import luzzr.muse.data.readalong.buildReadAlongTextIndex
import luzzr.muse.data.readalong.commitDirectory
import luzzr.muse.data.readalong.copyDirectoryBounded
import luzzr.muse.data.readalong.copyLimited
import luzzr.muse.data.readalong.encodeChapters
import luzzr.muse.data.readalong.encodeToc
import luzzr.muse.data.readalong.extractArchive
import luzzr.muse.data.readalong.guessMime
import luzzr.muse.data.readalong.isSupportedName
import luzzr.muse.data.readalong.normalizeAlignment
import luzzr.muse.data.readalong.parseEpub
import luzzr.muse.data.readalong.parseSentence
import luzzr.muse.data.readalong.progressRatio
import luzzr.muse.data.readalong.renderAnnotationsJson
import luzzr.muse.data.readalong.renderAnnotationsMarkdown
import luzzr.muse.data.readalong.safeDisplayName
import luzzr.muse.data.readalong.safeFile
import luzzr.muse.data.readalong.selectInitialChapter
import luzzr.muse.data.readalong.sha256
import luzzr.muse.data.readalong.toDomain
import luzzr.muse.data.readalong.toEntity
import luzzr.muse.data.readalong.tocPatterns
import luzzr.muse.data.readalong.uniqueFile
import luzzr.muse.domain.model.AnnotationExportFormat
import luzzr.muse.domain.model.ReadAlongAnnotation
import luzzr.muse.domain.model.ReadAlongBook
import luzzr.muse.domain.model.ReadAlongBookSummary
import luzzr.muse.domain.model.ReadAlongBookmark
import luzzr.muse.domain.model.ReadAlongChapterData
import luzzr.muse.domain.model.ReadAlongFontFamily
import luzzr.muse.domain.model.ReadAlongFontWeight
import luzzr.muse.domain.model.ReadAlongImportResult
import luzzr.muse.domain.model.ReadAlongImportSource
import luzzr.muse.domain.model.ReadAlongMarker
import luzzr.muse.domain.model.ReadAlongPagerMode
import luzzr.muse.domain.model.ReadAlongProgress
import luzzr.muse.domain.model.ReadAlongReadingStats
import luzzr.muse.domain.model.ReadAlongSearchHit
import luzzr.muse.domain.model.ReadAlongSettings
import luzzr.muse.domain.model.ReadAlongShelfFilter
import luzzr.muse.domain.model.ReadAlongSortOrder
import luzzr.muse.domain.model.ReadAlongTextIndex
import luzzr.muse.domain.model.ReadAlongTheme
import luzzr.muse.domain.repository.ReadAlongRepository
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class ReadAlongRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ReadAlongDao,
    private val libraryMediaInvalidation: LibraryMediaInvalidation
) : ReadAlongRepository {

    override fun observeBooks(): Flow<List<ReadAlongBook>> = dao.observeBooks().map { rows -> rows.map(::toDomain) }

    override fun observeSummaries(sort: ReadAlongSortOrder, filter: ReadAlongShelfFilter): Flow<List<ReadAlongBookSummary>> =
        dao.observeBooks().combine(dao.observeProgress()) { books, progress ->
            val progressById = progress.associateBy { it.bookId }
            books.map { entity ->
                val p = progressById[entity.id]
                val domain = toDomain(entity)
                ReadAlongBookSummary(
                    book = domain,
                    progress = p?.let(::toDomain),
                    lastMarker = null,
                    annotationCount = 0,
                    bookmarkCount = 0
                )
            }.let { summaries ->
                val filtered = when (filter) {
                    ReadAlongShelfFilter.ALL -> summaries
                    ReadAlongShelfFilter.SYNCED -> summaries.filter { it.book.syncStatus.name == "READY" }
                    ReadAlongShelfFilter.AUDIO_ONLY -> summaries.filter { it.book.syncStatus.name == "AUDIO_ONLY" }
                    ReadAlongShelfFilter.EPUB_ONLY -> summaries.filter { it.book.syncStatus.name == "EPUB_ONLY" }
                    ReadAlongShelfFilter.RECENT -> summaries.filter { it.progress?.lastReadAt ?: 0L > 0L }
                }
                when (sort) {
                    ReadAlongSortOrder.RECENT -> filtered.sortedByDescending { it.progress?.lastReadAt ?: it.book.updatedAt }
                    ReadAlongSortOrder.TITLE -> filtered.sortedBy { it.book.title.lowercase(Locale.ROOT) }
                    ReadAlongSortOrder.AUTHOR -> filtered.sortedBy { it.book.author.lowercase(Locale.ROOT) }
                    ReadAlongSortOrder.PROGRESS -> filtered.sortedByDescending {
                        it.progress?.let { p -> progressRatio(it.book, p) } ?: 0f
                    }
                    ReadAlongSortOrder.HAS_SYNC -> filtered.sortedByDescending { it.book.isSynchronized }
                }
            }
        }

    override fun observeProgress(): Flow<Map<String, ReadAlongProgress>> =
        dao.observeProgress().map { rows -> rows.associate { it.bookId to toDomain(it) } }

    override fun observeStats(): Flow<ReadAlongReadingStats> = combine(
        dao.observeTotalListenedMs(),
        dao.observeMaxStreak(),
        dao.observeTotalCharacters()
    ) { totalMs, streak, chars ->
        val todayStart = startOfToday()
        val weekStart = todayStart - 6L * 24L * 60L * 60L * 1000L
        ReadAlongReadingStats(
            totalReadMs = totalMs,
            todayReadMs = withContext(Dispatchers.IO) { dao.totalListenedSince(todayStart) },
            weekReadMs = withContext(Dispatchers.IO) { dao.totalListenedSince(weekStart) },
            charactersRead = chars,
            consecutiveDays = streak,
            lastReadAt = withContext(Dispatchers.IO) {
                dao.getAllProgressSync().maxOfOrNull { it.lastReadAt } ?: 0L
            }
        )
    }

    override fun observeAnnotations(bookId: String): Flow<List<ReadAlongAnnotation>> =
        dao.observeAnnotations(bookId).map { rows -> rows.map(::toDomain) }

    override fun observeBookmarks(bookId: String): Flow<List<ReadAlongBookmark>> =
        dao.observeBookmarks(bookId).map { rows -> rows.map(::toDomain) }

    override suspend fun getBook(bookId: String): ReadAlongBook? = withContext(Dispatchers.IO) {
        dao.getBook(bookId)?.let { repairCoverPath(it) }?.let(::toDomain)
    }

    override suspend fun getSummary(bookId: String): ReadAlongBookSummary? = withContext(Dispatchers.IO) {
        val book = dao.getBook(bookId)?.let(::toDomain) ?: return@withContext null
        ReadAlongBookSummary(
            book = book,
            progress = dao.getProgress(bookId)?.let(::toDomain),
            lastMarker = dao.getMarker(bookId, book.chapters.firstOrNull()?.id ?: "")?.let(::toDomain),
            annotationCount = dao.annotationCount(bookId),
            bookmarkCount = dao.bookmarkCount(bookId)
        )
    }

    override suspend fun getDefaultSettings(): ReadAlongSettings = withContext(Dispatchers.IO) {
        val prefs: android.content.SharedPreferences? = runCatching {
            context.getSharedPreferences(PREFS_DEFAULT_SETTINGS, Context.MODE_PRIVATE)
        }.getOrNull()
        if (prefs == null) return@withContext ReadAlongSettings()
        ensureThemeMigratedToSystem(prefs)
        ReadAlongSettings(
            fontScale = prefs.getFloat("font_scale", 1f).coerceIn(0.6f, 2.0f),
            lineHeightScale = prefs.getFloat("line_height_scale", 1.6f).coerceIn(1.1f, 2.6f),
            fontFamily = prefs.getString("font_family", null)
                ?.let { name -> ReadAlongFontFamily.values().firstOrNull { it.name == name } }
                ?: ReadAlongFontFamily.BOOK,
            fontWeight = prefs.getString("font_weight", null)
                ?.let { name -> ReadAlongFontWeight.values().firstOrNull { it.name == name } }
                ?: ReadAlongFontWeight.REGULAR,
            paragraphSpacing = prefs.getFloat("paragraph_spacing", 1f).coerceIn(0.5f, 2.5f),
            pagerMode = prefs.getString("pager_mode", null)
                ?.let { name -> ReadAlongPagerMode.values().firstOrNull { it.name == name } }
                ?: ReadAlongPagerMode.SCROLL,
            theme = prefs.getString("theme", null)
                ?.let { name -> ReadAlongTheme.values().firstOrNull { it.name == name } }
                ?: ReadAlongTheme.SYSTEM,
            autoFollow = prefs.getBoolean("auto_follow", true),
            playbackSpeed = prefs.getFloat("playback_speed", 1f).coerceIn(0.5f, 3f)
        )
    }

    override suspend fun saveDefaultSettings(settings: ReadAlongSettings) {
        withContext(Dispatchers.IO) {
            val prefs: android.content.SharedPreferences? = runCatching {
                context.getSharedPreferences(PREFS_DEFAULT_SETTINGS, Context.MODE_PRIVATE)
            }.getOrNull()
            prefs?.edit {
                putFloat("font_scale", settings.fontScale)
                putFloat("line_height_scale", settings.lineHeightScale)
                putString("font_family", settings.fontFamily.name)
                putString("font_weight", settings.fontWeight.name)
                putFloat("paragraph_spacing", settings.paragraphSpacing)
                putString("pager_mode", settings.pagerMode.name)
                putString("theme", settings.theme.name)
                putBoolean("auto_follow", settings.autoFollow)
                putFloat("playback_speed", settings.playbackSpeed)
            }
        }
    }

    override suspend fun getProgress(bookId: String): ReadAlongProgress = withContext(Dispatchers.IO) {
        val prefs = runCatching {
            context.getSharedPreferences(PREFS_DEFAULT_SETTINGS, Context.MODE_PRIVATE)
        }.getOrNull()
        ensureThemeMigratedToSystem(prefs)
        dao.getProgress(bookId)?.let(::toDomain) ?: ReadAlongProgress(bookId = bookId)
    }

    @Volatile
    private var themeMigrationChecked = false

    private suspend fun ensureThemeMigratedToSystem(prefs: android.content.SharedPreferences?) {
        if (themeMigrationChecked) return
        themeMigrationChecked = true
        if (prefs == null || prefs.getBoolean("theme_migrated_v1_system", false)) return
        runCatching {
            if (prefs.getString("theme", null) == ReadAlongTheme.PAPER.name) {
                prefs.edit { putString("theme", ReadAlongTheme.SYSTEM.name) }
            }
            dao.getAllProgressSync()
                .filter { it.theme == ReadAlongTheme.PAPER.name }
                .forEach { entity ->
                    dao.saveProgress(entity.copy(theme = ReadAlongTheme.SYSTEM.name))
                }
            prefs.edit { putBoolean("theme_migrated_v1_system", true) }
        }
    }

    override suspend fun saveProgress(progress: ReadAlongProgress) {
        withContext(Dispatchers.IO) {
            dao.saveProgress(progress.toEntity())
            dao.getBook(progress.bookId)?.let { book ->
                val touchedAt = maxOf(progress.lastReadAt, progress.lastListenedAt)
                if (touchedAt > book.updatedAt) dao.insertBook(book.copy(updatedAt = touchedAt))
            }
            Unit
        }
    }

    override suspend fun deleteBook(bookId: String) {
        withContext(Dispatchers.IO) {
            dao.getBook(bookId)?.packageRoot?.let { File(it).deleteRecursively() }
            dao.deleteBookCascade(bookId)
            Unit
        }
    }

    override suspend fun importSources(sources: List<ReadAlongImportSource>): OperationResult<ReadAlongImportResult> =
        withContext(Dispatchers.IO) {
            resultOf { importSourcesInternal(sources.map(::resolveSource)) }
        }

    override suspend fun importDocumentTree(treeUri: String): OperationResult<List<ReadAlongImportResult>> = withContext(Dispatchers.IO) {
        resultOf {
            val sources = collectDocumentTree(treeUri)
            require(sources.isNotEmpty()) { "所选目录中没有可导入文件" }
            val packages = sources.filter(::isPackageSource)
            val epubs = sources.filter(::isEpubSource)
            val audioFiles = sources.filter(::isAudioSource)
            val results = mutableListOf<ReadAlongImportResult>()
            packages.forEach { results += importSourcesInternal(listOf(it)) }
            // A selected folder is one package when it contains one EPUB. Keep
            // manifest.json and alignment.jsonl together with audio files; dropping
            // them was the reason folder imports previously became EPUB-only books.
            when {
                epubs.size == 1 -> {
                    val loose = sources.filterNot { it in packages }
                    results += importSourcesInternal(loose)
                }
                epubs.size > 1 -> epubs.forEach { results += importSourcesInternal(listOf(it)) }
                packages.isEmpty() && audioFiles.isNotEmpty() ->
                    throw IllegalArgumentException("仅有音频文件，缺少 EPUB 源")
                packages.isEmpty() -> throw IllegalArgumentException("目录中没有 EPUB 或 .readalong.zip")
            }
            results
        }
    }

    override suspend fun importFromWifi(payload: ByteArray, displayName: String): OperationResult<ReadAlongImportResult> =
        withContext(Dispatchers.IO) {
            resultOf {
                require(payload.size.toLong() <= MAX_IMPORT_BYTES) { "WiFi 传书文件过大" }
                val staging = newStagingDirectory()
                try {
                    val zip = safeFile(staging, displayName)
                    zip.writeBytes(payload)
                    val source = ReadAlongImportSource(
                        uri = Uri.fromFile(zip).toString(),
                        displayName = displayName,
                        mimeType = "application/zip"
                    )
                    importSourcesInternal(listOf(resolveSource(source)))
                } finally {
                    staging.deleteRecursively()
                }
            }
        }

    override suspend fun attachSources(bookId: String, sources: List<ReadAlongImportSource>): OperationResult<ReadAlongImportResult> =
        withContext(Dispatchers.IO) {
            resultOf {
                val existing = dao.getBook(bookId)?.let(::toDomain)
                    ?: throw IllegalArgumentException("书籍不存在")
                require(sources.isNotEmpty()) { "请选择 alignment、manifest 或章节音频" }
                val resolved = sources.map(::resolveSource)
                require(resolved.none(::isEpubSource) && resolved.none(::isPackageSource)) {
                    "补充资源时不能替换 EPUB；请作为新书导入"
                }
                importComposite(resolved, existing)
            }
        }

    override suspend fun loadChapterData(bookId: String, chapterIndex: Int): OperationResult<ReadAlongChapterData> =
        withContext(Dispatchers.IO) {
            resultOf {
                val book = dao.getBook(bookId)?.let(::toDomain)
                    ?: throw MissingResourceException("书籍不存在")
                val chapter = book.chapters.getOrNull(chapterIndex)
                    ?: throw MissingResourceException("章节不存在")
                val alignment = File(book.packageRoot, ALIGNMENT_FILE)
                val sentences = if (alignment.isFile) {
                    alignment.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                        lines.filter(String::isNotBlank).mapNotNull { line ->
                            parseSentence(JSONObject(line), chapter.id, chapter.href)
                        }.toList()
                    }
                } else {
                    emptyList()
                }
                ReadAlongChapterData(chapter, sentences)
            }
        }

    override suspend fun loadTextIndex(bookId: String, chapterHref: String): OperationResult<ReadAlongTextIndex> =
        withContext(Dispatchers.IO) {
            resultOf {
                val book = dao.getBook(bookId)?.let(::toDomain)
                    ?: throw MissingResourceException("书籍不存在")
                val chapter = book.chapters.firstOrNull { it.href == chapterHref }
                    ?: throw MissingResourceException("章节不存在")
                val html = File(chapter.htmlPath)
                require(html.isFile) { "EPUB 资源已损坏或被清理" }
                val plain = extractPlainTextHtml(html.readText(StandardCharsets.UTF_8))
                val alignment = File(book.packageRoot, ALIGNMENT_FILE)
                val sentences = if (alignment.isFile) {
                    alignment.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                        lines.filter(String::isNotBlank).mapNotNull { line ->
                            parseSentence(JSONObject(line), chapter.id, chapter.href)
                        }.toList()
                    }
                } else {
                    emptyList()
                }
                buildReadAlongTextIndex(
                    chapterHref = chapterHref,
                    plainText = plain,
                    sentences = sentences
                )
            }
        }

    override suspend fun prefetchChapter(bookId: String, chapterIndex: Int): OperationResult<ReadAlongChapterData> =
        loadChapterData(bookId, chapterIndex)

    override suspend fun upsertAnnotation(annotation: ReadAlongAnnotation) = withContext(Dispatchers.IO) {
        dao.upsertAnnotation(annotation.toEntity())
        Unit
    }

    override suspend fun deleteAnnotation(annotationId: String) = withContext(Dispatchers.IO) {
        dao.deleteAnnotation(annotationId)
        Unit
    }

    override suspend fun annotationsForChapter(bookId: String, chapterHref: String): List<ReadAlongAnnotation> =
        withContext(Dispatchers.IO) {
            dao.annotationsForChapter(bookId, chapterHref).map(::toDomain)
        }

    override suspend fun upsertBookmark(bookmark: ReadAlongBookmark) = withContext(Dispatchers.IO) {
        dao.upsertBookmark(bookmark.toEntity())
        Unit
    }

    override suspend fun deleteBookmark(bookmarkId: String) = withContext(Dispatchers.IO) {
        dao.deleteBookmark(bookmarkId)
        Unit
    }

    override suspend fun recordMarker(marker: ReadAlongMarker) = withContext(Dispatchers.IO) {
        dao.upsertMarker(marker.toEntity())
        Unit
    }

    override suspend fun lastMarker(bookId: String, chapterId: String): ReadAlongMarker? = withContext(Dispatchers.IO) {
        dao.getMarker(bookId, chapterId)?.let(::toDomain)
    }

    override suspend fun searchBook(bookId: String, query: String): List<ReadAlongSearchHit> = withContext(Dispatchers.IO) {
        val book = dao.getBook(bookId)?.let(::toDomain) ?: return@withContext emptyList()
        searchInBook(book, query)
    }

    override suspend fun searchAllBooks(query: String): List<ReadAlongSearchHit> = withContext(Dispatchers.IO) {
        val books = dao.getAllBooksSync().map(::toDomain)
        books.flatMap { searchInBook(it, query) }
    }

    override suspend fun exportAnnotations(bookId: String, format: AnnotationExportFormat): String = withContext(Dispatchers.IO) {
        val book = dao.getBook(bookId)?.let(::toDomain)
            ?: throw MissingResourceException("书籍不存在")
        val annotations = mutableListOf<ReadAlongAnnotation>()
        for (chapter in book.chapters) {
            annotations += annotationsForChapter(bookId, chapter.href)
        }
        when (format) {
            AnnotationExportFormat.MARKDOWN -> renderAnnotationsMarkdown(book, annotations)
            AnnotationExportFormat.JSON -> renderAnnotationsJson(book, annotations)
        }
    }

    // ===================== Private =====================

    private suspend fun importSourcesInternal(sources: List<ReadAlongImportSource>): ReadAlongImportResult {
        require(sources.isNotEmpty()) { "请选择 EPUB、同步书包或同步资源" }
        if (sources.size == 1 && isPackageSource(sources.single())) {
            return importArchive(sources.single())
        }
        return importComposite(sources, existing = null)
    }

    private suspend fun importArchive(source: ReadAlongImportSource): ReadAlongImportResult {
        val temporary = File.createTempFile("muse-readalong-", ".zip", context.cacheDir)
        val staging = newStagingDirectory()
        try {
            copyUri(source.uri, temporary, MAX_IMPORT_BYTES)
            ZipFile(temporary).use { zip -> extractArchive(zip, staging) }
            val nestedManifest = staging.walkTopDown()
                .firstOrNull { it.isFile && it.name.equals(MANIFEST_FILE, true) }
            require(nestedManifest != null) { "同步书包缺少 manifest.json" }
            if (nestedManifest.parentFile?.canonicalPath != staging.canonicalPath) {
                val packageRoot = nestedManifest.parentFile!!
                packageRoot.walkTopDown().forEach { file ->
                    if (file.isFile) {
                        val target = safeFile(staging, file.relativeTo(packageRoot).invariantSeparatorsPath)
                        target.parentFile?.mkdirs()
                        file.copyTo(target, overwrite = true)
                    }
                }
            }
            val manifestFile = File(staging, MANIFEST_FILE)
            val manifest = JSONObject(manifestFile.readText(StandardCharsets.UTF_8))
            val epubRelative = manifest.optString("epub").ifBlank {
                staging.walkTopDown().firstOrNull { it.isFile && it.extension.equals("epub", true) }
                    ?.relativeTo(staging)?.invariantSeparatorsPath
                    ?: throw IllegalArgumentException("同步书包缺少 EPUB")
            }
            val epub = safeFile(staging, epubRelative)
            require(epub.isFile) { "同步书包中的 EPUB 不存在" }
            normalizeAlignment(staging, manifest)
            val audioMap = buildChapterAudioMap(manifest, staging)
            val metadata = ManifestMetadata.from(manifest)
            val parsed = parseEpub(epub, staging, audioMap, tocPatterns(manifest))
            val bound = bindLooseAudio(parsed, staging)
            return commitImportedBook(staging, bound, metadata, manifest)
        } finally {
            temporary.delete()
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private suspend fun importComposite(sources: List<ReadAlongImportSource>, existing: ReadAlongBook?): ReadAlongImportResult {
        val staging = newStagingDirectory()
        try {
            if (existing != null) {
                copyDirectoryBounded(File(existing.packageRoot), staging)
            }
            val epubSource = sources.firstOrNull(::isEpubSource)
            val epub = when {
                epubSource != null -> File(staging, EPUB_FILE).also {
                    copyUri(epubSource.uri, it, MAX_IMPORT_BYTES)
                }
                existing != null -> File(staging, EPUB_FILE).takeIf(File::isFile)
                    ?: File(existing.epubPath).also { source -> source.copyTo(File(staging, EPUB_FILE), overwrite = true) }
                else -> null
            } ?: throw IllegalArgumentException("组合导入至少需要一个 EPUB")

            sources.filter(::isAlignmentSource).lastOrNull()?.let { source ->
                copyUri(source.uri, File(staging, ALIGNMENT_FILE), luzzr.muse.data.readalong.MAX_ALIGNMENT_BYTES)
            }
            val manifestSource = sources.firstOrNull {
                it.displayName?.equals(MANIFEST_FILE, ignoreCase = true) == true
            } ?: sources.filter(::isManifestSource).lastOrNull()
            manifestSource?.let { source ->
                copyUri(source.uri, File(staging, MANIFEST_FILE), MAX_MANIFEST_BYTES)
            }
            val audioDir = File(staging, AUDIO_DIR).apply { mkdirs() }
            sources.filter(::isAudioSource).forEachIndexed { index, source ->
                val safeName = safeDisplayName(source.displayName, "chapter-${index + 1}.m4a")
                val target = uniqueFile(audioDir, safeName)
                copyUri(source.uri, target, MAX_AUDIO_BYTES)
            }

            val manifestFile = File(staging, MANIFEST_FILE)
            val manifest = manifestFile.takeIf(File::isFile)?.let {
                require(it.length() <= MAX_MANIFEST_BYTES) { "manifest.json 过大" }
                JSONObject(it.readText(StandardCharsets.UTF_8))
            }
            normalizeAlignment(staging, manifest)
            val metadata = manifest?.let(ManifestMetadata::from) ?: ManifestMetadata()
            val audioMap = if (manifest != null) buildChapterAudioMap(manifest, staging) else emptyMap()
            val parsed = parseEpub(epub, staging, audioMap, tocPatterns(manifest))
            val bound = bindLooseAudio(parsed, staging)
            return commitImportedBook(staging, bound, metadata, manifest)
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private suspend fun commitImportedBook(
        staging: File,
        parsed: ParsedEpub,
        metadata: ManifestMetadata,
        manifest: JSONObject?
    ): ReadAlongImportResult = withContext(Dispatchers.IO) {
        val fingerprint = sha256(File(parsed.epubPath))
        manifest?.optString("epub_sha256")?.takeIf(String::isNotBlank)?.let { expected ->
            require(expected.equals(fingerprint, ignoreCase = true)) { "EPUB 校验失败，文件可能已损坏" }
        }
        val bookId = fingerprint.take(20)
        val finalRoot = File(context.filesDir, "$LIBRARY_DIR/$bookId")
        val existing = dao.getBook(bookId)
        commitDirectory(staging, finalRoot)
        var finalParsed = parsed.rebaseTo(finalRoot)
        val alignment = File(finalRoot, ALIGNMENT_FILE)
        val alignedChapterIds = alignment.takeIf(File::isFile)
            ?.let { alignedChapterIds(it, finalParsed.chapters) }
            .orEmpty()
        finalParsed = finalParsed.copy(
            chapters = finalParsed.chapters.map { chapter ->
                chapter.copy(hasAlignment = chapter.id in alignedChapterIds)
            }
        )
        val playableChapters = finalParsed.chapters.filter { it.audioPath != null }
        val isFullySynchronized = playableChapters.isNotEmpty() && playableChapters.all { it.hasAlignment }
        val warnings = buildList {
            if (finalParsed.usedFallbackToc) add("EPUB 未提供标准目录，已按 spine 生成临时目录")
            if (!alignment.isFile) add("未导入逐字时间轴，可先作为普通 EPUB 阅读")
            val missingAudio = finalParsed.chapters.count { it.isReadingContent && it.audioPath == null }
            if (missingAudio > 0) add("$missingAudio 个章节尚未绑定音频")
            val missingAlignment = playableChapters.count { !it.hasAlignment }
            if (missingAlignment > 0) add("$missingAlignment 个有声章节没有有效时间轴")
            if (manifest == null || manifest.optString("epub_sha256").isBlank()) add("书包未提供 EPUB 哈希")
        }
        val now = System.currentTimeMillis()
        val entity = ReadAlongBookEntity(
            id = bookId,
            title = metadata.title.ifBlank { finalParsed.title.ifBlank { "未命名书籍" } },
            author = metadata.author.ifBlank { finalParsed.author },
            language = finalParsed.language.ifBlank { "zh" },
            publisher = finalParsed.publisher,
            isbn = finalParsed.isbn,
            description = finalParsed.description,
            pubDate = finalParsed.pubDate,
            tags = finalParsed.tags.joinToString("|"),
            wordCount = finalParsed.chapters.sumOf { it.wordCount },
            totalChapters = finalParsed.chapters.size,
            epubPath = finalParsed.epubPath,
            packageRoot = finalRoot.absolutePath,
            coverPath = finalParsed.coverPath,
            chaptersJson = encodeChapters(finalParsed.chapters),
            tocJson = encodeToc(finalParsed.toc),
            sourceFingerprint = fingerprint,
            hasAlignment = isFullySynchronized,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        dao.insertBook(entity)
        val previousProgress = dao.getProgress(bookId)
        val initialChapter = selectInitialChapter(finalParsed.chapters)
        if (previousProgress == null) {
            dao.saveProgress(
                ReadAlongProgress(
                    bookId = bookId,
                    chapterIndex = initialChapter?.index ?: 0,
                    chapterId = initialChapter?.id,
                    lastReadAt = now
                ).toEntity()
            )
        } else if (previousProgress.chapterIndex !in finalParsed.chapters.indices) {
            dao.saveProgress(
                previousProgress.copy(
                    chapterIndex = finalParsed.chapters.lastIndex.coerceAtLeast(0),
                    chapterId = finalParsed.chapters.lastOrNull()?.id,
                    audioPositionMs = 0L,
                    characterIndex = 0,
                    scrollProgress = 0f
                )
            )
        }
        libraryMediaInvalidation.requestReload()
        val book = toDomain(entity)
        ReadAlongImportResult(
            book = book,
            importedAudioCount = finalParsed.chapters.count { it.audioPath != null },
            hasAlignment = book.isSynchronized,
            warnings = warnings
        )
    }

    private fun searchInBook(book: ReadAlongBook, query: String): List<ReadAlongSearchHit> {
        if (query.isBlank()) return emptyList()
        return book.chapters.flatMap { chapter ->
            val file = File(chapter.htmlPath)
            if (!file.isFile) return@flatMap emptyList()
            val text = extractPlainTextHtml(file.readText(StandardCharsets.UTF_8))
            val hits = mutableListOf<ReadAlongSearchHit>()
            var start = 0
            while (true) {
                val found = text.indexOf(query, start, ignoreCase = true)
                if (found < 0) break
                val end = (found + query.length).coerceAtMost(text.length)
                val from = (found - 20).coerceAtLeast(0)
                val to = (end + 20).coerceAtMost(text.length)
                val excerpt = (if (from > 0) "…" else "") + text.substring(from, to) + (if (to < text.length) "…" else "")
                hits += ReadAlongSearchHit(
                    bookId = book.id,
                    chapterId = chapter.id,
                    chapterHref = chapter.href,
                    elementId = null,
                    charStart = found,
                    charEnd = end,
                    excerpt = excerpt
                )
                start = end
                if (hits.size >= MAX_HITS_PER_BOOK) break
            }
            hits
        }
    }

    private fun startOfToday(): Long {
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    private fun collectDocumentTree(treeUri: String): List<ReadAlongImportSource> {
        val resolver = context.contentResolver
        val tree = treeUri.toUri()
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val result = mutableListOf<ReadAlongImportSource>()
        fun visit(parentId: String, depth: Int) {
            require(depth <= MAX_TREE_DEPTH) { "目录层级过深" }
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val typeIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    require(result.size <= MAX_TREE_FILES) { "目录文件过多" }
                    val id = cursor.getString(idIndex)
                    val name = cursor.getString(nameIndex)
                    val type = cursor.getString(typeIndex)
                    if (type == DocumentsContract.Document.MIME_TYPE_DIR) {
                        visit(id, depth + 1)
                    } else if (isSupportedName(name)) {
                        result += ReadAlongImportSource(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                            displayName = name,
                            mimeType = type
                        )
                    }
                }
            }
        }
        visit(rootId, 0)
        return result
    }

    private fun resolveSource(source: ReadAlongImportSource): ReadAlongImportSource {
        if (!source.displayName.isNullOrBlank() && !source.mimeType.isNullOrBlank()) return source
        var name = source.displayName
        var mime = source.mimeType ?: context.contentResolver.getType(source.uri.toUri())
        context.contentResolver.query(
            source.uri.toUri(),
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index)
            }
        }
        if (mime.isNullOrBlank()) mime = guessMime(name)
        return source.copy(displayName = name, mimeType = mime)
    }

    private fun copyUri(uri: String, target: File, maxBytes: Long) {
        target.parentFile?.mkdirs()
        val input = context.contentResolver.openInputStream(uri.toUri()) ?: throw IOException("无法打开文件")
        input.use { source -> target.outputStream().use { output -> copyLimited(source, output, maxBytes) } }
    }

    private fun newStagingDirectory(): File = File(context.filesDir, "$LIBRARY_DIR/.staging-${UUID.randomUUID()}").apply {
        require(mkdirs()) { "无法创建导入暂存目录" }
    }

    private suspend fun repairCoverPath(entity: ReadAlongBookEntity): ReadAlongBookEntity {
        val current = entity.coverPath?.let(::File)?.takeIf { it.isFile && it.length() > 0L }
        if (current != null) return entity
        val root = File(entity.packageRoot)
        val fallback = root.walkTopDown()
            .firstOrNull { file ->
                file.isFile && file.nameWithoutExtension.equals("cover", true) &&
                    file.extension.lowercase(Locale.ROOT) in COVER_EXTENSIONS
            }
            ?: return entity
        if (entity.coverPath != fallback.absolutePath) {
            runCatching { dao.updateCoverPath(entity.id, fallback.absolutePath) }
        }
        return entity.copy(coverPath = fallback.absolutePath)
    }

    private fun isEpubSource(source: ReadAlongImportSource): Boolean =
        source.displayName?.endsWith(".epub", true) == true || source.mimeType.equals("application/epub+zip", true)

    private fun isPackageSource(source: ReadAlongImportSource): Boolean {
        val isReadAlong = source.displayName?.endsWith(".readalong.zip", true) == true
        val isCalibre = source.displayName?.endsWith(".calibre", true) == true
        val isAnyZip = source.displayName?.endsWith(".zip", true) == true
        return isReadAlong || isCalibre || (isAnyZip && !isEpubSource(source))
    }

    private fun isAlignmentSource(source: ReadAlongImportSource): Boolean =
        source.displayName?.endsWith(".jsonl", true) == true || source.displayName.equals(ALIGNMENT_FILE, true)

    private fun isManifestSource(source: ReadAlongImportSource): Boolean = source.displayName?.endsWith(".json", true) == true &&
        !source.displayName.equals("provenance.json", true) &&
        !isAlignmentSource(source)

    private fun isAudioSource(source: ReadAlongImportSource): Boolean =
        source.displayName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) in AUDIO_EXTENSIONS ||
            source.mimeType?.startsWith("audio/") == true

    private inline fun <T> resultOf(block: () -> T): OperationResult<T> = try {
        OperationResult.Success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: SecurityException) {
        OperationResult.Failure(OperationError.PERMISSION_DENIED, error.message)
    } catch (error: MissingResourceException) {
        OperationResult.Failure(OperationError.NOT_FOUND, error.message)
    } catch (error: IllegalArgumentException) {
        OperationResult.Failure(OperationError.UNSUPPORTED_FILE, error.message)
    } catch (error: IOException) {
        OperationResult.Failure(OperationError.IO, error.message)
    } catch (error: Exception) {
        OperationResult.Failure(OperationError.UNKNOWN, error.message)
    }

    private class MissingResourceException(message: String) : IllegalStateException(message)

    internal companion object {
        const val PREFS_DEFAULT_SETTINGS = "readalong_default_settings"
        const val ALIGNMENT_FILE = SUPPORT_ALIGNMENT_FILE

        internal fun sanitizeEpubHtml(html: String): String = luzzr.muse.data.readalong.sanitizeEpubHtml(html)

        internal fun extractPlainTextHtml(html: String): String = luzzr.muse.data.readalong.extractPlainTextHtml(html)
    }
}
