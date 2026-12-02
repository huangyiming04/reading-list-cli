package readinglist.domain

enum class ReadingStatus(
    internal val queueOrder: Int,
) {
    TO_READ(1),
    READING(0),
    FINISHED(2),
    ;

    internal fun canMoveTo(next: ReadingStatus): Boolean =
        when (this) {
            TO_READ -> next == READING
            READING -> next == FINISHED
            FINISHED -> false
        }
}
