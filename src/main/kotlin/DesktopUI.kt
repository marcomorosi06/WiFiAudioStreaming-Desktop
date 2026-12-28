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

import androidx.compose.animation.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.TooltipPlacement
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.awt.Desktop
import java.net.URI
import javax.sound.sampled.Mixer
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.useResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

fun applySecurityUiMode(settings: AppSettings, uiMode: String): AppSettings {
    val wasQr = SecurityMode.isQrPairing(settings.securityMode, settings.qrPairingEnabled)
    val next = WfasAuth.nextSecurityState(
        storedMode = settings.securityMode,
        authKey = settings.authKey,
        manualAuthKey = settings.manualAuthKey,
        qrPairingEnabled = settings.qrPairingEnabled,
        uiMode = uiMode
    )
    // Entrare nel modo QR significa cominciare una sessione di pairing nuova:
    // la chiave la conia [QrPairingState] e resta solo in memoria. Uscirne la
    // butta - non c'e' nessun posto da cui potrebbe tornare.
    val nowQr = SecurityMode.isQrPairing(next.storedMode, next.qrPairingEnabled)
    val key = when {
        nowQr && !wasQr -> QrPairingState.newSessionKey()
        nowQr           -> next.authKey
        else            -> next.authKey.also { QrPairingState.clearSessionKey() }
    }
    return settings.copy(
        securityMode = next.storedMode,
        authKey = key,
        manualAuthKey = next.manualAuthKey,
        qrPairingEnabled = next.qrPairingEnabled
    )
}

fun openUrl(url: String) {
    val os = System.getProperty("os.name").lowercase()
    try {
        if (os.contains("linux")) {
            ProcessBuilder("xdg-open", url).start()
        } else if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(URI(url))
        }
    } catch (e: Exception) {
        println("Could not open link: ${e.message}")
    }
}

// =================================================================
// ==                  SCHERMATA PRINCIPALE                       ==
// =================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppContent(
    appSettings: AppSettings,
    audioSettings: AudioSettings_V1,
    isServer: Boolean,
    isStreaming: Boolean,
    connectionStatus: String,
    discoveredDevices: Map<String, ServerInfo>,
    isMulticastMode: Boolean,
    sendMicrophone: Boolean,
    outputDevices: List<Mixer.Info>,
    selectedOutputDevice: Mixer.Info?,
    inputDevices: List<Mixer.Info>,
    selectedInputDevice: Mixer.Info?,
    selectedClientMic: Mixer.Info?,
    selectedServerMicOutput: Mixer.Info?,
    streamingPort: String,
    localIp: String,
    httpUrl: String?,
    serverVolume: Float,
    onServerVolumeChange: (Float) -> Unit,
    isWindowsOS: Boolean,
    onDismissPrivacyBanner: (Boolean) -> Unit,
    onDismissRoutingBanner: (Boolean) -> Unit,
    virtualDriverStatus: VirtualDriverStatus,
    onConnectManual: (String) -> Unit,
    onModeChange: (Boolean) -> Unit,
    onStartStreaming: () -> Unit,
    onStopStreaming: () -> Unit,
    onConnectToServer: (ServerInfo) -> Unit,
    onRefreshDevices: () -> Unit,
    onMulticastModeChange: (Boolean) -> Unit,
    onSendMicrophoneChange: (Boolean) -> Unit,
    onSelectedOutputDeviceChange: (Mixer.Info) -> Unit,
    onSelectedInputDeviceChange: (Mixer.Info) -> Unit,
    onSelectedClientMicChange: (Mixer.Info) -> Unit,
    onSelectedServerMicOutputChange: (Mixer.Info) -> Unit,
    onAppSettingsChange: (AppSettings) -> Unit,
    onOpenSettings: () -> Unit,
    isMicMuted: Boolean = false,
    onMicMuteToggle: () -> Unit = {},
    micRoutingMode: MicRoutingMode = MicRoutingMode.OFF,
    onMicRoutingModeChange: (MicRoutingMode) -> Unit = {},
    selectedMicMixInput: Mixer.Info? = null,
    onMicMixInputSelected: (Mixer.Info) -> Unit = {},
    // ── Ricezione RTP / SDP ───────────────────────────────────
    rtpDraft: RtpSource = RtpSource(),
    onRtpDraftChange: (RtpSource) -> Unit = {},
    rtpSaved: List<RtpSource> = emptyList(),
    onRtpSave: (RtpSource) -> Unit = {},
    onRtpForget: (RtpSource) -> Unit = {},
    rtpStatus: RtpStatus = RtpStatus(),
    onRtpListen: (RtpSource) -> Unit = {},
    onRtpStop: () -> Unit = {},
    // ── Client Snapcast ────────────────────────────────────────────────
    snapcastDiscovered: List<SnapcastServerRef> = emptyList(),
    snapcastSaved: List<SnapcastServerRef> = emptyList(),
    snapcastHost: String = "",
    onSnapcastHostChange: (String) -> Unit = {},
    snapcastStreamPort: Int = SnapcastDefaults.STREAM_PORT,
    onSnapcastStreamPortChange: (Int) -> Unit = {},
    snapcastControlPort: Int = SnapcastDefaults.CONTROL_PORT,
    onSnapcastControlPortChange: (Int) -> Unit = {},
    onSnapcastSave: (SnapcastServerRef) -> Unit = {},
    onSnapcastForget: (SnapcastServerRef) -> Unit = {},
    onSnapcastConnect: (SnapcastServerRef) -> Unit = {},
    onSnapcastStop: () -> Unit = {},
    snapStream: SnapStreamStatus = SnapStreamStatus(),
    snapControl: SnapControlStatus = SnapControlStatus(),
    snapSelfClientId: String = "",
    onSnapSetVolume: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    onSnapSetName: (String, String) -> Unit = { _, _ -> },
    onSnapSetLatency: (String, Int) -> Unit = { _, _ -> },
    onSnapGroupMute: (String, Boolean) -> Unit = { _, _ -> },
    onSnapGroupStream: (String, String) -> Unit = { _, _ -> },
    onSnapGroupName: (String, String) -> Unit = { _, _ -> },
    onSnapMoveClient: (String, String) -> Unit = { _, _ -> },
    onSnapSplitClient: (String) -> Unit = {},
    snapSplitSupported: Boolean = true,
    onSnapRefresh: () -> Unit = {},
    // -- WFAS v3 ----------------------------------------------------------
    onConnectV3: (wfas3.Wfas3PairInfo) -> Unit = {},
    onDisconnectV3: () -> Unit = {},
    // v3: a typed address is tried against the paired servers first, then v2 after asking.
    onConnectManualV3: (String) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val usbLink by UsbLink.states.collectAsState()
    val v3 = Wfas3Settings.isV3(appSettings)
    val scrollScope = rememberCoroutineScope()
    // Mentre si riceve RTP la schermata diventa quella di sessione, come per
    // una connessione WFAS: spettro in alto e configurazione via.
    val rtpLive = rtpStatus.active && !isServer
    val snapLive = snapStream.active && !isServer
    val externalLive = rtpLive || snapLive
    val focusRequester = remember { FocusRequester() }

    // The window's rail (Main) carries the logo, the pages and Settings: no top bar here.
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        // WFAS v3: its questions are drawn over the whole window by Wfas3Host (Main).
        // --- INIZIO DIALOG LINUX ---
        val clipboardManager = LocalClipboardManager.current
        if (isServer && !appSettings.useNativeEngine && virtualDriverStatus is VirtualDriverStatus.LinuxActionRequired) {
            var showLinuxDialog by remember { mutableStateOf(true) }
            if (showLinuxDialog) {
                AlertDialog(
                    onDismissRequest = { showLinuxDialog = false },
                    title = { Text("Missing Audio Dependencies") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(virtualDriverStatus.message)
                            OutlinedTextField(
                                value = virtualDriverStatus.commands,
                                onValueChange = {},
                                readOnly = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            clipboardManager.setText(AnnotatedString(virtualDriverStatus.commands))
                            showLinuxDialog = false
                        }) {
                            Text("Copy & Close")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showLinuxDialog = false }) { Text("Ignore") }
                    }
                )
            }
        }
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            val twoPane = maxWidth >= 1040.dp
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .onFocusChanged { /* keep focus awareness */ }
                    .onKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                        scrollScope.launch {
                            when {
                                keyEvent.key == Key.DirectionDown -> listState.scrollBy(80f)
                                keyEvent.key == Key.DirectionUp   -> listState.scrollBy(-80f)
                                keyEvent.key == Key.PageDown      -> listState.scrollBy(400f)
                                keyEvent.key == Key.PageUp        -> listState.scrollBy(-400f)
                            }
                        }
                        when (keyEvent.key) {
                            Key.DirectionDown, Key.DirectionUp, Key.PageDown, Key.PageUp -> true
                            else -> false
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures { focusRequester.requestFocus() } },
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // --- Virtual Driver Warning Banner ---
                // Only shown in server mode (ffmpeg) when the required virtual audio driver is missing.
                if (isServer && !appSettings.useNativeEngine) {
                    val driverStatus = virtualDriverStatus
                    if (driverStatus is VirtualDriverStatus.Missing) {
                        item {
                            VirtualDriverBanner(status = driverStatus)
                        }
                    }
                }

                // --- BANNER WINDOWS (Instradamento e Privacy) ---
                if (isWindowsOS && isServer && !isStreaming && !appSettings.useNativeEngine) {
                    if (!appSettings.hideWindowsRoutingBanner) {
                        item { WindowsRoutingBanner(onDismiss = onDismissRoutingBanner) }
                    }
                    if (!appSettings.hideWindowsPrivacyBanner) {
                        item { WindowsPrivacyBanner(onDismiss = onDismissPrivacyBanner) }
                    }
                }

                if (snapLive) {
                    item {
                        SnapcastSessionPanel(
                            stream = snapStream,
                            control = snapControl,
                            selfClientId = snapSelfClientId,
                            onStop = onSnapcastStop,
                            onSetVolume = onSnapSetVolume,
                            onSetName = onSnapSetName,
                            onSetLatency = onSnapSetLatency,
                            onGroupMute = onSnapGroupMute,
                            onGroupStream = onSnapGroupStream,
                            onGroupName = onSnapGroupName,
                            onMoveClient = onSnapMoveClient,
                            onSplitClient = onSnapSplitClient,
                            splitSupported = snapSplitSupported,
                            onRefresh = onSnapRefresh
                        )
                    }
                }

                if (rtpLive) {
                    item {
                        RtpSessionPanel(
                            status = rtpStatus,
                            outputName = selectedOutputDevice?.name,
                            onStop = onRtpStop
                        )
                    }
                }

                if (!externalLive) item {
                    val serverReady = !(isServer && !appSettings.useNativeEngine && virtualDriverStatus is VirtualDriverStatus.Missing)
                    val startAllowed = WfasPolicy.canStartServerWith(
                        appSettings.wfasMode,
                        UsbLink.cableOnly(),
                        usbLink.isReady,
                        appSettings.rtpEnabled,
                        appSettings.httpEnabled,
                        appSettings.dlnaEnabled
                    )
                    SessionHeaderBar(
                        isServer = isServer,
                        isStreaming = isStreaming,
                        isServerReady = serverReady,
                        canStartServer = startAllowed,
                        connectionStatus = connectionStatus,
                        localIp = localIp,
                        streamingPort = streamingPort,
                        v3 = Wfas3Settings.isV3(appSettings),
                        serverVolume = serverVolume,
                        onServerVolumeChange = onServerVolumeChange,
                        showMicMute = (!isServer && sendMicrophone) || (isServer && micRoutingMode == MicRoutingMode.MIX_INTO_STREAM),
                        isMicMuted = isMicMuted,
                        onMicMuteToggle = onMicMuteToggle,
                        onStart = onStartStreaming,
                        onStop = onStopStreaming
                    )
                }

                // With v3 on, the bar stays for one job: a v2 invite link opened from
                // outside still gets its confirmation (and then the v2 notice), never
                // a v2 invite of this server.
                if (!externalLive) item {
                    QrPairingBar(
                        appSettings = if (v3) appSettings.copy(qrPairingEnabled = false) else appSettings,
                        isServer = isServer,
                        isStreaming = isStreaming,
                        isMulticastMode = isMulticastMode,
                        localIp = localIp,
                        streamingPort = streamingPort,
                        onAppSettingsChange = onAppSettingsChange,
                        onPairingReady = { payload ->
                            val target = NetAddr.normalize(payload.ip)
                            val known = discoveredDevices.values.firstOrNull {
                                NetAddr.normalize(it.ip) == target
                            }
                            onConnectToServer(
                                ServerInfo(
                                    ip = target,
                                    isMulticast = payload.isMulticast,
                                    port = payload.port,
                                    capabilities = known?.capabilities,
                                    serverAudioSettings = known?.serverAudioSettings
                                )
                            )
                        },
                        showScanButton = false
                    )
                }

                if (isStreaming || externalLive) {
                    item {
                        SpectrumPanel(
                            enabled = appSettings.vizEnabled,
                            onEnabledChange = { onAppSettingsChange(appSettings.copy(vizEnabled = it)) },
                            groove = appSettings.vizGroove / 100f,
                            onGrooveChange = {
                                onAppSettingsChange(appSettings.copy(vizGroove = (it * 100f).toInt().coerceIn(0, 160)))
                            }
                        )
                    }
                }

                if (isStreaming && !isServer) {
                    item {
                        ClientSessionPanel(
                            audioSettings = audioSettings,
                            selectedOutputDevice = selectedOutputDevice,
                            sendMicrophone = sendMicrophone,
                            selectedClientMic = selectedClientMic
                        )
                    }
                }

                if (isStreaming && isServer) {
                    item {
                        val liveLeft: @Composable ColumnScope.() -> Unit = {
                            if (isServer && v3) {
                                Wfas3ServerCard(
                                    app = appSettings,
                                    audio = audioSettings,
                                    isMulticast = isMulticastMode,
                                    onChange = onAppSettingsChange,
                                    live = true
                                )
                            }
                            if (isServer && !v3) {
                                ConnectPanel(
                                    localIp = localIp,
                                    streamingPort = streamingPort,
                                    appSettings = appSettings,
                                    audioSettings = audioSettings,
                                    isMulticastMode = isMulticastMode
                                )
                            }
                        }
                        val liveRight: @Composable ColumnScope.() -> Unit = {
                            if (isServer && httpUrl != null) {
                                HttpUrlBanner(url = httpUrl)
                            }
                            if (isServer && appSettings.snapcastEnabled) {
                                SnapcastServerBanner()
                            }
                            if (isServer && appSettings.rtpEnabled) {
                                RtpSdpBanner(
                                    localIp = localIp,
                                    isMulticast = isMulticastMode,
                                    port = appSettings.rtpPort,
                                    sampleRate = audioSettings.sampleRate.toInt(),
                                    channels = audioSettings.channels
                                )
                            }
                            if (isServer && appSettings.dlnaEnabled) {
                                DlnaStatusCard(
                                    localIp = localIp,
                                    port = appSettings.dlnaPort.toIntOrNull() ?: 8081,
                                    formatPreference = DlnaFormatPreference.fromId(appSettings.dlnaFormat),
                                    hasSelection = appSettings.dlnaDevices.isNotEmpty()
                                )
                            }
                        }
                        if (twoPane) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    content = liveLeft
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    content = liveRight
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                liveLeft()
                                liveRight()
                            }
                        }
                    }
                }

                if (!isStreaming && !externalLive) {
                    val startAllowed = WfasPolicy.canStartServerWith(
                        appSettings.wfasMode,
                        UsbLink.cableOnly(),
                        usbLink.isReady,
                        appSettings.rtpEnabled,
                        appSettings.httpEnabled,
                        appSettings.dlnaEnabled
                    )
                    if (isServer && !startAllowed) {
                        item {
                            WfasNoProtocolBanner(
                                onActivateWfas = {
                                    onAppSettingsChange(appSettings.copy(wfasMode = WfasPolicy.MODE_OFF_ON_USB))
                                }
                            )
                        }
                    }
                    item {
                        val leftPane: @Composable ColumnScope.() -> Unit = {
                            if (isServer) {
                                ServerCaptureCard(
                                    captureDevice = appSettings.captureDevice,
                                    captureDeviceName = appSettings.captureDeviceName,
                                    useNativeEngine = appSettings.useNativeEngine,
                                    micOutput = selectedServerMicOutput.takeIf { micRoutingMode == MicRoutingMode.VIRTUAL_MIC },
                                    onChange = { id, name ->
                                        onAppSettingsChange(appSettings.copy(captureDevice = id, captureDeviceName = name))
                                    }
                                )
                                ServerLinkCard(
                                    usbModeEnabled = appSettings.usbModeEnabled,
                                    onUsbModeChange = { onAppSettingsChange(appSettings.copy(usbModeEnabled = it)) },
                                    useNativeEngine = appSettings.useNativeEngine,
                                    virtualDriverStatus = virtualDriverStatus,
                                    isMulticast = isMulticastMode,
                                    onMulticastChanged = onMulticastModeChange,
                                    rtpEnabled = appSettings.rtpEnabled,
                                    httpEnabled = appSettings.httpEnabled,
                                    dlnaEnabled = appSettings.dlnaEnabled,
                                    snapcastEnabled = appSettings.snapcastEnabled,
                                    v3 = v3
                                )
                                ServerMicCard(
                                    outputDevices = outputDevices,
                                    selectedServerMicOutput = selectedServerMicOutput,
                                    onServerMicOutputSelected = onSelectedServerMicOutputChange,
                                    micRoutingMode = micRoutingMode,
                                    onMicRoutingModeChange = onMicRoutingModeChange,
                                    micRoutingDisabled = appSettings.rtpEnabled,
                                    virtualMicDisabled = isMulticastMode,
                                    inputDevices = inputDevices,
                                    selectedMicMixInput = selectedMicMixInput,
                                    onMicMixInputSelected = onMicMixInputSelected
                                )
                            } else {
                                ClientConfigCard(
                                    outputDevices = outputDevices,
                                    selectedOutputDevice = selectedOutputDevice,
                                    onOutputDeviceSelected = onSelectedOutputDeviceChange,
                                    sendMicrophone = sendMicrophone,
                                    onSendMicrophoneChanged = onSendMicrophoneChange,
                                    inputDevices = inputDevices,
                                    selectedClientMic = selectedClientMic,
                                    onClientMicSelected = onSelectedClientMicChange,
                                    usbModeEnabled = appSettings.usbModeEnabled,
                                    onUsbModeChange = { onAppSettingsChange(appSettings.copy(usbModeEnabled = it)) },
                                    showUsb = !v3
                                )
                            }
                        }

                        val rightPane: @Composable ColumnScope.() -> Unit = {
                            if (isServer && v3) {
                                Wfas3ServerCard(
                                    app = appSettings,
                                    audio = audioSettings,
                                    isMulticast = isMulticastMode,
                                    onChange = onAppSettingsChange,
                                    onMulticastChange = onMulticastModeChange
                                )
                            } else if (isServer) {
                                ServerSecurityCard(
                                    securityMode = SecurityMode.uiMode(
                                        appSettings.securityMode,
                                        appSettings.qrPairingEnabled
                                    ),
                                    authKey = appSettings.authKey,
                                    onSecurityModeChange = {
                                        onAppSettingsChange(applySecurityUiMode(appSettings, it))
                                    },
                                    onAuthKeyChange = {
                                        onAppSettingsChange(
                                            appSettings.copy(authKey = it, manualAuthKey = it)
                                        )
                                    },
                                    encryptionEnabled = appSettings.encryptionEnabled,
                                    onEncryptionChange = { onAppSettingsChange(appSettings.copy(encryptionEnabled = it)) },
                                    isMulticast = isMulticastMode || appSettings.rtpEnabled ||
                                            appSettings.httpEnabled || appSettings.dlnaEnabled ||
                                            appSettings.snapcastEnabled,
                                    rememberAuthKey = appSettings.rememberAuthKey,
                                    onRememberAuthKeyChange = {
                                        onAppSettingsChange(appSettings.copy(rememberAuthKey = it))
                                    }
                                )
                                ConnectPanel(
                                    localIp = localIp,
                                    streamingPort = streamingPort,
                                    appSettings = appSettings,
                                    audioSettings = audioSettings,
                                    isMulticastMode = isMulticastMode
                                )
                            } else {
                                val outputReady = selectedOutputDevice != null && (!sendMicrophone || selectedClientMic != null)
                                val starToggle: (String) -> Unit = { ip ->
                                    val newList = appSettings.autoConnectIps.toMutableList()
                                    if (newList.contains(ip)) newList.remove(ip) else newList.add(ip)
                                    onAppSettingsChange(appSettings.copy(autoConnectIps = newList))
                                }
                                if (v3) {
                                    // The paired servers first: one click and it plays.
                                    Wfas3ServersSection(
                                        app = appSettings,
                                        enabled = outputReady,
                                        onConnect = onConnectV3,
                                        onDisconnect = onDisconnectV3
                                    )
                                    // Everything below is another way in, and each
                                    // says which protocol it uses, so that nobody
                                    // coming from v2 takes it for the list above.
                                    Overline(Strings.get("home_other_ways"))
                                    Disclosure(
                                        key = "desk.address",
                                        icon = Icons.Outlined.Dns,
                                        title = Strings.get("home_addr_title"),
                                        detail = Strings.get("home_addr_desc")
                                    ) {
                                        Hint(Strings.get("home_addr_note"))
                                        ManualAddressRow(enabled = selectedOutputDevice != null, showQr = false, onConnect = onConnectManualV3)
                                    }
                                    Disclosure(
                                        key = "desk.usb",
                                        icon = Icons.Filled.Usb,
                                        title = Strings.get("usb_section_title"),
                                        detail = Strings.get("usb_v3_detail"),
                                        badge = if (appSettings.usbModeEnabled) Strings.get("usb_v3_on") else null
                                    ) {
                                        UsbLinkPanel(
                                            isServer = false,
                                            enabled = appSettings.usbModeEnabled,
                                            onEnabledChange = { onAppSettingsChange(appSettings.copy(usbModeEnabled = it)) },
                                            v3 = true
                                        )
                                    }
                                    Disclosure(
                                        key = "desk.legacy",
                                        icon = Icons.Outlined.History,
                                        title = Strings.get("home_legacy_title"),
                                        detail = Strings.get("home_legacy_desc"),
                                        badge = if (discoveredDevices.isNotEmpty()) Strings.get("home_legacy_found", discoveredDevices.size) else null
                                    ) {
                                        Hint(Strings.get("home_legacy_note"))
                                        DeviceDiscoveryList(
                                            devices = discoveredDevices,
                                            onConnect = onConnectToServer,
                                            onRefresh = onRefreshDevices,
                                            enabled = outputReady,
                                            autoConnectIps = appSettings.autoConnectIps,
                                            onToggleAutoConnectIp = starToggle,
                                            legacy = true,
                                            bare = true
                                        )
                                    }
                                    // Snapcast is a family of its own, never folded with v2.
                                    if (snapcastDiscovered.isNotEmpty()) {
                                        KitCard(modifier = Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = 12.dp)) {
                                                SnapcastDiscoverySection(
                                                    servers = snapcastDiscovered,
                                                    onConnect = onSnapcastConnect,
                                                    enabled = outputReady
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    KitCard(modifier = Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            CardTitle(Icons.Outlined.Dns, Strings.get("manual_title_v2"), Strings.get("manual_desc_v2"), Hue.Secondary)
                                            ManualAddressRow(enabled = selectedOutputDevice != null, showQr = true, onConnect = onConnectManual)
                                        }
                                    }
                                    DeviceDiscoveryList(
                                        devices = discoveredDevices,
                                        onConnect = onConnectToServer,
                                        onRefresh = onRefreshDevices,
                                        enabled = outputReady,
                                        autoConnectIps = appSettings.autoConnectIps,
                                        onToggleAutoConnectIp = starToggle,
                                        snapcastServers = snapcastDiscovered,
                                        onConnectSnapcast = onSnapcastConnect,
                                        legacy = false
                                    )
                                }
                                SnapcastConnectCard(
                                    host = snapcastHost,
                                    onHostChange = onSnapcastHostChange,
                                    streamPort = snapcastStreamPort,
                                    onStreamPortChange = onSnapcastStreamPortChange,
                                    controlPort = snapcastControlPort,
                                    onControlPortChange = onSnapcastControlPortChange,
                                    saved = snapcastSaved,
                                    onSave = onSnapcastSave,
                                    onForget = onSnapcastForget,
                                    onConnect = onSnapcastConnect,
                                    busy = snapStream.active,
                                    outputReady = selectedOutputDevice != null
                                )
                                RtpReceiveCard(
                                    draft = rtpDraft,
                                    onDraftChange = onRtpDraftChange,
                                    saved = rtpSaved,
                                    onSave = onRtpSave,
                                    onForget = onRtpForget,
                                    status = rtpStatus,
                                    onListen = onRtpListen,
                                    onStop = onRtpStop,
                                    outputReady = selectedOutputDevice != null
                                )
                            }
                        }

                        if (twoPane) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    content = leftPane
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    content = rightPane
                                )
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                leftPane()
                                rightPane()
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The address field of the client. [showQr] adds the v2 invite scanner;
 * v3 codes are scanned from the v3 pairing panel. Enter connects too.
 */
@Composable
private fun ManualAddressRow(enabled: Boolean, showQr: Boolean, onConnect: (String) -> Unit) {
    var manualIp by remember { mutableStateOf("") }
    val go = { if (enabled && manualIp.isNotBlank()) onConnect(manualIp) }
    Row(
        modifier = Modifier.widthIn(max = 700.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = manualIp,
            onValueChange = { manualIp = it },
            label = { Text(Strings.get("manual_ip_label")) },
            placeholder = { Text("192.168.1.10  /  [fd00::1]", fontFamily = FontFamily.Monospace) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.weight(1f).onKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) { go(); true } else false
            },
            singleLine = true
        )
        BigButton(
            text = stringResource("connect"),
            icon = Icons.Outlined.Podcasts,
            onClick = go,
            enabled = manualIp.isNotBlank() && enabled,
            modifier = Modifier.heightIn(min = 56.dp)
        )
        if (showQr) QrScanButton()
    }
}

// =================================================================
// ==          VIRTUAL DRIVER WARNING BANNER                      ==
// =================================================================

/**
 * A prominent warning card shown when the required virtual audio driver
 * (VB-Cable on Windows, BlackHole on macOS) is not installed.
 * Provides a direct download button so the user never has to guess why
 * streaming doesn't work.
 */
@Composable
fun VirtualDriverBanner(status: VirtualDriverStatus.Missing) {
    val errorColor = MaterialTheme.colorScheme.errorContainer
    val onErrorColor = MaterialTheme.colorScheme.onErrorContainer

    KitCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = errorColor)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Warning",
                tint = onErrorColor,
                modifier = Modifier.size(32.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${status.driverName} not installed",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = onErrorColor
                )
                Text(
                    text = "This app needs a virtual audio cable to capture system audio. " +
                            "Without it, the server cannot stream anything. Install Blackhole 2inch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = onErrorColor
                )
            }
            Button(
                onClick = {
                    openUrl(status.downloadUrl)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Download")
            }
        }
    }
}

// =================================================================
// ==               SCHERMATA IMPOSTAZIONI                        ==
// =================================================================

/** Where the Android app can be downloaded: the website first, GitHub second. */
private const val ANDROID_SITE_URL = "https://www.marcomorosi.eu/wifi-audio-streaming/download/"
private const val ANDROID_GITHUB_URL = "https://github.com/marcomorosi06/WiFiAudioStreaming-Android/releases"

/**
 * The first screen of the app, laid out for a computer window: the app and
 * the way in on the left, the optional set-up on the right. A narrow or
 * short window gets one column. Enter starts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(
    visible: Boolean,
    autoUpdateEnabled: Boolean = true,
    onAutoUpdateChange: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    var cliInstallResult by remember { mutableStateOf<CliPathInstaller.InstallResult?>(null) }
    var cliInstalling by remember { mutableStateOf(false) }
    var showPrivacyDetail by remember { mutableStateOf(false) }
    var showAndroidQr by remember { mutableStateOf(false) }
    val welcomeScope = rememberCoroutineScope()

    // Enter starts: the screen takes the keyboard while it is shown.
    val focus = remember { FocusRequester() }
    LaunchedEffect(visible) {
        if (visible) { delay(60); runCatching { focus.requestFocus() } }
    }

    // install() can block on the macOS password dialog: never on the UI thread.
    fun installCli() {
        welcomeScope.launch(Dispatchers.IO) {
            cliInstalling = true
            try {
                cliInstallResult = CliPathInstaller.install()
                    .takeUnless { it is CliPathInstaller.InstallResult.Cancelled }
            } finally {
                cliInstalling = false
            }
        }
    }

    val setup: @Composable ColumnScope.() -> Unit = {
        PaneTitle(stringResource("welcome_setup_title"), stringResource("welcome_setup_hint"))
        Spacer(Modifier.height(6.dp))

        WelcomeSection(
            icon = Icons.Outlined.PhoneAndroid,
            title = stringResource("welcome_android_title"),
            body = stringResource("welcome_android_body"),
            below = {
                TextButton(onClick = { showAndroidQr = true }) {
                    Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource("welcome_qr_btn"))
                }
            }
        ) {
            Button(onClick = { openUrl(ANDROID_SITE_URL) }) {
                Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource("welcome_website_btn"))
            }
            OutlinedButton(onClick = { openUrl(ANDROID_GITHUB_URL) }) {
                Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource("welcome_android_btn"))
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 6.dp))

        WelcomeSection(
            icon = Icons.Outlined.Terminal,
            title = stringResource("welcome_cli_title"),
            body = stringResource("welcome_cli_body")
        ) {
            when (cliInstallResult) {
                is CliPathInstaller.InstallResult.Success -> {
                    FilledTonalButton(
                        onClick = {},
                        enabled = false,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource("cli_install_success_title"))
                    }
                }
                is CliPathInstaller.InstallResult.Failure -> {
                    OutlinedButton(
                        enabled = !cliInstalling,
                        onClick = { installCli() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        if (cliInstalling) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource("cli_install_failure_title"))
                    }
                }
                // A cancelled password dialog is mapped back to null above,
                // so it is never stored; listed to keep the when exhaustive.
                is CliPathInstaller.InstallResult.Cancelled, null -> {
                    FilledTonalButton(enabled = !cliInstalling, onClick = { installCli() }) {
                        if (cliInstalling) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource("welcome_cli_btn"))
                    }
                }
            }
            TextButton(onClick = { openUrl(CliHelpModel.AUTOMATION_GUIDE_URL) }) {
                Text(stringResource("welcome_cli_guide"))
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 6.dp))

        WelcomeSection(
            icon = if (autoUpdateEnabled) Icons.Outlined.CloudSync else Icons.Outlined.CloudOff,
            title = stringResource("welcome_privacy_title"),
            body = stringResource("welcome_privacy_desc"),
            trailing = { Switch(checked = autoUpdateEnabled, onCheckedChange = onAutoUpdateChange) },
            below = {
                Text(
                    text = stringResource(if (autoUpdateEnabled) "welcome_privacy_on" else "welcome_privacy_off"),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (autoUpdateEnabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                AnimatedVisibility(visible = showPrivacyDetail) {
                    Text(
                        text = stringResource("welcome_privacy_detail"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                TextButton(onClick = { showPrivacyDetail = !showPrivacyDetail }) {
                    Text(stringResource(if (showPrivacyDetail) "less_details" else "more_details"))
                }
            }
        )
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
                // The key handler sits before the focus target, so it sees
                // the keys of the screen and of anything focused inside it.
                .onKeyEvent {
                    if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                        onDismiss(); true
                    } else false
                }
                .focusRequester(focus)
                .focusable()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(Modifier.widthIn(max = 1180.dp).fillMaxSize()) {
                // Two panes only when the left one fits without scrolling.
                // Read here: inside Row the receiver of maxWidth is not implicit.
                val introWidth = (maxWidth * 0.36f).coerceIn(340.dp, 420.dp)
                if (maxWidth >= 860.dp && maxHeight >= 540.dp) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        WelcomeIntro(Modifier.width(introWidth).fillMaxHeight(), compact = false, onStart = onDismiss)
                        ScrollPane(Modifier.weight(1f).fillMaxHeight(), content = setup)
                    }
                } else {
                    ScrollPane(Modifier.fillMaxSize()) {
                        WelcomeIntro(Modifier.fillMaxWidth(), compact = true, onStart = onDismiss)
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        setup()
                    }
                }
            }
        }
    }

    if (showAndroidQr) {
        LinkQrDialog(
            links = listOf(
                QrLink(stringResource("link_qr_website"), ANDROID_SITE_URL),
                QrLink(stringResource("link_qr_github"), ANDROID_GITHUB_URL)
            ),
            onDismiss = { showAndroidQr = false }
        )
    }
}

/** The left pane: the app's icon, its name, a line of thanks, and the way in. */
@Composable
private fun WelcomeIntro(modifier: Modifier, compact: Boolean, onStart: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val body: @Composable ColumnScope.() -> Unit = {
        val mark = LocalAppMark.current
        MorphingBlob(Blob(12, 0.035f), mark.shape, Modifier.size(if (compact) 64.dp else 88.dp)) {
            Icon(
                painter = painterResource("icon-nobg.png"),
                contentDescription = "WiFi Audio Streaming",
                tint = mark.ink,
                modifier = Modifier.size(if (compact) 46.dp else 64.dp)
            )
        }
        Spacer(Modifier.height(if (compact) 16.dp else 28.dp))
        Text(
            stringResource("welcome_title"),
            style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        Text(stringResource("welcome_thanks"), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        if (compact) Spacer(Modifier.height(20.dp)) else Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onStart, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)) {
                Text(stringResource("welcome_get_started"))
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(14.dp))
            Hint(stringResource("welcome_start_hint"))
        }
    }
    if (compact) {
        // Inside the single scrolling column: no pane of its own.
        Column(modifier.padding(4.dp), content = body)
    } else {
        Surface(modifier, shape = RoundedCornerShape(24.dp), color = paneColor()) {
            Column(Modifier.fillMaxSize().padding(32.dp), content = body)
        }
    }
}

/**
 * One part of the optional set-up: an icon, a title with something on its
 * right ([trailing]), a line of text, the buttons side by side, and what goes
 * under them ([below]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeSection(
    icon: ImageVector,
    title: String,
    body: String,
    trailing: @Composable RowScope.() -> Unit = {},
    below: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                trailing()
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) { actions() }
            Column { below() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    visible: Boolean,
    appSettings: AppSettings,
    audioSettings: AudioSettings_V1,
    streamingPort: String,
    micPort: String,
    onAppSettingsChange: (AppSettings) -> Unit,
    onAudioSettingsChange: (AudioSettings_V1) -> Unit,
    onStreamingPortChange: (String) -> Unit,
    onMicPortChange: (String) -> Unit,
    onCustomColorChange: (Long?) -> Unit,
    onClose: () -> Unit,
    onShowWelcome: () -> Unit = {},
    onShowSecurityNotice: () -> Unit = {},
    onFactoryReset: () -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    checkingForUpdate: Boolean = false
) {
    var linuxAutostartInfo by remember { mutableStateOf<String?>(null) }
    var showResetConfirmDialog by remember { mutableStateOf(false) }
    var cliInstallResult by remember { mutableStateOf<CliPathInstaller.InstallResult?>(null) }
    var cliIsInstalled by remember { mutableStateOf(false) }
    var cliInstalling by remember { mutableStateOf(false) }
    var fwPorts by remember(streamingPort, micPort, appSettings.snapcastEnabled, appSettings.wfasProtocol) {
        mutableStateOf(
            // WFAS v3 needs only its own port and the group port; v2 its three.
            ((if (Wfas3Settings.isV3(appSettings)) listOf(wfas3.W3.UDP_PORT.toString(), wfas3.W3.GROUP_PORT.toString())
              else listOf(streamingPort, "9091", micPort)) +
                if (appSettings.snapcastEnabled) listOf("5353") else emptyList())
                .filter { it.isNotBlank() }.joinToString(", ")
        )
    }
    val fwTcpPorts = listOfNotNull(
        appSettings.httpPort.toIntOrNull().takeIf { appSettings.httpEnabled },
        appSettings.dlnaPort.toIntOrNull().takeIf { appSettings.dlnaEnabled },
        appSettings.snapcastPort.toIntOrNull().takeIf { appSettings.snapcastEnabled },
        appSettings.snapcastControlPort.toIntOrNull().takeIf { appSettings.snapcastEnabled }
    )
    var fwBusy by remember { mutableStateOf(false) }
    var fwActive by remember { mutableStateOf(false) }
    var fwResult by remember { mutableStateOf<FirewallHelper.Result?>(null) }
    var linuxFirewall by remember { mutableStateOf(FirewallHelper.LinuxFirewall.NONE) }
    // Each of these starts a program of the system (powershell, netsh,
    // systemctl): never on the thread of the window.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            launch { if (CliPathInstaller.isInstalled()) cliIsInstalled = true }
            launch { if (FirewallHelper.rulesActive()) fwActive = true }
            launch { linuxFirewall = FirewallHelper.detectLinuxFirewall() }
        }
    }
    val clipboard = LocalClipboardManager.current
    var showLicensesDialog by remember { mutableStateOf(false) }
    // Settings > About > Open-source licences: every file of the folder
    // licenses/ inside the jar, in the order of its files.txt. Nothing is
    // fetched: the texts ship with the app.
    var openLicence by remember { mutableStateOf<String?>(null) }
    val licenceFiles = remember { LicenceTexts.files() }
    val settingsScope = rememberCoroutineScope()

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false; openLicence = null },
            icon = { Icon(Icons.Outlined.Gavel, contentDescription = null) },
            title = { Text(openLicence ?: stringResource("licenses_dialog_title")) },
            text = {
                val shown = openLicence
                if (shown == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource("licenses_dialog_hint"), style = MaterialTheme.typography.bodySmall)
                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp)) {
                            items(licenceFiles) { f ->
                                Column(
                                    modifier = Modifier.fillMaxWidth().clickable { openLicence = f }
                                        .padding(vertical = 6.dp, horizontal = 4.dp)
                                ) {
                                    Text(f.substringAfterLast('/'), style = MaterialTheme.typography.bodyMedium)
                                    val folder = f.substringBeforeLast('/', "")
                                    if (folder.isNotEmpty()) {
                                        Text(folder, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = LicenceTexts.text(shown) ?: stringResource("licenses_text_missing"),
                        onValueChange = {},
                        readOnly = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false; openLicence = null }) { Text(stringResource("close")) }
            },
            dismissButton = {
                if (openLicence != null) {
                    TextButton(onClick = { openLicence = null }) { Text(stringResource("licenses_all")) }
                }
            }
        )
    }

    if (showResetConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showResetConfirmDialog = false },
            icon = { Icon(Icons.Outlined.Restore, contentDescription = null) },
            title = { Text(stringResource("reset_all_settings_confirm_title")) },
            text = { Text(stringResource("reset_all_settings_confirm_body")) },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmDialog = false
                        onAppSettingsChange(AppSettings())
                        onAudioSettingsChange(AudioSettings_V1(48000f, 16, 2, 512))
                        onStreamingPortChange("9090")
                        onMicPortChange("9092")
                        onCustomColorChange(null)
                        // Pairings, keys and the first-run screens too (FactoryReset).
                        onFactoryReset()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(stringResource("reset")) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirmDialog = false }) { Text(stringResource("close")) }
            }
        )
    }

    if (linuxAutostartInfo != null) {
        AlertDialog(
            onDismissRequest = { linuxAutostartInfo = null },
            icon = { Icon(Icons.Default.Info, contentDescription = null) },
            title = { Text(stringResource("linux_autostart_title")) },
            text = {
                OutlinedTextField(
                    value = linuxAutostartInfo!!,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 300.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = { linuxAutostartInfo = null }) { Text(stringResource("ok")) }
            }
        )
    }

    val shownCliResult = cliInstallResult
    // A cancelled password dialog needs no feedback, so it never opens this dialog.
    if (shownCliResult != null && shownCliResult !is CliPathInstaller.InstallResult.Cancelled) {
        val failure = shownCliResult as? CliPathInstaller.InstallResult.Failure
        AlertDialog(
            onDismissRequest = { cliInstallResult = null },
            icon = {
                Icon(
                    if (failure != null) Icons.Default.Error else Icons.Default.CheckCircle,
                    contentDescription = null
                )
            },
            title = {
                Text(
                    if (failure != null) stringResource("cli_install_failure_title")
                    else stringResource("cli_install_success_title")
                )
            },
            text = {
                Text(failure?.reason ?: stringResource("cli_install_success_body"))
            },
            confirmButton = {
                TextButton(onClick = { cliInstallResult = null }) { Text(stringResource("ok")) }
            }
        )
    }

    if (fwResult != null) {
        val result = fwResult!!
        AlertDialog(
            onDismissRequest = { fwResult = null },
            icon = {
                Icon(
                    if (result is FirewallHelper.Result.Success) Icons.Default.CheckCircle else Icons.Default.Error,
                    contentDescription = null
                )
            },
            title = {
                Text(
                    when (result) {
                        is FirewallHelper.Result.Success      -> stringResource("fw_result_success_title")
                        is FirewallHelper.Result.Denied       -> stringResource("fw_result_denied_title")
                        is FirewallHelper.Result.NotSupported -> stringResource("fw_result_failure_title")
                        is FirewallHelper.Result.Failure      -> stringResource("fw_result_failure_title")
                    }
                )
            },
            text = {
                Text(
                    when (result) {
                        is FirewallHelper.Result.Success      -> stringResource("fw_result_success_body")
                        is FirewallHelper.Result.Denied       -> stringResource("fw_result_denied_body")
                        is FirewallHelper.Result.NotSupported -> stringResource("fw_result_unsupported_body")
                        is FirewallHelper.Result.Failure      -> result.reason
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = { fwResult = null }) { Text(stringResource("ok")) }
            }
        )
    }

    var showEasterEgg by remember { mutableStateOf(false) }
    var selectedSettingsTab by remember { mutableStateOf(0) }
    val isLinux = remember { System.getProperty("os.name").lowercase().contains("linux") }

    if (showEasterEgg) {
        AlertDialog(
            onDismissRequest = { showEasterEgg = false },
            confirmButton = {
                TextButton(onClick = { showEasterEgg = false }) {
                    Text(stringResource("close"))
                }
            },
            text = {
                Image(
                    painter = painterResource(if (isLinux) "derFWithTux.png" else "derF.jpeg"),
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)
                )
            }
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { it }) + fadeOut()
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource("settings"),
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                showEasterEgg = true
                            }
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource("close"))
                        }
                    }
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                val categories = listOf(
                    "appearance" to Icons.Outlined.Palette,
                    "audio_quality" to Icons.Outlined.Tune,
                    "network" to Icons.Outlined.SettingsEthernet,
                    "w3_protocol_section" to Icons.Outlined.VerifiedUser,
                    "startup_window" to Icons.Outlined.PowerSettingsNew,
                    "sounds_group" to Icons.Outlined.VolumeUp,
                    "system_group" to Icons.Outlined.Terminal,
                    "info_group" to Icons.Outlined.Info
                )
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val compactRail = maxWidth < 860.dp
                    // Two panes, as in WiFi Screen Streaming: the sections, then the chosen one.
                    Row(
                        modifier = Modifier.fillMaxSize().padding(end = 12.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .width(if (compactRail) 68.dp else 248.dp)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(24.dp))
                                .background(paneColor())
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = if (compactRail) 8.dp else 10.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            categories.forEachIndexed { index, (key, icon) ->
                                SettingsNavItem(
                                    label = stringResource(key),
                                    icon = icon,
                                    selected = selectedSettingsTab == index,
                                    compact = compactRail,
                                    onClick = { selectedSettingsTab = index }
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(24.dp))
                                .background(paneColor())
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    horizontal = if (compactRail) 18.dp else 32.dp,
                                    vertical = 26.dp
                                )
                        ) {
                            Text(
                                stringResource(categories[selectedSettingsTab].first),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(bottom = 22.dp)
                            )
                            Column(
                                modifier = Modifier.widthIn(max = 780.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                when (selectedSettingsTab) {
                                    0 -> {
                                        ThemeSelector(
                                            currentTheme = appSettings.theme,
                                            onThemeChange = { onAppSettingsChange(appSettings.copy(theme = it)) }
                                        )

                                        SwitchSetting(
                                            title = Strings.get("settings_material_hues_title"),
                                            description = Strings.get("settings_material_hues_desc"),
                                            icon = Icons.Outlined.Palette,
                                            checked = appSettings.materialHues,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(materialHues = it)) }
                                        )

                                        // Black and white: goes over the theme colour and the Material colours.
                                        SwitchSetting(
                                            title = Strings.get("settings_monochrome_title"),
                                            description = Strings.get("settings_monochrome_desc"),
                                            icon = Icons.Outlined.Contrast,
                                            checked = appSettings.monochrome,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(monochrome = it)) }
                                        )

                                        // GPU or CPU drawing (RenderApi): read at start only.
                                        SwitchSetting(
                                            title = Strings.get("settings_gpu_title"),
                                            description = Strings.get("settings_gpu_desc") +
                                                    if (RenderApi.needsRestart(appSettings.renderer))
                                                        "\n" + Strings.get("settings_gpu_restart")
                                                    else "",
                                            icon = Icons.Outlined.Speed,
                                            checked = RenderApi.usesGpu(appSettings.renderer),
                                            onCheckedChange = { on ->
                                                onAppSettingsChange(appSettings.copy(renderer = RenderApi.modeFor(on)))
                                            }
                                        )

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                AdvancedColorPicker(
                                                    initialColor = appSettings.customThemeColor,
                                                    onColorChange = { colorLong -> onCustomColorChange(colorLong) }
                                                )
                                            }

                                            // 2. I controlli aggiuntivi sulla destra
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Button(
                                                    onClick = {
                                                        val extractedColor = ThemeEngine.pickImageAndExtractColor()
                                                        if (extractedColor != null) onCustomColorChange(extractedColor)
                                                    }
                                                ) {
                                                    Icon(Icons.Outlined.Image, contentDescription = null)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Extract from Image")
                                                }

                                                OutlinedButton(
                                                    onClick = { onCustomColorChange(null) },
                                                    enabled = appSettings.customThemeColor != null
                                                ) {
                                                    Icon(Icons.Outlined.Restore, contentDescription = null)
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Reset to Default")
                                                }

                                                if (appSettings.customThemeColor != null) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        Text("Current Seed: ", style = MaterialTheme.typography.bodyMedium)
                                                        Box(
                                                            modifier = Modifier
                                                                .size(32.dp)
                                                                .clip(CircleShape)
                                                                .background(Color(appSettings.customThemeColor!!.toULong()))
                                                                .border(1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                    }
                                    1 -> {
                                        AudioSettingsContent(settings = audioSettings, onSettingsChange = onAudioSettingsChange, v3 = Wfas3Settings.isV3(appSettings))

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                                        SwitchSetting(
                                            title = stringResource("native_engine_title"),
                                            description = stringResource("native_engine_desc"),
                                            icon = Icons.Outlined.Memory,
                                            checked = appSettings.useNativeEngine,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(useNativeEngine = it)) }
                                        )

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                        SwitchSetting(
                                            title = stringResource("mute_render_title"),
                                            description = stringResource("mute_render_desc"),
                                            icon = Icons.Outlined.VolumeOff,
                                            checked = appSettings.muteRender,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(muteRender = it)) }
                                        )

                                    }
                                    2 -> {
                                        NetworkSettingsContent(
                                            port = streamingPort,
                                            onPortChange = onStreamingPortChange,
                                            micPort = micPort,
                                            onMicPortChange = onMicPortChange,
                                            appSettings = appSettings,
                                            audioSettings = audioSettings,
                                            onAppSettingsChange = onAppSettingsChange,
                                            onAudioSettingsChange = onAudioSettingsChange
                                        )

                                    }
                                    3 -> {
                                        Wfas3ProtocolSettings(app = appSettings, onChange = onAppSettingsChange)
                                    }
                                    4 -> {
                                        SwitchSetting(
                                            title = stringResource("launch_at_startup"),
                                            description = stringResource("launch_at_startup_desc"),
                                            icon = Icons.Outlined.PowerSettingsNew,
                                            checked = appSettings.launchAtStartup,
                                            onCheckedChange = { isEnabled ->
                                                onAppSettingsChange(appSettings.copy(launchAtStartup = isEnabled))
                                                AutostartManager.toggleLater(isEnabled) { result ->
                                                    if (result != null && System.getProperty("os.name").lowercase().contains("linux")) {
                                                        linuxAutostartInfo = result
                                                    }
                                                }
                                            }
                                        )

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                        SwitchSetting(
                                            title = stringResource("start_minimized_tray"),
                                            description = stringResource("start_minimized_tray_desc"),
                                            icon = Icons.Outlined.VisibilityOff,
                                            checked = appSettings.startMinimizedToTray,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(startMinimizedToTray = it)) }
                                        )

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                        SwitchSetting(
                                            title = stringResource("close_to_tray"),
                                            description = stringResource("close_to_tray_desc"),
                                            icon = Icons.Outlined.ExitToApp,
                                            checked = appSettings.closeToTray,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(closeToTray = it)) }
                                        )

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                        // NUOVO: Switch Auto-start Server
                                        SwitchSetting(
                                            title = stringResource("auto_start_server"),
                                            description = stringResource("auto_start_server_desc"),
                                            icon = Icons.Outlined.PlayCircleOutline,
                                            checked = appSettings.autoStartServer,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(autoStartServer = it)) }
                                        )

                                        // Selettore modalità (appare solo se auto-start è attivo)
                                        AnimatedVisibility(visible = appSettings.autoStartServer) {
                                            Column(modifier = Modifier.padding(start = 48.dp, top = 8.dp)) {
                                                Text(stringResource("auto_start_mode"), style = MaterialTheme.typography.labelLarge)
                                                Spacer(Modifier.height(8.dp))
                                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                                    SegmentedButton(
                                                        selected = appSettings.autoStartMulticast,
                                                        onClick = { onAppSettingsChange(appSettings.copy(autoStartMulticast = true)) },
                                                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                                                    ) { Text(stringResource("multicast")) }
                                                    SegmentedButton(
                                                        selected = !appSettings.autoStartMulticast,
                                                        onClick = { onAppSettingsChange(appSettings.copy(autoStartMulticast = false)) },
                                                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                                                    ) { Text(stringResource("unicast")) }
                                                }

                                                Spacer(Modifier.height(12.dp))
                                                AutoStartOptions(appSettings, onAppSettingsChange)
                                            }
                                        }

                                        // A v2 choice: a v3 server already stays up when a client leaves.
                                        if (!Wfas3Settings.isV3(appSettings)) {
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                            SwitchSetting(
                                                title = stringResource("server_persist_title"),
                                                description = stringResource("server_persist_desc"),
                                                icon = Icons.Outlined.AllInclusive,
                                                checked = appSettings.serverPersist,
                                                onCheckedChange = { onAppSettingsChange(appSettings.copy(serverPersist = it)) }
                                            )
                                        }

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                        SwitchSetting(
                                            title = stringResource("auto_connect_client_title"),
                                            description = stringResource("auto_connect_client_desc"),
                                            icon = Icons.Outlined.Sensors,
                                            checked = appSettings.autoConnectClientEnabled,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(autoConnectClientEnabled = it)) }
                                        )

                                        AnimatedVisibility(visible = appSettings.autoConnectClientEnabled) {
                                            Column(
                                                modifier = Modifier.padding(start = 48.dp, top = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                // With v3 the client goes back to the last paired server by itself:
                                                // the address list and its timings belong to v2.
                                                if (Wfas3Settings.isV3(appSettings)) {
                                                    Hint(Strings.get("w3_autoconnect_desc"))
                                                } else {
                                                    AutoConnectOptions(appSettings, onAppSettingsChange)
                                                    AutoConnectTargetsEditor(appSettings, onAppSettingsChange)
                                                }
                                            }
                                        }

                                    }
                                    5 -> {
                                        SwitchSetting(
                                            title = stringResource("connection_sound_title"),
                                            description = stringResource("connection_sound_desc"),
                                            icon = Icons.Outlined.VolumeUp,
                                            checked = appSettings.connectionSoundEnabled,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(connectionSoundEnabled = it)) }
                                        )

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                                        SwitchSetting(
                                            title = stringResource("disconnection_sound_title"),
                                            description = stringResource("disconnection_sound_desc"),
                                            icon = Icons.Outlined.VolumeOff,
                                            checked = appSettings.disconnectionSoundEnabled,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(disconnectionSoundEnabled = it)) }
                                        )

                                    }
                                    6 -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                                                Text(
                                                    text = stringResource("cli_install_title"),
                                                    style = MaterialTheme.typography.bodyLarge
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = if (cliIsInstalled)
                                                        stringResource("cli_status_installed")
                                                    else
                                                        stringResource("cli_status_not_installed"),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (cliIsInstalled)
                                                        MaterialTheme.colorScheme.primary
                                                    else
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = stringResource("cli_install_desc"),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Button(
                                                enabled = !cliInstalling,
                                                onClick = {
                                                    settingsScope.launch(Dispatchers.IO) {
                                                        cliInstalling = true
                                                        try {
                                                            val result = CliPathInstaller.install()
                                                            cliInstallResult = result
                                                                .takeUnless { it is CliPathInstaller.InstallResult.Cancelled }
                                                            if (result is CliPathInstaller.InstallResult.Success) {
                                                                cliIsInstalled = true
                                                            }
                                                        } finally {
                                                            cliInstalling = false
                                                        }
                                                    }
                                                }
                                            ) {
                                                if (cliInstalling) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(18.dp),
                                                        strokeWidth = 2.dp
                                                    )
                                                } else {
                                                    Icon(
                                                        if (cliIsInstalled) Icons.Outlined.Refresh else Icons.Outlined.Download,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    if (cliIsInstalled) stringResource("cli_btn_update")
                                                    else stringResource("cli_btn_install")
                                                )
                                            }
                                        }
                                        if (FirewallHelper.isWindows) {
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                                Text(
                                                    text = stringResource("fw_title"),
                                                    style = MaterialTheme.typography.bodyLarge
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = if (fwActive) stringResource("fw_status_active") else stringResource("fw_status_inactive"),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (fwActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = stringResource("fw_desc"),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.height(12.dp))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    OutlinedTextField(
                                                        value = fwPorts,
                                                        onValueChange = { fwPorts = it },
                                                        label = { Text(stringResource("fw_ports_label")) },
                                                        singleLine = true,
                                                        modifier = Modifier.weight(1f).padding(end = 16.dp)
                                                    )
                                                    Button(
                                                        enabled = !fwBusy,
                                                        onClick = {
                                                            val ports = fwPorts.split(Regex("[^0-9]+")).mapNotNull { it.toIntOrNull() }
                                                            settingsScope.launch(Dispatchers.IO) {
                                                                fwBusy = true
                                                                val r = FirewallHelper.openInboundPorts(ports, fwTcpPorts)
                                                                fwResult = r
                                                                fwActive = FirewallHelper.rulesActive()
                                                                fwBusy = false
                                                            }
                                                        }
                                                    ) {
                                                        if (fwBusy) {
                                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                                        } else {
                                                            Icon(Icons.Outlined.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        }
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(stringResource("fw_btn"))
                                                    }
                                                }
                                            }
                                        }

                                        if (FirewallHelper.isLinux && linuxFirewall != FirewallHelper.LinuxFirewall.NONE) {
                                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                                Text(
                                                    text = stringResource("fw_title_linux"),
                                                    style = MaterialTheme.typography.bodyLarge
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = stringResource(
                                                        if (linuxFirewall == FirewallHelper.LinuxFirewall.FIREWALLD)
                                                            "fw_detected_firewalld" else "fw_detected_ufw"
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = stringResource("fw_desc_linux"),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Spacer(Modifier.height(12.dp))
                                                OutlinedTextField(
                                                    value = fwPorts,
                                                    onValueChange = { fwPorts = it },
                                                    label = { Text(stringResource("fw_ports_label")) },
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                val linuxCmd = FirewallHelper.linuxAllowCommand(
                                                    fwPorts.split(Regex("[^0-9]+")).mapNotNull { it.toIntOrNull() },
                                                    fwTcpPorts,
                                                    linuxFirewall
                                                )
                                                if (linuxCmd != null) {
                                                    Spacer(Modifier.height(12.dp))
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                                        shape = RoundedCornerShape(8.dp),
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text(
                                                            text = linuxCmd,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontFamily = FontFamily.Monospace,
                                                            modifier = Modifier.padding(12.dp)
                                                        )
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    Button(onClick = {
                                                        clipboard.setText(AnnotatedString(linuxCmd))
                                                    }) {
                                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(stringResource("fw_copy_btn"))
                                                    }
                                                }
                                            }
                                        }

                                    }
                                    7 -> {
                                        InfoSetting(
                                            title = stringResource("license_info_title"),
                                            description = stringResource("license_info_desc"),
                                            icon = Icons.Outlined.VerifiedUser
                                        )
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                        ClickableSetting(
                                            title = stringResource("license_read_full"),
                                            description = stringResource("license_read_full_desc"),
                                            icon = Icons.Outlined.OpenInBrowser,
                                            onClick = {
                                                openUrl("https://eupl.eu/")
                                            }
                                        )
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                        ClickableSetting(
                                            title = stringResource("licenses_open_source"),
                                            description = stringResource("licenses_open_source_desc"),
                                            icon = Icons.Outlined.Description,
                                            onClick = { showLicensesDialog = true }
                                        )

                                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                                        InfoSetting(
                                            title = stringResource("developed_by"),
                                            description = "Marco Morosi",
                                            icon = Icons.Outlined.Person
                                        )
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                        ClickableSetting(
                                            title = stringResource("support_kofi_title"),
                                            description = stringResource("support_kofi_desc"),
                                            icon = Icons.Outlined.LocalCafe,
                                            onClick = {
                                                openUrl("https://ko-fi.com/marcomorosi")
                                            }
                                        )
                                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                        ClickableSetting(
                                            title = stringResource("source_code_android"),
                                            description = stringResource("source_code_github_short"),
                                            icon = Icons.Outlined.Code,
                                            onClick = {
                                                openUrl("https://github.com/marcomorosi06/WiFiAudioStreaming-Android/")
                                            }
                                        )
                                        ClickableSetting(
                                            title = stringResource("source_code_desktop"),
                                            description = stringResource("source_code_github_short"),
                                            icon = Icons.Outlined.Code,
                                            onClick = {
                                                openUrl("https://github.com/marcomorosi06/WiFiAudioStreaming-Desktop")
                                            }
                                        )
                                        ClickableSetting(
                                            title = stringResource("source_code_protocol"),
                                            description = stringResource("source_code_protocol_desc"),
                                            icon = Icons.Outlined.Code,
                                            onClick = {
                                                openUrl("https://github.com/marcomorosi06/wfas-protocol")
                                            }
                                        )


                                        SwitchSetting(
                                            title = stringResource("developer_title"),
                                            description = stringResource("developer_desc"),
                                            icon = Icons.Outlined.Code,
                                            checked = appSettings.developerMode,
                                            onCheckedChange = { on ->
                                                // Spegnendo la modalita' sviluppatore non deve restare
                                                // attivo un DSP che poi non si puo' piu' disattivare.
                                                onAppSettingsChange(
                                                    appSettings.copy(
                                                        developerMode = on,
                                                        noiseReductionEnabled = if (on) appSettings.noiseReductionEnabled else false
                                                    )
                                                )
                                            }
                                        )

                                        // With v3 the noise reduction (v2 only) sits in Network, in the fold of the older devices.
                                        AnimatedVisibility(visible = appSettings.developerMode && !Wfas3Settings.isV3(appSettings)) {
                                            NoiseReductionSettings(appSettings, onAppSettingsChange)
                                        }

                                        SwitchSetting(
                                            title = stringResource("update_auto_title"),
                                            description = stringResource("update_auto_desc"),
                                            icon = Icons.Outlined.Update,
                                            checked = appSettings.autoUpdateCheckEnabled,
                                            onCheckedChange = { onAppSettingsChange(appSettings.copy(autoUpdateCheckEnabled = it)) }
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedButton(
                                            onClick = onCheckForUpdates,
                                            enabled = !checkingForUpdate,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (checkingForUpdate) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Outlined.Update, contentDescription = null, modifier = Modifier.size(18.dp))
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource("update_check_now"))
                                        }
                                        Spacer(Modifier.height(8.dp))


                                        OutlinedButton(
                                            onClick = { onShowWelcome(); onClose() },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Outlined.Celebration, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource("show_welcome_screen"))
                                        }
                                        Spacer(Modifier.height(8.dp))

                                        OutlinedButton(
                                            onClick = { onShowSecurityNotice() },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Outlined.GppMaybe, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource("security_notice_button"))
                                        }
                                        Spacer(Modifier.height(8.dp))


                                        OutlinedButton(
                                            onClick = { showResetConfirmDialog = true },
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            ),
                                            border = androidx.compose.foundation.BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                            )
                                        ) {
                                            Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(stringResource("reset_all_settings"))
                                        }
                                        Spacer(Modifier.height(8.dp))


                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 20.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${stringResource("app_version_label")} ${Strings.appVersion}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                    }
                                }
                            }
                            Spacer(Modifier.height(30.dp))
                        }
                    }
                }
            }
        }
    }
}

// =================================================================
// ==              COMPONENTI UI MODERNI                          ==
// =================================================================

@Composable
fun StreamingControlCenter(
    isStreaming: Boolean, isServer: Boolean, isServerReady: Boolean,
    serverVolume: Float, onServerVolumeChange: (Float) -> Unit,
    onStart: () -> Unit, onStop: () -> Unit,
    showMicMute: Boolean = false, isMicMuted: Boolean = false, onMicMuteToggle: () -> Unit = {},
    canStartServer: Boolean = true, onActivateWfas: () -> Unit = {}
) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        AnimatedContent(
            targetState = isStreaming,
            transitionSpec = {
                fadeIn(animationSpec = tween(300)) + scaleIn(initialScale = 0.95f) togetherWith
                        fadeOut(animationSpec = tween(200)) + scaleOut(targetScale = 0.95f)
            },
            modifier = Modifier.fillMaxWidth()
        ) { streaming ->
            if (streaming) {
                Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    // Indicatore live + pulsante stop sulla stessa riga
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LivePulse()
                            Text(
                                stringResource("streaming_active"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        FilledTonalButton(
                            onClick = onStop,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource("stop"))
                        }
                    }
                    if (showMicMute) {
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = onMicMuteToggle,
                            modifier = Modifier.fillMaxWidth(),
                            colors = if (isMicMuted) ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ) else ButtonDefaults.filledTonalButtonColors()
                        ) {
                            Icon(
                                if (isMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(if (isMicMuted) "mic_muted" else "mic_active"))
                        }
                    }
                    // Slider volume — solo in modalità server
                    if (isServer) {
                        Spacer(Modifier.height(20.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                if (serverVolume == 0f) Icons.Outlined.VolumeOff
                                else if (serverVolume < 1f) Icons.Outlined.VolumeDown
                                else Icons.Outlined.VolumeUp,
                                contentDescription = stringResource("volume_reset"),
                                tint = if (serverVolume > 1f) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clickable(enabled = serverVolume != 1f) { onServerVolumeChange(1f) }
                            )
                            Slider(
                                value = serverVolume,
                                onValueChange = { onServerVolumeChange(snapVolume(it, VOLUME_MAGNET_WIDE)) },
                                valueRange = 0f..2f,
                                colors = if (serverVolume > 1f) SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.error,
                                    activeTrackColor = MaterialTheme.colorScheme.error
                                ) else SliderDefaults.colors(),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${(serverVolume * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (serverVolume > 1f) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(40.dp)
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            if (isServer) stringResource("ready_to_stream") else stringResource("waiting_for_connection"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (isServer) stringResource("press_start_server") else stringResource("select_server_from_list"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isServer && !isServerReady) {
                            Text(
                                stringResource("install_driver_hint"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (isServer) {
                        Spacer(Modifier.width(16.dp))
                        Button(onClick = onStart, enabled = isServerReady && canStartServer) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource("start_server"))
                        }
                    }
                }

                AnimatedVisibility(isServer && !canStartServer) {
                    Column {
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        stringResource("wfas_no_protocol_title"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        stringResource("wfas_no_protocol_desc"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                FilledTonalButton(onClick = onActivateWfas) {
                                    Text(stringResource("wfas_activate_action"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectEndpointRow(
    label: String,
    value: String,
    icon: ImageVector,
    copyValue: String? = null
) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1400)
            copied = false
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
        if (copyValue != null) {
            TextButton(onClick = {
                clipboardManager.setText(AnnotatedString(copyValue))
                copied = true
            }) {
                Icon(
                    if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (copied) stringResource("connect_copied") else stringResource("copy_url"),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
fun ConnectPanel(
    localIp: String,
    streamingPort: String,
    appSettings: AppSettings,
    audioSettings: AudioSettings_V1,
    isMulticastMode: Boolean
) {
    val dlnaTargets by NetworkHandler_v1.dlnaTargets.collectAsState()
    val wfasAddress = NetAddr.hostPort(localIp, streamingPort.toIntOrNull() ?: 9090)
    val multicastGroup = remember(localIp, appSettings.ipFamily) { NetworkHandler_v1.multicastGroupHost() }
    val rtpTarget = NetAddr.display(if (isMulticastMode) multicastGroup else localIp)
    val httpAddress = "http://${NetAddr.hostPort(localIp, appSettings.httpPort.toIntOrNull() ?: 8080)}/stream"

    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(Icons.Outlined.Cable, stringResource("connect_panel_title"), stringResource("connect_panel_hint"), Hue.Secondary) { V2Badge() }

            ConnectEndpointRow(
                label = stringResource("connect_wfas_label"),
                value = wfasAddress,
                icon = Icons.Outlined.GraphicEq,
                copyValue = wfasAddress
            )

            if (appSettings.rtpEnabled) {
                HorizontalDivider()
                ConnectEndpointRow(
                    label = stringResource("connect_rtp_label"),
                    value = "$rtpTarget:${appSettings.rtpPort}",
                    icon = Icons.Outlined.Radio,
                    copyValue = "$rtpTarget:${appSettings.rtpPort}"
                )
            }

            if (appSettings.httpEnabled) {
                HorizontalDivider()
                ConnectEndpointRow(
                    label = stringResource("connect_http_label"),
                    value = httpAddress,
                    icon = Icons.Outlined.Language,
                    copyValue = httpAddress
                )
            }

            if (appSettings.dlnaEnabled) {
                HorizontalDivider()
                ConnectEndpointRow(
                    label = stringResource("connect_dlna_label"),
                    value = stringResource("connect_dlna_count", dlnaTargets.size),
                    icon = Icons.Outlined.Cast
                )
            }

            if (appSettings.usbModeEnabled) {
                HorizontalDivider()
                ConnectEndpointRow(
                    label = stringResource("connect_usb_label"),
                    value = UsbLink.diagnosticText(),
                    icon = Icons.Filled.Usb
                )
            }

            if (appSettings.snapcastEnabled) {
                HorizontalDivider()
                val snapSession by NetworkHandler_v1.snapcastSession.collectAsState()
                val snapIp = snapSession.serverIp.ifBlank { localIp }
                val snapPort = snapSession.streamPort
                ConnectEndpointRow(
                    label = stringResource("connect_snapcast_label"),
                    value = NetAddr.hostPort(snapIp, snapPort),
                    icon = Icons.Outlined.Speaker,
                    copyValue = "snapclient -h $snapIp -p $snapPort"
                )
            }

            HorizontalDivider()
            ConnectEndpointRow(
                label = stringResource("connect_format_label"),
                value = "${audioSettings.sampleRate.toInt()} Hz · ${audioSettings.bitDepth}-bit · " +
                        (if (audioSettings.channels > 1) stringResource("stereo") else stringResource("mono")) +
                        " · ${audioSettings.latencyMs} ms",
                icon = Icons.Outlined.Tune
            )
        }
    }
}

@Composable
fun rememberUsbLinkActive(isStreaming: Boolean): Boolean {
    var usbUp by remember { mutableStateOf(false) }
    LaunchedEffect(isStreaming) {
        if (!isStreaming) {
            usbUp = false
            return@LaunchedEffect
        }
        while (true) {
            // WFAS v3 with USB on is kept to the cable: its live session is on it.
            usbUp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                (UsbLink.isReady() && NetworkHandler_v1.sessionUsesUsb()) ||
                    (Wfas3Desktop.sessionLive && Wfas3Desktop.cable.value == Wfas3Desktop.CableState.UP)
            }
            kotlinx.coroutines.delay(700)
        }
    }
    return usbUp
}

@Composable
fun ClientSessionPanel(
    audioSettings: AudioSettings_V1,
    selectedOutputDevice: Mixer.Info?,
    sendMicrophone: Boolean,
    selectedClientMic: Mixer.Info?
) {
    val encryptedV2 by NetworkHandler_v1.sessionEncryptedLive.collectAsState()
    // WFAS v3 has no "encryption off": every session is encrypted and
    // authenticated. The v2 flag is never set by a v3 session, so it is
    // read from the v3 client state instead, with the format it really plays.
    val v3State by Wfas3Desktop.clientState.collectAsState()
    val v3Config = (v3State as? wfas3.Wfas3ClientState.Connected)?.config
    val encrypted = encryptedV2 || v3Config != null
    val usbUp = rememberUsbLinkActive(true)

    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardTitle(Icons.Outlined.Headphones, stringResource("client_session_title"), hue = Hue.Primary, blob = Blob.LIVE) {
                if (v3Config == null) V2Badge()
            }

            val rows: List<Triple<String, String, ImageVector>> = listOf(
                Triple(
                    stringResource("client_out_label"),
                    selectedOutputDevice?.name ?: stringResource("no_device"),
                    Icons.Outlined.VolumeUp
                ),
                Triple(
                    stringResource("client_transport_label"),
                    stringResource(if (usbUp) "link_connected_usb" else "link_connected_wireless"),
                    if (usbUp) Icons.Filled.Usb else Icons.Outlined.Wifi
                ),
                Triple(
                    stringResource("connect_format_label"),
                    if (v3Config != null) {
                        wfas3FormatText(v3Config) + " \u00B7 " + Strings.get("w3_latency_value", v3Config.latencyMs)
                    } else {
                        "${audioSettings.sampleRate.toInt()} Hz \u00B7 ${audioSettings.bitDepth}-bit \u00B7 " +
                            (if (audioSettings.channels > 1) stringResource("stereo") else stringResource("mono")) +
                            " \u00B7 ${audioSettings.latencyMs} ms"
                    },
                    Icons.Outlined.Tune
                ),
                Triple(
                    stringResource("client_encryption_label"),
                    when {
                        v3Config != null -> stringResource("client_enc_v3")
                        encrypted -> stringResource("client_enc_on")
                        else -> stringResource("client_enc_off")
                    },
                    if (encrypted) Icons.Filled.Lock else Icons.Outlined.LockOpen
                ),
                Triple(
                    stringResource("client_mic_label"),
                    if (sendMicrophone) (selectedClientMic?.name ?: stringResource("no_device"))
                    else stringResource("client_mic_off"),
                    if (sendMicrophone) Icons.Filled.Mic else Icons.Filled.MicOff
                )
            )

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 820.dp) {
                    val half = (rows.size + 1) / 2
                    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            rows.take(half).forEachIndexed { i, (l, v, ic) ->
                                if (i > 0) HorizontalDivider()
                                ConnectEndpointRow(label = l, value = v, icon = ic)
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            rows.drop(half).forEachIndexed { i, (l, v, ic) ->
                                if (i > 0) HorizontalDivider()
                                ConnectEndpointRow(label = l, value = v, icon = ic)
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        rows.forEachIndexed { i, (l, v, ic) ->
                            if (i > 0) HorizontalDivider()
                            ConnectEndpointRow(label = l, value = v, icon = ic)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WfasNoProtocolBanner(onActivateWfas: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource("wfas_no_protocol_title"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    stringResource("wfas_no_protocol_desc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            FilledTonalButton(onClick = onActivateWfas) {
                Text(stringResource("wfas_activate_action"))
            }
        }
    }
}

/**
 * The head of the main screen, in the manner of WiFi Screen Streaming: the
 * role of this computer on its own shape (it turns while something plays),
 * what is happening in large type, and the one action that matters now.
 * Send and Listen are chosen on the rail, so no switch lives here.
 */
@Composable
fun SessionHeaderBar(
    isServer: Boolean,
    isStreaming: Boolean,
    isServerReady: Boolean,
    canStartServer: Boolean,
    connectionStatus: String,
    localIp: String,
    streamingPort: String,
    v3: Boolean,
    serverVolume: Float,
    onServerVolumeChange: (Float) -> Unit,
    showMicMute: Boolean,
    isMicMuted: Boolean,
    onMicMuteToggle: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    val usbUp = rememberUsbLinkActive(isStreaming)
    val scheme = MaterialTheme.colorScheme
    // The role in its own family with the Material colours on: Send pink, Listen teal.
    val role = toneOf(if (LocalMaterialHues.current) (if (isServer) Hue.Pink else Hue.Teal) else Hue.Primary)
    val idleBlob = if (LocalMaterialHues.current) role.container else scheme.secondaryContainer
    val idleIcon = if (LocalMaterialHues.current) role.onContainer else scheme.onSecondaryContainer
    val back = if (isStreaming) role.container else paneColor()
    val front = if (isStreaming) role.onContainer else scheme.onSurface
    KitCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        colors = CardColors(back, front, back, front)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp)) {
            val wide = maxWidth >= 860.dp
            val roleIcon = if (isServer) Icons.Outlined.Podcasts else Icons.Outlined.Headphones
            val head: @Composable RowScope.() -> Unit = {
                MorphingBlob(
                    if (isStreaming) Blob.LIVE else Blob.WAITING,
                    if (isStreaming) role.accent else idleBlob,
                    Modifier.size(64.dp),
                    spin = isStreaming
                ) {
                    Icon(
                        roleIcon,
                        contentDescription = null,
                        tint = if (isStreaming) role.container else idleIcon,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column(Modifier.weight(1f).padding(start = 18.dp)) {
                    Overline(
                        Strings.get(if (isServer) "hero_role_send" else "hero_role_listen"),
                        color = if (isStreaming) front.copy(alpha = 0.75f) else role.accent
                    )
                    AnimatedContent(
                        targetState = when {
                            isStreaming -> stringResource("streaming_active")
                            isServer -> stringResource("ready_to_stream")
                            else -> Strings.get("hero_pick_server")
                        },
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) using SizeTransform(clip = false) },
                        label = "heroTitle"
                    ) { title ->
                        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        connectionStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = front.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isServer && !isServerReady && !isStreaming) {
                        Text(stringResource("install_driver_hint"), style = MaterialTheme.typography.bodySmall, color = scheme.error)
                    }
                    if (isStreaming || isServer) {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            // The v2 port means nothing to a v3 device, which finds this server
                            // by its own discovery: with v3 the chip names the address alone.
                            if (isServer) EndpointChip(
                                if (v3) NetAddr.display(localIp)
                                else NetAddr.hostPort(localIp, streamingPort.toIntOrNull() ?: 9090)
                            )
                            if (isStreaming) KitChip(
                                stringResource(if (usbUp) "link_connected_usb" else "link_connected_wireless"),
                                if (usbUp) Icons.Filled.Usb else Icons.Outlined.Wifi,
                                if (usbUp) Hue.Teal else Hue.Neutral
                            )
                        }
                    }
                }
            }
            val actions: @Composable RowScope.() -> Unit = {
                if (isStreaming && showMicMute) {
                    val micText = stringResource(if (isMicMuted) "mic_muted" else "mic_active")
                    FilledTonalIconToggleButton(
                        checked = !isMicMuted,
                        onCheckedChange = { onMicMuteToggle() },
                        modifier = Modifier.size(48.dp),
                        colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                            containerColor = scheme.errorContainer,
                            contentColor = scheme.onErrorContainer
                        )
                    ) {
                        Icon(if (isMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic, contentDescription = micText)
                    }
                }
                if (isStreaming && isServer) HeroVolume(serverVolume, onServerVolumeChange)
                if (isStreaming) {
                    BigButton(
                        text = stringResource("stop"),
                        icon = Icons.Filled.Stop,
                        onClick = onStop,
                        container = scheme.error,
                        content = scheme.onError
                    )
                } else if (isServer) {
                    BigButton(
                        text = stringResource("start_server"),
                        icon = Icons.Filled.PlayArrow,
                        onClick = onStart,
                        enabled = isServerReady && canStartServer,
                        modifier = Modifier.heightIn(min = 56.dp)
                    )
                }
            }
            if (wide) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    head()
                    Spacer(Modifier.width(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = head)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = actions)
                }
            }
        }
    }
}

/** The address of this server, as a chip: a click copies it. */
@Composable
private fun EndpointChip(address: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1400)
            copied = false
        }
    }
    Surface(
        onClick = { clipboard.setText(AnnotatedString(address)); copied = true },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy, contentDescription = stringResource("copy_url"), modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (copied) stringResource("connect_copied") else address,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                maxLines = 1
            )
        }
    }
}

/** The volume of what this server sends: it snaps to the round stops, red above 100 %. */
@Composable
private fun HeroVolume(serverVolume: Float, onServerVolumeChange: (Float) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val boosted = serverVolume > 1f
    val width = 200.dp
    val tolerance = volumeMagnet(width.value - 28f - 44f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.width(width)
    ) {
        Icon(
            if (serverVolume == 0f) Icons.Outlined.VolumeOff
            else if (serverVolume < 1f) Icons.Outlined.VolumeDown
            else Icons.Outlined.VolumeUp,
            contentDescription = stringResource("volume_reset"),
            tint = if (boosted) scheme.error else scheme.onSurfaceVariant,
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .clickable(enabled = serverVolume != 1f) { onServerVolumeChange(1f) }
        )
        Slider(
            value = serverVolume,
            onValueChange = { onServerVolumeChange(snapVolume(it, tolerance)) },
            valueRange = 0f..2f,
            colors = if (boosted) SliderDefaults.colors(
                thumbColor = scheme.error,
                activeTrackColor = scheme.error
            ) else SliderDefaults.colors(),
            modifier = Modifier.weight(1f)
        )
        Text(
            "${(serverVolume * 100).toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            color = if (boosted) scheme.error else scheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(40.dp)
        )
    }
}

private val VOLUME_STOPS = floatArrayOf(0f, 0.25f, 0.5f, 1f, 1.5f, 2f)

private const val VOLUME_MAGNET_DP = 5f
private const val VOLUME_RANGE_SPAN = 2f
private const val VOLUME_MAGNET_WIDE = 0.035f

private fun volumeMagnet(trackDp: Float): Float =
    (VOLUME_MAGNET_DP / trackDp.coerceAtLeast(48f)) * VOLUME_RANGE_SPAN

private fun snapVolume(raw: Float, tolerance: Float): Float {
    var best = VOLUME_STOPS[0]
    var bestDistance = kotlin.math.abs(raw - best)
    for (stop in VOLUME_STOPS) {
        val distance = kotlin.math.abs(raw - stop)
        if (distance < bestDistance) {
            best = stop
            bestDistance = distance
        }
    }
    return if (bestDistance <= tolerance) best else raw.coerceIn(0f, VOLUME_RANGE_SPAN)
}

// Indicatore rosso pulsante "Live"
// It pulses only while the window has the focus. An endless animation redraws
// the window at every frame of the screen, and on Linux the window is drawn by
// the CPU (skiko SOFTWARE): behind a heavy game that CPU time was taken from
// the audio capture, which then fell behind (audible glitches).
@Composable
fun LivePulse() {
    if (!androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(MaterialTheme.colorScheme.error, CircleShape)
        )
        return
    }
    val infiniteTransition = rememberInfiniteTransition(label = "live_pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f, targetValue = 0.3f, label = "alpha",
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse)
    )
    Box(
        modifier = Modifier
            .size(10.dp)
            .background(MaterialTheme.colorScheme.error.copy(alpha = alpha), CircleShape)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModeSelectorCard(isServer: Boolean, onModeChange: (Boolean) -> Unit) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource("mode"),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    shape = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50),
                    onClick = { onModeChange(false) },
                    selected = !isServer,
                    icon = {
                        val icon: ImageVector = if (!isServer) Icons.Filled.Download else Icons.Outlined.Download
                        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    }
                ) { Text(stringResource("receive_client")) }

                SegmentedButton(
                    shape = RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50),
                    onClick = { onModeChange(true) },
                    selected = isServer,
                    icon = {
                        val icon: ImageVector = if (isServer) Icons.Filled.Upload else Icons.Outlined.Upload
                        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    }
                ) { Text(stringResource("send_server")) }
            }
        }
    }
}

@Composable
fun ServerConfigCard(
    inputDevices: List<Mixer.Info>, selectedInputDevice: Mixer.Info?, onInputDeviceSelected: (Mixer.Info) -> Unit,
    outputDevices: List<Mixer.Info>, selectedServerMicOutput: Mixer.Info?, onServerMicOutputSelected: (Mixer.Info) -> Unit,
    isMulticast: Boolean, onMulticastChanged: (Boolean) -> Unit,
    virtualDriverStatus: VirtualDriverStatus,
    rtpEnabled: Boolean,
    httpEnabled: Boolean = false,
    dlnaEnabled: Boolean = false,
    snapcastEnabled: Boolean = false,
    useNativeEngine: Boolean,
    micRoutingMode: MicRoutingMode = MicRoutingMode.OFF,
    onMicRoutingModeChange: (MicRoutingMode) -> Unit = {},
    micRoutingDisabled: Boolean = false,
    virtualMicDisabled: Boolean = false,
    selectedMicMixInput: Mixer.Info? = null,
    onMicMixInputSelected: (Mixer.Info) -> Unit = {},
    securityMode: String = "OFF",
    authKey: String = "",
    rememberAuthKey: Boolean = true,
    onSecurityModeChange: (String) -> Unit = {},
    onAuthKeyChange: (String) -> Unit = {},
    onRememberAuthKeyChange: (Boolean) -> Unit = {},
    encryptionEnabled: Boolean = false,
    onEncryptionChange: (Boolean) -> Unit = {},
    usbModeEnabled: Boolean = false,
    onUsbModeChange: (Boolean) -> Unit = {}
) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource("server_configuration"), style = MaterialTheme.typography.titleLarge)

            UsbLinkPanel(
                isServer = true,
                enabled = usbModeEnabled,
                onEnabledChange = onUsbModeChange
            )
            HorizontalDivider()

            // Stato driver — badge compatto colorato (solo in modalità ffmpeg/legacy)
            if (!useNativeEngine) {
                val (driverIcon, driverLabel, driverOk) = when (virtualDriverStatus) {
                    is VirtualDriverStatus.Ok ->
                        Triple(Icons.Outlined.CheckCircle, stringResource("driver_detected"), true)
                    is VirtualDriverStatus.Missing ->
                        Triple(Icons.Outlined.Warning, "${virtualDriverStatus.driverName} — ${stringResource("driver_not_installed", virtualDriverStatus.driverName)}", false)
                    is VirtualDriverStatus.LinuxActionRequired ->
                        Triple(Icons.Outlined.Terminal, stringResource("linux_deps_inline"), false)
                }
                NotePanel(driverLabel, driverIcon, if (driverOk) Hue.Green else Hue.Red)
            }

            MicRoutingSelector(
                mode = micRoutingMode,
                onModeChange = onMicRoutingModeChange,
                outputDevices = outputDevices,
                selectedServerMicOutput = selectedServerMicOutput,
                onServerMicOutputSelected = onServerMicOutputSelected,
                disabled = micRoutingDisabled,
                virtualMicDisabled = virtualMicDisabled,
                inputDevices = inputDevices,
                selectedMicMixInput = selectedMicMixInput,
                onMicMixInputSelected = onMicMixInputSelected
            )

            // Multicast toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val multicastLocked = rtpEnabled || httpEnabled || dlnaEnabled || snapcastEnabled
                val actualMulticast = isMulticast || multicastLocked

                Column(Modifier.weight(1f)) {
                    Text(stringResource("multicast_mode"), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        when {
                            multicastLocked -> stringResource("generic_forces_multicast")
                            else -> stringResource("multicast_description")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = actualMulticast,
                    enabled = !multicastLocked,
                    onCheckedChange = onMulticastChanged
                )
            }

            HorizontalDivider()

            val mode = securityMode.uppercase()
            val keyBased = mode == "KEY" || mode == "QR"
            val encryptionLocked = SecurityMode.encryptionForced(
                mode,
                isMulticast || rtpEnabled || httpEnabled || dlnaEnabled || snapcastEnabled
            )

            CardTitle(
                Icons.Outlined.Security,
                stringResource("security_section"),
                Strings.get("security_section_desc_v2"),
                if (mode == "OFF") Hue.Red else Hue.Primary
            ) { V2Badge() }

            ChoiceGroup(
                choices = listOf(
                    Choice("OFF", stringResource("sec_mode_off"), Icons.Outlined.LockOpen),
                    Choice("ASK", stringResource("sec_mode_ask"), Icons.Outlined.PersonAdd),
                    Choice("KEY", stringResource("sec_mode_key"), Icons.Outlined.Key),
                    Choice("QR", stringResource("sec_mode_qr"), Icons.Outlined.QrCode2)
                ),
                selected = mode,
                onSelect = onSecurityModeChange
            )

            if (mode == "QR") {
                QrSecurityInfoCard()
            }

            if (mode == "KEY") {
                AuthKeyField(
                    value = authKey,
                    onValueChange = onAuthKeyChange,
                    leadingIcon = { Icon(Icons.Outlined.VpnKey, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource("auth_key_hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AuthKeyStorageRow(
                    rememberKey = rememberAuthKey,
                    onRememberKeyChange = onRememberAuthKeyChange
                )
            }

            SwitchRow(
                icon = Icons.Outlined.EnhancedEncryption,
                title = stringResource("encryption_label"),
                detail = stringResource(if (encryptionLocked) "encryption_locked_qr_multicast" else "encryption_hint"),
                checked = (encryptionEnabled || encryptionLocked) && keyBased,
                onChange = onEncryptionChange,
                enabled = keyBased && !encryptionLocked
            )
        }
    }
}

@Composable
fun ServerLinkCard(
    usbModeEnabled: Boolean,
    onUsbModeChange: (Boolean) -> Unit,
    useNativeEngine: Boolean,
    virtualDriverStatus: VirtualDriverStatus,
    isMulticast: Boolean,
    onMulticastChanged: (Boolean) -> Unit,
    rtpEnabled: Boolean,
    httpEnabled: Boolean,
    dlnaEnabled: Boolean = false,
    snapcastEnabled: Boolean = false,
    v3: Boolean = false
) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardTitle(Icons.Outlined.Hub, stringResource("srv_link_title"), Strings.get("srv_link_desc"), Hue.Teal)

            UsbLinkPanel(
                isServer = true,
                enabled = usbModeEnabled,
                onEnabledChange = onUsbModeChange,
                v3 = v3
            )

            // Stato driver — badge compatto colorato (solo in modalità ffmpeg/legacy)
            if (!useNativeEngine) {
                val (driverIcon, driverLabel, driverOk) = when (virtualDriverStatus) {
                    is VirtualDriverStatus.Ok ->
                        Triple(Icons.Outlined.CheckCircle, stringResource("driver_detected"), true)
                    is VirtualDriverStatus.Missing ->
                        Triple(Icons.Outlined.Warning, "${virtualDriverStatus.driverName} — ${stringResource("driver_not_installed", virtualDriverStatus.driverName)}", false)
                    is VirtualDriverStatus.LinuxActionRequired ->
                        Triple(Icons.Outlined.Terminal, stringResource("linux_deps_inline"), false)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (driverOk) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        driverIcon, contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = if (driverOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Text(
                        driverLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (driverOk) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            // Multicast: one stream for every listener. With v3 the v3 server
            // card draws the choice instead, next to the presets.
            val multicastLocked = rtpEnabled || httpEnabled || dlnaEnabled || snapcastEnabled
            if (!v3) SwitchRow(
                icon = Icons.Outlined.Groups,
                title = stringResource("multicast_mode"),
                detail = if (multicastLocked) stringResource("generic_forces_multicast") else stringResource("multicast_description"),
                checked = isMulticast || multicastLocked,
                onChange = onMulticastChanged,
                enabled = !multicastLocked
            )
        }
    }
}

/**
 * Which output the server captures (desktop issue #32): the counterpart of
 * the output of [ClientConfigCard]. Not shown where there is nothing to
 * choose, as on macOS. The change applies when the server starts.
 */
@Composable
fun ServerCaptureCard(
    captureDevice: String,
    captureDeviceName: String,
    useNativeEngine: Boolean,
    // Where the microphone of the clients is played, when it is.
    micOutput: Mixer.Info?,
    onChange: (id: String, name: String) -> Unit
) {
    if (!CaptureDevices.platformSupported) return
    var loaded by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<CaptureDevice>?>(null) }
    // Outputs come and go (a headset, a monitor): the list follows them while the card is shown.
    LaunchedEffect(Unit) {
        while (true) {
            devices = withContext(Dispatchers.IO) { runCatching { CaptureDevices.list() }.getOrNull() }
            loaded = true
            delay(5000)
        }
    }
    val list = devices
    val automatic = CaptureDevices.isAuto(captureDevice)
    // The outputs cannot be listed here: the card stays only to undo a choice made before.
    if (loaded && list == null && automatic) return

    val chosen = if (automatic || list == null) null
        else (CaptureDevices.resolve(captureDevice, captureDeviceName, list) as? CaptureDevices.Found.Ok)?.choice
    val missing = !automatic && list != null && chosen == null
    val savedName = captureDeviceName.ifBlank { captureDevice }
    fun shown(d: CaptureDevice) = if (d.isDefault) Strings.get("capture_card_default", d.label) else d.label

    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardTitle(Icons.Outlined.Speaker, stringResource("capture_card_title"), Strings.get("capture_card_desc"), Hue.Violet)
            ExposedDropdown(
                label = stringResource("capture_card_label"),
                value = when {
                    automatic -> stringResource("capture_card_auto")
                    missing -> Strings.get("capture_card_missing", savedName)
                    else -> list?.firstOrNull { it.id == chosen?.id }?.let { shown(it) } ?: savedName
                },
                options = listOf(stringResource("capture_card_auto") to ("" to "")) +
                        list.orEmpty().map { shown(it) to (it.id to it.label) },
                onOptionSelected = { (id, name) -> onChange(id, name) }
            )
            AnimatedVisibility(!useNativeEngine && !automatic) {
                NotePanel(stringResource("capture_card_legacy_note"), Icons.Outlined.Info, Hue.Amber)
            }
            AnimatedVisibility(useNativeEngine && missing) {
                NotePanel(stringResource("capture_card_missing_note"), Icons.Outlined.WarningAmber, Hue.Red)
            }
            AnimatedVisibility(useNativeEngine && chosen != null && micOutput != null && sameOutput(micOutput, chosen.label)) {
                NotePanel(stringResource("capture_card_feedback_note"), Icons.Outlined.WarningAmber, Hue.Amber)
            }
        }
    }
}

/** Java Sound cuts the names of the Windows outputs: compare what is left of them. */
private fun sameOutput(mixer: Mixer.Info, label: String): Boolean {
    val name = CaptureDevices.clean(mixer.name)
    return name.equals(label, ignoreCase = true) || (name.length >= 20 && label.startsWith(name, ignoreCase = true))
}

@Composable
fun ServerMicCard(
    outputDevices: List<Mixer.Info>,
    selectedServerMicOutput: Mixer.Info?,
    onServerMicOutputSelected: (Mixer.Info) -> Unit,
    micRoutingMode: MicRoutingMode,
    onMicRoutingModeChange: (MicRoutingMode) -> Unit,
    micRoutingDisabled: Boolean,
    virtualMicDisabled: Boolean,
    inputDevices: List<Mixer.Info>,
    selectedMicMixInput: Mixer.Info?,
    onMicMixInputSelected: (Mixer.Info) -> Unit
) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MicRoutingSelector(
                mode = micRoutingMode,
                onModeChange = onMicRoutingModeChange,
                outputDevices = outputDevices,
                selectedServerMicOutput = selectedServerMicOutput,
                onServerMicOutputSelected = onServerMicOutputSelected,
                disabled = micRoutingDisabled,
                virtualMicDisabled = virtualMicDisabled,
                inputDevices = inputDevices,
                selectedMicMixInput = selectedMicMixInput,
                onMicMixInputSelected = onMicMixInputSelected
            )
        }
    }
}

/**
 * La chiave e' una password: mascherata di default, con l'occhio per rivelarla
 * quando serve confrontarla con l'altro dispositivo.
 */
/**
 * Dove finisce la chiave fra un avvio e l'altro. Se il sistema non ha una
 * custodia utilizzabile l'interruttore non ha senso: l'unica opzione e'
 * ridigitarla, e va detto invece di lasciare l'utente a chiedersi perche' il
 * campo e' vuoto a ogni avvio.
 */
@Composable
private fun AuthKeyStorageRow(
    rememberKey: Boolean,
    onRememberKeyChange: (Boolean) -> Unit
) {
    val vaultLabel = remember { SecretVault.label }
    val vaultHealth = rememberVaultHealth()

    // Any problem with the store — missing, or present but failing a probe —
    // hides the "remember" switch and explains why, instead of offering to save
    // a key that would silently vanish.
    if (vaultHealth != null && vaultHealth !is SecretVault.Health.Ok) {
        SecretVaultBanner(vaultHealth)
        return
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource("auth_key_remember_label"))
            Text(
                if (rememberKey) Strings.get("auth_key_remember_on").format(vaultLabel)
                else stringResource("auth_key_remember_off"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = rememberKey, onCheckedChange = onRememberKeyChange)
    }
}

/**
 * Runs the credential-store probe once, off the UI thread, and exposes the
 * result as state. Null while the probe is still running; the probe itself is
 * cached in [SecretVault], so many callers cost one real check.
 */
@Composable
fun rememberVaultHealth(): SecretVault.Health? {
    var health by remember { mutableStateOf<SecretVault.Health?>(null) }
    LaunchedEffect(Unit) {
        health = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            SecretVault.health()
        }
    }
    return health
}

/**
 * Warning card shown whenever the credential store cannot be used — no store on
 * the system, or a store that answers but fails a write/read-back probe. Renders
 * nothing while the health is unknown or fine, so callers can drop it in
 * unconditionally.
 */
@Composable
fun SecretVaultBanner(health: SecretVault.Health?) {
    val message = when (health) {
        is SecretVault.Health.NoStore -> when (ConfigPaths.os) {
            HostOs.WINDOWS -> stringResource("secret_vault_no_store_windows")
            HostOs.MACOS   -> stringResource("secret_vault_no_store_macos")
            HostOs.LINUX   -> stringResource("secret_vault_no_store_linux")
            HostOs.OTHER   -> stringResource("secret_vault_no_store_other")
        }
        is SecretVault.Health.Failing -> stringResource("secret_vault_failing", health.detail)
        else -> return
    }
    val onErrorColor = MaterialTheme.colorScheme.onErrorContainer
    KitCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = onErrorColor, modifier = Modifier.size(28.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource("secret_vault_title"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = onErrorColor
                )
                Text(message, style = MaterialTheme.typography.bodySmall, color = onErrorColor)
                Text(
                    stringResource("secret_vault_consequence"),
                    style = MaterialTheme.typography.bodySmall,
                    color = onErrorColor
                )
            }
        }
    }
}

@Composable
fun AuthKeyField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    var revealed by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource("auth_key_label")) },
            leadingIcon = leadingIcon,
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            visualTransformation =
                if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { revealed = !revealed }) {
                    Icon(
                        imageVector =
                            if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription =
                            stringResource(if (revealed) "auth_key_hide" else "auth_key_show")
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        KeyStrengthMeter(value)
    }
}

/**
 * Live strength readout for a hand-typed key. Shown only once something is typed;
 * the QR/random path never reaches this field. Advisory, not a gate — see
 * [KeyStrength] for why a hard minimum was not the answer.
 */
@Composable
private fun KeyStrengthMeter(key: String) {
    val level = KeyStrength.level(key)
    if (level == KeyStrengthLevel.EMPTY) return
    val (barColor, labelKey) = when (level) {
        // Error, then amber and green: from the theme unless the Material colours are on.
        KeyStrengthLevel.WEAK   -> MaterialTheme.colorScheme.error to "key_strength_weak"
        KeyStrengthLevel.FAIR   -> toneOf(Hue.Amber).accent to "key_strength_fair"
        else                    -> (if (LocalMaterialHues.current) toneOf(Hue.Green).accent else MaterialTheme.colorScheme.primary) to "key_strength_strong"
    }
    val fraction = KeyStrength.fraction(key)
    Spacer(Modifier.height(8.dp))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(barColor)
            )
        }
        Text(
            stringResource(labelKey),
            color = barColor,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun ServerSecurityCard(
    securityMode: String,
    authKey: String,
    onSecurityModeChange: (String) -> Unit,
    onAuthKeyChange: (String) -> Unit,
    encryptionEnabled: Boolean,
    onEncryptionChange: (Boolean) -> Unit,
    isMulticast: Boolean = false,
    rememberAuthKey: Boolean = true,
    onRememberAuthKeyChange: (Boolean) -> Unit = {}
) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val mode = securityMode.uppercase()
            val keyBased = mode == "KEY" || mode == "QR"
            val encryptionLocked = SecurityMode.encryptionForced(mode, isMulticast)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Outlined.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(stringResource("security_section"), style = MaterialTheme.typography.titleMedium)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = mode == "OFF",
                    onClick = { onSecurityModeChange("OFF") },
                    label = { Text(stringResource("sec_mode_off"), maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = mode == "ASK",
                    onClick = { onSecurityModeChange("ASK") },
                    label = { Text(stringResource("sec_mode_ask"), maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = mode == "KEY",
                    onClick = { onSecurityModeChange("KEY") },
                    label = { Text(stringResource("sec_mode_key"), maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = mode == "QR",
                    onClick = { onSecurityModeChange("QR") },
                    label = { Text(stringResource("sec_mode_qr"), maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f)
                )
            }

            if (mode == "QR") {
                QrSecurityInfoCard()
            }

            if (mode == "KEY") {
                AuthKeyField(
                    value = authKey,
                    onValueChange = onAuthKeyChange,
                    leadingIcon = { Icon(Icons.Outlined.VpnKey, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource("auth_key_hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AuthKeyStorageRow(
                    rememberKey = rememberAuthKey,
                    onRememberKeyChange = onRememberAuthKeyChange
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Outlined.EnhancedEncryption,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(Modifier.weight(1f)) {
                        Text(stringResource("encryption_label"))
                        Text(
                            stringResource(
                                if (encryptionLocked) "encryption_locked_qr_multicast"
                                else "encryption_hint"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = (encryptionEnabled || encryptionLocked) && keyBased,
                        onCheckedChange = onEncryptionChange,
                        enabled = keyBased && !encryptionLocked
                    )
                }
            }
        }
    }
}

@Composable
fun MicRoutingSelector(
    mode: MicRoutingMode,
    onModeChange: (MicRoutingMode) -> Unit,
    outputDevices: List<Mixer.Info>,
    selectedServerMicOutput: Mixer.Info?,
    onServerMicOutputSelected: (Mixer.Info) -> Unit,
    disabled: Boolean = false,
    virtualMicDisabled: Boolean = false,
    inputDevices: List<Mixer.Info> = emptyList(),
    selectedMicMixInput: Mixer.Info? = null,
    onMicMixInputSelected: (Mixer.Info) -> Unit = {}
) {
    val virtualOnlyBlocked = virtualMicDisabled && !disabled

    LaunchedEffect(virtualOnlyBlocked, mode) {
        if (virtualOnlyBlocked && mode == MicRoutingMode.VIRTUAL_MIC) {
            onModeChange(MicRoutingMode.OFF)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CardTitle(Icons.Outlined.Mic, stringResource("mic_routing_title"), stringResource("mic_routing_desc"), Hue.Pink)

        if (disabled) {
            MicRoutingInfoBanner(
                icon = Icons.Outlined.Info,
                text = stringResource("mic_routing_unicast_only"),
                accent = false
            )
        } else if (virtualOnlyBlocked) {
            MicRoutingInfoBanner(
                icon = Icons.Outlined.Info,
                text = stringResource("mic_routing_virtual_unicast_only"),
                accent = false
            )
        }

        val effectiveMode = if (disabled) MicRoutingMode.OFF else mode
        val offEnabled = !disabled
        val virtualEnabled = !disabled && !virtualOnlyBlocked
        val mixEnabled = !disabled

        MicRoutingOptionRow(
            selected = effectiveMode == MicRoutingMode.OFF,
            title = stringResource("mic_routing_off"),
            subtitle = stringResource("mic_routing_off_desc"),
            onClick = { if (offEnabled) onModeChange(MicRoutingMode.OFF) },
            enabled = offEnabled
        )
        MicRoutingOptionRow(
            selected = effectiveMode == MicRoutingMode.VIRTUAL_MIC,
            title = stringResource("mic_routing_virtual"),
            subtitle = stringResource("mic_routing_virtual_desc"),
            onClick = { if (virtualEnabled) onModeChange(MicRoutingMode.VIRTUAL_MIC) },
            enabled = virtualEnabled
        )
        MicRoutingOptionRow(
            selected = effectiveMode == MicRoutingMode.MIX_INTO_STREAM,
            title = stringResource("mic_routing_mix"),
            subtitle = stringResource("mic_routing_mix_desc"),
            onClick = { if (mixEnabled) onModeChange(MicRoutingMode.MIX_INTO_STREAM) },
            enabled = mixEnabled
        )

        AnimatedVisibility(mode == MicRoutingMode.VIRTUAL_MIC && !virtualOnlyBlocked && !disabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    VirtualMicAutodetect.isLinux() -> {
                        MicRoutingInfoBanner(
                            icon = Icons.Outlined.Info,
                            text = stringResource("mic_routing_linux_auto"),
                            accent = true
                        )
                    }
                    else -> {
                        val detected = remember(outputDevices) {
                            VirtualMicAutodetect.detectManualCable(outputDevices)
                        }
                        if (detected != null) {
                            LaunchedEffect(detected.mixerInfo) {
                                val m = detected.mixerInfo
                                if (m != null && selectedServerMicOutput != m) {
                                    onServerMicOutputSelected(m)
                                }
                            }
                            MicRoutingInfoBanner(
                                icon = Icons.Outlined.CheckCircle,
                                text = stringResource("mic_routing_vcable_detected", detected.displayName),
                                accent = true
                            )
                        } else {
                            MicRoutingInfoBanner(
                                icon = Icons.Outlined.Warning,
                                text = stringResource("mic_routing_vcable_missing"),
                                accent = false
                            )
                        }
                        DeviceDropdown(
                            stringResource("mic_routing_manual_device"),
                            outputDevices,
                            selectedServerMicOutput,
                            onServerMicOutputSelected
                        )
                    }
                }
                VirtualMicHelpExpander()
            }
        }

        AnimatedVisibility(mode == MicRoutingMode.MIX_INTO_STREAM && !disabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MicRoutingInfoBanner(
                    icon = Icons.Outlined.Info,
                    text = stringResource("mic_routing_mix_info"),
                    accent = true
                )
                DeviceDropdown(
                    stringResource("mic_routing_mix_input_device"),
                    inputDevices,
                    selectedMicMixInput,
                    onMicMixInputSelected
                )
            }
        }
    }
}

@Composable
private fun VirtualMicHelpExpander() {
    var expanded by remember { mutableStateOf(false) }

    val isLinux   = remember { VirtualMicAutodetect.isLinux() }
    val isMac     = remember { VirtualMicAutodetect.isMac() }

    val title: String
    val steps: List<String>
    val linkLabel: String
    val linkUrl: String

    when {
        isLinux -> {
            title     = stringResource("vcable_help_linux_title")
            steps     = listOf(
                stringResource("vcable_help_linux_1"),
                stringResource("vcable_help_linux_2"),
                stringResource("vcable_help_linux_3"),
                stringResource("vcable_help_linux_4")
            )
            linkLabel = stringResource("vcable_help_linux_link")
            linkUrl   = "https://apps.kde.org/pavucontrol/"
        }
        isMac -> {
            title     = stringResource("vcable_help_mac_title")
            steps     = listOf(
                stringResource("vcable_help_mac_1"),
                stringResource("vcable_help_mac_2"),
                stringResource("vcable_help_mac_3"),
                stringResource("vcable_help_mac_4"),
                stringResource("vcable_help_mac_5")
            )
            linkLabel = stringResource("vcable_help_mac_link")
            linkUrl   = "https://github.com/ExistentialAudio/BlackHole"
        }
        else -> {
            title     = stringResource("vcable_help_win_title")
            steps     = listOf(
                stringResource("vcable_help_win_1"),
                stringResource("vcable_help_win_2"),
                stringResource("vcable_help_win_3"),
                stringResource("vcable_help_win_4"),
                stringResource("vcable_help_win_5")
            )
            linkLabel = stringResource("vcable_help_win_link")
            linkUrl   = "https://vb-audio.com/Cable/"
        }
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Outlined.HelpOutline,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                stringResource("vcable_help_button"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                steps.forEachIndexed { index, step ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            step,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { openUrl(linkUrl) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        linkLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/**
 * One way of handling the microphone of the clients: a row whose corners
 * round and whose mark fills when it is the chosen one.
 */
@Composable
private fun MicRoutingOptionRow(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val fade = if (enabled) 1f else 0.45f
    val corner by animateDpAsState(if (selected) 24.dp else 14.dp, Motion.fastSpatial(), label = "micCorner")
    val back by animateColorAsState(
        if (selected) scheme.primaryContainer.copy(alpha = fade) else tileColor().copy(alpha = fade),
        Motion.fastEffects(),
        label = "micBack"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .background(back)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphingBlob(
            if (selected) Blob.LIVE else Blob.CIRCLE,
            if (selected) scheme.primary else scheme.surfaceContainerHighest,
            Modifier.size(28.dp)
        ) {
            if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = (if (selected) scheme.onPrimaryContainer else scheme.onSurface).copy(alpha = fade)
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = (if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant).copy(alpha = fade * 0.85f)
            )
        }
    }
}

@Composable
private fun MicRoutingInfoBanner(icon: ImageVector, text: String, accent: Boolean) {
    NotePanel(text, icon, if (accent) Hue.Primary else Hue.Amber)
}

@Composable
fun ClientConfigCard(
    outputDevices: List<Mixer.Info>, selectedOutputDevice: Mixer.Info?, onOutputDeviceSelected: (Mixer.Info) -> Unit,
    sendMicrophone: Boolean, onSendMicrophoneChanged: (Boolean) -> Unit,
    inputDevices: List<Mixer.Info>, selectedClientMic: Mixer.Info?, onClientMicSelected: (Mixer.Info) -> Unit,
    usbModeEnabled: Boolean = false,
    onUsbModeChange: (Boolean) -> Unit = {},
    // With v3 the cable sits with the other ways to connect, not here.
    showUsb: Boolean = true
) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardTitle(Icons.Outlined.Speaker, stringResource("client_configuration"), Strings.get("client_configuration_desc"), Hue.Violet)
            DeviceDropdown(stringResource("audio_output_device"), outputDevices, selectedOutputDevice, onOutputDeviceSelected)

            SwitchRow(
                icon = if (sendMicrophone) Icons.Filled.Mic else Icons.Outlined.MicOff,
                title = stringResource("send_mic_to_server"),
                detail = stringResource("send_mic_to_server_desc"),
                checked = sendMicrophone,
                onChange = onSendMicrophoneChanged
            )
            AnimatedVisibility(sendMicrophone) {
                DeviceDropdown(stringResource("select_mic_to_send"), inputDevices, selectedClientMic, onClientMicSelected)
            }

            if (showUsb) UsbLinkPanel(
                isServer = false,
                enabled = usbModeEnabled,
                onEnabledChange = onUsbModeChange
            )
        }
    }
}

/**
 * The cable. With [v3] the text says the thing people ask: the cable is a
 * network link between the two devices, so v3 works over it like over
 * Wi-Fi, paired and encrypted, found by itself.
 */
@Composable
fun UsbLinkPanel(
    isServer: Boolean,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    v3: Boolean = false
) {
    val linkState by UsbLink.states.collectAsState()
    LaunchedEffect(enabled) {
        while (enabled) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { UsbLink.refresh() }
            kotlinx.coroutines.delay(1500)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(
            icon = Icons.Filled.Usb,
            title = stringResource(if (isServer) "usb_send_label" else "usb_receive_label"),
            detail = stringResource(if (isServer) "usb_send_hint" else "usb_receive_hint"),
            checked = enabled,
            onChange = onEnabledChange
        )
        if (v3) Hint(Strings.get(if (isServer) "usb_v3_how_server" else "usb_v3_how_client"), Modifier.padding(horizontal = 4.dp))

        AnimatedVisibility(enabled) {
            val ready = linkState.isReady
            val tone = toneOf(if (ready) Hue.Green else Hue.Neutral)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (ready) tone.container else tileColor(),
                contentColor = if (ready) tone.onContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BlobIcon(
                        if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.Info,
                        tone,
                        if (ready) Blob.LIVE else Blob.WAITING,
                        size = 36.dp
                    )
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(
                            text = UsbLink.diagnosticText(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            stringResource(UsbLink.hintKey()),
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalContentColor.current.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DeviceDiscoveryList(
    devices: Map<String, ServerInfo>,
    onConnect: (ServerInfo) -> Unit,
    onRefresh: () -> Unit,
    enabled: Boolean,
    autoConnectIps: List<String>,
    onToggleAutoConnectIp: (String) -> Unit,
    snapcastServers: List<SnapcastServerRef> = emptyList(),
    onConnectSnapcast: (SnapcastServerRef) -> Unit = {},
    // WFAS v3 is on: every server found here speaks v2, and is marked so.
    legacy: Boolean = false,
    // Drawn inside a fold that has its own title: no card, no title of its own.
    bare: Boolean = false
) {
    val body: @Composable ColumnScope.() -> Unit = {
        if (!bare) {
            CardTitle(
                icon = Icons.Outlined.WifiFind,
                title = stringResource(if (legacy) "w3_legacy_title" else "servers_found"),
                detail = Strings.get(if (legacy) "home_legacy_desc" else "servers_found_desc"),
                hue = if (legacy) Hue.Amber else Hue.Primary,
                blob = Blob.WAITING
            ) {
                if (legacy) V2Badge()
                IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, stringResource("refresh")) }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Overline(stringResource(if (legacy) "w3_legacy_title" else "servers_found"), Modifier.weight(1f))
                IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, stringResource("refresh")) }
            }
        }

        if (devices.isEmpty()) {
            SearchingRow(stringResource("status_searching_servers"))
        } else {
            val deviceList = remember(devices) { devices.entries.toList() }
            val listState = rememberLazyListState()

            // Quanto spazio si concede alla lista WFAS prima di farla
            // scorrere. Senza Snapcast sotto non c'e' motivo di stringerla;
            // con Snapcast sotto, una fila lunga di server WFAS spingerebbe
            // la sezione multi-room fuori schermo. Si taglia a tre righe e
            // mezza: la quarta resta visibile a meta' e si capisce da sola
            // che la lista continua.
            //
            // E' un tetto, non un'altezza fissa: con due o tre server la
            // lista resta corta e la sezione Snapcast sale da sola.
            val rowPitch = 78.dp
            val maxRows = if (snapcastServers.isEmpty()) 6f else 3.5f
            Box(modifier = Modifier.fillMaxWidth().heightIn(max = rowPitch * maxRows)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(deviceList, key = { it.key }) { (hostname, serverInfo) ->
                        DeviceItem(
                            hostname = hostname,
                            serverInfo = serverInfo,
                            onClick = { onConnect(serverInfo) },
                            enabled = enabled,
                            isStarred = autoConnectIps.contains(serverInfo.ip),
                            onStarClick = { onToggleAutoConnectIp(serverInfo.ip) },
                            legacyBadge = legacy
                        )
                    }
                }
                VerticalScrollbar(
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    adapter = rememberScrollbarAdapter(listState)
                )
            }
        }

        // I server Snapcast stanno nella stessa card ma in una sezione
        // staccata e marchiata: sono un'altra cosa dai server WFAS, e
        // confonderli porta l'utente a chiedersi perche' il volume di
        // "quel dispositivo" non risponde.
        SnapcastDiscoverySection(
            servers = snapcastServers,
            onConnect = onConnectSnapcast,
            enabled = enabled
        )
    }
    if (bare) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
    } else {
        KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
        }
    }
}

/** A server found on the network: its shape, its name and address, its badges; click to connect. */
@Composable
fun DeviceItem(
    hostname: String,
    serverInfo: ServerInfo,
    onClick: () -> Unit,
    enabled: Boolean,
    isStarred: Boolean,
    onStarClick: () -> Unit,
    legacyBadge: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val modeText = if (serverInfo.isMulticast) stringResource("multicast") else stringResource("unicast")
    val transportText = if (serverInfo.viaUsb) stringResource("usb_transport_label") else stringResource("usb_transport_wifi")
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val corner by animateDpAsState(if (hovered && enabled) 24.dp else 16.dp, Motion.fastSpatial(), label = "deviceCorner")
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = tileColor(),
        interactionSource = interaction,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BlobIcon(
                when {
                    serverInfo.viaUsb -> Icons.Filled.Usb
                    serverInfo.isMulticast -> Icons.Filled.Groups
                    else -> Icons.Default.Person
                },
                toneOf(if (legacyBadge) Hue.Amber else Hue.Secondary),
                if (hovered && enabled) Blob.LIVE else Blob.WAITING,
                size = 40.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(hostname, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (legacyBadge) V2Badge()
                    if (serverInfo.viaUsb) KitChip(stringResource("usb_transport_label"), Icons.Filled.Usb, Hue.Teal)
                }
                Text(
                    "${NetAddr.hostPort(serverInfo.ip, serverInfo.port)} \u00B7 $modeText \u00B7 $transportText",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val caps = serverInfo.capabilities
                if (caps != null && caps.protocols.size > 1) {
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        caps.protocols.forEach { proto ->
                            when (proto) {
                                StreamingProtocol.WFAS -> KitChip("WFAS", null, Hue.Primary)
                                StreamingProtocol.RTP -> KitChip("RTP", null, Hue.Tertiary)
                                StreamingProtocol.HTTP -> KitChip("HTTP", null, Hue.Secondary)
                            }
                        }
                    }
                }
                DeviceSecurityRow(caps)
            }
            IconButton(onClick = onStarClick) {
                Icon(
                    imageVector = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = Strings.get("device_star_desc"),
                    tint = if (isStarred) scheme.primary else scheme.onSurfaceVariant
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource("connect"), tint = scheme.onSurfaceVariant)
        }
    }
}

@Composable
fun DeviceSecurityRow(caps: ServerCapabilities?) {
    if (caps == null) return
    val mode = caps.securityMode?.uppercase()
    val hasSec = caps.encrypted || mode == "KEY" || mode == "ASK"
    if (!hasSec && !caps.serverSendsMic && !caps.serverWantsMic) return
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (mode == "KEY") DeviceBadge(Icons.Outlined.Key, stringResource("sec_key"), true)
        if (mode == "ASK") DeviceBadge(Icons.Outlined.Security, stringResource("sec_ask"), true)
        if (caps.encrypted) DeviceBadge(Icons.Filled.Lock, stringResource("sec_encrypted"), true)
        if (caps.serverSendsMic) DeviceBadge(Icons.Filled.Mic, stringResource("mic_sends"), false)
        if (caps.serverWantsMic) DeviceBadge(Icons.Filled.Hearing, stringResource("mic_wants"), false)
    }
}

@Composable
private fun DeviceBadge(icon: ImageVector, desc: String, accent: Boolean) {
    val bg = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (accent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Box(
        modifier = Modifier.size(26.dp).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = desc, tint = fg, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun SettingsNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit
) {
    val tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
    else MaterialTheme.colorScheme.onSurfaceVariant
    // The chosen section fills in with a spring, its corners rounder than the rest.
    val back by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        spring(stiffness = 1400f),
        label = "settingsNav"
    )
    val corner by animateDpAsState(if (selected) 20.dp else 14.dp, spring(dampingRatio = 0.6f, stiffness = 800f), label = "settingsNavCorner")
    Row(
        modifier = Modifier
            .then(if (compact) Modifier.size(52.dp) else Modifier.fillMaxWidth())
            .clip(RoundedCornerShape(corner))
            .background(back)
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 0.dp else 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            icon,
            contentDescription = label,
            modifier = Modifier.size(20.dp),
            tint = tint
        )
        if (!compact) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SettingsGroup(title: String, icon: ImageVector, content: @Composable ColumnScope.() -> Unit) {
    KitCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioSettingsContent(settings: AudioSettings_V1, onSettingsChange: (AudioSettings_V1) -> Unit, v3: Boolean = false) {
    val sampleRates = listOf(44100f, 48000f, 96000f)
    val bitDepths = listOf(16)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ExposedDropdown(
            stringResource("sample_rate"), "${settings.sampleRate.toInt()} Hz",
            sampleRates.map { "${it.toInt()} Hz" to it },
            { onSettingsChange(settings.copy(sampleRate = it)) }, Modifier.weight(1f)
        )
        ExposedDropdown(
            stringResource("bit_depth"), "${settings.bitDepth}-bit",
            bitDepths.map { "$it-bit" to it },
            { onSettingsChange(settings.copy(bitDepth = it)) }, Modifier.weight(1f)
        )
    }
    Text(stringResource("channels"), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = settings.channels == 1,
            onClick = { onSettingsChange(settings.copy(channels = 1)) },
            shape = RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
        ) { Text(stringResource("mono")) }
        SegmentedButton(
            selected = settings.channels == 2,
            onClick = { onSettingsChange(settings.copy(channels = 2)) },
            shape = RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
        ) { Text(stringResource("stereo")) }
    }
    val latencyWord = when {
        settings.latencyMs < 80   -> stringResource("latency_responsive")
        settings.latencyMs <= 180 -> stringResource("latency_balanced")
        else                      -> stringResource("latency_stable")
    }
    // With v3 the server sets the latency of its sessions (on its card):
    // this one is left for v2 and RTP, and says so.
    Text(stringResource(if (v3) "latency_label_v2" else "latency_label", settings.latencyMs, latencyWord), style = MaterialTheme.typography.labelLarge)
    if (v3) Text(Strings.get("latency_v2_hint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Slider(
        settings.latencyMs.toFloat(),
        { onSettingsChange(settings.copy(latencyMs = it.roundToInt())) },
        valueRange = 40f..400f,
        steps = ((400f - 40f) / 20f).toInt() - 1
    )

    // The packet size is a v2 choice: with v3 it is in Network, with the older devices.
    if (!v3) {
        var showAdvancedAudio by remember { mutableStateOf(false) }
        TextButton(onClick = { showAdvancedAudio = !showAdvancedAudio }) {
            Text(stringResource("advanced_audio"))
        }
        if (showAdvancedAudio) PacketSizeSetting(settings, onSettingsChange)
    }
}

@Composable
fun ServerStatusBar(
    isServer: Boolean,
    isStreaming: Boolean,
    connectionStatus: String,
    localIp: String,
    streamingPort: String,
    httpUrl: String?
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        // Status pill
        Surface(
            shape = RoundedCornerShape(50),
            color = if (isStreaming) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isStreaming) LivePulse()
                Text(
                    connectionStatus,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isStreaming) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // Tipo di collegamento — solo a stream attivo, non nella schermata iniziale
        if (isStreaming) {
            val usbUp = rememberUsbLinkActive(isStreaming)
            Text(
                stringResource(if (usbUp) "link_connected_usb" else "link_connected_wireless"),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (usbUp) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
        // IP / porta — solo in modalità server
        if (isServer) {
            Text(
                "IP ${NetAddr.hostPort(localIp, streamingPort.toIntOrNull() ?: 9090)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
        // Banner HTTP
        if (httpUrl != null) {
            HttpUrlBanner(url = httpUrl)
        }
        SnapcastServerBanner()
    }
}

@Composable
fun HttpUrlBanner(url: String) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }

    KitCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Outlined.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource("http_stream_active"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    url,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            // Listeners scan this with a phone camera: no app, no address to type.
            FilledTonalIconButton(
                onClick = { showQr = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Outlined.QrCode2,
                    contentDescription = stringResource("http_qr_show"),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(url))
                    copied = true
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    if (copied) Icons.Outlined.CheckCircle else Icons.Outlined.ContentCopy,
                    contentDescription = stringResource("copy_url"),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            // Apri nel browser di sistema
            IconButton(
                onClick = {
                    openUrl(url)
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Outlined.OpenInBrowser,
                    contentDescription = stringResource("open_in_browser"),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
    // Resetta l'icona "copied" dopo 2s
    if (copied) {
        LaunchedEffect(Unit) {
            delay(2000)
            copied = false
        }
    }
    if (showQr) {
        HttpQrDialog(url = url, onDismiss = { showQr = false })
    }
}

@Composable
fun NetworkSettingsContent(
    port: String, onPortChange: (String) -> Unit,
    micPort: String, onMicPortChange: (String) -> Unit,
    appSettings: AppSettings,
    audioSettings: AudioSettings_V1,
    onAppSettingsChange: (AppSettings) -> Unit,
    onAudioSettingsChange: (AudioSettings_V1) -> Unit = {}
) {
    val usbLink by UsbLink.states.collectAsState()
    // With v3 what only v2 uses (ports, packet size, USB buffer, noise
    // reduction) moves to one fold at the end, for the older devices.
    val v3 = Wfas3Settings.isV3(appSettings)
    if (!v3) V2PortFields(port, onPortChange, micPort, onMicPortChange)

    // Read away from the thread of the window: Windows can take a while.
    val interfaces by produceState(emptyList<Pair<String, String>>()) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            NetAddr.selectableInterfaces().map { (it.displayName ?: it.name) to (it.displayName ?: it.name) }
        }
    }

    val interfaceOptions = listOf("Auto" to "Auto") + interfaces

    ExposedDropdown(
        label = stringResource("network_interface"),
        value = appSettings.networkInterface,
        options = interfaceOptions,
        onOptionSelected = { onAppSettingsChange(appSettings.copy(networkInterface = it)) },
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        text = stringResource("network_interface_desc"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp)
    )

    val families = NetAddr.Family.entries.map { stringResource("ip_family_${it.key}") to it.key }
    ExposedDropdown(
        label = stringResource("ip_family"),
        value = stringResource("ip_family_${NetAddr.Family.fromKey(appSettings.ipFamily).key}"),
        options = families,
        onOptionSelected = { onAppSettingsChange(appSettings.copy(ipFamily = it)) },
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        text = stringResource("ip_family_desc"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp)
    )

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Text(
        stringResource("usb_section"),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource("usb_mode"), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource("usb_mode_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = appSettings.usbModeEnabled,
            onCheckedChange = { onAppSettingsChange(appSettings.copy(usbModeEnabled = it)) }
        )
    }
    if (appSettings.usbModeEnabled) {
        val usbState by UsbLink.states.collectAsState()
        LaunchedEffect(appSettings.usbModeEnabled) {
            while (true) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { UsbLink.refresh() }
                kotlinx.coroutines.delay(1500)
            }
        }
        Text(
            text = UsbLink.diagnosticText(),
            style = MaterialTheme.typography.bodySmall,
            color = when (usbState.stage) {
                UsbLink.Stage.READY -> MaterialTheme.colorScheme.primary
                UsbLink.Stage.FOUND_NO_IP -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.error
            },
            modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
        )

        val usbFound by produceState(emptyList<Pair<String, String>>(), usbState) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                UsbLink.candidates().map { iface ->
                    val name = iface.displayName ?: iface.name
                    val hasIp = runCatching {
                        iface.inetAddresses.toList().any {
                            it is java.net.Inet4Address && !it.isLoopbackAddress
                        }
                    }.getOrDefault(false)
                    (if (hasIp) name else Strings.get("usb_interface_no_ip", name)) to name
                }
            }
        }
        val usbOptions = listOf(Strings.get("usb_interface_auto") to "Auto") + usbFound

        ExposedDropdown(
            label = stringResource("usb_interface"),
            value = appSettings.usbInterface,
            options = usbOptions,
            onOptionSelected = { onAppSettingsChange(appSettings.copy(usbInterface = it)) },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            stringResource("usb_interface_desc"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )

        if (!v3) UsbBufferSetting(appSettings, onAppSettingsChange)
    }

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Text(
        stringResource("server_protocols"),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
    )
    Text(
        stringResource("server_protocols_desc"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    // WFAS — sempre attivo, non disattivabile
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val iconLayoutSize = 30.dp

        Icon(
            painter = painterResource("wfas_protocol.png"),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .size(iconLayoutSize)
        )
        Column(Modifier.weight(1f)) {
            Text("WFAS (custom)", style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource("protocol_wfas_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    ExposedDropdown(
        label = stringResource("wfas_mode_label"),
        value = when (appSettings.wfasMode) {
            WfasPolicy.MODE_OFF -> stringResource("wfas_mode_off")
            WfasPolicy.MODE_OFF_ON_USB -> stringResource("wfas_mode_off_on_usb")
            else -> stringResource("wfas_mode_always")
        },
        options = listOf(
            stringResource("wfas_mode_always") to WfasPolicy.MODE_ALWAYS,
            stringResource("wfas_mode_off_on_usb") to WfasPolicy.MODE_OFF_ON_USB,
            stringResource("wfas_mode_off") to WfasPolicy.MODE_OFF
        ),
        onOptionSelected = { onAppSettingsChange(appSettings.copy(wfasMode = it)) },
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        stringResource("wfas_mode_desc"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (!WfasPolicy.canStartServerWith(
            appSettings.wfasMode,
            UsbLink.cableOnly(),
            usbLink.isReady,
            appSettings.rtpEnabled,
            appSettings.httpEnabled,
            appSettings.dlnaEnabled
        )
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    stringResource("wfas_no_protocol_desc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }

    // RTP toggle
    SwitchSetting(
        title = "RTP/PCM",
        description = stringResource("protocol_rtp_desc"),
        icon = Icons.Outlined.Radio,
        checked = appSettings.rtpEnabled,
        onCheckedChange = { onAppSettingsChange(appSettings.copy(rtpEnabled = it)) }
    )
    AnimatedVisibility(appSettings.rtpEnabled) {
        OutlinedTextField(
            appSettings.rtpPort,
            { if (it.all(Char::isDigit) && it.length <= 5) onAppSettingsChange(appSettings.copy(rtpPort = it)) },
            label = { Text("Porta RTP") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
    }

    // HTTP toggle + campo porta
    SwitchSetting(
        title = stringResource("protocol_http_title"),
        description = stringResource("protocol_http_desc"),
        icon = Icons.Outlined.Language,
        checked = appSettings.httpEnabled,
        onCheckedChange = { onAppSettingsChange(appSettings.copy(httpEnabled = it)) }
    )
    AnimatedVisibility(appSettings.httpEnabled) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                appSettings.httpPort,
                { if (it.all(Char::isDigit) && it.length <= 5) onAppSettingsChange(appSettings.copy(httpPort = it)) },
                label = { Text(stringResource("http_port")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                supportingText = { Text(stringResource("http_port_hint")) }
            )
            // Scelta codec — due opzioni chiare
            Text(stringResource("http_codec_label"), style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !appSettings.httpSafariMode,
                    onClick = { onAppSettingsChange(appSettings.copy(httpSafariMode = false)) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = { Icon(Icons.Outlined.Speed, null, Modifier.size(ButtonDefaults.IconSize)) }
                ) { Text("Opus") }
                SegmentedButton(
                    selected = appSettings.httpSafariMode,
                    onClick = { onAppSettingsChange(appSettings.copy(httpSafariMode = true)) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Outlined.PhoneIphone, null, Modifier.size(ButtonDefaults.IconSize)) }
                ) { Text("AAC (Safari)") }
            }
            Text(
                if (appSettings.httpSafariMode) stringResource("http_codec_aac_desc")
                else stringResource("http_codec_opus_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource("http_latency_warning"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    DlnaSettingsSection(
        appSettings = appSettings,
        audioSettings = audioSettings,
        onAppSettingsChange = onAppSettingsChange
    )

    SnapcastSettingsSection(
        appSettings = appSettings,
        audioSettings = audioSettings,
        onAppSettingsChange = onAppSettingsChange
    )
    if (v3) {
        Spacer(Modifier.height(8.dp))
        Disclosure(
            key = "settings.v2",
            icon = Icons.Outlined.History,
            title = Strings.get("home_legacy_title"),
            detail = Strings.get("settings_v2_detail")
        ) {
            V2PortFields(port, onPortChange, micPort, onMicPortChange)
            PacketSizeSetting(audioSettings, onAudioSettingsChange)
            if (appSettings.usbModeEnabled) UsbBufferSetting(appSettings, onAppSettingsChange)
            if (appSettings.developerMode) NoiseReductionSettings(appSettings, onAppSettingsChange)
        }
    }
}

/** The two ports of WFAS v2: its audio and the microphone of its clients. */
@Composable
private fun V2PortFields(port: String, onPortChange: (String) -> Unit, micPort: String, onMicPortChange: (String) -> Unit) {
    OutlinedTextField(
        port,
        { if (it.all(Char::isDigit) && it.length <= 5) onPortChange(it) },
        label = { Text(stringResource("main_audio_port")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        micPort,
        { if (it.all(Char::isDigit) && it.length <= 5) onMicPortChange(it) },
        label = { Text(stringResource("mic_port")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

/** The jitter buffer a v2 client uses on the USB link. */
@Composable
private fun UsbBufferSetting(appSettings: AppSettings, onAppSettingsChange: (AppSettings) -> Unit) {
    Text(
        stringResource("usb_latency") + ": ${appSettings.usbLatencyMs} ms",
        style = MaterialTheme.typography.bodyMedium
    )
    Slider(
        value = appSettings.usbLatencyMs.toFloat(),
        onValueChange = {
            onAppSettingsChange(appSettings.copy(usbLatencyMs = it.toInt()))
        },
        valueRange = UsbLink.MIN_USB_LATENCY_MS.toFloat()..UsbLink.MAX_USB_LATENCY_MS.toFloat(),
        steps = ((UsbLink.MAX_USB_LATENCY_MS - UsbLink.MIN_USB_LATENCY_MS) / 5) - 1,
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        stringResource("usb_latency_desc"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp)
    )
}

/** The size of the audio packets of a v2 server. */
@Composable
private fun PacketSizeSetting(settings: AudioSettings_V1, onSettingsChange: (AudioSettings_V1) -> Unit) {
    Text(stringResource("packet_size_label", settings.maxPayloadBytes), style = MaterialTheme.typography.labelLarge)
    Text(stringResource("packet_size_hint"), style = MaterialTheme.typography.bodySmall)
    Slider(
        settings.maxPayloadBytes.toFloat(),
        { onSettingsChange(settings.copy(maxPayloadBytes = it.roundToInt())) },
        valueRange = 256f..1390f,
        steps = ((1390f - 256f) / 32f).toInt() - 1
    )
}

/** The noise reduction of the v2 client (developer mode). */
@Composable
fun NoiseReductionSettings(appSettings: AppSettings, onAppSettingsChange: (AppSettings) -> Unit) {
    Column {
        SwitchSetting(
            title = stringResource("nr_title"),
            description = stringResource("nr_desc"),
            icon = Icons.Outlined.GraphicEq,
            checked = appSettings.noiseReductionEnabled,
            onCheckedChange = {
                onAppSettingsChange(appSettings.copy(noiseReductionEnabled = it))
            }
        )
        AnimatedVisibility(visible = appSettings.noiseReductionEnabled) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = stringResource("nr_strength", appSettings.noiseReductionStrength),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Slider(
                    value = appSettings.noiseReductionStrength.toFloat(),
                    onValueChange = {
                        onAppSettingsChange(appSettings.copy(noiseReductionStrength = it.toInt()))
                    },
                    valueRange = 0f..100f,
                    steps = 19
                )
                Text(
                    text = stringResource("nr_hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeSelector(currentTheme: Theme, onThemeChange: (Theme) -> Unit) {
    Text(
        stringResource("theme"),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(bottom = 8.dp)
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = currentTheme == Theme.Light, onClick = { onThemeChange(Theme.Light) },
            shape = SegmentedButtonDefaults.itemShape(0, 3),
            icon = { Icon(Icons.Outlined.LightMode, contentDescription = null, Modifier.size(ButtonDefaults.IconSize)) }
        ) { Text(stringResource("light")) }
        SegmentedButton(
            selected = currentTheme == Theme.Dark, onClick = { onThemeChange(Theme.Dark) },
            shape = SegmentedButtonDefaults.itemShape(1, 3),
            icon = { Icon(Icons.Outlined.DarkMode, contentDescription = null, Modifier.size(ButtonDefaults.IconSize)) }
        ) { Text(stringResource("dark")) }
        SegmentedButton(
            selected = currentTheme == Theme.System, onClick = { onThemeChange(Theme.System) },
            shape = SegmentedButtonDefaults.itemShape(2, 3),
            icon = { Icon(Icons.Outlined.Tonality, contentDescription = null, Modifier.size(ButtonDefaults.IconSize)) }
        ) { Text(stringResource("system")) }
    }
}

@Composable
fun SwitchSetting(
    title: String, description: String, icon: ImageVector,
    checked: Boolean, onCheckedChange: (Boolean) -> Unit
) {
    // The whole row is the target, as in WiFi Screen Streaming: the switch only shows the state.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description.isNotEmpty()) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            thumbContent = if (checked) {
                { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else {
                null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> ExposedDropdown(
    label: String, value: String, options: List<Pair<String, T>>,
    onOptionSelected: (T) -> Unit, modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = value, onValueChange = {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (text, optionValue) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { onOptionSelected(optionValue); expanded = false }
                )
            }
        }
    }
}

@Composable
fun DeviceDropdown(label: String, devices: List<Mixer.Info>, selectedDevice: Mixer.Info?, onDeviceSelected: (Mixer.Info) -> Unit) {
    ExposedDropdown(label, selectedDevice?.name ?: stringResource("no_device"), devices.map { it.name to it }, onDeviceSelected)
}

@Composable
fun InfoSetting(title: String, description: String, icon: ImageVector) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClickableSetting(title: String, description: String, icon: ImageVector, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Go")
        }
    }
}

@Composable
fun WindowsPrivacyBanner(onDismiss: (Boolean) -> Unit) {
    var isVisible by remember { mutableStateOf(true) } // <-- Stato locale aggiunto
    var dontShowAgain by remember { mutableStateOf(false) }

    // Se è stato nascosto per questa sessione, distrugge il componente
    if (!isVisible) return

    val containerColor = MaterialTheme.colorScheme.tertiaryContainer
    val onContainerColor = MaterialTheme.colorScheme.onTertiaryContainer

    KitCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MicOff, contentDescription = "Privacy", tint = onContainerColor, modifier = Modifier.size(32.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Windows Mic Privacy", fontWeight = FontWeight.Bold, color = onContainerColor)
                    Text(
                        "If the client hears total silence, Windows is blocking the virtual cable. You MUST allow desktop apps to access the microphone in Windows Settings.",
                        style = MaterialTheme.typography.bodySmall, color = onContainerColor
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = { dontShowAgain = it },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.tertiary)
                    )
                    Text("Do not show again", style = MaterialTheme.typography.bodySmall, color = onContainerColor)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            try { Runtime.getRuntime().exec("cmd /c start ms-settings:privacy-microphone") } catch (e: Exception) {}
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary)
                    ) { Text("Fix") }

                    Button(
                        onClick = {
                            isVisible = false // <-- Nasconde IMMEDIATAMENTE il banner dalla UI
                            onDismiss(dontShowAgain) // Comunica a Main.kt se deve salvarlo per sempre
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary)
                    ) { Text("OK") }
                }
            }
        }
    }
}

@Composable
fun WindowsRoutingBanner(onDismiss: (Boolean) -> Unit) {
    var isVisible by remember { mutableStateOf(true) } // <-- Stato locale aggiunto
    var dontShowAgain by remember { mutableStateOf(false) }

    // Se è stato nascosto per questa sessione, distrugge il componente
    if (!isVisible) return

    val containerColor = MaterialTheme.colorScheme.secondaryContainer
    val onContainerColor = MaterialTheme.colorScheme.onSecondaryContainer

    KitCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = containerColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.VolumeUp, contentDescription = "Routing", tint = onContainerColor, modifier = Modifier.size(32.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Action Required: Set Audio Output", fontWeight = FontWeight.Bold, color = onContainerColor)
                    Text(
                        "To stream system audio, you must click the speaker icon in your Windows taskbar and set 'CABLE Input' as your default playback device before starting.",
                        style = MaterialTheme.typography.bodySmall, color = onContainerColor
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = dontShowAgain,
                        onCheckedChange = { dontShowAgain = it },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.secondary)
                    )
                    Text("Do not show again", style = MaterialTheme.typography.bodySmall, color = onContainerColor)
                }
                Button(
                    onClick = {
                        isVisible = false // <-- Nasconde IMMEDIATAMENTE il banner dalla UI
                        onDismiss(dontShowAgain)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary)
                ) { Text("OK") }
            }
        }
    }
}

@Composable
fun AdvancedColorPicker(
    initialColor: Long?,
    onColorChange: (Long) -> Unit
) {
    var hue by remember { mutableFloatStateOf(0f) } // 0f .. 360f
    var lightness by remember { mutableFloatStateOf(0.5f) } // 0f (Nero) .. 0.5f (Puro) .. 1f (Bianco)
    var hexText by remember { mutableStateOf("") }

    // Motore HSL -> RGB
    fun hslToColor(h: Float, s: Float, l: Float): Color {
        val c = (1f - Math.abs(2f * l - 1f)) * s
        val x = c * (1f - Math.abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        var r = 0f; var g = 0f; var b = 0f
        when {
            h < 60f -> { r = c; g = x; b = 0f }
            h < 120f -> { r = x; g = c; b = 0f }
            h < 180f -> { r = 0f; g = c; b = x }
            h < 240f -> { r = 0f; g = x; b = c }
            h < 300f -> { r = x; g = 0f; b = c }
            else -> { r = c; g = 0f; b = x }
        }
        return Color(r + m, g + m, b + m)
    }

    // Motore RGB -> HSL
    fun colorToHsl(color: Color): FloatArray {
        val r = color.red
        val g = color.green
        val b = color.blue
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2f
        var h = 0f
        var s = 0f
        if (max != min) {
            val d = max - min
            s = if (l > 0.5f) d / (2f - max - min) else d / (max + min)
            h = when (max) {
                r -> (g - b) / d + (if (g < b) 6f else 0f)
                g -> (b - r) / d + 2f
                else -> (r - g) / d + 4f
            }
            h *= 60f
            if (h < 0f) h += 360f
        }
        return floatArrayOf(h, s, l)
    }

    // Caricamento del colore salvato
    LaunchedEffect(initialColor) {
        if (initialColor != null) {
            val c = Color(initialColor.toULong())
            val hsl = colorToHsl(c)
            hue = hsl[0]
            lightness = hsl[2]
            hexText = String.format("%06X", 0xFFFFFF and c.toArgb())
        } else {
            hue = 0f
            lightness = 0.5f // 0.5 è il colore naturale!
            hexText = "FF0000"
        }
    }

    fun updateColor(newHue: Float, newLightness: Float) {
        hue = newHue
        lightness = newLightness
        val composeColor = hslToColor(newHue, 1f, newLightness)
        hexText = String.format("%06X", 0xFFFFFF and composeColor.toArgb())
        onColorChange(composeColor.value.toLong())
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        val ratio = (change.position.x / size.width).coerceIn(0f, 1f)
                        updateColor(ratio * 360f, lightness)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width).coerceIn(0f, 1f)
                        updateColor(ratio * 360f, lightness)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stops = (0..12).map { hslToColor(it * 30f, 1f, lightness) }
                drawRect(brush = Brush.horizontalGradient(colors = stops))

                val markerX = (hue / 360f) * size.width
                val half = 5f
                drawRoundRect(
                    color = Color.Black,
                    topLeft = Offset(markerX - half, 1f),
                    size = Size(half * 2f, size.height - 2f),
                    cornerRadius = CornerRadius(half, half),
                    style = Stroke(width = 4f)
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(markerX - half, 1f),
                    size = Size(half * 2f, size.height - 2f),
                    cornerRadius = CornerRadius(half, half),
                    style = Stroke(width = 2f)
                )
            }
        }

        Column {
            Text(
                "Lightness: ${(lightness * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = lightness,
                onValueChange = { updateColor(hue, it) },
                valueRange = 0.05f..0.95f,
                modifier = Modifier.fillMaxWidth()
            )
        }

        OutlinedTextField(
            value = hexText,
            onValueChange = { input ->
                // Filtra solo i caratteri esadecimali validi
                val filtered = input.uppercase().filter { it in "0123456789ABCDEF" }

                if (filtered.length <= 6) {
                    hexText = filtered // Aggiorna il testo a schermo

                    // MAGIA REATTIVA: Applica il colore da solo non appena scrivi il 6° carattere!
                    if (filtered.length == 6) {
                        try {
                            val parsedColor = java.awt.Color.decode("#$filtered")
                            val c = Color(parsedColor.red, parsedColor.green, parsedColor.blue)
                            val hsl = colorToHsl(c)

                            // Aggiorniamo le variabili visive (ruota e slider)
                            hue = hsl[0]
                            lightness = hsl[2]

                            // Inviamo il colore direttamente al nostro motore Material You
                            onColorChange(c.value.toLong())
                        } catch (e: Exception) {}
                    }
                }
            },
            label = { Text("HEX Color") },
            prefix = { Text("#") },
            singleLine = true,
            modifier = Modifier.width(180.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
        )
    }
}

@Composable
fun RtpSdpBanner(
    localIp: String,
    isMulticast: Boolean,
    port: String,
    sampleRate: Int,
    channels: Int
) {
    val clipboardManager = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    val targetIp = if (isMulticast) remember(localIp) { NetworkHandler_v1.multicastGroupHost() } else localIp
    val sdpContent = """
        v=0
        o=- 0 0 ${RtpSdp.netAddress(localIp)}
        s=WiFiAudioStreaming RTP
        c=${RtpSdp.netAddress(targetIp)}
        t=0 0
        m=audio $port RTP/AVP 96
        a=rtpmap:96 L16/$sampleRate/$channels
    """.trimIndent()

    KitCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Outlined.Radio,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource("rtp_active"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = stringResource("rtp_description"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                )
            }

            // Pulsante: Copia negli appunti
            IconButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(sdpContent))
                    copied = true
                },
                modifier = Modifier.background(MaterialTheme.colorScheme.tertiary, CircleShape).size(36.dp)
            ) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = stringResource("copy_sdp"),
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }

            // Pulsante: Salva su file
            IconButton(
                onClick = {
                    val dialog = java.awt.FileDialog(null as java.awt.Frame?, "SDP", java.awt.FileDialog.SAVE)
                    dialog.file = "stream.sdp"
                    dialog.isVisible = true

                    if (dialog.directory != null && dialog.file != null) {
                        val file = java.io.File(dialog.directory, dialog.file)
                        file.writeText(sdpContent)
                    }
                },
                modifier = Modifier.background(MaterialTheme.colorScheme.tertiary, CircleShape).size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.SaveAlt,
                    contentDescription = stringResource("save_sdp"),
                    tint = MaterialTheme.colorScheme.onTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (copied) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(2000)
            copied = false
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Avvio automatico e connessione automatica
//
// Le due procedure hanno in comune un vincolo: girano senza nessuno davanti.
// Ogni opzione qui sotto esiste per togliere un caso in cui prima si fermavano
// in silenzio — la rete non ancora pronta, la porta diversa dal default, la
// chiave che il server pretende e che nessuno poteva fornire.
// ─────────────────────────────────────────────────────────────────────────────

/** Campo numerico compatto per le impostazioni. Vuoto = [fallback]. */
@Composable
private fun NumberField(
    label: String,
    value: Int,
    onValue: (Int) -> Unit,
    range: IntRange,
    fallback: Int,
    modifier: Modifier = Modifier,
    suffix: String? = null
) {
    var text by remember(value) { mutableStateOf(if (value < 0) "" else value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(6)
            text = digits
            val parsed = digits.toIntOrNull()
            onValue(if (parsed == null) fallback else parsed.coerceIn(range.first, range.last))
        },
        label = { Text(label) },
        suffix = suffix?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}

@Composable
fun AutoStartOptions(
    appSettings: AppSettings,
    onAppSettingsChange: (AppSettings) -> Unit
) {
    // Con INHERIT la modalita' vera e' quella generale: va risolta qui, perche'
    // da lei dipende sia l'avviso sulla chiave mancante sia la comparsa della
    // scelta sulla cifratura.
    val effectiveMode = AutoStartSecurity.resolve(
        appSettings.autoStartSecurityMode, appSettings.securityMode
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(
                label = stringResource("auto_start_delay_title"),
                value = appSettings.autoStartDelaySec,
                onValue = { onAppSettingsChange(appSettings.copy(autoStartDelaySec = it)) },
                range = 0..600,
                fallback = 0,
                suffix = "s",
                modifier = Modifier.weight(1f)
            )
            // -1 significa "non toccare il volume": si esprime con l'interruttore
            // qui accanto, cosi' il campo resta un numero e basta.
            NumberField(
                label = stringResource("auto_start_volume_title"),
                value = appSettings.autoStartVolume,
                onValue = { onAppSettingsChange(appSettings.copy(autoStartVolume = it)) },
                range = 0..200,
                fallback = -1,
                suffix = "%",
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            stringResource("auto_start_delay_desc"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SwitchSetting(
            title = stringResource("auto_start_network_title"),
            description = stringResource("auto_start_network_desc"),
            icon = Icons.Outlined.Wifi,
            checked = appSettings.autoStartRequireNetwork,
            onCheckedChange = { onAppSettingsChange(appSettings.copy(autoStartRequireNetwork = it)) }
        )

        Column {
            Text(stringResource("auto_start_security_title"), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoStartSecurity.MODES.forEach { mode ->
                    FilterChip(
                        selected = appSettings.autoStartSecurityMode.equals(mode, true),
                        onClick = { onAppSettingsChange(appSettings.copy(autoStartSecurityMode = mode)) },
                        label = {
                            Text(
                                if (mode == AutoStartSecurity.INHERIT)
                                    stringResource("auto_start_security_inherit")
                                else mode.lowercase().replaceFirstChar { it.uppercase() }
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource("auto_start_security_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Dirlo prima, non al momento del fallimento: la modalita' chiave
            // senza una chiave salvata non avvierebbe proprio niente.
            if (SecurityMode.requiresKey(effectiveMode) && appSettings.authKey.isBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource("auto_start_key_missing"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        // La cifratura poggia sulla chiave: senza, non c'e' niente da scegliere,
        // e mostrare un interruttore che non puo' avere effetto sarebbe peggio
        // che non mostrarlo.
        if (SecurityMode.requiresKey(effectiveMode)) {
            Column {
                Text(stringResource("auto_start_encryption_title"), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutoStartSecurity.ENCRYPTION.forEach { choice ->
                        FilterChip(
                            selected = appSettings.autoStartEncryption.equals(choice, true),
                            onClick = { onAppSettingsChange(appSettings.copy(autoStartEncryption = choice)) },
                            label = {
                                Text(
                                    when (choice) {
                                        AutoStartSecurity.INHERIT -> stringResource("auto_start_security_inherit")
                                        AutoStartSecurity.ON      -> stringResource("auto_start_encryption_on")
                                        else                      -> stringResource("auto_start_encryption_off")
                                    }
                                )
                            }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource("auto_start_encryption_desc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Con INHERIT il risultato dipende da un'impostazione che sta in
                // un'altra schermata: dire qui come va a finire evita di doverla
                // andare a guardare.
                if (appSettings.autoStartEncryption.equals(AutoStartSecurity.INHERIT, true)) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(
                            if (appSettings.encryptionEnabled) "auto_start_encryption_inherit_on"
                            else "auto_start_encryption_inherit_off"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun AutoConnectOptions(
    appSettings: AppSettings,
    onAppSettingsChange: (AppSettings) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(
                label = stringResource("auto_connect_interval_title"),
                value = appSettings.autoConnectIntervalSec,
                onValue = { onAppSettingsChange(appSettings.copy(autoConnectIntervalSec = it)) },
                range = 1..3600,
                fallback = 5,
                suffix = "s",
                modifier = Modifier.weight(1f)
            )
            NumberField(
                label = stringResource("auto_connect_retry_title"),
                value = appSettings.autoConnectRetryDelaySec,
                onValue = { onAppSettingsChange(appSettings.copy(autoConnectRetryDelaySec = it)) },
                range = 0..3600,
                fallback = 10,
                suffix = "s",
                modifier = Modifier.weight(1f)
            )
        }

        SwitchSetting(
            title = stringResource("auto_connect_prompt_key_title"),
            description = stringResource("auto_connect_prompt_key_desc"),
            icon = Icons.Outlined.Key,
            checked = appSettings.autoConnectPromptForKey,
            onCheckedChange = { onAppSettingsChange(appSettings.copy(autoConnectPromptForKey = it)) }
        )
    }
}

@Composable
fun AutoConnectTargetsEditor(
    appSettings: AppSettings,
    onAppSettingsChange: (AppSettings) -> Unit
) {
    // Local editing list, owned here rather than re-derived from settings on
    // every change. A newly added row is empty, and an empty target serialises to
    // "" which parse() drops as a blank line — so re-deriving would make
    // "Add server" vanish before it could be filled in. Each change is still
    // persisted (empty rows serialise away harmlessly, and activeAutoConnectTargets
    // ignores address-less entries), but the row you are typing into stays put.
    var targets by remember { mutableStateOf(appSettings.autoConnectTargets()) }

    fun commit(list: List<AutoConnectTarget>) {
        targets = list
        onAppSettingsChange(appSettings.withAutoConnectTargets(list))
    }

    fun replace(index: Int, target: AutoConnectTarget) =
        commit(targets.toMutableList().also { it[index] = target })

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource("auto_connect_targets"), style = MaterialTheme.typography.labelLarge)
        SecretVaultBanner(rememberVaultHealth())

        targets.forEachIndexed { index, target ->
            var keyInput by remember(target.keyRef, index) { mutableStateOf("") }
            var keyVisible by remember { mutableStateOf(false) }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = target.ip,
                            onValueChange = { replace(index, target.copy(ip = it.trim())) },
                            label = { Text(stringResource("auto_connect_ip")) },
                            singleLine = true,
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = target.port?.toString().orEmpty(),
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(5)
                                replace(index, target.copy(port = digits.toIntOrNull()?.takeIf { it in 1..65535 }))
                            },
                            label = { Text(stringResource("auto_connect_port")) },
                            placeholder = { Text(stringResource("auto_connect_port_hint")) },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = target.label,
                        onValueChange = { replace(index, target.copy(label = it)) },
                        label = { Text(stringResource("auto_connect_label")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // La chiave si scrive qui e finisce nella custodia di sistema.
                    // Il campo torna vuoto subito dopo: quello che resta in questa
                    // schermata e' solo l'indicazione che una chiave esiste.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            label = { Text(stringResource("auto_connect_key")) },
                            placeholder = {
                                Text(
                                    if (target.hasKey) stringResource("auto_connect_key_saved")
                                    else stringResource("auto_connect_key_none")
                                )
                            },
                            singleLine = true,
                            visualTransformation =
                                if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { keyVisible = !keyVisible }) {
                                    Icon(
                                        if (keyVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        contentDescription = null
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val updated = AutoConnectTarget.withKey(target, keyInput)
                                // Only clear the field when the key actually reached
                                // the keyring. If the vault refused it, keep what was
                                // typed and let the warning below explain why, rather
                                // than discarding it silently.
                                if (updated.hasKey) {
                                    replace(index, updated)
                                    keyInput = ""
                                }
                            },
                            enabled = keyInput.isNotBlank() && SecretVault.available
                        ) { Text(stringResource("auto_connect_key_save")) }
                        if (target.hasKey) {
                            IconButton(onClick = {
                                replace(index, AutoConnectTarget.withKey(target, ""))
                                keyInput = ""
                            }) {
                                Icon(
                                    Icons.Outlined.Clear,
                                    contentDescription = stringResource("auto_connect_key_clear"),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    Text(
                        stringResource("auto_connect_key_hint"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Switch(
                            checked = target.enabled,
                            onCheckedChange = { replace(index, target.copy(enabled = it)) }
                        )
                        Text(
                            stringResource("auto_connect_entry_enabled"),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (index > 0) commit(
                                    targets.toMutableList().also { it.add(index - 1, it.removeAt(index)) }
                                )
                            },
                            enabled = index > 0
                        ) { Icon(Icons.Default.KeyboardArrowUp, null) }
                        IconButton(
                            onClick = {
                                if (index < targets.size - 1) commit(
                                    targets.toMutableList().also { it.add(index + 1, it.removeAt(index)) }
                                )
                            },
                            enabled = index < targets.size - 1
                        ) { Icon(Icons.Default.KeyboardArrowDown, null) }
                        IconButton(onClick = {
                            // La chiave nella custodia se ne va con la voce:
                            // lasciarla la' significherebbe accumulare segreti
                            // che non appartengono piu' a niente.
                            AutoConnectTarget.forget(target)
                            commit(targets.toMutableList().also { it.removeAt(index) })
                        }) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }

        OutlinedButton(onClick = { commit(targets + AutoConnectTarget(ip = "")) }) {
            Text(stringResource("auto_connect_add"))
        }
    }
}

// -- the rail --------------------------------------------------------------------

/**
 * Where the window is. Send and Listen are the two roles of this computer:
 * they sit on the rail, one above the other, instead of two buttons side by
 * side on the main screen. Devices (WFAS v3) and Settings follow.
 */
enum class AppPlace { Send, Listen, Devices, Settings }

/**
 * The rail on the left of the window, as in WiFi Screen Streaming: the logo
 * on its own shape in the theme's colours, then the two roles, the pages,
 * Settings at the bottom. While something plays the role in use carries a
 * dot and the other one rests, dimmed: [modeLocked] says the role cannot
 * change until the stream stops, and the item says so when hovered.
 */
@Composable
fun AppRail(place: AppPlace, isServer: Boolean, live: Boolean, modeLocked: Boolean, v3: Boolean, onPlace: (AppPlace) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.width(92.dp).fillMaxHeight().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // The app's mark: the icon's own colours, or the custom theme's (LocalAppMark).
        val mark = LocalAppMark.current
        MorphingBlob(if (live) Blob.LIVE else Blob(12, 0.035f), mark.shape, Modifier.size(52.dp), spin = live) {
            Icon(
                painter = painterResource("icon-nobg.png"),
                contentDescription = "WiFi Audio Streaming",
                tint = mark.ink,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        val lockedHint = Strings.get("rail_locked")
        RailItem(
            icon = Icons.Outlined.Podcasts,
            label = Strings.get("rail_send"),
            selected = place == AppPlace.Send,
            live = live && isServer,
            enabled = !(modeLocked && !isServer),
            hint = if (modeLocked && !isServer) lockedHint else Strings.get("rail_send_hint"),
            hue = Hue.Pink
        ) { onPlace(AppPlace.Send) }
        RailItem(
            icon = Icons.Outlined.Headphones,
            label = Strings.get("rail_listen"),
            selected = place == AppPlace.Listen,
            live = live && !isServer,
            enabled = !(modeLocked && isServer),
            hint = if (modeLocked && isServer) lockedHint else Strings.get("rail_listen_hint"),
            hue = Hue.Teal
        ) { onPlace(AppPlace.Listen) }
        if (v3) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(Modifier.width(40.dp), color = scheme.outlineVariant)
            Spacer(Modifier.height(6.dp))
            RailItem(Icons.Outlined.Devices, Strings.get("rail_devices"), place == AppPlace.Devices, hint = Strings.get("rail_devices_hint"), hue = Hue.Amber) { onPlace(AppPlace.Devices) }
        }
        Spacer(Modifier.weight(1f))
        RailItem(Icons.Outlined.Settings, Strings.get("settings"), place == AppPlace.Settings, hue = Hue.Violet) { onPlace(AppPlace.Settings) }
    }
}

/** A destination: the pill behind the icon grows out of the middle when it is chosen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    live: Boolean = false,
    enabled: Boolean = true,
    hint: String? = null,
    // The family of the pill, used when the Material colours are on.
    hue: Hue = Hue.Secondary,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val pillTone = toneOf(if (LocalMaterialHues.current) hue else Hue.Secondary)
    val pill by animateDpAsState(if (selected) 56.dp else 0.dp, spring(dampingRatio = 0.6f, stiffness = 600f), label = "pill")
    val fade by animateFloatAsState(if (enabled) 1f else 0.38f, Motion.defaultEffects(), label = "railFade")
    val item: @Composable () -> Unit = { Column(
        Modifier
            .width(80.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp)
            .graphicsLayer { alpha = fade },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(width = 56.dp, height = 32.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = pill, height = 32.dp).clip(RoundedCornerShape(16.dp)).background(pillTone.container))
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) pillTone.onContainer else scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            if (live) CornerDot(scheme.primary)
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(top = 4.dp)
        )
    } }
    if (hint == null) {
        item()
    } else {
        TooltipArea(
            tooltip = {
                Surface(shape = RoundedCornerShape(10.dp), color = scheme.inverseSurface, contentColor = scheme.inverseOnSurface) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).widthIn(max = 260.dp))
                }
            },
            delayMillis = 450,
            tooltipPlacement = TooltipPlacement.CursorPoint(offset = DpOffset(16.dp, 16.dp))
        ) { item() }
    }
}
