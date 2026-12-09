# Changelog

All notable changes to WiFi Audio Streaming (Desktop). Version numbers are
plain numbers (MAJOR.MINOR.PATCH); the tag is v<version>. Release notes of
the versions before 1.3.0 are on the GitHub releases page and in the app
(What's new).

## 1.3.0 - 2026-12-07

### Audio under heavy games (Linux, Windows, macOS)

- The capture no longer cuts its backlog: under a heavy game (Red Dead
  Redemption 2 through Proton) the capture thread falls behind now and then,
  and the backlog it then cut once every ~2 s was real audio, a glitch every
  2 s on the client. It is now recovered gradually: for a few seconds each
  read takes 1% more audio and resamples it (17 cents of pitch, no gap). Only
  a backlog above 200 ms is still cut at once.
- Windows: the queued audio left by a late read is now recovered the same
  way; before, it stayed queued for good (up to 1 s more latency). Sleep(1)
  in the capture loop now lasts 1 ms (timeBeginPeriod while streaming) instead
  of a 15.6 ms timer tick, which made the reads come in bursts. The capture
  thread runs in MMCSS "Pro Audio", the class Windows gives audio threads.
- macOS: the capture ring no longer drops 100 ms at once when the reader is
  late; it recovers the same way, and cuts only above about 300 ms.
- The "live" dots of the window pulse only while the window has the focus:
  the endless animation redrew the window at every screen frame, drawn by the
  CPU on Linux, taking time from the capture behind a game.

### Licences, checked by every build

- Every licence text copied from another project is pinned in
  `scripts/licence-copies.lock`: repository, commit and SHA-256 (text with LF
  line endings). It takes over the record of the former `licenses/SOURCES.txt`
  (same texts, same commits); texts taken from jars on Maven Central and from
  release archives are pinned too, by version and by archive SHA-256.
- New Gradle task `verifyLicenceCopies` (run by every build) and
  `scripts/check-licence-copies.py` (with `--online` in the release workflow)
  replace `scripts/check-licence-texts.py` and
  `scripts/fetch-missing-license-texts.sh`.
- New `licence-inventory.lock` and Gradle task `checkLicenceInventory`: every
  jar of the packages, with its exact version, and every native file inside
  the JavaCPP jars must have its licence texts; a missing entry or `UNKNOWN`
  stops the packaging. `-PwriteLicenceInventory=true` writes the entries of all
  five release platforms in one run.
- Ktor: the notes named ktor-http, which the app does not ship.
- Windows: the Microsoft Visual C++ runtime and Universal CRT DLLs that come
  inside the JavaCPP jar are no longer shipped (proprietary, with no licence
  text that can be pinned). The build removes them from that jar; Windows 10
  and 11 provide the Universal CRT, and the Java runtime of the app brings
  the Visual C++ runtime.
- The notices moved from `third_party_licenses.txt` to `licenses/README.txt`;
  new `licenses/files.txt`, and the app's own licence and notice in
  `licenses/wifi-audio-streaming/`.
- Added the texts that were missing: GCC runtime (`COPYING3`,
  `COPYING.RUNTIME`, for libgcc, libssp and libstdc++ on Windows) and the
  mingw-w64 runtime (`COPYING`, `COPYING.MinGW-w64-runtime.txt`).
- Settings > Open-source licenses now lists every licence text inside the app
  and shows each one, offline; `wfas --licenses` prints `licenses/README.txt`.
- `THIRD_PARTY_LICENSES.md` is now `THIRD_PARTY_NOTICES.md`.

### Releases, reproducible and checked

- Every package is built twice by the release workflow, on independent
  machines with another folder, time zone, umask and locale, and the two
  builds must agree (BUILDING.md, "Releasing"); otherwise a diffoscope report
  and no release.
- Jars and portable archives have no file times and a fixed order; the
  native libraries are built with `-ffile-prefix-map`, without link time
  stamps on Windows and with `ZERO_AR_DATE` on macOS; .deb and .rpm take
  their dates from the tagged commit; the man page takes its year from it.
- Gradle checks every download of a release build against
  `scripts/gradle-verification-metadata.xml` (`--dependency-verification=strict`);
  `scripts/write-gradle-verification.sh` writes it, for all five platforms.
- The release carries `wifi-audio-streaming-desktop-<version>-source.tar.xz`:
  the program, the JavaCPP Presets at the commit of their tag, every FFmpeg
  source (checked against `scripts/ffmpeg-sources.lock`), the Temurin source
  and the AppImage runtime sources. It replaces the
  `-third-party-sources.tar` archive and `scripts/package-third-party-sources.sh`.
  Sources whose projects moved them come from those projects' own archives
  (zlib, OpenSSL; libxml2 2.9.12 as GNOME's `.tar.xz`, also checked against
  GNOME's `.sha256sum`); the lock records where each came from. Every download
  has time limits, so a server that does not answer stops the script with an
  error.
- Before building, the workflow checks the tag against the version, the
  CHANGELOG and `Changelog.kt`, the WFAS v3 module against its manifests,
  the licence texts online, and the pinned files. Drafts are normal
  releases, with `SHA256SUMS` and a build provenance attestation.
- Version numbers: 1.3.0 in the app, the CHANGELOG and the tag (`v1.3.0`);
  the installers keep the number 5.3.0 (BUILDING.md, "Versions").
- New `BUILDING.md` and `SECURITY.md`.

### Fixes

- "Close to tray" is now off by default: closing the window quits the app
  unless you turn it on in Settings. A choice you already saved is kept.
- `wfas --help`: the menu has more than nine sections, but only 1-9 could be
  opened. Sections 10 and up open by typing their number (a "1" waits for a
  second digit, or for Enter to open section 1), and the key 0 is read.
