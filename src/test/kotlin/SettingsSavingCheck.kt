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
 * SettingsSavingCheck.kt
 *
 * The window never waits for its settings to be saved (LatestWriter), nothing
 * is lost or written out of order, and the network adapters are read again
 * only for a setting that is about the network. The slow disk here is a latch
 * the check opens by itself: no sleeps, so the result never depends on how
 * fast the computer is.
 */

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A storage that finishes a save only when the check says so. */
private class HeldStorage(name: String) {
    val written: MutableList<Int> = Collections.synchronizedList(mutableListOf())
    val threads: MutableSet<Thread> = Collections.synchronizedSet(mutableSetOf())
    val firstStarted = CountDownLatch(1)
    val open = CountDownLatch(1)
    val writer = LatestWriter<Int>(name) { v ->
        threads += Thread.currentThread()
        firstStarted.countDown()
        open.await()
        written += v
    }
}

fun settingsSavingChecks() {
    println("== saving the settings ==")

    // A storage that never answers: every submit still returns, on this very
    // thread. Were one of them to wait, this check would never end.
    val a = HeldStorage("check-a")
    a.writer.submit(1)
    a.firstStarted.await()
    for (v in 2..1000) a.writer.submit(v)
    eq("1000 changes while the first save is stuck: none waits", a.written.toList(), emptyList<Int>())
    check("a save on its way is not reported as done", !a.writer.flush(0))
    a.open.countDown()
    check("flush waits for the end", a.writer.flush())
    eq("the first one and the last one are written, in this order", a.written.toList(), listOf(1, 1000))
    check("never on the thread that asked", a.threads.none { it === Thread.currentThread() })
    eq("one thread only", a.threads.size, 1)
    check("a daemon: it does not keep the program open", a.threads.all { it.isDaemon })

    a.writer.submit(7)
    check("flush again", a.writer.flush())
    eq("a change after a pause is written too", a.written.toList(), listOf(1, 1000, 7))

    check("nothing was ever left: flush returns", LatestWriter<Int>("check-b") { }.flush())

    // One save that fails does not stop the next one.
    val kept = Collections.synchronizedList(mutableListOf<Int>())
    val failing = LatestWriter<Int>("check-c") { if (it == 1) throw java.io.IOException("disk full") else kept += it }
    failing.submit(1)
    check("a failed save ends the wait", failing.flush())
    failing.submit(2)
    check("the next one runs", failing.flush())
    eq("and is written", kept.toList(), listOf(2))

    // A read of the settings from inside the work (flush) must not wait for itself.
    val inside = CountDownLatch(1)
    lateinit var nested: LatestWriter<Int>
    nested = LatestWriter("check-d") { if (nested.flush()) inside.countDown() }
    nested.submit(1)
    check("flush on the worker returns", inside.await(30, TimeUnit.SECONDS))

    // Many threads at once: the last value of all is always the last one written.
    val seen = Collections.synchronizedList(mutableListOf<Int>())
    val shared = LatestWriter<Int>("check-e") { seen += it }
    val senders = (1..8).map { t -> Thread { for (i in 1..500) shared.submit(t * 1000 + i) }.apply { start() } }
    senders.forEach { it.join() }
    shared.submit(-1)
    check("flush after 4000 changes from 8 threads", shared.flush())
    eq("the last change is the last one written", seen.last(), -1)
    check("each thread's changes stay in order",
        (1..8).all { t -> seen.filter { it / 1000 == t }.let { it == it.sorted() } })

    println("== what reads the network adapters again ==")
    val base = ConfigManager.DEFAULTS
    val network = setOf("net.interface", "net.ipFamily", "net.usbMode", "net.usbInterface", "wfas.protocol")
    val read = mutableSetOf<String>()
    val single = mutableSetOf<String>()
    for (f in ConfigManager.fields) {
        val changed = otherValue(f, base)
        if (changed == null) { single += f.key; continue }
        if (Wfas3Desktop.networkChanged(base.app, changed.app)) read += f.key
    }
    eq("every setting tried but the one with a single valid value", single.toSet(), setOf("audio.bitDepth"))
    eq("only the ones about the network", read.toSet(), network)
    check("no change, no read", !Wfas3Desktop.networkChanged(base.app, base.app.copy()))

    println("== USB cable: taken in memory at once ==")
    // The check leaves UsbLink as it found it: off.
    check("on is a change", UsbLink.adopt(true, UsbLink.DEFAULT_USB_LATENCY_MS, "Auto"))
    check("on: cable only from this moment, before any adapter is read", UsbLink.cableOnly())
    eq("on, not looked for yet: not there", UsbLink.state.stage, UsbLink.Stage.NOT_FOUND)
    check("on: no audio on the network", !WfasPolicy.enabledOnNetwork())
    check("the same again is no change", !UsbLink.adopt(true, UsbLink.DEFAULT_USB_LATENCY_MS, "Auto"))
    check("off is a change", UsbLink.adopt(false, UsbLink.DEFAULT_USB_LATENCY_MS, "Auto"))
    eq("off at once", UsbLink.state.stage, UsbLink.Stage.DISABLED)
    check("off: nothing kept to the cable", !UsbLink.cableOnly())
}

/** [s] with another valid value for [f], or null if none of the usual ones is. */
private fun otherValue(f: CfgField, s: AllSettings): AllSettings? {
    val now = f.getter(s)
    val tries: List<Any> = f.enumValues + listOf(
        true, false, 1, 2, 5, 16, 24, 40, 120, 200, 240, 5000, 12345, 44100f, 0.25f, "x", listOf("x|y"), "x|y", "#112233", 4278190080L
    )
    return tries.firstNotNullOfOrNull { v ->
        runCatching { f.setter(s, v) }.getOrNull()?.takeIf { f.getter(it) != now }
    }
}
