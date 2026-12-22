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
 * CliReceiveCheck.kt
 *
 * The receiving side of the CLI: 'wfas rtp ...' and 'wfas snapcast ...'.
 *
 * What can be tested without a network is tested here: how command lines are
 * read, how a source is recognised from the way it is written, and how the
 * client or group the user named is found. The rest - sockets, mDNS, control
 * channel - has its own checks elsewhere.
 *
 * Wrong arguments cannot be tested from here: the parser exits the process, as
 * it should. This checks that the right lines are understood correctly, which
 * is the other half of the same problem.
 */

import java.io.File

private fun args(vararg a: String) = CliArgs.parse(arrayOf(*a))

private val SAMPLE_SDP = """
v=0
o=- 0 0 IN IP4 192.168.1.5
s=Lounge
c=IN IP4 239.255.0.1/4
t=0 0
m=audio 9200 RTP/AVP 96
a=rtpmap:96 L16/44100/2
a=recvonly
""".trimIndent()

fun cliReceiveChecks() {
    println("== wfas rtp: reading the command line ==")

    args("rtp", "listen").let {
        check("listen verb", it.rtpCmd is RtpCommand.Listen)
        eq("RTP receive mode", it.runMode, RunMode.CLI_RTP)
        eq("no source given", it.rtpSpec, null)
    }
    eq("positional source", args("rtp", "listen", "stream.sdp").rtpSpec, "stream.sdp")
    eq("SDP from standard input", args("rtp", "listen", "-").rtpSpec, "-")
    check("inspect", args("rtp", "inspect", "x.sdp").rtpCmd is RtpCommand.Inspect)
    eq("inspect keeps the source", args("rtp", "inspect", "x.sdp").rtpSpec, "x.sdp")
    check("sdp", args("rtp", "sdp").rtpCmd is RtpCommand.Sdp)
    check("sources", args("rtp", "sources").rtpCmd is RtpCommand.Sources)
    eq("save with a name", (args("rtp", "save", "home").rtpCmd as RtpCommand.Save).name, "home")
    eq("save without a name", (args("rtp", "save").rtpCmd as RtpCommand.Save).name, null)
    // 'save' takes a name, not a source: what follows must not land in the
    // wrong field.
    eq("save does not take the source", args("rtp", "save", "home").rtpSpec, null)
    eq("forget by index", (args("rtp", "forget", "#2").rtpCmd as RtpCommand.Forget).target, "#2")
    eq("forget all", (args("rtp", "forget", "all").rtpCmd as RtpCommand.Forget).target, "all")

    // Inside 'wfas rtp' the options have no prefix: --port is the RTP port.
    args("rtp", "listen", "--address", "239.1.2.3", "--port", "9200",
         "--codec", "opus", "--rate", "44100", "--channels", "1",
         "--payload", "97", "--name", "Kitchen", "--buffer", "80").let {
        eq("address", it.rtpAddress, "239.1.2.3")
        eq("port", it.rtpPort, 9200)
        check("port written by hand", it.rtpPortExplicit)
        eq("codec", it.rtpCodec, "opus")
        eq("sample rate", it.rtpRate, 44100)
        eq("channels", it.rtpChannels, 1)
        eq("payload", it.rtpPayload, 97)
        eq("name", it.rtpName, "Kitchen")
        eq("buffer", it.latency, 80)
        check("the options are recorded as typed", it.given("--port") && it.given("--buffer"))
    }
    check("without --port the port is not explicit", !args("rtp", "listen").rtpPortExplicit)

    println("== wfas rtp: recognising the address ==")

    RtpCli.parseEndpoint("239.255.0.1:9094", 9094)!!.let {
        eq("host and port", it.address, "239.255.0.1")
        eq("port read", it.port, 9094)
        check("multicast recognised", it.isMulticast)
    }
    RtpCli.parseEndpoint(":9100", 9094)!!.let {
        eq("port only: no address", it.address, "")
        eq("port only: port", it.port, 9100)
        check("port only: not multicast", !it.isMulticast)
    }
    eq("bare number = port", RtpCli.parseEndpoint("9100", 9094)!!.port, 9100)
    RtpCli.parseEndpoint("[fe80::1]:9000", 9094)!!.let {
        eq("IPv6 in brackets", it.address, "fe80::1")
        eq("IPv6: port outside the brackets", it.port, 9000)
    }
    // An IPv6 address without brackets is full of colons: splitting it on the
    // last one would give a mangled address and a made-up port.
    RtpCli.parseEndpoint("ff02::5", 9094)!!.let {
        eq("bare IPv6 stays whole", it.address, "ff02::5")
        eq("bare IPv6: default port", it.port, 9094)
        check("IPv6 multicast recognised", it.isMulticast)
    }
    RtpCli.parseEndpoint("lounge.local", 9094)!!.let {
        eq("host name", it.address, "lounge.local")
        eq("host name: default port", it.port, 9094)
    }

    println("== wfas rtp: saved sources ==")

    val sources = listOf(
        RtpSource(name = "Lounge", address = "239.255.0.1", port = 9094),
        RtpSource(name = "Kitchen",  address = "239.255.0.2", port = 9095),
        RtpSource(name = "Kitchen two", address = "239.255.0.3", port = 9096)
    )
    eq("by index", RtpCli.savedByRef("#2", sources)?.name, "Kitchen")
    eq("by exact name", RtpCli.savedByRef("lounge", sources)?.name, "Lounge")
    eq("by address", RtpCli.savedByRef("239.255.0.3:9096", sources)?.name, "Kitchen two")
    eq("unique fragment", RtpCli.savedByRef("Loun", sources)?.name, "Lounge")
    // "Kitchen" is also the start of "Kitchen two": the exact name wins, the
    // ambiguous fragment does not.
    eq("exact name beats the fragment", RtpCli.savedByRef("Kitchen", sources)?.name, "Kitchen")
    eq("ambiguous fragment picks nothing", RtpCli.savedByRef("kit", sources), null)
    eq("index past the list", RtpCli.savedByRef("#9", sources), null)
    // A plain number: '#2' unquoted is a shell comment (bash, zsh, fish, PowerShell).
    eq("by plain number", RtpCli.savedByRef("2", sources)?.name, "Kitchen")
    eq("plain number past the list", RtpCli.savedByRef("9", sources), null)
    eq("a source called 2 wins over the number",
        RtpCli.savedByRef("2", sources + RtpSource(name = "2", address = "239.255.0.4", port = 9097))?.name, "2")
    eq("selector: 2", CliSelector.number("2"), 2)
    eq("selector: #2", CliSelector.number("#2"), 2)
    eq("selector: 0 is none", CliSelector.number("0"), null)
    eq("selector: 2a is none", CliSelector.number("2a"), null)
    eq("selector: empty is none", CliSelector.number("#"), null)
    eq("empty list", RtpCli.savedByRef("x", emptyList()), null)

    println("== wfas rtp: from the SDP file to the source ==")

    val sdpFile = File.createTempFile("wfas_check_", ".sdp").apply {
        writeText(SAMPLE_SDP); deleteOnExit()
    }
    when (val r = RtpCli.resolve(args("rtp", "listen", sdpFile.absolutePath))) {
        is RtpCli.Resolution.Ok -> {
            eq("name from the session", r.source.name, "Lounge")
            eq("address from c=", r.source.address, "239.255.0.1")
            eq("port from m=audio", r.source.port, 9200)
            eq("codec from rtpmap", r.source.encoding, "L16")
            eq("sample rate from rtpmap", r.source.sampleRate, 44100)
            eq("channels from rtpmap", r.source.channels, 2)
            eq("payload from m=audio", r.source.payloadType, 96)
            check("native path for L16", r.source.isNativePcm)
            check("SDP kept", r.source.sdpText != null)
        }
        is RtpCli.Resolution.Fail -> check("the sample SDP is read", false, r.message)
    }
    // Flags have the last word even over an SDP: that is what lets the same
    // descriptor be used again on another port.
    when (val r = RtpCli.resolve(args("rtp", "listen", sdpFile.absolutePath, "--port", "9300"))) {
        is RtpCli.Resolution.Ok -> eq("the flag overrides the SDP", r.source.port, 9300)
        is RtpCli.Resolution.Fail -> check("port override", false, r.message)
    }
    when (val r = RtpCli.resolve(args("rtp", "listen", "/does/not/exist/x.sdp"))) {
        is RtpCli.Resolution.Fail -> check("missing file refused", true)
        is RtpCli.Resolution.Ok -> check("missing file refused", false)
    }

    println("== wfas snapcast: reading the command line ==")

    args("snapcast", "listen").let {
        check("listen verb", it.snapCmd is SnapCommand.Listen)
        eq("Snapcast client mode", it.runMode, RunMode.CLI_SNAPCAST)
        eq("no server given", it.snapSpec, null)
    }
    eq("listen with a server", args("snapcast", "listen", "192.168.1.10").snapSpec, "192.168.1.10")
    check("discover", args("snapcast", "discover").snapCmd is SnapCommand.Discover)
    check("status", args("snapcast", "status").snapCmd is SnapCommand.Status)
    check("clients", args("snapcast", "clients").snapCmd is SnapCommand.Clients)
    check("groups", args("snapcast", "groups").snapCmd is SnapCommand.Groups)
    check("streams", args("snapcast", "streams").snapCmd is SnapCommand.Streams)
    check("servers", args("snapcast", "servers").snapCmd is SnapCommand.Servers)

    (args("snapcast", "volume", "kitchen", "40").snapCmd as SnapCommand.Volume).let {
        eq("volume: client", it.client, "kitchen")
        eq("volume: percent", it.percent, 40)
    }
    (args("snapcast", "mute", "#2").snapCmd as SnapCommand.Mute).let {
        eq("mute: client", it.client, "#2")
        check("mute sets true", it.muted)
    }
    check("unmute sets false", !(args("snapcast", "unmute", "x").snapCmd as SnapCommand.Mute).muted)
    // A negative offset starts with a dash: it must be read as a value, not
    // taken for an option.
    (args("snapcast", "offset", "kitchen", "-50").snapCmd as SnapCommand.Latency).let {
        eq("offset: client", it.client, "kitchen")
        eq("negative offset", it.ms, -50)
    }
    eq("--offset of this client, negative", args("snapcast", "listen", "--offset", "-30").latency, -30)
    (args("snapcast", "rename", "#1", "Lounge").snapCmd as SnapCommand.Rename).let {
        eq("rename: client", it.client, "#1")
        eq("rename: name", it.name, "Lounge")
    }
    (args("snapcast", "group-mute", "Lounge").snapCmd as SnapCommand.GroupMute).let {
        eq("group-mute: group", it.group, "Lounge")
        check("group-mute mutes", it.muted)
    }
    check("group-unmute unmutes", !(args("snapcast", "group-unmute", "g").snapCmd as SnapCommand.GroupMute).muted)
    (args("snapcast", "group-rename", "g", "Upstairs").snapCmd as SnapCommand.GroupRename).let {
        eq("group-rename: name", it.name, "Upstairs")
    }
    (args("snapcast", "group-stream", "g", "default").snapCmd as SnapCommand.GroupStream).let {
        eq("group-stream: stream", it.stream, "default")
    }
    (args("snapcast", "move", "kitchen", "Lounge").snapCmd as SnapCommand.Move).let {
        eq("move: client", it.client, "kitchen")
        eq("move: group", it.group, "Lounge")
    }
    eq("split", (args("snapcast", "split", "kitchen").snapCmd as SnapCommand.Split).client, "kitchen")
    eq("forget", (args("snapcast", "forget", "#1").snapCmd as SnapCommand.Forget).target, "#1")
    eq("save with a name", (args("snapcast", "save", "home").snapCmd as SnapCommand.Save).name, "home")
    eq("save does not take the server", args("snapcast", "save", "home").snapSpec, null)

    args("snapcast", "listen", "--host", "192.168.1.10", "--port", "1800",
         "--control-port", "1801", "--name", "Studio", "--id", "abc").let {
        eq("host", it.snapHost, "192.168.1.10")
        eq("audio port", it.snapPort, 1800)
        eq("control port", it.snapControlPortCli, 1801)
        eq("announced name", it.snapClientName, "Studio")
        eq("identifier", it.snapClientId, "abc")
    }
    check("--watch allowed on status", args("snapcast", "status", "--watch").watch)
    check("--watch allowed on discover", args("snapcast", "discover", "--watch").watch)

    check("mixer", args("snapcast", "mixer").snapCmd is SnapCommand.Mixer)
    eq("the mixer takes a server", args("snapcast", "mixer", "home").snapSpec, "home")
    // The mixer plays like listen does: it must go the same way, or a lovely
    // screen opens and nothing is heard.
    eq("the mixer opens a session that plays",
        args("snapcast", "mixer").runMode, RunMode.CLI_SNAPCAST)
    check("--no-audio makes it a remote control",
        args("snapcast", "mixer", "--no-audio").snapNoAudio)
    check("without --no-audio it plays", !args("snapcast", "mixer").snapNoAudio)

    println("== wfas snapcast: discovery must end ==")

    // The browser loop is all blocking I/O, and it watched the activity of the
    // scope that launched it instead of its own: stop() did not stop it, and
    // whoever waited for the search to end waited for ever. That is exactly
    // what showed as "wfas snapcast discover finds nothing".
    // What it finds here does not matter - it depends on the network - what
    // matters is that it returns.
    val t0 = System.currentTimeMillis()
    val returned = kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeoutOrNull(8000) { SnapcastCli.discover(400, "Auto") } != null
    }
    val elapsed = System.currentTimeMillis() - t0
    check("the mDNS search ends by itself", returned, "the time limit ran out")
    check("and ends quickly", elapsed < 6000, "it took ${elapsed} ms")

    println("== wfas snapcast: pace of the mDNS queries ==")

    // One query per search was a gamble: if that packet or its answer got lost
    // - and multicast does get lost - the search came back empty and it looked
    // as if nobody was on the network. With QUERY_INTERVAL_MS at 5 seconds and
    // a window of 4, there was exactly one attempt.
    val asks = ArrayList<Long>()
    val sch = SnapcastQuerySchedule()
    var t = 0L
    while (t <= SnapcastCli.DISCOVER_MS) {
        if (sch.shouldAsk(t)) asks.add(t)
        t += 10
    }
    check("the first query goes out at once", asks.firstOrNull() == 0L, "asks=$asks")
    check("within the search window it tries several times", asks.size >= 5, "asks=$asks")
    check("the first attempts are close together", (asks.getOrNull(1) ?: 9999L) <= 300L, "asks=$asks")

    // And then it thins out, or it would hammer the network for ever.
    val gaps = ArrayList<Long>()
    val steady = SnapcastQuerySchedule(firstMs = 250L, steadyMs = 1000L)
    var u = 0L
    var last = -1L
    while (u <= 20_000L) {
        if (steady.shouldAsk(u)) { if (last >= 0) gaps.add(u - last); last = u }
        u += 10
    }
    check("the pace settles on the steady value",
        gaps.takeLast(3).isNotEmpty() && gaps.takeLast(3).all { it == 1000L }, "gaps=$gaps")
    check("and grows without stepping back",
        gaps.zipWithNext().all { (a, b) -> b >= a }, "gaps=$gaps")

    // Any word is a valid host name: that is why a hint about the verbs is
    // needed, not a refusal while reading.
    eq("a bare word is a host name", SnapcastCli.parseHost("mixer")?.host, "mixer")
    check("the known verbs include the easiest to get wrong",
        listOf("mixer", "status", "clients", "discover").all { it in SnapcastCli.VERBS })

    println("== wfas snapcast: recognising the server ==")

    SnapcastCli.parseHost("192.168.1.10")!!.let {
        eq("plain host", it.host, "192.168.1.10")
        eq("default audio port", it.streamPort, 1704)
        eq("default control port", it.controlPort, 1705)
    }
    // Off the standard port the convention is "one up", which is better than
    // a fixed 1705 that would have nothing to do with it.
    SnapcastCli.parseHost("192.168.1.10:1800")!!.let {
        eq("chosen audio port", it.streamPort, 1800)
        eq("control deduced", it.controlPort, 1801)
    }
    SnapcastCli.parseHost("[fe80::1]:1704")!!.let {
        eq("IPv6 in brackets", it.host, "fe80::1")
        eq("IPv6: standard port", it.streamPort, 1704)
        eq("IPv6: standard control", it.controlPort, 1705)
    }
    eq("bare IPv6 stays whole", SnapcastCli.parseHost("fe80::1")!!.host, "fe80::1")

    val servers = listOf(
        SnapcastServerRef(name = "Home", host = "192.168.1.10"),
        SnapcastServerRef(name = "Office", host = "192.168.1.20")
    )
    eq("server by index", SnapcastCli.savedByRef("#2", servers)?.name, "Office")
    eq("server by name", SnapcastCli.savedByRef("home", servers)?.name, "Home")
    eq("server by host", SnapcastCli.savedByRef("192.168.1.20", servers)?.name, "Office")
    eq("unknown server", SnapcastCli.savedByRef("junk", servers), null)

    println("== wfas snapcast: which is the client, which is the group ==")

    fun cl(id: String, name: String, ip: String, vol: Int = 50) = SnapClientInfo(
        id = id, name = name, hostName = name.lowercase(), ip = ip,
        connected = true, volumePercent = vol, muted = false, latencyMs = 0
    )
    val lounge   = cl("aa:bb", "Lounge", "192.168.1.31")
    val kitchen  = cl("cc:dd", "Kitchen", "192.168.1.32")
    val kitchen2 = cl("ee:ff", "Kitchen two", "192.168.1.33")
    val status = SnapServerStatus(
        groups = listOf(
            SnapGroupInfo("g1", "Ground floor", false, "default", listOf(lounge, kitchen)),
            SnapGroupInfo("g2", "", false, "default", listOf(kitchen2))
        ),
        streams = listOf(SnapStreamInfo("default", "playing"))
    )

    eq("client by index", SnapcastCli.findClient(status, "#2")?.id, "cc:dd")
    eq("the index runs across groups", SnapcastCli.findClient(status, "#3")?.id, "ee:ff")
    eq("client by id", SnapcastCli.findClient(status, "aa:bb")?.name, "Lounge")
    eq("client by address", SnapcastCli.findClient(status, "192.168.1.33")?.id, "ee:ff")
    eq("client by exact name", SnapcastCli.findClient(status, "kitchen")?.id, "cc:dd")
    eq("unique fragment", SnapcastCli.findClient(status, "loun")?.id, "aa:bb")
    eq("ambiguous fragment picks nothing", SnapcastCli.findClient(status, "kitc"), null)
    eq("missing client", SnapcastCli.findClient(status, "garage"), null)

    eq("group by index", SnapcastCli.findGroup(status, "#1")?.id, "g1")
    eq("group by id", SnapcastCli.findGroup(status, "g2")?.id, "g2")
    eq("group by name", SnapcastCli.findGroup(status, "Ground floor")?.id, "g1")
    eq("group by fragment", SnapcastCli.findGroup(status, "floor")?.id, "g1")
    // A group without a name shows the name of its clients: that name must
    // stay searchable, or the group can no longer be reached.
    eq("group without a name found by its client", SnapcastCli.findGroup(status, "Kitchen two")?.id, "g2")
    eq("missing group", SnapcastCli.findGroup(status, "cellar"), null)
}
