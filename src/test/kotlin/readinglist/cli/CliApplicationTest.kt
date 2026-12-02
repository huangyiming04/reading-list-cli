package readinglist.cli

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import readinglist.domain.Book
import readinglist.domain.ReadingList
import readinglist.domain.ReadingStatus
import readinglist.storage.JsonReadingListStore
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

internal class CliApplicationTest {
    @TempDir
    lateinit var directory: Path

    private val path: Path get() = directory.resolve("reading-list.json")
    private val earlier = Instant.parse("2026-12-02T09:00:00Z")

    @Test
    fun `add list show and remove persist across invocations`() {
        val added = invoke("add", "The Lantern Archive", "--author", "Example Author", "--tag", " SF ", "--tag", "classic")
        val id = UUID.fromString(added.stdout.trimEnd())
        assertEquals(Result(0, "$id\n", ""), added)

        val saved = requireNotNull(JsonReadingListStore(path).load().find(id))
        val details =
            """
            ID: $id
            Title: The Lantern Archive
            Author: Example Author
            Status: to-read
            Tags: classic, sf
            Added: ${saved.addedAt}
            Finished: -
            """.trimIndent() + "\n"

        assertEquals(Result(0, "$id | to-read | The Lantern Archive | Example Author\n", ""), invoke("list"))
        assertEquals(Result(0, details, ""), invoke("show", id.toString()))
        assertEquals(Result(0, details, ""), invoke("remove", id.toString().take(4)))
        assertEquals(Result(0, "No books found.\n", ""), invoke("list"))
    }

    @Test
    fun `list keeps queue order and combines status and tag options`() {
        val list = ReadingList()
        val waiting = list.add("Waiting", "Writer", listOf("classic"), earlier)
        val complete = list.add("Complete", "Writer", listOf("classic"), earlier)
        val active = list.add("Active", "Writer", listOf("work"), earlier.plusSeconds(1))
        val completedAt = earlier.plusSeconds(2)
        list.changeStatus(active.id, ReadingStatus.READING)
        list.changeStatus(complete.id, ReadingStatus.READING)
        list.finishReading(complete.id, completedAt)
        JsonReadingListStore(path).save(list)

        val waitingLine = "${waiting.id} | to-read | Waiting | Writer\n"
        val completeLine = "${complete.id} | finished | Complete | Writer\n"
        val activeLine = "${active.id} | reading | Active | Writer\n"
        assertEquals(Result(0, activeLine + waitingLine + completeLine, ""), invoke("list"))
        assertEquals(Result(0, waitingLine + completeLine, ""), invoke("list", "--tag", " CLASSIC "))
        assertEquals(Result(0, completeLine, ""), invoke("list", "--status", "FINISHED", "--tag", "classic"))
        assertEquals(Result(0, "No books found.\n", ""), invoke("list", "--status", "reading", "--tag", "classic"))
        val shown = invoke("show", complete.id.toString())
        assertEquals(0, shown.exit)
        assertEquals("", shown.stderr)
        assertTrue(shown.stdout.endsWith("Finished: $completedAt\n"))
    }

    @Test
    fun `list and show escape separators and control characters from an existing snapshot`() {
        val list = ReadingList()
        val book =
            list.add(
                "Line\nBreak | slash\\n\u2028More",
                "Name\rAlias\t\u001b\u007f\u0085|",
                listOf("tag\nline|"),
                earlier,
            )
        JsonReadingListStore(path).save(list)
        val savedBytes = Files.readAllBytes(path)
        val title = """Line\nBreak \u007c slash\\n\u2028More"""
        val author = """Name\rAlias\t\u001b\u007f\u0085\u007c"""

        assertEquals(Result(0, "${book.id} | to-read | $title | $author\n", ""), invoke("list"))
        val details =
            """
            ID: ${book.id}
            Title: $title
            Author: $author
            Status: to-read
            Tags: tag\nline\u007c
            Added: $earlier
            Finished: -
            """.trimIndent() + "\n"
        assertEquals(Result(0, details, ""), invoke("show", book.id.toString()))
        assertArrayEquals(savedBytes, Files.readAllBytes(path))
    }

    @Test
    fun `ambiguous prefixes list stable candidates and never remove either book`() {
        val first = book("abcd1111-0000-4000-8000-000000000001", "First", earlier.plusSeconds(1))
        val second = book("abcd2222-0000-4000-8000-000000000002", "Second")
        val list = ReadingList.restore(listOf(first, second))
        assertEquals(listOf(second, first), list.readingQueue())
        JsonReadingListStore(path).save(list)
        val savedBytes = Files.readAllBytes(path)
        val error = "Error: Ambiguous book ID 'abcd': ${first.id} (First), ${second.id} (Second)\n"

        for (command in listOf("show", "remove")) {
            assertEquals(Result(2, "", error), invoke(command, "ABCD"))
        }
        assertArrayEquals(savedBytes, Files.readAllBytes(path))

        val exact = invoke("show", first.id.toString().uppercase())
        assertEquals(0, exact.exit)
        assertEquals("", exact.stderr)
        assertTrue(exact.stdout.startsWith("ID: ${first.id}\nTitle: First\n"))
        assertTrue(exact.stdout.contains("\nTags: -\n"))
        assertEquals(exact, invoke("show", "ABCD1"))
    }

    @Test
    fun `help and usage errors use different streams without opening the store`() {
        val unavailable = { error("Help and invalid commands must not open the store.") }
        val help = invoke("--help", openStore = unavailable)
        assertEquals(0, help.exit)
        assertEquals("", help.stderr)
        assertTrue(help.stdout.startsWith("Usage: reading-list-cli <command> [arguments]\n"))
        assertTrue(help.stdout.contains("\n  remove <id>\n"))
        assertEquals(Result(1, "", "Error: A command is required.\n" + help.stdout), invoke(openStore = unavailable))
        assertEquals(Result(0, "Usage: reading-list-cli remove <id>\n", ""), invoke("remove", "--help", openStore = unavailable))
        assertFalse(Files.exists(path))
    }

    @Test
    fun `invalid storage path is an operation error without a stack trace`() {
        val result = invoke("list", openStore = { JsonReadingListStore(Path.of("bad\u0000path")) })

        assertEquals(2, result.exit)
        assertEquals("", result.stdout)
        assertTrue(result.stderr.startsWith("Error: "))
        assertEquals(
            1,
            result.stderr
                .trimEnd()
                .lines()
                .size,
        )
    }

    @Test
    fun `missing command arguments print the relevant usage and never write data`() {
        assertEquals(
            Result(
                1,
                "",
                "Error: Missing required option: --author\nUsage: reading-list-cli add <title> --author <author> [--tag <tag>]...\n",
            ),
            invoke("add", "Title"),
        )
        assertEquals(Result(1, "", "Error: Missing <id>.\nUsage: reading-list-cli remove <id>\n"), invoke("remove"))
        assertFalse(Files.exists(path))
    }

    @Test
    fun `missing targets and rejected changes are operation errors`() {
        val existing = book("cafe1111-0000-4000-8000-000000000001", "Existing")
        JsonReadingListStore(path).save(ReadingList.restore(listOf(existing)))
        val savedBytes = Files.readAllBytes(path)
        val absent = "00000000-0000-4000-8000-000000000000"

        assertEquals(Result(2, "", "Error: No book matches ID: $absent\n"), invoke("show", absent))
        assertEquals(Result(2, "", "Error: No book matches ID: bbbb\n"), invoke("remove", "bbbb"))
        assertEquals(
            Result(2, "", "Error: Book already exists: existing by writer.\n"),
            invoke("add", "existing", "--author", "writer"),
        )
        assertArrayEquals(savedBytes, Files.readAllBytes(path))
    }

    @Test
    fun `a failed replacement after loading prints no result and preserves the original bytes`() {
        val original = book("abcd1111-0000-4000-8000-000000000001", "Original")
        JsonReadingListStore(path).save(ReadingList.restore(listOf(original)))
        val savedBytes = Files.readAllBytes(path)
        val store =
            JsonReadingListStore(path) { temporary, target ->
                assertEquals(path, target)
                assertTrue(JsonReadingListStore(temporary).load().readingQueue().isEmpty())
                throw IOException("Simulated move failure.")
            }

        val result = invoke("remove", original.id.toString(), openStore = { store })

        assertEquals(Result(2, "", "Error: Cannot save reading list at $path: Simulated move failure.\n"), result)
        assertArrayEquals(savedBytes, Files.readAllBytes(path))
    }

    @Test
    fun `a storage failure produces no result and leaves the snapshot alone`() {
        val bytes = """{"version":1 "books":[]}""".toByteArray()
        Files.write(path, bytes)

        val result = invoke("add", "Title", "--author", "Writer")

        assertEquals(2, result.exit)
        assertEquals("", result.stdout)
        assertTrue(result.stderr.startsWith("Error: Invalid reading list at $path:"))
        assertArrayEquals(bytes, Files.readAllBytes(path))
    }

    private fun book(
        id: String,
        title: String,
        addedAt: Instant = earlier,
    ): Book = Book.restore(UUID.fromString(id), title, "Writer", emptyList(), ReadingStatus.TO_READ, addedAt, null)

    private fun invoke(
        vararg args: String,
        openStore: () -> JsonReadingListStore = { JsonReadingListStore(path) },
    ): Result {
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        val exit =
            PrintStream(stdout, false, Charsets.UTF_8).use { output ->
                PrintStream(stderr, false, Charsets.UTF_8).use { error ->
                    runCli(args.toList(), output, error, openStore)
                }
            }
        return Result(exit, stdout.text(), stderr.text())
    }

    private fun ByteArrayOutputStream.text(): String = toString(Charsets.UTF_8).replace("\r\n", "\n")

    private data class Result(
        val exit: Int,
        val stdout: String,
        val stderr: String,
    )
}
