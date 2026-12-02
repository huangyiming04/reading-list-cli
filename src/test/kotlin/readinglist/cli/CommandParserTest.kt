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
        assertEquals(ParseResult.Help("Usage: reading-list-cli show <id>"), CommandParser.parse(listOf("show", "--help")))
    }

    companion object {
        private const val GENERAL = "<command> [arguments]"
        private const val ADD = "add <title> --author <author> [--tag <tag>]..."
        private const val LIST = "list [--status to-read|reading|finished] [--tag <tag>]"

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
            )

        @JvmStatic
        fun invalidArguments(): List<Arguments> =
            listOf(
                Arguments.of(emptyList<String>(), "A command is required.", GENERAL),
                Arguments.of(listOf("start"), "Unknown command: start", GENERAL),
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
            )
    }
}
