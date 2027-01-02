# User guide

WiFi Audio Streaming for Windows, macOS and Linux. In a hurry? The [README](README.md#get-started) has the short version.

- [Sending](#sending)
- [Listening](#listening)
- [Pairing](#pairing)
- [Microphone](#microphone)
- [Tray and updates](#tray-and-updates)
- [USB cable](#usb-cable)
- [Command line](#command-line)
- [Protocols](#protocols)
- [Older devices (WFAS v2)](#older-devices-wfas-v2)
- [Notes for macOS](#notes-for-macos)
- [Firewall and ports](#firewall-and-ports)
- [Troubleshooting](#troubleshooting)

## Sending

Open **Send** and click **Start Server**.

- **Audio to Send** is the output to capture. **Automatic** follows the default one; on Windows and Linux you can choose another (headphones, a virtual cable). If the chosen output is not connected, the server does not start: another one is never sent in its place.
- Nothing has to be installed to capture the audio: the app has its own native engine on every system.
- **How it sounds** has four presets:

  | Preset | For |
  |---|---|
  | **Hi-Fi** | No loss, on a good Wi-Fi |
  | **Balanced** | Opus at 256 kbit/s, light on any network |
  | **Low latency** | Games and video |
  | **All together** | Every speaker in sync |

- **Unicast** sends a separate stream to each device, and is needed for their microphone. **Multicast** sends one stream for all, but some routers handle it badly.
- Sample rate, bit depth, channels and buffer are in the settings.

## Listening

Open **Listen**, choose where the sound comes out, then click **Listen** next to a paired server. The app finds it by itself. If the network drops, the stream resumes by itself, and the computer does not go to sleep while it plays.

**Other ways to connect** has a server by its address, RTP streams and Snapcast servers.

## Pairing

With WFAS v3 two devices are paired once; after that only paired devices can connect.

1. On the device that sends, click **QR or code** or **PIN**. The code is valid for two minutes, for one device.
2. On the device that listens, choose **Pair a server**, then scan the QR code, type the code, or type the PIN.
3. With a PIN, check that both screens show the same 6 digits.

A **guest** is not saved: its access ends with the session. The **Devices** page lists the paired devices and removes them. The keys stay on this computer, encrypted with a key held in the credential store of the system, where there is one.

## Microphone

A device that listens can send its microphone back. On the server, **Incoming microphone routing** decides what happens to it:

| Mode | What it does |
|---|---|
| **Off** | Ignores it |
| **Virtual microphone** | Other apps (Discord, Zoom, games) see it as a microphone |
| **Mix into stream** | Adds it to the audio that is sent |

- **Virtual microphone** needs unicast. Linux creates it by itself. Windows needs [VB-CABLE](https://vb-audio.com/Cable/), macOS needs BlackHole or Loopback.
- You can mute it at any time while streaming.

## Tray and updates

The app can start hidden in the tray, start with the computer and keep running when you close the window.

It checks GitHub for a new version when it starts. The check is one request to `api.github.com`; turn it off in the settings or with `wfas config set app.autoUpdateCheckEnabled off`. From the first release after 1.2, the AppImage can also be updated in place with [AppImageUpdate](https://github.com/AppImage/AppImageUpdate).

## USB cable

Connect the phone, turn on USB tethering on it, then **Send over USB** or **Receive over USB**. The audio goes through the cable only and Wi-Fi is not used. It works with WFAS v3 and v2.

## Command line

With `wfas` you can pair, send, listen and change the settings from a terminal, also on a computer without a screen. The app offers to install it at the first start; later, use **Settings > CLI Command**.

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

- Every run uses the settings of the app; an option wins for that run.
- `--json` prints JSON Lines for scripts: see [Automation](AUTOMATION.md).
- `--viz` draws the spectrum in the terminal, `--debug` shows a table of the packets.
- Version 2.0 changed the command line: the old forms and their replacements are in the [changelog](CHANGELOG.md#breaking-changes-in-200).

## Protocols

WFAS is for devices with the app. The others reach everything else, and are turned on in the settings. They are not encrypted and ask for no key.

### WFAS v3

The default. Low delay, pairing and encryption that is always on. Servers do not announce themselves, and the port is open only while it is used. The specification and the C core are in [`src/main/native/wfas3/core`](src/main/native/wfas3/core), under the MIT License.

### RTP

The standard for media players. Open the `.sdp` file with VLC, Kodi or FFplay.

### HTTP

A page that plays the stream in any browser. **Browser compatibility** chooses the format: Opus has less delay (Chrome, Firefox, Edge), AAC works everywhere, Safari and iOS included.

### DLNA

Sends the stream to AV receivers, soundbars and smart TVs, with nothing to install on them. They buffer for several seconds: good for music, not for video or games.

### Snapcast

Turns the computer into a Snapcast server: every client plays the same instant. Raspberry Pi, ESP32, Home Assistant and the Snapcast apps can join. The app can also join a Snapcast server that already exists.

Snapcast tells devices apart by their MAC address: servers keep it, and show it to whoever asks. With **Random address for Snapcast** (Settings, under the Snapcast server; off by default) the app gives a random address instead, both as a server and as a listener. On the command line: `wfas config set app.snapcastRandomMac on`.

- The address is made once and kept, so volume, offset and group are remembered. Other devices see this computer as a new one the first time: set its volume, name and group again.
- It changes only what is told to Snapcast. The computer's name is still sent, and on the network the computer keeps using its real MAC address, which devices on the same network can see.
- What a server already saved about this computer stays on that server.
- Resetting all settings forgets the random address: the next one is different.

## Older devices (WFAS v2)

WFAS v2 is the previous protocol, off by default. Turn it on only for devices that cannot be updated; one of the two is on at a time.

- **Finding servers**: v2 servers announce themselves on the network and appear in the list with a "v2" badge. If the router blocks the discovery, type the IP address.
- **Who can connect**: **Off** (anyone), **Ask** (you approve each device) or **Key** (a shared password, which is never sent over the network).
- **Encryption**: with a key, the audio is encrypted with ChaCha20-Poly1305, on by default. The key protects WFAS only: RTP, HTTP, DLNA and Snapcast still carry the same audio in the clear, and the app asks before starting.
- **Unicast** serves one device at a time: the others are told that the server is busy.

Two devices with incompatible versions get a clear error at once.

**Microcontrollers.** The protocol is described in [`WFAS_PROTOCOL.md`](WFAS_PROTOCOL.md), with a small [C99 implementation](https://github.com/marcomorosi06/wfas-protocol) for ESP32, STM32, RP2040 and others. It has been tested on an ESP32 that streams an analog input, played by both apps. For the hiss of such an input there is **Noise Reduction** in the developer settings.

## Notes for macOS

- At the first start macOS asks for several permissions, screen recording included: it is how the system lets an app capture the audio.
- macOS stops the capture while the display is asleep or locked, and the audio comes back with it. For no pauses, keep the display on.
- The native engine needs macOS 13 or later. On an older version you can try the previous method: turn off the native engine in the settings and install BlackHole.

## Firewall and ports

On Windows the app can add the firewall rule for you. On Linux it recognises `ufw` and `firewalld` and shows the command to run. From the terminal: `wfas firewall allow`.

| Port | Used by |
|---|---|
| 14114, 14115 (UDP) | WFAS v3: devices, and the multicast group |
| 9090, 9091, 9092 (UDP) | WFAS v2: audio, discovery, microphone |
| 9094 (UDP) | RTP |
| 8080 (TCP) | HTTP |
| 8081 (TCP) | DLNA |
| 1704, 1705 (TCP) | Snapcast: audio, control |

These are the defaults.

## Troubleshooting

**The server is not found.** Both devices must be on the same network, and the server must be started. Check the firewall first (above). Guest networks and "client isolation" on the router keep devices apart. You can also use **Connect by address**. `wfas doctor` checks everything and says what to do.

**It stays on "waiting".** The firewall of one of the two is probably blocking UDP.

**The audio has short cuts.** Raise the target latency, choose **Balanced**, or use the USB cable.

**The other apps do not see the virtual microphone.** Check that the transmission is unicast and, on Windows and macOS, that the virtual cable is installed.

**On Linux the content of the window does not follow its size, or part of the window is black.** Some tiling window managers and Wayland desktops put no frame around windows, and Java does not know it. On niri the app takes care of it by itself. Elsewhere, close the app and start it with the environment variable `_JAVA_AWT_WM_NONREPARENTING=1`.

**The app says that the versions are not compatible.** Update the app on both devices: 2.0 with WFAS v3 does not talk to 1.x unless WFAS v2 is on.

Still stuck? [Open an issue](https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/issues). For a security problem, write [in private](SECURITY.md#reporting-a-vulnerability) instead.
