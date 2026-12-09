import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/*
 * Checks of the native L16 path of the RTP receiver, with real packets on a
 * loopback UDP socket.
 *
 * These are the cases heard as clicks or stutters when they go wrong: a wrong
 * byte swap, a payload not aligned to the frame cut off instead of carried to
 * the next packet (it shifts L/R from there on), a gap not concealed or
 * concealed for the wrong length, and a restarted sender that stays silent.
 */

private var rtpRxFailures = 0

private fun rxCheck(n: String, c: Boolean, d: String = "") {
    if (c) println("  ok   $n")
    else {
        println("  FAIL $n ${if (d.isNotBlank()) "-> $d" else ""}")
        rtpRxFailures++
    }
}

private class FakeSink : PcmPlaybackSink {
    val pcm = java.io.ByteArrayOutputStream()
    var concealCalls = 0
    var concealBytes = 0
    override fun submit(pcmLittleEndian: ByteArray) { synchronized(pcm) { pcm.write(pcmLittleEndian) } }
    override fun conceal(approxBytes: Int) { concealCalls++; concealBytes += approxBytes }
    override fun bufferedMs(): Int = 120
    override fun close() {}
}

/** Builds an RTP L16 packet with the given seq and big endian payload. */
private fun rtp(seq: Int, pt: Int, payloadBE: ByteArray, ts: Long = -1L): ByteArray {
    val p = ByteArray(12 + payloadBE.size)
    p[0] = 0x80.toByte(); p[1] = pt.toByte()
    p[2] = ((seq shr 8) and 0xFF).toByte(); p[3] = (seq and 0xFF).toByte()
    // Timestamp in samples. When not given it comes from the sequence,
    // assuming 2 frames per packet, as in the cases below.
    val t = if (ts >= 0) ts else (seq.toLong() * 2)
    p[4] = ((t shr 24) and 0xFF).toByte(); p[5] = ((t shr 16) and 0xFF).toByte()
    p[6] = ((t shr 8) and 0xFF).toByte();  p[7] = (t and 0xFF).toByte()
    payloadBE.copyInto(p, 12)
    return p
}

private fun beSamples(vararg s: Int): ByteArray {
    val b = ByteArray(s.size * 2)
    s.forEachIndexed { i, v -> b[i*2] = ((v shr 8) and 0xFF).toByte(); b[i*2+1] = (v and 0xFF).toByte() }
    return b
}

fun rtpReceiverChecks() = runBlocking {
    println("== rtp receiver (udp loopback) ==")
    val port = 45789
    val sink = FakeSink()
    val src = RtpSource(address = "", port = port, payloadType = 96,
                        encoding = "L16", sampleRate = 48000, channels = 2)
    var lastStatus = RtpStatus()
    val rx = RtpReceiver(src, onStatus = { lastStatus = it }, onPcm = null,
                         openPlayer = { _, _ -> sink })
    val scope = CoroutineScope(Dispatchers.IO)
    rx.start(scope)
    delay(400)

    val tx = DatagramSocket()
    val dst = InetAddress.getByName("127.0.0.1")
    fun send(b: ByteArray) { tx.send(DatagramPacket(b, b.size, dst, port)) }

    // 0. Warm-up. The receiver holds the first packets until RtpSourceProbe
    //    has measured the real format of the source (or MAX_PROBE_MS passed),
    //    and only then opens the output. So first a source that looks real:
    //    48 kHz stereo, one 10 ms packet (480 frames) every 10 ms, paced on
    //    the clock so the measured rate is 48000. Its sequence numbers and
    //    timestamps end right before packet 100 (timestamp 200) below, so the
    //    checks start with no loss and no concealment of their own.
    val warmFrames = 480
    val warmStart = System.nanoTime()
    for (k in 0 until 30) {
        val seq = 70 + k
        val ts = (200L - (100 - seq).toLong() * warmFrames) and 0xFFFFFFFFL
        val due = warmStart + k * 10_000_000L
        val wait = (due - System.nanoTime()) / 1_000_000L
        if (wait > 0) delay(wait)
        send(rtp(seq, 96, ByteArray(warmFrames * 4), ts = ts))
    }
    delay(300)
    rxCheck("warm-up: the output opens at 48 kHz stereo", lastStatus.state == RtpState.PLAYING,
        "state=${lastStatus.state}")
    synchronized(sink.pcm) { sink.pcm.reset() }
    sink.concealCalls = 0; sink.concealBytes = 0

    // 1. Byte swap: two stereo frames, recognisable values
    send(rtp(100, 96, beSamples(0x1234, 0x5678, 0x0A0B, 0x0C0D)))
    delay(250)
    val got = synchronized(sink.pcm) { sink.pcm.toByteArray() }
    rxCheck("byte swap BE->LE", got.size >= 8 &&
        got[0] == 0x34.toByte() && got[1] == 0x12.toByte() &&
        got[2] == 0x78.toByte() && got[3] == 0x56.toByte(),
        got.take(8).joinToString(" ") { "%02x".format(it) })

    // 2. Payload NOT aligned to the frame: the rest must be carried to the
    //    next packet, not cut off (cutting it shifts L/R for good).
    synchronized(sink.pcm) { sink.pcm.reset() }
    send(rtp(101, 96, beSamples(0x1111, 0x2222, 0x3333)))   // 6 bytes = 1.5 frames
    delay(150)
    val afterPartial = synchronized(sink.pcm) { sink.pcm.size() }
    rxCheck("partial payload: only whole frames delivered", afterPartial == 4,
        "delivered $afterPartial bytes")
    send(rtp(102, 96, beSamples(0x4444)))                    // completes the frame
    delay(200)
    val afterCarry = synchronized(sink.pcm) { sink.pcm.toByteArray() }
    rxCheck("carry: the split frame is put back together", afterCarry.size == 8,
        "total ${afterCarry.size} bytes")
    rxCheck("carry: the samples are in the right order",
        afterCarry.size == 8 &&
        afterCarry[4] == 0x33.toByte() && afterCarry[5] == 0x33.toByte() &&
        afterCarry[6] == 0x44.toByte() && afterCarry[7] == 0x44.toByte(),
        afterCarry.joinToString(" ") { "%02x".format(it) })

    // 3. Loss: sequence gap -> concealment, not a hard jump
    val before = sink.concealCalls
    send(rtp(106, 96, beSamples(1, 2)))    // 103, 104, 105 lost
    delay(200)
    rxCheck("loss: concealed", sink.concealCalls == before + 1,
        "conceal called ${sink.concealCalls - before} times")
    // The status is published at most every 500 ms: another packet past that
    // threshold is needed for the counter to reach the UI.
    delay(600); send(rtp(107, 96, beSamples(1, 2))); delay(200)
    rxCheck("loss: counted", lastStatus.lostPackets >= 3, "lost=${lastStatus.lostPackets}")

    // 4. Duplicate / old out of order: dropped without concealment
    val cBefore = sink.concealCalls
    val nBefore = synchronized(sink.pcm) { sink.pcm.size() }
    send(rtp(104, 96, beSamples(9, 9)))
    delay(200)
    rxCheck("old packet: dropped", synchronized(sink.pcm) { sink.pcm.size() } == nBefore)
    rxCheck("old packet: no concealment", sink.concealCalls == cBefore)

    // 5. Other payload type: it does not enter the stream
    val nBefore2 = synchronized(sink.pcm) { sink.pcm.size() }
    send(rtp(108, 111, beSamples(7, 7)))
    delay(200)
    rxCheck("foreign payload type: ignored", synchronized(sink.pcm) { sink.pcm.size() } == nBefore2)

    // 6. Huge jump (sender restarted): no mile-long concealment
    val cBefore2 = sink.concealCalls
    send(rtp(9000, 96, beSamples(3, 4), ts = 999_999_999L))
    delay(200)
    rxCheck("sender restarted: no concealment", sink.concealCalls == cBefore2)
    rxCheck("receiving again", lastStatus.state == RtpState.PLAYING, "state=${lastStatus.state}")

    // 7. Gap measured from the timestamp: the concealed length must be exact.
    //    Each packet here carries ONE stereo frame (2 shorts), so the
    //    timestamp advances by 1 per delivered packet.
    sink.concealBytes = 0; sink.concealCalls = 0
    var t = 1_000_000L
    send(rtp(9001, 96, beSamples(1, 2), ts = t)); delay(200)
    t += 1                                   // the packet above is 1 frame
    send(rtp(9003, 96, beSamples(3, 4), ts = t + 480)); delay(250)
    rxCheck("loss: concealed for the exact length from the timestamp",
        sink.concealBytes == 480 * 4,
        "concealed ${sink.concealBytes} bytes, expected ${480 * 4}")
    t = t + 480 + 1

    // 8. Sender that stops and resumes: CONSECUTIVE sequence, jumping
    //    timestamp. Looking at the sequence alone the gap would be invisible.
    sink.concealBytes = 0; sink.concealCalls = 0
    send(rtp(9004, 96, beSamples(5, 6), ts = t)); delay(200)
    t += 1
    send(rtp(9005, 96, beSamples(7, 8), ts = t + 960)); delay(250)
    rxCheck("sender pause: gap found from the timestamp alone",
        sink.concealBytes == 960 * 4,
        "concealed ${sink.concealBytes} bytes, expected ${960 * 4}")

    // 9. Sender restarted with a lower sequence: without resynchronising,
    //    each of its packets would look "old" and we would stay silent for good.
    synchronized(sink.pcm) { sink.pcm.reset() }
    for (i in 0 until 20) { send(rtp(50 + i, 96, beSamples(1, 1), ts = 500L + i * 2)); delay(15) }
    delay(300)
    rxCheck("sender restarted from a low sequence: resynchronises",
        synchronized(sink.pcm) { sink.pcm.size() } > 0,
        "delivered ${synchronized(sink.pcm) { sink.pcm.size() }} bytes")

    rx.stop(); scope.cancel(); tx.close()
    delay(200)
    if (rtpRxFailures > 0) {
        println("  $rtpRxFailures checks failed")
        kotlin.system.exitProcess(1)
    }
}
