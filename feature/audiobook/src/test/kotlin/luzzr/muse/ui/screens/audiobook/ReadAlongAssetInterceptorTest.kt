package luzzr.muse.ui.screens.audiobook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReadAlongAssetInterceptorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `allows xhtml asset inside package root with CSP and nosniff headers`() {
        val root = tempFolder.newFolder("book-root")
        val chapter = File(root, "epub-content/OEBPS/第1章.xhtml").apply {
            parentFile?.mkdirs()
            writeText("<html/>")
        }
        val interceptor = ReadAlongAssetInterceptor(root)

        val url = ReadAlongAssetInterceptor.chapterUrl(root, chapter)
        assertNotNull(url)
        assertTrue(url!!.startsWith("${ReadAlongAssetInterceptor.VIRTUAL_ORIGIN}/epub-content/OEBPS/"))

        val encodedRelative = url.removePrefix(ReadAlongAssetInterceptor.VIRTUAL_ORIGIN)
        val resolution = interceptor.resolveSafeAsset("https", ReadAlongAssetInterceptor.VIRTUAL_HOST, encodedRelative)

        assertTrue(resolution is ReadAlongAssetInterceptor.AssetResolution.Allowed)
        val allowed = resolution as ReadAlongAssetInterceptor.AssetResolution.Allowed
        assertEquals(chapter.canonicalFile, allowed.file)
        assertEquals("application/xhtml+xml", allowed.mimeType)
        assertEquals(ReadAlongAssetInterceptor.HTML_CSP, allowed.headers[ReadAlongAssetInterceptor.HEADER_CSP])
        assertEquals(ReadAlongAssetInterceptor.VALUE_NOSNIFF, allowed.headers[ReadAlongAssetInterceptor.HEADER_NOSNIFF])
    }

    @Test
    fun `blocks external hosts and insecure schemes`() {
        val root = tempFolder.newFolder("book-root")
        val interceptor = ReadAlongAssetInterceptor(root)

        assertTrue(
            interceptor.resolveSafeAsset("https", "evil.example", "/index.html")
                is ReadAlongAssetInterceptor.AssetResolution.Forbidden
        )
        assertTrue(
            interceptor.resolveSafeAsset("http", ReadAlongAssetInterceptor.VIRTUAL_HOST, "/index.html")
                is ReadAlongAssetInterceptor.AssetResolution.Forbidden
        )
        assertTrue(
            interceptor.resolveSafeAsset("file", "", "/etc/passwd")
                is ReadAlongAssetInterceptor.AssetResolution.Forbidden
        )
    }

    @Test
    fun `blocks path traversal attempts including percent-encoded slashes`() {
        val root = tempFolder.newFolder("book-root")
        tempFolder.newFile("secret.txt").writeText("secret")
        val interceptor = ReadAlongAssetInterceptor(root)

        assertTrue(
            interceptor.resolveSafeAsset("https", ReadAlongAssetInterceptor.VIRTUAL_HOST, "/../secret.txt")
                is ReadAlongAssetInterceptor.AssetResolution.Forbidden
        )
        assertTrue(
            interceptor.resolveSafeAsset("https", ReadAlongAssetInterceptor.VIRTUAL_HOST, "/%2e%2e/secret.txt")
                is ReadAlongAssetInterceptor.AssetResolution.Forbidden
        )
        assertTrue(
            interceptor.resolveSafeAsset("https", ReadAlongAssetInterceptor.VIRTUAL_HOST, "/epub/%2e%2e%5csecret.txt")
                is ReadAlongAssetInterceptor.AssetResolution.Forbidden
        )
        assertNull(ReadAlongAssetInterceptor.chapterUrl(root, File(root.parentFile, "secret.txt")))
    }

    @Test
    fun `returns NotFound for missing in-scope assets and keeps CSS without HTML CSP`() {
        val root = tempFolder.newFolder("book-root")
        val css = File(root, "epub-content/styles/main.css").apply {
            parentFile?.mkdirs()
            writeText("body { color: black; }")
        }
        val interceptor = ReadAlongAssetInterceptor(root)

        val missing = interceptor.resolveSafeAsset(
            "https",
            ReadAlongAssetInterceptor.VIRTUAL_HOST,
            "/epub-content/missing.png"
        )
        assertTrue(missing is ReadAlongAssetInterceptor.AssetResolution.NotFound)

        val cssRes = interceptor.resolveSafeAsset(
            "https",
            ReadAlongAssetInterceptor.VIRTUAL_HOST,
            "/epub-content/styles/main.css"
        ) as ReadAlongAssetInterceptor.AssetResolution.Allowed
        assertEquals(css.canonicalFile, cssRes.file)
        assertEquals("text/css", cssRes.mimeType)
        assertNull(cssRes.headers[ReadAlongAssetInterceptor.HEADER_CSP])
        assertEquals(ReadAlongAssetInterceptor.VALUE_NOSNIFF, cssRes.headers[ReadAlongAssetInterceptor.HEADER_NOSNIFF])
    }
}
