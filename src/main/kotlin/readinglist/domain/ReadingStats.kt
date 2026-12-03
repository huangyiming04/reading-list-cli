package readinglist.domain

data class TagCount(
    val tag: String,
    val count: Int,
)

/**
 * Whole-list counts for reporting.
 *
 * [tagCounts] arrives sorted by count descending and then by [TagCount.tag] ascending,
 * so callers may print it directly. [total] is derived from [countsByStatus] instead of
 * stored, so it cannot drift away from the counts it summarizes.
 */
data class ReadingStats(
    val countsByStatus: Map<ReadingStatus, Int>,
    val tagCounts: List<TagCount>,
) {
    val total: Int
        get() = countsByStatus.values.sum()
}
