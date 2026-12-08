package luzzr.muse.data.tag

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import luzzr.muse.core.log.MuseLog
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Locale

internal object OggOpusMetadataParser {

    fun calculateOggCrc(data: ByteArray, start: Int, length: Int): Int {
        var crc = 0
        for (i in 0 until length) {
            val byte = data[start + i].toInt() and 0xFF
            crc = crc xor (byte shl 24)
            repeat(8) {
                crc = if ((crc and 0x80000000.toInt()) != 0) {
                    (crc shl 1) xor 0x04C11DB7
                } else {
                    crc shl 1
                }
            }
        }
        return crc
    }

    class OggPage(
        val headerType: Byte,
        val granulePos: Long,
        val serialNumber: Int,
        val sequenceNumber: Int,
        val segments: ByteArray,
        val payload: ByteArray
    ) {
        fun endsPacket(): Boolean {
            if (segments.isEmpty()) return true
            return (segments.last().toInt() and 0xFF) < 255
        }

        fun toByteArray(): ByteArray {
            val headerSize = 27 + segments.size
            val pageSize = headerSize + payload.size
            val result = ByteArray(pageSize)

            result[0] = 'O'.code.toByte()
            result[1] = 'g'.code.toByte()
            result[2] = 'g'.code.toByte()
            result[3] = 'S'.code.toByte()
            result[4] = 0 // version
            result[5] = headerType

            for (i in 0..7) {
                result[6 + i] = ((granulePos ushr (i * 8)) and 0xFF).toByte()
            }

            result[14] = (serialNumber and 0xFF).toByte()
            result[15] = ((serialNumber ushr 8) and 0xFF).toByte()
            result[16] = ((serialNumber ushr 16) and 0xFF).toByte()
            result[17] = ((serialNumber ushr 24) and 0xFF).toByte()

            result[18] = (sequenceNumber and 0xFF).toByte()
            result[19] = ((sequenceNumber ushr 8) and 0xFF).toByte()
            result[20] = ((sequenceNumber ushr 16) and 0xFF).toByte()
            result[21] = ((sequenceNumber ushr 24) and 0xFF).toByte()

            result[22] = 0
            result[23] = 0
            result[24] = 0
            result[25] = 0

            result[26] = segments.size.toByte()
            System.arraycopy(segments, 0, result, 27, segments.size)
            System.arraycopy(payload, 0, result, headerSize, payload.size)

            val crc = calculateOggCrc(result, 0, result.size)
            result[22] = (crc and 0xFF).toByte()
            result[23] = ((crc ushr 8) and 0xFF).toByte()
            result[24] = ((crc ushr 16) and 0xFF).toByte()
            result[25] = ((crc ushr 24) and 0xFF).toByte()

            return result
        }
    }

    fun readPage(input: InputStream): OggPage? {
        val header = ByteArray(27)
        if (readBytesFully(input, header, 0, 27) < 27) return null
        if (header[0] != 'O'.code.toByte() || header[1] != 'g'.code.toByte() ||
            header[2] != 'g'.code.toByte() || header[3] != 'S'.code.toByte()
        ) {
            return null
        }

        val headerType = header[5]

        var granulePos = 0L
        for (i in 0..7) {
            granulePos = granulePos or ((header[6 + i].toLong() and 0xFF) shl (i * 8))
        }

        val serialNumber = (header[14].toInt() and 0xFF) or
            ((header[15].toInt() and 0xFF) shl 8) or
            ((header[16].toInt() and 0xFF) shl 16) or
            ((header[17].toInt() and 0xFF) shl 24)

        val sequenceNumber = (header[18].toInt() and 0xFF) or
            ((header[19].toInt() and 0xFF) shl 8) or
            ((header[20].toInt() and 0xFF) shl 16) or
            ((header[21].toInt() and 0xFF) shl 24)

        val pageSegmentsCount = header[26].toInt() and 0xFF
        val segments = ByteArray(pageSegmentsCount)
        if (pageSegmentsCount > 0 && readBytesFully(input, segments, 0, pageSegmentsCount) < pageSegmentsCount) {
            return null
        }

        var payloadSize = 0
        for (b in segments) {
            payloadSize += b.toInt() and 0xFF
        }

        val payload = ByteArray(payloadSize)
        if (payloadSize > 0 && readBytesFully(input, payload, 0, payloadSize) < payloadSize) {
            return null
        }

        return OggPage(headerType, granulePos, serialNumber, sequenceNumber, segments, payload)
    }

    class OpusTags(
        var vendor: String,
        val entries: MutableList<Pair<String, String>> = mutableListOf()
    ) {
        constructor(vendor: String, comments: LinkedHashMap<String, String>) : this(
            vendor = vendor,
            entries = comments.entries.map { (k, v) -> k.uppercase(Locale.ROOT) to v }.toMutableList()
        )

        fun get(key: String): String? {
            val upper = key.uppercase(Locale.ROOT)
            return entries.firstOrNull { it.first.equals(upper, ignoreCase = true) }?.second
        }

        fun getAll(key: String): List<String> {
            val upper = key.uppercase(Locale.ROOT)
            return entries.filter { it.first.equals(upper, ignoreCase = true) }.map { it.second }
        }

        fun set(key: String, value: String?) {
            val upper = key.uppercase(Locale.ROOT)
            val firstIdx = entries.indexOfFirst { it.first.equals(upper, ignoreCase = true) }
            entries.removeAll { it.first.equals(upper, ignoreCase = true) }
            if (!value.isNullOrBlank()) {
                val targetIdx = if (firstIdx >= 0) firstIdx.coerceAtMost(entries.size) else entries.size
                entries.add(targetIdx, upper to value)
            }
        }

        companion object {
            fun parse(payload: ByteArray): OpusTags? {
                if (payload.size < 8) return null
                val prefix = String(payload, 0, 8, Charsets.US_ASCII)
                if (prefix != "OpusTags") return null

                var offset = 8
                if (offset + 4 > payload.size) return null
                val vendorLen = readInt32LE(payload, offset)
                offset += 4
                if (vendorLen < 0 || vendorLen > payload.size - offset) return null
                val vendor = String(payload, offset, vendorLen, Charsets.UTF_8)
                offset += vendorLen

                if (offset + 4 > payload.size) return null
                val commentCount = readInt32LE(payload, offset)
                offset += 4
                if (commentCount < 0 || commentCount > (payload.size - offset) / 4) return null

                val entries = mutableListOf<Pair<String, String>>()
                for (i in 0 until commentCount) {
                    if (offset + 4 > payload.size) break
                    val commentLen = readInt32LE(payload, offset)
                    offset += 4
                    if (commentLen < 0 || commentLen > payload.size - offset) break
                    val commentStr = String(payload, offset, commentLen, Charsets.UTF_8)
                    offset += commentLen

                    val equalsIndex = commentStr.indexOf('=')
                    if (equalsIndex > 0) {
                        val key = commentStr.substring(0, equalsIndex).uppercase(Locale.ROOT)
                        val value = commentStr.substring(equalsIndex + 1)
                        entries.add(key to value)
                    }
                }

                return OpusTags(vendor, entries)
            }

            private fun readInt32LE(data: ByteArray, offset: Int): Int {
                return (data[offset].toInt() and 0xFF) or
                    ((data[offset + 1].toInt() and 0xFF) shl 8) or
                    ((data[offset + 2].toInt() and 0xFF) shl 16) or
                    ((data[offset + 3].toInt() and 0xFF) shl 24)
            }
        }

        fun toByteArray(): ByteArray {
            val out = ByteArrayOutputStream()
            out.write("OpusTags".toByteArray(Charsets.US_ASCII))

            val vendorBytes = vendor.toByteArray(Charsets.UTF_8)
            writeInt32LE(out, vendorBytes.size)
            out.write(vendorBytes)

            writeInt32LE(out, entries.size)
            for ((k, v) in entries) {
                val commentBytes = "$k=$v".toByteArray(Charsets.UTF_8)
                writeInt32LE(out, commentBytes.size)
                out.write(commentBytes)
            }

            return out.toByteArray()
        }

        private fun writeInt32LE(out: ByteArrayOutputStream, value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
            out.write((value ushr 16) and 0xFF)
            out.write((value ushr 24) and 0xFF)
        }
    }

    fun isOggOpusFile(file: File): Boolean {
        if (!file.exists() || file.length() < 35) return false
        return try {
            FileInputStream(file).use { input ->
                val page0 = readPage(input) ?: return false
                isOpusHeadPage(page0)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun readMetadata(file: File): TagEditor.FileMetadata? {
        if (!file.exists() || !file.canRead()) return null
        return try {
            FileInputStream(file).use { input ->
                val buffered = BufferedInputStream(input)
                val page0 = readPage(buffered) ?: return null
                if (!isOpusHeadPage(page0)) return null
                val commentPacket = readCommentPacket(buffered) ?: return null
                val opusTags = OpusTags.parse(commentPacket) ?: return null

                TagEditor.FileMetadata(
                    title = opusTags.get("TITLE")?.ifBlank { null },
                    artist = opusTags.get("ARTIST")?.ifBlank { null },
                    album = opusTags.get("ALBUM")?.ifBlank { null },
                    year = (opusTags.get("DATE") ?: opusTags.get("YEAR"))?.trim()?.take(4)?.toIntOrNull(),
                    genre = opusTags.get("GENRE")?.ifBlank { null },
                    albumArtist = opusTags.get("ALBUMARTIST")?.ifBlank { null },
                    trackNumber = (opusTags.get("TRACKNUMBER") ?: opusTags.get("TRACK"))
                        ?.trim()?.substringBefore('/')?.toIntOrNull()
                )
            }
        } catch (e: Exception) {
            MuseLog.w("OggOpusMetadataParser", "Failed to read Ogg Opus metadata from ${file.name}", e)
            null
        }
    }

    fun readLyrics(file: File): String? {
        if (!file.exists() || !file.canRead()) return null
        return try {
            FileInputStream(file).use { input ->
                val buffered = BufferedInputStream(input)
                val page0 = readPage(buffered) ?: return null
                if (!isOpusHeadPage(page0)) return null
                val commentPacket = readCommentPacket(buffered) ?: return null
                val opusTags = OpusTags.parse(commentPacket) ?: return null
                opusTags.get("LYRICS") ?: opusTags.get("UNSYNCEDLYRICS")
            }
        } catch (e: Exception) {
            MuseLog.w("OggOpusMetadataParser", "Failed to read Ogg Opus lyrics from ${file.name}", e)
            null
        }
    }

    fun readArtwork(file: File): ByteArray? {
        if (!file.exists() || !file.canRead()) return null
        return try {
            FileInputStream(file).use { input ->
                val buffered = BufferedInputStream(input)
                val page0 = readPage(buffered) ?: return null
                if (!isOpusHeadPage(page0)) return null
                val commentPacket = readCommentPacket(buffered) ?: return null
                val opusTags = OpusTags.parse(commentPacket) ?: return null
                val base64Str = opusTags.get("METADATA_BLOCK_PICTURE") ?: return null
                val blockBytes = decodeBase64Safe(base64Str) ?: return null
                parseFlacPictureBlock(blockBytes)
            }
        } catch (e: Exception) {
            MuseLog.w("OggOpusMetadataParser", "Failed to read Ogg Opus artwork from ${file.name}", e)
            null
        }
    }

    private fun parseFlacPictureBlock(blockBytes: ByteArray): ByteArray? {
        var offset = 0
        if (offset + 4 > blockBytes.size) return null
        offset += 4 // picture type

        if (offset + 4 > blockBytes.size) return null
        val mimeLen = readInt32BE(blockBytes, offset)
        offset += 4
        if (mimeLen < 0 || mimeLen > blockBytes.size - offset) return null
        offset += mimeLen

        if (offset + 4 > blockBytes.size) return null
        val descLen = readInt32BE(blockBytes, offset)
        offset += 4
        if (descLen < 0 || descLen > blockBytes.size - offset) return null
        offset += descLen

        if (offset + 20 > blockBytes.size) return null
        offset += 16 // width, height, depth, indexed colors
        val picLen = readInt32BE(blockBytes, offset)
        offset += 4

        if (picLen <= 0 || picLen > blockBytes.size - offset) return null
        val picBytes = ByteArray(picLen)
        System.arraycopy(blockBytes, offset, picBytes, 0, picLen)
        return picBytes
    }

    fun writeMetadata(
        sourceFile: File,
        targetFile: File,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        year: Int? = null,
        genre: String? = null,
        albumArtist: String? = null,
        trackNumber: Int? = null,
        lyrics: String? = null
    ): Boolean {
        return rewriteOpusStream(sourceFile, targetFile) { opusTags ->
            title?.let { opusTags.set("TITLE", it) }
            artist?.let { opusTags.set("ARTIST", it) }
            album?.let { opusTags.set("ALBUM", it) }
            year?.let { opusTags.set("DATE", it.toString()) }
            genre?.let { opusTags.set("GENRE", it) }
            albumArtist?.let { opusTags.set("ALBUMARTIST", it) }
            trackNumber?.let { opusTags.set("TRACKNUMBER", it.toString()) }
            lyrics?.let {
                if (it.isBlank()) {
                    opusTags.set("LYRICS", null)
                    opusTags.set("UNSYNCEDLYRICS", null)
                } else {
                    opusTags.set("LYRICS", it)
                }
            }
        }
    }

    fun writeLyrics(sourceFile: File, targetFile: File, lyrics: String): Boolean {
        return writeMetadata(sourceFile, targetFile, lyrics = lyrics)
    }

    fun writeArtwork(sourceFile: File, targetFile: File, artworkBytes: ByteArray?, mimeType: String?): Boolean {
        return rewriteOpusStream(sourceFile, targetFile) { opusTags ->
            if (artworkBytes == null || artworkBytes.isEmpty()) {
                opusTags.set("METADATA_BLOCK_PICTURE", null)
                opusTags.set("COVERART", null)
                opusTags.set("COVERARTMIME", null)
            } else {
                val processedArtworkBytes = compressImageIfNeeded(artworkBytes)
                val resolvedMime = detectMimeTypeFromBytes(
                    processedArtworkBytes,
                    mimeType?.takeIf { it.isNotBlank() } ?: "image/jpeg"
                )
                val blockBytes = makeMetadataBlockPicture(processedArtworkBytes, resolvedMime)
                val base64Str = Base64.getEncoder().encodeToString(blockBytes)
                opusTags.set("METADATA_BLOCK_PICTURE", base64Str)
                opusTags.set("COVERART", null)
                opusTags.set("COVERARTMIME", null)
            }
        }
    }

    private fun rewriteOpusStream(sourceFile: File, targetFile: File, mutateTags: (OpusTags) -> Unit): Boolean {
        if (!sourceFile.exists() || !sourceFile.canRead()) return false
        val parent = targetFile.parentFile ?: return false
        val tempFile = File(parent, ".${targetFile.name}.${System.nanoTime()}.ogg-opus.tmp")
        return try {
            FileInputStream(sourceFile).use { rawInput ->
                val input = BufferedInputStream(rawInput, IO_BUFFER_SIZE)
                val page0 = readPage(input) ?: return false
                if (!isOpusHeadPage(page0)) return false

                val commentPacket = readCommentPacket(input) ?: return false
                val opusTags = OpusTags.parse(commentPacket) ?: return false
                mutateTags(opusTags)

                val newTagsPayload = opusTags.toByteArray()
                val newTagPages = paginatePacket(
                    payload = newTagsPayload,
                    serialNumber = page0.serialNumber,
                    startSequenceNumber = page0.sequenceNumber + 1
                )

                BufferedOutputStream(FileOutputStream(tempFile), IO_BUFFER_SIZE).use { output ->
                    output.write(page0.toByteArray())
                    newTagPages.forEach { page -> output.write(page.toByteArray()) }

                    val nextSequence = page0.sequenceNumber + 1 + newTagPages.size
                    copyRemainingAudioPages(input, output, page0.serialNumber, nextSequence)
                    output.flush()
                }
            }

            if (tempFile.length() <= 0L) {
                tempFile.delete()
                return false
            }
            moveIntoPlace(tempFile, targetFile)
        } catch (e: Exception) {
            MuseLog.e("OggOpusMetadataParser", "Failed to rewrite Ogg Opus file", e)
            tempFile.delete()
            false
        }
    }

    private fun isOpusHeadPage(page: OggPage): Boolean {
        return page.payload.size >= 8 && String(page.payload, 0, 8, Charsets.US_ASCII) == "OpusHead"
    }

    private fun readCommentPacket(input: BufferedInputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var first = true
        while (true) {
            val page = readPage(input) ?: return null
            if (first) {
                if (page.payload.size < 8 || String(page.payload, 0, 8, Charsets.US_ASCII) != "OpusTags") {
                    return null
                }
                first = false
            } else if ((page.headerType.toInt() and 0x01) == 0) {
                return null
            }
            out.write(page.payload)
            if (out.size() > MAX_OPUS_TAGS_BYTES) return null
            if (page.endsPacket()) break
        }
        return out.toByteArray()
    }

    internal fun paginatePacket(payload: ByteArray, serialNumber: Int, startSequenceNumber: Int): List<OggPage> {
        val pages = mutableListOf<OggPage>()
        var offset = 0
        var seq = startSequenceNumber
        var isContinuation = false

        val lacingValues = mutableListOf<Int>()
        var remaining = payload.size
        while (remaining >= 255) {
            lacingValues.add(255)
            remaining -= 255
        }
        lacingValues.add(remaining) // < 255 terminates the packet (0 when multiple of 255)

        var segmentCursor = 0
        while (segmentCursor < lacingValues.size) {
            val pageSegCount = minOf(255, lacingValues.size - segmentCursor)
            val segments = ByteArray(pageSegCount)
            var chunkBytes = 0
            for (i in 0 until pageSegCount) {
                val lacing = lacingValues[segmentCursor + i]
                segments[i] = lacing.toByte()
                chunkBytes += lacing
            }
            val chunk = ByteArray(chunkBytes)
            if (chunkBytes > 0) {
                System.arraycopy(payload, offset, chunk, 0, chunkBytes)
            }
            offset += chunkBytes
            segmentCursor += pageSegCount
            val finishesOnThisPage = segmentCursor == lacingValues.size
            pages.add(
                OggPage(
                    headerType = if (isContinuation) 0x01.toByte() else 0x00.toByte(),
                    granulePos = if (finishesOnThisPage) 0L else -1L,
                    serialNumber = serialNumber,
                    sequenceNumber = seq++,
                    segments = segments,
                    payload = chunk
                )
            )
            isContinuation = true
        }
        return pages
    }

    private fun copyRemainingAudioPages(
        input: BufferedInputStream,
        output: BufferedOutputStream,
        expectedSerial: Int,
        startSequenceNumber: Int
    ) {
        var nextSequence = startSequenceNumber
        while (true) {
            input.mark(4)
            val magic = ByteArray(4)
            val count = readBytesFully(input, magic, 0, 4)
            input.reset()
            if (count <= 0) return

            val startsWithOggS = count == 4 &&
                magic[0] == 'O'.code.toByte() &&
                magic[1] == 'g'.code.toByte() &&
                magic[2] == 'g'.code.toByte() &&
                magic[3] == 'S'.code.toByte()

            if (!startsWithOggS) {
                // Non-Ogg trailing bytes (e.g., synthetic mock tail); preserve verbatim
                val buffer = ByteArray(IO_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                }
                return
            }

            val page = readPage(input) ?: return
            val updatedSequence = if (page.serialNumber == expectedSerial) nextSequence++ else page.sequenceNumber
            val updatedPage = if (updatedSequence == page.sequenceNumber) {
                page
            } else {
                OggPage(
                    headerType = page.headerType,
                    granulePos = page.granulePos,
                    serialNumber = page.serialNumber,
                    sequenceNumber = updatedSequence,
                    segments = page.segments,
                    payload = page.payload
                )
            }
            output.write(updatedPage.toByteArray())
        }
    }

    private fun moveIntoPlace(staged: File, destination: File): Boolean {
        return try {
            try {
                Files.move(
                    staged.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    staged.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
            true
        } catch (_: IOException) {
            try {
                FileInputStream(staged).use { input ->
                    FileOutputStream(destination).use { output ->
                        input.copyTo(output)
                        output.flush()
                        output.fd.sync()
                    }
                }
                staged.delete()
                true
            } catch (e: Exception) {
                MuseLog.e("OggOpusMetadataParser", "moveIntoPlace failed", e)
                staged.delete()
                false
            }
        }
    }

    private fun compressImageIfNeeded(bytes: ByteArray): ByteArray {
        if (bytes.size <= 28000) return bytes
        var bitmap: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return bytes

            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
            var quality = 80
            var maxDim = 400
            var result = bytes

            while (result.size > 28000 && (maxDim > 100 || quality > 30)) {
                val width = bitmap.width
                val height = bitmap.height
                if (width <= 0 || height <= 0) break

                val newWidth: Int
                val newHeight: Int
                if (width > height) {
                    newWidth = maxDim
                    newHeight = ((height * maxDim) / width).coerceAtLeast(1)
                } else {
                    newHeight = maxDim
                    newWidth = ((width * maxDim) / height).coerceAtLeast(1)
                }

                val scaled = bitmap.scale(newWidth, newHeight)
                try {
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    result = out.toByteArray()
                } finally {
                    if (scaled !== bitmap) {
                        scaled.recycle()
                    }
                }

                if (result.size > 28000) {
                    if (quality > 40) {
                        quality -= 15
                    } else {
                        maxDim -= 100
                        quality = 80
                    }
                }
            }
            return result
        } catch (e: Exception) {
            MuseLog.e("OggOpusMetadataParser", "Failed to compress artwork image", e)
        } finally {
            bitmap?.recycle()
        }
        return bytes
    }

    private fun readInt32BE(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)
    }

    private fun readBytesFully(input: InputStream, buffer: ByteArray, offset: Int, length: Int): Int {
        var total = 0
        while (total < length) {
            val read = input.read(buffer, offset + total, length - total)
            if (read < 0) break
            total += read
        }
        return total
    }

    private fun decodeBase64Safe(encoded: String): ByteArray? {
        return try {
            Base64.getDecoder().decode(encoded.trim().replace("\r", "").replace("\n", ""))
        } catch (_: Exception) {
            try {
                Base64.getMimeDecoder().decode(encoded.trim())
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun detectMimeTypeFromBytes(bytes: ByteArray, defaultMime: String): String = when {
        bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() -> "image/png"
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte() -> "image/jpeg"
        bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
        else -> defaultMime
    }

    private fun detectImageDimensions(bytes: ByteArray): Pair<Int, Int> {
        try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth > 0 && options.outHeight > 0) {
                return Pair(options.outWidth, options.outHeight)
            }
        } catch (_: Throwable) {}

        try {
            if (bytes.size >= 24 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            ) {
                val width = ((bytes[16].toInt() and 0xFF) shl 24) or
                    ((bytes[17].toInt() and 0xFF) shl 16) or
                    ((bytes[18].toInt() and 0xFF) shl 8) or
                    (bytes[19].toInt() and 0xFF)
                val height = ((bytes[20].toInt() and 0xFF) shl 24) or
                    ((bytes[21].toInt() and 0xFF) shl 16) or
                    ((bytes[22].toInt() and 0xFF) shl 8) or
                    (bytes[23].toInt() and 0xFF)
                return Pair(width, height)
            }
            if (bytes.size >= 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
                var offset = 2
                while (offset + 4 < bytes.size) {
                    if (bytes[offset] != 0xFF.toByte()) break
                    val marker = bytes[offset + 1].toInt() and 0xFF
                    if (marker == 0xD9 || marker == 0xDA) break
                    val segmentLength = ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
                        (bytes[offset + 3].toInt() and 0xFF)
                    if (marker == 0xC0 || marker == 0xC2) {
                        if (offset + 9 < bytes.size) {
                            val height = ((bytes[offset + 5].toInt() and 0xFF) shl 8) or
                                (bytes[offset + 6].toInt() and 0xFF)
                            val width = ((bytes[offset + 7].toInt() and 0xFF) shl 8) or
                                (bytes[offset + 8].toInt() and 0xFF)
                            return Pair(width, height)
                        }
                    }
                    offset += 2 + segmentLength
                }
            }
        } catch (_: Exception) {}
        return Pair(0, 0)
    }

    private fun makeMetadataBlockPicture(artworkBytes: ByteArray, mimeType: String): ByteArray {
        val dims = detectImageDimensions(artworkBytes)
        val mimeBytes = mimeType.toByteArray(Charsets.US_ASCII)
        val out = ByteArrayOutputStream()
        writeInt32BE(out, 3)
        writeInt32BE(out, mimeBytes.size)
        out.write(mimeBytes)
        writeInt32BE(out, 0)
        writeInt32BE(out, dims.first)
        writeInt32BE(out, dims.second)
        writeInt32BE(out, 24)
        writeInt32BE(out, 0)
        writeInt32BE(out, artworkBytes.size)
        out.write(artworkBytes)
        return out.toByteArray()
    }

    private fun writeInt32BE(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private const val IO_BUFFER_SIZE = 64 * 1024
    private const val MAX_OPUS_TAGS_BYTES = 24 * 1024 * 1024
}
