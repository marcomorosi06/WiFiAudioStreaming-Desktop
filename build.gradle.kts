import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.gradle.api.tasks.bundling.Compression
import java.io.ByteArrayOutputStream
import java.time.LocalDate

plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
}

group = "com.wifiaudiostreaming"
version = "7.0"

val appVersion = "5.3.0"

val displayVersion = appVersion.split(".").let { p ->
    val major = ((p.getOrNull(0)?.toIntOrNull() ?: 0) - 4).coerceAtLeast(0)
    (listOf(major.toString()) + p.drop(1)).joinToString(".")
}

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

    val cmakeArgs = mutableListOf(
        cmakePath,
        nativeSrcDir.absolutePath,
        "-DJAVA_HOME=$javaHome",
        "-DCMAKE_BUILD_TYPE=Release"
    )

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
    val targetPlatform = when {
        isWindows -> if (osArch.contains("64")) "windows-x86_64" else "windows-x86"
        isMac     -> if (osArch.contains("aarch64") || osArch.contains("arm64")) "macosx-arm64" else "macosx-x86_64"
        else      -> if (osArch.contains("aarch64") || osArch.contains("arm64")) "linux-arm64" else "linux-x86_64"
    }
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
        LocalDate.now().year.toString(),
        file("src/main/kotlin/CliArgs.kt").absolutePath
    )
    inputs.files(
        file("src/main/kotlin/CliHelpModel.kt"),
        file("src/main/kotlin/CliHelpMan.kt"),
        file("src/main/kotlin/CliArgs.kt")
    )
    outputs.file(manPageSrc)
}

val checkHelpCoverage by tasks.registering(JavaExec::class) {
    group       = "verification"
    description = "Fallisce se l'help e il parser non documentano gli stessi flag"

    dependsOn("compileKotlin")
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("CliHelpCheckKt")
    args(file("src/main/kotlin/CliArgs.kt").absolutePath)
}

tasks.named("check") {
    dependsOn(checkHelpCoverage)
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
