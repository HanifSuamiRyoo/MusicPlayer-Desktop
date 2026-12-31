import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger

data class DesktopTrack(
    val file: File,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val coverBytes: ByteArray? = null,
    val lrcFile: File? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DesktopTrack) return false
        return file.absolutePath == other.file.absolutePath &&
            title == other.title &&
            artist == other.artist &&
            album == other.album &&
            durationMs == other.durationMs &&
            lrcFile?.absolutePath == other.lrcFile?.absolutePath &&
            coverBytes.contentEquals(other.coverBytes)
    }

    override fun hashCode(): Int {
        var result = file.absolutePath.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + (lrcFile?.absolutePath?.hashCode() ?: 0)
        result = 31 * result + (coverBytes?.contentHashCode() ?: 0)
        return result
    }
}

object DesktopMetadataEditor {
    init {
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    fun scanFolder(folder: File): List<DesktopTrack> {
        if (!folder.exists() || !folder.isDirectory) return emptyList()
        val allowed = setOf("mp3", "m4a", "wav")
        return folder.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in allowed }
            .map { readTrack(it) }
            .sortedBy { it.title.lowercase() }
            .toList()
    }

    fun readTrack(file: File): DesktopTrack {
        val lrcFile = findMatchingLrc(file)
        return runCatching {
            val audioFile = AudioFileIO.read(file)
            val tag = audioFile.tag
            val durationMs = (audioFile.audioHeader.trackLength * 1000L).coerceAtLeast(0L)
            val coverBytes = runCatching { tag?.firstArtwork?.binaryData }.getOrNull()
            DesktopTrack(
                file = file,
                title = tag?.getFirst(FieldKey.TITLE)?.ifBlank { file.nameWithoutExtension }
                    ?: file.nameWithoutExtension,
                artist = tag?.getFirst(FieldKey.ARTIST)?.ifBlank { "Unknown Artist" }
                    ?: "Unknown Artist",
                album = tag?.getFirst(FieldKey.ALBUM) ?: "",
                durationMs = durationMs,
                coverBytes = coverBytes,
                lrcFile = lrcFile
            )
        }.getOrElse {
            DesktopTrack(
                file = file,
                title = file.nameWithoutExtension,
                artist = "Unknown Artist",
                album = "",
                durationMs = 0L,
                coverBytes = null,
                lrcFile = lrcFile
            )
        }
    }

    fun findMatchingLrc(audioFile: File): File? {
        val parent = audioFile.parentFile ?: return null
        val lrc = File(parent, "${audioFile.nameWithoutExtension}.lrc")
        return lrc.takeIf { it.exists() && it.isFile }
    }

    fun readLrcText(lrcFile: File?): String? =
        lrcFile?.takeIf { it.exists() && it.isFile }?.let {
            runCatching { it.readText(Charsets.UTF_8) }.getOrNull()
        }

    fun updateMetadata(
        file: File,
        title: String,
        artist: String,
        album: String
    ): Result<Unit> = runCatching {
        val audioFile = AudioFileIO.read(file)
        val tag = audioFile.tagOrCreateAndSetDefault
        tag.setField(FieldKey.TITLE, title.trim())
        tag.setField(FieldKey.ARTIST, artist.trim())
        tag.setField(FieldKey.ALBUM, album.trim())
        AudioFileIO.write(audioFile)
    }
}
