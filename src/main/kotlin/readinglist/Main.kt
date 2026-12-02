package readinglist

import java.io.PrintStream
import kotlin.system.exitProcess

fun main() {
    exitProcess(runCli(System.err))
}

internal fun runCli(error: PrintStream): Int {
    error.println("Usage: reading-list-cli")
    error.println("No commands are implemented yet.")
    return 2
}
