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

/**
 * A run from the terminal uses the saved settings, the same file as the window
 * (or the one --config names), and an option written on the command line wins
 * over the file. With --no-config the "saved settings" are the defaults, as
 * SettingsRepository hands them out for that run.
 *
 * Some settings are read where they are used (audio format, WFAS v3 stream,
 * USB, Wi-Fi with the cable, local playback, persist). These are the ones the
 * command line also sets, so each entry names its option, and an option given
 * explicitly is left alone.
 *
 * Server-side settings (protocols, multicast, microphone return, WFAS v2
 * security) are taken only for a server: a client has nothing to do with them.
 */
object CliSavedSettings {

    /** The settings a terminal run takes from the file, as config keys, for the help text. */
    val KEYS: List<String> = listOf(
        "net.streamingPort", "net.micPort", "net.interface", "app.useNativeEngine",
        "server.lastMulticastMode", "server.rtpEnabled", "net.rtpPort",
        "server.httpEnabled", "net.httpPort", "server.httpSafariMode",
        "server.dlnaEnabled", "net.dlnaPort", "server.dlnaFormat",
        "server.snapcastEnabled", "net.snapcastPort", "net.snapcastControlPort",
        "server.snapcastCodec", "server.snapcastChunkMs", "server.snapcastBufferMs",
        "server.snapcastStreamName", "net.micRoutingMode",
        "security.mode", "security.encryptionEnabled", "security.qrPairing"
    )

    fun apply(args: CliArgs, s: AllSettings): CliArgs {
        fun given(vararg flags: String) = flags.any { it in args.explicitFlags }
        val a = s.app
        var r = args

        if (!given("--port")) s.streamingPort.toIntOrNull()?.let { r = r.copy(port = it) }
        if (!given("--mic-port")) s.micPort.toIntOrNull()?.let { r = r.copy(micPort = it) }
        if (!given("--interface")) r = r.copy(networkIface = a.networkInterface)
        if (!given("--legacy-engine")) r = r.copy(useNativeEngine = a.useNativeEngine)

        if (r.runMode != RunMode.CLI_SERVER) return r

        if (!given("--multicast")) r = r.copy(multicast = a.lastMulticastMode)
        if (!given("--rtp")) r = r.copy(rtp = a.rtpEnabled)
        if (!given("--rtp-port")) a.rtpPort.toIntOrNull()?.let { r = r.copy(rtpPort = it) }
        if (!given("--http")) r = r.copy(http = a.httpEnabled)
        if (!given("--http-port")) a.httpPort.toIntOrNull()?.let { r = r.copy(httpPort = it) }
        if (!given("--http-safari")) r = r.copy(httpSafari = a.httpSafariMode)
        if (!given("--dlna")) r = r.copy(dlna = a.dlnaEnabled)
        if (!given("--dlna-port")) a.dlnaPort.toIntOrNull()?.let { r = r.copy(dlnaPort = it) }
        if (!given("--dlna-format")) r = r.copy(dlnaFormat = a.dlnaFormat)
        if (!given("--snapcast")) r = r.copy(snapcast = a.snapcastEnabled)
        if (!given("--snapcast-port")) a.snapcastPort.toIntOrNull()?.let { r = r.copy(snapcastPort = it) }
        if (!given("--snapcast-control-port")) a.snapcastControlPort.toIntOrNull()?.let { r = r.copy(snapcastControlPort = it) }
        if (!given("--snapcast-codec")) r = r.copy(snapcastCodec = a.snapcastCodec)
        if (!given("--snapcast-chunk")) r = r.copy(snapcastChunkMs = a.snapcastChunkMs)
        if (!given("--snapcast-buffer")) r = r.copy(snapcastBufferMs = a.snapcastBufferMs)
        if (!given("--snapcast-name")) r = r.copy(snapcastStreamName = a.snapcastStreamName)
        if (!given("--mic-routing")) r = r.copy(micRouting = MicRoutingMode.fromStringSafe(s.micRoutingMode))

        // WFAS v2 security as a whole, and only if no security option was given:
        // a mode from the file and a key from the command line would not belong
        // together. A WFAS v3 run has no use for it (pairing is its security),
        // and loading it there would ask for a v2 key nobody needs.
        val v2Run = !Wfas3Settings.isV3(a) || args.legacyV2
        if (v2Run && !given("--auth-mode", "--auth-key", "--auth-key-file", "--encrypt", "--qr")) {
            val mode = SecurityMode.fromStringSafe(a.securityMode)
            r = if (mode.requiresKey && a.qrPairingEnabled) {
                // QR pairing: as in the window, a key is made for this run.
                r.copy(qr = true, authMode = SecurityMode.KEY.name, encrypt = true)
            } else {
                r.copy(authMode = mode.name, encrypt = mode.requiresKey && a.encryptionEnabled)
            }
        }
        return r
    }
}
