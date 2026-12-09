import java.io.ByteArrayOutputStream

/*
 * Checks of the Snapcast client: mDNS discovery, control channel and clock
 * synchronisation.
 *
 * All of these can be tested without a real server: parsing DNS packets and
 * JSON is pure logic, and the estimate of the offset between clocks is checked
 * by simulating known network delays - including the case that matters, where
 * the delays are asymmetric and an average would be wrong.
 */

private var snapFailures = 0

private fun snapCheck(n: String, c: Boolean, d: String = "") {
    if (c) println("  ok   $n")
    else {
        println("  FAIL $n ${if (d.isNotBlank()) "-> $d" else ""}")
        snapFailures++
    }
}

private fun snapEq(n: String, a: Any?, e: Any?) = snapCheck(n, a == e, "actual=$a expected=$e")

/** Builds a realistic mDNS response, with name compression. */
private fun buildSnapMdnsResponse(): Pair<ByteArray, Int> {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, 4, 0, 0, 0, 0))  // 4 answers
    val body = ByteArrayOutputStream()

    val svcName = "_snapcast._tcp.local"
    val instance = "lounge.$svcName"
    val host = "snapbox.local"

    // offset of the service name in the final message: 12-byte header
    val svcOffset = 12
    fun ptrTo(off: Int) = byteArrayOf((0xC0 or (off shr 8)).toByte(), (off and 0xFF).toByte())

    // 1) PTR: _snapcast._tcp.local -> lounge._snapcast._tcp.local
    body.write(SnapcastDns.encodeName(svcName))
    body.write(byteArrayOf(0, 12, 0, 1, 0, 0, 0x11, 0x94.toByte()))
    val instEnc = ByteArrayOutputStream().apply {
        write(6); write("lounge".toByteArray())
        write(ptrTo(svcOffset))            // the rest, compressed
    }.toByteArray()
    body.write(byteArrayOf(0, instEnc.size.toByte()))
    body.write(instEnc)
    val instanceOffset = svcOffset + SnapcastDns.encodeName(svcName).size + 8 + 2

    // 2) SRV for the instance (compressed name), port 1704, target snapbox.local
    body.write(ptrTo(instanceOffset))
    body.write(byteArrayOf(0, 33, 0, 1, 0, 0, 0x11, 0x94.toByte()))
    val srvRd = ByteArrayOutputStream().apply {
        write(byteArrayOf(0, 0, 0, 0))                 // priority, weight
        write(byteArrayOf(0x06, 0xA8.toByte()))        // port 1704
        write(SnapcastDns.encodeName(host))
    }.toByteArray()
    body.write(byteArrayOf(0, srvRd.size.toByte()))
    body.write(srvRd)
    // SRV record starts right after the PTR rdata; the target name follows
    // name pointer (2), type/class/TTL (8), rdlength (2), prio/weight/port (6).
    val hostOffset = instanceOffset + instEnc.size + 2 + 8 + 2 + 6

    // 3) TXT
    body.write(ptrTo(instanceOffset))
    body.write(byteArrayOf(0, 16, 0, 1, 0, 0, 0x11, 0x94.toByte()))
    val txt = ByteArrayOutputStream().apply {
        val e = "version=0.27.0".toByteArray(); write(e.size); write(e)
    }.toByteArray()
    body.write(byteArrayOf(0, txt.size.toByte()))
    body.write(txt)

    // 4) A for snapbox.local (name compressed to the SRV target)
    body.write(ptrTo(hostOffset))
    body.write(byteArrayOf(0, 1, 0, 1, 0, 0, 0, 0x78))
    body.write(byteArrayOf(0, 4))
    body.write(byteArrayOf(192.toByte(), 168.toByte(), 1, 42))

    out.write(body.toByteArray())
    val arr = out.toByteArray()
    return arr to arr.size
}

// A real Server.GetStatus answer of snapserver (0.2x layout).
private const val STATUS = """
{"id":1,"jsonrpc":"2.0","result":{"server":{
  "groups":[
    {"clients":[
      {"config":{"instance":1,"latency":10,"name":"Kitchen","volume":{"muted":false,"percent":74}},
       "connected":true,
       "host":{"arch":"x86_64","ip":"192.168.1.31","mac":"aa:bb:cc:dd:ee:01","name":"kitchen-pi","os":"Raspbian"},
       "id":"aa:bb:cc:dd:ee:01",
       "lastSeen":{"sec":1788900000,"usec":123},
       "snapclient":{"name":"Snapclient","protocolVersion":2,"version":"0.27.0"}},
      {"config":{"instance":1,"latency":0,"name":"","volume":{"muted":true,"percent":30}},
       "connected":false,
       "host":{"arch":"aarch64","ip":"192.168.1.32","mac":"aa:bb:cc:dd:ee:02","name":"bathroom","os":"Android"},
       "id":"aa:bb:cc:dd:ee:02",
       "lastSeen":{"sec":1788899000,"usec":0},
       "snapclient":{"name":"Snapclient","protocolVersion":2,"version":"0.26.0"}}],
     "id":"g-1","muted":false,"name":"Ground floor","stream_id":"Spotify"},
    {"clients":[],"id":"g-2","muted":true,"name":"","stream_id":"default"}],
  "server":{"host":{"arch":"x86_64","ip":"","mac":"","name":"snapbox","os":"Debian"},
            "snapserver":{"controlProtocolVersion":1,"name":"Snapserver","protocolVersion":1,"version":"0.27.0"}},
  "streams":[
    {"id":"Spotify","status":"playing","uri":{"raw":"pipe:///tmp/snapfifo?name=Spotify"}},
    {"id":"default","status":"idle","uri":{"raw":"pipe:///tmp/default"}}]}}}
"""

/** Simulates a TIME exchange with given network delays, in microseconds. */
private fun exchange(sync: SnapcastClockSync, c1: Long, trueOffset: Long, d1: Long, d2: Long) {
    val s1 = c1 + d1 + trueOffset          // arrival at the server, server clock
    val serverLatency = s1 - c1            // what the server puts in the payload
    val s2 = s1                            // immediate answer
    val c2 = c1 + d1 + d2                  // back here, local clock
    sync.update(c1, serverLatency, s2, c2)
}


// Rebuilds exactly what was seen on a real network.
private fun snapRealWorldRecords(): SnapcastDnsRecords = SnapcastDnsRecords(
    pointers = listOf(
        "Pixel 9 Pro._snapcast._tcp.local",
        "Pixel 9 Pro._snapcast-ctrl._tcp.local"
    ),
    services = mapOf(
        // Noise: KDE Connect lives on the same multicast channel.
        "d64c7c3ef3d245ea99c27e6422b49c78._kdeconnect._udp.local" to (1716 to "pixel.local"),
        "dda2a088f63e481ea1a2d7fa3f3b6fa5._kdeconnect._udp.local" to (1716 to "other.local"),
        // The real server, announced as two separate services.
        "Pixel 9 Pro._snapcast._tcp.local"      to (1704 to "pixel.local"),
        "Pixel 9 Pro._snapcast-ctrl._tcp.local" to (1705 to "pixel.local")
    ),
    addresses = mapOf(
        "pixel.local" to "192.168.1.152",
        "other.local" to "192.168.1.205"
    )
)

private fun snapPresentRecords() = SnapcastDnsRecords(
    services = mapOf(
        "Lounge._snapcast._tcp.local"      to (1704 to "box.local"),
        "Lounge._snapcast-ctrl._tcp.local" to (1705 to "box.local")),
    addresses = mapOf("box.local" to "192.168.1.9"))

/** DNS packet with an SRV record at TTL 0: the mDNS goodbye. */
private fun snapGoodbyePacket(): Pair<ByteArray, Int> {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0, 0, 0x84.toByte(), 0, 0, 0, 0, 1, 0, 0, 0, 0))
    out.write(SnapcastDns.encodeName("Lounge._snapcast._tcp.local"))
    out.write(byteArrayOf(0, 33, 0, 1))          // SRV, IN
    out.write(byteArrayOf(0, 0, 0, 0))           // TTL = 0: the goodbye
    val rd = ByteArrayOutputStream().apply {
        write(byteArrayOf(0, 0, 0, 0)); write(byteArrayOf(0x06, 0xA8.toByte()))
        write(SnapcastDns.encodeName("box.local"))
    }.toByteArray()
    out.write(byteArrayOf(0, rd.size.toByte())); out.write(rd)
    val a = out.toByteArray()
    return a to a.size
}

fun snapcastClientChecks() {

    println("== snapcast client: mdns ==")

    val q = SnapcastDns.buildQuery()
    snapCheck("query: query header", q[2].toInt() == 0 && q[5].toInt() == 1)
    snapCheck("query: asks for a PTR", q[q.size - 4].toInt() == 0 && q[q.size - 3].toInt() == 12)
    snapCheck("query: holds the service type",
        String(q, 13, 9) == "_snapcast", String(q, 13, 9))

    val (data, len) = buildSnapMdnsResponse()
    val r = SnapcastDns.parseResponse(data, len)

    snapCheck("PTR read", r.pointers.any { it.startsWith("lounge") }, r.pointers.toString())
    snapEq("instance in plain text", SnapcastDns.instanceLabel(r.pointers.first()), "lounge")
    snapCheck("SRV: port and host", r.services.values.any { it.first == 1704 && it.second == "snapbox.local" },
        r.services.toString())
    snapCheck("A: address resolved", r.addresses.values.contains("192.168.1.42"), r.addresses.toString())
    snapCheck("TXT read", r.texts.values.flatten().any { it.startsWith("version=") }, r.texts.toString())

    // the SRV name must be the full instance name, not "lounge"
    snapCheck("SRV indexed by full instance",
        r.services.keys.any { it == "lounge._snapcast._tcp.local" }, r.services.keys.toString())

    // robustness: no exception on garbage
    snapCheck("truncated packet does not blow up",
        SnapcastDns.parseResponse(data, 20).let { true })
    snapCheck("empty packet does not blow up",
        SnapcastDns.parseResponse(ByteArray(0), 0).pointers.isEmpty())
    snapCheck("inconsistent length does not blow up",
        SnapcastDns.parseResponse(ByteArray(12) { 0xFF.toByte() }, 12).let { true })

    // pointer cycles: it must not loop
    val loop = ByteArray(16)
    loop[12] = 0xC0.toByte(); loop[13] = 12
    snapCheck("pointer cycle broken", SnapcastDns.readName(loop, 12, 16) == null)

    snapEq("label with an encoded space",
        SnapcastDns.instanceLabel("live\\032room._snapcast._tcp.local"), "live room")

    println("== snapcast client: control ==")
    val st = SnapcastControlModel.parseStatus(SnapJson.parse(STATUS))
    snapCheck("status read", st != null)
    st!!
    snapEq("groups", st.groups.size, 2)
    snapEq("server name", st.serverName, "snapbox")
    snapEq("server version", st.serverVersion, "0.27.0")
    snapEq("stream", st.streams.size, 2)
    snapEq("stream playing", st.streams.first { it.id == "Spotify" }.status, "playing")
    snapEq("stream uri", st.streams.first { it.id == "Spotify" }.uri, "pipe:///tmp/snapfifo?name=Spotify")

    val g1 = st.groups.first { it.id == "g-1" }
    snapEq("group name", g1.name, "Ground floor")
    snapEq("group stream", g1.streamId, "Spotify")
    snapEq("clients in the group", g1.clients.size, 2)
    snapCheck("group not muted", !g1.muted)
    snapCheck("second group muted", st.groups.first { it.id == "g-2" }.muted)
    snapEq("group without a name uses a fallback",
        st.groups.first { it.id == "g-2" }.displayName().isNotBlank(), true)

    val kitchen = st.client("aa:bb:cc:dd:ee:01")!!
    snapEq("client name", kitchen.displayName(), "Kitchen")
    snapEq("volume", kitchen.volumePercent, 74)
    snapCheck("not muted", !kitchen.muted)
    snapEq("latency", kitchen.latencyMs, 10)
    snapCheck("connected", kitchen.connected)
    snapEq("ip", kitchen.ip, "192.168.1.31")
    snapEq("os", kitchen.os, "Raspbian")

    val bathroom = st.client("aa:bb:cc:dd:ee:02")!!
    snapEq("client without a name falls back to the host", bathroom.displayName(), "bathroom")
    snapCheck("muted", bathroom.muted)
    snapCheck("not connected", !bathroom.connected)

    // -- Notifications -----------------------------------------------------------
    fun notify(m: String, p: String) =
        SnapcastControlModel.applyNotification(st, m, SnapJson.parse(p).field("params"))

    notify("Client.OnVolumeChanged",
        """{"params":{"id":"aa:bb:cc:dd:ee:01","volume":{"muted":false,"percent":15}}}""").let {
        snapCheck("volume updated by a notification", it != null)
        snapEq("new volume", it?.client("aa:bb:cc:dd:ee:01")?.volumePercent, 15)
        snapEq("the others are left alone", it?.client("aa:bb:cc:dd:ee:02")?.volumePercent, 30)
    }

    notify("Client.OnNameChanged",
        """{"params":{"id":"aa:bb:cc:dd:ee:02","name":"Big bathroom"}}""").let {
        snapEq("name updated", it?.client("aa:bb:cc:dd:ee:02")?.displayName(), "Big bathroom")
    }

    notify("Client.OnLatencyChanged",
        """{"params":{"id":"aa:bb:cc:dd:ee:01","latency":42}}""").let {
        snapEq("latency updated", it?.client("aa:bb:cc:dd:ee:01")?.latencyMs, 42)
    }

    notify("Group.OnMute", """{"params":{"id":"g-1","mute":true}}""").let {
        snapEq("group muted by a notification", it?.groups?.first { g -> g.id == "g-1" }?.muted, true)
    }

    notify("Group.OnStreamChanged", """{"params":{"id":"g-1","stream_id":"default"}}""").let {
        snapEq("group stream changed", it?.groups?.first { g -> g.id == "g-1" }?.streamId, "default")
    }

    notify("Stream.OnUpdate",
        """{"params":{"id":"Spotify","stream":{"id":"Spotify","status":"idle"}}}""").let {
        snapEq("stream status updated", it?.streams?.first { s -> s.id == "Spotify" }?.status, "idle")
    }

    snapCheck("unknown notification ignored", notify("Foo.OnBar", """{"params":{}}""") == null)
    snapCheck("notification without an id ignored",
        notify("Client.OnVolumeChanged", """{"params":{"volume":{"percent":1}}}""") == null)

    // Server.OnUpdate carries the whole status
    val full = SnapcastControlModel.parseStatus(
        SnapJson.parse("""{"method":"Server.OnUpdate","params":{"server":{"groups":[],"streams":[],"server":{"host":{"name":"x"},"snapserver":{"version":"9"}}}}}"""))
    snapEq("Server.OnUpdate read as the whole status", full?.serverName, "x")

    snapCheck("garbage json does not blow up", SnapcastControlModel.parseStatus(SnapJson.parse("{{{")) == null)
    snapCheck("json without a server", SnapcastControlModel.parseStatus(SnapJson.parse("""{"result":{}}""")) == null)

    println("== snapcast client: clock + codec ==")

    // -- Synchronisation ---------------------------------------------------------
    val trueOffset = 5_000_000L            // the server is 5 seconds ahead
    val sync = SnapcastClockSync()
    exchange(sync, 1_000_000L, trueOffset, 2_000, 2_000)
    snapCheck("one symmetric measurement is enough",
        Math.abs(sync.offsetMicros - trueOffset) < 100.0,
        "offset=${sync.offsetMicros} true=$trueOffset")

    // Dirty measurements: large, asymmetric delays, plus a good one among them.
    val sync2 = SnapcastClockSync()
    exchange(sync2, 1_000_000L, trueOffset, 40_000, 3_000)     // slow way out
    exchange(sync2, 2_000_000L, trueOffset, 3_000, 55_000)     // slow way back
    exchange(sync2, 3_000_000L, trueOffset, 1_200, 1_100)      // good
    exchange(sync2, 4_000_000L, trueOffset, 80_000, 2_000)     // very bad
    snapCheck("the minimum round trip drops the dirty measurements",
        Math.abs(sync2.offsetMicros - trueOffset) < 200.0,
        "offset=${sync2.offsetMicros} true=$trueOffset")

    val naiveAvg = listOf(
        (40_000L + trueOffset - (3_000L - trueOffset)) / 2.0,
        (3_000L + trueOffset - (55_000L - trueOffset)) / 2.0,
        (1_200L + trueOffset - (1_100L - trueOffset)) / 2.0,
        (80_000L + trueOffset - (2_000L - trueOffset)) / 2.0
    ).average()
    snapCheck("...and does better than a plain average",
        Math.abs(sync2.offsetMicros - trueOffset) < Math.abs(naiveAvg - trueOffset),
        "min=${Math.abs(sync2.offsetMicros - trueOffset)} average=${Math.abs(naiveAvg - trueOffset)}")

    snapEq("server -> local conversion", sync.serverToLocal(10_000_000L), 10_000_000L - trueOffset)
    sync.reset()
    snapEq("reset clears", sync.samplesSeen, 0)

    // The window slides: old measurements do not stay for good
    val sync3 = SnapcastClockSync(window = 3)
    exchange(sync3, 1_000_000L, trueOffset, 500, 500)          // very good but old
    repeat(5) { i -> exchange(sync3, (2_000_000L + i * 1_000_000L), trueOffset + 1_000_000L, 9_000, 9_000) }
    snapCheck("the window forgets old measurements",
        Math.abs(sync3.offsetMicros - (trueOffset + 1_000_000L)) < 1000.0,
        "offset=${sync3.offsetMicros}")

    // -- PCM codec header --------------------------------------------------------
    val wav = SnapcastWire.wavHeader(48000, 16, 2)
    val dec = SnapcastPcmDecoder.fromWavHeader(wav)
    snapCheck("WAV header recognised", dec != null)
    snapEq("sample rate", dec?.sampleRate, 48000)
    snapEq("channels", dec?.channels, 2)

    val wav44 = SnapcastWire.wavHeader(44100, 16, 1)
    SnapcastPcmDecoder.fromWavHeader(wav44).let {
        snapEq("mono 44100: sample rate", it?.sampleRate, 44100)
        snapEq("mono 44100: channels", it?.channels, 1)
    }

    snapCheck("header too short refused", SnapcastPcmDecoder.fromWavHeader(ByteArray(8)) == null)
    snapCheck("garbage refused", SnapcastPcmDecoder.fromWavHeader(ByteArray(64) { 0x7F }) == null)

    // 16 bit: passes through untouched
    val pcm = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
    val out = dec!!.decode(pcm, 0, pcm.size)
    snapCheck("16-bit PCM passes intact", out != null && out.contentEquals(pcm),
        out?.joinToString(",") ?: "null")
    val partial = dec.decode(pcm, 4, 4)
    snapCheck("offset and length respected",
        partial != null && partial.contentEquals(byteArrayOf(5, 6, 7, 8)))

    // 24 bit -> 16
    val d24 = SnapcastPcmDecoder(48000, 2, 24)
    val src24 = byteArrayOf(0x00, 0x34, 0x12, 0x00, 0x78, 0x56)   // two samples
    d24.decode(src24, 0, 6).let {
        snapCheck("24 bit reduced to 16", it != null && it.size == 4, "size=${it?.size}")
        snapCheck("24 bit: right samples",
            it != null && it[0] == 0x34.toByte() && it[1] == 0x12.toByte() &&
                          it[2] == 0x78.toByte() && it[3] == 0x56.toByte(),
            it?.joinToString(",") ?: "null")
    }

    // -- SnapcastServerRef -------------------------------------------------------
    val ref = SnapcastServerRef("Live|room", "192.168.1.9", 1704, 1705, discovered = false)
    SnapcastServerRef.deserialize(ref.serialize()).let {
        snapCheck("manual server readable again", it != null)
        snapEq("bar neutralised in the name", it?.name, "Live/room")
        snapEq("host", it?.host, "192.168.1.9")
        snapEq("control port", it?.controlPort, 1705)
        snapCheck("read back as manual", it?.discovered == false)
    }
    snapCheck("corrupt line -> null", SnapcastServerRef.deserialize("junk") == null)
    snapEq("empty name falls back to the host",
        SnapcastServerRef("", "10.0.0.5").displayName(), "10.0.0.5")



    println("== snapcast client: service index ==")
    val idx = SnapcastServiceIndex()
    idx.ingest(snapRealWorldRecords())
    val servers = idx.servers()

    snapEq("one server, not four", servers.size, 1)
    val s = servers.first()
    snapEq("clean name", s.name, "Pixel 9 Pro")
    snapEq("address", s.host, "192.168.1.152")
    snapEq("audio port", s.streamPort, 1704)
    snapEq("control port from its announcement", s.controlPort, 1705)
    snapCheck("marked as found on the network", s.discovered)

    snapCheck("no kdeconnect among the results",
        servers.none { it.streamPort == 1716 }, servers.toString())
    snapCheck("no foreign host",
        servers.none { it.host == "192.168.1.205" }, servers.toString())

    // The audio service only: the control port follows the convention
    val idx2 = SnapcastServiceIndex()
    idx2.ingest(SnapcastDnsRecords(
        services = mapOf("Lounge._snapcast._tcp.local" to (1704 to "box.local")),
        addresses = mapOf("box.local" to "10.0.0.7")))
    idx2.servers().first().let {
        snapEq("no control announcement: convention 1705", it.controlPort, 1705)
        snapEq("name", it.name, "Lounge")
    }

    // Non-standard ports: the convention is "one up"
    val idx3 = SnapcastServiceIndex()
    idx3.ingest(SnapcastDnsRecords(
        services = mapOf("Studio._snapcast._tcp.local" to (9000 to "s.local")),
        addresses = mapOf("s.local" to "10.0.0.8")))
    snapEq("non-standard port: control at +1", idx3.servers().first().controlPort, 9001)

    // The control service only: without audio there is nothing to listen to
    val idx4 = SnapcastServiceIndex()
    idx4.ingest(SnapcastDnsRecords(
        services = mapOf("Lone._snapcast-ctrl._tcp.local" to (1705 to "c.local")),
        addresses = mapOf("c.local" to "10.0.0.9")))
    snapEq("control only: no server", idx4.servers().size, 0)

    // The records arrive in separate packets, as they really do
    val idx5 = SnapcastServiceIndex()
    idx5.ingest(SnapcastDnsRecords(services = mapOf("A._snapcast._tcp.local" to (1704 to "a.local"))))
    snapEq("SRV without an address: nothing yet", idx5.servers().size, 0)
    idx5.ingest(SnapcastDnsRecords(addresses = mapOf("a.local" to "10.0.0.10")))
    snapEq("the A record arrives: now it is there", idx5.servers().size, 1)
    idx5.ingest(SnapcastDnsRecords(services = mapOf("A._snapcast-ctrl._tcp.local" to (1705 to "a.local"))))
    snapEq("the control arrives: merged, not duplicated", idx5.servers().size, 1)
    snapEq("...and brings its port", idx5.servers().first().controlPort, 1705)

    // Two real servers stay two
    val idx6 = SnapcastServiceIndex()
    idx6.ingest(SnapcastDnsRecords(
        services = mapOf(
            "One._snapcast._tcp.local" to (1704 to "u.local"),
            "Two._snapcast._tcp.local" to (1704 to "d.local")),
        addresses = mapOf("u.local" to "10.0.0.1", "d.local" to "10.0.0.2")))
    snapEq("two separate servers", idx6.servers().size, 2)
    snapEq("sorted by name", idx6.servers().map { it.name }, listOf("One", "Two"))

    idx6.clear()
    snapEq("clear empties", idx6.servers().size, 0)

    // Labels
    snapEq("label from the audio service",
        SnapcastDns.instanceLabel("Lounge._snapcast._tcp.local"), "Lounge")
    snapEq("label from the control service",
        SnapcastDns.instanceLabel("Lounge._snapcast-ctrl._tcp.local"), "Lounge")
    snapCheck("belongsTo tells the two types apart",
        SnapcastDns.belongsTo("X._snapcast._tcp.local", SnapcastDns.SERVICE_TYPE) &&
        !SnapcastDns.belongsTo("X._snapcast-ctrl._tcp.local", SnapcastDns.SERVICE_TYPE) &&
        SnapcastDns.belongsTo("X._snapcast-ctrl._tcp.local", SnapcastDns.CONTROL_SERVICE_TYPE))
    snapCheck("kdeconnect belongs to neither",
        !SnapcastDns.belongsTo("x._kdeconnect._udp.local", SnapcastDns.SERVICE_TYPE) &&
        !SnapcastDns.belongsTo("x._kdeconnect._udp.local", SnapcastDns.CONTROL_SERVICE_TYPE))



    println("== snapcast client: expiry + goodbye ==")

    // 1. Expiry: a server that stops answering must go away
    val gIdx = SnapcastServiceIndex(ttlMs = 20_000L)
    val gT0 = 1_000_000L
    gIdx.ingest(snapPresentRecords(), gT0)
    snapEq("there at first", gIdx.servers().size, 1)

    snapCheck("at 10 s it has not expired yet", !gIdx.expire(gT0 + 10_000))
    snapEq("...and is still listed", gIdx.servers().size, 1)

    snapCheck("at 25 s it expires", gIdx.expire(gT0 + 25_000))
    snapEq("the ghost disappears", gIdx.servers().size, 0)

    // 2. Who keeps answering stays
    val gIdx2 = SnapcastServiceIndex(ttlMs = 20_000L)
    gIdx2.ingest(snapPresentRecords(), gT0)
    gIdx2.ingest(snapPresentRecords(), gT0 + 15_000)          // it showed up again
    snapCheck("who answers does not expire", !gIdx2.expire(gT0 + 25_000))
    snapEq("stays listed", gIdx2.servers().size, 1)

    // 3. Explicit goodbye: it goes at once, without waiting for expiry
    val gIdx3 = SnapcastServiceIndex()
    gIdx3.ingest(snapPresentRecords(), gT0)
    snapEq("before the goodbye", gIdx3.servers().size, 1)
    val (byeData, byeLen) = snapGoodbyePacket()
    val rec = SnapcastDns.parseResponse(byeData, byeLen)
    snapCheck("TTL 0 read as a goodbye",
        "Lounge._snapcast._tcp.local" in rec.goodbyes, rec.goodbyes.toString())
    snapCheck("a goodbye does not register the service",
        rec.services.isEmpty(), rec.services.toString())
    gIdx3.ingest(rec, gT0 + 100)
    snapEq("after the goodbye it goes at once", gIdx3.servers().size, 0)

    // 4. The server comes back: it must reappear
    gIdx3.ingest(snapPresentRecords(), gT0 + 200)
    snapEq("if it comes back, it reappears", gIdx3.servers().size, 1)

    // 5. Only the A record expires: without an address nothing can be shown
    val gIdx4 = SnapcastServiceIndex(ttlMs = 20_000L)
    gIdx4.ingest(snapPresentRecords(), gT0)
    gIdx4.ingest(SnapcastDnsRecords(services = snapPresentRecords().services), gT0 + 15_000)  // SRV only
    snapCheck("the address expires", gIdx4.expire(gT0 + 25_000))
    snapEq("without an address it does not show", gIdx4.servers().size, 0)

    // 6. expire on an empty index makes up no change
    snapCheck("nothing to remove: no change", !SnapcastServiceIndex().expire(gT0))

    println("== snapcast client: volume curve ==")
    // The server decides the client's volume: if the client only shows it,
    // the slider moves and the sound stays the same. This checks the curve.
    val gain = { p: Int -> SnapcastStreamClient.gainFor(p) }

    snapCheck("100% leaves the signal intact", gain(100) == 1.0f, "${gain(100)}")
    snapCheck("0% silences", gain(0) == 0.0f, "${gain(0)}")
    snapCheck("the curve is monotonic", (0..99).all { gain(it) < gain(it + 1) })
    snapCheck("50% is much less than half power (cubic curve, as in snapclient)",
        gain(50) in 0.11f..0.14f, "${gain(50)}")
    snapCheck("out of range values clamped",
        gain(-30) == 0.0f && gain(400) == 1.0f, "${gain(-30)} / ${gain(400)}")
    snapCheck("at full gain no sample changes",
        listOf(Short.MIN_VALUE, Short.MAX_VALUE, 0, 12345).all {
            (it.toShort() * gain(100)).toInt() == it.toInt()
        })

    if (snapFailures > 0) {
        println("  $snapFailures checks failed")
        kotlin.system.exitProcess(1)
    }
}
