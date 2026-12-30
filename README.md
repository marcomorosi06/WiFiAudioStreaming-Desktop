<div align="center">

<img src="src/main/resources/app_icon.png" alt="The icon of WiFi Audio Streaming" width="112">

# WiFi Audio Streaming for desktop

**Send the sound of your computer to any device on your network, or listen to another one. For Windows, macOS and Linux.**

<a href="https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/releases"><img src="https://img.shields.io/badge/Download-GitHub-181717?style=for-the-badge&logo=github" alt="Download from GitHub"></a>
<a href="https://aur.archlinux.org/packages/wifi-audio-streaming-desktop"><img src="https://img.shields.io/aur/version/wifi-audio-streaming-desktop?style=for-the-badge&label=AUR&color=1793D1&logo=arch-linux&logoColor=white" alt="Version on the AUR"></a>

[Website](https://www.marcomorosi.eu/wifi-audio-streaming/) | [User guide](USER_GUIDE.md) | [App for Android](https://github.com/marcomorosi06/WiFiAudioStreaming-Android) | [Changelog](CHANGELOG.md)

<img src="images/readme/hero.webp" alt="One computer streams its audio and a laptop listens">

</div>

> [!WARNING]
> **The encryption of WFAS v3 is experimental: treat it as NOT SECURE.** It has not been reviewed by any independent expert. Use the app on a network you trust or over the USB cable, never on public or shared networks. Read the full [security notice](SECURITY.md#read-this-first).

## What it does

- **Sends** everything the computer plays, or one output only, with no virtual driver to install.
- **Receives** the audio of a phone or of another computer.
- **Pairs once.** A QR code, a code or a PIN: from then on it is one click.
- **Reaches devices without the app**: browsers, media players, smart TVs, AV receivers and Snapcast speakers.
- **Uses your phone as a microphone** in Discord, Zoom and games.
- **Stays out of the way** in the system tray, and can start with the computer.
- **Works from the terminal**: everything WFAS v3 does is in the `wfas` command, for scripts and computers without a screen too.

<table>
  <tr>
    <td align="center" width="50%"><img src="images/server.jpg" alt="The Send page, ready to start"><br><i>Send the audio of this computer</i></td>
    <td align="center" width="50%"><img src="images/client.jpg" alt="The Listen page with the paired servers"><br><i>Listen to another device</i></td>
  </tr>
  <tr>
    <td align="center" width="50%"><img src="images/pairing.jpg" alt="The QR code and the code that pair a device"><br><i>Pair a device once</i></td>
    <td align="center" width="50%"><img src="images/streaming.jpg" alt="A server while it streams to three devices"><br><i>See who is listening</i></td>
  </tr>
</table>

<details>
<summary><b>More pictures and a video</b></summary>
<br>

<img src="images/devices.jpg" alt="The list of paired devices" width="49%"> <img src="images/settings.jpg" alt="The appearance settings" width="49%">

<img src="images/readme/themes.webp" alt="The same page in four themes">

https://github.com/user-attachments/assets/c36bb746-abab-4702-97cd-4b54fa3ab894

*Song in the video: Toby Fox, Deltarune Chapter 4 - "Ever Higher". The devices and addresses in the pictures are made up.*

</details>

## Download

Take the file for your system from the [latest release](https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/releases/latest). Java is included. These are the packages of version 2.0.

| System | Architecture | Package |
|---|---|---|
| **Windows** 10 and 11 | x86_64 | `.zip`: extract it and run the app |
| **macOS** 13 or later | Apple silicon, Intel | `.dmg` |
| **Debian, Ubuntu** | x86_64, arm64 | `.deb` |
| **Fedora, CentOS** | x86_64, arm64 | `.rpm` |
| **Arch Linux** | See the AUR | [`wifi-audio-streaming-desktop`](https://aur.archlinux.org/packages/wifi-audio-streaming-desktop) |
| **Any Linux** | x86_64, arm64 | `.AppImage` or `.tar.gz` |

The packages are not signed yet, so Windows and macOS may warn you: [how to check a download](SECURITY.md#known-limits).

## Get started

**Send from this computer**

1. Open **Send**. The first time, click **QR or code** or **PIN** to pair the other device.
2. Click **Start Server**.

**Listen on this computer**

1. Open **Listen** and click **Pair a server**, then type the code or the PIN shown by the other device.
2. From then on, click **Listen** next to its name.

If something does not connect, see [Troubleshooting](USER_GUIDE.md#troubleshooting).

**From the terminal**

```bash
wfas invite      # on the computer that sends: show a code to pair with
wfas server      # and start sending
wfas pair        # on the one that listens: type that code
wfas client      # and play the server used last
```

`wfas help` lists every command; [Automation](AUTOMATION.md) has scripts, JSON output and services.

## Ways to listen

| Protocol | Who can listen | Delay | Encrypted |
|---|---|---|---|
| **WFAS v3** (default) | This app and the Android app, once paired | Low | Always (experimental) |
| **WFAS v2** (legacy, off by default) | Older versions of the apps, microcontrollers | Low | Optional |
| **RTP** | VLC, Kodi, FFplay | Depends on the player | No |
| **HTTP** | Any browser | A few seconds | No |
| **DLNA** | AV receivers, soundbars, smart TVs | Several seconds | No |
| **Snapcast** | Snapcast clients: Raspberry Pi, ESP32, Home Assistant | The same in every room | No |

RTP, HTTP, DLNA and Snapcast can be turned on next to WFAS. They carry the same audio in the clear, to anyone on the network. More in the [user guide](USER_GUIDE.md#protocols).

## Documentation

| Page | What is in it |
|---|---|
| [User guide](USER_GUIDE.md) | Every function, microphone, firewall, ports, troubleshooting |
| [Automation](AUTOMATION.md) | The `wfas` command in scripts, services and Home Assistant |
| [Security](SECURITY.md) | The security notice, reporting a problem, checking a download |
| [Privacy policy](PRIVACY_POLICY.md) | What is sent, stored, and to whom |
| [Building](BUILDING.md) | Building the app, licence checks, reproducible releases |
| [WFAS v2 protocol](WFAS_PROTOCOL.md) and [WFAS v3 core](src/main/native/wfas3/core) (MIT License) | The specifications, to write your own client |

## Build it

With JDK 17, CMake and a C compiler (what to install on each system is in [Building](BUILDING.md)):

```bash
git clone https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop.git
cd WiFiAudioStreaming-Desktop
./gradlew run
```

Written in Kotlin with Compose for Desktop; the audio capture and WFAS v3 are native C modules.

## Support the project

The app is free, with no ads and no trackers. If it is useful to you, you can [offer me a coffee on Ko-fi](https://ko-fi.com/marcomorosi).

<a href="https://trendshift.io/repositories/16237?utm_source=trendshift-badge&amp;utm_medium=badge&amp;utm_campaign=badge-trendshift-16237"><img src="https://trendshift.io/api/badge/trendshift/repositories/16237/daily?language=Kotlin" alt="WiFiAudioStreaming-Desktop on Trendshift" width="250" height="55"></a>

## License

Copyright (c) 2025-2026 Marco Morosi and contributors.

The app is under the [European Union Public Licence v1.2](LICENSE.md).

The WFAS protocols are open to everyone, under the MIT License and not the EUPL:

- **WFAS v3**: the [specification](src/main/native/wfas3/core/WFAS_V3_PROTOCOL.md) and the C [reference core](src/main/native/wfas3/core), with their [licence](src/main/native/wfas3/core/LICENSE) and [notices](src/main/native/wfas3/core/NOTICE). You can use them in any program, also a closed-source one, if you keep the copyright and licence notices, those of the third-party components included.
- **WFAS v2**: the [C reference implementation](https://github.com/marcomorosi06/wfas-protocol), in its own repository.

The code that connects the WFAS v3 core to this app (the native [glue](src/main/native/wfas3/glue), `src/main/kotlin/wfas3/` and the `Wfas3*.kt` files) is part of the app, under the EUPL.

The packages contain [FFmpeg](https://ffmpeg.org) under the GNU LGPL version 3 or later, as separate libraries you can replace; its source code is next to every release. This and the other third-party components, with their own terms, are in [Third-party notices](THIRD_PARTY_NOTICES.md).
