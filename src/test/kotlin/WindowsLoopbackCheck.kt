// SPDX-License-Identifier: EUPL-1.2-or-later
import kotlinx.coroutines.runBlocking
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import kotlin.concurrent.thread

/** Windows only. Use the test DLL for --simulate-resume, production DLL otherwise.
 * Reads and discards samples without changing the endpoint mute setting. */
object WindowsLoopbackCheck {
    private external fun resume()
    private external fun defaultChanged()
    private external fun checkErrors(): Boolean

    @JvmStatic fun main(args: Array<String>) = runBlocking {
        check(AudioEngine.loadLibrary()) { AudioEngine.getLoadError().orEmpty() }
        if ("--simulate-resume" in args) {
            check(checkErrors())
            val id = checkNotNull(AudioEngine.captureDevices()).toList().chunked(3)
                .first { it[2] == "1" }[0]!!
            for (choice in listOf(null, id)) {
                val selected = AudioEngine(bufferFrames = 512, muteRender = false, captureDevice = choice)
                check(selected.start()) { selected.lastError }
                try {
                    defaultChanged()
                    checkNotNull(selected.readFrame())
                    check(selected.lastError.contains("Default render endpoint changed") == (choice == null))
                } finally {
                    selected.stop()
                }
            }
        }
        val engine = AudioEngine(bufferFrames = 512, muteRender = false)
        if ("--render-silence" in args) {
            val format = AudioFormat(48000f, 16, 2, true, false)
            AudioSystem.getSourceDataLine(format).use { line ->
                line.open(format)
                line.start()
                val writer = thread(isDaemon = true) {
                    val zeros = ByteArray(4096)
                    while (line.isOpen) line.write(zeros, 0, zeros.size)
                }
                poll(engine, args, true)
                line.close()
                writer.join(1000)
            }
        } else poll(engine, args, false)
        check(!engine.isStarted)
        println("WindowsLoopbackCheck passed")
    }

    private suspend fun poll(engine: AudioEngine, args: Array<String>, requireFrames: Boolean) {
        repeat(2) {
            check(engine.start()) { engine.lastError }
            try {
                checkNotNull(engine.readFrame())
                if ("--simulate-resume" in args) {
                    resume()
                    check(checkNotNull(engine.readFrame()).isEmpty())
                    check(engine.lastError.contains("Windows automatic resume"))
                }
                var samples = 0
                repeat(30) { samples += checkNotNull(engine.readFrame()).size }
                println("Loopback poll succeeded, $samples samples discarded")
                if (requireFrames) check(samples > 0)
            } finally {
                engine.stop()
            }
        }
    }
}
