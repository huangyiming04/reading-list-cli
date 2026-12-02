package readinglist.domain

import java.time.Instant
import java.util.TreeSet
import java.util.UUID

class ReadingList {
    private val booksById = mutableMapOf<UUID, Book>()
    private val bookKeys = mutableSetOf<Pair<String, String>>()
    private val idsByTag = mutableMapOf<String, MutableSet<UUID>>()
    private val queue = TreeSet(queueOrder)

    fun add(
        title: String,
        author: String,
        tags: Iterable<String> = emptyList(),
        addedAt: Instant = Instant.now(),
    ): Book =
        Book
            .restore(UUID.randomUUID(), title, author, tags, ReadingStatus.TO_READ, addedAt, null)
            .also(::insert)

    fun find(id: UUID): Book? = booksById[id]

    fun changeStatus(
        id: UUID,
        status: ReadingStatus,
    ): Book = if (status == ReadingStatus.FINISHED) finishReading(id) else updateStatus(id, status, null)

    fun finishReading(
        id: UUID,
        finishedAt: Instant = Instant.now(),
    ): Book = updateStatus(id, ReadingStatus.FINISHED, finishedAt)

    fun changeTags(
        id: UUID,
        tags: Iterable<String>,
    ): Book {
        val current = requireBook(id)
        return replace(current, current.withTags(tags))
    }

    fun remove(id: UUID): Book {
        val book = requireBook(id)
        booksById.remove(id)
        bookKeys.remove(duplicateKey(book))
        queue.remove(book)
        unindexTags(book)
        return book
    }

    // Use only the matching IDs for tag lookup, then order the matches like the reading queue.
    fun findByTag(tag: String): List<Book> =
        idsByTag[Book.normalizeTag(tag)]
            .orEmpty()
            .map(booksById::getValue)
            .sortedWith(queueOrder)

    // The tree keeps queue order across mutations, so listing does not sort the whole collection.
    fun readingQueue(): List<Book> = queue.toList()

    // Status counts walk the queue. Tag counts read the sizes of the inverted index groups,
    // so statistics never re-scan every book's tags.
    fun statistics(): ReadingStats {
        val countsByStatus = ReadingStatus.entries.associateWithTo(linkedMapOf()) { 0 }
        for (book in queue) {
            countsByStatus[book.status] = countsByStatus.getValue(book.status) + 1
        }
        val tagCounts =
            idsByTag.entries
                .map { (tag, ids) -> TagCount(tag, ids.size) }
                .sortedWith(compareByDescending<TagCount> { it.count }.thenBy { it.tag })
        return ReadingStats(countsByStatus, tagCounts)
    }

    private fun updateStatus(
        id: UUID,
        status: ReadingStatus,
        completionTime: Instant?,
    ): Book {
        val current = requireBook(id)
        return replace(current, current.withStatus(status, completionTime))
    }

    private fun requireBook(id: UUID): Book = find(id) ?: throw NoSuchElementException("No book with id $id.")

    private fun insert(book: Book) {
        require(book.id !in booksById) { "Duplicate book id ${book.id}." }
        require(bookKeys.add(duplicateKey(book))) { "Book already exists: ${book.title} by ${book.author}." }
        booksById[book.id] = book
        queue.add(book)
        indexTags(book)
    }

    private fun replace(
        current: Book,
        updated: Book,
    ): Book {
        if (updated == current) return current

        queue.remove(current)
        queue.add(updated)
        booksById[updated.id] = updated
        if (current.tags != updated.tags) {
            // This gate is where the inverted index is kept in step with the book's tags.
            unindexTags(current)
            indexTags(updated)
        }
        return updated
    }

    private fun indexTags(book: Book) {
        for (tag in book.tags) {
            idsByTag.getOrPut(tag, ::mutableSetOf).add(book.id)
        }
    }

    private fun unindexTags(book: Book) {
        for (tag in book.tags) {
            val ids = idsByTag.getValue(tag)
            ids.remove(book.id)
            if (ids.isEmpty()) idsByTag.remove(tag)
        }
    }

    companion object {
        private val queueOrder = compareBy<Book>({ it.status.queueOrder }, { it.addedAt }, { it.id })

        fun restore(books: Iterable<Book>): ReadingList = ReadingList().apply { books.forEach(::insert) }

        private fun duplicateKey(book: Book): Pair<String, String> = book.title.lowercase() to book.author.lowercase()
    }
}
