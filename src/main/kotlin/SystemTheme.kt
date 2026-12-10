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

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/*
 * Whether the desktop asks for a dark theme. Compose's isSystemInDarkTheme
 * reads it on Windows and macOS, but on Linux it always answers light, so
 * the System theme came out light on a dark Plasma. On Linux the answer is
 * read here instead, in this order:
 *  1. the XDG desktop portal's org.freedesktop.appearance color-scheme
 *     (1 dark, 2 light, 0 no preference), which Plasma 5.24+ and 6, GNOME
 *     42+ and most others give: through gdbus, else busctl;
 *  2. Plasma's own colours, ~/.config/kdeglobals: the window background of
 *     the colour scheme, dark when its luminance is under one half;
 *  3. GNOME's settings: color-scheme 'prefer-dark', or a GTK theme whose
 *     name says dark;
 *  4. GTK_THEME ending in ":dark".
 * Nothing found means light, as before. It is read again every few seconds,
 * so a change in the desktop's settings follows without a restart. The
 * commands run with fixed arguments (no shell) and a short timeout.
 */
object SystemTheme {

    private const val POLL_MS = 4_000L
    private const val TIMEOUT_S = 2L

    private val linux = System.getProperty("os.name", "").lowercase().contains("linux")

    /** Dark, light, or null when the desktop does not say. */
    fun linuxPrefersDark(): Boolean? =
        portal() ?: kde() ?: gnome() ?: gtkEnv()

    private fun run(vararg cmd: String): String? = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        if (!p.waitFor(TIMEOUT_S, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return null
        }
        if (p.exitValue() != 0) return null
        p.inputStream.bufferedReader().readText()
    }.getOrNull()

    private fun portal(): Boolean? {
        val args = arrayOf("org.freedesktop.appearance", "color-scheme")
        val out = run(
            "gdbus", "call", "--session",
            "--dest", "org.freedesktop.portal.Desktop",
            "--object-path", "/org/freedesktop/portal/desktop",
            "--method", "org.freedesktop.portal.Settings.Read", *args,
        ) ?: run(
            "busctl", "--user", "call",
            "org.freedesktop.portal.Desktop", "/org/freedesktop/portal/desktop",
            "org.freedesktop.portal.Settings", "Read", "ss", *args,
        ) ?: return null
        // gdbus: (<<uint32 1>>,)   busctl: v v u 1
        val value = Regex("""uint32 (\d)|\bu (\d)""").find(out)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
        return when (value) {
            "1" -> true
            "2" -> false
            else -> null
        }
    }

    private fun kde(): Boolean? {
        val home = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.config")
        val file = File(home, "kdeglobals")
        if (!file.isFile) return null
        var section = ""
        for (raw in runCatching { file.readLines() }.getOrDefault(emptyList())) {
            val line = raw.trim()
            if (line.startsWith("[")) {
                section = line
                continue
            }
            if (section == "[Colors:Window]" && line.startsWith("BackgroundNormal=")) {
                val rgb = line.substringAfter('=').split(',').mapNotNull { it.trim().toIntOrNull() }
                if (rgb.size >= 3) {
                    val luminance = (0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2]) / 255.0
                    return luminance < 0.5
                }
            }
        }
        return null
    }

    private fun gnome(): Boolean? {
        val scheme = run("gsettings", "get", "org.gnome.desktop.interface", "color-scheme")?.trim()
        if (scheme != null) {
            if (scheme.contains("prefer-dark")) return true
            if (scheme.contains("prefer-light")) return false
        }
        val gtk = run("gsettings", "get", "org.gnome.desktop.interface", "gtk-theme")?.lowercase() ?: return null
        return if (gtk.contains("dark")) true else null
    }

    private fun gtkEnv(): Boolean? =
        System.getenv("GTK_THEME")?.takeIf { it.isNotBlank() }?.let { if (it.lowercase().endsWith(":dark")) true else null }

    /** Whether the system asks for dark, following changes; Compose's answer outside Linux. */
    @Composable
    fun isDark(): Boolean {
        if (!linux) return isSystemInDarkTheme()
        // Read once before the first frame, so a dark desktop never flashes light.
        var dark by remember { mutableStateOf(linuxPrefersDark() ?: false) }
        LaunchedEffect(Unit) {
            while (true) {
                dark = withContext(Dispatchers.IO) { linuxPrefersDark() } ?: false
                delay(POLL_MS)
            }
        }
        return dark
    }
}
