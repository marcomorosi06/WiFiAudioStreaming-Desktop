/*
 * Checks of the SDP parser used to receive RTP.
 *
 * The reference SDPs are the ones met in practice: the one this app emits,
 * ffmpeg's, one with a static payload type and no rtpmap, one with video before
 * the audio, and the degenerate cases. The parser must be tolerant: a result
 * with warnings is better than a flat refusal.
 */

private var rtpSdpFailures = 0

// sdpCheck and sdpEq, not check and eq: DlnaProtocolCheck.kt has public
// helpers of those names, and both files compile into the same test source set.

private fun sdpCheck(name: String, cond: Boolean, detail: String = "") {
    if (cond) println("  ok   $name")
    else {
        println("  FAIL $name ${if (detail.isNotBlank()) "-> $detail" else ""}")
        rtpSdpFailures++
    }
}

private fun sdpEq(name: String, actual: Any?, expected: Any?) =
    sdpCheck(name, actual == expected, "actual=$actual expected=$expected")

fun rtpSdpChecks() {
    println("== rtp sdp parser ==")

    // 1. The one WFAS itself emits (multicast)
    val wfas = """
        v=0
        o=- 1788900000 1788900000 IN IP4 192.168.1.10
        s=WiFi Audio Streaming
        i=WFAS RTP stream -wfas.app
        c=IN IP4 239.255.0.1/4
        t=0 0
        a=tool:wfas
        m=audio 9094 RTP/AVP 96
        a=rtpmap:96 L16/48000/2
        a=ptime:10
        a=recvonly
    """.trimIndent()
    RtpSdp.parse(wfas).let { r ->
        sdpCheck("wfas: ok", r.ok, r.error ?: "")
        sdpEq("wfas: address", r.source?.address, "239.255.0.1")
        sdpEq("wfas: port", r.source?.port, 9094)
        sdpEq("wfas: codec", r.source?.encoding, "L16")
        sdpEq("wfas: rate", r.source?.sampleRate, 48000)
        sdpEq("wfas: channels", r.source?.channels, 2)
        sdpEq("wfas: pt", r.source?.payloadType, 96)
        sdpEq("wfas: name", r.source?.name, "WiFi Audio Streaming")
        sdpCheck("wfas: multicast", r.source?.isMulticast == true)
        sdpCheck("wfas: native path", r.source?.isNativePcm == true)
        sdpCheck("wfas: no warning", r.warnings.isEmpty(), r.warnings.toString())
    }

    // 2. ffmpeg -f rtp: unicast, no TTL, no i= line
    val ff = """
        v=0
        o=- 0 0 IN IP4 127.0.0.1
        s=No Name
        c=IN IP4 192.168.1.44
        t=0 0
        a=tool:libavformat 60.16.100
        m=audio 5004 RTP/AVP 97
        b=AS:128
        a=rtpmap:97 opus/48000/2
        a=fmtp:97 sprop-stereo=1
    """.trimIndent()
    RtpSdp.parse(ff).let { r ->
        sdpCheck("ffmpeg/opus: ok", r.ok, r.error ?: "")
        sdpEq("ffmpeg/opus: codec", r.source?.encoding, "opus")
        sdpEq("ffmpeg/opus: port", r.source?.port, 5004)
        sdpCheck("ffmpeg/opus: not multicast", r.source?.isMulticast == false)
        sdpCheck("ffmpeg/opus: goes through ffmpeg", r.source?.isNativePcm == false)
    }

    // 3. Static payload type, no rtpmap (RFC 3551 PT 10 = L16/44100/2)
    RtpSdp.parse("v=0\no=- 0 0 IN IP4 10.0.0.1\ns=-\nc=IN IP4 10.0.0.1\nt=0 0\nm=audio 5555 RTP/AVP 10").let { r ->
        sdpCheck("static pt: ok", r.ok, r.error ?: "")
        sdpEq("static pt: codec", r.source?.encoding, "L16")
        sdpEq("static pt: rate", r.source?.sampleRate, 44100)
        sdpEq("static pt: channels", r.source?.channels, 2)
        sdpEq("static pt: empty name from s=-", r.source?.name, "")
    }

    // 4. c= at media level only, and video before the audio
    val mixed = """
        v=0
        o=- 0 0 IN IP4 127.0.0.1
        s=cam
        t=0 0
        m=video 5000 RTP/AVP 96
        a=rtpmap:96 H264/90000
        m=audio 5002 RTP/AVP 98
        c=IN IP4 239.1.2.3/16
        a=rtpmap:98 L16/44100/1
    """.trimIndent()
    RtpSdp.parse(mixed).let { r ->
        sdpCheck("mixed: ok", r.ok, r.error ?: "")
        sdpEq("mixed: takes the audio", r.source?.port, 5002)
        sdpEq("mixed: c= of the media", r.source?.address, "239.1.2.3")
        sdpEq("mixed: mono", r.source?.channels, 1)
        sdpEq("mixed: audio codec, not H264", r.source?.encoding, "L16")
        sdpCheck("mixed: warns about the other tracks", "sdp_warn_multi_media" in r.warnings, r.warnings.toString())
    }

    // 5. Degenerate cases
    sdpCheck("empty -> error", RtpSdp.parse("").error == "sdp_err_empty")
    sdpCheck("not sdp -> error", RtpSdp.parse("hello\nworld").error == "sdp_err_no_media")
    sdpCheck("video only -> no audio", RtpSdp.parse("v=0\ns=x\nt=0 0\nm=video 5000 RTP/AVP 96").error == "sdp_err_no_audio")
    sdpCheck("port 0 -> disabled", RtpSdp.parse("v=0\ns=x\nc=IN IP4 1.2.3.4\nt=0 0\nm=audio 0 RTP/AVP 96").error == "sdp_err_port_zero")

    // 6. No c= and no rtpmap: still usable, with warnings
    RtpSdp.parse("v=0\ns=x\nt=0 0\nm=audio 9000 RTP/AVP 96").let { r ->
        sdpCheck("minimal: still usable", r.ok, r.error ?: "")
        sdpCheck("minimal: warns about the address", "sdp_warn_no_connection" in r.warnings, r.warnings.toString())
        sdpCheck("minimal: warns about the codec", "sdp_warn_no_rtpmap" in r.warnings, r.warnings.toString())
        sdpEq("minimal: L16 by default", r.source?.encoding, "L16")
    }

    // 7. CRLF and spaces: pasted SDPs nearly always look like this
    RtpSdp.parse("v=0\r\n o=- 0 0 IN IP4 1.1.1.1 \r\ns=x\r\nc=IN IP4 224.0.0.9\r\nt=0 0\r\nm=audio 7000 RTP/AVP 96\r\na=rtpmap:96 L16/48000/2\r\n").let { r ->
        sdpCheck("crlf: ok", r.ok, r.error ?: "")
        sdpEq("crlf: address", r.source?.address, "224.0.0.9")
        sdpEq("crlf: port", r.source?.port, 7000)
    }

    // 8. Round trip: synthesize -> parse again
    val manual = RtpSource(name = "Mixer", address = "239.9.9.9", port = 5004,
                           payloadType = 100, encoding = "L16", sampleRate = 44100, channels = 2)
    RtpSdp.parse(RtpSdp.synthesize(manual)).let { r ->
        sdpCheck("roundtrip: ok", r.ok, r.error ?: "")
        sdpEq("roundtrip: address", r.source?.address, manual.address)
        sdpEq("roundtrip: port", r.source?.port, manual.port)
        sdpEq("roundtrip: pt", r.source?.payloadType, manual.payloadType)
        sdpEq("roundtrip: rate", r.source?.sampleRate, manual.sampleRate)
        sdpEq("roundtrip: channels", r.source?.channels, manual.channels)
    }

    // 9. Persistence
    val saved = RtpSource(name = "Live|room", address = "239.0.0.5", port = 9094,
                          payloadType = 96, encoding = "L16", sampleRate = 48000, channels = 2)
    RtpSource.deserialize(saved.serialize()).let { d ->
        sdpCheck("persistence: readable again", d != null)
        sdpEq("persistence: the bar in the name is neutralised", d?.name, "Live/room")
        sdpEq("persistence: address", d?.address, saved.address)
        sdpEq("persistence: port", d?.port, saved.port)
    }
    sdpCheck("persistence: corrupt line -> null", RtpSource.deserialize("boh") == null)

    // 10. Validation
    sdpCheck("validation: default ok", RtpSdp.validate(RtpSource()).isEmpty())
    sdpCheck("validation: port out of range", "rtp_val_port" in RtpSdp.validate(RtpSource(port = 0)))
    sdpCheck("validation: 6 channels", "rtp_val_channels" in RtpSdp.validate(RtpSource(channels = 6)))
    sdpCheck("validation: malformed address", "rtp_val_address" in RtpSdp.validate(RtpSource(address = "999.1.@@")))
    sdpCheck("validation: host name ok", RtpSdp.validate(RtpSource(address = "studio.local")).isEmpty())
    sdpCheck("multicast: 224-239", RtpSdp.isMulticastAddress("230.1.1.1") && !RtpSdp.isMulticastAddress("192.168.1.1"))
    sdpCheck("multicast: ipv6 ff", RtpSdp.isMulticastAddress("ff02::1"))

    if (rtpSdpFailures > 0) {
        println("  $rtpSdpFailures checks failed")
        kotlin.system.exitProcess(1)
    }
}
