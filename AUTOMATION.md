# Automation and scripting with `wfas`

`wfas` is the command line of WiFi Audio Streaming. Everything the desktop app does with WFAS v3 can be done from a script: pairing, finding the paired servers, serving, playing, checking that a computer is ready, and controlling an instance that is already running.

This guide starts simple and goes all the way: the rules every command follows, then recipes for shell, PowerShell, Python, systemd and Home Assistant, then the full reference of the JSON output.

> Run `wfas help automation` for the short version on the terminal, and `wfas help pairing` for the WFAS v3 commands.
>
> This guide is for wfas 2.0. The command line of 1.x is different; the [CHANGELOG](CHANGELOG.md#breaking-changes-in-200) lists every old form with its replacement, and a 1.x command line run with 2.0 is refused with the exact replacement in the error.

---

## 1. Five minutes

```sh
# Is this computer ready for WFAS v3?
wfas doctor

# Which devices is this computer paired with, and which was played last?
wfas pairings

# Which paired servers are on the network right now?
wfas find

# Play the server played last (Ctrl+C, or q, to stop)
wfas client last

# Serve this computer's audio to the paired devices
wfas server
```

Add `--json` to any of them and the output becomes machine-readable.

Every command line has the form `wfas <command> [arguments] [options]`. The options belong to the command they follow; `--json`, `--quiet`, `--debug`, `--config <path>` and `--no-config` work with every command, before or after it.

---

## 2. The rules

### 2.1 Output: JSON Lines

With `--json`:

- **stdout** carries one complete JSON object per line (JSON Lines), and nothing else.
- **stderr** carries the messages meant for people. A script can ignore it, or log it.
- A command that **ends** (`wfas pairings`, `find`, `doctor`, `pair`, ...) prints one **result** object, with:
  - `"command"`: the command as it is typed, e.g. `"find"`, `"pairings"`, `"dlna discover"`;
  - `"status"`: `"ok"`, or `"error"`, or a value of its own (for example `"none"` for `find`, `"warn"` / `"fail"` for `doctor`);
  - `"schema"`: the version of the output (currently `2`);
  - on errors, `"error"` (a stable code, see 6.2), `"message"` (for people) and `"exit"` (the exit code).
- A server or a client that **keeps running** prints **event** objects as things happen: each has an `"event"` field.
- Usage errors (a wrong option) are JSON too when `--json` is on the command line.
- `"schema"` changes only if a field changes meaning. New fields can appear at any time: ignore the ones you do not know.

Names of devices come from the network and can contain any character: they are always escaped, so every line is valid JSON.

### 2.2 Exit codes

| Code | Meaning |
|---|---|
| 0 | Done. |
| 1 | Usage error, or a confirmation that was not given (`--yes` missing without a terminal). |
| 2 | Not found: no pairing, no server answered, the pairing window expired, the server was never reached. |
| 3 | Disconnected: a session that was running ended (the network, the server stopped, the pairing was removed there). |
| 4 | Resource error: port in use, engine not available, storage, audio device. |
| 5 | Refused by the control channel of a running instance. |

Check the exit code first, then read the output.

### 2.3 Settings

Every run uses the saved settings, the same file as the desktop app (`wfas config path` shows where it is); an option on the command line wins for that run. A script that must behave the same on every machine adds `--no-config`: the settings take their defaults for that run, and nothing is written to the file. Pairings and keys of WFAS v3 are not settings and are always used; which server was played last is a setting, so `wfas client last` needs the saved settings. So is the random address for Snapcast (`app.snapcastRandomMac`): with `--no-config` Snapcast gets the MAC address of the computer, unless `wfas snapcast listen` has an `--id`.

### 2.4 Secrets

- Never put a secret on the command line: it ends up in the shell history and, while the command runs, in the process list of every user of the computer.
- `wfas pair -` reads the pairing code from **stdin**.
- A pairing code is valid for two minutes and for one device. `wfas invite --json` prints it in its `pair_window` event, because you asked for machine output: treat that line as a secret and do not log it.
- A WFAS v2 key goes in `WFAS_AUTH_KEY` or in a file read with `--auth-key-file`, never inline.
- `wfas` never prints keys. `wfas config get` masks secrets unless `--reveal` is given.

### 2.5 Terminal or not

Some steps need a person: comparing the 6-digit codes of a PIN pairing, or answering "pair with it?" for a request. Without a terminal (or with `--json`) the command does not guess:

- a pairing request on a server is **refused** (`pair_request_refused`), never accepted by default;
- PIN pairing is refused with `needs_terminal`; use a code instead;
- `wfas reset-keys`, `wfas protocol v2` and `wfas config reset` need `--yes`.
- `wfas control` with more than one instance running needs `--pid` (`wfas control list` shows them); it never picks one.

---

## 3. The commands you will script

| Command | What it does | Ends with |
|---|---|---|
| `wfas pairings` | Protocol, device name, stream settings, pairings (the one played last is marked). | result |
| `wfas find [--timeout 1-30]` | Asks every paired server to answer; who did and at which address. Exit 0 if at least one answered, 2 if none. | result |
| `wfas doctor` | Checks engine, v3 port, keys, pairings, network, firewall, each with what to do. Exit 0 unless a check fails. | result |
| `wfas pair [code \| -]` | Pairs with the server showing that code. | result |
| `wfas invite [--pin] [--no-ask] [--mic]` | Opens a pairing window on this server for one device, two minutes. | events, then result |
| `wfas unpair <n\|name>` | Removes a pairing. | result |
| `wfas name [new name]` | Shows or sets the name other devices see. | result |
| `wfas protocol [v3\|v2]` | Shows the protocol of this device, or chooses it. | result |
| `wfas server [options]` | Serves the paired devices until stopped. | events |
| `wfas client [server] [options]` | Plays a paired server until stopped. | events |
| `wfas control [--pid N] status \| volume N \| mute \| unmute \| stop \| list` | Talks to an instance already running on this computer. | one object |
| `wfas config list \| get \| set \| reset` | Reads and changes the saved settings. | one object |
| `wfas dlna discover \| list \| add \| remove` | The DLNA renderers a server pushes to. | lines, then result |

**Choosing the server of a client.** `wfas client` takes the name of a pairing (exact, or a unique beginning), its number in `wfas pairings` (`wfas client 2`), an address on the local network, or `last`. An exact name wins over a number, so a pairing called `2` is found by its name. `#2` is still accepted, but only quoted (`'#2'`): an unquoted `#` starts a comment in bash, zsh, fish and PowerShell, and `wfas client #2` would reach wfas as `wfas client`. The same numbers work for DLNA renderers, RTP sources and Snapcast servers, clients and groups. Without a server, the client plays the server played last, or the only one, or asks.

**The stream of a server, for one run.** These options change the stream of `wfas server` for that run only; the saved settings stay as they are:

| Option | Meaning |
|---|---|
| `--codec pcm\|opus` | Uncompressed PCM, or Opus. |
| `--opus-kbps 32-510` | Opus bitrate (implies `--codec opus`). |
| `--opus-frame 120\|240\|480\|960` | Opus frame, in samples at 48 kHz (implies `--codec opus`). |
| `--sync` / `--no-sync` | Synchronised playback across the clients. |
| `--latency 20-1000` | The v3 latency, in milliseconds. |

To save them instead: `wfas config set wfas3.codec opus` (see `wfas config list` for every key).

**What a server captures.** `wfas server --capture <output>` sends one output of this computer instead of the default one (Windows and Linux): a name, a part of it that only one output has, or an id, from `capture_devices` in `wfas devices --json`. The id names exactly one output, so it is the one to use in a script. If the output is not connected the server ends with exit code 4 (error `capture_device`); if it goes away while streaming, with the event `error_capture_failed` and exit code 4. Another output is never sent in its place. `--capture auto` ignores a saved choice (`server.captureDevice`) for that run.

**Statistics.** `--stats [seconds]` (default 5) makes a server or a client print its session counters regularly; with `--json` one `stats` event each time. On the console, `s` prints them once, on a server and on a client.

---

## 4. Recipes

The examples use `jq` for JSON in the shell. Install it from your package manager, or use the Python recipes.

### 4.1 Health check

```sh
#!/bin/sh
# Exit 0 when this computer is ready for WFAS v3; print what to fix otherwise.
out=$(wfas doctor --json); code=$?
echo "$out" | jq -r '.checks[] | select(.level=="fail" or .level=="warn") | "\(.level): \(.message)\n  fix: \(.fix // "-")"'
exit $code
```

### 4.2 Wait until a paired server is reachable, then play it

```sh
#!/bin/sh
# Play the server called "Office" as soon as it answers; try for up to 2 minutes.
for i in $(seq 1 24); do
  if wfas find --timeout 5 --json | jq -e '.servers[] | select(.name=="Office" and .answered)' >/dev/null; then
    exec wfas client Office
  fi
done
echo "Office did not answer" >&2
exit 2
```

### 4.3 Keep playing, reconnect when the session ends

```sh
#!/bin/sh
# Exit 3 means the session ended (network, server stopped): try again.
while true; do
  wfas client last --quiet
  rc=$?
  case $rc in
    0) exit 0 ;;            # stopped on purpose (q, or 'wfas control stop')
    3) sleep 2 ;;           # disconnected: retry
    *) exit $rc ;;          # not found, usage, resource error: stop and look
  esac
done
```

The client already looks for its server again by itself while the session is only interrupted; this loop is for when it gives up. With `--v2` it waits up to 10 minutes for the network (event `status_link_lost`), then exits with 3.

### 4.4 Pair from a script

On the server (it prints the code in its `pair_window` event; treat that line as a secret):

```sh
wfas invite --no-ask --json | while read -r line; do
  ev=$(echo "$line" | jq -r '.event // .command')
  case $ev in
    pair_window) echo "$line" | jq -r .code > /run/user/$(id -u)/wfas-code ;;  # hand it over privately
    paired)      echo "paired with $(echo "$line" | jq -r .name)" ;;
  esac
done
```

On the client, with the code on stdin (never on the command line):

```sh
wfas pair - --json < /run/user/$(id -u)/wfas-code
```

`--no-ask` lets the code alone pair, without a question on the server's terminal: whoever has the code can pair while the window is open, so give it only to the device you mean.

### 4.5 Read the events of a client in Python

```python
import json, subprocess

p = subprocess.Popen(
    ["wfas", "client", "last", "--stats", "10", "--json"],
    stdout=subprocess.PIPE, text=True)

for line in p.stdout:
    ev = json.loads(line)
    kind = ev.get("event")
    if kind == "state":
        print(f"{ev['state']}: {ev['message']}")
    elif kind == "stats" and ev.get("session"):
        s = ev["session"]
        print(f"loss {s['loss_pct']}%  jitter {s['jitter_ms']:.1f} ms  delay {s['delay_ms']} ms")

print("exit code", p.wait())
```

### 4.6 A server that starts with the session (Linux, systemd)

`~/.config/systemd/user/wfas-server.service`:

```ini
[Unit]
Description=WiFi Audio Streaming server
After=pipewire.service network-online.target

[Service]
ExecStart=/usr/local/bin/wfas server --no-config --codec opus --opus-kbps 192 --quiet
Restart=on-failure
RestartSec=5

[Install]
WantedBy=default.target
```

```sh
systemctl --user enable --now wfas-server
journalctl --user -u wfas-server -f     # its messages
wfas control status                     # how it is doing
```

Adjust the path of `wfas` (`command -v wfas` shows it). `--no-config` makes the service independent of what is saved in the app; leave it out to serve with the saved settings instead (protocols, ports, microphone routing).

### 4.7 Windows (PowerShell)

```powershell
# Play the server used last; reconnect after a disconnection.
while ($true) {
    & wfas client last --quiet
    if ($LASTEXITCODE -ne 3) { break }
    Start-Sleep -Seconds 2
}

# The paired servers that answer, as objects
(wfas find --json | ConvertFrom-Json).servers | Where-Object answered |
    Select-Object number, name, address
```

To start a server at logon: Task Scheduler, action `wfas.exe server --quiet`, trigger "At log on".

### 4.8 Control a running instance

```sh
wfas control status --json | jq '{protocol, v3_serving, v3_clients, v3_client_names, volume}'
wfas control volume 60
wfas control mute
wfas control stop
wfas control list                       # several running: their PIDs and what each does
wfas control --pid 4242 status          # then one of them
```

`wfas control` talks only to an instance of the same user on the same computer, through a local channel; nothing is opened on the network.

### 4.9 Home Assistant

On the computer that runs Home Assistant (or over SSH to the one that plays):

```yaml
shell_command:
  wfas_play_office: "wfas client Office --quiet"
  wfas_stop: "wfas control stop"
  wfas_volume: "wfas control volume {{ level }}"

command_line:
  - sensor:
      name: WFAS clients
      command: "wfas control status --json"
      value_template: "{{ value_json.v3_clients | default(0) }}"
      scan_interval: 30
```

### 4.10 Monitoring

```sh
# One line per 30 s with what each client of this server reports
wfas server --stats 30 --json | jq -c 'select(.event=="stats") | .peers[] | {name, loss_pct, jitter_ms, buffer_ms}'
```

---

## 5. What the command line never does

The same rules as the app:

- A server is chosen by its **pairing**, never by an address alone. An address only says where to look.
- A pairing request is never accepted without a person, unless you asked for it explicitly (`--no-ask`, with a code only).
- No option carries a key; no output prints one.
- Switching to the legacy protocol (`wfas protocol v2`), erasing the keys (`wfas reset-keys`) and resetting everything (`wfas config reset`: the settings, every WFAS v3 pairing and key, and the first-run screens) need a confirmation, or `--yes`.
- A microphone of the computer is captured only when it is named (`--mic-input`); the microphone of a client only when its pairing allows it.
- A command line of 1.x is never run with a guess: it is refused with its replacement.

---

## 6. JSON reference (schema 2)

Schema 2 is the one of wfas 2.0: the `"command"` of the pairing commands is now the command as typed (`"pairings"` instead of `"v3 status"`, `"unpair"` instead of `"v3 remove"`, and so on), and new commands came (`dlna ...`, `control list`). Nothing else changed meaning.

### 6.1 Result objects

**`pairings`** (and `protocol` without an argument)

```json
{"command": "pairings", "schema": 2, "status": "ok", "protocol": "v3", "device": "Office-PC",
 "keys": "Secret Service", "port": 14114, "last_pair": 2,
 "stream": {"codec": "opus", "opus_kbps": 192, "opus_frame": 480, "latency_ms": 60, "sync": false, "accept_new": true, "pair_ask": true},
 "pairs": [{"number": 1, "name": "Phone", "guest": false, "microphone": false, "paused": false, "last": false},
           {"number": 2, "name": "Living room", "guest": false, "microphone": true, "paused": false, "last": true}]}
```

`keys` is `"file"` when no system credential store was found (the keys are then in a file readable by this account only).

**`find`** (`status` is `"ok"` or `"none"`)

```json
{"command": "find", "schema": 2, "status": "ok", "answered": 1, "asked": 2, "ms": 812,
 "servers": [{"number": 1, "name": "Phone", "guest": false, "microphone": false, "paused": false, "last": false,
              "answered": false, "address": null, "port": null},
             {"number": 2, "name": "Living room", "guest": false, "microphone": true, "paused": false, "last": true,
              "answered": true, "address": "192.168.1.20", "port": 14114}]}
```

**`doctor`** (`status` is `"ok"`, `"warn"` or `"fail"`; `level` of each check is `ok`, `info`, `warn` or `fail`)

```json
{"command": "doctor", "schema": 2, "status": "warn",
 "checks": [{"id": "protocol", "level": "ok", "message": "WFAS v3 is the protocol of this device.", "fix": null},
            {"id": "firewall", "level": "warn", "message": "A firewall is active: ...", "fix": "sudo ufw allow 14114/udp && sudo ufw allow 14115/udp"}]}
```

Check ids: `protocol`, `engine`, `port`, `keys`, `pairings`, `network`, `firewall`.

**Others**: `pair` -> `"paired": "<name>"`; `invite` -> `"paired": "<name>"`; `unpair` -> `"removed": "<name>", "number": N`; `name` -> `"device": "<name>"`; `protocol v3|v2` -> `"protocol": "v3"|"v2"`; `reset-keys` -> `"status": "ok"`.

**`dlna discover`**, **`dlna list`**: one line per renderer (`"index"`, `"name"`, `"udn"`, and for discover `"address"`, `"model"`, `"saved"`), then a result with `"count"`. `dlna add` -> `"name"`, `"udn"`, `"already"`; `dlna remove` -> `"removed": N`.

**`control list`**: one line per running instance (`"pid"`, `"mode"`, `"started"`), then a result with `"count"`. The command line of a process is never printed: it may hold a key typed there.

### 6.2 Error codes

| `error` | When |
|---|---|
| `usage` | A wrong option or value (also from the option parser). |
| `changed_in_2` | A command line of 1.x: `"message"` has its replacement, `"changelog"` the link to the table. |
| `v3_off` | WFAS v2 (legacy) is the protocol of this device. |
| `engine_unavailable` | The WFAS v3 engine does not load or fails its self-test. |
| `port_in_use` | UDP 14114 is taken, usually by the app or another `wfas`. |
| `capture_device` | The output to capture is not connected (exit code 4), or more than one matches the name (exit code 1). |
| `storage` | The keys or pairings cannot be read or written. |
| `network` | No usable network. |
| `no_pairs` | No pairing yet. |
| `no_last_pair` | `wfas client last`, but no server was played yet. |
| `not_found` | No pairing matches the name or number given. |
| `no_code` / `invalid_code` | `wfas pair` without a code, or with one that is not a WFAS v3 code. |
| `needs_terminal` | A step that needs a person (PIN comparison) without a terminal. |
| `pair_failed` | The pairing did not complete (`reason` and `race` say more). |
| `timeout` | No answer from the server in time. |
| `window_expired` | The pairing window closed without a pairing. |
| `not_confirmed` | `reset-keys` or `protocol v2` without a confirmation or `--yes`. |

### 6.3 Events

| `event` | From | Fields |
|---|---|---|
| `server_starting` | server | `pid`, `ip`, `protocol`, `port`, `multicast`, `rtp`, `http`, `snapcast`, `capture` (the output, or `auto`), ... |
| `error_capture_failed` | server | `message`. The audio cannot be captured any more: the server ends with exit code 4. |
| `v3_server` | server | `device`, `port`, `multicast`, `stream` (as in `pairings`), `this_run_only`, `paired` |
| `client_connected` / `client_disconnected` | server | `name` |
| `peers` | server, console `l` | `peers`: `name`, `number`, `streaming`, `microphone`, `synchronised`, `multicast` |
| `stats` | server (`--stats`, console `s`) | `role: "server"`, `peers`: as `peers` plus `received`, `lost`, `loss_pct`, `jitter_ms`, `buffer_ms`, `rekeys` |
| `stats` | client (`--stats`, console `s`) | `role: "client"`, `session`: `server`, `received`, `lost`, `loss_pct`, `jitter_ms`, `delay_ms`, `synchronised`, `clock_offset_ms`, `rekeys`, `silent` (null while not connected) |
| `client_connecting` | client | `pid`, `server`, `protocol` |
| `state` | client | `state` (`searching`, `connecting`, `connected`, `waiting`, `stopped`, `idle`), `server`, `reason` (for waiting/stopped: `not_found`, `busy`, `not_permitted`, `suspect`, `removed`, `guest_ended`, `lost`, `unsupported`), `stream` (when connected: `codec`, `sample_rate`, `channels`, `latency_ms`), `message` |
| `choose_server` | client | `servers`: names; several answered and none was named |
| `pair_window` | `invite`, server `p`/`n` | `kind` (`code`/`pin`), `code` (**secret**), `qr`, `seconds`, `device` |
| `paired` | `invite`, server | `name` |
| `pair_attempt_failed` | `invite`, server | `count` |
| `pair_request_refused` | `invite`, server | `name`, `reason` |
| `notice` | any | `message` |
| `error` | any | `message`, sometimes `error` and `exit` |

---

## 7. Where to go next

- `wfas help pairing`: every WFAS v3 command and option.
- `wfas help all`: the whole reference; `man wfas` where the man page is installed.
- Questions and ideas: the issues of [WiFiAudioStreaming-Desktop](https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/issues).
