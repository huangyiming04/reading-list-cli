package readinglist.cli

import readinglist.domain.Book
import readinglist.domain.ReadingList
import readinglist.storage.JsonReadingListStore
import java.io.IOException
import java.io.PrintStream
import java.util.UUID

internal fun runCli(
    args: List<String>,
    output: PrintStream,
    error: PrintStream,
    openStore: () -> JsonReadingListStore = { JsonReadingListStore() },
): Int =
    when (val parsed = CommandParser.parse(args)) {
        is ParseResult.Help -> {
            output.println(parsed.usage)
            0
        }

        is ParseResult.Invalid -> {
            error.println("Error: ${parsed.reason}")
            error.println(parsed.usage)
            1
        }

        is Command -> {
            runCommand(parsed, openStore, output, error)
        }
    }

private fun runCommand(
    command: Command,
    openStore: () -> JsonReadingListStore,
    output: PrintStream,
    error: PrintStream,
): Int {
    val result =
        try {
            execute(command, openStore())
        } catch (failure: IOException) {
            return operationFailed(error, failure)
        } catch (failure: IllegalArgumentException) {
            return operationFailed(error, failure)
        } catch (failure: NoSuchElementException) {
            return operationFailed(error, failure)
        } catch (failure: SecurityException) {
            return operationFailed(error, failure)
        }
    output.println(result)
    return 0
}

private fun operationFailed(
    error: PrintStream,
    failure: Exception,
): Int {
    error.println("Error: ${failure.message}")
    return 2
}

private fun execute(
    command: Command,
    store: JsonReadingListStore,
): String {
    val list = store.load()
    return when (command) {
        is Command.Add -> {
            val book = list.add(command.title, command.author, command.tags)
            store.save(list)
            book.id.toString()
        }

        is Command.ListBooks -> {
            val books = command.tag?.let(list::findByTag) ?: list.readingQueue()
            books
                .filter { command.status == null || it.status == command.status }
                .joinToString("\n") { "${it.id} | ${it.status.cliName} | ${it.title.displayField()} | ${it.author.displayField()}" }
                .ifEmpty { "No books found." }
        }

        is Command.Show -> {
            findBook(list, command.id).details()
        }

        is Command.Remove -> {
            val book = list.remove(findBook(list, command.id).id)
            store.save(list)
            book.details()
        }
    }
}

private fun findBook(
    list: ReadingList,
    id: String,
): Book {
    val matches =
        if (id.length == 36) {
            listOfNotNull(list.find(UUID.fromString(id)))
        } else {
            list.readingQueue().filter { it.id.toString().startsWith(id) }
        }
    return when (matches.size) {
        0 -> {
            throw NoSuchElementException("No book matches ID: $id")
        }

        1 -> {
            matches.single()
        }

        else -> {
            val candidates = matches.sortedBy { it.id.toString() }.joinToString(", ") { "${it.id} (${it.title.displayField()})" }
            throw IllegalArgumentException("Ambiguous book ID '$id': $candidates")
        }
    }
}

private fun Book.details(): String =
    listOf(
        "ID: $id",
        "Title: ${title.displayField()}",
        "Author: ${author.displayField()}",
        "Status: ${status.cliName}",
        "Tags: ${tags.sorted().joinToString(", ") { it.displayField() }.ifEmpty { "-" }}",
        "Added: $addedAt",
        "Finished: ${finishedAt ?: "-"}",
    ).joinToString("\n")

private fun String.displayField(): String =
    buildString {
        for (character in this@displayField) {
            when (character) {
                '\\' -> {
                    append("\\\\")
                }

                '\n' -> {
                    append("\\n")
                }

                '\r' -> {
                    append("\\r")
                }

                '\t' -> {
                    append("\\t")
                }

                else -> {
                    if (character.isISOControl() || character in "|\u2028\u2029") {
                        append("\\u").append(character.code.toString(16).padStart(4, '0'))
                    } else {
                        append(character)
                    }
                }
            }
        }
    }
