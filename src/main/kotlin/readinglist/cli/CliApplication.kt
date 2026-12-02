package readinglist.cli

import readinglist.domain.Book
import readinglist.domain.ReadingList
import readinglist.domain.ReadingStats
import readinglist.domain.ReadingStatus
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
            books.filter { command.status == null || it.status == command.status }.rows()
        }

        is Command.Show -> {
            findBook(list, command.id).details()
        }

        is Command.Remove -> {
            val book = list.remove(findBook(list, command.id).id)
            store.save(list)
            book.details()
        }

        is Command.Start -> {
            changeProgress(list, store, command.id, ReadingStatus.READING)
        }

        is Command.Finish -> {
            changeProgress(list, store, command.id, ReadingStatus.FINISHED)
        }

        is Command.Retag -> {
            val current = findBook(list, command.id)
            val additions = command.additions.map(Book::normalizeTag)
            val removals = command.removals.map(Book::normalizeTag).toSet()
            val updated = list.changeTags(current.id, (current.tags + additions) - removals)
            saveChange(list, store, current, updated)
        }

        is Command.Search -> {
            list
                .readingQueue()
                .filter { it.title.contains(command.query, ignoreCase = true) || it.author.contains(command.query, ignoreCase = true) }
                .rows()
        }

        is Command.Stats -> {
            list.statistics().lines().joinToString("\n")
        }
    }
}

private fun changeProgress(
    list: ReadingList,
    store: JsonReadingListStore,
    id: String,
    target: ReadingStatus,
): String {
    val current = findBook(list, id)
    if (current.status == target) return current.details()

    require(current.status.canMoveTo(target)) {
        val nextStep =
            if (current.status == ReadingStatus.TO_READ) {
                "Run 'start ${current.id}' first."
            } else {
                "No further progress is allowed."
            }
        "Cannot move book ${current.id} from ${current.status.cliName} to ${target.cliName}. $nextStep"
    }
    val updated = list.changeStatus(current.id, target)
    return saveChange(list, store, current, updated)
}

private fun saveChange(
    list: ReadingList,
    store: JsonReadingListStore,
    previous: Book,
    updated: Book,
): String {
    if (updated != previous) store.save(list)
    return updated.details()
}

private fun List<Book>.rows(): String =
    joinToString("\n") { "${it.id} | ${it.status.cliName} | ${it.title.displayField()} | ${it.author.displayField()}" }
        .ifEmpty { "No books found." }

internal fun ReadingStats.lines(): List<String> =
    buildList {
        add("total | books | $total")
        // The fixed row order is an output contract, so it is listed here instead of
        // following enum declaration order or queueOrder.
        listOf(ReadingStatus.TO_READ, ReadingStatus.READING, ReadingStatus.FINISHED).forEach {
            add("status | ${it.cliName} | ${countsByStatus[it] ?: 0}")
        }
        if (tagCounts.isEmpty()) {
            // A real tag line always has a count of at least 1, so this marker cannot collide with one.
            add("tag | no tags | 0")
        } else {
            tagCounts.forEach { add("tag | ${it.tag.displayField()} | ${it.count}") }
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
