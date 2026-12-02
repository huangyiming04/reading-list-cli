# Project log

## 2026-12-02: Build baseline

- Used one Gradle project and the standard `src/main` and `src/test` directories. The CLI and its tests need neither extra modules nor custom source directories.
- Pinned Gradle 9.7.1 and its distribution checksum. Kept Kotlin JVM 2.4.0 with JDK 25.0.5 once `clean build` passed and `javap` confirmed Java 25 bytecode. The explicit Java toolchain fixes the target across machines.
- Verified the wrapper's download with an empty cache by supplying HTTPS proxy settings for the session. The proxy settings are not part of the repository.
- Chose ktlint because it checks the application, tests, and Kotlin build scripts. Its first check found inconsistent line breaks in a call chain. Formatting the script resolved both findings without adding suppressions.
- Added JaCoCo to the build. The baseline test covered 3 of 4 lines and 8 of 19 instructions; the installed CLI was launched separately to verify its usage text and exit status.
