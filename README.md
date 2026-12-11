# Tote

Tote (`dev.tote.files`) is a strictly offline Android file manager and system document
picker written in Kotlin and Jetpack Compose for phones, tablets, and Android TV. It
declares no `INTERNET` permission, no analytics, and no background services.

![Tote file browser](docs/screenshot.png)

## What it does

- Browse internal shared storage, SD cards, and USB OTG drives with live mount detection,
  clickable breadcrumbs, quick roots, pinned folder bookmarks, and a dotfiles toggle.
- Act as a system file picker for `ACTION_OPEN_DOCUMENT`, `ACTION_CREATE_DOCUMENT`,
  `ACTION_GET_CONTENT`, and `ACTION_OPEN_DOCUMENT_TREE`, returning scoped `content://`
  URIs so apps on Android TV devices without a working system picker can open and save
  files.
- Adapt automatically between a Material 3 touch interface (drawer on phones, permanent
  side panel on tablets) and a 10-foot D-pad Android TV interface with a scrollable
  sidebar, long-press OK/Menu action side-sheet, and predictable focus restoration.
- Switch on two-panel view in Settings (swipeable single-panel pager in phone portrait,
  side-by-side panels on landscape, tablets, and Android TV) with direct Copy, Move, and
  ZIP Extract actions to the opposite panel.
- Run batch copy, move, rename, delete, and folder creation off the main thread with
  live progress, cancellation, conflict resolution (Overwrite, Skip, Keep Both), and
  symlink-safe recursion.
- Browse `.zip` archives as read-only virtual folders, extract selected or all entries
  with zip-slip and zip-bomb validation, and compress selected files into new `.zip`
  archives using `java.util.zip`.
- Inspect file and recursive folder properties with on-demand streaming SHA-256
  checksums, share or open files in external apps, and sideload `.apk` files on explicit
  user selection.
- Follow the system language across English, Ukrainian, and Russian translations.

## Requirements

- Android 8.0 (API 26) or newer (phones, tablets, and Android TV).

To build from source:

- JDK 21
- Android SDK platform 37 (`platforms;android-37.0`) and Build Tools
- `just` (optional; recipes wrap `./gradlew`, `zipalign`, and `apksigner`)

## Installing

Download `tote-<version>.apk` and `tote-<version>.apk.sha256` from the
[Releases](https://github.com/sachesi/tote/releases) page, verify the checksum, and
install over ADB:

```sh
sha256sum -c tote-0.1.0.apk.sha256
adb install tote-0.1.0.apk
```

## Building

```sh
just check            # Android Lint, debug APK, and R8 benchmark APK
just test             # JVM unit tests
just build-benchmark  # debug-signed R8 APK for local profiling
```

`just apk-release` builds an unsigned release APK, runs 16 KB `zipalign`, signs and
verifies it with `apksigner`, copies the R8 mapping file, and writes a `.sha256` file. It
expects `ANDROID_KEYSTORE`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEYSTORE_PASSWORD` in the
environment:

```sh
ANDROID_KEYSTORE=/path/to/release.jks \
ANDROID_KEY_ALIAS=tote \
ANDROID_KEYSTORE_PASSWORD=... \
just apk-release
```

## License

GNU General Public License v3.0 or later (`GPL-3.0-or-later`). See [LICENSE](LICENSE).
