package readinglist.storage

import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import readinglist.domain.Book
import readinglist.domain.ReadingList
import readinglist.domain.ReadingStatus
import readinglist.domain.TagCount
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class JsonReadingListStoreTest {
    @TempDir
    lateinit var directory: Path

    private val start = Instant.parse("2026-12-02T10:00:00.123456789Z")

    @Test
    fun `tag counts stay aligned with book tags across edits and reloads`() {
        val path = directory.resolve("reading-list.json")
        val store = JsonReadingListStore(path)
        val list = ReadingList()
        assertTagCountsMatchBooks(list)

        val kept = list.add("Kept", "Author", listOf("shared", "kept"), start)
        assertTagCountsMatchBooks(list)
        list.changeTags(kept.id, listOf("kept", "fresh"))
        assertTagCountsMatchBooks(list)
        list.add("Doomed", "Author", listOf("shared", "fresh"), start)
        assertTagCountsMatchBooks(list)

        store.save(list)
        val restored = store.load()
        assertTagCountsMatchBooks(restored)

        restored.remove(kept.id)
        assertTagCountsMatchBooks(restored)
    }

    private fun assertTagCountsMatchBooks(list: ReadingList) {
        val fromBooks =
            list
                .readingQueue()
                .flatMap { it.tags }
                .groupingBy { it }
                .eachCount()
                .map { (tag, count) -> TagCount(tag, count) }
                .sortedWith(compareByDescending<TagCount> { it.count }.thenBy { it.tag })
        assertEquals(fromBooks, list.statistics().tagCounts)
    }

    @Test
    fun `loads an empty list from a missing path without creating it`() {
        val path = directory.resolve("new/reading-list.json")

        assertEquals(emptyList<Book>(), JsonReadingListStore(path).load().readingQueue())
        assertFalse(Files.exists(path.parent))
    }

    @Test
    fun `round trip preserves fields ids and rebuilt search and queue indexes`() {
        val path = directory.resolve("new/reading-list.json")
        val list = ReadingList()
        val title = "Caf\u00e9 Almanac"
        val toRead = list.add(title, "Example Author", listOf("Science", "Novel"), start)
        val reading = list.add("Reading", "Author", listOf("Novel"), start.plusSeconds(1))
        val finished = list.add("Finished", "Author", addedAt = start)
        list.changeStatus(reading.id, ReadingStatus.READING)
        list.changeStatus(finished.id, ReadingStatus.READING)
        list.finishReading(finished.id, start.plusSeconds(3))

        JsonReadingListStore(path).save(list)
        val restored = JsonReadingListStore(path).load()

        assertEquals(list.readingQueue(), restored.readingQueue())
        assertEquals(listOf(reading.id, toRead.id, finished.id), restored.readingQueue().map(Book::id))
        assertEquals(listOf(reading.id, toRead.id), restored.findByTag(" NOVEL ").map(Book::id))
        assertEquals(toRead, restored.find(toRead.id))
        assertEquals(start.plusSeconds(3), restored.find(finished.id)?.finishedAt)
        val contents = Files.readString(path)
        assertTrue(contents.contains("\"version\": 1"))
        assertTrue(contents.contains("\"finishedAt\": null"))
        assertTrue(contents.contains(title))
    }

    @Test
    fun `saving again replaces the previous snapshot and leaves no temporary file`() {
        val path = directory.resolve("reading-list.json")
        val store = JsonReadingListStore(path)
        val list = ReadingList()
        val book = list.add("Old", "Author")
        store.save(list)
        assertEquals(listOf(book), store.load().readingQueue())

        list.remove(book.id)
        val replacement = list.add("New", "Author")
        store.save(list)

        assertEquals(listOf(replacement), JsonReadingListStore(path).load().readingQueue())
        assertEquals(listOf(path), Files.list(directory).use { it.toList() })
    }

    @Test
    fun `failed final move preserves the previous bytes and removes the complete temporary snapshot`() {
        val path = directory.resolve("reading-list.json")
        val original = ReadingList().apply { add("Original", "Author") }
        JsonReadingListStore(path).save(original)
        val originalBytes = Files.readAllBytes(path)
        val replacement = ReadingList().apply { add("Replacement", "Author") }
        val moveFailure = IOException("Simulated atomic move failure.")
        val store =
            JsonReadingListStore(path) { temporary, target ->
                assertEquals(path, target)
                assertEquals(directory, temporary.parent)
                assertEquals(replacement.readingQueue(), JsonReadingListStore(temporary).load().readingQueue())
                assertArrayEquals(originalBytes, Files.readAllBytes(target))
                throw moveFailure
            }

        val error = assertThrows(ReadingListStorageException::class.java) { store.save(replacement) }

        assertTrue(error.message.orEmpty().startsWith("Cannot save reading list at $path:"))
        assertSame(moveFailure, error.cause)
        assertArrayEquals(originalBytes, Files.readAllBytes(path))
        assertEquals(listOf(path), Files.list(directory).use { it.toList() })
    }

    @Test
    fun `reports malformed JSON on load and refuses to overwrite it on save`() {
        assertRejectedAndPreserved("""{"version": 1, "books": [""")
    }

    @Test
    fun `rejects missing commas without overwriting the file`() {
        assertRejectedAndPreserved("""{"version":1 "books":[]}""")
    }

    @Test
    fun `rejects duplicate keys without overwriting the file`() {
        assertRejectedAndPreserved("""{"version":7,"version":1,"books":[]}""")
    }

    private fun assertRejectedAndPreserved(contents: String) {
        val path = directory.resolve("reading-list.json")
        val bytes = contents.toByteArray()
        Files.write(path, bytes)
        val store = JsonReadingListStore(path)

        val expected = "Invalid reading list at $path:"
        assertAll(
            "Invalid snapshot",
            { assertTrue(assertThrows(ReadingListStorageException::class.java) { store.load() }.message.orEmpty().startsWith(expected)) },
            {
                val error = assertThrows(ReadingListStorageException::class.java) { store.save(ReadingList()) }
                assertTrue(error.message.orEmpty().startsWith(expected))
            },
            { assertArrayEquals(bytes, Files.readAllBytes(path)) },
        )
        assertEquals(listOf(path), Files.list(directory).use { it.toList() })
    }

    @Test
    fun `rejects unsupported version and missing fields with concrete errors`() {
        assertInvalid("""{"version":7,"books":[]}""", "Unsupported format version 7.")
        assertInvalid("""{"version":1}""", "books")
        assertInvalid(fileWithBook(validRecord.replace(""","finishedAt":null""", "")), "finishedAt")
    }

    @Test
    fun `rejects data that violates timestamps statuses or UUID format`() {
        assertInvalid(fileWithBook(validRecord.replace("to-read", "unknown")), "Unknown reading status: unknown.")
        assertInvalid(fileWithBook(validRecord.replace(start.toString(), "yesterday")), "Invalid addedAt")
        assertInvalid(fileWithBook(validRecord.replace("to-read", "finished")), "completion time")
        assertInvalid(fileWithBook(validRecord.replace("00000000-0000-0000-0000-000000000001", "0-0-0-0-1")), "UUID")
    }

    @Test
    fun `rejects records that would overwrite another book in the aggregate`() {
        assertInvalid(fileWithBook("$validRecord,$validRecord"), "Duplicate book id")
        val newIdRecord = validRecord.replace("000000000001", "000000000002")
        assertInvalid(fileWithBook("$validRecord,$newIdRecord"), "Book already exists")
    }

    @Test
    fun `a directory used as a data file is reported as a read error`() {
        val store = JsonReadingListStore(directory)

        val error = assertThrows(ReadingListStorageException::class.java) { store.load() }

        assertTrue(error.message.orEmpty().startsWith("Cannot read reading list at $directory:"))
        assertTrue(Files.isDirectory(directory))
    }

    private fun assertInvalid(
        contents: String,
        reason: String,
    ) {
        val path = directory.resolve("reading-list.json")
        Files.writeString(path, contents)
        val error = assertThrows(ReadingListStorageException::class.java) { JsonReadingListStore(path).load() }

        assertTrue(error.message.orEmpty().startsWith("Invalid reading list at $path:"))
        assertTrue(error.message.orEmpty().contains(reason), error.message)
        assertEquals(contents, Files.readString(path))
    }

    private fun fileWithBook(records: String): String = """{"version":1,"books":[$records]}"""

    private val validRecord =
        """{"id":"00000000-0000-0000-0000-000000000001","title":"Book","author":"Author","tags":[],"status":"to-read","addedAt":"$start","finishedAt":null}"""
}
