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
 * --------------------------------------------------------------------------
 * CliGrammarCheck.kt
 *
 * The command line grammar of 2.0: what each command reads, and what a 1.x
 * command line is told. A wrong command line ends the process, so the errors
 * themselves are checked through the functions that word them; what must hold
 * is that a 1.x spelling gets its exact replacement, and that a word which
 * never existed gets no 1.x hint at all.
 */

private fun cli(vararg a: String) = CliArgs.parse(arrayOf(*a))

fun cliGrammarChecks() {
    println("== wfas 2.0: commands ==")

    cli("server").let {
        eq("server", it.runMode, RunMode.CLI_SERVER)
        check("server: no multicast by default", !it.multicast)
    }
    cli("server", "--rtp").let {
        check("--rtp turns multicast on", it.multicast)
        check("...and says it was implied", it.multicastImplied)
    }
    check("--multicast asked is not 'implied'", !cli("server", "--multicast", "--rtp").multicastImplied)
    // What runCliServer makes of it (ServerDelivery, issue #7): with WFAS v3 the
    // implied multicast is taken back; with v2 it stays.
    cli("server", "--http").let {
        val chosen = it.multicast && !it.multicastImplied
        check("wfas server --http with v3: unicast", !ServerDelivery.multicast(chosen, true, it.rtp, it.http, it.dlna, it.snapcast))
        check("wfas server --http with v2: multicast", ServerDelivery.multicast(chosen, false, it.rtp, it.http, it.dlna, it.snapcast))
    }
    cli("server", "--multicast", "--http").let {
        val chosen = it.multicast && !it.multicastImplied
        check("wfas server --multicast --http with v3: multicast", ServerDelivery.multicast(chosen, true, it.rtp, it.http, it.dlna, it.snapcast))
    }
    cli("server", "--v2", "--port", "9500", "--hear-local", "--wifi", "auto").let {
        check("--v2", it.legacyV2)
        eq("--port", it.port, 9500)
        eq("--hear-local keeps the speakers on", it.muteRender, false)
        eq("--wifi auto", it.wfasMode, WfasPolicy.MODE_OFF_ON_USB)
    }
    eq("--wifi on", cli("server", "--wifi", "on").wfasMode, WfasPolicy.MODE_ALWAYS)
    eq("--wifi off", cli("server", "--wifi", "off").wfasMode, WfasPolicy.MODE_OFF)
    eq("server --latency is the v3 latency", cli("server", "--latency", "40").latency, 40)
    eq("server --mic-routing", cli("server", "--mic-routing", "virtual").micRouting, MicRoutingMode.VIRTUAL_MIC)
    check("a server does not take the microphone unless asked", cli("server").micRouting == MicRoutingMode.OFF)
    eq("-4", cli("server", "-4").ipFamily, NetAddr.Family.V4)
    eq("--ipv6", cli("server", "--ipv6").ipFamily, NetAddr.Family.V6)
    eq("snapcast offset -4 is an offset, not IPv4", (cli("snapcast", "offset", "kitchen", "-4").snapCmd as SnapCommand.Latency).ms, -4)
    eq("...and leaves the family alone", cli("snapcast", "offset", "kitchen", "-4").ipFamily, NetAddr.Family.AUTO)
    eq("--usb-buffer implies --usb", cli("server", "--usb-buffer", "10").usb, true)
    check("--qr asks for key and encryption", cli("server", "--v2", "--qr").let { it.encrypt && it.authMode == "KEY" })

    cli("client", "Office", "--buffer", "60").let {
        eq("client", it.runMode, RunMode.CLI_CLIENT)
        eq("client: the server is an argument", it.serverIp, "Office")
        eq("--buffer", it.latency, 60)
    }
    eq("client by number", cli("client", "#2").serverIp, "#2")
    eq("client by plain number", cli("client", "2").serverIp, "2")
    eq("client 'last'", cli("client", "last").serverIp, "last")
    check("client --mic sends the microphone", cli("client", "--mic").mic)

    cli("gui").let {
        eq("gui", it.runMode, RunMode.GUI)
        check("gui typed: the window is shown", it.guiExplicit)
        eq("gui alone starts nothing", it.guiInitMode, null)
    }
    eq("gui server", cli("gui", "server").guiInitMode, "server")
    cli("gui", "client", "Office").let {
        eq("gui client", it.guiInitMode, "client")
        eq("gui client: server", it.serverIp, "Office")
    }
    eq("gui --tray off", cli("gui", "--tray", "off").trayMode, LinuxTray.MODE_OFF)
    check("--tray off is the old --no-tray", cli("gui", "--tray", "off").noTray)

    cli("monitor", "rainbow", "--groove", "hard").let {
        eq("monitor", it.runMode, RunMode.CLI_MONITOR)
        check("monitor draws", it.viz)
        eq("monitor theme", it.vizTheme, "rainbow")
        eq("monitor groove", it.groove, 1.5f)
    }
    eq("--viz theme on a client", cli("client", "--viz", "#1e88e5").vizTheme, "#1e88e5")
    check("--viz without a theme", cli("client", "--viz").let { it.viz && it.vizTheme == null })

    println("== wfas 2.0: pairing commands ==")

    eq("pair with a code", (cli("pair", "ABCD-1234").v3Cmd as V3Command.Pair).code, "ABCD-1234")
    eq("pair from stdin", (cli("pair", "-").v3Cmd as V3Command.Pair).code, "-")
    check("pair --pin", cli("pair", "--pin").v3Pin)
    check("invite", cli("invite").v3Cmd is V3Command.Invite)
    check("invite --no-ask", cli("invite", "--no-ask").v3NoAsk)
    check("pairings", cli("pairings").v3Cmd is V3Command.Status)
    check("protocol alone shows the state", cli("protocol").v3Cmd is V3Command.Status)
    eq("protocol v2", (cli("protocol", "v2", "--yes").v3Cmd as V3Command.Use).protocol, Wfas3Settings.PROTOCOL_V2)
    check("protocol --yes", cli("protocol", "v2", "--yes").v3Yes)
    eq("find --timeout", cli("find", "--timeout", "2").v3TimeoutSec, 2)
    eq("unpair #n", (cli("unpair", "#2").v3Cmd as V3Command.Remove).target, "#2")
    eq("name", (cli("name", "Studio").v3Cmd as V3Command.Name).name, "Studio")
    check("reset-keys", cli("reset-keys", "--yes").v3Cmd is V3Command.Reset)
    check("doctor", cli("doctor").v3Cmd is V3Command.Doctor)

    println("== wfas 2.0: v2, devices, control, config, dlna ==")

    check("v2 invite", cli("v2", "invite").pairCmd == PairCommand.Invite(false))
    check("v2 regenerate", cli("v2", "regenerate").pairCmd == PairCommand.Invite(true))
    check("v2 invite --watch", cli("v2", "invite", "--watch").watch)
    cli("v2", "join", "wifiaudio://pair?x=1", "--output", "Loopback").let {
        check("v2 join", it.pairCmd is PairCommand.Connect)
        eq("v2 join plays as a client", it.runMode, RunMode.CLI_CLIENT)
        eq("v2 join takes the client options", it.outputDevice, "Loopback")
    }
    check("v2 inspect", cli("v2", "inspect", "wifiaudio://pair?x=1").pairCmd is PairCommand.Inspect)
    eq("v2 discover", cli("v2", "discover").runMode, RunMode.CLI_DISCOVER)
    check("v2 reference", cli("v2", "reference").printProtocol)
    check("devices", cli("devices").printDevices)
    eq("control --pid", cli("control", "--pid", "1234", "status").controlPid, 1234L)
    check("control list", cli("control", "list").controlCmd is ControlCommand.List)
    eq("control volume", (cli("control", "volume", "50").controlCmd as ControlCommand.Volume).value, 0.5f)
    check("config reset --yes", cli("config", "reset", "--yes").let { it.configCmd is ConfigCommand.Reset && it.v3Yes })
    check("config list --reveal", cli("config", "list", "--reveal").reveal)
    check("dlna discover", cli("dlna", "discover").dlnaCmd is DlnaCommand.Discover)
    eq("dlna add", (cli("dlna", "add", "#1").dlnaCmd as DlnaCommand.Add).target, "#1")
    eq("dlna remove all", (cli("dlna", "remove", "all").dlnaCmd as DlnaCommand.Remove).target, "all")
    check("firewall allow with ports", cli("firewall", "allow", "9090,9091").firewallCmd == FirewallCommand.Allow(listOf(9090, 9091)))
    check("update", cli("update").checkUpdate)
    check("licenses", cli("licenses").printLicenses)
    eq("help with a topic", cli("help", "server").helpTopic, "server")
    eq("--help after a command opens its topic", cli("rtp", "listen", "--help").helpTopic, "receive")
    check("-V", cli("-V").printVersion)
    check("--no-config", cli("server", "--no-config").noConfig)
    check("global options anywhere", cli("--json", "pairings", "--quiet").let { it.json && it.quiet })

    println("== wfas 2.0: what a 1.x command line is told ==")

    fun told(tok: String, scope: String? = null, rest: List<String> = emptyList()): String =
        (if (scope == null) CliMigration.topLevelReplacement(tok, rest) else CliMigration.scopedReplacement(tok, scope))
            ?: CliMigration.topLevelReplacement(tok, rest) ?: ""

    check("--server -> wfas server", told("--server").contains("'wfas server'"))
    check("--mode discover -> v2 discover", told("--mode", rest = listOf("discover")).contains("wfas v2 discover"))
    check("--connect X -> wfas client X", told("--connect", rest = listOf("Office")).contains("wfas client Office"))
    check("--legacy-v2 -> --v2", told("--legacy-v2", "server").contains("'--v2'"))
    check("--no-mute-render -> --hear-local", told("--no-mute-render", "server").contains("--hear-local"))
    check("--wfas-mode -> --wifi with the values", told("--wfas-mode", "server").let { it.contains("--wifi") && it.contains("not-on-usb -> auto") })
    check("client --latency -> --buffer", told("--latency", "client").contains("--buffer"))
    check("rtp --latency -> --buffer", told("--latency", "rtp listen").contains("--buffer"))
    check("snapcast --latency -> --offset", told("--latency", "snapcast listen").contains("--offset"))
    check("rtp --rtp-address -> --address", told("--rtp-address", "rtp listen").contains("'--address'"))
    check("snapcast --snap-host -> --host", told("--snap-host", "snapcast listen").contains("'--host'"))
    check("--from-config -> settings load always", told("--from-config").contains("--no-config"))
    check("-v -> -V", told("-v").contains("-V"))
    check("server --mic -> --mic-routing", told("--mic", "server").contains("--mic-routing"))

    // No false positives: a 1.x name in the wrong place, or a word that never
    // existed, gets no 1.x message.
    eq("--rtp-address outside rtp: no 1.x message", CliMigration.scopedReplacement("--rtp-address", "server"), null)
    eq("--snap-host outside snapcast: no 1.x message", CliMigration.scopedReplacement("--snap-host", "rtp listen"), null)
    eq("a client --mic is not a 1.x change", CliMigration.scopedReplacement("--mic", "client"), null)
    eq("a word that never existed", CliMigration.topLevelReplacement("--frobnicate", emptyList()), null)
    eq("...nor in a command", CliMigration.scopedReplacement("--frobnicate", "server"), null)

    println("== wfas 2.0: did you mean ==")

    val serverOpts = CliGrammar.SERVER.flatMap { it.names }
    CliMigration.suggestion("--legacy", serverOpts).let {
        check("--legacy names --legacy-engine", it?.contains("'--legacy-engine'") == true, "$it")
        check("...and the new name of --legacy-v2", it?.contains("'--v2' (formerly '--legacy-v2')") == true, "$it")
    }
    eq("a typo gets the one close option", CliMigration.suggestion("--multicats", serverOpts), "Did you mean '--multicast'?")
    eq("nothing close: no suggestion", CliMigration.suggestion("--zzzzzzzz", serverOpts), null)
    eq("too short to guess", CliMigration.suggestion("--po", serverOpts), null)
    val clientOpts = CliGrammar.CLIENT.flatMap { it.names }
    eq("an option of another command is not suggested", CliMigration.suggestion("--rtp", clientOpts), null)

    println("== wfas 2.0: the help documents the parser ==")

    val missing = CliHelpCoverage.missingTokens()
    val stale = CliHelpCoverage.staleTokens()
    check("every option of the parser is in the help", missing.isEmpty(), missing.sorted().toString())
    check("every option in the help is accepted", stale.isEmpty(), stale.sorted().toString())
}
