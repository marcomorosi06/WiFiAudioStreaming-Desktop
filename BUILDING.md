# Building WiFi Audio Streaming (desktop)

Requires **JDK 17** (Eclipse Temurin 17 is what the releases bundle), **CMake**
and a C compiler: the native audio engine and the WFAS v3 module are built
by Gradle through CMake. Keep the line endings of the sources
(`git config --global core.autocrlf false` before cloning): the WFAS v3 module
is checked byte for byte against its `MANIFEST.sha256`.

```bash
git clone https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop.git
cd WiFiAudioStreaming-Desktop
./gradlew run
```

- **Linux**: `cmake`, `gcc` and `make` from your distribution; for the
  packages also `rpm` and `fakeroot` (Fedora: `sudo dnf install cmake gcc make
  rpm-build fakeroot`; Debian/Ubuntu: `sudo apt install cmake build-essential
  rpm fakeroot`).
- **Windows**: MinGW-w64 of MSYS2 UCRT64, not Visual Studio: see
  [below](#windows-what-the-build-needs).
- **macOS 13 or newer**: the Xcode command line tools (`xcode-select --install`)
  and CMake.

### Windows: what the build needs

On Windows the native libraries are built with **MinGW-w64** (CMake generator
"MinGW Makefiles"), not with Visual Studio. Install, once:

1. **JDK 17 or newer**, and **CMake**: `winget install EclipseAdoptium.Temurin.17.JDK Kitware.CMake`
2. **MSYS2** from [msys2.org](https://www.msys2.org), then in its "MSYS2 UCRT64" terminal:
   `pacman -S --needed mingw-w64-ucrt-x86_64-gcc mingw-w64-ucrt-x86_64-make`
3. Add `C:\msys64\ucrt64\bin` to the user PATH, so that `gcc` and
   `mingw32-make` are found by a normal terminal. In PowerShell:
   `[Environment]::SetEnvironmentVariable("Path", [Environment]::GetEnvironmentVariable("Path","User") + ";C:\msys64\ucrt64\bin", "User")`,
   then open a new terminal and check `gcc --version` and `mingw32-make --version`.
4. Keep the line endings of the sources: `git config --global core.autocrlf false`
   before cloning (the WFAS v3 module is checked byte for byte against
   `MANIFEST.sha256`; `.gitattributes` protects it too).

`wfas3.dll` and `audio_engine.dll` then need only DLLs of Windows itself.

## Packages

| What | Command | Output |
|---|---|---|
| Program folder | `./gradlew createReleaseDistributable` | `build/compose/binaries/main-release/app/` |
| Portable .zip and .tar.gz | `./gradlew packagePortableArchives` | `build/packages/` |
| .deb, .rpm (Linux), .dmg (macOS) | `./gradlew packageDistributionForCurrentOS` | `build/compose/binaries/main/` |

Windows has no installer: the release offers the portable .zip.

### Versions

`appVersion` in `build.gradle.kts` (6.0.0) is the number the installers
carry. It was moved 4 majors ahead in the past, and an installer upgrades
only to a higher number, so it stays there. The version of the program is
`displayVersion`, the same number with the major 4 lower (**2.0.0**): the app,
`CHANGELOG.md` (`## <version> - <date>`), `Changelog.kt` and the tag
(`v<version>`) all use it, and the release workflow checks that they agree.

## Licences: what the build checks

- **Every licence text is the upstream one.** `scripts/licence-copies.lock`
  pins each text copied into `src/main/resources/licenses/` (repository and
  commit, a Maven jar and version, or a release archive and its SHA-256; the
  SHA-256 of the text with LF line endings). `verifyLicenceCopies` (every
  build) checks each copy, that the app's own `LICENSE.txt` is `LICENSE.md`,
  that `licenses/wfas3/` is the module's LICENSE and NOTICE, and that every
  file is listed in `files.txt` and named in `README.txt`.
  `python3 scripts/check-licence-copies.py --online` also reads every text
  upstream at its pinned commit (the release workflow runs it).
- **Every jar and native library has its licence.** `checkLicenceInventory`
  (before any package) compares every jar of the package, with its exact
  version, and every native file inside the JavaCPP jars with
  `licence-inventory.lock`: a missing entry, `UNKNOWN`, or a text that is not
  in `licenses/` stops the build. The rules for native files (`!/`) come first,
  so the libraries inside the FFmpeg jar do not take the FFmpeg licence.
- **FFmpeg is the pinned LGPL build.** `verifyFfmpegNatives` accepts only the
  FFmpeg jar pinned in `scripts/ffmpeg-natives.lock`, and only if every FFmpeg
  library in it says "LGPL version 3 or later", without `--enable-gpl` or
  `--enable-nonfree`.
- **No Microsoft runtime in the packages.** The JavaCPP Windows jar is
  rewritten without the Visual C++ runtime and Universal CRT DLLs it carries
  (`StripMicrosoftRuntime` in `build.gradle.kts`).
- **The source goes with the binaries.** `scripts/package-sources.sh` packs the
  program, the JavaCPP Presets at the commit of their tag and every source
  `ffmpeg/cppbuild.sh` downloads (checked against `scripts/ffmpeg-sources.lock`),
  the Temurin source and the AppImage runtime sources, into
  `wifi-audio-streaming-desktop-<version>-source.tar.xz`.

When a dependency changes: update its text with
`python3 scripts/check-licence-copies.py --fetch NAME --commit COMMIT`, the
notes in `licenses/README.txt` and `THIRD_PARTY_NOTICES.md`, then
`./gradlew checkLicenceInventory -PwriteLicenceInventory=true --no-configuration-cache`
(all five platforms in one run), fix every `UNKNOWN`, and commit.

## Releasing

`.github/workflows/release.yml` runs for every `v*` tag:

1. **checks**: the tag is `v<displayVersion>`; the first section of
   `CHANGELOG.md` is `## <version> - <date>`, with nothing left above it
   ("Unreleased") and the date of the tagged commit; the latest `Changelog.kt` entry is that version;
   the WFAS v3 module matches its `MANIFEST.sha256` files; every licence text
   is still the upstream one; the pinned files below exist; the AppStream
   metadata of the AppImage is valid; the Gradle wrapper is Gradle's.
2. **test**: the project's own checks, those of `./gradlew check`, must pass
   before anything is built.
3. **packages**: every package is built twice, on fresh machines, from
   different folders, with another time zone, umask and locale, Gradle
   checking every download strictly (`--dependency-verification=strict`).
4. **reproducible**: the two builds must agree: the .deb, the .rpm and the
   portable .zip and .tar.gz byte for byte, the program folder file by file,
   and every file of the .app inside the .dmg and of the AppImage. The .dmg
   container itself cannot be identical (a fresh volume id and dates every
   time), and the .AppImage container is not compared. If they differ: a
   diffoscope report, and no draft.
5. **sources** and **draft**: the source archive, `SHA256SUMS`, a build
   provenance attestation, and a draft release (a normal release, not a
   pre-release). Publish it by hand after reading it.

Publishing starts `.github/workflows/verify-release.yml`: it downloads the
published files and checks them against `SHA256SUMS`, checks that each one has
the build provenance attestation of `release.yml`, and that the AppImages come
with their `.zsync`. If it fails, take the release back to a draft.

The AppImage: its desktop entry and AppStream metadata are in
`packaging/linux/`, and `scripts/write-metainfo.sh` puts them into the AppDir
with the version and the date of `CHANGELOG.md`. The screenshots of the
catalogues are `images/*.jpg` on the default branch: replace them there, with the
same names, and the catalogues follow. Do not rename the `.AppImage` or leave
out the `.AppImage.zsync` when publishing: the AppImages already installed look
for that name in the latest release.

What makes the builds reproducible: jars and archives without file times, in
a fixed order and with fixed permissions; the jars the Compose plugin writes
again get a fixed time and keep their plain names (`fixJarTimes` in
`build.gradle.kts`); a fixed copyright line, where jpackage would write the
year of the day; `SOURCE_DATE_EPOCH` from the date of the tagged commit (the
.deb, and the man page year); the rpm macros `%use_source_date_epoch_as_buildtime`,
`%clamp_mtime_to_source_date_epoch` and `%_buildhost`; native code compiled with
`-ffile-prefix-map=<sources>=/src` and `<build>=/build`, Windows DLLs linked
with `-Wl,--no-insert-timestamp`, `ZERO_AR_DATE=1` on macOS; the pinned
Temurin, appimagetool and AppImage runtime.

### Once, before the first release

Run these on Linux, from the root of the repository, read each result, and
commit it:

```bash
scripts/write-gradle-verification.sh
TEMURIN_VERSION=17.0.20+8 bash scripts/package-sources.sh --write-lock /tmp/wifi-audio-streaming-desktop-source.tar.xz
./gradlew checkLicenceInventory -PwriteLicenceInventory=true --no-configuration-cache
```

- `scripts/write-gradle-verification.sh` writes
  `scripts/gradle-verification-metadata.xml`: the SHA-256 of every file Gradle
  downloads, the platform jars of all five systems included. It lives in
  `scripts/`, not in `gradle/`: there Gradle would check every build, and an
  IDE asks for sources and javadoc no release needs. The release copies it
  into `gradle/` (ignored by git). Nothing is trusted by name or pattern.
- `scripts/package-sources.sh --write-lock` writes `scripts/ffmpeg-sources.lock`:
  for each source, its SHA-256, the place it came from and the name it is kept
  under. Where a project moved its releases (zlib, OpenSSL, libxml2), the
  script takes them from that project's own archive (`alternatives()`); libxml2
  2.9.12 now exists only as GNOME's `.tar.xz`, checked against GNOME's
  `.sha256sum` too. Every download gives up after 20 s without a connection,
  60 s below 1 KiB/s or 30 min in all, so a dead server stops the script with
  an error instead of hanging.
- `licence-inventory.lock` must have no `UNKNOWN` line.

Run them again whenever a dependency, the Gradle plugins or the JavaCPP
Presets change.

### Each release

1. Set `appVersion` in `build.gradle.kts` (installer number: version + 4 on
   the major).
2. Turn `## Unreleased` of `CHANGELOG.md` into `## <version> - <YYYY-MM-DD>`,
   with the date of the commit you will tag, and add the entry to
   `src/main/kotlin/Changelog.kt`.
3. Run `./gradlew check`: the release runs the same checks. Commit, then tag and push: `git tag v<version>` and
   `git push origin v<version>`.
4. Wait for the workflow, read the draft release, publish it.
5. Wait for *Verify published release*.
