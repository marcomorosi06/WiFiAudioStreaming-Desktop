import java.net.NetworkInterface

object WfasPolicy {

    const val MODE_ALWAYS = "ALWAYS"
    const val MODE_OFF = "OFF"
    const val MODE_OFF_ON_USB = "OFF_ON_USB"

    val MODES = listOf(MODE_ALWAYS, MODE_OFF_ON_USB, MODE_OFF)

    @Volatile
    var mode: String = MODE_OFF_ON_USB
        private set

    @Volatile private var overridden = false

    fun configure(value: String?, override: Boolean = false) {
        if (overridden && !override) return
        if (override) overridden = true
        mode = when (value?.uppercase()) {
            MODE_OFF -> MODE_OFF
            MODE_OFF_ON_USB -> MODE_OFF_ON_USB
            MODE_ALWAYS -> MODE_ALWAYS
            else -> MODE_OFF_ON_USB
        }
    }

    // With USB mode on, WFAS is allowed on the cable even before the cable is
    // there: a peer or an interface counts as USB only once it is up.
    fun enabledOnUsb(): Boolean = UsbLink.cableOnly()

    // OFF_ON_USB: off the network for as long as USB mode is on, not only
    // while the cable is up, so that a cable that drops never hands the
    // stream to the network. ALWAYS is the user's explicit choice of both.
    fun enabledOnNetwork(): Boolean = when (mode) {
        MODE_OFF -> false
        MODE_ALWAYS -> true
        else -> !UsbLink.cableOnly()
    }

    fun enabledOn(iface: NetworkInterface): Boolean =
        if (MulticastNet.isUsbInterface(iface)) enabledOnUsb() else enabledOnNetwork()

    fun enabledForPeer(ip: String?): Boolean =
        if (UsbLink.isUsbPeer(ip)) enabledOnUsb() else enabledOnNetwork()

    fun hostOf(address: String?): String? {
        if (address.isNullOrBlank()) return null
        var s = address.trim()
        val named = Regex("hostname=([^,)\\s]+)").find(s)
        if (named != null) return named.groupValues[1].ifBlank { null }
        val slash = s.lastIndexOf('/')
        if (slash >= 0) s = s.substring(slash + 1)
        val colon = s.lastIndexOf(':')
        if (colon > 0) s = s.substring(0, colon)
        return s.ifBlank { null }
    }

    fun enabledForPeerAddress(address: String?): Boolean = enabledForPeer(hostOf(address))

    fun enabledAnywhere(): Boolean = enabledOnNetwork() || enabledOnUsb()

    fun canStartServer(
        rtpEnabled: Boolean,
        httpEnabled: Boolean,
        dlnaEnabled: Boolean = false,
        snapcastEnabled: Boolean = false
    ): Boolean =
        enabledAnywhere() || (if (UsbLink.cableOnly()) UsbLink.isReady() && (rtpEnabled || httpEnabled)
            else rtpEnabled || httpEnabled || dlnaEnabled || snapcastEnabled)

    // Pure version for the UI: Compose does not recompose on UsbLink.isReady(),
    // so the state of the link comes in as observable parameters.
    // With USB mode on, HTTP and RTP need the cable and DLNA and Snapcast stay off.
    fun canStartServerWith(
        mode: String,
        usbOn: Boolean,
        usbReady: Boolean,
        rtpEnabled: Boolean,
        httpEnabled: Boolean,
        dlnaEnabled: Boolean = false,
        snapcastEnabled: Boolean = false
    ): Boolean {
        val onNetwork = when (mode) {
            MODE_OFF -> false
            MODE_ALWAYS -> true
            else -> !usbOn
        }
        val sidecars = if (usbOn) usbReady && (rtpEnabled || httpEnabled)
            else rtpEnabled || httpEnabled || dlnaEnabled || snapcastEnabled
        return onNetwork || usbOn || sidecars
    }
}
