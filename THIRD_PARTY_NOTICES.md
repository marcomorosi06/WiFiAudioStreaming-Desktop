# Third-Party Software & Licenses — WiFi Audio Streaming (Desktop)

Copyright (c) 2025-2026 Marco Morosi and contributors. The app is licensed
under the **EUPL v1.2** (see `LICENSE.md`), except for the files listed in
"Not under the EUPL" below.

This page summarises the licences of what the desktop packages contain. The
complete, authoritative list (every component with its version, copyright and
licence) is
**[`src/main/resources/licenses/README.txt`](src/main/resources/licenses/README.txt)**,
and the full text of every licence it names is in the same folder,
**[`src/main/resources/licenses/`](src/main/resources/licenses/)**, listed in
[`files.txt`](src/main/resources/licenses/files.txt). Where each text was copied
from (repository, commit, SHA-256) is pinned in
[`scripts/licence-copies.lock`](scripts/licence-copies.lock). All of it is inside
the app: Settings > *Open-source licenses* (every text, readable offline),
`wfas licenses`, and the `licenses/` folder of the WiFiAudioStreaming jar.

## Not under the EUPL

| File | Origin | Terms |
|---|---|---|
| [`src/main/native/wfas3/core`](src/main/native/wfas3/core), without `third_party/` (the WFAS v3 specification and C reference core) | This project | [MIT License](src/main/native/wfas3/core/LICENSE), Copyright (c) 2026 Marco Morosi. `third_party/` and some test data keep their own terms: [`NOTICE`](src/main/native/wfas3/core/NOTICE). |
| `src/main/resources/raw/connection_sound.wav`, `src/main/resources/raw/disconnection_sound.wav` | Free sounds | No restriction: they can be used, changed and redistributed, also commercially, with no attribution required. |
| `packaging/linux/eu.marcomorosi.wifiaudiostreaming.metainfo.xml` (AppStream metadata) | This project | [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/), so that software catalogues can copy it. |

## Credits for the app's own content

- **Tux**: the image of Tux in the app was generated with ChatGPT; Tux was
  originally drawn by Larry Ewing (lewing@isc.tamu.edu) with The GIMP.
- **WFAS v2 protocol**: the C reference implementation is published separately
  under the MIT License ([`wfas-protocol`](https://github.com/marcomorosi06/wfas-protocol),
  © 2026 Marco Morosi). It is not bundled in this app.
- **WFAS v3 protocol**: the specification and the C reference core are in
  [`src/main/native/wfas3/core`](src/main/native/wfas3/core), under the MIT
  License ((c) 2026 Marco Morosi), and the core is compiled into the app
  (`libwfas3`). The code of the app that uses it (the native glue and the
  Kotlin code) is under the EUPL.

## What the packages contain

| Component | Licence |
|---|---|
| FFmpeg 6.1.1 (`org.bytedeco:ffmpeg:6.1.1-1.5.10`, no GPL components), separate shared libraries | **LGPL-3.0-or-later** (configured with `--enable-version3`; `libavutil` reports "LGPL version 3 or later") |
| Compiled into FFmpeg: zlib, LAME, Speex, Opus, OpenCORE AMR, VisualOn AMR-WB, OpenSSL 3.2.0, OpenH264, libvpx, FreeType, libxml2, SRT, libwebp, libaom, SVT-AV1, nv-codec-headers, Vulkan-Headers; on Windows also mfx_dispatch, winpthreads and the GCC runtime | zlib, LGPL-2.0-or-later (LAME), BSD-2/BSD-3/BSD-3-Clear, Apache-2.0, FreeType License, MIT, MPL-2.0 (SRT), AOM Patent License 1.0, GCC Runtime Library Exception |
| Separate libraries in the FFmpeg jar: alsa-lib 1.2.10 and Raspberry Pi userland (linux-arm64), libdrm (linux-x86_64) | LGPL-2.1-or-later, BSD-3-Clause, MIT |
| JavaCPP, JavaCV, JavaCPP Presets 1.5.10 (Java bindings only for the presets other than FFmpeg) | Apache-2.0 or GPL-2.0 with Classpath Exception |
| Skiko 0.8.18 with Skia m126 and HarfBuzz, FreeType, ICU 74, libjpeg-turbo, libpng, libwebp, Expat, zlib, Wuffs, piex, Adobe DNG SDK | Apache-2.0, BSD-3-Clause, MIT, FreeType License, Unicode License v3, IJG, libpng-2.0, zlib, DNG SDK License |
| Kotlin, kotlinx (coroutines, datetime, io, serialization, atomicfu), Compose Multiplatform and the AndroidX libraries it uses, Ktor, ZXing, JNA (with libffi), dorkbox, Javassist, Java UUID Generator, JetBrains annotations | Apache-2.0 (JNA and Javassist used under Apache-2.0; libffi MIT; dorkbox include MIT, BSD-3-Clause and CC0 code) |
| `libwfas3` (WFAS v3): the WFAS v3 reference core, HACL* (hacl-packages) with the KaRaMeL headers, libcrux ML-KEM-768, fiat-crypto (Curve25519 field arithmetic), libopus 1.5.2; source in [`src/main/native/wfas3`](src/main/native/wfas3), each file pinned by SHA-256 | MIT (WFAS v3 core, HACL*, libcrux, fiat-crypto used under MIT), Apache-2.0 (KaRaMeL headers), BSD-3-Clause (libopus, with royalty-free patent licences); on Windows also the GCC runtime (libgcc, libssp; GCC Runtime Library Exception) and the mingw-w64 runtime (ZPL-2.1, public domain), statically linked; the same runtime code is in the app's own `audio_engine.dll` on Windows |
| Bouncy Castle 1.86 (`bcprov`) | Bouncy Castle Licence (MIT) |
| SLF4J 2.0.16 / 2.0.9 | MIT |
| Java runtime: Eclipse Temurin 17.0.20+8 | GPL-2.0 with Classpath Exception (notices in the runtime's `legal` folder) |
| AppImage type2-runtime 20251108 (`.AppImage` files only) with libfuse 3.15.0, squashfuse, Zstandard, zlib, musl, mimalloc | MIT, LGPL-2.1, BSD-2/BSD-3, zlib |

None of these is under the GPL in a way that reaches the app: FFmpeg is the
build without GPL components, in separate shared libraries you can replace, the
Java runtime has the Classpath Exception and the GCC runtime the GCC Runtime
Library Exception. So the packages are distributed under the EUPL v1.2, and
each third-party component stays under its own licence.

## How the build keeps this true

- **FFmpeg is pinned and checked before packaging.** The FFmpeg jar of each
  platform must have the SHA-256 pinned in
  [`scripts/ffmpeg-natives.lock`](scripts/ffmpeg-natives.lock), and Gradle
  (`verifyFfmpegNatives`, run before every package) reads every FFmpeg library
  in it: it must say "LGPL version 3 or later", and none may have been
  configured with `--enable-gpl` or `--enable-nonfree`. `./gradlew
  pinFfmpegNatives` checks the jars of all five release platforms the same way
  before it writes the lock. So a GPL or non-free FFmpeg cannot reach a package
  by mistake, and the jar packaged is the one the notes and the sources
  describe.
- **The licence texts are the upstream ones.** Every text copied from another
  project is pinned in [`scripts/licence-copies.lock`](scripts/licence-copies.lock)
  (commit and SHA-256 of the text, line endings made LF). Gradle
  (`verifyLicenceCopies`, run by every build) checks each copy against it, and
  that every file of `licenses/` is in `files.txt` and named in `README.txt`;
  [`scripts/check-licence-copies.py`](scripts/check-licence-copies.py) does the
  same and, with `--online`, reads each text upstream again at the pinned commit
  (the release workflow runs it).
- **Every jar and native library has its licence.** Before any package is made,
  Gradle (`checkLicenceInventory`) compares every jar of the package, with its
  exact version, and every native file inside the JavaCPP jars with
  [`licence-inventory.lock`](licence-inventory.lock): a component missing there,
  marked `UNKNOWN`, or pointing to a text that is not in `licenses/` stops the
  build.
- **The sources go with the binaries.** The release workflow packs the
  third-party sources (below) in the same run, and the release is made only if
  both the packages and the sources were made.

## Source code

Every release has, next to the packages,
`wifi-audio-streaming-desktop-<version>-source.tar.xz`, made by
[`scripts/package-sources.sh`](scripts/package-sources.sh): the program itself at
the release tag,
the JavaCPP Presets build scripts and patches with the source of FFmpeg and of
every library compiled into it, the OpenJDK source of the bundled Eclipse
Temurin runtime, and the source of the AppImage runtime with libfuse and
squashfuse, and `ffmpeg-natives.lock`, which names the FFmpeg jars those sources
are for. The source of the app itself is this repository at the release tag.

FFmpeg is loaded at run time from `ffmpeg-6.1.1-1.5.10-<platform>.jar` as
separate shared libraries: you can replace them with your own build of FFmpeg
6.1.1 (same file names and ABI) by replacing that jar with one that contains
your libraries at the same paths.
