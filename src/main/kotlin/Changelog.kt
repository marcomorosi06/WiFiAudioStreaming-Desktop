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

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.outlined.SpeakerGroup
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Https
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.delay
import java.util.Locale

private fun isItalian(): Boolean = Locale.getDefault().language == "it"

data class Bilingual(val en: String, val it: String) {
    fun get(): String = if (isItalian()) it else en
}


data class ChangelogItem(
    val icon: ImageVector,
    val title: Bilingual,
    val body: Bilingual,
    val linkLabel: Bilingual? = null,
    val linkUrl: String? = null
)

private const val ANDROID_RELEASES_URL = "https://github.com/marcomorosi06/WiFiAudioStreaming-Android/releases"

data class ChangelogEntry(
    val version: String,
    val date: Bilingual,
    val headline: Bilingual,
    val items: List<ChangelogItem>,
    /** What stops working as before, old to new: shown closed, opened on request. */
    val breaking: List<Pair<String, String>> = emptyList()
)

/** The command line of 2.0.0, old to new; the same table as "Breaking changes" in CHANGELOG.md. */
private val CLI_2_0_CHANGES: List<Pair<String, String>> = listOf(
    "wfas --server, --cli, --mode server" to "wfas server",
    "wfas --client, --mode client" to "wfas client",
    "wfas --connect <server>" to "wfas client <server>",
    "wfas --gui [--mode server|client]" to "wfas gui [server|client]",
    "wfas --mode discover" to "wfas v2 discover (WFAS v3: wfas find)",
    "wfas --mode rtp, wfas rtp <source>" to "wfas rtp listen [source]",
    "wfas --mode snapcast, wfas snapcast <server>, wfas snap" to "wfas snapcast listen [server]",
    "wfas --viz --monitor, --listen" to "wfas monitor [theme]",
    "wfas with no arguments and no display" to "wfas server (no arguments only prints a hint)",
    "wfas v3 status" to "wfas pairings",
    "wfas v3 pair, invite, find, doctor, name" to "wfas pair, invite, find, doctor, name",
    "wfas v3 remove <n>" to "wfas unpair <n>",
    "wfas v3 reset" to "wfas reset-keys",
    "wfas v3 use v3|v2" to "wfas protocol v3|v2",
    "wfas pair invite, regenerate, connect, inspect, encode, status, off, register, unregister; wfas qr, inspect, encode" to "wfas v2 invite, regenerate, join, inspect, encode, status, off, register, unregister",
    "--protocol" to "wfas v2 reference",
    "--licenses, --license, --credits" to "wfas licenses",
    "--check-update" to "wfas update",
    "--auto-check-update on|off" to "wfas config set app.autoUpdateCheckEnabled on|off",
    "-v" to "-V, --version",
    "--help [topic] (interactive)" to "wfas help [topic|all]; --help after a command",
    "--from-config" to "gone: the saved settings are always used; --no-config ignores them",
    "--legacy-v2" to "--v2",
    "--no-mute-render" to "--hear-local",
    "--wfas-mode always|not-on-usb|off" to "--wifi on|auto|off",
    "--latency of a client and of wfas rtp" to "--buffer",
    "--latency of wfas snapcast; snapcast latency" to "--offset; snapcast offset",
    "--usb-latency" to "--usb-buffer",
    "--ip4, --ip6" to "-4, -6 (or --ipv4, --ipv6)",
    "--no-tray" to "--tray off",
    "--no-native-engine" to "--legacy-engine",
    "--rtp-address, --rtp-codec, --rtp-rate, --rtp-channels, --rtp-payload, --rtp-name, --rtp-port (receiving)" to "inside wfas rtp: --address, --codec, --rate, --channels, --payload, --name, --port",
    "--snap-host, --snap-port, --snap-control-port, --snap-name, --snap-id" to "inside wfas snapcast: --host, --port, --control-port, --name, --id",
    "snapcast group-mute <group> on|off" to "snapcast group-mute <group>, snapcast group-unmute <group>",
    "server --mic --mic-routing <m>" to "wfas server --mic-routing <m>; this computer's microphone only with --mic-input",
    "wfas firewall <ports>, firewall open|enable" to "wfas firewall allow <ports>",
    "a pairing by number: v3 remove 2, --connect 2" to "#2 (a bare number is a name)",
    "aliases: play, join, rm, ls, tui, top, vol, detach, list-devices, fw, ..." to "the command names only",
    "snapcast mixer keys s, n, y, r" to "d (detach), e (rename), o (offset), f (refresh)",
    "l <ms> while listening to Snapcast" to "o <ms>",
    "server keys s (Snapcast clients), i (statistics)" to "l (everyone listening), s (statistics)",
    "n in pair invite --watch" to "p in wfas v2 invite --watch",
    "g in the visualizer" to "w",
    "JSON \"command\" of the v3 commands, \"schema\": 1" to "the new command names, \"schema\": 2",
    "wfas config reset at once" to "asks first, or --yes",
    "wfas control with several instances" to "--pid; wfas control list shows them"
)

private val breakingTitle = Bilingual("Breaking changes: the command line", "Modifiche incompatibili: la riga di comando")
private val breakingIntro = Bilingual(
    "Scripts written for 1.x need these changes: every option now follows its command. A 1.x command line is not run: wfas says what it is now.",
    "Gli script scritti per la 1.x vanno adattati: ogni opzione ora segue il suo comando. Una riga di comando della 1.x non viene eseguita: wfas dice com'\u00e8 ora."
)
private val breakingShow = Bilingual("Show the %d changes", "Mostra le %d modifiche")
private val breakingHide = Bilingual("Hide", "Nascondi")
private val breakingOld = Bilingual("1.x", "1.x")
private val breakingNew = Bilingual("2.0", "2.0")

object Changelog {

    val entries: List<ChangelogEntry> = listOf(
        ChangelogEntry(
            version = "2.0.0",
            breaking = CLI_2_0_CHANGES,
            date = Bilingual("December 2026", "Dicembre 2026"),
            headline = Bilingual(
                "Pair your devices once and they just connect. Plus Snapcast and RTP listening, and a new look.",
                "Abbina i tuoi dispositivi una volta e si connettono da soli. In pi\u00f9 l'ascolto di Snapcast e RTP, e un aspetto nuovo."
            ),
            items = listOf(
                ChangelogItem(
                    icon = Icons.Outlined.QrCode2,
                    title = Bilingual("Pair once, then it just connects", "Abbina una volta, poi si connette da solo"),
                    body = Bilingual(
                        "WFAS v3 is the new way to connect. To add a phone, open Devices and choose Pair a device to this PC: the phone scans the QR, or types the code or the PIN shown here. To listen to another device, paste the code it shows, scan its QR with a webcam, or pick it and type its PIN. After that there is nothing to set up: it connects by itself.",
                        "WFAS v3 \u00e8 il nuovo modo di connettersi. Per aggiungere un telefono apri Dispositivi e scegli Abbina un dispositivo a questo PC: il telefono inquadra il QR, oppure digita il codice o il PIN mostrati qui. Per ascoltare un altro dispositivo incolla il codice che mostra, inquadra il suo QR con la webcam, oppure sceglilo e digita il suo PIN. Da l\u00ec in poi non c'\u00e8 niente da impostare: si connette da solo."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Lock,
                    title = Bilingual("Only your devices can listen", "Ascoltano solo i tuoi dispositivi"),
                    body = Bilingual(
                        "Only the devices you paired can connect, and the audio is always encrypted. Someone just visiting can be paired as a guest: they listen, and are forgotten when they disconnect. The encryption is experimental and must not be trusted: prefer the USB cable or a network you trust (Settings, Security notice).",
                        "Possono connettersi solo i dispositivi che hai abbinato, e l'audio \u00e8 sempre cifrato. Chi \u00e8 solo di passaggio pu\u00f2 essere abbinato come ospite: ascolta, e viene dimenticato quando si disconnette. La crittografia \u00e8 sperimentale e non va considerata affidabile: preferisci il cavo USB o una rete di cui ti fidi (Impostazioni, Avviso di sicurezza)."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.AutoAwesome,
                    title = Bilingual("Pick how it sounds in one click", "Scegli come suona con un clic"),
                    body = Bilingual(
                        "Hi-Fi, Balanced, Low latency or All together, with every room in sync. Each one sets everything for you; the details are still there if you want them.",
                        "Hi-Fi, Bilanciato, Bassa latenza o Tutti insieme, con tutte le stanze in sincronia. Ognuno imposta tutto per te; i dettagli ci sono ancora, se ti servono."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Cast,
                    title = Bilingual("Listen to Snapcast and RTP", "Ascolta Snapcast e RTP"),
                    body = Bilingual(
                        "Listen now plays more than WFAS. Snapcast servers on your network show up in the list, or you add one by address. An RTP stream from VLC, ffmpeg or a hardware sender plays once you paste its SDP.",
                        "Ascolta ora riproduce pi\u00f9 di WFAS. I server Snapcast della tua rete compaiono nell'elenco, oppure ne aggiungi uno con l'indirizzo. Un flusso RTP da VLC, ffmpeg o un trasmettitore hardware parte appena incolli il suo SDP."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Palette,
                    title = Bilingual("A new look", "Un aspetto nuovo"),
                    body = Bilingual(
                        "Send and Listen on a rail on the left, your paired devices on a page of their own, settings in two clear panes and a new headphones icon, whose indigo and light blue are now the colours of the app too. The welcome screen and What's new now use the whole window.",
                        "Invia e Ascolta in una barra a sinistra, i dispositivi abbinati su una pagina tutta loro, le impostazioni in due pannelli chiari e una nuova icona con le cuffie, il cui indaco e azzurro ora sono anche i colori dell'app. Il benvenuto e le Novit\u00e0 ora usano tutta la finestra."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.OpenInBrowser,
                    title = Bilingual("Listen in a browser with a QR code", "Ascolta nel browser con un QR code"),
                    body = Bilingual(
                        "With the HTTP stream on, show its QR code: anyone on the same Wi-Fi scans it with the phone camera and listens in the browser, with no app to install.",
                        "Con lo stream HTTP attivo, mostra il suo QR code: chiunque sia sulla stessa Wi-Fi lo inquadra con la fotocamera del telefono e ascolta nel browser, senza installare nessuna app."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Usb,
                    title = Bilingual("The USB cable works with WFAS v3", "Il cavo USB funziona con WFAS v3"),
                    body = Bilingual(
                        "Plug in the phone and turn on USB tethering: the app finds it and follows the cable by itself.",
                        "Collega il telefono e attiva il tethering USB: l'app lo trova e segue il cavo da sola."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Speaker,
                    title = Bilingual("Choose which output to send", "Scegli quale uscita inviare"),
                    body = Bilingual(
                        "On Windows and Linux, Audio to Send can be one output, such as the headphones. Automatic follows the default output when it changes, also after sleep.",
                        "Su Windows e Linux, Audio da inviare pu\u00f2 essere una sola uscita, per esempio le cuffie. Automatico segue l'uscita predefinita quando cambia, anche dopo la sospensione."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Lock,
                    title = Bilingual("Privacy fix on Linux", "Correzione per la privacy su Linux"),
                    body = Bilingual(
                        "If the output being sent was disconnected, such as Bluetooth headphones, the microphone could be sent in its place. This can no longer happen: update if you use Linux.",
                        "Se l'uscita inviata veniva scollegata, per esempio delle cuffie Bluetooth, al suo posto poteva essere inviato il microfono. Ora non pu\u00f2 pi\u00f9 succedere: aggiorna se usi Linux."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Sync,
                    title = Bilingual("Back by itself after a network drop", "Riparte da solo se cade la rete"),
                    body = Bilingual(
                        "If the Wi-Fi or the hotspot drops, the audio comes back when the network does, with nothing to tap. It waits up to 10 minutes with WFAS v2.",
                        "Se cade il Wi-Fi o l'hotspot, l'audio torna quando torna la rete, senza toccare nulla. Con WFAS v2 aspetta fino a 10 minuti."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.GraphicEq,
                    title = Bilingual("Cleaner sound", "Audio pi\u00f9 pulito"),
                    body = Bilingual(
                        "With WFAS v3, a piece of audio lost on the way is hidden instead of making a click, and the sound keeps its treble when it is converted.",
                        "Con WFAS v3 un pezzo di audio perso per strada viene nascosto invece di fare un clic, e il suono conserva gli alti quando viene convertito."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Router,
                    title = Bilingual("Networks with IPv6 only", "Reti solo IPv6"),
                    body = Bilingual(
                        "The app now works where there is no IPv4: pairing QR codes, RTP and the search for devices use the right address. You can choose the IP version in the network settings.",
                        "L'app ora funziona anche dove non c'\u00e8 IPv4: i QR di abbinamento, RTP e la ricerca dei dispositivi usano l'indirizzo giusto. Puoi scegliere la versione IP nelle impostazioni di rete."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Cast,
                    title = Bilingual("DLNA works with more receivers", "DLNA funziona con pi\u00f9 ricevitori"),
                    body = Bilingual(
                        "Automatic tries another format when a TV or a receiver refuses one, and sends silence during a pause, so the receiver stays connected.",
                        "Automatico prova un altro formato quando una TV o un ricevitore ne rifiuta uno, e durante le pause invia silenzio, cos\u00ec il ricevitore resta collegato."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.GraphicEq,
                    title = Bilingual("Smoother sound on Linux", "Audio pi\u00f9 fluido su Linux"),
                    body = Bilingual(
                        "No more short cuts every couple of seconds while a game is running.",
                        "Niente pi\u00f9 brevi interruzioni ogni paio di secondi mentre gira un gioco."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.History,
                    title = Bilingual("Older devices still work", "I dispositivi vecchi funzionano ancora"),
                    body = Bilingual(
                        "For a device that does not have WFAS v3 yet, turn WFAS v2 back on in Settings.",
                        "Per un dispositivo che non ha ancora WFAS v3, riattiva WFAS v2 nelle impostazioni."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Terminal,
                    title = Bilingual("The wfas command, ready for scripts", "Il comando wfas, pronto per gli script"),
                    body = Bilingual(
                        "Pair and connect from the terminal too. For scripts, 'wfas help automation' explains everything.",
                        "Abbina e connettiti anche dal terminale. Per gli script, 'wfas help automation' spiega tutto."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.PhoneAndroid,
                    title = Bilingual("Update the Android app too", "Aggiorna anche l'app Android"),
                    body = Bilingual(
                        "WFAS v3 needs version 2.0 on both sides. Update the Android app as well.",
                        "WFAS v3 richiede la versione 2.0 su entrambi i lati. Aggiorna anche l'app Android."
                    ),
                    linkLabel = Bilingual("Open on GitHub", "Apri su GitHub"),
                    linkUrl = ANDROID_RELEASES_URL
                )
            )
        ),
        ChangelogEntry(
            version = "1.2",
            date = Bilingual("August 2026", "Agosto 2026"),
            headline = Bilingual(
                "Two new protocols — DLNA and Snapcast — pairing by QR code, streaming over USB, and a rebuilt interface.",
                "Due nuovi protocolli — DLNA e Snapcast — accoppiamento con QR code, streaming via USB e un'interfaccia ricostruita."
            ),
            items = listOf(
                ChangelogItem(
                    icon = Icons.Outlined.Cast,
                    title = Bilingual("Play on your DLNA devices", "Riproduci sui tuoi dispositivi DLNA"),
                    body = Bilingual(
                        "Send the audio straight to the Smart TVs, AV receivers and network speakers you already own. They need nothing installed: pick a renderer and it starts playing.",
                        "Manda l'audio direttamente alle Smart TV, ai sintoamplificatori e ai diffusori di rete che possiedi già. Su di loro non serve installare nulla: scegli un renderer e parte."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.SpeakerGroup,
                    title = Bilingual("Snapcast multiroom", "Multiroom con Snapcast"),
                    body = Bilingual(
                        "Turn this computer into a Snapcast server: every snapclient on the network — Raspberry Pi, ESP32, Home Assistant, the mobile apps — joins in and plays in sync, room after room.",
                        "Trasforma questo computer in un server Snapcast: ogni snapclient sulla rete — Raspberry Pi, ESP32, Home Assistant, le app mobili — si unisce e riproduce in sincrono, stanza dopo stanza."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.QrCode2,
                    title = Bilingual("Pair with a QR code", "Accoppiamento con QR code"),
                    body = Bilingual(
                        "Address, port and a freshly generated key handed over in one shot. The key is never typed and never travels on the wire — scan the code and you are connected, encrypted.",
                        "Indirizzo, porta e una chiave appena generata consegnati in un colpo solo. La chiave non si digita mai e non viaggia mai sulla rete — inquadri il codice e sei connesso, cifrato."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Usb,
                    title = Bilingual("Stream over USB", "Streaming via USB"),
                    body = Bilingual(
                        "Plug the phone in and the audio takes the cable instead of the air: lower latency, no Wi-Fi congestion, and it keeps working where the network does not.",
                        "Collega il telefono e l'audio prende il cavo invece dell'aria: meno latenza, nessuna congestione Wi-Fi e continua a funzionare dove la rete non arriva."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Palette,
                    title = Bilingual("A rebuilt interface", "Interfaccia ricostruita"),
                    body = Bilingual(
                        "The whole window has been redrawn around what you actually do: start a stream, see who is listening, change protocol. The discovery list is clearer and no longer shows stale servers.",
                        "L'intera finestra è stata ridisegnata attorno a ciò che fai davvero: avviare uno stream, vedere chi ascolta, cambiare protocollo. La lista di discovery è più chiara e non mostra più server ormai spariti."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Router,
                    title = Bilingual("IPv6 and mixed networks", "IPv6 e reti miste"),
                    body = Bilingual(
                        "Discovery and streaming now behave on IPv6 and on networks with several interfaces, picking the one that actually reaches the other device.",
                        "Discovery e streaming ora si comportano bene su IPv6 e su reti con più interfacce, scegliendo quella che raggiunge davvero l'altro dispositivo."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Sync,
                    title = Bilingual("Older clients spotted sooner", "Client vecchi riconosciuti prima"),
                    body = Bilingual(
                        "When a device is running an older version, you are told before the connection fails rather than after, and exactly which side to update.",
                        "Quando un dispositivo usa una versione più vecchia, te lo dice prima che la connessione fallisca invece che dopo, e ti indica esattamente quale lato aggiornare."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.PhoneAndroid,
                    title = Bilingual("Update the Android app too", "Aggiorna anche l'app Android"),
                    body = Bilingual(
                        "WiFi Audio Streaming for Android has been updated as well. Update it too so both ends stay compatible.",
                        "Anche WiFi Audio Streaming per Android è stata aggiornata. Aggiornala anche tu, così i due lati restano compatibili."
                    ),
                    linkLabel = Bilingual("Open on GitHub", "Apri su GitHub"),
                    linkUrl = ANDROID_RELEASES_URL
                )
            )
        ),
        ChangelogEntry(
            version = "1.1",
            date = Bilingual("June 2026", "Giugno 2026"),
            headline = Bilingual(
                "Terminal control, a live visualizer, broader OS support — and connection security with end-to-end encryption.",
                "Controllo da terminale, visualizzatore live, supporto più ampio ai sistemi operativi — e sicurezza delle connessioni con cifratura end-to-end."
            ),
            items = listOf(
                ChangelogItem(
                    icon = Icons.Outlined.Lock,
                    title = Bilingual("Protect your server", "Proteggi il tuo server"),
                    body = Bilingual(
                        "Right in the server panel, choose who can connect: approve every device by hand, or require a shared key. Mutual verification keeps out unknown clients and rogue servers alike.",
                        "Direttamente nel pannello server, scegli chi può connettersi: approva ogni dispositivo a mano, oppure richiedi una chiave condivisa. La verifica reciproca tiene fuori sia i client sconosciuti sia i server malevoli."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.VpnKey,
                    title = Bilingual("Connect with a key", "Connessione con chiave"),
                    body = Bilingual(
                        "When a server is locked, just type its key when prompted — nothing to set up in advance, and you're told right away if the key is wrong.",
                        "Quando un server è protetto, basta digitare la sua chiave quando richiesto — niente da configurare prima, e ti viene detto subito se la chiave è sbagliata."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Https,
                    title = Bilingual("End-to-end encryption", "Cifratura end-to-end"),
                    body = Bilingual(
                        "Your audio travels encrypted from end to end, so only your paired devices can decode the stream — no one else on the network can listen in.",
                        "Il tuo audio viaggia cifrato da un capo all'altro: solo i tuoi dispositivi accoppiati possono decodificare lo stream — nessun altro sulla rete può ascoltare."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Terminal,
                    title = Bilingual("Command-line control", "Controllo da terminale"),
                    body = Bilingual(
                        "Run the whole app from your terminal with the wfas command — start a server, connect, find devices and change the volume, all fully scriptable.",
                        "Usa tutta l'app dal terminale con il comando wfas — avvia un server, connettiti, trova dispositivi e cambia il volume, tutto completamente automatizzabile."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.GraphicEq,
                    title = Bilingual("Live terminal visualizer", "Visualizzatore live nel terminale"),
                    body = Bilingual(
                        "A real-time audio spectrum and a debug overlay right inside your terminal, with color themes to choose from.",
                        "Uno spettro audio in tempo reale e un overlay di debug direttamente nel terminale, con temi di colore tra cui scegliere."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Computer,
                    title = Bilingual("Better Linux & Windows support", "Miglior supporto Linux e Windows"),
                    body = Bilingual(
                        "Works on more Linux distributions with no extra setup, and on Windows it now picks the right audio device even when several have similar names.",
                        "Funziona su più distribuzioni Linux senza configurazioni extra e, su Windows, ora sceglie il dispositivo audio giusto anche quando ce ne sono diversi con nomi simili."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.Sync,
                    title = Bilingual("Smarter compatibility", "Compatibilità più intelligente"),
                    body = Bilingual(
                        "The app checks that your desktop and phone speak the same version, and tells you exactly which one to update if they don't match.",
                        "L'app verifica che desktop e telefono parlino la stessa versione e ti dice esattamente quale aggiornare se non combaciano."
                    )
                ),
                ChangelogItem(
                    icon = Icons.Outlined.PhoneAndroid,
                    title = Bilingual("Update the Android app too", "Aggiorna anche l'app Android"),
                    body = Bilingual(
                        "WiFi Audio Streaming for Android has been updated as well. Update it too so both ends stay compatible.",
                        "Anche WiFi Audio Streaming per Android è stata aggiornata. Aggiornala anche tu, così i due lati restano compatibili."
                    ),
                    linkLabel = Bilingual("Open on GitHub", "Apri su GitHub"),
                    linkUrl = ANDROID_RELEASES_URL
                )
            )
        )
    )

    val latest: ChangelogEntry get() = entries.first()
}

private val whatsNewTitle = Bilingual("What's new", "Novit\u00e0")
private val versionHistoryTitle = Bilingual("Version history", "Cronologia versioni")
private val continueLabel = Bilingual("Continue", "Continua")
private val closeLabel = Bilingual("Close", "Chiudi")
private val versionLabel = Bilingual("Version %s", "Versione %s")
private val latestLabel = Bilingual("Latest", "Ultima")
private val backToLatestLabel = Bilingual("Back to the latest version", "Torna all'ultima versione")
private val qrLabel = Bilingual("QR code", "QR code")
private val enterHint = Bilingual("or press Enter", "oppure premi Invio")

/**
 * What changed, laid out for a computer window: the versions on the left as
 * a list, the chosen one on the right with its changes two by two. A narrow
 * window gets one column and the versions in a dialog. Enter continues.
 */
@Composable
fun ChangelogScreen(
    visible: Boolean,
    standalone: Boolean,
    onContinue: () -> Unit
) {
    var shown by remember { mutableStateOf(Changelog.latest) }
    var showHistory by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) {
            shown = Changelog.latest
            delay(60)
            runCatching { focus.requestFocus() }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(320)),
        exit = fadeOut(animationSpec = tween(220))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // Preview: the screen takes Enter before any focused child,
                // so a focused version row cannot swallow it.
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                        onContinue(); true
                    } else false
                }
                .focusRequester(focus)
                .focusable()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(Modifier.widthIn(max = 1180.dp).fillMaxSize()) {
                if (maxWidth >= 860.dp) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ScrollPane(Modifier.width(300.dp).fillMaxHeight()) {
                            Overline(versionHistoryTitle.get())
                            Changelog.entries.forEach { entry ->
                                val isLatest = entry == Changelog.latest
                                ListRow(
                                    title = versionLabel.get().format(entry.version),
                                    detail = entry.date.get(),
                                    selected = entry == shown,
                                    onClick = { shown = entry },
                                    leading = {
                                        Box(
                                            Modifier.size(36.dp).clip(CircleShape).background(
                                                if (isLatest) MaterialTheme.colorScheme.primaryContainer else tileColor()
                                            ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                if (isLatest) Icons.Outlined.NewReleases else Icons.Outlined.History,
                                                contentDescription = null,
                                                tint = if (isLatest) MaterialTheme.colorScheme.onPrimaryContainer
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                        ChangelogDetail(
                            entry = shown,
                            wide = true,
                            onLatest = { shown = Changelog.latest },
                            onHistory = null,
                            onContinue = onContinue,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                } else {
                    ChangelogDetail(
                        entry = shown,
                        wide = false,
                        onLatest = { shown = Changelog.latest },
                        onHistory = { showHistory = true },
                        onContinue = onContinue,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    if (showHistory) {
        VersionHistoryDialog(
            onDismiss = { showHistory = false },
            onSelect = {
                shown = it
                showHistory = false
            }
        )
    }
}

/** One version: its number and date, its headline, its changes, and the way on. */
@Composable
private fun ChangelogDetail(
    entry: ChangelogEntry,
    wide: Boolean,
    onLatest: () -> Unit,
    onHistory: (() -> Unit)?,
    onContinue: () -> Unit,
    modifier: Modifier
) {
    val scroll = rememberScrollState()
    LaunchedEffect(entry) { scroll.scrollTo(0) }
    Surface(modifier, shape = RoundedCornerShape(24.dp), color = paneColor()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(scroll).padding(if (wide) 32.dp else 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Overline(whatsNewTitle.get(), color = MaterialTheme.colorScheme.primary, modifier = Modifier.offset(x = (-4).dp, y = (-10).dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    versionLabel.get().format(entry.version),
                                    style = if (wide) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (entry == Changelog.latest) {
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        latestLabel.get(),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Hint(entry.date.get())
                        }
                        if (onHistory != null) {
                            IconButton(onClick = onHistory) {
                                Icon(Icons.Outlined.History, contentDescription = versionHistoryTitle.get())
                            }
                        }
                    }
                    Text(
                        entry.headline.get(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (entry != Changelog.latest) {
                        TextButton(onClick = onLatest, contentPadding = PaddingValues(horizontal = 0.dp)) {
                            Text(backToLatestLabel.get())
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = if (maxWidth >= 640.dp) 2 else 1
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            entry.items.chunked(columns).forEach { row ->
                                Row(
                                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    row.forEach { item ->
                                        ChangelogItemCard(item, Modifier.weight(1f).fillMaxHeight())
                                    }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                    if (entry.breaking.isNotEmpty()) BreakingChangesCard(entry)
                }
                VerticalScrollbar(
                    rememberScrollbarAdapter(scroll),
                    Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 18.dp)
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (wide) 32.dp else 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                Hint(enterHint.get())
                Spacer(Modifier.width(14.dp))
                Button(onClick = onContinue, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)) {
                    Text(continueLabel.get())
                }
            }
        }
    }
}

/**
 * What stops working as before, as a table old to new. Closed by default: it
 * matters to whoever has scripts, and only to them.
 */
@Composable
private fun BreakingChangesCard(entry: ChangelogEntry) {
    val cs = MaterialTheme.colorScheme
    var open by remember(entry) { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth(), corner = 20.dp) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(cs.errorContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Terminal, contentDescription = null, tint = cs.onErrorContainer, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    breakingTitle.get(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(breakingIntro.get(), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            TextButton(onClick = { open = !open }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Icon(
                    if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (open) breakingHide.get() else breakingShow.get().format(entry.breaking.size))
            }
            if (open) {
                Row(Modifier.fillMaxWidth()) {
                    Text(breakingOld.get(), style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    Text(breakingNew.get(), style = MaterialTheme.typography.labelLarge, color = cs.primary, modifier = Modifier.weight(1f))
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                entry.breaking.forEach { (old, new) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(old, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        Text(new, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** One change: its icon, title and text, and a link with its QR code if it has one. */
@Composable
private fun ChangelogItemCard(item: ChangelogItem, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var showQr by remember { mutableStateOf(false) }
    Panel(modifier, corner = 20.dp) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(cs.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(item.icon, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    item.title.get(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(item.body.get(), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            if (item.linkUrl != null && item.linkLabel != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { runCatching { openUrl(item.linkUrl) } }) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(item.linkLabel.get())
                    }
                    TextButton(onClick = { showQr = true }) {
                        Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(qrLabel.get())
                    }
                }
            }
        }
    }
    if (showQr && item.linkUrl != null) {
        LinkQrDialog(
            links = listOf(QrLink(item.linkLabel?.get() ?: item.linkUrl, item.linkUrl)),
            onDismiss = { showQr = false }
        )
    }
}

@Composable
private fun VersionHistoryDialog(
    onDismiss: () -> Unit,
    onSelect: (ChangelogEntry) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.NewReleases, contentDescription = null) },
        title = { Text(versionHistoryTitle.get()) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Changelog.entries) { entry ->
                    Surface(
                        onClick = { onSelect(entry) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "v${entry.version}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = entry.date.get(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(closeLabel.get()) }
        }
    )
}
