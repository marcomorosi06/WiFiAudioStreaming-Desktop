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
    /** The running instances, with their process number, for --pid. */
    object List   : ControlCommand()
    data class PairInvite(val forceNewKey: Boolean) : ControlCommand()
    data class DeepLink(val uri: String) : ControlCommand()
    /** Show and raise the window of the GUI already running (wfas gui). */
    object Show : ControlCommand()
}

/** The verbs of 'wfas dlna ...': the renderers a server pushes to. */
sealed class DlnaCommand {
    object Discover : DlnaCommand()
    object List     : DlnaCommand()
    data class Add(val target: String)    : DlnaCommand()
    data class Remove(val target: String) : DlnaCommand()
}

data class CliArgs(
    val runMode:         RunMode         = RunMode.CLI_SERVER,
    val guiInitMode:     String?         = null,
    val port:            Int             = 9090,
    val micPort:         Int             = 9092,
    val multicast:       Boolean         = false,
    /** Multicast was turned on by --rtp, --http, --dlna or --snapcast, not asked for. */
    val multicastImplied: Boolean        = false,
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
    /** The output to capture (CaptureDevices): null, the saved one; "auto", the automatic choice. */
    val captureDevice:   String?         = null,
    val persist:         Boolean?        = null,
    val watch:           Boolean         = false,
    val json:            Boolean         = false,
    val quiet:           Boolean         = false,
    val configPath:      String?         = null,
    /** --no-config: this run ignores config.json and never writes it. */
    val noConfig:        Boolean         = false,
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
    /** --pid: which running instance 'wfas control' talks to. */
    val controlPid:      Long?           = null,
    val configCmd:       ConfigCommand?  = null,
    val reveal:          Boolean         = false,
    val firewallCmd:     FirewallCommand? = null,
    val dlnaCmd:         DlnaCommand?    = null,
    val pairCmd:         PairCommand?    = null,
    val v3Cmd:           V3Command?      = null,
    val v3Pin:           Boolean         = false,
    val v3Guest:         Boolean         = false,
    /** pair --one-way: the server may not listen to this computer. */
    val v3OneWay:        Boolean         = false,
    val v3NoAsk:         Boolean         = false,
    val v3Yes:           Boolean         = false,
    val legacyV2:        Boolean         = false,
    /** WFAS v3 stream settings of 'wfas server' for this run only (never saved). */
    val v3Codec:         String?         = null,
    val v3OpusKbps:      Int?            = null,
    val v3OpusFrame:     Int?            = null,
    val v3Sync:          Boolean?        = null,
    /** Print the session counters every N seconds (WFAS v3 server and client). */
    val statsSeconds:    Int?            = null,
    /** How long 'wfas find' waits for the paired servers, in seconds. */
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
    /** 'wfas gui' was typed: the window opens even if set to start in the tray. */
    val guiExplicit:     Boolean         = false,
    val trayMode:        String?         = null,
    val askTimeoutSec:   Int             = 60,
    /**
     * The options written on the command line, by their name: the saved
     * settings fill in everything else (CliSavedSettings), and a notice about
     * an option that does not apply names only what was actually typed.
     */
    val explicitFlags:   Set<String>     = emptySet(),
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
    val authMode:        String          = "OFF",
    val authKey:         String          = "",
    val encrypt:         Boolean         = false,
    val fromInvite:      Boolean         = false,
    val inviteEpoch:     Long?           = null,
) {
    /** Whether [flag] was written on the command line. */
    fun given(vararg flag: String): Boolean = flag.any { it in explicitFlags }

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

        /** The command line grammar lives in CliGrammar.kt. */
        fun parse(args: Array<String>): CliArgs = CliGrammar.parse(args)

        fun printHelp(topic: String? = null, json: Boolean = false) {
            CliHelp.show(topic, json, VERSION)
        }

        fun printBareHint() {
            println("""
WiFi Audio Streaming ${VERSION} - Stream audio over your local network.

  wfas help               all commands and options
  wfas gui                open the desktop app
  wfas server             stream this computer's audio to the paired devices
  wfas client             play the paired server used last
  wfas pair               pair with a server (it shows the code)
            """.trimIndent())
        }

        fun printVersion() {
            println("wfas $VERSION")
        }

        fun printLicenses() {
            // licenses/README.txt: which licence covers which part, with the
            // versions; the texts are in the same folder inside the app.
            val text = LicenceTexts.text("README.txt")
            if (text.isNullOrBlank()) {
                println("Third-party licenses: see THIRD_PARTY_NOTICES.md in the project repository.")
            } else {
                println(text)
            }
        }

        fun printProtocol() {
            val v = NetworkHandler_v1.WFAS_PROTOCOL_VERSION
            println("""
WFAS v2 - the legacy WiFi Audio Streaming protocol, version $v

WFAS v3 is the default protocol: devices pair once, and every stream is
authenticated and encrypted. Its specification:
  ${CliHelpModel.WFAS_V3_SPEC_URL}
What follows is the reference of WFAS v2, kept for the devices that do not
have v3 yet (--v2 for one run, or 'wfas protocol v2').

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

        /**
         * A key written straight onto the command line is readable for as long as
         * the process runs: on Linux every local account can read /proc/<pid>/cmdline,
         * and on every platform it lands in the shell history. `-` takes it from
         * standard input instead. Passing it inline still works and still warns,
         * because for an interactive one-off it is a reasonable trade the user
         * should simply be aware of.
         */
        internal fun authKeyFromArg(raw: String): String {
            if (raw == "-") {
                val line = readLine()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: CliErrors.usage("--auth-key -: no key on standard input", "v2")
                return line
            }
            System.err.println(
                "Warning: this key is visible in the process list while wfas runs, and is now in " +
                    "your shell history. Prefer --auth-key - (reads standard input), " +
                    "--auth-key-file <path>, or ${SettingsRepository.ENV_AUTH_KEY}."
            )
            return raw
        }

        internal fun authKeyFromFile(path: String): String {
            val f = java.io.File(path)
            if (!f.isFile) CliErrors.usage("--auth-key-file: cannot read $path", "v2")
            val line = runCatching { f.readLines().firstOrNull { it.isNotBlank() } }.getOrNull()?.trim()
            return line?.takeIf { it.isNotEmpty() } ?: CliErrors.usage("--auth-key-file: $path holds no key", "v2")
        }

    }
}