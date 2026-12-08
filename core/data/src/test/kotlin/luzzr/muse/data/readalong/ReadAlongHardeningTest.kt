package luzzr.muse.data.readalong

import android.content.Context
import io.mockk.coEvery
import io.mockk.mockk
import luzzr.muse.core.result.OperationResult
import luzzr.muse.data.database.ReadAlongBookEntity
import luzzr.muse.data.database.ReadAlongDao
import luzzr.muse.data.library.LibraryMediaInvalidation
import luzzr.muse.data.repository.ReadAlongRepositoryImpl
import luzzr.muse.domain.model.ReadAlongAnnotation
import luzzr.muse.domain.model.ReadAlongAnnotationColor
import luzzr.muse.domain.model.ReadAlongBook
import luzzr.muse.domain.model.ReadAlongChapter
import luzzr.muse.domain.model.ReadAlongProgress
import luzzr.muse.domain.model.ReadAlongTocEntry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.test.runTest

@RunWith(RobolectricTestRunner::class)
class ReadAlongHardeningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `sentence fallback unit uses relative duration without double-offset drift`() = runTest {
        val packageRoot = tempFolder.newFolder("book-pkg")
        val html = File(packageRoot, "epub-content/ch001.xhtml").apply {
            parentFile?.mkdirs()
            writeText("<html><body><p>Hello world</p></body></html>", StandardCharsets.UTF_8)
        }
        File(packageRoot, ReadAlongRepositoryImpl.ALIGNMENT_FILE).writeText(
            JSONObject().apply {
                put("sentence_id", "s1")
                put("chapter_id", "ch001")
                put("source_text", "Hello world")
                put("spoken_text", "Hello world")
                put(
                    "source_locator",
                    JSONObject().apply {
                        put("epub_href", "OEBPS/ch001.xhtml")
                        put("chapter_char_start", 0)
                        put("chapter_char_end", 11)
                    }
                )
                put(
                    "audio_locator",
                    JSONObject().apply {
                        put("chapter_start_seconds", 10.0)
                        put("chapter_end_seconds", 13.0)
                    }
                )
            }.toString() + "\n",
            StandardCharsets.UTF_8
        )

        val chaptersJson = JSONArray().apply {
            put(
                JSONObject().apply {
                    put("id", "ch001")
                    put("title", "Chapter 1")
                    put("index", 0)
                    put("href", "OEBPS/ch001.xhtml")
                    put("htmlPath", html.absolutePath)
                    put("audioPath", File(packageRoot, "audio/ch001.m4a").absolutePath)
                    put("audioDurationMs", 30_000L)
                    put("sourceChars", 11)
                    put("wordCount", 2)
                }
            )
        }.toString()

        val dao = mockk<ReadAlongDao>(relaxed = true)
        coEvery { dao.getBook("book-1") } returns ReadAlongBookEntity(
            id = "book-1",
            title = "Test",
            author = "Author",
            language = "en",
            publisher = "",
            isbn = "",
            description = "",
            pubDate = "",
            tags = "",
            wordCount = 2,
            totalChapters = 1,
            epubPath = File(packageRoot, "book.epub").absolutePath,
            packageRoot = packageRoot.absolutePath,
            coverPath = null,
            chaptersJson = chaptersJson,
            tocJson = "[]",
            hasAlignment = true,
            sourceFingerprint = "fp",
            createdAt = 1L,
            updatedAt = 1L
        )
        val repository = ReadAlongRepositoryImpl(
            context = mockk<Context>(relaxed = true),
            dao = dao,
            libraryMediaInvalidation = LibraryMediaInvalidation()
        )

        val loaded = repository.loadChapterData("book-1", 0) as OperationResult.Success
        val sentence = loaded.value.sentences.single()
        assertEquals(0L, sentence.units.single().startMs)
        assertEquals(3_000L, sentence.units.single().endMs)
        assertEquals(10_000L, loaded.value.units.single().startMs)
        assertEquals(13_000L, loaded.value.units.single().endMs)
    }

    @Test
    fun `sanitizeEpubHtml strips scripts, iframes, event handlers, and javascript URIs`() {
        val dirty = """
            <html><body>
            <script>alert(1)</script>
            <iframe src="https://evil.example"></iframe>
            <p onclick="evil()">Hi <a href="javascript:steal()">link</a> <a href="#ch2">safe</a></p>
            <img src="cover.jpg" onerror="boom()" />
            </body></html>
        """.trimIndent()

        val cleaned = ReadAlongRepositoryImpl.sanitizeEpubHtml(dirty)

        assertFalse(cleaned.contains("<script", ignoreCase = true))
        assertFalse(cleaned.contains("<iframe", ignoreCase = true))
        assertFalse(cleaned.contains("onclick", ignoreCase = true))
        assertFalse(cleaned.contains("onerror", ignoreCase = true))
        assertFalse(cleaned.contains("javascript:", ignoreCase = true))
        assertTrue(cleaned.contains("href=\"#ch2\""))
        assertTrue(cleaned.contains("src=\"cover.jpg\""))
        assertTrue(cleaned.contains("Hi "))
    }

    @Test
    fun `extractPlainTextHtml decodes numeric and named entities cleanly without double decoding`() {
        val html = "<p>A&mdash;B&#x4E2D;&#25991;&nbsp;&amp;lt;tag&gt;&hellip;</p>"
        val text = ReadAlongRepositoryImpl.extractPlainTextHtml(html)
        assertEquals("A\u2014B中文 &lt;tag>\u2026", text)
    }

    @Test
    fun `safeArchivePath and safeFile block path traversal and external schemes`() {
        assertEquals("OEBPS/ch001.xhtml", safeArchivePath("OEBPS/./Text/../ch001.xhtml"))
        for (unsafe in listOf("../secret.txt", "OEBPS/../../etc/passwd", "/abs/path.html", "file:///etc/passwd", "  ")) {
            val thrown = runCatching { safeArchivePath(unsafe) }.exceptionOrNull()
            assertTrue("Expected failure for $unsafe", thrown is IllegalArgumentException)
        }

        val root = tempFolder.newFolder("sandbox-root")
        val inside = safeFile(root, "OEBPS/ch001.xhtml")
        assertTrue(inside.canonicalPath.startsWith(root.canonicalPath + File.separator))
        val escape = runCatching { safeFile(root, "../outside.xhtml") }.exceptionOrNull()
        assertTrue(escape is IllegalArgumentException)
    }

    @Test
    fun `stripDoctypeDeclarations strips internal DTD subsets and rejects malformed declarations`() {
        val withInternalDtd = """
            <?xml version="1.0" encoding="utf-8"?>
            <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd" [
              <!ENTITY nbsp "&#160;">
            ]>
            <html><body><p>Clean</p></body></html>
        """.trimIndent()
        val stripped = stripDoctypeDeclarations(withInternalDtd)
        assertFalse(stripped.contains("<!DOCTYPE", ignoreCase = true))
        assertTrue(stripped.contains("<html><body><p>Clean</p></body></html>"))

        val unterminated = runCatching { stripDoctypeDeclarations("<!DOCTYPE html [ <!ENTITY x 'y'") }.exceptionOrNull()
        assertTrue(unterminated is IllegalArgumentException)
    }

    @Test
    fun `encodeChapters decodeChapters and encodeToc decodeToc preserve full metadata round-trip`() {
        val chapters = listOf(
            ReadAlongChapter(
                id = "ch001",
                title = "Prologue",
                index = 0,
                href = "OEBPS/prologue.xhtml",
                htmlPath = "/books/1/prologue.xhtml",
                audioPath = "/books/1/audio/ch001.m4a",
                audioDurationMs = 12_000L,
                sourceChars = 500,
                wordCount = 120,
                audioByteSize = 98_765L,
                audioSha256 = "abc123",
                isReadingContent = false,
                hasAlignment = true
            ),
            ReadAlongChapter(
                id = "ch002",
                title = "Chapter One",
                index = 1,
                href = "OEBPS/ch002.xhtml",
                htmlPath = "/books/1/ch002.xhtml",
                audioPath = null,
                audioDurationMs = 0L,
                sourceChars = 2_400,
                wordCount = 520,
                isReadingContent = true,
                hasAlignment = false
            )
        )
        val decodedChapters = decodeChapters(encodeChapters(chapters))
        assertEquals(chapters, decodedChapters)

        val toc = listOf(
            ReadAlongTocEntry("toc-0", "Prologue", "OEBPS/prologue.xhtml", null, 0, 0, null),
            ReadAlongTocEntry("toc-1", "Chapter One", "OEBPS/ch002.xhtml", "sec1", 1, 1, "toc-0")
        )
        val decodedToc = decodeToc(encodeToc(toc), chapters)
        assertEquals(toc, decodedToc)
    }

    @Test
    fun `progressRatio handles completed, audio, and text-only chapters accurately`() {
        val ch0 = ReadAlongChapter(
            id = "ch001",
            title = "One",
            index = 0,
            href = "ch1.xhtml",
            htmlPath = "/tmp/ch1.xhtml",
            audioPath = "/tmp/ch1.m4a",
            audioDurationMs = 10_000L,
            sourceChars = 100,
            isReadingContent = true
        )
        val ch1 = ReadAlongChapter(
            id = "ch002",
            title = "Two",
            index = 1,
            href = "ch2.xhtml",
            htmlPath = "/tmp/ch2.xhtml",
            audioPath = null,
            audioDurationMs = 0L,
            sourceChars = 100,
            isReadingContent = true
        )
        val book = ReadAlongBook(
            id = "b1",
            title = "Book",
            author = "Author",
            epubPath = "/tmp/book.epub",
            packageRoot = "/tmp",
            coverPath = null,
            chapters = listOf(ch0, ch1),
            toc = emptyList(),
            isSynchronized = false,
            sourceFingerprint = "fp",
            createdAt = 1L,
            updatedAt = 1L
        )

        assertEquals(
            0.25f,
            progressRatio(book, ReadAlongProgress(bookId = "b1", chapterIndex = 0, audioPositionMs = 5_000L)),
            0.001f
        )
        assertEquals(
            0.75f,
            progressRatio(book, ReadAlongProgress(bookId = "b1", chapterIndex = 1, scrollProgress = 0.5f)),
            0.001f
        )
        assertEquals(
            1.0f,
            progressRatio(book, ReadAlongProgress(bookId = "b1", completed = true)),
            0.001f
        )
    }

    @Test
    fun `renderAnnotationsMarkdown and renderAnnotationsJson export book metadata, quotes, and notes`() {
        val ch = ReadAlongChapter(
            id = "ch001",
            title = "序章",
            index = 0,
            href = "OEBPS/ch001.xhtml",
            htmlPath = "/tmp/ch1.xhtml",
            audioPath = null,
            audioDurationMs = 0L,
            sourceChars = 120,
            isReadingContent = true
        )
        val book = ReadAlongBook(
            id = "b1",
            title = "夜读集",
            author = "林先生",
            epubPath = "/tmp/book.epub",
            packageRoot = "/tmp",
            coverPath = null,
            chapters = listOf(ch),
            toc = emptyList(),
            isSynchronized = false,
            sourceFingerprint = "fp",
            createdAt = 1L,
            updatedAt = 1L
        )
        val annotations = listOf(
            ReadAlongAnnotation(
                id = "a1",
                bookId = "b1",
                chapterId = "ch001",
                chapterHref = "OEBPS/ch001.xhtml",
                elementId = null,
                charStart = 0,
                charEnd = 6,
                color = ReadAlongAnnotationColor.YELLOW,
                note = "核心段落",
                quote = "星光落在书页上",
                createdAt = 1L,
                updatedAt = 1L
            )
        )

        val md = renderAnnotationsMarkdown(book, annotations)
        assertTrue(md.contains("# 夜读集 批注"))
        assertTrue(md.contains("作者：林先生"))
        assertTrue(md.contains("## 序章"))
        assertTrue(md.contains("星光落在书页上"))
        assertTrue(md.contains("核心段落"))

        val json = JSONObject(renderAnnotationsJson(book, annotations))
        assertEquals("夜读集", json.getString("title"))
        val arr = json.getJSONArray("annotations")
        assertEquals(1, arr.length())
        assertEquals("星光落在书页上", arr.getJSONObject(0).getString("quote"))
        assertEquals("核心段落", arr.getJSONObject(0).getString("note"))
    }
}
