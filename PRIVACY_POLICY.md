# Privacy Policy for WiFi Audio Streaming (Desktop)

Last updated: December 2026 (app version 2.0)

This policy describes what the **WiFi Audio Streaming** desktop app (and its
`wfas` command line) sends, to whom, what it keeps on the computer, and what
it changes on the system.

---

## 1. In short

- No account, no ads, no analytics, no crash reporting, no tracking.
- Nothing is sold or shared with third parties.
- Audio and discovery stay on your local network (or the USB link), between
  the devices you use.
- The only connection to the internet the app makes by itself is the update
  check described in section 3, which you can turn off.

---

## 2. What travels on your local network

These exchanges happen only between devices on the same network (or USB
tethering link), and only while you use the related feature.

- **WFAS v3** (the default protocol): a server sends no announcements. A
  client looking for a paired server sends small probes on the local network
  that only that server can recognise; they carry no name or identifier that
  others can read. While a pairing window you opened is open (at most two
  minutes), the server broadcasts a beacon once per second: in code mode it
  carries nothing readable, in PIN mode it carries the device name you chose,
  so that the other device can find it. Audio, talk-back microphone and
  control messages travel only between paired devices and are always
  encrypted (ChaCha20-Poly1305, with keys from an X25519 and ML-KEM-768
  handshake). The v3 ports (UDP 14114, and 14115 for multicast) are open only
  while a server, a client or a pairing needs them. On a network
  without IPv4 (IPv6 only) the probes and beacons go to the link's
  all-nodes address (ff02::1) instead of the IPv4 broadcast, never beyond the
  local link, and the v3 port accepts only devices on that same link
  (link-local addresses or the network's own prefixes): nothing from the
  Internet reaches it, even with a public IPv6 address.
- **WFAS v3 multicast** (server with multicast on): the audio goes to a
  random group of the local network only (239.255.1.1 to 239.255.254.254,
  sent with TTL 1, or a link-scope IPv6 group ff12::), encrypted with a group
  key that only paired clients in a session receive. A device that joins the
  group cannot decrypt audio sent before it joined, nor ask for it again,
  and the app joins no group outside those ranges.
- **WFAS v3 over the USB cable** (USB on): every v3 datagram goes through the
  cable only, nothing over Wi-Fi; while the cable is not up, v3 sends nothing
  at all. To recognise a phone on the cable the app reads the names, drivers
  (on Linux, from `/sys/class/net`) and hardware ports (on macOS, with
  `networksetup`) of this computer's network adapters; nothing of it is
  stored or sent. With USB off, probes also go to a phone found on the cable.
- **Pairings that look copied**: if the keys of a pairing turn out to be used
  by another device (or the saved data was restored from an older copy), the
  app marks the pairing "to be renewed", closes its session and opens no
  new one until you pair again. Nothing about this is sent anywhere else.
- **Discovery beacon** (WFAS v2, legacy, server mode): every few seconds the
  app sends a UDP multicast message to `239.255.0.1:9091`, and where there is
  IPv6 to `[ff02::5746]:9091`, with this computer's **host name**,
  the streaming port and mode, the protocols offered, the audio format and the
  security hints (`auth=`, `enc=`, `mic=`). Anyone on the network can read it.
- **Audio stream**: the audio you choose to stream goes to the connected
  devices. With WFAS in Key or QR mode and encryption on (the default), it is
  encrypted with ChaCha20-Poly1305. **RTP, HTTP, DLNA and Snapcast are never
  encrypted and never ask for a key**: anyone on the network can listen to
  them. The app asks before starting a server where this applies, and the CLI
  prints a warning.
- **HTTP server** (when enabled): serves the stream and a small player page on
  the configured port. It does not allow other web sites to read the stream
  (no cross-origin access, WebSocket only from its own page, and only for
  local host names).
- **Talk-back microphone**: as a client, if you turn it on, your microphone is
  sent to the server, only after the server has completed the handshake, and
  encrypted when the WFAS session is. In an encrypted multicast group it is
  not sent at all. As a unicast server, talk-back is accepted only from the
  client that completed the handshake. A server mixes the microphone of the
  computer it runs on into the stream only in the "mix" mode, where the app
  shows which microphone it uses; on the command line only when
  `--mic-input` names one.
- **Snapcast and DLNA**: when enabled, the app announces the Snapcast service
  with the host name (mDNS) and searches for DLNA renderers (SSDP). The
  Snapcast server shows its status to whoever asks on the control port: this
  computer's name, MAC and IP address, system and processor type, and the same
  for each device that connected to it, as Snapcast servers do. As a
  Snapcast client it identifies itself to the server with a network adapter's
  hardware (MAC) address, as the reference `snapclient` does, so that the
  server remembers its volume and latency; it also tells it the host name, the
  operating system and the processor type. With **Random address for Snapcast**
  on (off by default), a random address made once takes the place of this
  computer's MAC address, both as a server and as a client. It changes only
  what is told to Snapcast: the host name is still sent, devices on the same
  network can still see the MAC address the computer uses there, and what a
  server saved before stays on that server.
- **Webcam**: used only when you choose to scan a pairing QR code with it.
  Frames are decoded on this computer and never saved or sent, and the webcam
  is released when the scan ends.
- **Security modes** (WFAS v2): in **Off** mode any device on the network can connect
  and listen. In **Ask** mode you approve each device. In **Key** mode a
  device must prove it knows the key; the key itself never travels.

---

## 3. What goes to the internet

- **Update check**: on start (on by default; you can turn it off on the
  welcome screen, in Settings, or with `wfas config set app.autoUpdateCheckEnabled off`) and on
  request, the app sends one HTTPS request to `api.github.com` for the latest
  release tag of this app. GitHub receives your IP address and the user agent
  `WFAS-UpdateChecker`, as for any web request; no identifier or other data is
  sent. GitHub's handling of this request is covered by the
  [GitHub Privacy Statement](https://docs.github.com/site-policy/privacy-policies/github-general-privacy-statement).
- **AppImage updates, only if you use a separate tool**: the AppImage says
  where its next version is, for tools such as AppImageUpdate. The app does not
  read this and sends nothing; when you run such a tool, it contacts GitHub.
- **Third-party library ping, disabled**: the library behind the Linux tray
  icon (dorkbox SystemTray) contains an update check that would contact
  `updates.dorkbox.com` over plain HTTP. The app switches it off at startup.
- **Links you open**: release pages, the project site and the donation page
  open in your browser only when you click them.
- **Pairing links** (`https://www.marcomorosi.eu/wifi-audio-streaming/pair/#...`):
  the pairing data, key included, is in the part after `#`, which a browser
  never sends to the server. If a device without the app opens such a link, or
  scans the QR code that carries it, its browser requests the page itself, and
  the web server sees that request (IP address and page path) as for any web
  page.

The app makes no other connection to the internet.

---

## 4. What is stored on the computer

- **Settings**: `config.json` in the `wfas` configuration folder
  (`%APPDATA%\wfas` on Windows, `~/Library/Application Support/wfas` on macOS,
  `$XDG_CONFIG_HOME/wfas` or `~/.config/wfas` on Linux). Secrets are never
  written there.
- **WFAS v3 keys and pairings**: in the `wfas3` folder of the app's local
  state folder (`%LOCALAPPDATA%` on Windows, `~/Library/Application Support`
  on macOS, excluded from Time Machine, `$XDG_STATE_HOME` or `~/.local/state`
  on Linux; next to the settings file when you choose one with `--config`),
  never in a roaming or synchronised folder: this device's keys and one file
  per paired device, each encrypted with AES-256-GCM. Every change is written
  before anything that depends on it is sent; if it cannot be written, WFAS
  v3 stops instead of going on. The key that opens them is kept in the
  system credential store (below); without one, in a file in the same folder
  readable only by your account. Guest pairings are kept in memory only. The
  name other devices see is the one set in the settings (by default the
  computer's host name). You can erase everything in Settings > Protocol or
  with `wfas reset-keys`.
- **Secrets** (the pre-shared key and the keys of saved auto-connect servers):
  in the system credential store, Windows DPAPI (`secrets.dat` in the
  configuration folder, readable only by your Windows account), the macOS
  Keychain, or the Secret Service (GNOME Keyring, KWallet) on Linux. Without a
  credential store the key is not remembered and is asked for each time, or
  read from the `WFAS_AUTH_KEY` environment variable.
- **Small flags** (welcome screens seen, the highest multicast epoch accepted
  from each server) in Java preferences: the registry on Windows, a file under
  your home folder elsewhere.
- **Control session file**: while the app runs, a file with a random session
  token, readable only by you, in `$XDG_RUNTIME_DIR/wfas` or a private folder
  (`wfas-<user>` in the temp folder, or `~/.cache/wfas/run`). It is deleted on
  exit.
- **Capture log**: `capture-audit.log` in the configuration folder says when
  this computer's audio or microphone was captured, which one (the name of the
  chosen output or microphone) and for whom, so that you can check it. It
  holds no audio, stays on this computer and is cut when it grows past 500 KB.
- **Snapcast devices seen by the server** (`snapcast-state.json` in the
  configuration folder): for each device that connected to the Snapcast server
  of this computer, its identifier (often its MAC address), name, IP address,
  system, volume, latency and group, so that they are there the next time. It
  stays until you delete the file; resetting the settings does not remove it.
- **Random address for Snapcast** (`snapcast-address`, in the local state
  folder of the WFAS v3 keys above), only if you turned the option on: a random
  number, not derived from this computer. It is kept when you turn the option
  off, and deleted when you reset all settings.
- **RTP descriptor**: while a command line server runs with RTP, `stream.sdp`
  in the temp folder, describing the stream (address, port, format). It is
  deleted when that server stops. Listening to an RTP stream uses a temporary
  file of the same kind, deleted when you stop.
- No audio is recorded or saved: audio is processed in memory while streaming
  and discarded.

---

## 5. What the app changes on the system

- **`wifiaudio://` link handler**: registered for your account at every start,
  so pairing links open the app (`HKCU\Software\Classes\wifiaudio` on Windows,
  `~/.local/share/applications/wifi-audio-streaming-url.desktop` on Linux).
- **Only when you ask for it**: start at login (Run key, LaunchAgent or
  autostart entry), the `wfas` command on the PATH (on macOS a link in
  `/usr/local/bin`, after the administrator prompt; on Linux `~/.local/bin/wfas`
  and the man page, adding `MANPATH` to `~/.bashrc` and `~/.profile`; on
  Windows a folder in `%APPDATA%` added to your PATH), and the inbound
  firewall rules on Windows (after the administrator prompt).
- **Audio routing while streaming**: on Linux a virtual sink is created with
  PulseAudio/PipeWire and the default output is restored when streaming stops;
  on Windows the app remembers in `HKCU\Software\WiFiAudioStreaming` which
  output it muted, to restore it.
- **Sleep while playing**: while a stream plays, the app asks the system not to
  go to sleep by itself, and on Windows puts the Wi-Fi in its media streaming
  mode. Both end with the audio; nothing is stored.

---

## 6. Changes

Changes to this policy are published in this file, in the source repository,
together with the app version they apply to.

---

## 7. Who makes the app, and contact

The app is made by Marco Morosi, as a free and open source project. The
developer receives no data from the app: what is described above stays on
your devices and your network, or goes to GitHub for the update check. If you
write an email, your address and message are used only to answer you.

For questions about this policy: **marcomorosi.dev@gmail.com**
