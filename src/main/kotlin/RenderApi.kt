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

/**
 * How the window is drawn: by the GPU or by the CPU (setting ui.renderer).
 *
 * AUTO keeps the platform default: the GPU on Windows (Direct3D) and macOS
 * (Metal), the CPU on Linux, where the launcher passes
 * -Dskiko.renderApi=SOFTWARE because OpenGL misbehaves on some drivers.
 * GPU and SOFTWARE choose for every platform. Drawing with the CPU costs CPU
 * time at every frame, which a heavy game behind the window also wants.
 *
 * skiko reads the property when the first window is created, so [apply] runs
 * in main() before any window, and a change takes effect at the next start.
 * If the GPU cannot be used, skiko falls back to the CPU by itself. The
 * environment variable SKIKO_RENDER_API, when set, still wins over all this.
 */
object RenderApi {
    const val AUTO = "AUTO"
    const val GPU = "GPU"
    const val SOFTWARE = "SOFTWARE"
    val MODES = listOf(AUTO, GPU, SOFTWARE)

    private val os = System.getProperty("os.name").orEmpty().lowercase()
    private val isWindows = os.contains("win")
    private val isMac = os.contains("mac")
    private val isLinux = !isWindows && !isMac

    /** The mode this run was started with (see [apply]). */
    @Volatile
    var applied: String = AUTO
        private set

    /** Whether [mode] draws the window with the GPU on this platform. */
    fun usesGpu(mode: String): Boolean = when (mode) {
        GPU -> true
        SOFTWARE -> false
        else -> !isLinux
    }

    /** The mode to store for a switch set to [gpu]: AUTO when that is the platform default. */
    fun modeFor(gpu: Boolean): String = when {
        gpu == usesGpu(AUTO) -> AUTO
        gpu -> GPU
        else -> SOFTWARE
    }

    /** Whether the window draws differently from what [mode] asks until the next start. */
    fun needsRestart(mode: String): Boolean = usesGpu(mode) != usesGpu(applied)

    /** Sets skiko.renderApi for this run. Call it before the first window. */
    fun apply(mode: String) {
        val m = if (mode in MODES) mode else AUTO
        when (m) {
            GPU -> System.setProperty(
                "skiko.renderApi",
                when {
                    isWindows -> "DIRECT3D"
                    isMac -> "METAL"
                    else -> "OPENGL"
                }
            )
            SOFTWARE -> System.setProperty("skiko.renderApi", "SOFTWARE")
            else -> Unit // the launcher's default
        }
        applied = m
    }
}
