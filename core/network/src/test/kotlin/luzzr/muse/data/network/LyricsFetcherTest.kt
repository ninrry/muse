package luzzr.muse.data.network

import luzzr.muse.domain.model.LrcLine
import luzzr.muse.domain.model.LyricsResult
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking

/**
 * Unit tests for [LyricsFetcher] cache management.
 * Network-dependent methods (fetchSync, search) are excluded —
 * only pure in-memory cache logic is tested.
 */
class LyricsFetcherTest {

    private lateinit var fetcher: LyricsFetcher

    @Before
    fun setUp() {
        fetcher = LyricsFetcher(okhttp3.OkHttpClient())
    }

    // -- Cache restore and retrieval -----------------------------

    @Test
    fun `restoreToCache stores result retrievable by getCachedResult`() {
        val result = makeLyricsResult(id = 1L, trackName = "Test")
        fetcher.restoreToCache(1L, result)

        val cached = fetcher.getCachedResult(1L)
        assertNotNull(cached)
        assertEquals("Test", cached?.trackName)
    }

    @Test
    fun `restoreToCache does not overwrite existing cache entry`() {
        val original = makeLyricsResult(id = 1L, trackName = "Original")
        val replacement = makeLyricsResult(id = 1L, trackName = "Replacement")

        fetcher.restoreToCache(1L, original)
        fetcher.restoreToCache(1L, replacement)

        val cached = fetcher.getCachedResult(1L)
        assertEquals("Original", cached?.trackName)
    }

    @Test
    fun `getCachedResult returns null for uncached song`() {
        assertNull(fetcher.getCachedResult(999L))
    }

    // -- getRawSyncedLyrics --------------------------------------

    @Test
    fun `getRawSyncedLyrics returns raw LRC text when cached`() {
        val result = makeLyricsResult(
            id = 1L,
            rawSyncedLyrics = "[00:00.00]Hello\n[00:05.00]World"
        )
        fetcher.restoreToCache(1L, result)

        val raw = fetcher.getRawSyncedLyrics(1L)
        assertEquals("[00:00.00]Hello\n[00:05.00]World", raw)
    }

    @Test
    fun `getRawSyncedLyrics returns null when not cached`() {
        assertNull(fetcher.getRawSyncedLyrics(42L))
    }

    @Test
    fun `getRawSyncedLyrics returns null when rawSyncedLyrics is null`() {
        val result = makeLyricsResult(id = 1L, rawSyncedLyrics = null)
        fetcher.restoreToCache(1L, result)

        assertNull(fetcher.getRawSyncedLyrics(1L))
    }

    // -- clearCache ----------------------------------------------

    @Test
    fun `clearCache removes all entries`() {
        fetcher.restoreToCache(1L, makeLyricsResult(id = 1L))
        fetcher.restoreToCache(2L, makeLyricsResult(id = 2L))
        fetcher.restoreToCache(3L, makeLyricsResult(id = 3L))

        fetcher.clearCache()

        assertNull(fetcher.getCachedResult(1L))
        assertNull(fetcher.getCachedResult(2L))
        assertNull(fetcher.getCachedResult(3L))
    }

    @Test
    fun `clearCache on empty cache does not throw`() {
        fetcher.clearCache()
        // No assertion — verifying no exception
    }

    // -- Multiple songs in cache ---------------------------------

    @Test
    fun `cache stores multiple songs independently`() {
        val result1 = makeLyricsResult(id = 1L, trackName = "Song One")
        val result2 = makeLyricsResult(id = 2L, trackName = "Song Two")

        fetcher.restoreToCache(1L, result1)
        fetcher.restoreToCache(2L, result2)

        assertEquals("Song One", fetcher.getCachedResult(1L)?.trackName)
        assertEquals("Song Two", fetcher.getCachedResult(2L)?.trackName)
    }

    @Test
    fun `clearCache then restore works correctly`() {
        fetcher.restoreToCache(1L, makeLyricsResult(id = 1L, trackName = "Before"))
        fetcher.clearCache()

        // After clear, restore should work (no existing entry)
        fetcher.restoreToCache(1L, makeLyricsResult(id = 1L, trackName = "After"))
        assertEquals("After", fetcher.getCachedResult(1L)?.trackName)
    }

    @Test
    fun `searchCandidates queries providers concurrently and ranks word-timed and source priority`() = runBlocking {
        val requestedUrls = CopyOnWriteArrayList<String>()
        val qqLrcBase64 = "[00:01.00]故事的小黄花".encodeUtf8().base64()
        val stubClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                requestedUrls += url
                val (code, jsonBody) = when {
                    url.startsWith("https://c.y.qq.com/soso/") ->
                        200 to
                            """{"code":0,"data":{"song":{"list":[{"songmid":"qq1",""" +
                            """"songname":"晴天","albumname":"叶惠美","singer":[{"name":"周杰伦"}]}]}}}"""
                    url.startsWith("https://c.y.qq.com/lyric/") ->
                        200 to
                            """{"code":0,"lyric":"$qqLrcBase64"}"""
                    url.startsWith("https://lrclib.net/api/search") ->
                        200 to
                            """[{"id":9,"name":"晴天","artistName":"周杰伦","albumName":"叶惠美",""" +
                            """"duration":269.0,"syncedLyrics":"[00:01.00]故事的小黄花"}]"""
                    url.startsWith("https://lrclib.net/api/get") ->
                        200 to
                            """{"id":10,"name":"晴天","artistName":"周杰伦","albumName":"叶惠美",""" +
                            """"duration":269.0,"plainLyrics":"故事的小黄花"}"""
                    else -> 404 to "{}"
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Not Found")
                    .body(jsonBody.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()
        val concurrentFetcher = LyricsFetcher(stubClient)

        val candidates = concurrentFetcher.searchCandidates(
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            maxResults = 10
        )

        assertTrue(requestedUrls.any { it.contains("c.y.qq.com") })
        assertTrue(requestedUrls.any { it.contains("lrclib.net/api/search") })
        assertTrue(requestedUrls.any { it.contains("lrclib.net/api/get") })
        assertEquals(listOf("qq", "lrclib", "lrclib"), candidates.map { it.source })
        assertTrue(candidates[0].syncedLines.isNotEmpty())
        assertTrue(candidates[1].syncedLines.isNotEmpty())
        assertTrue(candidates[2].syncedLines.isEmpty())
    }

    // -- Helpers -------------------------------------------------

    private fun makeLyricsResult(
        id: Long? = null,
        trackName: String = "Test Track",
        artistName: String = "Test Artist",
        rawSyncedLyrics: String? = "[00:00.00]Test"
    ) = LyricsResult(
        id = id,
        trackName = trackName,
        artistName = artistName,
        albumName = null,
        duration = 180.0,
        syncedLines = listOf(LrcLine(0L, "Test")),
        plainText = "Test",
        rawSyncedLyrics = rawSyncedLyrics
    )
}
