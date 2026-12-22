import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface

object NetAddr {

    data class Local(
        val address: InetAddress,
        val ifaceName: String,
        val score: Int
    ) {
        val isV6: Boolean get() = address is Inet6Address
        val host: String get() = address.hostAddress ?: ""
        val hostNoZone: String get() = host.substringBefore('%')
    }

    fun isV6Literal(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        val bare = value.trim().removeSurrounding("[", "]")
        return bare.contains(':')
    }

    /**
     * True for a literal IPv4 or IPv6 address, brackets and zone id allowed.
     * Never resolves: validating an address must not touch the network, and a
     * name that would need a DNS lookup is not something to hand to a socket on
     * the strength of an incoming command.
     *
     * A shape check, not a range check. Which addresses are reachable is the
     * user's topology to decide - VPN and CGNAT ranges are legitimate here - so
     * this only rejects what is not an address at all.
     */
    fun isLiteralAddress(value: String?): Boolean {
        val raw = value?.trim()?.removeSurrounding("[", "]")?.substringBefore('%') ?: return false
        if (raw.isEmpty()) return false
        if (raw.contains(':')) {
            if (raw.count { it == ':' } !in 2..8) return false
            return raw.all { it == ':' || it == '.' || it.isDigit() || it.lowercaseChar() in 'a'..'f' }
        }
        val parts = raw.split('.')
        if (parts.size != 4) return false
        return parts.all { p ->
            p.isNotEmpty() && p.length <= 3 && p.all(Char::isDigit) && p.toInt() in 0..255
        }
    }

    /**
     * True for addresses that stay on a local network: private and CGNAT IPv4,
     * link-local, loopback, multicast, and IPv6 unique-local. Only used to warn
     * the user, never to refuse: VPN and other topologies are legitimate.
     * Never resolves a name.
     */
    fun isLocalScope(value: String?): Boolean {
        if (!isLiteralAddress(value)) return false
        val bare = value.orEmpty().trim().removeSurrounding("[", "]").substringBefore('%')
        val address = runCatching { InetAddress.getByName(bare) }.getOrNull() ?: return false
        if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress ||
            address.isAnyLocalAddress || address.isMulticastAddress
        ) return true
        val b = address.address
        return when (address) {
            is Inet4Address -> (b[0].toInt() and 0xFF) == 100 && (b[1].toInt() and 0xC0) == 0x40
            is Inet6Address -> (b[0].toInt() and 0xFE) == 0xFC
            else -> false
        }
    }

    /**
     * Whether a literal address string and an address taken from a socket name
     * the same host. Zone ids and IPv4-mapped forms compare equal to their plain
     * form. Never resolves a name: anything that is not a literal is no match.
     */
    fun sameAddress(host: String?, address: InetAddress?): Boolean {
        if (address == null || !isLiteralAddress(host)) return false
        val bare = host.orEmpty().trim().removeSurrounding("[", "]").substringBefore('%')
        val parsed = runCatching { InetAddress.getByName(bare) }.getOrNull() ?: return false
        return parsed.address.contentEquals(address.address)
    }

    fun display(host: String?): String {
        val h = host?.trim().orEmpty()
        if (h.isEmpty()) return h
        if (!isV6Literal(h)) return h
        val bare = h.removeSurrounding("[", "]")
        return "[$bare]"
    }

    fun hostPort(host: String?, port: Int): String = "${display(host)}:$port"

    fun normalize(input: String?): String {
        var s = input?.trim().orEmpty()
        if (s.isEmpty()) return s
        if (s.startsWith("[")) {
            val close = s.indexOf(']')
            if (close > 0) return s.substring(1, close)
        }
        if (s.count { it == ':' } == 1) s = s.substringBefore(':')
        return s
    }

    fun splitHostPort(input: String?, defaultPort: Int): Pair<String, Int> {
        val s = input?.trim().orEmpty()
        if (s.isEmpty()) return "" to defaultPort
        if (s.startsWith("[")) {
            val close = s.indexOf(']')
            if (close > 0) {
                val host = s.substring(1, close)
                val rest = s.substring(close + 1)
                val port = rest.removePrefix(":").toIntOrNull() ?: defaultPort
                return host to port
            }
        }
        if (s.count { it == ':' } == 1) {
            val host = s.substringBefore(':')
            val port = s.substringAfter(':').toIntOrNull() ?: defaultPort
            return host to port
        }
        return s to defaultPort
    }

    fun resolve(host: String?): InetAddress? {
        val h = normalize(host)
        if (h.isEmpty()) return null
        return runCatching { InetAddress.getByName(h) }.getOrNull()
    }

    fun literalHost(socketAddress: Any?): String? {
        if (socketAddress == null) return null
        val raw = runCatching {
            socketAddress.javaClass
                .getMethod("getAddress\$ktor_network")
                .invoke(socketAddress)
        }.getOrNull() as? java.net.InetSocketAddress ?: return null
        val inet = raw.address ?: return null
        return inet.hostAddress?.ifBlank { null }
    }

    fun literalHostOfText(text: String?): String? {
        if (text.isNullOrBlank()) return null
        var s = text.trim()
        val slash = s.lastIndexOf('/')
        if (slash >= 0) s = s.substring(slash + 1)
        if (s.startsWith("[")) {
            val close = s.indexOf(']')
            if (close > 0) return s.substring(1, close).ifBlank { null }
        }
        val colon = s.lastIndexOf(':')
        if (colon > 0 && s.substring(colon + 1).toIntOrNull() != null) s = s.substring(0, colon)
        return s.ifBlank { null }
    }

    enum class Family(val key: String) {
        AUTO("auto"), V4("ipv4"), V6("ipv6");

        companion object {
            /** The values as they are saved in the settings. */
            val KEYS: List<String> = entries.map { it.key }

            fun fromKey(value: String?): Family =
                entries.firstOrNull { it.key.equals(value, ignoreCase = true) } ?: AUTO
        }
    }

    @Volatile
    var preferredFamily: Family = Family.AUTO

    @Volatile private var familyOverridden = false

    /** An [override], from the command line, wins over the settings for the whole run. */
    fun configureFamily(value: Family, override: Boolean = false) {
        if (familyOverridden && !override) return
        if (override) familyOverridden = true
        preferredFamily = value
    }

    /** 192.0.0.0/29, set aside by RFC 7335 for the client side of 464XLAT (CLAT). */
    private val CLAT_PREFIX = byteArrayOf(192.toByte(), 0, 0)
    private const val CLAT_HOST_MASK = 0xF8

    /**
     * True for the address a device gives itself on an IPv6-only network, so
     * that IPv4 programs still reach the Internet through NAT64. Nobody on the
     * local network can reach it, and a multicast sent from it is translated
     * to a unicast that nobody receives: it is not an IPv4 network.
     */
    fun isClat(address: InetAddress): Boolean {
        if (address !is Inet4Address) return false
        val b = address.address
        return CLAT_PREFIX.indices.all { b[it] == CLAT_PREFIX[it] } && (b[3].toInt() and CLAT_HOST_MASK) == 0
    }

    /** An IPv4 address other devices can be reached from: not loopback, not CLAT. */
    fun isRealV4(address: InetAddress): Boolean =
        address is Inet4Address && !address.isLoopbackAddress && !isClat(address)

    fun allows(address: InetAddress): Boolean = when (preferredFamily) {
        Family.AUTO -> true
        Family.V4 -> address is Inet4Address
        Family.V6 -> address is Inet6Address
    }

    fun score(address: InetAddress): Int {
        if (address.isLoopbackAddress) return -1000
        val base = when {
            address is Inet4Address -> when {
                address.isLinkLocalAddress -> 10
                address.isSiteLocalAddress -> 100
                else -> 80
            }
            address is Inet6Address -> when {
                address.isLinkLocalAddress -> 40
                isUniqueLocal(address) -> 90
                address.isSiteLocalAddress -> 70
                else -> 85
            }
            else -> 0
        }
        val bias = when (preferredFamily) {
            Family.AUTO -> 0
            Family.V4 -> if (address is Inet4Address) 500 else -400
            Family.V6 -> if (address is Inet6Address) 500 else -400
        }
        return base + bias
    }

    private fun isUniqueLocal(address: Inet6Address): Boolean {
        val b = address.address
        return b.isNotEmpty() && (b[0].toInt() and 0xFE) == 0xFC
    }

    private const val SCAN_CACHE_MS = 1000L

    @Volatile private var cachedLocals: List<Local>? = null
    @Volatile private var cachedLocalsAt = 0L

    fun invalidateScan() {
        cachedLocals = null
    }

    fun localAddresses(): List<Local> {
        val now = System.currentTimeMillis()
        cachedLocals?.let { if (now - cachedLocalsAt < SCAN_CACHE_MS) return it }
        val out = mutableListOf<Local>()
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { iface ->
                val usable = runCatching { iface.isUp && !iface.isLoopback }.getOrDefault(false)
                if (!usable) return@forEach
                val name = iface.displayName ?: iface.name ?: return@forEach
                if (name.contains("VMware", true) || name.contains("Hyper-V", true) ||
                    name.contains("WSL", true) || name.contains("Virtual", true)
                ) return@forEach
                iface.inetAddresses.toList().forEach { addr ->
                    if (addr.isLoopbackAddress || addr.isMulticastAddress || isClat(addr)) return@forEach
                    out.add(Local(addr, iface.name ?: name, score(addr)))
                }
            }
        }
        val sorted = out.sortedByDescending { it.score }
        cachedLocals = sorted
        cachedLocalsAt = now
        return sorted
    }

    fun bestLocalAddress(): String =
        localAddresses().firstOrNull()?.host ?: "127.0.0.1"

    fun isSelfAddress(host: String?): Boolean {
        val bare = normalize(host)
            .removeSurrounding("[", "]")
            .substringBefore('%')
            .lowercase()
        if (bare.isBlank()) return false
        if (bare == "127.0.0.1" || bare == "::1" || bare == "localhost") return true
        return localAddresses().any {
            it.hostNoZone.removeSurrounding("[", "]").lowercase() == bare
        }
    }

    fun hasIpv4(): Boolean = localAddresses().any { !it.isV6 }

    fun hasIpv6(): Boolean = localAddresses().any { it.isV6 }

    private val dualStackCapable: Boolean by lazy {
        runCatching {
            java.net.DatagramSocket(null).use { s ->
                s.reuseAddress = true
                s.bind(java.net.InetSocketAddress(InetAddress.getByName("::"), 0))
                true
            }
        }.getOrDefault(false)
    }

    fun wildcardHost(): String = when {
        preferredFamily == Family.V4 -> "0.0.0.0"
        preferredFamily == Family.V6 -> "::"
        !hasIpv4() && hasIpv6() && dualStackCapable -> "::"
        else -> "0.0.0.0"
    }

    fun wildcardFor(host: String?): String =
        if (isV6Literal(host)) "::" else "0.0.0.0"

    fun addressScore(host: String?): Int {
        val a = resolve(host) ?: return -1000
        return score(a)
    }

    fun shouldAdoptAddress(
        currentHost: String?,
        currentLastSeen: Long,
        candidateHost: String?,
        now: Long,
        staleAfterMs: Long = 10_000L
    ): Boolean {
        if (currentHost.isNullOrBlank()) return true
        if (currentHost == candidateHost) return true
        if (now - currentLastSeen > staleAfterMs) return true
        return addressScore(candidateHost) > addressScore(currentHost)
    }

    fun interfaceHasV4(iface: NetworkInterface): Boolean = runCatching {
        iface.inetAddresses.toList().any(::isRealV4)
    }.getOrDefault(false)

    fun interfaceHasV6(iface: NetworkInterface): Boolean = runCatching {
        iface.inetAddresses.toList().any { it is Inet6Address && !it.isLoopbackAddress }
    }.getOrDefault(false)

    /**
     * The interfaces to offer in the settings: those with an IPv4 address or a
     * routable IPv6 one. Nearly every virtual adapter has a link-local IPv6
     * address, so those come in only when there is nothing else.
     */
    fun selectableInterfaces(): List<NetworkInterface> {
        val up = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { runCatching { it.isUp && !it.isLoopback }.getOrDefault(false) }
        }.getOrDefault(emptyList())
        return up.filter { isSelectable(it.inetAddresses.toList()) }.ifEmpty { up.filter(::interfaceHasV6) }
    }

    internal fun isSelectable(addresses: List<InetAddress>): Boolean = addresses.any {
        isRealV4(it) || (it is Inet6Address && !it.isLoopbackAddress && !it.isLinkLocalAddress)
    }
}
