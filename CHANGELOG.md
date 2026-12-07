# Changelog

All notable changes to WiFi Audio Streaming (Desktop). Version numbers are
plain numbers (MAJOR.MINOR.PATCH); the tag is v<version>. Release notes of
the versions before 1.3.0 are on the GitHub releases page and in the app
(What's new).

## 1.3.0 - 2026-12-07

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

### Fixes

- "Close to tray" is now off by default: closing the window quits the app
  unless you turn it on in Settings. A choice you already saved is kept.
- `wfas --help`: the menu has more than nine sections, but only 1-9 could be
  opened. Sections 10 and up open by typing their number (a "1" waits for a
  second digit, or for Enter to open section 1), and the key 0 is read.
