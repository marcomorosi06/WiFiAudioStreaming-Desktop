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

import java.util.concurrent.TimeUnit

/**
 * An output of this computer that the server can capture.
 *
 * [id] is what the system calls it (a WASAPI endpoint id, the name of a
 * PulseAudio or PipeWire sink) and does not change; [label] is the name shown,
 * unique in the list.
 */
data class CaptureDevice(val id: String, val label: String, val isDefault: Boolean)

/** The output a server captures: [id] null for the automatic choice. */
data class CaptureChoice(val id: String?, val label: String) {
    val automatic: Boolean get() = id == null

    companion object {
        val AUTO = CaptureChoice(null, "")
    }
}

/**
 * Which output of this computer the server captures (desktop issue #32), on
 * Windows and Linux with the native engine. macOS captures the whole system,
 * with nothing to choose.
 *
 * A chosen output that is not there is an error, never a reason to capture
 * another one: whoever chose one output did not agree to send the others.
 */
object CaptureDevices {

    /** What the user types, and the empty string saved, for the automatic choice. */
    const val AUTO_NAME = "auto"

    /** The sink the app creates for the microphone of the clients: not a source of the stream. */
    private const val OWN_MIC_SINK = "WFAS_VirtualMic"

    private const val MAX_LABEL = 120

    /** False where there is nothing to choose: macOS. */
    val platformSupported: Boolean
        get() = VirtualMicAutodetect.isWindows() || VirtualMicAutodetect.isLinux()

    /**
     * The outputs connected now, the default one first; null when they cannot
     * be listed (macOS, an older native library, Linux without pactl).
     */
    fun list(): List<CaptureDevice>? = when {
        VirtualMicAutodetect.isWindows() ->
            if (AudioEngine.loadLibrary()) AudioEngine.captureDevices()?.let { fromTriples(it) } else null
        VirtualMicAutodetect.isLinux() -> listLinux()
        else -> null
    }

    sealed interface Found {
        data class Ok(val choice: CaptureChoice) : Found
        data class Missing(val name: String) : Found
        data class Ambiguous(val name: String, val matches: List<CaptureDevice>) : Found
    }

    fun isAuto(spec: String?): Boolean = spec.isNullOrBlank() || spec.trim().equals(AUTO_NAME, ignoreCase = true)

    /**
     * The output [spec] names: its id, its whole name, or a part of the name
     * that only one output has. [savedLabel] is the name it had when it was
     * chosen, for the message when it is not connected.
     */
    fun resolve(spec: String?, savedLabel: String = "", devices: List<CaptureDevice>? = list()): Found {
        if (isAuto(spec)) return Found.Ok(CaptureChoice.AUTO)
        val want = spec!!.trim()
        // Without a list the engine checks the id by itself when it starts.
        if (devices == null) return Found.Ok(CaptureChoice(want, savedLabel.ifBlank { clean(want) }))
        devices.firstOrNull { it.id == want }?.let { return Found.Ok(CaptureChoice(it.id, it.label)) }
        devices.firstOrNull { it.label.equals(want, ignoreCase = true) }?.let { return Found.Ok(CaptureChoice(it.id, it.label)) }
        val matches = devices.filter { it.label.contains(want, ignoreCase = true) }
        return when (matches.size) {
            0 -> Found.Missing(savedLabel.ifBlank { clean(want) })
            1 -> Found.Ok(CaptureChoice(matches[0].id, matches[0].label))
            else -> Found.Ambiguous(clean(want), matches)
        }
    }

    /** What to tell the user, or null when the output was found. */
    fun problem(found: Found): String? = when (found) {
        is Found.Ok -> null
        is Found.Missing -> Strings.get("capture_error_missing", found.name)
        is Found.Ambiguous -> Strings.get("capture_error_ambiguous", found.name, found.matches.joinToString(", ") { it.label })
    }

    // -- Windows ------------------------------------------------------------------

    /** The list of the engine: id, name, "1" for the default, for each output. */
    internal fun fromTriples(raw: Array<String?>): List<CaptureDevice> =
        label(raw.toList().chunked(3).mapNotNull { t ->
            val id = t.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Triple(id, t.getOrNull(1).orEmpty(), t.getOrNull(2) == "1")
        })

    // -- Linux --------------------------------------------------------------------

    private fun listLinux(): List<CaptureDevice>? {
        val sinks = pactl("list", "sinks") ?: return null
        // get-default-sink came with PulseAudio 15; before, it is in the info.
        val default = pactl("get-default-sink")?.trim()?.takeIf { it.isNotEmpty() }
            ?: pactl("info")?.lineSequence()?.firstOrNull { it.startsWith("Default Sink:") }?.substringAfter(':')?.trim()
        return parseSinks(sinks, default)
    }

    /** The text of 'pactl list sinks' in the C locale. */
    internal fun parseSinks(text: String, default: String?): List<CaptureDevice> {
        val out = mutableListOf<Triple<String, String, Boolean>>()
        var name: String? = null
        var description: String? = null
        fun close() {
            name?.takeIf { it.isNotEmpty() && it != OWN_MIC_SINK }?.let { out += Triple(it, description.orEmpty(), it == default) }
            name = null; description = null
        }
        for (line in text.lineSequence()) {
            when {
                line.startsWith("Sink #") -> close()
                name == null && line.startsWith("\tName: ") -> name = line.substring(7).trim()
                description == null && line.startsWith("\tDescription: ") -> description = line.substring(14).trim().takeIf { it != "(null)" }.orEmpty()
            }
        }
        close()
        return label(out)
    }

    private fun pactl(vararg args: String): String? {
        val process = runCatching {
            ProcessBuilder(listOf("pactl") + args)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .apply { environment()["LC_ALL"] = "C" }
                .start()
        }.getOrNull() ?: return null
        // A sound server that does not answer must not block whoever asked.
        val guard = kotlin.concurrent.thread(isDaemon = true, name = "wfas-pactl") {
            if (!process.waitFor(3, TimeUnit.SECONDS)) process.destroyForcibly()
        }
        return runCatching {
            process.outputStream.close()
            val text = process.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
            guard.join()
            text.takeIf { process.exitValue() == 0 }
        }.getOrNull()
    }

    // -- Names --------------------------------------------------------------------

    /**
     * Default first. Outputs with the same name all get a number, in the order
     * of their ids: it does not depend on which one was connected first, and
     * the bare name stays ambiguous.
     */
    private fun label(found: List<Triple<String, String, Boolean>>): List<CaptureDevice> {
        val named = found.distinctBy { it.first }.map { (id, name, default) ->
            CaptureDevice(id, clean(name).ifEmpty { clean(id) }, default)
        }
        val groups = named.groupBy { it.label.lowercase() }
        return named.map { d ->
            val same = groups.getValue(d.label.lowercase())
            if (same.size == 1) d
            else d.copy(label = "${d.label} (${same.sortedBy { it.id }.indexOf(d) + 1})")
        }.sortedByDescending { it.isDefault }
    }

    /** Names come from the devices, a Bluetooth headset for one: one line, no control characters, no quotes. */
    internal fun clean(name: String): String =
        name.map { c -> if (c == '"') '\'' else if (c.isISOControl() || c.category == CharCategory.FORMAT) ' ' else c }
            .joinToString("").trim().replace(Regex(" {2,}"), " ").take(MAX_LABEL)
}
