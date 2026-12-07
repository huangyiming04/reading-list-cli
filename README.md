# Reading List CLI

A Kotlin command-line tool for keeping a reading list in a local JSON file. Add and remove books, track reading progress, update tags, and find books by text, status, or tag.

## Build and run

Use JDK 25. Set `JAVA_HOME` to that JDK, or put its `java` on `PATH`. The first build needs network access for the Gradle distribution and dependencies. The wrapper handles Gradle, and the build supplies the Kotlin compiler.

Run these commands from the repository root. In PowerShell:

```powershell
.\gradlew.bat clean build
.\gradlew.bat test ktlintCheck jacocoTestReport
.\gradlew.bat installDist
.\build\install\reading-list-cli\bin\reading-list-cli.bat --help
```

In Bash, including Git Bash on Windows:

```bash
./gradlew clean build
./gradlew test ktlintCheck jacocoTestReport
./gradlew installDist
./build/install/reading-list-cli/bin/reading-list-cli --help
```

If the network requires an HTTPS proxy, pass `-Dhttps.proxyHost` and `-Dhttps.proxyPort` through `GRADLE_OPTS`.

The wrapper pins Gradle 9.7.1 and checks the distribution's SHA-256. Kotlin JVM 2.4.0 uses `jvmToolchain(25)`. The build was verified on JDK 25.0.5, and `javap` confirmed that the generated classes target Java 25. Running the installed CLI also requires Java 25 or later. The version catalog and lockfiles record the plugin and library versions.

## Usage

Use the installed launcher shown above in place of `reading-list-cli` if it is not on `PATH`.

```bash
reading-list-cli add "The Lantern Archive" --author "Example Author" --tag classic --tag fiction
reading-list-cli list --status to-read --tag classic
reading-list-cli show abcd
reading-list-cli start abcd
reading-list-cli finish abcd
reading-list-cli retag abcd --add recommendation --remove classic
reading-list-cli search "lantern archive"
reading-list-cli stats
reading-list-cli remove abcd
```

`add` prints the new UUID. In the examples above, replace `abcd` with that UUID or a unique prefix of at least four characters. UUIDs and prefixes are case-insensitive. An ambiguous prefix reports all matching IDs and titles without changing the list. `show`, `remove`, `start`, `finish`, and `retag` print the affected book's details.

`start` moves a book from `to-read` to `reading`. `finish` moves it from `reading` to `finished` and records the completion time. Repeating either command in its target state succeeds without rewriting the file or changing the completion time. Finishing a book that is still `to-read` fails and tells you to start it first.

`retag` requires at least one `--add` or `--remove`, and both options can be repeated. After the ID, give one or more tags per option, such as `--add fiction classic --remove old`. Tags are trimmed and lowercased before comparison. Adding an existing tag or removing a missing tag succeeds without changing that tag. If a tag appears on both sides, removal wins regardless of option order. If the resulting set is unchanged, the file is not rewritten.

`list` shows one row per book in reading queue order. `--status` and `--tag` are optional. When both are supplied, a book must match both. Status names are `to-read`, `reading`, and `finished`, with any letter case. `TO-READ` works; `TO_READ` and `READ` do not.

`search` matches a case-insensitive substring in a book's title or author and lists matches in queue order. Quote queries that contain spaces. Search scans the queue because the tag index only supports exact tag lookups; it cannot answer title or author substring queries.

`stats` takes no options and prints one record per line as `<category> | <key> | <value>`. The first line is `total | books | <count>`, followed by one `status` line per state in the fixed order `to-read`, `reading`, `finished`, with `0` printed for any state that has no books. Tag lines follow as `tag | <name> | <count>`, ranked by count descending and then by tag name ascending so equal counts have a stable order. Tag names use the same escaping as `list` and `show`. When the list has no tags at all, whether it is empty or the books simply have none, the marker line `tag | no tags | 0` replaces the tag lines. `no tags` is a legal tag name, so scripts should detect the marker by its count of `0`, not by the key.

A token starting with `-` is never read as a separate option value. Use `=` for a literal value such as `--tag=--fiction`. To add a title starting with `-`, put the options before `--`: `reading-list-cli add --author "Writer" -- "-Notes"`.

Displayed book fields escape backslashes, line breaks, and control characters. A literal `|` is displayed as `\u007c`, leaving ` | ` unambiguous as the list column separator. Display escaping does not change the stored values.

Command results and explicit help go to standard output. Errors and the usage shown after invalid input go to standard error. Run `reading-list-cli --help` for all commands or `reading-list-cli add --help` for one command. Help and usage errors do not open the data store.

| Exit code | Meaning |
| --- | --- |
| `0` | Success or explicit help |
| `1` | Usage error, including no command, missing arguments, or invalid options |
| `2` | Operation failed, such as a missing book, ambiguous prefix, invalid state transition, or failure to open, read, or save the data store |

The default data file is `~/.reading-list-cli/reading-list.json` under the current user's home directory.

## Architecture

One command travels from arguments to disk through four pieces. Control flows downward: the parser produces a command, the CLI executes it against the domain and the store, and the result lands in the file. The domain knows nothing about JSON, paths, or terminals, and the CLI is the only piece that connects the domain to storage.

```text
argv
  |
  v
CommandParser            tokens -> Command | help | usage error
  |                      pure: no storage access, no printing
  v
CliApplication           dispatches the command, renders text,
  |                      maps failures to exit codes 0/1/2
  |
  +--> ReadingList           validation, status transitions,
  |                          tag index, reading queue
  |
  +--> JsonReadingListStore  load/save, strict validation,
                             temporary file + atomic replace
                             |
                             v
                       ~/.reading-list-cli/reading-list.json
```

The parser is a pure function over the argument list: it checks operand and option shapes and returns a sealed `Command`, a help request, or a usage error. It cannot touch a file or a stream, which is why its tests need no fixtures. The executor owns everything that touches the machine: it constructs the store only after parsing succeeds, dispatches the command, renders output, and decides the exit code. The domain layer enforces validation and state rules and owns the two structures below. The storage layer translates domain objects to records and guards the file on disk.

### Domain rules

`readinglist.domain` owns validation and reading rules without depending on the CLI or file storage. `ReadingList` gives each book a stable UUID. Titles and authors are trimmed and must not be blank. Entries are duplicates when both title and author match after Kotlin's locale-independent `lowercase()` conversion. Tags use the same conversion after trimming, are deduplicated, and must not be blank. This comparison is not full Unicode case folding: Greek final sigma and regular sigma can remain distinct.

Books progress from `TO_READ` to `READING` to `FINISHED`. A book cannot skip a state or move backward. Starting to read takes no timestamp because the list only tracks addition and completion. Finishing records the current time by default; `finishReading` also accepts an explicit completion time, which cannot precede addition. Setting the current state again leaves the book and its timestamps unchanged.

### The two data structures

The tag index maps each normalized tag to the set of book IDs carrying it. It answers `findByTag` and the tag part of `stats` without visiting unrelated books, and the size of each group is already the tag's count. The cost is memory proportional to tag memberships and a consistency obligation: every mutation must keep the index aligned with each book's tags. Adding a book inserts its memberships, removing a book drops them, and a replacement removes the old memberships and inserts the new ones when the tags differ. A test compares index-derived counts against a walk of the books after each mutation so a one-sided update cannot survive.

A sorted tree keeps the reading queue in final order at all times: reading first, then to read, then finished; within a state the earliest additions first, with UUID as the final tie-breaker. A plain queue listing needs no sorting, a tag-filtered listing sorts the matched subset into the same order, and `stats` counts statuses by walking this queue. The cost sits on the writes that move a book: adding one inserts it with comparisons, a status change removes and re-inserts it, and a tag edit does the same even when the queue position is unchanged. Removing a book only removes it. An idempotent `start` or `finish` returns before any of this happens, which is why repeating them does not rewrite the file. Cheap reads and stable order were worth more here than cheap writes, because a queue is read far more often than its ordering changes.

### Storage

`readinglist.storage` maps domain objects to separate records in a versioned file. The store writes UTF-8 JSON with top-level `version` and `books` fields and ISO 8601 timestamps. Jackson Core checks JSON syntax and rejects duplicate keys before Kotlin serialization decodes the records. Loading rebuilds the in-memory indexes. The default file is `~/.reading-list-cli/reading-list.json`; pass another `Path` to `JsonReadingListStore` to change it.

A save checks the existing file before it writes and flushes a complete snapshot to a temporary file in the target directory. It then atomically replaces the target, or fails if the file system does not support atomic replacement. A missing file loads as an empty list. If the check finds invalid or unreadable data, the save fails and leaves the file in place. There is no lock between validation and replacement: another process can change the file in that window, and that change can be overwritten.

Use a regular file as the target. When the final path component is a symbolic link, loading follows the link but saving can replace the link itself rather than updating its target.

## Tests and reports

`build` runs JUnit 5 tests and ktlint checks, and generates the JaCoCo report. The current build passes 115 tests with zero ktlint findings. JaCoCo reports 98.5% overall line coverage (445/452), 98.4% CLI package line coverage (241/245), 100% domain line coverage (106/106), and 98.0% storage line coverage (98/100).

- Tests: `build/reports/tests/test/index.html`
- Static analysis: `build/reports/ktlint/`
- Coverage: `build/reports/jacoco/test/html/index.html` and `build/reports/jacoco/test/jacocoTestReport.xml`

## Tooling and how it changed the work

**A green test is not a verified test.** Several tests here passed while proving little: a conflict rule tested with only one option order, so an implementation applying edits as it read them would still pass; a tie-break case whose fixture inserted items in exactly the expected order, so the secondary sort could be deleted unnoticed; an identity assertion run on a freshly reloaded object, which proved the reload path and nothing about the live one. The habit that came out of this is to name, before writing a test, the implementation it must reject. When that is hard to imagine, break the implementation once and watch the test go red: the tag-ranking sort was checked exactly that way, and removing its secondary key turned four tests red, one CLI case, two domain cases, and one storage consistency case.

**Coverage points at gaps; it is not a target.** The lines JaCoCo still reports as uncovered are narrow and all error-handling or test-unreachable: the default store factory that tests replace with an injected one, the `SecurityException` branch at the CLI error boundary, the cleanup branch that runs when deleting a temporary file itself fails, and the `main` line that exits the process. Listing them here keeps the gap visible instead of asserted away.

**A reproducible build makes failures attributable.** The wrapper pins Gradle 9.7.1 and checks the distribution checksum; the version catalog and lockfiles pin everything else. The final verification builds a fresh clone against an empty dependency cache. That step earned its place: the committed lock state once lacked a test runtime entry, and only a build in the environment where the project is actually built exposed it; local runs against a differently configured repository setup resolved that dependency elsewhere and stayed green. Making the resolved graph identical in both setups and relocking fixed it for good. When downloads fail in a fresh cache, the failure reads as a network problem rather than a build problem.

**Static analysis covers style, not design.** ktlint runs inside `check`, and zero findings is a commit condition. It caught inconsistent line breaks in a call chain and one brace-style drift. It says nothing about naming, layering, or whether a test is strong. Treating it as a design check would oversell it; treating it as free consistency is the point.

**Specifying behaviour first kept the reviews bounded.** The review rounds recorded on the pull requests raised several functional defects alongside test-strength and wording issues: JSON parsing that accepted missing commas and duplicate keys (PR 1); a store constructed before parsing that made help fail on a bad home directory, option values starting with `-` being swallowed, and unescaped output (PR 2); an `Error: null` from an unchecked map lookup and status rows whose order depended on enum declaration order (PR 4). Semantics decided up front, such as removal winning over addition, `start` and `finish` being idempotent, and exit codes separating usage from operation, kept those fixes local: tests and wording changed more often than behaviour. The clearest written error was the `no tags` marker, documented as an empty-list feature when it actually prints whenever the list has no tags.

## Repository layout

```text
gradle/                     Wrapper and version catalog
src/main/kotlin/readinglist CLI entry point, command parser, domain, and storage
src/test/kotlin/readinglist Unit and storage tests
build.gradle.kts            Build and verification tasks
*.lockfile                  Resolved dependency versions
BRANCHING.md                Branch and review policy
PROJECT_LOG.md              Project decisions
```

## Use of AI assistance

I maintained control over the overall direction. I defined the problem and its scope, and established the criteria that the work had to meet: a fresh clone of the codebase must pass all build and test processes; static analysis must report zero issues; and all changes must be merged into the `main` branch via pull requests (PRs). These decisions are documented in `PROJECT_LOG.md` and `BRANCHING.md`.

## References

- [Gradle Wrapper](https://docs.gradle.org/9.7.1/userguide/gradle_wrapper.html) and [Gradle JaCoCo plugin](https://docs.gradle.org/9.7.1/userguide/jacoco_plugin.html)
- [Kotlin Gradle configuration](https://kotlinlang.org/docs/gradle-configure-project.html) and [Kotlin serialization](https://kotlinlang.org/docs/serialization.html)
- [Jackson Core](https://github.com/FasterXML/jackson-core)
- [JUnit 5](https://docs.junit.org/5.14.4/user-guide/) and [ktlint Gradle plugin](https://github.com/JLLeitschuh/ktlint-gradle)
