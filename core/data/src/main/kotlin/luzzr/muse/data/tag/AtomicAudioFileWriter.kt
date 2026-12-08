package luzzr.muse.data.tag

import luzzr.muse.core.log.MuseLog
import luzzr.muse.core.result.OperationError
import luzzr.muse.core.result.OperationResult
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * [ATT-04] Coordinates locked, crash-safe physical audio file replacements and rollback.
 *
 * All write paths hold the per-path [Mutex] across the full read-edit-verify-replace
 * (and DB rollback if applicable) sequence so concurrent edits to the same file never race.
 */
@Singleton
class AtomicAudioFileWriter @Inject constructor() {

    private val fileLocks = ConcurrentHashMap<String, Mutex>()

    suspend fun <T> withFileLock(target: File, block: suspend () -> T): T {
        val key = runCatching { target.canonicalPath }.getOrElse { target.absolutePath }
        val mutex = fileLocks.computeIfAbsent(key) { Mutex() }
        return mutex.withLock { block() }
    }

    suspend fun replaceAtomically(target: File, edited: File, backup: File?, timeoutMs: Long): OperationResult<Unit> {
        val parent = target.parentFile
        val staged = parent?.let {
            File(it, ".muse_tmp_${target.name}_${UUID.randomUUID()}")
        }
        return withContext(Dispatchers.IO) {
            try {
                withTimeout(timeoutMs) {
                    runInterruptible(Dispatchers.IO) {
                        if (staged != null && tryStageAndMove(staged, target, edited)) {
                            return@runInterruptible OperationResult.Success(Unit)
                        }
                        writeDirectWithVerification(target, edited, backup)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                MuseLog.e("AtomicAudioFileWriter", "replaceAtomically: timed out after ${timeoutMs}ms", e)
                restore(target, backup)
                OperationResult.Failure(OperationError.IO, "Physical write timed out")
            } catch (e: InterruptedException) {
                MuseLog.e("AtomicAudioFileWriter", "replaceAtomically: interrupted", e)
                restore(target, backup)
                OperationResult.Failure(OperationError.IO, e.message)
            } catch (e: CancellationException) {
                restore(target, backup)
                throw e
            } catch (e: SecurityException) {
                MuseLog.w("AtomicAudioFileWriter", "replaceAtomically: permission denied", e)
                restore(target, backup)
                OperationResult.Failure(OperationError.PERMISSION_DENIED, e.message)
            } catch (e: IOException) {
                MuseLog.w("AtomicAudioFileWriter", "replaceAtomically: IO failed", e)
                restore(target, backup)
                OperationResult.Failure(OperationError.IO, e.message)
            } catch (e: Exception) {
                MuseLog.w("AtomicAudioFileWriter", "replaceAtomically: unexpected error", e)
                restore(target, backup)
                OperationResult.Failure(OperationError.UNKNOWN, e.message)
            } finally {
                if (staged != null && staged.exists()) {
                    staged.delete()
                }
            }
        }
    }

    suspend fun restore(target: File, backup: File?) {
        if (backup == null || !backup.exists()) return
        withContext(NonCancellable + Dispatchers.IO) {
            try {
                copyFileSynced(source = backup, destination = target)
            } catch (e: Exception) {
                MuseLog.e("AtomicAudioFileWriter", "restore: rollback failed for ${target.name}", e)
            }
        }
    }

    private fun tryStageAndMove(staged: File, target: File, edited: File): Boolean {
        return try {
            copyFileSynced(source = edited, destination = staged)
            if (!filesHaveSameContent(staged, edited)) {
                MuseLog.w("AtomicAudioFileWriter", "tryStageAndMove: staged verification failed for ${target.name}")
                return false
            }
            try {
                Files.move(
                    staged.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
                true
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    staged.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
                filesHaveSameContent(target, edited)
            } catch (_: AccessDeniedException) {
                false
            }
        } catch (e: IOException) {
            MuseLog.d("AtomicAudioFileWriter", "tryStageAndMove unavailable for ${target.name}: ${e.message}")
            false
        } catch (e: SecurityException) {
            MuseLog.d("AtomicAudioFileWriter", "tryStageAndMove denied for ${target.name}: ${e.message}")
            false
        } finally {
            if (staged.exists()) {
                staged.delete()
            }
        }
    }

    private fun writeDirectWithVerification(target: File, edited: File, backup: File?): OperationResult<Unit> {
        copyFileSynced(source = edited, destination = target)
        return if (filesHaveSameContent(target, edited)) {
            OperationResult.Success(Unit)
        } else {
            if (backup != null && backup.exists()) {
                runCatching { copyFileSynced(source = backup, destination = target) }
            }
            OperationResult.Failure(OperationError.IO, "Physical write verification failed")
        }
    }

    private fun copyFileSynced(source: File, destination: File) {
        source.inputStream().use { input ->
            FileOutputStream(destination).use { output ->
                input.copyTo(output, BUFFER_SIZE)
                output.flush()
                output.fd.sync()
            }
        }
    }

    internal fun filesHaveSameContent(actual: File, expected: File): Boolean {
        if (actual.length() != expected.length()) return false
        actual.inputStream().use { actualInput ->
            expected.inputStream().use { expectedInput ->
                return streamsHaveSameContent(actualInput, expectedInput)
            }
        }
    }

    internal fun streamsHaveSameContent(actual: InputStream, expected: InputStream): Boolean {
        val actualBuffer = ByteArray(COMPARE_BUFFER_SIZE)
        val expectedBuffer = ByteArray(COMPARE_BUFFER_SIZE)
        while (true) {
            val actualCount = readChunkFully(actual, actualBuffer)
            val expectedCount = readChunkFully(expected, expectedBuffer)
            if (actualCount != expectedCount) return false
            if (actualCount == 0) return true
            for (index in 0 until actualCount) {
                if (actualBuffer[index] != expectedBuffer[index]) return false
            }
        }
    }

    private fun readChunkFully(input: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val count = input.read(buffer, offset, buffer.size - offset)
            if (count < 0) break
            offset += count
        }
        return offset
    }

    private companion object {
        const val BUFFER_SIZE = 1024 * 1024
        const val COMPARE_BUFFER_SIZE = 64 * 1024
    }
}
