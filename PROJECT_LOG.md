# Project log

Record decisions, why they were made, and what was verified.

## 2026-12-02: Build baseline

- Used one Gradle project with the default `src/main` and `src/test` layouts. The CLI and its tests need no additional modules or source-directory configuration.
- Pinned Gradle 9.7.1 and its distribution checksum. Kept Kotlin JVM 2.4.0 and the installed JDK 25.0.5 after `clean build` passed and `javap` confirmed Java 25 bytecode. Setting the toolchain explicitly keeps the compiler target consistent across machines.
- Used session-level HTTPS proxy settings to verify the wrapper download with an empty wrapper cache. No proxy settings were added to the repository.
- Chose ktlint to check both Kotlin sources and build scripts. Its first run found inconsistent line breaks in a call chain. Formatting the script resolved them without suppressing rules.
- Added JaCoCo reports to the build. The baseline test covered 3 of 4 lines and 8 of 19 instructions. A separate launch of the installed CLI verified its usage output and exit status.

## 2026-12-02: Domain and storage

- Kept state changes forward-only: to read, reading, then finished. This ties the completion time to one explicit finish operation. Repeating the current state leaves the original completion time intact.
- Used a tag index so queries only look up matching books. Used a sorted tree so the queue can be listed in the same order after each update: reading first, then to read, then finished. The earliest addition comes first within each state, and UUID breaks ties.
- Chose versioned UTF-8 JSON because a small list is easy to inspect in that format. Separate storage records let the file format evolve without changing the domain model. Saving a complete temporary file before atomic replacement avoids leaving half-written data at the main path. Invalid files cause an error and are preserved.
- Pinned kotlinx.serialization 1.11.0. Maven metadata showed that 1.12.0 and 1.13.0 depend on Kotlin's 2.4.10 standard library. Version 1.11.0 works with the existing Kotlin 2.4.0 build.
- Verified round trips, snapshot replacement, corrupt-file handling, tag lookup, and queue ordering. All 18 tests passed, domain line coverage reached 100%, and ktlint reported zero findings.

## 2026-12-02: First CLI commands

- Wrote the argument parser by hand for `add`, `list`, `show`, and `remove`. A small command table makes operand and option rules easy to trace and test without a CLI dependency. The parser returns typed commands and does not access storage or print.
- Used exit code `1` for inputs a user can correct before the command runs and `2` for valid commands that fail during execution. Successful commands and explicit help return `0`. Separating results on standard output from guidance on standard error lets scripts capture an added UUID directly.
- Allowed full UUIDs and case-insensitive prefixes of at least four characters so IDs are practical to type. Prefix matching needs the live reading list, so it runs after parsing. A collision reports all candidates in UUID order and does not choose or remove a book.
- Verified the commands against temporary JSON files. The suite passed 35 parser cases, seven CLI integration tests, and 22 existing domain and storage tests. Total line coverage was 98.5%, and ktlint reported no findings.

## 2026-12-02: Progress, tags, and search

- Made `start` and `finish` idempotent in their target state so a retry succeeds without rewriting the snapshot or replacing a completion time. Illegal transitions report the current state and the next allowed command when there is one.
- Treated adding an existing tag or removing a missing tag as a no-op so users can reapply a tag change safely. If both options name the same normalized tag, removal wins. That makes the result independent of option order.
- Used a case-insensitive scan of titles and authors instead of adding a text index. The existing tag index answers exact tag queries and does not index these fields. Iterating over the queue keeps search results in the same order as `list`.
- Kept `retag` in the existing command table. Each tag option accepts several values after the ID, so multiple tags do not require multiple invocations; repeating the options also works.

## 2026-12-02: Statistics and tag ranking

- Ranked tags by count descending and then by name ascending. Equal counts otherwise follow map or insertion order, which changes as books are edited; the second key makes the output deterministic and safe to assert.
- Printed zero-count rows and a fixed `tag | no tags | 0` marker whenever the list has no tags, which includes an empty list and a non-empty list whose books have none. A uniform shape means scripts can parse the same columns in every state, and the marker is detected by its count of `0` because `no tags` is itself a legal tag name.
- Gave `stats` no filter options. It answers one question about the whole list, and filters would multiply the output format and the tests; `list` already covers filtering, and combining the two is a later decision rather than a baseline.
- Counted statuses by walking the reading queue and took tag counts from the sizes of the inverted index groups, so statistics reuse the existing structures instead of re-scanning every book.

## 2026-12-03: Lock state repair and documentation corrections

- A fresh clone failed at `:test` before any code ran: `testRuntimeClasspath` resolved `org.apiguardian:apiguardian-api:1.1.2`, while the committed lock state listed that module only for `testCompileClasspath`. The lock state had been written on a setup where the dependency never entered the runtime classpath, so every local build stayed green.
- Regenerated the lock state with Gradle (`clean build --write-locks`) and declared `org.apiguardian:apiguardian-api` as an explicit test dependency. The declaration is needed because repository metadata disagrees on where that module belongs: module metadata keeps it compile-only, while POM resolution puts it on the runtime classpath as well, and a lock state must match each resolved graph exactly. No lock entry was edited by hand. Verified the result on a fresh clone with an empty `GRADLE_USER_HOME` and on the setup that reproduced the failure, both with plain `clean build` and no lock writing.
- The lesson: a green local build, and even a clean clone under one cache configuration, can hide missing lock entries. Lock verification depends on the repository setup the build resolves against, so the check has to run in the environment where the project is actually built.
- Corrected the architecture notes to match the code: the tag index is maintained at three call sites (insert, remove, replace), plain queue listing does not sort while a tag-filtered list sorts the matched subset, and only writes that move a book re-insert it. Recorded the mutation check result: removing the secondary sort key turns four tests red.
