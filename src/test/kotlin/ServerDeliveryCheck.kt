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
 * ServerDeliveryCheck.kt
 *
 * How a server delivers WFAS (ServerDelivery), the cause of issue #7: with
 * the browser stream on, the server went to multicast without the switch
 * showing it, and a phone on Wi-Fi never heard a computer on a cable.
 */

fun serverDeliveryChecks() {
    println("== server delivery (issue #7) ==")

    // Issue #7: WFAS v3, unicast chosen, HTTP on: stays unicast.
    check("v3 + HTTP, unicast chosen: unicast",
        !ServerDelivery.multicast(chosen = false, v3 = true, rtp = false, http = true, dlna = false, snapcast = false))
    check("v3 + RTP, unicast chosen: unicast",
        !ServerDelivery.multicast(false, true, true, false, false, false))
    check("v3 + DLNA, unicast chosen: unicast",
        !ServerDelivery.multicast(false, true, false, false, true, false))
    check("v3 + Snapcast, unicast chosen: unicast",
        !ServerDelivery.multicast(false, true, false, false, false, true))
    check("v3 + all four, unicast chosen: unicast",
        !ServerDelivery.multicast(false, true, true, true, true, true))
    check("v3, multicast chosen: multicast",
        ServerDelivery.multicast(true, true, false, false, false, false))
    check("v3 + HTTP, nothing forced",
        !ServerDelivery.forced(false, true, false, true, false, false))

    // WFAS v2 still needs its group path for the other protocols.
    check("v2 + HTTP, unicast chosen: multicast (v2 serves HTTP from its group path)",
        ServerDelivery.multicast(false, false, false, true, false, false))
    check("v2 + HTTP: forced, so the switch must say so",
        ServerDelivery.forced(false, false, false, true, false, false))
    check("v2 alone, unicast chosen: unicast",
        !ServerDelivery.multicast(false, false, false, false, false, false))
    check("v2, multicast chosen: not 'forced'",
        !ServerDelivery.forced(true, false, true, true, false, false))

    // The whole table against the rule written out.
    var rows = 0
    for (mask in 0 until 64) {
        val chosen = mask and 1 != 0
        val v3 = mask and 2 != 0
        val rtp = mask and 4 != 0
        val http = mask and 8 != 0
        val dlna = mask and 16 != 0
        val snap = mask and 32 != 0
        val others = rtp || http || dlna || snap
        val want = if (v3) chosen else chosen || others
        val got = ServerDelivery.multicast(chosen, v3, rtp, http, dlna, snap)
        if (got != want) check("table row $mask", false, "got=$got want=$want")
        if (ServerDelivery.forced(chosen, v3, rtp, http, dlna, snap) != (got && !chosen))
            check("forced, table row $mask", false)
        if (v3 && got != chosen) check("v3 follows the choice, row $mask", false)
        rows++
    }
    eq("table rows checked", rows, 64)

    // RTP: with v3 always to its group, whatever the delivery of WFAS.
    check("RTP with v3 unicast: to the group", ServerDelivery.rtpToGroup(false, true))
    check("RTP with v3 multicast: to the group", ServerDelivery.rtpToGroup(true, true))
    check("RTP with v2 unicast: not to the group", !ServerDelivery.rtpToGroup(false, false))
    check("RTP with v2 multicast: to the group", ServerDelivery.rtpToGroup(true, false))
}
