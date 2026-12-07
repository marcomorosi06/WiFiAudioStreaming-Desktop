/*
 * The licence texts inside the app: the folder licenses/ of the jar, as its
 * files.txt lists it (checked at build time by verifyLicenceCopies). Read by
 * Settings > About > Open-source licences and by "wfas --licenses".
 */
object LicenceTexts {
    /** A file of licenses/, or null if this build lacks it. */
    fun text(path: String): String? = runCatching {
        LicenceTexts::class.java.getResourceAsStream("/licenses/$path")?.use { it.readBytes().toString(Charsets.UTF_8) }
    }.getOrNull()

    /** Every file of licenses/ in the order of files.txt (README.txt and the app's own first). */
    fun files(): List<String> {
        val all = text("files.txt")?.lines()?.map { it.trim() }
            ?.filter { it.isNotEmpty() && !it.startsWith("#") && it != "files.txt" }
            .orEmpty()
        val first = listOf("README.txt", "wifi-audio-streaming/NOTICE.txt", "wifi-audio-streaming/LICENSE.txt").filter { it in all }
        return first + (all - first.toSet())
    }
}
