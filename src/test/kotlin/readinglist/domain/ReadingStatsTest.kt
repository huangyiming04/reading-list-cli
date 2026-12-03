package readinglist.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant

internal class ReadingStatsTest {
    private val start = Instant.parse("2020-01-01T09:00:00Z")
    private val list = ReadingList()

    @Test
    fun `an empty list still reports every status as zero with no tags`() {
        val stats = list.statistics()

        assertEquals(0, stats.total)
        assertEquals(ReadingStatus.entries.associateWith { 0 }, stats.countsByStatus)
        assertEquals(emptyList<TagCount>(), stats.tagCounts)
    }

    @Test
    fun `status counts and total follow the reading queue after mutations`() {
        list.add("Waiting", "Writer", addedAt = start)
        val active = list.add("Active", "Writer", addedAt = start)
        val complete = list.add("Complete", "Writer", addedAt = start)
        val removed = list.add("Removed", "Writer", addedAt = start)
        list.remove(removed.id)
        list.changeStatus(active.id, ReadingStatus.READING)
        list.changeStatus(complete.id, ReadingStatus.READING)
        list.finishReading(complete.id, start.plusSeconds(1))

        val stats = list.statistics()

        assertEquals(3, stats.total)
        assertEquals(
            mapOf(ReadingStatus.TO_READ to 1, ReadingStatus.READING to 1, ReadingStatus.FINISHED to 1),
            stats.countsByStatus,
        )
    }

    @Test
    fun `tag counts rank by count then name even when insertion order is reversed`() {
        list.add("First", "Writer", listOf("classic", "zulu"), start)
        list.add("Second", "Writer", listOf("classic", "bravo"), start)
        list.add("Third", "Writer", listOf("classic"), start)

        val stats = list.statistics()

        assertEquals(3, stats.total)
        assertEquals(listOf(TagCount("classic", 3), TagCount("bravo", 1), TagCount("zulu", 1)), stats.tagCounts)
    }

    @Test
    fun `tag counts follow edits and removals`() {
        val kept = list.add("Kept", "Writer", listOf("shared", "kept"), start)
        val edited = list.add("Edited", "Writer", listOf("shared"), start)
        val removed = list.add("Removed", "Writer", listOf("shared", "gone"), start)

        list.changeTags(edited.id, listOf("fresh"))
        list.remove(removed.id)

        assertEquals(
            listOf(TagCount("fresh", 1), TagCount("kept", 1), TagCount("shared", 1)),
            list.statistics().tagCounts,
        )
        assertEquals(kept, list.find(kept.id))
    }
}
