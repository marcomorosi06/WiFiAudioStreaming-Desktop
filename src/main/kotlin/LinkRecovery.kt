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

import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

/**
 * A WFAS v2 session whose network went away for a while: Wi-Fi out of range,
 * a phone hotspot that drops the computer.
 *
 * The client keeps its socket and stays silent. A server that is still there
 * has never stopped sending, so the stream goes on, with the same keys, as soon
 * as the network is back: nothing is negotiated again and nobody is asked
 * anything. The probe is for a server that ended the session meanwhile: it
 * answers MODE_PROBE only when it is waiting for a client, and then the client
 * says hello again. Every message already exists in WFAS v2.
 */
class LinkRecovery(
    startedAt: Long,
    private val windowMs: Long = WINDOW_MS,
    private val silenceMs: Long = SILENCE_MS
) {
    enum class Step { NONE, LOST, PROBE, GIVE_UP }

    private var heardAt = startedAt
    private var lostAt = 0L
    private var probedAt = 0L

    @Volatile var lost = false
        private set

    /** When the wait ends, for a loss that is going on. */
    val deadline: Long get() = lostAt + windowMs

    /** The server was heard. True when that ends a loss. */
    @Synchronized
    fun heard(now: Long): Boolean {
        heardAt = now
        val back = lost
        lost = false
        return back
    }

    /** What to do now; to be called about once a second. */
    @Synchronized
    fun tick(now: Long): Step = when {
        !lost && now - heardAt > silenceMs -> {
            lost = true
            lostAt = now
            probedAt = now
            if (windowMs <= 0) Step.GIVE_UP else Step.LOST
        }
        !lost -> Step.NONE
        now >= deadline -> Step.GIVE_UP
        now - probedAt >= PROBE_INTERVAL_MS -> {
            probedAt = now
            Step.PROBE
        }
        else -> Step.NONE
    }

    companion object {
        const val SILENCE_MS = 3_000L
        const val PROBE_INTERVAL_MS = 3_000L

        /** How long a lost session is waited for. */
        const val WINDOW_MS = 600_000L

        /** The same when auto-connect has other servers to try. */
        const val SHORT_WINDOW_MS = 30_000L

        /** A multicast group silent for this long is joined again. */
        const val GROUP_SILENCE_MS = 10_000L

        /** Discovery that hears nothing for this long opens its socket again. */
        const val DISCOVERY_SILENCE_MS = 30_000L

        /**
         * The address of this device on the way to [host], or null when there is
         * no way now. Nothing is sent. After a loss it tells the same network
         * from another one where [host] may be a stranger.
         */
        fun localAddressTowards(host: String?): String? = runCatching {
            DatagramSocket().use { s ->
                s.connect(InetSocketAddress(InetAddress.getByName(host), 9))
                s.localAddress?.takeUnless { it.isAnyLocalAddress }?.hostAddress?.substringBefore('%')
            }
        }.getOrNull()
    }
}
