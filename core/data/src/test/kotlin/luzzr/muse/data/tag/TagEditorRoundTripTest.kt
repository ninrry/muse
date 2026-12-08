package luzzr.muse.data.tag

import io.mockk.mockk
import luzzr.muse.core.result.OperationResult
import luzzr.muse.core.result.isSuccess
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class TagEditorRoundTripTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val editor = TagEditor(mockk(relaxed = true))

    @Test
    fun `flac metadata artwork and deleteArtwork round-trip via TagEditor`() {
        val file = tempFolder.newFile("track.flac")
        file.writeBytes(buildMinimalFlacBytes())
        val jpegArt = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)

        val metaResult = editor.writeAllMetadataResult(
            file.absolutePath,
            TagEditor.FileMetadata(
                title = "月光曲",
                artist = "德彪西",
                album = "贝加莫组曲",
                year = 2024,
                genre = "Classical",
                albumArtist = "Claude Debussy",
                trackNumber = 3
            )
        )
        assertTrue(metaResult.isSuccess)
        assertTrue(editor.writeArtworkResult(file.absolutePath, jpegArt, "image/jpeg").isSuccess)

        val readMeta = editor.readMetadata(file.absolutePath)
        assertNotNull(readMeta)
        assertEquals("月光曲", readMeta?.title)
        assertEquals("德彪西", readMeta?.artist)
        assertEquals("贝加莫组曲", readMeta?.album)
        assertEquals(2024, readMeta?.year)
        assertEquals("Classical", readMeta?.genre)
        assertEquals("Claude Debussy", readMeta?.albumArtist)
        assertEquals(3, readMeta?.trackNumber)
        assertArrayEquals(jpegArt, editor.readArtwork(file.absolutePath))

        assertTrue(editor.deleteArtworkResult(file.absolutePath).isSuccess)
        assertNull(editor.readArtwork(file.absolutePath))
        assertEquals("月光曲", editor.readMetadata(file.absolutePath)?.title)
    }

    @Test
    fun `mp4 metadata artwork stco offset and deleteArtwork round-trip via TagEditor`() {
        val original = buildMp4WithMoovBeforeMdat()
        val originalStco = readStcoOffset(original)
        val file = tempFolder.newFile("track.m4a")
        file.writeBytes(original)
        val pngArt = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 9, 8, 7)

        val metaResult = editor.writeAllMetadataResult(
            file.absolutePath,
            TagEditor.FileMetadata(
                title = "M4A Title",
                artist = "M4A Artist",
                album = "M4A Album",
                year = 2025,
                genre = "Jazz",
                albumArtist = "M4A AlbumArtist",
                trackNumber = 5
            )
        )
        assertTrue(metaResult.isSuccess)
        assertTrue(editor.writeArtworkResult(file.absolutePath, pngArt, "image/png").isSuccess)

        val updatedBytes = file.readBytes()
        val updatedStco = readStcoOffset(updatedBytes)
        val delta = updatedBytes.size - original.size
        assertEquals(originalStco + delta, updatedStco)
        assertArrayEquals(ByteArray(32) { 0x11 }, updatedBytes.copyOfRange(updatedStco, updatedStco + 32))

        val readMeta = editor.readMetadata(file.absolutePath)
        assertNotNull(readMeta)
        assertEquals("M4A Title", readMeta?.title)
        assertEquals("M4A Artist", readMeta?.artist)
        assertEquals("M4A Album", readMeta?.album)
        assertEquals(2025, readMeta?.year)
        assertEquals("Jazz", readMeta?.genre)
        assertEquals("M4A AlbumArtist", readMeta?.albumArtist)
        assertEquals(5, readMeta?.trackNumber)
        assertArrayEquals(pngArt, editor.readArtwork(file.absolutePath))

        assertTrue(editor.deleteArtworkResult(file.absolutePath).isSuccess)
        assertNull(editor.readArtwork(file.absolutePath))
        assertEquals("M4A Title", editor.readMetadata(file.absolutePath)?.title)
    }

    @Test
    fun `ogg opus metadata artwork and deleteArtwork round-trip via TagEditor`() {
        val file = tempFolder.newFile("audiobook.opus")
        file.writeBytes(buildMinimalOpusBytes())
        val pngArt = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 5, 4, 3, 2)

        val metaResult = editor.writeAllMetadataResult(
            file.absolutePath,
            TagEditor.FileMetadata(
                title = "Chapter 01",
                artist = "Narrator",
                album = "Chronicles",
                year = 2023,
                genre = "Audiobook",
                albumArtist = "Publisher",
                trackNumber = 1
            )
        )
        assertTrue(metaResult.isSuccess)
        assertTrue(editor.writeArtworkResult(file.absolutePath, pngArt, "image/png").isSuccess)

        val readMeta = editor.readMetadata(file.absolutePath)
        assertNotNull(readMeta)
        assertEquals("Chapter 01", readMeta?.title)
        assertEquals("Narrator", readMeta?.artist)
        assertEquals("Chronicles", readMeta?.album)
        assertEquals(2023, readMeta?.year)
        assertEquals("Audiobook", readMeta?.genre)
        assertEquals("Publisher", readMeta?.albumArtist)
        assertEquals(1, readMeta?.trackNumber)
        assertArrayEquals(pngArt, editor.readArtwork(file.absolutePath))

        assertTrue(editor.deleteArtworkResult(file.absolutePath).isSuccess)
        assertNull(editor.readArtwork(file.absolutePath))
        assertEquals("Chapter 01", editor.readMetadata(file.absolutePath)?.title)
    }

    @Test
    fun `corrupted non-audio files fail writeAllMetadataResult and remain untouched`() {
        val garbage = ByteArray(128) { idx -> (idx * 13 + 7).toByte() }
        for (ext in listOf("flac", "m4a", "opus")) {
            val file = File(tempFolder.root, "corrupt.$ext").apply { writeBytes(garbage) }
            val result = editor.writeAllMetadataResult(
                file.absolutePath,
                TagEditor.FileMetadata(title = "ShouldFail", artist = "Nobody")
            )
            assertFalse("Expected write failure for corrupt .$ext file", result is OperationResult.Success)
            assertArrayEquals("Corrupt .$ext file was modified", garbage, file.readBytes())
        }
    }

    private fun buildMinimalFlacBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        out.write(0x80) // isLast = true, type = 0 (STREAMINFO)
        out.write(0)
        out.write(0)
        out.write(34)
        out.write(ByteArray(34))
        out.write(ByteArray(16) { 0x5A }) // dummy audio frame bytes
        return out.toByteArray()
    }

    private fun buildMp4WithMoovBeforeMdat(): ByteArray {
        val ftyp = mp4Box("ftyp", "M4A ".toByteArray(Charsets.US_ASCII))
        val mdat = mp4Box("mdat", ByteArray(32) { 0x11 })
        val moovPlaceholder = makeMoov(makeStco(0))
        val mdatPayloadOffset = ftyp.size + moovPlaceholder.size + 8
        val moov = makeMoov(makeStco(mdatPayloadOffset))
        return concat(ftyp, moov, mdat)
    }

    private fun makeMoov(stco: ByteArray): ByteArray = mp4Box("moov", mp4Box("trak", mp4Box("mdia", mp4Box("minf", mp4Box("stbl", stco)))))

    private fun makeStco(offset: Int): ByteArray {
        val payload = ByteArrayOutputStream().apply {
            writeUInt32(0)
            writeUInt32(1)
            writeUInt32(offset)
        }.toByteArray()
        return mp4Box("stco", payload)
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        writeUInt32(8 + payload.size)
        write(type.toByteArray(Charsets.US_ASCII))
        write(payload)
    }.toByteArray()

    private fun ByteArrayOutputStream.writeUInt32(value: Int) {
        write((value ushr 24) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun readStcoOffset(data: ByteArray): Int {
        val needle = "stco".toByteArray(Charsets.US_ASCII)
        var stco = -1
        for (i in 0..(data.size - needle.size)) {
            if (needle.indices.all { j -> data[i + j] == needle[j] }) {
                stco = i
                break
            }
        }
        assertTrue(stco > 4)
        val off = stco + 12
        return (
            ((data[off].toInt() and 0xFF) shl 24) or
                ((data[off + 1].toInt() and 0xFF) shl 16) or
                ((data[off + 2].toInt() and 0xFF) shl 8) or
                (data[off + 3].toInt() and 0xFF)
            )
    }

    private fun buildMinimalOpusBytes(): ByteArray {
        val serial = 0x224466
        val headPage = OggOpusMetadataParser.OggPage(
            headerType = 0x02,
            granulePos = 0L,
            serialNumber = serial,
            sequenceNumber = 0,
            segments = byteArrayOf(19),
            payload = "OpusHead".toByteArray(Charsets.US_ASCII) + ByteArray(11)
        )
        val tagsPayload = OggOpusMetadataParser.OpusTags("libopus", linkedMapOf("TITLE" to "Seed")).toByteArray()
        val tagPages = OggOpusMetadataParser.paginatePacket(tagsPayload, serial, 1)
        val audioPayload = ByteArray(128) { idx -> (idx % 127).toByte() }
        val audioPage = OggOpusMetadataParser.OggPage(
            headerType = 0x04,
            granulePos = 960L,
            serialNumber = serial,
            sequenceNumber = 1 + tagPages.size,
            segments = byteArrayOf(audioPayload.size.toByte()),
            payload = audioPayload
        )
        return ByteArrayOutputStream().apply {
            write(headPage.toByteArray())
            tagPages.forEach { write(it.toByteArray()) }
            write(audioPage.toByteArray())
        }.toByteArray()
    }

    private fun concat(vararg arrays: ByteArray): ByteArray = ByteArrayOutputStream(arrays.sumOf { it.size }).apply {
        arrays.forEach { write(it) }
    }.toByteArray()
}
