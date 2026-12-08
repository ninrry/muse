package luzzr.muse.data.network

import luzzr.muse.core.log.MuseLog
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024
private const val BODY_READ_BUFFER_BYTES = 8 * 1024

data class HttpResponse(
    val code: Int,
    val body: String,
    val isSuccessful: Boolean
)

fun OkHttpClient.Builder.defaultMuseConfig(): OkHttpClient.Builder {
    return this
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .connectionPool(okhttp3.ConnectionPool(5, 5, TimeUnit.MINUTES))
        .addInterceptor { chain ->
            val request = chain.request()
            if (request.header("User-Agent").isNullOrBlank()) {
                chain.proceed(request.newBuilder().header("User-Agent", MOBILE_USER_AGENT).build())
            } else {
                chain.proceed(request)
            }
        }
}

suspend fun OkHttpClient.safeGet(tag: String, url: String, headers: Map<String, String> = emptyMap()): HttpResponse? {
    return safeCall(tag, "GET $url") {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        awaitResponse(builder.build())
    }
}

suspend fun OkHttpClient.safePost(
    tag: String,
    url: String,
    body: String,
    contentType: String = "application/x-www-form-urlencoded",
    headers: Map<String, String> = emptyMap()
): HttpResponse? {
    return safeCall(tag, "POST $url") {
        val mediaType = contentType.toMediaType()
        val builder = Request.Builder()
            .url(url)
            .post(body.toRequestBody(mediaType))
        headers.forEach { (k, v) -> builder.header(k, v) }
        awaitResponse(builder.build())
    }
}

suspend fun OkHttpClient.safeGetWithReferer(
    tag: String,
    url: String,
    referer: String,
    userAgent: String = MOBILE_USER_AGENT
): HttpResponse? {
    return safeCall(tag, "GET $url") {
        val request = Request.Builder()
            .url(url)
            .header("Referer", referer)
            .header("User-Agent", userAgent)
            .build()
        awaitResponse(request)
    }
}

private suspend fun OkHttpClient.awaitResponse(request: Request): HttpResponse = suspendCancellableCoroutine { continuation ->
    val call = newCall(request)
    continuation.invokeOnCancellation {
        runCatching { call.cancel() }
    }
    call.enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isCancelled && continuation.isActive) {
                    continuation.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    try {
                        val body = readBoundedBody(res)
                        if (continuation.isActive) {
                            continuation.resume(
                                HttpResponse(
                                    code = res.code,
                                    body = body,
                                    isSuccessful = res.isSuccessful
                                )
                            )
                        }
                    } catch (e: IOException) {
                        if (!continuation.isCancelled && continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }
                }
            }
        }
    )
}

private fun readBoundedBody(response: Response): String {
    val body = response.body ?: return ""
    val contentLength = body.contentLength()
    if (contentLength > MAX_RESPONSE_BYTES) {
        throw IOException("Response body exceeded $MAX_RESPONSE_BYTES bytes")
    }
    val source = body.source()
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(BODY_READ_BUFFER_BYTES)
    var total = 0
    while (true) {
        val count = source.read(buffer)
        if (count < 0) break
        total += count
        if (total > MAX_RESPONSE_BYTES) {
            throw IOException("Response body exceeded $MAX_RESPONSE_BYTES bytes")
        }
        output.write(buffer, 0, count)
    }
    val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
    return String(output.toByteArray(), charset)
}

suspend fun <T> safeCall(tag: String, operation: String, block: suspend () -> T): T? {
    return try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: SocketTimeoutException) {
        MuseLog.e(tag, "$operation: timeout", e)
        null
    } catch (e: UnknownHostException) {
        MuseLog.e(tag, "$operation: host unreachable", e)
        null
    } catch (e: IOException) {
        MuseLog.e(tag, "$operation: IO error", e)
        null
    } catch (e: Exception) {
        MuseLog.e(tag, "$operation: unexpected error", e)
        null
    }
}

internal const val MOBILE_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

internal const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
