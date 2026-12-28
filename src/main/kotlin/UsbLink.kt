import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.file.Files
import java.nio.file.Paths
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object UsbLink {

    const val DEFAULT_USB_LATENCY_MS = 20
    const val MIN_USB_LATENCY_MS = 5
    const val MAX_USB_LATENCY_MS = 300

    private val IFACE_TOKENS = listOf("rndis", "ncm", "usb")
    private val TETHER_SUBNETS = listOf("192.168.42.", "192.168.112.")

    /**
     * Linux drivers of the network side of a phone on USB: RNDIS and NCM
     * (Android), ECM/EEM (some phones and gadgets), ipheth (iPhone). A USB
     * Ethernet adapter (r8152, ax88179...) is not one of them.
     */
    private val USB_NET_DRIVERS = setOf("rndis_host", "cdc_ncm", "cdc_ether", "cdc_eem", "ipheth")

    /** Words of a macOS hardware port that name a phone or a USB gadget. */
    private val PHONE_PORT_TOKENS = listOf(
        "android", "rndis", "ncm", "gadget", "iphone", "phone", "pixel", "samsung", "galaxy",
        "xiaomi", "redmi", "poco", "oneplus", "motorola", "moto ", "nokia", "oppo", "vivo", "realme",
        "huawei", "honor", "sony", "xperia", "nothing", "fairphone", "asus", "lenovo", "zte", "tcl"
    )

    /** Name prefixes of virtual links (containers, VMs, VPNs, Apple's own): never the cable. */
    private val VIRTUAL_PREFIXES = listOf(
        "docker", "veth", "br-", "virbr", "vmnet", "vboxnet", "utun", "tun", "tap", "wg", "zt",
        "tailscale", "awdl", "llw", "bridge", "anpi", "ham", "lxc", "lxd", "cni", "flannel", "cali", "kube"
    )

    enum class Stage { DISABLED, NOT_FOUND, FOUND_NO_IP, READY }

    private const val NO_IP_MIN_SCORE = 60

    enum class Platform { WINDOWS, MACOS, LINUX }

    data class State(
        val stage: Stage = Stage.DISABLED,
        val interfaceName: String? = null,
        val displayName: String? = null,
        val localAddress: String? = null
    ) {
        val isReady: Boolean get() = stage == Stage.READY
    }

    val platform: Platform by lazy {
        val os = System.getProperty("os.name").lowercase()
        when {
            os.contains("win") -> Platform.WINDOWS
            os.contains("mac") || os.contains("darwin") -> Platform.MACOS
            else -> Platform.LINUX
        }
    }

    @Volatile
    var enabled: Boolean = false
        private set

    @Volatile
    var latencyMs: Int = DEFAULT_USB_LATENCY_MS
        private set

    @Volatile
    var preferredName: String = "Auto"
        private set

    private val stateFlow = MutableStateFlow(State())

    /** The link as last seen, for the window: reading it never asks the system. */
    val states: StateFlow<State> = stateFlow

    var state: State
        get() = stateFlow.value
        private set(value) { stateFlow.value = value }

    /** Held for a few assignments only, never while the adapters are read. */
    private val stateLock = Any()

    /** The settings changed and the adapters were not read since. */
    @Volatile private var rescanWanted = false

    @Volatile private var cachedInterface: NetworkInterface? = null

    @Volatile private var overridden = false

    fun configure(
        on: Boolean,
        presetLatencyMs: Int = DEFAULT_USB_LATENCY_MS,
        prefer: String = "Auto",
        override: Boolean = false
    ) {
        val changed = adopt(on, presetLatencyMs, prefer, override)
        follow()
        // WFAS v3 keeps to the cable (or leaves it) at once, not at its next look.
        if (changed) runCatching { Wfas3Desktop.applyNetwork(Wfas3Desktop.appSettings) }
    }

    /**
     * Take the settings in memory, without a call to the system: from here on
     * [cableOnly] answers by them. True if they changed; [follow] then looks
     * for the cable.
     */
    fun adopt(on: Boolean, presetLatencyMs: Int, prefer: String, override: Boolean = false): Boolean =
        synchronized(stateLock) {
            if (overridden && !override) return false
            if (override) overridden = true
            val newLatency = presetLatencyMs.coerceIn(MIN_USB_LATENCY_MS, MAX_USB_LATENCY_MS)
            val linkChanged = on != enabled || prefer != preferredName
            val changed = linkChanged || newLatency != latencyMs
            latencyMs = newLatency
            preferredName = prefer
            enabled = on
            if (!on) {
                cachedInterface = null
                state = State()
                rescanWanted = false
            } else if (linkChanged) {
                rescanWanted = true
                // On, and not looked for yet: nothing is known to be there.
                if (state.stage == Stage.DISABLED) state = State(Stage.NOT_FOUND)
            }
            changed
        }

    /** Look for the cable if the settings changed since the last look; it reads the adapters. */
    fun follow() {
        if (!rescanWanted) return
        rescanWanted = false
        NetAddr.invalidateScan()
        refresh(force = true)
    }

    private const val SCAN_THROTTLE_MS = 1000L

    @Volatile private var lastScanAt = 0L

    fun refresh(force: Boolean = false): State {
        if (!enabled) return State()
        val now = System.currentTimeMillis()
        if (!force && now - lastScanAt < SCAN_THROTTLE_MS) return state
        lastScanAt = now
        val iface = findInterface()
        val addr = iface?.let { firstIpv4(it) }
        val stranded = if (iface != null && addr != null) null else strandedCandidate()
        val shown = iface ?: stranded
        val next = State(
            stage = when {
                iface != null && addr != null -> Stage.READY
                stranded != null -> Stage.FOUND_NO_IP
                else -> Stage.NOT_FOUND
            },
            interfaceName = shown?.name,
            displayName = shown?.displayName ?: shown?.name,
            localAddress = addr
        )
        synchronized(stateLock) {
            // Turned off while the adapters were read: what was found no longer counts.
            if (!enabled) return state
            cachedInterface = iface
            if (next != state) {
                state = next
                AppDebug.log("[USB] state=$next platform=$platform")
            }
        }
        return next
    }

    fun activeInterface(): NetworkInterface? {
        if (!enabled) return null
        val cached = cachedInterface
        if (cached != null && runCatching { cached.isUp }.getOrDefault(false) &&
            firstIpv4(cached) != null
        ) return cached
        refresh()
        return cachedInterface
    }

    fun isReady(): Boolean = enabled && activeInterface() != null

    /**
     * USB mode means the cable only: while it is on, no audio leaves through
     * any other network, whatever protocol. WFAS v3 keeps to the cable in its
     * engine (Wfas3Engine.keepToLink); WFAS v2 through WfasPolicy; HTTP and
     * RTP serve the cable alone, and DLNA and Snapcast, which only work on a
     * network, stay off. While the cable is not there nothing is sent.
     */
    fun cableOnly(): Boolean = enabled

    /** The IPv4 address of this computer on the cable, or null while it is not there. */
    fun cableAddress(): java.net.InetAddress? = activeInterface()?.let { iface ->
        runCatching { iface.inetAddresses.toList().firstOrNull { it is Inet4Address && !it.isLoopbackAddress } }.getOrNull()
    }

    fun effectiveLatencyMs(configured: Int): Int =
        if (isReady()) latencyMs else configured

    fun isUsbAddress(host: String?): Boolean {
        if (host == null) return false
        return TETHER_SUBNETS.any { host.startsWith(it) }
    }

    private fun sharesSubnet(iface: NetworkInterface, host: String): Boolean {
        val peer = runCatching { java.net.InetAddress.getByName(host) }.getOrNull() ?: return false
        if (peer !is java.net.Inet4Address) return false
        val peerBits = toInt(peer.address)
        return runCatching {
            iface.interfaceAddresses.any { ia ->
                val local = ia.address
                if (local !is java.net.Inet4Address) return@any false
                val prefix = ia.networkPrefixLength.toInt()
                if (prefix !in 1..32) return@any false
                val mask = if (prefix == 32) -1 else (-1 shl (32 - prefix))
                (toInt(local.address) and mask) == (peerBits and mask)
            }
        }.getOrDefault(false)
    }

    fun isUsbPeer(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val iface = activeInterface() ?: return false
        return sharesSubnet(iface, host) || isUsbAddress(host)
    }

    @Volatile private var detectedCache: NetworkInterface? = null
    @Volatile private var detectedAt = 0L

    fun detectedInterface(): NetworkInterface? {
        if (enabled) activeInterface()?.let { return it }
        val now = System.currentTimeMillis()
        if (detectedAt != 0L && now - detectedAt < SCAN_THROTTLE_MS) return detectedCache
        detectedAt = now
        detectedCache = findInterface()
        return detectedCache
    }

    fun isUsbPeerDetected(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        if (isUsbAddress(host)) return true
        val iface = detectedInterface() ?: return false
        return sharesSubnet(iface, host)
    }

    private fun toInt(bytes: ByteArray): Int =
        ((bytes[0].toInt() and 0xFF) shl 24) or
                ((bytes[1].toInt() and 0xFF) shl 16) or
                ((bytes[2].toInt() and 0xFF) shl 8) or
                (bytes[3].toInt() and 0xFF)

    private fun forcedInterface(): NetworkInterface? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .firstOrNull { it.name == preferredName || it.displayName == preferredName }
    }.getOrNull()

    fun findInterface(): NetworkInterface? {
        if (preferredName != "Auto") {
            val forced = forcedInterface()
            return if (forced != null && firstIpv4(forced) != null) forced else null
        }
        return scored().maxByOrNull { it.second }?.first
    }

    private fun strandedCandidate(): NetworkInterface? {
        if (preferredName != "Auto") {
            val forced = forcedInterface()
            return if (forced != null && firstIpv4(forced) == null) forced else null
        }
        return scored(requireIpv4 = false)
            .filter { firstIpv4(it.first) == null && it.second >= NO_IP_MIN_SCORE }
            .maxByOrNull { it.second }?.first
    }

    fun candidates(): List<NetworkInterface> =
        scored(requireIpv4 = false).sortedByDescending { it.second }.map { it.first }

    private fun scored(requireIpv4: Boolean = true): List<Pair<NetworkInterface, Int>> {
        val all = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }
            .getOrNull() ?: return emptyList()
        return all.mapNotNull { iface ->
            val usable = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
            if (!usable) return@mapNotNull null
            if (requireIpv4 && firstIpv4(iface) == null) return@mapNotNull null
            iface to score(iface)
        }.filter { it.second > 0 }
    }

    private fun score(iface: NetworkInterface): Int {
        var s = 0
        val name = iface.name?.lowercase().orEmpty()
        val display = runCatching { iface.displayName?.lowercase() }.getOrNull().orEmpty()
        if (display.contains("remote ndis")) s += 120
        if (display.contains("ndis")) s += 60
        if (display.contains("internet sharing")) s += 60
        if (display.contains("tether")) s += 60
        if (display.contains("android")) s += 40
        if (display.contains("gadget")) s += 70
        if (display.contains("cdc")) s += 70
        if (IFACE_TOKENS.any { display.contains(it) }) s += 70
        if (IFACE_TOKENS.any { name.startsWith(it) }) s += 70
        if (platform == Platform.LINUX && Regex("^en.*u[0-9]+").containsMatchIn(name)) s += 70
        if (ipv4List(iface).any { host -> TETHER_SUBNETS.any { host.startsWith(it) } }) s += 90
        // What the system knows beats what the name suggests: the driver on
        // Linux (an "enx..." name says nothing), the hardware port on macOS
        // (there the display name is just "en7").
        if (linuxDriver(iface.name) in USB_NET_DRIVERS) s += 150
        val port = macHardwarePort(iface.name)?.lowercase()
        if (port != null && PHONE_PORT_TOKENS.any { port.contains(it) }) s += 150
        // A phone hands out a link with a random, locally administered MAC
        // address; a real network card has the one of its maker. Counted only
        // where the system says more: on Linux a device on the USB bus, on
        // macOS a hardware port already read (a private Wi-Fi address is
        // locally administered too). Windows names the adapters well enough.
        val laaCounts = when (platform) {
            Platform.LINUX -> linuxOnUsb(iface.name)
            Platform.MACOS -> port != null
            Platform.WINDOWS -> false
        }
        if (laaCounts && locallyAdministered(iface) && ipv4List(iface).any { isPrivate4(it) }) s += 50
        if (VIRTUAL_PREFIXES.any { name.startsWith(it) }) s -= 300
        if (display.contains("wintun") || display.contains("wireguard") || display.contains("zerotier") ||
            display.contains("openvpn") || display.contains("npcap") || display.contains("bluetooth")
        ) s -= 300
        if (port != null && (port.contains("wi-fi") || port.contains("thunderbolt") || port.contains("bluetooth"))) s -= 300
        if (display.contains("virtual") || display.contains("vmware") ||
            display.contains("hyper-v") || display.contains("wsl") ||
            display.contains("loopback") || display.contains("tap") ||
            display.contains("tunnel")
        ) s -= 300
        if (display.contains("wi-fi") || display.contains("wireless") ||
            name.startsWith("wlan") || name.startsWith("wl")
        ) s -= 300
        return s
    }

    private fun ipv4List(iface: NetworkInterface): List<String> = runCatching {
        iface.inetAddresses.toList()
            .filterIsInstance<Inet4Address>()
            .filterNot { it.isLoopbackAddress }
            .mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())

    private fun firstIpv4(iface: NetworkInterface): String? = ipv4List(iface).firstOrNull()

    private fun isPrivate4(host: String): Boolean =
        host.startsWith("10.") || host.startsWith("192.168.") ||
            Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\.").containsMatchIn(host)

    private fun locallyAdministered(iface: NetworkInterface): Boolean = runCatching {
        val mac = iface.hardwareAddress
        mac != null && mac.size == 6 && (mac[0].toInt() and 0x02) != 0
    }.getOrDefault(false)

    /** Linux: the driver of [name] (/sys/class/net/<name>/device/driver), or null. */
    private fun linuxDriver(name: String?): String? {
        if (platform != Platform.LINUX || name == null) return null
        // A plain interface name only: it becomes a path component.
        if (!Regex("^[A-Za-z0-9_.:-]{1,15}$").matches(name) || name == "." || name == "..") return null
        return runCatching {
            val p = Paths.get("/sys/class/net", name, "device", "driver")
            if (!Files.exists(p)) null else p.toRealPath().fileName?.toString()
        }.getOrNull()
    }

    /** Linux: whether the device of [name] sits on the USB bus. */
    private fun linuxOnUsb(name: String?): Boolean {
        if (platform != Platform.LINUX || name == null) return false
        if (!Regex("^[A-Za-z0-9_.:-]{1,15}$").matches(name) || name == "." || name == "..") return false
        return runCatching {
            val p = Paths.get("/sys/class/net", name, "device")
            Files.exists(p) && p.toRealPath().toString().contains("/usb")
        }.getOrDefault(false)
    }

    @Volatile private var macPorts: Map<String, String> = emptyMap()
    @Volatile private var macPortsAt = 0L
    @Volatile private var macPortsBusy = false

    /**
     * macOS: the hardware port of [name] ("Pixel 8", "Wi-Fi"...), from
     * networksetup, read again at most every 10 s on a thread of its own so
     * that no caller waits for it; null until the first answer.
     */
    private fun macHardwarePort(name: String?): String? {
        if (platform != Platform.MACOS || name == null) return null
        val now = System.currentTimeMillis()
        if (!macPortsBusy && now - macPortsAt > 10_000L) {
            macPortsBusy = true
            macPortsAt = now
            Thread({
                try { macPorts = readMacPorts() } finally { macPortsBusy = false }
            }, "usb-ports").apply { isDaemon = true; start() }
        }
        return macPorts[name]
    }

    private fun readMacPorts(): Map<String, String> = runCatching {
        val p = ProcessBuilder("/usr/sbin/networksetup", "-listallhardwareports")
            .redirectErrorStream(true).start()
        if (!p.waitFor(3, TimeUnit.SECONDS)) { p.destroyForcibly(); return@runCatching emptyMap<String, String>() }
        val out = HashMap<String, String>()
        var port: String? = null
        p.inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                val t = line.trim()
                when {
                    t.startsWith("Hardware Port:") -> port = t.removePrefix("Hardware Port:").trim()
                    t.startsWith("Device:") -> { val d = t.removePrefix("Device:").trim(); port?.let { if (d.isNotEmpty()) out[d] = it }; port = null }
                }
            }
        }
        out
    }.getOrDefault(emptyMap())

    fun inspect(): List<String> {
        val all = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }.getOrNull()
            ?: return listOf("enumeration failed: NetworkInterface.getNetworkInterfaces() returned nothing")
        if (all.isEmpty()) return listOf("enumeration returned no interfaces")
        return all.map { iface ->
            runCatching {
                val name = runCatching { iface.name }.getOrDefault("?")
                val display = runCatching { iface.displayName }.getOrNull() ?: "-"
                val v4 = ipv4List(iface).joinToString(",").ifBlank { "-" }
                val v6 = runCatching {
                    iface.inetAddresses.toList()
                        .filterIsInstance<java.net.Inet6Address>()
                        .mapNotNull { it.hostAddress }
                        .joinToString(",")
                }.getOrNull()?.ifBlank { "-" } ?: "-"
                val up = runCatching { iface.isUp }.getOrDefault(false)
                val virt = runCatching { iface.isVirtual }.getOrDefault(false)
                val mcast = runCatching { iface.supportsMulticast() }.getOrDefault(false)
                val driver = linuxDriver(iface.name) ?: "-"
                val port = macHardwarePort(iface.name) ?: "-"
                val laa = locallyAdministered(iface)
                "$name | $display | v4=$v4 | v6=$v6 | up=$up virtual=$virt mcast=$mcast | driver=$driver port=$port laa=$laa | score=${score(iface)}"
            }.getOrElse { "interface unreadable: ${it.javaClass.simpleName}: ${it.message}" }
        }
    }

    fun diagnosticKey(): String = when {
        !enabled -> "usb_diag_disabled"
        state.isReady -> "usb_diag_ready"
        state.stage == Stage.FOUND_NO_IP -> "usb_diag_no_ip"
        platform == Platform.MACOS -> "usb_diag_macos"
        platform == Platform.WINDOWS -> "usb_diag_windows"
        else -> "usb_diag_linux"
    }

    fun diagnosticText(): String {
        val s = state
        return when (diagnosticKey()) {
            "usb_diag_ready" -> Strings.get(
                "usb_diag_ready", s.displayName ?: "usb", s.localAddress ?: "-"
            )
            "usb_diag_no_ip" -> Strings.get(
                "usb_diag_no_ip", s.displayName ?: s.interfaceName ?: "usb"
            )
            else -> Strings.get(diagnosticKey())
        }
    }

    fun hintKey(): String = when {
        state.isReady -> "usb_panel_hint_ready"
        state.stage == Stage.FOUND_NO_IP -> "usb_panel_hint_no_ip"
        else -> "usb_panel_hint_waiting"
    }
}
