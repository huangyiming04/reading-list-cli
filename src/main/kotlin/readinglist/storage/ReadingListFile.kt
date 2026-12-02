package readinglist.storage

import kotlinx.serialization.Serializable
import readinglist.domain.Book
import readinglist.domain.ReadingStatus
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

@Serializable
internal data class ReadingListFile(
    val version: Int,
    val books: List<BookRecord>,
)

@Serializable
internal data class BookRecord(
    val id: String,
    val title: String,
    val author: String,
    val tags: List<String>,
    val status: String,
    val addedAt: String,
    val finishedAt: String?,
) {
    fun toBook(): Book {
        val uuid = UUID.fromString(id)
        require(uuid.toString() == id) { "Book id must use canonical UUID format: $id." }
        return Book.restore(
            id = uuid,
            title = title,
            author = author,
            tags = tags,
            status =
                when (status) {
                    "to-read" -> ReadingStatus.TO_READ
                    "reading" -> ReadingStatus.READING
                    "finished" -> ReadingStatus.FINISHED
                    else -> throw IllegalArgumentException("Unknown reading status: $status.")
                },
            addedAt = parseInstant(addedAt, "addedAt"),
            finishedAt = finishedAt?.let { parseInstant(it, "finishedAt") },
        )
    }

    private fun parseInstant(
        value: String,
        field: String,
    ): Instant =
        try {
            Instant.parse(value)
        } catch (error: DateTimeParseException) {
            throw IllegalArgumentException("Invalid $field for book $id: $value.", error)
        }

    companion object {
        fun fromBook(book: Book): BookRecord =
            BookRecord(
                id = book.id.toString(),
                title = book.title,
                author = book.author,
                tags = book.tags.sorted(),
                status =
                    when (book.status) {
                        ReadingStatus.TO_READ -> "to-read"
                        ReadingStatus.READING -> "reading"
                        ReadingStatus.FINISHED -> "finished"
                    },
                addedAt = book.addedAt.toString(),
                finishedAt = book.finishedAt?.toString(),
            )
    }
}
