# Project log

## 2026-12-02: Build baseline

- Used one Gradle project and the standard `src/main` and `src/test` directories. The CLI and its tests need neither extra modules nor custom source directories.
- Pinned Gradle 9.7.1 and its distribution checksum. Kept Kotlin JVM 2.4.0 with JDK 25.0.5 once `clean build` passed and `javap` confirmed Java 25 bytecode. The explicit Java toolchain fixes the target across machines.
- Verified the wrapper's download with an empty cache by supplying HTTPS proxy settings for the session. The proxy settings are not part of the repository.
- Chose ktlint because it checks the application, tests, and Kotlin build scripts. Its first check found inconsistent line breaks in a call chain. Formatting the script resolved both findings without adding suppressions.
- Added JaCoCo to the build. The baseline test covered 3 of 4 lines and 8 of 19 instructions; the installed CLI was launched separately to verify its usage text and exit status.

## 2026-12-02: Domain and storage

- Required forward-only state transitions so a completion time corresponds to one deliberate finish operation. Repeating a state is a no-op, including after completion.
- Used a tag index to avoid scanning unrelated books and a sorted tree to maintain the reading queue across updates. Queue order favors books already in progress, then uses time added within each state.
- Kept versioned UTF-8 JSON records separate from domain objects so file changes do not require domain-model changes. A same-directory temporary file and atomic replacement prevent interrupted writes from leaving half-written data at the original path. Invalid files are reported and preserved.
- Pinned kotlinx.serialization 1.11.0 to retain Kotlin 2.4.0. Maven metadata lists Kotlin 2.4.10 for the 1.12.0 and 1.13.0 libraries.
- Verified round trips, corrupt-file handling, replacement of existing data, tag lookup, and queue order. All 18 tests passed, domain line coverage reached 100%, and ktlint found no issues.
