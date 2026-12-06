/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or – as soon they will be approved by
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

enum class RunMode {
    GUI, CLI_SERVER, CLI_CLIENT, CLI_DISCOVER, CLI_CONTROL, CLI_MONITOR,
    /** Ricezione di un flusso RTP altrui. */
    CLI_RTP,
    /** Client Snapcast: audio sincronizzato da un server Snapcast. */
    CLI_SNAPCAST
}

/**
 * I verbi di 'wfas rtp ...'.
 *
 * Ascoltare e' l'unico che tiene aperta una sessione; gli altri leggono o
 * modificano l'elenco delle sorgenti salvate e finiscono subito.
 */
sealed class RtpCommand {
    object Listen  : RtpCommand()
    object Inspect : RtpCommand()
    object Sdp     : RtpCommand()
    object Sources : RtpCommand()
    data class Save(val name: String?) : RtpCommand()
    data class Forget(val target: String) : RtpCommand()
}

/**
 * I verbi di 'wfas snapcast ...'.
 *
 * Solo [Listen] riproduce. Tutto il resto passa dal canale di controllo
 * JSON-RPC del server: si apre, si chiede o si comanda, si chiude.
 */
sealed class SnapCommand {
    object Listen   : SnapCommand()
    object Discover : SnapCommand()
    object Status   : SnapCommand()
    /** La vista a schermo intero, comandata dalla tastiera. */
    object Mixer    : SnapCommand()
    object Clients  : SnapCommand()
    object Groups   : SnapCommand()
    object Streams  : SnapCommand()
    object Servers  : SnapCommand()
    data class Save(val name: String?) : SnapCommand()
    data class Forget(val target: String) : SnapCommand()
    data class Volume(val client: String, val percent: Int) : SnapCommand()
    data class Mute(val client: String, val muted: Boolean) : SnapCommand()
    data class Latency(val client: String, val ms: Int) : SnapCommand()
    data class Rename(val client: String, val name: String) : SnapCommand()
    data class GroupMute(val group: String, val muted: Boolean) : SnapCommand()
    data class GroupRename(val group: String, val name: String) : SnapCommand()
    data class GroupStream(val group: String, val stream: String) : SnapCommand()
    data class Move(val client: String, val group: String) : SnapCommand()
    data class Split(val client: String) : SnapCommand()
}

sealed class ControlCommand {
    data class Volume(val value: Float) : ControlCommand()
    object Mute   : ControlCommand()
    object Unmute : ControlCommand()
    object Stop   : ControlCommand()
    object Status : ControlCommand()
    data class PairInvite(val forceNewKey: Boolean) : ControlCommand()
    data class DeepLink(val uri: String) : ControlCommand()
    /** Show and raise the window of the GUI already running (wfas --gui). */
    object Show : ControlCommand()
}

data class CliArgs(
    val runMode:         RunMode         = RunMode.CLI_SERVER,
    val guiInitMode:     String?         = null,
    val port:            Int             = 9090,
    val micPort:         Int             = 9092,
    val multicast:       Boolean         = false,
    val rtp:             Boolean         = false,
    val rtpPort:         Int             = 9094,
    val http:            Boolean         = false,
    val httpPort:        Int             = 8080,
    val httpSafari:      Boolean         = false,
    val dlna:            Boolean         = false,
    val dlnaPort:        Int             = 8081,
    val dlnaFormat:      String          = "auto",
    val snapcast:        Boolean         = false,
    val snapcastPort:    Int             = SnapcastDefaults.STREAM_PORT,
    val snapcastControlPort: Int         = SnapcastDefaults.CONTROL_PORT,
    val snapcastCodec:   String          = SnapcastCodecs.PCM,
    val snapcastChunkMs: Int             = SnapcastDefaults.CHUNK_MS,
    val snapcastBufferMs: Int            = SnapcastDefaults.BUFFER_MS,
    val snapcastStreamName: String       = SnapcastDefaults.STREAM_NAME,
    val serverIp:        String?         = null,
    val outputDevice:    String?         = null,
    val mic:             Boolean         = false,
    val micInput:        String?         = null,
    val micRouting:      MicRoutingMode  = MicRoutingMode.OFF,
    val volume:          Float?          = null,
    val mute:            Boolean         = false,
    val muteRender:      Boolean?        = null,
    val persist:         Boolean?        = null,
    val watch:           Boolean         = false,
    val json:            Boolean         = false,
    val quiet:           Boolean         = false,
    val configPath:      String?         = null,
    val sdp:             Boolean         = false,
    val sdpOut:          String?         = null,
    // ── ricezione RTP ───────────────────────────────────────────────────────
    val rtpCmd:          RtpCommand?     = null,
    /** Sorgente indicata come argomento: file .sdp, '-', nome salvato, host:porta. */
    val rtpSpec:         String?         = null,
    val sdpFile:         String?         = null,
    val rtpAddress:      String?         = null,
    val rtpCodec:        String?         = null,
    val rtpRate:         Int?            = null,
    val rtpChannels:     Int?            = null,
    val rtpPayload:      Int?            = null,
    val rtpName:         String?         = null,
    /** --rtp-port vale sia per il server sia per l'ascolto: qui si sa se e' stato scritto. */
    val rtpPortExplicit: Boolean         = false,
    // ── client Snapcast ─────────────────────────────────────────────────────
    val snapCmd:         SnapCommand?    = null,
    /** Server indicato come argomento: nome salvato, #indice, host o host:porta. */
    val snapSpec:        String?         = null,
    val snapHost:        String?         = null,
    val snapPort:        Int?            = null,
    val snapControlPortCli: Int?         = null,
    val snapClientName:  String?         = null,
    val snapClientId:    String?         = null,
    /** Il mixer di solito riproduce; --no-audio lo rende un solo telecomando. */
    val snapNoAudio:     Boolean         = false,
    val controlCmd:      ControlCommand? = null,
    val configCmd:       ConfigCommand?  = null,
    val reveal:          Boolean         = false,
    val firewallCmd:     FirewallCommand? = null,
    val pairCmd:         PairCommand?    = null,
    val v3Cmd:           V3Command?      = null,
    val v3Pin:           Boolean         = false,
    val v3Guest:         Boolean         = false,
    val v3NoAsk:         Boolean         = false,
    val v3Yes:           Boolean         = false,
    val legacyV2:        Boolean         = false,
    /** WFAS v3 stream settings of 'wfas --server' for this run only (never saved). */
    val v3Codec:         String?         = null,
    val v3OpusKbps:      Int?            = null,
    val v3OpusFrame:     Int?            = null,
    val v3Sync:          Boolean?        = null,
    /** Print the session counters every N seconds (WFAS v3 server and client). */
    val statsSeconds:    Int?            = null,
    /** How long 'wfas v3 find' waits for the paired servers, in seconds. */
    val v3TimeoutSec:    Int?            = null,
    val qr:              Boolean         = false,
    val noQr:            Boolean         = false,
    val qrPlain:         Boolean         = false,
    val qrInvert:        Boolean         = false,
    val qrShowKey:       Boolean         = false,
    val networkIface:    String          = "Auto",
    val ipFamily:        NetAddr.Family  = NetAddr.Family.AUTO,
    val usb:             Boolean?        = null,
    val usbLatency:      Int?            = null,
    val latency:         Int?            = null,
    val usbIface:        String?         = null,
    val noTray:          Boolean         = false,
    /** --gui was typed: the window opens even if set to start in the tray. */
    val guiExplicit:     Boolean         = false,
    val trayMode:        String?         = null,
    val askTimeoutSec:   Int             = 60,
    val wfasMode:        String?         = null,
    val useNativeEngine: Boolean         = true,
    val viz:             Boolean         = false,
    val vizTheme:        String?         = null,
    val groove:          Float           = 0f,
    val monitor:         Boolean         = false,
    val printHelp:       Boolean         = false,
    val helpTopic:       String?         = null,
    val printBareHint:   Boolean         = false,
    val printVersion:    Boolean         = false,
    val printProtocol:   Boolean         = false,
    val printDevices:    Boolean         = false,
    val printFred:       Boolean         = false,
    val printLicenses:   Boolean         = false,
    val debug:           Boolean         = false,
    val checkUpdate:     Boolean         = false,
    val autoCheckUpdate: String?         = null,
    val authMode:        String          = "OFF",
    val authKey:         String          = "",
    val encrypt:         Boolean         = false,
    val fromInvite:      Boolean         = false,
    val inviteEpoch:     Long?           = null,
) {
    fun qrOptions(): QrRenderOptions = QrRenderOptions(
        enabled = !noQr,
        plain = qrPlain,
        invert = qrInvert,
        revealKey = qrShowKey,
    )

    companion object {

        private val VERSION: String by lazy {
            val raw = runCatching {
                CliArgs::class.java.getResourceAsStream("/version.properties")
                    ?.bufferedReader()
                    ?.lineSequence()
                    ?.firstOrNull { it.startsWith("app.version=") }
                    ?.removePrefix("app.version=")
                    ?.trim()
            }.getOrNull() ?: "unknown"
            displayVersion(raw)
        }

        val OFFLINE_PAIR_VERBS = setOf("inspect", "check", "parse", "encode", "render")

        fun parse(args: Array<String>): CliArgs {
            val isHeadless = GraphicsEnvironment.isHeadless()
            // A script that asked for JSON gets its usage errors as JSON too.
            jsonRequested = args.any { it == "--json" }

            if (args.isEmpty()) {
                // Avviato da un terminale: non fare nulla, indica solo come proseguire.
                // Senza console (doppio clic, collegamento, servizio) mantieni il
                // comportamento storico, altrimenti l'app non si aprirebbe piu'.
                if (System.console() != null) return CliArgs(printBareHint = true)
                return if (isHeadless) CliArgs(runMode = RunMode.CLI_SERVER)
                else CliArgs(runMode = RunMode.GUI)
            }

            var runMode         = RunMode.CLI_SERVER
            var modeExplicit    = false
            var guiExplicit     = false
            var guiSubMode: String?         = null
            var port            = 9090
            var micPort         = 9092
            var multicast       = false
            var rtp             = false
            var rtpPort         = 9094
            var http            = false
            var httpPort        = 8080
            var httpSafari      = false
            var dlna            = false
            var dlnaPort        = 8081
            var dlnaFormat      = "auto"
            var snapcast        = false
            var snapcastPort    = SnapcastDefaults.STREAM_PORT
            var snapcastControlPort = SnapcastDefaults.CONTROL_PORT
            var snapcastCodec   = SnapcastCodecs.PCM
            var snapcastChunkMs = SnapcastDefaults.CHUNK_MS
            var snapcastBufferMs = SnapcastDefaults.BUFFER_MS
            var snapcastStreamName = SnapcastDefaults.STREAM_NAME
            var serverIp: String?           = null
            var outputDevice: String?       = null
            var mic             = false
            var micInput: String?           = null
            var micRouting      = MicRoutingMode.OFF
            var volume: Float?              = null
            var mute            = false
            var muteRender: Boolean?        = null
            var persist: Boolean?           = null
            var watch           = false
            var json            = false
            var quiet           = false
            var reveal          = false
            var configPath: String?         = null
            var sdp             = false
            var sdpOut: String?             = null
            var rtpCmd: RtpCommand?         = null
            var rtpSpec: String?            = null
            var sdpFile: String?            = null
            var rtpAddress: String?         = null
            var rtpCodec: String?           = null
            var rtpRate: Int?               = null
            var rtpChannels: Int?           = null
            var rtpPayload: Int?            = null
            var rtpName: String?            = null
            var rtpPortExplicit = false
            var snapCmd: SnapCommand?       = null
            var snapSpec: String?           = null
            var snapHost: String?           = null
            var snapPort: Int?              = null
            var snapControlPortCli: Int?    = null
            var snapClientName: String?     = null
            var snapClientId: String?       = null
            var snapNoAudio     = false
            var controlCmd: ControlCommand? = null
            var ipFamily        = NetAddr.Family.AUTO
            var usb: Boolean?               = null
            var usbLatency: Int?            = null
            var latency: Int?               = null
            var usbIface: String?           = null
            var noTray = false
            var wfasMode: String?           = null
            var configCmd: ConfigCommand?   = null
            var firewallCmd: FirewallCommand? = null
            var pairCmd: PairCommand?       = null
            var v3Cmd: V3Command? = null
            var v3Pin = false
            var v3Guest = false
            var v3NoAsk = false
            var v3Yes = false
            var legacyV2 = false
            var v3Codec: String? = null
            var v3OpusKbps: Int? = null
            var v3OpusFrame: Int? = null
            var v3Sync: Boolean? = null
            var statsSeconds: Int? = null
            var v3TimeoutSec: Int? = null
            var qr              = false
            var noQr            = false
            var qrPlain         = false
            var qrInvert        = false
            var qrShowKey       = false
            var networkIface    = "Auto"
            var useNativeEngine = true
            var viz             = false
            var vizTheme: String?           = null
            var groove          = 0f
            var monitor         = false
            var printHelp       = false
            var helpTopic: String?          = null
            var printBareHint   = false
            var printVersion    = false
            var printProtocol   = false
            var printDevices    = false
            var printFred       = false
            var printLicenses   = false
            var debug           = false
            var checkUpdate     = false
            var autoCheckUpdate: String?    = null
            var authMode        = "OFF"
            var authKey         = ""
            var encrypt         = false
            var trayMode: String?           = null
            var askTimeoutSec   = 60

            var i = 0
            while (i < args.size) {
                when (val token = args[i]) {

                    "--gui"    -> { runMode = RunMode.GUI;           modeExplicit = true; guiExplicit = true }
                    "--cli"    -> { if (!modeExplicit) runMode = RunMode.CLI_SERVER; modeExplicit = true }
                    "--server" -> { runMode = RunMode.CLI_SERVER;    modeExplicit = true }
                    "--client" -> { runMode = RunMode.CLI_CLIENT;    modeExplicit = true }

                    "--mode" -> {
                        val v = nextArg(args, i, "--mode")
                            ?: parseError("--mode requires a value: server, client, discover, rtp, snapcast")
                        i++
                        when (v.lowercase()) {
                            "server"   -> { guiSubMode = "server";   if (runMode != RunMode.GUI || !modeExplicit) runMode = RunMode.CLI_SERVER }
                            "client"   -> { guiSubMode = "client";   if (runMode != RunMode.GUI || !modeExplicit) runMode = RunMode.CLI_CLIENT }
                            "discover" -> { guiSubMode = "discover"; runMode = RunMode.CLI_DISCOVER }
                            // Ricevere non ha una controparte nella finestra: sono
                            // modi solo da terminale, e --gui qui non si applica.
                            "rtp"      -> { runMode = RunMode.CLI_RTP;      rtpCmd  = rtpCmd  ?: RtpCommand.Listen }
                            "snapcast", "snap" -> { runMode = RunMode.CLI_SNAPCAST; snapCmd = snapCmd ?: SnapCommand.Listen }
                            else -> parseError("Unknown mode '$v'. Valid: server, client, discover, rtp, snapcast")
                        }
                        modeExplicit = true
                    }

                    "control" -> {
                        runMode = RunMode.CLI_CONTROL
                        modeExplicit = true
                        val sub = nextArg(args, i, "control")
                        if (sub == null) parseError("'control' requires a subcommand: volume <n>, mute, unmute, stop, status")
                        i++
                        controlCmd = when (sub.lowercase()) {
                            "volume" -> {
                                val raw = nextArg(args, i, "control volume")
                                    ?: parseError("'control volume' requires a value between 0 and 100")
                                i++
                                val pct = raw.toFloatOrNull()
                                    ?: parseError("'control volume' value must be numeric, got '$raw'")
                                ControlCommand.Volume((pct / 100f).coerceIn(0f, 2f))
                            }
                            "mute"   -> ControlCommand.Mute
                            "unmute" -> ControlCommand.Unmute
                            "stop"   -> ControlCommand.Stop
                            "status" -> ControlCommand.Status
                            else -> parseError("Unknown control subcommand '$sub'. Valid: volume, mute, unmute, stop, status")
                        }
                    }

                    "config" -> {
                        modeExplicit = true
                        val sub = args.getOrNull(i + 1)?.lowercase()
                            ?: parseError("'config' requires a subcommand: list, get, set, path, edit, reset, export, import")
                        i++
                        configCmd = when (sub) {
                            "list", "ls", "show" -> ConfigCommand.List
                            "path", "where"      -> ConfigCommand.Path
                            "reset"              -> ConfigCommand.Reset
                            "edit", "open"       -> ConfigCommand.Edit
                            "get" -> {
                                val key = args.getOrNull(i + 1) ?: parseError("'config get' requires a key")
                                i++
                                ConfigCommand.Get(key)
                            }
                            "set" -> {
                                val key   = args.getOrNull(i + 1) ?: parseError("'config set' requires a key and a value")
                                val value = args.getOrNull(i + 2) ?: parseError("'config set $key' requires a value")
                                i += 2
                                ConfigCommand.Set(key, value)
                            }
                            "export", "save" -> {
                                val p = args.getOrNull(i + 1)?.takeIf { !it.startsWith("--") }
                                if (p != null) i++
                                ConfigCommand.Export(p)
                            }
                            "import", "load" -> {
                                val p = args.getOrNull(i + 1) ?: parseError("'config import' requires a file path")
                                i++
                                ConfigCommand.Import(p)
                            }
                            else -> parseError("Unknown config subcommand '$sub'. Valid: list, get, set, path, edit, reset, export, import")
                        }
                    }

                    "pair", "qr" -> {
                        modeExplicit = true
                        val sub = args.getOrNull(i + 1)?.lowercase()
                        pairCmd = when (sub) {
                            null, "invite", "show-qr" -> {
                                if (sub != null) i++
                                PairCommand.Invite(forceNewKey = false)
                            }
                            "regenerate", "rekey", "new-key" -> { i++; PairCommand.Invite(forceNewKey = true) }
                            "status", "show", "info"         -> { i++; PairCommand.Show }
                            "off", "disable"                 -> { i++; PairCommand.Off }
                            "register"                       -> { i++; PairCommand.Register }
                            "unregister"                     -> { i++; PairCommand.Unregister }
                            "connect", "join" -> {
                                val u = args.getOrNull(i + 2)
                                    ?: parseError("'pair connect' requires an invite link")
                                i += 2
                                PairCommand.Connect(u)
                            }
                            "inspect", "check", "parse" -> {
                                val u = args.getOrNull(i + 2)
                                    ?: parseError("'pair inspect' requires an invite link")
                                i += 2
                                PairCommand.Inspect(u)
                            }
                            "encode", "render" -> {
                                val t = args.getOrNull(i + 2)
                                    ?: parseError("'pair encode' requires the text to encode")
                                i += 2
                                PairCommand.Encode(t)
                            }
                            else -> {
                                if (PendingDeepLink.looksLikePairing(args[i + 1])) {
                                    i++
                                    PairCommand.Connect(args[i])
                                } else parseError(
                                    "Unknown pair subcommand '$sub'. Valid: invite, regenerate, " +
                                            "connect <link>, inspect <link>, encode <text>, status, off, " +
                                            "register, unregister"
                                )
                            }
                        }
                        if (pairCmd is PairCommand.Connect) runMode = RunMode.CLI_CLIENT
                    }

                    "v3", "wfas3" -> {
                        modeExplicit = true
                        val sub = args.getOrNull(i + 1)?.takeIf { !it.startsWith("--") }?.lowercase()
                        v3Cmd = when (sub) {
                            null, "status", "show", "info", "pairs", "list", "ls" -> {
                                if (sub != null) i++
                                V3Command.Status
                            }
                            "pair", "join" -> {
                                i++
                                val code = args.getOrNull(i + 1)?.takeIf { !it.startsWith("--") }
                                if (code != null) i++
                                V3Command.Pair(code)
                            }
                            "invite", "window", "show-qr" -> { i++; V3Command.Invite }
                            "remove", "forget", "rm", "delete" -> {
                                val t = args.getOrNull(i + 2)?.takeIf { !it.startsWith("--") }
                                    ?: parseError("'v3 remove' needs the number or the name of a pairing, as 'wfas v3 status' shows them")
                                i += 2
                                V3Command.Remove(t)
                            }
                            "reset", "erase" -> { i++; V3Command.Reset }
                            "find", "scan", "look" -> { i++; V3Command.Find }
                            "doctor", "check", "diagnose" -> { i++; V3Command.Doctor }
                            "use", "protocol" -> {
                                val v = args.getOrNull(i + 2)?.lowercase()
                                    ?: parseError("'v3 use' needs v3 or v2")
                                i += 2
                                when (v) {
                                    "v3", "3" -> V3Command.Use(Wfas3Settings.PROTOCOL_V3)
                                    "v2", "2", "legacy" -> V3Command.Use(Wfas3Settings.PROTOCOL_V2)
                                    else -> parseError("'v3 use' needs v3 or v2, got '$v'")
                                }
                            }
                            "name", "rename" -> {
                                val n = args.getOrNull(i + 2)?.takeIf { !it.startsWith("--") }
                                i += if (n != null) 2 else 1
                                V3Command.Name(n)
                            }
                            else -> parseError(
                                "Unknown v3 subcommand '$sub'. Valid: status, find, doctor, pair [code], invite, " +
                                        "remove <number|name>, reset, use v3|v2, name [new name]"
                            )
                        }
                    }
                    "--pin"       -> v3Pin = true
                    "--guest"     -> v3Guest = true
                    "--no-ask"    -> v3NoAsk = true
                    "--yes"       -> v3Yes = true
                    "--legacy-v2" -> legacyV2 = true
                    "--codec" -> {
                        val v = nextArg(args, i, "--codec") ?: parseError("--codec needs pcm or opus")
                        i++
                        v3Codec = when (v.lowercase()) {
                            "pcm" -> Wfas3Settings.CODEC_PCM
                            "opus" -> Wfas3Settings.CODEC_OPUS
                            else -> parseError("--codec needs pcm or opus, got '$v'")
                        }
                    }
                    "--opus-kbps" -> {
                        v3OpusKbps = nextInt(args, i, "--opus-kbps", Wfas3Settings.OPUS_KBPS_MIN, Wfas3Settings.OPUS_KBPS_MAX); i++
                        v3Codec = v3Codec ?: Wfas3Settings.CODEC_OPUS
                    }
                    "--opus-frame" -> {
                        val n = nextInt(args, i, "--opus-frame", 120, 960); i++
                        if (n !in Wfas3Settings.OPUS_FRAMES) parseError("--opus-frame must be one of ${Wfas3Settings.OPUS_FRAMES.joinToString(", ")}, got $n")
                        v3OpusFrame = n
                        v3Codec = v3Codec ?: Wfas3Settings.CODEC_OPUS
                    }
                    "--sync"    -> v3Sync = true
                    "--no-sync" -> v3Sync = false
                    "--stats"   -> {
                        // The interval is optional: '--stats' alone means every 5 seconds.
                        val raw = args.getOrNull(i + 1)?.takeIf { it.toIntOrNull() != null }
                        val n = if (raw != null) { i++; raw.toInt() } else 5
                        if (n !in 1..3600) parseError("--stats takes an interval of 1 to 3600 seconds, got $n")
                        statsSeconds = n
                    }
                    "--timeout" -> { v3TimeoutSec = nextInt(args, i, "--timeout", 1, 30); i++ }

                    "devices", "list-devices" -> {
                        modeExplicit = true
                        printDevices = true
                    }

                    "rtp" -> {
                        modeExplicit = true
                        val sub = args.getOrNull(i + 1)?.lowercase()
                        rtpCmd = when (sub) {
                            null, "listen", "play", "receive" -> { if (sub != null) i++; RtpCommand.Listen }
                            "inspect", "check", "parse"       -> { i++; RtpCommand.Inspect }
                            "sdp", "print-sdp", "descriptor"  -> { i++; RtpCommand.Sdp }
                            "sources", "list", "ls", "saved"  -> { i++; RtpCommand.Sources }
                            "save", "add" -> {
                                i++
                                val n = args.getOrNull(i + 1)?.takeIf { !it.startsWith("-") }
                                if (n != null) i++
                                RtpCommand.Save(n)
                            }
                            "forget", "remove", "rm", "delete" -> {
                                val t = args.getOrNull(i + 2)
                                    ?: parseError("'rtp forget' requires a name, #index or 'all'")
                                i += 2
                                RtpCommand.Forget(t)
                            }
                            // Non e' un verbo: allora e' gia' la sorgente, e
                            // 'wfas rtp stream.sdp' vale 'wfas rtp listen stream.sdp'.
                            else -> RtpCommand.Listen
                        }
                        val spec = args.getOrNull(i + 1)?.takeIf { it == "-" || !it.startsWith("-") }
                        if (spec != null && (rtpCmd is RtpCommand.Listen ||
                                             rtpCmd is RtpCommand.Inspect ||
                                             rtpCmd is RtpCommand.Sdp)) {
                            rtpSpec = spec; i++
                        }
                        if (rtpCmd is RtpCommand.Listen) runMode = RunMode.CLI_RTP
                    }

                    "snapcast", "snap" -> {
                        modeExplicit = true
                        val sub = args.getOrNull(i + 1)?.lowercase()
                        val p1  = args.getOrNull(i + 2)
                        val p2  = args.getOrNull(i + 3)
                        fun needClient(verb: String): String =
                            p1 ?: parseError("'snapcast $verb' requires a client: its name, its id or #n from 'wfas snapcast clients'")
                        fun needGroup(verb: String): String =
                            p1 ?: parseError("'snapcast $verb' requires a group: its name, its id or #n from 'wfas snapcast groups'")
                        snapCmd = when (sub) {
                            null -> SnapCommand.Listen
                            "listen", "connect", "play", "join" -> { i++; SnapCommand.Listen }
                            "discover", "browse", "scan"        -> { i++; SnapCommand.Discover }
                            "status", "state", "show"           -> { i++; SnapCommand.Status }
                            "mixer", "ui", "tui", "top"         -> { i++; SnapCommand.Mixer }
                            "clients"                           -> { i++; SnapCommand.Clients }
                            "groups"                            -> { i++; SnapCommand.Groups }
                            "streams"                           -> { i++; SnapCommand.Streams }
                            "servers", "saved"                  -> { i++; SnapCommand.Servers }
                            "save", "add" -> {
                                i++
                                val n = args.getOrNull(i + 1)?.takeIf { !it.startsWith("-") }
                                if (n != null) i++
                                SnapCommand.Save(n)
                            }
                            "forget", "remove", "rm", "delete" -> {
                                val t = p1 ?: parseError("'snapcast forget' requires a name, #index or 'all'")
                                i += 2
                                SnapCommand.Forget(t)
                            }
                            "volume", "vol" -> {
                                val c = needClient("volume")
                                val raw = p2 ?: parseError("'snapcast volume $c' requires a percentage between 0 and 100")
                                val n = raw.toIntOrNull()
                                    ?: parseError("'snapcast volume' percentage must be numeric, got '$raw'")
                                if (n < 0 || n > 100) parseError("'snapcast volume' percentage must be between 0 and 100, got $n")
                                i += 3
                                SnapCommand.Volume(c, n)
                            }
                            "mute"   -> { val c = needClient("mute");   i += 2; SnapCommand.Mute(c, true) }
                            "unmute" -> { val c = needClient("unmute"); i += 2; SnapCommand.Mute(c, false) }
                            "latency", "delay" -> {
                                val c = needClient("latency")
                                val raw = p2 ?: parseError("'snapcast latency $c' requires a value in milliseconds")
                                val n = raw.toIntOrNull()
                                    ?: parseError("'snapcast latency' value must be numeric, got '$raw'")
                                if (n < -2000 || n > 2000) parseError("'snapcast latency' must be between -2000 and 2000, got $n")
                                i += 3
                                SnapCommand.Latency(c, n)
                            }
                            "rename" -> {
                                val c = needClient("rename")
                                val n = p2 ?: parseError("'snapcast rename $c' requires a new name")
                                i += 3
                                SnapCommand.Rename(c, n)
                            }
                            "group-mute" -> {
                                val g = needGroup("group-mute")
                                val raw = p2?.lowercase() ?: parseError("'snapcast group-mute $g' requires on or off")
                                val on = when (raw) {
                                    "on", "yes", "true", "1", "mute"     -> true
                                    "off", "no", "false", "0", "unmute"  -> false
                                    else -> parseError("'snapcast group-mute' expects on or off, got '$raw'")
                                }
                                i += 3
                                SnapCommand.GroupMute(g, on)
                            }
                            "group-rename", "group-name" -> {
                                val g = needGroup("group-rename")
                                val n = p2 ?: parseError("'snapcast group-rename $g' requires a new name")
                                i += 3
                                SnapCommand.GroupRename(g, n)
                            }
                            "group-stream" -> {
                                val g = needGroup("group-stream")
                                val n = p2 ?: parseError("'snapcast group-stream $g' requires a stream id from 'wfas snapcast streams'")
                                i += 3
                                SnapCommand.GroupStream(g, n)
                            }
                            "move" -> {
                                val c = needClient("move")
                                val g = p2 ?: parseError("'snapcast move $c' requires the target group")
                                i += 3
                                SnapCommand.Move(c, g)
                            }
                            "split", "detach" -> { val c = needClient("split"); i += 2; SnapCommand.Split(c) }
                            // Non e' un verbo: e' il server, come in
                            // 'wfas snapcast salotto'.
                            else -> SnapCommand.Listen
                        }
                        val spec = args.getOrNull(i + 1)?.takeIf { !it.startsWith("-") }
                        if (spec != null && (snapCmd is SnapCommand.Listen  ||
                                             snapCmd is SnapCommand.Status  ||
                                             snapCmd is SnapCommand.Mixer   ||
                                             snapCmd is SnapCommand.Clients ||
                                             snapCmd is SnapCommand.Groups  ||
                                             snapCmd is SnapCommand.Streams)) {
                            snapSpec = spec; i++
                        }
                        // Il mixer riproduce come l'ascolto: e' la stessa sessione,
                        // con una schermata al posto delle righe di stato.
                        if (snapCmd is SnapCommand.Listen || snapCmd is SnapCommand.Mixer)
                            runMode = RunMode.CLI_SNAPCAST
                    }

                    "inspect", "check", "parse" -> {
                        modeExplicit = true
                        val u = args.getOrNull(i + 1)
                            ?: parseError("'inspect' requires an invite link")
                        i++
                        pairCmd = PairCommand.Inspect(u)
                    }

                    "encode", "render" -> {
                        modeExplicit = true
                        val t = args.getOrNull(i + 1)
                            ?: parseError("'encode' requires the text to encode")
                        i++
                        pairCmd = PairCommand.Encode(t)
                    }

                    "--qr"        -> qr = true
                    "--no-qr"     -> noQr = true
                    "--plain"     -> qrPlain = true
                    "--invert"    -> qrInvert = true
                    "--show-key"  -> qrShowKey = true

                    "firewall", "fw" -> {
                        modeExplicit = true
                        val sub = args.getOrNull(i + 1)?.lowercase()
                        firewallCmd = when {
                            sub == "status" -> { i++; FirewallCommand.Status }
                            sub == "allow" || sub == "open" || sub == "enable" -> {
                                i++
                                val p = args.getOrNull(i + 1)?.takeIf { !it.startsWith("-") }
                                if (p != null) i++
                                FirewallCommand.Allow(p?.split(Regex("[^0-9]+"))?.mapNotNull { it.toIntOrNull() } ?: emptyList())
                            }
                            sub == null -> FirewallCommand.Allow(emptyList())
                            sub.any { it.isDigit() } -> {
                                i++
                                FirewallCommand.Allow(sub.split(Regex("[^0-9]+")).mapNotNull { it.toIntOrNull() })
                            }
                            else -> parseError("Unknown firewall subcommand '$sub'. Valid: allow [ports], status")
                        }
                    }

                    "--port"     -> { port    = nextInt(args, i, "--port",     1024, 65535); i++ }
                    "--mic-port" -> { micPort = nextInt(args, i, "--mic-port", 1024, 65535); i++ }

                    "--multicast"   -> multicast  = true
                    "--rtp"         -> rtp        = true
                    "--rtp-port"    -> { rtpPort  = nextInt(args, i, "--rtp-port",  1024, 65535); i++; rtpPortExplicit = true }
                    "--http"        -> http       = true
                    "--http-port"   -> { httpPort = nextInt(args, i, "--http-port", 1024, 65535); i++ }
                    "--http-safari" -> { httpSafari = true; http = true }
                    "--dlna"        -> dlna       = true
                    "--dlna-port"   -> { dlnaPort = nextInt(args, i, "--dlna-port", 1024, 65535); i++; dlna = true }
                    "--dlna-format" -> {
                        val value = nextArg(args, i, "--dlna-format")?.lowercase()
                            ?: parseError("--dlna-format requires one of: auto, lpcm, wav, mp3, adts")
                        if (value !in listOf("auto", "lpcm", "wav", "mp3", "adts"))
                            parseError("--dlna-format must be one of: auto, lpcm, wav, mp3, adts")
                        dlnaFormat = value; i++; dlna = true
                    }
                    "--snapcast"      -> snapcast = true
                    "--snapcast-port" -> { snapcastPort = nextInt(args, i, "--snapcast-port", 1024, 65535); i++; snapcast = true }
                    "--snapcast-control-port" -> {
                        snapcastControlPort = nextInt(args, i, "--snapcast-control-port", 1024, 65535); i++; snapcast = true
                    }
                    "--snapcast-codec" -> {
                        val value = nextArg(args, i, "--snapcast-codec")?.lowercase()
                            ?: parseError("--snapcast-codec requires one of: ${SnapcastCodecs.ALL.joinToString(", ")}")
                        if (value !in SnapcastCodecs.ALL) {
                            parseError("--snapcast-codec must be one of: ${SnapcastCodecs.ALL.joinToString(", ")}")
                        }
                        snapcastCodec = value; i++; snapcast = true
                    }
                    "--snapcast-chunk" -> {
                        val value = nextInt(args, i, "--snapcast-chunk", 10, 60)
                        if (value !in SnapcastDefaults.CHUNK_CHOICES) {
                            parseError("--snapcast-chunk must be one of: ${SnapcastDefaults.CHUNK_CHOICES.joinToString(", ")}")
                        }
                        snapcastChunkMs = value; i++; snapcast = true
                    }
                    "--snapcast-buffer" -> {
                        snapcastBufferMs = nextInt(
                            args, i, "--snapcast-buffer",
                            SnapcastDefaults.MIN_BUFFER_MS, SnapcastDefaults.MAX_BUFFER_MS
                        ); i++; snapcast = true
                    }
                    "--snapcast-name" -> {
                        snapcastStreamName = nextArg(args, i, "--snapcast-name")
                            ?: parseError("--snapcast-name requires a stream identifier")
                        i++; snapcast = true
                    }

                    "--connect" -> {
                        serverIp = nextArg(args, i, "--connect") ?: parseError("--connect requires an IP address")
                        i++
                        if (!modeExplicit) runMode = RunMode.CLI_CLIENT
                    }
                    "--output" -> {
                        outputDevice = nextArg(args, i, "--output") ?: parseError("--output requires a device name")
                        i++
                    }

                    "--mic"       -> mic = true
                    "--mic-input" -> {
                        micInput = nextArg(args, i, "--mic-input") ?: parseError("--mic-input requires a device name")
                        i++
                    }
                    "--mic-routing" -> {
                        val v = nextArg(args, i, "--mic-routing") ?: parseError("--mic-routing requires a value")
                        i++
                        micRouting = when (v.lowercase()) {
                            "mix", "mix-into-stream" -> MicRoutingMode.MIX_INTO_STREAM
                            "virtual", "virtual-mic" -> MicRoutingMode.VIRTUAL_MIC
                            "off"                    -> MicRoutingMode.OFF
                            else -> parseError("Unknown mic-routing '$v'. Valid: mix, virtual, off")
                        }
                    }

                    "--volume" -> {
                        val raw = nextArg(args, i, "--volume") ?: parseError("--volume requires a value 0-100")
                        i++
                        val pct = raw.toFloatOrNull() ?: parseError("--volume must be numeric, got '$raw'")
                        volume = (pct / 100f).coerceIn(0f, 2f)
                    }
                    "--mute" -> mute = true
                    "--no-mute-render" -> muteRender = false
                    "--persist" -> persist = true

                    "--watch" -> watch = true
                    "--json"   -> json   = true
                    "--quiet"  -> quiet  = true
                    "--reveal" -> reveal = true

                    "--config" -> {
                        configPath = nextArg(args, i, "--config") ?: parseError("--config requires a file path")
                        i++
                    }
                    "--sdp"     -> sdp = true
                    "--sdp-out" -> {
                        sdpOut = nextArg(args, i, "--sdp-out") ?: parseError("--sdp-out requires a file path")
                        i++
                    }

                    // ── Ricezione RTP ───────────────────────────────────────
                    "--sdp-file" -> {
                        sdpFile = nextArg(args, i, "--sdp-file")
                            ?: parseError("--sdp-file requires a path, or - to read the descriptor from standard input")
                        i++
                    }
                    "--rtp-address" -> {
                        rtpAddress = nextArg(args, i, "--rtp-address")
                            ?: parseError("--rtp-address requires a multicast group or a local address")
                        i++
                    }
                    "--rtp-codec" -> {
                        rtpCodec = nextArg(args, i, "--rtp-codec")
                            ?: parseError("--rtp-codec requires an encoding name, for example L16 or opus")
                        i++
                    }
                    "--rtp-rate"     -> { rtpRate     = nextInt(args, i, "--rtp-rate",     8000, 192000); i++ }
                    "--rtp-channels" -> { rtpChannels = nextInt(args, i, "--rtp-channels", 1, 2);         i++ }
                    "--rtp-payload"  -> { rtpPayload  = nextInt(args, i, "--rtp-payload",  0, 127);       i++ }
                    "--rtp-name" -> {
                        rtpName = nextArg(args, i, "--rtp-name") ?: parseError("--rtp-name requires a label")
                        i++
                    }

                    // ── Client Snapcast ─────────────────────────────────────
                    "--snap-host" -> {
                        snapHost = nextArg(args, i, "--snap-host")
                            ?: parseError("--snap-host requires the address of a Snapcast server")
                        i++
                    }
                    "--snap-port"         -> { snapPort           = nextInt(args, i, "--snap-port",         1, 65535); i++ }
                    "--snap-control-port" -> { snapControlPortCli = nextInt(args, i, "--snap-control-port", 1, 65535); i++ }
                    "--snap-name" -> {
                        snapClientName = nextArg(args, i, "--snap-name")
                            ?: parseError("--snap-name requires the name to announce to the server")
                        i++
                    }
                    "--snap-id" -> {
                        snapClientId = nextArg(args, i, "--snap-id")
                            ?: parseError("--snap-id requires an identifier")
                        i++
                    }
                    "--no-audio" -> snapNoAudio = true

                    "--ip4", "--ipv4" -> ipFamily = NetAddr.Family.V4
                    "--ip6", "--ipv6" -> ipFamily = NetAddr.Family.V6
                    "--usb"     -> usb = true
                    "--no-usb"  -> usb = false
                    "--usb-latency" -> {
                        val raw = nextArg(args, i, "--usb-latency")
                            ?: parseError("--usb-latency requires a value in milliseconds")
                        i++
                        val ms = raw.toIntOrNull()
                            ?: parseError("--usb-latency must be numeric, got '$raw'")
                        if (ms < UsbLink.MIN_USB_LATENCY_MS || ms > UsbLink.MAX_USB_LATENCY_MS)
                            parseError("--usb-latency must be between ${UsbLink.MIN_USB_LATENCY_MS} and ${UsbLink.MAX_USB_LATENCY_MS}, got $ms")
                        usbLatency = ms
                        usb = usb ?: true
                    }
                    "--latency" -> {
                        val raw = nextArg(args, i, "--latency")
                            ?: parseError("--latency requires a value in milliseconds")
                        i++
                        val ms = raw.toIntOrNull()
                            ?: parseError("--latency must be numeric, got '$raw'")
                        if (ms < 0 || ms > 5000)
                            parseError("--latency must be between 0 and 5000, got $ms")
                        latency = ms
                    }
                    "--no-tray" -> noTray = true
                    "--tray" -> {
                        val v = nextArg(args, i, "--tray")
                            ?: parseError("--tray requires a value: auto, on or off")
                        i++
                        trayMode = when (v.lowercase()) {
                            "auto" -> LinuxTray.MODE_AUTO
                            "on", "force", "yes"  -> LinuxTray.MODE_ON
                            "off", "no"           -> LinuxTray.MODE_OFF
                            else -> parseError("--tray must be auto, on or off, got '$v'")
                        }
                        if (trayMode == LinuxTray.MODE_OFF) noTray = true
                    }
                    "--ask-timeout" -> {
                        val raw = nextArg(args, i, "--ask-timeout")
                            ?: parseError("--ask-timeout requires a value in seconds, or 0 to wait forever")
                        i++
                        val n = raw.toIntOrNull()
                            ?: parseError("--ask-timeout must be numeric, got '$raw'")
                        if (n < 0 || n > 3600) parseError("--ask-timeout must be between 0 and 3600, got $n")
                        askTimeoutSec = n
                    }
                    "--usb-iface" -> {
                        usbIface = nextArg(args, i, "--usb-iface")
                            ?: parseError("--usb-iface requires an interface name, or 'Auto'")
                        i++
                        usb = usb ?: true
                    }
                    "--wfas-mode" -> {
                        val raw = nextArg(args, i, "--wfas-mode")
                            ?: parseError("--wfas-mode requires: always | not-on-usb | off")
                        i++
                        wfasMode = when (raw.lowercase()) {
                            "always"                 -> WfasPolicy.MODE_ALWAYS
                            "not-on-usb", "notonusb" -> WfasPolicy.MODE_OFF_ON_USB
                            "off"                    -> WfasPolicy.MODE_OFF
                            else -> parseError("Unknown --wfas-mode '$raw'. Valid: always, not-on-usb, off")
                        }
                    }
                    "--interface" -> {
                        networkIface = nextArg(args, i, "--interface") ?: parseError("--interface requires a name")
                        i++
                    }
                    "--no-native-engine", "--legacy-engine" -> useNativeEngine = false

                    "--viz" -> {
                        viz = true
                        if (!modeExplicit) runMode = RunMode.CLI_SERVER
                        val nv = args.getOrNull(i + 1)
                        if (nv != null && !nv.startsWith("-")) {
                            val low = nv.lowercase()
                            if (low == "rainbow" || looksLikeHex(nv)) { vizTheme = low; i++ }
                            else parseError("--viz value must be a hex color (e.g. #1e88e5) or 'rainbow', got '$nv'")
                        }
                    }
                    "--groove" -> {
                        groove = 1f
                        val nv = args.getOrNull(i + 1)
                        if (nv != null && !nv.startsWith("-")) {
                            groove = when (nv.lowercase()) {
                                "soft", "subtle", "low"  -> 0.5f
                                "normal", "mid", "auto"  -> 1f
                                "hard", "strong", "high" -> 1.5f
                                else -> {
                                    val n = nv.toFloatOrNull()
                                        ?: parseError("--groove value must be soft, normal, hard or a number 0-160, got '$nv'")
                                    if (n < 0f || n > 160f) parseError("--groove value $nv is out of range (0-160)")
                                    n / 100f
                                }
                            }
                            i++
                        }
                    }
                    "--monitor", "--listen" -> monitor = true
                    "--help", "-h"     -> {
                        printHelp = true
                        val next = args.getOrNull(i + 1)
                        if (next != null && !next.startsWith("-")) { helpTopic = next; i++ }
                    }
                    "--cli-no-args"    -> printBareHint = true   // interno: passato dallo shim wfas
                    "--version", "-v"  -> printVersion  = true
                    "--protocol"       -> printProtocol = true
                    "--licenses", "--license", "--credits" -> printLicenses = true
                    "--fred", "--Fred" -> printFred     = true
                    "--debug"          -> debug         = true
                    "--auth-mode" -> {
                        val v = nextArg(args, i, "--auth-mode") ?: parseError("--auth-mode requires a value: off, ask or key")
                        i++
                        authMode = when (v.lowercase()) {
                            "off"  -> "OFF"
                            "ask"  -> "ASK"
                            "key"  -> "KEY"
                            else   -> parseError("--auth-mode must be off, ask or key, got '$v'")
                        }
                    }
                    "--auth-key" -> {
                        val v = nextArg(args, i, "--auth-key") ?: parseError("--auth-key requires a value")
                        i++
                        authKey = authKeyFromArg(v)
                        if (authMode == "OFF") authMode = "KEY"
                    }
                    "--auth-key-file" -> {
                        val v = nextArg(args, i, "--auth-key-file") ?: parseError("--auth-key-file requires a path")
                        i++
                        authKey = authKeyFromFile(v)
                        if (authMode == "OFF") authMode = "KEY"
                    }
                    "--encrypt" -> {
                        encrypt = true
                        if (authMode == "OFF") authMode = "KEY"
                    }
                    "--check-update", "--check-updates" -> checkUpdate = true
                    "--auto-check-update", "--auto-check-updates" -> {
                        val v = nextArg(args, i, "--auto-check-update") ?: parseError("--auto-check-update requires a value: on or off")
                        i++
                        autoCheckUpdate = when (v.lowercase()) {
                            "on", "true", "enable", "enabled"   -> "on"
                            "off", "false", "disable", "disabled" -> "off"
                            else -> parseError("--auto-check-update value must be 'on' or 'off', got '$v'")
                        }
                    }

                    else -> parseError("Unknown argument '$token'. Run 'wfas --help' for usage.")
                }
                i++
            }

            if (rtp || http || dlna || snapcast) multicast = true

            if (monitor) {
                if (!viz) parseError("--monitor requires --viz")
                runMode = RunMode.CLI_MONITOR
            }

            // --watch tiene aperta una vista che altrimenti stampa una volta e
            // finisce. Fuori da 'discover' e da 'pair invite' non ha niente da
            // tenere aperto, e passava in silenzio: il modo restava quello di
            // default, cioe' CLI_SERVER, e al posto della lista che l'utente
            // aspettava partiva un server -- con la cattura audio avviata, le
            // porte aperte e l'annuncio in multicast.
            val watchableSnap = snapCmd is SnapCommand.Discover || snapCmd is SnapCommand.Status ||
                    snapCmd is SnapCommand.Clients || snapCmd is SnapCommand.Groups ||
                    snapCmd is SnapCommand.Streams
            // The options of 'wfas v3 ...' mean nothing elsewhere: say so rather
            // than drop them, as for --watch below.
            if (v3Cmd == null && (v3Pin || v3Guest || v3Yes)) {
                parseError("--pin, --guest and --yes belong to the 'wfas v3' commands, for example 'wfas v3 pair --pin'.")
            }
            val streamOptions = v3Codec != null || v3OpusKbps != null || v3OpusFrame != null || v3Sync != null
            if (streamOptions && (runMode != RunMode.CLI_SERVER || v3Cmd != null)) {
                parseError(
                    "--codec, --opus-kbps, --opus-frame and --sync set the WFAS v3 stream of 'wfas --server' " +
                            "for one run. To save them: wfas config set wfas3.codec opus (see 'wfas config list')."
                )
            }
            if (statsSeconds != null && (v3Cmd != null || (runMode != RunMode.CLI_SERVER && runMode != RunMode.CLI_CLIENT))) {
                parseError("--stats belongs to 'wfas --server' and 'wfas --client'.")
            }
            if (v3TimeoutSec != null && v3Cmd !is V3Command.Find) {
                parseError("--timeout belongs to 'wfas v3 find'.")
            }
            if (legacyV2 && (runMode == RunMode.GUI || v3Cmd != null)) {
                parseError(
                    "--legacy-v2 applies to a command line server or client, for one run. In the app, " +
                            "the protocol is chosen in the settings; to change it here, use 'wfas v3 use v2'."
                )
            }

            if (watch && runMode != RunMode.CLI_DISCOVER && pairCmd !is PairCommand.Invite && !watchableSnap) {
                parseError(
                    "--watch keeps a live view open, and belongs to discovery, to a pairing " +
                            "invite, or to a Snapcast view. Use 'wfas --mode discover --watch' to " +
                            "keep the server list updating, 'wfas snapcast status --watch' to " +
                            "follow the clients live, or 'wfas pair invite --watch' for a QR code " +
                            "that renews itself before it expires."
                )
            }

            // Stessa classe di problema, caso piu' ristretto: --connect da solo
            // implica gia' il modo client, ma accanto a un modo esplicito diverso
            // veniva ignorato in silenzio. 'wfas --server --connect 1.2.3.4'
            // avviava un server e buttava via l'indirizzo, senza dire niente.
            if (serverIp != null &&
                runMode != RunMode.CLI_CLIENT &&
                !(runMode == RunMode.GUI && guiSubMode == "client")
            ) {
                parseError(
                    "--connect names the server to join, so it applies to a client, but the " +
                            "requested mode is ${runMode.name.lowercase().removePrefix("cli_")}. " +
                            "Use 'wfas --client --connect $serverIp', or drop --connect to start a " +
                            "server here."
                )
            }

            if (groove > 0f && !viz) parseError("--groove requires --viz")

            // Stessa regola del resto del file: un'opzione che non ha niente su
            // cui agire non passa in silenzio. Qui il rischio e' concreto perche'
            // '--rtp' (invio) e '--rtp-address' (ricezione) si somigliano
            // parecchio, e chi sbaglia lato si ritroverebbe un server al posto
            // di un ascolto.
            if (rtpCmd == null) {
                val rx = listOfNotNull(
                    sdpFile?.let    { "--sdp-file" },
                    rtpAddress?.let { "--rtp-address" },
                    rtpCodec?.let   { "--rtp-codec" },
                    rtpRate?.let    { "--rtp-rate" },
                    rtpChannels?.let { "--rtp-channels" },
                    rtpPayload?.let { "--rtp-payload" },
                    rtpName?.let    { "--rtp-name" }
                )
                if (rx.isNotEmpty()) parseError(
                    "${rx.joinToString(", ")} describe an RTP stream to LISTEN to, so they belong " +
                            "to 'wfas rtp listen'. To send RTP from this machine use " +
                            "'wfas --server --rtp'."
                )
            }
            if (snapNoAudio && snapCmd !is SnapCommand.Mixer) parseError(
                "--no-audio turns the mixer into a remote control, so it belongs to " +
                        "'wfas snapcast mixer'. The other commands do not play anything to begin with."
            )

            if (snapCmd == null) {
                val rx = listOfNotNull(
                    snapHost?.let           { "--snap-host" },
                    snapPort?.let           { "--snap-port" },
                    snapControlPortCli?.let { "--snap-control-port" },
                    snapClientName?.let     { "--snap-name" },
                    snapClientId?.let       { "--snap-id" }
                )
                if (rx.isNotEmpty()) parseError(
                    "${rx.joinToString(", ")} describe the Snapcast server to JOIN, so they belong " +
                            "to 'wfas snapcast listen'. To run a Snapcast server here use " +
                            "'wfas --server --snapcast'."
                )
            }

            // Entrambe le opzioni riguardano il lato che cattura l'audio: fuori
            // dal server non hanno nulla su cui agire, meglio dirlo subito che
            // farle passare come no-op silenziosi.
            if (runMode != RunMode.CLI_SERVER && runMode != RunMode.GUI) {
                if (muteRender == false) parseError(
                    "--no-mute-render applies to a server: the server is the side that mutes " +
                            "this machine's speakers while it captures them."
                )
                if (persist == true) parseError(
                    "--persist applies to a server: it keeps the server waiting for the next " +
                            "client instead of exiting when one disconnects."
                )
            }

            if (qr && pairCmd == null) {
                if (runMode != RunMode.CLI_SERVER && runMode != RunMode.GUI)
                    parseError("--qr shows a pairing code for a server. Use 'wfas pair connect <link>' to join one.")
                authMode = SecurityMode.KEY.name
                encrypt = true
            }

            if (encrypt && authMode != SecurityMode.KEY.name) {
                parseError("--encrypt needs a key: it implies --auth-mode key, not '${authMode.lowercase()}'.")
            }

            return CliArgs(
                runMode         = runMode,
                guiInitMode     = if (runMode == RunMode.GUI) guiSubMode else null,
                guiExplicit     = guiExplicit && runMode == RunMode.GUI,
                port            = port,
                micPort         = micPort,
                multicast       = multicast,
                rtp             = rtp,
                rtpPort         = rtpPort,
                http            = http,
                httpPort        = httpPort,
                httpSafari      = httpSafari,
                dlna            = dlna,
                dlnaPort        = dlnaPort,
                dlnaFormat      = dlnaFormat,
                snapcast        = snapcast,
                snapcastPort    = snapcastPort,
                snapcastControlPort = snapcastControlPort,
                snapcastCodec   = snapcastCodec,
                snapcastChunkMs = snapcastChunkMs,
                snapcastBufferMs = snapcastBufferMs,
                snapcastStreamName = snapcastStreamName,
                serverIp        = serverIp,
                outputDevice    = outputDevice,
                mic             = mic,
                micInput        = micInput,
                micRouting      = if (mic && micRouting == MicRoutingMode.OFF) MicRoutingMode.MIX_INTO_STREAM else micRouting,
                volume          = volume,
                mute            = mute,
                muteRender      = muteRender,
                persist         = persist,
                watch           = watch,
                json            = json,
                quiet           = quiet,
                configPath      = configPath,
                sdp             = sdp,
                sdpOut          = sdpOut,
                rtpCmd          = rtpCmd,
                rtpSpec         = rtpSpec,
                sdpFile         = sdpFile,
                rtpAddress      = rtpAddress,
                rtpCodec        = rtpCodec,
                rtpRate         = rtpRate,
                rtpChannels     = rtpChannels,
                rtpPayload      = rtpPayload,
                rtpName         = rtpName,
                rtpPortExplicit = rtpPortExplicit,
                snapCmd         = snapCmd,
                snapSpec        = snapSpec,
                snapHost        = snapHost,
                snapPort        = snapPort,
                snapControlPortCli = snapControlPortCli,
                snapClientName  = snapClientName,
                snapClientId    = snapClientId,
                snapNoAudio     = snapNoAudio,
                controlCmd      = controlCmd,
                configCmd       = configCmd,
                reveal          = reveal,
                firewallCmd     = firewallCmd,
                pairCmd         = pairCmd,
                v3Cmd           = v3Cmd,
                v3Pin           = v3Pin,
                v3Guest         = v3Guest,
                v3NoAsk         = v3NoAsk,
                v3Yes           = v3Yes,
                legacyV2        = legacyV2,
                v3Codec         = v3Codec,
                v3OpusKbps      = v3OpusKbps,
                v3OpusFrame     = v3OpusFrame,
                v3Sync          = v3Sync,
                statsSeconds    = statsSeconds,
                v3TimeoutSec    = v3TimeoutSec,
                qr              = qr,
                noQr            = noQr,
                qrPlain         = qrPlain,
                qrInvert        = qrInvert,
                qrShowKey       = qrShowKey,
                networkIface    = networkIface,
                ipFamily        = ipFamily,
                usb             = usb,
                usbLatency      = usbLatency,
                latency         = latency,
                usbIface        = usbIface,
                noTray          = noTray,
                trayMode        = trayMode,
                askTimeoutSec   = askTimeoutSec,
                wfasMode        = wfasMode,
                useNativeEngine = useNativeEngine,
                viz             = viz,
                vizTheme        = vizTheme,
                groove          = groove,
                monitor         = monitor,
                printHelp       = printHelp,
                helpTopic       = helpTopic,
                printBareHint   = printBareHint,
                printVersion    = printVersion,
                printProtocol   = printProtocol,
                printDevices    = printDevices,
                printFred       = printFred,
                printLicenses   = printLicenses,
                debug           = debug,
                checkUpdate     = checkUpdate,
                autoCheckUpdate = autoCheckUpdate,
                authMode        = authMode,
                authKey         = authKey,
                encrypt         = encrypt,
            )
        }

        fun printHelp(topic: String? = null, json: Boolean = false) {
            CliHelp.show(topic, json, VERSION)
        }

        fun printBareHint() {
            println("""
WiFi Audio Streaming ${VERSION} - Stream audio over your local network.

  wfas --help             all commands and options
  wfas --gui              open the desktop app
  wfas --cli              start the audio server
  wfas rtp listen <src>   play someone else's RTP stream
  wfas snapcast listen    join a Snapcast multiroom system
            """.trimIndent())
        }

        fun printVersion() {
            println("wfas $VERSION")
        }

        fun printLicenses() {
            val text = runCatching {
                CliArgs::class.java.getResourceAsStream("/third_party_licenses.txt")
                    ?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) {
                println("Third-party licenses: see THIRD_PARTY_LICENSES.md in the project repository.")
            } else {
                println(text)
            }
        }

        fun printProtocol() {
            val v = NetworkHandler_v1.WFAS_PROTOCOL_VERSION
            println("""
WFAS - WiFi Audio Streaming protocol, version $v

WFAS streams raw 16-bit PCM audio over UDP on the local network. A session has
three phases: discovery (the server announces itself), connection (handshake in
unicast, group join in multicast) and streaming (a continuous flow of audio
packets, with PING/BYE control messages interleaved on the same socket).

AUDIO PACKET  (10-byte header + PCM payload)
  byte 0    0x57 'W'   magic
  byte 1    0x46 'F'   magic
  byte 2    version    protocol version (v$v = 0x0${v})
  byte 3    flags      bit0 = silence frame
  byte 4-5  seq        big-endian uint16, wraps at 0xFFFF
  byte 6-9  samplePos  big-endian uint32, per-channel sample index
  byte 10+  PCM        signed 16-bit little-endian, interleaved by channel

  Control messages are plain ASCII and never start with 'W''F', so audio and
  control are told apart by the two magic bytes alone. The header size is
  unchanged from v1: the version byte reuses an already-reserved slot, so the
  protocol stays lightweight (zero extra bytes on the wire).

  Payload length is chosen by the server, per packet: a whole number of frames
  (channels x 2 bytes), never more than MTU - 10 bytes (~1390 on a 1500 MTU). A
  receiver must accept any size within these bounds; it can be tuned smaller, e.g.
  for constrained / embedded receivers. Every server must fill seq and samplePos
  on every packet (monotonic), so receivers detect loss / reorder and conceal
  gaps by the exact missing duration.

CONTROL MESSAGES  (ASCII over UDP)
  MODE_PROBE                 client -> server   "are you unicast?"
  UNICAST                    server -> client   reply to MODE_PROBE
  HELLO_FROM_CLIENT;v=<n>    client -> server   connect, carries client version
  HELLO_ACK;v=<n>            server -> client   accept, carries server version
  WFAS_INCOMPATIBLE;v=<n>    server -> client   reject: version mismatch
  WFAS_BUSY                  server -> client   reject: unicast session taken
  PING                       server -> client   keep-alive (1s, 3s timeout)
  BYE / CLIENT_BYE                              clean disconnect

SESSION EXCLUSIVITY  (unicast)
  A unicast server serves one client at a time and is bound to that client's
  address for the whole session. A HELLO or MODE_PROBE from any other address is
  answered with WFAS_BUSY (so the newcomer fails fast instead of retrying until
  timeout); any other control message from a foreign address, CLIENT_BYE
  included, is discarded, so no third device can tear down the session. The
  server also stops announcing itself in the beacon while streaming. WFAS_BUSY
  is additive and optional: a peer that does not implement it just times out as
  before. Multicast has no session state and no such limit.

DISCOVERY  (UDP multicast 239.255.0.1:9091 and [ff02::5746]:9091, every ~3s)
  WIFI_AUDIO_STREAMER_DISCOVERY;<host>;<MULTICAST|UNICAST>;<port>;protocols=...
  Advertises capabilities only; version is enforced at connection time.

VERSION NEGOTIATION  (handles both directions)
  Unicast: the client sends its version in HELLO; the server replies HELLO_ACK
  on a match, or WFAS_INCOMPATIBLE otherwise (and keeps serving other clients).
  Multicast: there is no handshake, so the client validates the version byte of
  the first audio packet it receives (the first-packet sentinel).
  On any mismatch the device running the newer build stops the stream and shows
  an "update required" notice. Whether the outdated peer is the server (sender)
  or the client (receiver), the up-to-date side is the one that reports it.

SECURITY  (optional, unicast only)
  An optional server-side toggle gates who may connect (audio packets unchanged):
    off    any client that completes the handshake streams
    ask    the server user approves each client; the server replies WFAS_PENDING
           (re-sent ~2s as keep-alive) until Allow -> HELLO_ACK or Deny -> WFAS_UNAUTHORIZED
    key    pre-shared key, mutual HMAC-SHA256 challenge-response; the key never
           travels on the wire and both ends are authenticated:
             client -> HELLO_FROM_CLIENT;v=2;cnonce=C
             server -> WFAS_AUTH_REQUIRED;snonce=S;sproof=HMAC(K,"WFAS-S:"+C+":"+S)
             client -> HELLO_FROM_CLIENT;v=2;cnonce=C;cproof=HMAC(K,"WFAS-C:"+C+":"+S)
             server -> HELLO_ACK  or  WFAS_UNAUTHORIZED
  The discovery beacon is NOT trusted (it carries at most auth=/enc= hints); a
  client that requires a key aborts unless the key exchange actually happened, so
  a spoofed "no security" cannot downgrade it.

ENCRYPTION  (optional, requires a key)
  Authentication decides WHO connects; encryption protects WHAT is sent. With a
  pre-shared key the PCM payload is sealed per packet with ChaCha20-Poly1305
  (RFC 8439); session keys come from HKDF-SHA256 over the handshake nonces
  (unicast) or a random per-session salt announced in a signed beacon (multicast).
    packet  [header 10B (AAD)] [counter 8B] [ciphertext] [Poly1305 tag 16B]
    nonce   per-direction prefix(4B) || counter(8B), flagged ENCRYPTED(0x02)
  Each packet adds 24B (counter+tag), so the payload cap drops accordingly to stay
  under the MTU. Receivers run a 1024-wide anti-replay window (verify tag, then
  advance). Multicast beacon (clear, HMAC'd):
    WFAS_MCAST_ENC;epoch=N;time=T;salt=HEX;mac=HMAC(K,"WFAS-MCAST:epoch=N;time=T;salt=HEX")
  epoch is a server-persisted monotonic counter; clients reject epoch <= last seen,
  defeating whole-session replay without needing a synced clock. Multicast uses one
  shared group key, so it assumes mutual trust among members (no source signatures).

  Releases:
    Desktop  https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop/releases
    Android  https://github.com/marcomorosi06/WiFiAudioStreaming-Android/releases
            """.trimIndent())
        }

        fun printFred() {
            val ESC = 27.toChar().toString()
            val img = try {
                CliArgs::class.java.getResourceAsStream("/derF.jpeg")?.use { javax.imageio.ImageIO.read(it) }
            } catch (_: Exception) {
                null
            }
            if (img == null) {
                val raw = CliArgs::class.java.getResourceAsStream("/fred.ans")?.readBytes() ?: return
                print("${ESC}[?7l")
                System.out.flush()
                System.out.write(raw)
                print("\n${ESC}[?7h${ESC}[0m")
                System.out.flush()
                return
            }
            val (tw, th) = fredTerminalSize()
            val availW = (tw - 1).coerceIn(10, 200)
            val availH = (th - 2).coerceIn(4, 120)
            val iw = img.width.coerceAtLeast(1)
            val ih = img.height.coerceAtLeast(1)
            val maxWByH = (availH.toDouble() * 2.0 * iw / ih).toInt()
            val cols = minOf(availW, maxWByH).coerceIn(10, 200)
            var ph = Math.round(cols.toDouble() * ih / iw).toInt().coerceAtLeast(2)
            if (ph % 2 != 0) ph += 1
            val scaled = java.awt.image.BufferedImage(cols, ph, java.awt.image.BufferedImage.TYPE_INT_RGB)
            val gfx = scaled.createGraphics()
            gfx.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            gfx.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY)
            gfx.drawImage(img, 0, 0, cols, ph, null)
            gfx.dispose()
            val out = StringBuilder(cols * ph * 20)
            out.append("${ESC}[?7l")
            var y = 0
            while (y < ph) {
                var lastTop = -1
                var lastBot = -1
                for (x in 0 until cols) {
                    val top = scaled.getRGB(x, y)
                    val bot = scaled.getRGB(x, (y + 1).coerceAtMost(ph - 1))
                    if (top != lastTop) {
                        out.append("${ESC}[38;2;${(top shr 16) and 0xFF};${(top shr 8) and 0xFF};${top and 0xFF}m")
                        lastTop = top
                    }
                    if (bot != lastBot) {
                        out.append("${ESC}[48;2;${(bot shr 16) and 0xFF};${(bot shr 8) and 0xFF};${bot and 0xFF}m")
                        lastBot = bot
                    }
                    out.append('▀')
                }
                out.append("${ESC}[0m\n")
                y += 2
            }
            out.append("${ESC}[?7h${ESC}[0m\n")
            runCatching { System.setOut(java.io.PrintStream(System.out, true, "UTF-8")) }
            print(out)
            System.out.flush()
        }

        private fun fredTerminalSize(): Pair<Int, Int> {
            val ec = System.getenv("COLUMNS")?.toIntOrNull()
            val er = System.getenv("LINES")?.toIntOrNull()
            if (ec != null && er != null && ec in 10..500 && er in 5..300) return ec to er
            try {
                val isWin = System.getProperty("os.name", "").lowercase().contains("win")
                if (isWin) {
                    val tmp = java.io.File(System.getProperty("java.io.tmpdir"), "wfas_fred_sz.txt")
                    runCatching { tmp.delete() }
                    val cmd = "[Console]::WindowWidth.ToString()+' '+[Console]::WindowHeight.ToString() | Set-Content -LiteralPath '" + tmp.absolutePath + "' -Encoding ascii"
                    val pb = ProcessBuilder("powershell", "-NoProfile", "-Command", cmd)
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT)
                    pb.redirectError(ProcessBuilder.Redirect.DISCARD)
                    pb.start().waitFor()
                    if (tmp.exists()) {
                        val parts = tmp.readText().trim().split(Regex("\\s+"))
                        val w = parts.getOrNull(0)?.toIntOrNull()
                        val h = parts.getOrNull(1)?.toIntOrNull()
                        if (w != null && h != null && w in 10..500 && h in 5..300) return w to h
                    }
                } else {
                    val o = ProcessBuilder("sh", "-c", "stty size < /dev/tty 2>/dev/null")
                        .redirectErrorStream(true).start().inputStream.bufferedReader().readText().trim()
                    val parts = o.split(Regex("\\s+"))
                    val h = parts.getOrNull(0)?.toIntOrNull()
                    val w = parts.getOrNull(1)?.toIntOrNull()
                    if (w != null && h != null) return w to h
                }
            } catch (_: Exception) {}
            return 72 to 24
        }

        private fun looksLikeHex(s: String): Boolean {
            val h = s.removePrefix("#")
            return (h.length == 3 || h.length == 6) && h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
        }

        /**
         * A key written straight onto the command line is readable for as long as
         * the process runs: on Linux every local account can read /proc/<pid>/cmdline,
         * and on every platform it lands in the shell history. `-` takes it from
         * standard input instead. Passing it inline still works and still warns,
         * because for an interactive one-off it is a reasonable trade the user
         * should simply be aware of.
         */
        private fun authKeyFromArg(raw: String): String {
            if (raw == "-") {
                val line = readLine()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: parseError("--auth-key -: no key on standard input")
                return line
            }
            System.err.println(
                "Warning: this key is visible in the process list while wfas runs, and is now in " +
                    "your shell history. Prefer --auth-key - (reads standard input), " +
                    "--auth-key-file <path>, or ${SettingsRepository.ENV_AUTH_KEY}."
            )
            return raw
        }

        private fun authKeyFromFile(path: String): String {
            val f = java.io.File(path)
            if (!f.isFile) parseError("--auth-key-file: cannot read $path")
            val line = runCatching { f.readLines().firstOrNull { it.isNotBlank() } }.getOrNull()?.trim()
            return line?.takeIf { it.isNotEmpty() } ?: parseError("--auth-key-file: $path holds no key")
        }

        private fun nextArg(args: Array<String>, i: Int, flag: String): String? =
            args.getOrNull(i + 1)?.takeIf { !it.startsWith("--") && it != "control" }

        private fun nextInt(args: Array<String>, i: Int, flag: String, min: Int, max: Int): Int {
            val raw = args.getOrNull(i + 1) ?: parseError("$flag requires a numeric value")
            val n   = raw.toIntOrNull()      ?: parseError("$flag requires a number, got '$raw'")
            if (n < min || n > max) parseError("$flag value $n is out of range ($min-$max)")
            return n
        }

        @Volatile private var jsonRequested = false

        private fun parseError(msg: String): Nothing {
            if (jsonRequested) {
                CliJson.line("status" to "error", "error" to "usage", "message" to msg, "exit" to ExitCode.USAGE_ERROR)
            } else {
                System.err.println("wfas: $msg")
                System.err.println("Run 'wfas --help' for usage.")
            }
            kotlin.system.exitProcess(ExitCode.USAGE_ERROR)
        }
    }
}