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

import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Keeps the computer from going to sleep by itself while it plays a stream:
 * the desktop side of the wake and Wi-Fi locks of the Android app. The screen
 * may still turn off, and the user can always suspend by hand.
 *
 *  - Windows: SetThreadExecutionState, plus the media streaming mode of the
 *    Wi-Fi interfaces, which holds back background scans and power save.
 *  - macOS: caffeinate, tied to this process.
 *  - Linux: the inhibitor of the desktop, else the one of systemd.
 *
 * macOS and Linux offer no way to change the Wi-Fi power save without
 * administrator rights, so there it is left alone.
 *
 * Best effort: when the system refuses, the stream plays as before. All the
 * work runs on one thread of its own, never on the audio or network ones, and
 * nothing outlives the app, even when it is killed.
 */
object StreamKeepAwake {

    /** What one receiver asks for. Each receiver has its own. */
    class Hold internal constructor(private val owner: String) {
        @Volatile private var on = false

        /** Cheap when nothing changes, so it can be called at every status update. */
        fun set(value: Boolean) {
            if (on == value) return
            synchronized(this) {
                if (on == value) return
                on = value
                change(this, value, owner)
            }
        }
    }

    internal interface Backend {
        fun start(): Boolean
        fun stop()
    }

    private val holders = HashSet<Hold>()

    // Windows ties the execution state to the thread that set it, so it must
    // always be this one, and it must stay alive.
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "stream-keep-awake").apply { isDaemon = true }
    }

    // Used by the worker only.
    private val backend: Backend? by lazy {
        when (ConfigPaths.os) {
            HostOs.WINDOWS -> WindowsBackend
            HostOs.MACOS   -> ProcessBackend { listOf(macCommand()) }
            HostOs.LINUX   -> ProcessBackend { linuxCommands() }
            HostOs.OTHER   -> null
        }
    }
    private var active = false

    fun newHold(owner: String): Hold = Hold(owner)

    private fun change(hold: Hold, on: Boolean, owner: String) {
        synchronized(holders) { if (on) holders.add(hold) else holders.remove(hold) }
        AppDebug.log("[AWAKE] $owner: ${if (on) "held" else "released"}")
        runCatching { worker.execute(::apply) }
    }

    private fun apply() {
        val wanted = synchronized(holders) { holders.isNotEmpty() }
        if (wanted == active) return
        active = wanted
        runCatching {
            if (wanted) {
                if (backend?.start() != true) AppDebug.log("[AWAKE] sleep not inhibited: nothing available on this system")
            } else {
                backend?.stop()
            }
        }.onFailure { AppDebug.log("[AWAKE] failed: ${it.javaClass.simpleName}: ${it.message}") }
    }

    // -- macOS and Linux: a helper process ----------------------------------

    private fun macCommand() =
        listOf("/usr/bin/caffeinate", "-i", "-w", ProcessHandle.current().pid().toString())

    /**
     * cat only waits: its input is a pipe from this process, so it ends, and
     * the inhibitor with it, as soon as the app closes it or dies.
     */
    private fun linuxCommands(): List<List<String>> {
        val app = Strings.get("app_title")
        val why = Strings.get("keep_awake_reason")
        val desktop = LinuxTray.desktop()
        return buildList {
            if (LinuxTray.isKde()) add(listOf("kde-inhibit", "--power", "cat"))
            if (listOf("gnome", "unity", "cinnamon", "budgie").any { it in desktop }) {
                add(listOf("gnome-session-inhibit", "--app-id", "wfas", "--reason", why, "--inhibit", "suspend", "cat"))
            }
            add(listOf("systemd-inhibit", "--what=idle", "--mode=block", "--who=$app", "--why=$why", "cat"))
        }
    }

    internal class ProcessBackend(private val commands: () -> List<List<String>>) : Backend {
        private var process: Process? = null

        override fun start(): Boolean {
            for (command in commands()) {
                val p = runCatching {
                    ProcessBuilder(command)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                }.getOrNull() ?: continue
                // One that cannot reach its service ends at once: try the next.
                if (!p.waitFor(START_CHECK_MS, TimeUnit.MILLISECONDS)) {
                    process = p
                    AppDebug.log("[AWAKE] sleep inhibited by ${command.first()}")
                    return true
                }
            }
            return false
        }

        override fun stop() {
            val p = process ?: return
            process = null
            runCatching { p.outputStream.close() }
            if (!p.waitFor(STOP_WAIT_MS, TimeUnit.MILLISECONDS)) p.destroy()
        }
    }

    private const val START_CHECK_MS = 400L
    private const val STOP_WAIT_MS = 200L

    // -- Windows --------------------------------------------------------------

    private object WindowsBackend : Backend {
        private const val ES_CONTINUOUS = 0x80000000.toInt()
        private const val ES_SYSTEM_REQUIRED = 0x00000001
        private const val WLAN_CLIENT_VERSION = 2
        private const val WLAN_OPCODE_MEDIA_STREAMING = 3
        // WLAN_INTERFACE_INFO_LIST: two DWORDs, then entries made of a GUID,
        // WCHAR[256] and a DWORD.
        private const val LIST_HEADER_BYTES = 8L
        private const val LIST_ENTRY_BYTES = 532L

        private var wlan: Pointer? = null

        override fun start(): Boolean {
            val ok = executionState(ES_CONTINUOUS or ES_SYSTEM_REQUIRED)
            runCatching { openWlan() }
                .onFailure { AppDebug.log("[AWAKE] Wi-Fi streaming mode not set: ${it.message}") }
            return ok
        }

        override fun stop() {
            executionState(ES_CONTINUOUS)
            val h = wlan ?: return
            wlan = null
            runCatching { streamingMode(h, false) }
            // Windows also drops the mode of a handle that is closed.
            runCatching { call("WlanCloseHandle", h, null) }
        }

        private fun executionState(flags: Int): Boolean = runCatching {
            Function.getFunction("kernel32", "SetThreadExecutionState", Function.ALT_CONVENTION)
                .invokeInt(arrayOf<Any?>(flags)) != 0
        }.getOrDefault(false)

        private fun call(name: String, vararg args: Any?): Int =
            Function.getFunction("wlanapi", name, Function.ALT_CONVENTION).invokeInt(arrayOf(*args))

        private fun openWlan() {
            val handle = PointerByReference()
            // Fails where there is no Wi-Fi: nothing to do then.
            if (call("WlanOpenHandle", WLAN_CLIENT_VERSION, null, IntByReference(), handle) != 0) return
            wlan = handle.value
            streamingMode(handle.value, true)
        }

        private fun streamingMode(handle: Pointer, on: Boolean) {
            val ref = PointerByReference()
            if (call("WlanEnumInterfaces", handle, null, ref) != 0) return
            val list = ref.value ?: return
            try {
                val value = Memory(4).apply { setInt(0, if (on) 1 else 0) }
                for (i in 0 until list.getInt(0)) {
                    val guid = list.share(LIST_HEADER_BYTES + i * LIST_ENTRY_BYTES)
                    val rc = call("WlanSetInterface", handle, guid, WLAN_OPCODE_MEDIA_STREAMING, 4, value, null)
                    if (rc != 0) AppDebug.log("[AWAKE] Wi-Fi streaming mode refused, code $rc")
                }
            } finally {
                Function.getFunction("wlanapi", "WlanFreeMemory", Function.ALT_CONVENTION).invokeVoid(arrayOf<Any?>(list))
            }
        }
    }
}
