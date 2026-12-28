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

import java.util.prefs.Preferences

data class AllSettings(
    val app: AppSettings,
    val audio: AudioSettings_V1,
    val streamingPort: String,
    val micPort: String,
    val micRoutingMode: String = "OFF"
)

data class AppSettings(
    val theme: Theme = Theme.System,
    val hideWindowsPrivacyBanner: Boolean = false,
    val hideWindowsRoutingBanner: Boolean = false,
    val customThemeColor: Long? = null,
    // Off: every colour of the window comes from the theme. On: the sections
    // get their own Material colours (amber, green, pink, teal) on top of it.
    val materialHues: Boolean = false,
    // Black and white: greys only, on pure black (#000000) in the dark theme.
    // It goes over the theme colour and the Material colours.
    val monochrome: Boolean = false,
    val rtpEnabled: Boolean = false,
    val httpEnabled: Boolean = false,
    val httpPort: String = "8080",
    val httpSafariMode: Boolean = false,
    val dlnaEnabled: Boolean = false,
    val dlnaPort: String = "8081",
    val dlnaFormat: String = "auto",
    val dlnaDevices: List<String> = emptyList(),
    val snapcastEnabled: Boolean = false,
    val snapcastPort: String = SnapcastDefaults.STREAM_PORT.toString(),
    val snapcastControlPort: String = SnapcastDefaults.CONTROL_PORT.toString(),
    val snapcastCodec: String = SnapcastCodecs.PCM,
    val snapcastChunkMs: Int = SnapcastDefaults.CHUNK_MS,
    val snapcastBufferMs: Int = SnapcastDefaults.BUFFER_MS,
    val snapcastStreamName: String = SnapcastDefaults.STREAM_NAME,
    /** Tell Snapcast a random address, not this computer's MAC (SnapcastIdentity): as a server and as a client. */
    val snapcastRandomMac: Boolean = false,
    val networkInterface: String = "Auto",
    /** One of [NetAddr.Family.KEYS]. */
    val ipFamily: String = NetAddr.Family.AUTO.key,
    val rtpPort: String = "9094",
    val launchAtStartup: Boolean = false,
    val autoStartServer: Boolean = false,
    val autoStartMulticast: Boolean = true,
    /** Ritardo prima dell'avvio automatico: la rete non e' sempre pronta al login. */
    val autoStartDelaySec: Int = 0,
    /** Attende un indirizzo locale utilizzabile invece di partire e fallire. */
    val autoStartRequireNetwork: Boolean = true,
    /** Volume da applicare all'avvio automatico. -1 = lascia com'e'. */
    val autoStartVolume: Int = -1,
    /** Sicurezza del server avviato in automatico. INHERIT = quella generale. */
    val autoStartSecurityMode: String = AutoStartSecurity.INHERIT,
    /**
     * Cifratura del server avviato in automatico: INHERIT, ON oppure OFF.
     * E' una scelta separata da quella generale perche' le due cose servono a
     * momenti diversi: la sessione presidiata puo' restare in chiaro per farsi
     * ispezionare con Wireshark, mentre quella che parte da sola e resta su per
     * ore conviene cifrarla. Vale solo con una chiave: senza, non c'e' niente
     * con cui cifrare.
     */
    val autoStartEncryption: String = AutoStartSecurity.INHERIT,
    val muteRender: Boolean = true,
    /** The output the server captures (CaptureDevice.id, or a name written by hand); empty: automatic. */
    val captureDevice: String = "",
    /** The name it had when it was chosen, shown when it is not connected. */
    val captureDeviceName: String = "",
    val serverPersist: Boolean = false,
    val lastMulticastMode: Boolean = false,
    // The screen the window was on, server or client: it opens there next time.
    val lastModeServer: Boolean = true,
    val autoConnectClientEnabled: Boolean = false,
    /**
     * Voci di connessione automatica in forma testuale (vedi [AutoConnectTarget]).
     * Il nome resta quello storico perche' una voce che era solo un indirizzo
     * continua a leggersi senza migrazioni.
     */
    val autoConnectIps: List<String> = emptyList(),
    /**
     * Sorgenti RTP salvate nella sezione Ricevi, una riga per sorgente
     * (vedi [RtpSource.serialize]). Sono configurazioni, non segreti.
     */
    val rtpSources: List<String> = emptyList(),
    /**
     * Server Snapcast salvati nella sezione Ricevi, una riga per server
     * (vedi [SnapcastServerRef.serialize]).
     */
    val snapcastServers: List<String> = emptyList(),
    /** Ogni quanto ricontrollare la lista, in secondi. */
    val autoConnectIntervalSec: Int = 5,
    /** Quanto aspettare dopo una disconnessione prima di riprovare, in secondi. */
    val autoConnectRetryDelaySec: Int = 10,
    /**
     * Se il server chiede la chiave e la voce non ne ha una salvata: chiedere
     * all'utente (true) o saltare quel server (false). Il default e' saltare,
     * perche' una procedura automatica che si ferma su una finestra modale non
     * e' piu' automatica.
     */
    val autoConnectPromptForKey: Boolean = false,
    val connectionSoundEnabled: Boolean = true,
    val disconnectionSoundEnabled: Boolean = true,
    val useNativeEngine: Boolean = true,
    val startMinimizedToTray: Boolean = false,
    val closeToTray: Boolean = false,
    val autoUpdateCheckEnabled: Boolean = true,
    val securityMode: String = "OFF",
    val authKey: String = "",
    val rememberAuthKey: Boolean = true,
    // On unless the user turned it off: with a key and no encryption the
    // handshake is authenticated but the audio itself travels in cleartext.
    val encryptionEnabled: Boolean = true,
    val qrPairingEnabled: Boolean = false,
    val manualAuthKey: String = "",
    val developerMode: Boolean = false,
    val noiseReductionEnabled: Boolean = false,
    val noiseReductionStrength: Int = 50,
    val usbModeEnabled: Boolean = false,
    val usbLatencyMs: Int = 20,
    val usbInterface: String = "Auto",
    val linuxTray: String = LinuxTray.MODE_AUTO,
    // How the window is drawn, GPU or CPU: see RenderApi. Applied at start.
    val renderer: String = RenderApi.AUTO,
    val wfasMode: String = WfasPolicy.MODE_OFF_ON_USB,
    val vizEnabled: Boolean = true,
    val vizGroove: Int = 160,
    /**
     * WFAS protocol generation: "v3" (the default) or "v2" (legacy). Exactly
     * one is active; v2 stays off unless the user turns it on after the
     * warning, and turning it on turns v3 off.
     */
    val wfasProtocol: String = Wfas3Settings.PROTOCOL_V3,
    /** Name this device declares when pairing with v3; empty: the host name. */
    val v3DeviceName: String = "",
    /** v3 server: "pcm" (no compression) or "opus" (constant bitrate). */
    val v3Codec: String = Wfas3Settings.CODEC_PCM,
    val v3OpusKbps: Int = 256,
    /** Opus frame in samples at 48 kHz: 120, 240, 480 or 960 (2.5 to 20 ms). */
    val v3OpusFrameSamples: Int = 480,
    /** Target latency the v3 server proposes, in milliseconds. */
    val v3LatencyMs: Int = 60,
    /** Synchronised playback of every client (bit1): more latency, same timing everywhere. */
    val v3Sync: Boolean = false,
    /** Whether the v3 server takes new sessions; off answers "busy". */
    val v3AcceptNew: Boolean = true,
    /** Ask the user before every pairing request (recommended). */
    val v3PairAsk: Boolean = true,
    /** Last v3 server the client used (pair slot), -1 if none. */
    val v3LastPair: Int = -1
)

/** Modalita' di sicurezza applicabili al server avviato automaticamente. */
object AutoStartSecurity {
    const val INHERIT = "INHERIT"
    const val ON = "ON"
    const val OFF = "OFF"

    val MODES = listOf(INHERIT, "OFF", "ASK", "KEY")
    val ENCRYPTION = listOf(INHERIT, ON, OFF)

    /** Risolve la modalita' effettiva: INHERIT ricade su quella generale. */
    fun resolve(autoStart: String?, general: String?): String =
        if (autoStart.isNullOrBlank() || autoStart.equals(INHERIT, true))
            SecurityMode.fromStringSafe(general).name
        else
            SecurityMode.fromStringSafe(autoStart).name

    /**
     * Risolve la cifratura del server avviato automaticamente.
     *
     * [effectiveMode] e' la modalita' gia' risolta da [resolve]. La cifratura
     * poggia sulla chiave precondivisa: in OFF e in ASK la risposta e' no
     * qualunque cosa dica l'impostazione, altrimenti si prometterebbe una
     * protezione che non puo' esistere.
     */
    fun resolveEncryption(choice: String?, general: Boolean, effectiveMode: String): Boolean {
        if (!SecurityMode.requiresKey(effectiveMode)) return false
        return when {
            choice.isNullOrBlank() || choice.equals(INHERIT, true) -> general
            choice.equals(ON, true)  -> true
            choice.equals(OFF, true) -> false
            else -> general
        }
    }
}

/** Le voci di auto-connessione gia' decodificate. */
fun AppSettings.autoConnectTargets(): List<AutoConnectTarget> =
    AutoConnectTarget.parseList(autoConnectIps)

/** Solo quelle attive e con un indirizzo scritto. */
fun AppSettings.activeAutoConnectTargets(): List<AutoConnectTarget> =
    autoConnectTargets().filter { it.enabled && it.ip.isNotBlank() }

fun AppSettings.withAutoConnectTargets(list: List<AutoConnectTarget>): AppSettings =
    copy(autoConnectIps = AutoConnectTarget.serializeList(list))

fun AppSettings.toSnapcastConfig(): SnapcastServerConfig = SnapcastServerConfig(
    enabled = snapcastEnabled,
    streamPort = snapcastPort.toIntOrNull() ?: SnapcastDefaults.STREAM_PORT,
    controlPort = snapcastControlPort.toIntOrNull() ?: SnapcastDefaults.CONTROL_PORT,
    codec = SnapcastCodecs.normalize(snapcastCodec),
    chunkMs = if (snapcastChunkMs in SnapcastDefaults.CHUNK_CHOICES) snapcastChunkMs else SnapcastDefaults.CHUNK_MS,
    bufferMs = snapcastBufferMs.coerceIn(SnapcastDefaults.MIN_BUFFER_MS, SnapcastDefaults.MAX_BUFFER_MS),
    streamName = snapcastStreamName.ifBlank { SnapcastDefaults.STREAM_NAME },
    randomMac = snapcastRandomMac
)

fun AppSettings.toDlnaConfig(): DlnaServerConfig = DlnaServerConfig(
    enabled = dlnaEnabled,
    port = dlnaPort.toIntOrNull() ?: 8081,
    preference = DlnaFormatPreference.fromId(dlnaFormat),
    selectedUdns = DlnaSelection.udns(dlnaDevices),
    title = "WiFi Audio Streaming"
)

object SettingsRepository {
    private val prefs = Preferences.userRoot().node("com/mavco/wifiaudiostreamer")

    private const val THEME_KEY = "app_theme"
    private const val HIDE_PRIVACY_KEY = "hide_windows_privacy"
    private const val HIDE_ROUTING_KEY = "hide_windows_routing"
    private const val CUSTOM_COLOR_KEY = "custom_theme_color"
    private const val RTP_ENABLED_KEY = "server_rtp_enabled"
    private const val HTTP_ENABLED_KEY = "server_http_enabled"
    private const val HTTP_PORT_KEY = "server_http_port"
    private const val HTTP_SAFARI_MODE_KEY = "server_http_safari_mode"
    private const val SAMPLE_RATE_KEY = "audio_sample_rate"
    private const val BIT_DEPTH_KEY = "audio_bit_depth"
    private const val CHANNELS_KEY = "audio_channels"
    private const val BUFFER_SIZE_KEY = "audio_buffer_size"
    private const val LATENCY_MS_KEY = "audio_latency_ms"
    private const val MAX_PAYLOAD_KEY = "audio_max_payload"
    private const val STREAMING_PORT_KEY = "net_streaming_port"
    private const val MIC_PORT_KEY = "net_mic_port"
    private const val NETWORK_INTERFACE_KEY = "net_interface"
    private const val RTP_PORT_KEY = "server_rtp_port"
    private const val LAUNCH_AT_STARTUP_KEY = "launch_at_startup"
    private const val AUTO_START_SERVER_KEY = "auto_start_server"
    private const val AUTO_START_MULTICAST_KEY = "auto_start_multicast"
    private const val LAST_MULTICAST_MODE_KEY = "last_multicast_mode"
    private const val AUTO_CONNECT_CLIENT_KEY = "auto_connect_client"
    private const val AUTO_CONNECT_IPS_KEY = "auto_connect_ips"
    private const val CONNECTION_SOUND_KEY = "connection_sound_enabled"
    private const val DISCONNECTION_SOUND_KEY = "disconnection_sound_enabled"
    private const val USE_NATIVE_ENGINE_KEY = "use_native_engine"
    private const val MIC_ROUTING_MODE_KEY = "mic_routing_mode"
    private const val START_MINIMIZED_TRAY_KEY = "start_minimized_tray"
    private const val CLOSE_TO_TRAY_KEY       = "close_to_tray"
    private const val HAS_SEEN_WELCOME_KEY     = "has_seen_welcome"
    private const val HAS_SEEN_CLI_WELCOME_KEY = "has_seen_cli_welcome"
    private const val LAST_SEEN_CHANGELOG_KEY  = "last_seen_changelog_version"
    private const val SECURITY_NOTICE_KEY      = "security_notice_accepted_version"
    private const val AUTO_UPDATE_CHECK_KEY    = "auto_update_check"
    private const val SECURITY_MODE_KEY        = "server_security_mode"
    private const val AUTH_KEY_KEY             = "server_auth_key"
    private const val ENCRYPTION_KEY           = "server_encryption_enabled"
    private const val ENC_DEFAULT_MIGRATED_KEY = "encryption_default_on_migrated"
    private const val USB_MODE_KEY             = "net_usb_mode_enabled"
    private const val USB_LATENCY_KEY          = "net_usb_latency_ms"
    private const val USB_IFACE_KEY            = "net_usb_interface"

    fun hasSeenWelcome(): Boolean    = prefs.getBoolean(HAS_SEEN_WELCOME_KEY,     false)
    fun markWelcomeSeen()            { prefs.putBoolean(HAS_SEEN_WELCOME_KEY,     true); runCatching { prefs.flush() } }
    fun hasSeenCliWelcome(): Boolean = prefs.getBoolean(HAS_SEEN_CLI_WELCOME_KEY, false)
    fun markCliWelcomeSeen()         { prefs.putBoolean(HAS_SEEN_CLI_WELCOME_KEY, true); runCatching { prefs.flush() } }
    fun lastSeenChangelog(): String  = prefs.get(LAST_SEEN_CHANGELOG_KEY, "")
    fun setLastSeenChangelog(v: String) { prefs.put(LAST_SEEN_CHANGELOG_KEY, v); runCatching { prefs.flush() } }
    /** The version of the security notice accepted, 0 if none (SecurityNotice). */
    fun securityNoticeVersion(): Int = prefs.getInt(SECURITY_NOTICE_KEY, 0)
    fun setSecurityNoticeVersion(v: Int) { prefs.putInt(SECURITY_NOTICE_KEY, v); runCatching { prefs.flush() } }

    /** A reset (FactoryReset): the welcome screens, the changelog and the security notice show again. */
    fun resetFirstRun() {
        if (defaultsOnly) return
        listOf(HAS_SEEN_WELCOME_KEY, HAS_SEEN_CLI_WELCOME_KEY, LAST_SEEN_CHANGELOG_KEY, SECURITY_NOTICE_KEY)
            .forEach { prefs.remove(it) }
        runCatching { prefs.flush() }
    }
    fun isAutoUpdateCheckEnabled(): Boolean = loadSettings().app.autoUpdateCheckEnabled
    fun setAutoUpdateCheckEnabled(b: Boolean) {
        val s = loadSettings()
        saveSettings(s.copy(app = s.app.copy(autoUpdateCheckEnabled = b)))
    }

    // Multicast encryption: server monotonic session epoch (survives reboot) and
    // the highest epoch a client has accepted per server IP (anti ghost-replay).
    fun nextMcastEpoch(): Long {
        val e = prefs.getLong("mcast_server_epoch", 0L) + 1L
        prefs.putLong("mcast_server_epoch", e); runCatching { prefs.flush() }
        return e
    }
    fun getMcastClientEpoch(ip: String): Long = prefs.getLong("mcast_client_epoch_$ip", 0L)
    fun setMcastClientEpoch(ip: String, e: Long) { prefs.putLong("mcast_client_epoch_$ip", e); runCatching { prefs.flush() } }

    fun isDonationQualified(): Boolean = prefs.getBoolean("donation_qualified", false)
    fun setDonationQualified(b: Boolean) { prefs.putBoolean("donation_qualified", b); runCatching { prefs.flush() } }
    fun donationSnoozeUntil(): Long = prefs.getLong("donation_snooze_until", 0L)
    fun setDonationSnoozeUntil(t: Long) { prefs.putLong("donation_snooze_until", t); runCatching { prefs.flush() } }
    fun donationDismissCount(): Int = prefs.getInt("donation_dismiss_count", 0)
    fun setDonationDismissCount(n: Int) { prefs.putInt("donation_dismiss_count", n); runCatching { prefs.flush() } }
    fun donationBackoffDays(count: Int): Long = when {
        count <= 1 -> 2L
        count == 2 -> 5L
        count == 3 -> 14L
        else -> 30L
    }

    const val VAULT_AUTH_KEY   = "authKey"
    const val VAULT_MANUAL_KEY = "manualAuthKey"
    const val ENV_AUTH_KEY     = "WFAS_AUTH_KEY"

    /**
     * --no-config: this run reads the defaults instead of config.json and
     * never writes it, nor the credential store. Pairings and keys of WFAS v3
     * are not settings and are kept as they are.
     */
    @Volatile var defaultsOnly = false

    /** One reader or writer of the file and of the credential store at a time in this process. */
    private val storageLock = Any()

    private val writer = LatestWriter<AllSettings>("wfas-settings") { settings ->
        write(settings)
        followNetwork(settings.app)
    }

    /**
     * True once the window keeps the settings ([saveSettingsLater]). From then
     * on they come from the window alone: a read of the file by another part
     * of the program does not apply what it finds there.
     */
    @Volatile private var ownedByWindow = false

    /** Save [settings] and apply them, and return when it is done: the command line. */
    fun saveSettings(settings: AllSettings) {
        writer.flush()
        adopt(settings.app)
        write(settings)
        followNetwork(settings.app)
    }

    /**
     * Save for the window, which must not wait: what is only a value in memory
     * is applied before this returns (so "USB only" holds at once), while the
     * file, the credential store and the look at the network adapters follow
     * on a thread of their own. [finishSaving] waits for them.
     */
    fun saveSettingsLater(settings: AllSettings) {
        ownedByWindow = true
        adopt(settings.app)
        writer.submit(settings)
    }

    /** Before the program ends: wait for the saves still on their way. False if they took longer. */
    fun finishSaving(timeoutMs: Long): Boolean = writer.flush(timeoutMs)

    private fun write(settings: AllSettings) {
        // Applied for this run, never written: a run that ignores the
        // file must not overwrite it with defaults either.
        if (defaultsOnly) return
        synchronized(storageLock) {
            // The credential store first, then the file: ConfigManager.save never
            // writes the secrets, so they stay out of it even if the store fails.
            persistSecrets(settings)
            runCatching { ConfigManager.save(settings) }
        }
    }

    /** The values other parts of the program read, set in memory: no file, no process, no adapter. */
    private fun adopt(app: AppSettings) {
        UsbLink.adopt(app.usbModeEnabled, app.usbLatencyMs, app.usbInterface)
        WfasPolicy.configure(app.wfasMode)
        NetAddr.configureFamily(NetAddr.Family.fromKey(app.ipFamily))
        Wfas3Desktop.adopt(app)
    }

    /** What may take time: the USB link and the WFAS v3 engine follow the settings. */
    private fun followNetwork(app: AppSettings) {
        UsbLink.follow()
        Wfas3Desktop.follow(app)
    }

    private fun applyLoaded(app: AppSettings) {
        if (ownedByWindow) return
        adopt(app)
        followNetwork(app)
    }

    fun loadSettings(): AllSettings {
        // A change of the window still on its way is part of the settings.
        writer.flush()
        if (defaultsOnly) return ConfigManager.DEFAULTS.also { applyLoaded(it.app) }
        return synchronized(storageLock) { readSettings() }.also { applyLoaded(it.app) }
    }

    private fun readSettings(): AllSettings {
        val stored = if (ConfigManager.exists()) {
            runCatching { ConfigManager.load() }.getOrDefault(ConfigManager.DEFAULTS)
        } else {
            val migrated = if (hasLegacyPreferences()) loadFromPreferencesLegacy() else ConfigManager.DEFAULTS
            runCatching { ConfigManager.save(migrated) }
            migrated
        }
        return migrateEncryptionDefault(hydrateSecrets(stored))
    }

    /**
     * Encryption is on by default from this release. The config file stores
     * every field, so a value written by an earlier build cannot tell an
     * explicit "off" from an untouched default. Outside Key mode the switch has
     * had no effect so far, so there it was never a choice and it is turned on
     * once. A Key-mode setup keeps exactly what it had.
     */
    private fun migrateEncryptionDefault(settings: AllSettings): AllSettings {
        if (prefs.getBoolean(ENC_DEFAULT_MIGRATED_KEY, false)) return settings
        prefs.putBoolean(ENC_DEFAULT_MIGRATED_KEY, true)
        runCatching { prefs.flush() }
        if (settings.app.encryptionEnabled || SecurityMode.requiresKey(settings.app.securityMode)) return settings
        val updated = settings.copy(app = settings.app.copy(encryptionEnabled = true))
        runCatching { ConfigManager.save(updated) }
        return updated
    }

    private fun persistSecrets(settings: AllSettings) {
        if (!SecretVault.available) return
        if (!settings.app.rememberAuthKey) {
            SecretVault.clear(VAULT_AUTH_KEY)
            SecretVault.clear(VAULT_MANUAL_KEY)
            return
        }
        // La chiave del pairing QR e' di sessione: la genera un invito e muore
        // con il processo che l'ha emesso. Salvarla vorrebbe dire che un
        // dispositivo appaiato una volta resta appaiato per sempre, senza che
        // nessuno lo abbia piu' deciso. Si conserva solo la passphrase scritta
        // a mano, che l'utente ritrova uscendo dal modo QR.
        if (SecurityMode.isQrPairing(settings.app.securityMode, settings.app.qrPairingEnabled)) {
            SecretVault.clear(VAULT_AUTH_KEY)
        } else settings.app.authKey.let {
            if (it.isNotEmpty()) SecretVault.store(VAULT_AUTH_KEY, it) else SecretVault.clear(VAULT_AUTH_KEY)
        }
        settings.app.manualAuthKey.let {
            if (it.isNotEmpty()) SecretVault.store(VAULT_MANUAL_KEY, it) else SecretVault.clear(VAULT_MANUAL_KEY)
        }
    }

    /**
     * Secrets no longer live in the configuration file: they come from the OS
     * vault, or from [ENV_AUTH_KEY] for a server running without a desktop
     * session. A value still present in the file comes from an earlier version
     * and is moved into the vault, after which the file is rewritten without it.
     */
    private fun hydrateSecrets(stored: AllSettings): AllSettings {
        val legacyAuth   = stored.app.authKey.takeIf { it.isNotEmpty() }
        val legacyManual = stored.app.manualAuthKey.takeIf { it.isNotEmpty() }
        val migrating    = legacyAuth != null || legacyManual != null
        // Vedi persistSecrets: in modo QR la chiave attiva non si eredita da
        // niente, nemmeno da una copia lasciata da una versione precedente.
        val ephemeral    = SecurityMode.isQrPairing(stored.app.securityMode, stored.app.qrPairingEnabled)

        // A secret is only removed from its old home once it is provably in the
        // new one: `store` reports whether the vault took it. Without a desktop
        // session there is no vault at all, and there the plaintext has to stay
        // where it is - losing the user's key is worse than leaving a copy in a
        // place we would rather it was not.
        // In modo QR la chiave attiva non viene messa al sicuro: viene buttata,
        // ed e' quello il punto. La passphrase manuale invece si migra come
        // sempre, altrimenti uscire dal modo QR non la ritroverebbe piu'.
        val secured = when {
            !migrating                  -> false
            !stored.app.rememberAuthKey -> true   // asked not to keep it: dropping it is the point
            !SecretVault.available      -> false
            else -> (legacyAuth?.takeUnless { ephemeral }
                        ?.let { SecretVault.store(VAULT_AUTH_KEY, it) } ?: true) &&
                    (legacyManual?.let { SecretVault.store(VAULT_MANUAL_KEY, it) } ?: true)
        }

        val env = System.getenv(ENV_AUTH_KEY)?.takeIf { it.isNotBlank() }
        val vaulted = SecretVault.load(VAULT_AUTH_KEY).orEmpty()
        // Una chiave QR finita nella custodia da una versione precedente va
        // tolta di li', non solo ignorata: e' un segreto che nessuno usa piu'.
        if (ephemeral && vaulted.isNotEmpty() && SecretVault.available) SecretVault.clear(VAULT_AUTH_KEY)
        val auth   = if (ephemeral) "" else env ?: legacyAuth ?: vaulted
        val manual = legacyManual ?: SecretVault.load(VAULT_MANUAL_KEY).orEmpty()

        val hydrated = stored.copy(app = stored.app.copy(authKey = auth, manualAuthKey = manual))

        if (secured) {
            // ConfigManager.save redacts the secret fields, so this is what drops
            // the plaintext from the file.
            runCatching { ConfigManager.save(hydrated) }
        } else if (migrating) {
            System.err.println(
                "Warning: the key could not be moved into the ${SecretVault.label} credential store, " +
                    "so it is still in ${ConfigPaths.configFile().path} in cleartext."
            )
        }

        // Independent of any migration. Builds before the vault kept the key in
        // java.util.prefs, and nothing has ever removed it since: on a machine
        // that migrated long ago there is still a readable copy sitting there.
        if (!stored.app.rememberAuthKey || (SecretVault.available && (secured || !migrating))) {
            clearLegacyPreferenceSecrets()
        }
        return hydrated
    }

    /**
     * Drops the pre-vault copy of the key from java.util.prefs - the registry on
     * Windows, an XML file under the home directory elsewhere. Nothing reads it
     * any more: [loadFromPreferencesLegacy] only runs when no configuration file
     * exists, and by the time this is reached one always does.
     *
     * Best effort by nature: the value is overwritten and flushed before being
     * removed so the backing store is asked to write over it, but neither the
     * registry nor the preferences XML guarantees the old bytes are gone. What is
     * guaranteed is that the key can no longer be read back through the API.
     */
    private fun clearLegacyPreferenceSecrets() {
        runCatching {
            if (prefs.get(AUTH_KEY_KEY, null) == null) return@runCatching
            prefs.put(AUTH_KEY_KEY, "")
            runCatching { prefs.flush() }
            prefs.remove(AUTH_KEY_KEY)
            prefs.flush()
        }
    }

    private fun hasLegacyPreferences(): Boolean = try {
        prefs.get(STREAMING_PORT_KEY, null) != null ||
                prefs.get(THEME_KEY, null) != null ||
                prefs.get(SECURITY_MODE_KEY, null) != null
    } catch (_: Exception) { false }

    private fun loadFromPreferencesLegacy(): AllSettings {
        val themeName = prefs.get(THEME_KEY, Theme.System.name)
        val theme = try { Theme.valueOf(themeName) } catch (e: Exception) { Theme.System }
        val hidePrivacy = prefs.getBoolean(HIDE_PRIVACY_KEY, false)
        val hideRouting = prefs.getBoolean(HIDE_ROUTING_KEY, false)
        val colorString = prefs.get(CUSTOM_COLOR_KEY, null)
        val customColor = colorString?.toLongOrNull()
        val rtpEnabled = prefs.getBoolean(RTP_ENABLED_KEY, false)
        val httpEnabled = prefs.getBoolean(HTTP_ENABLED_KEY, false)
        val httpPort = prefs.get(HTTP_PORT_KEY, "8080")
        val httpSafariMode = prefs.getBoolean(HTTP_SAFARI_MODE_KEY, false)
        val sampleRate = prefs.getFloat(SAMPLE_RATE_KEY, 48000f)
        val bitDepth = prefs.getInt(BIT_DEPTH_KEY, 16).let { if (it == 16) it else 16 }
        val channels = prefs.getInt(CHANNELS_KEY, 2)
        val bufferSize = prefs.getInt(BUFFER_SIZE_KEY, 512)
        val latencyMs = prefs.getInt(LATENCY_MS_KEY, 120)
        val maxPayloadBytes = prefs.getInt(MAX_PAYLOAD_KEY, 1390)
        val audioSettings = AudioSettings_V1(sampleRate, bitDepth, channels, bufferSize, latencyMs, maxPayloadBytes)
        val streamingPort = prefs.get(STREAMING_PORT_KEY, "9090")
        val micPort = prefs.get(MIC_PORT_KEY, "9092")
        val netInterface = prefs.get(NETWORK_INTERFACE_KEY, "Auto")
        val rtpPort = prefs.get(RTP_PORT_KEY, "9094")
        val launchAtStartup = prefs.getBoolean(LAUNCH_AT_STARTUP_KEY, false)
        val autoStartServer = prefs.getBoolean(AUTO_START_SERVER_KEY, false)
        val autoStartMulticast = prefs.getBoolean(AUTO_START_MULTICAST_KEY, true)
        val lastMulticastMode = prefs.getBoolean(LAST_MULTICAST_MODE_KEY, false)
        val autoConnectClientEnabled = prefs.getBoolean(AUTO_CONNECT_CLIENT_KEY, false)
        val ipsString = prefs.get(AUTO_CONNECT_IPS_KEY, "")
        val autoConnectIps = if (ipsString.isNotEmpty()) ipsString.split(",") else emptyList()
        val connectionSoundEnabled = prefs.getBoolean(CONNECTION_SOUND_KEY, true)
        val disconnectionSoundEnabled = prefs.getBoolean(DISCONNECTION_SOUND_KEY, true)
        val useNativeEngine = prefs.getBoolean(USE_NATIVE_ENGINE_KEY, true)
        val micRoutingMode = prefs.get(MIC_ROUTING_MODE_KEY, "OFF")
        val startMinimizedToTray = prefs.getBoolean(START_MINIMIZED_TRAY_KEY, false)
        val closeToTray = prefs.getBoolean(CLOSE_TO_TRAY_KEY, false)
        val autoUpdateCheckEnabled = prefs.getBoolean(AUTO_UPDATE_CHECK_KEY, true)
        val securityMode = prefs.get(SECURITY_MODE_KEY, "OFF")
        val authKey = prefs.get(AUTH_KEY_KEY, "")
        val encryptionEnabled = prefs.getBoolean(ENCRYPTION_KEY, true)
        val usbModeEnabled = prefs.getBoolean(USB_MODE_KEY, false)
        val usbLatencyMs = prefs.getInt(USB_LATENCY_KEY, UsbLink.DEFAULT_USB_LATENCY_MS)
        val usbInterface = prefs.get(USB_IFACE_KEY, "Auto")

        val appSettings = AppSettings(
            theme = theme,
            hideWindowsPrivacyBanner = hidePrivacy,
            hideWindowsRoutingBanner = hideRouting,
            customThemeColor = customColor,
            rtpEnabled = rtpEnabled,
            httpEnabled = httpEnabled,
            httpPort = httpPort,
            httpSafariMode = httpSafariMode,
            networkInterface = netInterface,
            rtpPort = rtpPort,
            launchAtStartup = launchAtStartup,
            autoStartServer = autoStartServer,
            autoStartMulticast = autoStartMulticast,
            lastMulticastMode = lastMulticastMode,
            autoConnectClientEnabled = autoConnectClientEnabled,
            autoConnectIps = autoConnectIps,
            connectionSoundEnabled = connectionSoundEnabled,
            disconnectionSoundEnabled = disconnectionSoundEnabled,
            useNativeEngine = useNativeEngine,
            startMinimizedToTray = startMinimizedToTray,
            closeToTray = closeToTray,
            autoUpdateCheckEnabled = autoUpdateCheckEnabled,
            securityMode = securityMode,
            authKey = authKey,
            encryptionEnabled = encryptionEnabled,
            usbModeEnabled = usbModeEnabled,
            usbLatencyMs = usbLatencyMs,
            usbInterface = usbInterface
        )
        UsbLink.configure(usbModeEnabled, usbLatencyMs, usbInterface)
        return AllSettings(appSettings, audioSettings, streamingPort, micPort, micRoutingMode)
    }
}