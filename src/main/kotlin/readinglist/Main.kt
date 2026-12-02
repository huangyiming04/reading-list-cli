package readinglist

import readinglist.cli.runCli
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    exitProcess(runCli(args.toList(), System.out, System.err))
}
