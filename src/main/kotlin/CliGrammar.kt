/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

import java.awt.GraphicsEnvironment

/*
 * The command line grammar of wfas 2.0:
 *
 *   wfas [global options] <command> [arguments] [options]
 *
 * Every option belongs to the command it is written after, and each command
 * has its own table below. The same tables drive the parser, the "did you
 * mean" suggestions, the "belongs to another command" errors and the check
 * that the help documents exactly what the parser accepts, so none of them
 * can drift from the others.
 */

internal enum class Arity { NONE, ONE, OPTIONAL }

/** One option of one command. [accepts] decides whether an OPTIONAL value is taken. */
internal class Opt(
    val names: List<String>,
    val arity: Arity,
    val accepts: (String) -> Boolean = { true },
    val set: CliBuilder.(String?) -> Unit
)

private fun flag(vararg names: String, set: CliBuilder.() -> Unit) =
    Opt(names.toList(), Arity.NONE) { set() }

private fun value(vararg names: String, set: CliBuilder.(String) -> Unit) =
    Opt(names.toList(), Arity.ONE) { set(it ?: "") }

private fun optional(vararg names: String, accepts: (String) -> Boolean, set: CliBuilder.(String?) -> Unit) =
    Opt(names.toList(), Arity.OPTIONAL, accepts, set)

/** The tokens of the command line, read left to right. */
internal class Tokens(private val a: Array<String>) {
    private var i = 0
    fun has() = i < a.size
    fun peek(): String? = a.getOrNull(i)
    fun next(): String = a[i++]
    /** The value of an option: the next token, unless it is missing or is another option. */
    fun value(): String? {
        val v = a.getOrNull(i) ?: return null
        if (v.startsWith("--")) return null
        i++
        return v
    }
    /** The rest, without consuming it. */
    fun rest(): List<String> = a.drop(i)
}

internal fun isNegativeNumber(s: String) = s.length > 1 && s[0] == '-' && s.drop(1).all { it.isDigit() }

/** The state being built while the command line is read; [build] turns it into [CliArgs]. */
internal class CliBuilder {
    var command: String? = null
    var runMode = RunMode.CLI_SERVER
    var guiSubMode: String? = null
    var guiExplicit = false
    var port = 9090
    var micPort = 9092
    var multicast = false
    var rtp = false
    var rtpPort = 9094
    var http = false
    var httpPort = 8080
    var httpSafari = false
    var dlna = false
    var dlnaPort = 8081
    var dlnaFormat = "auto"
    var snapcast = false
    var snapcastPort = SnapcastDefaults.STREAM_PORT
    var snapcastControlPort = SnapcastDefaults.CONTROL_PORT
    var snapcastCodec = SnapcastCodecs.PCM
    var snapcastChunkMs = SnapcastDefaults.CHUNK_MS
    var snapcastBufferMs = SnapcastDefaults.BUFFER_MS
    var snapcastStreamName = SnapcastDefaults.STREAM_NAME
    var serverIp: String? = null
    var outputDevice: String? = null
    var mic = false
    var micInput: String? = null
    var micRouting = MicRoutingMode.OFF
    var volume: Float? = null
    var mute = false
    var muteRender: Boolean? = null
    var captureDevice: String? = null
    var persist: Boolean? = null
    var watch = false
    var json = false
    var quiet = false
    var reveal = false
    var configPath: String? = null
    var noConfig = false
    var sdp = false
    var sdpOut: String? = null
    var rtpCmd: RtpCommand? = null
    var rtpSpec: String? = null
    var sdpFile: String? = null
    var rtpAddress: String? = null
    var rtpCodec: String? = null
    var rtpRate: Int? = null
    var rtpChannels: Int? = null
    var rtpPayload: Int? = null
    var rtpName: String? = null
    var rtpPortExplicit = false
    var snapCmd: SnapCommand? = null
    var snapSpec: String? = null
    var snapHost: String? = null
    var snapPort: Int? = null
    var snapControlPortCli: Int? = null
    var snapClientName: String? = null
    var snapClientId: String? = null
    var snapNoAudio = false
    var controlCmd: ControlCommand? = null
    var controlPid: Long? = null
    var configCmd: ConfigCommand? = null
    var firewallCmd: FirewallCommand? = null
    var dlnaCmd: DlnaCommand? = null
    var pairCmd: PairCommand? = null
    var v3Cmd: V3Command? = null
    var v3Pin = false
    var v3Guest = false
    var v3OneWay = false
    var v3NoAsk = false
    var yes = false
    var legacyV2 = false
    var v3Codec: String? = null
    var v3OpusKbps: Int? = null
    var v3OpusFrame: Int? = null
    var v3Sync: Boolean? = null
    var statsSeconds: Int? = null
    var v3TimeoutSec: Int? = null
    var qr = false
    var noQr = false
    var qrPlain = false
    var qrInvert = false
    var qrShowKey = false
    var networkIface = "Auto"
    var ipFamily = NetAddr.Family.AUTO
    var usb: Boolean? = null
    var usbLatency: Int? = null
    var latency: Int? = null
    var usbIface: String? = null
    var trayMode: String? = null
    var wfasMode: String? = null
    var useNativeEngine = true
    var viz = false
    var vizTheme: String? = null
    var groove = 0f
    var monitor = false
    var printHelp = false
    var helpTopic: String? = null
    var printBareHint = false
    var printVersion = false
    var printProtocol = false
    var printDevices = false
    var printFred = false
    var printLicenses = false
    var debug = false
    var checkUpdate = false
    var authMode = "OFF"
    var authKey = ""
    var encrypt = false
    var askTimeoutSec = 60
    /** The options written on the command line, by their 2.0 name. */
    val explicit = LinkedHashSet<String>()

    fun int(raw: String, flag: String, min: Int, max: Int): Int {
        val n = raw.toIntOrNull() ?: CliErrors.usage("$flag needs a number, got '$raw'")
        if (n < min || n > max) CliErrors.usage("$flag must be between $min and $max, got $n")
        return n
    }

    fun build(): CliArgs = CliArgs(
        runMode = runMode,
        guiInitMode = if (runMode == RunMode.GUI) guiSubMode else null,
        guiExplicit = guiExplicit && runMode == RunMode.GUI,
        port = port,
        micPort = micPort,
        // With WFAS v2, RTP, HTTP, DLNA and Snapcast run in the multicast path
        // of the server (its unicast path serves a single peer), so they need
        // it, and the server says so when it starts. WFAS v3 does not: the
        // server takes the implied multicast back (runCliServer).
        multicast = multicast || rtp || http || dlna || snapcast,
        multicastImplied = !multicast && (rtp || http || dlna || snapcast),
        rtp = rtp,
        rtpPort = rtpPort,
        http = http,
        httpPort = httpPort,
        httpSafari = httpSafari,
        dlna = dlna,
        dlnaPort = dlnaPort,
        dlnaFormat = dlnaFormat,
        snapcast = snapcast,
        snapcastPort = snapcastPort,
        snapcastControlPort = snapcastControlPort,
        snapcastCodec = snapcastCodec,
        snapcastChunkMs = snapcastChunkMs,
        snapcastBufferMs = snapcastBufferMs,
        snapcastStreamName = snapcastStreamName,
        serverIp = serverIp,
        outputDevice = outputDevice,
        mic = mic,
        micInput = micInput,
        micRouting = micRouting,
        volume = volume,
        mute = mute,
        muteRender = muteRender,
        captureDevice = captureDevice,
        persist = persist,
        watch = watch,
        json = json,
        quiet = quiet,
        configPath = configPath,
        noConfig = noConfig,
        sdp = sdp,
        sdpOut = sdpOut,
        rtpCmd = rtpCmd,
        rtpSpec = rtpSpec,
        sdpFile = sdpFile,
        rtpAddress = rtpAddress,
        rtpCodec = rtpCodec,
        rtpRate = rtpRate,
        rtpChannels = rtpChannels,
        rtpPayload = rtpPayload,
        rtpName = rtpName,
        rtpPortExplicit = rtpPortExplicit,
        snapCmd = snapCmd,
        snapSpec = snapSpec,
        snapHost = snapHost,
        snapPort = snapPort,
        snapControlPortCli = snapControlPortCli,
        snapClientName = snapClientName,
        snapClientId = snapClientId,
        snapNoAudio = snapNoAudio,
        controlCmd = controlCmd,
        controlPid = controlPid,
        configCmd = configCmd,
        reveal = reveal,
        firewallCmd = firewallCmd,
        dlnaCmd = dlnaCmd,
        pairCmd = pairCmd,
        v3Cmd = v3Cmd,
        v3Pin = v3Pin,
        v3Guest = v3Guest,
        v3OneWay = v3OneWay,
        v3NoAsk = v3NoAsk,
        v3Yes = yes,
        legacyV2 = legacyV2,
        v3Codec = v3Codec,
        v3OpusKbps = v3OpusKbps,
        v3OpusFrame = v3OpusFrame,
        v3Sync = v3Sync,
        statsSeconds = statsSeconds,
        v3TimeoutSec = v3TimeoutSec,
        qr = qr,
        noQr = noQr,
        qrPlain = qrPlain,
        qrInvert = qrInvert,
        qrShowKey = qrShowKey,
        networkIface = networkIface,
        ipFamily = ipFamily,
        usb = usb,
        usbLatency = usbLatency,
        latency = latency,
        usbIface = usbIface,
        noTray = trayMode == LinuxTray.MODE_OFF,
        trayMode = trayMode,
        askTimeoutSec = askTimeoutSec,
        explicitFlags = explicit.toSet(),
        wfasMode = wfasMode,
        useNativeEngine = useNativeEngine,
        viz = viz,
        vizTheme = vizTheme,
        groove = groove,
        monitor = monitor,
        printHelp = printHelp,
        helpTopic = helpTopic,
        printBareHint = printBareHint,
        printVersion = printVersion,
        printProtocol = printProtocol,
        printDevices = printDevices,
        printFred = printFred,
        printLicenses = printLicenses,
        debug = debug,
        checkUpdate = checkUpdate,
        authMode = authMode,
        authKey = authKey,
        encrypt = encrypt,
    )
}

/** Usage errors: plain text for people, one JSON object when --json was asked. */
internal object CliErrors {
    @Volatile var json = false

    fun usage(msg: String, topic: String? = null): Nothing {
        val more = if (topic != null) "wfas help $topic" else "wfas help"
        if (json) {
            CliJson.line("status" to "error", "error" to "usage", "message" to msg, "exit" to ExitCode.USAGE_ERROR)
        } else {
            System.err.println("wfas: $msg")
            System.err.println("Run '$more' for usage.")
        }
        kotlin.system.exitProcess(ExitCode.USAGE_ERROR)
    }

    /** A command line that worked before 2.0.0: say what it is now, and where the list is. */
    fun changed(msg: String): Nothing {
        if (json) {
            CliJson.line("status" to "error", "error" to "changed_in_2", "message" to msg,
                "changelog" to CliGrammar.BREAKING_URL, "exit" to ExitCode.USAGE_ERROR)
        } else {
            System.err.println("wfas: $msg")
            System.err.println("This changed in 2.0.0: see \"Breaking changes\" in the CHANGELOG,")
            System.err.println("  ${CliGrammar.BREAKING_URL}")
        }
        kotlin.system.exitProcess(ExitCode.USAGE_ERROR)
    }
}

object CliGrammar {

    const val BREAKING_URL =
        "https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/blob/master/CHANGELOG.md#breaking-changes-in-200"

    /** The commands, in the order the help lists them. */
    val COMMANDS: List<String> = listOf(
        "server", "client", "gui", "monitor", "rtp", "snapcast", "dlna",
        "pair", "invite", "pairings", "find", "unpair", "name", "reset-keys", "protocol", "doctor",
        "v2", "devices", "control", "config", "firewall", "update", "licenses", "help"
    )

    // -- shared groups of options -----------------------------------------------------

    private fun portOpt(name: String, set: CliBuilder.(Int) -> Unit) =
        value(name) { set(int(it, name, 1024, 65535)) }

    private val NET = listOf(
        value("--interface") { networkIface = it },
        flag("-4", "--ipv4") { ipFamily = NetAddr.Family.V4 },
        flag("-6", "--ipv6") { ipFamily = NetAddr.Family.V6 },
    )

    private val USB = listOf(
        flag("--usb") { usb = true },
        flag("--no-usb") { usb = false },
        value("--usb-buffer") {
            usbLatency = int(it, "--usb-buffer", UsbLink.MIN_USB_LATENCY_MS, UsbLink.MAX_USB_LATENCY_MS)
            usb = usb ?: true
        },
        value("--usb-iface") { usbIface = it; usb = usb ?: true },
    )

    private val WIFI = value("--wifi") {
        wfasMode = when (it.lowercase()) {
            "on" -> WfasPolicy.MODE_ALWAYS
            "auto" -> WfasPolicy.MODE_OFF_ON_USB
            "off" -> WfasPolicy.MODE_OFF
            else -> CliErrors.usage("--wifi takes on, auto or off, got '$it'", "network")
        }
    }

    private fun isTheme(s: String): Boolean {
        val low = s.lowercase()
        if (low == "rainbow") return true
        val h = s.removePrefix("#")
        return (h.length == 3 || h.length == 6) && h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
    }

    private fun isGroove(s: String): Boolean =
        s.lowercase() in setOf("soft", "normal", "hard") || s.toFloatOrNull() != null

    private fun grooveOf(s: String?): Float = when (s?.lowercase()) {
        null, "normal" -> 1f
        "soft" -> 0.5f
        "hard" -> 1.5f
        else -> {
            val n = s.toFloatOrNull() ?: CliErrors.usage("--groove takes soft, normal, hard or 0-160, got '$s'", "runtime")
            if (n < 0f || n > 160f) CliErrors.usage("--groove takes soft, normal, hard or 0-160, got '$s'", "runtime")
            n / 100f
        }
    }

    private val VIZ = listOf(
        optional("--viz", accepts = { isTheme(it) }) { viz = true; vizTheme = it?.lowercase() },
        optional("--groove", accepts = { isGroove(it) }) { groove = grooveOf(it) },
    )

    private val VOLUME = value("--volume") {
        val pct = it.toFloatOrNull() ?: CliErrors.usage("--volume needs a number 0-100, got '$it'")
        if (pct < 0f || pct > 100f) CliErrors.usage("--volume must be between 0 and 100, got $it")
        volume = pct / 100f
    }

    private val OUTPUT = listOf(
        value("--output") { outputDevice = it },
        VOLUME,
        flag("--mute") { mute = true },
    )

    private val STATS = optional("--stats", accepts = { it.toIntOrNull() != null }) {
        val n = it?.toInt() ?: 5
        if (n !in 1..3600) CliErrors.usage("--stats takes 1 to 3600 seconds, got $n")
        statsSeconds = n
    }

    private val BUFFER = value("--buffer") { latency = int(it, "--buffer", 0, 5000) }

    private val QR_RENDER = listOf(
        flag("--no-qr") { noQr = true },
        flag("--plain") { qrPlain = true },
        flag("--invert") { qrInvert = true },
        flag("--show-key") { qrShowKey = true },
    )

    private val V2_KEY = listOf(
        value("--auth-key") { authKey = CliArgs.authKeyFromArg(it); if (authMode == "OFF") authMode = "KEY" },
        value("--auth-key-file") { authKey = CliArgs.authKeyFromFile(it); if (authMode == "OFF") authMode = "KEY" },
    )

    private val V2_SECURITY = V2_KEY + listOf(
        value("--auth-mode") {
            authMode = when (it.lowercase()) {
                "off" -> "OFF"; "ask" -> "ASK"; "key" -> "KEY"
                else -> CliErrors.usage("--auth-mode takes off, ask or key, got '$it'", "v2")
            }
        },
        value("--ask-timeout") { askTimeoutSec = int(it, "--ask-timeout", 0, 3600) },
        flag("--encrypt") { encrypt = true; if (authMode == "OFF") authMode = "KEY" },
        flag("--qr") { qr = true },
    ) + QR_RENDER

    private val SIDE_PROTOCOLS = listOf(
        flag("--rtp") { rtp = true },
        portOpt("--rtp-port") { rtpPort = it; rtpPortExplicit = true },
        flag("--http") { http = true },
        portOpt("--http-port") { httpPort = it },
        flag("--http-safari") { httpSafari = true; http = true },
        flag("--dlna") { dlna = true },
        portOpt("--dlna-port") { dlnaPort = it; dlna = true },
        value("--dlna-format") {
            val v = it.lowercase()
            if (v !in listOf("auto", "lpcm", "wav", "mp3", "adts"))
                CliErrors.usage("--dlna-format takes auto, lpcm, wav, mp3 or adts, got '$it'", "protocols")
            dlnaFormat = v; dlna = true
        },
        flag("--snapcast") { snapcast = true },
        portOpt("--snapcast-port") { snapcastPort = it; snapcast = true },
        portOpt("--snapcast-control-port") { snapcastControlPort = it; snapcast = true },
        value("--snapcast-codec") {
            val v = it.lowercase()
            if (v !in SnapcastCodecs.ALL)
                CliErrors.usage("--snapcast-codec takes ${SnapcastCodecs.ALL.joinToString(", ")}, got '$it'", "protocols")
            snapcastCodec = v; snapcast = true
        },
        value("--snapcast-chunk") {
            val n = int(it, "--snapcast-chunk", 10, 60)
            if (n !in SnapcastDefaults.CHUNK_CHOICES)
                CliErrors.usage("--snapcast-chunk takes ${SnapcastDefaults.CHUNK_CHOICES.joinToString(", ")}, got $n", "protocols")
            snapcastChunkMs = n; snapcast = true
        },
        value("--snapcast-buffer") {
            snapcastBufferMs = int(it, "--snapcast-buffer", SnapcastDefaults.MIN_BUFFER_MS, SnapcastDefaults.MAX_BUFFER_MS)
            snapcast = true
        },
        value("--snapcast-name") { snapcastStreamName = it; snapcast = true },
        flag("--sdp") { sdp = true },
        value("--sdp-out") { sdpOut = it },
    )

    private val V3_STREAM = listOf(
        value("--codec") {
            v3Codec = when (it.lowercase()) {
                "pcm" -> Wfas3Settings.CODEC_PCM
                "opus" -> Wfas3Settings.CODEC_OPUS
                else -> CliErrors.usage("--codec takes pcm or opus, got '$it'", "server")
            }
        },
        value("--opus-kbps") {
            v3OpusKbps = int(it, "--opus-kbps", Wfas3Settings.OPUS_KBPS_MIN, Wfas3Settings.OPUS_KBPS_MAX)
            v3Codec = v3Codec ?: Wfas3Settings.CODEC_OPUS
        },
        value("--opus-frame") {
            val n = int(it, "--opus-frame", 120, 960)
            if (n !in Wfas3Settings.OPUS_FRAMES)
                CliErrors.usage("--opus-frame takes ${Wfas3Settings.OPUS_FRAMES.joinToString(", ")}, got $n", "server")
            v3OpusFrame = n
            v3Codec = v3Codec ?: Wfas3Settings.CODEC_OPUS
        },
        flag("--sync") { v3Sync = true },
        flag("--no-sync") { v3Sync = false },
        value("--latency") { latency = int(it, "--latency", 20, 1000) },
    )

    // -- the options of each command --------------------------------------------------

    private val CAPTURE = value("--capture") {
        if (it.isBlank()) CliErrors.usage("--capture takes the name of an output, or auto ('wfas devices' lists them)", "server")
        captureDevice = it
    }

    internal val SERVER: List<Opt> = listOf(
        flag("--v2") { legacyV2 = true },
        portOpt("--port") { port = it },
        portOpt("--mic-port") { micPort = it },
        flag("--multicast") { multicast = true },
        flag("--persist") { persist = true },
        flag("--hear-local") { muteRender = false },
        CAPTURE,
        flag("--legacy-engine") { useNativeEngine = false },
        value("--mic-routing") {
            micRouting = when (it.lowercase()) {
                "mix" -> MicRoutingMode.MIX_INTO_STREAM
                "virtual" -> MicRoutingMode.VIRTUAL_MIC
                "off" -> MicRoutingMode.OFF
                else -> CliErrors.usage("--mic-routing takes mix, virtual or off, got '$it'", "server")
            }
        },
        value("--mic-input") { micInput = it },
        VOLUME,
        flag("--mute") { mute = true },
        STATS,
        WIFI,
    ) + NET + USB + VIZ + SIDE_PROTOCOLS + V3_STREAM + V2_SECURITY

    internal val CLIENT: List<Opt> = listOf(
        flag("--v2") { legacyV2 = true },
        portOpt("--port") { port = it },
        portOpt("--mic-port") { micPort = it },
        BUFFER,
        flag("--mic") { mic = true },
        value("--mic-input") { micInput = it },
        STATS,
        WIFI,
    ) + OUTPUT + NET + USB + VIZ + V2_KEY

    private val TRAY = value("--tray") {
        trayMode = when (it.lowercase()) {
            "auto" -> LinuxTray.MODE_AUTO
            "on" -> LinuxTray.MODE_ON
            "off" -> LinuxTray.MODE_OFF
            else -> CliErrors.usage("--tray takes auto, on or off, got '$it'", "troubleshooting")
        }
    }

    internal val GUI: List<Opt> = listOf(TRAY)

    internal val MONITOR: List<Opt> = listOf(
        CAPTURE,
        optional("--groove", accepts = { isGroove(it) }) { groove = grooveOf(it) },
    )

    private val RTP_STREAM = listOf(
        value("--sdp-file") { sdpFile = it },
        value("--address") { rtpAddress = it },
        portOpt("--port") { rtpPort = it; rtpPortExplicit = true },
        value("--codec") { rtpCodec = it },
        value("--rate") { rtpRate = int(it, "--rate", 8000, 192000) },
        value("--channels") { rtpChannels = int(it, "--channels", 1, 2) },
        value("--payload") { rtpPayload = int(it, "--payload", 0, 127) },
        value("--name") { rtpName = it },
    )

    internal val RTP_LISTEN: List<Opt> = RTP_STREAM + OUTPUT + BUFFER + NET + USB + VIZ
    internal val RTP_INSPECT: List<Opt> = RTP_STREAM
    internal val RTP_SDP: List<Opt> = RTP_STREAM + listOf(value("--sdp-out") { sdpOut = it })
    internal val RTP_SAVE: List<Opt> = RTP_STREAM
    internal val NONE: List<Opt> = emptyList()

    private val SNAP_SERVER = listOf(
        value("--host") { snapHost = it },
        value("--port") { snapPort = int(it, "--port", 1, 65535) },
        value("--control-port") { snapControlPortCli = int(it, "--control-port", 1, 65535) },
    )

    private val SNAP_ME = listOf(
        value("--name") { snapClientName = it },
        value("--id") { snapClientId = it },
        value("--offset") { latency = int(it, "--offset", -2000, 2000) },
    )

    private val WATCH = flag("--watch") { watch = true }

    internal val SNAP_LISTEN: List<Opt> = SNAP_SERVER + SNAP_ME + OUTPUT + NET + USB + VIZ
    internal val SNAP_MIXER: List<Opt> = SNAP_LISTEN + listOf(flag("--no-audio") { snapNoAudio = true })
    internal val SNAP_VIEW: List<Opt> = SNAP_SERVER + NET + listOf(WATCH)
    internal val SNAP_DISCOVER: List<Opt> = NET + listOf(WATCH)
    internal val SNAP_CONTROL: List<Opt> = SNAP_SERVER + NET

    internal val DLNA_NET: List<Opt> = NET

    internal val PAIR: List<Opt> = listOf(
        flag("--pin") { v3Pin = true },
        flag("--mic") { mic = true },
        flag("--guest") { v3Guest = true },
        flag("--one-way") { v3OneWay = true },
    )
    internal val INVITE: List<Opt> = listOf(
        flag("--pin") { v3Pin = true },
        flag("--no-ask") { v3NoAsk = true },
        flag("--mic") { mic = true },
    )
    internal val FIND: List<Opt> = listOf(value("--timeout") { v3TimeoutSec = int(it, "--timeout", 1, 30) })
    internal val YES: List<Opt> = listOf(flag("--yes") { yes = true })

    internal val V2_INVITE: List<Opt> = listOf(WATCH) + QR_RENDER
    internal val V2_ENCODE: List<Opt> = QR_RENDER
    internal val V2_DISCOVER: List<Opt> = NET + listOf(WATCH)

    internal val CONTROL: List<Opt> = listOf(value("--pid") {
        controlPid = it.toLongOrNull()?.takeIf { p -> p > 0 }
            ?: CliErrors.usage("--pid needs the process number of a running instance, got '$it'", "runtime")
    }) + V2_KEY
    internal val CONFIG_READ: List<Opt> = listOf(flag("--reveal") { reveal = true })

    /** Options valid anywhere. */
    private val GLOBAL_NAMES = setOf("--json", "--quiet", "--debug", "--config", "--no-config", "--help", "-h", "--version", "-V")

    /** Every table, by the command (and verb) it belongs to, for the help check and the errors. */
    internal val TABLES: Map<String, List<Opt>> by lazy {
        linkedMapOf(
            "server" to SERVER, "client" to CLIENT, "gui" to GUI, "monitor" to MONITOR,
            "rtp listen" to RTP_LISTEN, "rtp inspect" to RTP_INSPECT, "rtp sdp" to RTP_SDP, "rtp save" to RTP_SAVE,
            "snapcast listen" to SNAP_LISTEN, "snapcast mixer" to SNAP_MIXER, "snapcast status" to SNAP_VIEW,
            "snapcast discover" to SNAP_DISCOVER, "snapcast volume" to SNAP_CONTROL,
            "dlna discover" to DLNA_NET,
            "pair" to PAIR, "invite" to INVITE, "find" to FIND, "reset-keys" to YES, "protocol" to YES,
            "v2 invite" to V2_INVITE, "v2 encode" to V2_ENCODE, "v2 discover" to V2_DISCOVER, "v2 join" to CLIENT,
            "control" to CONTROL, "config list" to CONFIG_READ, "config reset" to YES,
        )
    }

    /** Every option the parser accepts, global ones included: what the help must document. */
    fun allOptionNames(): Set<String> =
        TABLES.values.flatten().flatMap { it.names }.toSet() + GLOBAL_NAMES

    // -- parsing ----------------------------------------------------------------------

    fun parse(args: Array<String>): CliArgs {
        CliErrors.json = args.any { it == "--json" }

        if (args.isEmpty()) {
            // From a terminal: say how to go on. Without a console (double
            // click, shortcut, service) open the window as always.
            if (System.console() != null) return CliArgs(printBareHint = true)
            return if (GraphicsEnvironment.isHeadless()) CliArgs(printBareHint = true)
            else CliArgs(runMode = RunMode.GUI)
        }

        val b = CliBuilder()
        val t = Tokens(args)

        // Options before the command: only the global ones, plus -V.
        while (t.has()) {
            val tok = t.peek() ?: break
            if (!tok.startsWith("-") || tok == "-") break
            t.next()
            if (global(b, tok, t, null)) continue
            when (tok) {
                "--cli-no-args" -> b.printBareHint = true
                "--fred", "--Fred" -> b.printFred = true
                else -> topLevelUnknown(tok, t)
            }
        }

        if (!t.has()) {
            if (b.printHelp || b.printVersion || b.printFred || b.printBareHint) return b.build()
            // Only global options, as a desktop shortcut may pass: open the window.
            if (System.console() == null && !GraphicsEnvironment.isHeadless()) {
                b.runMode = RunMode.GUI
                return b.build()
            }
            b.printBareHint = true
            return b.build()
        }

        val cmd = t.next()
        b.command = cmd
        when (cmd) {
            "server" -> server(b, t)
            "client" -> client(b, t)
            "gui" -> gui(b, t)
            "monitor" -> monitor(b, t)
            "rtp" -> rtp(b, t)
            "snapcast" -> snapcast(b, t)
            "dlna" -> dlna(b, t)
            "pair" -> pair(b, t)
            "invite" -> { b.v3Cmd = V3Command.Invite; options(b, t, "invite", INVITE, noPositional("invite")) }
            "pairings" -> { b.v3Cmd = V3Command.Status; options(b, t, "pairings", NONE, noPositional("pairings")) }
            "find" -> { b.v3Cmd = V3Command.Find; options(b, t, "find", FIND, noPositional("find")) }
            "unpair" -> {
                var target: String? = null
                options(b, t, "unpair", NONE) { if (target == null) target = it else extra("unpair", it) }
                b.v3Cmd = V3Command.Remove(target ?: CliErrors.usage(
                    "'unpair' needs a pairing: its number in 'wfas pairings', or its name", "pairing"))
            }
            "name" -> {
                var n: String? = null
                options(b, t, "name", NONE) { if (n == null) n = it else extra("name", it) }
                b.v3Cmd = V3Command.Name(n)
            }
            "reset-keys" -> { b.v3Cmd = V3Command.Reset; options(b, t, "reset-keys", YES, noPositional("reset-keys")) }
            "protocol" -> protocol(b, t)
            "doctor" -> { b.v3Cmd = V3Command.Doctor; options(b, t, "doctor", NONE, noPositional("doctor")) }
            "v2" -> v2(b, t)
            "devices" -> { b.printDevices = true; options(b, t, "devices", NONE, noPositional("devices")) }
            "control" -> control(b, t)
            "config" -> config(b, t)
            "firewall" -> firewall(b, t)
            "update" -> { b.checkUpdate = true; options(b, t, "update", NONE, noPositional("update")) }
            "licenses" -> { b.printLicenses = true; options(b, t, "licenses", NONE, noPositional("licenses")) }
            "help" -> {
                b.printHelp = true
                options(b, t, "help", NONE) { if (b.helpTopic == null) b.helpTopic = it else extra("help", it) }
            }
            else -> CliMigration.unknownCommand(cmd, t.rest())
        }
        validate(b)
        return b.build()
    }

    /** The options valid anywhere. Returns false when [tok] is not one of them. */
    private fun global(b: CliBuilder, tok: String, t: Tokens, scope: String?): Boolean {
        when (tok) {
            "--json" -> b.json = true
            "--quiet" -> b.quiet = true
            "--debug" -> b.debug = true
            "--config" -> b.configPath = t.value() ?: CliErrors.usage("--config needs a file path", "config")
            "--no-config" -> b.noConfig = true
            "--help", "-h" -> {
                b.printHelp = true
                if (scope != null) b.helpTopic = helpTopicOf(scope)
                else t.peek()?.takeIf { !it.startsWith("-") }?.let { b.helpTopic = t.next() }
            }
            "--version", "-V" -> b.printVersion = true
            else -> return false
        }
        return true
    }

    private fun topLevelUnknown(tok: String, t: Tokens): Nothing {
        CliMigration.oldTopLevelOption(tok, t.rest())
        CliMigration.optionElsewhere(tok, null)
        CliErrors.usage("unknown option '$tok'. Options go after the command, as in 'wfas server --port 9090'.")
    }

    /** Reads options and positional arguments of one command until the end of the line. */
    private fun options(b: CliBuilder, t: Tokens, scope: String, opts: List<Opt>, positional: (String) -> Unit) {
        while (t.has()) {
            val tok = t.next()
            // An option of the command wins over a negative number: '-4' is
            // --ipv4. Where a negative number is a value (snapcast offset),
            // that command leaves -4 and -6 out of its table.
            val known = opts.firstOrNull { tok in it.names }
            if (tok.startsWith("-") && tok != "-" && (known != null || !isNegativeNumber(tok))) {
                if (known == null && global(b, tok, t, scope)) continue
                val o = known ?: CliMigration.unknownOption(tok, scope, opts)
                b.explicit += o.names.last()
                when (o.arity) {
                    Arity.NONE -> o.set(b, null)
                    Arity.ONE -> {
                        val v = t.value() ?: CliErrors.usage("$tok needs a value", helpTopicOf(scope))
                        o.set(b, v)
                    }
                    Arity.OPTIONAL -> {
                        val n = t.peek()
                        if (n != null && !n.startsWith("-") && o.accepts(n)) { t.next(); o.set(b, n) } else o.set(b, null)
                    }
                }
            } else positional(tok)
        }
    }

    private fun noPositional(scope: String): (String) -> Unit = { extra(scope, it) }

    private fun extra(scope: String, tok: String): Nothing {
        CliMigration.oldPositional(scope, tok)
        CliErrors.usage("'wfas $scope' does not take '$tok'.", helpTopicOf(scope))
    }

    /** The help topic that explains a command. */
    fun helpTopicOf(scope: String): String = when (scope.substringBefore(' ')) {
        "server" -> "server"
        "client" -> "client"
        "gui", "monitor", "control", "devices", "update", "licenses", "help" -> "runtime"
        "rtp", "snapcast" -> "receive"
        "dlna" -> "protocols"
        "pair", "invite", "pairings", "find", "unpair", "name", "reset-keys", "protocol", "doctor" -> "pairing"
        "v2" -> "v2"
        "config", "firewall" -> "config"
        else -> scope
    }

    // -- the commands -----------------------------------------------------------------

    private fun server(b: CliBuilder, t: Tokens) {
        b.runMode = RunMode.CLI_SERVER
        options(b, t, "server", SERVER, noPositional("server"))
    }

    private fun client(b: CliBuilder, t: Tokens) {
        b.runMode = RunMode.CLI_CLIENT
        options(b, t, "client", CLIENT) {
            if (b.serverIp == null) b.serverIp = it else extra("client", it)
        }
    }

    private fun gui(b: CliBuilder, t: Tokens) {
        b.runMode = RunMode.GUI
        b.guiExplicit = true
        val mode = t.peek()?.takeIf { !it.startsWith("-") }
        when (mode) {
            null -> options(b, t, "gui", GUI, noPositional("gui"))
            "server" -> {
                t.next(); b.guiSubMode = "server"
                options(b, t, "gui server", GUI + SERVER.filterNot { it.names.contains("--v2") }, noPositional("gui server"))
            }
            "client" -> {
                t.next(); b.guiSubMode = "client"
                options(b, t, "gui client", GUI + CLIENT.filterNot { it.names.contains("--v2") }) {
                    if (b.serverIp == null) b.serverIp = it else extra("gui client", it)
                }
            }
            else -> CliErrors.usage("'wfas gui' takes server or client, got '$mode'", "runtime")
        }
    }

    private fun monitor(b: CliBuilder, t: Tokens) {
        b.runMode = RunMode.CLI_MONITOR
        b.monitor = true
        b.viz = true
        options(b, t, "monitor", MONITOR) {
            if (b.vizTheme == null && isTheme(it)) b.vizTheme = it.lowercase()
            else CliErrors.usage("'wfas monitor' takes a theme: a hex color such as #1e88e5, or rainbow. Got '$it'", "runtime")
        }
    }

    private fun rtp(b: CliBuilder, t: Tokens) {
        val verb = t.peek()?.takeIf { !it.startsWith("-") }
            ?: CliErrors.usage("'wfas rtp' needs a command: listen, inspect, sdp, sources, save, forget", "receive")
        t.next()
        when (verb) {
            "listen" -> {
                b.rtpCmd = RtpCommand.Listen; b.runMode = RunMode.CLI_RTP
                options(b, t, "rtp listen", RTP_LISTEN) { source(b, "rtp listen", it) }
            }
            "inspect" -> {
                b.rtpCmd = RtpCommand.Inspect
                options(b, t, "rtp inspect", RTP_INSPECT) { source(b, "rtp inspect", it) }
            }
            "sdp" -> {
                b.rtpCmd = RtpCommand.Sdp
                options(b, t, "rtp sdp", RTP_SDP) { source(b, "rtp sdp", it) }
            }
            "sources" -> { b.rtpCmd = RtpCommand.Sources; options(b, t, "rtp sources", NONE, noPositional("rtp sources")) }
            "save" -> {
                var name: String? = null
                options(b, t, "rtp save", RTP_SAVE) { if (name == null) name = it else extra("rtp save", it) }
                b.rtpCmd = RtpCommand.Save(name)
            }
            "forget" -> {
                var target: String? = null
                options(b, t, "rtp forget", NONE) { if (target == null) target = it else extra("rtp forget", it) }
                b.rtpCmd = RtpCommand.Forget(target ?: CliErrors.usage("'rtp forget' needs a name, a number or all", "receive"))
            }
            else -> CliMigration.oldVerb("rtp", verb, t.rest())
        }
    }

    private fun source(b: CliBuilder, scope: String, tok: String) {
        if (b.rtpSpec == null) b.rtpSpec = tok else extra(scope, tok)
    }

    private fun snapcast(b: CliBuilder, t: Tokens) {
        val verb = t.peek()?.takeIf { !it.startsWith("-") }
            ?: CliErrors.usage(
                "'wfas snapcast' needs a command: listen, mixer, discover, status, clients, groups, streams, " +
                    "volume, mute, unmute, offset, rename, move, split, group-mute, group-unmute, " +
                    "group-rename, group-stream, servers, save, forget", "receive")
        t.next()
        val args = ArrayList<String>()
        fun collect(scope: String, opts: List<Opt>, max: Int) =
            options(b, t, scope, opts) { if (args.size < max) args += it else extra(scope, it) }
        fun need(n: Int, what: String): String =
            args.getOrNull(n) ?: CliErrors.usage("'snapcast $verb' needs $what", "receive")
        fun clientArg() = need(0, "a client: its name, its id or its number in 'wfas snapcast clients'")
        fun groupArg() = need(0, "a group: its name, its id or its number in 'wfas snapcast groups'")
        when (verb) {
            "listen" -> { collect("snapcast listen", SNAP_LISTEN, 1); b.snapCmd = SnapCommand.Listen; b.runMode = RunMode.CLI_SNAPCAST }
            "mixer" -> { collect("snapcast mixer", SNAP_MIXER, 1); b.snapCmd = SnapCommand.Mixer; b.runMode = RunMode.CLI_SNAPCAST }
            "discover" -> { collect("snapcast discover", SNAP_DISCOVER, 0); b.snapCmd = SnapCommand.Discover }
            "status" -> { collect("snapcast status", SNAP_VIEW, 1); b.snapCmd = SnapCommand.Status }
            "clients" -> { collect("snapcast clients", SNAP_VIEW, 1); b.snapCmd = SnapCommand.Clients }
            "groups" -> { collect("snapcast groups", SNAP_VIEW, 1); b.snapCmd = SnapCommand.Groups }
            "streams" -> { collect("snapcast streams", SNAP_VIEW, 1); b.snapCmd = SnapCommand.Streams }
            "servers" -> { collect("snapcast servers", NONE, 0); b.snapCmd = SnapCommand.Servers }
            "save" -> { collect("snapcast save", SNAP_SERVER, 1); b.snapCmd = SnapCommand.Save(args.getOrNull(0)) }
            "forget" -> { collect("snapcast forget", NONE, 1); b.snapCmd = SnapCommand.Forget(need(0, "a name, a number or all")) }
            "volume" -> {
                collect("snapcast volume", SNAP_CONTROL, 2)
                val c = clientArg()
                val raw = need(1, "a percentage between 0 and 100")
                val n = raw.toIntOrNull() ?: CliErrors.usage("'snapcast volume' needs a number 0-100, got '$raw'", "receive")
                if (n !in 0..100) CliErrors.usage("'snapcast volume' must be between 0 and 100, got $n", "receive")
                b.snapCmd = SnapCommand.Volume(c, n)
            }
            "mute" -> { collect("snapcast mute", SNAP_CONTROL, 1); b.snapCmd = SnapCommand.Mute(clientArg(), true) }
            "unmute" -> { collect("snapcast unmute", SNAP_CONTROL, 1); b.snapCmd = SnapCommand.Mute(clientArg(), false) }
            "offset" -> {
                // -50 is an offset here, so -4 and -6 are too: only --ipv4 and --ipv6.
                val noShort = SNAP_CONTROL.map { o ->
                    if (o.names.any { it == "-4" || it == "-6" }) Opt(o.names.filter { it.startsWith("--") }, o.arity, o.accepts, o.set) else o
                }
                collect("snapcast offset", noShort, 2)
                val c = clientArg()
                val raw = need(1, "a value in milliseconds, -2000 to 2000")
                val n = raw.toIntOrNull() ?: CliErrors.usage("'snapcast offset' needs a number, got '$raw'", "receive")
                if (n !in -2000..2000) CliErrors.usage("'snapcast offset' must be between -2000 and 2000, got $n", "receive")
                b.snapCmd = SnapCommand.Latency(c, n)
            }
            "rename" -> { collect("snapcast rename", SNAP_CONTROL, 2); b.snapCmd = SnapCommand.Rename(clientArg(), need(1, "a new name")) }
            "move" -> { collect("snapcast move", SNAP_CONTROL, 2); b.snapCmd = SnapCommand.Move(clientArg(), need(1, "the target group")) }
            "split" -> { collect("snapcast split", SNAP_CONTROL, 1); b.snapCmd = SnapCommand.Split(clientArg()) }
            "group-mute", "group-unmute" -> {
                // 'group-mute <g> on|off' was the 1.x form.
                val next = t.rest().filterNot { it.startsWith("-") }
                if (verb == "group-mute" && next.getOrNull(1)?.lowercase() in setOf("on", "off")) {
                    CliErrors.changed(
                        "'snapcast group-mute ${next[0]} ${next[1]}' is now " +
                            (if (next[1].lowercase() == "on") "'wfas snapcast group-mute ${next[0]}'"
                             else "'wfas snapcast group-unmute ${next[0]}'") + "."
                    )
                }
                collect("snapcast $verb", SNAP_CONTROL, 1)
                b.snapCmd = SnapCommand.GroupMute(groupArg(), verb == "group-mute")
            }
            "group-rename" -> { collect("snapcast group-rename", SNAP_CONTROL, 2); b.snapCmd = SnapCommand.GroupRename(groupArg(), need(1, "a new name")) }
            "group-stream" -> {
                collect("snapcast group-stream", SNAP_CONTROL, 2)
                b.snapCmd = SnapCommand.GroupStream(groupArg(), need(1, "a stream id from 'wfas snapcast streams'"))
            }
            else -> CliMigration.oldVerb("snapcast", verb, t.rest())
        }
        if (b.snapCmd is SnapCommand.Listen || b.snapCmd is SnapCommand.Mixer ||
            b.snapCmd is SnapCommand.Status || b.snapCmd is SnapCommand.Clients ||
            b.snapCmd is SnapCommand.Groups || b.snapCmd is SnapCommand.Streams
        ) b.snapSpec = args.getOrNull(0)
    }

    private fun dlna(b: CliBuilder, t: Tokens) {
        val verb = t.peek()?.takeIf { !it.startsWith("-") }
            ?: CliErrors.usage("'wfas dlna' needs a command: discover, list, add, remove", "protocols")
        t.next()
        var target: String? = null
        when (verb) {
            "discover" -> { options(b, t, "dlna discover", DLNA_NET, noPositional("dlna discover")); b.dlnaCmd = DlnaCommand.Discover }
            "list" -> { options(b, t, "dlna list", NONE, noPositional("dlna list")); b.dlnaCmd = DlnaCommand.List }
            "add" -> {
                options(b, t, "dlna add", DLNA_NET) { if (target == null) target = it else extra("dlna add", it) }
                b.dlnaCmd = DlnaCommand.Add(target ?: CliErrors.usage(
                    "'dlna add' needs a renderer: its number in 'wfas dlna discover', its name or its UDN", "protocols"))
            }
            "remove" -> {
                options(b, t, "dlna remove", NONE) { if (target == null) target = it else extra("dlna remove", it) }
                b.dlnaCmd = DlnaCommand.Remove(target ?: CliErrors.usage(
                    "'dlna remove' needs a renderer: its number in 'wfas dlna list', its name, its UDN, or all", "protocols"))
            }
            else -> CliMigration.unknownVerb("dlna", verb, listOf("discover", "list", "add", "remove"))
        }
    }

    private fun pair(b: CliBuilder, t: Tokens) {
        var code: String? = null
        val first = t.peek()
        // 'wfas pair invite', 'wfas pair connect <link>', ...: the WFAS v2 commands of 1.x.
        if (first != null && !first.startsWith("-")) CliMigration.oldPairVerb(first, t.rest().drop(1))
        options(b, t, "pair", PAIR) {
            if (PendingDeepLink.looksLikePairing(it)) CliErrors.usage(
                "that is a WFAS v2 invite link, not a WFAS v3 code. Join it with: wfas v2 join '$it'", "v2")
            if (code == null) code = it else extra("pair", it)
        }
        b.v3Cmd = V3Command.Pair(code)
    }

    private fun protocol(b: CliBuilder, t: Tokens) {
        var p: String? = null
        options(b, t, "protocol", YES) { if (p == null) p = it else extra("protocol", it) }
        b.v3Cmd = when (p?.lowercase()) {
            null -> V3Command.Status
            "v3" -> V3Command.Use(Wfas3Settings.PROTOCOL_V3)
            "v2" -> V3Command.Use(Wfas3Settings.PROTOCOL_V2)
            else -> CliErrors.usage("'wfas protocol' takes v3 or v2, got '$p'", "pairing")
        }
    }

    private fun v2(b: CliBuilder, t: Tokens) {
        val verb = t.peek()?.takeIf { !it.startsWith("-") }
            ?: CliErrors.usage(
                "'wfas v2' needs a command: invite, regenerate, join, inspect, encode, status, off, " +
                    "register, unregister, discover, reference", "v2")
        t.next()
        fun one(scope: String, opts: List<Opt>, what: String): String {
            var v: String? = null
            options(b, t, scope, opts) { if (v == null) v = it else extra(scope, it) }
            return v ?: CliErrors.usage("'$scope' needs $what", "v2")
        }
        when (verb) {
            "invite" -> { options(b, t, "v2 invite", V2_INVITE, noPositional("v2 invite")); b.pairCmd = PairCommand.Invite(false) }
            "regenerate" -> { options(b, t, "v2 regenerate", V2_INVITE, noPositional("v2 regenerate")); b.pairCmd = PairCommand.Invite(true) }
            "join" -> {
                b.runMode = RunMode.CLI_CLIENT
                val link = one("v2 join", CLIENT.filterNot { it.names.contains("--v2") }, "an invite link")
                b.pairCmd = PairCommand.Connect(link)
            }
            "inspect" -> b.pairCmd = PairCommand.Inspect(one("v2 inspect", NONE, "an invite link"))
            "encode" -> b.pairCmd = PairCommand.Encode(one("v2 encode", V2_ENCODE, "the text to draw"))
            "status" -> { options(b, t, "v2 status", NONE, noPositional("v2 status")); b.pairCmd = PairCommand.Show }
            "off" -> { options(b, t, "v2 off", NONE, noPositional("v2 off")); b.pairCmd = PairCommand.Off }
            "register" -> { options(b, t, "v2 register", NONE, noPositional("v2 register")); b.pairCmd = PairCommand.Register }
            "unregister" -> { options(b, t, "v2 unregister", NONE, noPositional("v2 unregister")); b.pairCmd = PairCommand.Unregister }
            "discover" -> { b.runMode = RunMode.CLI_DISCOVER; options(b, t, "v2 discover", V2_DISCOVER, noPositional("v2 discover")) }
            "reference" -> { b.printProtocol = true; options(b, t, "v2 reference", NONE, noPositional("v2 reference")) }
            else -> CliMigration.oldVerb("v2", verb, t.rest())
        }
    }

    private fun control(b: CliBuilder, t: Tokens) {
        b.runMode = RunMode.CLI_CONTROL
        val words = ArrayList<String>()
        options(b, t, "control", CONTROL) { words += it }
        val verb = words.getOrNull(0)
            ?: CliErrors.usage("'wfas control' needs a command: volume <0-100>, mute, unmute, stop, status, list", "runtime")
        fun noMore(n: Int) { if (words.size > n) extra("control $verb", words[n]) }
        b.controlCmd = when (verb) {
            "volume" -> {
                val raw = words.getOrNull(1) ?: CliErrors.usage("'control volume' needs a value between 0 and 100", "runtime")
                noMore(2)
                val pct = raw.toFloatOrNull() ?: CliErrors.usage("'control volume' needs a number, got '$raw'", "runtime")
                if (pct < 0f || pct > 100f) CliErrors.usage("'control volume' must be between 0 and 100, got $raw", "runtime")
                ControlCommand.Volume(pct / 100f)
            }
            "mute" -> { noMore(1); ControlCommand.Mute }
            "unmute" -> { noMore(1); ControlCommand.Unmute }
            "stop" -> { noMore(1); ControlCommand.Stop }
            "status" -> { noMore(1); ControlCommand.Status }
            "list" -> { noMore(1); ControlCommand.List }
            else -> CliMigration.unknownVerb("control", verb, listOf("volume", "mute", "unmute", "stop", "status", "list"))
        }
    }

    private fun config(b: CliBuilder, t: Tokens) {
        val verb = t.peek()?.takeIf { !it.startsWith("-") }
            ?: CliErrors.usage("'wfas config' needs a command: list, get, set, path, edit, reset, export, import", "config")
        t.next()
        val words = ArrayList<String>()
        fun collect(scope: String, opts: List<Opt>, max: Int) =
            options(b, t, scope, opts) { if (words.size < max) words += it else extra(scope, it) }
        b.configCmd = when (verb) {
            "list" -> { collect("config list", CONFIG_READ, 0); ConfigCommand.List }
            "get" -> {
                collect("config get", CONFIG_READ, 1)
                ConfigCommand.Get(words.getOrNull(0) ?: CliErrors.usage("'config get' needs a key, as 'wfas config list' shows them", "config"))
            }
            "set" -> {
                collect("config set", NONE, 2)
                val key = words.getOrNull(0) ?: CliErrors.usage("'config set' needs a key and a value", "config")
                ConfigCommand.Set(key, words.getOrNull(1) ?: CliErrors.usage("'config set $key' needs a value", "config"))
            }
            "path" -> { collect("config path", NONE, 0); ConfigCommand.Path }
            "edit" -> { collect("config edit", NONE, 0); ConfigCommand.Edit }
            "reset" -> { collect("config reset", YES, 0); ConfigCommand.Reset }
            "export" -> { collect("config export", CONFIG_READ, 1); ConfigCommand.Export(words.getOrNull(0)) }
            "import" -> {
                collect("config import", NONE, 1)
                ConfigCommand.Import(words.getOrNull(0) ?: CliErrors.usage("'config import' needs a file", "config"))
            }
            else -> CliMigration.oldVerb("config", verb, t.rest())
        }
    }

    private fun firewall(b: CliBuilder, t: Tokens) {
        val verb = t.peek()?.takeIf { !it.startsWith("-") }
            ?: CliErrors.usage("'wfas firewall' needs a command: allow [ports], status", "config")
        t.next()
        val words = ArrayList<String>()
        when (verb) {
            "status" -> { options(b, t, "firewall status", NONE, noPositional("firewall status")); b.firewallCmd = FirewallCommand.Status }
            "allow" -> {
                options(b, t, "firewall allow", NONE) { if (words.isEmpty()) words += it else extra("firewall allow", it) }
                val ports = words.getOrNull(0)?.let { raw ->
                    raw.split(',').map { p ->
                        p.trim().toIntOrNull()?.takeIf { it in 1..65535 }
                            ?: CliErrors.usage("'firewall allow' takes ports separated by commas, as 9090,9091; got '$raw'", "config")
                    }
                } ?: emptyList()
                b.firewallCmd = FirewallCommand.Allow(ports)
            }
            else -> CliMigration.oldVerb("firewall", verb, t.rest())
        }
    }

    // -- what a single option cannot check --------------------------------------------

    private fun validate(b: CliBuilder) {
        if (b.noConfig && b.configPath != null) CliErrors.usage(
            "--config names a settings file and --no-config ignores it: use one of the two.", "config")
        if (b.noConfig && b.configCmd != null) CliErrors.usage(
            "--no-config makes a run ignore the settings; 'wfas config' is how they are read and changed.", "config")
        if (b.groove > 0f && !b.viz) CliErrors.usage("--groove draws the spectrum differently, so it needs --viz.", "runtime")
        if (b.encrypt && b.authMode != SecurityMode.KEY.name) CliErrors.usage(
            "--encrypt needs a key: it goes with --auth-mode key, not '${b.authMode.lowercase()}'.", "v2")
        if (b.qr) {
            b.authMode = SecurityMode.KEY.name
            b.encrypt = true
        }
        if (b.snapNoAudio && b.viz) CliErrors.usage(
            "--no-audio plays nothing, so there is no spectrum for --viz to draw.", "receive")
    }
}

/*
 * What the command line of 1.x said, and what it says now. A word or an option
 * that worked before 2.0.0 and is not accepted any more gets the exact
 * replacement; a word that never existed gets a "did you mean" among the
 * options of the command it was written after, or nothing when no candidate
 * is close: a wrong hint is worse than none.
 */
internal object CliMigration {

    /** 1.x options that left the top level, with what replaces them. */
    internal fun topLevelReplacement(tok: String, rest: List<String>): String? = when (tok) {
        "--server", "--cli" -> "'$tok' is now the command 'wfas server'."
        "--client" -> "'--client' is now the command 'wfas client'."
        "--connect" -> "'--connect <server>' is now 'wfas client <server>'" +
            (rest.firstOrNull()?.takeIf { !it.startsWith("-") }?.let { ": wfas client $it" } ?: "") + "."
        "--gui" -> "'--gui' is now the command 'wfas gui' ('wfas gui server' or 'wfas gui client' to start right away)."
        "--mode" -> when (rest.firstOrNull()?.lowercase()) {
            "server" -> "'--mode server' is now 'wfas server'."
            "client" -> "'--mode client' is now 'wfas client'."
            "discover" -> "'--mode discover' is now 'wfas v2 discover' (it finds WFAS v2 servers; 'wfas find' asks the WFAS v3 ones)."
            "rtp" -> "'--mode rtp' is now 'wfas rtp listen'."
            "snapcast", "snap" -> "'--mode snapcast' is now 'wfas snapcast listen'."
            else -> "'--mode' is gone: the mode is the command, as in 'wfas server', 'wfas client', 'wfas v2 discover'."
        }
        "--monitor", "--listen" -> "'$tok' is now the command 'wfas monitor'."
        "--viz" -> "'--viz' goes after a command now: 'wfas server --viz', 'wfas client --viz', or 'wfas monitor' for the system audio alone."
        "--check-update", "--check-updates" -> "'$tok' is now the command 'wfas update'."
        "--auto-check-update", "--auto-check-updates" ->
            "'$tok' is gone: use 'wfas config set app.autoUpdateCheckEnabled on' (or off)."
        "-v" -> "'-v' is now '-V' (or --version)."
        "--protocol" -> "'--protocol' is now 'wfas v2 reference' (the WFAS v3 specification is linked from 'wfas help pairing')."
        "--licenses", "--license", "--credits" -> "'$tok' is now the command 'wfas licenses'."
        "--from-config" -> "'--from-config' is gone: every run now uses the saved settings. '--no-config' ignores them."
        else -> null
    }

    /** 1.x options that still exist in some command under a new name, by command. */
    internal fun scopedReplacement(tok: String, scope: String): String? {
        val cmd = scope.substringBefore(' ')
        val inRtp = cmd == "rtp"
        val inSnap = cmd == "snapcast"
        return when (tok) {
            "--legacy-v2" -> "'--legacy-v2' is now '--v2'."
            "--no-mute-render" -> "'--no-mute-render' is now '--hear-local'."
            "--wfas-mode" -> "'--wfas-mode' is now '--wifi': always -> on, not-on-usb -> auto, off -> off."
            "--usb-latency" -> "'--usb-latency' is now '--usb-buffer'."
            "--ip4" -> "'--ip4' is now '-4' (or --ipv4)."
            "--ip6" -> "'--ip6' is now '-6' (or --ipv6)."
            "--no-tray" -> "'--no-tray' is now '--tray off'."
            "--no-native-engine" -> "'--no-native-engine' is now '--legacy-engine'."
            "--latency" -> when {
                cmd == "client" || cmd == "gui" && scope.endsWith("client") -> "'--latency' of a client is now '--buffer'."
                inRtp -> "'--latency' of 'wfas rtp' is now '--buffer'."
                inSnap -> "'--latency' of 'wfas snapcast' is now '--offset'."
                else -> null
            }
            "--mic" -> if (cmd == "server" || scope == "gui server")
                "a server accepts the microphone of its clients with '--mic-routing mix' (or virtual); '--mic' is the client side now." else null
            "--rtp-address" -> if (inRtp) "inside 'wfas rtp' it is '--address'." else null
            "--rtp-codec" -> if (inRtp) "inside 'wfas rtp' it is '--codec'." else null
            "--rtp-rate" -> if (inRtp) "inside 'wfas rtp' it is '--rate'." else null
            "--rtp-channels" -> if (inRtp) "inside 'wfas rtp' it is '--channels'." else null
            "--rtp-payload" -> if (inRtp) "inside 'wfas rtp' it is '--payload'." else null
            "--rtp-name" -> if (inRtp) "inside 'wfas rtp' it is '--name'." else null
            "--rtp-port" -> if (inRtp) "inside 'wfas rtp' it is '--port'." else null
            "--snap-host" -> if (inSnap) "inside 'wfas snapcast' it is '--host'." else null
            "--snap-port" -> if (inSnap) "inside 'wfas snapcast' it is '--port'." else null
            "--snap-control-port" -> if (inSnap) "inside 'wfas snapcast' it is '--control-port'." else null
            "--snap-name" -> if (inSnap) "inside 'wfas snapcast' it is '--name'." else null
            "--snap-id" -> if (inSnap) "inside 'wfas snapcast' it is '--id'." else null
            else -> null
        }?.let { if (it.startsWith("inside") || it.startsWith("a server")) "'$tok' changed: $it" else it }
    }

    /** Old long names to suggest by their new name when a prefix of them is typed. */
    private val RENAMED: Map<String, String> = mapOf(
        "--legacy-v2" to "--v2", "--no-mute-render" to "--hear-local", "--wfas-mode" to "--wifi",
        "--usb-latency" to "--usb-buffer", "--no-native-engine" to "--legacy-engine",
    )

    fun oldTopLevelOption(tok: String, rest: List<String>) {
        topLevelReplacement(tok, rest)?.let { CliErrors.changed(it) }
        scopedReplacement(tok, "")?.let { CliErrors.changed("$it Options go after the command now, as in 'wfas server $tok'.") }
    }

    /** Where [tok] is accepted, when not in the command it was written after. */
    fun optionElsewhere(tok: String, scope: String?) {
        val owners = CliGrammar.TABLES.filter { (_, opts) -> opts.any { tok in it.names } }.keys
            .map { it.substringBefore(' ') }.distinct()
            .filterNot { scope != null && it == scope.substringBefore(' ') }
        if (owners.isEmpty()) return
        val where = owners.joinToString(", ") { "'wfas $it'" }
        if (scope == null) CliErrors.usage("'$tok' belongs to $where: write it after the command.", CliGrammar.helpTopicOf(owners[0]))
        CliErrors.usage("'$tok' does not apply to 'wfas $scope'; it belongs to $where.", CliGrammar.helpTopicOf(scope))
    }

    fun unknownOption(tok: String, scope: String, opts: List<Opt>): Nothing {
        scopedReplacement(tok, scope)?.let { CliErrors.changed(it) }
        topLevelReplacement(tok, emptyList())?.let { CliErrors.changed(it) }
        val names = opts.flatMap { it.names }
        suggestion(tok, names)?.let { CliErrors.usage("unknown option '$tok' for 'wfas $scope'. $it", CliGrammar.helpTopicOf(scope)) }
        optionElsewhere(tok, scope)
        CliErrors.usage("unknown option '$tok' for 'wfas $scope'.", CliGrammar.helpTopicOf(scope))
    }

    /**
     * A suggestion, or null when nothing is close enough. A prefix of at least
     * three letters names every option it starts (and the new name of an old
     * one it starts); otherwise a single option at edit distance 1 or 2 is
     * named, and only when the word is long enough for that to mean anything.
     */
    fun suggestion(tok: String, names: List<String>): String? {
        val bare = tok.trimStart('-')
        if (bare.length >= 3 && tok.startsWith("--")) {
            val starts = names.filter { it.startsWith(tok) }
            val renamed = RENAMED.filter { (old, new) -> old.startsWith(tok) && new in names }
            val all = (starts + renamed.values).distinct()
            if (all.isNotEmpty() && all.size <= 4) {
                val parts = starts.map { "'$it'" } +
                    renamed.filter { it.value !in starts }.map { (old, new) -> "'$new' (formerly '$old')" }
                return "Did you mean " + parts.joinToString(" or ") + "?"
            }
        }
        if (bare.length < 4) return null
        val scored = names.map { it to distance(tok, it) }.filter { it.second <= 2 }
        val best = scored.minOfOrNull { it.second } ?: return null
        val top = scored.filter { it.second == best }
        return if (top.size == 1) "Did you mean '${top[0].first}'?" else null
    }

    private fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val c = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + c)
        }
        return d[a.length][b.length]
    }

    /** Commands of 1.x that are gone or renamed. */
    fun unknownCommand(cmd: String, rest: List<String>): Nothing {
        val next = rest.firstOrNull()?.takeIf { !it.startsWith("-") }?.lowercase()
        when (cmd.lowercase()) {
            "v3", "wfas3" -> CliErrors.changed(
                when (next) {
                    null, "status", "show", "info", "pairs", "list", "ls" -> "'wfas v3 status' is now 'wfas pairings'."
                    "pair", "join" -> "'wfas v3 pair' is now 'wfas pair'."
                    "invite", "window", "show-qr" -> "'wfas v3 invite' is now 'wfas invite'."
                    "remove", "forget", "rm", "delete" -> "'wfas v3 remove' is now 'wfas unpair' (with the number of the pairing)."
                    "reset", "erase" -> "'wfas v3 reset' is now 'wfas reset-keys'."
                    "find", "scan", "look" -> "'wfas v3 find' is now 'wfas find'."
                    "doctor", "check", "diagnose" -> "'wfas v3 doctor' is now 'wfas doctor'."
                    "use", "protocol" -> "'wfas v3 use' is now 'wfas protocol v3|v2'."
                    "name", "rename" -> "'wfas v3 name' is now 'wfas name'."
                    else -> "the 'wfas v3' commands are now at the top level: pair, invite, pairings, find, unpair, name, reset-keys, protocol, doctor."
                })
            "qr" -> CliErrors.changed("'wfas qr' is now 'wfas v2 invite' (WFAS v3 pairing: 'wfas invite').")
            "inspect", "check", "parse" -> CliErrors.changed("'wfas $cmd <link>' is now 'wfas v2 inspect <link>'.")
            "encode", "render" -> CliErrors.changed("'wfas $cmd <text>' is now 'wfas v2 encode <text>'.")
            "list-devices" -> CliErrors.changed("'wfas list-devices' is now 'wfas devices'.")
            "fw" -> CliErrors.changed("'wfas fw' is now 'wfas firewall'.")
            "snap" -> CliErrors.changed("'wfas snap' is now 'wfas snapcast'.")
            "discover" -> CliErrors.changed("'discover' is now 'wfas v2 discover' (WFAS v3 servers: 'wfas find').")
            "listen" -> CliErrors.usage("'listen' belongs to 'wfas rtp listen' and 'wfas snapcast listen'.", "receive")
            "paired" -> CliErrors.usage("unknown command 'paired'. Did you mean 'wfas pairings'?", "pairing")
        }
        if (looksLikeAddress(cmd)) CliErrors.usage("'$cmd' is not a command. To play that server: wfas client $cmd", "client")
        val hint = CliGrammar.COMMANDS.filter { it.startsWith(cmd.lowercase()) && cmd.length >= 2 }
            .takeIf { it.isNotEmpty() && it.size <= 3 }
            ?.let { "Did you mean " + it.joinToString(" or ") { c -> "'wfas $c'" } + "?" }
            ?: CliGrammar.COMMANDS.map { it to distance(cmd.lowercase(), it) }.filter { it.second <= 2 }
                .let { s -> val m = s.minOfOrNull { it.second }; s.filter { it.second == m } }
                .singleOrNull()?.takeIf { cmd.length >= 4 }?.let { "Did you mean 'wfas ${it.first}'?" }
        CliErrors.usage("unknown command '$cmd'." + (hint?.let { " $it" } ?: " The commands: ${CliGrammar.COMMANDS.joinToString(", ")}."))
    }

    /** Verb aliases of 1.x, by command. */
    private val OLD_VERBS: Map<String, Map<String, String>> = mapOf(
        "rtp" to mapOf(
            "play" to "listen", "receive" to "listen", "check" to "inspect", "parse" to "inspect",
            "print-sdp" to "sdp", "descriptor" to "sdp", "list" to "sources", "ls" to "sources", "saved" to "sources",
            "add" to "save", "remove" to "forget", "rm" to "forget", "delete" to "forget"),
        "snapcast" to mapOf(
            "connect" to "listen", "play" to "listen", "join" to "listen", "browse" to "discover", "scan" to "discover",
            "state" to "status", "show" to "status", "ui" to "mixer", "tui" to "mixer", "top" to "mixer",
            "saved" to "servers", "add" to "save", "remove" to "forget", "rm" to "forget", "delete" to "forget",
            "vol" to "volume", "latency" to "offset", "delay" to "offset", "group-name" to "group-rename", "detach" to "split"),
        "config" to mapOf(
            "ls" to "list", "show" to "list", "where" to "path", "open" to "edit", "save" to "export", "load" to "import"),
        "firewall" to mapOf("open" to "allow", "enable" to "allow"),
        "v2" to mapOf(),
    )

    private val VERBS: Map<String, List<String>> = mapOf(
        "rtp" to listOf("listen", "inspect", "sdp", "sources", "save", "forget"),
        "snapcast" to listOf("listen", "mixer", "discover", "status", "clients", "groups", "streams", "volume", "mute",
            "unmute", "offset", "rename", "move", "split", "group-mute", "group-unmute", "group-rename", "group-stream",
            "servers", "save", "forget"),
        "config" to listOf("list", "get", "set", "path", "edit", "reset", "export", "import"),
        "firewall" to listOf("allow", "status"),
        "v2" to listOf("invite", "regenerate", "join", "inspect", "encode", "status", "off", "register", "unregister",
            "discover", "reference"),
    )

    fun oldVerb(cmd: String, verb: String, rest: List<String>): Nothing {
        OLD_VERBS[cmd]?.get(verb.lowercase())?.let { CliErrors.changed("'wfas $cmd $verb' is now 'wfas $cmd $it'.") }
        val verbs = VERBS[cmd] ?: emptyList()
        // A typo of a real verb gets that verb, before any guess about 1.x.
        closeVerbs(verb, verbs)?.let { unknownVerb(cmd, verb, verbs) }
        // 1.x took the source or the server without a verb. Said only with
        // evidence that the word is one: a file, an address, a saved name.
        if (cmd == "rtp" && (verb.endsWith(".sdp", true) || verb == "-" || looksLikeAddress(verb) ||
                java.io.File(verb).isFile || savedRtpNames().any { it.equals(verb, true) }))
            CliErrors.changed("a source needs the verb now: 'wfas rtp listen $verb'.")
        if (cmd == "snapcast" && (looksLikeAddress(verb) || savedSnapNames().any { it.equals(verb, true) }))
            CliErrors.changed("a server needs the verb now: 'wfas snapcast listen $verb'.")
        if (cmd == "firewall" && verb.all { it.isDigit() || it == ',' })
            CliErrors.changed("ports need the verb now: 'wfas firewall allow $verb'.")
        unknownVerb(cmd, verb, verbs)
    }

    private fun looksLikeAddress(s: String): Boolean =
        s.startsWith("[") || s.startsWith(":") || s.endsWith(".local", true) ||
            Regex("""^\d{1,3}(\.\d{1,3}){3}(:\d+)?$""").matches(s) ||
            (s.count { it == ':' } >= 2 && s.all { it.isLetterOrDigit() || it == ':' || it == '.' })

    private fun savedRtpNames(): List<String> = runCatching {
        ConfigManager.loadOrNull()?.app?.rtpSources?.mapNotNull { RtpSource.deserialize(it)?.name } ?: emptyList()
    }.getOrDefault(emptyList())

    private fun savedSnapNames(): List<String> = runCatching {
        ConfigManager.loadOrNull()?.app?.snapcastServers?.mapNotNull { r ->
            SnapcastServerRef.deserialize(r)?.let { listOf(it.name, it.host) }
        }?.flatten() ?: emptyList()
    }.getOrDefault(emptyList())

    private fun closeVerbs(verb: String, verbs: List<String>): List<String>? =
        verbs.filter { it.startsWith(verb.lowercase()) && verb.length >= 2 }.takeIf { it.size in 1..3 }
            ?: verbs.map { it to distance(verb.lowercase(), it) }.filter { it.second <= 2 }
                .let { s -> val m = s.minOfOrNull { it.second }; s.filter { it.second == m } }
                .takeIf { it.size == 1 && verb.length >= 4 }?.map { it.first }

    fun unknownVerb(cmd: String, verb: String, verbs: List<String>): Nothing {
        val hint = closeVerbs(verb, verbs)?.let { " Did you mean " + it.joinToString(" or ") { v -> "'wfas $cmd $v'" } + "?" }
            ?: " Its commands: ${verbs.joinToString(", ")}."
        CliErrors.usage("'wfas $cmd' has no command '$verb'.$hint", CliGrammar.helpTopicOf(cmd))
    }

    /** 'wfas pair <old v2 verb>': the 1.x QR commands, now under 'wfas v2'. */
    fun oldPairVerb(word: String, rest: List<String>) {
        val arg = rest.firstOrNull()?.takeIf { !it.startsWith("-") }?.let { " $it" } ?: ""
        val now = when (word.lowercase()) {
            "invite", "show-qr" -> "wfas v2 invite"
            "regenerate", "rekey", "new-key" -> "wfas v2 regenerate"
            "connect", "join" -> "wfas v2 join$arg"
            "inspect", "check", "parse" -> "wfas v2 inspect$arg"
            "encode", "render" -> "wfas v2 encode$arg"
            "status", "show", "info" -> "wfas v2 status"
            "off", "disable" -> "wfas v2 off"
            "register" -> "wfas v2 register"
            "unregister" -> "wfas v2 unregister"
            else -> return
        }
        CliErrors.changed("'wfas pair $word' (WFAS v2 QR pairing) is now '$now'. 'wfas pair' pairs with WFAS v3 now.")
    }

    /** A positional argument a command does not take, that 1.x took. */
    fun oldPositional(scope: String, tok: String) {
        if (scope == "server" && tok.firstOrNull()?.isDigit() == true && tok.contains('.'))
            CliErrors.usage("'wfas server' takes no address: did you mean 'wfas client $tok'?", "client")
    }
}
