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

object CliPathInstaller {

    private val osName = System.getProperty("os.name", "").lowercase()
    val isWindows = osName.contains("win")
    val isMac     = osName.contains("mac") || osName.contains("darwin")
    val isLinux   = !isWindows && !isMac

    private val macSymlinkTarget = "/usr/local/bin/wfas"

    private val WINDOWS_VM_OPTIONS = listOf("-XX:UseAVX=2")

    /**
     * Passed by the shims unless --debug is among the arguments: without it,
     * JDK 24 and later print a warning on every start because the app loads
     * its JNI libraries (AudioEngine, wfas3, FFmpeg) with System.load.
     */
    private const val NATIVE_ACCESS = "--enable-native-access=ALL-UNNAMED"

    sealed class InstallResult {
        object Success   : InstallResult()
        /** The user dismissed the macOS administrator prompt: not an error. */
        object Cancelled : InstallResult()
        data class Failure(val reason: String) : InstallResult()
    }

    // ── Windows helpers ───────────────────────────────────────────────────────

    internal fun resolveWindowsExePath(): String? {
        val fromProcess = ProcessHandle.current().info().command().orElse(null)
        if (fromProcess != null
            && fromProcess.endsWith(".exe", ignoreCase = true)
            && !fromProcess.contains("java", ignoreCase = true)
            && !fromProcess.contains("jdk", ignoreCase = true)
            && !fromProcess.contains("jre", ignoreCase = true)) {
            return fromProcess
        }
        val resourcesDir = System.getProperty("compose.application.resources.dir")
        if (resourcesDir != null) {
            val installDir = File(resourcesDir).parentFile?.parentFile
            val exe = installDir?.listFiles()
                ?.firstOrNull { it.extension.equals("exe", ignoreCase = true) }
            if (exe != null) return exe.absolutePath
        }
        return findWindowsExeViaRegistry()
    }

    private fun findWindowsExeViaRegistry(): String? {
        val ps = """
            ${'$'}keywords = @('WiFiAudioStreaming', 'WiFi Audio Streaming', 'wfas')
            ${'$'}roots = @(
                'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall',
                'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall',
                'HKLM:\Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall'
            )
            foreach (${'$'}root in ${'$'}roots) {
                Get-ChildItem ${'$'}root -ErrorAction SilentlyContinue | ForEach-Object {
                    ${'$'}props = ${'$'}_ | Get-ItemProperty -ErrorAction SilentlyContinue
                    ${'$'}name  = ${'$'}props.DisplayName
                    ${'$'}loc   = ${'$'}props.InstallLocation
                    if (${'$'}name -and ${'$'}loc) {
                        foreach (${'$'}kw in ${'$'}keywords) {
                            if (${'$'}name -like "*${'$'}kw*" -or ${'$'}loc -like "*${'$'}kw*") {
                                ${'$'}exe = Get-ChildItem ${'$'}loc -Filter '*.exe' -ErrorAction SilentlyContinue |
                                    Where-Object { ${'$'}_.Name -notmatch '^(unins|uninst)' } |
                                    Select-Object -First 1
                                if (${'$'}exe) { Write-Output ${'$'}exe.FullName; exit }
                            }
                        }
                    }
                }
            }
        """.trimIndent()
        return runCatching {
            val proc = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", ps)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor()
            out.takeIf { it.isNotEmpty() && it.endsWith(".exe", ignoreCase = true) }
        }.getOrNull()
    }

    private fun wfasBatDir(): File =
        File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "wfas")

    private fun isInWindowsUserPath(dir: String): Boolean {
        val ps = """
            ${'$'}cur = [Environment]::GetEnvironmentVariable('PATH', 'User')
            if ((${'$'}cur -split ';') -contains '${psQuote(dir)}') { exit 0 } else { exit 1 }
        """.trimIndent()
        return runCatching {
            ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", ps)
                .start().waitFor() == 0
        }.getOrDefault(false)
    }

    // ── Linux helpers ─────────────────────────────────────────────────────────

    private fun wfasScriptDir(): File =
        File(System.getProperty("user.home"), ".local/bin")

    private fun wfasScriptFile(): File = File(wfasScriptDir(), "wfas")

    /**
     * What the Linux shim needs. appDir is the directory holding the app jars
     * and the Skiko native library; it is null when there is no such single
     * directory (development build with jars spread across the Gradle cache),
     * and then -Dskiko.library.path is not passed at all, so Skiko extracts
     * its own library from its jar.
     */
    internal data class LinuxPaths(
        val javaExe: String,
        val classPath: String,
        val resourcesDir: String,
        val appDir: String?
    )

    private fun resolveLinuxInstallPaths(): LinuxPaths? {
        val resourcesDirProp = System.getProperty("compose.application.resources.dir")
        val javaExeFromProcess = ProcessHandle.current().info().command().orElse(null)

        // Helper: given an install root directory, try to resolve java + classpath.
        // Uses the bundled JRE if present, otherwise falls back to system "java".
        // Returns a result only if lib/app exists (contains the application JARs).
        fun resolveFromRoot(root: File): LinuxPaths? {
            val appDir = File(root, "lib/app")
            if (!appDir.isDirectory) return null
            val bundledJava = File(root, "lib/runtime/bin/java")
            val javaExe = if (bundledJava.exists()) bundledJava.absolutePath else "java"
            val resDir = File(appDir, "resources").takeIf { it.isDirectory }?.absolutePath ?: ""
            return LinuxPaths(javaExe, "${appDir.absolutePath}/*", resDir, appDir.absolutePath)
        }

        // 1. jpackage.app-path — set by the JPackage native launcher (RPM/DEB/distributable).
        // The launcher binary is at <root>/bin/<name>, so two parentFile calls reach <root>.
        val jpackageAppPath = System.getProperty("jpackage.app-path")
        if (!jpackageAppPath.isNullOrEmpty()) {
            val installRoot = File(jpackageAppPath).parentFile?.parentFile
            if (installRoot != null) {
                resolveFromRoot(installRoot)?.let { return it }
            }
        }

        // 2. compose.application.resources.dir points to <root>/lib/app/resources.
        // Walking up two levels gives <root>/lib, one more gives <root>.
        if (!resourcesDirProp.isNullOrEmpty()) {
            val installRoot = File(resourcesDirProp).parentFile?.parentFile?.parentFile
            if (installRoot != null) {
                resolveFromRoot(installRoot)?.let { return it }
            }
            // Legacy path: resources dir is directly inside lib/ (older Compose layout)
            val appDir  = File(resourcesDirProp).parentFile
            val libDir  = appDir?.parentFile
            val javaExe = libDir?.let { File(it, "runtime/bin/java") }
            if (javaExe != null && javaExe.exists()) {
                return LinuxPaths(javaExe.absolutePath, "${appDir!!.absolutePath}/*", resourcesDirProp, appDir.absolutePath)
            }
        }

        val cp = System.getProperty("java.class.path").orEmpty()
        val cpEntries = cp.split(File.pathSeparator).filter { it.isNotEmpty() }.map { File(it) }

        // 3. Every classpath entry is a jar inside one <root>/lib/app directory:
        // the distributable or an installed package started through java directly
        // (for example by an older shim). Use the install layout, not the raw classpath.
        val jarDirs = cpEntries.map { it.absoluteFile.parentFile }.distinct()
        if (cpEntries.isNotEmpty() && cpEntries.all { it.name.endsWith(".jar") } && jarDirs.size == 1) {
            val dir = jarDirs.single()
            if (dir != null && dir.name == "app" && dir.parentFile?.name == "lib") {
                dir.parentFile?.parentFile?.let { root -> resolveFromRoot(root)?.let { return it } }
            }
        }

        // 4. Known default install location (RPM/DEB installed via package manager)
        val standardInstall = File("/opt/wifi-audio-streaming")
        if (standardInstall.exists()) {
            resolveFromRoot(standardInstall)?.let { return it }
        }

        // 5. Development build fallback: current JVM process + full classpath.
        // Only applies when the current process IS a java binary (not a native launcher).
        // No app directory here: the jars live in many places.
        val javaExe = javaExeFromProcess ?: return null
        if (!File(javaExe).name.lowercase().startsWith("java")) return null
        if (cp.isEmpty()) return null
        val resDir = resourcesDirProp
            ?: cpEntries.firstOrNull { it.isDirectory && File(it, "version.properties").exists() }
                ?.absolutePath
            ?: ""
        return LinuxPaths(javaExe, cp, resDir, null)
    }

    /**
     * Body of the Linux shim; values are single-quoted so no path can break the script.
     * The app needs Java 17 or later, which always accepts --enable-native-access: it
     * keeps the JVM quiet about the JNI libraries the app loads (JDK 24 and later warn
     * on every start). With --debug the shim leaves it out, so those warnings show.
     */
    internal fun linuxShimScript(p: LinuxPaths): String {
        val opts = buildString {
            append("\$WFAS_NATIVE ")
            if (p.appDir != null) append("\"-Dskiko.library.path=\$WFAS_APPDIR\" ")
            append("-Dcompose.application.configure.swing.globals=true ")
            append("\"-Dcompose.application.resources.dir=\$WFAS_RESDIR\" ")
            append("-cp \"\$WFAS_CP\" MainKt")
        }
        return "#!/bin/sh\n" +
            "WFAS_JAVA=${shellQuote(p.javaExe)}\n" +
            "WFAS_CP=${shellQuote(p.classPath)}\n" +
            "WFAS_RESDIR=${shellQuote(p.resourcesDir)}\n" +
            (if (p.appDir != null) "WFAS_APPDIR=${shellQuote(p.appDir)}\n" else "") +
            "WFAS_NATIVE=$NATIVE_ACCESS\n" +
            "for WFAS_ARG in \"\$@\"; do [ \"\$WFAS_ARG\" = --debug ] && WFAS_NATIVE=; done\n" +
            "if [ \$# -eq 0 ]; then\n" +
            "    exec \"\$WFAS_JAVA\" $opts --cli-no-args\n" +
            "else\n" +
            "    exec \"\$WFAS_JAVA\" $opts \"\$@\"\n" +
            "fi\n"
    }

    /**
     * True for a Linux shim written by the old installer that put the whole
     * classpath into WFAS_APPDIR (and so into -Dskiko.library.path), which
     * made Skiko fail with UnsatisfiedLinkError at startup.
     */
    internal fun isBrokenLinuxShim(body: String): Boolean {
        val line = body.lineSequence().firstOrNull { it.startsWith("WFAS_APPDIR=") } ?: return false
        return line.removePrefix("WFAS_APPDIR=").contains(".jar" + File.pathSeparator)
    }

    /** Appends an export line to ~/.bashrc and ~/.profile if dir is not in PATH. */
    private fun ensureInLinuxPath(dir: String) {
        val currentPath = System.getenv("PATH") ?: ""
        if (currentPath.split(":").contains(dir)) return
        val home = System.getProperty("user.home")
        val exportLine = "\nexport PATH=\"$dir:\$PATH\""
        for (rc in listOf(".bashrc", ".profile")) {
            val f = File(home, rc)
            runCatching {
                if (f.exists() && !f.readText().contains(dir)) {
                    f.appendText(exportLine)
                }
            }
        }
    }

    // ── Public API ────────────────────────────────────────────────────────────

    fun isInstalled(): Boolean = when {
        isWindows -> {
            val bat = File(wfasBatDir(), "wfas.bat")
            bat.exists() && isInWindowsUserPath(wfasBatDir().absolutePath)
        }
        isLinux -> wfasScriptFile().exists()
        else    -> {
            // Same canonical comparison used by installMac() to verify the link,
            // so a fresh install is never reported as missing.
            val link = File(macSymlinkTarget)
            val exe = ProcessHandle.current().info().command().orElse(null)
            if (!link.exists() || exe == null) false
            else runCatching { link.canonicalFile == File(exe).canonicalFile }.getOrDefault(false)
        }
    }

    /**
     * Gli shim generati prima passavano "--help" quando invocati senza argomenti,
     * quindi `wfas` da solo scaricava tutto l'help. Reinstalla in silenzio lo shim
     * gia' presente se contiene ancora quella forma, cosi' chi ha una vecchia
     * installazione non deve rifare il setup a mano.
     */
    fun refreshIfOutdated() {
        runCatching {
            val shim = when {
                isWindows -> File(wfasBatDir(), "wfas.bat")
                isLinux   -> wfasScriptFile()
                else      -> return
            }
            if (!shim.exists()) return
            val body = shim.readText()
            val legacy = body.contains("MainKt --help")
            val missingVmOptions = isWindows && !body.contains("WFAS_VMOPTS")
            val brokenAppDir = isLinux && isBrokenLinuxShim(body)
            // Shims written before WFAS_NATIVE let the JVM warn on every start.
            val noNativeAccess = !body.contains("WFAS_NATIVE")
            if (!legacy && !missingVmOptions && !brokenAppDir && !noNativeAccess) return
            install()
        }
    }

    fun install(): InstallResult = when {
        isWindows -> installWindows()
        isMac     -> installMac()
        isLinux   -> installLinux()
        else      -> InstallResult.Failure("Unsupported OS")
    }

    // ── Per-platform install ──────────────────────────────────────────────────

    private fun installWindows(): InstallResult {
        val exePath = resolveWindowsExePath()
            ?: return InstallResult.Failure("Cannot determine executable path.\nRun the installed app, not the development build.")

        val wfasDir = wfasBatDir()
        runCatching { wfasDir.mkdirs() }
            .onFailure { return InstallResult.Failure("Cannot create ${wfasDir.absolutePath}: ${it.message}") }

        val installDir   = File(exePath).parent ?: return InstallResult.Failure("Cannot determine install directory")
        val javaExe      = "$installDir\\runtime\\bin\\java.exe"
        val appDir       = "$installDir\\app"
        val cpWildcard   = "$appDir\\*"
        val resourcesDir = "$appDir\\resources"

        val bat = File(wfasDir, "wfas.bat")
        runCatching {
            bat.writeText(
                "@echo off\r\n" +
                "setlocal\r\n" +
                "set \"WFAS_JAVA=$javaExe\"\r\n" +
                "set \"WFAS_CP=$cpWildcard\"\r\n" +
                "set \"WFAS_RESDIR=$resourcesDir\"\r\n" +
                "set \"WFAS_APPDIR=$appDir\"\r\n" +
                "set \"WFAS_VMOPTS=${WINDOWS_VM_OPTIONS.joinToString(" ")}\"\r\n" +
                "set \"WFAS_NATIVE=$NATIVE_ACCESS\"\r\n" +
                "for %%A in (%*) do if /I \"%%~A\"==\"--debug\" set \"WFAS_NATIVE=\"\r\n" +
                "if \"%~1\"==\"\" (\r\n" +
                "    \"%WFAS_JAVA%\" %WFAS_VMOPTS% %WFAS_NATIVE% \"-Dskiko.library.path=%WFAS_APPDIR%\" -Dcompose.application.configure.swing.globals=true \"-Dcompose.application.resources.dir=%WFAS_RESDIR%\" -cp \"%WFAS_CP%\" MainKt --cli-no-args\r\n" +
                ") else (\r\n" +
                "    \"%WFAS_JAVA%\" %WFAS_VMOPTS% %WFAS_NATIVE% \"-Dskiko.library.path=%WFAS_APPDIR%\" -Dcompose.application.configure.swing.globals=true \"-Dcompose.application.resources.dir=%WFAS_RESDIR%\" -cp \"%WFAS_CP%\" MainKt %*\r\n" +
                ")\r\n"
            )
        }.onFailure { return InstallResult.Failure("Cannot write wfas.bat: ${it.message}") }

        val dir = wfasDir.absolutePath
        val psAddPath = """
            ${'$'}dir = '${psQuote(dir)}'
            ${'$'}scope = 'User'
            ${'$'}cur = [Environment]::GetEnvironmentVariable('PATH', ${'$'}scope)
            ${'$'}entries = (${'$'}cur -split ';') | Where-Object { ${'$'}_ -ne ${'$'}dir -and ${'$'}_ -ne '' }
            ${'$'}entries += ${'$'}dir
            [Environment]::SetEnvironmentVariable('PATH', (${'$'}entries -join ';'), ${'$'}scope)
        """.trimIndent()

        val result = runCatching {
            ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-Command", psAddPath)
                .inheritIO()
                .start()
                .waitFor()
        }.getOrElse { return InstallResult.Failure("PowerShell error: ${it.message}") }

        return if (result == 0) InstallResult.Success
               else InstallResult.Failure("PowerShell exited with code $result")
    }

    private fun installLinux(): InstallResult {
        val paths = resolveLinuxInstallPaths()
            ?: return InstallResult.Failure(
                "Cannot determine install directory.\n\n" +
                "Diagnostic info:\n" +
                "  jpackage.app-path = ${System.getProperty("jpackage.app-path") ?: "(null)"}\n" +
                "  process command   = ${ProcessHandle.current().info().command().orElse("(empty)")}\n" +
                "  java.class.path   = ${System.getProperty("java.class.path")?.take(120) ?: "(null)"}\n" +
                "  compose.res.dir   = ${System.getProperty("compose.application.resources.dir") ?: "(null)"}"
            )

        val wfasDir = wfasScriptDir()
        runCatching { wfasDir.mkdirs() }
            .onFailure { return InstallResult.Failure("Cannot create ${wfasDir.absolutePath}: ${it.message}") }

        val script = wfasScriptFile()
        runCatching {
            script.writeText(linuxShimScript(paths))
            script.setExecutable(true)
        }.onFailure { return InstallResult.Failure("Cannot write wfas script: ${it.message}") }

        ensureInLinuxPath(wfasDir.absolutePath)
        installLinuxManPage()

        return InstallResult.Success
    }

    private fun installLinuxManPage() {
        val stream = CliPathInstaller::class.java.getResourceAsStream("/man/wfas.1") ?: return
        val manDir = File(System.getProperty("user.home"), ".local/share/man/man1")
        runCatching { manDir.mkdirs() }
        runCatching { stream.use { File(manDir, "wfas.1").writeBytes(it.readBytes()) } }
            .onFailure { return }
        // Try to update the user man-db cache; failures are silent
        runCatching { ProcessBuilder("mandb", "-q", "-u").redirectErrorStream(true).start().waitFor() }
        // Ensure ~/.local/share/man is in MANPATH for shells that don't include it by default
        val manBase = manDir.parent
        val exportLine = "\nexport MANPATH=\"$manBase:\$MANPATH\""
        val home = System.getProperty("user.home")
        for (rc in listOf(".bashrc", ".profile")) {
            val f = File(home, rc)
            runCatching {
                if (f.exists() && !f.readText().contains(manBase)) f.appendText(exportLine)
            }
        }
    }

    // Inside a single-quoted PowerShell string the only special character is the
    // quote, written twice; PowerShell also accepts the typographic single quotes
    // as delimiters, so they are doubled too. A profile path such as
    // C:\Users\O'Brien would otherwise end the string early and run the rest.
    private fun psQuote(s: String): String = buildString(s.length + 4) {
        for (c in s) {
            append(c)
            if (c == '\'' || c == '\u2018' || c == '\u2019' || c == '\u201A' || c == '\u201B') append(c)
        }
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"

    /**
     * The link command run as root. -n (BSD alias of -h) never follows an
     * existing link at the destination: without it, a symlink to a directory
     * at /usr/local/bin/wfas (user-writable with Homebrew on Intel Macs) would
     * make root create the new link inside that directory instead of
     * replacing it. "--" ends option parsing before the path.
     */
    internal fun macLinkCommand(exePath: String, target: String = macSymlinkTarget): String =
        "/bin/ln -sfn -- ${shellQuote(exePath)} ${shellQuote(target)}"

    internal fun macInstallScript(exePath: String): String {
        // Shell quoting and AppleScript string quoting are separate layers.
        val cmd = "/bin/mkdir -p /usr/local/bin && " + macLinkCommand(exePath)
        val escapedCommand = cmd.replace("\\", "\\\\").replace("\"", "\\\"")
        // Standard Additions runs a noninteractive system shell and displays the
        // macOS authorization dialog. Never inject commands into a user's shell
        // (which may start a multiplexer or other interactive startup programs).
        return "do shell script \"$escapedCommand\" with administrator privileges"
    }

    private fun installMac(): InstallResult {
        val exePath = ProcessHandle.current().info().command().orElse(null)
            ?: return InstallResult.Failure("Cannot determine executable path")

        return runCatching {
            val process = ProcessBuilder("/usr/bin/osascript", "-e", macInstallScript(exePath))
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
            val exitCode = process.waitFor()
            if (exitCode != 0 && output.contains("(-128)")) {
                // errAEUserCanceled: Cancel was pressed in the password dialog.
                InstallResult.Cancelled
            } else if (exitCode != 0) {
                InstallResult.Failure("CLI installation failed (osascript exit $exitCode): $output")
            } else if (File(macSymlinkTarget).exists() &&
                File(macSymlinkTarget).canonicalFile == File(exePath).canonicalFile) {
                InstallResult.Success
            } else {
                InstallResult.Failure("CLI installation did not create the expected link: $macSymlinkTarget")
            }
        }.getOrElse { InstallResult.Failure("Cannot install CLI: ${it.message}") }
    }
}
