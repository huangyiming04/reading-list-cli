# Reading List CLI

A Kotlin project for managing a reading list from the command line. The domain rules and JSON store are implemented. The CLI still prints usage to standard error and exits with status `2`.

## Requirements

Use JDK 25. Set `JAVA_HOME` to its installation directory or put its `java` on `PATH`. The first build needs network access to download Gradle and the dependencies. The checked-in wrapper supplies Gradle, and the build supplies the Kotlin compiler.

## Build, verify, and run

From the repository root in PowerShell:

```powershell
.\gradlew.bat clean build
.\gradlew.bat test ktlintCheck jacocoTestReport
.\gradlew.bat installDist
.\build\install\reading-list-cli\bin\reading-list-cli.bat
```

From the repository root in Bash:

```bash
./gradlew clean build
./gradlew test ktlintCheck jacocoTestReport
./gradlew installDist
./build/install/reading-list-cli/bin/reading-list-cli
```

For networks that require an HTTPS proxy, pass `-Dhttps.proxyHost` and `-Dhttps.proxyPort` through `GRADLE_OPTS`.

## Toolchain and reports

The wrapper pins Gradle 9.7.1 and verifies the distribution's SHA-256. The build uses Kotlin JVM 2.4.0 and `jvmToolchain(25)`. JDK 25.0.5 passed the build on Windows, and `javap` confirmed Java 25 bytecode. The installed CLI requires Java 25 or later. The version catalog and lockfiles record the plugin and dependency versions.

The build runs JUnit 5 and ktlint, then generates JaCoCo reports. All 18 tests pass with zero ktlint findings. JaCoCo reports 93.9% overall line coverage (168/179), 92.0% overall instruction coverage (1189/1293), 100% domain line coverage (89/89), and 88.4% storage line coverage (76/86).

- Test report: `build/reports/tests/test/index.html`
- ktlint reports: `build/reports/ktlint/`
- Coverage reports: `build/reports/jacoco/test/html/index.html` and `build/reports/jacoco/test/jacocoTestReport.xml`

## Domain and storage

The domain package validates titles, authors, and tags and rejects duplicate title-and-author pairs regardless of case. Each book has a stable UUID. It progresses from `TO_READ` to `READING` to `FINISHED`; skipping or reversing a state is rejected. Repeating a state leaves its timestamps alone.

The tag index maps normalized tags to book IDs so a lookup only visits matches. The reading queue uses a sorted tree: reading books first, then to-read books, then finished books. Within each state it orders by the time added and uses UUID to break ties.

The storage package keeps the versioned UTF-8 JSON records separate from domain objects and rebuilds both indexes when loading. It uses kotlinx.serialization 1.11.0. The default location is `~/.reading-list-cli/reading-list.json`; callers can supply a different `Path`.

Saving writes and flushes a complete temporary file next to the target, then replaces the target atomically. The store rejects invalid files and does not overwrite them. A missing file loads as an empty list. Concurrent read-modify-write sequences are not coordinated.

## Layout

`src/main` contains the CLI, domain model, and storage. `src/test` contains regression tests for those packages. The `gradle` directory contains the wrapper and version catalog. `BRANCHING.md` describes the review process, and `PROJECT_LOG.md` records technical decisions.

## References

- [Gradle Wrapper](https://docs.gradle.org/9.7.1/userguide/gradle_wrapper.html)
- [Kotlin Gradle configuration](https://kotlinlang.org/docs/gradle-configure-project.html)
- [Kotlin serialization](https://kotlinlang.org/docs/serialization.html)
- [JUnit 5](https://docs.junit.org/5.14.4/user-guide/)
- [ktlint Gradle plugin](https://github.com/JLLeitschuh/ktlint-gradle)
- [Gradle JaCoCo plugin](https://docs.gradle.org/9.7.1/userguide/jacoco_plugin.html)
