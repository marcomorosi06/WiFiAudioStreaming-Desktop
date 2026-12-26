/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 */

data class HelpEntry(
    val syntax: String,
    val brief: String,
    val default: String? = null,
    val detail: String? = null,
    val tokens: List<String> = emptyList()
)

data class HelpBlock(
    val heading: String? = null,
    val intro: String? = null,
    val entries: List<HelpEntry> = emptyList(),
    val outro: String? = null
)

data class HelpTopic(
    val key: String,
    val title: String,
    val tagline: String,
    val aliases: List<String> = emptyList(),
    val intro: String? = null,
    val blocks: List<HelpBlock> = emptyList(),
    val examples: List<Pair<String, String>> = emptyList(),
    val seeAlso: List<String> = emptyList()
)

/**
 * The reference of the command line, written once: 'wfas help' prints it, the
 * man page is generated from it, and 'wfas help --json' hands it to scripts.
 * CliHelpCheck fails the build if it documents an option the parser does not
 * accept, or leaves one out.
 */
object CliHelpModel {

    const val TAGLINE = "Stream audio over your local network."

    /** The WFAS v3 specification, in the source tree of the core. */
    const val WFAS_V3_SPEC_URL = "https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/src/main/native/wfas3/core/WFAS_V3_PROTOCOL.md"

    /** The automation guide: scripts, JSON output, exit codes, recipes. */
    const val AUTOMATION_GUIDE_URL = "https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/AUTOMATION.md"

    val SYNOPSIS: List<String> = listOf(
        "wfas server [options]",
        "wfas client [server] [options]",
        "wfas pair | invite | pairings | find | unpair | name | reset-keys | protocol | doctor",
        "wfas rtp <command> [source] [options]",
        "wfas snapcast <command> [arguments] [options]",
        "wfas dlna <command>",
        "wfas gui [server | client] [options]",
        "wfas monitor [theme] [--groove [amount]]",
        "wfas v2 <command>",
        "wfas devices | control | config | firewall | update | licenses",
        "wfas help [topic | all]"
    )

    /** The commands, one line each, for the overview. */
    val COMMANDS: List<Pair<String, String>> = listOf(
        "server"      to "stream this computer's audio to the paired devices",
        "client"      to "play a paired server",
        "pair"        to "pair with a server that shows a code (or --pin)",
        "invite"      to "on a server: show a code another device pairs with",
        "pairings"    to "list the pairings of this device",
        "find"        to "which paired servers answer now",
        "unpair"      to "remove a pairing",
        "name"        to "show or set the name other devices see",
        "reset-keys"  to "erase every WFAS v3 key and pairing",
        "protocol"    to "WFAS v3 or v2 for this device",
        "doctor"      to "check what WFAS v3 needs here",
        "rtp"         to "play someone else's RTP stream",
        "snapcast"    to "join and control a Snapcast multiroom system",
        "dlna"        to "the DLNA renderers a server pushes to",
        "gui"         to "open the desktop app",
        "monitor"     to "a spectrum of this computer's audio",
        "v2"          to "WFAS v2, the legacy protocol",
        "devices"     to "the audio devices and their exact names",
        "control"     to "talk to a running instance",
        "config"      to "read and change the settings",
        "firewall"    to "let the other devices reach this one",
        "update"      to "look for a newer release",
        "licenses"    to "the third-party licences",
        "help"        to "this reference"
    )

    val LINKS: List<Pair<String, String>> = listOf(
        "Desktop source"   to "https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop",
        "Android app"      to "https://github.com/marcomorosi06/WiFiAudioStreaming-Android",
        "WFAS v3 protocol" to WFAS_V3_SPEC_URL,
        "WFAS v2 protocol (legacy)" to "https://github.com/marcomorosi06/wfas-protocol",
        "Automation guide" to AUTOMATION_GUIDE_URL
    )

    /** The environment variables wfas reads, for the help and the man page. */
    val ENVIRONMENT: List<Pair<String, String>> = listOf(
        SettingsRepository.ENV_AUTH_KEY to
            "The WFAS v2 pre-shared key, for a v2 server or client in key mode and for 'wfas control' " +
            "toward an instance in key mode. It keeps the key off the command line.",
        "WFAS_NO_TRAY" to "Set (to anything but 0) to start the window without the Linux tray icon, as --tray off.",
        "WFAS3_TRACE" to "Set to 1 to print the WFAS v3 trace of the window on its terminal (events, sessions, " +
            "counters; never keys, codes or audio), as 'wfas gui --debug'.",
        "WFAS_VIZ" to "How the visualizer draws: plain (no escape sequences), mono (no colour), full " +
            "(escape sequences even when the terminal is not recognised).",
        "WFAS_VIZ_COLS, WFAS_VIZ_ROWS" to "The size of the visualizer, for a terminal that does not report its own.",
        "NO_COLOR" to "Set to print without colours.",
        "VISUAL, EDITOR" to "The editor 'wfas config edit' opens.",
        "XDG_CONFIG_HOME, XDG_STATE_HOME, XDG_RUNTIME_DIR" to
            "On Linux, where the settings, the WFAS v3 records and the control session files are."
    )

    // -- topics -----------------------------------------------------------------------

    private val START = HelpTopic(
        key = "start",
        title = "Getting started",
        tagline = "the commands, global options, saved settings",
        aliases = listOf("basics", "commands", "global"),
        intro = "wfas sends this computer's audio to other devices on the same network, or plays " +
                "theirs. WFAS v3, its own protocol, is the default: devices pair once, only paired " +
                "devices connect, and the audio is always encrypted. Start with 'wfas pair' on one " +
                "side and 'wfas invite' (or the app) on the other, then 'wfas server' and " +
                "'wfas client'. wfas also speaks RTP, HTTP, DLNA and Snapcast, to reach devices that " +
                "know nothing of WFAS, and listens to RTP and Snapcast too.\n\n" +
                "Every run uses the saved settings, the same ones as the desktop app; an option on " +
                "the command line wins for that run. Launched by a double click wfas opens the app; " +
                "from a terminal with no command it prints a short hint.",
        blocks = listOf(
            HelpBlock(
                heading = "Global options",
                intro = "Valid with every command, before or after it.",
                entries = listOf(
                    HelpEntry(
                        syntax = "--json",
                        brief = "Machine-readable output: JSON Lines on stdout. See 'wfas help automation'.",
                        tokens = listOf("--json")
                    ),
                    HelpEntry(
                        syntax = "--quiet",
                        brief = "Only what was asked for, and errors on stderr; no banners.",
                        tokens = listOf("--quiet")
                    ),
                    HelpEntry(
                        syntax = "--debug",
                        brief = "Diagnostic output. Details under 'wfas help runtime'.",
                        tokens = listOf("--debug")
                    ),
                    HelpEntry(
                        syntax = "--config <path>",
                        brief = "Use another settings file for this run.",
                        tokens = listOf("--config")
                    ),
                    HelpEntry(
                        syntax = "--no-config",
                        brief = "Ignore the saved settings for this run: every setting takes its default.",
                        tokens = listOf("--no-config"),
                        detail = "Nothing is written to the settings during the run either. For " +
                                "scripts and services that must behave the same on every machine. " +
                                "WFAS v3 pairings and keys are not settings, and stay in use; the " +
                                "server played last is a setting, so 'wfas client last' needs them."
                    ),
                    HelpEntry(
                        syntax = "--help, -h",
                        brief = "The help of the command it follows, as in 'wfas server --help'.",
                        tokens = listOf("--help", "-h")
                    ),
                    HelpEntry(
                        syntax = "--version, -V",
                        brief = "Print the version.",
                        tokens = listOf("--version", "-V")
                    )
                )
            )
        ),
        examples = listOf(
            "wfas pair"                       to "pair with a server: type the code it shows",
            "wfas server"                     to "serve this computer's audio to the paired devices",
            "wfas client"                     to "play the paired server used last",
            "wfas server --no-config --rtp"   to "the defaults plus RTP, whatever is saved",
            "wfas help server"                to "everything about one command"
        ),
        seeAlso = listOf("server", "client", "pairing")
    )

    private val SERVER = HelpTopic(
        key = "server",
        title = "Server",
        tagline = "wfas server: send this computer's audio",
        aliases = listOf("send"),
        intro = "Captures what this computer is playing and sends it with WFAS v3 to the paired " +
                "devices, until it is stopped (q, Ctrl-C, or 'wfas control stop'). --v2 serves " +
                "WFAS v2, the legacy protocol, instead; the options marked 'WFAS v2 only' apply then, " +
                "and a v3 server says once that it ignores them. RTP, HTTP, DLNA and Snapcast can run " +
                "alongside: see 'wfas help protocols'.",
        blocks = listOf(
            HelpBlock(
                heading = "Delivery",
                entries = listOf(
                    HelpEntry(
                        syntax = "server",
                        brief = "Start the server.",
                        tokens = listOf("server")
                    ),
                    HelpEntry(
                        syntax = "--multicast",
                        brief = "Serve every listener at once on a multicast group, instead of one by one.",
                        tokens = listOf("--multicast"),
                        detail = "WFAS v3: every paired device, on UDP " + wfas3.W3.GROUP_PORT + "; the " +
                                "microphone of the clients is unicast only. WFAS v2: the " +
                                "239.255.0.1 and [ff02::5746] groups, and --auth-mode applies to " +
                                "unicast only. With WFAS v2, RTP, HTTP, DLNA and Snapcast are served " +
                                "from the multicast path, so with any of them multicast is on, and " +
                                "the server says so; WFAS v3 leaves the choice to you (RTP goes to " +
                                "its own group either way)."
                    ),
                    HelpEntry(
                        syntax = "--v2",
                        brief = "Serve WFAS v2, the legacy protocol, for this run.",
                        tokens = listOf("--v2"),
                        detail = "For a device that does not have WFAS v3 yet. The setting stays as " +
                                "it is ('wfas protocol v2' changes it). See 'wfas help v2'."
                    ),
                    HelpEntry(
                        syntax = "--port <n>",
                        brief = "WFAS v2 only: the streaming port.",
                        default = "9090",
                        tokens = listOf("--port"),
                        detail = "WFAS v3 always uses UDP " + wfas3.W3.UDP_PORT + ", and " +
                                wfas3.W3.GROUP_PORT + " for multicast."
                    ),
                    HelpEntry(
                        syntax = "--persist",
                        brief = "WFAS v2 only: keep a unicast server up when its client leaves.",
                        default = "off: a v2 unicast server exits with its client",
                        tokens = listOf("--persist"),
                        detail = "A WFAS v3 server already serves every paired device until it is " +
                                "stopped. A WFAS v2 unicast server serves one session; with " +
                                "--persist the port stays bound and the next client is served " +
                                "without a restart, which suits systemd better than Restart=always. " +
                                "Saved as server.persist."
                    )
                )
            ),
            HelpBlock(
                heading = "The stream of a WFAS v3 server, for this run",
                intro = "The saved stream settings stay as they are (save them with " +
                        "'wfas config set wfas3.<key>').",
                entries = listOf(
                    HelpEntry(
                        syntax = "--codec pcm|opus",
                        brief = "Uncompressed PCM, or Opus.",
                        tokens = listOf("--codec")
                    ),
                    HelpEntry(
                        syntax = "--opus-kbps <32-510>",
                        brief = "Opus bitrate; implies --codec opus.",
                        tokens = listOf("--opus-kbps")
                    ),
                    HelpEntry(
                        syntax = "--opus-frame <120|240|480|960>",
                        brief = "Opus frame in samples at 48 kHz (2.5 to 20 ms); implies --codec opus.",
                        tokens = listOf("--opus-frame")
                    ),
                    HelpEntry(
                        syntax = "--sync, --no-sync",
                        brief = "Synchronised playback across the clients, or not.",
                        tokens = listOf("--sync", "--no-sync")
                    ),
                    HelpEntry(
                        syntax = "--latency <20-1000>",
                        brief = "The latency the clients aim at, in milliseconds.",
                        default = "wfas3.latencyMs",
                        tokens = listOf("--latency"),
                        detail = "It decides how much a client buffers: more survives a noisier " +
                                "network, less cuts the delay."
                    ),
                    HelpEntry(
                        syntax = "--stats [seconds]",
                        brief = "Print the session counters every few seconds.",
                        default = "5",
                        tokens = listOf("--stats"),
                        detail = "Received and lost packets, jitter, buffer and delay of each " +
                                "client; with --json one 'stats' event each time. The key s " +
                                "prints them once."
                    )
                )
            ),
            HelpBlock(
                heading = "Capture",
                entries = listOf(
                    HelpEntry(
                        syntax = "--capture <output | auto>",
                        brief = "Send the audio of one output, not of the default one (Windows, Linux).",
                        default = "the saved choice, else auto",
                        tokens = listOf("--capture"),
                        detail = "An output listed by 'wfas devices': its whole name, a part that only " +
                                "one output has, or its id. If it is not connected the server does not " +
                                "start, and if it goes away for more than a few seconds the server " +
                                "stops (exit code 4): it never sends another output instead. auto " +
                                "follows the default output of the system. Native engine only; macOS always " +
                                "captures the whole system. Saved as server.captureDevice."
                    ),
                    HelpEntry(
                        syntax = "--hear-local",
                        brief = "Keep playing on this computer's speakers while streaming.",
                        default = "off: local playback is muted for the session",
                        tokens = listOf("--hear-local"),
                        detail = "While capturing, the server mutes local playback so the audio is " +
                                "not heard twice. What it mutes is the output, not the capture: the " +
                                "WASAPI render endpoint on Windows, the captured PulseAudio/PipeWire " +
                                "sink on Linux, the system volume on macOS; the previous state comes " +
                                "back when the server stops. Native engine only. Saved as " +
                                "server.muteRender (off keeps the speakers on)."
                    ),
                    HelpEntry(
                        syntax = "--legacy-engine",
                        brief = "Capture with FFmpeg instead of the native audio engine.",
                        tokens = listOf("--legacy-engine"),
                        detail = "The native engine is the default: WASAPI loopback on Windows (no " +
                                "virtual driver needed), ScreenCaptureKit on macOS, " +
                                "PulseAudio/PipeWire on Linux. The FFmpeg path is for a Linux " +
                                "without libpulse, and for macOS 12.2 and earlier."
                    ),
                    HelpEntry(
                        syntax = "--volume <0-100>",
                        brief = "Volume of the audio sent.",
                        default = "100",
                        tokens = listOf("--volume")
                    )
                )
            ),
            HelpBlock(
                heading = "The microphone of the clients",
                intro = "A client can send its microphone back (talkback). The server decides what " +
                        "to do with it.",
                entries = listOf(
                    HelpEntry(
                        syntax = "--mic-routing <m>",
                        brief = "mix | virtual | off",
                        default = "the saved net.micRoutingMode, off at first",
                        tokens = listOf("--mic-routing"),
                        detail = "mix      blend it into the audio this server sends\n" +
                                "virtual  expose it here as a microphone, for calls and games\n" +
                                "off      take no microphone\n\n" +
                                "With WFAS v3 a device sends its microphone only if its pairing " +
                                "allows it: this server asks when the device pairs."
                    ),
                    HelpEntry(
                        syntax = "--mic-input <name>",
                        brief = "With mix: also mix this computer's own microphone into the stream.",
                        default = "none",
                        tokens = listOf("--mic-input"),
                        detail = "Named, never assumed: without it no microphone of this computer is " +
                                "captured. A fragment of the name is enough, as for --output."
                    ),
                    HelpEntry(
                        syntax = "--mute",
                        brief = "Start with the microphones muted (the clients', and this computer's with --mic-input).",
                        tokens = listOf("--mute"),
                        detail = "The audio sent is not touched. 'wfas control mute' does the same " +
                                "on a running server."
                    ),
                    HelpEntry(
                        syntax = "--mic-port <n>",
                        brief = "WFAS v2 only: the port the microphone comes back on.",
                        default = "9092",
                        tokens = listOf("--mic-port"),
                        detail = "With WFAS v3 the microphone travels inside the paired session."
                    )
                )
            ),
            HelpBlock(
                heading = "Session descriptor",
                intro = "An SDP file describes an RTP stream well enough for VLC, ffplay or any " +
                        "RTP receiver to open it. With RTP on, the server always leaves one in the " +
                        "temporary folder (stream.sdp), removed when it stops. Both options need RTP.",
                entries = listOf(
                    HelpEntry(
                        syntax = "--sdp",
                        brief = "Print the SDP when the server starts.",
                        tokens = listOf("--sdp")
                    ),
                    HelpEntry(
                        syntax = "--sdp-out <path>",
                        brief = "Also write the SDP to a file.",
                        tokens = listOf("--sdp-out")
                    )
                )
            ),
            HelpBlock(
                heading = "While it runs",
                intro = "Commands typed on the terminal, followed by Enter.",
                entries = listOf(
                    HelpEntry(syntax = "q", brief = "Stop."),
                    HelpEntry(syntax = "v <0-100>", brief = "Set the volume."),
                    HelpEntry(syntax = "p", brief = "Show a pairing code (WFAS v3), or a new invite (WFAS v2 with --qr)."),
                    HelpEntry(syntax = "n", brief = "WFAS v3: open a PIN pairing window."),
                    HelpEntry(syntax = "c", brief = "WFAS v3: close the pairing window."),
                    HelpEntry(syntax = "l", brief = "Who is listening: the paired devices, and the Snapcast clients."),
                    HelpEntry(syntax = "s", brief = "WFAS v3: the session statistics."),
                    HelpEntry(syntax = "r", brief = "WFAS v2 with --qr: a new key (WFAS v3 renews its keys by itself).")
                )
            )
        ),
        examples = listOf(
            "wfas server"                         to "serve the paired devices with the saved settings",
            "wfas server --multicast"             to "serve every paired device at once",
            "wfas server --codec opus --opus-kbps 192 --sync" to "an Opus, synchronised stream for this run",
            "wfas server --hear-local"            to "keep hearing the audio on this computer too",
            "wfas server --capture Headset"       to "send only what plays on that output",
            "wfas server --mic-routing virtual"   to "the clients' microphone as a microphone here",
            "wfas server --rtp --sdp"             to "also plain RTP, and print its descriptor",
            "wfas server --stats 10 --json"       to "events and counters for a script",
            "wfas server --v2 --port 9500"        to "a WFAS v2 server on another port"
        ),
        seeAlso = listOf("pairing", "protocols", "network", "v2")
    )

    private val CLIENT = HelpTopic(
        key = "client",
        title = "Client",
        tagline = "wfas client: play a paired server",
        aliases = listOf("play"),
        intro = "Plays one of the paired WFAS v3 servers on a local device, until it is stopped. " +
                "With --v2 it plays a WFAS v2 server instead: the one at the address given, or the " +
                "first one it discovers.",
        blocks = listOf(
            HelpBlock(
                heading = "Which server",
                entries = listOf(
                    HelpEntry(
                        syntax = "client [server]",
                        brief = "Play a server.",
                        default = "the server played last, or the only one",
                        tokens = listOf("client"),
                        detail = "WFAS v3: the name of a pairing (exact, or a beginning that matches " +
                                "only one), its number in 'wfas pairings', 'last', or an " +
                                "address, where wfas asks the paired servers which one it is. 2 is " +
                                "the second pairing, unless a pairing is called \"2\": an exact name " +
                                "wins. #2 works too, but only quoted ('#2'): an unquoted # starts a " +
                                "comment in bash, zsh, fish and PowerShell. With --v2: the " +
                                "address of the server."
                    ),
                    HelpEntry(
                        syntax = "--v2",
                        brief = "Play a WFAS v2 server, for this run.",
                        tokens = listOf("--v2")
                    ),
                    HelpEntry(
                        syntax = "--port <n>",
                        brief = "WFAS v2 only: the port of the server.",
                        default = "9090",
                        tokens = listOf("--port")
                    ),
                    HelpEntry(
                        syntax = "--auth-key <key|->, --auth-key-file <path>",
                        brief = "WFAS v2 only: the key of a server in key mode. See 'wfas help v2'.",
                        tokens = listOf("--auth-key", "--auth-key-file")
                    )
                )
            ),
            HelpBlock(
                heading = "Playback",
                entries = listOf(
                    HelpEntry(
                        syntax = "--output <name>",
                        brief = "Audio output device.",
                        default = "the system default",
                        tokens = listOf("--output"),
                        detail = "A fragment of the name is enough, in any case, as 'Loopback'. " +
                                "'wfas devices' prints the exact names."
                    ),
                    HelpEntry(
                        syntax = "--volume <0-100>",
                        brief = "Starting volume.",
                        default = "100",
                        tokens = listOf("--volume")
                    ),
                    HelpEntry(
                        syntax = "--buffer <ms>",
                        brief = "How much audio is held before it plays.",
                        default = "WFAS v3: wfas3.latencyMs; WFAS v2: audio.latencyMs",
                        tokens = listOf("--buffer"),
                        detail = "More survives a noisier network, less cuts the delay. WFAS v3 " +
                                "takes 20 to 1000 ms, WFAS v2 0 to 5000. The USB link has its " +
                                "own, --usb-buffer."
                    ),
                    HelpEntry(
                        syntax = "--stats [seconds]",
                        brief = "WFAS v3: print the session counters every few seconds.",
                        default = "5",
                        tokens = listOf("--stats")
                    )
                )
            ),
            HelpBlock(
                heading = "Microphone",
                intro = "Sends this computer's microphone to the server (talkback), next to the audio " +
                        "it plays. With WFAS v3 the pairing must allow it.",
                entries = listOf(
                    HelpEntry(
                        syntax = "--mic",
                        brief = "Send the microphone.",
                        tokens = listOf("--mic")
                    ),
                    HelpEntry(
                        syntax = "--mic-input <name>",
                        brief = "Which microphone. Same matching as --output.",
                        tokens = listOf("--mic-input")
                    ),
                    HelpEntry(
                        syntax = "--mute",
                        brief = "Start with the microphone muted; the audio keeps playing.",
                        tokens = listOf("--mute")
                    ),
                    HelpEntry(
                        syntax = "--mic-port <n>",
                        brief = "WFAS v2 only: the port the microphone goes to.",
                        default = "9092",
                        tokens = listOf("--mic-port")
                    )
                )
            ),
            HelpBlock(
                heading = "While it plays",
                entries = listOf(
                    HelpEntry(syntax = "q", brief = "Disconnect."),
                    HelpEntry(syntax = "v <0-100>", brief = "Set the volume."),
                    HelpEntry(syntax = "m", brief = "WFAS v3: microphone on or off."),
                    HelpEntry(syntax = "s", brief = "WFAS v3: the session statistics.")
                )
            )
        ),
        examples = listOf(
            "wfas client"                          to "play the paired server used last",
            "wfas client Office"                   to "play the pairing named Office",
            "wfas client 2"                        to "play the second pairing",
            "wfas client --output Loopback"        to "play into a loopback device",
            "wfas client --buffer 60"              to "a shorter delay, for a steady network",
            "wfas client --mic"                    to "talk back to the server",
            "wfas client 192.168.1.5 --v2"         to "a WFAS v2 server, at that address"
        ),
        seeAlso = listOf("pairing", "network", "runtime")
    )

    private val PAIRING = HelpTopic(
        key = "pairing",
        title = "Pairing (WFAS v3)",
        tagline = "pair, invite, pairings, find, unpair, name, reset-keys, protocol, doctor",
        aliases = listOf("v3", "wfas3", "pair", "invite", "pairings", "find", "unpair", "name",
            "reset-keys", "protocol", "doctor"),
        intro = "Devices pair once, with a code or a PIN, and from then on only paired devices " +
                "connect; the audio is always encrypted. A v3 server does not announce itself on " +
                "the network, and its port is open only while it is in use. The keys stay on this " +
                "device, in the system credential store when there is one. The specification marks " +
                "WFAS v3 experimental until an independent review is done: " + WFAS_V3_SPEC_URL,
        blocks = listOf(
            HelpBlock(
                heading = "Commands",
                entries = listOf(
                    HelpEntry(
                        syntax = "pair [code | -]",
                        brief = "On a client: pair with the server that shows the code (or, with --pin, the PIN).",
                        tokens = listOf("pair"),
                        detail = "Without a code it is asked on the terminal, without echo; a code " +
                                "typed on the command line stays in the shell history. '-' reads it " +
                                "from standard input, for scripts. With --pin it lists the servers " +
                                "with an open PIN window, asks for the PIN, then for the comparison " +
                                "of the 6-digit codes."
                    ),
                    HelpEntry(
                        syntax = "invite",
                        brief = "On a server: open a pairing window for one device, for two minutes.",
                        tokens = listOf("invite"),
                        detail = "Prints a code and its QR code, or with --pin an 8-digit PIN. With " +
                                "a code this terminal asks before pairing, unless --no-ask is given " +
                                "or the app setting says otherwise; with no terminal the code alone " +
                                "is enough. With a PIN both devices then show the same 6-digit code, " +
                                "and you confirm here that they match. While 'wfas server' runs, " +
                                "press p or n there instead."
                    ),
                    HelpEntry(
                        syntax = "pairings",
                        brief = "The pairings of this device, numbered, with the one played last marked.",
                        tokens = listOf("pairings")
                    ),
                    HelpEntry(
                        syntax = "find",
                        brief = "Ask the paired servers to answer: which do, and at which address.",
                        tokens = listOf("find"),
                        detail = "Only the paired servers recognise the question, so nobody else on " +
                                "the network learns anything. Exit 0 when one answered, 2 when none did."
                    ),
                    HelpEntry(
                        syntax = "unpair <n | name>",
                        brief = "Remove one pairing; the other device is told when it next connects.",
                        tokens = listOf("unpair")
                    ),
                    HelpEntry(
                        syntax = "name [new name]",
                        brief = "Show or set the name other devices see. Empty: the computer name.",
                        tokens = listOf("name")
                    ),
                    HelpEntry(
                        syntax = "reset-keys",
                        brief = "Erase every WFAS v3 key and pairing of this device.",
                        tokens = listOf("reset-keys"),
                        detail = "Every paired device has to be paired again. It asks first, or " +
                                "wants --yes."
                    ),
                    HelpEntry(
                        syntax = "protocol [v3 | v2]",
                        brief = "Show the protocol of this device, or choose it, for the app and the command line.",
                        tokens = listOf("protocol"),
                        detail = "Switching to v2 explains the difference and asks first, or wants " +
                                "--yes. The v3 pairings stay while v2 is on. For a single run, " +
                                "--v2 on server or client does the same."
                    ),
                    HelpEntry(
                        syntax = "doctor",
                        brief = "Check what WFAS v3 needs on this computer, and say what to do about it.",
                        tokens = listOf("doctor"),
                        detail = "Engine and self-test, the v3 port, where the keys are kept, paused " +
                                "pairings, the network and the firewall. Exit 0 unless a check fails."
                    )
                )
            ),
            HelpBlock(
                heading = "Options",
                entries = listOf(
                    HelpEntry(
                        syntax = "--pin",
                        brief = "pair, invite: a PIN and a code comparison instead of a code.",
                        tokens = listOf("--pin")
                    ),
                    HelpEntry(
                        syntax = "--mic",
                        brief = "pair: ask the server to accept this device's microphone; invite: allow the new device's.",
                        tokens = listOf("--mic")
                    ),
                    HelpEntry(
                        syntax = "--no-ask",
                        brief = "invite: pair the first device that uses the code, without asking here.",
                        tokens = listOf("--no-ask")
                    ),
                    HelpEntry(
                        syntax = "--timeout <1-30>",
                        brief = "find: how long to wait, in seconds.",
                        default = "4",
                        tokens = listOf("--timeout")
                    ),
                    HelpEntry(
                        syntax = "--yes",
                        brief = "reset-keys, protocol v2: confirm without a question.",
                        tokens = listOf("--yes")
                    ),
                    HelpEntry(
                        syntax = "--one-way",
                        brief = "pair: only this computer listens to the server. Without it a pairing works " +
                                "both ways: the server may also listen to this computer.",
                        tokens = listOf("--one-way")
                    ),
                    HelpEntry(
                        syntax = "--guest",
                        brief = "pair: refused here. A guest pairing lives only in memory, so it would end with the command; pair as a guest from the app.",
                        tokens = listOf("--guest")
                    )
                )
            )
        ),
        examples = listOf(
            "wfas invite"                      to "on the server: show a pairing code and its QR",
            "wfas pair"                        to "on the client: type that code",
            "wfas invite --pin"                to "pair with a PIN and a code comparison",
            "wfas pairings"                    to "the pairings, numbered",
            "wfas unpair 2"                    to "remove the second pairing",
            "echo \"\$CODE\" | wfas pair -"      to "pair from a script, the code on stdin",
            "wfas find --json"                 to "which paired servers answer, for a script"
        ),
        seeAlso = listOf("server", "client", "automation")
    )

    private val PROTOCOLS = HelpTopic(
        key = "protocols",
        title = "Streaming protocols",
        tagline = "RTP, HTTP, DLNA, Snapcast from a server; wfas dlna",
        aliases = listOf("http", "dlna", "multiroom", "rtp-server", "snapcast-server"),
        intro = "Besides WFAS, 'wfas server' can speak four standard protocols at the same time, " +
                "so devices that have never heard of WFAS can play the audio. None of them is " +
                "authenticated or encrypted: the protection of WFAS covers the WFAS stream only, " +
                "and these send the same audio in the clear to anyone who asks. With WFAS v2 they " +
                "are served from the multicast path, so with any of them multicast is on; WFAS v3 " +
                "feeds them from its own capture, one by one or to a group as chosen, and sends " +
                "RTP to its own group. Receiving RTP and " +
                "Snapcast is under 'wfas help receive'.",
        blocks = listOf(
            HelpBlock(
                heading = "RTP",
                intro = "Plain RTP for VLC, ffplay and hardware receivers. --sdp tells the receiver " +
                        "what it gets.",
                entries = listOf(
                    HelpEntry(syntax = "--rtp", brief = "Also send RTP.", tokens = listOf("--rtp")),
                    HelpEntry(syntax = "--rtp-port <n>", brief = "RTP port.", default = "9094", tokens = listOf("--rtp-port"))
                )
            ),
            HelpBlock(
                heading = "HTTP",
                intro = "A stream any browser or media player opens by URL.",
                entries = listOf(
                    HelpEntry(syntax = "--http", brief = "Also serve HTTP.", tokens = listOf("--http")),
                    HelpEntry(syntax = "--http-port <n>", brief = "HTTP port (TCP).", default = "8080", tokens = listOf("--http-port")),
                    HelpEntry(syntax = "--http-safari", brief = "AAC that Safari plays; implies --http.", tokens = listOf("--http-safari"))
                )
            ),
            HelpBlock(
                heading = "DLNA",
                intro = "Pushes the audio to the saved DLNA renderers, so they start playing " +
                        "without anyone touching them.",
                entries = listOf(
                    HelpEntry(syntax = "--dlna", brief = "Also push to the saved DLNA renderers.", tokens = listOf("--dlna")),
                    HelpEntry(syntax = "--dlna-port <n>", brief = "Port of the media endpoint (TCP).", default = "8081", tokens = listOf("--dlna-port")),
                    HelpEntry(syntax = "--dlna-format <f>", brief = "auto | lpcm | wav | mp3 | adts", default = "auto", tokens = listOf("--dlna-format")),
                    HelpEntry(
                        syntax = "dlna discover",
                        brief = "Find the renderers on this network, numbered.",
                        tokens = listOf("dlna")
                    ),
                    HelpEntry(syntax = "dlna list", brief = "The saved renderers, numbered."),
                    HelpEntry(
                        syntax = "dlna add <n | name | udn>",
                        brief = "Save a renderer found by 'dlna discover'.",
                        detail = "The list is the same as the app's (server.dlnaDevices)."
                    ),
                    HelpEntry(syntax = "dlna remove <n | name | udn | all>", brief = "Remove saved renderers.")
                )
            ),
            HelpBlock(
                heading = "Snapcast server",
                intro = "Synchronised multiroom audio: any snapclient on the network (Raspberry Pi, " +
                        "ESP32, Home Assistant, the Snapcast apps) joins and stays in sync.",
                entries = listOf(
                    HelpEntry(syntax = "--snapcast", brief = "Also be a Snapcast server.", tokens = listOf("--snapcast")),
                    HelpEntry(syntax = "--snapcast-port <n>", brief = "Audio port (TCP).", default = "1704", tokens = listOf("--snapcast-port")),
                    HelpEntry(syntax = "--snapcast-control-port <n>", brief = "JSON-RPC control port (TCP).", default = "1705", tokens = listOf("--snapcast-control-port")),
                    HelpEntry(
                        syntax = "--snapcast-codec <c>",
                        brief = "pcm | flac | opus",
                        default = "pcm",
                        tokens = listOf("--snapcast-codec"),
                        detail = "flac roughly halves the bandwidth; opus needs 48000 Hz, 16 bit, stereo."
                    ),
                    HelpEntry(syntax = "--snapcast-chunk <n>", brief = "Chunk size in ms: 10 | 20 | 40 | 60.", default = "20", tokens = listOf("--snapcast-chunk")),
                    HelpEntry(syntax = "--snapcast-buffer <n>", brief = "Playback buffer of the clients, in ms.", default = "1000", tokens = listOf("--snapcast-buffer")),
                    HelpEntry(syntax = "--snapcast-name <s>", brief = "The stream name the clients see.", default = "default", tokens = listOf("--snapcast-name"))
                )
            )
        ),
        examples = listOf(
            "wfas server --rtp --sdp"                       to "RTP, and its descriptor on stdout",
            "wfas server --http"                            to "listen from a browser on port 8080",
            "wfas dlna discover"                            to "the DLNA renderers around",
            "wfas dlna add 1"                               to "save the first one",
            "wfas server --dlna"                            to "push to the saved renderers",
            "wfas server --snapcast --snapcast-codec flac"  to "multiroom, half the bandwidth"
        ),
        seeAlso = listOf("receive", "server", "config")
    )

    private val RECEIVE = HelpTopic(
        key = "receive",
        title = "Receiving RTP & Snapcast",
        tagline = "wfas rtp, wfas snapcast: streams this computer did not start",
        aliases = listOf("rtp", "snapcast", "listen", "snapclient"),
        intro = "'wfas rtp' plays a stream sent by ffmpeg, VLC, a hardware sender or another wfas " +
                "server. 'wfas snapcast' joins a Snapcast server as one of its clients, in sync with " +
                "every other room, and reads and changes the whole installation from its control " +
                "channel. Neither is the WFAS client, which is 'wfas client'.",
        blocks = listOf(
            HelpBlock(
                heading = "RTP  (wfas rtp <command>)",
                intro = "A source is an .sdp file, - for the descriptor on standard input, an " +
                        "address, or the name, number or address of a source saved earlier. The " +
                        "options below have the last word, so a saved source plays on another " +
                        "port without editing it.",
                entries = listOf(
                    HelpEntry(
                        syntax = "rtp listen [source]",
                        brief = "Play an RTP stream. Without a source, the only saved one.",
                        tokens = listOf("rtp")
                    ),
                    HelpEntry(
                        syntax = "rtp inspect <source>",
                        brief = "Say what the descriptor means, and what it leaves out.",
                        detail = "Reads the SDP without opening a socket: the address, the format, " +
                                "whether it is multicast, whether the audio plays natively or " +
                                "through FFmpeg. What the descriptor did not say and wfas had to " +
                                "assume is a warning: those assumptions are what makes a stream " +
                                "play at the wrong speed or pitch."
                    ),
                    HelpEntry(
                        syntax = "rtp sdp [source]",
                        brief = "Print the SDP of a source, for another player; --sdp-out writes it to a file."
                    ),
                    HelpEntry(syntax = "rtp sources", brief = "The saved sources, numbered."),
                    HelpEntry(
                        syntax = "rtp save [name]",
                        brief = "Save the source the options describe.",
                        detail = "One with the same address and port is replaced. The list is the " +
                                "app's (app.rtpSources)."
                    ),
                    HelpEntry(syntax = "rtp forget <name | n | all>", brief = "Remove saved sources.")
                )
            ),
            HelpBlock(
                heading = "RTP options",
                entries = listOf(
                    HelpEntry(
                        syntax = "--sdp-file <path | ->",
                        brief = "The descriptor, from a file or standard input.",
                        tokens = listOf("--sdp-file"),
                        detail = "Same as giving it as the source; for scripts that do not want " +
                                "wfas to guess what the source is."
                    ),
                    HelpEntry(
                        syntax = "--address <addr>",
                        brief = "Multicast group to join, or local address to listen on.",
                        default = "any interface",
                        tokens = listOf("--address"),
                        detail = "224.0.0.0/4 and ff00::/8 are multicast groups, joined on the " +
                                "interface --interface names. Anything else means unicast."
                    ),
                    HelpEntry(syntax = "--port <n>", brief = "Port to listen on.", default = "9094, or what the SDP says", tokens = listOf("--port")),
                    HelpEntry(
                        syntax = "--codec <name>",
                        brief = "Payload encoding, as in the a=rtpmap line.",
                        default = "L16",
                        tokens = listOf("--codec"),
                        detail = "L16 is raw PCM and plays straight through, the lowest latency. " +
                                "Every other encoding goes through FFmpeg."
                    ),
                    HelpEntry(
                        syntax = "--rate <hz>",
                        brief = "Sample rate, 8000-192000.",
                        default = "48000",
                        tokens = listOf("--rate"),
                        detail = "It has to match the sender: a wrong rate plays at the wrong speed " +
                                "and pitch, without any error."
                    ),
                    HelpEntry(syntax = "--channels <n>", brief = "1 or 2.", default = "2", tokens = listOf("--channels")),
                    HelpEntry(
                        syntax = "--payload <n>",
                        brief = "RTP payload type, 0-127.",
                        default = "96",
                        tokens = listOf("--payload"),
                        detail = "Other payload types are ignored, which keeps two streams on one port apart."
                    ),
                    HelpEntry(syntax = "--name <text>", brief = "Label of the source, when saving and in the lists.", tokens = listOf("--name")),
                    HelpEntry(
                        syntax = "--buffer <ms>",
                        brief = "How much audio is held before it plays, 0-5000.",
                        default = "audio.latencyMs",
                        tokens = listOf("--buffer")
                    )
                ),
                outro = "--output and --volume work as for 'wfas client'; --mute here mutes the playback."
            ),
            HelpBlock(
                heading = "Snapcast  (wfas snapcast <command>)",
                intro = "The server is an address, the name or number of a saved one, or nothing: then " +
                        "it is looked for over mDNS, and used if it is the only one. Clients and " +
                        "groups are named by their name, id, address or number; a fragment of the name " +
                        "is enough when it matches only one.",
                entries = listOf(
                    HelpEntry(syntax = "snapcast listen [server]", brief = "Join and play in sync.", tokens = listOf("snapcast")),
                    HelpEntry(
                        syntax = "snapcast mixer [server]",
                        brief = "Play, and control the whole installation from one screen.",
                        detail = "Arrows or j k move, left and right change the volume by 5, m " +
                                "mutes, g moves the client to another group, d detaches it into a " +
                                "group of its own, e renames, o sets its offset, t picks the stream, " +
                                "f refreshes, q leaves. On a group row the volume keys move every " +
                                "client in it by the same amount. Everything shown comes from the " +
                                "server, and every key is a command to it. Without an interactive " +
                                "terminal, or with --json, it prints the status lines of " +
                                "'snapcast listen' instead."
                    ),
                    HelpEntry(syntax = "snapcast discover", brief = "Find the Snapcast servers on this network; --watch keeps the list updating."),
                    HelpEntry(syntax = "snapcast status [server]", brief = "Groups, clients and streams; --watch redraws on every change."),
                    HelpEntry(syntax = "snapcast clients | groups | streams [server]", brief = "One view, one row per entry; --watch too."),
                    HelpEntry(syntax = "snapcast volume <client> <0-100>", brief = "Set a client's volume."),
                    HelpEntry(syntax = "snapcast mute <client>, snapcast unmute <client>", brief = "Mute or unmute a client."),
                    HelpEntry(
                        syntax = "snapcast offset <client> <ms>",
                        brief = "Delay a client, -2000 to 2000, to line it up with a slower room."
                    ),
                    HelpEntry(syntax = "snapcast rename <client> <name>", brief = "Rename a client."),
                    HelpEntry(
                        syntax = "snapcast move <client> <group>",
                        brief = "Move a client into another group.",
                        detail = "Snapcast has no move command: wfas rewrites the members of the " +
                                "target group with the client added."
                    ),
                    HelpEntry(
                        syntax = "snapcast split <client>",
                        brief = "Give a client a group of its own.",
                        detail = "Some servers leave a client removed from a group invisible while " +
                                "it keeps playing: wfas checks, and puts it back if that happened."
                    ),
                    HelpEntry(syntax = "snapcast group-mute <group>, snapcast group-unmute <group>", brief = "Mute or unmute a whole group."),
                    HelpEntry(syntax = "snapcast group-rename <group> <name>", brief = "Rename a group."),
                    HelpEntry(syntax = "snapcast group-stream <group> <stream>", brief = "Point a group at a stream of 'snapcast streams'."),
                    HelpEntry(syntax = "snapcast servers", brief = "The saved servers, numbered."),
                    HelpEntry(syntax = "snapcast save [name]", brief = "Save the server --host describes (the app's app.snapcastServers)."),
                    HelpEntry(syntax = "snapcast forget <name | n | all>", brief = "Remove saved servers.")
                )
            ),
            HelpBlock(
                heading = "Snapcast options",
                entries = listOf(
                    HelpEntry(syntax = "--host <host>", brief = "The server, when it is not an argument.", tokens = listOf("--host")),
                    HelpEntry(syntax = "--port <audio port>", brief = "Audio port of the server.", default = "1704", tokens = listOf("--port")),
                    HelpEntry(
                        syntax = "--control-port <n>",
                        brief = "JSON-RPC control port of the server.",
                        default = "1705, or the audio port plus one",
                        tokens = listOf("--control-port"),
                        detail = "Without the control channel the audio still plays, but nothing " +
                                "can change its volume from elsewhere and the rest of the " +
                                "installation stays invisible."
                    ),
                    HelpEntry(syntax = "--name <client name>", brief = "listen, mixer: the name announced to the server.", default = "the computer's name", tokens = listOf("--name")),
                    HelpEntry(
                        syntax = "--id <id>",
                        brief = "listen, mixer: the client identifier.",
                        default = "this computer's MAC address, or a random one",
                        tokens = listOf("--id"),
                        detail = "The server remembers volume, offset and group by identifier. To tell " +
                                "Snapcast a random address, kept from then on, run 'wfas config set " +
                                "app.snapcastRandomMac on': 'wfas server --snapcast' shows it too, in " +
                                "place of the MAC address. The computer's name is still sent (--name)."
                    ),
                    HelpEntry(syntax = "--offset <ms>", brief = "listen, mixer: this client's offset, -2000 to 2000.", tokens = listOf("--offset")),
                    HelpEntry(
                        syntax = "--no-audio",
                        brief = "mixer: control without playing, as a remote control.",
                        tokens = listOf("--no-audio")
                    ),
                    HelpEntry(syntax = "--watch", brief = "discover, status, clients, groups, streams: keep the view updating.", tokens = listOf("--watch"))
                ),
                outro = "--volume, --mute and --offset go through the control channel, so every " +
                        "other app sees them; without it --volume and --mute are applied here only."
            ),
            HelpBlock(
                heading = "While listening",
                intro = "Both take commands on the terminal, and answer 'wfas control'.",
                entries = listOf(
                    HelpEntry(syntax = "q", brief = "Stop."),
                    HelpEntry(syntax = "v <0-100>", brief = "Set the volume."),
                    HelpEntry(syntax = "m, u", brief = "Mute, unmute."),
                    HelpEntry(syntax = "s", brief = "RTP: packets, loss and buffer. Snapcast: codec, buffer and sync."),
                    HelpEntry(syntax = "g", brief = "Snapcast: the groups and clients."),
                    HelpEntry(syntax = "o <ms>", brief = "Snapcast: this client's offset.")
                )
            )
        ),
        examples = listOf(
            "wfas rtp listen stream.sdp"                 to "play what an SDP file describes",
            "ffmpeg ... | wfas rtp listen -"             to "the descriptor from a pipe",
            "wfas rtp listen 239.255.0.1:9094"           to "join a multicast group directly",
            "wfas rtp save kitchen --address 239.255.0.1" to "remember it as 'kitchen'",
            "wfas rtp listen kitchen --viz"              to "listen, with the spectrum",
            "wfas snapcast listen"                       to "join the only server around",
            "wfas snapcast mixer --no-audio"             to "control the house without playing here",
            "wfas snapcast volume kitchen 40"            to "turn the kitchen down",
            "wfas snapcast clients --json"               to "one JSON line per client"
        ),
        seeAlso = listOf("protocols", "runtime")
    )

    private val NETWORK = HelpTopic(
        key = "network",
        title = "Network & USB",
        tagline = "interfaces, IPv4/IPv6, the USB cable, Wi-Fi with the cable",
        aliases = listOf("usb", "wifi", "ip", "ipv6", "interface"),
        intro = "How the audio gets across. These options apply to server, client, rtp listen and " +
                "snapcast (and the interface ones to the discovery commands too).",
        blocks = listOf(
            HelpBlock(
                heading = "Interface and address family",
                entries = listOf(
                    HelpEntry(
                        syntax = "--interface <name>",
                        brief = "Network interface to use.",
                        default = "Auto",
                        tokens = listOf("--interface"),
                        detail = "Its name or its display name, as 'wfas server --debug' lists them."
                    ),
                    HelpEntry(
                        syntax = "-4, --ipv4",
                        brief = "IPv4 only.",
                        tokens = listOf("-4", "--ipv4")
                    ),
                    HelpEntry(
                        syntax = "-6, --ipv6",
                        brief = "IPv6 only.",
                        tokens = listOf("-6", "--ipv6")
                    )
                ),
                outro = "Without either, WFAS v2 binds both families and joins both groups " +
                        "(239.255.0.1 and [ff02::5746]), picking per peer the most usable address; " +
                        "force one only to work around a broken network. WFAS v3 follows the " +
                        "family of the interface by itself."
            ),
            HelpBlock(
                heading = "USB cable",
                entries = listOf(
                    HelpEntry(
                        syntax = "--usb",
                        brief = "Stream over the USB cable (USB tethering on the phone).",
                        tokens = listOf("--usb"),
                        detail = "The phone becomes the gateway and wfas finds the link. The jitter " +
                                "is lower and steadier than on Wi-Fi, which lets the buffer shrink. " +
                                "The cable is then the only way, for every protocol: WFAS sends " +
                                "nothing over Wi-Fi or another network and waits for the cable if " +
                                "it is not up yet (WFAS v2 too, unless --wifi on); --http serves " +
                                "the cable address to callers on the cable only; --rtp goes " +
                                "through the cable; --dlna and --snapcast, which need a network, " +
                                "do not start. Without the cable nothing is sent. On macOS " +
                                "recent phones (NCM) need no driver, older ones (RNDIS) do. Saved as " +
                                "net.usbMode."
                    ),
                    HelpEntry(syntax = "--no-usb", brief = "No USB link for this run, whatever is saved.", tokens = listOf("--no-usb")),
                    HelpEntry(
                        syntax = "--usb-buffer <ms>",
                        brief = "The buffer used while the USB link is up, 5-120; implies --usb.",
                        default = "20",
                        tokens = listOf("--usb-buffer")
                    ),
                    HelpEntry(
                        syntax = "--usb-iface <name>",
                        brief = "The tethering interface, or Auto; implies --usb.",
                        tokens = listOf("--usb-iface")
                    ),
                    HelpEntry(
                        syntax = "--wifi on|auto|off",
                        brief = "server, client: whether WFAS also goes over Wi-Fi.",
                        default = "auto",
                        tokens = listOf("--wifi"),
                        detail = "on    over Wi-Fi and over the cable, even with --usb (WFAS v2;\n" +
                                "      WFAS v3 keeps to the cable with --usb)\n" +
                                "auto  over Wi-Fi while USB mode is off; with --usb the cable\n" +
                                "      only, waiting for it when it is not there\n" +
                                "off   never over Wi-Fi: the cable, and the other protocols\n\n" +
                                "With off and nothing else that can run (no cable, and none of " +
                                "--rtp, --http, --dlna or --snapcast that may run), there is " +
                                "nothing to serve and the server does not start. Saved as " +
                                "net.wfasMode."
                    )
                )
            )
        ),
        examples = listOf(
            "wfas server --usb"                  to "serve over the USB cable",
            "wfas server --usb --usb-buffer 10"  to "USB with a small buffer",
            "wfas client -6"                     to "an IPv6-only network",
            "wfas server --interface eth0"       to "only on that interface"
        ),
        seeAlso = listOf("server", "client", "troubleshooting")
    )

    private val RUNTIME = HelpTopic(
        key = "runtime",
        title = "App, monitor & control",
        tagline = "gui, monitor, control, devices, update, the visualizer, diagnostics",
        aliases = listOf("gui", "monitor", "control", "devices", "viz", "debug", "update", "licenses", "help"),
        blocks = listOf(
            HelpBlock(
                heading = "The desktop app",
                entries = listOf(
                    HelpEntry(
                        syntax = "gui [server | client [server]]",
                        brief = "Open the app; with server or client, start that right away.",
                        tokens = listOf("gui"),
                        detail = "The window opens even when the app is set to start in the tray; " +
                                "if it is already running, its window is shown and the command " +
                                "returns. After server or client come their options, as for " +
                                "'wfas server' and 'wfas client'. A double click opens the app too."
                    ),
                    HelpEntry(
                        syntax = "--tray auto|on|off",
                        brief = "gui: the Linux tray icon for this run.",
                        default = "auto",
                        tokens = listOf("--tray"),
                        detail = "See 'wfas help troubleshooting'."
                    )
                )
            ),
            HelpBlock(
                heading = "Visualizer",
                entries = listOf(
                    HelpEntry(
                        syntax = "monitor [theme]",
                        brief = "A spectrum of this computer's audio, with nothing sent anywhere.",
                        tokens = listOf("monitor"),
                        detail = "Reads the system audio without lowering its volume. A theme is a " +
                                "hex colour such as #1e88e5 or rainbow."
                    ),
                    HelpEntry(
                        syntax = "--viz [theme]",
                        brief = "server, client, rtp listen, snapcast listen: draw the spectrum of the audio.",
                        tokens = listOf("--viz")
                    ),
                    HelpEntry(
                        syntax = "monitor --capture <output>",
                        brief = "The spectrum of one output, as 'wfas server --capture' would send it.",
                        tokens = listOf("--capture")
                    ),
                    HelpEntry(
                        syntax = "--groove [amount]",
                        brief = "With the spectrum: follow the melody instead of the raw levels.",
                        tokens = listOf("--groove"),
                        detail = "Each band is compared with its neighbours, so a note that stands " +
                                "out of its region is lifted, and a slow envelope is subtracted, so " +
                                "the constant part of the mix stops dominating. Amount: soft, " +
                                "normal, hard, or 0-160. The key w turns it on and off."
                    )
                ),
                outro = "In the visualizer: q quits (y confirms), v then the arrows set the volume, w switches the groove."
            ),
            HelpBlock(
                heading = "A running instance  (wfas control <command>)",
                intro = "Through a local channel to an instance of this user on this computer, " +
                        "window or terminal; nothing is opened on the network.",
                entries = listOf(
                    HelpEntry(syntax = "control status", brief = "What it is doing: mode, volume, protocols, clients.", tokens = listOf("control")),
                    HelpEntry(syntax = "control volume <0-100>", brief = "Volume: of the playback on a client or receiver, of the audio sent on a server."),
                    HelpEntry(
                        syntax = "control mute, control unmute",
                        brief = "On a WFAS client or server the microphone channel; on rtp and snapcast the playback."
                    ),
                    HelpEntry(syntax = "control stop", brief = "Stop it."),
                    HelpEntry(syntax = "control list", brief = "The running instances, with their PID and what they do."),
                    HelpEntry(
                        syntax = "--pid <n>",
                        brief = "Which instance, when more than one runs.",
                        tokens = listOf("--pid"),
                        detail = "With more than one and no --pid, wfas lists them and stops: it " +
                                "does not pick one."
                    ),
                    HelpEntry(
                        syntax = "--auth-key <key|->, --auth-key-file <path>",
                        brief = "control: the WFAS v2 key of an instance in key mode.",
                        tokens = listOf("--auth-key", "--auth-key-file")
                    )
                )
            ),
            HelpBlock(
                heading = "Devices, updates, licences",
                entries = listOf(
                    HelpEntry(
                        syntax = "devices",
                        brief = "The audio devices, with the exact name for --output, --mic-input and --capture.",
                        tokens = listOf("devices"),
                        detail = "A device normally appears only if it answers a format probe, which " +
                                "fails while another sound server (PulseAudio, PipeWire, JACK) holds " +
                                "it, as on many Linux systems. When none answers, all are listed, " +
                                "and the list says so."
                    ),
                    HelpEntry(
                        syntax = "update",
                        brief = "Look for a newer release on GitHub.",
                        tokens = listOf("update"),
                        detail = "The check at every start is app.autoUpdateCheckEnabled: " +
                                "'wfas config set app.autoUpdateCheckEnabled off' turns it off."
                    ),
                    HelpEntry(syntax = "licenses", brief = "The third-party licences, and which part each one covers.", tokens = listOf("licenses")),
                    HelpEntry(
                        syntax = "help [topic | all]",
                        brief = "This reference: an overview, one topic, or all of it.",
                        tokens = listOf("help"),
                        detail = "A topic is also reached by a command name, as 'wfas help rtp'. " +
                                "'wfas help --json' prints the whole reference as JSON."
                    )
                )
            ),
            HelpBlock(
                heading = "Diagnostics",
                entries = listOf(
                    HelpEntry(
                        syntax = "--debug",
                        brief = "A live table of the audio packets, the network interfaces, then the internal log.",
                        detail = "With --mic also the microphone table. The interfaces are listed by " +
                                "name and display name, as --interface and --usb-iface take them. " +
                                "For 'wfas gui' it prints the WFAS v3 trace of the window (events, " +
                                "sessions, counters; never keys, codes or audio), as WFAS3_TRACE=1. " +
                                "It also lets the Java runtime print its own warnings."
                    )
                )
            )
        ),
        examples = listOf(
            "wfas gui"                       to "open the app",
            "wfas gui server --multicast"    to "open it, serving",
            "wfas monitor rainbow --groove"  to "the system audio as a rainbow spectrum",
            "wfas client --viz \"#1e88e5\""    to "play, with a blue spectrum",
            "wfas control list"              to "what is running",
            "wfas control --pid 4242 volume 60" to "set the volume of that one",
            "wfas devices --json"            to "the audio devices, for a script"
        ),
        seeAlso = listOf("automation", "troubleshooting")
    )

    private val AUTOMATION = HelpTopic(
        key = "automation",
        title = "Automation and scripting",
        tagline = "JSON output, exit codes",
        aliases = listOf("json", "scripts", "scripting", "exit-codes"),
        intro = "Every command can be driven by a script. With --json, stdout carries one complete " +
                "JSON object per line (JSON Lines) and nothing else; messages for people go to " +
                "stderr. A command that ends prints one result object with \"command\", " +
                "\"status\" and, on errors, a stable \"error\" code and the \"exit\" code; a server " +
                "or a client running prints \"event\" objects as things happen. Usage errors are " +
                "JSON too. \"schema\" is the version of the output: fields are added, never changed " +
                "in meaning without a new schema (this is schema " + CliJson.SCHEMA + "). The guide, " +
                "with recipes for shell, PowerShell, Python, systemd and Home Assistant: " +
                AUTOMATION_GUIDE_URL,
        blocks = listOf(
            HelpBlock(
                heading = "Exit codes",
                intro = "0 done; 1 usage error, or a confirmation not given; 2 not found (no pairing, " +
                        "no server answered, the window or the invite expired, no running instance); " +
                        "3 disconnected; 4 resource error (port in use, engine, storage, audio " +
                        "device); 5 refused by the control channel of a running instance."
            ),
            HelpBlock(
                heading = "Good habits",
                intro = "Never put a secret on the command line: 'wfas pair -' reads the code from " +
                        "standard input, --auth-key-file and WFAS_AUTH_KEY keep a WFAS v2 key out of " +
                        "it. Check the exit code before reading the output. --no-config makes a " +
                        "script behave the same on every machine. 'wfas doctor --json' is a health check."
            )
        ),
        examples = listOf(
            "wfas pairings --json"                to "the pairings, as JSON",
            "wfas find --timeout 2 --json"        to "which paired servers answer now",
            "wfas client last --json"             to "play the server used last; events on stdout",
            "wfas server --no-config --json"      to "a server with the defaults, for a service",
            "wfas doctor --json"                  to "a health check for monitoring"
        ),
        seeAlso = listOf("pairing", "runtime", "config")
    )

    private val CONFIG = HelpTopic(
        key = "config",
        title = "Settings, firewall & files",
        tagline = "wfas config, wfas firewall, environment, file locations",
        aliases = listOf("settings", "firewall", "files", "environment", "env"),
        intro = "One settings file, config.json, is shared by the command line and the app. Every " +
                "run reads it; --no-config ignores it, --config names another one.",
        blocks = listOf(
            HelpBlock(
                heading = "Settings  (wfas config <command>)",
                entries = listOf(
                    HelpEntry(syntax = "config list", brief = "Every setting and its value.", tokens = listOf("config")),
                    HelpEntry(syntax = "config get <key>", brief = "One setting, as audio.sampleRate."),
                    HelpEntry(syntax = "config set <key> <value>", brief = "Change one setting. Yes/no settings take on or off."),
                    HelpEntry(syntax = "config path", brief = "Where config.json is."),
                    HelpEntry(syntax = "config edit", brief = "Open it in \$VISUAL, \$EDITOR or the default editor."),
                    HelpEntry(
                        syntax = "config reset",
                        brief = "A fresh start: every setting back to its default, the saved WFAS v2 key too.",
                        detail = "Every WFAS v3 pairing and key is erased as well, and the welcome and the " +
                                "security notice show again. Refused, with nothing changed, while the app or " +
                                "another wfas holds the pairings. It asks first, or wants --yes."
                    ),
                    HelpEntry(syntax = "config export [file]", brief = "Write the settings to a file, or to stdout."),
                    HelpEntry(syntax = "config import <file>", brief = "Load settings from a file."),
                    HelpEntry(
                        syntax = "--reveal",
                        brief = "list, get, export: show the secrets instead of ********.",
                        tokens = listOf("--reveal"),
                        detail = "Only to an interactive terminal: redirected output and --json are " +
                                "refused, and 'config export --reveal' asks before writing secrets " +
                                "in plain text. This guards against accidents, not against a program " +
                                "running as you, which can read the credential store anyway."
                    ),
                    HelpEntry(syntax = "--yes", brief = "reset: confirm without a question.")
                )
            ),
            HelpBlock(
                heading = "Firewall  (wfas firewall <command>)",
                intro = "Lets the other devices reach this one: UDP for WFAS (" + wfas3.W3.UDP_PORT +
                        " and " + wfas3.W3.GROUP_PORT + " for v3; the streaming, discovery 9091 and " +
                        "microphone ports for v2; mDNS 5353 with Snapcast), and TCP for HTTP, DLNA and " +
                        "Snapcast when they are on in the settings.",
                entries = listOf(
                    HelpEntry(
                        syntax = "firewall allow [ports]",
                        brief = "Open the ports, or the ones listed (UDP, as 9090,9091).",
                        tokens = listOf("firewall"),
                        detail = "Windows: adds the rules to Windows Firewall, after one approval " +
                                "as administrator. Linux: prints the command for the firewall in " +
                                "use (ufw or firewalld), to run yourself. Elsewhere it says that no " +
                                "firewall it knows is active."
                    ),
                    HelpEntry(
                        syntax = "firewall status",
                        brief = "Windows: whether the rule is there. Linux: the command, as allow prints it."
                    )
                )
            )
        ),
        examples = listOf(
            "wfas config set audio.sampleRate 44100"   to "a setting for both app and command line",
            "wfas config set app.autoUpdateCheckEnabled off"  to "no update check at start",
            "wfas config export backup.json"           to "a copy of the settings",
            "wfas config reset --yes"                  to "the defaults, without a question",
            "wfas firewall allow"                      to "let the paired devices in"
        ),
        seeAlso = listOf("automation", "network")
    )

    private val V2 = HelpTopic(
        key = "v2",
        title = "WFAS v2 (legacy)",
        tagline = "--v2, keys and encryption, QR invites, discovery",
        aliases = listOf("legacy", "security", "qr", "wfas2"),
        intro = "WFAS v2 is the protocol of the devices that do not have WFAS v3 yet. Only one of " +
                "the two is on at a time: 'wfas protocol v2' switches this device, --v2 on server " +
                "or client does it for one run. Everything here applies to WFAS v2 only.\n\n" +
                "A command line run uses the WFAS v2 security saved in the settings (key mode, " +
                "encryption, QR pairing), unless a security option is given: then those options " +
                "decide, as a whole. RTP, HTTP, DLNA and Snapcast are never authenticated or " +
                "encrypted, so with --encrypt they send the same audio in the clear.",
        blocks = listOf(
            HelpBlock(
                heading = "Authorization and encryption",
                entries = listOf(
                    HelpEntry(
                        syntax = "--auth-mode <m>",
                        brief = "off | ask | key",
                        default = "the saved security.mode",
                        tokens = listOf("--auth-mode"),
                        detail = "off  accept anyone\n" +
                                "ask  ask on the terminal for each client that connects\n" +
                                "key  require the pre-shared key\n\n" +
                                "Unicast only. Key mode without a key given looks for one in " +
                                SettingsRepository.ENV_AUTH_KEY + ", then in the system credential " +
                                "store, then asks on the terminal; with none, nothing starts."
                    ),
                    HelpEntry(
                        syntax = "--ask-timeout <sec>",
                        brief = "With ask: seconds before an unanswered client is refused; 0 waits for ever.",
                        default = "60",
                        tokens = listOf("--ask-timeout"),
                        detail = "Without a terminal, or with --json, nobody can answer: the client " +
                                "is refused and the reason logged."
                    ),
                    HelpEntry(
                        syntax = "--auth-key <key|->",
                        brief = "The pre-shared key; implies key mode.",
                        tokens = listOf("--auth-key"),
                        detail = "It never travels on the wire: both sides prove they hold it " +
                                "(HMAC challenge-response). Written inline it is readable in the " +
                                "process list and stays in the shell history: '-' reads it from " +
                                "standard input instead."
                    ),
                    HelpEntry(
                        syntax = "--auth-key-file <path>",
                        brief = "The key, from the first non-empty line of a file; implies key mode.",
                        tokens = listOf("--auth-key-file")
                    ),
                    HelpEntry(
                        syntax = "--encrypt",
                        brief = "Encrypt the audio (ChaCha20-Poly1305); needs a key.",
                        tokens = listOf("--encrypt")
                    ),
                    HelpEntry(
                        syntax = "--qr",
                        brief = "server: make a key for this run, encrypt, and show its pairing QR.",
                        tokens = listOf("--qr"),
                        detail = "The key lives in this process only, never in the settings or the " +
                                "credential store, and dies with the server: a device paired this " +
                                "way is paired until the server stops. p prints a new invite, r " +
                                "makes a new key."
                    )
                )
            ),
            HelpBlock(
                heading = "QR invites and discovery  (wfas v2 <command>)",
                intro = "An invite carries the address, the port and a 256-bit key, and lasts " +
                        WfasPairingUri.PAIRING_TTL_SECONDS + " seconds. Its key never travels on the wire.",
                entries = listOf(
                    HelpEntry(
                        syntax = "v2 invite",
                        brief = "An invite from the running v2 server, drawn as a QR code.",
                        tokens = listOf("v2"),
                        detail = "Its key lives only in that server's memory, so with no v2 server " +
                                "running there is nothing to invite to (exit 2). --watch keeps a " +
                                "live countdown that renews it: p new invite, r new key, k shows " +
                                "the key, q quits."
                    ),
                    HelpEntry(syntax = "v2 regenerate", brief = "The same, with a new key: in multicast it drops every listener of the old one."),
                    HelpEntry(
                        syntax = "v2 join <link>",
                        brief = "Play the server of an invite link (wifiaudio://pair?... or the https one).",
                        detail = "It takes the options of 'wfas client'. A link opened by the system " +
                                "does the same."
                    ),
                    HelpEntry(syntax = "v2 inspect <link>", brief = "What a link contains, without connecting; exit 2 if it expired."),
                    HelpEntry(syntax = "v2 encode <text>", brief = "Draw any text as a QR code."),
                    HelpEntry(syntax = "v2 status", brief = "QR pairing state, origin of the key, the wifiaudio:// handler."),
                    HelpEntry(syntax = "v2 off", brief = "QR pairing off; the key typed by hand comes back."),
                    HelpEntry(
                        syntax = "v2 register, v2 unregister",
                        brief = "Register or remove the wifiaudio:// handler of this user.",
                        detail = "Every run registers it already, and repairs it when it points at " +
                                "another executable; register shows the repair failing loudly."
                    ),
                    HelpEntry(
                        syntax = "v2 discover",
                        brief = "The WFAS v2 servers on this network.",
                        detail = "v2 servers announce themselves, so nothing is probed. WFAS v3 " +
                                "servers do not: 'wfas find' asks the paired ones."
                    ),
                    HelpEntry(syntax = "v2 reference", brief = "The reference of the WFAS v2 wire protocol."),
                    HelpEntry(syntax = "--watch", brief = "invite, regenerate, discover: keep the view updating."),
                    HelpEntry(syntax = "--no-qr", brief = "Only the link, no QR code.", tokens = listOf("--no-qr")),
                    HelpEntry(syntax = "--plain", brief = "Two characters per module, for fonts without half blocks.", tokens = listOf("--plain")),
                    HelpEntry(syntax = "--invert", brief = "For terminals with a light background.", tokens = listOf("--invert")),
                    HelpEntry(syntax = "--show-key", brief = "Show the key instead of masking it.", tokens = listOf("--show-key"))
                )
            )
        ),
        examples = listOf(
            "wfas server --v2 --qr"                               to "a v2 server, encrypted, with its pairing QR",
            "wfas server --v2 --auth-key-file key.txt --encrypt"  to "v2, encrypted with a key you chose",
            "wfas v2 invite --watch"                              to "a QR that renews itself",
            "wfas v2 join 'wifiaudio://pair?...'"                 to "play from an invite link",
            "wfas v2 discover --json"                             to "the v2 servers, for a script"
        ),
        seeAlso = listOf("pairing", "server", "client")
    )

    private val TROUBLESHOOTING = HelpTopic(
        key = "troubleshooting",
        title = "Troubleshooting",
        tagline = "tray icon, audio engine, multicast",
        aliases = listOf("tray", "problems", "faq"),
        blocks = listOf(
            HelpBlock(
                heading = "The Linux tray icon",
                entries = listOf(
                    HelpEntry(
                        syntax = "--tray auto|on|off",
                        brief = "gui: the tray icon, for this run.",
                        detail = "auto looks for a StatusNotifierItem host on the session bus (KDE " +
                                "Plasma has one, on X11 and Wayland) and falls back to the GTK " +
                                "status icon on X11; on tries anyway. If the app crashes inside " +
                                "libgtk-3 when it starts, off avoids the only part that uses GTK " +
                                "('wfas config set ui.linuxTray off' keeps it off, WFAS_NO_TRAY=1 " +
                                "does the same). An icon that never shows on Wayland usually means a " +
                                "missing AppIndicator library: libappindicator-gtk3 on Fedora, " +
                                "libayatana-appindicator3-1 on Debian and Ubuntu."
                    )
                )
            ),
            HelpBlock(
                heading = "Audio engine",
                intro = "On Linux the native engine loads libpulse-simple.so.0 when it starts, so " +
                        "the package works on any distribution. Without it, 'wfas server " +
                        "--legacy-engine' captures through FFmpeg; installing pulseaudio-utils " +
                        "(Debian, Raspberry Pi OS) or pipewire-pulseaudio (Fedora, Arch) brings the " +
                        "native engine back."
            ),
            HelpBlock(
                heading = "WFAS v2 discovery",
                intro = "Some firewalls block multicast. If a v2 server is not found, give its " +
                        "address: 'wfas client <address> --v2'. 'wfas firewall allow' opens the ports."
            )
        ),
        seeAlso = listOf("network", "config")
    )

    /** The topic keys, in order, as the help names them. */
    const val TOPIC_KEYS_TEXT = "start, server, client, pairing, protocols, receive, network, " +
            "runtime, automation, config, v2, troubleshooting"

    val topics: List<HelpTopic> = listOf(
        START, SERVER, CLIENT, PAIRING, PROTOCOLS, RECEIVE, NETWORK, RUNTIME, AUTOMATION, CONFIG, V2, TROUBLESHOOTING
    )

    /** A topic by its key or one of its aliases (command names among them). */
    fun byKey(raw: String): HelpTopic? {
        val k = raw.lowercase().trim()
        if (k.isEmpty()) return null
        return topics.firstOrNull { it.key == k } ?: topics.firstOrNull { k in it.aliases }
    }

    fun allTokens(): Set<String> =
        topics.flatMap { t -> t.blocks.flatMap { b -> b.entries.flatMap { it.tokens } } }.toSet()
}
