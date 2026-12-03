package readinglist.cli

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import readinglist.domain.ReadingStatus

internal class CommandParserTest {
    @ParameterizedTest
    @MethodSource("commands")
    fun `valid arguments produce a typed command`(
        input: List<String>,
        expected: Command,
    ) {
        assertEquals(expected, CommandParser.parse(input))
    }

    @ParameterizedTest
    @MethodSource("invalidArguments")
    fun `invalid arguments report a reason and the relevant usage`(
        input: List<String>,
        reason: String,
        syntax: String,
    ) {
        val result = assertInstanceOf(ParseResult.Invalid::class.java, CommandParser.parse(input))

        assertEquals(reason, result.reason)
        assertEquals("Usage: reading-list-cli $syntax", result.usage.lineSequence().first())
    }

    @Test
    fun `explicit help describes all commands or just the selected command`() {
        val general = assertInstanceOf(ParseResult.Help::class.java, CommandParser.parse(listOf("--help")))
        assertTrue(general.usage.contains("\n  add <title>"))
        assertTrue(general.usage.contains("\n  list [--status"))
        assertTrue(general.usage.contains("\n  show <id>\n  remove <id>"))
        assertTrue(general.usage.contains("\n  start <id>\n  finish <id>\n  $RETAG\n  search <text>\n  stats"))
        assertEquals(ParseResult.Help("Usage: reading-list-cli stats"), CommandParser.parse(listOf("stats", "--help")))
        assertEquals(ParseResult.Help("Usage: reading-list-cli show <id>"), CommandParser.parse(listOf("show", "--help")))
    }

    companion object {
        private const val GENERAL = "<command> [arguments]"
        private const val ADD = "add <title> --author <author> [--tag <tag>]..."
        private const val LIST = "list [--status to-read|reading|finished] [--tag <tag>]"
        private const val RETAG =
            "retag <id> [--add <tag>...] [--remove <tag>...] (at least one --add or --remove is required; both can repeat)"

        @JvmStatic
        fun commands(): List<Arguments> =
            listOf(
                Arguments.of(listOf("add", "A Title", "--author", "An Author"), Command.Add("A Title", "An Author", emptyList())),
                Arguments.of(
                    listOf("add", "--tag", "one", "A Title", "--author", "An Author", "--tag", "two"),
                    Command.Add("A Title", "An Author", listOf("one", "two")),
                ),
                Arguments.of(listOf("add", "--author", "Writer", "--", "--Notes"), Command.Add("--Notes", "Writer", emptyList())),
                Arguments.of(listOf("list"), Command.ListBooks(null, null)),
                Arguments.of(listOf("list", "--tag=--fiction"), Command.ListBooks(null, "--fiction")),
                Arguments.of(listOf("list", "--tag=-x"), Command.ListBooks(null, "-x")),
                Arguments.of(listOf("list", "--status", "TO-READ"), Command.ListBooks(ReadingStatus.TO_READ, null)),
                Arguments.of(
                    listOf("list", "--tag", "Fiction", "--status", "Reading"),
                    Command.ListBooks(ReadingStatus.READING, "Fiction"),
                ),
                Arguments.of(listOf("list", "--status", "FINISHED"), Command.ListBooks(ReadingStatus.FINISHED, null)),
                Arguments.of(
                    listOf("show", "ABCD1234-ABCD-4ABC-8ABC-ABCDEF123456"),
                    Command.Show("abcd1234-abcd-4abc-8abc-abcdef123456"),
                ),
                Arguments.of(listOf("show", "ABCD1234-AB"), Command.Show("abcd1234-ab")),
                Arguments.of(listOf("remove", "ABCD"), Command.Remove("abcd")),
                Arguments.of(listOf("start", "ABCD"), Command.Start("abcd")),
                Arguments.of(listOf("finish", "ABCD1234-AB"), Command.Finish("abcd1234-ab")),
                Arguments.of(listOf("retag", "ABCD", "--add", "Fiction"), Command.Retag("abcd", listOf("Fiction"), emptyList())),
                Arguments.of(listOf("retag", "abcd", "--remove", "old"), Command.Retag("abcd", emptyList(), listOf("old"))),
                Arguments.of(
                    listOf("retag", "abcd", "--add", "new", "--remove", "old", "--add=--notes", "--remove", "stale"),
                    Command.Retag("abcd", listOf("new", "--notes"), listOf("old", "stale")),
                ),
                Arguments.of(
                    listOf("retag", "abcd", "--add", "one", "two", "--remove", "alpha", "beta"),
                    Command.Retag("abcd", listOf("one", "two"), listOf("alpha", "beta")),
                ),
                Arguments.of(listOf("search", "partial title"), Command.Search("partial title")),
                Arguments.of(listOf("search", "--", "-notes"), Command.Search("-notes")),
                Arguments.of(listOf("stats"), Command.Stats),
            )

        @JvmStatic
        fun invalidArguments(): List<Arguments> =
            listOf(
                Arguments.of(emptyList<String>(), "A command is required.", GENERAL),
                Arguments.of(listOf("retitle"), "Unknown command: retitle", GENERAL),
                Arguments.of(listOf("add"), "Missing <title>.", ADD),
                Arguments.of(listOf("add", "Title"), "Missing required option: --author", ADD),
                Arguments.of(listOf("add", "  ", "--author", "Author"), "The title must not be blank.", ADD),
                Arguments.of(listOf("add", "Title", "--author", " "), "Missing value for --author.", ADD),
                Arguments.of(listOf("add", "Title", "--author", "--tag", "x"), "Missing value for --author.", ADD),
                Arguments.of(listOf("add", "Title", "--author", "Author", "--tag"), "Missing value for --tag.", ADD),
                Arguments.of(
                    listOf("add", "Title", "--author", "One", "--author", "Two"),
                    "Option may only be specified once: --author",
                    ADD,
                ),
                Arguments.of(listOf("list", "--other"), "Unknown option: --other", LIST),
                Arguments.of(listOf("list", "--other=value"), "Unknown option: --other", LIST),
                Arguments.of(listOf("list", "-x"), "Unknown option: -x", LIST),
                Arguments.of(listOf("list", "Title"), "Unexpected argument: Title", LIST),
                Arguments.of(listOf("list", "--tag", "a", "--tag", "b"), "Option may only be specified once: --tag", LIST),
                Arguments.of(listOf("list", "--tag=a", "--tag", "b"), "Option may only be specified once: --tag", LIST),
                Arguments.of(listOf("list", "--tag", "-x"), "Missing value for --tag.", LIST),
                Arguments.of(listOf("list", "--tag", "--fiction"), "Missing value for --tag.", LIST),
                Arguments.of(listOf("list", "--tag="), "Missing value for --tag.", LIST),
                Arguments.of(
                    listOf("list", "--status", "finished", "--status", "reading"),
                    "Option may only be specified once: --status",
                    LIST,
                ),
                Arguments.of(listOf("list", "--status"), "Missing value for --status.", LIST),
                Arguments.of(listOf("list", "--status", "READ"), "Unknown status: READ", LIST),
                Arguments.of(listOf("list", "--status", "TO_READ"), "Unknown status: TO_READ", LIST),
                Arguments.of(listOf("show"), "Missing <id>.", "show <id>"),
                Arguments.of(listOf("show", "abc"), "Expected a UUID or a UUID prefix of at least 4 characters: abc", "show <id>"),
                Arguments.of(listOf("show", "abcz"), "Expected a UUID or a UUID prefix of at least 4 characters: abcz", "show <id>"),
                Arguments.of(
                    listOf("show", "abcd-1234"),
                    "Expected a UUID or a UUID prefix of at least 4 characters: abcd-1234",
                    "show <id>",
                ),
                Arguments.of(listOf("show", "abcd", "extra"), "Unexpected argument: extra", "show <id>"),
                Arguments.of(listOf("remove"), "Missing <id>.", "remove <id>"),
                Arguments.of(listOf("remove", "--tag", "x"), "Unknown option: --tag", "remove <id>"),
                Arguments.of(listOf("start"), "Missing <id>.", "start <id>"),
                Arguments.of(listOf("start", "abcd", "extra"), "Unexpected argument: extra", "start <id>"),
                Arguments.of(listOf("finish"), "Missing <id>.", "finish <id>"),
                Arguments.of(
                    listOf("finish", "abc"),
                    "Expected a UUID or a UUID prefix of at least 4 characters: abc",
                    "finish <id>",
                ),
                Arguments.of(listOf("retag", "abcd"), "Specify at least one --add or --remove option.", RETAG),
                Arguments.of(listOf("retag", "abcd", "--add", "--remove", "old"), "Missing value for --add.", RETAG),
                Arguments.of(listOf("retag", "abcd", "--remove="), "Missing value for --remove.", RETAG),
                Arguments.of(listOf("retag", "abcd", "--add", "valid", " "), "The value for --add must not be blank.", RETAG),
                Arguments.of(listOf("retag", "abcd", "--tag", "fiction"), "Unknown option: --tag", RETAG),
                Arguments.of(listOf("search"), "Missing <text>.", "search <text>"),
                Arguments.of(listOf("search", ""), "The text must not be blank.", "search <text>"),
                Arguments.of(listOf("search", " "), "The text must not be blank.", "search <text>"),
                Arguments.of(listOf("search", "two", "words"), "Unexpected argument: words", "search <text>"),
                Arguments.of(listOf("stats", "extra"), "Unexpected argument: extra", "stats"),
                Arguments.of(listOf("stats", "--tag", "fiction"), "Unknown option: --tag", "stats"),
            )
    }
}
