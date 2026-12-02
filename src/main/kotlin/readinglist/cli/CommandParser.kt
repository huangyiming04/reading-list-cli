package readinglist.cli

import readinglist.domain.ReadingStatus

internal sealed interface ParseResult {
    data class Help(
        val usage: String,
    ) : ParseResult

    data class Invalid(
        val reason: String,
        val usage: String,
    ) : ParseResult
}

internal sealed interface Command : ParseResult {
    data class Add(
        val title: String,
        val author: String,
        val tags: List<String>,
    ) : Command

    data class ListBooks(
        val status: ReadingStatus?,
        val tag: String?,
    ) : Command

    data class Show(
        val id: String,
    ) : Command

    data class Remove(
        val id: String,
    ) : Command

    data class Start(
        val id: String,
    ) : Command

    data class Finish(
        val id: String,
    ) : Command

    data class Retag(
        val id: String,
        val additions: List<String>,
        val removals: List<String>,
    ) : Command

    data class Search(
        val query: String,
    ) : Command
}

internal object CommandParser {
    private val commands =
        mapOf(
            "add" to
                CommandSpec(
                    "add <title> --author <author> [--tag <tag>]...",
                    operand = "title",
                    options = mapOf("--author" to Option.REQUIRED, "--tag" to Option.REPEATABLE),
                ) { operand, values ->
                    Command.Add(requireNotNull(operand), values.getValue("--author").single(), values["--tag"].orEmpty())
                },
            "list" to
                CommandSpec(
                    "list [--status to-read|reading|finished] [--tag <tag>]",
                    options = mapOf("--status" to Option.SINGLE, "--tag" to Option.SINGLE),
                ) { _, values ->
                    Command.ListBooks(values["--status"]?.single()?.let(::parseStatus), values["--tag"]?.single())
                },
            "show" to CommandSpec("show <id>", operand = "id") { operand, _ -> Command.Show(parseId(requireNotNull(operand))) },
            "remove" to CommandSpec("remove <id>", operand = "id") { operand, _ -> Command.Remove(parseId(requireNotNull(operand))) },
            "start" to CommandSpec("start <id>", operand = "id") { operand, _ -> Command.Start(parseId(requireNotNull(operand))) },
            "finish" to CommandSpec("finish <id>", operand = "id") { operand, _ -> Command.Finish(parseId(requireNotNull(operand))) },
            "retag" to
                CommandSpec(
                    "retag <id> [--add <tag>]... [--remove <tag>]...",
                    operand = "id",
                    options = mapOf("--add" to Option.REPEATABLE, "--remove" to Option.REPEATABLE),
                ) { operand, values ->
                    val id = parseId(requireNotNull(operand))
                    require(values.isNotEmpty()) { "Specify at least one --add or --remove option." }
                    Command.Retag(id, values["--add"].orEmpty(), values["--remove"].orEmpty())
                },
            "search" to CommandSpec("search <text>", operand = "text") { operand, _ -> Command.Search(requireNotNull(operand)) },
        )

    private val usage =
        commands.values.joinToString(
            separator = "\n",
            prefix = "Usage: reading-list-cli <command> [arguments]\nCommands:\n",
        ) { "  ${it.syntax}" }

    fun parse(args: List<String>): ParseResult {
        val name = args.firstOrNull() ?: return ParseResult.Invalid("A command is required.", usage)
        if (args == listOf("--help")) return ParseResult.Help(usage)

        val spec = commands[name] ?: return ParseResult.Invalid("Unknown command: $name", usage)
        val commandUsage = "Usage: reading-list-cli ${spec.syntax}"
        val tokens = args.drop(1)
        if (tokens == listOf("--help")) return ParseResult.Help(commandUsage)

        return try {
            spec.parse(tokens)
        } catch (error: IllegalArgumentException) {
            ParseResult.Invalid(error.message.orEmpty(), commandUsage)
        }
    }

    private enum class Option { REQUIRED, SINGLE, REPEATABLE }

    private class CommandSpec(
        val syntax: String,
        private val operand: String? = null,
        private val options: Map<String, Option> = emptyMap(),
        private val build: (String?, Map<String, List<String>>) -> Command,
    ) {
        fun parse(tokens: List<String>): Command {
            val iterator = tokens.iterator()
            val values = mutableMapOf<String, MutableList<String>>()
            var argument: String? = null
            var parseOptions = true

            while (iterator.hasNext()) {
                val token = iterator.next()
                when {
                    parseOptions && token == "--" -> {
                        parseOptions = false
                    }

                    parseOptions && token.startsWith("-") -> {
                        readOption(token, iterator, values)
                    }

                    else -> {
                        require(operand != null && argument == null) { "Unexpected argument: $token" }
                        require(token.isNotBlank()) { "The $operand must not be blank." }
                        argument = token
                    }
                }
            }

            require(operand == null || argument != null) { "Missing <$operand>." }
            options.forEach { (name, kind) ->
                require(kind != Option.REQUIRED || name in values) { "Missing required option: $name" }
            }
            return build(argument, values)
        }

        private fun readOption(
            token: String,
            tokens: Iterator<String>,
            values: MutableMap<String, MutableList<String>>,
        ) {
            val name = token.substringBefore('=')
            val inlineValue = name != token
            val kind = requireNotNull(options[name]) { "Unknown option: $name" }
            require(kind == Option.REPEATABLE || name !in values) { "Option may only be specified once: $name" }
            val value =
                when {
                    inlineValue -> token.substringAfter('=')
                    tokens.hasNext() -> tokens.next()
                    else -> ""
                }
            require(value.isNotBlank() && (inlineValue || !value.startsWith("-"))) { "Missing value for $name." }
            values.getOrPut(name, ::mutableListOf).add(value)
        }
    }
}

internal val ReadingStatus.cliName: String
    get() =
        when (this) {
            ReadingStatus.TO_READ -> "to-read"
            ReadingStatus.READING -> "reading"
            ReadingStatus.FINISHED -> "finished"
        }

private fun parseStatus(value: String): ReadingStatus {
    val normalized = value.lowercase()
    return requireNotNull(ReadingStatus.entries.firstOrNull { it.cliName == normalized }) { "Unknown status: $value" }
}

private const val UUID_LAYOUT = "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"

private fun parseId(value: String): String {
    val id = value.lowercase()
    require(
        id.length in 4..UUID_LAYOUT.length &&
            id.indices.all { index ->
                if (UUID_LAYOUT[index] == '-') id[index] == '-' else id[index] in "0123456789abcdef"
            },
    ) { "Expected a UUID or a UUID prefix of at least 4 characters: $value" }
    return id
}
