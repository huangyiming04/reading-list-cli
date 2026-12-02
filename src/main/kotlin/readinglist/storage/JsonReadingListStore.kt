package readinglist.storage

import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.core.StreamReadFeature
import kotlinx.serialization.json.Json
import readinglist.domain.ReadingList
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.WRITE

class ReadingListStorageException(
    message: String,
    cause: Throwable,
) : IOException(message, cause)

class JsonReadingListStore internal constructor(
    path: Path,
    private val replaceFile: (temporary: Path, target: Path) -> Unit,
) {
    constructor(path: Path = Path.of(System.getProperty("user.home"), ".reading-list-cli", "reading-list.json")) : this(
        path,
        { temporary, target -> Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING) },
    )

    private val path = path.toAbsolutePath().normalize()

    fun load(): ReadingList {
        val contents =
            try {
                Files.readString(path)
            } catch (_: NoSuchFileException) {
                return ReadingList()
            } catch (error: IOException) {
                throw ReadingListStorageException("Cannot read reading list at $path: ${error.message}", error)
            }

        return try {
            validateJson(contents)
            val file = json.decodeFromString<ReadingListFile>(contents)
            require(file.version == FORMAT_VERSION) { "Unsupported format version ${file.version}." }
            ReadingList.restore(file.books.map(BookRecord::toBook))
        } catch (error: JsonProcessingException) {
            throw invalidSnapshot(error)
        } catch (error: IllegalArgumentException) {
            throw invalidSnapshot(error)
        }
    }

    private fun invalidSnapshot(error: Exception): ReadingListStorageException =
        ReadingListStorageException("Invalid reading list at $path: ${error.message}", error)

    private fun validateJson(contents: String) {
        strictJson.createParser(contents).use { parser ->
            require(parser.nextToken() == JsonToken.START_OBJECT) { "Expected a JSON object." }
            parser.skipChildren()
            require(parser.nextToken() == null) { "Expected a single JSON object." }
        }
    }

    fun save(list: ReadingList) {
        // Even a caller that skips load must not overwrite an existing unreadable or corrupt file.
        load()
        val file = ReadingListFile(FORMAT_VERSION, list.readingQueue().map(BookRecord::fromBook))
        val contents = json.encodeToString(file)
        try {
            Files.createDirectories(path.parent)
            writeAtomically(contents)
        } catch (error: IOException) {
            throw ReadingListStorageException("Cannot save reading list at $path: ${error.message}", error)
        }
    }

    private fun writeAtomically(contents: String) {
        val temporary = Files.createTempFile(path.parent, ".reading-list-", ".tmp")
        try {
            Files.writeString(temporary, contents)
            FileChannel.open(temporary, WRITE).use { it.force(true) }
            replaceFile(temporary, path)
        } catch (error: IOException) {
            try {
                Files.deleteIfExists(temporary)
            } catch (cleanupError: IOException) {
                error.addSuppressed(cleanupError)
            }
            throw error
        }
    }

    companion object {
        private const val FORMAT_VERSION = 1
        private val strictJson = JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build()
        private val json = Json { prettyPrint = true }
    }
}
