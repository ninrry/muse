package luzzr.muse.data.readalong

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

internal const val LIBRARY_DIR = "readalong"
internal const val EPUB_FILE = "book.epub"
internal const val MANIFEST_FILE = "manifest.json"
internal const val ALIGNMENT_FILE = "alignment.jsonl"
internal const val AUDIO_DIR = "audio"
internal const val CONTENT_DIR = "epub-content"
internal const val EPUB_NS = "http://www.idpf.org/2007/ops"

internal const val MAX_IMPORT_BYTES = 500L * 1024 * 1024
internal const val MAX_EXTRACTED_BYTES = 1_000L * 1024 * 1024
internal const val MAX_ENTRY_BYTES = 100L * 1024 * 1024
internal const val MAX_AUDIO_BYTES = 500L * 1024 * 1024
internal const val MAX_ALIGNMENT_BYTES = 64L * 1024 * 1024
internal const val MAX_ENTRY_COUNT = 20_000
internal const val MAX_TREE_FILES = 5_000
internal const val MAX_TREE_DEPTH = 32
internal const val MAX_MANIFEST_BYTES = 2L * 1024 * 1024
internal const val MAX_XML_BYTES = 8L * 1024 * 1024
internal const val MAX_TOC_BYTES = 8L * 1024 * 1024
internal const val MAX_CHAPTER_BYTES = 20L * 1024 * 1024
internal const val MAX_COVER_BYTES = 15L * 1024 * 1024
internal const val MAX_HITS_PER_BOOK = 200
internal const val MIN_READING_CONTENT_CHARS = 80

internal val COVER_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
internal val HTML_CONTENT_EXTENSIONS = setOf("html", "xhtml", "htm")
internal val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b", "ogg", "opus", "wav", "flac", "aac")

private val XML_NAMED_ENTITY = Regex("&([A-Za-z][A-Za-z0-9]+);")
private val HTML_ENTITY_REPLACEMENTS = mapOf(
    "amp" to "&amp;", "lt" to "&lt;", "gt" to "&gt;", "quot" to "&quot;", "apos" to "&apos;",
    "nbsp" to "&#160;", "mdash" to "&#8212;", "ndash" to "&#8211;", "hellip" to "&#8230;",
    "ldquo" to "&#8220;", "rdquo" to "&#8221;", "lsquo" to "&#8216;", "rsquo" to "&#8217;",
    "copy" to "&#169;", "reg" to "&#174;", "trade" to "&#8482;"
)
private val PLAIN_ENTITY_PATTERN = Regex("&(#x[0-9A-Fa-f]+|#[0-9]+|[A-Za-z][A-Za-z0-9]*);")
private val WIDE_SPACE_PATTERN = Regex("[\u00a0\u2002\u2003\u2009]")
private val PLAIN_NAMED_ENTITIES = mapOf(
    "nbsp" to "\u00a0",
    "ensp" to " ",
    "emsp" to " ",
    "thinsp" to " ",
    "amp" to "&",
    "lt" to "<",
    "gt" to ">",
    "quot" to "\"",
    "apos" to "'",
    "mdash" to "\u2014",
    "ndash" to "\u2013",
    "hellip" to "\u2026",
    "ldquo" to "\u201c",
    "rdquo" to "\u201d",
    "lsquo" to "\u2018",
    "rsquo" to "\u2019",
    "copy" to "\u00a9",
    "reg" to "\u00ae",
    "trade" to "\u2122",
    "laquo" to "\u00ab",
    "raquo" to "\u00bb",
    "bull" to "\u2022",
    "middot" to "\u00b7",
    "times" to "\u00d7",
    "divide" to "\u00f7"
)
private val SCRIPT_BLOCK_PATTERN = Regex("<script\\b[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE)
private val SCRIPT_SELF_PATTERN = Regex("<script\\b[^>]*/\\s*>", RegexOption.IGNORE_CASE)
private val IFRAME_BLOCK_PATTERN = Regex("<iframe\\b[^>]*>[\\s\\S]*?</iframe>", RegexOption.IGNORE_CASE)
private val IFRAME_SELF_PATTERN = Regex("<iframe\\b[^>]*/\\s*>", RegexOption.IGNORE_CASE)
private val OBJECT_BLOCK_PATTERN = Regex("<object\\b[^>]*>[\\s\\S]*?</object>", RegexOption.IGNORE_CASE)
private val EMBED_TAG_PATTERN = Regex("<embed\\b[^>]*/?>", RegexOption.IGNORE_CASE)
private val INLINE_EVENT_ATTR_PATTERN = Regex(
    "\\s+on[a-z]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)",
    RegexOption.IGNORE_CASE
)
private val JS_URI_ATTR_PATTERN = Regex(
    "(href|src|xlink:href)\\s*=\\s*([\"'])\\s*javascript:[^\"']*\\2",
    RegexOption.IGNORE_CASE
)

internal fun extractArchive(zip: ZipFile, root: File) {
    require(zip.size() <= MAX_ENTRY_COUNT) { "压缩包文件过多" }
    var total = 0L
    zip.entries().asSequence().forEach { entry ->
        if (entry.isDirectory) return@forEach
        val target = safeFile(root, entry.name)
        require(entry.size < 0 || entry.size <= MAX_ENTRY_BYTES) { "压缩包条目过大: ${entry.name}" }
        target.parentFile?.mkdirs()
        zip.getInputStream(entry).use { input ->
            target.outputStream().use { output ->
                total += copyLimited(input, output, MAX_ENTRY_BYTES)
                require(total <= MAX_EXTRACTED_BYTES) { "解压后内容超过大小限制" }
            }
        }
    }
}

internal fun validateArchive(zip: ZipFile) {
    require(zip.size() <= MAX_ENTRY_COUNT) { "EPUB 文件过多" }
    var declaredTotal = 0L
    zip.entries().asSequence().forEach { entry ->
        safeArchivePath(entry.name)
        require(entry.size < 0 || entry.size <= MAX_ENTRY_BYTES) { "EPUB 条目过大" }
        if (entry.size > 0) {
            declaredTotal += entry.size
            require(declaredTotal <= MAX_EXTRACTED_BYTES) { "EPUB 解压后过大" }
        }
    }
}

internal fun readEntry(zip: ZipFile, name: String, maxBytes: Long): ByteArray {
    val entry = zip.getEntry(name) ?: throw IllegalArgumentException("缺少 EPUB 条目: $name")
    require(!entry.isDirectory && (entry.size < 0 || entry.size <= maxBytes)) { "EPUB 条目超过大小限制: $name" }
    return zip.getInputStream(entry).use { input ->
        ByteArrayOutputStream().use { output ->
            copyLimited(input, output, maxBytes)
            output.toByteArray()
        }
    }
}

internal fun copyLimited(input: InputStream, output: OutputStream, maxBytes: Long): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        require(total <= maxBytes) { "文件超过大小限制" }
        output.write(buffer, 0, count)
    }
    return total
}

internal fun copyDirectoryBounded(source: File, target: File) {
    require(source.isDirectory) { "书籍资源目录不存在" }
    var total = 0L
    var count = 0
    source.walkTopDown().forEach { file ->
        val relative = file.relativeTo(source).invariantSeparatorsPath
        if (relative.isBlank()) return@forEach
        count++
        require(count <= MAX_ENTRY_COUNT) { "书籍资源文件过多" }
        val destination = safeFile(target, relative)
        if (file.isDirectory) {
            destination.mkdirs()
        } else {
            total += file.length()
            require(file.length() <= MAX_ENTRY_BYTES && total <= MAX_EXTRACTED_BYTES) { "书籍资源过大" }
            destination.parentFile?.mkdirs()
            file.copyTo(destination, overwrite = true)
        }
    }
}

internal fun commitDirectory(staging: File, finalRoot: File) {
    finalRoot.parentFile?.mkdirs()
    val backup = File(finalRoot.parentFile, ".backup-${finalRoot.name}-${UUID.randomUUID()}")
    if (finalRoot.exists()) require(finalRoot.renameTo(backup)) { "无法备份旧书籍资源" }
    try {
        require(staging.renameTo(finalRoot)) { "无法保存书籍资源" }
        backup.deleteRecursively()
    } catch (error: Exception) {
        if (!finalRoot.exists() && backup.exists()) backup.renameTo(finalRoot)
        throw error
    }
}

internal fun parseXml(bytes: ByteArray): Document {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { isXIncludeAware = false }
        runCatching { setExpandEntityReferences(false) }
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }
    return factory.newDocumentBuilder().parse(sanitizeEpubXml(bytes).inputStream())
}

/**
 * EPUB XHTML commonly declares the XHTML DTD. We keep DTD processing disabled
 * (to prevent XXE and entity-expansion attacks), but remove declarations before
 * parsing so otherwise valid EPUB content remains importable.
 */
internal fun sanitizeEpubXml(bytes: ByteArray): ByteArray {
    val withoutDoctype = stripDoctypeDeclarations(bytes.toString(StandardCharsets.UTF_8))
    val safeEntities = XML_NAMED_ENTITY.replace(withoutDoctype) { match ->
        HTML_ENTITY_REPLACEMENTS[match.groupValues[1]] ?: "&#xfffd;"
    }
    return safeEntities.toByteArray(StandardCharsets.UTF_8)
}

internal fun stripDoctypeDeclarations(xml: String): String {
    var cursor = 0
    val cleaned = StringBuilder(xml.length)
    while (cursor < xml.length) {
        val start = xml.indexOf("<!DOCTYPE", cursor, ignoreCase = true)
        if (start < 0) {
            cleaned.append(xml, cursor, xml.length)
            break
        }
        cleaned.append(xml, cursor, start)
        val end = findDoctypeEnd(xml, start)
            ?: throw IllegalArgumentException("不完整的 XML DOCTYPE 声明")
        cursor = end + 1
    }
    return cleaned.toString()
}

private fun findDoctypeEnd(xml: String, start: Int): Int? {
    var quote: Char? = null
    var internalSubsetDepth = 0
    for (index in (start + "<!DOCTYPE".length) until xml.length) {
        val char = xml[index]
        if (quote != null) {
            if (char == quote) quote = null
            continue
        }
        when (char) {
            '\'', '\"' -> quote = char
            '[' -> internalSubsetDepth += 1
            ']' -> if (internalSubsetDepth > 0) internalSubsetDepth -= 1
            '>' -> if (internalSubsetDepth == 0) return index
        }
    }
    return null
}

internal fun sanitizeEpubHtml(html: String): String {
    var cleaned = html
    cleaned = SCRIPT_BLOCK_PATTERN.replace(cleaned, "")
    cleaned = SCRIPT_SELF_PATTERN.replace(cleaned, "")
    cleaned = IFRAME_BLOCK_PATTERN.replace(cleaned, "")
    cleaned = IFRAME_SELF_PATTERN.replace(cleaned, "")
    cleaned = OBJECT_BLOCK_PATTERN.replace(cleaned, "")
    cleaned = EMBED_TAG_PATTERN.replace(cleaned, "")
    cleaned = INLINE_EVENT_ATTR_PATTERN.replace(cleaned, "")
    cleaned = JS_URI_ATTR_PATTERN.replace(cleaned, "$1=$2#$2")
    return cleaned
}

internal fun sanitizeExtractedHtml(contentDir: File) {
    contentDir.walkTopDown().forEach { file ->
        if (!file.isFile) return@forEach
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext !in HTML_CONTENT_EXTENSIONS) return@forEach
        val original = file.readText(StandardCharsets.UTF_8)
        val sanitized = sanitizeEpubHtml(original)
        if (sanitized != original) {
            file.writeText(sanitized, StandardCharsets.UTF_8)
        }
    }
}

internal fun extractPlainTextHtml(html: String): String {
    val builder = StringBuilder()
    var skippedDepth = 0
    var i = 0
    while (i < html.length) {
        val c = html[i]
        if (c == '<') {
            val close = html.indexOf('>', i)
            if (close < 0) break
            val rawTag = html.substring(i + 1, close).trim()
            val closing = rawTag.startsWith("/")
            val tag = rawTag.removePrefix("/").takeWhile { !it.isWhitespace() && it != '/' }
                .lowercase(Locale.ROOT)
            if (tag in setOf("head", "style", "script", "noscript", "svg")) {
                if (closing) {
                    skippedDepth = (skippedDepth - 1).coerceAtLeast(0)
                } else if (!rawTag.endsWith("/")) {
                    skippedDepth++
                }
                i = close + 1
                continue
            }
            // Keep element boundaries out of the index to match WebView TreeWalker.
            i = close + 1
            continue
        }
        if (skippedDepth == 0) builder.append(c)
        i++
    }
    val decoded = PLAIN_ENTITY_PATTERN.replace(builder.toString()) { match ->
        val token = match.groupValues[1]
        when {
            token.startsWith("#x", ignoreCase = true) -> {
                decodeNumericEntity(token.substring(2).toIntOrNull(16), match.value)
            }
            token.startsWith("#") -> {
                decodeNumericEntity(token.substring(1).toIntOrNull(), match.value)
            }
            else -> PLAIN_NAMED_ENTITIES[token.lowercase(Locale.ROOT)] ?: match.value
        }
    }
    return WIDE_SPACE_PATTERN.replace(decoded, " ")
        .replace(Regex("\\s+"), " ")
}

private fun decodeNumericEntity(code: Int?, fallback: String): String {
    if (code == null || !Character.isValidCodePoint(code)) return fallback
    val allowedWhitespace = code == 0x09 || code == 0x0A || code == 0x0D
    return if (!Character.isISOControl(code) || allowedWhitespace) {
        String(Character.toChars(code))
    } else {
        fallback
    }
}

internal fun resolveHref(base: String, href: String): Pair<String, String?> {
    val rawPath = href.substringBefore('#')
    val decoded = runCatching { URLDecoder.decode(rawPath, StandardCharsets.UTF_8.name()) }
        .getOrDefault(rawPath)
    val path = resolvePath(base, decoded)
    return path to href.substringAfter('#', "").takeIf(String::isNotBlank)
}

internal fun resolvePath(base: String, href: String): String = safeArchivePath(
    listOf(base, href).filter(String::isNotBlank).joinToString("/")
)

internal fun safeArchivePath(raw: String): String {
    val normalized = raw.replace('\\', '/').trim()
    require(normalized.isNotBlank() && !normalized.startsWith('/') && !normalized.contains("://")) { "不安全的压缩包路径" }
    val parts = mutableListOf<String>()
    normalized.split('/').forEach { part ->
        when (part) {
            "", "." -> Unit
            ".." -> require(parts.isNotEmpty()) { "不安全的压缩包路径" }.also { parts.removeAt(parts.lastIndex) }
            else -> parts += part
        }
    }
    require(parts.isNotEmpty()) { "不安全的压缩包路径" }
    return parts.joinToString("/")
}

internal fun safeFile(root: File, relative: String): File {
    val clean = safeArchivePath(relative)
    val rootCanonical = root.canonicalFile
    val target = File(rootCanonical, clean).canonicalFile
    require(target.path.startsWith(rootCanonical.path + File.separator)) { "不安全的文件路径" }
    return target
}

internal fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun guessMime(name: String?): String? = when (name?.substringAfterLast('.', "")?.lowercase(Locale.ROOT)) {
    "epub" -> "application/epub+zip"
    "zip" -> "application/zip"
    "json" -> "application/json"
    "jsonl" -> "application/x-ndjson"
    in AUDIO_EXTENSIONS -> "audio/*"
    else -> null
}

internal fun safeDisplayName(name: String?, fallback: String): String {
    val candidate = name?.substringAfterLast('/')?.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_")?.trim().orEmpty()
    return candidate.take(180).ifBlank { fallback }
}

internal fun uniqueFile(directory: File, name: String): File {
    val first = File(directory, name)
    if (!first.exists()) return first
    val stem = name.substringBeforeLast('.', name)
    val extension = name.substringAfterLast('.', "").takeIf(String::isNotBlank)?.let { ".$it" }.orEmpty()
    var index = 2
    while (true) {
        val candidate = File(directory, "$stem-$index$extension")
        if (!candidate.exists()) return candidate
        index++
    }
}

internal fun isSupportedName(name: String): Boolean {
    val lower = name.lowercase(Locale.ROOT)
    return lower.endsWith(".epub") || lower.endsWith(".zip") || lower.endsWith(".json") ||
        lower.endsWith(".jsonl") || lower.substringAfterLast('.', "") in AUDIO_EXTENSIONS
}

internal fun normalizeMatchKey(value: String): String = value.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")

internal fun Document.elements(localName: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", localName)
    return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
}

internal fun Element.directChildren(localName: String): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
        .filter { it.localName == localName || it.tagName.substringAfter(':') == localName }

internal fun Element.descendants(localName: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", localName)
    return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
}
