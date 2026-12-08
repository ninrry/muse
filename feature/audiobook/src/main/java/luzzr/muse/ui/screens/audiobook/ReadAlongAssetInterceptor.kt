package luzzr.muse.ui.screens.audiobook

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * [ATT-08] Serves EPUB package assets to the reader WebView from a virtual HTTPS origin
 * instead of `file://`, enforcing package-root confinement and strict CSP headers.
 */
class ReadAlongAssetInterceptor(packageRoot: File) {

    private val rootCanonical: File = packageRoot.canonicalFile

    sealed interface AssetResolution {
        data class Allowed(
            val file: File,
            val mimeType: String,
            val headers: Map<String, String>
        ) : AssetResolution

        data class Forbidden(val reason: String) : AssetResolution

        data class NotFound(val reason: String) : AssetResolution
    }

    fun intercept(url: Uri?): WebResourceResponse {
        return when (val resolution = resolveSafeAsset(url?.scheme, url?.host, url?.encodedPath)) {
            is AssetResolution.Allowed -> WebResourceResponse(
                resolution.mimeType,
                if (isTextMime(resolution.mimeType)) "utf-8" else null,
                200,
                "OK",
                resolution.headers,
                FileInputStream(resolution.file)
            )
            is AssetResolution.Forbidden -> WebResourceResponse(
                "text/plain",
                "utf-8",
                403,
                "Forbidden",
                mapOf(HEADER_NOSNIFF to VALUE_NOSNIFF),
                ByteArrayInputStream(ByteArray(0))
            )
            is AssetResolution.NotFound -> WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "Not Found",
                mapOf(HEADER_NOSNIFF to VALUE_NOSNIFF),
                ByteArrayInputStream(ByteArray(0))
            )
        }
    }

    internal fun resolveSafeAsset(scheme: String?, host: String?, rawEncodedPath: String?): AssetResolution {
        if (!scheme.equals("https", ignoreCase = true) ||
            !host.equals(VIRTUAL_HOST, ignoreCase = true)
        ) {
            return AssetResolution.Forbidden("Untrusted origin")
        }

        val trimmed = rawEncodedPath?.trimStart('/')
        if (trimmed.isNullOrBlank()) {
            return AssetResolution.Forbidden("Empty asset path")
        }

        val rawSegments = trimmed.split('/')
        val decodedSegments = ArrayList<String>(rawSegments.size)
        for (segment in rawSegments) {
            if (segment.isEmpty()) {
                return AssetResolution.Forbidden("Invalid empty path segment")
            }
            val decoded = decodePercentSegment(segment)
                ?: return AssetResolution.Forbidden("Invalid percent encoding")
            if (isUnsafeSegment(decoded)) {
                return AssetResolution.Forbidden("Unsafe path segment")
            }
            decodedSegments += decoded
        }

        val target = File(rootCanonical, decodedSegments.joinToString(File.separator)).canonicalFile
        val rootPrefix = rootCanonical.path.let { path ->
            if (path.endsWith(File.separator)) path else path + File.separator
        }
        if (!target.path.startsWith(rootPrefix)) {
            return AssetResolution.Forbidden("Path escapes package root")
        }
        if (!target.isFile || !target.canRead()) {
            return AssetResolution.NotFound("Asset not found")
        }

        val mimeType = inferMimeType(target.extension.lowercase(Locale.ROOT))
        val headers = buildMap {
            put(HEADER_NOSNIFF, VALUE_NOSNIFF)
            if (mimeType == "text/html" || mimeType == "application/xhtml+xml") {
                put(HEADER_CSP, HTML_CSP)
            }
        }
        return AssetResolution.Allowed(file = target, mimeType = mimeType, headers = headers)
    }

    private fun isTextMime(mimeType: String): Boolean = mimeType.startsWith("text/") ||
        mimeType == "application/xhtml+xml" ||
        mimeType == "image/svg+xml"

    private fun inferMimeType(ext: String): String = when (ext) {
        "xhtml" -> "application/xhtml+xml"
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "gif" -> "image/gif"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        else -> "application/octet-stream"
    }

    private fun decodePercentSegment(segment: String): String? {
        val out = ByteArrayOutputStream(segment.length)
        var i = 0
        while (i < segment.length) {
            val ch = segment[i]
            if (ch == '%') {
                if (i + 2 >= segment.length) return null
                val hi = Character.digit(segment[i + 1], 16)
                val lo = Character.digit(segment[i + 2], 16)
                if (hi < 0 || lo < 0) return null
                out.write((hi shl 4) or lo)
                i += 3
            } else {
                val bytes = ch.toString().toByteArray(StandardCharsets.UTF_8)
                out.write(bytes)
                i++
            }
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    private fun isUnsafeSegment(decoded: String): Boolean {
        val isEmptyOrTraversal = decoded.isEmpty() || decoded == "." || decoded == ".."
        val hasForbiddenChar = decoded.contains('/') || decoded.contains('\\') || decoded.indexOf('\u0000') >= 0
        return isEmptyOrTraversal || hasForbiddenChar
    }

    companion object {
        const val VIRTUAL_HOST = "muse-reader.local"
        const val VIRTUAL_ORIGIN = "https://$VIRTUAL_HOST"
        const val HEADER_CSP = "Content-Security-Policy"
        const val HEADER_NOSNIFF = "X-Content-Type-Options"
        const val VALUE_NOSNIFF = "nosniff"
        const val HTML_CSP =
            "default-src 'self'; script-src 'none'; style-src 'self' 'unsafe-inline'; " +
                "img-src 'self' data:; font-src 'self' data:; object-src 'none'; frame-ancestors 'none'"

        fun chapterUrl(packageRoot: File, htmlFile: File): String? {
            val rootCanonical = packageRoot.canonicalFile
            val targetCanonical = htmlFile.canonicalFile
            val rootPrefix = rootCanonical.path.let { path ->
                if (path.endsWith(File.separator)) path else path + File.separator
            }
            if (!targetCanonical.path.startsWith(rootPrefix) || !targetCanonical.isFile) {
                return null
            }
            val relative = targetCanonical.relativeTo(rootCanonical).invariantSeparatorsPath
            if (relative.isBlank()) return null
            val encodedPath = relative.split('/').joinToString("/") { encodePathSegment(it) }
            return "$VIRTUAL_ORIGIN/$encodedPath"
        }

        private fun encodePathSegment(segment: String): String {
            val bytes = segment.toByteArray(StandardCharsets.UTF_8)
            val sb = StringBuilder(bytes.size)
            for (b in bytes) {
                val code = b.toInt() and 0xFF
                val isUnreserved = (code in 'a'.code..'z'.code) ||
                    (code in 'A'.code..'Z'.code) ||
                    (code in '0'.code..'9'.code) ||
                    code == '.'.code ||
                    code == '-'.code ||
                    code == '_'.code ||
                    code == '~'.code
                if (isUnreserved) {
                    sb.append(code.toChar())
                } else {
                    sb.append('%')
                    sb.append(HEX_CHARS[(code ushr 4) and 0x0F])
                    sb.append(HEX_CHARS[code and 0x0F])
                }
            }
            return sb.toString()
        }

        private const val HEX_CHARS = "0123456789ABCDEF"
    }
}
