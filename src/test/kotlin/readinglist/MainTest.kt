package readinglist

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.io.PrintStream

class MainTest {
    @Test
    fun `prints usage and returns an error while commands are unavailable`() {
        val output = ByteArrayOutputStream()

        val exitCode = PrintStream(output, false, Charsets.UTF_8).use(::runCli)

        assertEquals(2, exitCode)
        assertEquals(
            listOf("Usage: reading-list-cli", "No commands are implemented yet."),
            output.toString(Charsets.UTF_8).trimEnd().lines(),
        )
    }
}
