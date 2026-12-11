# Security

Please report a vulnerability privately rather than in a public issue: through
[a private advisory](https://github.com/sachesi/tote/security/advisories/new) on GitHub,
or by mail to sachesi <xsachesi@pm.me>. Include what you found, how to reproduce it, and
which version you ran; a fix is worked out with you before anything is published.

Only the latest release gets fixes.

## What counts

Tote is a strictly offline Android file manager and document picker. It declares no
`INTERNET` permission, no analytics, and no background services, while holding local
storage access and `REQUEST_INSTALL_PACKAGES` for explicit APK sideloading. The parts
where a mistake matters most:

- The offline and app-private storage boundary. Tote keeps preferences and thumbnail
  caches in app-private storage with backup disabled (`android:allowBackup="false"`).
  Any path that exposes app-private files to another app through `DocumentsProvider` or
  `FileProvider`, or transmits local data off the device, is a vulnerability.
- Path traversal and symlink handling. All `DocumentsProvider` document IDs, picker
  targets (`ACTION_CREATE_DOCUMENT`, `ACTION_OPEN_DOCUMENT`, `ACTION_OPEN_DOCUMENT_TREE`),
  and file operations canonicalize paths and verify root containment without blindly
  following symlinks during recursive delete or copy. A crafted intent, document ID, or
  symlink that reads, overwrites, or deletes files outside the intended location is a
  vulnerability.
- ZIP archive extraction. Archive browsing and extraction validate every entry against
  canonical destination paths (preventing zip-slip) and bound entry counts and
  uncompressed sizes (preventing zip bombs). A crafted archive that writes outside the
  extraction directory or exhausts storage or memory is a vulnerability.
- Untrusted media thumbnails and APK metadata. Thumbnail decoding validates source
  dimensions and pixel counts before allocating bitmaps and isolates malformed images or
  APKs. A crafted file on shared storage or USB media that crashes or hangs the app on
  directory browse is a vulnerability.
- APK installation flow. Package installation may only be invoked by an explicit user
  action on a chosen `.apk` file. Any external intent or file name that triggers package
  installation without explicit confirmation is a vulnerability.

Flaws in Android itself, in external apps launched via Open With, or in debug-signed
local `benchmark` builds are outside this scope.
