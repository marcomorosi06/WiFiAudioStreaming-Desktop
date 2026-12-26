import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.tasks.bundling.Compression
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneOffset
import java.security.MessageDigest
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.time.LocalDateTime
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition

plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
}

group = "com.wifiaudiostreaming"

// Versions. appVersion is the number the installers carry (.deb, .rpm, .dmg):
// it was moved 4 majors ahead in the past, and an installer only upgrades to
// a higher number, so it stays there. The version of the program, shown in the
// app, in CHANGELOG.md and in the tag (v<version>), is displayVersion: the
// same number with the major 4 lower (6.0.0 -> 2.0.0). The release workflow
// checks that the tag, displayVersion, CHANGELOG.md and Changelog.kt agree.
val appVersion = "6.0.0"

val displayVersion = appVersion.split(".").let { p ->
    val major = ((p.getOrNull(0)?.toIntOrNull() ?: 0) - 4).coerceAtLeast(0)
    (listOf(major.toString()) + p.drop(1)).joinToString(".")
}
version = displayVersion

// The year written into the man page: from SOURCE_DATE_EPOCH (the date of the
// tagged commit, set by the release workflow) when there is one, so two builds
// of the same tag write the same page whenever and wherever they run.
val buildYear: String = System.getenv("SOURCE_DATE_EPOCH")?.toLongOrNull()
    ?.let { Instant.ofEpochSecond(it).atZone(ZoneOffset.UTC).year.toString() }
    ?: LocalDate.now().year.toString()

tasks.register("generateDisplayVersionFile") {
    val outFile = layout.buildDirectory.file("display-version.txt")
    outputs.file(outFile)
    doLast {
        outFile.get().asFile.apply { parentFile.mkdirs() }.writeText(displayVersion)
    }
}

tasks.register("generateVersionProperties") {
    val outFile = layout.projectDirectory.file("src/main/resources/version.properties").asFile
    outputs.file(outFile)
    doLast {
        outFile.writeText("app.version=$appVersion\n")
    }
}
tasks.named("processResources") {
    dependsOn("generateVersionProperties")
}

repositories {
    google()
    mavenCentral()
    // No Compose dev repository: every version used here is on Maven Central,
    // and a third repository is one more place a dependency could resolve from.
}

// ─── Rilevamento piattaforma ──────────────────────────────────────────────────
val osName = System.getProperty("os.name").lowercase()
val osArch = System.getProperty("os.arch").lowercase()

val isWindows = osName.contains("win")
val isMac     = osName.contains("mac")
val isLinux   = !isWindows && !isMac

val nativeOsDir = when {
    isWindows -> "windows"
    isMac     -> "macos"
    else      -> "linux"
}
val nativeArchDir = when {
    osArch.contains("aarch64") || osArch.contains("arm64") -> "arm64"
    else -> "x86_64"
}

// ─── Ricerca di cmake.exe su Windows ─────────────────────────────────────────
// Gradle eredita un PATH ristretto che spesso non include CMake anche quando
// è installato tramite Visual Studio, Scoop, o Chocolatey.
// Questa funzione cerca cmake nei percorsi noti e restituisce il path assoluto.
fun findCmakeExecutable(): String {
    if (!isWindows) return "cmake"

    // 1. Già nel PATH del processo corrente?
    try {
        val check = ProcessBuilder("cmake", "--version")
            .redirectErrorStream(true).start()
        if (check.waitFor() == 0) return "cmake"
    } catch (_: Exception) {}

    // 2. Percorsi standard di installazione su Windows
    val candidates = mutableListOf<String>()

    // Visual Studio 2022 / 2019 (tutte le edizioni: Community, Professional, Enterprise)
    val programFiles = listOf(
        System.getenv("ProgramFiles") ?: "C:\\Program Files",
        System.getenv("ProgramFiles(x86)") ?: "C:\\Program Files (x86)"
    )
    for (pf in programFiles) {
        for (vsYear in listOf("2022", "2019", "2017")) {
            for (edition in listOf("Community", "Professional", "Enterprise", "BuildTools")) {
                candidates += "$pf\\Microsoft Visual Studio\\$vsYear\\$edition\\Common7\\IDE\\CommonExtensions\\Microsoft\\CMake\\CMake\\bin\\cmake.exe"
            }
        }
    }

    // CLion bundled cmake
    val localAppData = System.getenv("LOCALAPPDATA") ?: ""
    if (localAppData.isNotEmpty()) {
        candidates += "$localAppData\\Programs\\CLion\\bin\\cmake\\win\\x64\\bin\\cmake.exe"
        candidates += "$localAppData\\Programs\\CLion\\bin\\cmake\\win\\bin\\cmake.exe"
    }

    // CMake standalone installer
    candidates += "C:\\Program Files\\CMake\\bin\\cmake.exe"
    candidates += "C:\\Program Files (x86)\\CMake\\bin\\cmake.exe"

    // Scoop
    val userProfile = System.getenv("USERPROFILE") ?: ""
    if (userProfile.isNotEmpty()) {
        candidates += "$userProfile\\scoop\\apps\\cmake\\current\\bin\\cmake.exe"
        candidates += "$userProfile\\scoop\\shims\\cmake.exe"
    }

    // Chocolatey
    candidates += "C:\\ProgramData\\chocolatey\\bin\\cmake.exe"
    candidates += "C:\\tools\\cmake\\bin\\cmake.exe"

    // winget default
    candidates += "C:\\Program Files\\CMake\\bin\\cmake.exe"

    for (path in candidates) {
        if (file(path).exists()) {
            println("[NativeBuild] CMake trovato: $path")
            return path
        }
    }

    throw GradleException(
        "cmake.exe non trovato sul sistema.\n" +
        "Installalo con uno di questi metodi:\n" +
        "  • winget install Kitware.CMake\n" +
        "  • scoop install cmake\n" +
        "  • choco install cmake\n" +
        "  • Visual Studio Installer → Singoli componenti → 'Strumenti CMake C++ per Windows'\n" +
        "Poi riavvia Android Studio / IntelliJ IDEA per aggiornare il PATH."
    )
}

fun findWindowsGenerator(cmakePath: String): List<String> {
    return listOf(
        "-G", "MinGW Makefiles"
    )
}

fun programFilesCandidatesForNinja(): List<String> {
    val pf = System.getenv("ProgramFiles") ?: "C:\\Program Files"
    return listOf("2022", "2019", "2017").flatMap { year ->
        listOf("Community", "Professional", "Enterprise", "BuildTools").map { ed ->
            "$pf\\Microsoft Visual Studio\\$year\\$ed\\Common7\\IDE\\CommonExtensions\\Microsoft\\CMake\\Ninja\\ninja.exe"
        }
    }
}

// ─── Directory per la libreria nativa compilata ───────────────────────────────
val nativeSrcDir    = file("src/main/native")
val nativeBuildDir  = file("${layout.buildDirectory.get()}/native-build")
val nativeOutputDir = file("${layout.buildDirectory.get()}/native-build/output")
val nativeResDir    = file("src/main/resources/native/$nativeOsDir/$nativeArchDir")

val compileNative by tasks.registering(Exec::class) {
    description = "Configura il progetto CMake per audio_engine"
    group       = "build"

    doFirst {
        nativeBuildDir.mkdirs()
        nativeResDir.mkdirs()
    }

    val javaHome = System.getProperty("java.home")?.replace("\\", "/")
        ?: throw GradleException("java.home non trovato. Assicurati di usare JDK 17.")

    val cmakePath = if (isLinux) "cmake" else findCmakeExecutable()

    workingDir = nativeBuildDir

    // Reproducible native libraries: the folders of the sources and of the
    // build are mapped to fixed names in everything the compiler writes
    // (__FILE__, debug paths), Windows DLLs get no link time stamp, and on
    // macOS ZERO_AR_DATE keeps dates out of the archives. Passed from here, so
    // no file of the WFAS v3 module changes.
    val srcPath = nativeSrcDir.absolutePath.replace("\\", "/")
    val buildPath = nativeBuildDir.absolutePath.replace("\\", "/")
    val prefixMap = "-ffile-prefix-map=$srcPath=/src -ffile-prefix-map=$buildPath=/build"
    val cmakeArgs = mutableListOf(
        cmakePath,
        nativeSrcDir.absolutePath,
        "-DJAVA_HOME=$javaHome",
        "-DCMAKE_BUILD_TYPE=Release",
        "-DCMAKE_C_FLAGS=$prefixMap"
    )
    if (isMac) cmakeArgs += "-DCMAKE_OBJC_FLAGS=$prefixMap"
    if (isWindows) cmakeArgs += "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,--no-insert-timestamp"
    if (isMac) environment("ZERO_AR_DATE", "1")

    if (isWindows) {
        cmakeArgs += findWindowsGenerator(cmakePath)
    } else {
        cmakeArgs += listOf("-G", "Unix Makefiles")
    }

    commandLine(cmakeArgs)
}

val buildNative by tasks.registering(Exec::class) {
    description = "Compila audio_engine tramite cmake --build"
    group       = "build"
    dependsOn(compileNative)

    val cmakePath = if (isLinux) "cmake" else findCmakeExecutable()
    workingDir = nativeBuildDir
    if (isMac) environment("ZERO_AR_DATE", "1")
    commandLine(cmakePath, "--build", ".", "--config", "Release", "--parallel")
}

val copyNativeLib by tasks.registering(Copy::class) {
    description = "Copia la libreria nativa in src/main/resources/native/"
    group       = "build"
    dependsOn(buildNative)

    from(nativeOutputDir) {
        include("**/*.so", "**/*.dll", "**/*.dylib")
    }
    into(nativeResDir)

    eachFile {
        path = name
    }
    includeEmptyDirs = false
}

tasks.named("compileKotlin") {
    dependsOn(copyNativeLib)
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(copyNativeLib)
}

// The Bytedeco classifier of this machine: which FFmpeg and JavaCPP natives
// the app is built with (and verifyFfmpegNatives checks).
val bytedecoPlatform = when {
    isWindows -> if (osArch.contains("64")) "windows-x86_64" else "windows-x86"
    isMac     -> if (osArch.contains("aarch64") || osArch.contains("arm64")) "macosx-arm64" else "macosx-x86_64"
    else      -> if (osArch.contains("aarch64") || osArch.contains("arm64")) "linux-arm64" else "linux-x86_64"
}

// ─── Dipendenze ───────────────────────────────────────────────────────────────
dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    // Only raw sockets are used: no TLS module.
    val ktorVersion = "3.0.3"
    implementation("io.ktor:ktor-network:$ktorVersion")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")

    // Only the low-level crypto API (ChaCha20-Poly1305, HKDF, SHA-256) is used:
    // no TLS, no PKIX.
    val bcVersion = "1.86"
    implementation("org.bouncycastle:bcprov-jdk18on:$bcVersion")

    // JavaCV rimane per gli encoder AAC e Opus (HTTP server) —
    // NON viene più usato per la cattura audio (sostituita da AudioEngine JNI).
    val javacvVersion = "1.5.10"
    val targetPlatform = bytedecoPlatform
    implementation("org.bytedeco:javacv:$javacvVersion")
    implementation("org.bytedeco:ffmpeg:$javacvVersion:$targetPlatform")
    implementation("org.bytedeco:javacpp:$javacvVersion:$targetPlatform")
    implementation("com.google.zxing:core:3.5.3")
    // DPAPI su Windows. La versione segue quella che dorkbox:SystemTray porta
    // gia' a runtime, ma va dichiarata: le transitive di un 'implementation'
    // non finiscono sul compile classpath.
    implementation("net.java.dev.jna:jna-platform-jpms:5.13.0")
    implementation("com.dorkbox:SystemTray:4.4")
    implementation("org.slf4j:slf4j-nop:2.0.9")
}

// --- Microsoft runtime DLLs: not shipped ------------------------------------
// The Windows jar of JavaCPP (org.bytedeco:javacpp:<v>:windows-x86_64) carries
// the Microsoft Visual C++ runtime (vcruntime140, msvcp140, concrt140,
// vcomp140) and the Universal CRT (ucrtbase, api-ms-win-*). They are
// proprietary Microsoft files, redistributable only under the Visual Studio
// licence terms, with no text that can be pinned. The packages leave them
// out: every jar of runtimeClasspath goes through this transform, which
// rewrites only the JavaCPP Windows jars, without those files (entries in a
// fixed order with a fixed time, so the result is reproducible). At run time
// Windows 10 and 11 provide the Universal CRT, and the Visual C++ runtime is
// the one the Java runtime of the app already loads.
val msRuntimeStripped = Attribute.of("wfas.msRuntimeStripped", Boolean::class.javaObjectType)

abstract class StripMicrosoftRuntime : TransformAction<TransformParameters.None> {
    @get:InputArtifact
    abstract val inputArtifact: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        val input = inputArtifact.get().asFile
        if (!Regex("^javacpp-.+-windows-[^-]+\\.jar$").matches(input.name)) {
            outputs.file(inputArtifact)
            return
        }
        val microsoft = Regex("(^|/)(api-ms-win-[^/]+|ucrtbase|vcruntime140(_1)?|msvcp140(_[0-9a-z_]+)?|concrt140|vcomp140)\\.dll$", RegexOption.IGNORE_CASE)
        val out = outputs.file(input.name)
        ZipFile(input).use { zin ->
            ZipOutputStream(out.outputStream()).use { zout ->
                zin.entries().asSequence().filter { !microsoft.containsMatchIn(it.name) }.sortedBy { it.name }.forEach { e ->
                    val n = ZipEntry(e.name)
                    // A local time, so no time zone gets into the jar.
                    n.setTimeLocal(LocalDateTime.of(1980, 2, 1, 0, 0))
                    zout.putNextEntry(n)
                    if (!e.isDirectory) zin.getInputStream(e).use { it.copyTo(zout) }
                    zout.closeEntry()
                }
            }
        }
    }
}

dependencies {
    attributesSchema { attribute(msRuntimeStripped) }
    artifactTypes.getByName("jar") { attributes.attribute(msRuntimeStripped, false) }
    registerTransform(StripMicrosoftRuntime::class) {
        from.attribute(msRuntimeStripped, false).attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "jar")
        to.attribute(msRuntimeStripped, true).attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "jar")
    }
}
configurations.named("runtimeClasspath") { attributes.attribute(msRuntimeStripped, true) }

// ─── Packaging Compose Desktop ────────────────────────────────────────────────
compose.desktop {
    application {
        mainClass = "MainKt"

        // The dorkbox tray libraries ping updates.dorkbox.com unless told not to;
        // the app also switches it off at startup (DorkboxUpdates.kt).
        // --enable-native-access: the app loads its own JNI libraries (AudioEngine,
        // wfas3) with System.load; without it JDK 24+ prints a warning at startup.
        val baseArgs = mutableListOf("-Djava.net.preferIPv6Addresses=false", "-Ddorkbox.updates.Updates.ENABLE=false", "--enable-native-access=ALL-UNNAMED")
        if (isWindows) {
            baseArgs.add("-XX:UseAVX=2")
        }
        if (isLinux) {
            baseArgs.add("-Dskiko.renderApi=SOFTWARE")
        }
        jvmArgs += baseArgs

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Deb, TargetFormat.Rpm)

            packageName = "WiFi Audio Streaming"
            packageVersion = appVersion
            // Without it jpackage writes the year of the day of the build, which
            // near the new year depends on the time zone and the language.
            copyright = "Copyright (c) 2026 Marco Morosi"

            modules(
                "java.desktop",
                "java.instrument",
                "java.scripting",
                "java.naming",
                "java.sql",
                "java.xml",
                "jdk.unsupported",
                "java.net.http"
            )

            buildTypes.release.proguard {
                isEnabled.set(false)
                configurationFiles.from(project.file("proguard-rules.pro"))
            }

            windows {
                iconFile.set(project.file("src/main/resources/app_icon.ico"))
                shortcut = true
                menu = true
            }

            macOS {
                iconFile.set(project.file("src/main/resources/app_icon.icns"))
                bundleID = "com.wifiaudiostreaming"
                infoPlist {
                    extraKeysRawXml = """
                        <key>CFBundleURLTypes</key>
                        <array>
                          <dict>
                            <key>CFBundleURLName</key>
                            <string>com.wifiaudiostreaming.pairing</string>
                            <key>CFBundleURLSchemes</key>
                            <array>
                              <string>wifiaudio</string>
                            </array>
                          </dict>
                        </array>
                    """.trimIndent()
                }
            }

            linux {
                iconFile.set(project.file("src/main/resources/app_icon.png"))
                packageName = "wifi-audio-streaming"
                appCategory = "AudioVideo"
            }
        }
    }
}

kotlin {
    jvmToolchain(17)
}

// ─── Archivi portabili (.zip / .tar.gz) ───────────────────────────────────────
// Compose Desktop produce solo gli installer nativi (msi/deb/rpm/dmg) e una
// cartella scompattata in build/compose/binaries/main/app/. Queste task ne
// creano archivi portabili, etichettati per OS e architettura.
val portableLabel = "$nativeOsDir-$nativeArchDir"
val portableAppDir = layout.buildDirectory.dir("compose/binaries/main-release/app")
val portableOutDir = layout.buildDirectory.dir("packages")

val packageZip by tasks.registering(Zip::class) {
    group = "distribution"
    description = "Crea uno .zip portabile dell'app"
    dependsOn("createReleaseDistributable")
    from(portableAppDir)
    destinationDirectory.set(portableOutDir)
    archiveFileName.set("WiFi-Audio-Streaming-$displayVersion-$portableLabel.zip")
}

val packageTarGz by tasks.registering(Tar::class) {
    group = "distribution"
    description = "Crea un .tar.gz portabile dell'app"
    dependsOn("createReleaseDistributable")
    from(portableAppDir)
    destinationDirectory.set(portableOutDir)
    archiveFileName.set("WiFi-Audio-Streaming-$displayVersion-$portableLabel.tar.gz")
    compression = Compression.GZIP
}

val packagePortableArchives by tasks.registering {
    group = "distribution"
    description = "Crea sia lo .zip sia il .tar.gz portabili"
    dependsOn(packageZip, packageTarGz, "generateDisplayVersionFile")
}

// ─── Man page installation ────────────────────────────────────────────────────

val manPageSrc = file("src/main/resources/man/wfas.1")

val generateMan by tasks.registering(JavaExec::class) {
    group       = "documentation"
    description = "Rigenera src/main/resources/man/wfas.1 dalla tabella in CliHelpModel.kt"

    dependsOn("compileKotlin", "generateVersionProperties")
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("CliHelpGenKt")
    args(
        manPageSrc.absolutePath,
        displayVersion,
        buildYear
    )
    inputs.files(
        file("src/main/kotlin/CliHelpModel.kt"),
        file("src/main/kotlin/CliHelpMan.kt"),
        file("src/main/kotlin/CliGrammar.kt")
    )
    outputs.file(manPageSrc)
}

val checkHelpCoverage by tasks.registering(JavaExec::class) {
    group       = "verification"
    description = "Fallisce se l'help e il parser non documentano gli stessi flag"

    dependsOn("compileKotlin")
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("CliHelpCheckKt")
}

// The checks in src/test/kotlin are plain programs, not JUnit tests (the
// project has no JUnit): DlnaProtocolCheck.kt's main runs all of them and exits
// with 1 if any fails. Nothing ran them before, and they had stopped compiling.
val runSourceChecks by tasks.registering(JavaExec::class) {
    group       = "verification"
    description = "Runs the checks in src/test/kotlin (DLNA, RTP, Snapcast, pairing URIs, CLI receive)"

    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("DlnaProtocolCheckKt")
}

tasks.named("check") {
    dependsOn(checkHelpCoverage, runSourceChecks)
}

// Compile this check separately: the existing test sources contain standalone
// checks with duplicate top-level helpers and cannot be compiled together.
val macInstallerCheck = sourceSets.create("macInstallerCheck")
kotlin.sourceSets.named("macInstallerCheck") {
    kotlin.srcDirs("src/main/kotlin", "src/macInstallerCheck/kotlin")
    kotlin.include("CliPathInstaller.kt", "MacCliInstallerCheck.kt")
}
dependencies {
    // The Compose compiler plugin is applied to every Kotlin compilation.
    add(macInstallerCheck.implementationConfigurationName, compose.runtime)
}

val checkMacCliInstaller by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Checks CLI installer quoting; compiles AppleScript on macOS without executing it"
    dependsOn("macInstallerCheckClasses")
    classpath = macInstallerCheck.runtimeClasspath
    mainClass.set("MacCliInstallerCheckKt")
}

tasks.named("check") {
    dependsOn(checkMacCliInstaller)
}

tasks.register<Copy>("installManPage") {
    description = "Install wfas.1 man page to /usr/local/share/man/man1/"
    group       = "install"
    onlyIf { isLinux || isMac }
    dependsOn(generateMan)

    from(manPageSrc)
    into(if (isLinux) "/usr/share/man/man1" else "/usr/local/share/man/man1")

    doLast {
        if (isLinux) {
            exec {
                commandLine("mandb")
                isIgnoreExitValue = true
            }
        } else {
            exec {
                commandLine("makewhatis", "/usr/local/share/man")
                isIgnoreExitValue = true
            }
        }
        println("[man] wfas.1 installed. Run 'man wfas' to read it.")
    }
}

tasks.register<Copy>("packageManPage") {
    description = "Copy wfas.1 into the build output for inclusion in packages"
    group       = "build"
    dependsOn(generateMan)

    from(manPageSrc)
    into("${layout.buildDirectory.get()}/man/man1")
}

tasks.named("build") {
    dependsOn("packageManPage")
}

tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask> {
    dependsOn("packageManPage")
}

if (isWindows) {
    afterEvaluate {
        listOf("createDistributable", "createReleaseDistributable").forEach { taskName ->
            tasks.findByName(taskName)?.doLast {
                val javaExeSrc = File(System.getProperty("java.home"), "bin\\java.exe")
                if (!javaExeSrc.exists()) {
                    logger.warn("[wfas] java.exe non trovato in ${javaExeSrc.absolutePath} — il comando wfas potrebbe non funzionare")
                    return@doLast
                }
                val suffix = if (taskName.contains("release", ignoreCase = true)) "main-release" else "main"
                val appDir = layout.buildDirectory.dir("compose/binaries/$suffix/app").get().asFile
                appDir.listFiles()
                    ?.filter { it.isDirectory }
                    ?.forEach { appSubDir ->
                        val binDir = File(appSubDir, "runtime\\bin")
                        if (binDir.exists()) {
                            javaExeSrc.copyTo(File(binDir, "java.exe"), overwrite = true)
                            logger.lifecycle("[wfas] Copiato java.exe -> ${binDir.absolutePath}")
                        }
                        val wfasCmd = File(appSubDir, "wfas.cmd")
                        wfasCmd.writeText(
                            "@echo off\r\n" +
                            "setlocal\r\n" +
                            "set \"APPHOME=%~dp0\"\r\n" +
                            "\"%APPHOME%runtime\\bin\\java.exe\" -Dskiko.library.path=\"%APPHOME%app\" -Dcompose.application.resources.dir=\"%APPHOME%app\\resources\" -cp \"%APPHOME%app\\*\" MainKt %*\r\n" +
                            "endlocal\r\n"
                        )
                        logger.lifecycle("[wfas] Creato wfas.cmd -> ${wfasCmd.absolutePath}")
                    }
            }
        }
    }
}

// --- FFmpeg natives: pinned, and checked for their licence -------------------
// FFmpeg comes prebuilt from Bytedeco (org.bytedeco:ffmpeg, the build without
// GPL components). The licence notes (src/main/resources/licenses/README.txt, section 2) and
// the source archive of every release (scripts/package-sources.sh)
// describe exactly that build, so the packages take no other:
//   - the jar of each platform must have the SHA-256 pinned in
//     scripts/ffmpeg-natives.lock;
//   - every FFmpeg library in it must say "LGPL version 3 or later", and none
//     may have been configured with --enable-gpl or --enable-nonfree.
// './gradlew pinFfmpegNatives' checks the jars of every release platform and
// writes the lock; read the result and commit it. '-Pffmpeg.unpinned=true'
// skips the pin (never the licence check) for local experiments only.

val ffmpegNativesLock = file("scripts/ffmpeg-natives.lock")
val ffmpegReleasePlatforms = listOf("linux-x86_64", "linux-arm64", "macosx-x86_64", "macosx-arm64", "windows-x86_64")
val ffmpegLibraries = listOf("avutil", "avcodec", "avformat", "avfilter", "avdevice", "swresample", "swscale")
// Without these three the app has no AAC or Opus encoder at all.
val ffmpegRequiredLibraries = setOf("avutil", "avcodec", "avformat")

fun sha256Of(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { input ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    return md.digest().joinToString("") { b -> String.format("%02x", b) }
}

/** The FFmpeg library a file of the jar is, or null (JNI wrappers are not). */
fun ffmpegLibraryOf(fileName: String): String? = ffmpegLibraries.firstOrNull { lib ->
    // libavutil.so.58, libavutil.58.dylib, avutil-58.dll; never libjniavutil.so
    Regex("^(lib)?" + lib + "([-.][0-9][0-9.]*)?\\.(so(\\.[0-9]+)*|dylib|dll)$").matches(fileName)
}

/** What is wrong with the licence of the FFmpeg libraries in [jar]; empty if nothing. */
fun ffmpegLicenceProblems(jar: File): List<String> {
    val problems = mutableListOf<String>()
    val seen = mutableSetOf<String>()
    ZipFile(jar).use { zip ->
        for (entry in zip.entries()) {
            if (entry.isDirectory) continue
            val name = entry.name.substringAfterLast('/')
            // libpostproc exists only in GPL builds.
            if (Regex("^(lib)?postproc([-.][0-9][0-9.]*)?\\.(so(\\.[0-9]+)*|dylib|dll)$").matches(name)) {
                problems += "${entry.name}: libpostproc is only in GPL builds"
                continue
            }
            val lib = ffmpegLibraryOf(name) ?: continue
            seen += lib
            // The strings are ASCII inside the binaries: ISO-8859-1 maps bytes 1:1.
            // Each library carries its licence (av*_license()) and the configure
            // line it was built with (av*_configuration()). A GPL build says
            // "GPL version ..." instead, so it never contains the LGPL string.
            val text = zip.getInputStream(entry).use { input -> String(input.readBytes(), Charsets.ISO_8859_1) }
            if (!text.contains("LGPL version 3 or later")) {
                problems += "${entry.name} does not say \"LGPL version 3 or later\""
            }
            if (text.contains("--enable-gpl")) problems += "${entry.name} was configured with --enable-gpl"
            if (text.contains("--enable-nonfree") || text.contains("nonfree and unredistributable")) {
                problems += "${entry.name} was configured with --enable-nonfree"
            }
        }
    }
    (ffmpegRequiredLibraries - seen).sorted().forEach { problems += "${jar.name} has no lib$it" }
    return problems
}

/** scripts/ffmpeg-natives.lock: platform to (jar file name, SHA-256). */
fun readFfmpegLock(): Map<String, Pair<String, String>> =
    if (!ffmpegNativesLock.isFile) emptyMap()
    else ffmpegNativesLock.readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .mapNotNull { line ->
            val f = line.split(Regex("\\s+"))
            if (f.size == 3 && Regex("[0-9a-f]{64}").matches(f[2])) f[0] to (f[1] to f[2]) else null
        }
        .toMap()

/** The FFmpeg natives jar of this machine, as the app is built with it. */
fun currentFfmpegJar(): File {
    val pattern = Regex("^ffmpeg-.+-" + Regex.escape(bytedecoPlatform) + "\\.jar$")
    return configurations.getByName("runtimeClasspath").resolve().singleOrNull { pattern.matches(it.name) }
        ?: throw GradleException("No FFmpeg natives jar for $bytedecoPlatform on the runtime classpath.")
}

val verifyFfmpegNatives by tasks.registering {
    group = "verification"
    description = "Checks that the FFmpeg natives are the pinned ones and are LGPL-only"
    inputs.file(ffmpegNativesLock).optional()
    outputs.upToDateWhen { false }
    doLast {
        val jar = currentFfmpegJar()
        val problems = ffmpegLicenceProblems(jar)
        if (problems.isNotEmpty()) {
            throw GradleException(
                "The FFmpeg libraries of ${jar.name} are not the LGPL-only build the licence notes describe:\n  " +
                    problems.joinToString("\n  ") +
                    "\nThe packages must not contain them: check build.gradle.kts (org.bytedeco:ffmpeg, never -gpl)."
            )
        }
        val sha = sha256Of(jar)
        if (providers.gradleProperty("ffmpeg.unpinned").orNull == "true") {
            logger.warn("[ffmpeg] ${jar.name} (SHA-256 $sha) is LGPL-only, but its pin is NOT checked (-Pffmpeg.unpinned=true): never release this build.")
            return@doLast
        }
        val pinned = readFfmpegLock()[bytedecoPlatform]
            ?: throw GradleException(
                "No FFmpeg natives are pinned for $bytedecoPlatform in scripts/ffmpeg-natives.lock yet. " +
                    "Run './gradlew pinFfmpegNatives' once (it checks the jar of every release platform), " +
                    "read the lock it writes and commit it."
            )
        if (pinned.first != jar.name || pinned.second != sha) {
            throw GradleException(
                "${jar.name} (SHA-256 $sha) is not the FFmpeg natives jar pinned for $bytedecoPlatform " +
                    "(${pinned.first}, SHA-256 ${pinned.second}). If the FFmpeg version changed on purpose, " +
                    "update the licence notes and the source archive script, then run './gradlew pinFfmpegNatives'. " +
                    "Otherwise do not package: the jar is not the one the notes and the sources describe."
            )
        }
        logger.lifecycle("[ffmpeg] ${jar.name}: pinned, LGPL version 3 or later, no GPL or non-free parts")
    }
}

val pinFfmpegNatives by tasks.registering {
    group = "verification"
    description = "Checks the FFmpeg natives of every release platform and pins them in scripts/ffmpeg-natives.lock"
    outputs.upToDateWhen { false }
    doLast {
        val current = currentFfmpegJar()
        val version = Regex("^ffmpeg-(.+)-" + Regex.escape(bytedecoPlatform) + "\\.jar$").find(current.name)!!.groupValues[1]
        val rows = ffmpegReleasePlatforms.map { platform ->
            val conf = configurations.detachedConfiguration(dependencies.create("org.bytedeco:ffmpeg:$version:$platform"))
            conf.isTransitive = false
            val jar = conf.resolve().single()
            val problems = ffmpegLicenceProblems(jar)
            if (problems.isNotEmpty()) {
                throw GradleException("Not pinning ${jar.name}: its libraries are not LGPL-only:\n  " + problems.joinToString("\n  "))
            }
            String.format("%-16s %-42s %s", platform, jar.name, sha256Of(jar))
        }
        val header = if (ffmpegNativesLock.isFile)
            ffmpegNativesLock.readLines().takeWhile { it.startsWith("#") || it.isBlank() }.joinToString("\n").trimEnd()
        else "# FFmpeg natives the packages are built with (see build.gradle.kts)."
        ffmpegNativesLock.writeText(header + "\n\n" + rows.joinToString("\n") + "\n")
        logger.lifecycle("[ffmpeg] pinned FFmpeg $version for ${ffmpegReleasePlatforms.size} platforms in ${ffmpegNativesLock.path}: read it and commit it")
    }
}

tasks.withType<org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask> {
    dependsOn(verifyFfmpegNatives)
}

tasks.named("check") {
    dependsOn(verifyFfmpegNatives)
}

// ---------------------------------------------------------------------------
// Licences. Every licence text copied from another project is pinned in
// scripts/licence-copies.lock (commit and SHA-256 of the text, line endings
// made LF); verifyLicenceCopies checks the copies on every build, and that
// every file of src/main/resources/licenses is listed in files.txt and named
// in README.txt. scripts/check-licence-copies.py does the same and, with
// --online, reads each text upstream again (the release workflow runs it).

abstract class VerifyLicenceCopies : DefaultTask() {
    @get:InputFile
    abstract val lock: RegularFileProperty

    @get:InputDirectory
    abstract val folder: DirectoryProperty

    @get:Internal
    abstract val root: DirectoryProperty

    @TaskAction
    fun verify() {
        val base = folder.get().asFile
        val top = root.get().asFile
        fun lfSha(b: ByteArray): String {
            val t = String(b, Charsets.ISO_8859_1).replace("\r\n", "\n").replace("\r", "\n")
            return MessageDigest.getInstance("SHA-256").digest(t.toByteArray(Charsets.ISO_8859_1))
                .joinToString("") { x: Byte -> "%02x".format(x) }
        }
        val problems = mutableListOf<String>()
        val locked = mutableSetOf<String>()
        val pending = mutableListOf<String>()
        lock.get().asFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach { line ->
            val f = line.split(Regex("\\s+"))
            if (f.size != 6) {
                problems += "licence-copies.lock: a line needs 6 fields: $line"
                return@forEach
            }
            val rel = f[5].substringAfter("resources/licenses/")
            locked += rel
            if (f[2] == "-" || f[4] == "-") {
                pending += f[0]
                return@forEach
            }
            val copy = File(base, rel)
            if (!copy.isFile) problems += "${f[0]}: licenses/$rel is missing"
            else if (lfSha(copy.readBytes()) != f[4]) problems += "${f[0]}: licenses/$rel is not the upstream ${f[3]} the lock pins"
        }
        // The program's own licence and the WFAS v3 module's texts: copies of
        // files of this repository (the module itself is only read).
        val own = mapOf(
            "wifi-audio-streaming/LICENSE.txt" to "LICENSE.md",
            "wfas3/LICENSE" to "src/main/native/wfas3/core/LICENSE",
            "wfas3/NOTICE" to "src/main/native/wfas3/core/NOTICE"
        )
        for ((rel, original) in own) {
            val a = File(base, rel)
            val b = File(top, original)
            if (!a.isFile || !b.isFile || lfSha(a.readBytes()) != lfSha(b.readBytes())) problems += "licenses/$rel is not $original"
        }
        val written = setOf("README.txt", "files.txt", "wifi-audio-streaming/NOTICE.txt")
        val onDisk = base.walkTopDown().filter { it.isFile }.map { it.relativeTo(base).invariantSeparatorsPath }.toSet()
        val listed = File(base, "files.txt").readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        val readme = File(base, "README.txt").readText()
        // A file is named in README.txt by its path or by the path of a folder that holds it.
        fun named(rel: String): Boolean {
            if (readme.contains(rel)) return true
            val parts = rel.split('/').dropLast(1)
            return (1..parts.size).any { readme.contains(parts.take(it).joinToString("/") + "/") }
        }
        (onDisk - listed).forEach { problems += "licenses/$it is not in licenses/files.txt" }
        (listed - onDisk).forEach { problems += "licenses/files.txt lists $it, which is not there" }
        onDisk.filter { it !in setOf("README.txt", "files.txt") && !named(it) }.forEach { problems += "licenses/$it is not named in licenses/README.txt" }
        onDisk.filter { it !in locked && it !in own && it !in written }.forEach { problems += "licenses/$it is neither pinned nor one of the program's own files" }
        if (pending.isNotEmpty()) {
            logger.warn("Licence texts not pinned yet (a release is refused until they are): $pending. " +
                "Run scripts/check-licence-copies.py --fetch NAME --commit COMMIT.")
        }
        if (problems.isNotEmpty()) throw GradleException("Licence texts:\n  " + problems.joinToString("\n  "))
    }
}

val verifyLicenceCopies by tasks.registering(VerifyLicenceCopies::class) {
    group = "verification"
    description = "Check the licence texts against scripts/licence-copies.lock, README.txt and files.txt"
    lock.set(file("scripts/licence-copies.lock"))
    folder.set(file("src/main/resources/licenses"))
    root.set(layout.projectDirectory)
}

tasks.named("processResources") { dependsOn(verifyLicenceCopies) }

// ---------------------------------------------------------------------------
// The licence inventory: every jar the packages carry (runtimeClasspath, with
// its exact version) and every native file inside the jars of JavaCPP, each
// with the licence texts that cover it, in licence-inventory.lock. A package
// is refused when it would carry something the inventory does not name, names
// with UNKNOWN, or names with a text that is not in src/main/resources/licenses.
//
// -PwriteLicenceInventory=true adds to the file what this platform resolves,
// and the platform jars of the other release platforms (entries already there
// are kept; licences are guessed from the rules below, and UNKNOWN where no
// rule fits): read it, fix every UNKNOWN by hand (and add the text it needs),
// and commit it. One run on any machine covers all five release platforms.

val skiaTexts = listOf(
    "skiko/LICENSE", "skia/LICENSE", "harfbuzz/COPYING", "freetype/FTL.TXT", "freetype/LICENSE.TXT", "icu/LICENSE",
    "libjpeg-turbo/LICENSE.md", "libjpeg-turbo/README.ijg", "libpng/LICENSE", "libwebp/COPYING", "libwebp/PATENTS",
    "expat/COPYING", "zlib/LICENSE", "wuffs/LICENSE", "piex/LICENSE", "dng-sdk/LICENSE", "dng-sdk/NOTICE",
    "dng-sdk/LICENSE.source_code", "dng-sdk/LICENSE.technology"
).joinToString(",")
val ffmpegTexts = "ffmpeg/LICENSE.md,ffmpeg/COPYING.LGPLv3,ffmpeg/COPYING.GPLv3"
val apache = "apache-2.0/LICENSE-2.0.txt"

val inventoryGuesses: List<Pair<Regex, String>> = listOf(
    // Native files inside the JavaCPP jars, by name. These rules come first:
    // the id of a native file starts with the id of the jar that holds it.
    Regex("!/.*/(lib)?jnijavacpp[^/]*$") to "bytedeco-javacpp/LICENSE.txt",
    Regex("!/.*/(lib)?jni[^/]*$") to "bytedeco-javacpp-presets/LICENSE.txt",
    Regex("!/.*/(lib)?(avcodec|avdevice|avfilter|avformat|avutil|swresample|swscale)[^/]*$") to ffmpegTexts,
    Regex("!/.*/libasound[^/]*$") to "alsa-lib/COPYING",
    Regex("!/.*/libdrm[^/]*$") to "libdrm/LICENSE-xf86drm.c.txt",
    Regex("!/.*/lib(bcm_host|vcos|vchiq_arm)[^/]*$") to "raspberrypi-userland/LICENCE",
    Regex("!/.*/(libstdc\\+\\+|libgcc_s)[^/]*$") to "gcc/COPYING.RUNTIME,gcc/COPYING3",
    // Any other native file (libva and libva-drm included, if a jar carries
    // them): a person reads it and adds its text.
    Regex("!/") to "UNKNOWN",
    Regex("^org\\.jetbrains\\.kotlinx:kotlinx-coroutines") to "kotlinx-coroutines/LICENSE.txt,kotlinx-coroutines/NOTICE.txt",
    Regex("^org\\.jetbrains\\.kotlinx:kotlinx-datetime") to "kotlinx-datetime/LICENSE.txt",
    Regex("^org\\.jetbrains\\.kotlinx:kotlinx-io") to "kotlinx-io/LICENSE",
    Regex("^org\\.jetbrains\\.kotlinx:kotlinx-serialization") to "kotlinx-serialization/LICENSE.txt",
    Regex("^org\\.jetbrains\\.kotlinx:atomicfu") to "kotlinx-atomicfu/LICENSE.txt",
    Regex("^org\\.jetbrains\\.kotlin:") to "$apache,kotlin/NOTICE.txt,kotlin/boost_LICENSE.txt,kotlin/guava_license.txt,kotlin/gwt_license.txt",
    Regex("^org\\.jetbrains\\.skiko:") to skiaTexts,
    Regex("^(org\\.jetbrains\\.compose|org\\.jetbrains\\.androidx|androidx)[.:]") to "$apache,compose-multiplatform/LICENSE.txt",
    Regex("^org\\.jetbrains:annotations:") to "jetbrains-annotations/LICENSE.txt",
    Regex("^io\\.ktor:") to "ktor/LICENSE",
    Regex("^com\\.google\\.zxing:") to "zxing/LICENSE,zxing/NOTICE",
    Regex("^net\\.java\\.dev\\.jna:") to "jna/LICENSE,jna/AL2.0,jna/libffi-LICENSE",
    Regex("^com\\.dorkbox:(Collections|Desktop|Executor|JNA|OS|SystemTray|Updates|Utilities):") to "DORKBOX",
    Regex("^org\\.javassist:") to "javassist/License.html",
    Regex("^com\\.fasterxml\\.uuid:") to "java-uuid-generator/LICENSE,java-uuid-generator/NOTICE",
    Regex("^org\\.bouncycastle:") to "bouncycastle/LICENSE.html",
    Regex("^org\\.slf4j:slf4j-api:2\\.0\\.16$") to "slf4j/LICENSE-slf4j-api-2.0.16.txt",
    Regex("^org\\.slf4j:slf4j-nop:2\\.0\\.9$") to "slf4j/LICENSE-slf4j-nop-2.0.9.txt",
    Regex("^org\\.bytedeco:javacpp:") to "bytedeco-javacpp/LICENSE.txt",
    Regex("^org\\.bytedeco:javacv:") to "bytedeco-javacv/LICENSE.txt",
    Regex("^org\\.bytedeco:ffmpeg:") to "bytedeco-javacpp-presets/LICENSE.txt,$ffmpegTexts",
    // Java bindings only: the other presets JavaCV brings carry no natives here.
    Regex("^org\\.bytedeco:") to "bytedeco-javacpp-presets/LICENSE.txt",
)

abstract class LicenceInventory : DefaultTask() {
    @get:Internal
    abstract val inventory: RegularFileProperty

    @get:Internal
    abstract val licences: DirectoryProperty

    @get:Input
    abstract val write: Property<Boolean>

    @get:Internal
    abstract val artifacts: ListProperty<Pair<String, File>>

    @get:Internal
    abstract val guesses: ListProperty<Pair<Regex, String>>

    @TaskAction
    fun run() {
        val nativeName = Regex(".*\\.(so(\\.[0-9.]+)?|dll|dylib)$")
        val current = linkedMapOf<String, String>()
        for ((id, file) in artifacts.get()) {
            current[id] = ""
            if (id.startsWith("org.bytedeco:") && id.count { it == ':' } >= 3) {
                ZipFile(file).use { zip ->
                    zip.entries().asSequence().filter { !it.isDirectory && nativeName.matches(it.name) }
                        .forEach { current["$id!/${it.name}"] = "" }
                }
            }
        }
        val lockFile = inventory.get().asFile
        val known = linkedMapOf<String, String>()
        if (lockFile.isFile) {
            lockFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.forEach {
                val parts = it.split(Regex("\\s+"), limit = 2)
                known[parts[0]] = parts.getOrElse(1) { "UNKNOWN" }
            }
        }
        val base = licences.get().asFile
        // dorkbox: the texts copied from each jar, in licenses/dorkbox/<Artifact>-<version>/.
        fun resolve(id: String, guess: String): String {
            if (guess != "DORKBOX") return guess
            val (_, artifact, version) = id.split(':')
            val dir = File(base, "dorkbox/$artifact-$version")
            val texts = dir.listFiles()?.filter { it.isFile }?.map { "dorkbox/$artifact-$version/${it.name}" }?.sorted()
            return if (texts.isNullOrEmpty()) "UNKNOWN" else texts.joinToString(",")
        }
        if (write.get()) {
            for (id in current.keys) {
                if (id !in known) {
                    val guess = guesses.get().firstOrNull { it.first.containsMatchIn(id) }?.second ?: "UNKNOWN"
                    known[id] = resolve(id, guess)
                }
            }
            lockFile.writeText(
                "# The licence inventory of the packages (build.gradle.kts, checkLicenceInventory):\n" +
                    "# each jar and each native file inside a JavaCPP jar, with the texts in\n" +
                    "# src/main/resources/licenses that cover it. Made with -PwriteLicenceInventory=true\n" +
                    "# on each platform, read and corrected by hand: no line may say UNKNOWN.\n" +
                    known.entries.sortedBy { it.key }.joinToString("") { "${it.key} ${it.value}\n" }
            )
            logger.lifecycle("Wrote ${lockFile.name}: read it, fix every UNKNOWN, then commit it.")
            return
        }
        if (!lockFile.isFile) {
            throw GradleException("licence-inventory.lock is missing: make it with -PwriteLicenceInventory=true, read it and commit it")
        }
        val problems = mutableListOf<String>()
        for (id in current.keys) {
            val lic = known[id]
            when {
                lic == null -> problems += "$id is not in licence-inventory.lock"
                lic.split(',').any { it.trim() == "UNKNOWN" } -> problems += "$id has no licence in licence-inventory.lock (UNKNOWN)"
                else -> lic.split(',').map { it.trim() }.filter { !File(base, it).isFile }
                    .forEach { problems += "$id: licenses/$it is missing" }
            }
        }
        if (problems.isNotEmpty()) throw GradleException("Licence inventory:\n  " + problems.joinToString("\n  "))
        logger.lifecycle("Licence inventory: ${current.size} entries, each covered.")
    }
}

val checkLicenceInventory by tasks.registering(LicenceInventory::class) {
    group = "verification"
    description = "Check every shipped jar and native file against licence-inventory.lock (-PwriteLicenceInventory=true to add)"
    inventory.set(file("licence-inventory.lock"))
    licences.set(file("src/main/resources/licenses"))
    write.set((findProperty("writeLicenceInventory") as String?)?.toBoolean() == true)
    guesses.set(inventoryGuesses)
    outputs.upToDateWhen { false }
    artifacts.set(provider {
        // The artifacts as the packages get them (after StripMicrosoftRuntime),
        // with group:name:version[:classifier] read from the component and the
        // file name.
        fun ids(conf: Configuration): List<Pair<String, File>> = conf.incoming.artifacts.artifacts.mapNotNull { r ->
            val c = r.id.componentIdentifier as? ModuleComponentIdentifier ?: return@mapNotNull null
            val base = "${c.module}-${c.version}"
            val name = r.file.name
            val classifier = if (name.startsWith("$base-") && name.endsWith(".jar")) name.removePrefix("$base-").removeSuffix(".jar") else null
            "${c.group}:${c.module}:${c.version}" + (classifier?.let { ":$it" } ?: "") to r.file
        }
        val main = ids(configurations.getByName("runtimeClasspath"))
        // With -PwriteLicenceInventory=true, the platform jars of the other
        // release platforms too (FFmpeg and JavaCPP natives, Skiko runtime),
        // so one run on one machine writes the inventory of all five.
        val extra = if ((findProperty("writeLicenceInventory") as String?)?.toBoolean() != true) emptyList() else {
            val coords = mutableListOf<String>()
            val composePlatforms = listOf("linux-x64", "linux-arm64", "macos-x64", "macos-arm64", "windows-x64")
            main.forEach { (id, _) ->
                val p = id.split(':')
                if (p[0] == "org.bytedeco" && p[1] in setOf("ffmpeg", "javacpp") && p.size == 4) {
                    ffmpegReleasePlatforms.forEach { coords += "${p[0]}:${p[1]}:${p[2]}:$it" }
                }
                if (p[0] == "org.jetbrains.skiko" && p[1].startsWith("skiko-awt-runtime-")) {
                    composePlatforms.forEach { coords += "${p[0]}:skiko-awt-runtime-$it:${p[2]}" }
                }
                // compose.desktop.currentOs of each platform: only a .pom, so it
                // adds nothing here, but each system downloads its own, and
                // scripts/write-gradle-verification.sh must see them all.
                if (p[0] == "org.jetbrains.compose.desktop" && p[1] == "desktop-jvm") {
                    composePlatforms.forEach { coords += "${p[0]}:desktop-jvm-$it:${p[2]}" }
                }
            }
            coords.distinct().flatMap { c ->
                ids(configurations.detachedConfiguration(dependencies.create(c)).apply {
                    isTransitive = false
                    attributes.attribute(msRuntimeStripped, true)
                })
            }
        }
        (main + extra).distinctBy { it.first }
    })
}

tasks.matching {
    it.name.startsWith("package") || it.name.startsWith("createDistributable") || it.name.startsWith("createReleaseDistributable")
}.configureEach { dependsOn(checkLicenceInventory, verifyLicenceCopies) }

// ---------------------------------------------------------------------------
// Reproducible builds: archives (the jars and the portable .zip and .tar.gz)
// without file times and in a fixed order, so the same tag gives the same
// files anywhere. The release workflow builds every package twice and
// compares them.
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    // Readable by everyone and writable by the owner, whatever the umask is.
    dirPermissions { unix("rwxr-xr-x") }
    eachFile {
        val executable = permissions.user.execute
        permissions { unix(if (executable) "rwxr-xr-x" else "rw-r--r--") }
    }
}

// The Compose plugin writes some jars again before it calls jpackage (Skiko's
// everywhere, without its native library; every jar on macOS, to sign the
// native libraries inside), and gives each entry the time of the build. It also
// puts a hash of the jar in its name, so the .cfg changed too. Here the names
// stay the plain ones, and those jars get a fixed time. The plugin has no step
// between the two: it reads appResourcesDir after the jars are in place and
// before jpackage, so that is where it is done.
fun fixJarTimes(jar: File) {
    val fixed = File(jar.path + ".fixed")
    ZipFile(jar).use { zin ->
        ZipOutputStream(fixed.outputStream().buffered()).use { zout ->
            for (e in zin.entries()) {
                val n = ZipEntry(e.name)
                // A local time, so no time zone gets into the jar.
                n.setTimeLocal(LocalDateTime.of(1980, 2, 1, 0, 0))
                zout.putNextEntry(n)
                if (!e.isDirectory) zin.getInputStream(e).use { it.copyTo(zout) }
                zout.closeEntry()
            }
        }
    }
    fixed.copyTo(jar, overwrite = true)
    fixed.delete()
}

gradle.taskGraph.whenReady {
    allTasks.filterIsInstance<org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask>().forEach { task ->
        // Not set for the .dmg, which is made from the program folder.
        val resources = task.appResourcesDir.orNull ?: return@forEach
        task.mangleJarFilesNames.set(false)
        val libs = layout.buildDirectory.dir("compose/tmp/${task.name}/libs").get().asFile
        task.appResourcesDir.set(provider {
            // Without the hash, two jars of the same name would become one.
            val twice = task.files.files.groupBy { it.name }.filterValues { it.size > 1 }.keys
            if (twice.isNotEmpty()) throw GradleException("Two jars of the same name in the packages: $twice")
            libs.listFiles().orEmpty()
                .filter { it.name.endsWith(".jar") && (isMac || it.name.startsWith("skiko-awt-runtime-")) }
                .forEach { fixJarTimes(it) }
            resources
        })
    }
}
