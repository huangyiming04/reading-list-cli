package readinglist.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class ReadingListTest {
    private val start = Instant.parse("2026-12-02T10:00:00Z")
    private val list = ReadingList()

    @Test
    fun `adding a book validates and normalizes its fields`() {
        val suppliedTags = mutableListOf(" Fiction ", "fiction", " HISTORY ")
        val book = list.add(" A Book ", " An Author ", suppliedTags, start)

        suppliedTags.clear()
        assertEquals("A Book", book.title)
        assertEquals("An Author", book.author)
        assertEquals(setOf("fiction", "history"), book.tags)
        assertEquals(start, book.addedAt)
        assertEquals(ReadingStatus.TO_READ, book.status)
        assertNull(book.finishedAt)
        assertEquals(book, list.find(book.id))
    }

    @Test
    fun `blank titles authors and tags are refused without changing the queue`() {
        assertEquals(
            "Title must not be blank.",
            assertThrows(IllegalArgumentException::class.java) { list.add(" \t", "Author") }.message,
        )
        assertEquals(
            "Author must not be blank.",
            assertThrows(IllegalArgumentException::class.java) { list.add("Book", "\n") }.message,
        )
        assertEquals(
            "Tags must not be blank.",
            assertThrows(IllegalArgumentException::class.java) { list.add("Book", "Author", listOf(" ")) }.message,
        )
        assertEquals(emptyList<Book>(), list.readingQueue())
    }

    @Test
    fun `duplicate title and author are refused but the title alone is not unique`() {
        val original = list.add("Book", "Author", addedAt = start)

        assertEquals(
            "Book already exists: book by AUTHOR.",
            assertThrows(IllegalArgumentException::class.java) { list.add(" book ", "AUTHOR") }.message,
        )
        val otherAuthor = list.add("Book", "Other Author", addedAt = start)
        assertNotEquals(original.id, otherAuthor.id)
        assertEquals(original, list.remove(original.id))
        val replacement = list.add("BOOK", "author", addedAt = start)
        assertNotEquals(original.id, replacement.id)
        assertEquals(setOf(replacement.id, otherAuthor.id), list.readingQueue().map(Book::id).toSet())
    }

    @Test
    fun `duplicate detection and tag lookup compare lowercase forms rather than folding sigma variants`() {
        val uppercase = "\u039f\u03a3"
        val finalSigma = "\u03bf\u03c2"
        val regularSigma = "\u03bf\u03c3"
        val original = list.add(uppercase, "Author", listOf(uppercase))

        assertThrows(IllegalArgumentException::class.java) { list.add(finalSigma, "Author") }
        val distinct = list.add(regularSigma, "Author", listOf(regularSigma))

        assertEquals(setOf(finalSigma), original.tags)
        assertEquals(listOf(original), list.findByTag(" $uppercase "))
        assertEquals(listOf(original), list.findByTag(finalSigma))
        assertEquals(listOf(distinct), list.findByTag(regularSigma))
    }

    @Test
    fun `status changes advance one step and preserve id and completion time on retries`() {
        val book = list.add("Book", "Author", addedAt = start)
        val started = list.changeStatus(book.id, ReadingStatus.READING)
        val finishedAt = start.plusSeconds(2)
        val finished = list.finishReading(book.id, finishedAt)

        assertEquals(ReadingStatus.READING, started.status)
        assertNull(started.finishedAt)
        assertEquals(book.id, finished.id)
        assertEquals(book.addedAt, finished.addedAt)
        assertEquals(finishedAt, finished.finishedAt)
        assertEquals(finished, list.finishReading(book.id, start.plusSeconds(3)))
        assertEquals(finished, list.find(book.id))
    }

    @Test
    fun `skips reversals and completion before addition are refused`() {
        val book = list.add("Book", "Author", addedAt = start)

        assertThrows(IllegalArgumentException::class.java) { list.changeStatus(book.id, ReadingStatus.FINISHED) }
        assertEquals(book, list.find(book.id))
        val started = list.changeStatus(book.id, ReadingStatus.READING)
        assertThrows(IllegalArgumentException::class.java) {
            list.finishReading(book.id, start.minusSeconds(1))
        }
        assertEquals(started, list.find(book.id))
        assertThrows(IllegalArgumentException::class.java) { list.changeStatus(book.id, ReadingStatus.TO_READ) }
        val finished = list.finishReading(book.id, start)
        assertThrows(IllegalArgumentException::class.java) { list.changeStatus(book.id, ReadingStatus.READING) }
        assertEquals(listOf(finished), list.readingQueue())
    }

    @Test
    fun `requesting the finished state records a completion time by default`() {
        val book = list.add("Book", "Author", addedAt = Instant.EPOCH)
        list.changeStatus(book.id, ReadingStatus.READING)

        val finished = list.changeStatus(book.id, ReadingStatus.FINISHED)

        assertEquals(ReadingStatus.FINISHED, finished.status)
        assertTrue(requireNotNull(finished.finishedAt) >= book.addedAt)
    }

    @Test
    fun `unknown ids can be looked up but cannot be mutated`() {
        val id = UUID.randomUUID()
        val expected = "No book with id $id."

        assertNull(list.find(id))
        assertEquals(
            expected,
            assertThrows(NoSuchElementException::class.java) { list.changeStatus(id, ReadingStatus.READING) }.message,
        )
        assertEquals(expected, assertThrows(NoSuchElementException::class.java) { list.changeTags(id, emptyList()) }.message)
        assertEquals(expected, assertThrows(NoSuchElementException::class.java) { list.remove(id) }.message)
    }

    @Test
    fun `tag lookups reflect edits and removals without losing other matches`() {
        val first = list.add("First", "Author", listOf("shared", "old"), start)
        val second = list.add("Second", "Author", listOf("Shared"), start.plusSeconds(1))

        assertEquals(listOf(first, second), list.findByTag(" SHARED "))
        assertThrows(IllegalArgumentException::class.java) { list.changeTags(first.id, listOf(" ")) }
        assertEquals(listOf(first), list.findByTag("old"))
        val edited = list.changeTags(first.id, listOf(" NEW ", "new"))
        assertEquals(first.id, edited.id)
        assertEquals(setOf("new"), edited.tags)
        assertEquals(listOf(edited, second), list.readingQueue())
        assertEquals(listOf(edited), list.findByTag("new"))
        assertEquals(emptyList<Book>(), list.findByTag("old"))
        assertEquals(listOf(second), list.findByTag("shared"))
        list.remove(second.id)
        assertEquals(emptyList<Book>(), list.findByTag("shared"))
        assertNull(list.find(second.id))
    }

    @Test
    fun `queue orders by status then join time then id and reorders on a status change`() {
        val newer = list.add("New", "Author", addedAt = start.plusSeconds(1))
        val older = list.add("Old", "Author", addedAt = start)
        val tied = list.add("Tie", "Author", addedAt = start)
        val oldest = listOf(older.id, tied.id).sorted()

        assertEquals(oldest + newer.id, list.readingQueue().map(Book::id))
        val reading = list.changeStatus(older.id, ReadingStatus.READING)
        assertEquals(listOf(reading.id, tied.id, newer.id), list.readingQueue().map(Book::id))
        val finished = list.finishReading(older.id, older.addedAt)
        assertEquals(listOf(tied, newer, finished), list.readingQueue())
        list.remove(older.id)
        assertEquals(listOf(tied.id, newer.id), list.readingQueue().map(Book::id))
    }

    @Test
    fun `restoration rejects duplicate ids before they can enter the indexes`() {
        val book = list.add("Book", "Author", addedAt = start)
        val duplicateId = Book.restore(book.id, "Another", "Author", emptyList(), ReadingStatus.TO_READ, start, null)

        assertEquals(
            "Duplicate book id ${book.id}.",
            assertThrows(IllegalArgumentException::class.java) { ReadingList.restore(listOf(book, duplicateId)) }.message,
        )
    }
}
