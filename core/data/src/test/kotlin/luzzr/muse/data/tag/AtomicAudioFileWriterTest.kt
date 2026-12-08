package luzzr.muse.data.tag

import luzzr.muse.core.result.OperationResult
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.InputStream
import kotlinx.coroutines.test.runTest

class AtomicAudioFileWriterTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val writer = AtomicAudioFileWriter()

    @Test
    fun `streamsHaveSameContent handles uneven short reads without false mismatch`() {
        val data = ByteArray(1024) { idx -> (idx % 127).toByte() }
        val chunkedA = ChunkedInputStream(data, chunkSize = 7)
        val chunkedB = ChunkedInputStream(data, chunkSize = 13)

        assertTrue(writer.streamsHaveSameContent(chunkedA, chunkedB))

        val different = data.copyOf().apply { this[999] = (this[999] + 1).toByte() }
        assertFalse(
            writer.streamsHaveSameContent(
                ChunkedInputStream(data, chunkSize = 7),
                ChunkedInputStream(different, chunkSize = 13)
            )
        )
    }

    @Test
    fun `replaceAtomically replaces target content cleanly without leaving staging temp files`() = runTest {
        val target = temporaryFolder.newFile("song.mp3")
        val backup = temporaryFolder.newFile("backup.mp3")
        val edited = temporaryFolder.newFile("edited.mp3")
        val original = "original-content".toByteArray()
        val updated = "updated-content-payload".toByteArray()
        target.writeBytes(original)
        backup.writeBytes(original)
        edited.writeBytes(updated)

        val result = writer.withFileLock(target) {
            writer.replaceAtomically(target, edited, backup, timeoutMs = 5_000L)
        }

        assertTrue(result is OperationResult.Success)
        assertArrayEquals(updated, target.readBytes())
        val leftoverTemp = temporaryFolder.root.listFiles { f -> f.name.startsWith(".muse_tmp_") }.orEmpty()
        assertTrue(leftoverTemp.isEmpty())
    }

    @Test
    fun `restore recovers original bytes even after failure`() = runTest {
        val target = temporaryFolder.newFile("corrupted.mp3")
        val backup = temporaryFolder.newFile("orig.mp3")
        val original = "safe-original-audio".toByteArray()
        backup.writeBytes(original)
        target.writeBytes("corrupted".toByteArray())

        writer.restore(target, backup)

        assertArrayEquals(original, target.readBytes())
    }

    private class ChunkedInputStream(
        private val bytes: ByteArray,
        private val chunkSize: Int
    ) : InputStream() {
        private var pos = 0

        override fun read(): Int = if (pos < bytes.size) bytes[pos++].toInt() and 0xFF else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= bytes.size) return -1
            val toRead = minOf(len, chunkSize, bytes.size - pos)
            System.arraycopy(bytes, pos, b, off, toRead)
            pos += toRead
            return toRead
        }
    }
}
