package luzzr.muse.data.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class HttpEngineTest {

    @Test
    fun `safeCall never swallows coroutine cancellation`() {
        assertThrows(CancellationException::class.java) {
            runBlocking {
                safeCall<Unit>("test", "cancel") {
                    throw CancellationException("cancelled")
                }
            }
        }
    }

    @Test
    fun `cancelling safeGet aborts stalling call promptly and propagates cancellation`() = runBlocking {
        val server = ServerSocket(0)
        val sockets = mutableListOf<Socket>()
        val acceptor = thread(isDaemon = true) {
            runCatching {
                val clientSocket = server.accept()
                sockets += clientSocket
                clientSocket.getInputStream().read()
            }
        }
        try {
            val client = OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
            var caughtCancellation: CancellationException? = null
            val job = launch(Dispatchers.IO) {
                try {
                    client.safeGet("HttpEngineTest", "http://127.0.0.1:${server.localPort}/stall")
                } catch (e: CancellationException) {
                    caughtCancellation = e
                    throw e
                }
            }
            delay(150)
            val cancelStartMs = System.currentTimeMillis()
            job.cancelAndJoin()
            val cancelElapsedMs = System.currentTimeMillis() - cancelStartMs

            assertTrue("Expected fast cancellation < 1500ms, was ${cancelElapsedMs}ms", cancelElapsedMs < 1500L)
            assertTrue(caughtCancellation != null)
        } finally {
            sockets.forEach { runCatching { it.close() } }
            runCatching { server.close() }
            acceptor.join(500)
        }
    }

    @Test
    fun `safeGet returns null when response body exceeds 4MB cap`() = runBlocking {
        val oversized = ByteArray(4 * 1024 * 1024 + 1024) { 'a'.code.toByte() }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(oversized.toResponseBody("text/plain; charset=utf-8".toMediaType()))
                    .build()
            }
            .build()

        val result = client.safeGet("HttpEngineTest", "https://example.invalid/huge")
        assertNull(result)
    }
}
