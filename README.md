<p align="center">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/src/main/resources/app_icon.png?raw=true" width="128" alt="App Icon" />
</p>

<h1 align="center">WiFi Audio Streaming (Desktop)</h1>

<p align="center">
  <a href="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/releases"><img src="https://img.shields.io/badge/Available%20on-GitHub-181717?style=for-the-badge&logo=github" alt="Available on GitHub" /></a>
  <a href="https://gitlab.com/marcomorosi.dev/WiFiAudioStreaming-Desktop/-/releases"><img src="https://img.shields.io/badge/Available%20on-GitLab-FC6D26?style=for-the-badge&logo=gitlab" alt="Available on GitLab" /></a>
  <a href="https://aur.archlinux.org/packages/wifi-audio-streaming-desktop"><img src="https://img.shields.io/aur/version/wifi-audio-streaming-desktop?color=blue&logo=arch-linux" alt="AUR version" /></a>
</p>

<p align="center">
<a href="https://trendshift.io/repositories/16237?utm_source=trendshift-badge&amp;utm_medium=badge&amp;utm_campaign=badge-trendshift-16237" target="_blank" rel="noopener noreferrer"><img src="https://trendshift.io/api/badge/trendshift/repositories/16237/daily?language=Kotlin" alt="marcomorosi06%2FWiFiAudioStreaming-Desktop | Trendshift" width="250" height="55"/></a>
</p>

Turn your computer into a **wireless audio transmitter or receiver**.

This application allows you to send your PC's audio to any device on the same local network, or listen to audio from another device. It is designed to work seamlessly with the [Android version](https://github.com/marcomorosi06/WiFiAudioStreaming-Android).

🌐 **Website**: [marcomorosi.eu/wifi-audio-streaming](https://www.marcomorosi.eu/wifi-audio-streaming/)

> [!NOTE]
> **WFAS v3 is still in development.** The current releases still ship **WFAS v2** as the native protocol. Everything this README says about WFAS v3 describes the development code in this repository, and it will reach a release once v3 is ready.

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/marcomorosi)

---

# 📸 Overview

<p align="center">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/readme/hero.webp?raw=true" alt="One computer streams its audio and a laptop listens">
</p>

<table>
  <tr>
    <td align="center" width="50%">
      <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/server.jpg?raw=true" alt="The Send page, ready to start"><br>
      <i>Send the audio of this computer</i>
    </td>
    <td align="center" width="50%">
      <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/client.jpg?raw=true" alt="The Listen page with the paired servers"><br>
      <i>Listen to another device</i>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/pairing.jpg?raw=true" alt="The QR code and the code that pair a device"><br>
      <i>Pair a device once, with a QR, a code or a PIN</i>
    </td>
    <td align="center" width="50%">
      <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/streaming.jpg?raw=true" alt="A server while it streams to three devices"><br>
      <i>Streaming, with the spectrum and who is listening</i>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/devices.jpg?raw=true" alt="The list of paired devices"><br>
      <i>The paired devices</i>
    </td>
    <td align="center" width="50%">
      <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/settings.jpg?raw=true" alt="The appearance settings"><br>
      <i>Settings</i>
    </td>
  </tr>
</table>

<p align="center">
  <img src="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/images/readme/themes.webp?raw=true" alt="The same page in four themes"><br>
  <i>A theme colour of your choice, black and white, or a colour for each section</i>
</p>

*The devices and addresses in the pictures are made up.*

https://private-user-images.githubusercontent.com/229497341/628825916-c36bb746-abab-4702-97cd-4b54fa3ab894.mp4?jwt=eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzI1NiJ9.eyJpc3MiOiJnaXRodWIuY29tIiwiYXVkIjoicmF3LmdpdGh1YnVzZXJjb250ZW50LmNvbSIsImtleSI6ImtleTUiLCJleHAiOjE3ODUzNzAyODYsIm5iZiI6MTc4NTM2OTk4NiwicGF0aCI6Ii8yMjk0OTczNDEvNjI4ODI1OTE2LWMzNmJiNzQ2LWFiYWItNDcwMi05N2NkLTRiNTRmYTNhYjg5NC5tcDQ_WC1BbXotQWxnb3JpdGhtPUFXUzQtSE1BQy1TSEEyNTYmWC1BbXotQ3JlZGVudGlhbD1BS0lBVkNPRFlMU0E1M1BRSzRaQSUyRjIwMjYwNzMwJTJGdXMtZWFzdC0xJTJGczMlMkZhd3M0X3JlcXVlc3QmWC1BbXotRGF0ZT0yMDI2MDczMFQwMDA2MjZaJlgtQW16LUV4cGlyZXM9MzAwJlgtQW16LVNpZ25hdHVyZT04Y2JhNmY4MjgwZDMwYWM2OTRmODcwYjhjZjZjZmZmN2Y2NWFmZTJmYmYyZWFlYWFkZjZiZmE5NzBmZTU2ZDE1JlgtQW16LVNpZ25lZEhlYWRlcnM9aG9zdCZyZXNwb25zZS1jb250ZW50LXR5cGU9dmlkZW8lMkZtcDQifQ.mrY2UnLgjy7P3DiORrezQfMd2pOKxD81N4s6IaOqh2g

*Song: Toby Fox, Deltarune Chapter 4 - "Ever Higher"*

---

# ✨ Key Features

- **Server & Client Modes**
  Use the app to **send (Server)** or **receive (Client)** audio.

- **Native Audio Engine (Windows & macOS)**
  On Windows and macOS, audio is captured directly via a native C library loaded through JNI. No VB-Cable, no BlackHole, no third-party virtual drivers required. FFmpeg handles encoding only for the HTTP streaming protocols.

- **Microphone Routing**
  The server can receive microphone audio from a connected client and route it in three ways: ignore it, expose it as a **virtual microphone** to other apps (Discord, Zoom, games), or **mix it directly into the outgoing stream**. There is also a real-time mute button.

- **System Tray**
  The app lives in your system tray. Configure it to start minimized and close to tray so it runs silently in the background like AirPlay or Chromecast.

- **Automatic & Manual Discovery**
  With WFAS v3 a client finds the servers it is paired with by itself, with probes that only those servers recognise: nothing is announced on the network. WFAS v2 servers are still found via their multicast beacon and appear in the list with a small "v2" badge; the device list also shows each one as Multicast/Unicast and whether it is encrypted or requires a key. If your router blocks discovery, you can enter the IP address manually.

- **Unicast & Multicast Support**
  - **Unicast** → direct streaming to a single device
  - **Multicast** → simultaneous transmission to multiple clients

- **Multiple Streaming Protocols**
  - **WFAS v3** (native protocol, the default: lowest latency, pairing by QR code, code or PIN, always encrypted; in development, the current releases still use WFAS v2)
  - **WFAS v2** (the previous native protocol, kept as legacy and off by default)
  - **RTP** (compatible with any RTP-capable receiver)
  - **HTTP/AAC** (Safari, iOS)
  - **HTTP/Opus WebM** (Chrome, Firefox, any browser)
  - **DLNA/UPnP** (AV receivers, soundbars, smart TVs — no app needed on the other side) *(Work in progress for the next release, but visible in the Settings screenshot)*
  - **Snapcast** (synchronised multiroom — any snapclient joins: Raspberry Pi, ESP32, Home Assistant, the Snapcast mobile apps)

  Peers running an incompatible protocol version are rejected immediately during the handshake with a clear error, instead of hanging silently.

- **WFAS v3: pairing and privacy first**
  Devices pair once, with a QR code, a code or a PIN (with a 6-digit code to compare), and from then on only paired devices can connect. Every session is encrypted with ChaCha20-Poly1305, with keys from a hybrid X25519 + ML-KEM-768 (post-quantum) handshake, and renewed during the session. Servers do not announce themselves and the v3 port opens only while it is used. Full server controls: uncompressed PCM or Opus at a chosen bitrate, latency, synchronised playback across clients, multicast, the clients' microphone, guests that are forgotten when they leave. The keys stay on the device, encrypted with a key held in the system credential store. The specification still marks WFAS v3 experimental until an independent review. *(In development: the current releases still use WFAS v2.)*

- **Security & Encryption (WFAS v2, legacy)**
  WFAS v2 can be turned back on in the settings for devices that do not have v3 yet (only one of the two is on at a time); the app explains the difference first, and tells you before connecting to a v2 server. With v2 you can optionally gate who can connect (**Off**, **Ask** to approve each device, or **Key** for a pre-shared password checked via mutual HMAC-SHA256 challenge-response) and encrypt the audio end-to-end with **ChaCha20-Poly1305** (per-packet AEAD, anti-replay, keys derived via HKDF). Encryption is on by default in Key mode. Works for both unicast and multicast; no PKI required. See [`WFAS_PROTOCOL.md`](WFAS_PROTOCOL.md) §7–8.
  The key, QR pairing and encryption protect **WFAS only**: RTP, HTTP, DLNA and Snapcast carry the same audio without encryption and without a key, to anyone on the network. When a key is set and one of them is enabled, the app asks before starting the server (and the CLI prints a warning).

- **Firewall Assistant**
  On Windows, the app can create the required inbound firewall rule automatically with one click. On Linux, it detects `ufw` or `firewalld` and shows the exact command to open the required ports.

- **Automatic Update Checker**
  Checks GitHub for new releases on startup (on by default; you can turn it off on the welcome screen, in Settings, or with `wfas config set app.autoCheckUpdate off`), or on demand, with release notes and a direct download link shown right in the app. The AppImage can also be updated in place with [AppImageUpdate](https://github.com/AppImage/AppImageUpdate), from the first release after 1.2 that has a `.zsync` file next to it. The check is a single request to `api.github.com` for the latest release tag; see [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md).

- **Command-Line Interface (`wfas`)**
  A full headless daemon and control tool, installable to your system's PATH during first-run setup. One command per job: `wfas server`, `wfas client`, the WFAS v3 pairing commands (`pair`, `invite`, `pairings`, `find`, `unpair`, `doctor`), `wfas rtp` and `wfas snapcast` to listen to other streams, `wfas dlna` for the renderers, `wfas control` for a running instance, `wfas config` for the settings it shares with the app, and `wfas firewall allow`. Add `--json` to any command for scripting: stdout becomes JSON Lines, with stable error codes and documented exit codes; see the [automation guide](AUTOMATION.md) (`wfas help automation`). `--viz` draws a real-time ASCII spectrum (with themes and a `--groove` mode that follows the melody), `wfas monitor` does it for the system audio alone, and `--debug` shows a live table of the packets. `wfas help` and the man page are the full reference. Version 2.0 changed the command line: the old forms and their replacements are in the [CHANGELOG](CHANGELOG.md#breaking-changes-in-200).

- **Detailed Audio Configuration**
  Customize sample rate, bit depth, channels, and buffer size.

- **Modern Interface**
  A **Material You** interface built with Jetpack Compose for Desktop, with wallpaper-based dynamic theming.

- **Bilingual Support (EN/IT)**
  Automatically adapts to your OS language.

---

## ⚠️ Security & Encryption Notice

**The WFAS v3 encryption is experimental and must be treated as NOT SECURE.** WFAS v3 encrypts the pairing and the audio, but the protocol and its code are new and have not been reviewed by any independent expert, and they were written by a student, not a cryptographer. Assume that someone on the same network could listen to your audio or tamper with it; the same goes for the optional encryption of WFAS v2. Always prefer the USB cable, or a home or office network you trust, and do not use the app on public or shared networks. The window shows this notice after the welcome screen and the changelog, on a first install and on an update, and starts only once it is accepted (it can be read again in the settings); the command line asks for it in the terminal the first time WFAS v3 is needed, and WFAS v3 does not start before.

The software is provided under the EUPL 1.2, **"AS IS"** and without any warranty; to the extent permitted by law, the author is not liable for any damage or problem arising from its use.

The optional WFAS encryption feature is intended at most as a lightweight privacy and traffic-protection layer for trusted local networks (LAN/P2P).

It is **not intended to provide protection against high-threat attackers, hostile networks, or security-critical environments**, and it should not be relied upon as a substitute for a dedicated secure transport or other security mechanisms where stronger guarantees are required.

Users and integrators are responsible for evaluating whether WFAS's security properties and their network environment are appropriate for their intended use.

The WFAS protocol and its reference implementations are provided under the terms of their respective open-source licenses. No additional security guarantees are implied beyond those explicitly documented by the protocol and implementation.

Security issues should be reported to the project maintainers so they can be investigated and addressed in future releases.

What the app sends, stores and to whom is described in [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md).

---

# 🖥️ Platform Support

| Platform | Architecture | Audio Capture | Tray |
|----------|-------------|---------------|------|
| Windows 10/11 | x86_64 | ✅ Native (no drivers needed) | ✅ |
| macOS 13+ (Ventura) | x86_64, arm64 | ✅ Native (no drivers needed) | ✅ |
| Linux | x86_64 | ✅ Native (no drivers needed) | ✅ |

> **macOS note:** ScreenCaptureKit (used by the native engine) requires macOS 12.3 or later. The app will ask for screen recording and audio permissions on first launch. Yes, there are quite a few permission dialogs. macOS ends the capture while the display is asleep or locked: the audio comes back with it, so keep the display on if you want no pauses. Grant them all and the audio quality is genuinely clean and crisp on the receiving end.
>
> **macOS legacy:** If you are on macOS 12.2 or earlier, you can still use the FFmpeg + BlackHole path by disabling the native engine in Settings → Advanced.

---

# 🚀 Getting Started

## Send Audio (Server Mode)

1. Open the app and select **Send (Server)**.
2. On **Linux**, the virtual sink is created automatically. On **Windows and macOS**, the native engine captures system audio directly with no extra setup. To send one output only (headphones, a virtual cable) instead of the default one, choose it in **Audio to Send** (Windows and Linux).
3. Select **Multicast** (multiple clients) or **Unicast** (single client). In Unicast the server serves one client at a time: while a session is running it stops advertising itself, and any other device that tries to connect is told the server is busy instead of being left waiting.
4. Optionally set an authorization mode (**Off**, **Ask**, or **Key**) in Settings → Security to control who can connect, and enable encryption if you set a key.
5. Click **Start Server**.

## Receive Audio (Client Mode)

1. Open the app and select **Receive (Client)**.
2. Choose your physical output device (headphones, speakers).
3. The app will automatically list active servers on the network.
4. Select one to connect. If it's password-protected, you'll be prompted for the key.

If the server does not appear automatically, enter its local IP address manually.

If the server is already streaming to another device in Unicast mode, the app reports *"That server is already streaming to another device"* immediately instead of waiting for a timeout.

If Windows Firewall is blocking the connection, the app will offer to fix it for you automatically.

---

# 🎙️ Microphone Routing

If you are using the Android app as a microphone source, the desktop server can handle the incoming audio in three ways, selectable from the UI:

| Mode | What it does |
|------|-------------|
| **Off** | Ignores the incoming mic stream |
| **Virtual Microphone** | Exposes the mic as a virtual input device, visible in Discord, Zoom, games |
| **Mix Into Stream** | Blends the mic into the outgoing audio directly |

A mute button is available at any time during streaming.

---

# ⌨️ Command-Line Interface

WiFi Audio Streaming ships with `wfas`, a fully-featured CLI and headless daemon, useful for scripting, running on a headless box, or just staying in the terminal.

```bash
wfas pair                               # pair with a server: type the code it shows
wfas invite                             # on a server: show a code to pair with
wfas server                             # serve the paired devices (WFAS v3)
wfas server --rtp                       # also stream plain RTP
wfas server --hear-local                # keep hearing the audio on this computer too
wfas server --capture Headset           # send one output, not the default one (Windows, Linux)
wfas server --snapcast --snapcast-codec flac   # multiroom, half the bandwidth
wfas server --no-config                 # the defaults, whatever is saved
wfas server --v2 --persist              # a WFAS v2 server that outlives its clients
wfas client                             # play the paired server used last
wfas client Office                      # play the pairing named Office
wfas find --json                        # which paired servers answer, as JSON
wfas rtp listen stream.sdp              # play someone else's RTP stream
wfas snapcast mixer                     # join a Snapcast system and control it
wfas dlna discover                      # the DLNA renderers on the network
wfas control status                     # what a running instance is doing
wfas control mute                       # mute the microphone channel of a running instance
wfas config list                        # every setting and its value
wfas firewall allow                     # let the other devices reach this one
wfas monitor rainbow --groove           # spectrum of the system audio
wfas help                               # the full reference
```

During first-run setup, the app offers to install `wfas` to your system's PATH automatically.

---

# 📱 Android Version

Turn your smartphone into a **portable audio receiver or transmitter**.

<a href="https://github.com/marcomorosi06/WiFiAudioStreaming-Android">
<img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" height="80">
</a>

<a href="https://apt.izzysoft.de/packages/com.cuscus.wifiaudiostreaming">
<img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png" height="80">
</a>

---

# 🔌 Open Protocol & Embedded Devices

The WFAS v3 specification and its C reference core (no sockets, no threads, no allocation; MIT License) are in [`src/main/native/wfas3/core`](src/main/native/wfas3/core), next to the JNI glue the app uses. WFAS v3 is the protocol of version 2.0 and later; WFAS v2 stays available for older devices.

The WFAS v2 wire protocol is documented separately from the apps, with a tiny, dependency-free C99 reference implementation for embedded and firmware projects (ESP32, STM32, RP2040, Raspberry Pi, and more):

👉 [wfas-protocol on GitHub](https://github.com/marcomorosi06/wfas-protocol)

It has been tested end to end on real hardware, an ESP32 streaming audio from an analog line-in source, decoded live by both this desktop app and the Android app using the exact same protocol implementation. If you're experimenting with an analog capture setup like that, there's an optional **Noise Reduction** filter under Developer Settings that helps with the background hiss.

---

# 🛠️ Building from Source

Requires **JDK 17 or newer**. [`BUILDING.md`](BUILDING.md) has the details, what
the build checks about licences, and how releases are made and checked
(reproducible builds). Security reports: [`SECURITY.md`](SECURITY.md).

```bash
git clone https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop.git
cd WiFiAudioStreaming-Desktop
```

The native C library is compiled as part of the build. On the first build (or after changes to `src/main/native/`), Gradle will invoke CMake automatically. On Windows, it searches for `cmake.exe` in all known locations (Visual Studio, CLion, Scoop, Chocolatey, winget).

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

### Run for testing

```bash
./gradlew run
# Windows:
gradlew.bat run
```

### Create distributable packages

| Format | Command |
|--------|---------|
| Portable app (all OS) | `./gradlew createDistributable` |
| Windows installer | `./gradlew packageMsi` |
| Debian / Ubuntu | `./gradlew packageDeb` |
| Fedora / CentOS | `./gradlew packageRpm` |
| macOS | `./gradlew packageDmg` |

Output: `build/compose/binaries/main/`

### Licences, checked by the build

The packages contain FFmpeg as built by Bytedeco **without GPL components**
(LGPL version 3 or later), and the build makes sure of it:

- Before any package is made, Gradle checks the FFmpeg jar of this platform
  (`verifyFfmpegNatives`): it must have the SHA-256 pinned in
  [`scripts/ffmpeg-natives.lock`](scripts/ffmpeg-natives.lock), and every FFmpeg
  library in it must say "LGPL version 3 or later", with neither `--enable-gpl`
  nor `--enable-nonfree` in its configuration. A GPL FFmpeg is refused even
  when its jar is pinned.
- `./gradlew pinFfmpegNatives` checks the jars of all five release platforms
  the same way and writes the lock: run it when the FFmpeg version changes
  (together with `src/main/resources/licenses/README.txt` and
  `scripts/package-sources.sh`), read the result and commit it.
- For a local experiment with another FFmpeg jar, `-Pffmpeg.unpinned=true`
  skips the pin, never the licence check. Never release such a build.
- `python3 scripts/check-licence-copies.py` checks the licence texts the app
  ships against `scripts/licence-copies.lock`, `licenses/files.txt` and
  `licenses/README.txt` (every build does the same, `verifyLicenceCopies`);
  `--online` also compares them with the upstream files at the pinned commits.
- Before packaging, `checkLicenceInventory` checks every jar and every native
  file of the JavaCPP jars against `licence-inventory.lock`.
- `./gradlew check` also checks that the help and the parser of `wfas` agree.

The release workflow runs all of this before building, and packs the source
code of the third-party components next to the packages (see
[Third-Party Software & Licenses](#-third-party-software--licenses)).

---

# 💻 Tech Stack

- **Language:** Kotlin
- **UI Framework:** Jetpack Compose for Desktop
- **Networking:** Ktor (UDP/TCP sockets)
- **Audio Capture:** Native C library via JNI on Windows, macOS and Linux (FFmpeg via JavaCV as a fallback)
- **Audio Encoding:** Opus in the WFAS v3 native module; FFmpeg via JavaCV for the HTTP stream (AAC, Opus)
- **Cryptography:** WFAS v3: X25519 + ML-KEM-768, ChaCha20-Poly1305, HKDF-SHA256 (HACL*, libcrux, in the native module). WFAS v2: HMAC-SHA256 challenge-response, ChaCha20-Poly1305, HKDF-SHA256 (Bouncy Castle)

---

# ☕ Support the Project

This project is completely free and open-source. If it helped you, consider buying me a coffee.

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/marcomorosi)

---

# 📄 License

Copyright (c) 2025-2026 Marco Morosi and contributors.

This project is licensed under the **European Union Public Licence v1.2 (EUPL v1.2)**, except for the two sound files listed below.

**You are free to:**
- Use, modify, and distribute the software
- Use it for commercial purposes

**Key obligations:**
- **Copyleft:** modified distributions must be released under the EUPL (or, where its Article 5 allows it, under a compatible licence)
- **Network copyleft:** if you run a modified version as a networked service, you must release the source
- **Attribution:** retain all copyright and trademark notices

For the full legal text, see `LICENSE.md` or visit the [official EUPL website](https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12).

The **app** is EUPL, but the protocols are not locked up: the **WFAS v3** reference core in `src/main/native/wfas3/core` is under the **MIT License** (© 2026 Marco Morosi), with its third-party components listed in its `NOTICE`. Likewise, for the **WFAS v2 wire protocol** a C reference implementation is published separately under the permissive **MIT License** ([`wfas-protocol`](https://github.com/marcomorosi06/wfas-protocol), © 2026 Marco Morosi), so anyone — including embedded/firmware projects — can implement WFAS v2 freely. The copyleft protects this application; the protocol stays open. The AppStream metadata in `packaging/linux/*.metainfo.xml`, and only that, is under [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/), so that software catalogues can copy it.

**The packages.** They contain, besides the app, third-party components under their own licences (see below). None of them is under the GPL in a way that reaches the app: FFmpeg is the build without GPL components (LGPL version 3 or later, as separate shared libraries you can replace), the Java runtime is GPL-2.0 with the Classpath Exception, the GCC runtime has the GCC Runtime Library Exception. So the packages are distributed under the **EUPL v1.2**, and each third-party component stays under its own licence. The build refuses an FFmpeg with GPL or non-free parts (see *Licences, checked by the build*).

**The sounds.** `src/main/resources/raw/connection_sound.wav` and `src/main/resources/raw/disconnection_sound.wav` are free sounds, with no restriction: they can be used, changed and redistributed, also commercially, with no attribution required.

**Other credits.** The image of Tux in the app was generated with ChatGPT; Tux was originally drawn by Larry Ewing (lewing@isc.tamu.edu) with The GIMP.

---

# 🧩 Third-Party Software & Licenses

The packages contain open-source components, each under its own licence. The
complete list, with versions, copyrights and licences, is
**[`src/main/resources/licenses/README.txt`](src/main/resources/licenses/README.txt)**;
the full text of every licence it names is in the same folder,
[`src/main/resources/licenses/`](src/main/resources/licenses/). Both are inside the
app too: Settings → *Open-source licenses*, or `wfas licenses`.
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) summarises them.

In particular, the app uses **[FFmpeg](https://ffmpeg.org)** 6.1.1 for AAC/Opus
audio encoding, as built by the [JavaCPP Presets](https://github.com/bytedeco/javacpp-presets)
1.5.10 without GPL components: it is under the **GNU LGPL version 3 or later**,
loaded at run time as separate shared libraries that you can replace. Every
release has, next to the packages, `wifi-audio-streaming-desktop-<version>-source.tar.xz`:
the source code of FFmpeg and of the libraries compiled into it, of the bundled
Java runtime (Eclipse Temurin, GPL-2.0 with the Classpath Exception) and of the
AppImage runtime, made by [`scripts/package-sources.sh`](scripts/package-sources.sh).
