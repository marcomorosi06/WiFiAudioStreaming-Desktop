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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class AudioEngine(
    val sampleRate: Int   = 48000,
    val channels:   Int   = 2,
    val bufferFrames: Int = 3200,
    val muteRender: Boolean = true,
    /** The output to capture (CaptureDevice.id), null for the automatic choice. */
    val captureDevice: String? = null
) {
    var lastError: String = ""
        private set

    @Volatile private var started = false

    /**
     * True when the capture ended by itself, and not because of [stop]: the
     * output was disconnected, or the sound system went away.
     */
    @Volatile var failed: Boolean = false
        private set

    // stop() can come from another thread while the capture is being reopened.
    private val lifecycle = Any()
    // WASAPI interfaces and COM initialization belong to one thread across
    // reads and reopens. Dispatchers.IO can resume us on a different worker.
    private val windows = System.getProperty("os.name").startsWith("Windows")
    private var owner: ExecutorService? = null

    private fun <T> onCaptureThread(block: () -> T): T {
        val executor = owner ?: return block()
        return CompletableFuture.supplyAsync(block, executor).join()
    }

    // False from a failed attempt to reopen until the next one that works.
    @Volatile private var capturing = false
    private var broken = false
    private var brokenForNs = 0L
    private var lastTryNs = 0L
    private var lastReopenNs = 0L
    private var awaitingSamples = false

    private val numSamplesPerRead = bufferFrames * 2
    private val readBufShort      = ShortArray(numSamplesPerRead)

    private external fun nativeStart(sampleRate: Int, channels: Int, bufferFrames: Int, muteRender: Boolean): Boolean
    private external fun nativeRead(outBuf: ShortArray, numSamples: Int): Int
    private external fun nativeStop()
    private external fun nativeGetError(): String

    private external fun nativeSelectCaptureDevice(id: String?): Boolean
    private external fun nativeListCaptureDevices(): Array<String?>?
    private external fun nativeCaptureState(): Int

    private external fun nativeMicSetMixEnabled(enabled: Boolean): Boolean
    private external fun nativeMicSetVolume(volume: Float)
    private external fun nativeMicPushPcm(pcm: ShortArray, numSamples: Int): Int

    private external fun nativeVirtualSinkCreate(sampleRate: Int, channels: Int): Boolean
    private external fun nativeVirtualSinkDestroy()
    private external fun nativeVirtualSinkWrite(pcm: ShortArray, numSamples: Int): Int
    private external fun nativeVirtualSinkName(): String

    private external fun nativeMicSinkOpen(deviceName: String?, sampleRate: Int, channels: Int): Boolean
    private external fun nativeMicSinkWrite(pcm: ShortArray, numSamples: Int): Int
    private external fun nativeMicSinkClose()
    private external fun nativeMicSinkDeviceName(): String

    private external fun nativeGetSystemVolume(): Float
    private external fun nativeSetSystemVolume(volume: Float)

    private external fun nativeSetDebug(enabled: Boolean)

    companion object {
        /** How long a capture that broke is tried again: a cable plugged back, a restart of the sound server. */
        private const val REOPEN_WINDOW_NS = 10_000_000_000L
        private const val REOPEN_EVERY_NS = 500_000_000L

        // On Windows nanoTime also counts the time spent asleep. A gap between
        // two tries longer than this is a suspend, and is not time spent trying.
        private const val REOPEN_MAX_GAP_NS = 1_000_000_000L
        // One try can be slow (macOS waits up to 5 seconds) and counts, up to this.
        private const val REOPEN_MAX_TRY_NS = 6_000_000_000L

        // Open this long without failing, the capture works again. Not at the first
        // samples: one that breaks right after every reopening would never end.
        private const val REOPEN_STABLE_NS = 2_000_000_000L

        // While macOS has no display to capture from there is no limit: it can
        // be off for hours, and the capture must come back with it.
        private const val WAIT_DISPLAY_EVERY_NS = 2_000_000_000L

        // nativeCaptureState, as in audio_engine.c.
        private const val STATE_STOPPED_BY_USER = 1
        private const val STATE_NO_DISPLAY = 2
        private const val STATE_DISPLAY_OFF = 3

        private var libraryLoaded = false
        private var loadError: String? = null

        fun loadLibrary(): Boolean {
            if (libraryLoaded) return true
            loadError?.let { return false }

            val osName = System.getProperty("os.name").lowercase()
            val osArch = System.getProperty("os.arch").lowercase()

            val osDir = when {
                osName.contains("win")  -> "windows"
                osName.contains("mac")  -> "macos"
                else                    -> "linux"
            }
            val archDir = when {
                osArch.contains("aarch64") || osArch.contains("arm64") -> "arm64"
                else -> "x86_64"
            }

            val libName = when {
                osName.contains("win")  -> "audio_engine.dll"
                osName.contains("mac")  -> "libaudio_engine.dylib"
                else                    -> "libaudio_engine.so"
            }

            val resourcePath = "/native/$osDir/$archDir/$libName"

            return try {
                val stream: InputStream = AudioEngine::class.java
                    .getResourceAsStream(resourcePath)
                    ?: throw UnsatisfiedLinkError(
                        "Native library not found in classpath: $resourcePath. " +
                                "Run 'gradle copyNativeLib' before starting the app."
                    )

                val extension = libName.substringAfterLast('.', "tmp")
                val tempFile = File.createTempFile("audio_engine_", ".$extension").apply {
                    deleteOnExit()
                }
                stream.use { input -> tempFile.outputStream().use { out -> input.copyTo(out) } }

                System.load(tempFile.absolutePath)
                libraryLoaded = true
                true
            } catch (e: UnsatisfiedLinkError) {
                loadError = e.message ?: "UnsatisfiedLinkError"
                System.err.println("[AudioEngine] Failed to load library: $loadError")
                false
            } catch (e: Exception) {
                loadError = e.message ?: e.toString()
                System.err.println("[AudioEngine] Library load error: $loadError")
                false
            }
        }

        fun getLoadError(): String? = loadError

        /** The outputs as the native engine lists them (Windows), null when it cannot. */
        fun captureDevices(): Array<String?>? = try {
            if (libraryLoaded) AudioEngine().nativeListCaptureDevices() else null
        } catch (e: UnsatisfiedLinkError) {
            // A native library older than the app: nothing to choose from.
            AppDebug.log("[AudioEngine] this native library cannot list the outputs")
            null
        }
    }

    fun start(): Boolean {
        if (!libraryLoaded) {
            lastError = loadError ?: "Native library not loaded. Call AudioEngine.loadLibrary() first."
            return false
        }
        synchronized(lifecycle) {
            if (started) return true
            nativeSetDebug(AppDebug.enabled)
            if (windows) owner = Executors.newSingleThreadExecutor { task ->
                Thread(task, "WFAS-WASAPI").apply { isDaemon = true }
            }
            try {
                val opened = onCaptureThread { openLocked() }
                // macOS with its display off: a client can connect then too, and
                // its audio starts when the display is back.
                if (!opened && captureState() != STATE_DISPLAY_OFF) return false
                failed = false
                broken = !opened
                brokenForNs = 0L
                lastReopenNs = if (opened) 0L else System.nanoTime()
                if (opened) lastError = ""
                capturing = opened
                started = true
            } finally {
                if (!started) {
                    owner?.shutdown()
                    owner = null
                }
            }
        }
        return true
    }

    private fun openLocked(): Boolean {
        val selected = try {
            nativeSelectCaptureDevice(captureDevice)
        } catch (e: UnsatisfiedLinkError) {
            // An older native library only knows the automatic choice.
            captureDevice == null
        }
        if (!selected) {
            lastError = "This native library cannot capture a chosen output"
            return false
        }
        if (nativeStart(sampleRate, channels, bufferFrames, muteRender)) {
            awaitingSamples = windows
            return true
        }
        lastError = nativeGetError().ifEmpty { "Unknown error in nativeStart" }
        return false
    }

    fun stop() {
        synchronized(lifecycle) {
            if (!started) return
            started = false
            try {
                if (libraryLoaded) onCaptureThread { nativeStop() }
            } finally {
                owner?.shutdown()
                owner = null
            }
        }
    }

    /** Why the capture ended, when the system says so (macOS); 0 otherwise and with an older native library. */
    private fun captureState(): Int = try {
        nativeCaptureState()
    } catch (e: UnsatisfiedLinkError) {
        0
    }

    /**
     * The capture broke: opened again, on the same output (or on the default
     * one of the moment, when automatic), for a short time. False when that
     * time is over, when the user ended the capture from the system, or when
     * the engine was stopped meanwhile.
     */
    private suspend fun reopen(): Boolean {
        val now = System.nanoTime()
        val state = captureState()
        val waiting = state == STATE_NO_DISPLAY || state == STATE_DISPLAY_OFF
        if (state == STATE_STOPPED_BY_USER) return giveUp()
        if (!broken) {
            broken = true
            brokenForNs = 0L
            AppDebug.log("[AudioEngine] capture interrupted: $lastError")
        } else if (waiting) {
            brokenForNs = 0L
        } else {
            brokenForNs += minOf(now - lastTryNs, REOPEN_MAX_GAP_NS)
            if (brokenForNs > REOPEN_WINDOW_NS) return giveUp()
        }
        lastTryNs = now
        // Between two attempts the caller goes on as with a silent system: it
        // must not be held here, because WFAS v3 fills the pause with silence.
        val every = if (waiting) WAIT_DISPLAY_EVERY_NS else REOPEN_EVERY_NS
        if (lastReopenNs != 0L && now - lastReopenNs < every) {
            capturing = false
            delay(if (waiting) 20 else 5)
            return true
        }
        synchronized(lifecycle) {
            if (!started) return false
            capturing = onCaptureThread {
                nativeStop()
                openLocked()
            }
        }
        lastReopenNs = System.nanoTime()
        brokenForNs += minOf(lastReopenNs - now, REOPEN_MAX_TRY_NS)
        lastTryNs = lastReopenNs
        return true
    }

    private fun giveUp(): Boolean {
        failed = started
        AppDebug.log("[AudioEngine] capture stopped: $lastError")
        return false
    }

    suspend fun readFrame(): ShortArray? = withContext(Dispatchers.IO) {
        if (!started) {
            lastError = "AudioEngine not started"
            return@withContext null
        }

        if (!capturing) return@withContext if (reopen()) ShortArray(0) else null

        val written = if (windows) synchronized(lifecycle) {
            if (!started) return@withContext null
            onCaptureThread { nativeRead(readBufShort, numSamplesPerRead) }
        } else nativeRead(readBufShort, numSamplesPerRead)

        if (written < 0) {
            if (!started) return@withContext null
            nativeGetError().takeIf { it.isNotEmpty() }?.let { lastError = it }
            return@withContext if (reopen()) ShortArray(0) else null
        }
        if (broken && System.nanoTime() - lastReopenNs > REOPEN_STABLE_NS) {
            AppDebug.log("[AudioEngine] capture resumed")
            broken = false
        }

        if (written == 0) {
            delay(2)
            return@withContext ShortArray(0)
        }

        if (awaitingSamples) {
            awaitingSamples = false
            AppDebug.log("[WASAPI] ${java.time.Instant.now()} first samples delivered: $written")
        }
        readBufShort.copyOf(written)
    }

    val isStarted: Boolean get() = started

    fun setMicMixEnabled(enabled: Boolean): Boolean {
        if (!libraryLoaded) return false
        return nativeMicSetMixEnabled(enabled)
    }

    fun setMicMixVolume(volume: Float) {
        if (!libraryLoaded) return
        nativeMicSetVolume(volume)
    }

    fun pushMicPcm(pcm: ShortArray, numSamples: Int): Int {
        if (!libraryLoaded) return 0
        if (numSamples <= 0) return 0
        val n = if (numSamples > pcm.size) pcm.size else numSamples
        return nativeMicPushPcm(pcm, n)
    }

    fun createVirtualSink(sampleRate: Int = this.sampleRate, channels: Int = this.channels): Boolean {
        if (!libraryLoaded) {
            lastError = loadError ?: "Native library not loaded."
            return false
        }
        nativeSetDebug(AppDebug.enabled)
        val ok = nativeVirtualSinkCreate(sampleRate, channels)
        if (!ok) lastError = nativeGetError().ifEmpty { "Virtual sink creation failed." }
        return ok
    }

    fun destroyVirtualSink() {
        if (!libraryLoaded) return
        nativeVirtualSinkDestroy()
    }

    fun writeToVirtualSink(pcm: ShortArray, numSamples: Int): Int {
        if (!libraryLoaded) return -1
        if (numSamples <= 0) return 0
        val n = if (numSamples > pcm.size) pcm.size else numSamples
        return nativeVirtualSinkWrite(pcm, n)
    }

    fun virtualSinkName(): String {
        if (!libraryLoaded) return ""
        return runCatching { nativeVirtualSinkName() }.getOrDefault("")
    }

    fun micSinkOpen(deviceName: String?, sampleRate: Int = this.sampleRate, channels: Int = this.channels): Boolean {
        if (!libraryLoaded) {
            lastError = loadError ?: "Native library not loaded."
            return false
        }
        nativeSetDebug(AppDebug.enabled)
        val ok = nativeMicSinkOpen(deviceName, sampleRate, channels)
        if (!ok) lastError = nativeGetError().ifEmpty { "MicSink open failed." }
        return ok
    }

    fun micSinkWrite(pcm: ShortArray, numSamples: Int): Int {
        if (!libraryLoaded) return -1
        if (numSamples <= 0) return 0
        val n = if (numSamples > pcm.size) pcm.size else numSamples
        return nativeMicSinkWrite(pcm, n)
    }

    fun micSinkClose() {
        if (!libraryLoaded) return
        runCatching { nativeMicSinkClose() }
    }

    fun micSinkDeviceName(): String {
        if (!libraryLoaded) return ""
        return runCatching { nativeMicSinkDeviceName() }.getOrDefault("")
    }

    fun getSystemVolume(): Float {
        if (!libraryLoaded) return -1f
        return nativeGetSystemVolume()
    }

    fun setSystemVolume(volume: Float) {
        if (!libraryLoaded) return
        nativeSetSystemVolume(volume)
    }
}

enum class MicRoutingMode {
    OFF,
    VIRTUAL_MIC,
    MIX_INTO_STREAM;

    companion object {
        fun fromStringSafe(s: String?): MicRoutingMode =
            runCatching { valueOf(s ?: "OFF") }.getOrDefault(OFF)
    }
}

class SoftwareMicMixer {
    @Volatile private var enabledFlag: Boolean = false
    @Volatile var volume: Float = 1.0f

    val enabled: Boolean get() = enabledFlag

    private val lock = Any()
    private val capacity = 48000 * 2 * 2
    private val ring = ShortArray(capacity)
    private var writeIdx = 0
    private var readIdx = 0

    fun enable(value: Boolean) {
        synchronized(lock) {
            enabledFlag = value
            if (!value) {
                writeIdx = 0
                readIdx = 0
            }
        }
    }

    fun reset() {
        synchronized(lock) {
            writeIdx = 0
            readIdx = 0
        }
    }

    fun pushPcm(buf: ShortArray, numSamples: Int) {
        if (!enabledFlag) return
        synchronized(lock) {
            var r = readIdx
            val w = writeIdx
            val available = (w - r + capacity) % capacity

            var toMix = if (available < numSamples) available else numSamples
            toMix -= toMix % 2

            val vol = volume
            for (i in 0 until toMix) {
                val mic = (ring[r].toFloat() * vol).toInt()
                val sum = (buf[i].toInt() + mic).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                buf[i] = sum.toShort()
                r = (r + 1) % capacity
            }
            readIdx = r
        }
    }

    fun mixInto(buf: ShortArray, n: Int) {
        if (!enabledFlag || n <= 0) return
        synchronized(lock) {
            val w = writeIdx
            var r = readIdx
            val available = (w - r + capacity) % capacity
            if (available <= 0) return

            var toMix = if (n < available) n else available
            toMix -= toMix % 2

            val vol = volume
            for (i in 0 until toMix) {
                val mic = (ring[r].toFloat() * vol).toInt()
                val sum = (buf[i].toInt() + mic)
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                buf[i] = sum.toShort()
                r = (r + 1) % capacity
            }
            readIdx = r
        }
    }
}

object VirtualMicAutodetect {
    data class Detection(
        val mixerInfo: javax.sound.sampled.Mixer.Info?,
        val displayName: String,
        val nativeManaged: Boolean
    )

    private val WIN_MAC_KEYWORDS = arrayOf(
        "CABLE Input", "CABLE-A Input", "CABLE-B Input",
        "VB-Audio", "VoiceMeeter Input",
        "BlackHole", "Loopback", "Soundflower"
    )

    fun isLinux(): Boolean = System.getProperty("os.name").lowercase().contains("linux")
    fun isWindows(): Boolean = System.getProperty("os.name").lowercase().contains("win")
    fun isMac(): Boolean = System.getProperty("os.name").lowercase().let { it.contains("mac") || it.contains("darwin") }

    fun detectManualCable(outputMixers: List<javax.sound.sampled.Mixer.Info>): Detection? {
        for (mixer in outputMixers) {
            val fullName = (mixer.name + " " + mixer.description).lowercase()
            for (kw in WIN_MAC_KEYWORDS) {
                if (fullName.contains(kw.lowercase())) {
                    return Detection(mixer, mixer.name, nativeManaged = false)
                }
            }
        }
        return null
    }
}