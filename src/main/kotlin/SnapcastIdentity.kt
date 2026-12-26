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

import java.io.File
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.SecureRandom

/**
 * A random address told to Snapcast in place of this computer's MAC address,
 * when AppSettings.snapcastRandomMac is on (off by default).
 *
 * Snapcast servers know a client by its MAC address, keep it in a file, and
 * show it, like their own, to whoever asks on the control port. The random one
 * is generated once and kept, because the volume, the offset and the group are
 * remembered under it. It hides the address from Snapcast only: the computer
 * still uses its own on the network.
 *
 * If the file cannot be read or written, the address lasts for this run: the
 * real one is never used in its place.
 */
class SnapcastRandomAddress(private val file: () -> File) {

    private var cached: String? = null

    @Synchronized
    fun get(): String = cached ?: (read() ?: create()).also { cached = it }

    /** Forgets the address: the next one is new. */
    @Synchronized
    fun forget() {
        cached = null
        runCatching { Files.deleteIfExists(file().toPath()) }
    }

    private fun read(): String? =
        runCatching { file().readText(Charsets.US_ASCII).trim() }.getOrNull()?.takeIf { isRandom(it) }

    private fun create(): String {
        val fresh = generate()
        val target = file().absoluteFile.toPath()
        return runCatching {
            Files.createDirectories(target.parent)
            try {
                // The window and wfas may do this at the same time: the first one wins.
                Files.write(target, fresh.toByteArray(Charsets.US_ASCII), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
                fresh
            } catch (_: FileAlreadyExistsException) {
                read() ?: fresh.also { replace(target, it) }
            }
        }.getOrDefault(fresh)
    }

    /** The file is there but holds no valid address. */
    private fun replace(target: java.nio.file.Path, value: String) {
        val part = Files.createTempFile(target.parent, FILE_NAME, ".part")
        try {
            Files.write(part, value.toByteArray(Charsets.US_ASCII))
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(part)
        }
    }

    companion object {
        const val FILE_NAME = "snapcast-address"

        private val FORMAT = Regex("^[0-9a-f]{2}(:[0-9a-f]{2}){5}$")

        /** Unicast and locally administered: no maker assigns such an address. */
        fun generate(): String {
            val bytes = ByteArray(6).also { SecureRandom().nextBytes(it) }
            bytes[0] = ((bytes[0].toInt() and 0xFC) or 0x02).toByte()
            return bytes.joinToString(":") { b -> "%02x".format(b) }
        }

        /** True only for an address [generate] can give, so an edited file cannot bring a real one back. */
        fun isRandom(value: String): Boolean =
            FORMAT.matches(value) && value.substring(0, 2).toInt(16) and 0x03 == 0x02
    }
}

/** The one of this computer, shared by the window and the command line. */
val SnapcastIdentity = SnapcastRandomAddress { File(ConfigPaths.localStateDir(), SnapcastRandomAddress.FILE_NAME) }
