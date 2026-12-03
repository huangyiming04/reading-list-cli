package readinglist.cli

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import readinglist.domain.Book
import readinglist.domain.ReadingList
import readinglist.domain.ReadingStats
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
    private val earlier = Instant.parse("2020-01-01T09:00:00Z")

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
    fun `progress changes reorder the queue by status then addition time and UUID`() {
        val older = book("eeee1000-0000-4000-8000-000000000001", "Older", earlier)
        val waitingA = book("cccc1000-0000-4000-8000-000000000002", "Waiting A", earlier.plusSeconds(1))
        val waitingB = book("dddd1000-0000-4000-8000-000000000003", "Waiting B", waitingA.addedAt)
        val newer = book("aaaa1000-0000-4000-8000-000000000004", "Newer", earlier.plusSeconds(2))
        val active = book("bbbb1000-0000-4000-8000-000000000005", "Active", earlier.plusSeconds(3))
        val initial = listOf(active, waitingB, newer, older, waitingA)
        JsonReadingListStore(path).save(ReadingList.restore(initial))

        val before = listOf(older, waitingA, waitingB, newer, active).joinToString("") { row(it) }
        assertEquals(Result(0, before, ""), invoke("list"))
        for (book in listOf(older, newer, active)) {
            val started = invoke("start", book.id.toString().take(4))
            assertEquals(0, started.exit, started.stderr)
            assertEquals("", started.stderr)
            assertTrue(started.stdout.contains("\nStatus: reading\n"))
        }
        for (book in listOf(newer, older)) {
            val finished = invoke("finish", book.id.toString())
            assertEquals(0, finished.exit, finished.stderr)
            assertEquals("", finished.stderr)
            assertTrue(finished.stdout.contains("\nStatus: finished\n"))
            val saved = requireNotNull(JsonReadingListStore(path).load().find(book.id))
            assertTrue(requireNotNull(saved.finishedAt) >= book.addedAt)
        }
        val after = row(active, "reading") + row(waitingA) + row(waitingB) + row(older, "finished") + row(newer, "finished")
        assertEquals(Result(0, after, ""), invoke("list"))
    }

    @Test
    fun `repeating start or finish succeeds without rewriting the snapshot or completion time`() {
        val original = book("abcd1111-0000-4000-8000-000000000001", "Original")
        JsonReadingListStore(path).save(ReadingList.restore(listOf(original)))

        for (command in listOf("start", "finish")) {
            val changed = invoke(command, "abcd")
            assertEquals(0, changed.exit, changed.stderr)
            assertEquals("", changed.stderr)
            val bytes = addTrailingWhitespace()

            assertEquals(changed, invoke(command, "abcd"))
            assertArrayEquals(bytes, Files.readAllBytes(path))
        }
        assertTrue(invoke("show", "abcd").stdout.contains("\nStatus: finished\n"))
    }

    @Test
    fun `illegal progress reports the current status and next step without writing`() {
        val book = book("abcd1111-0000-4000-8000-000000000001", "Original")
        JsonReadingListStore(path).save(ReadingList.restore(listOf(book)))
        val waiting = Files.readAllBytes(path)

        assertEquals(
            Result(2, "", "Error: Cannot move book ${book.id} from to-read to finished. Run 'start ${book.id}' first.\n"),
            invoke("finish", "abcd"),
        )
        assertArrayEquals(waiting, Files.readAllBytes(path))
        assertEquals(0, invoke("start", "abcd").exit)
        assertEquals(0, invoke("finish", "abcd").exit)
        val complete = Files.readAllBytes(path)

        assertEquals(
            Result(2, "", "Error: Cannot move book ${book.id} from finished to reading. No further progress is allowed.\n"),
            invoke("start", "abcd"),
        )
        assertArrayEquals(complete, Files.readAllBytes(path))
    }

    @Test
    fun `retag persists updated tags without disturbing other tag memberships`() {
        val list = ReadingList()
        val changed = list.add("To Retag", "Writer", listOf("old", "fiction", "conflict"), earlier)
        val unaffected = list.add("Other", "Writer", listOf("old", "reference"), earlier.plusSeconds(1))
        JsonReadingListStore(path).save(list)
        val id = changed.id.toString()
        val original = addTrailingWhitespace()

        for (options in listOf(listOf("--add", " FICTION "), listOf("--remove", "missing"))) {
            val noOp = invoke("retag", id, *options.toTypedArray())
            assertEquals(0, noOp.exit)
            assertEquals("", noOp.stderr)
            assertTrue(noOp.stdout.contains("\nTags: conflict, fiction, old\n"))
            assertArrayEquals(original, Files.readAllBytes(path))
        }

        val edited = invoke("retag", id, "--add", " NEW ", "CONFLICT", "--remove", "OLD", "conflict")
        assertEquals(0, edited.exit)
        assertEquals("", edited.stderr)
        assertTrue(edited.stdout.contains("\nTags: fiction, new\n"))
        assertEquals(Result(0, row(unaffected), ""), invoke("list", "--tag", "old"))
        assertEquals(Result(0, row(changed), ""), invoke("list", "--tag", "new"))
        assertEquals(Result(0, "No books found.\n", ""), invoke("list", "--tag", "conflict"))

        val updatedList = JsonReadingListStore(path).load()
        val queued = updatedList.readingQueue().first()
        assertEquals(setOf("fiction", "new"), queued.tags)
        assertEquals(unaffected, updatedList.readingQueue().last())
    }

    @Test
    fun `retag gives removal priority in either option order`() {
        val list = ReadingList()
        val original = list.add("Original", "Writer", listOf("x", "keep"), earlier)
        val store = JsonReadingListStore(path)
        store.save(list)
        val snapshot = Files.readAllBytes(path)
        val id = original.id.toString()
        val orders = listOf(listOf("--add", "x", "--remove", "x"), listOf("--remove", "x", "--add", "x"))

        val outcomes =
            orders.map { options ->
                Files.write(path, snapshot)
                val edited = invoke("retag", id, *options.toTypedArray())
                assertEquals(0, edited.exit, edited.stderr)
                assertEquals("", edited.stderr)
                requireNotNull(store.load().find(original.id)).tags
            }

        assertEquals(listOf(setOf("keep"), setOf("keep")), outcomes)
    }

    @Test
    fun `remove only persists deletion of a normalized multiword tag`() {
        val list = ReadingList()
        val original = list.add("Original", "Writer", listOf("science fiction", "keep"), earlier)
        val store = JsonReadingListStore(path)
        store.save(list)
        assertEquals(Result(0, row(original), ""), invoke("list", "--tag", "science fiction"))

        val edited = invoke("retag", original.id.toString(), "--remove", " SCIENCE FICTION ")

        assertEquals(0, edited.exit, edited.stderr)
        assertEquals("", edited.stderr)
        assertTrue(edited.stdout.contains("\nTags: keep\n"))
        assertEquals(Result(0, "No books found.\n", ""), invoke("list", "--tag", "science fiction"))
        val reloaded = store.load()
        assertEquals(setOf("keep"), reloaded.find(original.id)?.tags)
        assertEquals(emptyList<Book>(), reloaded.findByTag("science fiction"))
    }

    @Test
    fun `search matches substrings in title or author in queue order and does not search tags`() {
        val list = ReadingList()
        val byTitle = list.add("Field Atlas", "Writer", addedAt = earlier)
        val byAuthor = list.add("Ocean Plan", "Atlas Group", addedAt = earlier.plusSeconds(1))
        list.add("Plain", "Writer", listOf("atlas"), earlier)
        list.changeStatus(byAuthor.id, ReadingStatus.READING)
        JsonReadingListStore(path).save(list)

        assertEquals(Result(0, row(byAuthor, "reading") + row(byTitle), ""), invoke("search", "tLa"))
        assertEquals(Result(0, "No books found.\n", ""), invoke("search", "missing"))
        assertEquals(Result(1, "", "Error: Missing <text>.\nUsage: reading-list-cli search <text>\n"), invoke("search"))
    }

    @Test
    fun `finished and fiction filters preserve queue order and exclude single matches`() {
        val older = book("eeee1000-0000-4000-8000-000000000001", "Older Tale", earlier, listOf("fiction"))
        val newer = book("aaaa1000-0000-4000-8000-000000000002", "Newer Tale", earlier.plusSeconds(1), listOf("fiction"))
        val finishedOnly = book("bbbb1000-0000-4000-8000-000000000003", "A Reference", earlier, listOf("reference"))
        val fictionOnly = book("cccc1000-0000-4000-8000-000000000004", "Unread Tale", earlier, listOf("fiction"))
        val list = ReadingList.restore(listOf(newer, finishedOnly, older, fictionOnly))
        for (book in listOf(newer, finishedOnly, older)) {
            list.changeStatus(book.id, ReadingStatus.READING)
            list.finishReading(book.id, book.addedAt)
        }
        JsonReadingListStore(path).save(list)

        assertEquals(
            Result(0, row(older, "finished") + row(newer, "finished"), ""),
            invoke("list", "--status", "finished", "--tag", "fiction"),
        )
    }

    @Test
    fun `stats reports fixed status rows and index-backed tag ranking`() {
        val list = ReadingList()
        val zulu = list.add("Zulu Book", "Writer", listOf("classic", "zulu"), earlier)
        val plain = list.add("Plain Book", "Writer", listOf("classic"), earlier.plusSeconds(2))
        val bravo = list.add("Bravo Book", "Writer", listOf("classic", "bravo", "two words|x"), earlier.plusSeconds(1))
        list.changeStatus(bravo.id, ReadingStatus.READING)
        list.finishReading(bravo.id, earlier.plusSeconds(3))
        // Saving writes the queue order, so reloading inserts zulu before bravo: the tied
        // tags enter the index in reverse name order, and the expected output sorts them.
        assertEquals(listOf(zulu.id, plain.id, bravo.id), list.readingQueue().map(Book::id))
        JsonReadingListStore(path).save(list)

        val expected =
            """
            total | books | 3
            status | to-read | 2
            status | reading | 0
            status | finished | 1
            tag | classic | 3
            tag | bravo | 1
            tag | two words\u007cx | 1
            tag | zulu | 1
            """.trimIndent()

        assertEquals(Result(0, expected + "\n", ""), invoke("stats"))
    }

    @Test
    fun `stats prints the no-tags marker for a list that has books but no tags`() {
        val list = ReadingList()
        list.add("Plain", "Writer", addedAt = earlier)
        val done = list.add("Done", "Writer", addedAt = earlier)
        list.changeStatus(done.id, ReadingStatus.READING)
        list.finishReading(done.id, earlier)
        JsonReadingListStore(path).save(list)

        val expected =
            """
            total | books | 2
            status | to-read | 1
            status | reading | 0
            status | finished | 1
            tag | no tags | 0
            """.trimIndent()

        assertEquals(Result(0, expected + "\n", ""), invoke("stats"))
    }

    @Test
    fun `stats rendering turns missing status rows into zero counts`() {
        val rendered = ReadingStats(mapOf(ReadingStatus.FINISHED to 2), emptyList()).lines()

        assertEquals(
            listOf(
                "total | books | 2",
                "status | to-read | 0",
                "status | reading | 0",
                "status | finished | 2",
                "tag | no tags | 0",
            ),
            rendered,
        )
    }

    @Test
    fun `stats on an empty store reports zeros and a no-tags marker without writing`() {
        val expected =
            """
            total | books | 0
            status | to-read | 0
            status | reading | 0
            status | finished | 0
            tag | no tags | 0
            """.trimIndent()

        assertEquals(Result(0, expected + "\n", ""), invoke("stats"))
        assertFalse(Files.exists(path))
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

        val attempts =
            listOf(
                listOf("show"),
                listOf("remove"),
                listOf("start"),
                listOf("finish"),
                listOf("retag", "--add", "extra"),
            )
        for (command in attempts) {
            assertEquals(Result(2, "", error), invoke(*(command + "ABCD").toTypedArray()))
            assertEquals(Result(2, "", "Error: No book matches ID: bbbb\n"), invoke(*(command + "bbbb").toTypedArray()))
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
        tags: List<String> = emptyList(),
    ): Book = Book.restore(UUID.fromString(id), title, "Writer", tags, ReadingStatus.TO_READ, addedAt, null)

    private fun row(
        book: Book,
        status: String = "to-read",
    ): String = "${book.id} | $status | ${book.title} | ${book.author}\n"

    private fun addTrailingWhitespace(): ByteArray {
        val bytes = (Files.readString(path) + "\n").toByteArray()
        Files.write(path, bytes)
        return bytes
    }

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
