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
 * 'wfas dlna ...': the DLNA renderers a server pushes its audio to.
 *
 * The saved list is the same as the window's (server.dlnaDevices, entries
 * "udn|name"): what is added here is pushed by 'wfas server --dlna' and by the
 * app alike. Nothing here plays anything; discovery is SSDP on the local
 * network, the same search the window runs.
 */
object DlnaCli {

    private fun dim(t: String) = Ansi.dim(t)
    private fun bold(t: String) = Ansi.bold(t)
    private fun green(t: String) = Ansi.green(t)

    fun run(cmd: DlnaCommand, args: CliArgs): Int = when (cmd) {
        is DlnaCommand.Discover -> discover(args)
        is DlnaCommand.List -> list(args)
        is DlnaCommand.Add -> add(cmd.target, args)
        is DlnaCommand.Remove -> remove(cmd.target, args)
    }

    private fun result(verb: String, vararg pairs: Pair<String, Any?>) =
        CliJson.line("command" to "dlna $verb", "schema" to CliJson.SCHEMA, *pairs)

    private fun failure(verb: String, error: String, message: String, exit: Int): Int {
        if (args.json) result(verb, "status" to "error", "error" to error, "message" to message, "exit" to exit)
        else System.err.println("wfas: $message")
        return exit
    }

    // Set by run(): the helpers above need to know whether to speak JSON.
    private var args = CliArgs()

    /** The interface the search goes out on: the option, else the saved one. */
    private fun searchInterface(a: CliArgs): java.net.NetworkInterface? {
        val saved = SettingsRepository.loadSettings().app.networkInterface
        val name = if (a.given("--interface")) a.networkIface else saved
        return NetworkHandler_v1.getActiveNetworkInterface(name)
    }

    private fun scan(a: CliArgs): List<DlnaRenderer> {
        if (!a.json && !a.quiet) System.err.println(dim("Looking for DLNA renderers on the network..."))
        return DlnaRegistry.refresh(searchInterface(a), withProtocolInfo = false)
    }

    private fun saved(): List<String> = SettingsRepository.loadSettings().app.dlnaDevices

    private fun discover(a: CliArgs): Int {
        args = a
        val found = scan(a)
        val chosen = saved()
        if (a.json) {
            found.forEachIndexed { i, r ->
                CliJson.line("command" to "dlna discover", "schema" to CliJson.SCHEMA, "index" to i + 1,
                    "name" to r.displayName, "udn" to r.udn, "address" to r.address, "model" to r.subtitle,
                    "saved" to DlnaSelection.contains(chosen, r.udn))
            }
            result("discover", "status" to "ok", "count" to found.size)
            return ExitCode.OK
        }
        if (found.isEmpty()) {
            println("  No DLNA renderer answered. Check that it is on and on this network; " +
                "--interface picks the network to search.")
            return ExitCode.NOT_FOUND
        }
        println()
        found.forEachIndexed { i, r ->
            val mark = if (DlnaSelection.contains(chosen, r.udn)) green("  saved") else ""
            println("  " + bold("${i + 1}") + "  " + r.displayName + "  " + dim(r.subtitle) + mark)
        }
        println()
        println(dim("  Add one with: wfas dlna add <n>   (or its name)"))
        return ExitCode.OK
    }

    private fun list(a: CliArgs): Int {
        args = a
        val chosen = saved()
        if (a.json) {
            chosen.forEachIndexed { i, e ->
                CliJson.line("command" to "dlna list", "schema" to CliJson.SCHEMA, "index" to i + 1,
                    "name" to DlnaSelection.nameOf(e), "udn" to DlnaSelection.udnOf(e))
            }
            result("list", "status" to "ok", "count" to chosen.size)
            return ExitCode.OK
        }
        if (chosen.isEmpty()) {
            println("  No DLNA renderer saved. Find them with 'wfas dlna discover', then 'wfas dlna add <n>'.")
            return ExitCode.OK
        }
        chosen.forEachIndexed { i, e ->
            println("  " + bold("${i + 1}") + "  " + DlnaSelection.nameOf(e) + "  " + dim(DlnaSelection.udnOf(e)))
        }
        return ExitCode.OK
    }

    /** An exact name or UDN, its number in the list (2, or #2 quoted), or a fragment of a name that matches only one. */
    private fun <T> pick(target: String, items: List<T>, name: (T) -> String, udn: (T) -> String): T? {
        val t = target.trim()
        items.firstOrNull { udn(it).equals(t, true) || udn(it).equals("uuid:$t", true) }?.let { return it }
        items.firstOrNull { name(it).equals(t, true) }?.let { return it }
        CliSelector.number(t)?.let { return items.getOrNull(it - 1) }
        return items.filter { name(it).contains(t, true) }.singleOrNull()
    }

    private fun add(target: String, a: CliArgs): Int {
        args = a
        if (a.noConfig) return failure("add", "usage",
            "--no-config never writes the settings, so there is nowhere to save a renderer.", ExitCode.USAGE_ERROR)
        val found = scan(a)
        val r = pick(target, found, { it.displayName }, { it.udn })
            ?: return failure("add", "not_found",
                "No renderer found as '$target'" + (if (CliSelector.number(target) != null) ": the list has no number $target" else "") +
                    ". 'wfas dlna discover' lists them.", ExitCode.NOT_FOUND)
        val s = SettingsRepository.loadSettings()
        if (DlnaSelection.contains(s.app.dlnaDevices, r.udn)) {
            if (a.json) result("add", "status" to "ok", "name" to r.displayName, "udn" to r.udn, "already" to true)
            else println("  ${r.displayName} is already saved.")
            return ExitCode.OK
        }
        SettingsRepository.saveSettings(s.copy(app = s.app.copy(
            dlnaDevices = s.app.dlnaDevices + DlnaSelection.encode(r.udn, r.displayName))))
        if (a.json) result("add", "status" to "ok", "name" to r.displayName, "udn" to r.udn, "already" to false)
        else println("  " + green("+") + "  ${r.displayName} saved. 'wfas server --dlna' pushes to it.")
        return ExitCode.OK
    }

    private fun remove(target: String, a: CliArgs): Int {
        args = a
        if (a.noConfig) return failure("remove", "usage",
            "--no-config never writes the settings, so nothing can be removed from them.", ExitCode.USAGE_ERROR)
        val s = SettingsRepository.loadSettings()
        val chosen = s.app.dlnaDevices
        val keep = if (target.equals("all", true)) emptyList() else {
            val e = pick(target, chosen, { DlnaSelection.nameOf(it) }, { DlnaSelection.udnOf(it) })
                ?: return failure("remove", "not_found",
                    "No saved renderer is '$target'" + (if (CliSelector.number(target) != null) ": the list has no number $target" else "") +
                        ". 'wfas dlna list' shows them.", ExitCode.NOT_FOUND)
            chosen - e
        }
        SettingsRepository.saveSettings(s.copy(app = s.app.copy(dlnaDevices = keep)))
        val removed = chosen.size - keep.size
        if (a.json) result("remove", "status" to "ok", "removed" to removed)
        else println("  Removed $removed renderer" + (if (removed == 1) "." else "s."))
        return ExitCode.OK
    }
}
