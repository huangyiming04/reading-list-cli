package readinglist.domain

import java.time.Instant
import java.util.Collections
import java.util.UUID

@ConsistentCopyVisibility
data class Book private constructor(
    val id: UUID,
    val title: String,
    val author: String,
    val tags: Set<String>,
    val status: ReadingStatus,
    val addedAt: Instant,
    val finishedAt: Instant?,
) {
    internal fun withStatus(
        next: ReadingStatus,
        completionTime: Instant?,
    ): Book {
        if (next == status) return this

        require(status.canMoveTo(next)) { "Cannot change book $id from $status to $next." }
        require(completionTime == null || completionTime >= addedAt) { "Completion cannot predate the addition of book $id." }
        return copy(status = next, finishedAt = completionTime)
    }

    internal fun withTags(tags: Iterable<String>): Book = copy(tags = normalizeTags(tags))

    companion object {
        fun restore(
            id: UUID,
            title: String,
            author: String,
            tags: Iterable<String>,
            status: ReadingStatus,
            addedAt: Instant,
            finishedAt: Instant?,
        ): Book {
            require(title.isNotBlank()) { "Title must not be blank." }
            require(author.isNotBlank()) { "Author must not be blank." }
            require((status == ReadingStatus.FINISHED) == (finishedAt != null)) {
                "Only a finished book must have a completion time."
            }
            require(finishedAt == null || finishedAt >= addedAt) { "Completion cannot predate addition." }
            return Book(id, title.trim(), author.trim(), normalizeTags(tags), status, addedAt, finishedAt)
        }

        internal fun normalizeTag(tag: String): String = tag.trim().lowercase()

        private fun normalizeTags(tags: Iterable<String>): Set<String> {
            val normalized = tags.mapTo(linkedSetOf(), ::normalizeTag)
            require("" !in normalized) { "Tags must not be blank." }
            return Collections.unmodifiableSet(normalized)
        }
    }
}
