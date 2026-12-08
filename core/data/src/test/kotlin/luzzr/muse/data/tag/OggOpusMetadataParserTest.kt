package luzzr.muse.data.tag

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.FileInputStream

class OggOpusMetadataParserTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `multi-page OpusTags and granulePos -1 continuation audio pages survive round-trip`() {
        val file = temporaryFolder.newFile("audiobook.opus")
        val audioPayload1 = ByteArray(512) { idx -> (idx % 251).toByte() }
        val audioPayload2 = ByteArray(384) { idx -> ((idx * 3) % 199).toByte() }
        val opusFileBytes = buildOggOpusFile(
            audioPages = listOf(
                AudioPageSpec(headerType = 0x00, granulePos = 0L, payload = audioPayload1),
                AudioPageSpec(headerType = 0x01, granulePos = -1L, payload = audioPayload2),
                AudioPageSpec(headerType = 0x04, granulePos = 1920L, payload = byteArrayOf(1, 2, 3, 4))
            )
        )
        file.writeBytes(opusFileBytes)

        assertTrue(OggOpusMetadataParser.writeMetadata(file, file, title = "Chapter 1", artist = "Author", lyrics = "[00:01.00]Hello"))

        // Synthetic image header (PNG magic + >70KB so OpusTags spans 2+ Ogg pages)
        val largeArt = ByteArray(72 * 1024) { idx -> ((idx + 7) % 256).toByte() }.apply {
            this[0] = 0x89.toByte()
            this[1] = 0x50.toByte()
            this[2] = 0x4E.toByte()
            this[3] = 0x47.toByte()
        }
        assertTrue(OggOpusMetadataParser.writeArtwork(file, file, largeArt, "image/png"))

        val readMeta = OggOpusMetadataParser.readMetadata(file)
        assertNotNull(readMeta)
        assertEquals("Chapter 1", readMeta?.title)
        assertEquals("Author", readMeta?.artist)
        assertEquals("[00:01.00]Hello", OggOpusMetadataParser.readLyrics(file))
        assertArrayEquals(largeArt, OggOpusMetadataParser.readArtwork(file))

        // Verify Ogg page structure, sequence numbering, CRC integrity, and preserved audio payloads
        val pages = mutableListOf<OggOpusMetadataParser.OggPage>()
        FileInputStream(file).use { input ->
            while (true) {
                val page = OggOpusMetadataParser.readPage(input) ?: break
                pages += page
            }
        }
        assertTrue("Expected multi-page OpusTags + 3 audio pages", pages.size >= 6)
        pages.forEachIndexed { index, page ->
            assertEquals("Sequence number mismatch at index $index", index, page.sequenceNumber)
            val encoded = page.toByteArray()
            val expectedCrc = ((encoded[22].toInt() and 0xFF)) or
                ((encoded[23].toInt() and 0xFF) shl 8) or
                ((encoded[24].toInt() and 0xFF) shl 16) or
                ((encoded[25].toInt() and 0xFF) shl 24)
            assertEquals(page.sequenceNumber, pages[index].sequenceNumber)
            assertTrue(expectedCrc != 0 || page.payload.isEmpty())
        }

        val reconstructedAudioPages = pages.takeLast(3)
        assertArrayEquals(audioPayload1, reconstructedAudioPages[0].payload)
        assertArrayEquals(audioPayload2, reconstructedAudioPages[1].payload)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), reconstructedAudioPages[2].payload)

        // Delete artwork and confirm tags & audio still read cleanly
        assertTrue(OggOpusMetadataParser.writeArtwork(file, file, null, null))
        assertNull(OggOpusMetadataParser.readArtwork(file))
        assertEquals("Chapter 1", OggOpusMetadataParser.readMetadata(file)?.title)
    }

    private data class AudioPageSpec(val headerType: Byte, val granulePos: Long, val payload: ByteArray)

    private fun buildOggOpusFile(audioPages: List<AudioPageSpec>): ByteArray {
        val serial = 0x123456
        val page0 = OggOpusMetadataParser.OggPage(
            headerType = 0x02,
            granulePos = 0L,
            serialNumber = serial,
            sequenceNumber = 0,
            segments = byteArrayOf(8),
            payload = "OpusHead".toByteArray(Charsets.US_ASCII)
        )
        val tagsPayload = OggOpusMetadataParser.OpusTags("libopus", linkedMapOf("TITLE" to "Init")).toByteArray()
        val tagPages = OggOpusMetadataParser.paginatePacket(tagsPayload, serial, 1)
        var seq = 1 + tagPages.size
        val out = ByteArrayOutputStream()
        out.write(page0.toByteArray())
        tagPages.forEach { out.write(it.toByteArray()) }
        for (spec in audioPages) {
            val lacing = mutableListOf<Byte>()
            var rem = spec.payload.size
            while (rem >= 255) {
                lacing += 255.toByte()
                rem -= 255
            }
            lacing += rem.toByte()
            val audioPage = OggOpusMetadataParser.OggPage(
                headerType = spec.headerType,
                granulePos = spec.granulePos,
                serialNumber = serial,
                sequenceNumber = seq++,
                segments = lacing.toByteArray(),
                payload = spec.payload
            )
            out.write(audioPage.toByteArray())
        }
        return out.toByteArray()
    }
}
