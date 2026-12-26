/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or – as soon they will be approved by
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

import java.io.File

enum class HostOs { WINDOWS, MACOS, LINUX, OTHER }

object ConfigPaths {

    const val APP_DIR_NAME = "wfas"
    const val CONFIG_FILE_NAME = "config.json"

    val os: HostOs by lazy {
        val n = System.getProperty("os.name", "").lowercase()
        when {
            n.contains("win")                        -> HostOs.WINDOWS
            n.contains("mac") || n.contains("darwin") -> HostOs.MACOS
            n.contains("nux") || n.contains("nix") || n.contains("aix") -> HostOs.LINUX
            else                                     -> HostOs.OTHER
        }
    }

    val osLabel: String
        get() = when (os) {
            HostOs.WINDOWS -> "Windows"
            HostOs.MACOS   -> "macOS"
            HostOs.LINUX   -> "Linux"
            HostOs.OTHER   -> System.getProperty("os.name", "unknown")
        }

    private fun homeDir(): File = File(System.getProperty("user.home", "."))

    private fun envDir(name: String): File? =
        System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() }?.let { File(it) }

    fun defaultConfigDir(): File = when (os) {
        HostOs.WINDOWS -> (envDir("APPDATA") ?: File(homeDir(), "AppData/Roaming")).let { File(it, APP_DIR_NAME) }
        HostOs.MACOS   -> File(homeDir(), "Library/Application Support/$APP_DIR_NAME")
        else           -> (envDir("XDG_CONFIG_HOME") ?: File(homeDir(), ".config")).let { File(it, APP_DIR_NAME) }
    }

    /**
     * Local state that must stay on this machine (the WFAS v3 records): never
     * the roaming profile on Windows, the XDG state folder on Linux.
     */
    fun stateDir(): File = when (os) {
        HostOs.WINDOWS -> (envDir("LOCALAPPDATA") ?: File(homeDir(), "AppData/Local")).let { File(it, APP_DIR_NAME) }
        HostOs.MACOS   -> File(homeDir(), "Library/Application Support/$APP_DIR_NAME")
        else           -> (envDir("XDG_STATE_HOME") ?: File(homeDir(), ".local/state")).let { File(it, APP_DIR_NAME) }
    }

    @Volatile
    var overrideConfigFile: File? = null

    fun configFile(): File = overrideConfigFile ?: File(defaultConfigDir(), CONFIG_FILE_NAME)

    /** [stateDir], or the folder of the settings file when --config names one. */
    fun localStateDir(): File = if (overrideConfigFile != null) configDir() else stateDir()

    fun configDir(): File = configFile().parentFile ?: defaultConfigDir()

    fun tmpDir(): File = File(System.getProperty("java.io.tmpdir", "."))

    /**
     * Where the control session files are, for the help: the same place as
     * IpcAuth.runtimeDir(), worked out without creating anything.
     */
    fun portFileGlob(): String {
        val xdg = System.getenv("XDG_RUNTIME_DIR")?.trim().orEmpty()
        val dir = if (xdg.isNotEmpty() && File(xdg).isDirectory) File(xdg, "wfas")
        else File(tmpDir(), "wfas-" + (System.getProperty("user.name")?.replace(Regex("[^A-Za-z0-9_.-]"), "_") ?: "user"))
        return File(dir, "wfas-<pid>.port").path
    }

    fun sdpFile(): File = File(tmpDir(), "stream.sdp")

    fun describeForHelp(): List<Pair<String, String>> = listOf(
        "settings file"  to homeRelative(configFile().path),
        "WFAS v3 records" to homeRelative((if (overrideConfigFile != null) File(configDir(), "wfas3") else File(stateDir(), "wfas3")).path),
        "control session" to homeRelative(portFileGlob()),
        "RTP descriptor" to homeRelative(sdpFile().path)
    )

    /**
     * The help shows paths under the home folder as ~ (%USERPROFILE% on
     * Windows), so a copied or shared help text does not carry the user name.
     */
    private fun homeRelative(path: String): String {
        val home = System.getProperty("user.home")?.trimEnd('/', '\\')?.takeIf { it.isNotEmpty() } ?: return path
        if (!path.startsWith(home)) return path
        val rest = path.substring(home.length)
        if (rest.isNotEmpty() && rest[0] != '/' && rest[0] != '\\') return path
        val win = System.getProperty("os.name", "").lowercase().contains("win")
        return (if (win) "%USERPROFILE%" else "~") + rest
    }
}
