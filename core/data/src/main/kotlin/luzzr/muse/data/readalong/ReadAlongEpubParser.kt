package luzzr.muse.data.readalong

import android.media.MediaMetadataRetriever
import luzzr.muse.domain.model.ReadAlongChapter
import luzzr.muse.domain.model.ReadAlongTocEntry
import luzzr.muse.domain.model.ReadAlongTocRuleEngine
import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.ZipFile

internal data class EpubManifestItem(
    val id: String,
    val path: String,
    val mediaType: String,
    val properties: Set<String>
)

internal data class AudioManifest(val path: String?, val durationMs: Long)

internal data class RawTocEntry(
    val id: String,
    val title: String,
    val path: String,
    val fragment: String?,
    val depth: Int,
    val parentId: String?
)

internal data class ManifestMetadata(
    val title: String = "",
    val author: String = ""
) {
    companion object {
        fun from(manifest: JSONObject) = ManifestMetadata(
            title = manifest.optString("title").trim(),
            author = manifest.optString("author").trim()
        )
    }
}

internal data class ParsedEpub(
    val title: String,
    val author: String,
    val language: String,
    val publisher: String,
    val isbn: String,
    val description: String,
    val pubDate: String,
    val tags: List<String>,
    val wordCount: Int,
    val totalChapters: Int,
    val epubPath: String,
    val coverPath: String?,
    val chapters: List<ReadAlongChapter>,
    val toc: List<ReadAlongTocEntry>,
    val usedFallbackToc: Boolean
) {
    fun rebaseTo(finalRoot: File): ParsedEpub {
        val stagingRoot = requireNotNull(File(epubPath).parentFile) {
            "staging root missing for $epubPath"
        }
        fun rebase(path: String?): String? = path?.let { original ->
            val relative = File(original).relativeTo(stagingRoot).invariantSeparatorsPath
            File(finalRoot, relative).absolutePath
        }
        return copy(
            epubPath = rebase(epubPath)!!,
            coverPath = rebase(coverPath),
            chapters = chapters.map { chapter ->
                chapter.copy(htmlPath = rebase(chapter.htmlPath)!!, audioPath = rebase(chapter.audioPath))
            }
        )
    }
}

internal fun parseEpub(epub: File, root: File, audioMap: Map<String, AudioManifest>, tocPatterns: List<String> = emptyList()): ParsedEpub {
    ZipFile(epub).use { zip ->
        validateArchive(zip)
        val container = parseXml(readEntry(zip, "META-INF/container.xml", MAX_XML_BYTES))
        val opfPath = container.elements("rootfile").firstOrNull()?.getAttribute("full-path")?.trim()
            ?: throw IllegalArgumentException("EPUB container.xml 缺少 rootfile")
        val opf = parseXml(readEntry(zip, opfPath, MAX_XML_BYTES))
        val opfDir = opfPath.substringBeforeLast('/', "")
        val manifestItems = opf.elements("item").mapNotNull { item ->
            val id = item.getAttribute("id").takeIf(String::isNotBlank) ?: return@mapNotNull null
            val href = item.getAttribute("href").takeIf(String::isNotBlank) ?: return@mapNotNull null
            id to EpubManifestItem(
                id = id,
                path = resolveHref(opfDir, href).first,
                mediaType = item.getAttribute("media-type"),
                properties = item.getAttribute("properties").split(Regex("\\s+")).filter(String::isNotBlank).toSet()
            )
        }.toMap()
        val spineElement = opf.elements("spine").firstOrNull()
        val spine = opf.elements("itemref").mapNotNull { manifestItems[it.getAttribute("idref")] }
            .filter { it.mediaType == "application/xhtml+xml" || it.mediaType == "text/html" }
        require(spine.isNotEmpty()) { "EPUB spine 为空" }

        val contentDir = File(root, CONTENT_DIR).apply { mkdirs() }
        extractArchive(zip, contentDir)
        sanitizeExtractedHtml(contentDir)
        val rawToc = parseToc(zip, manifestItems, spineElement, opfDir)
        val fallbackToc = mutableListOf<RawTocEntry>()
        val tocTitles = rawToc.groupBy { it.path }.mapValues { (_, rows) -> rows.first().title }
        val tocPaths = rawToc.map { it.path }.toSet()
        val chapters = spine.mapIndexed { index, item ->
            val bytes = readEntry(zip, item.path, MAX_CHAPTER_BYTES)
            val htmlPath = safeFile(contentDir, item.path)
            val document = parseXml(bytes)
            if (rawToc.isEmpty()) {
                collectFallbackHeadings(document, item.path, tocPatterns, fallbackToc)
            }
            val title = tocTitles[item.path].orEmpty()
                .ifBlank { document.elements("h1").firstOrNull()?.textContent?.trim().orEmpty() }
                .ifBlank { document.elements("h2").firstOrNull()?.textContent?.trim().orEmpty() }
                .ifBlank { document.elements("title").firstOrNull()?.textContent?.trim().orEmpty() }
                .ifBlank { "第 ${index + 1} 章" }
            val generatedId = "ch${(index + 1).toString().padStart(3, '0')}"
            val audio = audioMap[generatedId]
                ?: audioMap[item.id]
                ?: audioMap[item.path]
                ?: audioMap[item.path.substringAfterLast('/')]
            val audioFile = audio?.path?.let { safeFile(root, it) }?.takeIf(File::isFile)
            val htmlText = document.documentElement?.textContent.orEmpty()
            val chars = htmlText.replace(Regex("\\s+"), "").length
            ReadAlongChapter(
                id = generatedId,
                title = title,
                index = index,
                href = item.path,
                htmlPath = htmlPath.absolutePath,
                audioPath = audioFile?.absolutePath,
                audioDurationMs = audio?.durationMs ?: 0L,
                sourceChars = chars,
                wordCount = estimateWordCount(htmlText),
                audioByteSize = audioFile?.length() ?: 0L,
                audioSha256 = audioFile?.let(::sha256),
                isReadingContent = isReadingContent(item, document, audioFile != null, item.path in tocPaths)
            )
        }
        val effectiveToc = if (rawToc.isNotEmpty()) rawToc else fallbackToc
        val chapterIndexByPath = chapters.associate { it.href to it.index }
        val toc = effectiveToc.mapNotNull { raw ->
            val chapterIndex = chapterIndexByPath[raw.path] ?: return@mapNotNull null
            ReadAlongTocEntry(raw.id, raw.title, raw.path, raw.fragment, chapterIndex, raw.depth, raw.parentId)
        }.ifEmpty {
            chapters.filter { it.isReadingContent }
                .ifEmpty { chapters }
                .map { chapter ->
                    ReadAlongTocEntry("toc-${chapter.index}", chapter.title, chapter.href, null, chapter.index, 0, null)
                }
        }
        val coverPath = extractCoverPath(zip, opf, manifestItems, root)
        val opfElement = opf.documentElement
        val publisher = opfElement.descendants("publisher").joinToString(" / ") { it.textContent.trim() }.ifBlank { "" }
        val rights = opfElement.descendants("rights").joinToString(" ") { it.textContent.trim() }.ifBlank { "" }
        val enrichedPublisher = listOf(publisher, rights).filter { it.isNotBlank() }.joinToString(" · ")
        val identifiers = opfElement.descendants("identifier").map { it.textContent.trim() }
        return ParsedEpub(
            title = opf.elements("title").firstOrNull()?.textContent?.trim().orEmpty(),
            author = opf.elements("creator").map { it.textContent.trim() }
                .filter(String::isNotBlank).distinct().joinToString(" / "),
            language = opf.elements("language").firstOrNull()?.textContent?.trim().orEmpty().ifBlank { "zh" },
            publisher = enrichedPublisher,
            isbn = identifiers.firstOrNull { it.matches(Regex("(ISBN\\s*1[03]?:?\\s*)?\\d{9}[\\dXx]")) }.orEmpty(),
            description = opfElement.descendants("description").joinToString("\n") { it.textContent.trim() }.ifBlank { "" },
            pubDate = opfElement.descendants("date").firstOrNull()?.textContent?.trim().orEmpty(),
            tags = opfElement.descendants("subject").map { it.textContent.trim() }.filter { it.isNotBlank() },
            wordCount = chapters.sumOf { it.sourceChars },
            totalChapters = chapters.size,
            epubPath = epub.absolutePath,
            coverPath = coverPath,
            chapters = chapters,
            toc = toc,
            usedFallbackToc = rawToc.isEmpty()
        )
    }
}

private fun collectFallbackHeadings(document: Document, path: String, tocPatterns: List<String>, fallbackToc: MutableList<RawTocEntry>) {
    val headings = document.elements("h1") + document.elements("h2") + document.elements("h3")
    headings.forEach { heading ->
        val headingText = heading.textContent.replace(Regex("\\s+"), " ").trim()
        if (ReadAlongTocRuleEngine.isLikelyHeading(headingText, heading.tagName, tocPatterns)) {
            fallbackToc += RawTocEntry(
                id = "toc-fallback-${fallbackToc.size}",
                title = headingText,
                path = path,
                fragment = heading.getAttribute("id").takeIf(String::isNotBlank),
                depth = heading.tagName
                    .lowercase(Locale.ROOT)
                    .removePrefix("h")
                    .toIntOrNull()
                    ?.minus(1)
                    ?.coerceAtLeast(0)
                    ?: 0,
                parentId = null
            )
        }
    }
}

private fun extractCoverPath(zip: ZipFile, opf: Document, manifestItems: Map<String, EpubManifestItem>, root: File): String? {
    val cover = manifestItems.values.firstOrNull { "cover-image" in it.properties }
        ?: manifestItems.values.firstOrNull { it.id.contains("cover", true) && it.mediaType.startsWith("image/") }
    val epub2CoverId = opf.elements("meta").firstOrNull {
        it.getAttribute("name").equals("cover", true)
    }?.getAttribute("content")?.takeIf(String::isNotBlank)
    val coverItem = epub2CoverId?.let(manifestItems::get) ?: cover
    val extractedCoverPath = coverItem?.path?.let { path ->
        runCatching {
            val extension = path.substringAfterLast('.', "jpg").take(8).lowercase(Locale.ROOT)
            require(extension in COVER_EXTENSIONS) { "不支持的封面格式" }
            val target = File(root, "cover.$extension")
            target.writeBytes(readEntry(zip, path, MAX_COVER_BYTES))
            target.absolutePath
        }.getOrNull()
    }
    return extractedCoverPath ?: root.walkTopDown()
        .firstOrNull { file ->
            file.isFile && file.nameWithoutExtension.equals("cover", true) &&
                file.extension.lowercase(Locale.ROOT) in COVER_EXTENSIONS
        }?.absolutePath
}

private fun isReadingContent(item: EpubManifestItem, document: Document, hasAudio: Boolean, appearsInToc: Boolean): Boolean {
    if ("nav" in item.properties) return false
    if (hasAudio || appearsInToc) return true
    val identity = "${item.id}/${item.path}".lowercase(Locale.ROOT)
    if (identity.contains("cover") || identity.contains("nav") || identity.contains("toc")) return false
    val prose = document.documentElement?.textContent.orEmpty().replace(Regex("\\s+"), "")
    val hasStructuralText = document.elements("p").isNotEmpty() ||
        document.elements("h1").isNotEmpty() ||
        document.elements("h2").isNotEmpty()
    return hasStructuralText && prose.length >= MIN_READING_CONTENT_CHARS
}

private fun parseToc(zip: ZipFile, manifest: Map<String, EpubManifestItem>, spine: Element?, opfDir: String): List<RawTocEntry> {
    val nav = manifest.values.firstOrNull { "nav" in it.properties }
    if (nav != null) {
        val result = parseNavDocument(parseXml(readEntry(zip, nav.path, MAX_TOC_BYTES)), nav.path)
        if (result.isNotEmpty()) return result
    }
    val ncxId = spine?.getAttribute("toc")?.takeIf(String::isNotBlank)
    val ncx = ncxId?.let(manifest::get)
        ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
    if (ncx != null) {
        val result = parseNcxDocument(parseXml(readEntry(zip, ncx.path, MAX_TOC_BYTES)), ncx.path)
        if (result.isNotEmpty()) return result
    }
    val guide = spine?.ownerDocument?.elements("reference").orEmpty()
    return guide.mapIndexedNotNull { index, element ->
        val href = element.getAttribute("href").takeIf(String::isNotBlank) ?: return@mapIndexedNotNull null
        val resolved = resolveHref(opfDir, href)
        RawTocEntry(
            id = "toc-guide-$index",
            title = element.getAttribute("title").ifBlank { "章节 ${index + 1}" },
            path = resolved.first,
            fragment = resolved.second,
            depth = 0,
            parentId = null
        )
    }
}

private fun parseNavDocument(document: Document, navPath: String): List<RawTocEntry> {
    val nav = document.elements("nav").firstOrNull { element ->
        val type = listOf(element.getAttribute("epub:type"), element.getAttributeNS(EPUB_NS, "type"))
            .joinToString(" ")
        type.split(Regex("\\s+")).contains("toc")
    } ?: document.elements("nav").firstOrNull() ?: return emptyList()
    val root = nav.directChildren("ol").firstOrNull() ?: return emptyList()
    val result = mutableListOf<RawTocEntry>()
    fun visit(ol: Element, depth: Int, parentId: String?) {
        ol.directChildren("li").forEach { li ->
            val labelElement = li.directChildren("a").firstOrNull() ?: li.directChildren("span").firstOrNull()
            val title = labelElement?.textContent?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            val href = labelElement?.getAttribute("href").orEmpty()
            val id = "toc-${result.size}"
            val nextParent = if (title.isNotBlank() && href.isNotBlank()) {
                val resolved = resolveHref(navPath.substringBeforeLast('/', ""), href)
                result += RawTocEntry(id, title, resolved.first, resolved.second, depth, parentId)
                id
            } else {
                parentId
            }
            li.directChildren("ol").forEach { visit(it, depth + 1, nextParent) }
        }
    }
    visit(root, 0, null)
    return result
}

private fun parseNcxDocument(document: Document, ncxPath: String): List<RawTocEntry> {
    val navMap = document.elements("navMap").firstOrNull() ?: return emptyList()
    val result = mutableListOf<RawTocEntry>()
    fun visit(parent: Element, depth: Int, parentId: String?) {
        parent.directChildren("navPoint").forEach { point ->
            val title = point.descendants("text").firstOrNull()?.textContent?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            val href = point.descendants("content").firstOrNull()?.getAttribute("src").orEmpty()
            val id = "toc-${result.size}"
            val nextParent = if (title.isNotBlank() && href.isNotBlank()) {
                val resolved = resolveHref(ncxPath.substringBeforeLast('/', ""), href)
                result += RawTocEntry(id, title, resolved.first, resolved.second, depth, parentId)
                id
            } else {
                parentId
            }
            visit(point, depth + 1, nextParent)
        }
    }
    visit(navMap, 0, null)
    return result
}

internal fun bindLooseAudio(parsed: ParsedEpub, root: File): ParsedEpub {
    val allAudio = root.walkTopDown()
        .filter { it.isFile && it.extension.lowercase(Locale.ROOT) in AUDIO_EXTENSIONS }
        .toList()
    if (allAudio.isEmpty()) return parsed
    val unused = allAudio.toMutableList()
    val bound = parsed.chapters.map { chapter ->
        if (chapter.audioPath != null) {
            unused.removeAll { it.absolutePath == chapter.audioPath }
            chapter
        } else {
            val normalizedTitle = normalizeMatchKey(chapter.title)
            val indexTokens = listOf(
                chapter.id.lowercase(Locale.ROOT),
                (chapter.index + 1).toString(),
                (chapter.index + 1).toString().padStart(2, '0'),
                (chapter.index + 1).toString().padStart(3, '0')
            )
            val match = unused.firstOrNull { file ->
                val key = normalizeMatchKey(file.nameWithoutExtension)
                key == normalizedTitle || indexTokens.any { token -> key == token || key.endsWith(token) }
            }
            if (match != null) {
                unused.remove(match)
                chapter.copy(
                    audioPath = match.absolutePath,
                    audioDurationMs = if (mediaDuration(match) > 0L) mediaDuration(match) else chapter.audioDurationMs,
                    audioByteSize = match.length(),
                    audioSha256 = sha256(match)
                )
            } else {
                chapter
            }
        }
    }.toMutableList()
    if (unused.isNotEmpty()) {
        val openIndices = bound.indices.filter { bound[it].audioPath == null }
        if (unused.size == openIndices.size) {
            unused.sortedBy { it.name.lowercase(Locale.ROOT) }.zip(openIndices).forEach { (file, index) ->
                bound[index] = bound[index].copy(
                    audioPath = file.absolutePath,
                    audioDurationMs = mediaDuration(file),
                    audioByteSize = file.length(),
                    audioSha256 = sha256(file)
                )
            }
        }
    }
    return parsed.copy(chapters = bound)
}

internal fun normalizeAlignment(root: File, manifest: JSONObject?) {
    val relative = manifest?.optString("alignment")?.takeIf(String::isNotBlank) ?: ALIGNMENT_FILE
    val source = runCatching { safeFile(root, relative) }.getOrNull() ?: return
    val target = File(root, ALIGNMENT_FILE)
    if (source.isFile && source.canonicalPath != target.canonicalPath) source.copyTo(target, overwrite = true)
    if (target.isFile) require(target.length() <= MAX_ALIGNMENT_BYTES) { "alignment.jsonl 过大" }
}

internal fun buildChapterAudioMap(manifest: JSONObject, root: File): Map<String, AudioManifest> {
    val result = mutableMapOf<String, AudioManifest>()
    val chapters = manifest.optJSONArray("chapters") ?: JSONArray()
    val audioRoot = manifest.optString("audio_root").takeIf(String::isNotBlank) ?: AUDIO_DIR
    for (index in 0 until chapters.length()) {
        val item = chapters.optJSONObject(index) ?: continue
        // 兼容两种 schema：
        //  1) {"audio": "audio/ch001.m4a", "id": "ch001", "href": "OEBPS/ch001.xhtml"}
        //  2) {"id": "ch001", "href": "...", "filename": "ch001.m4a"}  → 拼成 audioRoot + filename
        val path = item.optString("audio").takeIf(String::isNotBlank)
            ?: item.optString("filename").takeIf(String::isNotBlank)
                ?.let { fname -> if (fname.contains('/')) fname else "$audioRoot/$fname" }
        val value = AudioManifest(
            path = path,
            durationMs = item.optDouble("duration", 0.0).takeIf { it > 0 }?.times(1000)?.toLong() ?: 0L
        )
        listOf(item.optString("id"), item.optString("href"), item.optString("href").substringAfterLast('/'))
            .filter(String::isNotBlank).forEach { result[it] = value }
    }
    // 当 manifest 没有 chapters 数组（e.g. zaibiekangqiao）时，回退到扫 audio/ 目录
    // 用文件名作为 key（ch001、ch001.m4a、chapter-1.m4a 等），由 parseEpub 解析时回退匹配
    if (result.isEmpty()) {
        val audioDir = runCatching { safeFile(root, audioRoot) }.getOrNull() ?: return result
        if (audioDir.isDirectory) {
            audioDir.listFiles().orEmpty()
                .filter { it.isFile && it.extension.lowercase(Locale.ROOT) in AUDIO_EXTENSIONS }
                .forEach { file ->
                    val base = file.nameWithoutExtension
                    val audioManifest = AudioManifest(
                        path = file.relativeTo(root).invariantSeparatorsPath,
                        durationMs = mediaDuration(file)
                    )
                    listOf(base, base.removeSuffix("-m4a")).forEach { result[it] = audioManifest }
                }
        }
    }
    return result
}

internal fun alignedChapterIds(alignment: File, chapters: List<ReadAlongChapter>): Set<String> {
    val byId = chapters.associateBy { it.id }
    return alignment.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
        lines.filter(String::isNotBlank).mapNotNull { line ->
            val json = runCatching { JSONObject(line) }.getOrNull() ?: return@mapNotNull null
            val chapterId = json.optString("chapter_id")
            val chapter = byId[chapterId] ?: return@mapNotNull null
            parseSentence(json, chapterId, chapter.href)
                ?.takeIf { sentence -> sentence.units.any { it.endMs > it.startMs } }
                ?.chapterId
        }.toSet()
    }
}

internal fun selectInitialChapter(chapters: List<ReadAlongChapter>): ReadAlongChapter? =
    chapters.firstOrNull { it.isReadingContent && it.audioPath != null }
        ?: chapters.firstOrNull { it.isReadingContent }
        ?: chapters.firstOrNull { it.audioPath != null }
        ?: chapters.firstOrNull()

internal fun tocPatterns(manifest: JSONObject?): List<String> {
    if (manifest == null) return emptyList()
    val direct = manifest.optJSONArray("toc_regex")?.let { array ->
        (0 until array.length()).mapNotNull { index -> array.optString(index).takeIf(String::isNotBlank) }
    }.orEmpty()
    if (direct.isNotEmpty()) return direct
    return manifest.optJSONArray("toc_rules")?.let { array ->
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index)
            item?.optString("regex")?.takeIf(String::isNotBlank)
        }
    }.orEmpty()
}

internal fun mediaDuration(file: File): Long = runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(file.absolutePath)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } finally {
        retriever.release()
    }
}.getOrDefault(0L)
