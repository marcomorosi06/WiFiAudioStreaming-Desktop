# Changelog

All notable changes to WiFi Audio Streaming (Desktop). Version numbers are
plain numbers (MAJOR.MINOR.PATCH); the tag is v<version>. Release notes of
the versions before 2.0.0 are on the GitHub releases page and in the app
(What's new).

## Unreleased

- The sending side of WFAS v3 puts silence in only where no captured block can
  begin any more, and the first block after it starts exactly where it ends.
  This is the fix of a stutter of the Android app (Android issue #14), in the
  code the two apps share; this app reads its capture in short blocks and did
  not show it. The protocols are unchanged.
- `wfas control stop` ends `wfas server` and `wfas client --v2` too, with exit
  code 0, as their help says. Before, the audio stopped but the program stayed
  open, and the next WFAS v3 server or client could not start until it was
  closed by hand.
- WFAS v3 looks for devices also on a network whose address has no broadcast
  address set (some containers and manual Linux setups). Before, the pairing
  and the search for servers sent only to this computer there.

- The window no longer stops for a moment at every change of a setting (seen on
  Windows, where reading the network adapters can take a good part of a
  second). Every change read the settings file again, wrote it, asked the
  credential store and listed the network adapters four times, all while the
  window waited. Now the change holds at once, the saving is done in the
  background, in order, and finished before the program ends; the adapters are
  read again only when a setting about the network changes. "Launch at
  startup", the lists of adapters, the USB cable panel, the search for DLNA
  devices, the list of audio devices and the checks made when the settings
  open (`wfas` in the PATH, firewall) no longer hold the window either.
- "Stream over USB" turned on while a WFAS v3 server runs takes effect at once:
  the server stops using the network from the click, and not only after the
  adapters were read, and a look at the adapters already under way can no
  longer put it back on the network.
- On niri the window follows its real size. Before, the content stayed at the
  size it opened with, and the rest of the window was black. This holds also
  when niri was started without `--session`. `wfas gui --debug` says if the
  fix could not be applied.
- The licence of WFAS v3 is stated everywhere it was missing: the specification
  and the C reference core are under the MIT License, while the app, with the
  code that connects the core to it, stays under the EUPL v1.2. No licence has
  changed, and neither have the protocols and the code.

## 2.0.0 - 2026-12-26

2.0.0 because two things stop working as before: a device with WFAS v3 (the
new default) and one with 1.x do not talk to each other until one of them
turns WFAS v2 back on, and the `wfas` command line has a new grammar, so
scripts written for 1.x need the changes listed below.

### Breaking changes in 2.0.0

The command line is now `wfas <command> [arguments] [options]`: every option
belongs to the command it follows, and there are no aliases. A 1.x command
line is not run with a guess: wfas says what it is now and points here.

<details>
<summary>The command line: what changed, old to new (click to open)</summary>

| 1.x | 2.0.0 |
|---|---|
| `wfas --server`, `--cli`, `--mode server` | `wfas server` |
| `wfas --client`, `--mode client` | `wfas client` |
| `wfas --connect <server>` | `wfas client <server>` |
| `wfas --gui [--mode server\|client]` | `wfas gui [server\|client]` |
| `wfas --mode discover` | `wfas v2 discover` (WFAS v3 servers: `wfas find`) |
| `wfas --mode rtp`, `wfas rtp <source>` | `wfas rtp listen [source]` |
| `wfas --mode snapcast`, `wfas snapcast <server>`, `wfas snap` | `wfas snapcast listen [server]` |
| `wfas --viz --monitor`, `--listen` | `wfas monitor [theme]` |
| `wfas` with no arguments and no display (it started a server) | `wfas server` (no arguments only prints a hint) |
| `wfas v3 status` | `wfas pairings` |
| `wfas v3 pair`, `v3 invite`, `v3 find`, `v3 doctor`, `v3 name` | `wfas pair`, `invite`, `find`, `doctor`, `name` |
| `wfas v3 remove <n>` | `wfas unpair <n>` |
| `wfas v3 reset` | `wfas reset-keys` |
| `wfas v3 use v3\|v2` | `wfas protocol v3\|v2` |
| `wfas pair invite`, `regenerate`, `connect`, `inspect`, `encode`, `status`, `off`, `register`, `unregister`; `wfas qr`, `wfas inspect`, `wfas encode` (WFAS v2 QR pairing) | `wfas v2 invite`, `regenerate`, `join`, `inspect`, `encode`, `status`, `off`, `register`, `unregister` |
| `--protocol` | `wfas v2 reference` |
| `--licenses`, `--license`, `--credits` | `wfas licenses` |
| `--check-update` | `wfas update` |
| `--auto-check-update on\|off` | `wfas config set app.autoUpdateCheckEnabled on\|off` |
| `-v` | `-V`, `--version` |
| `--help [topic]` (interactive browser, numbers, prefixes) | `wfas help [topic\|all]`, plain text; `--help` after a command |
| `--from-config` | gone: every run uses the saved settings; `--no-config` ignores them |
| `--legacy-v2` | `--v2` |
| `--no-mute-render` | `--hear-local` |
| `--wfas-mode always\|not-on-usb\|off` | `--wifi on\|auto\|off` |
| `--latency` of a client and of `wfas rtp` | `--buffer` |
| `--latency` of `wfas snapcast`; `snapcast latency` | `--offset`; `snapcast offset` |
| `--usb-latency` | `--usb-buffer` |
| `--ip4`, `--ip6` | `-4`, `-6` (or `--ipv4`, `--ipv6`) |
| `--no-tray` | `--tray off` |
| `--no-native-engine` | `--legacy-engine` |
| `--rtp-address`, `--rtp-codec`, `--rtp-rate`, `--rtp-channels`, `--rtp-payload`, `--rtp-name`, `--rtp-port` (receiving) | inside `wfas rtp`: `--address`, `--codec`, `--rate`, `--channels`, `--payload`, `--name`, `--port` |
| `--snap-host`, `--snap-port`, `--snap-control-port`, `--snap-name`, `--snap-id` | inside `wfas snapcast`: `--host`, `--port`, `--control-port`, `--name`, `--id` |
| `snapcast group-mute <group> on\|off` | `snapcast group-mute <group>`, `snapcast group-unmute <group>` |
| a server with `--mic --mic-routing <m>` | `wfas server --mic-routing <m>`; this computer's microphone joins the mix only with `--mic-input <name>` |
| `wfas firewall <ports>`, `firewall open\|enable` | `wfas firewall allow <ports>` |
| a pairing by number: `v3 remove 2`, `--connect 2` | `#2` (a bare number is a name, everywhere) |
| aliases (`play`, `join`, `rm`, `ls`, `tui`, `top`, `vol`, `detach`, `list-devices`, `fw`, ...) | the command names only |
| keys of `snapcast mixer`: s, n, y, r | d (detach), e (rename), o (offset), f (refresh) |
| `l <ms>` while listening to Snapcast | `o <ms>` |
| keys of a server: s (Snapcast clients), i (statistics) | l (everyone listening), s (statistics) |
| `n` in `pair invite --watch` | `p` in `wfas v2 invite --watch` |
| `g` in the visualizer | `w` |
| JSON `"command"` of the v3 commands (`v3 status`, ...), `"schema": 1` | the new command names (`pairings`, `unpair`, `reset-keys`, `protocol`, ...), `"schema": 2` |
| `wfas config reset` reset at once | it asks first, or wants `--yes` |
| `wfas control` with several instances picked one | it wants `--pid`; `wfas control list` shows them |

</details>

### WFAS v3, the new native protocol

- Command line: a pairing, DLNA renderer, RTP source or Snapcast server,
  client or group is picked by its plain number (`wfas client 2`), and the
  lists print plain numbers. `#2` unquoted is a comment in bash, zsh, fish
  and PowerShell, so `wfas client #2` ran `wfas client`. `#2` quoted still
  works; an exact name wins over a number.
- RTP, HTTP, DLNA and Snapcast no longer force multicast with WFAS v3: the
  server delivers to each device or to the group as chosen, and feeds them
  from its own capture either way (RTP goes to its own group). Before, the
  browser stream alone put every listener on multicast, which many routers
  do not carry from a wired computer to Wi-Fi, so a phone on Wi-Fi found
  nothing and heard nothing (issue #7). In 1.x the switch even showed
  unicast meanwhile. WFAS v2 still needs multicast for them, and its switch
  says so. The window, its auto-start, wfas gui server and wfas server all
  decide this in one place (ServerDelivery), with a check in
  runSourceChecks.
- Reset All Settings (the window) and `wfas config reset` are a fresh
  start: besides the default settings, every WFAS v3 pairing and key is
  erased, and the welcome screen, the changelog, the security notice and
  the welcome of the command line show again (the window shows them at
  once, after stopping a stream). While another process of the app holds
  the pairings, nothing is reset.
- USB mode means the cable only, for every protocol. WFAS v3 already kept
  to the cable; now WFAS v2 ("Off with USB mode on") stays off the network
  for as long as USB mode is on, not only while the cable is up, so a cable
  that drops no longer hands the stream to the network, and its group
  stream waits for the cable instead of leaving through another interface.
  HTTP is served on the cable address only, to callers on the cable; RTP
  goes to the group through the cable only; DLNA and Snapcast, which need a
  network, stay off. Nothing is sent while the cable is not there. "Always
  on" keeps WFAS v2 on both, as chosen. The group stream of WFAS v2 no
  longer leaves through the system default interface when WFAS is off on
  every interface.
- A security notice after the welcome screen and the changelog, on a first
  install and on an update: the WFAS v3 encryption is experimental, made by
  a student, and must be treated as not secure; prefer the USB cable or a
  network you trust; no warranty, as in the EUPL. The window starts only
  once it is accepted (Close the app quits); Settings shows it again. The
  command line asks for it in the terminal the first time WFAS v3 is
  needed (yes to accept); without a terminal it cannot be asked, and WFAS
  v3 does not start. Kept as security_notice_accepted_version in the
  settings.
- WFAS v3 is the default: devices pair once (QR, code or PIN, with a 6-digit
  code to compare) and from then on only paired devices connect; the audio
  is always encrypted, and a v3 server does not announce itself. Guests can
  be paired for one visit. It needs version 2.0 on both sides, so update the
  Android app too.
- WFAS v2 stays available as the legacy protocol for older devices: in the
  settings, with `wfas protocol v2`, or for one run with `--v2`.
- The USB cable works with WFAS v3.
- Listen plays Snapcast servers and RTP streams too (`wfas snapcast`,
  `wfas rtp` on the command line); the HTTP stream can show a QR code to
  listen in a browser; sound presets; a new look.

### Window and command line

- The default colours (no custom theme colour) come from the icon, in
  place of Material's stock violet (`AppPalette.kt`): its light blue leads
  (buttons, switches, selections), the containers are the icon as drawn
  (light blue with indigo in the light theme, indigo with light blue in the
  dark one), the indigo's family is the second colour and the surfaces are
  a cool grey between the two. The mark in the rail and on the welcome
  screen keeps the icon's own colours in both themes.
- Pairing both ways (WFAS v3): every new pairing lets each side listen to
  the other; before, a pairing made to listen let only this computer
  listen, and the other side was refused. Each paired device has "Can
  listen to this computer", which takes that back or gives it again at
  once, without pairing again (also for pairings made before). The
  permission is kept only on this computer: nothing changes on the network
  and the engine is untouched. `wfas pair --one-way` pairs one way only.
- Black and white (Settings > Appearance, config key app.blackAndWhite):
  greys only, on pure black (#000000) in the dark theme and white in the
  light one; it goes over the theme colour and the Material colours, errors
  stay red.
- The System theme follows a dark desktop on Linux too: Compose only reads
  it on Windows and macOS, so on a dark Plasma the window came out light. It
  is read from the XDG desktop portal (Plasma, GNOME and others), else from
  Plasma's kdeglobals or GNOME's settings, and followed while the app runs.
- Material colours (Settings > Appearance) no longer paint the window in
  stock amber, green, pink and teal: each family is soft (low chroma, made
  in OKLCH at even lightness) and turned towards the theme's primary, as
  Material harmonizes custom colours.
- GPU acceleration switch (Settings > Appearance, `ui.renderer`): the window
  can be drawn by the graphics card or by the processor. AUTO keeps the
  platform default (GPU on Windows and macOS, CPU on Linux); the choice takes
  effect at the next start, and the window falls back to the CPU by itself if
  the GPU cannot be used.
- The command line grammar above: one command per job, the options of each
  command its own, JSON output for every command and documented exit codes
  (`wfas help automation`, `AUTOMATION.md`). A command line of 1.x gets the
  exact replacement in the error, and a mistyped option or command gets a
  suggestion when one is close enough to be right.
- Every run from the terminal uses the saved settings, like the window; an
  option on the command line wins for that run, and `--no-config` ignores the
  file (and never writes it). The WFAS v2 security saved in the settings now
  applies to a v2 server from the terminal too, instead of starting it in the
  clear.
- New commands: `wfas dlna discover|list|add|remove` (the DLNA renderers a
  server pushes to), `wfas control list` and `--pid` (one of several running
  instances), `wfas monitor`, `wfas update`, `wfas licenses`.
- `wfas help` prints plain text: an overview, one topic, or all of it, with
  a section for the environment variables. The interactive browser is gone.
- `wfas gui client` plays a WFAS v3 pairing (the named one, else the last
  one); before, it looked for a v2 server.
- The same key does the same thing everywhere: s is statistics, g is groups,
  p is a pairing code or invite (see the table).

### Choosing what to send, and playing without cuts

- The server can capture one output of the computer instead of the default
  one, on Windows and Linux (desktop issue #32): "Audio to Send" in the
  window, `wfas server --capture <output>`, or server.captureDevice in
  `wfas config`. "Automatic" is still the default.
  - `wfas devices` lists the outputs, `wfas monitor --capture <output>` shows
    the spectrum of one.
  - If the chosen output is not connected the server does not start; if it
    goes away the server stops, with the reason, and `wfas` ends with exit
    code 4. It never sends another output instead.
  - With the speakers muted while streaming, the captured output is the one
    that is muted, and the one restored at the end.
  - Not on macOS, which always captures the whole system, and not with the
    legacy engine.
- The server keeps up when the output of the computer changes or goes away
  (sleep, a monitor turned off, headphones connected). Before, it could stay
  on an output with nothing playing, or on a capture that had ended, and go on
  sending silence:
  - On Windows (contributed by Matt Cribbs) and Linux, "Automatic" follows
    every change of the default output, also after sleep. The output that is
    muted while streaming changes with it. A chosen output stays the same. On
    Linux the sink of the clients' microphone is never followed.
  - macOS ends the capture when the display sleeps or the screen is locked.
    The server now waits, without a time limit, and the audio comes back with
    the display. A capture stopped from the menu bar of macOS, or whose
    permission was taken away, is not started again: the server stops and
    says so. An answer of macOS that comes too late can no longer leave a
    capture running by itself.
  - On Windows the time spent asleep no longer counts in the 10 seconds a
    broken capture is tried again for.
  - On Linux, stopping the server at the moment the capture was being opened
    again could, in rare cases, crash it or leave the output muted.
- A capture that breaks (the sound server restarts, a cable is plugged back)
  resumes by itself within 10 seconds; after that the server stops and says
  so. Before, it stayed on without sending anything.
- When muting silences the capture too, as with virtual outputs on Linux, the
  output is unmuted after a few seconds, as already happened on Windows. A
  start that fails no longer leaves the output muted on Windows.
- The receiving side of WFAS v3 hides what the network loses:
  - A lost PCM packet is hidden, by repeating the last period of the sound,
    instead of making the audio jump ahead with a click. Gaps up to 60 ms are
    filled; longer ones fade out. A packet that comes late never plays out of
    order.
  - The small corrections of the playout speed do not drop or repeat single
    samples, which would be a faint crackle, and the playout starts on time,
    so most of them are not needed.
  - Concealed audio does not count as network jitter, so a loss does not raise
    the latency.
  - Audio captured at a rate other than that of the stream (Opus always runs
    at 48 kHz) keeps its treble, with a proper resampler.
- The computer no longer goes to sleep by itself while it plays a stream
  (WFAS v3, WFAS v2, RTP or Snapcast), in the window and from `wfas`. The
  screen can still turn off, and suspending by hand works as before. On
  Windows the Wi-Fi is also put in its media streaming mode meanwhile, which
  holds back the background scans that cause short cuts; macOS and Linux
  allow that only to an administrator, so there it is left alone. It ends
  with the audio: a client only waiting for a source does not keep the
  computer awake. It uses what the system has (caffeinate on macOS; the
  inhibitor of KDE, GNOME or systemd on Linux), with no new library. The
  protocols are unchanged.

### Network and other devices

- The stream resumes by itself after the network drops, for instance when a
  phone hotspot loses the computer (desktop issue #21), the same in both apps:
  - WFAS v2: the receiving side waits up to 10 minutes instead of
    disconnecting after 3 seconds, and goes on with the same session, without
    asking anything. Before, the server also stayed busy with the lost
    device and refused it when it came back. A sending device that loses
    its own network waits in the same way. After a loss, a session without
    a key resumes only on the same network, and the microphone is held until
    then. With several auto-connect addresses the wait is 30 seconds.
  - WFAS v2 multicast: the groups are joined again after a drop.
  - Discovery hears a network that comes up after it started. Before, a list
    opened while the Wi-Fi was down stayed empty.
  - WFAS v3 does the same, and also finds a server that comes back with another
    address when it was reached by its address.
  - After a gap the playback buffer fills again. It could stay empty, with
    half of the sound missing until the next connection.
  - The messages and the versions of the protocols are unchanged.
- IPv6-only networks (desktop issue #19), the same in both apps:
  - The address a device gives itself for 464XLAT (CLAT, 192.0.0.0/29) no
    longer counts as an IPv4 network, also when WFAS v3 picks an interface by
    itself.
  - RTP goes to the IPv6 group [ff02::5746] when there is no IPv4, as the
    WFAS v2 audio already did, and the SDP describes IPv6 addresses.
  - The QR code of a multicast server names the group really used.
  - "IP version" in the network settings: automatic, IPv4 only or IPv6
    only, for WFAS v2, discovery and RTP (net.ipFamily in `wfas config`; -4
    and -6 win over it for one run).
  - The list of network interfaces also shows those with IPv6 only.
  - WFAS_PROTOCOL.md describes the IPv6 group, in use since 1.2. The
    packets and the protocol version are unchanged.
  - The microphone sent back to a WFAS v2 multicast server goes to the IPv6
    group there, and the server now joins the groups on the microphone port:
    before, it received them only by chance.
- DLNA (desktop issue #18), the same in both apps and in `wfas server --dlna`:
  - "Automatic" now prefers WAV to raw LPCM: the same samples, but some
    receivers list LPCM and do not play it. A format that a receiver refuses,
    or that stops before it ever played, gives way to the next one. A format
    chosen by hand is still the only one tried.
  - While nothing plays, the receiver gets silence instead of no data, so it
    switches its input at once and keeps the stream in a pause. The silence
    replaces the missing audio, so pauses do not add delay.
  - With several networks or a VPN, the receiver is given the address on the
    network it shares with this device.
- Random address for Snapcast (Settings, `app.snapcastRandomMac`, off by
  default): Snapcast servers and clients are told a random address, made once
  and kept, instead of the MAC address of this computer, which they save and
  show to whoever asks. Other devices see the computer as a new one, so its
  volume and name are to be set again; the network itself still uses the MAC
  address. Resetting all settings forgets it.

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
  and shows each one, offline; `wfas licenses` prints `licenses/README.txt`.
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
- Version numbers: 2.0.0 in the app, the CHANGELOG and the tag (`v2.0.0`);
  the installers carry 6.0.0 (BUILDING.md, "Versions").
- Before anything is built, the workflow runs the project's own checks (DLNA,
  RTP, Snapcast, pairing, command line, help), and refuses a tag whose CHANGELOG still has an
  "Unreleased" section or an old date.
- New workflow `verify-release.yml`: when a release is published, its files
  are downloaded again and checked against `SHA256SUMS` and the build
  provenance attestation.
- AppImage:
  - The file is now `WiFi-Audio-Streaming-<version>-<x86_64|aarch64>.AppImage`,
    without `linux` in the name: scripts that download it by name need the
    change. The other packages keep their names.
  - From 2.0.0 on, AppImageUpdate and similar tools can update it,
    downloading only what changed. 1.2 and older do not say where to look, so
    download 2.0.0 by hand. The program itself does not use this and makes no
    new connection.
  - It carries AppStream metadata, so software catalogues can show a
    description and the project's own screenshots.
- New `BUILDING.md` and `SECURITY.md`. The README is rewritten: what the app
  does, the packages, how to start, and links. The details moved to a new
  page, `USER_GUIDE.md`, the whole security notice to `SECURITY.md` and the
  setup of a Windows build to `BUILDING.md`.

### Fixes

- **Privacy fix, Linux:** when the output being captured was disconnected
  (Bluetooth or USB headphones, for instance), PulseAudio could move the
  recording to the microphone, and the server sent that. The recording now
  never moves by itself to another device; "Automatic" goes on with the new
  default output. The same with no `pactl` installed, where the default
  source, often the microphone, was recorded.
- Privacy: a command line server with microphone routing `mix` also
  captured this computer's first microphone, without it being named. Now it
  is mixed in only when `--mic-input` names it.
- Help, man page and README describe WFAS v3 as the default everywhere, and
  what the code does: the man page's exit status (0-5, as in the automation
  guide), its FFmpeg licence (LGPL 3 or later, no GPL parts) and the list of
  bundled components, the place of the control session file, what `--mute`
  and `wfas control mute` silence (the microphone channel of a WFAS session,
  the playback of `wfas rtp` and `wfas snapcast`), `wfas firewall` (it works
  on Linux too: it prints the command for ufw or firewalld), and README
  examples that could not run.
- A command line server with RTP on always writes `stream.sdp` in the
  temporary folder, deleted when it stops; before, only with `--sdp-out`.
  `--sdp` and `--sdp-out` without RTP are refused instead of doing nothing,
  and with both the file is written once.
- "Try another port" after a port in use names the right option
  (`--snapcast-port`, not a `--snapcast-stream-port` that never existed).
- A server whose port is in use, a pairing number written without `#`
  ("2" no longer becomes the address 0.0.0.2), and a WFAS v2 link given to
  `wfas pair` each get a message that says what to type instead.
- `wfas gui server --mic-routing` is used by the window it starts.
- "Close to tray" is now off by default: closing the window quits the app
  unless you turn it on in Settings. A choice you already saved is kept.
