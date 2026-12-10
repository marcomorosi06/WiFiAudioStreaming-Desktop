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

object CliHelpMan {

    private val PREFORMATTED = Regex("\\S {2,}\\S")

    private const val DESCRIPTION =
        "wfas sends the audio of this computer to other devices on the same network, or plays " +
        "theirs. Its own protocol is WFAS v3: devices pair once, only paired devices connect, and " +
        "the audio is always encrypted. That encryption is experimental and must be treated as not " +
        "secure: prefer the USB cable or a network you trust, and see 'wfas notice', which every " +
        "command needs accepted once. WFAS v2, the legacy protocol, stays available for devices " +
        "that do not have v3 yet (--v2 for one run, 'wfas protocol v2' for the device). wfas also " +
        "speaks RTP, HTTP, DLNA and Snapcast, so devices that know nothing about WFAS can play the " +
        "same audio, and it listens to RTP streams and Snapcast servers too.\n" +
        "\n" +
        "Every command line has the form 'wfas <command> [arguments] [options]'; the options belong " +
        "to the command they follow. Every run uses the saved settings, the same ones as the " +
        "desktop application, and an option on the command line wins for that run; --no-config " +
        "ignores them. Launched by a double click wfas opens the application; from a terminal " +
        "with no command it prints a short hint.\n" +
        "\n" +
        "'wfas help' prints an overview, 'wfas help <topic>' one section of this page, and " +
        "'wfas help all' all of it."

    private val EXIT_STATUS = listOf(
        "0" to "Done.",
        "1" to "Usage error, or a confirmation that was not given (--yes missing without a terminal), " +
            "or the security notice not accepted ('wfas notice').",
        "2" to "Not found: no pairing, no server answered, the pairing window or the invite expired, " +
            "no running instance to ask.",
        "3" to "Disconnected: a session that was running ended.",
        "4" to "Resource error: port in use, audio engine not available, storage, audio device.",
        "5" to "Refused by the control channel of a running instance."
    )

    private val NOTES = listOf(
        "WFAS v2 only: a unicast server is bound to the address of its client for the whole " +
        "session, so control messages from any other address are discarded and a third device on " +
        "the network cannot end someone else's session. WFAS v3 authenticates every packet of a " +
        "paired session instead.",

        "The SDP descriptor of 'wfas server --rtp' describes raw 16-bit PCM (L16) over RTP, which " +
        "VLC, ffplay and GStreamer play. With WFAS v3, RTP always goes to its multicast group, and " +
        "the descriptor says so.",

        "No audio is recorded or saved: it is processed in memory while it streams. The privacy " +
        "policy of the project lists everything wfas keeps, and where."
    )

    private val LICENSING = listOf(
        "wfas itself is licensed under the European Union Public Licence (EUPL) version 1.2.",

        "It bundles third-party open-source software. In particular it uses FFmpeg " +
        "(https://ffmpeg.org) for the legacy capture engine and for AAC and Opus encoding, as " +
        "separate shared libraries under the GNU Lesser General Public Licence (LGPL) version 3 " +
        "or later: the build without GPL or non-free components, which the build of wfas checks. " +
        "The FFmpeg native libraries are unmodified and are provided by the JavaCPP Presets " +
        "project (https://github.com/bytedeco/javacpp-presets); their source code is available " +
        "at https://ffmpeg.org/download.html.",

        "The WFAS v3 module (libwfas3) contains the WFAS v3 reference core, HACL*, libcrux " +
        "ML-KEM-768, fiat-crypto and libopus. Other bundled components include JavaCV/JavaCPP, " +
        "JetBrains Compose Multiplatform with Skiko, Kotlin and kotlinx, Ktor, ZXing, Bouncy " +
        "Castle, dorkbox SystemTray, JNA, SLF4J and the Eclipse Temurin Java runtime. Run " +
        "'wfas licenses' for the full attribution list, or see THIRD_PARTY_NOTICES.md in the " +
        "project repository."
    )

    private val FILES = listOf(
        "~/.config/wfas/config.json" to
            "User settings on Linux. Honors XDG_CONFIG_HOME.",
        "~/Library/Application Support/wfas/config.json" to
            "User settings on macOS.",
        "%APPDATA%\\wfas\\config.json" to
            "User settings on Windows.",
        "~/.local/state/wfas/wfas3/" to
            "WFAS v3 keys and pairings on Linux, encrypted; the key is in the Secret Service when " +
            "available. Honors XDG_STATE_HOME.",
        "~/Library/Application Support/wfas/wfas3/" to
            "WFAS v3 keys and pairings on macOS, encrypted with a key kept in the Keychain; " +
            "excluded from Time Machine.",
        "%LOCALAPPDATA%\\wfas\\wfas3\\" to
            "WFAS v3 keys and pairings on Windows, encrypted with a key protected by the user " +
            "account; never in the roaming profile.",
        "\$XDG_RUNTIME_DIR/wfas/wfas-<pid>.port" to
            "Control session file of each running instance (port and a random token, readable " +
            "only by you), deleted on exit. Without XDG_RUNTIME_DIR it is in a private wfas-<user> " +
            "folder of the temporary directory, or in ~/.cache/wfas/run.",
        "/tmp/stream.sdp" to
            "RTP session descriptor of a command line server with RTP on, for external players, " +
            "removed when it stops. In the temporary directory of the system; --sdp-out writes a " +
            "copy where you want it."
    )

    private val SEE_ALSO = listOf(
        "vlc(1)", "ffplay(1)", "gst-launch-1.0(1)", "aplay(1)", "snapclient(1)", "systemctl(1)"
    )

    private fun esc(s: String): String =
        s.replace("\\", "\\e").replace("-", "\\-")

    private fun line(s: String): String {
        val e = esc(s)
        return if (e.startsWith(".") || e.startsWith("'")) "\\&$e" else e
    }

    private fun paragraphs(sb: StringBuilder, text: String) {
        for (para in text.split("\n\n")) {
            if (para.isBlank()) continue
            sb.appendLine(".PP")
            emit(sb, para.trim())
        }
    }

    private fun emit(sb: StringBuilder, text: String) {
        val chunks = ArrayList<Pair<Boolean, MutableList<String>>>()
        for (raw in text.split("\n")) {
            val pre = raw.startsWith(" ") || PREFORMATTED.containsMatchIn(raw)
            if (chunks.isEmpty() || chunks.last().first != pre) chunks.add(pre to ArrayList())
            chunks.last().second.add(raw)
        }
        for ((pre, rows) in chunks) {
            if (pre) {
                sb.appendLine(".RS 2")
                sb.appendLine(".nf")
                rows.forEach { sb.appendLine(line(it)) }
                sb.appendLine(".fi")
                sb.appendLine(".RE")
            } else {
                val joined = rows.joinToString(" ").trim()
                if (joined.isNotEmpty()) sb.appendLine(line(joined))
            }
        }
    }

    fun render(version: String, date: String): String {
        val sb = StringBuilder()
        sb.appendLine(".\\\" Generated by 'gradlew generateMan' from CliHelpModel.kt. Do not edit by hand.")
        sb.appendLine(".\\\" Copyright (c) 2026 Marco Morosi. Licensed under EUPL\\-1.2.")
        sb.appendLine(".TH WFAS 1 \"$date\" \"$version\" \"WiFi Audio Streaming\"")

        sb.appendLine(".SH NAME")
        sb.appendLine("wfas \\- " + esc(CliHelpModel.TAGLINE.removeSuffix(".").lowercase()))

        sb.appendLine(".SH SYNOPSIS")
        CliHelpModel.SYNOPSIS.forEachIndexed { i, s ->
            if (i > 0) sb.appendLine(".br")
            sb.appendLine(".B " + esc(s.substringBefore(' ')))
            sb.appendLine(esc(s.substringAfter(' ', "")))
        }

        sb.appendLine(".SH DESCRIPTION")
        paragraphs(sb, DESCRIPTION)

        sb.appendLine(".SH TOPICS")
        sb.appendLine("Each section below is also printed on its own by " +
            esc("'wfas help <topic>'") + ".")
        for (t in CliHelpModel.topics) {
            sb.appendLine(".TP")
            sb.appendLine(".B " + esc(t.key))
            sb.appendLine(esc(t.title + " - " + t.tagline))
        }

        for (t in CliHelpModel.topics) {
            sb.appendLine(".SH " + t.title.uppercase())
            t.intro?.let { emit(sb, it) }
            for (b in t.blocks) {
                b.heading?.let { sb.appendLine(".SS " + esc(it)) }
                b.intro?.let { sb.appendLine(".PP"); emit(sb, it) }
                for (e in b.entries) {
                    sb.appendLine(".TP")
                    sb.appendLine(".B " + esc(e.syntax))
                    emit(sb, e.brief)
                    e.default?.let { sb.appendLine(".br"); sb.appendLine("Default: " + esc(it) + ".") }
                    e.detail?.let { sb.appendLine(".RS"); sb.appendLine(".PP"); emit(sb, it); sb.appendLine(".RE") }
                }
                b.outro?.let { sb.appendLine(".PP"); emit(sb, it) }
            }
            if (t.seeAlso.isNotEmpty()) {
                sb.appendLine(".PP")
                sb.appendLine("See also: " + esc(t.seeAlso.joinToString(", ") { "wfas help $it" }) + ".")
            }
        }

        sb.appendLine(".SH EXAMPLES")
        for (t in CliHelpModel.topics) {
            if (t.examples.isEmpty()) continue
            sb.appendLine(".SS " + esc(t.title))
            for ((cmd, note) in t.examples) {
                sb.appendLine(".TP")
                sb.appendLine(".B " + esc(cmd))
                sb.appendLine(esc(note.replaceFirstChar { it.uppercase() }) + ".")
            }
        }

        sb.appendLine(".SH FILES")
        for ((path, meaning) in FILES) {
            sb.appendLine(".TP")
            sb.appendLine(".I " + esc(path))
            emit(sb, meaning)
        }
        sb.appendLine(".PP")
        sb.appendLine(esc("The settings file is a single JSON document shared by the command line " +
            "and the application. Inspect or edit it with 'wfas config', use another one with " +
            "--config, ignore it with --no-config, or run 'wfas config path' to print the exact " +
            "path on this system."))

        sb.appendLine(".SH ENVIRONMENT")
        for ((name, meaning) in CliHelpModel.ENVIRONMENT) {
            sb.appendLine(".TP")
            sb.appendLine(".B " + esc(name))
            emit(sb, meaning)
        }

        sb.appendLine(".SH EXIT STATUS")
        for ((code, meaning) in EXIT_STATUS) {
            sb.appendLine(".TP")
            sb.appendLine(".B $code")
            sb.appendLine(esc(meaning))
        }

        sb.appendLine(".SH NOTES")
        NOTES.forEachIndexed { i, n -> if (i > 0) sb.appendLine(".PP"); emit(sb, n) }

        sb.appendLine(".SH LICENSING")
        LICENSING.forEachIndexed { i, n -> if (i > 0) sb.appendLine(".PP"); emit(sb, n) }

        sb.appendLine(".SH SEE ALSO")
        SEE_ALSO.forEachIndexed { i, ref ->
            val name = esc(ref.substringBefore('('))
            val sect = ref.substringAfter('(').removeSuffix(")")
            sb.appendLine(".BR $name ($sect)" + if (i < SEE_ALSO.size - 1) "," else "")
        }
        for ((label, url) in CliHelpModel.LINKS) {
            sb.appendLine(".PP")
            sb.appendLine(esc(label) + ":")
            sb.appendLine(".br")
            sb.appendLine(".I " + esc(url))
        }

        sb.appendLine(".SH AUTHOR")
        sb.appendLine("Marco Morosi.")
        sb.appendLine(".br")
        sb.appendLine("Licensed under the European Union Public Licence (EUPL), version 1.2.")
        sb.appendLine(".br")
        sb.appendLine(".I https://joinup.ec.europa.eu/software/page/eupl")

        return sb.toString()
    }
}
