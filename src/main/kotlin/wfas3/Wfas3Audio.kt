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

package wfas3

import java.util.ArrayDeque

/**
 * Cuts captured 16-bit interleaved PCM into the exact packets of a stream
 * configuration (PCM 16/24 bit or Opus) and hands each packet, with its
 * sample position and capture time, to [emit].
 *
 * [feed] and [close] may come from different threads (capture and session
 * teardown): both hold the object's lock, so the native encoder is never
 * used after it was destroyed, and nothing is fed after [close].
 */
class Wfas3Framer(
    val config: Wfas3Config,
    private val emit: (pos: Long, captureUs: Long, payload: ByteArray, len: Int) -> Unit,
) {
    private val ch = config.channels
    private val frame = config.frameSamples
    private val acc = ShortArray(frame * ch)
    private var fill = 0                   // samples per channel in acc
    private var accStartUs = 0L
    private val payload = ByteArray(config.payloadBytes)
    private var pos = 0L
    private var enc = 0L
    private var closed = false

    init {
        require(config.isValid()) { "invalid configuration" }
        require(ch <= 2 || !config.opus) { "Opus beyond two channels is not supported here" }
        if (config.opus) {
            enc = Wfas3Opus.nEncCreate(ch, frame, config.payloadBytes, 9)
            check(enc != 0L) { "Opus encoder refused the configuration" }
        }
    }

    /**
     * [pcm] holds [frames] samples per channel, interleaved, with [srcChannels]
     * channels (1 or 2); [captureUs] is the clock time of the first sample.
     */
    @Synchronized
    fun feed(pcm: ShortArray, off: Int, frames: Int, srcChannels: Int, captureUs: Long) {
        if (closed) return
        var i = 0
        while (i < frames) {
            if (fill == 0) accStartUs = captureUs + i * 1_000_000L / config.sampleRate
            val take = minOf(frame - fill, frames - i)
            for (k in 0 until take) {
                val si = off + (i + k) * srcChannels
                val di = (fill + k) * ch
                if (srcChannels == ch) {
                    for (c in 0 until ch) acc[di + c] = pcm[si + c]
                } else if (srcChannels == 1) {
                    for (c in 0 until ch) acc[di + c] = pcm[si]
                } else {
                    // Down-mix to mono, or copy the first channels.
                    if (ch == 1) acc[di] = ((pcm[si].toInt() + pcm[si + 1].toInt()) / 2).toShort()
                    else for (c in 0 until ch) acc[di + c] = pcm[si + minOf(c, srcChannels - 1)]
                }
            }
            fill += take
            i += take
            if (fill == frame) {
                pack()
                emit(pos, accStartUs, payload, payload.size)
                pos += frame
                fill = 0
            }
        }
    }

    private fun pack() {
        when {
            config.opus -> {
                if (enc == 0L || Wfas3Opus.nEncode(enc, acc, payload) != payload.size) java.util.Arrays.fill(payload, 0)
            }
            config.bits == 16 -> {
                var j = 0
                for (s in acc) { payload[j++] = s.toByte(); payload[j++] = (s.toInt() shr 8).toByte() }
            }
            else -> {
                var j = 0
                for (s in acc) { payload[j++] = 0; payload[j++] = s.toByte(); payload[j++] = (s.toInt() shr 8).toByte() }
            }
        }
    }

    @Synchronized
    fun close() {
        closed = true
        if (enc != 0L) { Wfas3Opus.nEncDestroy(enc); enc = 0L }
        java.util.Arrays.fill(acc, 0)
        java.util.Arrays.fill(payload, 0)
    }
}

/**
 * The capture time of each block, from the sample count rather than from
 * when the block reached the app. A capture thread woken late (a busy
 * machine: a game under Proton) stamps its block late and the next ones,
 * read at once from what queued meanwhile, overlap it: the client hears a
 * gap and then a cut. A block can never have been taken later than its
 * stamp, so the lowest stamps are the truth: a stamp below the count is
 * followed at once, one above is held to the count. A small steady excess
 * is the drift of the capture clock and is followed slowly; an excess that
 * lasts [PERSIST_US] (audio really skipped, a long stall) is taken as it is.
 */
class Wfas3CaptureClock(private val rate: Int) {
    private var nextUs = 0L
    private var lateSinceUs = 0L

    /** The capture time to use for a block of [frames] stamped [measuredUs]. */
    fun stamp(measuredUs: Long, frames: Int): Long {
        val expected = nextUs
        val err = measuredUs - expected
        val ts = when {
            expected == 0L -> measuredUs
            err <= 0L -> { lateSinceUs = 0L; measuredUs }
            err <= DRIFT_US -> { lateSinceUs = 0L; expected + err / DRIFT_GAIN }
            err > JUMP_US -> { lateSinceUs = 0L; measuredUs }
            else -> {
                if (lateSinceUs == 0L) lateSinceUs = measuredUs
                if (measuredUs - lateSinceUs >= PERSIST_US) { lateSinceUs = 0L; measuredUs } else expected
            }
        }
        nextUs = ts + frames * 1_000_000L / rate
        return ts
    }

    /** The time of the sample after the last one stamped, 0 before the first. */
    val next: Long get() = nextUs

    /** The next sample is that of [us]: silence was put in, or its end was reached (see [Wfas3Cadence]). */
    fun advanceTo(us: Long) { nextUs = us; lateSinceUs = 0L }

    companion object {
        const val DRIFT_US = 2_000L
        const val DRIFT_GAIN = 16
        const val PERSIST_US = 250_000L
        const val JUMP_US = 300_000L
    }
}

/**
 * The captured blocks and the silence that stands for them while the capture
 * gives nothing, on one line of time that never goes back.
 *
 * A block reaches the app all at once, when its last sample is taken: just
 * before that the capture looks as silent as a system that plays nothing.
 * Silence is therefore put in only up to [holdUs] ago, the longest block seen,
 * where no block can begin any more. The first block after it starts exactly
 * where the silence ends, so a packet never holds audio of two moments, and
 * audio is never sent for a time already sent as silence, which every receiver
 * would have to drop.
 *
 * [out] takes samples per channel at [rate], with the time of the first one.
 * Not thread safe: the caller holds one lock around [feed] and [pace].
 */
class Wfas3Cadence(
    private val rate: Int,
    private val out: (pcm: ShortArray, off: Int, frames: Int, channels: Int, captureUs: Long) -> Unit,
) {
    private val clock = Wfas3CaptureClock(rate)
    private var holdUs = MIN_HOLD_US
    private var filling = false
    private var channels = 2
    private var silence = ShortArray(0)

    private fun us(frames: Int) = frames * 1_000_000L / rate

    /** A captured block: [captureUs] is the measured time of its first sample. */
    fun feed(pcm: ShortArray, off: Int, frames: Int, channels: Int, captureUs: Long) {
        if (frames <= 0) return
        this.channels = channels
        holdUs = maxOf(holdUs, minOf(us(frames), MAX_HOLD_US))
        var skip = 0
        if (filling) {
            val gapUs = captureUs - clock.next
            if (gapUs > 0L) {
                fill(minOf(gapUs, MAX_FILL_US))
                clock.advanceTo(captureUs)
            } else {
                // Its start was already sent as silence: longer blocks than those seen so far.
                skip = minOf(frames, (-gapUs * rate / 1_000_000L).toInt())
                holdUs = minOf(holdUs + us(skip), MAX_HOLD_US)
                if (skip == frames) return
            }
            filling = false
        }
        val n = frames - skip
        out(pcm, off + skip * channels, n, channels, clock.stamp(captureUs + us(skip), n))
    }

    /** Nothing may have been captured for a while: silence up to [holdUs] before [nowUs], if it is due. */
    fun pace(nowUs: Long) {
        if (clock.next == 0L) { clock.advanceTo(nowUs); filling = true; return }
        val behind = nowUs - clock.next
        if (behind < holdUs + SLACK_US) return
        filling = true
        fill(minOf(behind - holdUs, MAX_FILL_US))
    }

    private fun fill(lengthUs: Long) {
        val frames = (lengthUs * rate / 1_000_000L).toInt()
        if (frames <= 0) return
        if (silence.size < frames * channels) silence = ShortArray(frames * channels)
        val start = clock.next
        clock.advanceTo(start + us(frames))
        out(silence, 0, frames, channels, start)
    }

    companion object {
        const val MIN_HOLD_US = 10_000L
        const val MAX_HOLD_US = 100_000L
        /** A block this late is still waited for. */
        const val SLACK_US = 20_000L
        const val MAX_FILL_US = 100_000L
    }
}

/**
 * Decodes the payload of a stream into 16-bit interleaved PCM with at most
 * two channels. Packets missing in the sample sequence are concealed, by Opus
 * itself or, for PCM, by [Wfas3Concealer]: without that the audio after a lost
 * packet would jump ahead, which is heard as a click.
 * [decode], [conceal] and [close] hold the object's lock: the native decoder
 * is never used after it was destroyed by another thread.
 */
class Wfas3Decoder(val config: Wfas3Config) {
    val outChannels: Int = minOf(config.channels, 2)
    private var dec = 0L
    private val tmp = ShortArray(config.frameSamples * minOf(config.channels, 2))
    private val plc = if (config.opus) null else Wfas3Concealer(outChannels, config.sampleRate)
    private var nextPos = -1L
    private var closed = false

    init {
        if (config.opus) {
            require(config.channels <= 2) { "Opus beyond two channels is not supported here" }
            dec = Wfas3Opus.nDecCreate(config.channels, config.frameSamples)
            check(dec != 0L) { "Opus decoder refused the configuration" }
        }
    }

    /**
     * Concealment for a gap before [pos]; each frame goes to [out] with its own
     * position. A short gap is filled whole, so the audio keeps its time. A
     * long one gets only a fade at its start and is silence after that.
     */
    @Synchronized
    fun conceal(pos: Long, out: (ShortArray, Int, Long) -> Unit) {
        if (closed || nextPos < 0 || pos <= nextPos) return
        val frameUs = maxOf(1L, config.frameUs)
        val missing = (pos - nextPos) / config.frameSamples
        val count = if (missing <= FILL_US / frameUs) missing.toInt() else maxOf(1, (FADE_US / frameUs).toInt())
        var p = nextPos
        repeat(count) {
            val n = if (plc != null) { plc.conceal(tmp, config.frameSamples); config.frameSamples }
                else Wfas3Opus.nDecode(dec, null, 0, tmp)
            if (n > 0) out(tmp, n, p)
            p += config.frameSamples
        }
    }

    /**
     * Decode one packet. Returns the samples per channel written to [dst], or 0:
     * also for a packet that comes after its place was already concealed.
     */
    @Synchronized
    fun decode(pos: Long, data: ByteArray, off: Int, len: Int, dst: ShortArray): Int {
        if (len != config.payloadBytes || closed) return 0
        // A larger step back is a stream that started again, not a late packet.
        if (pos < nextPos && nextPos - pos <= config.sampleRate * REORDER_US / 1_000_000L) return 0
        nextPos = pos + config.frameSamples
        if (config.opus) {
            val pkt = if (off == 0) data else data.copyOfRange(off, off + len)
            val n = Wfas3Opus.nDecode(dec, pkt, len, tmp)
            if (n <= 0) return 0
            System.arraycopy(tmp, 0, dst, 0, n * outChannels)
            return n
        }
        val bps = config.bits / 8
        val inCh = config.channels
        val frames = config.frameSamples
        var p = off
        for (f in 0 until frames) {
            for (c in 0 until inCh) {
                val v = if (bps == 2) {
                    ((data[p].toInt() and 0xFF) or (data[p + 1].toInt() shl 8)).toShort()
                } else {
                    ((data[p + 1].toInt() and 0xFF) or (data[p + 2].toInt() shl 8)).toShort()
                }
                if (c < outChannels) dst[f * outChannels + c] = v
                p += bps
            }
        }
        plc?.received(dst, frames)
        return frames
    }

    @Synchronized
    fun close() {
        closed = true
        if (dec != 0L) { Wfas3Opus.nDecDestroy(dec); dec = 0L }
        java.util.Arrays.fill(tmp, 0)
        plc?.clear()
    }

    private companion object {
        /** Gaps up to this are filled whole. Beyond, more silence than the playout skips is left. */
        const val FILL_US = 60_000L
        /** What is written at the start of a longer gap. */
        const val FADE_US = 30_000L
        /** How late a packet can be and still belong to the same run of positions. */
        const val REORDER_US = 100_000L
    }
}

/**
 * Hides lost PCM: repeats the last period of the signal, fading out, and
 * blends into the audio that comes next. No step at either end. Not thread
 * safe: used under the lock of [Wfas3Decoder].
 */
internal class Wfas3Concealer(private val channels: Int, private val rate: Int) {
    private val minLag = rate / 200                    // 5 ms
    private val maxLag = rate / 50                     // 20 ms
    private val window = rate * 16 / 1000
    private val size = maxLag + window
    private val hist = ShortArray(size * channels)     // the last samples given out
    private val mono = FloatArray(size)
    private val step = maxOf(1, rate / 12_000)         // coarse search at about 12 kHz
    private val coarse = FloatArray(size / step)

    private val cycle = FloatArray(maxLag * channels)
    private val offset = FloatArray(channels)
    private var lag = minLag
    private var made = 0                               // samples concealed since the last packet

    private val hold = rate / 100                      // 10 ms at full level
    private val fade = rate / 50                       // then 20 ms to nothing
    private val settle = maxOf(1, rate / 500)          // 2 ms
    private val blend = rate / 250                     // 4 ms

    fun conceal(dst: ShortArray, frames: Int) {
        if (made == 0) prepare()
        for (f in 0 until frames) for (c in 0 until channels) dst[f * channels + c] = toShort(sample(made + f, c))
        made += frames
        remember(dst, frames)
    }

    /** Real audio in [dst]: joined to what was concealed before it, if anything. */
    fun received(dst: ShortArray, frames: Int) {
        if (made > 0) {
            val n = minOf(frames, blend)
            for (f in 0 until n) {
                val w = (f + 1f) / (n + 1f)
                for (c in 0 until channels) {
                    val i = f * channels + c
                    dst[i] = toShort(sample(made + f, c) * (1f - w) + dst[i] * w)
                }
            }
            made = 0
        }
        remember(dst, frames)
    }

    fun clear() {
        java.util.Arrays.fill(hist, 0)
        java.util.Arrays.fill(mono, 0f)
        java.util.Arrays.fill(coarse, 0f)
        java.util.Arrays.fill(cycle, 0f)
        made = 0
    }

    private fun sample(k: Int, c: Int): Float {
        val gain = if (k < hold) 1f else 1f - (k - hold).toFloat() / fade
        if (gain <= 0f) return 0f
        val v = cycle[(k % lag) * channels + c]
        return (if (k < settle) v + offset[c] * (1f - (k + 1f) / settle) else v) * gain
    }

    private fun prepare() {
        for (f in 0 until size) {
            var v = 0f
            for (c in 0 until channels) v += hist[f * channels + c]
            mono[f] = v
        }
        for (i in coarse.indices) {
            var v = 0f
            for (k in 0 until step) v += mono[i * step + k]
            coarse[i] = v
        }
        val near = best(coarse, window / step, minLag / step, coarse.size - window / step) * step
        lag = best(mono, window, maxOf(minLag, near - step), minOf(maxLag, near + step))

        // One period, its end blended into what came before it, so that it repeats without a step.
        val start = size - lag
        val join = lag / 4
        for (f in 0 until lag) for (c in 0 until channels) {
            var v = hist[(start + f) * channels + c].toFloat()
            val i = f - (lag - join)
            if (i >= 0) {
                val w = (i + 1f) / (join + 1f)
                v = v * (1f - w) + hist[(start - join + i) * channels + c] * w
            }
            cycle[f * channels + c] = v
        }
        for (c in 0 until channels) {
            offset[c] = hist[(size - 1) * channels + c].toFloat() - hist[(start - 1) * channels + c]
        }
    }

    /** The lag in [from]..[to] at which the last [n] samples of [x] look most like those before them. */
    private fun best(x: FloatArray, n: Int, from: Int, to: Int): Int {
        val a = x.size - n
        var found = from
        var top = -1.0
        for (l in from..minOf(to, a)) {
            var cross = 0.0
            var energy = 1.0
            for (i in a until x.size) {
                val y = x[i - l]
                cross += x[i] * y
                energy += y * y
            }
            val score = if (cross > 0) cross / Math.sqrt(energy) else 0.0
            if (score > top) { top = score; found = l }
        }
        return found
    }

    private fun remember(src: ShortArray, frames: Int) {
        val n = minOf(frames, size)
        System.arraycopy(hist, n * channels, hist, 0, (size - n) * channels)
        System.arraycopy(src, (frames - n) * channels, hist, (size - n) * channels, n * channels)
    }

    private fun toShort(v: Float): Short = Math.round(v).coerceIn(-32768, 32767).toShort()
}

/**
 * Playout buffer. Frames come in with the instant they must be played (our
 * clock, microseconds); the player pulls blocks for the instant they will
 * actually be heard. Late audio is dropped (never played out of time) and
 * reported; early audio waits; a small steady error is corrected by making
 * one block a sample shorter or longer, at most one sample every 2000
 * (500 ppm). The block is resampled: a sample left out or played twice is a
 * step in the signal, heard as a faint crackle on sustained notes.
 *
 * Without synchronised playback the instant comes from the arrival times.
 * Every second the delays (arrival - capture) of that second are measured:
 * their low end is the floor of the path, their spread its jitter. The
 * instant is capture + floor + latency, the latency being at least the
 * jitter plus what the output holds. Floor and jitter come from the last
 * few seconds only, so a change of the network (Wi-Fi power save, a busier
 * link, a single fast packet) is followed within seconds instead of making
 * every block late.
 */
class Wfas3Playout(val channels: Int, val rate: Int, private val onLate: (Long) -> Unit) {
    private class Chunk(val targetUs: Long, val pcm: ShortArray, val frames: Int) { var read = 0 }

    private val queue = ArrayDeque<Chunk>()
    private val lock = Object()
    private var slipCounter = 0
    private var steadyErr = 0.0              // the error, smoothed (see slip)

    // Not at the first correction, on the thread that feeds the output.
    init { Wfas3Sinc.prepare() }
    private var lastLateReport = 0L
    // Counters for the trace, reset by stats().
    private var stPushed = 0L
    private var stPlayed = 0L
    private var stLate = 0L
    private var stEarly = 0L
    // Diagnostics for the trace: why audio is dropped or waited for.
    private var stLateEvents = 0L      // separate drops of late audio
    private var stLateMaxUs = 0L       // largest lateness seen
    private var stEmpty = 0L           // samples written as silence with nothing queued
    private var stBaseUp = 0           // floor moved later (a gap)
    private var stBaseDown = 0         // floor moved earlier (a cut)
    private var stSpreadUp = 0         // jitter raised (a gap)
    private var stSpreadDown = 0       // jitter lowered (a cut)
    private var stDelayMinUs = Long.MAX_VALUE
    private var stDelayMaxUs = Long.MIN_VALUE

    // Arrival-time mapping (not synchronised), see the class comment.
    private var base = Long.MIN_VALUE        // floor of the delays in use
    private var spread = 0L                  // jitter in use
    private val win = LongArray(WINDOW_MAX)  // delays of the current window
    private var winN = 0
    private var winStartUs = 0L
    private val histLow = LongArray(HISTORY)
    private val histSpread = LongArray(HISTORY)
    private var histN = 0
    private var histPos = 0
    // The jitter in use goes up at once and down only after SPREAD_HOLD
    // windows in a row below it: each change moves every target, a gap or a
    // cut, so a busy server that is late now and then must not make it
    // swing every second.
    private var lowRun = 0
    private var lowMax = 0L

    /** Most audio kept ahead (protects memory if the player stalls). */
    private val maxQueuedUs = 2_000_000L

    /** Synchronised: the core gives the instant. */
    fun pushAt(targetUs: Long, pcm: ShortArray, frames: Int) {
        if (frames <= 0) return
        val copy = pcm.copyOf(frames * channels)
        synchronized(lock) {
            stPushed += frames
            queue.addLast(Chunk(targetUs, copy, frames))
            while (queue.size > 1 && queue.peekLast().targetUs - queue.peekFirst().targetUs > maxQueuedUs) queue.removeFirst()
        }
    }

    /**
     * Not synchronised: the instant is the capture time mapped by the arrival
     * times. [latencyUs] is the latency asked for, [outputUs] what the output
     * holds before a sample is heard (see [Wfas3PcmOutput.bufferUs]). Not
     * [measured]: concealed audio, whose arrival says nothing of the network.
     */
    fun pushArrived(captureUs: Long, arrivalUs: Long, latencyUs: Long, outputUs: Long, pcm: ShortArray, frames: Int,
                    measured: Boolean = true) {
        val d = arrivalUs - captureUs
        val target: Long
        synchronized(lock) {
            if (measured) measure(d, arrivalUs)
            if (base == Long.MIN_VALUE) return
            val need = spread + outputUs + MARGIN_US
            target = captureUs + base + maxOf(latencyUs, need)
        }
        pushAt(target, pcm, frames)
    }

    /** Takes the delay [d] of one packet into the floor and the jitter (lock held). */
    private fun measure(d: Long, arrivalUs: Long) {
        if (d < stDelayMinUs) stDelayMinUs = d
        if (d > stDelayMaxUs) stDelayMaxUs = d
        if (base == Long.MIN_VALUE) {
            base = d
            spread = 0L
            winStartUs = arrivalUs
        }
        if (winN < WINDOW_MAX) win[winN++] = d
        // The first window starts from the lowest delay seen; later ones
        // replace floor and jitter at their end.
        if (histN == 0 && d < base) base = d
        if (arrivalUs - winStartUs >= WINDOW_US && winN >= 8) closeWindow(arrivalUs)
    }

    /** End of a measuring window (lock held). */
    private fun closeWindow(nowUs: Long) {
        java.util.Arrays.sort(win, 0, winN)
        val low = win[winN / 10]
        // The top of the delays, not a percentile: on a busy server the late
        // blocks are a few percent of the total, and each one left above the
        // jitter is audio dropped (a click).
        val high = win[winN - 1]
        histLow[histPos] = low
        histSpread[histPos] = high - low
        histPos = (histPos + 1) % HISTORY
        if (histN < HISTORY) histN++
        // The floor follows the last two windows (a path that got slower is
        // followed in about 2 s), the jitter the last four.
        var lo = Long.MAX_VALUE
        var sp = 0L
        for (i in 0 until histN) {
            val age = (histPos - 1 - i + HISTORY) % HISTORY
            if (age < LOW_WINDOWS) lo = minOf(lo, histLow[i])
            sp = maxOf(sp, histSpread[i])
        }
        // Small moves are left to the slip of pull(): each re-anchoring
        // costs a short gap or a short drop, so it happens only when worth it.
        if (kotlin.math.abs(lo - base) > MOVE_US) {
            if (lo > base) stBaseUp++ else stBaseDown++
            base = lo
        }
        if (sp > spread) {
            if (sp - spread > MOVE_US) stSpreadUp++
            spread = sp; lowRun = 0; lowMax = 0L
        } else if (spread - sp > MOVE_US) {
            lowMax = maxOf(lowMax, sp)
            if (++lowRun >= SPREAD_HOLD) { spread = lowMax; lowRun = 0; lowMax = 0L; stSpreadDown++ }
        } else {
            lowRun = 0; lowMax = 0L
        }
        winN = 0
        winStartUs = nowUs
    }

    /** Counters since the last call, for the trace. */
    fun stats(): String = synchronized(lock) {
        val delays = if (stDelayMinUs <= stDelayMaxUs && base != Long.MIN_VALUE)
            "${(stDelayMinUs - base) / 1000}..${(stDelayMaxUs - base) / 1000}ms" else "-"
        val r = "pushed=$stPushed played=$stPlayed late=$stLate waited=$stEarly queued=${queuedUs() / 1000}ms " +
            "floor=${if (base == Long.MIN_VALUE) "-" else (base / 1000).toString()}ms jitter=${spread / 1000}ms " +
            "lateEvents=$stLateEvents lateMax=${stLateMaxUs / 1000}ms empty=$stEmpty delays=$delays " +
            "floorMoves=+$stBaseUp/-$stBaseDown jitterMoves=+$stSpreadUp/-$stSpreadDown"
        stPushed = 0; stPlayed = 0; stLate = 0; stEarly = 0
        stLateEvents = 0; stLateMaxUs = 0; stEmpty = 0
        stBaseUp = 0; stBaseDown = 0; stSpreadUp = 0; stSpreadDown = 0
        stDelayMinUs = Long.MAX_VALUE; stDelayMaxUs = Long.MIN_VALUE
        r
    }

    fun clear() {
        synchronized(lock) {
            queue.clear()
            java.util.Arrays.fill(prev, 0); ramp = 0; playing = false; broken = false
            base = Long.MIN_VALUE
            spread = 0L
            winN = 0
            histN = 0
            histPos = 0
            lowRun = 0
            lowMax = 0L
        }
    }

    /** Microseconds of audio waiting. */
    fun queuedUs(): Long = synchronized(lock) {
        var f = 0L
        for (c in queue) f += (c.frames - c.read)
        f * 1_000_000L / rate
    }

    // De-click (player thread, lock held): every jump in the signal (late
    // audio dropped, a gap of silence, the end of an underrun) glides from the
    // last sample written to the new one over GLIDE samples instead of
    // stepping, which is what is heard as a click.
    private val prev = IntArray(channels)
    private val from = IntArray(channels)
    private var ramp = 0
    private var playing = false
    private var broken = false
    private val glide = maxOf(1, rate / 500)          // 2 ms

    private fun startGlide() { for (c in 0 until channels) from[c] = prev[c]; ramp = glide }

    private fun put(dst: ShortArray, o: Int, src: ShortArray?, si: Int) {
        val di = o * channels
        for (c in 0 until channels) {
            val x = if (src == null) 0 else src[si + c].toInt()
            val v = if (ramp > 0) (from[c] * ramp + x * (glide - ramp)) / glide else x
            dst[di + c] = v.toShort()
            prev[c] = v
        }
        if (ramp > 0) ramp--
    }

    private fun toSilence() { if (playing) { startGlide(); playing = false } }

    /**
     * At the start of a block: one sample more or less in it when the audio is
     * steadily early or late by more than FINE_US (lock held). The error is
     * smoothed, so what the output device reports now and then does not count.
     */
    private fun slip(head: Chunk, err: Long): Chunk {
        steadyErr += (err - steadyErr) * minOf(1.0, head.frames * 1_000_000.0 / rate / STEADY_US)
        if (slipCounter < SLIP_EVERY || head.frames < MIN_SLIP_FRAMES) return head
        val frames = when {
            steadyErr > FINE_US -> head.frames - 1
            steadyErr < -FINE_US -> head.frames + 1
            else -> return head
        }
        slipCounter = 0
        val c = Chunk(head.targetUs, Wfas3Sinc.stretch(head.pcm, head.frames, frames, channels), frames)
        queue.removeFirst()
        queue.addFirst(c)
        return c
    }

    /**
     * Fill [dst] with [frames] samples per channel to be heard at [playUs].
     * Returns true if any audio (not only silence) was written.
     */
    fun pull(dst: ShortArray, frames: Int, playUs: Long): Boolean {
        var any = false
        var report = 0L
        synchronized(lock) {
            var o = 0
            var lateUs = 0L
            while (o < frames) {
                var head = queue.peekFirst()
                if (head == null) {
                    toSilence()
                    stEmpty += frames - o
                    while (o < frames) put(dst, o++, null, 0)
                    break
                }
                val tNow = playUs + o * 1_000_000L / rate
                val expected = head.targetUs + head.read * 1_000_000L / rate
                val err = tNow - expected                     // > 0: this audio is late
                if (err > LATE_US) {
                    // Drop what should already have been heard.
                    val drop = minOf(head.frames - head.read, ((err * rate) / 1_000_000L).toInt().coerceAtLeast(1))
                    head.read += drop
                    stLate += drop
                    if (lateUs == 0L) stLateEvents++
                    if (err > stLateMaxUs) stLateMaxUs = err
                    if (head.read >= head.frames) queue.removeFirst()
                    lateUs = maxOf(lateUs, err)
                    broken = true
                    continue
                }
                // From silence the audio starts on time: started early, it would
                // take many seconds of small corrections to get there.
                val early = ((-err) * rate / 1_000_000L).toInt()
                if (err < -EARLY_US || (!playing && early > 0)) {
                    // Too early: silence until it is due.
                    val wait = minOf(early.coerceAtLeast(1), frames - o)
                    stEarly += wait
                    toSilence()
                    repeat(wait) { put(dst, o++, null, 0) }
                    continue
                }
                // Within tolerance: copy.
                if (!playing || broken) { startGlide(); playing = true; broken = false; steadyErr = err.toDouble() }
                if (head.read == 0) head = slip(head, err)
                put(dst, o, head.pcm, head.read * channels)
                slipCounter++
                stPlayed++
                any = true
                o++
                if (++head.read >= head.frames) queue.removeFirst()
            }
            if (lateUs > 0L && playUs - lastLateReport > 100_000L) {
                lastLateReport = playUs
                report = lateUs
            }
        }
        // Outside the lock: the receiver pushes audio holding the engine lock
        // and then this one; reporting while holding this one would invert
        // the order and deadlock both threads.
        if (report > 0L) try { onLate(report) } catch (_: Throwable) { }
        return any
    }

    companion object {
        const val LATE_US = 20_000L
        const val EARLY_US = 20_000L
        /** Delays measured per window (arrival-time mapping). */
        private const val WINDOW_US = 1_000_000L
        private const val WINDOW_MAX = 1024
        /** Windows remembered: the jitter of the last 4 s, the floor of the last 2. */
        private const val HISTORY = 4
        private const val LOW_WINDOWS = 2
        /** Below this, floor and jitter are not moved. */
        private const val MOVE_US = 5_000L
        /** Windows in a row (seconds) below the jitter in use before it comes down. */
        private const val SPREAD_HOLD = 20
        /** Kept beyond jitter and output, against the delays above the 95th percentile. */
        private const val MARGIN_US = 10_000L
        const val FINE_US = 1_000L
        const val SLIP_EVERY = 2000
        /** The error is smoothed over this long. */
        private const val STEADY_US = 500_000.0
        /** A shorter block has no room to spread a sample over. */
        private const val MIN_SLIP_FRAMES = 32
    }
}

/** Interpolation with a windowed sinc (Kaiser window). */
internal object Wfas3Sinc {
    private const val HALF = 12
    private const val PHASES = 1024
    private val table: Array<FloatArray> by lazy { Array(PHASES) { kernel(HALF, 1.0, it.toDouble() / PHASES, 7.0) } }

    /** Computes the table of [stretch] now. */
    fun prepare() { table }

    /**
     * The 2 * [half] weights that give the signal [frac] of a sample after the
     * one at index [half] - 1. [cutoff] is relative to half the sample rate.
     */
    fun kernel(half: Int, cutoff: Double, frac: Double, beta: Double): FloatArray {
        val w = DoubleArray(2 * half)
        var sum = 0.0
        for (t in w.indices) {
            val x = t - (half - 1) - frac
            val u = x / half
            val a = Math.PI * cutoff * x
            val sinc = if (Math.abs(a) < 1e-9) 1.0 else Math.sin(a) / a
            w[t] = if (Math.abs(u) >= 1.0) 0.0 else sinc * bessel(beta * Math.sqrt(1.0 - u * u))
            sum += w[t]
        }
        return FloatArray(w.size) { (w[it] / sum).toFloat() }
    }

    /** Modified Bessel function of the first kind, order 0. */
    private fun bessel(x: Double): Double {
        var term = 1.0
        var sum = 1.0
        var k = 1
        while (term > sum * 1e-12) {
            term *= (x / (2 * k)) * (x / (2 * k))
            sum += term
            k++
        }
        return sum
    }

    /**
     * [frames] samples of [pcm] spread over [out] samples, for an [out] that
     * differs by very few. Both ends stay on their samples, so the block still
     * joins the ones around it.
     */
    fun stretch(pcm: ShortArray, frames: Int, out: Int, channels: Int): ShortArray {
        val r = ShortArray(out * channels)
        for (j in 0 until out) {
            val phase = Math.round(j.toDouble() * frames / out * PHASES)
            val i = (phase / PHASES).toInt()
            val k = table[(phase % PHASES).toInt()]
            for (c in 0 until channels) {
                var v = 0f
                for (t in k.indices) v += k[t] * pcm[(i + t - HALF + 1).coerceIn(0, frames - 1) * channels + c]
                r[j * channels + c] = Math.round(v).coerceIn(-32768, 32767).toShort()
            }
        }
        return r
    }
}

/**
 * Resampler and channel adapter for 16-bit interleaved PCM, for a capture or
 * an output device that cannot run at the stream rate. A windowed sinc: flat
 * up to 0.8 of the lower half rate (18 kHz at 44.1 kHz), images and aliases
 * about 80 dB down. Keeps its phase between calls and delays the audio by [HALF] samples
 * of the lower rate (under 1 ms at 44.1 kHz).
 */
class Wfas3Resampler(val inRate: Int, val outRate: Int, val inChannels: Int, val outChannels: Int) {
    private val up: Int
    private val down: Int
    private val half: Int
    private val kernels: Array<FloatArray>
    // Mono and stereo inputs are filtered once per distinct channel.
    private val lanes = minOf(inChannels, outChannels).coerceAtLeast(1)
    private var work = Array(lanes) { FloatArray(0) }
    private var at = 0
    private var phase = 0
    private var buf = ShortArray(0)

    init {
        require(inRate > 0 && outRate > 0) { "invalid rate" }
        var a = inRate
        var b = outRate
        while (b != 0) { val t = a % b; a = b; b = t }
        up = outRate / a
        down = inRate / a
        val ratio = minOf(1.0, outRate.toDouble() / inRate)
        half = Math.ceil(HALF / ratio).toInt()
        val phases = minOf(up, MAX_PHASES)
        kernels = if (inRate == outRate) emptyArray()
            else Array(phases) { Wfas3Sinc.kernel(half, CUTOFF * ratio, it.toDouble() / phases, BETA) }
    }

    /** Returns the converted samples in a buffer owned by this object, and their frame count. */
    fun process(src: ShortArray, off: Int, frames: Int): Pair<ShortArray, Int> {
        if (frames <= 0) return buf to 0
        val maxOut = (frames.toLong() * outRate / inRate + 2).toInt()
        if (buf.size < maxOut * outChannels) buf = ShortArray(maxOut * outChannels)
        if (inRate == outRate) {
            for (f in 0 until frames) for (c in 0 until outChannels) {
                buf[f * outChannels + c] = input(src, off + f * inChannels, c).toInt().toShort()
            }
            return buf to frames
        }
        // The last samples of the previous call, then the new ones.
        val keep = 2 * half - 1
        for (l in 0 until lanes) {
            if (work[l].size < keep + frames) work[l] = work[l].copyOf(keep + frames)
            for (f in 0 until frames) work[l][keep + f] = input(src, off + f * inChannels, l)
        }
        var n = 0
        while (at < frames) {
            val k = kernels[if (kernels.size == up) phase else (phase.toLong() * kernels.size / up).toInt()]
            for (l in 0 until lanes) {
                val x = work[l]
                var v = 0f
                for (t in k.indices) v += k[t] * x[at + t]
                buf[n * outChannels + l] = Math.round(v).coerceIn(-32768, 32767).toShort()
            }
            for (c in lanes until outChannels) buf[n * outChannels + c] = buf[n * outChannels + lanes - 1]
            n++
            phase += down
            at += phase / up
            phase %= up
        }
        at -= frames
        for (x in work) System.arraycopy(x, frames, x, 0, keep)
        return buf to n
    }

    /** Channel [c] of the output from the frame at [i]: stereo to mono is the mean. */
    private fun input(src: ShortArray, i: Int, c: Int): Float =
        if (inChannels == 2 && outChannels == 1) ((src[i].toInt() + src[i + 1].toInt()) / 2).toFloat()
        else src[i + minOf(c, inChannels - 1)].toFloat()

    private companion object {
        const val HALF = 32
        const val CUTOFF = 0.92
        const val BETA = 7.5
        const val MAX_PHASES = 1024
    }
}

/** A device that plays 16-bit interleaved PCM (AudioTrack, SourceDataLine...). */
interface Wfas3PcmOutput {
    val rate: Int
    val channels: Int

    /** Blocking write of [frames] samples per channel. */
    fun write(buf: ShortArray, frames: Int)

    /** Microseconds until a sample written now is heard. */
    fun pendingUs(): Long

    /**
     * Microseconds of audio the output holds when its buffer is full, which
     * is how far ahead the player writes. 0 if negligible.
     */
    val bufferUs: Long get() = 0L

    /** Extra counters of the device for the trace (underruns...), empty if none. */
    fun diag(): String = ""

    fun close()
}

/** Pulls 5 ms blocks from a playout buffer into an output, on its own thread. */
class Wfas3Player(private val output: Wfas3PcmOutput, val playout: Wfas3Playout) {
    @Volatile private var running = false
    private var thread: Thread? = null
    @Volatile var volume: Float = 1f
    @Volatile var muted: Boolean = false

    /** See [Wfas3PcmOutput.bufferUs]. */
    val bufferUs: Long get() = output.bufferUs

    // Range of the output delay the player used, for the trace.
    private val statLock = Object()
    private var pendMin = Long.MAX_VALUE
    private var pendMax = Long.MIN_VALUE

    /** Output delay range and device counters since the last call, for the trace. */
    fun stats(): String {
        val r = synchronized(statLock) {
            val s = if (pendMin <= pendMax) "pending=${pendMin / 1000}..${pendMax / 1000}ms" else "pending=-"
            pendMin = Long.MAX_VALUE; pendMax = Long.MIN_VALUE
            s
        }
        val d = try { output.diag() } catch (_: Throwable) { "" }
        return if (d.isEmpty()) r else "$r $d"
    }

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "wfas3-play").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    private fun loop() {
        val block = maxOf(1, output.rate / 200)
        val buf = ShortArray(block * output.channels)
        while (running) {
            try {
                val pend = output.pendingUs()
                synchronized(statLock) {
                    if (pend < pendMin) pendMin = pend
                    if (pend > pendMax) pendMax = pend
                }
                val playUs = Wfas3Engine.clockUs() + pend
                playout.pull(buf, block, playUs)
                val v = if (muted) 0f else volume
                if (v != 1f) for (i in buf.indices) buf[i] = (buf[i] * v).toInt().coerceIn(-32768, 32767).toShort()
                output.write(buf, block)
            } catch (_: Throwable) {
                if (!running) break
                try { Thread.sleep(5) } catch (_: InterruptedException) { break }
            }
        }
    }

    fun stop() {
        running = false
        try { thread?.join(500) } catch (_: InterruptedException) { }
        thread = null
        try { output.close() } catch (_: Throwable) { }
        playout.clear()
    }
}
