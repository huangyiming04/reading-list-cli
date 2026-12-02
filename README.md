# Reading List CLI

A Kotlin project for managing a reading list from the command line. The initial CLI prints usage to standard error and exits with status `2`.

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

The build runs JUnit 5 and ktlint, then generates JaCoCo reports. The baseline passes one test and has zero ktlint findings. It covers 3 of 4 lines (75%) and 8 of 19 instructions (42.1%). The unit test checks usage and the returned status; a separate launch checks the actual exit code.

- Test report: `build/reports/tests/test/index.html`
- ktlint reports: `build/reports/ktlint/`
- Coverage reports: `build/reports/jacoco/test/html/index.html` and `build/reports/jacoco/test/jacocoTestReport.xml`

## Layout

`src/main` contains the CLI, and `src/test` contains its tests. The `gradle` directory contains the wrapper and version catalog. `BRANCHING.md` describes the review process, and `PROJECT_LOG.md` records technical decisions.

## References

- [Gradle Wrapper](https://docs.gradle.org/9.7.1/userguide/gradle_wrapper.html)
- [Kotlin Gradle configuration](https://kotlinlang.org/docs/gradle-configure-project.html)
- [JUnit 5](https://docs.junit.org/5.14.4/user-guide/)
- [ktlint Gradle plugin](https://github.com/JLLeitschuh/ktlint-gradle)
- [Gradle JaCoCo plugin](https://docs.gradle.org/9.7.1/userguide/jacoco_plugin.html)
