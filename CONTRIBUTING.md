# Contributing

Bugs and ideas go to the [issue tracker](https://github.com/sachesi/tote/issues); security
problems do not, see [SECURITY.md](SECURITY.md).

Before a change goes in:

- `just check` and `just test` pass. Kotlin compiles with `-Werror`, Android Lint aborts
  on errors, and JVM unit tests cover path safety, archive validation, sorting, and
  ViewModel state transitions.
- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/):
  `feat:`, `fix:`, `perf:`, `build:`, `docs:`, and so on, with an imperative subject
  stating what changed.
- Every visible string lives in XML string resources across `values`, `values-uk`, and
  `values-ru`, with no hardcoded UI copy.
- Keep Tote strictly offline and dependency-light: no `INTERNET` permission, no
  background services, no third-party DI or image-loading libraries, and no native
  archive dependencies.
- Keep both input models working: every user flow must remain usable by touch on phones
  and tablets and by D-pad on Android TV.

## Where things are

    app/src/main/java/dev/tote/files/
      model/    immutable data classes for files, volumes, sort rules, picker requests,
                and preferences
      domain/   pure Kotlin logic: path canonicalization, ZIP validation, MIME and sort
                rules, conflict resolution, and preference codec
      data/     filesystem operations, storage volume monitoring, ZIP archive handling,
                memory and disk LRU thumbnail cache, DocumentsProvider, and FileProvider
      di/       manual application container
      ui/       adaptive Material 3 phone/tablet UI, Android TV D-pad UI, file picker
                flow, dialogs, theme, and FileBrowserViewModel
    app/src/main/res/
      drawable/ local vector icons
      values/   English strings (with values-uk and values-ru translations)
    app/src/test/
      JVM unit tests for domain logic and ViewModel mutations
    justfile    build, lint, test, ADB install, and release signing tasks

## Local builds and testing

Run checks and unit tests with `just` (or `./gradlew` directly):

    just check            # Android Lint plus debug and benchmark APKs
    just test             # JVM unit tests
    just build-debug      # debug APK
    just build-benchmark  # debug-signed R8 APK for profiling on hardware
    just install          # install an already-built APK over ADB

For performance checks on Android TV or low-RAM phones, prefer `just build-benchmark`
over debug builds because Compose behavior differs significantly before R8 optimization.
