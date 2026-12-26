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
 * SnapcastIdentityCheck.kt
 *
 * The random address told to Snapcast in place of the MAC address: what it
 * looks like, that it is kept, and that the real one never takes its place.
 */

import java.io.File
import java.net.NetworkInterface

fun snapcastIdentityChecks() {
    println("== random address for Snapcast ==")
    val dir = kotlin.io.path.createTempDirectory("wfas-snapcast").toFile()
    val config = File(dir, "config.json")
    val savedOverride = ConfigPaths.overrideConfigFile
    try {
        val many = List(500) { SnapcastRandomAddress.generate() }
        check("always unicast and locally administered", many.all { SnapcastRandomAddress.isRandom(it) })
        eq("never the same twice", many.toSet().size, many.size)
        check("an address assigned by a maker is refused", !SnapcastRandomAddress.isRandom("b8:27:eb:12:34:56"))
        check("a multicast address is refused", !SnapcastRandomAddress.isRandom("03:27:eb:12:34:56"))
        check("anything else is refused", listOf("", "02", "02:00:00:00:00", "02-00-00-00-00-00").none { SnapcastRandomAddress.isRandom(it) })

        val file = File(dir, "state/${SnapcastRandomAddress.FILE_NAME}")
        val first = SnapcastRandomAddress { file }.get()
        eq("kept in its file", file.readText(), first)
        eq("the same at the next start", SnapcastRandomAddress { file }.get(), first)

        file.writeText("b8:27:eb:12:34:56")
        val repaired = SnapcastRandomAddress { file }.get()
        check("a real address written in the file is not used", SnapcastRandomAddress.isRandom(repaired))
        eq("and is replaced", file.readText(), repaired)
        eq("no temporary file is left", file.parentFile.list()?.toList(), listOf(SnapcastRandomAddress.FILE_NAME))

        val store = SnapcastRandomAddress { file }
        val before = store.get()
        store.forget()
        check("forgotten: the file is gone", !file.exists())
        check("forgotten: the next one is new", store.get() != before)

        // A file where the folder should be: nothing can be written there.
        val blocked = SnapcastRandomAddress { File(File(dir, "blocked").apply { writeText("") }, "x") }
        val unsaved = blocked.get()
        check("not writable: still a random one", SnapcastRandomAddress.isRandom(unsaved))
        eq("not writable: the same for the whole run", blocked.get(), unsaved)

        ConfigPaths.overrideConfigFile = config
        SnapcastIdentity.forget()
        val hardware = runCatching {
            NetworkInterface.getNetworkInterfaces().toList().mapNotNull { it.hardwareAddress }
                .map { m -> m.joinToString(":") { b -> "%02x".format(b) } }
        }.getOrDefault(emptyList())
        val asClient = NetworkHandler_v1.localClientId(true)
        check("a client with the option on gives the random one", SnapcastRandomAddress.isRandom(asClient) && asClient !in hardware)
        eq("the server gives the same one", SnapcastIdentity.get(), asClient)
        check("with the option off, never the random one", NetworkHandler_v1.localClientId(false) != asClient)
        eq("with --config, next to that file", File(dir, SnapcastRandomAddress.FILE_NAME).readText(), asClient)

        check("off by default", !AppSettings().snapcastRandomMac && !AppSettings().toSnapcastConfig().randomMac)
        check("the server takes it from the settings", AppSettings(snapcastRandomMac = true).toSnapcastConfig().randomMac)
        val field = ConfigManager.fields.first { it.key == "app.snapcastRandomMac" }
        eq("wfas config reads it", field.getter(ConfigManager.DEFAULTS), false)

        SnapcastIdentity.forget()
    } finally {
        ConfigPaths.overrideConfigFile = savedOverride
        dir.deleteRecursively()
    }
}
