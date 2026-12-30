WiFi Audio Streaming (Desktop) - licences and third-party notices
=================================================================

Copyright (c) 2025-2026 Marco Morosi and contributors.

The source code of WiFi Audio Streaming is licensed under the European Union
Public Licence v1.2 (EUPL-1.2): its text is licenses/wifi-audio-streaming/LICENSE.txt
(LICENSE.md of the source repository), and licenses/wifi-audio-streaming/NOTICE.txt
is the notice of the app. Source: https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop

The app ships with the third-party components listed below. Each keeps its
own licence. The full text of every licence named here is inside the app, in
the folder "licenses/" that holds this file (in the WiFiAudioStreaming jar);
licenses/files.txt lists every file of it, and Settings > About > Open-source
licences shows each one. Where each text was copied from (repository, commit,
SHA-256) is pinned in scripts/licence-copies.lock of the source repository,
and every build checks the texts against it. The complete
source code of the third-party components that require it is attached to
every release as wifi-audio-streaming-desktop-<version>-source.tar.xz
(section 9).

This file describes the packages published after v1.2. Sections: 1 content
of the app not under the EUPL, 2 FFmpeg, 3 graphics engine, 4 Java and
Kotlin libraries, 5 WFAS v3 native module, 6 Java runtime, 7 AppImage
runtime, 8 patents, 9 source code.


1. CONTENT OF THE APP NOT UNDER THE EUPL, AND OTHER CREDITS
-----------------------------------------------------------

Sounds (raw/connection_sound.wav, raw/disconnection_sound.wav)
  Free sounds, with no restriction: they can be used, changed and
  redistributed, also for a commercial purpose, with no attribution
  required.

Tux
  The image of Tux in the app was generated with ChatGPT. Tux was originally
  drawn by Larry Ewing <lewing@isc.tamu.edu> with The GIMP.

WFAS v2 protocol
  The WiFi Audio Streaming wire protocol is this project's own. Its C
  reference implementation is published separately under the MIT License
  (Copyright (c) 2026 Marco Morosi, https://github.com/marcomorosi06/wfas-protocol)
  and is not part of this app.

WFAS v3 protocol
  The v3 protocol is also this project's own. Its specification and its C
  reference core are under the MIT License, not the EUPL (Copyright (c)
  2026 Marco Morosi, licenses/wfas3/LICENSE). They are in the folder
  src/main/native/wfas3/core of the source repository; the
  core is part of the app: see section 5.


2. FFMPEG (AAC/Opus encoding for the HTTP server, legacy audio capture)
-----------------------------------------------------------------------

FFmpeg 6.1.1, as built by the Bytedeco JavaCPP Presets 1.5.10
(org.bytedeco:ffmpeg:6.1.1-1.5.10, the build without GPL components):
libavcodec, libavformat, libavfilter, libavdevice, libavutil,
libswresample, libswscale, and their JNI wrappers (libjni*).

  Licence: GNU Lesser General Public License, version 3 or later
  (LGPL-3.0-or-later). The build is configured with --enable-version3 and
  without --enable-gpl or --enable-nonfree; libavutil reports
  "LGPL version 3 or later" on every platform. The LGPL v3 is a set of
  additional permissions on top of the GNU GPL v3, so both texts apply.
  Copyright (c) the FFmpeg developers. FFmpeg is a trademark of Fabrice
  Bellard, originator of the FFmpeg project.
  Texts: licenses/ffmpeg/COPYING.LGPLv3, licenses/ffmpeg/COPYING.GPLv3,
         licenses/ffmpeg/LICENSE.md

  The build takes no other FFmpeg: the jar of each platform must have the
  SHA-256 pinned in scripts/ffmpeg-natives.lock of the source repository,
  and before any package is made the build reads every FFmpeg library in it
  and refuses one that does not say "LGPL version 3 or later", that was
  configured with --enable-gpl or --enable-nonfree, or a libpostproc (which
  only GPL builds have).

  The FFmpeg libraries are separate shared libraries, loaded at run time
  from the ffmpeg-6.1.1-1.5.10-<platform>.jar of the app. You may replace
  them with your own build of FFmpeg 6.1.1 (same file names, same ABI) by
  replacing that jar with one that contains your libraries at the same
  paths.

  Bytedeco built them with ffmpeg/cppbuild.sh of javacpp-presets 1.5.10,
  which modifies some sources before building: FFmpeg (ffmpeg.patch,
  ffmpeg-macosx.patch on macOS, and in-place edits), LAME (lame.patch),
  OpenSSL (openssl-android.patch) and libvpx on linux-arm64
  (libvpx-linux-arm.patch). The script and the patches are in the
  third-party source archive (section 9). These libraries are compiled into
  the FFmpeg libraries above:

  zlib 1.3.1 ....................... zlib License       licenses/zlib/
  LAME 3.100 ....................... LGPL-2.0-or-later  licenses/lame/
  Speex 1.2.1 ...................... BSD-3-Clause       licenses/speex/
  Opus 1.3.1 ....................... BSD-3-Clause       licenses/opus/
  OpenCORE AMR 0.1.6 ............... Apache-2.0         licenses/opencore-amr/
  VisualOn AMR-WB encoder 0.1.3 .... Apache-2.0         licenses/vo-amrwbenc/
  OpenSSL 3.2.0 .................... Apache-2.0         licenses/openssl/
  OpenH264 2.4.0 ................... BSD-2-Clause       licenses/openh264/
  libvpx 1.13.1 .................... BSD-3-Clause, with an additional
                                     patent grant       licenses/libvpx/
  FreeType 2.13.2 .................. FreeType License   licenses/freetype/
  libxml2 2.9.12 ................... MIT                licenses/libxml2/
  SRT 1.5.3 ........................ MPL-2.0            licenses/srt/
  libwebp 1.3.2 .................... BSD-3-Clause, with an additional
                                     patent grant       licenses/libwebp/
  libaom 3.8.0 ..................... BSD-2-Clause and Alliance for Open
                                     Media Patent License 1.0
                                                        licenses/libaom/
  SVT-AV1 1.8.0 .................... BSD-3-Clause-Clear and Alliance for
                                     Open Media Patent License 1.0
                                                        licenses/svt-av1/
  nv-codec-headers 12.1.14.0 ....... MIT (linux-x86_64, linux-arm64,
                                     windows-x86_64)    licenses/nv-codec-headers/
  Vulkan-Headers ................... Apache-2.0 (headers of the build
                                     environment)       licenses/vulkan-headers/,
                                                        licenses/apache-2.0/
  Intel Media SDK dispatcher (mfx_dispatch) 1.35.1
                                     BSD-3-Clause (windows-x86_64)
                                                        licenses/mfx-dispatch/
  mingw-w64 winpthreads ............ MIT and BSD-style (windows-x86_64)
                                                        licenses/winpthreads/
  GCC 11.3.0 runtime (libgcc, libstdc++; windows-x86_64)
                                     GPL-3.0 with the GCC Runtime Library
                                     Exception 3.1, which allows it in
                                     programs under any licence
                                                        licenses/gcc/

  The source code of SRT (MPL-2.0) and of every library above is in the
  third-party source archive of each release (section 9); the source of SRT
  is also at https://github.com/Haivision/srt/tree/v1.5.3

  The same jar also contains these separate libraries:
  linux-arm64:
    alsa-lib 1.2.10 (libasound.so.2) ......... LGPL-2.1-or-later
                                               licenses/alsa-lib/
    Raspberry Pi userland (libbcm_host.so, libvcos.so, libvchiq_arm.so),
    commit 96a7334 ........................... BSD-3-Clause
                                               licenses/raspberrypi-userland/
  linux-x86_64:
    libdrm (libdrm.so.2), as found in Bytedeco's build environment
                                               MIT  licenses/libdrm/

Bytedeco JavaCPP, JavaCV and JavaCPP Presets 1.5.10
  On Windows, the JavaCPP jar as published also carries the Microsoft
  Visual C++ runtime and the Universal CRT (vcruntime140, msvcp140,
  concrt140, vcomp140, ucrtbase, api-ms-win-*). The app does not ship them:
  the build removes them from that jar. Windows 10 and 11 include the
  Universal CRT, and the Visual C++ runtime is the one the Java runtime of
  the app already brings.
  Java code, JNI glue (libjnijavacpp) and the Java bindings of the presets
  (artoolkitplus, flycapture, leptonica, libdc1394, libfreenect,
  libfreenect2, librealsense, librealsense2, openblas, opencv, tesseract,
  videoinput). These binding jars come with JavaCV and contain Java classes
  only: none of the native libraries of those projects is in the app.
  Licence: Apache-2.0, or GPL-2.0 with the Classpath Exception, at your
  choice. Copyright (c) Samuel Audet and contributors.
  Texts: licenses/bytedeco-javacpp/, licenses/bytedeco-javacv/,
         licenses/bytedeco-javacpp-presets/


3. GRAPHICS ENGINE (Compose for Desktop)
----------------------------------------

Skiko 0.8.18 (libskiko-<platform>, skiko-awt) ... Apache-2.0  licenses/skiko/
  Copyright JetBrains s.r.o.
  It contains Skia (JetBrains build m126-6bfb13368b, commit 6bfb133 of
  https://github.com/JetBrains/skia), with these libraries compiled in:

  Skia ............................. BSD-3-Clause       licenses/skia/
  HarfBuzz (commit b74a7ec) ........ MIT ("Old MIT")    licenses/harfbuzz/
  FreeType (commit a464242) ........ FreeType License   licenses/freetype/
  ICU 74 ........................... Unicode License v3 licenses/icu/
  libjpeg-turbo 2.1.4 .............. IJG License, BSD-3-Clause and zlib
                                     License            licenses/libjpeg-turbo/
  libpng 1.6.43 .................... PNG Reference Library License v2
                                     (v1 for older code) licenses/libpng/
  libwebp (commit 845d547) ......... BSD-3-Clause, with an additional
                                     patent grant       licenses/libwebp/
  Expat 2.5.0 ...................... MIT                licenses/expat/
  zlib 1.3.0.1 (Chromium) .......... zlib License       licenses/zlib/
  Wuffs (commit e3f919c) ........... Apache-2.0         licenses/wuffs/
  piex (commit bb217ac) ............ Apache-2.0         licenses/piex/
  Adobe DNG SDK (commit c8d0c9b) ... DNG SDK License    licenses/dng-sdk/

  This software is based in part on the work of the Independent JPEG Group.
  Portions of this software are copyright (c) 2023 The FreeType Project
  (www.freetype.org). All rights reserved. [FreeType 2.13.2, in FFmpeg]
  Portions of this software are copyright (c) 2024 The FreeType Project
  (www.freetype.org). All rights reserved. [FreeType commit a464242, in Skia]


4. JAVA AND KOTLIN LIBRARIES
----------------------------

Unless noted, under the Apache License 2.0 (licenses/apache-2.0/LICENSE-2.0.txt),
with each project's own copy, and its NOTICE where it has one, in
licenses/<project>/.

  Kotlin standard library 2.1.0 (and kotlin-stdlib-jdk7/jdk8 1.9.24)
    Copyright JetBrains s.r.o. and respective authors and developers.
    Contains code derived from GWT (Apache-2.0), Guava (Apache-2.0) and
    Boost (Boost Software License 1.0) ........ licenses/kotlin/
  kotlinx.coroutines 1.9.0 ..................... licenses/kotlinx-coroutines/
  kotlinx-datetime 0.6.0 ....................... licenses/kotlinx-datetime/
  kotlinx-io 0.5.4 ............................. licenses/kotlinx-io/
  kotlinx.serialization 1.7.3 .................. licenses/kotlinx-serialization/
  kotlinx-atomicfu 0.23.2 ...................... licenses/kotlinx-atomicfu/
  JetBrains Java Annotations 23.0.0 ............ licenses/jetbrains-annotations/
  Compose Multiplatform 1.7.3 (runtime, foundation, animation, ui,
    material, material3, material icons core and extended), with the
    AndroidX libraries it uses (annotation 1.8.0, collection 1.4.0,
    arch core-common 2.2.0, lifecycle 2.8.4 and 2.8.5)
    Copyright JetBrains s.r.o. and The Android Open Source Project
                                                licenses/compose-multiplatform/
  Ktor 3.0.3 (ktor-network, ktor-io, ktor-utils)
    ............................................ licenses/ktor/
  ZXing Core 3.5.3 (pairing QR codes: encoding, and decoding from the
    webcam) .................................... licenses/zxing/
  Java Native Access 5.13.0 (jna-jpms, jna-platform-jpms)
    Apache-2.0 or LGPL-2.1-or-later, used here under Apache-2.0. Its native
    library contains libffi (MIT) .............. licenses/jna/
  dorkbox SystemTray 4.4, Utilities 1.46, Collections 2.4, Desktop 1.1,
    Executor 3.13, JNA 1.2, OS 1.8, Updates 1.1
    Copyright Dorkbox LLC. Each LICENSE lists the code it contains from
    other projects, under Apache-2.0, MIT, BSD-3-Clause and CC0
                                                licenses/dorkbox/
  Javassist 3.29.2-GA (used by dorkbox)
    MPL-1.1, LGPL-2.1-or-later or Apache-2.0, used here under Apache-2.0.
    Copyright (C) 1999- Shigeru Chiba ......... licenses/javassist/
  Java UUID Generator 4.2.0 .................... licenses/java-uuid-generator/
  Bouncy Castle 1.86 (bcprov): Bouncy Castle Licence (MIT)
    ............................................ licenses/bouncycastle/
  SLF4J API 2.0.16 and SLF4J NOP 2.0.9: MIT .... licenses/slf4j/


5. WFAS V3 NATIVE MODULE (libwfas3: pairing, handshake, encryption, Opus)
-------------------------------------------------------------------------

The library libwfas3 (libwfas3.so, wfas3.dll, libwfas3.dylib, in the folder
native/ of the WiFiAudioStreaming jar) is built from the folder
src/main/native/wfas3 of the source repository. The build checks every file
against MANIFEST.sha256 there. Compiled into it:

  WFAS v3 reference core (draft 8) . MIT                licenses/wfas3/
    Copyright (c) 2026 Marco Morosi. wfas.c, wfas_tp.c, wfas_tp_mlkem.c.
    Its NOTICE (licenses/wfas3/NOTICE) lists the components below and
    reproduces their licences in full.
  HACL* (hacl-packages, commit 05c3d8fb321ed65e3db3a6a8b853019e86fb40a2)
    X25519, ChaCha20-Poly1305, SHA-2, HMAC, HKDF, HMAC-DRBG
                                     MIT                licenses/hacl-star/
    Copyright (c) 2016-2022 INRIA, CMU and Microsoft Corporation;
    Copyright (c) 2022-2023 HACL* Contributors; Copyright (c) 2022 Cryspen
    Sarl. Distributed by Cryspen under MIT or Apache-2.0, used under MIT.
  KaRaMeL support headers (with hacl-packages)
                                     Apache-2.0         licenses/hacl-star/LICENSE-APACHE
    Copyright (c) INRIA and Microsoft Corporation.
  libcrux ML-KEM-768 (libcrux_mlkem768_sha3.h, as generated by OpenSSH
    V_10_2_P1 from libcrux 84c5d87b3092c59294345aa269ceefe0eb97cc35)
                                     MIT                licenses/wfas3/NOTICE
    Copyright (c) 2024 Cryspen; parts from Eurydice, Copyright 2024
    Eurydice Contributors and Cryspen Sarl, MIT or Apache-2.0.
  fiat-crypto Curve25519 field arithmetic (commit
    3d2880ef2803faa9385589a81a835d5828eb3d38)
                                     MIT OR Apache-2.0 OR BSD-1-Clause,
                                     used under MIT     licenses/fiat-crypto/
    Copyright (c) 2015-2020 the fiat-crypto authors (licenses/fiat-crypto/AUTHORS).
  libopus 1.5.2 (commit ddbe48383984d56acd9e1ab6a090c54ca6b735a6), a subset
    of its sources: the codec, without tools, tests or DNN models
                                     BSD-3-Clause       licenses/opus-1.5.2/
    Copyright 2001-2023 Xiph.Org, Skype Limited, Octasic, Jean-Marc Valin,
    Timothy B. Terriberry, CSIRO, Gregory Maxwell, Mark Borgerding, Erik de
    Castro Lopo, Mozilla, Amazon. Opus is subject to the royalty-free
    patent licences named in licenses/opus-1.5.2/COPYING.

  The JNI glue of the app (src/main/native/wfas3/glue) and the Kotlin
  code that uses the library are under the EUPL, like the rest of the app.

  On Windows, wfas3.dll also contains, statically linked, the runtime of
  the MinGW-w64 toolchain that builds it:
  GCC runtime (libgcc, libssp) ..... GPL-3.0 with the GCC Runtime Library
                                     Exception 3.1, which allows it in
                                     programs under any licence
                                                        licenses/gcc/
  mingw-w64 runtime (CRT) .......... ZPL-2.1 and public domain
                                                        licenses/mingw-w64/

  audio_engine.dll (the app's own audio engine, EUPL) is built by the same
  toolchain and contains the same mingw-w64 runtime start-up code and, where
  the compiler uses it, parts of the GCC runtime, under the licences above.


6. JAVA RUNTIME
---------------

The app comes with a Java runtime made by jlink/jpackage from Eclipse
Temurin 17.0.20+8 (OpenJDK), with its launcher (libapplauncher). Its licence
is the GNU General Public License, version 2, with the Classpath Exception.
Its own legal notices are in the "legal" folder of the runtime in every
package (lib/runtime/legal on Linux, runtime/legal on Windows,
Contents/runtime/Contents/Home/legal on macOS). Its source code is in the
third-party source archive of each release (section 9), and at
https://github.com/adoptium/temurin17-binaries/releases/tag/jdk-17.0.20%2B8
(OpenJDK17U-jdk-sources_17.0.20_8.tar.gz).


7. APPIMAGE RUNTIME (the .AppImage files only)
----------------------------------------------

Each .AppImage starts with the AppImage type 2 runtime, release 20251108
(https://github.com/AppImage/type2-runtime), statically linked with:

  AppImage type2-runtime ........... MIT                licenses/appimage-type2-runtime/
  libfuse 3.15.0 (library) ......... LGPL-2.1           licenses/libfuse/
  squashfuse 0.5.2 ................. BSD-2-Clause       licenses/squashfuse/
  Zstandard (Alpine Linux 3.21) .... BSD-3-Clause       licenses/zstd/
  zlib (Alpine Linux 3.21) ......... zlib License       licenses/zlib/
  musl libc (Alpine Linux 3.21) .... MIT                licenses/musl/
  mimalloc (Alpine Linux 3.21) ..... MIT                licenses/mimalloc/

  To use another libfuse, rebuild the runtime from its source (in the
  third-party source archive) and repack the AppImage with
  appimagetool --runtime-file.


8. PATENTS
----------

Some of the codecs above may be covered by patents in some countries. The
author of this app grants no patent licence beyond the patent grants that
the licences listed here contain (libvpx, libwebp, libaom, SVT-AV1,
Apache-2.0, and the royalty-free licences for Opus named in section 5). In particular, Cisco's royalty-free licence for H.264 covers
only the OpenH264 binaries that Cisco distributes, not the OpenH264 compiled
into these FFmpeg libraries.


9. SOURCE CODE
--------------

Each release on https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/releases
has, next to the packages, the archive
wifi-audio-streaming-desktop-<version>-source.tar.xz, with:
  - the source of the app itself at the tag of the release;
  - the JavaCPP Presets 1.5.10 build scripts and patch, and the source of
    FFmpeg 6.1.1 and of every library section 2 lists;
  - the source of OpenJDK as built for Eclipse Temurin 17.0.20+8;
  - the source of the AppImage runtime, libfuse 3.15.0 and squashfuse 0.5.2;
  - ffmpeg-natives.lock: the FFmpeg jars of the packages, with their
    SHA-256, which these sources are for;
  - SOURCES.txt: where every file in the archive comes from, with its SHA-256.
  Every FFmpeg source in it is checked against its SHA-256 in
  scripts/ffmpeg-sources.lock of the source repository. libxml2 2.9.12 is
  there as libxml2-2.9.12.tar.xz, the same release as the .tar.gz the
  FFmpeg build script names: the project left xmlsoft.org and GNOME now
  publishes its releases only as .tar.xz.
It stays available for as long as that release is offered. The source of
the app itself is the repository at the tag of the release; it includes the
complete source of libwfas3 and of everything section 5 lists
(src/main/native/wfas3).
