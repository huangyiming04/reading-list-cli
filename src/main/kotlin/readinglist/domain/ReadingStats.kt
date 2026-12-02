package readinglist.domain

data class TagCount(
    val tag: String,
    val count: Int,
)

data class ReadingStats(
    val total: Int,
    val countsByStatus: Map<ReadingStatus, Int>,
    val tagCounts: List<TagCount>,
)
