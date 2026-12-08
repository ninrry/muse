package luzzr.muse.data.tag

import android.content.Context
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import luzzr.muse.core.log.MuseLog
import luzzr.muse.core.result.OperationError
import luzzr.muse.core.result.OperationResult
import luzzr.muse.core.result.isSuccess
import org.jaudiotagger.audio.AudioFile
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.mp3.MP3File
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.images.ArtworkFactory
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes audio metadata tags directly to audio files using Jaudiotagger.
 * Supports MP3 (ID3v2), FLAC (Vorbis), OGG/Opus (Vorbis), M4A/MP4 (iTunes), WAV (RIFF).
 *
 * All changes are written to the file itself ->they survive app reinstall,
 * MediaStore re-scan, and are visible to other music players.
 */
@Singleton
class TagEditor @Inject constructor(
    @ApplicationContext private val context: Context
) {

    init {
        try {
            TagOptionSingleton.getInstance().isAndroid = true
            TagOptionSingleton.getInstance().isId3v2PaddingWillShorten = true
            TagOptionSingleton.getInstance().isPadNumbers = false
            TagOptionSingleton.getInstance().isWriteMp3GenresAsText = true
            TagOptionSingleton.getInstance().isWriteMp4GenresAsText = true
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            MuseLog.w("TagEditor", "Failed to configure TagOptionSingleton", e)
        }
    }

    private fun getOrCreateWritableTag(audioFile: AudioFile): Tag {
        if (audioFile is MP3File) {
            var v2tag = audioFile.iD3v2Tag
            if (v2tag == null) {
                v2tag = ID3v23Tag()
                audioFile.tag = v2tag
            }
            return v2tag
        }
        return audioFile.tagOrCreateAndSetDefault
    }

    /**
     * Data class to hold all editable metadata fields for an audio file.
     */
    data class FileMetadata(
        var title: String? = null,
        var artist: String? = null,
        var album: String? = null,
        var year: Int? = null,
        var genre: String? = null,
        var albumArtist: String? = null,
        var trackNumber: Int? = null
    )

    /**
     * Read metadata from an audio file (supports both direct File and ContentResolver Uri).
     */
    fun readMetadata(filePath: String, uriString: String? = null): FileMetadata? {
        val file = File(filePath)
        val ext = file.extension.lowercase()

        readMetadataFromNativeParsers(file, ext)?.let { return it }

        // [ATT-10] Stream-based parsing via ContentResolver (Scoped Storage fallback)
        if (uriString != null) {
            try {
                if (ext == "flac" || ext.isBlank()) {
                    context.contentResolver.openInputStream(uriString.toUri())?.use { input ->
                        val meta = FlacMetadataParser.readMetadata(input)
                        if (meta != null && (meta.title != null || meta.artist != null || meta.album != null)) {
                            return meta
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }

        // 3. JAudioTagger fallback with direct File
        readMetadataFromJAudioTagger(file, filePath)?.let { return it }

        return readMetadataFromRetriever(filePath, uriString)
    }

    private fun readMetadataFromNativeParsers(file: File, ext: String): FileMetadata? {
        if (!file.exists() || !file.canRead()) return null
        val meta = when {
            ext == "flac" || FlacMetadataParser.isFlacFile(file) -> FlacMetadataParser.readMetadata(file)
            ext in MP4_EXTENSIONS -> Mp4MetadataAtomWriter.readMetadata(file)
            ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file) -> OggOpusMetadataParser.readMetadata(file)
            else -> null
        }
        return meta?.takeIf { it.title != null || it.artist != null || it.album != null }
    }

    private fun readMetadataFromJAudioTagger(file: File, filePath: String): FileMetadata? {
        if (!file.exists() || !file.canRead()) return null
        return try {
            val audioFile = AudioFileIO.read(file)
            if (audioFile is MP3File) {
                val v2: Tag? = audioFile.iD3v2Tag
                val v1: Tag? = audioFile.iD3v1Tag
                val title = v2?.getFirst(FieldKey.TITLE)?.ifBlank { null }
                    ?: v1?.getFirst(FieldKey.TITLE)?.ifBlank { null }
                val artist = v2?.getFirst(FieldKey.ARTIST)?.ifBlank { null }
                    ?: v1?.getFirst(FieldKey.ARTIST)?.ifBlank { null }
                val album = v2?.getFirst(FieldKey.ALBUM)?.ifBlank { null }
                    ?: v1?.getFirst(FieldKey.ALBUM)?.ifBlank { null }
                val year = (
                    v2?.getFirst(FieldKey.YEAR)?.ifBlank { null }
                        ?: v1?.getFirst(FieldKey.YEAR)?.ifBlank { null }
                    )?.take(4)?.toIntOrNull()
                val genre = v2?.getFirst(FieldKey.GENRE)?.ifBlank { null }
                    ?: v1?.getFirst(FieldKey.GENRE)?.ifBlank { null }
                val albumArtist = v2?.getFirst(FieldKey.ALBUM_ARTIST)?.ifBlank { null }
                    ?: v1?.getFirst(FieldKey.ALBUM_ARTIST)?.ifBlank { null }
                val trackNumber = (
                    v2?.getFirst(FieldKey.TRACK)?.ifBlank { null }
                        ?: v1?.getFirst(FieldKey.TRACK)?.ifBlank { null }
                    )?.toIntOrNull()
                FileMetadata(title, artist, album, year, genre, albumArtist, trackNumber)
                    .takeIf { it.title != null || it.artist != null || it.album != null }
            } else {
                val tag = audioFile.tag ?: return null
                FileMetadata(
                    title = tag.getFirst(FieldKey.TITLE).ifBlank { null },
                    artist = tag.getFirst(FieldKey.ARTIST).ifBlank { null },
                    album = tag.getFirst(FieldKey.ALBUM).ifBlank { null },
                    year = tag.getFirst(FieldKey.YEAR).ifBlank { null }?.take(4)?.toIntOrNull(),
                    genre = tag.getFirst(FieldKey.GENRE).ifBlank { null },
                    albumArtist = tag.getFirst(FieldKey.ALBUM_ARTIST).ifBlank { null },
                    trackNumber = tag.getFirst(FieldKey.TRACK).ifBlank { null }?.toIntOrNull()
                ).takeIf { it.title != null || it.artist != null || it.album != null }
            }
        } catch (e: Exception) {
            MuseLog.w("TagEditor", "Failed to read metadata from $filePath via JAudioTagger", e)
            null
        }
    }

    private fun readMetadataFromRetriever(filePath: String, uriString: String? = null): FileMetadata? {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            if (uriString != null) {
                retriever.setDataSource(context, uriString.toUri())
            } else {
                val file = File(filePath)
                if (!file.exists() || !file.canRead()) return null
                retriever.setDataSource(file.absolutePath)
            }
            val title = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE)?.ifBlank { null }
            val artist = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST)?.ifBlank { null }
            val album = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM)?.ifBlank { null }
            val year = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_YEAR)?.take(4)?.toIntOrNull()
                ?: retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DATE)?.take(4)?.toIntOrNull()
            val genre = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_GENRE)?.ifBlank { null }
            val albumArtist = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.ifBlank { null }
            val track = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore('/')?.toIntOrNull()
            if (title != null || artist != null || album != null) {
                FileMetadata(
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    albumArtist = albumArtist,
                    trackNumber = track
                )
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun canReadAudioFile(filePath: String): Boolean {
        return try {
            val file = File(filePath)
            file.exists() && file.length() > 0L && AudioFileIO.read(file) != null
        } catch (e: Exception) {
            MuseLog.w("TagEditor", "Audio file validation failed for $filePath", e)
            false
        }
    }

    fun hasRecognizedAudioHeader(filePath: String): Boolean {
        return try {
            val file = File(filePath)
            if (!file.exists() || file.length() <= 0L) return false
            file.inputStream().use { input ->
                val header = ByteArray(64)
                val count = input.read(header)
                if (count <= 0) return false
                when (file.extension.lowercase()) {
                    "mp3" -> hasMp3Header(header, count)
                    "flac" -> startsWithAscii(header, count, "fLaC")
                    "ogg", "oga", "opus" -> startsWithAscii(header, count, "OggS")
                    "wav" -> hasWavHeader(header, count)
                    "m4a", "m4b", "mp4", "alac" -> hasMp4Header(header, count)
                    "aac" -> hasAacHeader(header, count)
                    "aiff", "aif" -> hasAiffHeader(header, count)
                    "ape" -> startsWithAscii(header, count, "MAC ")
                    "dsf" -> startsWithAscii(header, count, "DSD ")
                    "dff" -> startsWithAscii(header, count, "FRM8")
                    else -> false
                }
            }
        } catch (e: Exception) {
            MuseLog.w("TagEditor", "Audio header validation failed for $filePath", e)
            false
        }
    }

    private fun hasMp3Header(header: ByteArray, count: Int): Boolean {
        if (startsWithAscii(header, count, "ID3")) return true
        return count >= 2 &&
            header[0].toInt() and 0xFF == 0xFF &&
            header[1].toInt() and 0xE0 == 0xE0
    }

    private fun hasAacHeader(header: ByteArray, count: Int): Boolean {
        if (startsWithAscii(header, count, "ID3")) return true
        return count >= 2 &&
            header[0].toInt() and 0xFF == 0xFF &&
            header[1].toInt() and 0xF6 == 0xF0
    }

    private fun hasWavHeader(header: ByteArray, count: Int): Boolean {
        return startsWithAscii(header, count, "RIFF") &&
            count >= 12 &&
            header[8] == 'W'.code.toByte() &&
            header[9] == 'A'.code.toByte() &&
            header[10] == 'V'.code.toByte() &&
            header[11] == 'E'.code.toByte()
    }

    private fun hasAiffHeader(header: ByteArray, count: Int): Boolean {
        return startsWithAscii(header, count, "FORM") &&
            count >= 12 &&
            header[8] == 'A'.code.toByte() &&
            header[9] == 'I'.code.toByte() &&
            header[10] == 'F'.code.toByte()
    }

    private fun hasMp4Header(header: ByteArray, count: Int): Boolean {
        if (count < 12) return false
        for (index in 4..minOf(count - 4, 32)) {
            if (
                header[index] == 'f'.code.toByte() &&
                header[index + 1] == 't'.code.toByte() &&
                header[index + 2] == 'y'.code.toByte() &&
                header[index + 3] == 'p'.code.toByte()
            ) {
                return true
            }
        }
        return false
    }

    private fun startsWithAscii(header: ByteArray, count: Int, value: String): Boolean {
        if (count < value.length) return false
        return value.indices.all { index -> header[index] == value[index].code.toByte() }
    }

    /**
     * Write metadata to an audio file.
     * Only non-null fields are written ->null fields are left unchanged.
     *
     */
    fun writeMetadata(
        filePath: String,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        year: Int? = null,
        genre: String? = null
    ): Boolean = writeMetadataResult(
        filePath = filePath,
        title = title,
        artist = artist,
        album = album,
        year = year,
        genre = genre
    ).isSuccess

    @Suppress("TooGenericExceptionCaught")
    fun writeMetadataResult(
        filePath: String,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        year: Int? = null,
        genre: String? = null,
        albumArtist: String? = null,
        trackNumber: Int? = null
    ): OperationResult<Unit> {
        val file = File(filePath)
        val ext = file.extension.lowercase()
        if (ext == "flac" || FlacMetadataParser.isFlacFile(file)) {
            return if (
                FlacMetadataParser.writeMetadata(
                    inputFile = file,
                    outputFile = file,
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    albumArtist = albumArtist,
                    trackNumber = trackNumber
                )
            ) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "FLAC metadata write failed")
            }
        }
        if (ext in MP4_EXTENSIONS) {
            return if (
                writeMp4MetadataFallback(
                    filePath = filePath,
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    albumArtist = albumArtist,
                    trackNumber = trackNumber,
                    cause = Exception("Direct MP4 path")
                )
            ) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "MP4 metadata atom write failed")
            }
        }
        if (ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file)) {
            return if (
                OggOpusMetadataParser.writeMetadata(
                    sourceFile = file,
                    targetFile = file,
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    albumArtist = albumArtist,
                    trackNumber = trackNumber
                )
            ) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "Ogg Opus metadata write failed")
            }
        }

        return try {
            MuseLog.d("TagEditor", "writeMetadata: file=$filePath exists=${file.exists()} canWrite=${file.canWrite()}")
            if (!file.exists()) {
                MuseLog.e("TagEditor", "File not found")
                return OperationResult.Failure(OperationError.NOT_FOUND, "File not found: $filePath")
            }
            if (!file.canWrite()) {
                MuseLog.e("TagEditor", "Cannot write file")
                return OperationResult.Failure(OperationError.PERMISSION_DENIED, "Cannot write file: $filePath")
            }

            val audioFile = AudioFileIO.read(file)
            val tag = getOrCreateWritableTag(audioFile)

            title?.let {
                tag.setField(FieldKey.TITLE, it)
                MuseLog.d("TagEditor", "Set TITLE=$it")
            }
            artist?.let {
                tag.setField(FieldKey.ARTIST, it)
                MuseLog.d("TagEditor", "Set ARTIST=$it")
            }
            album?.let { tag.setField(FieldKey.ALBUM, it) }
            year?.let { tag.setField(FieldKey.YEAR, it.toString()) }
            genre?.let { tag.setField(FieldKey.GENRE, it) }
            albumArtist?.let { tag.setField(FieldKey.ALBUM_ARTIST, it) }
            trackNumber?.takeIf { it > 0 }?.let { tag.setField(FieldKey.TRACK, it.toString()) }

            audioFile.commit()
            MuseLog.d("TagEditor", "commit successful")
            OperationResult.Success(Unit)
        } catch (e: NullPointerException) {
            val fileExt = File(filePath).extension.lowercase()
            if (fileExt in MP4_EXTENSIONS &&
                writeMp4MetadataFallback(filePath, title, artist, album, year, genre, albumArtist, trackNumber, e)
            ) {
                return OperationResult.Success(Unit)
            }
            MuseLog.e("TagEditor", "JAudioTagger NPE on $fileExt; refusing unsafe container patch", e)
            OperationResult.Failure(OperationError.IO, "$fileExt 文件标签结构异常或文件已损坏")
        } catch (e: SecurityException) {
            MuseLog.e("TagEditor", "writeMetadata permission denied: ${e.message}", e)
            OperationResult.Failure(OperationError.PERMISSION_DENIED, e.message)
        } catch (e: IOException) {
            MuseLog.e("TagEditor", "writeMetadata IO failed: ${e.message}", e)
            OperationResult.Failure(OperationError.IO, e.message)
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            val fileExt = File(filePath).extension.lowercase()
            if (fileExt in MP4_EXTENSIONS &&
                writeMp4MetadataFallback(filePath, title, artist, album, year, genre, albumArtist, trackNumber, e)
            ) {
                return OperationResult.Success(Unit)
            }
            MuseLog.e("TagEditor", "writeMetadata failed: ${e.message}", e)
            OperationResult.Failure(OperationError.UNKNOWN, e.message)
        }
    }

    private fun writeMp4MetadataFallback(
        filePath: String,
        title: String?,
        artist: String?,
        album: String?,
        year: Int?,
        genre: String?,
        albumArtist: String?,
        trackNumber: Int?,
        cause: Throwable
    ): Boolean {
        MuseLog.w("TagEditor", "writeMetadata: using MP4 atom fallback for $filePath", cause)
        return Mp4MetadataAtomWriter.writeTextMetadata(
            file = File(filePath),
            title = title,
            artist = artist,
            album = album,
            year = year,
            genre = genre,
            albumArtist = albumArtist,
            trackNumber = trackNumber
        )
    }

    /**
     * Write synchronized/unsynchronized lyrics (LRC text) into the audio file's
     * LYRICS tag. Best-effort: failures are logged and reported, never thrown.
     */
    fun writeLyrics(filePath: String, lyricsLrc: String): Boolean = writeLyricsResult(filePath, lyricsLrc).isSuccess

    fun writeLyricsResult(filePath: String, lyricsLrc: String): OperationResult<Unit> {
        val file = File(filePath)
        if (!file.exists()) return OperationResult.Failure(OperationError.NOT_FOUND, "File not found: $filePath")
        if (!file.canWrite()) return OperationResult.Failure(OperationError.PERMISSION_DENIED, "Cannot write file: $filePath")
        val ext = file.extension.lowercase()
        if (ext == "flac" || FlacMetadataParser.isFlacFile(file)) {
            return if (FlacMetadataParser.writeLyrics(file, file, lyricsLrc)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "FLAC lyrics write failed")
            }
        }
        if (ext in MP4_EXTENSIONS) {
            return if (Mp4MetadataAtomWriter.writeLyrics(file, file, lyricsLrc)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "MP4 lyrics write failed")
            }
        }
        if (ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file)) {
            return if (OggOpusMetadataParser.writeLyrics(file, file, lyricsLrc)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "Ogg Opus lyrics write failed")
            }
        }
        return try {
            val audioFile = AudioFileIO.read(file)
            val tag = getOrCreateWritableTag(audioFile)
            tag.setField(FieldKey.LYRICS, lyricsLrc)
            audioFile.commit()
            MuseLog.d("TagEditor", "writeLyrics successful for $filePath (${lyricsLrc.length} chars)")
            OperationResult.Success(Unit)
        } catch (e: SecurityException) {
            MuseLog.e("TagEditor", "writeLyrics permission denied: ${e.message}", e)
            OperationResult.Failure(OperationError.PERMISSION_DENIED, e.message)
        } catch (e: IOException) {
            MuseLog.e("TagEditor", "writeLyrics IO failed: ${e.message}", e)
            OperationResult.Failure(OperationError.IO, e.message)
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            MuseLog.e("TagEditor", "writeLyrics failed: ${e.message}", e)
            OperationResult.Failure(OperationError.UNKNOWN, e.message)
        }
    }

    fun deleteLyrics(filePath: String): Boolean = deleteLyricsResult(filePath).isSuccess

    fun deleteLyricsResult(filePath: String): OperationResult<Unit> {
        val file = File(filePath)
        if (!file.exists()) return OperationResult.Failure(OperationError.NOT_FOUND, "File not found: $filePath")
        if (!file.canWrite()) return OperationResult.Failure(OperationError.PERMISSION_DENIED, "Cannot write file: $filePath")
        val ext = file.extension.lowercase()
        if (ext == "flac" || FlacMetadataParser.isFlacFile(file)) {
            return if (FlacMetadataParser.writeLyrics(file, file, "")) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "FLAC lyrics delete failed")
            }
        }
        if (ext in MP4_EXTENSIONS) {
            return if (Mp4MetadataAtomWriter.writeLyrics(file, file, null)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "MP4 lyrics delete failed")
            }
        }
        if (ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file)) {
            return if (OggOpusMetadataParser.writeLyrics(file, file, "")) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "Ogg Opus lyrics delete failed")
            }
        }
        return try {
            val audioFile = AudioFileIO.read(file)
            val tag = getOrCreateWritableTag(audioFile)
            runCatching { tag.deleteField(FieldKey.LYRICS) }
            audioFile.commit()
            MuseLog.d("TagEditor", "deleteLyrics successful for $filePath")
            OperationResult.Success(Unit)
        } catch (e: SecurityException) {
            MuseLog.e("TagEditor", "deleteLyrics permission denied: ${e.message}", e)
            OperationResult.Failure(OperationError.PERMISSION_DENIED, e.message)
        } catch (e: IOException) {
            MuseLog.e("TagEditor", "deleteLyrics IO failed: ${e.message}", e)
            OperationResult.Failure(OperationError.IO, e.message)
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            MuseLog.e("TagEditor", "deleteLyrics failed: ${e.message}", e)
            OperationResult.Failure(OperationError.UNKNOWN, e.message)
        }
    }

    /**
     * Write all metadata fields to an audio file at once.
     */
    fun writeAllMetadata(filePath: String, metadata: FileMetadata): Boolean = writeAllMetadataResult(filePath, metadata).isSuccess

    fun writeAllMetadataResult(filePath: String, metadata: FileMetadata): OperationResult<Unit> {
        return writeMetadataResult(
            filePath = filePath,
            title = metadata.title,
            artist = metadata.artist,
            album = metadata.album,
            year = metadata.year,
            genre = metadata.genre,
            albumArtist = metadata.albumArtist,
            trackNumber = metadata.trackNumber
        )
    }

    /**
     * Read embedded artwork from an audio file (supports both direct File and ContentResolver Uri).
     * @return ByteArray of the artwork image, or null if no artwork or error
     */
    fun readArtwork(filePath: String, uriString: String? = null): ByteArray? {
        val file = File(filePath)
        val ext = file.extension.lowercase()

        // 1. Format-specific parsers with direct File access
        if (file.exists() && file.canRead()) {
            if (ext == "flac" || FlacMetadataParser.isFlacFile(file)) {
                val art = FlacMetadataParser.readArtwork(file)
                if (art != null && art.isNotEmpty()) return art
            }
            if (ext in MP4_EXTENSIONS) {
                val art = Mp4MetadataAtomWriter.readArtwork(file)
                if (art != null && art.isNotEmpty()) return art
            }
            if (ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file)) {
                val art = OggOpusMetadataParser.readArtwork(file)
                if (art != null && art.isNotEmpty()) return art
            }
        }

        // [ATT-10] Stream-based parsing via ContentResolver (Scoped Storage fallback)
        if (uriString != null) {
            try {
                if (ext == "flac" || ext.isBlank()) {
                    context.contentResolver.openInputStream(uriString.toUri())?.use { input ->
                        val art = FlacMetadataParser.readArtwork(input)
                        if (art != null && art.isNotEmpty()) return art
                    }
                }
            } catch (_: Throwable) {
            }
        }

        // 3. JAudioTagger fallback
        if (file.exists() && file.canRead()) {
            try {
                val audioFile = AudioFileIO.read(file)
                val tag = audioFile.tag
                if (tag != null) {
                    val artwork = tag.getFirstArtwork()
                    if (artwork != null && artwork.binaryData != null && artwork.binaryData.isNotEmpty()) {
                        return artwork.binaryData
                    }
                }
            } catch (e: Exception) {
                MuseLog.w("TagEditor", "readArtwork via JAudioTagger failed for $filePath", e)
            }
        }

        // 4. MediaMetadataRetriever fallback (Uri / File)
        val retrieverArt = readArtworkFromRetriever(filePath, uriString)
        if (retrieverArt != null && retrieverArt.isNotEmpty()) {
            return retrieverArt
        }

        // 5. Folder artwork fallback
        return findFolderArtwork(file)
    }

    private fun findFolderArtwork(audioFile: File): ByteArray? {
        return try {
            val parentDir = audioFile.parentFile ?: return null
            if (!parentDir.exists() || !parentDir.isDirectory || !parentDir.canRead()) return null

            val baseName = audioFile.nameWithoutExtension.lowercase()
            val candidateNames = listOf(
                "cover", "folder", "front", "album", "albumart", "artwork",
                baseName
            )
            val candidateExtensions = listOf("jpg", "jpeg", "png", "webp")

            for (name in candidateNames) {
                for (ext in candidateExtensions) {
                    val candidate = File(parentDir, "$name.$ext")
                    if (candidate.exists() && candidate.isFile && candidate.canRead() && candidate.length() in 4L..(25 * 1024 * 1024L)) {
                        return candidate.readBytes()
                    }
                    val candidateUpper = File(parentDir, "${name.uppercase()}.${ext.uppercase()}")
                    val maxCoverBytes = 25 * 1024 * 1024L
                    if (candidateUpper.exists() &&
                        candidateUpper.isFile &&
                        candidateUpper.canRead() &&
                        candidateUpper.length() in 4L..maxCoverBytes
                    ) {
                        return candidateUpper.readBytes()
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun readArtworkFromRetriever(filePath: String, uriString: String? = null): ByteArray? {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            if (uriString != null) {
                retriever.setDataSource(context, uriString.toUri())
            } else {
                val file = File(filePath)
                if (!file.exists() || !file.canRead()) return null
                retriever.setDataSource(file.absolutePath)
            }
            retriever.embeddedPicture
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Read embedded artwork MIME type from an audio file.
     */
    fun readArtworkMime(filePath: String): String? {
        val file = File(filePath)
        if (!file.exists() || !file.canRead()) return null
        val ext = file.extension.lowercase()
        if (ext == "flac" || FlacMetadataParser.isFlacFile(file)) {
            val mime = FlacMetadataParser.readArtworkMime(file)
            if (mime != null) return mime
        }
        if (ext in MP4_EXTENSIONS) {
            val mime = Mp4MetadataAtomWriter.readArtworkMime(file)
            if (mime != null) return mime
        }
        if (ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file)) {
            val art = OggOpusMetadataParser.readArtwork(file)
            if (art != null) {
                return detectMimeTypeFromBytes(art, "image/jpeg")
            }
        }
        try {
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tag
            val mime = tag?.getFirstArtwork()?.mimeType
            if (!mime.isNullOrBlank()) return mime
        } catch (_: Exception) {
        }
        val art = readArtwork(filePath) ?: return null
        return detectMimeTypeFromBytes(art, "image/jpeg")
    }

    /**
     * Write artwork (cover image) to an audio file.
     * @param filePath path to the audio file
     * @param artworkBytes raw image bytes (PNG/JPEG)
     * @param mimeType MIME type ("image/jpeg" or "image/png")
     * @return true if successful
     */
    fun writeArtwork(filePath: String, artworkBytes: ByteArray, mimeType: String = "image/jpeg"): Boolean =
        writeArtworkResult(filePath, artworkBytes, mimeType).isSuccess

    @Suppress("TooGenericExceptionCaught")
    fun writeArtworkResult(filePath: String, artworkBytes: ByteArray, mimeType: String = "image/jpeg"): OperationResult<Unit> {
        val file = File(filePath)
        if (!file.exists()) return OperationResult.Failure(OperationError.NOT_FOUND, "File not found: $filePath")
        if (!file.canWrite()) return OperationResult.Failure(OperationError.PERMISSION_DENIED, "Cannot write file: $filePath")

        val ext = file.extension.lowercase()
        if (ext == "flac" || FlacMetadataParser.isFlacFile(file)) {
            return if (FlacMetadataParser.writeArtwork(file, file, artworkBytes, mimeType)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "FLAC cover artwork write failed")
            }
        }
        if (ext in MP4_EXTENSIONS) {
            return if (Mp4MetadataAtomWriter.writeArtwork(file, file, artworkBytes, mimeType)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "MP4 cover artwork write failed")
            }
        }
        if (ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file)) {
            return if (OggOpusMetadataParser.writeArtwork(file, file, artworkBytes, mimeType)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "Ogg Opus cover artwork write failed")
            }
        }

        return try {
            val audioFile = AudioFileIO.read(file)
            val tag = getOrCreateWritableTag(audioFile)
            val artwork = ArtworkFactory.getNew()
            artwork.binaryData = artworkBytes
            artwork.mimeType = mimeType

            // Set dimensions explicitly to prevent JAudioTagger from calling ImageIO.read() on Android
            val dims = detectImageDimensions(artworkBytes)
            if (dims.first > 0 && dims.second > 0) {
                artwork.width = dims.first
                artwork.height = dims.second
            }

            // Clear existing artwork frames to prevent duplicate frames stacking
            runCatching { tag.deleteArtworkField() }

            tag.setField(artwork)
            audioFile.commit()
            MuseLog.d("TagEditor", "writeArtwork successful, size=${artworkBytes.size}")
            OperationResult.Success(Unit)
        } catch (e: NullPointerException) {
            val fileExt = File(filePath).extension.lowercase()
            MuseLog.e("TagEditor", "writeArtwork NPE on $fileExt; refusing unsafe container patch", e)
            OperationResult.Failure(OperationError.IO, "$fileExt 文件标签结构异常或文件已损坏")
        } catch (e: NoClassDefFoundError) {
            MuseLog.e("TagEditor", "writeArtwork failed: Android lacks javax.imageio (${e.message})")
            OperationResult.Failure(OperationError.UNSUPPORTED_FILE, e.message)
        } catch (e: SecurityException) {
            MuseLog.e("TagEditor", "writeArtwork permission denied: ${e.message}", e)
            OperationResult.Failure(OperationError.PERMISSION_DENIED, e.message)
        } catch (e: IOException) {
            MuseLog.e("TagEditor", "writeArtwork IO failed: ${e.message}", e)
            OperationResult.Failure(OperationError.IO, e.message)
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            MuseLog.e("TagEditor", "writeArtwork failed: ${e.message}", e)
            OperationResult.Failure(OperationError.UNKNOWN, e.message)
        }
    }

    /**
     * Remove embedded artwork from an audio file.
     */
    fun deleteArtwork(filePath: String): Boolean = deleteArtworkResult(filePath).isSuccess

    fun deleteArtworkResult(filePath: String): OperationResult<Unit> {
        val file = File(filePath)
        if (!file.exists()) return OperationResult.Failure(OperationError.NOT_FOUND, "File not found: $filePath")
        if (!file.canWrite()) return OperationResult.Failure(OperationError.PERMISSION_DENIED, "Cannot write file: $filePath")

        val ext = file.extension.lowercase()
        if (ext == "flac" || FlacMetadataParser.isFlacFile(file)) {
            return if (FlacMetadataParser.writeArtwork(file, file, null, null)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "FLAC cover artwork delete failed")
            }
        }
        if (ext in MP4_EXTENSIONS) {
            return if (Mp4MetadataAtomWriter.writeArtwork(file, file, null, null)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "MP4 cover artwork delete failed")
            }
        }
        if (ext in OGG_EXTENSIONS && OggOpusMetadataParser.isOggOpusFile(file)) {
            return if (OggOpusMetadataParser.writeArtwork(file, file, null, null)) {
                OperationResult.Success(Unit)
            } else {
                OperationResult.Failure(OperationError.IO, "Ogg Opus cover artwork delete failed")
            }
        }

        return try {
            val audioFile = AudioFileIO.read(file)
            val tag = getOrCreateWritableTag(audioFile)
            tag.deleteArtworkField()
            audioFile.commit()
            OperationResult.Success(Unit)
        } catch (e: SecurityException) {
            MuseLog.e("TagEditor", "deleteArtwork permission denied: ${e.message}", e)
            OperationResult.Failure(OperationError.PERMISSION_DENIED, e.message)
        } catch (e: IOException) {
            MuseLog.e("TagEditor", "deleteArtwork IO failed: ${e.message}", e)
            OperationResult.Failure(OperationError.IO, e.message)
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            MuseLog.e("TagEditor", "deleteArtwork failed: ${e.message}", e)
            OperationResult.Failure(OperationError.UNKNOWN, e.message)
        }
    }

    private fun detectImageDimensions(bytes: ByteArray): Pair<Int, Int> {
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
        } catch (_: Exception) {
        }
        return Pair(0, 0)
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

    private companion object {
        val MP4_EXTENSIONS = setOf("m4a", "m4b", "mp4", "alac")
        val OGG_EXTENSIONS = setOf("ogg", "oga", "opus")
    }
}
