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
 * How a server delivers WFAS: to a group (multicast) or to each device.
 * Every place that starts a server (the window, its auto-start, "wfas gui
 * server" and "wfas server") asks here, so they cannot disagree.
 *
 * WFAS v2 serves RTP, HTTP, DLNA and Snapcast from its group path only (its
 * unicast path captures the audio only for its single peer), so with v2 any
 * of them forces the group. WFAS v3 feeds them from its own capture whatever
 * the delivery, so with v3 the choice stays the user's.
 *
 * Forcing the group with v3 as well, without the switch showing it, made a
 * server with the browser stream on unreachable from a phone on Wi-Fi when
 * the computer was on a cable: many routers do not carry multicast from the
 * wired side to Wi-Fi (issue #7).
 */
object ServerDelivery {

    /** True to deliver to a group. [chosen] is the user's own choice of multicast. */
    fun multicast(chosen: Boolean, v3: Boolean, rtp: Boolean, http: Boolean, dlna: Boolean, snapcast: Boolean): Boolean =
        chosen || (!v3 && (rtp || http || dlna || snapcast))

    /** True when the delivery was not chosen but forced by the other protocols. */
    fun forced(chosen: Boolean, v3: Boolean, rtp: Boolean, http: Boolean, dlna: Boolean, snapcast: Boolean): Boolean =
        !chosen && multicast(false, v3, rtp, http, dlna, snapcast)

    /**
     * Whether RTP goes to its multicast group. WFAS v3 does not hand out the
     * addresses of its clients, so with v3 RTP always goes to the group,
     * whatever the delivery of WFAS itself.
     */
    fun rtpToGroup(multicast: Boolean, v3: Boolean): Boolean = multicast || v3
}
